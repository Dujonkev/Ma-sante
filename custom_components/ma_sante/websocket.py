"""Commandes websocket utilisées par la carte."""

from __future__ import annotations

from datetime import timedelta
from typing import Any

import voluptuous as vol

from homeassistant.components import websocket_api
from homeassistant.config_entries import ConfigEntry, ConfigEntryState
from homeassistant.core import HomeAssistant, callback
from homeassistant.util import dt as dt_util

from .const import CONF_PERSON, DEFAULT_GOALS, DOMAIN

NIGHT_FIELDS = ("total", "deep", "light", "rem", "awake")


@callback
def async_register_commands(hass: HomeAssistant) -> None:
    """Enregistrer les commandes."""
    websocket_api.async_register_command(hass, ws_list)
    websocket_api.async_register_command(hass, ws_subscribe)


def _person(hass: HomeAssistant, entry: ConfigEntry) -> dict[str, Any]:
    state = hass.states.get(entry.options.get(CONF_PERSON) or "")
    return {
        "entry_id": entry.entry_id,
        "name": entry.title,
        "picture": state.attributes.get("entity_picture") if state else None,
    }


@callback
def snapshot(hass: HomeAssistant, entry: ConfigEntry) -> dict[str, Any]:
    """Tout ce que la carte affiche."""
    health = entry.runtime_data
    data = health.data
    today = dt_util.now().date()
    history = []
    for offset in range(29, -1, -1):
        day = (today - timedelta(days=offset)).isoformat()
        night = data["sleep"].get(day)
        history.append(
            {
                "date": day,
                **data["days"].get(day, {}),
                "sleep": {k: night[k] for k in NIGHT_FIELDS} if night else None,
            }
        )
    return {
        **_person(hass, entry),
        "goals": {k: entry.options.get(k, v) for k, v in DEFAULT_GOALS.items()},
        "history": history,
        "night": health.last_night,
        "latest": data["latest"],
        "hr_points": data["hr_points"],
        "workouts": data["workouts"][:10],
        "last_sync": data["last_sync"],
    }


@callback
@websocket_api.websocket_command({vol.Required("type"): "ma_sante/list"})
def ws_list(
    hass: HomeAssistant,
    connection: websocket_api.ActiveConnection,
    msg: dict[str, Any],
) -> None:
    """Lister les personnes."""
    connection.send_result(
        msg["id"], [_person(hass, e) for e in hass.config_entries.async_entries(DOMAIN)]
    )


@callback
@websocket_api.websocket_command(
    {vol.Required("type"): "ma_sante/subscribe", vol.Required("entry_id"): str}
)
def ws_subscribe(
    hass: HomeAssistant,
    connection: websocket_api.ActiveConnection,
    msg: dict[str, Any],
) -> None:
    """Suivre une personne."""
    entry = hass.config_entries.async_get_entry(msg["entry_id"])
    if (
        entry is None
        or entry.domain != DOMAIN
        or entry.state is not ConfigEntryState.LOADED
    ):
        connection.send_error(msg["id"], websocket_api.ERR_NOT_FOUND, "Personne introuvable")
        return

    @callback
    def push() -> None:
        connection.send_event(msg["id"], snapshot(hass, entry))

    connection.subscriptions[msg["id"]] = entry.runtime_data.async_listen(push)
    connection.send_result(msg["id"])
    push()
