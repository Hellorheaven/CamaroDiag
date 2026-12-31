# Matrice de compatibilité des connexions — 2.1.2

État documentaire établi par revue statique des sources de la branche `chore/unified-ci`. Cette matrice décrit les chemins présents dans le code ; elle ne constitue ni une recette matérielle ni une certification de compatibilité.

## Intention produit et compatibilité logicielle tierce

CamaroDiagConnector a, depuis sa conception, vocation à être une VCI universelle mult protocole utilisable par CamaroDiag **et par les logiciels de diagnostic tiers**. Ce n'est pas une nouvelle extension de périmètre. La compatibilité hôte doit reposer sur les interfaces standard adaptées aux logiciels :

- Windows : Pass-Thru SAE J2534 (API DLL 32/64 bits) et, pour les logiciels ELM, une interface de commandes ELM327/STN.
- Linux : SocketCAN et interfaces natives documentées ; pas de J2534 Linux présumé sans backend réellement implémenté.
- Android : USB Host et transports sans fil réellement supportés, avec protocole ELM327/STN pour les applications tierces qui l'attendent.

La formule « n'importe quel logiciel » exprime l'objectif d'interopérabilité large, mais ne permet pas de promettre la compatibilité avec des logiciels verrouillés sur un pilote propriétaire, une authentification fournisseur ou une extension privée. La compatibilité doit être déclarée par interface/API, plateforme, protocole et fonctions réellement disponibles. Le prototype actuel ne répond pas encore à cette cible.

## Légende

- **Implémenté (logiciel)** : le chemin applicatif est présent dans les sources.
- **Conditionnel** : dépend d'un pilote, d'un matériel, d'une permission ou d'une configuration externe précise.
- **Découverte uniquement** : identification/capacités de l'interface sans transport de diagnostic ECU.
- **Partiel** : sous-ensemble fonctionnel identifié ; ne pas extrapoler à l'ensemble du pont Windows.
- **Non établi** : aucune preuve suffisante dans les sources examinées ; ce statut ne signifie pas incompatible.

## Matrice par composant

| Chemin | CamaroDiag Android | CamaroDiagConnector | Pont Windows | Pont Linux |
|---|---|---|---|---|
| Bluetooth classique ELM/STN | Implémenté, conditionnel au périphérique/profil | Non établi comme transport firmware | Non établi comme backend du pont | Non établi |
| BLE OBDLink | Implémenté pour le service/caractéristiques OBDLink spécifiques ; pas BLE générique | Non établi | Non établi | Non établi |
| USB série ELM/STN direct | Implémenté, permission USB Android et pilote série requis | Sans objet pour ELM ; le firmware Connector utilise un protocole distinct | Non établi | USB série générique non assimilé à ELM sans backend/admission démontrés |
| Wi-Fi ELM | Implémenté via TCP, conditionnel à l'adresse/port de l'adaptateur | Non établi | Non établi | Non établi |
| USB direct CamaroDiagConnector | Découverte ASCII et CD/1 PING/CAPS/STATUS uniquement ; aucune capacité ECU accordée | Écart majeur à corriger : firmware actuellement limité à PING/CAPS/STATUS ; pleine capacité ECU requise par le produit mais non implémentée à ce stade | Non applicable au firmware prototype | Non établi comme backend Connector |
| J2534 | Via le transport réseau du pont Windows, pas pilote J2534 natif Android | Non établi | Implémenté avec DLL et pilotes Windows installés ; autodétection logicielle limitée aux profils HS-CAN admis | Non établi ; ne pas réutiliser les DLL Windows |
| SocketCAN CAN classique | Pas de backend SocketCAN Android | Non établi | Non applicable au backend Windows J2534 | Implémenté dans le pont natif C++20 pour des campagnes et outils définis ; matériel/interface Linux requis |
| CAN-FD | Non établi pour les chemins directs examinés | Capacités firmware désactivées | Dépend d'extensions et du pilote J2534 ; prise en charge globale non établie | Non établie comme chemin de diagnostic générique ; ne pas inférer depuis SocketCAN classique |
| DoIP | Chemins Android existants à examiner séparément par opération | Non établi | Des fonctions DoIP existent dans le code Windows, sous réserve de leurs propres conditions | Moteur natif DoIP présent dans le code Linux ; parité complète des parcours UI/bridge non établie |
| Téléphone Android ↔ pont Linux | Non établi comme protocole de pont complet compatible avec le client J2534 Android | Non établi | Le serveur TLS Windows est un chemin distinct | Le serveur/pairing compatible avec le contrat Android du pont Windows n'est pas établi par les sources examinées |

## Contrats et limites constatés

### Android — transports directs

Les sources Android distinguent le Bluetooth SPP, l'USB série, le Wi-Fi TCP et le BLE OBDLink. Le chemin BLE est spécifique au service OBDLink (UUID de service/caractéristiques), et ne doit pas être présenté comme BLE OBD universel. Le parcours USB du Connector est isolé du transport ELM : les labels USB ne suffisent pas à transformer le prototype en adaptateur de diagnostic.

### CamaroDiagConnector

Le firmware actuel est un prototype qui ne fournit que PING, CAPS et STATUS ; main.cpp répond explicitement disabled pour HS-CAN, SW-CAN, EEPROM, flash et J2534, et les clients Android refusent d'accorder l'accès véhicule (vehicleAccessAllowed=false). Ce comportement existant n'est pas une exigence produit ni une décision demandée par l'utilisateur : c'est un écart de développement à supprimer en implémentant les capacités complètes du Connector. Le CRC CD/1 ne constitue pas une authentification. La cible produit est un Connector pleinement capable sur les fonctions prévues, avec détection des vraies capacités matérielles et gestion des sessions ; pas un périphérique bridé en permanence à la découverte. Les protections de sécurité et le consentement avant écriture restent applicables, mais ne doivent pas être transformés en désactivation générale des capacités.

### Pont Windows

Le pont charge les DLL J2534 du fournisseur installées sur Windows. L'autodétection raccordée à Android est limitée aux profils HS-CAN 11/29 bits et aux paires OBD physiques explicitement fournies ; elle requiert une réponse positive complète et corrélée à la lecture PID 00. SW-CAN reste manuel. Une réponse PID 00 confirme le profil de communication, pas l'identité ECU.

### Pont Linux

Le dépôt contient un moteur natif C++20, une CLI, une interface Qt optionnelle et des scripts de paquetage Debian. Le README qualifie explicitement la livraison comme un pont SAE J1979 partiel et distingue les schémas de preuve Linux des projections historiques. Les parcours SocketCAN et DoIP existent dans des périmètres précis ; ils ne démontrent pas à eux seuls la parité avec le serveur TLS/J2534 Windows, ni une compatibilité J2534 Linux. Les paquets ARM/x64 et la GUI doivent être vérifiés au jalon de validation autorisé ; aucune construction n'a été exécutée dans cette reprise.

## Décisions de cohérence

1. Ne jamais présenter l'ouverture d'une interface ou l'acceptation d'un pilote comme une réponse ECU.
2. Conserver séparément les preuves interface, pilote, ouverture, protocole, réponse ECU corrélée et identité ECU.
3. Ne pas confondre l'état actuel du prototype avec la cible produit : implémenter le transport ECU et les capacités complètes du Connector, sans simplement remplacer les chaînes disabled par enabled avant que les chemins matériels et logiciels existent.
4. Ne pas déclarer J2534 Linux à partir de la présence de J2534 Windows ; un backend fournisseur Linux documenté serait nécessaire.
5. Ne pas déclarer le pont Linux interchangeable avec le pont Windows tant que le contrat TLS, l'appairage, les commandes, les sessions, l'annulation et les métadonnées n'ont pas été raccordés et comparés.
6. Maintenir les chemins Android directs indépendants des ponts ; le pont ne doit pas devenir un prérequis artificiel.

## Reliquats 2.1.2 identifiés

- Raccorder et documenter un contrat de session commun pour les chemins réellement partagés, sans effacer les différences de backend.
- Étudier le protocole Android ↔ Linux et le partage du contrat de pont Windows avant toute extraction architecturale.
- Déterminer les parcours Android DoIP/UDS et leurs métadonnées réelles, séparément des transports ELM.
- Poursuivre la persistance session-scoped de la preuve J2534 là où le modèle d'historique garantit transport et epoch.
- Priorité Connector 2.1.2 : remplacer le prototype PING/CAPS/STATUS par le chemin complet prévu (transport matériel RX/TX, CAN et fonctions de diagnostic/programmation prévues), avec capacités réelles et contrats de session ; ne pas accepter le bridage actuel comme état final.

Aucun test, build, compilation, CI, essai matériel ou ECU n'est revendiqué par ce document.
