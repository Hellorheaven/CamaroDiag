# CamaroDiagConnector Rev A1 — feuille de conception SWCAN

**Statut :** feuille de schéma de principe documentée, non fabricable et non qualifiée sur véhicule. Elle formalise la voie SAE J2411 Single-Wire CAN autour du candidat exact NCV7356D1R2G (SOIC-8). Elle ne constitue pas un fichier KiCad ni une approbation de BOM.

## 1. Périmètre et séparation

- Entrée véhicule : J_OBD broche 1 → protection dédiée SWCAN → U5 NCV7356D1R2G.
- Le HS-CAN demeure une voie séparée : J_OBD broches 6/14 → protection HS-CAN → transceiver HS-CAN.
- Aucun couplage direct entre OBD_SWCAN et OBD_CAN_H/L.
- Le réseau SWCAN n'est pas un CAN différentiel : ne pas appliquer la terminaison 120 Ω de HS-CAN.
- Le circuit de programmation BENCH est hors de cette feuille.

## 2. Brochage U5 — NCV7356D1R2G SOIC-8

| Broche | Signal | Net proposé | Connexion |
|---:|---|---|---|
| 1 | TxD | SWCAN_TXD | sortie logique STM32G4 via interlock TX matériel indépendant |
| 2 | MODE0 | SWCAN_MODE0 | commande mode via autorisation matérielle ; rappel externe bas |
| 3 | MODE1 | SWCAN_MODE1 | commande mode via autorisation matérielle ; rappel externe bas |
| 4 | RxD | SWCAN_RXD | entrée STM32G4 ; pull-up vers +3V3 candidat |
| 5 | VBAT | VBAT_SWCAN_PROT | batterie protégée, jamais +5V logique |
| 6 | LOAD | SWCAN_LOAD | réseau de charge défini par le circuit d'application |
| 7 | CANH | SWCAN_CANH | réseau de filtrage/protection puis J_OBD-1 |
| 8 | GND | GND_VEHICLE | retour selon stratégie de masse/CEM à décider |

**Important :** le SOIC-14 NCV7356D2R2G a un brochage différent. Toute substitution de boîtier impose une nouvelle revue de symbole, footprint et netlist.

## 3. Topologie de principe issue du circuit d'application onsemi

~~~text
J_OBD-1 -- protection ESD -- BUS_NODE --+-- L_SW 47 uH --+-- U5 pin 7 CANH
                                        |                 |
                                        +-- R_BYP 1 kOhm -+

U5 pin 7 CANH -- R_LOAD 6.49 kOhm -- U5 pin 6 LOAD
VBAT_IN -- D_REV -- VBAT_SWCAN_PROT -- U5 pin 5 VBAT
                           |
                           +-- C_VBAT >1 uF -- GND
                           +-- C_DEC 100 nF -- GND
                           +-- C_CANH 100 pF -- U5 pin 7 CANH
BUS_NODE -- C_BUS 100 pF -- GND
BUS_NODE -- D_ESD -- GND
U5 pin 4 RxD -- R_RX 2.7 kOhm -- +3V3_SYS (candidate, to be confirmed)
STM32 TX -- independent TX gate -- U5 pin 1 TxD
supervisor-gated MODE0/MODE1 -- U5 pins 2/3; both pulled low by default
~~~

Ce schéma textuel explicite les branches série/parallèle pour éviter toute ambiguïté de lecture. Dans la feuille CAO, reprendre explicitement le circuit d'application fabricant : capacité 100 pF entre VBAT et CANH, réseau CANH–LOAD, inductance 47 µH avec résistance 1 kΩ en parallèle, capacité 100 pF côté bus et protection ESD. La protection de bus devra être re-sélectionnée selon la capacité, la tension de service, l'énergie et le profil de transitoires réellement visé.

## 4. Valeurs et comportement relevés dans la fiche onsemi

| Élément | Valeur/référence du circuit d'application SOIC-8 | Traitement Rev A1 |
|---|---|---|
| D_REV | MRA4004T3 en série sur VBAT | référence d'application seulement ; vérifier le besoin face à la protection d'entrée globale |
| C_VBAT | capacité recommandée supérieure à 1 µF au nœud VBAT_ECU | valeur minimale de référence, à dimensionner avec transitoires et stabilité |
| C_DEC | 100 nF local sur VBAT | à placer près de U5 |
| R_RX | 2.7 kΩ typique | résistance de charge typique RxD ; adaptation du pull-up à +3V3 requise pour le STM32 |
| C_VBAT_CANH | 100 pF | référence d'application, vérifier tension nominale et placement |
| R_LOAD | 6.49 kΩ entre CANH et LOAD | réseau de charge fonctionnel, ne pas supprimer |
| L_SW | 47 µH en série avec bus | composant et courant à sélectionner selon l'application |
| R_BYP | 1 kΩ en parallèle sur L_SW | réseau de l'application fabricant |
| C_BUS | 100 pF bus vers GND | référence à requalifier avec protection ESD et faisceau |
| D_ESD | NUP1105L dans le dessin fabricant | candidat historique, ne pas figer sans étude ESD/capacité/disponibilité |

La fiche fabricant présente les caractéristiques sur 5–27 V, mais précise un fonctionnement complet sur 6–18 V ; entre 18 et 27 V, le fonctionnement normal est limité à une minute à 85 °C. Entre 5 et 6 V, le fonctionnement normal est possible avec niveaux dominants et seuils de réception réduits. La broche VBAT est alimentée depuis le nœud batterie protégé du circuit d'application. Ce n'est pas une broche VCC 5 V logique : **ne pas connecter U5 pin 5 à +5V_SYS**. La voie doit conserver un net batterie protégé dédié. Ces limites du transceiver ne qualifient pas l'entrée VBAT de la carte.

## 5. Niveaux logiques et état sûr

- TXD et MODE0/MODE1 acceptent les niveaux logiques 3.3 V/5 V selon les caractéristiques fabricant.
- MODE0=0 et MODE1=0 placent U5 en Sleep Mode. Prévoir des rappels externes vers GND afin de conserver le sommeil pendant reset, boot, absence d'alimentation MCU ou haute impédance.
- Ne pas relier directement les broches MODE à des GPIO non protégées : leur mise à l'état actif doit être conditionnée par le circuit d'autorisation indépendant.
- TXD haut/flottant correspond à l'état bus récessif ; le transceiver dispose d'une source de rappel interne active en modes actifs. Le contrôleur ne doit pas pouvoir forcer un état dominant sans autorisation matérielle.
- RxD est une sortie transistorisée qui nécessite un chemin de rappel. Le schéma d'application fabricant utilise un rappel 2.7 kΩ vers l'alimentation du contrôleur (+5 V dans son exemple). Pour l'interface STM32 3.3 V, un rappel vers +3V3_SYS est le candidat privilégié afin de ne pas appliquer 5 V à l'entrée MCU ; conserver 2.7 kΩ comme point de départ typique et confirmer le courant bas, les marges logiques et les fuites sur la fiche de la variante exacte.
- Ne pas utiliser le mode High-Speed comme mode de découverte automatique. Le mode normal J2411 et le mode de téléchargement haut débit ont des conditions de bus et d'utilisation distinctes.

## 6. Références de nets à créer en CAO

| Net | Origine | Destination | État |
|---|---|---|---|
| OBD_SWCAN | J_OBD-1 | protection ESD → réseau L/R/C → U5-7 | fonction DLC candidate à confirmer sur Camaro |
| VBAT_SWCAN_PROT | protection entrée véhicule | U5-5 et condensateurs locaux | tension batterie protégée, 5–27 V opérationnels |
| SWCAN_TXD | STM32G4 + gate indépendant | U5-1 | non autorisé par défaut |
| SWCAN_RXD | U5-4 | STM32G4 | pull-up logique 3.3 V candidat |
| SWCAN_MODE0 | superviseur/gate + MCU | U5-2 | rappel bas |
| SWCAN_MODE1 | superviseur/gate + MCU | U5-3 | rappel bas |
| SWCAN_LOAD | U5-6 | R_LOAD depuis U5-7 | réseau requis |
| GND_VEHICLE | retour véhicule | U5-8, protection et découplage | jonction avec GND_LOGIC à arbitrer |

## 7. Décisions restant ouvertes avant symbole/PCB

1. Confirmer l'utilisation de DLC-1 sur le véhicule cible par schéma GM millésimé/marché et observation du faisceau.
2. Sélectionner la protection ESD et confirmer sa capacité et sa tenue aux transitoires SWCAN.
3. Calculer le comportement de la branche batterie protégée U5 VBAT, y compris inversion, surtension, dissipation et chute de la protection série.
4. Confirmer le pull-up RxD 3.3 V et les seuils STM32 avec la variante exacte, ou retenir une adaptation de niveau.
5. Définir le gate indépendant de TXD/MODE0/MODE1 et ses états au reset/perte de rails ; aucune GPIO MCU ne remplace cet interlock.
6. Revoir la topologie du filtre SWCAN et les valeurs de l'application fabricant pour la longueur de faisceau et l'environnement électromagnétique de la Camaro.
7. Vérifier MPN, disponibilité, footprint SOIC-8, orientation pin 1, dégagement cuivre et dissipation.

## Sources fabricant

- [onsemi NCV7356 datasheet Rev. 14 (février 2026)](https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf) — brochage, caractéristiques, états MODE, circuit d'application Figure 11 (SOIC-8).
- [STM32G474RE datasheet](https://www.st.com/resource/en/datasheet/stm32g474re.pdf) — niveaux et caractéristiques d'entrée MCU.