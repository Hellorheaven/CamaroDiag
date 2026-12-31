# CamaroDiag 2.1.2 — 19 décembre 2026 — corrélation CAN

## Reprise
Base 6dc6d34. Lecture du corrélateur ISO-TP et des tests de console CAN.

## Développement
- Reconnaissance des acquittements UDS 6E et GM 7B pour les requêtes 2E et 3B.
- Vérification de l'identifiant exact et de la longueur de la réponse. Les données écrites ne sont pas attendues dans l'acquittement.
- Un acquittement reste distinct d'une relecture de valeur. Aucun nouvel envoi véhicule ajouté.

## Vérification
- Cas ajoutés pour identifiant incorrect, autre ECU, réponse trop longue et requête incomplète.
- Tests de release non lancés. Essai matériel non réalisé.

## Suite
Valider en distribution complète et sur une capture CAN physique qualifiée.
