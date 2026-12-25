import { createPublicKey, verify } from "node:crypto";
import { discord, findPlayer, getLink, HOME, Problem, redis, saveLink, view } from "./core.ts";
import { helpCard, note, payload } from "./cards.ts";

/** Keeps the function running after the reply is sent (what @vercel/functions' waitUntil does). */
const waitUntil = (p: Promise<unknown>) => (globalThis as any)[Symbol.for("@vercel/request-context")]?.get?.()?.waitUntil?.(p);

let verifyKey = "";
async function signed(req: Request, raw: string): Promise<boolean> {
  const sig = req.headers.get("x-signature-ed25519") ?? "", ts = req.headers.get("x-signature-timestamp") ?? "";
  if (!/^[0-9a-f]{128}$/i.test(sig) || !ts) return false;
  verifyKey ||= (await discord("GET", "/applications/@me")).verify_key;
  const key = createPublicKey({ key: Buffer.concat([Buffer.from("302a300506032b6570032100", "hex"), Buffer.from(verifyKey, "hex")]), format: "der", type: "spki" });
  return verify(null, Buffer.from(ts + raw), key, Buffer.from(sig, "hex"));
}

async function run(command: string, me: string, option: string) {
  const one = (title: string, text: string, gold = true) => ({ body: payload([note(title, text, gold)]), files: {} });
  if (command === "help") return { body: payload([helpCard]), files: {} };
  const mine = await getLink(me);
  if (command === "link") {
    if (/[0-9a-f]{8}-[0-9a-f]{4}-/i.test(option)) return one("🔒 That looks like an API key", "The bot didn't save it. Keep it private. You only need your Minecraft name here.");
    if (!/^\w{2,16}$/.test(option)) return one("🔗 Link your account", "Use your Minecraft name, like `/link name:Notch`.");
    const p = await findPlayer(option);
    if (!p) return one("❔ Player not found", `No Minecraft account is called **${option}**. Check the spelling.`);
    await saveLink(me, { ...p, daily: mine?.daily ?? false });
    return one(`🔗 Linked to ${p.name}`, "Try `/stats`, `/methods` or `/files`.", false);
  }
  if (!mine) return one("🔗 Link your account first", "Use `/link` with your Minecraft name.");
  if (command === "unlink") {
    await redis("HDEL", "links", me);
    const others = ((await redis("HVALS", "links")) as string[]).some((v) => JSON.parse(v).uuid === mine.uuid);
    if (!others) await redis("DEL", `history:${mine.uuid}`, `stats:${mine.uuid}`);
    return one("❌ Unlinked", "Your link and saved history are deleted.");
  }
  if (command === "daily") {
    await saveLink(me, { ...mine, daily: option === "on" });
    return option === "on" ? one("🌙 Daily updates are on", `Your stats, best methods and 5 files will be posted in <#${HOME}> each evening.`, false) : one("🌙 Daily updates are off", "Use `/daily` to turn them back on.", false);
  }
  return view(command, me, mine);
}

export async function POST(req: Request): Promise<Response> {
  const raw = await req.text();
  if (!(await signed(req, raw))) return new Response("Bad signature", { status: 401 });
  const i = JSON.parse(raw);
  if (i.type === 1) return Response.json({ type: 1 });
  const me: string = (i.member?.user ?? i.user).id;
  let command: string, option = "", update = false;
  if (i.type === 3) {
    const [, tab, owner] = String(i.data.custom_id).split(":");
    command = tab; update = owner === me;
  } else { command = i.data.name; option = String(i.data.options?.[0]?.value ?? "").trim(); }
  // Cards are public in the home channel and private everywhere else.
  const isPrivate = i.type === 3 ? !update : i.channel_id !== HOME || ["link", "unlink", "daily", "help"].includes(command);
  waitUntil((async () => {
    let out;
    try { out = await run(command, me, option); } catch (e) {
      if (!(e instanceof Problem)) console.error(e);
      out = { body: payload([e instanceof Problem ? note(e.title, e.message) : note("⚠️ Something went wrong", "Try again in a few minutes.")]), files: {} };
    }
    await discord("PATCH", `/webhooks/${i.application_id}/${i.token}/messages/@original`, out.body, out.files).catch((e) => console.error(e));
  })());
  return Response.json(update ? { type: 6 } : { type: 5, data: isPrivate ? { flags: 64 } : {} });
}
