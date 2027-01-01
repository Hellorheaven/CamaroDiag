# Rev A4 — interconnexion du pont Linux Raspberry Pi avec la base ESP32 + 2 STM32G4

**Statut :** proposition d'interface de travail, non figée électriquement. Cette note ferme le principe de séparation des ports hôtes ; elle ne revendique ni schéma, ni PCB, ni pilote Linux/ESP32 opérationnel.

## 1. Objectif

Le Raspberry Pi exécute le pont Linux CamaroDiag natif (cibles logicielles armhf/ARM32 et arm64). Il doit pouvoir communiquer avec la base autonome **ESP32-S3 + deux STM32G4** sans prendre le port USB-C externe réservé à la connexion directe Android/PC.

Le Pi est un hôte Linux optionnel. L'ESP32-S3 reste le point d'entrée de la base et le seul maître logiciel de la liaison vers STM32G4-A. Les deux STM32G4 restent propriétaires des bus physiques et des sorties temps réel.

## 2. Topologie de travail

```text
Téléphone / tablette Android
        │ USB-C OTG ou Wi-Fi SoftAP
        ▼
     ESP32-S3 ◄──── liaison série dédiée ────► Raspberry Pi
        │                                      │
        │ SPI versionné                        ├─ CamaroDiag Linux bridge (armhf/arm64)
        ▼                                      └─ Ethernet/USB Ethernet vers module DoIP
    STM32G4-A/B                                      │
        │                                            ▼
 PHY + protections bus                       PHY 100BASE-T1 automobile
        │
      ECU / OBD / BENCH selon module
```

Le port USB-C externe de l'ESP32-S3 reste disponible pour Android/PC. Le Pi utilise une interface interne distincte. Le Pi n'est pas branché en parallèle sur les broches SPI des STM32G4 et ne devient pas un second maître de leurs bus.

## 3. Interface Pi ↔ ESP32-S3 proposée

Pour la première intégration, retenir comme candidat un UART point-à-point 3,3 V dédié, full-duplex, avec contrôle de flux matériel RTS/CTS. Prévoir au minimum :
- Pi_TX → ESP_HOST_RX ;
- ESP_HOST_TX → Pi_RX ;
- Pi_RTS / Pi_CTS ↔ CTS/RTS ESP selon le sens retenu ;
- GND logique de référence ;
- HOST_PRESENT / HOST_READY ou un mécanisme de découverte équivalent ;
- RESET/ENABLE uniquement si l'étude électrique démontre qu'un contrôle du Pi est nécessaire ; le Pi ne doit jamais pouvoir réarmer l'interlock.

Les GPIO UART du Raspberry Pi sont en logique 3,3 V, mais la compatibilité des niveaux, le comportement au démarrage, les pull-ups/down, la protection ESD et l'état haute impédance doivent être confirmés sur les cartes et révisions exactes. Ne jamais alimenter le Raspberry Pi depuis un GPIO ni faire transiter sa puissance par le connecteur logique de la base. Prévoir une alimentation Pi dédiée, protégée et dimensionnée.

Le débit UART initial n'est pas gelé. Une cible de départ de 1 à 3 Mbit/s peut être étudiée, sous réserve de marges d'horloge, câblage, DMA, pertes et débit applicatif mesuré. Si le débit utile ne suffit pas aux flux demandés, comparer SPI haute vitesse ou Ethernet interne avant de modifier le pinout. Le transport doit être mesuré avec les charges et taux de trames réels.

## 4. Contrat de messages et arbitrage

Le lien Pi↔ESP32 transporte le même protocole applicatif versionné que les clients USB/Wi-Fi, encapsulé sur UART. Il doit inclure framing borné, version, longueur, séquence, session, CRC, délais, contrôle de flux, capacités négociées et fermeture propre.

L'ESP32-S3 reste le broker unique vers STM32G4-A. Android, PC et Pi ne peuvent pas lancer simultanément des commandes concurrentes : un seul maître diagnostic actif est admis. Le broker refuse les sessions concurrentes ou attribue explicitement un mode observateur sans capacité de commande.

Le Pi ne peut jamais :
- piloter directement les TXD des PHY, SAFE_PERMIT, les gates ou les rails ECU/VPROG ;
- contourner les contrôles d'identité/capacité du module ;
- réarmer une voie après reset, perte de lien ou défaut ;
- transformer une connexion série en preuve de compatibilité ECU.

Perte UART, reboot Pi ou retrait du module Linux ferme la session Pi et laisse la base dans un état déterminé ; cela ne doit pas couper le chemin Android/USB ni réarmer les bus.

## 5. Rôle DoIP

Le Raspberry Pi peut héberger les services réseau et le pont logiciel DoIP. La liaison Ethernet vers le véhicule doit passer par un module physique 100BASE-T1 automobile (PHY, couplage, protection et connectique adaptés). Le port Ethernet standard d'un Pi ou un adaptateur USB-Ethernet 100BASE-TX ne se raccorde pas directement à une paire 100BASE-T1.

Le flux DoIP peut être traité sur le Pi et son interface 100BASE-T1 dédiée ; l'interaction avec le reste du connecteur et l'interlock doit être définie pour chaque module. Le Pi n'obtient pas d'autorité d'émission sur les autres réseaux de la base.

## 6. Modes d'utilisation

| Mode | Chemin hôte | Comportement |
|---|---|---|
| Android direct | Android ↔ USB-C ou Wi-Fi ↔ ESP32 ↔ STM32G4 | Fonctionne sans Pi |
| PC direct | PC ↔ USB-C ↔ ESP32 ↔ STM32G4 | Fonctionne sans Pi |
| Linux bridge | Pi ↔ UART interne ↔ ESP32 ↔ STM32G4 | Le pont Linux ARM32/ARM64 utilise la base comme interface physique |
| Linux + DoIP | Pi ↔ interface 100BASE-T1 dédiée | Services DoIP sur le Pi ; autres bus restent gérés par STM32 |
| Pi absent/en panne | Android/PC ↔ ESP32 ↔ STM32G4 | Diagnostic de base préservé ; session Linux terminée |

## 7. Travail logiciel à réaliser ensuite

1. Définir le framing commun hôte USB, Wi-Fi et UART ; ne pas créer trois protocoles indépendants.
2. Ajouter au firmware ESP32-S3 un transport hôte UART secondaire et le broker de sessions.
3. Ajouter au pont Linux C++20 un backend de transport série dédié, sélection explicite du port et détection du connecteur.
4. Définir le service de démarrage Linux (permissions udev, groupes, logs bornés, redémarrage sans émission automatique).
5. Documenter les paquets ARM32/ARM64 existants sans déclarer la parité complète avant raccordement réel à la base.
6. Mesurer débit, latence, pertes, récupération de lien et concurrence Android/Linux sur banc isolé.

## 8. Points non gelés

- UART, SPI ou Ethernet interne final après étude des débits et broches réellement disponibles ;
- connecteur interne, brochage, protections, isolation éventuelle et alimentation du Pi ;
- modèle exact de Raspberry Pi et système Raspberry Pi OS compatible ;
- port série et service C++ Linux à raccorder ;
- PHY 100BASE-T1, alimentation, couplage et module DoIP ;
- arbitrage de sessions détaillé et stratégie de reprise.

Aucun test, build, compilation ARM, essai matériel ou validation DoIP n'a été exécuté dans le cadre de cette note.

## 9. Séparation obligatoire entre découverte et protocole diagnostic

La revue du code existant confirme que le framing binaire `CD/1` (`binary_frame.h`, `FrameReceiver`, `DiscoverySession`) est strictement limité à la découverte publique : trois opérations ordonnées `PING`, `CAPS`, `STATUS`, sans authentification ni accès à une cible véhicule. Son CRC32 détecte une corruption accidentelle ; il ne prouve ni l'identité de l'hôte ni l'intégrité contre un acteur actif. Il ne doit donc pas être réutilisé comme enveloppe d'autorisation ou comme protocole diagnostic.

Le transport Linux `native_cdc_serial.hpp` est actuellement un client série local limité aux ports USB `/dev/ttyACM*` et `/dev/ttyUSB*`, configurés à 115200 bauds. Il revendique le périphérique de façon exclusive et restaure les paramètres du terminal à la fermeture, mais ne prend pas encore en charge les UART GPIO du Raspberry Pi, les noms `ttyAMA*` / `ttyS*`, ni le contrôle de flux RTS/CTS. Il n'existe donc pas encore de backend Pi UART opérationnel.

Le raccordement devra conserver deux couches distinctes :
1. **Transport** : USB CDC, Wi-Fi et UART transportent des octets avec délais bornés, contrôle de flux, détection de perte de lien et fermeture de session.
2. **Protocole hôte authentifié commun** : version, session, séquences anti-rejeu, authentification cryptographique, capacités et commandes explicitement autorisées. Le broker ESP32-S3 arbitre l'unique maître actif et transmet aux STM32G4 seulement après admission locale indépendante.

La découverte `CD/1` reste une voie séparée, publique et sans autorité diagnostic. Le backend UART Linux et son point d'entrée firmware devront être ajoutés ensemble lorsque le brochage UART/RTS/CTS de la carte sera arrêté ; aucun numéro de GPIO n'est supposé ici. L'absence de Raspberry Pi, sa perte d'alimentation ou sa déconnexion ne doit pas modifier l'état sûr de la base ni interrompre la voie Android directe.

## 10. Réutilisation des briques d'authentification existantes — limites

La revue complémentaire a identifié une authentification diagnostic CU/1 déjà implémentée dans `j1979_usb_auth.h` et son propriétaire local `j1979_local_usb_owner.h`. CU/1 lie un challenge HMAC aux deux nonces et au profil de campagne exact, vérifie l'approbation locale et consomme le challenge avant l'opération. C'est une base bien plus pertinente que CD/1 pour le futur protocole hôte, mais elle n'est pas encore un contrat multi-transport : les classes et commentaires sont USB-spécifiques, le propriétaire exige `HostInterface::NativeUsb`, et la présence physique est fournie par le chemin USB.

Le CDA/1 de `firmware_update_auth.h` est une authentification distincte du canal de mise à jour firmware. Il ne faut pas la réutiliser comme protocole diagnostic ni mélanger ses identifiants, clés ou autorisations avec CU/1.

Autre écart à résoudre avant raccordement : `j1979_usb_runtime.h` décrit encore la composition active comme un chemin natif ESP32-S3/TWAI à un seul MCU et qualifie le chemin SPI interprocesseur d'archivé. Cela ne correspond pas à l'architecture cible Rev A4 retenue ici (ESP32-S3 broker + deux STM32G4 propriétaires des bus). Le runtime USB actuel ne peut donc pas être simplement copié pour le Pi : il faut d'abord une composition matérielle cohérente où le broker ESP32 délègue au bon propriétaire STM32, tout en conservant les gardes CU/1.

**Conséquence de conception :** extraire un contrat de session/authentification indépendant du transport et du propriétaire de bus ; fournir ensuite des adaptateurs USB, Wi-Fi et UART vers ce contrat, puis un propriétaire de campagne qui parle au contrôleur STM32G4 sélectionné. Les capacités et le profil exacts restent négociés et vérifiés côté base ; aucun hôte ne peut déclarer lui-même la qualification électrique ou lever l'interlock.


## 11. État réel des compositions firmware — correction après lecture des points d'entrée

La revue des points d'entrée PlatformIO et des sources des deux MCU précise le statut d'implémentation :

- `connectors/firmware/esp32s3/src/main.cpp` ne construit pas actuellement la composition `J1979UsbRuntime`. Le profil `esp32s3-binary-discovery` instancie `FrameReceiver` et `DiscoverySession` pour la découverte CD/1 ; le profil générique sans macro retombe sur le parseur texte historique. Les profils secure-update et integrity-update sont des fonctions distinctes.
- `j1979_usb_runtime.h` contient des helpers de composition pour deux variantes : TWAI natif ESP32-S3 et ancien chemin distant SPI. Leur présence dans un header ne prouve pas qu'une de ces compositions est instanciée par le firmware livré. Le commentaire « native single-MCU composition » décrit le helper, pas une composition active sélectionnée dans `main.cpp`.
- `connectors/firmware/stm32g4/src/main.cpp` maintient les broches candidates en entrée haute impédance et publie seulement un heartbeat de diagnostic ST-LINK. Il n'instancie ni le runtime FDCAN ni le serveur SPI. Les adaptateurs FDCAN/SPI et le cycle HAL sont des briques séparées, pas un backend bus produit opérationnel.
- En conséquence, aucun chemin diagnostic USB/Wi-Fi/UART n'est à présenter comme raccordé aux deux STM32G4 à ce stade. Le Pi UART ne doit pas être ajouté en contournant cette absence.

L'architecture cible reste celle décidée pour Rev A4 : ESP32-S3 broker/connectivité, deux STM32G4 propriétaires des bus physiques, Raspberry Pi pont Linux ARM32/ARM64. Le prochain lot logiciel doit d'abord définir et instancier le contrat inter-MCU côté STM32G4 (admission locale, propriétaire FDCAN, arrêt vérifié, liaison SPI esclave et messages versionnés), puis raccorder le broker ESP32 et le protocole hôte multi-transport. Le prototype TWAI ESP32 peut rester une cible de bring-up isolée, mais ne doit pas être confondu avec l'architecture produit dual-STM32.

Aucun brochage, GPIO, autorisation TX ou capacité ECU n'est inféré par cette clarification. Aucun build, test ou essai matériel n'a été exécuté.


## 12. Précision sur le backend STM32 SPI déjà disponible

La revue de `stm32g4/src/j1979_spi_port.h/.cpp` montre qu'un adaptateur concret `StmJ1979SpiPort` est déjà écrit : il utilise `HAL_SPI_TransmitReceive_IT`, vérifie l'état HAL et exige une confirmation de la couche carte sur le nombre exact de bits reçus après NSS. Il relie ensuite la machine d'état partagée `readlink::SpiSlave`. Il n'est toutefois pas instancié dans `main.cpp`, et ses callbacks d'admission, READY et défaut, le comptage NSS/horloges et le pin-mux ne sont pas encore raccordés. Ce composant ne doit donc pas être décrit comme une liaison physique opérationnelle.

Le prochain travail est la couche carte STM32G4 et son intégration au propriétaire FDCAN/interlock. Il ne faut ni remplacer le protocole CI/2–CI/3 existant ni créer un deuxième serveur SPI parallèle. Le Pi reste pont Linux ARM32/ARM64 derrière le broker ESP32-S3 ; il n'accède pas directement au SPI des STM32.

## 13. Affectation GPIO candidate sur le DevKitC-1-N16R8

La fiche officielle Espressif du DevKitC-1 expose GPIO17 (U1TXD), GPIO18 (U1RXD), GPIO15 et GPIO16 sur le connecteur J1. Pour le connecteur hôte normalisé, la proposition de travail est :

| Signal logique | ESP32-S3 | Rôle UART1 |
|---|---:|---|
| HOST_TX (SBC → base) | GPIO18 | RX |
| HOST_RX (base → SBC) | GPIO17 | TX |
| HOST_RTS (SBC → base) | GPIO16 | CTS |
| HOST_CTS (base → SBC) | GPIO15 | RTS |

Le choix évite les ressources déjà réservées dans le profil logiciel (GPIO4/5/6), l'USB natif (GPIO19/20), l'UART0 du pont USB-série (GPIO43/44) et les GPIO35–37 utilisées par la mémoire Octal du N16R8. GPIO15/16 ont une fonction alternative XTAL_32K_P/N : leur emploi comme lignes de contrôle suppose que l'option d'horloge externe 32,768 kHz ne soit pas montée. RTS/CTS est routé par la matrice GPIO vers UART1 ; il ne possède aucune fonction d'autorisation d'émission automobile.

**Statut : candidat documentaire seulement.** Avant gel, vérifier le schéma de la révision exacte du DevKitC-1, les charges de GPIO15/16, le pin-mux des deux liens SPI ESP32↔STM32G4, les signaux READY/FAULT, les états au reset, les résistances, la protection ESD et le comportement de la liaison hors tension. Le profil firmware actuel n'assigne encore aucun de ces quatre GPIO et aucun runtime UART n'est intégré.

Référence fabricant : [Espressif — ESP32-S3-DevKitC-1 v1.1](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html).

### Vérification du schéma fabricant v1.1

Le schéma officiel Espressif SCH_ESP32-S3-DevKitC-1_V1.1_20221130.pdf a été consulté après la fiche de brochage. Il confirme que GPIO15 et GPIO16 du module sont reliés directement aux contacts J1 correspondants, sans composant fonctionnel intermédiaire identifié sur cette révision. GPIO17 et GPIO18 sont également exposés directement sur J1. Le schéma montre le pont CP2102N raccordé à U0TXD/U0RXD (GPIO43/44), l'USB natif sur GPIO19/20 et la LED RGB de cette révision sur GPIO38.

Cela confirme la faisabilité documentaire du candidat GPIO15/16/17/18 sur **DevKitC-1 v1.1**, mais ne valide pas le routage de la future carte CamaroDiag ni la révision v1.0. Il reste à arbitrer ces broches avec le pin-mux SPI des deux STM32G4 et les signaux de supervision. La contrainte XTAL_32K_P/N sur GPIO15/16 demeure : ne pas ajouter de cristal 32,768 kHz sur ces lignes si elles servent au contrôle de flux UART.

## 14. Budget GPIO ESP32-S3 — hôte et deux STM32G4

La revue du pinout officiel DevKitC-1 v1.1 permet de proposer une réservation séparée des ressources : GPIO4/5/6 pour le prototype TWAI/gate déjà défini ; GPIO15/16/17/18 pour UART1 SBC ; GPIO7–14, GPIO21, GPIO1/2 et GPIO47 pour les deux liaisons SPI STM32 indépendantes et leurs retours READY/FAULT. GPIO48 reste libre. Le détail des douze lignes SPI/READY/FAULT est défini dans rev-a4-dual-stm32g4-resource-allocation.md.

Le candidat utilise SPI2 pour STM32-A et SPI3 pour STM32-B, avec SCK/MOSI/MISO/NSS propres à chaque lien. Il n'y a pas de partage des lignes de données entre les STM32. Les GPIO39–42 restent libres pour JTAG externe ; les GPIO0/3/45/46 ne sont pas utilisés en raison du strapping. La variante DevKitC-1 doit être identifiée : la LED RGB est sur GPIO38 en v1.1 et GPIO48 sur la révision initiale.

Ce budget est une **réservation documentaire**, pas une validation du routage ni du pilote. Le support simultané des deux SPI maîtres doit être confirmé dans la version de framework réellement utilisée, ainsi que les fonctions alternatives FSPI, les états reset, les pulls, l'ESD, le signal-integrity et la charge des nets. Aucun pinout produit n'est gelé et aucun code n'est activé.

### Contrôleurs SPI2/SPI3 — vérification documentaire ESP-IDF

La documentation officielle ESP-IDF v4.4 pour ESP32-S3 confirme que SPI2 et SPI3 sont deux contrôleurs généralistes avec bus indépendants utilisables par l'application en mode maître. SPI0/SPI1 sont liés à la mémoire interne et ne sont pas concernés. La configuration PlatformIO du firmware vise Arduino 2.0.17 / ESP-IDF 4.4.7 ; la documentation de cette branche confirme donc la faisabilité architecturale de deux maîtres ESP32 indépendants vers les deux STM32G4.

Cela lève le doute sur le nombre de contrôleurs disponibles, mais pas sur les performances en fonctionnement simultané, la fréquence SPI, le DMA, le routage GPIO exact ni l'intégrité du PCB. Aucun pilote n'est encore instancié.
Référence : https://docs.espressif.com/projects/esp-idf/en/release-v4.4/esp32s3/api-reference/peripherals/spi_master.html.


## 15. Revue de disponibilité GPIO ESP32-S3

La matrice GPIO de l'ESP32-S3 permet de router les signaux d'entrée/sortie des périphériques vers des GPIO disponibles. Les affectations SPI proposées pour les deux STM32G4 sont donc réalisables au niveau du routage logique, même si les GPIO retenus ont des fonctions alternatives FSPI. Le futur pilote devra demander explicitement le routage par matrice/IO_MUX et vérifier les limites temporelles dans la configuration réelle ; cela ne constitue pas une validation de fréquence ou de débit.

Le budget candidat reste :
- UART1 hôte : GPIO17 TX, GPIO18 RX, GPIO15 RTS, GPIO16 CTS ;
- SPI2 vers STM32-A : GPIO7/8/9/10, READY/FAULT GPIO11/12 ;
- SPI3 vers STM32-B : GPIO13/14/21/1, READY/FAULT GPIO2/47 ;
- GPIO4/5/6 restent affectés au prototype TWAI/TX_GATE_N ;
- GPIO19/20 (USB natif), GPIO43/44 (UART0), GPIO35–37 (mémoire Octal N16R8), GPIO0/3/45/46 (strapping) et GPIO39–42 (réserve JTAG) ne sont pas réaffectés ;
- GPIO48 reste libre pour couvrir les deux révisions DevKitC-1, car la LED RGB est sur GPIO48 sur la révision initiale et GPIO38 sur v1.1.

Cette vérification confirme uniquement l'exposition et la disponibilité documentaire des GPIO sur la DevKitC-1. Elle ne confirme pas la révision physique de la carte, les pulls, les états reset, l'ESD, le signal-integrity, le DMA ou les performances simultanées. Les NSS doivent rester inactifs matériellement pendant le reset ; READY doit démarrer « non prêt » et FAULT dans l'état qui interdit l'admission. Les polarités, résistances et niveaux doivent être décidés dans le schéma avant le profil C++.

Le chemin de mise à jour isolé n'a pas de GPIO assigné : les environnements PlatformIO secure-update/integrity-update ne définissent pas `CD_UPDATE_ISOLATION_GPIO`. Le runtime reste donc non activé sans profil matériel explicite ; ne pas réutiliser arbitrairement une broche SPI/UART pour cette fonction.

Sources fabricant/SDK : datasheet ESP32-S3 v2.2, guide et schéma DevKitC-1 v1.1, guide GPIO ESP-IDF v4.4.3.


## 16. Correction NSS — éviter les glitches actifs-bas au démarrage

La revue du tableau 2-2 du datasheet ESP32-S3 v2.2 révèle que plusieurs GPIO du premier mapping (dont GPIO1 et GPIO10) peuvent produire un glitch bas typique d'environ 60 µs au démarrage. Comme les sélections NSS sont actives à l'état bas, ces deux GPIO ne doivent plus être utilisés directement comme NSS.

Le mapping candidat de la section 14 est remplacé par :

| Lien | SCK | MOSI | MISO | NSS_N | READY | FAULT_N |
|---|---:|---:|---:|---:|---:|---:|
| SPI2 → STM32-A | GPIO7 | GPIO8 | GPIO9 | GPIO47 | GPIO10 | GPIO11 |
| SPI3 → STM32-B | GPIO12 | GPIO13 | GPIO14 | GPIO21 | GPIO1 | GPIO2 |

GPIO21 et GPIO47 ne figurent pas dans la liste des broches à glitch de démarrage du tableau 2-2 et sont exposés sur J3. Les glitches bas possibles sur GPIO1/2 et GPIO7–14 restent compatibles avec les états sûrs retenus : READY actif haut (glitch bas = non prêt) et FAULT_N actif bas (glitch bas = défaut). Les deux NSS doivent avoir un rappel externe à l'état inactif ; les STM32 ne doivent accepter aucune transaction avant que READY et le framing aient été validés localement.

Les deux bus sont routés via la matrice GPIO, y compris SPI2 puisque son NSS n'utilise plus le CS0 IO_MUX natif GPIO10. Dans l'ESP-IDF v4.4.7 pour ESP32-S3, le pilote documente 40 MHz comme plafond général via matrice et 26 MHz pour le full-duplex via matrice. Il s'agit de limites documentaires du pilote, pas d'une fréquence garantie sur le PCB ; la fréquence réelle reste à définir après analyse des délais MISO et de l'intégrité des signaux.

La correction remplace la répartition GPIO antérieure, sans ajouter de profil C++, de runtime ou de test. L'interlock matériel STM32 reste l'autorité de sécurité.


Le helper STM32 `StmJ1979SpiPort::admitted()` impose déjà SPI esclave 2 lignes, 8 bits, MSB first, CPOL bas et première phase (mode SPI 0). Le futur maître ESP32 devra donc être configuré en mode 0 avec SCK au repos bas, sauf décision documentée de faire évoluer le contrat des deux côtés. Le helper n'est pas encore instancié dans le point d'entrée STM32G4 ; il ne valide pas le lien physique.

## État sûr du lien ESP32-S3 ↔ deux STM32G4 pendant reset

Le lien SBC ne possède aucune autorité directe sur les lignes SPI des STM32. Les sélections NSS_A_N (GPIO47) et NSS_B_N (GPIO21) restent inactives à l'état haut pendant reset et absence d'alimentation. Le datasheet ESP32-S3 v2.2 ne spécifie pas de pull interne au reset pour GPIO21/47 ; le circuit doit donc fournir les niveaux passifs nécessaires.

- NSS : rappel haut côté entrée STM32 et isolation/buffer avec tolérance à l'alimentation partielle (Ioff ou équivalent), désactivé matériellement au reset/brownout.
- READY : actif haut, rappel bas ; le STM32 ne l'affirme qu'après initialisation complète.
- FAULT_N : actif bas, rappel bas ; le STM32 ne lève le défaut qu'après autocontrôle et validation de l'interlock. Ne pas utiliser une sortie open-drain avec pull-up comme état de reset.
- SCK : repos bas (SPI mode 0), rappel bas côté STM32 ; MOSI peut également être rappelé bas. MISO reste haute impédance hors sélection.

Les valeurs de résistances, références de buffers, seuils, délais et séquencement d'alimentation restent à dimensionner au schéma. Les pulls ne remplacent pas les interverrouillages locaux. Aucun composant ni niveau de performance n'est encore qualifié.
