-- Stock module, lot 5: the shared shopping list.
-- Ticking a line ("bought") changes nothing in stock. Only a reception brings products in:
-- the purchase recorded on the way back takes the bought lines with it.

-- A line of the caller's villa, locked; NOT_FOUND for any other.
create function private.open_shopping_item(p_id uuid) returns public.shopping_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.shopping_items;
begin
  select * into v_row from public.shopping_items where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.shopping_items where id = p_id;
  if v_row.state = 'received' then perform private.fail('ALREADY_RECEIVED'); end if;
  if v_row.state = 'cancelled' then perform private.fail('ALREADY_VOIDED'); end if;
  return v_row;
end $$;

create function private.require_priority(p_priority text) returns text
language plpgsql set search_path = '' as $$
begin
  if coalesce(p_priority, 'normal') not in ('normal', 'high') then
    perform private.fail('PRIORITY_INVALID');
  end if;
  return coalesce(p_priority, 'normal');
end $$;

-- p_payload: property_id, stock_item_id or label, wanted_quantity (optional), unit (free
-- lines only, "unit" by default), priority (normal, high), note.
create function public.add_shopping_item(p_payload jsonb, p_client_op_id uuid)
returns public.shopping_items
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_item_id uuid := nullif(p_payload ->> 'stock_item_id', '')::uuid;
  v_label text := nullif(btrim(p_payload ->> 'label'), '');
  v_unit text;
  v_item public.stock_items;
  v_row public.shopping_items;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.shopping_items where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  if v_item_id is not null then
    v_item := private.active_stock_item(v_item_id);
    if v_item.property_id <> v_property then perform private.fail('NOT_FOUND'); end if;
    if exists (select 1 from public.shopping_items
               where stock_item_id = v_item_id and state in ('to_buy', 'bought')) then
      perform private.fail('ALREADY_LISTED');
    end if;
    v_unit := v_item.unit;
    v_label := null;
  else
    perform private.require_text(v_label, 'NAME_REQUIRED');
    v_unit := private.require_unit(coalesce(nullif(p_payload ->> 'unit', ''), 'unit'));
  end if;

  insert into public.shopping_items
    (property_id, client_op_id, stock_item_id, label, wanted_quantity, unit, priority, note,
     created_by, updated_by)
  values (
    v_property, p_client_op_id, v_item_id, v_label,
    case when nullif(btrim(p_payload ->> 'wanted_quantity'), '') is not null
         then private.parse_quantity(p_payload ->> 'wanted_quantity', v_unit, false) end,
    v_unit, private.require_priority(p_payload ->> 'priority'),
    nullif(btrim(p_payload ->> 'note'), ''), auth.uid(), auth.uid())
  returning * into v_row;
  return v_row;
end $$;

-- p_changes: wanted_quantity ("" clears it), priority, note. Only for a line still open.
create function public.update_shopping_item(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.shopping_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.shopping_items;
begin
  v_row := private.open_shopping_item(p_id);
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  update public.shopping_items set
    wanted_quantity = case
      when not p_changes ? 'wanted_quantity' then wanted_quantity
      when nullif(btrim(p_changes ->> 'wanted_quantity'), '') is null then null
      else private.parse_quantity(p_changes ->> 'wanted_quantity', unit, false) end,
    priority = case when p_changes ? 'priority'
                    then private.require_priority(p_changes ->> 'priority') else priority end,
    note = case when p_changes ? 'note' then nullif(btrim(p_changes ->> 'note'), '') else note end,
    updated_by = auth.uid()
  where id = p_id
  returning * into v_row;
  return v_row;
end $$;

-- to_buy <-> bought, and either to cancelled (taken off the list, kept in the history).
-- Received and cancelled lines stay as they are.
create function public.set_shopping_state(p_id uuid, p_state text, p_expected_version int)
returns public.shopping_items
language plpgsql security definer set search_path = '' as $$
declare v_row public.shopping_items;
begin
  v_row := private.open_shopping_item(p_id);
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  if coalesce(p_state, '') not in ('to_buy', 'bought', 'cancelled') then
    perform private.fail('STATE_INVALID');
  end if;
  if p_state = v_row.state then
    return v_row;
  end if;
  update public.shopping_items set state = p_state, updated_by = auth.uid()
  where id = p_id
  returning * into v_row;
  return v_row;
end $$;

-- Lot 4's lines, now with the list: a line may name the shopping line it settles
-- (shopping_item_id). A product line brings the product in; a free line of the list has no
-- product and only leaves the list. Each settled line is marked received with the reception.
-- p_lines: [{stock_item_id, quantity, shopping_item_id}], at least one.
create or replace function private.receive_lines(
  p_property uuid, p_expense_id uuid, p_date date, p_note text, p_lines jsonb, p_client_op_id uuid)
returns public.stock_receptions
language plpgsql security definer set search_path = '' as $$
declare
  v_reception public.stock_receptions;
  v_line jsonb;
  v_item public.stock_items;
  v_shopping public.shopping_items;
  v_item_id uuid;
  v_quantity numeric;
  v_before numeric;
begin
  if jsonb_typeof(p_lines) is distinct from 'array' or jsonb_array_length(p_lines) = 0 then
    perform private.fail('LINES_REQUIRED');
  end if;
  if (select count(distinct l ->> 'stock_item_id') from jsonb_array_elements(p_lines) l)
       <> (select count(l ->> 'stock_item_id') from jsonb_array_elements(p_lines) l)
     or (select count(distinct l ->> 'shopping_item_id') from jsonb_array_elements(p_lines) l)
       <> (select count(l ->> 'shopping_item_id') from jsonb_array_elements(p_lines) l) then
    perform private.fail('ITEM_REPEATED');
  end if;
  if p_date is null then perform private.fail('DATE_REQUIRED'); end if;
  if p_date > private.villa_today(p_property) then perform private.fail('DATE_IN_FUTURE'); end if;

  insert into public.stock_receptions
    (property_id, client_op_id, expense_id, reception_date, note, created_by)
  values (p_property, p_client_op_id, p_expense_id, p_date, nullif(btrim(p_note), ''), auth.uid())
  returning * into v_reception;

  for v_line in select * from jsonb_array_elements(p_lines) loop
    v_item_id := nullif(v_line ->> 'stock_item_id', '')::uuid;

    if nullif(v_line ->> 'shopping_item_id', '') is not null then
      v_shopping := private.open_shopping_item((v_line ->> 'shopping_item_id')::uuid);
      if v_shopping.property_id <> p_property
         or v_shopping.stock_item_id is distinct from v_item_id then
        perform private.fail('NOT_FOUND');
      end if;
      update public.shopping_items
        set state = 'received', reception_id = v_reception.id, updated_by = auth.uid()
      where id = v_shopping.id;
    elsif v_item_id is null then
      perform private.fail('LINES_REQUIRED');
    end if;

    if v_item_id is not null then
      v_item := private.active_stock_item(v_item_id);
      -- A product of another villa is as unknown as a missing one.
      if v_item.property_id <> p_property then perform private.fail('NOT_FOUND'); end if;
      v_quantity := private.parse_quantity(v_line ->> 'quantity', v_item.unit, false);
      v_before := private.stock_quantity(v_item.id);
      insert into public.stock_movements
        (property_id, stock_item_id, kind, reason, direction, quantity, quantity_before,
         quantity_after, movement_date, expense_id, reception_id, created_by)
      values (p_property, v_item.id, 'in', 'purchase', 'in', v_quantity, v_before,
              v_before + v_quantity, p_date, p_expense_id, v_reception.id, auth.uid());
    end if;
  end loop;
  return v_reception;
end $$;

revoke execute on function private.open_shopping_item(uuid) from public;
revoke execute on function private.receive_lines(uuid, uuid, date, text, jsonb, uuid) from public;
grant execute on function public.add_shopping_item(jsonb, uuid),
  public.update_shopping_item(uuid, jsonb, int),
  public.set_shopping_state(uuid, text, int) to authenticated;
