# CamaroDiagConnector — évaluation des modules préassemblés pour le MVP DIY <70 €

**Statut :** présélection matérielle basée sur les besoins du firmware existant. Aucun achat ni raccordement véhicule.

## 1. Critères
- Modules préassemblés, headers et borniers déjà montés.
- Aucun CMS à souder et aucune fabrication PCBA.
- Un seul canal CAN classique pour le premier lot.
- Réutiliser autant que possible le firmware ESP32-S3 et le client hôte existants.
- Budget total livré inférieur à 70 €.

## 2. Présélection

| Élément | Référence | Rôle | Prix TTC | État |
|---|---|---|---:|---|
| MCU | ESP32-S3-DevKitC-1 avec headers soudés, Neven | USB, TWAI, firmware existant | 10,50 € | stock affiché |
| Transceiver | Waveshare SN65HVD230, Go Tronic | PHY CAN 3,3 V, bornier et headers | 4,75 € | stock affiché |
| Connecteur | J1962 mâle à câbler, DIAG-AUTO | liaison OBD | 6,00 € TTC | 5 € HT affichés |
| Boîtier, câble, fils | pièces standard | assemblage | 11–18 € | estimation |

## 3. Pourquoi cette architecture

Le dépôt cible déjà ESP32-S3 dans PlatformIO. Il contient `TwaiJ1979ReadLink`, qui encapsule les échanges CAN classique en s'appuyant sur le contrôleur TWAI. Cela permet d'éviter l'achat d'une NUCLEO-G474RE, d'un MCP2518FD, d'un second MCU et de cartes supplémentaires.

Le chemin direct n'est toutefois pas fini : `serveJ1979RemoteUsb` utilise aujourd'hui le transport SPI interprocesseur vers STM32. Il faut développer une composition USB directe autour de `TwaiJ1979ReadLink`, avec le propriétaire de carte, le démarrage/arrêt TWAI et les mêmes contrôles de session. Le firmware par défaut reste limité à la découverte.

## 4. Limites
- CAN classique seulement, un canal.
- Le module SN65HVD230 n'est pas un contrôleur CAN et ne fait pas CAN FD.
- La protection antistatique annoncée ne constitue pas une qualification automobile complète aux transitoires.
- SWCAN, K-Line, J1850, Mid-Speed, DoIP et J2534 hors MVP.
- Aucun essai véhicule avant revue électrique et intégration logicielle.

## 5. Sources
- ESP32-S3-DevKitC-1 soudé : https://www.neven7.eu/p/esp32-s3-devkitc-1-development-board
- Waveshare SN65HVD230 : https://www.gotronic.fr/art-module-sn65hvd230-can-48593.htm
- J1962 : https://www.diag-auto.com/fr/cables-specifiques-non-eobd-/1089-cable-obd2-16-broches.html
- Espressif TWAI : https://docs.espressif.com/projects/esp-idf/en/latest/esp32/api-reference/peripherals/twai.html

Aucun achat, test ou raccordement véhicule n'a été réalisé.
