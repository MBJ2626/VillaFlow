-- Shared history, written only by triggers.

create function private.log_activity() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_type text := tg_argv[0];
  -- Technical columns that mean nothing to a reader.
  v_hidden text[] := array['version', 'updated_at', 'created_at', 'client_op_id'];
  v_new jsonb := to_jsonb(new) - v_hidden;
  v_old jsonb;
  v_action text := 'create';
begin
  -- Generated cash entries are already covered by their expense or reimbursement.
  -- Nested test: PL/pgSQL resolves every "new" column of an expression up front.
  if v_type = 'cashbox_transaction' then
    if num_nonnulls(new.expense_id, new.reimbursement_id, new.reverses_id) > 0 then
      return null;
    end if;
  end if;

  if tg_op = 'UPDATE' then
    select jsonb_object_agg(o.key, o.value), jsonb_object_agg(o.key, v_new -> o.key)
      into v_old, v_new
    from jsonb_each(to_jsonb(old) - v_hidden) o
    where o.value is distinct from v_new -> o.key;
    if v_old is null then
      return null;
    end if;
    v_action := case when old.status = 'active' and new.status = 'voided'
                     then 'void' else 'update' end;
  end if;

  insert into public.activity_logs
    (property_id, actor_id, entity_type, entity_id, action, old_values, new_values, reason)
  values (new.property_id, coalesce(auth.uid(), new.created_by), v_type, new.id, v_action,
          v_old, v_new, case when v_action = 'void' then new.void_reason end);
  return null;
end $$;

create trigger log_activity after insert or update on public.expenses
  for each row execute function private.log_activity('expense');
create trigger log_activity after insert or update on public.cashbox_transactions
  for each row execute function private.log_activity('cashbox_transaction');
create trigger log_activity after insert or update on public.reimbursements
  for each row execute function private.log_activity('reimbursement');
