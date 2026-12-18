# 18 décembre 2026 — GitHub Actions

Le contrôle research-plaintext-guard s'exécutait sur chaque push et PR. Les migrations, les marqueurs de validation et de release et le passage en revue avaient aussi des déclencheurs automatiques.

Décision utilisateur : aucune CI de branche. Le lancement de Release CamaroDiag depuis main appelle automatiquement la validation groupée (pr-unit-tests et connectors-ci), avec le contrôle des sources en clair. Le build de publication dépend du succès de la validation et du contrôle Windows. Les opérations de maintenance restent manuelles. Les contrôles sur véhicule restent à effectuer lors de la release.

La purge ponctuelle de l'historique Actions, déjà lancée, est indépendante des tests. Aucune release ni campagne de test demandée pour cette modification. Vérifier le résultat de la prochaine release avant de conclure à une validation fonctionnelle.
