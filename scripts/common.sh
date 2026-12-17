# Shared by the scripts of this folder. `target` holds the options that choose the project.

fail() { echo "Erreur : $*" >&2; exit 1; }

# Sets `target` (options of the supabase command), `project` (its name on screen) and `rest`.
parse_target() {
  target=() project='' rest=''
  local argument
  for argument in "$@"; do
    if [[ $argument == --local || $argument == --remote=* ]] && [[ -n $project ]]; then
      fail "choisir un seul projet, --local ou --remote=<ref>"
    fi
    case $argument in
      --local) project=local ;;
      --remote=?*) project=${argument#*=} target=("$argument") ;;
      --*) fail "option inconnue : $argument" ;;
      *) rest=$argument ;;
    esac
  done
  [[ -n $project ]] || fail "préciser --local ou --remote=<ref>"
}

# Only reads.
sql() { query --read-only "$@"; }

# To call once the person has said yes: online, the command asks for a confirmation of its own.
sql_write() { query --yes "$@"; }

query() {
  local answer errors
  errors=$(mktemp)
  # What the command says besides the answer (which project, which version) is only useful on failure.
  if ! answer=$(supabase db query ${target[@]+"${target[@]}"} --output-format json "$@" 2>"$errors"); then
    answer="$answer $(cat "$errors")"
    rm -f "$errors"
    fail "$answer"
  fi
  rm -f "$errors"
  echo "$answer"
}

storage() {
  local action=$1 answer
  shift
  answer=$(supabase storage "$action" ${target[@]+"${target[@]}"} --experimental --yes "$@" 2>&1 </dev/null) ||
    fail "$answer"
}

# What must be the same before and after: the counts, each balance, and a print of every operation.
summary() {
  sql "select jsonb_build_object(
    'accounts', (select count(*) from auth.users),
    'members', (select count(*) from property_members),
    'expenses', (select count(*) from expenses),
    'movements', (select count(*) from cashbox_transactions),
    'reimbursements', (select count(*) from reimbursements),
    'comments', (select count(*) from comments),
    'receipts', (select count(*) from attachments),
    'cash', (select jsonb_agg(to_jsonb(b) order by property_id) from v_cashbox_balance b),
    'advances', (select jsonb_agg(to_jsonb(a) order by to_jsonb(a)::text) from v_advance_balances a),
    'print', (select md5(string_agg(line, '|' order by line)) from (
      select to_jsonb(t)::text as line from expenses t union all
      select to_jsonb(t)::text from cashbox_transactions t union all
      select to_jsonb(t)::text from reimbursements t union all
      select to_jsonb(t)::text from reimbursement_allocations t union all
      select to_jsonb(t)::text from personal_advances t union all
      select to_jsonb(t)::text from attachments t union all
      select to_jsonb(t)::text from comments t union all
      select to_jsonb(t)::text from activity_logs t union all
      select to_jsonb(t)::text from properties t union all
      select to_jsonb(t)::text from property_members t union all
      select to_jsonb(t)::text from invitations t union all
      select to_jsonb(t)::text from categories t union all
      select to_jsonb(t)::text from profiles t) lines)) as summary" | jq -S '.rows[0].summary'
}

receipts() {
  sql "select storage_path, mime_type, file_size from attachments order by storage_path" |
    jq -r '.rows[] | [.storage_path, .mime_type, .file_size] | @tsv'
}

check_files() {
  local folder=$1 path size
  while IFS=$'\t' read -r path _ size; do
    [[ -n $path ]] || continue
    [[ -f $folder/receipts/$path && $(wc -c <"$folder/receipts/$path") -eq $size ]] ||
      fail "justificatif absent ou incomplet : $path"
  done <"$folder/receipts.tsv"
}
