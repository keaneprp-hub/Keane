// Trades a one-time code for a sign-in on this phone. No email or password:
// each of the two people has one account, and a code made in the app (or in
// SQL for the very first phone) opens it on a new device.
import { createClient } from "npm:@supabase/supabase-js@2.121.0";

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

const cors = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization, x-client-info, apikey, content-type",
  "access-control-allow-methods": "POST, OPTIONS",
};
const reply = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { ...cors, "content-type": "application/json" } });

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply(405, { error: "method" });
  const { code } = await req.json().catch(() => ({}));
  if (typeof code !== "string" || code.length < 10 || code.length > 20) return reply(400, { error: "bad_code" });

  try {
    const { data: found, error } = await admin.rpc("link_peek", { code });
    if (error) throw error;
    const member = found?.[0];
    if (!member) return reply(400, { error: "bad_code" });

    // An address nobody can receive mail at; it only names the account.
    const email = `${member.member_id}@example.invalid`;
    let userId: string | null = member.user_id;
    if (!userId) {
      const made = await admin.auth.admin.createUser({ email, email_confirm: true });
      if (made.error && made.error.code !== "email_exists") throw made.error;
      userId = made.data?.user?.id ?? null;
    }
    const link = await admin.auth.admin.generateLink({ type: "magiclink", email });
    if (link.error) throw link.error;
    userId ??= link.data.user.id;

    const used = await admin.rpc("link_use", { code, uid: userId });
    if (used.error) throw used.error;
    if (!used.data) return reply(400, { error: "bad_code" });
    return reply(200, { token_hash: link.data.properties.hashed_token });
  } catch (e) {
    console.error("link", e instanceof Error ? e.message : JSON.stringify(e));
    return reply(500, { error: "server" });
  }
});
