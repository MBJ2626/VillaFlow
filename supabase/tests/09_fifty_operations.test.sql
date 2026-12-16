begin;
set local search_path = public, extensions;
select no_plan();

-- Hand computation over the operations of seed_fifty_operations.sql (numbers in brackets)
--   cash in        2000 [1] + 500.500 [2] + 75.250 [3] + 4.005 [5] + 300 [6]        = 2879.755
--   adjustments    12.345 [4] + 1.001 [49]                                          =   13.346
--   cash expenses  120.750 [9] + 64 [10] + 18.333 [11] + 230.400 [12, 19] + 33.334 [13]
--                  + 33.333 [14] + 90.125 [16, 20] + 9.990 [17] + 210 [18] + 22 [45, 46] = 832.265
--   cash paid back 142.500 [37] + 60.333 [39] + 30.250 [44]                         =  233.083
--   balance        2879.755 - 13.346 - 832.265 - 233.083                            = 1801.061
--   advanced       95 + 47.500 + 180.250 + 33.333 + 260 + 12.017 + 80.500 [22-29]   =  708.600
--   reimbursed     233.083 + 200 [42]                                               =  433.083
--   remaining      123 Parasol + 60 Pompe + 12.017 Joint + 80.500 Peinture          =  275.517
--   Without effect: [7] cancelled by [8], [15] by [21], [30] by [31], [33] by [36],
--   [40] by [41], [38] by [43]; [47] moved to owner_direct by [48].
create temp table villa as select id from properties where name = 'Villa Contrôle';
select is((select count(*)::int from activity_logs where property_id = (select id from villa)
           and entity_type in ('expense', 'cashbox_transaction', 'reimbursement')
           and action in ('create', 'update', 'void')), 50, '50 operations');
select is((select balance from v_cashbox_balance where property_id = (select id from villa)), 1801.061, 'cash balance');
select is((select sum(amount) from v_advance_balances where property_id = (select id from villa)), 708.600, 'advanced');
select is((select sum(reimbursed) from v_advance_balances where property_id = (select id from villa)), 433.083, 'reimbursed');
select is((select sum(remaining) from v_advance_balances where property_id = (select id from villa)), 275.517, 'still due');
select results_eq(
  $$select e.title, b.remaining::numeric from v_advance_balances b join expenses e on e.id = b.expense_id
    where b.property_id = (select id from villa) and b.remaining > 0 order by e.expense_date$$,
  $$values ('Parasol', 123.000), ('Pompe', 60.000), ('Joint', 12.017), ('Peinture', 80.500)$$,
  'still due, advance by advance');

select * from finish();
rollback;
