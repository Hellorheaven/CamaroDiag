# CamaroDiagConnector — plan d'interconnexion MVP DIY <70 €

**But :** une interface simple et peu coûteuse, directement raccordée au DLC véhicule, sans adaptateur OBD tiers, sans fabricant et sans soudure CMS utilisateur.

## 1. Modules

- ESP32-WROOM DevKit : USB série côté PC, SPI vers le contrôleur CAN.
- Module DomoticX ECF01 : MCP2518FD + transceiver ISO1042 isolé + convertisseur isolé + TVS/ESD.
- Connecteur J1962 mâle à câbler.
- Boîtier isolant, câbles courts et connexions enfichables.

Le module CAN doit être livré avec headers et bornier installés. Les broches logiques SPI sont reliées au DevKit par faisceau court ; les lignes CAN-H/L sont raccordées au J1962.

## 2. Matrice J1962 du MVP

| Broche J1962 | Fonction | Connexion MVP |
|---:|---|---|
| 4 | masse châssis | masse côté véhicule selon schéma du module |
| 5 | masse signal | masse selon schéma du module |
| 6 | CAN-H | CAN-H du module isolé |
| 14 | CAN-L | CAN-L du module isolé |
| 16 | +12 V véhicule | **non connectée** |
| 1 | GM SWCAN | non connectée |
| 2 / 10 | J1850 VPW/PWM | non connectées |
| 7 / 15 | K-Line / L-Line | non connectées |
| autres | réservées / constructeur | non connectées |

Le câblage final des masses doit respecter le schéma du module isolé ; ne pas relier arbitrairement la masse isolée du bus au GND logique ESP32.

## 3. Liaison interne

- ESP32 SPI SCK/MOSI/MISO/CS vers MCP2518FD.
- INT du MCP2518FD vers une entrée GPIO/IRQ.
- RESET selon la documentation du module.
- Alimentation logique fournie par le DevKit ; confirmer la plage 3,3/5 V et les niveaux avant câblage.
- USB série ESP32 vers CamaroDiag ; framing, version de protocole, gestion des erreurs et reprise de session à définir côté firmware/host.

## 4. Interdictions

- Aucun fil nu, breadboard ou Dupont exposé côté véhicule.
- Aucun raccordement de J1962 pin 16.
- Aucune terminaison 120 Ω ajoutée sans vérification de la topologie ; le véhicule possède déjà sa terminaison.
- Ne pas connecter le bus avant vérification du bornier, de l'isolation, de la protection et du brochage de la variante exacte du module.
- Ne pas annoncer J2534, SWCAN, K-Line, J1850 ou CAN FD multi-canaux sur la seule base de ce MVP.

## 5. Statut

Ce plan est un brochage de principe. Les broches exactes du module ECF01 doivent être recopiées depuis sa documentation/révision livrée avant de figer le faisceau. Aucun test, essai véhicule, achat ou fabrication n'a été réalisé.
