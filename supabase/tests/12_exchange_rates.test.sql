begin;
\ir fixtures.psql
select no_plan();

delete from exchange_rates;
delete from private.rate_request;
delete from net.http_request_queue;
insert into private.rate_source (url) values ('http://rates.invalid/?quotes=TND')
on conflict (only_one) do update set url = excluded.url;

-- What the source answers to the request in progress
create function t.answer(p_content text, p_status int default 200) returns void language plpgsql as $$
declare v_id bigint;
begin
  perform private.request_exchange_rates();
  select request_id into strict v_id from private.rate_request;
  insert into net._http_response (id, status_code, content) values (v_id, p_status, p_content);
  perform private.store_exchange_rates();
end $$;
create function t.rate(p_table text, p_id uuid) returns numeric language plpgsql as $$
declare v numeric;
begin
  execute format('select eur_rate from public.%I where id = $1', p_table) into v using p_id;
  return v;
end $$;
create function t.dated_expense(p_source text, p_date text) returns uuid language sql as $$
  select (public.create_expense(jsonb_build_object(
    'property_id', t.id('villa'), 'category_id', t.id('category'), 'title', 'Test',
    'amount', '10', 'expense_date', p_date, 'funding_source', p_source), gen_random_uuid())).id
$$;
grant execute on all functions in schema t to public;

-- No rate known: operations are saved all the same
select t.login('manager');
select t.save('top_up', (t.cash('top_up', '1000')).id);
select t.save('before', (t.expense('cashbox', '100')).id);
select t.logout();
select is(t.rate('expenses', t.id('before')), null, 'no rate yet');
create temp table untouched as
  select version, updated_at, (select count(*) from activity_logs) as logs,
         (select count(*) from notifications) as told
  from expenses where id = t.id('before');

-- The request
select private.request_exchange_rates();
select is((select count(*)::int from net.http_request_queue), 1, 'one request');
select matches((select url from net.http_request_queue), '&from=\d{4}-\d\d-\d\d$', 'the first one asks for a year');

-- Answers that cannot be trusted
select t.answer('not json');
select t.answer('{"error": "down"}');
select t.answer('[{"date": "2026-11-02", "base": "EUR", "quote": "TND", "rate": 3.4}]', 500);
select t.answer('[{"date": "2026-11-02", "base": "USD", "quote": "TND", "rate": 2.9},
                  {"date": "2026-11-02", "base": "EUR", "quote": "TND", "rate": 0},
                  {"date": "2026-11-02", "base": "EUR", "quote": "TND", "rate": 3400},
                  {"date": "2026-11-02", "base": "EUR", "quote": "TND"}]');
select is((select count(*)::int from exchange_rates), 0, 'nothing doubtful is kept');

select t.answer('[{"date": "2026-11-02", "base": "EUR", "quote": "TND", "rate": 3.4},
                  {"date": "2026-11-10", "base": "EUR", "quote": "TND", "rate": 3.35}]');
select is((select count(*)::int from exchange_rates), 2, 'rates are kept');
select is((select count(*)::int from private.rate_request), 0, 'an answer is read once');

-- Operations entered before the first rate receive theirs, without any trace
select is(t.rate('expenses', t.id('before')), 3.35, 'rate of the day of the expense');
select is(t.rate('cashbox_transactions', t.id('top_up')), 3.4, 'before the first rate: the first one');
select is((select (version, updated_at, (select count(*) from activity_logs),
                   (select count(*) from notifications))::text
           from expenses where id = t.id('before')),
  (select u::text from untouched u), 'neither version, history nor notification');

-- Frozen
select t.login('manager');
select t.save('sunday', t.dated_expense('cashbox', '2026-11-08'));
select t.save('future', t.dated_expense('manager_personal', '2026-11-25'));
select t.save('paid_back', (t.reimburse('cashbox', '4', t.advance(t.id('future'))::text, '4')).id);
select t.logout();
select is(t.rate('expenses', t.id('sunday')), 3.4, 'the last one published that day');
select is(t.rate('reimbursements', t.id('paid_back')), 3.35, 'a reimbursement has its own');
select t.answer('[{"date": "2026-11-05", "base": "EUR", "quote": "TND", "rate": 3.3},
                  {"date": "2026-11-10", "base": "EUR", "quote": "TND", "rate": 9},
                  {"date": "2026-11-20", "base": "EUR", "quote": "TND", "rate": 3.5}]');
select is((select rate from exchange_rates where rate_date = '2026-11-10'), 3.35, 'a known rate never changes');
select is(t.rate('expenses', t.id('sunday')), 3.4, 'nor does a converted expense');
select is(t.rate('expenses', t.id('future')), 3.35, 'even when a closer rate arrives');

-- A cash movement follows its operation, a counter-entry the movement it cancels
create function t.cash_rates(p_expense uuid) returns text language sql security definer as $$
  select string_agg(eur_rate::float4::text, ',' order by created_at, reverses_id nulls first)
  from public.cashbox_transactions where expense_id = p_expense $$;
select is(t.cash_rates(t.id('sunday')), '3.4', 'same rate as its expense');
select t.login('manager');
select update_expense(t.id('sunday'), '{"amount": "12", "title": "Corrigée"}', 1);
select t.logout();
select is(t.rate('expenses', t.id('sunday')), 3.4, 'a new amount keeps the rate');
select t.login('manager');
select update_expense(t.id('sunday'), '{"expense_date": "2026-11-21"}', 2);
select t.logout();
select is(t.rate('expenses', t.id('sunday')), 3.5, 'a new date changes it');
select is(t.cash_rates(t.id('sunday')), '3.5', 'for its movement too');
select is((select new_values from activity_logs where entity_id = t.id('sunday')
           and action = 'update' and new_values ? 'expense_date'),
  '{"expense_date": "2026-11-21"}', 'the history does not mention it');
select t.login('manager');
select void_expense(t.id('sunday'), 'Doublon');
select t.logout();
select is(t.cash_rates(t.id('sunday')), '3.5,3.5', 'entry and counter-entry cancel each other out');

-- Asking again
delete from net.http_request_queue;
select private.request_exchange_rates();
select matches((select url from net.http_request_queue), '&from=2026-11-20$', 'then only what is missing');
delete from net.http_request_queue;
delete from private.rate_source;
select private.request_exchange_rates();
select is((select count(*)::int from net.http_request_queue), 0, 'no source, no call');

-- Access
select t.login('stranger');
select is((select count(*)::int from exchange_rates), 4, 'every account reads the rates');
select throws_ok($$insert into exchange_rates (rate_date, rate) values ('2026-12-01', 3)$$, '42501', null,
  'nobody writes them');
select throws_ok($$update exchange_rates set rate = 3$$, '42501', null, 'nor changes them');
select t.logout();
select is((select count(*)::int from cron.job where command like '%exchange_rates%'), 2, 'both tasks are scheduled');

select * from finish();
rollback;
