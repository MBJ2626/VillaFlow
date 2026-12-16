-- Cashbox helpers and manual cash movements.

-- numeric(12,3) would round silently, so extra decimals are refused here.
create function private.parse_amount(p_text text) returns numeric
language plpgsql set search_path = '' as $$
declare v numeric;
begin
  begin
    v := p_text::numeric;
  exception when others then
    perform private.fail('AMOUNT_INVALID');
  end;
  if v is null or v = 'NaN' or v <= 0 or v >= 1000000000 or v <> round(v, 3) then
    perform private.fail('AMOUNT_INVALID');
  end if;
  return v;
end $$;

create function private.require_text(p_text text, p_code text) returns text
language plpgsql set search_path = '' as $$
begin
  if btrim(coalesce(p_text, '')) = '' then perform private.fail(p_code); end if;
  return btrim(p_text);
end $$;

create function private.require_editable(p_changes jsonb, p_allowed text[]) returns void
language plpgsql set search_path = '' as $$
begin
  if jsonb_typeof(p_changes) is distinct from 'object' or p_changes = '{}'::jsonb then
    perform private.fail('CHANGES_REQUIRED');
  end if;
  if p_changes - p_allowed <> '{}'::jsonb then
    perform private.fail('FIELD_NOT_EDITABLE');
  end if;
end $$;

create function private.villa_today(p_property_id uuid) returns date
language sql stable security definer set search_path = '' as $$
  select (now() at time zone timezone)::date from public.properties where id = p_property_id
$$;

-- Call only while holding the villa lock.
create function private.require_cash(p_property_id uuid, p_amount numeric) returns void
language plpgsql security definer set search_path = '' as $$
declare v_balance numeric;
begin
  select coalesce(sum(case direction when 'in' then amount else -amount end), 0)
    into v_balance
  from public.cashbox_transactions
  where property_id = p_property_id and status = 'active';
  if v_balance < p_amount then perform private.fail('INSUFFICIENT_CASH'); end if;
end $$;

-- Compensates the cash outflow still in force for an expense or a reimbursement.
-- The original entry stays active: entry and counter-entry cancel each other out.
create function private.reverse_cash_out(
  p_expense_id uuid, p_reimbursement_id uuid, p_note text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_out public.cashbox_transactions;
begin
  select * into strict v_out from public.cashbox_transactions t
  where t.direction = 'out' and t.type in ('expense', 'reimbursement')
    and (t.expense_id = p_expense_id or t.reimbursement_id = p_reimbursement_id)
    and not exists (select 1 from public.cashbox_transactions r where r.reverses_id = t.id);
  insert into public.cashbox_transactions
    (property_id, type, direction, amount, transaction_date, note,
     expense_id, reimbursement_id, reverses_id, created_by)
  values (v_out.property_id, 'adjustment', 'in', v_out.amount,
          private.villa_today(v_out.property_id), p_note,
          v_out.expense_id, v_out.reimbursement_id, v_out.id, auth.uid());
end $$;

create function public.create_cash_movement(p_payload jsonb, p_client_op_id uuid)
returns public.cashbox_transactions
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_type text := p_payload ->> 'type';
  v_direction text := 'in';
  v_amount numeric;
  v_date date := (p_payload ->> 'transaction_date')::date;
  v_note text := nullif(btrim(p_payload ->> 'note'), '');
  v_row public.cashbox_transactions;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.cashbox_transactions where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  if v_type is null
     or v_type not in ('opening_balance', 'top_up', 'other_income', 'adjustment') then
    perform private.fail('TYPE_INVALID');
  end if;
  v_amount := private.parse_amount(p_payload ->> 'amount');
  if v_date is null then perform private.fail('DATE_REQUIRED'); end if;
  if v_type in ('other_income', 'adjustment') then
    perform private.require_text(v_note, 'REASON_REQUIRED');
  end if;
  if v_type = 'adjustment' then
    v_direction := p_payload ->> 'direction';
    if v_direction is null or v_direction not in ('in', 'out') then
      perform private.fail('DIRECTION_INVALID');
    end if;
    if v_direction = 'out' then perform private.require_cash(v_property, v_amount); end if;
  end if;
  if v_type = 'opening_balance' and exists (
    select 1 from public.cashbox_transactions
    where property_id = v_property and type = 'opening_balance' and status = 'active') then
    perform private.fail('OPENING_BALANCE_EXISTS');
  end if;

  insert into public.cashbox_transactions
    (property_id, client_op_id, type, direction, amount, transaction_date, note, created_by)
  values (v_property, p_client_op_id, v_type, v_direction, v_amount, v_date, v_note, auth.uid())
  returning * into v_row;
  return v_row;
end $$;

-- Locks the villa, then returns the manual movement, ready to change.
create function private.manual_movement(p_id uuid) returns public.cashbox_transactions
language plpgsql security definer set search_path = '' as $$
declare v_row public.cashbox_transactions;
begin
  select * into v_row from public.cashbox_transactions where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.cashbox_transactions where id = p_id;
  if num_nonnulls(v_row.expense_id, v_row.reimbursement_id, v_row.reverses_id) > 0 then
    perform private.fail('GENERATED_MOVEMENT');
  end if;
  if v_row.status = 'voided' then perform private.fail('ALREADY_VOIDED'); end if;
  return v_row;
end $$;

-- Descriptive fields only. To correct an amount, void the movement and create it again.
create function public.update_cash_movement(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.cashbox_transactions
language plpgsql security definer set search_path = '' as $$
declare v_row public.cashbox_transactions;
begin
  v_row := private.manual_movement(p_id);
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  perform private.require_editable(p_changes, array['transaction_date', 'note']);
  if p_changes ? 'transaction_date' then
    v_row.transaction_date := (p_changes ->> 'transaction_date')::date;
    if v_row.transaction_date is null then perform private.fail('DATE_REQUIRED'); end if;
  end if;
  if p_changes ? 'note' then
    v_row.note := nullif(btrim(p_changes ->> 'note'), '');
    if v_row.type in ('other_income', 'adjustment') then
      perform private.require_text(v_row.note, 'REASON_REQUIRED');
    end if;
  end if;
  update public.cashbox_transactions
  set transaction_date = v_row.transaction_date, note = v_row.note
  where id = p_id returning * into v_row;
  return v_row;
end $$;

create function public.void_cash_movement(p_id uuid, p_reason text)
returns public.cashbox_transactions
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.cashbox_transactions;
  v_reason text := private.require_text(p_reason, 'REASON_REQUIRED');
begin
  v_row := private.manual_movement(p_id);
  if v_row.direction = 'in' then
    perform private.require_cash(v_row.property_id, v_row.amount);
  end if;
  update public.cashbox_transactions set status = 'voided', void_reason = v_reason
  where id = p_id returning * into v_row;
  return v_row;
end $$;

revoke all on all functions in schema private from public, anon;
revoke all on function
  public.create_cash_movement(jsonb, uuid), public.update_cash_movement(uuid, jsonb, int),
  public.void_cash_movement(uuid, text)
from public, anon;
grant execute on function
  public.create_cash_movement(jsonb, uuid), public.update_cash_movement(uuid, jsonb, int),
  public.void_cash_movement(uuid, text)
to authenticated;
