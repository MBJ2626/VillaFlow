-- Stock module, lot 1: tables, rules held by the schema, access and history.
begin;
\ir fixtures.psql
select no_plan();

-- Rows are written as postgres here: the RPCs come with lots 2 to 5.
create function t.item(p_name text, p_unit text default 'roll', p_min text default '6',
                       p_target text default null, p_villa text default 'villa')
returns uuid language sql as $$
  insert into public.stock_items
    (property_id, client_op_id, category_id, name, unit, minimum_quantity, target_quantity, created_by)
  values (t.id(p_villa), gen_random_uuid(),
          (select id from public.stock_categories where property_id = t.id(p_villa) order by sort_order limit 1),
          p_name, p_unit, p_min::numeric, p_target::numeric, t.id('owner'))
  returning id
$$;

create function t.move(p_item uuid, p_kind text, p_reason text, p_direction text, p_qty text,
                       p_before text, p_comment text default null)
returns uuid language sql as $$
  insert into public.stock_movements
    (property_id, client_op_id, stock_item_id, kind, reason, direction, quantity,
     quantity_before, quantity_after, movement_date, comment, created_by)
  values (t.id('villa'), gen_random_uuid(), p_item, p_kind, p_reason, p_direction, p_qty::numeric,
          p_before::numeric,
          p_before::numeric + case p_direction when 'in' then p_qty::numeric else -p_qty::numeric end,
          '2026-12-18', p_comment, t.id('manager'))
  returning id
$$;

-- quantity/level/suggestion, as text to compare in one line.
create function t.level(p_item uuid) returns text language sql stable as $$
  select concat_ws('/', quantity, level, coalesce(suggested_quantity::text, '-'))
  from public.v_stock_levels where stock_item_id = p_item
$$;

-- Categories
select is((select count(*)::int from public.stock_categories where property_id = t.id('villa')), 8,
          'a new villa gets the eight stock categories');
select is((select name from public.stock_categories where property_id = t.id('villa') order by sort_order limit 1),
          'Hygiène et salle de bain', 'in the order of the spec');
select is((select count(*)::int from public.categories
           where property_id = t.id('villa') and name = 'Nettoyage'), 0,
          'stock categories stay apart from expense categories');

-- Products
select t.save('paper', t.item('Papier toilette', 'roll', '6', '18'));
select throws_ok($$ select t.item('  papier toilette ') $$, '23505', null,
                 'two active products cannot share a name');
select throws_ok($$ select t.item('Savon', 'gallon') $$, '23514', null, 'the unit comes from the list');
select throws_ok($$ select t.item('Éponges', 'pack', '2.5') $$, '23514', null,
                 'no decimals for a product counted in packs');
select lives_ok($$ select t.item('Chlore', 'kg', '2.5') $$, 'decimals for kilograms');
select throws_ok($$ select t.item('Piles', 'unit', '-1') $$, '23514', null, 'the threshold is never negative');
select throws_ok(
  format($$ insert into public.stock_items (property_id, client_op_id, category_id, name, unit, created_by)
            values (%L, gen_random_uuid(), %L, 'Sel', 'kg', %L) $$,
         t.id('villa'), (select id from public.stock_categories where property_id = t.id('other_villa') limit 1),
         t.id('owner')),
  '23503', null, 'a product cannot use the category of another villa');
select throws_ok(
  format($$ update public.stock_items set status = 'archived' where id = %L $$, t.id('paper')),
  '23514', null, 'an archived product has its date');

-- Movements
select is(t.level(t.id('paper')), '0.000/out/18.000',
          'a new product is out of stock, with all its target to buy');
select t.move(t.id('paper'), 'in', 'purchase', 'in', '12', '0');
select is(t.level(t.id('paper')), '12.000/available/6.000',
          'an entry adds to the stock and lowers the suggestion');
select t.save('use', t.move(t.id('paper'), 'out', 'consumption', 'out', '6', '12'));
select is(t.level(t.id('paper')), '6.000/low/12.000', 'at the threshold the stock is low');
select throws_ok($$ select t.move(t.id('paper'), 'out', 'consumption', 'out', '7', '6') $$,
                 '23514', null, 'a movement can never leave a negative stock');
select throws_ok($$ select t.move(t.id('paper'), 'out', 'consumption', 'in', '1', '6') $$,
                 '23514', null, 'an exit always goes out');
select throws_ok($$ select t.move(t.id('paper'), 'in', 'consumption', 'in', '1', '6') $$,
                 '23514', null, 'the reason matches the kind');
select throws_ok($$ select t.move(t.id('paper'), 'adjustment', 'count', 'out', '1', '6') $$,
                 '23514', null, 'an adjustment needs its reason written');
select throws_ok(
  $$ insert into public.stock_movements (property_id, stock_item_id, kind, reason, direction, quantity,
       quantity_before, quantity_after, movement_date, created_by)
     values (t.id('villa'), t.id('paper'), 'in', 'restock', 'in', 2, 6, 9, '2026-12-18', t.id('owner')) $$,
  '23514', null, 'quantity after is quantity before plus the movement');
select t.move(t.id('paper'), 'adjustment', 'count', 'out', '6', '6', 'Inventaire du samedi');
select is(t.level(t.id('paper')), '0.000/out/18.000', 'at zero the stock is out');

create function t.min0() returns uuid language sql as $$ select t.item('Ampoules', 'unit', '0') $$;
select t.save('bulbs', t.min0());
select t.move(t.id('bulbs'), 'in', 'restock', 'in', '1', '0');
select is(t.level(t.id('bulbs')), '1.000/available/-',
          'with a threshold of zero, one left is not low, and no suggestion without a target');

select throws_ok(
  format($$ insert into public.stock_movements (property_id, stock_item_id, kind, reason, direction, quantity,
            quantity_before, quantity_after, movement_date, created_by, reverses_id)
            values (%L, %L, 'in', 'reversal', 'in', 6, 0, 6, '2026-12-18', %L, null) $$,
         t.id('villa'), t.id('paper'), t.id('owner')),
  '23514', null, 'a reversal names the movement it undoes');

-- Shopping list
select throws_ok(
  format($$ insert into public.shopping_items (property_id, client_op_id, created_by, updated_by)
            values (%L, gen_random_uuid(), %L, %L) $$, t.id('villa'), t.id('owner'), t.id('owner')),
  '23514', null, 'a line names a product or a label');
select throws_ok(
  format($$ insert into public.shopping_items (property_id, client_op_id, label, state, created_by, updated_by)
            values (%L, gen_random_uuid(), 'Bougies', 'received', %L, %L) $$,
         t.id('villa'), t.id('owner'), t.id('owner')),
  '23514', null, 'a received line points to its reception');

-- History
select is((select count(*)::int from public.activity_logs
           where entity_type = 'stock_item' and entity_id = t.id('paper') and action = 'create'), 1,
          'creating a product is in the history');
select is((select count(*)::int from public.activity_logs
           where entity_type = 'stock_movement' and entity_id = t.id('use')), 1,
          'a movement is in the history');
select is((select actor_id from public.activity_logs where entity_id = t.id('use')), t.id('manager'),
          'with its author');
update public.stock_items set minimum_quantity = 4 where id = t.id('paper');
select is((select new_values from public.activity_logs
           where entity_id = t.id('paper') and action = 'update'),
          '{"minimum_quantity": 4.000}'::jsonb, 'a change keeps only what moved');
select is((select old_values -> 'minimum_quantity' from public.activity_logs
           where entity_id = t.id('paper') and action = 'update'), '6.000'::jsonb, 'and its former value');
update public.stock_items set status = 'archived', archived_at = now() where id = t.id('paper');
select is((select count(*)::int from public.activity_logs where entity_id = t.id('paper') and action = 'archive'), 1,
          'archiving is in the history');
select is((select count(*)::int from public.v_stock_levels where stock_item_id = t.id('paper')), 0,
          'an archived product leaves the current lists');
select is((select count(*)::int from public.stock_movements where stock_item_id = t.id('paper')), 3,
          'and keeps its movements');
select lives_ok($$ select t.item('Papier toilette') $$, 'its name is free again');

-- Access
select t.login('manager');
select is((select count(*)::int from public.stock_items where property_id = t.id('villa')), 4,
          'the manager reads the products of the villa');
select is((select count(*)::int from public.v_stock_levels), 3, 'and their levels');
select throws_ok(
  format($$ insert into public.stock_items (property_id, client_op_id, category_id, name, unit, created_by)
            values (%L, gen_random_uuid(), %L, 'Sel', 'kg', %L) $$,
         t.id('villa'), t.id('category'), t.id('manager')),
  '42501', null, 'nobody writes a product directly');
select throws_ok(
  format($$ update public.stock_movements set quantity = 100 where property_id = %L $$, t.id('villa')),
  '42501', null, 'nor changes a movement');
select t.login('stranger');
select is((select count(*)::int from public.stock_items where property_id = t.id('villa')), 0,
          'another villa sees no product');
select is((select count(*)::int from public.stock_movements where property_id = t.id('villa')), 0,
          'nor any movement');
select is((select count(*)::int from public.v_stock_levels where property_id = t.id('villa')), 0,
          'nor any level');
select is((select count(*)::int from public.stock_categories where property_id = t.id('villa')), 0,
          'nor its categories');
select t.logout();

select is((select count(*)::int
           from unnest(array['stock_categories', 'stock_items', 'stock_receptions', 'stock_movements',
                             'shopping_items']) tbl,
                unnest(array['anon', 'authenticated', 'service_role']) r,
                unnest(array['insert', 'update', 'delete', 'truncate']) priv
           where has_table_privilege(r, 'public.' || tbl, priv)
              or (priv in ('insert', 'update') and has_any_column_privilege(r, 'public.' || tbl, priv))),
          0, 'no API role can write a stock table');

select * from finish();
rollback;
