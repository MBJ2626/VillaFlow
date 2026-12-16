begin;
\ir fixtures.psql
select no_plan();

select is((select count(*)::int from pg_class where relnamespace = 'public'::regnamespace
           and relkind = 'r' and not relrowsecurity), 0, 'RLS enabled on every table');
select is((select count(*)::int from information_schema.role_table_grants
           where grantee = 'anon' and table_schema = 'public'), 0, 'anon has no table grant');
select is((select count(*)::int from pg_proc
           where pronamespace = 'public'::regnamespace
             and has_function_privilege('anon', oid, 'execute')), 0, 'anon cannot call any RPC');
select is((select count(*)::int from pg_proc
           where pronamespace = 'private'::regnamespace
             and has_function_privilege('authenticated', oid, 'execute')), 5,
          'only the five RLS helpers are callable in private');
select is((select count(*)::int
           from unnest(array['expenses', 'cashbox_transactions', 'personal_advances',
             'reimbursements', 'reimbursement_allocations', 'activity_logs']) tbl,
                unnest(array['anon', 'authenticated', 'service_role']) r,
                unnest(array['insert', 'update', 'delete', 'truncate']) priv
           where has_table_privilege(r, 'public.' || tbl, priv)
              or (priv in ('insert', 'update')
                  and has_any_column_privilege(r, 'public.' || tbl, priv))),
          0, 'no API role can write a financial table');

create function t.seen() returns jsonb language plpgsql as $$
declare v jsonb := '{}'; v_table text; v_count int;
begin
  foreach v_table in array array['properties', 'property_members', 'categories', 'expenses',
    'cashbox_transactions', 'personal_advances', 'reimbursements', 'reimbursement_allocations',
    'attachments', 'comments', 'activity_logs', 'v_cashbox_balance', 'v_advance_balances',
    'v_monthly_summary'] loop
    execute format('select count(*) from public.%I where %I = $1', v_table,
      case when v_table = 'properties' then 'id' else 'property_id' end)
      into v_count using t.id('villa');
    v := v || jsonb_build_object(v_table, v_count);
  end loop;
  select count(*) into v_count from storage.objects
  where bucket_id = 'attachments' and name like t.id('villa') || '/%';
  return v || jsonb_build_object('storage', v_count);
end $$;
grant execute on function t.seen() to public;

-- Scenario 1: both members see the same data
select t.login('owner');
select t.cash('opening_balance', '1000');
select t.save('expense', (t.expense('cashbox', '100')).id);
select t.login('manager');
select t.save('advance_expense', (t.expense('manager_personal', '50')).id);
select t.save('reimbursement',
  (t.reimburse('cashbox', '20', t.advance(t.id('advance_expense'))::text, '20')).id);
insert into attachments (property_id, expense_id, storage_path, file_name, mime_type, file_size)
  values (t.id('villa'), t.id('expense'), t.id('villa') || '/recu.jpg', 'recu.jpg', 'image/jpeg', 10);
insert into comments (property_id, entity_type, entity_id, body)
  values (t.id('villa'), 'expense', t.id('expense'), 'Bonjour');
insert into storage.objects (bucket_id, name) values ('attachments', t.id('villa') || '/recu.jpg');


select is((select min(value::int) from jsonb_each_text(t.seen())), 1, 'manager sees every kind of data');
select set_config('t.manager_sees', t.seen()::text, true);
select t.login('owner');
select is(t.seen(), current_setting('t.manager_sees')::jsonb, 'owner sees exactly the same data');

-- Exit criterion: direct writes refused
select throws_ok($$insert into expenses (property_id) values (t.id('villa'))$$, '42501', null, 'no direct expense insert');
select throws_ok($$update expenses set amount = 1$$, '42501', null, 'no direct expense update');
select throws_ok($$delete from expenses$$, '42501', null, 'no direct expense delete');
select throws_ok($$update cashbox_transactions set amount = 1$$, '42501', null, 'no direct cash update');
select throws_ok($$update activity_logs set reason = 'x'$$, '42501', null, 'history is read-only');
select throws_ok($$update properties set owner_id = t.id('manager')$$, '42501', null, 'ownership cannot be changed');
select throws_ok($$delete from categories$$, '42501', null, 'categories are never deleted');

-- Settings and categories
select lives_ok($$update properties set low_cash_threshold = 300 where id = t.id('villa')$$, 'owner edits settings');
select is((select low_cash_threshold from properties where id = t.id('villa')), 300.000, 'setting saved');
select t.login('manager');
update properties set name = 'Autre' where id = t.id('villa');
select is((select name from properties where id = t.id('villa')), 'Villa A', 'manager cannot edit settings');
select lives_ok($$insert into categories (property_id, name) values (t.id('villa'), 'Sécurité')$$, 'manager adds a category by default');
select t.login('owner');
update properties set manager_can_manage_categories = false where id = t.id('villa');
select t.login('manager');
select throws_ok($$insert into categories (property_id, name) values (t.id('villa'), 'Non')$$, '42501', null, 'manager blocked when the setting is off');
update categories set name = 'Changée', is_active = false where property_id = t.id('villa');
select is((select count(*)::int from categories where name = 'Changée' or not is_active), 0, 'nor can the manager rename or deactivate');

-- Comments
select t.login('owner');
update comments set body = 'Modifié par un autre';
select is((select body from comments), 'Bonjour', 'only the author edits a comment');
select t.login('manager');
update comments set body = 'Corrigé';
select is((select body from comments where edited_at is not null), 'Corrigé', 'author edits within 15 minutes');
select t.logout();
update comments set created_at = now() - interval '16 minutes';
select t.login('manager');
update comments set body = 'Trop tard';
select is((select body from comments), 'Corrigé', 'comment frozen after 15 minutes');
select throws_ok($$delete from comments$$, '42501', null, 'comments are never deleted');

-- Exit criterion and scenario 14: another villa sees and touches nothing
select t.login('stranger');
select is((select max(value::int) from jsonb_each_text(t.seen())), 0, 'stranger sees nothing, files included');
select is((select count(*)::int from profiles), 1, 'stranger sees only their own profile');
select throws_ok($$select t.expense('owner_direct', '10')$$, 'P0001', 'NOT_A_MEMBER', 'stranger cannot add an expense');
select throws_ok($$select void_expense(t.id('expense'), 'x')$$, 'P0001', 'NOT_FOUND', 'stranger cannot void');
select throws_ok($$insert into attachments (property_id, expense_id, storage_path, file_name, mime_type, file_size)
  values (t.id('villa'), t.id('expense'), t.id('villa') || '/x.jpg', 'x.jpg', 'image/jpeg', 10)$$, '42501', null, 'stranger cannot attach a file');
select throws_ok($$insert into storage.objects (bucket_id, name) values ('attachments', t.id('villa') || '/x.jpg')$$, '42501', null, 'stranger cannot upload');
select throws_ok($$insert into comments (property_id, entity_type, entity_id, body)
  values (t.id('other_villa'), 'expense', t.id('expense'), 'x')$$, '42501', null, 'cannot comment a foreign operation from own villa');

-- Scenario 15: removed member
select t.logout();
insert into device_tokens (user_id, fcm_token) values (t.id('manager'), 'token');
insert into auth.sessions (id, user_id) values (gen_random_uuid(), t.id('manager'));
insert into notifications (user_id, property_id, type, title, body)
  values (t.id('manager'), t.id('villa'), 'expense_created', 't', 'b');
select t.login('owner');
select is((remove_member(t.id('villa'), t.id('manager'))).status, 'removed', 'owner removes the manager');
select is((select full_name from profiles where id = t.id('manager')), 'Manager', 'their name stays visible');
select t.login('manager');
select is((select max(value::int) from jsonb_each_text(t.seen())), 0, 'removed member sees nothing');
select is((select count(*)::int from notifications), 0, 'nor their notifications for that villa');
select throws_ok($$select t.expense('owner_direct', '10')$$, 'P0001', 'NOT_A_MEMBER', 'nor can they write');
select t.logout();
select is((select count(*)::int from device_tokens where user_id = t.id('manager')), 0, 'push tokens removed');
select is((select count(*)::int from auth.sessions where user_id = t.id('manager')), 0, 'sessions revoked');

select * from finish();
rollback;
