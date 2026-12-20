# CLAUDE.md — VillaFlow

Instructions pour toute session Claude Code sur ce dépôt. Langue de travail : **français** (code, identifiants et messages de commit en anglais).

## À lire avant toute modification

1. `docs/ROADMAP.md` : phase en cours et ce qui reste.
2. Le document de la zone touchée : `docs/PRODUCT_SPEC.md` (règles §4), `docs/DATABASE.md`, `docs/SECURITY.md`, `docs/ARCHITECTURE.md`, `docs/TEST_PLAN.md`.
3. En cas de doute ou de contradiction : `docs/VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md` fait foi. Signaler la contradiction plutôt que trancher seul.

## Méthode

- **Une phase à la fois.** Présenter le plan de la phase (fichiers, migrations, tests) avant de coder.
- En fin de phase : résumé des fichiers modifiés, tests exécutés et résultat du **critère de sortie** de la phase ; mettre à jour le tableau d'avancement de `docs/ROADMAP.md`.
- Toute décision qui modifie une règle du cahier est ajoutée aux docs concernés (et signalée dans la PR).

## Skills et plugins à utiliser (demande de Benja, 16/12/2026)

Quand ils sont chargés dans la session, utiliser :

| Plugin / skill | Usage dans VillaFlow |
|---|---|
| **superpowers** | Brainstorming, plan de phase, TDD, débogage systématique, vérification avant de déclarer « terminé » |
| **mattpocock-skills** (Skills For Real Engineers) | Modélisation du domaine, découpage en tickets, TDD, revue de code |
| **ui-ux-pro-max** | Écrans Compose : hiérarchie, accessibilité, cohérence avec `docs/mockups/` |
| **impeccable** | Finition visuelle des écrans (espacements, typo, états vides / erreur / chargement) |
| **antislop** | Textes de l'app, docs et descriptions de PR : français clair, sans remplissage |

Si l'un d'eux n'est pas disponible, le signaler au début de la session au lieu de l'ignorer en silence.

## Règles non négociables

### Produit
- Jamais de validation hiérarchique, de bouton approuver / refuser, de notation, de signalement ni d'élément de surveillance du gérant.
- Historique au ton neutre (« Montant modifié de 120 DT à 150 DT par Karim »).
- Ne jamais confondre **dépense**, **mouvement de caisse**, **avance** et **remboursement**. Un remboursement n'est jamais une dépense.

### Finances et base de données
- Toute écriture financière passe par une **fonction RPC Postgres** (`security definer`). Jamais d'`insert` / `update` / `delete` direct depuis l'app.
- Montants : `numeric(12,3)` en base, `BigDecimal` (ou entier en millimes) côté Kotlin. **Jamais `Float` / `Double`.**
- Montant toujours > 0 ; le sens d'un mouvement de caisse est dans `direction`.
- Soldes calculés (vues), jamais stockés. Caisse jamais négative.
- Aucune suppression physique : annulation avec motif + contre-écritures.
- `client_op_id` (UUID) sur chaque écriture créée par l'app ; `version` pour le verrou optimiste.
- Dates métier sans heure ; agrégats mensuels en `Africa/Tunis`.
- RLS activée sur **toutes** les tables. Aucune clé `service_role` dans l'APK ni dans le dépôt.
- Ne jamais modifier une migration déjà appliquée : en créer une nouvelle.

### Tests
- Chaque règle du §4 a au moins un test pgTAP (`supabase/tests/`).
- Les calculs côté app (soldes, affectation automatique) ont des tests JUnit.
- Lancer les tests touchés avant de committer et donner le résultat réel.

## Commandes (à compléter au fil des phases)

| Action | Commande |
|---|---|
| Base locale | `supabase start` (ports 553xx) |
| Appliquer migrations + seed | `supabase db reset` |
| Tests base | `supabase test db` (après `supabase db reset`, le seed est testé) |
| Test de concurrence | `supabase/scripts/concurrency.sh` (caisse) et `supabase/scripts/stock-concurrency.sh` (stock), chacun suivi de `supabase db reset` |
| Trajet d'une notification | `supabase/scripts/push.sh` (faux serveur Google), puis `supabase db reset` |
| Attaque de l'API | `node supabase/scripts/security.mjs`, entre deux `supabase db reset` |
| Sauvegarde et restauration | `supabase/scripts/backup.sh`, entre deux `supabase db reset` |
| Publier une version (accord de Benja) | `scripts/publish-release.sh`, voir `docs/pilot/PUBLIER.md` |
| Tests Android | `cd android && ./gradlew testDebugUnitTest` |
| Parcours Android (émulateur) | `adb reverse tcp:55321 tcp:55321`, `supabase db reset`, puis `cd android && ./gradlew connectedDebugAndroidTest` |
| Lint Android | `cd android && ./gradlew ktlintCheck lintDebug` (`ktlintFormat` corrige) |
| Build APK debug | `cd android && ./gradlew assembleDebug` |
| App sur l'émulateur avec la base locale | `scripts/emulator-demo.sh` (`--reset` remet les données de démo) |

## Conventions

- Android : modules / paquets en couches `ui` → `domain` → `data` ; Compose + Material 3 ; textes dans `strings.xml` (fr), mises en page `start`/`end` (prêt RTL arabe).
- Supabase : `supabase/migrations/<horodatage>_<nom>.sql`, une migration par sujet ; `supabase/tests/<sujet>.test.sql`.
- Secrets : `android/local.properties`, `.env`, `google-services.json`, keystores ne sont jamais committés.
- Branches : `claude/<sujet>` ou `feature/<sujet>`, une PR par phase ou sous-phase.
