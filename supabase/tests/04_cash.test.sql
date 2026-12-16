begin;
\ir fixtures.psql
select no_plan();

-- Scenario 2: both members record movements
select t.login('owner');
select lives_ok($$select t.cash('opening_balance', '100.500')$$, 'owner records the opening balance');
select throws_ok($$select t.cash('opening_balance', '1')$$, 'P0001', 'OPENING_BALANCE_EXISTS', 'only one opening balance');
select t.login('manager');
select t.save('top_up', (t.cash('top_up', '50')).id);
select t.save('income', (t.cash('other_income', '10.125')).id);
select is(t.balance(), 160.625, 'balance is the sum of inflows');
select t.save('adjust', (t.cash('adjustment', '0.625', 'out')).id);
select is(t.balance(), 160.000, 'adjustment out lowers the balance');
select throws_ok($$select t.cash('adjustment', '160.001', 'out')$$, 'P0001', 'INSUFFICIENT_CASH', 'never negative');
select throws_ok($$select t.cash('adjustment', '1')$$, 'P0001', 'DIRECTION_INVALID', 'adjustment needs a direction');
select throws_ok($$select t.cash('expense', '1')$$, 'P0001', 'TYPE_INVALID', 'generated types cannot be entered by hand');
select throws_ok($$select create_cash_movement(jsonb_build_object('property_id', t.id('villa'), 'type', 'other_income',
  'amount', '1', 'transaction_date', '2026-11-01'), gen_random_uuid())$$, 'P0001', 'REASON_REQUIRED', 'reason required');
select throws_ok(format('select t.cash(''top_up'', %L)', v), 'P0001', 'AMOUNT_INVALID', 'amount refused: ' || coalesce(v, 'null'))
from unnest(array['0', '-1', 'NaN', '1.0005', 'abc', '1000000000', null]) v;

-- Idempotence
select is((t.cash('top_up', '5', null, '00000000-0000-4000-8000-00000000000a')).id,
          (t.cash('top_up', '5', null, '00000000-0000-4000-8000-00000000000a')).id, 'same client_op_id, same movement');
select is(t.balance(), 165.000, 'counted once');

-- Update: descriptive fields, optimistic lock
select is((update_cash_movement(t.id('income'), '{"note": "Vente"}', 1)).version, 2, 'note updated, version moves');
select throws_ok($$select update_cash_movement(t.id('income'), '{"note": "x"}', 1)$$, 'P0001', 'VERSION_CONFLICT', 'stale version refused');
select throws_ok($$select update_cash_movement(t.id('income'), '{"amount": "5"}', 2)$$, 'P0001', 'FIELD_NOT_EDITABLE', 'amount is not editable');

-- Void
select throws_ok($$select void_cash_movement(t.id('income'), ' ')$$, 'P0001', 'REASON_REQUIRED', 'void needs a reason');
select is((void_cash_movement(t.id('income'), 'Erreur')).status, 'voided', 'movement voided');
select is(t.balance(), 154.875, 'excluded from the balance');
select throws_ok($$select void_cash_movement(t.id('income'), 'Erreur')$$, 'P0001', 'ALREADY_VOIDED', 'cannot void twice');
select t.save('expense', (t.expense('cashbox', '150')).id);
select throws_ok($$select void_cash_movement(t.id('top_up'), 'Erreur')$$, 'P0001', 'INSUFFICIENT_CASH', 'void refused if cash would go negative');
select throws_ok($$select void_cash_movement((select id from cashbox_transactions where expense_id = t.id('expense')), 'x')$$,
  'P0001', 'GENERATED_MOVEMENT', 'a generated outflow is voided through its expense');
select is((select is_low from v_cashbox_balance where property_id = t.id('villa')), true, 'low cash flag');

select * from finish();
rollback;
