# Rev A3 — interface commune des trois modules de récupération

## Objectif

Définir une base modulaire unique qui accepte trois modules interchangeables : OBD véhicule, BENCH ECU fermé et BANC D'ESSAI mémoire/MCU. Ce document développe le contrat électrique et le découpage des fonctions avant le schéma CAO. Il ne fige volontairement ni référence de connecteur ni numéro de broche avant validation mécanique et électrique.

Référence d'architecture : [ECU_FIRMWARE_RECOVERY_MODULES.md](../firmware/ECU_FIRMWARE_RECOVERY_MODULES.md).

## 1. Répartition des responsabilités

| Fonction | Base commune | Module OBD | Module BENCH | Module banc d'essai |
|---|---:|---:|---:|---:|
| USB natif / protocole hôte | Oui | — | — | — |
| Identité et version du module | Lecteur | Descripteur | Descripteur | Descripteur |
| Adaptation électrique cible | Non | Bus véhicule | ECU fermé | Mémoire / MCU |
| Alimentation logique du module | Fournit, limitée | Consomme | Consomme | Consomme |
| Alimentation cible | Autorisation et supervision | VBAT/DLC selon conception | Alim ECU de banc | VCC cible programmable |
| Mesure tension/courant cible | Supervision commune | Mesure locale | Mesure locale | Mesure locale |
| Interlock d'émission/écriture | Permission indépendante | TX bus | TX bus | Enable programmation |
| Profil de raccordement | Sélection UI | DLC J1962 | Faisceau ECU exact | Adaptateur exact |
| Journal et rapport | Centralise | Fournit événements | Fournit événements | Fournit événements |

La base ne contient pas de matrice universelle reliant arbitrairement toutes les lignes. Le module réalise l'adaptation et protège les sorties propres à sa voie.

## 2. Interface base ↔ module : signaux logiques

Le connecteur doit réserver, au minimum, les fonctions suivantes. Les noms sont des noms de nets fonctionnels ; ils ne constituent pas encore le pinout.

| Net logique | Direction | Exigence |
|---|---|---|
| GND_LOGIC | commun | Référence logique ; séparation avec les retours de puissance cible à définir par module |
| VLOGIC | base → module | Rail logique limité ; ne fournit jamais directement l'alimentation ECU |
| MODULE_PRESENT_N | module → base | Détection fail-safe, état absent si contact ouvert |
| MODULE_ID | module → base | Identification codée ou mémoire d'identification ; valeur inconnue = refus |
| MODULE_DATA | bidirectionnel | Bus de contrôle/données versionné, isolable en défaut |
| MODULE_ENABLE | base → module | Activation fonctionnelle non destructive |
| SAFE_PERMIT | base → module | Permission matérielle indépendante du MCU hôte |
| FAULT_N | module → base | Défaut verrouillant ; coupure locale des sorties |
| TARGET_VSENSE | module → base | Mesure analogique mise à l'échelle et protégée, si présente |
| TARGET_ISENSE | module → base | Mesure analogique mise à l'échelle et protégée, si présente |

### Choix à instruire avant capture CAO
- connecteur : verrouillage, détrompage, nombre de cycles, courant par contact, disponibilité et coût ;
- protocole MODULE_DATA : SPI candidat pour les échanges rapides, avec identification lente séparée si nécessaire ; choix final après étude des MCU et du nombre de modules ;
- plages VLOGIC, seuils analogiques et précision de mesure ;
- isolement galvanique éventuel selon le module et les retours de masse ;
- stratégie d'identification résistive ou mémoire, tolérances et comportement en circuit ouvert/court-circuit.

Aucun de ces paramètres n'est figé sans fiche constructeur et budget électrique.

## 3. Séquence de sécurité matérielle

1. Au reset, absence de module ou perte de communication : toutes les sorties de cible restent désactivées.
2. La base lit l'identité et la révision du module ; un identifiant inconnu n'ouvre aucune permission.
3. Le module annonce les domaines électriques, capacités et limites qu'il implémente.
4. Le logiciel vérifie le profil de cible et demande au module ses contrôles de raccordement.
5. Les alimentations cibles sont activées localement par une séquence bornée ; tension et courant sont surveillés.
6. La permission SAFE_PERMIT est générée par une chaîne matérielle indépendante (watchdog/heartbeat et défauts), pas par une simple sortie GPIO.
7. Toute anomalie coupe localement les drivers et invalide la session.
8. Le retrait du module n'est accepté qu'après état arrêté, permission inactive et confirmation de tension cible nulle ou dans l'état sûr documenté.

La coupure logicielle seule n'est pas considérée comme un interlock. Un module ne peut pas réutiliser l'interlock CAN de la carte principale comme unique protection pour une sortie de programmation mémoire.

## 4. Spécification fonctionnelle par module

### M-OBD — prise véhicule
- connecteur J1962 ;
- protections automobile et mesure de l'entrée ;
- transceivers distincts selon les protocoles effectivement implémentés ;
- sélection break-before-make et état récessif/haute impédance au repos ;
- interlock TX local indépendant ;
- aucune sortie de programmation de puce sur le connecteur J1962.

### M-BENCH — ECU fermé
- connecteur modulaire vers faisceau adaptateur ECU ;
- alimentations ECU commutées séparément, mesure par rail et limite de courant ;
- lignes réveil/ignition uniquement si le profil ECU l'exige ;
- interfaces bus réellement présentes sur le connecteur ;
- détrompage mécanique et contrôle de continuité du faisceau ;
- aucune tension de programmation mémoire sur les broches du faisceau ECU.

### M-TEST — banc d'essai mémoire/MCU
- alimentation cible programmable selon profil exact et contrôlée en tension/courant ;
- interfaces sélectionnables uniquement par adaptateur identifié : I²C, SPI, Microwire, BOOT/BAM, BDM, JTAG/Nexus, SWD, BSL, ISP ;
- buffers tri-state et convertisseurs de niveau adaptés ;
- isolation de la cible et gestion de contention pour l'in-circuit ;
- connecteurs pour ZIF, clips, pogo-pins ou faisceaux propres à la carte ;
- interdiction de mélanger les domaines 12 V véhicule et VCC mémoire/logique.

## 5. Modèle logiciel du descripteur

Le firmware du module doit exposer un descripteur versionné au minimum équivalent à :

    module_type
    hardware_revision
    descriptor_version
    supported_adapters[]
    supported_transports[]
    target_voltage_ranges[]
    target_current_limits[]
    measurement_capabilities[]
    interlock_capabilities[]
    known_limitations[]
    firmware_compatibility_range

Le descripteur est une déclaration du matériel, pas une preuve suffisante de compatibilité ECU. Le profil de cible apporte les preuves de brochage, tension, protocole et procédure. Les capacités effectives sont l'intersection des capacités du module, du pilote firmware et du profil cible qualifié.

## 6. Premier lot de réalisation

Le premier lot de conception doit produire :
- schéma de la base et du connecteur modulaire ;
- tableau de brochage physique avec courant maximal par contact et références fabricant ;
- schéma du watchdog/interlock matériel commun ;
- carte/module OBD séparé de la logique de programmation ;
- gabarit de faisceau BENCH avec contrôle broche par broche ;
- module banc d'essai séparant alimentation logique, VCC cible et signaux de programmation.

Le brochage et les valeurs ne seront publiés qu'après vérification des datasheets, des marges électriques, de la dissipation, des protections et des conditions de défaut. Aucun test/build/CI ni essai matériel n'est exécuté dans cette étape.


## 7. Proposition de brochage Rev A3

La proposition de connecteur et l'affectation logique 24 circuits sont détaillées dans [rev-a3-backplane-pinout-proposal.md](rev-a3-backplane-pinout-proposal.md). Elle sépare alimentation logique, identification I²C, données SPI, permission matérielle, défaut et mesures analogiques. Aucun rail ECU/VBAT/VPROG ne traverse le fond de panier. Les positions A1…B12 restent des repères logiques tant que la vue d'accouplement et le numéro de pièce exact ne sont pas figés.


## 8. Chaîne d'interlock indépendante

La séparation base/module, les conditions cumulatives de permission, la duplication des gates locales et les défauts à couvrir sont détaillés dans [rev-a3-independent-interlock.md](rev-a3-independent-interlock.md). Le TPS3850-Q1 reste un candidat de branche watchdog ; son entrée WDI unique ne suffit pas à surveiller deux MCU indépendants.


## 9. Sélection watchdog Rev A3

La surveillance indépendante ESP32-S3/STM32G4 et la comparaison de deux TPS3850-Q1 avec l'alternative TPS3435-Q1 sont documentées dans [rev-a3-watchdog-supervisor-selection.md](rev-a3-watchdog-supervisor-selection.md). Le choix reste à confirmer selon les cadences firmware et l'analyse power-off ; aucun composant n'est déclaré validé.
