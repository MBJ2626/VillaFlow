# Sauvegarder et restaurer

## Quelle offre

| | Gratuite | Pro (à partir de 25 $ par mois) |
|---|---|---|
| Sauvegarde automatique | Aucune | Chaque jour, gardée 7 jours |
| Justificatifs dans la sauvegarde | Non | Non |
| Mise en pause | Après une semaine sans activité | Jamais |

Source : [supabase.com/docs/guides/platform/backups](https://supabase.com/docs/guides/platform/backups) et la page des tarifs, lues le 17/12/2026. Dans les deux cas, les photos et PDF ne sont copiés que par le script ci-dessous.

## Sauvegarder

```bash
scripts/backup.sh --remote=<ref>
```

La copie va dans `~/VillaFlow-sauvegardes/`. Elle contient les comptes, les opérations et les justificatifs. Le script vérifie que chaque justificatif est complet et que rien n'a changé pendant la copie. Il ne modifie rien en ligne.

Le dossier contient des données privées et l'empreinte des mots de passe. Le garder sur un disque chiffré, et en mettre une copie ailleurs que sur le Mac.

N'y sont pas : les sessions, l'adresse de la fonction `push`, et les versions de l'app. Après une restauration, chacun se reconnecte avec le même mot de passe.

## Restaurer

Toujours dans un projet **vide** : le script refuse un projet qui a déjà des comptes.

1. Créer un projet Supabase et lui envoyer les migrations : `supabase db push --remote=<ref>`.
2. `scripts/restore.sh --remote=<ref> <dossier de la sauvegarde>`
3. Le script compare les nombres, les soldes et chaque opération avec la sauvegarde. Il s'arrête à la moindre différence.
4. Refermer l'inscription et rebrancher les notifications : [supabase/README](../../supabase/README.md).
5. Construire une app pour ce projet, et l'installer après avoir désinstallé l'ancienne.

Si l'envoi des justificatifs s'interrompt, repartir d'un projet vide.

## Essai

`supabase/scripts/backup.sh` fait l'aller-retour sur la base locale : copie, base vidée, restauration, connexion, reçu identique, nouvelle dépense. Réussi le 17/12/2026. La première sauvegarde de `villaflow-dev` date du même jour. La restauration dans un projet en ligne vide reste à essayer.
