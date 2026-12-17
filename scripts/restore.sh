#!/usr/bin/env bash
# Puts a copy made by backup.sh into an EMPTY project that already has the migrations.
#
#   scripts/restore.sh --local <folder>          after `supabase db reset --no-seed`
#   scripts/restore.sh --remote=<ref> <folder>   after `supabase db push`
#
# Refuses a project that has accounts: it never mixes nor overwrites data. See docs/pilot/SAUVEGARDE.md.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/backup-common.sh

parse_target "$@"
folder=$rest
[[ -f $folder/data.sql && -f $folder/summary.json && -f $folder/receipts.tsv ]] ||
  fail "donner le dossier d'une sauvegarde"
check_files "$folder"
[[ $(sql "select (select count(*) from auth.users) + (select count(*) from properties) as n" | jq -r '.rows[0].n') == 0 ]] ||
  fail "ce projet contient déjà des comptes : la restauration se fait dans un projet vide"

if [[ $project != local ]]; then
  read -rp "Restaurer $folder dans le projet $project ? (oui/non) " answer
  [[ $answer == oui ]] || exit 1
fi

# One statement, so that a failure leaves the project empty.
tag=restore_$(uuidgen | tr -d -)
script=$(mktemp)
trap 'rm -f "$script"' EXIT
{
  # The rates were filled by the server itself as soon as the project existed.
  echo "do \$do\$ begin truncate public.exchange_rates; execute \$$tag\$"
  cat "$folder/data.sql"
  echo "\$$tag\$; end \$do\$;"
} >"$script"
sql --file "$script" >/dev/null

while IFS=$'\t' read -r path type _; do
  [[ -n $path ]] || continue
  storage cp --content-type "$type" "$folder/receipts/$path" "ss:///attachments/$path"
done <"$folder/receipts.tsv"

diff <(summary) "$folder/summary.json" || fail "les données restaurées diffèrent de la sauvegarde"
echo "Restauration vérifiée : mêmes comptes, mêmes opérations, mêmes soldes, justificatifs renvoyés."
