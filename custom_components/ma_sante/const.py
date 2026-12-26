"""Constantes de Ma Santé."""

DOMAIN = "ma_sante"
VERSION = "0.2.0"

CONF_KEY = "key"
CONF_PERSON = "person"
CONF_EXTERNAL_URL = "external_url"

CONF_GOAL_STEPS = "goal_steps"
CONF_GOAL_SLEEP = "goal_sleep"
CONF_GOAL_EXERCISE = "goal_exercise"
DEFAULT_GOALS = {
    CONF_GOAL_STEPS: 8000,
    CONF_GOAL_SLEEP: 8.0,
    CONF_GOAL_EXERCISE: 30,
}

KEEP_DAYS = 400
MAX_WORKOUTS = 50
MAX_BODY = 1024 * 1024

CARD_URL = "/ma_sante/ma-sante-card.js"
