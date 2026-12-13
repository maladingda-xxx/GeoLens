"""Local integration test process. Only the inference step is replaced."""
import asyncio
from pathlib import Path
import sys
from aiohttp import web

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "gateway"))
from contracts import Ask, Suggest, Evolve, validate_reply
import local_tls
from server import create_app


class Fixture:
    async def infer(self, fields, image):
        if isinstance(fields, Ask):
            value = {"answer": f"history={len(fields.history)}", "uncertainty": "测试"}
        elif isinstance(fields, Evolve):
            value = {"title": "测试", "stages": [{"name": str(i), "reconstruction": "推测",
                "sceneCue": "STATIC", "factIds": ["uplift.erosion"]} for i in range(3)]}
        elif isinstance(fields, Suggest):
            assert image is None
            value = {"suggestions": [{"templateId": "landform-slope", "reasonCode": "INTEREST"}]}
        else:
            assert image.startswith(b"\xff\xd8")
            value = {"title": "测试", "category": "LANDFORM", "clues": ["测试"],
                     "candidates": [{"label": "谷地", "reason": "测试"}],
                     "uncertainty": "测试", "nextObservation": "远景", "timelineEligible": True}
        return validate_reply(fields, value)


async def main():
    runner = web.AppRunner(create_app(Fixture(), input()), access_log=None)
    await runner.setup()
    site = web.TCPSite(runner, "127.0.0.1", 0, ssl_context=local_tls.context())
    await site.start()
    print(runner.addresses[0][1], flush=True)
    await asyncio.to_thread(sys.stdin.readline)
    await runner.cleanup()


asyncio.run(main())
