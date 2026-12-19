# Journal de correction CI du 19 décembre 2026

Campagne demandée par l’utilisateur, sans publication de release.

- Exécution initiale : https://github.com/Hellorheaven/CamaroDiag/actions/runs/50503167891
- Corrigé : accolade surnuméraire dans knowledge/network/knowledge-advice.test.cjs. Les 12 tests de ce fichier passent localement avec les dépendances du commit testé.
- Corrigé : analyse de nullabilité dans GdsCalibrationHistoryPreview.cs après validation de be. Compilation Windows à vérifier.
- Corrigé : indentation trompeuse dans j1979_desktop_ui.cpp, rejetée par -Werror sur Linux amd64 et arm64.
- Corrigé : construction de la requête dans qualified_transactions.hpp pour éviter le diagnostic GCC 14 stringop-overflow. Compilation locale du test concerné réussie avec -O2 et -Werror.
- La première campagne n’a pas atteint les tests Android et la vérification interhôtes. Une nouvelle validation des corrections est déclenchée explicitement sur le commit suivant.
- La tâche Linux arm/v7 était encore en cours au dernier relevé. Aucun déploiement effectué.
