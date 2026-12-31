# CamaroDiagConnector Rev A2 — matrice des contrôleurs et canaux bus

**Statut :** budget d'architecture logique. MPN des contrôleurs externes, allocation des pins, PHY finaux, protections et routage restent à sélectionner et vérifier. Aucun schéma de fabrication n'est défini ici.

## 1. Objectif simultané

Le benchmark VCX FD annonce trois canaux CAN FD simultanés. CamaroDiagConnector doit préserver ces trois voies sans les consommer pour des protocoles classiques :
- CAN-FD A, B et C simultanés ;
- SWCAN SAE J2411 indépendant ;
- Mid-Speed / fault-tolerant CAN ISO 11898-3 indépendant lorsqu'il est présent sur la cible ;
- DoIP Ethernet indépendant du bus CAN.

Le minimum de trois CAN FD ne doit pas être atteint en partageant un contrôleur entre trois réseaux qui ne peuvent pas fonctionner simultanément.

## 2. Matrice contrôleur ↔ PHY

| Canal logique | Contrôleur de liaison proposé | PHY dédié | Etat |
|---|---|---|---|
| CAN-FD A | STM32G474 FDCAN1 (prototype) | ISO 11898-2 automotive, 1 voie | candidat |
| CAN-FD B | STM32G474 FDCAN2 (prototype) | ISO 11898-2 automotive, 1 voie | candidat |
| CAN-FD C | STM32G474 FDCAN3 (prototype) | ISO 11898-2 automotive, 1 voie | candidat |
| SWCAN / Low-Speed GMLAN | contrôleur CAN externe indépendant (classique CAN suffisant) | NCV7356 ou remplaçant SAE J2411 | contrôleur à sélectionner ; PHY candidat |
| Mid-Speed / fault-tolerant CAN | second contrôleur CAN externe indépendant | TJA1055T/3/2Z ou PHY ISO 11898-3 qualifié | contrôleur à sélectionner ; PHY candidat |
| DoIP | MAC Ethernet du domaine réseau + PHY Ethernet véhicule | PHY Ethernet automotive / protection adaptée | architecture à détailler |

Le contrôleur CAN externe de SWCAN et celui de Mid-Speed ne doivent pas être un seul contrôleur commuté entre les deux si la simultanéité est une exigence. Deux circuits mono-voie indépendants sont la solution de référence de cette matrice. Une solution multi-canaux intégrée est acceptable si chaque canal reste réellement indépendant.

## 3. Pourquoi l'ancien mapping doit être remplacé

L'ancien tableau affectait FDCAN3 au NCV7356/SWCAN et un MCP2518FD externe au Mid-Speed. Cette répartition ne laissait que deux contrôleurs FDCAN pour le CAN FD simultané. Elle est donc incompatible avec la cible VCX FD.

Nouvelle affectation logique :
- FDCAN1 → CAN-FD A ;
- FDCAN2 → CAN-FD B ;
- FDCAN3 → CAN-FD C ;
- contrôleur externe #1 → SWCAN + NCV7356 ;
- contrôleur externe #2 → Mid-Speed + TJA1055.

Le MCP2518FD peut rester un candidat pour chacun des contrôleurs externes, mais il faut deux contrôleurs distincts si les deux réseaux doivent être simultanés. Ne pas considérer le PHY comme contrôleur de protocole : NCV7356 et TJA1055 ne génèrent ni n'arbitrent les trames CAN.

## 4. Conséquences d'interface MCU

Les deux contrôleurs externes peuvent partager un bus SPI si les conditions suivantes sont remplies :
- CS_N distinct pour chaque contrôleur ;
- IRQ_N distinct et routé directement vers des entrées MCU adaptées ;
- RESET_N et état de démarrage définis ;
- horloge de référence par contrôleur selon la datasheet exacte ;
- budget de débit SPI calculé pour trafic simultané des deux réseaux ;
- arbitrage DMA/IRQ et horodatage cohérents ;
- aucune IRQ temps réel critique routée uniquement via l'expander GPIO.

Le pinout STM32G474 actuel ne contient pas encore deux jeux CS/IRQ validés. Il doit être refait après choix des contrôleurs et validation des conflits AF, clocks, DMA et latences. L'expander TCA9539 ne doit gérer que les demandes lentes de mode/enable, jamais les interruptions CAN temps réel ni une fonction de sécurité.

## 5. Règles PHY et sécurité

- Chaque CAN-FD A/B/C reçoit son propre PHY ISO 11898-2, sa protection, son enable/standby, son retour défaut et sa gate TX.
- SWCAN utilise un PHY SAE J2411 propre et ne doit pas être annoncé CAN FD.
- Mid-Speed/fault-tolerant utilise un PHY ISO 11898-3 distinct ; TJA1055T/3/2Z est un candidat, pas encore une validation du profil GM sur chaque véhicule.
- Aucun contrôleur ne doit relier deux réseaux véhicules simultanément par une matrice analogique.
- Les terminaisons CAN ne sont ajoutées que si le profil et la norme l'exigent ; aucune terminaison 120 Ω permanente ne doit charger arbitrairement le réseau véhicule.
- L'interlock matériel inhibe chaque TX indépendamment et dispose d'une coupure globale prioritaire.

## 6. Points à fermer avant schéma

1. Confirmer le nombre de réseaux réellement simultanés dans le périmètre multimarque retenu.
2. Choisir les contrôleurs externes avec MPN exact et statut lifecycle.
3. Vérifier les fréquences quartz, SPI, DMA, IRQ, timestamp et buffers en pire cas.
4. Sélectionner les PHY et protections exacts selon les niveaux bus et transitoires.
5. Refaire le pinout complet et le diagramme de clock/reset.
6. Concevoir la matrice DLC avec exclusivité matérielle.
7. Produire les feuilles KiCad puis ERC/DRC lors d'une phase de validation autorisée.

## 7. Conclusion

Le budget provisoire est de **cinq contrôleurs CAN indépendants** pour trois CAN FD + SWCAN + Mid-Speed simultanés, plus un chemin Ethernet DoIP. Ce nombre est une cible d'architecture, pas une liste de composants approuvée. Toute réduction du nombre de contrôleurs doit démontrer que la simultanéité demandée reste possible.
