-- Roadmap P1, quick inventory: several products counted at once. Each product whose count differs
-- gets the usual adjustment ("count"), so history and quantities stay as with one count at a time.
-- Choices of Benja (19/12/2026): the counted quantity wins at sync time (4A), and the products that
-- become low or run out are told in ONE notification (3A), not one per product.

-- The count tells once for all its products: the trigger stays quiet while it runs.
create or replace function private.notify_stock_movement() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_item public.stock_items;
begin
  if current_setting('villaflow.stock_count', true) = 'on' then return null; end if;
  select * into v_item from public.stock_items where id = new.stock_item_id;
  perform private.notify_stock_level(v_item,
    private.stock_level(new.quantity_before, v_item.minimum_quantity),
    private.stock_level(new.quantity_after, v_item.minimum_quantity),
    new.quantity_after);
  return null;
end $$;

-- p_payload: property_id, movement_date, comment, lines [{stock_item_id, counted_quantity}].
-- The movement of a product takes a key made from p_client_op_id and the product, so a count sent
-- twice (network cut after the server answered) changes nothing the second time. A product equal to
-- its count, or archived since, is left alone. Returns how many products were adjusted.
create function public.record_stock_count(p_payload jsonb, p_client_op_id uuid)
returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  v_property uuid := (p_payload ->> 'property_id')::uuid;
  v_date date := (p_payload ->> 'movement_date')::date;
  v_comment text := nullif(btrim(p_payload ->> 'comment'), '');
  v_line jsonb;
  v_item public.stock_items;
  v_key uuid;
  v_before numeric;
  v_counted numeric;
  v_level_before int;
  v_level_after int;
  v_adjusted int := 0;
  v_worse public.stock_items[] := '{}';
  v_after numeric[] := '{}';
  v_levels int[] := '{}';
  v_names text;
begin
  perform private.lock_property(v_property);
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  if jsonb_typeof(p_payload -> 'lines') is distinct from 'array' then perform private.fail('LINES_REQUIRED'); end if;
  if exists (
    select 1 from public.stock_movements m, jsonb_array_elements(p_payload -> 'lines') l
    where m.client_op_id = md5(p_client_op_id::text || (l ->> 'stock_item_id'))::uuid) then
    if exists (
      select 1 from public.stock_movements m, jsonb_array_elements(p_payload -> 'lines') l
      where m.client_op_id = md5(p_client_op_id::text || (l ->> 'stock_item_id'))::uuid
        and m.property_id <> v_property) then
      perform private.fail('CLIENT_OP_ID_CONFLICT');
    end if;
    return jsonb_build_object('adjusted', (
      select count(*) from public.stock_movements m, jsonb_array_elements(p_payload -> 'lines') l
      where m.client_op_id = md5(p_client_op_id::text || (l ->> 'stock_item_id'))::uuid));
  end if;
  if v_date is null then perform private.fail('DATE_REQUIRED'); end if;
  if v_date > private.villa_today(v_property) then perform private.fail('DATE_IN_FUTURE'); end if;
  perform private.require_text(v_comment, 'REASON_REQUIRED');

  perform set_config('villaflow.stock_count', 'on', true);
  for v_line in select * from jsonb_array_elements(p_payload -> 'lines') loop
    select * into v_item from public.stock_items
    where id = (v_line ->> 'stock_item_id')::uuid and property_id = v_property;
    if not found then perform private.fail('NOT_FOUND'); end if;
    continue when v_item.archived_at is not null;
    v_before := private.stock_quantity(v_item.id);
    v_counted := private.parse_quantity(v_line ->> 'counted_quantity', v_item.unit, true);
    continue when v_counted = v_before;
    v_key := md5(p_client_op_id::text || v_item.id::text)::uuid;
    insert into public.stock_movements
      (property_id, client_op_id, stock_item_id, kind, reason, direction, quantity, quantity_before,
       quantity_after, movement_date, comment, created_by)
    values (v_property, v_key, v_item.id, 'adjustment', 'count',
            case when v_counted > v_before then 'in' else 'out' end, abs(v_counted - v_before),
            v_before, v_counted, v_date, v_comment, auth.uid());
    v_adjusted := v_adjusted + 1;
    v_level_before := private.stock_level(v_before, v_item.minimum_quantity);
    v_level_after := private.stock_level(v_counted, v_item.minimum_quantity);
    if v_level_after > v_level_before then
      v_worse := v_worse || v_item;
      v_after := v_after || v_counted;
      v_levels := v_levels || v_level_before;
    end if;
  end loop;
  perform set_config('villaflow.stock_count', 'off', true);

  if cardinality(v_worse) = 1 then
    -- One product: the usual alert, which opens it.
    perform private.notify_stock_level(v_worse[1], v_levels[1],
      private.stock_level(v_after[1], v_worse[1].minimum_quantity), v_after[1]);
  elsif cardinality(v_worse) > 1 then
    select string_agg(w.name, ', ' order by w.name) into v_names from unnest(v_worse) w;
    perform private.notify(v_property, null, 'stock_low', 'Inventaire : produits à racheter',
      format('%s produits sont faibles ou épuisés : %s.', cardinality(v_worse), v_names));
  end if;
  return jsonb_build_object('adjusted', v_adjusted);
end $$;

revoke all on function public.record_stock_count(jsonb, uuid) from public, anon;
grant execute on function public.record_stock_count(jsonb, uuid) to authenticated;
