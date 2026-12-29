"""Données de santé d'une personne : nettoyage, fusion, stockage."""

from __future__ import annotations

from collections.abc import Callable
from datetime import date, datetime, timedelta
import math
from typing import Any

from homeassistant.core import CALLBACK_TYPE, HomeAssistant, callback
from homeassistant.helpers.storage import Store
from homeassistant.util import dt as dt_util

from .const import DOMAIN, KEEP_DAYS, MAX_WORKOUTS

DAY_FIELDS = {
    "steps",
    "distance_m",
    "active_kcal",
    "total_kcal",
    "floors",
    "exercise_min",
    "hr_min",
    "hr_max",
    "hr_avg",
    "hr_rest",
}
LATEST_FIELDS = {
    "heart_rate",
    "hrv",
    "spo2",
    "weight",
    "body_fat",
    "bp_sys",
    "bp_dia",
    "resp",
    "temp",
}
STAGES = {"awake", "light", "deep", "rem", "sleeping"}
ASLEEP = STAGES - {"awake"}


def _number(value: Any) -> float | None:
    """Nombre positif et fini, sinon None."""
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    return value if math.isfinite(value) and 0 <= value < 1e11 else None


def _day(value: Any) -> str | None:
    try:
        return date.fromisoformat(value).isoformat()
    except (TypeError, ValueError):
        return None


def _text(value: Any, limit: int = 80) -> str | None:
    return value[:limit] if isinstance(value, str) and value else None


def _items(value: Any) -> list[tuple[Any, Any]]:
    return list(value.items()) if isinstance(value, dict) else []


def _list(value: Any) -> list[Any]:
    return value if isinstance(value, list) else []


def clean_sleep(raw: Any) -> dict[str, Any] | None:
    """Valider une nuit et calculer les durées en minutes."""
    if not isinstance(raw, dict):
        return None
    start, end = _number(raw.get("start")), _number(raw.get("end"))
    if start is None or end is None or end <= start:
        return None
    raw_stages = []
    for item in _list(raw.get("stages"))[:2000]:
        if not isinstance(item, list) or len(item) != 3:
            continue
        s_start, s_end, name = _number(item[0]), _number(item[1]), item[2]
        if s_start is None or s_end is None or s_end <= s_start:
            continue
        if not isinstance(name, str) or name not in STAGES:
            continue
        # Ignorer les phases hors de la nuit principale [start, end]
        s_start = max(s_start, start)
        s_end = min(s_end, end)
        if s_end <= s_start:
            continue
        raw_stages.append([s_start, s_end, name])
    raw_stages.sort()
    stages = []
    totals = dict.fromkeys(STAGES, 0.0)
    prev_end = start
    for s_start, s_end, name in raw_stages:
        # Éviter tout double comptage si deux phases se chevauchent
        s_start = max(s_start, prev_end)
        if s_end <= s_start:
            continue
        stages.append([s_start, s_end, name])
        totals[name] += (s_end - s_start) / 60
        prev_end = s_end
    if not stages:
        stages = [[start, end, "sleeping"]]
        totals["sleeping"] = (end - start) / 60
    detailed = totals["light"] + totals["deep"] + totals["rem"] > 0
    return {
        "start": start,
        "end": end,
        "source": _text(raw.get("source")),
        "stages": stages,
        "total": round(sum(totals[s] for s in ASLEEP)),
        # Sans détail des phases, mieux vaut « inconnu » que 0 minute.
        "deep": round(totals["deep"]) if detailed else None,
        "light": round(totals["light"]) if detailed else None,
        "rem": round(totals["rem"]) if detailed else None,
        "awake": round(totals["awake"]) if detailed else None,
    }


def clean_workout(raw: Any) -> dict[str, Any] | None:
    """Valider une séance."""
    if not isinstance(raw, dict):
        return None
    uid, start, end = _text(raw.get("id")), _number(raw.get("start")), _number(raw.get("end"))
    if uid is None or start is None or end is None or end < start:
        return None
    return {
        "id": uid,
        "type": _text(raw.get("type")) or "Séance",
        "title": _text(raw.get("title")),
        "start": start,
        "end": end,
        "distance_m": _number(raw.get("distance_m")),
        "kcal": _number(raw.get("kcal")),
        "hr_avg": _number(raw.get("hr_avg")),
        "source": _text(raw.get("source")),
    }


def empty() -> dict[str, Any]:
    """Structure vide."""
    return {
        "days": {},
        "sleep": {},
        "latest": {},
        "hr_points": [],
        "workouts": [],
        "last_sync": None,
        "last_sent_at": 0,
        "device": None,
    }


def merge(data: dict[str, Any], message: dict[str, Any], today: date) -> None:
    """Fusionner un envoi du téléphone dans les données."""
    for key, raw in _items(message.get("days")):
        if (day := _day(key)) and isinstance(raw, dict):
            values = {k: _number(v) for k, v in raw.items() if k in DAY_FIELDS}
            data["days"][day] = {k: v for k, v in values.items() if v is not None}
    for key, raw in _items(message.get("sleep")):
        if (day := _day(key)) and (night := clean_sleep(raw)):
            data["sleep"][day] = night
    for key, raw in _items(message.get("latest")):
        if key not in LATEST_FIELDS or not isinstance(raw, dict):
            continue
        value, when = _number(raw.get("v")), _number(raw.get("t"))
        if value is None or when is None:
            continue
        if when >= data["latest"].get(key, {}).get("t", 0):
            data["latest"][key] = {"v": value, "t": when}
    if isinstance(message.get("hr_points"), list):
        data["hr_points"] = sorted(
            [p[0], p[1]]
            for p in message["hr_points"][:1500]
            if isinstance(p, list)
            and len(p) == 2
            and _number(p[0]) is not None
            and _number(p[1]) is not None
        )
    if isinstance(message.get("workouts"), list):
        # Le téléphone renvoie toute la période : une séance absente a été supprimée.
        since = _number(message.get("window_start")) or 0
        kept = {w["id"]: w for w in data["workouts"] if w["start"] < since}
        for raw in message["workouts"]:
            if workout := clean_workout(raw):
                kept[workout["id"]] = workout
        data["workouts"] = sorted(kept.values(), key=lambda w: w["start"], reverse=True)[
            :MAX_WORKOUTS
        ]
    limit = (today - timedelta(days=KEEP_DAYS)).isoformat()
    for section in ("days", "sleep"):
        data[section] = {k: v for k, v in sorted(data[section].items()) if k >= limit}
    # Les phases détaillées ne servent que pour les nuits récentes.
    old = (today - timedelta(days=30)).isoformat()
    for day, night in data["sleep"].items():
        if day < old:
            night["stages"] = []


class HealthData:
    """Données d'une personne et abonnés à prévenir."""

    def __init__(self, hass: HomeAssistant, entry_id: str) -> None:
        """Initialiser."""
        self.hass = hass
        self._store: Store[dict[str, Any]] = Store(
            hass, 1, f"{DOMAIN}.{entry_id}", private=True
        )
        self.data = empty()
        self._listeners: set[CALLBACK_TYPE] = set()

    async def async_load(self) -> None:
        """Charger depuis le disque."""
        if stored := await self._store.async_load():
            self.data = {**empty(), **stored}
            # Nettoyer les nuits déjà stockées (ex. phases hors fenêtre ou doublons).
            cleaned = {}
            for day, raw in _items(self.data.get("sleep")):
                if (d := _day(day)) and (night := clean_sleep(raw)):
                    cleaned[d] = night
            self.data["sleep"] = cleaned

    async def async_save_now(self) -> None:
        """Enregistrer tout de suite."""
        await self._store.async_save(self.data)

    async def async_remove(self) -> None:
        """Effacer du disque."""
        await self._store.async_remove()

    @callback
    def async_apply(self, message: dict[str, Any], sent_at: float) -> None:
        """Appliquer un envoi du téléphone."""
        merge(self.data, message, dt_util.now().date())
        self.data["last_sent_at"] = sent_at
        self.data["last_sync"] = dt_util.utcnow().timestamp()
        self.data["device"] = _text(message.get("device")) or self.data["device"]
        self._store.async_delay_save(lambda: self.data, 10)
        self.async_notify()

    @callback
    def async_notify(self) -> None:
        """Prévenir les entités et les cartes."""
        for listener in list(self._listeners):
            listener()

    @callback
    def async_listen(self, listener: CALLBACK_TYPE) -> Callable[[], None]:
        """S'abonner aux mises à jour."""
        self._listeners.add(listener)
        return lambda: self._listeners.discard(listener)

    @property
    def today(self) -> dict[str, Any]:
        """Valeurs du jour (vides tant que le téléphone n'a rien envoyé)."""
        return self.data["days"].get(dt_util.now().date().isoformat(), {})

    @property
    def last_night(self) -> dict[str, Any] | None:
        """Dernière nuit, si elle date d'aujourd'hui ou d'hier."""
        today = dt_util.now().date()
        for day in (today, today - timedelta(days=1)):
            if night := self.data["sleep"].get(day.isoformat()):
                return night
        return None

    def latest(self, key: str) -> float | None:
        """Dernière mesure connue."""
        return self.data["latest"].get(key, {}).get("v")

    def latest_time(self, key: str) -> datetime | None:
        """Heure de la dernière mesure."""
        if (when := self.data["latest"].get(key, {}).get("t")) is None:
            return None
        return dt_util.utc_from_timestamp(when)
