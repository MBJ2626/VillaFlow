# supabase/

Backend Supabase de VillaFlow. Modèle, fonctions et codes d'erreur : [DATABASE](../docs/DATABASE.md). Accès : [SECURITY](../docs/SECURITY.md).

| Dossier | Contenu |
|---|---|
| `migrations/` | Schéma, vues, accès, historique, stockage, fonctions RPC |
| `tests/` | Tests pgTAP ; `fixtures.psql` est chargé par chaque fichier |
| `scripts/` | Test de deux dépenses simultanées |
| `templates/` | Email du code de connexion |
| `functions/` | Edge Functions (phase 6) |
| `seed.sql` | 1 villa, 2 membres, 30 opérations |

## En local

Il faut Docker et [Supabase CLI](https://supabase.com/docs/guides/local-development/cli/getting-started).

```bash
supabase start
supabase db reset
supabase test db
```

Les ports sont en 553xx pour cohabiter avec un autre projet Supabase local : API 55321, base 55322, Studio 55323, emails 55324.

Comptes du seed : `proprietaire@villaflow.test` et `gerant@villaflow.test`. Demander un code, puis le lire sur http://127.0.0.1:55324.

## Variables d'environnement

| Variable | Usage | Où la trouver | Où la ranger |
|---|---|---|---|
| `SUPABASE_URL` | App Android | `supabase status`, ou tableau de bord du projet | `android/local.properties` |
| `SUPABASE_ANON_KEY` | App Android | Idem | `android/local.properties` |
| `SUPABASE_SERVICE_ROLE_KEY` | Edge Functions (phase 6) | Fournie par Supabase aux fonctions | Jamais dans l'app ni le dépôt |

## Projets en ligne

`dev` sert au développement. `prod` sera créé juste avant le pilote.

```bash
supabase login
supabase link --project-ref <ref>
supabase db push
```

Ne pas envoyer le seed en ligne. Sur chaque projet, vérifier que la confirmation d'email est activée, que le code a 6 chiffres et que les emails « Confirm signup » et « Magic Link » reprennent `templates/code.html`. Les modèles d'email et l'envoi au gérant demandent un SMTP personnalisé.
