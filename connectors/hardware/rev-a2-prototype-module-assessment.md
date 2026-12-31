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
| **Total indicatif livré** | | | **40,48–56,48 €** | sous plafond 70 € |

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


## Addendum de décision — achats compatibles zéro soudure (30 décembre 2026)

La ligne 74HC125N DIP-14 de la présélection précédente est **annulée pour l'assemblage utilisateur**. Le texte indiquant que l'utilisateur pourrait souder ce composant THT est obsolète et contraire à la contrainte actuelle : aucune soudure, ni CMS ni traversant.

### Achat possible maintenant — prototype de table seulement

| Composant | Référence à rechercher | Quantité | Condition impérative | Usage |
|---|---|---:|---|---|
| Carte hôte | ESP32-S3-DevKitC-1 N16R8 | 1 | Headers déjà montés en usine | USB et contrôleur TWAI intégré |
| PHY CAN | Waveshare SN65HVD230 module | 1 | Broches mâles et bornier CAN déjà montés | Réception CAN classique sur table |
| Câble USB | câble de données correspondant au connecteur de la carte | 1 | Câble complet prêt à l'emploi | Alimentation USB et console série |
| Cordons logiques | cordons préfabriqués compatibles avec les headers installés | jeu | Aucun fil nu à dénuder ou sertir | Interconnexion interne sur table uniquement |

Prix indicatifs précédemment relevés : ESP32-S3-DevKitC-1 avec headers 10,50 € ; module SN65HVD230 4,75 €. Ces prix et stocks ne sont pas revérifiés dans cet addendum ; vérifier la variante et les connecteurs montés avant commande.

### Ne pas acheter pour le moment

- 74HC125N DIP-14, résistances et condensateurs nus, plaque de prototypage et tout composant à souder ;
- connecteur J1962 mâle à câbler ou faisceau à sertir ;
- module ELM327 externe : il ne remplace pas l'électronique autonome du Connector et ne fournit ni CAN FD, ni DoIP, ni J2534 complet ;
- MCP2518FD, STM32 supplémentaire, PHY SWCAN/Mid-Speed ou modules DoIP avant gel du plan Rev A4 et vérification des interfaces réelles.

### Limites avant tout achat orienté véhicule

Le module SN65HVD230 choisi n'apporte ni isolation galvanique ni qualification complète aux transitoires automobiles. Son TXD ne doit pas être piloté par le MCU tant qu'un interlock TX matériel préassemblé et indépendant n'est pas sélectionné et documenté. Aucun raccordement J1962, aucune alimentation depuis la broche 16 et aucune transmission sur véhicule ne sont autorisés par cette présélection.

Le firmware ESP32-S3 actuel ne fournit que la découverte PING/CAPS/STATUS dans son chemin standard ; les capacités ECU y sont désactivées parce que le chemin matériel/USB complet n'est pas raccordé, pas parce qu'une restriction produit arbitraire est souhaitée. Le chemin TWAI existant doit être intégré au service USB avant d'annoncer le diagnostic CAN.
