# Phase 2 : socle Android

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant le code.

**But :** le propriétaire crée la villa et invite le gérant ; le gérant installe l'APK, se connecte et voit la même villa.

**Architecture :** un seul module Gradle `:app`, trois paquets `ui` → `domain` → `data`. L'app lit les tables sous RLS et écrit par les RPC de la phase 1. L'état de session décide seul de l'écran racine.

**Référence :** [cahier v1.2](../../VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md), §3, §5.1, §6, §8 ; maquettes `docs/mockups/`.

## Approches étudiées

| Approche | Pour | Contre |
|---|---|---|
| **Un module `:app`, couches en paquets (retenue)** | Build rapide, peu de configuration, suffisant pour une app de cette taille | La séparation des couches repose sur la revue |
| Modules Gradle `:domain`, `:data`, `:ui` | Séparation vérifiée à la compilation | Configuration et build plus lourds, sans bénéfice avec un seul développeur |
| Un module par fonctionnalité | Utile à plusieurs équipes | Hors de proportion ici |

## Contraintes globales

- minSdk 26, compileSdk et targetSdk 37, Kotlin, Compose, Material 3, Hilt, Navigation Compose typée, supabase-kt.
- Montants en `BigDecimal`, envoyés en chaînes, lus depuis le texte JSON brut. Jamais `Float` / `Double`.
- Textes dans `strings.xml` (fr), mises en page `start` / `end`, `supportsRtl`, thème sombre suivant le système.
- `client_op_id` conservé entre deux essais d'une même création.
- URL et clé `anon` lues dans `android/local.properties`, jamais versionnées. `allowBackup=false` : la session reste sur le téléphone.
- Aucun élément de validation ou de surveillance.

## Décisions

| # | Décision | Raison |
|---|---|---|
| 1 | Nouvelle RPC `my_invitations()` | Sous RLS, l'invité lit son invitation mais ni le nom de la villa ni celui de la personne qui invite |
| 2 | L'invitation est liée à l'adresse email. L'app ouvre le menu de partage avec un message prêt à envoyer | La phase 1 enregistre l'invitation sans envoyer d'email |
| 3 | Le prénom est demandé après la première connexion | L'historique affiche « par Karim » et le compte est créé sans nom |
| 4 | Solde initial et invitation peuvent être passés. Une carte sur l'Accueil du propriétaire y ramène tant qu'ils manquent | Si l'app est fermée entre deux étapes, rien n'est perdu. Un solde initial nul n'est pas une écriture (montant > 0) |
| 5 | Paramètres : villa (nom, adresse, seuil), membres, déconnexion | Catégories en phase 3, notifications en phase 6 |
| 6 | Sans réseau au démarrage : écran « Réessayer », session gardée | Le cache Room arrive en phase 5 |
| 7 | Identifiant `tn.villaflow.app` | Définitif seulement à la publication Google Play (phase 7) |

## Interfaces

```kotlin
// domain
sealed interface SessionState { Loading; SignedOut; NeedsName; NeedsVilla(invitations); Ready(villa: Villa, me: Member); Failed(error: AppError) }
enum class AppError { NETWORK, CODE_INVALID, EMAIL_RATE_LIMIT, EMAIL_NOT_ALLOWED, EMAIL_INVALID, …codes RPC…, UNKNOWN }
fun parseAmount(text: String): BigDecimal?      // "1 250,5" -> 1250.5 ; null si négatif, > 3 décimales ou >= 1e9
fun formatAmount(amount: BigDecimal): String    // "1 250,500"

interface AuthRepository { val signedIn: Flow<Boolean?>; sendCode(email); verifyCode(email, code); signOut() }
interface VillaRepository { profile, villa, membres, invitations ; createVilla, openCashbox, invite, acceptInvitation, removeManager, updateVilla }
```

```sql
my_invitations() -> table (id uuid, property_name text, inviter_name text, expires_at timestamptz)
```

## Points à risque couverts par un test

1. Montant saisi avec virgule, point ou espaces, 4 décimales, zéro : accepté ou refusé sans arrondi.
2. Double appui ou renvoi après coupure : une seule villa, un seul solde initial.
3. Code faux ou expiré, puis nouveau code : l'adresse reste remplie et l'erreur est claire.
4. Gérant retiré : retour à l'écran de connexion ou de choix, pas d'écran bloqué.
5. Invitation expirée ou remplacée pendant l'acceptation : message, puis liste à jour.

## Tâches

- [ ] **1. Base** : `supabase/migrations/20261217090000_my_invitations.sql`, `supabase/tests/08_my_invitations.test.sql`
- [ ] **2. Projet Gradle** : `android/` (wrapper, catalogue de versions, ktlint, Hilt, `BuildConfig`), build d'un APK vide
- [ ] **3. Domaine** : `domain/` montants, erreurs, modèles, état de session ; tests JUnit
- [ ] **4. Données** : `data/` client Supabase, dépôts, traduction des erreurs ; tests JUnit
- [ ] **5. Thème et composants** : couleurs des maquettes, clair et sombre, logo, champs, boutons
- [ ] **6. Connexion** : email, code à 6 chiffres, renvoi du code ; tests du ViewModel
- [ ] **7. Onboarding** : prénom, invitations reçues, création de la villa, solde initial, invitation ; tests des ViewModels
- [ ] **8. Navigation** : 5 onglets, Accueil avec carte de configuration, paramètres, membres, déconnexion
- [ ] **9. Parcours complet** : test UI sur émulateur contre la base locale, codes lus dans Mailpit (critère de sortie)
- [ ] **10. CI** : `.github/workflows/ci.yml` (ktlint, lint, tests JVM, APK, pgTAP)
- [ ] **11. Docs** : `ROADMAP`, `DATABASE`, `ARCHITECTURE`, `android/README.md`, `CLAUDE.md`, puis PR

## Dépendance externe

Le projet en ligne n'envoie des emails qu'aux membres de l'équipe Supabase, 2 par heure, et son modèle d'email ne peut pas être remplacé par le nôtre sans SMTP. La connexion par code en ligne demande donc un SMTP. Tout le reste se développe et se teste sur la base locale.
