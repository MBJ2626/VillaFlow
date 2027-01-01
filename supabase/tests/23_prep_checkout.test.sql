-- "Préparer la villa": the optional check-out (request of Benja, 20/12/2026).
begin;
\ir fixtures.psql
select no_plan();

create function t.day(p_days int) returns text language sql stable as $$
  select ((now() at time zone 'Africa/Tunis')::date + p_days)::text $$;
create function t.session() returns public.prep_sessions language sql stable security definer as $$
  select * from public.prep_sessions where id = t.id('prep') $$;
grant execute on all functions in schema t to public;

select t.login('manager');

-- Start
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.day(3), 'checkout_date', t.day(2)),
                      gen_random_uuid()) $$,
                 'P0001', 'CHECKOUT_BEFORE_CHECKIN', 'the check-out is never before the check-in');
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.day(3), 'checkin_time', '16:00',
                      'checkout_date', t.day(3), 'checkout_time', '11:00'), gen_random_uuid()) $$,
                 'P0001', 'CHECKOUT_BEFORE_CHECKIN', 'nor earlier on the same day');
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.day(3), 'checkout_time', '11:00'),
                      gen_random_uuid()) $$,
                 'P0001', 'CHECKOUT_DATE_REQUIRED', 'a check-out time needs its date');
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.day(3), 'checkout_date', 'lundi'),
                      gen_random_uuid()) $$,
                 'P0001', 'DATE_INVALID', 'the check-out date, when given, is a date');

select t.save('prep', (public.start_preparation(jsonb_build_object(
  'property_id', t.id('villa'), 'checkin_date', t.day(3), 'checkin_time', '16:00',
  'checkout_date', t.day(6), 'checkout_time', '11:00'), gen_random_uuid())).id);
select is((select checkout_date::text || ' ' || checkout_time::text from t.session()),
          t.day(6) || ' 11:00:00', 'a preparation keeps the check-out date and time');

-- Update
select throws_ok($$ select public.update_preparation(t.id('prep'),
                      jsonb_build_object('checkin_date', t.day(7)), (select version from t.session())) $$,
                 'P0001', 'CHECKOUT_BEFORE_CHECKIN', 'moving the check-in after the check-out is refused');
select lives_ok($$ select public.update_preparation(t.id('prep'),
                      jsonb_build_object('checkout_date', null, 'checkout_time', null),
                      (select version from t.session())) $$,
                'the check-out can be removed');
select is((select checkout_date from t.session()), null, 'and stays optional');
select lives_ok($$ select public.update_preparation(t.id('prep'),
                      jsonb_build_object('checkout_date', t.day(3), 'checkout_time', '18:00'),
                      (select version from t.session())) $$,
                'leaving the same day, after the arrival, is fine');

-- Both members change it
select t.login('owner');
select lives_ok($$ select public.update_preparation(t.id('prep'),
                      jsonb_build_object('checkout_date', t.day(5)), (select version from t.session())) $$,
                'the owner changes the check-out too');

-- No direct write
select throws_ok($$ update public.prep_sessions set checkout_date = null where id = t.id('prep') $$,
                 '42501', null, 'only the RPCs write the check-out');

select * from finish();
rollback;
