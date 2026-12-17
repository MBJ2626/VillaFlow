# VillaFlow — Architecture technique

> Extrait du cahier des charges v1.2 ([source](VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md)). En cas de divergence, **le cahier v1.2 fait foi** jusqu'à ce qu'une décision documentée le modifie.

## 8. Architecture technique

### 8.1 Application Android — Kotlin + Jetpack Compose

| Besoin | Choix |
|---|---|
| Langage / UI | Kotlin, Jetpack Compose, Material 3 ; minSdk 26 (Android 8.0), targetSdk = dernière version stable d'Android |
| Architecture | MVVM + couches `ui` / `domain` / `data`, coroutines + Flow |
| Injection | Hilt |
| Navigation | Navigation Compose (routes typées) |
| Backend client | supabase-kt (Auth, Postgrest, Realtime, Storage) sur Ktor, kotlinx.serialization |
| Cache local + file d'attente | Room (SQLite) |
| Synchronisation en arrière-plan | WorkManager (contrainte « réseau disponible », reprise automatique) |
| Préférences | DataStore |
| Photos / fichiers | CameraX ou intent appareil photo, Photo Picker Android, sélecteur de documents (PDF) ; compression via Bitmap API |
| Affichage d'images | Coil |
| Push | Firebase Cloud Messaging (firebase-messaging) |
| Exports | PDF via `android.graphics.pdf.PdfDocument`, CSV écrit à la main, partage via `FileProvider` + `Intent.ACTION_SEND` |
| Graphiques | Canvas Compose pour l'anneau de l'accueil et la courbe des rapports. Vico écarté en phase 6 : une seule courbe ne justifie pas une dépendance |
| i18n | `strings.xml` (`values/` fr, `values-ar/`), `android:supportsRtl="true"`, mises en page en `start/end` |
| Tests | JUnit, MockK, Turbine (Flow), kotlinx-coroutines-test, tests UI Compose |
| Build / qualité | Gradle (Kotlin DSL) + version catalog, ktlint ou detekt |

Couches : `ui` (écrans Compose, ViewModels) → `domain` (modèles, cas d'usage, règles de calcul pures et testées) → `data` (repositories qui combinent supabase-kt et Room).

**Note iOS :** ce choix est 100 % Android. Une version iOS demanderait une seconde app (ou une migration vers Kotlin Multiplatform pour partager `domain` et `data`).

### 8.2 Backend — Supabase

- Postgres : tables, vues, fonctions RPC, triggers d'historique, RLS.
- Auth : login + mot de passe, deux comptes créés par le propriétaire, inscription fermée (décision du 16/12/2026, remplace l'email + code OTP).
- Justificatifs : l'app d'appareil photo du téléphone (pas CameraX), donc aucune permission demandée. La dépense est enregistrée d'abord, le fichier part ensuite par WorkManager ; l'identifiant du justificatif, choisi par l'app, évite tout doublon si l'envoi est répété.
- Liens de téléchargement valables une heure ; les copies locales sont effacées à la déconnexion.
- Realtime : abonnement à `activity_logs`, `attachments`, `categories`, `comments`, `properties` et `property_members` de la villa active. Un signal ne transporte aucune donnée vers l'écran : il déclenche une relecture.
- Storage : bucket privé.
- Edge Function `push` : envoi par FCM, appelée par un trigger. Le rappel mensuel est une tâche `pg_cron`.
- Migrations versionnées dans le dépôt (`supabase/migrations`), tests SQL avec pgTAP (`supabase test db`).

### 8.3 Copie locale et envoi (phase 5)

Tous les écrans lisent `CurrentVilla` : la dernière lecture du serveur, gardée dans Room, à laquelle s'ajoutent les opérations saisies sur ce téléphone.

- **Lecture :** toute la villa est relue à l'ouverture, au retour du réseau, après une écriture et à chaque signal Realtime. L'historique est lu par ajouts.
- **Écriture :** une création part tout de suite. Sans réponse du serveur, elle entre dans la file Room avec son `client_op_id`. `Synchronizer` envoie la file quand l'app est à l'écran, `OutboxWorker` (WorkManager) quand elle est fermée.
- **Coupure ou refus :** une panne de réseau ou de serveur arrête l'envoi, qui reprendra au même point. Un refus du serveur place l'opération dans « À corriger » et la suivante part.
- **Déconnexion :** la copie locale est effacée. La file reste et attend la personne qui a saisi.

### 8.4 Notifications et rapports (phase 6)

- **Chemin d'une notification :** opération, trigger, ligne dans `notifications`, `pg_net`, fonction `push`, FCM, téléphone. La fonction reçoit seulement un identifiant ; `claim_push` empêche un second envoi.
- **Téléphones :** `PushRegistration` enregistre le jeton à la connexion et le supprime à la déconnexion. La fonction efface les jetons que FCM déclare périmés.
- **Ouverture :** une notification ouvre l'opération, l'onglet Caisse ou le rapport du mois.
- **Sans Firebase :** l'app se construit aussi sans `google-services.json`. Le centre de notifications marche, rien n'arrive quand l'app est fermée.
- **Rapports :** `VillaData.report()` calcule tout sur le téléphone, depuis la copie locale. L'écran, les CSV et le PDF partent du même objet `Report`.
- **Filtres :** placés au-dessus des chiffres, contrairement à la maquette, car ils changent toute la page.

### 8.5 Affichage en euros

- `Money` porte le montant en dinars et sa valeur en euros. Les calculs du domaine restent en dinars.
- `DisplayCurrency` garde le choix de chaque compte (`SharedPreferences`). `LocalMoney` donne aux écrans la manière d'écrire un montant.
- Le dernier cours est lu avec la villa et gardé dans Room. Une opération en attente d'envoi l'utilise jusqu'à ce que le serveur fige le sien.

### 8.6 Environnements et livraison

- `villaflow-dev` sert à la gestion réelle (décision de Benja, 17/12/2026) : l'offre gratuite de Supabase permet deux projets actifs, déjà pris. Les essais se font sur la base locale. Aucun projet `prod` séparé n'est créé.
- Dépôt GitHub unique : `/android` (projet Gradle), `/supabase` (migrations, fonctions, tests), `/docs`.
- CI GitHub Actions : lint (ktlint), tests unitaires JVM, tests pgTAP sur base locale, build d'un APK de développement. La version signée se construit sur le Mac de Benja : la clé de signature n'est pas copiée dans GitHub (décision du 17/12/2026).
- Distribution : **APK signé, remis directement** au propriétaire et au gérant pour la première installation. Google Play est reporté (décision de Benja, 17/12/2026).
- Mises à jour : **l'app les propose et les installe elle-même** (décision de Benja, 17/12/2026). L'APK est dans un bucket privé de Supabase, lisible après connexion. Une version peut être obligatoire.

### 8.7 Mise à jour de l'app (phase 7)

`Updates` lit `app_releases` au démarrage, puis à chaque retour dans l'app si la dernière lecture date d'au moins six heures. Si une version plus récente existe, l'app la propose, la télécharge dans son cache et vérifie sa taille et son empreinte SHA-256. `PackageInstaller` fait le reste : Android compare la signature avec celle de l'app installée et refuse toute autre clé. Les données locales et la session restent.

- « Plus tard » vaut jusqu'à la lecture suivante. La version reste dans Paramètres.
- Une version obligatoire n'est imposée qu'avec le réseau. Hors ligne, la saisie continue.
- Si l'une des versions manquées est obligatoire, la dernière le devient pour ce téléphone.

Publier : [pilot/PUBLIER](pilot/PUBLIER.md).

### 8.8 Membre retiré

Realtime applique les politiques de lecture. La personne retirée ne reçoit donc pas l'annonce de son propre retrait. L'app relit l'appartenance chaque minute quand elle est à l'écran, et à chaque ouverture : la villa et la copie locale disparaissent alors. Côté serveur, l'accès est coupé tout de suite.
