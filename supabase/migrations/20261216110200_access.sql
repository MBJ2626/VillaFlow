-- Row level security and grants. Financial tables are read-only through the API.

create function private.my_property_ids() returns setof uuid
language sql stable security definer set search_path = '' as $$
  select property_id from public.property_members
  where user_id = (select auth.uid()) and status = 'active'
$$;

create function private.member_role(p_property_id uuid) returns text
language sql stable security definer set search_path = '' as $$
  select role from public.property_members
  where property_id = p_property_id and user_id = (select auth.uid()) and status = 'active'
$$;

create function private.can_manage_categories(p_property_id uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce(
    private.member_role(p_property_id) = 'owner'
    or (private.member_role(p_property_id) = 'manager'
        and (select manager_can_manage_categories from public.properties
             where id = p_property_id)),
    false)
$$;

-- People who share a villa with the caller. Removed members stay visible to the
-- villa so that their past operations keep a name.
create function private.visible_profile_ids() returns setof uuid
language sql stable security definer set search_path = '' as $$
  select user_id from public.property_members
  where property_id in (select private.my_property_ids())
$$;

create function private.my_email() returns text
language sql stable security definer set search_path = '' as $$
  select lower(email) from auth.users
  where id = (select auth.uid()) and email_confirmed_at is not null
$$;

-- Supabase grants everything to the API roles by default: start from zero.
revoke all on all tables in schema public from anon, authenticated;
revoke all on all functions in schema public from public, anon, authenticated;
revoke all on all functions in schema private from public;
alter default privileges in schema public revoke all on tables from anon, authenticated;
alter default privileges in schema public revoke all on sequences from anon, authenticated;
alter default privileges in schema public revoke all on functions from anon, authenticated;
alter default privileges revoke execute on functions from public;

grant usage on schema private to authenticated;
grant execute on function
  private.my_property_ids(), private.member_role(uuid), private.can_manage_categories(uuid),
  private.visible_profile_ids(), private.my_email()
to authenticated;

grant select on all tables in schema public to authenticated;

-- Even the service key must go through the RPCs for financial data.
revoke insert, update, delete, truncate on
  public.expenses, public.cashbox_transactions, public.personal_advances,
  public.reimbursements, public.reimbursement_allocations, public.activity_logs
from service_role;

alter table public.profiles enable row level security;
alter table public.properties enable row level security;
alter table public.property_members enable row level security;
alter table public.invitations enable row level security;
alter table public.categories enable row level security;
alter table public.expenses enable row level security;
alter table public.cashbox_transactions enable row level security;
alter table public.personal_advances enable row level security;
alter table public.reimbursements enable row level security;
alter table public.reimbursement_allocations enable row level security;
alter table public.attachments enable row level security;
alter table public.comments enable row level security;
alter table public.activity_logs enable row level security;
alter table public.notifications enable row level security;
alter table public.notification_preferences enable row level security;
alter table public.device_tokens enable row level security;

-- Shared villa data: same visibility for owner and manager.
create policy members_read on public.properties for select to authenticated
  using (id in (select private.my_property_ids()));
create policy members_read on public.property_members for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.categories for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.expenses for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.cashbox_transactions for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.personal_advances for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.reimbursements for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.reimbursement_allocations for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.attachments for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.comments for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.activity_logs for select to authenticated
  using (property_id in (select private.my_property_ids()));

-- Profiles
create policy read_shared on public.profiles for select to authenticated
  using (id = (select auth.uid()) or id in (select private.visible_profile_ids()));
create policy update_own on public.profiles for update to authenticated
  using (id = (select auth.uid())) with check (id = (select auth.uid()));
grant update (full_name, phone, locale) on public.profiles to authenticated;

-- Villa settings: owner only
create policy owner_updates on public.properties for update to authenticated
  using (private.member_role(id) = 'owner') with check (private.member_role(id) = 'owner');
grant update (name, address, low_cash_threshold, manager_can_manage_categories)
  on public.properties to authenticated;

-- Invitations: the villa, plus the person invited
create policy read_relevant on public.invitations for select to authenticated
  using (property_id in (select private.my_property_ids())
         or (status = 'pending' and email = (select private.my_email())));

-- Categories: deactivated, never deleted
create policy manage_insert on public.categories for insert to authenticated
  with check (private.can_manage_categories(property_id));
create policy manage_update on public.categories for update to authenticated
  using (private.can_manage_categories(property_id))
  with check (private.can_manage_categories(property_id));
grant insert (id, property_id, name, icon, sort_order) on public.categories to authenticated;
grant update (name, icon, sort_order, is_active) on public.categories to authenticated;

-- Attachments
create policy members_insert on public.attachments for insert to authenticated
  with check (property_id in (select private.my_property_ids())
              and uploaded_by = (select auth.uid()));
grant insert (id, property_id, expense_id, cashbox_transaction_id, reimbursement_id,
              storage_path, file_name, mime_type, file_size)
  on public.attachments to authenticated;

-- Comments: editable by their author for 15 minutes, never deleted
create policy members_insert on public.comments for insert to authenticated
  with check (
    property_id in (select private.my_property_ids())
    and author_id = (select auth.uid())
    and case entity_type
      when 'expense' then exists (
        select 1 from public.expenses e
        where e.id = entity_id and e.property_id = comments.property_id)
      when 'cashbox_transaction' then exists (
        select 1 from public.cashbox_transactions t
        where t.id = entity_id and t.property_id = comments.property_id)
      when 'reimbursement' then exists (
        select 1 from public.reimbursements r
        where r.id = entity_id and r.property_id = comments.property_id)
      else false end);
create policy author_updates on public.comments for update to authenticated
  using (author_id = (select auth.uid())
         and property_id in (select private.my_property_ids())
         and created_at > now() - interval '15 minutes')
  with check (author_id = (select auth.uid()));
grant insert (id, property_id, entity_type, entity_id, body) on public.comments to authenticated;
grant update (body) on public.comments to authenticated;

create function private.mark_comment_edited() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.edited_at := now();
  return new;
end $$;
create trigger mark_edited before update on public.comments
  for each row execute function private.mark_comment_edited();

-- Notifications and devices: personal
create policy read_own on public.notifications for select to authenticated
  using (user_id = (select auth.uid()) and property_id in (select private.my_property_ids()));
create policy update_own on public.notifications for update to authenticated
  using (user_id = (select auth.uid()) and property_id in (select private.my_property_ids()))
  with check (user_id = (select auth.uid()));
grant update (read_at) on public.notifications to authenticated;

create policy own_rows on public.notification_preferences for all to authenticated
  using (user_id = (select auth.uid()) and property_id in (select private.my_property_ids()))
  with check (user_id = (select auth.uid()) and property_id in (select private.my_property_ids()));
grant insert, update on public.notification_preferences to authenticated;

create policy own_rows on public.device_tokens for all to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
grant insert, update, delete on public.device_tokens to authenticated;
