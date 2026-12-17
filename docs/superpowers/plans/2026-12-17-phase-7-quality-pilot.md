# Phase 7 : qualité et pilote

> **Exécution :** dans la session principale, tâche par tâche (superpowers:executing-plans), tests écrits avant le code.

**But :** les 18 scénarios du §11 passent, aucun bug bloquant, l'app se met à jour seule sur les deux téléphones, tout est prêt pour le pilote.

**Hors de cette phase :** Google Play (décision de Benja, 17/12/2026).

**Référence :** [cahier v1.2](../../VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md), phase 7, §8.6 et §11. Mise à jour par Supabase : choix de Benja du 17/12/2026 (« méthode 1 »).

## Approches étudiées

| Où l'app lit la dernière version | Pour | Contre |
|---|---|---|
| **Table `app_releases` et bucket privé `releases` (retenue)** | Mêmes droits que le reste, testables en pgTAP ; l'APK n'est pas public | Il faut être connecté : une app qui ne peut plus se connecter se répare avec un APK envoyé à la main |
| Bucket public avec un fichier JSON | Marche sans connexion | APK et adresse du serveur lisibles par tous |

| Comment Android installe | Pour | Contre |
|---|---|---|
| **`PackageInstaller` (retenue)** | Donne le résultat : refusé, annulé, signature différente, place insuffisante | Plus de code |
| Ouvrir le fichier APK | Très court | Aucun retour en cas d'échec |

| APK remis | Pour | Contre |
|---|---|---|
| **Version `release` réduite par R8 (retenue)** | Plusieurs fois plus léger en 3G, non débogable | À essayer telle quelle : une variante `rehearsal` la lance sur la base locale |
| APK debug signé avec la clé définitive | Déjà éprouvé | Plus de 20 Mo, débogable |

## Décisions

| # | Décision | Raison |
|---|---|---|
| 1 | La clé vit dans `~/VillaFlow-signature`, hors du dépôt, et n'est pas copiée dans la CI | Le dépôt est public ; une seule personne publie |
| 2 | Vérification au lancement, puis au retour dans l'app si la dernière date de plus de 6 h | Pas d'appel à chaque retour de l'appareil photo |
| 3 | Une seule fenêtre, par-dessus l'écran : une saisie en cours n'est jamais perdue | Elle se ferme avec « Plus tard » ; la ligne reste dans Paramètres |
| 4 | Version obligatoire : la fenêtre n'a plus « Plus tard ». Sans réseau, elle ne s'affiche pas | Le gérant doit pouvoir saisir hors ligne |
| 5 | Une version intermédiaire obligatoire le reste pour qui l'a sautée | Sinon la suivante annulerait l'obligation |
| 6 | Taille et empreinte SHA-256 vérifiées avant l'installation ; Android vérifie ensuite la signature | Téléchargement coupé ou fichier remplacé |
| 7 | Personne n'écrit dans `app_releases` par l'API. Une version se publie avec un script, depuis le Mac | Un compte volé ne peut pas pousser une app |
| 8 | Sauvegarde par script : base, comptes et fichiers | Les sauvegardes Supabase ne contiennent pas les fichiers, et le plan gratuit n'en a aucune |

## Points à risque vérifiés

1. Mise à jour installée alors que des saisies attendent l'envoi : rien ne se perd. Essayé à la main sur l'émulateur, la dépense arrive une seule fois.
2. Téléchargement coupé ou fichier modifié : rien ne s'installe.
3. Compte sans session, `anon`, membre : aucun ne peut publier ni remplacer un APK.
4. Membre retiré dont le jeton d'accès est encore valable : lecture, écriture, fichiers et temps réel refusés.
5. Restauration sur une base vide : mêmes soldes, mêmes fichiers, connexion possible.

## Tâches

- [x] **1. Signature** : clé, lecture par Gradle, variante `release` réduite, essai de la variante `rehearsal`
- [x] **2. Base** : migration `app_releases`, pgTAP `13_app_releases`
- [x] **3. App** : domaine, téléchargement, installation, fenêtre, ligne dans Paramètres
- [x] **4. Publication** : `scripts/publish-release.sh`, essai complet sur l'émulateur
- [x] **5. Parcours manquants du §11** : 4, 13, 14, 15, 16, 18
- [x] **6. Sécurité** : revue des droits, `security.mjs` par l'API réelle
- [x] **7. Sauvegarde et restauration** : scripts, essai en local
- [x] **8. Pilote** : guide, journal, cahier à jour, PR

À faire avec Benja, car cela touche un service en ligne : migration sur `villaflow-dev`, projet `prod`, premiers APK signés.
