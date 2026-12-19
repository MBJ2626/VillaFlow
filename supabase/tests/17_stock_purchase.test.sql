-- Stock module, lot 4: a purchase received into the stock is paid once, in its expense.
begin;
\ir fixtures.psql
select no_plan();

create function t.quantity(p_item uuid) returns numeric language sql stable security definer as $$
  select quantity from public.v_stock_levels where stock_item_id = p_item $$;
create function t.count(p_sql text) returns bigint language plpgsql stable security definer as $$
declare v bigint; begin execute p_sql into v; return v; end $$;
create function t.lines(variadic p_parts text[]) returns jsonb language sql as $$
  select jsonb_agg(jsonb_build_object('stock_item_id', p_parts[i], 'quantity', p_parts[i + 1]))
  from generate_series(1, array_length(p_parts, 1), 2) i $$;
create function t.purchase(p_source text, p_amount text, p_lines jsonb, p_op uuid default gen_random_uuid())
returns public.expenses language sql as $$
  select * from public.create_stock_purchase(jsonb_build_object(
    'property_id', t.id('villa'), 'category_id', t.id('category'), 'title', 'Courses',
    'amount', p_amount, 'expense_date', current_date::text, 'funding_source', p_source), p_lines, p_op) $$;
create function t.receive(p_expense uuid, p_lines jsonb, p_op uuid default gen_random_uuid(),
                          p_date date default current_date)
returns public.stock_receptions language sql as $$
  select * from public.receive_stock_purchase(p_expense,
    jsonb_build_object('reception_date', p_date::text, 'lines', p_lines), p_op) $$;
grant execute on all functions in schema t to public;

select t.login('owner');
select t.cash('top_up', '500');
select t.save('hygiene', (select id from public.stock_categories
                          where property_id = t.id('villa') order by sort_order limit 1));
select t.save('paper', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('hygiene'), 'name', 'Papier toilette', 'unit', 'roll', 'quantity', '2'),
  gen_random_uuid())).id);
select t.save('soap', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('hygiene'), 'name', 'Savon', 'unit', 'bottle', 'quantity', '0'),
  gen_random_uuid())).id);
select t.save('chlorine', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('hygiene'), 'name', 'Chlore', 'unit', 'kg', 'quantity', '0'),
  gen_random_uuid())).id);

-- A ticket with several products: one expense, one cash outflow, one entry per product
select t.login('manager');
select t.save('ticket_op', gen_random_uuid());
select t.save('ticket', (t.purchase('cashbox', '84.500',
  t.lines(t.id('paper')::text, '12', t.id('soap')::text, '3', t.id('chlorine')::text, '2.5'),
  t.id('ticket_op'))).id);
select is(t.count(format('select count(*) from public.expenses where id = %L', t.id('ticket'))), 1::bigint,
          'one expense for the whole ticket');
select is(t.count(format('select count(*) from public.cashbox_transactions where expense_id = %L', t.id('ticket'))),
          1::bigint, 'the cashbox pays it once');
select is(t.balance(), 415.500, 'by the ticket total, never split nor repeated');
select is(t.count(format('select count(*) from public.stock_movements where expense_id = %L', t.id('ticket'))),
          3::bigint, 'one entry per product');
select is(t.quantity(t.id('paper')), 14.000, 'each product receives its quantity');
select is(t.quantity(t.id('chlorine')), 2.500, 'decimals in kilos');
select is((select reason || '/' || kind || '/' || coalesce(client_op_id::text, 'none')
           from public.stock_movements where expense_id = t.id('ticket') and stock_item_id = t.id('soap')),
          'purchase/in/none', 'an entry of purchase, keyed by its reception');
select is(t.count(format('select count(*) from public.stock_receptions where client_op_id = %L and expense_id = %L',
                         t.id('ticket_op'), t.id('ticket'))), 1::bigint, 'one reception tied to the expense');

-- Sent again after a lost answer: nothing more
select is((t.purchase('cashbox', '84.500', t.lines(t.id('paper')::text, '12'), t.id('ticket_op'))).id,
          t.id('ticket'), 'sent twice, the same expense comes back');
select is(t.balance(), 415.500, 'the cashbox paid once');
select is(t.quantity(t.id('paper')), 14.000, 'the stock received once');
select is((t.expense('cashbox', '10', t.id('ticket_op'))).id, t.id('ticket'),
          'the key of a purchase gives back its expense');
select is(t.balance(), 415.500, 'and pays nothing more');

-- Who paid
select t.save('advanced', (t.purchase('manager_personal', '30', t.lines(t.id('soap')::text, '1'))).id);
select is(t.count(format('select count(*) from public.personal_advances where expense_id = %L', t.id('advanced'))),
          1::bigint, 'paid by the manager: one advance');
select is(t.balance(), 415.500, 'and the cashbox does not move');
select t.save('direct', (t.purchase('owner_direct', '20', t.lines(t.id('soap')::text, '1'))).id);
select is(t.count(format('select count(*) from public.cashbox_transactions where expense_id = %L', t.id('direct')))
          + t.count(format('select count(*) from public.personal_advances where expense_id = %L', t.id('direct'))),
          0::bigint, 'paid by the owner directly: neither cash nor advance');
select is(t.quantity(t.id('soap')), 5.000, 'all three bring their products');

-- Nothing is kept when a part fails
select set_config('t.expenses', t.count('select count(*) from public.expenses')::text, false);
select throws_ok($$ select t.purchase('cashbox', '1000', t.lines(t.id('paper')::text, '1')) $$, 'P0001',
                 'INSUFFICIENT_CASH', 'a purchase the cashbox cannot pay is refused');
select throws_ok($$ select t.purchase('cashbox', '10', '[]'::jsonb) $$, 'P0001',
                 'LINES_REQUIRED', 'a purchase brings at least one product');
select throws_ok($$ select t.purchase('cashbox', '10', t.lines(t.id('paper')::text, '1', t.id('paper')::text, '2')) $$,
                 'P0001', 'ITEM_REPEATED', 'each product once');
select throws_ok($$ select t.purchase('cashbox', '10', t.lines(t.id('paper')::text, '1.5')) $$, 'P0001',
                 'QUANTITY_INVALID', 'whole rolls only');
select throws_ok($$ select t.purchase('cashbox', '10', t.lines(t.id('paper')::text, '0')) $$, 'P0001',
                 'QUANTITY_INVALID', 'something is received');
select is(t.count('select count(*) from public.expenses')::text, current_setting('t.expenses'),
          'a refused purchase leaves no expense behind');
select is(t.balance(), 415.500, 'nor any cash outflow');

-- Products bought with an expense already entered
select t.save('earlier', (t.expense('cashbox', '40')).id);
select set_config('t.money', t.count('select count(*) from public.expenses')
  || '/' || t.count('select count(*) from public.cashbox_transactions')
  || '/' || t.count('select count(*) from public.personal_advances'), false);
select t.save('late_op', gen_random_uuid());
select t.save('late', (t.receive(t.id('earlier'), t.lines(t.id('paper')::text, '6'), t.id('late_op'))).id);
select is(t.quantity(t.id('paper')), 20.000, 'the products come in');
select is((t.receive(t.id('earlier'), t.lines(t.id('paper')::text, '6'), t.id('late_op'))).id, t.id('late'),
          'sent twice, received once');
select is(t.quantity(t.id('paper')), 20.000, 'and counted once');
select is(t.count('select count(*) from public.expenses')
  || '/' || t.count('select count(*) from public.cashbox_transactions')
  || '/' || t.count('select count(*) from public.personal_advances'), current_setting('t.money'),
          'no new expense, cash outflow or advance');
select throws_ok($$ select t.receive(t.id('earlier'), t.lines(t.id('paper')::text, '1'), p_date => (now() at time zone 'Africa/Tunis')::date + 1) $$,
                 'P0001', 'DATE_IN_FUTURE', 'never received ahead');
select throws_ok(format($$ select t.receive(%L, t.lines(t.id('soap')::text, '1'), %L) $$, t.id('ticket'), t.id('late_op')),
                 'P0001', 'CLIENT_OP_ID_CONFLICT', 'a key belongs to one expense');

-- Limits
select public.void_expense(t.id('earlier'), 'Doublon');
select throws_ok($$ select t.receive(t.id('earlier'), t.lines(t.id('paper')::text, '1')) $$, 'P0001',
                 'ALREADY_VOIDED', 'nothing is received with a cancelled expense');
select is(t.quantity(t.id('paper')), 14.000, 'cancelling a purchase takes its products out of the stock');
select is((select reason || '/' || direction || '/' || quantity::text || '/' || coalesce(comment, '')
           from public.stock_movements where expense_id = t.id('earlier') and reverses_id is not null),
          'reversal/out/6.000/Doublon', 'by a reversal of each entry, with the reason of the cancellation');
select is(t.count(format('select count(*) from public.stock_movements where expense_id = %L', t.id('earlier'))),
          2::bigint, 'the entry stays, next to its reversal');
select is(t.count(format($$select count(*) from public.activity_logs where entity_type = 'stock_movement'
                            and entity_id = (select id from public.stock_movements
                                             where expense_id = %L and reverses_id is not null)$$,
                         t.id('earlier'))), 1::bigint, 'the reversal enters the history');

-- Products already used: the purchase stays as it is
select t.save('used', (t.purchase('cashbox', '9', t.lines(t.id('soap')::text, '4'))).id);
select public.record_stock_movement(jsonb_build_object('stock_item_id', t.id('soap'), 'kind', 'out',
  'reason', 'consumption', 'quantity', '8', 'movement_date', current_date::text), gen_random_uuid());
select set_config('t.before_used', t.balance()::text, false);
select throws_ok($$ select public.void_expense(t.id('used'), 'Erreur') $$, 'P0001',
                 'PURCHASE_STOCK_USED', 'a purchase whose products were used is not cancelled');
select is((select status from public.expenses where id = t.id('used')), 'active', 'the expense stays');
select is(t.balance()::text, current_setting('t.before_used'), 'and so does its cash outflow');
select is(t.quantity(t.id('soap')), 1.000, 'and the stock');
select t.login('owner');
select (public.archive_stock_item(t.id('chlorine'), (select version from public.stock_items where id = t.id('chlorine')))).status;
select throws_ok($$ select t.receive(t.id('ticket'), t.lines(t.id('chlorine')::text, '1')) $$, 'P0001',
                 'ALREADY_ARCHIVED', 'an archived product receives nothing');
select throws_ok($$ select public.reverse_stock_movement((select id from public.stock_movements
                     where expense_id = t.id('ticket') and stock_item_id = t.id('paper')), 'Erreur', gen_random_uuid()) $$,
                 'P0001', 'GENERATED_MOVEMENT', 'an entry of a purchase is not undone on its own');
select throws_ok($$ select public.record_stock_movement(jsonb_build_object('stock_item_id', t.id('paper'),
                     'kind', 'in', 'reason', 'purchase', 'quantity', '1', 'movement_date', current_date::text),
                     gen_random_uuid()) $$,
                 'P0001', 'REASON_INVALID', 'a purchase never enters without its expense');

-- Another villa
select t.login('stranger');
select throws_ok($$ select t.receive(t.id('ticket'), t.lines(t.id('paper')::text, '1')) $$, 'P0001',
                 'NOT_FOUND', 'the expense of another villa is unknown');
select throws_ok($$ select public.create_stock_purchase(jsonb_build_object(
                     'property_id', t.id('other_villa'), 'category_id', t.id('other_category'), 'title', 'X',
                     'amount', '1', 'expense_date', current_date::text, 'funding_source', 'owner_direct'),
                     t.lines(t.id('paper')::text, '1'), gen_random_uuid()) $$,
                 'P0001', 'NOT_FOUND', 'and so is its product');

-- History: the reception tells its entries, the expense tells the money
select is(t.count(format($$select count(*) from public.activity_logs where entity_type = 'stock_reception'
                            and entity_id = (select id from public.stock_receptions where client_op_id = %L)$$,
                         t.id('ticket_op'))), 1::bigint, 'the reception enters the history');
select is(t.count(format($$select count(*) from public.activity_logs l join public.stock_movements m on m.id = l.entity_id
                            where m.expense_id = %L$$, t.id('ticket'))), 0::bigint,
          'its entries are not told a second time');
select is(t.count($$select count(*) from public.stock_movements m where m.reception_id is not null and m.expense_id is null$$),
          0::bigint, 'every entry of a reception names its expense');

select * from finish();
rollback;
