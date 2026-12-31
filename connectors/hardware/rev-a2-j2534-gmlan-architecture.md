# CamaroDiagConnector — architecture physique J2534 / GMLAN, base de capture Rev A2

**Statut :** architecture de capture et exigences de routage. Ce document corrige le périmètre physique Rev A1. Il ne constitue pas encore un schéma KiCad approuvé ni une déclaration de conformité SAE J2534.

## 1. Décision d'architecture

Le Connector est une VCI autonome. Il ne dépend d'aucun adaptateur OBD/J2534 externe. Le PCB doit séparer les voies physiques, les ressources DLC et les contrôleurs logiques. Aucun bus ne doit être raccordé directement à une GPIO.

Le premier PCB complet est défini comme une carte VCI multi-protocoles, avec :
- deux voies CAN HS indépendantes et sélectionnables (DLC 6/14 et 12/13) ;
- une quatrième voie différentielle configurable sur DLC 3/11, avec contrôleur externe SPI et PHY dédié à qualifier (Mid-Speed GMLAN ou Object High-Speed GMLAN selon variante) ;
- une voie GM Low-Speed GMLAN / SAE J2411 SWCAN sur DLC 1 ;
- une voie SAE J1850 VPW sur DLC 2 et une voie J1850 PWM sur DLC 2/10 ;
- une voie K-Line ISO 9141 / ISO 14230 sur DLC 7, avec L-Line sur DLC 15 si l'initialisation l'exige ;
- une architecture d'extension J2534-2 pour GM UART et fonctions spécifiques, uniquement après définition électrique et preuve d'usage ;
- routage des pins programmable et interverrouillé, avec haute impédance sur toute broche inactive ;
- firmware Pass-Thru, transport USB et pilote Windows séparés des circuits de couche physique.

Cette définition est un objectif de couverture matérielle, pas une affirmation que toutes les broches/réseaux sont présentes sur chaque Camaro 2012–2015.

## 2. Matrice DLC corrigée

| DLC | Fonction normalisée / GM documentée | Circuit physique à prévoir | Décision |
|---:|---|---|---|
| 1 | GM Low-Speed GMLAN / Single-Wire CAN | transceiver SWCAN dédié, réseau d'application fabricant, gate TX | voie dédiée |
| 2 | SAE J1850 VPW (J2534-1) ; terminal Class 2 GM sur certaines architectures | interface VPW dédiée et isolable | voie dédiée |
| 3 | Mid-Speed GMLAN (+) ou Object High-Speed GMLAN (+) selon véhicule/option | TJA1055T/3/2Z candidat pour Mid-Speed ISO 11898-3 ; TCAN1042V-Q1 si Object HS confirmé | canal optionnel séparé, contrôleur SPI externe |
| 4 | masse châssis | retour protégé, stratégie de masse à définir | dédié |
| 5 | masse signal | référence signal | dédié |
| 6 | HS-CAN (+) | transceiver CAN indépendant A | voie CAN A |
| 7 | ISO 9141 / ISO 14230 K-Line | transceiver K-Line automobile | voie dédiée |
| 9 | ressource J2534 programmable sur certaines configurations standard | étage de tension programmable, haute impédance par défaut | à intégrer si conformité J2534-1 revendiquée |
| 10 | SAE J1850 PWM (−) | interface PWM différentielle | voie dédiée |
| 11 | Mid-Speed GMLAN (−) ou Object HS GMLAN (−) | paire de la voie DLC 3/11 | canal optionnel séparé |
| 12/13 | Chassis HS-GMLAN (+/−) | transceiver CAN indépendant B | voie CAN B |
| 14 | HS-CAN (−) | paire du transceiver CAN A | voie CAN A |
| 15 | ISO 9141 L-Line / ressource de programmation selon standard | driver L-Line / étage programmable selon usage | haute impédance hors session |
| 16 | batterie véhicule | entrée protégée VBAT, jamais un rail logique | alimentation protégée |

**Correction importante par rapport aux schémas Rev A1 :** DLC 3/11 n'est pas à traiter comme une seconde SWCAN. Les documents Camaro décrivent selon l'option une paire Mid-Speed GMLAN (+/−) ou Object High-Speed GMLAN (+/−). La voie est donc isolée sur un PHY dédié à qualifier, et non raccordée par défaut à un transceiver HS-CAN standard. Le SWCAN GM reste sur DLC 1.

La fonction de DLC 2 dépend du véhicule : le standard J2534-1 affecte J1850 VPW à cette broche, tandis que GM peut y désigner un bus Class 2 sur des architectures concernées. Ne pas relier VPW à une interface UART ni assimiler Class 2 à SWCAN.

## 3. Ressources physiques J2534

J2534 est un contrat entre l'application, le pilote Pass-Thru et les ressources matérielles. Chaque canal physique doit réserver ses broches DLC et ses ressources de contrôle. Les demandes de canaux qui entrent en conflit doivent être refusées proprement.

### 3.1 Couche J2534-1 à couvrir avant toute revendication de conformité

| Protocole J2534 | Broches usuelles J1962 | Ressource matérielle |
|---|---|---|
| J1850VPW | 2 | PHY VPW |
| J1850PWM | 2 et 10 | PHY PWM différentiel |
| ISO9141 | 7, option L-Line 15 | PHY K-Line + driver L-Line |
| ISO14230 | 7, option L-Line 15 | PHY K-Line + driver L-Line |
| CAN | 6/14 par défaut ; pins alternatives via ressources prévues | contrôleur CAN + PHY sélectionné |
| ISO15765 | 6/14 par défaut ; pins alternatives selon canal | contrôleur CAN + ISO-TP matériel/firmware selon contrat |
| J2610 | configurations A/B et broches définies par SAE | PHY et alimentation programmable dédiés |

Les canaux J2534-1 partagent parfois des broches physiques, mais ils ne doivent jamais partager simultanément un driver actif sans arbitrage. Le firmware doit maintenir un registre d'allocation des broches et refuser les conflits avant toute activation électrique.

### 3.2 Extensions J2534-2 orientées GM

| Extension | Usage | Exigence |
|---|---|---|
| SW_CAN / SW_ISO15765 | GM Single-Wire CAN | transceiver SWCAN dédié DLC 1 et temporisations conformes |
| CAN_PS / ISO15765_PS | CAN sur broches alternatives | routage commutable vers DLC 3/11 ou 12/13 selon pin map autorisée |
| GM_UART | réseau GM propriétaire | ne pas implémenter sans définition électrique et preuve de brochage/protocole |
| autres extensions | vendor-specific | déclarer unsupported tant que PHY et sémantique ne sont pas réalisés |

Le support d'une constante API ou d'un ProtocolID ne suffit pas à déclarer le canal supporté : il faut une voie électrique complète, la réservation des pins, les timings, les erreurs, les files Rx/Tx et les contrôles d'état.

## 4. Architecture de blocs PCB

1. **J_OBD + protection d'entrée :** connecteur J1962, VBAT, retours de masse, protection impulsionnelle coordonnée par voie et mesure d'entrée.
2. **Power front-end :** fusible/eFuse, protection inversion, suppression surtension, buck automobile, rails 5 V/3,3 V, mesure et superviseur. Voir `rev-a2-power-tree-candidates.md` pour les MPN candidats et les décisions de dimensionnement.
3. **DLC routing / pin matrix :** commutation protégée, break-before-make, état haute impédance au reset, détection de conflit et mesure des broches configurables.
4. **CAN-A HS :** DLC 6/14, transceiver indépendant, protection ESD/TVS et testpoints.
5. **CAN-B chassis HS :** DLC 12/13, transceiver indépendant, protection séparée et testpoints.
6. **DLC 3/11 optionnel :** contrôleur externe MCP2518FD via SPI2 et PHY différentiel GMLAN dédié à qualifier (Mid-Speed ou Object HS selon option). Ne pas présumer un transceiver HS-CAN ISO 11898-2.
7. **SWCAN :** DLC 1, transceiver SAE J2411 et réseau LOAD/CANH fabricant.
8. **J1850 :** étages VPW et PWM séparés, chacun inhibé matériellement ; ne pas fusionner les deux PHY.
9. **K-Line/L-Line :** PHY K-Line, driver L-Line et sélection/mesure des lignes.
10. **Programmable voltage / pin supply :** génération et mesure de tension programmable J2534, limitée en courant, sélectionnable par broche et haute impédance lorsqu'inactive.
11. **MCU temps réel :** STM32G474RET6 candidat, trois contrôleurs FDCAN internes pour HS principal, chassis HS et SWCAN ; contrôleur MCP2518FD externe sur SPI2 pour la quatrième voie DLC 3/11 optionnelle. Capture d'horodatage, gestion des buffers et supervision des voies. Voir `rev-a2-stm32g474-pin-allocation.md` pour le mapping LQFP64.
12. **MCU hôte :** USB device, Wi-Fi/BLE optionnel, protocole de contrôle et transport.
13. **Safety supervisor :** watchdog indépendant, PGOOD, fault latch, gates TX par PHY, arbitrage des broches, désactivation sur perte de session.
14. **Interlock/debug/production :** gates TX et états PHY sûrs, watchdogs indépendants, supervision PGOOD, SWD, UART, testpoints protégés et identification sérigraphiée ; aucun connecteur de programmation ECU sur la VCI. Voir `rev-a2-hardware-interlock.md`.

## 5. Règles d'interconnexion et sécurité

- Chaque PHY a son propre TX gate indépendant et un état matériel récessif/inactif par défaut.
- Toutes les broches DLC non allouées sont haute impédance ; pas de pull-up/down involontaire vers VBAT ou un rail logique.
- Une broche ne peut être connectée qu'à un seul PHY actif. La commutation est break-before-make et vérifiée par le contrôleur de sécurité.
- Le routage ne commute jamais une ligne sous émission. La séquence impose fermeture du canal, inhibition TX, haute impédance, commutation, contrôle électrique, puis ouverture du canal.
- Le front-end doit tolérer la présence de VBAT sur DLC 16 et les courts-circuits raisonnablement prévisibles selon les normes retenues ; les valeurs TVS/eFuse/buck ne sont pas sélectionnées avant le profil de transitoires.
- Les domaines USB VBUS, VBAT véhicule et sorties de tension programmable sont distincts et protégés contre le retour d'énergie.
- Le firmware de la VCI ne permet pas à une application hôte brute de forcer les gates ou de contourner le registre de ressources.
- Une perte de heartbeat, brownout, surintensité, timeout ou déconnexion force l'arrêt des émissions et la libération des broches.

## 6. Décisions de composants encore ouvertes

Aucun MPN de PHY VPW, PWM, K-Line/L-Line, commutateurs analogiques haute tension, eFuse, buck, superviseur, watchdog, générateur programmable ou connecteur n'est approuvé par ce document.

Avant de figer ces références, il faut vérifier pour chaque candidat :
- plage de tension et profils transitoires supportés ;
- comportement court-circuit, inversion, surcharge et défaut de masse ;
- niveaux logiques et compatibilité 3,3 V ;
- mode veille, état hors tension et haute impédance ;
- capacités parasites, temps de montée/descente, temporisations et débit ;
- package, pinout, footprint, disponibilité et statut de cycle de vie ;
- exigences normatives applicables et dissipation thermique.

Le composant CAN-A/B (HS-CAN) peut être choisi dans la famille ISO 11898-2 selon le débit et les protections. Pour Mid-Speed DLC 3/11, TJA1055T/3/2Z est le candidat ISO 11898-3 ; pour Object HS, TCAN1042V-Q1 peut être étudié après preuve du réseau. Un contrôleur CAN externe MCP2518FD est prévu pour cette voie optionnelle ; son code de commande automotive exact reste à obtenir de Microchip. Le transceiver SWCAN reste distinct.

## 7. Données véhicule nécessaires avant le routage final

Le périmètre Camaro retenu est Gen 5, millésimes 2012–2015, moteur 3.6 LFX, ECM E39/E39A. La carte ne doit toutefois pas figer les broches actives à partir d'un schéma SS/ZL1 ou d'une documentation générique.

Les schémas 2012 V6 consultés montrent trois réseaux de diagnostic : Low-Speed GMLAN DLC 1, HS-GMLAN principal DLC 6/14 et HS-GMLAN Bus 2 DLC 12/13. Une documentation de câblage 2013 Camaro 3.6L LFX indique aussi Mid-Speed GMLAN (+/−) sur DLC 3/11 avec l'option UPH. Une fiche 2015 ZL1 confirme le même brochage optionnel, tandis qu'une fiche 2016 Camaro LT 3.6L montre les pins 3/11 non occupées ; ce dernier millésime est hors cible mais confirme que la présence est variante-dépendante. Le PCB doit donc réserver une quatrième voie 3/11 indépendante, sans l'activer par défaut et sans présumer du PHY tant que le schéma OEM exact par année/options n'est pas vérifié. La matrice finale doit être remplie par année, marché et variante à partir du schéma OEM exact :
- DLC pin 1 : présence, raccordement, vitesse et modules sur Low-Speed GMLAN ;
- DLC 2 : Class 2 / VPW, présence et usage ;
- DLC 3/11 : présence et identité exacte du réseau ;
- DLC 6/14 : réseau ECM et débit ;
- DLC 7/15 : K/L-Line présente ou absente ;
- DLC 12/13 : réseau châssis présent ou absent ;
- brochage et identité ECM E39/E39A, alimentation et masses de l'interface ;
- éventuels réseaux supplémentaires requis par les fonctions CamaroDiag visées.

Tant que ces preuves ne sont pas attachées au dossier, les canaux restent indépendants et configurables, mais aucun véhicule n'est déclaré compatible sur l'ensemble des broches.

## 8. Livrables CAO requis pour déclarer le PCB complet

- projet KiCad versionné avec feuilles hiérarchiques et symboles de bibliothèque ;
- schéma complet avec références, valeurs, MPN, nets, connecteurs et testpoints ;
- footprints liés aux MPN exacts, vérifiés sur datasheets et land patterns fabricants ;
- PCB avec stack-up, classes de nets, largeur/clearance calculées, plans de retour et keep-outs ;
- BOM achat avec fabricants, MPN, alternatives approuvées, quantités et statut d'approvisionnement ;
- fichiers de fabrication Gerber/ODB++, perçage, pick-and-place, assemblage et plans mécaniques ;
- rapports ERC/DRC sans erreurs non justifiées, revue de layout, calcul thermique et de puissance ;
- procédure de bring-up banc et matrice de vérification des PHY, interlocks et états hors tension.

Aucun de ces fichiers de fabrication ne doit être généré à partir de la seule architecture présente ici. Le jalon « PCB complet » n'est atteint qu'une fois ces artefacts présents et cohérents.

## 11. Références documentaires de départ

- SAE J2534-1_0500:2022 — tables DLC, ProtocolID, ressources de canaux et alimentation programmable.
- SAE J2534-2 — extensions de sélection des broches et protocoles optionnels GM SWCAN/GM UART.
- Documentation de service GM Camaro — définition DLC X84 et réseaux Low-Speed, Mid-Speed/Object, High-Speed et Chassis High-Speed.
- [TI TCAN1042V-Q1](https://www.ti.com/product/TCAN1042V-Q1) — transceiver HS-CAN ISO 11898-2, une voie.
- [TI ESD2CANFD36-Q1](https://www.ti.com/product/ESD2CANFD36-Q1) — protection ESD CAN, pas une protection load-dump.
- [onsemi NCV7356](https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf) — transceiver SAE J2411 SWCAN.
- [ST L9637 product page](https://www.st.com/en/automotive-analog-and-power/l9637.html) et [datasheet](https://www.st.com/resource/en/datasheet/l9637.pdf) — E-L9637D013TR, SO-8 automotive, ISO 9141 K-Line.
- [NXP TJA1055T product page](https://www.nxp.com/products/TJA1055T) et [datasheet](https://www.nxp.com/docs/en/data-sheet/TJA1055.pdf) — transceiver CAN fault-tolerant actif, 125 kbit/s, variante /3 pour logique 3 V.
- [NXP TJA1054A](https://www.nxp.com/products/TJA1054A) — ancien transceiver fault-tolerant désormais en fin de vie, non retenu.
- [NXP AU5780A datasheet](https://media.digikey.com/pdf/Data%20Sheets/NXP%20PDFs/AU5780A_2.pdf) et [DigiKey lifecycle](https://www.digikey.fr/en/products/detail/nxp-usa-inc/AU5780AD-112/1023535) — référence J1850 VPW obsolète, non retenue pour production.
- [SAE J2534-1_0500:2022](https://www.normsplash.com/FreeDownload/175889317/SAE-J-2534-1-0500-2022-en.pdf) — brochage, ProtocolID et alimentation programmable.
- [Camaro 2012 V6-3.6L — Data Communication Schematics](https://charm.li/Chevrolet/2012/Camaro%20V6-3.6L/Repair%20and%20Diagnosis/Powertrain%20Management/Computers%20and%20Control%20Systems/Information%20Bus/Diagrams/Electrical%20Diagrams/) — feuilles High Speed GMLAN, High Speed GMLAN Bus 2 et Low Speed GMLAN.
- [Camaro 2013 V6 3.6L LFX — schémas de câblage et connecteur X84](https://es.scribd.com/document/884793514/Diagrama-Electrico-Chevrolet-Camaro-2013-3-6l) — pins 3/11 Mid-Speed GMLAN marquées option UPH ; source secondaire, à corroborer par schéma GM natif.
- [Camaro 2015 ZL1 X84 DLC](https://lemon.dogeware.me/Chevrolet/2015/Camaro%20ZL1%2C%202D%20Coupe%2C%20Standard%20Trans/Repair%20and%20Diagnosis%20%28Single%20Page%29/Electrical/Body%20Electrical/Wiring%20Systems%20And%20Power%20Management%20-%20Component%20Connector%20End%20Views%20-%20Q17%20To%20X85%20%28X3%29/Component%20Connector%20End%20Views/X84%20Data%20Link%20Connector/) — pin 3/11 Mid-Speed GMLAN (+/−), variante non-LFX.
- [Camaro 2016 LT 3.6L X84 DLC](https://lemon-manuals.org.ua/Chevrolet/2016/Camaro%20LT%2C%202D%20Convertible%2C%203.6L%20Eng%20VIN%20S%2C%20Automatic%20Trans/Repair%20and%20Diagnosis/Electrical/Wiring%20Diagrams/Wiring%20Systems%20And%20Power%20Management%20-%20Component%20Connector%20End%20Views%20-%20S13P%20To%20X92/Component%20Connector%20End%20Views/X84%20Data%20Link%20Connector/) — pin 3/11 non occupées sur ce millésime ultérieur, preuve de variation.
- [GM Mid-Speed GMLAN](https://www.seattleautomotive.com/files/EL06-7401SEM-1.pdf) — niveaux physiques et débit documentés pour les applications qui utilisent réellement ce réseau ; ce n'est pas une preuve de présence sur la Camaro 2012–2015 LFX.
- Datasheets fabricants de chaque PHY et composants de protection, à lier à la BOM finale avant capture.


## 10. Étude préliminaire des couches physiques J1850 et Mid-Speed

- **J1850 VPW :** le transceiver intégré NXP AU5780A est un candidat historiquement adapté (10,4 kbit/s et mode 4X), mais les références AU5780AD,112 / AU5780AD,118 sont signalées obsolètes et non fabriquées chez les distributeurs consultés. Il ne faut donc pas le retenir pour un nouveau PCB de production ni acheter des stocks anciens sans analyse de cycle de vie. Une solution discrète ou un composant alternatif actif doit être conçue et qualifiée à partir de la norme.
- **J1850 PWM :** les sources techniques consultées décrivent un étage de puissance discret et une logique de contrôle dédiée, plutôt qu'un transceiver automobile courant à acheter. Le PCB devra séparer le driver BUS+ et le driver BUS−, la réception différentielle, la limitation de courant et les protections ; les valeurs et semi-conducteurs restent à concevoir à partir des exigences SAE et de la charge bus.
- **Mid-Speed GMLAN :** la documentation GM consultée indique jusqu'à 125 kbit/s et des niveaux distincts sur les deux conducteurs (CAN+ : récessif 0 V / dominant 3,6 V ; CAN− : récessif 5 V / dominant 1,4 V), correspondant à la famille CAN basse vitesse/fault-tolerant ISO 11898-3. Le TJA1055T/3/2Z NXP est actif, SO14, supporte 125 kbit/s et l'interface directe MCU 3 V ; c'est le candidat prioritaire pour la voie Mid-Speed. TJA1054A est en fin de vie et exclu. La conformité exacte au profil GMLAN Camaro doit encore être confirmée sur le schéma OEM.
- **K-Line :** ST L9637 est actif et en production. Le MPN automobile E-L9637D013TR (SO-8) est disponible dans le catalogue ST ; VS = 4,5–36 V (40 V transitoires), VCC = 3–7 V, entrée TX TTL, RX/LO référencés à VCC et sortie K limitée en courant (60 mA typ.). VCC peut donc être étudié à 3,3 V pour compatibilité MCU, mais les caractéristiques sont testées à 5 V et la conformité à 3,3 V doit être revue ligne par ligne. Le bloc L-Line utilise LI/LO comme comparateur ; le driver L-Line externe reste à concevoir. Les protections/filtrages externes et les timings ISO 14230 restent à fermer.

Conséquence achat : ne pas commander AU5780A (obsolète), ni des composants discrets J1850/PWM sur la base de schémas de tiers. L9637 reste un candidat documentaire, pas une référence de production approuvée.


## 10.1 Exigences de l'alimentation programmable J2534-1:2022

Pour revendiquer la conformité à la révision J2534-1:2022, l'étage programmable ne peut pas être remplacé par un simple rail 5 V. La spécification consultée indique : sortie 5 à 20 V, pas de 0,1 V, précision ±2 %, source jusqu'à 150 mA, capacité de sink jusqu'à 300 mA uniquement pour SHORT_TO_GROUND sur DLC 15, et état PIN_OFF à haute impédance (500 kΩ). La tension doit être affectable par logiciel à une seule broche à la fois parmi les broches prescrites par la norme ; les ressources de broches et les fonctions de bus doivent être mutuellement exclusives. La carte doit mesurer la tension réellement délivrée et la couper matériellement sur reset, défaut, déconnexion ou conflit. Ces chiffres sont des exigences de conception à implémenter et vérifier, pas des mesures déjà réalisées.



## 11. Re-baseline fonctionnelle sur VXDIAG VCX FD

Le benchmark matériel/fonctionnel n'est plus VCX PLUS : il est désormais VXDIAG VCX FD. La référence complète, les sources et les réserves sont dans `rev-a2-vcx-fd-reference-architecture.md`.

Conséquences :
- viser trois canaux CAN FD indépendants simultanés au minimum, chaque voie avec contrôleur, PHY, protection et inhibition TX propres ;
- intégrer DoIP véhicule Option 1/2 et séparer PHY Ethernet véhicule du réseau hôte ;
- prévoir une matrice de routage DLC protégée, car une interface multimarque doit pouvoir affecter les broches OBD à plusieurs protocoles sans connexions parallèles ;
- maintenir des PHY distincts pour ISO 11898-2, ISO 11898-3, SWCAN, K-Line/L-Line, J1850 VPW/PWM et LIN ;
- traiter USB-C, Ethernet et WLAN dans un domaine réseau séparé du temps réel ;
- conserver le STM32G474 comme candidat de prototype trois-FDCAN, mais ne plus figer le couple ESP32-S3/STM32G474 comme architecture finale avant étude du domaine réseau et des performances multi-protocoles.

Le VCX FD n'est pas annoncé comme universel en licences : la FAQ VXDIAG indique une couverture actuelle GM/Ford/Mazda pour cette variante. Les API J2534, ISO 22900 et RP1210 ne remplacent ni les licences OEM ni les comptes en ligne. Voir les sources et les distinctions dans le document de référence.

Le diagramme de blocs `rev-a2-vcx-fd-block-architecture.mmd` est une topologie logique destinée à guider la future capture hiérarchique. Il ne représente pas encore un schéma électrique.


## 12. Budget de contrôleurs corrigé pour trois CAN FD simultanés

La première allocation A2 consommait FDCAN3 pour SWCAN et réservait un seul contrôleur externe pour Mid-Speed. Elle ne pouvait donc pas fournir trois CAN FD simultanés. Ce mapping est remplacé par la matrice `rev-a2-vcx-fd-channel-controller-matrix.md` :
- FDCAN1/2/3 exclusivement réservés à CAN-FD A/B/C ;
- un contrôleur externe indépendant pour SWCAN + PHY NCV7356 ;
- un second contrôleur externe indépendant pour Mid-Speed + PHY TJA1055 ;
- DoIP par Ethernet véhicule séparé.

Budget provisoire : cinq contrôleurs CAN indépendants pour cinq réseaux CAN pouvant être simultanés. Le MCP2518FD reste un candidat pour les deux contrôleurs externes, mais il en faudrait deux composants distincts ; les MPN automotive exacts et le budget SPI/IRQ ne sont pas encore validés. Les anciennes affectations de FDCAN3 au SWCAN sont supersédées.
