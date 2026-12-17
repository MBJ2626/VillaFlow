// Firebase Cloud Messaging, HTTP v1 API.

export interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
  token_uri: string;
}

export interface Push {
  title: string;
  body: string;
  /** Read by the app when the notification is opened. FCM only accepts text. */
  data: Record<string, string>;
}

const SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
const RETRY_DELAYS_MS = [1000, 3000];

let cached: { token: string; expiresAt: number } | undefined;

function base64Url(data: string | ArrayBuffer): string {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data);
  return btoa(String.fromCharCode(...bytes))
    .replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
}

async function signedAssertion(account: ServiceAccount, now: number): Promise<string> {
  const der = atob(account.private_key.replace(/-----[^-]+-----|\s/g, ""));
  const key = await crypto.subtle.importKey(
    "pkcs8",
    Uint8Array.from(der, (char) => char.charCodeAt(0)),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64Url(JSON.stringify({
    iss: account.client_email,
    scope: SCOPE,
    aud: account.token_uri,
    iat: now,
    exp: now + 3600,
  }));
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(`${header}.${claims}`),
  );
  return `${header}.${claims}.${base64Url(signature)}`;
}

/** Google's access token lives one hour. It is renewed a minute early. */
export async function accessToken(account: ServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  if (cached && cached.expiresAt > now + 60) return cached.token;
  const response = await fetch(account.token_uri, {
    method: "POST",
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: await signedAssertion(account, now),
    }),
  });
  if (!response.ok) {
    throw new Error(`Google refused the service account: ${response.status} ${await response.text()}`);
  }
  const answer = await response.json();
  cached = { token: answer.access_token, expiresAt: now + answer.expires_in };
  return cached.token;
}

/** "gone" when the app was uninstalled or signed out: the token will never work again. */
export async function send(
  fcmUrl: string,
  account: ServiceAccount,
  token: string,
  push: Push,
): Promise<"sent" | "gone" | "failed"> {
  const request = {
    method: "POST",
    headers: {
      Authorization: `Bearer ${await accessToken(account)}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      message: {
        token,
        notification: { title: push.title, body: push.body },
        data: push.data,
        // The channel is created by the app.
        android: { priority: "HIGH", notification: { channel_id: "villa" } },
      },
    }),
  };
  for (let attempt = 0; ; attempt++) {
    const response = await fetch(`${fcmUrl}/v1/projects/${account.project_id}/messages:send`, request)
      .catch((error) => new Response(String(error), { status: 503 }));
    if (response.ok) return "sent";
    if (response.status === 404) return "gone";
    const temporary = response.status === 429 || response.status >= 500;
    if (!temporary || attempt === RETRY_DELAYS_MS.length) {
      console.error(`FCM ${response.status}: ${await response.text()}`);
      return "failed";
    }
    await new Promise((resolve) => setTimeout(resolve, RETRY_DELAYS_MS[attempt]));
  }
}
