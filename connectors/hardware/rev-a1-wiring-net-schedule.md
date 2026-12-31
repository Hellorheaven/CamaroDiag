# CamaroDiagConnector Rev A1 — net schedule module et PCB

<badge>Base de saisie CAO — non fabricable</badge>

Complément au registre pinout/BOM Rev A1 : affectations candidates du module ESP32-S3-WROOM-1, noms de nets canoniques, classes de routage et séparation des broches physiques confirmées des signaux de sécurité encore à allouer.

## USB natif ESP32-S3
- USB D− = GPIO19 (broche 13 du module WROOM-1).
- USB D+ = GPIO20 (broche 14 du module WROOM-1).
- USB_DP et USB_DM restent les noms canoniques de nets ; protection ESD près du connecteur, paire 90 Ω différentiel ±10 % selon guide Espressif, plan de référence continu.
- Cette affectation corrige l'inversion présente dans les documents Rev A, Rev A1 et le registre pinout/BOM. Source : ESP32-S3-WROOM-1/WROOM-1U Datasheet v1.8.

## SPI hôte — mapping candidat ESP32-S3-WROOM-1
| Net | GPIO | Broche module | Direction ESP32 | Destination |
|---|---:|---:|---|---|
| CD_SPI_SCK | GPIO12 | 20 | sortie | STM32 PA5 / SPI1_SCK |
| CD_SPI_MOSI | GPIO11 | 19 | sortie | STM32 PA7 / SPI1_MOSI |
| CD_SPI_MISO | GPIO13 | 21 | entrée | STM32 PA6 / SPI1_MISO |
| CD_SPI_CS_N | GPIO10 | 18 | sortie | STM32 PB6 / NSS monitor |

Ce mapping reprend les GPIO du banc Rev A0, transposés sur les numéros de pads du module WROOM-1. Il reste candidat : vérifier module exact, boot/straps, périphériques utilisés et composition finale du firmware.

## STM32G474RET6 — mapping prototype
| Net | Port/pin | Pin LQFP64 | Fonction |
|---|---|---:|---|
| CD_SPI_SCK | PA5 | 19 | AF5 SPI1_SCK |
| CD_SPI_MISO | PA6 | 20 | AF5 SPI1_MISO |
| CD_SPI_MOSI | PA7 | 21 | AF5 SPI1_MOSI |
| CD_CAN_H_RXD | PA11 | 45 | AF9 FDCAN1_RX |
| CD_CAN_H_TXD | PA12 | 46 | AF9 FDCAN1_TX |
| CD_SPI_CS_N | PB6 | 59 | GPIO surveillance NSS |

Références : ST DS12288 Rev 6 et NUCLEO-G474RE MB1367 Rev C05. Cette affectation concerne le prototype LQFP64, pas une autre référence/package.

## Signaux matériels à ne pas allouer arbitrairement
| Net | Source/destination fonctionnelle | Broche physique |
|---|---|---|
| CD_SPI_READY | STM32 vers ESP32 | TBD |
| CD_HOST_ALIVE | ESP32 vers superviseur watchdog | TBD |
| CD_STM_ALIVE | STM32 vers superviseur watchdog | TBD |
| CD_TX_ALLOW_REQ | STM32 vers superviseur | TBD |
| CD_RECOVERY_LATCH | superviseur / verrou défaut | TBD |
| CD_TX_ALLOW / CD_TX_INHIBIT | superviseur vers gates transceivers | TBD |
| CD_POWER_GOOD | superviseur rails | TBD |

Le contrat logique fail-safe de l'interlock est documenté dans rev-a1-electrical-design.md. Ces signaux ne doivent pas être reliés à des GPIO libres : propriétaires, directions, polarités, délais et états reset/brown-out doivent être établis avant allocation.

## Classes de nets PCB
| Classe | Nets | Contraintes |
|---|---|---|
| USB_FS_DIFF | USB_DP, USB_DM | 90 Ω diff ±10 %, ESD au connecteur, paire continue |
| CAN_DIFF | OBD_CAN_H, OBD_CAN_L | appariement et impédance selon stack-up fabricant, protection près DLC |
| SWCAN | OBD_SWCAN, SWCAN_LOAD_NETWORK | voie séparée HS-CAN, réseau d'application NCV7356 |
| SPI_LOGIC | CD_SPI_* | 3,3 V commun confirmé ou translateur directionnel ; CS et READY distincts |
| POWER_VBAT | VBAT_IN, VBAT_PROTECTED | largeur cuivre/thermique calculées selon courant/température |
| POWER_LOGIC | +5V_SYS, +3V3_SYS, +5V_CAN | découplage local, retour courant contrôlé |
| SAFETY_CTRL | TX_ALLOW, TX_INHIBIT, POWER_GOOD, heartbeats | éloignés des nœuds de commutation, aucun point de test de bypass |

Ne pas figer largeur de pistes, clearance, empilage, épaisseur cuivre ou valeurs de protection avant sélection MPN, calcul courant/thermique et retour du fabricant PCB.

## Découpage CAO recommandé
1. 01_DLC_PROTECTION : J_OBD, protection, transceivers HS-CAN/SWCAN.
2. 02_POWER_SUPERVISOR : VBAT, protections, rails, watchdog, interlock TX.
3. 03_ESP32_USB : module, USB-C, ESD, boot/reset/debug, SPI master.
4. 04_STM32_SPI_FDCAN : MCU, clock/reset/debug, SPI slave, FDCAN.
5. 05_BENCH_PORT : port banc distinct, VREF sense, limitation et coupure cible.

Les symboles/empreintes doivent provenir des bibliothèques fabricants et être contrôlés contre les MPN exacts. Aucun fichier KiCad, footprint, ERC/DRC ou routage PCB n'est créé par ce registre.
