package com.cezs.cezshelper.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.nio.file.Files;
import java.nio.file.Path;

/** Saved to .minecraft/config/cezshelper.json */
public final class Config {
    public String apiKey = "";
    public String uuidOverride = "";
    public String profile = "";
    public boolean includeBank = true;
    public double bazaarTax = 0.0125;
    public long minAhProfit = 100_000;
    public boolean menuPanels = true;      // flip panel next to /ah and /bz
    public boolean autoScanAh = true;      // scan the AH when /ah opens and data is old
    public boolean fastSellersOnly = true; // AH: only items that actually sell regularly
    public boolean hideCosmetics = true;   // AH: hide skins, dyes, runes etc.

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private transient Path path;

    public static Config load(Path path) {
        Config c = null;
        try { if (Files.exists(path)) c = GSON.fromJson(Files.readString(path), Config.class); } catch (Exception ignored) {}
        if (c == null) c = new Config();
        c.path = path;
        return c;
    }

    public Path dir() { return path.getParent(); }

    public void save() {
        try { Files.createDirectories(path.getParent()); Files.writeString(path, GSON.toJson(this)); } catch (Exception ignored) {}
    }
}
