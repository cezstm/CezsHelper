import { discord, HOME, redis, view, type Link } from "./core.ts";

/** Runs once a day. The date lock means it can never post twice in a day. */
export async function GET(req: Request): Promise<Response> {
  const secret = process.env.CRON_SECRET;
  if (secret && req.headers.get("authorization") !== `Bearer ${secret}`) return new Response("No", { status: 401 });
  if (!secret && !/vercel-cron/i.test(req.headers.get("user-agent") ?? "")) return new Response("No", { status: 401 });
  if (!(await redis("SET", `daily:${new Date().toISOString().slice(0, 10)}`, 1, "NX", "EX", 90000))) return Response.json({ skipped: true });
  const raw: string[] = (await redis("HGETALL", "links")) ?? [];
  let posted = 0;
  for (let i = 0; i < raw.length && posted < 20; i += 2) {
    const link: Link = JSON.parse(raw[i + 1]);
    if (!link.daily) continue;
    try { const v = await view("all", raw[i], link); await discord("POST", `/channels/${HOME}/messages`, v.body, v.files); posted++; } catch (e) { console.error(e); }
  }
  return Response.json({ posted });
}
