# CamaroDiagConnector Rev A1 — contrat électrique de l'interlock et séquencement

**Statut :** spécification logique de schéma, non fabricable. Elle définit le comportement sûr attendu avant sélection du superviseur, des gates et des protections. Elle ne constitue pas un schéma KiCad final.

## 1. Périmètre du premier PCB

Carte VCI de diagnostic : ESP32-S3 (USB/contrôle), STM32G474 (temps réel), HS-CAN sur DLC 6/14 et SWCAN séparé sur DLC 1 lorsque le câblage Camaro est confirmé. Les programmateurs mémoire/MCU et l'alimentation cible BENCH sont exclus de ce premier PCB.

L'interlock protège l'émission de diagnostic. Il n'autorise jamais la programmation ECU et ne remplace pas le filtrage des services dans les firmwares.

## 2. Contrat des signaux matériels

| Net logique | Source fonctionnelle | Destination | État sûr hors tension/reset |
|---|---|---|---|
| `PWR_GOOD_SYS` | superviseur des rails | logique d'interlock | inactif |
| `ESP_HEARTBEAT` | ESP32-S3 | watchdog/interlock | absent |
| `STM_HEARTBEAT` | STM32G4 | watchdog/interlock | absent |
| `BOARD_FAULT_N` | superviseur indépendant | logique d'interlock | défaut |
| `DIAG_SESSION_REQ` | propriétaire de session local | logique d'interlock | inactif |
| `BUS_TX_ALLOW` | logique d'interlock | gates d'émission | interdit |
| `HS_STB_SAFE` | interlock | TCAN1042V-Q1 STB | haut / standby |
| `SWCAN_TX_GATE` | interlock | gate TXD SWCAN | interdit |
| `SWCAN_MODE0/1` | logique de mode protégée | NCV7356 MODE0/MODE1 | bas/bas / Sleep Mode |
| `TARGET_VCC_SW` | interlock BENCH futur | alimentation cible | coupé |
| `BENCH_BUF_OE` | interlock BENCH futur | buffers port banc | désactivé |

Les deux derniers nets sont réservés à une future carte fille BENCH. Ils ne sont pas raccordés au DLC et ne doivent pas être peuplés sur le premier PCB de diagnostic.

## 3. Autorisation matérielle d'émission

La permission logique requiert simultanément :

```text
BUS_TX_ALLOW =
    PWR_GOOD_SYS
  AND ESP_HEARTBEAT_FRESH
  AND STM_HEARTBEAT_FRESH
  AND BOARD_FAULT_CLEAR
  AND DIAG_SESSION_REQ
  AND LOCAL_OWNER_VALID
```

- Les heartbeats sont surveillés temporellement par un circuit indépendant. Un GPIO bloqué à l'état haut ne constitue pas une preuve de vie.
- Un brownout, une surtension/sous-tension, un défaut d'alimentation, un watchdog expiré ou la perte d'un heartbeat retire l'autorisation.
- `LOCAL_OWNER_VALID` représente une session de lecture admise localement ; elle ne peut pas être pilotée par un paquet hôte brut.
- L'absence d'alimentation de la logique de commande doit maintenir les gates inactives.
- Les timeouts et temps de coupure seront fixés après choix du watchdog et calcul des délais des transceivers ; aucune valeur arbitraire n'est introduite ici.

Cette permission autorise uniquement les émissions nécessaires aux lectures diagnostiques. Le refus des services d'écriture reste une responsabilité logicielle distincte. Aucun chemin d'écriture n'est activé.

## 4. Table d'états

| État | Condition | HS-CAN | SWCAN | BENCH |
|---|---|---|---|---|
| `OFF` | alimentation absente | standby | MODE0/1 bas, TX inactif | coupé |
| `STARTUP` | rails en montée/reset | standby | Sleep Mode | coupé |
| `IDLE` | rails bons, heartbeats stables, aucune session | standby | Sleep Mode | coupé |
| `READ_SESSION` | propriétaire local valide et conditions matérielles bonnes | TX autorisé via gate | mode explicitement sélectionné, TX via gate | coupé |
| `FAULT` | watchdog, défaut rail, heartbeat absent ou défaut matériel | retour standby | Sleep Mode, TX inhibé | coupé |

Une session de lecture n'est ni une identification ECU ni une qualification de véhicule. La permission est retirée à la fermeture de session, à l'annulation, au timeout, à la déconnexion ou au changement de génération de session.

## 5. Raccordement des transceivers

### HS-CAN — TCAN1042V-Q1 candidat
- `HS_STB_SAFE` est rappelé matériellement haut/standby.
- STB ne dépend pas exclusivement d'une GPIO STM32.
- TXD est maintenu récessif en défaut par une gate indépendante ou une topologie de sécurité équivalente.
- RXD reste une entrée de réception référencée à VIO ; l'interlock d'émission ne doit pas charger/court-circuiter RXD.
- Pas de terminaison 120 Ω permanente en configuration véhicule.

### SWCAN — NCV7356D1R2G SOIC-8 candidat
- SWCAN reste physiquement séparé du HS-CAN.
- MODE0=0 et MODE1=0 maintiennent le NCV7356 en Sleep Mode selon la feuille fabricant déjà consignée.
- Les rappels bas doivent rester efficaces pendant reset, boot, absence d'alimentation MCU et haute impédance.
- TXD est maintenu inactif par une gate indépendante ; le niveau haut correspond à l'état récessif.
- L'activation de MODE et TXD ne se produit qu'après autorisation matérielle et sélection explicite du profil SWCAN.

## 6. Séquencement

1. Entrée DLC et alimentation : protections et pré-régulation ; les sorties transceivers restent inactives par rappels matériels.
2. Reset des deux MCU maintenu tant que `PWR_GOOD_SYS` n'est pas établi.
3. Démarrage ESP32-S3/STM32G4 et contrôle temporel des deux heartbeats ; aucune émission autorisée.
4. Le propriétaire local initialise une session de lecture et présente `DIAG_SESSION_REQ` après admission du transport/profil.
5. Le circuit indépendant vérifie les conditions avant de lever l'inhibition.
6. Fin de lecture, annulation, timeout ou déconnexion : retrait de `DIAG_SESSION_REQ`, fermeture du transport, retour à `IDLE`.
7. Si la commande logicielle ne revient pas à IDLE, le watchdog matériel retire la permission et force `FAULT`.

L'ordre précis reset/PGOOD/heartbeat dépendra du superviseur et des modules réellement sélectionnés.

## 7. Testpoints et placement

Prévoir des testpoints protégés : `VBAT_PROT`, `+5V_SYS`, `+3V3_SYS`, `PWR_GOOD_SYS`, heartbeats, `BUS_TX_ALLOW`, `HS_STB_SAFE`, `SWCAN_TX_GATE`, TXD/RXD des deux voies et SPI. Aucun testpoint ni jumper ne doit permettre de forcer TX ou de contourner le superviseur.

Placer le superviseur près de l'étage de puissance et des gates TX. Les chemins de défaut doivent être courts et indépendants des deux MCU. Ne pas couper le plan de référence sous les paires USB/CAN sans justification CEM.

## 8. Décisions avant capture KiCad finale

1. Sélectionner le superviseur/watchdog indépendant et établir ses seuils, temporisations et comportement brownout.
2. Sélectionner les gates TXD et vérifier les niveaux, états hors tension et temps de coupure.
3. Définir matériellement `LOCAL_OWNER_VALID` et sa révocation à la déconnexion.
4. Vérifier les resets MCU, séquences d'alimentation et absence de back-power.
5. Sélectionner les TVS/ESD avec tension de service, capacité et énergie compatibles.
6. Vérifier que l'activation des MODE SWCAN ne peut pas contourner l'interlock TX.
7. Terminer les budgets courant, dissipation et thermique avant de choisir buck/eFuse/empreintes.

Aucun MPN de watchdog, gate, buck, eFuse, TVS ou connecteur n'est choisi dans cette spécification. Aucun GPIO de production n'est attribué. Aucun PCB, Gerber, BOM achetable, ERC/DRC ou contrôle électrique n'est revendiqué.
