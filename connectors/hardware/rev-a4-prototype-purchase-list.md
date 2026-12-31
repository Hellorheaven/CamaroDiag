# Rev A4 — liste d'achat du prototype de table (zéro soudure)

**État :** présélection limitée au bring-up hors véhicule. Cette liste ne constitue pas la BOM de la VCI finale et n'autorise aucun raccordement au DLC J1962.

## 1. Éléments achetables maintenant

| Qté | Élément | Référence / vendeur | Prix observé TTC | Exigence à la commande | Rôle |
|---:|---|---|---:|---|---|
| 1 | Carte ESP32-S3 | ESP32-S3-DevKitC-1, module N16R8, NEVEN P14600 | 10,50 € | Choisir explicitement la variante **headers soudés** ; refuser la variante sans broches | Hôte USB, Wi-Fi/BLE et contrôleur TWAI CAN classique |
| 1 | PHY CAN classique | Waveshare SN65HVD230, Go Tronic code 39648 / réf. Waveshare 3945 | 4,75 € | Module complet avec broches mâles et bornier CAN à vis montés | Transceiver 3,3 V pour essais de liaison sur table |
| 1 | Câble USB de données | USB-A vers Micro-B, USB 2.0 | À confirmer | Câble complet avec lignes de données ; utiliser le port USB-to-UART de la DevKitC-1, pas un câble charge-only | Flash/debug et alimentation USB |
| 1 jeu | 40 cordons Dupont femelle-femelle, 20 cm, 2,54 mm | Otronic AA043 | 1,85 € TTC | Nappe séparable, contacts femelles préassemblés ; aucun fil nu, aucun sertissage | Interconnexion logique de table entre les headers mâles |

**Total connu des modules et du jeu de cordons : 17,10 € TTC**, hors câble USB et frais de port. Les prix et stocks sont des observations de pages fournisseurs du 31 décembre 2026 ; ils peuvent changer avant commande.

Sources :
- NEVEN, [ESP32-S3-DevKitC-1 N16R8](https://www.neven7.eu/p/esp32-s3-devkitc-1-development-board) — la page distingue les variantes « soldered » et « without pins ».
- Go Tronic, [module CAN Waveshare SN65HVD230](https://www.gotronic.fr/art-module-sn65hvd230-can-48593.htm) — module 3,3 V, broches mâles 2,54 mm et bornier CAN à vis.\n- Otronic, [40 cordons Dupont femelle-femelle de 20 cm](https://www.otronic.nl/fr/dupont-jumper-cables-40-pieces-femelle-femelle-20c.html) — nappe séparable, connecteurs femelles préassemblés.\n- Espressif, [guide DevKitC-1](https://documentation.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.0.html) — câble USB 2.0 Standard-A vers Micro-B, port USB-to-UART ; le câble doit transporter les données.
- Texas Instruments, [datasheet SN65HVD230](https://www.ti.com/lit/ds/symlink/sn65hvd230.pdf).

## 2. Ce que ce lot permet — et ne permet pas

- Il permet de commencer le bring-up USB/firmware ESP32-S3 et l'intégration logique du pilote TWAI avec un PHY CAN classique.
- Le SN65HVD230 est un **transceiver**, pas un contrôleur CAN ; le contrôleur TWAI est dans l'ESP32-S3.
- Il ne fournit pas CAN FD, SWCAN, K-Line, J1850, DoIP, protections automobiles complètes, isolation galvanique ni interlock TX indépendant.
- Une seule carte PHY ne forme pas à elle seule un banc CAN multi-nœuds ; il faudra une seconde interface/nœud de banc documenté pour une véritable vérification d'échanges.
- Le câble USB à retenir est un USB-A vers Micro-B data pour le port USB-to-UART de la DevKitC-1 ; vérifier la révision physique reçue avant commande.

**Usage autorisé de cette présélection :** table isolée, alimentée par USB, sans câble J1962, sans alimentation véhicule, sans ECU, sans mémoire externe et sans émission vers un réseau automobile.

## 3. Ne pas acheter à ce stade

- 74HC125N, résistances, condensateurs, plaque THT ou tout composant nu : l'ancienne procédure de soudure, même traversante, est annulée.
- Connecteur J1962 mâle, faisceau véhicule, fils à dénuder ou contacts à sertir.
- STM32G474/Nucleo, MCP2518FD, transceivers SWCAN/K-Line/J1850, modules DoIP, convertisseurs VBAT et composants de protection automobile : les références finales, leurs interconnexions, leurs protections et l'interlock indépendant ne sont pas gelés.
- Module ELM327 externe : il ne remplace pas l'électronique autonome du Connector.

## 4. Conditions avant BOM de la VCI finale

La cible d'architecture est désormais la base commune ESP32-S3 + STM32G4 Rev A4, puis un module M-OBD-CAN initial. Avant tout achat destiné au véhicule, il faut fermer et vérifier ensemble :
1. le schéma électrique de la base et du module ;
2. les références exactes et datasheets des transceivers, protections, alimentations et connecteurs ;
3. les broches réelles et niveaux électriques des deux MCU ;
4. les watchdogs, latch, gates TX et retours de défaut indépendants du firmware ;
5. les protections contre inversion, surtension, transitoires, ESD, court-circuit et surchauffe ;
6. le faisceau J1962 préassemblé et contrôlé en usine ;
7. le chemin firmware USB ↔ ESP32 ↔ STM32 ↔ contrôleur/PHY, avec annulation et fermeture de session.

Aucun schéma KiCad, PCB fabricable, BOM véhicule complète ou compatibilité véhicule n'est revendiqué à ce stade.
