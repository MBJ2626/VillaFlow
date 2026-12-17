# Affichage des montants en TND ou en EUR

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant le code.

**But :** chaque utilisateur choisit de voir les montants en dinars ou en euros. La comptabilité reste en dinars.

**Demande :** Benja, 17/12/2026. Option B (cours figé à la date de l'opération), avec la mention du cours et les exports dans la devise choisie. La saisie en euros n'est pas retenue.

## Approches étudiées

| Quel cours pour une vieille opération | Pour | Contre |
|---|---|---|
| A. Cours du jour partout | Simple | Une dépense de mars change de montant en euros chaque jour |
| **B. Cours figé avec l'opération (retenue par Benja)** | L'historique ne bouge plus | Un cours à enregistrer sur chaque opération |

| Source du cours | Pour | Contre |
|---|---|---|
| **Frankfurter, fournisseur `BCT` (retenue)** | Cours interbancaire de la Banque centrale de Tunisie ; gratuit, sans clé ; historique depuis 2004 | Un à deux jours ouvrés de retard, rien le week-end |
| Frankfurter, moyenne de plusieurs sources | Un cours chaque jour | Pas un cours officiel ; écart d'environ 0,7 % avec la BCT |
| open.er-api.com | Un cours chaque jour | Pas d'historique gratuit, mention obligatoire |
| Page web de la BCT | La source elle-même | Pas de service automatique : lecture d'une page HTML |

| Qui récupère le cours | Pour | Contre |
|---|---|---|
| **`pg_cron` et `pg_net` (retenue)** | Déjà en place, rien à déployer, testable en pgTAP | Réponse asynchrone : une tâche demande, une autre range |
| Edge Function planifiée | Habituel | Un déploiement de plus pour lire un nombre |
| Le téléphone | Rien côté serveur | Deux téléphones, deux cours possibles |

## Décisions

| # | Décision | Raison |
|---|---|---|
| 1 | Le cours figé est le dernier publié à la date de l'opération. Il ne change que si la date de l'opération change | « Cours à sa date » |
| 2 | Une opération plus ancienne que le premier cours connu prend ce premier cours | Mieux qu'un montant vide |
| 3 | Un mouvement de caisse prend le cours de sa dépense ou de son remboursement ; une contre-écriture, celui du mouvement qu'elle annule | Les deux s'annulent aussi en euros |
| 4 | Un total de période additionne les montants convertis, arrondis au centime | Le total égale la somme des lignes affichées |
| 5 | Caisse, reste dû, avancé et remboursé de l'écran Avances : cours du jour. Solde après un mouvement, début et fin d'un rapport : cours du dernier mouvement compté, sauf si le rapport va jusqu'à aujourd'hui (cours du jour) | Un solde passé ne bouge plus non plus |
| 6 | Les pourcentages restent calculés en dinars | Ils décrivent la comptabilité |
| 7 | Les formulaires et le seuil de caisse restent en dinars | Pas de saisie en euros |
| 8 | Les notifications restent en dinars | Écrites par la base, pour les deux membres |
| 9 | Le choix est gardé sur le téléphone, par compte | Marche hors ligne |
| 10 | Sans aucun cours connu, l'app affiche des dinars et le dit dans les paramètres | Jamais de montant faux |

## Points à risque couverts par un test

1. Enregistrer le cours ne change ni `version`, ni `updated_at`, ni l'historique.
2. Un nouveau cours ne modifie aucune opération déjà convertie.
3. Une réponse illisible, d'une autre devise ou hors de toute vraisemblance est ignorée.
4. Une panne de la source ne bloque jamais une opération.
5. Les lignes gardées par la version précédente de l'app, sans cours, s'affichent.

## Tâches

- [x] **1. Base** : migration `exchange_rates`, pgTAP `12_exchange_rates`, cours du seed
- [x] **2. Domaine** : `Money`, `ExchangeRate`, totaux du tableau de bord, de la caisse et des rapports ; JUnit
- [x] **3. Données** : lecture du dernier cours et des cours figés, choix gardé par compte
- [x] **4. Écrans** : réglage, affichage, mention du cours
- [x] **5. Exports** : CSV et PDF dans la devise choisie
- [x] **6. Vérification** : parcours sur émulateur, clair, sombre, gros texte
- [ ] **7. Documentation, PR**, puis migration en ligne avec l'accord de Benja
