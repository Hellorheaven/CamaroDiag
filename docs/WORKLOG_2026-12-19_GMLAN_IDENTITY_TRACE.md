# CamaroDiag 2.1.2 — 19 décembre 2026 — traces d'identification GMLAN

## Reprise
Base f8a8e96. Relecture de GmlanTraceReview, du panneau de traces et des tests de qualification.

## Développement
- Décodage passif des réponses 1A 90, C1 et C9 sur la paire de référence 7E0/7E8, après contrôle du canal, du format, de l'ordre et de l'écho.
- VIN candidat vérifié sur 17 caractères et masqué dans la nouvelle présentation. OSID candidat sur quatre octets, valeurs nulles et tout-à-un rejetées.
- Les réponses restent des observations documentaires. Aucun accès physique, droit d'écriture ou identité de calculateur n'est accordé par ce décodage.

## Vérification
Cas synthétiques ajoutés pour réponse exacte, mauvais format, valeur réservée et autre route. Suite de release non exécutée. Aucun essai véhicule effectué.

## Suite
Validation groupée sur la distribution complète et comparaison avec une capture réelle du calculateur ciblé.
