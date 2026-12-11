"""ছোট ডাটাবেস স্তর: ডিফল্ট SQLite; DATABASE_URL দিলে Postgres (যেমন Neon ফ্রি)।
সব SQL-এ প্যারামিটার `?` — Postgres-এর জন্য নিজে `%s`-এ রূপান্তরিত হয় (SQL injection নেই)।"""
import sqlite3
import threading
import time
from typing import Any, Optional

SCHEMA = [
    "CREATE TABLE IF NOT EXISTS devices (id TEXT PRIMARY KEY, secret_enc TEXT NOT NULL, name TEXT, created_at BIGINT NOT NULL, revoked INTEGER NOT NULL DEFAULT 0)",
    "CREATE TABLE IF NOT EXISTS face_template (id INTEGER PRIMARY KEY, template_enc TEXT NOT NULL, n_samples INTEGER NOT NULL, created_at BIGINT NOT NULL)",
    "CREATE TABLE IF NOT EXISTS challenges (id TEXT PRIMARY KEY, device_id TEXT NOT NULL, purpose TEXT NOT NULL, actions TEXT NOT NULL, created_at BIGINT NOT NULL, used INTEGER NOT NULL DEFAULT 0)",
    "CREATE TABLE IF NOT EXISTS sessions (token_hash TEXT PRIMARY KEY, device_id TEXT NOT NULL, created_at BIGINT NOT NULL, expires_at BIGINT NOT NULL)",
    "CREATE TABLE IF NOT EXISTS nonces (nonce TEXT PRIMARY KEY, ts BIGINT NOT NULL)",
    "CREATE TABLE IF NOT EXISTS attempts (id TEXT PRIMARY KEY, device_id TEXT NOT NULL, ts BIGINT NOT NULL, ok INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS audit (id TEXT PRIMARY KEY, ts BIGINT NOT NULL, device_id TEXT, event TEXT NOT NULL, detail TEXT)",
]


class DB:
    def __init__(self, database_url: str, sqlite_path: str) -> None:
        self.pg = database_url.startswith(("postgres://", "postgresql://"))
        self.url = database_url
        self.path = sqlite_path
        self.lock = threading.Lock()
        self._lite: Optional[sqlite3.Connection] = None
        if not self.pg:
            self._lite = sqlite3.connect(sqlite_path, check_same_thread=False)
            self._lite.row_factory = sqlite3.Row
        for s in SCHEMA:
            self.execute(s)

    def _pg_conn(self):
        import psycopg2  # শুধু Postgres ব্যবহার করলে লাগে
        import psycopg2.extras
        return psycopg2.connect(self.url, cursor_factory=psycopg2.extras.RealDictCursor)

    def _run(self, sql: str, params: tuple, fetch: str) -> Any:
        if self.pg:
            conn = self._pg_conn()
            try:
                with conn:
                    with conn.cursor() as cur:
                        cur.execute(sql.replace("?", "%s"), params)
                        if fetch == "one":
                            r = cur.fetchone()
                            return dict(r) if r else None
                        if fetch == "all":
                            return [dict(r) for r in cur.fetchall()]
                        return cur.rowcount
            finally:
                conn.close()
        with self.lock:
            cur = self._lite.execute(sql, params)
            if fetch == "one":
                r = cur.fetchone()
                self._lite.commit()
                return dict(r) if r else None
            if fetch == "all":
                rows = [dict(r) for r in cur.fetchall()]
                self._lite.commit()
                return rows
            self._lite.commit()
            return cur.rowcount

    def execute(self, sql: str, params: tuple = ()) -> int:
        return self._run(sql, params, "none")

    def one(self, sql: str, params: tuple = ()) -> Optional[dict]:
        return self._run(sql, params, "one")

    def all(self, sql: str, params: tuple = ()) -> list:
        return self._run(sql, params, "all")


def now() -> int:
    return int(time.time())
