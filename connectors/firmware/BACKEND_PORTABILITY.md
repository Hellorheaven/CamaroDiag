# CamaroDiagConnector — contrat de portabilité des backends matériels

## Décision de continuité

Le prototype DIY ESP32-S3/TWAI est la première cible économique et la voie de développement immédiate. **La voie STM32G4 reste explicitement conservée** comme backend alternatif et comme base possible d'une évolution multi-protocoles. Le choix du premier prototype ne constitue pas une décision d'abandon du STM32.

Deux architectures matérielles doivent rester possibles sans mélanger leurs brochages ni leurs BOM :

1. **Backend ESP32-S3 autonome (MVP prioritaire)** : ESP32-S3 assure USB hôte, sécurité de session, orchestration et contrôleur TWAI natif pour un canal CAN classique.
2. **Architecture hybride ESP32-S3 + STM32G4 (évolution)** : ESP32-S3 conserve le rôle USB/hôte et l'orchestration ; STM32G4 devient le contrôleur temps réel des voies FDCAN/PHY, avec transport interprocesseur SPI et preuves READY/NSS/horloge. Les interfaces physiques multibus et leurs interlocks sont portés par le domaine STM32.
3. **Remplacement éventuel du backend** : le contrat commun ci-dessous permet de substituer un autre MCU temps réel. Un STM32 autonome avec USB direct ne sera retenu que si une décision d'architecture distincte démontre la couverture de toutes les fonctions hôte, sécurité et transport ; ce n'est pas présumé par ce document.

## Frontières logicielles à maintenir

| Couche | Emplacement / responsabilité | Dépendance matérielle |
|---|---|---|
| Protocole diagnostic | `connectors/firmware/shared/` : sessions CAN/J1979, validation des échanges, preuves et formats de campagne | aucune API ESP-IDF ou STM32 HAL |
| Contrats de transport | interfaces abstraites `J1979CanReadLink`, application link, writer, waiter | aucune |
| Propriétaire de session | admission, lease exclusif, generations, arrêt et récupération | contrat Board ; pas de GPIO codé en dur |
| Backend ESP32 | `connectors/firmware/esp32s3/` : TWAI, USB, NVS, timer, crypto/entropy provider | ESP-IDF |
| Backend STM32 | `connectors/firmware/stm32g4/` : FDCAN, SPI slave, HAL, watchdogs et gates | STM32 HAL / carte qualifiée |
| Interconnexion hybride | contrat SPI, READY, NSS, génération, longueur exacte et détection de perte | ESP32 maître / STM32 esclave |

Les fichiers dans `shared/` ne doivent pas inclure `driver/twai.h`, `driver/gpio.h`, `Arduino.h`, STM32 HAL ou des types propres à une carte. Les backends adaptent ces contrats aux périphériques locaux.

## Contrat minimal d'un backend CAN

Un backend ne peut être considéré intégré que s'il fournit, sans valeur par défaut permissive :

- un profil matériel explicite (bus, TX/RX, format d'identifiant, débit, mode) ;
- une preuve de qualification de la carte et de la voie physique ;
- une inhibition TX matérielle indépendante du MCU, avec état sûr au reset ;
- une admission réévaluée avant et après chaque opération d'E/S ;
- un propriétaire exclusif et un lease lié aux générations de connexion, credentials et approbation ;
- une horloge monotone fiable et une source d'entropie qualifiée ;
- une gestion des erreurs contrôleur, files RX/TX et débordements ;
- un arrêt qui ferme d'abord la gate physique, annule les TX en attente et vérifie l'état arrêté ;
- un verrou de récupération persistant en cas de coupure ou d'arrêt non vérifiable ;
- aucune tentative automatique de bus-off recovery ou de réactivation du transceiver.

Le backend ESP32 utilise TWAI natif. Le backend STM32 peut utiliser FDCAN internes et contrôleurs externes selon le profil, mais chaque PHY doit conserver son propre contrôle matériel et sa preuve d'arrêt.

## Contrat d'interconnexion hybride ESP32 ↔ STM32

La voie hybride ne doit pas être réduite à un simple échange SPI. Avant admission diagnostic, les deux MCU doivent indépendamment accepter le même contexte de session et le même profil. Le contrat SPI doit spécifier :

- ESP32 maître, STM32 esclave ; CS/NSS inactif par défaut et READY distinct ;
- trames bornées avec version, type, longueur, génération de session, compteur/nonce et intégrité cryptographique ;
- nombre exact d'octets/horloges, rejet des trames tronquées, surnuméraires, rejouées ou d'une ancienne génération ;
- délais maximums, comportement en déconnexion, watchdogs indépendants et invalidation immédiate du lease ;
- interlock TX local au STM32, qui ne dépend jamais uniquement d'un ordre SPI ou d'un GPIO de l'ESP32 ;
- coupure matérielle commune capable de rendre les PHY inactifs si l'un des MCU redémarre ou perd sa preuve ;
- arrêt vérifié sur chaque voie physique avant publication d'une campagne complète.

Le firmware STM32 actuel et les documents Rev A2 sont des prototypes/études ; ils ne sont pas déclarés intégrés à l'ESP32 natif ni électriquement qualifiés.

## Préserver la réutilisation sans forcer une architecture prématurée

- Garder les protocoles et validateurs dans `shared/`.
- Garder les pilotes TWAI et FDCAN dans leurs dossiers backend.
- Ne pas faire dépendre `J1979UsbCampaign` d'une classe ESP32 concrète.
- Ne pas faire dépendre `J1979LocalUsbOwner` d'une API TWAI ou d'une API HAL.
- Les différences de transport (TWAI direct ou SPI vers STM32) doivent être injectées par interfaces, sans fallback silencieux.
- Le stockage de garde et les credentials doivent avoir des implémentations par plateforme, mais partager les mêmes règles fail-closed.
- Les pins ne sont jamais partagés entre les variantes : chaque carte possède son profil versionné, ses schémas, ses BOM et sa procédure de qualification.

## État actuel et travaux à venir

| Élément | ESP32-S3 | STM32G4 / hybride |
|---|---|---|
| Protocoles et contrats partagés | présents, intégration à poursuivre | réutilisables sous réserve des adaptateurs |
| CAN physique | TWAI + module SN65HVD230 envisagés | FDCAN/PHY multicanaux documentés, qualification incomplète |
| Propriétaire matériel | composition native en cours | adaptateurs HAL/Board existants à raccorder au même contrat |
| USB hôte | service natif en cours d'intégration | rôle prévu pour ESP32 dans l'architecture hybride |
| Sécurité / identité | TrustServices abstrait, fournisseur production manquant | identité interprocesseur et preuves bilatérales à finaliser |
| Schéma / PCB | interconnexion de principe, pas de PCB fabricable | études et allocations candidates, pas de PCB validé |

### Ordre de réalisation

1. Finaliser l'intégration sûre du backend ESP32-S3/TWAI pour le MVP à un canal.
2. Extraire/figer les contrats backend neutres dans `shared/` sans réécrire les protocoles déjà communs.
3. Raccorder le backend STM32G4 à ces contrats, d'abord sur banc isolé, sans activer de voie véhicule.
4. Finaliser le protocole interprocesseur et les interlocks bilatéraux avant toute configuration hybride.
5. Comparer les coûts réels, la complexité d'assemblage, les performances et les capacités avant de choisir la révision matérielle multi-protocoles.

Aucun build, test, CI, essai matériel ou raccordement véhicule n'est autorisé par cette note. Elle fixe une stratégie de portabilité et non une qualification technique.
