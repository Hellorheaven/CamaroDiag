# Journal CamaroDiagConnector — 31 décembre 2026

## Contrat matériel et firmware hôte rev-A4

- Relecture du journal principal `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`, de la spécification `connectors/hardware/rev-a4-sbc-host-connector-spec.md` et de l'état documentaire de `connectors/README.md`.
- Création de `connectors/hardware/rev-a4-host-firmware-contract.md`.
- Formalisation des rôles : SBC facultative, ESP32-S3 courtier de session hôte, STM32G4 et interverrouillages comme autorité matérielle ; une seule session maître ; aucune autorité de sortie automobile confiée à l'ESP32-S3.
- Ajout du tableau fonctionnel des contacts du faisceau et des règles d'assemblage usine. La numérotation des cavités Micro-Fit n'est volontairement pas inventée : les vues d'accouplement, le repère de cavité 1 et les tableaux Molex restent à confirmer avant gel.
- Définition documentaire de l'automate ESP32-S3 (BOOT_SAFE, DISCOVERY, HOST_PRESENT, SESSION_GRANTED, REQUEST_PENDING, SESSION_CLOSING, FAULT_LOCKED), des familles de messages et des réactions à perte de liaison. Le protocole binaire hôte reste à spécifier ; CD/1 découverte et CJ/1 preuves restent séparés.
- Commit : `31527be2c741fcec261ac03089fdf31343892b7d` — `docs(hardware): define host link and firmware session contract`.
- Aucun code firmware modifié, aucun schéma KiCad/PCB créé, aucune empreinte ou cavité gelée, aucun achat, build, test, CI, essai matériel ou commande ECU exécuté.
- Suite : vérifier les dessins et accouplements Molex, établir le plan de cavités avec vues orientées, puis spécifier les trames binaires (longueur maximale, séquence, CRC, codes d'erreur, timeout) avant toute implémentation ESP32-S3.

## Complément — vérification documentaire Molex

- Consultation du dessin fabricant Molex SD-43025-002 (famille 43025, double rangée, 2 à 24 circuits).
- Le dessin confirme que le réceptacle 43025 s'accouple avec les headers 43045 et utilise les contacts femelles 43030 ou 46235 ; le tableau des variantes donne 43025-2010 pour 20 circuits. Cela confirme la cohérence de famille du candidat 43045-2013 / 43025-2010 / 43030-0001, sans remplacer la vérification des dessins spécifiques et de l'empreinte.
- Le dessin identifie le circuit 1 par une nervure ou un symbole « 1 » selon l'outillage et montre les positions 1/2 sur la vue deux circuits. La table complète contact 2×10 ↔ cavité 1–20 n'est pas encore gelée ; il faut encore rapprocher les vues orientées du connecteur 20 voies et du header accouplé.
- Référence fabricant consultée : https://www.molex.com/content/dam/molex/molex-dot-com/products/automated/en-us/salesdrawingpdf/430/43025/430251210_sd.pdf
- Mise à jour du contrat matériel/firmware, commit `4ab68b13ce221bfd291c00f06eb5772b3b25c21e`.
- Aucun code firmware, schéma, PCB ou test matériel ajouté/exécuté.

## Suite — plan de cavités et audit firmware hôte

- Dessins Molex examinés : SD-43025-002 (réceptacle 43025-2010, 20 circuits), SD-43045-005 (header vertical traversant, 20 circuits, finitions A/B/C/D) et SD-43030-XXXX (contacts femelles).
- Correction importante de nomenclature : le header 43045-2013 est en finition B (or sélectif 0,381 µm côté contact, étain côté queue). Le terminal 43030-0001 est étamé côté contact ; il est écarté pour cette combinaison. Le terminal 43030-0002 est en finition B or sélectif 0,381 µm côté contact, étain côté sertissage, 20–24 AWG, et constitue le nouveau candidat cohérent. Le boîtier 43025-2010 accepte les contacts femelles de la série 43030.
- Repérage Molex établi sur les vues fabricants : côté face d'accouplement du boîtier câble, rangée basse 1→10 de gauche à droite et rangée haute 11→20 de gauche à droite ; côté composants du header PCB, les deux rangées sont vues en miroir. Le contrat établit une correspondance cavité N ↔ contact logique 2×10 N. L'orientation physique du connecteur 2×10 côté base reste ouverte car sa référence n'est pas encore sélectionnée.
- Audit du firmware existant : `host_interface_policy.h` et `host_session_arbiter.h` existent déjà avec une politique d'admission et une propriété exclusive par génération. Ils ne gèrent pas encore heartbeat/bail temporel, déconnexion ou protocole de transport, ne font aucune E/S matérielle et ne sont pas intégrés dans le `main.cpp` de découverte USB. Le fichier de test natif dédié existe mais n'a pas été exécuté.
- Mise à jour de `rev-a4-sbc-host-connector-spec.md` et `rev-a4-host-firmware-contract.md`.
- Aucune compilation, aucun test, aucune CI, aucun achat, aucune fabrication ni essai matériel réalisés.
- Prochaine étape : figer le choix mécanique du connecteur 2×10 côté base et dessiner le faisceau avec les deux vues d'accouplement ; côté firmware, concevoir l'intégration du broker à partir de l'arbitre existant sans exposer de commandes de sortie matérielle et sans déclarer les transports non implémentés.

## Décision de connectique A4 — clarification du format 2×10

- Clarification de la nomenclature : le 2×10 est le format logique 20 contacts, et le connecteur physique standard côté base est désormais le Micro-Fit 3.0 20 voies au pas de 3,00 mm. La proposition antérieure 2×10 au pas 2,54 mm est remplacée ; le header empilable Pi 2×20 au pas 2,54 mm reste, lui, le connecteur GPIO propre au Raspberry Pi.
- Couple documentaire sélectionné : header PCB 43045-2013 finition B, boîtier câble 43025-2010, contacts femelles 43030-0002 finition B. Les deux surfaces de contact sont en or sélectif 0,381 µm ; les terminaisons restent étamées. Le terminal 43030-0001 étamé n'est plus retenu.
- Les vues fabricant établissent l'orientation : face d'accouplement du réceptacle, rangée basse 1–10 et rangée haute 11–20 de gauche à droite ; vue côté composants du header PCB, miroir horizontal. Correspondance cavité ↔ contact logique 1:1.
- Mise à jour des deux spécifications A4 pour lever la contradiction de pas mécanique et préciser la sélection du connecteur.
- Le connecteur est sélectionné au niveau documentaire, pas encore intégré dans un boîtier ou une empreinte KiCad. Aucune fabrication, achat, build, test ou validation physique.

## Protocole hôte CH/1 — spécification de trame et session

- Création de `connectors/protocol/host-link-ch1.md`.
- Définition d'une encapsulation binaire indépendante de CD/1 et CJ/1 : magic CH, version, type, flags réservés, Session ID volatil, séquence par direction, payload borné à 256 octets et CRC32 compatible avec l'implémentation existante.
- Définition des familles HELLO/capacités, authentification (raccordement au mécanisme approuvé requis), admission de session, heartbeat/bail, REQUEST/RESPONSE, CANCEL, fermeture, confirmation SAFE_STOPPED et défaut/récupération.
- Sémantique précisée : Session ID et CRC ne sont pas des secrets ; aucune reprise automatique ; résultat de requête inconnu après perte de transport ; aucun opcode générique de GPIO, alimentation, gate ou bus brut.
- Aucun GPIO UART ESP32-S3 n'est assigné. Le profil de carte utilise déjà GPIO4/5/6 pour TWAI/TX gate et l'USB natif conserve ses broches dédiées ; l'affectation UART attend la vérification du schéma exact et des fonctions de boot/strapping.
- Le protocole est une spécification proposée, non intégrée au runtime. Aucun code CH/1, runtime UART, authentification hôte, service SBC, compilation ou test n'a été ajouté/exécuté.
- Commit : `f6c98872340c0c848d544b055ea71610e1d26f4a`.
- Suite : vérifier le schéma fabricant exact de la carte ESP32-S3 N16R8 et les GPIO disponibles, puis établir une revue d'architecture de la liaison UART/RTS/CTS et des niveaux électriques avant toute implémentation CH/1.

- Mise en cohérence du contrat matériel/firmware rev-A4 avec la spécification CH/1 (lien relatif vers `connectors/protocol/host-link-ch1.md`) ; commit `662f4784cb4b03f49b8a85cdaffa0d08a401a4c5`.

## Affectation GPIO UART candidate — audit DevKitC-1 N16R8

- Lecture du profil ESP32-S3 et du pilote TWAI : GPIO4 (TWAI TX), GPIO5 (TWAI RX) et GPIO6 (TX_GATE_N) sont déjà affectés dans le profil de bring-up ; ils ne sont pas réutilisés pour l'hôte SBC.
- Consultation de la documentation fabricant Espressif du DevKitC-1 v1.1 : le N16R8 est le module WROOM-1 16 Mo flash / 8 Mo PSRAM ; GPIO17 expose U1TXD, GPIO18 U1RXD ; GPIO15/16 sont disponibles sur J1 avec fonctions alternatives XTAL_32K_P/N ; GPIO19/20 servent à l'USB natif ; GPIO43/44 à l'UART0 du pont USB-série ; GPIO35–37 sont utilisés par la mémoire Octal sur N16R8.
- Proposition documentaire non gelée : UART1 TX=GPIO17 vers HOST_RX, RX=GPIO18 depuis HOST_TX ; RTS=GPIO15 vers HOST_CTS ; CTS=GPIO16 depuis HOST_RTS. L'inversion RTS/CTS est explicitée depuis le point de vue SBC. GPIO15/16 ne doivent pas être utilisés si une horloge externe 32,768 kHz est ajoutée.
- Cette proposition évite les broches TWAI/gate, USB natif, UART0 de programmation et mémoire Octal. Elle doit encore être confrontée au schéma exact de la révision DevKitC-1, au pin-mux SPI vers les deux STM32G4, READY/FAULT, aux charges des GPIO, aux états de reset, protections et au mapping du pilote UART.
- Mise à jour documentaire des deux contrats matériels/firmware. Aucun GPIO n'est encore ajouté au profil C++, aucun runtime CH/1 ni service Linux UART n'est intégré.
- Source fabricant : https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html
- Aucun build, test, CI, achat, fabrication ou essai matériel exécuté.
- Suite : vérifier le schéma de la révision exacte du DevKitC-1 et la répartition des GPIO ESP32-S3 avec les deux liaisons SPI STM32G4 avant de geler le pinout ; ensuite seulement, définir les constantes de profil et commencer le transport UART/CH/1.

- Vérification complémentaire du schéma officiel Espressif SCH_ESP32-S3-DevKitC-1_V1.1_20221130.pdf : GPIO15/16/17/18 sont exposés sur J1 ; GPIO15/16 sont reliés directement au module sans charge fonctionnelle intermédiaire identifiée sur la révision v1.1 ; CP2102N sur U0TXD/U0RXD (GPIO43/44), USB natif sur GPIO19/20 et LED RGB v1.1 sur GPIO38.
- Le candidat UART1 GPIO17/18 + RTS/CTS GPIO15/16 est donc cohérent au niveau documentaire pour la DevKitC-1 v1.1, sous réserve de ne pas monter de cristal 32,768 kHz sur GPIO15/16 et de confirmer la révision réelle. Cela ne valide pas encore la carte produit ni le pin-mux SPI vers les deux STM32G4.
- Référence fabricant : https://dl.espressif.com/dl/schematics/SCH_ESP32-S3-DevKitC-1_V1.1_20221130.pdf

## Budget GPIO ESP32-S3 pour deux liens STM32G4

- Relecture de rev-a4-dual-stm32g4-resource-allocation.md : chaque STM32G4 utilise SPI1 sur PA4–PA7 avec NSS indépendant, plus READY et FAULT séparés. Le point d'entrée ESP32-S3 n'instancie actuellement aucun SPI inter-MCU ; aucun pin-mux ESP32 n'est donc déjà engagé pour ces liens.
- Consultation du pinout officiel DevKitC-1 v1.1 : GPIO1/2, GPIO7–14, GPIO21 et GPIO47/48 sont exposés ; GPIO19/20 USB natif, GPIO43/44 UART0, GPIO35–37 mémoire Octal N16R8 ; GPIO0/3/45/46 strapping ; GPIO39–42 conservés comme réserve JTAG externe. La LED RGB diffère selon révision : GPIO38 sur v1.1, GPIO48 sur révision initiale.
- Réservation documentaire candidate : STM32-A sur SPI2 avec SCK/MOSI/MISO/NSS GPIO7/8/9/10, READY/FAULT GPIO11/12 ; STM32-B sur SPI3 avec SCK/MOSI/MISO/NSS GPIO13/14/21/1, READY/FAULT GPIO2/47. Les deux liens sont entièrement distincts ; GPIO48 reste libre.
- Le budget complète le candidat UART1 GPIO17/18/15/16 et le TWAI/gate GPIO4/5/6 du profil existant. Ce n'est pas encore un pinout gelé : vérifier fonctions alternatives FSPI, révision exacte de carte, états au reset, pulls, ESD, intégrité des signaux et support simultané des deux contrôleurs SPI en mode maître dans la version ESP-IDF retenue.
- Mise à jour des contrats matériel/firmware et de l'interconnexion Linux. Aucun code C++ modifié, aucun runtime SPI/UART/CH/1 activé.
- Aucun build, test, CI, achat, fabrication ou essai matériel exécuté.
- Prochaine étape : confirmer le support simultané SPI2/SPI3 dans la version ESP-IDF réellement fournie par PlatformIO, puis établir les états électriques et les composants d'adaptation/protection avant de créer le profil GPIO firmware.

- Vérification de la documentation Espressif ESP-IDF v4.4 pour ESP32-S3 : SPI2 et SPI3 sont deux contrôleurs généralistes avec bus indépendants utilisables en mode maître ; SPI0/SPI1 sont réservés à la mémoire interne. La configuration PlatformIO actuelle vise Arduino 2.0.17 / ESP-IDF 4.4.7 : le principe d'un contrôleur maître indépendant par STM32 est donc cohérent au niveau API/documentation.
- Le point bloquant n'est plus la disponibilité de deux contrôleurs SPI, mais la vérification des GPIO via matrice, du mode/format exact, des limites de fréquence, du DMA et des performances simultanées. Aucun pilote n'est instancié, aucune compilation ni mesure n'est effectuée.
- Référence : https://docs.espressif.com/projects/esp-idf/en/release-v4.4/esp32s3/api-reference/peripherals/spi_master.html.


## Revue du pin-mux et des états de reset ESP32-S3

- Relecture du worklog complet, du contrat hôte rev-A4, de l'allocation des deux STM32G4, de l'interconnexion Linux et du profil ESP32-S3 N16R8.
- Vérification du `platformio.ini` réellement présent sous `connectors/firmware/esp32s3/` : plateforme `espressif32 @ 6.12.0`, Arduino, commentaires de verrouillage Arduino 2.0.17 / ESP-IDF 4.4.7. Correction de chemin : le fichier n'est pas à la racine du dépôt.
- Vérification du point d'entrée `main.cpp` et du runtime de mise à jour : aucune valeur `CD_UPDATE_ISOLATION_GPIO` n'est définie dans les environnements secure-update/integrity-update. Ces chemins ne doivent pas être considérés comme opérationnels avec le profil générique ; aucun GPIO d'isolation ne peut être inventé ou pris sur le budget SPI/UART.
- Revue du datasheet ESP32-S3 v2.2 et de la documentation GPIO ESP-IDF v4.4 : la matrice GPIO permet de router les entrées et sorties périphériques sur les GPIO disponibles. Les lignes SPI candidates restent donc possibles malgré leurs fonctions alternatives FSPI, mais le futur pilote devra configurer explicitement la matrice et ne pourra déduire aucune fréquence maximale ou performance.
- Confirmation du plan de broches DevKitC-1 : GPIO7–14 exposés sur J1 ; GPIO1/2, GPIO21 et GPIO47 exposés sur J3 ; GPIO48 reste libre pour couvrir la révision initiale (LED RGB sur GPIO48) et v1.1 (LED RGB sur GPIO38). GPIO0/3/45/46 restent exclus (strapping), GPIO19/20 USB natif, GPIO43/44 UART0, GPIO35–37 mémoire Octal N16R8, GPIO39–42 réserve JTAG.
- Confirmation que GPIO15/16 peuvent rester candidats RTS/CTS, sous condition d'absence de cristal externe 32,768 kHz sur XTAL_32K_P/N.
- Ajout des conditions de reset à formaliser au schéma : NSS maintenus inactifs par résistances externes ; READY par défaut non prêt ; FAULT par défaut bloquant ; état de repos SCK fixé après choix CPOL/CPHA ; MISO inactif hors sélection ; pulls externes et interlock local, sans dépendance exclusive aux pulls internes.
- Mise à jour documentaire de `rev-a4-host-firmware-contract.md` et `rev-a4-linux-bridge-interconnect.md`. Aucun profil C++ ou runtime UART/SPI/CH/1 modifié.
- Aucune compilation, aucun test, aucune CI, aucun achat, aucune fabrication ni essai matériel exécuté.
- Sources : Espressif ESP32-S3 datasheet v2.2 ; DevKitC-1 guide/schéma v1.1 ; ESP-IDF GPIO guide v4.4.3.
- Suite : identifier la révision physique exacte de la DevKitC-1 retenue et produire le schéma de reset/pulls/ESD des deux NSS, READY/FAULT et UART avant de figer les constantes GPIO ; ne pas démarrer le transport tant que ce contrat électrique n'est pas défini.


## Correction NSS — prise en compte des glitches de démarrage ESP32-S3

- Nouvelle lecture du tableau 2-2 du datasheet ESP32-S3 v2.2 : GPIO1 et GPIO10, utilisés comme NSS dans le premier mapping, présentent un glitch bas typique d'environ 60 µs au démarrage. Comme NSS est actif bas, le mapping précédent est rejeté pour éviter une sélection parasite pendant reset.
- Déplacement des deux NSS vers GPIO47 (STM32-A) et GPIO21 (STM32-B), exposés sur J3 et non listés dans les broches à glitch de démarrage.
- Nouveau budget candidat : SPI2-A SCK/MOSI/MISO/NSS = GPIO7/8/9/47, READY/FAULT_N = GPIO10/11 ; SPI3-B SCK/MOSI/MISO/NSS = GPIO12/13/14/21, READY/FAULT_N = GPIO1/2.
- Les glitches bas possibles sur GPIO1/2 et GPIO7–14 sont compatibles avec READY actif haut (reste non prêt) et FAULT_N actif bas (reste en défaut). Les deux NSS gardent des pulls externes vers l'état inactif ; les STM32 n'acceptent pas de transaction avant validation locale de READY et du framing.
- Conséquence de performance : les deux bus sont routés via GPIO Matrix, y compris SPI2 car son NSS ne peut plus utiliser le CS0 IO_MUX GPIO10. ESP-IDF v4.4.7 documente 40 MHz comme limite générale matrice et 26 MHz en full-duplex matrice. Ce sont des plafonds du pilote, pas une fréquence garantie sur le PCB ; aucune vitesse d'exploitation n'est fixée.
- Correction documentaire du mapping dans l'allocation des ressources, le contrat hôte et l'interconnexion Linux. Aucun code C++ modifié, aucun profil GPIO gelé, aucun runtime ajouté.
- Aucun build, test, CI, achat, fabrication ou essai matériel exécuté.
- Sources : datasheet Espressif ESP32-S3 v2.2, tableau 2-2 et fonctions IO_MUX ; guide DevKitC-1 v1.1 ; ESP-IDF v4.4.7 ESP32-S3 SPI Master Driver.
- Suite : vérifier le comportement électrique de NSS sur GPIO21/47 au reset et définir les pulls externes, les états READY/FAULT et le mode SPI avant de créer le profil C++.


## Vérification du mode SPI déjà exigé par le helper STM32

- Lecture de `stm32g4/src/j1979_spi_port.cpp` et `j1979_spi_port.h` : `StmJ1979SpiPort::admitted()` exige SPI esclave 2 lignes, 8 bits, MSB first, CPOL bas et CPHA première transition, soit mode SPI 0.
- Le mode 0 confirme un SCK au repos bas, cohérent avec les glitches bas transitoires documentés sur GPIO7–14 ; les NSS restent déplacés vers GPIO21/47, hors de la liste des glitches de démarrage.
- Le helper SPI n'est toujours pas instancié dans `stm32g4/src/main.cpp`, qui reste en bring-up inerte et broches en entrée. Cette lecture ne prouve aucune liaison SPI fonctionnelle.
- Aucun changement de code, build, test ou CI.

## Contrat électrique de reset des deux liens SPI ESP32-S3 ↔ STM32G4

- Relecture du worklog, de l'allocation GPIO, du contrat hôte, du profil C++ ESP32-S3 N16R8, du platformio.ini et du main.cpp ESP32-S3 sur chore/unified-ci.
- Confirmation que PlatformIO est épinglé à espressif32 @ 6.12.0, framework Arduino, et que les environnements génériques d'update ne définissent pas CD_UPDATE_ISOLATION_GPIO. Aucune broche d'isolation n'est inventée ou réutilisée.
- Consultation du tableau « Pin Settings — At Reset » du datasheet ESP32-S3 v2.2 : GPIO21 et GPIO47 n'ont pas de pull interne spécifié au reset. Ils doivent être traités comme haute impédance ; le niveau NSS inactif ne peut pas dépendre du firmware. Le guide matériel Espressif recommande de définir les états des GPIO après reset et de traiter les entrées flottantes.
- Définition documentaire des états passifs attendus : NSS actif bas rappelé haut côté STM32 ; READY actif haut rappelé bas ; FAULT_N actif bas rappelé bas et levé activement par le STM32 seulement après autocontrôle ; SCK mode 0 rappelé bas ; MISO haute impédance hors sélection.
- Ajout d'une exigence d'isolation/buffer Ioff ou équivalent entre domaines ESP32 et STM32 pour prévenir le back-power lors d'alimentations indépendantes. L'activation doit être inhibée matériellement pendant reset/brownout. Composant, logique d'activation, valeurs de résistances et dimensionnement restent ouverts au schéma.
- Fichiers modifiés : connectors/hardware/rev-a4-dual-stm32g4-resource-allocation.md, connectors/hardware/rev-a4-host-firmware-contract.md, connectors/hardware/rev-a4-linux-bridge-interconnect.md et ce journal.
- Aucun code C++, aucun schéma KiCad/PCB, aucun achat, aucune fabrication, aucun build, test, CI ou essai matériel. Aucun accès aux sorties ECU.
- Prochaine étape : sélectionner une topologie de buffer/isolation compatible 3,3 V et alimentation partielle, puis calculer les pulls et la logique d'enable à partir des seuils VIH/VIL, fuites, capacités et séquencement d'alimentation. Ne pas figer le profil GPIO C++ avant cette revue.
