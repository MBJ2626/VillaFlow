-- Reminder that the report of the month before is ready, on the 1st at 9:00 in Tunis.

create extension if not exists pg_cron;

create function private.send_monthly_reports(p_at timestamptz default now()) returns void
language plpgsql security definer set search_path = '' as $$
declare
  v_villa record;
  v_count int;
  v_total numeric;
  v_months text[] := array['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet',
                           'août', 'septembre', 'octobre', 'novembre', 'décembre'];
begin
  for v_villa in
    select id, timezone, created_at,
           (date_trunc('month', p_at at time zone timezone) - interval '1 month')::date as month
    from public.properties
  loop
    -- Nothing to report before the villa existed. A second call in the same month adds nothing.
    continue when (v_villa.created_at at time zone v_villa.timezone)::date
                    >= (v_villa.month + interval '1 month')::date
      or exists (select 1 from public.notifications
                 where property_id = v_villa.id and type = 'monthly_report'
                   and (created_at at time zone v_villa.timezone)::date
                       >= (v_villa.month + interval '1 month')::date);
    select count(*), coalesce(sum(amount), 0) into v_count, v_total
    from public.expenses
    where property_id = v_villa.id and status = 'active'
      and expense_date >= v_villa.month and expense_date < v_villa.month + interval '1 month';
    perform private.notify(v_villa.id, null, 'monthly_report',
      format('Rapport de %s %s', v_months[extract(month from v_villa.month)::int],
             extract(year from v_villa.month)::int),
      case v_count
        when 0 then 'Aucune dépense ce mois-là.'
        when 1 then format('1 dépense : %s.', private.dinars(v_total))
        else format('%s dépenses pour un total de %s.', v_count, private.dinars(v_total)) end,
      p_at => p_at);
  end loop;
end $$;
revoke all on all functions in schema private from public, anon;

-- pg_cron counts in UTC. Tunisia stays at UTC+1 all year.
select cron.schedule('monthly-report', '0 8 1 * *', 'select private.send_monthly_reports()');
