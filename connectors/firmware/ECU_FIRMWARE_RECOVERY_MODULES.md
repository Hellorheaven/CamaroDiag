# CamaroDiagConnector — architecture des trois voies de restauration ECU

## Décision de référence

La restauration et la programmation du firmware ECU reposent sur **trois voies principales distinctes**, raccordées à la même base CamaroDiagConnector :

1. **OBD véhicule** — accès depuis la prise diagnostic J1962 du véhicule.
2. **BENCH ECU fermé** — accès au calculateur déposé, boîtier fermé, par ses connecteurs externes d'origine et un faisceau dédié.
3. **BANC D'ESSAI / PROGRAMMATION** — accès sur établi aux mémoires, pastilles et interfaces internes accessibles, au moyen d'adaptateurs dédiés.

Cette organisation est la référence. Les clips, pinces, pogo-pins, supports ZIF, EEPROM ISP, BOOT/BAM, BDM, JTAG/Nexus, SWD et autres interfaces sont des **adaptateurs ou sous-interfaces de la troisième voie**, pas des voies principales supplémentaires.

Les trois voies partagent la base, la gestion de session, les protections communes, l'identification de cible, la journalisation et les rapports. Elles ne partagent pas leurs brochages, tensions, transceivers ni séquences d'accès. Aucun accès n'est universel et aucune capacité ne doit être annoncée sans preuve propre à la cible.

## 1. Base commune CamaroDiagConnector

La base comprend :
- le contrôleur hôte et le firmware principal ;
- la liaison USB native vers Android et, séparément, les transports sans fil autorisés pour les fonctions non destructives ;
- le protocole de commande/données versionné entre l'application et le boîtier ;
- un emplacement modulaire détrompé et verrouillable ;
- l'identification matérielle et la révision du module inséré ;
- la gestion de session, les états sûrs, les journaux et les rapports ;
- une permission matérielle indépendante pour toute sortie pouvant transmettre ou alimenter une cible.

La base ne doit pas appliquer directement une tension de programmation sur un connecteur de module. La commutation et la limitation de l'alimentation cible appartiennent au module qui connaît la nature de la cible et sa plage électrique.

### Contrat logique commun base ↔ module

Le brochage physique reste à sélectionner après choix du connecteur et des composants. Le contrat fonctionnel réserve les signaux suivants :

| Signal logique | Sens | Fonction |
|---|---|---|
| MODULE_ID | module → base | Identité, révision et classe du module ; valeur invalide = refus |
| MODULE_PRESENT | module → base | Détection mécanique/électrique de présence |
| MODULE_DATA | bidirectionnel | Canal de commande et données versionné |
| MODULE_ENABLE | base → module | Autorisation de fonctionnement non destructive |
| SAFE_PERMIT | base → module | Permission matérielle indépendante, inactive par défaut |
| FAULT_N | module → base | Défaut verrouillant la session et coupant les sorties |
| TARGET_VSENSE | module → base | Mesure de tension cible, si ce domaine existe |
| TARGET_ISENSE | module → base | Mesure de courant cible, si ce domaine existe |
| LOGIC_SUPPLY / GND | base → module | Alimentation logique limitée et référence définie |

Ce tableau est un **contrat de signaux**, pas encore un pinout. Le transport de données (SPI ou autre), le connecteur, le nombre de contacts, les niveaux, les protections et les composants seront arrêtés dans le schéma Rev A3 après vérification des contraintes de chaque module.

Règles impératives :
- insertion/retrait uniquement session arrêtée, sorties désactivées et alimentation cible coupée ;
- SAFE_PERMIT doit être généré par une chaîne matérielle indépendante du logiciel principal ; un GPIO MCU seul n'est pas une sécurité suffisante ;
- absence, incohérence d'identité, défaut, timeout ou mesure hors plage ⇒ sorties désactivées et session invalidée ;
- aucun hot-plug ;
- aucune alimentation cible commune non contrôlée entre OBD, BENCH et banc d'essai ;
- les domaines USB/logique, alimentation automobile, alimentation ECU et programmation mémoire restent séparés selon les besoins du module.

## 2. Voie 1 — OBD véhicule (prise J1962)

### Fonction
Connexion au véhicule par la prise diagnostic standard, sans déposer ni ouvrir le calculateur. Cette voie utilise les réseaux et services effectivement accessibles depuis le DLC.

### Sous-ensembles matériels
- fiche J1962 et câblage documenté des lignes utilisées ;
- transceivers automobiles correspondant aux bus réellement implémentés ;
- protections contre ESD, inversion, transitoires, courts-circuits et erreurs de câblage ;
- sélection de voie break-before-make et état haute impédance au repos ;
- mesure de la tension d'entrée et surveillance de l'alimentation ;
- interlock TX matériel indépendant.

### Logiciel
- identification du véhicule et des calculateurs accessibles ;
- diagnostic et lecture des données ;
- détection d'une procédure de reprogrammation externe uniquement si documentée pour l'ECU exact ;
- sauvegarde préalable si une méthode de lecture complète est réellement disponible ;
- transfert et vérification uniquement avec une procédure OEM/bootloader confirmée.

UDS/ISO-TP, KWP ou une API J2534 ne constituent pas, à eux seuls, une preuve qu'un ECU peut être sauvegardé ou flashé par OBD. Une lecture diagnostique, une modification ciblée de paramètres et une restauration complète du firmware sont trois opérations distinctes.

## 3. Voie 2 — BENCH ECU fermé (connecteurs externes)

### Fonction
Connecter le calculateur déposé, **sans ouvrir son boîtier**, par son ou ses connecteurs externes d'origine. Le faisceau BENCH reproduit les connexions électriques nécessaires à son démarrage et à sa communication sur établi.

Cette voie est différente de la prise OBD véhicule : elle peut exposer des alimentations, réveils et réseaux directement au connecteur ECU, selon la documentation de la référence visée.

### Sous-ensembles matériels
- faisceau adaptateur dédié à une référence et une révision ECU identifiées ;
- connecteurs mâle/femelle détrompés et verrouillables ;
- alimentation de banc réglable dans les seules plages documentées, limitée en courant et mesurée ;
- commutation séparée des alimentations permanentes, après-contact et réveils lorsqu'ils existent ;
- transceivers pour les réseaux réellement câblés sur le connecteur ECU ;
- protections individuelles, détection d'inversion, court-circuit et surintensité ;
- coupure matérielle d'urgence et mesure de tension/courant.

### Parcours
1. choisir le profil ECU et la révision du faisceau ;
2. afficher le brochage complet avec provenance de chaque broche ;
3. vérifier la correspondance du faisceau avant toute alimentation ;
4. contrôler les rails et la limite de courant ;
5. alimenter l'ECU selon la séquence propre au profil ;
6. identifier l'ECU et les services réellement disponibles ;
7. effectuer diagnostic, lecture ou reprogrammation uniquement si la méthode externe est démontrée ;
8. couper les alimentations selon une séquence documentée et produire le rapport.

**Aucun brochage, ordre de réveil, tension ou courant générique n'est imposé.** Chaque faisceau doit être construit à partir d'une documentation fiable et contrôlé broche par broche. Le boîtier reste fermé ; cette voie ne donne pas accès aux pastilles internes ni aux mémoires qui ne sont pas exposées par les connecteurs.

## 4. Voie 3 — BANC D'ESSAI / PROGRAMMATION mémoire et MCU

### Fonction
Intervenir sur établi lorsque les deux voies externes ne donnent pas accès à la zone mémoire ou à l'interface requise. Selon la cible, cela peut nécessiter l'ouverture du calculateur, l'accès à des points de test, une connexion directe à un composant ou un adaptateur de programmation dédié.

Cette voie regroupe les sous-familles suivantes :

| Sous-famille / adaptateur | Cibles | Remarques |
|---|---|---|
| EEPROM série | I²C 24xx, SPI 25xx, Microwire 93xx | Référence, organisation, tension et protection identifiées avant lecture/écriture |
| Flash série | NOR SPI et autres familles documentées | Algorithme, taille de page/secteur et effacement propres au composant |
| Contacts directs | clips SOIC, pogo-pins, fils, pinces adaptées | Adaptateur spécifique ; éviter les pinces crocodile sur pattes CMS fines |
| Supports | ZIF et adaptateurs SOIC/TSSOP | Pour composants déposés ou montages validés |
| Interfaces MCU | BOOT/BAM, BDM, JTAG/Nexus, SWD, BSL, ISP | Dépend du MCU, de sa révision, des broches exposées et des protections |
| Interfaces spécifiques | protocoles de programmation constructeur documentés | Pilote et adaptateur propres à la famille cible |

Les termes BOOT/BAM, BDM, JTAG/Nexus, SWD, BSL et ISP ne désignent pas un brochage commun. Chaque adaptateur doit déclarer sa cible, ses lignes, niveaux logiques, tension de référence, reset/boot éventuels et limites de fonctionnement.

### Matériel
- contrôleur de programmation compatible avec l'interface choisie ;
- buffers et convertisseurs de niveau adaptés à la cible ;
- sélection de tension documentée et mesurée, avec limitation de courant ;
- isolation du bus hôte lorsque nécessaire ;
- protections ESD, inversion, surintensité et contention ;
- support ZIF, clip ou faisceau spécifique ;
- coupure indépendante et état haute impédance au repos.

Le 12 V automobile ne doit jamais être appliqué à une broche de mémoire ou de logique. Une programmation in-circuit n'est permise que si l'alimentation et les bus concurrents sont maîtrisés ; sinon le composant doit être isolé ou déposé selon une procédure documentée.

## 5. Contrat logiciel commun

Les pilotes propres aux trois voies implémentent une interface commune sans masquer leurs différences :

- RecoveryModuleDescriptor : ID, révision, type de voie, adaptateurs installés, capacités et plages électriques ;
- RecoveryTargetIdentity : type de cible (ECU, MCU, mémoire), référence exacte, révision et provenance ;
- RecoveryCapabilityReport : opérations permises, preuves, limites et zones inaccessibles ;
- RecoveryPowerController : alimentation, limite de courant, mesures, séquence et coupure ;
- RecoveryTransport : transport spécifique avec délais, erreurs et annulation ;
- FirmwareImage : origine, format, taille, cible compatible, empreinte et métadonnées ;
- RecoverySession : état, progression, journal persistant, annulation et verrouillage ;
- RecoveryVerificationReport : sauvegarde initiale, zones lues/écrites, comparaison indépendante et résultat.

### États de session
DISCONNECTED → MODULE_IDENTIFIED → TARGET_IDENTIFIED → CAPABILITIES_CONFIRMED → WIRING_CHECKED → POWER_READY → BACKUP_VERIFIED → IMAGE_VALIDATED → WRITE_CONSENTED → PROGRAMMING → READBACK_VERIFIED → COMPLETE

Les branches non applicables (par exemple sauvegarde complète impossible) doivent être explicitement décrites par un profil cible ; elles ne sont jamais sautées silencieusement. Une identité ambiguë, une alimentation hors plage, un faisceau inconnu, une image incompatible, une sauvegarde exigée mais absente ou une vérification impossible entraîne le refus de l'opération destructive.

Le consentement explicite intervient juste avant toute écriture/effacement et présente la cible, la zone, l'image, les risques, les conditions d'alimentation et la possibilité réelle de restauration. Les lectures diagnostiques ne nécessitent pas de confirmation redondante.

## 6. Sauvegarde, programmation et récupération

Pour chaque cible prise en charge :
- sauvegarder l'image complète et les régions ciblées lorsque la méthode le permet ;
- conserver le dump brut original sans écrasement ;
- produire un manifeste avec cible, voie, module, adaptateur, régions, tailles, date et SHA-256 ;
- effectuer deux acquisitions indépendantes lorsque la méthode le permet et comparer les résultats ;
- documenter les régions protégées, absentes, non lues ou non vérifiables ;
- vérifier l'image et son format avant toute opération ;
- préserver les secteurs voisins lors des opérations read-modify-erase-write lorsque la mémoire l'exige ;
- relire indépendamment après programmation et comparer octet par octet lorsque possible ;
- enregistrer les mesures d'alimentation, événements, interruptions et résultat final.

Une perte d'alimentation ou de communication ne déclenche jamais une répétition destructive automatique. La session passe en état de récupération, conserve le journal et exige une nouvelle identification et une stratégie compatible avec la cible.

## 7. Organisation mécanique et évolution

- **Base** : contrôleur, USB, sécurité, protocole hôte et interface modulaire.
- **Module OBD** : fiche J1962 et interfaces bus véhicule.
- **Module BENCH** : alimentation de banc et faisceaux ECU fermés spécifiques.
- **Module BANC D'ESSAI** : programmateur mémoire/MCU et adaptateurs interchangeables.

Le prototype ESP32-S3/TWAI à un canal reste le MVP diagnostic économique ; il ne devient pas automatiquement un programmateur mémoire. Les fonctions de programmation nécessitent des circuits dédiés. Le backend STM32G4 reste conservé comme option d'évolution pour les interfaces temps réel et multi-protocoles.

## 8. Ordre de développement matériel

1. figer le contrat logique base ↔ module et choisir le connecteur après revue des courants, signaux et détrompage ;
2. concevoir le module OBD autour des protections et de l'interlock déjà identifiés ;
3. concevoir le module BENCH fermé et son premier faisceau ECU uniquement après obtention d'un pinout fiable ;
4. concevoir le module banc d'essai avec un premier programmateur mémoire identifié, puis les adaptateurs MCU ;
5. créer des profils versionnés par référence exacte, sans extrapolation de compatibilité ;
6. produire schémas, BOM, PCB et procédures de raccordement pour chaque module.

## 9. État et limites

Cette spécification fixe l'architecture fonctionnelle des trois voies et leur contrat commun. Elle ne constitue pas un schéma électrique final, un pinout ECU ni une qualification physique.

Aucun build, test, CI, essai matériel, raccordement véhicule ou écriture ECU n'est réalisé par cette documentation. Les opérations de programmation restent désactivées tant que la cible, le matériel, les protections, la sauvegarde et la récupération n'ont pas été qualifiés.
