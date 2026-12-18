-- Decision of Benja, 18/12/2026: a task ticked on one phone shows at once on the other. The
-- preparation screens (lot 2) listen to these tables directly instead of waiting for the history
-- line. Realtime applies the select policies (members_read): a change only reaches the members of
-- the villa.
alter publication supabase_realtime add table
  public.prep_checklist_items,
  public.prep_sessions,
  public.prep_tasks;
