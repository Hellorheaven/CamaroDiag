# CamaroDiag 2.1.2 — 19 décembre 2026 — identité FlexFuel

## Reprise
Base 2d82262. Lecture de FlexFuelObdParameterTransaction, UdsClient et des tests de transaction.

## Développement
- Nouvelle vérification d'identité après la dernière lecture de valeur initiale, avant toute écriture ciblée.
- Contrôle de l'identité avant et après la relecture. Une identité modifiée pendant la lecture empêche de valider la valeur.
- Le CVN peut changer après écriture. VIN, famille, matériel, OS et calibration restent contrôlés.
- Les octets temporaires de relecture sont effacés.

## Vérification
- Cas synthétiques ajoutés pour changement d'OS avant écriture, pendant relecture et changement de CVN après écriture.
- Tests de release non lancés. Aucun essai physique effectué.

## Suite
Qualifier les définitions constructeur E39/E39A et les transports physiques avant activation d'une écriture réelle.
