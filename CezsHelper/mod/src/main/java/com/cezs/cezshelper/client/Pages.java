package com.cezs.cezshelper.client;

import com.cezs.cezshelper.core.*;
import net.minecraft.ChatFormatting;

import java.util.ArrayList;
import java.util.List;

/** Text content for each GUI tab and chat command. */
final class Pages {
    record Line(String text, ChatFormatting color) {}

    private Pages() {}

    static List<Line> overview(DataManager d) {
        List<Line> l = new ArrayList<>();
        var p = d.profile;
        if (p == null) {
            l.add(new Line("No profile loaded.", ChatFormatting.RED));
            l.add(new Line("1. Get a key at developer.hypixel.net", ChatFormatting.GRAY));
            l.add(new Line("2. Paste it in the Settings tab and press Save", ChatFormatting.GRAY));
            l.add(new Line("3. Press Refresh", ChatFormatting.GRAY));
            return l;
        }
        l.add(new Line("Profile: " + p.name() + (p.gameMode().equals("normal") ? "" : " (" + p.gameMode() + ")"), ChatFormatting.GOLD));
        l.add(new Line("Purse: " + Fmt.coins(p.purse()) + "    Bank: " + (p.bankApiOn() ? Fmt.coins(p.bank()) : "API off")
                + "    Budget: " + Fmt.coins(d.balance()), ChatFormatting.YELLOW));
        if (!p.bankApiOn()) l.add(new Line("Turn on Banking API in SkyBlock Settings > API Settings to count your bank.", ChatFormatting.RED));
        if (!p.skillsApiOn()) l.add(new Line("Turn on Skills API in SkyBlock Settings > API Settings.", ChatFormatting.RED));
        l.add(new Line("", ChatFormatting.WHITE));
        for (var g : d.guide) {
            l.add(new Line(String.format("%-9s Lv %2d  %s  %s", g.name(), g.info().level(), bar(g.info().progress()),
                    g.next() != null ? "next tier at " + g.next().level() : "top tier"), ChatFormatting.WHITE));
        }
        if (!d.recs.isEmpty()) {
            l.add(new Line("", ChatFormatting.WHITE));
            l.add(new Line("Next step:", ChatFormatting.GOLD));
            l.add(new Line(d.recs.get(0).text(), ChatFormatting.GREEN));
        }
        return l;
    }

    static String bar(double p) {
        int n = (int) Math.round(Math.max(0, Math.min(1, p)) * 10);
        return "[" + "|".repeat(n) + ".".repeat(10 - n) + "]";
    }

    static List<Line> bazaar(DataManager d) {
        List<Line> l = new ArrayList<>();
        l.add(new Line("Bazaar flips for " + (d.profile == null ? "any budget" : Fmt.coins(d.balance())) + " (after " + Fmt.pct(d.config.bazaarTax) + " tax)", ChatFormatting.GOLD));
        if (d.bazaar == null) { l.add(new Line("Not loaded - press Refresh.", ChatFormatting.RED)); return l; }
        if (d.bzFlips.isEmpty()) l.add(new Line("No flips fit your budget right now.", ChatFormatting.GRAY));
        int i = 1;
        for (var f : d.bzFlips.subList(0, Math.min(25, d.bzFlips.size()))) {
            l.add(new Line(i++ + ". " + f.name() + "  +" + Fmt.coins(f.profit()) + " (" + Fmt.pct(f.pct()) + ")", ChatFormatting.GREEN));
            l.add(new Line("   Buy order " + Fmt.coins(f.buyOrder()) + " -> sell offer " + Fmt.coins(f.sellOffer())
                    + "  x" + f.units() + "  cost " + Fmt.coins(f.cost()), ChatFormatting.GRAY));
        }
        return l;
    }

    static List<Line> auctions(DataManager d) {
        List<Line> l = new ArrayList<>();
        l.add(new Line("AH flips for " + (d.profile == null ? "any budget" : Fmt.coins(d.balance())) + " (after AH tax)", ChatFormatting.GOLD));
        if (d.ah == null) { l.add(new Line("Press 'Scan AH' (or /cezshelper scan). Takes 20-60s.", ChatFormatting.GRAY)); return l; }
        long mins = (System.currentTimeMillis() - d.ah.scannedAt) / 60000;
        l.add(new Line("Scanned " + d.ah.count + " BIN auctions " + mins + " min ago.", ChatFormatting.GRAY));
        if (d.ahFlips.isEmpty()) l.add(new Line("No flips fit your budget and minimum profit.", ChatFormatting.GRAY));
        int i = 1;
        for (var f : d.ahFlips.subList(0, Math.min(25, d.ahFlips.size()))) {
            l.add(new Line(i++ + ". " + f.label() + " [" + f.tier() + "]  +" + Fmt.coins(f.profit()), ChatFormatting.GREEN));
            l.add(new Line("   Buy " + Fmt.coins(f.buy()) + " -> relist " + Fmt.coins(f.sell()) + "  ROI "
                    + Math.round(f.roi() * 100) + "%  (" + f.listings() + " listed, " + f.sold() + " sold)  /viewauction " + f.uuid(), ChatFormatting.GRAY));
        }
        return l;
    }

    static List<Line> guide(DataManager d, String skillKey) {
        List<Line> l = new ArrayList<>();
        var g = d.guide.stream().filter(s -> s.key().equals(skillKey)).findFirst().orElse(null);
        if (g == null) { l.add(new Line("Load your profile first (Refresh).", ChatFormatting.RED)); return l; }
        var in = g.info();
        l.add(new Line(g.name() + " level " + in.level() + " / " + in.cap() + "  " + bar(in.progress())
                + (in.need() > 0 ? "  " + Fmt.coins(in.into()) + "/" + Fmt.coins(in.need()) + " XP" : "  maxed"), ChatFormatting.GOLD));
        if (g.next() != null) l.add(new Line("Next tier \"" + g.next().title() + "\" at level " + g.next().level()
                + " - " + Fmt.coins(g.next().xpNeeded()) + " XP to go", ChatFormatting.YELLOW));
        if (d.ah == null) l.add(new Line("Scan AH to price items that aren't on the Bazaar.", ChatFormatting.GRAY));
        for (var t : g.tiers()) {
            l.add(new Line("", ChatFormatting.WHITE));
            String tag = switch (t.state()) { case "done" -> "[done]"; case "current" -> "[your tier]"; default -> "[needs Lv " + t.level() + "]"; };
            ChatFormatting c = switch (t.state()) { case "done" -> ChatFormatting.DARK_GREEN; case "current" -> ChatFormatting.GOLD; default -> ChatFormatting.AQUA; };
            l.add(new Line(t.title() + " " + tag + (t.total() > 0 ? "  total " + Fmt.coins(t.total()) + (t.total() <= d.balance() ? " (affordable)" : "") : ""), c));
            for (var it : t.items()) {
                l.add(new Line("  - " + it.name() + (it.ids().size() > 1 ? " (" + it.ids().size() + " pcs)" : "") + ": "
                        + (it.price() >= 0 ? Fmt.coins(it.price()) + (it.complete() ? "" : " (partial)") : "not listed"), ChatFormatting.WHITE));
            }
            if (!t.tip().isEmpty()) l.add(new Line("  " + t.tip(), ChatFormatting.GRAY));
        }
        return l;
    }

    static List<Line> guideSummary(DataManager d) {
        List<Line> l = new ArrayList<>();
        if (d.guide.isEmpty()) { l.add(new Line("Load your profile first: /cezshelper refresh", ChatFormatting.RED)); return l; }
        for (var g : d.guide) {
            var nx = g.next();
            l.add(new Line(g.name() + " Lv " + g.info().level() + (nx == null ? " - top tier" : " -> \"" + nx.title() + "\" at Lv "
                    + nx.level() + " (" + Fmt.coins(nx.xpNeeded()) + " XP, gear " + (nx.total() > 0 ? Fmt.coins(nx.total()) : "?") + ")"),
                    nx == null ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }
        return l;
    }

    static List<Line> next(DataManager d) {
        List<Line> l = new ArrayList<>();
        if (d.recs.isEmpty()) { l.add(new Line("Load your profile first (Refresh).", ChatFormatting.RED)); return l; }
        int i = 1;
        for (var r : d.recs) l.add(new Line(i++ + ". [" + r.skill() + "] " + r.text(), i == 2 ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        return l;
    }

    static List<Line> help() {
        return List.of(
            new Line("CezsHelper commands", ChatFormatting.GOLD),
            new Line("/cezshelper - open the GUI", ChatFormatting.WHITE),
            new Line("/cezshelper refresh - reload profile + Bazaar", ChatFormatting.WHITE),
            new Line("/cezshelper scan - scan the Auction House", ChatFormatting.WHITE),
            new Line("/cezshelper bz | ah - top flips in chat", ChatFormatting.WHITE),
            new Line("/cezshelper guide - progression summary", ChatFormatting.WHITE),
            new Line("/cezshelper next - what to work on next", ChatFormatting.WHITE));
    }
}
