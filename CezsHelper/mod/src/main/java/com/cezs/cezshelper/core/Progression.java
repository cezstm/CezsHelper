package com.cezs.cezshelper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;

/** Skill levels, the progression guide and recommendations. Mirrors web/core.js. */
public final class Progression {
    private Progression() {}

    public static final long[] SKILL_XP = {50,125,200,300,500,750,1000,1500,2000,3500,5000,7500,10000,15000,20000,30000,50000,75000,100000,200000,300000,400000,500000,600000,700000,800000,900000,1000000,1100000,1200000,1300000,1400000,1500000,1600000,1700000,1800000,1900000,2000000,2100000,2200000,2300000,2400000,2500000,2600000,2750000,2900000,3100000,3400000,3700000,4000000,4300000,4600000,4900000,5200000,5500000,5800000,6100000,6400000,6700000,7000000};
    public static final long[] CATA_XP = {50,75,110,160,230,330,470,670,950,1340,1890,2665,3760,5260,7380,10300,14400,20000,27600,38000,52500,71500,97000,132000,180000,243000,328000,445000,600000,800000,1065000,1410000,1900000,2500000,3300000,4300000,5600000,7200000,9200000,12000000,15000000,19000000,24000000,30000000,38000000,48000000,60000000,75000000,93000000,116250000};
    public static final Map<String, Integer> DEFAULT_CAPS = Map.of("COMBAT", 60, "FISHING", 50, "MINING", 60, "FORAGING", 54, "DUNGEONS", 50);

    public record Table(long[] perLevel, int cap) {}
    public record LevelInfo(int level, int cap, double xp, double into, double need) {
        public double progress() { return need > 0 ? into / need : 1; }
    }
    public record Item(String name, List<String> ids, double price, boolean complete) {}
    public record Tier(int level, String title, String tip, List<Item> items, double total, String state, double xpNeeded) {}
    public record Skill(String key, String name, LevelInfo info, List<Tier> tiers, Tier current, Tier next) {}
    public record Rec(double score, String skill, String text) {}

    public static long cumulative(long[] per, int lvl) { long s = 0; for (int i = 0; i < lvl && i < per.length; i++) s += per[i]; return s; }

    public static LevelInfo levelInfo(double xp, Table t) {
        int cap = Math.min(t.cap(), t.perLevel().length), lvl = 0;
        double rest = xp;
        while (lvl < cap && rest >= t.perLevel()[lvl]) { rest -= t.perLevel()[lvl]; lvl++; }
        return new LevelInfo(lvl, cap, xp, rest, lvl < cap ? t.perLevel()[lvl] : 0);
    }

    public static Map<String, Table> tablesFromResource(JsonObject res) {
        Map<String, Table> out = new HashMap<>();
        if (res == null || !res.has("skills")) return out;
        for (var e : res.getAsJsonObject("skills").entrySet()) {
            JsonObject s = e.getValue().getAsJsonObject();
            List<JsonObject> lv = new ArrayList<>();
            s.getAsJsonArray("levels").forEach(x -> lv.add(x.getAsJsonObject()));
            lv.sort(Comparator.comparingInt(x -> x.get("level").getAsInt()));
            long[] per = new long[lv.size()]; long prev = 0;
            for (int i = 0; i < lv.size(); i++) { long tot = lv.get(i).get("totalExpRequired").getAsLong(); per[i] = tot - prev; prev = tot; }
            out.put(e.getKey(), new Table(per, s.has("maxLevel") ? s.get("maxLevel").getAsInt() : per.length));
        }
        return out;
    }

    // ---------------- Profile ----------------
    public record Profile(List<String> names, String name, String gameMode, double purse, double bank, boolean bankApiOn,
                          boolean skillsApiOn, Map<String, Double> xp) {}

    public static Profile parseProfile(JsonObject json, String uuid, String wanted) {
        JsonArray list = json.has("profiles") && json.get("profiles").isJsonArray() ? json.getAsJsonArray("profiles") : new JsonArray();
        if (list.isEmpty()) throw new IllegalStateException("No SkyBlock profiles found for this player.");
        List<String> names = new ArrayList<>();
        JsonObject pick = null, selected = null;
        for (JsonElement el : list) {
            JsonObject p = el.getAsJsonObject();
            String n = p.get("cute_name").getAsString(); names.add(n);
            if (wanted != null && !wanted.isBlank() && n.equalsIgnoreCase(wanted)) pick = p;
            if (p.has("selected") && p.get("selected").getAsBoolean()) selected = p;
        }
        if (pick == null) pick = selected != null ? selected : list.get(0).getAsJsonObject();
        JsonObject members = pick.getAsJsonObject("members");
        String id = uuid.replace("-", "");
        JsonObject m = members.has(id) ? members.getAsJsonObject(id) : members.entrySet().iterator().next().getValue().getAsJsonObject();
        JsonObject exp = obj(obj(m, "player_data"), "experience");
        JsonObject cata = obj(obj(obj(m, "dungeons"), "dungeon_types"), "catacombs");
        double purse = num(obj(m, "currencies"), "coin_purse");
        JsonObject banking = obj(pick, "banking");
        boolean bankOn = banking.has("balance");
        Map<String, Double> xp = new LinkedHashMap<>();
        xp.put("COMBAT", num(exp, "SKILL_COMBAT")); xp.put("FISHING", num(exp, "SKILL_FISHING"));
        xp.put("MINING", num(exp, "SKILL_MINING")); xp.put("DUNGEONS", num(cata, "experience"));
        xp.put("FORAGING", num(exp, "SKILL_FORAGING"));
        return new Profile(names, pick.get("cute_name").getAsString(),
                pick.has("game_mode") ? pick.get("game_mode").getAsString() : "normal",
                purse, bankOn ? banking.get("balance").getAsDouble() : 0, bankOn, exp.size() > 0, xp);
    }

    private static JsonObject obj(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : new JsonObject(); }
    private static double num(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsDouble() : 0; }

    // ---------------- Guide ----------------
    public static List<Skill> buildGuide(JsonObject prog, Map<String, Double> xp, Map<String, Table> tables,
                                         JsonObject bazaar, Market.AhIndex ah) {
        List<Skill> res = new ArrayList<>();
        for (var e : prog.getAsJsonObject("skills").entrySet()) {
            String key = e.getKey();
            JsonObject sk = e.getValue().getAsJsonObject();
            Table t = key.equals("DUNGEONS") ? new Table(CATA_XP, 50)
                    : tables.getOrDefault(key, new Table(SKILL_XP, DEFAULT_CAPS.getOrDefault(key, 60)));
            double x = xp.getOrDefault(key, 0.0);
            LevelInfo info = levelInfo(x, t);
            JsonArray tiersJ = sk.getAsJsonArray("tiers");
            int cur = -1;
            for (int i = 0; i < tiersJ.size(); i++) if (info.level() >= tiersJ.get(i).getAsJsonObject().get("level").getAsInt()) cur = i;
            List<Tier> tiers = new ArrayList<>();
            for (int i = 0; i < tiersJ.size(); i++) {
                JsonObject tj = tiersJ.get(i).getAsJsonObject();
                int lvl = tj.get("level").getAsInt();
                List<Item> items = new ArrayList<>();
                double total = 0;
                for (JsonElement ie : tj.getAsJsonArray("items")) {
                    JsonObject io = ie.getAsJsonObject();
                    List<String> ids = new ArrayList<>();
                    io.getAsJsonArray("ids").forEach(s -> ids.add(s.getAsString()));
                    double sum = 0; int known = 0;
                    for (String id : ids) { double p = Market.priceOf(id, bazaar, ah); if (p >= 0) { sum += p; known++; } }
                    items.add(new Item(io.get("name").getAsString(), ids, known > 0 ? sum : -1, known == ids.size()));
                    if (known > 0) total += sum;
                }
                String state = i < cur ? "done" : i == cur ? "current" : "locked";
                double need = info.level() >= lvl ? 0 : Math.max(0, cumulative(t.perLevel(), lvl) - x);
                tiers.add(new Tier(lvl, tj.get("title").getAsString(), tj.has("tip") ? tj.get("tip").getAsString() : "",
                        items, total, state, need));
            }
            Tier current = cur >= 0 ? tiers.get(cur) : null;
            Tier next = tiers.stream().filter(tr -> tr.state().equals("locked")).findFirst().orElse(null);
            res.add(new Skill(key, sk.get("name").getAsString(), info, tiers, current, next));
        }
        return res;
    }

    public static List<Rec> recommend(List<Skill> guide, double budget, List<Market.BzFlip> bz, List<Market.AhFlip> ah) {
        List<Rec> recs = new ArrayList<>();
        double cheapestNext = Double.MAX_VALUE;
        for (Skill g : guide) {
            Tier cur = g.current(), nx = g.next();
            if (cur != null && cur.total() > 0 && cur.total() <= budget) {
                recs.add(new Rec(70 + Math.min(20, (budget - cur.total()) / Math.max(budget, 1) * 20), g.name(),
                        "Buy your " + g.name() + " \"" + cur.title() + "\" gear for about " + Fmt.coins(cur.total()) + ". You already meet the level."));
            }
            if (nx != null) {
                int lv = nx.level() - g.info().level();
                recs.add(new Rec(Math.max(5, 60 - lv * 6), g.name(), "Level " + g.name() + " " + g.info().level() + " -> " + nx.level()
                        + " (" + Fmt.coins(nx.xpNeeded()) + " XP) to unlock \"" + nx.title() + "\". " + nx.tip()));
                if (nx.total() > 0) cheapestNext = Math.min(cheapestNext, nx.total());
            } else {
                recs.add(new Rec(10, g.name(), g.name() + " is at the top tier in this guide. Keep pushing toward level " + g.info().cap() + "."));
            }
        }
        if (cheapestNext != Double.MAX_VALUE && cheapestNext > budget) {
            String gap = Fmt.coins(cheapestNext - budget);
            if (bz != null && !bz.isEmpty()) recs.add(new Rec(65, "Money", "You're " + gap + " short of your next gear tier. Best Bazaar flip: "
                    + bz.get(0).name() + " (~" + Fmt.coins(bz.get(0).profit()) + " per cycle)."));
            if (ah != null && !ah.isEmpty()) recs.add(new Rec(64, "Money", "Best AH flip: " + ah.get(0).label() + " - buy "
                    + Fmt.coins(ah.get(0).buy()) + ", relist " + Fmt.coins(ah.get(0).sell()) + " (+" + Fmt.coins(ah.get(0).profit()) + ")."));
        }
        recs.sort(Comparator.comparingDouble(Rec::score).reversed());
        return recs.size() > 7 ? recs.subList(0, 7) : recs;
    }
}
