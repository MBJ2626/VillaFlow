#!/usr/bin/env bash
# Two phones spend the same cash at the same moment: exactly one must succeed.
# Runs on the local seeded database only. Leaves one expense behind: run
# `supabase db reset` afterwards.
set -euo pipefail

sql() { docker exec -i supabase_db_villaflow psql -U postgres -d postgres -qAt "$@"; }

spend() { # $1 = user id
  sql 2>&1 <<SQL || true
begin;
set local request.jwt.claims = '{"sub": "$1", "role": "authenticated"}';
set local role authenticated;
select 'OK ' || (create_expense(jsonb_build_object(
  'property_id', p.id, 'title', 'Concurrence', 'amount', b.balance::text,
  'expense_date', '2026-12-15', 'funding_source', 'cashbox',
  'category_id', (select id from categories where property_id = p.id limit 1)),
  gen_random_uuid())).status
from properties p join v_cashbox_balance b on b.property_id = p.id
where p.name = 'Villa Yasmine';
select pg_sleep(1);
commit;
SQL
}

out=$(mktemp)
spend 11111111-1111-4111-8111-111111111111 >"$out.1" &
spend 22222222-2222-4222-8222-222222222222 >"$out.2" &
wait
cat "$out.1" "$out.2"
ok=$(cat "$out.1" "$out.2" | grep -c '^OK active' || true)
refused=$(cat "$out.1" "$out.2" | grep -c '^ERROR:  INSUFFICIENT_CASH' || true)
balance=$(sql -c "select balance from v_cashbox_balance b join properties p on p.id = b.property_id where p.name = 'Villa Yasmine'")
echo "accepted=$ok refused=$refused balance=$balance"
[[ $ok == 1 && $refused == 1 && $balance == 0.000 ]]
