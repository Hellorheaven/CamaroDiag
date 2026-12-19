# CamaroDiag 2.1.2 — 19 décembre 2026 — contrôle de relecture FlexFuel

## Reprise
Base 6cd2044. Examen de FlexFuelObdReadbackReview et de son appel depuis la transaction ciblée.

## Développement
- Un résultat sans changement demandé exige désormais une relecture fraîche du même calculateur.
- Une valeur différente de la valeur initiale est signalée comme inattendue, même si aucune modification n'était demandée.
- Aucun identifiant constructeur ni chemin d'écriture supplémentaire n'a été ajouté.

## Vérification
- Cas de régression ajoutés pour relecture absente, périmée, différente et identique.
- Suite de release non lancée. Validation Kotlin et véhicule encore nécessaires.

## Suite
Poursuivre les corrections 2.1.2 et qualifier les définitions OEM avant toute écriture physique.
