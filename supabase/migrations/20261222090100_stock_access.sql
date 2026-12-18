-- Stock tables: read by the members of the villa, written only through RPCs (lots 2 to 5).
-- Owner and manager have the same rights on stock (spec Stocks section 12).

alter table public.stock_categories enable row level security;
alter table public.stock_items enable row level security;
alter table public.stock_receptions enable row level security;
alter table public.stock_movements enable row level security;
alter table public.shopping_items enable row level security;

grant select on public.stock_categories, public.stock_items, public.stock_receptions,
  public.stock_movements, public.shopping_items, public.v_stock_levels
to authenticated;

-- As for the money: even the service key goes through the RPCs.
revoke insert, update, delete, truncate on
  public.stock_categories, public.stock_items, public.stock_receptions,
  public.stock_movements, public.shopping_items
from service_role;

create policy members_read on public.stock_categories for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.stock_items for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.stock_receptions for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.stock_movements for select to authenticated
  using (property_id in (select private.my_property_ids()));
create policy members_read on public.shopping_items for select to authenticated
  using (property_id in (select private.my_property_ids()));
