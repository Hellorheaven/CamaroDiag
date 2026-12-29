# CamaroDiagConnector — MVP DIY économique (<70 €)

**Décision de conception prioritaire :** premier prototype CAN classique, compatible avec le besoin de diagnostic Camaro 2012–2015 LFX, sans fabricant, sans PCBA et sans soudure CMS utilisateur.

## Objectif

Construire une interface réellement utilisable par CamaroDiag à un coût nettement inférieur au VXDIAG VCX FD (~150 €). Le budget cible est **40–55 € livré**, plafond absolu **70 €**. On ne cherche pas à cloner le VCX FD : on vise d'abord le bus CAN classique nécessaire aux échanges de diagnostic de cette génération de Camaro.

## Architecture MVP retenue

- **Carte hôte :** ESP32-S3-DevKitC-1, variante avec headers déjà soudés.
- **Contrôleur CAN :** contrôleur TWAI intégré à l'ESP32-S3 (CAN classique uniquement).
- **Transceiver :** module Waveshare SN65HVD230 3,3 V préassemblé, avec borniers et headers.
- **Hôte CamaroDiag :** USB série natif/USB-UART selon le connecteur utilisé sur la variante ESP32-S3.
- **DLC :** J1962 mâle ; CAN-H pin 6, CAN-L pin 14, masses pins 4/5.
- **Alimentation :** USB depuis l'hôte ; pin 16 VBAT non connectée.

Cette architecture réutilise la base logicielle ESP32-S3 existante du dépôt et le composant `TwaiJ1979ReadLink` déjà présent. Elle évite un second contrôleur CAN externe, le STM32G474, le MCP2518FD et les cartes supplémentaires.

## Chiffrage indicatif vérifié

| Élément | Prix TTC observé |
|---|---:|
| ESP32-S3-DevKitC-1, headers soudés (Neven) | 10,50 € |
| Module Waveshare SN65HVD230 (Go Tronic) | 4,75 € |
| Connecteur J1962 mâle à câbler (DIAG-AUTO) | 6,00 € |
| Câble USB | 3–5 € |
| Boîtier et fixation | 4–6 € |
| Fils courts, gaine, connectique | 2–4 € |
| Petites fournitures / marge | 2–3 € |
| **Sous-total estimé** | **32,25–39,25 €** |
| Réserve livraison multi-fournisseurs | 8–15 € |
| **Total estimé livré** | **40,25–54,25 €** |

Prix affichés consultés le 29 décembre 2026 ; disponibilité et frais de port à reconfirmer au panier. Aucun achat n'a été effectué. La marge sous 70 € permet de corriger un oubli de connectique sans changer d'architecture.

## Compatibilité logicielle — point essentiel

La revue du firmware existant montre :
- ESP32-S3 est déjà la cible de compilation PlatformIO (`connectors/firmware/esp32s3/platformio.ini`).
- `TwaiJ1979ReadLink` existe déjà et gère CAN classique, identifiants 11/29 bits, DLC 1–8, envoi single-shot et contrôles d'erreurs/pertes.
- Le runtime USB de campagne actuel utilise cependant un transport SPI interprocesseur vers le STM32 (`serveJ1979RemoteUsb` / `readlink::SpiTransport`). Le chemin direct TWAI n'est pas encore raccordé à ce service ni au propriétaire matériel de carte.
- Le firmware de démarrage actuel reste limité à la découverte ; aucune commande de diagnostic CAN n'est activée par défaut.

**Conséquence :** le choix matériel est cohérent avec les briques existantes, mais l'interface ne sera pas fonctionnelle tant que le chemin TWAI direct, la configuration de la carte, l'admission de session et le transport USB hôte n'auront pas été intégrés. Ne pas annoncer une compatibilité immédiate.

## Périmètre du MVP

Inclus après intégration logicielle :
- un canal CAN classique ;
- trames standard 11 bits et étendues 29 bits ;
- requêtes/réponses OBD et GMLAN sur la paire CAN classique retenue ;
- transport USB vers CamaroDiag.

Non inclus :
- CAN FD ;
- SWCAN GM SAE J2411 (DLC pin 1) ;
- K-Line/L-Line (pins 7/15) ;
- J1850 VPW/PWM (pins 2/10) ;
- Mid-Speed/fault-tolerant CAN ;
- LIN, ALDL, CCD, DoIP ;
- trois canaux CAN FD ;
- J2534, ISO 22900 D-PDU ou RP1210.

Aucune de ces fonctions ne doit être affichée comme disponible avant une implémentation matérielle et logicielle réelle.

## Limites électriques et sécurité

Le module Go Tronic SN65HVD230 indique une protection antistatique ; cela ne prouve pas une qualification complète aux transitoires automobiles ISO 7637 ni une protection load-dump. Le SN65HVD230 est un transceiver de couche physique, pas un contrôleur CAN. Sa fiche fabricant spécifie notamment une plage de mode commun et une tenue aux transitoires de mode commun, mais cela ne remplace pas une revue du module complet et du faisceau.

Le premier montage est un prototype de développement. Avant raccordement au véhicule, il faut fermer le schéma réel, les masses, la protection des lignes, l'état de repos TX/RS, l'absence de terminaison 120 Ω ajoutée et la tenue aux défauts. La broche J1962 pin 16 reste non connectée ; aucune alimentation véhicule n'est utilisée.

## Assemblage

- Pas de PCB personnalisé, pas de fabricant, pas de PCBA.
- Acheter l'ESP32-S3 avec headers soudés et le module CAN avec borniers/headers montés.
- L'utilisateur réalise les connexions enfichables, le montage dans le boîtier et les soudures THT du connecteur J1962.
- Aucune soudure CMS, aucun câblage volant exposé côté véhicule.
- Aucun achat sans accord explicite.

## Sources

- ESP32-S3 DevKitC-1, variante headers soudés à 10,50 € TTC : https://www.neven7.eu/p/esp32-s3-devkitc-1-development-board
- Module Waveshare SN65HVD230 à 4,75 € TTC, stock affiché par le vendeur : https://www.gotronic.fr/art-module-sn65hvd230-can-48593.htm
- Connecteur J1962 mâle à câbler, 5 € HT : https://www.diag-auto.com/fr/cables-specifiques-non-eobd-/1089-cable-obd2-16-broches.html
- Espressif TWAI : https://docs.espressif.com/projects/esp-idf/en/latest/esp32/api-reference/peripherals/twai.html
- TI SN65HVD230 : https://www.ti.com/lit/ds/symlink/sn65hvd230.pdf

## Étapes de réalisation

1. Confirmer le brochage de la variante ESP32-S3 et du module SN65HVD230 ; figer les broches TWAI et l'état électrique au reset.
2. Implémenter le propriétaire matériel direct ESP32-S3/TWAI et raccorder `TwaiJ1979ReadLink` au service USB authentifié, sans supprimer les garde-fous existants.
3. Aligner le protocole USB et le client CamaroDiag sur ce chemin direct.
4. Mettre à jour la documentation de câblage et les capacités annoncées.
5. Les tests/builds restent différés jusqu'à demande explicite ; aucun essai véhicule n'est réalisé pendant ce développement.

**État :** architecture matérielle MVP retenue ; intégration firmware/USB encore à faire. Aucun achat, test, build, essai véhicule ou raccordement physique effectué.
