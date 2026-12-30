# CamaroDiagConnector — architecture modulaire des trois voies de mise à jour et de restauration ECU

## Décision d'architecture

CamaroDiagConnector est composé d'une **unité principale** et de **modules matériels spécialisés interchangeables**. L'unité principale fournit l'hôte, l'orchestration, l'identification des modules, la journalisation et les mécanismes communs de sécurité. Chaque méthode d'accès au calculateur est portée par un module physique distinct.

L'objectif est de concevoir trois voies complémentaires, sans prétendre qu'elles sont toutes disponibles sur chaque ECU. La présence d'un connecteur, d'une puce ou d'une interface ne suffit pas à prouver qu'elle est accessible, documentée ou utilisable pour une restauration.

Les trois voies sont indépendantes :
1. reprogrammation par le connecteur OBD / faisceau de banc, via le bootloader externe du calculateur ;
2. accès électrique direct aux broches ou pastilles de la mémoire / puce, avec adaptateur ou clip ;
3. accès par interface de programmation ou de debug du microcontrôleur (JTAG, SWD, BSL, ISP et variantes réellement prises en charge).

Elles ne doivent pas être confondues avec les lectures diagnostiques OBD ni avec la modification ciblée de paramètres ECU.

## 1. Unité principale et connectique modulaire

L'unité principale ne doit pas intégrer en permanence tous les connecteurs spécialisés. Elle expose une interface de module détrompée et verrouillable, avec au minimum les fonctions suivantes :

- alimentation logique basse tension régulée ;
- masse logique et référence électrique identifiée ;
- liaison de commande/données avec le contrôleur principal ;
- identification électronique du module et de sa révision ;
- détection de présence et verrouillage mécanique/électrique ;
- ligne d'autorisation matérielle indépendante ;
- mesure de tension et de courant du domaine alimenté ;
- signal d'arrêt d'urgence / défaut ;
- alimentation cible séparée, commutée et limitée, uniquement lorsqu'elle est nécessaire et explicitement autorisée par le profil du module.

Le brochage définitif, le type de connecteur et les niveaux électriques seront figés dans le schéma après sélection des composants. Aucun module ne doit pouvoir appliquer une tension de programmation sur une broche de l'unité principale ou de l'ECU par simple insertion.

**Règle de raccordement :** les modules ne sont pas connectables/déconnectables à chaud pendant une session. Le firmware doit constater l'état inactif, couper les alimentations cibles, invalider la session et seulement ensuite accepter le retrait ou l'insertion.

Chaque module fournit un descripteur déclarant ses capacités réelles : identifiant matériel, révision, protocoles pris en charge, plages électriques, canaux, fonctions disponibles et limites connues. Une capacité non déclarée ou non vérifiée reste indisponible.

## 2. Module A — OBD / faisceau de banc

### Rôle

Accéder au calculateur depuis la prise diagnostic du véhicule ou un faisceau de banc dédié, sans ouvrir le boîtier ECU, lorsque le calculateur expose une procédure de reprogrammation externe.

### Blocs matériels

- connecteur J1962 côté véhicule et connecteur de banc séparé ;
- transceivers automobiles adaptés aux bus effectivement implémentés ;
- protections d'entrée, ESD, transitoires, inversion et surintensité ;
- sélection de voie matérielle avec état haute impédance au repos ;
- mesure de l'alimentation et de la référence de masse ;
- interlock TX matériel indépendant du MCU ;
- identification du profil de bus et du module avant toute activation.

### Capacités logicielles

- identification ECU et collecte des preuves disponibles ;
- découverte bornée des services de diagnostic ;
- détection d'une capacité de reprogrammation externe documentée ;
- sauvegarde préalable lorsqu'une lecture complète est réellement supportée ;
- transfert de firmware uniquement via une procédure constructeur/bootloader confirmée ;
- suivi des étapes, gestion des délais et annulation selon les états sûrs définis par le protocole ;
- vérification de fin de programmation et rapport.

UDS/ISO-TP, KWP et autres protocoles sont des familles possibles, pas une promesse de compatibilité universelle. Les identifiants de service, séquences de session, niveaux de sécurité, clés, conditions d'accès et formats de fichier doivent provenir d'une source fiable et être associés à une famille ECU identifiée. Aucun identifiant ou algorithme de déverrouillage ne doit être deviné.

**Limite :** si le bootloader externe est désactivé, verrouillé, absent ou non documenté, le module OBD ne peut pas garantir une restauration. L'accès sans ouverture n'est donc pas universel.

## 3. Module B — contacts directs / clips / fils de banc

### Rôle

Relier le connecteur principal à des broches, pastilles de test ou contacts d'une mémoire/puce lorsque l'accès direct est techniquement possible. Le module accepte des faisceaux de contact interchangeables, préparés pour une cible précise.

### Formes de raccordement

- pinces ou clips adaptés à un boîtier de circuit intégré lorsque le fabricant du clip et le brochage le permettent ;
- fils avec pinces crocodile pour des pastilles de test, broches traversantes ou points de connexion suffisamment robustes et espacés ;
- adaptateur intermédiaire avec pogo-pins ou support ZIF pour éviter de tenir des contacts fins à la main ;
- faisceau de banc spécifique à une carte ECU, avec détrompage et repérage de chaque net.

Les pinces crocodile ne sont **pas** destinées à être accrochées directement sur des pattes CMS fines et rapprochées. Dans ce cas, il faut un clip de test approprié, un adaptateur ou un faisceau préparé. Aucun brochage générique ne sera supposé.

### Familles de mémoires possibles

Selon la référence réellement identifiée : EEPROM série I²C, EEPROM SPI, Microwire, NOR/NAND ou autre mémoire avec interface documentée. La tension, le brochage, la capacité, l'organisation, les commandes et les éventuelles protections d'écriture doivent être confirmés pour chaque composant.

### Capacités logicielles

- détection/confirmation de la référence et de l'organisation mémoire ;
- sélection d'un adaptateur explicitement compatible ;
- lecture complète et sauvegarde avec empreinte cryptographique ;
- comparaison de plusieurs lectures lorsque la stabilité le nécessite ;
- écriture/effacement seulement si la mémoire et l'accès sont identifiés ;
- relecture intégrale et comparaison après écriture ;
- journal des zones lues, écrites, ignorées ou non vérifiables.

**Limite :** un clip n'assure pas à lui seul l'isolation électrique de la mémoire vis-à-vis du reste de l'ECU. Une mémoire soudée peut être chargée par le processeur ou d'autres circuits. Le mode hors-circuit, l'isolation, le maintien en reset et les tensions admissibles sont propres à chaque carte et doivent être documentés avant de l'autoriser.

## 4. Module C — JTAG / SWD / BSL / ISP et interfaces MCU

### Rôle

Accéder au microcontrôleur ou à un composant programmable via une interface de debug/programming dédiée, lorsqu'elle est physiquement exposée et autorisée par la conception de la cible.

### Interfaces à prévoir comme familles de modules/adaptateurs

- JTAG ;
- SWD ;
- BSL / bootloader série constructeur ;
- ISP et variantes propres au composant ;
- interfaces de debug/prog spécifiques à certaines familles automobiles (par exemple NEXUS ou autres interfaces documentées).

Ces interfaces ne sont pas interchangeables électriquement. Le module de base peut recevoir plusieurs adaptateurs, mais chaque adaptateur doit définir son pinout, ses niveaux logiques, ses tensions de référence, ses lignes reset/boot, ses protections et sa compatibilité.

### Capacités logicielles

- identification du fabricant et du composant si l'interface le permet ;
- détection des capacités exposées et de l'état de protection ;
- lecture/backup des zones accessibles ;
- programmation/effacement seulement si le composant, son interface et les autorisations sont connus ;
- vérification par relecture ou mécanisme de vérification constructeur ;
- compte rendu distinguant les zones accessibles, protégées, ignorées et non vérifiables.

**Limite :** les ports peuvent être absents des connecteurs, masqués, désactivés par fusibles, verrouillés ou nécessiter un mode de démarrage particulier. Le module ne doit jamais annoncer JTAG/SWD/BSL disponible sur la seule base de la famille supposée du calculateur.

## 5. Contrat logiciel commun aux modules de restauration

Les trois modules doivent utiliser un workflow commun, avec pilotes spécifiques isolés derrière des interfaces :

- `RecoveryModuleDescriptor` : identité matérielle, révision, capacités, limites et plages électriques ;
- `RecoveryTargetIdentity` : ECU, MCU ou mémoire identifiés, référence exacte et provenance ;
- `RecoveryCapabilityReport` : opérations réellement supportées et preuves associées ;
- `RecoveryPowerController` : sélection de tension, limitation, mesure, coupure et détection de défaut ;
- `RecoveryTransport` : transport propre au module, avec délais et annulation ;
- `FirmwareImage` : image, format, origine, taille, empreinte et compatibilité démontrée ;
- `RecoverySession` : état, progression, journal, annulation et verrouillage ;
- `RecoveryVerificationReport` : sauvegarde source, zones traitées, résultat de relecture et limites.

États minimaux du workflow :

1. module détecté et authentifié ;
2. cible identifiée avec niveau de confiance et preuves ;
3. capacités réelles déterminées ;
4. alimentation et raccordement contrôlés ;
5. sauvegarde préalable réalisée et vérifiée si elle est supportée ;
6. image et compatibilité vérifiées ;
7. consentement explicite demandé juste avant toute opération destructive ;
8. programmation ou restauration exécutée selon la procédure spécifique ;
9. vérification finale ;
10. rapport exportable et session fermée avec sorties désactivées.

Si une sauvegarde préalable est impossible, si l'identité est ambiguë, si l'image n'est pas compatible, si la tension sort de sa plage ou si la vérification échoue, l'opération destructive est refusée. Une exception ne peut être introduite que par une procédure documentée, propre à la cible et explicitement autorisée ; pas par un contournement générique.

## 6. Sécurité électrique et séparation des domaines

- Aucun GPIO du MCU principal ne pilote directement une broche ECU.
- Les domaines USB/logique, bus véhicule et alimentation cible sont séparés et protégés.
- Les sorties de programmation sont à haute impédance au reset, à l'absence de module et en défaut.
- La permission d'écriture dépend d'un interlock matériel indépendant du logiciel.
- Les tensions de programmation ne sont jamais déduites d'une valeur habituelle : elles viennent de la fiche du composant et du profil de cible.
- Pas de hot-plug pendant une session ; coupure et vérification avant changement de module.
- Un arrêt, une perte d'alimentation ou une déconnexion pendant une écriture déclenche un état de récupération explicite et un rapport incomplet.
- Aucun effacement/écriture automatique au branchement ou pendant une détection.

## 7. Organisation mécanique et évolutivité

Le produit est organisé en quatre éléments physiques :

- **base CamaroDiagConnector** : hôte, contrôleur, USB et interface de modules ;
- **module A OBD** : diagnostic et reprogrammation externe ;
- **module B contacts directs** : clips, fils, pogo-pins, ZIF et adaptateurs mémoire ;
- **module C debug/programming** : JTAG/SWD/BSL/ISP et adaptateurs spécifiques.

Les modules spécialisés peuvent être fabriqués séparément, remplacés ou enrichis sans refaire la base. Les adaptateurs propres à un ECU ou à une puce restent des accessoires identifiés, et non des câbles universels supposés compatibles.

Le MVP ESP32-S3/TWAI à un canal reste le premier prototype économique de diagnostic. Il ne devient pas automatiquement un programmateur mémoire ou MCU : les modules de restauration nécessiteront les contrôleurs, buffers, convertisseurs de niveau, alimentations et protections adaptés. Le backend STM32G4 reste conservé comme option d'évolution lorsque les interfaces temps réel ou programmateurs l'exigent.

## 8. Périmètre et état

Cette architecture fixe la modularité et les contrats fonctionnels ; elle ne constitue pas un schéma électrique final ni une promesse de prise en charge d'une puce donnée.

À concevoir ensuite, dans cet ordre :
1. interface électrique commune entre base et modules ;
2. module OBD de restauration externe ;
3. module contacts directs et adaptateurs mémoire ;
4. module JTAG/SWD/BSL/ISP ;
5. profils de cibles documentés, un par famille ECU/composant effectivement étudiée ;
6. schémas, BOM, PCB et procédures de banc pour chaque module.

Aucun build, test, CI, essai matériel, raccordement véhicule ou écriture ECU n'est réalisé par cette spécification.
