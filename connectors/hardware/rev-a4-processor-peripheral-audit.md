# Rev A4 — audit des processeurs et périphériques nécessaires

**Date : 30 décembre 2026**  
**Statut : décision d'architecture conditionnelle, avant schéma.** Cet audit distingue les processeurs programmables des contrôleurs et transceivers spécialisés. Il ne vaut ni validation électrique, ni qualification DoIP, ni sélection finale des composants.

## 1. Décision sur le nombre de processeurs

La base de travail conserve deux processeurs :
- **ESP32-S3** : interface hôte USB, Wi-Fi/Bluetooth, API et orchestration.
- **STM32G474RET6** : temps réel, FDCAN, ordonnanceur des échanges et contrôle des interfaces physiques.

**Aucun troisième microcontrôleur généraliste n'est justifié à ce stade.** Les fonctions manquantes identifiées ci-dessous relèvent de contrôleurs d'interface, de PHY ou de circuits de sécurité dédiés, pas nécessairement d'un processeur supplémentaire.

Cette décision devra être réouverte si le dimensionnement montre une insuffisance mesurée de débit, de mémoire, de périphériques, de latence ou de capacité de traitement. On ne rajoute pas un MCU uniquement pour contourner un brochage encore non finalisé.

## 2. Capacités vérifiées des deux MCU

### ESP32-S3

La documentation Espressif décrit deux cœurs Xtensa LX7, Wi-Fi 2,4 GHz, Bluetooth LE, USB 2.0 OTG **Full-Speed**, contrôleur TWAI compatible CAN classique ISO 11898-1, SPI, I²C et UART. Le TWAI intégré n'est pas un transceiver physique et ne remplace pas un PHY automobile.

Conséquences :
- adapté à l'interface hôte, aux communications réseau sans fil, à l'USB FS et au transport interne ;
- ne pas lui attribuer CAN FD natif ;
- prévoir un transceiver CAN externe si le TWAI est utilisé ;
- la liste des périphériques intégrés ne fournit pas de MAC Ethernet utilisable pour DoIP : ne pas dessiner un port Ethernet directement sur ses GPIO.

Sources : Espressif, *ESP32-S3 Series Datasheet*, sections Peripheral Overview et USB 2.0 OTG Full-Speed ; documentation matérielle Espressif ESP32-S3.

### STM32G474RET6

La fiche produit ST indique pour la famille STM32G474 trois contrôleurs FDCAN, quatre SPI, quatre I²C, plusieurs USART/UART, USB Full-Speed Device et un boîtier LQFP64 pour la référence RET6. Le composant fournit donc une base solide pour les canaux CAN temps réel, mais il n'intègre pas de transceiver CAN analogique.

Conséquences :
- jusqu'à trois contrôleurs FDCAN internes disponibles, sous réserve de réconcilier le pin-mux réel du LQFP64 et les autres fonctions ;
- chaque canal CAN nécessite son transceiver et ses protections ;
- le nombre de contrôleurs n'implique pas que trois réseaux puissent être câblés sans conflit de broches ;
- pas de contrôleur Ethernet MAC intégré annoncé pour ce composant ;
- USB est un périphérique Full-Speed, pas un remplacement du contrôleur USB hôte de l'ESP32-S3.

Source : STMicroelectronics, page produit et fiche technique STM32G474RET6.

## 3. Périphériques externes indispensables ou conditionnels

| Fonction | Élément à prévoir | Processeur supplémentaire ? |
|---|---|---|
| HS-CAN / CAN FD | Un transceiver automobile par voie, protection et gate TX indépendante | Non |
| SWCAN / GMLAN simple fil | Transceiver SWCAN dédié, circuit de commande/protection spécifique | Non |
| K-Line / L-Line | Transceiver automobile K-Line dédié | Non |
| J1850 VPW/PWM | PHY discret ou dédié, comparateurs/commutateurs et protection selon conception documentée | Non, à confirmer au niveau du schéma |
| DoIP sur Ethernet automobile | Contrôleur MAC/contrôleur Ethernet adapté et PHY 100BASE-T1, magnetics/couplage et protection selon média exact | Pas nécessairement ; module Ethernet dédié à concevoir |
| CAN supplémentaire au-delà des trois FDCAN | Contrôleur CAN externe, par exemple famille SPI à sélectionner après étude de débit/latence, plus transceiver | Non |
| Supervision et coupure sûre | Watchdogs indépendants, latch, logique/gates et retours de défaut | Non |
| Banc mémoire/MCU | Adaptateurs de niveaux, buffers tri-state, mesure et alimentation cible limitée | Non en général ; interface dédiée selon cible |

Un module Ethernet DoIP ne doit pas être construit autour d'un simple connecteur RJ45 ou d'un PHY 10/100BASE-TX supposé compatible. Le média automobile 100BASE-T1, le contrôleur MAC, le couplage et le connecteur doivent être choisis ensemble. La compatibilité avec les variantes DoIP de la Camaro cible doit être établie par documentation véhicule ; aucune présence DoIP n'est présumée.

## 4. Point de vigilance : trois FDCAN ne signifient pas trois bus physiques complets

Le STM32G474RET6 expose trois contrôleurs FDCAN, ce qui correspond à l'objectif initial de plusieurs voies CAN indépendantes. Chaque contrôleur doit être associé à :
- des broches TX/RX réellement disponibles dans le boîtier retenu ;
- un transceiver distinct adapté au niveau physique ;
- une protection de ligne propre au connecteur et au réseau ;
- une inhibition TX matérielle locale et indépendante du firmware ;
- une mesure/diagnostic et une stratégie de terminaison correspondant au mode véhicule ou banc.

Le mapping des broches doit être recalculé depuis la datasheet du boîtier LQFP64 et comparé à SPI inter-MCU, READY, watchdogs, SWD, USB, horloges et mesures. L'ancien tableau Rev A2 n'est pas automatiquement adopté.

## 5. Conséquence pour la première carte

La première carte reste raisonnablement composée de :
1. ESP32-S3 ;
2. STM32G474RET6 ;
3. superviseurs/watchdogs et logique d'interlock indépendants ;
4. un slot de module ;
5. un module M-OBD-CAN avec une seule voie HS-CAN classique ;
6. transceiver, protection, régulateurs et contrôleurs d'interface requis par cette portée.

Le support multi-protocole se construit par modules successifs. Les trois contrôleurs FDCAN peuvent être exploités ultérieurement si le pin-mux et les voies physiques sont démontrés. Le DoIP est une extension matérielle distincte, pas une capacité à revendiquer sur la base des deux MCU seuls.

## 6. Décisions restant ouvertes avant capture schématique

- Référence exacte du module ESP32-S3 (flash/PSRAM, antenne, boîtier, connectique USB) et règles d'implantation RF.
- Confirmation du package STM32G474RET6 et tableau pin-mux exhaustif.
- Choix et interface du contrôleur MAC + PHY 100BASE-T1 pour un futur module DoIP.
- Référence exacte du connecteur de slot et validation de son déclassement.
- Choix documenté des transceivers et protections de chaque module.
- Supervision indépendante : watchdogs, latch, gates locales, seuils et délais.
- Budgets d'alimentation, dissipation et retours de masse.

Aucun troisième MCU n'est ajouté dans cette révision. Si une contrainte réelle l'impose ultérieurement, le besoin et les alternatives seront documentés avant de changer l'architecture.

## Sources fabricant

- Espressif — [ESP32-S3 Series Datasheet](https://documentation.espressif.com/esp32_s3_datasheet_en.pdf)
- Espressif — [ESP32-S3 Hardware Design Guidelines](https://documentation.espressif.com/projects/esp-hardware-design-guidelines/en/latest/esp32s3/product-overview.html)
- STMicroelectronics — [STM32G474RET6 product page](https://www.st.com/en/microcontrollers-microprocessors/stm32g474re.html)
