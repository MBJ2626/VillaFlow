begin;
\ir fixtures.psql
select no_plan();

select t.login('owner');
select t.cash('opening_balance', '200');

-- Scenarios 2, 3, 4
select t.save('e1', (t.expense('cashbox', '50.250')).id);
select is(t.balance(), 149.750, 'cashbox expense lowers the balance by the exact amount');
select throws_ok($$select t.expense('cashbox', '149.751')$$, 'P0001', 'INSUFFICIENT_CASH', 'refused above the balance');
select is((select count(*)::int from expenses), 1, 'refused expense leaves nothing behind');
select lives_ok($$select void_expense((t.expense('cashbox', '149.750')).id, 'Test')$$, 'cash may reach exactly zero');

-- Scenario 5, entered by the owner on behalf of the manager
select t.save('e2', (t.expense('manager_personal', '80')).id);
select is(t.balance(), 149.750, 'personal expense leaves cash unchanged');
select results_eq($$select manager_user_id, amount, remaining, status from v_advance_balances where expense_id = t.id('e2')$$,
  $$values (t.id('manager'), 80.000::numeric(12,3), 80.000::numeric(14,3), 'open')$$, 'advance opened in the manager''s name');

-- Scenario 6
select t.login('manager');
select t.save('e3', (t.expense('owner_direct', '500')).id);
select is(t.balance(), 149.750, 'owner_direct leaves cash unchanged');
select is(t.advance(t.id('e3')), null, 'owner_direct creates no advance');
select is((select sum(total) from v_monthly_summary where property_id = t.id('villa') and month = '2026-11-01'),
  630.250, 'each expense counted once, voided ones excluded');

-- Input checks
select throws_ok($$select t.expense('owner_direct', '1.2345')$$, 'P0001', 'AMOUNT_INVALID', 'four decimals refused');
select throws_ok($$select t.expense('bank', '1')$$, 'P0001', 'FUNDING_SOURCE_INVALID', 'unknown source');
select throws_ok($$select update_expense(t.id('e3'), jsonb_build_object('category_id', t.id('other_category')), 1)$$,
  'P0001', 'CATEGORY_INVALID', 'category of another villa refused');
select throws_ok($$select update_expense(t.id('e3'), '{"created_by": "x"}', 1)$$, 'P0001', 'FIELD_NOT_EDITABLE', 'author is not editable');

-- Scenario 12
select is((t.expense('cashbox', '10', '00000000-0000-4000-8000-00000000000b')).id,
          (t.expense('cashbox', '10', '00000000-0000-4000-8000-00000000000b')).id, 'same client_op_id, same expense');
select is(t.balance(), 139.750, 'cash debited once');

-- Scenario 13 and 4.5 amounts
select is((update_expense(t.id('e1'), '{"amount": "60", "expense_date": "2026-11-12"}', 1)).version, 2, 'version moves');
select is(t.balance(), 130.000, 'linked outflow follows the amount');
select is((select transaction_date from cashbox_transactions where expense_id = t.id('e1')), '2026-11-12'::date, 'and the date');
select throws_ok($$select update_expense(t.id('e1'), '{"title": "x"}', 1)$$, 'P0001', 'VERSION_CONFLICT', 'stale version refused');
select throws_ok($$select update_expense(t.id('e1'), '{"amount": "190.001"}', 2)$$, 'P0001', 'INSUFFICIENT_CASH', 'increase above the balance refused');
select lives_ok($$select update_expense(t.id('e3'), '{"amount": "9000"}', 1)$$, 'owner_direct amount is free');
select is((update_expense(t.id('e2'), '{"amount": "70"}', 1)).amount, 70.000, 'personal amount editable');
select is((select remaining from v_advance_balances where expense_id = t.id('e2')), 70.000, 'advance follows');

-- Change of source and back
select update_expense(t.id('e1'), '{"funding_source": "manager_personal"}', 2);
select is(t.balance(), 190.000, 'cash given back');
select is((select remaining from v_advance_balances where expense_id = t.id('e1')), 60.000, 'advance created');
select update_expense(t.id('e1'), '{"funding_source": "cashbox", "amount": "65"}', 3);
select is(t.balance(), 125.000, 'cash debited again with the new amount');
select is((select count(*)::int from v_advance_balances where expense_id = t.id('e1')), 0, 'advance closed');
select update_expense(t.id('e1'), '{"amount": "55"}', 4);
select is(t.balance(), 135.000, 'only the live outflow follows later changes');
select update_expense(t.id('e1'), '{"funding_source": "manager_personal"}', 5);
select is((select remaining from v_advance_balances where expense_id = t.id('e1')), 55.000, 'advance reopened');

-- Scenarios 10 and 11
select t.reimburse('owner_direct', '20', t.advance(t.id('e2'))::text, '20');
select throws_ok($$select update_expense(t.id('e2'), '{"funding_source": "cashbox"}', 2)$$, 'P0001', 'ADVANCE_ALREADY_REIMBURSED', 'source locked once reimbursed');
select throws_ok($$select void_expense(t.id('e2'), 'x')$$, 'P0001', 'ADVANCE_ALREADY_REIMBURSED', 'void refused once reimbursed');
select throws_ok($$select update_expense(t.id('e2'), '{"amount": "19.999"}', 2)$$, 'P0001', 'AMOUNT_BELOW_REIMBURSED', 'amount cannot drop below the reimbursed part');
select lives_ok($$select update_expense(t.id('e2'), '{"amount": "20"}', 2)$$, 'amount can drop to the reimbursed part');
select is((select status from v_advance_balances where expense_id = t.id('e2')), 'settled', 'advance then settled');

select t.save('e4', (t.expense('cashbox', '30')).id);
select is(t.balance(), 160.000, 'before void');
select void_expense(t.id('e4'), 'Saisie en double');
select is(t.balance(), 190.000, 'void gives the cash back once');
select results_eq($$select type, direction, amount, status from cashbox_transactions where expense_id = t.id('e4') order by direction desc$$,
  $$values ('expense', 'out', 30.000::numeric(12,3), 'active'), ('adjustment', 'in', 30.000::numeric(12,3), 'active')$$, 'original outflow and counter-entry both visible');
select throws_ok($$select update_expense(t.id('e4'), '{"title": "x"}', 2)$$, 'P0001', 'ALREADY_VOIDED', 'a voided expense is frozen');
select void_expense(t.id('e1'), 'Erreur');
select is((select count(*)::int from v_advance_balances where expense_id = t.id('e1')), 0, 'voided expense closes its advance');

-- Neutral history
select results_eq($$select action, reason, actor_id from activity_logs where entity_id = t.id('e4') order by action$$,
  $$values ('create', null, t.id('manager')), ('void', 'Saisie en double', t.id('manager'))$$, 'create and void logged');
select is((select (old_values ->> 'amount') || ' > ' || (new_values ->> 'amount') from activity_logs
           where entity_id = t.id('e3') and action = 'update'), '500.000 > 9000.000', 'before and after values');
select is((select count(*)::int from activity_logs where entity_type = 'cashbox_transaction'), 1, 'generated entries are not logged');

-- No manager
select t.login('owner');
select remove_member(t.id('villa'), t.id('manager'));
select throws_ok($$select t.expense('manager_personal', '5')$$, 'P0001', 'NO_ACTIVE_MANAGER', 'personal expense needs a manager');

select * from finish();
rollback;
