# VillaFlow — Feuille de route

> Extrait du cahier des charges v1.2 ([source](VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md)). En cas de divergence, **le cahier v1.2 fait foi** jusqu'à ce qu'une décision documentée le modifie.

## Avancement

| Phase | Statut | Notes |
|---|---|---|
| 0 — Cadrage final | ✅ Terminée (à la fusion de la PR 1) | Dépôt et docs initialisés, cahier v1.2 validé et maquettes acceptées (16/12/2026) |
| 1 — Socle backend | ✅ Terminée (PR 2) | Critère de sortie atteint et migrations appliquées sur `villaflow-dev` (16/12/2026). Pas de projet `prod` séparé : `villaflow-dev` porte les données réelles (décision du 17/12/2026) |
| 2 — Socle Android | ✅ Terminée (PR 4) | Critère de sortie atteint : parcours vérifié par Benja sur téléphones avec `villaflow-dev` (16/12/2026) |
| 3 — Dépenses et justificatifs | ✅ Terminée (PR 6) | Critère de sortie atteint : saisie avec photo et liste commune vérifiées par Benja sur deux téléphones avec `villaflow-dev` (16/12/2026) |
| 4 — Caisse, avances, remboursements | ✅ Terminée (PR 7) | Critère de sortie atteint : sur 50 opérations mixtes, solde 1 801,061 et reste dû 275,517 identiques dans l'app, en base et à la main. Essai validé par Benja avec `villaflow-dev` (16/12/2026) |
| 5 — Dashboard, temps réel, hors ligne | ✅ Terminée (PR 8) | Critère de sortie atteint sur émulateur avec la base locale : une dépense saisie en mode avion arrive une seule fois chez l'autre membre, 0,2 à 0,5 s après le retour du réseau (16/12/2026). Migration appliquée sur `villaflow-dev`, essai sur deux téléphones validé par Benja |
| 6 — Notifications, rapports | ✅ Terminée (PR 9) | Chaque événement du §5.9 notifie le bon membre (pgTAP). Migrations et fonction `push` sur `villaflow-dev`, essai validé par Benja (17/12/2026) |
| Évolution : montants en dinars ou en euros | ✅ Terminée (PR 10) | Validée par Benja le 17/12/2026. Demande de Benja du 17/12/2026, avant la phase 7. Migration appliquée sur `villaflow-dev` avec son accord le 17/12/2026, 250 cours reçus, aucune opération sans cours |
| 7 — Qualité et pilote | 🟡 En cours (PR 11) | Fait : clé de signature, mise à jour depuis l'app, scénarios automatisés, attaque de l'API, sauvegarde et restauration en local, guides ([pilot](pilot/README.md)). App 0.7.0 installée sur les deux téléphones. Le 17/12/2026, avec l'accord de Benja : données d'essai sauvegardées puis effacées de `villaflow-dev`, qui devient la base réelle, et version 0.7.1 publiée. Reste avec Benja : mise à jour depuis l'app sur les deux téléphones, deux semaines de pilote |
| Évolution : module Stocks | ✅ En service depuis la version 0.8.0 (18/12/2026) | Demande de Benja du 18/12/2026, décisions validées le jour même ([audit et décisions](PRODUCT_SPEC.md#module-stocks-demande-de-benja-du-18122026)). Lot 1 : tables, accès et historique en local, onglet Stocks, historique dans Paramètres. Lot 2 : inventaire (compteurs qui filtrent, recherche, catégories, fiche produit, création, modification, archivage). Lot 3 : entrées, sorties et ajustements (aussi hors ligne), chronologie d'un produit, annulation par mouvement inverse, stock dans l'historique général. Lot 4 : achats liés aux dépenses (« Enregistrer un achat » depuis Stocks ou produits reçus dans une nouvelle dépense, « Ajouter les produits au stock » depuis une dépense existante, aussi hors ligne, un ticket = une dépense et une entrée par produit). Lot 5 : liste d'achats partagée (produits du stock ou articles libres, quantité et urgence facultatives, ajout aussi hors ligne, propositions de réapprovisionnement jusqu'au stock cible, panier coché sans effet sur le stock, « Enregistrer l'achat » ouvre la dépense pré-remplie qui règle les lignes, retrait gardé dans l'historique). Lot 6 : alerte « Stock faible » / « Produit épuisé » aux deux membres une fois par passage (réglable dans les préférences, le toucher ouvre le produit), pastille sur l'onglet Stocks avec le nombre de produits faibles ou épuisés, carte Stocks dans Rapports (produits suivis, faibles, épuisés, entrées et sorties de la période, achats de stock et leur montant, les plus consommés), test de concurrence `stock-concurrency.sh` et attaque de l'API étendue au stock. Correction du 19/12/2026 (audit) : annuler un achat retire ses produits du stock, migration `20261224090000_void_purchase_stock.sql`, à appliquer sur `villaflow-dev` avec l'accord de Benja et une sauvegarde juste avant |
| Audit du 19/12/2026 | 🟡 Corrections en cours | Choix de Benja et suite : [décisions de l'audit](PRODUCT_SPEC.md#décisions-de-laudit-du-19122026). Fait : test pgTAP qui échouait entre 23 h et minuit UTC, ktlint qui ne vérifiait aucun fichier Kotlin, annulation d'un achat de stock. « Préparer la villa » attend la fin des corrections |
| Évolution : identité visuelle D et Accueil par rôle | 🟡 À tester par Benja sur l'émulateur | Demande de Benja du 20/12/2026 : direction D « Bleu Sidi Bou Saïd » sur toute l'app ([DESIGN.md](DESIGN.md)), Accueil « Aujourd'hui » pour le gérant et « Propriétaire » pour le propriétaire, thème Clair / Sombre / Automatique dans Paramètres. Ajout du check-out facultatif dans Préparer la villa (migration `20261226090000_prep_checkout.sql`, à appliquer en ligne avant d'installer l'APK). Pas de version publiée avant le feu vert de Benja |
| Évolution : Préparer la villa | ✅ En service depuis la version 0.9.0 (19/12/2026) | Demande de Benja du 18/12/2026, décisions prises le jour même ([PREPARATION.md](PREPARATION.md)). Lot 1 : tables, accès, RPC, historique, notifications `prep_ready` et `prep_flagged`, liste par défaut de 29 tâches, tests pgTAP. Lot 2 : écrans Android, carte Accueil, temps réel, Historique, essai sur émulateur (captures dans `docs/captures-prep/`). Lot 3 : liste de la villa dans Paramètres, niveau du produit et « Ajouter aux achats » sur une tâche. Lot 4 : photos facultatives sur une tâche. Choix 3B de l'audit (19/12/2026) : les deux comptes cochent, signalent, ajoutent des photos, clôturent et rouvrent. Migrations `20261225090000` à `20261225091000` appliquées sur `villaflow-dev` le 19/12/2026 avec l'accord de Benja, après une sauvegarde ; 0.9.0 publiée sans être obligatoire |
| Roadmap P1 : gestion quotidienne | ✅ En service (0.10.0) | Demande de Benja du 19/12/2026, choix « 1A 2A 3A 4A 5A » ([décisions](PRODUCT_SPEC.md#décisions-de-la-roadmap-p1--p2-du-19122026)). Étape 1, carte Stocks sur l'Accueil : la carte « à racheter » du nouvel Accueil ouvre Stocks filtré sur les produits faibles ou épuisés (les deux compteurs restent allumés), aucune migration. Étape 2, lisibilité du dashboard : au-dessus des montants de l'Accueil, une ligne dit quand ils comptent des opérations pas encore envoyées, ou, sans serveur, l'heure de la dernière lecture ; elle disparaît une fois tout envoyé (chargement et erreur déjà gérés par l'écran commun), aucune migration. Étape 3, inventaire rapide : depuis Stocks, on tape les quantités comptées (prévu, compté, écart, filtre par catégorie), on vérifie le récapitulatif puis on enregistre ; le comptage part dans la file hors ligne et fait foi à l'envoi, une seule notification de synthèse (migration `20261227090000_stock_count`, test `24_stock_count`). Étape 4, « Correction traitée » : un point à traiter se marque traité au lieu d'être effacé, par l'un ou l'autre compte, aussi après la clôture ; tableau avec « À traiter » et « Traités », compteurs sur la carte Accueil (migration `20261228090000_prep_flag_resolved`, test `25_prep_flag_resolved`). En plus, demande de Benja du 01/01/2027 : ajouter, renommer ou supprimer une pièce dans la liste de préparation (migration `20261229090000_prep_checklist_zones`, test `26_prep_checklist_zones`). P1 en service depuis la 0.10.0 (01/01/2027, mise à jour obligatoire, accord de Benja), après sauvegarde de `villaflow-dev` et application des 4 migrations `20261226090000_prep_checkout`, `20261227090000_stock_count`, `20261228090000_prep_flag_resolved`, `20261229090000_prep_checklist_zones` |

### Phase 0 — check-list de sortie

- [x] Cahier v1.2 validé par Benja (16/12/2026)
- [x] Maquettes des 5 onglets + 3 formulaires déposées dans `docs/mockups/` (acceptées le 16/12/2026)
- [x] Dépôt GitHub créé, structure `/android`, `/supabase`, `/docs`
- [x] Cahier découpé en `PRODUCT_SPEC.md`, `DATABASE.md`, `SECURITY.md`, `ROADMAP.md`, `TEST_PLAN.md` (+ `ARCHITECTURE.md`)
- [x] `CLAUDE.md` pour les sessions Claude Code
- [x] Aucune question ouverte sur les règles §4 (cahier v1.2 validé)

Mettre à jour ce tableau à la fin de chaque phase.

## 10. Feuille de route détaillée

Estimations en **jours de développement effectif** pour un développeur assisté par Claude Code. Total MVP : **34 à 41 jours**.

### Phase 0 — Cadrage final (2 j)

| Tâche | Livrable |
|---|---|
| Valider ce cahier v1.2 | Cahier signé |
| Maquettes basse fidélité des 5 onglets + 3 formulaires | Maquettes (Figma ou papier photographié) |
| Créer le dépôt GitHub, la structure `/android`, `/supabase`, `/docs` | Dépôt initialisé |
| Découper ce cahier en `PRODUCT_SPEC.md`, `DATABASE.md`, `SECURITY.md`, `ROADMAP.md`, `TEST_PLAN.md` | Docs dans le dépôt |

**Critère de sortie :** maquettes validées, dépôt prêt, aucune question ouverte sur les règles §4.

### Phase 1 — Socle backend (5 à 6 j)

| Tâche | Détail |
|---|---|
| Projets Supabase dev/prod | Variables d'environnement documentées |
| Migrations | Toutes les tables §7, contraintes, index, vues |
| RLS + Storage | Politiques par appartenance, bucket privé |
| Fonctions RPC | Les 10 fonctions §7 avec idempotence et verrou par villa |
| Triggers d'historique | `activity_logs` alimenté automatiquement |
| Données de test | Script seed : 1 villa, 2 membres, catégories, 30 opérations |
| Tests pgTAP | Scénarios 1 à 13 du §11 côté base |

**Critère de sortie :** tous les tests pgTAP passent ; un utilisateur d'une autre villa ne voit rien ; aucune écriture directe possible dans les tables financières.

### Phase 2 — Socle Android (4 à 5 j)

| Tâche | Détail |
|---|---|
| Projet Android | Gradle Kotlin DSL, Compose, Hilt, Navigation Compose, thème Material 3, `strings.xml` fr, client supabase-kt |
| Auth | Écran login + mot de passe, persistance de session |
| Onboarding | Création de villa, solde initial de caisse, invitation du gérant, acceptation |
| Navigation | 5 onglets vides, paramètres, déconnexion |
| CI | Analyse + tests + build APK sur chaque push |

**Critère de sortie :** le propriétaire crée la villa et invite le gérant ; le gérant installe l'APK, se connecte et voit la même villa.

### Phase 3 — Dépenses et justificatifs (5 à 6 j)

| Tâche | Détail |
|---|---|
| Formulaire dépense | Champs §5.2, 3 sources, suggestions, solde de caisse affiché |
| Liste des dépenses | Groupée par jour, filtres catégorie / source / période, recherche |
| Détail | Toutes les infos, justificatifs, commentaires, historique de l'opération |
| Justificatifs | Prise de photo, galerie, PDF, compression, upload en arrière-plan, visionneuse |
| Modification / annulation | Règles §4.5, gestion du conflit de version |
| Catégories | Écran de gestion selon le réglage |

**Critère de sortie :** saisie d'une dépense avec photo en moins d'une minute sur un vrai téléphone ; les deux utilisateurs voient la même liste.

### Phase 4 — Caisse, avances, remboursements (5 à 6 j)

| Tâche | Détail |
|---|---|
| Écran Caisse | Solde, totaux, historique avec solde courant, actions |
| Refus solde négatif | Message + proposition de basculer en avance perso |
| Écran Avances | Totaux, liste avec statut, reste dû |
| Formulaire remboursement | Montant, source, affectation automatique modifiable |
| Annulations | Mouvements et remboursements, contre-écritures visibles |
| Tests unitaires Kotlin | Calculs de soldes et d'affectation côté app (JUnit) |

**Critère de sortie :** sur un jeu de 50 opérations mixtes, solde de caisse et reste dû identiques entre l'app, la base et un calcul manuel.

### Phase 5 — Tableau de bord, temps réel, hors ligne (5 à 6 j)

| Tâche | Détail |
|---|---|
| Accueil | Indicateurs §5.1, graphique par catégorie, dernières opérations |
| Realtime | Abonnements supabase-kt, rafraîchissement des Flow, reconnexion |
| Cache Room | Lecture hors ligne des données récentes |
| File de création | Table Room + WorkManager, `client_op_id`, statuts pending / synced / error, envoi ordonné |
| Écran « À corriger » | Opérations refusées, raison, action proposée |
| Indicateur de sync | Barre d'état discrète |
| Historique | Journal commun, filtres, rendu neutre |

**Critère de sortie :** une dépense saisie en mode avion apparaît chez l'autre utilisateur une seule fois après reconnexion, en moins de 5 s.

### Phase 6 — Notifications, commentaires, rapports (4 à 5 j)

| Tâche | Détail |
|---|---|
| FCM | Projet Firebase, `FirebaseMessagingService`, permission `POST_NOTIFICATIONS` (Android 13+), Edge Function d'envoi |
| Centre de notifications | Liste, non lus, préférences par type |
| Commentaires | Fil par opération, notification à l'autre membre |
| Rapports | Écran filtres + totaux |
| Exports | CSV (Excel FR) et PDF mensuel, partage Android |
| Rappel mensuel | Le 1er du mois à 9 h (Tunis) |

**Critère de sortie :** chaque événement du §5.9 déclenche la bonne notification chez le bon destinataire ; l'export CSV s'ouvre correctement dans Excel.

### Phase 7 — Qualité et pilote (4 à 5 j)

| Tâche | Détail |
|---|---|
| Tests d'intégration | Parcours critiques automatisés (tests UI Compose) sur émulateur |
| Tests réels | 2 téléphones Android (un récent, un d'entrée de gamme), réseau 3G / coupures |
| Sécurité | Revue RLS, tentative d'accès inter-villas, membre retiré |
| Sauvegarde | Sauvegarde du projet en ligne, restauration testée dans un projet vide |
| Publication | APK signé, remis directement au propriétaire et au gérant, puis mises à jour depuis l'app. Google Play reporté (décision de Benja, 17/12/2026) |
| Pilote | 2 semaines d'usage réel, journal des retours |

**Critère de sortie :** les 18 scénarios du §11 passent, aucun bug bloquant, pilote lancé.

### Récapitulatif

| Phase | Durée | Cumul |
|---|---:|---:|
| 0 — Cadrage final | 2 j | 2 j |
| 1 — Socle backend | 5–6 j | 7–8 j |
| 2 — Socle Android | 4–5 j | 11–13 j |
| 3 — Dépenses et justificatifs | 5–6 j | 16–19 j |
| 4 — Caisse, avances, remboursements | 5–6 j | 21–25 j |
| 5 — Dashboard, temps réel, hors ligne | 5–6 j | 26–31 j |
| 6 — Notifications, rapports | 4–5 j | 30–36 j |
| 7 — Qualité et pilote | 4–5 j | **34–41 j** |

Prévoir **+20 %** de marge si le développement se fait à temps partiel. Points de risque : hors ligne (phase 5) et rendu PDF (phase 6).
