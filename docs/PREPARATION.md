# VillaFlow — Module « Préparer la villa »

Demande de Benja du 18/12/2026, à partir d'un fichier de description et d'une maquette. Proposition retravaillée puis décisions prises une par une le même jour. Ce document fait foi pour le module ; les autres docs y renvoient.

## But

Avant l'arrivée d'un nouveau locataire, le gérant parcourt une liste de tâches rangée par pièce, coche ce qui est fait et signale ce qui pose problème. Le propriétaire suit l'avancement et reçoit une notification quand la villa est prête.

## Décisions de Benja (18/12/2026)

1. **Liste rangée par pièce** (zones), dans l'ordre de la villa.
2. **Trois états par tâche** : à faire (`todo`), faite (`done`), non applicable (`not_applicable`, motif facultatif). Pas d'état « en cours ». En plus, un indicateur **« à traiter »** (`flagged`) avec une raison : produit manquant, réparation, intervention, autre.
3. **Entrée par une carte sur l'Accueil** (lot 2), qui montre l'avancement. Les onglets ne changent pas.
4. **Pas d'éléments décoratifs** : ni photos de banque d'images, ni confettis, ni écran « Bonne location ».
5. **Pas de responsable ni de date limite par tâche.** Le responsable est toujours le gérant. La seule échéance est la **date de check-in** du nouveau locataire, obligatoire (l'heure est facultative).
6. **Droits** : les deux comptes peuvent démarrer une préparation, modifier son check-in et **ajouter des tâches**. **Seul le gérant** change l'état d'une tâche, pose ou retire « à traiter », écrit la note d'une tâche, clôture et rouvre la préparation. Le propriétaire lit.
7. **Réseau fiable à la villa** : cocher demande le réseau, pas de file hors ligne pour ce module.
8. **Photo facultative sur une tâche** : au lot 4, jamais obligatoire.
9. **Villa fixe** : deux chambres, un salon, une cuisine américaine, une salle de bain, une pergola, des plantes et un petit jardin, un coin barbecue. Pas de réglage du nombre de chambres ; la liste reste modifiable tâche par tâche.

## Règles

- **Modèle et copie figée.** La villa a sa liste de tâches (`prep_checklist_items`). Démarrer une préparation copie les tâches actives de cette liste. Modifier la liste ensuite ne touche pas une préparation déjà démarrée.
- **Une seule préparation ouverte** par villa. Une préparation clôturée peut être rouverte par le gérant s'il n'y en a pas d'autre ouverte.
- **Le check-in** n'est jamais dans le passé (jour de la villa, `Africa/Tunis`).
- **Clôture** : refusée tant qu'une tâche obligatoire est « à faire ». « Non applicable » compte comme traitée. Les tâches facultatives peuvent rester à faire. Une tâche « à traiter » ne bloque pas la clôture : la notification au propriétaire dit combien restent signalées.
- **Aucun effet financier ni sur le stock.** Cocher, signaler ou clôturer ne crée ni dépense, ni mouvement de caisse, ni mouvement de stock, ni ligne de liste d'achats. Le lien d'une tâche vers un produit du stock (`stock_item_id`) est une simple indication.
- **Aucune suppression** : une tâche du modèle se désactive ; une préparation et ses tâches restent.
- **Historique léger** (décision de Benja du 18/12/2026) : une préparation laisse une ligne « Villa prête » dans l'historique commun, au ton neutre, et une ligne si elle est rouverte (pour qu'un « Villa prête » ne reste pas seul après une réouverture). Le démarrage, les ajouts de tâches, les coches, les signalements, les notes et les changements de check-in n'y figurent pas. Le détail reste dans la préparation : chaque tâche garde qui l'a faite et quand (`done_by`, `done_at`), la session garde qui l'a terminée (`closed_by`, `closed_at`). Migration `20261225090700_prep_activity_quiet.sql`.
- **Temps réel** (décision de Benja du 18/12/2026) : `prep_checklist_items`, `prep_sessions` et `prep_tasks` sont dans la publication `supabase_realtime`. Une tâche cochée sur un téléphone apparaît aussitôt sur l'autre ; les écrans de préparation s'y abonnent au lot 2. Les politiques de lecture filtrent les événements : seuls les membres de la villa les reçoivent.
- **Notifications** : `prep_ready` quand le gérant clôture (« La villa est prête »), `prep_flagged` quand une tâche passe « à traiter ». Personne n'est prévenu de ce qu'il a fait lui-même. Les deux types sont réglables dans les préférences.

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

## Découpage

| Lot | Contenu | Statut |
|---|---|---|
| 1 | Base Supabase : tables, accès, RPC, historique, notifications, liste par défaut, tests pgTAP | Fait (local) |
| 2 | Écrans Android : carte Accueil, démarrage avec check-in, liste par pièce, cocher, « à traiter », clôture ; préférences des deux notifications | À faire |
| 3 | Édition de la liste de la villa dans l'app | À faire |
| 4 | Photo facultative sur une tâche | À faire |

Comme pour Stocks : développement en local, rien sur `villaflow-dev` sans l'accord de Benja.
