"""Entité de base."""

from __future__ import annotations

from homeassistant.helpers.device_registry import DeviceEntryType, DeviceInfo
from homeassistant.helpers.entity import Entity

from .const import DOMAIN


class MaSanteEntity(Entity):
    """Entité rattachée à une personne."""

    _attr_has_entity_name = True
    _attr_should_poll = False

    def __init__(self, entry, key: str) -> None:
        """Initialiser."""
        self._entry = entry
        self.health = entry.runtime_data
        self._attr_unique_id = f"{entry.entry_id}_{key}"
        self._attr_translation_key = key
        self._attr_device_info = DeviceInfo(
            identifiers={(DOMAIN, entry.entry_id)},
            name=f"Santé {entry.title}",
            manufacturer="Ma Santé",
            model="Health Connect",
            entry_type=DeviceEntryType.SERVICE,
        )

    async def async_added_to_hass(self) -> None:
        """S'abonner aux mises à jour."""
        self.async_on_remove(self.health.async_listen(self.async_write_ha_state))
