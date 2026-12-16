begin;
\ir fixtures.psql
select no_plan();

-- What was told since the last call: "who type", in alphabetical order.
create function t.told() returns text language plpgsql security definer as $$
declare v text;
begin
  select coalesce(string_agg(i.name || ' ' || n.type, ', ' order by i.name, n.type), '') into v
  from public.notifications n join t.ids i on i.id = n.user_id;
  delete from public.notifications;
  return v;
end $$;
create function t.body() returns text language sql security definer as $$
  select translate(string_agg(body, ' | ' order by type), U&'\202F', ' ')
  from public.notifications $$;
grant execute on function t.told(), t.body() to public;

-- Spec 5.9, one event after the other. The threshold is 200 DT.
select t.login('owner');
select t.cash('opening_balance', '100');
select is(t.told(), '', 'an opening balance under the threshold is not news');
select t.cash('top_up', '1400.5');
select is(t.body(), 'Owner a ajouté 1 400,500 DT à la caisse.', 'amounts are written as in the app');
select is(t.told(), 'manager top_up_created', 'top-up: the other member');
select t.save('expense', (t.expense('cashbox', '100')).id);
select is((select count(*)::int from notifications), 0, 'the author does not see it');
select is(t.body(), 'Owner a ajouté « Test » : 100,000 DT.', 'new expense, in words');
select is(t.told(), 'manager expense_created', 'expense: the other member');
select t.login('manager');
select t.save('personal', (t.expense('manager_personal', '50')).id);
select is(t.body(), 'Manager a avancé 50,000 DT pour « Test ».', 'new advance, in words');
select is(t.told(), 'owner advance_created', 'advance by the manager: the owner, once');
select t.login('owner');
select t.expense('manager_personal', '10');
select is(t.told(), 'manager expense_created', 'advance entered by the owner: the manager');
select t.save('reimbursement',
  (t.reimburse('owner_direct', '20', t.advance(t.id('personal'))::text, '20')).id);
select is(t.told(), 'manager reimbursement_created', 'reimbursement: the other member');
select t.login('manager');
insert into comments (property_id, entity_type, entity_id, body)
  values (t.id('villa'), 'expense', t.id('expense'), E'Facture reçue,\n merci');
select is(t.body(), 'Manager, sur « Test » : Facture reçue, merci', 'new comment, in words');
select is(t.told(), 'owner comment_added', 'comment: the other member');
insert into comments (property_id, entity_type, entity_id, body)
  values (t.id('villa'), 'reimbursement', t.id('reimbursement'), repeat('a', 400));
select is(length(t.body()) < 230, true, 'a long comment is cut');
select is(t.told(), 'owner comment_added', 'comment on a reimbursement');

-- The threshold, told to both, once. Balance: 1400.5
select t.save('big', (t.expense('cashbox', '1200.5')).id);
select is(t.told(), 'owner expense_created', 'exactly at the threshold is not under it');
select t.save('small', (t.expense('cashbox', '50')).id);
select is((select translate(body, U&'\202F', ' ') from notifications where type = 'cash_low'),
  'Il reste 150,000 DT dans la caisse. Le seuil est de 200,000 DT.', 'the author is told too');
select is(t.told(), 'manager cash_low, owner cash_low, owner expense_created',
  'cash under the threshold: both');
select t.expense('cashbox', '10');
select is(t.told(), 'owner expense_created', 'still under the threshold: not told again');
select void_expense(t.id('big'), 'Erreur');
select is(t.told(), '', 'a cancellation is not announced');
select t.login('manager');
select t.cash('adjustment', '1250', 'out');
select is(t.told(), 'manager cash_low, owner cash_low', 'back above, then under again: told again');
select t.login('owner');
select t.cash('adjustment', '1000', 'in');
select t.cash('other_income', '10');
select is(t.told(), '', 'adjustments and other income are not in the list of the spec');

-- Corrections
select t.login('manager');
select t.save('other', (t.expense('cashbox', '30')).id);
select t.told();
select update_expense(t.id('other'), '{"title": "Autre", "amount": "31"}', 1);
select is(t.told(), '', 'a correction is not announced');
select update_expense(t.id('other'), '{"funding_source": "manager_personal"}', 2);
select is(t.told(), 'owner advance_created', 'unless it creates an advance');
select update_expense(t.id('other'), '{"amount": "5"}', 3);
select is(t.told(), '', 'the advance is announced once');

-- An expense sent twice by a phone that lost the answer
select t.save('op', gen_random_uuid());
select t.expense('owner_direct', '5', t.id('op'));
select t.expense('owner_direct', '5', t.id('op'));
select is(t.told(), 'owner expense_created', 'sent twice, told once');

-- Preferences
select t.login('owner');
insert into notification_preferences (property_id, type, enabled)
  values (t.id('villa'), 'advance_created', false);
select throws_ok($$insert into notification_preferences (property_id, type)
  values (t.id('villa'), 'nonsense')$$, '23514', null, 'unknown types are refused');
select t.login('manager');
select t.expense('manager_personal', '5');
select is(t.told(), 'owner expense_created', 'without "new advance", it is a new expense');
select t.login('owner');
insert into notification_preferences (property_id, type, enabled)
  values (t.id('villa'), 'expense_created', false);
select t.login('manager');
select t.expense('manager_personal', '5');
select is(t.told(), '', 'both types switched off');
select t.login('owner');
update notification_preferences set enabled = true where property_id = t.id('villa');
select t.expense('owner_direct', '5');
select is(t.told(), 'manager expense_created', 'a preference only concerns its owner');

-- Monthly report
select t.logout();
update properties set created_at = '2026-11-05' where id = t.id('villa');
update properties set created_at = '2026-12-02' where id = t.id('other_villa');
delete from property_members where property_id not in (t.id('villa'), t.id('other_villa'));
select private.send_monthly_reports('2026-12-01 08:00+00');
select is((select string_agg(distinct title, ',') from notifications), 'Rapport de novembre 2026',
  'the month before');
select is((select string_agg(distinct translate(body, U&'\202F', ' '), ',') from notifications),
  (select format('%s dépenses pour un total de %s DT.', count(*),
                 replace(sum(amount)::text, '.', ','))
   from expenses where property_id = t.id('villa') and status = 'active'
     and expense_date between '2026-11-01' and '2026-11-30'), 'its figures, without cancelled ones');
select private.send_monthly_reports('2026-12-01 09:00+00');
select is(t.told(), 'manager monthly_report, owner monthly_report',
  'both members, once, and not a villa created since');
select private.send_monthly_reports('2027-01-01 08:00+00');
select is((select string_agg(distinct title || ' ' || body, ',') from notifications
           where property_id = t.id('villa')),
  'Rapport de décembre 2026 Aucune dépense ce mois-là.', 'across two years, without expense');
select is((select schedule || ' ' || command from cron.job where jobname = 'monthly-report'),
  '0 8 1 * * select private.send_monthly_reports()', 'every 1st at 9:00 in Tunis (UTC+1)');
delete from notifications;

-- Phones
select t.login('manager');
select register_device('phone-1');
select t.login('owner');
select register_device('phone-1');
select register_device('phone-2');
select register_device('phone-2');
select is((select count(*)::int from device_tokens), 2, 'a phone follows who signed in last');
select throws_ok($$select register_device(' ')$$, 'P0001', 'TOKEN_REQUIRED');
select throws_ok($$select claim_push(gen_random_uuid())$$, '42501', null, 'members cannot take a push');
select t.login('manager');
select register_device('phone-3');

-- Sending. Without address nothing leaves, with one only the id does.
select t.logout();
delete from private.push_target;
delete from net.http_request_queue;
select t.login('manager');
select t.expense('owner_direct', '7');
select t.logout();
select is((select count(*)::int from net.http_request_queue), 0, 'no address, no call');
delete from notifications;
insert into private.push_target (url) values ('http://push.invalid/');
select t.login('manager');
select t.expense('owner_direct', '8');
select t.logout();
select is((select convert_from(body, 'utf8')::jsonb from net.http_request_queue),
  (select jsonb_build_object('id', id) from notifications), 'the call only carries an id');
select t.save('notification', (select id from notifications));
set local role service_role;
select is(claim_push(t.id('notification')) - array['body', 'entity_id', 'tokens'],
  '{"title": "Nouvelle dépense", "type": "expense_created", "entity_type": "expense"}',
  'the function receives what to send');
select is(claim_push(t.id('notification')), null, 'and only once');
reset role;
update notifications set pushed_at = null;
select is((select array_agg(x order by x) from jsonb_array_elements_text(
  claim_push(t.id('notification')) -> 'tokens') x), array['phone-1', 'phone-2'],
  'on the phones of the recipient only');

-- Scenario 15: a removed member is told nothing more
delete from notifications;
select t.login('owner');
select remove_member(t.id('villa'), t.id('manager'));
select t.cash('top_up', '5000');
select t.expense('owner_direct', '5');
select is(t.told(), '', 'a removed member is told nothing');
select t.logout();
select is((select count(*)::int from device_tokens where fcm_token = 'phone-3'), 0,
  'and their phone is forgotten');

select * from finish();
rollback;
