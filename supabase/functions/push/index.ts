// Sends whatever is due in the outbox. Only the database calls this, with the
// secret it keeps in private.config, so JWT checking is off for this function.
import { createClient } from "npm:@supabase/supabase-js@2.121.0";
import { generateRequestDetails, generateVAPIDKeys } from "npm:web-push@4.0.0";
import { compose, type Item, type Stats } from "./message.ts";

declare const EdgeRuntime: { waitUntil(p: Promise<unknown>): void };

const APP_URL = "https://keaneprp-hub.github.io/Keane/goals/";
const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

async function rpc<T>(name: string, args: Record<string, unknown> = {}): Promise<T> {
  const { data, error } = await db.rpc(name, args);
  if (error) throw new Error(`${name}: ${error.message}`);
  return data as T;
}

type Config = { hook_secret: string; vapid_public?: string; vapid_private?: string };
type Sub = { endpoint: string; keys: { p256dh: string; auth: string } };
type Delivery = { partner: string; items: Item[]; stats: Stats; subs: Sub[] };

async function vapid(config: Config) {
  if (!config.vapid_public || !config.vapid_private) {
    const made = generateVAPIDKeys();
    await rpc("push_set_vapid", { pub: made.publicKey, priv: made.privateKey });
    config = await rpc<Config>("push_config"); // whoever wrote first wins
  }
  return { subject: APP_URL, publicKey: config.vapid_public!, privateKey: config.vapid_private! };
}

async function drain(config: Config, wait: number) {
  const vapidDetails = await vapid(config);
  if (wait > 0) await new Promise((r) => setTimeout(r, wait * 1000 + 300));

  for (const d of await rpc<Delivery[]>("push_claim")) {
    const messages = compose(d.partner, d.items, d.stats);
    const gone: string[] = [];
    let delivered = 0;
    let failed = 0;
    await Promise.all(d.subs.map(async (sub) => {
      for (const m of messages) {
        try {
          const req = generateRequestDetails(sub, JSON.stringify({ title: m.title, body: m.body, tag: m.tag }), {
            vapidDetails,
            TTL: m.ttl,
            urgency: m.urgent ? "high" : "normal",
          });
          const res = await fetch(req.endpoint, { method: "POST", headers: req.headers, body: req.body });
          if (res.ok) delivered++;
          else if (res.status === 404 || res.status === 410) gone.push(sub.endpoint);
          else {
            failed++;
            console.error("push refused", new URL(sub.endpoint).host, res.status, (await res.text()).slice(0, 200));
          }
        } catch (e) {
          failed++;
          console.error("push failed", new URL(sub.endpoint).host, String(e));
        }
      }
    }));
    if (gone.length) await rpc("push_gone", { dead: gone });
    // Try again only when nobody got it, so a second phone never rings twice.
    if (failed && !delivered) await rpc("push_retry", { ids: d.items.map((i) => i.id) });
  }
}

Deno.serve(async (req) => {
  const config = await rpc<Config>("push_config");
  if (!config?.hook_secret || req.headers.get("x-hook-secret") !== config.hook_secret) {
    return new Response("forbidden", { status: 403 });
  }
  const { wait = 0 } = await req.json().catch(() => ({}));
  EdgeRuntime.waitUntil(
    drain(config, Math.min(Math.max(Number(wait) || 0, 0), 30)).catch((e) => console.error("drain", String(e))),
  );
  return new Response(null, { status: 202 });
});
