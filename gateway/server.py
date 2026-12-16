"""GeoLens gateway for the private USB session and managed pilot."""
import asyncio
import io
import secrets
import time
from collections import deque
from uuid import UUID, uuid4

from aiohttp import BodyPartReader, web
from PIL import Image

from contracts import Ask, Evolve, Fault, Input, Suggest, decode

IMAGE_LIMIT = 2 * 1024 * 1024
INPUT_LIMIT = 192 * 1024
ROUTES = {"status": Input, "observations/analyze": Input, "observations/ask": Ask,
          "evolutions/generate": Evolve, "missions/suggest": Suggest}


def sanitize(raw):
    try:
        with Image.open(io.BytesIO(raw), formats=["JPEG"]) as image:
            if max(image.size) > 1600:
                raise Fault(413, "IMAGE_TOO_LARGE")
            rgb = image.convert("RGB")
            rgb.info.clear()
            output = io.BytesIO()
            rgb.save(output, format="JPEG", quality=90)
            return output.getvalue()
    except (OSError, ValueError, Image.DecompressionBombError, SyntaxError):
        raise Fault(415, "INVALID_IMAGE") from None


async def read_parts(request, photo):
    if request.headers.get("Content-Encoding") or request.content_length is None:
        raise Fault(400, "INVALID_INPUT")
    if request.content_length > INPUT_LIMIT + (IMAGE_LIMIT + 8192 if photo else 0):
        raise Fault(413, "TOO_LARGE")
    if not photo:
        if request.content_type != "application/json":
            raise Fault(400, "INVALID_INPUT")
        return decode(await request.read()), None
    if request.content_type != "multipart/form-data":
        raise Fault(400, "INVALID_INPUT")
    parts = {}
    reader = await request.multipart()
    async for part in reader:
        if not isinstance(part, BodyPartReader) or part.name not in ("input", "image") or part.name in parts:
            raise Fault(400, "INVALID_INPUT")
        expected = "image/jpeg" if part.name == "image" else "application/json"
        if part.headers.get("Content-Type", "").split(";")[0].strip() != expected:
            raise Fault(415, "INVALID_PART")
        data = await part.read()
        if len(data) > (IMAGE_LIMIT if part.name == "image" else INPUT_LIMIT):
            raise Fault(413, "TOO_LARGE")
        parts[part.name] = data
    return decode(parts["input"]), parts["image"]


def create_app(model, token, *, budget=None):
    if budget is None and (not token or not token.isascii()):
        raise ValueError("Missing session credential")
    app = web.Application(client_max_size=IMAGE_LIMIT + INPUT_LIMIT + 8192)
    expires = time.monotonic() + 7200
    seen = set()
    calls = deque()
    failures = deque()
    busy = asyncio.Semaphore(2)

    def authorize(request, now):
        if budget is not None:
            # Only the loopback reverse proxy sets X-Real-IP, overwriting incoming values.
            if request.remote != "127.0.0.1" or not request.headers.get("X-Real-IP"):
                raise Fault(401, "AUTHORIZATION")
            return
        while failures and now - failures[0] >= 60:
            failures.popleft()
        if len(failures) >= 10:
            raise Fault(429, "RATE_LIMITED")
        if now >= expires or not secrets.compare_digest(
            request.headers.get("Authorization", "").encode(), ("Bearer " + token).encode()
        ):
            failures.append(now)
            raise Fault(401, "AUTHORIZATION")

    async def handle(request):
        route = request.match_info["route"]
        started = time.monotonic()
        rid = str(uuid4())
        try:
            async with asyncio.timeout(12):
                body, raw = await read_parts(request, route.startswith(("observations/", "evolutions/")))
            if not isinstance(body, dict):
                raise Fault(400, "INVALID_INPUT")
            rid = str(UUID(str(body.get("requestId"))))
            now = time.monotonic()
            authorize(request, now)
            fields = ROUTES[route].model_validate(body)
            if route == "status":
                result = {"ready": True}
            else:
                if budget is None and rid in seen:
                    raise Fault(409, "DUPLICATE")
                while calls and now - calls[0] >= 60:
                    calls.popleft()
                if len(seen) >= 100 or len(calls) >= 12 or busy.locked():
                    raise Fault(429, "RATE_LIMITED")
                if isinstance(fields, Evolve) and fields.context.category not in ("ROCK", "FOSSIL", "LANDFORM"):
                    raise Fault(422, "INSUFFICIENT_EVIDENCE")
                async with busy:
                    if budget is None:
                        seen.add(rid)
                        calls.append(now)
                    image = await asyncio.to_thread(sanitize, raw) if raw is not None else None
                    if budget is not None:
                        await asyncio.to_thread(budget.reserve, rid, request.headers["X-Real-IP"])
                    result = await model.infer(fields, image)
            status, code, payload = 200, "OK", {"data": result}
        except Fault as exc:
            status, code = exc.status, exc.code
        except (KeyError, ValueError, TypeError, RecursionError, AssertionError, web.HTTPException):
            status, code = 400, "INVALID_INPUT"
        except TimeoutError:
            status, code = 408, "TIMEOUT"
        except Exception:
            status, code = 500, "INTERNAL"
        if status != 200:
            payload = {"error": {"code": code}}
        print(time.strftime("%H:%M:%S"), route, rid[:8], status, code,
              round((time.monotonic() - started) * 1000), "ms", flush=True)
        return web.json_response({"version": 1, "requestId": rid, **payload},
                                 status=status, headers={"Cache-Control": "no-store"})

    for name in ROUTES:
        # Static paths only, so arbitrary request paths never reach diagnostics.
        app.router.add_post("/v1/{route:" + name + "}", handle)
    return app
