# CamaroDiagConnector Rev A2 — évaluation des modules préassemblés pour prototype

**Statut :** étude d'approvisionnement et d'intégration pour prototype de banc uniquement. Aucun module n'est approuvé pour raccordement véhicule. Les observations de disponibilité sont ponctuelles et doivent être revérifiées avant commande.

## 1. Critères obligatoires

Un module n'est acceptable pour le kit de prototype que si :
- il est livré entièrement assemblé, connecteurs compris ;
- aucun header, bornier ou composant ne doit être soudé par l'utilisateur ;
- le brochage, les niveaux logiques, les alimentations, les états au reset et les signaux d'interruption sont documentés ;
- il peut être relié au reste du prototype par un faisceau ou connecteur prêt à l'emploi ;
- ses limites électriques sont compatibles avec un banc isolé et limité en énergie ;
- il n'est pas présenté comme qualifié pour le véhicule si ses protections et sa qualification ne le démontrent pas.

Une carte annoncée comme « development board » ou « Click board » n'est pas automatiquement prête à être assemblée sans soudure : les headers et connecteurs optionnels doivent être vérifiés dans la variante exacte vendue.

## 2. Modules de calcul envisagés

| Fonction | Référence étudiée | État fabricant / documentation | Décision provisoire |
|---|---|---|---|
| Temps réel, 3 contrôleurs FDCAN intégrés | ST NUCLEO-G474RE | Produit ST actif ; carte Nucleo-64 avec STM32G474RE et connectique Arduino/Morpho | candidat prototype, sous réserve d'une version avec headers nécessaires déjà montés |
| Hôte réseau / Wi-Fi | Espressif ESP32-S3-DevKitC-1 v1.1 | guide officiel disponible ; module ESP32-S3-WROOM-1/-1U/-2 ; E/S sorties sur headers latéraux | candidat prototype, sous réserve d'acheter une version avec headers montés ; pas de soudure utilisateur |
| Calcul intégré de production | MCU/SoC sur PCBA dédiée | dépend du choix MAC Ethernet, USB, WLAN et du partitionnement final | non sélectionné ; assemblage PCBA usine |

La NUCLEO-G474RE est répertoriée ACTIVE par ST et sa documentation officielle fournit les schémas, fichiers de fabrication et BOM de la carte. Cela ne garantit pas que toutes les barrettes Morphо soient montées sur chaque unité vendue : la référence de commande et les photos du fournisseur devront confirmer les headers réellement présents.

Le guide Espressif décrit les headers d'E/S de la DevKitC-1, mais il ne faut pas présumer que les barrettes sont soudées sur chaque version commercialisée. Le lot devra être acheté uniquement avec connecteurs installés en usine ou remplacé par un module carrier assemblé.

## 3. Contrôleurs CAN externes — modules évalués

| Référence | Composition documentée | Limite pour CamaroDiagConnector | Décision |
|---|---|---|---|
| MikroElektronika MCP2518FD Click (MIKROE-3060) | MCP2518FD SPI + transceiver HS-CAN ATA6563, logique sélectionnable 3,3/5 V, connecteur DB9 et mikroBUS | fabricant/distributeurs consultés indiquent indisponibilité ; PHY ATA6563 = HS-CAN, pas SWCAN ni ISO 11898-3 ; socket mikroBUS absent de la Nucleo | référence de conception seulement, pas d'achat retenu |
| MikroElektronika MCP251863 Click (MIKROE-4955) | contrôleur CAN FD et transceiver HS-CAN intégrés dans le MCP251863 | disponibilité indiquée OFF/out of stock sur la page consultée ; PHY intégré HS-CAN non interchangeable avec SWCAN ou fault-tolerant CAN | référence de conception seulement, pas d'achat retenu |
| Microchip ADM00576 + Click compatible | carte mère d'évaluation avec socket mikroBUS et alimentation USB ; nécessite le Click vendu séparément | ajoute un MCU PIC32 et une carte mère qui ne constituent pas le contrôleur externe autonome relié au STM32G474 ; coût/complexité inutiles pour le prototype retenu | non retenu comme architecture de prototype |

Le MCP2518FD Click prouve qu'un module préassemblé peut réunir contrôleur SPI et PHY HS-CAN, mais il ne satisfait pas les voies SWCAN ou Mid-Speed fault-tolerant. Il ne faut pas brancher son ATA6563 à ces réseaux.

## 4. Architecture prototype recommandée à ce stade

- NUCLEO-G474RE : trois contrôleurs FDCAN internes réservés aux trois voies CAN FD A/B/C du benchmark VCX FD.
- ESP32-S3-DevKitC-1 : hôte de prototype uniquement si la variante est livrée avec connecteurs installés ; l'interface DoIP reste bloquée tant que le MAC Ethernet MII/RMII n'est pas choisi.
- Deux contrôleurs CAN externes distincts pour SWCAN et Mid-Speed : ne pas acheter les Click HS-CAN ci-dessus pour ces voies. La solution de référence est une petite carte porteuse PCBA assemblée en usine, avec deux contrôleurs SPI indépendants et deux PHY dédiés choisis selon les normes physiques exactes.
- Les PHY, protections, interlocks et matrice DLC restent sur une carte d'interface dédiée assemblée en usine. Le prototype de calcul n'est pas raccordé au DLC véhicule.
- Le prototype de banc doit utiliser un connecteur de test protégé ou un simulateur de bus. Le connecteur J1962 reste absent ou obturé jusqu'à la fermeture des protections et de l'interlock.

Cette architecture préserve la possibilité de remplacer chaque sous-ensemble sans soudure utilisateur, mais ne fige pas le schéma ni les MPN de production.

## 5. Conséquences connectique

Aucune référence de connecteur n'est approuvée dans cette étape. Les règles à appliquer au choix :
- connecteurs puissance distincts, verrouillés et dimensionnés après calcul des courants ;
- connecteurs logiques détrompés, accessibles et fournis avec faisceaux présertis ;
- paires CAN et Ethernet conservées en différentiel, avec connecteurs et longueurs compatibles avec l'impédance et le débit ;
- aucun connecteur Dupont, breadboard ou bornier ouvert sur une ligne reliée au véhicule ;
- toutes les cartes/modules livrés avec les headers déjà montés par le fabricant.

Les références de connecteurs seront sélectionnées après définition des courants, débits, contraintes CEM, température, vibration, cycles d'insertion et distances d'isolement.

## 6. Sources fabricant et fournisseurs consultées

- ST NUCLEO-G474RE : https://www.st.com/en/evaluation-tools/nucleo-g474re.html
- Espressif ESP32-S3-DevKitC-1 v1.1 : https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html
- Microchip MCP2518FD : https://www.microchip.com/en-us/product/mcp2518fd
- Microchip ADM00576 : https://www.microchip.com/en-us/development-tool/adm00576
- MikroElektronika MCP2518FD Click : https://www.mikroe.com/mcp2518fd-click
- MikroElektronika MCP251863 Click : https://www.mikroe.com/mcp251863-click

## 7. État et prochaines décisions

**Candidats de prototype :** NUCLEO-G474RE et ESP32-S3-DevKitC-1, sous condition stricte de livraison avec connecteurs déjà montés.

**Non retenus à l'achat :** MCP2518FD Click et MCP251863 Click, à cause de leur disponibilité consultée et/ou de leur PHY HS-CAN inadapté aux voies SWCAN/Mid-Speed.

**À réaliser ensuite :** choisir les références exactes de cartes avec headers préinstallés, établir le brochage de faisceau entre Nucleo/ESP32 et carte porteuse, puis spécifier la PCBA externe à deux contrôleurs SPI et PHY distincts.

**Non réalisé :** commande, montage, schéma KiCad, PCB, fabrication, mesure, test logiciel, test électrique ou essai véhicule. Ne pas acheter sur la seule base de cette étude.
