-- "Préparer la villa", lot 3: editing the villa's checklist, its link to the stock, and the shopping
-- list reached from a task.
begin;
\ir fixtures.psql
select no_plan();

create function t.checkin(p_days int default 3) returns text language sql stable as $$
  select ((now() at time zone 'Africa/Tunis')::date + p_days)::text $$;
create function t.item(p_title text) returns public.prep_checklist_items
language sql stable security definer as $$
  select * from public.prep_checklist_items
  where property_id = t.id('villa') and title = p_title and is_active $$;
create function t.item_version(p_id uuid) returns int language sql stable security definer as $$
  select version from public.prep_checklist_items where id = p_id $$;
create function t.order_of(p_zone text) returns text language sql stable security definer as $$
  select string_agg(title, ' | ' order by sort_order, title) from public.prep_checklist_items
  where property_id = t.id('villa') and is_active and zone = p_zone $$;
create function t.zones() returns text language sql stable security definer as $$
  select string_agg(zone, ' | ' order by zone_order) from (
    select zone, min(zone_order) as zone_order from public.prep_checklist_items
    where property_id = t.id('villa') and is_active group by zone) z $$;
create function t.task(p_session text, p_title text) returns public.prep_tasks
language sql stable security definer as $$
  select * from public.prep_tasks where session_id = t.id(p_session) and title = p_title $$;
create function t.tasks(p_session text) returns int language sql stable security definer as $$
  select count(*)::int from public.prep_tasks where session_id = t.id(p_session) $$;
create function t.listed(p_item uuid) returns int language sql stable security definer as $$
  select count(*)::int from public.shopping_items
  where stock_item_id = p_item and state in ('to_buy', 'bought') $$;
grant execute on all functions in schema t to public;

-- Both members edit the checklist; someone outside the villa does not
select t.login('owner');
select is((public.add_prep_checklist_item(jsonb_build_object(
             'property_id', t.id('villa'), 'zone', 'Salon', 'title', 'Ranger les jeux'),
             gen_random_uuid())).sort_order, 4, 'the owner adds a task at the end of its room');
select t.login('manager');
select lives_ok($$ select public.update_prep_checklist_item((t.item('Ranger les jeux')).id,
                      '{"title": "Ranger les jeux de société"}', (t.item('Ranger les jeux')).version) $$,
                'the manager renames it');
select t.login('stranger');
select throws_ok($$ select public.update_prep_checklist_item(
                      (select id from public.prep_checklist_items where property_id = t.id('villa') limit 1),
                      '{"title": "Rien"}', 1) $$,
                 'P0001', 'NOT_FOUND', 'someone outside the villa cannot change its checklist');
select throws_ok($$ select public.move_prep_checklist_zone(t.id('villa'), 'Salon', 1) $$,
                 'P0001', 'NOT_A_MEMBER', 'nor reorder its rooms');

-- Reordering tasks inside a room
select t.login('owner');
select is(t.order_of('Pergola'), 'Nettoyer le sol et le mobilier | Vérifier l''éclairage extérieur',
          'the pergola as the default checklist has it');
select is((public.move_prep_checklist_item((t.item('Vérifier l''éclairage extérieur')).id, -1,
             (t.item('Vérifier l''éclairage extérieur')).version)).sort_order, 1, 'a task moves up');
select is(t.order_of('Pergola'), 'Vérifier l''éclairage extérieur | Nettoyer le sol et le mobilier',
          'and takes the place of the one above');
select is((public.move_prep_checklist_item((t.item('Vérifier l''éclairage extérieur')).id, -1,
             (t.item('Vérifier l''éclairage extérieur')).version)).sort_order, 1,
          'at the top of its room it stays');
select throws_ok($$ select public.move_prep_checklist_item((t.item('Nettoyer le sol et le mobilier')).id, 1, 0) $$,
                 'P0001', 'VERSION_CONFLICT', 'a move needs the version the member saw');
select throws_ok($$ select public.move_prep_checklist_item((t.item('Nettoyer le sol et le mobilier')).id, 2,
                      (t.item('Nettoyer le sol et le mobilier')).version) $$,
                 'P0001', 'DIRECTION_INVALID', 'one step at a time');

-- Reordering rooms
select is(split_part(t.zones(), ' | ', 1) || ' | ' || split_part(t.zones(), ' | ', 2),
          'Entrée et accès | Salon', 'the rooms in the default order');
select lives_ok($$ select public.move_prep_checklist_zone(t.id('villa'), 'Salon', -1) $$,
                'a room moves up');
select is(split_part(t.zones(), ' | ', 1) || ' | ' || split_part(t.zones(), ' | ', 2),
          'Salon | Entrée et accès', 'with all its tasks');
select lives_ok($$ select public.move_prep_checklist_zone(t.id('villa'), 'Salon', -1) $$,
                'the first room cannot go higher');
select is(split_part(t.zones(), ' | ', 1), 'Salon', 'and stays first');

-- A preparation copies the checklist as it is, then keeps its copy
select t.login('manager');
select t.save('first', (public.start_preparation(jsonb_build_object(
  'property_id', t.id('villa'), 'checkin_date', t.checkin()), gen_random_uuid())).id);
select is(t.tasks('first'), 30, 'the new task is copied');
select is((select zone_order from public.prep_tasks where session_id = t.id('first') and zone = 'Salon' limit 1),
          1, 'with the new order of the rooms');
select t.login('owner');
select lives_ok($$ select public.update_prep_checklist_item((t.item('Aspirer et laver le sol')).id,
                      '{"title": "Laver le sol", "is_required": false}',
                      (t.item('Aspirer et laver le sol')).version) $$,
                'the owner changes a task of the checklist');
select lives_ok($$ select public.deactivate_prep_checklist_item((t.item('Ranger les jeux de société')).id,
                      (t.item('Ranger les jeux de société')).version) $$,
                'and deactivates another');
select lives_ok($$ select public.add_prep_checklist_item(jsonb_build_object(
                      'property_id', t.id('villa'), 'zone', 'Chambre 1', 'title', 'Fermer les volets'),
                      gen_random_uuid()) $$, 'and adds a third');
select is((t.task('first', 'Aspirer et laver le sol')).is_required, true,
          'the preparation in progress keeps the old task');
select is((select count(*)::int from public.prep_tasks where session_id = t.id('first')
           and title in ('Laver le sol', 'Fermer les volets')), 0, 'and gets none of the new ones');
select is((t.task('first', 'Ranger les jeux de société')).state, 'todo',
          'a deactivated task stays in it');
select lives_ok($$ select public.move_prep_checklist_zone(t.id('villa'), 'Salon', 1) $$,
                'reordering the rooms now');
select is((select zone_order from public.prep_tasks where session_id = t.id('first') and zone = 'Salon' limit 1),
          1, 'does not move the rooms of the preparation in progress');

-- The next preparation takes the checklist as it is now
select t.login('manager');
select is((select count(*)::int from (
  select public.set_prep_task_state(id, 'done', null, version) from public.prep_tasks
  where session_id = t.id('first') and is_required and state = 'todo') d), 28, 'the manager does the 28 required tasks');
select is((public.close_preparation(t.id('first'),
             (select version from public.prep_sessions where id = t.id('first')))).state,
          'ready', 'and closes the first preparation');
select t.save('second', (public.start_preparation(jsonb_build_object(
  'property_id', t.id('villa'), 'checkin_date', t.checkin(5)), gen_random_uuid())).id);
select is((t.task('second', 'Laver le sol')).is_required, false, 'the next one has the changed task');
select is((t.task('second', 'Fermer les volets')).zone, 'Chambre 1', 'and the added one');
select is((select count(*)::int from public.prep_tasks where session_id = t.id('second')
           and title = 'Ranger les jeux de société'), 0, 'and not the deactivated one');

-- Linking a task to a product of the stock
select t.login('owner');
select t.save('soap', (public.create_stock_item(jsonb_build_object(
  'property_id', t.id('villa'), 'name', 'Savon liquide', 'unit', 'bottle',
  'category_id', (select id from public.stock_categories where property_id = t.id('villa') limit 1)),
  gen_random_uuid())).id);
select t.login('stranger');
select t.save('foreign', (public.create_stock_item(jsonb_build_object(
  'property_id', t.id('other_villa'), 'name', 'Savon', 'unit', 'bottle',
  'category_id', (select id from public.stock_categories where property_id = t.id('other_villa') limit 1)),
  gen_random_uuid())).id);
select t.login('manager');
select is((public.update_prep_checklist_item((t.item('Savon et produits d''accueil')).id,
             jsonb_build_object('stock_item_id', t.id('soap')),
             (t.item('Savon et produits d''accueil')).version)).stock_item_id,
          t.id('soap'), 'the manager links a task to a product');
select throws_ok($$ select public.update_prep_checklist_item((t.item('Savon et produits d''accueil')).id,
                      jsonb_build_object('stock_item_id', t.id('foreign')),
                      (t.item('Savon et produits d''accueil')).version) $$,
                 'P0001', 'STOCK_ITEM_INVALID', 'never to a product of another villa');
select is((t.task('second', 'Savon et produits d''accueil')).stock_item_id, null,
          'the preparation in progress keeps its task without the link');
select lives_ok($$ select public.update_prep_checklist_item((t.item('Papier toilette')).id,
                      jsonb_build_object('stock_item_id', t.id('soap')), (t.item('Papier toilette')).version) $$,
                'a second task may point to the same product');
select is((public.update_prep_checklist_item((t.item('Papier toilette')).id,
             '{"stock_item_id": null}', (t.item('Papier toilette')).version)).stock_item_id,
          null, 'a link is taken off');

-- The shopping list reached from a task: one open line per product
select t.save('line', (public.add_shopping_item(jsonb_build_object(
  'property_id', t.id('villa'), 'stock_item_id', t.id('soap')), gen_random_uuid())).id);
select throws_ok($$ select public.add_shopping_item(jsonb_build_object(
                      'property_id', t.id('villa'), 'stock_item_id', t.id('soap')), gen_random_uuid()) $$,
                 'P0001', 'ALREADY_LISTED', 'a second line for the same product is refused');
select is(t.listed(t.id('soap')), 1, 'the product is listed once');
select lives_ok($$ select public.set_shopping_state(t.id('line'), 'bought',
                      (select version from public.shopping_items where id = t.id('line'))) $$,
                'once bought');
select throws_ok($$ select public.add_shopping_item(jsonb_build_object(
                      'property_id', t.id('villa'), 'stock_item_id', t.id('soap')), gen_random_uuid()) $$,
                 'P0001', 'ALREADY_LISTED', 'it is still not listed twice');
select is((select count(*)::int from public.expenses where property_id = t.id('villa'))
          || '/' || (select count(*)::int from public.stock_movements where stock_item_id = t.id('soap')),
          '0/0', 'listing a product makes no expense and no stock movement');

select * from finish();
rollback;
