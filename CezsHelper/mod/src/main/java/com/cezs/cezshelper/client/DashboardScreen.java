package com.cezs.cezshelper.client;

import com.cezs.cezshelper.client.ui.*;
import com.cezs.cezshelper.core.*;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** The /cezshelper window: sidebar navigation, header, and custom-drawn pages. */
public final class DashboardScreen extends BridgeScreen {
    enum Page { DASHBOARD("Dashboard", "Everything at a glance"), BAZAAR("Bazaar flips", "Buy order → sell offer, after tax"),
        AUCTIONS("AH flips", "Cheapest BIN vs the next listings"), GUIDE("Progression", "Gear tiers and live prices"),
        NEXT("Next steps", "What to work on now"), SETTINGS("Settings", "API key and preferences");
        final String title, sub; Page(String t, String s) { title = t; sub = s; } }

    private static Page page = Page.DASHBOARD;
    private static String skill = "COMBAT";
    private static final String[] SKILLS = {"COMBAT", "FISHING", "MINING", "DUNGEONS", "FORAGING"};
    private static final double[] TAXES = {0.0125, 0.01125, 0.01};
    private static final long[] MIN_PROFITS = {50_000, 100_000, 500_000, 1_000_000, 5_000_000};

    private final DataManager data = CezsHelperClient.DATA;
    private final Hits hits = new Hits();
    private double scroll;
    private int contentHeight;
    private EditBox keyBox;
    private String saveNote = "";

    // layout, recomputed every frame
    private int wx, wy, ww, wh, cx, cy, cw, ch;
    private static final int SIDEBAR = 104, HEADER = 32;

    public DashboardScreen() { super(Component.literal("CezsHelper")); }

    private void layout() {
        ww = Math.min(this.width - 16, 580);
        wh = Math.min(this.height - 16, 330);
        wx = (this.width - ww) / 2;
        wy = (this.height - wh) / 2;
        cx = wx + SIDEBAR + 10;
        cy = wy + HEADER + 6;
        cw = ww - SIDEBAR - 20;
        ch = wh - HEADER - 12;
    }

    @Override
    protected void init() {
        layout();
        // Second route for clicks: Fabric's hook inside Minecraft's mouse handler. If we handle the
        // click here we cancel it, so it isn't processed twice.
        ScreenMouseEvents.allowMouseClick(this).register((screen, event) -> !(event.button() == 0 && onMouseClick(event.x(), event.y())));
        keyBox = null;
        if (page == Page.SETTINGS) { // the text box only exists on the Settings page
            keyBox = new EditBox(this.font, cx + 8, cy + 30, Math.min(cw - 16, 260), 16, Component.literal("API key"));
            keyBox.setMaxLength(64);
            keyBox.setValue(data.config.apiKey);
            addRenderableWidget(keyBox);
        }
    }

    private void go(Page p) {
        boolean rebuild = (page == Page.SETTINGS) != (p == Page.SETTINGS);
        page = p; scroll = 0;
        if (rebuild) rebuildWidgets();
    }

    // ------------------------------------------------------------------ frame
    @Override
    protected void draw(Canvas c, int mx, int my) {
        layout();
        hits.clear();
        c.rect(0, 0, this.width, this.height, Theme.SHADE);

        // window + drop shadow
        c.rect(wx + 3, wy + 3, ww, wh, 0x60000000);
        c.rect(wx, wy, ww, wh, Theme.WINDOW);
        c.border(wx, wy, ww, wh, Theme.LINE);

        drawSidebar(c, mx, my);
        drawHeader(c, mx, my);

        c.scissor(cx - 2, cy, cw + 4, ch);
        hits.clip(cy, cy + ch);
        int top = cy - (int) scroll;
        int h = switch (page) {
            case DASHBOARD -> pageDashboard(c, top, mx, my);
            case BAZAAR -> pageBazaar(c, top, mx, my);
            case AUCTIONS -> pageAuctions(c, top, mx, my);
            case GUIDE -> pageGuide(c, top, mx, my);
            case NEXT -> pageNext(c, top, mx, my);
            case SETTINGS -> pageSettings(c, cy, mx, my);
        };
        hits.unclip();
        c.endScissor();
        contentHeight = h;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentHeight - ch)));
        drawScrollbar(c);
        hits.publish();
        // shows briefly after a click that hit nothing - helps diagnose input problems
        if (System.currentTimeMillis() - missAt < 6000) {
            String d = "Click at " + missInfo + " · targets " + hits.size() + " · screen " + this.width + "x" + this.height;
            c.rect(wx, wy + wh + 2, c.width(d) + 8, 11, 0xE0000000);
            c.text(d, wx + 4, wy + wh + 4, Theme.MUTED);
        }
    }

    private void drawSidebar(Canvas c, int mx, int my) {
        c.rect(wx + 1, wy + 1, SIDEBAR - 1, wh - 2, Theme.SIDEBAR);
        c.rect(wx + SIDEBAR, wy + 1, 1, wh - 2, Theme.LINE);

        // logo: a gold coin with a "C"
        int lx = wx + 9, ly = wy + 9;
        c.rect(lx, ly, 14, 14, Theme.GOLD);
        c.rect(lx + 1, ly + 1, 12, 1, 0x60FFFFFF);
        c.rect(lx + 3, ly + 3, 8, 8, Theme.GOLD_DK);
        c.text("C", lx + 5, ly + 3, Theme.GOLD);
        c.textShadow("Cezs", lx + 19, ly + 3, Theme.INK);
        c.textShadow("Helper", lx + 19 + c.width("Cezs"), ly + 3, Theme.GOLD);

        int y = wy + 34;
        y = section(c, "Overview", y);
        y = nav(c, Page.DASHBOARD, "◆", y, mx, my);
        y = section(c, "Market", y + 4);
        y = nav(c, Page.BAZAAR, "≡", y, mx, my);
        y = nav(c, Page.AUCTIONS, "⚖", y, mx, my);
        y = section(c, "Grow", y + 4);
        y = nav(c, Page.GUIDE, "▲", y, mx, my);
        y = nav(c, Page.NEXT, "➜", y, mx, my);
        y = section(c, "Setup", y + 4);
        nav(c, Page.SETTINGS, "⚙", y, mx, my);

        // wallet footer
        int fy = wy + wh - 40;
        c.rect(wx + 8, fy - 5, SIDEBAR - 16, 1, Theme.LINE);
        var p = data.profile;
        footerRow(c, "Purse", p == null ? "-" : Fmt.coins(p.purse()), fy, Theme.GOLD);
        footerRow(c, "Bank", p == null ? "-" : p.bankApiOn() ? Fmt.coins(p.bank()) : "off", fy + 11, Theme.GOLD);
        footerRow(c, "Budget", p == null ? "-" : Fmt.coins(data.balance()), fy + 22, Theme.GREEN);
    }

    private int section(Canvas c, String s, int y) { c.text(s, wx + 10, y, Theme.FAINT); return y + 11; }

    private int nav(Canvas c, Page p, String icon, int y, int mx, int my) {
        int x = wx + 5, w = SIDEBAR - 10, h = 14;
        boolean on = page == p, hover = Hits.inside(mx, my, x, y, w, h);
        if (on) { c.rect(x, y, w, h, 0x33FFB627); c.rect(x, y, 2, h, Theme.GOLD); }
        else if (hover) c.rect(x, y, w, h, 0x18FFFFFF);
        c.text(icon, x + 7, y + 3, on ? Theme.GOLD : Theme.MUTED);
        c.text(p == Page.NEXT ? "Next steps" : p == Page.GUIDE ? "Progression" : p.title.replace(" flips", ""), x + 19, y + 3, on ? Theme.INK : Theme.MUTED);
        String badge = switch (p) {
            case BAZAAR -> data.bzFlips.isEmpty() ? "" : String.valueOf(Math.min(99, data.bzFlips.size()));
            case AUCTIONS -> data.ahFlips.isEmpty() ? "" : String.valueOf(Math.min(99, data.ahFlips.size()));
            case NEXT -> data.recs.isEmpty() ? "" : String.valueOf(data.recs.size());
            default -> "";
        };
        if (!badge.isEmpty()) c.textRight(badge, x + w - 5, y + 3, Theme.FAINT);
        hits.add(x, y, w, h, () -> go(p));
        return y + h + 1;
    }

    private void footerRow(Canvas c, String k, String v, int y, int col) {
        c.text(k, wx + 10, y, Theme.MUTED);
        c.textRight(v, wx + SIDEBAR - 10, y, col);
    }

    private void drawHeader(Canvas c, int mx, int my) {
        int hx = wx + SIDEBAR + 1, hw = ww - SIDEBAR - 2;
        c.rect(hx, wy + 1, hw, HEADER, 0xFF151927);
        c.rect(hx, wy + HEADER, hw, 1, Theme.LINE);
        c.big(page.title, cx, wy + 7, Theme.INK, 1.25f);
        c.text(page.sub, cx, wy + 20, Theme.MUTED);

        // right side: status pill + refresh
        int rx = wx + ww - 10;
        boolean busy = data.busy;
        int bw = 52;
        button(c, busy ? "Working…" : "↻ Refresh", rx - bw, wy + 9, bw, 14, false, !busy, () -> data.refresh(), mx, my);
        String st; int col;
        if (data.scanProgress >= 0) { st = "Scanning AH " + Math.round(data.scanProgress * 100) + "%"; col = Theme.BLUE; }
        else if (busy) { st = "Loading…"; col = Theme.BLUE; }
        else if (data.status.startsWith("Error") || data.status.contains("failed")) { st = "Error"; col = Theme.RED; }
        else if (data.profile != null) { st = "● " + data.profile.name(); col = Theme.GREEN; }
        else { st = "Not signed in"; col = Theme.GOLD; }
        int pw = c.width(st) + 10;
        c.rect(rx - bw - 6 - pw, wy + 10, pw, 12, Canvas.alpha(col, 0x30));
        c.text(st, rx - bw - 1 - pw, wy + 12, col);
    }

    private void drawScrollbar(Canvas c) {
        if (contentHeight <= ch) return;
        int x = wx + ww - 5, track = ch;
        int th = Math.max(16, track * ch / contentHeight);
        int ty = cy + (int) ((track - th) * (scroll / Math.max(1, contentHeight - ch)));
        c.rect(x, cy, 2, track, 0x30FFFFFF);
        c.rect(x, ty, 2, th, Theme.GOLD);
    }

    private void button(Canvas c, String label, int x, int y, int w, int h, boolean primary, boolean enabled, Runnable r, int mx, int my) {
        boolean hover = enabled && Hits.inside(mx, my, x, y, w, h);
        int bg = !enabled ? 0xFF22263A : primary ? (hover ? 0xFFFFC54D : Theme.GOLD) : (hover ? 0xFF2E3450 : Theme.CARD_HI);
        int fg = !enabled ? Theme.FAINT : primary ? 0xFF1A1300 : Theme.INK;
        c.rect(x, y, w, h, bg);
        if (!primary) c.border(x, y, w, h, Theme.LINE);
        c.textCenter(label, x + w / 2, y + (h - 8) / 2, fg);
        if (enabled) hits.add(x, y, w, h, r);
    }

    private List<String> wrap(Canvas c, String text, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            String t = cur.isEmpty() ? word : cur + " " + word;
            if (c.width(t) > w && !cur.isEmpty()) { out.add(cur.toString()); cur = new StringBuilder(word); }
            else cur = new StringBuilder(t);
        }
        if (!cur.isEmpty()) out.add(cur.toString());
        return out;
    }

    private int empty(Canvas c, int y, String msg, String hint) {
        c.card(cx, y, cw, 46);
        c.textCenter(msg, cx + cw / 2, y + 12, Theme.INK);
        c.textCenter(hint, cx + cw / 2, y + 26, Theme.MUTED);
        return 50;
    }

    private static String ago(long t) {
        if (t <= 0) return "never";
        long m = (System.currentTimeMillis() - t) / 60000;
        return m < 1 ? "just now" : m < 60 ? m + "m ago" : (m / 60) + "h ago";
    }

    // ------------------------------------------------------------------ pages
    private int pageDashboard(Canvas c, int y0, int mx, int my) {
        int y = y0, gap = 6, half = (cw - gap) / 2;
        var p = data.profile;

        // Wallet
        int ww1 = (int) (cw * 0.42);
        c.card(cx, y, ww1, 62);
        c.cardTitle(cx, y, ww1, "Wallet", Theme.GOLD);
        c.big(p == null ? "-" : Fmt.coins(data.balance()), cx + 7, y + 20, Theme.GOLD, 2f);
        c.text(data.config.includeBank ? "purse + bank" : "purse only", cx + 7, y + 40, Theme.MUTED);
        if (p != null) c.text("Purse " + Fmt.coins(p.purse()) + "  ·  Bank " + (p.bankApiOn() ? Fmt.coins(p.bank()) : "API off"), cx + 7, y + 50, Theme.FAINT);

        // Market
        int mx0 = cx + ww1 + gap, mw = cw - ww1 - gap;
        c.card(mx0, y, mw, 62);
        c.cardTitle(mx0, y, mw, "Market", Theme.BLUE);
        dot(c, mx0 + 7, y + 21, data.bazaar != null ? Theme.GREEN : Theme.FAINT);
        c.text("Bazaar", mx0 + 14, y + 19, Theme.INK);
        c.textRight(data.bazaar == null ? "not loaded" : "updated " + ago(data.bazaarAt), mx0 + mw - 7, y + 19, Theme.MUTED);
        dot(c, mx0 + 7, y + 33, data.ah != null ? Theme.GREEN : Theme.FAINT);
        c.text("Auction House", mx0 + 14, y + 31, Theme.INK);
        c.textRight(data.ah == null ? "not scanned" : ago(data.ah.scannedAt), mx0 + mw - 7, y + 31, Theme.MUTED);
        if (data.scanProgress >= 0) c.bar(mx0 + 7, y + 46, mw - 14, 6, data.scanProgress, Theme.BLUE);
        else button(c, data.ah == null ? "Scan Auction House" : "Rescan", mx0 + 7, y + 43, mw - 14, 13, true, !data.busy, data::scanAuctions, mx, my);
        y += 62 + gap;

        // Next step
        String rec = data.recs.isEmpty() ? (p == null ? "Add your API key in Settings, then press Refresh." : "Press Refresh to build recommendations.") : data.recs.get(0).text();
        List<String> lines = wrap(c, rec, cw - 18);
        int nh = 20 + Math.min(3, lines.size()) * 10 + 4;
        c.card(cx, y, cw, nh);
        c.rect(cx, y, 2, nh, Theme.GREEN);
        c.text("NEXT STEP", cx + 8, y + 6, Theme.GREEN);
        if (!data.recs.isEmpty()) c.textRight(data.recs.get(0).skill(), cx + cw - 7, y + 6, Theme.FAINT);
        for (int i = 0; i < Math.min(3, lines.size()); i++) c.text(lines.get(i), cx + 8, y + 18 + i * 10, Theme.INK);
        hits.add(cx, y, cw, nh, () -> go(p == null ? Page.SETTINGS : Page.NEXT));
        y += nh + gap;

        // Skills
        int sh = 16 + 5 * 18 + 2;
        c.card(cx, y, half, sh);
        c.cardTitle(cx, y, half, "Skills", Theme.PURPLE);
        int sy = y + 18;
        if (data.guide.isEmpty()) c.text("Load your profile to see levels", cx + 7, sy + 4, Theme.MUTED);
        for (var g : data.guide) {
            int col = Theme.skill(g.key());
            boolean hov = Hits.inside(mx, my, cx + 2, sy - 1, half - 4, 17);
            if (hov) c.rect(cx + 2, sy - 1, half - 4, 17, 0x14FFFFFF);
            c.text(g.name(), cx + 7, sy, Theme.INK);
            c.textRight(String.valueOf(g.info().level()), cx + half - 7, sy, col);
            c.bar(cx + 7, sy + 10, half - 14, 3, g.info().progress(), col);
            final String key = g.key();
            hits.add(cx + 2, sy - 1, half - 4, 17, () -> { skill = key; go(Page.GUIDE); });
            sy += 18;
        }

        // Top flips
        int fx = cx + half + gap, fw = cw - half - gap;
        c.card(fx, y, fw, sh);
        c.cardTitle(fx, y, fw, "Top flips", Theme.GREEN);
        int fy = y + 18;
        c.text("Bazaar", fx + 7, fy, Theme.FAINT); fy += 10;
        if (data.bzFlips.isEmpty()) { c.text("-", fx + 7, fy, Theme.MUTED); fy += 11; }
        for (var f : data.bzFlips.subList(0, Math.min(3, data.bzFlips.size()))) {
            c.text(c.trim(f.name(), fw - 60), fx + 7, fy, Theme.INK);
            c.textRight("+" + Fmt.coins(f.perHour()) + "/h", fx + fw - 7, fy, Theme.GREEN);
            fy += 11;
        }
        hits.add(fx, y + 14, fw, fy - y - 14, () -> go(Page.BAZAAR));
        int ay = fy + 2;
        c.text("Auction House", fx + 7, ay, Theme.FAINT); ay += 10;
        if (data.ahFlips.isEmpty()) c.text(data.ah == null ? "scan the AH first" : "-", fx + 7, ay, Theme.MUTED);
        for (var f : data.ahFlips.subList(0, Math.min(3, data.ahFlips.size()))) {
            c.text(c.trim(f.label(), fw - 60), fx + 7, ay, Theme.rarity(f.tier()));
            c.textRight("+" + Fmt.coins(f.profit()), fx + fw - 7, ay, Theme.GREEN);
            ay += 11;
        }
        hits.add(fx, fy, fw, y + sh - fy, () -> go(Page.AUCTIONS));
        y += sh;
        return y - y0 + 4;
    }

    private void dot(Canvas c, int x, int y, int col) { c.rect(x, y, 4, 4, col); }

    private int tableHeader(Canvas c, int y, String[] cols, int[] rights) {
        c.rect(cx, y, cw, 13, Theme.CARD_HI);
        c.text(cols[0], cx + 6, y + 3, Theme.MUTED);
        for (int i = 1; i < cols.length; i++) c.textRight(cols[i], rights[i - 1], y + 3, Theme.MUTED);
        return y + 13;
    }

    private int pageBazaar(Canvas c, int y0, int mx, int my) {
        int y = y0;
        c.card(cx, y, cw, 24);
        c.text("Budget " + (data.profile == null ? "unlimited" : Fmt.coins(data.balance())) + "   ·   tax " + Fmt.pct(data.config.bazaarTax)
                + "   ·   " + data.bzFlips.size() + " flips", cx + 7, y + 8, Theme.MUTED);
        button(c, "Update prices", cx + cw - 82, y + 5, 76, 14, false, true, data::refreshBazaar, mx, my);
        y += 30;
        if (data.bazaar == null) return y - y0 + empty(c, y, "Bazaar not loaded", "Press Refresh at the top right");
        if (data.bzFlips.isEmpty()) return y - y0 + empty(c, y, "No flips fit your budget", "Try again in a few minutes");
        int r = cx + cw - 6;
        int[] rights = {r - 186, r - 140, r - 96, r - 44, r};
        y = tableHeader(c, y, new String[]{"Item", "Buy order", "Sell offer", "Amount", "Profit/h", "Margin"}, rights);
        int i = 0;
        for (var f : data.bzFlips.subList(0, Math.min(60, data.bzFlips.size()))) {
            boolean hov = Hits.inside(mx, my, cx, y, cw, 14) && my >= cy && my < cy + ch;
            c.rect(cx, y, cw, 14, hov ? 0xFF2A3047 : (i % 2 == 0 ? Theme.CARD : Theme.ROW_ALT));
            c.text(c.trim(f.name(), rights[0] - 48 - cx - 6), cx + 6, y + 3, Theme.INK);
            c.textRight(Fmt.coins(f.buyOrder()), rights[0], y + 3, Theme.INK);
            c.textRight(Fmt.coins(f.sellOffer()), rights[1], y + 3, Theme.INK);
            c.textRight(String.format("%,d", f.units()), rights[2], y + 3, Theme.MUTED);
            c.textRight("+" + Fmt.coins(f.perHour()), rights[3], y + 3, Theme.GREEN);
            c.textRight(Fmt.pct(f.pct()), rights[4], y + 3, Theme.TEAL);
            final String name = f.name();
            hits.add(cx, y, cw, 14, () -> CezsHelperClient.runCommand("bz " + name));
            y += 14; i++;
        }
        c.text("Ranked by realistic profit per hour (you get ~10% of the trade volume). Click a row to search it.", cx + 2, y + 5, Theme.FAINT);
        return y - y0 + 18;
    }

    private int pageAuctions(Canvas c, int y0, int mx, int my) {
        int y = y0;
        c.card(cx, y, cw, 24);
        String info = data.ah == null ? "Not scanned yet" : data.ah.count + " BIN auctions · scanned " + ago(data.ah.scannedAt);
        long hist = data.sales.windowMinutes();
        String histTxt = hist < 60 ? hist + "m" : (hist / 60) + "h " + (hist % 60) + "m";
        c.text(c.trim(info + "   ·   sale history " + histTxt + (data.config.fastSellersOnly ? " · fast sellers only" : ""), cw - 100), cx + 7, y + 8, Theme.MUTED);
        if (data.scanProgress >= 0) c.bar(cx + cw - 90, y + 9, 84, 6, data.scanProgress, Theme.BLUE);
        else button(c, "Scan AH", cx + cw - 62, y + 5, 56, 14, true, !data.busy, data::scanAuctions, mx, my);
        y += 30;
        if (data.ah == null) return y - y0 + empty(c, y, "Scan the Auction House to find flips", "Takes 20-60 seconds · opening /ah also starts a scan");
        if (data.ahFlips.isEmpty()) return y - y0 + empty(c, y, data.config.fastSellersOnly && data.sales.windowMinutes() < 120
                ? "Learning which items sell (" + data.sales.windowMinutes() + "m of sale history)" : "No flips fit your budget",
                data.config.fastSellersOnly && data.sales.windowMinutes() < 120 ? "Flips appear as sales are recorded - keep playing for 10-30 min" : "Lower the minimum profit in Settings");
        int r = cx + cw - 6;
        int[] rights = {r - 168, r - 122, r - 76, r - 44, r};
        y = tableHeader(c, y, new String[]{"Item", "Buy", "Relist", "Profit", "ROI", "Sells/day"}, rights);
        int i = 0;
        for (var f : data.ahFlips.subList(0, Math.min(60, data.ahFlips.size()))) {
            boolean hov = Hits.inside(mx, my, cx, y, cw, 14) && my >= cy && my < cy + ch;
            c.rect(cx, y, cw, 14, hov ? 0xFF2A3047 : (i % 2 == 0 ? Theme.CARD : Theme.ROW_ALT));
            c.rect(cx, y, 2, 14, Theme.rarity(f.tier()));
            c.text(c.trim(f.label(), rights[0] - 44 - cx - 6), cx + 6, y + 3, Theme.rarity(f.tier()));
            c.textRight(Fmt.coins(f.buy()), rights[0], y + 3, Theme.INK);
            c.textRight(Fmt.coins(f.sell()), rights[1], y + 3, Theme.INK);
            c.textRight("+" + Fmt.coins(f.profit()), rights[2], y + 3, Theme.GREEN);
            c.textRight(Math.round(f.roi() * 100) + "%", rights[3], y + 3, Theme.TEAL);
            c.textRight(f.sold() > 0 ? String.valueOf(Math.round(f.perDay())) : "-", rights[4], y + 3, f.perDay() >= 12 ? Theme.GREEN : f.perDay() >= 6 ? Theme.GOLD : Theme.FAINT);
            final String uuid = f.uuid();
            hits.add(cx, y, cw, 14, () -> CezsHelperClient.runCommand("viewauction " + uuid));
            y += 14; i++;
        }
        c.text("Ranked by profit x how often it sells. Click a row to open that auction.", cx + 2, y + 5, Theme.FAINT);
        return y - y0 + 18;
    }

    private int pageGuide(Canvas c, int y0, int mx, int my) {
        int y = y0;
        // skill tabs
        int tx = cx;
        for (String k : SKILLS) {
            String name = Fmt.nice(k);
            int w = c.width(name) + 14;
            boolean on = k.equals(skill), hov = Hits.inside(mx, my, tx, y, w, 15);
            c.rect(tx, y, w, 15, on ? Theme.skill(k) : hov ? 0xFF2E3450 : Theme.CARD_HI);
            c.textCenter(name, tx + w / 2, y + 4, on ? 0xFF10121A : Theme.INK);
            hits.add(tx, y, w, 15, () -> { skill = k; scroll = 0; });
            tx += w + 4;
        }
        y += 21;
        var g = data.guide.stream().filter(s -> s.key().equals(skill)).findFirst().orElse(null);
        if (g == null) return y - y0 + empty(c, y, "Load your profile first", "Add your API key in Settings, then press Refresh");
        int col = Theme.skill(skill);
        var in = g.info();

        // hero card
        c.card(cx, y, cw, 50);
        c.rect(cx, y, 2, 50, col);
        String lv = String.valueOf(in.level());
        c.big(lv, cx + 10, y + 9, col, 3f);
        int lx = cx + 16 + c.bigWidth(lv, 3f);
        c.text(g.name() + " level", lx, y + 9, Theme.INK);
        c.text("max " + in.cap(), lx, y + 19, Theme.MUTED);
        int bx = lx + 70, bw = cx + cw - 10 - bx;
        c.bar(bx, y + 11, bw, 5, in.progress(), col);
        c.text(in.need() > 0 ? Fmt.coins(in.into()) + " / " + Fmt.coins(in.need()) + " XP to " + (in.level() + 1) : "Maxed", bx, y + 20, Theme.MUTED);
        String nx = g.next() == null ? "Top tier reached" : "Next: \"" + g.next().title() + "\" at level " + g.next().level() + " · " + Fmt.coins(g.next().xpNeeded()) + " XP to go";
        c.text(c.trim(nx, cw - 20), cx + 10, y + 37, g.next() == null ? Theme.GREEN : Theme.GOLD);
        y += 56;
        if (data.ah == null) { c.text("Tip: scan the AH to price items that aren't on the Bazaar.", cx + 2, y, Theme.FAINT); y += 12; }

        double budget = data.balance();
        for (var t : g.tiers()) {
            int h = 18 + t.items().size() * 11 + (t.tip().isEmpty() ? 2 : 12);
            boolean cur = t.state().equals("current"), done = t.state().equals("done");
            c.card(cx, y, cw, h);
            if (cur) c.border(cx, y, cw, h, col);
            int tc = done ? Theme.MUTED : Theme.INK;
            c.text(t.title(), cx + 8, y + 5, tc);
            int px = cx + 14 + c.width(t.title());
            if (done) c.pill("Done", px, y + 3, Theme.GREEN, 0x3036C060);
            else if (cur) c.pill("Your tier", px, y + 3, 0xFF10121A, col);
            else c.pill("Needs level " + t.level(), px, y + 3, Theme.BLUE, 0x306CB8FF);
            if (t.total() > 0) {
                boolean afford = t.total() <= budget;
                c.textRight(Fmt.coins(t.total()) + (afford ? " ✔" : ""), cx + cw - 8, y + 5, afford ? Theme.GREEN : Theme.GOLD);
            }
            int iy = y + 18;
            for (var it : t.items()) {
                c.text("•", cx + 10, iy, Theme.FAINT);
                c.text(it.name() + (it.ids().size() > 1 ? "  (" + it.ids().size() + " pcs" + (it.complete() ? "" : ", partial") + ")" : ""), cx + 18, iy, done ? Theme.MUTED : Theme.INK);
                c.textRight(it.price() >= 0 ? Fmt.coins(it.price()) : "not listed", cx + cw - 8, iy, it.price() >= 0 ? Theme.GOLD : Theme.FAINT);
                iy += 11;
            }
            if (!t.tip().isEmpty()) c.text(c.trim(t.tip(), cw - 20), cx + 10, iy + 1, Theme.FAINT);
            y += h + 5;
        }
        return y - y0;
    }

    private int pageNext(Canvas c, int y0, int mx, int my) {
        int y = y0;
        if (data.recs.isEmpty()) return empty(c, y, "No recommendations yet", "Add your API key in Settings, then press Refresh");
        int n = 1;
        for (var r : data.recs) {
            List<String> lines = wrap(c, r.text(), cw - 44);
            int h = Math.max(30, 16 + lines.size() * 10);
            c.card(cx, y, cw, h);
            int col = r.skill().equals("Money") ? Theme.GOLD : Theme.skill(r.skill().toUpperCase());
            c.rect(cx + 7, y + 7, 18, 18, col);
            c.textCenter(String.valueOf(n++), cx + 16, y + 12, 0xFF10121A);
            c.text(r.skill(), cx + 32, y + 6, col);
            for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), cx + 32, y + 17 + i * 10, Theme.INK);
            y += h + 5;
        }
        return y - y0;
    }

    private int pageSettings(Canvas c, int y0, int mx, int my) {
        int y = y0;
        c.card(cx, y, cw, 74);
        c.cardTitle(cx, y, cw, "Hypixel API key", Theme.GOLD);
        c.text("Get one at developer.hypixel.net, then paste it with Ctrl+V.", cx + 8, y + 18, Theme.MUTED);
        // keyBox sits at cy+30 (placed in init)
        int bx = cx + 8 + Math.min(cw - 16, 260) + 6;
        if (bx + 70 < cx + cw) button(c, "Save & load", bx, y + 30, 70, 16, true, true, this::save, mx, my);
        else button(c, "Save & load", cx + 8, y + 50, 80, 14, true, true, this::save, mx, my);
        if (!saveNote.isEmpty()) c.text(saveNote, cx + 8, y + 58, Theme.GREEN);
        y += 80;

        c.card(cx, y, cw, 124);
        c.cardTitle(cx, y, cw, "Preferences", Theme.BLUE);
        int ry = y + 19;
        var p = data.profile;
        ry = settingRow(c, "SkyBlock profile", data.config.profile.isBlank() ? (p == null ? "Active" : "Active (" + p.name() + ")") : data.config.profile, ry, mx, my, () -> {
            if (p == null || p.names().isEmpty()) return;
            List<String> opts = new ArrayList<>(); opts.add(""); opts.addAll(p.names());
            int i = opts.indexOf(data.config.profile);
            data.config.profile = opts.get((i + 1) % opts.size());
            data.config.save();
        });
        ry = settingRow(c, "Count bank in budget", data.config.includeBank ? "ON" : "OFF", ry, mx, my, () -> { data.config.includeBank = !data.config.includeBank; data.config.save(); data.recompute(); });
        ry = settingRow(c, "Bazaar tax", Fmt.pct(data.config.bazaarTax), ry, mx, my, () -> { data.config.bazaarTax = next(TAXES, data.config.bazaarTax); data.config.save(); data.recompute(); });
        ry = settingRow(c, "Minimum AH profit", Fmt.coins(data.config.minAhProfit), ry, mx, my, () -> { data.config.minAhProfit = next(MIN_PROFITS, data.config.minAhProfit); data.config.save(); data.recompute(); });
        ry = settingRow(c, "Flip panel in /ah and /bz", data.config.menuPanels ? "ON" : "OFF", ry, mx, my, () -> { data.config.menuPanels = !data.config.menuPanels; data.config.save(); });
        ry = settingRow(c, "Auto-scan AH when /ah opens", data.config.autoScanAh ? "ON" : "OFF", ry, mx, my, () -> { data.config.autoScanAh = !data.config.autoScanAh; data.config.save(); });
        ry = settingRow(c, "AH: only items that sell fast", data.config.fastSellersOnly ? "ON" : "OFF", ry, mx, my, () -> { data.config.fastSellersOnly = !data.config.fastSellersOnly; data.config.save(); data.recompute(); });
        settingRow(c, "AH: hide cosmetics (skins, dyes, runes)", data.config.hideCosmetics ? "ON" : "OFF", ry, mx, my, () -> { data.config.hideCosmetics = !data.config.hideCosmetics; data.config.save(); data.recompute(); });
        return wh;
    }

    private int settingRow(Canvas c, String label, String value, int y, int mx, int my, Runnable r) {
        int x = cx + 4, w = cw - 8;
        boolean hov = Hits.inside(mx, my, x, y - 2, w, 13);
        if (hov) c.rect(x, y - 2, w, 13, 0x14FFFFFF);
        c.text(label, cx + 8, y, Theme.INK);
        int col = value.equals("ON") ? Theme.GREEN : value.equals("OFF") ? Theme.RED : Theme.GOLD;
        int vw = c.width(value) + 10;
        c.rect(cx + cw - 8 - vw, y - 2, vw, 12, Canvas.alpha(col, 0x30));
        c.textRight(value, cx + cw - 13, y, col);
        hits.add(x, y - 2, w, 13, r);
        return y + 13;
    }

    private static double next(double[] o, double cur) { for (int i = 0; i < o.length; i++) if (Math.abs(o[i] - cur) < 1e-9) return o[(i + 1) % o.length]; return o[0]; }
    private static long next(long[] o, long cur) { for (int i = 0; i < o.length; i++) if (o[i] == cur) return o[(i + 1) % o.length]; return o[0]; }

    private void save() {
        if (keyBox != null) data.config.apiKey = keyBox.getValue().trim();
        data.config.save();
        saveNote = data.config.apiKey.isBlank() ? "Key cleared." : "Saved - loading your profile…";
        data.refresh();
    }

    // ------------------------------------------------------------------ input
    private long missAt;
    private String missInfo = "";

    @Override
    protected boolean onMouseClick(double x, double y) {
        if (page == Page.SETTINGS && keyBox != null && Hits.inside(x, y, keyBox.getX(), keyBox.getY(), keyBox.getWidth(), keyBox.getHeight())) return false;
        boolean hit = hits.click(x, y);
        if (!hit) { // fall back to Minecraft's own scaled mouse position
            int mx = -1, my = -1;
            try { mx = Mouse.x(); my = Mouse.y(); hit = hits.click(mx, my); } catch (RuntimeException ignored) {}
            if (!hit) { missAt = System.currentTimeMillis(); missInfo = Math.round(x) + "," + Math.round(y) + " (mouse " + mx + "," + my + ")"; }
        }
        if (hit && keyBox != null) keyBox.setFocused(false);
        return hit;
    }

    @Override
    protected boolean onScroll(double x, double y, double amount) {
        if (page == Page.SETTINGS) return false;
        scroll = Math.max(0, Math.min(scroll - amount * 24, Math.max(0, contentHeight - ch)));
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
