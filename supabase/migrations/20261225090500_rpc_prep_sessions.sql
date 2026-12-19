-- Preparations and their tasks (decisions of Benja, 18/12/2026, docs/PREPARATION.md).
-- Both members start a preparation, change its check-in and add tasks. Only the manager changes
-- the state of a task, flags it, writes its note, closes and reopens the preparation: the owner
-- follows it. Ticking needs the network: none of these RPCs is queued offline.

-- The check-in of the new tenant: the only deadline of a preparation, never in the past.
create function private.parse_checkin_date(p_text text, p_property_id uuid) returns date
language plpgsql security definer set search_path = '' as $$
declare v date;
begin
  if btrim(coalesce(p_text, '')) = '' then perform private.fail('CHECKIN_DATE_REQUIRED'); end if;
  begin
    v := p_text::date;
  exception when others then
    perform private.fail('DATE_INVALID');
  end;
  if v < private.villa_today(p_property_id) then perform private.fail('CHECKIN_DATE_PAST'); end if;
  return v;
end $$;

create function private.parse_checkin_time(p_text text) returns time
language plpgsql set search_path = '' as $$
begin
  if btrim(coalesce(p_text, '')) = '' then return null; end if;
  return p_text::time;
exception when others then
  perform private.fail('TIME_INVALID');
end $$;

create function private.require_manager(p_property_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if private.member_role(p_property_id) is distinct from 'manager' then
    perform private.fail('MANAGER_ONLY');
  end if;
end $$;

-- A preparation of a villa the caller belongs to, with the villa locked.
create function private.locked_prep_session(p_id uuid) returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_sessions;
begin
  select * into v_row from public.prep_sessions where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.prep_sessions where id = p_id;
  return v_row;
end $$;

-- A task the manager is about to change: its preparation must still be in progress.
create function private.task_for_manager(p_id uuid, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_tasks;
begin
  select * into v_row from public.prep_tasks where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  perform private.require_manager(v_row.property_id);
  select * into v_row from public.prep_tasks where id = p_id;
  if (select state from public.prep_sessions where id = v_row.session_id) <> 'in_progress' then
    perform private.fail('PREPARATION_CLOSED');
  end if;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  return v_row;
end $$;

create function public.start_preparation(p_payload jsonb, p_client_op_id uuid)
returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_row public.prep_sessions;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.prep_sessions where client_op_id = p_client_op_id;
  if found then
    if v_row.property_id <> v_property then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  if exists (select 1 from public.prep_sessions
             where property_id = v_property and state = 'in_progress') then
    perform private.fail('PREPARATION_ALREADY_OPEN');
  end if;

  insert into public.prep_sessions
    (property_id, client_op_id, title, checkin_date, checkin_time, note, created_by, updated_by)
  values (
    v_property, p_client_op_id,
    coalesce(nullif(btrim(p_payload ->> 'title'), ''), 'Préparation de la villa'),
    private.parse_checkin_date(p_payload ->> 'checkin_date', v_property),
    private.parse_checkin_time(p_payload ->> 'checkin_time'),
    nullif(btrim(p_payload ->> 'note'), ''),
    auth.uid(), auth.uid())
  returning * into v_row;

  -- The frozen copy: later changes to the checklist stay out of this preparation.
  insert into public.prep_tasks
    (property_id, session_id, checklist_item_id, zone, zone_order, sort_order, title, help,
     is_required, stock_item_id, created_by, updated_by)
  select v_property, v_row.id, i.id, i.zone, i.zone_order, i.sort_order, i.title, i.help,
         i.is_required, i.stock_item_id, auth.uid(), auth.uid()
  from public.prep_checklist_items i
  where i.property_id = v_property and i.is_active
  order by i.zone_order, i.sort_order;
  return v_row;
end $$;

create function public.update_preparation(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_sessions;
begin
  v_row := private.locked_prep_session(p_id);
  if v_row.state <> 'in_progress' then perform private.fail('PREPARATION_CLOSED'); end if;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  perform private.require_editable(p_changes, array['title', 'checkin_date', 'checkin_time', 'note']);

  if p_changes ? 'title' then
    v_row.title := coalesce(nullif(btrim(p_changes ->> 'title'), ''), 'Préparation de la villa');
  end if;
  if p_changes ? 'checkin_date' then
    v_row.checkin_date := private.parse_checkin_date(p_changes ->> 'checkin_date', v_row.property_id);
  end if;
  if p_changes ? 'checkin_time' then
    v_row.checkin_time := private.parse_checkin_time(p_changes ->> 'checkin_time');
  end if;
  if p_changes ? 'note' then v_row.note := nullif(btrim(p_changes ->> 'note'), ''); end if;

  update public.prep_sessions set
    title = v_row.title, checkin_date = v_row.checkin_date, checkin_time = v_row.checkin_time,
    note = v_row.note, updated_by = auth.uid()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

create function public.add_prep_task(p_payload jsonb, p_client_op_id uuid)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare
  v_session public.prep_sessions;
  v_zone text;
  v_row public.prep_tasks;
begin
  v_session := private.locked_prep_session((p_payload ->> 'session_id')::uuid);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  select * into v_row from public.prep_tasks where client_op_id = p_client_op_id;
  if found then
    if v_row.session_id <> v_session.id then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;
  if v_session.state <> 'in_progress' then perform private.fail('PREPARATION_CLOSED'); end if;

  v_zone := private.require_text(p_payload ->> 'zone', 'ZONE_REQUIRED');
  insert into public.prep_tasks
    (property_id, session_id, client_op_id, zone, zone_order, sort_order, title, help,
     is_required, note, created_by, updated_by)
  values (
    v_session.property_id, v_session.id, p_client_op_id, v_zone,
    coalesce(
      (select min(zone_order) from public.prep_tasks
       where session_id = v_session.id and lower(zone) = lower(v_zone)),
      (select max(zone_order) + 1 from public.prep_tasks where session_id = v_session.id),
      1),
    (select coalesce(max(sort_order), 0) + 1 from public.prep_tasks
     where session_id = v_session.id and lower(zone) = lower(v_zone)),
    private.require_text(p_payload ->> 'title', 'TITLE_REQUIRED'),
    nullif(btrim(p_payload ->> 'help'), ''),
    coalesce((p_payload ->> 'is_required')::boolean, true),
    nullif(btrim(p_payload ->> 'note'), ''),
    auth.uid(), auth.uid())
  returning * into v_row;
  return v_row;
end $$;

-- todo, done or not_applicable. "Non applicable" counts as dealt with; its reason is optional.
create function public.set_prep_task_state(
  p_id uuid, p_state text, p_na_reason text, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_tasks;
begin
  v_row := private.task_for_manager(p_id, p_expected_version);
  if coalesce(p_state, '') not in ('todo', 'done', 'not_applicable') then
    perform private.fail('STATE_INVALID');
  end if;
  if p_state = v_row.state
     and (p_state <> 'not_applicable'
          or nullif(btrim(p_na_reason), '') is not distinct from v_row.na_reason) then
    return v_row;
  end if;

  update public.prep_tasks set
    state = p_state,
    na_reason = case when p_state = 'not_applicable' then nullif(btrim(p_na_reason), '') end,
    done_by = case when p_state = 'todo' then null else auth.uid() end,
    done_at = case when p_state = 'todo' then null else now() end,
    updated_by = auth.uid()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

-- A reason flags the task "à traiter", an empty one takes the flag off. The owner is told about a
-- new flag, not about a reason changed on a task already flagged.
create function public.flag_prep_task(p_id uuid, p_flag_reason text, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.prep_tasks;
  v_reason text := nullif(btrim(p_flag_reason), '');
  v_was_flagged boolean;
begin
  v_row := private.task_for_manager(p_id, p_expected_version);
  if v_reason is not null
     and v_reason not in ('missing_product', 'repair', 'intervention', 'other') then
    perform private.fail('FLAG_REASON_INVALID');
  end if;
  if v_reason is not distinct from v_row.flag_reason then return v_row; end if;
  v_was_flagged := v_row.flagged;

  update public.prep_tasks set
    flagged = v_reason is not null, flag_reason = v_reason, updated_by = auth.uid()
  where id = p_id returning * into v_row;

  if v_reason is not null and not v_was_flagged then
    perform private.notify(v_row.property_id, auth.uid(), 'prep_flagged', 'Point à traiter',
      format('%s · %s : %s.', v_row.zone, v_row.title, private.prep_flag_words(v_reason)),
      'prep_task', v_row.id);
  end if;
  return v_row;
end $$;

create function public.update_prep_task_note(p_id uuid, p_note text, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_tasks;
begin
  v_row := private.task_for_manager(p_id, p_expected_version);
  if nullif(btrim(p_note), '') is not distinct from v_row.note then return v_row; end if;
  update public.prep_tasks set note = nullif(btrim(p_note), ''), updated_by = auth.uid()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

-- The villa is ready once no required task is left to do. Optional ones may stay unticked, and a
-- flagged task does not block: the owner is told how many remain.
create function public.close_preparation(p_id uuid, p_expected_version int)
returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.prep_sessions;
  v_flagged int;
begin
  v_row := private.locked_prep_session(p_id);
  perform private.require_manager(v_row.property_id);
  if v_row.state <> 'in_progress' then perform private.fail('PREPARATION_CLOSED'); end if;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  if exists (select 1 from public.prep_tasks
             where session_id = p_id and is_required and state = 'todo') then
    perform private.fail('REQUIRED_TASKS_LEFT');
  end if;

  update public.prep_sessions set
    state = 'ready', closed_by = auth.uid(), closed_at = now(), updated_by = auth.uid()
  where id = p_id returning * into v_row;

  select count(*) into v_flagged from public.prep_tasks where session_id = p_id and flagged;
  perform private.notify(v_row.property_id, auth.uid(), 'prep_ready', 'La villa est prête',
    format('Préparation terminée pour l''arrivée du %s.',
           private.prep_checkin_words(v_row.checkin_date, v_row.checkin_time))
    || case when v_flagged = 1 then ' 1 point à traiter reste signalé.'
            when v_flagged > 1 then format(' %s points à traiter restent signalés.', v_flagged)
            else '' end,
    'prep_session', v_row.id);
  return v_row;
end $$;

create function public.reopen_preparation(p_id uuid, p_expected_version int)
returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_sessions;
begin
  v_row := private.locked_prep_session(p_id);
  perform private.require_manager(v_row.property_id);
  if v_row.state <> 'ready' then perform private.fail('PREPARATION_NOT_CLOSED'); end if;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  if exists (select 1 from public.prep_sessions
             where property_id = v_row.property_id and state = 'in_progress') then
    perform private.fail('PREPARATION_ALREADY_OPEN');
  end if;

  update public.prep_sessions set
    state = 'in_progress', closed_by = null, closed_at = null, updated_by = auth.uid()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

revoke all on all functions in schema private from public, anon;
grant execute on function
  public.start_preparation(jsonb, uuid),
  public.update_preparation(uuid, jsonb, int),
  public.add_prep_task(jsonb, uuid),
  public.set_prep_task_state(uuid, text, text, int),
  public.flag_prep_task(uuid, text, int),
  public.update_prep_task_note(uuid, text, int),
  public.close_preparation(uuid, int),
  public.reopen_preparation(uuid, int)
to authenticated;
