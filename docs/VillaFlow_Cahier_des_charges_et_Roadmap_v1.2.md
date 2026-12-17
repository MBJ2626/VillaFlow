# VillaFlow — Cahier des charges et feuille de route

> **Version 1.2 — Points ouverts tranchés, cible Android — ✅ Validée par Benja le 16/12/2026**
> Application collaborative de suivi des dépenses d'une villa en location
> Utilisateurs : propriétaire et gérant
> Date : 16/12/2026 — remplace la v1.1

---

## 0. Changements par rapport à la v1.1

| # | Sujet | v1.1 | Décision v1.2 |
|---|---|---|---|
| 1 | Plateforme | PWA ou mobile, non tranché | **Application Android native** (Kotlin + Jetpack Compose) |
| 2 | Sources de financement | Caisse, argent perso du gérant | **+ Paiement direct du propriétaire** (`owner_direct`) |
| 3 | Mouvements de caisse | 4 types, sens implicite | **6 types + champ `direction` (in/out)**, montant toujours positif |
| 4 | Remboursement via caisse | Sortie de caisse sans type dédié | Type `reimbursement` + lien `reimbursement_id` |
| 5 | Précision des montants | « Montants exacts » | **`numeric(12,3)`** (le dinar tunisien a 3 décimales : millimes) |
| 6 | Modification / suppression | Non défini | **Pas de suppression.** Modification encadrée + **annulation** avec contre-écritures (§4.5) |
| 7 | Solde de caisse négatif | Non défini | **Interdit.** Proposition de basculer la dépense en avance perso |
| 8 | Anti-doublon | Exigé, pas de mécanisme | **`client_op_id` (UUID) unique** sur chaque écriture créée par l'app |
| 9 | Hors ligne | Complet avec résolution de conflits | **Création hors ligne uniquement**, modification/annulation en ligne, verrou optimiste (`version`) |
| 10 | Budgets | Mentionnés, non spécifiés | **Reportés au lot 2** (après MVP) |
| 11 | Seuil « caisse faible » | Non défini | **Paramètre par villa, 200 DT par défaut** |
| 12 | Catégories par le gérant | « Selon configuration » | **Réglage propriétaire `manager_can_manage_categories`, activé par défaut** |
| 13 | Justificatifs | `expense_id (ou transaction_id)` | **3 clés étrangères nullable + contrainte « exactement une »** |
| 14 | Invitation | Non défini | **Compte créé par le propriétaire, login et mot de passe, sans email** (décision du 16/12/2026, remplace le code OTP par email) |
| 15 | Nombre de gérants | Implicite | **Un seul gérant actif au MVP**, modèle prêt pour plusieurs |
| 16 | Exports | PDF + CSV | **Générés sur le téléphone**, partagés via le menu de partage Android |
| 17 | Écritures financières | « Transaction atomique » | **Uniquement via fonctions RPC Postgres** ; aucune écriture directe dans les tables |

---

## 1. Vision du produit

VillaFlow permet au propriétaire d'une villa et à son gérant de suivre ensemble les dépenses, les mouvements de caisse et les avances personnelles engagées pour la villa. Les deux utilisateurs partagent la même visibilité financière et peuvent tous les deux ajouter des opérations. Les données sont synchronisées en temps réel dès qu'une connexion est disponible.

### Philosophie (inchangée, règle non négociable)

**VillaFlow est un outil de collaboration et de transparence, pas un outil de surveillance ou de contrôle du gérant.**

- Espace financier commun, mêmes données pour les deux.
- Les deux enregistrent dépenses et mouvements.
- Aucune validation obligatoire, aucun bouton « approuver / refuser ».
- Aucun système de notation, suspicion, signalement ou classement.
- L'historique sert de mémoire commune, présenté de façon neutre.

Les différences de permissions portent uniquement sur l'administration de l'espace.

## 2. Problème à résoudre

Les dépenses sont aujourd'hui dispersées entre messages, appels, photos de reçus, notes et fichiers Excel : oublis, mauvaise visibilité sur la caisse, avances difficiles à retrouver. VillaFlow centralise tout dans un espace partagé.

## 3. Utilisateurs et permissions

### 3.1 Matrice des permissions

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

Toutes les permissions sont appliquées **côté serveur** (RLS + fonctions RPC). L'interface ne fait que refléter ces droits.

### 3.2 Membres

- Une villa a **un propriétaire** et, au MVP, **au plus un gérant actif** (contrainte en base, levable plus tard).
- Un membre retiré perd l'accès immédiatement (statut `removed`, sessions révoquées). Ses opérations passées restent visibles avec son nom.

## 4. Règles financières

### 4.1 Les trois sources de financement

Chaque dépense a **exactement une** source :

| Source | Code | Effet sur la caisse | Effet sur les avances |
|---|---|---|---|
| Caisse de la villa | `cashbox` | Sortie de caisse liée | Aucun |
| Argent personnel du gérant | `manager_personal` | Aucun | Crée une avance à rembourser |
| Paiement direct du propriétaire | `owner_direct` | Aucun | Aucun |

`owner_direct` couvre le cas où le propriétaire règle lui-même une facture (STEG, SONEDE, internet, artisan…). La dépense compte dans les dépenses de la villa sans toucher à la caisse.

### 4.2 Caisse

**Solde de caisse = Σ entrées − Σ sorties** (le solde initial est une entrée de type `opening_balance`).

| Type | Sens | Origine |
|---|---|---|
| `opening_balance` | in | Saisie une seule fois à la création de la caisse |
| `top_up` | in | Approvisionnement par le propriétaire |
| `other_income` | in | Autre entrée documentée (motif obligatoire) |
| `expense` | out | Généré automatiquement par une dépense `cashbox` |
| `reimbursement` | out | Généré automatiquement par un remboursement payé par la caisse |
| `adjustment` | in ou out | Correction explicite, **motif obligatoire** |

Règles :
- Le montant est toujours **strictement positif** ; le sens est porté par `direction`.
- Le solde n'est **jamais stocké ni modifiable** : il est calculé (vue SQL).
- **Le solde ne peut pas devenir négatif.** Une dépense caisse ou un remboursement caisse qui dépasserait le solde est refusé ; l'app propose alors d'enregistrer la dépense en `manager_personal`.
- Un `opening_balance` unique par villa.

### 4.3 Avances personnelles

- Une dépense `manager_personal` crée une avance du même montant, liée à la dépense et au gérant.
- **Reste dû d'une avance = montant − Σ affectations actives.**
- Statut dérivé : `open` (rien remboursé), `partial`, `settled` (reste dû = 0).

### 4.4 Remboursements

- Un remboursement a une source : `cashbox` (crée une sortie de caisse liée) ou `owner_direct` (aucun effet sur la caisse).
- Il est **affecté** à une ou plusieurs avances. L'app propose une affectation automatique (avances les plus anciennes d'abord), modifiable avant validation.
- **Σ affectations = montant du remboursement**, et aucune affectation ne dépasse le reste dû de l'avance concernée.
- Un remboursement n'est **jamais** une dépense de la villa.

### 4.5 Modification et annulation

**Aucune suppression physique** d'une écriture financière.

| Cas | Règle |
|---|---|
| Champs descriptifs (intitulé, catégorie, fournisseur, date, commentaire, mode de paiement) | Modifiables librement, tracés dans l'historique |
| Montant d'une dépense `cashbox` | Modifiable ; la sortie de caisse liée est ajustée dans la même transaction ; refus si le solde deviendrait négatif |
| Montant d'une dépense `manager_personal` | Modifiable si le nouveau montant ≥ montant déjà remboursé ; l'avance est ajustée |
| Montant d'une dépense `owner_direct` | Modifiable librement |
| Changement de source | Autorisé **uniquement si l'avance liée n'a aucune affectation** ; sinon il faut d'abord annuler les remboursements concernés |
| Annuler une dépense | Statut `voided` + motif obligatoire. Caisse : contre-écriture `adjustment` in. Avance : annulée, **refus si déjà partiellement remboursée** |
| Annuler un remboursement | Statut `voided` + motif. Les affectations sont désactivées ; si source caisse, contre-écriture `adjustment` in |
| Annuler un mouvement de caisse manuel | Statut `voided` + motif, refus si le solde deviendrait négatif |

Les opérations annulées restent visibles dans l'historique (barrées, avec le motif), sont exclues des totaux et ne peuvent pas être « dé-annulées ».

Chaque modification incrémente un champ `version` (verrou optimiste) : si l'autre utilisateur a modifié l'opération entre-temps, la modification est refusée et l'app affiche la version à jour au lieu d'écraser.

### 4.6 Règles d'intégrité (synthèse)

1. Une dépense est comptée une seule fois dans les dépenses de la villa, quelle que soit sa source.
2. Toutes les écritures liées (dépense + sortie de caisse, dépense + avance, remboursement + affectations + sortie de caisse) sont créées dans **une seule transaction serveur**.
3. Chaque écriture créée depuis l'app porte un `client_op_id` (UUID généré sur le téléphone, **unique**) : un renvoi après coupure réseau renvoie l'écriture existante au lieu d'en créer une seconde.
4. Montants en `numeric(12,3)`, jamais de flottants. Arrondi d'affichage : 3 décimales (`1 250,500 DT`), avec option d'affichage sans millimes si tous les montants sont entiers.
5. Toutes les dates « métier » (`expense_date`, `transaction_date`, `payment_date`) sont des dates sans heure ; les découpages mensuels se font en **fuseau Africa/Tunis**.

## 5. Fonctionnalités

### 5.1 Tableau de bord (Accueil)

- Dépenses du mois (hors annulées), toutes sources confondues
- Solde actuel de la caisse, avec badge si sous le seuil
- Avances : total avancé, remboursé, reste dû
- Répartition des dépenses du mois par catégorie (graphique)
- 10 dernières opérations
- Indicateur de synchronisation (à jour / en attente / erreur)

### 5.2 Ajouter une dépense

Écran unique, objectif **< 1 minute** :

| Champ | Obligatoire | Notes |
|---|:---:|---|
| Montant | Oui | Clavier numérique, 3 décimales max |
| Intitulé | Oui | Suggestions basées sur les intitulés récents |
| Catégorie | Oui | Dernière catégorie utilisée pré-sélectionnée |
| Source | Oui | 3 boutons bien visibles ; `cashbox` par défaut ; solde de caisse affiché |
| Date | Oui | Aujourd'hui par défaut |
| Photo du reçu | Non (recommandée) | Appareil photo direct ou galerie / PDF ; plusieurs fichiers |
| Fournisseur | Non | Suggestions |
| Mode de paiement | Non | Espèces, carte, virement, chèque, autre |
| Commentaire | Non | |

Auteur et date de création enregistrés automatiquement. Le gérant est le seul à pouvoir choisir `manager_personal` pour lui-même ; le propriétaire peut l'enregistrer pour le compte du gérant (ex. saisie a posteriori), l'avance est alors au nom du gérant.

### 5.3 Catégories

Catégories initiales : Eau et électricité · Entretien et réparations · Piscine · Jardinage et extérieurs · Nettoyage et ménage · Produits et consommables · Équipement et mobilier · Personnel et services · Internet et abonnements · Taxes et frais administratifs · Autres.

- Ajout, renommage, réordonnancement, désactivation.
- Une catégorie désactivée n'apparaît plus dans le formulaire mais reste sur les anciennes opérations. Pas de suppression si elle est utilisée.

### 5.4 Justificatifs

- Photo depuis l'appareil photo ou la galerie, ou fichier PDF.
- Rattachables à une dépense, un mouvement de caisse ou un remboursement.
- Compression des photos sur le téléphone (côté long max 2 000 px, JPEG ~80 %), PDF ≤ 10 Mo.
- Types acceptés : JPEG, PNG, HEIC (converti), PDF ; vérifiés côté serveur.
- Stockage privé, accès par **liens signés temporaires** (durée 1 h).
- Upload en arrière-plan avec reprise ; une dépense peut être enregistrée avant la fin de l'upload.

### 5.5 Caisse

- Solde, total des entrées, total des sorties (période filtrable).
- Historique chronologique des mouvements avec solde courant.
- Actions : approvisionnement, autre entrée, ajustement (motif obligatoire).
- Seuil de caisse faible paramétrable (défaut 200 DT).

### 5.6 Avances et remboursements

- Totaux : avancé, remboursé, reste dû.
- Liste des avances avec statut (`open`, `partial`, `settled`) et reste dû.
- Bouton « Rembourser » : montant (pré-rempli avec le reste dû total), source, date, affectation proposée modifiable.
- Historique des remboursements avec leurs affectations.

### 5.7 Synchronisation et hors ligne

**En ligne :** Supabase Realtime pousse chaque changement à l'autre appareil ; l'app rafraîchit soldes et indicateurs.

**Hors ligne (MVP) :**
- Consultation des dernières données en cache local (Room).
- **Création** de dépenses, mouvements de caisse et remboursements mise en **file d'attente**, avec `client_op_id`.
- Modification et annulation **désactivées hors ligne** (message clair).
- Au retour du réseau, WorkManager envoie la file dans l'ordre. Chaque opération est marquée :
  - `pending` (en attente) → `synced` (confirmée par le serveur) ou `error` (refusée, ex. solde de caisse insuffisant).
- Une opération en `error` reste visible dans un écran « À corriger » avec la raison et une action proposée (ex. passer en `manager_personal`).
- Une opération n'est **jamais** affichée comme synchronisée avant confirmation serveur.

### 5.8 Historique

Journal unique de toutes les créations, modifications et annulations : type, montant, source, auteur, date, valeurs avant/après pour les modifications, motif. Ton neutre : « Montant modifié de 120 DT à 150 DT par Karim ». Alimenté automatiquement par des triggers Postgres.

### 5.9 Notifications

| Événement | Destinataire |
|---|---|
| Nouvelle dépense | L'autre membre |
| Nouvel approvisionnement de caisse | L'autre membre |
| Caisse sous le seuil | Les deux |
| Nouvelle avance personnelle | Le propriétaire |
| Remboursement enregistré | L'autre membre |
| Commentaire ajouté | L'autre membre |
| Rapport mensuel disponible (1er du mois, 9 h) | Les deux |

- Notification push (FCM) + centre de notifications dans l'app.
- Préférences par type (activé / désactivé).
- On ne notifie jamais l'auteur de sa propre action.

### 5.10 Commentaires

Fil de commentaires simple sur chaque opération (texte, auteur, date). Non modifiables après 15 min, jamais supprimés.

### 5.11 Rapports et exports

Filtres : période, catégorie, source, auteur, type d'opération, inclure ou non les annulées.

Rapports :
- Dépenses par mois et par catégorie
- Dépenses par source (caisse / perso gérant / propriétaire direct)
- Mouvements de caisse avec solde courant
- Avances et remboursements, reste dû

Exports générés **sur le téléphone** :
- **CSV** (séparateur `;`, UTF-8 avec BOM pour Excel, montants avec virgule décimale)
- **PDF** du rapport mensuel (en-tête villa, période, totaux, tableau détaillé, liste des justificatifs)
- Partage via le menu Android (WhatsApp, email, Drive…)

## 6. Écrans et navigation

Barre de navigation inférieure à 5 onglets : **Accueil · Dépenses · Caisse · Avances · Historique**, avec bouton flottant « + » (dépense) sur Accueil et Dépenses.

Écrans secondaires : connexion (login + mot de passe), création de la villa, invitation du gérant, détail d'opération (avec justificatifs et commentaires), formulaire dépense, formulaire mouvement de caisse, formulaire remboursement, visionneuse de justificatif, rapports, catégories, notifications, « À corriger », paramètres (villa, devise d'affichage, notifications, langue, membres).

### Principes UX/UI

- Conçu pour Android, une main, téléphone 6".
- Material 3, interface sobre et professionnelle.
- Source de financement toujours visible par une couleur + une icône + un libellé (jamais la couleur seule).
- Devise TND, format `1 250,500 DT`. Chacun peut choisir un affichage en euros, format `372,24 €` (décision de Benja, 17/12/2026, voir « Affichage en euros »).
- Français au lancement ; textes externalisés et mises en page compatibles **arabe / RTL** dès le départ.
- Mode sombre suivant le système.
- Aucun bouton d'approbation, aucun indicateur de « suspicion ».

### Affichage en euros (ajout du 17/12/2026, demande de Benja)

- La comptabilité reste en dinars : saisie, base, contrôles de caisse et notifications. L'euro n'est qu'un affichage.
- Chacun choisit sa devise dans Paramètres, pour son compte et sur son téléphone. L'autre membre n'est pas concerné.
- Cours : Banque centrale de Tunisie, lu par le serveur trois fois par jour, le même pour tous. La banque publie les jours ouvrés, avec un à deux jours de retard.
- **Le cours d'une opération est figé** : c'est le dernier connu à sa date. Il ne change que si la date de l'opération change. Une contre-écriture reprend le cours de ce qu'elle annule.
- Caisse, reste dû et totaux de l'écran Avances suivent le dernier cours publié. Dans un rapport, le solde d'une date passée garde le cours de son dernier mouvement. Un léger écart entre les soldes et les opérations est donc normal ; l'écran le dit.
- Un total en euros est la somme des lignes affichées, au centime. Les pourcentages sont calculés en dinars.
- Le détail d'une opération montre le montant réel en dinars et le cours utilisé.
- Rapports, PDF et CSV suivent la devise choisie et indiquent le cours. Le CSV ajoute le montant réel en dinars et le cours de chaque ligne.
- Sans réseau, l'app garde le dernier cours connu. Sans aucun cours connu, elle affiche des dinars.

## 7. Modèle de données (v1.2)

Conventions : clés `uuid`, horodatages `timestamptz`, montants `numeric(12,3) check (amount > 0)`, toutes les tables financières portent `property_id`, `created_by`, `created_at`, `updated_at`, `version int default 1`.

**profiles** (complète `auth.users`)
- id (= auth.users.id), full_name, phone (facultatif), locale (`fr` par défaut), created_at

**properties**
- id, name, address, currency (`TND`), low_cash_threshold (`200.000`), manager_can_manage_categories (`true`), timezone (`Africa/Tunis`), owner_id, created_at

**property_members**
- id, property_id, user_id, role (`owner` | `manager`), status (`active` | `removed`), joined_at, removed_at
- Unique (property_id, user_id) ; index unique partiel : un seul `manager` `active` par villa (MVP)

**invitations**
- id, property_id, email, role (`manager`), invited_by, status (`pending` | `accepted` | `revoked` | `expired`), expires_at (7 jours), created_at

**categories**
- id, property_id, name, icon, sort_order, is_active, created_at

**expenses**
- id, property_id, client_op_id (unique), category_id, title, description, amount, expense_date
- funding_source (`cashbox` | `manager_personal` | `owner_direct`)
- supplier, payment_method, status (`active` | `voided`), void_reason, voided_by, voided_at
- created_by, created_at, updated_at, version

**cashbox_transactions**
- id, property_id, client_op_id (unique, nullable pour les écritures générées)
- type (`opening_balance` | `top_up` | `other_income` | `expense` | `reimbursement` | `adjustment`)
- direction (`in` | `out`), amount, transaction_date, note
- expense_id (nullable), reimbursement_id (nullable), reverses_id (nullable, pour les contre-écritures)
- status (`active` | `voided`), void_reason, created_by, created_at, updated_at, version
- Contraintes : `type = expense` ⇒ expense_id non nul ; `type = reimbursement` ⇒ reimbursement_id non nul ; `type in (other_income, adjustment)` ⇒ note non vide

**personal_advances**
- id, property_id, expense_id (unique), manager_user_id, amount, status (`active` | `voided`), created_at, updated_at

**reimbursements**
- id, property_id, client_op_id (unique), amount, payment_source (`cashbox` | `owner_direct`), payment_date, payment_method, note, status, void_reason, created_by, created_at, updated_at, version

**reimbursement_allocations**
- id, reimbursement_id, personal_advance_id, allocated_amount, is_active
- Unique (reimbursement_id, personal_advance_id)

**attachments**
- id, property_id, expense_id, cashbox_transaction_id, reimbursement_id (une seule non nulle, contrainte `num_nonnulls(...) = 1`)
- storage_path, file_name, mime_type, file_size, uploaded_by, created_at

**comments**
- id, property_id, entity_type (`expense` | `cashbox_transaction` | `reimbursement`), entity_id, body, author_id, created_at, edited_at

**activity_logs**
- id, property_id, actor_id, entity_type, entity_id, action (`create` | `update` | `void`), old_values jsonb, new_values jsonb, reason, created_at
- Alimentée uniquement par triggers ; lecture seule pour tous

**notifications**
- id, user_id, property_id, type, title, body, entity_type, entity_id, read_at, created_at

**notification_preferences**
- user_id, property_id, type, enabled

**device_tokens**
- id, user_id, fcm_token (unique), platform (`android`), last_seen_at

### Vues calculées

- `v_cashbox_balance` : solde par villa
- `v_advance_balances` : par avance, montant, remboursé, reste dû, statut
- `v_monthly_summary` : dépenses par mois / catégorie / source (fuseau de la villa)

### Fonctions RPC (seul point d'écriture financière)

| Fonction | Rôle |
|---|---|
| `create_expense(payload, client_op_id)` | Dépense + sortie de caisse ou avance selon la source |
| `update_expense(id, changes, expected_version)` | Applique les règles du §4.5 |
| `void_expense(id, reason)` | Annulation + contre-écritures |
| `create_cash_movement(payload, client_op_id)` | `opening_balance`, `top_up`, `other_income`, `adjustment` |
| `void_cash_movement(id, reason)` | Annulation d'un mouvement manuel |
| `create_reimbursement(payload, allocations, client_op_id)` | Remboursement + affectations + sortie de caisse si besoin |
| `void_reimbursement(id, reason)` | Annulation + désactivation des affectations |
| `invite_member(email)` / `accept_invitation(id)` / `remove_member(user_id)` | Gestion des membres |

Chaque fonction : vérifie l'appartenance et le rôle, verrouille la ligne de la villa (`select … for update`) pour sérialiser les écritures de caisse, vérifie les soldes, écrit tout dans une transaction, renvoie l'écriture existante si le `client_op_id` est déjà connu.

### Sécurité

- RLS activée sur toutes les tables : `select` autorisé aux membres actifs de la villa ; `insert/update/delete` **refusés** sur les tables financières (écriture via RPC `security definer` uniquement).
- Storage : bucket privé `attachments/{property_id}/…`, politiques basées sur l'appartenance.
- Edge Functions avec la clé de service uniquement côté serveur ; aucune clé sensible dans l'APK.
- Révocation : retrait d'un membre ⇒ statut `removed`, RLS le bloque immédiatement, tokens FCM supprimés.
- Sauvegardes quotidiennes + procédure de restauration testée avant lancement (offre Supabase à vérifier au moment du lancement ; le plan gratuit met les projets inactifs en pause et n'inclut pas de sauvegardes).

## 8. Architecture technique

### 8.1 Application Android — Kotlin + Jetpack Compose

| Besoin | Choix |
|---|---|
| Langage / UI | Kotlin, Jetpack Compose, Material 3 ; minSdk 26 (Android 8.0), targetSdk = dernière version stable d'Android |
| Architecture | MVVM + couches `ui` / `domain` / `data`, coroutines + Flow |
| Injection | Hilt |
| Navigation | Navigation Compose (routes typées) |
| Backend client | supabase-kt (Auth, Postgrest, Realtime, Storage) sur Ktor, kotlinx.serialization |
| Cache local + file d'attente | Room (SQLite) |
| Synchronisation en arrière-plan | WorkManager (contrainte « réseau disponible », reprise automatique) |
| Préférences | DataStore |
| Photos / fichiers | CameraX ou intent appareil photo, Photo Picker Android, sélecteur de documents (PDF) ; compression via Bitmap API |
| Affichage d'images | Coil |
| Push | Firebase Cloud Messaging (firebase-messaging) |
| Exports | PDF via `android.graphics.pdf.PdfDocument`, CSV écrit à la main, partage via `FileProvider` + `Intent.ACTION_SEND` |
| Graphiques | Vico (Compose) |
| i18n | `strings.xml` (`values/` fr, `values-ar/`), `android:supportsRtl="true"`, mises en page en `start/end` |
| Tests | JUnit, MockK, Turbine (Flow), kotlinx-coroutines-test, tests UI Compose |
| Build / qualité | Gradle (Kotlin DSL) + version catalog, ktlint ou detekt |

Couches : `ui` (écrans Compose, ViewModels) → `domain` (modèles, cas d'usage, règles de calcul pures et testées) → `data` (repositories qui combinent supabase-kt et Room).

**Note iOS :** ce choix est 100 % Android. Une version iOS demanderait une seconde app (ou une migration vers Kotlin Multiplatform pour partager `domain` et `data`).

### 8.2 Backend — Supabase

- Postgres : tables, vues, fonctions RPC, triggers d'historique, RLS.
- Auth : login + mot de passe, deux comptes créés par le propriétaire, inscription fermée (décision du 16/12/2026, remplace l'email + code OTP).
- Realtime : abonnement aux tables de la villa active.
- Storage : bucket privé.
- Edge Functions : envoi des push FCM (déclenchées par webhook base de données), génération du rappel « rapport mensuel ».
- Migrations versionnées dans le dépôt (`supabase/migrations`), tests SQL avec pgTAP (`supabase test db`).

### 8.3 Environnements et livraison

- `villaflow-dev` sert à la gestion réelle (décision de Benja, 17/12/2026) : l'offre gratuite de Supabase permet deux projets actifs, déjà pris. Les essais se font sur la base locale. Aucun projet `prod` séparé n'est créé.
- Dépôt GitHub unique : `/android` (projet Gradle), `/supabase` (migrations, fonctions, tests), `/docs`.
- CI GitHub Actions : lint (ktlint), tests unitaires JVM, tests pgTAP sur base locale, build d'un APK de développement. La version signée se construit sur le Mac de Benja : la clé de signature n'est pas copiée dans GitHub (décision du 17/12/2026).
- Distribution : **APK signé, remis directement** au propriétaire et au gérant pour la première installation. Google Play est reporté (décision de Benja, 17/12/2026).
- Mises à jour : **l'app les propose et les installe elle-même** (décision de Benja, 17/12/2026). L'APK est dans un bucket privé de Supabase, lisible après connexion. Une version peut être obligatoire.

## 9. Périmètre

### MVP (lot 1)

- [ ] Authentification login + mot de passe, création de villa, invitation du gérant
- [ ] Deux rôles, visibilité et saisie partagées
- [ ] Dépenses avec 3 sources, catégories, justificatifs
- [ ] Caisse : solde initial, approvisionnements, autres entrées, ajustements, solde non négatif
- [ ] Avances, remboursements partiels/totaux, affectations
- [ ] Modification encadrée et annulation avec historique
- [ ] Tableau de bord
- [ ] Temps réel, cache hors ligne, file de création, écran « À corriger »
- [ ] Commentaires
- [ ] Notifications push + centre de notifications + préférences
- [ ] Rapports filtrés, exports CSV et PDF
- [ ] Tests des règles financières, des permissions et de la synchronisation

### Lot 2 (après pilote)

- Budgets mensuels par catégorie avec suivi consommé / budget
- Dépenses récurrentes
- Interface arabe complète (RTL)
- Calendrier d'entretien

### Hors périmètre

- Validation obligatoire, notation ou surveillance du gérant
- Paiements bancaires intégrés, comptabilité générale, déclarations fiscales
- Réservations, locataires, revenus locatifs (évolution future)
- OCR automatique (éventuellement plus tard, avec confirmation humaine)
- Application iOS (nécessiterait une seconde app ou Kotlin Multiplatform)
- Plusieurs villas dans l'interface (le modèle le permet déjà)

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
| Publication | APK signé, remis directement au propriétaire et au gérant, puis mises à jour depuis l'app. Google Play reporté (décisions de Benja, 17/12/2026) |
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

## 11. Plan de tests

| # | Scénario | Niveau |
|---|---|---|
| 1 | Propriétaire et gérant voient les mêmes opérations | pgTAP + intégration |
| 2 | Les deux peuvent créer dépense, mouvement de caisse, remboursement | pgTAP |
| 3 | Dépense `cashbox` : solde diminué du montant exact | pgTAP |
| 4 | Dépense `cashbox` refusée si solde insuffisant | pgTAP |
| 5 | Dépense `manager_personal` : avance créée, caisse inchangée | pgTAP |
| 6 | Dépense `owner_direct` : ni caisse ni avance modifiées | pgTAP |
| 7 | Remboursement partiel : reste dû réduit, statut `partial` | pgTAP |
| 8 | Remboursement caisse : caisse diminuée ; `owner_direct` : caisse inchangée | pgTAP |
| 9 | Remboursement > reste dû refusé | pgTAP |
| 10 | Changement de source refusé si avance déjà remboursée | pgTAP |
| 11 | Annulation : contre-écritures correctes, opération exclue des totaux | pgTAP |
| 12 | Même `client_op_id` envoyé deux fois : une seule écriture | pgTAP |
| 13 | Modification avec version périmée refusée | pgTAP |
| 14 | Justificatifs inaccessibles hors membres, liens expirés refusés | pgTAP + manuel |
| 15 | Membre retiré : plus aucun accès, plus de notification | pgTAP + manuel |
| 16 | Totaux du tableau de bord = somme des opérations | JUnit + intégration |
| 17 | Création hors ligne synchronisée sans perte ni doublon | Intégration + appareil |
| 18 | Opération refusée à la synchro visible dans « À corriger » | Intégration |

## 12. Indicateurs de réussite

- Saisie d'une dépense en moins d'une minute.
- 100 % des opérations ont un auteur, une date, une source.
- Solde de caisse toujours explicable mouvement par mouvement.
- Avances et remboursements réconciliables à tout moment.
- Mêmes chiffres sur les deux téléphones en moins de 5 s.
- Aucun accès non autorisé.
- Usage régulier par les deux utilisateurs pendant le pilote.

## 13. Décisions produit confirmées

| Sujet | Décision |
|---|---|
| Philosophie | Collaboration et confiance |
| Utilisateurs | Propriétaire + un gérant (MVP) |
| Visibilité et saisie | Partagées |
| Plateforme | Android natif (Kotlin + Jetpack Compose) |
| Backend | Supabase |
| Sources de financement | Caisse · Perso gérant · Direct propriétaire |
| Caisse négative | Interdite |
| Suppression | Jamais ; annulation avec motif |
| Validation obligatoire | Aucune |
| Hors ligne | Lecture + création en file d'attente |
| Devise | Comptabilité en TND, 3 décimales ; affichage en TND ou en EUR au choix |
| Langue | Français, prêt pour l'arabe |
| Budgets | Lot 2 |
| Paiement bancaire, revenus locatifs | Hors périmètre |

## 14. Instructions de réalisation avec Claude Code

- Lire `docs/` avant toute modification.
- Une phase à la fois ; présenter le plan de la phase avant de coder.
- Toute écriture financière passe par une fonction RPC ; jamais d'`insert` direct depuis l'app.
- Ne jamais confondre dépense, mouvement de caisse, avance et remboursement.
- Ne jamais introduire de validation hiérarchique ni d'élément de surveillance.
- Chaque règle du §4 a au moins un test pgTAP.
- Documenter migrations et variables d'environnement.
- En fin de phase : résumé des fichiers modifiés, tests exécutés et résultat du critère de sortie.

## 15. Recommandation finale

Le cœur de VillaFlow reste quatre éléments : **dépenses partagées, caisse, avances, remboursements**. La v1.2 les rend sans ambiguïté (3 sources, sens des mouvements, annulation, idempotence). Commencer par le socle backend et ses tests garantit que les chiffres sont justes avant de construire l'interface.
