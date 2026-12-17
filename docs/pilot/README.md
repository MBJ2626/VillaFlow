# Pilote de VillaFlow

Deux semaines d'usage réel par le propriétaire et le gérant, avec les vraies dépenses de la villa.

| Document | Pour qui |
|---|---|
| [INSTALLER](INSTALLER.md) | Le propriétaire et le gérant, sur leur téléphone |
| [PUBLIER](PUBLIER.md) | Proposer une nouvelle version de l'app aux téléphones |
| [SAUVEGARDE](SAUVEGARDE.md) | Copier les données, et les remettre en place |
| [JOURNAL](JOURNAL.md) | Noter chaque retour pendant les deux semaines |

## 1. Essai de la première version signée

Sur `villaflow-dev`, avec des données d'essai.

- [x] Accord de Benja, puis migration `20261221090000_app_releases` sur `villaflow-dev`.
- [ ] Clé de signature copiée à deux endroits (voir `LISEZ-MOI.txt` dans `~/VillaFlow-signature`).
- [x] App 0.7.0 installée à la main sur les deux téléphones ([INSTALLER](INSTALLER.md)).
- [ ] Version 0.7.1, publiée le 17/12/2026, installée depuis l'app sur chaque téléphone.

### À vérifier sur les deux téléphones

Un téléphone récent et un téléphone d'entrée de gamme. L'émulateur ne remplace pas ces essais.

- [ ] Dépense avec photo, saisie en moins d'une minute.
- [ ] Saisie en 3G, puis en mode avion. Au retour du réseau, l'opération apparaît une seule fois chez l'autre.
- [ ] Coupure pendant l'envoi d'une photo : l'envoi reprend seul.
- [ ] Mise à jour lancée alors qu'une dépense attend le réseau : elle est toujours là après.
- [ ] Notification reçue, app fermée.
- [ ] CSV ouvert dans Excel en français, accents et montants corrects.
- [ ] Grande taille de texte dans les réglages Android : les écrans restent lisibles.

## 2. Passage aux données réelles

Décision de Benja, le 17/12/2026 : `villaflow-dev` devient la base réelle. Pas de second projet, car l'offre gratuite en permet deux et ils sont déjà pris.

- [x] Sauvegarde complète, puis données d'essai effacées. Comptes, villa, membres, catégories et cours de change gardés.
- [x] Version 0.7.1 publiée. Elle vide aussi la copie gardée sur chaque téléphone, mais garde ce qui attend le réseau.

Depuis cette date, les essais se font sur la base locale. **Jamais de seed ni de test sur `villaflow-dev`.**

## 3. Premier jour

1. Les espèces sont comptées et saisies avec « Indiquer l'argent en caisse ».
2. Chacun ajoute une vraie dépense et vérifie qu'elle apparaît chez l'autre.

## 4. Pendant deux semaines

- Les retours vont dans le [JOURNAL](JOURNAL.md), même les petits.
- Chaque jour d'usage : une sauvegarde ([SAUVEGARDE](SAUVEGARDE.md)). Le cahier demande une sauvegarde quotidienne, et l'offre gratuite n'en fait aucune.
- Une fois par semaine : la caisse comptée, comparée au solde de l'app.
- Un bug qui fausse un montant ou empêche de saisir se corrige tout de suite. Le reste attend la fin.

## 5. Fin du pilote

Le pilote est réussi si les deux ont utilisé l'app pendant deux semaines, si la caisse comptée correspond au solde et s'il ne reste aucun bug bloquant. Le bilan décide de la suite : lot 2, Google Play, ou corrections.

## Installation hors de Google Play en 2027

Google prévoit d'exiger en 2027 que toute app installée sur un téléphone Android certifié vienne d'un développeur identifié. Les mises à jour sont concernées. Sans cela, l'installation passera par un réglage avancé, avec une attente d'un jour. La date pour la Tunisie n'est pas annoncée.

Un compte gratuit « distribution limitée » couvre jusqu'à 50 appareils, sans pièce d'identité. Il suffit pour VillaFlow. Benja doit le créer avec son compte Google, puis y déclarer l'app `tn.villaflow.app` et l'empreinte de la clé de signature. Source : [developer.android.com/developer-verification](https://developer.android.com/developer-verification), lue le 17/12/2026.
