# Rev A4 — spécification du connecteur hôte SBC interchangeable

**Statut :** contrat fonctionnel candidat, destiné à être gelé avant capture KiCad. Le format 2×10 au pas de 2,54 mm est une proposition mécanique de départ, pas une référence de connecteur approuvée. Aucun adaptateur SBC ni PCB n'est déclaré fabriqué ou validé.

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
- embase carte 2 rangées × 10 contacts, pas 2,54 mm ;
- version traversante, détrompée / capotée et à verrouillage mécanique ;
- connecteur homologue sur chaque adaptateur SBC, avec câble court ou montage sur carte porteuse selon l'encombrement ;
- orientation et repère de broche 1 sérigraphiés sur la base et sur chaque adaptateur ;
- aucune insertion à chaud : couper l'alimentation de l'hôte et arrêter la session avant retrait.

Ce format est choisi comme **candidat économique et facile à assembler**, pas comme choix définitif. Avant gel, vérifier l'effort d'insertion, la rétention, le nombre de cycles, le courant admissible par contact, l'encombrement, la disponibilité de plusieurs fabricants et la possibilité d'assemblage sans soudure CMS par l'utilisateur. Si un connecteur verrouillable plus adapté est retenu, conserver le brochage logique ci-dessous et documenter le changement mécanique.

## 4. Brochage fonctionnel candidat — 20 contacts

Vue côté embase de la carte principale, broche 1 repérée sur le PCB. La numérotation ci-dessous est fonctionnelle ; le dessin mécanique du fabricant devra confirmer l'orientation réelle avant création de l'empreinte.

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

## 8.2 Comparaison documentaire d'autres cartes candidates

| SBC | UART exposé documenté | RTS/CTS | Conséquence pour l'adaptateur |
|---|---|---|---|
| Raspberry Pi 2 Model B | UART sur GPIO14/15 ; GPIO16/17 disposent des fonctions alternatives CTS0/RTS0 sur BCM2836 | Possible avec UART0 et le bon pin-mux | Candidate plausible ; confirmer la révision exacte, la configuration Linux et l'absence de console concurrente |
| Raspberry Pi 3 B/B+ | Le GPIO14/15 porte le port série primaire ; le SoC BCM2837 expose CTS0/RTS0 sur GPIO16/17 | Possible en réaffectant le PL011 ; Bluetooth intégré utilise par défaut le PL011 sur les modèles concernés | Candidate plausible avec configuration explicite du Bluetooth/UART et validation de la route effective |
| ODROID-C2 | UART sur le header 40 broches, notamment TX/RX ; le manuel décrit aussi un port console dédié | Aucun couple RTS/CTS n'est établi par les pinouts consultés | Ne pas la considérer compatible avec le brochage complet tant qu'un UART matériel avec RTS/CTS n'est pas identifié |
| Orange Pi 3 LTS | UART0 TX/RX et UART1 TX/RX/RTS/CTS présents dans le schéma H6 | UART1 RTS/CTS est associé au groupe Wi-Fi/Bluetooth interne | Vérifier si une autre route UART complète est libre et exposée ; la route BT ne peut pas être réutilisée sans étude de conflit |

Références : [documentation UART Raspberry Pi](https://www.raspberrypi.com/documentation/computers/configuration.html), [schéma Raspberry Pi 3 B+](https://pip-assets.raspberrypi.com/categories/532-raspberry-pi-3-model-b/documents/RP-008339-DS-1-raspberry-pi-3-b-plus-reduced-schematics.pdf), [manuel ODROID-C2](https://magazine.odroid.com/wp-content/uploads/odroid-c2-user-manual.pdf), [schéma Orange Pi 3 LTS](https://uelectronics.com/wp-content/uploads/2022/04/orange-pi-3-lts-schematic-v14.pdf).

Cette matrice est documentaire et non exhaustive. Les signaux natifs ne sont pas directement connectés à la base : chaque adaptateur traduit vers le brochage CamaroDiag standard et doit respecter les niveaux électriques, les conflits de multiplexage et les états de reset.

## 9. Points à fermer avant gel et KiCad

- choisir une référence de connecteur exacte et son homologue, avec dessins mécaniques et caractéristiques électriques ;
- confirmer le courant admissible par contact et dimensionner +5V_HOST, la limitation et la protection anti-retour ;
- définir le codage HOST_ID0/1 et les résistances de rappel ;
- confirmer les états de reset et l'absence de back-powering pour chaque signal ;
- établir une fiche d'adaptation sourcée pour au moins une SBC économique et une SBC alternative ;
- vérifier le câblage RTS/CTS réel et désactiver la console série Linux sur les broches retenues ;
- définir le Device Tree/profil logiciel et le nommage stable du port série ;
- faire valider l'implantation et le détrompage par les dessins mécaniques du fabricant avant empreinte KiCad.

**État :** brochage fonctionnel candidat rédigé. Connecteur physique exact, courants, protections, adaptateurs SBC, protocole UART et schéma restent non gelés. Aucun achat, schéma KiCad, build, test, CI ou essai physique n'a été réalisé par cette étape.
