package com.cezs.cezshelper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** Holds all fetched data and runs refreshes / AH scans on a background thread. */
public final class DataManager {
    public final Config config;
    private final JsonObject progression;
    private final Supplier<String> playerUuid;
    private final ExecutorService exec = Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r, "CezsHelper"); t.setDaemon(true); return t; });

    public volatile Progression.Profile profile;
    public volatile JsonObject bazaar;
    public volatile long bazaarAt;
    private volatile boolean bzBusy;
    public volatile Map<String, Progression.Table> tables = Map.of();
    public volatile Market.AhIndex ah;
    public final Market.SalesLog sales = new Market.SalesLog();
    private volatile long salesAt;
    public volatile List<Market.BzFlip> bzFlips = List.of();
    public volatile List<Market.AhFlip> ahFlips = List.of();
    public volatile List<Progression.Skill> guide = List.of();
    public volatile List<Progression.Rec> recs = List.of();
    public volatile String status = "Not loaded yet. Set your API key in Settings, then Refresh.";
    public volatile boolean busy;
    public volatile double scanProgress = -1;
    /** Bumped every time data changes, so the GUI knows to redraw. */
    public final AtomicInteger version = new AtomicInteger();

    public DataManager(Config config, JsonObject progression, Supplier<String> playerUuid) {
        this.config = config; this.progression = progression; this.playerUuid = playerUuid;
        java.nio.file.Path salesFile = config.dir().resolve("cezshelper-sales.json");
        sales.load(salesFile);
        // collect AH sales every minute in the background, save every 5 minutes
        ScheduledExecutorService sched = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "CezsHelper-sales"); t.setDaemon(true); return t; });
        AtomicInteger ticks = new AtomicInteger();
        sched.scheduleAtFixedRate(() -> {
            try {
                sales.ingest(HypixelApi.auctionsEnded());
                salesAt = System.currentTimeMillis();
                if (ah != null) recompute();
                if (ticks.incrementAndGet() % 5 == 0) sales.save(salesFile);
            } catch (Exception ignored) {}
        }, 5, 60, TimeUnit.SECONDS);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> sales.save(salesFile)));
    }

    public double balance() { var p = profile; return p == null ? 0 : p.purse() + (config.includeBank ? p.bank() : 0); }

    private void setStatus(String s) { status = s; version.incrementAndGet(); }

    public CompletableFuture<Void> refresh() {
        if (busy) return CompletableFuture.completedFuture(null);
        busy = true;
        return CompletableFuture.runAsync(() -> {
            try {
                setStatus("Loading Bazaar...");
                bazaar = HypixelApi.bazaar().getAsJsonObject("products");
                bazaarAt = System.currentTimeMillis();
                try { tables = Progression.tablesFromResource(HypixelApi.skills()); } catch (Exception ignored) {}
                if (config.apiKey == null || config.apiKey.isBlank()) {
                    setStatus("Bazaar loaded. Add your Hypixel API key in Settings to load your profile.");
                } else {
                    setStatus("Loading your SkyBlock profile...");
                    String uuid = config.uuidOverride != null && !config.uuidOverride.isBlank() ? config.uuidOverride : playerUuid.get();
                    profile = Progression.parseProfile(HypixelApi.profiles(uuid, config.apiKey), uuid, config.profile);
                    setStatus("Loaded " + profile.name() + (ah == null ? ". Run 'Scan AH' for AH flips and prices." : "."));
                }
            } catch (Exception e) {
                setStatus("Error: " + e.getMessage());
            } finally {
                busy = false; recompute();
            }
        }, exec);
    }

    /** Bazaar-only refresh, used when the /bz menu opens. Doesn't block other work. */
    public void refreshBazaar() {
        if (bzBusy) return;
        bzBusy = true;
        CompletableFuture.runAsync(() -> {
            try { bazaar = HypixelApi.bazaar().getAsJsonObject("products"); bazaarAt = System.currentTimeMillis(); }
            catch (Exception e) { setStatus("Bazaar refresh failed: " + e.getMessage()); }
            finally { bzBusy = false; recompute(); }
        }, exec);
    }

    /** Records the last minute of AH sales; called while /ah is open so sale prices build up. */
    public void refreshSales() {
        if (System.currentTimeMillis() - salesAt < 55_000) return;
        salesAt = System.currentTimeMillis();
        CompletableFuture.runAsync(() -> {
            try { sales.ingest(HypixelApi.auctionsEnded()); recompute(); } catch (Exception ignored) {}
        }, exec);
    }

    public boolean bazaarStale(long maxAgeMs) { return bazaar == null || System.currentTimeMillis() - bazaarAt > maxAgeMs; }
    public boolean auctionsStale(long maxAgeMs) { return ah == null || System.currentTimeMillis() - ah.scannedAt > maxAgeMs; }

    public CompletableFuture<Void> scanAuctions() {
        if (busy) return CompletableFuture.completedFuture(null);
        busy = true;
        return CompletableFuture.runAsync(() -> {
            try {
                setStatus("Scanning Auction House...");
                try { sales.ingest(HypixelApi.auctionsEnded()); salesAt = System.currentTimeMillis(); } catch (Exception ignored) {}
                JsonObject first = HypixelApi.auctions(0);
                int total = first.get("totalPages").getAsInt();
                Market.AhIndex idx = new Market.AhIndex();
                List<Market.Listing> all = Collections.synchronizedList(new ArrayList<>());
                ingest(first, all);
                AtomicInteger done = new AtomicInteger(1);
                List<Future<?>> fs = new ArrayList<>();
                ExecutorService pool = Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r, "CezsHelper-AH"); t.setDaemon(true); return t; });
                for (int p = 1; p < total; p++) {
                    final int page = p;
                    fs.add(pool.submit(() -> {
                        try { ingest(HypixelApi.auctions(page), all); } catch (Exception ignored) {}
                        int d = done.incrementAndGet();
                        scanProgress = d / (double) total;
                        setStatus("Scanning Auction House... " + d + "/" + total);
                    }));
                }
                for (Future<?> f : fs) f.get();
                pool.shutdown();
                synchronized (all) { for (Market.Listing l : all) Market.add(idx, l); }
                idx.scannedAt = System.currentTimeMillis();
                ah = idx;
                setStatus("AH scanned: " + idx.count + " BIN auctions.");
            } catch (Exception e) {
                setStatus("AH scan failed: " + e.getMessage());
            } finally {
                scanProgress = -1; busy = false; recompute();
            }
        }, exec);
    }

    private static void ingest(JsonObject page, List<Market.Listing> out) {
        JsonArray arr = page.getAsJsonArray("auctions");
        if (arr == null) return;
        for (JsonElement el : arr) {
            Market.Listing l = Market.toListing(el.getAsJsonObject());
            if (l != null) out.add(l);
        }
    }

    public synchronized void recompute() {
        double b = profile == null ? 1e12 : balance(); // no profile yet: show flips without a budget cap
        bzFlips = Market.bzFlips(bazaar, b, config.bazaarTax);
        ahFlips = ah == null ? List.of() : Market.ahFlips(ah, sales, b, config.minAhProfit, config.fastSellersOnly, config.hideCosmetics);
        if (profile != null) {
            guide = Progression.buildGuide(progression, profile.xp(), tables, bazaar, ah);
            recs = Progression.recommend(guide, b, bzFlips, ahFlips);
        }
        version.incrementAndGet();
    }
}
