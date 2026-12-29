/* Carte Lovelace « Ma Santé » */
const C = { steps: "#22c55e", sleep: "#8b7cf6", exercise: "#f59e0b", heart: "#f43f5e" };
const STAGES = [
  ["awake", "Éveil", "#f59e0b"],
  ["rem", "Paradoxal", "#22b8cf"],
  ["light", "Léger", "#8b7cf6"],
  ["deep", "Profond", "#6152ee"],
];
const SECTIONS = ["rings", "sleep", "heart", "week", "vitals", "workouts"];
const SECTION_LABELS = {
  rings: "Anneaux du jour",
  sleep: "Sommeil",
  heart: "Cœur",
  week: "7 derniers jours",
  vitals: "Mesures",
  workouts: "Séances",
};
const VITALS = [
  ["weight", "Poids", "kg", 1],
  ["body_fat", "Masse grasse", "%", 1],
  ["spo2", "Oxygène", "%", 0],
  ["hrv", "Variabilité", "ms", 0],
  ["resp", "Respiration", "/min", 0],
  ["temp", "Température", "°C", 1],
];

const esc = (v) =>
  String(v == null ? "" : v).replace(
    /[&<>"']/g,
    (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]
  );
const nf = (v, d = 0) => Number(v).toLocaleString("fr-FR", { maximumFractionDigits: d });
const dur = (min) => {
  const m = Math.round(min);
  if (m < 60) return `${m} min`;
  return `${Math.floor(m / 60)} h${m % 60 ? ` ${String(m % 60).padStart(2, "0")}` : ""}`;
};
const hm = (ts) =>
  new Date(ts * 1000).toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" });
const dayMonth = (ts) =>
  new Date(ts * 1000).toLocaleDateString("fr-FR", { day: "numeric", month: "short" });
// Une mesure de plus de 24 h affiche sa date, pour ne pas passer pour une mesure du jour.
const isOld = (ts) => Date.now() / 1000 - ts > 86400;
const when = (ts) => (isOld(ts) ? `le ${dayMonth(ts)}` : `à ${hm(ts)}`);
const ago = (ts) => {
  if (!ts) return "Aucune synchro pour l'instant";
  const m = Math.max(0, Math.round((Date.now() / 1000 - ts) / 60));
  if (m < 1) return "Synchro à l'instant";
  if (m < 60) return `Synchro il y a ${m} min`;
  if (m < 1440) return `Synchro il y a ${Math.round(m / 60)} h`;
  return `Synchro il y a ${Math.round(m / 1440)} j`;
};

const STYLE = `
:host{display:block}
ha-card{--soft:var(--secondary-background-color);--bg:var(--ha-card-background,var(--card-background-color,#fff));padding:16px;container-type:inline-size;overflow:hidden}
ha-card.neon{background:#0b0d18;color:#eef0ff;border:1px solid #2b2f55;
 --primary-text-color:#eef0ff;--secondary-text-color:#a3a9cf;--divider-color:#262a4a;--soft:#151930;--bg:#0b0d18}
ha-card.neon .arc,ha-card.neon .line{filter:drop-shadow(0 0 5px currentColor)}
header{display:flex;align-items:center;gap:12px}
.pic{width:40px;height:40px;border-radius:50%;background:var(--soft) center/cover;display:grid;place-items:center;font-weight:600;flex:none}
.who{min-width:0;flex:1}
.name{font-size:18px;font-weight:600;line-height:1.2;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.sub{font-size:13px;color:var(--secondary-text-color)}
.people{display:flex;flex-wrap:wrap;gap:8px;margin-top:12px}
.people button{font:inherit;font-size:14px;min-height:36px;padding:0 14px;border-radius:18px;border:1px solid var(--divider-color);background:none;color:inherit;cursor:pointer}
.people button[aria-pressed=true]{background:var(--soft);border-color:var(--secondary-text-color);font-weight:600}
.people button:focus-visible{outline:2px solid var(--primary-color);outline-offset:2px}
section{margin-top:20px}
.top{display:flex;justify-content:space-between;align-items:baseline;gap:8px;margin-bottom:8px}
h3{margin:0;font-size:15px;font-weight:600}
.big{font-size:15px;font-weight:600;font-variant-numeric:tabular-nums;white-space:nowrap}
.rings{display:grid;grid-template-columns:minmax(0,2fr) minmax(0,3fr);gap:18px;align-items:center}
.rings svg{width:100%;max-width:168px;margin:auto;display:block;overflow:visible}
.goal{display:grid;grid-template-columns:10px 1fr;gap:0 10px;margin:10px 0}
.dot{width:10px;height:10px;border-radius:50%;margin-top:9px}
.goal b{font-size:22px;font-weight:600;line-height:28px;font-variant-numeric:tabular-nums}
.goal span{grid-column:2;font-size:13px;color:var(--secondary-text-color)}
.extra{display:flex;flex-wrap:wrap;gap:4px 16px;font-size:14px;margin-top:12px;color:var(--secondary-text-color)}
.extra b{color:var(--primary-text-color);font-weight:600}
svg text{fill:var(--secondary-text-color);font-size:11px;font-family:inherit}
.halo{paint-order:stroke;stroke:var(--bg);stroke-width:4px;stroke-linejoin:round}
.plot{width:100%;display:block;overflow:visible}
.legend{display:flex;flex-wrap:wrap;gap:6px 16px;margin-top:10px;font-size:13px}
.legend i{display:inline-block;width:10px;height:10px;border-radius:3px;margin-right:6px}
.vit{display:grid;grid-template-columns:repeat(auto-fill,minmax(98px,1fr));gap:14px 12px}
.vit b{display:block;font-size:18px;font-weight:600;font-variant-numeric:tabular-nums}
.vit small{font-size:12px;font-weight:400;color:var(--secondary-text-color)}
.vit span{font-size:13px;color:var(--secondary-text-color)}
.vit .date{display:block;font-size:12px}
.note{margin:8px 0 0;font-size:13px;color:var(--secondary-text-color)}
.wo{display:flex;justify-content:space-between;gap:12px;padding:9px 0;border-top:1px solid var(--divider-color)}
.top+.wo{border-top:0}
.wo>div:last-child{text-align:right;white-space:nowrap}
.wo b{font-weight:600}
.none{color:var(--secondary-text-color);font-size:14px;margin:0}
@container (max-width:240px){.rings{grid-template-columns:1fr}}
`;

class MaSanteCard extends HTMLElement {
  constructor() {
    super();
    this.attachShadow({ mode: "open" });
    this._people = null;
    this._token = 0;
  }

  static getStubConfig() {
    return { theme: "auto", sections: SECTIONS };
  }

  static getConfigForm() {
    return {
      schema: [
        { name: "entry_id", selector: { config_entry: { integration: "ma_sante" } } },
        {
          name: "theme",
          selector: {
            select: {
              mode: "dropdown",
              options: [
                { value: "auto", label: "Thème de Home Assistant" },
                { value: "neon", label: "Néon" },
              ],
            },
          },
        },
        {
          name: "sections",
          selector: {
            select: {
              multiple: true,
              mode: "list",
              options: SECTIONS.map((s) => ({ value: s, label: SECTION_LABELS[s] })),
            },
          },
        },
      ],
      computeLabel: (s) =>
        ({ entry_id: "Personne (vide : toutes)", theme: "Style", sections: "Blocs affichés" })[
          s.name
        ],
    };
  }

  setConfig(config) {
    if (config.sections && !Array.isArray(config.sections))
      throw new Error("« sections » doit être une liste");
    const changed = this._config && this._config.entry_id !== config.entry_id;
    this._config = config;
    if (this._hass && this.isConnected && (changed || (!this._unsub && !this._data))) {
      if (changed) this._selected = null;
      this._start();
    }
    this._render();
  }

  set hass(hass) {
    const restart = !this._hass || this._hass.connection !== hass.connection;
    this._hass = hass;
    if (restart && this.isConnected && this._config) this._start();
  }

  connectedCallback() {
    if (this._hass && this._config) this._start();
    this._timer = setInterval(() => {
      const el = this.shadowRoot.querySelector(".sub");
      if (el && this._data) el.textContent = ago(this._data.last_sync);
    }, 60000);
  }

  disconnectedCallback() {
    clearInterval(this._timer);
    this._token++;
    this._stop();
  }

  _stop() {
    if (this._unsub) this._unsub();
    this._unsub = null;
  }

  async _start() {
    if (!this._hass || !this._config) return;
    const token = ++this._token;
    this._stop();
    try {
      const people = await this._hass.callWS({ type: "ma_sante/list" });
      if (token !== this._token) return;
      this._people = this._config.entry_id
        ? people.filter((p) => p.entry_id === this._config.entry_id)
        : people;
      this._error = null;
      if (!this._people.length) return this._render();
      if (!this._people.some((p) => p.entry_id === this._selected))
        this._selected = this._people[0].entry_id;
      const unsub = await this._hass.connection.subscribeMessage(
        (data) => {
          if (token !== this._token) return;
          this._data = data;
          this._render();
        },
        { type: "ma_sante/subscribe", entry_id: this._selected }
      );
      if (token !== this._token) unsub();
      else this._unsub = unsub;
    } catch (err) {
      if (token !== this._token) return;
      this._error = (err && err.message) || "Connexion impossible";
      this._render();
    }
  }

  getCardSize() {
    return 3 + 2 * (this._config.sections || SECTIONS).length;
  }

  getGridOptions() {
    return { columns: 12, min_columns: 6, rows: "auto" };
  }

  _render() {
    if (!this._config) return;
    const d = this._data;
    let body;
    if (this._error) body = `<p class="none">Données indisponibles : ${esc(this._error)}</p>`;
    else if (this._people && !this._people.length)
      body = `<p class="none">Ajoute d'abord une personne dans Paramètres, Appareils et services, Ma Santé.</p>`;
    else if (!d) body = `<p class="none">Chargement…</p>`;
    else {
      const today = d.history[d.history.length - 1];
      const chosen = this._config.sections || SECTIONS;
      body =
        this._header(d) +
        SECTIONS.filter((s) => chosen.includes(s))
          .map((s) => this[`_${s}`](d, today))
          .join("");
    }
    const neon = this._config.theme === "neon" ? "neon" : "";
    this.shadowRoot.innerHTML = `<style>${STYLE}</style><ha-card class="${neon}">${body}</ha-card>`;
    const pic = this.shadowRoot.querySelector(".pic");
    if (pic && d && d.picture) {
      pic.textContent = "";
      pic.style.backgroundImage = `url("${d.picture.replace(/["\\\n]/g, encodeURIComponent)}")`;
    }
    this.shadowRoot.querySelectorAll(".people button").forEach((b) =>
      b.addEventListener("click", () => {
        if (this._selected === b.dataset.id) return;
        this._selected = b.dataset.id;
        this._start();
      })
    );
  }

  _header(d) {
    const people =
      this._people && this._people.length > 1
        ? `<div class="people">${this._people
            .map(
              (p) =>
                `<button data-id="${esc(p.entry_id)}" aria-pressed="${p.entry_id === d.entry_id}">${esc(p.name)}</button>`
            )
            .join("")}</div>`
        : "";
    return `<header><div class="pic">${esc(d.name.slice(0, 1).toUpperCase())}</div>
      <div class="who"><div class="name">${esc(d.name)}</div><div class="sub">${ago(d.last_sync)}</div></div></header>${people}`;
  }

  _rings(d, t) {
    const g = d.goals;
    const sleep = d.night ? d.night.total : 0;
    const rows = [
      [C.steps, t.steps || 0, g.goal_steps, nf(t.steps || 0), `sur ${nf(g.goal_steps)} pas`],
      [C.sleep, sleep, g.goal_sleep * 60, d.night ? dur(sleep) : "–", `sur ${dur(g.goal_sleep * 60)} de sommeil`],
      [C.exercise, t.exercise_min || 0, g.goal_exercise, dur(t.exercise_min || 0), `sur ${dur(g.goal_exercise)} d'exercice`],
    ];
    const arcs = rows
      .map(([color, value, goal], i) => {
        const r = 70 - i * 19;
        const len = 2 * Math.PI * r;
        const part = Math.min(1, value / goal);
        const arc = part
          ? `<circle class="arc" style="color:${color}" cx="80" cy="80" r="${r}" fill="none" stroke="${color}" stroke-width="14" stroke-linecap="round" stroke-dasharray="${part * len} ${len}" transform="rotate(-90 80 80)"/>`
          : "";
        return `<circle cx="80" cy="80" r="${r}" fill="none" stroke="${color}" stroke-opacity=".18" stroke-width="14"/>${arc}`;
      })
      .join("");
    const goals = rows
      .map(
        ([color, , , value, text]) =>
          `<div class="goal"><i class="dot" style="background:${color}"></i><b>${value}</b><span>${text}</span></div>`
      )
      .join("");
    const extra = [
      t.distance_m ? `<span><b>${nf(t.distance_m / 1000, 2)}</b> km</span>` : "",
      t.active_kcal ? `<span><b>${nf(t.active_kcal)}</b> kcal actives</span>` : "",
      t.floors ? `<span><b>${nf(t.floors)}</b> étages</span>` : "",
    ].join("");
    return `<section class="rings"><svg viewBox="0 0 160 160" role="img" aria-label="Objectifs du jour">${arcs}</svg><div>${goals}</div></section>${extra ? `<div class="extra">${extra}</div>` : ""}`;
  }

  _sleep(d) {
    const n = d.night;
    if (!n) return this._empty("Sommeil", "Pas de nuit enregistrée.");
    const W = 320;
    const x = (ts) => ((Math.min(Math.max(ts, n.start), n.end) - n.start) / (n.end - n.start)) * W;
    const detailed = n.deep != null;
    let shapes = "";
    for (const [s, e, name] of n.stages) {
      if (e <= n.start || s >= n.end) continue;
      const row = STAGES.findIndex((v) => v[0] === name);
      const y = row < 0 ? 0 : row * 17;
      const h = row < 0 ? 24 : 13;
      const color = row < 0 ? C.sleep : STAGES[row][2];
      shapes += `<rect x="${x(s).toFixed(1)}" y="${y}" width="${Math.max(1, x(e) - x(s)).toFixed(1)}" height="${h}" rx="2" fill="${color}"/>`;
    }
    const H = detailed ? 64 : 24;
    const legend = detailed
      ? `<div class="legend">${STAGES.map(([k, l, c]) => `<span><i style="background:${c}"></i>${l} ${dur(n[k])}</span>`).join("")}</div>`
      : `<p class="note">Pas de phases enregistrées : cette durée peut être une simple estimation.</p>`;
    return `<section><div class="top"><h3>Sommeil</h3><span class="big">${dur(n.total)}</span></div>
      <svg class="plot" viewBox="0 0 ${W} ${H + 16}" role="img" aria-label="Phases de sommeil">${shapes}
      <text x="0" y="${H + 14}">${hm(n.start)}</text><text x="${W}" y="${H + 14}" text-anchor="end">${hm(n.end)}</text></svg>${legend}</section>`;
  }

  _heart(d, t) {
    const now = Date.now() / 1000;
    const from = now - 86400;
    const pts = d.hr_points.filter((p) => p[0] >= from);
    const last = d.latest.heart_rate;
    if (pts.length < 2)
      return last
        ? `<section><div class="top"><h3>Cœur</h3><span class="big">${nf(last.v)} bpm ${when(last.t)}</span></div></section>`
        : this._empty("Cœur", "Pas encore de mesure.");
    const W = 320;
    const H = 84;
    const vals = pts.map((p) => p[1]);
    const lo = Math.floor((Math.min(...vals) - 4) / 10) * 10;
    const hi = Math.ceil((Math.max(...vals) + 4) / 10) * 10;
    const x = (ts) => ((ts - from) / 86400) * (W - 26) + 26;
    const y = (v) => H - ((v - lo) / (hi - lo)) * (H - 8);
    let path = "";
    let prev = 0;
    for (const [ts, v] of pts) {
      // Trou de plus d'une heure : montre retirée, on coupe la courbe.
      path += `${ts - prev > 3600 ? "M" : "L"}${x(ts).toFixed(1)} ${y(v).toFixed(1)}`;
      prev = ts;
    }
    const facts = [
      ["repos", t.hr_rest],
      ["min", t.hr_min],
      ["moyenne", t.hr_avg],
      ["max", t.hr_max],
    ]
      .filter((f) => f[1])
      .map(([l, v]) => `<span><b>${nf(v)}</b> ${l}</span>`)
      .join("");
    return `<section><div class="top"><h3>Cœur sur 24 h</h3>${last ? `<span class="big">${nf(last.v)} bpm ${when(last.t)}</span>` : ""}</div>
      <svg class="plot" viewBox="0 0 ${W} ${H + 18}" role="img" aria-label="Fréquence cardiaque sur 24 heures">
      ${[lo, hi].map((v) => `<line x1="26" x2="${W}" y1="${y(v)}" y2="${y(v)}" stroke="var(--divider-color)"/><text x="20" y="${y(v) + 4}" text-anchor="end">${v}</text>`).join("")}
      <path class="line" style="color:${C.heart}" d="${path}" fill="none" stroke="${C.heart}" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"/>
      <text x="26" y="${H + 16}">${hm(from)}</text><text x="${W}" y="${H + 16}" text-anchor="end">maintenant</text></svg>
      ${facts ? `<div class="extra">${facts}</div>` : ""}</section>`;
  }

  _week(d) {
    const days = d.history.slice(-7);
    const goal = d.goals.goal_steps;
    const max = Math.max(goal, ...days.map((v) => v.steps || 0));
    const H = 80;
    const step = 320 / 7;
    const y = (v) => 14 + H - (v / max) * H;
    const bars = days
      .map((v, i) => {
        const s = v.steps || 0;
        const cx = i * step + step / 2;
        const label = new Date(`${v.date}T12:00`)
          .toLocaleDateString("fr-FR", { weekday: "short" })
          .replace(".", "");
        return `<rect x="${cx - 13}" y="${y(s)}" width="26" height="${Math.max(2, 14 + H - y(s))}" rx="4" fill="${C.steps}" fill-opacity="${s >= goal ? 1 : 0.45}"/>
          <text class="halo" x="${cx}" y="${y(s) - 4}" text-anchor="middle">${s >= 1000 ? `${nf(s / 1000, 1)}k` : s || ""}</text>
          <text x="${cx}" y="${H + 30}" text-anchor="middle">${label}</text>`;
      })
      .join("");
    // La journée en cours, incomplète, fausserait la moyenne.
    const full = days.slice(0, -1).filter((v) => v.steps);
    const avg = full.length ? full.reduce((a, v) => a + v.steps, 0) / full.length : 0;
    return `<section><div class="top"><h3>Pas sur 7 jours</h3>${avg ? `<span class="big">${nf(avg)} en moyenne</span>` : ""}</div>
      <svg class="plot" viewBox="0 0 320 ${H + 34}" role="img" aria-label="Pas des 7 derniers jours">
      <line x1="0" x2="320" y1="${y(goal)}" y2="${y(goal)}" stroke="var(--secondary-text-color)" stroke-dasharray="3 4" stroke-opacity=".6"/>${bars}</svg></section>`;
  }

  _vitals(d) {
    const l = d.latest;
    const dated = (ts) => (isOld(ts) ? `<span class="date">${dayMonth(ts)}</span>` : "");
    const items = VITALS.filter((v) => l[v[0]]).map(
      ([k, label, unit, digits]) =>
        `<div><b>${nf(l[k].v, digits)} <small>${unit}</small></b><span>${label}</span>${dated(l[k].t)}</div>`
    );
    if (l.bp_sys && l.bp_dia)
      items.push(
        `<div><b>${nf(l.bp_sys.v)}/${nf(l.bp_dia.v)} <small>mmHg</small></b><span>Tension</span>${dated(l.bp_sys.t)}</div>`
      );
    return items.length
      ? `<section><div class="top"><h3>Dernières mesures</h3></div><div class="vit">${items.join("")}</div></section>`
      : "";
  }

  _workouts(d) {
    if (!d.workouts.length) return "";
    const rows = d.workouts
      .slice(0, 4)
      .map((w) => {
        const day = new Date(w.start * 1000).toLocaleDateString("fr-FR", {
          weekday: "short",
          day: "numeric",
          month: "short",
        });
        const detail = [
          w.distance_m ? `${nf(w.distance_m / 1000, 2)} km` : "",
          w.kcal ? `${nf(w.kcal)} kcal` : "",
          w.hr_avg ? `${nf(w.hr_avg)} bpm` : "",
        ]
          .filter(Boolean)
          .join(" · ");
        return `<div class="wo"><div><b>${esc(w.title || w.type)}</b><div class="sub">${day} à ${hm(w.start)}</div></div><div><b>${dur((w.end - w.start) / 60)}</b><div class="sub">${detail}</div></div></div>`;
      })
      .join("");
    return `<section><div class="top"><h3>Dernières séances</h3></div>${rows}</section>`;
  }

  _empty(title, text) {
    return `<section><div class="top"><h3>${title}</h3></div><p class="none">${text}</p></section>`;
  }
}

window.customCards = window.customCards || [];
if (!window.customCards.some((c) => c.type === "ma-sante-card"))
  window.customCards.push({
    type: "ma-sante-card",
    name: "Ma Santé",
    description: "Objectifs, sommeil, cœur et séances depuis Health Connect",
    preview: true,
    documentationURL: "https://github.com/Dujonkev/ma-sante",
  });

// Home Assistant remplace le registre d'éléments pendant son démarrage. Une carte
// déclarée avant serait perdue : on attend l'interface (5 s au plus, pour Google Cast).
Promise.race([
  customElements.whenDefined("home-assistant"),
  new Promise((resolve) => setTimeout(resolve, 5000)),
]).then(() => {
  if (!window.customElements.get("ma-sante-card"))
    window.customElements.define("ma-sante-card", MaSanteCard);
});
