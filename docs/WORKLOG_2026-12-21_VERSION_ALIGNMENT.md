# CamaroDiag 2.1.2 — 21 décembre 2026 — alignement global des versions logicielles

## Règle produit

Tous les logiciels CamaroDiag livrés ou construits dans le dépôt portent le même numéro de version produit, actuellement **2.1.2** depuis `version.properties`. Cette règle inclut l'application Android, les outils Windows/.NET, les outils Linux natifs, le simulateur, le paquet backend et le firmware ESP32-S3. Les versions des dépendances tierces, des protocoles et des schémas de données ne sont pas des versions de logiciel CamaroDiag et restent indépendantes.

Aucune exception autonome `0.1.0` n'est conservée pour le firmware ou le simulateur.

## Éléments contrôlés

- `version.properties` : source centrale `VERSION_PREFIX=2.1`, `VERSION_PATCH=2`.
- Android : `app/build.gradle.kts` construit `versionName=2.1.2` et le code Android associé.
- .NET : `Directory.Build.props` lit la source centrale et impose `Version`, `AssemblyVersion`, `FileVersion` et `InformationalVersion`. Le projet Bridge ne conserve plus de valeur autonome.
- Windows : le script de packaging lit la version centrale ; Inno Setup refuse une version absente et reçoit `AppVersion` depuis le workflow.
- Linux natif : Makefile injecte la version centrale dans le binaire ; le script Debian reprend la même version et refuse une surcharge divergente.
- Firmware ESP32-S3 : l'identité de découverte PING et les clients hôtes sont alignés sur `2.1.2`.
- Backend Node/Firebase Functions : métadonnée de paquet `functions/package.json` alignée sur `2.1.2`. Aucun déploiement Firebase n'a été effectué.
- Simulateur OBD : version CMake du projet alignée sur `2.1.2`.

## Fichiers modifiés dans ce lot

- `connectors/docs/PROTOCOLE.md`
- `connectors/docs/user/flasher-prototype-esp32s3.md`
- `README.md`
- `connectors/firmware/esp32s3/src/discovery_session.h`
- `connectors/firmware/esp32s3/src/main.cpp`
- `connectors/host/windows-discovery/AsciiDiscovery.cs`
- `connectors/host/windows-discovery/BinaryDiscovery.cs`
- `pc-bridge/CamaroDiag.J2534Bridge/ConnectorBinaryDiscovery.cs`
- `pc-bridge/CamaroDiag.J2534Bridge/ConnectorDiscoverySelfTests.cs`
- `connectors/host/windows-discovery/SelfTests.cs`
- `connectors/host/linux-native/include/linux_release_catalog.hpp`
- `connectors/host/linux-native/src/connector_discovery.cpp` et `connectors/host/linux-native/tests/test_connector_discovery.cpp`
- `connectors/host/android/src/main/java/com/camarodiag/connectors/BinaryDiscovery.kt` et son test
- `communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorDiscovery.kt`, `CamaroDiagConnectorBinaryDiscovery.kt` et leurs tests
- `connectors/firmware/esp32s3/native-tests/discovery_session_test.cpp`
- `functions/package.json`
- `tools/obd-simulator/CMakeLists.txt` (version lue dynamiquement depuis `version.properties`)
- `tools/verify-product-version.mjs` et `.github/workflows/pr-unit-tests.yml` (contrôle de cohérence ajouté à la CI)
- Sélecteurs de firmware Android, Windows et Linux : ils n'acceptent désormais que l'asset officiel du tag correspondant exactement à la version du logiciel hôte ; les anciens noms/tags prototype ne sont plus proposés comme mise à jour courante. L'application utilise `BuildConfig.VERSION_NAME`, le bridge `InstalledVersion` et Linux `CAMARODIAG_VERSION`.

## Commits

- Alignement des documents de protocole, de la découverte firmware et des clients Windows sur `2.1.2`.
- `dc43b5014eeb97c81dce2ea1cefddd2ff588d25b` — nom de l'image firmware historique aligné.
- `60eb592d70a091489c7e9f57ede3b3b412d29e4a` — version du paquet backend alignée.
- `d7871d9839b9ad31f7169355d4c36a6e597e691c` — version CMake du simulateur alignée.
- `964008cec95cdb0f242c8c60fc795c82d273a72e` — simulateur désormais lié dynamiquement à la source centrale.
- `39f94a3690b2704f485919cebcb85a0f142a1fbb` — contrôle automatisé de cohérence créé.
- `33705d725411e838c429ea074b6a398d4720ae4b` — contrôle ajouté au workflow de validation PR.
- `c6e827188f1e84f9232250d30f3704563fefd7ed`, `7e1103a953ce2dd031f0da98474b31be975fc268` — Android limite la sélection de firmware au tag exact de la version de l'application ; tests ajustés.
- `f06c0af1dfd907850d2afc37bb9149dd993d8605`, `73a0bd7feb8167a3601c84645ffd82d408b180bb`, `9e91b1c0a02f23045f0914c66e58fb78d24e3a88` — Windows limite la sélection au tag et à l'asset de la version installée ; fixtures mises à jour.
- `9238b9f32966affb4e7391f3d474fb7d91eb76ba`, `ee5151fcc013de5878b99f806965550142baaa2a` — Linux limite la sélection au tag exact compilé depuis la source centrale ; tests ajustés.
- `1616403864a69b5a9194c09f7e3cfe68dbbdee87` — contrôle de cohérence étendu aux sélecteurs et tests de mise à jour firmware.
- `d0247ddb9df21d4a1933271adfa84348805830a9`, `eac2e8e9ab7e67cf2f07c17e6ef0e16d298496fe` — imports explicites de la version Android générée.
- `9b57d20e9ed7362fac3ef12662f2ec42b00d24af` — retrait de l'ancien nom d'asset du catalogue Linux.
- `df7faa996958d00dd65afcb13b5c54bbe4008b35` — contrôle de version corrigé pour ne tester l'identité PONG que dans les fichiers qui la portent.
- `d28d9a36acf955e93e60249466418ca7c820f922`, `ba9c4393842c13b4a9aec6a392bad9afe1174b3a` — découverte Linux et fixture native alignées.
- `08700fb1e68ef786e7e9306e11f73d813df27480`, `a87b155fabeb515f103e01cec43ecd2a4abedb9d`, `2aab2736fdb21ae9751d2a45decbac57d9318128` — clients de découverte Android alignés.
- `6ad3895e9d47b8e4d7a4473cc024459d33063874`, `3261671d226da3c21ca2a4e6baef8d152f814180`, `e689c264ee00e3e3fe5aedb7f5f7fac89dd40fc6`, `35fa5532aff5061d1766a1caf357a4775f6893e6` — tests firmware et Android alignés.

## Vérification et limites

- Relecture statique des fichiers modifiés et de la source centrale effectuée.
- Les chaînes d'identité firmware et les réponses attendues des clients Windows concordent sur `2.1.2`.
- Les workflows release et PR n'ont pas été lancés manuellement ; aucune compilation, aucun test unitaire, aucun test firmware, aucune installation de paquet et aucun essai physique n'ont été exécutés dans ce lot.
- Aucun déploiement Firebase, merge, tag ou release n'a été effectué.
- Un contrôle automatisé compare la version du paquet backend et toutes les identités de découverte firmware/clients/fixtures à la version centrale ; il est intégré au workflow PR.
- Les mises à jour firmware ne peuvent plus installer une version différente de celle de l'application/bridge hôte. Les anciens firmwares restent historiques, mais ne sont pas sélectionnés comme mise à jour de la version courante.
- Les sélecteurs refusent aussi une publication future ou antérieure : pas de mise à jour firmware en décalage avec l'application actuellement installée.
- L'alignement des versions est donc **corrigé dans les sources**, mais reste à confirmer par la campagne groupée de validation.

## Suite

Poursuivre l'inventaire statique des métadonnées et noms d'artefacts restants, puis lancer la validation groupée unique de la 2.1.2 une fois le chantier logiciel complet.

## Revue complémentaire — consentement FlexFuel / opérations physiques

- Relecture de `CalibrationViewModel.kt` : `readFlexFuelIdentification()`, `readCalibrationIdentification()` et `readFlexFuelVatCandidates()` sont des lectures physiques/diagnostiques. Elles vérifient le profil véhicule, le VIN, l'ECM répondant, le mode physique et le compte/licence ; elles ne passent pas par `EcuWriteConsentFlow` et n'affichent donc pas de demande de consentement artificielle avant lecture.
- `EcuWriteConsentFlow.kt` limite explicitement le parcours avertissement + YES aux écritures ECU et commandes mutatrices. Les autres écrans de mutation (effacement DTC, EVAP, trames brutes/DoIP concernées) utilisent ce parcours.
- La transaction FlexFuel ciblée n'a toujours aucun profil E39/E39A qualifié activé : `qualifiedEditorNumbers` reste vide et le plan E39 OS 12648907 retourne l'absence de profil de programmation calibré. Aucun identifiant ou DID de production n'a été ajouté.
- Durcissement de la future transaction : le paramètre booléen `explicitlyConfirmed` a été remplacé par `EcuWriteConsentFlow.Approval?`. L'écriture exige maintenant un objet d'approbation issu du parcours de consentement et réévalue le contexte juste avant l'émission. Les fixtures synthétiques utilisent l'approbation du flux ; l'absence d'approbation est refusée avant toute requête.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransaction.kt`, `diagnostic/src/test/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransactionTest.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/EcuWriteConsentFlow.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `53c54429c9f365915222a351ab118d8d0c8ca48b`, `43da6472d4bfc51ad33b513ae07ef6decc376840`, `840e4993c52239415536cdba49e652f733383cff`, `1201d737f6c11bf2c3875de7bdc6cbcf25addd9a`.
- Revue statique seulement : aucune campagne de tests, compilation, lecture sur véhicule ni écriture ECU exécutée.


## Complément — firmware inclus dans la version produit unique

La règle « tous les logiciels CamaroDiag portent la même version » inclut bien le firmware ESP32-S3. L'exception de version autonome n'est pas conservée.

- Création de `connectors/firmware/esp32s3/src/cd_product_version.h` : le PONG de découverte et l'identité de build utilisent `CD_RELEASE_VERSION`.
- Création de `connectors/firmware/esp32s3/scripts/generate_product_version.py` et ajout de l'`extra_scripts` PlatformIO : chaque build local génère `cd_release_version.generated.h` depuis le `version.properties` racine.
- Le fallback hôte contrôlé de `cd_product_version.h` est `2.1.2`, surveillé par `tools/verify-product-version.mjs`.
- Les tests natifs firmware vérifient désormais la chaîne construite avec `CD_RELEASE_VERSION`, plutôt qu'une chaîne dupliquée.
- Le workflow release vérifie dans les deux images binaires la présence de `CamaroDiag release $VERSION` ET de `PONG CamaroDiagConnectors $VERSION`.
- Les noms d'artefacts firmware et les champs `FIRMWARE_VERSION` des manifestes de banc et des bundles première installation sont construits depuis la version release ; aucun artefact courant n'est encore étiqueté `0.1.0`.
- Les anciens noms de fichiers `0.1.0` restent uniquement dans des tests négatifs qui vérifient le rejet d'anciens assets ; ils ne sont plus proposés par les sélecteurs courants.
- Le contrôle automatisé couvre maintenant le header firmware, le générateur PlatformIO et les métadonnées/noms d'artefacts de release.

Fichiers concernés : `connectors/firmware/esp32s3/src/cd_product_version.h`, `scripts/generate_product_version.py`, `platformio.ini`, `src/main.cpp`, `src/discovery_session.h`, `native-tests/discovery_session_test.cpp`, `.github/workflows/release-apk.yml`, `tools/verify-product-version.mjs`, et les tests de rejet d'anciens assets.

Commits : `f95ff367ca3009d48866a88805c7cda821076af2`, `b7da26266c4f647718150571394eaf913d353027`, `dafffb9e0f8c78e5dfc5d0c1f05acda2947f5946`, `5fb24b3f1bda97df39b5ce385123bd52e1949060`, `9b982879d4a4354c35d1d41c5e268368d9005dc6`, `556acbb008fcd8e86e66cb172e2e7af8eaa02b10`, `2a38c6566e1427d23b8ad456a9e5f9d7ade463cc`, `41421a737b957bcdebf4b7544c7ecfb0ccc08976`, `f8a9d1fce08febff9b3b63ae9f9cb28e8c7d5497`, `fef63cc2eccc5473ec5fac1dc9ecf99c6dd1d7a5`, `b7d4c40c170c06c47af403ea08353811f76c3f29`, `5593b5252b920f39e2976f578526f436d4afba0b`, `024fa46e9f905f1b2c056e3ff38e9dc5946ef9f7`, `a3b235a1d3d66a05370fb16acafa8f2df48d6074`.

Aucun build PlatformIO, test natif, compilation firmware ou release n'a été exécuté dans cette revue statique.


## FlexFuel — revue de l'écran et des preuves LFX

- L'onglet FlexFuel affiche explicitement l'état **indéterminé / non qualifié** ; le panneau détaillé E39/LFX n'est rendu que pour le profil 2012 LFX.
- Les lectures Mode 01 (PID 0x52, type carburant, trims et contexte moteur) sont des observations de diagnostic ; `flexFuelCalibratedOrSensorVerified` reste toujours faux. Le panneau historique précise que la valeur d'éthanol ou le type carburant ne prouvent pas l'activation d'une calibration.
- Le lecteur des candidats VAT reste borné au VIN/ECM/OSID corroborés et indique que 20A3/4D04, DID C0 et les fenêtres mémoire sont des observations, pas des sémantiques de paramètre ni une autorisation d'écriture.
- Le catalogue matériel LFX 2012–2015 présente DSX Tuning et les références GM 13577429 / Continental SE1004S comme pistes à confirmer ; le texte avertit explicitement que l'équivalence de pièce ne valide ni le montage sur ce véhicule ni l'activation logicielle.
- L'écran ne déclenche pas de consentement avant lecture. Les confirmations restent réservées aux actions mutatrices.
- Issue #52 reste ouverte conformément à ses critères : pas de profil E39/E39A de programmation qualifié, pas d'activation/désactivation ECU vérifiée, pas de recette physique. Ne pas déclarer FlexFuel complet ni publier 2.1.2 avant clôture des critères logiciels et campagne groupée.


## Revue des régressions de recette #137 Console CAN et #138 Odomètre

### #137 — Console CAN / refus ATMA
- La disponibilité OBD standard, les profils d'émission CAN qualifiés et les profils de capture passive sont séparés dans `CanConsoleViewModel` et `BluetoothObdManager`.
- La capture refuse les profils non admis, vérifie le protocole réellement négocié avant ATMA/STM, garde la session exclusive, borne l'admission à 5 s et les commandes de restauration/ESC, et conserve la preuve RX brute séparée du journal système.
- Un refus explicite `?` est détecté même sans prompt ; le flux est interrompu, puis la configuration OBD d'origine est restaurée et vérifiée. Si la restauration échoue, l'ancien transport est déconnecté au lieu d'être réutilisé.
- L'UI garde les contrôles de sélection et la navigation vers l'adaptateur après refus ; l'inspection de connexion réutilise uniquement le journal de négociation existant, sans envoyer une nouvelle commande.
- Tests existants relus : `ElmResponseCompletionTest` (refus fragmenté sans prompt, startup interrompu, délai borné), `ElmObdSessionProfileTest` (refus, profils, restauration), `CanConsolePrimaryActionsTest` (contrôles et récupération UI).
- Limite : les tests d'intégration transport avec adaptateur physique restent à faire ; pas de recette ELM327 réelle exécutée dans cette session.

### #138 — Odomètre
- L'entrée de l'onglet déclenche une seule lecture standard en lecture seule quand le canal est admis ; les droits/licences tardifs et les états occupés sont réévalués, sans relancer automatiquement une exploration DID propriétaire.
- Mode 01 PID A6 n'est décodé que s'il est annoncé, que la réponse est complète et attribuée à un répondant ayant corroboré le VIN avant/après. PID D3 reste une observation brute sans conversion kilométrique faute de définition GM vérifiée.
- BCM/IPC restent explicitement « non lus » tant qu'un profil adresse/DID propre au VIN n'est pas validé. Les routes de référence ne deviennent pas des mesures et les limites SW-CAN n'empêchent pas les lectures HS-CAN disponibles.
- Les états affichés distinguent inventaire incomplet, PID non annoncé, absence de réponse, réponse mal formée, VIN non vérifié, répondant différent et valeurs contradictoires. Aucune valeur zéro de remplacement n'est produite.
- Tests existants relus : `MileageAuditScreenContractTest`, `MileageRecoveryWiringTest`, `MileagePilotageAdmissionTest`, `MileageAuditEngineTest`.
- Limite : aucune mesure kilométrique physique n'a été acquise dans cette session ; si le calculateur ne publie pas A6 et qu'aucun DID BCM/IPC n'est qualifié, l'écran doit rester sans kilométrage certifié.

Les issues #137 et #138 restent ouvertes pour la recette physique et les preuves correspondantes. Aucune issue n'a été fermée sur la seule base de la revue statique.


## Analyse binaire indépendante — corpus 2012 LFX / E39 / OSID 12648907

Archive analysée : `CamaroDiag_E39_12648907_FlexFuel_originaux_2026-12-17.zip`.

Contrôle direct des octets de l'archive :
- Image de référence : 3 145 728 octets, SHA-256 `ea44da6299bd981df99e0664f6f72c0a3245c740c0b6f66d9c1373d0e915f854`.
- Les neuf variantes BIN ont toutes 3 145 728 octets ; SHA-256 identique au manifeste JSON de l'archive.
- Recalcul des offsets différents octet par octet par rapport à la référence : les neuf listes correspondent exactement au manifeste source (201 : 5 offsets ; 20220 : 5 ; 3146 : 6 ; 3147 : 7 ; 3148 : 7 ; 330 : 5 ; 100 Hz : 6 ; 110 Hz : 6 ; with Flex Fuel : 11).
- Les deux fichiers HPT de l'archive ont également été re-hachés : 3148 = 1 331 144 octets / SHA-256 `c462a8d17b9486b8e35b5bac9733b2489cf09065e9dd979655a8d02b52b6c3b4` ; 330 = 1 331 112 octets / SHA-256 `43e7335d3f1208e937506bb69b17d48f00bdafcf275486804e08801e29799198`. Les valeurs correspondent au manifeste source.
- Les libellés de fichiers BIN/HPT sont conservés dans le catalogue avec le VIN remplacé par `[VIN]` ; aucun VIN n'est copié dans le catalogue.
- Le libellé `T43` de la paire Library 2 Mio reste classé non déterminé ECM/TCM : ses octets ne font pas partie de cette archive et n'ont pas été analysés.

Correction de qualité de preuve :
- Le premier modèle de manifeste avait des champs de somme de contrôle initialisés à zéro par défaut, puis un test affirmait qu'ils étaient équilibrés. Ce test était tautologique et ne prouvait aucun checksum.
- Ces champs et cette affirmation ont été supprimés. Le manifeste indique maintenant explicitement `CHECKSUM_VALIDATION = NOT_COMPUTED`.
- Les tests vérifient les SHA-256 des BIN/HPT, le nombre de variantes, les offsets connus et l'absence de VIN dans les libellés.
- Cela ne prouve pas l'algorithme de checksum GM/OS, l'ordre de programmation, le DID/service de transport, ni la possibilité d'écrire ces zones dans le calculateur.

Fichiers modifiés : `E39FlexFuelCorpusManifest.kt`, `E39FlexFuelCorpusManifestTest.kt`.
Commits : `ce983b223900b3f9de1ffc3178512777e0f91573`, `4c1d65830f547339897525893767c39707cef7d4`, `887f06b404519d737d3f1cacaf9c88f645cc4747`, `cb3bac93d29eaee7094382a483e0237894ab1b9b`, `5e79a250cad068af468e26f4e65ab7dd7f294ba5`.

Validation : comparaison Python directe sur les fichiers extraits de l'archive effectuée ; tests Kotlin, compilation Android et campagne fonctionnelle release non exécutés.


### Vérificateur reproductible du corpus

Ajout de `tools/verify-e39-flexfuel-corpus.py` :
- vérifie OSID, nombre attendu de BIN/HPT, tailles, SHA-256 et unicité des noms ;
- compare les octets de chaque BIN à la référence et recalcule la liste exacte des offsets différents ;
- ne journalise ni n'affiche de VIN ;
- indique explicitement que l'algorithme de checksum n'est pas calculé.

Exécution locale sur l'archive du projet :
`python tools/verify-e39-flexfuel-corpus.py CamaroDiag_E39_12648907_FlexFuel_originaux_2026-12-17.zip`

Résultat réel : `OK: OSID 12648907; 10 full-size BINs; 2 HPTs; SHA-256 and BIN byte offsets verified.`
Le script a été exécuté depuis une copie locale du même contenu source sur l'archive réelle. Les tests Android/Gradle et la campagne release restent non exécutés.

Commit : `4cc78a3412522bd9a686b478619aafd7e33f41f8`.


## Correction FlexFuel — transmission du consentement explicite (21/12/2026)

- Reprise ciblée à partir du journal FlexFuel du 20/12 : les lectures restent libres de consentement ; la transaction physique d'écriture exige l'objet `EcuWriteConsentFlow.Approval` obtenu après avertissement puis confirmation séparée.
- Défaut de compilation identifié dans `BluetoothObdManager.executeQualifiedFlexFuelParameter` : l'appel à `FlexFuelObdParameterTransaction.execute` transmettait le booléen historique `true` au lieu de l'objet `approval`, alors que la signature actuelle de la transaction exige `Approval?`.
- Correction limitée : transmission de l'objet `approval` reçu par la fonction, sans assouplir les contrôles de session, d'identité, de véhicule arrêté, de sauvegarde, de relecture ni le verrou de consentement juste avant TX.
- Commit : `455a2a95a10528145c8a167727cbc371d5ff07ab`.
- Contrôle : la ligne d'appel a été corrigée sur la branche. Aucun test Kotlin, build, CI ou essai physique n'a été exécuté ; la validation reste groupée sur le SHA final. Aucun DID/profil OEM n'a été ajouté, aucune écriture ECU activée, aucun merge/release/Firebase.


## Correction FlexFuel — attribution commune de l'identité ECU et de l'OS (21/12/2026)

- Revue ciblée du panneau de statut de programmation, sans reprendre les audits du corpus : le nom de famille E39/E39A provenait de la capture Mode 09 primaire, tandis que l'OSID pouvait provenir d'une réponse GMLAN d'un autre répondant CAN ayant le même VIN.
- Ce rapprochement n'était pas suffisamment strict pour un écran de précontrôle ECU. Le panneau exige maintenant que la capture Mode 09 et l'identité GMLAN soient attribuées au même VIN **et au même identifiant de répondant CAN** avant d'utiliser l'OSID dans l'évaluation.
- Ajout d'une garde source dans `FlexFuelObdParameterStatusPanelTest` contre le mélange des répondants. Les fonctions d'écriture restent désactivées ; aucun profil OEM n'est créé.
- Commits : `c901c8d7a46b2aef8907dc93aeb0e9e16b5e5a44` (correction), `8e3cd69b6f4cd487358c92d25323eeac581b208a` (garde de régression).
- Validation : relecture du code et du test source uniquement. Tests Kotlin/Gradle, build et CI non exécutés ; pas de recette physique. Aucun merge/release/Firebase.


## FlexFuel — conservation des identifiants CAN physiques dans le rapport de lecture (21/12/2026)

- Défaut constaté : le modèle de rapport exposait déjà `requestCanId` et `responseCanId`, mais l'acquisition GMLAN ne les renseignait jamais. Les rapports issus d'une vraie session perdaient donc la corrélation avec le couple CAN utilisé, alors que cette information est disponible pour le transport ISO-TP.
- Ajout de métadonnées d'endpoint optionnelles au contrat `UdsPayloadTransport` (valeurs nulles par défaut pour les fournisseurs qui ne peuvent pas les exposer). Le transport ISO-TP CAN normal renseigne les identifiants de requête/réponse et le format standard/étendu.
- `UdsClient` expose ces métadonnées en interne ; `GmlanFlexFuelCandidateRead.acquire` les copie dans chaque rapport, y compris les rapports incomplets/arrêtés. Aucun identifiant n'est deviné pour les transports STPX ou non-CAN.
- Test de régression : le transport de test annonce 0x7E0/0x7E8 et le rapport d'acquisition doit conserver ces deux valeurs. Le test vérifie la métadonnée issue de l'acquisition, pas seulement la construction manuelle d'un rapport.
- Fichiers : `ReadOnlyUdsDiagnostics.kt`, `UdsClient.kt`, `GmlanFlexFuelCandidateRead.kt`, `GmlanFlexFuelCandidateReadTest.kt`.
- Commits : `32407e29bd9067606060d04d9a697763bea1e5fb`, `dd2af092ef0058631522603b79cd434cd5377f53`, `79db744d06c39b864a94de5b2abf08b7513f332d`, `b1b6c2c447133648422690c86bd6c063940e9859`.
- Validation : relecture des modifications et cohérence des signatures/constructeurs uniquement ; aucun test Gradle/Kotlin, build, CI ni essai véhicule exécuté. Le format CAN étendu reste explicitement nullable dans le rapport actuel ; aucun DID/service d'écriture n'a été ajouté. Aucun merge, release ou accès Firebase.

- Complément dans le même lot : le rapport conserve également le format d'identifiant CAN standard/étendu (`extendedCanId`), nullable pour les transports qui ne peuvent pas l'indiquer ; le test d'acquisition vérifie le format standard.
- Commits complémentaires : `d1dcddfebe692a898fe2428b7caa5b63597d3802`, `ce69536977d8a3b2f9204542df98a4b41760a582`.


## FlexFuel — restitution UI de la route physique et des fenêtres mémoire (21/12/2026)

- Correction de l'affichage : les identifiants CAN physiques étaient masqués si `protocolNumber` était absent, alors que le couple requête/réponse est une preuve exploitable en soi. L'interface affiche maintenant le couple dès qu'il est connu, avec largeur adaptée au format CAN standard/étendu et le numéro de protocole seulement lorsqu'il existe.
- Les sept observations mémoire GM affichent désormais l'adresse et la largeur effectivement interrogées, en plus du numéro d'éditeur, de la valeur brute/NRC et des octets TX/RX. Cela évite de laisser l'utilisateur rapprocher les valeurs à partir du seul numéro HPT.
- Aucun sens fonctionnel, unité, DID d'écriture ou profil de programmation n'est déduit de ces adresses. L'écran continue d'indiquer explicitement que les paramètres/unités restent à confirmer et qu'aucune écriture n'est effectuée.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`.
- Commit : `e48771e136799c5628cb1e8efd903b88d4444327`.
- Validation : revue statique du rendu et des champs du modèle ; aucun test Compose/Gradle ni build exécuté.


## FlexFuel — couverture du format CAN étendu (21/12/2026)

- Le test d'acquisition couvre maintenant aussi un endpoint CAN étendu (29 bits) et vérifie que les deux identifiants sont conservés sans réduction à 11 bits et sans inventer de numéro de protocole.
- Le transport de test est paramétrable en identifiants et format ; le test vérifie les valeurs dans le rapport produit par `acquire`.
- Fichier : `diagnostic/src/test/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateReadTest.kt`.
- Commit : `b03151ad59f7b6b9ff50b67a12a229b3abb48499`.
- Validation : revue statique seulement ; tests non exécutés.


## Correction — association stricte CAL ID / CVN des définitions de calibration

- Défaut corrigé dans `CalibrationTableCodec.validateMetadataForImage` : lorsqu'un CAL ID attendu était absent, la validation pouvait accepter implicitement un CVN simplement parce que ce CVN apparaissait dans une autre réponse Mode 09, sans prouver son association au CAL ID demandé.
- La validation distingue désormais explicitement : CAL ID absent et CVN absent ; CAL ID absent mais CVN présent sous une autre entrée ; CAL ID présent mais CVN non associé ; paire CAL ID/CVN correctement associée.
- La recherche de correspondance accepte une paire valide même si elle apparaît après des enregistrements Mode 09 sans rapport, sans se limiter au premier index du CAL ID.
- Tests de régression ajoutés : CVN présent mais lié à un autre CAL ID (refus), et paire correcte après un enregistrement étranger (acceptation).
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationTableCodec.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt`.
- Commits : `6b9e86914194d6e08d1bf36732b7bfa077a23025`, `158fbc8279d7d7ff92aaaeb504d34104e22c9bd7`.
- Vérification : revue statique du diff uniquement ; tests unitaires/build non lancés. Aucun accès ECU, écriture, merge ou release.


## Sécurité d'édition — chevauchement table / axes

- `CalibrationTableCodec.applyEdits` refusait déjà les offsets hors image, mais autorisait l'édition d'une table dont les octets recouvraient sa propre définition d'axe X ou Y. Une telle modification pouvait altérer silencieusement les valeurs d'axe en même temps que les cellules.
- L'édition est maintenant refusée avant la copie/modification du binaire si la plage de la table intersecte la plage de l'un de ses axes. Le décodage et l'inspection restent possibles ; seule l'opération destructive sur cette définition ambiguë est bloquée.
- Test de régression ajouté : chevauchement détecté, opération refusée et binaire source inchangé.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationTableCodec.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt`.
- Commits : `7c68221adb32a913115fd33fc002fd2f9f7e9293`, `d6c2896a9654c22603cc1973fb42043215c384a8`.
- Vérification : revue statique uniquement ; tests unitaires/build non lancés. Aucun accès ECU, écriture, merge ou release.

## Sécurité d'édition — protection de l'ensemble du catalogue de calibration (22/12/2026)

- Défaut supplémentaire identifié : le contrôle précédent protégeait les axes X/Y de la table éditée, mais pas les plages des autres tables ni leurs axes. Une édition isolée pouvait donc écraser silencieusement une autre définition du même catalogue.
- CalibrationTableCodec.applyEdits accepte maintenant le catalogue complet des définitions (paramètre optionnel conservant la compatibilité des appels existants). Avant toute copie/modification, il vérifie que la définition ciblée est exactement celle du catalogue, valide les bornes de chaque définition et refuse tout chevauchement de la plage éditée avec une autre table ou un axe du catalogue.
- Les définitions qui se chevauchent restent inspectables/décodables ; le refus ne concerne que l'édition destructive. Le binaire original reste intact en cas de refus.
- Tests ajoutés pour le chevauchement avec une autre table et avec l'axe d'une autre définition.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationTableCodec.kt, app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt.
- Commits : ccb1d6abd9df278ebe5dc1100750055d3b2675be, 58352041b42e4c507127b2f5127787c96a463b44, 5c81e488b35dbae69d1d79882e76955007a8adb8.
- Revue des appels existants : les appels historiques à trois arguments restent compatibles grâce au paramètre catalogue optionnel ; le parcours d'édition UI existant continue de passer par le codec.
- Validation : inspection statique et contrôle des appels uniquement. Tests Kotlin/Gradle et compilation non exécutés ; pas d'édition de BIN ni d'accès ECU. Aucune écriture ECU, aucun merge/release/Firebase.
## Lots complémentaires — intégration du catalogue et validation Intel HEX (22/12/2026)

- Lot 2 : le parcours réel d'enregistrement d'une table dans CalibrationViewModel transmettait encore l'ancienne signature à trois arguments. Le catalogue complet courant est désormais transmis à applyEdits ; la protection des autres tables/axes est donc activée dans le parcours UI réel, pas seulement disponible dans le codec.
- Fichier : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt. Commit : b127664fe8961fe14bc1f12af43b8c51fa478591.
- Lot 3 : durcissement de l'inspection Intel HEX. Les enregistrements d'adresse segment étendue (02) et d'adresse linéaire étendue (04) doivent maintenant avoir un champ adresse égal à zéro, conformément au format ; un enregistrement avec adresse non nulle est rejeté au lieu d'être accepté comme valide.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt et app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt. Commits : 4a180b8cdd0b9814e8ee0733e844328a51446a41 et 1a50a44f6cc2de70309e3d95390608d8f57798ad.
- Revue statique : les deux chemins de contrôle (catalogue complet et champ adresse HEX) sont reliés au code de production et couverts par tests ciblés. Aucune exécution Gradle/compilation dans ce lot.
## Lot 4 — cohérence des compteurs Motorola S-record (22/12/2026)

- L'inspecteur acceptait les enregistrements S5/S6 sans vérifier qu'ils déclaraient le nombre réel d'enregistrements de données, et pouvait accepter des données ajoutées après ce compteur.
- Ajout du comptage des enregistrements de données S1/S2/S3, validation de l'unicité et de la valeur déclarée par S5/S6, refus d'un enregistrement de comptage avec données, et refus de données après S5/S6.
- Les fichiers S-record sans enregistrement de comptage restent acceptés : ce champ est facultatif dans le format.
- Tests ajoutés : compteur exact, compteur erroné et données après compteur.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt ; app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Commits : ad3dc129b1c8a0b84fd5889767fa5fc78fe9dd16 ; 9f7e8e6902e3307227e01f59fc2f61f67920abd3.
- Validation statique uniquement ; tests et compilation non exécutés.
## Lot 5 — validation des adresses de départ Intel HEX (22/12/2026)

- Même famille de défaut sur les enregistrements Intel HEX 03/05 : leur longueur était vérifiée, mais le champ adresse de l'enregistrement n'était pas contrôlé.
- L'inspecteur exige désormais un champ adresse nul pour les enregistrements de départ segmentés/linéaires, en plus de la longueur de données attendue. Test de régression ajouté avec checksum valide et champ adresse non nul.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt ; app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Commits : 90e8bf43ce9db76a026319f4253029ee5f67570a ; 8cf605013cf86c191f828d35f09cc2e81cc1cd97.
- Contrôle statique uniquement ; tests et compilation non exécutés.
## Lot 6 — cohérence des types Motorola S-record (22/12/2026)

- L'inspection S-record vérifiait les checksums, bornes, compteurs S5/S6 et terminaison présente, mais ne reliait pas le type des enregistrements de données au type de terminaison.
- L'inspecteur impose désormais un seul type de données (S1, S2 ou S3) dans un même fichier et la terminaison correspondante (S9, S8 ou S7). Les mélanges de largeurs d'adresses et terminaisons incompatibles sont rejetés.
- Tests de régression ajoutés : S1 terminé par S8, et mélange S1/S2 avec checksums valides.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt ; app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Commits : 551d31b5f2c8dc2229724d7fd0c8064c7b3b2254 ; faefa7f3d78aa48539e3e4fd1dc78f610e397e72.
## Lot 7 — durcissement des copies temporaires FlexFuel hors ligne (22/12/2026)

- Revue de FlexFuelOfflineBytePatch : prepare() créait des copies privées des octets attendus et de remplacement pour se protéger des mutations concurrentes, mais ne les effaçait pas après validation/application.
- Encapsulation de l'ensemble du parcours après création des snapshots dans un finally qui remet à zéro chaque buffer temporaire, en succès comme en échec. Les buffers appartenant à l'appelant restent inchangés ; le résultat Preview conserve uniquement le binaire de sortie explicitement destiné à l'inspection hors ligne.
- Test renforcé pour vérifier que les buffers originaux fournis par l'appelant ne sont pas altérés et que l'aperçu indépendant reste exploitable après préparation.
- Fichiers : communication/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelOfflineBytePatch.kt ; communication/src/test/java/com/camarodiag/gen5/data/obd/FlexFuelOfflineBytePatchTest.kt.
- Commits : 80831405857aa6d80a668fc0ab4b6a0e544d01b9 ; 2d902b9225a8b2e3805afa77549d50981ba11d8b.

## Lots 8 et 9 — durcissement S-record et nettoyage des copies de calibration (22/12/2026)

- Lot 8 : l'inspecteur Motorola S-record acceptait des octets de données dans un enregistrement de terminaison S7/S8/S9 et ne contrôlait ni la position ni l'unicité de l'en-tête S0. Il exige maintenant que S0, lorsqu'il existe, soit le premier enregistrement, unique et à adresse nulle ; les enregistrements de terminaison ne peuvent contenir de données. Les fichiers sans S0 restent acceptés.
- Tests de régression ajoutés : terminaison avec octet de données, S0 déplacé, S0 dupliqué, fichier sans S0 et fichier avec S0 valide.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commits : `ff90f26409fbedfd634644a355ec92f6214447db`, `15903ff28c1705db5823629072dda24b8106d8aa`, `67c21e72446ef0fa1f990266d406f607175e4c3e`, `dfafe200b8e39997f6e3d4d9ce85d602f4860cc1`, `e0fd70fc8b94088cc7cd47d1cd7ad28dae5d9741`.
- Lot 9 : `CalibrationTableCodec.applyEdits` validait certaines valeurs après avoir cloné l'image binaire complète. La validation des valeurs finies et des limites métier intervient maintenant avant cette allocation. Si l'encodage binaire échoue malgré cette prévalidation (limite du type numérique, par exemple), la copie temporaire complète est remise à zéro avant propagation de l'erreur.
- Fichier : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationTableCodec.kt`.
- Commits : `cfb6c66d9c62f91ddd93300e427343986d5b4ccd`, `4cdbbeb834fa193461d7f1f69ed488fd90607ed1`.
- Validation : relecture statique des blocs modifiés et des fixtures de test après correction des échappements. Aucun test Gradle/Kotlin, build, CI ou essai physique n'a été exécuté. Aucun accès ECU, écriture, merge, release ou accès Firebase.


## Lot 10 — unicité des adresses de départ Intel HEX (22/12/2026)

- L'inspecteur contrôlait la longueur, l'adresse de l'enregistrement et le checksum des types 03/05, mais acceptait plusieurs enregistrements d'adresse de départ dans le même fichier, y compris un type 03 suivi d'un type 05.
- Il n'accepte désormais qu'un seul enregistrement d'adresse de départ (type 03 ou 05) par image Intel HEX. Les fichiers sans adresse de départ restent acceptés.
- Tests ajoutés avec deux type 03 et avec un type 03 + type 05, checksums valides.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commits : `8637f4a362a17450e1161a159fd2ef192a1884c6`, `4b626b6f29a29f9f197f5492ef5a3b8cc5314c9e`, `48b4d58a1e9c4160dddd478fcf670ea98cfad8de`.
- Validation : inspection statique des branches et des fixtures ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 11 — rejet des enregistrements de données S-record vides (22/12/2026)

- L'inspecteur ignorait un enregistrement S1/S2/S3 dont le champ données était vide. Un fichier pouvait ainsi contenir un S1 vide puis des données S2 et être accepté comme un flux homogène S2, alors que le premier enregistrement déclarait une largeur différente.
- Les enregistrements de données S1/S2/S3 doivent maintenant contenir au moins un octet. Cela évite de masquer un type d'adresse incohérent derrière un enregistrement vide.
- Test de régression : S1 vide, S2 non vide et terminaison S8, tous avec checksums valides.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commits : `6a5c877a453fe44d1a269907709ff83e08f2ac4a`, `455c7bc76cc3a1fde3de7337955cac89363437a8`, `a2a2e4682a221246a6e6d2362a06ccb6ff3e20e1`.
- Validation : revue statique et contrôle arithmétique des checksums des fixtures. Aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 12 — nettoyage des images BIN en mémoire après édition hors ligne (22/12/2026)

- Le parcours UI `applyCalibrationTableEdits` conservait en mémoire deux images complètes (copie source lue depuis le fichier et image modifiée) jusqu'à leur collecte par le GC. Ces buffers n'ont aucune raison de survivre à la génération et à la vérification du fichier de sortie.
- Les deux images sont maintenant référencées dans des variables de nettoyage et remises à zéro dans le `finally`, après écriture du fichier local, calcul SHA-256, inspection et décodage. Le fichier BIN persisté reste disponible ; seul le contenu temporaire en RAM est effacé.
- Le fichier temporaire de sortie continue d'être supprimé si le traitement échoue ou si le contexte utilisateur/véhicule change avant publication de l'état.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `67fc49a33e0930be56e397bec6c8497b086262dd`, `a62de154f774f54866b14cc69b1e40524937f88b`.
- Validation : revue statique du cycle de vie des deux buffers et des branches succès/échec/annulation ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 13 — nettoyage des buffers lors de l'import de définitions et du décodage de table (22/12/2026)

- Deux parcours UI lisaient une image BIN complète en RAM puis la laissaient au GC après validation/décodage : import d'une définition de tables et sélection/relecture d'une table.
- Les buffers sont maintenant détenus explicitement et remis à zéro dans `finally`, y compris si l'analyse de métadonnées échoue, si le contexte véhicule/licence change, ou si la coroutine est annulée. Les valeurs décodées destinées à l'interface restent inchangées.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `e2f1c1d5580d9fe79e5eb71c028348b72c17843a`.
- Validation : revue statique des chemins succès/erreur/annulation ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 14 — nettoyage des images BIN du prévisualiseur de programmation partielle (22/12/2026)

- Le prévisualiseur expert lisait les deux images ECU complètes (originale et modifiée) pour calculer les secteurs touchés, mais conservait les deux tableaux d'octets en mémoire après la génération du résumé.
- Les buffers sont maintenant nettoyés dans un `finally`, y compris lors d'une annulation ou d'un retour anticipé causé par un changement de session/fichier. Le plan affiché conserve uniquement les compteurs et adresses de secteurs ; aucune donnée binaire n'est conservée dans l'état UI.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `e9ef58cbbc5523cc40539a32bde336016756c75e`.
- Validation : revue statique des retours anticipés, annulation et exceptions ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 15 — nettoyage des BIN après comparaison de cartographies (22/12/2026)

- Le parcours d'import du second BIN conservait en RAM le contenu du fichier sélectionné et celui du BIN de référence après comparaison, même si seul le fichier de comparaison persisté et le rapport de différences sont nécessaires à l'interface.
- Les deux images sont désormais remises à zéro dans le `finally`, après comparaison et copie vers le fichier local, y compris si l'import est annulé, refusé ou si le contexte change. Le fichier de comparaison enregistré et les plages de différences restent disponibles.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `985402bc0b27af278848aa065ff8988c036cc5f4`.
- Validation : revue statique des chemins de retour anticipé, échec et succès ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 16 — comparaison BIN annulable et liée au contexte courant (22/12/2026)

- Le comparateur de BIN expose déjà un callback de garde tous les 8 192 octets, mais l'import UI ne le fournissait pas : après la lecture des deux fichiers, une comparaison jusqu'à 32 Mio pouvait donc continuer malgré l'annulation de la coroutine ou le changement de fichier/session.
- L'import transmet maintenant une garde qui vérifie l'annulation de la coroutine et la validité du contexte (compte, véhicule, génération d'import et fichiers) pendant la comparaison.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `9a7d83ba367c968c2725ac4f9ef491608845bdf3`, `8499e67b35d0949f9e194e290355643cf8780312` (test de la garde à intervalle borné).
- Validation : revue statique du contrat du callback dans `CalibrationBinaryComparer.compare` et du contexte capturé ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 17 — effacement du tampon de flux d'import BIN (22/12/2026)

- En complément du nettoyage des deux images après comparaison, le flux d'import utilisait un `ByteArrayOutputStream` dont le tableau interne conservait une troisième copie temporaire du BIN après `toByteArray()`.
- Ajout d'un tampon dédié dont la méthode `wipe()` efface explicitement son tableau interne ; le buffer de lecture de 8 Kio est également remis à zéro dans le même `finally`, y compris si la limite de taille ou la garde d'annulation échoue.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `9b52210ff1b267b9be8165f4288463cbf202dd2f`.
- Validation : revue statique du cycle de vie du flux et du buffer ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 18 — nettoyage des snapshots de secteurs du planificateur d'écriture partielle (22/12/2026)

- Le planificateur `EcuPartialWritePlanner.preview` renvoie des copies complètes des secteurs (octets d'origine et octets patchés) pour permettre une vérification experte. Le prévisualiseur UI n'affiche toutefois que les compteurs et adresses : il ne doit pas conserver ces images de secteurs.
- Le planificateur remet maintenant à zéro les snapshots déjà construits si la préparation échoue en cours de route. Le prévisualiseur UI efface tous les snapshots de secteurs dans son `finally`, en plus des deux images BIN source.
- Fichiers : `communication/src/main/java/com/camarodiag/gen5/data/obd/EcuPartialWritePlanner.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `65d89a4bc18efd18cbd5505b609f6c8163f13088`, `3a2a0c07d64a2df9172a120dee62a449458cfdd9`.
- Validation : revue statique du cycle de vie des snapshots en succès/échec/retour anticipé ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 19 — annulation et invalidation de contexte du planificateur de secteurs (22/12/2026)

- Le calcul des différences/secteurs parcourait les images sans point de contrôle : une prévisualisation sur deux BIN de 32 Mio pouvait continuer après annulation ou remplacement du fichier.
- `EcuPartialWritePlanner.preview` accepte maintenant un garde optionnel, appelé périodiquement pendant le parcours et avant chaque construction de secteur. Le prévisualiseur UI lui transmet une garde liée à la coroutine, au compte et aux chemins des fichiers courants. Les appels existants restent compatibles grâce au paramètre optionnel.
- Test ajouté : le planificateur propage le refus du garde dès le premier point de contrôle.
- Fichiers : `communication/src/main/java/com/camarodiag/gen5/data/obd/EcuPartialWritePlanner.kt`, `communication/src/test/java/com/camarodiag/gen5/data/obd/EcuPartialWritePlannerTest.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `b69814e336511b2b29934ff7a4e419d19c0d8b1f`, `bff489fbfbd926f58cfd674d767c39a1817f80eb`, `54a8f38edbee0640d323cd7d18ada06da65f7c35`, `8b45dc1e038108bd3217a1c4f28702bba6d25592` (test de la périodicité du garde).
- Validation : revue statique des signatures et du garde ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 20 — nettoyage complet du flux d'import principal de BIN/PHZ (22/12/2026)

- L'import principal d'une image BIN/PHZ conservait une copie de l'image sélectionnée, le buffer de lecture et le backing array du `ByteArrayOutputStream` après persistance et inspection. Le tableau SHA-256 intermédiaire restait également en mémoire.
- Le flux utilise maintenant le tampon effaçable commun ; son buffer de lecture et son tableau interne sont effacés en `finally`. L'image sélectionnée est effacée après persistance/inspection ou échec, et le digest SHA-256 intermédiaire est effacé après conversion hexadécimale.
- Le fichier importé sur disque reste volontairement conservé ; seuls les buffers temporaires en RAM sont nettoyés.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `a6c7fe8983c4cfc8e491d3336b7137440d60f24d`.
- Validation : revue statique des chemins succès/échec/annulation ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 21 — effacement du digest temporaire après sauvegarde de table (22/12/2026)

- Le calcul SHA-256 de l'image BIN éditée conservait le tableau de 32 octets du digest jusqu'au GC. Le digest est maintenant effacé immédiatement après sa conversion en chaîne hexadécimale utilisée dans l'état UI.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `293304728fc65a1746958f5c52a554b36c0e6db3`.
- Validation : revue statique ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 22 — effacement des digests temporaires du patch FlexFuel hors ligne (22/12/2026)

- Le helper SHA-256 de `FlexFuelOfflineBytePatch` convertissait le digest binaire en hexadécimal mais laissait le tableau temporaire de 32 octets au GC.
- Le tableau digest est maintenant remis à zéro dans un `finally`, en succès comme en erreur. La chaîne SHA-256 destinée à l'aperçu reste inchangée.
- Fichier : `communication/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelOfflineBytePatch.kt`.
- Commits : `61d536dc094e0b5791eec46b24bef2b6698eea64`, `5f1e4a3113fbe23a9b6cb06c290aecf219ba3ae4` (vecteur de test SHA-256 standard).
- Validation : revue statique ; aucun test Gradle/Kotlin, build, CI ou essai physique exécuté.


## Lot 23 — limites d'adresses réelles des formats Intel HEX et Motorola S-record (22/12/2026)

- Intel HEX : un enregistrement de données ne peut plus traverser la frontière de 64 Kio de son champ adresse 16 bits, même si l'adresse linéaire étendue rendrait l'adresse finale globalement représentable.
- Motorola S-record : la fin d'un enregistrement est maintenant contrôlée selon la largeur propre au type (S1 = 16 bits, S2 = 24 bits, S3 = 32 bits). Un S1/S2 qui déborde son espace ne peut plus être accepté simplement parce que l'adresse finale tient dans 32 bits.
- Tests ajoutés pour les débordements S1/S2/S3 et la frontière Intel HEX.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commits : `36fb28045045bc0f21f932d1192b6dff4972b297`, `b295fa54e1772971f0b5017cf1964e05c89c6b44`, `c4081a220c6b8a883ecb6a97bc2fb4aca5f6353b`, `407d70ae71d91162d6edf9878c6ea9bd0e2ae53b`, `ca89713c807167bd2976c8b1d52a5b935c7abf0f`.
- Validation : sommes de contrôle des vecteurs S-record vérifiées indépendamment ; revue statique des bornes ; aucun test Gradle/Kotlin, build ou essai physique exécuté.

## Lot 24 — annulation effective pendant l'inspection des formats importés (22/12/2026)

- Le paramètre `guard` existait dans l'API d'inspection, mais il n'était pas transmis aux parseurs Intel HEX, Motorola S-record ni à l'inspection ZIP. Une importation volumineuse pouvait donc continuer après l'annulation ou le changement de contexte.
- Les trois parcours reçoivent maintenant le garde ; les parseurs texte le consultent toutes les 256 lignes, l'archive à chaque entrée et chaque bloc décompressé. Le garde est aussi contrôlé au début et à la fin de l'inspection.
- Une `CancellationException` dans le parcours ZIP est propagée au lieu d'être transformée en simple fichier invalide.
- Tests ajoutés pour l'annulation périodique HEX/S-record et la propagation de l'annulation ZIP.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commits : `36fb28045045bc0f21f932d1192b6dff4972b297`, `b295fa54e1772971f0b5017cf1964e05c89c6b44`, `c4081a220c6b8a883ecb6a97bc2fb4aca5f6353b`, `407d70ae71d91162d6edf9878c6ea9bd0e2ae53b`, `c21088871aa3398d0ea017f6e9430330f1d9edf3`.
- Validation : revue statique des points de contrôle et du traitement de `CancellationException` ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 25 — parcours paresseux des enregistrements HEX/S-record (22/12/2026)

- Les parseurs matérialisaient auparavant toutes les lignes normalisées dans une liste avant d'appliquer la limite de 2 millions d'enregistrements. Un fichier hostile composé de lignes très courtes pouvait donc provoquer une forte allocation mémoire avant le contrôle de limite.
- Le parcours utilise maintenant `lineSequence()` et vérifie la limite au fil de l'eau. Le contenu source reste la seule copie complète ; aucune liste secondaire de millions de chaînes n'est construite.
- Fichier : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`.
- Commits : `37d25f9246b31cc9facc24b47bde5db53c8adcc6`, `38ae702206390a46afa4c3a7f404774f7372a518`.
- Validation : revue statique des limites et du parcours lazy ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 26 — effacement des digests dans les preuves de programmation et l'inventaire DPS (22/12/2026)

- Les helpers SHA-256 de `EcuBenchExpertPlan` et `DpsConfigurationDocumentReview` conservaient les 32 octets du digest intermédiaire jusqu'au GC après conversion hexadécimale.
- Les deux implémentations effacent maintenant le tableau digest dans un `finally`. Les empreintes hexadécimales persistées et les contrats de vérification restent inchangés.
- Fichiers : `communication/src/main/java/com/camarodiag/gen5/data/obd/EcuBenchExpertPlan.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/DpsConfigurationDocumentReview.kt`.
- Commits : `ccb5409da6631c30c110c654bedb5438aded3d09`, `21c66d66e710db95af4924d29c578c322dc2b3c7`.
- Validation : revue statique ; les tests existants couvrent déjà le vecteur SHA-256 vide de `EcuBenchExpertPlan` et l'empreinte documentaire, mais aucun test Gradle/Kotlin, build ou essai physique n'a été exécuté.


## Lot 27 — branchement réel de l'annulation dans les imports BIN et comparateur (22/12/2026)

- Le parseur HEX/S-record/ZIP disposait désormais de contrôles d'annulation, mais les deux parcours d'import UI appelaient encore l'ancienne surcharge sans garde. Les contrôles existaient donc sans être activés dans ces flux.
- L'import principal et l'import du second BIN transmettent maintenant le contexte coroutine et une vérification de validité de compte/véhicule/génération/fichier au parseur. Une annulation ou un changement de contexte interrompt ainsi aussi l'inspection, pas uniquement la lecture du flux et la comparaison octet par octet.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `a08b51d2cbe2e5d36c132c8bffd491a9042a919f`.
- Validation : revue statique des deux chemins d'import et des gardes propagés ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 28 — limites mémoire et taille pour les définitions de cartographies (22/12/2026)

- `CalibrationTableCodec.parseDefinitions` matérialisait toutes les lignes avant de vérifier la limite de 500 tables. Le parseur borne maintenant l'entrée à 1 Mio de caractères et ne conserve qu'au plus 502 lignes non-commentaires, ce qui permet de rejeter la 501e table sans créer une liste arbitraire.
- La validation SHA-256 des métadonnées de définition efface maintenant le digest intermédiaire après conversion hexadécimale.
- Tests ajoutés : dépassement du nombre maximal de tables et dépassement de la taille locale.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationTableCodec.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt`.
- Commits : `25b1b01b5687b5f9538d8a8227d5400ad15cfdf9`, `e9d295033c971c755ad12994160f673c416f9f9e`.
- Validation : revue statique des bornes ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 29 — nettoyage du digest des schémas XSD GM DPS (22/12/2026)

- Le contrôle d'empreinte des schémas XSD fournis par l'utilisateur créait un digest SHA-256 temporaire de 32 octets qui n'était pas effacé après comparaison.
- Le calcul conserve exactement le même résultat et efface maintenant le digest dans un `finally`.
- Fichier : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/DpsConfigurationSchemaReview.kt`.
- Commit : `f66f956c358d5cfd76a4a6f4f912c913c31eb99f`.
- Validation : revue statique ; les tests existants couvrent la reconnaissance des empreintes des XSD fournis, mais aucun test Gradle/Kotlin, build ou essai physique n'a été exécuté.


## Lot 30 — compatibilité des fins de ligne historiques HEX/S-record (22/12/2026)

- Le passage à un parcours paresseux devait conserver la compatibilité des fichiers Intel HEX et Motorola S-record terminés par CR seul, en plus de LF et CRLF.
- Deux tests de régression couvrent désormais explicitement les fichiers HEX et S-record à fins de ligne CR historiques.
- Fichier : `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commit : `d8decaaf871bdcd78668ba2588a58b96346d40ad`.
- Validation : revue statique du contrat `String.lineSequence()) ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 31 — classification fail-closed des utilitaires DPS insensible à la casse (22/12/2026)

- Les noms connus de scripts MEC/SBAT étaient reconnus avec une casse stricte, contrairement à la reconnaissance des fichiers `calfilXX.DTM`. Une simple variation de casse pouvait donc faire perdre le classement « utilitaire non cartographie ».
- Les préfixes/suffixes connus sont maintenant comparés sans distinction de casse ; le contenu reste opaque et aucun utilitaire n'est exécuté.
- Test ajouté pour quatre variantes minuscules de noms MEC/SBAT.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commits : `eb43348d73d0c4f0d484ed5823f2d6b0a1635bf0`, `7f2fed6721bf07a661e0c7248dffa840cb07de39`.
- Validation : revue statique des comparaisons de noms ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 32 — régressions Intel HEX sur adresses étendues et recouvrements (22/12/2026)

- Ajout de vecteurs valides couvrant deux enregistrements d'adresse linéaire étendue successifs, avec vérification des adresses absolues produites.
- Ajout d'un vecteur avec checksums valides mais deux enregistrements qui recouvrent le même octet ; l'inspection doit le refuser.
- Fichier : `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commit : `e5bb0d720a222cbbddd77cafd341cecfd0018bb7`.
- Validation : sommes de contrôle des enregistrements recalculées indépendamment ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 33 — couverture positive des formats Motorola S2/S3 (22/12/2026)

- En complément des cas de débordement, ajout de fichiers valides S2/S8 (adresses 24 bits) et S3/S7 (adresses 32 bits) pour s'assurer que la validation de largeur n'écarte pas les formats légitimes.
- Les quatre sommes de contrôle des vecteurs ont été recalculées indépendamment et valent `0xFF) après addition, conformément au contrôle S-record.
- Fichier : `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commit : `be564e78ec93f09f41ac97780aeebb51280f0b4c`.
- Validation : contrôle arithmétique indépendant des vecteurs ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 34 — couverture Intel HEX des adresses segmentées (22/12/2026)

- Ajout d'un vecteur type 02 (Extended Segment Address) suivi d'un enregistrement de données ; l'adresse absolue attendue est contrôlée, sans convertir ce mode segment en adresse linéaire par erreur.
- Fichier : `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commit : `3c14a652bb34bf4de287f7023752a1504631b140`.
- Validation : sommes de contrôle des deux enregistrements recalculées indépendamment ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 35 — définitions de tables TSV avec fins de ligne CR historiques (22/12/2026)

- Le parseur de définitions utilise désormais `lineSequence()` ; ajout d'un test de lecture du modèle TSV avec séparateurs CR seuls, en complément des tests LF usuels.
- Fichier : `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt`.
- Commit : `d01fab922ade7fc8bb7863c76d1d548f59ef1a7f`.
- Validation : revue statique du parcours et du format de test ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 36 — validation stricte des guillemets CSV/TSV des définitions (22/12/2026)

- Le parseur de lignes acceptait auparavant un guillemet au milieu d'un champ non cité et du texte arbitraire après la fermeture d'un champ cité. Cela pouvait décaler silencieusement les colonnes d'une définition de cartographie.
- Les guillemets doivent maintenant commencer un champ (les espaces précédents sont ignorés), les guillemets doublés restent pris en charge, et aucun caractère non blanc n'est accepté après la fermeture avant le séparateur. Les champs non terminés restent rejetés.
- Tests ajoutés pour guillemet au milieu d'un champ, texte après fermeture et champ non terminé.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationTableCodec.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt`.
- Commits : `245a4fe972c862cde52ac6804764e488c0e8f198`, `2a9b29eb600721e62a70d2b639ba2c06cb9eeb19`, `73e409cc7ca17bcd051a3b39a4afab2fb9233d84`.
- Validation : revue statique des états de parsing et des cas de test ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 37 — non-régression des guillemets échappés CSV (22/12/2026)

- Ajout d'un cas positif pour les guillemets doublés dans un nom de table CSV (`Fuel ""premium""`), afin de conserver la syntaxe CSV valide après le durcissement du parseur.
- Fichier : `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt`.
- Commit : `ba349fd896940bb879a024458ee3ed788b113178`.
- Validation : revue statique du vecteur et du décodage attendu ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 38 — collecte bornée des métadonnées de définition (22/12/2026)

- Le parseur de métadonnées construisait une liste de toutes les lignes reconnues avant de détecter les clés dupliquées. Un fichier limité en taille mais rempli de répétitions pouvait générer des allocations inutiles.
- Le parseur remplit maintenant directement une map limitée aux six clés autorisées et refuse immédiatement une clé reconnue répétée. Les commentaires et clés inconnues ne sont pas conservés.
- Test ajouté pour une clé VIN dupliquée.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationTableCodec.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationTableCodecTest.kt`.
- Commits : `7a6b1644103b0c57d52b1415b838bb7fae48ba65`, `1e1f77151b5c754bec8289706bdfd64f32486465`, `5147a4e5d18feedc8cbd9aafd49c2a707e57ca1e`.
- Validation : revue statique des clés autorisées et de la borne mémoire ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 39 — effacement du buffer caractères de l'import TSV (22/12/2026)

- L'import des définitions TSV effaçait déjà l'image BIN temporaire et limitait le fichier texte à 1 Mio, mais son `CharArray` de lecture restait en mémoire après le parsing ou une erreur.
- Le buffer de 4 K caractères est maintenant remis à zéro dans un `finally`, y compris si la limite de taille, l'annulation ou le changement de compte/véhicule interrompt la lecture.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `951baa19353d0d2a281523739ac670685ea359df`, `68a32aa5827f45ab1ff7bb9ca203f69b237d3613`.
- Validation : revue statique des chemins de lecture et d'exception ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 40 — nettoyage du buffer temporaire de reconstruction ECU (22/12/2026)

- `EcuRestoreImage.assemble` reconstruisait chaque région dans un tableau temporaire, puis `RegionImage` en faisait une copie défensive. Le tableau temporaire restait en mémoire après succès et n'était pas nettoyé si une vérification échouait en cours de reconstruction.
- La création de `RegionImage` est maintenant enveloppée dans un `try/finally` qui efface systématiquement le buffer temporaire. La copie privée de `RegionImage` reste intacte.
- Test ajouté : la mutation du tableau fourni après construction ne modifie pas l'image détenue.
- Fichiers : `communication/src/main/java/com/camarodiag/gen5/data/obd/EcuRestoreImage.kt`, `communication/src/test/java/com/camarodiag/gen5/data/obd/EcuRestoreImageTest.kt`.
- Commits : `0cbafb1600ef8ebc41145d1f177207c2762f429f`, `520d5f973bee6f1a2da0681d5b020b518a9c1ae2`.
- Validation : revue statique des chemins succès/échec et du contrat de copie défensive ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 41 — effacement du digest de l'image de restauration ECU (22/12/2026)

- Le hash SHA-256 conservé dans `RegionImage` était correctement calculé sur la copie privée, mais le tableau temporaire de 32 octets n'était pas effacé après conversion hexadécimale.
- Le helper efface maintenant le digest dans un `finally`, sans modifier l'empreinte publiée ni les octets de restauration.
- Fichier : `communication/src/main/java/com/camarodiag/gen5/data/obd/EcuRestoreImage.kt`.
- Commit : `67cf5121d7d4f71ea34f5b208a1cd72f8fc2e99b`.
- Validation : revue statique ; les tests existants comparent le SHA-256 de l'image reconstituée, mais aucun test Gradle/Kotlin, build ou essai physique n'a été exécuté.


## Lot 42 — contrôles d'annulation également sur les lignes vides (22/12/2026)

- Le parcours paresseux filtrait les lignes vides avant la boucle de parsing ; un fichier anormalement rempli de lignes vides pouvait donc retarder les contrôles d'annulation.
- Les parseurs conservent maintenant le parcours de toutes les lignes et vérifient le garde à intervalles bornés avant d'ignorer les lignes vides. La limite de 2 millions continue de compter uniquement les enregistrements non vides.
- Test ajouté : annulation sur des fichiers HEX et S-record composés uniquement de lignes vides.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt`, `app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt`.
- Commits : `17202687fce29ed37e15b983673b00858dd3d2c5`, `169612c89eb1336138bd4df761d98e52f6eeef6b`.
- Validation : revue statique des deux boucles et du cas sans enregistrement ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 43 — détection des dumps texte sans décoder les BIN inconnus (22/12/2026)

- Le chemin de reconnaissance par contenu convertissait intégralement tout fichier d'extension inconnue en texte ASCII avant de vérifier seulement son préfixe. Pour une image ECU de plusieurs Mio renommée avec une extension inconnue, cela créait une copie mémoire disproportionnée et inutile.
- Remplacement par une recherche du premier octet non blanc ASCII ; les préfixes Intel HEX et S-record restent reconnus après espaces/tabulations/fins de ligne. Les fichiers binaires opaques restent classés UNKNOWN, sans interprétation.
- Le parcours du préfixe vérifie également le garde d'annulation toutes les 4096 positions, y compris pour un contenu entièrement composé d'espaces.
- Tests ajoutés : HEX et S-record avec préfixes blancs, BIN opaque de 3 Mio, annulation pendant le balayage d'un préfixe blanc.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt, app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Validation : revue statique des chemins de détection et des limites d'allocation ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 44 — annulation bornée sur les lignes vides S-record (22/12/2026)

- La revue croisée des deux parseurs a révélé que le parseur Intel HEX conservait les lignes brutes, mais que le parseur Motorola S-record appliquait encore un filtre des lignes vides avant sa boucle. Un fichier S-record composé de blancs pouvait donc retarder le garde jusqu'à la fin du parcours.
- Suppression du filtre anticipé : le parseur S-record vérifie maintenant le garde toutes les 256 lignes brutes, puis ignore les lignes vides dans la boucle, comme Intel HEX.
- Renforcement du test commun HEX/S-record à 600 lignes vides ; l'annulation est déclenchée au quatrième contrôle : entrée de l'inspection, pré-scan XML, première ligne du parseur, puis ligne 257. Cela prouve le contrôle périodique plutôt que le seul contrôle final.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt, app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Validation : revue statique du parcours brut et de la position des contrôles ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 45 — annulation pendant le pré-scan des documents XML DPS (22/12/2026)

- Le détecteur documentaire XML limitait bien les documents à 512 Kio, mais utilisait indexOfFirst sans garde pour ignorer le préfixe blanc. Un document de taille maximale rempli d'espaces pouvait donc monopoliser le thread avant le parsing SAX coopératif.
- Remplacement par un balayage byte par byte qui appelle le garde toutes les 4096 positions. Les critères de préfixe (espaces ASCII, BOM, premier caractère XML) sont conservés ; la limite de taille et les protections SAX restent inchangées.
- Test ajouté : annulation au deuxième point de contrôle pendant le balayage d'un préfixe blanc de 64 Kio.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/DpsConfigurationDocumentReview.kt, diagnostic/src/test/java/com/camarodiag/gen5/data/obd/DpsConfigurationDocumentReviewTest.kt.
- Validation : revue statique des chemins de détection et propagation de CancellationException ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 46 — isolation du test d'annulation du scanner générique (22/12/2026)

- Après l'ajout du garde dans le pré-scan XML DPS, le test d'annulation de l'inspection générique avec 20 Kio d'espaces pouvait maintenant être interrompu par le pré-scan XML avant d'atteindre le scanner de préfixe générique.
- Le fixture est porté à 3 Mio, au-delà de la limite XML de 512 Kio : le test couvre ainsi sans ambiguïté le scanner générique de CalibrationFileInspector, avec annulation au contrôle périodique après le premier bloc.
- Fichier : app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Validation : revue statique du chemin d'exécution et des seuils (3 Mio > 512 Kio) ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 47 — non-régression des documents XML avec préfixe blanc (22/12/2026)

- Ajout d'un cas positif vérifiant qu'un document de configuration reconnu reste détecté après tabulation et fins de ligne ASCII, malgré le remplacement de indexOfFirst par le balayage annulable.
- Le test vérifie également que le littéral numérique documentaire est conservé tel quel ; aucune sémantique DID ou compatibilité ECU n'est déduite.
- Fichier : diagnostic/src/test/java/com/camarodiag/gen5/data/obd/DpsConfigurationDocumentReviewTest.kt.
- Validation : revue statique du fixture et de l'attendu ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 48 — parsing HEX/S-record sans copie texte de l'image complète (22/12/2026)

- La revue a montré que les parseurs HEX et S-record utilisaient encore `content.toString(US_ASCII).lineSequence()`. La séquence était paresseuse, mais la conversion initiale du BIN entier créait toujours une copie String de toute l'image ; une ligne unique hostile pouvait également retarder les contrôles d'annulation.
- Remplacement par un scanner ASCII borné directement sur le ByteArray : lignes produites à la demande, longueur de ligne limitée à 521 caractères (maximum Intel HEX encodé), whitespace de bord ignoré, CR/LF/CRLF pris en charge, garde appelé tous les 4096 octets même au milieu d'une ligne.
- Les parseurs rejettent explicitement les lignes au-delà de la limite sans allouer une chaîne proportionnelle à leur taille. Les enregistrements valides ne changent pas de sémantique.
- Tests ajoutés : deux lignes de 2 millions de caractères rejetées, annulation pendant une ligne de 3 Mio, enregistrements valides entourés de longues zones de whitespace.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt, app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Validation : revue statique du scanner et de la borne mémoire ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


### Complément de validation statique du lot 48

- Le nouveau scanner ajoute un point de contrôle à l'octet 0 avant les contrôles historiques par groupes de 256 lignes. Les tests de lignes vides et de parcours multi-enregistrements ont été ajustés pour déclencher l'annulation au contrôle correspondant réellement à la ligne 257, et non au premier enregistrement.
- Le test de parcours HEX passe à 600 enregistrements afin que le contrôle périodique par nombre de lignes soit effectivement exercé indépendamment du contrôle par octets.


## Lot 49 — couverture des longueurs maximales légales (22/12/2026)

- Ajout de fixtures positives aux limites de format : enregistrement Intel HEX de 255 octets de données (521 caractères encodés) et enregistrement S3 de 250 octets de données (514 caractères encodés), avec checksums recalculés dans le test.
- Ces cas vérifient que le plafond mémoire du scanner ne rejette pas les plus grands enregistrements légaux, en complément des tests de rejet des lignes démesurées.
- Fichier : app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Validation : calcul des longueurs et checksums vérifié par lecture statique ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


### Précision checksum des fixtures de longueur maximale

- Correction du calcul des sommes de contrôle dans les nouvelles fixtures : les octets sont convertis en valeurs non signées avant somme (`and 0xFF`), conformément aux checksums Intel HEX et Motorola S-record. Cela évite que les octets supérieurs à 0x7F soient additionnés comme valeurs négatives Kotlin.


### Ajustement du contrôle périodique sur 600 enregistrements

- Le scanner byte-level effectue un contrôle initial avant le contrôle par lots de 256 lignes. Le test d'annulation sur 600 enregistrements déclenche désormais le cinquième garde (entrée inspection, pré-scan XML, scanner octets, ligne 1, ligne 257) afin de couvrir effectivement la borne périodique du parseur.


## Lot 50 — arrêt immédiat sur ligne de dump hors limite (22/12/2026)

- Le scanner borné détectait les lignes trop longues sans allocation non bornée, mais continuait à parcourir le reste d'une ligne déjà invalide. Il émet maintenant le résultat `exceedsLimit` dès que le 522e caractère utile est observé et termine la séquence ; le parseur rejette immédiatement l'enregistrement.
- Le test d'une ligne HEX de 2 millions de caractères vérifie maintenant que seuls trois contrôles de garde ont lieu (entrée inspection, scanner octets, entrée parseur), donc que le reste de la ligne n'est pas parcouru.
- Fichiers : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CalibrationFileInspector.kt, app/src/test/java/com/camarodiag/gen5/data/obd/CalibrationFileInspectorTest.kt.
- Validation : revue statique du chemin de sortie anticipée et du nombre de contrôles attendu ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


## Lot 51 — lecture locale des BIN par blocs annulables (22/12/2026)

- Plusieurs chemins de travail (comparaison, aperçu de secteurs, import de définitions, chargement de table et sauvegarde d'édition) utilisaient `File.readBytes()` sans contrôle d'annulation pendant la lecture. Une image de 32 Mio pouvait donc continuer à être copiée après changement de véhicule, de compte ou de contexte.
- Ajout de `readBoundedCalibrationFile` : limite de 32 Mio, lecture par blocs de 8 Kio, contrôle du contexte à chaque bloc, vérification de longueur avant/après lecture et effacement des buffers temporaires dans `finally`.
- Remplacement des lectures `readBytes()` identifiées dans les cinq parcours concernés. L'aperçu de secteurs vérifie également que les chemins de référence n'ont pas changé pendant les lectures.
- Tests ajoutés : contenu exact et contrôles par blocs, propagation de l'annulation, refus d'une taille supérieure à la limite.
- Fichiers : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt, app/src/test/java/com/camarodiag/gen5/ui/CalibrationFileReaderTest.kt.
- Validation : revue statique des appels et des chemins de nettoyage ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


### Renforcement du contexte et du fichier source pendant l'aperçu secteur

- Le garde commun de lecture/planification vérifie désormais également que la licence Premium reste valide, en plus de la génération de compte et des chemins de fichiers du workspace.
- Ajout d'un test qui tronque le fichier entre deux blocs de lecture et vérifie que la lecture échoue au lieu de retourner une image partielle.
- Le même garde est réutilisé après le calcul du plan avant publication du résultat, évitant de publier un aperçu si le contexte a changé.


- Test complémentaire du lot 51 : un octet est ajouté au fichier entre deux blocs ; le lecteur doit refuser le résultat dès que la taille lue dépasse la taille initialement annoncée.


## Lot 52 — publication atomique de l'aperçu d'impact secteur (22/12/2026)

- La revue du nouveau garde de lecture a révélé une fenêtre de concurrence restante : après vérification du contexte, une mise à jour concurrente du workspace pouvait intervenir avant l'affectation de l'aperçu calculé depuis l'ancienne image.
- Publication remplacée par une boucle `MutableStateFlow.compareAndSet` : le contexte (compte, licence, chemins source/comparaison) est revérifié à chaque tentative et le résultat n'est appliqué qu'à l'état exact qui vient d'être lu. Une modification concurrente ne peut plus recevoir un aperçu calculé sur une autre image.
- Fichier : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt.
- Validation : revue statique de la boucle CAS et du garde ; aucun test Gradle/Kotlin, build ou essai physique exécuté.


- Cas limite ajouté au lot 51 : un fichier vide est refusé après le contrôle initial, avant ouverture/lecture du flux.


## Lot 53 — effacement des buffers temporaires d'archives DoIP (22/12/2026)

- La lecture d'archive DoIP conservait en mémoire une image ECU complète de référence jusqu'au ramasse-miettes après comparaison des deux entrées ZIP ; le tampon de comparaison et les buffers de lecture bornée n'étaient pas explicitement effacés.
- Ajout d'un flux de staging effaçable ; les buffers de readBounded et compareEntry sont remis à zéro dans finally. L'image de référence utilisée pour comparer les deux entrées est effacée après calcul du SHA-256, y compris en cas d'erreur. Une entrée partiellement lue est également effacée si sa lecture échoue.
- Fichier : communication/src/main/java/com/camarodiag/gen5/data/obd/DoIpMemoryBackup.kt.
- Validation : revue statique des chemins succès/exception et conservation du digest/manifest ; tests ZIP existants couvrent l'ordre des entrées, l'égalité binaire, les longueurs et les répertoires contradictoires. Aucun test Gradle/Kotlin exécuté.

## Lot 54 — effacement des octets de profil et de manifeste DoIP (22/12/2026)

- Le profil DoIP et le manifeste d'archive étaient décodés en String à partir de tableaux d'octets temporaires qui restaient ensuite éligibles au GC sans effacement explicite.
- Les tableaux bruts sont maintenant effacés immédiatement après le décodage UTF-8, y compris si le décodage échoue.
- Fichier : communication/src/main/java/com/camarodiag/gen5/data/obd/DoIpMemoryBackup.kt.
- Validation : revue statique des blocs try/finally ; aucune modification du format JSON, du schéma de manifeste ou des contrôles de profil. Aucun test exécuté.

## Lot 55 — effacement du staging des imports d'archives OBD/DPF (22/12/2026)

- Le lecteur borné d'archives OBD/DPF utilisait un ByteArrayOutputStream et un buffer de 8 Kio sans effacement explicite après copie du document importé ou en cas de dépassement de la limite.
- Ajout d'un staging effaçable ; buffer de lecture et backing array interne sont remis à zéro dans finally. La limite de 16 Mio, le rejet des flux vides et le contenu retourné restent inchangés.
- Fichier : app/src/main/java/com/camarodiag/gen5/ui/ObdDpfArchiveJson.kt.
- Validation : revue statique ; test existant vérifie le rejet d'un flux dépassant MAX_BYTES. Aucun test Gradle/Kotlin exécuté.

## Lot 56 — effacement des buffers de journaux de maintenance USB (22/12/2026)

- Les parcours de hachage et de relecture des journaux de maintenance conservaient leurs buffers temporaires et leur staging interne après utilisation.
- Le buffer SHA-256 et les buffers de lecture sont maintenant effacés dans finally ; le staging de lecture bornée utilise un flux effaçable. La limite existante du journal, les empreintes produites et les contrôles de relecture restent inchangés.
- Fichier : communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorMaintenanceCampaign.kt.
- Validation : revue statique des chemins succès/exception et des limites ; aucun test Gradle/Kotlin, build USB ou essai physique exécuté.


## Lot 57 — nettoyage du manifeste DoIP sur archive invalide (22/12/2026)

- Complément de la revue des exceptions : si le ZIP était incomplet ou contradictoire après lecture du manifeste, les octets du manifeste restaient eux aussi en mémoire sans effacement explicite.
- Le lecteur efface maintenant le manifeste temporaire sur tout chemin d'échec ; sur succès, la propriété du tableau est transférée explicitement au résultat, qui reste effacé par le vérificateur après décodage.
- Fichier : communication/src/main/java/com/camarodiag/gen5/data/obd/DoIpMemoryBackup.kt.
- Validation : revue statique des chemins de retour et d'exception ; les tests existants de ZIP tronqué, central directory incohérent et entrées supplémentaires couvrent les échecs. Aucun test Gradle/Kotlin exécuté.


## Lot 58 — non-régression du chargement des profils DoIP (22/12/2026)

- Ajout d'un test positif sur le schéma exact d'un profil DoIP et de rejets pour clé dupliquée, clé inconnue, JSON tronqué, entrée vide, dépassement de 16 Kio et UTF-8 invalide.
- Le test protège le contrat de lecture qui vient d'être renforcé par l'effacement des octets temporaires ; aucune interprétation supplémentaire des champs ou autorisation d'écriture n'est introduite.
- Fichier : communication/src/test/java/com/camarodiag/gen5/data/obd/DoIpGatewayControlTraceTest.kt.
- Validation : revue statique du fixture et des cas de rejet ; test ajouté mais non exécuté (aucun Gradle/Kotlin build ou test lancé).


## Poursuite du chantier FlexFuel 2.1.2 — interface FR/EN (22/12/2026)

- Reprise du chantier fonctionnel FlexFuel #52 sans créer de mini-lots par fonction.
- Externalisation des messages utilisateur du panneau d'audit d'identité FlexFuel LFX 2012 vers des ressources Android FR/EN : route GMLAN, observations VAT, identité, DID C0, lecture mémoire, familles E39/E39A, comparaison CAL/CVN/OS et provenance documentaire.
- Externalisation des textes du panneau de recommandation du capteur éthanol et du format de ligne du contexte moteur.
- Ajout de contrôles de non-régression couvrant les ressources des panneaux, la parité des paramètres de format, l'absence de prose codée en dur et l'absence de clés XML dupliquées.
- Vérification statique depuis les fichiers GitHub : 100 clés référencées par les trois panneaux, aucune ressource manquante en FR/EN, aucun paramètre de format divergent. Les seuls littéraux de texte restants dans le panneau d'audit sont les codes techniques LFX, CALID et CVN.
- Documentation dédiée : `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`.
- Tests ajoutés mais non exécutés ; aucune compilation Android, CI, campagne release ou validation physique. Aucun DID, profil d'écriture ou droit d'activation ajouté. PR #139 reste ouverte et non fusionnée.
- HEAD après documentation : `e01811f77a2d172ee7dfecfa80ab3e14b9a66ba1`.


### Contrôle final de l'interface FlexFuel — 22/12/2026

- Dernier ajustement : le formatage du NRC dans l'aide locale de détail C0 utilise le contexte Android pour éviter un appel Compose depuis une fonction locale non composable.
- Contrôle statique final : 100 clés de ressources référencées par les trois panneaux, zéro clé manquante FR/EN, zéro divergence de paramètres de format et zéro clé dupliquée dans les quatre nouveaux fichiers XML.
- Trois tests de non-régression dédiés sont présents dans `FlexFuelSnapshotWiringTest` ; total du fichier : 23 tests annotés. Aucun n'a été exécuté dans cette session.
- HEAD de code : `1d9d3c2f2210b5b7500a49de70dcdce77271d727`. PR #139 toujours ouverte et brouillon, non fusionnée ; branches limitées à `main` et `chore/unified-ci`.
