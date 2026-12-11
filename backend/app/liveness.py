"""সক্রিয় (challenge-response) লাইভনেস মূল্যায়ন — বিশুদ্ধ গণিত, ML ছাড়া, তাই আলাদাভাবে পরীক্ষাযোগ্য।
প্রতিটি ফ্রেমের জন্য: yaw/pitch (ডিগ্রি) ও চোখের অনুপাত EAR আগে থেকেই বের করা থাকে।"""
from dataclasses import dataclass
from typing import List, Tuple

import numpy as np


@dataclass
class Obs:
    t_ms: int
    yaw: float
    pitch: float
    ear: float


def _front(obs: List[Obs]) -> Tuple[bool, str]:
    if len(obs) < 3:
        return False, "সামনের ধাপে যথেষ্ট ফ্রেম নেই"
    good = [o for o in obs if abs(o.yaw) <= 18 and abs(o.pitch) <= 22]
    if len(good) < max(3, int(0.6 * len(obs))):
        return False, "সামনের দিকে সোজা তাকাননি"
    return True, "ok"


def _turn(obs: List[Obs], need: float) -> Tuple[bool, str]:
    if len(obs) < 4:
        return False, "মাথা ঘোরানোর ধাপে যথেষ্ট ফ্রেম নেই"
    yaws = np.array([o.yaw for o in obs])
    if float(yaws.max() - yaws.min()) < need:
        return False, "মাথা যথেষ্ট ঘোরেনি"
    return True, "ok"


def _nod(obs: List[Obs], need: float) -> Tuple[bool, str]:
    if len(obs) < 4:
        return False, "মাথা নাড়ার ধাপে যথেষ্ট ফ্রেম নেই"
    p = np.array([o.pitch for o in obs])
    if float(p.max() - p.min()) < need:
        return False, "মাথা যথেষ্ট ওঠা-নামা করেনি"
    return True, "ok"


def _blink(obs: List[Obs], drop: float) -> Tuple[bool, str]:
    if len(obs) < 8:
        return False, "পলকের ধাপে যথেষ্ট ফ্রেম নেই"
    ear = np.array([o.ear for o in obs])
    base = float(np.median(ear))
    if base <= 0.12:
        return False, "চোখ স্পষ্ট নয়"
    closed = ear < base * drop
    n_closed = int(closed.sum())
    # অন্তত ১টি বন্ধ-ফ্রেম, কিন্তু বেশিরভাগ সময় বন্ধ নয় (চোখ বন্ধ করে বসে থাকা নয়), আর খোলা→বন্ধ→খোলা পরিবর্তন থাকতে হবে
    if n_closed < 1 or n_closed > 0.5 * len(obs):
        return False, "পলক ধরা পড়েনি"
    idx = np.where(closed)[0]
    if idx[0] == 0 or idx[-1] == len(obs) - 1:
        return False, "পলকের আগে-পরে চোখ খোলা দেখা যায়নি"
    return True, "ok"


def evaluate(action: str, obs: List[Obs], turn_range: float, nod_range: float, blink_drop: float) -> Tuple[bool, str]:
    obs = sorted(obs, key=lambda o: o.t_ms)
    if action == "front":
        return _front(obs)
    if action == "turn":
        return _turn(obs, turn_range)
    if action == "nod":
        return _nod(obs, nod_range)
    if action == "blink":
        return _blink(obs, blink_drop)
    return False, "অজানা ধাপ"


# প্রতিটি ধাপের সময় (ms) ও ফ্রেম-হার — অ্যাপ এগুলো দিয়ে প্রম্পট ও ক্যাপচার চালায়
ACTION_SPEC = {
    "front": {"ms": 1500, "fps": 4, "text_bn": "সোজা ক্যামেরার দিকে তাকান"},
    "turn": {"ms": 3500, "fps": 5, "text_bn": "মাথা ধীরে একবার ডানে ও একবার বাঁয়ে ঘোরান"},
    "nod": {"ms": 3000, "fps": 5, "text_bn": "মাথা ধীরে একবার ওপরে ও একবার নিচে নাড়ুন"},
    "blink": {"ms": 3500, "fps": 10, "text_bn": "সোজা তাকিয়ে স্বাভাবিকভাবে ২-৩ বার চোখ পিটপিট করুন"},
}


def expected_frames(action: str) -> int:
    s = ACTION_SPEC[action]
    return int(s["ms"] / 1000.0 * s["fps"])
