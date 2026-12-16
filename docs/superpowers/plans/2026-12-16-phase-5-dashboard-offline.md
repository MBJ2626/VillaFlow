# Phase 5 : tableau de bord, temps réel, hors ligne

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant le code.

**But :** une dépense saisie en mode avion apparaît chez l'autre utilisateur une seule fois après reconnexion, en moins de 5 s.

**Architecture :** une copie locale de la villa (Room) devient la source de tous les écrans. Un synchroniseur envoie la file d'attente puis relit le serveur. Realtime ne transporte aucune donnée : il signale qu'il faut relire.

**Référence :** [cahier v1.2](../../VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md), §5.1, §5.7, §5.8 ; maquettes `01-accueil.png`, `02-depenses.png` (« En attente »), `05-historique.png`.

## Approches étudiées

| Approche | Pour | Contre |
|---|---|---|
| **Copie locale relue en entier à chaque signal (retenue)** | Un seul chemin de lecture, en ligne ou non ; tous les écrans montrent les mêmes chiffres ; aucun changement manqué | Toute la villa est relue à chaque changement (quelques centaines de lignes) ; l'historique, lui, est lu par ajouts |
| Appliquer chaque événement Realtime à la copie locale | Moins de données | Les événements perdus pendant une coupure faussent les soldes ; jointures à refaire dans l'app |
| Garder les lectures directes et un cache de secours | Moins de code changé | Deux chemins de lecture ; écrans qui se contredisent |

| Approche pour enregistrer | Pour | Contre |
|---|---|---|
| **Envoi direct, file d'attente si le réseau manque (retenue)** | Un refus en ligne s'affiche dans le formulaire, comme aujourd'hui | Deux issues possibles à gérer |
| Tout passe par la file | Un seul chemin | Un refus arrive après la fermeture du formulaire |

## Contraintes globales

- **Une migration** : les tables de la villa rejoignent la publication `supabase_realtime`. À appliquer sur `villaflow-dev` seulement avec l'accord de Benja. Sans elle, l'app marche, mais ne se met à jour qu'à l'ouverture d'un écran.
- Montants en `BigDecimal`, textes dans `strings.xml`, `start` / `end`, thèmes clair et sombre, texte à 200 %.
- Une opération n'est jamais montrée comme envoyée avant la réponse du serveur.
- Aucun élément de validation ou de surveillance. L'historique ne se filtre pas par personne.

## Décisions

| # | Décision | Raison |
|---|---|---|
| 1 | Les opérations en attente comptent dans les soldes, et l'écran le dit. Les opérations refusées ne comptent pas | Les billets sont déjà sortis de la caisse ; sinon on dépense deux fois la même somme |
| 2 | File envoyée dans l'ordre de saisie. Une coupure arrête l'envoi ; un refus passe à la suivante | §5.7 |
| 3 | Réseau absent, serveur en panne ou session à renouveler : on réessaie. Seul un refus du serveur mène à « À corriger » | Rien ne doit être refusé à cause du réseau |
| 4 | Une saisie refusée se corrige, se renvoie ou se supprime. Passage en « Perso gérant » en un geste si la caisse manque | §5.7 |
| 5 | Une avance en attente d'envoi n'est pas proposée au remboursement | Le serveur ne la connaît pas encore |
| 6 | Modifier et annuler demandent le réseau. Les boutons sont désactivés, avec l'explication | §5.7 |
| 7 | La déconnexion efface la copie locale, pas la file. Elle attend la personne qui a saisi | Données privées ; aucune saisie perdue |
| 8 | L'app s'ouvre sur la copie locale, même avec une session expirée hors ligne | §5.7 |
| 9 | Anneau de répartition dessiné avec Canvas. Vico attendra les rapports (phase 6) | Vingt lignes de dessin contre une dépendance |
| 10 | Dernières opérations triées par heure de saisie | Ce que l'autre vient d'ajouter arrive en tête |

## Points à risque couverts par un test

1. Réponse perdue après l'enregistrement : l'opération repart avec le même identifiant, une seule écriture.
2. Copie relue pendant qu'une opération est en file : elle n'apparaît jamais en double.
3. Démarrage hors ligne avec un jeton expiré : la villa s'affiche, rien n'est marqué comme refusé.
4. Autre compte connecté sur le même téléphone : la file de la première personne ne part pas.
5. Changement pendant une relecture : une seconde relecture suit.

## Tâches

- [x] **1. Base** : migration `realtime`, test pgTAP `10_realtime`
- [x] **2. Domaine** : `VillaData` (copie et opérations en attente réunies), `Dashboard`, `Journal`, `NewOperation`, `Creator` ; tests JUnit
- [x] **3. Données** : Room (`cached_row`, `queued_operation`), lecture complète, signaux Realtime, état du réseau, `OutboxWorker` ; tests JUnit et sur émulateur
- [x] **4. Synchroniseur** : envoi, relecture, reprise, état affiché ; `SessionStore` hors ligne ; tests JUnit
- [x] **5. Écrans existants** branchés sur la copie locale : dépenses, caisse, avances, détails, formulaires
- [x] **6. Nouveaux écrans** : Accueil, Historique, Synchronisation (« À corriger »), barre d'état
- [x] **7. Critère de sortie** : parcours en mode avion sur émulateur, second compte en Realtime, délai mesuré ; captures claires et sombres
- [x] **8. Docs et PR** : `ROADMAP`, `ARCHITECTURE`, `DATABASE`, `TEST_PLAN`, `android/README.md`, PR vers `main`, APK de test
