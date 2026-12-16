# CamaroDiag 2.1.2 — reprise du 16/12/2026

## Branche et prévention de régression
- Branches actuelles : `main` et `chore/unified-ci` uniquement. Comparaison initiale : `chore/unified-ci` possède 2393 commits d'avance et 11 commits de retard par rapport à `main`, ancêtre commun `1c90c10`.
- **Poursuivre la 2.1.2 sur `chore/unified-ci`**, pas sur la branche par défaut, qui ne contient pas l'essentiel des intégrations IA/GDS2/DPS/FlexFuel. Aucun merge ni troisième branche.
- Les précédents commits du 16/12 sur `main` ne doivent pas être portés aveuglément : la branche 2.1.2 possède une console CAN plus avancée, un écran kilométrique plus complet et l'UI Pilotage détaillée.

## Correctifs 2.1.1 audités
- #137 : preuve ELM327 v1.5, `ATDPN -> A6`, `STP 61/62 -> ?`, `0100` fonctionnel. La branche 2.1.2 dispose **déjà** de `CanMonitorErrorTracker` (détection immédiate de `?` sans prompt), `stopReading` et restauration ; des tests couvrent le refus fragmenté. Le correctif plus simple `ElmMonitorEarlyRefusal` sur `main` serait redondant.
- #138 : lecture OBD A6 seulement si disponible et VIN/répondant corroborés ; écran vide, erreur et historique déjà présents sur la branche 2.1.2. Aucun DID BCM/IPC physique vérifié ; ne pas inventer de kilométrage GDS2.
- #60 : Pilotage présente des écrans et prérequis, mais aucun ensemble de huit commandes génériques n'a été validé physiquement. Ne pas déduire une action d'un libellé DPS.

## IA locale et sources GM DPS — code effectivement modifié sur la branche 2.1.2
- `GmDpsSourceReviewPanel.kt` : ajout d'un Job d'inspection suivi ; annulation au retrait d'accès, à la disparition du panneau, au `ON_STOP/ON_DESTROY` Android ; effacement de l'analyse agrégée, remise à zéro du busy parent ; protection contre le `finally` d'une ancienne opération qui effacerait l'état d'une nouvelle.
- Commits : `bf005087`, `0a677b2`, `be66ecb`, `709cca6`.
- Test-source ajouté `GmDpsSourceReviewPanelLifecycleTest.kt`, commits `fe2a4d3` et `4dc188f`. Tests écrits, **non exécutés**.

## FlexFuel, GDS2, corpus
- Sept champs et quinze octets structuraux OS 12648907 déjà répertoriés, sans preuve de leur signification fonctionnelle. Les séries 2012 et 2013–2015 ne qualifient pas un octet d'activation ni une opération d'écriture.
- Le corpus contient déjà les analyses VAT 2026, archives GM DPS/SPAT, cinq XSD et modèles d'analyse IA locale. Ne pas répéter les audits clos ; ne pas publier les fichiers OEM bruts ni confondre XSD/outil documentaire et commande ECU.
- Pas de signature de corpus ni de téléchargement firmware via GDS2 vérifié. Les labels Fuel Composition, B0178/B0184/B0185/B0186 et positions BIN restent trois sources non appariées.

## Prochaines vérifications
- Campagne de release groupée : compilation Android, tests Kotlin et cycle de vie Compose, tests du monitor refusé sans prompt et restauration OBD, lecture A6 et navigation Pilotage, source de l'IA et parité ponts.
- Qualification FlexFuel : paire avant/après de calibrations à états réellement connus, identité firmware et segments, checksum et sauvegarde physique/recovery avant toute éventuelle écriture.
- Ni CI/test déclenché par commit, ni modification Firebase, ni TX/flash ECU, ni fusion ni publication effectués durant cette reprise.

## Complément — protection mémoire de l'analyse GM DPS
- Le panneau conservait un tampon `ByteArrayOutputStream` supplémentaire contenant les octets GM DPS après remise à zéro de la copie inspectée. Remplacé par un tampon local de 512 Kio + 1 octet de contrôle, remis à zéro dans un `finally`, puis remise à zéro de la copie d'analyse existante.
- La borne de 512 Kio et la classification strictement documentaire restent inchangées ; aucune transmission ECU, aucune extraction propriétaire publiée.
- Commit source `d6ee2e006d886a57d079cd5d3dad2cb63aa852e3`, test-source adapté `65934337d05f9af727482b0c4f952ad3fe55db4e`.
- **Pas de compilation, test, CI, validation réelle ou release réalisés.**
