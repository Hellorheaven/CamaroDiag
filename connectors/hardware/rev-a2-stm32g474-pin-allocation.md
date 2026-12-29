# CamaroDiagConnector Rev A2 — allocation STM32G474RET6 LQFP64

**Statut :** allocation candidate basée sur la datasheet ST DS12288 Rev 6. Les AF et numéros de pads listés sont vérifiés dans la table 12 pour le package LQFP64 ; l'allocation globale reste à compléter avec READY, IRQ, watchdog, interlock, clocks et interfaces auxiliaires avant capture CAO.

## 1. Décision contrôleur CAN

Le STM32G474RET6 intègre **trois contrôleurs FDCAN indépendants** (FDCAN1, FDCAN2, FDCAN3). Il n'est donc pas nécessaire d'ajouter un contrôleur CAN externe pour les trois réseaux observés dans les schémas de service Camaro 2012 V6-3.6L : HS-GMLAN principal, HS-GMLAN Bus 2 / chassis et Low-Speed GMLAN. Chaque contrôleur reçoit son transceiver physique dédié ; les contrôleurs ne sont jamais connectés directement au DLC.

## 2. Affectation FDCAN

| Réseau | Contrôleur | Signal MCU | Broche MCU | Pad LQFP64 | AF | PHY externe |
|---|---|---|---|---:|---|---|
| HS-GMLAN principal DLC 6/14 | FDCAN1 | RX | PA11 | 45 | AF9 | TCAN1042V-Q1 candidat |
| HS-GMLAN principal DLC 6/14 | FDCAN1 | TX | PA12 | 46 | AF9 | TCAN1042V-Q1 candidat, gate TX indépendant |
| Chassis HS-GMLAN DLC 12/13 | FDCAN2 | RX | PB5 | 58 | AF9 | TCAN1042V-Q1 candidat |
| Chassis HS-GMLAN DLC 12/13 | FDCAN2 | TX | PB6 | 59 | AF9 | TCAN1042V-Q1 candidat, gate TX indépendant |
| Low-Speed GMLAN / SWCAN DLC 1 | FDCAN3 | RX | PA8 | 42 | AF9 | NCV7356 SOIC-8 candidat |
| Low-Speed GMLAN / SWCAN DLC 1 | FDCAN3 | TX | PA15 | 51 | AF9 | NCV7356, gate TX indépendant |

Le FDCAN3 est configuré en CAN classique pour SWCAN ; ne pas annoncer CAN FD sur cette couche physique. Le débit, les timings, les modes de veille et le réseau d'application SWCAN doivent suivre le profil GM exact.

## 3. Interconnexion ESP32-S3 ↔ STM32

| Net | ESP32-S3 WROOM-1 candidate | STM32G474RET6 | Pad | Usage |
|---|---|---|---:|---|
| CD_SPI_SCK | GPIO12 | PA5 / SPI1_SCK AF5 | 19 | maître ESP32 vers esclave STM32 |
| CD_SPI_MOSI | GPIO11 | PA7 / SPI1_MOSI AF5 | 21 | ESP32 vers STM32 |
| CD_SPI_MISO | GPIO13 | PA6 / SPI1_MISO AF5 | 20 | STM32 vers ESP32 |
| CD_SPI_CS_N | GPIO10 | PB7 / GPIO | 60 | NSS logiciel/moniteur indépendant |

**Correction de conflit :** le mapping Rev A1 utilisait PB6 pour CD_SPI_CS_N. PB6 est maintenant réservé à FDCAN2_TX ; le CS de production candidat est déplacé vers PB7. Le firmware STM32 et son Board HAL devront utiliser le nouveau pinout avant toute activation de cette carte.

## 4. Broches à préserver / décisions encore ouvertes

| Broche | Règle |
|---|---|
| PA13 / pad 49 | SWDIO, préserver pour debug |
| PA14 / pad 50 | SWCLK, préserver pour debug |
| PA15 / pad 51 | FDCAN3_TX après reset ; JTAG doit être désactivé si SWD seul est retenu ; gate TX garde le transceiver inactif pendant boot |
| PB8 / pad 61 | BOOT0, préserver et strapper selon la configuration boot documentée |
| PB6 / pad 59 | FDCAN2_TX ; ne plus utiliser pour SPI CS |
| PB7 / pad 60 | SPI CS candidat ; vérifier absence de conflit dans l'allocation finale |
| PA11 / PA12 | FDCAN1 ; fonctions USB du STM32 non utilisées car l'USB hôte passe par ESP32-S3 |

Les GPIO CD_SPI_READY, ESP_HEARTBEAT, STM_HEARTBEAT, CD_TX_ALLOW_REQ, CD_TX_ALLOW, CD_TX_INHIBIT, PWR_GOOD_SYS, BOARD_FAULT_N et les contrôles de modes SWCAN ne sont pas alloués dans ce document. Ils nécessitent une table complète des signaux, polarités, états reset, propriétaires et temporisations ; ne pas choisir des GPIO restantes par supposition.

## 5. Conséquences PCB / firmware

- Trois paires TXD/RXD indépendantes partent du STM32 vers trois transceivers physiques.
- Chaque TXD reçoit une inhibition matérielle distincte et l'interlock global peut couper les trois voies simultanément.
- Chaque voie dispose de son propre standby/mode, de ses protections, testpoints et mesures de défaut.
- Le routage doit séparer la paire CAN-A, la paire CAN-B et la ligne SWCAN ; aucune terminaison véhicule permanente n'est ajoutée.
- Le firmware actuel du dépôt documente surtout FDCAN1. L'activation FDCAN2/FDCAN3, les filtres, les files, les timestamps, l'allocation des canaux et le cycle de vie devront être implémentés dans un lot firmware ultérieur cohérent ; cette allocation matérielle ne prétend pas que ces canaux fonctionnent déjà.

## 6. Sources fabricant

- ST DS12288 Rev 6, datasheet STM32G474RE : https://www.st.com/resource/en/datasheet/stm32g474re.pdf
  - Table 1 / features : trois contrôleurs FDCAN.
  - Table 12, LQFP64 : PA8 pad 42 = FDCAN3_RX ; PA11 pad 45 = FDCAN1_RX ; PA12 pad 46 = FDCAN1_TX ; PA15 pad 51 = FDCAN3_TX ; PB5 pad 58 = FDCAN2_RX ; PB6 pad 59 = FDCAN2_TX.
  - PA5/PA6/PA7 pads 19/20/21 : SPI1 SCK/MISO/MOSI.
- Schéma NUCLEO-G474RE MB1367 Rev C05 : https://www.st.com/resource/en/schematic_pack/mb1367-g474re-c05_schematic.pdf

Aucun schéma KiCad, ERC/DRC, test FDCAN simultané ou mesure de transceiver n'a été exécuté à ce stade.
