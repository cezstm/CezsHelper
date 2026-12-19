// CezsHelper core logic (no DOM). Shared by the web app; mirrored in the Fabric mod (Java).
const CH = (() => {
  // Per-level XP; overwritten by /v2/resources/skyblock/skills when available.
  const SKILL_XP = [50,125,200,300,500,750,1000,1500,2000,3500,5000,7500,10000,15000,20000,30000,50000,75000,100000,200000,300000,400000,500000,600000,700000,800000,900000,1000000,1100000,1200000,1300000,1400000,1500000,1600000,1700000,1800000,1900000,2000000,2100000,2200000,2300000,2400000,2500000,2600000,2750000,2900000,3100000,3400000,3700000,4000000,4300000,4600000,4900000,5200000,5500000,5800000,6100000,6400000,6700000,7000000];
  const CATA_XP = [50,75,110,160,230,330,470,670,950,1340,1890,2665,3760,5260,7380,10300,14400,20000,27600,38000,52500,71500,97000,132000,180000,243000,328000,445000,600000,800000,1065000,1410000,1900000,2500000,3300000,4300000,5600000,7200000,9200000,12000000,15000000,19000000,24000000,30000000,38000000,48000000,60000000,75000000,93000000,116250000];
  const DEFAULT_CAPS = { COMBAT: 60, FISHING: 50, MINING: 60, FORAGING: 54, DUNGEONS: 50 };

  // perLevel[i] = XP to go from level i to i+1
  function cumulative(perLevel, lvl) { let s = 0; for (let i = 0; i < lvl && i < perLevel.length; i++) s += perLevel[i]; return s; }
  function levelInfo(xp, perLevel, cap) {
    cap = Math.min(cap || perLevel.length, perLevel.length);
    let lvl = 0, rest = xp || 0;
    while (lvl < cap && rest >= perLevel[lvl]) { rest -= perLevel[lvl]; lvl++; }
    const need = lvl < cap ? perLevel[lvl] : 0;
    return { level: lvl, cap, xp: xp || 0, into: rest, need, progress: need ? rest / need : 1 };
  }
  function xpToReach(xp, perLevel, target) { return Math.max(0, cumulative(perLevel, target) - (xp || 0)); }

  // Convert /v2/resources/skyblock/skills into per-level arrays
  function skillTablesFromResource(res) {
    const out = {};
    const skills = res && res.skills;
    if (!skills) return out;
    for (const [k, v] of Object.entries(skills)) {
      const lv = (v.levels || []).slice().sort((a, b) => a.level - b.level);
      const per = []; let prev = 0;
      for (const l of lv) { per.push(l.totalExpRequired - prev); prev = l.totalExpRequired; }
      out[k] = { perLevel: per, cap: v.maxLevel || per.length };
    }
    return out;
  }

  // ---- Profiles ----
  function parseProfiles(json, uuid, wanted) {
    const list = (json && json.profiles) || [];
    if (!list.length) throw new Error("No SkyBlock profiles found for this player.");
    const names = list.map(p => p.cute_name);
    let p = wanted && list.find(x => x.cute_name.toLowerCase() === wanted.toLowerCase());
    if (!p) p = list.find(x => x.selected) || list[0];
    const id = uuid.replace(/-/g, "");
    const m = p.members[id] || p.members[Object.keys(p.members)[0]];
    const exp = (m.player_data && m.player_data.experience) || {};
    const cata = m.dungeons && m.dungeons.dungeon_types && m.dungeons.dungeon_types.catacombs;
    const purse = (m.currencies && m.currencies.coin_purse) || m.coin_purse || 0;
    const bankOn = !!(p.banking && typeof p.banking.balance === "number");
    return {
      names, name: p.cute_name, gameMode: p.game_mode || "normal",
      purse, bank: bankOn ? p.banking.balance : 0, bankApiOn: bankOn,
      skillsApiOn: Object.keys(exp).length > 0,
      xp: {
        COMBAT: exp.SKILL_COMBAT || 0, FISHING: exp.SKILL_FISHING || 0, MINING: exp.SKILL_MINING || 0,
        FORAGING: exp.SKILL_FORAGING || 0, DUNGEONS: (cata && cata.experience) || 0
      }
    };
  }

  // ---- NBT (item_bytes) ----
  function parseNbt(u8) {
    const dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength); let o = 0;
    const td = new TextDecoder();
    const str = () => { const n = dv.getUint16(o); o += 2; const s = td.decode(u8.subarray(o, o + n)); o += n; return s; };
    function payload(t) {
      switch (t) {
        case 1: return dv.getInt8(o++);
        case 2: { const v = dv.getInt16(o); o += 2; return v; }
        case 3: { const v = dv.getInt32(o); o += 4; return v; }
        case 4: { const v = Number(dv.getBigInt64(o)); o += 8; return v; }
        case 5: { const v = dv.getFloat32(o); o += 4; return v; }
        case 6: { const v = dv.getFloat64(o); o += 8; return v; }
        case 7: { const n = dv.getInt32(o); o += 4; o += n; return null; }
        case 8: return str();
        case 9: { const et = dv.getInt8(o++); const n = dv.getInt32(o); o += 4; const a = []; for (let i = 0; i < n; i++) a.push(payload(et)); return a; }
        case 10: { const c = {}; for (;;) { const tt = dv.getInt8(o++); if (tt === 0) break; const k = str(); c[k] = payload(tt); } return c; }
        case 11: { const n = dv.getInt32(o); o += 4 + 4 * n; return null; }
        case 12: { const n = dv.getInt32(o); o += 4 + 8 * n; return null; }
        default: throw new Error("bad nbt tag " + t);
      }
    }
    const t = dv.getInt8(o++); str(); return payload(t);
  }
  function b64ToU8(b64) { const s = atob(b64); const u = new Uint8Array(s.length); for (let i = 0; i < s.length; i++) u[i] = s.charCodeAt(i); return u; }

  const strip = s => (s || "").replace(/§./g, "");
  // Returns { key, baseId, label } used to group comparable BIN listings
  function itemKey(nbt, auction) {
    const it = nbt && nbt.i && nbt.i[0];
    const ea = (it && it.tag && it.tag.ExtraAttributes) || {};
    let id = ea.id || "UNKNOWN";
    let base = id, label = strip(auction.item_name), key = id;
    if (id === "PET" && ea.petInfo) {
      try {
        const pi = JSON.parse(ea.petInfo);
        base = "PET:" + pi.type;
        const lvl = (/\[Lvl (\d+)\]/.exec(label) || [])[1] | 0;
        const band = lvl >= 200 ? "200" : lvl >= 100 ? "100" : lvl <= 1 ? "1" : "mid";
        key = base + ":" + pi.tier + ":" + band + (pi.heldItem ? ":" + pi.heldItem : "") + (pi.skin ? ":" + pi.skin : "");
        if (band === "mid") key = null; // mid-level pets vary too much to flip safely
      } catch (e) { key = null; }
    } else if (id === "ENCHANTED_BOOK") {
      const en = ea.enchantments ? Object.entries(ea.enchantments) : [];
      if (en.length !== 1) key = null; else { key = base = "BOOK:" + en[0][0].toUpperCase() + "_" + en[0][1]; label = "Book: " + en[0][0].replace(/_/g, " ") + " " + en[0][1]; }
    } else {
      // keep modified items apart from clean ones
      const stars = ea.upgrade_level || ea.dungeon_item_level || 0;
      if (stars) key += ":★" + stars;
      if (ea.rarity_upgrades) key += ":R";
      if (ea.gems || ea.hot_potato_count || ea.ability_scroll) key = null; // upgraded: price varies
      label = label.replace(/[✪➊➋➌➍➎]/g, "").trim();
    }
    return { key, baseId: base, label };
  }

  // ---- AH ----
  function ahFee(price) {
    const pct = price >= 100e6 ? 0.025 : price >= 10e6 ? 0.02 : 0.01;
    const claim = price > 1e6 ? 0.01 * price : 0; // collection tax over 1M
    return pct * price + claim + 100; // + small duration fee
  }
  // listings: [{key, baseId, label, price, uuid, tier}]
  function indexListings(listings) {
    const byKey = new Map(), lowestById = {};
    for (const l of listings) {
      if (!lowestById[l.baseId] || l.price < lowestById[l.baseId].price) lowestById[l.baseId] = { price: l.price, label: l.label };
      if (!l.key) continue;
      let g = byKey.get(l.key); if (!g) byKey.set(l.key, g = []); g.push(l);
    }
    return { byKey, lowestById };
  }
  function computeAhFlips(index, budget, opt = {}) {
    const minProfit = opt.minProfit ?? 100000, minListings = opt.minListings ?? 4, maxRoi = opt.maxRoi ?? 3;
    const out = [];
    for (const [key, g] of index.byKey) {
      if (g.length < minListings) continue;
      g.sort((a, b) => a.price - b.price);
      const buy = g[0].price; if (buy > budget) continue;
      const next = g[1].price, third = g[2].price;
      // sell 1 coin under the current 2nd-cheapest, but never above 115% of the 3rd (anti-manipulation)
      const sell = Math.min(next - 1, third * 1.15);
      const profit = sell - ahFee(sell) - buy;
      const roi = profit / buy;
      if (profit < minProfit || roi > maxRoi) continue;
      out.push({ key, label: g[0].label, tier: g[0].tier, uuid: g[0].uuid, buy, sell: Math.floor(sell), profit: Math.floor(profit), roi, listings: g.length });
    }
    out.sort((a, b) => b.profit - a.profit);
    return out;
  }

  // ---- Bazaar ----
  function computeBzFlips(products, budget, opt = {}) {
    const tax = opt.tax ?? 0.0125, share = opt.share ?? 0.05, minWeekly = opt.minWeekly ?? 50000, maxOrder = 71680;
    const out = [];
    for (const [id, p] of Object.entries(products || {})) {
      const q = p.quick_status; if (!q) continue;
      const buyOrder = q.sellPrice, sellOffer = q.buyPrice; // place buy order at top bid, sell offer at lowest ask
      if (!(buyOrder > 0 && sellOffer > 0)) continue;
      const weekly = Math.min(q.buyMovingWeek, q.sellMovingWeek);
      if (weekly < minWeekly) continue;
      const bo = buyOrder + 0.1, so = sellOffer - 0.1;
      const margin = so * (1 - tax) - bo;
      if (margin <= 0) continue;
      const pct = margin / bo;
      if (pct < (opt.minPct ?? 0.02) || pct > 2) continue;
      const hourly = weekly / 168;
      const units = Math.max(0, Math.min(Math.floor(budget / bo), Math.floor(hourly * share * 4), maxOrder));
      if (!units) continue;
      out.push({ id, name: niceId(id), buyOrder: bo, sellOffer: so, margin, pct, weekly, units, cost: units * bo, profit: units * margin });
    }
    out.sort((a, b) => b.profit - a.profit);
    return out;
  }
  function niceId(id) { return id.replace(/^ENCHANTMENT_/, "").replace(/_/g, " ").toLowerCase().replace(/\b\w/g, c => c.toUpperCase()); }

  // ---- Prices for guide ----
  function priceOf(id, bazaar, lowestById) {
    const bz = bazaar && bazaar[id];
    if (bz && bz.quick_status && bz.quick_status.buyPrice > 0) return { price: bz.quick_status.buyPrice, src: "BZ" };
    const ah = lowestById && lowestById[id];
    if (ah) return { price: ah.price, src: "AH" };
    return { price: null, src: "—" };
  }

  function buildGuide(prog, xp, tables, bazaar, lowestById) {
    const res = [];
    for (const [key, sk] of Object.entries(prog.skills)) {
      const t = key === "DUNGEONS" ? { perLevel: CATA_XP, cap: 50 } : (tables[key] || { perLevel: SKILL_XP, cap: DEFAULT_CAPS[key] });
      const info = levelInfo(xp[key] || 0, t.perLevel, t.cap);
      let cur = -1; sk.tiers.forEach((tr, i) => { if (info.level >= tr.level) cur = i; });
      const tiers = sk.tiers.map((tr, i) => {
        const items = tr.items.map(it => {
          const parts = it.ids.map(id => ({ id, ...priceOf(id, bazaar, lowestById) }));
          const known = parts.filter(p => p.price != null);
          return { name: it.name, parts, price: known.length ? known.reduce((s, p) => s + p.price, 0) : null, complete: known.length === parts.length };
        });
        const total = items.reduce((s, it) => s + (it.price || 0), 0);
        return { ...tr, items, total, state: i < cur ? "done" : i === cur ? "current" : "locked",
          xpNeeded: info.level >= tr.level ? 0 : xpToReach(xp[key] || 0, t.perLevel, tr.level) };
      });
      const next = tiers.find(tr => tr.state === "locked") || null;
      res.push({ key, name: sk.name, info, tiers, current: tiers[cur] || null, next });
    }
    return res;
  }

  // ---- Recommendations ----
  function recommend(guide, budget, bz, ah) {
    const recs = [];
    for (const g of guide) {
      const cur = g.current, nx = g.next;
      if (cur && cur.total && cur.total <= budget && cur.items.some(i => i.price)) {
        recs.push({ score: 70 + Math.min(20, (budget - cur.total) / Math.max(budget, 1) * 20), skill: g.name,
          text: `Buy your ${g.name} "${cur.title}" gear (${cur.items.map(i => i.name).join(", ")}) for about ${fmt(cur.total)}. You already meet the level.` });
      }
      if (nx) {
        const lv = nx.level - g.info.level;
        recs.push({ score: Math.max(5, 60 - lv * 6), skill: g.name,
          text: `Level ${g.name} from ${g.info.level} to ${nx.level} (${fmt(nx.xpNeeded)} XP, ${lv} level${lv === 1 ? "" : "s"}) to unlock the "${nx.title}" tier. ${nx.tip || ""}` });
      } else {
        recs.push({ score: 10, skill: g.name, text: `${g.name} is at the top tier in this guide. Keep pushing toward level ${g.info.cap}.` });
      }
    }
    const nextCosts = guide.filter(g => g.next).map(g => g.next.total).filter(Boolean);
    const cheapestGoal = nextCosts.length ? Math.min(...nextCosts) : 0;
    if (cheapestGoal > budget) {
      const gap = cheapestGoal - budget;
      if (bz && bz[0]) recs.push({ score: 65, skill: "Money", text: `You're ${fmt(gap)} short of your next gear tier. Best Bazaar flip right now: ${bz[0].name} (~${fmt(bz[0].profit)} per cycle).` });
      if (ah && ah[0]) recs.push({ score: 64, skill: "Money", text: `Best AH flip in budget: ${ah[0].label} — buy ${fmt(ah[0].buy)}, relist ${fmt(ah[0].sell)} (+${fmt(ah[0].profit)}).` });
    }
    recs.sort((a, b) => b.score - a.score);
    return recs.slice(0, 7);
  }

  function fmt(n) {
    if (n == null || isNaN(n)) return "—";
    const a = Math.abs(n);
    if (a >= 1e9) return (n / 1e9).toFixed(2) + "B";
    if (a >= 1e6) return (n / 1e6).toFixed(2) + "M";
    if (a >= 1e3) return (n / 1e3).toFixed(1) + "k";
    return a < 10 ? n.toFixed(1) : Math.round(n).toString();
  }

  return { SKILL_XP, CATA_XP, DEFAULT_CAPS, levelInfo, xpToReach, cumulative, skillTablesFromResource, parseProfiles, parseNbt, b64ToU8, itemKey, ahFee, indexListings, computeAhFlips, computeBzFlips, priceOf, buildGuide, recommend, fmt, niceId };
})();
if (typeof module !== "undefined") module.exports = CH;
