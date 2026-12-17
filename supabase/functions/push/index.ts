// Sends one notification to the phones of its recipient. Called by the trigger `request_push` with
// the id of the notification and nothing else. No key is asked: `claim_push` gives each
// notification once, so a caller who does not know an unsent id obtains nothing.

import { send, type ServiceAccount } from "./fcm.ts";

const env = (name: string) => Deno.env.get(name) ?? "";
const uuid = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

function database(path: string, init: RequestInit): Promise<Response> {
  const key = env("SUPABASE_SERVICE_ROLE_KEY");
  return fetch(`${env("SUPABASE_URL")}/rest/v1/${path}`, {
    ...init,
    headers: { apikey: key, Authorization: `Bearer ${key}`, "Content-Type": "application/json" },
  });
}

Deno.serve(async (request) => {
  const { id } = await request.json().catch(() => ({}));
  if (typeof id !== "string" || !uuid.test(id)) return new Response(null, { status: 400 });

  // Checked before the notification is taken: it can still be sent once the key is in place.
  const secret = env("FIREBASE_SERVICE_ACCOUNT");
  if (!secret) {
    console.error("FIREBASE_SERVICE_ACCOUNT is missing");
    return new Response(null, { status: 503 });
  }
  const account: ServiceAccount = JSON.parse(secret);

  const claimed = await database("rpc/claim_push", {
    method: "POST",
    body: JSON.stringify({ p_notification_id: id }),
  });
  if (!claimed.ok) {
    console.error(`claim_push ${claimed.status}: ${await claimed.text()}`);
    return new Response(null, { status: 502 });
  }
  const notification = await claimed.json();
  if (notification === null) return new Response(null, { status: 204 });

  const { title, body, tokens, type, entity_type, entity_id } = notification;
  const data: Record<string, string> = { notification_id: id, type };
  if (entity_id) Object.assign(data, { entity_type, entity_id });

  const fcmUrl = env("FCM_URL") || "https://fcm.googleapis.com";
  await Promise.all(tokens.map(async (token: string) => {
    const result = await send(fcmUrl, account, token, { title, body, data });
    if (result === "gone") {
      await database(`device_tokens?fcm_token=eq.${encodeURIComponent(token)}`, { method: "DELETE" });
    }
  }));
  return new Response(null, { status: 204 });
});
