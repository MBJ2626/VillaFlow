begin;
\ir fixtures.psql
select no_plan();

select t.login('owner');
select is((create_property('Villa C', null, '00000000-0000-4000-8000-000000000001')).id,
          (create_property('Villa C', null, '00000000-0000-4000-8000-000000000001')).id,
          'creating a villa twice returns the same one');
select throws_ok($$select invite_member(t.id('villa'), 'newcomer@test.local')$$, 'P0001', 'MANAGER_ALREADY_ACTIVE', 'one manager in the MVP');
select throws_ok($$select invite_member(t.id('villa'), 'OWNER@test.local')$$, 'P0001', 'ALREADY_A_MEMBER', 'cannot invite a member');
select throws_ok($$select remove_member(t.id('villa'), t.id('owner'))$$, 'P0001', 'MEMBER_NOT_FOUND', 'the owner cannot be removed');

select t.login('manager');
select throws_ok($$select invite_member(t.id('villa'), 'x@test.local')$$, 'P0001', 'OWNER_ONLY', 'manager cannot invite');
select throws_ok($$select remove_member(t.id('villa'), t.id('manager'))$$, 'P0001', 'OWNER_ONLY', 'manager cannot remove');
select is((accept_invitation(t.id('invitation'))).status, 'active', 'accepting twice is harmless');

-- Removal, then a mistyped invitation replaced by the right one
select t.login('owner');
select remove_member(t.id('villa'), t.id('manager'));
select t.save('typo', (invite_member(t.id('villa'), 'newcomr@test.local')).id);
select t.save('invite2', (invite_member(t.id('villa'), ' Newcomer@Test.local ')).id);
select is((select status from invitations where id = t.id('typo')), 'revoked', 'new invitation revokes the previous one');
select t.login('stranger');
select throws_ok($$select accept_invitation(t.id('invite2'))$$, 'P0001', 'INVITATION_NOT_FOUND', 'only the invited address can accept');
select t.login('newcomer');
select is((select count(*)::int from invitations), 1, 'the invited person sees their invitation');

select t.logout();
update invitations set expires_at = now() - interval '1 second' where id = t.id('invite2');
update auth.users set email_confirmed_at = null where id = t.id('newcomer');
select t.login('newcomer');
select throws_ok($$select accept_invitation(t.id('invite2'))$$, 'P0001', 'INVITATION_NOT_FOUND', 'unconfirmed address cannot accept');
select t.logout();
update auth.users set email_confirmed_at = now() where id = t.id('newcomer');
select t.login('newcomer');
select throws_ok($$select accept_invitation(t.id('invite2'))$$, 'P0001', 'INVITATION_EXPIRED', 'expired after 7 days');

-- A former manager invited again gets access back, without a duplicate
select t.login('owner');
select t.save('invite3', (invite_member(t.id('villa'), 'manager@test.local')).id);
select t.login('manager');
select is((accept_invitation(t.id('invite3'))).status, 'active', 'former manager comes back');
select is((select count(*)::int from property_members where property_id = t.id('villa')), 2, 'no duplicate membership');

select * from finish();
rollback;
