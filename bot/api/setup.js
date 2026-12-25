// src/build.ts
function multipart(boundary, payload2, files) {
  const parts = [
    `Content-Disposition: form-data; name="payload_json"\r
Content-Type: application/json\r
\r
${JSON.stringify(payload2)}`,
    ...Object.entries(files).map(([n, t], i) => `Content-Disposition: form-data; name="files[${i}]"; filename="${n}"\r
Content-Type: text/csv; charset=utf-8\r
\r
${t}`)
  ];
  return parts.map((p) => `--${boundary}\r
${p}\r
`).join("") + `--${boundary}--\r
`;
}

// src/cards.ts
var BLUE = 2056191;
var f = (name, value, inline = true) => ({ name, value: value.slice(0, 1024) || "-", inline });
var helpCard = {
  color: BLUE,
  title: "\u2728 CezsHelper SkyBlock bot",
  description: `Track your SkyBlock account and find your best money methods.
${"\u{1F7E6}\u{1F7E8}".repeat(6)}`,
  fields: [
    f("\u{1F517} /link", "Link your Minecraft name. No API key needed.", false),
    f("\u{1F4CA} /stats", "Dashboard and skills"),
    f("\u{1F4B0} /methods", "Best money methods for you"),
    f("\u{1F4C1} /files", "Your 5 tracking files"),
    f("\u{1F319} /daily", "One update a day"),
    f("\u274C /unlink", "Remove your data"),
    f("\u2754 /help", "Show this card")
  ]
};

// src/core.ts
var env = process.env;
var HOME = env.HOME_CHANNEL_ID || "1583903561908093138";
async function discord(method, path, body, files = {}) {
  const many = Object.keys(files).length > 0, b = "cezshelper-7f3a91c2d4";
  const r = await fetch(`https://discord.com/api/v10${path}`, {
    method,
    headers: { Authorization: `Bot ${(env.DISCORD_TOKEN ?? "").trim()}`, "User-Agent": "DiscordBot (https://github.com/cezstm/CezsHelper, 1.0)", ...body ? { "Content-Type": many ? `multipart/form-data; boundary=${b}` : "application/json" } : {} },
    body: body ? many ? multipart(b, body, files) : JSON.stringify(body) : void 0
  });
  const text = await r.text();
  if (!r.ok) throw new Error(`Discord ${method} ${path.replace(/webhooks\/.*/, "webhooks")} returned ${r.status}: ${text.slice(0, 300)}`);
  return text ? JSON.parse(text) : null;
}

// src/setup.ts
var commands = [
  { name: "link", description: "Link your Minecraft account", options: [{ type: 3, name: "name", description: "Your Minecraft name (not an API key)", required: true, max_length: 40 }] },
  { name: "stats", description: "Your SkyBlock dashboard and skills" },
  { name: "methods", description: "Best money making methods for your account" },
  { name: "files", description: "Your 5 tracking files: money, experience, items, progress, collections" },
  { name: "daily", description: "Turn your daily update on or off", options: [{ type: 3, name: "switch", description: "On or off", required: true, choices: [{ name: "On", value: "on" }, { name: "Off", value: "off" }] }] },
  { name: "unlink", description: "Remove your link and saved history" },
  { name: "help", description: "See what this bot can do" }
];
var page = (title, html) => new Response(`<!doctype html><meta name="viewport" content="width=device-width"><title>${title}</title><body style="background:#0a1a3a;color:#fff;font:18px system-ui;max-width:32rem;margin:15vh auto;padding:0 20px;line-height:1.5"><h1 style="color:#f5b301">${title}</h1>${html}`, { headers: { "Content-Type": "text/html; charset=utf-8" } });
async function GET(req) {
  const e = process.env, missing = [!e.DISCORD_TOKEN && "DISCORD_TOKEN", !e.HYPIXEL_KEY && "HYPIXEL_KEY", !(e.KV_REST_API_URL ?? e.UPSTASH_REDIS_REST_URL) && "Upstash Redis storage"].filter(Boolean);
  if (missing.length) return page("Almost there", `<p>Still missing in Vercel: <b>${missing.join(", ")}</b>. Add it, redeploy, then reload this page.</p>`);
  try {
    const app = await discord("GET", "/applications/@me");
    await discord("PUT", `/applications/${app.id}/commands`, commands);
    const host = e.VERCEL_PROJECT_PRODUCTION_URL ?? new URL(req.url).host;
    await discord("PATCH", "/applications/@me", { interactions_endpoint_url: `https://${host}/api/interactions` });
    return page("Your bot is live", `<p>Add it to your server, then type <b>/link</b>.</p><p><a style="background:#f5b301;color:#0a1a3a;padding:14px 22px;border-radius:10px;font-weight:700;text-decoration:none;display:inline-block" href="https://discord.com/oauth2/authorize?client_id=${app.id}&scope=bot+applications.commands&permissions=52224">Add to Discord</a></p>`);
  } catch (err) {
    console.error(err);
    return page("Discord said no", "<p>Check that DISCORD_TOKEN is the bot token, redeploy, then reload this page. The Vercel log has the details.</p>");
  }
}
export {
  GET
};
