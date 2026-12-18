-- Stock events join the shared history (spec Stocks section 2), in the same neutral journal.
-- Apps before 0.8 stop on an entity type they do not know: publish the app that skips them
-- before anyone records stock (docs/DATABASE.md, "Module Stocks").

alter table public.activity_logs drop constraint activity_logs_entity_type_check;
alter table public.activity_logs add constraint activity_logs_entity_type_check check (entity_type in (
  'expense', 'cashbox_transaction', 'reimbursement',
  'stock_item', 'stock_movement', 'stock_reception', 'shopping_item'));

alter table public.activity_logs drop constraint activity_logs_action_check;
alter table public.activity_logs add constraint activity_logs_action_check
  check (action in ('create', 'update', 'void', 'archive'));

-- Reads every column through jsonb: the four tables do not share their columns.
create function private.log_stock_activity() returns trigger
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
  if v_type = 'stock_movement' and v_row ->> 'reception_id' is not null then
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

create trigger log_activity after insert or update on public.stock_items
  for each row execute function private.log_stock_activity('stock_item');
create trigger log_activity after insert on public.stock_movements
  for each row execute function private.log_stock_activity('stock_movement');
create trigger log_activity after insert on public.stock_receptions
  for each row execute function private.log_stock_activity('stock_reception');
create trigger log_activity after insert or update on public.shopping_items
  for each row execute function private.log_stock_activity('shopping_item');
