-- Preparation tables: read by the members of the villa, written only through the RPCs.
-- Unlike the rest of VillaFlow, the two roles do not have the same rights here (decision of Benja,
-- 18/12/2026): both add tasks, only the manager ticks, flags, closes and reopens.

alter table public.prep_checklist_items enable row level security;
alter table public.prep_sessions enable row level security;
alter table public.prep_tasks enable row level security;

grant select on public.prep_checklist_items, public.prep_sessions, public.prep_tasks
to authenticated;

revoke insert, update, delete, truncate on
  public.prep_checklist_items, public.prep_sessions, public.prep_tasks
from service_role;

create policy members_read on public.prep_checklist_items for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.prep_sessions for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.prep_tasks for select to authenticated
  using (property_id in (select private.my_property_ids()));
