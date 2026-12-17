-- Who is told about what (spec 5.9). Written by triggers, in the transaction of the operation, so
-- that an expense entered offline is announced when it reaches the server, and only once.

alter table public.notifications add constraint notifications_type_check check (type in (
  'expense_created', 'advance_created', 'top_up_created', 'cash_low', 'reimbursement_created',
  'comment_added', 'monthly_report'));
alter table public.notification_preferences add constraint notification_preferences_type_check
  check (type in (
    'expense_created', 'advance_created', 'top_up_created', 'cash_low', 'reimbursement_created',
    'comment_added', 'monthly_report'));
create index notifications_property_idx on public.notifications (property_id);

-- '1 250,500 DT', written as in the app.
create function private.dinars(p_amount numeric) returns text
language sql immutable set search_path = '' as $$
  select translate(to_char(p_amount, 'FM999,999,999,990.000'), ',.', U&'\202F,') || ' DT'
$$;

create function private.person_name(p_user_id uuid) returns text
language sql stable security definer set search_path = '' as $$
  select coalesce((select nullif(btrim(full_name), '') from public.profiles where id = p_user_id),
                  'Un membre')
$$;

create function private.wants(p_user_id uuid, p_property_id uuid, p_type text) returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce((select enabled from public.notification_preferences
                   where user_id = p_user_id and property_id = p_property_id and type = p_type),
                  true)
$$;

-- Tells the active members, except p_except: nobody is told about what they did themselves.
create function private.notify(
  p_property_id uuid, p_except uuid, p_type text, p_title text, p_body text,
  p_entity_type text default null, p_entity_id uuid default null, p_at timestamptz default now())
returns void
language sql security definer set search_path = '' as $$
  insert into public.notifications
    (user_id, property_id, type, title, body, entity_type, entity_id, created_at)
  select m.user_id, p_property_id, p_type, p_title, p_body, p_entity_type, p_entity_id, p_at
  from public.property_members m
  where m.property_id = p_property_id and m.status = 'active'
    and m.user_id is distinct from p_except
    and private.wants(m.user_id, p_property_id, p_type)
$$;

-- A new personal advance only concerns the owner. When the manager enters it, it takes the place of
-- "new expense": one gesture, one notification.
create function private.notify_expense() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_actor uuid := coalesce(auth.uid(), new.created_by);
  v_owner uuid;
begin
  if new.funding_source = 'manager_personal' then
    select owner_id into v_owner from public.properties where id = new.property_id;
    if v_actor <> v_owner and private.wants(v_owner, new.property_id, 'advance_created') then
      perform private.notify(new.property_id, v_actor, 'advance_created',
        'Nouvelle avance personnelle',
        format('%s a avancé %s pour « %s ».', private.person_name(v_actor),
               private.dinars(new.amount), new.title),
        'expense', new.id);
      return null;
    end if;
  end if;
  if tg_op = 'INSERT' then
    perform private.notify(new.property_id, v_actor, 'expense_created', 'Nouvelle dépense',
      format('%s a ajouté « %s » : %s.', private.person_name(v_actor), new.title,
             private.dinars(new.amount)),
      'expense', new.id);
  end if;
  return null;
end $$;

create trigger notify_created after insert on public.expenses
  for each row execute function private.notify_expense();
-- An expense corrected to "paid by the manager" also creates an advance.
create trigger notify_advance after update on public.expenses
  for each row when (new.status = 'active' and new.funding_source = 'manager_personal'
                     and old.funding_source <> 'manager_personal')
  execute function private.notify_expense();

create function private.notify_top_up() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_actor uuid := coalesce(auth.uid(), new.created_by);
begin
  perform private.notify(new.property_id, v_actor, 'top_up_created', 'Caisse approvisionnée',
    format('%s a ajouté %s à la caisse.', private.person_name(v_actor),
           private.dinars(new.amount)),
    'cashbox_transaction', new.id);
  return null;
end $$;
create trigger notify_top_up after insert on public.cashbox_transactions
  for each row when (new.type = 'top_up') execute function private.notify_top_up();

-- Told once, when the balance goes under the threshold, and to everyone: it is a state of the
-- cashbox, not someone's action. Each operation writes one cash row under the villa lock, so the
-- balance before it is the balance now minus the effect of that row.
create function private.notify_cash_low() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_now numeric;
  v_before numeric;
  v_threshold numeric;
begin
  select coalesce(sum(case direction when 'in' then amount else -amount end), 0) into v_now
  from public.cashbox_transactions where property_id = new.property_id and status = 'active';
  v_before := v_now - case when new.status <> 'active' then 0
                           when new.direction = 'in' then new.amount else -new.amount end;
  if tg_op = 'UPDATE' then
    v_before := v_before + case when old.status <> 'active' then 0
                                when old.direction = 'in' then old.amount else -old.amount end;
  end if;
  select low_cash_threshold into v_threshold from public.properties where id = new.property_id;
  if v_before >= v_threshold and v_now < v_threshold then
    perform private.notify(new.property_id, null, 'cash_low', 'Caisse sous le seuil',
      format('Il reste %s dans la caisse. Le seuil est de %s.', private.dinars(v_now),
             private.dinars(v_threshold)));
  end if;
  return null;
end $$;
create trigger notify_cash_low after insert or update on public.cashbox_transactions
  for each row execute function private.notify_cash_low();

create function private.notify_reimbursement() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_actor uuid := coalesce(auth.uid(), new.created_by);
begin
  perform private.notify(new.property_id, v_actor, 'reimbursement_created',
    'Remboursement enregistré',
    format('%s a enregistré un remboursement de %s.', private.person_name(v_actor),
           private.dinars(new.amount)),
    'reimbursement', new.id);
  return null;
end $$;
create trigger notify_created after insert on public.reimbursements
  for each row execute function private.notify_reimbursement();

create function private.notify_comment() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_subject text;
  v_body text := regexp_replace(btrim(new.body), '\s+', ' ', 'g');
begin
  case new.entity_type
    when 'expense' then
      select format('« %s »', title) into v_subject from public.expenses where id = new.entity_id;
    when 'reimbursement' then
      select format('un remboursement de %s', private.dinars(amount)) into v_subject
      from public.reimbursements where id = new.entity_id;
    else
      select format('un mouvement de caisse de %s', private.dinars(amount)) into v_subject
      from public.cashbox_transactions where id = new.entity_id;
  end case;
  perform private.notify(new.property_id, new.author_id, 'comment_added', 'Nouveau commentaire',
    format('%s, sur %s : %s', private.person_name(new.author_id), v_subject,
           case when length(v_body) > 160 then left(v_body, 159) || '…' else v_body end),
    new.entity_type, new.entity_id);
  return null;
end $$;
create trigger notify_added after insert on public.comments
  for each row execute function private.notify_comment();

-- The app already reads the villa again when it hears about a change.
alter publication supabase_realtime add table public.notifications;

revoke all on all functions in schema private from public, anon;
