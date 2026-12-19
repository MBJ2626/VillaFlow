-- Decision of Benja (18/12/2026): a preparation leaves one line in the shared history, "Villa prête",
-- instead of one line per ticked task. Who did a task stays on the task (done_by, done_at) and who
-- closed the preparation on the session (closed_by, closed_at): the preparation itself tells the detail.
-- A reopening keeps its line too, so that an earlier "Villa prête" is never left standing alone.

drop trigger log_activity on public.prep_tasks;

create or replace function private.log_prep_activity() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_action text;
begin
  if tg_op <> 'UPDATE' or new.state is not distinct from old.state then
    return null;
  end if;
  v_action := case new.state when 'ready' then 'close' else 'reopen' end;

  insert into public.activity_logs
    (property_id, actor_id, entity_type, entity_id, action, old_values, new_values)
  values (new.property_id, coalesce(auth.uid(), new.updated_by), 'prep_session', new.id, v_action,
          jsonb_build_object('state', old.state),
          jsonb_build_object('state', new.state, 'title', new.title, 'checkin_date', new.checkin_date));
  return null;
end $$;

drop trigger log_activity on public.prep_sessions;
create trigger log_activity after update of state on public.prep_sessions
  for each row execute function private.log_prep_activity();

revoke all on all functions in schema private from public, anon;
