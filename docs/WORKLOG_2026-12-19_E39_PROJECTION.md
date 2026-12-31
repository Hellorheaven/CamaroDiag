# CamaroDiag 2.1.2 — 19 décembre 2026

## Reprise
Commit 847fe8c et journal TRANSFER_REDACTION. Les lectures physiques C0 et 20A3 existent déjà.

## Correction
La projection documentaire 20A3 vers l'intervalle brut du BIN E39 est supprimée si le transport sait lire C0 mais que la référence de démarrage ne correspond pas ou reste inconnue. Les octets observés restent affichés. Les anciens transports sans lecture C0 conservent la projection explicitement documentaire. L'écran explique la suppression.

La réponse 22 est maintenant effacée du tableau temporaire même si la vérification du contexte échoue.

## Vérification
Scénarios synthétiques ajoutés pour C0 concordant, différent, refusé et transport ancien. Suite de release non exécutée. Le code ne démontre aucune écriture FlexFuel ni identité complète du firmware.

## Suite
Validation physique groupée et identification de l'utilitaire SPS/DPS de persistance.
