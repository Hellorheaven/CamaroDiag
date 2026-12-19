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
