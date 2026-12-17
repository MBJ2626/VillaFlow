#!/usr/bin/env bash
# Copies a VillaFlow project to this computer: accounts, operations and receipts. Changes nothing online.
#
#   scripts/backup.sh --local [folder]
#   scripts/backup.sh --remote=<ref> [folder]
#
# The copy goes to ~/VillaFlow-sauvegardes/<project>-<date> unless a folder is given. It holds private data:
# keep it on an encrypted disk. See docs/pilot/SAUVEGARDE.md, and scripts/restore.sh for the way back.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/common.sh

parse_target "$@"
folder=${rest:-$HOME/VillaFlow-sauvegardes/$project-$(date +%Y-%m-%d-%H%M%S)}
[[ ! -e $folder ]] || fail "$folder existe déjà"
umask 077
mkdir -p "$folder/receipts"

# Before the dump: whatever is recorded from now on must be noticed at the end.
summary >"$folder/summary.json"

# Left out: what belongs to one project (address of the push function, source of the rates, versions of
# the app) and the sessions. After a restore each person signs in again, with the same password.
left_out=$(sql "select string_agg(format('%I.%I', schemaname, tablename), ',') as list from pg_tables
  where schemaname = 'private' or (schemaname, tablename) = ('public', 'app_releases')
     or (schemaname = 'auth' and tablename not in ('users', 'identities'))" | jq -er '.rows[0].list')
supabase db dump ${target[@]+"${target[@]}"} --data-only --schema public,private,auth \
  --exclude "$left_out" --file "$folder/data.sql" >"$folder/dump.log" 2>&1 || fail "$(cat "$folder/dump.log")"
rm "$folder/dump.log"

receipts >"$folder/receipts.tsv"
while IFS=$'\t' read -r path _; do
  [[ -n $path ]] || continue
  mkdir -p "$folder/receipts/$(dirname "$path")"
  storage cp "ss:///attachments/$path" "$folder/receipts/$path"
done <"$folder/receipts.tsv"
check_files "$folder"

# An operation recorded meanwhile would be in one file and not in the other.
[[ $(summary) == "$(cat "$folder/summary.json")" ]] ||
  fail "la villa a changé pendant la copie : supprimer $folder et recommencer"
echo "Sauvegarde complète : $folder"
jq -r '"\(.accounts) comptes, \(.expenses) dépenses, \(.movements) mouvements de caisse, \(.receipts) justificatifs"' \
  "$folder/summary.json"
