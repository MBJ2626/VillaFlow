-- VillaFlow core schema (spec v1.2, section 7).

create schema if not exists private;

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  full_name text not null default '',
  phone text,
  locale text not null default 'fr',
  created_at timestamptz not null default now()
);

create table public.properties (
  id uuid primary key default gen_random_uuid(),
  client_op_id uuid not null unique,
  name text not null check (btrim(name) <> ''),
  address text,
  currency text not null default 'TND',
  low_cash_threshold numeric(12,3) not null default 200.000
    check (low_cash_threshold >= 0 and low_cash_threshold <> 'NaN'),
  manager_can_manage_categories boolean not null default true,
  timezone text not null default 'Africa/Tunis',
  owner_id uuid not null references public.profiles (id),
  created_at timestamptz not null default now()
);
create index properties_owner_idx on public.properties (owner_id);

create table public.property_members (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  user_id uuid not null references public.profiles (id),
  role text not null check (role in ('owner', 'manager')),
  status text not null default 'active' check (status in ('active', 'removed')),
  joined_at timestamptz not null default now(),
  removed_at timestamptz,
  unique (property_id, user_id),
  check ((status = 'removed') = (removed_at is not null))
);
create index property_members_user_idx on public.property_members (user_id);
-- MVP limit; drop this index to allow several managers.
create unique index one_active_manager_per_property on public.property_members (property_id)
  where role = 'manager' and status = 'active';
create unique index one_owner_per_property on public.property_members (property_id)
  where role = 'owner';

create table public.invitations (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  email text not null check (email = lower(email) and email like '%_@_%'),
  role text not null default 'manager' check (role = 'manager'),
  invited_by uuid not null references public.profiles (id),
  status text not null default 'pending'
    check (status in ('pending', 'accepted', 'revoked', 'expired')),
  expires_at timestamptz not null default now() + interval '7 days',
  created_at timestamptz not null default now()
);
create unique index one_pending_invitation_per_property on public.invitations (property_id)
  where status = 'pending';
create index invitations_email_idx on public.invitations (email) where status = 'pending';

create table public.categories (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  name text not null check (btrim(name) <> ''),
  icon text,
  sort_order int not null default 0,
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  -- Target of composite foreign keys that keep rows inside one villa.
  unique (id, property_id)
);
create index categories_property_idx on public.categories (property_id, sort_order);

create table public.expenses (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  client_op_id uuid not null unique,
  category_id uuid not null,
  title text not null check (btrim(title) <> ''),
  description text,
  amount numeric(12,3) not null check (amount > 0 and amount <> 'NaN'),
  expense_date date not null,
  funding_source text not null
    check (funding_source in ('cashbox', 'manager_personal', 'owner_direct')),
  supplier text,
  payment_method text check (payment_method in ('cash', 'card', 'transfer', 'check', 'other')),
  status text not null default 'active' check (status in ('active', 'voided')),
  void_reason text,
  voided_by uuid references public.profiles (id),
  voided_at timestamptz,
  created_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  foreign key (category_id, property_id) references public.categories (id, property_id),
  constraint expenses_void_fields check (
    (status = 'active' and void_reason is null and voided_by is null and voided_at is null)
    or (status = 'voided' and btrim(coalesce(void_reason, '')) <> ''
        and voided_by is not null and voided_at is not null))
);
create index expenses_property_date_idx on public.expenses (property_id, expense_date desc);
create index expenses_category_idx on public.expenses (category_id);

create table public.reimbursements (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  client_op_id uuid not null unique,
  amount numeric(12,3) not null check (amount > 0 and amount <> 'NaN'),
  payment_source text not null check (payment_source in ('cashbox', 'owner_direct')),
  payment_date date not null,
  payment_method text check (payment_method in ('cash', 'card', 'transfer', 'check', 'other')),
  note text,
  status text not null default 'active' check (status in ('active', 'voided')),
  void_reason text,
  created_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  constraint reimbursements_void_reason check (
    (status = 'voided') = (btrim(coalesce(void_reason, '')) <> ''))
);
create index reimbursements_property_date_idx
  on public.reimbursements (property_id, payment_date desc);

create table public.cashbox_transactions (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  client_op_id uuid unique,
  type text not null check (type in
    ('opening_balance', 'top_up', 'other_income', 'expense', 'reimbursement', 'adjustment')),
  direction text not null check (direction in ('in', 'out')),
  amount numeric(12,3) not null check (amount > 0 and amount <> 'NaN'),
  transaction_date date not null,
  note text,
  expense_id uuid,
  reimbursement_id uuid,
  reverses_id uuid unique,
  status text not null default 'active' check (status in ('active', 'voided')),
  void_reason text,
  created_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  foreign key (expense_id, property_id) references public.expenses (id, property_id),
  foreign key (reimbursement_id, property_id) references public.reimbursements (id, property_id),
  foreign key (reverses_id, property_id) references public.cashbox_transactions (id, property_id),
  constraint cash_direction_matches_type check (
    type = 'adjustment'
    or direction = case when type in ('expense', 'reimbursement') then 'out' else 'in' end),
  constraint cash_expense_link check (type <> 'expense' or expense_id is not null),
  constraint cash_reimbursement_link check (type <> 'reimbursement' or reimbursement_id is not null),
  constraint cash_note_required check (
    type not in ('other_income', 'adjustment') or btrim(coalesce(note, '')) <> ''),
  constraint cash_void_reason check (
    (status = 'voided') = (btrim(coalesce(void_reason, '')) <> ''))
);
create unique index one_opening_balance_per_property on public.cashbox_transactions (property_id)
  where type = 'opening_balance' and status = 'active';
create index cashbox_property_date_idx
  on public.cashbox_transactions (property_id, transaction_date desc);
create index cashbox_expense_idx on public.cashbox_transactions (expense_id);
create index cashbox_reimbursement_idx on public.cashbox_transactions (reimbursement_id);

create table public.personal_advances (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  expense_id uuid not null unique,
  manager_user_id uuid not null references public.profiles (id),
  amount numeric(12,3) not null check (amount > 0 and amount <> 'NaN'),
  status text not null default 'active' check (status in ('active', 'voided')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (id, property_id),
  foreign key (expense_id, property_id) references public.expenses (id, property_id)
);
create index personal_advances_property_idx on public.personal_advances (property_id);

create table public.reimbursement_allocations (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  reimbursement_id uuid not null,
  personal_advance_id uuid not null,
  allocated_amount numeric(12,3) not null
    check (allocated_amount > 0 and allocated_amount <> 'NaN'),
  is_active boolean not null default true,
  unique (reimbursement_id, personal_advance_id),
  foreign key (reimbursement_id, property_id) references public.reimbursements (id, property_id),
  foreign key (personal_advance_id, property_id)
    references public.personal_advances (id, property_id)
);
create index allocations_advance_idx on public.reimbursement_allocations (personal_advance_id);
create index allocations_property_idx on public.reimbursement_allocations (property_id);

create table public.attachments (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  expense_id uuid,
  cashbox_transaction_id uuid,
  reimbursement_id uuid,
  storage_path text not null unique,
  file_name text not null,
  mime_type text not null check (mime_type in ('image/jpeg', 'image/png', 'application/pdf')),
  file_size bigint not null check (file_size > 0 and file_size <= 10485760),
  uploaded_by uuid not null default auth.uid() references public.profiles (id),
  created_at timestamptz not null default now(),
  foreign key (expense_id, property_id) references public.expenses (id, property_id),
  foreign key (cashbox_transaction_id, property_id)
    references public.cashbox_transactions (id, property_id),
  foreign key (reimbursement_id, property_id) references public.reimbursements (id, property_id),
  constraint attachments_one_parent check (
    num_nonnulls(expense_id, cashbox_transaction_id, reimbursement_id) = 1),
  constraint attachments_path_in_property check (
    starts_with(storage_path, property_id::text || '/'))
);
create index attachments_property_idx on public.attachments (property_id);
create index attachments_expense_idx on public.attachments (expense_id);
create index attachments_cash_idx on public.attachments (cashbox_transaction_id);
create index attachments_reimbursement_idx on public.attachments (reimbursement_id);

create table public.comments (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  entity_type text not null
    check (entity_type in ('expense', 'cashbox_transaction', 'reimbursement')),
  entity_id uuid not null,
  body text not null check (btrim(body) <> ''),
  author_id uuid not null default auth.uid() references public.profiles (id),
  created_at timestamptz not null default now(),
  edited_at timestamptz
);
create index comments_entity_idx on public.comments (entity_type, entity_id, created_at);
create index comments_property_idx on public.comments (property_id);

create table public.activity_logs (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  actor_id uuid not null references public.profiles (id),
  entity_type text not null
    check (entity_type in ('expense', 'cashbox_transaction', 'reimbursement')),
  entity_id uuid not null,
  action text not null check (action in ('create', 'update', 'void')),
  old_values jsonb,
  new_values jsonb,
  reason text,
  created_at timestamptz not null default now()
);
create index activity_logs_property_idx on public.activity_logs (property_id, created_at desc);
create index activity_logs_entity_idx on public.activity_logs (entity_type, entity_id);

create table public.notifications (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles (id),
  property_id uuid not null references public.properties (id),
  type text not null,
  title text not null,
  body text not null,
  entity_type text,
  entity_id uuid,
  read_at timestamptz,
  created_at timestamptz not null default now()
);
create index notifications_user_idx on public.notifications (user_id, created_at desc);

create table public.notification_preferences (
  user_id uuid not null default auth.uid() references public.profiles (id),
  property_id uuid not null references public.properties (id),
  type text not null,
  enabled boolean not null default true,
  primary key (user_id, property_id, type)
);

create table public.device_tokens (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null default auth.uid() references public.profiles (id),
  fcm_token text not null unique,
  platform text not null default 'android' check (platform = 'android'),
  last_seen_at timestamptz not null default now()
);
create index device_tokens_user_idx on public.device_tokens (user_id);

-- Every account gets a profile row.
create function private.handle_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.profiles (id, full_name)
  values (new.id, coalesce(new.raw_user_meta_data ->> 'full_name', ''));
  return new;
end $$;

create trigger on_auth_user_created after insert on auth.users
  for each row execute function private.handle_new_user();

-- Optimistic lock: the version moves on every update, whoever writes.
create function private.bump_version() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.version := old.version + 1;
  new.updated_at := now();
  return new;
end $$;

create trigger bump_version before update on public.expenses
  for each row execute function private.bump_version();
create trigger bump_version before update on public.cashbox_transactions
  for each row execute function private.bump_version();
create trigger bump_version before update on public.reimbursements
  for each row execute function private.bump_version();
