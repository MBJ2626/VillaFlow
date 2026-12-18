# Module Stocks, lot 2 : inventaire

Spécification Stocks v1.0, sections 3, 5, 7 et 10 C. Décisions du 18/12/2026 (voir `docs/PRODUCT_SPEC.md`).

## Base

- Migration `20261222090300_rpc_stock_items.sql` : motif `initial`, `private.parse_quantity` (entier sauf litre et kilo, trois décimales au plus), `create_stock_item`, `update_stock_item`, `archive_stock_item`.
- Tests `supabase/tests/15_stock_items.test.sql` (création, idempotence, validations, modifications, archivage, accès).

## App

- `domain/Stock.kt` : unités, niveau (épuisé à 0, faible au seuil ou dessous, jamais faible avec un seuil à 0), quantité = somme des mouvements, compteurs, filtres, formulaire et ses erreurs.
- `data/StockRows.kt` : lecture des catégories, produits et mouvements ; écritures par RPC, quantités envoyées en texte ; une modification n'envoie que les champs changés.
- Lecture avec le reste de la villa (`Kind.STOCK_*`), cache Room inchangé.
- Écrans : liste Stocks (quatre compteurs qui filtrent, recherche, catégories, statut avec icône et mot), fiche produit (derniers mouvements, archivage confirmé), formulaire (en ligne seulement).

## Vérifications

- `supabase test db` : 15 fichiers, 349 tests.
- `./gradlew testDebugUnitTest ktlintCheck lintDebug assembleDebug` : 256 tests JUnit.
- `connectedDebugAndroidTest` sur l'émulateur, puis essai à la main : création en kilos avec décimales, filtre « Stock faible », recherche, archivage.
