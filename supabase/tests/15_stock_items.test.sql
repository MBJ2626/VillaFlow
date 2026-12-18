-- Stock module, lot 2: creating, changing and archiving a product through the RPCs.
begin;
\ir fixtures.psql
select no_plan();

select t.save('hygiene', (select id from public.stock_categories
                          where property_id = t.id('villa') order by sort_order limit 1));
select t.save('other_stock_category', (select id from public.stock_categories
                                       where property_id = t.id('other_villa') limit 1));
select t.save('pool', (select id from public.stock_categories
                       where property_id = t.id('villa') and name = 'Piscine'));

create function t.product(p_fields jsonb, p_op uuid default gen_random_uuid())
returns public.stock_items language sql as $$
  select * from public.create_stock_item(
    jsonb_build_object('property_id', t.id('villa'), 'category_id', t.id('hygiene'),
                       'name', 'Papier toilette', 'unit', 'roll') || p_fields, p_op)
$$;

create function t.quantity(p_item uuid) returns numeric language sql stable security definer as $$
  select quantity from public.v_stock_levels where stock_item_id = p_item $$;
grant execute on all functions in schema t to public;

-- Creation
select t.login('manager');
select t.save('paper_op', gen_random_uuid());
select t.save('paper', (t.product('{"quantity": "12", "minimum_quantity": "6", "target_quantity": "18",
                                    "location": "Réserve"}', t.id('paper_op'))).id);
select is((select created_by from public.stock_items where id = t.id('paper')), t.id('manager'),
          'the manager creates a product, no approval needed');
select is(t.quantity(t.id('paper')), 12.000, 'with its starting quantity');
select is((select reason || '/' || quantity_before || '/' || quantity_after from public.stock_movements
           where stock_item_id = t.id('paper')), 'initial/0.000/12.000',
          'which is its first movement');
select is((t.product('{"quantity": "50"}', t.id('paper_op'))).id, t.id('paper'),
          'sending the same product again creates nothing');
select is((select count(*)::int from public.stock_movements where stock_item_id = t.id('paper')), 1,
          'not even a second movement');
select is((select count(*)::int from public.activity_logs where entity_id = t.id('paper')), 1,
          'the history tells the creation once');
select is((select count(*)::int from public.activity_logs where entity_type = 'stock_movement'), 0,
          'the starting quantity is part of it');

select t.save('chlorine', (t.product(jsonb_build_object('name', 'Chlore', 'unit', 'kg', 'quantity', '2.5',
                                                        'category_id', t.id('pool')))).id);
select is(t.quantity(t.id('chlorine')), 2.500, 'kilograms take decimals');
select t.save('sponges', (t.product('{"name": "Éponges", "unit": "pack"}')).id);
select is((select count(*)::int from public.stock_movements where stock_item_id = t.id('sponges')), 0,
          'a product may start at zero, without a movement');

select throws_ok($$ select t.product('{"name": " papier toilette "}') $$, 'P0001', 'NAME_TAKEN',
                 'two active products cannot share a name');
select throws_ok($$ select t.product('{"name": " "}') $$, 'P0001', 'NAME_REQUIRED', 'a product has a name');
select throws_ok($$ select t.product('{"name": "Savon", "unit": "gallon"}') $$, 'P0001', 'UNIT_INVALID',
                 'the unit comes from the list');
select throws_ok($$ select t.product('{"name": "Savon", "quantity": "2.5"}') $$, 'P0001', 'QUANTITY_INVALID',
                 'rolls are counted whole');
select throws_ok($$ select t.product('{"name": "Savon", "quantity": "-1"}') $$, 'P0001', 'QUANTITY_INVALID',
                 'never a negative quantity');
select throws_ok($$ select t.product('{"name": "Savon", "quantity": "abc"}') $$, 'P0001', 'QUANTITY_INVALID',
                 'nor a word');
select throws_ok($$ select t.product('{"name": "Savon", "unit": "kg", "quantity": "1.2345"}') $$, 'P0001',
                 'QUANTITY_INVALID', 'nor more than three decimals');
select throws_ok($$ select t.product('{"name": "Savon", "target_quantity": "0"}') $$, 'P0001',
                 'QUANTITY_INVALID', 'a target, when given, is above zero');
select throws_ok(format($$ select t.product('{"name": "Savon", "category_id": "%s"}') $$,
                        t.id('other_stock_category')),
                 'P0001', 'CATEGORY_INVALID', 'the category belongs to the villa');
select throws_ok($$ select t.product('{"name": "Savon"}', null) $$, 'P0001', 'CLIENT_OP_ID_REQUIRED',
                 'every creation carries its operation id');

-- Changes
select t.login('owner');
select is((public.update_stock_item(t.id('paper'), '{"minimum_quantity": "8", "location": " "}', 1)).version, 2,
          'the owner changes the threshold');
select is((select location from public.stock_items where id = t.id('paper')), null, 'and clears the place');
select is((select new_values from public.activity_logs
           where entity_id = t.id('paper') and action = 'update'),
          '{"location": null, "minimum_quantity": 8.000}'::jsonb, 'the history keeps what changed');
select throws_ok($$ select public.update_stock_item(t.id('paper'), '{"notes": "x"}', 1) $$, 'P0001',
                 'VERSION_CONFLICT', 'a change made on an old version is refused');
select throws_ok($$ select public.update_stock_item(t.id('paper'), '{"quantity": "100"}', 2) $$, 'P0001',
                 'FIELD_NOT_EDITABLE', 'the quantity is never edited: only movements move it');
select throws_ok($$ select public.update_stock_item(t.id('paper'), '{"unit": "pack"}', 2) $$, 'P0001',
                 'UNIT_LOCKED', 'the unit is fixed once the product has movements');
select is((public.update_stock_item(t.id('sponges'), '{"unit": "kg"}', 1)).unit, 'kg',
          'a product without movement may still change unit');
select throws_ok($$ select public.update_stock_item(t.id('sponges'), '{"unit": "unit", "minimum_quantity": "1.5"}', 2) $$,
                 'P0001', 'QUANTITY_INVALID', 'and its threshold follows the new unit');
select throws_ok($$ select public.update_stock_item(t.id('sponges'), '{"name": "chlore"}', 2) $$, 'P0001',
                 'NAME_TAKEN', 'a new name is free or refused');

-- Archive
select t.login('manager');
select throws_ok($$ select public.archive_stock_item(t.id('paper'), 1) $$, 'P0001', 'VERSION_CONFLICT',
                 'archiving needs the current version');
select is((public.archive_stock_item(t.id('paper'), 2)).status, 'archived', 'the manager archives a product');
select throws_ok($$ select public.archive_stock_item(t.id('paper'), 3) $$, 'P0001', 'ALREADY_ARCHIVED',
                 'once');
select throws_ok($$ select public.update_stock_item(t.id('paper'), '{"notes": "x"}', 3) $$, 'P0001',
                 'ALREADY_ARCHIVED', 'an archived product is no longer changed');
select is((select count(*)::int from public.stock_movements where stock_item_id = t.id('paper')), 1,
          'it keeps its movements');
select lives_ok($$ select t.product('{}') $$, 'and its name is free again');

-- Access
select t.login('stranger');
select throws_ok($$ select t.product('{"name": "Intrus"}') $$, 'P0001', 'NOT_A_MEMBER',
                 'another villa cannot add a product');
select throws_ok($$ select public.update_stock_item(t.id('chlorine'), '{"notes": "x"}', 1) $$, 'P0001',
                 'NOT_FOUND', 'nor change one');
select throws_ok($$ select public.archive_stock_item(t.id('chlorine'), 1) $$, 'P0001', 'NOT_FOUND',
                 'nor archive one');
select t.logout();
select is((select count(*)::int from pg_proc
           where proname in ('create_stock_item', 'update_stock_item', 'archive_stock_item')
             and has_function_privilege('anon', oid, 'execute')), 0, 'nothing without an account');

select * from finish();
rollback;
