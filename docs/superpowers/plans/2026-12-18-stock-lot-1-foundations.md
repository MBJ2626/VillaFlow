# Module Stocks — lot 1 : navigation et fondations

Demande de Benja du 18/12/2026, décisions validées le même jour (voir `docs/PRODUCT_SPEC.md`, « Module Stocks »).

## But

Poser le modèle de données du module et la navigation, sans encore permettre de saisir du stock.

## Base

- `supabase/migrations/20261222090000_stock_schema.sql` : `stock_categories`, `stock_items`, `stock_receptions`, `stock_movements`, `shopping_items`, vue `v_stock_levels`, catégories créées pour chaque villa.
- `supabase/migrations/20261222090100_stock_access.sql` : RLS, lecture par les membres, aucune écriture par l'API.
- `supabase/migrations/20261222090200_stock_activity.sql` : nouveaux types dans `activity_logs`, trigger `private.log_stock_activity`.
- `supabase/tests/14_stock_schema.test.sql` : règles tenues par le schéma, statuts, accès, historique.

## Android

- Onglet Stocks à la place d'Historique (`ui/Root.kt`), écran vide `ui/stocks/StocksScreen.kt`.
- « Historique des activités » dans Paramètres, avec retour ; « Voir tout » de l'Accueil y mène aussi.
- `ChangeRow.toDomain()` ignore les types d'historique inconnus au lieu d'arrêter la lecture de la villa (test `ChangeRowTest`).

## Critère de sortie

- `supabase test db` : tout passe.
- `./gradlew testDebugUnitTest ktlintCheck lintDebug assembleDebug` et `connectedDebugAndroidTest` : tout passe.
- Sur émulateur : onglet Stocks visible, historique ouvert depuis Paramètres, et toujours lisible après l'ajout d'un produit en base.

## Lots suivants

2 Inventaire · 3 Mouvements · 4 Liste d'achats · 5 Liaison financière · 6 Qualité.
