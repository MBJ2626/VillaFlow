-- "Préparer la villa", lot 4: optional photos on a task. They reuse the attachments table and its private
-- bucket. The manager adds them while the preparation is in progress; both members see them. A photo is
-- never required, and is a picture, never a PDF.

alter table public.attachments add column prep_task_id uuid;
alter table public.attachments
  add constraint attachments_prep_task_fkey foreign key (prep_task_id, property_id)
    references public.prep_tasks (id, property_id);
create index attachments_prep_task_idx on public.attachments (prep_task_id);

alter table public.attachments drop constraint attachments_one_parent;
alter table public.attachments add constraint attachments_one_parent check (
  num_nonnulls(expense_id, cashbox_transaction_id, reimbursement_id, prep_task_id) = 1);
alter table public.attachments add constraint attachments_prep_task_photo check (
  prep_task_id is null or mime_type in ('image/jpeg', 'image/png'));

-- Insert policies add up: the members' one now covers operations only, and a second one covers tasks.
-- The tasks and preparations read in it are those the member may see.
drop policy members_insert on public.attachments;
create policy members_insert on public.attachments for insert to authenticated
  with check (prep_task_id is null
              and property_id in (select private.my_property_ids())
              and uploaded_by = (select auth.uid()));
create policy manager_insert_task_photo on public.attachments for insert to authenticated
  with check (prep_task_id is not null
              and private.member_role(property_id) = 'manager'
              and exists (
                select 1 from public.prep_tasks t
                join public.prep_sessions s on s.id = t.session_id
                where t.id = attachments.prep_task_id and t.property_id = attachments.property_id
                  and s.state = 'in_progress')
              and uploaded_by = (select auth.uid()));
grant insert (prep_task_id) on public.attachments to authenticated;
