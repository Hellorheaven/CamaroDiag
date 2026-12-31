# CamaroDiag Host Link — protocole hôte CH/1

Statut : spécification de protocole proposée pour revue, non intégrée au runtime. CH/1 est distinct du protocole de découverte USB CD/1 et du protocole de preuve J1979 CJ/1. Il ne donne aucune autorité directe sur les sorties automobiles.

## 1. Périmètre

CH/1 transporte les échanges entre un client hôte (SBC Linux, et ultérieurement un client direct si ce transport est retenu) et le courtier ESP32-S3. La SBC est facultative. Le STM32 et les interverrouillages matériels restent propriétaires de l'état électrique.

CH/1 fournit :
- négociation de version et capacités ;
- admission explicite d'une session maître unique ;
- corrélation des requêtes/réponses ;
- heartbeat et expiration de bail ;
- fermeture, défaut et état de récupération.

CH/1 ne fournit pas :
- authentification cryptographique par le seul CRC ;
- commande GPIO générique, alimentation ECU, SAFE_PERMIT, VPROG ou activation directe de transceiver ;
- garantie qu'une requête véhicule a été exécutée parce qu'une trame a été acquittée ;
- reprise automatique après déconnexion.

Aucune session ne doit être ouverte tant que la preuve d'authentification requise par la politique d'interface n'est pas obtenue par un mécanisme cryptographique approuvé et lié à la session. Le protocole ne définit pas ici un nouveau mécanisme de gestion de secrets.

## 2. Encapsulation de trame

Toutes les valeurs multi-octets sont little-endian. Une trame est :

| Offset | Taille | Champ | Règle |
|---:|---:|---|---|
| 0 | 2 | Magic | ASCII `C`, `H` |
| 2 | 1 | Version | `0x01` |
| 3 | 1 | Type | Type de message défini en section 4 |
| 4 | 1 | Flags | Doit être zéro en CH/1 |
| 5 | 1 | Reserved | Doit être zéro |
| 6 | 4 | Session ID | Zéro avant admission ; non-zéro après admission |
| 10 | 2 | Sequence | Compteur indépendant dans chaque direction |
| 12 | 2 | Payload length | Taille exacte, maximum 256 octets |
| 14 | N | Payload | Selon le type |
| 14+N | 4 | CRC32 | CRC-32/ISO-HDLC, little-endian, calculé sur l'en-tête et le payload |

Longueur totale : 18 à 274 octets. Les trames plus longues, plus courtes, inconnues ou incohérentes sont rejetées. Aucun balayage du flux à la recherche d'un magic interne après erreur : le transport est fermé et la session invalidée.

Le CRC est celui déjà implémenté dans `binary_frame.h` (polynôme réfléchi 0xEDB88320, init/xorout 0xFFFFFFFF). Il détecte la corruption accidentelle ; il ne protège pas contre un attaquant actif et ne remplace ni MAC ni signature.

Les transports flux (UART/USB CDC) doivent traiter les octets partiels et plusieurs trames consécutives. Le parseur doit être borné en mémoire et en temps. Une longueur invalide, un CRC incorrect, un flag réservé non nul ou une séquence inattendue ferme le transport courant ; pas de downgrade vers CD/1.

## 3. Identifiants et séquences

- Session ID = 0 pour HELLO, HELLO_ACK, GET_CAPABILITIES, CAPABILITIES et les échanges d'authentification pré-session.
- Après admission, l'ESP32-S3 attribue un Session ID non nul, volatil, propre au démarrage et non réutilisé pendant ce démarrage.
- Session ID est un identifiant de corrélation, pas un secret ni un jeton d'autorisation.
- Chaque direction possède son compteur de séquence. La première trame d'une session utilise la séquence 0 ; chaque trame acceptée suivante incrémente de 1.
- La séquence ne reboucle pas : avant saturation 16 bits, la session doit être fermée et réouverte.
- Une trame d'une session antérieure, une réponse retardée ou une séquence dupliquée est rejetée.
- Les messages de contrôle pré-session utilisent aussi une séquence stricte ; une nouvelle négociation repart à zéro uniquement après fermeture/réinitialisation du transport.

## 4. Types de messages CH/1

| Type | Nom | Session ID | Sens | Usage |
|---:|---|---|---|---|
| 0x01 | HELLO | 0 | Client → ESP32 | Versions min/max, type d'hôte et identifiant d'adaptateur |
| 0x02 | HELLO_ACK | 0 | ESP32 → Client | Version sélectionnée, version firmware et état de disponibilité |
| 0x03 | GET_CAPABILITIES | 0 | Client → ESP32 | Demande de capacités |
| 0x04 | CAPABILITIES | 0 | ESP32 → Client | Capacités réellement compilées et autorisées |
| 0x05 | AUTH_CHALLENGE | 0 | ESP32 → Client | Réservé au mécanisme d'authentification approuvé |
| 0x06 | AUTH_RESPONSE | 0 | Client → ESP32 | Réponse d'authentification liée au challenge |
| 0x07 | AUTH_RESULT | 0 | ESP32 → Client | Résultat d'authentification ; aucune permission véhicule implicite |
| 0x10 | OPEN_SESSION | 0 | Client → ESP32 | Demande de session maître après authentification |
| 0x11 | SESSION_GRANTED | non-zéro | ESP32 → Client | Session attribuée et bail négocié |
| 0x12 | SESSION_DENIED | 0 | ESP32 → Client | Refus avec code de motif |
| 0x13 | HEARTBEAT | non-zéro | Client → ESP32 | Renouvellement du bail |
| 0x14 | HEARTBEAT_ACK | non-zéro | ESP32 → Client | Bail restant / statut |
| 0x20 | REQUEST | non-zéro | Client → ESP32 | Requête de diagnostic typée, soumise à politique |
| 0x21 | RESPONSE | non-zéro | ESP32 → Client | Résultat corrélé à la requête |
| 0x22 | CANCEL | non-zéro | Client → ESP32 | Annulation si la requête n'a pas franchi le point de non-retour |
| 0x30 | CLOSE_SESSION | non-zéro | Client → ESP32 | Demande de fermeture |
| 0x31 | SAFE_STOPPED | non-zéro | ESP32 → Client | Confirmation de fermeture après retour d'état du propriétaire matériel |
| 0x40 | FAULT | 0 ou non-zéro | Bidirectionnel | Défaut fatal, fermeture de session |
| 0x41 | RECOVERY_STATUS | 0 | ESP32 → Client | État de récupération ; aucune remise à zéro distante |
| 0x50–0x7F | Reserved | — | — | Réservé, rejeté en CH/1 |
| 0x80–0xFF | Extension | — | — | Non pris en charge en CH/1 ; rejeté |

Les formats de payload des messages AUTH restent à raccorder au mécanisme d'authentification réellement retenu. Il est interdit de remplacer cette authentification par le Session ID, le CRC ou l'identifiant d'adaptateur.

## 5. Séquence de vie

1. Transport connecté, session fermée : HELLO / HELLO_ACK.
2. GET_CAPABILITIES / CAPABILITIES : le serveur annonce uniquement les fonctions réellement disponibles.
3. Si la politique l'exige, authentification challenge-response approuvée. Échec, expiration ou répétition invalide : fermeture.
4. OPEN_SESSION : le client demande le rôle maître. L'ESP32 vérifie l'absence de propriétaire, la politique, le profil exact, la stabilité électrique et l'état de récupération.
5. SESSION_GRANTED attribue un Session ID et un bail. Toute autre demande de session est refusée BUSY.
6. HEARTBEAT renouvelle le bail avec une séquence valide. Le client ne peut pas augmenter lui-même le bail.
7. REQUEST contient une opération typée, un Request ID applicatif et un payload borné. Chaque opération repasse par la politique d'admission et le contrôleur matériel ; l'acquisition de session n'est pas une permission de transmettre.
8. CLOSE_SESSION déclenche la fermeture et la demande d'arrêt au propriétaire matériel. SAFE_STOPPED n'est émis qu'après confirmation indépendante de l'état sûr.
9. Perte de transport, expiration du bail, défaut de séquence, défaut du contrôleur ou arrêt non confirmé : session invalidée et état verrouillé. Nouvelle admission uniquement après constat d'un état sûr par la logique propriétaire.

## 6. Sémantique du bail et du heartbeat

Le bail est fixé par le firmware, pas choisi librement par le client. Le serveur annonce sa durée dans SESSION_GRANTED ; le client doit envoyer des heartbeats assez fréquemment pour respecter cette échéance. Le serveur utilise un compteur monotone local et une soustraction non signée compatible avec le débordement du compteur.

Les valeurs numériques du bail, de l'intervalle heartbeat, du timeout de trame et du seuil de défaut ne sont pas figées dans cette proposition : elles doivent être déterminées à partir des débits UART, de la taille des files, de la latence maximale du runtime Linux et de la stratégie de perte de liaison. Ne pas implémenter de valeurs arbitraires.

Un heartbeat perdu ne provoque jamais une reprise automatique. L'expiration invalide la session et déclenche la demande d'arrêt au propriétaire matériel. Si l'arrêt n'est pas confirmé, le système reste verrouillé.

## 7. Format des opérations REQUEST

Le payload REQUEST commence par :
- Request ID : uint16 little-endian, non nul et unique dans la session ;
- Service ID : uint8 ;
- Operation ID : uint8 ;
- Payload applicatif : 0 à 252 octets.

Le service/operation est une liste blanche versionnée. Aucun opcode générique d'écriture de GPIO, de registre matériel, d'alimentation, de gate ou de bus brut n'est défini. Les services de lecture ne sont disponibles qu'après qualification de la cible et admission par la politique existante. Toute mutation future nécessite une transaction distincte, une autorisation explicite et un journal durable.

La réponse commence par le Request ID uint16, un code de résultat uint8 et un payload de résultat borné. Une réponse « accepted » signifie seulement que la requête a été acceptée par la couche correspondante ; elle ne doit pas être présentée comme une exécution confirmée.

CANCEL ne peut garantir l'arrêt d'une opération déjà transmise à un contrôleur ou un bus. La réponse doit distinguer annulée avant soumission, résultat en cours, terminé, ou résultat inconnu.

## 8. Codes de refus et défaut

Codes minimaux proposés : UNSUPPORTED_VERSION, MALFORMED_FRAME, CRC_ERROR, SEQUENCE_ERROR, BUSY, AUTH_REQUIRED, AUTH_FAILED, ADAPTER_UNKNOWN, PROFILE_MISMATCH, ELECTRICAL_UNSTABLE, RECOVERY_REQUIRED, LEASE_EXPIRED, CONTROLLER_UNAVAILABLE, SAFE_STOP_UNCONFIRMED, REQUEST_UNKNOWN, REQUEST_ALREADY_FINAL.

Un code d'erreur ne doit pas révéler de secret, clé, nonce ou preuve d'authentification. Après un défaut fatal de trame ou de session, ne pas reprendre sur la même session.

## 9. GPIO et transport UART — décision différée

Aucun GPIO UART ESP32-S3 n'est assigné par cette spécification. Le profil de carte actuel utilise déjà GPIO4 (TWAI TX), GPIO5 (TWAI RX) et GPIO6 (TX gate). Les broches USB natives GPIO19/20 doivent rester réservées si le USB natif est utilisé. Toute sélection de broches UART doit être faite après examen du schéma exact de la carte ESP32-S3, du module N16R8, des fonctions de boot/strapping, des périphériques embarqués et des autres fonctions déjà affectées.

Le connecteur SBC standard transporte HOST_TX, HOST_RX, HOST_RTS et HOST_CTS en logique 3,3 V, mais la connexion physique à l'ESP32-S3 doit inclure l'analyse des niveaux, états de reset, résistances de rappel, protection ESD et absence de back-powering. Le contrôle RTS/CTS régule uniquement le transport hôte ; il ne commande jamais l'autorisation d'émission automobile.

Le runtime ESP32-S3 ne doit pas intégrer CH/1 au `main.cpp` de découverte tant que le transport, le profil de broches, l'authentification, les temporisations et la fermeture sûre ne sont pas implémentés et revus.

## 10. Compatibilité et évolution

- CD/1 reste le protocole de découverte USB existant, non authentifié et sans accès cible.
- CJ/1 reste le protocole de preuve J1979 distinct.
- CH/1 ne doit pas être interprété comme une extension de CD/1.
- Une version majeure incompatible reçoit un refus explicite ; aucun fallback silencieux.
- Les capacités annoncées sont issues du build et de la configuration réelle, pas d'une liste théorique.
- Les champs réservés doivent rester à zéro en version 1.

## 11. État de réalisation

Cette spécification définit un contrat de trame et de session proposé. Elle ne constitue pas une implémentation : aucun parseur CH/1, runtime UART SBC, authentification hôte, service Linux, connexion STM32 ou GPIO n'est ajouté par ce document. Aucun transport automobile n'est activé.
