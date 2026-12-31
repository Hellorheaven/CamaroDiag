# Rev A4 — comparaison des plateformes Linux hôtes

**Statut :** étude de sélection ; aucune carte hôte Linux n'est gelée et aucun achat n'est requis. Cette étude ne modifie pas l'architecture de sécurité de la base.

## 1. Rôle invariant du calculateur Linux

La carte Linux est un **hôte logiciel optionnel**, pas le contrôleur des bus automobiles. L'architecture produit reste :

- ESP32-S3 permanent : connectivité directe Android/PC, broker de sessions et passerelle unique vers les deux STM32G4 ;
- deux STM32G4 : propriétaires des interfaces physiques et des fonctions temps réel ;
- carte Linux : exécution du pont CamaroDiag natif, services Linux et extensions réseau éventuelles ; liaison à l'ESP32-S3 seulement ;
- Android et PC doivent continuer à fonctionner lorsque la carte Linux est absente, arrêtée ou retirée.

La carte Linux ne devient jamais maître SPI des STM32G4 et ne commande aucune sortie TX, gate, SAFE_PERMIT, alimentation ECU ou VPROG. Son interface interne candidate reste UART 3,3 V full-duplex avec contrôle de flux RTS/CTS, sous réserve du dimensionnement électrique et du brochage définitif.

## 2. Contrat commun pour cartes SBC interchangeables

L'objectif est que les cartes filles et le logiciel CamaroDiagConnector ne dépendent pas du brochage natif propre à une marque de SBC. **Toutes les SBC candidates doivent présenter le même connecteur d'extension standardisé côté produit**, avec le même brochage fonctionnel, les mêmes niveaux électriques et le même contrat de communication vers l'ESP32-S3.

Les SBC du commerce n'ont pas toutes le même connecteur ni le même pinout natif. On ne prétend donc pas qu'une ODROID, une Orange Pi, une Raspberry Pi ou une carte A20 soit directement enfichable sur le même connecteur. La compatibilité est obtenue par :
- un connecteur standard unique sur la carte porteuse / interface hôte CamaroDiag ;
- un petit adaptateur passif ou une carte porteuse spécifique à chaque famille/modèle de SBC, qui traduit son UART, son contrôle de flux et son alimentation vers ce connecteur commun ;
- aucune carte fille fonctionnelle ne se raccorde directement aux GPIO natifs variables de la SBC.

### Brochage fonctionnel commun — à figer électriquement

| Signal logique | Direction côté SBC | Règle |
|---|---|---|
| GND | — | Référence commune, retours dimensionnés |
| +5V_HOST | Entrée SBC ou sortie limitée selon variante retenue | Pas d'alimentation bidirectionnelle ; rôle et protection à figer |
| HOST_TX | SBC → ESP32-S3 | UART logique 3,3 V |
| HOST_RX | ESP32-S3 → SBC | UART logique 3,3 V |
| HOST_RTS | SBC → ESP32-S3 | Contrôle de flux matériel si retenu |
| HOST_CTS | ESP32-S3 → SBC | Contrôle de flux matériel si retenu |
| HOST_PRESENT | SBC → base | Détection de présence, état sûr par défaut |
| HOST_WAKE / RESET | Réservé | Ne pas relier à une commande de sécurité ou de bus automobile |

Les numéros de broches physiques, le type de connecteur, le détrompage, la séquence d'alimentation, le budget de courant, les protections ESD et les états au démarrage restent à définir après choix du connecteur et vérification des cartes adaptatrices. Tous les signaux logiques doivent être explicitement adaptés en 3,3 V ; aucune tolérance 5 V n'est présumée. Le SBC ne reçoit aucune autorité sur les transceivers, TXD, SAFE_PERMIT, ECU power ou VPROG.

### Contrat logiciel commun

- Une seule interface de transport documentée vers l'ESP32-S3 : protocole de liaison versionné, framing, contrôle de flux, timeouts, reprise de session et identification de version.
- Même service/CLI et mêmes commandes utilisateur sur les SBC prises en charge ; différences limitées au paquet système, à l'architecture CPU, au Device Tree, au pilote UART et à la configuration de démarrage.
- Construire des paquets par architecture (notamment armhf/arm64/amd64 selon dépendances réellement supportées) à partir d'une base de code commune. Une image système binaire unique pour toutes les architectures n'est pas présumée.
- Fournir une configuration matérielle déclarative par modèle/adaptateur ; le logiciel ne doit pas déduire le pinout à partir du seul nom commercial.
- Une SBC non supportée par un noyau maintenu, un pilote UART fiable ou le contrat de broches ne doit pas être déclarée compatible, même si le programme se compile.

Le but est une interchangeabilité au niveau du produit : remplacer la SBC ou son adaptateur ne change ni les cartes filles, ni le firmware des STM32/ESP32, ni le protocole applicatif. Les différences spécifiques restent confinées à l'adaptateur et à la couche de démarrage/transport Linux.

Le brochage et les règles électriques communs sont détaillés dans [la spécification du connecteur hôte SBC interchangeable](rev-a4-sbc-host-connector-spec.md). Ce contrat s'applique à toutes les familles comparées ; chaque modèle exige son adaptateur documenté.

## 3. Familles comparées

| Famille | Exemples à étudier | Points forts | Risques / limites | Rôle proposé |
|---|---|---|---|---|
| ARM64 haute performance | Radxa ROCK 5B/5B+, Orange Pi 5 Plus, Banana Pi BPI-M7, NanoPi R6S, ODROID-M2, Khadas Edge2 | SoC RK3588/RK3588S2, options RAM importantes, eMMC/NVMe selon carte, Ethernet rapide sur certains modèles | Support Linux, noyau, pilotes, connecteurs UART et mises à jour variables selon fabricant ; certaines cartes sont surdimensionnées ou coûteuses | Famille ARM64 à comparer |
| ARM64 compacte / économique | ODROID-C5, Raspberry Pi 4/5, autres SBC ARM64 maintenues | Faible consommation possible, formats compacts, eMMC sur certaines références | Performances et E/S limitées selon modèle ; vérifier UART exposé, PCIe/USB et maintenance logicielle | Candidats économiques / prototypes |
| x86-64 basse consommation | ODROID-H5 (Intel N300), cartes Intel N100/N97, mini-PC x86-64 | Compatibilité x86-64 native, outils Linux courants ; H5 expose UART TX/RX/RTS/CTS 3,3 V | H5 plus grand et alimentation 11–20 V ; prix et dissipation à intégrer ; connecteur UART doit être câblé proprement | Candidate x86-64 à examiner |
| x86-64 industriel | UP 7000 et cartes industrielles équivalentes | Watchdog, TPM, UART/GPIO, support OS publié et disponibilité longue annoncée selon modèle | Prix et alimentation plus élevés ; vérifier les SKU exacts et la plage thermique | Option si robustesse/longévité prioritaires |
| x86 32 bits (i686) | Anciennes cartes Atom / PC industriels anciens | Peut exécuter des binaires Linux 32 bits historiques | Matériel ancien, faible marge, disponibilité et sécurité de maintenance défavorables | Compatibilité logicielle héritée uniquement |

Exemples supplémentaires vérifiés sur les fiches fabricants :
- ODROID-H5 : Intel N300 x86-64, connecteur 24 broches avec UART TXD/RXD/RTS/CTS en 3,3 V ; entrée 11–20 V ; consommation idle headless annoncée autour de 3,3 W ; format 120 × 120 mm : https://www.hardkernel.com/shop/odroid-h5/
- ODROID-M2 : RK3588S2 ARM64, eMMC intégré, M.2 NVMe et UART console ; vérifier la distribution Linux et l'accès UART utilisable en production : https://www.hardkernel.com/shop/odroid-m2-with-8gbyte-ram/
- ODROID-C5 : Amlogic S905X5M, eMMC optionnel, UART console et GPIO ; absence de PCIe et d'USB 3.0 : https://www.hardkernel.com/shop/odroid-c5/
- Banana Pi BPI-M7 : RK3588, 8/16/32 Go RAM, eMMC et double Ethernet 2,5 Gb/s : https://docs.banana-pi.org/en/BPI-M7/BananaPi_BPI-M7
- NanoPi R6S : RK3588S, eMMC, UART debug 3,3 V et plusieurs UART annoncés : https://www.friendlyelec.com/index.php?product_id=289&route=themecontrol%2Fproduct
- Khadas Edge2 : RK3588S2, eMMC, connecteur pogo exposant UART ; les interfaces accessibles dépendent du boîtier/version : https://www.khadas.com/product-page/edge2

Références de départ :
- Radxa ROCK 5B/5B+ : RK3588, Cortex-A76 + Cortex-A55, options mémoire et stockage selon révision : https://docs.radxa.com/en/rock5/rock5b/getting-started/introduction
- Orange Pi 5 Plus : RK3588, double Ethernet 2,5 Gb/s et NVMe selon la fiche de la carte : https://dietpi.com/
- UP 7000 : Intel N-series dont N100/N97, UART, watchdog, TPM et Ubuntu listé par le fabricant : https://up-board.org/up-7000/

Les liens servent à identifier les gammes ; les fiches techniques exactes de la révision retenue devront être archivées avant achat ou intégration.

### Plateforme de référence prioritaire : Raspberry Pi 2 / Raspberry Pi 3

La première famille d'adaptateurs à développer est Raspberry Pi 2 Model B et Raspberry Pi 3 Model B/B+. Ces cartes partagent le header GPIO 40 broches et les lignes UART0 PL011 : GPIO14 TXD0 (broche physique 8), GPIO15 RXD0 (10), GPIO16 CTS0 (36) et GPIO17 RTS0 (11). Le même adaptateur mécanique peut donc couvrir les deux générations, sous réserve de la révision de carte et de l'encombrement.

Le Pi 2 utilise UART0 comme port primaire par défaut. Sur Pi 3, le PL011 est affecté au Bluetooth par défaut : il faut désactiver Bluetooth ou le déplacer sur mini-UART avec le Device Tree overlay miniuart-bt et la configuration d'horloge décrite par Raspberry Pi. Dans les deux cas, la console série doit être désactivée et le port matériel conservé. Les UART sont en 3,3 V. Références : [documentation UART Raspberry Pi](https://www.raspberrypi.com/documentation/computers/configuration.html) et [spécification de l'adaptateur Pi 2/3](rev-a4-sbc-host-connector-spec.md).

La famille Pi 2/3 devient la **première plateforme de référence de l'adaptateur SBC**, avant la LIME2 et les autres cartes. Cela ne signifie pas que le Pi remplace l'ESP32-S3 : il reste une SBC Linux optionnelle raccordée au broker ESP32-S3.

### Candidate ARM32/ARMv7 complémentaire : Olimex A20-OLinuXino-LIME2

La LIME2 mérite une place explicite dans la comparaison d'occasion : son GPIO-1 expose PG6/PG7/PG8/PG9 sur les broches 17/19/21/23, correspondant au UART3 TX/RX/RTS/CTS du SoC A20. Le Device Tree Linux fournit un groupe de broches UART3 PG6–PG9. Elle pourrait donc satisfaire le transport série matériel complet sans adaptateur USB-UART, sous réserve de la révision PCB, du Device Tree et de la disponibilité d'une image maintenue. Voir [spécification d'adaptation SBC](rev-a4-sbc-host-connector-spec.md), [manuel Olimex](https://www.olimex.com/Products/OLinuXino/A20/A20-OLinuXino-LIME2/resources/A20-OLinuXino-LIME2-UM.pdf) et [Device Tree A20](https://kernel.googlesource.com/pub/scm/linux/kernel/git/arm64/linux/%2B/refs/heads/for-next/core/arch/arm/boot/dts/allwinner/sun7i-a20.dtsi). Les signaux PG8/PG9 sont multiplexés avec d'autres fonctions : les réserver dans le Device Tree est obligatoire. Cette candidate est intéressante pour le marché de l'occasion, mais n'est pas encore validée.

## 3. Recommandation provisoire

Ne pas choisir un modèle Raspberry Pi comme dépendance d'architecture. Définir d'abord une **cible Linux portable** et conserver au moins deux profils de livraison :

1. **ARM64 (aarch64)** : cible principale pour une carte SBC compacte ; ROCK 5B+ et Orange Pi 5 Plus sont les premières candidates à comparer.
2. **x86-64 (amd64)** : cible alternative officiellement prise en charge ; une carte Intel N100 économique ou une UP 7000 si les exigences industrielles justifient le coût.

Le profil **ARM32 hard-float (armhf)** peut rester livré tant que les cartes Pi 32 bits et les déploiements existants le justifient, mais il ne doit pas contraindre le nouveau matériel. Le profil **i686** ne doit pas être ajouté au matériel de référence : le maintenir seulement si une dépendance logicielle ou un parc existant le réclame réellement.

Attention aux noms : `armhf` désigne l'ABI ARM 32 bits hard-float, tandis que `i686` désigne x86 32 bits. Ce ne sont pas des cibles interchangeables. `amd64` désigne couramment x86-64 et fonctionne aussi sur les processeurs AMD64.

## 4. Contrat logiciel à imposer à toutes les plateformes

Le pont Linux doit être indépendant du modèle de carte et ne dépendre que de :
- Linux avec noyau et espace utilisateur supportés ;
- architecture CPU et ABI déclarées dans le paquet ;
- UART série 3,3 V accessible via un pilote série standard, avec RTS/CTS si retenu ;
- alimentation et état de démarrage contrôlés par la base ;
- stockage persistant pour configuration et journaux bornés, sans dépendance à une carte microSD fragile ;
- service systemd (ou mécanisme équivalent), permissions série explicites, journaux bornés et arrêt propre ;
- aucune émission automatique ni reprise de session après reboot ou perte de lien.

Le backend actuel du pont Linux est limité à USB CDC `/dev/ttyACM*` et `/dev/ttyUSB*` à 115200 bauds ; il ne constitue pas encore le transport UART GPIO requis. La sélection d'une carte ne rend donc pas l'interconnexion opérationnelle.

## 5. Compatibilité déjà prévue dans le dépôt

La documentation et la chaîne de livraison du pont Linux C++20 déclarent déjà les cibles Debian suivantes : `amd64`, `arm64` et `armhf`. Le README Linux indique une construction native pour ces trois architectures et la matrice du workflow de distribution prévoit Debian 13 pour chacune. Cela signifie que le choix d'une carte x86-64 n'impose pas de créer une nouvelle architecture logicielle : **amd64 est déjà une cible de distribution prévue**.

Cette constatation porte sur les cibles de compilation/paquetage déclarées dans le dépôt, pas sur une validation récente de leurs paquets ni sur la disponibilité du transport UART GPIO. Aucune exécution de workflow, compilation ou test n'a été lancée dans cette reprise. Aucune cible `i686` n'est déclarée dans cette matrice.

## 6. Critères de comparaison avant gel

Chaque candidate devra être notée sur la même grille, sans déduire une capacité du seul SoC :

- image Linux maintenue, noyau, mises à jour de sécurité et disponibilité des sources ;
- démarrage fiable après coupure et comportement après brownout ;
- UART matériel exposé, RTS/CTS réel, niveaux 3,3 V et possibilité de désactiver les consoles de boot ;
- stockage eMMC/NVMe préférable à microSD seule ;
- consommation au repos et en charge, plage d'entrée d'alimentation, dissipation et refroidissement ;
- température de fonctionnement, vibration, connectique verrouillable et montage mécanique ;
- disponibilité du fabricant, durée de vie, révisions et documentation ;
- prix complet avec alimentation, stockage, refroidissement, connecteurs et boîtier ;
- construction des paquets et dépendances pour aarch64, armhf et amd64.

La carte doit être intégrable sans soudure CMS par l'utilisateur : connecteur/câble préassemblé ou petit faisceau, module prêt à l'emploi et éventuelle carte porteuse assemblée en usine.

## 7. Filtre budgétaire et prix publics observés

Le coût de la carte Linux ne doit pas être confondu avec le coût de la base autonome. L'objectif matériel historique de la base CamaroDiagConnector reste inférieur à 70 € ; aucune carte Linux chère ne doit être imposée dans cette enveloppe.

Prix publics relevés à titre indicatif lors de la comparaison (prix et stocks variables, hors accessoires et parfois hors livraison/import) :
- Raspberry Pi Zero 2 W : environ 17,90–17,94 € TTC chez des revendeurs européens. Son prix est intéressant, mais ses 512 Mo de RAM, son unique USB OTG et ses limites de connectique doivent être confrontés au logiciel réellement exécuté ; ce n'est pas automatiquement la carte recommandée.
- ODROID-C4 2 Go : environ 61,35 € chez un distributeur européen, hors alimentation/boîtier. Cette seule carte consommerait presque toute l'enveloppe cible du connecteur : candidate de prototype seulement si elle est déjà disponible ou si le budget Linux est séparé.
- ODROID-C4 4 Go : environ 94,90 € chez un revendeur européen, hors expédition ; trop cher pour être intégré à la base à moins de justifier un budget séparé.
- ODROID-C5 : environ 92,04 € TTC chez un distributeur britannique/UE affiché, hors accessoires et expédition ; écarté de la catégorie économique à ce prix.
- ODROID-M2 16 Go : environ 280,08 € TTC chez un distributeur européen ; hors cible pour ce projet.
- ODROID-H5 : 230 USD sur la boutique fabricant, taxes, droits et frais non inclus ; hors cible économique.
- Banana Pi BPI-M7 : 476,85 € chez un vendeur européen consulté ; clairement surdimensionné et hors budget.

Sources tarifaires consultées :
- Raspberry Pi Zero 2 W : https://shop.pimoroni.com/en-eu/products/raspberry-pi-zero-2-w
- ODROID-C4 2 Go : https://www.odroid.nl/index.php?product_id=1190&route=product%2Fproduct
- ODROID-C4 4 Go : https://www.reichelt.com/fr/fr/shop/produit/odroid_c4_4x_2_0_ghz_4_go_de_ram-283467
- ODROID-C5 : https://www.odroid.co.uk/hard-kernel/Odroid-C5
- ODROID-M2 : https://www.reichelt.com/fr/fr/shop/produit/odroid_m2_4x_2_3_ghz_16_go_de_ram-387417
- ODROID-H5 : https://www.hardkernel.com/shop/odroid-h5/
- Banana Pi BPI-M7 : https://banana-pi.eu/produit/banana-pi-bpi-m7/

Marché de l'occasion (instantané de recherche, 2026-12-30 ; annonces susceptibles de disparaître) :
- ODROID-C2 2 Go avec RTC et boîtier DIN : annonce eBay à 24,63 €. C'est un exemple particulièrement intéressant à étudier, mais il faudra vérifier la génération du SoC, l'image Linux maintenue et la disponibilité réelle des GPIO/UART avant achat : https://www.ebay.fr/itm/960224879953
- Raspberry Pi 2 Model B : annonce Leboncoin à 20 € avec boîtier et alimentation ; à réserver à des essais si ses ressources et son support logiciel conviennent : https://www.leboncoin.fr/ck/ordinateurs/carte-raspberry
- Raspberry Pi 3 B+ : annonce Leboncoin à 40 € à Valence ; prix à comparer à une carte plus récente ou à un lot complet : https://www.leboncoin.fr/ck/accessoires_informatique/raspberry
- Orange Pi 3 LTS 2 Go / 8 Go eMMC : annonce Leboncoin à 45 € ; vérifier que le prix comprend bien la carte seule et que l'état/stockage sont corrects : https://www.leboncoin.fr/ck/ordinateurs/boitier-serveur/p-2

Ces annonces démontrent qu'il existe des pistes d'occasion, mais ne constituent ni un prix moyen ni une recommandation d'achat. Une carte à 20–45 € n'est intéressante que si elle est complète, saine, supportée par une distribution maintenue et dispose du transport série requis. Éviter les vieux modèles simplement parce qu'ils sont peu chers : support noyau, stockage, RAM, UART/RTS/CTS et consommation doivent rester vérifiés.

Conséquence de conception :
1. Le connecteur doit fonctionner sans SBC Linux.
2. La carte Linux est un accessoire optionnel, acheté séparément ou fournie par l'utilisateur.
3. La cible économique doit être recherchée autour de 20–35 € carte seule, mais aucun modèle ne sera déclaré retenu avant d'avoir confirmé qu'il exécute réellement le pont nécessaire, avec une connectique UART adaptée et un support Linux acceptable.
4. Si aucune carte adéquate n'entre dans cette fourchette, mieux vaut conserver l'option Pi déjà possédé par l'utilisateur que d'imposer une carte neuve coûteuse.
5. Le prix complet doit inclure alimentation/régulation, stockage, refroidissement, connectique, boîtier et frais de livraison ; le prix carte seule ne suffit pas.

## 8. Décisions non prises

- aucun modèle de carte Linux n'est encore sélectionné ;
- aucune interface UART/RTS/CTS ni broche n'est gelée ;
- aucun budget d'alimentation ou de dissipation n'est alloué à la carte Linux ;
- aucune prise en charge i686 n'est promise ;
- aucune compilation, installation, benchmark ou test matériel n'a été exécuté dans le cadre de cette étude.

**Décision à conserver :** la base ESP32-S3 + deux STM32G4 reste autonome. La carte Linux est interchangeable et optionnelle ; son choix ne doit pas modifier le chemin direct Android/PC ni les responsabilités de sécurité.
