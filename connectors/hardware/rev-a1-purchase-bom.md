# CamaroDiagConnector Rev A1 — liste d'achat prototype et BOM de production

**État :** liste d'approvisionnement pour prototype de banc, distincte de la BOM de fabrication. Les composants marqués « prototype » ne rendent pas le Connector apte à être raccordé à une Camaro. Le premier montage reste exclusivement sur banc, avec alimentation limitée en courant.

## 1. Achat prioritaire — cartes de développement

| Qté | Référence exacte | Usage | Décision |
|---:|---|---|---|
| 1 | **ESP32-S3-DevKitC-1-N8R8** | Hôte USB, Wi-Fi/Bluetooth, protocole hôte et SPI maître | Acheter |
| 1 | **NUCLEO-G474RE** | Contrôle temps réel STM32G474RE, SPI esclave et FDCAN | Acheter |

Pour l'ESP32, conserver la variante N8R8 (8 MB Flash, 8 MB PSRAM, E/S 3,3 V). Ne pas commander N32R16V ou N16R8V : ces variantes WROOM-2 utilisent une E/S SPI à 1,8 V et ne correspondent pas au mapping 3,3 V du dossier Rev A1.

Sources fabricant :
- Espressif, variantes et brochage : https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html
- ST, NUCLEO-G474RE : https://www.st.com/en/evaluation-tools/nucleo-g474re.html

## 2. Achat prototype — couche physique CAN

| Qté | Référence exacte | Usage | Décision |
|---:|---|---|---|
| 1 | **TCAN-SOIC8-EVM** | Carte d'évaluation universelle TI pour transceiver CAN SOIC-8 | Acheter si disponible |
| 2 | **TCAN1042VDRQ1** | Transceiver HS-CAN automobile, VIO 3,3 V | Acheter avec l'EVM |
| 2 | **NCV7356D1R2G** | Transceiver SAE J2411 Single-Wire CAN SOIC-8 | Acheter en coupe de bande auprès d'un distributeur autorisé |
| 2 | **ESD2CANFD36DBZRQ1** | Protection ESD deux lignes HS-CAN, boîtier SOT-23-3 DBZ | Acheter pour prototype |
| 2 | **SZNUP1105LT1G** | Protection automobile candidate de ligne SWCAN, SOT-23 | Achat après vérification de la variante et du brochage |

Précisions impératives :
- Le TCAN1042V-Q1 utilise VCC 4,5–5,5 V et VIO 3,3/5 V ; le suffixe **V** et le boîtier doivent être conservés. Le composant est un transceiver physique, pas un contrôleur CAN.
- Le TCAN-SOIC8-EVM est une carte d'évaluation TI destinée aux boîtiers SOIC-8/SOT ; vérifier sa révision, le brochage et les straps avant d'y installer le TCAN1042V-Q1. L'ancienne TCAN1042DEVM n'est pas le choix d'achat : TI la marque obsolète.
- Le code **NCV7356D1R2G** est le code de commande à rechercher, pas NCV7356D1G. Le tableau du datasheet signale les variantes de conditionnement rail D1G/D2G comme discontinued, tandis que des distributeurs référencent D1R2G en coupe de bande comme actif. Vérifier le statut, le lot et l'origine au moment de la commande ; ne pas acheter de référence sans traçabilité.
- **SZNUP1105LT1G** est la variante automobile à examiner pour SWCAN. Ne pas substituer silencieusement NUP1105LT1G ou une diode TVS générique.
- ESD2CANFD36-Q1 est une protection ESD de ligne ; elle ne remplace ni la protection load-dump ni la protection de l'entrée VBAT.

Sources fabricant et distributeurs :
- TI TCAN1042V-Q1 : https://www.ti.com/product/TCAN1042V-Q1
- TI TCAN-SOIC8-EVM : https://www.ti.com/tool/TCAN-SOIC8-EVM
- TI ESD2CANFD36-Q1 / code DBZ : https://www.ti.com/product/ESD2CANFD36-Q1/part-details/ESD2CANFD36DBZRQ1
- onsemi NCV7356 : https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf
- DigiKey France NCV7356D1R2G : https://www.digikey.fr/en/products/detail/onsemi/NCV7356D1R2G/3462419
- onsemi NUP1105L / variante automobile SZNUP : https://www.onsemi.com/products/discrete-power-modules/esd-protection-diodes/nup1105l

## 3. Matériel de banc nécessaire

| Qté | Article | Exigence |
|---:|---|---|
| 1 | Alimentation de laboratoire réglable et limitée en courant | Sortie isolée si possible ; limite de courant réglable ; ne pas utiliser une batterie véhicule pour les premiers essais |
| 1 | Multimètre numérique | Mesure tension, résistance et continuité |
| 1 | Oscilloscope 2 voies minimum avec sondes adaptées | Vérification des niveaux TXD/RXD, fronts et états au reset |
| 1 | Analyseur logique compatible 3,3 V | SPI/READY/heartbeat ; entrées jamais exposées à 5 V |
| 1 lot | Câbles USB de données et fils de laboratoire courts | USB-C selon les cartes ; fils séparés pour alimentation et signaux |
| 1 lot | Supports SOIC-8/adaptateurs de prototypage et PCB d'essai | Éviter le montage des lignes CAN sur breadboard sans maîtrise des retours et parasites |
| 1 | Charge/terminaison CAN commutable de banc | Résistances de terminaison activables uniquement pour le banc, jamais 120 Ω permanente sur le véhicule |

Ne pas raccorder les cartes de développement, l'EVM ou une carte d'essai à la prise OBD du véhicule à ce stade. La limitation de courant de l'alimentation de laboratoire ne qualifie pas à elle seule une protection automobile.

## 4. Ne pas acheter avant la sélection électrique finale

Ces composants ne sont pas encore dimensionnés. Leur achat maintenant créerait un risque de référence incompatible ou de doublon :

- fusible ou eFuse d'entrée VBAT ;
- protection inversion batterie et contrôleur de surtension ;
- TVS d'entrée dimensionnée pour les profils transitoires retenus ;
- buck automobile VBAT vers +5V_SYS ;
- régulateur +3V3_SYS et séquencement ;
- superviseur/watchdog indépendant des deux MCU ;
- gates matériels TXD HS-CAN et TXD/MODE SWCAN ;
- connecteur DLC J1962 PCB et connecteurs internes ;
- USB-C, contrôleur CC éventuel et protections ESD USB ;
- composants passifs SWCAN (self, résistances, condensateurs) avant vérification de la topologie exacte et du bilan électrique ;
- PCB, Gerbers et pochoir de production.

Aucun MPN n'est figé pour ces fonctions tant que les profils de surtension, courant, dissipation, états hors tension, seuils et délais ne sont pas calculés et revus.

## 5. Composants facultatifs ou non retenus pour l'achat initial

- **TXU0304PWR** : conserver uniquement pour reproduire le banc Rev A0 si les deux domaines d'alimentation le nécessitent réellement. Les deux MCU de la carte finale sont prévus sur une logique 3,3 V commune ; le translateur n'est donc pas automatiquement requis sur le PCB Rev A1.
- Cartes ou adaptateurs OBD génériques ELM327/J2534 : non requis pour le Connector autonome et ne doivent pas être utilisés comme interface intermédiaire obligatoire.
- Programmateurs EEPROM/flash, sockets ZIF et alimentation cible : exclus du premier PCB VCI. Ils appartiennent à une future carte fille BENCH séparée.

## 6. Ordre d'achat recommandé

1. ESP32-S3-DevKitC-1-N8R8 et NUCLEO-G474RE.
2. TCAN-SOIC8-EVM + TCAN1042VDRQ1.
3. NCV7356D1R2G + protection SWCAN après contrôle du lot et du brochage.
4. ESD2CANFD36DBZRQ1.
5. Instruments et accessoires de banc manquants.
6. Aucun achat des composants d'alimentation/supervision ni fabrication PCB avant clôture de leurs calculs et choix de références exactes.

**Statut final de cette liste :** elle permet de constituer le banc de développement numérique et d'évaluer séparément les couches physiques HS-CAN/SWCAN. Elle ne constitue pas une BOM de fabrication, ne valide aucune compatibilité Camaro et n'autorise aucun raccordement véhicule.

## 7. Limite de périmètre — GMLAN multi-réseaux et J2534

**Cette liste d'achat ne constitue pas une BOM complète GMLAN ni une interface J2534.** Elle ne couvre actuellement que les composants de banc et les candidats pour une voie HS-CAN et une voie SWCAN. Ne pas commander sur cette base les composants de la VCI finale.

Le dossier de câblage réserve les broches DLC 1, 3, 11, 12 et 13 sans leur affecter de circuits. Les documents de service GM peuvent distinguer Low Speed GMLAN (DLC 1), High Speed GMLAN (6/14), Mid Speed GMLAN (3/11) et Chassis High Speed GMLAN (12/13). Cette allocation doit être vérifiée dans le schéma électrique GM correspondant exactement au millésime, marché et équipement avant routage. La présence d'une broche dans la documentation générique ne prouve pas qu'elle soit câblée ou active sur la Camaro visée.

Pour une architecture complète, la conception devra donc évaluer :
- une deuxième voie physique HS-CAN isolable pour le réseau châssis, si le schéma Camaro confirme son usage ;
- la couche physique et les modes requis pour le réseau mid-speed GM, sans présumer qu'un transceiver SWCAN donné convient à tous les débits/modes ;
- les autres voies DLC confirmées par le schéma exact ;
- les voies J1850 VPW/PWM et ISO 9141/KWP uniquement si elles sont incluses dans le périmètre J2534 annoncé et réellement nécessaires ;
- commutation matérielle, protection, filtrage, détection de court-circuit et isolement entre réseaux.

**J2534 n'est pas un composant électronique.** C'est une interface Pass-Thru normalisée comprenant matériel, firmware, transport hôte et pilote/API PC. Le produit devra choisir explicitement les éditions J2534-1/J2534-2 prises en charge, les protocoles et fonctions implémentés, puis fournir le pilote Windows et les API hôtes compatibles. La conformité ne peut pas être déduite de la présence d'un transceiver CAN ou d'une fonction nommée J2534 dans le firmware.

### Décision d'achat

Aucun transceiver VPW/PWM, K-Line, commutateur de réseau, relais de routage, deuxième canal CAN ni composant de multiplexage n'est ajouté à la liste achetable tant que :
1. le schéma électrique GM de la Camaro 2012–2015 cible n'a pas confirmé les réseaux et broches réellement utilisés ;
2. les spécifications électriques et modes de chaque protocole ne sont pas définis ;
3. l'architecture d'accès simultané/sélection des réseaux n'est pas établie ;
4. les MPN, boîtiers, brochages, contraintes de protection et footprints ne sont pas vérifiés.

La première cible logicielle/matérielle reste le diagnostic ECM E39/E39A sur le réseau confirmé, sans prétendre couvrir tous les bus du véhicule ni revendiquer une conformité J2534 complète.
