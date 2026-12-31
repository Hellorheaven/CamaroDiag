# E39 OS 12648907 — suivi des écritures RAM, 18 décembre 2026

Reprise après 0013cd237f56a0442d7a5a3748a90fc574aaf347.

- Les trois sites de store documentés dans WORKLOG_2026-12-17_E39_7C_INDIRECT.md sont 0xc6458, 0xc64dc et 0xc657c. Ce ne sont pas des points d'entrée de fonctions établis.
- L'inspecteur natif suit à présent une preuve de chemin statique bornée depuis chacun des 28 gestionnaires, distingue branche, appel direct, retour possible et switch vérifié, et indique les sites des branchements calculés non résolus. Les trois stores sont suivis séparément ; pas de confusion entre stockage RAM, checksum et flash.
- Le parcours évite les doublons à l'insertion et conserve un prédécesseur par instruction. Un chemin du graphe sur-approximé ne prouve ni faisabilité dynamique ni persistance. Les limites et troncatures sont explicites.
- Régressions synthétiques écrites : appel direct, branche conditionnelle LR non résolue, stores non atteints, image incorrecte, stride invalide et témoin long tronqué. Pas de compilation ni d'exécution avant la recette groupée.
- BIN originaux non accessibles dans cette session ; résultats réels des 28 parcours non calculés. Aucun DID FlexFuel ni procédé de programmation OEM nouveau démontré. Aucune opération véhicule.
