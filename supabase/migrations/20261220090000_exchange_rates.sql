-- Amounts shown in euros. The accounts stay in dinars: each operation only remembers the rate of its
-- date, so that its value in euros never moves again.

-- Dinars for one euro, as published by the Central Bank of Tunisia. Nothing on days without a rate.
create table public.exchange_rates (
  rate_date date primary key,
  -- Far around any real value: a mistake of the source would stay on the operations.
  rate numeric(12,6) not null check (rate > 1 and rate < 20),
  created_at timestamptz not null default now()
);
alter table public.exchange_rates enable row level security;
create policy everyone_reads on public.exchange_rates for select to authenticated using (true);
grant select on public.exchange_rates to authenticated;
revoke insert, update, delete, truncate on public.exchange_rates from service_role;

-- No row: nothing is asked. The seed removes it, so that local tests never depend on the network.
create table private.rate_source (
  only_one boolean primary key default true check (only_one),
  url text not null
);
insert into private.rate_source (url)
values ('https://api.frankfurter.dev/v2/rates?base=EUR&quotes=TND&providers=BCT');

-- pg_net answers later: this is the request whose answer is expected.
create table private.rate_request (
  only_one boolean primary key default true check (only_one),
  request_id bigint not null
);

alter table public.expenses add column eur_rate numeric(12,6);
alter table public.cashbox_transactions add column eur_rate numeric(12,6);
alter table public.reimbursements add column eur_rate numeric(12,6);

-- The last rate published on that day. Before the first known rate, that first one.
create function private.rate_at(p_date date) returns numeric
language sql stable security definer set search_path = '' as $$
  select coalesce(
    (select rate from public.exchange_rates where rate_date <= p_date
     order by rate_date desc limit 1),
    (select rate from public.exchange_rates order by rate_date limit 1))
$$;

-- A movement has the rate of the one it cancels, or of the operation it comes from.
create function private.movement_rate(p_movement public.cashbox_transactions) returns numeric
language sql stable security definer set search_path = '' as $$
  select coalesce(
    (select eur_rate from public.cashbox_transactions where id = p_movement.reverses_id),
    (select eur_rate from public.expenses where id = p_movement.expense_id),
    (select eur_rate from public.reimbursements where id = p_movement.reimbursement_id),
    private.rate_at(p_movement.transaction_date))
$$;

-- Argument: the date column of the table. The rate only moves with that date.
create function private.freeze_rate() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_date date := (to_jsonb(new) ->> tg_argv[0])::date;
begin
  if tg_op = 'UPDATE' then
    if v_date = (to_jsonb(old) ->> tg_argv[0])::date then
      new.eur_rate := coalesce(old.eur_rate, new.eur_rate);
      return new;
    end if;
  end if;
  if tg_table_name = 'cashbox_transactions' then
    new.eur_rate := private.movement_rate(new);
  else
    new.eur_rate := private.rate_at(v_date);
  end if;
  return new;
end $$;
create trigger freeze_rate before insert or update on public.expenses
  for each row execute function private.freeze_rate('expense_date');
create trigger freeze_rate before insert or update on public.cashbox_transactions
  for each row execute function private.freeze_rate('transaction_date');
create trigger freeze_rate before insert or update on public.reimbursements
  for each row execute function private.freeze_rate('payment_date');

-- A rate that arrives after the operation is not a change made by someone: an edit in progress on a
-- phone must not be refused because of it.
create or replace function private.bump_version() returns trigger
language plpgsql set search_path = '' as $$
begin
  if new.eur_rate is distinct from old.eur_rate
     and to_jsonb(new) - 'eur_rate' = to_jsonb(old) - 'eur_rate' then
    return new;
  end if;
  new.version := old.version + 1;
  new.updated_at := now();
  return new;
end $$;

-- Same function as before, with eur_rate among the hidden columns.
create or replace function private.log_activity() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_type text := tg_argv[0];
  -- Technical columns that mean nothing to a reader.
  v_hidden text[] := array['version', 'updated_at', 'created_at', 'client_op_id', 'eur_rate'];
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

-- Asks for a year the first time, then for what came out since the last known rate.
create function private.request_exchange_rates() returns void
language plpgsql security definer set search_path = '' as $$
declare
  v_url text;
  v_from date;
  v_id bigint;
begin
  select url into v_url from private.rate_source;
  if v_url is null then return; end if;
  select coalesce(max(rate_date), current_date - 365) into v_from from public.exchange_rates;
  v_id := net.http_get(v_url || '&from=' || v_from, timeout_milliseconds := 20000);
  insert into private.rate_request (request_id) values (v_id)
  on conflict (only_one) do update set request_id = excluded.request_id;
end $$;

-- Keeps the new rates, then gives theirs to the operations that had none.
create function private.store_exchange_rates() returns void
language plpgsql security definer set search_path = '' as $$
declare
  v_request bigint;
  v_content text;
begin
  select q.request_id, r.content into v_request, v_content
  from private.rate_request q join net._http_response r on r.id = q.request_id
  where r.status_code = 200;
  if v_request is null then return; end if;
  delete from private.rate_request;
  begin
    insert into public.exchange_rates (rate_date, rate)
    select a.date, a.rate
    from jsonb_to_recordset(v_content::jsonb) a (date date, base text, quote text, rate numeric)
    where a.date is not null and a.base = 'EUR' and a.quote = 'TND' and a.rate > 1 and a.rate < 20
    on conflict (rate_date) do nothing;
  exception when others then
    -- The last known rate goes on, with its date. The next answer may be better.
    raise warning 'exchange rates not read: %', sqlerrm;
    return;
  end;
  if not exists (select 1 from public.exchange_rates) then return; end if;
  update public.expenses set eur_rate = private.rate_at(expense_date) where eur_rate is null;
  update public.reimbursements set eur_rate = private.rate_at(payment_date) where eur_rate is null;
  update public.cashbox_transactions t set eur_rate = private.movement_rate(t)
  where eur_rate is null and reverses_id is null;
  update public.cashbox_transactions t set eur_rate = private.movement_rate(t)
  where eur_rate is null;
end $$;
revoke all on all functions in schema private from public, anon;

-- In UTC. The bank publishes on working days, at no fixed hour.
select cron.schedule('request-exchange-rates', '0 5,11,17 * * *', 'select private.request_exchange_rates()');
select cron.schedule('store-exchange-rates', '5 5,11,17 * * *', 'select private.store_exchange_rates()');
