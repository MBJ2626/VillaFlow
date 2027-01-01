-- "Préparer la villa": add, rename and remove a room of the checklist (request of Benja, 01/01/2027).
begin;
\ir fixtures.psql
select no_plan();

create function t.in_zone(p_zone text) returns int language sql stable security definer as $$
  select count(*)::int from public.prep_checklist_items
  where property_id = t.id('villa') and is_active and zone = p_zone $$;
create function t.zones() returns text language sql stable security definer as $$
  select string_agg(zone, ' | ' order by zone_order) from (
    select zone, min(zone_order) as zone_order from public.prep_checklist_items
    where property_id = t.id('villa') and is_active group by zone) z $$;
create function t.tasks(p_zone text) returns int language sql stable security definer as $$
  select count(*)::int from public.prep_tasks where session_id = t.id('prep') and zone = p_zone $$;
grant execute on all functions in schema t to public;

select t.login('manager');
select t.save('prep', (public.start_preparation(jsonb_build_object('property_id', t.id('villa'),
  'checkin_date', ((now() at time zone 'Africa/Tunis')::date + 3)::text), gen_random_uuid())).id);
create temp table before_zones as select t.zones() as z;

-- Add: a new room is its first task, at the end of the list
select lives_ok($$ select public.add_prep_checklist_item(jsonb_build_object('property_id', t.id('villa'),
                      'zone', 'Piscine', 'title', 'Nettoyer le bassin'), gen_random_uuid()) $$,
                'a member adds a room with its first task');
select is(t.zones(), (select z from before_zones) || ' | Piscine', 'the new room comes last');

-- Rename
select is(public.rename_prep_checklist_zone(t.id('villa'), 'Salle de bain', ' Salle d''eau '), 4,
          'renaming a room changes all its tasks');
select is(t.in_zone('Salle de bain'), 0, 'the old name is gone from the checklist');
select is(t.in_zone('Salle d''eau'), 4, 'the new name is trimmed');
select is(t.tasks('Salle de bain'), 4, 'the preparation in progress keeps its own list');
select ok(position('Salle d''eau' in t.zones()) > 0, 'the room keeps its place');
select throws_ok($$ select public.rename_prep_checklist_zone(t.id('villa'), 'Salle d''eau', 'salon') $$,
                 'P0001', 'ZONE_EXISTS', 'two rooms never share a name');
select throws_ok($$ select public.rename_prep_checklist_zone(t.id('villa'), 'Salle d''eau', '  ') $$,
                 'P0001', 'ZONE_REQUIRED', 'a room has a name');
select throws_ok($$ select public.rename_prep_checklist_zone(t.id('villa'), 'Grenier', 'Combles') $$,
                 'P0001', 'NOT_FOUND', 'an unknown room');
select is(public.rename_prep_checklist_zone(t.id('villa'), 'salle d''EAU', 'Salle d''Eau'), 4,
          'only the case may change');

-- Remove: tasks deactivated, never deleted
select t.login('owner');
select is(public.deactivate_prep_checklist_zone(t.id('villa'), 'Piscine'), 1, 'the owner removes a room');
select is(t.in_zone('Piscine'), 0, 'it leaves the next preparations');
select is((select count(*)::int from public.prep_checklist_items
           where property_id = t.id('villa') and zone = 'Piscine' and not is_active), 1,
          'its task is kept, deactivated');
select throws_ok($$ select public.deactivate_prep_checklist_zone(t.id('villa'), 'Piscine') $$,
                 'P0001', 'NOT_FOUND', 'a room removed twice');
select is(t.tasks('Salle de bain'), 4, 'the preparation in progress is untouched');

-- The next preparation copies the new list
select t.logout();
update public.prep_sessions set state = 'ready', closed_by = t.id('manager'), closed_at = now()
where id = t.id('prep');
select t.login('manager');
select t.save('prep', (public.start_preparation(jsonb_build_object('property_id', t.id('villa'),
  'checkin_date', ((now() at time zone 'Africa/Tunis')::date + 5)::text), gen_random_uuid())).id);
select is(t.tasks('Salle d''Eau'), 4, 'the next preparation has the renamed room');
select is(t.tasks('Piscine'), 0, 'and not the removed one');

-- Outside the villa
select t.login('stranger');
select throws_ok($$ select public.rename_prep_checklist_zone(t.id('villa'), 'Salon', 'X') $$,
                 'P0001', 'NOT_A_MEMBER', 'someone outside the villa cannot rename');
select throws_ok($$ select public.deactivate_prep_checklist_zone(t.id('villa'), 'Salon') $$,
                 'P0001', 'NOT_A_MEMBER', 'nor remove');
select t.logout();
select ok(not has_function_privilege('anon', 'public.rename_prep_checklist_zone(uuid, text, text)', 'execute'),
          'not without an account');

select * from finish();
rollback;
