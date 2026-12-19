-- Reordering the villa's checklist (lot 3): a task moves up or down inside its room, and a room moves up
-- or down in the list. Both members may do it, as they edit the rest of the checklist. Preparations
-- already started keep their own copy and their own order.

-- p_direction: -1 moves the task up, 1 down. At the top or the bottom of its room nothing changes.
create function public.move_prep_checklist_item(p_id uuid, p_direction int, p_expected_version int)
returns public.prep_checklist_items
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.prep_checklist_items;
  v_other public.prep_checklist_items;
begin
  if p_direction not in (-1, 1) then perform private.fail('DIRECTION_INVALID'); end if;
  v_row := private.active_checklist_item(p_id, p_expected_version);

  select * into v_other from public.prep_checklist_items
  where property_id = v_row.property_id and is_active and id <> v_row.id
    and lower(zone) = lower(v_row.zone)
    and case when p_direction < 0
             then (sort_order, title) < (v_row.sort_order, v_row.title)
             else (sort_order, title) > (v_row.sort_order, v_row.title) end
  order by case when p_direction < 0 then sort_order end desc nulls last,
           case when p_direction > 0 then sort_order end,
           title
  limit 1;
  if not found then return v_row; end if;

  -- Two tasks with the same place get distinct ones, so that the swap always moves something.
  update public.prep_checklist_items set sort_order = v_row.sort_order where id = v_other.id;
  update public.prep_checklist_items
  set sort_order = case when v_other.sort_order = v_row.sort_order
                        then v_row.sort_order + p_direction else v_other.sort_order end
  where id = v_row.id
  returning * into v_row;
  return v_row;
end $$;

-- A room is the set of its active tasks: they all take the place of the neighbouring room.
create function public.move_prep_checklist_zone(p_property_id uuid, p_zone text, p_direction int)
returns void
language plpgsql security definer set search_path = '' as $$
declare
  v_order int;
  v_other_zone text;
  v_other_order int;
begin
  if p_direction not in (-1, 1) then perform private.fail('DIRECTION_INVALID'); end if;
  if private.member_role(p_property_id) is null then perform private.fail('NOT_A_MEMBER'); end if;
  perform private.lock_property(p_property_id);

  select min(zone_order) into v_order from public.prep_checklist_items
  where property_id = p_property_id and is_active and lower(zone) = lower(p_zone);
  if v_order is null then perform private.fail('NOT_FOUND'); end if;

  select zone, zone_order into v_other_zone, v_other_order from public.prep_checklist_items
  where property_id = p_property_id and is_active and lower(zone) <> lower(p_zone)
    and case when p_direction < 0 then zone_order < v_order else zone_order > v_order end
  order by case when p_direction < 0 then zone_order end desc nulls last,
           case when p_direction > 0 then zone_order end
  limit 1;
  if v_other_zone is null then return; end if;

  update public.prep_checklist_items set zone_order = v_order
  where property_id = p_property_id and is_active and lower(zone) = lower(v_other_zone);
  update public.prep_checklist_items
  set zone_order = case when v_other_order = v_order then v_order + p_direction else v_other_order end
  where property_id = p_property_id and is_active and lower(zone) = lower(p_zone);
end $$;

revoke all on all functions in schema private from public, anon;
grant execute on function
  public.move_prep_checklist_item(uuid, int, int),
  public.move_prep_checklist_zone(uuid, text, int)
to authenticated;
