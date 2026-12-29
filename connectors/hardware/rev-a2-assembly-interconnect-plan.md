# CamaroDiagConnector — plan d'interconnexion MVP DIY <70 €

## Modules retenus

- ESP32-S3-DevKitC-1 avec headers déjà soudés.
- Module Waveshare SN65HVD230 3,3 V préassemblé, borniers CAN et broches mâles.
- 74HC125N en boîtier DIP-14 THT pour l'inhibition matérielle de TX.
- Résistances THT 10 kΩ, petite plaque de prototypage THT et fils courts.
- Connecteur J1962 mâle câblé, câble USB adapté et boîtier isolant.

## Brochage DLC de principe

| J1962 | Fonction | Connexion MVP |
|---:|---|---|
| 4 | masse châssis | séparée ; non raccordée dans le prototype initial |
| 5 | masse signal | GND de référence du transceiver, après revue de masse |
| 6 | CAN-H | CANH du SN65HVD230 |
| 14 | CAN-L | CANL du SN65HVD230 |
| 16 | +12 V véhicule | **non connecté** |
| 1 | GM SWCAN | non connecté |
| 2 / 10 | J1850 | non connecté |
| 7 / 15 | K/L-Line | non connecté |
| autres | discrétionnaires | non connectées |

Ne pas relier arbitrairement les pins 4 et 5 ensemble. La masse signal et la masse châssis restent deux domaines distincts jusqu'à validation du schéma final.

## Liaison ESP32-S3 / TWAI / transceiver

**Profil retenu pour la BOM ESP32-S3-DevKitC-1 N16R8 :** GPIO4 = TWAI_TX, GPIO5 = TWAI_RX, GPIO6 = TX_GATE_N. Ces trois GPIO sont exposés sur l'en-tête J1 de la DevKitC-1 ; le port USB natif conserve GPIO19/20. Le mapping est codé dans `esp32s3_devkitc1_n16r8_profile.h` et injecté dans `Esp32S3TwaiHardware::Pins`. À réception, vérifier le marquage N16R8, l'orientation et la continuité des broches avant câblage ; les variantes de révision peuvent différer sur d'autres signaux (LED RGB), sans changer ces trois GPIO selon le pinout constructeur.

Rôle des trois signaux :
- TWAI_TX : entrée A1 du 74HC125, broche 2.
- TWAI_RX : RXD du SN65HVD230 vers l'entrée RX du contrôleur TWAI.
- TX_GATE_N : commande de /OE1 du 74HC125, broche 1 ; haut = transmission bloquée, bas = transmission autorisée.

SN65HVD230 :
- 3V3 et GND depuis la DevKitC-1 ;
- RXD vers l'entrée TWAI_RX du profil GPIO qualifié ;
- TXD depuis la sortie Y1 du 74HC125 (broche 3) ;
- CANH/CANL vers le bornier puis J1962 pins 6/14.

74HC125N DIP-14 — brochage PDIP vu de dessus, encoche en haut :
- broche 14 VCC vers 3V3 ; broche 7 GND vers masse logique ;
- broche 2 (1A) depuis GPIO4 / TWAI_TX ; broche 3 (1Y) vers TXD du transceiver ;
- broche 1 (1OE, actif bas) vers GPIO6 / TX_GATE_N, avec résistance 10 kΩ de rappel vers 3V3 ;
- résistance 10 kΩ entre TXD du transceiver et 3V3 pour garantir l'état récessif lorsque 1Y est en haute impédance ;
- broches 4 (2OE), 10 (3OE) et 13 (4OE) reliées à 3V3 pour désactiver les voies inutilisées ;
- broches 5 (2A), 9 (3A) et 12 (4A) reliées à GND pour ne laisser aucune entrée CMOS flotter ;
- broches 6 (2Y), 8 (3Y) et 11 (4Y) non connectées ;
- condensateur C1 de 100 nF entre broches 14 et 7, placé au plus près du boîtier ;
- toutes les masses logiques du prototype reviennent au GND de la DevKitC-1 ; le raccordement J1962 pin 5 reste soumis à la revue finale des masses.

Au reset, TX_GATE_N est maintenu au niveau haut par le rappel matériel : le buffer est désactivé indépendamment du firmware. TXD est tiré au niveau recessif par sa résistance. Le firmware ne peut autoriser TX qu'en tirant TX_GATE_N bas après acquisition du propriétaire de session et admission matérielle. **Limite de sûreté à ne pas masquer :** avec GPIO6 directement relié à /OE1, le 74HC125 garantit l'inhibition au reset et lorsque le GPIO revient en haute impédance, mais pas si le MCU se bloque en maintenant GPIO6 bas. Ce montage n'est donc pas encore un interlock indépendant contre un firmware figé. Avant toute connexion véhicule, ajouter une autorisation matérielle temporisée (watchdog externe/retriggerable) en série logique avec TX_GATE_N, dimensionnée et revue sur schéma. Ce circuit n'est pas une isolation galvanique et ne remplace pas les protections de ligne.

## Liaison hôte

USB de l'ESP32-S3 vers CamaroDiag. Le connecteur USB exact (USB natif ou USB-UART) dépend de la variante de carte et doit être figé avec le firmware. Le firmware actuel expose la découverte USB mais n'a pas encore branché le chemin diagnostic direct TWAI au service USB authentifié.

## Règles électriques

- Ne jamais connecter J1962 pin 16.
- Ne pas ajouter de résistance 120 Ω : le véhicule est déjà terminé.
- Pas de fils volants exposés côté véhicule.
- Le module SN65HVD230 annonce une protection antistatique ; ce n'est pas une qualification automobile complète aux transitoires.
- Le module n'est pas isolé galvaniquement.
- Le 74HC125 assure uniquement une inhibition matérielle de TX ; il ne protège pas CANH/CANL contre les surtensions.
- Ne pas connecter au véhicule avant revue du brochage, du niveau logique, des masses, du TX gate, des protections et du faisceau.

Netlist point-à-point : [rev-a2-diy-netlist.csv](rev-a2-diy-netlist.csv). **Statut :** câblage THT du MVP détaillé avec inhibition TX et découplage local. Ce n'est pas encore un schéma CAO final ni une autorisation de raccordement.
