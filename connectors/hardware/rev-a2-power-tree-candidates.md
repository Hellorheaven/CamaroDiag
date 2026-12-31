# CamaroDiagConnector Rev A2 — architecture d'alimentation et références candidates

**Statut :** sélection préliminaire de circuits intégrés. Ce document n'est pas un schéma de puissance validé, une BOM de fabrication ni une autorisation d'achat en quantité. Les composants de puissance externes, profils transitoires, courants et calculs thermiques restent à fermer.

## 1. Arbre d'alimentation retenu comme base de travail

- Entrée J1962 pin 16 : VBAT véhicule, avec fusible/protection de courant, protection inversion, suppression transitoire et mesure.
- Contrôleur de chemin d'entrée : LM74800-Q1 avec deux MOSFET N externes back-to-back, pour blocage inversion/retour, commande d'activation et coupure surtension.
- Rail système 5 V : buck automobile LM65635-Q1.
- Rail logique 3,3 V : buck TPS62133A-Q1 depuis le 5 V.
- Rail programmable J2534 : convertisseur buck-boost quatre interrupteurs LM5176-Q1, consigne 5 à 20 V, limite de courant matérielle et matrice de sélection des broches.
- SWCAN NCV7356 : VBAT protégé et réseau d'application selon fiche onsemi ; ne pas l'alimenter par le 5 V logique.
- HS-CAN TCAN1042V-Q1 : VCC 5 V, VIO 3,3 V, découplage local et STB en standby par défaut.

Le chemin USB VBUS reste indépendant de VBAT et des sorties programmables ; aucune alimentation ne doit être renvoyée vers l'hôte ou le véhicule.

## 2. Références intégrées candidates

| Référence | MPN / boîtier candidat | Rôle | Données fabricant utiles | Statut |
|---|---|---|---|---|
| U_PWR1 | LM74800QDRRRQ1 / WSON-12 DRR | protection chemin batterie, inversion, coupure surtension avec MOSFET externes | 3–65 V, reverse jusqu'à −65 V, OVP ajustable, back-to-back NFET | candidat retenu pour étude |
| U_BUCK5 | LM65635SRZTRQ1 / WQFN-FCRLF 20 | rail +5V_SYS | 3–65 V DC, transitoire 70 V <100 ms, 3,5 A, AEC-Q100, faible EMI | candidat retenu pour étude |
| U_BUCK3 | TPS62133AQRGTRQ1 / VQFN-16 RGT | rail +3V3_SYS depuis +5 V | 3–17 V, 3 A, AEC-Q100, power-good | candidat retenu pour étude |
| U_PROG | LM5176QPWPRQ1 / HTSSOP-28 PWP | sortie J2534 programmable 5–20 V | buck-boost synchrone 4 interrupteurs, VIN 4,2–55 V, VOUT 0,8–55 V, limite de courant réglable | candidat retenu pour étude |

Les références sont des MPN orderables trouvés dans les catalogues fabricants. Le statut actif ne garantit ni stock immédiat ni adéquation de footprint à la carte ; contrôler la disponibilité, les PCN et le package final au moment de figer la BOM. Les limites VIN 65 V de LM74800 et 55 V de LM5176 sont des contraintes indépendantes, pas des seuils de protection déjà dimensionnés.

## 3. Entrée VBAT et protection

U_PWR1 LM74800-Q1 commande deux MOSFET N externes et permet une architecture de protection contre inversion et retour d'énergie, avec coupure surtension réglable. Le composant a une limite de fonctionnement de 65 V : la stratégie TVS, la tension de coupure, les MOSFETs et le routage doivent donc empêcher tout dépassement de cette limite selon le profil transitoire automobile retenu. Le rail qui alimente U_PROG LM5176-Q1 doit en outre rester dans sa plage d'entrée 4,2–55 V ; son seuil OVP effectif doit être inférieur à 55 V en tenant compte des tolérances, overshoots et transitoires. Si VBAT descend sous 4,2 V pendant le démarrage moteur, la sortie programmable doit être matériellement inhibée, même si le rail 5 V principal continue à fonctionner.

À sélectionner/calculer avant schéma :
- fusible ou eFuse en fonction du courant d'entrée maximal, du câble, du connecteur et du courant de défaut ;
- MOSFETs back-to-back AEC-Q101, VDS, RDS(on), SOA, avalanche, charge de grille, thermique et polarité ;
- TVS automobile avec VRWM, tension de clamp, courant de crête et énergie compatibles avec la source d'impulsion, la résistance de faisceau et la limite du contrôleur ;
- filtre EMI d'entrée, capacités et résistances d'amortissement ;
- seuils UVLO/OVP, hystérésis, délai et réaction au brownout ;
- mesure VBAT et courant avec protection de l'entrée ADC.

Ne pas reprendre automatiquement un TVS SMBJ36CA d'un schéma de référence : le choix dépend du profil ISO/OEM, de l'impédance source, du courant impulsionnel et du niveau de clamp réellement obtenu.

## 4. Rails 5 V et 3,3 V

LM65635-Q1 est choisi comme candidat de buck principal car il est actif, AEC-Q100, accepte 3–65 V continus et des transitoires jusqu'à 70 V pendant moins de 100 ms, et fournit jusqu'à 3,5 A avec une architecture faible EMI. Le 5 V est réservé aux transceivers qui le demandent et aux charges périphériques compatibles.

TPS62133A-Q1 est le candidat de conversion 5 V vers 3,3 V, jusqu'à 3 A. Le budget réel doit être établi par charge :
- ESP32-S3 module, pics RF/USB et courant moyen ;
- STM32G474RET6, horloges, FDCAN et périphériques ;
- trois transceivers CAN/SWCAN et leurs états actifs/veille ;
- logique d'interlock, watchdogs et mesure ;
- pertes et marge thermique.

La valeur de 3 A est une capacité maximale de composant, pas un courant de charge présumé. Fixer la limite réelle par le dimensionnement thermique et le profil d'utilisation simultanée.

## 5. Sortie de tension programmable J2534

LM5176-Q1 est retenu comme candidat de convertisseur buck-boost parce que la sortie demandée doit couvrir 5 à 20 V alors que VBAT peut être inférieur ou supérieur à la consigne. Le contrôleur accepte 4,2 à 55 V et possède une limitation de courant réglable ; il nécessite quatre MOSFETs externes, inductance, mesure de courant et compensation.

La conception doit ajouter :
- consigne analogique pilotée par DAC ou réseau de référence contrôlé, avec plage et défaut bornés matériellement ;
- boucle indépendante de surtension de sortie, détection de tension réelle et coupure ;
- limite de courant source de 150 mA maximum ;
- matrice de routage qui ne connecte la sortie qu'à une broche autorisée à la fois ;
- état PIN_OFF haute impédance (500 kΩ) ;
- voie distincte de court-circuit vers masse sur pin 15, limitée à 300 mA maximum et tension de sortie inférieure à 0,5 V ;
- interdiction matérielle d'activer la tension programmable lorsqu'un PHY de communication occupe la même broche.

Aucune sortie programmable ne doit être activée au reset, à la déconnexion, lors d'un conflit de ressource ou d'un défaut de mesure. Le contrôleur LM5176 seul ne réalise pas ces fonctions de sûreté : les circuits de coupure, mesure et matrice sont à concevoir.

## 6. Décisions encore ouvertes

| Bloc | Décision nécessaire avant BOM/PCB |
|---|---|
| TVS entrée | calcul sur profils transitoires et impédance source |
| MOSFETs U_PWR1 | MPN AEC-Q101, SOA, RDS(on), VDS et thermique |
| Buck 5 V | valeurs L/C/RT/FB, loop stability, EMI, dissipation |
| Buck 3,3 V | valeurs L/C, stabilité, séquencement et charge RF |
| LM5176 | quatre MOSFETs, inductance, sense resistor, compensation, DAC et boucle OVP indépendante |
| pin matrix J2534 | switches/relais, isolement, break-before-make, résistance off et protection broche |
| watchdog/interlock | superviseur indépendant, surveillance de deux heartbeats, logique de fault latch et gates TX par PHY |
| USB | VBUS sense, protection ESD, rôle device et anti-retour |
| masse/EMI | stratégie de retour, shield USB, GND châssis/signal et plan PCB |

## 7. Références fabricants

- TI LM74800-Q1 : https://www.ti.com/product/LM7480-Q1
- TI LM65635-Q1 : https://www.ti.com/product/LM65635-Q1
- TI TPS62133A-Q1 : https://www.ti.com/product/TPS62133A-Q1
- TI LM5176-Q1 : https://www.ti.com/product/LM5176-Q1
- TI TCAN1042V-Q1 : https://www.ti.com/product/TCAN1042V-Q1
- onsemi NCV7356 : https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf
- SAE J2534-1:2022 : https://www.normsplash.com/FreeDownload/175889317/SAE-J-2534-1-0500-2022-en.pdf

Aucune valeur de résistance, capacité, inductance, TVS, fusible, MOSFET externe, seuil OVP ou largeur de piste n'est figée dans cette étape. Aucun test, calcul thermique/transitoire final, ERC/DRC ou raccordement véhicule n'a été effectué.
