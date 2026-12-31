# CamaroDiag 2.1.2 — 19 décembre 2026 — comparaisons kilométriques

## Reprise
Base 40888a8. Lecture de la corrélation des compteurs, de l'écran kilométrique et des exports.

## Développement
- Chaque hypothèse de corrélation conserve l'indication de relecture du VIN aux deux relevés.
- L'écran signale les hypothèses sans VIN revalidé aux deux extrémités.
- CSV et JSONL ajoutent comparison_vin_rechecked pour les comparaisons corrélées. Une valeur vide indique l'absence de corrélation.
- Le stockage indépendant reste non vérifié.

## Vérification
- Cas de régression ajoutés pour deux relevés vérifiés, non vérifiés et mixtes.
- Tests de release non lancés. Aucun véhicule connecté.

## Suite
Vérifier l'affichage et les exports sur la distribution complète avec des captures physiques.
