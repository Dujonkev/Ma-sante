"""Capteurs de santé."""

from __future__ import annotations

from collections.abc import Callable
from dataclasses import dataclass
from datetime import datetime
from typing import Any

from homeassistant.components.sensor import (
    SensorDeviceClass,
    SensorEntity,
    SensorEntityDescription,
    SensorStateClass,
)
from homeassistant.const import (
    PERCENTAGE,
    EntityCategory,
    UnitOfEnergy,
    UnitOfLength,
    UnitOfMass,
    UnitOfPressure,
    UnitOfTemperature,
    UnitOfTime,
)
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback
from homeassistant.util import dt as dt_util

from . import MaSanteEntry
from .entity import MaSanteEntity
from .store import HealthData

BPM = "bpm"


@dataclass(frozen=True, kw_only=True)
class HealthSensor(SensorEntityDescription):
    """Description d'un capteur."""

    value: Callable[[HealthData], Any]
    # None : toujours créé. Sinon créé dès qu'une donnée existe.
    exists: Callable[[HealthData], bool] | None = None
    attributes: Callable[[HealthData], dict[str, Any]] | None = None


def _daily(key: str, field: str, *, optional: bool = True, **kwargs: Any) -> HealthSensor:
    """Compteur remis à zéro à minuit."""
    return HealthSensor(
        key=key,
        state_class=SensorStateClass.TOTAL_INCREASING,
        value=lambda h: h.today.get(field, 0),
        exists=(lambda h: any(field in d for d in h.data["days"].values()))
        if optional
        else None,
        **kwargs,
    )


def _day_value(key: str, field: str) -> HealthSensor:
    """Statistique cardiaque du jour."""
    return HealthSensor(
        key=key,
        native_unit_of_measurement=BPM,
        state_class=SensorStateClass.MEASUREMENT,
        suggested_display_precision=0,
        value=lambda h: h.today.get(field),
        exists=lambda h: any(field in d for d in h.data["days"].values()),
    )


def _latest(key: str, field: str, **kwargs: Any) -> HealthSensor:
    """Dernière mesure."""
    return HealthSensor(
        key=key,
        state_class=SensorStateClass.MEASUREMENT,
        value=lambda h: h.latest(field),
        exists=lambda h: field in h.data["latest"],
        attributes=lambda h: {"mesure": h.latest_time(field)},
        **kwargs,
    )


def _sleep(key: str, field: str, *, optional: bool = True) -> HealthSensor:
    """Durée de la dernière nuit."""
    return HealthSensor(
        key=key,
        device_class=SensorDeviceClass.DURATION,
        native_unit_of_measurement=UnitOfTime.MINUTES,
        suggested_unit_of_measurement=UnitOfTime.HOURS,
        suggested_display_precision=1,
        state_class=SensorStateClass.MEASUREMENT,
        value=lambda h: (h.last_night or {}).get(field),
        exists=(lambda h: any(n.get(field) is not None for n in h.data["sleep"].values()))
        if optional
        else None,
    )


def _timestamp(value: float | None) -> datetime | None:
    return None if value is None else dt_util.utc_from_timestamp(value)


def _workout_attributes(health: HealthData) -> dict[str, Any]:
    if not health.data["workouts"]:
        return {}
    last = health.data["workouts"][0]
    return {
        "titre": last["title"],
        "debut": _timestamp(last["start"]),
        "duree_min": round((last["end"] - last["start"]) / 60),
        "distance_km": round(last["distance_m"] / 1000, 2) if last["distance_m"] else None,
        "calories": round(last["kcal"]) if last["kcal"] else None,
        "fc_moyenne": last["hr_avg"],
        "source": last["source"],
    }


SENSORS: tuple[HealthSensor, ...] = (
    _daily("steps", "steps", optional=False, native_unit_of_measurement="pas"),
    _daily(
        "distance",
        "distance_m",
        device_class=SensorDeviceClass.DISTANCE,
        native_unit_of_measurement=UnitOfLength.METERS,
        suggested_unit_of_measurement=UnitOfLength.KILOMETERS,
        suggested_display_precision=2,
    ),
    _daily(
        "active_calories",
        "active_kcal",
        native_unit_of_measurement=UnitOfEnergy.KILO_CALORIE,
        suggested_display_precision=0,
    ),
    _daily(
        "total_calories",
        "total_kcal",
        native_unit_of_measurement=UnitOfEnergy.KILO_CALORIE,
        suggested_display_precision=0,
    ),
    _daily("floors", "floors", native_unit_of_measurement="étages", suggested_display_precision=0),
    _daily(
        "exercise",
        "exercise_min",
        device_class=SensorDeviceClass.DURATION,
        native_unit_of_measurement=UnitOfTime.MINUTES,
        suggested_display_precision=0,
    ),
    _sleep("sleep", "total", optional=False),
    _sleep("sleep_deep", "deep"),
    _sleep("sleep_light", "light"),
    _sleep("sleep_rem", "rem"),
    _sleep("sleep_awake", "awake"),
    HealthSensor(
        key="sleep_start",
        device_class=SensorDeviceClass.TIMESTAMP,
        value=lambda h: _timestamp((h.last_night or {}).get("start")),
        exists=lambda h: bool(h.data["sleep"]),
    ),
    HealthSensor(
        key="sleep_end",
        device_class=SensorDeviceClass.TIMESTAMP,
        value=lambda h: _timestamp((h.last_night or {}).get("end")),
        exists=lambda h: bool(h.data["sleep"]),
    ),
    HealthSensor(
        key="heart_rate",
        native_unit_of_measurement=BPM,
        state_class=SensorStateClass.MEASUREMENT,
        suggested_display_precision=0,
        value=lambda h: h.latest("heart_rate"),
        attributes=lambda h: {"mesure": h.latest_time("heart_rate")},
    ),
    _day_value("heart_rate_min", "hr_min"),
    _day_value("heart_rate_max", "hr_max"),
    _day_value("heart_rate_avg", "hr_avg"),
    _day_value("heart_rate_rest", "hr_rest"),
    _latest(
        "hrv",
        "hrv",
        native_unit_of_measurement=UnitOfTime.MILLISECONDS,
        suggested_display_precision=0,
    ),
    _latest("spo2", "spo2", native_unit_of_measurement=PERCENTAGE, suggested_display_precision=0),
    _latest(
        "weight",
        "weight",
        device_class=SensorDeviceClass.WEIGHT,
        native_unit_of_measurement=UnitOfMass.KILOGRAMS,
        suggested_display_precision=1,
    ),
    _latest(
        "body_fat", "body_fat", native_unit_of_measurement=PERCENTAGE, suggested_display_precision=1
    ),
    _latest(
        "blood_pressure_systolic",
        "bp_sys",
        native_unit_of_measurement=UnitOfPressure.MMHG,
        suggested_display_precision=0,
    ),
    _latest(
        "blood_pressure_diastolic",
        "bp_dia",
        native_unit_of_measurement=UnitOfPressure.MMHG,
        suggested_display_precision=0,
    ),
    _latest(
        "respiratory_rate",
        "resp",
        native_unit_of_measurement="resp/min",
        suggested_display_precision=0,
    ),
    _latest(
        "body_temperature",
        "temp",
        device_class=SensorDeviceClass.TEMPERATURE,
        native_unit_of_measurement=UnitOfTemperature.CELSIUS,
        suggested_display_precision=1,
    ),
    HealthSensor(
        key="last_workout",
        value=lambda h: h.data["workouts"][0]["type"] if h.data["workouts"] else None,
        exists=lambda h: bool(h.data["workouts"]),
        attributes=_workout_attributes,
    ),
    HealthSensor(
        key="last_sync",
        device_class=SensorDeviceClass.TIMESTAMP,
        entity_category=EntityCategory.DIAGNOSTIC,
        value=lambda h: _timestamp(h.data["last_sync"]),
        attributes=lambda h: {"telephone": h.data["device"]},
    ),
)


async def async_setup_entry(
    hass: HomeAssistant,
    entry: MaSanteEntry,
    async_add_entities: AddConfigEntryEntitiesCallback,
) -> None:
    """Créer les capteurs, puis les suivants quand leurs données arrivent."""
    health = entry.runtime_data
    known: set[str] = set()

    @callback
    def add_new() -> None:
        new = [
            d
            for d in SENSORS
            if d.key not in known and (d.exists is None or d.exists(health))
        ]
        if new:
            known.update(d.key for d in new)
            async_add_entities(MaSanteSensor(entry, d) for d in new)

    add_new()
    entry.async_on_unload(health.async_listen(add_new))


class MaSanteSensor(MaSanteEntity, SensorEntity):
    """Un capteur de santé."""

    entity_description: HealthSensor

    def __init__(self, entry: MaSanteEntry, description: HealthSensor) -> None:
        """Initialiser."""
        super().__init__(entry, description.key)
        self.entity_description = description

    @property
    def native_value(self) -> Any:
        """Valeur actuelle."""
        return self.entity_description.value(self.health)

    @property
    def extra_state_attributes(self) -> dict[str, Any] | None:
        """Attributs."""
        if self.entity_description.attributes is None:
            return None
        return self.entity_description.attributes(self.health)
