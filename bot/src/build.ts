import { gunzipSync } from "node:zlib";

/* Pure helpers: turn Hypixel responses into one snapshot and five CSV files. */
type Obj = Record<string, any>;
export type Item = { where: string; id: string; name: string; count: number; unit: number };
export type Snapshot = {
  date: string; profile: string; purse: number; bank: number; bankOn: boolean; itemValue: number;
  sbLevel: number; skills: Record<string, { xp: number; level: number }>;
  progress: Record<string, number>; collections: Record<string, number>;
};
export type Facts = { sb: number; hotm: number | null; cata: number; hyperion: boolean; kills: Record<string, number>; clears: Record<string, number>; kuudra: number; skills: Record<string, number>; invOn: boolean };
export type ProfileData = { snapshot: Snapshot; items: Item[]; warnings: string[]; facts: Facts };

const CATA_XP = [50,75,110,160,230,330,470,670,950,1340,1890,2665,3760,5260,7380,10300,14400,20000,27600,38000,52500,71500,97000,132000,180000,243000,328000,445000,600000,800000,1065000,1410000,1900000,2500000,3300000,4300000,5600000,7200000,9200000,12000000,15000000,19000000,24000000,30000000,38000000,48000000,60000000,75000000,93000000,116250000];

const obj = (v: any): Obj => (v && typeof v === "object" && !Array.isArray(v) ? v : {});
const num = (v: any): number => (typeof v === "number" && Number.isFinite(v) ? v : 0);
const r1 = (n: number) => Math.round(n * 10) / 10;

export function readNbt(b64: string): any {
  const b = gunzipSync(Buffer.from(b64, "base64"));
  let p = 0;
  const str = () => { const n = b.readUInt16BE(p); p += 2; const s = b.toString("utf8", p, p + n); p += n; return s; };
  const int = () => { const n = b.readInt32BE(p); p += 4; return n; };
  const val = (t: number): any => {
    switch (t) {
      case 1: return b.readInt8(p++);
      case 2: p += 2; return b.readInt16BE(p - 2);
      case 3: return int();
      case 4: p += 8; return Number(b.readBigInt64BE(p - 8));
      case 5: p += 4; return b.readFloatBE(p - 4);
      case 6: p += 8; return b.readDoubleBE(p - 8);
      case 7: { const n = int(); p += n; return null; }
      case 8: return str();
      case 9: { const e = b.readInt8(p++); const n = int(); const l: any[] = []; for (let i = 0; i < n; i++) l.push(val(e)); return l; }
      case 10: { const m: Obj = {}; for (;;) { const e = b.readInt8(p++); if (e === 0) return m; const k = str(); m[k] = val(e); } }
      case 11: { const n = int(); p += 4 * n; return null; }
      case 12: { const n = int(); p += 8 * n; return null; }
      default: throw new Error(`Bad NBT tag ${t}`);
    }
  };
  const t = b.readInt8(p++); str();
  return val(t);
}

function bazaarId(id: string, ea: Obj): string {
  if (id !== "ENCHANTED_BOOK") return id;
  const e = Object.entries(obj(ea.enchantments));
  return e.length === 1 ? `ENCHANTMENT_${e[0][0].toUpperCase()}_${e[0][1]}` : id;
}

export function skillLevel(xp: number, def: Obj): number {
  let lvl = 0;
  for (const l of def.levels ?? []) if (xp >= l.totalExpRequired && l.level <= (def.maxLevel ?? 60)) lvl = Math.max(lvl, l.level);
  return lvl;
}
export function cataLevel(xp: number): number {
  let l = 0, rest = xp;
  while (l < CATA_XP.length && rest >= CATA_XP[l]) rest -= CATA_XP[l++];
  return l;
}

export function parse(json: Obj, uuid: string, date: string, skillDefs: Obj, prices: Record<string, number>): ProfileData {
  const list: Obj[] = Array.isArray(json.profiles) ? json.profiles : [];
  if (!list.length) throw new Error("No SkyBlock profiles found for this player.");
  const prof = list.find((p) => p.selected) ?? list[0];
  const m = obj(obj(prof.members)[uuid.replace(/-/g, "")]);
  const warnings: string[] = [];

  const items: Item[] = [];
  const add = (where: string, blob: any) => {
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
    } catch { warnings.push(`Couldn't read ${where}`); }
  };
  const inv = obj(m.inventory);
  add("Armor", inv.inv_armor); add("Equipment", inv.equipment_contents); add("Inventory", inv.inv_contents);
  add("Wardrobe", inv.wardrobe_contents); add("Ender chest", inv.ender_chest_contents); add("Vault", inv.personal_vault_contents);
  for (const [n, b] of Object.entries(obj(inv.backpack_contents))) add(`Backpack ${Number(n) + 1}`, b);
  for (const [n, b] of Object.entries(obj(inv.bag_contents))) add(n.replace(/_/g, " "), b);
  for (const [id, c] of Object.entries(obj(inv.sacks_counts)))
    if (num(c) > 0) items.push({ where: "Sacks", id, name: id.toLowerCase().replace(/_/g, " "), count: num(c), unit: prices[id] ?? 0 });
  if (!inv.inv_contents) warnings.push("Inventory API is off");

  const exp = obj(obj(m.player_data).experience);
  const skills: Snapshot["skills"] = {};
  for (const [k, def] of Object.entries(skillDefs)) {
    const xp = num(exp[`SKILL_${k}`]);
    skills[(def as Obj).name ?? k] = { xp: Math.round(xp), level: skillLevel(xp, def as Obj) };
  }
  if (!Object.keys(exp).length) warnings.push("Skills API is off");

  const progress: Record<string, number> = {};
  const dun = obj(m.dungeons);
  const cata = num(obj(obj(dun.dungeon_types).catacombs).experience);
  progress["Catacombs level"] = cataLevel(cata); progress["Catacombs XP"] = Math.round(cata);
  for (const [c, v] of Object.entries(obj(dun.player_classes))) progress[`Class ${c} level`] = cataLevel(num(obj(v).experience));
  for (const [s, v] of Object.entries(obj(obj(m.slayer).slayer_bosses))) progress[`Slayer ${s} XP`] = num(obj(v).xp);
  progress["Magical power"] = num(obj(m.accessory_bag_storage).highest_magical_power);
  for (const [e, v] of Object.entries(obj(obj(m.currencies).essence))) progress[`Essence ${e.toLowerCase()}`] = num(obj(v).current);

  const collections: Record<string, number> = {};
  for (const [k, v] of Object.entries(obj(m.collection))) if (num(v) > 0) collections[k] = num(v);
  if (!Object.keys(collections).length) warnings.push("Collections API is off");

  const kills: Record<string, number> = {};
  for (const [b, v] of Object.entries(obj(obj(m.slayer).slayer_bosses)))
    for (let t = 0; t < 5; t++) if (num(obj(v)[`boss_kills_tier_${t}`]) > 0) kills[b] = t + 1;
  const clears: Record<string, number> = {};
  for (const [k, p] of [["catacombs", "F"], ["master_catacombs", "M"]])
    for (const [f, n] of Object.entries(obj(obj(obj(dun.dungeon_types)[k]).tier_completions))) if (num(n) > 0) clears[p + f] = num(n);
  const kt = obj(obj(m.nether_island_player_data).kuudra_completed_tiers);
  const kuudra = ["none", "hot", "burning", "fiery", "infernal"].reduce((a, t, i) => (num(kt[t]) > 0 ? i + 1 : a), 0);
  const hx = obj(m.mining_core).experience ?? obj(obj(m.skill_tree).experience).mining;
  const hotm = typeof hx === "number" ? [0, 3000, 12000, 37000, 97000, 197000, 347000, 557000, 847000, 1247000].filter((x) => hx >= x).length : null;
  const facts: Facts = { sb: num(obj(m.leveling).experience) / 100, hotm, cata: progress["Catacombs level"], kills, clears, kuudra, invOn: !!inv.inv_contents,
    hyperion: items.some((i) => /^(HYPERION|SCYLLA|ASTRAEA|VALKYRIE)$/.test(i.id)), skills: Object.fromEntries(Object.entries(skills).map(([k, v]) => [k, v.level])) };

  const bankOn = typeof obj(prof.banking).balance === "number";
  if (!bankOn) warnings.push("Banking API is off");
  return {
    items: items.sort((a, b) => b.unit * b.count - a.unit * a.count), warnings, facts,
    snapshot: {
      date, profile: prof.cute_name ?? "Profile", purse: r1(num(obj(m.currencies).coin_purse)),
      bank: r1(num(obj(prof.banking).balance)), bankOn, itemValue: Math.round(items.reduce((s, i) => s + i.unit * i.count, 0)),
      sbLevel: num(obj(m.leveling).experience) / 100, skills, progress, collections,
    },
  };
}

const csv = (rows: any[][]) => rows.map((r) => r.map((c) => { const s = String(c ?? ""); return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s; }).join(",")).join("\n") + "\n";
const cols = (h: Snapshot[], pick: (s: Snapshot) => Obj) => [...new Set(h.flatMap((s) => Object.keys(pick(s))))];

/** history: oldest first, and its last entry is today's snapshot. */
export function buildFiles(history: Snapshot[], items: Item[]): Record<string, string> {
  const now = history[history.length - 1], prev = history[history.length - 2];
  const coins = (s: Snapshot) => s.purse + s.bank;
  const sk = cols(history, (s) => s.skills), pr = cols(history, (s) => s.progress);
  return {
    "money.csv": csv([["Date", "Purse", "Bank", "Coins", "Change in coins", "Bazaar value of items"],
      ...history.map((s, i) => [s.date, s.purse, s.bankOn ? s.bank : "API off", r1(coins(s)), i ? r1(coins(s) - coins(history[i - 1])) : "", s.itemValue])]),
    "experience.csv": csv([["Date", "SkyBlock level", ...sk.flatMap((k) => [`${k} level`, `${k} XP`])],
      ...history.map((s) => [s.date, s.sbLevel, ...sk.flatMap((k) => [s.skills[k]?.level, s.skills[k]?.xp])])]),
    "items.csv": csv([["Location", "Item", "ID", "Count", "Bazaar price each", "Bazaar value"],
      ...items.map((i) => [i.where, i.name, i.id, i.count, i.unit ? r1(i.unit) : "", i.unit ? Math.round(i.unit * i.count) : ""])]),
    "slayers_dungeons.csv": csv([["Date", ...pr], ...history.map((s) => [s.date, ...pr.map((k) => s.progress[k])])]),
    "collections.csv": csv([["Collection", "Amount", "Gained since last update"],
      ...Object.entries(now.collections).sort((a, b) => b[1] - a[1]).map(([k, v]) => [k, v, prev ? v - (prev.collections[k] ?? 0) : ""])]),
  };
}

export function short(n: number): string {
  const a = Math.abs(n);
  return a >= 1e9 ? `${(n / 1e9).toFixed(2)}B` : a >= 1e6 ? `${(n / 1e6).toFixed(2)}M` : a >= 1e3 ? `${(n / 1e3).toFixed(1)}k` : String(Math.round(n));
}

export function multipart(boundary: string, payload: unknown, files: Record<string, string>): string {
  const parts = [`Content-Disposition: form-data; name="payload_json"\r\nContent-Type: application/json\r\n\r\n${JSON.stringify(payload)}`,
    ...Object.entries(files).map(([n, t], i) => `Content-Disposition: form-data; name="files[${i}]"; filename="${n}"\r\nContent-Type: text/csv; charset=utf-8\r\n\r\n${t}`)];
  return parts.map((p) => `--${boundary}\r\n${p}\r\n`).join("") + `--${boundary}--\r\n`;
}
