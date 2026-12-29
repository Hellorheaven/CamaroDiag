# CamaroDiagConnector — avant-projet électrique Rev A1

<badge>Avant-projet non fabricable</badge>

Ce document transforme l'architecture Rev A et le banc Rev A0 en une base de schéma électrique et de placement PCB. Il ne constitue ni un schéma KiCad final, ni une BOM approuvée, ni un brochage ECU. Les noms de nets sont des identifiants de conception ; les broches de production, valeurs, références de composants et empreintes restent à figurer après sélection et revue des composants exacts.

## 1. Partition électrique

La carte est divisée en domaines distincts. Les retours GND peuvent être communs uniquement selon l'étude CEM et de sécurité ; les alimentations ne doivent pas être reliées implicitement.

```mermaid
flowchart LR
  DLC[OBD-II / faisceau de banc] --> PROT[Protection entrée véhicule]
  PROT --> VIN[Pré-régulateur automobile]
  VIN --> V5[Rail +5V_SYS]
  V5 --> V33[Rail +3V3_SYS]
  V5 --> CANP[Alimentation transceivers]
  V33 --> MCU[ESP32-S3]
  V33 --> STM[STM32G4]
  MCU <-->|USB / SPI / contrôle| STM
  STM --> HSCAN[Transceiver HS-CAN]
  STM --> SWCAN[Transceiver SWCAN séparé]
  HSCAN --> DLC
  SWCAN --> DLC
  VIN --> MEAS[Mesure tension / courant]
  MEAS --> SUP[Superviseur indépendant]
  SUP --> GATE[Autorisation matérielle TX / rails cibles]
  GATE --> HSCAN
  GATE --> SWCAN
  BENCH[Connecteur BENCH dédié] --> BPROT[Protection + limitation courant]
  BPROT --> VREF[Mesure VREF / sélection de tension]
  VREF --> MEM[Interfaces mémoire / MCU futures]
  SUP --> GATE
```

**Domaines proposés**
- `VBUS_USB` : entrée USB-C côté hôte. Détection et protection conformes à l'orientation USB-C retenue ; aucune injection de VBUS vers `+5V_SYS`.
- `VBAT_IN` : entrée véhicule/banc protégée. Ne jamais la connecter directement à un rail logique ou à une broche MCU.
- `+5V_SYS` : rail système régulé depuis le pré-régulateur automobile.
- `+3V3_SYS` : rail logique pour ESP32-S3, STM32G4 et VIO des interfaces compatibles.
- `+5V_CAN` : rail transceiver, à dériver du rail adapté selon datasheet et budget thermique.
- `VREF_BENCH` : tension de référence cible mesurée et limitée ; rail indépendant, désactivé au reset et en défaut.
- `GND_LOGIC`, `GND_VEHICLE`, `GND_BENCH` : domaines de retour à arbitrer dans le schéma final. Aucun isolement galvanique n'est présumé.

## 2. Interconnexion numérique ESP32-S3 ↔ STM32G474

Le banc Rev A0 fournit une proposition de câblage entre ESP32-S3-DevKitC-1 v1.1, TXU0304PWR et NUCLEO-G474RE. Elle est conservée comme référence de prototype, pas comme pinout de la future carte.

| Net logique | Source | Destination | État de conception |
|---|---|---|---|
| `CD_SPI_SCK` | ESP32-S3 maître | STM32G4 esclave | GPIO et AF à confirmer sur les références PCB finales |
| `CD_SPI_MOSI` | ESP32-S3 | STM32G4 | Direction maître→esclave |
| `CD_SPI_MISO` | STM32G4 | ESP32-S3 | Direction esclave→maître |
| `CD_SPI_CS_N` | ESP32-S3 | STM32G4 NSS/moniteur NSS | Pull-up côté esclave ; détection de trame indépendante requise |
| `CD_SPI_READY` | STM32G4 | ESP32-S3 | **Broche non allouée** ; ne pas réutiliser une GPIO par supposition |
| `CD_HOST_IRQ` | ESP32-S3 | STM32G4 (option) | Non requis tant que le contrat ne le justifie pas |
| `CD_HEARTBEAT` | superviseur / MCU propriétaire à décider | autre MCU | Contrat électrique et sens à définir ; ne pas le confondre avec READY |
| `CD_XCVR_OE` | interlock indépendant | buffers/transceivers | État sûr matériel par défaut, indépendant du firmware |

### Adaptation de niveaux
Le TXU0304 du banc A0 est un candidat de prototype, pas un choix automatique de production. Vérifier sens de chaque canal, état OE, comportement lorsque VCCA ou VCCB est absent, seuils VIH/VIL, capacité, temps de propagation et découplage sur la fiche exacte. La conception PCB devra empêcher qu'un MCU non alimenté soit rétro-alimenté par les lignes SPI.

### Décision bloquante pour le schéma final
Le runtime STM32 utilise un SPI esclave et un suivi indépendant de NSS/du nombre d'horloges. Le signal READY est injecté par l'interface `SpiSlavePort`, mais aucune GPIO de carte de production n'est qualifiée dans le dépôt. Le schéma final ne doit donc pas attribuer arbitrairement READY, IRQ, heartbeat, NSS ou les AF FDCAN.

## 3. Bus véhicule — deux voies distinctes

### HS-CAN / CAN FD
- Connecteur OBD : nets `OBD_CAN_H` et `OBD_CAN_L`, avec protection ESD dédiée et routage différentiel.
- Transceiver candidat du banc : TCAN1042V-Q1 ; vérifier la variante exacte, alimentation VCC/VIO, état STB, protections externes, common-mode, défauts et contraintes thermiques avant sélection de production.
- `CAN_TXD` doit être inhibé par une autorisation matérielle indépendante du GPIO MCU. Le niveau par défaut doit être récessif/sûr.
- Ne pas peupler une terminaison 120 Ω permanente. Prévoir un emplacement optionnel ou une terminaison commutable réservée au banc, dimensionnée selon la topologie.

### SAE J2411 Single-Wire CAN
- Voie séparée : `OBD_SWCAN` vers un transceiver SWCAN dédié.
- NCV7356 reste un candidat documentaire. Vérifier sa variante, ses modes, VBAT, LOAD, RXD, protection, wake/sleep et le contrôle de transmission avant de figer footprint et composants externes.
- Aucun couplage direct entre la ligne SWCAN et HS-CAN.

### K-Line / L-Line
- Réserver un bloc séparé et des empreintes conditionnelles uniquement après sélection d'un transceiver automobile précis et analyse des niveaux, temporisations et protections.
- Aucun UART MCU ne doit être relié directement à DLC ou au faisceau.

## 4. Entrée d'alimentation et sécurité électrique

Séquence fonctionnelle à représenter dans le schéma :
1. Entrée `VBAT_IN` / protection contre inversion.
2. Protection surtension/transitoires automobiles, fusible ou protection électronique dimensionnée, filtrage.
3. Pré-régulateur avec plage d'entrée, courant, dissipation et température qualifiés.
4. Rails logiques avec séquencement/reset et mesure PGOOD.
5. Mesure indépendante de la tension/courant d'entrée et des rails utiles.
6. Superviseur/interlock matériel qui garde les sorties TX et rails BENCH désactivés tant que toutes les conditions locales ne sont pas satisfaites.

Aucune valeur de TVS, fusible, inductance, capacité, seuil UV/OV ou courant n'est fixée ici : ces valeurs dépendent du profil électrique automobile retenu, des composants exacts, du câblage et de l'analyse thermique/transitoire. Le rail USB ne doit jamais alimenter le véhicule ni le rail BENCH.

## 5. Connecteurs et testpoints à prévoir au placement

| Référence fonctionnelle | Signaux / domaine | Exigence de placement |
|---|---|---|
| J_USB | USB-C, D+/D−, VBUS sense, CC | près ESP32-S3 ; ESD au plus près du connecteur ; impédance/longueur selon guide USB |
| J_OBD | VBAT, GND, CAN-H/L, SWCAN, K/L réservés | protection près entrée ; séparer les voies et garder la puissance hors des GPIO |
| J_BENCH | alimentation cible, GND, VREF sense, interlock, lignes de bus | détrompage, limitation courant, coupure matérielle et mesure avant activation |
| J_DEBUG | UART/SWD/BOOT des MCU de la carte | accessible sans exposer de broches de programmation ECU |
| TP_PWR | VBAT protégé, +5V_SYS, +3V3_SYS, VREF_BENCH | points de mesure protégés et sérigraphie explicite |
| TP_BUS | CAN-H/L, SWCAN, TXD/RXD, READY, CS | sondage possible sans court-circuiter les nets voisins |

Les interfaces mémoire (I²C 24xx, SPI 25xx/NOR, Microwire 93xx) et les adaptateurs MCU (SWD/JTAG/BDM/Nexus/BOOT) sont des cartes-filles ou blocs futurs. Elles nécessitent VREF mesurée, adaptation de niveaux, protection de courant et sélection de cible propre à chaque référence. Ne pas les intégrer au premier PCB de diagnostic tant que les profils et les limites électriques ne sont pas établis.

## 6. Principes de placement/routage PCB

- Placer l'entrée véhicule, la protection transitoire et la conversion de puissance près du connecteur d'entrée ; boucle de commutation du convertisseur compacte.
- Séparer physiquement puissance/commutation, USB haute vitesse, SPI logique et paires CAN ; éviter de router les signaux faibles sous les nœuds de commutation.
- Routage CAN différentiel symétrique, court, avec plan de référence continu et protection ESD près du connecteur.
- Maintenir un plan de masse continu sauf décision d'isolation justifiée par analyse ; ne pas créer de fente arbitraire sous USB/CAN.
- Prévoir les points de test et résistances 0 Ω de configuration sans laisser de chemin d'activation TX par défaut.
- Les buffers/transceivers doivent rester en haute impédance ou standby pendant reset, bootloader, perte d'alimentation et défaut du superviseur.
- Définir les règles de clearance/creepage uniquement après choix d'une éventuelle isolation et des tensions maximales.
- Aucun Gerber, placement final ou dimensionnement thermique ne peut être considéré prêt avant ERC/DRC, revue des datasheets et validation de l'empilage PCB.

## 7. Liste de décisions nécessaires avant schéma CAO fabricable

| Sujet | État actuel | Preuve requise |
|---|---|---|
| MCU principal | ESP32-S3 candidat | référence module/flash/antenne et guide de layout |
| MCU temps réel | STM32G474 candidat | référence package exacte, clock, FDCAN/SPI AF et disponibilité |
| READY / IRQ / heartbeat | non alloués | contrat runtime + allocation GPIO et validation d'interruptions |
| Adaptation SPI | TXU0304 prototype A0 | revue datasheet et états d'alimentation/reset |
| HS-CAN | TCAN1042V-Q1 candidat | datasheet variante exacte, protections et budget thermique |
| SWCAN | NCV7356 candidat | datasheet, modes et réseau externe |
| Alimentation VBAT | architecture seulement | plage transitoire cible, courant, dissipation, thermique |
| Interlock TX | concept seulement | schéma indépendant, état sûr, preuve de coupure |
| USB-C | ESP32-S3 natif candidat | connecteur, CC, ESD, VBUS sense et layout |
| PCB | aucun fichier CAO versionné | schéma ERC, empreintes vérifiées, placement/routage DRC |

## 8. Périmètre explicitement exclu de cette révision

- Pas de connexion ECU/OBD réelle, pas d'écriture, pas de programmation.
- Pas de prétention à une conformité automobile ou à une immunité load-dump/ESD.
- Pas de schéma de faisceau BENCH propre à un ECM E39/E39A sans documentation de connecteur et de brochage OEM vérifiée.
- Pas de fabrication PCB, Gerber ou BOM achetable.
- Pas de qualification des interfaces K/L, SWCAN ou mémoire à partir de la seule présence de classes firmware.

## Sources de conception déjà référencées dans le dépôt

- [ESP32-S3 hardware design guidelines](https://docs.espressif.com/projects/esp-hardware-design-guidelines/en/latest/esp32s3/schematic-checklist.html)
- [STM32G474](https://www.st.com/en/microcontrollers-microprocessors/stm32g474re.html)
- [NUCLEO-G474RE user manual](https://www.st.com/resource/en/user_manual/um2505-nucleo-g474re-board-mb1367-stmicroelectronics.pdf)
- [TCAN1042V-Q1](https://www.ti.com/product/TCAN1042V-Q1)
- [NCV7356](https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf)
- [TXU0304](https://www.ti.com/product/TXU0304)


## 9. Vérifications de brochage et de layout sur fiches techniques

Cette section complète les candidats par des faits vérifiés dans les documents fabricants. Elle ne constitue pas encore une approbation de BOM ni un schéma électrique final.

### 9.1 ESP32-S3 / USB natif

- Sur ESP32-S3, USB D− correspond à GPIO19 et USB D+ à GPIO20. Ces fonctions sont natives au périphérique USB du SoC ; ne pas intervertir les nets au connecteur.
- Espressif recommande de réserver des empreintes de résistances série près du SoC et des capacités optionnelles, et de router D+/D− en paire différentielle parallèle, avec impédance différentielle 90 Ω ±10 %, plan de référence continu et transitions/vias minimisés.
- Si le module final utilise une antenne PCB, la zone de dégagement RF doit être réservée dans le placement et confirmée avec le guide du module exact et le boîtier final.
- La carte DevKitC-1 possède des options d'alimentation mutuellement exclusives : USB, 5 V ou 3,3 V. Le schéma final ne doit pas mettre en parallèle ces sources sans circuit de sélection/anti-retour conçu et vérifié.

### 9.2 TCAN1042V-Q1 — commande STB

La fiche TI indique que STB haut place le composant en standby et STB bas en mode normal. En standby, le transmetteur est inactif ; le récepteur basse consommation surveille le bus. Le schéma doit donc prévoir un rappel matériel vers standby pendant reset/perte de commande et une autorisation indépendante pour quitter ce mode. Vérifier la référence suffixée exacte et les valeurs électriques dans la fiche de la variante retenue avant de figer les résistances et le footprint.

### 9.3 NCV7356 — brochage SOIC-8

Le brochage fabricant du boîtier SOIC-8 est confirmé comme suit :

| Broche | Signal | Domaine / note |
|---:|---|---|
| 1 | TxD | entrée logique depuis contrôleur |
| 2 | MODE0 | sélection de mode ; état sûr externe à définir |
| 3 | MODE1 | sélection de mode ; état sûr externe à définir |
| 4 | RxD | sortie logique vers contrôleur ; rappel requis selon application |
| 5 | VBAT | alimentation batterie protégée, pas +3V3 logique |
| 6 | LOAD | réseau d'application SWCAN obligatoire |
| 7 | CANH | ligne SAE J2411 via réseau de sortie fabricant |
| 8 | GND | retour de référence du transceiver |

Le réseau d'application onsemi comporte des composants externes liés à LOAD/CANH, au filtrage et à la protection. Le routage PCB ne doit pas relier directement la broche 7 au connecteur en omettant ce réseau. Le brochage du SOIC-14 est différent : ne pas réutiliser cette table si le MPN ou le boîtier change.

### 9.4 STM32G474 — allocation d'AF

Le datasheet STM32G474 liste les fonctions alternatives par port et par broche, dont SPI et FDCAN sur plusieurs AF. L'allocation PCB doit être faite à partir de la référence/package exacte et de la table complète des AF, puis comparée aux affectations Cube/HAL et au runtime. La seule présence de FDCAN dans la famille ne prouve pas qu'une paire TX/RX particulière est disponible simultanément avec SPI, READY et les autres fonctions requises.

**Décision maintenue :** aucun numéro de broche READY/IRQ/heartbeat, aucune paire FDCAN de production et aucun pinout BENCH n'est ajouté tant que l'affectation MCU complète n'a pas été consolidée et vérifiée contre le package réel.


### 9.5 Affectation candidate du STM32G474RET6 pour le prototype de banc

Le schéma officiel MB1367 Rev C05 identifie U13 comme **STM32G474RET6**. Le tableau d'alternate functions du datasheet ST DS12288 Rev 6 confirme une combinaison cohérente, pour ce package et ce prototype, entre SPI1 et FDCAN1 :

| Net prototype | Broche MCU | Pin package LQFP64 | Fonction AF | Usage |
|---|---|---:|---|---|
| `CD_SPI_SCK` | PA5 | 19 | AF5 — SPI1_SCK | SPI1 esclave |
| `CD_SPI_MISO` | PA6 | 20 | AF5 — SPI1_MISO | SPI1 esclave |
| `CD_SPI_MOSI` | PA7 | 21 | AF5 — SPI1_MOSI | SPI1 esclave |
| `CD_CAN_H_RXD` | PA11 | 45 | AF9 — FDCAN1_RX | Réception HS-CAN |
| `CD_CAN_H_TXD` | PA12 | 46 | AF9 — FDCAN1_TX | Émission HS-CAN, derrière gate matériel |
| `CD_SPI_CS_N` | PB6 | 59 | GPIO (NSS logiciel/moniteur) | Sélection de slot et surveillance indépendante NSS selon le runtime |

Cette affectation est une **base candidate pour le prototype NUCLEO-G474RE / STM32G474RET6**, pas une affectation de production. Elle est compatible avec la séparation SPI1/FDCAN1 dans les tables AF du composant ; elle ne qualifie ni READY, ni heartbeat, ni interlock, ni le transceiver. Le firmware STM32 actuel exige toujours que le Board fournisse les GPIO/horloges/interlocks qualifiés : cette table ne doit pas être interprétée comme leur activation automatique.

**Points de contrôle avant schéma final :** vérifier le MPN/package réellement acheté, les conflits avec les autres périphériques retenus, les fonctions de reset/boot/debug, les états au démarrage et le routage sur le schéma MB1367 exact. PA11/PA12 sont indiquées comme broches accessibles sur les connecteurs Morpho de la Nucleo ; cela ne prouve pas qu'elles soient libres sur un autre design ou une autre carte. PB6 reste une entrée de surveillance NSS pilotée par GPIO dans ce profil, pas le NSS matériel SPI1.

Sources fabricants : [datasheet STM32G474RE DS12288 Rev 6, table AF](https://www.st.com/resource/en/datasheet/stm32g474re.pdf) ; [schéma NUCLEO-G474RE MB1367 Rev C05, feuilles MCU I/O et connecteurs](https://www.st.com/resource/en/schematic_pack/mb1367-g474re-c05_schematic.pdf).


## 10. Connecteurs externes — affectation de broches et nets de carte

Cette affectation est une base de routage pour le DLC standard ; elle doit être recoupée avec le schéma électrique GM du millésime et du marché avant de considérer le connecteur compatible avec une fonction véhicule.

### J_OBD — DLC 16 broches

| Broche | Net PCB | Destination | Statut |
|---:|---|---|---|
| 1 | `OBD_SWCAN` | protection dédiée puis U5 SWCAN | voie GM candidate, confirmer sur le véhicule cible |
| 4 | `OBD_CHASSIS_GND` | retour châssis / protection | conserver distinct de la masse signal au début du schéma |
| 5 | `OBD_SIGNAL_GND` | référence signal | liaison au retour commun à arbitrer par étude CEM |
| 6 | `OBD_CAN_H` | protection dédiée puis U4 HS-CAN | paire à confirmer sur schéma véhicule |
| 14 | `OBD_CAN_L` | protection dédiée puis U4 HS-CAN | paire à confirmer sur schéma véhicule |
| 16 | `VBAT_IN` | fusible/protection d'entrée puis pré-régulateur | jamais vers un rail logique directement |
| autres | `NC` | non connecté | aucun cuivre fonctionnel au premier lot |

Les pins 1, 6 et 14 ne doivent jamais être reliées directement à un GPIO. CANH/CANL et SWCAN ont des protections et transceivers distincts. Aucune terminaison 120 Ω permanente ne doit être placée en parallèle du réseau véhicule.

### J_USB — USB-C périphérique

| Fonction | Net | Contraintes |
|---|---|---|
| D− | `USB_DM` → ESP32-S3 GPIO19 natif | respecter le routage différentiel et le plan de référence |
| D+ | `USB_DP` → ESP32-S3 GPIO20 natif | ne pas inverser D+/D− |
| VBUS | `USB_VBUS_SENSE` | détection/protection, aucun backfeed vers VBAT ou rail cible |
| CC1/CC2 | `USB_CC1` / `USB_CC2` | résistances de rôle et orientation selon le mode périphérique retenu |
| blindage | `USB_SHIELD` | raccordement châssis selon étude CEM |

Les GPIO19/20 ne sont valides que pour le périphérique USB natif de l'ESP32-S3 ; confirmer le module exact, les straps et les conflits de fonctions avant placement.

### J_BENCH — port de banc

Connecteur détrompé distinct du DLC. Prévoir des nets séparés : `BENCH_GND`, `TARGET_VREF_SENSE`, `TARGET_VCC_SW`, `BENCH_TX/RX`, `BENCH_SPI_*`, `BENCH_RESET`, `BENCH_BOOT`, `BENCH_INTERLOCK`. La liste effective des contacts et leur ordre physique restent à définir après sélection des familles d'ECU et de mémoires. Chaque ligne cible passe par buffers tri-state/adaptation de niveau et protection courant. VREF est mesurée avant toute activation ; TARGET_VCC reste coupée au reset et sur défaut.

## 11. Implantation PCB — zones et contraintes de placement

1. **Bord DLC :** connecteur J_OBD, protection transitoire au plus près des broches, puis transceivers HS-CAN/SWCAN. Minimiser les longueurs de bus et les dérivations.
2. **Zone puissance :** entrée VBAT, fusible/protection inversion/surtension, filtre et convertisseur. Garder la boucle de commutation compacte et éloigner les nœuds SW des entrées de mesure et de l'USB.
3. **Zone MCU :** ESP32-S3 et STM32G4 avec plan de référence continu ; adaptation SPI au plus près des interfaces. Les nets READY/IRQ/heartbeat restent sans pin physique jusqu'à l'allocation vérifiée.
4. **Bord USB :** J_USB, protection ESD proche du connecteur, paire D+/D− sans dérivation et conforme au guide Espressif.
5. **Bord banc opposé au DLC :** J_BENCH, mesure VREF, limite de courant, buffers et coupure matérielle. Ne pas faire traverser la zone USB par les retours de courant cible.
6. **Superviseur :** placé près de l'étage de puissance et des commandes d'inhibition TX, avec chemin de défaut indépendant des deux MCU.

Empilage de départ à étudier : **4 couches** (Top composants/signaux, L2 GND continu, L3 alimentation et signaux lents, Bottom signaux). Ce n'est pas un empilage figé : impédances USB/CAN, épaisseur cuivre, courants et dissipation doivent être validés avec le fabricant PCB. Ne pas couper le plan GND sous les paires USB/CAN sans justification d'isolation documentée.

Prévoir des testpoints sérigraphiés pour VBAT protégé, +5V_SYS, +3V3_SYS, PGOOD, TX_INHIBIT, SPI, CANH/CANL et SWCAN. Les points de test ne doivent pas permettre de contourner l'interlock.

## 12. Découpage CAO recommandé

Créer les feuilles hiérarchiques après sélection des composants exacts :
- `01_DLC_PROTECTION` : J_OBD, protections, U4/U5, options de terminaison de banc.
- `02_POWER_SUPERVISOR` : entrée VBAT, conversion, mesure V/I, superviseur, TX_INHIBIT.
- `03_MCU_USB` : ESP32-S3, USB-C, programmation/debug carte.
- `04_STM32_SPI_FDCAN` : STM32G4, horloges/reset, SPI, FDCAN et signaux de sécurité.
- `05_BENCH_PORT` : J_BENCH, VREF, buffers, limitation de courant et interlock.
- PCB racine : placement par zones, plan GND, routage, DRC et règles de fabrication.

Ces noms décrivent l'organisation CAO attendue, pas des fichiers KiCad déjà créés. Le dépôt ne contient pas les sources du dossier KiCad local mentionné dans Rev A0. Il serait incorrect de fabriquer un schéma KiCad incomplet avec des numéros de pads ou de broches non vérifiés.
