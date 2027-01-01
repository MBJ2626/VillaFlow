# VillaFlow — Base de données (Supabase / Postgres)

> Extrait du cahier des charges v1.2 ([source](VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md)). En cas de divergence, **le cahier v1.2 fait foi** jusqu'à ce qu'une décision documentée le modifie.

Les règles métier qu'implémente ce modèle sont dans [PRODUCT_SPEC.md §4](PRODUCT_SPEC.md#4-règles-financières). Les politiques d'accès sont dans [SECURITY.md](SECURITY.md).

## Principes non négociables

1. **Écritures financières uniquement via les fonctions RPC** (`security definer`). Aucun `insert` / `update` / `delete` direct sur `expenses`, `cashbox_transactions`, `personal_advances`, `reimbursements`, `reimbursement_allocations`.
2. **Montants `numeric(12,3)`**, strictement positifs ; le sens d'un mouvement de caisse est porté par `direction`. Jamais de `float` / `double`.
3. **Soldes jamais stockés** : calculés par vues (`v_cashbox_balance`, `v_advance_balances`, `v_monthly_summary`).
4. **Caisse jamais négative** : vérifiée dans la transaction, sous verrou de la ligne `properties` (`select … for update`).
5. **Aucune suppression physique** : annulation (`status = 'voided'`) + motif + contre-écritures.
6. **Idempotence** : `client_op_id` (UUID) unique ; un renvoi retourne l'écriture existante.
7. **Verrou optimiste** : `version int`, refus si `expected_version` est périmé.
8. **Dates métier** de type `date` ; agrégats mensuels en fuseau `Africa/Tunis`.
9. **Historique** (`activity_logs`) alimenté uniquement par triggers, en lecture seule.

## Modèle de données

Conventions : clés `uuid`, horodatages `timestamptz`, montants `numeric(12,3) check (amount > 0)`, toutes les tables financières portent `property_id`, `created_by`, `created_at`, `updated_at`, `version int default 1`.

**profiles** (complète `auth.users`)
- id (= auth.users.id), full_name, phone (facultatif), locale (`fr` par défaut), created_at

**properties**
- id, client_op_id (unique), name, address, currency (`TND`), low_cash_threshold (`200.000`), manager_can_manage_categories (`true`), timezone (`Africa/Tunis`), owner_id, created_at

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
- id, property_id, reimbursement_id, personal_advance_id, allocated_amount, is_active
- Unique (reimbursement_id, personal_advance_id)

**attachments**
- id, property_id, expense_id, cashbox_transaction_id, reimbursement_id, prep_task_id (une seule non nulle, contrainte `num_nonnulls(...) = 1`)
- `prep_task_id` : photo facultative d'une tâche de préparation, en JPEG ou PNG seulement. Les deux membres l'ajoutent tant que la préparation est en cours (politique `members_insert_task_photo`, depuis `20261225091000_prep_both_members.sql`) et la voient.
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

**exchange_rates** (ajout du 17/12/2026)
- rate_date (clé), rate `numeric(12,6)` : dinars pour 1 €, created_at
- Lecture pour tout compte connecté ; écriture réservée à la tâche planifiée

### Vues calculées

- `v_cashbox_balance` : solde par villa
- `v_advance_balances` : par avance, montant, remboursé, reste dû, statut
- `v_monthly_summary` : dépenses par mois / catégorie / source (fuseau de la villa)

### Fonctions RPC (seul point d'écriture financière)

| Fonction | Rôle |
|---|---|
| `create_property(name, address, client_op_id)` | Villa, propriétaire et 11 catégories initiales (ajout phase 1) |
| `create_expense(payload, client_op_id)` | Dépense + sortie de caisse ou avance selon la source |
| `update_expense(id, changes, expected_version)` | Applique les règles du §4.5 |
| `void_expense(id, reason)` | Annulation + contre-écritures |
| `create_cash_movement(payload, client_op_id)` | `opening_balance`, `top_up`, `other_income`, `adjustment` |
| `update_cash_movement(id, changes, expected_version)` | Date et note d'un mouvement manuel (ajout phase 1) |
| `void_cash_movement(id, reason)` | Annulation d'un mouvement manuel |
| `create_reimbursement(payload, allocations, client_op_id)` | Remboursement + affectations + sortie de caisse si besoin |
| `update_reimbursement(id, changes, expected_version)` | Date, mode de paiement et note (ajout phase 1) |
| `void_reimbursement(id, reason)` | Annulation + désactivation des affectations |
| `register_device(token)` | Rattache ce téléphone à la personne connectée, et à elle seule (ajout phase 6) |
| `claim_push(notification_id)` | Réservée à la fonction d'envoi : rend une notification et ses téléphones, une seule fois (ajout phase 6) |
| `my_invitations()` | Invitations que la personne connectée peut accepter, avec le nom de la villa et de la personne qui invite (ajout phase 2) |
| `invite_member(property_id, email)` / `accept_invitation(invitation_id)` / `remove_member(property_id, user_id)` | Gestion des membres |

Chaque fonction : vérifie l'appartenance et le rôle, verrouille la ligne de la villa (`select … for update`) pour sérialiser les écritures de caisse, vérifie les soldes, écrit tout dans une transaction, renvoie l'écriture existante si le `client_op_id` est déjà connu.

Dans l'API, les paramètres portent le préfixe `p_` (`p_payload`, `p_client_op_id`, `p_expected_version`…).

Les réglages de la villa, les catégories, les justificatifs et les commentaires ne sont pas des écritures financières : l'app les écrit directement, sous RLS, sur les seules colonnes autorisées.

### Décisions de la phase 1

Précisions au cahier acceptées par Benja le 16/12/2026 :

- **Annulation d'une dépense ou d'un remboursement payé par la caisse :** la sortie d'origine reste `active` et une entrée `adjustment`, liée par `reverses_id`, la compense. La passer aussi en `voided` recréditerait l'argent deux fois.
- **Annulation d'un mouvement manuel :** statut `voided`, exclu du solde, sans contre-écriture.
- **Montant d'un mouvement manuel ou d'un remboursement :** non modifiable. On annule puis on ressaisit.

Choix techniques :

- Changer la source d'une dépense caisse crée une contre-écriture, comme une annulation.
- La contre-écriture est datée du jour de l'annulation, en fuseau de la villa.
- La règle « jamais négative » porte sur le solde total, pas sur le solde à une date passée.
- `activity_logs` contient les opérations saisies, pas les écritures générées.
- Une catégorie désactivée reste acceptée par le serveur, pour ne pas bloquer une dépense saisie hors ligne.

### Décisions de la phase 4

Aucune migration. Choix faits dans l'app :

- **Solde courant d'un mouvement :** cumul par date, puis heure de saisie. Un mouvement annulé reste visible, barré et sans solde. Comme une contre-écriture porte la date de l'annulation, le solde affiché à une date passée n'est pas réécrit.
- **Filtre par mois de la caisse :** il change la liste, les entrées et les sorties, jamais le solde actuel.
- **Répartition d'un remboursement :** les avances les plus anciennes d'abord. Une part corrigée à la main n'est plus recalculée, sauf avec « Auto ».
- **Source proposée d'un remboursement :** la caisse si elle suffit, sinon « Proprio direct ». L'app l'indique.
- Une nouvelle invitation révoque celle qui était en attente.

### Décisions de la phase 5

Migration `20261218090000_realtime` : six tables rejoignent la publication `supabase_realtime`. Les tables financières n'y sont pas, car chaque opération écrit déjà une ligne dans `activity_logs`. Realtime applique les politiques de lecture : seuls les membres de la villa reçoivent le signal.

- **Opérations en attente d'envoi :** l'app les compte dans les soldes et les marque « En attente ». Une opération refusée ne compte pas.
- **Avance en attente :** elle n'est pas proposée au remboursement, le serveur ne la connaît pas encore.

### Décisions de la phase 6

Migrations `20261219090000_notifications`, `20261219090100_push` et `20261219090200_monthly_report`.

- **Types :** `expense_created`, `advance_created`, `top_up_created`, `cash_low`, `reimbursement_created`, `comment_added`, `monthly_report`. Des triggers créent les notifications dans la transaction de l'opération ; une opération refusée ne notifie donc personne.
- **Préférences :** une absence de ligne veut dire « activé ». L'app écrit directement dans `notification_preferences`, sous RLS.
- **Rappel mensuel :** `pg_cron` appelle `private.send_monthly_reports()`, sans Edge Function. L'heure est celle de la villa.
- **Envoi :** un trigger appelle la fonction `push` par `pg_net`, à l'adresse rangée dans `private.push_target`. Sans adresse, rien ne part et la notification reste lisible dans l'app. Un échec d'envoi n'annule jamais l'opération.

### Affichage en euros

Migration `20261220090000_exchange_rates`. Les règles sont dans [PRODUCT_SPEC](PRODUCT_SPEC.md), « Affichage en euros ».

- **Cours figé :** colonne `eur_rate` sur `expenses`, `cashbox_transactions` et `reimbursements`, remplie par le trigger `freeze_rate`. L'app ne l'envoie jamais.
- **Lecture du cours :** `pg_cron` appelle `private.request_exchange_rates()` à 5 h, 11 h et 17 h UTC, puis `private.store_exchange_rates()` cinq minutes après. L'adresse est dans `private.rate_source` ; sans ligne, rien n'est demandé. Source : Frankfurter, fournisseur `BCT`.
- **Opérations sans cours :** celles d'avant la migration sont complétées au premier cours reçu. Cela ne change ni `version`, ni `updated_at`, ni l'historique.
- **Panne ou réponse invalide :** le dernier cours connu reste en service et aucune opération n'est bloquée. Un cours hors de 1 à 20 est refusé.

### Versions de l'app

Migration `20261221090000_app_releases`.

- `app_releases` : une ligne par version publiée (numéro, nom, ce qui change, obligatoire ou non, taille, empreinte). Le fichier est dans le bucket privé `releases`.
- Lecture pour tout compte connecté. Écriture pour personne par l'API, `service_role` compris : `scripts/publish-release.sh` passe par le compte Supabase de Benja.

### Module Stocks

Migrations `20261222090000_stock_schema`, `20261222090100_stock_access`, `20261222090200_stock_activity` (lot 1 du module, décision du 18/12/2026).

- `stock_categories` : 8 catégories par villa, créées par un trigger à la création de la villa (et par la migration pour les villas existantes). Distinctes des catégories de dépenses.
- `stock_items` : produits. Unité fixe (`unit`, `roll`, `pack`, `bottle`, `liter`, `kg`, `box`, `bag`), décimales seulement pour `liter` et `kg`. Seuil ≥ 0, cible facultative. Archivés, jamais supprimés ; deux produits actifs ne partagent pas un nom.
- `stock_movements` : jamais modifiés ni supprimés. Quantité > 0, sens dans `direction`, motif lié au type (`in`, `out`, `adjustment`), commentaire obligatoire pour un ajustement, `quantity_after = quantity_before ± quantity` et jamais négative. Une correction est un nouveau mouvement `reversal` qui nomme celui qu'il annule.
- `stock_receptions` : un achat reçu en stock, avec son `expense_id`. **Aucune table de stock n'a de colonne de montant** : l'argent reste dans la dépense.
- `shopping_items` : liste d'achats partagée, produit ou libellé libre ; « reçu » exige le lien vers la réception.
- `v_stock_levels` : quantité calculée depuis les mouvements, statut (`out`, `low`, `available`) et quantité suggérée `max(0, cible − quantité)`.
- Lecture par les membres de la villa ; aucune écriture directe, `service_role` compris.
- Lot 2 (`20261222090300_rpc_stock_items`) : `create_stock_item(p_payload, p_client_op_id)`, `update_stock_item(p_id, p_changes, p_expected_version)`, `archive_stock_item(p_id, p_expected_version)`, ouvertes au propriétaire et au gérant. La quantité de départ devient un mouvement `in` de motif `initial` (absent de l'historique, la création du produit le raconte). La quantité ne se modifie pas par `update_stock_item` (`FIELD_NOT_EDITABLE`) ; l'unité se fige au premier mouvement (`UNIT_LOCKED`).
- Lot 3 (`20261222090400_rpc_stock_movements`) : `record_stock_movement(p_payload, p_client_op_id)` enregistre une entrée (`in`), une sortie (`out`) ou un ajustement (`adjustment`), avec un motif propre à chaque sens. Pour un ajustement, l'app envoie la quantité comptée (`counted_quantity`) et un commentaire obligatoire : le serveur calcule l'écart et son sens. Une sortie ne dépasse jamais le stock (`STOCK_INSUFFICIENT`), une date n'est jamais future (`DATE_IN_FUTURE`). `reverse_stock_movement(p_id, p_reason, p_client_op_id)` annule un mouvement par un mouvement inverse daté du jour, de motif `reversal`, relié par `reverses_id` ; l'original reste. On n'annule ni une annulation (`MOVEMENT_NOT_REVERSIBLE`), ni deux fois (`ALREADY_VOIDED`), ni un mouvement né d'une réception d'achat (`GENERATED_MOVEMENT`). Les deux fonctions sont idempotentes par `client_op_id` ; l'app met `record_stock_movement` dans sa file d'attente hors ligne, l'annulation demande le réseau.
- Lot 4 (`20261222090500_rpc_stock_purchase`) : un achat de consommables. `create_stock_purchase(p_expense, p_lines, p_client_op_id)` crée la dépense (par `create_expense`, donc avec sa source : caisse, avance du gérant ou paiement direct du propriétaire) et, dans la même transaction, une réception et un mouvement `in` de motif `purchase` par produit, datés du jour de la dépense. `receive_stock_purchase(p_expense_id, p_payload, p_client_op_id)` ajoute des produits à une dépense déjà saisie : aucun argent ne bouge. Les deux sont idempotentes par le `client_op_id` de la réception ; un même produit ne figure qu'une fois par réception (`ITEM_REPEATED`), il faut au moins une ligne (`LINES_REQUIRED`). Le motif `purchase` n'est plus accepté par `record_stock_movement` : une entrée achetée passe toujours par une réception, ce qui empêche de compter deux fois un achat. Les mouvements n'ont pas de montant.
- Roadmap P1.3 (`20261227090000_stock_count`) : l'inventaire rapide. `record_stock_count(p_payload, p_client_op_id)` reçoit la villa, la date, le commentaire et une liste de lignes `{stock_item_id, counted_quantity}`. Il crée un ajustement de motif `count` par produit dont la quantité comptée diffère du stock au moment où le comptage arrive : le comptage fait foi, même s'il est envoyé après une sortie saisie par quelqu'un d'autre (choix 4A). Les produits archivés et les lignes identiques sont ignorés ; la réponse donne le nombre d'ajustements (`adjusted`). La clé de chaque mouvement est `md5(client_op_id || stock_item_id)::uuid` : renvoyer le même comptage ne change rien. Notifications (choix 3A) : un seul produit devenu faible ou épuisé garde l'alerte habituelle ; plusieurs produits donnent une seule notification de synthèse « Inventaire : produits à racheter » sans produit lié, que l'app ouvre sur l'onglet Stocks.
- Lot 5 (`20261222090600_rpc_shopping_list`) : la liste d'achats. `add_shopping_item(p_payload, p_client_op_id)` ajoute un produit du stock ou un libellé libre, avec quantité voulue et priorité facultatives ; idempotente, et un produit déjà ouvert sur la liste (à acheter ou dans le panier) est refusé (`ALREADY_LISTED`). `update_shopping_item(p_id, p_changes, p_expected_version)` change la quantité (vide l'efface), la priorité ou la note. `set_shopping_state(p_id, p_state, p_expected_version)` coche (`bought`), décoche (`to_buy`) ou retire (`cancelled`, la ligne reste) ; cocher ne touche pas au stock. Une ligne reçue ou retirée ne change plus (`ALREADY_RECEIVED`, `ALREADY_VOIDED`). Les lignes d'un achat (`create_stock_purchase`, `receive_stock_purchase`) peuvent porter `shopping_item_id` : la ligne de liste passe à `received` avec la réception ; une ligne libre se règle sans produit ni mouvement. Codes : `PRIORITY_INVALID`, `STATE_INVALID`.
- Lot 6 (`20261222090700_stock_notifications`) : le type de notification `stock_low` (aussi dans `notification_preferences`). Un mouvement qui fait passer un produit actif à un état plus critique (disponible → faible, ou faible/disponible → épuisé) prévient les deux membres, l'auteur compris : « Stock faible » ou « Produit épuisé », avec la quantité restante et le seuil, `entity_type = 'stock_item'`. Relever le seuil au-dessus de la quantité actuelle prévient aussi. Rien ne part quand l'état s'améliore ou reste le même (pas de rappel répété), ni pour un seuil à 0 tant qu'il reste du stock. Le push réutilise le trajet existant.
- Historique : `activity_logs` accepte `stock_item`, `stock_movement`, `stock_reception`, `shopping_item` et l'action `archive`. Les mouvements d'une réception sont racontés par la réception.
- **Ordre de mise en ligne :** l'app 0.7.1 s'arrête sur un type d'historique inconnu. La version qui les ignore (à partir du lot 1) doit être installée sur les deux téléphones avant que quelqu'un enregistre du stock.

### Module Préparer la villa

Décisions de Benja du 18/12/2026 : [PREPARATION.md](PREPARATION.md). Lot 1, migrations `20261225090000_prep_schema` à `20261225090600_prep_realtime`, appliquées sur `villaflow-dev` le 19/12/2026 avec celles des lots 3 et 4 et du choix 3B (jusqu'à `20261225091000_prep_both_members`). Ces migrations s'appelaient `20261223…` jusqu'au 19/12/2026 : elles ont été renommées pour passer après `20261224090000_void_purchase_stock.sql`, déjà appliquée sur `villaflow-dev`. Elles n'avaient été appliquées que sur des bases locales.

- `prep_checklist_items` : la liste de la villa (modèle), par zone (`zone`, `zone_order`, `sort_order`), titre, aide, `is_required`, lien facultatif vers un produit du stock (`stock_item_id`), `is_active`, `version`. La liste par défaut (29 tâches) est créée par un trigger à la création de la villa et par la migration pour les villas existantes (`private.add_prep_checklist`).
- `prep_sessions` : une préparation. `checkin_date` obligatoire, `checkin_time` facultative, `checkout_date` et `checkout_time` facultatives (départ après l'arrivée, heure seulement avec la date), `state` (`in_progress`, `ready`), `closed_by`/`closed_at` remplis seulement quand elle est prête. Index unique partiel : une seule préparation `in_progress` par villa.
- `prep_tasks` : copie figée des tâches du modèle (`checklist_item_id`) plus les tâches ajoutées (`client_op_id`). `state` (`todo`, `done`, `not_applicable`), `na_reason` seulement pour `not_applicable`, `flagged` avec `flag_reason` (`missing_product`, `repair`, `intervention`, `other`), `note`, `done_by`/`done_at` remplis dès que la tâche n'est plus à faire.
- Aucune colonne de montant ni de quantité : une préparation ne touche ni aux dépenses, ni à la caisse, ni au stock.
- RPC, toutes `security definer`, verrou de la villa, verrou optimiste par `version` :
  - ouvertes aux deux rôles : `start_preparation(p_payload, p_client_op_id)` (copie le modèle actif), `update_preparation(p_id, p_changes, p_expected_version)` (titre, check-in, note), `add_prep_task(p_payload, p_client_op_id)`, `add_prep_checklist_item(p_payload, p_client_op_id)`, `update_prep_checklist_item(p_id, p_changes, p_expected_version)`, `deactivate_prep_checklist_item(p_id, p_expected_version)`, `move_prep_checklist_item(p_id, p_direction, p_expected_version)`, `move_prep_checklist_zone(p_property_id, p_zone, p_direction)`, `rename_prep_checklist_zone(p_property_id, p_zone, p_name)` (toutes les tâches actives de la pièce prennent le nouveau nom ; `ZONE_EXISTS` si une autre pièce active porte déjà ce nom, sans tenir compte des majuscules), `deactivate_prep_checklist_zone(p_property_id, p_zone)` (désactive toutes les tâches actives de la pièce, sans suppression physique ; migration `20261229090000_prep_checklist_zones`) ;
  - ouvertes aux deux rôles aussi depuis le choix 3B du 19/12/2026 (`20261225091000_prep_both_members.sql`, qui retire le refus `MANAGER_ONLY`) : `set_prep_task_state(p_id, p_state, p_na_reason, p_expected_version)`, `flag_prep_task(p_id, p_flag_reason, p_expected_version)` (raison vide = retirer ; depuis `20261228090000_prep_flag_resolved`, raison vide = correction traitée), `update_prep_task_note(p_id, p_note, p_expected_version)`, `close_preparation(p_id, p_expected_version)` (refus `REQUIRED_TASKS_LEFT`), `reopen_preparation(p_id, p_expected_version)`.
  - Les créations sont idempotentes par `client_op_id`. Aucune RPC de ce module ne passe par la file hors ligne.
- Historique : `activity_logs` accepte `prep_session`, `prep_task` et les actions `close`, `reopen`. Depuis `20261225090700_prep_activity_quiet.sql`, seules la clôture et la réouverture d'une préparation y sont écrites ; les tâches n'y figurent plus. L'app 0.8.0 ignore ces lignes (type inconnu) sans s'arrêter.
- Roadmap P1.4 (`20261228090000_prep_flag_resolved`) : « Correction traitée ». Nouvelles colonnes de `prep_tasks` : `flagged_at` / `flagged_by` (qui a posé le point, quand), `resolved_reason` / `resolved_at` / `resolved_by` (le point traité garde sa raison, qui l'a traité, quand). `resolve_prep_flag(p_id, p_expected_version)` marque le point traité, pour les deux membres, pendant la préparation ou après sa clôture (choix 1A) ; refus `NOT_FLAGGED`, `VERSION_CONFLICT`, `NOT_FOUND`. Un point traité quitte `flag_reason` (donc `flagged = false`) : l'app 0.9.0, qui lit le point dans `flag_reason`, cesse simplement de l'afficher, comme avant quand on retirait un point. Reposer un point traité en crée un nouveau et prévient de nouveau l'autre compte. Rien n'est effacé.
- Notifications : types `prep_ready` (clôture, au propriétaire) et `prep_flagged` (nouvelle tâche « à traiter »), aussi dans `notification_preferences`. L'app 0.8.0 affiche un type inconnu avec son titre et son texte.
- Temps réel (`20261225090600_prep_realtime`, décision de Benja du 18/12/2026) : les trois tables sont dans la publication `supabase_realtime`, pour qu'une tâche cochée apparaisse aussitôt sur l'autre téléphone. Les politiques `members_read` filtrent les événements par villa (tests `10_realtime` et `20_preparation`).

### Codes d'erreur

Les RPC renvoient `P0001` avec un code stable dans `message`, à traduire côté app :

| Domaine | Codes |
|---|---|
| Accès | `NOT_AUTHENTICATED`, `NOT_A_MEMBER`, `OWNER_ONLY`, `NOT_FOUND` |
| Saisie | `AMOUNT_INVALID`, `DATE_REQUIRED`, `TITLE_REQUIRED`, `NAME_REQUIRED`, `REASON_REQUIRED`, `EMAIL_INVALID`, `CATEGORY_INVALID`, `FUNDING_SOURCE_INVALID`, `PAYMENT_SOURCE_INVALID`, `TYPE_INVALID`, `DIRECTION_INVALID`, `CHANGES_REQUIRED`, `FIELD_NOT_EDITABLE` |
| Caisse | `INSUFFICIENT_CASH`, `OPENING_BALANCE_EXISTS`, `GENERATED_MOVEMENT` |
| Avances | `NO_ACTIVE_MANAGER`, `ADVANCE_ALREADY_REIMBURSED`, `AMOUNT_BELOW_REIMBURSED`, `ADVANCE_INVALID`, `ADVANCE_DUPLICATED`, `ALLOCATIONS_REQUIRED`, `ALLOCATIONS_MISMATCH`, `ALLOCATION_EXCEEDS_REMAINING` |
| Notifications | `TOKEN_REQUIRED` |
| Stocks | `QUANTITY_INVALID`, `UNIT_INVALID`, `UNIT_LOCKED`, `NAME_TAKEN`, `ALREADY_ARCHIVED`, `STOCK_INSUFFICIENT`, `QUANTITY_UNCHANGED`, `REASON_INVALID`, `DATE_IN_FUTURE`, `MOVEMENT_NOT_REVERSIBLE`, `GENERATED_MOVEMENT`, `LINES_REQUIRED`, `ITEM_REPEATED` |
| Préparation | `CHECKIN_DATE_REQUIRED`, `CHECKIN_DATE_PAST`, `DATE_INVALID`, `TIME_INVALID`, `ZONE_REQUIRED`, `STOCK_ITEM_INVALID`, `PREPARATION_ALREADY_OPEN`, `PREPARATION_CLOSED`, `PREPARATION_NOT_CLOSED`, `REQUIRED_TASKS_LEFT`, `FLAG_REASON_INVALID`, `STATE_INVALID` |
| Concurrence | `VERSION_CONFLICT`, `ALREADY_VOIDED`, `CLIENT_OP_ID_REQUIRED`, `CLIENT_OP_ID_CONFLICT` |
| Membres | `ALREADY_A_MEMBER`, `MANAGER_ALREADY_ACTIVE`, `MEMBER_NOT_FOUND`, `INVITATION_NOT_FOUND`, `INVITATION_NOT_PENDING`, `INVITATION_EXPIRED` |

Envoyer les montants en chaînes (`"12.345"`). PostgREST les renvoie en nombres JSON : les lire en `BigDecimal` depuis le texte brut, sans passer par `Double`.

## Organisation dans le dépôt

| Élément | Emplacement |
|---|---|
| Migrations versionnées | `supabase/migrations/<horodatage>_<nom>.sql` |
| Données de test (seed) | `supabase/seed.sql` |
| Tests pgTAP | `supabase/tests/*.test.sql` (`supabase test db`) |
| Edge Functions | `supabase/functions/<nom>/` |

Conventions de migration : une migration = un sujet ; jamais de modification d'une migration déjà appliquée en `prod` ; chaque migration documentée dans ce fichier si elle change le modèle.
