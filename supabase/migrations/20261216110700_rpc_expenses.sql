-- Expenses and their linked cash outflow or personal advance.

create function private.require_category(p_category_id uuid, p_property_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if not exists (select 1 from public.categories
                 where id = p_category_id and property_id = p_property_id) then
    perform private.fail('CATEGORY_INVALID');
  end if;
end $$;

create function private.advance_allocated(p_advance_id uuid) returns numeric
language sql stable security definer set search_path = '' as $$
  select coalesce(sum(allocated_amount), 0) from public.reimbursement_allocations
  where personal_advance_id = p_advance_id and is_active
$$;

-- Applies the effect of an expense's funding source (spec 4.1).
create function private.apply_funding(p_expense public.expenses) returns void
language plpgsql security definer set search_path = '' as $$
declare v_manager uuid;
begin
  if p_expense.funding_source = 'cashbox' then
    perform private.require_cash(p_expense.property_id, p_expense.amount);
    insert into public.cashbox_transactions
      (property_id, type, direction, amount, transaction_date, expense_id, created_by)
    values (p_expense.property_id, 'expense', 'out', p_expense.amount,
            p_expense.expense_date, p_expense.id, auth.uid());

  elsif p_expense.funding_source = 'manager_personal' then
    -- The advance always belongs to the manager, even when the owner records it.
    select user_id into v_manager from public.property_members
    where property_id = p_expense.property_id and role = 'manager' and status = 'active';
    if v_manager is null then perform private.fail('NO_ACTIVE_MANAGER'); end if;
    insert into public.personal_advances (property_id, expense_id, manager_user_id, amount)
    values (p_expense.property_id, p_expense.id, v_manager, p_expense.amount)
    on conflict (expense_id) do update
      set status = 'active', amount = excluded.amount,
          manager_user_id = excluded.manager_user_id, updated_at = now();
  end if;
end $$;

-- Undoes that effect, for a void or a change of source.
create function private.revert_funding(p_expense public.expenses, p_note text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_advance uuid;
begin
  if p_expense.funding_source = 'cashbox' then
    perform private.reverse_cash_out(p_expense.id, null, p_note);
  elsif p_expense.funding_source = 'manager_personal' then
    select id into strict v_advance from public.personal_advances where expense_id = p_expense.id;
    if private.advance_allocated(v_advance) > 0 then
      perform private.fail('ADVANCE_ALREADY_REIMBURSED');
    end if;
    update public.personal_advances set status = 'voided', updated_at = now()
    where id = v_advance;
  end if;
end $$;

create function private.active_expense(p_id uuid) returns public.expenses
language plpgsql security definer set search_path = '' as $$
declare v_row public.expenses;
begin
  select * into v_row from public.expenses where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.expenses where id = p_id;
  if v_row.status = 'voided' then perform private.fail('ALREADY_VOIDED'); end if;
  return v_row;
end $$;

create function public.create_expense(p_payload jsonb, p_client_op_id uuid)
returns public.expenses
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_row public.expenses;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.expenses where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  perform private.require_category((p_payload ->> 'category_id')::uuid, v_property);
  if p_payload ->> 'expense_date' is null then perform private.fail('DATE_REQUIRED'); end if;
  if coalesce(p_payload ->> 'funding_source', '')
     not in ('cashbox', 'manager_personal', 'owner_direct') then
    perform private.fail('FUNDING_SOURCE_INVALID');
  end if;

  insert into public.expenses
    (property_id, client_op_id, category_id, title, description, amount, expense_date,
     funding_source, supplier, payment_method, created_by)
  values (
    v_property, p_client_op_id, (p_payload ->> 'category_id')::uuid,
    private.require_text(p_payload ->> 'title', 'TITLE_REQUIRED'),
    nullif(btrim(p_payload ->> 'description'), ''),
    private.parse_amount(p_payload ->> 'amount'),
    (p_payload ->> 'expense_date')::date,
    p_payload ->> 'funding_source',
    nullif(btrim(p_payload ->> 'supplier'), ''),
    p_payload ->> 'payment_method', auth.uid())
  returning * into v_row;
  perform private.apply_funding(v_row);
  return v_row;
end $$;

create function public.update_expense(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.expenses
language plpgsql security definer set search_path = '' as $$
declare
  v_old public.expenses;
  v_new public.expenses;
  v_advance public.personal_advances;
begin
  v_old := private.active_expense(p_id);
  if v_old.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  perform private.require_editable(p_changes, array['title', 'category_id', 'supplier',
    'description', 'expense_date', 'payment_method', 'amount', 'funding_source']);

  v_new := v_old;
  if p_changes ? 'title' then
    v_new.title := private.require_text(p_changes ->> 'title', 'TITLE_REQUIRED');
  end if;
  if p_changes ? 'category_id' then
    v_new.category_id := (p_changes ->> 'category_id')::uuid;
    perform private.require_category(v_new.category_id, v_old.property_id);
  end if;
  if p_changes ? 'supplier' then
    v_new.supplier := nullif(btrim(p_changes ->> 'supplier'), '');
  end if;
  if p_changes ? 'description' then
    v_new.description := nullif(btrim(p_changes ->> 'description'), '');
  end if;
  if p_changes ? 'payment_method' then
    v_new.payment_method := p_changes ->> 'payment_method';
  end if;
  if p_changes ? 'expense_date' then
    v_new.expense_date := (p_changes ->> 'expense_date')::date;
    if v_new.expense_date is null then perform private.fail('DATE_REQUIRED'); end if;
  end if;
  if p_changes ? 'amount' then
    v_new.amount := private.parse_amount(p_changes ->> 'amount');
  end if;
  if p_changes ? 'funding_source' then
    v_new.funding_source := p_changes ->> 'funding_source';
    if coalesce(v_new.funding_source, '')
       not in ('cashbox', 'manager_personal', 'owner_direct') then
      perform private.fail('FUNDING_SOURCE_INVALID');
    end if;
  end if;

  update public.expenses set
    title = v_new.title, category_id = v_new.category_id, supplier = v_new.supplier,
    description = v_new.description, payment_method = v_new.payment_method,
    expense_date = v_new.expense_date, amount = v_new.amount,
    funding_source = v_new.funding_source
  where id = p_id returning * into v_new;

  if v_new.funding_source <> v_old.funding_source then
    perform private.revert_funding(v_old, 'Changement de source de la dépense');
    perform private.apply_funding(v_new);

  elsif v_new.funding_source = 'cashbox'
        and (v_new.amount, v_new.expense_date) <> (v_old.amount, v_old.expense_date) then
    if v_new.amount > v_old.amount then
      perform private.require_cash(v_old.property_id, v_new.amount - v_old.amount);
    end if;
    update public.cashbox_transactions t
    set amount = v_new.amount, transaction_date = v_new.expense_date
    where t.expense_id = p_id and t.type = 'expense'
      and not exists (select 1 from public.cashbox_transactions r where r.reverses_id = t.id);

  elsif v_new.funding_source = 'manager_personal' and v_new.amount <> v_old.amount then
    select * into strict v_advance from public.personal_advances where expense_id = p_id;
    if v_new.amount < private.advance_allocated(v_advance.id) then
      perform private.fail('AMOUNT_BELOW_REIMBURSED');
    end if;
    update public.personal_advances set amount = v_new.amount, updated_at = now()
    where id = v_advance.id;
  end if;
  return v_new;
end $$;

create function public.void_expense(p_id uuid, p_reason text)
returns public.expenses
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.expenses;
  v_reason text := private.require_text(p_reason, 'REASON_REQUIRED');
begin
  v_row := private.active_expense(p_id);
  perform private.revert_funding(v_row, v_reason);
  update public.expenses
  set status = 'voided', void_reason = v_reason, voided_by = auth.uid(), voided_at = now()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

revoke all on all functions in schema private from public, anon;
revoke all on function
  public.create_expense(jsonb, uuid), public.update_expense(uuid, jsonb, int),
  public.void_expense(uuid, text)
from public, anon;
grant execute on function
  public.create_expense(jsonb, uuid), public.update_expense(uuid, jsonb, int),
  public.void_expense(uuid, text)
to authenticated;
