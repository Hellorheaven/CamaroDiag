# CamaroDiagConnector — MVP DIY économique (plafond 70 €)

**Décision de conception prioritaire — remplace les anciennes cibles Rev A2 surdimensionnées pour le premier prototype.**

## Objectif

Construire soi-même une interface réellement exploitable par CamaroDiag, à un coût nettement inférieur à un VXDIAG VCX FD vendu autour de 150 €. Le budget matériel visé est de **40 à 55 €**, avec un **plafond absolu de 70 €**, frais de livraison compris autant que possible.

Ce n'est pas un clone du VCX FD. Le premier lot doit fournir une liaison diagnostic CAN classique/CAN FD à un seul canal, directement depuis la prise J1962 du véhicule vers CamaroDiag. Les autres protocoles ne sont ajoutés que si une extension préassemblée abordable existe.

## Architecture retenue pour le premier prototype

- **Hôte :** carte ESP32-WROOM DevKit préassemblée, connecteurs déjà montés, USB vers PC.
- **Contrôleur CAN :** MCP2518FD sur module préassemblé SPI.
- **Couche physique :** transceiver ISO1042 isolé intégré au module CAN FD.
- **Protection bus :** TVS/ESD intégrée au module choisi ; vérifier la révision exacte et la documentation avant raccordement.
- **Câblage véhicule :** prise J1962 mâle avec conducteurs raccordés aux seules broches nécessaires : CAN-H pin 6, CAN-L pin 14, masses pins 4/5. Ne pas relier la broche 16 VBAT au prototype.
- **Alimentation :** USB depuis l'hôte ; pas d'alimentation depuis la batterie du véhicule dans ce MVP.
- **Liaison logicielle :** SPI entre ESP32 et MCP2518FD ; USB série entre ESP32 et CamaroDiag. Le protocole série CamaroDiag doit être défini/implémenté avant de déclarer l'interface compatible.

Le module DomoticX ECF01 consulté regroupe MCP2518, ISO1042, convertisseur isolé et protection TVS/ESD. Le vendeur indique des headers fournis et un bornier à connexion rapide. Prix affiché observé : 13,67 € TTC. Disponibilité affichée incohérente (compteur de stock et bouton de notification) : à reconfirmer, ce n'est pas encore une référence d'achat approuvée.

## Chiffrage indicatif

| Élément | Prix observé / enveloppe |
|---|---:|
| ESP32-WROOM DevKit préassemblé | 7–15 € |
| Module CAN FD MCP2518 + ISO1042 isolé + TVS/ESD | 13,67 € |
| Connecteur J1962 mâle à câbler | environ 6 € TTC (prix affiché 5 € HT) |
| Câble USB et fils courts / connecteurs | 4–7 € |
| Boîtier simple et fixation | 4–7 € |
| Petites fournitures / marge | 3–5 € |
| **Total matériel estimé** | **37,67–53,67 €** |
| Réserve livraison / variation de prix | 8–12 € |
| **Budget cible livré** | **46–66 €** |

Prix indicatifs consultés le 29 décembre 2026 ; ils peuvent évoluer. Aucun achat n'a été effectué. Le plafond de 70 € reste une contrainte de conception, pas une promesse de prix ferme avant panier fournisseur.

## Périmètre fonctionnel du MVP

Inclus dans le matériel :
- un canal CAN classique et CAN FD, sous réserve de confirmer le fonctionnement du module MCP2518FD avec le firmware ESP32 retenu ;
- trames 11 et 29 bits ;
- réception/émission CAN sur la paire dédiée J1962 6/14 ;
- alimentation par USB et isolation galvanique côté bus via ISO1042.

Non inclus à ce stade :
- SWCAN GM SAE J2411 (DLC pin 1) ;
- K-Line/L-Line (pins 7/15) ;
- J1850 VPW/PWM (pins 2/10) ;
- Mid-Speed/fault-tolerant CAN ;
- LIN, ALDL, CCD, DoIP ;
- trois canaux CAN FD simultanés ;
- J2534, ISO 22900 D-PDU ou RP1210 certifiés.

Ces fonctions ne doivent pas apparaître comme disponibles dans l'application tant qu'un module adapté et son intégration logicielle n'existent pas.

## Règles d'assemblage

- Aucun fabricant de PCB ni assembleur PCBA.
- Aucune soudure CMS utilisateur.
- Acheter les cartes et modules déjà assemblés, avec headers/borniers présents.
- L'utilisateur réalise uniquement le câblage, les connexions enfichables, le montage mécanique et éventuellement les soudures THT du connecteur J1962.
- Pas de breadboard ni de fils volants sur le véhicule ; utiliser un boîtier et un faisceau court correctement isolé.
- Pas d'achat ni de commande sans accord explicite de l'utilisateur.

## Sécurité et limites

Le module isolé avec TVS/ESD réduit le risque, mais ne constitue pas à lui seul une qualification automobile complète. La tolérance du connecteur, du câblage, des transitoires, des masses, des courts-circuits et des défauts doit être examinée. Le premier raccordement véhicule ne doit intervenir qu'après revue du schéma de câblage et des protections réelles du module livré. Ne jamais connecter la broche 16 au prototype de cette version.

## Sources consultées

- Module CAN FD MCP2518 + ISO1042 isolé + TVS/ESD, DomoticX ECF01 : https://domoticx.net/webshop/can-bus-fd-classic-20b-communication-module-33v-spi-mcp2518-40mhz-iso1042-isolated-tvs-esd-protection-domoticx-experience-ecf01-v1/
- ESP32 TWAI / contrôleur CAN classique intégré (utile en solution de repli, mais non CAN FD) : https://docs.espressif.com/projects/esp-idf/en/latest/esp32/api-reference/peripherals/twai.html
- Connecteur J1962 mâle à câbler, DIAG-AUTO : https://www.diag-auto.com/fr/cables-specifiques-non-eobd-/1089-cable-obd2-16-broches.html
- Carte ESP32-WROOM DevKit — prix indicatif observé autour de 7–15 € selon vendeur et version ; vérifier la présence des headers avant achat.

## Étapes de réalisation

1. Confirmer la disponibilité et la variante exacte du module ECF01, son brochage SPI, ses niveaux logiques et sa documentation.
2. Geler le brochage ESP32 ↔ MCP2518FD et le faisceau J1962, sans connecter le véhicule.
3. Définir le protocole USB série et l'adaptateur logiciel CamaroDiag.
4. Implémenter une première voie de lecture CAN avec journalisation brute.
5. Ajouter les protocoles additionnels seulement si leur coût marginal respecte le plafond et si les modules sont déjà assemblés.

**État :** architecture MVP proposée et documentée ; schéma de câblage final, firmware, intégration CamaroDiag et validation électrique restent à réaliser. Aucun test, build, essai véhicule ou achat n'a été effectué.
