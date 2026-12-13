"""Interactive local gateway launcher. Secrets are never command-line arguments."""
import getpass
import os
import re
import sys

from aiohttp import web

import local_tls
from provider import VisionModel
from server import create_app


def main():
    if not sys.stdin.isatty():
        raise SystemExit("Run from an interactive terminal.")
    base = os.getenv("GEOLENS_MODEL_BASE") or input(
        "Model HTTPS base URL (through /v1, without /chat/completions): ").strip()
    model = os.getenv("GEOLENS_MODEL") or input("Vision model [qwen3-vl-plus]: ").strip() or "qwen3-vl-plus"
    print("Upstream model:", model, "at", base)
    key = os.getenv("GEOLENS_MODEL_KEY") or getpass.getpass("Provider API key (hidden, PC only): ").strip()
    try:
        provider = VisionModel(base, model, key)
    except ValueError:
        raise SystemExit("Check the HTTPS base URL, model name and API key.") from None
    token = getpass.getpass("Choose a NEW temporary phone token (12-64 letters/digits, hidden): ").strip()
    if not re.fullmatch("[a-zA-Z0-9]{12,64}", token) or token == key:
        raise SystemExit("Use a separate temporary token of 12-64 letters/digits.")
    print("Phone URL https://127.0.0.1:8443/ | 2 hours | 100 attempts | Ctrl+C to stop")
    web.run_app(create_app(provider, token), host="127.0.0.1", port=8443, ssl_context=local_tls.context(),
                access_log=None, handler_cancellation=True, print=None)


if __name__ == "__main__":
    main()
