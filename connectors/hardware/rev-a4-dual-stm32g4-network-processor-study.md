# Rev A4 — étude d'architecture à deux STM32G4 et processeur réseau optionnel

**Date : 30 décembre 2026**  
**Statut : orientation retenue pour étude détaillée, pas encore gelée pour schéma.** Cette note formalise l'orientation demandée : deux STM32G4 pour les réseaux temps réel et un processeur réseau qui peut être un Raspberry Pi. Elle ne prétend pas avoir validé le pinout, les débits, la consommation, le coût ou les performances DoIP.

## 1. Orientation retenue

Étudier en priorité une architecture composée de :

- **STM32G4-A — contrôleur temps réel principal** : trois canaux FDCAN indépendants destinés en priorité aux réseaux CAN FD/HS-CAN. Il assure l'ordonnancement temps réel, l'horodatage, la collecte et l'interface directe avec les transceivers de ces voies.
- **STM32G4-B — contrôleur temps réel secondaire** : contrôleurs FDCAN supplémentaires affectés aux réseaux qui demandent des PHY distincts, notamment SWCAN SAE J2411 et Mid-Speed/fault-tolerant CAN ISO 11898-3. Il conserve des ressources pour K-Line ou une autre interface uniquement après étude du pin-mux et des périphériques nécessaires.
- **Processeur réseau/applicatif optionnel** : soit ESP32-S3 intégré pour une version compacte et économique, soit Raspberry Pi pour une version Linux plus riche. Le Raspberry Pi déjà disponible chez l'utilisateur peut servir de plateforme de développement et de validation logicielle initiale ; son modèle exact reste à identifier.
- **Chaîne de sécurité matérielle indépendante** : watchdogs, supervision, latch et gates TX locales. Aucun des trois processeurs éventuels ne peut, par une simple commande logicielle, contourner cette chaîne.

Cette orientation remplace l'hypothèse précédente « un ESP32-S3 + un STM32G474 » comme seule architecture de référence. Elle ne décide pas encore si le deuxième STM32 est soudé sur la carte de base ou monté sur une extension.

## 2. Pourquoi deux STM32G4 méritent d'être privilégiés

Chaque STM32G474RET6 dispose de trois contrôleurs FDCAN intégrés, sous réserve de confirmer le pin-mux du boîtier LQFP64 et les ressources partagées. Deux composants donnent donc jusqu'à six contrôleurs FDCAN matériels disponibles. Cela permet d'envisager trois réseaux CAN FD et des réseaux classiques supplémentaires sans dépendre de deux contrôleurs CAN externes sur SPI.

Avantages potentiels :
- interfaces FDCAN directement reliées aux transceivers, sans latence de service SPI pour les trames de ces voies ;
- séparation des responsabilités et des domaines de charge ;
- meilleure marge pour plusieurs réseaux simultanés ;
- réutilisation d'une même famille MCU et d'un environnement de développement commun ;
- deuxième MCU pouvant être dédié aux protocoles lents/particuliers et à la collecte auxiliaire.

Limites :
- six FDCAN disponibles ne signifient pas six voies physiques prêtes : chaque réseau exige son PHY adapté, ses protections, son routage et sa gate TX ;
- SWCAN et Mid-Speed ne sont pas des bus HS-CAN ordinaires : le transceiver physique correspondant est obligatoire et son mode de fonctionnement doit être compatible avec le contrôleur choisi ;
- le deuxième MCU ajoute coût, consommation, surface PCB, horloge, reset, programmation, firmware et gestion de versions ;
- les contrôleurs FDCAN et les broches disponibles doivent être réconciliés avec USB, SPI inter-MCU, SWD, horloges, watchdogs et sécurité.

## 3. Comparaison des options de processeur réseau

| Option | Rôle | Avantages | Contraintes |
|---|---|---|---|
| ESP32-S3 | Hôte USB, Wi-Fi/BLE, API légère | Faible encombrement et consommation, démarrage rapide, coût intégré contenu | Pas de CAN FD natif, pas de MAC Ethernet DoIP, environnement embarqué plus limité qu'un Linux |
| Raspberry Pi | Linux, Ethernet/Wi-Fi, services, logs, API et passerelle PC | Écosystème Linux, réseau riche, stockage, outils de diagnostic et développement rapides ; deux unités déjà disponibles pour prototypage | Modèle inconnu, consommation et démarrage plus élevés, stockage/arrêts propres, encombrement, température et robustesse automobile à traiter |
| ESP32-S3 + Raspberry Pi | ESP32 pour connectivité embarquée, Pi pour services évolués | Séparation possible des services et réseau | Double complexité et coût ; ne retenir que si un besoin concret exige les deux |

### Recommandation de travail

Ne pas rendre le Raspberry Pi obligatoire pour le fonctionnement diagnostic de base. Le système temps réel doit pouvoir fonctionner en mode USB direct même si le Pi n'est pas installé, n'a pas démarré ou est bloqué.

Étudier deux configurations interchangeables :
1. **Version compacte autonome** : deux STM32G4 + ESP32-S3.
2. **Version Linux évoluée** : deux STM32G4 + Raspberry Pi, avec le Pi comme hôte réseau/applicatif et l'ESP32-S3 retiré si le Pi couvre réellement les fonctions requises.

Le Raspberry Pi domestique est d'abord un outil de développement externe. Une intégration dans le produit ne sera décidée qu'après identification de son modèle et comparaison avec un module Compute Module ou une carte dédiée.

## 4. Liaison entre les deux STM32G4

Étudier une liaison point à point dédiée, de préférence SPI maître/esclave avec :
- CS dédié et inactif par défaut ;
- READY/IRQ dédié dans chaque sens si nécessaire ;
- RESET et supervision de présence ;
- framing versionné, taille maximale bornée, séquence, identifiant de session et CRC ;
- buffers dimensionnés pour le pire cas de trafic simultané ;
- horodatages synchronisés ou conversion explicite entre bases de temps ;
- timeout, détection de perte, rejet des trames incohérentes et récupération contrôlée.

Une liaison UART peut être conservée comme canal de maintenance ou de secours, mais ne doit pas être choisie pour le trafic principal sans budget de débit démontré.

La liaison inter-MCU transporte des messages et événements structurés ; elle ne doit pas devenir un tunnel non borné de trames brutes qui ferait perdre la maîtrise des files et des latences. La perte de l'un des MCU place les gates TX des voies qu'il contrôle dans l'état inhibé. Le MCU survivant ne réarme pas automatiquement les voies de l'autre.

## 5. Liaison Raspberry Pi / ESP32 vers le contrôleur temps réel

### Raspberry Pi

Le Raspberry Pi communique avec le broker ESP32-S3 par un transport hôte interne dédié (UART 3,3 V RTS/CTS candidat, non figé). Il n'est pas un maître SPI direct des STM32G4. L'ESP32-S3 reste l'unique broker vers les contrôleurs temps réel. Le Pi reste un hôte applicatif :
- il peut demander une session et lire les données ;
- il ne pilote jamais directement les broches TXD des PHY, les gates de puissance, les rails ECU ou VPROG ;
- la permission de transmission reste décidée par le contrôleur temps réel et la chaîne matérielle indépendante ;
- perte du Pi, kernel panic, reboot ou retrait de son alimentation ne doivent pas empêcher l'arrêt sûr ni provoquer un réarmement.

Conserver un USB-C distinct pour le fonctionnement PC direct du contrôleur temps réel, si la topologie retenue le permet. La coexistence simultanée Pi + PC devra être explicitement définie (multiplexage de transport, rôle hôte/périphérique et arbitrage) et ne doit pas être supposée.

### ESP32-S3

L'ESP32-S3 est présent dans la configuration de base et communique avec les deux STM32G4 par des liaisons SPI séparées ou une topologie explicitement arbitrée, à déterminer par pin-mux et budget de débit. Il ne remplace pas les contrôleurs temps réel et ne reçoit aucune autorité de sécurité.

## 6. DoIP : sujet séparé

Deux STM32G4 ne résolvent pas à eux seuls DoIP. La variante Raspberry Pi apporte un contrôleur Ethernet standard pour les réseaux Ethernet classiques, mais ne prouve pas la compatibilité avec le média automobile 100BASE-T1. Il faut toujours choisir et valider ensemble :
- interface MAC/contrôleur Ethernet côté hôte ;
- PHY 100BASE-T1 automobile adapté ;
- couplage, protection, connecteur et câblage ;
- compatibilité DoIP réelle de la cible véhicule.

Le Raspberry Pi peut héberger la pile IP/DoIP et les outils applicatifs si l'interface 100BASE-T1 retenue lui fournit une liaison Ethernet exploitable. Le PHY 100BASE-T1 et son adaptation électrique restent nécessaires.

## 7. Sécurité et tolérance aux pannes

- Les deux STM32 ont des watchdogs et états de reset surveillés.
- Les gates TX sont locales aux modules/voies et retombent matériellement à l'état inhibé en cas de perte d'alimentation ou de défaut.
- Le Raspberry Pi ou l'ESP32 ne peut pas produire SAFE_PERMIT.
- Le heartbeat de chaque MCU est contrôlé indépendamment ; heartbeat bloqué à un niveau fixe ou incohérent doit être détecté.
- Reset, brownout, perte de liaison inter-MCU, module retiré, erreur de descripteur ou perte du processeur réseau : inhibition, journalisation si disponible, récupération explicite.
- Les alimentations du Pi, des deux MCU, de la logique et des PHY sont dimensionnées séparément. Le 5 V USB du Pi ne doit pas alimenter directement les rails véhicule/ECU.
- Pas de rails VPROG ou ECU_SUPPLY sur le fond de panier logique.

## 8. Périmètre de la première carte et modularité

La première carte d'essai peut conserver un périmètre réduit M-OBD-CAN avec une voie HS-CAN classique, mais l'architecture et le routage doivent réserver une évolution propre vers le deuxième STM32 et les PHY additionnels. Il faut comparer :
- deux STM32G4 sur la carte principale dès la première révision ;
- un premier STM32 sur la carte principale et un second sur un module contrôleur dédié.

Le choix dépendra du coût réel, des connecteurs, du routage, des retours de masse et de la capacité à garder les gates TX indépendantes. Ne pas imposer un slot pour le deuxième MCU si cela dégrade l'intégrité des signaux ou coûte davantage qu'un composant directement monté.

## 9. Informations à obtenir avant gel

1. Modèle exact de chacun des deux Raspberry Pi disponibles (ex. Pi 3/4/5, Zero/Zero 2 W, Compute Module) et accessoires/alimentations disponibles.
2. Besoin d'utiliser le Pi uniquement comme plateforme de développement ou de l'intégrer physiquement au produit final.
3. Budget cible actualisé pour la version complète et pour la version minimale.
4. Pin-mux détaillé des deux STM32G474RET6 et allocations FDCAN/USB/SPI/UART/SWD/IRQ.
5. Budget de débit, latence, buffers et horodatage pour les réseaux simultanés.
6. Sélection des PHY exacts SWCAN, Mid-Speed, HS-CAN/CAN FD et Ethernet 100BASE-T1.

## 10. État de cette étude

- Orientation proposée : deux STM32G4 pour les réseaux temps réel.
- ESP32-S3 permanent pour connectivité et broker ; Raspberry Pi pont Linux ARM32/ARM64 prévu, mais non requis au démarrage Android/PC.
- Aucun composant supplémentaire n'est encore figé.
- Aucun schéma KiCad, PCB, BOM finale ou firmware multi-MCU n'est revendiqué.
- Aucun build, test, CI ou essai physique n'a été exécuté dans le cadre de cette étude.


## 11. Plateformes Raspberry Pi déjà disponibles — inventaire provisoire

L'utilisateur indique posséder probablement un Raspberry Pi 3 Model B, un Raspberry Pi 2 Model B et peut-être un Raspberry Pi 1 Model B. Les révisions exactes restent à confirmer par lecture de la sérigraphie au dos de chaque carte.

| Modèle supposé | Caractéristiques utiles | Rôle proposé dans le projet |
|---|---|---|
| Raspberry Pi 3 Model B | BCM2837 quad-core 1,2 GHz 64 bits, 1 Go RAM, Wi-Fi 2,4 GHz, Bluetooth/BLE, Ethernet 100 Mb/s, 4 USB 2.0, GPIO 40 broches | Plateforme Linux principale pour prototype d'API, réseau, journalisation et tests de charge applicative. Référence officielle : [Raspberry Pi 3 Model B](https://www.raspberrypi.com/products/raspberry-pi-3-model-b/). |
| Raspberry Pi 2 Model B | Quad-core 900 MHz, 1 Go RAM, Ethernet 100 Mb/s, 4 USB 2.0, GPIO 40 broches ; la révision 1.3 utilise BCM2837B0 | Compatibilité Linux et tests de repli ; pas de Wi-Fi intégré. Référence officielle : [Raspberry Pi 2 Model B](https://www.raspberrypi.com/products/raspberry-pi-2-model-b/). |
| Raspberry Pi 1 Model B ou B+ | BCM2835 ARM11 ; ressources nettement plus limitées. Le B+ dispose de 4 USB, Ethernet 100 Mb/s et GPIO 40 broches ; le premier Model B a un connecteur GPIO 26 broches et seulement 2 USB | Plateforme minimale legacy uniquement, pour vérifier que les protocoles applicatifs restent légers ; pas candidat à l'hôte principal. Références : [Pi 1 Model B+](https://www.raspberrypi.com/products/raspberry-pi-1-model-b-plus/) et [documentation SBC](https://www.raspberrypi.com/documentation/computers/sbcs.html). |

### Conséquences d'architecture

- Le Pi 3B est suffisamment doté pour servir de premier hôte Linux de développement. Son Ethernet est 100 Mb/s et son Wi-Fi est 2,4 GHz ; ce n'est pas une preuve de compatibilité DoIP sur 100BASE-T1.
- Le Pi 2B peut héberger les services de diagnostic légers, mais il faudra une connexion réseau filaire ou un adaptateur USB Wi-Fi. Il ne dispose pas de Wi-Fi intégré.
- Le Pi 1B/B+ sert surtout à mesurer la compatibilité minimale ; son architecture ARMv6 peut imposer des contraintes de distribution logicielle et de paquets modernes. Le distinguer du B+ est important pour les ports GPIO et USB.
- Aucun Pi n'est requis pour les opérations temps réel de bus : celles-ci restent exécutées par les deux STM32G4.
- Pour l'intégration finale, préférer une variante avec module Compute Module ou un SBC dédié après étude thermique, alimentation automobile, fixation, vibrations, stockage et démarrage. Les cartes de développement existantes servent d'abord aux prototypes sur table.

### Identification à faire avant choix

Photographier la face supérieure et la sérigraphie de chaque carte, ou relever la révision imprimée (par exemple Raspberry Pi 2 Model B v1.1/v1.2/v1.3). Ne pas brancher une carte inconnue sur le prototype avant d'avoir identifié son entrée d'alimentation et son état matériel.


## 12. Clarification du transport SPI esclave STM32G4 déjà présent dans le dépôt

Le code contient déjà `StmJ1979SpiPort` (`connectors/firmware/stm32g4/src/j1979_spi_port.h/.cpp`). Il adapte `readlink::SpiSlavePort` à `HAL_SPI_TransmitReceive_IT` et impose une trame de taille fixe, un état HAL prêt et un contrôle externe du nombre de fronts d'horloge avant d'appeler la machine d'état partagée. Ce n'est donc pas une simple interface théorique.

Cependant, ce port n'est pas instancié par `main.cpp` et n'est pas encore un périphérique matériel prêt à relier :
- le callback de comptage des bits, la détection NSS et la qualification de trame propre doivent être fournis par la couche carte ;
- les callbacks `Admission`, `Ready` et `Fault` doivent être raccordés à l'interlock indépendant et au superviseur ;
- le SPI1, son pin-mux, les IRQ et l'éventuel DMA doivent être arbitrés avec les FDCAN, SWD, horloges et autres fonctions des deux MCU ;
- le code actuel utilise le transfert HAL en interruption, pas DMA ; le choix DMA/IRQ doit être justifié par le débit et les latences mesurés avant de le remplacer.

Le prochain lot ne doit donc pas réécrire `SpiSlave` ni inventer un pinout. Il doit créer la couche carte après allocation réelle des broches et définir l'instanciation séparée de chaque STM32G4. Le protocole interprocesseur CI/2–CI/3 existant est le format applicatif des échanges de lecture ; CI/1 reste réservé à la découverte.
