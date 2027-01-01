-- Roadmap P1, quick inventory: several products counted in one go (choices 3A and 4A of 19/12/2026).
begin;
\ir fixtures.psql
select no_plan();

create function t.told() returns text language plpgsql security definer as $$
declare v text;
begin
  select coalesce(string_agg(i.name || ' ' || n.title, ', ' order by i.name), '') into v
  from public.notifications n join t.ids i on i.id = n.user_id;
  delete from public.notifications;
  return v;
end $$;
create function t.body() returns text language sql security definer as $$
  select min(body) from public.notifications $$;
create function t.qty(p_item text) returns numeric language sql security definer as $$
  select private.stock_quantity(t.id(p_item)) $$;
create function t.moves() returns bigint language sql security definer as $$
  select count(*) from public.stock_movements where reason = 'count' and property_id = t.id('villa') $$;
create function t.count(p_op uuid, variadic p_lines text[]) returns jsonb language sql as $$
  select public.record_stock_count(jsonb_build_object(
    'property_id', t.id('villa'), 'movement_date', current_date::text, 'comment', 'Inventaire rapide',
    'lines', (select jsonb_agg(jsonb_build_object('stock_item_id', t.id(split_part(l, '=', 1)),
                                                  'counted_quantity', split_part(l, '=', 2)))
              from unnest(p_lines) l)), p_op) $$;
grant execute on all functions in schema t to public;

select t.login('owner');
select t.save('shelf', (select id from public.stock_categories
                        where property_id = t.id('villa') order by sort_order limit 1));
select t.save('paper', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('shelf'), 'name', 'Papier toilette', 'unit', 'roll', 'quantity', '10',
  'minimum_quantity', '4'), gen_random_uuid())).id);
select t.save('soap', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('shelf'), 'name', 'Savon', 'unit', 'unit', 'quantity', '6',
  'minimum_quantity', '2'), gen_random_uuid())).id);
select t.save('sponge', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('shelf'), 'name', 'Éponges', 'unit', 'unit', 'quantity', '5'), gen_random_uuid())).id);
select t.told();

-- The manager counts three products: two get worse, one is as expected.
select t.login('manager');
select t.save('op1', gen_random_uuid());
select is(t.count(t.id('op1'), 'paper=3', 'soap=0', 'sponge=5'), '{"adjusted": 2}', 'an unchanged product is left alone');
select is(t.qty('paper'), 3.000, 'the counted quantity replaces the stock');
select is(t.qty('soap'), 0.000, 'down to zero');
select is(t.moves(), 2::bigint, 'one adjustment per changed product');
select is(t.body(), '2 produits sont faibles ou épuisés : Papier toilette, Savon.', 'one summary, in words');
select is(t.told(), 'manager Inventaire : produits à racheter, owner Inventaire : produits à racheter',
  'one notification per member, not one per product');
select is((select min(created_by::text) from public.stock_movements where reason = 'count'),
  t.id('manager')::text, 'the author is kept');
select is((select count(*) from public.activity_logs where entity_type = 'stock_movement' and action = 'create'
           and (new_values ->> 'reason') = 'count'), 2::bigint, 'each adjustment is in the history');

-- Sent again after a network cut: nothing more.
select is(t.count(t.id('op1'), 'paper=3', 'soap=0', 'sponge=5'), '{"adjusted": 2}', 'sent twice, applied once');
select is(t.moves(), 2::bigint, 'no duplicate movement');
select is(t.told(), '', 'no second notification');

-- The count wins even when an exit came in meanwhile (4A): counted 3 after a count of 3 minus 1.
select public.record_stock_movement(jsonb_build_object('stock_item_id', t.id('paper'), 'kind', 'out',
  'reason', 'consumption', 'quantity', '1', 'movement_date', current_date::text), gen_random_uuid());
select t.told();
select is(t.count(gen_random_uuid(), 'paper=3'), '{"adjusted": 1}', 'a later count adjusts again');
select is(t.qty('paper'), 3.000, 'the count is what stays');
select is(t.told(), '', 'better or the same level: nothing to tell');

-- A single product getting worse: the usual alert, which opens it.
select is(t.count(gen_random_uuid(), 'sponge=0'), '{"adjusted": 1}', 'one product');
select is((select entity_type || ' ' || (entity_id = t.id('sponge'))::text from public.notifications limit 1),
  'stock_item true', 'one product: its own alert');
select t.told();

-- Archived since the count was typed: skipped, the rest goes through.
select t.login('owner');
select public.archive_stock_item(t.id('soap'), (select version from public.stock_items where id = t.id('soap')));
select t.login('manager');
select is(t.count(gen_random_uuid(), 'soap=4', 'sponge=2'), '{"adjusted": 1}', 'an archived product is skipped');

-- Refusals
select throws_ok($$ select t.count(null, 'paper=1') $$, 'P0001', 'CLIENT_OP_ID_REQUIRED', 'a key is required');
select throws_ok($$ select public.record_stock_count(jsonb_build_object('property_id', t.id('villa'),
  'movement_date', current_date::text, 'comment', 'x'), gen_random_uuid()) $$, 'P0001', 'LINES_REQUIRED', 'lines are required');
select throws_ok($$ select public.record_stock_count(jsonb_build_object('property_id', t.id('villa'),
  'movement_date', (current_date + 2)::text, 'comment', 'x', 'lines', '[]'::jsonb), gen_random_uuid()) $$,
  'P0001', 'DATE_IN_FUTURE', 'not in the future');
select throws_ok($$ select t.count(gen_random_uuid(), 'paper=1.5') $$, 'P0001', null, 'rolls have no decimals');
select t.login('stranger');
select throws_ok($$ select t.count(gen_random_uuid(), 'paper=1') $$, 'P0001', 'NOT_A_MEMBER', 'another villa cannot count');
select t.logout();
select ok(not has_function_privilege('anon', 'public.record_stock_count(jsonb, uuid)', 'execute'),
  'not without an account');

select * from finish();
rollback;
