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
    public record AhFlip(String key, String label, String tier, String uuid, long buy, long sell, long profit, double roi, int listings) {}
    public record BzFlip(String id, String name, double buyOrder, double sellOffer, double margin, double pct,
                         double weekly, long units, double cost, double profit) {}

    public static final class AhIndex {
        public final Map<String, List<Listing>> byKey = new HashMap<>();
        public final Map<String, Long> lowestById = new HashMap<>();
        public int count;
        public long scannedAt;
    }

    /** Builds the grouping key for one BIN auction; returns null to skip the auction entirely. */
    public static Listing toListing(JsonObject a) {
        if (!a.has("bin") || !a.get("bin").getAsBoolean()) return null;
        if (a.has("claimed") && a.get("claimed").getAsBoolean()) return null;
        Map<String, Object> ea;
        try { ea = Nbt.extraAttributes(Nbt.readBase64Gzip(a.get("item_bytes").getAsString())); }
        catch (Exception e) { return null; }
        String id = String.valueOf(ea.getOrDefault("id", "UNKNOWN"));
        String label = a.get("item_name").getAsString().replaceAll("§.", "").replaceAll("[✪➊➋➌➍➎]", "").trim();
        String base = id, key = id;
        if (id.equals("PET") && ea.get("petInfo") instanceof String pi) {
            try {
                JsonObject p = JsonParser.parseString(pi).getAsJsonObject();
                base = "PET:" + p.get("type").getAsString();
                int lvl = 0;
                var m = java.util.regex.Pattern.compile("\\[Lvl (\\d+)]").matcher(label);
                if (m.find()) lvl = Integer.parseInt(m.group(1));
                String band = lvl >= 200 ? "200" : lvl >= 100 ? "100" : lvl <= 1 ? "1" : null;
                key = band == null ? null : base + ":" + p.get("tier").getAsString() + ":" + band
                        + (p.has("heldItem") ? ":" + p.get("heldItem").getAsString() : "")
                        + (p.has("skin") ? ":" + p.get("skin").getAsString() : "");
            } catch (Exception e) { key = null; }
        } else if (id.equals("ENCHANTED_BOOK")) {
            Object en = ea.get("enchantments");
            if (en instanceof Map<?, ?> m && m.size() == 1) {
                var e = m.entrySet().iterator().next();
                key = base = "BOOK:" + String.valueOf(e.getKey()).toUpperCase(Locale.ROOT) + "_" + e.getValue();
                label = "Book: " + String.valueOf(e.getKey()).replace('_', ' ') + " " + e.getValue();
            } else key = null;
        } else {
            Object stars = ea.containsKey("upgrade_level") ? ea.get("upgrade_level") : ea.get("dungeon_item_level");
            if (stars != null && !"0".equals(String.valueOf(stars))) key += ":*" + stars;
            if (ea.containsKey("rarity_upgrades")) key += ":R";
            if (ea.containsKey("gems") || ea.containsKey("hot_potato_count") || ea.containsKey("ability_scroll")) key = null;
        }
        return new Listing(key, base, label, a.get("starting_bid").getAsLong(), a.get("uuid").getAsString(),
                a.has("tier") ? a.get("tier").getAsString() : "");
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

    public static List<AhFlip> ahFlips(AhIndex idx, double budget, long minProfit) {
        List<AhFlip> out = new ArrayList<>();
        for (var e : idx.byKey.entrySet()) {
            List<Listing> g = e.getValue();
            if (g.size() < 4) continue;
            g.sort(Comparator.comparingLong(Listing::price));
            long buy = g.get(0).price();
            if (buy > budget) continue;
            double sell = Math.min(g.get(1).price() - 1, g.get(2).price() * 1.15);
            double profit = sell - ahFee(sell) - buy;
            double roi = profit / Math.max(1, buy);
            if (profit < minProfit || roi > 3) continue;
            Listing f = g.get(0);
            out.add(new AhFlip(e.getKey(), f.label(), f.tier(), f.uuid(), buy, (long) sell, (long) profit, roi, g.size()));
        }
        out.sort(Comparator.comparingLong(AhFlip::profit).reversed());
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
