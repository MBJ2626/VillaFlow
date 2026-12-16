# VillaFlow — Architecture technique

> Extrait du cahier des charges v1.2 ([source](VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md)). En cas de divergence, **le cahier v1.2 fait foi** jusqu'à ce qu'une décision documentée le modifie.

## 8. Architecture technique

### 8.1 Application Android — Kotlin + Jetpack Compose

| Besoin | Choix |
|---|---|
| Langage / UI | Kotlin, Jetpack Compose, Material 3 ; minSdk 26 (Android 8.0), targetSdk = dernière version exigée par Google Play |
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
| Graphiques | Vico (Compose) |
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
- Realtime : abonnement aux tables de la villa active.
- Storage : bucket privé.
- Edge Functions : envoi des push FCM (déclenchées par webhook base de données), génération du rappel « rapport mensuel ».
- Migrations versionnées dans le dépôt (`supabase/migrations`), tests SQL avec pgTAP (`supabase test db`).

### 8.3 Environnements et livraison

- 2 projets Supabase : `dev` et `prod`.
- Dépôt GitHub unique : `/android` (projet Gradle), `/supabase` (migrations, fonctions, tests), `/docs`.
- CI GitHub Actions : lint (ktlint/detekt), tests unitaires JVM, tests pgTAP sur base locale, build APK/AAB signé.
- Distribution pilote : **piste de test interne Google Play** (ou APK signé en direct pour le pilote).
