# CamaroDiagConnector Rev A1 — feuille de conception HS-CAN

**Statut :** feuille de schéma fonctionnel, non fabricable et non qualifiée sur véhicule. Elle formalise la voie CAN différentielle autour du candidat TI **TCAN1042VDRQ1** en boîtier SOIC-8. Elle ne fige ni la protection de ligne, ni le circuit d'interlock, ni les valeurs de filtrage, ni l'empreinte finale.

## 1. Périmètre et séparation

- J_OBD broche 6 → protection HS-CAN → CANH du transceiver.
- J_OBD broche 14 → protection HS-CAN → CANL du transceiver.
- Le retour de référence est traité séparément dans l'étude de masse et de CEM.
- La voie SWCAN J_OBD-1 / NCV7356 dispose de sa feuille dédiée ; aucun couplage entre les deux voies.
- Pas de terminaison 120 Ω permanente sur le connecteur OBD : le Connector est normalement un nœud de diagnostic raccordé à un bus déjà terminé par le véhicule.

Le rôle du connecteur DLC est celui d'une interface de diagnostic. Toute terminaison ou charge de banc éventuelle doit être optionnelle, explicitement commutable et exclue du chemin véhicule par défaut.

## 2. Brochage U_HS1 — TCAN1042VDRQ1, SOIC-8

| Broche | Signal TI | Net de conception | Raccordement fonctionnel |
|---:|---|---|---|
| 1 | TXD | `HS_TXD_MCU` | STM32G4 FDCAN1_TX via gate matériel indépendant |
| 2 | GND | `GND_VEHICLE` | référence du transceiver, jonction masse à arbitrer par étude CEM |
| 3 | VCC | `+5V_CAN` | alimentation transceiver 5 V régulée et surveillée |
| 4 | RXD | `HS_RXD_MCU` | STM32G4 FDCAN1_RX |
| 5 | VIO | `+3V3_SYS` | alimentation des niveaux logiques MCU 3,3 V |
| 6 | CANL | `HS_CAN_L_IC` | réseau de protection/filtrage puis J_OBD-14 |
| 7 | CANH | `HS_CAN_H_IC` | réseau de protection/filtrage puis J_OBD-6 |
| 8 | STB | `HS_STB` | commande du superviseur/gate ; rappel matériel vers standby |

**Attention aux variantes :** le suffixe « V » apporte VIO. Ne pas substituer TCAN1042 sans suffixe V ou une variante H/HV/G/HGV en réutilisant aveuglément le symbole, les rails ou les valeurs. Vérifier le MPN commandé, le boîtier SOIC-8 exact et sa fiche révisionnée avant création du footprint.

## 3. Domaine d'alimentation et découplage

- `+5V_CAN` alimente VCC pin 3.
- `+3V3_SYS` alimente VIO pin 5 et la logique STM32.
- Placer le découplage local de chaque rail au plus près des broches U_HS1 correspondantes, avec retours courts vers le plan de référence retenu.
- La documentation TI montre un découplage local sur VCC et VIO ; le choix des capacités, leur diélectrique, tension nominale et déclassement doivent être confirmés selon la BOM finale.
- PGOOD, UV/OV et perte de VIO doivent maintenir le TX matériellement inhibé. Le logiciel seul ne constitue pas un interlock d'alimentation.
- Ne pas relier VCC, VIO, VBUS_USB et VBAT_IN ensemble.

## 4. Contrat logique et état sûr

| Signal | Sens | État sûr requis | Règle de conception |
|---|---|---|---|
| `HS_TXD_MCU` | STM32 → U_HS1 | HIGH / récessif | rappel externe récessif ; gate indépendant en série logique ou coupure TXD |
| `HS_RXD_MCU` | U_HS1 → STM32 | entrée 3,3 V | alimentée par VIO ; aucune tolérance 5 V supposée côté MCU |
| `HS_STB` | superviseur + demande MCU | HIGH / standby | rappel matériel vers standby ; MCU ne peut pas forcer seul l'état actif |
| `HS_CAN_H/L` | transceiver ↔ DLC | haute impédance / récessif sans émission | protection et routage différentiel dédiés |

Le TXD est actif à l'état bas pour produire un bit dominant. L'entrée STB est active à l'état haut pour le mode standby. Le circuit de sécurité doit donc imposer le standby et empêcher un état dominant pendant reset, boot, absence d'un rail, watchdog, déconnexion SPI ou défaut du superviseur. La polarité finale du gate doit être vérifiée sur le schéma logique et la datasheet du composant de coupure choisi.

Un signal READY logiciel, un heartbeat MCU ou un bail de session ne remplace pas l'interlock matériel indépendant.

## 5. Chemin de ligne et nets CAO

| Net | Origine | Destination | Statut |
|---|---|---|---|
| `OBD_CAN_H` | J_OBD-6 | protection HS-CAN → `HS_CAN_H_IC` | DLC standard ; câblage véhicule à confirmer par schéma GM millésimé |
| `OBD_CAN_L` | J_OBD-14 | protection HS-CAN → `HS_CAN_L_IC` | DLC standard ; câblage véhicule à confirmer |
| `HS_CAN_H_IC` | U_HS1-7 | protection / filtre / J_OBD-6 | net côté transceiver |
| `HS_CAN_L_IC` | U_HS1-6 | protection / filtre / J_OBD-14 | net côté transceiver |
| `HS_TXD_MCU` | STM32G4 FDCAN1_TX | gate matériel → U_HS1-1 | émission inhibée par défaut |
| `HS_RXD_MCU` | U_HS1-4 | STM32G4 FDCAN1_RX | réception |
| `HS_STB` | superviseur indépendant + commande | U_HS1-8 | standby imposé au reset/défaut |
| `+5V_CAN` | régulateur système | U_HS1-3 | rail surveillé |
| `+3V3_SYS` | régulateur logique | U_HS1-5 | rail surveillé |
| `GND_VEHICLE` | plan/retour de référence | U_HS1-2 | topologie à arbitrer |

## 6. Protection, filtrage et placement

La protection doit être placée au plus près du connecteur J_OBD, avant les longues pistes internes. Le transceiver est placé après cette protection. La paire CANH/CANL doit rester couplée, courte et symétrique, avec un plan de référence continu et sans passage sous les nœuds de commutation du convertisseur.

Les options suivantes restent à dimensionner et ne sont pas des composants sélectionnés :
- protection ESD/surge automobile CANH/CANL : tension de service, capacité, énergie impulsionnelle et comportement différentiel à vérifier ;
- choke de mode commun : seulement si l'analyse CEM et les essais le justifient, avec contrôle de l'impédance et de la distorsion ;
- condensateurs de filtrage : ne pas copier des valeurs d'une carte de référence sans vérifier les marges de signal et le débit visé ;
- résistance de terminaison : absente en configuration véhicule ; footprint de banc éventuellement DNP/commutable, sans chemin de peuplement par défaut.

Ne pas placer de protection capacitive ou de choke arbitraire sur la paire : les valeurs peuvent dégrader les fronts, la symétrie et les marges de communication.

## 7. Testpoints et contrôle de production

Prévoir des points de mesure protégés et sérigraphiés pour :
- `+5V_CAN`, `+3V3_SYS`, `GND_VEHICLE` ;
- `HS_TXD_MCU`, `HS_RXD_MCU`, `HS_STB` ;
- `HS_CAN_H_IC`, `HS_CAN_L_IC`, `OBD_CAN_H`, `OBD_CAN_L`.

Les testpoints de bus ne doivent pas créer de stub long ni exposer de court-circuit facile. Les mesures de résistance de terminaison doivent être faites carte hors tension et sans véhicule raccordé.

## 8. Conditions avant symbole, footprint et PCB

1. Confirmer le MPN exact et le package TCAN1042VDRQ1 disponible à l'achat ; vérifier pinout, VCC/VIO, STB, plages électriques et recommandations de layout dans la révision TI applicable.
2. Choisir le composant de protection CAN et valider sa tension de service, sa capacité et sa tenue aux transitoires du profil véhicule.
3. Définir l'interlock indépendant de TXD/STB, y compris les états de reset, brown-out, rail absent, watchdog et perte de communication inter-MCU.
4. Dimensionner `+5V_CAN` et `+3V3_SYS` avec les budgets de courant, dissipation et température.
5. Arrêter la stratégie de masse/châssis après revue CEM et mécanique du connecteur.
6. Confirmer le faisceau et la présence réelle de HS-CAN sur le véhicule cible par documentation GM exacte ; le brochage normalisé du DLC ne certifie pas à lui seul le routage d'un millésime/marché donné.
7. Créer symbole/empreinte depuis le package exact, puis schéma KiCad, ERC, PCB, DRC et revue de fabrication.

## Source fabricant

- [TI — TCAN1042-Q1 / TCAN1042V-Q1 datasheet, SLLSES9D](https://www.ti.com/lit/ds/symlink/tcan1042v-q1.pdf) : pin functions, variantes VCC/VIO, STB, application 3,3 V et recommandations de layout.

**Livrable actuel :** contrat de câblage et feuille fonctionnelle HS-CAN pour préparation CAO. Ce document n'est pas un schéma électrique vérifié, une BOM achetable, un PCB fabricable, un Gerber ou une qualification de bus.


## 9. Candidat de protection ESD — TI ESD2CANFD36-Q1

Candidat précis pour la protection ESD de la paire HS-CAN : TI ESD2CANFD36-Q1, boîtier DBZ / SOT-23-3. La page TI le liste actif ; la datasheet SLVSH16B Rev. B (juin 2025) donne 36 V de tension de service, deux canaux bidirectionnels, capacité typique 2,8 pF, AEC-Q101, ±18 kV IEC 61000-4-2 et 3 A impulsionnels IEC 61000-4-5 pour la variante FD.

| Broche DBZ | Net |
|---:|---|
| 1 | HS_CAN_H_IC / CAN-H |
| 2 | HS_CAN_L_IC / CAN-L |
| 3 | GND_PROTECT |

Placer au plus près de J_OBD, avant le transceiver, avec un retour GND court. Les nets côté DLC (OBD_CAN_H/L) restent distincts des nets côté transceiver (HS_CAN_H_IC/L_IC) ; la protection doit être explicitement représentée dans la capture et ne doit pas être contournée par une fusion de nets.

Ce composant ESD n'est ni un clamp load-dump ni une protection contre court-circuit batterie appliqué à CANH/CANL. La coordination avec la protection transitoire globale, le plan GND et les défauts de ligne reste à qualifier. MPN candidat ESD2CANFD36QDBZRQ1 ; confirmer le suffixe exact et le footprint DBZ avant achat/CAO.

Source : [TI ESD2CANxx36-Q1 datasheet, SLVSH16B Rev. B](https://www.ti.com/lit/ds/symlink/esd2can36-q1.pdf).
