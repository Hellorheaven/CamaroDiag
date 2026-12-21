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
- `functions/package.json`
- `tools/obd-simulator/CMakeLists.txt`

## Commits

- Alignement des documents de protocole, de la découverte firmware et des clients Windows sur `2.1.2`.
- `dc43b5014eeb97c81dce2ea1cefddd2ff588d25b` — nom de l'image firmware historique aligné.
- `60eb592d70a091489c7e9f57ede3b3b412d29e4a` — version du paquet backend alignée.
- `d7871d9839b9ad31f7169355d4c36a6e597e691c` — version CMake du simulateur alignée.

## Vérification et limites

- Relecture statique des fichiers modifiés et de la source centrale effectuée.
- Les chaînes d'identité firmware et les réponses attendues des clients Windows concordent sur `2.1.2`.
- Les workflows release et PR n'ont pas été lancés manuellement ; aucune compilation, aucun test unitaire, aucun test firmware, aucune installation de paquet et aucun essai physique n'ont été exécutés dans ce lot.
- Aucun déploiement Firebase, merge, tag ou release n'a été effectué.
- L'alignement des versions est donc **corrigé dans les sources**, mais reste à confirmer par la campagne groupée de validation.

## Suite

Poursuivre l'inventaire statique des métadonnées et noms d'artefacts restants, puis lancer la validation groupée unique de la 2.1.2 une fois le chantier logiciel complet.