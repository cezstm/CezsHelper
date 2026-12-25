// src/interactions.ts
import { createPublicKey, verify } from "node:crypto";

// src/build.ts
import { gunzipSync } from "node:zlib";
var CATA_XP = [50, 75, 110, 160, 230, 330, 470, 670, 950, 1340, 1890, 2665, 3760, 5260, 7380, 10300, 14400, 2e4, 27600, 38e3, 52500, 71500, 97e3, 132e3, 18e4, 243e3, 328e3, 445e3, 6e5, 8e5, 1065e3, 141e4, 19e5, 25e5, 33e5, 43e5, 56e5, 72e5, 92e5, 12e6, 15e6, 19e6, 24e6, 3e7, 38e6, 48e6, 6e7, 75e6, 93e6, 11625e4];
var obj = (v) => v && typeof v === "object" && !Array.isArray(v) ? v : {};
var num = (v) => typeof v === "number" && Number.isFinite(v) ? v : 0;
var r1 = (n) => Math.round(n * 10) / 10;
function readNbt(b64) {
  const b = gunzipSync(Buffer.from(b64, "base64"));
  let p = 0;
  const str = () => {
    const n = b.readUInt16BE(p);
    p += 2;
    const s = b.toString("utf8", p, p + n);
    p += n;
    return s;
  };
  const int = () => {
    const n = b.readInt32BE(p);
    p += 4;
    return n;
  };
  const val = (t2) => {
    switch (t2) {
      case 1:
        return b.readInt8(p++);
      case 2:
        p += 2;
        return b.readInt16BE(p - 2);
      case 3:
        return int();
      case 4:
        p += 8;
        return Number(b.readBigInt64BE(p - 8));
      case 5:
        p += 4;
        return b.readFloatBE(p - 4);
      case 6:
        p += 8;
        return b.readDoubleBE(p - 8);
      case 7: {
        const n = int();
        p += n;
        return null;
      }
      case 8:
        return str();
      case 9: {
        const e = b.readInt8(p++);
        const n = int();
        const l = [];
        for (let i = 0; i < n; i++) l.push(val(e));
        return l;
      }
      case 10: {
        const m = {};
        for (; ; ) {
          const e = b.readInt8(p++);
          if (e === 0) return m;
          const k = str();
          m[k] = val(e);
        }
      }
      case 11: {
        const n = int();
        p += 4 * n;
        return null;
      }
      case 12: {
        const n = int();
        p += 8 * n;
        return null;
      }
      default:
        throw new Error(`Bad NBT tag ${t2}`);
    }
  };
  const t = b.readInt8(p++);
  str();
  return val(t);
}
function bazaarId(id, ea) {
  if (id !== "ENCHANTED_BOOK") return id;
  const e = Object.entries(obj(ea.enchantments));
  return e.length === 1 ? `ENCHANTMENT_${e[0][0].toUpperCase()}_${e[0][1]}` : id;
}
function skillLevel(xp, def) {
  let lvl = 0;
  for (const l of def.levels ?? []) if (xp >= l.totalExpRequired && l.level <= (def.maxLevel ?? 60)) lvl = Math.max(lvl, l.level);
  return lvl;
}
function cataLevel(xp) {
  let l = 0, rest = xp;
  while (l < CATA_XP.length && rest >= CATA_XP[l]) rest -= CATA_XP[l++];
  return l;
}
function parse(json, uuid, date, skillDefs, prices) {
  const list = Array.isArray(json.profiles) ? json.profiles : [];
  if (!list.length) throw new Error("No SkyBlock profiles found for this player.");
  const prof = list.find((p) => p.selected) ?? list[0];
  const m = obj(obj(prof.members)[uuid.replace(/-/g, "")]);
  const warnings = [];
  const items = [];
  const add = (where, blob) => {
    const data = typeof blob === "string" ? blob : obj(blob).data;
    if (!data) return;
    try {
      for (const it of readNbt(data).i ?? []) {
        const ea = obj(obj(it.tag).ExtraAttributes);
        if (!ea.id) continue;
        const id = bazaarId(ea.id, ea);
        const name = String(obj(obj(it.tag).display).Name ?? id).replace(/§./g, "");
        const old = items.find((x) => x.where === where && x.id === id && x.name === name);
        if (old) old.count += it.Count ?? 1;
        else items.push({ where, id, name, count: it.Count ?? 1, unit: prices[id] ?? 0 });
      }
    } catch {
      warnings.push(`Couldn't read ${where}`);
    }
  };
  const inv = obj(m.inventory);
  add("Armor", inv.inv_armor);
  add("Equipment", inv.equipment_contents);
  add("Inventory", inv.inv_contents);
  add("Wardrobe", inv.wardrobe_contents);
  add("Ender chest", inv.ender_chest_contents);
  add("Vault", inv.personal_vault_contents);
  for (const [n, b] of Object.entries(obj(inv.backpack_contents))) add(`Backpack ${Number(n) + 1}`, b);
  for (const [n, b] of Object.entries(obj(inv.bag_contents))) add(n.replace(/_/g, " "), b);
  for (const [id, c] of Object.entries(obj(inv.sacks_counts)))
    if (num(c) > 0) items.push({ where: "Sacks", id, name: id.toLowerCase().replace(/_/g, " "), count: num(c), unit: prices[id] ?? 0 });
  if (!inv.inv_contents) warnings.push("Inventory API is off");
  const exp = obj(obj(m.player_data).experience);
  const skills = {};
  for (const [k, def] of Object.entries(skillDefs)) {
    const xp = num(exp[`SKILL_${k}`]);
    skills[def.name ?? k] = { xp: Math.round(xp), level: skillLevel(xp, def) };
  }
  if (!Object.keys(exp).length) warnings.push("Skills API is off");
  const progress = {};
  const dun = obj(m.dungeons);
  const cata = num(obj(obj(dun.dungeon_types).catacombs).experience);
  progress["Catacombs level"] = cataLevel(cata);
  progress["Catacombs XP"] = Math.round(cata);
  for (const [c, v] of Object.entries(obj(dun.player_classes))) progress[`Class ${c} level`] = cataLevel(num(obj(v).experience));
  for (const [s, v] of Object.entries(obj(obj(m.slayer).slayer_bosses))) progress[`Slayer ${s} XP`] = num(obj(v).xp);
  progress["Magical power"] = num(obj(m.accessory_bag_storage).highest_magical_power);
  for (const [e, v] of Object.entries(obj(obj(m.currencies).essence))) progress[`Essence ${e.toLowerCase()}`] = num(obj(v).current);
  const collections = {};
  for (const [k, v] of Object.entries(obj(m.collection))) if (num(v) > 0) collections[k] = num(v);
  if (!Object.keys(collections).length) warnings.push("Collections API is off");
  const kills = {};
  for (const [b, v] of Object.entries(obj(obj(m.slayer).slayer_bosses)))
    for (let t = 0; t < 5; t++) if (num(obj(v)[`boss_kills_tier_${t}`]) > 0) kills[b] = t + 1;
  const clears = {};
  for (const [k, p] of [["catacombs", "F"], ["master_catacombs", "M"]])
    for (const [f2, n] of Object.entries(obj(obj(obj(dun.dungeon_types)[k]).tier_completions))) if (num(n) > 0) clears[p + f2] = num(n);
  const kt = obj(obj(m.nether_island_player_data).kuudra_completed_tiers);
  const kuudra = ["none", "hot", "burning", "fiery", "infernal"].reduce((a, t, i) => num(kt[t]) > 0 ? i + 1 : a, 0);
  const hx = obj(m.mining_core).experience ?? obj(obj(m.skill_tree).experience).mining;
  const hotm = typeof hx === "number" ? [0, 3e3, 12e3, 37e3, 97e3, 197e3, 347e3, 557e3, 847e3, 1247e3].filter((x) => hx >= x).length : null;
  const facts = {
    sb: num(obj(m.leveling).experience) / 100,
    hotm,
    cata: progress["Catacombs level"],
    kills,
    clears,
    kuudra,
    invOn: !!inv.inv_contents,
    hyperion: items.some((i) => /^(HYPERION|SCYLLA|ASTRAEA|VALKYRIE)$/.test(i.id)),
    skills: Object.fromEntries(Object.entries(skills).map(([k, v]) => [k, v.level]))
  };
  const bankOn = typeof obj(prof.banking).balance === "number";
  if (!bankOn) warnings.push("Banking API is off");
  return {
    items: items.sort((a, b) => b.unit * b.count - a.unit * a.count),
    warnings,
    facts,
    snapshot: {
      date,
      profile: prof.cute_name ?? "Profile",
      purse: r1(num(obj(m.currencies).coin_purse)),
      bank: r1(num(obj(prof.banking).balance)),
      bankOn,
      itemValue: Math.round(items.reduce((s, i) => s + i.unit * i.count, 0)),
      sbLevel: num(obj(m.leveling).experience) / 100,
      skills,
      progress,
      collections
    }
  };
}
var csv = (rows) => rows.map((r) => r.map((c) => {
  const s = String(c ?? "");
  return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
}).join(",")).join("\n") + "\n";
var cols = (h, pick) => [...new Set(h.flatMap((s) => Object.keys(pick(s))))];
function buildFiles(history, items) {
  const now = history[history.length - 1], prev = history[history.length - 2];
  const coins = (s) => s.purse + s.bank;
  const sk = cols(history, (s) => s.skills), pr = cols(history, (s) => s.progress);
  return {
    "money.csv": csv([
      ["Date", "Purse", "Bank", "Coins", "Change in coins", "Bazaar value of items"],
      ...history.map((s, i) => [s.date, s.purse, s.bankOn ? s.bank : "API off", r1(coins(s)), i ? r1(coins(s) - coins(history[i - 1])) : "", s.itemValue])
    ]),
    "experience.csv": csv([
      ["Date", "SkyBlock level", ...sk.flatMap((k) => [`${k} level`, `${k} XP`])],
      ...history.map((s) => [s.date, s.sbLevel, ...sk.flatMap((k) => [s.skills[k]?.level, s.skills[k]?.xp])])
    ]),
    "items.csv": csv([
      ["Location", "Item", "ID", "Count", "Bazaar price each", "Bazaar value"],
      ...items.map((i) => [i.where, i.name, i.id, i.count, i.unit ? r1(i.unit) : "", i.unit ? Math.round(i.unit * i.count) : ""])
    ]),
    "slayers_dungeons.csv": csv([["Date", ...pr], ...history.map((s) => [s.date, ...pr.map((k) => s.progress[k])])]),
    "collections.csv": csv([
      ["Collection", "Amount", "Gained since last update"],
      ...Object.entries(now.collections).sort((a, b) => b[1] - a[1]).map(([k, v]) => [k, v, prev ? v - (prev.collections[k] ?? 0) : ""])
    ])
  };
}
function short(n) {
  const a = Math.abs(n);
  return a >= 1e9 ? `${(n / 1e9).toFixed(2)}B` : a >= 1e6 ? `${(n / 1e6).toFixed(2)}M` : a >= 1e3 ? `${(n / 1e3).toFixed(1)}k` : String(Math.round(n));
}
function multipart(boundary, payload2, files) {
  const parts = [
    `Content-Disposition: form-data; name="payload_json"\r
Content-Type: application/json\r
\r
${JSON.stringify(payload2)}`,
    ...Object.entries(files).map(([n, t], i) => `Content-Disposition: form-data; name="files[${i}]"; filename="${n}"\r
Content-Type: text/csv; charset=utf-8\r
\r
${t}`)
  ];
  return parts.map((p) => `--${boundary}\r
${p}\r
`).join("") + `--${boundary}--\r
`;
}

// src/methods.ts
function readMethods(html) {
  const flat = [...html.matchAll(/self\.__next_f\.push\(\[1,("(?:[^"\\]|\\.)*")\]\)/g)].map((m) => JSON.parse(m[1])).join("");
  const at = flat.indexOf('"methods":[{"id"');
  if (at < 0) throw new Error("OutcroCalculator's page layout changed");
  const start = flat.indexOf("[", at);
  let depth = 0, quoted = false, end = start;
  for (let i = start; i < flat.length; i++) {
    const c = flat[i];
    if (quoted) {
      if (c === "\\") i++;
      else if (c === '"') quoted = false;
    } else if (c === '"') quoted = true;
    else if (c === "[") depth++;
    else if (c === "]" && --depth === 0) {
      end = i + 1;
      break;
    }
  }
  return JSON.parse(flat.slice(start, end)).filter((m) => m.isPublic && !m.isPremium).map((m) => ({
    slug: m.slug,
    name: m.name,
    tags: (m.filters ?? []).map((t) => t.toLowerCase().replace(/[\s-]/g, "")),
    rate: Number(m.calculatedEquation) || 0,
    sellHours: m.liquiditySellOffer?.timeHours ?? 0,
    assumes: (m.defaultTooltipItems ?? []).slice(0, 2).map((x) => `${x.label}: ${x.value}`).join(", ").slice(0, 90)
  }));
}
var FLOOR_CATA = { F1: 1, F2: 3, F3: 5, F4: 9, F5: 14, F6: 19, F7: 24, M1: 24, M2: 26, M3: 28, M4: 30, M5: 32, M6: 34, M7: 36 };
var SLAYER = [[/revenant/, "zombie", "Revenant"], [/t\d-tarantula/, "spider", "Tarantula"], [/t\d-sven/, "wolf", "Sven"], [/voidgloom/, "enderman", "Voidgloom"], [/inferno-demonlord/, "blaze", "Inferno Demonlord"], [/riftstalker/, "vampire", "Riftstalker"]];
var SKILL_BY_STAGE = [8, 20, 30, 35];
var stageOf = (sb) => sb >= 320 ? 3 : sb >= 200 ? 2 : sb >= 80 ? 1 : 0;
function missingFor(m, f2) {
  const out = [];
  const skill = (n, l) => {
    if ((f2.skills[n] ?? 0) < l) out.push(`${n} ${l} (you're ${f2.skills[n] ?? 0})`);
  };
  const has = (t) => m.tags.includes(t);
  const stages = [has("earlygame"), has("midgame"), has("lategame"), has("endgame")];
  const need = Math.max(0, stages.indexOf(true));
  const kuudra = /^kuudra-t(\d)/.exec(m.slug), floor = /^([fm]\d)$/.exec(m.slug);
  const slayer = SLAYER.find(([re]) => re.test(m.slug));
  if (kuudra) {
    skill("Combat", 22);
    const t = Number(kuudra[1]);
    if (f2.kuudra < t - 1) out.push(`a Kuudra T${t - 1} clear`);
  } else if (floor) {
    const k = floor[1].toUpperCase(), n = Number(k[1]);
    if (f2.cata < FLOOR_CATA[k]) out.push(`Catacombs ${FLOOR_CATA[k]} (you're ${f2.cata})`);
    const before = k === "M1" ? "F7" : n > 1 ? k[0] + (n - 1) : null;
    if (before && !f2.clears[before]) out.push(`an ${before} clear`);
  } else if (slayer) {
    const t = Number(/t(\d)/.exec(m.slug)?.[1] ?? 1);
    const best = f2.kills[slayer[1]] ?? 0;
    if (best < t) out.push(`a ${slayer[2]} T${t} kill (your best is T${best})`);
    if (best < t - 1) out.push(`${slayer[2]} T${t - 1} first`);
  } else {
    if (stageOf(f2.sb) < (has("rift") ? Math.max(1, need) : need)) out.push(`SkyBlock level ${[80, 80, 200, 320][need]} (you're ${Math.floor(f2.sb)})`);
    const lvl = SKILL_BY_STAGE[need];
    if (has("hunting")) skill("Hunting", lvl);
    if (has("mining")) skill("Mining", Math.max(12, lvl));
    if (has("fishing")) skill("Fishing", lvl);
    if (has("farming")) skill("Farming", lvl);
    if (has("foraging")) skill("Foraging", Math.min(lvl, 12));
    if (has("combat")) skill("Combat", lvl);
    if (/crimson|kuudra|ashfang|bladesoul|blade-soul|barbarian|mage-outlaw|magma-boss|ghast|kada|flare|bezal|matcho|stridersurfer|gauntlet-of-contagion/.test(m.slug)) skill("Combat", Math.max(22, has("combat") ? lvl : 0));
    const hotm = /aquamarine|citrine|onyx|peridot|umber|tungsten|glacite$/.test(m.slug) ? 7 : /powder-mining|nucleus|amber|topaz|sapphire|ruby|jade|amethyst|jasper|opal|sludge|automaton|corleone|scatha/.test(m.slug) ? 4 : 0;
    if (hotm && f2.hotm !== null && f2.hotm < hotm) out.push(`Heart of the Mountain ${hotm} (you're ${f2.hotm})`);
  }
  if (has("hyperion") && f2.invOn && !f2.hyperion) out.push("a Hyperion");
  return [...new Set(out)];
}
function matchMethods(all, f2) {
  const scored = all.filter((m) => m.rate > 0 && m.sellHours <= 6).map((m) => ({ ...m, missing: missingFor(m, f2) })).sort((a, b) => b.rate - a.rate);
  const ready = scored.filter((m) => !m.missing.length);
  const best = ready[0]?.rate ?? 0;
  return { ready: ready.slice(0, 6), next: scored.filter((m) => m.missing.length === 1 && m.rate > best * 0.5).slice(0, 3) };
}
function bazaarFlips(products, budget) {
  const out = [];
  for (const [id, p] of Object.entries(products)) {
    const q = p.quick_status;
    if (!q || q.sellPrice <= 0 || q.buyPrice <= 0) continue;
    const slower = Math.min(q.sellMovingWeek, q.buyMovingWeek) / 168, buy = q.sellPrice + 0.1, sell = q.buyPrice - 0.1;
    const margin = sell * 0.9875 - buy, pct = margin / buy;
    if (slower * buy < 2e6 || pct < 0.015 || pct > 0.5) continue;
    const rate = slower * 0.1, units = Math.min(Math.floor(budget / buy), Math.ceil(rate * 2), 71680);
    if (units > 0) out.push({ name: id.replace(/^ENCHANTMENT_/, "").toLowerCase().replace(/_/g, " ").replace(/\b\w/g, (c) => c.toUpperCase()), buy, sell, perHour: margin * Math.min(rate, units) });
  }
  return out.sort((a, b) => b.perHour - a.perHour).slice(0, 3);
}

// src/cards.ts
var GOLD = 16102145;
var BLUE = 2056191;
var SITE = "https://outcrocalculator.com";
var bar = (part, n = 10) => {
  const f2 = Math.max(0, Math.min(n, Math.round(part * n)));
  return "\u{1F7E8}".repeat(f2) + "\u{1F7E6}".repeat(n - f2);
};
var signed = (n) => (n >= 0 ? "+" : "") + short(n);
var f = (name, value, inline = true) => ({ name, value: value.slice(0, 1024) || "-", inline });
var link = (label, url) => ({ type: 2, style: 5, label, url });
var row = (...components) => ({ type: 1, components });
var payload = (embeds, components = []) => ({ embeds, components, attachments: [], allowed_mentions: { parse: [] } });
function note(title, text, gold = true) {
  return { color: gold ? GOLD : BLUE, title, description: text };
}
function dashboard(name, d, history) {
  const s = d.snapshot, prev = history[history.length - 2];
  const since = prev ? `${signed(s.purse + s.bank - prev.purse - prev.bank)} since ${prev.date}` : "Tracking starts today";
  return {
    color: BLUE,
    author: { name: `${name} | ${s.profile}` },
    title: `SkyBlock level ${s.sbLevel}`,
    description: `${bar(s.sbLevel / 500, 12)}
${since}`,
    fields: [f("\u{1FA99} Purse", `**${short(s.purse)}**`), f("\u{1F3E6} Bank", s.bankOn ? `**${short(s.bank)}**` : "API off"), f("\u{1F392} Bazaar items", `**${short(s.itemValue)}**`)]
  };
}
function skillsCard(d, history) {
  const s = d.snapshot, prev = history[history.length - 2];
  const fields = Object.entries(s.skills).filter(([k]) => !/runecraft|social/i.test(k)).slice(0, 12).map(([k, v]) => {
    const gain = prev ? v.xp - (prev.skills[k]?.xp ?? 0) : 0;
    return f(`${k} ${v.level}`, `${bar(v.level / 60, 6)}${gain > 0 ? `
${signed(gain)} XP` : ""}`);
  });
  const p = s.progress, slayers = Object.entries(p).filter(([k]) => k.startsWith("Slayer ")).map(([k, v]) => `${k.slice(7, -3)} ${short(v)}`).join(" | ");
  return { color: GOLD, title: "\u2B50 Skills and progress", fields: [...fields, f("\u{1F5DD}\uFE0F Catacombs", `Level **${p["Catacombs level"]}** | Magical power **${p["Magical power"]}**`, false), f("\u2694\uFE0F Slayer XP", slayers || "None yet", false)] };
}
function methodsCard(name, ready, next, flips) {
  const medal = ["\u{1F947}", "\u{1F948}", "\u{1F949}"];
  const list = ready.map((m, i) => `${medal[i] ?? "\u{1F539}"} **[${m.name}](${SITE}/methods/${m.slug})** \xB7 **${short(m.rate)}/h**${m.assumes ? `
*Assumes ${m.assumes}*` : ""}`).join("\n");
  return {
    color: GOLD,
    title: `\u{1F4B0} Best money methods for ${name}`,
    description: list || "No method matches yet. See what to unlock below.",
    fields: [
      ...next.length ? [f("\u{1F513} One step away", next.map((m) => `**${m.name}** (${short(m.rate)}/h) needs ${m.missing[0]}`).join("\n"), false)] : [],
      ...flips.length ? [f("\u{1F4C8} Bazaar flips you can afford", flips.map((x) => `**${x.name}**: buy ${short(x.buy)}, sell ${short(x.sell)} (~${short(x.perHour)}/h)`).join("\n"), false)] : []
    ],
    footer: { text: "Rates: OutcroCalculator's example setups at live prices. Your own rate depends on gear and speed." }
  };
}
var helpCard = {
  color: BLUE,
  title: "\u2728 CezsHelper SkyBlock bot",
  description: `Track your SkyBlock account and find your best money methods.
${"\u{1F7E6}\u{1F7E8}".repeat(6)}`,
  fields: [
    f("\u{1F517} /link", "Link your Minecraft name. No API key needed.", false),
    f("\u{1F4CA} /stats", "Dashboard and skills"),
    f("\u{1F4B0} /methods", "Best money methods for you"),
    f("\u{1F4C1} /files", "Your 5 tracking files"),
    f("\u{1F319} /daily", "One update a day"),
    f("\u274C /unlink", "Remove your data"),
    f("\u2754 /help", "Show this card")
  ]
};
var tabs = (owner, on) => [row(
  ...[["stats", "Stats", "\u{1F4CA}"], ["methods", "Money", "\u{1F4B0}"], ["files", "Files", "\u{1F4C1}"]].map(([id, label, e]) => ({ type: 2, style: id === on ? 1 : 2, label, emoji: { name: e }, custom_id: `tab:${id}:${owner}` })),
  link("OutcroCalculator", SITE)
)];

// src/core.ts
var env = process.env;
var HOME = env.HOME_CHANNEL_ID || "1583903561908093138";
var HYPIXEL = "https://api.hypixel.net/v2";
var Problem = class extends Error {
  constructor(title, message) {
    super(message);
    this.title = title;
  }
};
async function redis(...cmd) {
  const url = env.KV_REST_API_URL ?? env.UPSTASH_REDIS_REST_URL, token = env.KV_REST_API_TOKEN ?? env.UPSTASH_REDIS_REST_TOKEN;
  if (!url || !token) throw new Problem("\u2699\uFE0F Storage isn't connected", "The bot owner needs to add Upstash Redis to the Vercel project.");
  const r = await fetch(url, { method: "POST", headers: { Authorization: `Bearer ${token}` }, body: JSON.stringify(cmd) });
  const j = await r.json();
  if (j.error) throw new Error(`Redis: ${j.error}`);
  return j.result;
}
async function discord(method, path, body, files = {}) {
  const many = Object.keys(files).length > 0, b = "cezshelper-7f3a91c2d4";
  const r = await fetch(`https://discord.com/api/v10${path}`, {
    method,
    headers: { Authorization: `Bot ${(env.DISCORD_TOKEN ?? "").trim()}`, "User-Agent": "DiscordBot (https://github.com/cezstm/CezsHelper, 1.0)", ...body ? { "Content-Type": many ? `multipart/form-data; boundary=${b}` : "application/json" } : {} },
    body: body ? many ? multipart(b, body, files) : JSON.stringify(body) : void 0
  });
  const text = await r.text();
  if (!r.ok) throw new Error(`Discord ${method} ${path.replace(/webhooks\/.*/, "webhooks")} returned ${r.status}: ${text.slice(0, 300)}`);
  return text ? JSON.parse(text) : null;
}
var getLink = async (id) => {
  const v = await redis("HGET", "links", id);
  return v ? JSON.parse(v) : null;
};
var saveLink = (id, l) => redis("HSET", "links", id, JSON.stringify(l));
var today = () => new Intl.DateTimeFormat("en-CA", { timeZone: "Europe/London" }).format(/* @__PURE__ */ new Date());
async function getJson(url, headers = {}) {
  const r = await fetch(url, { headers });
  if (r.status === 403) throw new Problem("\u{1F511} Hypixel key problem", "Hypixel rejected the API key. The bot owner needs to put a new one in Vercel.");
  if (r.status === 429) throw new Problem("\u23F3 Too many requests", "Hypixel is limiting requests. Try again in a few minutes.");
  if (!r.ok) throw new Error(`HTTP ${r.status} from ${new URL(url).pathname}`);
  return r.json();
}
async function findPlayer(name) {
  const r = await fetch(`https://api.mojang.com/users/profiles/minecraft/${name}`);
  if (r.status === 404 || r.status === 204) return null;
  if (!r.ok) throw new Error(`Mojang returned HTTP ${r.status}`);
  const p = await r.json();
  return { uuid: p.id, name: p.name };
}
async function load(uuid) {
  const date = today(), saved = await redis("GET", `stats:${uuid}`);
  if (saved) {
    const v = JSON.parse(saved);
    if (v.d.snapshot.date === date) return v;
  }
  if (!env.HYPIXEL_KEY) throw new Problem("\u{1F511} No Hypixel key yet", "The bot owner needs to add HYPIXEL_KEY in Vercel.");
  const [json, bz, skills, html] = await Promise.all([
    getJson(`${HYPIXEL}/skyblock/profiles?uuid=${uuid}`, { "API-Key": env.HYPIXEL_KEY.trim() }),
    getJson(`${HYPIXEL}/skyblock/bazaar`),
    getJson(`${HYPIXEL}/resources/skyblock/skills`),
    fetch("https://outcrocalculator.com/").then((r) => r.text()).catch(() => "")
  ]);
  if (!json.profiles?.length) throw new Problem("\u2754 No SkyBlock profile", "This account has no SkyBlock profiles.");
  const prices = {};
  for (const [id, p] of Object.entries(bz.products)) prices[id] = p.quick_status?.sellPrice ?? 0;
  const d = parse(json, uuid, date, skills.skills, prices);
  let m = { ready: [], next: [] };
  try {
    m = matchMethods(readMethods(html), d.facts);
  } catch {
    d.warnings.push("OutcroCalculator couldn't be read");
  }
  const out = { d, ...m, flips: bazaarFlips(bz.products, d.snapshot.purse + d.snapshot.bank) };
  await redis("SET", `stats:${uuid}`, JSON.stringify(out), "EX", 1800);
  await redis("HSET", `history:${uuid}`, `${d.snapshot.profile}|${date}`, JSON.stringify(d.snapshot));
  return out;
}
async function view(command, owner, link2) {
  const { d, ready, next, flips } = await load(link2.uuid);
  const raw = await redis("HGETALL", `history:${link2.uuid}`) ?? [];
  const history = [];
  for (let i = 0; i < raw.length; i += 2) if (raw[i].startsWith(`${d.snapshot.profile}|`)) history.push(JSON.parse(raw[i + 1]));
  history.sort((a, b) => a.date.localeCompare(b.date));
  const all = command === "all", embeds = [];
  if (all || command === "stats" || command === "files") embeds.push(dashboard(link2.name, d, history));
  if (all || command === "stats") embeds.push(skillsCard(d, history));
  if (all || command === "methods") embeds.push(methodsCard(link2.name, ready, next, flips));
  if (d.warnings.length) embeds.push(note("\u26A0\uFE0F Some data is missing", `${d.warnings.join(", ")}.
Turn on API access in SkyBlock Menu > Settings > API Settings.`));
  const files = all || command === "files" ? buildFiles(history, d.items) : {};
  const body = payload(embeds, tabs(owner, all ? "" : command));
  body.attachments = Object.keys(files).map((filename, id) => ({ id, filename }));
  return { body, files };
}

// src/interactions.ts
var waitUntil = (p) => globalThis[Symbol.for("@vercel/request-context")]?.get?.()?.waitUntil?.(p);
var verifyKey = "";
async function signed2(req, raw) {
  const sig = req.headers.get("x-signature-ed25519") ?? "", ts = req.headers.get("x-signature-timestamp") ?? "";
  if (!/^[0-9a-f]{128}$/i.test(sig) || !ts) return false;
  verifyKey ||= (await discord("GET", "/applications/@me")).verify_key;
  const key = createPublicKey({ key: Buffer.concat([Buffer.from("302a300506032b6570032100", "hex"), Buffer.from(verifyKey, "hex")]), format: "der", type: "spki" });
  return verify(null, Buffer.from(ts + raw), key, Buffer.from(sig, "hex"));
}
async function run(command, me, option) {
  const one = (title, text, gold = true) => ({ body: payload([note(title, text, gold)]), files: {} });
  if (command === "help") return { body: payload([helpCard]), files: {} };
  const mine = await getLink(me);
  if (command === "link") {
    if (/[0-9a-f]{8}-[0-9a-f]{4}-/i.test(option)) return one("\u{1F512} That looks like an API key", "The bot didn't save it. Keep it private. You only need your Minecraft name here.");
    if (!/^\w{2,16}$/.test(option)) return one("\u{1F517} Link your account", "Use your Minecraft name, like `/link name:Notch`.");
    const p = await findPlayer(option);
    if (!p) return one("\u2754 Player not found", `No Minecraft account is called **${option}**. Check the spelling.`);
    await saveLink(me, { ...p, daily: mine?.daily ?? false });
    return one(`\u{1F517} Linked to ${p.name}`, "Try `/stats`, `/methods` or `/files`.", false);
  }
  if (!mine) return one("\u{1F517} Link your account first", "Use `/link` with your Minecraft name.");
  if (command === "unlink") {
    await redis("HDEL", "links", me);
    const others = (await redis("HVALS", "links")).some((v) => JSON.parse(v).uuid === mine.uuid);
    if (!others) await redis("DEL", `history:${mine.uuid}`, `stats:${mine.uuid}`);
    return one("\u274C Unlinked", "Your link and saved history are deleted.");
  }
  if (command === "daily") {
    await saveLink(me, { ...mine, daily: option === "on" });
    return option === "on" ? one("\u{1F319} Daily updates are on", `Your stats, best methods and 5 files will be posted in <#${HOME}> each evening.`, false) : one("\u{1F319} Daily updates are off", "Use `/daily` to turn them back on.", false);
  }
  return view(command, me, mine);
}
async function POST(req) {
  const raw = await req.text();
  if (!await signed2(req, raw)) return new Response("Bad signature", { status: 401 });
  const i = JSON.parse(raw);
  if (i.type === 1) return Response.json({ type: 1 });
  const me = (i.member?.user ?? i.user).id;
  let command, option = "", update = false;
  if (i.type === 3) {
    const [, tab, owner] = String(i.data.custom_id).split(":");
    command = tab;
    update = owner === me;
  } else {
    command = i.data.name;
    option = String(i.data.options?.[0]?.value ?? "").trim();
  }
  const isPrivate = i.type === 3 ? !update : i.channel_id !== HOME || ["link", "unlink", "daily", "help"].includes(command);
  waitUntil((async () => {
    let out;
    try {
      out = await run(command, me, option);
    } catch (e) {
      if (!(e instanceof Problem)) console.error(e);
      out = { body: payload([e instanceof Problem ? note(e.title, e.message) : note("\u26A0\uFE0F Something went wrong", "Try again in a few minutes.")]), files: {} };
    }
    await discord("PATCH", `/webhooks/${i.application_id}/${i.token}/messages/@original`, out.body, out.files).catch((e) => console.error(e));
  })());
  return Response.json(update ? { type: 6 } : { type: 5, data: isPrivate ? { flags: 64 } : {} });
}
export {
  POST
};
