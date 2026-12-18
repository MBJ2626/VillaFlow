# Maquettes — phase 0

Maquettes haute fidélité acceptées par Benja le 16/12/2026 (« acceptables pour le moment »). Elles fusionnent la maquette initiale de Benja (style) et le cahier v1.2 (règles). Référence fonctionnelle : [PRODUCT_SPEC §5–6](../PRODUCT_SPEC.md).

![Planche](planche.png)

| # | Écran | Fichier |
|---|---|---|
| 0 | Connexion | [00-connexion.png](00-connexion.png) |
| 1 | Accueil | [01-accueil.png](01-accueil.png) |
| 2 | Dépenses | [02-depenses.png](02-depenses.png) |
| 3 | Caisse | [03-caisse.png](03-caisse.png) |
| 4 | Avances | [04-avances.png](04-avances.png) |
| 5 | Historique | [05-historique.png](05-historique.png) |
| 6 | Formulaire dépense | [06-form-depense.png](06-form-depense.png) |
| 7 | Formulaire mouvement de caisse | [07-form-caisse.png](07-form-caisse.png) |
| 8 | Formulaire remboursement | [08-form-remboursement.png](08-form-remboursement.png) |
| 9 | Rapports et exports | [09-rapports.png](09-rapports.png) |

## Repères de design

| Élément | Valeur |
|---|---|
| Couleurs de marque | Bleu marine `#0E2A6B`, bleu action `#1453D6`, fond `#F6F8FC` |
| Source **Caisse** | Vert `#16A34A`, icône portefeuille |
| Source **Perso gérant** | Orange `#EA7A12`, icône personne |
| Source **Proprio direct** | Violet `#7C3AED`, icône banque |
| Alerte (caisse faible) | Ambre `#B45309` sur `#FFF6E0` |
| Police | Inter (maquettes) → Roboto / police système Material 3 dans l'app |
| Montants | `1 250,500 DT`, 3 décimales |

Une source n'est jamais signalée par la couleur seule : toujours couleur + icône + libellé.

## Écarts assumés par rapport à la maquette initiale

- **3 sources** au lieu de 2 (ajout de « Proprio direct »).
- Pas de bouton « Enregistrer une avance » : une avance naît d'une dépense « Perso gérant ». L'écran Avances mène à « Rembourser ».
- Connexion par **login + mot de passe**, sans création de compte libre (décision du 16/12/2026). La maquette 00 montre encore l'email et le code.
- 5e onglet **Historique** (cahier §6) au lieu de « Plus » ; Rapports et notifications dans l'en-tête de l'Accueil.
- Depuis le 18/12/2026 (module Stocks), le 5e onglet est **Stocks** ; l'historique s'ouvre depuis Paramètres et l'Accueil. Les maquettes ne sont pas redessinées.
- L'écran Paramètres de la maquette initiale (`reference/`) reste la référence pour la phase 2.

## Fichiers

- `reference/maquette-initiale-benja.png` : maquette d'origine.
- `source/mockups.html` : source des maquettes ; `node docs/mockups/source/render.js` régénère les PNG (Playwright requis).
- Les données affichées (Karim, Villa Les Oliviers, montants) sont fictives.
