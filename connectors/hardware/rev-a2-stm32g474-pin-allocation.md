# CamaroDiagConnector Rev A2 — allocation STM32G474RET6 LQFP64

**Statut :** allocation candidate basée sur la datasheet ST DS12288 Rev 6. Les AF et numéros de pads listés sont vérifiés dans les tables 12/13 pour le package LQFP64. L'allocation des périphériques, mesures et commandes principales figure aux sections 2, 3 et 7 ; les clocks, IRQ supplémentaires et détails électriques restent à fermer avant capture CAO.

## 1. Décision contrôleur CAN

Le STM32G474RET6 intègre **trois contrôleurs FDCAN indépendants** (FDCAN1, FDCAN2, FDCAN3), suffisants pour les trois réseaux des schémas Camaro 2012 V6-3.6L : HS-GMLAN principal, HS-GMLAN Bus 2/chassis et Low-Speed GMLAN. Une documentation 2013 V6 3.6L indique aussi un réseau Mid-Speed GMLAN optionnel sur DLC 3/11 (UPH). Une quatrième voie est donc prévue via un contrôleur externe MCP2518FD sur SPI2, associé à un PHY dédié à qualifier. Les contrôleurs et PHY ne sont jamais connectés directement au DLC.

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

- Trois paires TXD/RXD indépendantes partent des FDCAN1/2/3 vers les PHY HS-CAN principal, chassis et SWCAN.
- La quatrième voie DLC 3/11 optionnelle utilise MCP2518FD sur SPI2 et son PHY GMLAN dédié ; elle a son propre enable/standby et est inhibée par le même interlock global.
- Chaque TXD reçoit une inhibition matérielle distincte et l'interlock global peut couper toutes les voies simultanément.
- Chaque voie dispose de son propre standby/mode, de ses protections, testpoints et mesures de défaut.
- Le routage doit séparer la paire CAN-A, la paire CAN-B et la ligne SWCAN ; aucune terminaison véhicule permanente n'est ajoutée.
- Le firmware actuel du dépôt documente surtout FDCAN1. L'activation FDCAN2/FDCAN3, les filtres, les files, les timestamps, l'allocation des canaux et le cycle de vie devront être implémentés dans un lot firmware ultérieur cohérent ; cette allocation matérielle ne prétend pas que ces canaux fonctionnent déjà.

## 6. Sources fabricant

- ST DS12288 Rev 6, datasheet STM32G474RE : https://www.st.com/resource/en/datasheet/stm32g474re.pdf
  - Table 1 / features : trois contrôleurs FDCAN.
  - Table 12, LQFP64 : PA8 pad 42 = FDCAN3_RX ; PA11 pad 45 = FDCAN1_RX ; PA12 pad 46 = FDCAN1_TX ; PA15 pad 51 = FDCAN3_TX ; PB5 pad 58 = FDCAN2_RX ; PB6 pad 59 = FDCAN2_TX.
  - PA5/PA6/PA7 pads 19/20/21 : SPI1 SCK/MISO/MOSI.
  - PB13/PB14/PB15 pads 35/36/37 : SPI2 SCK/MISO/MOSI ; PB12 pad 34 : CS GPIO.
  - PB10/PB11 pads 30/33 : GPIO libres pour I2C logiciel expander ; PC5 pad 23 : entrée EXTI J1850 PWM RX.
- Schéma NUCLEO-G474RE MB1367 Rev C05 : https://www.st.com/resource/en/schematic_pack/mb1367-g474re-c05_schematic.pdf

Aucun schéma KiCad, ERC/DRC, test FDCAN simultané ou mesure de transceiver n'a été exécuté à ce stade. Sources complémentaires : Microchip MCP2518FD https://www.microchip.com/en-us/product/mcp2518fd ; TI TCA9539-Q1 https://www.ti.com/product/TCA9539-Q1 ; NXP TJA1055T https://www.nxp.com/products/TJA1055T et https://www.nxp.com/docs/en/data-sheet/TJA1055.pdf.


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
| STM_WDI | PB0 | 24 | GPIO | heartbeat STM32 vers watchdog externe |
| MCP2518FD_INT | PB1 | 25 | GPIO/EXTI | interruption du contrôleur DLC 3/11 optionnel |
| CD_SPI_READY | PB2 | 26 | GPIO | disponibilité du slave SPI STM32 |
| MCP2518FD_CS_N | PB12 | 34 | GPIO | sélection contrôleur CAN externe |
| MCP2518FD_SCK | PB13 | 35 | SPI2_SCK AF5 | horloge SPI2 |
| MCP2518FD_MISO | PB14 | 36 | SPI2_MISO AF5 | données contrôleur vers STM32 |
| MCP2518FD_MOSI | PB15 | 37 | SPI2_MOSI AF5 | données STM32 vers contrôleur |
| TCA9539_SCL | PB10 | 30 | GPIO bit-bang | horloge I2C logiciel vers expander 16 bits |
| TCA9539_SDA | PB11 | 33 | GPIO bit-bang | données I2C logiciel vers expander 16 bits |
| J1850_PWM_RX | PC5 | 23 | GPIO/EXTI | sortie du comparateur différentiel PWM |
| PWR_GOOD_IN | PA10 | 44 | GPIO input | retour superviseur rails |
| SAFETY_OK_IN | PC13 | 7 | GPIO input | retour logique de l'interlock matériel |

ESP_WDI reste raccordé directement entre ESP32-S3 et son watchdog dédié ; le watchdog STM32 reçoit STM_WDI sur PB0. Les sorties WDO des deux watchdogs restent dans la logique matérielle, elles ne transitent pas par le MCU.

## 8. Vérification des conflits de broches

- Aucun conflit entre les trois FDCAN internes, SPI1, SPI2, USART2, DAC1, ADC, TIM3, l'entrée EXTI PC5 et l'I2C logiciel PB10/PB11 dans cette allocation candidate.
- PB6 reste FDCAN2_TX ; SPI CS reste PB7. Ne pas réintroduire PB6 comme CS.
- PA11/PA12 ont aussi les fonctions USB_DM/DP du STM32, mais l'USB hôte est fourni par ESP32-S3 ; l'USB STM32 n'est pas utilisé.
- PA15 est FDCAN3_TX et broche JTAG ; la configuration de debug doit conserver SWD (PA13/PA14) et désactiver JTAG. La gate TX et le pull du transceiver gardent le bus inactif pendant reset.
- PB8-BOOT0 est réservé au boot ; ne pas l'utiliser comme GPIO de commande.
- PC13 est un GPIO du domaine backup avec capacité de sortie limitée ; il est utilisé uniquement en entrée statique SAFETY_OK_IN.
- Les GPIO de commande ne pilotent jamais directement les lignes véhicule : ils commandent les gates/enable physiques avec résistances d'état sûr. Les valeurs de pulls et la polarité doivent être vérifiées sur le schéma.
- Les fonctions TIM3_CH1..CH4 et TIM15_CH1 doivent être confirmées dans STM32CubeMX pour la variante exacte et le package choisi avant gel du pinout.

Cette allocation permet de poursuivre la capture du schéma hiérarchique, mais ne constitue pas encore une configuration CubeMX, un firmware opérationnel ou une validation ERC/DRC.


## 9. Extension DLC 3/11 — contrôleur externe SPI

La quatrième voie différentielle optionnelle utilise un contrôleur MCP2518FD (automotive-grade special order code à obtenir) et un PHY GMLAN séparé. Pour le réseau Mid-Speed ISO 11898-3, TJA1055T/3/2Z (NXP, SO14, logique 3 V, 125 kbit/s) est le candidat PHY prioritaire. Si le réseau confirmé est Object HS, un transceiver ISO 11898-2 distinct sera requis. Le MCP2518FD implémente la couche liaison CAN 2.0B/CAN FD ; il ne remplace pas le transceiver physique. Il accepte 2,7–5,5 V, se pilote en SPI jusqu'à 17 MHz, offre des interruptions et un horodatage 32 bits ; le fabricant indique des versions automotive-grade AEC-Q100 Grade 0/1.

| Signal | Broche STM32 | Pad LQFP64 | AF / usage |
|---|---|---:|---|
| SPI2_SCK | PB13 | 35 | AF5 |
| SPI2_MISO | PB14 | 36 | AF5 |
| SPI2_MOSI | PB15 | 37 | AF5 |
| MCP2518FD_CS_N | PB12 | 34 | GPIO, NSS logiciel |
| MCP2518FD_INT | PB1 | 25 | GPIO/EXTI |
| MCP2518FD_RESET_N | NRST commun | 7 | reset avec STM32 ; pull/sequence à vérifier |
| MCP2518FD_OSC1/OSC2 | quartz 40 MHz externe | — | deux capacités de charge à calculer |

Le contrôleur MCP2518FD requiert son quartz/horloge de référence ; ne pas supposer qu'il possède une horloge CAN autonome. Le MPN automobile exact (codes spéciaux Microchip), le quartz et la matrice de protection restent à sélectionner. Le TJA1055T/3/2Z est actif chez NXP et accepte directement une logique MCU 3 V ; vérifier ses seuils, son alimentation 5 V, son mode veille et les caractéristiques ISO 11898-3 avant de figer le footprint.

## 10. Extension GPIO de commande

Les demandes de mode/enable de la matrice et des PHY peuvent être regroupées sur un expander **TCA9539QPWRQ1** (TI, TSSOP-24, 16 GPIO, AEC-Q100 Grade 1, 1,65–3,6 V), relié à PB10/PB11 en I2C logiciel pour ne pas consommer une paire AF critique. Il est uniquement un expander de commande, jamais une fonction de sécurité : les sorties sont configurées en entrée au power-up ; des résistances externes imposent les états sûrs et la logique matérielle SAFETY_OK reste prioritaire.

Proposition de mapping expander :
- P0_0/P0_1 : CAN1_STB_REQ / CAN2_STB_REQ ;
- P0_2/P0_3 : SWCAN_MODE0_REQ / SWCAN_MODE1_REQ ;
- P0_4/P0_5 : KLINE_PHY_EN_REQ / LLINE_PHY_EN_REQ ;
- P0_6/P0_7 : J1850_VPW_EN_REQ / J1850_PWM_EN_REQ ;
- P1_0/P1_1 : J2534_PROG_EN_REQ / J2534_SHORT_GND_REQ ;
- P1_2 : MCP2518FD_PHY_EN_REQ ;
- P1_3..P1_7 : réservés aux autres sélections et retours, après revue électrique.

Le TCA9539-Q1 a ses ports en entrée au power-up ; tous les nets actifs doivent donc avoir des pulls externes sûrs. Les commandes de cet expander sont bloquées matériellement lorsque SAFETY_OK est bas.


## 11. Revue de l'allocation après benchmark VCX FD

Cette allocation STM32G474 est désormais **provisoire pour prototype**, et non le pinout final du produit. Le benchmark VCX FD conduit à viser trois CAN FD simultanés, mais aussi un routage DLC mult protocole, DoIP, les PHY legacy et un domaine réseau distinct.

Décisions à appliquer avant gel :
- vérifier que FDCAN1/2/3 et leurs trois PHY ISO 11898-2 peuvent fonctionner simultanément au débit cible, avec DMA/IRQ/timestamps et interlocks indépendants ;
- ne pas compter MCP2518FD comme canal supplémentaire avant sélection de son MPN automotive, validation du quartz, du débit SPI, de l'IRQ et de la performance simultanée ;
- ajouter une vraie matrice de commutation des broches DLC ; aucune connexion fixe en parallèle entre PHY ;
- ajouter la voie Ethernet véhicule DoIP séparée du réseau Ethernet hôte ;
- réévaluer le choix ESP32-S3 pour le domaine réseau : il reste candidat de prototype mais n'est pas considéré équivalent à un SoC réseau exécutant une pile Linux/OpenWrt ;
- refaire l'allocation complète des broches lorsque le processeur réseau, le processeur temps réel, les commutateurs DLC et les PHY sont sélectionnés.

Le tableau d'allocation de ce document ne doit donc pas être utilisé pour lancer un PCB de production. La nouvelle architecture logique est dans `rev-a2-vcx-fd-reference-architecture.md` et `rev-a2-vcx-fd-block-architecture.mmd`.


## 12. Affectation corrigée — trois CAN FD simultanés

**Cette section remplace les anciennes sections 1, 2, 5 et 9 pour l'affectation des contrôleurs CAN.** L'ancien mapping affectait FDCAN3 au SWCAN et ne laissait que deux FDCAN pour le CAN FD ; il ne satisfait donc pas le benchmark VCX FD.

Nouvelle affectation logique :
- FDCAN1 → CAN-FD A, PHY ISO 11898-2 dédié ;
- FDCAN2 → CAN-FD B, PHY ISO 11898-2 dédié ;
- FDCAN3 → CAN-FD C, PHY ISO 11898-2 dédié ;
- contrôleur externe indépendant #1 → SWCAN, PHY NCV7356 candidat ;
- contrôleur externe indépendant #2 → Mid-Speed/fault-tolerant CAN, PHY TJA1055T/3/2Z candidat.

Le MCP2518FD peut être étudié pour les deux voies externes, mais deux circuits distincts sont requis si SWCAN et Mid-Speed doivent fonctionner simultanément. Les deux contrôleurs externes peuvent partager SPI2 seulement avec CS et IRQ distincts, horloges/reset correctement gérés et débit SPI démontré. Les IRQ temps réel ne passent pas par le TCA9539.

Les anciennes lignes du tableau FDCAN3→SWCAN et MCP2518FD→Mid-Speed ne sont donc plus le mapping cible. Le pinout détaillé doit être refait : l'affectation physique des CS/IRQ du second contrôleur externe n'est pas encore décidée. Voir `rev-a2-vcx-fd-channel-controller-matrix.md`.


## 11. Conflit de capacité — trois CAN FD + SWCAN + Mid-Speed

**Correction d'architecture requise avant toute capture PCB :** l'allocation actuelle des sections 1–2 affecte FDCAN3 à SWCAN. Elle ne permet donc pas de conserver simultanément trois canaux CAN FD indépendants et une voie SWCAN. Or la cible fonctionnelle VCX FD de CamaroDiagConnector exige trois CAN FD indépendants, une voie SWCAN GM et une voie Mid-Speed/fault-tolerant lorsque le profil véhicule la requiert.

Conséquence : les trois FDCAN internes du STM32G474 doivent être réservés aux trois voies CAN FD. La voie SWCAN nécessite un contrôleur de liaison indépendant et un PHY SAE J2411 dédié ; la voie Mid-Speed nécessite un autre contrôleur indépendant et un PHY ISO 11898-3 distinct. Le budget devient donc cinq contrôleurs CAN indépendants dans la configuration complète : trois FDCAN internes + deux contrôleurs externes. Le MCP2518FD unique actuellement placé sur SPI2 ne couvre au mieux qu'une des deux voies supplémentaires ; un second contrôleur externe, ou une architecture processeur/contrôleur différente, doit être étudié.

La table d'affectation actuelle des FDCAN1/2/3 vers HS principal/chassis/SWCAN est donc **obsolète comme cible finale**. Elle est conservée pour l'historique de l'étude, mais ne doit pas servir de netlist ni de base de PCB. La prochaine révision devra réaffecter FDCAN3 à un troisième réseau CAN FD, définir deux contrôleurs externes (SWCAN et Mid-Speed) et recalculer SPI/IRQ/reset/horloges, budget de latence et ressources processeur. Aucun brochage MCU final n'est figé par cette correction.
