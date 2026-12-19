-- Two notifications for the preparation, sent by its RPCs:
-- prep_ready   the manager closed the preparation: the villa is ready for the check-in;
-- prep_flagged the manager flagged a task "à traiter" (missing product, repair, intervention).
-- Nobody is told about what they did themselves. App 0.8.0 shows an unknown type with its title
-- and text, and opens nothing when it is touched.

alter table public.notifications drop constraint notifications_type_check;
alter table public.notifications add constraint notifications_type_check check (type in (
  'expense_created', 'advance_created', 'top_up_created', 'cash_low', 'reimbursement_created',
  'comment_added', 'monthly_report', 'stock_low', 'prep_ready', 'prep_flagged'));
alter table public.notification_preferences drop constraint notification_preferences_type_check;
alter table public.notification_preferences add constraint notification_preferences_type_check
  check (type in (
    'expense_created', 'advance_created', 'top_up_created', 'cash_low', 'reimbursement_created',
    'comment_added', 'monthly_report', 'stock_low', 'prep_ready', 'prep_flagged'));

create function private.prep_flag_words(p_reason text) returns text
language sql immutable set search_path = '' as $$
  select case p_reason
    when 'missing_product' then 'produit manquant'
    when 'repair' then 'réparation'
    when 'intervention' then 'intervention'
    else 'autre point' end
$$;

-- '22/12', '22/12 à 15:00': the check-in as the app writes it.
create function private.prep_checkin_words(p_date date, p_time time) returns text
language sql immutable set search_path = '' as $$
  select to_char(p_date, 'DD/MM') || coalesce(' à ' || to_char(p_time, 'HH24:MI'), '')
$$;

revoke all on all functions in schema private from public, anon;
