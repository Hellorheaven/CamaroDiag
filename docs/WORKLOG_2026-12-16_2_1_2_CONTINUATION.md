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

## Reprise suivante du 16/12 — FlexFuel et robustesse du lecteur DPS

### FlexFuel : suppression d'une ambiguïté dans les éditions hors ligne
- Source `FlexFuelOfflinePatchReview.kt` : un ensemble global de 15 positions candidates acceptait auparavant un édit multi-octet réparti sur deux champs adjacents (ex. dernier octet de `composition-threshold` et premier octet de `frequency`). Cela permettait de soumettre une unique modification de champ pour deux champs distincts malgré la classification agrégée.
- Correctif : vérifier **avant la préparation de la copie de 3 Mio** que toute modification déclarée s'inscrit en totalité dans la fenêtre d'un seul des sept champs de `E39FlexFuelCandidateInventory.fields`. Les sous-fenêtres réelles restent acceptées ; les régions de contrôle et octets étrangers restent interdits par les protections existantes.
- Commit source `660a39244f4233f4e2b609c38ff7403607a6564f`. Tests ajoutés `8f1a9b7cda7127b9165c11ea6cbb4eea8f89ba47` (cas traversant deux champs, sous-champ autorisé structurellement). **Aucune preuve sémantique ou autorisation de programmation ECU acquise.**

### Source locale DPS : échec borné des fournisseurs de documents
- `GmDpsSourceReviewPanel.kt` : un `InputStream.read` d'un fournisseur Android défaillant pouvait retourner zéro sans fin et entraîner une boucle active, sans progression. Désormais seize lectures sans progression au maximum ; nouvelle lecture positive remet à zéro le compteur et la limite de 512 Kio reste appliquée.
- Commit source `bd18ba1cae6665b04cb3f313a4c35db482e4f086` ; garde de test source `f986c8c244eb3eac37eee59ca878eba6777390a8`. Pas d'exécution des tests.

### Contrôle #60 Pilotage
- Inspection de `VehicleControlsScreen` sur la branche 2.1.2 : accès existant aux écrans Adaptateur, Modules, Scan et DTC ; sonde BCM seulement sous une route compatible et après confirmation explicite ; les huit actions du catalogue sont décrites avec état `NOT_IMPLEMENTED` et sans service actuation universel validé.
- Ne pas transformer les noms des routines GM DPS `MEC/SBAT` ou l'alias GDS2 Odometer en commandes Pilotage/lecture compteur sans validation matérielle.

### État
- Corrections sur la branche active `chore/unified-ci` ; journal sur cette branche et preuves dérivées uniquement dans Knowledge.
- Compilation, tests unitaires/instrumentés, vérification ELM/ECU, merge, CI, release, Firebase et flash : **non effectués**.

## Reprise suivante — IA locale GDS2, identité des deux interprétations
- `GdsHistoryAiReviewPanel.kt` utilisait les deux SHA de buffers mais seulement le layout et l'ordre des octets du **premier** historique comme clé de vie Compose. À octets identiques, changer l'interprétation du second historique pouvait laisser visible une ancienne revue IA hors de son contexte de décodage.
- Correctif `4f50a47216bef2520670533b2cbb55a4f4d18078` : inclure `second.layout` et `second.byteOrder` dans la clé `key` et dans `DisposableEffect`. Les changements d'une interprétation doivent annuler/réinitialiser la revue locale et son statut.
- Test source ajouté `GdsHistoryAiScopeRegressionTest.kt`, commit `5c0b190ef024774a49548768f36effd3f6333995`. Aucun essai Nano, Build Android, test JUnit ou recette exécuté.
- Le modèle IA reçoit toujours uniquement le paquet minimal de compteurs/indicateurs ; les historiques bruts, empreintes, ECU/VIN, CAL/CVN et scripts GDS2 n'entrent pas dans la requête.

## Reprise suivante — cloisonnement des analyses DPS par compte
- Audit `KnowledgeAssetDialog` : le dialogue connaissait `uid`, mais `GmDpsSourceReviewPanel` ne le recevait pas. Les métadonnées locales de l'inspection pouvaient survivre à un changement de session tant que le panneau restait monté, sauf si un autre événement provoquait son nettoyage.
- Correctif : nouveau `accountScope: String?` transmis depuis l'identité déjà disponible dans le parent, intégrée aux clés de `DisposableEffect` et de `LaunchedEffect`. Un changement d'identité annule l'import et invalide ses compteurs/résultats, sans nouveau recours réseau ni modification du module Firebase.
- Commits `08d2c3223f49dc4112e444c3be993e70a90cb12e`, `0a618a5e6f58b665f2f51c6020cbcbf4c8b4696b`, test-source `ebce8d7d0942627254f96f51040061a9c1210e0e`. Tests non exécutés.

## Fin de passe — ressources FR/EN et test-source DPS
- Le panneau `GmDpsSourceReviewPanel` affichait sept libellés bilingues en dur. Mise en conformité avec les règles du dépôt : ressources `gm_dps_review_*` ajoutées dans `values/strings.xml` (EN) et `values-fr/strings.xml` (FR), `stringResource` utilisé pour les textes et paramètres formatés ; suppression du paramètre `french` et adaptation de l'unique appel dans `KnowledgeAssetDialog`.
- Commits source/parent `2603e4d56f198480f0f3132e2f774b4e8f67fc53`, `b5299ac70b7a96df8c5a094b10f71c570caecb9d` ; ressources `73bf9222b8ff232ac86852fe3a117f073f0afa8b`, `80287c468fb1f6a7641c4f4c3284a5a6974a5d48`.
- Test-source DPS étendu et corrigé : `4095ccdf9201aaa1647bd2686b6bf87542c4567c`, `dc3e07cd083e3412f6bb476c569b45e6d9752138`. Référence du chemin FR/EN sur la branche réelle, sans exécution.
- Ce travail ne change ni l'IA distante ni l'authentification Firebase, et ne promeut pas des données GM/DPS brutes. Vérifications de compilation et cycle de vie Android **toujours à faire lors de la release groupée**.

## Reprise suivante — correction fonctionnelle de l'import DPS qui s'annulait lui-même
- Anomalie trouvée en remontant le câblage réel `KnowledgeAssetDialog` → `GmDpsSourceReviewPanel` : `locked = busy || pending || vatBusy || dpsBusy`. Le parent passait `enabled = !locked` au panneau. Au démarrage, `dpsBusy` devient vrai, donc `enabled` devient faux, et le `LaunchedEffect(enabled, accountScope)` du panneau annule **son propre Job**. Le lecteur pouvait ainsi échouer sans restituer de compteurs.
- Correction : ne pas inclure le statut d'occupation de **l'inspecteur lui-même** dans son `enabled`. La sélection DPS utilise `!(busy || pending || vatBusy)` ; la sélection VAT utilise `!(busy || pending || dpsBusy)` ; tous les autres contrôles du dialogue restent verrouillés par `locked`. Les changements de permission/session ou la disparition du panneau peuvent toujours annuler l'analyse.
- Source `app/src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt` commit `bf7fbe9a36021bcbadf39cf8c740732e82590606` ; garde de régression source `GmDpsSourceReviewPanelLifecycleTest.kt` commit `fecb2814a775b1ab69a6239d98fe20f13fa9bf53`.
- **Tests unitaires, Compose, compilation et hardware toujours non exécutés**, comme prévu pour la campagne groupée de release.

## Reprise suivante — contrôle des modifications FlexFuel sur preuve préparée
- Une fois `FlexFuelOfflineBytePatch.prepare` terminé, `FlexFuelOfflinePatchReview.inspect` recalculait les offsets déclarés depuis les tableaux `Change.expected/replacement` appartenant encore à l'appelant. Ces tableaux sont mutables, tandis que `prepare` conserve déjà un instantané validé de leurs octets sous forme de `Preview.differences` et un SHA du résultat.
- Correction : déduire les octets réellement changés **uniquement** des copies hexadécimales `prepared.differences` issues du résultat préparé. La vérification indépendante `E39FlexFuelBinaryEvidence.compare` reste obligatoire, de même que l'appartenance de chaque modification à un seul des 7 champs.
- Source `FlexFuelOfflinePatchReview.kt` commit `58a5568955eb3d5332917b8e13c0bfae8dcffd5a`; garde de régression `FlexFuelOfflinePatchReviewTest.kt` `b3f62cb469407ec3921ed32dff9a7aef5ab2f79d`. Code uniquement : aucun ECU, compilation ou campagne de tests.
- Audit complémentaire #138 : `BluetoothObdManager.readJ2534OdometerObservation` exécute VIN avant/après, découverte de PID A6/D3 avec canal J2534 négocié et transmission des erreurs de réponse, sous session exclusive ; la vue Odomètre doit conserver ce chemin mais ne pas déduire un DID BCM/IPC de l'absence de réponse sur A6.

## Reprise du 16/12 après 14h — lecteur GM Global VAT et preuve GDS2
- Anomalie d'état constatée dans `VatSourceReviewPanel.kt` : une sélection de fichier VAT restait active sans liaison à la session ou au cycle de vie Android. Sa tâche pouvait continuer après navigation, changement d'utilisateur ou passage en arrière-plan, alors que le lecteur DPS voisin annule déjà ses lectures.
- Correctif Kotlin : `accountScope` reçu de `KnowledgeAssetDialog.uid` ; `DisposableEffect(lifecycle, accountScope)` annule le Job, efface le rapport local et remet à zéro le verrou parent au `ON_STOP/ON_DESTROY` et à la destruction du panneau ; retour du sélecteur ignoré hors `enabled`; `finally` ne libère le verrou que si la tâche reste propriétaire du `activeJob` courant.
- Commits source `df16e97c9a34467773e9a6cd6566e0ad29616bc5`, câblage parent `df9ffec86eac115e318678b5627f623a8cdbb702` ; test source créé `VatSourceReviewLifecycleTest.kt`, `994576d763b4b561a7131b41a5a68e32f62b3a8e`. Tests écrits, non exécutés.
- VAT et DPS restent **sources documentaires locales**, sans transmission de données brutes à l'IA et sans prouver que les alias `BCM/IPC/ECM Odometer` exposent un DID vérifié, ni que les labels GDS2 Fuel Composition exposent l'état actif FlexFuel sur E39.
- Aucune branche, merge, CI, compilation par commit, Firebase, programmation ECU ou publication.

## Complément — sélecteur Android VAT/DPS et retour après ON_STOP
- Contre-analyse du correctif VAT/DPS : le lanceur Android `OpenDocument` affiche une autre Activity et peut placer l'application CamaroDiag en `ON_STOP` **pendant une sélection valide**. Annuler les lectures actives en `ON_STOP` est correct, mais supprimer systématiquement `pending` ferait perdre toute sélection au retour du picker.
- Correction VAT : `clearReview(clearPicker = false)` en `ON_STOP` conserve le résultat attendu du picker, tout en annulant le Job et en effaçant le rapport ; `clearReview(clearPicker = true)` à la destruction/dépose de l'écran. Chaque demande capture `pickerAccount` et compare l'UID lors du callback avant toute inspection. Le retour est **toujours consommé**, même révoqué, pour éviter de laisser le dialogue verrouillé. Commits `cd016d5ea49323ad6cd00a647f7f447f3ae8dadb`, `d64a9023ff82de90ec5faa80e0edc04d413afab7`.
- Correction DPS analogue : `pickerPending` et `pickerAccount`, callback refusé après changement de session ; `ON_STOP` n'efface pas un picker légitime, tandis que `ON_DESTROY` et `onDispose` le révoquent. Commit `4923a5e572eea3ab5909b7f51326b6aa7008a9a0`.
- Tests source VAT `622465878e4903da6fce1c0edc9cbc679f96e6eb`, `8753123f0241eae82cb1932a3541361ee279b223` ; DPS `d8f6649f8bca016ba7c2b2fffb0175e3e351b833`. Les essais instrumentés du picker système/retour `ON_START` restent **à réaliser uniquement lors de la campagne groupée**.
- Aucune nouvelle capacité véhicule/DID/flash déduite des noms GDS2, VAT ou GM DPS.

## Vérification #138 — sauvegarde des observations kilométriques multi-VIN
- `MileageScreen` affiche le résultat projeté via `MileageAuditEngine.forSelectedVehicle(selectedVin, report)` ; le bouton Enregistrer reste accessible pour conserver une observation non concluante, même sans mesure exploitable. Ceci n'est pas en soi une attribution de kilométrage.
- Vérification du chemin réel `MainViewModel.saveCurrentSession` vers `MileageSessionEvidenceJson.encode(v.vin, report)` : `observedVin` et `vinStatus` sont conservés ; `usableKm` et `usableConfidence` sont obligatoirement `null` / `UNAVAILABLE` si le VIN observé ne correspond pas au VIN sélectionné. Les tableaux source conservent les valeurs brutes séparément. La synthèse sauvegardée utilise `forSelectedVehicle`.
- **Conclusion : pas de correctif risqué à ajouter sur l'export**. Les critères non satisfaits de #138 restent la lecture physique réellement reconnue et un ou plusieurs DID BCM/IPC physiquement corroborés ; ne pas inventer de valeur ni bloquer l'archivage des observations non concluantes.

## FlexFuel — attribution fiable des noms de champs candidats hors ligne
- `FlexFuelOfflinePatchReview` recevait un `Change.field` libre fourni par l'appelant. Même quand la position était bien contenue dans une fenêtre structurale de l'E39, un utilisateur pouvait appeler par exemple un changement de fréquence « activation », et le rapport aurait repris ce nom sans distinction.
- Correction : les `Report.changes` sont désormais **réétiquetés depuis le catalogue de fenêtres candidates** à partir de `difference.offset` et de la longueur d'octets issue de la préparation vérifiée. Le libellé porte obligatoirement `candidate:` (ex. `candidate:activation`, `candidate:frequency`) ; cela qualifie uniquement la fenêtre structurelle, **pas** la signification ni la possibilité d'activation effective FlexFuel.
- Commits `7199d8376e8467c7f6c2fc69d35c8a1b6eb6e915` et tests source `e2cbe7d28ac1cd63d1f03e4a16e21797281de3ea`. Vérification compilateur et tests groupés à la release, sans écriture ECU.

## Reprise du 16/12 après 17h — protection du contexte de compte VAT/DPS
- Relecture du journal : le rattachement `accountScope` côté Compose et au retour du picker évitait les résultats périmés en cas de recomposition, mais le modèle conserve un UID déjà capturé. Un changement d'identité Firebase **sans recomposition immédiate** pouvait laisser une lecture documentaire poursuivre la préparation et publier des résultats locaux sous un contexte obsolète.
- Correctif VAT : lecture seule de l'UID courant lors de l'admission du picker, vérification dans chaque garde d'inspection `VatStringTableReview.inspectPackage`, puis juste avant `report = inspected`. Divergence : `CancellationException` et effacement du rapport. Commits `6c7f581d6329a2fdd48f11bcaaf06fad452f78bf` puis correction de signature `suspend fun guardSession` `aee220296534012ded1b23facf799b49a11b113a`. Test source `b335343f07745858b08b422a55bfa5b3308148ee`.
- Correctif DPS : même revérification UID sur retour de picker, avant et pendant les lectures `ContentResolver`, puis avant `selectedEvidence = inspected`. Commit `1b4de43bb6b0743179a47838ab8bdb7fe743f1d0`. Test source `0f63bf9d3a9956771a13214ff27a0b2eeb75c4be`.
- Sans modification de Firebase, de sa configuration, des serveurs, de l'autorisation de licence ni des politiques de publication ; garde locale uniquement. Les données restent des agrégats GDS2/DPS/VAT, sans autorisation ECU.
- **Tests JUnit, build Android, interaction picker et essais ECU non exécutés**, selon la politique release groupée.

## Rectification prioritaire utilisateur — FlexFuel ciblé via OBD, PAS remplacement firmware
- Décision rappelée le 16/12 : CamaroDiag 2.1.2 doit fonctionner **comme une fonction de paramètres constructeur accessible par le connecteur OBD**, avec activation/désactivation FlexFuel et changement de paramètres ciblés sur E39/E39A compatibles. **Ne pas présenter la préparation d'un BIN et sa réinjection complète comme le développement demandé.**
- Architecture : identification physique VIN, ECU, OS/CAL/CVN et lien -> acquisition de la définition constructeur exacte du paramètre et de son service -> lecture valeur initiale, sauvegarde vérifiée -> consentement -> transaction ciblée qualifiée -> relecture indépendamment vérifiée, comparaison, restitution. Si le service OEM ne permet pas l'écriture ciblée, afficher clairement l'indisponibilité ; ne pas simuler un 0x2E, une commande GM ou un flash partiel sous le nom de « modification directe ».
- Source Kotlin de qualification non exécutable `diagnostic/.../FlexFuelObdParameterPlan.kt` créée commit `b88a27213eb2056b831325334262c9ebbad085e0` : pas de permission tirée de simples offsets BIN, états de preuve distincts, absence d'écriture. Test source créé `38aaf3fe0cbdc10fe382481d8c100029a20c72ba`, non exécuté.
- Documentation FR adaptée `docs/FLEXFUEL_LFX2012_READ_ONLY_FR.md` commit `c6e09dd27b11779a4d63e4a5b264a2a5eda3dd5e` ; clarification du catalogue des fenêtres binaires candidates `E39FlexFuelCandidateInventory.kt` commit `34bc854b6c29b8209507342c59a07c5037963fdb`.
- Reste bloquant : découvrir/valider la **vraie définition OEM de lecture/écriture ciblée** pour le calculateur et l'OS physiques, conditions de session/sécurité selon ECU, correspondance GDS2/HPT et confirmation par lecture. Aucune commande réelle écrite/activée, pas de test/build par commit, pas de Firebase.

## Reprise suivante — intégration réelle du statut FlexFuel ciblé OBD dans Android
- Priorité réaffirmée par le propriétaire : ne pas confondre analyse comparative de BIN et activation FlexFuel. Parcours opérateur attendu = parameterisation constructeur via prise OBD, **sans remplacer tout le firmware**.
- `FlexFuelObdParameterPlan` existait seulement dans le module `diagnostic`, sans retour visible. Nouveau `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt` affiche les étapes/prérequis manquants à partir du rapprochement VIN physique, de la famille candidate E39/E39A et de l'OS GM lu ; **aucun identifiant/service FlexFuel imaginaire, aucun bouton TX**. Commit `c7d9917828d6899261a435a70b5c515b934e36e1`.
- Câblage du panneau dans la véritable vue `FlexFuelIdentityAuditPanel` commit `261e416069350eb4fc408d8bff1d2cee4f26a0f0`; ressources Android EN `9fb0a8bd559e96c65901b609109c25112809ce02` et FR `f8e236a7542e0db2e3051fc0cc413c97d3345cfb`. Test source `32f484df5a1516e643ba2092a8cf4412533fc269`, non exécuté.
- Le code ne prétend pas disposer du service constructeur ; le simple nom E39/E39A ou un OS candidat ne constitue ni une habilitation ni une preuve de paramètre modifiable. Aucun reflashage firmware ajouté.

## Complément — qualification OS stricte et revue des anomalies UI 2.1.1
- `FlexFuelObdParameterPlan.assess` acceptait un `operatingSystemId` non vide tel que `UNKNOWN` ou un offset hexadécimal, ce qui aurait pu faire progresser artificiellement le statut de qualification du flux de paramètres ciblés. Restriction documentaire 2012 E39/E39A : format identifiant GM à 8 chiffres et différent de `00000000`. Commits `bafe937d0c4feb446ffc03ae96ac365c651208d5`, `96d0b4f9fb4bfda61326ee93432aaa82138c975a`, test-source `402bd7e057c3eac5b3255d02cf7816e57d5e723c`. Cette admissibilité syntaxique **ne constitue pas** une preuve de compatibilité physique ni un service d'écriture.
- Relecture source de l'écran `CamaroDiagApp.kt` sur **chore/unified-ci** : `DiagTab.CONTROL` figure dans `actionMenuSections` et dans le `when` de navigation ; `VehicleControlsScreen` reçoit le contrôle d'accès et les données de sonde BCM. Aucune commande actionneur non qualifiée n'a été activée pour résoudre artificiellement l'accès Pilotage #60. Le test visuel réel d'ouverture reste en attente de release.
- Console CAN #137 : `captureCanMonitor` contient déjà le suivi du refus `ATMA/?`, l'annulation/ESC et le retour du profil OBD ; aucun écrasement par l'ancien code de `main`. Test physique après release requis.
- Odomètre #138 : J2534 garde la découverte A6/D3 avec VIN avant/après, conservation des refus et inventaire incomplet distinct d'un PID non annoncé. Aucune valeur kilométrique ne doit être déclarée sans réponse physique.

## Recoupement documentaire externe HP Tuners — sélection de paramètres versus écriture réelle
- Documentation officielle HP Tuners consultée le 16/12/2026 : VCM Editor autorise la modification de paramètres individuels, puis documente `Flash > Write Vehicle > Write Calibration` dans le processus d'écriture. Ce **n'est pas la preuve** d'une transaction ECU ciblée sur un paramètre unique, bien que l'interface et l'interconnexion passent via la prise de diagnostic. Sources : `https://docs.hptuners.com/VCM_Editor/Reading%20_a_Vehicle/Writing_to_a_Vehicle/` ; `https://docs.hptuners.com/VCM_Editor/Introduction/Getting_Started/`.
- Conséquence pour la demande FlexFuel : distinguer « sélectionner seulement les réglages FlexFuel voulus » de « ne programmer effectivement que ces paramètres, sans secteur de calibration ni flash complet ». Le souhait utilisateur de **service de paramètre constructeur ciblé via OBD** reste prioritaire ; son existence pour E39/E39A et OS ciblés demeure **à établir**, jamais supposée à partir d'une capture d'écran HP Tuners/GDS2.
- Preuve dérivée archivée sans contenu OEM brut dans CamaroDiag-Knowledge. Ne pas déclencher de services `0x2E`, `0x3B` ou autres à partir d'une analogie de logiciel.

## Fondations de relecture FlexFuel ciblée OBD — comparaison sans fausse preuve de succès
- Nouvelle classe métier Kotlin `diagnostic/.../FlexFuelObdReadbackReview.kt` commit `55f520677060b2bb625312d25ee0aa5101fbb95b`. Compare, pour un **paramètre unique de taille bornée** (1..64 octets), la valeur originale, la valeur demandée et une relecture. Distingue absence de relecture, identité de session non corroborée, ancienne valeur conservée, valeur cible observée ou valeur inattendue.
- Les octets OEM ne sont pas conservés dans le résultat et les copies locales bornées sont effacées en `finally`. Une correspondance des octets cibles n'est **pas considérée comme preuve autonome de modification sur le bon calculateur**, et l'objet ne peut jamais autoriser d'écriture. Aucun SID/DID GM inventé, aucun OBD TX, aucun flash.
- Test source créé `diagnostic/.../FlexFuelObdReadbackReviewTest.kt`, commit `31177b47840e26473b805093604ab2ca519e0565`. **Non exécuté** avant campagne groupée 2.1.2.
- Étape suivante pour implémenter une opération physique : source OEM ou traces autorisées corroborant le vrai service de paramétrage FlexFuel de l'E39/E39A, et identités de même ECU/session attachées par le transport. Le calculateur physique ne doit jamais être modifié sur une hypothèse.

## Recoupement historique du 16/12 — réponse à « que manque-t-il pour modifier directement FlexFuel ? »
- Vérification du code réel de la branche `chore/unified-ci` et du corpus GitHub `CamaroDiag-Knowledge` : `UdsClient.writeDataByIdentifier` implémente déjà un service UDS **générique** 0x2E, uniquement pour des DID présents dans un `UdsAccessPolicy` attaché à l'identité ECU ; `MainViewModel.readGmlanIdentification` permet la lecture native VIN/OS sous conditions matérielles ; le relevé carburant LFX 2012 lit des PID OBD en mode lecture seule ; `FlexFuelObdParameterPlan`, son panneau Android et `FlexFuelObdReadbackReview` sont présents mais ne transportent aucune écriture FlexFuel.
- Retour sur **l'analyse comparative déjà faite le 13/12/2026** dans les conversations : une paire de calibrations Impala OS 12648907 dite activée/désactivée a été comparée, avec **propositions de trois transitions 00→01** aux positions BIN `0x48328`, `0x48329`, `0x29B3E`, plus quatre zones de contrôle/checksum. **Conserver cette analyse comme antécédent réel et ne pas redemander les mêmes BIN/comparaisons**. Limite de provenance : aucune preuve source Impala complète/paire de blobs précisément ancrée à cette comparaison n'a été retrouvée dans les rapports GitHub examinés ce jour ; ne pas présenter cette ancienne interprétation comme preuve OEM indépendante ou opcode de modification ECU.
- Distinction essentielle : `lfx-2012-calibration-vs-flexfuel-matrix-v1.json` compare **trois autres ECM Camaro** (A/B/C) et confirme les **15 octets candidats identiques** entre eux. Cela ne contredit pas une autre paire Impala activée/désactivée ; les deux jeux de preuves ne doivent pas être confondus.
- Rapports GDS2 VAT `gds2-vat-object-graph-2026-12-15-v1.json`, `gds2-vat-function-catalog-2026-12-15-v1.json`, et GM Global 2026.06.06 : étiquettes Fuel Composition / apprentissage / reset et navigation E39/E39A observées, mais aucun **contrat d'activation FlexFuel par paramètre** ni DID/valeur/write-session corroborés. Les XSD 01.02/09.00 sont des **grammaires**, SPAT 51 templates et les archives MEC-to-zero ne sont pas un XML instancié spécifique E39 FlexFuel.
- **Conclusion technique et demande minimale** : la seule preuve concrète encore absente pour décider d'une écriture ECU ciblée est la **définition E39/E39A + OS du service constructeur effectivement accepté** (identifiant de paramètre, adressage, taille/encodage, session/sécurité le cas échéant, relecture), ou une **trace licite et corrélée** d'un outil effectuant cette opération. Elle doit d'abord être recherchée dans les définitions OEM déjà disponibles, et non redemandée sous forme de BIN déjà comparés. Si le calculateur ne permet que `Write Calibration`, l'expliquer explicitement : le choix individuel des paramètres dans HP Tuners n'implique pas un write-DID individuel.
- Aucun test, aucune opération ECU, aucun merge/branche/Firebase au cours de cette vérification documentaire. Les implémentations sur branche restent **non compilées/non testées physiquement** avant campagne de release.

## Rectification utilisateur — fichiers Camaro 2012 LFX et paramètres FlexFuel (16/12, suite)
- L'utilisateur signale explicitement que **des fichiers Camaro 2012 LFX présentant différents paramètres FlexFuel** ont été fournis et analysés. La réponse précédente les a occultés en ramenant la comparaison à une paire d'Impala : **formulation erronée**. Ne plus répondre « il faut un couple de fichiers Camaro aux paramètres différents », ni attribuer toute étude FlexFuel activé/désactivé à l'Impala.
- Historique antérieur retrouvé : trois Camaro 2012 LFX/E39 sous **OS 12648907**, VIN terminés **9780**, **2525**, **0941**, avec les déclarations de l'utilisateur du 13/12 : réglages **FlexFuel Disabled / Virtual** pour ces trois relevés sur les champs ECM 201 et ECM 20220. Le cas Impala 5587 (Disabled/Virtual) et 5993 (Enabled/capteur physique) constitue une **autre comparaison** du même OS ; ne pas le présenter comme substitut des fichiers Camaro.
- Corpus GitHub **Camaro 2012** : `pending/analysis/firmware/chevrolet/camaro/2012/lfx-12648907-ecm-tcm-v1.json` inventorie trois ECM distincts `5feb09f82149`, `95cba02ae57b`, `ee1d6a7a5360`, et `lfx-2012-calibration-vs-flexfuel-matrix-v1.json` conclut qu'il y a **266 octets de différence dans les segments nommés** entre deux jeux (Speedo 13, EngineDiag 174, Engine 79), **mais égalité des quinze positions du catalogue candidat** entre les trois BINs répertoriés. Ne pas extrapoler cette égalité localisée à « aucun paramètre FlexFuel différent dans les fichiers fournis » : les autres zones et les fichiers hors trio doivent rester distincts.
- Les notes du 13/12 donnaient aussi comme propositions `0x48328`/ECM 201, `0x48329`/ECM 20220, `0x29B3E`/diagnostic (ECM 330) ; ces offsets sont des **positions de fichier**, non des commandes OBD. L'attribution sémantique et le vrai mécanisme d'écriture ciblée E39 restent à corroborer.
- Priorité : reprendre le comparatif **des valeurs de chaque paramètre réellement fourni**, notamment les zones Engine/EngineDiag, et rapprocher ces valeurs des définitions GDS2/DPS et du service ECU. Ne pas demander une seconde fois les mêmes fichiers ni refaire des comparaisons déjà établies. La liste exhaustive des fichiers/réglages fournis **n'est pas démontrée exhaustive par les trois BIN archivés** ; ne pas prétendre avoir prouvé l'absence d'autres variantes à partir d'eux.
- Cette rectification porte sur la provenance et le champ de comparaison : aucune modification ECU, aucune nouvelle preuve de DID FlexFuel, aucun build/test de release effectué.
