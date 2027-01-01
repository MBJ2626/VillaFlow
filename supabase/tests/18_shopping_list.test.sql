-- Stock module, lot 5: the shared shopping list. Ticking changes nothing in stock; the
-- purchase recorded on the way back settles the bought lines, once.
begin;
\ir fixtures.psql
select no_plan();

create function t.quantity(p_item uuid) returns numeric language sql stable security definer as $$
  select quantity from public.v_stock_levels where stock_item_id = p_item $$;
create function t.count(p_sql text) returns bigint language plpgsql stable security definer as $$
declare v bigint; begin execute p_sql into v; return v; end $$;
create function t.add(p_payload jsonb, p_op uuid default gen_random_uuid())
returns public.shopping_items language sql as $$
  select * from public.add_shopping_item(p_payload || jsonb_build_object('property_id', t.id('villa')), p_op) $$;
create function t.state(p_line uuid) returns text language sql stable security definer as $$
  select state from public.shopping_items where id = p_line $$;
create function t.version(p_line uuid) returns int language sql stable security definer as $$
  select version from public.shopping_items where id = p_line $$;
create function t.tick(p_line uuid, p_state text) returns public.shopping_items language sql as $$
  select * from public.set_shopping_state(p_line, p_state, t.version(p_line)) $$;
create function t.purchase(p_lines jsonb, p_op uuid default gen_random_uuid())
returns public.expenses language sql as $$
  select * from public.create_stock_purchase(jsonb_build_object(
    'property_id', t.id('villa'), 'category_id', t.id('category'), 'title', 'Courses',
    'amount', '30', 'expense_date', current_date::text, 'funding_source', 'cashbox'), p_lines, p_op) $$;
grant execute on all functions in schema t to public;

select t.login('owner');
select t.cash('top_up', '500');
select t.save('shelf', (select id from public.stock_categories
                        where property_id = t.id('villa') order by sort_order limit 1));
select t.save('paper', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('shelf'), 'name', 'Papier toilette', 'unit', 'roll', 'quantity', '2',
  'target_quantity', '24'), gen_random_uuid())).id);
select t.save('chlorine', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('shelf'), 'name', 'Chlore', 'unit', 'kg', 'quantity', '0'), gen_random_uuid())).id);

-- Adding: a product of the stock, or a free line
select t.login('manager');
select t.save('paper_op', gen_random_uuid());
select t.save('paper_line', (t.add(jsonb_build_object('stock_item_id', t.id('paper'), 'wanted_quantity', '22',
                                                      'priority', 'high'), t.id('paper_op'))).id);
select is((select unit || '/' || wanted_quantity || '/' || priority || '/' || state
           from public.shopping_items where id = t.id('paper_line')),
          'roll/22.000/high/to_buy', 'a product comes with its unit, to buy');
select is((t.add(jsonb_build_object('stock_item_id', t.id('paper')), t.id('paper_op'))).id, t.id('paper_line'),
          'sent twice, listed once');
select throws_ok($$ select t.add(jsonb_build_object('stock_item_id', t.id('paper'))) $$, 'P0001',
                 'ALREADY_LISTED', 'a product is on the list once');
select t.save('chlorine_line', (t.add(jsonb_build_object('stock_item_id', t.id('chlorine'),
                                                         'wanted_quantity', '2.5'))).id);
select t.save('bulb_line', (t.add(jsonb_build_object('label', ' Ampoule E27 spéciale ', 'wanted_quantity', '2'))).id);
select is((select label || '/' || unit || '/' || (stock_item_id is null)::text
           from public.shopping_items where id = t.id('bulb_line')),
          'Ampoule E27 spéciale/unit/true', 'a free line, counted in units');
select throws_ok($$ select t.add(jsonb_build_object('label', '  ')) $$, 'P0001',
                 'NAME_REQUIRED', 'a free line has a name');
select throws_ok($$ select t.add(jsonb_build_object('stock_item_id', t.id('paper'), 'label', 'x',
                     'wanted_quantity', '1.5')) $$, 'P0001', 'ALREADY_LISTED', 'checked before the quantity');
select throws_ok($$ select t.add(jsonb_build_object('label', 'Clous', 'wanted_quantity', '1.5')) $$, 'P0001',
                 'QUANTITY_INVALID', 'whole units only');
select throws_ok($$ select t.add(jsonb_build_object('label', 'Clous', 'priority', 'urgent')) $$, 'P0001',
                 'PRIORITY_INVALID', 'normal or high');
select is(t.count('select count(*) from public.shopping_items where property_id = ' || quote_literal(t.id('villa'))), 3::bigint, 'refused lines leave nothing');

-- Changing an open line
select is((public.update_shopping_item(t.id('paper_line'), '{"wanted_quantity": "18", "priority": "normal"}',
                                       t.version(t.id('paper_line')))).wanted_quantity, 18.000,
          'the quantity wanted can change');
select throws_ok($$ select public.update_shopping_item(t.id('paper_line'), '{"note": "x"}', 1) $$, 'P0001',
                 'VERSION_CONFLICT', 'on the version read');
select is((public.update_shopping_item(t.id('bulb_line'), '{"wanted_quantity": ""}',
                                       t.version(t.id('bulb_line')))).wanted_quantity, null,
          'or be left open');

-- Ticking changes nothing in stock
select is((t.tick(t.id('paper_line'), 'bought')).state, 'bought', 'ticked as bought');
select is(t.quantity(t.id('paper')), 2.000, 'the stock does not move');
select is((t.tick(t.id('paper_line'), 'to_buy')).state, 'to_buy', 'and unticked');
select is((t.tick(t.id('paper_line'), 'bought')).state, 'bought', 'ticked again');
select is((t.tick(t.id('bulb_line'), 'bought')).state, 'bought', 'a free line too');
select throws_ok($$ select t.tick(t.id('paper_line'), 'received') $$, 'P0001',
                 'STATE_INVALID', 'only a purchase marks a line received');

-- The purchase on the way back settles the lines
select t.save('trip_op', gen_random_uuid());
select t.save('trip', (t.purchase(jsonb_build_array(
  jsonb_build_object('stock_item_id', t.id('paper'), 'quantity', '18', 'shopping_item_id', t.id('paper_line')),
  jsonb_build_object('shopping_item_id', t.id('bulb_line'))), t.id('trip_op'))).id);
select is(t.quantity(t.id('paper')), 20.000, 'the product comes in');
select is(t.state(t.id('paper_line')) || '/' || t.state(t.id('bulb_line')), 'received/received',
          'both lines leave the list');
select is((select count(distinct reception_id) from public.shopping_items
           where id in (t.id('paper_line'), t.id('bulb_line'))
             and reception_id = (select id from public.stock_receptions where expense_id = t.id('trip'))),
          1::bigint, 'tied to the reception of the purchase');
select is(t.count(format('select count(*) from public.cashbox_transactions where expense_id = %L', t.id('trip'))),
          1::bigint, 'paid once');
select is((t.purchase('[]'::jsonb, t.id('trip_op'))).id, t.id('trip'), 'sent twice, settled once');
select is(t.quantity(t.id('paper')), 20.000, 'and counted once');

-- A line settled or taken off stays as it is
select throws_ok($$ select t.tick(t.id('paper_line'), 'to_buy') $$, 'P0001',
                 'ALREADY_RECEIVED', 'a received line does not come back');
select throws_ok($$ select t.purchase(jsonb_build_array(jsonb_build_object('stock_item_id', t.id('paper'),
                     'quantity', '1', 'shopping_item_id', t.id('paper_line')))) $$, 'P0001',
                 'ALREADY_RECEIVED', 'nor is it received twice');
select is((t.tick(t.id('chlorine_line'), 'cancelled')).state, 'cancelled', 'taken off the list');
select throws_ok($$ select t.tick(t.id('chlorine_line'), 'to_buy') $$, 'P0001',
                 'ALREADY_VOIDED', 'and kept off');
select is(t.count(format('select count(*) from public.shopping_items where id = %L', t.id('chlorine_line'))),
          1::bigint, 'never deleted');
select t.save('chlorine_again', (t.add(jsonb_build_object('stock_item_id', t.id('chlorine')))).id);
select isnt(t.id('chlorine_again'), t.id('chlorine_line'), 'the product can be listed again');
select throws_ok($$ select t.purchase(jsonb_build_array(jsonb_build_object('stock_item_id', t.id('paper'),
                     'quantity', '1', 'shopping_item_id', t.id('chlorine_again')))) $$, 'P0001',
                 'NOT_FOUND', 'a line settles its own product only');
select throws_ok($$ select t.purchase(jsonb_build_array(jsonb_build_object('shopping_item_id', t.id('chlorine_again')))) $$,
                 'P0001', 'NOT_FOUND', 'a product line brings its product');
select is(t.state(t.id('chlorine_again')), 'to_buy', 'a refused purchase leaves the line open');

-- History: the list is told, its received lines go with the reception
select is(t.count(format($$select count(*) from public.activity_logs where entity_type = 'shopping_item'
                           and entity_id = %L and action = 'create'$$, t.id('paper_line'))), 1::bigint,
          'adding is told');
select is(t.count(format($$select count(*) from public.activity_logs where entity_type = 'shopping_item'
                           and entity_id = %L and new_values ->> 'state' = 'received'$$, t.id('paper_line'))),
          0::bigint, 'receiving is told by the reception');
select is(t.count(format($$select count(*) from public.activity_logs where entity_type = 'shopping_item'
                           and entity_id = %L and new_values ->> 'state' = 'cancelled'$$, t.id('chlorine_line'))),
          1::bigint, 'taking off is told');

-- Reading and writing stay within the villa
select t.login('stranger');
select is((select count(*) from public.shopping_items), 0::bigint, 'another villa sees nothing');
select throws_ok($$ select public.set_shopping_state(t.id('chlorine_again'), 'bought', 1) $$, 'P0001',
                 'NOT_FOUND', 'nor ticks a line of this one');
select throws_ok($$ select public.add_shopping_item(jsonb_build_object('property_id', t.id('villa'),
                     'label', 'x'), gen_random_uuid()) $$, 'P0001', 'NOT_A_MEMBER', 'nor adds to its list');
select throws_ok($$ insert into public.shopping_items (property_id, client_op_id, label, created_by, updated_by)
                     values (t.id('villa'), gen_random_uuid(), 'x', auth.uid(), auth.uid()) $$,
                 '42501', null, 'no direct write');

select * from finish();
rollback;
