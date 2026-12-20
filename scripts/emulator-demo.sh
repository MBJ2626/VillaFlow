#!/bin/bash
# Launches VillaFlow on the Android emulator of this Mac, in front of the LOCAL database (demo data of
# supabase/seed.sql), never villaflow-dev. Usage: scripts/emulator-demo.sh [--reset]
#   --reset  puts the local demo data back as in the seed (supabase db reset) before installing.
set -euo pipefail
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
AVD="${AVD:-Medium_Phone_API_37.0}"

if ! grep -q "^SUPABASE_URL=http://localhost:55321" android/local.properties; then
  echo "android/local.properties ne pointe pas vers la base locale (http://localhost:55321) : arrêt." >&2
  exit 1
fi

docker info >/dev/null 2>&1 || { open -a Docker; echo "Démarrage de Docker…"; until docker info >/dev/null 2>&1; do sleep 3; done; }
supabase start >/dev/null
[ "${1:-}" = "--reset" ] && supabase db reset

# One emulator at a time.
if ! "$SDK/platform-tools/adb" devices | grep -q "^emulator-"; then
  nohup "$SDK/emulator/emulator" -avd "$AVD" -cores 4 -gpu host >/dev/null 2>&1 &
fi
"$SDK/platform-tools/adb" wait-for-device
until [ "$("$SDK/platform-tools/adb" shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 3; done
"$SDK/platform-tools/adb" reverse tcp:55321 tcp:55321

(cd android && ./gradlew -q assembleDebug)
"$SDK/platform-tools/adb" install -r android/app/build/outputs/apk/debug/app-debug.apk
"$SDK/platform-tools/adb" shell am start -n tn.villaflow.app/.MainActivity
echo "VillaFlow est ouverte sur l'émulateur. Comptes de démo : proprietaire, gerant (mot de passe : voir supabase/seed.sql)."
