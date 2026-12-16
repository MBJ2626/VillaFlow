begin;
\ir fixtures.psql
select no_plan();

select t.login('owner');
select t.cash('opening_balance', '100');
select t.save('a1', t.advance((t.expense('manager_personal', '60')).id));
select t.save('a2', t.advance((t.expense('manager_personal', '40')).id));

-- Scenarios 7 and 8
select t.save('r1', (t.reimburse('cashbox', '25.500', t.id('a1')::text, '25.500')).id);
select results_eq($$select reimbursed, remaining, status from v_advance_balances where advance_id = t.id('a1')$$,
  $$values (25.500::numeric(14,3), 34.500::numeric(14,3), 'partial')$$, 'partial reimbursement');
select is(t.balance(), 74.500, 'paid from cash: balance lowered');
select t.login('manager');
select t.save('r2', (t.reimburse('owner_direct', '74.500', t.id('a1')::text, '34.500', t.id('a2')::text, '40')).id);
select is(t.balance(), 74.500, 'paid by the owner: cash unchanged');
select is((select count(*)::int from v_advance_balances where property_id = t.id('villa') and status = 'settled'), 2, 'one reimbursement settles two advances');
select is((select coalesce(sum(total), 0) from v_monthly_summary where property_id = t.id('villa')), 100.000, 'reimbursements are not expenses');

-- Scenario 9 and allocation rules
select t.save('a3', t.advance((t.expense('manager_personal', '90')).id));
select throws_ok($$select t.reimburse('owner_direct', '90.001', t.id('a3')::text, '90.001')$$, 'P0001', 'ALLOCATION_EXCEEDS_REMAINING', 'more than the remaining amount refused');
select throws_ok($$select t.reimburse('owner_direct', '50', t.id('a3')::text, '40')$$, 'P0001', 'ALLOCATIONS_MISMATCH', 'allocations must add up');
select throws_ok($$select t.reimburse('owner_direct', '20', t.id('a3')::text, '10', t.id('a3')::text, '10')$$, 'P0001', 'ADVANCE_DUPLICATED', 'same advance twice refused');
select throws_ok($$select t.reimburse('owner_direct', '10', gen_random_uuid()::text, '10')$$, 'P0001', 'ADVANCE_INVALID', 'unknown advance refused');
select throws_ok($$select t.reimburse('cashbox', '80', t.id('a3')::text, '80')$$, 'P0001', 'INSUFFICIENT_CASH', 'cash reimbursement above the balance refused');
select throws_ok($$select create_reimbursement(jsonb_build_object('property_id', t.id('villa'), 'payment_source', 'cashbox',
  'amount', '5', 'payment_date', '2026-11-20'), '[]', gen_random_uuid())$$, 'P0001', 'ALLOCATIONS_REQUIRED', 'allocation required');
select is((select count(*)::int from reimbursements), 2, 'refused reimbursements leave nothing behind');

-- An advance of another villa
select t.login('stranger');
select throws_ok($$select create_reimbursement(jsonb_build_object('property_id', t.id('other_villa'), 'payment_source', 'owner_direct',
  'amount', '5', 'payment_date', '2026-11-20'), jsonb_build_array(jsonb_build_object('advance_id', t.id('a3'), 'amount', '5')), gen_random_uuid())$$,
  'P0001', 'ADVANCE_INVALID', 'advance of another villa refused');

-- Scenario 12
select t.login('owner');
prepare twice as select (create_reimbursement(jsonb_build_object('property_id', t.id('villa'), 'payment_source', 'cashbox',
  'amount', '5', 'payment_date', '2026-11-20'), jsonb_build_array(jsonb_build_object('advance_id', t.id('a3'), 'amount', '5')),
  '00000000-0000-4000-8000-00000000000c')).amount;
select lives_ok('execute twice', 'first send');
select lives_ok('execute twice', 'second send accepted');
select is(t.balance(), 69.500, 'cash debited once');
select is((select remaining from v_advance_balances where advance_id = t.id('a3')), 85.000, 'allocated once');

-- Update
select is((update_reimbursement(t.id('r1'), '{"payment_date": "2026-11-25"}', 1)).version, 2, 'date updated');
select is((select transaction_date from cashbox_transactions where reimbursement_id = t.id('r1')), '2026-11-25'::date, 'cash outflow follows');
select throws_ok($$select update_reimbursement(t.id('r1'), '{"note": "x"}', 1)$$, 'P0001', 'VERSION_CONFLICT', 'stale version refused');
select throws_ok($$select update_reimbursement(t.id('r1'), '{"amount": "1"}', 2)$$, 'P0001', 'FIELD_NOT_EDITABLE', 'amount is not editable');

-- Scenario 11
select void_reimbursement(t.id('r1'), 'Erreur');
select is(t.balance(), 95.000, 'void gives the cash back once');
select is((select remaining from v_advance_balances where advance_id = t.id('a1')), 25.500, 'the advance is due again');
select void_reimbursement(t.id('r2'), 'Erreur');
select is(t.balance(), 95.000, 'owner_direct void leaves cash unchanged');
select is((select status from v_advance_balances where advance_id = t.id('a2')), 'open', 'advance open again');
select throws_ok($$select void_reimbursement(t.id('r1'), 'x')$$, 'P0001', 'ALREADY_VOIDED', 'cannot void twice');
select lives_ok($$select void_expense((select expense_id from personal_advances where id = t.id('a2')), 'x')$$, 'expense can be voided once its reimbursements are');

select * from finish();
rollback;
