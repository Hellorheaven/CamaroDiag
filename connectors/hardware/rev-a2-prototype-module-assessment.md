# CamaroDiagConnector — évaluation des modules préassemblés pour le MVP DIY <70 €

**Statut :** présélection de modules pour un prototype économique. Aucune commande, aucune qualification véhicule et aucune approbation définitive d'achat.

## 1. Critères

- Carte et module livrés assemblés, headers et borniers montés.
- Aucun CMS à souder ni PCBA sous-traitée.
- Connexions par headers préinstallés, borniers ou faisceaux.
- Coût total cible 40–55 €, plafond 70 € livré.
- Un seul canal de diagnostic dans le premier lot ; pas de duplication de contrôleurs.
- Une fonction ne sera déclarée supportée qu'après intégration firmware et hôte.

## 2. Présélection MVP

| Élément | Candidat | Rôle | Prix observé | Statut |
|---|---|---|---:|---|
| MCU / USB | ESP32-WROOM DevKit préassemblé | USB série, SPI, traitement | 7–15 € | candidat ; headers à vérifier |
| CAN FD | DomoticX ECF01 | MCP2518 40 MHz + ISO1042 isolé + DC/DC isolé + TVS/ESD | 13,67 € TTC | candidat prioritaire ; disponibilité à reconfirmer |
| Connecteur véhicule | J1962 mâle DIAG-AUTO | raccordement CAN-H/L et masses | 5 € HT | candidat |
| Boîtier / câble / fils | composants standards | protection mécanique et interconnexion | 11–19 € | enveloppe budgétaire |

Le module ECF01 annonce les caractéristiques ci-dessus et est livré avec headers. Sa fiche produit affiche simultanément un compteur de stock et une notification de disponibilité : ne pas considérer le stock comme confirmé avant vérification vendeur.

## 3. Pourquoi ne pas utiliser la NUCLEO-G474RE et l'architecture multiprocesseur ?

Elles sont trop coûteuses et trop complexes pour l'objectif économique actuel. Trois FDCAN, un ESP32 séparé, des PHY SWCAN/Mid-Speed, une matrice DLC, une alimentation automobile et une PCBA ne sont pas nécessaires pour démontrer la première liaison CAN de CamaroDiag. Ces éléments restent des pistes d'évolution, pas la BOM du MVP.

## 4. Limites de protocoles

Le premier canal couvre le bus CAN classique et CAN FD via MCP2518FD, mais l'ESP32 ne remplace pas le contrôleur CAN FD : le MCP2518FD le fournit via SPI. Le transceiver ISO1042 assure la couche physique isolée.

Le premier faisceau ne câble que J1962 pins 6/14 (CAN-H/CAN-L) et 4/5 (masses). La broche 16 (VBAT) reste non raccordée. Le connecteur pin 1 SWCAN, pin 7/15 K/L-Line et pins 2/10 J1850 restent non câblés.

Le support logiciel du contrôleur MCP2518FD sur ESP32, le transport série vers CamaroDiag et le protocole d'échange doivent être implémentés. Le module seul n'est pas une interface de diagnostic utilisable.

## 5. Solutions de repli / extensions non retenues

- ESP32 TWAI + module SN65HVD230 : solution CAN classique à bas coût, mais pas CAN FD ; ne pas la présenter comme équivalente au module MCP2518FD.
- MCP2515 + TJA1050 : CAN classique uniquement, 8 octets et pas CAN FD ; non retenu comme cœur du MVP.
- K-Line L9637 et GM SWCAN NCV7356 : aucun module préassemblé abordable avec brochage/protection suffisamment documentés n'a été confirmé dans cette passe ; ne pas promettre ces protocoles ni acheter des composants nus.
- J1850 VPW/PWM, Mid-Speed, DoIP et multi-canaux : hors MVP.

## 6. Sources

- DomoticX ECF01 : https://domoticx.net/webshop/can-bus-fd-classic-20b-communication-module-33v-spi-mcp2518-40mhz-iso1042-isolated-tvs-esd-protection-domoticx-experience-ecf01-v1/
- ESP-IDF TWAI : https://docs.espressif.com/projects/esp-idf/en/latest/esp32/api-reference/peripherals/twai.html
- DIAG-AUTO J1962 mâle : https://www.diag-auto.com/fr/cables-specifiques-non-eobd-/1089-cable-obd2-16-broches.html

Aucun achat, câblage final, test logiciel, test électrique ou essai véhicule n'a été réalisé.
