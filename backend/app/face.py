"""ফেস ডিটেকশন + ArcFace এম্বেডিং (InsightFace buffalo_s) + 3D ল্যান্ডমার্ক থেকে মাথার কোণ ও চোখের অনুপাত।
বয়স/লিঙ্গ মডিউল ইচ্ছে করেই লোড করা হয় না — শুধু শনাক্তকরণ, চেনা ও ল্যান্ডমার্ক।"""
import threading
from dataclasses import dataclass
from typing import Optional, Tuple

import numpy as np

_RIGHT_EYE = [36, 37, 38, 39, 40, 41]   # iBUG 68-পয়েন্ট বিন্যাস
_LEFT_EYE = [42, 43, 44, 45, 46, 47]


@dataclass
class FaceObs:
    emb: np.ndarray        # নর্মালাইজড ৫১২-মাত্রার ভেক্টর
    yaw: float
    pitch: float
    ear: float
    det_score: float
    height_ratio: float


def eye_aspect_ratio(pts: np.ndarray) -> float:
    def one(ix):
        p = pts[ix][:, :2]
        a = np.linalg.norm(p[1] - p[5])
        b = np.linalg.norm(p[2] - p[4])
        c = np.linalg.norm(p[0] - p[3]) + 1e-6
        return (a + b) / (2.0 * c)
    return float((one(_RIGHT_EYE) + one(_LEFT_EYE)) / 2.0)


class FaceEngine:
    def __init__(self) -> None:
        self._app = None
        self._lock = threading.Lock()

    def _load(self):
        if self._app is None:
            with self._lock:
                if self._app is None:
                    from insightface.app import FaceAnalysis
                    app = FaceAnalysis(
                        name="buffalo_s",
                        allowed_modules=["detection", "recognition", "landmark_3d_68"],
                        providers=["CPUExecutionProvider"],
                    )
                    app.prepare(ctx_id=-1, det_size=(320, 320))
                    self._app = app
        return self._app

    def analyze(self, jpeg: bytes) -> Tuple[Optional[FaceObs], str]:
        import cv2
        img = cv2.imdecode(np.frombuffer(jpeg, np.uint8), cv2.IMREAD_COLOR)
        if img is None:
            return None, "ছবি পড়া যায়নি"
        h, w = img.shape[:2]
        if max(h, w) > 1280 or min(h, w) < 120:
            return None, "ছবির মাপ গ্রহণযোগ্য নয়"
        faces = self._load().get(img)
        if not faces:
            return None, "মুখ পাওয়া যায়নি"
        areas = [(f.bbox[2] - f.bbox[0]) * (f.bbox[3] - f.bbox[1]) for f in faces]
        order = np.argsort(areas)[::-1]
        main = faces[int(order[0])]
        if len(faces) > 1 and areas[int(order[1])] > 0.25 * areas[int(order[0])]:
            return None, "ফ্রেমে একাধিক মুখ"
        if float(main.det_score) < 0.6:
            return None, "মুখ স্পষ্ট নয়"
        hr = float(main.bbox[3] - main.bbox[1]) / h
        if hr < 0.2:
            return None, "মুখ খুব ছোট/দূরে"
        pose = getattr(main, "pose", None)
        lm = getattr(main, "landmark_3d_68", None)
        if pose is None or lm is None:
            return None, "ল্যান্ডমার্ক পাওয়া যায়নি"
        emb = main.normed_embedding if getattr(main, "normed_embedding", None) is not None else main.embedding
        emb = np.asarray(emb, dtype=np.float32)
        emb = emb / (np.linalg.norm(emb) + 1e-9)
        return FaceObs(emb, float(pose[1]), float(pose[0]), eye_aspect_ratio(np.asarray(lm)), float(main.det_score), hr), "ok"


engine = FaceEngine()
