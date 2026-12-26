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

### Calibration — convergence des travaux parallèles

- Après extraction locale de 18 actions hors véhicule (état, génération, imports et comparaison, cartographies, récupération, traces), la publication à partir de `d90221d` a été refusée par le contrôle de tête, car `e85c28562877e064f6f156b45e486268285463a2` avait déjà intégré une extraction Calibration plus large (2 153 lignes, Main réduit à 7 853). Aucun écrasement du lot parallèle ; le commit de travail hors véhicule reste conservé localement.
- Revue du code de cette version : les tests-source de navigation, reçus d'archive FlexFuel, identification GMLAN, acquisition et guide consultaient encore la façade. Six fichiers de tests sont raccordés aux corps déplacés, sans retirer leurs exigences. Les assertions portant sur les invalidations et l'admission transversales demeurent sur MainViewModel. La validation ponctuelle de `e85c285` est indépendante de ce correctif ; ne pas déclarer la nouvelle tête compilée/testée tant que le gate groupé n'est pas vert. Le propriétaire de la génération d'import et certains jobs restent encore dans la façade, comme les fonctions de trace. Aucun changement de code d'exécution ou Firebase dans ce lot de convergence.

### Calibration — propriétaire effectif des opérations, réservations et générations

- Campagne `50525304261` sur `e85c285` : compilation Android réussie, 1 282 tests, **12 échecs**, 1 ignoré. Les 12 échecs correspondent aux six classes de tests-source réorientées dans `36b9f71` (guide, navigation, reçus d'archive et récupération, snapshot FlexFuel et identification GMLAN). La campagne suivante `50526193569` sur `41b757c` est en cours au moment de ce travail.
- Reprise sur `41b757c1b3b6a155acca511e8e36d160aa81816b`. `CalibrationViewModel` possède désormais la génération d'import, l'analyse de traces et son job, les générations et réservations des acquisitions d'identification/GM/FlexFuel et du fonds d'archives FlexFuel, l'historique carburant et l'instance du stockage privé. Les quatre réservations restent visibles en lecture seule pour les barrières du parent/console ; les trois setters physiques notifient toujours `admissionChanged`, y compris à la fin de la coroutine. Le parent appelle les invalidations explicites et réserve la génération de sa lecture initiale sans écrire les propriétés du propriétaire. Initialisation du menu avant `init`, comme la console CAN.
- Suppression des 36 enveloppes `with(host)` restantes dans les blocs archive/identité/capture et des enveloppes hors véhicule. Les deux blocs métier ont été comparés après normalisation des enveloppes, du scope parent, de la référence à l'application et de la visibilité des helpers : corps identiques. Les gardes, la licence, les persistances privées et les contrôles d'intégrité ne sont pas modifiés. Les dépendances du parent sont explicites, la durée de vie de tous les jobs reste celle du parent. Les délégations circulaires aux helpers de cartographie ont été supprimées.
- Nouvel invariant source dans `CalibrationWorkspaceNavigationTest` : propriétaire unique des jobs, de la génération et de l'état, ordre d'initialisation, scope et notifications, absence de `with(host)`, et invalidation explicite. L'assertion de `ActionMenuGuideTest` cible le scope partagé réel. 8/8 contrôles statiques réussis, 21 accès host contrôlés (dont deux API héritées), `git diff --check` propre. Aucun nouveau test matériel. La validation groupée Android de cette tête reste nécessaire ; la campagne en cours porte sur le commit précédent.
- Restent les tâches de calibration/mémoire/DoIP liées aux connexions physiques dans le parent : tenir compte des parcours réels du menu et des gardes transversales avant tout déplacement supplémentaire. Pas de nouvelle branche, pas de déploiement, pas de Firebase, pas de fusion/release.

### Calibration — opérations physiques du menu et validation à un seul échec

- Campagne `50526193569` sur `41b757c` : compilation réussie, 1 282 tests, **1 échec**, 1 ignoré. Le seul échec compte les deux appels à `GmlanMode09Admission.physicallyAttributedEcmVin` dans la seule façade. Le premier appel reste dans la lecture initiale après connexion, le second dans la lecture explicite Calibration. Le travail parallèle a déjà ajouté un comptage combiné dans `6786e76` ; assertion renforcée ici à un appel dans chacun des deux propriétaires. Aucun changement de la preuve VIN.
- Publication précédente `410ec022f2a2c153bb187e17b25e9087bc4930d6`, intégrité des cinq blobs et de l'arbre confirmée. Nouvelle extraction : 12 actions du menu (capture mémoire J2534, lectures DID et DTC, OBDb, export identité, import/validation/capture sauvegarde DoIP, inspection gateway, export monitoring, confirmation et opération DoIP). Propriétaire de capture mémoire et de sa génération dans Calibration ; annulation explicite transversale et admission de la console préservées. Les formateurs DTC spécifiques suivent le menu ; le remplacement de l'inventaire DTC demeure une opération atomique partagée, gardée par le test de contexte. Les connexions J2534, le verrou commun enhanced UDS, la réservation et l'annulation DoIP accessible aussi depuis CAN, et le verrou/journal des événements de transport restent dans le parent. Les contrôles d'identité, de double acquisition et de vérification du ZIP, de consentement DoIP, les jetons de contexte et les gardes de licence demeurent inchangés.
- Trois tests-source d'admission suivent désormais la visibilité `internal` du lanceur partagé, pas le délégataire local. Nouveau test de l'admission/journal partagé et des 12 actions de calibration physique. Contrôles statiques : 12/12 façades, génération/réservation mémoire uniques, deux preuves VIN réparties, remplacement atomique DTC, consentement et vérification ZIP, verrou du journal ; `git diff --check` propre. Le déclencheur du lot parallèle sur `6786e76` est préservé ; aucune seconde campagne concurrente déclenchée pour ce changement.
- MainViewModel : 6 585 lignes (avant cette extraction 7 706). CalibrationViewModel : 3 310 lignes. Le menu dispose de son propriétaire, sa validation logicielle finale reste ouverte. La campagne en cours porte sur le lot précédent de propriété des jobs ; celle du découpage final devra tester la nouvelle tête avant le menu suivant. Pas de qualification matérielle, aucune branche nouvelle, aucun déploiement, aucune fusion ou Firebase.

### Gate du propriétaire Calibration et validation finale

- Campagne [50526965614](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50526965614) sur `6786e764d2b3b4244af0f647fed0c06cbe75c35a` : job Android `compile` réussi, suite unitaire verte. Le lot des douze actions physiques de `e551f418f8d781e99255c176ab45c47084e60d13` est publié, arbre/blobs vérifiés. Déclenchement ponctuel du gate final du menu (pas de campagne concurrente). Aucun essai véhicule.

### Approbation du journal officiel

- Le propriétaire approuve explicitement l'entrée du 19/12/2026. Consolidation quotidienne : [WORKLOG_2026-12-19_2_1_2_CONTINUATION.md](WORKLOG_2026-12-19_2_1_2_CONTINUATION.md). Approbation documentaire uniquement ; la qualification physique, le gate final et l'autorisation de fusion/release restent distincts.

### Gate sur le découpage physique et dernière ancre de test

- Campagne [50527532845](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50527532845) sur `3f0d20f4a59f2eff286234e3798a704b5f7f43ab` : compilation Android réussie, 1 284 tests, **1 échec**, 1 ignoré. Le seul échec (PilotageWiringTest.cancelledGmAndDoIpOperationsRetainCleanupReservation) a été anticipé par contrôle statique : l'agrégat de sources sélectionne d'abord le délégataire CAN `cancelDirectDoIp()` puis s'arrête sur `inspectDirectDoIpGateway` désormais dans Calibration, avant l'annulation réelle du parent. L'ancre est orientée vers MainViewModel ; assertions de réservation conservées, aucune modification du code d'exécution. Comparaison statique supplémentaire : 12/12 corps métier identiques après normalisation des dépendances/scopes et deux mises à jour d'inventaire partagées. Dernier gate ponctuel sur la tête corrigée, puis retrait du déclencheur s'il est vert. Approbation documentaire officielle `6f17820` conservée ; pas de recette véhicule.

- Gate final Calibration : campagne 50528114503 réussie. Déclencheur temporaire retiré et lot consolidé.

- Véhicule : profils, garage, import historique et sélection déplacés dans VehicleViewModel. États chargés à la demande pour préserver l’ordre d’initialisation. Suite Android réussie, campagne 50531648264. Déclencheur temporaire retiré.

## Découpage Odomètre — correction de validation
- Commit a44d118, [validation Android 50532620430](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50532620430) : compilation réussie, 13 échecs de tests de lecture des sources sur 1 284 tests.
- Références des tests adaptées à MileageViewModel et à la visibilité des réservations CAN partagées.
- Nouvelle validation ponctuelle demandée. Scan OBD attend la réussite de cette validation.
- Validation 08527f6, [50533344113](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50533344113) : 1 échec sur 1 284 tests, comptage Mode 09 sur sources réunies. Le comptage vérifie désormais chaque parcours séparément.

- Kilométrage : campagne 50534069904 réussie. État, audit, exploration et historique dans MileageViewModel. Déclencheur temporaire retiré, lot consolidé.

- Scan OBD : campagne 50535385092 réussie. État et opérations déplacés dans ObdScanViewModel, campagne USB partagée conservée. Déclencheur temporaire retiré.

## Connexion — extraction
- Reprise du Scan OBD validé par 50535385092.
- ConnectionViewModel prend en charge les adaptateurs, la découverte USB/Bluetooth, les transitions et le pont J2534.
- Les contrôles d’identité et de génération restent partagés. Les outils de micrologiciel restent dans leur parcours dédié.
- Tests de source adaptés. Validation Android ponctuelle demandée. Aucun essai véhicule.
- Suite après validation : Modules.

- Connexion : campagne 50536197941 réussie. Déclencheur temporaire retiré, lot consolidé.

- Modules : campagne 50537568706 réussie. Inventaire et topologie dans ModulesViewModel. Déclencheur temporaire retiré.

- Télémétrie : campagne 50538353650 réussie. Acquisition et enregistrement dans LiveTelemetryViewModel. Déclencheur temporaire retiré.

- DTC : extraction de DtcViewModel et délégation depuis MainViewModel. Tests Android réussis, exécution 50539040264. Workflow ponctuel supprimé après validation.

- Pilotage : extraction de ControlViewModel, délégation depuis MainViewModel. Aucun état propre supplémentaire : les observations BCM, tests fonctionnels et données de cartographie restent dans leurs propriétaires. Tests Android réussis, exécution 50539768959. Workflow ponctuel supprimé après validation.

### Vérification des autres entrées de navigation
Lecture de `DiagTab` et du routage de `CamaroDiagApp.kt` à la fin du découpage.
- Tests fonctionnels : écran FunctionalTestsScreen dédié ; orchestration des campagnes conservée dans MainViewModel, également utilisée par Pilotage.
- Firebase : FirebaseTestsScreen dédié ; contrôle d’accès partagé.
- Simulateur OBD : OwnerObdSimulatorScreen dédié ; cycle de vie du simulateur conservé dans la façade.
- Debug : l’entrée DEBUG_DOWNLOADS redirige vers À propos ; DebugDownloadsScreen est affiché dans Mises à jour pour les propriétaires.
- Licence : LicenseScreen dédié ; état et droits de licence partagés avec les autres menus.
- Mises à jour : cartes de mise à jour et de micrologiciel dédiées ; opérations de connecteur existantes conservées.
- Guide : HardwareGuideScreen et assistant de guide dédiés.
- À propos : AboutAppCard, sans état métier propre identifié dans ce routage.
- Réglages : SettingsScreen dédié ; langue, unités et sessions utilisent les services partagés.
- FlexFuel, également présent dans DiagTab : carte LFX et panneau de recommandation dédiés, opérations de diagnostic et d’archives dans CalibrationViewModel.
Aucun ViewModel supplémentaire créé pour ces entrées. Les tests exécutés sont les tests unitaires Android existants ; aucun essai sur véhicule physique n’a été réalisé.


## Vérification des autres menus après découpage
- Les dix ViewModels demandés sont présents. Les contrôles Android ponctuels ont réussi pour chacun. Le déclencheur temporaire a été retiré.
- Tests fonctionnels : écran dédié. Les campagnes physiques, la validation des preuves et leur annulation restent dans le coordinateur partagé avec Pilotage et les outils natifs. Cette partie contient encore une quantité importante de logique.
- Tests Firebase : écran dédié, autorisation locale partagée avec les contrôles du compte.
- Simulateur OBD : écran dédié et service de simulation dédié. Le coordinateur conserve les contrôles d’accès et le cycle de vie.
- Versions Debug : écran dédié accessible depuis À propos, ancien onglet redirigé.
- Licence : écran dédié, état fourni par la porte d’authentification.
- Mises à jour : écran et gestionnaire dédiés. Les opérations USB du micrologiciel restent coordonnées avec l’état de connexion.
- Guide et À propos : écrans ou cartes dédiés, navigation assurée par l’application.
- Réglages : écran dédié. Les préférences de langue et d’unités restent dans le coordinateur et sont utilisées par les autres menus.
- Aucun ViewModel vide ajouté pour ces écrans. La séparation éventuelle des campagnes fonctionnelles partagées reste un chantier distinct. Aucun essai sur véhicule ni déploiement Firebase.

## Tests fonctionnels — extraction complémentaire
- Le volume des campagnes et de leurs résultats justifie FunctionalTestsViewModel. État et suivi du catalogue déplacés ; campagnes USB partagées et contrôles d’accès conservés dans le coordinateur.
- Corrigé le test de câblage FlexFuel pour lire le nouveau propriétaire du contrôle. Tests Android réussis, exécution 50547615119. Déclencheur ponctuel retiré. Aucun essai physique.

## Simulateur OBD — extraction
- Sources examinées : MainViewModel, OwnerObdSimulatorScreen, OwnerObdSimulator, service et tests associés. L’état, le démarrage, les paramètres et l’export sont déplacés dans OwnerSimulatorViewModel.
- Les contrôles de compte et de génération restent partagés. La révocation des droits, le changement de compte et la fermeture appellent toujours l’arrêt avec effacement.
- Vérification statique git diff --check réussie. SDK Android absent localement. Validation Android groupée à effectuer sur ce lot. Aucun essai physique ni changement Firebase.

- Simulateur OBD : validation Android réussie, exécution 50549742547. Déclencheur ponctuel retiré.

## Fermeture des diagnostics
- MainViewModel conserve les réservations avant invalidation et attend la fin des nettoyages avant de déconnecter le transport partagé.
- Ajout de tests de fermeture avec nettoyage différé, réservations en double et liste vide. Validation Android réussie, exécution 50550512617. Déclencheur ponctuel retiré. Aucun essai physique.

## Mises à jour USB — extraction du 20 décembre
- Inspection ROM, première installation et mise à jour USB déplacées dans FirmwareUpdatesViewModel. La façade conserve les points d’entrée de l’écran.
- Contrôles de compte, de génération, d’exclusivité USB et de somme de contrôle conservés. Aucun changement de service Firebase.
- Test de câblage adapté au nouveau fichier. Vérification statique git diff --check réussie. Validation Android groupée à effectuer.
- Validation 50589411315 : compilation bloquée par l’import AdapterTier manquant après extraction. Import corrigé ; nouvelle validation groupée demandée.

- Mises à jour USB : validation Android réussie, exécution 50589974671. Déclencheur ponctuel retiré.

## Fermeture du déclencheur partagé
- Validation DTC observée réussie, exécution 50590576599. Déclencheur ponctuel retiré après la fin des deux validations.

## Effacement DTC — 20 décembre
- Les refus de transport sont affichés dans Défauts. Une opération concurrente est signalée avant de lancer un nouvel effacement.
- Un acquittement suivi d’un échec de relecture reste identifié comme tel. Aucun effacement automatique supplémentaire. Consigne ELM précisée, contact allumé et moteur arrêté.
- Tests Android réussis, exécution 50590576599, avec tests de régression de relecture et annulation. Aucun essai physique. Déclencheur ponctuel retiré.
- Cause exacte du cas signalé à confirmer avec le code défaut, l’interface et le message affiché.

## Lisibilité des défauts — retour sur 2.1.1
- Le tag 2.1.1 affiche les notices de couverture avant les codes et répète les avertissements d’identité dans chaque carte.
- Sur la branche de développement, codes agrandis, statut et module sur une ligne séparée. Détails au toucher et informations complémentaires repliables. Aucune modification du moteur IA.
- Tests Android réussis, exécution 50591658853. Déclencheur ponctuel retiré. Le tag 2.1.1 installé reste inchangé.

## Effacement DTC — relecture indisponible
- Correction complémentaire ELM et J2534 : après acquittement, trois modes indisponibles déclenchent un échec de relecture explicite. Une liste positive vide reste une preuve de lecture.
- Test ajouté pour distinguer absence de réponse et liste vide. Validation Android groupée demandée. Aucun essai véhicule effectué.
- Validation Android réussie, [50592416651](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50592416651). Déclencheur ponctuel retiré. Le cas matériel rapporté reste à confirmer avec le message affiché et le type d’interface.

## Explications des défauts
- Les interprétations du catalogue pour le profil identifié, causes possibles et contrôles sont affichés immédiatement. Les moniteurs GM et l’assistant documentaire restent consultables sur demande.
- Les descriptions génériques de remplacement sont évitées ; un code sans définition locale affiche un message court. Aucune cause inventée pour les codes non documentés.
- Tests Android réussis, exécution 50593698025. Déclencheur ponctuel retiré. Codes précis rencontrés sur véhicule encore inconnus.

## Libellés DTC supplémentaires — 20 décembre
- Ajout des descriptions bilingues de 23 codes de circuits sonde à oxygène, injecteurs et EVAP. Sources documentaires NHTSA : GM 25-NA-095 (injecteurs), MC-10073696-2280 et SB-10062541-7690 (oxygène), SB-10072627-3639 (EVAP). Les descriptions génériques ne confirment aucune pièce défectueuse.
- Libellé disponible affiché sous le code ; les descriptions UDS brutes et messages de dictionnaire absent ne sont pas présentés comme une définition.
- Tests de catalogue et de présentation ajoutés ou adaptés. Validation Android groupée demandée. Aucun essai véhicule.
- Validation Android réussie, [50594462992](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50594462992). Déclencheur ponctuel retiré. Le tag 2.1.1 reste inchangé.

## Défauts documentés par un moniteur GM
- Lorsque l’interprétation du profil manque mais qu’un moniteur GM correspond au calculateur identifié, afficher son composant, sa stratégie et son critère avant le libellé générique. Les conditions détaillées restent repliables.
- Cas de couverture identifié dans le catalogue 2019 LT4, notamment P0196–P0198. Aucun seuil appliqué hors profil vérifié.
- Tests Android réussis, exécution 50595623106. Déclencheur ponctuel retiré.

## Lisibilité des défauts dans le scan OBD — 20 décembre
- Les cartes du scan affichent le libellé disponible. La fiche privilégie les contrôles du catalogue pour le véhicule identifié, puis le moniteur GM et enfin le libellé générique.
- Les références GM et l’assistant documentaire sont consultables sur demande. L’identité ECU reste requise pour les données spécifiques.
- Régression de présentation ajoutée. Validation Android groupée demandée, aucun essai physique.
- Tests Android réussis, [50596339457](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50596339457). Déclencheur ponctuel retiré. Aucun essai véhicule effectué.

## 20 décembre 2026 — Descriptions des défauts et licence

- Les listes Défauts et Scan OBD affichent le code et un libellé court. Si aucun libellé fiable n’est disponible, l’interface le signale.
- La fenêtre de détail et l’assistant de diagnostic sont réservés aux comptes réels dont la licence Premium ou le rôle propriétaire est confirmé. Les fiches spécifiques restent conditionnées à l’identification du véhicule et du calculateur.
- L’assistant peut utiliser le modèle local compatible pour les comptes licenciés. Le corpus privé conserve son contrôle d’accès existant.
- Le contrôle côté application protège l’affichage. Les catalogues compilés restent extractibles de l’APK.
- Validation Android : tests unitaires Debug réussis, avec contrôle des droits et des présentations. Exécution ponctuelle [39](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50597123428). Le workflow temporaire a été retiré.
