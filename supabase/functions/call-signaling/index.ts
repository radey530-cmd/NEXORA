import { serve } from "https://deno.land/std@0.224.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

serve(async (req) => {
  const authHeader = req.headers.get("Authorization");
  if (!authHeader) return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401 });

  const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: { user } } = await userClient.auth.getUser();
  if (!user) return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401 });

  const admin = createClient(supabaseUrl, serviceKey);
  const { action, call_id, callee_id, conversation_id, call_type, sdp } = await req.json();

  if (action === "initiate") {
    const { data: blocked } = await admin.rpc("is_blocked_between", { u1: user.id, u2: callee_id });
    if (blocked) return new Response(JSON.stringify({ error: "Blocked" }), { status: 403 });

    const { data: session, error } = await admin
      .from("call_sessions")
      .insert({
        conversation_id,
        caller_id: user.id,
        callee_id,
        call_type: call_type === "video" ? "video" : "audio",
        status: "ringing",
        sdp_offer: sdp ?? null,
      })
      .select()
      .single();

    if (error) return new Response(JSON.stringify({ error: error.message }), { status: 400 });

    await admin.from("notifications").insert({
      user_id: callee_id,
      type: "call",
      title: "Incoming NEXORA Call",
      body: call_type === "video" ? "Incoming encrypted video call" : "Incoming encrypted voice call",
      payload: { call_id: session.id, caller_id: user.id, call_type },
    });

    return new Response(JSON.stringify({ session }), {
      headers: { "Content-Type": "application/json" },
    });
  }

  if (action === "answer" && call_id) {
    const { data, error } = await admin
      .from("call_sessions")
      .update({ status: "accepted", sdp_answer: sdp ?? null })
      .eq("id", call_id)
      .eq("callee_id", user.id)
      .select()
      .single();

    if (error) return new Response(JSON.stringify({ error: error.message }), { status: 400 });
    return new Response(JSON.stringify({ session: data }), {
      headers: { "Content-Type": "application/json" },
    });
  }

  if ((action === "reject" || action === "end") && call_id) {
    const nextStatus = action === "reject" ? "rejected" : "ended";
    const { data, error } = await admin
      .from("call_sessions")
      .update({ status: nextStatus, ended_at: new Date().toISOString() })
      .eq("id", call_id)
      .or(`caller_id.eq.${user.id},callee_id.eq.${user.id}`)
      .select()
      .single();

    if (error) return new Response(JSON.stringify({ error: error.message }), { status: 400 });
    return new Response(JSON.stringify({ session: data }), {
      headers: { "Content-Type": "application/json" },
    });
  }

  return new Response(JSON.stringify({ error: "Invalid action" }), { status: 400 });
});
