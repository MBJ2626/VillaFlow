-- Audit choice 3B of Benja (19/12/2026, docs/PRODUCT_SPEC.md): the manager and the owner have the
-- same rights in a preparation. Either of them ticks a task, marks it not applicable, flags it,
-- writes its note, adds photos, closes and reopens the preparation. Notifications go to the other
-- member, as private.notify already does. Bodies are those of 20261225090500 without the role check.

-- A task a member is about to change: its preparation must still be in progress.
create function private.changeable_prep_task(p_id uuid, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_tasks;
begin
  select * into v_row from public.prep_tasks where id = p_id;
  if not found or private.member_role(v_row.property_id) is null then
    perform private.fail('NOT_FOUND');
  end if;
  perform private.lock_property(v_row.property_id);
  select * into v_row from public.prep_tasks where id = p_id;
  if (select state from public.prep_sessions where id = v_row.session_id) <> 'in_progress' then
    perform private.fail('PREPARATION_CLOSED');
  end if;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  return v_row;
end $$;

create or replace function public.set_prep_task_state(
  p_id uuid, p_state text, p_na_reason text, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_tasks;
begin
  v_row := private.changeable_prep_task(p_id, p_expected_version);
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

create or replace function public.flag_prep_task(p_id uuid, p_flag_reason text, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.prep_tasks;
  v_reason text := nullif(btrim(p_flag_reason), '');
  v_was_flagged boolean;
begin
  v_row := private.changeable_prep_task(p_id, p_expected_version);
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

create or replace function public.update_prep_task_note(p_id uuid, p_note text, p_expected_version int)
returns public.prep_tasks
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_tasks;
begin
  v_row := private.changeable_prep_task(p_id, p_expected_version);
  if nullif(btrim(p_note), '') is not distinct from v_row.note then return v_row; end if;
  update public.prep_tasks set note = nullif(btrim(p_note), ''), updated_by = auth.uid()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

create or replace function public.close_preparation(p_id uuid, p_expected_version int)
returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.prep_sessions;
  v_flagged int;
begin
  v_row := private.locked_prep_session(p_id);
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

create or replace function public.reopen_preparation(p_id uuid, p_expected_version int)
returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_sessions;
begin
  v_row := private.locked_prep_session(p_id);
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

drop function private.task_for_manager(uuid, int);
drop function private.require_manager(uuid);

revoke all on all functions in schema private from public, anon;

-- Task photos: any member of the villa, on a preparation in progress.
drop policy manager_insert_task_photo on public.attachments;
create policy members_insert_task_photo on public.attachments for insert to authenticated
  with check (prep_task_id is not null
              and property_id in (select private.my_property_ids())
              and exists (
                select 1 from public.prep_tasks t
                join public.prep_sessions s on s.id = t.session_id
                where t.id = attachments.prep_task_id and t.property_id = attachments.property_id
                  and s.state = 'in_progress')
              and uploaded_by = (select auth.uid()));
