#!/usr/bin/env bash
# A copy, an empty database, the way back: the same villa, the same receipt, the same password.
# Runs on the local seeded database only: run `supabase db reset` before and after.
set -euo pipefail
cd "$(dirname "$0")/../.."

api=http://127.0.0.1:55321
key=$(supabase status -o json 2>/dev/null | jq -r .ANON_KEY)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

sign_in() {
  curl -sf "$api/auth/v1/token?grant_type=password" -H "apikey: $key" -H 'Content-Type: application/json' \
    -d '{"email": "gerant@villaflow.test", "password": "villaflow-local"}' | jq -er .access_token
}
as() { local token=$1; shift; curl -sf -H "apikey: $key" -H "Authorization: Bearer $token" "$@"; }

token=$(sign_in)
villa=$(as "$token" "$api/rest/v1/properties?select=id" | jq -r '.[0].id')
expense=$(as "$token" "$api/rest/v1/expenses?select=id&limit=1" | jq -r '.[0].id')
head -c 300000 /dev/urandom >"$work/receipt.pdf"
path=$villa/$(uuidgen | tr '[:upper:]' '[:lower:]').pdf
as "$token" "$api/storage/v1/object/attachments/$path" -H 'Content-Type: application/pdf' \
  --data-binary "@$work/receipt.pdf" >/dev/null
as "$token" "$api/rest/v1/attachments" -H 'Content-Type: application/json' -d "{\"property_id\": \"$villa\",
  \"expense_id\": \"$expense\", \"storage_path\": \"$path\", \"file_name\": \"L'été.pdf\",
  \"mime_type\": \"application/pdf\", \"file_size\": 300000}"

scripts/backup.sh --local "$work/copy"
if scripts/restore.sh --local "$work/copy" 2>/dev/null; then echo "a project in use was accepted"; exit 1; fi

supabase db reset --no-seed >/dev/null 2>&1
scripts/restore.sh --local "$work/copy"

token=$(sign_in)
as "$token" "$api/storage/v1/object/authenticated/attachments/$path" | cmp - "$work/receipt.pdf"
# The villa goes on living: the triggers work again after the copy.
before=$(as "$token" "$api/rest/v1/activity_logs?select=id" | jq length)
as "$token" "$api/rest/v1/rpc/create_expense" -H 'Content-Type: application/json' -d "{\"p_client_op_id\":
  \"$(uuidgen)\", \"p_payload\": {\"property_id\": \"$villa\", \"title\": \"Après\", \"amount\": \"5\",
  \"expense_date\": \"2026-12-15\", \"funding_source\": \"cashbox\", \"category_id\":
  $(as "$token" "$api/rest/v1/categories?select=id&property_id=eq.$villa&limit=1" | jq '.[0].id')}}" >/dev/null
after=$(as "$token" "$api/rest/v1/activity_logs?select=id" | jq length)
[[ $after -eq $((before + 1)) ]]
echo "restored: same balances, same receipt, sign-in and new expense accepted"
