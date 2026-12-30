# Rev A4 — répartition des ressources des deux STM32G474RET6

**Date : 30 décembre 2026**  
**Statut : allocation d'architecture candidate, non gelée pour schéma/PCB.**  
**Base : deux STM32G474RET6 LQFP64, ESP32-S3 broker permanent, Raspberry Pi derrière le broker.**

## 1. Décision d'architecture proposée

Chaque STM32G4 est un esclave SPI indépendant du broker ESP32-S3. Les deux liens sont séparés physiquement et possèdent chacun leur NSS, READY et signal de défaut propres. Aucun hôte externe n'accède directement au SPI des STM32.

| Ressource | STM32G4-A — réseaux rapides | STM32G4-B — réseaux particuliers |
|---|---|---|
| SPI1 esclave vers ESP32-S3 | PA4–PA7 | PA4–PA7 |
| FDCAN1 | HS-CAN / CAN FD #1 (M-OBD-CAN MVP) | SWCAN via transceiver SAE J2411 adapté |
| FDCAN2 | HS-CAN / CAN FD #2 | Mid-Speed / fault-tolerant CAN via transceiver ISO 11898-3 adapté |
| FDCAN3 | HS-CAN / CAN FD #3 | Réserve CAN supplémentaire, non peuplée au MVP |
| SWD | PA13 / PA14 | PA13 / PA14 |
| USB FS du STM32 | Non affecté ; PA11/PA12 servent à FDCAN1 | Non affecté ; PA11/PA12 servent à FDCAN1 |

Cette répartition réutilise le même brochage sur les deux composants et garde les responsabilités lisibles. Elle ne signifie pas que les cinq voies sont montées sur le premier PCB : le MVP M-OBD-CAN peut ne peupler que le transceiver HS-CAN #1 et ses protections, les autres voies restant non montées et TX inhibé.

Le choix FDCAN1 pour les deux voies particulières est une réservation de contrôleur, pas une affirmation de compatibilité électrique. Le transceiver et ses modes de fonctionnement doivent être sélectionnés pour le réseau exact. Un transceiver HS-CAN ne remplace ni un transceiver SWCAN ni un transceiver Mid-Speed.

## 2. Brochage répété par STM32G4

| Signal | Broche LQFP64 | AF | Affectation |
|---|---:|---|---|
| SPI1_NSS | PA4 / 18 | AF5 | Sélection dédiée du STM32 par ESP32-S3 |
| SPI1_SCK | PA5 / 19 | AF5 | Horloge SPI |
| SPI1_MISO | PA6 / 20 | AF5 | Retour vers ESP32-S3 |
| SPI1_MOSI | PA7 / 21 | AF5 | Commandes reçues du broker |
| FDCAN1_RX/TX | PA11 / 45, PA12 / 46 | AF9 | Canal FDCAN1 |
| FDCAN2_RX/TX | PB5 / 58, PB6 / 59 | AF9 | Canal FDCAN2 |
| FDCAN3_RX/TX | PA8 / 42, PB4 / 57 | AF9 / AF11 | Canal FDCAN3 |
| SWDIO / SWCLK | PA13 / 49, PA14 / 50 | SWD | Programmation et debug |

Référence des fonctions et numéros de broches : datasheet ST DS12288 Rev 6, tables 12 et 13. Les numéros ci-dessus sont ceux du LQFP64.

## 3. Liaisons SPI, admission et signaux de supervision

Pour chaque STM32, prévoir un faisceau indépendant :
- ESP32_SPIx_SCK → PA5 ;
- ESP32_SPIx_MOSI → PA7 ;
- PA6 → ESP32_SPIx_MISO ;
- ESP32_SPIx_CS_N → PA4 ;
- STM32_READY → entrée dédiée ESP32 ;
- STM32_FAULT_N ou FAULT → entrée distincte ESP32, avec polarité et état sûr déterminés au schéma.

Les noms SPIx côté ESP32 sont des rôles logiques, pas des numéros de contrôleur ESP32 figés. Le routage et la sélection des contrôleurs SPI ESP32-S3 restent à vérifier dans la documentation Espressif et dans le pin-mux réel de la carte.

READY et FAULT ne doivent pas être confondus : READY indique que le tampon de réponse est armé ; FAULT signale une erreur latched et ne doit pas être effacé par une simple nouvelle sélection NSS. La ligne fault doit également agir sur l'interlock matériel local, sans dépendre de l'ESP32.

### Détection NSS et longueur de trame

Le contrat actuel StmJ1979SpiPort::completed(slave, bits, clean) exige une mesure fiable du nombre exact de bits et un indicateur de framing propre après désactivation NSS. Le seul callback HAL SPI ne suffit pas à prouver cette condition.

À ce stade, aucune broche de comptage SCK ni aucun timer d'entrée externe n'est attribué. La couche carte doit comparer au minimum :
- front NSS descendant et montant ;
- transfert SPI complet de la taille contractuelle ;
- compte exact d'horloges ou mécanisme matériel équivalent ;
- absence d'OVR, MODF, underrun ou erreur HAL ;
- stabilité de l'état d'admission et absence de défaut interlock.

Ne pas prétendre que le compte exact est obtenu simplement parce que le callback HAL_SPI_TxRxCpltCallback a été appelé. Si le comptage SCK exige une seconde entrée matérielle, le signal SCK pourra être routé vers une entrée timer distincte après vérification AF, charge électrique et fréquence maximale.

## 4. DMA et interruptions

### SPI1

Le code actuel utilise HAL_SPI_TransmitReceive_IT, donc interruption SPI1, pas DMA. C'est l'option de référence provisoire afin de raccorder le backend existant sans changer sa sémantique.

Le RM0440 Rev 9, table 93, identifie les requêtes DMAMUX :
- SPI1_RX = request 10 ;
- SPI1_TX = request 11.

Si un passage DMA est justifié ultérieurement, les deux requêtes doivent utiliser deux canaux DMA distincts, avec buffers alignés/statiques et durée de vie garantie pendant tout le transfert. La sélection des canaux DMA1/DMA2 est laissée ouverte jusqu'à la matrice complète de tous les périphériques ; aucun numéro de canal n'est imposé ici.

### FDCAN

Ne pas prévoir de canal DMA FDCAN sur STM32G4 : le contrôleur utilise sa Message RAM dédiée et ses lignes d'interruption. Les événements RX/TX/erreurs sont distribués par les lignes FDCAN_IT0 et FDCAN_IT1, configurables séparément.

Vecteurs NVIC à prendre en compte :
- FDCAN1_IT0 / FDCAN1_IT1 ;
- FDCAN2_IT0 / FDCAN2_IT1 ;
- FDCAN3_IT0 / FDCAN3_IT1 ;
- SPI1 ;
- EXTI du NSS monitor si une ligne de supervision séparée est retenue ;
- DMA1/DMA2 et DMAMUX_OVR seulement si un transport DMA est finalement activé.

Les priorités NVIC et les affectations EXTI ne sont pas figées dans cette note. Les ISR doivent rester courtes : acquitter/capturer l'événement et réveiller le propriétaire de session, sans exécuter de traitement de protocole lourd ni de logique de récupération bloquante.

## 5. Message RAM FDCAN

Le sous-système CAN du STM32G4 contient trois modules FDCAN et une Message RAM partagée. Le RM0440 précise une zone de 0,8 Kio par instance, avec offsets calculés sans chevauchement entre les instances. La configuration des trois contrôleurs d'un même STM32 doit donc attribuer des zones distinctes et cohérentes.

Conséquences :
- les trois instances ne doivent jamais être initialisées avec le même MessageRAMOffset ;
- la somme filtres + FIFO RX + événements TX + buffers TX doit rester dans la zone attribuée ;
- les tailles de FIFO et le nombre de filtres doivent être dimensionnés pour le pire cas des réseaux réellement actifs ;
- les offsets et tailles doivent être centralisés dans un profil de carte unique, et non dispersés dans plusieurs constructeurs HAL.

Le HAL actuel et StmJ1979HalBoard ne fournissent pas encore ce profil multi-instance : le code de carte devra évoluer avant l'activation des FDCAN2/3.

## 6. Sécurité électrique et états par défaut

- Les broches MCU seules ne constituent jamais une fonction de sécurité.
- Chaque transceiver conserve une gate TX locale, inhibée par défaut par résistance et logique matérielle.
- READY, FAULT, watchdog et retour de gate doivent être distincts.
- Reset, brownout, retrait de module, défaut SPI ou défaut MCU maintiennent l'émission inhibée.
- Le broker ESP32-S3 ne commande ni TXD, ni SAFE_PERMIT, ni alimentation ECU, ni VPROG.
- Le MCU survivant ne réarme pas les voies de l'autre après une panne.

Aucune broche GPIO de sécurité n'est attribuée tant que la matrice complète du package, les signaux de boot, l'horloge, SWD et les périphériques de chaque carte ne sont pas arbitrés.

## 7. Modifications logicielles nécessaires avant activation

1. Remplacer le profil mono-instance FDCAN1 par une description de ressources par canal (instance, TX/RX, offset RAM, IRQ et gate locale).
2. Conserver un seul propriétaire de session SPI par STM32 ; ne pas créer un second serveur SPI.
3. Instancier deux ports SPI1 esclave indépendants, chacun avec son propre readlink::SpiSlave, ses callbacks et sa supervision.
4. Ajouter la couche carte pour NSS/compte de bits, READY et FAULT.
5. Ajouter les propriétaires FDCAN distincts et les partitions Message RAM.
6. Maintenir le main.cpp actuel en mode bring-up inerte tant que le schéma et l'interlock n'ont pas été revus.

## 8. État de cette allocation

- Répartition logique proposée entre les deux STM32G474RET6.
- Brochage SPI1 et FDCAN sourcé sur le datasheet LQFP64.
- DMA : SPI1 actuellement en IT ; DMAMUX IDs documentés pour une éventuelle évolution ; FDCAN sans DMA.
- Message RAM partagée et partitionnement par instance explicités.
- NSS/horloges, signaux READY/FAULT, GPIO supervision, priorités NVIC et choix de DMA restent à finaliser.
- Aucun firmware activé, aucun build, test, CI ou essai physique exécuté.


## 3 bis. Proposition matérielle pour compter les horloges SPI

Le datasheet DS12288 Rev 6 indique deux fonctions timer exploitables sur des broches distinctes du LQFP64 :
- PA0 (broche 12) : TIM2_ETR, AF14 ;
- PA1 (broche 13) : TIM2_CH2, AF1.

Proposition à étudier pour chaque STM32 :
- conserver PA5 comme SPI1_SCK et relier le même net SCK à PA0/TIM2_ETR ;
- conserver PA4 comme SPI1_NSS et relier le même net NSS à PA1/TIM2_CH2 ;
- configurer TIM2 en comptage d'horloges externes sur ETR, sur un seul front choisi cohérent avec le mode SPI ;
- configurer CH2 en capture d'entrée sur les deux fronts NSS ; les valeurs capturées du compteur au début et à la fin de la sélection donnent le nombre de fronts SCK sur la transaction, par différence modulo 32 bits.

Cette méthode permet de vérifier indépendamment la taille de transfert HAL, sans supposer que le callback SPI prouve le nombre exact d'horloges. Elle évite aussi de dépendre de la latence d'une interruption EXTI pour remettre le compteur à zéro au début de la trame.

Conditions avant validation :
1. vérifier dans RM0440 Rev 9 les modes TIM2 ETR external clock et capture CH2 sur TI2, y compris les deux polarités de capture ;
2. vérifier la fréquence ETR maximale, le filtre d'entrée, le prescaler et la qualité électrique du net SCK ;
3. vérifier le routage en étoile/branches SCK et NSS, les résistances série éventuelles et la charge totale des entrées ;
4. définir la gestion des captures simultanées, débordements, NSS glitch et transactions interrompues ;
5. faire correspondre le nombre de fronts capturés au nombre de bits attendu par le protocole avant d'appeler StmJ1979SpiPort::completed.

PA0 et PA1 deviennent des candidats réservés au moniteur de trame, pas des GPIO de sécurité. Le comptage ne donne aucune autorité TX et ne remplace ni l'interlock ni les contrôles d'admission. La fréquence SPI reste non figée ; aucune vitesse maximale n'est annoncée dans cette proposition.


### Vérification RM0440 Rev 9 — résultat complémentaire

Le chapitre des timers généraux confirme que TIM2 peut utiliser ETR en mode horloge externe 2 tout en combinant ce comptage avec un autre mode esclave utilisant une autre entrée. Le chapitre décrit aussi la capture d'entrée et la détection des deux fronts avec CCxP/CCxNP. Le principe ETR + capture CH2 est donc supporté par l'architecture timer, sous réserve de confirmer le routage exact des entrées sur le STM32G474RET6 et la configuration HAL retenue.

Limite de fréquence à respecter : RM0440 indique que la fréquence ETR correctement capturable est au plus égale à un quart de TIMxCLK ; au-delà, il faut utiliser le prescaler ETR, ce qui ferait perdre la correspondance un-front/une-incrément si le prescaler n'est pas à 1:1. Le profil de carte devra donc imposer une fréquence SPI maximale strictement inférieure à cette limite, avec marge de synchronisation et de signal-integrity. La fréquence SPI ne peut pas être fixée avant le choix de l'horloge TIM2 et du routage.

Pour identifier le sens des deux captures NSS, l'ISR de capture peut lire le niveau logique de l'entrée NSS monitor et distinguer l'événement bas/haut ; elle doit traiter les captures sans délai bloquant et détecter tout écrasement/perte de capture. La mesure reste rejetée en cas de glitch, de capture manquante ou de désaccord avec la longueur HAL.
