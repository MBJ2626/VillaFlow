begin;
set local search_path = public, extensions;
select no_plan();

-- Hand computation
--   cash in       1500 + 800 + 120 + 600                                          = 3020.000
--   cash expenses 145.300 + 60 + 38.750 + 220 + 95.500 + 60 + 27.250 + 180
--                 + 95.500 + 60                                                   =  982.300
--   balance       3020 - 3.500 (adjustment) - 982.300 - 127.600 (reimbursement)   = 1906.600
--   advances      85 + 42.600 + 150 + 33.400 + 64 + 110.250                       =  485.250
--   remaining     485.250 - 127.600 - 100                                         =  257.650
--   owner_direct  312.480 + 96.220 + 59.900 + 250 + 59.900                        =  778.500
--   villa total   982.300 + 485.250 + 778.500                                     = 2246.050
create temp table villa as select id from properties where name = 'Villa Yasmine';
select is((select count(*)::int from expenses where property_id = (select id from villa))
        + (select count(*)::int from reimbursements where property_id = (select id from villa))
        + (select count(*)::int from cashbox_transactions where property_id = (select id from villa)
           and client_op_id is not null), 30, '30 operations');
select is((select balance from v_cashbox_balance where property_id = (select id from villa)), 1906.600, 'cash balance');
select is((select sum(amount) from v_advance_balances where property_id = (select id from villa)), 485.250, 'advanced');
select is((select sum(remaining) from v_advance_balances where property_id = (select id from villa)), 257.650, 'still due');
select is((select sum(total) from v_monthly_summary where property_id = (select id from villa)), 2246.050, 'villa expenses');
select is((select sum(total) from v_monthly_summary where property_id = (select id from villa)
           and funding_source = 'owner_direct'), 778.500, 'paid directly by the owner');

select * from finish();
rollback;
