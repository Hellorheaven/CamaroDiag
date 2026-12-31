# Rev A4 — spécification du connecteur hôte SBC interchangeable

**Statut :** contrat fonctionnel candidat destiné à la capture KiCad. Le connecteur hôte standard est sélectionné au niveau documentaire : Molex Micro-Fit 3.0, 20 circuits, pas 3,00 mm, header PCB 43045-2013 + boîtier câble 43025-2010 + contacts 43030-0002 finition B. Les dessins fabricants fixent les cotes et le repérage ; l'empreinte KiCad, l'intégration mécanique au boîtier et le PCB ne sont pas encore réalisés ni validés.

## 1. Objectif d'interchangeabilité

Toutes les cartes SBC compatibles avec CamaroDiagConnector doivent se raccorder au même connecteur côté produit et présenter exactement le même brochage fonctionnel. Les cartes filles CamaroDiag ne doivent jamais dépendre du GPIO natif d'une Raspberry Pi, ODROID, Orange Pi, NanoPi, Banana Pi, Khadas, Olimex A20 ou d'une carte x86-64.

L'interchangeabilité est obtenue par une petite carte adaptatrice propre à chaque modèle ou famille SBC. Cette carte traduit le brochage natif et, si nécessaire, les niveaux électriques et l'alimentation vers l'interface normalisée. L'adaptateur peut être passif pour les signaux compatibles ; il devient actif si conversion de niveau, adaptation d'alimentation ou protection supplémentaire sont nécessaires.

Le contrat commun se termine côté produit au connecteur SBC standard. Les cartes filles et le firmware de la base ne connaissent ni le fabricant, ni le SoC, ni le brochage natif de la SBC.

## 2. Topologie et responsabilités

- **ESP32-S3 permanent :** point d'entrée de la base, arbitrage des sessions et broker unique vers les deux STM32G4.
- **SBC Linux optionnelle :** exécute le pont natif et les services Linux ; elle est un client du broker ESP32-S3.
- **Adaptateur SBC :** traduit UART, RTS/CTS, présence et alimentation de la SBC vers le connecteur commun.
- **Connecteur standard :** interface unique côté CamaroDiag ; aucun accès direct au SPI des STM32G4.
- **Cartes filles :** restent raccordées à leurs propres connecteurs de modules et ne sont pas modifiées lorsqu'on remplace la SBC.

L'absence, le retrait, le redémarrage ou le plantage de la SBC ne doit pas interrompre le chemin Android/PC direct ni modifier l'état sûr des bus. La SBC n'a aucune autorité sur TXD, SAFE_PERMIT, les gates de transceiver, l'alimentation ECU ou VPROG.

## 3. Connecteur mécanique candidat

Proposition de départ à comparer aux références fabricants :
- embase carte Molex Micro-Fit 3.0 2 rangées × 10 contacts, pas 3,00 mm, référence 43045-2013 ;
- boîtier câble femelle 43025-2010, polarisé et verrouillé sur l'accouplement ;
- contacts femelles 43030-0002 finition B, 20–24 AWG, sertis en usine ;
- connecteur homologue sur chaque adaptateur SBC, avec câble court ou montage sur carte porteuse selon l'encombrement ;
- orientation et repère de broche 1 sérigraphiés sur la base et sur chaque adaptateur ;
- aucune insertion à chaud : couper l'alimentation de l'hôte et arrêter la session avant retrait.

Le format Micro-Fit est retenu pour la révision A4 sur la base des dessins fabricant : pas 3,00 mm, double rangée, polarisation, verrouillage et montage traversant côté PCB. Avant libération fabrication, vérifier l'encombrement réel dans le boîtier, l'effort d'insertion, la rétention, les cycles, le courant admissible selon les conditions Molex et l'accès au verrou. L'utilisateur ne réalise ni sertissage ni soudure ; le câble est préassemblé.

## 4. Brochage fonctionnel candidat — 20 contacts

Vue logique du connecteur côté carte principale, broche 1 repérée par le symbole Molex et la sérigraphie. Le tableau est le brochage fonctionnel 1–20 ; les vues fabricant SD-43045-005 (header, côté composants) et SD-43025-002 (réceptacle, face d'accouplement) définissent le miroir mécanique des deux moitiés.

| Broche | Signal | Direction depuis la SBC | Fonction / règle |
|---:|---|---|---|
| 1 | GND | — | Référence logique |
| 2 | GND | — | Retour adjacent à l'alimentation |
| 3 | +5V_HOST | Base → adaptateur | Alimentation hôte limitée en courant ; jamais bidirectionnelle |
| 4 | +5V_HOST | Base → adaptateur | Contact parallèle pour répartir le courant, si le connecteur le permet |
| 5 | HOST_TX | SBC → ESP32-S3 | UART TX, niveau logique 3,3 V |
| 6 | HOST_RX | ESP32-S3 → SBC | UART RX, niveau logique 3,3 V |
| 7 | HOST_RTS | SBC → ESP32-S3 | Contrôle de flux matériel |
| 8 | HOST_CTS | ESP32-S3 → SBC | Contrôle de flux matériel |
| 9 | HOST_PRESENT_N | Adaptateur → base | Présence active à l'état bas ; ouvert = absent |
| 10 | HOST_WAKE_N | Adaptateur → base | Réveil optionnel, actif bas ; ignoré par défaut |
| 11 | GND | — | Retour logique |
| 12 | GND | — | Retour logique |
| 13 | HOST_ID0 | Adaptateur → base | Identification codée de l'adaptateur, lecture seule |
| 14 | HOST_ID1 | Adaptateur → base | Identification codée de l'adaptateur, lecture seule |
| 15 | RESERVED_1 | — | Réservé, non connecté sur Rev A4 |
| 16 | RESERVED_2 | — | Réservé, non connecté sur Rev A4 |
| 17 | RESERVED_3 | — | Réservé, non connecté sur Rev A4 |
| 18 | RESERVED_4 | — | Réservé, non connecté sur Rev A4 |
| 19 | GND | — | Retour logique |
| 20 | GND | — | Retour logique |

Les signaux HOST_ID0/1 ne transportent aucune autorisation de sécurité. Ils servent uniquement à identifier le type d'adaptateur ; une identité inconnue ou incohérente entraîne le refus de la session Linux, sans affecter Android/PC. Le codage électrique (strap résistif ou EEPROM) reste à choisir.

Les contacts +5V_HOST ne doivent pas être reliés à une entrée d'alimentation SBC avant vérification de la plage d'entrée du modèle et du dimensionnement de l'adaptateur. La SBC peut nécessiter un convertisseur local vers 5 V, 9 V ou 12 V. La protection contre retour d'énergie doit empêcher toute alimentation de la base par la SBC. Le courant maximal, la protection, la séquence de mise sous tension et la dissipation restent à dimensionner ; aucune valeur de courant n'est implicitement autorisée par la seule présence de deux contacts.

## 5. Règles électriques obligatoires

1. HOST_TX, HOST_RX, HOST_RTS, HOST_CTS, HOST_PRESENT_N, HOST_WAKE_N et HOST_ID0/1 sont des signaux logiques 3,3 V. Aucun signal 5 V tolérant n'est présumé.
2. Chaque adaptateur vérifie le pinout exact de sa révision SBC et assure la conversion de niveau si nécessaire. Une SBC dont les signaux UART dépassent les limites électriques n'est pas directement compatible.
3. Les broches UART et de contrôle de flux restent en haute impédance au démarrage et lors d'un reset ; aucune ligne ne doit provoquer un back-powering de la SBC ou de l'ESP32-S3.
4. Les résistances de rappel définissent un état inactif sûr : HOST_PRESENT_N ouvert signifie absent ; HOST_WAKE_N ouvert signifie aucune demande.
5. Les lignes RTS/CTS sont du contrôle de flux de transport uniquement. Elles ne constituent jamais une permission d'émission sur un bus automobile.
6. La protection ESD, les résistances série, le filtrage, les limites de courant et la stratégie de masse sont dimensionnés sur le schéma de la base et de chaque adaptateur.
7. Le rail +5V_HOST est limité et protégé ; son rôle est base vers adaptateur uniquement. Une SBC ne peut jamais renvoyer sa propre alimentation sur ce rail.
8. Aucun signal de ce connecteur ne commande directement les PHY, TXD, SAFE_PERMIT, MODULE_ENABLE, ECU_SUPPLY ou VPROG.

## 6. Contrat logiciel identique pour toutes les SBC

Toutes les SBC prises en charge exécutent le même service CamaroDiag Host Bridge et exposent les mêmes commandes CLI/API. Les différences sont confinées à :
- l'architecture et l'ABI du paquet (par exemple armhf, arm64, amd64) ;
- l'image Linux et le Device Tree propres au modèle ;
- le nom du périphérique série et sa configuration système ;
- un fichier de profil déclaratif identifiant l'adaptateur et les paramètres UART autorisés.

Le transport vers l'ESP32-S3 utilise un protocole versionné et indépendant du système : négociation de version/capacités, framing borné, séquence, session, statut, contrôle de flux, délais et détection de corruption. Le protocole et le service sont communs ; il n'est pas promis qu'un même binaire ou une image système unique fonctionne sur toutes les architectures.

Une SBC ne devient compatible qu'après vérification de son noyau maintenu, de l'accès UART matériel, de RTS/CTS réel, de l'absence de console de démarrage sur les broches utilisées, de la stabilité d'alimentation et de l'adaptateur correspondant. La présence d'un paquet Debian armhf/arm64/amd64 ne suffit pas à certifier le matériel.

## 7. Démarrage, arrêt et retrait

- Au démarrage, la base maintient les sessions hôte fermées et les voies automobiles inhibées.
- La présence et l'identité de l'adaptateur sont lues sans lui donner de permission physique.
- La version de protocole et le profil d'adaptateur sont négociés avant l'ouverture d'une session Linux.
- Un seul maître de diagnostic est admis à la fois parmi Android, PC et SBC Linux.
- Une perte de heartbeat, une incohérence d'identité ou une coupure UART ferme la session Linux ; elle ne provoque aucune reprise automatique.
- Le retrait de la SBC doit être détecté et ne doit pas affecter l'USB/Wi-Fi direct de l'ESP32-S3.
- Le retour de la SBC nécessite une nouvelle admission de session explicite.

## 8. Matrice d'adaptateurs à constituer

Chaque adaptateur devra disposer d'une fiche propre indiquant au minimum : fabricant, modèle exact, révision PCB, SoC, connecteur natif utilisé, numéros de pads natifs, niveaux logiques, UART choisi, RTS/CTS réellement câblés, alimentation native, conversion éventuelle, stockage, image Linux/noyau supportés, référence du connecteur commun et révision du profil logiciel.

Les premières fiches à instruire sont :
- Olimex A20-OLinuXino-LIME2 / autres cartes A20 : UART console et niveaux à confirmer sur le schéma de la révision exacte ;
- ODROID-C2 : vérifier disponibilité d'une image maintenue et accès RTS/CTS ;
- Raspberry Pi 2/3 : vérifier le contrôleur UART, les fonctions alternatives GPIO et les broches réservées ;
- Orange Pi 3 LTS : vérifier schéma, UART libre et RTS/CTS ;
- autres SBC ARM64 économiques et x86-64 : appliquer exactement la même grille.

Aucune de ces cartes n'est déclarée compatible sur la seule base de son SoC ou de son connecteur GPIO.

## 8.1 Première candidate documentée — Olimex A20-OLinuXino-LIME2

La LIME2 est une candidate particulièrement intéressante pour valider l'adaptateur standard, car son connecteur GPIO-1 expose les quatre signaux du UART3 sur des contacts séparés :

| Fonction A20 UART3 | Broche GPIO-1 LIME2 | Signal processeur |
|---|---:|---|
| TX | 17 | PG6 |
| RX | 19 | PG7 |
| RTS | 21 | PG8 |
| CTS | 23 | PG9 |

Le manuel Olimex Rev H identifie ces broches sur le connecteur GPIO-1 ; le manuel Allwinner A20 attribue PG6/PG7 à UART3_TX/RX et PG8/PG9 à UART3_RTS/CTS. Le Device Tree Linux expose également un groupe de broches UART3 PG6–PG9 et un overlay UART3. Références : [manuel utilisateur LIME2](https://www.olimex.com/Products/OLinuXino/A20/A20-OLinuXino-LIME2/resources/A20-OLinuXino-LIME2-UM.pdf), [manuel Allwinner A20](https://dl.linux-sunxi.org/A20/A20%20User%20Manual%202013-03-22.pdf), [Device Tree Linux sun7i-a20](https://kernel.googlesource.com/pub/scm/linux/kernel/git/arm64/linux/%2B/refs/heads/for-next/core/arch/arm/boot/dts/allwinner/sun7i-a20.dtsi) et [overlays UART Armbian sun7i-a20](https://github.com/armbian/sunxi-DT-overlays/blob/master/sun7i-a20/README.sun7i-a20-overlays).

Cela donne une correspondance fonctionnelle directe vers les broches 5–8 du connecteur CamaroDiag, sans devoir émuler RTS/CTS par GPIO. Le profil Linux devra activer UART3 avec RTS/CTS, désactiver la console sur ces lignes et vérifier le nom réel du périphérique série sur l'image retenue.

**Réserve importante :** les broches 21/23 sont aussi multiplexées avec des fonctions vidéo dans la documentation de la carte ; l'adaptateur doit donc réserver ces broches et désactiver les fonctions concurrentes. Vérifier la révision PCB exacte, le schéma de cette révision, le Device Tree de l'image Linux et les niveaux électriques avant de figer l'adaptateur. Cette analyse documentaire ne vaut pas validation électrique ni essai sur carte.

## 8.3 Adaptateur de référence Raspberry Pi 2 / Raspberry Pi 3

Les Raspberry Pi 2 Model B et Raspberry Pi 3 Model B/B+ utilisent le connecteur GPIO 40 broches au même format mécanique et avec le même brochage physique. Le même adaptateur peut donc être utilisé sur ces familles, sans conversion de niveau logique : les UART Raspberry Pi sont en 3,3 V. La compatibilité mécanique de l'adaptateur doit toutefois tenir compte des composants, du boîtier et de l'accès au connecteur de chaque carte.

### Correspondance du header 40 broches

| Signal CamaroDiag côté SBC | GPIO Raspberry Pi | Broche physique J8 | Fonction UART0 PL011 |
|---|---:|---:|---|
| HOST_TX (SBC → ESP32-S3) | GPIO14 | 8 | TXD0 |
| HOST_RX (ESP32-S3 → SBC) | GPIO15 | 10 | RXD0 |
| HOST_CTS (ESP32-S3 → entrée CTS SBC) | GPIO16 | 36 | CTS0 |
| HOST_RTS (sortie RTS SBC → ESP32-S3) | GPIO17 | 11 | RTS0 |
| GND | — | 6, 9, 14, 20, 25, 30, 34 ou 39 | Masse |

Le brochage GPIO14/15 et CTS0/RTS0 sur GPIO16/17 est confirmé par le manuel des périphériques Broadcom BCM2835 ; les cartes Pi 2 et Pi 3 reprennent le header 40 broches. Les niveaux UART sont 3,3 V et ne tolèrent pas 5 V. Références : [manuel BCM2835, table d'affectation UART](https://pip-assets.raspberrypi.com/categories/579-raspberry-pi-zero/documents/RP-008249-DS-1-bcm2835-peripherals.pdf), [documentation officielle UART Raspberry Pi](https://www.raspberrypi.com/documentation/computers/configuration.html), [documentation officielle des cartes classiques](https://www.raspberrypi.com/documentation/computers/sbcs.html).

### Profil logiciel Pi 2

- Utiliser UART0/PL011 sur GPIO14/15 et ses lignes CTS0/RTS0 sur GPIO16/17.
- Désactiver le login shell et la console noyau sur le port série tout en laissant le matériel UART activé.
- Garder les broches GPIO14–17 réservées à la liaison CamaroDiag.
- Utiliser le nom de périphérique stable fourni par l'OS (/dev/serial0) plutôt qu'un nom tty codé en dur ; vérifier sa cible sur l'image installée.

### Profil logiciel Pi 3 / Pi 3 B+

Sur Pi 3, le PL011 UART0 est utilisé par le contrôleur Bluetooth par défaut et le mini-UART devient le port primaire sur GPIO14/15. Pour réserver le PL011 à CamaroDiag, deux options documentées par Raspberry Pi sont possibles :

1. Désactiver le Bluetooth avec l'overlay dtoverlay=disable-bt et le service hciuart.
2. Garder le Bluetooth en le déplaçant sur le mini-UART avec l'overlay dtoverlay=miniuart-bt et une fréquence VPU fixe (core_freq=250 ou force_turbo=1), conformément à la documentation Raspberry Pi.

Dans les deux cas, désactiver la console série et vérifier que UART0/PL011 est bien routé sur GPIO14/15 avec CTS0/RTS0 sur GPIO16/17. Le choix entre Bluetooth désactivé ou conservé sera un paramètre du profil Pi 3, pas une différence de PCB adaptateur.

### Limites et précautions

- Le brochage commun ne signifie pas que le Pi 2 et le Pi 3 utilisent par défaut le même périphérique Linux ni la même configuration Bluetooth.
- Les broches physiques 11, 8, 10 et 36 ne doivent être utilisées par aucun autre HAT ou service GPIO pendant la session.
- L'adaptateur doit croiser les directions selon le tableau ci-dessus et inclure les retours GND. Il ne doit pas relier le 5 V du header Pi à un rail d'alimentation sans conception spécifique anti-retour et limitation de courant.
- La carte adaptatrice devra présenter le connecteur CamaroDiag 2×10 côté base. La liaison mécanique Pi peut être un header 40 broches traversant ou un faisceau court verrouillable ; la décision mécanique finale reste à prendre.
- Le niveau 3,3 V est confirmé par la documentation Raspberry Pi, mais les résistances série, ESD, états de reset, courant d'alimentation et protections doivent être définis dans le schéma.
- Aucun Pi 2 ou Pi 3 physique n'a été testé dans cette étape. Cette fiche est une correspondance documentaire, pas une qualification électrique.

## 8.2 Comparaison documentaire d'autres cartes candidates

| SBC | UART exposé documenté | RTS/CTS | Conséquence pour l'adaptateur |
|---|---|---|---|
| Raspberry Pi 2 Model B (révisions 1.1/1.2/1.3) | UART0 PL011 TX/RX sur GPIO14/15 ; CTS0/RTS0 sur GPIO16/17 (ALT3) | Oui, matériellement sur UART0 | Même adaptateur physique 40 broches ; désactiver la console série et réserver GPIO14–17 |
| Raspberry Pi 3 Model B/B+ | Même brochage GPIO14/15 TX/RX et GPIO16/17 CTS/RTS ; UART0 PL011 est affecté au Bluetooth par défaut, UART1 mini-UART sur GPIO14/15 | Oui, avec PL011 réaffecté à l'en-tête et configuration Bluetooth adaptée | Même adaptateur physique que Pi 2 ; profil logiciel Pi 3 spécifique requis (miniuart-bt ou Bluetooth désactivé), console série désactivée |
| ODROID-C2 | UART sur le header 40 broches, notamment TX/RX ; le manuel décrit aussi un port console dédié | Aucun couple RTS/CTS n'est établi par les pinouts consultés | Ne pas la considérer compatible avec le brochage complet tant qu'un UART matériel avec RTS/CTS n'est pas identifié |
| Orange Pi 3 LTS | UART0 TX/RX et UART1 TX/RX/RTS/CTS présents dans le schéma H6 | UART1 RTS/CTS est associé au groupe Wi-Fi/Bluetooth interne | Vérifier si une autre route UART complète est libre et exposée ; la route BT ne peut pas être réutilisée sans étude de conflit |

Références : [documentation UART Raspberry Pi](https://www.raspberrypi.com/documentation/computers/configuration.html), [schéma Raspberry Pi 3 B+](https://pip-assets.raspberrypi.com/categories/532-raspberry-pi-3-model-b/documents/RP-008339-DS-1-raspberry-pi-3-b-plus-reduced-schematics.pdf), [manuel ODROID-C2](https://magazine.odroid.com/wp-content/uploads/odroid-c2-user-manual.pdf), [schéma Orange Pi 3 LTS](https://uelectronics.com/wp-content/uploads/2022/04/orange-pi-3-lts-schematic-v14.pdf).

Cette matrice est documentaire et non exhaustive. Les signaux natifs ne sont pas directement connectés à la base : chaque adaptateur traduit vers le brochage CamaroDiag standard et doit respecter les niveaux électriques, les conflits de multiplexage et les états de reset.

## 8.4 Schéma fonctionnel candidat — adaptateur Raspberry Pi 2/3 vers 2×10

Cette section définit le schéma électrique de principe de l'adaptateur commun Pi 2/3 vers le connecteur standard Micro-Fit 3.0 20 voies. Les références du connecteur sont sélectionnées ; les protections, les passifs et les empreintes PCB restent à finaliser.

### Architecture de la carte

- Carte adaptatrice passive, montée sur le header J8 40 broches du Raspberry Pi au moyen d'un connecteur femelle empilable 2×20 monté en usine.
- Côté CamaroDiag, sortie vers le boîtier câble femelle Molex 43025-2010 avec contacts 43030-0002. Le faisceau est serti et contrôlé en usine ; aucune soudure CMS/THT ni opération de sertissage n'est demandée à l'utilisateur.
- Les quatre lignes UART sont croisées uniquement selon leur direction logique et restent en 3,3 V. Aucun transceiver ni convertisseur de niveau n'est requis pour cette liaison Pi 2/3 ↔ ESP32-S3.
- Les protections et passifs CMS éventuels sont montés en usine. Le PCB peut recevoir des composants traversants uniquement si leur montage utilisateur est évité.

### Netlist fonctionnelle

| J8 Raspberry Pi | Fonction Pi | Net carte adaptatrice | Contact 2×10 CamaroDiag |
|---:|---|---|---:|
| 8 | GPIO14 / TXD0 | PI_TX_TO_HOST | 5 — HOST_TX |
| 10 | GPIO15 / RXD0 | HOST_RX_TO_PI | 6 — HOST_RX |
| 11 | GPIO17 / RTS0 | PI_RTS_TO_HOST | 7 — HOST_RTS |
| 36 | GPIO16 / CTS0 | HOST_CTS_FROM_HOST | 8 — HOST_CTS |
| 6, 9, 14, 20, 25, 30, 34, 39 | GND | GND | 1, 2, 11, 12, 19, 20 |

Les contacts 3 et 4 (+5V_HOST) ne sont pas raccordés au 5 V du header Pi. Les broches 1 et 17 (3V3), 2 et 4 (5V), ainsi que toutes les GPIO non listées restent non connectées, sauf les masses indiquées. Les broches d'alimentation Pi ne doivent pas être pontées entre elles sur l'adaptateur.

### Décision d'alimentation pour le premier prototype

Le Pi est alimenté par son entrée micro-USB/USB d'alimentation dédiée, avec une alimentation 5 V adaptée au modèle et à ses périphériques. Le 5 V du header J8 n'est ni prélevé ni injecté par l'adaptateur. Les contacts +5V_HOST 3/4 du connecteur CamaroDiag restent NC sur cette première révision.

Cette séparation évite de contourner la protection d'entrée du Pi, de créer un chemin de retour entre deux alimentations ou de promettre une capacité de courant non dimensionnée. Elle implique une alimentation séparée pour le Pi lors du prototype. Une alimentation intégrée depuis la base ne pourra être étudiée que dans une révision ultérieure, avec budget de courant, chute de tension, démarrage, protection contre les surintensités et anti-retour documentés.

### Traitement des signaux

- TX, RX, RTS et CTS : pistes directes 3,3 V, sans inversion. Prévoir sur le PCB des empreintes de résistances série en ligne, initialement pontées à 0 Ω ; leur valeur définitive reste à déterminer après choix du connecteur, longueur de câble et étude électrique.
- ESD : réserver une implantation pour une protection faible capacité adaptée aux lignes logiques rapides, placée au plus près du connecteur externe. La référence et la capacité parasite admissible ne sont pas sélectionnées à ce stade.
- GND : relier les masses de retour du connecteur 2×10 à un plan de masse continu et au GND du Pi. Ne pas utiliser le blindage éventuel comme seul retour.
- HOST_PRESENT_N : contact actif à l'état bas ; l'adaptateur le relie à GND. La base fournit le rappel au niveau haut. Une coupure du câble ou un retrait doit donc être interprété comme absent.
- HOST_ID0/1 : réserver deux straps d'identification configurables sur la carte, sans fixer encore le code logique ni les valeurs de rappel côté base. Un code absent/inconnu doit refuser l'admission de la session Linux, sans agir sur les voies automobiles.
- HOST_WAKE_N : non connecté sur cette première carte ; l'entrée doit rester inactive par son rappel côté base.
- Contacts 15 à 18 : NC. Aucun routage vers GPIO Pi ou alimentation.

### Vue bloc

`J8 Pi 40 broches → résistances série optionnelles → protection ESD côté connecteur → J_CAMARO Micro-Fit 3.0 20 voies`

Le chemin d'alimentation est indépendant :

`Alimentation 5 V dédiée → entrée micro-USB/USB du Pi`

Aucun chemin électrique n'est établi entre +5V_HOST et le 5 V du Raspberry Pi.

### Conditions de conception PCB et assemblage

1. Vérifier l'encombrement réel du connecteur empilable 2×20 et la hauteur disponible au-dessus du Pi 2 Model B et Pi 3 Model B/B+ avant de choisir l'épaisseur et les dimensions de carte.
2. Utiliser le détrompage intégré du couple Micro-Fit 43045-2013 / 43025-2010 et sérigraphier le repère du circuit 1 ; ne pas ajouter de câble adaptateur non polarisé.
3. Placer les résistances série et la protection ESD sur le trajet des quatre signaux, sans dérivation longue ; confirmer l'implantation avec la référence exacte des composants.
4. Dimensionner largeur/espacement des pistes, retours GND et connecteur sur les caractéristiques des composants retenus.
5. Le connecteur 40 broches et le connecteur 2×10 doivent être montés en usine. L'utilisateur ne réalise que l'enfichage du Pi, le branchement du câble et la connexion de l'alimentation dédiée.
6. La carte ne doit pas commander ni alimenter les transceivers automobiles, TXD, SAFE_PERMIT, MODULE_ENABLE, ECU_SUPPLY ou VPROG.

**Statut :** netlist et stratégie d'alimentation séparée définies. Le connecteur standard Micro-Fit 3.0 et son brochage logique sont sélectionnés sur dessins fabricants. Les protections ESD, résistances série, straps d'identification, dimensions d'intégration au boîtier et implantation restent à finaliser. Aucun schéma KiCad ni PCB n'est encore créé ; aucune vérification électrique ou mécanique physique n'a été effectuée.

## 8.5 Présélection des connecteurs et de la protection

Cette présélection sert à rendre le schéma et la nomenclature concrets. Elle ne constitue pas un gel d'achat : les dessins cotés, empreintes officielles, disponibilités et compatibilités de couple devront être vérifiés avant création du PCB.

### Connecteur côté Raspberry Pi — header empilable 2×20

Cible mécanique :
- femelle 2×20, pas 2,54 mm, compatible avec le header J8 40 broches ;
- broches mâles traversantes suffisamment longues pour être soudées sur le PCB adaptateur en usine ;
- corps surélevé pour dégager les ports USB/Ethernet et permettre le passage de la carte ;
- connecteur monté en usine, sans soudure par l'utilisateur.

Présélection de hauteur : version extra-haute à double entretoise, corps d'environ 13,7 mm et broches longues d'environ 14,7 mm. Une version basse (corps 8–8,5 mm) peut être plus compacte, mais son dégagement au-dessus des connecteurs du Pi doit être démontré avec les dessins mécaniques et la carte réelle. Références de comparaison fournisseur : [The Pi Hut — extra-tall double-shroud stacking header](https://thepihut.com/collections/the-pi-hut/products/stacking-header-for-pi-a-b-pi-2-pi-3-2x20-extra-tall-header) et [Kiwi Electronics — header 15 mm](https://www.kiwi-electronics.com/en/electronics-parts-components-113/connectors-headers-sockets-176/headers-369/40-pin-gpio-stacking-header-15mm-pins-2x20-female-11397).

Aucune référence fabricant de header 2×20 n'est encore gelée. Le composant exact devra fournir un plan coté exploitable, une longueur de broche traversante adaptée à l'épaisseur PCB et une tenue mécanique suffisante ; une simple embase femelle courte n'est pas acceptable pour ce montage.

### Connecteur côté CamaroDiag — candidat Molex Micro-Fit 3.0, 20 circuits

La famille Micro-Fit 3.0 est présélectionnée pour son pas de 3,00 mm, son format double rangée, son verrouillage et son interface polarisée. Le PCB adaptateur reçoit l'embase mâle verticale traversante ; le faisceau est préparé et serti en usine.

| Fonction | Référence candidate | Détails vérifiés |
|---|---|---|
| Embase PCB mâle | Molex 43045-2013 | 20 circuits, 2 rangées, vertical, traversant, pas 3,00 mm, boîtier shrouded, détrompage PCB, hauteur accouplée annoncée 17,64 mm |
| Boîtier câble femelle | Molex 43025-2010 | 20 circuits, 2 rangées, pas 3,00 mm, verrouillage et polarisation côté accouplement |
| Contacts femelles | Molex 43030-0002 | Contact femelle à placage or sélectif, 20–24 AWG, en bande (chain), placage de contact 0,381 µm et étamage côté sertissage ; choisi pour correspondre à la finition B du header 43045-2013 |

Fiches et dessins fabricant : [header 43045-2013 — dessin SD-43045-005](https://www.molex.com/content/dam/molex/molex-dot-com/products/automated/en-us/salesdrawingpdf/430/43045/430451014_sd.pdf), [boîtier 43025-2010 — dessin SD-43025-002](https://www.molex.com/content/dam/molex/molex-dot-com/products/automated/en-us/salesdrawingpdf/430/43025/430251210_sd.pdf), [terminal femelle 43030-0002 — dessin SD-43030-XXXX](https://www.molex.com/content/dam/molex/molex-dot-com/products/automated/en-us/salesdrawingpdf/430/43030/430300002_sd.pdf).

Les dessins fabricants SD-43045-005 et SD-43025-002 confirment respectivement le header vertical traversant de 20 circuits et l'accouplement de la série 43025 avec la série 43045. Le dessin SD-43030-XXXX classe 43030-0002 comme contact femelle 20–24 AWG, finition B or sélectif, en bande. Cette finition B correspond à celle du header 43045-2013 : or sélectif 0,381 µm sur la zone de contact et étain sur la terminaison. Le précédent candidat 43030-0001 (étain sur la zone de contact) est donc écarté pour cette combinaison. Les dimensions du dessin header donnent un pas de 3,00 mm, une implantation traversante et un pas de rangées de 3,00 mm ; reprendre les cotes et tolérances du dessin officiel, sans recréer une empreinte depuis les seules valeurs résumées.

Le câble doit être assemblé et contrôlé en usine : sertissage des 20 contacts, insertion dans le boîtier, contrôle de rétention et test de continuité/contact par contact. Aucun outil de sertissage ne sera demandé à l'utilisateur. Les contacts non utilisés restent câblés NC ou absents selon le plan de faisceau final ; aucune broche non utilisée ne doit être reliée à une alimentation par commodité.

### Protection ESD — candidat à évaluer

Présélection d'un composant quatre voies : Texas Instruments TPD4E05U06-Q1, boîtier DFN2510/USON 2,5 × 1,0 mm, capacité d'entrée typique 0,5 pF, spécification ESD IEC 61000-4-2 ±12 kV contact / ±15 kV air, plage annoncée −40 à +125 °C. Cette référence est un candidat de protection ESD des quatre lignes UART, pas une protection contre surtension continue, inversion, court-circuit ou transitoires automobiles sur faisceau véhicule. Sa tension de clamp et les limites absolues des GPIO doivent être examinées dans le schéma complet ; elle ne permet pas de déclarer l'interface protégée contre toutes les erreurs de câblage.

Fiche fabricant : [TI TPD4E05U06-Q1](https://www.ti.com/product/TPD4E05U06-Q1).

Le composant est CMS : il sera monté par le fabricant du PCB. La disposition doit placer le réseau près du connecteur externe, avec un chemin de retour GND court et large. La sélection finale dépendra du routage, du câble, des niveaux logiques et des exigences ESD de l'ensemble.

### Nomenclature préliminaire de l'adaptateur Pi 2/3

| Désignation | Quantité | Statut |
|---|---:|---|
| Header empilable femelle Pi 2×20, extra-haut | 1 | Famille définie ; référence fabricant à trouver |
| Embase Micro-Fit 3.0 verticale 20 circuits | 1 | Candidat 43045-2013 |
| Boîtier câble Micro-Fit 3.0 femelle 20 circuits | 1 | Candidat 43025-2010 |
| Contacts femelles sertis | Jusqu'à 20 | Candidat retenu 43030-0002, finition or B, 20–24 AWG ; faisceau usine |
| Protection ESD 4 voies | 1 | Candidat TPD4E05U06-Q1 |
| Résistances série 0 Ω / empreintes configurables | 4 | Valeur finale non fixée |
| Straps d'identification HOST_ID0/1 | 2 | Codage et valeurs à définir |
| PCB adaptateur | 1 | Fabrication et assemblage usine |
| Faisceau 20 voies | 1 | Longueur, blindage éventuel et brochage à définir |

Cette liste ne contient pas l'alimentation 5 V séparée du Pi, son câble USB, ni son bloc secteur. Ils restent distincts de l'alimentation CamaroDiag. Aucun prix total fiable n'est donné tant que les distributeurs, minimums de commande, coût du faisceau assemblé et frais de fabrication ne sont pas comparés.

### Décisions de conception à conserver

- Micro-Fit 3.0 est la famille retenue au niveau de la combinaison documentaire : header 43045-2013 finition B + réceptacle 43025-2010 + contacts femelles 43030-0002 finition B. Les dimensions et l'orientation sont confirmées par les dessins de série ; l'empreinte KiCad, l'intégration mécanique au boîtier et le faisceau de production restent à valider.
- Le header Pi 2×20 sera extra-haut si nécessaire au dégagement des ports ; son numéro de pièce reste ouvert.
- Les composants CMS seront assemblés en usine et le faisceau serti sera livré terminé.
- La carte reste passive : aucun changement de l'architecture de sécurité, aucune commande TX ou alimentation ECU par l'adaptateur.

## 9. Points à fermer avant gel et KiCad

- importer/contrôler l'empreinte exacte des références 43045-2013 et 43025-2010 depuis les dessins fabricants, puis vérifier leur intégration mécanique au boîtier ;
- confirmer le courant admissible par contact et dimensionner +5V_HOST, la limitation et la protection anti-retour ;
- définir le codage HOST_ID0/1 et les résistances de rappel ;
- confirmer les états de reset et l'absence de back-powering pour chaque signal ;
- établir une fiche d'adaptation sourcée pour au moins une SBC économique et une SBC alternative ;
- vérifier le câblage RTS/CTS réel et désactiver la console série Linux sur les broches retenues ;
- définir le Device Tree/profil logiciel et le nommage stable du port série ;
- faire valider l'implantation et le détrompage par les dessins mécaniques du fabricant avant empreinte KiCad.

**État :** couple Molex 43045-2013 / 43025-2010 / 43030-0002 sélectionné, finition or assortie, repérage des cavités et brochage 1–20 établis. Le format 2×10 est donc physiquement défini au niveau du connecteur. Restent l'empreinte KiCad, l'intégration au boîtier, les protections, le dimensionnement électrique, les profils SBC et le protocole hôte. Aucun achat, schéma KiCad, build, test, CI ou essai physique n'a été réalisé par cette étape.
