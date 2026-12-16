-- Reimbursements of personal advances. A reimbursement is never an expense.

create function private.active_reimbursement(p_id uuid) returns public.reimbursements
language plpgsql security definer set search_path = '' as $$
declare v_row public.reimbursements;
begin
  select * into v_row from public.reimbursements where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.reimbursements where id = p_id;
  if v_row.status = 'voided' then perform private.fail('ALREADY_VOIDED'); end if;
  return v_row;
end $$;

-- p_allocations: [{"advance_id": uuid, "amount": "12.500"}, ...]
create function public.create_reimbursement(
  p_payload jsonb, p_allocations jsonb, p_client_op_id uuid)
returns public.reimbursements
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_source text := p_payload ->> 'payment_source';
  v_date date := (p_payload ->> 'payment_date')::date;
  v_amount numeric;
  v_total numeric := 0;
  v_item jsonb;
  v_part numeric;
  v_advance public.personal_advances;
  v_row public.reimbursements;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.reimbursements where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  if v_source is null or v_source not in ('cashbox', 'owner_direct') then
    perform private.fail('PAYMENT_SOURCE_INVALID');
  end if;
  if v_date is null then perform private.fail('DATE_REQUIRED'); end if;
  v_amount := private.parse_amount(p_payload ->> 'amount');
  if jsonb_typeof(p_allocations) is distinct from 'array'
     or jsonb_array_length(p_allocations) = 0 then
    perform private.fail('ALLOCATIONS_REQUIRED');
  end if;

  insert into public.reimbursements
    (property_id, client_op_id, amount, payment_source, payment_date, payment_method, note,
     created_by)
  values (v_property, p_client_op_id, v_amount, v_source, v_date,
          p_payload ->> 'payment_method', nullif(btrim(p_payload ->> 'note'), ''), auth.uid())
  returning * into v_row;

  for v_item in select value from jsonb_array_elements(p_allocations) loop
    v_part := private.parse_amount(v_item ->> 'amount');
    select * into v_advance from public.personal_advances
    where id = (v_item ->> 'advance_id')::uuid and property_id = v_property
      and status = 'active';
    if not found then perform private.fail('ADVANCE_INVALID'); end if;
    if exists (select 1 from public.reimbursement_allocations
               where reimbursement_id = v_row.id and personal_advance_id = v_advance.id) then
      perform private.fail('ADVANCE_DUPLICATED');
    end if;
    if v_part > v_advance.amount - private.advance_allocated(v_advance.id) then
      perform private.fail('ALLOCATION_EXCEEDS_REMAINING');
    end if;
    insert into public.reimbursement_allocations
      (property_id, reimbursement_id, personal_advance_id, allocated_amount)
    values (v_property, v_row.id, v_advance.id, v_part);
    v_total := v_total + v_part;
  end loop;
  if v_total <> v_amount then perform private.fail('ALLOCATIONS_MISMATCH'); end if;

  if v_source = 'cashbox' then
    perform private.require_cash(v_property, v_amount);
    insert into public.cashbox_transactions
      (property_id, type, direction, amount, transaction_date, reimbursement_id, created_by)
    values (v_property, 'reimbursement', 'out', v_amount, v_date, v_row.id, auth.uid());
  end if;
  return v_row;
end $$;

-- Descriptive fields only. To correct an amount, void the reimbursement and create it again.
create function public.update_reimbursement(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.reimbursements
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.reimbursements;
  v_old_date date;
begin
  v_row := private.active_reimbursement(p_id);
  v_old_date := v_row.payment_date;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  perform private.require_editable(p_changes, array['payment_date', 'payment_method', 'note']);
  if p_changes ? 'payment_date' then
    v_row.payment_date := (p_changes ->> 'payment_date')::date;
    if v_row.payment_date is null then perform private.fail('DATE_REQUIRED'); end if;
  end if;
  if p_changes ? 'payment_method' then
    v_row.payment_method := p_changes ->> 'payment_method';
  end if;
  if p_changes ? 'note' then v_row.note := nullif(btrim(p_changes ->> 'note'), ''); end if;

  update public.reimbursements
  set payment_date = v_row.payment_date, payment_method = v_row.payment_method, note = v_row.note
  where id = p_id returning * into v_row;
  if v_row.payment_date <> v_old_date then
    update public.cashbox_transactions set transaction_date = v_row.payment_date
    where reimbursement_id = p_id and type = 'reimbursement';
  end if;
  return v_row;
end $$;

create function public.void_reimbursement(p_id uuid, p_reason text)
returns public.reimbursements
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.reimbursements;
  v_reason text := private.require_text(p_reason, 'REASON_REQUIRED');
begin
  v_row := private.active_reimbursement(p_id);
  update public.reimbursement_allocations set is_active = false where reimbursement_id = p_id;
  if v_row.payment_source = 'cashbox' then
    perform private.reverse_cash_out(null, p_id, v_reason);
  end if;
  update public.reimbursements set status = 'voided', void_reason = v_reason
  where id = p_id returning * into v_row;
  return v_row;
end $$;

revoke all on all functions in schema private from public, anon;
revoke all on function
  public.create_reimbursement(jsonb, jsonb, uuid),
  public.update_reimbursement(uuid, jsonb, int), public.void_reimbursement(uuid, text)
from public, anon;
grant execute on function
  public.create_reimbursement(jsonb, jsonb, uuid),
  public.update_reimbursement(uuid, jsonb, int), public.void_reimbursement(uuid, text)
to authenticated;
