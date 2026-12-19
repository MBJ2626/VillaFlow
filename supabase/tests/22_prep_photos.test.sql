-- "Préparer la villa", lot 4: optional photos on a task, in the attachments table.
begin;
\ir fixtures.psql
select no_plan();

create function t.task(p_title text) returns uuid language sql stable security definer as $$
  select id from public.prep_tasks where session_id = t.id('prep') and title = p_title $$;
-- Adds a photo row as the signed-in person.
create function t.photo(p_task uuid, p_mime text default 'image/jpeg', p_property uuid default null)
returns void language plpgsql as $$
declare v_property uuid := coalesce(p_property, t.id('villa'));
begin
  insert into public.attachments (property_id, prep_task_id, storage_path, file_name, mime_type, file_size)
  values (v_property, p_task, v_property || '/' || gen_random_uuid() || '.jpg', 'photo.jpg', p_mime, 10);
end $$;
create function t.photos(p_task uuid) returns int language sql stable as $$
  select count(*)::int from public.attachments where prep_task_id = p_task $$;
grant execute on all functions in schema t to public;

select t.login('manager');
select t.save('prep', (public.start_preparation(jsonb_build_object(
  'property_id', t.id('villa'),
  'checkin_date', ((now() at time zone 'Africa/Tunis')::date + 2)::text), gen_random_uuid())).id);

-- The manager adds photos; a photo is never required
select lives_ok($$ select t.photo(t.task('Serviettes propres')) $$, 'the manager adds a photo to a task');
select lives_ok($$ select t.photo(t.task('Serviettes propres'), 'image/png') $$, 'and a second one');
select is(t.photos(t.task('Serviettes propres')), 2, 'a task may have several photos');
select lives_ok($$ select public.set_prep_task_state(t.task('Draps et taies propres'), 'done', null,
                      (select version from public.prep_tasks where id = t.task('Draps et taies propres'))) $$,
                'a task without a photo is ticked');
select throws_ok($$ select t.photo(t.task('Serviettes propres'), 'application/pdf') $$,
                 '23514', null, 'a task photo is a picture, not a PDF');

-- One parent only
select throws_ok($$ insert into public.attachments
                      (property_id, prep_task_id, expense_id, storage_path, file_name, mime_type, file_size)
                    values (t.id('villa'), t.task('Serviettes propres'), (t.expense('owner_direct', '10')).id,
                            t.id('villa') || '/double.jpg', 'double.jpg', 'image/jpeg', 10) $$,
                 '23514', null, 'a photo belongs to a task or an operation, never both');

-- Both members see them; nobody else does
select t.login('owner');
select is(t.photos(t.task('Serviettes propres')), 2, 'the owner sees the photos');
select lives_ok($$ select t.photo(t.task('Serviettes propres')) $$,
                'the owner adds task photos too (choice 3B, 19/12/2026)');
select is(t.photos(t.task('Serviettes propres')), 3, 'three photos on the task');
select lives_ok($$ insert into public.attachments (property_id, expense_id, storage_path, file_name, mime_type, file_size)
                   values (t.id('villa'), (t.expense('owner_direct', '20')).id, t.id('villa') || '/recu.jpg', 'recu.jpg',
                           'image/jpeg', 10) $$,
                'receipts of operations work as before');
select t.login('stranger');
select is(t.photos(t.task('Serviettes propres')), 0, 'someone outside the villa sees none of them');
select throws_ok($$ select t.photo(t.task('Serviettes propres')) $$, '42501', null, 'nor adds one');
select throws_ok($$ select t.photo(t.task('Serviettes propres'), 'image/jpeg', t.id('other_villa')) $$,
                 '42501', null, 'not even under their own villa');

-- Once the villa is ready, the photos stay and no more are added
select t.login('manager');
select public.set_prep_task_state(id, 'done', null, version) from public.prep_tasks
where session_id = t.id('prep') and is_required and state = 'todo';
select public.close_preparation(t.id('prep'), (select version from public.prep_sessions where id = t.id('prep')));
select is(t.photos(t.task('Serviettes propres')), 3, 'closing keeps the photos');
select throws_ok($$ select t.photo(t.task('Serviettes propres')) $$, '42501', null,
                 'a ready preparation takes no new photo');

-- No delete: a photo stays
select throws_ok($$ delete from public.attachments where prep_task_id = t.task('Serviettes propres') $$,
                 '42501', null, 'a photo is never deleted from the app');

select * from finish();
rollback;
