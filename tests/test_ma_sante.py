"""Tests de bout en bout : association, envoi chiffré, capteurs, carte."""
from datetime import timedelta
from urllib.parse import parse_qs, urlsplit

import pytest
from homeassistant.setup import async_setup_component
from homeassistant.util import dt as dt_util
from homeassistant.helpers import entity_registry as er

from custom_components.ma_sante import crypto
from custom_components.ma_sante.const import DOMAIN


@pytest.fixture
async def paired(hass, hass_client_no_auth):
    hass.config.internal_url = "http://192.168.1.10:8123"
    assert await async_setup_component(hass, DOMAIN, {})
    r = await hass.config_entries.flow.async_init(DOMAIN, context={"source": "user"})
    r = await hass.config_entries.flow.async_configure(
        r["flow_id"], {"name": "Alex", "external_url": "http://x"}
    )
    assert r["errors"] == {"external_url": "url"}
    r = await hass.config_entries.flow.async_configure(
        r["flow_id"], {"name": "Alex", "external_url": "https://ha.exemple.fr/"}
    )
    assert r["step_id"] == "pair"
    code = next(k for k in r["data_schema"].schema if k == "code").default()
    q = {k: v[0] for k, v in parse_qs(urlsplit(code).query).items()}
    assert q["e"] == "https://ha.exemple.fr" and q["l"] == "http://192.168.1.10:8123"
    r = await hass.config_entries.flow.async_configure(r["flow_id"], {})
    await hass.async_block_till_done()
    client = await hass_client_no_auth()

    async def send(message, key=q["k"]):
        env = crypto.encrypt(key, message, crypto.AAD_REQUEST)
        resp = await client.post(q["w"], json=env)
        if resp.status != 200:
            return resp.status
        reply = crypto.decrypt(q["k"], await resp.json(), crypto.AAD_RESPONSE)
        assert reply["re"] == env["n"]
        await hass.async_block_till_done()
        return reply

    return r["result"], send


def state(hass, entry, key, platform="sensor"):
    eid = er.async_get(hass).async_get_entity_id(platform, DOMAIN, f"{entry.entry_id}_{key}")
    return hass.states.get(eid) if eid else None


def message(**kw):
    now = dt_util.now()
    t = now.timestamp()
    return {
        "type": "sync", "sent_at": t, "device": "Galaxy S24", "window_start": t - 7 * 86400,
        "days": {now.date().isoformat(): {"steps": 9001, "distance_m": 6400.5, "hr_rest": 58, "bad": 1, "floors": -3}, "nope": {}},
        "sleep": {now.date().isoformat(): {"start": t - 30000, "end": t - 1200, "source": "Samsung Health",
            "stages": [[t - 30000, t - 20000, "light"], [t - 20000, t - 10800, "deep"], [t - 10800, t - 7200, "awake"], [t - 7200, t - 1200, "rem"], ["x"], [1, 2, ["l"]]]}},
        "latest": {"heart_rate": {"v": 71, "t": t - 60}, "weight": {"v": float("1e999"), "t": t}},
        "hr_points": [[t - 600, 70], [t, 71]],
        "workouts": [{"id": "a", "type": "Course", "start": t - 5000, "end": t - 3200, "distance_m": 5000}],
        **kw,
    }


async def test_sync(hass, paired, hass_ws_client):
    entry, send = paired
    assert state(hass, entry, "steps").state == "0"
    assert state(hass, entry, "distance") is None
    assert (await send({"type": "ping", "sent_at": dt_util.utcnow().timestamp()}))["ok"]
    m = message()
    assert (await send(m))["ok"]
    assert state(hass, entry, "steps").state == "9001"
    assert float(state(hass, entry, "distance").state) == pytest.approx(6.4005)
    assert state(hass, entry, "floors") is None
    assert state(hass, entry, "weight") is None
    assert state(hass, entry, "heart_rate").state == "71"
    assert float(state(hass, entry, "sleep").state) == pytest.approx(420 / 60, abs=0.02)
    assert state(hass, entry, "last_workout").state == "Course"
    assert state(hass, entry, "steps_goal", "binary_sensor").state == "on"
    # rejeu, horloge fausse, mauvaise clé
    assert (await send(m))["error"] == "old"
    assert (await send({"type": "sync", "sent_at": 1}))["error"] == "clock"
    assert await send(message(), crypto.new_key()) == 400
    # carte
    ws = await hass_ws_client(hass)
    await ws.send_json({"id": 1, "type": "ma_sante/list"})
    assert (await ws.receive_json())["result"][0]["name"] == "Alex"
    await ws.send_json({"id": 2, "type": "ma_sante/subscribe", "entry_id": entry.entry_id})
    assert (await ws.receive_json())["success"]
    ev = (await ws.receive_json())["event"]
    assert len(ev["history"]) == 30 and ev["history"][-1]["steps"] == 9001
    # séance supprimée sur le téléphone, puis envoi vide
    assert (await send(message(workouts=[])))["ok"]
    assert (await ws.receive_json())["event"]["workouts"] == []
    # rechargement : les données restent
    await hass.config_entries.async_reload(entry.entry_id)
    await hass.async_block_till_done()
    assert state(hass, entry, "steps").state == "9001"


async def test_midnight(hass, paired, freezer):
    entry, send = paired
    await send(message())
    freezer.tick(timedelta(days=1))
    entry.runtime_data.async_notify()
    await hass.async_block_till_done()
    assert state(hass, entry, "steps").state == "0"
    assert state(hass, entry, "sleep").state != "unknown"


async def test_options(hass, paired):
    entry, _ = paired
    r = await hass.config_entries.options.async_init(entry.entry_id)
    r = await hass.config_entries.options.async_configure(r["flow_id"], {"next_step_id": "settings"})
    r = await hass.config_entries.options.async_configure(
        r["flow_id"], {"goal_steps": 10000, "goal_sleep": 7.5, "goal_exercise": 20})
    await hass.async_block_till_done()
    assert entry.options["goal_steps"] == 10000
    r = await hass.config_entries.options.async_init(entry.entry_id)
    r = await hass.config_entries.options.async_configure(r["flow_id"], {"next_step_id": "pair"})
    assert r["step_id"] == "pair"
    assert await hass.config_entries.async_remove(entry.entry_id)
