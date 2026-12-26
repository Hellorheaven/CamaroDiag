# CamaroDiag 2.1.2 — 19 décembre 2026 — comparaisons du corpus

## Reprise
Base 3d8561f. Lecture du catalogue, de l'identification, du classement multicandidat et du panneau de comparaison.

## Développement
- Une référence identifiée par plusieurs bindings est comptée une seule fois. Le binding affiché est choisi de façon déterministe.
- Le classement distingue dépassement de la limite mobile, échec de chargement et résultat de comparaison incohérent.
- Le panneau affiche la catégorie d'échec sans exposer de détails privés du transport.

## Vérification
- Régressions ajoutées pour les alias de référence et les trois catégories d'échec.
- Les erreurs de chargement restent exclues du classement. L'annulation continue à se propager.
- Tests de release non lancés. Compilation Android non vérifiée dans cet environnement.

## Suite
Validation groupée sur la distribution complète et vérification du panneau avec une référence accessible puis indisponible.
