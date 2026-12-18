# Module Stocks, lot 3 : mouvements

Demande : « vas y » de Benja (18/12/2026), après validation du lot 2.

## Base
- `supabase/migrations/20261222090400_rpc_stock_movements.sql` : `record_stock_movement`, `reverse_stock_movement`.
- `supabase/tests/16_stock_movements.test.sql` : sens et motifs, stock jamais négatif, ajustement par quantité comptée, date future refusée, idempotence, annulation (une fois, jamais d'une annulation, jamais d'un mouvement de réception, produit archivé), aucune écriture d'argent.

## App
- Domaine : `StockMovementForm` (contrôles, aperçu « Après »), `NewOperation.OfStockMovement` (file hors ligne), mouvement local « En attente du réseau » compté dans la quantité.
- Fiche produit : boutons Entrée, Sortie, Ajuster ; « Voir tous les mouvements ».
- Chronologie d'un produit : un mouvement se touche pour l'annuler (motif obligatoire, en ligne).
- Historique général : les lignes de stock rejoignent celles de l'argent, mêmes filtres, au ton neutre.

## Critère de sortie
- `supabase test db` : 16 fichiers, 377 tests, tous passent.
- `./gradlew testDebugUnitTest ktlintCheck lintDebug assembleDebug` : passent (268 tests JUnit).
- Émulateur : sortie, entrée hors ligne puis envoi au retour du réseau, annulation, ajustement, historique.
