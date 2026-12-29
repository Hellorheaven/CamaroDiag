# CamaroDiagConnector — évaluation des modules préassemblés pour le MVP DIY <70 €

**Statut :** présélection matérielle fondée sur le firmware existant et les prix consultés le 29 décembre 2026. Aucun achat ni raccordement véhicule.

## 1. Critères

- Modules préassemblés, headers et borniers déjà montés autant que possible.
- Aucun CMS à souder et aucune fabrication PCBA.
- Un seul canal CAN classique pour le premier lot.
- Réutiliser l'ESP32-S3 et le code TWAI déjà présents.
- Ajouter une inhibition TX matérielle en composants THT.
- Budget total livré inférieur à 70 €.

## 2. Présélection

| Élément | Référence | Rôle | Prix TTC | État |
|---|---|---|---:|---|
| MCU | ESP32-S3-DevKitC-1 avec headers soudés, Neven | USB, contrôleur TWAI | 10,50 € | stock affiché |
| Transceiver | Waveshare SN65HVD230, Go Tronic | PHY CAN 3,3 V, bornier CAN, broches mâles, protection antistatique | 4,75 € | 21 en stock affichés |
| Gate TX | 74HC125N DIP-14, L'Impulsion | buffer trois états THT, inhibition TX | 0,73 € | 94 en stock affichés |
| Passifs / support | résistances 10 kΩ, plaque THT, fils | rappels sûrs et interconnexion | 1,50–2,50 € | estimation |
| Connecteur | J1962 mâle à câbler | liaison OBD | 6–8 € | estimation à reconfirmer |
| Câble / boîtier | USB, boîtier, gaine | assemblage mécanique | 9–15 € | estimation |
| Livraison | multi-fournisseurs | frais d'envoi | 8–15 € | estimation |
| **Total indicatif livré** | | | **41,48–56,48 €** | sous plafond 70 € |

## 3. Pourquoi cette architecture

Le dépôt cible déjà ESP32-S3 dans PlatformIO. Il contient TwaiJ1979ReadLink, qui encapsule les échanges CAN classique en s'appuyant sur le contrôleur TWAI intégré. Cela évite d'acheter une NUCLEO-G474RE, un MCP2518FD, un second MCU et des cartes supplémentaires pour le premier objectif Camaro.

Go Tronic confirme que le module SN65HVD230 fonctionne en 3,3 V, présente des broches mâles pour le microcontrôleur et un bornier à vis pour CANH/CANL. Le module annonce une protection antistatique, mais ne publie pas de broche RS/standby sur son brochage à six signaux. Le 74HC125N DIP-14 est donc ajouté entre TWAI_TX et TXD :
- /OE1 est rappelé au niveau haut par une résistance 10 kΩ ;
- le niveau haut désactive la sortie du buffer ;
- TXD du transceiver est rappelé au niveau haut (état recessif) ;
- le firmware tire /OE1 bas uniquement lorsqu'une session de diagnostic admise autorise TX.

Le 74HC125N est un boîtier DIP-14 THT et peut être soudé par l'utilisateur. Aucune opération CMS n'est nécessaire.

## 4. Compatibilité logicielle et limites

- TwaiJ1979ReadLink existe, mais suppose un contrôleur TWAI déjà initialisé et une session exclusive.
- Le chemin USB diagnostic actuel compose un transport SPI vers STM32 ; il faut créer le propriétaire de carte ESP32-S3/TWAI et le chemin USB direct.
- Le firmware de démarrage actuel reste limité à la découverte ; aucune campagne CAN véhicule n'est encore activée.
- CAN classique seulement, un canal.
- Le module SN65HVD230 n'est pas un contrôleur CAN et ne fait pas CAN FD.
- Le module n'est pas isolé galvaniquement ; sa protection ESD ne prouve pas une tenue complète aux transitoires automobiles.
- Le 74HC125 est un inhibiteur TX, pas un composant de protection CAN.
- SWCAN, K-Line, J1850, Mid-Speed, DoIP et J2534 hors MVP.
- Aucun essai véhicule avant revue électrique et intégration logicielle.

## 5. Sources vérifiées

- ESP32-S3-DevKitC-1, headers soudés : https://www.neven7.eu/p/esp32-s3-devkitc-1-development-board
- Go Tronic, module Waveshare SN65HVD230, prix TTC, stock, brochage et alimentation 3,3 V : https://www.gotronic.fr/art-module-sn65hvd230-can-48593.htm
- L'Impulsion, 74HC125 DIP-14 THT : https://www.limpulsion.fr/art/74HC125/4_BUFFER_DRIVER_LIGNE_3_ETATS_DIP14_CMOS
- Fiche fabricant TI SN65HVD230 : https://www.ti.com/lit/ds/symlink/sn65hvd230.pdf
- Espressif TWAI : https://docs.espressif.com/projects/esp-idf/en/latest/esp32/api-reference/peripherals/twai.html

Aucun achat, test, build ou raccordement véhicule n'a été réalisé.
