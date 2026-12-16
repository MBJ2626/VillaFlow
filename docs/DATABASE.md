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

## Organisation dans le dépôt

| Élément | Emplacement |
|---|---|
| Migrations versionnées | `supabase/migrations/<horodatage>_<nom>.sql` |
| Données de test (seed) | `supabase/seed.sql` |
| Tests pgTAP | `supabase/tests/*.test.sql` (`supabase test db`) |
| Edge Functions | `supabase/functions/<nom>/` |

Conventions de migration : une migration = un sujet ; jamais de modification d'une migration déjà appliquée en `prod` ; chaque migration documentée dans ce fichier si elle change le modèle.
