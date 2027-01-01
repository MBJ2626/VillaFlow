-- Roadmap P1.4, "Correction traitée" (request of Benja, 19/12/2026, choices 1A and 2A).
-- A point "à traiter" is no longer wiped: once dealt with, it is marked "traité" and keeps its
-- reason, who raised it and when, who dealt with it and when. The preparation still closes with
-- points left to deal with (choice 1A), and a point can be dealt with after the closing.
--
-- Additive, so that app 0.9.0 keeps working: it reads the point "à traiter" from flag_reason and
-- names its columns. A dealt-with point moves its reason to resolved_reason and leaves flag_reason
-- empty: 0.9.0 stops showing it, exactly as when it took a flag off before.

alter table public.prep_tasks
  add column flagged_at timestamptz,
  add column flagged_by uuid references public.profiles (id),
  add column resolved_reason text
    check (resolved_reason in ('missing_product', 'repair', 'intervention', 'other')),
  add column resolved_at timestamptz,
  add column resolved_by uuid references public.profiles (id),
  add constraint prep_tasks_resolved_fields check (
    (resolved_at is null) = (resolved_by is null)
    and (resolved_at is null) = (resolved_reason is null)),
  add constraint prep_tasks_flag_or_resolved check (not (flagged and resolved_at is not null)),
  add constraint prep_tasks_flagged_fields check ((flagged_at is null) = (flagged_by is null));

-- Marks the point dealt with. Either member, while the preparation is in progress or once closed.
create function public.resolve_prep_flag(p_id uuid, p_expected_version int)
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
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  if v_row.resolved_at is not null and not v_row.flagged then return v_row; end if;
  if not v_row.flagged then perform private.fail('NOT_FLAGGED'); end if;

  update public.prep_tasks set
    resolved_reason = flag_reason, resolved_at = now(), resolved_by = auth.uid(),
    flagged = false, flag_reason = null, updated_by = auth.uid()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

-- A reason flags the task, or changes the reason of a point still "à traiter". No reason no
-- longer erases a point: it marks it dealt with (what app 0.9.0 sends to take a flag off).
-- Flagging a point dealt with before raises a new one, and the owner is told again.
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
  if v_reason is null then
    return public.resolve_prep_flag(p_id, p_expected_version);
  end if;
  v_was_flagged := v_row.flagged;

  update public.prep_tasks set
    flagged = true, flag_reason = v_reason,
    flagged_at = case when v_was_flagged then flagged_at else now() end,
    flagged_by = case when v_was_flagged then flagged_by else auth.uid() end,
    resolved_reason = null, resolved_at = null, resolved_by = null,
    updated_by = auth.uid()
  where id = p_id returning * into v_row;

  if not v_was_flagged then
    perform private.notify(v_row.property_id, auth.uid(), 'prep_flagged', 'Point à traiter',
      format('%s · %s : %s.', v_row.zone, v_row.title, private.prep_flag_words(v_reason)),
      'prep_task', v_row.id);
  end if;
  return v_row;
end $$;

revoke all on function public.resolve_prep_flag(uuid, int) from public, anon;
grant execute on function public.resolve_prep_flag(uuid, int) to authenticated;
