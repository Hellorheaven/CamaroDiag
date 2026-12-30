# Rev A4 — plateforme modulaire à base commune ESP32-S3 + STM32G4

**Statut : étude d'architecture de référence à discuter.** Cette proposition remplace l'hypothèse actuelle de deux architectures séparées (MVP ESP32-S3 seul et voie STM32G4 alternative) par une plateforme cible commune à deux contrôleurs permanents et des modules électroniques interchangeables. Elle ne constitue ni un schéma électrique, ni une BOM, ni une validation de compatibilité véhicule.

## 1. Réorientation de l'architecture

Le produit doit être pensé comme **une base universelle reconfigurable**, et non comme trois appareils autonomes ou trois conceptions qui se concurrencent.

La base contient en permanence :
- un ESP32-S3, responsable de l'interface hôte, USB, Wi-Fi/Bluetooth éventuel, gestion des sessions, mise à jour et orchestration ;
- un STM32G4, responsable des temps réels, des contrôleurs de bus, de l'ordonnancement déterministe des échanges et de la commande des interfaces physiques ;
- une alimentation logique commune protégée, la supervision, le stockage de configuration et le contrôleur du fond de panier ;
- une ou plusieurs baies de modules, avec détrompage, identification et inhibition matérielle des sorties.

Les modules adaptés au mode de travail sont installés sur cette base. La base conserve les mêmes fonctions communes ; le module apporte les circuits physiques, protections, connecteurs et mesures spécifiques à la cible.

**Principe important :** changer de mode ne doit pas obligatoirement imposer de reflasher les deux MCU. Le choix normal est une configuration de mode chargée à l'exécution. Des images firmware spécialisées peuvent néanmoins être distribuées et installées lorsque l'évolution du pilote bas niveau l'exige. Le bootloader, le mécanisme de récupération et le contrat de communication inter-MCU restent communs.

## 2. Répartition permanente des rôles

| Bloc permanent | Responsabilité | Ne doit pas faire |
|---|---|---|
| ESP32-S3 | USB/PC, réseau, API hôte, UI de configuration, gestion des sessions, mises à jour et journaux | piloter directement une broche véhicule ou une sortie de programmation |
| STM32G4 | temps réel, CAN/FDCAN, ordonnanceur transport, contrôle des transceivers, mesures rapides et séquences matérielles | décider seul qu'une cible ECU est compatible ou autoriser une opération risquée |
| Supervision matérielle | watchdogs indépendants, défauts, permission positive, coupure des sorties | dépendre d'une GPIO ou d'un paquet USB pour rester en sécurité |
| Fond de panier | alimentation logique limitée, identification, données, états, interlock | transporter indistinctement VBAT, alimentation ECU et tensions de programmation |
| Module enfiché | adaptation électrique et physique propre au mode/protocole | élargir ses capacités au-delà de son descripteur matériel et du profil cible |

Le lien ESP32 ↔ STM32 doit être versionné, avec détection de perte de communication, contrôle d'intégrité et états explicites. Le STM32 doit pouvoir inhiber les sorties sans coopération de l'ESP32. L'ESP32 doit pouvoir constater et journaliser un défaut, mais ne pas pouvoir neutraliser la coupure matérielle.

## 3. Modes de fonctionnement et modules

Les trois modes actuels restent les trois familles principales. Ils deviennent des **configurations de la même base**.

### Mode 1 — OBD véhicule

Module principal : **M-OBD**.
- connecteur J1962 et protections automobiles ;
- voies physiques installées selon le périmètre réellement retenu : HS-CAN, SWCAN, autres CAN, K-Line/L-Line, J1850 VPW/PWM et Ethernet/DoIP si la révision les prend en charge ;
- sélection de voie break-before-make, état haute impédance au repos, mesure et interlock TX propres à chaque PHY ;
- aucun signal de programmation mémoire et aucune alimentation de puce ne doivent être routés vers le DLC.

Le module peut être décliné en sous-versions : M-OBD-CAN pour un premier ensemble CAN, puis M-OBD-MULTI pour les autres PHY. Cela évite de payer et d'assembler tous les protocoles dès le premier prototype.

### Mode 2 — BENCH ECU fermé

Module principal : **M-BENCH**, avec faisceau/adaptateur ECU propre à la cible.
- connexion au(x) connecteur(s) externe(s) du calculateur déposé, boîtier fermé ;
- alimentation ECU de banc commutée, limitée et mesurée séparément ;
- lignes wake/ignition uniquement si le brochage documenté du calculateur les exige ;
- transceivers de communication nécessaires à la cible ;
- contrôle du faisceau et détrompage propres à la référence ECU.

Ce mode n'est pas le mode OBD véhicule : le faisceau, les rails d'alimentation et les conditions électriques sont différents. Il ne donne pas accès par magie aux broches internes de mémoire.

### Mode 3 — Banc d'essai / programmation

Module principal : **M-PROG**, complété par des adaptateurs de cible.
- alimentation cible programmable, limitée en courant et mesurée ;
- interfaces disponibles selon le matériel effectivement installé : SPI, I²C, Microwire, UART/BSL, SWD, JTAG/Nexus, BDM, ISP ou autres interfaces prouvées pour la cible ;
- buffers tri-state, adaptation de niveaux, isolation et prévention de contention ;
- adaptateurs dédiés : ZIF, clips, pogo-pins, nappes ou faisceaux de carte.

Les clips, ZIF, pogo-pins et adaptateurs BOOT/BDM/JTAG/SWD/BSL/ISP sont des accessoires de M-PROG, pas des appareils principaux supplémentaires. Aucun brochage, niveau électrique ou ordre de programmation n'est générique : chaque adaptateur doit être lié à une cible et à une documentation vérifiées.

## 4. Modules additionnels possibles

Les trois familles ci-dessus constituent le socle, mais l'architecture doit permettre d'ajouter sans refaire la base :
- **M-ETH/DOIP** si Ethernet automobile nécessite une alimentation, un PHY ou une isolation qui justifie un module distinct ;
- **M-POWER** si les besoins de puissance de banc ECU dépassent ce qu'un module BENCH raisonnable peut intégrer ;
- **M-LEGACY** si les interfaces J1850 ou autres protocoles historiques nécessitent une électronique dédiée ;
- **M-MEASURE** pour des mesures isolées supplémentaires, si elles sont utiles et ne peuvent pas être intégrées proprement aux modules concernés.

Ces modules ne sont pas décidés d'avance. Un module séparé n'est créé que si la séparation améliore réellement la sécurité, le coût, la réparabilité, l'évolutivité ou l'assemblage.

## 5. Emplacements et interconnexion

L'étude doit comparer deux formes mécaniques :
1. **Un slot universel**, un seul module de mode enfiché à la fois. C'est la solution la plus simple pour éviter les conflits électriques et réduire le coût du fond de panier.
2. **Plusieurs slots spécialisés**, par exemple un slot communication et un slot puissance/programmation. Cette solution permet de combiner des modules, mais exige une matrice d'interverrouillage et une prévention des conflits beaucoup plus élaborées.

Point de départ recommandé pour le prototype : un seul slot de module de mode, plus des adaptateurs passifs/câbles spécifiques en aval. Ne retenir plusieurs slots qu'après avoir démontré un besoin concret de fonctionnement simultané.

Le fond de panier doit séparer au minimum :
- alimentation logique basse puissance ;
- bus de contrôle/identification ;
- lignes de données rapides nécessaires ;
- permission matérielle et retour de défaut ;
- mesures analogiques protégées ;
- domaines d'alimentation cible, qui restent locaux au module sauf architecture de puissance expressément dimensionnée.

Le connecteur exact, son nombre de contacts, son courant admissible, son détrompage et son cycle d'insertion restent à étudier avant le pinout. Aucun rail VBAT, ECU ou VPROG ne doit être ajouté au connecteur sur la seule base d'une commodité de câblage.

## 6. Firmware : une plateforme, des profils

Le logiciel embarqué est organisé en couches communes :

1. **Bootloader et récupération** : images signées, versionnées, mécanisme de retour à une image valide ; récupération séparée pour ESP32 et STM32.
2. **Firmware de base ESP32** : API hôte, USB/réseau, orchestration, inventaire des modules, journaux et mises à jour.
3. **Firmware temps réel STM32** : pilotes de contrôleurs, ordonnanceur de transports, contrôle des PHY et mesures.
4. **Pilotes de modules** : initialisation, identification, capacités, limites et diagnostics du module enfiché.
5. **Profils de mode** : OBD, BENCH ou PROGRAMMATION ; ils activent uniquement les pilotes et fonctions déclarés disponibles.
6. **Profils de cible** : véhicule/ECU/mémoire exacts, brochage, alimentation, protocole et limites documentés. Le profil cible ne peut jamais inventer une capacité absente du matériel.

Au démarrage, la base identifie le module, vérifie les versions firmware/protocole, récupère son descripteur, puis calcule les capacités utilisables comme intersection entre :
- matériel réellement détecté ;
- pilotes présents dans les firmwares ;
- profil de mode choisi ;
- profil de cible documenté.

Un module inconnu, une version incompatible ou une déclaration incohérente entraîne un état inhibé. Le changement de mode arrête d'abord les échanges, coupe les sorties, invalide la session et vérifie l'état sûr avant de charger le nouveau profil.

### Faut-il reflasher le firmware à chaque changement de mode ?

Non, pas dans le fonctionnement normal. Il vaut mieux conserver un firmware commun et sélectionner un profil de mode. Reflasher à chaque changement serait lent, fragile et augmenterait les risques d'interruption.

Le flash d'un firmware spécifique reste pertinent pour :
- ajouter un pilote bas niveau qui n'existe pas dans l'image courante ;
- corriger une incompatibilité de protocole ;
- mettre à jour indépendamment le contrôleur concerné.

La mise à jour doit être atomique ou récupérable, avec compatibilité de versions explicite entre ESP32, STM32 et modules. Le choix OBD/BENCH/PROGRAMMATION ne doit jamais être un simple changement de firmware qui contourne les interlocks.

## 7. Sécurité matérielle commune et locale

La base possède une chaîne de supervision indépendante. Chaque module conserve sa propre coupure locale près des transceivers, buffers ou alimentations cibles.

Conditions minimales :
- aucune émission pendant reset, démarrage, identification ou changement de module ;
- permission matérielle positive, inactive par défaut ;
- watchdogs indépendants pour les contrôleurs présents ;
- défaut mémorisé jusqu'à réarmement local explicite ;
- retrait de module détecté et sorties coupées ;
- absence d'alimentation ou fil ouvert ne doit jamais se transformer en état « autorisé » ;
- alimentations ECU et VCC de programmation commutées localement, mesurées et limitées ;
- aucun réarmement automatique après perte USB, redémarrage ou reconnexion.

Les superviseurs et gates précédemment étudiés restent des candidats de conception, mais leur sélection ne doit pas figer prématurément l'architecture des modules.

## 8. Stratégie de réalisation recommandée

Le développement matériel doit suivre une seule architecture cible, par incréments compatibles :

1. **Base commune V1** : ESP32-S3 + STM32G4 présents, alimentation logique, communication inter-MCU, supervision, connecteur de module et identification. Le premier module reste simple.
2. **M-OBD-CAN** : premier module véhicule, un canal CAN classique réellement exploitable ; extension aux autres CAN/GM ensuite selon les besoins et ressources.
3. **M-BENCH** : alimentation ECU de banc et faisceau documenté pour une cible précise, sans programmation mémoire.
4. **M-PROG** : alimentation cible et premier adaptateur de mémoire/MCU précisément documenté.
5. Modules complémentaires uniquement si un protocole ou une fonction justifie une carte distincte.

Le MVP ESP32-S3 seul précédemment décrit devient alors un prototype de validation de composants ou une étape de bring-up, pas une architecture produit concurrente à maintenir séparément. La voie STM32G4 cesse d'être une « alternative » : elle devient le contrôleur temps réel permanent de la base commune.

## 9. Décisions encore ouvertes

- ESP32-S3 et STM32G4 exacts, boîtiers et cartes de développement versus PCB de base ;
- nombre de slots et connecteur ;
- bus fond de panier (SPI, I²C d'identification, GPIO d'état, ADC) et limites de débit ;
- contrôleur de puissance et domaines d'alimentation ;
- quels PHY placer dans M-OBD-CAN initial et lesquels réserver aux modules futurs ;
- politique de firmware commun, versions et récupération ;
- coût cible réaliste de la base complète et des modules séparés.

**Aucun choix de broche, tension, courant, connecteur, MPN, séquence ECU ou protocole non documenté n'est figé ici.** Cette étude réoriente les documents Rev A2/A3 ; elle ne prétend pas que les cartes existantes sont déjà compatibles avec cette nouvelle architecture. Aucun schéma fabricable, build, test, CI ou essai matériel n'a été réalisé.
