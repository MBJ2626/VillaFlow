# supabase/

Backend Supabase de VillaFlow. Modèle, fonctions et codes d'erreur : [DATABASE](../docs/DATABASE.md). Accès : [SECURITY](../docs/SECURITY.md).

| Dossier | Contenu |
|---|---|
| `migrations/` | Schéma, vues, accès, historique, stockage, fonctions RPC |
| `tests/` | Tests pgTAP ; `fixtures.psql` est chargé par chaque fichier |
| `scripts/` | `concurrency.sh` : deux dépenses simultanées. `push.sh` : trajet complet d'une notification avec un faux serveur Google. `security.mjs` : l'API attaquée de l'extérieur. `backup.sh` : sauvegarde puis restauration |
| `templates/` | Email du code de connexion |
| `functions/push` | Envoi des notifications par FCM |
| `seed.sql` | 1 villa, 2 membres, 30 opérations |
| `seed_fifty_operations.sql` | Une autre villa et ses 2 membres, 50 opérations aux soldes calculés à la main |

## En local

Il faut Docker et [Supabase CLI](https://supabase.com/docs/guides/local-development/cli/getting-started).

```bash
supabase start
supabase db reset
supabase test db
```

Les ports sont en 553xx pour cohabiter avec un autre projet Supabase local : API 55321, base 55322, Studio 55323, emails 55324.

Logins du seed : `proprietaire` et `gerant` (Villa Yasmine), `nouveau` et `invite` (sans villa, pour le test de parcours Android), `controle` et `controle-gerant` (Villa Contrôle, les 50 opérations). Leur mot de passe commun est dans `seed.sql` ; il n'existe qu'en local.

## Variables d'environnement

| Variable | Usage | Où la trouver | Où la ranger |
|---|---|---|---|
| `SUPABASE_URL` | App Android | `supabase status`, ou tableau de bord du projet | `android/local.properties` |
| `SUPABASE_ANON_KEY` | App Android | Idem | `android/local.properties` |
| `FIREBASE_SERVICE_ACCOUNT` | Fonction `push` | Console Firebase, Paramètres du projet, Comptes de service, « Générer une nouvelle clé privée » | Secret des Edge Functions, jamais dans l'app ni le dépôt |
| `SUPABASE_SERVICE_ROLE_KEY` | Edge Functions | Fournie par Supabase aux fonctions | Jamais dans l'app ni le dépôt |

## Projets en ligne

`villaflow-dev` porte les données réelles depuis le 17/12/2026. Les essais et le seed restent sur la base locale.

```bash
supabase login
supabase link --project-ref <ref>
supabase db push --remote --dry-run
supabase db push --remote
```

Sans `--remote`, la commande vise la base locale.

Ne pas envoyer le seed en ligne.

### Notifications

Une fois par projet en ligne, après `supabase db push --remote` :

1. Déployer la fonction : `supabase functions deploy push --remote=<ref>`.
2. Poser la clé Firebase, sans l'afficher : `supabase secrets set FIREBASE_SERVICE_ACCOUNT="$(cat <fichier>.json)" --remote=<ref>`. Supprimer ensuite le fichier téléchargé.
3. Dans l'éditeur SQL, donner l'adresse de la fonction : `insert into private.push_target (url) values ('https://<ref>.supabase.co/functions/v1/push');`

Pour couper l'envoi, supprimer cette ligne. Les notifications restent visibles dans l'app.

### Cours de change

La migration `exchange_rates` programme la lecture du cours. Pour ne pas attendre la première heure prévue, dans l'éditeur SQL :

1. `select private.request_exchange_rates();`
2. Une minute après : `select private.store_exchange_rates();`
3. Vérifier : `select * from exchange_rates order by rate_date desc limit 3;`

Appliquer la migration avant de remettre une app 0.6.0 ou plus récente : elle lit ces colonnes. L'app 0.5.0 marche avec ou sans.

### Versions de l'app

Appliquer la migration `app_releases` avant de remettre une app 0.7.0 ou plus récente. Sans elle, l'app marche mais ne trouve pas ses mises à jour. Publier : [PUBLIER](../docs/pilot/PUBLIER.md). Sauvegarder : [SAUVEGARDE](../docs/pilot/SAUVEGARDE.md).

### Comptes

L'app n'a pas d'inscription. Sur chaque projet, dans le tableau de bord Supabase :

1. **Authentication → Sign In / Providers** : désactiver « Allow new users to sign up ».
2. **Authentication → Users → Add user → Create new user** : créer `<login>@villaflow.test` avec un mot de passe, en cochant « Auto Confirm User ». Une fois pour le propriétaire, une fois pour le gérant.

Dans l'app, on saisit seulement `<login>`. Un mot de passe se change au même endroit.

`templates/code.html` ne sert plus. Il est gardé pour un éventuel retour de la vérification par email.

### Dépannage

`supabase start` refuse de démarrer avec « postgrest … not found » : la version du projet en ligne n'a pas encore d'image publique. Supprimer `supabase/.temp/rest-version`.
