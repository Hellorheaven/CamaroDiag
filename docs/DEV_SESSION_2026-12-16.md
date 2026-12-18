# CamaroDiag — journal de reprise du 16 décembre 2026

## Périmètre
Version de travail 2.1.2 ; corrections remontées en 2.1.1 ; intégration Android/ponts ; analyse GDS2/DPS ; FlexFuel LFX 2012 ; corpus et IA.

## État vérifié
- Dépôt applicatif : `Hellorheaven/CamaroDiag`, branche par défaut `main`.
- Branches visibles à la reprise : `main` et `chore/unified-ci`. Ne pas créer de troisième branche.
- Corpus séparé : `Hellorheaven/CamaroDiag-Knowledge`.
- Le parcours `Lfx2012FuelReadOnly` lit les PID SAE 01 52/06/07/08/09 ; il n'autorise aucune écriture de calibration.

## Analyse effectuée
- Fichiers lus : `README.md`, `Lfx2012FlexFuelPreflight.kt`, `Lfx2012FuelReadOnly.kt`, `Lfx2012FuelReadOnlyTest.kt`, `BluetoothObdManager.kt` (parcours de lecture) et `docs/FLEXFUEL_LFX2012_READ_ONLY_FR.md`.
- `firstUnresolvedPid` vient de `discoverPidAvailability()` et désigne une frontière numérique de page de découverte des PID SAE. Ce n'est **pas** un index de la séquence de relevé.
- Le test `unansweredSupportPageLeavesEthanolUnknownAndPreservesKnownTrims` couvre le cas seuil 0x41 : PID 52 inconnu, PID 06 déjà annoncé et conservé.
- Une première modification incorrecte a interprété ce champ comme l'ordre d'acquisition (commit `fc2f9b2`). Elle a été corrigée immédiatement (commit `3ed12ae`) : le comportement numérique d'origine est préservé et son intention documentée dans le code.
- **Aucun test ni compilation lancé dans cette session**, conformément à la politique de tests de release. Aucun résultat de test physique ni compatibilité d'écriture FlexFuel revendiqué.

## Règles à préserver
- Android et les ponts Windows/Linux doivent dialoguer directement avec l'ECU selon les mécanismes vérifiés ; les ponts servent CamaroDiag, pas GDS2.
- S'appuyer sur les données GDS2/DPS comme références à analyser, sans confondre descriptions documentaires et commandes validées sur ECU.
- Ne pas toucher à Firebase sans instruction explicite.
- Maintenir l'autodétection par défaut, le choix manuel et l'affichage du résultat effectif ; aucune commande destructive implicite.
- Écriture FlexFuel limitée à une future implémentation qualifiée : identification firmware/segments, octets exacts et contrôles d'intégrité vérifiés, sauvegarde et récupération éprouvées.

## Prochain travail
1. Reprendre les défauts de console CAN (blocage au démarrage), du menu kilométrage et du menu pilotage signalés sur 2.1.1 ; conserver des preuves de correction dans le journal.
2. Examiner les interfaces GDS2/DPS et les archives fournies, distinguer services lecture seule et fonctions nécessitant qualification.
3. Vérifier la parité Android / pont Windows / pont Linux, notamment autodétection et choix manuel de protocoles.
4. Mettre à jour le corpus avec la provenance et le statut de chaque donnée, sans présenter une hypothèse comme validée.
5. Exécuter les tests fonctionnels regroupés au moment de la release, non à chaque commit.

## Reprise complémentaire — corrections et vérifications du 16/12

### Retours v2.1.1 confrontés au code réel
- Console CAN : `MainViewModel.startCanMonitor` lance déjà une capture sur `Dispatchers.IO` avec archivage brut, état de session et nettoyage à l'arrêt ; la seule présence d'un écran bloqué dans le retour utilisateur ne suffit pas à identifier la cause. Les observations et correctifs antérieurs sont recensés dans le corpus `camarodiag-v212-v211-feedback-ai-flexfuel-gds2-2026-12-15-v1.json` (issue #137). **Aucune résolution physique affirmée ici.**
- Odomètre : la navigation `DiagTab.MILEAGE` et le parcours `MileageAuditEngine` existent. Un rapport `null` affichait l'explorateur sans panneau de synthèse. Ajout d'un état vide/chargement explicite et d'un rappel de lecture physique, sans inventer de kilométrage ni faire de requête automatique ; commit `e6b107cee04c9daeaf09cac25172bd013b421b56`. Recette UI/ECU non effectuée.
- Pilotage : `DiagTab.CONTROL` ouvre `VehicleControlsScreen` et `VehicleControlCatalog`. Les menus avancés passent par la politique de licence ; le catalogue et les protections du démarrage à distance ne démontrent pas de services actionneurs GM physiquement qualifiés. Ne pas contourner les droits ni inventer d'activation.

### GDS2/DPS et corpus
- Pages consultées dans le document utilisateur `DPS User Guide.pdf` : 4–9 et 20–23. Page 9 : `Get Controller Info` nécessite une adresse ECU hexadécimale explicite et lit des données DID liées à SPS. Pages 20–23 : SPAT fournit exploration des archives et conversions ; ces fonctions hors ligne n'autorisent pas de programmation ECU.
- Publication d'une nouvelle **analyse documentaire non promue au corpus signé** dans le dépôt Knowledge : `pending/analysis/diagnostic/chevrolet/camaro/dps-user-guide-controller-info-vs-programming-2026-12-16-v1.json` ; commit `0f4a39ba76fa184d45b1261b7626ca5da9afb451`.
- Une entrée historique `gm-dps-spat-51-templates-and-config-xsd-2026-12-15-v1.json` existe déjà : ne pas répéter son analyse structurale validée sans nouvel élément.
- Le corpus historique reconnaît déjà des modifications sources concernant le suivi des erreurs ATMA, la présentation kilométrique, les menus Pilotage, les 15 positions candidates FlexFuel et un examen IA local. **Leur disponibilité en version publiée et leur fonctionnement sur le véhicule restent à qualifier.**

### État d'exécution
- GitHub : deux branches applicatives conservées ; les nouvelles modifications ont été écrites sur `main`, sans création de branche.
- Aucune compilation ou suite de tests déclenchée ; elles restent réservées à la campagne groupée de release.
- Pas de changement Firebase, de firmware, d'écriture sur véhicule ni de publication de données originales DPS/GDS2.
- Les mises à jour de `main` ne constituent pas une publication 2.1.2.

### Suite prioritaire
1. Examiner le chemin `captureCanMonitor` et les erreurs ATMA des clones ELM ; confronter à la preuve utilisateur et conserver les cas de blocage/absence RX distincts.
2. Confirmer l'ouverture des menus et la visibilité des refus de licence et des capacités non vérifiées dans la campagne graphique groupée.
3. Prolonger la comparaison FlexFuel par paires de calibrations à états réellement connus ; ne pas déduire la sémantique des quinze positions invariantes.
4. Mettre en cohérence le journal et les entrées de provenance du corpus après toute action significative.

### Ajustement direct console CAN après lecture de l'issue #137
- Issue source relue : `https://github.com/Hellorheaven/CamaroDiag/issues/137`. La recette ELM327 v1.5 a observé `ATDPN -> A6`, `STP 61/62 -> ?`, zéro RX passif, alors que `0100` répondait. Ne pas confondre refus de monitor passif et impossibilité de lecture OBD.
- `CanSnifferScreen` désactivait le sélecteur entier lorsque `availableRawCanProfiles` était vide. Désormais, à cet emplacement, un clic permet une **inspection manuelle de la connexion existante** via `onInspectConnection()` ; aucun nouveau profil n'est autorisé et le bouton Démarrer conserve son gate strict. Commit `3fb0baf58e6ef4d24584cfe104308d50f7c45f53`.
- Test de non-régression ajouté à `CanConsolePrimaryActionsTest.kt`, avec vérification de la conservation des gates TX et capture : commit `8291690ac4ee402f62c48f2ff5600120d67bd1f3`. Source enregistrée, **test non exécuté**.
- L'accès au journal de connexion et la reprise de la navigation sont distincts de la résolution complète d'un adaptateur qui ne rend pas la main. Le refus ATMA sans prompt et la restauration restent à valider à la release.
