# Module Stocks, lot 4 : achats liés aux dépenses

Demande de Benja du 18/12/2026 (« commence le lot 4 »). Dans l'audit, ce travail portait le numéro 5 (« liaison financière ») ; la liste d'achats passe au lot suivant.

## Règles

- Un ticket de plusieurs produits = **une** dépense et une entrée de stock par produit suivi.
- L'argent ne vit que dans la dépense : les mouvements de stock n'ont pas de montant.
- Les trois sources de financement restent possibles (caisse, avance du gérant, paiement direct du propriétaire).
- Dépense et entrées sont créées d'un seul bloc ; renvoyer la même opération ne crée rien de plus.
- Une entrée de motif « achat » passe toujours par une réception, jamais par le formulaire d'entrée simple.

## Base

- Migration `20261222090500_rpc_stock_purchase.sql` : `create_stock_purchase`, `receive_stock_purchase`, `private.receive_lines`.
- Migration du lot 3 (pas encore appliquée ailleurs qu'en local) : motifs d'entrée `restock` et `return`.
- Tests : `supabase/tests/17_stock_purchase.test.sql`.

## App

- Formulaire de dépense : section « Produits reçus dans le stock » (nouvelle dépense seulement).
- Stocks : bouton « Enregistrer un achat » ; formulaire d'entrée : renvoi vers l'achat.
- Fiche dépense : « Produits reçus », bouton « Ajouter les produits au stock ».
- File hors ligne : `OfExpense` avec lignes, `OfStockReception` ; aperçu local immédiat.
- Historique : une ligne par réception (« Sami a reçu 2 produits »).

## Vérifications

`supabase test db`, `./gradlew testDebugUnitTest ktlintCheck lintDebug assembleDebug`, `connectedDebugAndroidTest`, essai sur l'émulateur (achat de deux produits payé par la caisse une seule fois, réception hors ligne sur une dépense existante puis envoi au retour du réseau).
