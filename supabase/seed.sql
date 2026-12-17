-- Development data: 1 villa, 2 members, 30 operations (5 cash movements + 1 voided,
-- 21 expenses + 1 voided, 2 reimbursements). Everything goes through the RPCs.
-- Expected balances, computed by hand, are checked in tests/07_seed.test.sql.
-- Local sign-in: logins "proprietaire" and "gerant"; "nouveau" and "invite" have no villa yet and
-- serve the Android journey test. The shared password below exists only on local databases.

insert into auth.users
  (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, raw_app_meta_data, raw_user_meta_data,
   created_at, updated_at, confirmation_token, recovery_token, email_change, email_change_token_new)
values
  ('00000000-0000-0000-0000-000000000000', '11111111-1111-4111-8111-111111111111',
   'authenticated', 'authenticated', 'proprietaire@villaflow.test',
   extensions.crypt('villaflow-local', extensions.gen_salt('bf')), now(),
   '{"provider": "email", "providers": ["email"]}', '{"full_name": "Sami"}',
   now(), now(), '', '', '', ''),
  ('00000000-0000-0000-0000-000000000000', '22222222-2222-4222-8222-222222222222',
   'authenticated', 'authenticated', 'gerant@villaflow.test',
   extensions.crypt('villaflow-local', extensions.gen_salt('bf')), now(),
   '{"provider": "email", "providers": ["email"]}', '{"full_name": "Karim"}',
   now(), now(), '', '', '', ''),
  ('00000000-0000-0000-0000-000000000000', '33333333-3333-4333-8333-333333333333',
   'authenticated', 'authenticated', 'nouveau@villaflow.test',
   extensions.crypt('villaflow-local', extensions.gen_salt('bf')), now(),
   '{"provider": "email", "providers": ["email"]}', '{}',
   now(), now(), '', '', '', ''),
  ('00000000-0000-0000-0000-000000000000', '44444444-4444-4444-8444-444444444444',
   'authenticated', 'authenticated', 'invite@villaflow.test',
   extensions.crypt('villaflow-local', extensions.gen_salt('bf')), now(),
   '{"provider": "email", "providers": ["email"]}', '{}',
   now(), now(), '', '', '', '');

insert into auth.identities (provider_id, user_id, provider, identity_data, created_at, updated_at)
select id::text, id, 'email', jsonb_build_object('sub', id, 'email', email), now(), now()
from auth.users where email like '%@villaflow.test';

-- Fixed rates of the Central Bank of Tunisia, and none from the network: tests must not move with them.
delete from private.rate_source;
insert into public.exchange_rates (rate_date, rate) values
  ('2026-11-02', 3.3683), ('2026-11-10', 3.3760), ('2026-11-16', 3.3624), ('2026-11-25', 3.3973),
  ('2026-11-27', 3.4035), ('2026-11-30', 3.3526), ('2026-12-01', 3.3580), ('2026-12-04', 3.3544),
  ('2026-12-07', 3.3557), ('2026-12-10', 3.3570), ('2026-12-11', 3.3584), ('2026-12-14', 3.3526),
  ('2026-12-15', 3.3606);

do $$
declare
  v_owner constant text := '{"sub": "11111111-1111-4111-8111-111111111111", "role": "authenticated"}';
  v_manager constant text := '{"sub": "22222222-2222-4222-8222-222222222222", "role": "authenticated"}';
  v_villa uuid;
  v_invitation uuid;
  v_advances uuid[] := '{}';
  v_expense public.expenses;
  r record;
begin
  perform set_config('request.jwt.claims', v_owner, true);
  v_villa := (public.create_property('Villa Yasmine', 'Hammamet', gen_random_uuid())).id;
  v_invitation := (public.invite_member(v_villa, 'gerant@villaflow.test')).id;
  perform set_config('request.jwt.claims', v_manager, true);
  perform public.accept_invitation(v_invitation);

  perform set_config('request.jwt.claims', v_owner, true);
  for r in select * from (values
    ('opening_balance', null, '1500', '2026-11-01', null),
    ('top_up', null, '800', '2026-11-15', null),
    ('other_income', null, '120', '2026-11-20', 'Vente de l''ancien salon de jardin'),
    ('adjustment', 'out', '3.500', '2026-11-30', 'Écart au comptage de fin de mois'),
    ('top_up', null, '600', '2026-12-01', null)
  ) m (type, direction, amount, day, note) loop
    perform public.create_cash_movement(jsonb_build_object(
      'property_id', v_villa, 'type', r.type, 'direction', r.direction, 'amount', r.amount,
      'transaction_date', r.day, 'note', r.note), gen_random_uuid());
  end loop;
  perform public.void_cash_movement((public.create_cash_movement(jsonb_build_object(
    'property_id', v_villa, 'type', 'top_up', 'amount', '50',
    'transaction_date', '2026-12-02'), gen_random_uuid())).id, 'Saisi deux fois');

  for r in select * from (values
    ('cashbox', '145.300', '2026-11-03', 'Piscine', 'Chlore et anti-algues'),
    ('cashbox', '60', '2026-11-05', 'Nettoyage et ménage', 'Ménage'),
    ('cashbox', '38.750', '2026-11-06', 'Produits et consommables', 'Ampoules'),
    ('cashbox', '220', '2026-11-09', 'Entretien et réparations', 'Plombier, fuite cuisine'),
    ('cashbox', '95.500', '2026-11-12', 'Jardinage et extérieurs', 'Jardinier'),
    ('cashbox', '60', '2026-11-19', 'Nettoyage et ménage', 'Ménage'),
    ('cashbox', '27.250', '2026-11-21', 'Produits et consommables', 'Produits d''entretien'),
    ('cashbox', '180', '2026-11-25', 'Entretien et réparations', 'Recharge climatiseur'),
    ('cashbox', '95.500', '2026-12-10', 'Jardinage et extérieurs', 'Jardinier'),
    ('cashbox', '60', '2026-12-12', 'Nettoyage et ménage', 'Ménage'),
    ('manager_personal', '85', '2026-11-08', 'Entretien et réparations', 'Serrure du portail'),
    ('manager_personal', '42.600', '2026-11-14', 'Produits et consommables', 'Sacs et désinfectant'),
    ('manager_personal', '150', '2026-11-22', 'Équipement et mobilier', 'Parasol'),
    ('manager_personal', '33.400', '2026-11-28', 'Jardinage et extérieurs', 'Terreau'),
    ('manager_personal', '64', '2026-12-05', 'Piscine', 'Joint de pompe'),
    ('manager_personal', '110.250', '2026-12-11', 'Entretien et réparations', 'Peinture'),
    ('owner_direct', '312.480', '2026-11-10', 'Eau et électricité', 'Facture STEG'),
    ('owner_direct', '96.220', '2026-11-10', 'Eau et électricité', 'Facture SONEDE'),
    ('owner_direct', '59.900', '2026-11-04', 'Internet et abonnements', 'Internet'),
    ('owner_direct', '250', '2026-11-27', 'Taxes et frais administratifs', 'Taxe municipale'),
    ('owner_direct', '59.900', '2026-12-04', 'Internet et abonnements', 'Internet')
  ) e (source, amount, day, category, title) loop
    perform set_config('request.jwt.claims',
      case when r.source = 'owner_direct' then v_owner else v_manager end, true);
    v_expense := public.create_expense(jsonb_build_object(
      'property_id', v_villa, 'title', r.title, 'amount', r.amount, 'expense_date', r.day,
      'funding_source', r.source, 'category_id', (select id from public.categories
        where property_id = v_villa and name = r.category)), gen_random_uuid());
    if r.source = 'manager_personal' then
      v_advances := v_advances
        || (select id from public.personal_advances where expense_id = v_expense.id);
    end if;
  end loop;

  perform set_config('request.jwt.claims', v_manager, true);
  perform public.void_expense((public.create_expense(jsonb_build_object(
    'property_id', v_villa, 'title', 'Ménage', 'amount', '45', 'expense_date', '2026-12-12',
    'funding_source', 'cashbox', 'category_id', (select id from public.categories
      where property_id = v_villa and name = 'Nettoyage et ménage')), gen_random_uuid())).id,
    'Saisie en double');

  perform set_config('request.jwt.claims', v_owner, true);
  perform public.create_reimbursement(
    jsonb_build_object('property_id', v_villa, 'payment_source', 'cashbox',
                       'amount', '127.600', 'payment_date', '2026-11-29'),
    jsonb_build_array(jsonb_build_object('advance_id', v_advances[1], 'amount', '85'),
                      jsonb_build_object('advance_id', v_advances[2], 'amount', '42.600')),
    gen_random_uuid());
  perform public.create_reimbursement(
    jsonb_build_object('property_id', v_villa, 'payment_source', 'owner_direct',
                       'amount', '100', 'payment_date', '2026-12-06'),
    jsonb_build_array(jsonb_build_object('advance_id', v_advances[3], 'amount', '100')),
    gen_random_uuid());
  perform set_config('request.jwt.claims', '', true);
end $$;
