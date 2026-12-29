# CamaroDiagConnector — BOM d'achat du MVP DIY <70 €

**Statut :** estimation d'approvisionnement uniquement. Aucun article n'est commandé ni approuvé à l'achat. Prix relevés le 29 décembre 2026 ; disponibilité et frais de port à reconfirmer au panier.

| Qté | Élément | Référence / vendeur | Prix TTC unitaire | Statut / remarque |
|---:|---|---|---:|---|
| 1 | Carte MCU | ESP32-S3-DevKitC-1 N16R8, headers soudés, Neven | 10,50 € | stock affiché ; choisir explicitement la variante avec pins soudés |
| 1 | Transceiver CAN | Waveshare SN65HVD230 3945, Go Tronic | 4,75 € | 21 en stock affichés ; 3,3 V, bornier CAN, broches mâles, protection antistatique |
| 1 | Buffer TX | 74HC125N DIP-14 THT, L'Impulsion | 0,73 € | 94 en stock affichés ; boîtier traversant, pas de CMS |
| 2 | Résistances | 10 kΩ THT | 0,05–0,15 € | rappel /OE et TXD ; prix estimé |
| 1 | Condensateur | 100 nF THT | 0,05–0,15 € | découplage local entre VCC/GND du 74HC125 |
| 1 | Support / plaque | plaque de prototypage THT ou support DIP-14 | 1,00–1,50 € | estimation |
| 1 | Connecteur véhicule | J1962 mâle avec faisceau / à câbler | 6–8 € | estimation ; ancien prix de référence 5 € HT à reconfirmer |
| 1 | Câble USB | selon connecteur exact de la DevKitC-1 | 3–5 € | vérifier le port USB de la variante |
| 1 | Boîtier | petit boîtier isolant | 4–6 € | estimation |
| 1 | Faisceau | fils courts, gaine, serre-câble, connecteurs | 2–4 € | estimation |
| — | Livraison | plusieurs vendeurs | 8–15 € | estimation multi-fournisseurs |
| | **Total estimé livré** | | **40,03–55,63 €** | marge conservée sous 70 € |

## Sources et vérifications

- ESP32-S3-DevKitC-1 avec headers soudés, 10,50 € TTC : https://www.neven7.eu/p/esp32-s3-devkitc-1-development-board
- Go Tronic, Waveshare SN65HVD230, 4,75 € TTC, stock et spécifications : https://www.gotronic.fr/art-module-sn65hvd230-can-48593.htm
- L'Impulsion, 74HC125 DIP-14 THT, 0,73 € TTC : https://www.limpulsion.fr/art/74HC125/4_BUFFER_DRIVER_LIGNE_3_ETATS_DIP14_CMOS
- Connecteur J1962, prix historique à reconfirmer : https://www.diag-auto.com/fr/cables-specifiques-non-eobd-/1089-cable-obd2-16-broches.html

## Exigences de montage

- Pas de PCB personnalisé ni PCBA.
- Pas de CMS à souder.
- Le SN65HVD230 est le transceiver ; le contrôleur CAN est le TWAI intégré à l'ESP32-S3.
- Le 74HC125 DIP-14 bloque matériellement TX par défaut ; /OE1 est rappelé haut et TXD est rappelé à l'état recessif.
- Ajouter C1 100 nF au plus près des broches 14/7 du 74HC125 ; fixer les entrées A inutilisées à GND et leurs /OE à 3V3.
- Ne pas connecter J1962 pin 16.
- Ne pas ajouter de résistance 120 Ω.
- Ne pas connecter au véhicule avant revue du brochage, des masses, des protections et du faisceau.
- Aucun achat sans accord explicite.
