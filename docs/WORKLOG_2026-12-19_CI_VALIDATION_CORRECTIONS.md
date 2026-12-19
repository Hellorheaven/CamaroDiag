# Journal de correction CI du 19 décembre 2026

Campagne demandée par l’utilisateur, sans publication de release.

- Exécution initiale : https://github.com/Hellorheaven/CamaroDiag/actions/runs/50503167891
- Corrigé : accolade surnuméraire dans knowledge/network/knowledge-advice.test.cjs. Les 12 tests de ce fichier passent localement avec les dépendances du commit testé.
- Corrigé : analyse de nullabilité dans GdsCalibrationHistoryPreview.cs après validation de be. Compilation Windows à vérifier.
- Corrigé : indentation trompeuse dans j1979_desktop_ui.cpp, rejetée par -Werror sur Linux amd64 et arm64.
- Corrigé : construction de la requête dans qualified_transactions.hpp pour éviter le diagnostic GCC 14 stringop-overflow. Compilation locale du test concerné réussie avec -O2 et -Werror.
- La première campagne n’a pas atteint les tests Android et la vérification interhôtes. Une nouvelle validation des corrections est déclenchée explicitement sur le commit suivant.
- La tâche Linux arm/v7 était encore en cours au dernier relevé. Aucun déploiement effectué.

## Vérification des premières corrections

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50504330717 : Windows, Linux amd64 et arm64, ECU natif, ESP32, STM32, découverte Windows et rejeu interhôtes réussis au dernier relevé.
- Le contrôle Knowledge a révélé deux modules absents du dépôt : migrate-corpus-snapshot et restore-corpus-snapshot. Réintégration de leurs versions locales.
- Corrigé : partage de références dans la fixture legacy, libellé d’entropie et révision précédente de deux fixtures de chiffrement. Les 27 tests ciblés passent localement.
- La validation Android reste à exécuter. Linux arm/v7 et analyseur natif étaient encore en cours au dernier relevé.

## Vérification Android et compilation native

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50504877601 : Knowledge, Windows, Linux amd64/arm64, ECU natif, ESP32, STM32 et rejeu interhôtes réussis.
- Un test CSV kilométrique attendait une ancienne dernière colonne. Attente mise à jour pour comparison_vin_rechecked.
- Le SDK Android ne fournit pas O_DIRECTORY. Ouverture sans suivi des liens, vérification du type de descripteur par fstat avant fsync.
- Conflit de résolution de decode dans le test C++ GMLAN. Appels qualifiés, compilation locale réussie avec -Werror.
- Nouvelle validation requise pour Android, l’analyseur natif et la cible arm/v7.

## Corrections de compilation Android

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50505722306 : les tests ont atteint la compilation Android et signalé des erreurs Kotlin dans les tests et l’application.
- Corrigé : constantes de tests, accès aux enum imbriérés, longueur JSON, type de l’OSID, état Compose délégué et import OutlinedButton.
- La compilation Android complète nécessite la validation GitHub suivante. Le test natif GMLAN et arm/v7 étaient encore en cours.

## Nouvelle vérification

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50506734824 : téléchargement Maven interrompu par HTTP 429. Les tests Android n’ont pas pu être confirmés sur cette tentative.
- Le test natif des commandes de bureau déclarait deux variables capture. Renommage de l’invocation passive, vérifié par compilation locale -Werror.
- Nouvelle validation du commit corrigé. Les autres composants déjà terminés ont réussi.

## Tests DPS et VAT

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50507883674 : compilation et tests Knowledge réussis, quatre tests Android DPS/VAT échouent.
- Corrigé : noms des fixtures SPAT à deux chiffres, structure des éléments XSD de test. Une étiquette VAT inconnue reste non qualifiée tout en conservant les lignes de libellés.
- Lint : conservation du numéro officiel de bulletin GM avec une suppression locale de TypographyDashes pour les deux traductions.
- Validation complète requise. Les résultats des tâches natives longues restent à vérifier.

## Empaquetage et liaison

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50508796198 : compilation Android et lint réussis. Une attente VAT contredisait le rejet des tags inconnus. Le rejet strict est conservé et le test corrigé.
- Le build APK a rencontré un doublon de métadonnées OSGi entre dépendances. Exclusion ciblée de ce fichier de métadonnées.
- La cible du test natif des commandes manquait native_evidence_io.o à la liaison. Dépendance ajoutée.
- Nouvelle validation nécessaire pour l’APK et l’analyseur natif.

## Vérification ciblée

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50510148954 : APK debug, lint, Windows et compilations Linux amd64/arm64 réussis.
- Corrigé un littéral Byte dans ElmUdsPayloadTransportTest. La prochaine exécution cible Android et les tests natifs après correction de la liaison.

## Test natif des commandes

- Le test de catalogue exigeait un fichier de sortie même pour les inspections qui retournent leurs résultats sur stdout. L’invariant vérifie désormais le type du champ de sortie lorsqu’il existe.
- Le test Android ciblé est en cours sur le commit précédent. La validation native ciblée porte sur le correctif suivant.

## Tests unitaires de l’application

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50511537813 : compilation des tests app en échec.
- Corrigés : import assertNull, appel JSON length(), parenthèses d’une fixture FlexFuel et écriture de fichier compatible Android.
- Nouvelle vérification Android ciblée. Le contrôle natif du correctif précédent reste en cours.

## Découpage CAN Console

- État, génération de contexte et journal CAN déplacés dans CanConsoleViewModel. La façade conserve les propriétés existantes.
- Correction des assertions de câblage périmées et des alias de commandes natives.
- Validation ciblée Android et native demandée avant tout passage au menu suivant.

## Découpage CAN — validation non verte

- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50514420831 : compilation réussie, tests Android en échec.
- Échecs observés dans les tests de console, de pilotage, de métadonnées DPS, de comparaison FlexFuel et de connaissances.
- https://github.com/Hellorheaven/CamaroDiag/actions/runs/50513113408 : suite native réussie sur la version précédant la dernière adaptation des tests.
- État et journal CAN extraits. Les fonctions de capture, d’envoi et d’export restent dans la façade. Découpage du premier menu incomplet.
- Aucun menu suivant commencé. Le déclencheur temporaire est retiré.

## Reprise du soir — propriétaire unique de la console CAN

- Base examinée : `59a016353085664c6e1334a51af2314b370e3472`, PR #139, `chore/unified-ci`. Exécution Android `50521821563`, compilation réussie ; 1 281 tests, 9 échecs, 1 ignoré. Les fonctions de capture, d'envoi et d'export étaient déjà déplacées au commit `1e4e166` mais utilisaient encore `with(host)` et les réservations de jobs de la façade.
- `CanConsoleViewModel` possède désormais les modèles d'état CAN, les quatre réservations de capture/requête et de nettoyage détaché, le fichier privé de capture, le journal et l'inspection de capacité. Sa dépendance au parent se limite aux services/session partagés et à leur scope. Élimination des implémentations doublées de journalisation et des délégations circulaires. Le parent conserve les jointures du transport et les invalidations compte/véhicule/DoIP ; lecture seule des réservations et barrière d'arrêt explicite. Initialisation du propriétaire CAN avant `init`.
- Régression IA : désambiguïser une question courte sur l'état FlexFuel en français (participe normalisé en impératif) sans autoriser une commande, y compris une instruction composée. Plusieurs tests-source suivaient des ancres/spaces obsolètes : contrôle des mêmes garanties de capture physique, suivi de journal, consentement, séquence Mode 09/GM et cycle de vie GDS. Le bouton de lecture odomètre reste accessible sans canal standard pour afficher le résultat explicite indisponible : la garde de transport précède toute lecture. Le commit concurrent `a10900d7865077f994afc0471ece94b65270e81b` a été pris en compte ; ses adaptations de tests ont été rapprochées des assertions plus précises et son changement de bouton annulé pour préserver ce comportement.
- Nouveau test-source de propriété exclusive des jobs et de la barrière de fermeture. `git diff --check` réussi. Pas de SDK Android/Gradle local ; la compilation et les tests du présent lot restent à confirmer par la validation ponctuelle. L'exécution `50522864239` concernait uniquement le commit précédent `a10900d`.
- Aucune branche nouvelle, aucun changement Firebase, aucune publication ni fusion, aucune preuve physique nouvelle. Calibration reste le prochain découpage après validation du menu CAN.

### Vérification du propriétaire CAN

- Code publié : `bfa44ac5ef05163e5a884b26c631024a217882d8`. Intégrité : blobs et arbre GitHub identiques au clone local. Validation antérieure `50522864239` (`a10900d`) : 1 281 tests, 5 échecs, 1 ignoré ; les deux régressions du bouton Odomètre confirmaient qu'il devait rester accessible pour produire le diagnostic indisponible.
- Validation ponctuelle `50523417704`, SHA `ae9fb88e4fa0f466f2b0381aa9c896da096a6927` : compilation Android réussie, 1 282 tests, **1 échec**, 1 ignoré. Le seul échec est `CanConsolePrimaryActionsTest.consoleTransmissionCannotOvertakeOtherDiagnosticCampaigns`, dont la chaîne `private fun diagnosticCampaignPending()` sélectionnait maintenant le délégataire CAN au lieu de l'implémentation `internal` du parent.
- Correction groupée des trois ancres (console, pilotage, guide) vers la garde réelle dans `MainViewModel`, sans suppression d'assertions ni modification du code d'exécution. Vérification statique locale : 18/18 méthodes CAN identiques après normalisation de la suppression de `with(host)` et de l'accès au scope ; 6/6 contrôles ciblés des ancres, du verrou d'admission partagé, des résultats RX et de l'odomètre réussis. Une dernière campagne Android doit confirmer la correction ; aucune nouvelle modification applicative avant ce résultat.

### Clôture logicielle de la console CAN — 19/12/2026 19:37 (Paris)

- SHA validé : `bf0c090c9087091bb8c8ded79ec5bf3a44122d96`, campagne [50524168841](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50524168841). Job `compile` réussi, `testDebugUnitTest --continue --warning-mode=fail` : BUILD SUCCESSFUL, aucun test en échec. La campagne précédente comptait 1 282 tests dont un ignoré ; le dernier commit ne modifie que les assertions existantes, le journal et le déclencheur. La recette physique reste distincte.
- Suppression du déclencheur temporaire `validate-can-once.yml` après le gate. Pas de nouvelle branche, pas de tests systématiques au fil des commits, pas de déploiement. Console CAN : découpage logiciel validé. Prochaine extraction : Calibration (identification, cartographie, sauvegardes, fichiers), avec les dépendances partagées FlexFuel conservées sans dupliquer les acquisitions.

- Consolidation du lot CAN en un commit unique après validation de la campagne 50524168841. Les déclencheurs temporaires sont retirés.
