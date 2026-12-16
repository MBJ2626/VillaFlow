# Phase 6 : notifications, commentaires, rapports

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant le code.

**But :** chaque événement du §5.9 déclenche la bonne notification chez le bon destinataire, et l'export CSV s'ouvre correctement dans Excel.

**Architecture :** des triggers Postgres écrivent dans `notifications`. Chaque ligne part vers le téléphone par une Edge Function et FCM. Les rapports et les exports sont calculés sur le téléphone, à partir de la copie locale de la phase 5.

**Référence :** [cahier v1.2](../../VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md), §5.9 à §5.11 ; maquettes `01-accueil.png` (cloche, lien « Rapports ») et `09-rapports.png`.

## Approches étudiées

| Qui décide des notifications | Pour | Contre |
|---|---|---|
| **Triggers Postgres (retenue)** | Même transaction que l'opération ; rien à ajouter aux RPC ; testable en pgTAP ; marche aussi pour une saisie hors ligne envoyée plus tard | Textes en français dans la base |
| Edge Function qui lit chaque opération | Textes hors de la base | Destinataires et préférences testés loin des règles ; perdues si la fonction tombe |

| Comment la base appelle l'Edge Function | Pour | Contre |
|---|---|---|
| **`pg_net` avec le seul identifiant de la notification (retenue)** | Aucun secret à partager : la fonction prend une notification une seule fois, un appel inconnu ne fait rien | Adresse de la fonction à enregistrer sur chaque projet |
| Webhook créé dans le tableau de bord, avec la clé de service | Suit la documentation de Supabase | Réglage manuel hors du dépôt, clé de service copiée dans la base |

| Rappel mensuel | Pour | Contre |
|---|---|---|
| **`pg_cron` (retenue)** | Une ligne de SQL versionnée, même chemin que les autres notifications | Heure en UTC : la Tunisie est à UTC+1 toute l'année |
| Edge Function planifiée (cahier §8.2) | Conforme au texte | Passe aussi par `pg_cron`, avec un intermédiaire de plus |

## Décisions

| # | Décision | Raison |
|---|---|---|
| 1 | Une dépense « Perso gérant » saisie par le gérant donne une seule notification au propriétaire, « Nouvelle avance personnelle ». Si ce type est désactivé, elle redevient « Nouvelle dépense » | Deux alertes pour un seul geste |
| 2 | « Caisse sous le seuil » part aux deux, auteur compris, au moment où le solde franchit le seuil | Le §5.9 dit « les deux » ; c'est un état de la caisse, pas une action |
| 3 | Un type désactivé ne crée rien, ni sur l'écran du téléphone ni dans le centre | Un réglage, un effet |
| 4 | Une panne de l'envoi ne bloque jamais une opération. La notification reste dans le centre | Les finances d'abord |
| 5 | Modifier ou annuler ne notifie pas | Absent du §5.9 ; l'historique le montre |
| 6 | Le centre montre les 90 derniers jours et se lit hors ligne | Même chemin de lecture que le reste |
| 7 | Les exports portent sur la période et les filtres affichés | Ce qu'on voit est ce qu'on partage |
| 8 | Deux CSV : les opérations, et la caisse avec son solde courant | Additionner dépenses et remboursements dans une même colonne fausserait les totaux |
| 9 | Courbe des mois dessinée avec Canvas, sans Vico | Comme l'anneau de l'accueil |
| 10 | Sans `google-services.json`, l'app se construit et marche, sans notification sur l'écran du téléphone | CI et autres postes |

## Points à risque couverts par un test

1. Le membre retiré et l'autre villa ne reçoivent rien.
2. La même notification demandée deux fois à l'Edge Function ne part qu'une fois.
3. Renvoi d'une opération déjà connue (`client_op_id`) : aucune seconde notification.
4. Téléphone partagé : après un changement de compte, le jeton suit la personne connectée.
5. Texte commençant par `=` dans un intitulé : Excel l'affiche, sans l'exécuter.
6. Solde courant d'un rapport filtré : calculé sur toute la caisse.

## Tâches

- [x] **1. Base** : migration `notifications` (triggers, préférences, rappel mensuel, `register_device`, envoi), pgTAP `11_notifications`
- [x] **2. Edge Function `push`** : jeton OAuth Google, envoi FCM v1, jetons périmés supprimés, essai local avec un faux FCM
- [x] **3. Domaine** : `Notifications`, `Report`, `Csv` ; tests JUnit
- [x] **4. Données** : notifications et préférences, correction d'un commentaire, jeton FCM, service de réception
- [x] **5. Écrans** : cloche, centre, réglages par type, ouverture depuis une notification, correction d'un commentaire
- [x] **6. Rapports** : écran, CSV, PDF, partage
- [x] **7. Vérification** : parcours sur émulateur, clair, sombre, gros texte ; CSV ouvert dans un tableur
- [ ] **8. Documentation, PR, APK**
