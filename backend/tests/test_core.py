"""ML ছাড়া অংশের পরীক্ষা: python tests/test_core.py"""
import os, sys, base64
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from app import crypto, liveness
from app.liveness import Obs

k = crypto.derive_key(os.urandom(32), "x")
blob = crypto.encrypt(k, b"hello", b"aad")
assert crypto.decrypt(k, blob, b"aad") == b"hello"
try:
    crypto.decrypt(k, blob, b"other"); raise SystemExit("AAD ভুল ধরা পড়েনি")
except Exception as e:
    assert not isinstance(e, SystemExit)
assert crypto.sign(b"s", "1", "n", "post", "/p", b"b") == crypto.sign(b"s", "1", "n", "POST", "/p", b"b")
assert crypto.sign(b"s", "1", "n", "POST", "/p", b"b") != crypto.sign(b"s", "1", "n", "POST", "/p", b"c")

T = dict(turn_range=22.0, nod_range=12.0, blink_drop=0.72)
ev = lambda a, o: liveness.evaluate(a, o, T["turn_range"], T["nod_range"], T["blink_drop"])
still = [Obs(i * 200, 0.0, 0.0, 0.30) for i in range(10)]
assert ev("front", still)[0]
assert not ev("turn", still)[0] and not ev("nod", still)[0] and not ev("blink", still)[0]
turn = [Obs(i * 200, y, 0, 0.3) for i, y in enumerate([0, 10, 20, 28, 15, 0, -12, -25, -10, 0])]
assert ev("turn", turn)[0]
nod = [Obs(i * 200, 0, p, 0.3) for i, p in enumerate([0, 5, 10, 15, 8, 0, -4, -8, 0, 0])]
assert ev("nod", nod)[0]
ears = [0.3] * 4 + [0.12, 0.10] + [0.3] * 6
assert ev("blink", [Obs(i * 100, 0, 0, e) for i, e in enumerate(ears)])[0]
assert not ev("blink", [Obs(i * 100, 0, 0, e) for i, e in enumerate([0.1] * 12)])[0]   # সারাক্ষণ বন্ধ
assert not ev("blink", [Obs(i * 100, 0, 0, e) for i, e in enumerate([0.1, 0.1] + [0.3] * 10)])[0]  # শুরুতেই বন্ধ
print("সব পরীক্ষা পাস")
