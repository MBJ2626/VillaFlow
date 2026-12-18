#!/usr/bin/env bash
# Two phones take the whole stock of a product at the same moment: exactly one must succeed, the
# quantity never goes below zero, and "run out" is told once. Runs on the local seeded database
# only. Leaves a product behind: run `supabase db reset` afterwards.
set -euo pipefail

sql() { docker exec -i supabase_db_villaflow psql -U postgres -d postgres -qAt "$@"; }
OWNER=11111111-1111-4111-8111-111111111111
MANAGER=22222222-2222-4222-8222-222222222222

item=$(sql <<SQL | tail -1
begin;
set local request.jwt.claims = '{"sub": "$OWNER", "role": "authenticated"}';
set local role authenticated;
select (create_stock_item(jsonb_build_object(
  'property_id', p.id, 'name', 'Concurrence ' || gen_random_uuid(), 'unit', 'roll', 'quantity', '6',
  'minimum_quantity', '2',
  'category_id', (select id from stock_categories where property_id = p.id limit 1)),
  gen_random_uuid())).id
from properties p where p.name = 'Villa Yasmine';
commit;
SQL
)

take() { # $1 = user id
  sql 2>&1 <<SQL || true
begin;
set local request.jwt.claims = '{"sub": "$1", "role": "authenticated"}';
set local role authenticated;
select 'OK ' || (record_stock_movement(jsonb_build_object(
  'stock_item_id', '$item', 'kind', 'out', 'reason', 'consumption', 'quantity', '6',
  'movement_date', current_date::text), gen_random_uuid())).quantity_after;
select pg_sleep(1);
commit;
SQL
}

out=$(mktemp)
take $OWNER >"$out.1" &
take $MANAGER >"$out.2" &
wait
cat "$out.1" "$out.2"
ok=$(cat "$out.1" "$out.2" | grep -c '^OK 0.000' || true)
refused=$(cat "$out.1" "$out.2" | grep -c '^ERROR:  STOCK_INSUFFICIENT' || true)
quantity=$(sql -c "select quantity from v_stock_levels where stock_item_id = '$item'")
told=$(sql -c "select count(*) from notifications where entity_id = '$item' and type = 'stock_low'")
echo "accepted=$ok refused=$refused quantity=$quantity told=$told"
[[ $ok == 1 && $refused == 1 && $quantity == 0.000 && $told == 2 ]]
