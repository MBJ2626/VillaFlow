-- Request of Benja (20/12/2026): a preparation also gives the tenant's check-out, date and time,
-- both optional. The check-in stays the only deadline of the tasks. The check-out is never before
-- the check-in, and a check-out time needs its date.

alter table public.prep_sessions
  add column checkout_date date,
  add column checkout_time time,
  add constraint prep_sessions_checkout_after_checkin check (
    checkout_date is null
    or checkout_date > checkin_date
    or (checkout_date = checkin_date
        and (checkin_time is null or checkout_time is null or checkout_time > checkin_time))),
  add constraint prep_sessions_checkout_time_needs_date check (
    checkout_time is null or checkout_date is not null);

create function private.parse_checkout_date(p_text text) returns date
language plpgsql set search_path = '' as $$
begin
  if btrim(coalesce(p_text, '')) = '' then return null; end if;
  return p_text::date;
exception when others then
  perform private.fail('DATE_INVALID');
end $$;

-- The same rules as the constraints, with a code the app can explain.
create function private.check_checkout(p_row public.prep_sessions) returns void
language plpgsql set search_path = '' as $$
begin
  if p_row.checkout_time is not null and p_row.checkout_date is null then
    perform private.fail('CHECKOUT_DATE_REQUIRED');
  end if;
  if p_row.checkout_date < p_row.checkin_date
     or (p_row.checkout_date = p_row.checkin_date
         and p_row.checkout_time <= p_row.checkin_time) then
    perform private.fail('CHECKOUT_BEFORE_CHECKIN');
  end if;
end $$;

create or replace function public.start_preparation(p_payload jsonb, p_client_op_id uuid)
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

  v_row.checkin_date := private.parse_checkin_date(p_payload ->> 'checkin_date', v_property);
  v_row.checkin_time := private.parse_checkin_time(p_payload ->> 'checkin_time');
  v_row.checkout_date := private.parse_checkout_date(p_payload ->> 'checkout_date');
  v_row.checkout_time := private.parse_checkin_time(p_payload ->> 'checkout_time');
  perform private.check_checkout(v_row);

  insert into public.prep_sessions
    (property_id, client_op_id, title, checkin_date, checkin_time, checkout_date, checkout_time,
     note, created_by, updated_by)
  values (
    v_property, p_client_op_id,
    coalesce(nullif(btrim(p_payload ->> 'title'), ''), 'Préparation de la villa'),
    v_row.checkin_date, v_row.checkin_time, v_row.checkout_date, v_row.checkout_time,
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

create or replace function public.update_preparation(p_id uuid, p_changes jsonb, p_expected_version int)
returns public.prep_sessions
language plpgsql security definer set search_path = '' as $$
declare v_row public.prep_sessions;
begin
  v_row := private.locked_prep_session(p_id);
  if v_row.state <> 'in_progress' then perform private.fail('PREPARATION_CLOSED'); end if;
  if v_row.version is distinct from p_expected_version then
    perform private.fail('VERSION_CONFLICT');
  end if;
  perform private.require_editable(p_changes, array[
    'title', 'checkin_date', 'checkin_time', 'checkout_date', 'checkout_time', 'note']);

  if p_changes ? 'title' then
    v_row.title := coalesce(nullif(btrim(p_changes ->> 'title'), ''), 'Préparation de la villa');
  end if;
  if p_changes ? 'checkin_date' then
    v_row.checkin_date := private.parse_checkin_date(p_changes ->> 'checkin_date', v_row.property_id);
  end if;
  if p_changes ? 'checkin_time' then
    v_row.checkin_time := private.parse_checkin_time(p_changes ->> 'checkin_time');
  end if;
  if p_changes ? 'checkout_date' then
    v_row.checkout_date := private.parse_checkout_date(p_changes ->> 'checkout_date');
  end if;
  if p_changes ? 'checkout_time' then
    v_row.checkout_time := private.parse_checkin_time(p_changes ->> 'checkout_time');
  end if;
  if p_changes ? 'note' then v_row.note := nullif(btrim(p_changes ->> 'note'), ''); end if;
  perform private.check_checkout(v_row);

  update public.prep_sessions set
    title = v_row.title, checkin_date = v_row.checkin_date, checkin_time = v_row.checkin_time,
    checkout_date = v_row.checkout_date, checkout_time = v_row.checkout_time,
    note = v_row.note, updated_by = auth.uid()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

revoke all on all functions in schema private from public, anon;
