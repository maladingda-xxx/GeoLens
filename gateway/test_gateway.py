import base64
import io
import json
import unittest
import uuid
from unittest.mock import patch

from aiohttp import FormData, web
from aiohttp.test_utils import TestClient, TestServer
from PIL import Image

from server import create_app
from provider import VisionModel


class GatewayTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.calls = []
        self.upstream_status = 200
        self.token = uuid.uuid4().hex
        self.reply = {"category": "LANDFORM", "title": "谷地", "clues": ["两侧陡坡"],
                      "candidates": [{"label": "河谷", "reason": "谷底有河道"}],
                      "uncertainty": "尺度未知", "nextObservation": "补拍远景", "timelineEligible": True}

        async def fake_model(request):
            self.calls.append(await request.json())
            if self.upstream_status != 200:
                return web.Response(status=self.upstream_status, text="private diagnostic",
                                    headers={"Location": "/chat/completions"})
            return web.json_response({"choices": [{"finish_reason": "stop",
                "message": {"content": json.dumps(self.reply)}}]})

        mock = web.Application()
        mock.router.add_post("/chat/completions", fake_model)
        upstream = TestServer(mock)
        await upstream.start_server()
        self.addAsyncCleanup(upstream.close)
        model = VisionModel("https://example.invalid/v1", "vision", self.token)
        model.endpoint = str(upstream.make_url("/chat/completions"))
        self.client = TestClient(TestServer(create_app(model, self.token)))
        await self.client.start_server()
        self.addAsyncCleanup(self.client.close)
        image = io.BytesIO()
        Image.new("RGB", (300, 200), "green").save(image, "JPEG", comment=b"private-field")
        self.image = image.getvalue()

    async def post(self, path="observations/analyze", status=200, auth=True, **fields):
        data = {"requestId": str(uuid.uuid4()), "locale": "zh-CN", **fields}
        args = {"json": data}
        if path.startswith(("observations", "evolutions")):
            form = FormData()
            form.add_field("image", self.image, filename="image.jpg", content_type="image/jpeg")
            form.add_field("input", json.dumps(data), content_type="application/json; charset=utf-8")
            args = {"data": form}
        headers = {"Authorization": "Bearer " + self.token} if auth else {}
        response = await self.client.post("/v1/" + path, headers=headers, **args)
        body = await response.json()
        self.assertEqual(status, response.status, body)
        self.assertEqual(data["requestId"], body["requestId"])
        self.assertEqual(1, body["version"])
        return body["data" if status == 200 else "error"]

    async def test_check_and_rejections_never_call_model(self):
        self.assertTrue((await self.post("status"))["ready"])
        await self.post(auth=False, status=401)
        await self.post(status=400, coordinates=[30, 120])
        await self.post("missions/suggest", status=400, regionHint={})
        self.image = b"not a jpeg"
        await self.post(status=415)
        self.assertFalse(self.calls)

    async def test_upstream_failures_do_not_leak_or_retry(self):
        for status in (307, 401, 429, 503):
            self.upstream_status = status
            error = await self.post(status=429 if status == 429 else 502)
            self.assertNotIn("private", str(error))
        self.assertEqual(4, len(self.calls))

    async def test_limits_and_session_expiry(self):
        for _ in range(12):
            await self.post()
        await self.post(status=429)
        self.assertEqual(12, len(self.calls))
        import time
        with patch("server.time") as clock:
            clock.monotonic.return_value = time.monotonic() + 7300
            clock.strftime.return_value = "expired"
            await self.post("status", status=401)

    async def test_reject_plaintext_or_embedded_credentials(self):
        for url in ("http://example.invalid/v1", "https://a:b@example.invalid/v1",
                    "https://example.invalid/v1?key=test"):
            with self.assertRaises(ValueError):
                VisionModel(url, "vision", self.token)

    async def test_image_and_history(self):
        rid = str(uuid.uuid4())
        self.assertEqual(self.reply, await self.post(requestId=rid))
        await self.post(requestId=rid, status=409)
        self.assertEqual(1, len(self.calls))
        request = self.calls[0]
        self.assertNotIn(rid, str(request))
        image = request["messages"][-1]["content"][0]["image_url"]["url"]
        self.assertNotIn(b"private-field", base64.b64decode(image.split(",")[1]))
        self.reply = {"answer": "从远处观察谷壁。", "uncertainty": "视角有限"}
        fields = dict(context={"category": "LANDFORM", "clues": ["谷底"]},
                      history=[{"question": "之前的问题", "answer": "简答"}], question="还有什么线索？")
        self.assertEqual(self.reply, await self.post("observations/ask", **fields))
        self.assertIn("之前的问题", str(self.calls[-1]))
        fields["history"] *= 9
        await self.post("observations/ask", status=400, **fields)

    async def test_invalid_model_result_never_becomes_a_discovery(self):
        self.reply["candidates"] = []
        await self.post(status=502)
        self.reply.update(category="UNKNOWN", timelineEligible=False)
        self.assertEqual(self.reply, await self.post())
        self.reply["title"] = "😀" * 41
        await self.post(status=502)

    async def test_evolution_evidence(self):
        fields = dict(context={"category": "LANDFORM", "clues": ["谷地"]},
                      factCatalogVersion="2026.12", allowedFactIds=["uplift.erosion"])
        self.reply = {"insufficient": True}
        self.assertEqual("INSUFFICIENT_EVIDENCE",
                         (await self.post("evolutions/generate", status=422, **fields))["code"])
        self.reply = {"title": "推演", "stages": [
            {"name": str(i), "sceneCue": "STATIC", "reconstruction": "可能受侵蚀",
             "factIds": ["uplift.erosion"]} for i in range(3)]}
        stages = (await self.post("evolutions/generate", **fields))["stages"]
        self.assertEqual([0, 1, 2], [s["order"] for s in stages])
        self.assertIsNone(stages[0]["age"])
        self.reply["stages"][0]["factIds"] = ["tectonic.plates"]
        await self.post("evolutions/generate", status=502, **fields)

    async def test_suggestions_require_authorized_reason(self):
        self.reply = {"suggestions": [{"templateId": "plant-whole", "reasonCode": "INTEREST"}]}
        await self.post("missions/suggest", status=502)
        result = await self.post("missions/suggest", interests=["PLANT"])
        self.assertEqual("PLANT", result["suggestions"][0]["category"])
        self.assertNotIn("image_url", str(self.calls[-1]))
