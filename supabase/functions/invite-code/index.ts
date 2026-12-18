import { serve } from "https://deno.land/std@0.224.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { checkRateLimit } from "../_shared/rateLimit.ts";

const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function generateInviteCode(): string {
  const bytes = new Uint8Array(8);
  crypto.getRandomValues(bytes);
  const chars = Array.from(bytes, (b) => ALPHABET[b % ALPHABET.length]);
  return `NX-${chars.slice(0, 4).join("")}-${chars.slice(4, 8).join("")}`;
}

serve(async (req) => {
  const authHeader = req.headers.get("Authorization");
  if (!authHeader) {
    return new Response(JSON.stringify({ error: "Missing authorization" }), { status: 401 });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: { user }, error: userError } = await userClient.auth.getUser();
  if (userError || !user) {
    return new Response(JSON.stringify({ error: "Invalid token" }), { status: 401 });
  }

  const admin = createClient(supabaseUrl, serviceKey);
  const body = await req.json().catch(() => ({}));
  const regenerate = body?.regenerate === true;

  if (!regenerate) {
    const { data: existing } = await admin
      .from("invite_codes")
      .select("code, created_at")
      .eq("user_id", user.id)
      .eq("is_active", true)
      .maybeSingle();

    if (existing) {
      return new Response(JSON.stringify({ code: existing.code, created_at: existing.created_at }), {
        headers: { "Content-Type": "application/json" },
      });
    }
  } else {
    const rl = await checkRateLimit(admin, `invite_regen:${user.id}`, 3, 86400);
    if (!rl.allowed) {
      return new Response(JSON.stringify({ error: "Rate limit exceeded (max 3 regenerations per 24h)" }), {
        status: 429,
        headers: { "Content-Type": "application/json" },
      });
    }
    await admin
      .from("invite_codes")
      .update({ is_active: false, revoked_at: new Date().toISOString() })
      .eq("user_id", user.id)
      .eq("is_active", true);
  }

  for (let attempt = 0; attempt < 10; attempt++) {
    const candidate = generateInviteCode();
    const { data, error } = await admin
      .from("invite_codes")
      .insert({ user_id: user.id, code: candidate, is_active: true })
      .select("code, created_at")
      .single();

    if (!error && data) {
      return new Response(JSON.stringify(data), {
        headers: { "Content-Type": "application/json" },
      });
    }
  }

  return new Response(JSON.stringify({ error: "Could not allocate unique invite code" }), { status: 500 });
});
