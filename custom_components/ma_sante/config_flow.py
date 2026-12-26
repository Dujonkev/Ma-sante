"""Ajout d'une personne et association du téléphone par QR code."""

from __future__ import annotations

from typing import Any
from urllib.parse import urlencode, urlsplit

import voluptuous as vol

from homeassistant.components import webhook
from homeassistant.config_entries import (
    ConfigEntry,
    ConfigFlow,
    ConfigFlowResult,
    OptionsFlow,
)
from homeassistant.const import CONF_NAME, CONF_WEBHOOK_ID
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import selector
from homeassistant.helpers.network import NoURLAvailableError, get_url

from . import crypto
from .const import (
    CONF_EXTERNAL_URL,
    CONF_GOAL_EXERCISE,
    CONF_GOAL_SLEEP,
    CONF_GOAL_STEPS,
    CONF_KEY,
    CONF_PERSON,
    DEFAULT_GOALS,
    DOMAIN,
)


def _url(hass: HomeAssistant, **kwargs: Any) -> str:
    try:
        return get_url(hass, **kwargs)
    except NoURLAvailableError:
        return ""


def _external(hass: HomeAssistant) -> str:
    return _url(hass, allow_internal=False, allow_ip=False, require_ssl=True)


def _valid_url(value: str) -> bool:
    try:
        parts = urlsplit(value)
    except ValueError:
        return False
    return parts.scheme == "https" and bool(parts.hostname)


def pairing_code(
    hass: HomeAssistant, name: str, webhook_id: str, key: str, external: str
) -> str:
    """Contenu du QR code lu par l'appli."""
    internal = _url(hass, allow_external=False, allow_cloud=False)
    return "masante://pair?" + urlencode(
        {
            "n": name,
            "w": webhook.async_generate_path(webhook_id),
            "k": key,
            "e": external.rstrip("/"),
            "l": internal.rstrip("/"),
        }
    )


def _qr_schema(code: str) -> vol.Schema:
    return vol.Schema(
        {
            vol.Optional("qr"): selector.QrCodeSelector(
                selector.QrCodeSelectorConfig(
                    data=code,
                    scale=5,
                    error_correction_level=selector.QrErrorCorrectionLevel.LOW,
                )
            ),
            vol.Optional("code", default=code): selector.TextSelector(
                selector.TextSelectorConfig(multiline=True)
            ),
        }
    )


def _number(minimum: float, maximum: float, step: float, unit: str) -> selector.NumberSelector:
    return selector.NumberSelector(
        selector.NumberSelectorConfig(
            min=minimum,
            max=maximum,
            step=step,
            unit_of_measurement=unit,
            mode=selector.NumberSelectorMode.BOX,
        )
    )


PERSON = selector.EntitySelector(selector.EntitySelectorConfig(domain="person"))
URL = selector.TextSelector(selector.TextSelectorConfig(type=selector.TextSelectorType.URL))


class MaSanteConfigFlow(ConfigFlow, domain=DOMAIN):
    """Ajouter une personne."""

    VERSION = 1

    def __init__(self) -> None:
        """Initialiser."""
        self._name = ""
        self._data: dict[str, Any] = {}
        self._options: dict[str, Any] = {}

    @staticmethod
    @callback
    def async_get_options_flow(config_entry: ConfigEntry) -> MaSanteOptionsFlow:
        """Options."""
        return MaSanteOptionsFlow()

    async def async_step_user(
        self, user_input: dict[str, Any] | None = None
    ) -> ConfigFlowResult:
        """Nom, personne et adresse."""
        errors: dict[str, str] = {}
        if user_input is not None:
            name = user_input[CONF_NAME].strip()
            external = user_input.get(CONF_EXTERNAL_URL, "").strip()
            if not name:
                errors[CONF_NAME] = "name"
            elif external and not _valid_url(external):
                errors[CONF_EXTERNAL_URL] = "url"
            else:
                await self.async_set_unique_id(name.casefold())
                self._abort_if_unique_id_configured()
                self._name = name
                self._data = {
                    CONF_WEBHOOK_ID: webhook.async_generate_id(),
                    CONF_KEY: crypto.new_key(),
                }
                self._options = {**DEFAULT_GOALS, CONF_EXTERNAL_URL: external}
                if person := user_input.get(CONF_PERSON):
                    self._options[CONF_PERSON] = person
                return await self.async_step_pair()

        schema = vol.Schema(
            {
                vol.Required(CONF_NAME): str,
                vol.Optional(CONF_PERSON): PERSON,
                vol.Optional(CONF_EXTERNAL_URL): URL,
            }
        )
        return self.async_show_form(
            step_id="user",
            data_schema=self.add_suggested_values_to_schema(
                schema, user_input or {CONF_EXTERNAL_URL: _external(self.hass)}
            ),
            errors=errors,
        )

    async def async_step_pair(
        self, user_input: dict[str, Any] | None = None
    ) -> ConfigFlowResult:
        """Afficher le QR code."""
        if user_input is not None:
            return self.async_create_entry(
                title=self._name, data=self._data, options=self._options
            )
        code = pairing_code(
            self.hass,
            self._name,
            self._data[CONF_WEBHOOK_ID],
            self._data[CONF_KEY],
            self._options[CONF_EXTERNAL_URL],
        )
        return self.async_show_form(step_id="pair", data_schema=_qr_schema(code))


class MaSanteOptionsFlow(OptionsFlow):
    """Objectifs et nouveau téléphone."""

    async def async_step_init(
        self, user_input: dict[str, Any] | None = None
    ) -> ConfigFlowResult:
        """Menu."""
        return self.async_show_menu(step_id="init", menu_options=["settings", "pair"])

    async def async_step_settings(
        self, user_input: dict[str, Any] | None = None
    ) -> ConfigFlowResult:
        """Objectifs, personne et adresse."""
        errors: dict[str, str] = {}
        if user_input is not None:
            external = user_input.get(CONF_EXTERNAL_URL, "").strip()
            if external and not _valid_url(external):
                errors[CONF_EXTERNAL_URL] = "url"
            else:
                return self.async_create_entry(
                    data={**user_input, CONF_EXTERNAL_URL: external}
                )
        schema = vol.Schema(
            {
                vol.Required(CONF_GOAL_STEPS): _number(500, 100000, 500, "pas"),
                vol.Required(CONF_GOAL_SLEEP): _number(3, 14, 0.25, "h"),
                vol.Required(CONF_GOAL_EXERCISE): _number(5, 600, 5, "min"),
                vol.Optional(CONF_PERSON): PERSON,
                vol.Optional(CONF_EXTERNAL_URL): URL,
            }
        )
        return self.async_show_form(
            step_id="settings",
            data_schema=self.add_suggested_values_to_schema(
                schema, user_input or {**DEFAULT_GOALS, **self.config_entry.options}
            ),
            errors=errors,
        )

    async def async_step_pair(
        self, user_input: dict[str, Any] | None = None
    ) -> ConfigFlowResult:
        """Réafficher le QR code."""
        entry = self.config_entry
        if user_input is not None:
            return self.async_create_entry(data=dict(entry.options))
        code = pairing_code(
            self.hass,
            entry.title,
            entry.data[CONF_WEBHOOK_ID],
            entry.data[CONF_KEY],
            entry.options.get(CONF_EXTERNAL_URL, ""),
        )
        return self.async_show_form(step_id="pair", data_schema=_qr_schema(code))
