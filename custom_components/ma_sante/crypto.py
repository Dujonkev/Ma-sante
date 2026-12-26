"""Chiffrement AES-256-GCM des échanges avec l'appli Android.

Les données restent illisibles même en HTTP local ou derrière un tunnel.
"""

from __future__ import annotations

import base64
import json
import os
from typing import Any

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

AAD_REQUEST = b"ma_sante:req:1"
AAD_RESPONSE = b"ma_sante:res:1"


class DecryptError(Exception):
    """Message illisible ou falsifié."""


def new_key() -> str:
    """Créer une clé de 256 bits en base64url sans remplissage."""
    return b64encode(os.urandom(32))


def b64encode(raw: bytes) -> str:
    """Encoder en base64url sans remplissage."""
    return base64.urlsafe_b64encode(raw).decode().rstrip("=")


def b64decode(text: str) -> bytes:
    """Décoder du base64url sans remplissage."""
    return base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))


def encrypt(key: str, message: dict[str, Any], aad: bytes) -> dict[str, Any]:
    """Chiffrer un message JSON."""
    nonce = os.urandom(12)
    data = AESGCM(b64decode(key)).encrypt(nonce, json.dumps(message).encode(), aad)
    return {"v": 1, "n": b64encode(nonce), "d": b64encode(data)}


def decrypt(key: str, envelope: Any, aad: bytes) -> dict[str, Any]:
    """Déchiffrer un message JSON."""
    try:
        if envelope["v"] != 1:
            raise DecryptError("version")
        raw = AESGCM(b64decode(key)).decrypt(
            b64decode(envelope["n"]), b64decode(envelope["d"]), aad
        )
        message = json.loads(raw)
    except (InvalidTag, KeyError, TypeError, ValueError) as err:
        raise DecryptError(str(err)) from err
    if not isinstance(message, dict):
        raise DecryptError("format")
    return message
