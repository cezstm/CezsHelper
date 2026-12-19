package com.cezs.cezshelper.client;

import com.cezs.cezshelper.core.*;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class CezsHelperClient implements ClientModInitializer {
    public static DataManager DATA;
    private static Screen pendingScreen;

    @Override
    public void onInitializeClient() {
        Config cfg = Config.load(FabricLoader.getInstance().getConfigDir().resolve("cezshelper.json"));
        DATA = new DataManager(cfg, loadProgression(), () -> Minecraft.getInstance().getUser().getProfileId().toString());

        // Screens opened from a chat command must wait one tick, or the closing chat screen replaces them.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pendingScreen != null) { Screen s = pendingScreen; pendingScreen = null; ScreenCompat.open(s); }
        });

        // Flip panel beside Hypixel's /ah and /bz chest menus.
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            MarketPanel panel = MarketPanel.forScreen(screen);
            if (panel != null) {
                Screens.getWidgets(screen).add(panel);
                panel.autoRefresh();
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
            ClientCommands.literal("cezshelper")
                .executes(ctx -> { openGui(); return 1; })
                .then(ClientCommands.literal("gui").executes(ctx -> { openGui(); return 1; }))
                .then(ClientCommands.literal("refresh").executes(ctx -> {
                    say(ctx, "Refreshing profile and Bazaar...", ChatFormatting.GRAY);
                    DATA.refresh().thenRun(() -> Minecraft.getInstance().execute(() -> say(ctx, DATA.status, ChatFormatting.YELLOW)));
                    return 1; }))
                .then(ClientCommands.literal("scan").executes(ctx -> {
                    say(ctx, "Scanning the Auction House (20-60s)...", ChatFormatting.GRAY);
                    DATA.scanAuctions().thenRun(() -> Minecraft.getInstance().execute(() -> say(ctx, DATA.status, ChatFormatting.YELLOW)));
                    return 1; }))
                .then(ClientCommands.literal("bz").executes(ctx -> { chatLines(ctx, Pages.bazaar(DATA), 12); return 1; }))
                .then(ClientCommands.literal("ah").executes(ctx -> { chatLines(ctx, Pages.auctions(DATA), 12); return 1; }))
                .then(ClientCommands.literal("guide").executes(ctx -> { chatLines(ctx, Pages.guideSummary(DATA), 20); return 1; }))
                .then(ClientCommands.literal("next").executes(ctx -> { chatLines(ctx, Pages.next(DATA), 16); return 1; }))
                .then(ClientCommands.literal("help").executes(ctx -> { chatLines(ctx, Pages.help(), 20); return 1; }))
        ));

        if (!cfg.apiKey.isBlank()) DATA.refresh();
    }

    public static void openGui() { pendingScreen = new DashboardScreen(); }

    /** Sends a chat command (without the slash) to the server, e.g. "viewauction <id>". */
    public static void runCommand(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) mc.getConnection().sendCommand(command);
    }

    private static void say(CommandContext<FabricClientCommandSource> ctx, String s, ChatFormatting c) {
        ctx.getSource().sendFeedback(Component.literal("[CezsHelper] ").withStyle(ChatFormatting.GOLD).append(Component.literal(s).withStyle(c)));
    }

    private static void chatLines(CommandContext<FabricClientCommandSource> ctx, List<Pages.Line> lines, int max) {
        if (DATA.bazaar == null && DATA.profile == null) { say(ctx, "No data yet - run /cezshelper refresh", ChatFormatting.RED); return; }
        int n = 0;
        for (Pages.Line l : lines) { if (n++ >= max) break; ctx.getSource().sendFeedback(Component.literal(l.text()).withStyle(l.color())); }
        if (lines.size() > max) say(ctx, "...more in /cezshelper", ChatFormatting.GRAY);
    }

    private static JsonObject loadProgression() {
        try (InputStream in = CezsHelperClient.class.getResourceAsStream("/assets/cezshelper/progression.json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("CezsHelper: missing progression.json", e);
        }
    }
}
