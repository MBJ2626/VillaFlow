-- Exit criterion of phase 4: 50 mixed operations in a villa of their own, typed in this order through
-- the RPCs. Creations, corrections and cancellations each count as one operation.
-- The balances computed by hand are in tests/09_fifty_operations.test.sql.
-- Local sign-in: logins "controle" (owner) and "controle-gerant", same local password as seed.sql.

insert into auth.users
  (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, raw_app_meta_data, raw_user_meta_data,
   created_at, updated_at, confirmation_token, recovery_token, email_change, email_change_token_new)
values
  ('00000000-0000-0000-0000-000000000000', '55555555-5555-4555-8555-555555555555',
   'authenticated', 'authenticated', 'controle@villaflow.test',
   extensions.crypt('villaflow-local', extensions.gen_salt('bf')), now(),
   '{"provider": "email", "providers": ["email"]}', '{"full_name": "Leïla"}',
   now(), now(), '', '', '', ''),
  ('00000000-0000-0000-0000-000000000000', '66666666-6666-4666-8666-666666666666',
   'authenticated', 'authenticated', 'controle-gerant@villaflow.test',
   extensions.crypt('villaflow-local', extensions.gen_salt('bf')), now(),
   '{"provider": "email", "providers": ["email"]}', '{"full_name": "Nabil"}',
   now(), now(), '', '', '', '');

insert into auth.identities (provider_id, user_id, provider, identity_data, created_at, updated_at)
select id::text, id, 'email', jsonb_build_object('sub', id, 'email', email), now(), now()
from auth.users where email like 'controle%@villaflow.test';

do $$
declare
  v_owner constant text := '{"sub": "55555555-5555-4555-8555-555555555555", "role": "authenticated"}';
  v_manager constant text := '{"sub": "66666666-6666-4666-8666-666666666666", "role": "authenticated"}';
  v_villa uuid;
  v_invitation uuid;
  v_ids jsonb := '{}';
  v_id uuid;
  v_version int;
  v_parts jsonb;
  r record;
begin
  perform set_config('request.jwt.claims', v_owner, true);
  v_villa := (public.create_property('Villa Contrôle', 'Nabeul', gen_random_uuid())).id;
  v_invitation := (public.invite_member(v_villa, 'controle-gerant@villaflow.test')).id;
  perform set_config('request.jwt.claims', v_manager, true);
  perform public.accept_invitation(v_invitation);

  -- ref names what an operation creates; target is the ref it corrects or cancels.
  -- data holds the values of the RPC, or for a reimbursement the parts by expense ref.
  for r in select * from (values
    ( 1, 'movement',  'm1',  null,  'opening_balance', '2000',    '2026-11-01'::date, '{}'::jsonb),
    ( 2, 'movement',  'm2',  null,  'top_up',          '500.500', '2026-11-03', '{}'),
    ( 3, 'movement',  'm3',  null,  'other_income',    '75.250',  '2026-11-05', '{"note": "Vente de vieux matériel"}'),
    ( 4, 'movement',  'm4',  null,  'adjustment',      '12.345',  '2026-11-06', '{"direction": "out", "note": "Écart au comptage"}'),
    ( 5, 'movement',  'm5',  null,  'adjustment',      '4.005',   '2026-11-07', '{"direction": "in", "note": "Pièces retrouvées"}'),
    ( 6, 'movement',  'm6',  null,  'top_up',          '300',     '2026-11-20', '{}'),
    ( 7, 'movement',  'm7',  null,  'top_up',          '999.999', '2026-11-21', '{}'),
    ( 8, 'void_movement', null, 'm7', null, null, null, '{"reason": "Saisi deux fois"}'),
    ( 9, 'expense',   'c1',  null,  'cashbox',         '120.750', '2026-11-04', '{"title": "Chlore"}'),
    (10, 'expense',   'c2',  null,  'cashbox',         '64',      '2026-11-08', '{"title": "Ménage"}'),
    (11, 'expense',   'c3',  null,  'cashbox',         '18.333',  '2026-11-09', '{"title": "Ampoules"}'),
    (12, 'expense',   'c4',  null,  'cashbox',         '245.900', '2026-11-10', '{"title": "Plombier"}'),
    (13, 'expense',   'c5',  null,  'cashbox',         '33.334',  '2026-11-11', '{"title": "Sacs"}'),
    (14, 'expense',   'c6',  null,  'cashbox',         '33.333',  '2026-11-11', '{"title": "Éponges"}'),
    (15, 'expense',   'c7',  null,  'cashbox',         '150',     '2026-11-12', '{"title": "Jardinier"}'),
    (16, 'expense',   'c8',  null,  'cashbox',         '87.125',  '2026-11-14', '{"title": "Terreau"}'),
    (17, 'expense',   'c9',  null,  'cashbox',         '9.990',   '2026-11-15', '{"title": "Piles"}'),
    (18, 'expense',   'c10', null,  'cashbox',         '210',     '2026-12-01', '{"title": "Climatiseur"}'),
    (19, 'update_expense', null, 'c4', null, null, null, '{"amount": "230.400"}'),
    (20, 'update_expense', null, 'c8', null, null, null, '{"amount": "90.125"}'),
    (21, 'void_expense',   null, 'c7', null, null, null, '{"reason": "Travail reporté"}'),
    (22, 'expense',   'a',   null,  'manager_personal', '95',      '2026-11-05', '{"title": "Serrure"}'),
    (23, 'expense',   'b',   null,  'manager_personal', '47.500',  '2026-11-07', '{"title": "Désinfectant"}'),
    (24, 'expense',   'c',   null,  'manager_personal', '180.250', '2026-11-13', '{"title": "Parasol"}'),
    (25, 'expense',   'd',   null,  'manager_personal', '33.333',  '2026-11-16', '{"title": "Graines"}'),
    (26, 'expense',   'e',   null,  'manager_personal', '260',     '2026-11-24', '{"title": "Pompe"}'),
    (27, 'expense',   'f',   null,  'manager_personal', '12.017',  '2026-12-02', '{"title": "Joint"}'),
    (28, 'expense',   'g',   null,  'manager_personal', '75',      '2026-12-05', '{"title": "Peinture"}'),
    (29, 'update_expense', null, 'g', null, null, null, '{"amount": "80.500"}'),
    (30, 'expense',   'h',   null,  'manager_personal', '40',      '2026-12-06', '{"title": "Câble"}'),
    (31, 'void_expense',   null, 'h', null, null, null, '{"reason": "Rapporté au magasin"}'),
    (32, 'expense',   'o1',  null,  'owner_direct',    '312.480', '2026-11-10', '{"title": "Facture STEG"}'),
    (33, 'expense',   'o2',  null,  'owner_direct',    '96.220',  '2026-11-10', '{"title": "Facture SONEDE"}'),
    (34, 'expense',   'o3',  null,  'owner_direct',    '59.900',  '2026-12-04', '{"title": "Internet"}'),
    (35, 'update_expense', null, 'o3', null, null, null, '{"amount": "61.900"}'),
    (36, 'void_expense',   null, 'o2', null, null, null, '{"reason": "Facture d''une autre maison"}'),
    (37, 'reimbursement', 'r1', null, 'cashbox',      '142.500', '2026-11-18', '{"a": "95", "b": "47.500"}'),
    (38, 'reimbursement', 'r2', null, 'owner_direct', '100',     '2026-11-25', '{"c": "100"}'),
    (39, 'reimbursement', 'r3', null, 'cashbox',      '60.333',  '2026-11-28', '{"c": "27", "d": "33.333"}'),
    (40, 'reimbursement', 'r4', null, 'cashbox',      '50',      '2026-12-03', '{"e": "50"}'),
    (41, 'void_reimbursement', null, 'r4', null, null, null, '{"reason": "Finalement payé par virement"}'),
    (42, 'reimbursement', 'r5', null, 'owner_direct', '200',     '2026-12-07', '{"e": "200"}'),
    (43, 'void_reimbursement', null, 'r2', null, null, null, '{"reason": "Virement refusé"}'),
    (44, 'reimbursement', 'r6', null, 'cashbox',      '30.250',  '2026-12-08', '{"c": "30.250"}'),
    (45, 'expense',   'i',   null,  'manager_personal', '22',      '2026-12-09', '{"title": "Ampoule jardin"}'),
    (46, 'update_expense', null, 'i', null, null, null, '{"funding_source": "cashbox"}'),
    (47, 'expense',   'c11', null,  'cashbox',         '55.555',  '2026-12-10', '{"title": "Tuyau"}'),
    (48, 'update_expense', null, 'c11', null, null, null, '{"funding_source": "owner_direct"}'),
    (49, 'movement',  'm8',  null,  'adjustment',      '1.001',   '2026-11-02', '{"direction": "out", "note": "Pièce étrangère"}'),
    (50, 'update_movement', null, 'm6', null, null, null, '{"transaction_date": "2026-11-19", "note": "Retrait au distributeur"}')
  ) o (n, kind, ref, target, code, amount, day, data) order by n loop
    -- The two members take turns.
    perform set_config('request.jwt.claims', case when r.n % 2 = 0 then v_owner else v_manager end, true);
    v_id := (v_ids ->> r.target)::uuid;
    if r.kind = 'movement' then
      v_id := (public.create_cash_movement(r.data || jsonb_build_object(
        'property_id', v_villa, 'type', r.code, 'amount', r.amount, 'transaction_date', r.day),
        gen_random_uuid())).id;
    elsif r.kind = 'expense' then
      v_id := (public.create_expense(r.data || jsonb_build_object(
        'property_id', v_villa, 'funding_source', r.code, 'amount', r.amount, 'expense_date', r.day,
        'category_id', (select id from public.categories where property_id = v_villa
                        order by name limit 1)), gen_random_uuid())).id;
    elsif r.kind = 'reimbursement' then
      select jsonb_agg(jsonb_build_object('advance_id', a.id, 'amount', p.value)) into v_parts
      from jsonb_each_text(r.data) p
      join public.personal_advances a
        on a.expense_id = (v_ids ->> p.key)::uuid and a.status = 'active';
      v_id := (public.create_reimbursement(jsonb_build_object(
        'property_id', v_villa, 'payment_source', r.code, 'amount', r.amount, 'payment_date', r.day),
        v_parts, gen_random_uuid())).id;
    elsif r.kind = 'update_expense' then
      select version into v_version from public.expenses where id = v_id;
      perform public.update_expense(v_id, r.data, v_version);
    elsif r.kind = 'update_movement' then
      select version into v_version from public.cashbox_transactions where id = v_id;
      perform public.update_cash_movement(v_id, r.data, v_version);
    elsif r.kind = 'void_expense' then
      perform public.void_expense(v_id, r.data ->> 'reason');
    elsif r.kind = 'void_movement' then
      perform public.void_cash_movement(v_id, r.data ->> 'reason');
    elsif r.kind = 'void_reimbursement' then
      perform public.void_reimbursement(v_id, r.data ->> 'reason');
    end if;
    if r.ref is not null then v_ids := v_ids || jsonb_build_object(r.ref, v_id); end if;
  end loop;
  perform set_config('request.jwt.claims', '', true);
end $$;
