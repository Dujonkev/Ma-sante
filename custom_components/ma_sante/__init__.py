"""Ma Santé : les données Health Connect du téléphone dans Home Assistant."""

from __future__ import annotations

from datetime import datetime
from http import HTTPStatus
import json
import json
import logging
from pathlib import Path

from aiohttp import web

from homeassistant.components import webhook
from homeassistant.components.frontend import add_extra_js_url
from homeassistant.components.http import StaticPathConfig
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import CONF_WEBHOOK_ID, Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.event import async_track_time_change
from homeassistant.helpers.typing import ConfigType
from homeassistant.util import dt as dt_util

from . import crypto
from .const import CARD_URL, CONF_KEY, DOMAIN, MAX_BODY, VERSION
from .store import HealthData
from .websocket import async_register_commands

_LOGGER = logging.getLogger(__name__)

PLATFORMS = [Platform.BINARY_SENSOR, Platform.SENSOR]
CONFIG_SCHEMA = cv.config_entry_only_config_schema(DOMAIN)

type MaSanteEntry = ConfigEntry[HealthData]


async def async_setup(hass: HomeAssistant, config: ConfigType) -> bool:
    """Publier la carte et les commandes websocket."""
    card = Path(__file__).parent / "frontend" / "ma-sante-card.js"
    await hass.http.async_register_static_paths(
        [StaticPathConfig(CARD_URL, str(card), True)]
    )
    add_extra_js_url(hass, f"{CARD_URL}?v={VERSION}")
    async_register_commands(hass)
    return True


async def async_setup_entry(hass: HomeAssistant, entry: MaSanteEntry) -> bool:
    """Configurer une personne."""
    health = HealthData(hass, entry.entry_id)
    await health.async_load()
    entry.runtime_data = health

    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)

    async def handle(
        hass: HomeAssistant, webhook_id: str, request: web.Request
    ) -> web.Response:
        return await _async_handle_webhook(entry, request)

    webhook.async_register(
        hass,
        DOMAIN,
        f"Ma Santé {entry.title}",
        entry.data[CONF_WEBHOOK_ID],
        handle,
        local_only=False,
        allowed_methods=["POST"],
    )

    @callback
    def midnight(now: datetime) -> None:
        """Remettre les compteurs du jour à zéro."""
        health.async_notify()

    entry.async_on_unload(
        async_track_time_change(hass, midnight, hour=0, minute=0, second=1)
    )
    entry.async_on_unload(entry.add_update_listener(_async_reload))
    return True


async def _async_reload(hass: HomeAssistant, entry: MaSanteEntry) -> None:
    await hass.config_entries.async_reload(entry.entry_id)


async def async_unload_entry(hass: HomeAssistant, entry: MaSanteEntry) -> bool:
    """Décharger une personne."""
    webhook.async_unregister(hass, entry.data[CONF_WEBHOOK_ID])
    await entry.runtime_data.async_save_now()
    return await hass.config_entries.async_unload_platforms(entry, PLATFORMS)


async def async_remove_entry(hass: HomeAssistant, entry: MaSanteEntry) -> None:
    """Effacer les données de santé avec la personne."""
    await HealthData(hass, entry.entry_id).async_remove()


async def _async_handle_webhook(
    entry: MaSanteEntry, request: web.Request
) -> web.Response:
    """Recevoir un envoi chiffré du téléphone."""
    if request.content_length is not None and request.content_length > MAX_BODY:
        return web.Response(status=HTTPStatus.REQUEST_ENTITY_TOO_LARGE)
    key = entry.data[CONF_KEY]
    try:
        # Content-Length peut être absent sur un transfert chunked : plafonner
        # également la lecture effective pour éviter un corps JSON sans limite.
        body = bytearray()
        async for chunk in request.content.iter_chunked(64 * 1024):
            body.extend(chunk)
            if len(body) > MAX_BODY:
                return web.Response(status=HTTPStatus.REQUEST_ENTITY_TOO_LARGE)
        envelope = json.loads(body)
        message = crypto.decrypt(key, envelope, crypto.AAD_REQUEST)
    except (ValueError, crypto.DecryptError):
        _LOGGER.warning("Envoi refusé pour %s : message illisible", entry.title)
        return web.Response(status=HTTPStatus.BAD_REQUEST)

    health = entry.runtime_data
    sent_at = message.get("sent_at")
    now = dt_util.utcnow().timestamp()
    error = None
    if isinstance(sent_at, bool) or not isinstance(sent_at, (int, float)):
        error = "format"
    elif abs(sent_at - now) > 86400:
        error = "clock"
    elif message.get("type") == "sync":
        if sent_at <= health.data["last_sent_at"]:
            error = "old"
        else:
            health.async_apply(message, sent_at)

    reply = {"ok": error is None, "error": error, "name": entry.title, "re": envelope["n"]}
    return web.json_response(crypto.encrypt(key, reply, crypto.AAD_RESPONSE))
