-- Versions of the app, installed by the app itself. Published from the developer's computer by
-- scripts/publish-release.sh: no API role can write here, so that a stolen account cannot
-- offer a file to the other phones. Android also refuses a file signed with another key.
create table public.app_releases (
  version_code int primary key check (version_code > 0),
  version_name text not null check (btrim(version_name) <> ''),
  -- Shown to both members before they accept.
  notes text not null check (btrim(notes) <> ''),
  -- The app asks again until it is installed, also for those who skip to a later version.
  mandatory boolean not null default false,
  file_size bigint not null check (file_size > 0),
  sha256 text not null check (sha256 ~ '^[0-9a-f]{64}$'),
  storage_path text not null generated always as ('villaflow-' || version_code || '.apk') stored,
  published_at timestamptz not null default now()
);
alter table public.app_releases enable row level security;
create policy everyone_reads on public.app_releases for select to authenticated using (true);
grant select on public.app_releases to authenticated;
revoke insert, update, delete, truncate on public.app_releases from service_role;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('releases', 'releases', false, 52428800, array['application/vnd.android.package-archive']);
create policy releases_read on storage.objects for select to authenticated
  using (bucket_id = 'releases');
