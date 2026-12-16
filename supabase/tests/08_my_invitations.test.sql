begin;
\ir fixtures.psql
select no_plan();

select t.login('owner');
select remove_member(t.id('villa'), t.id('manager'));
select t.save('invite', (invite_member(t.id('villa'), 'newcomer@test.local')).id);
select is((select count(*)::int from my_invitations()), 0, 'the inviter has no invitation to accept');

select t.login('stranger');
select is((select count(*)::int from my_invitations()), 0, 'another account sees nothing');

select t.login('newcomer');
select results_eq(
  'select id, property_name, inviter_name from my_invitations()',
  $$values (t.id('invite'), 'Villa A'::text, 'Owner'::text)$$,
  'the invited person sees the villa and who invites');

select t.logout();
update auth.users set email_confirmed_at = null where id = t.id('newcomer');
select t.login('newcomer');
select is((select count(*)::int from my_invitations()), 0, 'unconfirmed address sees nothing');
select t.logout();
update auth.users set email_confirmed_at = now() where id = t.id('newcomer');
update invitations set expires_at = now() - interval '1 second' where id = t.id('invite');
select t.login('newcomer');
select is((select count(*)::int from my_invitations()), 0, 'expired invitation is hidden');

select t.login('owner');
select t.save('invite2', (invite_member(t.id('villa'), 'newcomer@test.local')).id);
select t.login('newcomer');
select accept_invitation(t.id('invite2'));
select is((select count(*)::int from my_invitations()), 0, 'accepted invitation is hidden');

select t.logout();
select ok(not has_function_privilege('anon', 'public.my_invitations()', 'execute'),
          'anon cannot call it');

select * from finish();
rollback;
