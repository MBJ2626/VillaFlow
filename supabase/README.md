# supabase/

Backend Supabase de VillaFlow. **Rempli en phase 1** (voir [ROADMAP](../docs/ROADMAP.md)).

| Dossier | Contenu |
|---|---|
| `migrations/` | Tables, contraintes, index, vues, fonctions RPC, triggers, RLS — `<horodatage>_<nom>.sql` |
| `tests/` | Tests pgTAP (`supabase test db`) — scénarios de [TEST_PLAN](../docs/TEST_PLAN.md) |
| `functions/` | Edge Functions (push FCM, rappel mensuel) |
| `seed.sql` | Jeu de données de développement (à créer) |

Environnements : deux projets Supabase, `dev` et `prod`. La clé `service_role` ne quitte jamais les secrets serveur / CI. Modèle et règles : [DATABASE](../docs/DATABASE.md), [SECURITY](../docs/SECURITY.md).
