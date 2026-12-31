# CamaroDiagConnector — MVP DIY économique (<70 €)

**Décision de conception prioritaire :** construire une interface réellement exploitable par CamaroDiag, nettement moins chère qu'un VXDIAG VCX FD vendu autour de 150 €. Le premier lot vise le diagnostic CAN classique de la Camaro 2012–2015 LFX. Il ne cherche pas à cloner toutes les fonctions du VCX FD.

## Objectif et contraintes

- Budget matériel livré : cible **43–57 €**, plafond absolu **70 €**.
- Aucun fabricant, aucune sous-traitance PCBA, aucun PCB personnalisé.
- Aucun CMS à souder par l'utilisateur ; uniquement modules préassemblés et quelques composants THT accessibles.
- Connexion directe à la prise J1962, sans ELM327 ni adaptateur OBD tiers.
- Priorité au fonctionnement réel sur le véhicule cible, pas à l'accumulation de protocoles.
- Aucun achat sans accord explicite.

## Architecture MVP retenue

- **MCU / USB :** ESP32-S3-DevKitC-1, variante avec headers déjà soudés.
- **Contrôleur CAN :** contrôleur TWAI intégré à l'ESP32-S3, CAN classique uniquement.
- **Transceiver :** module Waveshare SN65HVD230 3,3 V préassemblé, avec bornier CAN et broches mâles.
- **Inhibition matérielle TX :** un 74HC125N en DIP-14 (THT) placé entre TWAI_TX et TXD du transceiver. Une résistance tire l'entrée /OE vers 3,3 V : sortie haute impédance et émission bloquée au démarrage. Le firmware ne peut autoriser l'émission qu'en tirant /OE à l'état actif pendant une session admise.
- **DLC :** J1962 mâle ; CAN-H pin 6, CAN-L pin 14 ; masse signal pin 5. Pin 4 (masse châssis) reste distincte et non reliée dans le prototype initial.
- **Alimentation :** USB depuis l'hôte ; J1962 pin 16 VBAT non connectée.

Le 74HC125 est un composant THT DIP-14 : il respecte la contrainte de ne pas faire souder de CMS. Le condensateur de découplage 100 nF est lui aussi traversant. Le module Waveshare n'expose pas de broche RS/standby dans son brochage publié ; le 74HC125 ajoute donc une inhibition TX matérielle sans modifier le module.

## Brochage de principe

| Élément | Connexion proposée | État |
|---|---|---|
| ESP32-S3 GPIO5 | TWAI_RX ← RXD du SN65HVD230 | candidat, à confirmer |
| ESP32-S3 GPIO5 | TWAI_RX ← RXD du SN65HVD230 | candidat, à confirmer |
| ESP32-S3 GPIO6 | commande /OE1 du 74HC125 (broche 1) | candidat ; haut = TX bloqué, bas = TX autorisé |
| 74HC125 broche 3 | sortie Y1 → TXD du SN65HVD230 | liaison série de transmission |
| 74HC125 broche 14 / 7 | 3,3 V / GND | alimentation logique |
| Résistance 10 kΩ | /OE1 vers 3,3 V | inhibition par défaut au reset |
| Résistance 10 kΩ | TXD du SN65HVD230 vers 3,3 V | état recessif quand Y1 est en haute impédance |
| Module SN65HVD230 | 3,3 V, GND, TXD, RXD, CANH, CANL | selon la fiche et le schéma exacts du module |
| J1962 pin 6 / 14 | CANH / CANL | paire CAN classique |
| J1962 pin 5 | référence de masse signal | raccordement initial |
| J1962 pin 4 | masse châssis | séparée, non raccordée dans ce prototype |
| J1962 pin 16 | VBAT | **non connecté** |

Les broches non utilisées du 74HC125 doivent être fixées à des niveaux logiques définis ; aucune entrée CMOS ne doit flotter. Le pinout constructeur expose GPIO4/5/6 sur J1 et réserve GPIO19/20 au USB natif. Le profil firmware `esp32s3_devkitc1_n16r8_profile.h` retient donc GPIO4/5/6 pour TX/RX/TX_GATE_N. Vérifier la référence N16R8 et la continuité physique à réception avant montage ; cette vérification de réception n'est pas un essai véhicule.

**Logique de sécurité du TX gate :** /OE haut = sortie du buffer haute impédance ; la résistance sur TXD maintient le transceiver à l'état recessif. /OE bas = transmission possible. La résistance externe maintient l'émission bloquée pendant reset, boot ou perte de commande GPIO. Ce gate assure seulement un état bloqué au reset/perte de commande haute impédance ; il ne coupe pas un GPIO6 bloqué à l'état bas. Un watchdog matériel externe doit conditionner l'autorisation TX avant tout usage véhicule. Ce gate n'est ni une isolation galvanique ni une protection contre les surtensions.

## Chiffrage indicatif vérifié

| Élément | Prix TTC observé / estimé |
|---|---:|
| ESP32-S3-DevKitC-1, headers soudés (Neven) | 10,50 € |
| Module Waveshare SN65HVD230 (Go Tronic) | 4,75 € |
| 74HC125N DIP-14 THT (L'Impulsion) | 0,73 € |
| Résistances 10 kΩ, condensateur 100 nF, petite plaque THT et fils de liaison | 1,55–2,65 € |
| Connecteur J1962 mâle à câbler | 6–8 € estimés, à reconfirmer |
| Câble USB adapté à la variante de carte | 3–5 € |
| Boîtier et fixation | 4–6 € |
| Gaine, câblage et petites fournitures | 2–4 € |
| **Sous-total indicatif** | **32,53–41,63 €** |
| Réserve livraison multi-fournisseurs | 8–15 € |
| **Total estimé livré** | **40,53–56,63 €** |

Les prix et stocks ont été consultés le 29 décembre 2026. Les frais de port exacts et le connecteur J1962 doivent être confirmés avant achat. Le total reste volontairement sous 70 € avec une marge de sécurité. Aucun achat n'a été effectué.

## Compatibilité logicielle — état réel du dépôt

La revue du firmware existant montre :
- PlatformIO cible déjà ESP32-S3 (connectors/firmware/esp32s3/platformio.ini).
- TwaiJ1979ReadLink existe et encapsule les échanges CAN classique, avec identifiants 11/29 bits, DLC 1–8, envoi single-shot et surveillance des pertes/erreurs.
- Le runtime USB de campagne actuel compose cependant un transport SPI interprocesseur vers STM32 (serveJ1979RemoteUsb / readlink::SpiTransport). Le chemin direct TWAI n'est pas encore raccordé au service USB authentifié ni au propriétaire matériel de carte.
- Le firmware de démarrage actuel reste limité à la découverte ; aucune commande de diagnostic CAN n'est activée par défaut.

**Conséquence :** le choix matériel est cohérent avec les briques logicielles existantes, mais l'interface ne sera pas fonctionnelle tant que le propriétaire de carte TWAI, la configuration, le TX gate, l'admission de session et le chemin USB direct n'auront pas été intégrés. Ne pas annoncer une compatibilité immédiate.

Le TX gate est une protection matérielle d'émission, pas une demande de consentement UI supplémentaire pour les lectures. Les écritures ECU restent soumises au consentement explicite déjà défini par CamaroDiag.

## Périmètre du MVP

Inclus après intégration logicielle et revue électrique :
- un canal CAN classique ;
- trames standard 11 bits et étendues 29 bits ;
- requêtes/réponses OBD et GMLAN sur la paire CAN confirmée ;
- transport USB vers CamaroDiag.

Hors MVP :
- CAN FD et multi-canaux ;
- SWCAN GM SAE J2411 (DLC pin 1) ;
- K-Line/L-Line (pins 7/15) ;
- J1850 VPW/PWM (pins 2/10) ;
- Mid-Speed/fault-tolerant CAN ;
- LIN, ALDL, CCD, DoIP ;
- J2534, ISO 22900 D-PDU et RP1210.

Aucune de ces fonctions ne doit être affichée comme disponible avant une implémentation matérielle et logicielle réelle. Le CAN FD n'est pas acheté pour le premier lot : le besoin prioritaire est le CAN classique de la Camaro Gen 5 ciblée.

## Limites électriques et sécurité

Le module Go Tronic SN65HVD230 annonce une protection antistatique, mais cela ne démontre pas une qualification complète aux transitoires automobiles ISO 7637, au load-dump ou à tous les défauts de ligne. Le module n'est pas isolé galvaniquement. Le 74HC125 bloque l'émission au reset, mais ne protège pas les lignes CAN contre une surtension.

Le premier montage reste un prototype de développement. Avant tout raccordement véhicule, il faut fermer la revue du schéma réel, des masses, des protections CAN, du comportement aux défauts, de l'état de repos TX et du faisceau. Ne pas ajouter de résistance 120 Ω : le véhicule est déjà terminé. La broche J1962 pin 16 reste non connectée.

## Assemblage

- Pas de PCB personnalisé, pas de fabricant, pas de PCBA.
- Acheter l'ESP32-S3 avec headers soudés et le module CAN préassemblé.
- Le 74HC125N est en DIP-14 THT ; résistances et plaque de prototypage sont traversantes.
- L'utilisateur réalise les connexions enfichables, le montage dans le boîtier et les soudures THT du petit étage d'inhibition et du connecteur J1962.
- Aucune soudure CMS, aucun câblage volant exposé côté véhicule.
- Aucun achat sans accord explicite.

Le câblage point-à-point et le brochage complet du buffer sont consignés dans [la netlist Rev A2](rev-a2-diy-netlist.csv).

## Sources

- ESP32-S3 DevKitC-1, variante headers soudés à 10,50 € TTC : https://www.neven7.eu/p/esp32-s3-devkitc-1-development-board
- Module Waveshare SN65HVD230 à 4,75 € TTC, en stock affiché, alimentation 3,3 V, bornier CAN, broches mâles, protection antistatique : https://www.gotronic.fr/art-module-sn65hvd230-can-48593.htm
- TI SN65HVD230, fiche fabricant : https://www.ti.com/lit/ds/symlink/sn65hvd230.pdf
- 74HC125 DIP-14 THT à 0,73 € TTC : https://www.limpulsion.fr/art/74HC125/4_BUFFER_DRIVER_LIGNE_3_ETATS_DIP14_CMOS
- ESP32-S3 TWAI / ESP-IDF : https://docs.espressif.com/projects/esp-idf/en/latest/esp32/api-reference/peripherals/twai.html
- Connecteur J1962 mâle à câbler, ancien prix de référence 5 € HT à reconfirmer : https://www.diag-auto.com/fr/cables-specifiques-non-eobd-/1089-cable-obd2-16-broches.html

## Étapes de réalisation

1. Confirmer le brochage de la variante ESP32-S3 et figer les GPIO TWAI / TX gate.
2. Capturer le schéma THT du buffer 74HC125, ses résistances de rappel et les états sûrs au reset.
3. Implémenter le propriétaire matériel direct ESP32-S3/TWAI et raccorder TwaiJ1979ReadLink au service USB authentifié, sans supprimer les garde-fous existants.
4. Aligner le protocole USB et le client CamaroDiag sur ce chemin direct.
5. Mettre à jour la documentation de câblage et les capacités annoncées.
6. Les tests/builds restent différés jusqu'à demande explicite ; aucun essai véhicule n'est réalisé pendant ce développement.

**État :** architecture MVP sous 70 € retenue et point de blocage TX matériel identifié/corrigé au niveau de conception. Intégration firmware/USB et revue complète des protections encore à faire. Aucun achat, test, build, essai véhicule ou raccordement physique effectué.
