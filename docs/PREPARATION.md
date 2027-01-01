# VillaFlow — Module « Préparer la villa »

Demande de Benja du 18/12/2026, à partir d'un fichier de description et d'une maquette. Proposition retravaillée puis décisions prises une par une le même jour. Ce document fait foi pour le module ; les autres docs y renvoient.

## But

Avant l'arrivée d'un nouveau locataire, le gérant ou le propriétaire parcourt une liste de tâches rangée par pièce, coche ce qui est fait et signale ce qui pose problème. L'autre compte suit l'avancement en direct et reçoit une notification quand la villa est prête.

## Décisions de Benja (18/12/2026)

1. **Liste rangée par pièce** (zones), dans l'ordre de la villa.
2. **Trois états par tâche** : à faire (`todo`), faite (`done`), non applicable (`not_applicable`, motif facultatif). Pas d'état « en cours ». En plus, un indicateur **« à traiter »** (`flagged`) avec une raison : produit manquant, réparation, intervention, autre.
3. **Entrée par une carte sur l'Accueil** (lot 2), qui montre l'avancement. Les onglets ne changent pas.
4. **Pas d'éléments décoratifs** : ni photos de banque d'images, ni confettis, ni écran « Bonne location ».
5. **Pas de responsable ni de date limite par tâche.** Pas de responsable désigné : chacun des deux comptes peut faire chaque tâche. La seule échéance est la **date de check-in** du nouveau locataire, obligatoire (l'heure est facultative).
6. **Droits** : les deux comptes ont les mêmes droits. Chacun démarre une préparation, modifie son check-in, ajoute des tâches, change l'état d'une tâche, pose ou retire « à traiter », écrit la note d'une tâche, ajoute des photos, clôture et rouvre la préparation. Choix 3B de l'audit du 19/12/2026 : il remplace la décision du 18/12/2026, où seul le gérant cochait et clôturait. Migration `20261225091000_prep_both_members.sql`.
7. **Réseau fiable à la villa** : cocher demande le réseau, pas de file hors ligne pour ce module.
8. **Photo facultative sur une tâche** : au lot 4, jamais obligatoire.
9. **Villa fixe** : deux chambres, un salon, une cuisine américaine, une salle de bain, une pergola, des plantes et un petit jardin, un coin barbecue. Pas de réglage du nombre de chambres ; la liste reste modifiable tâche par tâche.

## Règles

- **Modèle et copie figée.** La villa a sa liste de tâches (`prep_checklist_items`). Démarrer une préparation copie les tâches actives de cette liste. Modifier la liste ensuite ne touche pas une préparation déjà démarrée.
- **Une seule préparation ouverte** par villa. Une préparation clôturée peut être rouverte par l'un ou l'autre compte s'il n'y en a pas d'autre ouverte.
- **Le check-in** n'est jamais dans le passé (jour de la villa, `Africa/Tunis`).
- **Le check-out** (demande de Benja du 20/12/2026) : date et heure de départ du locataire, toutes deux facultatives. Le départ vient après l'arrivée (le même jour, l'heure de départ est plus tard que l'heure d'arrivée) et une heure de départ demande sa date (`CHECKOUT_BEFORE_CHECKIN`, `CHECKOUT_DATE_REQUIRED`). Ce n'est pas une échéance des tâches : il s'affiche sur la carte de l'Accueil et dans la préparation. Migration `20261226090000_prep_checkout.sql`.
- **Clôture** : refusée tant qu'une tâche obligatoire est « à faire ». « Non applicable » compte comme traitée. Les tâches facultatives peuvent rester à faire. Une tâche « à traiter » ne bloque pas la clôture : la notification à l'autre compte dit combien restent signalées.
- **Correction traitée** (roadmap P1.4, choix 1A et 2A du 19/12/2026) : un point « à traiter » ne s'efface jamais. Une fois réglé, l'un ou l'autre compte le marque « Correction traitée », pendant la préparation ou après la clôture. Il passe dans « Traités » avec sa raison, qui l'a traité et quand. Migration `20261228090000_prep_flag_resolved.sql`.
- **Aucun effet financier ni sur le stock.** Cocher, signaler ou clôturer ne crée ni dépense, ni mouvement de caisse, ni mouvement de stock, ni ligne de liste d'achats. Le lien d'une tâche vers un produit du stock (`stock_item_id`) est une simple indication.
- **Aucune suppression** : une tâche du modèle se désactive ; une préparation et ses tâches restent.
- **Historique léger** (décision de Benja du 18/12/2026) : une préparation laisse une ligne « Villa prête » dans l'historique commun, au ton neutre, et une ligne si elle est rouverte (pour qu'un « Villa prête » ne reste pas seul après une réouverture). Le démarrage, les ajouts de tâches, les coches, les signalements, les notes et les changements de check-in n'y figurent pas. Le détail reste dans la préparation : chaque tâche garde qui l'a faite et quand (`done_by`, `done_at`), la session garde qui l'a terminée (`closed_by`, `closed_at`). Migration `20261225090700_prep_activity_quiet.sql`.
- **Temps réel** (décision de Benja du 18/12/2026) : `prep_checklist_items`, `prep_sessions` et `prep_tasks` sont dans la publication `supabase_realtime`. Une tâche cochée sur un téléphone apparaît aussitôt sur l'autre ; les écrans de préparation s'y abonnent au lot 2. Les politiques de lecture filtrent les événements : seuls les membres de la villa les reçoivent.
- **Notifications** : `prep_ready` quand un membre clôture (« La villa est prête », envoyée à l'autre compte), `prep_flagged` quand une tâche passe « à traiter ». Personne n'est prévenu de ce qu'il a fait lui-même. Les deux types sont réglables dans les préférences.

## Liste par défaut (29 tâches)

Créée pour chaque villa existante et à la création d'une villa. F = facultative. Une tâche marquée S pointe vers le produit du stock de même nom si la villa le suit déjà au moment où la liste est créée.

| Zone | Tâches |
|---|---|
| Entrée et accès | Préparer les clés et consignes d'accès · Vérifier serrure et portail · Nettoyer l'entrée et vérifier l'éclairage |
| Salon | Dépoussiérer surfaces et meubles · Aspirer et laver le sol · Vérifier télécommandes, télé et éclairage |
| Cuisine américaine | Nettoyer plans de travail, évier et plaques · Vider et nettoyer le réfrigérateur · Vérifier vaisselle et ustensiles · Consommables de base · Sortir les déchets et remettre des sacs-poubelle (S : « Sacs-poubelle ») |
| Chambre 1, Chambre 2 | Draps et taies propres · Dépoussiérer et laver le sol · Vérifier placard, cintres et lampes |
| Salle de bain | Nettoyer et désinfecter sanitaires, douche et lavabo · Serviettes propres · Papier toilette (S : « Papier toilette ») · Savon et produits d'accueil (S : « Savon ») |
| Pergola | Nettoyer le sol et le mobilier · Vérifier l'éclairage extérieur (F) |
| Plantes et petit jardin | Arroser les plantes et les vases · Ramasser feuilles et déchets du jardin |
| Coin barbecue | Nettoyer la grille et vider les cendres · Vérifier le charbon (F, S : « Charbon ») |
| Dernière vérification | Dernier tour : fenêtres et portes · Poubelles évacuées |

« Consommables de base » ne pointe vers aucun produit : il en couvre plusieurs (café, sucre, sel…).

## Écrans (lot 2)

- **Accueil** : une carte « Préparation ». Sans préparation en cours, elle propose « Nouvelle préparation » (sous la répartition du mois). Avec une préparation en cours, elle passe en haut : titre, check-in et « dans N jours », barre d'avancement, nombre de points à traiter, bouton « Reprendre ». Le lien « Précédentes » ouvre la liste des préparations terminées, en lecture.
- **Avancement** : tâches obligatoires faites ÷ tâches obligatoires qui s'appliquent. « Non applicable » sort des deux comptes, les tâches facultatives ne comptent jamais. Sans tâche obligatoire qui s'applique : « Aucune tâche obligatoire ».
- **Création** : date d'arrivée obligatoire (le calendrier grise les jours passés), heure facultative, titre prérempli « Préparation de la villa » (le même que le serveur), note facultative.
- **Tableau** : en-tête (titre, arrivée, état), avancement, section « À traiter » si elle n'est pas vide (chaque point a son bouton « Correction traitée »), section « Traités », puis une ligne par pièce (avancement de la pièce, tâches restantes, points à traiter). En bas : « Ajouter une tâche », puis « Marquer la villa prête » ou « Rouvrir », pour les deux comptes.
- **Pièce** : chaque compte coche une tâche d'un seul geste ; le menu de la ligne propose non applicable (raison facultative), mettre à traiter (raison à choisir), note. Boutons pièce précédente / suivante.
- **Clôture** : le résumé donne les tâches obligatoires faites, celles qui restent (le bouton reste inactif tant qu'il en reste), les facultatives non faites et les points à traiter, qui n'empêchent pas de terminer. La réouverture demande une confirmation.
- **Temps réel** : les écrans relisent la villa dès qu'une table `prep_*` change. Une coche s'affiche tout de suite et reste marquée « en cours d'envoi » jusqu'à la réponse du serveur ; si le serveur refuse, la case revient à son état et le message s'affiche.
- **Notifications** : `prep_ready` et `prep_flagged` ont leur interrupteur dans les réglages ; toucher la notification ouvre la préparation.
- **Historique** : une ligne « Villa prête », par exemple « Villa prête, préparée par Karim », avec le titre et la date d’arrivée (« … · pour le 21 déc. ») ; une ligne « Préparation rouverte par Karim » en cas de réouverture. Toucher la ligne ouvre la préparation.

**Ordre de mise en ligne** : la version de l'app qui contient ces écrans lit `prep_sessions`, `prep_tasks`, `prep_checklist_items` et la colonne `attachments.prep_task_id` à chaque synchronisation. Les migrations des lots 1, 3 et 4 doivent donc être appliquées sur `villaflow-dev` avant de publier cette version, sinon la lecture de la villa échoue. La version 0.8.0 ignore ces tables et fonctionne avec ou sans elles.

## Liste de la villa et Stocks (lot 3)

- **Liste de préparation** (Paramètres, ouverte aux deux comptes) : les tâches actives, groupées par pièce. On peut ajouter une tâche, la renommer, la changer de pièce, la rendre facultative ou obligatoire, la lier à un produit du stock ou la délier. Les flèches montent ou descendent une tâche dans sa pièce, ou une pièce entière. « Retirer de la liste » désactive la tâche, sans suppression physique. **Pièces** (demande de Benja du 01/01/2027) : « Ajouter une pièce » demande son nom et sa première tâche (une pièce n'existe que par ses tâches) et la place en dernier ; le crayon de l'en-tête ouvre « Modifier la pièce » pour la renommer ou la supprimer. Supprimer demande une confirmation qui dit combien de tâches quittent les prochaines préparations ; les tâches sont désactivées, et les préparations déjà commencées ou terminées gardent leur copie avec l'ancien nom.
- **Pas d'effet rétroactif** : une préparation copie la liste au démarrage. Un changement de la liste ne touche ni la préparation en cours ni les préparations passées ; l'écran le rappelle en haut.
- **Niveau du produit** : une tâche liée à un produit affiche sa quantité et son niveau (Disponible, Stock faible, Épuisé), avec l'icône et les couleurs de Stocks. Le nom du produit n'est repris que si le titre de la tâche ne le dit pas déjà. Toucher le niveau ouvre la fiche du produit. Un produit archivé n'affiche plus rien.
- **Ajouter aux achats** (depuis une pièce, pour les deux comptes) : si le produit a déjà une ligne « à acheter » ou « acheté », l'app ouvre cette ligne au lieu d'en créer une seconde. Sinon elle appelle `add_shopping_item`, avec la quantité qui ramène le produit à sa cible quand il en a une. Si l'autre téléphone vient d'ajouter le produit (`ALREADY_LISTED`), l'app relit la villa et ouvre sa ligne. Le même compte peut, dans la même fenêtre, marquer la tâche « à traiter : produit manquant ». Aucune dépense ni aucun mouvement de stock n'est créé.
- **Réordonner** : `move_prep_checklist_item(p_id, p_direction, p_expected_version)` échange la tâche avec sa voisine dans la pièce ; `move_prep_checklist_zone(p_property_id, p_zone, p_direction)` échange une pièce avec la voisine. `p_direction` vaut −1 (monter) ou 1 (descendre).

## Photos des tâches (lot 4)

- Chaque compte ajoute une ou plusieurs photos à une tâche depuis le menu de la ligne (« Ajouter des photos »), avec l'appareil photo ou la galerie. Une photo n'est jamais obligatoire.
- Elles reprennent le chemin des reçus : la photo est réduite et redressée sur le téléphone, puis envoyée en arrière-plan dans le bucket privé `attachments`, même si l'écran est fermé ou le réseau coupé. Elle est rangée dans la table `attachments`, colonne `prep_task_id`.
- Les deux comptes voient les miniatures sous la tâche ; toucher une miniature l'ouvre en plein écran.
- La base refuse une photo d'une personne extérieure à la villa, une photo sur une préparation terminée, un PDF, et une ligne rattachée à la fois à une tâche et à une opération. Aucune photo n'est supprimée depuis l'app.

## Découpage

| Lot | Contenu | Statut |
|---|---|---|
| 1 | Base Supabase : tables, accès, RPC, historique, notifications, liste par défaut, tests pgTAP | En service (0.9.0) |
| 2 | Écrans Android : carte Accueil, démarrage avec check-in, liste par pièce, cocher, « à traiter », clôture ; préférences des deux notifications ; ligne « Villa prête » dans l'Historique | En service (0.9.0) |
| 3 | Liste de la villa dans l'app (ajouter, renommer, réordonner, facultative, retirer, lier un produit) ; niveau du produit et « Ajouter aux achats » sur une tâche | En service (0.9.0) |
| 4 | Photos facultatives sur une tâche (appareil photo ou galerie), vues par les deux comptes | En service (0.9.0) |

Comme pour Stocks : développement en local, rien sur `villaflow-dev` sans l'accord de Benja.
