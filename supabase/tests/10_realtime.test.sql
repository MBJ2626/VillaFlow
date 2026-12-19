begin;
set local search_path = public, extensions;
select no_plan();

-- The app reads the villa again when one of these tables changes. Financial tables stay out:
-- each of their operations already writes one line in activity_logs, in the same transaction.
-- The preparation tables are in, so that a ticked task shows at once (decision of 18/12/2026).
select set_eq(
  $$select tablename::text from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public'$$,
  $$values ('activity_logs'), ('attachments'), ('categories'), ('comments'), ('notifications'), ('prep_checklist_items'), ('prep_sessions'), ('prep_tasks'), ('properties'), ('property_members')$$,
  'tables that announce a change');

-- Realtime checks the select policies before sending a row: without RLS, every account would get it.
select is_empty(
  $$select p.tablename from pg_publication_tables p
    join pg_class c on c.oid = format('%I.%I', p.schemaname, p.tablename)::regclass
    where p.pubname = 'supabase_realtime' and not c.relrowsecurity$$,
  'a change is only announced to the members of the villa');

select * from finish();
rollback;
