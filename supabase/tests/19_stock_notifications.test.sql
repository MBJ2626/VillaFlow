-- Stock module, lot 6: told once when a product becomes low or runs out, to both members.
begin;
\ir fixtures.psql
select no_plan();

create function t.told() returns text language plpgsql security definer as $$
declare v text;
begin
  select coalesce(string_agg(i.name || ' ' || n.title, ', ' order by i.name), '') into v
  from public.notifications n join t.ids i on i.id = n.user_id;
  delete from public.notifications;
  return v;
end $$;
create function t.body() returns text language sql security definer as $$
  select translate(min(body), U&'\202F', ' ') from public.notifications $$;
create function t.subject() returns text language sql security definer as $$
  select min(entity_type || ' ' || (entity_id = t.id('paper'))::text) from public.notifications $$;
create function t.move(p_kind text, p_quantity text, p_item text default 'paper') returns public.stock_movements
language sql as $$
  select * from public.record_stock_movement(jsonb_build_object(
    'stock_item_id', t.id(p_item), 'movement_date', current_date::text, 'kind', p_kind,
    'reason', case p_kind when 'in' then 'restock' when 'out' then 'consumption' else 'count' end,
    case p_kind when 'adjustment' then 'counted_quantity' else 'quantity' end, p_quantity,
    'comment', 'Inventaire'), gen_random_uuid()) $$;
grant execute on all functions in schema t to public;

select t.login('owner');
select t.save('shelf', (select id from public.stock_categories
                        where property_id = t.id('villa') order by sort_order limit 1));
select t.save('paper', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('shelf'), 'name', 'Papier toilette', 'unit', 'roll', 'quantity', '10',
  'minimum_quantity', '4'), gen_random_uuid())).id);
select t.save('chlorine', (public.create_stock_item(jsonb_build_object('property_id', t.id('villa'),
  'category_id', t.id('shelf'), 'name', 'Chlore', 'unit', 'kg', 'quantity', '3'), gen_random_uuid())).id);
select is(t.told(), '', 'a new product is not news');

-- Going down
select t.login('manager');
select t.move('out', '5');
select is(t.told(), '', 'still above the threshold: nothing');
select t.move('out', '2');
select is(t.body(), 'Papier toilette : il reste 3 rouleaux. Le seuil est de 4 rouleaux.', 'low, in words');
select is(t.subject(), 'stock_item true', 'it opens the product');
select is(t.told(), 'manager Stock faible, owner Stock faible', 'low: both members, the author too');
select t.move('out', '2');
select is(t.told(), '', 'low again: not told twice');
select t.move('out', '1');
select is(t.body(), 'Papier toilette est épuisé.', 'out, in words');
select is(t.told(), 'manager Produit épuisé, owner Produit épuisé', 'out: both members');

-- Going up, then down again
select t.move('in', '6');
select is(t.told(), '', 'restocked: nothing');
select t.move('out', '6');
select is(t.told(), 'manager Produit épuisé, owner Produit épuisé', 'out once more after a restock');
select t.move('in', '1');
select is(t.told(), '', 'from out to low is better: nothing');

-- Without threshold, nothing before it runs out; a count can make it run out
select t.move('out', '2.5', 'chlorine');
select is(t.told(), '', 'threshold zero: never low');
select t.move('adjustment', '0', 'chlorine');
select is(t.body(), 'Chlore est épuisé.', 'a count at zero');
select is(t.told(), 'manager Produit épuisé, owner Produit épuisé', 'told after a count');

-- A threshold raised above the quantity
select t.move('in', '9');
select is(t.told(), '', '10 rolls again');
select public.update_stock_item(t.id('paper'), '{"minimum_quantity": "12"}', 1);
select is(t.body(), 'Papier toilette : il reste 10 rouleaux. Le seuil est de 12 rouleaux.', 'raised threshold');
select is(t.told(), 'manager Stock faible, owner Stock faible', 'told once');
select public.update_stock_item(t.id('paper'), '{"minimum_quantity": "2"}', 2);
select is(t.told(), '', 'a lower threshold: nothing');

-- A reversal speaks like any movement
select t.save('last', (t.move('out', '10')).id);
select is(t.told(), 'manager Produit épuisé, owner Produit épuisé', 'out');
select public.reverse_stock_movement(t.id('last'), 'Erreur', gen_random_uuid());
select is(t.told(), '', 'undone: back up, nothing');

-- Each person can turn it off
select t.login('owner');
insert into public.notification_preferences (user_id, property_id, type, enabled)
values (t.id('owner'), t.id('villa'), 'stock_low', false);
select t.move('out', '10');
select is(t.told(), 'manager Produit épuisé', 'the owner turned it off');

select public.archive_stock_item(t.id('chlorine'), (select version from public.stock_items where id = t.id('chlorine')));
select is((select count(*)::int from public.stock_movements where stock_item_id = t.id('chlorine')), 3,
          'archived with its movements');

-- Words for each unit (private: read as the database owner)
reset role;
select is(translate(private.stock_words(1.5, 'kg'), U&'\202F', ' '), '1,5 kg', 'kilograms');
select is(private.stock_words(1, 'bottle'), '1 bouteille', 'one');
select is(translate(private.stock_words(1250, 'unit'), U&'\202F', ' '), '1 250 unités', 'thousands');
select is(private.stock_words(2.000, 'liter'), '2 L', 'litres without trailing zeros');

select * from finish();
rollback;
