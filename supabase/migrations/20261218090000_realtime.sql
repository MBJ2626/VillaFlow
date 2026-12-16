-- The app listens to these tables to know when to read the villa again. Each financial operation
-- writes one line in activity_logs, so that its own tables do not need to be announced.
-- Realtime applies the select policies: a change only reaches the members of the villa.
alter publication supabase_realtime add table
  public.activity_logs,
  public.attachments,
  public.categories,
  public.comments,
  public.properties,
  public.property_members;
