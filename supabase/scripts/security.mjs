// Attacks the API the way another phone could: real sign-ins, HTTP, Storage and Realtime.
// The victim is Villa Yasmine. The attackers are nobody (anon key), the owner of another villa, a member
// who writes around the functions, and a member just removed whose access token is still valid.
// Runs on the local seeded database only: run `supabase db reset` before and after.
import { execFileSync } from "node:child_process";

const env = JSON.parse(
  execFileSync("supabase", ["status", "-o", "json"], { encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] }),
);
const api = env.API_URL;
if (!/^http:\/\/(127\.0\.0\.1|localhost):/.test(api)) throw new Error("local database only");

const sql = (query) =>
  execFileSync(
    "docker",
    ["exec", "-i", "supabase_db_villaflow", "psql", "-U", "postgres", "-d", "postgres", "-qAt", "-v", "ON_ERROR_STOP=1"],
    { input: query, encoding: "utf8" },
  ).trim();
const lines = (query) => sql(query).split("\n").filter(Boolean);

let passed = 0;
const failures = [];
function check(name, ok, detail = "") {
  if (ok) passed++;
  else failures.push(`${name} ${typeof detail === "string" ? detail : JSON.stringify(detail)}`);
}
const section = (title) => console.log(`- ${title}`);
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

async function call(token, method, path, body, headers = {}) {
  const raw = body instanceof Uint8Array;
  const response = await fetch(api + path, {
    method,
    headers: {
      apikey: env.ANON_KEY,
      Authorization: `Bearer ${token}`,
      ...(raw ? {} : { "Content-Type": "application/json" }),
      ...headers,
    },
    body: body === undefined ? undefined : raw ? body : JSON.stringify(body),
  });
  const text = await response.text();
  let json;
  try {
    json = JSON.parse(text);
  } catch {
    json = text;
  }
  return { ok: response.ok, status: response.status, json };
}
const rpc = (token, name, body) => call(token, "POST", `/rest/v1/rpc/${name}`, body);
const uuid = () => crypto.randomUUID();

async function signIn(login) {
  const { json } = await call(env.ANON_KEY, "POST", "/auth/v1/token?grant_type=password", {
    email: `${login}@villaflow.test`,
    password: "villaflow-local",
  });
  if (!json.access_token) throw new Error(`sign-in of ${login}: ${JSON.stringify(json)}`);
  return { token: json.access_token, refresh: json.refresh_token, id: json.user.id };
}

const owner = await signIn("proprietaire");
const manager = await signIn("gerant");
const stranger = await signIn("controle");
const villa = sql("select id from properties where name = 'Villa Yasmine'");
const otherVilla = sql("select id from properties where name = 'Villa Contrôle'");
const firstId = (table, where = "true") =>
  sql(`select id from ${table} where property_id = '${villa}' and ${where} order by created_at limit 1`);
const expense = firstId("expenses", "status = 'active' and funding_source = 'owner_direct'");
const movement = firstId("cashbox_transactions", "type = 'top_up'");
const reimbursement = firstId("reimbursements");
const advance = firstId("personal_advances");
const category = firstId("categories");
const tables = lines("select tablename from pg_tables where schemaname = 'public' order by 1");
const views = lines("select viewname from pg_views where schemaname = 'public' order by 1");
const withVilla = lines(
  "select table_name from information_schema.columns where table_schema = 'public' and column_name = 'property_id'",
);

// Everything the victim owns, files included.
const fingerprint = () =>
  sql(
    [
      ...tables
        .filter((table) => withVilla.includes(table))
        .map((table) => `select '${table}', md5(coalesce(string_agg(t::text, '|' order by t::text), ''))
                         from ${table} t where property_id = '${villa}'`),
      `select 'properties', md5(t::text) from properties t where id = '${villa}'`,
      `select 'files', md5(coalesce(string_agg(name || metadata::text, '|' order by name), ''))
       from storage.objects where name like '${villa}/%'`,
    ].join(" union all ") + " order by 1",
  );

// A receipt and a comment to steal.
const jpeg = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3, 4, 0xff, 0xd9]);
const receipt = `${villa}/${uuid()}.jpg`;
const uploaded = await call(owner.token, "POST", `/storage/v1/object/attachments/${receipt}`, jpeg, {
  "Content-Type": "image/jpeg",
});
check("a member uploads a receipt", uploaded.ok, uploaded);
const recorded = await call(owner.token, "POST", "/rest/v1/attachments", {
  property_id: villa,
  expense_id: expense,
  storage_path: receipt,
  file_name: "recu.jpg",
  mime_type: "image/jpeg",
  file_size: jpeg.length,
});
check("a member records a receipt", recorded.ok, recorded);
const comment = uuid();
await call(owner.token, "POST", "/rest/v1/comments", {
  id: comment,
  property_id: villa,
  entity_type: "expense",
  entity_id: expense,
  body: "Commentaire privé",
});
// Stock to steal: a product, its movements, a purchase and a line of the shopping list.
const shelf = firstId("stock_categories");
const product = (
  await rpc(owner.token, "create_stock_item", {
    p_payload: { property_id: villa, category_id: shelf, name: "Papier toilette", unit: "roll", quantity: "12" },
    p_client_op_id: uuid(),
  })
).json;
check("a member adds a product", typeof product?.id === "string", product);
const stockOut = await rpc(owner.token, "record_stock_movement", {
  p_payload: {
    stock_item_id: product.id, kind: "out", reason: "consumption", quantity: "2", movement_date: "2026-12-15",
  },
  p_client_op_id: uuid(),
});
check("a member records an exit", stockOut.ok, stockOut);
const stockPurchase = await rpc(owner.token, "receive_stock_purchase", {
  p_expense_id: expense,
  p_payload: { reception_date: "2026-12-15", lines: [{ stock_item_id: product.id, quantity: "6" }] },
  p_client_op_id: uuid(),
});
check("a member adds products to an expense", stockPurchase.ok, stockPurchase);
const shoppingLine = (
  await rpc(owner.token, "add_shopping_item", {
    p_payload: { property_id: villa, label: "Piles AA" },
    p_client_op_id: uuid(),
  })
).json;
check("a member adds a line to the shopping list", typeof shoppingLine?.id === "string", shoppingLine);
// Meant for someone else.
const invitation = sql(
  `insert into invitations (property_id, email, invited_by)
   values ('${villa}', 'nouveau@villaflow.test', '${owner.id}') returning id`,
);
const before = fingerprint();

section("every table has row level security, every view the rights of its reader");
check(
  "row level security",
  sql("select count(*) from pg_class where relnamespace = 'public'::regnamespace and relkind in ('r','p') and not relrowsecurity") === "0",
);
check(
  "security_invoker",
  sql("select count(*) from pg_class where relnamespace = 'public'::regnamespace and relkind = 'v' and not coalesce(reloptions::text like '%security_invoker=true%', false)") === "0",
);

section("without signing in: nothing to read, to write or to call");
for (const name of [...tables, ...views]) {
  const read = await call(env.ANON_KEY, "GET", `/rest/v1/${name}?limit=1`);
  check(`anon reads ${name}`, !read.ok, read);
}
for (const name of tables) {
  const write = await call(env.ANON_KEY, "POST", `/rest/v1/${name}`, {});
  check(`anon writes ${name}`, !write.ok && write.json.code === "42501", write);
}
const signUp = await call(env.ANON_KEY, "POST", "/auth/v1/signup", {
  email: "intrus@villaflow.test",
  password: "mot-de-passe-1",
});
check("sign-up is closed", !signUp.ok && signUp.json.error_code === "signup_disabled", signUp);
const anonymous = await call(env.ANON_KEY, "POST", "/auth/v1/signup", {});
check("anonymous sign-up is closed", !anonymous.ok, anonymous);

section("the owner of another villa reads nothing");
const strangerReads = async (who, token) => {
  for (const name of [...tables, ...views]) {
    const column = name === "properties" ? "id" : withVilla.includes(name) ? "property_id" : null;
    if (column) {
      const read = await call(token, "GET", `/rest/v1/${name}?${column}=eq.${villa}`);
      check(`${who} reads ${name}`, read.ok ? read.json.length === 0 : read.json.code === "42501", read);
    }
    const all = await call(token, "GET", `/rest/v1/${name}`);
    const text = JSON.stringify(all.json);
    check(`${who} finds the villa in ${name}`, !text.includes(villa), name);
    if (name !== "exchange_rates" && name !== "app_releases") {
      check(`${who} finds its owner in ${name}`, !text.includes(owner.id), name);
    }
  }
  const embedded = await call(token, "GET", `/rest/v1/properties?select=*,expenses(*),property_members(*)&id=eq.${villa}`);
  check(`${who} reads through a relation`, !embedded.ok || embedded.json.length === 0, embedded);
  const graph = await call(token, "POST", "/graphql/v1", {
    query: "{ expensesCollection { edges { node { id title } } } }",
  });
  check(`${who} reads through GraphQL`, !JSON.stringify(graph.json).includes(expense), graph);
  const list = await call(token, "POST", "/storage/v1/object/list/attachments", { prefix: villa, limit: 10 });
  check(`${who} lists the files`, !list.ok || list.json.length === 0, list);
  const file = await call(token, "GET", `/storage/v1/object/authenticated/attachments/${receipt}`);
  check(`${who} downloads a file`, !file.ok, file);
  const sign = await call(token, "POST", `/storage/v1/object/sign/attachments/${receipt}`, { expiresIn: 60 });
  check(`${who} signs a link`, !sign.ok, sign);
};
// The same requests do answer to a member, otherwise the checks above prove nothing.
const own = await call(owner.token, "GET", `/rest/v1/expenses?property_id=eq.${villa}`);
check("a member reads the expenses", own.ok && own.json.length > 0, own);
const ownFile = await call(owner.token, "GET", `/storage/v1/object/authenticated/attachments/${receipt}`);
check("a member downloads the receipt", ownFile.ok, ownFile);
await strangerReads("the stranger", stranger.token);

section("the owner of another villa changes nothing");
const operation = { property_id: villa, amount: "10", category_id: category, title: "Intrusion" };
const attacks = () => ({
  create_expense: { p_payload: { ...operation, expense_date: "2026-12-15", funding_source: "cashbox" }, p_client_op_id: uuid() },
  update_expense: { p_id: expense, p_changes: { amount: "1" }, p_expected_version: 1 },
  void_expense: { p_id: expense, p_reason: "Intrusion" },
  create_cash_movement: { p_payload: { ...operation, type: "top_up", transaction_date: "2026-12-15" }, p_client_op_id: uuid() },
  update_cash_movement: { p_id: movement, p_changes: { amount: "1" }, p_expected_version: 1 },
  void_cash_movement: { p_id: movement, p_reason: "Intrusion" },
  create_reimbursement: {
    p_payload: { property_id: villa, payment_source: "owner_direct", payment_date: "2026-12-15" },
    p_allocations: [{ advance_id: advance, amount: "1" }],
    p_client_op_id: uuid(),
  },
  update_reimbursement: { p_id: reimbursement, p_changes: { note: "Intrusion" }, p_expected_version: 1 },
  void_reimbursement: { p_id: reimbursement, p_reason: "Intrusion" },
  invite_member: { p_property_id: villa, p_email: "controle@villaflow.test" },
  remove_member: { p_property_id: villa, p_user_id: manager.id },
  accept_invitation: { p_invitation_id: invitation },
  create_stock_item: {
    p_payload: { property_id: villa, category_id: shelf, name: "Intrusion", unit: "unit", quantity: "1" },
    p_client_op_id: uuid(),
  },
  update_stock_item: { p_id: product.id, p_changes: { name: "Intrusion" }, p_expected_version: 1 },
  archive_stock_item: { p_id: product.id, p_expected_version: 1 },
  record_stock_movement: {
    p_payload: {
      stock_item_id: product.id, kind: "out", reason: "consumption", quantity: "1", movement_date: "2026-12-15",
    },
    p_client_op_id: uuid(),
  },
  reverse_stock_movement: { p_id: stockOut.json?.id, p_reason: "Intrusion", p_client_op_id: uuid() },
  create_stock_purchase: {
    p_expense: { ...operation, expense_date: "2026-12-15", funding_source: "cashbox" },
    p_lines: [{ stock_item_id: product.id, quantity: "1" }],
    p_client_op_id: uuid(),
  },
  receive_stock_purchase: {
    p_expense_id: expense,
    p_payload: { reception_date: "2026-12-15", lines: [{ stock_item_id: product.id, quantity: "1" }] },
    p_client_op_id: uuid(),
  },
  add_shopping_item: { p_payload: { property_id: villa, label: "Intrusion" }, p_client_op_id: uuid() },
  update_shopping_item: { p_id: shoppingLine.id, p_changes: { note: "Intrusion" }, p_expected_version: 1 },
  set_shopping_state: { p_id: shoppingLine.id, p_state: "cancelled", p_expected_version: 1 },
});
const personal = ["create_property", "my_invitations", "register_device"];
const functions = lines(
  "select distinct proname from pg_proc where pronamespace = 'public'::regnamespace and prokind = 'f' order by 1",
);
const covered = [...Object.keys(attacks()), ...personal, "claim_push"];
check("every function of the API is attacked", functions.every((name) => covered.includes(name)), functions);
const strangerCalls = async (who, token) => {
  for (const [name, body] of Object.entries(attacks())) {
    const answer = await rpc(token, name, body);
    check(`${who} calls ${name}`, !answer.ok && answer.json.code !== "PGRST202", answer);
  }
  const claim = await rpc(token, "claim_push", { p_notification_id: uuid() });
  check(`${who} takes a notification to send`, claim.json.code === "42501", claim);
  const renamed = await call(token, "PATCH", `/rest/v1/properties?id=eq.${villa}`, { name: "À moi" }, {
    Prefer: "return=representation",
  });
  check(`${who} renames the villa`, !renamed.ok || renamed.json.length === 0, renamed);
  const rows = {
    categories: { property_id: villa, name: "Intrusion", icon: "ic_home" },
    comments: { property_id: villa, entity_type: "expense", entity_id: expense, body: "Intrusion" },
    attachments: {
      property_id: villa, expense_id: expense, storage_path: `${villa}/x.jpg`, file_name: "x.jpg",
      mime_type: "image/jpeg", file_size: 1,
    },
    notification_preferences: { property_id: villa, type: "expense_created", enabled: false },
  };
  for (const [table, row] of Object.entries(rows)) {
    const answer = await call(token, "POST", `/rest/v1/${table}`, row);
    check(`${who} inserts into ${table}`, !answer.ok && answer.json.code === "42501", answer);
  }
  const path = `/storage/v1/object/attachments/${villa}/${uuid()}.jpg`;
  const put = await call(token, "POST", path, jpeg, { "Content-Type": "image/jpeg" });
  check(`${who} drops a file`, !put.ok, put);
  const replace = await call(token, "PUT", `/storage/v1/object/attachments/${receipt}`, jpeg, {
    "Content-Type": "image/jpeg",
  });
  check(`${who} replaces a file`, !replace.ok, replace);
  await call(token, "DELETE", `/storage/v1/object/attachments/${receipt}`);
  for (const action of ["move", "copy"]) {
    const taken = await call(token, "POST", `/storage/v1/object/${action}`, {
      bucketId: "attachments", sourceKey: receipt, destinationKey: `${otherVilla}/vol.jpg`,
    });
    check(`${who} takes a file away (${action})`, !taken.ok, taken);
  }
  const invitations = await rpc(token, "my_invitations", {});
  check(`${who} sees an invitation meant for someone else`, invitations.ok && invitations.json.length === 0, invitations);
};
await strangerCalls("the stranger", stranger.token);
for (const [name, body] of Object.entries(attacks())) {
  const answer = await rpc(env.ANON_KEY, name, body);
  check(`anon calls ${name}`, !answer.ok && answer.json.code === "42501", answer);
}
for (const name of [...personal, "claim_push"]) {
  const body = {
    create_property: { p_name: "Intrusion", p_address: null, p_client_op_id: uuid() },
    my_invitations: {},
    register_device: { p_token: "intrus" },
    claim_push: { p_notification_id: uuid() },
  }[name];
  const answer = await rpc(env.ANON_KEY, name, body);
  check(`anon calls ${name}`, !answer.ok && answer.json.code === "42501", answer);
}
// From their own villa towards the victim's rows.
const bridges = {
  comments: { property_id: otherVilla, entity_type: "expense", entity_id: expense, body: "Pont" },
  attachments: {
    property_id: otherVilla, expense_id: expense, storage_path: `${otherVilla}/x.jpg`, file_name: "x.jpg",
    mime_type: "image/jpeg", file_size: 1,
  },
};
for (const [table, row] of Object.entries(bridges)) {
  const answer = await call(stranger.token, "POST", `/rest/v1/${table}`, row);
  check(`the stranger ties their ${table} to an expense of the villa`, !answer.ok, answer);
}
// Their own purchase, with the victim's product or shopping line.
const otherShelf = sql(`select id from stock_categories where property_id = '${otherVilla}' limit 1`);
const otherCategory = sql(`select id from categories where property_id = '${otherVilla}' limit 1`);
const stockBridges = {
  "a product of the villa in their purchase": await rpc(stranger.token, "create_stock_purchase", {
    p_expense: {
      property_id: otherVilla, category_id: otherCategory, title: "Pont", amount: "1",
      expense_date: "2026-12-15", funding_source: "owner_direct",
    },
    p_lines: [{ stock_item_id: product.id, quantity: "1" }],
    p_client_op_id: uuid(),
  }),
  "a shopping line of the villa in their purchase": await rpc(stranger.token, "create_stock_purchase", {
    p_expense: {
      property_id: otherVilla, category_id: otherCategory, title: "Pont", amount: "1",
      expense_date: "2026-12-15", funding_source: "owner_direct",
    },
    p_lines: [{ shopping_item_id: shoppingLine.id }],
    p_client_op_id: uuid(),
  }),
  "a product of the villa on their list": await rpc(stranger.token, "add_shopping_item", {
    p_payload: { property_id: otherVilla, stock_item_id: product.id },
    p_client_op_id: uuid(),
  }),
  "a category of the villa for their product": await rpc(stranger.token, "create_stock_item", {
    p_payload: { property_id: otherVilla, category_id: shelf, name: "Pont", unit: "unit", quantity: "1" },
    p_client_op_id: uuid(),
  }),
};
for (const [what, answer] of Object.entries(stockBridges)) check(`the stranger uses ${what}`, !answer.ok, answer);
check("the stranger has a stock category of their own", otherShelf.length > 0, otherShelf);
const borrowed = await rpc(stranger.token, "create_expense", {
  p_payload: {
    property_id: otherVilla, title: "Pont", amount: "1", expense_date: "2026-12-15",
    funding_source: "owner_direct", category_id: category,
  },
  p_client_op_id: uuid(),
});
check("the stranger uses a category of the villa", !borrowed.ok, borrowed);
check("the villa is untouched by the stranger", fingerprint() === before, "fingerprint");

section("a member cannot write around the functions");
const locked = [
  "expenses", "cashbox_transactions", "personal_advances", "reimbursements", "reimbursement_allocations",
  "activity_logs", "property_members", "invitations", "exchange_rates", "app_releases",
  "stock_categories", "stock_items", "stock_movements", "stock_receptions", "shopping_items",
];
for (const table of locked) {
  for (const [who, token] of [["the manager", manager.token], ["the owner", owner.token]]) {
    const insert = await call(token, "POST", `/rest/v1/${table}`, {});
    check(`${who} inserts into ${table}`, insert.json.code === "42501", insert);
    const key = { exchange_rates: "rate_date=gt.2000-01-01", app_releases: "version_code=gt.0" }[table] ??
      `property_id=eq.${villa}`;
    const column = { exchange_rates: "rate", app_releases: "notes" }[table] ?? "created_at";
    const update = await call(token, "PATCH", `/rest/v1/${table}?${key}`, { [column]: null });
    check(`${who} updates ${table}`, ["42501", "PGRST204"].includes(update.json.code), update);
    const remove = await call(token, "DELETE", `/rest/v1/${table}?${key}`);
    check(`${who} deletes from ${table}`, remove.json.code === "42501", remove);
  }
}
const managerOnly = [
  await rpc(manager.token, "invite_member", { p_property_id: villa, p_email: "nouveau@villaflow.test" }),
  await rpc(manager.token, "remove_member", { p_property_id: villa, p_user_id: owner.id }),
];
check("the manager administers the members", managerOnly.every((answer) => !answer.ok), managerOnly);
const otherComment = await call(manager.token, "PATCH", `/rest/v1/comments?id=eq.${comment}`, { body: "Autre" }, {
  Prefer: "return=representation",
});
check("the manager rewrites a comment of the owner", !otherComment.ok || otherComment.json.length === 0, otherComment);
check("the villa is untouched by its members", fingerprint() === before, "fingerprint");

section("files: type, size and links");
const upload = (bucket, name, type, bytes) =>
  call(owner.token, "POST", `/storage/v1/object/${bucket}/${name}`, bytes, { "Content-Type": type });
const html = await upload("attachments", `${villa}/${uuid()}.html`, "text/html", jpeg);
check("a web page is refused", !html.ok, html);
const heavy = await upload("attachments", `${villa}/${uuid()}.pdf`, "application/pdf", new Uint8Array(10 * 1024 * 1024 + 1));
check("a PDF over 10 MB is refused", !heavy.ok, heavy);
const apk = await upload("releases", "villaflow-99.apk", "application/vnd.android.package-archive", jpeg);
check("a member publishes a version of the app", !apk.ok, apk);
const link = await call(owner.token, "POST", `/storage/v1/object/sign/attachments/${receipt}`, { expiresIn: 2 });
const open = () => fetch(`${api}/storage/v1${link.json.signedURL}`).then((answer) => answer.ok);
check("a link opens", await open());
await sleep(3_500);
check("a link expires", !(await open()));
check("no public address", !(await fetch(`${api}/storage/v1/object/public/attachments/${receipt}`)).ok);

// ---- A member just removed

function listen(name, token) {
  const received = [];
  const socket = new WebSocket(
    `${api.replace("http", "ws")}/realtime/v1/websocket?apikey=${env.ANON_KEY}&vsn=1.0.0`,
  );
  const ready = new Promise((done, fail) => {
    setTimeout(() => fail(new Error(`${name}: no answer from Realtime`)), 20_000).unref();
    socket.onopen = () =>
      socket.send(
        JSON.stringify({
          topic: `realtime:${name}`,
          event: "phx_join",
          ref: "1",
          payload: {
            access_token: token,
            config: {
              postgres_changes: lines(
                "select tablename from pg_publication_tables where pubname = 'supabase_realtime'",
              ).map((table) => ({ event: "*", schema: "public", table })),
            },
          },
        }),
      );
    socket.onmessage = ({ data }) => {
      const message = JSON.parse(data);
      if (message.event === "system" && message.payload.status === "ok") done();
      if (message.event === "postgres_changes") received.push(message.payload.data);
    };
  });
  return { received, ready, close: () => socket.close() };
}

section("a removed member loses everything at once, with a token still valid");
const phones = {
  owner: listen("owner", owner.token),
  manager: listen("manager", manager.token),
  stranger: listen("stranger", stranger.token),
};
await Promise.all(Object.values(phones).map((phone) => phone.ready));
const spend = (title) =>
  rpc(owner.token, "create_expense", {
    p_payload: {
      property_id: villa, title, amount: "1", expense_date: "2026-12-15", funding_source: "owner_direct",
      category_id: category,
    },
    p_client_op_id: uuid(),
  });
check("the owner spends", (await spend("Avant le retrait")).ok);
await sleep(3_000);
check("Realtime announces it to the manager", phones.manager.received.length > 0);
check("Realtime tells the stranger nothing", phones.stranger.received.length === 0, phones.stranger.received);
check("a notification for the manager", sql(`select count(*) from notifications where user_id = '${manager.id}' and body like '%Avant le retrait%'`) !== "0");
await rpc(manager.token, "register_device", { p_token: "manager-phone" });

const removal = await rpc(owner.token, "remove_member", { p_property_id: villa, p_user_id: manager.id });
check("the owner removes the manager", removal.ok, removal);
await sleep(1_000);
phones.manager.received.length = 0;
phones.owner.received.length = 0;
check("their phone is forgotten", sql(`select count(*) from device_tokens where user_id = '${manager.id}'`) === "0");
// The app may register the phone again before it learns the news.
await rpc(manager.token, "register_device", { p_token: "manager-phone" });
const notifications = () => sql(`select count(*) from notifications where user_id = '${manager.id}'`);
const told = notifications();
check("the owner spends again", (await spend("Après le retrait")).ok);
await sleep(3_000);
check("Realtime still works", phones.owner.received.length > 0);
check("Realtime tells the removed member nothing", phones.manager.received.length === 0, phones.manager.received);
check("no notification for the removed member", notifications() === told);
const afterRemoval = fingerprint();
const renewed = await call(env.ANON_KEY, "POST", "/auth/v1/token?grant_type=refresh_token", {
  refresh_token: manager.refresh,
});
check("their session cannot be renewed", !renewed.ok, renewed);
await strangerReads("the removed member", manager.token);
await strangerCalls("the removed member", manager.token);
check("the villa is untouched by the removed member", fingerprint() === afterRemoval, "fingerprint");
Object.values(phones).forEach((phone) => phone.close());

console.log(`${passed} checks passed, ${failures.length} failed`);
failures.forEach((failure) => console.log(`FAILED ${failure}`));
process.exit(failures.length ? 1 : 0);
