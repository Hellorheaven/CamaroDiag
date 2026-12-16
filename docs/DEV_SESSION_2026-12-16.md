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
