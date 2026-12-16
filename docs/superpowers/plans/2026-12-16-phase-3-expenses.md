# Phase 3 : dépenses et justificatifs

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant le code.

**But :** saisir une dépense avec photo en moins d'une minute sur un vrai téléphone, et que les deux membres voient la même liste.

**Architecture :** les couches de la phase 2 (`ui` → `domain` → `data`). Les dépenses passent par les RPC existantes ; catégories, justificatifs et commentaires s'écrivent directement sous RLS. Un justificatif est copié dans le stockage privé de l'app, puis envoyé par WorkManager après l'enregistrement de la dépense.

**Référence :** [cahier v1.2](../../VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md), §4.1, §4.5, §5.2 à §5.4, §5.10 ; maquettes `02-depenses.png` et `06-form-depense.png`.

## Approches étudiées

| Approche pour les justificatifs | Pour | Contre |
|---|---|---|
| **Dépense d'abord, fichiers ensuite par WorkManager (retenue)** | La saisie n'attend pas l'envoi ; reprise après coupure ou fermeture de l'app (§5.4) | Un reçu peut manquer quelques instants chez l'autre membre |
| Envoi avant l'enregistrement | Reçu toujours présent | Saisie bloquée par un réseau lent, fichiers orphelins si on abandonne |
| File Room complète | Sert aussi hors ligne | C'est la phase 5 |

## Contraintes globales

- **Aucune migration** : les tables, les RPC et le bucket de la phase 1 suffisent. Rien à appliquer sur `villaflow-dev`.
- Montants en `BigDecimal`, textes dans `strings.xml`, mises en page `start` / `end`, thèmes clair et sombre.
- Une source est toujours montrée par couleur + icône + libellé. Aucun élément de validation ou de surveillance.
- Photos : côté long 2 000 px au plus, JPEG 80 %. PDF : 10 Mo au plus. HEIC converti en JPEG. Liens signés d'une heure.

## Décisions

| # | Décision | Raison |
|---|---|---|
| 1 | Un `client_op_id` par formulaire. Si le serveur renvoie une dépense différente de la saisie, l'app la corrige avec `update_expense` | Après une réponse perdue, changer le montant puis renvoyer ne crée ni doublon ni perte de la correction |
| 2 | L'identifiant du justificatif est choisi sur le téléphone et nomme le fichier | Un renvoi retrouve le fichier et la ligne déjà créés |
| 3 | Appareil photo du système, sans permission `CAMERA` | Moins de code et une demande de moins |
| 4 | Le brouillon survit à la fermeture de l'app par Android | L'appareil photo fait souvent tuer l'app sur un téléphone d'entrée de gamme |
| 5 | Conflit de version : le formulaire se recharge avec la version du serveur et le dit | §4.5 : ne jamais écraser |
| 6 | Caisse insuffisante : proposition de passer en « Perso gérant », avant ou après l'envoi | §4.2 |
| 7 | Icône d'une catégorie : colonne `icon`, sinon déduite du nom d'origine | Les 11 catégories initiales n'ont pas d'icône en base |
| 8 | Liste chargée par mois ou en entier, filtrée sur le téléphone ; mise à jour au retour sur l'écran et en tirant | Le temps réel arrive en phase 5 |
| 9 | Commentaires : lire et ajouter. Correction sous 15 min et notifications en phase 6 | Découpage de la feuille de route |
| 10 | Saisie en ligne seulement. La mention « Hors ligne » de la maquette est retirée | La file d'attente arrive en phase 5 |

## Points à risque couverts par un test

1. Réponse perdue puis saisie modifiée : une seule dépense, avec les dernières valeurs.
2. Photo en mode portrait, très grande ou illisible : redressée, réduite, ou refusée avec un message.
3. Envoi de justificatif rejoué : un seul fichier, une seule ligne.
4. Modification d'une dépense changée entre-temps par l'autre membre : rien n'est écrasé.
5. Plus de 1 000 dépenses : la liste « Toutes les dates » est complète.

## Tâches

- [x] **1. Domaine** : `Expenses.kt` (modèles, filtres, regroupement par jour, total), `ExpenseForm.kt` (contrôles, différences) ; tests JUnit
- [x] **2. Données** : `SupabaseExpenseRepository`, `SupabaseCategoryRepository` ; tests JUnit avec réponses simulées
- [x] **3. Justificatifs** : `ReceiptFiles` (copie, compression), `ReceiptUploadWorker` ; tests JUnit et test sur émulateur
- [x] **4. Formulaire** : ViewModel testé, écran, sources, suggestions, reçus
- [x] **5. Liste** : ViewModel testé, recherche, filtres, total, bouton « Dépense » aussi sur l'Accueil
- [x] **6. Détail** : informations, justificatifs, visionneuse, commentaires, historique, modification, annulation
- [x] **7. Catégories** : ajout, renommage, ordre, désactivation, réglage du propriétaire
- [ ] **8. Parcours** : test sur émulateur à deux comptes, saisie avec photo chronométrée, captures claires et sombres. Fait sur émulateur ; le chronométrage reste à faire sur un vrai téléphone
- [x] **9. Docs et PR** : `ROADMAP`, `ARCHITECTURE`, `TEST_PLAN`, `android/README.md`, PR vers `main`
