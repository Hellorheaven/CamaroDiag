# CamaroDiag 2.1.2 — 19 décembre 2026 — corrélation des routines CAN

## Reprise
Base 23f82e5. Examen du corrélateur CAN des réponses diagnostiques.

## Développement
- Les réponses UDS RoutineControl sont associées au sous-service et à l'identifiant de routine.
- Les données d'option de la requête ne sont plus exigées dans le statut retourné.
- Une réponse négative avec NRC nul n'est pas considérée comme un résultat valide.

## Vérification
- Cas de régression ajoutés pour identifiant et sous-service incorrects, requête tronquée et NRC nul.
- Tests de release non lancés. Aucun échange avec un véhicule effectué.

## Suite
Vérifier sur une capture matérielle qualifiée et lors de la validation de release.
