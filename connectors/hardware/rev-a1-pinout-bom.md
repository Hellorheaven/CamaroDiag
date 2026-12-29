# CamaroDiagConnector Rev A1 — nomenclature de câblage et registre BOM

**Statut :** dossier de conception préliminaire historique, non fabricable. Le périmètre DLC multi-réseaux est supersédé par `rev-a2-j2534-gmlan-architecture.md`. Ce document transforme les nets fonctionnels de `rev-a1-electrical-design.md` et le banc `rev-a0-bench.md` en nomenclature de raccordement vérifiable. Il sépare strictement le câblage du prototype Nucleo/DevKit des allocations de la future carte autonome.

## 1. Règles d'interprétation

- Les références de broches indiquées comme « prototype » sont celles du matériel de développement décrit dans Rev A0 et ne sont pas des empreintes ou numéros de pads du PCB final.
- Les nets `CD_*` sont des noms logiques. Ils ne constituent pas une affectation GPIO de production.
- `TBD` signifie qu'aucune connexion physique ne doit être dessinée ou routée avant décision et vérification.
- Les liaisons DLC décrivent les fonctions normalisées candidates du connecteur. La présence d'une ligne sur une broche OBD ne prouve pas qu'elle soit câblée ou active sur chaque Camaro/millésime/marché.
- Aucun net de puissance cible n'est relié au VBUS USB. Les sorties de transmission restent inhibées matériellement au reset et en défaut.

## 2. Interconnexion numérique — prototype de banc documenté Rev A0

| Net | ESP32-S3-DevKitC-1 v1.1 | TXU0304PWR (U1) | NUCLEO-G474RE / STM32G474RET6 | Direction |
|---|---|---|---|---|
| `CD_SPI_SCK` | J1-18 / GPIO12 | A1 pin 2 → B1Y pin 13 | PA5 / LQFP64 pin 19 / AF5 SPI1_SCK | ESP32 → STM32 |
| `CD_SPI_MOSI` | J1-17 / GPIO11 | A2 pin 3 → B2Y pin 12 | PA7 / LQFP64 pin 21 / AF5 SPI1_MOSI | ESP32 → STM32 |
| `CD_SPI_MISO` | J1-19 / GPIO13 | B4 pin 10 → A4Y pin 5 | PA6 / LQFP64 pin 20 / AF5 SPI1_MISO | STM32 → ESP32 |
| `CD_SPI_CS_N` | J1-16 / GPIO10 | A3 pin 4 → B3Y pin 11 | PB6 / LQFP64 pin 59 / GPIO monitor NSS | ESP32 → STM32 |
| `CD_XCVR_OE` | J1-4 / GPIO4 (banc uniquement) | OE pin 8 | pull-down 10 kΩ côté banc | ESP32 → U1 |
| `+3V3_ESP` | J1-1 / 3V3 | VCCA pin 1 | — | alimentation logique A |
| `+3V3_STM` | rail Nucleo 3V3 | VCCB pin 14 | rail 3V3 Nucleo | alimentation logique B |
| `GND_LOGIC` | J1-22 / GND | GND pin 7 | GND Nucleo | référence commune du banc |

**Limites connues :** le prototype A0 ne raccorde pas READY, IRQ ni heartbeat. Le runtime de production attend des interfaces de Board et des interlocks qui ne sont pas qualifiés par ce seul câblage. Ne pas ajouter de fil READY/IRQ en choisissant une GPIO libre au hasard. Le TXU0304 du banc n'est pas automatiquement retenu pour la carte de production.

## 3. Bus véhicule — raccordement fonctionnel du DLC

| DLC J_OBD | Net | Bloc de destination | Exigence de schéma |
|---:|---|---|---|
| 1 | `OBD_SWCAN` | protection SWCAN → transceiver SWCAN dédié | aucun lien avec le transceiver HS-CAN |
| 4 | `OBD_CHASSIS_GND` | référence châssis / protection d'entrée | jonction à la masse signal à décider après étude CEM |
| 5 | `OBD_SIGNAL_GND` | référence signal | ne pas supposer que la liaison à pin 4 est sans effet CEM |
| 6 | `OBD_CAN_H` | protection HS-CAN → transceiver HS-CAN | paire avec pin 14 ; pas de terminaison 120 Ω permanente |
| 14 | `OBD_CAN_L` | protection HS-CAN → transceiver HS-CAN | paire avec pin 6 |
| 16 | `VBAT_IN` | fusible/eFuse et protection automobile → pré-régulateur | aucune liaison directe vers 5 V, 3V3 ou VREF |
| 2 | `OBD_J1850_VPW` / Class 2 selon usage | interface VPW dédiée, sans présumer l'équivalence Class 2 | à confirmer par schéma OEM |
| 3 / 11 | `OBD_CAN_C_*` | voie CAN différentielle indépendante, routable selon configuration | ne pas traiter comme SWCAN |
| 7 / 15 | `OBD_KLINE` / `OBD_LLINE` | PHY K-Line et driver L-Line éventuel | haute impédance hors session |
| 10 | `OBD_J1850_PWM_N` | seconde ligne du PHY PWM | selon J2534-1 |
| 12 / 13 | `OBD_CHASSIS_CAN_H/L` | transceiver HS-CAN indépendant | voie chassis, si présente sur véhicule |
| 8 / 9 | `NC` par défaut | réservées/haute impédance | ressources programmables uniquement selon standard et périmètre retenu |

Le mapping DLC doit être comparé au schéma électrique GM correspondant exactement au millésime et au marché de la Camaro avant de déclarer les voies actives. La pin 1 est traitée comme candidate SWCAN, non comme preuve que tous les véhicules ciblés l'utilisent.

## 4. Connecteur USB-C et domaines d'alimentation

| Contact/fonction | Net | Destination / règle |
|---|---|---|
| D− | `USB_DM` | ESP32-S3 USB natif GPIO19 ; protection ESD près du connecteur |
| D+ | `USB_DP` | ESP32-S3 USB natif GPIO20 ; paire 90 Ω différentielle selon guide Espressif |
| VBUS | `USB_VBUS_SENSE` | détection protégée ; pas de liaison directe vers VBAT_IN ou VREF_BENCH |
| CC1 / CC2 | `USB_CC1` / `USB_CC2` | réseau de rôle périphérique à déterminer selon contrôleur/port retenu |
| Blindage | `USB_SHIELD` | stratégie de raccordement châssis à définir après étude CEM |

Rails à maintenir distincts dans le schéma :
- `VBUS_USB` : alimentation amont USB uniquement.
- `VBAT_IN` : alimentation DLC/banc, après protection.
- `+5V_SYS`, `+3V3_SYS` : rails système régulés.
- `+5V_CAN` : alimentation transceiver uniquement si la variante exacte l'exige.
- `VREF_BENCH` / `TARGET_VCC_SW` : sortie cible mesurée, limitée et coupée matériellement par défaut.

## 5. Registre BOM — candidats et décisions ouvertes

| Fonction | Référence candidate documentée | État | Décision nécessaire avant achat/CAO |
|---|---|---|---|
| MCU hôte | ESP32-S3 module / DevKitC-1 N8R8 pour banc | candidat | choisir le module de production, flash/PSRAM, antenne, RF keepout et connectique |
| MCU temps réel | STM32G474RET6 (LQFP64) | candidat de prototype | confirmer package, clock, debug, disponibilité et conflits AF |
| Adaptation SPI prototype | TXU0304PWR | banc A0 uniquement | revoir directions, OE, états hors tension et rétro-alimentation pour le produit |
| Transceiver HS-CAN | TCAN1042VDRQ1 / famille TCAN1042V-Q1 | candidat | figer suffixe, VCC/VIO, STB, protections externes, température et footprint |
| Transceiver SWCAN | NCV7356D1R2G (SOIC-8) | candidat documentaire | confirmer MPN/boîtier, réseau LOAD/CANH, modes, VBAT et protections |
| Protection ESD HS-CAN | TI ESD2CANFD36-Q1 DBZ/SOT-23-3 (MPN candidat ESD2CANFD36QDBZRQ1) | candidat datasheet identifié | confirmer suffixe de commande/empreinte, placement, retour GND et coordination avec protection de surtension ; ne protège pas contre load-dump |
| Protection SWCAN | réseau onsemi NCV7356 + protection dédiée de son circuit d'application | candidat documentaire | conserver rev-a1-swc-can-sheet.md ; confirmer ESD/capacité et coordination transitoire |
| Protection DLC / transitoires VBAT | TVS automobile et protection d'entrée à sélectionner séparément | non sélectionné | tension de service, capacité, énergie impulsionnelle, polarité, load-dump et qualification |
| Protection inversion / surtension | contrôleur de protection ou eFuse automobile à sélectionner | non sélectionné | plage VBAT, reverse battery, load dump, courant, dissipation et défauts |
| Pré-régulateur VBAT → SYS | buck automobile à sélectionner | non sélectionné | plage d'entrée transitoire, puissance, rendement, EMI, thermique |
| Superviseur / interlock TX | architecture indépendante à détailler | non sélectionné | état sûr hardware, seuils, délais, indépendance MCU et preuve de coupure |
| USB-C / ESD | connecteur et protection à sélectionner | non sélectionné | rôle USB device, CC, VBUS sense, capacité ESD et contraintes layout |
| Connecteur J_OBD | DLC 16 broches | mécanique à choisir | courant pin 16, tenue mécanique, contact plating et certification fournisseur |
| Connecteur J_BENCH | connecteur détrompé multi-voies | non sélectionné | brochage, courant, tension, détrompage et impossibilité d'inversion |

Aucune valeur passive, TVS, fusible, inductance, résistance de rappel ou empreinte n'est proposée sans calcul et fiche technique de la variante exacte. La BOM n'est donc pas une liste d'achat.

## 6. Table de contrôle de conception avant routage

| Contrôle | Critère d'entrée CAO | État |
|---|---|---|
| Schéma par feuille | nets et références de composants sélectionnés | ouvert |
| Brochage MCU | package exact + table AF + revue des conflits | prototype partiel uniquement |
| États au reset | TX, transceivers, bench rails désactivés sans firmware | exigence définie, circuit non conçu |
| Alimentation | profils transitoires, calcul courant/thermique et protections dimensionnés | ouvert |
| HS-CAN / SWCAN | variantes et réseaux d'application sélectionnés | candidats uniquement |
| USB | rôle, CC, ESD, VBUS sense et contraintes d'impédance définis | partiel |
| ERC | zéro erreur non justifiée sur schéma final | non réalisé |
| PCB / DRC | empilage, règles, zones, clearance et thermique vérifiés | non réalisé |
| BOM | MPN et footprints vérifiés contre datasheets | non réalisée |

## 7. Étape CAO suivante

Le premier schéma KiCad fabricable doit être limité à la carte VCI autonome : entrée DLC et protections, alimentation système, ESP32-S3, STM32G4, interconnexion SPI, HS-CAN et SWCAN. Les adaptateurs mémoire/programmation BENCH restent une carte fille distincte, hors premier PCB. Cette séparation évite de mélanger le diagnostic OBD Camaro et les fonctions de programmation mémoire/MCU qui nécessitent d'autres profils électriques.

Aucun fichier KiCad, footprint, Gerber ou BOM de fabrication n'est créé par ce registre. Ces livrables ne peuvent être établis correctement qu'après choix des MPN et validation des brochages, des réseaux de protection et du circuit d'interlock.


### Limites d'alimentation NCV7356 à conserver dans le dimensionnement

La plage de caractérisation 5–27 V ne signifie pas fonctionnement continu complet sur toute cette plage : onsemi précise le fonctionnement complet de 6 à 18 V ; entre 5 et 6 V, les niveaux dominants et seuils de réception sont réduits ; entre 18 et 27 V, le fonctionnement normal est limité à une minute à 85 °C. Ne pas traiter 27 V comme tension nominale continue. Les limites absolues load-dump et ISO 7637 du composant ne qualifient pas la protection VBAT de la carte.


## 8. Correction de périmètre Rev A2

Les affectations DLC de ce registre Rev A1 étaient volontairement incomplètes. Pour la conception multi-protocoles, utiliser exclusivement la matrice de `rev-a2-j2534-gmlan-architecture.md` : DLC 3/11 est une paire différentielle Mid-Speed/Object HS GMLAN, DLC 12/13 une seconde paire chassis HS-CAN, et DLC 1 est la voie GM SWCAN. Les lignes DLC 2/10 et 7/15 sont également réservées aux couches physiques J1850 et K/L-Line. Ne pas fabriquer le PCB à partir des tableaux Rev A1 seuls.
