import { buildFiles, multipart, parse, type ProfileData, type Snapshot } from "./build.ts";
import { bazaarFlips, matchMethods, readMethods, type Flip, type Match } from "./methods.ts";
import { dashboard, methodsCard, note, payload, skillsCard, tabs } from "./cards.ts";

const env = process.env;
export const HOME = env.HOME_CHANNEL_ID || "1583903561908093138"; // #cezs-claude
const HYPIXEL = "https://api.hypixel.net/v2";
export type Link = { uuid: string; name: string; daily: boolean };
type Loaded = { d: ProfileData; ready: Match[]; next: Match[]; flips: Flip[] };
export class Problem extends Error { constructor(public title: string, message: string) { super(message); } }

/* Storage: Upstash Redis over HTTPS. */
export async function redis(...cmd: (string | number)[]): Promise<any> {
  const url = env.KV_REST_API_URL ?? env.UPSTASH_REDIS_REST_URL, token = env.KV_REST_API_TOKEN ?? env.UPSTASH_REDIS_REST_TOKEN;
  if (!url || !token) throw new Problem("⚙️ Storage isn't connected", "The bot owner needs to add Upstash Redis to the Vercel project.");
  const r = await fetch(url, { method: "POST", headers: { Authorization: `Bearer ${token}` }, body: JSON.stringify(cmd) });
  const j: any = await r.json();
  if (j.error) throw new Error(`Redis: ${j.error}`);
  return j.result;
}

export async function discord(method: string, path: string, body?: unknown, files: Record<string, string> = {}): Promise<any> {
  const many = Object.keys(files).length > 0, b = "cezshelper-7f3a91c2d4";
  const r = await fetch(`https://discord.com/api/v10${path}`, {
    method, headers: { Authorization: `Bot ${(env.DISCORD_TOKEN ?? "").trim()}`, "User-Agent": "DiscordBot (https://github.com/cezstm/CezsHelper, 1.0)", ...(body ? { "Content-Type": many ? `multipart/form-data; boundary=${b}` : "application/json" } : {}) },
    body: body ? (many ? multipart(b, body, files) : JSON.stringify(body)) : undefined,
  });
  const text = await r.text();
  if (!r.ok) throw new Error(`Discord ${method} ${path.replace(/webhooks\/.*/, "webhooks")} returned ${r.status}: ${text.slice(0, 300)}`);
  return text ? JSON.parse(text) : null;
}

export const getLink = async (id: string): Promise<Link | null> => { const v = await redis("HGET", "links", id); return v ? JSON.parse(v) : null; };
export const saveLink = (id: string, l: Link) => redis("HSET", "links", id, JSON.stringify(l));
const today = () => new Intl.DateTimeFormat("en-CA", { timeZone: "Europe/London" }).format(new Date());

async function getJson(url: string, headers: Record<string, string> = {}): Promise<any> {
  const r = await fetch(url, { headers });
  if (r.status === 403) throw new Problem("🔑 Hypixel key problem", "Hypixel rejected the API key. The bot owner needs to put a new one in Vercel.");
  if (r.status === 429) throw new Problem("⏳ Too many requests", "Hypixel is limiting requests. Try again in a few minutes.");
  if (!r.ok) throw new Error(`HTTP ${r.status} from ${new URL(url).pathname}`);
  return r.json();
}

export async function findPlayer(name: string): Promise<{ uuid: string; name: string } | null> {
  const r = await fetch(`https://api.mojang.com/users/profiles/minecraft/${name}`);
  if (r.status === 404 || r.status === 204) return null;
  if (!r.ok) throw new Error(`Mojang returned HTTP ${r.status}`);
  const p: any = await r.json();
  return { uuid: p.id, name: p.name };
}

/** Loads one account's stats. Kept for 30 minutes, as Hypixel's API policy asks projects to cache. */
async function load(uuid: string): Promise<Loaded> {
  const date = today(), saved = await redis("GET", `stats:${uuid}`);
  if (saved) { const v = JSON.parse(saved); if (v.d.snapshot.date === date) return v; }
  if (!env.HYPIXEL_KEY) throw new Problem("🔑 No Hypixel key yet", "The bot owner needs to add HYPIXEL_KEY in Vercel.");
  const [json, bz, skills, html] = await Promise.all([
    getJson(`${HYPIXEL}/skyblock/profiles?uuid=${uuid}`, { "API-Key": env.HYPIXEL_KEY.trim() }), getJson(`${HYPIXEL}/skyblock/bazaar`),
    getJson(`${HYPIXEL}/resources/skyblock/skills`), fetch("https://outcrocalculator.com/").then((r) => r.text()).catch(() => ""),
  ]);
  if (!json.profiles?.length) throw new Problem("❔ No SkyBlock profile", "This account has no SkyBlock profiles.");
  const prices: Record<string, number> = {};
  for (const [id, p] of Object.entries<any>(bz.products)) prices[id] = p.quick_status?.sellPrice ?? 0;
  const d = parse(json, uuid, date, skills.skills, prices);
  let m: { ready: Match[]; next: Match[] } = { ready: [], next: [] };
  try { m = matchMethods(readMethods(html), d.facts); } catch { d.warnings.push("OutcroCalculator couldn't be read"); }
  const out = { d, ...m, flips: bazaarFlips(bz.products, d.snapshot.purse + d.snapshot.bank) };
  await redis("SET", `stats:${uuid}`, JSON.stringify(out), "EX", 1800);
  await redis("HSET", `history:${uuid}`, `${d.snapshot.profile}|${date}`, JSON.stringify(d.snapshot));
  return out;
}

export async function view(command: string, owner: string, link: Link): Promise<{ body: ReturnType<typeof payload>; files: Record<string, string> }> {
  const { d, ready, next, flips } = await load(link.uuid);
  const raw: string[] = (await redis("HGETALL", `history:${link.uuid}`)) ?? [];
  const history: Snapshot[] = [];
  for (let i = 0; i < raw.length; i += 2) if (raw[i].startsWith(`${d.snapshot.profile}|`)) history.push(JSON.parse(raw[i + 1]));
  history.sort((a, b) => a.date.localeCompare(b.date));
  const all = command === "all", embeds: unknown[] = [];
  if (all || command === "stats" || command === "files") embeds.push(dashboard(link.name, d, history));
  if (all || command === "stats") embeds.push(skillsCard(d, history));
  if (all || command === "methods") embeds.push(methodsCard(link.name, ready, next, flips));
  if (d.warnings.length) embeds.push(note("⚠️ Some data is missing", `${d.warnings.join(", ")}.\nTurn on API access in SkyBlock Menu > Settings > API Settings.`));
  const files = all || command === "files" ? buildFiles(history, d.items) : {};
  const body = payload(embeds, tabs(owner, all ? "" : command));
  body.attachments = Object.keys(files).map((filename, id) => ({ id, filename }));
  return { body, files };
}
