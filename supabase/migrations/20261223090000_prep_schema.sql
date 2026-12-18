-- "Préparer la villa" (decisions of Benja, 18/12/2026, docs/PREPARATION.md): the checklist the
-- manager goes through before a new tenant arrives. Nothing here carries money or stock: ticking a
-- task or flagging it never creates an expense, a stock movement or a shopping line.

-- The villa's own checklist, by room. A preparation copies it when it starts: changing it later
-- never touches a preparation already started.
create table public.prep_checklist_items (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  -- Empty for the default checklist, which no app created.
  client_op_id uuid unique,
  zone text not null check (btrim(zone) <> ''),
  zone_order int not null default 0,
  sort_order int not null default 0,
  title text not null check (btrim(title) <> ''),
  help text,
  is_required boolean not null default true,
  stock_item_id uuid,
  is_active boolean not null default true,
  created_by uuid references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  foreign key (stock_item_id, property_id) references public.stock_items (id, property_id)
);
create index prep_checklist_items_property_idx
  on public.prep_checklist_items (property_id, zone_order, sort_order);

-- One preparation per arrival. Its deadline is the tenant's check-in, never a date per task.
create table public.prep_sessions (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  client_op_id uuid not null unique,
  title text not null default 'Préparation de la villa' check (btrim(title) <> ''),
  checkin_date date not null,
  checkin_time time,
  note text,
  state text not null default 'in_progress' check (state in ('in_progress', 'ready')),
  closed_by uuid references public.profiles (id),
  closed_at timestamptz,
  created_by uuid not null references public.profiles (id),
  updated_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  constraint prep_sessions_closed_fields check (
    (state = 'ready') = (closed_at is not null) and (closed_at is null) = (closed_by is null))
);
create index prep_sessions_property_idx on public.prep_sessions (property_id, created_at desc);
-- Two preparations open at once would split the work in two.
create unique index prep_sessions_one_open
  on public.prep_sessions (property_id) where state = 'in_progress';

-- The frozen copy of the checklist, plus the tasks added during the preparation.
create table public.prep_tasks (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  session_id uuid not null,
  -- Empty for the tasks copied from the checklist: the preparation carries the key.
  client_op_id uuid unique,
  checklist_item_id uuid,
  zone text not null check (btrim(zone) <> ''),
  zone_order int not null default 0,
  sort_order int not null default 0,
  title text not null check (btrim(title) <> ''),
  help text,
  is_required boolean not null default true,
  state text not null default 'todo' check (state in ('todo', 'done', 'not_applicable')),
  na_reason text,
  flagged boolean not null default false,
  flag_reason text check (flag_reason in ('missing_product', 'repair', 'intervention', 'other')),
  note text,
  stock_item_id uuid,
  done_by uuid references public.profiles (id),
  done_at timestamptz,
  created_by uuid not null references public.profiles (id),
  updated_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  foreign key (session_id, property_id) references public.prep_sessions (id, property_id),
  foreign key (checklist_item_id, property_id)
    references public.prep_checklist_items (id, property_id),
  foreign key (stock_item_id, property_id) references public.stock_items (id, property_id),
  constraint prep_tasks_done_fields check (
    (state = 'todo') = (done_at is null) and (done_at is null) = (done_by is null)),
  constraint prep_tasks_na_reason check (state = 'not_applicable' or na_reason is null),
  constraint prep_tasks_flag_fields check (flagged = (flag_reason is not null))
);
create index prep_tasks_session_idx on public.prep_tasks (session_id, zone_order, sort_order);
create index prep_tasks_property_idx on public.prep_tasks (property_id);

-- private.bump_stock_version() only touches version and updated_at, which these tables share.
create trigger bump_version before update on public.prep_checklist_items
  for each row execute function private.bump_stock_version();
create trigger bump_version before update on public.prep_sessions
  for each row execute function private.bump_stock_version();
create trigger bump_version before update on public.prep_tasks
  for each row execute function private.bump_stock_version();

-- The default checklist of the villa (two bedrooms, a living room, an open kitchen, a bathroom, a
-- pergola, plants and a small garden, a barbecue corner). A task tied to a stock product only
-- points to it when the villa already follows a product of that name: the link never moves stock.
create function private.add_prep_checklist(p_property_id uuid) returns void
language sql security definer set search_path = '' as $$
  insert into public.prep_checklist_items
    (property_id, zone, zone_order, sort_order, title, is_required, stock_item_id)
  select p_property_id, c.zone, c.zone_order, c.sort_order, c.title, c.is_required,
         (select s.id from public.stock_items s
          where s.property_id = p_property_id and s.status = 'active'
            and lower(btrim(s.name)) = lower(c.stock_name))
  from (values
    ('Entrée et accès', 1, 1, 'Préparer les clés et consignes d''accès', true, null),
    ('Entrée et accès', 1, 2, 'Vérifier serrure et portail', true, null),
    ('Entrée et accès', 1, 3, 'Nettoyer l''entrée et vérifier l''éclairage', true, null),
    ('Salon', 2, 1, 'Dépoussiérer surfaces et meubles', true, null),
    ('Salon', 2, 2, 'Aspirer et laver le sol', true, null),
    ('Salon', 2, 3, 'Vérifier télécommandes, télé et éclairage', true, null),
    ('Cuisine américaine', 3, 1, 'Nettoyer plans de travail, évier et plaques', true, null),
    ('Cuisine américaine', 3, 2, 'Vider et nettoyer le réfrigérateur', true, null),
    ('Cuisine américaine', 3, 3, 'Vérifier vaisselle et ustensiles', true, null),
    ('Cuisine américaine', 3, 4, 'Consommables de base', true, null),
    ('Cuisine américaine', 3, 5, 'Sortir les déchets et remettre des sacs-poubelle', true,
     'Sacs-poubelle'),
    ('Chambre 1', 4, 1, 'Draps et taies propres', true, null),
    ('Chambre 1', 4, 2, 'Dépoussiérer et laver le sol', true, null),
    ('Chambre 1', 4, 3, 'Vérifier placard, cintres et lampes', true, null),
    ('Chambre 2', 5, 1, 'Draps et taies propres', true, null),
    ('Chambre 2', 5, 2, 'Dépoussiérer et laver le sol', true, null),
    ('Chambre 2', 5, 3, 'Vérifier placard, cintres et lampes', true, null),
    ('Salle de bain', 6, 1, 'Nettoyer et désinfecter sanitaires, douche et lavabo', true, null),
    ('Salle de bain', 6, 2, 'Serviettes propres', true, null),
    ('Salle de bain', 6, 3, 'Papier toilette', true, 'Papier toilette'),
    ('Salle de bain', 6, 4, 'Savon et produits d''accueil', true, 'Savon'),
    ('Pergola', 7, 1, 'Nettoyer le sol et le mobilier', true, null),
    ('Pergola', 7, 2, 'Vérifier l''éclairage extérieur', false, null),
    ('Plantes et petit jardin', 8, 1, 'Arroser les plantes et les vases', true, null),
    ('Plantes et petit jardin', 8, 2, 'Ramasser feuilles et déchets du jardin', true, null),
    ('Coin barbecue', 9, 1, 'Nettoyer la grille et vider les cendres', true, null),
    ('Coin barbecue', 9, 2, 'Vérifier le charbon', false, 'Charbon'),
    ('Dernière vérification', 10, 1, 'Dernier tour : fenêtres et portes', true, null),
    ('Dernière vérification', 10, 2, 'Poubelles évacuées', true, null)
  ) as c (zone, zone_order, sort_order, title, is_required, stock_name)
$$;

create function private.add_prep_checklist_to_new_villa() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform private.add_prep_checklist(new.id);
  return null;
end $$;

create trigger add_prep_checklist after insert on public.properties
  for each row execute function private.add_prep_checklist_to_new_villa();

-- Villas created before this migration.
select private.add_prep_checklist(id) from public.properties;

revoke all on all functions in schema private from public, anon;
