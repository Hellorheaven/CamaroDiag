# CamaroDiagConnector — plan d'interconnexion MVP DIY <70 €

## Modules
- ESP32-S3-DevKitC-1 (headers déjà soudés).
- Module Waveshare SN65HVD230 3,3 V préassemblé.
- Connecteur J1962 mâle à câbler.
- USB, faisceau court, boîtier isolant.

## Brochage de principe

| J1962 | Fonction | Connexion |
|---:|---|---|
| 4 | masse châssis | masse selon schéma final |
| 5 | masse signal | masse selon schéma final |
| 6 | CAN-H | CANH du SN65HVD230 |
| 14 | CAN-L | CANL du SN65HVD230 |
| 16 | +12 V véhicule | **non connecté** |
| 1 | GM SWCAN | non connecté |
| 2 / 10 | J1850 | non connecté |
| 7 / 15 | K/L-Line | non connecté |

## Liaison ESP32-S3 / module CAN
- TWAI_TX de l'ESP32-S3 vers TXD du module.
- TWAI_RX de l'ESP32-S3 depuis RXD du module.
- 3V3 et GND selon la fiche module.
- La broche RS/standby du module doit avoir un état sûr documenté au reset ; ne pas la laisser flottante.
- Les broches GPIO TWAI seront figées après vérification de la carte exacte et des fonctions déjà réservées dans le firmware.

## Liaison hôte
USB de l'ESP32-S3 vers CamaroDiag. Le firmware actuel expose la découverte USB mais n'a pas encore branché le chemin diagnostic direct TWAI au service USB authentifié. Cette intégration est un livrable logiciel requis.

## Sécurité
- Ne pas connecter J1962 pin 16.
- Ne pas ajouter de résistance 120 Ω : le véhicule est déjà terminé.
- Pas de fils volants exposés côté véhicule.
- Le module SN65HVD230 annonce une protection antistatique ; elle ne remplace pas une revue de transitoires automobiles.
- Ne pas connecter au véhicule avant revue du brochage, du niveau logique, de RS, des masses et des protections.

**Statut :** principe de câblage, pas encore schéma final ni autorisation de raccordement.
