package com.cezs.cezshelper.client;

import com.cezs.cezshelper.client.ui.*;
import com.cezs.cezshelper.core.DataManager;
import com.cezs.cezshelper.core.Fmt;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * Flip list shown beside Hypixel's Auction House (/ah) and Bazaar (/bz) chest menus.
 * Click a row to open that auction (/viewauction) or search that Bazaar item (/bz name).
 */
public final class MarketPanel extends BridgeWidget {
    public enum Kind { AH, BZ }

    private static final int CHEST_WIDTH = 176, ROW = 13, HEAD = 30;
    private static int pageIndex = 0;

    private final Kind kind;
    private final DataManager data = CezsHelperClient.DATA;
    private final Hits hits = new Hits();

    private MarketPanel(Kind kind, int x, int y, int w, int h) { super(x, y, w, h); this.kind = kind; }

    /** Returns a panel for Hypixel AH/Bazaar menus, or null for any other screen. */
    public static MarketPanel forScreen(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?>)) return null;
        if (!CezsHelperClient.DATA.config.menuPanels) return null;
        String t = screen.getTitle().getString();
        Kind kind = t.startsWith("Bazaar") ? Kind.BZ
                : (t.contains("Auction House") || t.contains("Auctions Browser") || t.contains("Auction View") || t.contains("Manage Auctions")) ? Kind.AH
                : null;
        if (kind == null) return null;

        int right = (screen.width + CHEST_WIDTH) / 2 + 6;
        int w = Math.min(190, screen.width - right - 6);
        int x = right;
        if (w < 130) { // no room on the right: try the left side
            int leftEdge = (screen.width - CHEST_WIDTH) / 2 - 6;
            w = Math.min(190, leftEdge - 6);
            if (w < 130) return null;
            x = leftEdge - w;
        }
        int h = Math.min(screen.height - 20, HEAD + ROW * 10 + 22);
        int y = Math.max(10, (screen.height - h) / 2);
        return new MarketPanel(kind, x, y, w, h);
    }

    /** Kick off a refresh when the menu opens and the data is old. */
    public void autoRefresh() {
        if (kind == Kind.BZ && data.bazaarStale(120_000)) data.refreshBazaar();
        if (kind == Kind.AH && data.config.autoScanAh && data.auctionsStale(10 * 60_000) && !data.busy) data.scanAuctions();
        if (kind == Kind.AH) data.refreshSales();
    }

    private int rowsPerPage() { return Math.max(1, (getHeight() - HEAD - 22) / ROW); }

    @Override
    protected void draw(Canvas c, int mx, int my) {
        hits.clear();
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        c.rect(x + 2, y + 2, w, h, 0x60000000);
        c.rect(x, y, w, h, Theme.WINDOW);
        c.border(x, y, w, h, Theme.LINE);
        c.rect(x + 1, y + 1, w - 2, 1, Theme.GOLD);

        // header
        c.rect(x + 1, y + 2, w - 2, HEAD - 3, 0xFF151927);
        c.rect(x + 6, y + 7, 8, 8, Theme.GOLD);
        c.rect(x + 8, y + 9, 4, 4, Theme.GOLD_DK);
        c.textShadow(kind == Kind.AH ? "AH flips" : "Bazaar flips", x + 18, y + 7, Theme.INK);
        String budget = data.profile == null ? "any budget" : Fmt.coins(data.balance());
        c.text("for " + budget, x + 18, y + 18, Theme.MUTED);

        String act; boolean busy;
        if (kind == Kind.AH) { busy = data.busy; act = data.scanProgress >= 0 ? Math.round(data.scanProgress * 100) + "%" : "Scan"; }
        else { busy = false; act = "↻"; }
        int bw = c.width(act) + 10, bx = x + w - bw - 5;
        boolean hov = !busy && Hits.inside(mx, my, bx, y + 8, bw, 13);
        c.rect(bx, y + 8, bw, 13, busy ? 0xFF22263A : hov ? 0xFFFFC54D : Theme.GOLD);
        c.textCenter(act, bx + bw / 2, y + 11, busy ? Theme.MUTED : 0xFF1A1300);
        if (!busy) hits.add(bx, y + 8, bw, 13, kind == Kind.AH ? data::scanAuctions : data::refreshBazaar);

        int ry = y + HEAD;
        int per = rowsPerPage();
        int total = kind == Kind.AH ? data.ahFlips.size() : data.bzFlips.size();
        int pages = Math.max(1, (total + per - 1) / per);
        pageIndex = Math.max(0, Math.min(pageIndex, pages - 1));

        if (kind == Kind.AH && data.scanProgress >= 0) {
            c.bar(x + 6, ry + 2, w - 12, 4, data.scanProgress, Theme.BLUE);
            ry += 8;
        }
        if (total == 0) {
            String msg = kind == Kind.AH ? (data.ah == null ? (data.busy ? "Scanning the Auction House…" : "Press Scan to find flips")
                    : data.config.fastSellersOnly && data.sales.windowMinutes() < 120 ? "Learning what sells (" + data.sales.windowMinutes() + "m)…" : "No flips fit your budget")
                    : (data.bazaar == null ? "Loading Bazaar…" : "No flips fit your budget");
            c.textCenter(msg, x + w / 2, ry + 20, Theme.MUTED);
        } else {
            int start = pageIndex * per;
            for (int i = start; i < Math.min(total, start + per); i++) {
                boolean rh = Hits.inside(mx, my, x + 2, ry, w - 4, ROW);
                c.rect(x + 2, ry, w - 4, ROW, rh ? 0xFF2A3047 : (i % 2 == 0 ? Theme.CARD : Theme.ROW_ALT));
                if (kind == Kind.AH) {
                    var f = data.ahFlips.get(i);
                    String profit = "+" + Fmt.coins(f.profit());
                    c.rect(x + 2, ry, 2, ROW, Theme.rarity(f.tier()));
                    c.text(c.trim(f.label(), w - c.width(profit) - 20), x + 7, ry + 3, Theme.rarity(f.tier()));
                    c.textRight(profit, x + w - 6, ry + 3, Theme.GREEN);
                    final String uuid = f.uuid();
                    hits.add(x + 2, ry, w - 4, ROW, () -> CezsHelperClient.runCommand("viewauction " + uuid));
                    if (rh) tooltipLine(c, "Buy " + Fmt.coins(f.buy()) + " → relist " + Fmt.coins(f.sell()) + " · sells ~" + Math.round(f.perDay()) + "/day", x, y + h - 12, w);
                } else {
                    var f = data.bzFlips.get(i);
                    String profit = "+" + Fmt.coins(f.perHour()) + "/h";
                    c.text(c.trim(f.name(), w - c.width(profit) - 18), x + 6, ry + 3, Theme.INK);
                    c.textRight(profit, x + w - 6, ry + 3, Theme.GREEN);
                    final String name = f.name();
                    hits.add(x + 2, ry, w - 4, ROW, () -> CezsHelperClient.runCommand("bz " + name));
                    if (rh) tooltipLine(c, "Order " + Fmt.coins(f.buyOrder()) + " → offer " + Fmt.coins(f.sellOffer()) + " · x" + f.units() + " · ~" + Math.max(1, Math.round(f.hoursToFill())) + "h", x, y + h - 12, w);
                }
                ry += ROW;
            }
        }

        // footer: pager
        int fy = y + h - 12;
        boolean anyHover = Hits.inside(mx, my, x + 2, y + HEAD, w - 4, h - HEAD - 14);
        if (!anyHover) c.text(kind == Kind.AH ? "Click to open the auction" : "Click to search the item", x + 6, fy, Theme.FAINT);
        if (pages > 1 && !anyHover) {
            String pg = (pageIndex + 1) + "/" + pages;
            int px = x + w - 6 - c.width(pg);
            c.text(pg, px, fy, Theme.MUTED);
            c.text("‹", px - 12, fy, pageIndex > 0 ? Theme.GOLD : Theme.FAINT);
            c.text("›", x + w - 4, fy, pageIndex < pages - 1 ? Theme.GOLD : Theme.FAINT);
            hits.add(px - 16, fy - 2, 10, 12, () -> pageIndex = Math.max(0, pageIndex - 1));
            hits.add(x + w - 6, fy - 2, 8, 12, () -> pageIndex++);
        }
        hits.publish();
    }

    private void tooltipLine(Canvas c, String s, int x, int y, int w) {
        c.rect(x + 2, y - 2, w - 4, 12, 0xFF0B0D14);
        c.text(c.trim(s, w - 12), x + 6, y, Theme.GOLD);
    }

    @Override
    protected void onMouseClick(double x, double y) { if (!hits.click(x, y)) { try { hits.click(Mouse.x(), Mouse.y()); } catch (RuntimeException ignored) {} } }
}
