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
