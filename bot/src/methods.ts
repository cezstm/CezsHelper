import type { Facts } from "./build.ts";

/* Reads OutcroCalculator's public method list and matches it to one account. */
export type Method = { slug: string; name: string; tags: string[]; rate: number; sellHours: number; assumes: string };
export type Match = Method & { missing: string[] };

export function readMethods(html: string): Method[] {
  const flat = [...html.matchAll(/self\.__next_f\.push\(\[1,("(?:[^"\\]|\\.)*")\]\)/g)].map((m) => JSON.parse(m[1])).join("");
  const at = flat.indexOf('"methods":[{"id"');
  if (at < 0) throw new Error("OutcroCalculator's page layout changed");
  const start = flat.indexOf("[", at);
  let depth = 0, quoted = false, end = start;
  for (let i = start; i < flat.length; i++) {
    const c = flat[i];
    if (quoted) { if (c === "\\") i++; else if (c === '"') quoted = false; }
    else if (c === '"') quoted = true;
    else if (c === "[") depth++;
    else if (c === "]" && --depth === 0) { end = i + 1; break; }
  }
  return (JSON.parse(flat.slice(start, end)) as any[]).filter((m) => m.isPublic && !m.isPremium).map((m) => ({
    slug: m.slug, name: m.name, tags: (m.filters ?? []).map((t: string) => t.toLowerCase().replace(/[\s-]/g, "")),
    rate: Number(m.calculatedEquation) || 0, sellHours: m.liquiditySellOffer?.timeHours ?? 0,
    assumes: (m.defaultTooltipItems ?? []).slice(0, 2).map((x: any) => `${x.label}: ${x.value}`).join(", ").slice(0, 90),
  }));
}

const FLOOR_CATA: Record<string, number> = { F1: 1, F2: 3, F3: 5, F4: 9, F5: 14, F6: 19, F7: 24, M1: 24, M2: 26, M3: 28, M4: 30, M5: 32, M6: 34, M7: 36 };
const SLAYER: [RegExp, string, string][] = [[/revenant/, "zombie", "Revenant"], [/t\d-tarantula/, "spider", "Tarantula"], [/t\d-sven/, "wolf", "Sven"], [/voidgloom/, "enderman", "Voidgloom"], [/inferno-demonlord/, "blaze", "Inferno Demonlord"], [/riftstalker/, "vampire", "Riftstalker"]];
const SKILL_BY_STAGE = [8, 20, 30, 35];
export const stageOf = (sb: number) => (sb >= 320 ? 3 : sb >= 200 ? 2 : sb >= 80 ? 1 : 0);

export function missingFor(m: Method, f: Facts): string[] {
  const out: string[] = [];
  const skill = (n: string, l: number) => { if ((f.skills[n] ?? 0) < l) out.push(`${n} ${l} (you're ${f.skills[n] ?? 0})`); };
  const has = (t: string) => m.tags.includes(t);
  const stages = [has("earlygame"), has("midgame"), has("lategame"), has("endgame")];
  const need = Math.max(0, stages.indexOf(true));
  const kuudra = /^kuudra-t(\d)/.exec(m.slug), floor = /^([fm]\d)$/.exec(m.slug);
  const slayer = SLAYER.find(([re]) => re.test(m.slug));
  if (kuudra) {
    skill("Combat", 22);
    const t = Number(kuudra[1]);
    if (f.kuudra < t - 1) out.push(`a Kuudra T${t - 1} clear`);
  } else if (floor) {
    const k = floor[1].toUpperCase(), n = Number(k[1]);
    if (f.cata < FLOOR_CATA[k]) out.push(`Catacombs ${FLOOR_CATA[k]} (you're ${f.cata})`);
    const before = k === "M1" ? "F7" : n > 1 ? k[0] + (n - 1) : null;
    if (before && !f.clears[before]) out.push(`an ${before} clear`);
  } else if (slayer) {
    const t = Number(/t(\d)/.exec(m.slug)?.[1] ?? 1);
    const best = f.kills[slayer[1]] ?? 0;
    if (best < t) out.push(`a ${slayer[2]} T${t} kill (your best is T${best})`);
    if (best < t - 1) out.push(`${slayer[2]} T${t - 1} first`);
  } else {
    if (stageOf(f.sb) < (has("rift") ? Math.max(1, need) : need)) out.push(`SkyBlock level ${[80, 80, 200, 320][need]} (you're ${Math.floor(f.sb)})`);
    const lvl = SKILL_BY_STAGE[need];
    if (has("hunting")) skill("Hunting", lvl);
    if (has("mining")) skill("Mining", Math.max(12, lvl));
    if (has("fishing")) skill("Fishing", lvl);
    if (has("farming")) skill("Farming", lvl);
    if (has("foraging")) skill("Foraging", Math.min(lvl, 12));
    if (has("combat")) skill("Combat", lvl);
    if (/crimson|kuudra|ashfang|bladesoul|blade-soul|barbarian|mage-outlaw|magma-boss|ghast|kada|flare|bezal|matcho|stridersurfer|gauntlet-of-contagion/.test(m.slug)) skill("Combat", Math.max(22, has("combat") ? lvl : 0));
    const hotm = /aquamarine|citrine|onyx|peridot|umber|tungsten|glacite$/.test(m.slug) ? 7
      : /powder-mining|nucleus|amber|topaz|sapphire|ruby|jade|amethyst|jasper|opal|sludge|automaton|corleone|scatha/.test(m.slug) ? 4 : 0;
    if (hotm && f.hotm !== null && f.hotm < hotm) out.push(`Heart of the Mountain ${hotm} (you're ${f.hotm})`);
  }
  if (has("hyperion") && f.invOn && !f.hyperion) out.push("a Hyperion");
  return [...new Set(out)];
}

/** Best methods the account can do now, plus the best ones that are one requirement away. */
export function matchMethods(all: Method[], f: Facts): { ready: Match[]; next: Match[] } {
  const scored = all.filter((m) => m.rate > 0 && m.sellHours <= 6).map((m) => ({ ...m, missing: missingFor(m, f) })).sort((a, b) => b.rate - a.rate);
  const ready = scored.filter((m) => !m.missing.length);
  const best = ready[0]?.rate ?? 0;
  return { ready: ready.slice(0, 6), next: scored.filter((m) => m.missing.length === 1 && m.rate > best * 0.5).slice(0, 3) };
}

export type Flip = { name: string; buy: number; sell: number; perHour: number };
/** Same maths as CezsHelper's Bazaar flips: buy order, sell offer, 1.25% tax, 10% of the slower side's volume. */
export function bazaarFlips(products: Record<string, any>, budget: number): Flip[] {
  const out: Flip[] = [];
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
