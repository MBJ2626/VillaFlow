# Module Stocks, lot 5 : liste d'achats

Plan validé par Benja le 18/12/2026 (« oui commence »).

## Ce que fait le lot

- Stocks : bouton « Liste d'achats (n) » au-dessus de « Enregistrer un achat ».
- Fiche produit : « Ajouter à la liste d'achats », avec la quantité qui ramène au stock cible ; « Sur la liste d'achats » une fois ajouté.
- Liste : « À acheter », puis « Dans le panier » (cochés), puis « À réapprovisionner » (épuisés, faibles ou sous la cible, pas encore listés ; « Ajouter », « Tout ajouter »).
- Ajout manuel : un produit du stock trouvé en tapant, ou un article libre ; quantité et « Urgent » facultatifs.
- Cocher ne change pas le stock. « Enregistrer l'achat » ouvre une nouvelle dépense avec les produits cochés et leurs quantités ; à l'enregistrement, les lignes passent à « reçu » et les articles libres quittent la liste.
- Retirer une ligne la garde dans l'historique (« Sami a retiré de la liste d'achats : Chlore »).
- Ajouter marche hors ligne ; cocher, modifier et retirer demandent le réseau (verrou optimiste).

## Fichiers

- Base : `supabase/migrations/20261222090600_rpc_shopping_list.sql`, `supabase/tests/18_shopping_list.test.sql`.
- App : `domain/Shopping.kt`, `ui/stocks/ShoppingListScreen.kt`, `ui/stocks/ShoppingListViewModel.kt`, lecture dans `data/StockRows.kt`, `VillaReader`, `RoomVillaStore` ; file d'attente `NewOperation.OfShoppingItem` ; `PurchaseLine.shoppingItemId` et `ExpenseForm.settles` ; historique (`HistoryEntry.OfShopping`).
- Tests : `ShoppingTest`, `ShoppingListViewModelTest`, cas « panier » dans `ExpenseViewModelsTest`.

## Critère de sortie

Une liste partagée où l'on ajoute, coche et retire ; un achat enregistré depuis le panier fait entrer les produits en stock et règle les lignes, sans double comptage.
