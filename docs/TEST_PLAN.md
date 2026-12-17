# VillaFlow — Plan de tests

> Extrait du cahier des charges v1.2 ([source](VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md)). En cas de divergence, **le cahier v1.2 fait foi** jusqu'à ce qu'une décision documentée le modifie.

## 11. Plan de tests

| # | Scénario | Niveau |
|---|---|---|
| 1 | Propriétaire et gérant voient les mêmes opérations | pgTAP + intégration |
| 2 | Les deux peuvent créer dépense, mouvement de caisse, remboursement | pgTAP |
| 3 | Dépense `cashbox` : solde diminué du montant exact | pgTAP |
| 4 | Dépense `cashbox` refusée si solde insuffisant | pgTAP + intégration |
| 5 | Dépense `manager_personal` : avance créée, caisse inchangée | pgTAP |
| 6 | Dépense `owner_direct` : ni caisse ni avance modifiées | pgTAP |
| 7 | Remboursement partiel : reste dû réduit, statut `partial` | pgTAP |
| 8 | Remboursement caisse : caisse diminuée ; `owner_direct` : caisse inchangée | pgTAP |
| 9 | Remboursement > reste dû refusé | pgTAP |
| 10 | Changement de source refusé si avance déjà remboursée | pgTAP |
| 11 | Annulation : contre-écritures correctes, opération exclue des totaux | pgTAP |
| 12 | Même `client_op_id` envoyé deux fois : une seule écriture | pgTAP |
| 13 | Modification avec version périmée refusée | pgTAP + intégration |
| 14 | Justificatifs inaccessibles hors membres, liens expirés refusés | pgTAP + intégration + `security.mjs` |
| 15 | Membre retiré : plus aucun accès, plus de notification | pgTAP + intégration + `security.mjs` |
| 16 | Totaux du tableau de bord = somme des opérations | JUnit + intégration |
| 17 | Création hors ligne synchronisée sans perte ni doublon | Intégration + appareil |
| 18 | Opération refusée à la synchro visible dans « À corriger » | Intégration |

## Outils par niveau

| Niveau | Outil | Emplacement | Commande |
|---|---|---|---|
| Base de données | pgTAP | `supabase/tests/*.test.sql` | `supabase test db` |
| Règles de calcul Kotlin | JUnit 6, Turbine, ktor-client-mock, kotlinx-coroutines-test | `android/**/src/test/` | `./gradlew test` |
| UI / parcours | Tests UI Compose sur émulateur | `android/**/src/androidTest/` | `./gradlew connectedDebugAndroidTest` (base locale, voir `android/README.md`) |
| Appareil réel | Manuel, 2 téléphones, réseau 3G / coupures | Journal dans `docs/pilot/` | — |

## Traçabilité règles → tests

Chaque règle du §4 a **au moins un test pgTAP** (règle du §14 du cahier).

| Règle (PRODUCT_SPEC) | Scénarios |
|---|---|
| §4.1 Trois sources, effet sur caisse / avances | 3, 5, 6 |
| §4.2 Caisse jamais négative | 4 |
| §4.2 Montant > 0, sens porté par `direction` | `01_schema`, `04_cash` |
| §4.2 `opening_balance` unique par villa | `01_schema`, `04_cash` |
| §4.3 Avance = montant − affectations, statut dérivé | 5, 7 |
| §4.4 Σ affectations = montant, pas de dépassement du reste dû | 7, 9 |
| §4.4 Remboursement caisse / `owner_direct` | 8 |
| §4.5 Changement de source | 10 |
| §4.5 Annulation et contre-écritures | 11 |
| §4.5 Verrou optimiste | 13 |
| §4.6 Idempotence `client_op_id` | 12 |
| §3 Permissions, RLS, membre retiré | 1, 2, 14, 15 |
| §5.7 Hors ligne | 17, 18 |
| §5.1 Tableau de bord | 16 |
| §5.9 Notifications : destinataires, préférences, seuil, rappel mensuel | `11_notifications`, `push.sh` |
| §5.10 Correction d'un commentaire, 15 min | `NotificationsTest`, `NotificationRepositoryTest`, `NotificationJourneyTest` |
| §5.11 Rapports et exports | `ReportTest`, `CsvTest`, `ReportsViewModelTest`, `NotificationJourneyTest` |
| §6 Affichage en euros | `12_exchange_rates`, `MoneyTest`, `DisplayCurrencyTest`, `ReportTest`, `CsvTest`, `CurrencyJourneyTest` |

Fichiers : `01_schema` (contraintes), `02_access` (scénarios 1, 14, 15), `03_members`, `04_cash` (2), `05_expenses` (2 à 6, 10 à 13), `06_reimbursements` (2, 7 à 9, 11, 12), `07_seed` (soldes calculés à la main), `08_my_invitations`, `09_fifty_operations` (critère de sortie de la phase 4, calcul manuel écrit en tête du fichier), `10_realtime` (tables annoncées), `11_notifications` (événements du §5.9), `12_exchange_rates` (cours figé, source en panne ou invalide, droits), `13_app_releases` (versions de l'app : lecture seule).

Côté app, sur émulateur : `OnboardingJourneyTest` (phase 2), `ExpenseJourneyTest` (scénario 1 : ajout, modification et annulation vus par les deux comptes), `CashJourneyTest` (scénarios 2, 7, 8 et 11 à deux comptes, et soldes des 50 opérations), `OfflineJourneyTest` (scénario 17, critère de sortie de la phase 5 : saisie hors ligne, une seule ligne chez l'autre membre, délai mesuré dans les deux sens), `NotificationJourneyTest` (commentaire corrigé puis ouvert depuis le centre de notifications, rapport filtré), `SharedVillaJourneyTest` (scénarios 4, 13 à 16 et 18, l'autre membre agissant au même moment), `CurrencyJourneyTest` (passage en euros pour un seul des deux comptes, puis retour), `UpdateDialogTest` (fenêtre de mise à jour), `RoomVillaStoreTest` (copie locale et file), `LocalReceiptFilesTest` (réduction et rotation des photos), `ReceiptViewerTest`.

En JUnit : totaux de l'accueil (scénario 16), envoi ordonné, coupures et refus (scénarios 17 et 18).

Trois scripts complètent pgTAP sur la base locale :

- `supabase/scripts/concurrency.sh` : deux dépenses au même instant.
- `supabase/scripts/security.mjs` : les droits, vus de l'extérieur, par HTTP, Storage et Realtime.
- `supabase/scripts/backup.sh` : sauvegarde, base vidée, restauration.

## Jeux de données

- `supabase/seed.sql` : 1 villa, 2 membres, catégories initiales, ~30 opérations (phase 1).
- `supabase/seed_fifty_operations.sql` : 50 créations, corrections et annulations dans « Villa Contrôle », résultats calculés à la main dans `09_fifty_operations.test.sql` (phase 4).

À vérifier à la main sur deux vrais téléphones : la liste est dans [pilot/README](pilot/README.md).
