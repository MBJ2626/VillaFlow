# VillaFlow — Identité visuelle

Direction **D « Bleu Sidi Bou Saïd »**, choisie par Benja le 20/12/2026 parmi les quatre propositions du 19/12/2026 (planches dans `~/Projects/VillaFlow-directions-graphiques/`, `D-bleu-sidi-bou-said.jpg` et `accueil-D.jpg`).

Blanc chaulé, bleu des portes, jaune soleil. Contours francs de 2 dp, ombres décalées, arche en signature.

## Couleurs

| Rôle | Clair | Sombre | Où dans le code |
|---|---|---|---|
| Fond | `#F7F5EF` | `#0D1424` | `background`, `surface` |
| Surface des cartes | `#FFFFFF` | `#16203A` | `surfaceContainerLowest` |
| Encre (texte, contours) | `#141414` | `#F3F5FA` (texte), `#C9D0E0` (contours) | `onSurface`, `VillaTheme.colors.ink` |
| Primaire (boutons) | `#1550A8` | `#F5C33B` | `primary` |
| Arche bleue | `#1550A8` | `#1550A8` | `VillaTheme.colors.arch` |
| Soleil (action, onglet ouvert, ce qui est dû) | `#F5C33B` | `#F5C33B` | `VillaTheme.colors.sun` |
| Caisse | `#0F4D26` sur `#D5F0DE` | `#B8F0CB` sur `#173A28` | `Tones.GREEN` |
| Perso gérant | `#6B4A00` sur `#FFE08A` | `#FFE08A` sur `#43340D` | `Tones.ORANGE` |
| Proprio direct | `#3B2480` sur `#E7DEFB` | `#DCCFFF` sur `#33245C` | `Tones.VIOLET` |
| Alerte | `#8A4B00` sur `#FDE7C8` | `#FFC98A` sur `#45290F` | `Tones.AMBER` |

L'arche bleue et l'arche jaune gardent leurs couleurs dans les deux thèmes, avec un texte blanc sur le bleu et encre sur le jaune (contraste au moins 5:1). Une source de financement reste toujours couleur + icône + libellé.

## Typographie

**Bricolage Grotesque** (licence OFL), servie par Google Fonts à travers les services Google Play du téléphone ; la police du système la remplace tant qu'elle n'est pas téléchargée. Titres en gras ou extra-gras, montants en `displaySmall` extra-gras. Pour l'arabe, prévu : Readex Pro.

## Formes

- Cartes : coins de 16 dp, contour de 2 dp en encre, ombre décalée de 3 dp vers le bas et vers la fin de la ligne (`Modifier.bold()`, `boldSlice()` pour une carte découpée dans une liste).
- Boutons : coins de 12 dp. Plein : bleu (clair) ou jaune (sombre), contour et ombre. Contour : surface blanche, contour encre.
- Filtres : pastilles, jaune soleil une fois choisies.
- Barre d'onglets : trait encre en haut, onglet ouvert dans une pastille jaune encadrée.
- Arche (`ArchShape`) : dôme au-dessus de côtés droits. Elle porte le mois (bleu, Accueil du gérant), le reste dû (jaune, Accueil du propriétaire), le solde de la caisse (jaune, onglet Caisse) et l'illustration de la connexion.

## Thème

Clair, Sombre ou Automatique (par défaut) dans Paramètres. Le choix vaut pour le téléphone, pas pour la personne connectée. À partir d'Android 12, le système l'applique aussi à l'écran de démarrage.

## Fichiers

`android/app/src/main/kotlin/tn/villaflow/app/ui/theme/` : `Theme.kt` (couleurs, typo, formes), `Tones.kt`, `Frames.kt` (contours et ombres), `ArchShape.kt`. Composants : `ui/components/Bold.kt` (`VillaButton`, `VillaOutlinedButton`, `VillaFilterChip`, `SunFab`).
