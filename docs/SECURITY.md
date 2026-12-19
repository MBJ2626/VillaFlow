# VillaFlow — Sécurité et permissions

> Extrait du cahier des charges v1.2 ([source](VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md)). En cas de divergence, **le cahier v1.2 fait foi** jusqu'à ce qu'une décision documentée le modifie.

## Matrice des permissions

| Action | Propriétaire | Gérant |
|---|:---:|:---:|
| Voir toutes les opérations et justificatifs | Oui | Oui |
| Ajouter une dépense | Oui | Oui |
| Modifier une opération (avec historique) | Oui | Oui |
| Annuler une opération (avec motif) | Oui | Oui |
| Ajouter un justificatif / commentaire | Oui | Oui |
| Enregistrer un mouvement de caisse | Oui | Oui |
| Enregistrer un remboursement | Oui | Oui |
| Consulter soldes, avances, rapports | Oui | Oui |
| Exporter PDF / CSV | Oui | Oui |
| Gérer les catégories | Oui | Si `manager_can_manage_categories` = vrai (défaut) |
| Paramètres de la villa (nom, seuil caisse faible, réglages) | Oui | Non |
| Inviter / retirer un membre | Oui | Non |
| Préparer la villa : démarrer, changer le check-in, ajouter une tâche, modifier la liste de la villa | Oui | Oui |
| Préparer la villa : cocher, marquer « à traiter », noter une tâche, clôturer, rouvrir | Non (lecture) | Oui |

Toutes les permissions sont appliquées **côté serveur** (RLS + fonctions RPC). L'interface ne fait que refléter ces droits.

## Membres

- Une villa a **un propriétaire** et, au MVP, **au plus un gérant actif** (contrainte en base, levable plus tard).
- Un membre retiré perd l'accès immédiatement (statut `removed`, sessions révoquées). Ses opérations passées restent visibles avec son nom.


## Mise en œuvre côté serveur


- RLS activée sur toutes les tables : `select` autorisé aux membres actifs de la villa ; `insert/update/delete` **refusés** sur les tables financières (écriture via RPC `security definer` uniquement).
- Storage : bucket privé `attachments/{property_id}/…`, politiques basées sur l'appartenance.
- Photos des tâches de préparation : une ligne `attachments` avec `prep_task_id` n'est acceptée que du gérant, sur une tâche de sa villa dont la préparation est en cours. Le propriétaire et les personnes extérieures sont refusés. Les reçus des opérations restent ouverts aux deux membres.
- Edge Functions avec la clé de service uniquement côté serveur ; aucune clé sensible dans l'APK.
- Révocation : retrait d'un membre ⇒ statut `removed`, RLS le bloque immédiatement, tokens FCM supprimés.
- Sauvegardes quotidiennes + procédure de restauration testée avant lancement (offre Supabase à vérifier au moment du lancement ; le plan gratuit met les projets inactifs en pause et n'inclut pas de sauvegardes).

Précisions de la phase 1 :

- `anon` n'a aucun droit, ni sur les tables ni sur les RPC. `service_role` ne peut pas non plus écrire dans les tables financières.
- Les fonctions internes sont dans le schéma `private`, absent de l'API.
- Une invitation se rattache à l'adresse **confirmée** du compte.

Connexion par login et mot de passe (décision du 16/12/2026) :

- Le propriétaire crée les deux comptes dans Supabase. Le login `karim` correspond au compte `karim@villaflow.test`, une adresse réservée qui ne peut recevoir aucun email.
- **L'inscription doit rester fermée** (`enable_signup = false`) sur chaque projet. Rien ne vérifie l'adresse : avec l'inscription ouverte, un inconnu pourrait prendre le login invité.
- Un mot de passe oublié se change dans Supabase. L'app n'envoie aucun email.
- La session reste sur le téléphone, hors des sauvegardes Android. Le mot de passe n'est jamais enregistré par l'app.
- Un membre retiré est déconnecté et ses jetons FCM sont supprimés, sauf s'il appartient encore à une autre villa. Un lien signé déjà émis reste lisible jusqu'à son expiration (1 h au plus).

Notifications et exports (phase 6) :

- Le texte d'une notification (titre, montant, début d'un commentaire) passe par Google et peut s'afficher sur l'écran verrouillé. Chacun peut l'empêcher dans les réglages Android.
- La fonction `push` n'exige pas de clé. Elle ne renvoie aucun contenu, et un identifiant inconnu ou déjà envoyé ne produit rien.
- Un téléphone n'est rattaché qu'à la dernière personne connectée. À la déconnexion, son jeton est détruit.
- Les CSV et PDF sont écrits dans le cache privé de l'app. Les fichiers de plus d'une heure partent à l'export suivant, et tous à la déconnexion. Une copie partagée échappe ensuite à l'app.

Cours de change :

- Le serveur interroge `api.frankfurter.dev` sans clé. La demande ne contient que les deux devises et une date, aucune donnée de la villa.
- Le téléphone ne contacte pas ce service. Personne ne peut écrire un cours par l'API, `service_role` compris.

Mise à jour depuis l'app :

- Un compte volé ne peut pas proposer une fausse app : aucun compte connecté n'écrit dans `app_releases` ni dans le bucket `releases`. La clé `service_role`, absente de l'app, pourrait remplacer un fichier, mais pas son empreinte dans `app_releases` : le téléphone le refuserait.
- Le téléphone vérifie l'empreinte du fichier, puis Android vérifie la signature. Un APK signé avec une autre clé est refusé.

## Philosophie (règle produit qui a valeur de règle de sécurité)

Les permissions ne différencient propriétaire et gérant **que sur l'administration** de l'espace (paramètres, membres, catégories si le réglage l'interdit). Aucune fonctionnalité de validation, de notation ou de surveillance ne doit être introduite, y compris sous forme de journal « d'audit » ciblant le gérant. L'historique est commun et neutre.

**Module « Préparer la villa » : mêmes droits pour les deux comptes.** L'écart du 18/12/2026, où seul le gérant cochait, signalait, clôturait et rouvrait, est supprimé par le choix 3B de Benja du 19/12/2026 ([PREPARATION.md](PREPARATION.md)). Depuis `20261225091000_prep_both_members.sql`, les RPC de préparation et la politique des photos de tâche ne vérifient plus que l'appartenance à la villa. Aucune des deux actions ne sert à valider le travail de l'autre : chacun fait les tâches, et l'autre est prévenu.

## Secrets et configuration

| Secret | Où il vit | Jamais dans |
|---|---|---|
| Clé `service_role` Supabase | Secrets des Edge Functions, secrets GitHub Actions | APK, dépôt, `local.properties` partagé |
| URL + clé `anon` Supabase | `android/local.properties` (non versionné) → `BuildConfig` | Code source en dur |
| `google-services.json` (Firebase) | Poste du développeur + secret CI | Dépôt |
| Clé privée du compte de service Firebase | Secret `FIREBASE_SERVICE_ACCOUNT` des Edge Functions, posé par le propriétaire | Dépôt, APK, messages |
| Clé de signature de l'app | `~/VillaFlow-signature` sur le Mac de Benja, plus deux copies hors ligne | Dépôt, GitHub Actions, messages |

La clé `anon` n'est pas un secret au sens strict (elle est dans l'APK), d'où l'exigence absolue de RLS sur **toutes** les tables.

## Vérifications avant pilote (phase 7)

`supabase/scripts/security.mjs` attaque l'API de la base locale comme le ferait un autre téléphone : sans compte, avec le compte d'une autre villa, avec un membre qui contourne les fonctions, et avec un membre retiré dont le jeton est encore valide. Il essaie chaque table, chaque vue et chaque fonction, et signale toute fonction qu'il ne connaît pas. 319 contrôles réussis le 17/12/2026.

- [x] Un utilisateur d'une autre villa ne voit aucune ligne, aucun fichier.
- [x] Toute tentative d'`insert` direct dans une table financière est refusée.
- [x] Un membre retiré n'a plus accès (lecture, Realtime, Storage) et ne reçoit plus de notification.
- [x] Les liens signés expirent après la durée demandée.
- [x] Type et taille des fichiers limités par le serveur, 10 Mo au plus. Le serveur contrôle le type annoncé, pas le contenu du fichier.
- [x] Sauvegarde et restauration testées en local ([SAUVEGARDE](pilot/SAUVEGARDE.md)).
- [ ] Sauvegarde de `villaflow-dev` faite (17/12/2026), restauration testée dans un projet vide en ligne.
- [ ] Inscription fermée vérifiée sur `villaflow-dev`.
