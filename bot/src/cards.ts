import { short, type ProfileData, type Snapshot } from "./build.ts";
import type { Flip, Match } from "./methods.ts";

/* The bot's blue and gold Discord cards. */
const GOLD = 0xf5b301, BLUE = 0x1f5fff;
const SITE = "https://outcrocalculator.com";
const bar = (part: number, n = 10) => { const f = Math.max(0, Math.min(n, Math.round(part * n))); return "🟨".repeat(f) + "🟦".repeat(n - f); };
const signed = (n: number) => (n >= 0 ? "+" : "") + short(n);
const f = (name: string, value: string, inline = true) => ({ name, value: value.slice(0, 1024) || "-", inline });
const link = (label: string, url: string) => ({ type: 2, style: 5, label, url });
const row = (...components: unknown[]) => ({ type: 1, components });
export const payload = (embeds: unknown[], components: unknown[] = []) => ({ embeds, components, attachments: [] as unknown[], allowed_mentions: { parse: [] } });

export function note(title: string, text: string, gold = true) { return { color: gold ? GOLD : BLUE, title, description: text }; }

export function dashboard(name: string, d: ProfileData, history: Snapshot[]) {
  const s = d.snapshot, prev = history[history.length - 2];
  const since = prev ? `${signed(s.purse + s.bank - prev.purse - prev.bank)} since ${prev.date}` : "Tracking starts today";
  return { color: BLUE, author: { name: `${name} | ${s.profile}` }, title: `SkyBlock level ${s.sbLevel}`, description: `${bar(s.sbLevel / 500, 12)}\n${since}`,
    fields: [f("🪙 Purse", `**${short(s.purse)}**`), f("🏦 Bank", s.bankOn ? `**${short(s.bank)}**` : "API off"), f("🎒 Bazaar items", `**${short(s.itemValue)}**`)] };
}

export function skillsCard(d: ProfileData, history: Snapshot[]) {
  const s = d.snapshot, prev = history[history.length - 2];
  const fields = Object.entries(s.skills).filter(([k]) => !/runecraft|social/i.test(k)).slice(0, 12).map(([k, v]) => {
    const gain = prev ? v.xp - (prev.skills[k]?.xp ?? 0) : 0;
    return f(`${k} ${v.level}`, `${bar(v.level / 60, 6)}${gain > 0 ? `\n${signed(gain)} XP` : ""}`);
  });
  const p = s.progress, slayers = Object.entries(p).filter(([k]) => k.startsWith("Slayer ")).map(([k, v]) => `${k.slice(7, -3)} ${short(v)}`).join(" | ");
  return { color: GOLD, title: "⭐ Skills and progress", fields: [...fields, f("🗝️ Catacombs", `Level **${p["Catacombs level"]}** | Magical power **${p["Magical power"]}**`, false), f("⚔️ Slayer XP", slayers || "None yet", false)] };
}

export function methodsCard(name: string, ready: Match[], next: Match[], flips: Flip[]) {
  const medal = ["🥇", "🥈", "🥉"];
  const list = ready.map((m, i) => `${medal[i] ?? "🔹"} **[${m.name}](${SITE}/methods/${m.slug})** · **${short(m.rate)}/h**${m.assumes ? `\n*Assumes ${m.assumes}*` : ""}`).join("\n");
  return { color: GOLD, title: `💰 Best money methods for ${name}`, description: list || "No method matches yet. See what to unlock below.",
    fields: [
      ...(next.length ? [f("🔓 One step away", next.map((m) => `**${m.name}** (${short(m.rate)}/h) needs ${m.missing[0]}`).join("\n"), false)] : []),
      ...(flips.length ? [f("📈 Bazaar flips you can afford", flips.map((x) => `**${x.name}**: buy ${short(x.buy)}, sell ${short(x.sell)} (~${short(x.perHour)}/h)`).join("\n"), false)] : []),
    ],
    footer: { text: "Rates: OutcroCalculator's example setups at live prices. Your own rate depends on gear and speed." } };
}

export const helpCard = { color: BLUE, title: "✨ CezsHelper SkyBlock bot", description: `Track your SkyBlock account and find your best money methods.\n${"🟦🟨".repeat(6)}`,
  fields: [
    f("🔗 /link", "Link your Minecraft name. No API key needed.", false),
    f("📊 /stats", "Dashboard and skills"), f("💰 /methods", "Best money methods for you"), f("📁 /files", "Your 5 tracking files"),
    f("🌙 /daily", "One update a day"), f("❌ /unlink", "Remove your data"), f("❔ /help", "Show this card"),
  ] };
/** Tab buttons. The owner's ID is in each button, so other people pressing them get their own card. */
export const tabs = (owner: string, on: string) => [row(
  ...[["stats", "Stats", "📊"], ["methods", "Money", "💰"], ["files", "Files", "📁"]].map(([id, label, e]) => ({ type: 2, style: id === on ? 1 : 2, label, emoji: { name: e }, custom_id: `tab:${id}:${owner}` })),
  link("OutcroCalculator", SITE))];
