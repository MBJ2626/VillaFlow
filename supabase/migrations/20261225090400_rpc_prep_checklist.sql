-- The villa's checklist (the model a preparation copies). Owner and manager both edit it.
-- An item is never deleted: it is deactivated, and preparations already started keep their copy.

create function private.require_prep_stock_item(p_stock_item_id uuid, p_property_id uuid)
returns uuid
language plpgsql security definer set search_path = '' as $$
begin
  if p_stock_item_id is not null
     and not exists (select 1 from public.stock_items
                     where id = p_stock_item_id and property_id = p_property_id
                       and status = 'active') then
    perform private.fail('STOCK_ITEM_INVALID');
  end if;
  return p_stock_item_id;
end $$;

-- Where a room sits in the list: its current place, or after the last one.
create function private.checklist_zone_order(p_property_id uuid, p_zone text) returns int
language sql stable security definer set search_path = '' as $$
  select coalesce(
    (select min(zone_order) from public.prep_checklist_items
     where property_id = p_property_id and is_active and lower(zone) = lower(p_zone)),
    (select max(zone_order) + 1 from public.prep_checklist_items
     where property_id = p_property_id and is_active),
    1)
$$;

create function private.checklist_next_sort(p_property_id uuid, p_zone text) returns int
language sql stable security definer set search_path = '' as $$
  select coalesce(max(sort_order), 0) + 1 from public.prep_checklist_items
  where property_id = p_property_id and is_active and lower(zone) = lower(p_zone)
$$;

-- An active item of a villa the caller belongs to, with the villa locked.
create function private.active_checklist_item(p_id uuid, p_expected_version int)
returns public.prep_checklist_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_checklist_items;
begin
  select * into v_row from public.prep_checklist_items where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.prep_checklist_items where id = p_id;
  if not v_row.is_active then perform private.fail('ALREADY_ARCHIVED'); end if;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  return v_row;
end $$;

create function public.add_prep_checklist_item(p_payload jsonb, p_client_op_id uuid)
returns public.prep_checklist_items
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_zone text;
  v_row public.prep_checklist_items;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.prep_checklist_items where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  v_zone := private.require_text(p_payload ->> 'zone', 'ZONE_REQUIRED');
  insert into public.prep_checklist_items
    (property_id, client_op_id, zone, zone_order, sort_order, title, help, is_required,
     stock_item_id, created_by)
  values (
    v_property, p_client_op_id, v_zone,
    private.checklist_zone_order(v_property, v_zone),
    private.checklist_next_sort(v_property, v_zone),
    private.require_text(p_payload ->> 'title', 'TITLE_REQUIRED'),
    nullif(btrim(p_payload ->> 'help'), ''),
    coalesce((p_payload ->> 'is_required')::boolean, true),
    private.require_prep_stock_item((p_payload ->> 'stock_item_id')::uuid, v_property),
    auth.uid())
  returning * into v_row;
  return v_row;
end $$;

create function public.update_prep_checklist_item(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.prep_checklist_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_checklist_items;
begin
  v_row := private.active_checklist_item(p_id, p_expected_version);
  perform private.require_editable(p_changes,
    array['zone', 'title', 'help', 'is_required', 'stock_item_id', 'sort_order']);

  if p_changes ? 'zone' then
    v_row.zone := private.require_text(p_changes ->> 'zone', 'ZONE_REQUIRED');
    if lower(v_row.zone) <> lower((select zone from public.prep_checklist_items where id = p_id)) then
      v_row.zone_order := private.checklist_zone_order(v_row.property_id, v_row.zone);
      v_row.sort_order := private.checklist_next_sort(v_row.property_id, v_row.zone);
    end if;
  end if;
  if p_changes ? 'title' then
    v_row.title := private.require_text(p_changes ->> 'title', 'TITLE_REQUIRED');
  end if;
  if p_changes ? 'help' then v_row.help := nullif(btrim(p_changes ->> 'help'), ''); end if;
  if p_changes ? 'is_required' then
    v_row.is_required := coalesce((p_changes ->> 'is_required')::boolean, true);
  end if;
  if p_changes ? 'stock_item_id' then
    v_row.stock_item_id :=
      private.require_prep_stock_item((p_changes ->> 'stock_item_id')::uuid, v_row.property_id);
  end if;
  if p_changes ? 'sort_order' then
    v_row.sort_order := coalesce((p_changes ->> 'sort_order')::int, v_row.sort_order);
  end if;

  update public.prep_checklist_items set
    zone = v_row.zone, zone_order = v_row.zone_order, sort_order = v_row.sort_order,
    title = v_row.title, help = v_row.help, is_required = v_row.is_required,
    stock_item_id = v_row.stock_item_id
  where id = p_id returning * into v_row;
  return v_row;
end $$;

create function public.deactivate_prep_checklist_item(p_id uuid, p_expected_version int)
returns public.prep_checklist_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_checklist_items;
begin
  v_row := private.active_checklist_item(p_id, p_expected_version);
  update public.prep_checklist_items set is_active = false where id = p_id returning * into v_row;
  return v_row;
end $$;

revoke all on all functions in schema private from public, anon;
grant execute on function
  public.add_prep_checklist_item(jsonb, uuid),
  public.update_prep_checklist_item(uuid, jsonb, int),
  public.deactivate_prep_checklist_item(uuid, int)
to authenticated;
