# CamaroDiag 2.1.2 — 19 décembre 2026 — inventaire GMLAN

## Reprise
Commit ab770e5, lecture du décodeur d'identification et du panneau de traces.

## Développement
- Inventaire des réponses d'identification reçues, regroupées par bus, identifiant CAN, largeur et DID.
- Les valeurs contradictoires sont signalées sans choisir arbitrairement une valeur. Les VIN sont masqués dans cette présentation. Les réponses sans bus ou largeur connus sont exclues.
- L'écran indique que les réponses ne sont pas appariées à des requêtes. Les identifiants C1 et C9 restent distincts.

## Vérification
Cas de régression ajoutés pour les conflits, les bus différents, les directions et les formats invalides. Suite de release non lancée. Aucun accès véhicule.

## Suite
Validation groupée sur la distribution et avec des captures physiques.
