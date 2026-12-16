# android/

Application VillaFlow : Kotlin, Jetpack Compose, Material 3, Hilt, Navigation Compose, supabase-kt. minSdk 26, targetSdk 37. Choix techniques : [ARCHITECTURE](../docs/ARCHITECTURE.md).

| Paquet | Contenu |
|---|---|
| `domain` | Modèles, montants, logins, erreurs, état de session. Aucun import Android ni Supabase |
| `data` | Dépôts supabase-kt, lecture du JSON, traduction des erreurs du serveur |
| `ui` | Écrans et ViewModels, thème, composants communs |
| `di` | Modules Hilt |

`SessionStore` décide de l'écran racine : connexion, prénom, choix de la villa, ou les 5 onglets.

## Configuration

`android/local.properties` n'est pas versionné :

```properties
sdk.dir=/Users/<nom>/Library/Android/sdk
SUPABASE_URL=http://localhost:55321
SUPABASE_ANON_KEY=<ANON_KEY de « supabase status »>
```

Pour viser un autre projet sans modifier ce fichier :

```bash
./gradlew assembleDebug -PSUPABASE_URL=https://<ref>.supabase.co -PSUPABASE_ANON_KEY=<clé anon>
```

## Émulateur et base locale

```bash
emulator -avd Medium_Phone_API_37.0 -cores 4 -gpu host
adb reverse tcp:55321 tcp:55321
./gradlew installDebug
```

`adb reverse` est à refaire à chaque démarrage de l'émulateur. L'adresse `10.0.2.2` ne marche pas sur l'émulateur API 37, sans doute parce qu'Android 17 restreint l'accès au réseau local.

## Tests

```bash
./gradlew ktlintCheck lintDebug testDebugUnitTest
```

Le test de parcours crée une villa et invite un gérant avec les comptes `nouveau` et `invite` du seed. Il faut donc repartir d'une base neuve et d'une app déconnectée :

```bash
(cd .. && supabase db reset)
adb shell pm clear tn.villaflow.app
./gradlew connectedDebugAndroidTest
```
