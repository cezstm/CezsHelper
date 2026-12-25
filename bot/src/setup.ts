import { discord } from "./core.ts";

const commands = [
  { name: "link", description: "Link your Minecraft account", options: [{ type: 3, name: "name", description: "Your Minecraft name (not an API key)", required: true, max_length: 40 }] },
  { name: "stats", description: "Your SkyBlock dashboard and skills" },
  { name: "methods", description: "Best money making methods for your account" },
  { name: "files", description: "Your 5 tracking files: money, experience, items, progress, collections" },
  { name: "daily", description: "Turn your daily update on or off", options: [{ type: 3, name: "switch", description: "On or off", required: true, choices: [{ name: "On", value: "on" }, { name: "Off", value: "off" }] }] },
  { name: "unlink", description: "Remove your link and saved history" },
  { name: "help", description: "See what this bot can do" },
];
const page = (title: string, html: string) => new Response(`<!doctype html><meta name="viewport" content="width=device-width"><title>${title}</title><body style="background:#0a1a3a;color:#fff;font:18px system-ui;max-width:32rem;margin:15vh auto;padding:0 20px;line-height:1.5"><h1 style="color:#f5b301">${title}</h1>${html}`, { headers: { "Content-Type": "text/html; charset=utf-8" } });

/** Open once after deploying: registers the commands, connects Discord to this site, and shows the invite button. Safe to repeat. */
export async function GET(req: Request): Promise<Response> {
  const e = process.env, missing = [!e.DISCORD_TOKEN && "DISCORD_TOKEN", !e.HYPIXEL_KEY && "HYPIXEL_KEY", !(e.KV_REST_API_URL ?? e.UPSTASH_REDIS_REST_URL) && "Upstash Redis storage"].filter(Boolean);
  if (missing.length) return page("Almost there", `<p>Still missing in Vercel: <b>${missing.join(", ")}</b>. Add it, redeploy, then reload this page.</p>`);
  try {
    const app = await discord("GET", "/applications/@me");
    await discord("PUT", `/applications/${app.id}/commands`, commands);
    const host = e.VERCEL_PROJECT_PRODUCTION_URL ?? new URL(req.url).host;
    await discord("PATCH", "/applications/@me", { interactions_endpoint_url: `https://${host}/api/interactions` });
    return page("Your bot is live", `<p>Add it to your server, then type <b>/link</b>.</p><p><a style="background:#f5b301;color:#0a1a3a;padding:14px 22px;border-radius:10px;font-weight:700;text-decoration:none;display:inline-block" href="https://discord.com/oauth2/authorize?client_id=${app.id}&scope=bot+applications.commands&permissions=52224">Add to Discord</a></p>`);
  } catch (err) { console.error(err); return page("Discord said no", "<p>Check that DISCORD_TOKEN is the bot token, redeploy, then reload this page. The Vercel log has the details.</p>"); }
}
