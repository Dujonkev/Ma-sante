"""Objectifs atteints, pratiques dans les automatisations."""

from __future__ import annotations

from homeassistant.components.binary_sensor import BinarySensorEntity
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from . import MaSanteEntry
from .const import CONF_GOAL_STEPS, DEFAULT_GOALS
from .entity import MaSanteEntity


async def async_setup_entry(
    hass: HomeAssistant,
    entry: MaSanteEntry,
    async_add_entities: AddConfigEntryEntitiesCallback,
) -> None:
    """Créer les entités."""
    async_add_entities([StepsGoal(entry, "steps_goal")])


class StepsGoal(MaSanteEntity, BinarySensorEntity):
    """Objectif de pas atteint aujourd'hui."""

    @property
    def is_on(self) -> bool:
        """Vrai si l'objectif est atteint."""
        return self.health.today.get("steps", 0) >= self._goal

    @property
    def _goal(self) -> float:
        return self._entry.options.get(CONF_GOAL_STEPS, DEFAULT_GOALS[CONF_GOAL_STEPS])

    @property
    def extra_state_attributes(self) -> dict[str, float]:
        """Afficher l'objectif."""
        return {"objectif": self._goal}
