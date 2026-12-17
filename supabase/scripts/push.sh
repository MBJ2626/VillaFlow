#!/usr/bin/env bash
# The whole way of a notification, from an expense to FCM, with a fake Google on this computer.
# Runs on the local seeded database only: run `supabase db reset` afterwards.
set -euo pipefail
cd "$(dirname "$0")/.."

work=$(mktemp -d)
trap 'kill $(jobs -p) 2>/dev/null || true; rm -rf "$work"' EXIT
sql() { docker exec -i supabase_db_villaflow psql -U postgres -d postgres -qAt "$@"; }

node scripts/fake-fcm.mjs "$work" &
until [[ -s "$work/env" ]]; do sleep 0.2; done
supabase functions serve --env-file "$work/env" >"$work/serve.log" 2>&1 &
until curl -so /dev/null -X POST http://127.0.0.1:55321/functions/v1/push -d '{}' -w '%{http_code}' | grep -q 400; do
  sleep 1
done

sql <<SQL
insert into private.push_target (url) values ('http://kong:8000/functions/v1/push')
on conflict (only_one) do update set url = excluded.url;
delete from device_tokens;
insert into device_tokens (user_id, fcm_token) values
  ('11111111-1111-4111-8111-111111111111', 'owner-phone'),
  ('11111111-1111-4111-8111-111111111111', 'gone-phone'),
  ('22222222-2222-4222-8222-222222222222', 'manager-phone');
begin;
set local request.jwt.claims = '{"sub": "22222222-2222-4222-8222-222222222222", "role": "authenticated"}';
set local role authenticated;
select (create_expense(jsonb_build_object(
  'property_id', p.id, 'title', 'Essai push', 'amount', '12.5', 'expense_date', '2026-12-15',
  'funding_source', 'owner_direct',
  'category_id', (select id from categories where property_id = p.id limit 1)),
  gen_random_uuid())).id
from properties p where p.name = 'Villa Yasmine';
commit;
SQL
for _ in $(seq 20); do [[ -s "$work/sent" ]] && break; sleep 0.5; done
sleep 1
# Asked again: already taken.
id=$(sql -c "select id from notifications where pushed_at is not null order by created_at desc limit 1")
curl -s -X POST http://127.0.0.1:55321/functions/v1/push -d "{\"id\": \"$id\"}"

cat "$work/sent" || cat "$work/serve.log"
left=$(sql -c "select string_agg(fcm_token, ',' order by fcm_token) from device_tokens")
echo "sent=$(wc -l <"$work/sent" | tr -d ' ') phones=$left"
[[ $(wc -l <"$work/sent") -eq 1 && $left == manager-phone,owner-phone ]]
