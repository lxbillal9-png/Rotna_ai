import base64
import collections
import hashlib
import json
import os
import secrets
import time
import uuid
from typing import List, Optional

import numpy as np
from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel

from . import config as cfg
from . import crypto, liveness
from .db import DB, now
from .face import engine

app = FastAPI(title="Ratna Face Backend", docs_url=None, redoc_url=None, openapi_url=None)
_db: Optional[DB] = None


def db() -> DB:
    global _db
    if _db is None:
        s = cfg.get()
        _db = DB(s.database_url, s.sqlite_path)
    return _db


def _tpl_key() -> bytes:
    return crypto.derive_key(cfg.get().server_key, "face-template-v1")


def _dev_key() -> bytes:
    return crypto.derive_key(cfg.get().server_key, "device-secret-v1")


# ---------------- রেট-লিমিট (মেমরিতে) ----------------
_hits = collections.defaultdict(list)


def rate_limit(key: str, limit: int, window_s: int) -> None:
    t = time.time()
    q = [x for x in _hits[key] if t - x < window_s]
    if len(q) >= limit:
        _hits[key] = q
        raise HTTPException(429, "অনেকবার চেষ্টা হয়েছে, একটু পরে আবার চেষ্টা করুন")
    q.append(t)
    _hits[key] = q


def client_ip(request: Request) -> str:
    xff = request.headers.get("x-forwarded-for", "")
    return (xff.split(",")[0].strip() if xff else (request.client.host if request.client else "?"))


def audit(device_id: Optional[str], event: str, detail: str = "") -> None:
    try:
        db().execute("INSERT INTO audit (id, ts, device_id, event, detail) VALUES (?,?,?,?,?)",
                     (uuid.uuid4().hex, now(), device_id, event, detail[:300]))
    except Exception:
        pass


@app.middleware("http")
async def limit_body(request: Request, call_next):
    cl = request.headers.get("content-length")
    if cl and cl.isdigit() and int(cl) > cfg.get().max_body_bytes:
        return JSONResponse({"detail": "অনুরোধ খুব বড়"}, status_code=413)
    resp = await call_next(request)
    resp.headers["Cache-Control"] = "no-store"
    resp.headers["X-Content-Type-Options"] = "nosniff"
    resp.headers["Strict-Transport-Security"] = "max-age=31536000"
    return resp


# ---------------- অনুরোধ-স্বাক্ষর যাচাই ----------------
async def authenticate(request: Request) -> dict:
    h = request.headers
    did, ts, nonce, sig = h.get("x-device-id", ""), h.get("x-timestamp", ""), h.get("x-nonce", ""), h.get("x-signature", "")
    if not (did and ts and nonce and sig) or len(nonce) < 16 or len(nonce) > 64:
        raise HTTPException(401, "অনুমোদন নেই")
    try:
        if abs(now() - int(ts)) > 60:
            raise HTTPException(401, "সময় মেলেনি")
    except ValueError:
        raise HTTPException(401, "অনুমোদন নেই")
    row = db().one("SELECT * FROM devices WHERE id=? AND revoked=0", (did,))
    if not row:
        raise HTTPException(401, "অনুমোদন নেই")
    try:
        secret = crypto.decrypt(_dev_key(), base64.b64decode(row["secret_enc"]), did.encode())
    except Exception:
        raise HTTPException(401, "অনুমোদন নেই")
    body = await request.body()
    expected = crypto.sign(secret, ts, nonce, request.method, request.url.path, body)
    if not crypto.consteq(expected, sig):
        audit(did, "bad_signature")
        raise HTTPException(401, "অনুমোদন নেই")
    db().execute("DELETE FROM nonces WHERE ts < ?", (now() - 300,))
    if db().execute("INSERT INTO nonces (nonce, ts) VALUES (?,?) ON CONFLICT DO NOTHING", (did + nonce, now())) != 1:
        raise HTTPException(401, "পুনরাবৃত্ত অনুরোধ")
    return row


# ---------------- মডেল ----------------
class RegisterIn(BaseModel):
    setup_code: str
    device_name: str = "android"


class ChallengeIn(BaseModel):
    purpose: str  # enroll | verify


class FrameIn(BaseModel):
    action_idx: int
    t_ms: int
    jpeg_b64: str


class SubmitIn(BaseModel):
    challenge_id: str
    frames: List[FrameIn]
    replace: bool = False
    setup_code: Optional[str] = None


class ResetIn(BaseModel):
    setup_code: str


# ---------------- সাধারণ ----------------
@app.get("/health")
def health():
    return {"ok": True}


@app.post("/v1/device/register")
def register(body: RegisterIn, request: Request):
    s = cfg.get()
    ip = client_ip(request)
    rate_limit("reg:" + ip, 5, 600)
    if not crypto.consteq(body.setup_code, s.setup_code):
        audit(None, "register_bad_code", ip)
        raise HTTPException(403, "সেটআপ কোড ভুল")
    if (db().one("SELECT COUNT(*) AS c FROM devices WHERE revoked=0") or {"c": 0})["c"] >= 5:
        raise HTTPException(409, "ডিভাইসের সীমা পূর্ণ")
    did = uuid.uuid4().hex
    secret = os.urandom(32)
    enc = base64.b64encode(crypto.encrypt(_dev_key(), secret, did.encode())).decode()
    db().execute("INSERT INTO devices (id, secret_enc, name, created_at) VALUES (?,?,?,?)", (did, enc, body.device_name[:40], now()))
    audit(did, "device_registered")
    return {"device_id": did, "device_secret": base64.b64encode(secret).decode()}


@app.get("/v1/status")
async def status(dev: dict = Depends(authenticate)):
    enrolled = db().one("SELECT id FROM face_template WHERE id=1") is not None
    return {"enrolled": enrolled, "liveness": "active_challenge", "threshold": cfg.get().match_threshold}


@app.post("/v1/face/challenge")
async def challenge(body: ChallengeIn, dev: dict = Depends(authenticate)):
    rate_limit("chal:" + dev["id"], 12, 600)
    enrolled = db().one("SELECT id FROM face_template WHERE id=1") is not None
    if body.purpose == "enroll":
        if enrolled:
            pass  # পুনঃনিবন্ধনে সেটআপ কোড লাগবে (submit-এ যাচাই হয়)
        actions = ["front", "turn", "nod", "blink"]
    elif body.purpose == "verify":
        if not enrolled:
            raise HTTPException(409, "এখনো কোনো ফেস নিবন্ধিত নয়")
        rest = ["turn", "nod", "blink"]
        secrets.SystemRandom().shuffle(rest)
        actions = ["front"] + rest[:2]
    else:
        raise HTTPException(400, "ভুল purpose")
    cid = uuid.uuid4().hex
    db().execute("INSERT INTO challenges (id, device_id, purpose, actions, created_at) VALUES (?,?,?,?,?)",
                 (cid, dev["id"], body.purpose, json.dumps(actions), now()))
    spec = [{"name": a, **liveness.ACTION_SPEC[a]} for a in actions]
    return {"challenge_id": cid, "actions": spec, "expires_in": cfg.get().challenge_ttl_s}


def _take_challenge(cid: str, dev: dict, purpose: str):
    row = db().one("SELECT * FROM challenges WHERE id=? AND device_id=?", (cid, dev["id"]))
    if not row or row["purpose"] != purpose:
        raise HTTPException(400, "চ্যালেঞ্জ অবৈধ")
    # একবার ব্যবহারযোগ্য: অ্যাটমিক চিহ্নিতকরণ
    if db().execute("UPDATE challenges SET used=1 WHERE id=? AND used=0", (cid,)) != 1:
        raise HTTPException(400, "চ্যালেঞ্জ আগেই ব্যবহৃত")
    s = cfg.get()
    age = now() - row["created_at"]
    actions = json.loads(row["actions"])
    total_s = sum(liveness.ACTION_SPEC[a]["ms"] for a in actions) / 1000.0
    if age > s.challenge_ttl_s:
        raise HTTPException(400, "চ্যালেঞ্জের সময় শেষ")
    if age < 0.8 * total_s:
        raise HTTPException(400, "খুব দ্রুত জমা — সরাসরি ক্যামেরা থেকে ধাপগুলো সম্পন্ন করুন")
    return actions


def _failed_recently(dev_id: str) -> int:
    r = db().one("SELECT COUNT(*) AS c FROM attempts WHERE device_id=? AND ok=0 AND ts>?", (dev_id, now() - 600))
    return int(r["c"]) if r else 0


def _record(dev_id: str, ok: bool) -> None:
    db().execute("INSERT INTO attempts (id, device_id, ts, ok) VALUES (?,?,?,?)", (uuid.uuid4().hex, dev_id, now(), 1 if ok else 0))


def _analyze(frames: List[FrameIn], actions: List[str]):
    """ফ্রেম বিশ্লেষণ + প্রতি ধাপের লাইভনেস। ফেরত: (ok, reason, observations[(action_idx, FaceObs)])"""
    s = cfg.get()
    if len(frames) > s.max_frames or len(frames) < 8:
        return False, "ফ্রেমের সংখ্যা গ্রহণযোগ্য নয়", []
    per = {i: [] for i in range(len(actions))}
    seen = []
    last_reason = ""
    for f in frames:
        if f.action_idx not in per:
            return False, "ভুল ধাপ", []
        try:
            raw = base64.b64decode(f.jpeg_b64, validate=True)
        except Exception:
            return False, "ছবির তথ্য ভুল", []
        if len(raw) > 400_000:
            return False, "ছবি খুব বড়", []
        obs, why = engine.analyze(raw)
        if obs is None:
            last_reason = why
            continue
        per[f.action_idx].append((f.t_ms, obs))
        seen.append((f.action_idx, obs))
    for i, a in enumerate(actions):
        got = per[i]
        need = max(3, int(0.5 * liveness.expected_frames(a)))
        if len(got) < need:
            return False, f"'{a}' ধাপে যথেষ্ট স্পষ্ট মুখ পাইনি ({last_reason or 'কম ফ্রেম'})", []
        ok, why = liveness.evaluate(a, [liveness.Obs(t, o.yaw, o.pitch, o.ear) for t, o in got],
                                    s.turn_yaw_range, s.nod_pitch_range, s.blink_drop_ratio)
        if not ok:
            return False, why, []
    return True, "ok", seen


def _load_template():
    row = db().one("SELECT template_enc FROM face_template WHERE id=1")
    if not row:
        return None
    raw = crypto.decrypt(_tpl_key(), base64.b64decode(row["template_enc"]), b"face_template_v1")
    d = json.loads(raw)
    cen = np.asarray(d["centroid"], dtype=np.float32)
    ex = [np.asarray(e, dtype=np.float32) for e in d["exemplars"]]
    return cen, ex


def _score(emb: np.ndarray, cen: np.ndarray, ex) -> float:
    return float(max([float(emb @ cen)] + [float(emb @ e) for e in ex]))


@app.post("/v1/face/enroll")
async def enroll(body: SubmitIn, dev: dict = Depends(authenticate)):
    s = cfg.get()
    rate_limit("enr:" + dev["id"], 6, 600)
    exists = db().one("SELECT id FROM face_template WHERE id=1") is not None
    if exists:
        if not (body.replace and body.setup_code and crypto.consteq(body.setup_code, s.setup_code)):
            raise HTTPException(409, "ফেস আগেই নিবন্ধিত; বদলাতে সেটআপ কোড সহ replace লাগবে")
    actions = _take_challenge(body.challenge_id, dev, "enroll")
    ok, why, seen = _analyze(body.frames, actions)
    if not ok:
        audit(dev["id"], "enroll_fail", why)
        return {"ok": False, "reason": why}
    usable = [o for _, o in seen if abs(o.yaw) <= 35 and abs(o.pitch) <= 30]
    if len(usable) < 12:
        return {"ok": False, "reason": "যথেষ্ট ব্যবহারযোগ্য ফ্রেম নেই — আলো ভালো করে আবার চেষ্টা করুন"}
    embs = np.stack([o.emb for o in usable])
    cen = embs.mean(axis=0)
    cen = cen / (np.linalg.norm(cen) + 1e-9)
    sims = embs @ cen
    if float(np.median(sims)) < 0.55 or float((sims >= 0.45).mean()) < 0.8:
        return {"ok": False, "reason": "ফ্রেমগুলো একই ব্যক্তির মনে হচ্ছে না — আবার চেষ্টা করুন"}
    keep = embs[sims >= 0.45]
    order = np.argsort([o.yaw for o in usable])
    pick = [usable[int(i)].emb for i in order[np.linspace(0, len(order) - 1, 6).astype(int)]]
    blob = json.dumps({"centroid": cen.tolist(), "exemplars": [p.tolist() for p in pick]}).encode()
    enc = base64.b64encode(crypto.encrypt(_tpl_key(), blob, b"face_template_v1")).decode()
    db().execute(
        "INSERT INTO face_template (id, template_enc, n_samples, created_at) VALUES (1,?,?,?) "
        "ON CONFLICT (id) DO UPDATE SET template_enc=excluded.template_enc, n_samples=excluded.n_samples, created_at=excluded.created_at",
        (enc, int(len(keep)), now()))
    db().execute("DELETE FROM sessions")
    audit(dev["id"], "enrolled", f"samples={len(keep)}")
    return {"ok": True, "samples": int(len(keep))}


@app.post("/v1/face/verify")
async def verify(body: SubmitIn, dev: dict = Depends(authenticate)):
    s = cfg.get()
    if _failed_recently(dev["id"]) >= s.max_failed_per_10min:
        raise HTTPException(429, "অনেকবার ব্যর্থ — ১০ মিনিট পরে আবার চেষ্টা করুন")
    tpl = _load_template()
    if tpl is None:
        raise HTTPException(409, "এখনো কোনো ফেস নিবন্ধিত নয়")
    actions = _take_challenge(body.challenge_id, dev, "verify")
    ok, why, seen = _analyze(body.frames, actions)
    if not ok:
        _record(dev["id"], False)
        audit(dev["id"], "verify_fail_liveness", why)
        return {"ok": False, "reason": why}
    cen, ex = tpl
    usable = [o for _, o in seen if abs(o.yaw) <= 30 and abs(o.pitch) <= 30]
    if len(usable) < 6:
        _record(dev["id"], False)
        return {"ok": False, "reason": "যথেষ্ট সোজা-মুখ ফ্রেম পাওয়া যায়নি"}
    embs = np.stack([o.emb for o in usable])
    c2 = embs.mean(axis=0)
    c2 = c2 / (np.linalg.norm(c2) + 1e-9)
    if float(((embs @ c2) >= 0.45).mean()) < 0.8:
        _record(dev["id"], False)
        audit(dev["id"], "verify_fail_consistency")
        return {"ok": False, "reason": "ফ্রেমগুলো একই ব্যক্তির নয়"}
    scores = np.array([_score(o.emb, cen, ex) for o in usable])
    med = float(np.median(scores))
    frac = float((scores >= s.match_threshold).mean())
    if med < s.match_threshold or frac < 0.6:
        _record(dev["id"], False)
        audit(dev["id"], "verify_fail_mismatch", f"med={med:.2f} frac={frac:.2f}")
        return {"ok": False, "reason": "মুখ নিবন্ধিত অ্যাডমিনের সঙ্গে মেলেনি"}
    token = secrets.token_urlsafe(32)
    ttl = s.session_ttl_hours * 3600
    db().execute("INSERT INTO sessions (token_hash, device_id, created_at, expires_at) VALUES (?,?,?,?)",
                 (crypto.sha256_hex(token.encode()), dev["id"], now(), now() + ttl))
    _record(dev["id"], True)
    audit(dev["id"], "verify_ok", f"med={med:.2f}")
    return {"ok": True, "session_token": token, "expires_in": ttl}


def _session_ok(request: Request, dev: dict) -> bool:
    auth = request.headers.get("authorization", "")
    if not auth.lower().startswith("bearer "):
        return False
    row = db().one("SELECT * FROM sessions WHERE token_hash=?", (crypto.sha256_hex(auth[7:].strip().encode()),))
    return bool(row and row["device_id"] == dev["id"] and row["expires_at"] > now())


@app.post("/v1/session/check")
async def session_check(request: Request, dev: dict = Depends(authenticate)):
    return {"ok": _session_ok(request, dev)}


@app.post("/v1/session/end")
async def session_end(request: Request, dev: dict = Depends(authenticate)):
    auth = request.headers.get("authorization", "")
    if auth.lower().startswith("bearer "):
        db().execute("DELETE FROM sessions WHERE token_hash=?", (crypto.sha256_hex(auth[7:].strip().encode()),))
    return {"ok": True}


@app.post("/v1/face/reset")
async def reset(body: ResetIn, dev: dict = Depends(authenticate)):
    rate_limit("rst:" + dev["id"], 3, 600)
    if not crypto.consteq(body.setup_code, cfg.get().setup_code):
        raise HTTPException(403, "সেটআপ কোড ভুল")
    db().execute("DELETE FROM face_template WHERE id=1")
    db().execute("DELETE FROM sessions")
    audit(dev["id"], "template_reset")
    return {"ok": True}
