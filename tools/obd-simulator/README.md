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
