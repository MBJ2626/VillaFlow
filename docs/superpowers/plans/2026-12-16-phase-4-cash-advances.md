# Phase 4 : caisse, avances, remboursements

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant le code.

**But :** sur 50 opérations mixtes, le solde de caisse et le reste dû sont identiques dans l'app, dans la base et dans un calcul fait à la main.

**Architecture :** les couches existantes (`ui` → `domain` → `data`). Toutes les écritures passent par les RPC de la phase 1. L'app lit les mouvements, les avances et les affectations, puis calcule soldes et restes dus dans `domain`, en `BigDecimal`.

**Référence :** [cahier v1.2](../../VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md), §4.2 à §4.5, §5.4 à §5.6 ; maquettes `03-caisse.png`, `04-avances.png`, `07-form-caisse.png`, `08-form-remboursement.png`.

## Approches étudiées

| Approche pour les soldes affichés | Pour | Contre |
|---|---|---|
| **L'app calcule à partir des écritures (retenue)** | Le solde en tête et le solde courant de chaque ligne viennent des mêmes données ; prêt pour le hors ligne (phase 5) ; calcul testable en JUnit | Toutes les écritures de la villa sont lues, par pages de 1 000 |
| L'app affiche les vues SQL | Moins de code | Pas de solde courant par ligne ; l'en-tête et la liste peuvent se contredire entre deux lectures |
| Nouvelle vue SQL avec solde courant | Calcul unique | Une migration en ligne, et le hors ligne devrait tout recalculer quand même |

## Contraintes globales

- **Aucune migration** : rien à appliquer sur `villaflow-dev`.
- Montants en `BigDecimal`, textes dans `strings.xml`, mises en page `start` / `end`, thèmes clair et sombre.
- Un remboursement n'est jamais présenté comme une dépense. Aucun élément de validation ou de surveillance.

## Décisions

| # | Décision | Raison |
|---|---|---|
| 1 | Solde courant dans l'ordre date, puis heure de saisie. Les mouvements annulés restent visibles, barrés, sans solde | §4.5 ; l'ordre d'affichage est celui du calcul |
| 2 | Le filtre par mois change les totaux Entrées / Sorties et la liste, jamais le solde actuel | §5.5 |
| 3 | Affectation automatique des plus anciennes aux plus récentes. Dès qu'une part est changée à la main, l'app ne la recalcule plus, sauf avec « Auto » | §4.4 |
| 4 | « Proprio direct » présélectionné quand la caisse ne couvre pas le montant proposé, et l'app le dit | Maquette 08 |
| 5 | Montant d'un mouvement ou d'un remboursement non modifiable : date, note et mode de paiement seulement | Décision de la phase 1 |
| 6 | Réponse perdue puis saisie modifiée : date et note sont corrigées. Si le montant, le sens, la source ou l'affectation diffère, l'app signale que le premier envoi est enregistré | Le serveur n'accepte pas de corriger un montant ; créer un second mouvement fausserait la caisse |
| 7 | Les trois détails (dépense, mouvement, remboursement) partagent justificatifs, commentaires et historique | §5.4 et §5.10 portent sur toute opération |
| 8 | Toucher une ligne générée ouvre la dépense ou le remboursement d'origine | Elle ne se modifie que là |

## Points à risque couverts par un test

1. Mouvement antidaté : le solde courant se recalcule, le solde actuel reste juste.
2. Annulation d'un approvisionnement déjà dépensé : refus avec un message clair.
3. Réponse perdue puis montant modifié : aucune seconde écriture.
4. Avance remboursée entre-temps par l'autre membre : refus, et restes dus relus.
5. Envoi de reçu commencé avec la version précédente de l'app : il aboutit après la mise à jour.

## Tâches

- [ ] **1. Domaine** : `Cash.kt`, `Advances.kt`, `CashForm.kt`, `ReimbursementForm.kt` ; tests JUnit
- [ ] **2. Données** : `SupabaseCashRepository`, `SupabaseAdvanceRepository`, justificatifs, commentaires et historique communs ; tests JUnit avec réponses simulées
- [ ] **3. Caisse** : liste, formulaire, détail, annulation ; ViewModels testés
- [ ] **4. Avances** : liste à trois onglets, formulaire de remboursement, détail, annulation ; ViewModels testés
- [ ] **5. Critère de sortie** : 50 opérations dans le seed, calcul manuel, test pgTAP et test sur émulateur sur les mêmes données
- [ ] **6. Parcours** : test sur émulateur à deux comptes, captures claires et sombres
- [ ] **7. Docs et PR** : `ROADMAP`, `DATABASE`, `TEST_PLAN`, `android/README.md`, PR vers `main`, APK de test
