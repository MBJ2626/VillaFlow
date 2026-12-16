-- Invitations the caller can accept. Row level security hides the villa and the
-- inviter until the invitation is accepted, so only their names are exposed here.
create function public.my_invitations()
returns table (id uuid, property_name text, inviter_name text, expires_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select i.id, p.name, o.full_name, i.expires_at
  from public.invitations i
  join public.properties p on p.id = i.property_id
  join public.profiles o on o.id = i.invited_by
  where i.status = 'pending' and i.expires_at > now() and i.email = private.my_email()
  order by i.created_at desc
$$;

revoke all on function public.my_invitations() from public, anon;
grant execute on function public.my_invitations() to authenticated;
