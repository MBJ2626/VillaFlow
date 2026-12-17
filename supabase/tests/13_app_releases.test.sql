begin;
\ir fixtures.psql
select no_plan();

insert into app_releases (version_code, version_name, notes, file_size, sha256)
values (7, '0.7.0', 'Mise à jour dans l''app.', 3500000, repeat('a', 64));
insert into storage.objects (bucket_id, name) values ('releases', 'villaflow-7.apk');

-- What a release must be
select is((select storage_path from app_releases), 'villaflow-7.apk', 'the file is named after the version');
select is((select mandatory from app_releases), false, 'optional unless said otherwise');
select throws_ok($$insert into app_releases (version_code, version_name, notes, file_size, sha256)
  values (7, '0.7.1', 'x', 1, repeat('a', 64))$$, '23505', null, 'a version code is used once');
select throws_ok($$insert into app_releases (version_code, version_name, notes, file_size, sha256)
  values (8, '0.8.0', 'x', 1, 'abc')$$, '23514', null, 'a full SHA-256 is required');
select throws_ok($$insert into app_releases (version_code, version_name, notes, file_size, sha256)
  values (8, '0.8.0', 'x', 0, repeat('a', 64))$$, '23514', null, 'an empty file is refused');
select is((select public from storage.buckets where id = 'releases'), false, 'the bucket is private');

-- Both members read, nobody writes
select t.login('manager');
select is((select count(*)::int from app_releases), 1, 'a member reads the releases');
select is((select count(*)::int from storage.objects where bucket_id = 'releases'), 1, 'and can download the file');
select t.login('owner');
select throws_ok($$insert into app_releases (version_code, version_name, notes, file_size, sha256)
  values (9, '9', 'x', 1, repeat('b', 64))$$, '42501', null, 'not even the owner publishes from the app');
select throws_ok($$update app_releases set sha256 = repeat('b', 64)$$, '42501', null, 'nor changes a release');
select throws_ok($$delete from app_releases$$, '42501', null, 'nor deletes one');
select throws_ok($$insert into storage.objects (bucket_id, name) values ('releases', 'villaflow-9.apk')$$,
  '42501', null, 'nor uploads a file');
update storage.objects set name = 'autre.apk' where bucket_id = 'releases';
select is((select name from storage.objects where bucket_id = 'releases'), 'villaflow-7.apk', 'nor replaces one');

select t.logout();
select is(has_any_column_privilege('service_role', 'public.app_releases', 'insert, update'), false,
  'the service key does not publish either');
select is(has_table_privilege('anon', 'public.app_releases', 'select'), false, 'nothing without an account');

select * from finish();
rollback;
