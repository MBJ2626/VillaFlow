-- Stock module, lot 2: products. Owner and manager have the same rights (spec Stocks section 12).
-- The quantity is never edited here: it only moves through stock movements (lot 3).

-- The quantity a product starts with is its first movement, an entry of reason 'initial'.
alter table public.stock_movements drop constraint stock_movements_reason_check;
alter table public.stock_movements add constraint stock_movements_reason_check check (reason in (
  'initial', 'purchase', 'restock', 'return',
  'consumption', 'damaged', 'other',
  'count', 'entry_error', 'difference', 'reversal'));
alter table public.stock_movements drop constraint stock_reason_matches_kind;
alter table public.stock_movements add constraint stock_reason_matches_kind check (
  reason = 'reversal'
  or (kind = 'in' and reason in ('initial', 'purchase', 'restock', 'return'))
  or (kind = 'out' and reason in ('consumption', 'damaged', 'other'))
  or (kind = 'adjustment' and reason in ('count', 'entry_error', 'difference')));

-- The creation of the product already tells it in the history, with its quantity.
create or replace function private.log_stock_activity() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_type text := tg_argv[0];
  v_hidden text[] := array['version', 'updated_at', 'created_at', 'client_op_id', 'updated_by'];
  v_row jsonb := to_jsonb(new);
  v_new jsonb := to_jsonb(new) - v_hidden;
  v_old jsonb;
  v_action text := 'create';
begin
  -- The movements of a reception are told by the reception itself.
  if v_type = 'stock_movement'
     and (v_row ->> 'reception_id' is not null or v_row ->> 'reason' = 'initial') then
    return null;
  end if;

  if tg_op = 'UPDATE' then
    -- A line received goes with its reception, already in the history.
    if v_type = 'shopping_item' and v_row ->> 'state' = 'received' then
      return null;
    end if;
    select jsonb_object_agg(o.key, o.value), jsonb_object_agg(o.key, v_new -> o.key)
      into v_old, v_new
    from jsonb_each(to_jsonb(old) - v_hidden) o
    where o.value is distinct from v_new -> o.key;
    if v_old is null then
      return null;
    end if;
    v_action := case when v_type = 'stock_item' and v_old ->> 'status' = 'active'
                          and v_new ->> 'status' = 'archived'
                     then 'archive' else 'update' end;
  end if;

  insert into public.activity_logs
    (property_id, actor_id, entity_type, entity_id, action, old_values, new_values)
  values ((v_row ->> 'property_id')::uuid,
          coalesce(auth.uid(), (v_row ->> 'updated_by')::uuid, (v_row ->> 'created_by')::uuid),
          v_type, (v_row ->> 'id')::uuid, v_action, v_old, v_new);
  return null;
end $$;

-- A quantity typed by a person. Packs, rolls and units are counted whole; litres and kilograms
-- take up to three decimals. numeric(12,3) would round silently, so more decimals are refused.
create function private.parse_quantity(p_text text, p_unit text, p_zero_allowed boolean)
returns numeric
language plpgsql set search_path = '' as $$
declare v numeric;
begin
  begin
    v := p_text::numeric;
  exception when others then
    perform private.fail('QUANTITY_INVALID');
  end;
  if v is null or v = 'NaN' or v < 0 or (v = 0 and not p_zero_allowed) or v >= 1000000000
     or v <> round(v, 3) or (p_unit not in ('liter', 'kg') and v <> trunc(v)) then
    perform private.fail('QUANTITY_INVALID');
  end if;
  return v;
end $$;

create function private.require_stock_category(p_category_id uuid, p_property_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if not exists (select 1 from public.stock_categories
                 where id = p_category_id and property_id = p_property_id and is_active) then
    perform private.fail('CATEGORY_INVALID');
  end if;
end $$;

create function private.require_unit(p_unit text) returns text
language plpgsql set search_path = '' as $$
begin
  if coalesce(p_unit, '') not in ('unit', 'roll', 'pack', 'bottle', 'liter', 'kg', 'box', 'bag') then
    perform private.fail('UNIT_INVALID');
  end if;
  return p_unit;
end $$;

-- Two active products with the same name: the unique index would say it less clearly.
create function private.require_free_name(p_property_id uuid, p_name text, p_except uuid)
returns void
language plpgsql security definer set search_path = '' as $$
begin
  if exists (select 1 from public.stock_items
             where property_id = p_property_id and status = 'active'
               and lower(btrim(name)) = lower(btrim(p_name)) and id is distinct from p_except) then
    perform private.fail('NAME_TAKEN');
  end if;
end $$;

-- An active product of a villa the caller belongs to, with the villa locked.
create function private.active_stock_item(p_id uuid) returns public.stock_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.stock_items;
begin
  select * into v_row from public.stock_items where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.stock_items where id = p_id;
  if v_row.status = 'archived' then perform private.fail('ALREADY_ARCHIVED'); end if;
  return v_row;
end $$;

create function public.create_stock_item(p_payload jsonb, p_client_op_id uuid)
returns public.stock_items
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_unit text;
  v_quantity numeric;
  v_row public.stock_items;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.stock_items where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  perform private.require_stock_category((p_payload ->> 'category_id')::uuid, v_property);
  v_unit := private.require_unit(p_payload ->> 'unit');
  v_quantity := private.parse_quantity(coalesce(p_payload ->> 'quantity', '0'), v_unit, true);
  perform private.require_free_name(v_property,
    private.require_text(p_payload ->> 'name', 'NAME_REQUIRED'), null);

  insert into public.stock_items
    (property_id, client_op_id, category_id, name, unit, minimum_quantity, target_quantity,
     location, brand, notes, created_by)
  values (
    v_property, p_client_op_id, (p_payload ->> 'category_id')::uuid,
    btrim(p_payload ->> 'name'), v_unit,
    private.parse_quantity(coalesce(p_payload ->> 'minimum_quantity', '0'), v_unit, true),
    case when nullif(btrim(p_payload ->> 'target_quantity'), '') is not null
         then private.parse_quantity(p_payload ->> 'target_quantity', v_unit, false) end,
    nullif(btrim(p_payload ->> 'location'), ''),
    nullif(btrim(p_payload ->> 'brand'), ''),
    nullif(btrim(p_payload ->> 'notes'), ''),
    auth.uid())
  returning * into v_row;

  if v_quantity > 0 then
    insert into public.stock_movements
      (property_id, stock_item_id, kind, reason, direction, quantity, quantity_before,
       quantity_after, movement_date, created_by)
    values (v_property, v_row.id, 'in', 'initial', 'in', v_quantity, 0, v_quantity,
            private.villa_today(v_property), auth.uid());
  end if;
  return v_row;
end $$;

create function public.update_stock_item(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.stock_items
language plpgsql security definer set search_path = '' as $$
declare
  v_old public.stock_items;
  v_new public.stock_items;
begin
  v_old := private.active_stock_item(p_id);
  if v_old.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  perform private.require_editable(p_changes, array['name', 'category_id', 'unit',
    'minimum_quantity', 'target_quantity', 'location', 'brand', 'notes']);

  v_new := v_old;
  if p_changes ? 'name' then
    v_new.name := private.require_text(p_changes ->> 'name', 'NAME_REQUIRED');
    perform private.require_free_name(v_old.property_id, v_new.name, p_id);
  end if;
  if p_changes ? 'category_id' then
    v_new.category_id := (p_changes ->> 'category_id')::uuid;
    perform private.require_stock_category(v_new.category_id, v_old.property_id);
  end if;
  if p_changes ? 'unit' then
    v_new.unit := private.require_unit(p_changes ->> 'unit');
    -- Rolls counted yesterday cannot become packs today: the quantities would not add up.
    if v_new.unit <> v_old.unit
       and exists (select 1 from public.stock_movements where stock_item_id = p_id) then
      perform private.fail('UNIT_LOCKED');
    end if;
  end if;
  if p_changes ? 'minimum_quantity' then
    v_new.minimum_quantity :=
      private.parse_quantity(coalesce(p_changes ->> 'minimum_quantity', '0'), v_new.unit, true);
  elsif p_changes ? 'unit' then
    perform private.parse_quantity(v_new.minimum_quantity::text, v_new.unit, true);
  end if;
  if p_changes ? 'target_quantity' then
    v_new.target_quantity :=
      case when nullif(btrim(p_changes ->> 'target_quantity'), '') is not null
           then private.parse_quantity(p_changes ->> 'target_quantity', v_new.unit, false) end;
  elsif p_changes ? 'unit' and v_new.target_quantity is not null then
    perform private.parse_quantity(v_new.target_quantity::text, v_new.unit, false);
  end if;
  if p_changes ? 'location' then v_new.location := nullif(btrim(p_changes ->> 'location'), ''); end if;
  if p_changes ? 'brand' then v_new.brand := nullif(btrim(p_changes ->> 'brand'), ''); end if;
  if p_changes ? 'notes' then v_new.notes := nullif(btrim(p_changes ->> 'notes'), ''); end if;

  update public.stock_items set
    name = v_new.name, category_id = v_new.category_id, unit = v_new.unit,
    minimum_quantity = v_new.minimum_quantity, target_quantity = v_new.target_quantity,
    location = v_new.location, brand = v_new.brand, notes = v_new.notes
  where id = p_id returning * into v_new;
  return v_new;
end $$;

-- Takes the product out of the lists and alerts. Its movements stay, and so does its history.
create function public.archive_stock_item(p_id uuid, p_expected_version int)
returns public.stock_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.stock_items;
begin
  v_row := private.active_stock_item(p_id);
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  update public.stock_items set status = 'archived', archived_at = now()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

grant execute on function
  public.create_stock_item(jsonb, uuid),
  public.update_stock_item(uuid, jsonb, int),
  public.archive_stock_item(uuid, int)
to authenticated;
