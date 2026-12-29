# CamaroDiagConnector — stratégie d'assemblage DIY sans fabricant

**Décision prioritaire :** montage utilisateur sous 70 €, sans sous-traitance ni soudure CMS.

- Acheter l'ESP32-S3-DevKitC-1 avec headers déjà soudés.
- Acheter le module transceiver SN65HVD230 avec headers et bornier déjà installés.
- Acheter un connecteur J1962 mâle à câbler.
- Utiliser des fils courts, gaine, connecteurs enfichables et un petit boîtier.
- L'utilisateur réalise les connexions enfichables, le montage mécanique et les soudures THT du connecteur J1962.
- Aucune soudure CMS, aucun PCB personnalisé, aucun fabricant, aucun assembleur PCBA.
- Le budget matériel complet, livraison comprise, doit rester sous 70 €.
- Aucun achat n'est passé sans accord explicite.

Le module SN65HVD230 est un transceiver CAN 3,3 V ; il ne remplace pas le contrôleur CAN intégré TWAI de l'ESP32-S3. La protection antistatique annoncée ne suffit pas à revendiquer une qualification automobile complète. La connexion au véhicule reste interdite jusqu'à revue des protections et du câblage.

Les anciennes propositions de carte porteuse, matrice DLC, plusieurs contrôleurs et PCBA sont des archives d'étude, pas des exigences du MVP.
