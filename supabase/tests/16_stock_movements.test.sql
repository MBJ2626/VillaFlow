-- Stock module, lot 3: entries, exits, adjustments and reversals through the RPCs.
begin;
\ir fixtures.psql
select no_plan();

select t.save('hygiene', (select id from public.stock_categories
                          where property_id = t.id('villa') order by sort_order limit 1));

create function t.move(p_fields jsonb, p_op uuid default gen_random_uuid())
returns public.stock_movements language sql as $$
  select * from public.record_stock_movement(
    jsonb_build_object('stock_item_id', t.id('paper'), 'movement_date', current_date::text) || p_fields, p_op)
$$;

create function t.quantity(p_item uuid) returns numeric language sql stable security definer as $$
  select quantity from public.v_stock_levels where stock_item_id = p_item $$;

create function t.money() returns text language sql stable security definer as $$
  select (select count(*) from public.expenses) || '/' || (select count(*) from public.cashbox_transactions)
         || '/' || (select count(*) from public.personal_advances) $$;
grant execute on all functions in schema t to public;

select t.login('manager');
select set_config('t.money_before', t.money(), false);
select t.save('paper', (public.create_stock_item(
  jsonb_build_object('property_id', t.id('villa'), 'category_id', t.id('hygiene'),
                     'name', 'Papier toilette', 'unit', 'roll', 'quantity', '10'), gen_random_uuid())).id);

-- Entries and exits
select t.save('restock_op', gen_random_uuid());
select t.save('restock', (t.move('{"kind": "in", "reason": "restock", "quantity": "6"}', t.id('restock_op'))).id);
select is(t.quantity(t.id('paper')), 16.000, 'an entry adds to the stock');
select is((t.move('{"kind": "in", "reason": "restock", "quantity": "60"}', t.id('restock_op'))).id,
          t.id('restock'), 'sent twice, it counts once');
select is(t.quantity(t.id('paper')), 16.000, 'the stock did not move again');
select t.save('use', (t.move('{"kind": "out", "reason": "consumption", "quantity": "4", "comment": "Séjour"}')).id);
select is((select quantity_before || '/' || quantity_after from public.stock_movements where id = t.id('use')),
          '16.000/12.000', 'an exit keeps the quantity before and after');
select throws_ok($$ select t.move('{"kind": "out", "reason": "consumption", "quantity": "13"}') $$, 'P0001',
                 'STOCK_INSUFFICIENT', 'never more out than there is');
select throws_ok($$ select t.move('{"kind": "out", "reason": "purchase", "quantity": "1"}') $$, 'P0001',
                 'REASON_INVALID', 'the reason matches the kind');
select throws_ok($$ select t.move('{"kind": "gift", "reason": "other", "quantity": "1"}') $$, 'P0001',
                 'TYPE_INVALID', 'the kind comes from the list');
select throws_ok($$ select t.move('{"kind": "in", "reason": "restock", "quantity": "1.5"}') $$, 'P0001',
                 'QUANTITY_INVALID', 'rolls are counted whole');
select throws_ok($$ select t.move('{"kind": "in", "reason": "restock", "quantity": "0"}') $$, 'P0001',
                 'QUANTITY_INVALID', 'an entry moves something');
select throws_ok($$ select t.move(jsonb_build_object('kind', 'in', 'reason', 'restock', 'quantity', '1',
                                                     'movement_date', (current_date + 2)::text)) $$,
                 'P0001', 'DATE_IN_FUTURE', 'not dated ahead');
select throws_ok($$ select t.move('{"kind": "in", "reason": "restock", "quantity": "1"}', null) $$, 'P0001',
                 'CLIENT_OP_ID_REQUIRED', 'every movement carries its operation id');

-- Adjustments
select throws_ok($$ select t.move('{"kind": "adjustment", "reason": "count", "counted_quantity": "9"}') $$,
                 'P0001', 'REASON_REQUIRED', 'an adjustment says why');
select throws_ok($$ select t.move('{"kind": "adjustment", "reason": "count", "counted_quantity": "12",
                                     "comment": "Inventaire"}') $$,
                 'P0001', 'QUANTITY_UNCHANGED', 'and changes something');
select t.save('count', (t.move('{"kind": "adjustment", "reason": "count", "counted_quantity": "9",
                                  "comment": "Inventaire du samedi"}')).id);
select is((select direction || '/' || quantity || '/' || quantity_after from public.stock_movements
           where id = t.id('count')), 'out/3.000/9.000', 'the count sets the quantity, the difference is kept');

-- Reversal
select t.login('owner');
select throws_ok(format($$ select public.reverse_stock_movement('%s', ' ', gen_random_uuid()) $$, t.id('restock')),
                 'P0001', 'REASON_REQUIRED', 'undoing says why');
select t.save('undo', (public.reverse_stock_movement(t.id('restock'), 'Saisie en double', gen_random_uuid())).id);
select is((select kind || '/' || reason || '/' || direction || '/' || quantity_after from public.stock_movements
           where id = t.id('undo')), 'out/reversal/out/3.000', 'the opposite movement undoes the entry');
select is((select count(*)::int from public.stock_movements where id = t.id('restock')), 1,
          'the original stays, untouched');
select throws_ok(format($$ select public.reverse_stock_movement('%s', 'x', gen_random_uuid()) $$, t.id('restock')),
                 'P0001', 'ALREADY_VOIDED', 'once');
select throws_ok(format($$ select public.reverse_stock_movement('%s', 'x', gen_random_uuid()) $$, t.id('undo')),
                 'P0001', 'MOVEMENT_NOT_REVERSIBLE', 'a reversal is not undone in turn');
select t.save('use_more', (t.move('{"kind": "out", "reason": "consumption", "quantity": "3"}')).id);
select throws_ok(format($$ select public.reverse_stock_movement('%s', 'x', gen_random_uuid()) $$,
                        (select id from public.stock_movements where stock_item_id = t.id('paper')
                         and reason = 'initial')),
                 'P0001', 'STOCK_INSUFFICIENT', 'undoing an entry cannot leave less than nothing');
select is(t.quantity(t.id('paper')), 0.000, 'what the screen shows: out of stock');

-- History and money
select is((select count(*)::int from public.activity_logs where entity_type = 'stock_movement'), 5,
          'each movement is told once, the starting quantity apart');
select is(t.money(), current_setting('t.money_before'), 'no expense, cash movement or advance: a movement has no amount');

-- Archived product, other villa
select is((public.archive_stock_item(t.id('paper'), 1)).status, 'archived', 'archived');
select throws_ok($$ select t.move('{"kind": "in", "reason": "restock", "quantity": "1"}') $$, 'P0001',
                 'ALREADY_ARCHIVED', 'an archived product no longer moves');
select t.login('stranger');
select throws_ok($$ select t.move('{"kind": "in", "reason": "restock", "quantity": "1"}') $$, 'P0001',
                 'NOT_FOUND', 'another villa cannot move this stock');
select throws_ok(format($$ select public.reverse_stock_movement('%s', 'x', gen_random_uuid()) $$, t.id('use')),
                 'P0001', 'NOT_FOUND', 'nor undo a movement of it');
select t.logout();
select is((select count(*)::int from pg_proc
           where proname in ('record_stock_movement', 'reverse_stock_movement')
             and has_function_privilege('anon', oid, 'execute')), 0, 'nothing without an account');

select * from finish();
rollback;
