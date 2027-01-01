-- Roadmap P1.4, "Correction traitée": a point "à traiter" is marked dealt with, never erased.
begin;
\ir fixtures.psql
select no_plan();

create function t.task(p_title text) returns public.prep_tasks language sql stable security definer as $$
  select * from public.prep_tasks where session_id = t.id('prep') and title = p_title $$;
create function t.version(p_task uuid) returns int language sql stable security definer as $$
  select version from public.prep_tasks where id = p_task $$;
create function t.session_version() returns int language sql stable security definer as $$
  select version from public.prep_sessions where id = t.id('prep') $$;
create function t.checkin_words() returns text language sql stable security definer as $$
  select private.prep_checkin_words(checkin_date, checkin_time) from public.prep_sessions
  where id = t.id('prep') $$;
create function t.notes(p_type text) returns setof public.notifications
language sql stable security definer as $$ select * from public.notifications where type = p_type $$;
grant execute on all functions in schema t to public;

select t.login('manager');
select t.save('prep', (public.start_preparation(jsonb_build_object(
  'property_id', t.id('villa'), 'checkin_date',
  ((now() at time zone 'Africa/Tunis')::date + 3)::text), gen_random_uuid())).id);
select t.save('soap', (t.task('Savon et produits d''accueil')).id);
select t.save('towels', (t.task('Serviettes propres')).id);

-- Raising a point keeps who and when
select is((public.flag_prep_task(t.id('soap'), 'missing_product', t.version(t.id('soap')))).flagged_by,
          t.id('manager'), 'a point "à traiter" keeps who raised it');
select isnt((t.task('Savon et produits d''accueil')).flagged_at, null, 'and when');
select lives_ok($$ select public.flag_prep_task(t.id('soap'), 'other', t.version(t.id('soap'))) $$,
                'its reason may change');
select is((t.task('Savon et produits d''accueil')).flagged_by, t.id('manager'), 'without changing who raised it');

-- Either member deals with it
select t.login('owner');
select throws_ok($$ select public.resolve_prep_flag(t.id('soap'), t.version(t.id('soap')) - 1) $$,
                 'P0001', 'VERSION_CONFLICT', 'a point changed by someone else first is refused');
select throws_ok($$ select public.resolve_prep_flag(t.id('towels'), t.version(t.id('towels'))) $$,
                 'P0001', 'NOT_FLAGGED', 'a task without a point has nothing to deal with');
select is((public.resolve_prep_flag(t.id('soap'), t.version(t.id('soap')))).resolved_by, t.id('owner'),
          'the owner marks the point dealt with');
select is((select flagged::text || ' ' || coalesce(flag_reason, '-') || ' ' || resolved_reason
           from public.prep_tasks where id = t.id('soap')),
          'false - other', 'the point keeps its reason, no longer "à traiter"');
select is((t.task('Savon et produits d''accueil')).flagged_by, t.id('manager'),
          'who raised it stays');
select lives_ok($$ select public.resolve_prep_flag(t.id('soap'), t.version(t.id('soap'))) $$,
                'marking it again changes nothing');

-- What app 0.9.0 sends to take a flag off now marks the point dealt with
select t.login('manager');
select lives_ok($$ select public.flag_prep_task(t.id('towels'), 'repair', t.version(t.id('towels'))) $$,
                'the manager raises another point');
select is((public.flag_prep_task(t.id('towels'), null, t.version(t.id('towels')))).resolved_reason,
          'repair', 'taking the flag off keeps it, dealt with');
select is((t.task('Serviettes propres')).resolved_by, t.id('manager'), 'by who took it off');

-- Raising it again
select is((select count(*)::int from t.notes('prep_flagged') where entity_id = t.id('towels')), 1,
          'the owner was told once');
select is((public.flag_prep_task(t.id('towels'), 'intervention', t.version(t.id('towels')))).resolved_at,
          null, 'a point dealt with may be raised again');
select is((select count(*)::int from t.notes('prep_flagged') where entity_id = t.id('towels')), 2,
          'and the owner is told again');

-- The closing counts only the points still to deal with (choice 1A: they do not block)
select t.logout();
update public.prep_tasks set state = 'done', done_by = t.id('manager'), done_at = now()
where session_id = t.id('prep') and state = 'todo';
select t.login('manager');
select lives_ok($$ select public.close_preparation(t.id('prep'), t.session_version()) $$,
                'the preparation closes with a point left');
select is((select body from t.notes('prep_ready') order by created_at desc limit 1),
          format('Préparation terminée pour l''arrivée du %s. 1 point à traiter reste signalé.',
                 t.checkin_words()),
          'the owner is told about the one point left, not the ones dealt with');

-- After the closing, a point is still dealt with
select throws_ok($$ select public.flag_prep_task(t.id('towels'), null, t.version(t.id('towels'))) $$,
                 'P0001', 'PREPARATION_CLOSED', 'the old way stays refused once closed');
select is((public.resolve_prep_flag(t.id('towels'), t.version(t.id('towels')))).resolved_reason,
          'intervention', 'marking it dealt with works after the closing');

-- Outside the villa
select t.login('stranger');
select throws_ok($$ select public.resolve_prep_flag(t.id('soap'), 1) $$, 'P0001', 'NOT_FOUND',
                 'someone outside the villa cannot');

-- Nothing else moves, nothing is erased
select t.logout();
select is((select count(*)::int from public.prep_tasks where session_id = t.id('prep')
           and resolved_at is not null), 2, 'both points stay on their task');
select is((select count(*)::int from public.stock_movements where property_id = t.id('villa')), 0, 'no stock movement');
select is((select count(*)::int from public.expenses where property_id = t.id('villa')), 0, 'no expense');
select ok(not has_function_privilege('anon', 'public.resolve_prep_flag(uuid, int)', 'execute'),
          'not without an account');

select * from finish();
rollback;
