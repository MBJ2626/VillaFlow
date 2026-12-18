-- Stock alerts (spec Stocks section 7): told once, when a product becomes low or runs out, and to
-- everyone, like the cashbox under its threshold. Nothing while the level stays the same, nothing
-- when it gets better.

alter table public.notifications drop constraint notifications_type_check;
alter table public.notifications add constraint notifications_type_check check (type in (
  'expense_created', 'advance_created', 'top_up_created', 'cash_low', 'reimbursement_created',
  'comment_added', 'monthly_report', 'stock_low'));
alter table public.notification_preferences drop constraint notification_preferences_type_check;
alter table public.notification_preferences add constraint notification_preferences_type_check
  check (type in (
    'expense_created', 'advance_created', 'top_up_created', 'cash_low', 'reimbursement_created',
    'comment_added', 'monthly_report', 'stock_low'));

-- 0 available, 1 low, 2 out: the app's rule (domain/Stock.kt stockLevel). With a threshold of zero,
-- nothing is low before it runs out.
create function private.stock_level(p_quantity numeric, p_minimum numeric) returns int
language sql immutable set search_path = '' as $$
  select case when p_quantity = 0 then 2 when p_quantity <= p_minimum then 1 else 0 end
$$;

-- '2 rouleaux', '1,5 kg', written as in the app.
create function private.stock_words(p_quantity numeric, p_unit text) returns text
language sql immutable set search_path = '' as $$
  with n as (
    select translate(rtrim(to_char(p_quantity, 'FM999,999,990.999'), '.'), ',.', U&'\202F,') as number,
           p_quantity < 2 as one)
  select n.number || ' ' || case p_unit
    when 'liter' then 'L'
    when 'kg' then 'kg'
    when 'unit' then case when n.one then 'unité' else 'unités' end
    when 'roll' then case when n.one then 'rouleau' else 'rouleaux' end
    when 'pack' then case when n.one then 'paquet' else 'paquets' end
    when 'bottle' then case when n.one then 'bouteille' else 'bouteilles' end
    when 'box' then case when n.one then 'boîte' else 'boîtes' end
    when 'bag' then case when n.one then 'sac' else 'sacs' end
    else p_unit end
  from n
$$;

create function private.notify_stock_level(
  p_item public.stock_items, p_before int, p_after int, p_quantity numeric)
returns void
language plpgsql security definer set search_path = '' as $$
begin
  if p_item.status <> 'active' or p_after <= p_before then return; end if;
  if p_after = 2 then
    perform private.notify(p_item.property_id, null, 'stock_low', 'Produit épuisé',
      format('%s est épuisé.', p_item.name), 'stock_item', p_item.id);
  else
    perform private.notify(p_item.property_id, null, 'stock_low', 'Stock faible',
      format('%s : il reste %s. Le seuil est de %s.', p_item.name,
             private.stock_words(p_quantity, p_item.unit),
             private.stock_words(p_item.minimum_quantity, p_item.unit)),
      'stock_item', p_item.id);
  end if;
end $$;

-- Each movement records the quantity before and after it, under the villa lock.
create function private.notify_stock_movement() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_item public.stock_items;
begin
  select * into v_item from public.stock_items where id = new.stock_item_id;
  perform private.notify_stock_level(v_item,
    private.stock_level(new.quantity_before, v_item.minimum_quantity),
    private.stock_level(new.quantity_after, v_item.minimum_quantity),
    new.quantity_after);
  return null;
end $$;
create trigger notify_stock_level after insert on public.stock_movements
  for each row execute function private.notify_stock_movement();

-- A threshold raised above the quantity makes the product low without any movement.
create function private.notify_stock_threshold() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_quantity numeric := private.stock_quantity(new.id);
begin
  perform private.notify_stock_level(new,
    private.stock_level(v_quantity, old.minimum_quantity),
    private.stock_level(v_quantity, new.minimum_quantity),
    v_quantity);
  return null;
end $$;
create trigger notify_stock_threshold after update of minimum_quantity on public.stock_items
  for each row when (new.minimum_quantity > old.minimum_quantity)
  execute function private.notify_stock_threshold();

revoke all on all functions in schema private from public, anon;
