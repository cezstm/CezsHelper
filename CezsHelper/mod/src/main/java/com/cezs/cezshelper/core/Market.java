package com.cezs.cezshelper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.*;

/** Auction House and Bazaar flip maths. Mirrors web/core.js. */
public final class Market {
    private Market() {}

    // ---------------- Auction House ----------------
    public record Listing(String key, String baseId, String label, long price, String uuid, String tier) {}
    public record AhFlip(String key, String label, String tier, String uuid, long buy, long sell, long profit, double roi, int listings, int sold, double perDay) {}
    /** profit = for the suggested amount; perHour = expected profit per hour at a realistic fill rate. */
    public record BzFlip(String id, String name, double buyOrder, double sellOffer, double margin, double pct,
                         double weekly, long units, double cost, double profit, double perHour, double hoursToFill) {}

    public static final class AhIndex {
        public final Map<String, List<Listing>> byKey = new HashMap<>();
        public final Map<String, Long> lowestById = new HashMap<>();
        public int count;
        public long scannedAt;
    }

    public record ItemKey(String key, String baseId, String label) {}

    /** Skins, dyes, runes and other looks-only items: they sell slowly, so they're hidden by default. */
    public static boolean isCosmetic(String baseId) {
        String id = baseId.toUpperCase(Locale.ROOT);
        return id.contains("SKIN") || id.startsWith("DYE_") || id.contains("RUNE") || id.startsWith("PET_ITEM_SKIN")
                || id.endsWith("_HAT") || id.startsWith("HAT_") || id.contains("BALLOON") || id.contains("FURNITURE")
                || id.contains("EMOTE") || id.contains("FIREWORK") || id.contains("_TROPHY") || id.contains("PAINTING")
                || id.contains("BACKPACK_SKIN") || id.contains("CAKE_SOUL") || id.startsWith("NEW_YEAR_CAKE")
                || id.contains("ENDER_CHEST_SKIN") || id.contains("PARTY_HAT") || id.contains("_STATUE");
    }

    /** Extras that change an item's price too much to compare it with plain copies. */
    private static final Set<String> SKIP_IF_PRESENT = Set.of("gems", "hot_potato_count", "ability_scroll", "art_of_war_count",
            "dye_item", "skin", "runes", "power_ability_scroll", "mana_disintegrator_count", "thunder_charge", "polarvoid",
            "tuned_transmission", "ethermerge", "farming_for_dummies_count", "wood_singularity_count", "jalapeno_count");

    /**
     * Groups an item with copies that are worth the same. Returns key=null when the item has
     * extras (gems, scrolls, dyes, skins, mid-level pets...) that make price comparison unreliable.
     */
    @SuppressWarnings("unchecked")
    public static ItemKey keyOf(String itemBytes, String nameHint) {
        Object root;
        try { root = Nbt.readBase64Gzip(itemBytes); } catch (Exception e) { return null; }
        Map<String, Object> ea = Nbt.extraAttributes(root);
        String id = String.valueOf(ea.getOrDefault("id", "UNKNOWN"));
        String label = (nameHint != null && !nameHint.isEmpty() ? nameHint : Nbt.displayName(root))
                .replaceAll("§.", "").replaceAll("[✪➊➋➌➍➎]", "").trim();
        String base = id;
        StringBuilder key = new StringBuilder(id);

        if (id.equals("PET")) {
            if (!(ea.get("petInfo") instanceof String pi)) return new ItemKey(null, base, label);
            try {
                JsonObject p = JsonParser.parseString(pi).getAsJsonObject();
                base = "PET:" + p.get("type").getAsString();
                var m = java.util.regex.Pattern.compile("\\[Lvl (\\d+)]").matcher(label);
                int lvl = m.find() ? Integer.parseInt(m.group(1)) : -1;
                if (lvl != 1 && lvl != 100 && lvl != 200) return new ItemKey(null, base, label); // in-between levels vary too much
                key = new StringBuilder(base).append(':').append(p.get("tier").getAsString()).append(":L").append(lvl);
                if (p.has("heldItem")) key.append(":H=").append(p.get("heldItem").getAsString());
                if (p.has("skin")) key.append(":S=").append(p.get("skin").getAsString());
                if (p.has("candyUsed") && p.get("candyUsed").getAsInt() > 0) key.append(":candy");
            } catch (Exception e) { return new ItemKey(null, base, label); }
            return new ItemKey(key.toString(), base, label);
        }

        if (id.equals("ENCHANTED_BOOK")) {
            if (ea.get("enchantments") instanceof Map<?, ?> m && m.size() == 1) {
                var e = m.entrySet().iterator().next();
                String k = "BOOK:" + String.valueOf(e.getKey()).toUpperCase(Locale.ROOT) + "_" + e.getValue();
                return new ItemKey(k, k, "Book: " + Fmt.nice(String.valueOf(e.getKey())) + " " + e.getValue());
            }
            return new ItemKey(null, base, label);
        }

        for (String x : SKIP_IF_PRESENT) if (ea.containsKey(x)) return new ItemKey(null, base, label);
        final StringBuilder kb = key;

        Object stars = ea.containsKey("upgrade_level") ? ea.get("upgrade_level") : ea.get("dungeon_item_level");
        if (stars != null && !"0".equals(String.valueOf(stars))) key.append(":*").append(stars);
        if (ea.containsKey("rarity_upgrades")) key.append(":recomb");
        if (ea.containsKey("talisman_enrichment")) key.append(":E=").append(ea.get("talisman_enrichment"));
        // Kuudra / Crimson attributes decide most of these items' value
        if (ea.get("attributes") instanceof Map<?, ?> at && !at.isEmpty()) {
            new TreeMap<>((Map<String, Object>) at).forEach((k, v) -> kb.append(":A=").append(k).append(v));
        }
        // valuable enchants: any ultimate enchant, or any enchant at level 6+
        if (ea.get("enchantments") instanceof Map<?, ?> en) {
            new TreeMap<>((Map<String, Object>) en).forEach((k, v) -> {
                int lv = v instanceof Number n ? n.intValue() : 0;
                if (k.startsWith("ultimate_") || lv >= 6) kb.append(":X=").append(k).append(lv);
            });
        }
        return new ItemKey(key.toString(), base, label);
    }

    /** One active BIN auction -> Listing, or null if it isn't usable. */
    public static Listing toListing(JsonObject a) {
        if (!a.has("bin") || !a.get("bin").getAsBoolean()) return null;
        if (a.has("claimed") && a.get("claimed").getAsBoolean()) return null;
        if (a.has("end") && a.get("end").getAsLong() < System.currentTimeMillis()) return null;
        ItemKey k = keyOf(a.get("item_bytes").getAsString(), a.get("item_name").getAsString());
        if (k == null) return null;
        return new Listing(k.key(), k.baseId(), k.label(), a.get("starting_bid").getAsLong(), a.get("uuid").getAsString(),
                a.has("tier") ? a.get("tier").getAsString() : "");
    }

    /**
     * Real BIN sales per item key, collected from /auctions_ended every minute while the game runs
     * and saved between sessions. Used to price flips and to tell fast sellers from slow ones.
     */
    public static final class SalesLog {
        private static final long KEEP_MS = 48 * 3600_000L;
        private static final int MAX_PER_KEY = 80;
        private final Map<String, Deque<long[]>> byKey = new HashMap<>(); // [time, price]
        private final Set<String> seen = new HashSet<>();
        private long since = 0;   // when continuous collection started
        private long lastPoll = 0;

        public synchronized void ingest(JsonObject endedJson) {
            long now = System.currentTimeMillis();
            // a gap of 10+ minutes between polls means we missed sales: restart the window
            if (since == 0 || now - lastPoll > 10 * 60_000L) since = now;
            lastPoll = now;
            if (endedJson == null || !endedJson.has("auctions")) return;
            for (JsonElement el : endedJson.getAsJsonArray("auctions")) {
                JsonObject a = el.getAsJsonObject();
                if (!a.has("bin") || !a.get("bin").getAsBoolean()) continue;
                String id = a.has("auction_id") ? a.get("auction_id").getAsString() : null;
                if (id == null || !seen.add(id)) continue;
                ItemKey k = keyOf(a.get("item_bytes").getAsString(), null);
                if (k == null || k.key() == null) continue;
                long t = a.has("timestamp") ? a.get("timestamp").getAsLong() : now;
                Deque<long[]> d = byKey.computeIfAbsent(k.key(), x -> new ArrayDeque<>());
                d.addLast(new long[]{t, a.get("price").getAsLong()});
                while (d.size() > MAX_PER_KEY) d.pollFirst();
            }
            prune(now);
            if (seen.size() > 300_000) seen.clear();
        }

        private void prune(long now) {
            byKey.values().forEach(d -> { while (!d.isEmpty() && d.peekFirst()[0] < now - KEEP_MS) d.pollFirst(); });
            byKey.values().removeIf(Deque::isEmpty);
        }

        /** Minutes of continuous sale history we have. */
        public synchronized long windowMinutes() { return since == 0 ? 0 : (System.currentTimeMillis() - since) / 60_000L; }

        /** Sales in the last 24h (or in our window, if shorter). */
        public synchronized int count(String key) {
            var d = byKey.get(key);
            if (d == null) return 0;
            long cut = System.currentTimeMillis() - 24 * 3600_000L;
            int n = 0; for (long[] s : d) if (s[0] >= cut) n++;
            return n;
        }

        /** Estimated sales per day, scaled from however long we've been collecting. */
        public synchronized double perDay(String key) {
            double hours = Math.max(1, Math.min(24, windowMinutes() / 60.0));
            return count(key) * 24.0 / hours;
        }

        public synchronized double median(String key) {
            var d = byKey.get(key);
            if (d == null || d.isEmpty()) return -1;
            long[] p = d.stream().mapToLong(x -> x[1]).sorted().toArray();
            return p[p.length / 2];
        }

        public synchronized void save(java.nio.file.Path file) {
            try {
                JsonObject root = new JsonObject();
                root.addProperty("since", since);
                root.addProperty("lastPoll", lastPoll);
                JsonObject all = new JsonObject();
                byKey.forEach((k, d) -> {
                    com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
                    for (long[] s : d) { com.google.gson.JsonArray e = new com.google.gson.JsonArray(); e.add(s[0]); e.add(s[1]); arr.add(e); }
                    all.add(k, arr);
                });
                root.add("sales", all);
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, root.toString());
            } catch (Exception ignored) {}
        }

        public synchronized void load(java.nio.file.Path file) {
            try {
                if (!java.nio.file.Files.exists(file)) return;
                JsonObject root = JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
                since = root.get("since").getAsLong();
                lastPoll = root.get("lastPoll").getAsLong();
                for (var e : root.getAsJsonObject("sales").entrySet()) {
                    Deque<long[]> d = new ArrayDeque<>();
                    for (JsonElement x : e.getValue().getAsJsonArray()) {
                        var a = x.getAsJsonArray();
                        d.addLast(new long[]{a.get(0).getAsLong(), a.get(1).getAsLong()});
                    }
                    byKey.put(e.getKey(), d);
                }
                prune(System.currentTimeMillis());
            } catch (Exception ignored) {}
        }
    }

    public static void add(AhIndex idx, Listing l) {
        idx.count++;
        idx.lowestById.merge(l.baseId(), l.price(), Math::min);
        if (l.key() != null) idx.byKey.computeIfAbsent(l.key(), k -> new ArrayList<>()).add(l);
    }

    public static double ahFee(double price) {
        double pct = price >= 100e6 ? 0.025 : price >= 10e6 ? 0.02 : 0.01;
        double claim = price > 1e6 ? 0.01 * price : 0;
        return pct * price + claim + 100;
    }

    /**
     * A flip = the cheapest BIN of an item that is clearly under what identical copies list for
     * (and, when we have them, recently sold for). Resale is the lower of: 1 coin under the
     * 2nd-cheapest listing, the median of the next 3 listings, and 98% of the recent sale median.
     */
    public static List<AhFlip> ahFlips(AhIndex idx, SalesLog sales, double budget, long minProfit, boolean fastOnly, boolean hideCosmetics) {
        long window = sales == null ? 0 : sales.windowMinutes();
        List<AhFlip> out = new ArrayList<>();
        for (var e : idx.byKey.entrySet()) {
            List<Listing> g = e.getValue();
            if (g.size() < 6) continue;                       // need a real market
            if (hideCosmetics && isCosmetic(g.get(0).baseId())) continue;
            int sold = sales == null ? 0 : sales.count(e.getKey());
            double perDay = sales == null ? 0 : sales.perDay(e.getKey());
            if (fastOnly) {
                // must actually sell: 3+ sales and ~6+ a day once we have 2h of history (2+ sales before that)
                if (window >= 120 ? (sold < 3 || perDay < 6) : sold < 2) continue;
            }
            g.sort(Comparator.comparingLong(Listing::price));
            long buy = g.get(0).price();
            if (buy > budget || buy < 1000) continue;
            long p1 = g.get(1).price(), p2 = g.get(2).price(), p3 = g.get(3).price();
            long[] next = {p1, p2, p3};
            Arrays.sort(next);
            double sell = Math.min(p1 - 1, next[1]);
            if (sold >= 3) {
                // real sales decide the price
                sell = Math.min(sell, sales.median(e.getKey()) * 0.98);
            } else {
                // no sales seen yet: never assume more than +25% over the buy price
                sell = Math.min(sell, buy * 1.25);
            }
            // a gap bigger than 50% usually means the "same" item isn't really the same: skip it
            if (buy < Math.min(p1, next[1]) * 0.5) continue;
            double profit = sell - ahFee(sell) - buy;
            double roi = profit / buy;
            if (profit < minProfit || roi < 0.04) continue;
            Listing f = g.get(0);
            out.add(new AhFlip(e.getKey(), f.label(), f.tier(), f.uuid(), buy, (long) sell, (long) profit, roi, g.size(), sold, perDay));
        }
        // best = profit you can realistically repeat: profit x how often it sells (capped at 48/day)
        out.sort(Comparator.comparingDouble((AhFlip f) -> f.profit() * Math.max(0.5, Math.min(48, f.perDay()))).reversed());
        return out;
    }

    // ---------------- Bazaar ----------------
    /**
     * Bazaar flips ranked by realistic profit per hour. Your buy order fills when other players
     * insta-sell; your sell offer fills when they insta-buy. We assume you get ~10% of the slower
     * side's volume, size the order to about two hours of fills, and skip thin or wild markets.
     */
    public static List<BzFlip> bzFlips(JsonObject products, double budget, double tax) {
        List<BzFlip> out = new ArrayList<>();
        if (products == null) return out;
        for (Map.Entry<String, JsonElement> e : products.entrySet()) {
            JsonObject p = e.getValue().getAsJsonObject();
            if (!p.has("quick_status")) continue;
            JsonObject q = p.getAsJsonObject("quick_status");
            double buyOrder = q.get("sellPrice").getAsDouble(), sellOffer = q.get("buyPrice").getAsDouble();
            if (buyOrder <= 0 || sellOffer <= 0) continue;
            double instaSellsPerHour = q.get("sellMovingWeek").getAsDouble() / 168; // fills our buy order
            double instaBuysPerHour = q.get("buyMovingWeek").getAsDouble() / 168;   // fills our sell offer
            double slower = Math.min(instaSellsPerHour, instaBuysPerHour);
            double bo = buyOrder + 0.1, so = sellOffer - 0.1;
            if (slower * bo < 2_000_000) continue;              // under 2M coins/hour traded: too slow
            double margin = so * (1 - tax) - bo;
            if (margin <= 0) continue;
            double pct = margin / bo;
            if (pct < 0.015 || pct > 0.5) continue;              // tiny or suspicious spreads
            double rate = slower * 0.10;                         // units/hour you can expect
            long units = (long) Math.max(0, Math.min(Math.min(Math.floor(budget / bo), Math.ceil(rate * 2)), 71680));
            if (units <= 0) continue;
            double perHour = margin * Math.min(rate, units);
            out.add(new BzFlip(e.getKey(), Fmt.nice(e.getKey()), bo, so, margin, pct, Math.min(q.get("buyMovingWeek").getAsDouble(), q.get("sellMovingWeek").getAsDouble()),
                    units, units * bo, units * margin, perHour, units / Math.max(0.01, rate)));
        }
        out.sort(Comparator.comparingDouble(BzFlip::perHour).reversed());
        return out;
    }

    /** Price for the guide: Bazaar insta-buy first, then lowest AH BIN, else -1. */
    public static double priceOf(String id, JsonObject bazaar, AhIndex idx) {
        if (bazaar != null && bazaar.has(id)) {
            JsonObject q = bazaar.getAsJsonObject(id).getAsJsonObject("quick_status");
            if (q != null && q.get("buyPrice").getAsDouble() > 0) return q.get("buyPrice").getAsDouble();
        }
        if (idx != null && idx.lowestById.containsKey(id)) return idx.lowestById.get(id);
        return -1;
    }
}
