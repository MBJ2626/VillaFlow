-- Cancelling a purchase also takes its products out of the stock (Benja's choice 1A of the audit,
-- 19/12/2026). Before, a ticket entered twice and cancelled as a duplicate left its products counted.
-- Each entry of the expense's receptions gets its reversal, dated today, in the same transaction as
-- the cancellation of the money. When the products were already used, nothing is cancelled.
-- The timestamp follows the "Préparer la villa" migrations, already applied to local databases.

-- The villa is locked by the caller.
create function private.reverse_purchase_stock(p_expense public.expenses, p_reason text) returns void
language plpgsql security definer set search_path = '' as $$
declare
  v_entry public.stock_movements;
  v_before numeric;
begin
  for v_entry in
    select m.* from public.stock_movements m
    where m.expense_id = p_expense.id and m.reception_id is not null and m.direction = 'in'
      and not exists (select 1 from public.stock_movements r where r.reverses_id = m.id)
    order by m.created_at, m.id
  loop
    v_before := private.stock_quantity(v_entry.stock_item_id);
    if v_entry.quantity > v_before then perform private.fail('PURCHASE_STOCK_USED'); end if;
    insert into public.stock_movements
      (property_id, stock_item_id, kind, reason, direction, quantity, quantity_before,
       quantity_after, movement_date, comment, expense_id, reverses_id, created_by)
    values (v_entry.property_id, v_entry.stock_item_id, 'out', 'reversal', 'out', v_entry.quantity,
            v_before, v_before - v_entry.quantity, private.villa_today(v_entry.property_id),
            p_reason, p_expense.id, v_entry.id, auth.uid());
  end loop;
end $$;

-- Same function as in 20261216110700_rpc_expenses.sql, plus the stock of a purchase.
create or replace function public.void_expense(p_id uuid, p_reason text)
returns public.expenses
language plpgsql security definer set search_path = '' as $$
declare
  v_row public.expenses;
  v_reason text := private.require_text(p_reason, 'REASON_REQUIRED');
begin
  v_row := private.active_expense(p_id);
  perform private.revert_funding(v_row, v_reason);
  perform private.reverse_purchase_stock(v_row, v_reason);
  update public.expenses
  set status = 'voided', void_reason = v_reason, voided_by = auth.uid(), voided_at = now()
  where id = p_id returning * into v_row;
  return v_row;
end $$;

revoke all on all functions in schema private from public, anon;
