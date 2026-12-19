# VillaFlow

Application Android collaborative de suivi des dépenses d'une villa en location, partagée entre le **propriétaire** et le **gérant** : dépenses, caisse, avances personnelles et remboursements, en dinars tunisiens (TND, 3 décimales).

> VillaFlow est un outil de **collaboration et de transparence**, pas de surveillance : aucune validation obligatoire, aucune notation, historique commun et neutre.

## Pile technique

| Couche | Choix |
|---|---|
| App | Android natif, Kotlin + Jetpack Compose, Material 3, MVVM, Hilt, Room, WorkManager |
| Backend | Supabase : Postgres (RLS + fonctions RPC), Auth (login + mot de passe), Realtime, Storage, Edge Functions |
| Push | Firebase Cloud Messaging |
| Tests | pgTAP (base), JUnit / Turbine / ktor-client-mock (Kotlin), tests UI Compose |

## Structure du dépôt

```
.
├── android/      # Projet Gradle (Kotlin DSL) — initialisé en phase 2
├── supabase/     # Migrations, seed, tests pgTAP, Edge Functions — phase 1
│   ├── migrations/
│   ├── functions/
│   └── tests/
├── docs/         # Spécifications (source de vérité fonctionnelle)
│   ├── VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md
│   ├── PRODUCT_SPEC.md
│   ├── DATABASE.md
│   ├── SECURITY.md
│   ├── ARCHITECTURE.md
│   ├── ROADMAP.md
│   ├── TEST_PLAN.md
│   ├── mockups/
│   └── pilot/
├── scripts/      # Publier une version, sauvegarder, restaurer
└── CLAUDE.md     # Règles pour les sessions Claude Code
```

## Documentation

| Document | Contenu |
|---|---|
| [Cahier v1.2](docs/VillaFlow_Cahier_des_charges_et_Roadmap_v1.2.md) | Référence complète (fait foi) |
| [PRODUCT_SPEC](docs/PRODUCT_SPEC.md) | Vision, permissions, règles financières, fonctionnalités, écrans, périmètre |
| [DATABASE](docs/DATABASE.md) | Modèle de données, vues, fonctions RPC, conventions de migration |
| [SECURITY](docs/SECURITY.md) | Permissions, RLS, Storage, secrets, vérifications avant pilote |
| [ARCHITECTURE](docs/ARCHITECTURE.md) | Choix techniques Android et Supabase, environnements, CI |
| [ROADMAP](docs/ROADMAP.md) | Phases 0 à 7 (34–41 j) et avancement |
| [TEST_PLAN](docs/TEST_PLAN.md) | 18 scénarios, outils, traçabilité règles → tests |
| [Pilote](docs/pilot/README.md) | Installer, publier, sauvegarder, journal des retours |

## État

Phase 7 (qualité et pilote) en cours. Voir [ROADMAP](docs/ROADMAP.md).
