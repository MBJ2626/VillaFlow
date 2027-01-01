# VillaFlow — Spécification produit

> Extrait du cahier des charges v1.2 ([source](VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md)). En cas de divergence, **le cahier v1.2 fait foi** jusqu'à ce qu'une décision documentée le modifie.

Contenu : changements v1.2, vision, permissions, **règles financières (§4)**, fonctionnalités, écrans, périmètre, indicateurs, décisions. Modèle de données : [DATABASE.md](DATABASE.md) · Sécurité : [SECURITY.md](SECURITY.md) · Architecture : [ARCHITECTURE.md](ARCHITECTURE.md).

## 0. Changements par rapport à la v1.1

| # | Sujet | v1.1 | Décision v1.2 |
|---|---|---|---|
| 1 | Plateforme | PWA ou mobile, non tranché | **Application Android native** (Kotlin + Jetpack Compose) |
| 2 | Sources de financement | Caisse, argent perso du gérant | **+ Paiement direct du propriétaire** (`owner_direct`) |
| 3 | Mouvements de caisse | 4 types, sens implicite | **6 types + champ `direction` (in/out)**, montant toujours positif |
| 4 | Remboursement via caisse | Sortie de caisse sans type dédié | Type `reimbursement` + lien `reimbursement_id` |
| 5 | Précision des montants | « Montants exacts » | **`numeric(12,3)`** (le dinar tunisien a 3 décimales : millimes) |
| 6 | Modification / suppression | Non défini | **Pas de suppression.** Modification encadrée + **annulation** avec contre-écritures (§4.5) |
| 7 | Solde de caisse négatif | Non défini | **Interdit.** Proposition de basculer la dépense en avance perso |
| 8 | Anti-doublon | Exigé, pas de mécanisme | **`client_op_id` (UUID) unique** sur chaque écriture créée par l'app |
| 9 | Hors ligne | Complet avec résolution de conflits | **Création hors ligne uniquement**, modification/annulation en ligne, verrou optimiste (`version`) |
| 10 | Budgets | Mentionnés, non spécifiés | **Reportés au lot 2** (après MVP) |
| 11 | Seuil « caisse faible » | Non défini | **Paramètre par villa, 200 DT par défaut** |
| 12 | Catégories par le gérant | « Selon configuration » | **Réglage propriétaire `manager_can_manage_categories`, activé par défaut** |
| 13 | Justificatifs | `expense_id (ou transaction_id)` | **3 clés étrangères nullable + contrainte « exactement une »** |
| 14 | Invitation | Non défini | **Compte créé par le propriétaire, login et mot de passe, sans email** (décision du 16/12/2026, remplace le code OTP par email) |
| 15 | Nombre de gérants | Implicite | **Un seul gérant actif au MVP**, modèle prêt pour plusieurs |
| 16 | Exports | PDF + CSV | **Générés sur le téléphone**, partagés via le menu de partage Android |
| 17 | Écritures financières | « Transaction atomique » | **Uniquement via fonctions RPC Postgres** ; aucune écriture directe dans les tables |

## 1. Vision du produit

VillaFlow permet au propriétaire d'une villa et à son gérant de suivre ensemble les dépenses, les mouvements de caisse et les avances personnelles engagées pour la villa. Les deux utilisateurs partagent la même visibilité financière et peuvent tous les deux ajouter des opérations. Les données sont synchronisées en temps réel dès qu'une connexion est disponible.

### Philosophie (inchangée, règle non négociable)

**VillaFlow est un outil de collaboration et de transparence, pas un outil de surveillance ou de contrôle du gérant.**

- Espace financier commun, mêmes données pour les deux.
- Les deux enregistrent dépenses et mouvements.
- Aucune validation obligatoire, aucun bouton « approuver / refuser ».
- Aucun système de notation, suspicion, signalement ou classement.
- L'historique sert de mémoire commune, présenté de façon neutre.

Les différences de permissions portent uniquement sur l'administration de l'espace.

## 2. Problème à résoudre

Les dépenses sont aujourd'hui dispersées entre messages, appels, photos de reçus, notes et fichiers Excel : oublis, mauvaise visibilité sur la caisse, avances difficiles à retrouver. VillaFlow centralise tout dans un espace partagé.

## 3. Utilisateurs et permissions

### 3.1 Matrice des permissions

| Action | Propriétaire | Gérant |
|---|:---:|:---:|
| Voir toutes les opérations et justificatifs | Oui | Oui |
| Ajouter une dépense | Oui | Oui |
| Modifier une opération (avec historique) | Oui | Oui |
| Annuler une opération (avec motif) | Oui | Oui |
| Ajouter un justificatif / commentaire | Oui | Oui |
| Enregistrer un mouvement de caisse | Oui | Oui |
| Enregistrer un remboursement | Oui | Oui |
| Consulter soldes, avances, rapports | Oui | Oui |
| Exporter PDF / CSV | Oui | Oui |
| Gérer les catégories | Oui | Si `manager_can_manage_categories` = vrai (défaut) |
| Paramètres de la villa (nom, seuil caisse faible, réglages) | Oui | Non |
| Inviter / retirer un membre | Oui | Non |

Toutes les permissions sont appliquées **côté serveur** (RLS + fonctions RPC). L'interface ne fait que refléter ces droits.

### 3.2 Membres

- Une villa a **un propriétaire** et, au MVP, **au plus un gérant actif** (contrainte en base, levable plus tard).
- Un membre retiré perd l'accès immédiatement (statut `removed`, sessions révoquées). Ses opérations passées restent visibles avec son nom.

## 4. Règles financières

### 4.1 Les trois sources de financement

Chaque dépense a **exactement une** source :

| Source | Code | Effet sur la caisse | Effet sur les avances |
|---|---|---|---|
| Caisse de la villa | `cashbox` | Sortie de caisse liée | Aucun |
| Argent personnel du gérant | `manager_personal` | Aucun | Crée une avance à rembourser |
| Paiement direct du propriétaire | `owner_direct` | Aucun | Aucun |

`owner_direct` couvre le cas où le propriétaire règle lui-même une facture (STEG, SONEDE, internet, artisan…). La dépense compte dans les dépenses de la villa sans toucher à la caisse.

### 4.2 Caisse

**Solde de caisse = Σ entrées − Σ sorties** (le solde initial est une entrée de type `opening_balance`).

| Type | Sens | Origine |
|---|---|---|
| `opening_balance` | in | Saisie une seule fois à la création de la caisse |
| `top_up` | in | Approvisionnement par le propriétaire |
| `other_income` | in | Autre entrée documentée (motif obligatoire) |
| `expense` | out | Généré automatiquement par une dépense `cashbox` |
| `reimbursement` | out | Généré automatiquement par un remboursement payé par la caisse |
| `adjustment` | in ou out | Correction explicite, **motif obligatoire** |

Règles :
- Le montant est toujours **strictement positif** ; le sens est porté par `direction`.
- Le solde n'est **jamais stocké ni modifiable** : il est calculé (vue SQL).
- **Le solde ne peut pas devenir négatif.** Une dépense caisse ou un remboursement caisse qui dépasserait le solde est refusé ; l'app propose alors d'enregistrer la dépense en `manager_personal`.
- Un `opening_balance` unique par villa.

### 4.3 Avances personnelles

- Une dépense `manager_personal` crée une avance du même montant, liée à la dépense et au gérant.
- **Reste dû d'une avance = montant − Σ affectations actives.**
- Statut dérivé : `open` (rien remboursé), `partial`, `settled` (reste dû = 0).

### 4.4 Remboursements

- Un remboursement a une source : `cashbox` (crée une sortie de caisse liée) ou `owner_direct` (aucun effet sur la caisse).
- Il est **affecté** à une ou plusieurs avances. L'app propose une affectation automatique (avances les plus anciennes d'abord), modifiable avant validation.
- **Σ affectations = montant du remboursement**, et aucune affectation ne dépasse le reste dû de l'avance concernée.
- Un remboursement n'est **jamais** une dépense de la villa.

### 4.5 Modification et annulation

**Aucune suppression physique** d'une écriture financière.

| Cas | Règle |
|---|---|
| Champs descriptifs (intitulé, catégorie, fournisseur, date, commentaire, mode de paiement) | Modifiables librement, tracés dans l'historique |
| Montant d'une dépense `cashbox` | Modifiable ; la sortie de caisse liée est ajustée dans la même transaction ; refus si le solde deviendrait négatif |
| Montant d'une dépense `manager_personal` | Modifiable si le nouveau montant ≥ montant déjà remboursé ; l'avance est ajustée |
| Montant d'une dépense `owner_direct` | Modifiable librement |
| Changement de source | Autorisé **uniquement si l'avance liée n'a aucune affectation** ; sinon il faut d'abord annuler les remboursements concernés |
| Annuler une dépense | Statut `voided` + motif obligatoire. Caisse : contre-écriture `adjustment` in. Avance : annulée, **refus si déjà partiellement remboursée** |
| Annuler un remboursement | Statut `voided` + motif. Les affectations sont désactivées ; si source caisse, contre-écriture `adjustment` in |
| Annuler un mouvement de caisse manuel | Statut `voided` + motif, refus si le solde deviendrait négatif |

Les opérations annulées restent visibles dans l'historique (barrées, avec le motif), sont exclues des totaux et ne peuvent pas être « dé-annulées ».

Chaque modification incrémente un champ `version` (verrou optimiste) : si l'autre utilisateur a modifié l'opération entre-temps, la modification est refusée et l'app affiche la version à jour au lieu d'écraser.

### 4.6 Règles d'intégrité (synthèse)

1. Une dépense est comptée une seule fois dans les dépenses de la villa, quelle que soit sa source.
2. Toutes les écritures liées (dépense + sortie de caisse, dépense + avance, remboursement + affectations + sortie de caisse) sont créées dans **une seule transaction serveur**.
3. Chaque écriture créée depuis l'app porte un `client_op_id` (UUID généré sur le téléphone, **unique**) : un renvoi après coupure réseau renvoie l'écriture existante au lieu d'en créer une seconde.
4. Montants en `numeric(12,3)`, jamais de flottants. Arrondi d'affichage : 3 décimales (`1 250,500 DT`), avec option d'affichage sans millimes si tous les montants sont entiers.
5. Toutes les dates « métier » (`expense_date`, `transaction_date`, `payment_date`) sont des dates sans heure ; les découpages mensuels se font en **fuseau Africa/Tunis**.

## 5. Fonctionnalités

### 5.1 Tableau de bord (Accueil)

- Dépenses du mois (hors annulées), toutes sources confondues
- Solde actuel de la caisse, avec badge si sous le seuil
- Avances : total avancé, remboursé, reste dû
- Répartition des dépenses du mois par catégorie (graphique)
- 10 dernières opérations
- Indicateur de synchronisation (à jour / en attente / erreur)

> **Décision du 20/12/2026 (Benja, direction graphique D et nouveau tableau de bord) :** l'Accueil dépend du rôle.
> - **Gérant, « Aujourd'hui »** : caisse et reste dû, puis « À traiter » (préparation en cours, produits à racheter), quatre actions rapides (Dépense, Caisse, Courses vers la liste d’achats, Préparer), le mois sur l'arche bleue (total, nombre de dépenses, mois précédent, sources) et les dernières opérations. Le bouton « + Dépense » flottant est remplacé par l'action rapide.
> - **Propriétaire** : reste dû sur l'arche jaune avec « Rembourser », caisse face à son seuil avec « Recharger », « Payé en <mois> » par source, préparation en cours, produits à racheter, dernières opérations. Le bouton « + Dépense » flottant reste.
> - La répartition par catégorie quitte l'Accueil : elle reste dans Rapports.

### 5.2 Ajouter une dépense

Écran unique, objectif **< 1 minute** :

| Champ | Obligatoire | Notes |
|---|:---:|---|
| Montant | Oui | Clavier numérique, 3 décimales max |
| Intitulé | Oui | Suggestions basées sur les intitulés récents |
| Catégorie | Oui | Dernière catégorie utilisée pré-sélectionnée |
| Source | Oui | 3 boutons bien visibles ; `cashbox` par défaut ; solde de caisse affiché |
| Date | Oui | Aujourd'hui par défaut |
| Photo du reçu | Non (recommandée) | Appareil photo direct ou galerie / PDF ; plusieurs fichiers |
| Fournisseur | Non | Suggestions |
| Mode de paiement | Non | Espèces, carte, virement, chèque, autre |
| Commentaire | Non | |

Auteur et date de création enregistrés automatiquement. Le gérant est le seul à pouvoir choisir `manager_personal` pour lui-même ; le propriétaire peut l'enregistrer pour le compte du gérant (ex. saisie a posteriori), l'avance est alors au nom du gérant.

### 5.3 Catégories

Catégories initiales : Eau et électricité · Entretien et réparations · Piscine · Jardinage et extérieurs · Nettoyage et ménage · Produits et consommables · Équipement et mobilier · Personnel et services · Internet et abonnements · Taxes et frais administratifs · Autres.

- Ajout, renommage, réordonnancement, désactivation.
- Une catégorie désactivée n'apparaît plus dans le formulaire mais reste sur les anciennes opérations. Pas de suppression si elle est utilisée.

### 5.4 Justificatifs

- Photo depuis l'appareil photo ou la galerie, ou fichier PDF.
- Rattachables à une dépense, un mouvement de caisse ou un remboursement.
- Compression des photos sur le téléphone (côté long max 2 000 px, JPEG ~80 %), PDF ≤ 10 Mo.
- Types acceptés : JPEG, PNG, HEIC (converti), PDF ; vérifiés côté serveur.
- Stockage privé, accès par **liens signés temporaires** (durée 1 h).
- Upload en arrière-plan avec reprise ; une dépense peut être enregistrée avant la fin de l'upload.

### 5.5 Caisse

- Solde, total des entrées, total des sorties (période filtrable).
- Historique chronologique des mouvements avec solde courant.
- Actions : approvisionnement, autre entrée, ajustement (motif obligatoire).
- Seuil de caisse faible paramétrable (défaut 200 DT).

### 5.6 Avances et remboursements

- Totaux : avancé, remboursé, reste dû.
- Liste des avances avec statut (`open`, `partial`, `settled`) et reste dû.
- Bouton « Rembourser » : montant (pré-rempli avec le reste dû total), source, date, affectation proposée modifiable.
- Historique des remboursements avec leurs affectations.

### 5.7 Synchronisation et hors ligne

**En ligne :** Supabase Realtime pousse chaque changement à l'autre appareil ; l'app rafraîchit soldes et indicateurs.

**Hors ligne (MVP) :**
- Consultation des dernières données en cache local (Room).
- **Création** de dépenses, mouvements de caisse et remboursements mise en **file d'attente**, avec `client_op_id`.
- Modification et annulation **désactivées hors ligne** (message clair).
- Au retour du réseau, WorkManager envoie la file dans l'ordre. Chaque opération est marquée :
  - `pending` (en attente) → `synced` (confirmée par le serveur) ou `error` (refusée, ex. solde de caisse insuffisant).
- Une opération en `error` reste visible dans un écran « À corriger » avec la raison et une action proposée (ex. passer en `manager_personal`).
- Une opération n'est **jamais** affichée comme synchronisée avant confirmation serveur.
- Une opération en attente compte dans les soldes affichés sur le téléphone qui l'a saisie, avec la mention « En attente ». Une opération refusée ne compte pas (décision de la phase 5).

### 5.8 Historique

Journal unique de toutes les créations, modifications et annulations : type, montant, source, auteur, date, valeurs avant/après pour les modifications, motif. Ton neutre : « Montant modifié de 120 DT à 150 DT par Karim ». Alimenté automatiquement par des triggers Postgres.

### 5.9 Notifications

| Événement | Destinataire |
|---|---|
| Nouvelle dépense | L'autre membre |
| Nouvel approvisionnement de caisse | L'autre membre |
| Caisse sous le seuil | Les deux |
| Nouvelle avance personnelle | Le propriétaire |
| Remboursement enregistré | L'autre membre |
| Commentaire ajouté | L'autre membre |
| Rapport mensuel disponible (1er du mois, 9 h) | Les deux |

- Notification push (FCM) + centre de notifications dans l'app.
- Préférences par type (activé / désactivé).
- On ne notifie jamais l'auteur de sa propre action. Seule exception, voulue par le tableau : la caisse sous le seuil.

Précisions de la phase 6 (les deux premières sont confirmées par Benja le 16/12/2026) :

- Une dépense payée par le gérant de sa poche envoie **une seule** notification au propriétaire, « Nouvelle avance du gérant ». S'il a désactivé ce type, il reçoit « Nouvelle dépense » à la place.
- « Caisse sous le seuil » part **une seule fois**, quand le solde passe sous le seuil. Elle repartira si la caisse est rechargée au-dessus, puis repasse dessous.
- Le rapport du 1er du mois porte sur le mois écoulé. Un type désactivé n'arrive ni sur le téléphone ni dans l'app.
- Le centre de notifications remonte à 90 jours.

### 5.10 Commentaires

Fil de commentaires simple sur chaque opération (texte, auteur, date). Non modifiables après 15 min, jamais supprimés. Seul l'auteur peut corriger son commentaire ; il porte alors la mention « modifié ».

### 5.11 Rapports et exports

Filtres : période, catégorie, source, auteur, type d'opération, inclure ou non les annulées.

Rapports :
- Dépenses par mois et par catégorie
- Dépenses par source (caisse / perso gérant / propriétaire direct)
- Mouvements de caisse avec solde courant
- Avances et remboursements, reste dû

Exports générés **sur le téléphone** :
- **CSV** (séparateur `;`, UTF-8 avec BOM pour Excel, montants avec virgule décimale)
- **PDF** du rapport mensuel (en-tête villa, période, totaux, tableau détaillé, liste des justificatifs)
- Partage via le menu Android (WhatsApp, email, Drive…)

Décisions de la phase 6 :

- L'export CSV donne **deux fichiers** : les opérations (dépenses et remboursements) et la caisse avec son solde courant. Dépense, remboursement et montant annulé ont chacun leur colonne, pour que la somme d'une colonne reste juste.
- Un filtre change la liste, les entrées et les sorties, jamais les soldes de la caisse.
- L'export contient exactement ce que l'écran affiche. Les opérations en attente d'envoi y sont, avec leur état.
- La comparaison avec la période précédente est donnée sans couleur ni jugement.

## 6. Écrans et navigation

Barre de navigation inférieure à 5 onglets : **Accueil · Dépenses · Caisse · Avances · Stocks**, avec bouton flottant « + » (dépense) sur Accueil et Dépenses (sur l'Accueil du gérant, l'action rapide « Dépense » en tient lieu depuis le 20/12/2026).

> **Décision du 18/12/2026 (module Stocks, validée par Benja) :** l'onglet Stocks remplace l'onglet Historique choisi à la phase 0. L'historique garde ses données et ses fonctions ; il s'ouvre depuis Paramètres (« Historique des activités ») et depuis le lien « Voir tout » de l'Accueil.

Écrans secondaires : connexion (login + mot de passe), création de la villa, invitation du gérant, détail d'opération (avec justificatifs et commentaires), formulaire dépense, formulaire mouvement de caisse, formulaire remboursement, visionneuse de justificatif, rapports, catégories, notifications, « À corriger », paramètres (villa, thème, devise d'affichage, notifications, langue, membres).

### Principes UX/UI

- Conçu pour Android, une main, téléphone 6".
- Material 3, interface sobre et professionnelle.
- Source de financement toujours visible par une couleur + une icône + un libellé (jamais la couleur seule).
- Devise TND, format `1 250,500 DT`. Chacun peut choisir un affichage en euros, format `372,24 €` (décision de Benja, 17/12/2026, voir « Affichage en euros »).
- Français au lancement ; textes externalisés et mises en page compatibles **arabe / RTL** dès le départ.
- Thème clair, sombre ou automatique (suit le téléphone), au choix dans Paramètres, pour ce téléphone seulement (demande de Benja, 20/12/2026). Automatique par défaut.
- Identité visuelle : direction D « Bleu Sidi Bou Saïd », voir [DESIGN.md](DESIGN.md).
- Aucun bouton d'approbation, aucun indicateur de « suspicion ».

### Affichage en euros (ajout du 17/12/2026, demande de Benja)

- La comptabilité reste en dinars : saisie, base, contrôles de caisse et notifications. L'euro n'est qu'un affichage.
- Chacun choisit sa devise dans Paramètres, pour son compte et sur son téléphone. L'autre membre n'est pas concerné.
- Cours : Banque centrale de Tunisie, lu par le serveur trois fois par jour, le même pour tous. La banque publie les jours ouvrés, avec un à deux jours de retard.
- **Le cours d'une opération est figé** : c'est le dernier connu à sa date. Il ne change que si la date de l'opération change. Une contre-écriture reprend le cours de ce qu'elle annule.
- Caisse, reste dû et totaux de l'écran Avances suivent le dernier cours publié. Dans un rapport, le solde d'une date passée garde le cours de son dernier mouvement. Un léger écart entre les soldes et les opérations est donc normal ; l'écran le dit.
- Un total en euros est la somme des lignes affichées, au centime. Les pourcentages sont calculés en dinars.
- Le détail d'une opération montre le montant réel en dinars et le cours utilisé.
- Rapports, PDF et CSV suivent la devise choisie et indiquent le cours. Le CSV ajoute le montant réel en dinars et le cours de chaque ligne.
- Sans réseau, l'app garde le dernier cours connu. Sans aucun cours connu, elle affiche des dinars.

## 9. Périmètre

### MVP (lot 1)

- [ ] Authentification login + mot de passe, création de villa, invitation du gérant
- [ ] Deux rôles, visibilité et saisie partagées
- [ ] Dépenses avec 3 sources, catégories, justificatifs
- [ ] Caisse : solde initial, approvisionnements, autres entrées, ajustements, solde non négatif
- [ ] Avances, remboursements partiels/totaux, affectations
- [ ] Modification encadrée et annulation avec historique
- [ ] Tableau de bord
- [ ] Temps réel, cache hors ligne, file de création, écran « À corriger »
- [x] Commentaires
- [x] Notifications push + centre de notifications + préférences
- [x] Rapports filtrés, exports CSV et PDF
- [ ] Tests des règles financières, des permissions et de la synchronisation

### Lot 2 (après pilote)

- Budgets mensuels par catégorie avec suivi consommé / budget
- Dépenses récurrentes
- Interface arabe complète (RTL)
- Calendrier d'entretien

### Module Stocks (demande de Benja du 18/12/2026)

Spécification « Module Stocks v1.0 », audit du 18/12/2026. Décisions validées par Benja :

- Stocks remplace l'onglet Historique (voir §6).
- Développement en local pendant le pilote ; migrations sur `villaflow-dev` seulement après le pilote, avec une sauvegarde juste avant.
- Pas de filtre par auteur dans les mouvements (règle de non-surveillance) ; l'auteur reste affiché.
- Un achat depuis Stocks propose les trois sources de financement du §4.1.
- Un mouvement de stock ne porte jamais de montant : l'argent reste dans la dépense, à laquelle le mouvement se rattache. Pas de double comptabilisation.
- « Préparer la villa » est la prochaine étape, hors de ce module.
- Ajout d'un produit (demande du 18/12/2026, remplace la saisie libre de la spécification §5) : l'app propose une liste prête, rangée par catégorie (hygiène, nettoyage, consommables, cuisine, piscine, entretien, linge). On choisit un produit et on saisit seulement la quantité et le seuil ; nom, unité, cible et emplacement restent modifiables en option. Un produit absent de la liste s'ajoute à la main. La liste vit dans l'app (`domain/StockCatalog.kt`) ; un produit déjà suivi n'y apparaît plus.
- Annuler un achat (décision de Benja du 19/12/2026, audit) : annuler la dépense retire aussi du stock les produits reçus avec elle, par un mouvement inverse de chaque entrée, daté du jour et portant le motif de l'annulation. Si une partie de ces produits a déjà été utilisée, l'annulation est refusée (`PURCHASE_STOCK_USED`) : on corrige d'abord le stock par un ajustement. L'entrée d'un achat ne s'annule toujours pas seule (`GENERATED_MOVEMENT`).

### Module « Préparer la villa » (demande de Benja du 18/12/2026)

Liste de tâches par pièce que l'un ou l'autre compte parcourt avant chaque arrivée, avec une seule échéance : la date de check-in. Décisions et règles : [PREPARATION.md](PREPARATION.md). Les deux comptes ont les mêmes droits (choix 3B de l'audit du 19/12/2026).

### Hors périmètre

- Validation obligatoire, notation ou surveillance du gérant
- Paiements bancaires intégrés, comptabilité générale, déclarations fiscales
- Réservations, locataires, revenus locatifs (évolution future)
- OCR automatique (éventuellement plus tard, avec confirmation humaine)
- Application iOS (nécessiterait une seconde app ou Kotlin Multiplatform)
- Plusieurs villas dans l'interface (le modèle le permet déjà)

## 12. Indicateurs de réussite

- Saisie d'une dépense en moins d'une minute.
- 100 % des opérations ont un auteur, une date, une source.
- Solde de caisse toujours explicable mouvement par mouvement.
- Avances et remboursements réconciliables à tout moment.
- Mêmes chiffres sur les deux téléphones en moins de 5 s.
- Aucun accès non autorisé.
- Usage régulier par les deux utilisateurs pendant le pilote.

## 13. Décisions produit confirmées

| Sujet | Décision |
|---|---|
| Philosophie | Collaboration et confiance |
| Utilisateurs | Propriétaire + un gérant (MVP) |
| Visibilité et saisie | Partagées |
| Plateforme | Android natif (Kotlin + Jetpack Compose) |
| Backend | Supabase |
| Sources de financement | Caisse · Perso gérant · Direct propriétaire |
| Caisse négative | Interdite |
| Suppression | Jamais ; annulation avec motif |
| Validation obligatoire | Aucune |
| Hors ligne | Lecture + création en file d'attente |
| Devise | Comptabilité en TND, 3 décimales ; affichage en TND ou en EUR au choix |
| Langue | Français, prêt pour l'arabe |
| Budgets | Lot 2 |
| Paiement bancaire, revenus locatifs | Hors périmètre |

### Décisions de l'audit du 19/12/2026

Choix de Benja sur les six questions de l'audit (« 1A 2A 3B 4A 5B 6B ») :

| Sujet | Décision |
|---|---|
| Annuler un achat de stock | Retire ses produits du stock (voir Module Stocks) |
| « Villa prête » avec des tâches signalées | Reste permis : seule une tâche obligatoire encore à faire bloque |
| Qui coche les tâches de préparation | Le gérant **et** le propriétaire (à appliquer dans « Préparer la villa ») |
| Montant d'une dépense payée par la caisse modifié | La sortie de caisse liée est corrigée directement, sans contre-écriture ; l'historique garde l'ancien et le nouveau montant |
| Inscriptions fermées sur `villaflow-dev` | Benja le vérifie lui-même dans Supabase ; pas d'essai de restauration en ligne pour l'instant |
| Ordre des travaux | Corrections de l'audit d'abord ; « Préparer la villa » attend |

### Décisions de la roadmap P1 / P2 du 19/12/2026

Choix de Benja sur les cinq questions de l'étude de faisabilité (« 1A 2A 3A 4A 5A ») :

| Sujet | Décision |
|---|---|
| Clôturer une préparation avec un point encore à traiter | Reste permis, avec le rappel du nombre de points restants (décision 2A de l'audit maintenue) |
| Vocabulaire | « Point à traiter » et « problème », jamais « anomalie » ni « signalement » |
| Notifications après un inventaire rapide | Une seule notification qui résume les produits passés en stock faible ou épuisé |
| Inventaire saisi hors ligne | Le compte fait foi : la quantité comptée remplace le stock au moment de la synchronisation |
| P2 (maintenance, kits, dépenses récurrentes) | Détaillé seulement après la livraison de P1 |
