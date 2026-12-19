package com.cezs.cezshelper.client;

import com.cezs.cezshelper.core.DataManager;
import com.cezs.cezshelper.core.Fmt;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The /cezshelper GUI. Built only from vanilla widgets (Button, EditBox, StringWidget) and with no
 * custom render code, so it survives the rendering changes between Minecraft 26.x releases.
 */
public final class CezsScreen extends Screen {
    private static final String[] TABS = {"Overview", "Bazaar", "AH", "Guide", "Next", "Settings"};
    private static final String[] SKILLS = {"COMBAT", "FISHING", "MINING", "DUNGEONS", "FORAGING"};
    private static final String[] SKILL_NAMES = {"Combat", "Fishing", "Mining", "Dungeons", "Foraging"};
    private static final double[] TAXES = {0.0125, 0.01125, 0.01};
    private static final long[] MIN_PROFITS = {50_000, 100_000, 500_000, 1_000_000};

    private static int tab = 0;
    private static String skill = "COMBAT";
    private static int page = 0;

    private final DataManager data = CezsHelperClient.DATA;
    private int seenVersion = -1;
    private EditBox keyBox, uuidBox, profileBox;

    public CezsScreen() { super(Component.literal("CezsHelper")); }

    @Override
    protected void init() {
        seenVersion = data.version.get();
        int margin = 10, w = this.width - margin * 2;

        // Tabs
        int tw = w / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            Button b = Button.builder(Component.literal(i == tab ? "> " + TABS[i] + " <" : TABS[i]), btn -> { tab = idx; page = 0; rebuildWidgets(); })
                    .bounds(margin + i * tw, 8, tw - 2, 20).build();
            addRenderableWidget(b);
        }

        // Status line
        String st = data.status + (data.profile != null ? "   |   Budget " + Fmt.coins(data.balance()) : "");
        addLabel(margin, 32, trim(st, w), data.status.startsWith("Error") || data.status.contains("failed") ? ChatFormatting.RED : ChatFormatting.GRAY);

        int top = 46;
        if (tab == 3) { // skill selector
            int sw = w / SKILLS.length;
            for (int i = 0; i < SKILLS.length; i++) {
                final String k = SKILLS[i];
                addRenderableWidget(Button.builder(Component.literal(k.equals(skill) ? "[" + SKILL_NAMES[i] + "]" : SKILL_NAMES[i]),
                        btn -> { skill = k; page = 0; rebuildWidgets(); }).bounds(margin + i * sw, top, sw - 2, 20).build());
            }
            top += 26;
        }

        int bottom = this.height - 30;
        if (tab == 5) { initSettings(margin, top, w); }
        else { drawLines(content(), margin, top, w, bottom); }

        // Bottom bar
        int bw = Math.min(90, (w - 8) / 5);
        int y = this.height - 26;
        Button refresh = Button.builder(Component.literal("Refresh"), b -> { data.refresh(); }).bounds(margin, y, bw, 20).build();
        Button scan = Button.builder(Component.literal(data.scanProgress >= 0 ? "Scanning " + Math.round(data.scanProgress * 100) + "%" : "Scan AH"),
                b -> { data.scanAuctions(); }).bounds(margin + bw + 2, y, bw, 20).build();
        refresh.active = scan.active = !data.busy;
        addRenderableWidget(refresh);
        addRenderableWidget(scan);
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(this.width - margin - bw, y, bw, 20).build());
    }

    private List<Pages.Line> content() {
        return switch (tab) {
            case 1 -> Pages.bazaar(data);
            case 2 -> Pages.auctions(data);
            case 3 -> Pages.guide(data, skill);
            case 4 -> Pages.next(data);
            default -> Pages.overview(data);
        };
    }

    /** Word-wraps the lines into the content area and adds paging buttons if needed. */
    private void drawLines(List<Pages.Line> src, int x, int top, int w, int bottom) {
        List<Pages.Line> wrapped = new ArrayList<>();
        for (Pages.Line l : src) wrap(l, w, wrapped);
        int lh = 11, per = Math.max(1, (bottom - top - 4) / lh);
        int pages = Math.max(1, (wrapped.size() + per - 1) / per);
        page = Math.max(0, Math.min(page, pages - 1));
        int start = page * per;
        for (int i = start; i < Math.min(wrapped.size(), start + per); i++) {
            Pages.Line l = wrapped.get(i);
            if (!l.text().isEmpty()) addLabel(x, top + (i - start) * lh, l.text(), l.color());
        }
        if (pages > 1) {
            int cx = this.width / 2, y = this.height - 26;
            Button prev = Button.builder(Component.literal("<"), b -> { page--; rebuildWidgets(); }).bounds(cx - 50, y, 20, 20).build();
            Button next = Button.builder(Component.literal(">"), b -> { page++; rebuildWidgets(); }).bounds(cx + 30, y, 20, 20).build();
            prev.active = page > 0; next.active = page < pages - 1;
            addRenderableWidget(prev); addRenderableWidget(next);
            addLabel(cx - 24, y + 6, (page + 1) + " / " + pages, ChatFormatting.GRAY);
        }
    }

    private void initSettings(int x, int top, int w) {
        int fw = Math.min(320, w);
        addLabel(x, top, "Hypixel API key (developer.hypixel.net):", ChatFormatting.YELLOW);
        keyBox = new EditBox(this.font, x, top + 11, fw, 18, Component.literal("API key"));
        keyBox.setMaxLength(64); keyBox.setValue(data.config.apiKey);
        addRenderableWidget(keyBox);

        addLabel(x, top + 34, "Profile name (blank = active profile):", ChatFormatting.YELLOW);
        profileBox = new EditBox(this.font, x, top + 45, fw, 18, Component.literal("Profile"));
        profileBox.setMaxLength(32); profileBox.setValue(data.config.profile);
        addRenderableWidget(profileBox);

        addLabel(x, top + 68, "Player UUID override (blank = you):", ChatFormatting.YELLOW);
        uuidBox = new EditBox(this.font, x, top + 79, fw, 18, Component.literal("UUID"));
        uuidBox.setMaxLength(40); uuidBox.setValue(data.config.uuidOverride);
        addRenderableWidget(uuidBox);

        int y = top + 104, bw = (fw - 4) / 3;
        addRenderableWidget(Button.builder(Component.literal("Bank in budget: " + (data.config.includeBank ? "ON" : "OFF")), b -> {
            data.config.includeBank = !data.config.includeBank; saveFields(); data.recompute(); rebuildWidgets();
        }).bounds(x, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("BZ tax " + Fmt.pct(data.config.bazaarTax)), b -> {
            data.config.bazaarTax = cycle(TAXES, data.config.bazaarTax); saveFields(); data.recompute(); rebuildWidgets();
        }).bounds(x + bw + 2, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Min AH " + Fmt.coins(data.config.minAhProfit)), b -> {
            data.config.minAhProfit = (long) cycle(MIN_PROFITS, data.config.minAhProfit); saveFields(); data.recompute(); rebuildWidgets();
        }).bounds(x + 2 * bw + 4, y, bw, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Save and load profile"), b -> {
            saveFields(); data.refresh(); tab = 0; rebuildWidgets();
        }).bounds(x, y + 26, fw, 20).build());
        addLabel(x, y + 52, "Your key is saved in .minecraft/config/cezshelper.json. Don't show it on stream.", ChatFormatting.GRAY);
    }

    private void saveFields() {
        if (keyBox != null) data.config.apiKey = keyBox.getValue().trim();
        if (profileBox != null) data.config.profile = profileBox.getValue().trim();
        if (uuidBox != null) data.config.uuidOverride = uuidBox.getValue().trim();
        data.config.save();
    }

    private static double cycle(double[] opts, double cur) {
        for (int i = 0; i < opts.length; i++) if (Math.abs(opts[i] - cur) < 1e-9) return opts[(i + 1) % opts.length];
        return opts[0];
    }
    private static double cycle(long[] opts, long cur) {
        for (int i = 0; i < opts.length; i++) if (opts[i] == cur) return opts[(i + 1) % opts.length];
        return opts[0];
    }

    private void addLabel(int x, int y, String text, ChatFormatting color) {
        Component c = Component.literal(text).withStyle(color);
        // width = text width, so the label sits left-aligned whatever StringWidget's default alignment is
        addRenderableWidget(new StringWidget(x, y, this.font.width(c) + 2, 10, c, this.font));
    }

    private String trim(String s, int w) {
        if (this.font.width(s) <= w) return s;
        while (s.length() > 3 && this.font.width(s + "...") > w) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    private void wrap(Pages.Line l, int w, List<Pages.Line> out) {
        String text = l.text();
        if (text.isEmpty() || this.font.width(text) <= w) { out.add(l); return; }
        String indent = text.startsWith("   ") ? "     " : "  ";
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            String trial = cur.isEmpty() ? word : cur + " " + word;
            if (this.font.width(trial) > w && !cur.isEmpty()) {
                out.add(new Pages.Line(cur.toString(), l.color()));
                cur = new StringBuilder(indent + word);
            } else {
                cur = new StringBuilder(trial);
            }
        }
        if (!cur.isEmpty()) out.add(new Pages.Line(cur.toString(), l.color()));
    }

    @Override
    public void tick() {
        super.tick();
        // Redraw when background data changes (but don't wipe what's being typed in Settings).
        if (tab != 5 && data.version.get() != seenVersion) rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
