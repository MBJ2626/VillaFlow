-- Preparations join the shared history, in the same neutral journal. App 0.8.0 already skips an
-- entity type or an action it does not know (ChangeRow.toDomain), so these lines cannot stop it.

alter table public.activity_logs drop constraint activity_logs_entity_type_check;
alter table public.activity_logs add constraint activity_logs_entity_type_check check (entity_type in (
  'expense', 'cashbox_transaction', 'reimbursement',
  'stock_item', 'stock_movement', 'stock_reception', 'shopping_item',
  'prep_session', 'prep_task'));

alter table public.activity_logs drop constraint activity_logs_action_check;
alter table public.activity_logs add constraint activity_logs_action_check
  check (action in ('create', 'update', 'void', 'archive', 'close', 'reopen'));

create function private.log_prep_activity() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_type text := tg_argv[0];
  v_hidden text[] := array['version', 'updated_at', 'created_at', 'client_op_id', 'updated_by',
                           'done_by', 'done_at', 'closed_by', 'closed_at'];
  v_row jsonb := to_jsonb(new);
  v_new jsonb := to_jsonb(new) - v_hidden;
  v_old jsonb;
  v_action text := 'create';
begin
  -- The tasks copied from the checklist are told by the start of the preparation.
  if tg_op = 'INSERT' and v_type = 'prep_task' and v_row ->> 'client_op_id' is null then
    return null;
  end if;

  if tg_op = 'UPDATE' then
    select jsonb_object_agg(o.key, o.value), jsonb_object_agg(o.key, v_new -> o.key)
      into v_old, v_new
    from jsonb_each(to_jsonb(old) - v_hidden) o
    where o.value is distinct from v_new -> o.key;
    if v_old is null then
      return null;
    end if;
    v_action := case
      when v_type = 'prep_session' and v_new ->> 'state' = 'ready' then 'close'
      when v_type = 'prep_session' and v_new ->> 'state' = 'in_progress' then 'reopen'
      else 'update' end;
  end if;

  insert into public.activity_logs
    (property_id, actor_id, entity_type, entity_id, action, old_values, new_values)
  values ((v_row ->> 'property_id')::uuid,
          coalesce(auth.uid(), (v_row ->> 'updated_by')::uuid, (v_row ->> 'created_by')::uuid),
          v_type, (v_row ->> 'id')::uuid, v_action, v_old, v_new);
  return null;
end $$;

create trigger log_activity after insert or update on public.prep_sessions
  for each row execute function private.log_prep_activity('prep_session');
create trigger log_activity after insert or update on public.prep_tasks
  for each row execute function private.log_prep_activity('prep_task');

revoke all on all functions in schema private from public, anon;
