# CamaroDiag OBD Simulator — 0.1 (prototype de laboratoire)

Outil indépendant C++17 / Qt Widgets, hors transport véhicule. Il ne contient aucun accès J2534, SocketCAN, Bluetooth ou port série physique et ne peut transmettre à un ECU. Une seule connexion TCP à la fois sur le réseau de laboratoire. L'application affiche les IPv4 locales et écoute sur 35000, après choix explicite d'un fichier JSONL. Les octets RX et les réponses prévues pour la file TCP sont enregistrés avec horodatage UTC, numéro de séquence et profil, y compris les commandes inconnues. `TX_QUEUED_INTENT` ne prouve pas une réception côté client. Le journal est créé exclusivement dans un nouveau fichier, plafonné à 64 Mio ; une erreur de journalisation arrête le banc. Limiter le pare-feu au réseau privé de banc ; ne pas exposer sur Internet. Le journal est local, sans télémétrie ; ne pas y placer d'identité réelle, secrets ou données propriétaires.

## Compilation / Build

Prérequis : CMake 3.16+, compilateur C++17, Qt 5.15 ou Qt 6 (Core, Network, Widgets).
```sh
cmake -S tools/obd-simulator -B build-simulator -DCMAKE_BUILD_TYPE=Release
cmake --build build-simulator --config Release
```
Windows : utiliser un kit Qt compatible avec MSVC ou MinGW et renseigner CMAKE_PREFIX_PATH vers le kit si nécessaire. Déployer les bibliothèques Qt avec l'outil officiel windeployqt correspondant. Linux : Qt de développement installé ; lancer build-simulator/CamaroDiagSimulator. Windows multi-config : build-simulator/Release/CamaroDiagSimulator.exe. Interface FR par défaut, --en pour EN.

Core tests without Qt:
```sh
cmake -S tools/obd-simulator -B build-simulator-core -DSIMULATOR_GUI=OFF
cmake --build build-simulator-core --config Debug
ctest --test-dir build-simulator-core -C Debug --output-on-failure
```

## Téléphone / Phone

1. PC et téléphone sur le même réseau Wi-Fi privé, sans isolation des clients.
2. Choisir le journal JSONL, sélectionner un profil fictif et démarrer. Ne jamais connecter un véhicule.
3. Car Scanner : Adaptateur ELM327 > Wi-Fi ; IP affichée par le simulateur, port 35000 ; profil générique OBD-II/EOBD. EOBD-Facile : interface ELM327 Wi-Fi, si l'application permet de définir l'IP du PC et le port.
4. Effectuer un diagnostic sur le banc. Arrêter le simulateur et consulter le journal. Aucune action TID réelle n'est simulée comme réussie.

## Couverture / Coverage

CAN classique 11 bits 500 kbit/s synthétique (ELM profile 6), ECM fictif unique 7E8. Sous-ensemble AT, lectures Mode 01, inventaires 06/08/09, DTC vides, VIN/CALID/CVN inventés. Réglages régime, température et vitesse. Le profil diesel de recherche annonce intentionnellement TID 01/02/03 dans un bitmap synthétique ; chaque commande active reçoit NO DATA, son contenu est journalisé sans interprétation. L'annonce synthétique ne constitue ni une preuve de conformité ni une preuve d'applicabilité réelle. Les commandes de programmation et modes de transport bruts sont refusés ou sans réponse ; aucune écriture ni modification d'état antipollution. Ce n'est pas un simulateur complet ELM327 ni un environnement J2534.

À venir / Not implemented: multi-ECU, profils dynamiques structurés, CLI serveur, COM virtuel, BLE, capture ASC/CSV, CAN29 et transports historiques, J2534/GMLAN/UDS, paquetage et qualification des applications tierces. L'éventuel programmateur LSX Calibration nécessite autorisation du fournisseur et identification de l'interface réelle ; ne pas contourner ses protections. Aucune commande d'écriture sur véhicule n'est autorisée. Aucune publication binaire ni changement des neuf assets du train de releases CamaroDiag.

## Android intégré — décision du 10/12/2026
Le propriétaire demande désormais le simulateur directement dans CamaroDiag (menu propriétaire > Simulateur OBD), sans APK séparée. Version de banc locale Kotlin, sans Qt/NDK ni dépendance physique, serveur 127.0.0.1:35000 uniquement. Profils fictifs essence/diesel, ELM327 CAN 11 bits et capture TSV hex horodatée en mémoire (512 événements/128 K caractères), copie explicite. Le serveur et le journal sont révoqués sur changement de compte/rôle réel ou destruction du ViewModel ; une seule connexion traitée. Aucun service exporté, aucune nouvelle permission. Sur le même appareil, choisir Wi-Fi et IP 127.0.0.1/port 35000 si le logiciel tiers autorise cette adresse. Tester en écran partagé si Android suspend CamaroDiag en arrière-plan ; pas encore de service de premier plan ni d'écoute LAN. Compatibilité Car Scanner/EOBD-Facile non testée. Les actions TID ne sont jamais validées par ce banc. Le prototype Qt reste indépendant, non bloquant. Aucun changement de release ni de CI.

### Service Android temporaire — clarification propriétaire
Le bouton Activer crée un ticket en mémoire, consommé une seule fois par un service de premier plan non exporté (specialUse Android 14+) avant ouverture du port. Aucun démarrage au boot, à la connexion, à l'ouverture de l'application ou après destruction du processus ; START_NOT_STICKY. Arrêt depuis l'écran ou la notification, retrait de la tâche, perte du rôle/compte, destruction du ViewModel, erreur ou plafond du journal. Le refus de notification Android 13+ n'interdit pas le service ; arrêt dans l'application ou le gestionnaire Android des applications actives. Pas d'APK supplémentaire, pas d'écoute LAN. Références : https://developer.android.com/develop/background-work/services/fgs/service-types ; https://developer.android.com/develop/ui/compose/notifications/notification-permission . La précédente mention « pas encore de service de premier plan » est historique. Tests écrits, non exécutés ; comportement Android réel et déclaration Play Console si distribution future à vérifier.

### Interopérabilité et capture Android v2
ELM327L DSB, p.34, https://www.elmelectronics.com/wp-content/uploads/2017/04/ELM327L_DSB.pdf#page=34 : le chiffre hexadécimal supplémentaire peut limiter le nombre de réponses. Android et Qt acceptent les suffixes 1–F pour les lectures connues à réponse mono-trame (dont l'inventaire 0800) ; aucune simulation de temporisation ou de troncature multi-trame, aucune routine active. Les commandes originales restent journalisées. Capture Android : jusqu'à 20 000 événements ou 4 Mio de caractères ASCII, identifiant de session fictif, compteur séquentiel, UTC et temps écoulé monotone en microsecondes. L'interface ne conserve que les 40 dernières lignes en aperçu, sans supprimer les événements du journal exportable. STATUS=LIMIT identifie l'arrêt par plafond ; TX_INTENT ne prouve pas une réception ni une communication réelle. Les captures en cours peuvent être incomplètes ; les octets non lus au moment d'une fermeture ne sont pas attestés. Copier est limité à 64 K caractères en attendant l'export fichier ; les captures restent en mémoire uniquement. Tests ajoutés, pas de CI déclenchée.

### Export fichier et annulation de démarrage
L'export TSV complet est disponible après arrêt, par le sélecteur système Android (CreateDocument). Aucun accès global au stockage, aucune copie automatique ou réseau. Le ticket local porte l'identité de la session et de la capture ; l'autorisation est revérifiée au retour du sélecteur et durant l'écriture. Une révocation ou erreur peut laisser un fichier vide/partiel à l'emplacement choisi ; l'UI n'annonce pas un succès. La nouvelle activation remplace la capture en mémoire. Les démarrages annulés conservent leur réservation jusqu'au traitement Android ; l'obligation de promotion au premier plan est séparée de l'admission du socket, qui reste interdite pour un ticket annulé, obsolète ou non autorisé. Aucun service permanent, aucun réveil automatique. Référence https://developer.android.com/develop/background-work/services/fgs/troubleshooting . Comportement sur appareil à qualifier, aucune CI exécutée.

### Profils dynamiques Android et second répondant fictif
Les réglages en direct modifient régime, température et vitesse ; un DTC fictif P0300 cohérent avec PID 01/MIL et Mode 03 peut être activé. Un second ECU fictif 7E9 (transmission) offre un sous-ensemble de lectures (0100,0101,010D,03,07,0A). Requêtes fonctionnelles 7DF et physiques 7E0/7E1, filtre 7E8/7E9, suffixes de nombre de réponses sur lectures mono-trame : ordre ECM puis TCM pour ce banc uniquement. Le modèle ne représente aucun calculateur réel. Capture schema 3 : état initial et modifications horodatés, sérialisation des événements de réglage avec les intentions de réponse. Les routines actives, effacement des DTC et programmation restent non exécutables. Réglages en mémoire, réinitialisés à chaque activation. Le prototype Qt n'a pas encore ces nouveaux réglages multi-ECU. Tests écrits, non exécutés.

### CAN classique 11/29 bits — sélection de protocole
Android et Qt : AT SP/TP 6,7,8,9 et variantes A6–A9, AT DP/DPN, AT SP0 (retour au défaut 6). ISO 15765-4 11/29 bits, 500/250 kbit/s annoncés, sans simulation du débit électrique, d'arbitrage ni de temporisation réelle. Changement de protocole réinitialise header/filtre du banc ; pas d'EEPROM, pas de recherche automatique réelle. En 29 bits : fonctionnel 18DB33F1, ECM fictif adresse 10, TCM fictif adresse 11 (Android uniquement), AT CP et AT SH à 6/8 chiffres, AT CRA exact à 8 chiffres. Sous-ensemble strict : pas de masques, bits hors plage rejetés, ni transport brut. Référence ELM327L DSA p.37 et 42, vérifiées visuellement : https://www.elmelectronics.com/wp-content/uploads/2016/07/ELM327L_Data_Sheet.pdf . Tests écrits, non exécutés. Aucune commande active, aucun accès véhicule.

### Protocoles historiques Android — premier sous-ensemble
Sélection ELM 1–5, modes PWM/VPW, ISO9141-2, KWP initialisation lente/rapide déclarées (pas de simulation physique ni de temporisation), réponses anonymes ou en-têtes trois octets et CRC J1850/checksum ISO. Requêtes fonctionnelles génériques uniquement ; deux sources fictives 10/11 si TCM actif. Lectures PID élémentaires, DTC 03/07 sur sept octets, VIN 5 fragments, CALID 4 fragments, CVN 1 fragment, inventaire 09 avec compteurs et inventaire 08 historique sur requête à sept octets. Pas de Mode 05/06 historique à ce stade ; aucun actionnement. Références ELM327L DSB p.27 https://www.elmelectronics.com/wp-content/uploads/2017/04/ELM327L_DSB.pdf#page=27 ; ISO15031-5:2006 annexe G p.178–179 https://share.qclt.com/%E6%B1%BD%E8%BD%A6%E8%AF%8A%E6%96%AD%E5%8D%8F%E8%AE%AE2/ISO-15031-5%5B1%5D.pdf#page=186 . Cohérence avec le décodeur ElmLegacyResponseFrames du dépôt. Tests écrits non exécutés. Qt historique à suivre.

### Parité PC/Android
Qt et moteur C++ : mêmes deux ECU fictifs, DTC P0300, PID 01/MIL cohérent, lecture dynamique, compte de réponses et profils ELM 1–9 avec structures historiques distinctes. Les événements JSONL incluent temps monotone et réglages initiaux/modifiés. Le modèle historique suit le sous-ensemble de lecture Android ; KWP accepte la convention d'en-tête C033F1 du client CamaroDiag et les variantes C0–C7, sans simuler réellement un quatrième octet de longueur ni une initialisation électrique. Pas de programmation ou action active. Tests ajoutés mais non exécutés.

### Lecture Mode 02/05/06 pour recette indépendante
Snapshot fictif Mode 02 frame 00 distinct des paramètres live (PID 02 DTC P0300/absent, inventaire et PID 05/0C/0D si DTC présent). Mode 05 historique essence : PID 13 et capteur 01, inventaire des TID 01/05 et résultats issus de cas de test du dépôt ; aucune valeur n'est une mesure réelle. Mode 06 historique : un TID constructeur de fixture et limite brute, aucun sens constructeur inventé ; CAN essence : MID 01 avec enregistrement synthétique de dix octets à segmenter. Mode 05 non disponible sur CAN. Les deux moteurs Android/C++ partagent ces scénarios. Tests ajoutés, non exécutés. Recherche TID 03 : manuel Au Rev C p.15, tableau 2-6 https://www.auelectronics.com/downloads/usermanual_simobd2can.pdf#page=15 confirme identifiant et libellé, mais ne livre pas le contrat d'octets. Rien ne justifie d'activer une routine réelle ; #124 non bloquant.

### Récapitulatif de recherche Mode 08 (Android)
Compteurs des préfixes littéraux 08 00/01/02/03 et autres, commandes vides distinctes, intentions de réponse NO DATA / ?. Pas d'interprétation des suffixes, des paramètres ou des RID UDS, pas de déduction de support ni de succès. Le récapitulatif est affiché et exporté dans OBSERVED_SUMMARY ; le journal brut reste la preuve de ce qui a été reçu. Les compteurs RX ne sont incrémentés que pour les lignes journalisées ; TX pour les intentions journalisées. Le profil de recherche reste entièrement fictif. Tests écrits, non exécutés.

### Android — accès depuis un deuxième téléphone ou PC
Trois modes exclusifs par activation : même téléphone 127.0.0.1:35000 (défaut), Wi-Fi TCP sur une IPv4 privée de la liaison Wi-Fi sélectionnée (port 35000, clients du même sous-réseau), Bluetooth Classic RFCOMM sécurisé avec UUID SPP 00001101-0000-1000-8000-00805F9B34FB et appareil appairé. Aucun bind wildcard, pas de connexion sur réseau mobile/VPN, pas de BLE, pas de point d'accès Android garanti. Wi-Fi TCP sans authentification ni chiffrement : réseau privé de confiance seulement, aucune redirection de port. Bluetooth : appairage dans paramètres système, autorisation BLUETOOTH_CONNECT sur Android 12+, pas de renommage ou publicité permanente. Un client à la fois. Choisir le mode dans le menu propriétaire, activer explicitement et sélectionner l'adresse affichée ou le téléphone appairé dans le logiciel client. Le service reste START_NOT_STICKY ; perte du Wi-Fi/adresse ou Bluetooth arrête la session, capture conservée ; perte du droit propriétaire purge la capture. Schema TSV 4 avec TRANSPORT ; pas d'IP/MAC ajoutée aux journaux. Les adresses de connexion affichées ne sont pas une preuve de compatibilité avec un logiciel tiers. Références Android : https://developer.android.com/develop/connectivity/bluetooth/connect-bluetooth-devices ; https://developer.android.com/privacy-and-security/local-network-permission (target 36 actuel, surveiller passage 37). Compatibilité Bluetooth PC/Android, réseau local et révocation à qualifier sur appareils réels. Pas de service permanent.

Tests unitaires ajoutés : limites RFC1918, sous-réseau /23 et /24, rejet des adresses publiques et hors réseau, fermeture d'un faux accept Bluetooth bloquant, isolation des sessions, export du mode sélectionné et refus de réactivation après perte du transport. Aucun test matériel ni compilation Android exécuté. L'écoute effective n'est affichée qu'après ouverture du transport.

### Sélecteurs indépendants Android — interface, bus, liaison
Catalogue initial de 31 profils : ELM327/STN, VCI générique, J2534, D-PDU API, RP1210, SocketCAN, SLCAN, PCAN, Kvaser, Vector, gs_usb, KKL, DoIP, profils constructeur GM/VAG/BMW/Ford/PSA/Renault/JLR/Toyota/Honda/Nissan/Mitsubishi/Mercedes et CamaroDiag Connecteur/custom. Les noms commerciaux sont des cibles de compatibilité, pas des identités matérielles ni des droits d'accès OEM. Seul ELM327 a un moteur actuellement ; tous les autres profils sont sélectionnables mais non activables, sans fallback ELM. Standards professionnels distincts : https://automotive.softing.com/standards/programming-interfaces.html ; https://www.iso.org/obp/ui?_escaped_fragment_=iso%3Astd%3Aiso%3A22900%3A-2%3Aed-3%3Av1%3Aen . J2534/D-PDU/RP1210 nécessitent une API/pilote hôte indépendant et transport défini. Bus AUTO ou ELM fixe 1–9 (J1850/K-Line/CAN classique) ; le choix fixe refuse AT SP/TP incompatibles, y compris après reset. SW-CAN, MS-CAN, CAN tolérant aux pannes, CAN FD, LIN, ALDL, J1708, DoIP, SCI, FlexRay, MOST sont des entrées futures, pas des moteurs. Aucun changement de service temporaire ou d'accès véhicule. TSV schema 5 INTERFACE/BUS/TRANSPORT. Tests écrits, non exécutés.


### Durcissement de la liaison PC et parité des bus ELM

Le prototype PC ne réalise plus de bind IPv4 global : il propose 127.0.0.1 par défaut, ou une adresse IPv4 RFC1918 sélectionnée explicitement avec son préfixe. Seuls les clients loopback ou les pairs RFC1918 du sous-réseau choisi sont admis, selon le mode. Le watchdog ferme le banc si cette adresse et son préfixe disparaissent. Les interfaces privées peuvent inclure des interfaces virtuelles : choisir exclusivement le réseau de laboratoire ; le TCP reste sans chiffrement ni authentification. Actualiser les adresses avant activation si le réseau change. Aucune exposition publique, aucune connexion véhicule. Le choix du bus AUTO ou fixe 1–9 est maintenant disponible sur PC comme Android ; le moteur refuse une sélection AT SP/TP incompatible, même après reset ou nouvelle connexion. JSONL contient interface=ELM327 et bus_profile (0=AUTO, 1–9=fixe). Les autres interfaces restent des cibles non implémentées.

### Android — capture des écritures locales, schéma TSV 6

TX_INTENT conserve les octets prévus ; TX_STREAM_WRITTEN confirme seulement que write/flush sont revenus sans exception, TX_STREAM_ERROR signale une IOException sans présumer du nombre d'octets écrits. Aucun de ces événements ne constitue un ACK du client ou une réponse de véhicule. La déconnexion et les octets d'une commande incomplète sont journalisés dans un finally tant que la génération reste autorisée et sous les plafonds. Une fermeture explicite, une révocation ou un plafond peuvent interrompre les événements de fin ; ne pas reconstituer des octets absents. Tests de socket local et de faux transport en échec ajoutés.

### Identification CAN des deux ECU fictifs

Les deux moteurs ELM annoncent et répondent au Mode 09 InfoType 0A (nom ECU synthétique ECM1-SIMULATED ECM et, si activé, TCM1-SIMULATED TCM). Le format respecte le décodeur de référence du dépôt ObdJ1979Mode09Data : compteur 01, 4 caractères, tiret, 15 octets de description complétés par zéro. Le second répondant possède son propre bitmap 0900. En-têtes et filtrage CAN11/29, débit simulé 250/500, segmentation des 23 octets ; aucun nom réel ni identité OEM revendiqués. Les transports historiques conservent leur inventaire précédent et n'annoncent pas 0A. Aucune commande active et aucune prise en charge J2534/VCI déduite. Tests de régression ajoutés aux deux moteurs, pas de campagne CI intermédiaire ni de qualification sur appareil.


### Mode 09 — compteurs de performance et identification historique

Les deux moteurs ELM fournissent des compteurs entièrement fictifs : InfoType 08 essence (16 mots non signés), InfoType 0B diesel (18 mots), avec dénominateur général 40000, cycles 120, une paire 12/6 et une paire 1/0. Ces valeurs sont des fixtures, jamais des mesures d'un véhicule ou des preuves de conformité. Le bitmap 0900 suit le profil choisi ; l'autre type retourne NO DATA. CAN : PDU segmenté avec compteur de mots ; J1850/ISO9141/KWP : 8 ou 9 fragments numérotés et compteur 0907. Les transports historiques annoncent également 0909/090A (5 fragments de nom ECU). Les tests Android utilisent le décodeur réel ObdJ1979ExtendedVehicleInfo ; les tests C++ vérifient les octets et les séquences attendus.

### Parité ELM et capture

AT CRA accepte X comme joker d'un chiffre hexadécimal sur les adresses de réception CAN 11/29 bits. AT AR restaure le filtrage automatique, et AT CS fournit les compteurs d'erreurs CAN synthétiques nuls (pas de mesure physique). Voir ELM327L DSB, p.17 : https://www.elmelectronics.com/wp-content/uploads/2017/04/ELM327L_DSB.pdf#page=17 . Les filtres n'autorisent aucune nouvelle destination ni commande véhicule. Une commande de plus de 512 octets ferme la connexion cliente ; Android conserve les 513 premiers octets une seule fois dans RX_OVERSIZE_PREFIX, PC conserve les octets reçus dans RX_TCP et signale la limite par un événement. Sur PC, SOCKET_WRITE_QUEUED signale uniquement l'acceptation locale dans la file Qt, sans preuve de réception. Le LF n'est ignoré qu'entre deux commandes. Aucune campagne CI ni recette physique exécutée dans ce lot.


### Défauts de communication sélectionnables — Android / PC

Le sélecteur en direct propose NONE, NO_DATA, BUS_ERROR, UNABLE_TO_CONNECT et STOPPED. Les quatre défauts remplacent le texte de réponse aux requêtes de diagnostic valides, y compris les répétitions vides et les requêtes actives déjà non prises en charge ; ils ne changent ni les valeurs du véhicule fictif ni la configuration AT/ST. Le retour à NONE restaure les réponses précédentes sans nouvelle activation. Il ne s'agit pas d'une temporisation, d'une perte physique de bus, d'une fermeture du socket ou d'une simulation réussie de routine. Les changements et paramètres initiaux portent FAULT dans FIXTURE_CHANGE/FIXTURE_INITIAL ; le compteur Android des intentions de réponses non traitées inclut les erreurs injectées. Le champ FAULT est additif dans le TSV 6 et les événements JSONL. Les tests couvrent les 9 bus x 4 défauts sur les deux moteurs, ainsi qu'une transition sur un socket local Android.

### STN / OBDLink — sous-ensemble explicite

La sélection STN active un moteur distinct par configuration du moteur ELM existant, sur les trois liaisons Android ou TCP PC. Les commandes ST restent refusées dans le profil ELM327. Référence officielle : OBDLink Family Reference and Programming Manual, révision E, janvier 2025, pp. 31, 33–34 : https://www.scantool.net/scantool/downloads/678/obdlink_frpm_e.pdf .

| STP | ELM | Bus logique |
|---|---|---|
| 11 | 1 | J1850 PWM |
| 12 | 2 | J1850 VPW |
| 22 | 3 | ISO 9141-2 |
| 24 | 4 | KWP slow init |
| 25 | 5 | KWP fast init |
| 33 | 6 | ISO 15765 CAN11 500 |
| 34 | 7 | ISO 15765 CAN29 500 |
| 35 | 8 | ISO 15765 CAN11 250 |
| 36 | 9 | ISO 15765 CAN29 250 |

STP choisit un préréglage autorisé par le bus fixe ou AUTO ; STPR et STPBRR retournent le préréglage explicite et son débit nominal simulé. En sélection automatique, les deux interrogations restent non prises en charge (?). STI/STDI/STMFR portent une identité explicitement virtuelle CamaroDiag ; STI ne prétend pas respecter un identifiant matériel réel et STSN reste refusé. Pas de contrefaçon de numéro de série, de constructeur ou de firmware. Les commandes ST non implémentées (dont STPX, STPO/STPC, débit personnalisé, alimentation, CAN brut, MS-CAN, SW-CAN, etc.) renvoient ?. Pas de fallback, aucune trame vers un véhicule. Le profil STN est sélectionnable dans les interfaces Android/Qt et identifié dans les captures ; la compatibilité effective avec les logiciels tiers reste à vérifier. Les tests couvrent les 9 correspondances, le refus d'une sélection incompatible, le reset, la séparation ELM/STN, l'export Android et le refus des commandes non prises en charge. Ce sous-ensemble ne constitue pas un émulateur OBDLink complet.

Tests écrits, non exécutés ; pas de compilation ni campagne GitHub Actions déclenchée dans ce lot.


### Latence et interruptions de transport — Android / PC

Deux réglages indépendants complètent les erreurs textuelles ELM/STN : DELAY_MS (0 à 10000 ms, initialement 0) et LINK_FAULT (NONE, SILENT, DISCONNECT, initialement NONE). Chaque commande terminée par CR est traitée avec les paramètres en vigueur au moment de son dispatch, et non à la réception TCP du bloc complet. NONE conserve le moteur normal et diffère la réponse calculée ; la réponse suivante ne dépasse pas celle en attente. Un changement de paramètres ne modifie pas une réponse déjà calculée. SILENT ignore la commande complète avant le moteur et n'envoie aucun octet, y compris le prompt ; DISCONNECT ignore la commande puis ferme la connexion cliente, pas le serveur. Tant que ce réglage reste sélectionné, chaque nouvelle requête complète subit la même interruption. Il s'applique également aux commandes AT/ST. Aucun accès à un véhicule ou modification de liaison physique automobile.

Les événements FIXTURE_INITIAL / FIXTURE_CHANGE portent DELAY_MS et LINK_FAULT. TX_DELAY_MS contient la durée demandée en ASCII, pas une mesure du délai réel. RX_DROPPED et CLIENT_DISCONNECT_INJECTED n'ont pas de TX_INTENT correspondant. Le résumé Android distingue DROPPED_REQUESTS et INJECTED_DISCONNECTS des UNHANDLED_REPLY_INTENTS. Une intention TX sans événement d'écriture locale correspondant peut avoir été annulée ; aucune de ces traces ne garantit la réception distante. Sur Android le délai est fractionné et ne conserve pas le verrou ; Stop et révocation invalident la génération. Sur PC un QTimer précis à usage unique diffère la réponse sans bloquer l'interface ; la file d'attente de commandes non traitées est bornée à 8192 octets, et la limite ferme uniquement le client. Le journal PC RX_TCP reste la preuve brute des octets reçus ; RX_COMMAND identifie le dispatch logique et ne doit pas être concaténé à RX_TCP comme s'il s'agissait d'octets supplémentaires.

Les tests Android utilisent de vrais sockets loopback et vérifient les paramètres figés, l'ordre, les bornes, le silence sans mutation d'état, la reconnexion, les compteurs et l'annulation. Le nouveau CTest simulator_widget_transport utilise le widget Qt en mode offscreen, un port loopback éphémère et un journal temporaire, pour couvrir le minuteur, les commandes enchaînées, le silence, la reconnexion et l'arrêt. Ce test n'est inclus qu'avec SIMULATOR_GUI et BUILD_TESTING.

### Mode 09 — autres informations synthétiques

Les deux moteurs fournissent désormais également 0D et 0F (identifiants fictifs SIM-ECU-0001 et SIM-REG-0001 ; 17 octets avec bourrage initial nul). Sur les bus historiques, 0C/0E annoncent cinq fragments et 0D/0F comprennent les trois octets de bourrage supplémentaires. Sur CAN, les enregistrements 10 (2), 11 (GTR_001.002), 12 (2390) reproduisent uniquement les formes déjà prises en charge par le décodeur ; aucune signification réglementaire ni homologation réelle n'est attribuée aux valeurs. Ces trois derniers InfoTypes ne sont pas annoncés ni servis sur les bus historiques. Les bitmaps 0900 ont été mis à jour en conséquence, avec tests des octets et du décodeur Android réel.

Tests ajoutés, non exécutés ; qualification physique et compatibilité tierce non établies. Aucun nouveau workflow CI déclenché dans ce lot.


### J2534 virtuel — CDPT/1, profil de banc ISO15765

Le profil Android et Qt PC « J2534 — CDPT/1 virtual ISO15765 » utilise un RPC textuel propre à CamaroDiag, et non un protocole réseau SAE ni une DLL PassThru. J2534 est une API locale ; les transports d'un vrai VCI ne sont pas interchangeables. Les concepts d'ouverture, canal, écritures/lectures et file de réception s'inspirent des interfaces documentées :
https://www.scandoc.org/en/develop/j2534/pt_connect.html
https://www.scandoc.org/en/develop/j2534/pt_writemsg.html
https://www.scandoc.de/ja/develop/j2534/pt_readmsg.html .
Les noms de statuts CDPT/1 sont symboliques, pas des codes numériques ni une garantie de conformité J2534.

Sur le banc propriétaire, sélectionner AUTO ou un profil CAN ISO15765 11/29 bits à 250/500 kbit/s. Android conserve les liaisons loopback, Wi-Fi privé et Bluetooth SPP appairé ; PC conserve loopback ou IPv4 privé. Il n'y a pas d'accès au véhicule, de DLL OEM, de driver, de registre Windows, d'identification de matériel ni de transmission sur CAN réel. Aucun logiciel J2534 ordinaire ne peut utiliser ce serveur directement sans client/pilote adapté.

**Contrat CDPT/1 :** une connexion = un périphérique virtuel, un canal maximum, deux filtres exacts possibles, file FIFO de 32 PDUs complets. ASCII majuscule, espaces simples, CR de fin, maximum 512 caractères hors CR ; chaque réponse est une seule ligne suivie de CR et du prompt >. Aucun echo, aucune répétition vide. Les paramètres et fautes du banc restent communs à ELM/STN/CDPT. Pas de transmission de trames PCI, de segmentation physique ou de configuration flow control réelle ; les filtres CDPT sont des associations de réponse simplifiées. Les adresses sont exactement huit chiffres hexadécimaux (les IDs 11 bits ont des zéros initiaux).

| Commande | Effet |
|---|---|
| HELLO | OK CDPT/1 SYNTHETIC ISO15765 |
| OPEN / CLOSE | Ouvre / ferme le périphérique ; CLOSE efface canal, filtres et file |
| CONNECT 6 11 500000 | Canal ISO15765, bits 11/29, débit 250000/500000 |
| DISCONNECT | Ferme le canal, efface filtres et file |
| FILTER 000007E8 | Autorise exactement une source ECM/TCM du canal |
| UNFILTER 000007E8 | Retire le filtre pour les futures réponses (les réponses en file restent présentes) |
| WRITE 000007DF 010C | Soumet un PDU complet de lecture connu au moteur fictif |
| READ | OK suivi de l'ID source et du PDU, ou ERR_BUFFER_EMPTY |
| CLEAR | Vide la file, conserve canal et filtres |

**Scénario de premier essai sur banc uniquement :** le PDU synthétique `22 F1 A0` lit un scratchpad RAM volatile de deux octets initialisé à `0000`; `2E F1 A0 xx xx` l'écrit uniquement sur l'adresse physique ECM (000007E0 ou 18DA10F1), avec filtre ECM présent. L'adressage fonctionnel/broadcast et TCM, les DID mal formés, les fautes bus et l'absence de réponse ne modifient pas la RAM. L'acquittement `6E F1 A0` doit être suivi d'une nouvelle requête `22 F1 A0` pour prouver la valeur ; le scénario restaure ensuite `0000` et la relit. Le scratchpad est réinitialisé à la fermeture/déconnexion. **F1A0 est un DID de laboratoire privé, pas un DID GM, pas un paramètre de calibration et pas le firmware d'un émulateur ECU externe.** Cette fonction valide le chemin J2534 virtuel CDPT/1, pas une écriture OEM ni un flash. Tests C++ et DLL x86/x64 étendus.

Adresses 11 bits : fonctionnelle 000007DF, ECM 000007E0 → 000007E8, TCM 000007E1 → 000007E9. Adresses 29 bits : fonctionnelle 18DB33F1, ECM 18DA10F1 → 18DAF110, TCM 18DA11F1 → 18DAF111. ECM puis TCM pour une requête fonctionnelle ; le TCM doit être activé dans le profil véhicule. Un filtre compatible est obligatoire avant WRITE ; une file insuffisante retourne ERR_BUFFER_FULL sans ajouter de réponse partielle. Les opérations inconnues ou actives (dont 0801/02/03, 04, UDS, écriture/programmation, reset) restent refusées. NO_DATA accepte la lecture fictive sans réponse, les autres erreurs textuelles donnent ERR_FAILED. Le silence, le délai et la déconnexion restent appliqués au transport.

**Client PC autonome natif (C++17 / Qt Network, aucun pilote) :**

```sh
CamaroDiagCdptProbe --help
CamaroDiagCdptProbe --host 127.0.0.1 --request 010C --request 0902
CamaroDiagCdptProbe --host 192.168.1.50 --bits 29 --rate 500000 --tcm --request 010D
CamaroDiagCdptProbe --request 0800 --request 0802 --request 0803
```

Remplacer l'adresse privée de l'exemple par celle affichée sur le banc. Le client exige la réponse HELLO exacte avant toute commande supplémentaire ; ce marqueur n'est pas une authentification. Aucune reconnexion ni réémission automatique. Les TID 02/03 restent des observations de préfixe et des refus synthétiques, pas une preuve normative. Une vraie application Windows exige encore un futur pilote PassThru distinct et qualifié ; la programmation, les API natives, les versions 04.04/05.00, autres protocoles et fonctions avancées ne sont pas implémentées.

Tests préparés : quatre configurations CAN, requêtes fonctionnelles/physiques, séparation ELM/CDPT, filtres, VIN multitrames en PDU complet, queue atomique, erreurs et cycle de vie, refus des bus historiques, capture TID sur socket Android, sélection de profil Qt sur socket, client natif testé via le serveur Qt de banc. CTest simulator_cdpt_core et simulator_widget_transport. Les deux anciens fichiers Python sont retirés (historique Git conservé). Tests écrits, non exécutés ; pas de campagne CI intermédiaire.


### Pilote Windows virtuel — ABI 04.04 expérimentale

Le sous-dossier `windows/` contient une DLL **CamaroDiagVirtualPassThru.dll** distincte de tous les pilotes constructeur et du pont réel. Elle traduit les appels natifs en RPC CDPT/1 ; elle n'instancie aucun VCI matériel, ne cherche pas de DLL OEM, ne bascule pas vers un autre adaptateur. Les 14 noms d'exports sont prévus avec convention stdcall et structure PASSTHRU_MSG à six entiers 32 bits suivis de 4128 octets (taille 4152). Les références de vérification sont les interfaces 04.04 documentées par ScanDoc (https://www.scandoc.net/en/develop/j2534/pt_writemsg.html et https://www.scandoc.de/en/develop/j2534/pt_readver.html), ainsi que les définitions de l'ABI déjà consommées par CamaroDiag.J2534Bridge. Il ne s'agit pas d'une certification SAE.

Compilation séparée avec MSVC (Developer PowerShell, à la racine du dépôt) :

```powershell
cmake -S tools/obd-simulator -B build/virtual-pt-x86 -A Win32 -DSIMULATOR_GUI=OFF -DSIMULATOR_VIRTUAL_PASSTHRU=ON -DBUILD_TESTING=ON
cmake --build build/virtual-pt-x86 --config Release
ctest --test-dir build/virtual-pt-x86 -C Release --output-on-failure

cmake -S tools/obd-simulator -B build/virtual-pt-x64 -A x64 -DSIMULATOR_GUI=OFF -DSIMULATOR_VIRTUAL_PASSTHRU=ON -DBUILD_TESTING=ON
cmake --build build/virtual-pt-x64 --config Release
ctest --test-dir build/virtual-pt-x64 -C Release --output-on-failure
```

L'option reste OFF par défaut. Le binaire n'est pas ajouté à la release unifiée (neuf assets), ni installé ni enregistré dans le registre. Choisir la DLL de même architecture que l'application. Aucun nom de DLL OEM ni remplacement de pilote existant. L'intégration et l'enregistrement explicites dans un futur installateur restent à qualifier.

Lancer le banc CDPT/1 propriétaire Android ou PC, puis dans le processus client (héritage des variables d'environnement depuis PowerShell) :

```powershell
$env:CAMARODIAG_VIRTUAL_PT = "1"
$env:CAMARODIAG_VIRTUAL_HOST = "127.0.0.1"
$env:CAMARODIAG_VIRTUAL_PORT = "35000"
```

Remplacer l'IP par l'adresse privée affichée sur le banc Android si nécessaire ; le client doit être sur le même réseau privé autorisé. Le transport de la DLL est TCP IPv4 uniquement (pas Bluetooth SPP). L'activation explicite et le HELLO CDPT/1 exact sont obligatoires avant OPEN ; ce marqueur ne constitue pas une authentification. Ne pas utiliser sur un réseau non fiable. Aucun DNS, adresse publique, fallback, reconnexion ou réémission automatique de requête de diagnostic. Une erreur de transport invalide tous les identifiants locaux ; une nouvelle ouverture doit être demandée explicitement.

Fonctions prises en charge partiellement : Open/Close, Connect/Disconnect, ReadMsgs/WriteMsgs, Start/StopMsgFilter, ReadVersion/GetLastError, Ioctl CLEAR_RX_BUFFER et READ_VBATT (13800 mV fictifs). Un seul canal ISO15765, 11/29 bits à 250/500 kbit/s ; filtres FLOW_CONTROL exacts limités aux deux paires ECM/TCM. IDs CAN sur quatre octets, PDUs complets sans PCI. Le bit de padding est accepté uniquement comme indication logique, sans trame physique. Lots de 1–32 messages, PDU transmis de 1–32 octets ; les compteurs d'appels reflètent les commandes effectivement acceptées et les PDUs reçus. Les timestamps sont locaux, pas une horloge matérielle. Les erreurs symboliques CDPT sont traduites vers les codes 04.04 connus ; les messages non supportés ne sont jamais transformés en succès.

Les appels sont sérialisés. Les échéances réseau sont bornées à 30 s, avec une fenêtre RPC de 100 ms pour les appels à timeout 0 (ce n'est donc pas une implémentation temps réel de la sémantique non bloquante). READ peut interroger la file à nouveau, mais WRITE n'est jamais répété automatiquement. PassThruStart/StopPeriodicMsg et SetProgrammingVoltage sont exportés avec refus explicite. Les autres IOCTL, modes de bus, configuration de filtres avancés et opérations physiques restent non pris en charge. La fermeture explicite PassThruClose avant FreeLibrary est obligatoire : WinSock n'est pas nettoyé sous le verrou du chargeur DLL (https://learn.microsoft.com/en-us/windows/win32/api/winsock2/nf-winsock2-wsacleanup). Pas de service permanent.

Le CTest `simulator_virtual_passthru` charge la DLL par chemin absolu, exige les 14 exports non décorés, utilise un port TCP loopback éphémère et le moteur CDPT fictif, vérifie l'activation, le refus d'une autre identité, l'ISO15765 11/29 bits, les filtres, les PDUs Mode 01/09, les refus actifs, l'expiration sans rejeu et les identifiants périmés. Aucun vrai adaptateur ni modification du registre. Tests préparés mais non exécutés ; compilation x86/x64, compatibilité GDS2, autres logiciels tiers et qualification 04.04 non établies.

### Recherche TID 02/03 — piste J1699

L'Alliance for Automotive Innovation publie une page d'accès au logiciel de certification J1699/3 (https://portal.autosinnovate.org/obd-certification-public-access/). Le résultat indexé indique notamment une version 16.02.03 datée du 9 mai 2018 ; le contenu et l'archive n'ont pas été accessibles dans cette session. La fiche SAE historique J1699/3_202104 confirme l'usage de J2534 (https://saemobilus.sae.org/standards/j16993_202104-vehicle-obd-ii-compliance-test-cases). Le pilote virtuel pourrait donc servir à une observation de logiciel J1699 légalement obtenu, sur banc isolé, sans véhicule. Ce n'est pas encore une nouvelle preuve des paramètres ou préconditions TID 02/03. Aucune exécution ni rétro-ingénierie de ce logiciel dans cette session, aucune activation réelle, aucun changement de gate #124 ; la version juillet 2026 J1979 reste exclue.


### Enregistrement Windows réversible et contrôle natif du banc

Le dossier windows/ comporte désormais trois scripts PowerShell, sans exécution automatique :

- Register-VirtualPassThru.ps1 : Status, Register ou Unregister, avec architecture x86/x64 explicite, vues HKLM distinctes, -WhatIf, vérification de l'en-tête PE, type DLL et correspondance de l'architecture. L'entrée unique est « CamaroDiag - Virtual PassThru Laboratory » sous PassThruSupport.04.04 ; Vendor/Name clairement virtuels, FunctionLibrary absolu, ISO15765 seul annoncé, aucun ConfigApplication. La structure de découverte suit https://opusivs-au.com/support/oem-customer-support/how-to-program-with-opus-ivss-passthru-sae-j2534-dll/discovery-of-the-dll/ . Aucun remplacement ni suppression d'une entrée constructeur. Une entrée conflictuelle ou dont les valeurs ne correspondent plus au format attendu est conservée. Le script ne copie ni ne supprime le fichier DLL.
- Test-VirtualPassThruRegistration.ps1 : préflight non destructif sur une DLL déjà compilée et placée dans un dossier administré ; vérifie les vues, le refus d'une architecture incompatible et l'absence de changement après les deux opérations -WhatIf. Ne valide pas l'enregistrement réel.
- Start-VirtualPassThruClient.ps1 : lance un EXE local explicitement choisi, sans élévation, avec opt-in CDPT/1, IPv4 privée et port dans l'environnement de ce processus et de ses descendants. Pas de modification durable de l'environnement, de registre, de pilote physique ni de connexion automatique avant les appels de l'application.

Pour l'enregistrement, un administrateur doit d'abord contrôler et placer chaque DLL compilée dans un dossier dédié protégé sous Program Files (par exemple CamaroDiagVirtualLab\x86 ou x64). Vérifier que les fichiers et leurs dépendances ne sont pas modifiables par les utilisateurs ordinaires. Le script refuse les chemins hors des dossiers Program Files et les reparse points ; il n'est pas un validateur de signature, d'ACL ou de provenance du binaire. Ne jamais enregistrer une DLL non vérifiée.

Exemple PowerShell, avec chemin à adapter à la copie administrée :

~~~powershell
$labDll = 'C:\Program Files\CamaroDiagVirtualLab\x86\CamaroDiagVirtualPassThru.dll'
.\windows\Test-VirtualPassThruRegistration.ps1 -Architecture x86 -DllPath $labDll
.\windows\Register-VirtualPassThru.ps1 -Action Register -Architecture x86 -DllPath $labDll -WhatIf
# Après vérification, dans un PowerShell administrateur :
.\windows\Register-VirtualPassThru.ps1 -Action Register -Architecture x86 -DllPath $labDll
.\windows\Register-VirtualPassThru.ps1 -Action Status -Architecture x86
# Après fermeture des applications, pour retirer uniquement notre entrée :
.\windows\Register-VirtualPassThru.ps1 -Action Unregister -Architecture x86
~~~

Lancer ensuite le logiciel de diagnostic autorisé depuis un PowerShell NON administrateur :

~~~powershell
.\windows\Start-VirtualPassThruClient.ps1 -Application 'C:\Lab\Diagnostic.exe' -BenchHost 127.0.0.1 -ConfirmLab
~~~

Choisir explicitement le périphérique « CamaroDiag Virtual PassThru (LAB ONLY) » dans le logiciel. Ne pas sélectionner un vrai adaptateur. L'adresse peut être l'IPv4 privée du téléphone sur le réseau de banc. Le pont CamaroDiag de diagnostic physique exclut maintenant l'entrée virtuelle de sa découverte des adaptateurs (nom de clé, marqueur ou nom de DLL), même si les variables d'opt-in sont présentes. Le banc n'est pas une source de preuves physiques.

L'exécutable natif optionnel CamaroDiagVirtualPassThruProbe.exe permet une recette sans registre et sans logiciel tiers : charger uniquement la DLL virtuelle de même architecture, configurer le canal, lire le régime et le VIN fictifs, vérifier les métadonnées et fermer explicitement la session. Exemple après compilation et activation CDPT/1 :

~~~powershell
$env:CAMARODIAG_VIRTUAL_PT = '1'
$env:CAMARODIAG_VIRTUAL_HOST = '127.0.0.1'
$env:CAMARODIAG_VIRTUAL_PORT = '35000'
.\CamaroDiagVirtualPassThruProbe.exe $labDll 11 500000
~~~

GET_CONFIG (0x01) renseigne DATA_RATE (0x01) et LOOPBACK (0x03, toujours 0) dans SCONFIG_LIST ; SET_CONFIG (0x02) accepte uniquement les valeurs déjà en vigueur, refuse le changement de débit en cours de canal, l'écho et les paramètres non modélisés. Voir https://www.scandoc.net/en/develop/j2534/pt_ioctl_config.html . Les listes sont validées intégralement avant modification du tampon de sortie. CLEAR_MSG_FILTERS (0x0A) appelle le nouveau RPC CLEAR_FILTERS, qui retire tous les filtres atomiquement sans supprimer les PDUs déjà reçus, et invalide les identifiants de filtre de la DLL. CLEAR_TX_BUFFER et CLEAR_PERIODIC_MSGS confirment uniquement l'absence de file TX/activité périodique dans ce moteur synchrone. CLEAR_RX_BUFFER reste distinct. Aucune temporisation physique, commutation ou fonctionnalité de programmation supplémentaire.

La campagne finale existante pr-unit-tests.yml inclut maintenant CTest natif x86/x64 dans le job Windows Debug et CTest Qt et client CDPT natif dans le job Linux cross-host. Pas de nouveau workflow, pas de déclenchement sur commit ordinaire, pas d'artefact de release supplémentaire. Tests ajoutés mais non exécutés ; pas de compilation Windows, d'enregistrement réel, de lancement tiers ou de qualification matérielle dans ce lot.


### SLCAN / LAWICEL — sous-ensemble CANUSB virtuel

Le profil SLCAN est sélectionnable sur Android (service propriétaire temporaire, loopback/Wi-Fi privé/Bluetooth SPP) et Qt PC (TCP privé). Il reprend le format ASCII documenté par LAWICEL : https://manualzz.com/doc/6778205/lawicel-canusb-manual et https://ramn.readthedocs.io/en/stable/userguide/usb_tutorial.html . Ce n'est pas une émulation de périphérique USB/COM ni une interface SocketCAN native. Aucun socket ou matériel CAN physique n'est ouvert.

| Commande (terminée par CR) | Comportement virtuel |
|---|---|
| V | V0000 suivi de CR, version de banc sans identité matérielle |
| S5 / S6 | Choisit 250 / 500 kbit/s si canal fermé et compatible avec profil fixe |
| O | Ouvre un canal préconfiguré |
| C | Ferme le canal, annule les réponses en attente |
| F | F00 suivi de CR si canal ouvert, statut fictif (pas de mesure physique) |
| t / T | Trame CAN classique 11 / 29 bits, DLC 1–8, longueur exacte et hexadécimal valide |

Les réponses de commande de contrôle utilisent CR (succès) ou BEL (refus) ; une trame acceptée commence par z+CR (11 bits) ou Z+CR (29 bits), suivie des trames de réponse synthétiques si disponibles. Pas de prompt ELM, pas d'écho. Les clients doivent distinguer BEL (octet 07) des lignes CR. Les trames sont produites par le moteur de lectures CDPT/1, lui-même borné aux PDUs fictifs autorisés ; il n'existe aucun chemin de transmission vers un véhicule. Les trames RTR, CAN FD, écritures actives, commandes non modélisées, adresses inconnues, configurations avancées, filtres matériels, timestamps, polling CAN232 et listen-only restent refusés. Ne pas interpréter z/Z comme une confirmation ECU, ni F00 comme un état de bus réel.

Une requête ISO-TP Single Frame (1–7 octets de PDU, éventuellement paddée) peut produire des réponses ECM et TCM. Si le PDU excède sept octets, le banc émet une First Frame puis conserve la suite pour cinq secondes à partir du dispatch ; seule une Flow Control CTS adressée au calculateur correspondant, avec BS=0 et STmin=0, débloque la suite. Les trames consécutives sont émises ensemble, sans simuler les délais intertrames matériels. Aucun nouveau transfert avant fin, expiration ou fermeture des réponses en attente. Un transfert multi-trames entrant, une adresse de flow-control incorrecte ou une configuration non modélisée renvoie BEL. Les délais de transport configurables s'appliquent à l'ensemble de la réponse ; un délai supérieur au délai de conservation peut donc rendre le transfert incomplet. Les scénarios SILENT/DISCONNECT restent indépendants. NO_DATA acquitte une trame de lecture sans réponse ECU ; les autres défauts textuels de diagnostic sont traduits en BEL.

Exemple de lecture fictive du régime (profil 11 bits/500 kbit/s, régime 800, sans délai), sur une connexion TCP déjà ouverte vers le banc :

~~~text
Client: S6<CR>
Banc:   <CR>
Client: O<CR>
Banc:   <CR>
Client: t7DF302010C<CR>
Banc:   z<CR>t7E8504410C0C80<CR>
Client: C<CR>
Banc:   <CR>
~~~

Les captures Android comptent aussi les préfixes TID observés dans des Single Frames SLCAN syntaxiquement valides, indépendamment de leur acceptation. Les trames et octets de réponse bruts restent dans TSV/JSONL ; le refus BEL est compté comme intention de réponse non traitée. Aucune routine active TID 02/03 n'a été qualifiée ni ajoutée. Les tests Android et C++ couvrent les quatre profils CAN, la réponse multi-ECU, le VIN ISO-TP, la vérification d'adresse du contrôle de flux, les refus et les liaisons TCP locales. CTest simulator_slcan_core est inclus dans la campagne groupée existante. Tests écrits, non exécutés ; pas de qualification USB, SocketCAN, matériel ni de logiciel tiers.


### SocketCAN / vCAN — simulateur Linux natif isolé

L'outil optionnel CamaroDiagVcanSimulator est un répondant local CAN_RAW pour un espace réseau Linux dédié. Ce n'est pas une passerelle TCP vers Android, ni un pilote de CAN physique. Le moteur SLCAN est réutilisé sans réseau TCP : il transforme les trames CAN classiques reçues en réponses synthétiques ISO-TP. Aucun périphérique n'est créé ou configuré automatiquement. Le contrôle RTNL exige un lien UP de type noyau vcan (pas uniquement un nom), un index stable et exactement deux interfaces dans l'espace réseau : lo et le vcanN demandé. Les interfaces physiques, vxcan, liens maître/esclave, wildcard, CAN FD, RTR et trames d'erreur sont exclus. L'application refuse root, n'ouvre aucun port réseau TCP et ne possède aucun mécanisme de forwarding. L'administrateur doit garantir que l'espace réseau reste dédié et qu'aucune passerelle externe n'est active ; ce contrôle n'est pas une isolation contre un administrateur hostile.

Compilation indépendante, sans Qt :

~~~sh
cmake -S tools/obd-simulator -B build/simulator-vcan -DCMAKE_BUILD_TYPE=Debug \
  -DSIMULATOR_GUI=OFF -DSIMULATOR_VCAN=ON -DBUILD_TESTING=ON
cmake --build build/simulator-vcan --parallel 2
ctest --test-dir build/simulator-vcan --output-on-failure
~~~

Recette manuelle sur une machine Linux de laboratoire disposant des modules SocketCAN/vcan et d'iproute2. Choisir un nom d'espace réseau **nouveau**, réservé à cet essai ; si le nom existe déjà, arrêter la recette et choisir un autre nom. L'administrateur prépare uniquement cet espace et la paire lo/vcan0 (aucune interface réelle déplacée, aucun réseau relié) :

~~~sh
sudo ip netns add camarodiag-lab
sudo ip -n camarodiag-lab link set lo up
sudo ip -n camarodiag-lab link add vcan0 type vcan
sudo ip -n camarodiag-lab link set vcan0 up
sudo ip -n camarodiag-lab -details link show
~~~

Dans un premier terminal, depuis la racine du dépôt et un compte utilisateur ordinaire, lancer le répondant via le changement d'espace réseau administrateur puis abandon des privilèges. Le fichier TSV doit être absent :

~~~sh
sudo ip netns exec camarodiag-lab runuser -u "$(id -un)" -- \
  "$PWD/build/simulator-vcan/CamaroDiagVcanSimulator" \
  --isolated --interface vcan0 --capture "$PWD/vcan-demo.tsv" \
  --bits 11 --rate 500000 --rpm 1500 --coolant 90 --speed 60 --duration 300
~~~

Dans un deuxième terminal (même répertoire, même espace réseau et même utilisateur), recette native intégrée :

~~~sh
sudo ip netns exec camarodiag-lab runuser -u "$(id -un)" -- \
  "$PWD/build/simulator-vcan/simulator_vcan_integration" --isolated vcan0 11
~~~

Elle vérifie le PID régime et le VIN multi-trames avec réception CAN_RAW, contrôle de flux et séquence. La version 29 bits exige de relancer le répondant avec --bits 29 et un nouveau fichier de capture, puis le client avec 29. Les deux débits sont des sélections de profil logique, pas une vitesse physique de vCAN. Options supplémentaires : --diesel, --tcm, --dtc, --fault none|no-data|bus-error ; régime 0–8000, température −40–215, vitesse 0–255. --duration est facultatif (1–3600 s), sinon arrêt explicite SIGINT/SIGTERM ou plafond du journal. Après arrêt des deux processus, supprimer uniquement l'espace créé pour cet essai : sudo ip netns del camarodiag-lab.

Le TSV local (0600, création exclusive, 20 000 événements / 4 Mio) distingue RX_CAN, REFUSED, NO_ECU_REPLY, TX_INTENT et TX_LOCAL. Une écriture locale n'établit pas la réception distante. Pas de rejeu automatique ; le moteur cesse d'émettre si le contrôle de topologie ou le journal échoue. Le test CTest simulator_vcan_codec ne nécessite aucun privilège et rejoint la campagne finale ; simulator_vcan_integration exige un espace réseau réellement préparé et n'est pas lancé automatiquement. Tests écrits, non exécutés ; pas de binaire publié ni de qualification noyau/matériel. Une éventuelle passerelle vCAN vers le simulateur Android nécessitera une architecture séparée qui préserve l'isolation du côté CAN.

### VCI générique — CDVCI/1

Le profil VCI générique est désormais sélectionnable sur Android et Qt PC. CDVCI/1 est un protocole original de laboratoire et non la reproduction d'un VCI constructeur. Il encapsule les trames classiques et les réponses du moteur SLCAN, sans écho ni acquittements z/Z/BEL exposés au client. Les commandes ASCII sont terminées par CR, chaque réponse par CR puis >. Une connexion comporte une seule session, une seule sélection de canal et un compteur de dispatch indépendant. Une identification explicite HELLO est obligatoire avant les autres commandes ; ce marqueur ne constitue pas une authentification. Transport Android propriétaire temporaire, TCP privé ou Bluetooth SPP appairé ; desktop TCP privé. Aucune découverte OEM, DLL matérielle, programmation ou connexion réelle.

| Commande | Réponse / comportement |
|---|---|
| HELLO | OK CDVCI/1 SYNTHETIC CAN |
| CAPS | OK CLASSIC_CAN ISO_TP_READ FRAME_BATCH NO_HARDWARE |
| STATUS | OK CLOSED ou OK OPEN, suivi de SEQUENCE=N |
| OPEN 11 500000 | Sélection 11/29 bits et 250000/500000, compatible avec profil fixe |
| FRAME t7DF302010C | Lecture fictive, réponse OK FRAME N count suivie des count trames ASCII |
| CLOSE | Ferme le canal, annule les réponses ISO-TP en attente |

Exemple de réponse au régime 800, ECM seul : OK FRAME 1 1 t7E8504410C0C80. Une absence de données peut donner OK FRAME N 0 ; cela ne confirme pas une action ECU. Un refus est ERR_FRAME_REFUSED ; il compte dans la séquence si la commande a été dispatchée au moteur de trames. Les commandes malformées, la configuration incompatible et l'absence de canal ont des statuts distincts. La séquence ne repart pas à zéro lors de CLOSE/OPEN sur le même socket. Chaque lot de réponse est borné à 64 trames. Le contrôle de flux et la conservation de cinq secondes sont ceux du SLCAN ; aucun flux CAN spontané. Les défauts de liaison et délais des serveurs restent applicables. Les requêtes d'action non qualifiées restent refusées, les observations TID 02/03 dans les captures Android restent des préfixes et pas des contrats normatifs. Tests Android et C++ des quatre profils, session TCP, refus, séquences, réponses multi-ECU et ISO-TP préparés. Le CTest simulator_vci_core rejoint la campagne groupée existante. Aucune exécution de test ou compatibilité tierce démontrée dans ce lot.


#### Client natif CDVCI/1

Le build Qt (SIMULATOR_GUI=ON) fournit également CamaroDiagVciProbe, un client de recette C++/Qt Network utilisable sur Windows et Linux sans pilote PassThru, Python ni registre. Après activation du profil VCI générique sur Android ou PC, sélectionner un bus CAN correspondant et laisser les défauts de liaison désactivés pour la recette nominale. Utiliser l'adresse IPv4 privée indiquée par le banc (127.0.0.1 pour un serveur local) :

~~~sh
CamaroDiagVciProbe --host 127.0.0.1 --port 35000 --bits 11 --rate 500000 --isolated
~~~

Le client exige le HELLO exact avant toute commande supplémentaire, vérifie les capacités, le canal, la séquence des lots, les sources et longueurs des trames, la lecture RPM et la reconstruction VIN, puis ferme le canal. Délai RPC de trois secondes, aucun retry, découverte ou accès à une interface physique. Aucun argument de commande arbitraire. Le test Qt lance ce véritable client natif contre le serveur de banc en 11 et 29 bits sur des ports éphémères ; il n'établit pas à lui seul la compatibilité avec un VCI commercial. Le client et la recette sont écrits, non compilés ni exécutés dans ce lot.
