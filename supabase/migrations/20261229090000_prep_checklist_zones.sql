-- "Préparer la villa": rename or remove a room of the checklist (request of Benja, 01/01/2027).
-- A room is the set of its active tasks: both functions act on all of them at once. A room removed
-- leaves the next preparations; its tasks are deactivated, never deleted, and the preparations
-- already started or closed keep their own copy. Adding a room is adding its first task.

create function public.rename_prep_checklist_zone(p_property_id uuid, p_zone text, p_name text)
returns int
language plpgsql security definer set search_path = '' as $$
declare
  v_name text := private.require_text(p_name, 'ZONE_REQUIRED');
  v_count int;
begin
  if private.member_role(p_property_id) is null then perform private.fail('NOT_A_MEMBER'); end if;
  perform private.lock_property(p_property_id);
  if not exists (select 1 from public.prep_checklist_items
                 where property_id = p_property_id and is_active and lower(zone) = lower(p_zone)) then
    perform private.fail('NOT_FOUND');
  end if;
  if lower(v_name) <> lower(p_zone)
     and exists (select 1 from public.prep_checklist_items
                 where property_id = p_property_id and is_active and lower(zone) = lower(v_name)) then
    perform private.fail('ZONE_EXISTS');
  end if;

  update public.prep_checklist_items set zone = v_name
  where property_id = p_property_id and is_active and lower(zone) = lower(p_zone)
    and zone is distinct from v_name;
  get diagnostics v_count = row_count;
  return v_count;
end $$;

create function public.deactivate_prep_checklist_zone(p_property_id uuid, p_zone text)
returns int
language plpgsql security definer set search_path = '' as $$
declare v_count int;
begin
  if private.member_role(p_property_id) is null then perform private.fail('NOT_A_MEMBER'); end if;
  perform private.lock_property(p_property_id);
  update public.prep_checklist_items set is_active = false
  where property_id = p_property_id and is_active and lower(zone) = lower(p_zone);
  get diagnostics v_count = row_count;
  if v_count = 0 then perform private.fail('NOT_FOUND'); end if;
  return v_count;
end $$;

revoke all on function public.rename_prep_checklist_zone(uuid, text, text),
  public.deactivate_prep_checklist_zone(uuid, text) from public, anon;
grant execute on function
  public.rename_prep_checklist_zone(uuid, text, text),
  public.deactivate_prep_checklist_zone(uuid, text)
to authenticated;
