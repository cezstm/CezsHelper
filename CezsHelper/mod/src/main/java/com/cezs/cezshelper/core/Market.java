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
    public record AhFlip(String key, String label, String tier, String uuid, long buy, long sell, long profit, double roi, int listings, int sold) {}
    public record BzFlip(String id, String name, double buyOrder, double sellOffer, double margin, double pct,
                         double weekly, long units, double cost, double profit) {}

    public static final class AhIndex {
        public final Map<String, List<Listing>> byKey = new HashMap<>();
        public final Map<String, Long> lowestById = new HashMap<>();
        public int count;
        public long scannedAt;
    }

    public record ItemKey(String key, String baseId, String label) {}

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

    /** Recent BIN sales per item key, built up from /auctions_ended across scans. */
    public static final class SalesLog {
        private record Sale(long time, long price) {}
        private final Map<String, Deque<Sale>> byKey = new HashMap<>();
        private final Set<String> seen = new HashSet<>();

        public synchronized void ingest(JsonObject endedJson) {
            if (endedJson == null || !endedJson.has("auctions")) return;
            for (JsonElement el : endedJson.getAsJsonArray("auctions")) {
                JsonObject a = el.getAsJsonObject();
                if (!a.has("bin") || !a.get("bin").getAsBoolean()) continue;
                String id = a.has("auction_id") ? a.get("auction_id").getAsString() : null;
                if (id == null || !seen.add(id)) continue;
                ItemKey k = keyOf(a.get("item_bytes").getAsString(), null);
                if (k == null || k.key() == null) continue;
                long t = a.has("timestamp") ? a.get("timestamp").getAsLong() : System.currentTimeMillis();
                byKey.computeIfAbsent(k.key(), x -> new ArrayDeque<>()).addLast(new Sale(t, a.get("price").getAsLong()));
            }
            long cutoff = System.currentTimeMillis() - 24 * 3600_000L;
            byKey.values().forEach(d -> { while (!d.isEmpty() && d.peekFirst().time() < cutoff) d.pollFirst(); });
            byKey.values().removeIf(Deque::isEmpty);
            if (seen.size() > 200_000) seen.clear();
        }

        public synchronized int count(String key) { var d = byKey.get(key); return d == null ? 0 : d.size(); }

        public synchronized double median(String key) {
            var d = byKey.get(key);
            if (d == null || d.isEmpty()) return -1;
            long[] p = d.stream().mapToLong(Sale::price).sorted().toArray();
            return p[p.length / 2];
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
    public static List<AhFlip> ahFlips(AhIndex idx, SalesLog sales, double budget, long minProfit) {
        List<AhFlip> out = new ArrayList<>();
        for (var e : idx.byKey.entrySet()) {
            List<Listing> g = e.getValue();
            if (g.size() < 6) continue;                       // need a real market
            g.sort(Comparator.comparingLong(Listing::price));
            long buy = g.get(0).price();
            if (buy > budget || buy < 1000) continue;
            long p1 = g.get(1).price(), p2 = g.get(2).price(), p3 = g.get(3).price();
            long[] next = {p1, p2, p3};
            Arrays.sort(next);
            double sell = Math.min(p1 - 1, next[1]);
            int sold = sales == null ? 0 : sales.count(e.getKey());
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
            out.add(new AhFlip(e.getKey(), f.label(), f.tier(), f.uuid(), buy, (long) sell, (long) profit, roi, g.size(), sold));
        }
        // items that actually sell come first, then by profit
        out.sort(Comparator.comparingInt((AhFlip f) -> f.sold() >= 3 ? 0 : 1).thenComparing(Comparator.comparingLong(AhFlip::profit).reversed()));
        return out;
    }

    // ---------------- Bazaar ----------------
    public static List<BzFlip> bzFlips(JsonObject products, double budget, double tax) {
        List<BzFlip> out = new ArrayList<>();
        if (products == null) return out;
        for (Map.Entry<String, JsonElement> e : products.entrySet()) {
            JsonObject p = e.getValue().getAsJsonObject();
            if (!p.has("quick_status")) continue;
            JsonObject q = p.getAsJsonObject("quick_status");
            double buyOrder = q.get("sellPrice").getAsDouble(), sellOffer = q.get("buyPrice").getAsDouble();
            if (buyOrder <= 0 || sellOffer <= 0) continue;
            double weekly = Math.min(q.get("buyMovingWeek").getAsDouble(), q.get("sellMovingWeek").getAsDouble());
            if (weekly < 50_000) continue;
            double bo = buyOrder + 0.1, so = sellOffer - 0.1;
            double margin = so * (1 - tax) - bo;
            if (margin <= 0) continue;
            double pct = margin / bo;
            if (pct < 0.02 || pct > 2) continue;
            double hourly = weekly / 168;
            long units = (long) Math.max(0, Math.min(Math.min(Math.floor(budget / bo), Math.floor(hourly * 0.05 * 4)), 71680));
            if (units <= 0) continue;
            out.add(new BzFlip(e.getKey(), Fmt.nice(e.getKey()), bo, so, margin, pct, weekly, units, units * bo, units * margin));
        }
        out.sort(Comparator.comparingDouble(BzFlip::profit).reversed());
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
