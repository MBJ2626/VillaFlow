-- Stock module, lot 3: entries, exits, adjustments and their reversal.
-- A movement is never changed: a mistake is undone by a reversal that names it.

create function private.stock_quantity(p_item_id uuid) returns numeric
language sql stable security definer set search_path = '' as $$
  select coalesce(sum(case direction when 'in' then quantity else -quantity end), 0)
  from public.stock_movements where stock_item_id = p_item_id
$$;

-- The villa of a product the caller belongs to, locked; NOT_FOUND for any other.
create function private.lock_stock_villa(p_item_id uuid) returns uuid
language plpgsql security definer set search_path = '' as $$
declare v_property uuid;
begin
  select property_id into v_property from public.stock_items where id = p_item_id;
  if v_property is null or private.member_role(v_property) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_property);
  return v_property;
end $$;

-- p_payload: stock_item_id, kind (in, out, adjustment), reason, movement_date, comment, and
-- quantity for an entry or an exit, counted_quantity (what is really there) for an adjustment.
create function public.record_stock_movement(p_payload jsonb, p_client_op_id uuid)
returns public.stock_movements
language plpgsql security definer set search_path = '' as $$
declare
  v_item_id uuid := (p_payload ->> 'stock_item_id')::uuid;
  v_property uuid;
  v_item public.stock_items;
  v_kind text := p_payload ->> 'kind';
  v_reason text := p_payload ->> 'reason';
  v_date date := (p_payload ->> 'movement_date')::date;
  v_comment text := nullif(btrim(p_payload ->> 'comment'), '');
  v_before numeric;
  v_quantity numeric;
  v_counted numeric;
  v_direction text;
  v_row public.stock_movements;
begin
  v_property := private.lock_stock_villa(v_item_id);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.stock_movements where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  v_item := private.active_stock_item(v_item_id);
  if coalesce(v_kind, '') not in ('in', 'out', 'adjustment') then perform private.fail('TYPE_INVALID'); end if;
  if v_reason is null or not (
       -- A purchase comes in with its expense (create_stock_purchase, receive_stock_purchase).
       (v_kind = 'in' and v_reason in ('restock', 'return'))
    or (v_kind = 'out' and v_reason in ('consumption', 'damaged', 'other'))
    or (v_kind = 'adjustment' and v_reason in ('count', 'entry_error', 'difference'))) then
    perform private.fail('REASON_INVALID');
  end if;
  if v_date is null then perform private.fail('DATE_REQUIRED'); end if;
  if v_date > private.villa_today(v_property) then perform private.fail('DATE_IN_FUTURE'); end if;

  v_before := private.stock_quantity(v_item_id);
  if v_kind = 'adjustment' then
    perform private.require_text(v_comment, 'REASON_REQUIRED');
    v_counted := private.parse_quantity(p_payload ->> 'counted_quantity', v_item.unit, true);
    if v_counted = v_before then perform private.fail('QUANTITY_UNCHANGED'); end if;
    v_direction := case when v_counted > v_before then 'in' else 'out' end;
    v_quantity := abs(v_counted - v_before);
  else
    v_quantity := private.parse_quantity(p_payload ->> 'quantity', v_item.unit, false);
    v_direction := v_kind;
    if v_kind = 'out' and v_quantity > v_before then perform private.fail('STOCK_INSUFFICIENT'); end if;
  end if;

  insert into public.stock_movements
    (property_id, client_op_id, stock_item_id, kind, reason, direction, quantity, quantity_before,
     quantity_after, movement_date, comment, created_by)
  values (v_property, p_client_op_id, v_item_id, v_kind, v_reason, v_direction, v_quantity, v_before,
          v_before + case v_direction when 'in' then v_quantity else -v_quantity end,
          v_date, v_comment, auth.uid())
  returning * into v_row;
  return v_row;
end $$;

-- Undoes a movement with the opposite one, dated today, with the reason given.
create function public.reverse_stock_movement(p_id uuid, p_reason text, p_client_op_id uuid)
returns public.stock_movements
language plpgsql security definer set search_path = '' as $$
declare
  v_original public.stock_movements;
  v_property uuid;
  v_before numeric;
  v_direction text;
  v_row public.stock_movements;
begin
  select * into v_original from public.stock_movements where id = p_id;
  if not found then perform private.fail('NOT_FOUND'); end if;
  v_property := private.lock_stock_villa(v_original.stock_item_id);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.stock_movements where client_op_id = p_client_op_id;
  if found then
    if v_row.reverses_id is distinct from p_id then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  perform private.active_stock_item(v_original.stock_item_id);
  perform private.require_text(p_reason, 'REASON_REQUIRED');
  if v_original.reason = 'reversal' then perform private.fail('MOVEMENT_NOT_REVERSIBLE'); end if;
  -- Received with a purchase: it is undone with the reception (lot 5).
  if v_original.reception_id is not null then perform private.fail('GENERATED_MOVEMENT'); end if;
  if exists (select 1 from public.stock_movements where reverses_id = p_id) then
    perform private.fail('ALREADY_VOIDED');
  end if;

  v_before := private.stock_quantity(v_original.stock_item_id);
  v_direction := case v_original.direction when 'in' then 'out' else 'in' end;
  if v_direction = 'out' and v_original.quantity > v_before then
    perform private.fail('STOCK_INSUFFICIENT');
  end if;

  insert into public.stock_movements
    (property_id, client_op_id, stock_item_id, kind, reason, direction, quantity, quantity_before,
     quantity_after, movement_date, comment, reverses_id, created_by)
  values (v_property, p_client_op_id, v_original.stock_item_id,
          case v_original.kind when 'adjustment' then 'adjustment' else v_direction end,
          'reversal', v_direction, v_original.quantity, v_before,
          v_before + case v_direction when 'in' then v_original.quantity else -v_original.quantity end,
          private.villa_today(v_property), btrim(p_reason), p_id, auth.uid())
  returning * into v_row;
  return v_row;
end $$;

grant execute on function
  public.record_stock_movement(jsonb, uuid),
  public.reverse_stock_movement(uuid, text, uuid)
to authenticated;
