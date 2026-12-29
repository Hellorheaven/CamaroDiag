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
