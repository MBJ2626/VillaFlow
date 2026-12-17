-- Sends each notification to the phones. The database only gives its id to the Edge Function `push`,
-- which takes it once: an unknown caller obtains nothing and no secret has to be shared.

create extension if not exists pg_net;

alter table public.notifications add column pushed_at timestamptz;

-- Address of the Edge Function, different on each project. No row: nothing is sent.
create table private.push_target (
  only_one boolean primary key default true check (only_one),
  url text not null
);

create function private.request_push() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_url text;
begin
  select url into v_url from private.push_target;
  if v_url is not null then
    perform net.http_post(url := v_url, body := jsonb_build_object('id', new.id));
  end if;
  return null;
exception when others then
  -- The notification stays in the app. An operation never fails because of it.
  raise warning 'push not requested: %', sqlerrm;
  return null;
end $$;
create trigger request_push after insert on public.notifications
  for each row execute function private.request_push();

-- What to send, and where. Null when it was already taken.
create function public.claim_push(p_notification_id uuid) returns jsonb
language sql security definer set search_path = '' as $$
  with claimed as (
    update public.notifications set pushed_at = now()
    where id = p_notification_id and pushed_at is null
    returning *)
  select jsonb_build_object(
    'title', c.title, 'body', c.body, 'type', c.type,
    'entity_type', c.entity_type, 'entity_id', c.entity_id,
    'tokens', coalesce((select jsonb_agg(d.fcm_token) from public.device_tokens d
                        where d.user_id = c.user_id), '[]'))
  from claimed c
$$;

-- One phone, one person: the last who signed in on it.
create function public.register_device(p_token text) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then perform private.fail('NOT_AUTHENTICATED'); end if;
  insert into public.device_tokens (user_id, fcm_token)
  values (auth.uid(), private.require_text(p_token, 'TOKEN_REQUIRED'))
  on conflict (fcm_token) do update set user_id = excluded.user_id, last_seen_at = now();
end $$;

revoke all on all functions in schema private from public, anon;
revoke all on function public.claim_push(uuid), public.register_device(text)
from public, anon, authenticated;
grant execute on function public.claim_push(uuid) to service_role;
grant execute on function public.register_device(text) to authenticated;
