# Publier une nouvelle version de l'app

Sur le Mac qui a la clé de signature (`~/VillaFlow-signature`) et le fichier `android/app/google-services.json`.

1. Augmenter `versionCode` et `versionName` dans `android/app/build.gradle.kts`.
2. Lancer les tests : `cd android && ./gradlew ktlintCheck lintDebug testDebugUnitTest`.
3. Si la version a besoin d'une migration, l'appliquer **avant** de publier. La migration doit laisser marcher l'ancienne app, qui reste installée un moment.
4. Publier, avec ce qui change en une phrase. Les deux membres la lisent avant d'accepter.

```bash
scripts/publish-release.sh --remote=<ref> "Les reçus s'ouvrent plus vite."
```

Le script construit l'APK, vérifie la signature et le numéro de version, puis demande « oui » avant d'envoyer quoi que ce soit. Chaque téléphone propose la version au démarrage de l'app. Si elle était déjà ouverte, il faut y revenir après une pause, et la dernière vérification doit dater d'au moins six heures. Paramètres permet de vérifier tout de suite.

| Option | Effet |
|---|---|
| `--mandatory` | « Plus tard » disparaît. À réserver au cas où l'ancienne app ne peut plus marcher |
| `--apk-only` | Construit et vérifie l'APK sans rien publier. Sert à la première installation |
| `--local` | Essai sur l'émulateur avec la base locale |

## Retirer une version

Android n'installe jamais une version plus ancienne. Pour revenir en arrière, publier l'ancien code avec un numéro plus grand.

Pour arrêter de proposer une version que personne n'a encore installée, dans l'éditeur SQL :

```sql
delete from app_releases where version_code = <numéro>;
```

## La clé de signature

Sans elle, plus aucune mise à jour : il faudrait désinstaller l'app partout. Avec elle, quelqu'un pourrait signer une fausse app. Elle n'est donc ni dans le dépôt, ni dans GitHub Actions. Le dossier doit exister en deux copies hors du Mac.
