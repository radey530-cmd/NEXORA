import { serve } from "https://deno.land/std@0.224.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { checkRateLimit } from "../_shared/rateLimit.ts";

serve(async (req) => {
  const authHeader = req.headers.get("Authorization");
  if (!authHeader) {
    return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401 });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: { user } } = await userClient.auth.getUser();
  if (!user) return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401 });

  const admin = createClient(supabaseUrl, serviceKey);
  const { action, invite_code, request_id, target_user_id } = await req.json();

  if (action === "send_by_code") {
    const rl = await checkRateLimit(admin, `friend_req:${user.id}`, 10, 3600);
    if (!rl.allowed) {
      return new Response(JSON.stringify({ error: "Too many friend requests. Try again later." }), { status: 429 });
    }

    const normalized = String(invite_code ?? "").trim().toUpperCase();
    const { data: codeRow } = await admin
      .from("invite_codes")
      .select("user_id")
      .eq("code", normalized)
      .eq("is_active", true)
      .maybeSingle();

    if (!codeRow) {
      return new Response(JSON.stringify({ error: "Invite code not found or revoked" }), { status: 404 });
    }
    if (codeRow.user_id === user.id) {
      return new Response(JSON.stringify({ error: "Cannot add yourself" }), { status: 400 });
    }

    const { data: blocked } = await admin.rpc("is_blocked_between", { u1: user.id, u2: codeRow.user_id });
    if (blocked) {
      return new Response(JSON.stringify({ error: "Action not allowed" }), { status: 403 });
    }

    const [ua, ub] = user.id < codeRow.user_id ? [user.id, codeRow.user_id] : [codeRow.user_id, user.id];
    const { data: existingFriend } = await admin
      .from("friendships")
      .select("id")
      .eq("user_a", ua)
      .eq("user_b", ub)
      .maybeSingle();
    if (existingFriend) {
      return new Response(JSON.stringify({ error: "Already friends" }), { status: 409 });
    }

    const { count: pendingCount } = await admin
      .from("friend_requests")
      .select("id", { count: "exact", head: true })
      .eq("sender_id", user.id)
      .eq("status", "pending");

    if ((pendingCount ?? 0) >= 25) {
      return new Response(JSON.stringify({ error: "Pending outgoing request limit reached" }), { status: 429 });
    }

    const { data: reqRow, error: insertErr } = await admin
      .from("friend_requests")
      .insert({
        sender_id: user.id,
        receiver_id: codeRow.user_id,
        invite_code_used: normalized,
        status: "pending",
      })
      .select()
      .single();

    if (insertErr) {
      return new Response(JSON.stringify({ error: insertErr.message }), { status: 400 });
    }

    await admin.from("notifications").insert({
      user_id: codeRow.user_id,
      type: "friend_request",
      title: "New Friend Request",
      body: "Someone added you via your NEXORA invite code",
      payload: { request_id: reqRow.id, sender_id: user.id },
    });

    return new Response(JSON.stringify({ request: reqRow }), {
      headers: { "Content-Type": "application/json" },
    });
  }

  if (action === "accept") {
    const { data: convId, error: rpcErr } = await userClient.rpc("accept_friend_request_tx", {
      p_request_id: request_id,
    });

    if (rpcErr) {
      return new Response(JSON.stringify({ error: rpcErr.message }), { status: 400 });
    }

    return new Response(JSON.stringify({ status: "accepted", conversation_id: convId }), {
      headers: { "Content-Type": "application/json" },
    });
  }

  if (action === "decline" || action === "cancel") {
    const targetStatus = action === "decline" ? "declined" : "cancelled";
    const filterCol = action === "decline" ? "receiver_id" : "sender_id";
    await admin
      .from("friend_requests")
      .update({ status: targetStatus, responded_at: new Date().toISOString() })
      .eq("id", request_id)
      .eq(filterCol, user.id)
      .eq("status", "pending");

    return new Response(JSON.stringify({ status: targetStatus }), {
      headers: { "Content-Type": "application/json" },
    });
  }

  if (action === "remove_friend" && target_user_id) {
    const [ua, ub] = user.id < target_user_id ? [user.id, target_user_id] : [target_user_id, user.id];
    await admin.from("friendships").delete().eq("user_a", ua).eq("user_b", ub);
    return new Response(JSON.stringify({ status: "removed" }), {
      headers: { "Content-Type": "application/json" },
    });
  }

  return new Response(JSON.stringify({ error: "Unsupported action" }), { status: 400 });
});
