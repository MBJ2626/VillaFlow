-- Stock module (spec Stocks v1.0, audit of 18/12/2026): shared inventory of the villa.
-- Stock rows never carry an amount: money stays in expenses, a purchase only links to one.
-- Quantities follow the money conventions: numeric(12,3), always > 0 in a movement,
-- the sense is in direction. The quantity of a product is computed (v_stock_levels), never stored.

create table public.stock_categories (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  name text not null check (btrim(name) <> ''),
  sort_order int not null default 0,
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  unique (id, property_id)
);
create index stock_categories_property_idx on public.stock_categories (property_id, sort_order);

create table public.stock_items (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  client_op_id uuid not null unique,
  category_id uuid not null,
  name text not null check (btrim(name) <> ''),
  -- Fixed for the life of the product: packs are never turned into units.
  unit text not null
    check (unit in ('unit', 'roll', 'pack', 'bottle', 'liter', 'kg', 'box', 'bag')),
  minimum_quantity numeric(12,3) not null default 0
    check (minimum_quantity >= 0 and minimum_quantity <> 'NaN'),
  target_quantity numeric(12,3) check (target_quantity > 0 and target_quantity <> 'NaN'),
  location text,
  brand text,
  notes text,
  status text not null default 'active' check (status in ('active', 'archived')),
  archived_at timestamptz,
  created_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  foreign key (category_id, property_id) references public.stock_categories (id, property_id),
  constraint stock_items_archive_fields check ((status = 'archived') = (archived_at is not null)),
  -- Decimals only where they make sense: litres and kilograms.
  constraint stock_items_whole_quantities check (
    unit in ('liter', 'kg')
    or (minimum_quantity = trunc(minimum_quantity)
        and (target_quantity is null or target_quantity = trunc(target_quantity))))
);
create index stock_items_property_idx on public.stock_items (property_id);
-- Two active products with the same name would split one stock in two.
create unique index stock_items_one_active_name
  on public.stock_items (property_id, lower(btrim(name))) where status = 'active';

-- One purchase received in stock: the link between a ticket and its stock entries.
-- expense_id is the only way money enters the picture; lot 5 decides when it may stay empty.
create table public.stock_receptions (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  client_op_id uuid not null unique,
  expense_id uuid,
  reception_date date not null,
  note text,
  created_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  unique (id, property_id),
  foreign key (expense_id, property_id) references public.expenses (id, property_id)
);
create index stock_receptions_property_idx on public.stock_receptions (property_id);
create index stock_receptions_expense_idx on public.stock_receptions (expense_id);

-- Never updated, never deleted: a correction is a new movement that names the one it reverses.
create table public.stock_movements (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  -- Empty for the movements a reception creates: the reception carries the key.
  client_op_id uuid unique,
  stock_item_id uuid not null,
  kind text not null check (kind in ('in', 'out', 'adjustment')),
  reason text not null check (reason in (
    'purchase', 'restock', 'return',
    'consumption', 'damaged', 'other',
    'count', 'entry_error', 'difference', 'reversal')),
  direction text not null check (direction in ('in', 'out')),
  quantity numeric(12,3) not null check (quantity > 0 and quantity <> 'NaN'),
  quantity_before numeric(12,3) not null check (quantity_before >= 0),
  quantity_after numeric(12,3) not null check (quantity_after >= 0),
  movement_date date not null,
  comment text,
  expense_id uuid,
  reception_id uuid,
  reverses_id uuid unique,
  created_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  unique (id, property_id),
  foreign key (stock_item_id, property_id) references public.stock_items (id, property_id),
  foreign key (expense_id, property_id) references public.expenses (id, property_id),
  foreign key (reception_id, property_id) references public.stock_receptions (id, property_id),
  foreign key (reverses_id, property_id) references public.stock_movements (id, property_id),
  constraint stock_direction_matches_kind check (
    kind = 'adjustment' or direction = case kind when 'in' then 'in' else 'out' end),
  constraint stock_reason_matches_kind check (
    reason = 'reversal'
    or (kind = 'in' and reason in ('purchase', 'restock', 'return'))
    or (kind = 'out' and reason in ('consumption', 'damaged', 'other'))
    or (kind = 'adjustment' and reason in ('count', 'entry_error', 'difference'))),
  constraint stock_reversal_link check ((reason = 'reversal') = (reverses_id is not null)),
  constraint stock_adjustment_comment check (
    kind <> 'adjustment' or btrim(coalesce(comment, '')) <> ''),
  constraint stock_quantity_after check (
    quantity_after = quantity_before
      + case direction when 'in' then quantity else -quantity end)
);
create index stock_movements_item_idx on public.stock_movements (stock_item_id, created_at);
create index stock_movements_property_idx
  on public.stock_movements (property_id, movement_date desc);
create index stock_movements_expense_idx on public.stock_movements (expense_id);
create index stock_movements_reception_idx on public.stock_movements (reception_id);

-- The shared shopping list. "Bought" changes nothing in stock: only a reception does.
create table public.shopping_items (
  id uuid primary key default gen_random_uuid(),
  property_id uuid not null references public.properties (id),
  client_op_id uuid not null unique,
  stock_item_id uuid,
  label text,
  wanted_quantity numeric(12,3) check (wanted_quantity > 0 and wanted_quantity <> 'NaN'),
  unit text check (unit in ('unit', 'roll', 'pack', 'bottle', 'liter', 'kg', 'box', 'bag')),
  priority text not null default 'normal' check (priority in ('normal', 'high')),
  note text,
  state text not null default 'to_buy'
    check (state in ('to_buy', 'bought', 'received', 'cancelled')),
  reception_id uuid,
  created_by uuid not null references public.profiles (id),
  updated_by uuid not null references public.profiles (id),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  version int not null default 1,
  unique (id, property_id),
  foreign key (stock_item_id, property_id) references public.stock_items (id, property_id),
  foreign key (reception_id, property_id) references public.stock_receptions (id, property_id),
  constraint shopping_product_or_label check (
    (stock_item_id is null) <> (btrim(coalesce(label, '')) = '')),
  constraint shopping_received_link check ((state = 'received') = (reception_id is not null))
);
create index shopping_items_property_idx on public.shopping_items (property_id, state);

-- private.bump_version() reads eur_rate, which stock rows do not have.
create function private.bump_stock_version() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.version := old.version + 1;
  new.updated_at := now();
  return new;
end $$;

create trigger bump_version before update on public.stock_items
  for each row execute function private.bump_stock_version();
create trigger bump_version before update on public.shopping_items
  for each row execute function private.bump_stock_version();

-- Quantity and status of each product, from its movements (spec Stocks section 7).
create view public.v_stock_levels with (security_invoker = true) as
select
  i.id as stock_item_id,
  i.property_id,
  q.quantity,
  case when q.quantity = 0 then 'out'
       when q.quantity <= i.minimum_quantity then 'low'
       else 'available' end as level,
  case when i.target_quantity is null then null
       else greatest(i.target_quantity - q.quantity, 0)::numeric(12,3) end as suggested_quantity
from public.stock_items i
cross join lateral (
  select coalesce(sum(case m.direction when 'in' then m.quantity else -m.quantity end), 0)
    ::numeric(12,3) as quantity
  from public.stock_movements m
  where m.stock_item_id = i.id
) q
where i.status = 'active';

-- Every villa starts with the categories of the spec (section 4).
create function private.add_stock_categories(p_property_id uuid) returns void
language sql security definer set search_path = '' as $$
  insert into public.stock_categories (property_id, name, sort_order)
  select p_property_id, c.name, c.ord
  from unnest(array[
    'Hygiène et salle de bain', 'Nettoyage', 'Consommables', 'Cuisine et accueil', 'Piscine',
    'Entretien et petites réparations', 'Linge et literie', 'Autres'])
    with ordinality as c (name, ord)
$$;

create function private.add_stock_categories_to_new_villa() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform private.add_stock_categories(new.id);
  return null;
end $$;

create trigger add_stock_categories after insert on public.properties
  for each row execute function private.add_stock_categories_to_new_villa();

-- Villas created before this migration.
select private.add_stock_categories(id) from public.properties;
