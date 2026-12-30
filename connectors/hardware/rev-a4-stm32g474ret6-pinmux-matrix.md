# Rev A4 — matrice de pin-mux STM32G474RET6

**Date : 30 décembre 2026**  
**Statut : allocation candidate issue du datasheet, pas encore gelée pour schéma/PCB.**  
**Cible : STM32G474RET6, LQFP64.** Cette note remplace les suppositions de brochage par les fonctions réellement documentées pour le boîtier. Elle ne revendique aucune mise en service matérielle.

## 1. Références et règles

- Référence fabricant : [STMicroelectronics — STM32G474RE](https://www.st.com/en/microcontrollers-microprocessors/stm32g474re.html).
- Datasheet DS12288 Rev 6 : [PDF officiel](https://www.st.com/resource/en/datasheet/stm32g474re.pdf), en particulier Table 12 (définition des broches, pages 60–67) et Table 13 (alternate functions, pages 73–78).
- Le suffixe RET6 correspond au boîtier LQFP64. Les numéros de broches ci-dessous sont ceux du LQFP64, pas ceux des cartes Nucleo ni d'autres packages.

Les AF indiquées ci-dessous sont les fonctions alternatives du datasheet. Une AF disponible ne garantit ni le routage PCB, ni l'absence de conflit sur la carte, ni la configuration correcte de l'horloge, du DMA ou des IRQ.

## 2. Allocation candidate cohérente

| Fonction | Broches MCU (LQFP64) | AF / fonction datasheet | Décision de travail |
|---|---|---|---|
| SPI1 SCK | PA5 (19) | AF5 — SPI1_SCK | Candidat retenu pour la liaison esclave inter-MCU |
| SPI1 MISO | PA6 (20) | AF5 — SPI1_MISO | Candidat retenu |
| SPI1 MOSI | PA7 (21) | AF5 — SPI1_MOSI | Candidat retenu |
| SPI1 NSS | PA4 (18) | AF5 — SPI1_NSS | Broche NSS matérielle à ajouter à la liste de signaux candidats ; la détection/mesure de trame reste à concevoir |
| FDCAN1 RX | PA11 (45) | AF9 — FDCAN1_RX | Candidat pour le canal HS-CAN initial |
| FDCAN1 TX | PA12 (46) | AF9 — FDCAN1_TX | Candidat pour le canal HS-CAN initial |
| FDCAN2 RX | PB5 (58) | AF9 — FDCAN2_RX | Réservation possible pour une voie future |
| FDCAN2 TX | PB6 (59) | AF9 — FDCAN2_TX | Réservation possible ; vérifier la fonction UCPD dead-battery décrite plus bas |
| FDCAN3 RX | PA8 (42) | AF9 — FDCAN3_RX | Réservation possible pour une voie future |
| FDCAN3 TX | PB4 (57) | AF11 — FDCAN3_TX | Réservation possible ; impose de ne pas utiliser JTAG complet/JTRST sur cette broche |
| SWDIO | PA13 (49) | SWD | À préserver pour le débogage/programming |
| SWCLK | PA14 (50) | SWD | À préserver pour le débogage/programming |

Cette combinaison permet, sur le papier, de faire coexister SPI1 sur PA4–PA7 et les trois paires FDCAN sur PA8/PA11/PA12/PB4/PB5/PB6. Elle est nettement plus cohérente que d'utiliser PB4/PB5 pour SPI1 en même temps que les FDCAN2/3.

## 3. Conflits et réserves identifiés

### USB et FDCAN1

PA11 et PA12 ont aussi les fonctions USB_DM et USB_DP. Les utiliser pour FDCAN1 exclut leur utilisation simultanée comme lignes USB FS sur ce STM32. L'USB hôte de la carte reste donc à attribuer à l'ESP32-S3 ou à un autre contrôleur, pas à ces deux broches du STM32.

### SPI1 et NSS

La liste provisoire de `main.cpp` contient PA5, PA7 et PA6, qui correspondent bien à SPI1 SCK/MOSI/MISO. Elle ne contient pas PA4, pourtant nécessaire si NSS matériel SPI1 est utilisé. Il faut distinguer :
- NSS périphérique SPI ;
- détection électrique du front NSS et mesure de la longueur réelle de trame ;
- validation du framing CI/2–CI/3 avant de notifier le port SPI existant.

La simple configuration SPI ne fournit pas à elle seule une preuve de nombre exact d'horloges. Le mécanisme de détection doit être spécifié avec la couche carte.

### PB4 et JTAG

PB4 est aussi la fonction JTRST. L'affectation FDCAN3_TX suppose de conserver le débogage SWD (PA13/PA14) et de ne pas dépendre de la chaîne JTAG complète utilisant JTRST. SWO est sur PB3 et doit également être considéré si la trace est nécessaire.

### PB6 et UCPD

Le datasheet signale un pull-down UCPD dead-battery interne de 5,1 kΩ pouvant être activé sur PB6 selon l'état de PA9/UCPD1_DBCC1 après reset. Avant de réserver PB6 à FDCAN2_TX, la conception devra traiter explicitement cette fonction UCPD et vérifier qu'aucune résistance interne ou fonction de démarrage ne perturbe l'état TX au reset.

### Debug et console

PA13/PA14 restent réservées au SWD. PA2/PA3 sont à préserver tant que la console série de diagnostic sur la Nucleo utilise USART2/VCP. Ne pas réutiliser les broches de debug ou de console simplement parce qu'une AF alternative existe.

### Signaux de sécurité et de supervision

Aucun GPIO n'est encore attribué à READY, NSS monitor, gate feedback, watchdog heartbeat, reset inter-MCU ou fault latch. Ces signaux doivent être alloués après établissement de la matrice complète des deux STM32, des transceivers, des connecteurs et des éventuelles fonctions de boot/horloge. Les signaux de sécurité doivent rester câblés vers l'interlock matériel indépendant ; une broche MCU ne constitue pas à elle seule une protection.

## 4. Confrontation avec le firmware actuel

- `main.cpp` maintient actuellement PA5, PA7, PA6, PB6, PA11, PA12 et PA8 en entrée haute impédance. Cela correspond à une liste de broches candidates, pas à une initialisation de périphériques.
- Le triplet PA5/PA6/PA7 est cohérent avec SPI1. PA4/NSS manque dans cette liste.
- PA11/PA12 forment une paire FDCAN1 documentée.
- PB6 seul ne forme pas un canal FDCAN2 : il faut également PB5/FDCAN2_RX.
- PA8 seul ne forme pas un canal FDCAN3 : il faut également PB4/FDCAN3_TX.
- `StmJ1979HalBoard::halProfile()` exige actuellement `FDCAN1` et `SPI1`. Cette contrainte correspond au canal initial candidat, mais ne constitue pas une abstraction multi-FDCAN pour les deux STM32.
- Le backend `StmJ1979SpiPort` existant reste le port SPI à réutiliser. Il n'est pas nécessaire de le dupliquer.

## 5. Décisions avant couche carte

1. Confirmer que le premier STM32G474RET6 de la carte M-OBD-CAN utilise bien SPI1 PA4–PA7 et FDCAN1 PA11/PA12.
2. Confirmer si les FDCAN2 et FDCAN3 sont réservés sur ce même MCU ou affectés au second STM32G4 ; ne pas câbler les deux stratégies simultanément.
3. Définir la méthode matérielle de détection NSS/longueur de trame et les signaux READY/FAULT.
4. Faire la matrice DMA/DMAMUX/IRQ avec les périphériques réellement activés. Le port SPI existant est en interruption HAL ; aucune décision DMA n'est prise ici.
5. Vérifier le schéma de la carte, les contraintes Nucleo utilisées pour le bring-up, les fonctions UCPD, SWD et les signaux de boot.
6. Seulement après ces décisions, créer la couche GPIO/MSP/clock de carte et instancier le backend SPI existant.

## 6. État

- Les AF et le boîtier sont sourcés sur le datasheet ST DS12288 Rev 6.
- Allocation candidate documentée ; aucun pinout PCB n'est déclaré final.
- Aucun GPIO de sécurité n'est inventé.
- Aucun code firmware n'a été activé ou modifié dans ce lot.
- Aucun build, test, CI ou essai physique n'a été lancé.
