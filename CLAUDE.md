# pr_auto

Assistant semi-automatique Android — automatisation d'écran via un `AccessibilityService` natif, piloté depuis une interface Flutter.

## Architecture

| Fichier | Rôle |
|---------|------|
| `lib/main.dart` | UI Flutter : panneau de configuration (séquence, filtres, boutons), état des permissions, validation de la séquence en direct. Envoie tout via `MethodChannel('mg.bendev.pr_auto/overlay')`. |
| `android/.../MainActivity.kt` | Pont Flutter → Kotlin. Gère `afficherFenetre`, `demanderPermissions`, `etatPermissions`, `definirFiltre`, `definirSequence`. |
| `android/.../ServiceAccessibilite.kt` | `AccessibilityService` natif. Lit l'arbre d'accessibilité, exécute les séquences scriptées, surveille l'écran toutes les 500 ms. |
| `android/.../FenetreFlottanteService.kt` | Fenêtre flottante (`TYPE_APPLICATION_OVERLAY`) avec journal de logs et boutons de contrôle (Démarrer/Pause, Inspecter, Cible suivante, Appuyer, Lancer, Stop). |

## Langage de séquence (une étape par ligne)

- `Nom` — clique sur l'élément dont le libellé correspond exactement
- `Nom < Repère` — ne garde que les éléments situés au-dessus du repère
- `Début*` — correspondance par préfixe, premier trouvé de haut en bas
- `?` — étape optionnelle (ignorée si introuvable après ~8 s)
- `!` — réessai avec actualisation (3 fois max)
- `sinon <action>` — repli si l'étape principale échoue
- `actualiser` — tire la page vers le bas pour rafraîchir
- `ouvrir [brave|chrome] <url>` — ouvre un lien dans le navigateur indiqué
- `vérifier <texte>` — vérifie que le texte est visible à l'écran
- `attendre <mot>` — attend qu'un mot apparaisse
- `retour` / `revenir [app]` — revient à l'application précédente ou nommée
- `@label` — saute en arrière vers un repère (max 10 retours)

## Plateformes

Seul **Android** est fonctionnel (services d'accessibilité natifs). iOS, Web, macOS, Linux, Windows sont des scaffolds Flutter par défaut sans logique métier.

## Prérequis Android

- Permission `SYSTEM_ALERT_WINDOW` (affichage par-dessus les autres apps)
- Service d'accessibilité `pr_auto` activé dans les paramètres

## Lancer

```bash
flutter run
```

Recommandé sur un appareil ou émulateur Android physique.

## Améliorations possibles (à venir)

- Retour d'exécution (succès/étape en cours) de Kotlin vers Flutter via le canal
- Sauvegarde/chargement de séquences (`shared_preferences`)
- Validation statique de la séquence côté Dart avant envoi
- Actions supplémentaires : scroll, longue pression, saisie de texte