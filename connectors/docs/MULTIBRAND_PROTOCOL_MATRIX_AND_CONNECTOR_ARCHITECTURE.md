# Matrice multimarque et architecture cible de CamaroDiagConnector

**Statut : conception et inventaire documentaire — 29 décembre 2026**  
**Périmètre :** VCI autonome multimarque, automobile et moto, interopérable avec CamaroDiag et les logiciels tiers au moyen d'API réellement implémentées.  
**Ce document complète les suivis #80, #86, #90, #92 et #93. Il ne clôt aucune issue et ne constitue pas une qualification matérielle.

## 1. Décision d'architecture

CamaroDiagConnector est un seul appareil autonome. Tous les transceivers, protections, alimentations, contrôleurs et interfaces physiques nécessaires aux protocoles annoncés doivent être intégrés à sa carte. Il ne doit pas dépendre d'un adaptateur OBD/J2534 externe.

La cible logicielle est :
- un **firmware opérationnel principal multi-protocoles** ;
- des pilotes de couches physiques, data-link et transport activables par canal ;
- des profils constructeur/véhicule/ECU qui sélectionnent les services, timings, adressages et particularités documentés ;
- des interfaces hôtes distinctes (J2534, SocketCAN lorsque pertinent, ELM327/STN si réellement émulé, API CamaroDiag et transport Android) ;
- des variantes de compilation ou paquets de fonctions uniquement si des limites mesurées de mémoire, temps réel ou certification les rendent nécessaires.

**Un profil constructeur n'est pas un firmware obligatoire à flasher.** Le passage d'une marque ou d'un calculateur à un autre doit se faire par configuration et ouverture/fermeture de canaux, sans redémarrage ni reflash. Plusieurs canaux peuvent rester ouverts si les ressources physiques, les capacités J2534 et les règles de coexistence le permettent.

J2534 est une API Pass-Thru hôte et un contrat de canaux ; ce n'est ni un bus, ni une pile universelle GMLAN, ni une preuve que le matériel possède les transceivers nécessaires. GMLAN désigne une architecture/réseau GM comportant plusieurs bus et transports : CAN haute vitesse, Single-Wire CAN et réseaux hérités selon véhicule/génération. La prise en charge GMLAN exige donc le matériel physique correspondant et les protocoles/services GM appropriés.

## 2. Légende de preuve

| Statut | Signification | Autorisation de développement |
|---|---|---|
| **Établi — standard** | Décrit par une norme publique identifiable | Implémenter la couche standard, puis vérifier conformité et matériel |
| **Établi — constructeur** | Confirmé par une documentation constructeur pour le périmètre indiqué | Limité aux modèles/années/fonctions documentés |
| **Partiel — famille** | La famille de protocole est connue, mais pas la couverture exacte par véhicule/ECU | Conserver comme cible de recherche, pas comme compatibilité acquise |
| **À documenter** | Pas de source primaire suffisante dans cette revue | Ne pas annoncer ni activer sur véhicule |
| **À qualifier** | Documentation et implémentation ne remplacent pas une preuve sur banc/véhicule | Aucune revendication de fonctionnement physique avant preuve |

Une ligne de matrice ne devient pas « prise en charge » parce qu'une marque utilise parfois ce protocole. La clé de qualification est : **constructeur → modèle → année/modèle année → marché → VIN/RPO/option réseau → ECU → référence matérielle/logicielle → bus physique → protocole → API hôte → fonction**.

## 3. Matrice constructeur initiale

Cette matrice est un inventaire de familles et de travaux à mener, pas une liste de compatibilité universelle. Les générations, variantes de marché, options et calculateurs peuvent changer le réseau réellement utilisé.

| Constructeur / famille | Réseaux et couches à prévoir dans l'étude | Points particuliers / sources | Statut |
|---|---|---|---|
| **GM / Chevrolet / Cadillac / Buick / GMC** | HS-CAN, GM Single-Wire CAN / SAE J2411, ISO-TP, OBD-II/J1979, UDS et services GMLAN ; J1850 VPW sur générations anciennes | SAE J2411 définit une couche physique SW-CAN. Les documents de service GM montrent des véhicules où DLC 1 est GMLAN basse vitesse et DLC 6/14 HS GMLAN ; ce brochage est un exemple de véhicule, jamais une règle universelle. | Familles établies ; couverture par modèle/année/ECU à documenter |
| **Ford / Lincoln** | HS-CAN, MS-CAN, CAN-FD sur certaines générations, ISO 9141, SAE J1850 PWM ; UBP et SAE J1708 selon applications anciennes | La documentation Ford IDS/VCM distingue HS-CAN, MS-CAN, FD-CAN, ISO 9141 et J1850, avec des capacités dépendant de l'interface et du firmware. | Familles constructeur documentées ; brochages et couverture véhicule à détailler |
| **Volkswagen / Audi** | CAN, UDS, K-Line/KWP selon génération ; TP 2.0 pour certains calculateurs ; DoIP sur plateformes compatibles | SAE J2819 documente TP2.0 et indique explicitement que certains véhicules VW of America/Audi of America ont des ECU utilisant ce protocole avec une interface J2534-2. Ne pas généraliser à tous les modèles. | TP2.0 établi pour un sous-ensemble ; cartographie modèle/ECU à établir |
| **Toyota / Lexus / Scion** | CAN/OBD-II, diagnostics Techstream, protocoles hérités selon année ; J2534 pour certains scénarios de reprogrammation | Toyota distingue ses outils Techstream/Techstream Lite pour le diagnostic de dispositifs J2534 validés pour reprogrammation. Toyota précise que les appareils J2534 approuvés pour reprogrammation ne sont pas nécessairement approuvés pour diagnostic. | Distinction constructeur établie ; protocoles détaillés par véhicule à documenter |
| **Honda / Acura** | CAN/OBD-II moderne ; K-Line et protocoles antérieurs selon génération ; fonctions HDS constructeur | Pas de matrice primaire suffisamment détaillée dans cette revue pour fixer les variantes et brochages. | À documenter par génération et ECU |
| **Stellantis : Chrysler / Dodge / Jeep / Ram / Fiat / Peugeot / Citroën / Opel selon période** | CAN, UDS, K-Line/KWP hérités ; SCI/PCI et autres réseaux propriétaires selon plateformes ; DoIP sur plateformes récentes compatibles | Les familles ne sont pas interchangeables entre marques et périodes, notamment après changements de groupes et plateformes. | Partiel ; recherche OEM par plateforme obligatoire |
| **BMW / MINI** | CAN, K-Line, D-CAN et DoIP selon génération, calculateur et outil | La présence d'un protocole sur une génération ne démontre ni les autres générations ni la compatibilité avec ISTA. | À documenter |
| **Mercedes-Benz** | CAN, K-Line et DoIP selon génération ; diagnostics constructeur et fonctions de passerelle sécurisée selon véhicule | J2534 générique ne garantit pas les fonctions Xentry, les authentifications ni les opérations protégées. | À documenter |
| **Hyundai / Kia / Genesis** | CAN/OBD-II et K-Line selon génération ; diagnostics constructeur | Besoin de matrice par plateforme, ECU et outil constructeur. | À documenter |
| **Nissan / Infiniti** | CAN/OBD-II, K-Line et services constructeur selon génération ; DoIP sur applications compatibles | Ne pas assimiler CONSULT et une simple interface J2534 générique. | À documenter |
| **Mazda / Subaru / Mitsubishi / Suzuki** | CAN et OBD-II, K-Line ou transports propriétaires selon génération | Étude par modèle, marché et calculateur indispensable. | À documenter |
| **Moto : KTM, BMW Motorrad, Ducati, Triumph, Yamaha, Honda, Suzuki, Kawasaki, etc.** | CAN, K-Line, ISO 9141/KWP, interfaces de service et connecteurs spécifiques selon constructeur | Les connecteurs, alimentations, réveils, lignes K/L et protocoles varient ; un adaptateur de faisceau passif n'est pas un transceiver. | À documenter par constructeur et gamme |

### 3.1 Priorité GM — Chevrolet Camaro

| Cible | Besoin | Périmètre version |
|---|---|---|
| Camaro Gen 5 LFX 3.6L, 2012–2015, ECM E39/E39A | OBD-II/J1979 sur transport disponible, CAN HS et ISO-TP/UDS si le profil et l'ECU les exposent ; identité ECU réelle ; lecture des données et preuves FlexFuel | Priorité applicative 2.1.2 pour les fonctions logicielles déjà prévues. La compatibilité GMLAN complète et le VCI autonome restent un chantier matériel/protocole ultérieur |
| Camaro Gen 5 autres moteurs/ECU | Réseaux par VIN/RPO, ECU et module, profils CALID/CVN/part number | Future extension ; ne pas réutiliser automatiquement le profil LFX |
| Camaro Gen 6 | Réseaux et calculateurs par année, marché, moteur, option et ECU | Future extension |
| Modules BCM, EBCM/ABS, SDM/SRS, IPC, HVAC, TCM, FPCM | Bus d'accès, adressage, diagnostics et services spécifiques à chaque module | Par étapes, après identification sourcée ; aucune adresse/DID universelle inventée |

**Règle de preuve GM :** le nom GMLAN ne permet pas de déduire le transceiver. Pour chaque ECU, déterminer le réseau réel sur schéma OEM et documentation de service du VIN/modèle/année. Le DLC peut exposer plusieurs réseaux, mais le routage et la passerelle varient. Le DLC 1/6/14 ne doit pas être câblé comme universel sans confirmation du véhicule ciblé.

### 3.1.1 Preuves GM spécifiques — Camaro Gen 5 LFX 2012–2015

Cette sous-matrice est prioritaire sur les lignes multimarques générales pour le chantier CamaroDiag 2.1.2. Elle ne transforme pas les observations de service en compatibilité d'écriture.

| Sujet | Preuve documentaire disponible | Ce que cela établit | Limite à conserver |
|---|---|---|---|
| Outil constructeur | Le tableau GM « GDS2 Supported Vehicles by Model Year » place explicitement Chevrolet Camaro dans les véhicules GDS2 de l'année-modèle 2012 ; la documentation GM de support indique que 2014 et années ultérieures sont couvertes par GDS2. | GDS2 est la voie diagnostic constructeur à considérer pour la Camaro 2012 et les années ultérieures couvertes par le tableau. | Le tableau d'outils ne prouve pas qu'une interface tierce ou chaque fonction GDS2 est interopérable. |
| Périmètre moteur | Le bulletin GM 09-06-04-026I/J nomme explicitement la Chevrolet Camaro 2012–2015 V6 RPO LFX dans sa procédure d'identification des calibrations moteur non-GM avec Tech 2/GDS2. | Le couple modèle/années/moteur LFX est bien un périmètre GM traité par ses procédures de calibration/diagnostic. | Le bulletin ne définit pas un service OBD ciblé d'activation FlexFuel. |
| CAL ID et CVN | La procédure GDS2 « Calibration History » documentée par GM indique l'accès au VIN, au nombre d'événements, à l'historique des numéros de pièces de calibration et à l'historique des CVN. Le bulletin 09-06-04-026I/J couvre explicitement le Camaro LFX. | CAL ID/CVN peuvent être obtenus dans un parcours GDS2 constructeur et doivent rester associés à leur rapport, VIN, module et historique d'acquisition. | Ne pas assimiler ces valeurs à des réponses Mode 09 anonymes ou à une capture UDS profilée ; ne pas fusionner des valeurs non attribuées au répondant ECM physique. |
| Réseaux du véhicule | Le manuel de service 2012 Camaro V6-3.6L présente des schémas distincts High Speed GMLAN, High Speed GMLAN Bus 2, Low Speed GMLAN, circuit Communications Enable et plusieurs bus LIN. Le parcours diagnostic ECM est rattaché au système de données série du véhicule. | Le modèle doit être traité comme une architecture multi-réseaux GM, pas comme un unique CAN OBD générique. | Les schémas de réseau ne donnent pas à eux seuls les adresses UDS/GMLAN, les DIDs FlexFuel ou la compatibilité d'une VCI tierce. Les affectations et brochages doivent être repris du schéma exact correspondant au VIN/RPO et à la variante de carrosserie. |
| Identité GM | GMW3110 décrit le service GM `0x1A` pour la lecture de DIDs et `0x3B` pour l'écriture ; les DIDs corporate et applicatifs sont définis par les spécifications de projet. | Une lecture GM legacy `0x1A` ne doit pas être confondue automatiquement avec UDS `0x22` ; la sémantique dépend du DID et de la définition projet. | La norme générale ne fournit pas la table des identifiants spécifiques de l'ECM E39/E39A Camaro. Aucun DID HW PN/CALID/CVN/FlexFuel ne doit être ajouté par analogie. |

#### Point critique sur les identifiants GM C1–CA

La révision GMW3110 consultée est intitulée **Global A Electrical Architecture Only; No Replacement**. Son annexe C donne une sémantique précise aux identifiants :
- `0xC0` : numéro de pièce du logiciel de démarrage (Boot Software Part Number) ;
- `0xC1` à `0xCA` : identifiants de modules logiciels (SWMI), un DID par emplacement de module ; le standard précise que seuls les DIDs correspondant aux SWMI valides de l'ECU sont requis ;
- `0xCB` : End Model Part Number, qui représente la combinaison matérielle + boot + logiciels/calibrations présents ;
- `0xCC` : Base Model Part Number, combinaison matérielle et logiciels non reprogrammables ;
- `0xDD` : liste des DIDs supplémentaires de SWMI/SWMIAC lorsque plus de dix modules sont présents.

**Conséquence sur le code actuel :** `GmlanReadOnlyIdentity` et `NativeGmlanIdentification` lisent `0xC1`, puis `0xC9` en repli, et nomment la valeur obtenue « OSID ». Or GMW3110 décrit ces deux identifiants comme les emplacements SWMI n°1 et n°9, pas comme un DID générique « Operating System ID ». Une valeur de quatre octets stable ne suffit donc pas à prouver que le module lu est le module OS/calibration du ECM E39. Le repli C1→C9 ne peut pas être validé sans la définition E39/E39A applicable au programme concerné.

En conséquence :
- ne pas utiliser automatiquement la réponse C9 comme substitut de C1 ;
- ne pas renommer ou promouvoir une valeur SWMI en OSID qualifié avant d'avoir la table de correspondance module→DID du profil ECM ;
- étudier C0/CB/CC comme identifiants GM documentés potentiellement utiles à l'empreinte, mais ne pas les ajouter au parcours actif tant que la disponibilité, la définition et l'attribution à l'ECM LFX exact ne sont pas établies ;
- ne pas assimiler CB ou CC à une référence de pièce matérielle brute : leur sémantique couvre des combinaisons de composants logiciels et matériels.

Ce point est une **anomalie de sémantique à résoudre dans le parcours d'identité**, pas une autorisation d'envoyer d'autres requêtes sur le véhicule. La correction doit être faite dans les modèles Android, les exports et le pont Windows de manière cohérente, après confirmation du profil E39/E39A exact. Aucun changement de code n'est fait dans ce lot documentaire.

Source : GM GMW3110 (2018), sections 9.3.2 et annexe C, notamment tables C31–C34 et C41–C42 : https://studylib.net/doc/26158328/gmw3110

#### Conséquences directes pour l'implémentation CamaroDiag 2.1.2

1. **Garder les sources séparées.** VIN/nom ECU/CAL ID/CVN SAE Mode 09, identité GM GMLAN (`0x1A`), lectures VAT (`0x22`), historique GDS2, comparaison BIN et libellés HP Tuners sont des observations de nature différente. Un champ n'en complète pas un autre sans preuve de provenance et d'attribution au même ECM physique.
2. **L'identité partielle actuelle reste partielle.** La lecture stable GM VIN/OSID sur l'endpoint ECM peut confirmer le VIN et l'OSID observés ; elle ne fournit pas automatiquement HW PN, CAL ID, CVN, famille matérielle E39/E39A ou un profil de programmation.
3. **GDS2 Calibration History est une référence de résultat, pas une définition de trame.** Les procédures GM montrent où l'outil constructeur obtient l'historique CAL ID/CVN ; elles ne publient pas ici le DID ou le service exact que CamaroDiag pourrait envoyer pour reproduire chaque valeur.
4. **Pas d'écriture FlexFuel inventée.** GMW3110 distingue les services et impose une définition des DIDs applicable au projet. Les numéros de paramètres HP Tuners et les offsets BIN déjà consignés restent des observations de calibration fichier, jamais des DIDs ou adresses runtime.
5. **Priorité de recherche suivante :** obtenir la définition de diagnostic E39/E39A applicable à l'OSID exact (notamment 12648907) et les profils de lecture/attribution GM correspondants ; à défaut, conserver les champs absents et poursuivre les éléments applicatifs indépendants de cette définition.

Sources :
- GM, GDS2 Supported Vehicles by Model Year : https://service-info.gm.com/gsi/image-proxy/userguides/GDS2_Supported_Vehicles.pdf
- GM/ACDelco, GDS2 Scan Tool-Supported Vehicles : https://www.gmparts.com/content/dam/gmparts/na/us/en/index/technical-resources/diagnostic-support-resources/02-pdfs/gds2-scan-tool-sheet.pdf
- GM Corporate Bulletin 09-06-04-026I, NHTSA-hosted PDF (Camaro 2012–2015 V6 LFX) : https://static.nhtsa.gov/odi/tsbs/2014/MC-10114245-9999.pdf
- GM Corporate Bulletin 09-06-04-026J, calibration identification procedure and GDS2 Calibration History : https://oemdtc.com/tsb/10139412/
- 2012 Chevrolet Camaro V6-3.6L, Information Bus / electrical diagrams : https://charm.li/Chevrolet/2012/Camaro%20V6-3.6L/Repair%20and%20Diagnosis/Diagrams/Electrical%20Diagrams/Powertrain%20Management/Information%20Bus/
- GM GMW3110, GM LAN Diagnostic Test Mode Specification (service/DID definitions are project-specific) : https://studylib.net/doc/26158328/gmw3110

## 4. Couches protocolaires à séparer

1. **Connectique et protection :** DLC/J1962, faisceaux spécifiques, protection ESD/transitoires, limitation de courant, mesure d'alimentation, protections d'inversion et de surtension.
2. **Physique :** transceivers CAN HS, CAN-FD, SW-CAN SAE J2411, K-Line/L-Line, J1850 VPW, J1850 PWM, SCI/UBP ou autres uniquement si la matrice véhicule le justifie.
3. **Contrôleur et accès média :** contrôleurs CAN/FDCAN, UART/timers/capture compare, gestion de réveil et de bus-off, horodatage.
4. **Liaison et transport :** CAN 11/29 bits, ISO-TP, TP2.0, KWP2000, DoIP et transports OEM spécifiques, sans les confondre avec la couche physique.
5. **Services diagnostic :** SAE J1979/OBD-II, UDS, services GMLAN/OEM, identifications et fonctions par ECU.
6. **Profil véhicule/ECU :** réseau, adresses, débits, timings, paramètres de session, services et preuves de source.
7. **API hôte :** J2534-1/J2534-2 sous Windows, SocketCAN sous Linux, ELM327/STN si le firmware les émule réellement, API native CamaroDiag et USB Host Android.

Un même véhicule peut nécessiter plusieurs réseaux et plusieurs piles de transport dans une seule session de diagnostic. Le gestionnaire de canaux doit arbitrer les ressources physiques : deux canaux logiques ne peuvent pas prétendre être indépendants s'ils partagent un seul transceiver ou une seule ligne.

## 5. Architecture matérielle cible — une seule VCI autonome

### 5.1 Blocs obligatoires

- Entrée alimentation véhicule protégée et surveillée ; domaine USB isolé des retours de puissance véhicule ; gestion des transitoires automobiles, inversion, surtension, sous-tension, surintensité et thermique.
- MCU hôte/superviseur pour USB, authentification locale, gestion des mises à jour, profils, sessions et API de contrôle.
- MCU temps réel ou contrôleur(s) dédiés pour les canaux véhicule, si les exigences de timing/latence et le nombre de canaux l'imposent.
- Un transceiver et ses protections adaptés à chaque couche physique revendiquée : HS-CAN, CAN-FD si retenu, SW-CAN J2411, K/L-Line, J1850 VPW/PWM et extensions validées.
- Multiplexage matériel sûr, sorties inactives/haute impédance au démarrage et en défaut, supervision indépendante des autorisations TX.
- USB-C hôte/périphérique et radio uniquement si le composant/révision les fournit réellement ; le Wi-Fi/BLE ne doit pas être supposé remplacer USB pour les opérations critiques.
- Connecteur de banc mémoire/MCU séparé de l'accès OBD, avec alimentations mesurées et limitées, adaptation de niveaux et interverrouillage propre au banc. Les fonctions mémoire/BOOT ne sont pas des capacités OBD implicites.

### 5.2 Choix de composants : règle de conception

ESP32-S3 et STM32G4 restent des **candidats**, pas une nomenclature validée. Le STM32G4 avec FDCAN ne fournit pas à lui seul les couches physiques CAN-FD, SW-CAN, K-Line ou J1850. Le CAN-FD requiert un transceiver adapté ; le SW-CAN un transceiver SAE J2411 ; K-Line et J1850 exigent leurs circuits propres. Chaque référence doit être contrôlée par datasheet, plages de tension, mode veille, défauts, timing, qualification automobile, disponibilité et empreinte PCB.

Aucun schéma de fabrication, pinout final, Gerber ou BOM de production ne doit être publié tant que les références exactes, brochages, contraintes électriques, calculs de protection et revues ERC/DRC ne sont pas établis. Ne pas réutiliser les brochages candidats de Rev A comme schéma validé.

### 5.3 Répartition de calcul

Architecture candidate à comparer sur mesures :
- MCU hôte : USB, contrôle de session, mise à jour, interface de configuration et communication interprocesseur.
- MCU temps réel : pilotes de bus, acquisition RX/TX, horodatage, files et timeouts.
- Cœurs logiques indépendants par canal : CAN, SW-CAN, K-Line, J1850, etc., mais une seule image firmware de production et un orchestrateur commun.
- Séparation stricte entre API PassThru et logique véhicule ; J2534 expose des canaux physiques/logiques et des capacités, il ne détermine pas les circuits absents.

## 6. Architecture firmware cible

### 6.1 Une image principale multi-protocoles

La version opérationnelle normale embarque :
- boot sécurisé, identité matérielle, contrôle d'intégrité et mise à jour A/B récupérable ;
- service USB et protocole binaire versionné, contrôle de flux et reprise d'erreur ;
- gestionnaire de canaux/sessions, arbitrage des ressources et isolation des clients ;
- pilotes bas niveau associés aux transceivers réellement présents ;
- piles CAN/ISO-TP, UDS, J1979, GMLAN, SW-CAN, K-Line/KWP, J1850, TP2.0 et DoIP selon les capacités matérielles et les jalons ;
- moteur de profils véhicule/ECU, source/version des paramètres, détection et sélection manuelle ;
- annonce de capacités issue de la détection matérielle et des pilotes réellement opérationnels, jamais de flags déclaratifs non implémentés ;
- télémétrie, journalisation, watchdog, arrêt contrôlé et gestion des erreurs par canal.

### 6.2 Modules et profils

Les modules de firmware sont des composants compilés/livrés ensemble ou activés à l'exécution, pas des firmwares exclusifs par marque :
- **CORE** : démarrage, sécurité, alimentation, USB, interprocesseur, gestion des canaux et mises à jour.
- **PHY** : pilote de chaque transceiver physique et contrôle de ligne.
- **LINK/TRANSPORT** : CAN, ISO-TP, K-Line, J1850, TP2.0, DoIP, etc.
- **DIAG** : J1979, UDS et services OEM/GMLAN.
- **OEM PROFILE** : tables et règles de véhicule/ECU sourcées.
- **HOST API** : J2534, API native, ELM/STN, SocketCAN via les composants hôtes adaptés.

Un paquet de marque peut fournir des profils, des tables et des services OEM, sans retirer les protocoles communs. Une image spécialisée ne sera envisagée qu'après mesure des limites mémoire/temps réel ou contrainte contractuelle. Même dans ce cas, elle doit rester multi-protocoles pour le périmètre matériel installé, être installable sans perdre la configuration, et ne jamais être nécessaire pour changer de marque pendant une session.

### 6.3 Coexistence et simultanéité

Le gestionnaire doit :
- ouvrir plusieurs canaux physiques/logiques dans les combinaisons réellement supportées ;
- empêcher deux sessions concurrentes d'émettre sur le même bus sans arbitrage explicite ;
- distinguer canaux indépendants, canaux multiplexés et services partagés ;
- préserver les files RX/TX, filtres, débits et timeouts par canal ;
- ne pas réinitialiser tout le connecteur lorsqu'un canal est fermé ;
- annoncer les limites réelles de simultanéité au client hôte.

SAE J2534-1:2022 définit des combinaisons de communications simultanées entre groupes de protocoles. L'implémentation doit reprendre la version normative ciblée et documenter toute limite de ressources ; elle ne doit pas réduire arbitrairement l'appareil à un seul protocole actif.

## 7. API tierces : qualification séparée

| API / environnement | But | Ne garantit pas |
|---|---|---|
| J2534-1 Windows 32/64 bits | Applications Pass-Thru utilisant les fonctions standard réellement implémentées | GMLAN SW-CAN, TP2.0, CAN-FD ou extensions OEM sans fonctions et matériel correspondants |
| J2534-2 | Extensions standardisées sélectionnées et implémentées | Compatibilité avec toute extension ou tout logiciel constructeur |
| SocketCAN Linux | Outils et logiciels Linux utilisant l'interface CAN du noyau | K-Line/J1850/SW-CAN sans backends et interfaces adaptés ; parité J2534 |
| ELM327/STN | Applications qui attendent réellement le jeu de commandes compatible | Accès à tous les ECU, toutes les fonctions OEM ou tous les protocoles |
| API native CamaroDiag | Capacités avancées et métadonnées propres au produit | Compatibilité automatique avec les logiciels tiers |
| Android USB Host / radio | Connexion directe à l'appareil selon la révision matérielle | Équivalence Windows J2534 ou disponibilité d'une radio non montée |

Chaque combinaison logiciel tiers / OS / version d'API / DLL / firmware / matériel / véhicule doit être recensée et qualifiée. Les logiciels OEM fermés qui exigent un firmware signé, un identifiant fournisseur, un accès en ligne ou une authentification constructeur ne doivent pas être déclarés compatibles sur la seule présence de J2534.

## 8. Répartition des livrables par version CamaroDiag

### 2.1.2 — version actuellement en cours : ne pas bloquer la livraison sur une VCI future

Périmètre applicatif actuel :
- terminer le lot de stabilisation et FlexFuel LFX 2012 déjà prévu dans PR #139 ;
- raccorder l'identité UDS profilée et les preuves au statut FlexFuel (#143) ;
- poursuivre l'autodétection J2534 avec sélection manuelle avancée (#144) ;
- utiliser les transports déjà présents et réellement disponibles ; garder distincts OBD/J1979, CAN brut, UDS et GMLAN ;
- ne pas annoncer que le firmware ESP32-S3/STM32G4 actuel est une VCI de diagnostic : il reste un prototype de découverte/bring-up ;
- ne pas exiger une nouvelle carte, une DLL J2534 CamaroDiagConnector ou le support GMLAN complet pour clôturer 2.1.2 si ces éléments ne sont pas dans les critères de la PR active.

**Livrable Connector 2.1.2 :** documentation de l'architecture cible et des limites, inventaire de compatibilité, contrats et dépendances clairement séparés. Pas de nouveau firmware véhicule prétendument opérationnel, pas de PCB ou de schéma de production inventé. La fonction de diagnostic applicative 2.1.2 continue via les transports déjà pris en charge par le logiciel.

### 2.1.3 — chantier GMLAN

- GMLAN GM sur HS-CAN et SW-CAN selon le véhicule/ECU, avec profils et sources exacts.
- Raccordement des services et fonctions GMLAN à l'application, preuves RX/TX et gestion des sessions.
- Dépendances matérielles identifiées, mais aucun accès physique annoncé avant transceiver et carte qualifiés.
- La décision de séquencement existante #122 place GMLAN après FlexFuel 2.1.2.

### Versions suivantes — VCI universelle et protocoles constructeurs

Ordre de réalisation recommandé, à confirmer par les issues existantes et la priorité réelle :
1. **Socle VCI autonome** : alimentation, protections, USB, MCU(s), HS-CAN, SW-CAN et sécurité des sorties ; schéma, BOM et PCB réellement sourcés.
2. **Firmware multi-protocoles et API hôtes** : gestion multi-canaux, CAN/ISO-TP/UDS/J1979, J2534 Windows et API native Android ; pas de firmware par marque imposé.
3. **Protocoles historiques** : K-Line/ISO 9141/KWP, J1850 VPW/PWM, SCI/UBP et autres familles seulement selon la matrice et les transceivers intégrés.
4. **Extensions OEM** : TP2.0 VW/Audi, fonctions GM, profils Ford et autres marques, DoIP et CAN-FD selon véhicules, APIs et matériels.
5. **Interopérabilité tierce** : GDS2, Tech2Win, SPS2, Techstream, IDS/FDRS, ODIS, Xentry, DiagBox et autres logiciels, chacun qualifié séparément ; aucune garantie universelle.
6. **Banc/programmation** : connecteur séparé, adaptateurs MCU/mémoire, références ECU identifiées, sauvegarde et récupération démontrées avant toute écriture.
7. **Couverture moto** : faisceaux, tensions, réveils et profils spécifiques par constructeur.

Ce découpage s'appuie sur le backlog déjà existant (#80–#93, #90, #92, #93) et ne crée pas une nouvelle PR ni une branche concurrente.

## 9. Conditions de passage conception → matériel → firmware

Avant de figer les composants :
- disposer d'une matrice par véhicule cible et d'une source traçable pour chaque réseau ;
- définir les canaux simultanés requis et les débits/timings ;
- calculer nombre de contrôleurs et transceivers, pins, IRQ, DMA, timers, buffers, RAM/flash et puissance ;
- sélectionner les références exactes sur datasheets fabricants ;
- établir schéma complet, règles de routage, BOM, protections, thermique, alimentation et interverrouillage ;
- revue électrique et PCB, puis prototype isolé sur banc avant tout raccordement véhicule.

Avant d'activer une pile firmware :
- le transceiver correspondant doit être présent, identifié et contrôlé ;
- les états reset/boot/défaut doivent être sûrs ;
- les canaux et sessions doivent être isolés ;
- les capacités publiées doivent découler du matériel et du code actifs ;
- les essais logiciel/banc/vehicle doivent être rapportés séparément.

Aucun test, build, compilation, CI, essai matériel ou ECU n'a été exécuté pour produire cette spécification. Aucun schéma de fabrication ni firmware diagnostic opérationnel n'est déclaré livré.

## 10. Sources techniques consultées

1. SAE J2534-1:2022, protocoles physiques, canaux et communications simultanées :  
   https://www.normsplash.com/FreeDownload/175889317/SAE-J-2534-1-0500-2022-en.pdf
2. SAE J2411, Single Wire CAN Network for Vehicle Applications :  
   https://saemobilus.sae.org/standards/j2411_200002-single-wire-network-vehicle-applications
3. SAE J2819, TP2.0 Vehicle Diagnostic Protocol — certains véhicules VW/Audi :  
   https://saemobilus.sae.org/standards/j2819_201905-tp20-vehicle-diagnostic-protocol
4. Ford IDS/VCM hardware functionality and vehicle protocol matrix :  
   https://www.fordtechservice.dealerconnection.com/vdirs/wds/diagnosticsites/ids/usen/vcm_vmm_usage.asp
5. Toyota TIS — outils de diagnostic et reprogrammation :  
   https://techinfo.toyota.com/techInfoPortal/appmanager/t3/ti?_nfpb=true&_pageLabel=ti_vehicle_reprog
6. Toyota TIS — restrictions et liste des appareils J2534 validés :  
   https://techinfo.toyota.com/techInfoPortal/appmanager/t3/ti?_nfpb=true&_pageLabel=ti_j2534_device
7. Exemple de documentation de service GM pour les réseaux et le DLC d'un véhicule précis (à ne pas généraliser) :  
   https://lemon-manuals.org.ua/Chevrolet/2007/Impala%20V6-3.5L/Repair%20and%20Diagnosis/Powertrain%20Management/Computers%20and%20Control%20Systems/Information%20Bus/Description%20and%20Operation/

Les sources 4, 5 et 6 montrent aussi que l'API ou l'interface annoncée par un fabricant ne remplace pas sa propre qualification du logiciel, de l'appareil et de la fonction.
