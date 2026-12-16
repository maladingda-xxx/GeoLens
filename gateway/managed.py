"""Anonymous pilot gateway. Bind behind a TLS reverse proxy on this host."""
import hashlib
import hmac
import ipaddress
import os
import sqlite3
import time
from contextlib import closing
from pathlib import Path

from aiohttp import web

from contracts import Fault
from provider import VisionModel
from server import create_app


class Budget:
    """Reserve before inference, including uncertain outcomes. No request content on disk."""
    def __init__(self, path, salt, *, minute=5, daily=20, total=200):
        if len(salt) < 32 or min(minute, daily, total) < 1:
            raise ValueError("Invalid quota configuration")
        self.path, self.salt = path, salt.encode()
        self.minute, self.daily, self.total = minute, daily, total
        with closing(sqlite3.connect(path)) as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS attempts(id TEXT PRIMARY KEY, bucket TEXT, at INTEGER);
                CREATE INDEX IF NOT EXISTS by_client ON attempts(bucket, at);
                CREATE INDEX IF NOT EXISTS by_time ON attempts(at);
            """)

    def reserve(self, rid, address):
        now = int(time.time())
        ip = ipaddress.ip_address(address)
        subnet = ipaddress.ip_network((ip, 64 if ip.version == 6 else 32), strict=False)
        bucket = hmac.new(self.salt, str(subnet).encode(), hashlib.sha256).hexdigest()
        with closing(sqlite3.connect(self.path, timeout=3)) as db, db:
            db.execute("BEGIN IMMEDIATE")
            db.execute("DELETE FROM attempts WHERE at <= ?", (now - 86400,))
            if db.execute("SELECT 1 FROM attempts WHERE id=?", (rid,)).fetchone():
                raise Fault(409, "DUPLICATE")
            count, recent = db.execute(
                "SELECT count(*),coalesce(sum(at>?),0) FROM attempts WHERE bucket=?",
                (now - 60, bucket)).fetchone()
            if (count >= self.daily or recent >= self.minute or
                    db.execute("SELECT count(*) FROM attempts").fetchone()[0] >= self.total):
                raise Fault(429, "RATE_LIMITED")
            db.execute("INSERT INTO attempts VALUES(?,?,?)", (rid, bucket, now))


def main():
    os.umask(0o077)
    model = VisionModel(os.getenv("GEOLENS_MODEL_BASE", "https://dashscope.aliyuncs.com/compatible-mode/v1"),
                        os.getenv("GEOLENS_MODEL", "qwen3-vl-plus"), os.environ["GEOLENS_MODEL_KEY"])
    path = Path(os.getenv("GEOLENS_LEDGER", "gateway/.local/usage.sqlite"))
    path.parent.mkdir(parents=True, exist_ok=True)
    budget = Budget(path, os.environ["GEOLENS_QUOTA_SALT"],
                    minute=int(os.getenv("GEOLENS_MINUTE", "5")),
                    daily=int(os.getenv("GEOLENS_DAILY", "20")),
                    total=int(os.getenv("GEOLENS_TOTAL", "200")))
    web.run_app(create_app(model, None, budget=budget), host="127.0.0.1",
                port=8090, access_log=None, handler_cancellation=True)


if __name__ == "__main__":
    main()
