# CamaroDiagConnector — stratégie d'assemblage DIY sans fabricant

**Décision prioritaire :** montage utilisateur sous 70 € livré, sans sous-traitance, sans PCBA et sans soudure CMS.

- Acheter l'ESP32-S3-DevKitC-1 avec headers déjà soudés.
- Acheter le module CAN Waveshare SN65HVD230 préassemblé avec bornier et broches mâles.
- Ajouter un 74HC125N en DIP-14 THT, deux résistances de rappel et une petite plaque THT pour l'inhibition matérielle de transmission.
- Acheter un connecteur J1962 mâle câblé ou à câbler, un câble USB adapté, un boîtier et des fils courts.
- L'utilisateur réalise les connexions enfichables, le montage mécanique et les soudures THT simples du buffer, des résistances et du faisceau J1962.
- Aucune soudure CMS, aucun PCB personnalisé, aucun fabricant, aucun assembleur PCBA.
- Le budget matériel complet, livraison comprise, doit rester sous 70 €.
- Aucun achat n'est passé sans accord explicite.

Le module SN65HVD230 est un transceiver CAN 3,3 V ; le contrôleur CAN est le TWAI intégré à l'ESP32-S3. Le module n'expose pas de broche RS/standby dans son brochage publié. Le 74HC125 DIP-14 placé sur TXD fournit une inhibition matérielle par défaut : /OE est tiré au niveau haut au reset et TXD est maintenu à l'état recessif par un rappel 3,3 V. Ce montage bloque les émissions tant que le propriétaire de session ne l'autorise pas.

La protection antistatique annoncée sur le module ne suffit pas à revendiquer une qualification automobile complète aux transitoires. Le module n'est pas isolé galvaniquement. Le TX gate ne remplace pas la protection des lignes. Le raccordement au véhicule reste interdit jusqu'à revue électrique complète.

Les anciennes propositions de carte porteuse, matrice DLC multi-protocoles, trois contrôleurs CAN FD, SWCAN, J1850, DoIP et PCBA sont des archives d'étude, pas des exigences du MVP.
