-- "Préparer la villa", lot 1: checklist, preparations and tasks through the RPCs.
begin;
\ir fixtures.psql
select no_plan();

create function t.checkin(p_days int default 3) returns text language sql stable as $$
  select ((now() at time zone 'Africa/Tunis')::date + p_days)::text $$;
create function t.task(p_title text, p_zone text default null) returns public.prep_tasks
language sql stable security definer as $$
  select * from public.prep_tasks
  where session_id = t.id('prep') and title = p_title and (p_zone is null or zone = p_zone) $$;
create function t.version(p_task uuid) returns int language sql stable security definer as $$
  select version from public.prep_tasks where id = p_task $$;
create function t.session_version() returns int language sql stable security definer as $$
  select version from public.prep_sessions where id = t.id('prep') $$;
-- Each member only reads their own notifications: the tests read them all.
create function t.notes(p_type text, p_user text default null) returns setof public.notifications
language sql stable security definer as $$
  select * from public.notifications
  where type = p_type and (p_user is null or user_id = t.id(p_user)) $$;
grant execute on all functions in schema t to public;

-- Default checklist
select is((select count(*)::int from public.prep_checklist_items where property_id = t.id('villa')),
          29, 'every new villa gets the default checklist of 29 tasks');
select is((select count(distinct zone)::int from public.prep_checklist_items
           where property_id = t.id('villa')), 10, 'in ten rooms');
select is((select string_agg(title, ' | ' order by sort_order) from public.prep_checklist_items
           where property_id = t.id('villa') and not is_required),
          'Vérifier l''éclairage extérieur | Vérifier le charbon', 'two of them are optional');
select is((select count(*)::int from public.prep_checklist_items where property_id = t.id('other_villa')),
          29, 'the other villa has its own copy');

-- Reading
select t.login('stranger');
select is((select count(*)::int from public.prep_checklist_items where property_id = t.id('villa')), 0,
          'someone outside the villa sees none of its checklist');
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.checkin()), gen_random_uuid()) $$,
                 'P0001', 'NOT_A_MEMBER', 'and cannot start a preparation there');

-- Start
select t.login('owner');
select throws_ok($$ select public.start_preparation(jsonb_build_object('property_id', t.id('villa')),
                                                    gen_random_uuid()) $$,
                 'P0001', 'CHECKIN_DATE_REQUIRED', 'a preparation needs the check-in date');
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.checkin(-1)), gen_random_uuid()) $$,
                 'P0001', 'CHECKIN_DATE_PAST', 'never in the past');
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.checkin(), 'checkin_time', '25h'),
                      gen_random_uuid()) $$,
                 'P0001', 'TIME_INVALID', 'the time, when given, is a time');

select t.save('prep_op', gen_random_uuid());
select t.save('prep', (public.start_preparation(jsonb_build_object(
  'property_id', t.id('villa'), 'checkin_date', t.checkin(), 'checkin_time', '15:00'),
  t.id('prep_op'))).id);
select is((select title || ' / ' || state from public.prep_sessions where id = t.id('prep')),
          'Préparation de la villa / in_progress', 'the owner starts a preparation, with a default title');
select is((select count(*)::int from public.prep_tasks where session_id = t.id('prep')), 29,
          'it copies the checklist');
select is((public.start_preparation(jsonb_build_object(
             'property_id', t.id('villa'), 'checkin_date', t.checkin(5)), t.id('prep_op'))).id,
          t.id('prep'), 'sending the same start again creates nothing');
select is((select count(*)::int from public.prep_tasks where session_id = t.id('prep')), 29,
          'not even a second copy');
select throws_ok($$ select public.start_preparation(jsonb_build_object(
                      'property_id', t.id('villa'), 'checkin_date', t.checkin()), gen_random_uuid()) $$,
                 'P0001', 'PREPARATION_ALREADY_OPEN', 'only one preparation is open at a time');
select is((select count(*)::int from public.activity_logs where entity_type = 'prep_session'
           and entity_id = t.id('prep')), 0, 'starting leaves the history alone');
select is((select count(*)::int from public.activity_logs where entity_type = 'prep_task'), 0,
          'and so do the copied tasks');

-- The copy is frozen
select t.save('model_item', (select id from public.prep_checklist_items
                             where property_id = t.id('villa') and title = 'Serviettes propres'));
select lives_ok($$ select public.update_prep_checklist_item(t.id('model_item'),
                      '{"title": "Serviettes et tapis de bain"}',
                      (select version from public.prep_checklist_items where id = t.id('model_item'))) $$,
                'the owner edits the checklist');
select lives_ok($$ select public.add_prep_checklist_item(jsonb_build_object(
                      'property_id', t.id('villa'), 'zone', 'Pergola', 'title', 'Ranger les coussins'),
                      gen_random_uuid()) $$, 'and adds to it');
select is((select zone_order from public.prep_checklist_items where title = 'Ranger les coussins'), 7,
          'a task added to a known room joins that room');
select is((select count(*)::int from public.prep_tasks where session_id = t.id('prep')), 29,
          'the open preparation keeps its own list');
select ok((t.task('Serviettes propres')).id is not null, 'with the old title');

-- Owner adds a task and deals with it: since choice 3B (19/12/2026) both members have the same rights
select t.save('owner_task', (public.add_prep_task(jsonb_build_object(
  'session_id', t.id('prep'), 'zone', 'Salon', 'title', 'Mettre des fleurs'), gen_random_uuid())).id);
select is((select created_by from public.prep_tasks where id = t.id('owner_task')), t.id('owner'),
          'the owner adds a task to the preparation');
select is((select zone_order || '/' || sort_order from public.prep_tasks where id = t.id('owner_task')),
          '2/4', 'at the end of its room');
select is((select count(*)::int from public.activity_logs where entity_type = 'prep_task'
           and entity_id = t.id('owner_task')), 0, 'an added task is not in the history');
select is((public.set_prep_task_state(t.id('owner_task'), 'done', null,
            t.version(t.id('owner_task')))).done_by, t.id('owner'), 'the owner ticks a task');
select is((public.flag_prep_task(t.id('owner_task'), 'repair', t.version(t.id('owner_task')))).flagged,
          true, 'flags it');
select is((select count(*)::int from t.notes('prep_flagged', 'manager') where entity_id = t.id('owner_task')),
          1, 'and the manager is told');
select is((select count(*)::int from t.notes('prep_flagged', 'owner') where entity_id = t.id('owner_task')),
          0, 'not the owner who flagged it');
select is((public.flag_prep_task(t.id('owner_task'), null, t.version(t.id('owner_task')))).flagged,
          false, 'takes the flag off');
select is((public.update_prep_task_note(t.id('owner_task'), 'Des roses',
            t.version(t.id('owner_task')))).note, 'Des roses', 'writes its note');
select throws_ok($$ select public.close_preparation(t.id('prep'), t.session_version()) $$,
                 'P0001', 'REQUIRED_TASKS_LEFT', 'and may close once the required tasks are dealt with');
select lives_ok($$ select public.update_preparation(t.id('prep'),
                      jsonb_build_object('checkin_date', t.checkin(4)), t.session_version()) $$,
                'the owner may move the check-in');

-- Manager ticks, flags, closes
select t.login('manager');
select t.save('add_op', gen_random_uuid());
select t.save('manager_task', (public.add_prep_task(jsonb_build_object(
  'session_id', t.id('prep'), 'zone', 'Terrasse', 'title', 'Balayer', 'is_required', false),
  t.id('add_op'))).id);
select is((public.add_prep_task(jsonb_build_object(
             'session_id', t.id('prep'), 'zone', 'Terrasse', 'title', 'Balayer'), t.id('add_op'))).id,
          t.id('manager_task'), 'sending the same task again creates nothing');
select is((select zone_order from public.prep_tasks where id = t.id('manager_task')), 11,
          'a new room comes after the last one');

select t.save('towels', (t.task('Serviettes propres')).id);
select is((public.set_prep_task_state(t.id('towels'), 'done', null, t.version(t.id('towels')))).state,
          'done', 'the manager ticks a task');
select is((select done_by from public.prep_tasks where id = t.id('towels')), t.id('manager'),
          'the task keeps who ticked it');
select throws_ok($$ select public.set_prep_task_state(t.id('towels'), 'todo', null, 1) $$,
                 'P0001', 'VERSION_CONFLICT', 'a stale version is refused');
select throws_ok($$ select public.set_prep_task_state(t.id('towels'), 'started', null,
                      t.version(t.id('towels'))) $$,
                 'P0001', 'STATE_INVALID', 'there is no "in progress" state');
select is((public.set_prep_task_state(t.id('towels'), 'todo', null, t.version(t.id('towels')))).done_at,
          null, 'unticking clears who and when');
select is((select count(*)::int from public.activity_logs where entity_type = 'prep_task'), 0,
          'ticks stay out of the history: the task keeps who and when');

-- Flags
select t.save('soap', (t.task('Savon et produits d''accueil')).id);
select throws_ok($$ select public.flag_prep_task(t.id('soap'), 'broken', t.version(t.id('soap'))) $$,
                 'P0001', 'FLAG_REASON_INVALID', 'the reason comes from the list');
select is((public.flag_prep_task(t.id('soap'), 'missing_product', t.version(t.id('soap')))).flagged,
          true, 'the manager flags a task "à traiter"');
select is((select count(*)::int from t.notes('prep_flagged', 'owner') where entity_id = t.id('soap')), 1, 'the owner is told');
select is((select body from t.notes('prep_flagged', 'owner')),
          'Salle de bain · Savon et produits d''accueil : produit manquant.', 'with the room and the reason');
select is((select count(*)::int from t.notes('prep_flagged', 'manager') where entity_id = t.id('soap')), 0,
          'not the manager who flagged it');
select lives_ok($$ select public.flag_prep_task(t.id('soap'), 'other', t.version(t.id('soap'))) $$,
                'the reason can change');
select is((select count(*)::int from t.notes('prep_flagged') where entity_id = t.id('soap')), 1,
          'without telling the owner again');
select is((public.update_prep_task_note(t.id('soap'), ' Plus de gel douche ', t.version(t.id('soap')))).note,
          'Plus de gel douche', 'the manager writes a note');

-- Flagging or ticking moves nothing else
select is((select count(*)::int from public.stock_movements), 0, 'no stock movement');
select is((select count(*)::int from public.expenses), 0, 'no expense');
select is((select count(*)::int from public.shopping_items), 0, 'no shopping line');
select is((select count(*)::int from public.cashbox_transactions), 0, 'no cash movement');

-- Closing
select throws_ok($$ select public.close_preparation(t.id('prep'), t.session_version()) $$,
                 'P0001', 'REQUIRED_TASKS_LEFT', 'a required task left to do blocks the closing');
select t.save('fridge', (t.task('Vider et nettoyer le réfrigérateur')).id);
select is((public.set_prep_task_state(t.id('fridge'), 'not_applicable', ' Déjà vide ',
                                      t.version(t.id('fridge')))).na_reason,
          'Déjà vide', '"non applicable" with an optional reason');
-- Every other required task done, the optional ones left aside.
select count(public.set_prep_task_state(id, 'done', null, version)) from public.prep_tasks
where session_id = t.id('prep') and is_required and state = 'todo';
select is((select count(*)::int from public.prep_tasks where session_id = t.id('prep')
           and not is_required and state = 'todo'), 3, 'three optional tasks are still to do');
select is((public.close_preparation(t.id('prep'), t.session_version())).state, 'ready',
          '"non applicable" counts as dealt with: the manager closes');
select is((select closed_by from public.prep_sessions where id = t.id('prep')), t.id('manager'),
          'the preparation keeps who closed it');
select is((select title || ' / ' || body from t.notes('prep_ready', 'owner')),
          format('La villa est prête / Préparation terminée pour l''arrivée du %s à 15:00. '
                 '1 point à traiter reste signalé.', to_char(t.checkin(4)::date, 'DD/MM')),
          'the owner is told the villa is ready, with what stays flagged');
select is((select count(*)::int from t.notes('prep_ready', 'manager')), 0, 'not the manager');
select is((select count(*)::int from public.activity_logs where entity_type = 'prep_session'
           and entity_id = t.id('prep') and action = 'close'), 1, 'the closing is in the history');
select is((select count(*)::int from public.activity_logs where entity_type = 'prep_session'
           and entity_id = t.id('prep')), 1, 'as the only line of the preparation');
select is((select actor_id from public.activity_logs where entity_type = 'prep_session'
           and entity_id = t.id('prep') and action = 'close'), t.id('manager'), 'told as the manager''s');
select throws_ok($$ select public.set_prep_task_state(t.id('towels'), 'todo', null,
                      t.version(t.id('towels'))) $$,
                 'P0001', 'PREPARATION_CLOSED', 'a closed preparation does not change');
select throws_ok($$ select public.add_prep_task(jsonb_build_object(
                      'session_id', t.id('prep'), 'zone', 'Salon', 'title', 'Encore'), gen_random_uuid()) $$,
                 'P0001', 'PREPARATION_CLOSED', 'nor gets new tasks');

-- Reopening
select t.login('owner');
select is((public.reopen_preparation(t.id('prep'), t.session_version())).state, 'in_progress',
          'the owner reopens too');
select is((select count(*)::int from public.activity_logs where entity_type = 'prep_session'
           and entity_id = t.id('prep') and action = 'reopen'), 1, 'the reopening is in the history');
select throws_ok($$ select public.reopen_preparation(t.id('prep'), t.session_version()) $$,
                 'P0001', 'PREPARATION_NOT_CLOSED', 'an open preparation is not reopened');
select is((public.close_preparation(t.id('prep'), t.session_version())).closed_by, t.id('owner'),
          'the owner closes too');
select is((select count(*)::int from t.notes('prep_ready', 'manager')), 1, 'and the manager is told');
select is((public.reopen_preparation(t.id('prep'), t.session_version())).state, 'in_progress',
          'reopened for what follows');

-- Reading and writing directly
select t.login('stranger');
select is((select count(*)::int from public.prep_sessions where property_id = t.id('villa')), 0,
          'someone outside the villa sees none of its preparations');
select is((select count(*)::int from public.prep_tasks where property_id = t.id('villa')), 0,
          'nor their tasks');
select throws_ok($$ select public.add_prep_task(jsonb_build_object(
                      'session_id', t.id('prep'), 'zone', 'Salon', 'title', 'Intrus'), gen_random_uuid()) $$,
                 'P0001', 'NOT_FOUND', 'nor adds a task to them');
select t.login('manager');
select throws_ok($$ update public.prep_tasks set state = 'done' where id = t.id('towels') $$,
                 '42501', null, 'no direct update, even for the manager');
select throws_ok($$ delete from public.prep_sessions where id = t.id('prep') $$,
                 '42501', null, 'and no delete');
select t.logout();
select is((select count(*)::int from information_schema.role_table_grants
           where table_name in ('prep_checklist_items', 'prep_sessions', 'prep_tasks')
             and grantee in ('anon', 'authenticated', 'service_role')
             and privilege_type in ('INSERT', 'UPDATE', 'DELETE', 'TRUNCATE')), 0,
          'no API role writes the preparation tables');

-- Deactivating a checklist item
select t.login('owner');
select is((public.deactivate_prep_checklist_item(t.id('model_item'),
             (select version from public.prep_checklist_items where id = t.id('model_item')))).is_active,
          false, 'a checklist item is deactivated, not deleted');
select throws_ok($$ select public.deactivate_prep_checklist_item(t.id('model_item'),
                      (select version from public.prep_checklist_items where id = t.id('model_item'))) $$,
                 'P0001', 'ALREADY_ARCHIVED', 'only once');

-- Link to the stock catalogue, for the villas that already follow the product
select is((select count(*)::int from public.prep_checklist_items
           where property_id = t.id('villa') and stock_item_id is not null), 0,
          'a villa without stock has no task tied to a product');
select public.create_stock_item(jsonb_build_object(
  'property_id', t.id('villa'), 'name', 'Papier toilette', 'unit', 'roll',
  'category_id', (select id from public.stock_categories where property_id = t.id('villa') limit 1)),
  gen_random_uuid());
select t.logout();
select private.add_prep_checklist(t.id('villa'));
select is((select title from public.prep_checklist_items
           where property_id = t.id('villa') and stock_item_id is not null),
          'Papier toilette', 'the default checklist points to a product of the same name');

-- Realtime: the three tables announce their changes, filtered by the members_read policies
select set_eq(
  $$select tablename::text from pg_publication_tables
    where pubname = 'supabase_realtime' and tablename like 'prep\_%'$$,
  $$values ('prep_checklist_items'), ('prep_sessions'), ('prep_tasks')$$,
  'a ticked task reaches the other phone at once');
select is((select count(*)::int from pg_policies
           where tablename in ('prep_checklist_items', 'prep_sessions', 'prep_tasks')
             and cmd = 'SELECT' and policyname = 'members_read'
             and qual like '%my_property_ids%'), 3,
          'and only the members of the villa receive it');

select * from finish();
rollback;
