# android/

Application VillaFlow : Kotlin, Jetpack Compose, Material 3, Hilt, Navigation Compose, supabase-kt. minSdk 26, targetSdk 37. Choix techniques : [ARCHITECTURE](../docs/ARCHITECTURE.md).

| Paquet | Contenu |
|---|---|
| `domain` | Modèles, montants, logins, erreurs, état de session. Aucun import Android ni Supabase |
| `data` | Dépôts supabase-kt, lecture du JSON, traduction des erreurs du serveur |
| `ui` | Écrans et ViewModels, thème, composants communs |
| `export` | CSV et PDF des rapports |
| `push` | Notifications du téléphone |
| `update` | Installation d'une nouvelle version |
| `di` | Modules Hilt |

`SessionStore` décide de l'écran racine : connexion, prénom, choix de la villa, ou les 5 onglets.

## Hors ligne

Les écrans lisent une copie de la villa gardée dans Room (`data/local`). Une création sans réseau attend dans une file, envoyée par `Synchronizer` à l'écran et par `OutboxWorker` quand l'app est fermée. Détails : [ARCHITECTURE](../docs/ARCHITECTURE.md), § 8.3.

## Justificatifs

Les photos sont réduites à 2 000 px et 80 % JPEG avant l'envoi. Un fichier suit trois dossiers :

| Dossier | Contenu |
|---|---|
| `cache/receipts/drafts` | Choisi dans le formulaire, dépense pas encore enregistrée |
| `files/uploads` | Dépense enregistrée, envoi en attente. Android ne vide jamais ce dossier |
| `cache/receipts/seen` | Copies déjà ouvertes, effacées à la déconnexion |

`ReceiptUploadWorker` envoie chaque fichier dès que le réseau est là et réessaie seul. L'envoi attend si un autre compte est connecté sur le téléphone.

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

### Firebase

Placer le `google-services.json` du projet Firebase dans `android/app/`. Il n'est pas versionné. Sans lui, l'app se construit et marche, mais ne reçoit rien quand elle est fermée.

### Signature

| Variante | Clé | Usage |
|---|---|---|
| `debug` | Développement | Tests et émulateur |
| `rehearsal` | Développement | Même code réduit que `release`, avec la base locale. Essai d'une mise à jour sur l'émulateur |
| `release` | `~/VillaFlow-signature` | Les téléphones |

Sans ce dossier, `release` se construit mais n'est pas signée. Autre emplacement : `-PSIGNATURE=<chemin de signature.properties>`. Une app d'une clé ne remplace jamais celle d'une autre : désinstaller d'abord. Publier : [PUBLIER](../docs/pilot/PUBLIER.md).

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

Les classes de parcours passent par la base locale : `OnboardingJourneyTest` crée une villa et invite un gérant (comptes `nouveau` et `invite`), `ExpenseJourneyTest` fait ajouter, modifier puis annuler une dépense par `proprietaire` et `gerant`, `CashJourneyTest` recharge la caisse, rembourse des avances, annule le tout, puis compare les soldes des 50 opérations avec le compte `controle`. `OfflineJourneyTest` met l'émulateur en mode avion, saisit une dépense et mesure son arrivée chez l'autre membre (`adb logcat -s OfflineJourney`). `NotificationJourneyTest` fait corriger un commentaire par `gerant`, l'ouvre depuis les notifications de `proprietaire`, puis filtre un rapport. `SharedVillaJourneyTest` fait agir le propriétaire pendant que le gérant utilise l'app : refus, conflit, reçu, retrait d'un membre (une minute d'attente). Ils demandent une base neuve :

```bash
(cd .. && supabase db reset)
./gradlew connectedDebugAndroidTest
```
