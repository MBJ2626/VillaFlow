#!/usr/bin/env bash
# Builds the app and offers it to the phones, which install it by themselves.
#
#   scripts/publish-release.sh --local "Notes"                      the emulator, with the local backend
#   scripts/publish-release.sh --remote=<ref> "Notes"               the phones
#   scripts/publish-release.sh --remote=<ref> --mandatory "Notes"   they cannot put it off
#   scripts/publish-release.sh --remote=<ref> --apk-only            builds and checks, publishes nothing
#
# The version is in android/app/build.gradle.kts. See docs/pilot/PUBLIER.md.
set -euo pipefail
cd "$(dirname "$0")/.."

# SHA-256 of the certificate the phones expect. Public: it is in every APK.
certificate=f80de89bdb3eff0ae52b011f154b80876f9be41449216aff58865b706eaecdaf

fail() { echo "Erreur : $*" >&2; exit 1; }

ref='' local=false mandatory=false apk_only=false notes=''
for argument in "$@"; do
  case $argument in
    --local) local=true ;;
    --remote=*) ref=${argument#*=} ;;
    --mandatory) mandatory=true ;;
    --apk-only) apk_only=true ;;
    --*) fail "option inconnue : $argument" ;;
    *) notes=$argument ;;
  esac
done
$local || [[ -n $ref ]] || fail "préciser --local ou --remote=<ref>"
$apk_only || [[ -n ${notes// /} ]] || fail "écrire ce qui change, entre guillemets"

if $local; then
  target=() variant=rehearsal settings=()
  [[ -z ${VERSION_CODE:-} ]] || settings=("-PVERSION_CODE=$VERSION_CODE" "-PVERSION_NAME=${VERSION_NAME:?}")
else
  target=("--remote=$ref") variant=release
  [[ -f android/app/google-services.json ]] || fail "android/app/google-services.json manque : pas de notifications"
  key=$(supabase projects api-keys --project-ref "$ref" -o json | jq -er '.[] | select(.name == "anon") | .api_key')
  settings=("-PSUPABASE_URL=https://$ref.supabase.co" "-PSUPABASE_ANON_KEY=$key")
fi

(cd android && ./gradlew --quiet "assemble$(tr '[:lower:]' '[:upper:]' <<<"${variant:0:1}")${variant:1}" ${settings[@]+"${settings[@]}"})
apk=android/app/build/outputs/apk/$variant/app-$variant.apk
[[ -f $apk ]] || fail "APK introuvable ou non signé : la clé ~/VillaFlow-signature est-elle là ?"

sdk=$(sed -n 's/^sdk.dir=//p' android/local.properties)
tools=$(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
badging=$("$tools/aapt2" dump badging "$apk")
code=$(sed -n "s/^package:.* versionCode='\([0-9]*\)'.*/\1/p" <<<"$badging")
name=$(sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p" <<<"$badging")
signer=$("$tools/apksigner" verify --print-certs "$apk" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
$local || [[ $signer == "$certificate" ]] || fail "signé avec une autre clé ($signer) : les téléphones le refuseraient"
size=$(stat -f %z "$apk" 2>/dev/null || stat -c %s "$apk")
sha=$(shasum -a 256 "$apk" | cut -d' ' -f1)
echo "Version $name ($code), $size octets, signature vérifiée : $apk"
$apk_only && exit 0

sql() {
  local answer
  answer=$(supabase db query ${target[@]+"${target[@]}"} --output-format json "$1") || fail "$answer"
  echo "$answer"
}
last=$(sql "select coalesce(max(version_code), 0) as last from app_releases" | jq -er '.rows[0].last')
((code > last)) || fail "la version $last est déjà publiée : augmenter versionCode et versionName"

if ! $local; then
  echo "Notes : $notes"
  $mandatory && echo "Version obligatoire."
  read -rp "Proposer cette version aux téléphones du projet $ref ? (oui/non) " answer
  [[ $answer == oui ]] || exit 1
fi

# The file first: a phone must never be offered a version it cannot download.
file=ss:///releases/villaflow-$code.apk
# Left by an attempt that stopped half way: no phone knows it yet.
supabase storage rm ${target[@]+"${target[@]}"} --experimental --yes "$file" >/dev/null 2>&1 || true
supabase storage cp ${target[@]+"${target[@]}"} --experimental \
  --content-type application/vnd.android.package-archive "$apk" "$file"
quote="'"
sql "insert into app_releases (version_code, version_name, notes, mandatory, file_size, sha256)
     values ($code, '$name', '${notes//$quote/$quote$quote}', $mandatory, $size, '$sha')" >/dev/null
echo "Publié. Les téléphones le proposent à leur prochaine ouverture de l'app."
