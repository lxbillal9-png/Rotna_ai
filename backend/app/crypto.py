import hashlib
import hmac
import os

from cryptography.hazmat.primitives.ciphers.aead import AESGCM


def derive_key(master: bytes, label: str) -> bytes:
    """একটি মূল-কী থেকে আলাদা উদ্দেশ্যের জন্য আলাদা কী"""
    return hmac.new(master, label.encode(), hashlib.sha256).digest()


def encrypt(key: bytes, plaintext: bytes, aad: bytes = b"") -> bytes:
    nonce = os.urandom(12)
    return nonce + AESGCM(key).encrypt(nonce, plaintext, aad)


def decrypt(key: bytes, blob: bytes, aad: bytes = b"") -> bytes:
    return AESGCM(key).decrypt(blob[:12], blob[12:], aad)


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sign(secret: bytes, ts: str, nonce: str, method: str, path: str, body: bytes) -> str:
    msg = f"{ts}\n{nonce}\n{method.upper()}\n{path}\n{sha256_hex(body)}".encode()
    return hmac.new(secret, msg, hashlib.sha256).hexdigest()


def consteq(a: str, b: str) -> bool:
    return hmac.compare_digest(a.encode(), b.encode())
