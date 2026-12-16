-- Balances are always computed, never stored. Views run with the caller's RLS.

create view public.v_cashbox_balance with (security_invoker = true) as
select
  p.id as property_id,
  coalesce(sum(case t.direction when 'in' then t.amount else -t.amount end), 0)::numeric(14,3)
    as balance,
  coalesce(sum(t.amount) filter (where t.direction = 'in'), 0)::numeric(14,3) as total_in,
  coalesce(sum(t.amount) filter (where t.direction = 'out'), 0)::numeric(14,3) as total_out,
  coalesce(sum(case t.direction when 'in' then t.amount else -t.amount end), 0)
    < p.low_cash_threshold as is_low
from public.properties p
left join public.cashbox_transactions t on t.property_id = p.id and t.status = 'active'
group by p.id;

create view public.v_advance_balances with (security_invoker = true) as
select
  a.id as advance_id,
  a.property_id,
  a.expense_id,
  a.manager_user_id,
  a.amount,
  r.reimbursed,
  (a.amount - r.reimbursed)::numeric(14,3) as remaining,
  case when r.reimbursed = 0 then 'open'
       when r.reimbursed < a.amount then 'partial'
       else 'settled' end as status,
  e.expense_date,
  a.created_at
from public.personal_advances a
join public.expenses e on e.id = a.expense_id
cross join lateral (
  select coalesce(sum(al.allocated_amount), 0)::numeric(14,3) as reimbursed
  from public.reimbursement_allocations al
  where al.personal_advance_id = a.id and al.is_active
) r
where a.status = 'active';

-- expense_date is a plain date entered in villa time, so no conversion is needed.
create view public.v_monthly_summary with (security_invoker = true) as
select
  property_id,
  date_trunc('month', expense_date::timestamp)::date as month,
  category_id,
  funding_source,
  sum(amount)::numeric(14,3) as total,
  count(*) as expense_count
from public.expenses
where status = 'active'
group by 1, 2, 3, 4;
