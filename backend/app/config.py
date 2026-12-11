"""সব সেটিং পরিবেশ-চলক (environment variable) থেকে আসে। কোনো গোপন তথ্য কোডে/ZIP-এ নেই।"""
import base64
import os


def _req(name: str) -> str:
    v = os.environ.get(name, "").strip()
    if not v:
        raise RuntimeError(f"পরিবেশ-চলক {name} সেট করা নেই")
    return v


def _float(name: str, d: float) -> float:
    try:
        return float(os.environ.get(name, d))
    except ValueError:
        return d


def _int(name: str, d: int) -> int:
    try:
        return int(os.environ.get(name, d))
    except ValueError:
        return d


class Settings:
    def __init__(self) -> None:
        # ৩২ বাইট এলোমেলো মান, base64 আকারে (SERVER_KEY): টেমপ্লেট ও ডিভাইস-সিক্রেট এনক্রিপশনের মূল-কী
        raw = base64.b64decode(_req("SERVER_KEY"))
        if len(raw) < 32:
            raise RuntimeError("SERVER_KEY কমপক্ষে ৩২ বাইট (base64) হতে হবে")
        self.server_key = raw[:32]
        # প্রথম ডিভাইস নিবন্ধন ও ফেস রিসেটের জন্য মালিকের গোপন কোড
        self.setup_code = _req("ADMIN_SETUP_CODE")
        if len(self.setup_code) < 10:
            raise RuntimeError("ADMIN_SETUP_CODE কমপক্ষে ১০ অক্ষরের হতে হবে")
        self.database_url = os.environ.get("DATABASE_URL", "").strip()
        self.sqlite_path = os.environ.get("SQLITE_PATH", "ratna_face.db")
        # ArcFace কোসাইন সাদৃশ্যের সীমা — বেশি = কড়া (FAR কম, FRR বেশি)
        self.match_threshold = _float("MATCH_THRESHOLD", 0.45)
        self.session_ttl_hours = _int("SESSION_TTL_HOURS", 12)
        self.challenge_ttl_s = _int("CHALLENGE_TTL_S", 120)
        self.max_failed_per_10min = _int("MAX_FAILED_PER_10MIN", 5)
        # লাইভনেস সীমা (বাস্তব ফোনে পরীক্ষা করে ঠিক করুন)
        self.turn_yaw_range = _float("TURN_YAW_RANGE_DEG", 22.0)
        self.nod_pitch_range = _float("NOD_PITCH_RANGE_DEG", 12.0)
        self.blink_drop_ratio = _float("BLINK_DROP_RATIO", 0.72)
        self.max_frames = _int("MAX_FRAMES", 80)
        self.max_body_bytes = _int("MAX_BODY_BYTES", 6 * 1024 * 1024)


_settings = None


def get() -> Settings:
    global _settings
    if _settings is None:
        _settings = Settings()
    return _settings
