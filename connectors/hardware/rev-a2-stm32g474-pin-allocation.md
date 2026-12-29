# CamaroDiagConnector Rev A2 — allocation STM32G474RET6 LQFP64

**Statut :** allocation candidate basée sur la datasheet ST DS12288 Rev 6. Les AF et numéros de pads listés sont vérifiés dans les tables 12/13 pour le package LQFP64. L'allocation des périphériques, mesures et commandes principales figure aux sections 2, 3 et 7 ; les clocks, IRQ supplémentaires et détails électriques restent à fermer avant capture CAO.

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

Les GPIO de commande, heartbeat, READY et retours sécurité sont maintenant préalloués à la section 7. Les polarités, pulls externes, états reset, propriétaires, temporisations et portes matérielles restent à établir dans les feuilles de schéma ; ne pas considérer l'affectation de GPIO comme un interlock déjà réalisé.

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


## 7. Allocation étendue des périphériques et contrôles (candidate)

| Fonction | Broche STM32 | Pad LQFP64 | Périphérique / rôle | Notes |
|---|---|---:|---|---|
| KLINE_TX | PA2 | 14 | USART2_TX | vers TX L9637, niveau inactif haut garanti par gate externe |
| KLINE_RX | PA3 | 17 | USART2_RX | depuis RX L9637 |
| J2534_VPROG_SET | PA4 | 18 | DAC1_OUT1 | consigne analogique LM5176 via réseau de contrôle protégé |
| VBAT_SENSE | PA0 | 12 | ADC12_IN1 | diviseur et protection analogique à calculer |
| VPROG_SENSE | PA1 | 13 | ADC12_IN2 | mesure indépendante sortie programmable |
| VPROG_CURRENT_SENSE | PC0 | 8 | ADC12_IN6 | sortie amplificateur shunt |
| J1850_RAIL_SENSE | PC1 | 9 | ADC12_IN7 | contrôle rail 5/7 V |
| 5V_MON | PC2 | 10 | ADC12_IN8 | surveillance rail logique/PHY |
| 3V3_MON | PC3 | 11 | ADC12_IN9 | surveillance rail MCU |
| VBAT_CURRENT_SENSE | PC4 | 22 | ADC2_IN5 | mesure courant d'entrée candidate |
| J1850_VPW_TX | PC6 | 38 | TIM3_CH1 | capture/génération matérielle |
| J1850_VPW_RX | PC7 | 39 | TIM3_CH2 | entrée capture après comparateur |
| J1850_PWM_BUSP_TX | PC8 | 40 | TIM3_CH3 | driver BUS+ |
| J1850_PWM_BUSM_TX | PC9 | 41 | TIM3_CH4 | driver BUS− |
| J1850_PWM_RX | PB14 | 36 | TIM15_CH1 | capture sortie comparateur différentiel |
| STM_WDI | PB0 | 24 | GPIO | heartbeat STM32 vers watchdog externe |
| CD_SPI_READY | PB2 | 26 | GPIO | disponibilité du slave SPI STM32 |
| CAN1_STB_REQ | PB10 | 30 | GPIO | demande d'état du transceiver HS principal |
| CAN2_STB_REQ | PB11 | 33 | GPIO | demande d'état du transceiver chassis |
| SWCAN_MODE0_REQ | PB12 | 34 | GPIO | mode NCV7356, gate externe vers sleep par défaut |
| SWCAN_MODE1_REQ | PB13 | 35 | GPIO | mode NCV7356, gate externe vers sleep par défaut |
| J1850_PHY_EN_REQ | PB15 | 37 | GPIO | autorisation logique des drivers VPW/PWM |
| KLINE_PHY_EN_REQ | PC10 | 52 | GPIO | autorisation du canal K-Line |
| LLINE_PHY_EN_REQ | PC11 | 53 | GPIO | driver externe L-Line |
| J2534_PROG_EN_REQ | PC12 | 54 | GPIO | matrice de la sortie programmable |
| J2534_SHORT_GND_REQ | PA9 | 43 | GPIO | MOSFET de sink pin 15, limite matérielle |
| PWR_GOOD_IN | PA10 | 44 | GPIO input | retour superviseur rails |
| SAFETY_OK_IN | PC13 | 7 | GPIO input | retour logique de l'interlock matériel |

ESP_WDI reste raccordé directement entre ESP32-S3 et son watchdog dédié ; le watchdog STM32 reçoit STM_WDI sur PB0. Les sorties WDO des deux watchdogs restent dans la logique matérielle, elles ne transitent pas par le MCU.

## 8. Vérification des conflits de broches

- Aucun conflit entre les trois paires FDCAN, SPI1, USART2, DAC1, ADC et TIM3/TIM15 dans cette allocation candidate.
- PB6 reste FDCAN2_TX ; SPI CS reste PB7. Ne pas réintroduire PB6 comme CS.
- PA11/PA12 ont aussi les fonctions USB_DM/DP du STM32, mais l'USB hôte est fourni par ESP32-S3 ; l'USB STM32 n'est pas utilisé.
- PA15 est FDCAN3_TX et broche JTAG ; la configuration de debug doit conserver SWD (PA13/PA14) et désactiver JTAG. La gate TX et le pull du transceiver gardent le bus inactif pendant reset.
- PB8-BOOT0 est réservé au boot ; ne pas l'utiliser comme GPIO de commande.
- PC13 est un GPIO du domaine backup avec capacité de sortie limitée ; il est utilisé uniquement en entrée statique SAFETY_OK_IN.
- Les GPIO de commande ne pilotent jamais directement les lignes véhicule : ils commandent les gates/enable physiques avec résistances d'état sûr. Les valeurs de pulls et la polarité doivent être vérifiées sur le schéma.
- Les fonctions TIM3_CH1..CH4 et TIM15_CH1 doivent être confirmées dans STM32CubeMX pour la variante exacte et le package choisi avant gel du pinout.

Cette allocation permet de poursuivre la capture du schéma hiérarchique, mais ne constitue pas encore une configuration CubeMX, un firmware opérationnel ou une validation ERC/DRC.
