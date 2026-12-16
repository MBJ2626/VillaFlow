# Phase 1 : socle backend Supabase

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant les migrations.

**But :** une base Postgres locale complète (tables, RLS, RPC, historique, stockage, seed) dont les règles du §4 sont prouvées par pgTAP.

**Architecture :** l'app lit les tables et les vues sous RLS. Elle écrit les données financières uniquement par des fonctions `security definer` qui verrouillent la ligne de la villa. Les fonctions internes vivent dans le schéma `private`, non exposé par l'API.

**Référence :** [cahier v1.2](../../VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md), §3, §4, §7, §11.

## Contraintes globales

- `numeric(12,3)`, montant > 0, plus de 3 décimales refusé (pas d'arrondi silencieux).
- Soldes calculés, caisse jamais négative, aucune suppression.
- `client_op_id` obligatoire sur chaque création financière, `version` sur chaque modification.
- RLS sur toutes les tables ; aucun droit pour `anon`.
- Erreurs métier : `SQLSTATE P0001` et un code stable en message (`INSUFFICIENT_CASH`…), que l'app traduira.

## Décisions validées ou prises

| # | Décision | Origine |
|---|---|---|
| 1 | Annuler une dépense ou un remboursement payé par la caisse : la sortie reste `active`, une entrée `adjustment` liée par `reverses_id` la compense | Plan accepté par Benja, 16/12/2026 |
| 2 | Annuler un mouvement manuel : `voided`, exclu du solde, sans contre-écriture | Idem |
| 3 | Ajout de `create_property`, `update_cash_movement`, `update_reimbursement` (champs descriptifs seulement pour les deux dernières) | Idem |
| 4 | Projet `prod` créé juste avant le pilote | Idem |
| 5 | `invite_member` et `remove_member` reçoivent aussi `p_property_id`, car le modèle permet plusieurs villas | Choix technique |
| 6 | Changer la source d'une dépense caisse crée une contre-écriture, comme une annulation | Choix technique |
| 7 | Le journal ne contient que les opérations saisies, pas les écritures générées | Choix technique |
| 8 | Une catégorie désactivée reste acceptée par le serveur, pour ne pas bloquer une dépense saisie hors ligne | Choix technique |

## Interfaces

```
create_property(p_name text, p_address text, p_client_op_id uuid) -> properties
invite_member(p_property_id uuid, p_email text) -> invitations
accept_invitation(p_invitation_id uuid) -> property_members
remove_member(p_property_id uuid, p_user_id uuid) -> property_members
create_expense(p_payload jsonb, p_client_op_id uuid) -> expenses
update_expense(p_id uuid, p_changes jsonb, p_expected_version int) -> expenses
void_expense(p_id uuid, p_reason text) -> expenses
create_cash_movement(p_payload jsonb, p_client_op_id uuid) -> cashbox_transactions
update_cash_movement(p_id uuid, p_changes jsonb, p_expected_version int) -> cashbox_transactions
void_cash_movement(p_id uuid, p_reason text) -> cashbox_transactions
create_reimbursement(p_payload jsonb, p_allocations jsonb, p_client_op_id uuid) -> reimbursements
update_reimbursement(p_id uuid, p_changes jsonb, p_expected_version int) -> reimbursements
void_reimbursement(p_id uuid, p_reason text) -> reimbursements
```

`p_allocations` : `[{"advance_id": uuid, "amount": "12.500"}]`. Les montants voyagent en chaînes.

## Points à risque couverts par un test

1. Deux téléphones dépensent le reste de la caisse en même temps : une seule dépense passe (`supabase/scripts/concurrency.sh`).
2. Montant à 4 décimales, `NaN`, nul ou négatif : refusé.
3. Catégorie ou avance d'une autre villa : refusée.
4. Passage caisse, puis avance, puis caisse : le solde reste exact.
5. Gérant retiré puis réinvité : il retrouve l'accès, sans doublon.

## Tâches

Chaque tâche : écrire le test, le voir échouer, écrire la migration, `supabase db reset && supabase test db`, committer.

- [x] **1. Schéma et vues** : `migrations/*_schema.sql`, `*_views.sql` ; `tests/01_schema.test.sql`
- [x] **2. Accès, historique et stockage** : `*_access.sql`, `*_activity.sql`, `*_storage.sql` ; `tests/02_access.test.sql`
- [x] **3. Membres** : `*_rpc_members.sql` ; `tests/03_members.test.sql`
- [x] **4. Caisse et dépenses** : `*_rpc_cash.sql`, `*_rpc_expenses.sql` ; `tests/04_cash.test.sql`, `tests/05_expenses.test.sql`
- [x] **5. Remboursements** : `*_rpc_reimbursements.sql` ; `tests/06_reimbursements.test.sql`
- [x] **6. Seed et concurrence** : `seed.sql`, `supabase/scripts/concurrency.sh` ; `tests/07_seed.test.sql` compare les soldes à un calcul manuel
- [x] **7. Docs** : `DATABASE.md`, `SECURITY.md`, `TEST_PLAN.md`, `ROADMAP.md`, `supabase/README.md`
