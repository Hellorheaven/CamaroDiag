# CamaroDiag 2.1.2 — 19 décembre 2026

## Reprise
Commit 17f2a75, journal E39_BOOT_PART_PHYSICAL. La lecture C0 avant et après est déjà intégrée.

## Corrections
- BluetoothObdManager retire la connexion après un changement de réponse C0 et retourne le rapport partiel. La vérification de contexte précède le retrait. Le transport restaure son profil avant cette étape.
- NativeFlexFuelVatProbe et le rapport Linux exposent explicitement le changement C0 entre réponses terminales. Les suites de release vérifient ce cas.
- Une vérification syntaxique locale du header C++ gmlan_envelope_preview.hpp a réussi. La vérification des unités natives complètes reste inachevée car les headers communs sont absents du workspace partiel. Aucune suite de tests exécutée.

## Suite
Validation groupée sur la distribution complète et acquisition réelle sur véhicule. La méthode d’écriture persistante FlexFuel reste à établir. Aucun changement de workflow, de branche ou de corpus.
