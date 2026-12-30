# Rev A4 — décisions d'implémentation et contrats électriques

**Statut :** fermeture des interfaces logiques avant capture schématique. Ce document n'est ni un schéma électrique, ni une netlist CAO, ni une BOM, ni une qualification de sécurité. Les valeurs électriques, MPN finaux, empreintes et caractéristiques thermiques restent à établir sur les fiches techniques exactes.

## 1. Décisions de travail

| Sujet | Décision de travail | Condition avant gel |
|---|---|---|
| Base processeurs temps réel | Deux STM32G474RET6 envisagés ; allocation FDCAN à établir | Confirmer pin-mux, charge, coût, consommation et interconnexion |
| Processeur réseau | ESP32-S3 permanent ; carte Linux optionnelle, interchangeable via connecteur SBC standardisé et adaptateur propre à chaque modèle | Figer connecteur commun, pinout fonctionnel, niveaux 3,3 V, budget d'alimentation, détection et contrat logiciel ; valider chaque adaptateur SBC |
| Module de mode | Un seul slot universel pour la première révision | Vérifier connecteur, cycle d'insertion et déclassement |
| Identification | I²C basse vitesse séparé du bus de données | Définir adresse, pull-ups, timeout et bus bloqué |
| Données base-module | SPI dédié, CS inactif par défaut, READY séparé | Fixer fréquence, longueurs, intégrité, reset et framing |
| Interlock | Permission positive issue d'une chaîne matérielle indépendante | Schéma à deux watchdogs, latch, gates locales et diagnostic de ligne |
| Alimentation | +5V_LOGIC limité au slot ; puissance ECU/VPROG locale au module | Dimensionner courant, protections, chute, thermique et séquencement |
| Premier module | M-OBD-CAN limité au CAN classique HS-CAN | Qualifier PHY, protection DLC et inhibition TX avant extension |
| Extensions | SWCAN, Mid-Speed, J1850, K-Line, DoIP, Bench et Prog sur modules adaptés | Un PHY et un profil documenté par voie |

Le slot unique réduit les chemins de conflit et le coût de la première carte. Il ne ferme pas la mécanique : la référence exacte du connecteur et son brochage physique restent ouverts.

## 2. Contrat inter-MCU

Les STM32G4-A et G4-B sont les contrôleurs temps réel et propriétaires des périphériques de bus automobile qu'ils desservent. Le processeur réseau (ESP32-S3 ou Raspberry Pi selon la variante) orchestre les sessions et transporte les données. Il ne pilote jamais directement les entrées TXD, les gates de PHY, les rails ECU ou les sorties de programmation.

| Signal | Sens | Règle |
|---|---|---|
| CD_SPI_SCK | Processeur réseau → STM32G4-A | Horloge maître ; fréquence à fixer après marge de timing |
| CD_SPI_MOSI | Processeur réseau → STM32G4-A | Commandes et configuration versionnées |
| CD_SPI_MISO | STM32G4-A → processeur réseau | Réponses et télémétrie |
| CD_SPI_CS_N | Processeur réseau → STM32G4-A | Rappel externe inactif ; transaction bornée |
| CD_SPI_READY | STM32G4-A → processeur réseau | Réponse disponible, jamais permission TX |
| G4_LINK_SPI_* | STM32G4-A ↔ STM32G4-B | Liaison point à point versionnée, débit et latence à calculer |
| NET_HEARTBEAT | ESP32/Pi → superviseur | Surveillance indépendante du processeur réseau |
| G4A_HEARTBEAT | STM32G4-A → superviseur | Surveillance indépendante du G4-A |
| G4B_HEARTBEAT | STM32G4-B → superviseur | Surveillance indépendante du G4-B |
| SAFETY_OK | Interlock → MCU | Retour d'état uniquement, jamais sortie d'autorisation |

Le prototype firmware partagé interprocessor_link.h est un paquet de diagnostic Ping/Status de 16 octets. Il ne constitue pas le protocole produit : il n'encode ni commande de bus, ni identité de module, ni état d'interlock, ni version négociée. Ne pas étendre ses opcodes pour autoriser une émission avant définition du contrat complet et de sa machine d'états.

Le contrat produit devra inclure au minimum : magic, version majeure/mineure, type, longueur, séquence, identifiant de session, opcode, statut, charge utile bornée, CRC, délais, règles de répétition et rejet des messages hors session. CRC protège contre la corruption accidentelle ; il ne fournit ni authentification ni autorisation de sécurité.

## 3. Contrat base-module

Le brochage logique Rev A3 est conservé comme proposition, avec les restrictions suivantes :

- +5V_LOGIC n'alimente que l'électronique logique du module, avec limitation de courant côté base.
- Aucun VBAT véhicule, VCC ECU, VPROG ou rail de programmation ne passe par le fond de panier.
- SAFE_PERMIT est une permission matérielle active uniquement lorsque toute la chaîne de surveillance est saine ; le module possède sa gate locale.
- MODULE_ENABLE ne peut pas bypasser SAFE_PERMIT.
- FAULT_N ouvert, court-circuité ou incohérent ne peut jamais être interprété comme un état autorisé.
- MODULE_PRESENT_N ouvert signifie absent ; le retrait entraîne inhibition matérielle avant toute déconnexion de puissance.
- L'identification et la lecture du descripteur sont possibles avec les sorties maintenues inhibées.
- Les domaines analogiques sont tamponnés, limités et référencés localement avant de traverser le connecteur.

Le descripteur doit déclarer fabricant, famille, révision matérielle, révision protocole, capacités physiques, plages électriques, courant maximal, version firmware module et identifiant de profil. Une capacité annoncée n'est utilisable que si le firmware possède le pilote correspondant et si la cible documentée l'autorise.

## 4. Séquence de démarrage et changement de module

1. Maintenir SAFE_PERMIT=0, MODULE_ENABLE=0, tous les CS inactifs et toutes les gates TX/programmation coupées.
2. Vérifier les rails logiques, les superviseurs, les retours de défaut et l'absence de tension résiduelle dangereuse.
3. Lire la présence puis l'identité du module sans activer ses sorties.
4. Vérifier les versions de protocole et le descripteur contre les capacités prises en charge.
5. Activer uniquement l'alimentation logique limitée du slot ; lire statut et mesures de diagnostic.
6. Charger le profil de mode et de cible ; vérifier sa compatibilité avec le matériel détecté.
7. N'autoriser une session de communication qu'après admission logicielle et retour matériel cohérent. La permission TX reste contrôlée par le chemin indépendant.
8. En arrêt : révoquer d'abord la permission matérielle, demander la haute impédance, attendre la quiescence, vérifier les retours puis désactiver le module.
9. Toute perte heartbeat, erreur de bus, timeout, incohérence d'identité, brownout, retrait ou échec de coupure verrouille le système en état inhibé jusqu'à récupération explicite.

Aucun réarmement automatique après perte USB, reset MCU, reprise de courant ou reconnexion de module.

## 5. Contrat d'alimentation

Les rails sont séparés par fonction :

- VBAT_IN : entrée automobile protégée, réservée au module OBD et à son convertisseur local.
- +5V_LOGIC : alimentation logique de la base et du slot, courant limité.
- +3V3_LOGIC : régulation logique locale, découplage par domaine.
- ECU_SUPPLY : rail de banc créé localement sur M-BENCH, mesuré et limité.
- VPROG : sortie de programmation créée localement sur M-PROG, désactivée matériellement au repos.

Les masses et éventuelles isolations sont définies par module. Ne pas relier arbitrairement masse USB, masse véhicule, masse de programmation et masse de banc. Les protections contre inversion, surtension, transitoires, ESD, court-circuit, surtempérature et retour d'énergie doivent être dimensionnées sur le domaine concerné.

Aucune tension de programmation n'est universelle. Les rails et séquences de M-PROG sont liés à un profil de cible précis, à sa documentation fabricant et à un adaptateur identifié.

## 6. Première carte et limites de périmètre

La première révision produit doit rester volontairement limitée :
- base ESP32-S3 + STM32G474 ;
- supervision et interlock matériel ;
- un slot de module ;
- M-OBD-CAN avec une seule voie HS-CAN classique ;
- connecteur J1962 et protection de la voie selon schéma documenté ;
- USB hôte et diagnostic local ;
- aucun DoIP, J1850, SWCAN, Mid-Speed, K-Line, Bench ou VPROG sur la première carte si ces fonctions ne sont pas entièrement dimensionnées.

Cette réduction est une stratégie de fabrication, pas une restriction logicielle arbitraire : les fonctions seront exposées lorsqu'un module adapté et son pilote sont réellement présents.

## 7. Critères d'entrée en capture KiCad

La capture ne peut commencer que lorsque les éléments suivants sont déterminés par des sources fabricant :
- référence exacte de chaque MCU/module et boîtier ;
- pinout réconcilié entre les deux STM32G474, le processeur réseau retenu et les signaux d'interlock ;
- référence exacte du connecteur et vue d'accouplement ;
- références des régulateurs, superviseurs, gates et PHY ;
- plage d'entrée, courants, dissipation et protections de chaque rail ;
- niveaux logiques et états au reset/hors tension ;
- brochage et caractéristiques du connecteur J1962 ;
- règles de séparation, retour de courant, largeur de piste et clearance ;
- symboles et empreintes provenant des bibliothèques fabricants ou vérifiés sur les dessins mécaniques.

Une empreinte non vérifiée, un numéro de pad déduit d'un schéma générique ou un MPN simplement candidat ne peut pas être utilisé pour publier un PCB de fabrication.

## 8. Livrables après cette baseline

1. Schéma hiérarchique KiCad de la base commune et du module M-OBD-CAN.
2. Table de nets issue de la capture, incluant rails, retours, interlocks et connecteurs.
3. BOM sourcée avec MPN exact, boîtier, quantité, alternatives et statut d'achat.
4. PCB avec contraintes de placement/routage, plans de masse et règles de fabrication.
5. Firmware commun : découverte, framing, version négociée, supervision, profils et état sûr.
6. Firmware STM32 : pilotes physiques du module installé et ordonnanceur de transport.
7. Fichiers fabrication/assemblage et procédure de programmation des deux MCU.

**État :** cette baseline fixe le contrat de travail ; aucun schéma KiCad, PCB routé, ERC/DRC, build firmware ou validation électrique n'est revendiqué.


## 9. Évolution vers deux contrôleurs temps réel

La base de travail évolue vers deux STM32G474RET6 et un ESP32-S3 permanent, sous réserve de l'étude de pin-mux et de charge. Le processeur réseau ne devient pas une variante SBC : l'ESP32-S3 reste présent dans toutes les configurations et conserve le broker, la connectivité directe Android/PC et l'arbitrage des sessions. Une SBC Linux ARM ou x86-64 est une extension optionnelle reliée uniquement à l'ESP32-S3.

La liaison G4-A ↔ G4-B doit être point à point, bornée, versionnée et supervisée. Une perte de l'un des contrôleurs inhibe les voies qu'il possède ; aucun réarmement automatique. Le détail des variantes, des flux, des contraintes DoIP et des questions encore ouvertes figure dans [l'étude dédiée](rev-a4-dual-stm32g4-network-processor-study.md).


## 10. Connectivité hôte directe et extension Linux optionnelle

La configuration à poursuivre est **2 × STM32G4 + ESP32-S3**, avec une **carte Linux optionnelle et interchangeable** (ARM32/armhf, ARM64 ou x86-64) comme pont logiciel. La première plateforme de référence pour l'adaptateur interchangeable est Raspberry Pi 2 Model B / Raspberry Pi 3 Model B/B+ ; les autres SBC restent prises en charge au moyen d'adaptateurs propres à leurs brochages. L'ESP32-S3 assure la connectivité directe Android/PC et le broker vers les STM32G4. La carte Linux héberge le pont natif et ses services ; elle peut être absente sans supprimer la connectivité Android/PC directe. Voir [l'étude comparative des plateformes Linux](rev-a4-linux-host-platforms.md).

Exigences hôte :
- Android doit se connecter directement au connecteur, sans PC, Pi, routeur externe ni adaptateur intermédiaire.
- USB-C : le connecteur expose une interface USB périphérique utilisable par Android en mode USB OTG/Host ; rôle CC, alimentation, protection ESD, permissions Android et classe/protocole USB restent à spécifier.
- Wi-Fi : l'ESP32-S3 doit pouvoir fournir un point d'accès local sécurisé (SoftAP) pour une connexion Android sans routeur.
- PC : connexion USB directe conservée.
- BLE : appairage/provisionnement ou commandes légères uniquement, sauf mesure démontrant son aptitude au flux diagnostic.
- Un seul contrôleur de diagnostic actif à la fois entre Android, PC et module Linux, sauf futur mode observateur explicitement limité.

USB et Wi-Fi doivent partager un protocole applicatif versionné et borné : négociation de version/capacités, session, framing, taille maximale, séquence, statut, CRC, délais, contrôle de flux et rejet des messages hors session. Le réseau utilise des identifiants uniques par appareil ; aucun mot de passe partagé par défaut. L'application Android ne commande jamais directement les broches TXD ou les gates : toutes les demandes passent par les STM32G4 et restent soumises à l'interlock matériel.

Rôle du module Raspberry Pi :
- services Linux, stockage, outils et passerelle avancée ;
- extension DoIP uniquement avec interface MAC exploitable et PHY automobile 100BASE-T1, couplage et protections adaptés ;
- aucune dépendance du diagnostic de base envers le Pi ; son absence, son retrait ou son plantage ne doit pas interrompre le chemin Android USB/Wi-Fi ni modifier l'état sûr des bus.

Ne pas considérer un Pi 3B/2B/1B comme substitut USB-device direct sans validation spécifique : les ports USB-A standard de ces cartes sont des ports hôtes. Le Pi 3B peut être étudié pour un point d'accès Wi-Fi, mais le mode AP, la sécurité et la stabilité doivent être vérifiés ; les Pi 2B/1B/B+ nécessitent un adaptateur Wi-Fi externe s'ils doivent fournir ce service. Le Pi n'est donc pas retenu comme remplaçant automatique de l'ESP32-S3.

La configuration produit proposée devient :
1. **Base autonome** : 2 × STM32G4 + ESP32-S3 — diagnostic courant, Android USB-C/Wi-Fi direct et PC USB.
2. **Extension Linux** : base + module Raspberry Pi — outils et services Linux.
3. **Extension DoIP** : base + module Linux + interface 100BASE-T1 dédiée — uniquement après sélection et validation du PHY et de son adaptation.

Détails et points de validation : [connectivité Android directe et module Linux/DoIP optionnel](rev-a4-android-connectivity-and-optional-linux-module.md). Le connecteur et le brochage fonctionnel communs à toutes les SBC sont décrits dans [la spécification du connecteur hôte SBC interchangeable](rev-a4-sbc-host-connector-spec.md).


## 11. Pont Linux SBC — rôle et portabilité

Une SBC Linux interchangeable est prévue comme **pont Linux CamaroDiag**, sans modèle de fabricant imposé. Elle exécute les outils Linux natifs, assure les services de passerelle et peut héberger les fonctions Linux avancées. DoIP reste une capacité supplémentaire qui exige une interface Ethernet automobile 100BASE-T1 dédiée.

La matrice logicielle cible déjà prévue est :
- `armhf` : ARM 32 bits / ARMv7 hard-float ;
- `arm64` : ARM 64 bits ;
- `amd64` : Linux x86-64.

Les paquets Linux CLI et GUI font partie de la distribution unifiée prévue. Le pont natif C++20 et ses instructions de construction/paquetage existent déjà dans `connectors/host/linux-native/README.md`. Le périmètre actuel est encore partiel : ne pas confondre compilation/paquetage avec parité fonctionnelle complète ou validation de chaque SBC.

Répartition :
- ESP32-S3 : connectivité directe Android USB-C/Wi-Fi et point d'entrée de la base autonome ;
- STM32G4-A/B : bus physiques, temps réel et contrôle des interfaces ;
- SBC Linux : pont Linux ARM32/ARM64 ou amd64 et services Linux, raccordé uniquement à l'ESP32-S3 par le connecteur hôte standard ;
- PC : pont Linux amd64 ou outils Windows, connexion directe conservée.

La SBC peut fonctionner comme hôte externe dès le prototypage ; son intégration dans le boîtier n'est pas une condition de fonctionnement de la base Android autonome.


## 12. Liaison de la SBC Linux à la base

Toute SBC prise en charge doit rejoindre l'ESP32-S3 par le même connecteur hôte et le même brochage fonctionnel. Le candidat de transport est un UART 3,3 V full-duplex avec RTS/CTS ; le backend série Linux actuel reste USB CDC et ne réalise pas encore cette liaison GPIO UART. Les broches physiques, le débit, les protections et l'alimentation doivent être fermés avec la fiche de connecteur et les adaptateurs de chaque modèle.

La SBC ne se raccorde jamais comme second maître SPI aux STM32 et ne commande aucune gate ou permission matérielle. Android, PC et SBC sont arbitrés par l'ESP32 ; une seule session maître de diagnostic est admise. La panne ou l'absence de la SBC ne doit pas affecter le chemin Android/USB/Wi-Fi de la base.

Détails : [interconnexion du pont Linux](rev-a4-linux-bridge-interconnect.md) et [spécification du connecteur hôte SBC interchangeable](rev-a4-sbc-host-connector-spec.md).
