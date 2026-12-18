import { serve } from "https://deno.land/std@0.224.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

serve(async (req) => {
  const authHeader = req.headers.get("Authorization");
  if (!authHeader) return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401 });

  const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const fcmServerProject = Deno.env.get("FIREBASE_PROJECT_ID");
  const fcmAccessToken = Deno.env.get("FIREBASE_ACCESS_TOKEN");

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: { user } } = await userClient.auth.getUser();
  if (!user) return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401 });

  const admin = createClient(supabaseUrl, serviceKey);
  const { recipient_id, title, body, data_payload } = await req.json();

  const { data: devices } = await admin
    .from("user_devices")
    .select("fcm_token")
    .eq("user_id", recipient_id)
    .eq("is_revoked", false)
    .not("fcm_token", "is", null);

  if (!devices || devices.length === 0 || !fcmServerProject || !fcmAccessToken) {
    return new Response(
      JSON.stringify({
        dispatched: 0,
        reason: !fcmServerProject ? "FCM secrets not configured on Edge Function" : "No active device tokens",
      }),
      { headers: { "Content-Type": "application/json" } },
    );
  }

  let dispatched = 0;
  for (const dev of devices) {
    const res = await fetch(
      `https://fcm.googleapis.com/v1/projects/${fcmServerProject}/messages:send`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${fcmAccessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          message: {
            token: dev.fcm_token,
            notification: { title, body },
            data: data_payload ?? {},
            android: { priority: "HIGH" },
          },
        }),
      },
    );
    if (res.ok) dispatched++;
  }

  return new Response(JSON.stringify({ dispatched }), {
    headers: { "Content-Type": "application/json" },
  });
});
