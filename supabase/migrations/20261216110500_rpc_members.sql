-- Shared helpers, villa creation and membership.
-- Business errors use SQLSTATE P0001 with a stable code as message.

create function private.fail(p_code text) returns void
language plpgsql set search_path = '' as $$
begin
  raise exception using errcode = 'P0001', message = p_code;
end $$;

-- Serialises writes on one villa. Membership is checked again after the lock:
-- the caller may have been removed while waiting.
create function private.lock_property(p_property_id uuid) returns text
language plpgsql security definer set search_path = '' as $$
declare v_role text;
begin
  if private.member_role(p_property_id) is null then
    perform private.fail('NOT_A_MEMBER');
  end if;
  perform 1 from public.properties where id = p_property_id for update;
  v_role := private.member_role(p_property_id);
  if v_role is null then
    perform private.fail('NOT_A_MEMBER');
  end if;
  return v_role;
end $$;

create function public.create_property(p_name text, p_address text, p_client_op_id uuid)
returns public.properties
language plpgsql security definer set search_path = '' as $$
declare
  v_uid uuid := auth.uid();
  v_row public.properties;
begin
  if v_uid is null then perform private.fail('NOT_AUTHENTICATED'); end if;
  if p_client_op_id is null then perform private.fail('CLIENT_OP_ID_REQUIRED'); end if;
  if btrim(coalesce(p_name, '')) = '' then perform private.fail('NAME_REQUIRED'); end if;

  insert into public.properties (client_op_id, name, address, owner_id)
  values (p_client_op_id, btrim(p_name), p_address, v_uid)
  on conflict (client_op_id) do nothing
  returning * into v_row;

  if not found then
    select * into v_row from public.properties
    where client_op_id = p_client_op_id and owner_id = v_uid;
    if not found then perform private.fail('CLIENT_OP_ID_CONFLICT'); end if;
    return v_row;
  end if;

  insert into public.property_members (property_id, user_id, role)
  values (v_row.id, v_uid, 'owner');

  insert into public.categories (property_id, name, sort_order)
  select v_row.id, c.name, c.ord
  from unnest(array[
    'Eau et électricité', 'Entretien et réparations', 'Piscine', 'Jardinage et extérieurs',
    'Nettoyage et ménage', 'Produits et consommables', 'Équipement et mobilier',
    'Personnel et services', 'Internet et abonnements', 'Taxes et frais administratifs',
    'Autres']) with ordinality as c (name, ord);
  return v_row;
end $$;

-- A new invitation replaces the pending one, which also fixes a mistyped address.
create function public.invite_member(p_property_id uuid, p_email text)
returns public.invitations
language plpgsql security definer set search_path = '' as $$
declare
  v_email text := lower(btrim(coalesce(p_email, '')));
  v_row public.invitations;
begin
  if private.lock_property(p_property_id) <> 'owner' then
    perform private.fail('OWNER_ONLY');
  end if;
  if v_email not like '%_@_%' then perform private.fail('EMAIL_INVALID'); end if;
  if exists (select 1 from public.property_members m join auth.users u on u.id = m.user_id
             where m.property_id = p_property_id and m.status = 'active'
               and lower(u.email) = v_email) then
    perform private.fail('ALREADY_A_MEMBER');
  end if;
  if exists (select 1 from public.property_members
             where property_id = p_property_id and role = 'manager' and status = 'active') then
    perform private.fail('MANAGER_ALREADY_ACTIVE');
  end if;

  update public.invitations
  set status = case when expires_at <= now() then 'expired' else 'revoked' end
  where property_id = p_property_id and status = 'pending';

  insert into public.invitations (property_id, email, invited_by)
  values (p_property_id, v_email, auth.uid())
  returning * into v_row;
  return v_row;
end $$;

create function public.accept_invitation(p_invitation_id uuid)
returns public.property_members
language plpgsql security definer set search_path = '' as $$
declare
  v_inv public.invitations;
  v_member public.property_members;
begin
  select * into v_inv from public.invitations
  where id = p_invitation_id and email = private.my_email();
  if not found then perform private.fail('INVITATION_NOT_FOUND'); end if;

  perform 1 from public.properties where id = v_inv.property_id for update;
  select * into v_inv from public.invitations where id = p_invitation_id;

  if v_inv.status = 'accepted' then
    select * into v_member from public.property_members
    where property_id = v_inv.property_id and user_id = auth.uid() and status = 'active';
    if found then return v_member; end if;
  end if;
  if v_inv.status <> 'pending' then perform private.fail('INVITATION_NOT_PENDING'); end if;
  if v_inv.expires_at <= now() then perform private.fail('INVITATION_EXPIRED'); end if;

  insert into public.property_members (property_id, user_id, role)
  values (v_inv.property_id, auth.uid(), v_inv.role)
  on conflict (property_id, user_id) do update
    set status = 'active', joined_at = now(), removed_at = null
    where property_members.role <> 'owner'
  returning * into v_member;

  update public.invitations set status = 'accepted' where id = v_inv.id;
  return v_member;
end $$;

create function public.remove_member(p_property_id uuid, p_user_id uuid)
returns public.property_members
language plpgsql security definer set search_path = '' as $$
declare v_member public.property_members;
begin
  if private.lock_property(p_property_id) <> 'owner' then
    perform private.fail('OWNER_ONLY');
  end if;
  update public.property_members
  set status = 'removed', removed_at = now()
  where property_id = p_property_id and user_id = p_user_id
    and role = 'manager' and status = 'active'
  returning * into v_member;
  if not found then perform private.fail('MEMBER_NOT_FOUND'); end if;

  -- Sign the person out, unless they still belong to another villa.
  if not exists (select 1 from public.property_members
                 where user_id = p_user_id and status = 'active') then
    delete from public.device_tokens where user_id = p_user_id;
    delete from auth.sessions where user_id = p_user_id;
  end if;
  return v_member;
end $$;

revoke all on all functions in schema private from public, anon;
revoke all on function
  public.create_property(text, text, uuid), public.invite_member(uuid, text),
  public.accept_invitation(uuid), public.remove_member(uuid, uuid)
from public, anon;
grant execute on function
  public.create_property(text, text, uuid), public.invite_member(uuid, text),
  public.accept_invitation(uuid), public.remove_member(uuid, uuid)
to authenticated;
