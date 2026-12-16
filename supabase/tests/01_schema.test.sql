begin;
\ir fixtures.psql
select no_plan();

-- Spec 4.2: positive amounts, direction carried by the type
prepare raw_cash(text, text, numeric, text) as
  insert into cashbox_transactions (property_id, type, direction, amount, transaction_date, note, created_by)
  values (t.id('villa'), $1, $2, $3, '2026-11-01', $4, t.id('owner'));
select throws_ok($$execute raw_cash('top_up', 'in', 0, null)$$, '23514', null, 'zero amount refused');
select throws_ok($$execute raw_cash('top_up', 'in', -5, null)$$, '23514', null, 'negative amount refused');
select throws_ok($$execute raw_cash('top_up', 'in', 'NaN', null)$$, '23514', null, 'NaN refused');
select throws_ok($$execute raw_cash('top_up', 'out', 5, null)$$, '23514', null, 'top_up cannot go out');
select throws_ok($$execute raw_cash('adjustment', 'in', 5, ' ')$$, '23514', null, 'adjustment needs a note');
select throws_ok($$execute raw_cash('other_income', 'in', 5, null)$$, '23514', null, 'other_income needs a note');
select throws_ok($$execute raw_cash('expense', 'out', 5, null)$$, '23514', null, 'expense outflow needs its expense');
select throws_ok($$execute raw_cash('reimbursement', 'out', 5, null)$$, '23514', null, 'reimbursement outflow needs its reimbursement');
select lives_ok($$execute raw_cash('opening_balance', 'in', 5, null)$$, 'first opening balance');
select throws_ok($$execute raw_cash('opening_balance', 'in', 5, null)$$, '23505', null, 'single opening balance per villa');

select col_type_is('public', 'expenses', 'amount', 'numeric(12,3)', 'amounts are numeric(12,3)');
select is((select count(*)::int from pg_attribute a join pg_class c on c.oid = a.attrelid
           where c.relnamespace = 'public'::regnamespace and c.relkind in ('r', 'v')
             and a.atttypid in ('float4'::regtype, 'float8'::regtype)), 0, 'no float column');
select throws_ok($$insert into attachments (property_id, storage_path, file_name, mime_type, file_size, uploaded_by)
  values (t.id('villa'), t.id('villa') || '/a.jpg', 'a.jpg', 'image/jpeg', 10, t.id('owner'))$$,
  '23514', null, 'attachment needs exactly one parent');
select throws_ok($$insert into property_members (property_id, user_id, role)
  values (t.id('villa'), t.id('newcomer'), 'manager')$$, '23505', null, 'one active manager per villa');
select is((select count(*)::int from categories where property_id = t.id('villa')), 11, '11 initial categories');

select * from finish();
rollback;
