# CamaroDiagConnector — avant-projet électrique Rev A1

> **Périmètre historique :** cette architecture à deux voies HS-CAN/SWCAN ne couvre pas le PCB multi-protocoles demandé. Pour les voies DLC 3/11, 12/13, J1850, K/L-Line et la matrice J2534, se référer à `rev-a2-j2534-gmlan-architecture.md`. Ne pas utiliser les affectations DLC de ce document seules pour capturer le PCB final.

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

### J_USB — détail des contacts du réceptacle USB-C

| Contacts USB-C réceptacle | Net carte | Destination / règle |
|---|---|---|
| A4, A9, B4, B9 | `VBUS_USB` | Contacts VBUS réunis ; protection et détection de présence. Aucun lien direct vers `VBAT_IN` ou `+5V_SYS`. |
| A1, A12, B1, B12 | `GND_USB` | Contacts GND réunis ; jonction aux retours logiques/châssis définie par l'étude CEM. |
| A6, B6 | `USB_DP_CONN` | D+ des deux orientations réunis, ESD USB 2.0 au plus près de J_USB, puis ESP32-S3 GPIO20 (USB D+). |
| A7, B7 | `USB_DM_CONN` | D− des deux orientations réunis, ESD USB 2.0 au plus près de J_USB, puis ESP32-S3 GPIO19 (USB D−). |
| A5 (CC1) | `USB_CC1` | Résistance Rd dédiée vers GND_USB ; valeur/tolérance conformes au rôle UFP retenu. |
| B5 (CC2) | `USB_CC2` | Résistance Rd indépendante vers GND_USB ; ne pas relier CC1 et CC2 ensemble. |
| A8, B8 (SBU1/SBU2) | NC | Non utilisés en USB 2.0 ; pads conservés NC. |
| Coque métallique | `USB_SHIELD` | Raccordement mécanique/EMI au châssis/plan de masse à décider ; ne pas relier arbitrairement par une piste longue à GND_LOGIC. |

Chaîne de signal : J_USB → protection ESD → paire USB 2.0 → GPIO19/20. Éviter les branches de test sur D+/D−. Conserver la recommandation Espressif déjà référencée de 90 Ω ±10 % différentiel, plan de référence continu et transitions/vias minimisés.

**Séparation d'alimentation :** `VBUS_USB` reste distinct de `VBAT_IN`, `+5V_SYS` et `VREF_BENCH`. Aucun chemin passif ne doit permettre à `+5V_SYS` ou `VBAT_IN` de réinjecter du courant vers VBUS de l'hôte. Une alimentation logique depuis USB pour la maintenance, si retenue, nécessite une sélection de source/anti-retour documentée et mutuellement exclusive avec l'alimentation véhicule ; elle n'est pas sélectionnée dans Rev A1. Le seuil/diviseur de détection VBUS et sa broche MCU restent TBD jusqu'au choix du schéma d'alimentation et à la vérification des limites absolues du MCU.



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


## 10. Câblage détaillé des voies HS-CAN et SWCAN — candidat Rev A1

Cette section descend au niveau des broches et des composants d'application en s'appuyant sur les datasheets des transceivers candidats. Elle n'autorise pas encore le choix final des références, des protections externes ni du routage de fabrication.

### 10.1 Connecteur véhicule J_OBD — affectation des nets

| Broche J1962 | Net côté Connector | Fonction prévue | Règle de conception |
|---:|---|---|---|
| 1 | `OBD_SWCAN_PROT` | Single-Wire CAN GM, si présent sur le véhicule cible | Voie NCV7356 dédiée ; ne jamais relier à CANH/CANL |
| 4 | `GND_CHASSIS` | Masse châssis | Retour véhicule ; liaison aux autres domaines uniquement selon étude CEM/sécurité |
| 5 | `GND_SIGNAL` | Masse signal | Référence des mesures ; ne pas supposer qu'elle est interchangeable avec le retour puissance sans analyse |
| 6 | `OBD_CAN_H_PROT` | HS-CAN haut | Voie TCAN1042V-Q1 dédiée |
| 14 | `OBD_CAN_L_PROT` | HS-CAN bas | Voie TCAN1042V-Q1 dédiée |
| 16 | `VBAT_OBD_IN` | Batterie véhicule | Entrée de la chaîne de protection et de mesure ; jamais une alimentation logique directe |

Le câblage DLC est une affectation fonctionnelle standard à confirmer sur le schéma électrique GM correspondant à l'année, au marché et à la variante Camaro avant le faisceau final. Les broches 1 et 6/14 ne sont pas fusionnées : elles aboutissent à deux étages physiques et deux nets distincts. Prévoir une protection ESD/transitoire adaptée à chaque ligne au plus près de J_OBD, avec retour de protection court et étudié.

### 10.2 HS-CAN — TCAN1042V-Q1, package SOIC-8

| Broche U_HSCAN | Signal TI | Net côté Connector | Raccordement |
|---:|---|---|---|
| 1 | TXD | `HSCAN_TXD_MCU` | Sortie FDCAN1_TX du STM32 via interlock matériel indépendant |
| 2 | GND | `GND_LOGIC` | Plan de référence logique selon étude de retour |
| 3 | VCC | `+5V_CAN` | Rail régulé 4,5–5,5 V ; découplage local |
| 4 | RXD | `HSCAN_RXD_MCU` | Entrée FDCAN1_RX du STM32 |
| 5 | VIO | `+3V3_SYS` | Référence logique 3,0–5,5 V pour variante V ; découplage local |
| 6 | CANL | `OBD_CAN_L_PROT` | Vers protection bus puis J_OBD-14 |
| 7 | CANH | `OBD_CAN_H_PROT` | Vers protection bus puis J_OBD-6 |
| 8 | STB | `HSCAN_STB_SAFE` | Rappel matériel vers standby ; sortie superviseur/interlock pour autoriser le mode normal |

Pour la variante « V », la broche 5 est VIO et RXD est référencé à VIO ; ce n'est pas la fonction de la broche 5 sur les variantes sans suffixe V. Le composant reste en standby lorsque STB est haut ; STB bas sélectionne le mode normal. Le circuit doit donc conserver STB haut en reset, absence d'alimentation MCU, perte de heartbeat et défaut du superviseur. Le firmware seul ne constitue pas l'interlock.

Découplage de départ repris des recommandations TI : condensateur bulk typique 4,7 µF près de VCC, plus 100 nF près de VCC et 100 nF près de VIO. Les valeurs et boîtiers définitifs dépendent de la stabilité des rails, du placement et du calcul d'impédance. Ne pas monter une terminaison 120 Ω permanente sur le boîtier de diagnostic : la terminaison appartient aux deux extrémités du segment de bus. Un emplacement de terminaison de banc peut être prévu, non peuplé par défaut et commutable uniquement pour un banc isolé.

### 10.3 SWCAN — NCV7356D1R2G, SOIC-8 candidat

La fiche onsemi Rev. 14 (février 2026) donne le brochage SOIC-8 suivant. Le code de commande D1R2G correspond au boîtier SOIC-8 ; le boîtier SOIC-14 D2R2G a un brochage différent et ne doit pas partager automatiquement cette empreinte.

| Broche U_SWCAN | Signal onsemi | Net côté Connector | Raccordement |
|---:|---|---|---|
| 1 | TxD | `SWCAN_TXD_MCU` | GPIO/contrôle dédié du STM32 via autorisation matérielle indépendante |
| 2 | MODE0 | `SWCAN_MODE0_SAFE` | GPIO dédiée avec état de reset imposant le mode inactif choisi après validation |
| 3 | MODE1 | `SWCAN_MODE1_SAFE` | GPIO dédiée avec état de reset imposant le mode inactif choisi après validation |
| 4 | RxD | `SWCAN_RXD_MCU` | Entrée logique STM32 ; pull-up selon circuit d'application |
| 5 | VBAT | `VBAT_SWCAN_PROT` | Alimentation batterie protégée propre au bloc, dans la plage datasheet 5–27 V |
| 6 | LOAD | `SWCAN_LOAD_NET` | Réseau de charge/filtrage de l'application constructeur |
| 7 | CANH | `OBD_SWCAN_PROT` | Voie unique vers J_OBD-1, protection dédiée |
| 8 | GND | `GND_VEHICLE` | Retour du transceiver selon étude de masse |

Le NCV7356 est un transceiver physique SAE J2411 Single-Wire CAN, compatible GMW3089V2.4 selon onsemi. La fiche décrit 33 kbit/s typiques en mode normal et 83 kbit/s typiques pour le mode haut débit de service ; le haut débit dépend d'une charge temporaire fournie par le nœud de service et ne doit pas être activé comme mode de découverte générique.

Le circuit d'application onsemi SOIC-8 présente notamment : diode série MRA4004T3 vers `VBAT_ECU`, capacité d'entrée recommandée supérieure à 1 µF pour l'immunité aux impulsions citées par la fiche, régulateur d'application séparé, pull-up RXD de 2,7 kΩ, capacité 100 nF sur l'alimentation, réseau CANH/LOAD comprenant 6,49 kΩ, 47 µH avec 1 kΩ en parallèle, condensateurs de 100 pF et protection ESD NUP1105L. Ces éléments sont des valeurs de la figure d'application du fabricant, pas une BOM prête à copier : le chemin VBAT/régulateur doit être réconcilié avec la protection d'entrée commune Rev A1, la dissipation, les modes et les contraintes transitoires du produit. Le choix du réseau externe, notamment la charge LOAD et les protections, reste à calculer et à vérifier avant capture CAO.

### 10.4 Contrôle matériel commun des émissions

- `HSCAN_STB_SAFE`, l'autorisation de TX HS-CAN et le contrôle d'émission SWCAN doivent être tenus à l'état inactif par résistances matérielles pendant reset, boot, absence d'alimentation et défaut.
- Le superviseur/interlock doit pouvoir inhiber les deux voies sans dépendre de l'ESP32 ou du STM32. Un GPIO de firmware ne remplace pas cette coupure indépendante.
- La perte du lien SPI, de READY ou du heartbeat doit faire retomber l'autorisation TX via le circuit matériel défini ; le niveau logique exact et la temporisation de coupure restent à spécifier avec le composant d'interlock retenu.
- Les voies CAN doivent rester séparées jusqu'au connecteur. Pas de multiplexage analogique commun, de résistance de terminaison commune ni de protection partagée qui relierait SWCAN et HS-CAN.
- Prévoir les points de test côté logique (TXD/RXD/STB/MODE) et côté bus après protection, sans exposer de pads qui permettent de contourner l'interlock.

### 10.5 Décisions toujours ouvertes avant schéma KiCad et PCB

1. Référence exacte et fabricant du superviseur/interlock matériel, avec schéma de coupure TX indépendant et comportement au brownout.
2. Sélection et datasheets des protections TVS/ESD HS-CAN, SWCAN et entrée VBAT, avec capacités parasites et énergie transitoire compatibles.
3. Confirmation de la topologie de masse/châssis et de l'éventuelle isolation.
4. Dimensionnement du rail `+5V_CAN`, du rail `+3V3_SYS`, du régulateur SWCAN et des budgets thermiques.
5. Validation des variantes et empreintes exactes, notamment SOIC-8 NCV7356D1R2G et SOIC-8 TCAN1042V-Q1.
6. Allocation des nets d'interlock et du signal READY sur les GPIO de la carte finale, après choix du module ESP32-S3 et du package STM32.
7. Vérification du connecteur J1962, de la protection et des exigences GM sur Camaro 2012–2015 LFX avant faisceau véhicule.

Aucun de ces points ne doit être remplacé par une empreinte générique ou une valeur « typique » non vérifiée. Le schéma CAO peut être commencé en blocs, mais le routage PCB et les fichiers de fabrication restent suspendus jusqu'à clôture des décisions de sécurité et d'alimentation.



## 13. Contrat logique fail-safe de l'interlock TX

Cette section fixe le comportement de la chaîne d'autorisation avant la sélection du superviseur et la capture des composants. Elle complète les blocs transceiver de la section 10.4 ; ce n'est pas encore un schéma électrique qualifié.

### 13.1 Signaux à représenter sur les feuilles

| Net | Source fonctionnelle | Destination | État sûr |
|---|---|---|---|
| CD_POWER_GOOD | superviseur des rails | logique d'autorisation | bas si rail absent/hors fenêtre |
| CD_HOST_ALIVE | ESP32-S3, heartbeat surveillé | superviseur indépendant | timeout = invalide |
| CD_STM_ALIVE | STM32G4, heartbeat surveillé | superviseur indépendant | timeout = invalide |
| CD_TX_ALLOW_REQ | STM32G4, demande de session locale | superviseur indépendant | bas |
| CD_RECOVERY_LATCH | verrou matériel de défaut | superviseur indépendant | défaut mémorisé |
| CD_TX_ALLOW | sortie du superviseur | étage d'inhibition HS-CAN et SWCAN | bas |
| CD_TX_INHIBIT | état logique d'inhibition | points de contrôle / commande de coupure | haut |
| HSCAN_TXD_RAW | STM32G4 FDCAN1_TX | étage d'inhibition HS-CAN | aucune liaison directe au transceiver |
| HSCAN_TXD_SAFE | étage d'inhibition | TCAN1042V-Q1 TXD | haut (récessif) si CD_TX_ALLOW=0 |
| HSCAN_STB_SAFE | superviseur/interlock | TCAN1042V-Q1 STB | haut (standby) si CD_TX_ALLOW=0 |
| SWCAN_TX_INHIBIT | superviseur/interlock | commande d'inhibition SWCAN | mode non-émetteur validé pour le MPN retenu |

Les deux heartbeats doivent être surveillés temporellement par un watchdog matériel ; un niveau haut bloqué ne constitue pas une preuve de vie. CD_TX_ALLOW_REQ est une demande et ne doit jamais être raccordé directement à une entrée d'activation transceiver.

### 13.2 Table de vérité fail-safe

| POWER_GOOD | HOST_ALIVE valide | STM_ALIVE valide | TX_ALLOW_REQ | RECOVERY_LATCH | CD_TX_ALLOW |
|---:|---:|---:|---:|---:|---:|
| 0 | X | X | X | X | 0 |
| X | 0 | X | X | X | 0 |
| X | X | 0 | X | X | 0 |
| X | X | X | 0 | X | 0 |
| X | X | X | X | 1 | 0 |
| 1 | 1 | 1 | 1 | 0 | 1* |

* La dernière ligne autorise seulement le début d'une séquence locale d'armement. Le superviseur doit imposer une transition contrôlée, vérifier les conditions stables et mémoriser les défauts ; le simple retour d'un heartbeat ou la reconnexion USB ne doit pas réactiver automatiquement les drivers.

### 13.3 Exigences de câblage et de fonctionnement

1. CD_TX_ALLOW doit avoir un état bas garanti par matériel lorsque le superviseur est non alimenté, en reset ou en brown-out.
2. La voie HS-CAN doit cumuler deux protections : TXD forcé à l'état récessif et STB maintenu au niveau standby. La polarité et le circuit concret du clamp doivent être calculés pour le composant exact ; aucune porte logique ou résistance n'est choisie sans vérifier les niveaux et les séquences d'alimentation.
3. La voie SWCAN doit utiliser son propre chemin d'inhibition. Le mode inactif NCV7356 doit être choisi d'après la table MODE0/MODE1 et le circuit d'application du MPN SOIC-8 retenu ; aucune polarité n'est supposée dans ce contrat.
4. Le lien SPI, READY et les deux heartbeats sont des preuves de fonctionnement, jamais des autorisations directes de transmission. Une perte d'un signal surveillé fait retomber l'autorisation via le superviseur.
5. Le verrou de récupération ne peut pas être effacé par un paquet USB/SPI. La remise à zéro exige une action locale et une vérification des rails, de l'arrêt FDCAN, de l'état SPI et de l'inhibition physique.
6. Les points de test CD_TX_ALLOW, CD_TX_INHIBIT, HSCAN_TXD_RAW, HSCAN_TXD_SAFE et HSCAN_STB_SAFE doivent être accessibles sans permettre de strapper le circuit de sécurité.

### 13.4 Placement PCB associé

- Regrouper superviseur, watchdog et verrou de défaut à proximité des drivers HS-CAN/SWCAN et de la distribution d'alimentation protégée.
- Séparer les retours du convertisseur à découpage des entrées heartbeat et de mesure ; éviter les couplages qui pourraient maintenir artificiellement un heartbeat.
- Router les commandes d'inhibition de façon à éviter un court-circuit vers un rail actif qui autoriserait TX. Les nets d'autorisation ne doivent pas traverser les connecteurs de test exposés.
- Conserver les deux voies bus séparées ; le superviseur peut partager la logique de décision, pas les sorties électriques des transceivers.

### 13.5 Conditions restantes avant capture KiCad

- Choisir le superviseur/watchdog et le verrou de défaut avec seuils, délais, sortie fail-safe et comportement brown-out documentés.
- Sélectionner l'étage de clamp HS-CAN et vérifier sa table de vérité, ses niveaux et son comportement lorsque chaque rail est absent.
- Définir le circuit d'inhibition SWCAN à partir du MPN exact NCV7356D1R2G et de son réseau d'application.
- Allouer les broches physiques des heartbeats, TX_ALLOW_REQ, READY et RECOVERY_LATCH après vérification des conflits ESP32-S3/STM32G474.
- Calculer les valeurs de rappel, filtres et temporisations à partir des datasheets et du profil électrique final.

Aucun MPN de superviseur, aucune valeur passive, aucun footprint et aucune broche physique ne sont figés par ce contrat.


## 11. Supersession par l'architecture Rev A2

Le schéma électrique Rev A1 reste utile pour les domaines de puissance, le contrôle ESP32/STM32, l'USB et les principes d'interlock, mais son périmètre de bus est incomplet. Le futur schéma hiérarchique doit ajouter les voies CAN DLC 3/11 et 12/13, les PHY J1850 VPW/PWM et K-Line/L-Line, la sélection de broches J2534 et la ressource de tension programmable si le profil de conformité J2534-1 retenu l'exige. Le SWCAN reste dédié à DLC 1. Les MPN et valeurs restent à sélectionner sur datasheets exactes ; aucune copie du TCAN1042 ou du NCV7356 sur d'autres protocoles n'est permise.
