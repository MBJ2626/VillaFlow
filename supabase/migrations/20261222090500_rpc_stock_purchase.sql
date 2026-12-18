-- Stock module, lot 4: purchases received into the stock, tied to their expense.
-- The money lives only in the expense (one cash outflow or one advance at most); the
-- movements of a reception carry no amount and never touch the cashbox or the advances.

-- Adds one reception and an entry per line. The caller holds the villa's lock.
-- p_lines: [{stock_item_id, quantity}], each product once, at least one.
create function private.receive_lines(
  p_property uuid, p_expense_id uuid, p_date date, p_note text, p_lines jsonb, p_client_op_id uuid)
returns public.stock_receptions
language plpgsql security definer set search_path = '' as $$
declare
  v_reception public.stock_receptions;
  v_line jsonb;
  v_item public.stock_items;
  v_quantity numeric;
  v_before numeric;
begin
  if jsonb_typeof(p_lines) is distinct from 'array' or jsonb_array_length(p_lines) = 0 then
    perform private.fail('LINES_REQUIRED');
  end if;
  if (select count(distinct l ->> 'stock_item_id') from jsonb_array_elements(p_lines) l)
     <> jsonb_array_length(p_lines) then
    perform private.fail('ITEM_REPEATED');
  end if;
  if p_date is null then perform private.fail('DATE_REQUIRED'); end if;
  if p_date > private.villa_today(p_property) then perform private.fail('DATE_IN_FUTURE'); end if;

  insert into public.stock_receptions
    (property_id, client_op_id, expense_id, reception_date, note, created_by)
  values (p_property, p_client_op_id, p_expense_id, p_date, nullif(btrim(p_note), ''), auth.uid())
  returning * into v_reception;

  for v_line in select * from jsonb_array_elements(p_lines) loop
    v_item := private.active_stock_item((v_line ->> 'stock_item_id')::uuid);
    -- A product of another villa is as unknown as a missing one.
    if v_item.property_id <> p_property then perform private.fail('NOT_FOUND'); end if;
    v_quantity := private.parse_quantity(v_line ->> 'quantity', v_item.unit, false);
    v_before := private.stock_quantity(v_item.id);
    insert into public.stock_movements
      (property_id, stock_item_id, kind, reason, direction, quantity, quantity_before,
       quantity_after, movement_date, expense_id, reception_id, created_by)
    values (p_property, v_item.id, 'in', 'purchase', 'in', v_quantity, v_before,
            v_before + v_quantity, p_date, p_expense_id, v_reception.id, auth.uid());
  end loop;
  return v_reception;
end $$;

-- A purchase entered once: one expense through the usual path (create_expense, so one cash
-- outflow or one advance at most) and the products it brought, dated like the expense.
-- p_expense: the payload of create_expense. p_client_op_id keys both the expense and the
-- reception: sent again, nothing is added.
create function public.create_stock_purchase(p_expense jsonb, p_lines jsonb, p_client_op_id uuid)
returns public.expenses
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_expense ->> 'property_id')::uuid;
  v_expense public.expenses;
  v_reception public.stock_receptions;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_reception from public.stock_receptions where client_op_id = p_client_op_id;
  if found then
    if v_reception.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    select * into strict v_expense from public.expenses where id = v_reception.expense_id;
    return v_expense;
  end if;
  if exists (select 1 from public.expenses where client_op_id = p_client_op_id) then
    perform private.fail('CLIENT_OP_ID_CONFLICT');
  end if;

  v_expense := public.create_expense(p_expense, p_client_op_id);
  perform private.receive_lines(v_property, v_expense.id, v_expense.expense_date, null,
                                p_lines, p_client_op_id);
  return v_expense;
end $$;

-- Products bought with an expense already entered: entries only, no money moves.
-- p_payload: reception_date, note, lines.
create function public.receive_stock_purchase(p_expense_id uuid, p_payload jsonb, p_client_op_id uuid)
returns public.stock_receptions
language plpgsql security definer set search_path = '' as $$
declare
  v_expense public.expenses;
  v_reception public.stock_receptions;
begin
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_reception from public.stock_receptions where client_op_id = p_client_op_id;
  if found then
    if v_reception.expense_id is distinct from p_expense_id
       or private.member_role(v_reception.property_id) is null then
      perform private.fail('CLIENT_OP_ID_CONFLICT');
    end if;
    return v_reception;
  end if;

  v_expense := private.active_expense(p_expense_id);
  return private.receive_lines(v_expense.property_id, v_expense.id,
                               (p_payload ->> 'reception_date')::date, p_payload ->> 'note',
                               p_payload -> 'lines', p_client_op_id);
end $$;

revoke execute on function private.receive_lines(uuid, uuid, date, text, jsonb, uuid) from public;
grant execute on function public.create_stock_purchase(jsonb, jsonb, uuid),
  public.receive_stock_purchase(uuid, jsonb, uuid) to authenticated;
