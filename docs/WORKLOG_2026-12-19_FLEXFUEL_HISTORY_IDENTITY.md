# CamaroDiag 2.1.2 — 19 décembre 2026 — historique FlexFuel

## Reprise
Base 8ebb022. Lecture de Lfx2012FuelSessionHistory, HistoryWindow, HistoryCsv, HistoryExportPolicy et tests associés.

## Développement
- Les statistiques ne comptent que les mesures attribuées au VIN et au répondant physique de la session.
- Les inspections non attribuées ont un compteur distinct. Elles ne deviennent ni des mesures à zéro ni des réponses négatives.
- Les exports CSV et leur autorisation de publication refusent une session non vérifiée avant écriture du premier octet.
- Les fixtures de tests représentent explicitement les identités vérifiées. Un cas séparé couvre les données brutes non attribuées.

## Vérification
Cas de régression ajoutés. Suite de release non exécutée, aucun calculateur interrogé.

## Suite
Validation groupée sur la distribution et avec les relevés physiques. Aucune modification du protocole d'écriture FlexFuel.
