# CamaroDiagConnector Rev A2 — étude de la couche physique J1850 VPW/PWM

**Statut :** architecture de voie et étude de composants. Aucun circuit d'émission/réception n'est encore approuvé pour capture PCB.

## 1. État des composants intégrés historiques

| Composant | Protocole | Statut fabricant | Décision |
|---|---|---|---|
| NXP AU5780A | J1850 VPW | référence historique, obsolète / non fabriquée | exclue de la BOM de production |
| NXP MC33390 | J1850 VPW | produit archivé, plus fabriqué, aucun remplacement proposé | exclu |
| NXP MC33990 | J1850 VPW | documentation ancienne, disponibilité/cycle de vie non confirmés | ne pas acheter |
| STN1110 / STN1170 | interface OBD intégrée, circuits J1850 inclus | microcontrôleurs d'interface, pas un PHY autonome à intégrer comme simple transceiver | références d'architecture uniquement |

Aucun PHY VPW intégré actuellement actif et clairement orderable n'a été validé dans les recherches fabricants. Il ne faut pas bâtir le PCB autour d'un stock ancien AU5780A/MC33390.

## 2. Architecture discrète retenue comme piste

Une seule voie J1850 physique est utilisée à la fois, mais elle doit supporter deux profils électriques :

- **VPW :** voie bus simple, modulation variable pulse width, niveau haut nominal autour de 7 V, étage BUS+ dédié, réception à seuil et filtrage adaptés.
- **PWM :** voie différentielle BUS+/BUS−, 5 V nominal, deux étages de commande séparés et récepteur différentiel adapté.

Blocs nécessaires :
1. rail V_J1850 sélectionnable 5 V / 7 V ;
2. driver BUS+ limité en courant et protégé contre court-circuit à masse/batterie ;
3. driver BUS− pour PWM uniquement, avec état haute impédance en VPW ;
4. récepteur VPW sur BUS+ ;
5. récepteur PWM différentiel BUS+ / BUS− ;
6. comparateurs avec seuils/hystérésis et sorties 3,3 V ;
7. gates matériels TX et détection de fault ;
8. ESD/TVS et résistances série selon capacité de bus, sans capacité parasite excessive.

Le rail programmable LM5176-Q1 décrit dans le document d'alimentation peut être étudié comme source commune 5–7 V de cette voie et comme source J2534 programmable, mais uniquement avec une matrice de sélection matérielle break-before-make et une exclusivité de ressources. Les profils J1850 et l'alimentation programmable sur les broches J2534 ne doivent jamais être reliés simultanément au même bus ni à la même broche.

## 3. Référence d'architecture, pas de copie de schéma

La datasheet STN1110 décrit les fonctions d'un PHY J1850 discret : source V_J1850 commutable entre niveaux VPW/PWM, driver BUS+, driver BUS−, récepteur PWM et récepteur VPW. Elle confirme que la couche physique ne se résume pas à un transceiver CAN ou à une GPIO UART.

Cette documentation est utilisée uniquement pour établir la décomposition fonctionnelle. Les valeurs de résistances, seuils, MOSFETs et protections doivent être recalculées depuis les exigences SAE J1850 applicables et les composants sélectionnés ; aucun schéma tiers n'est copié tel quel.

## 4. Composants à sélectionner

| Bloc | Candidat de recherche | Critères obligatoires |
|---|---|---|
| Buck-boost rail 5–7 V | LM5176-Q1 déjà candidat dans l'arbre d'alimentation | boucle stable sur 5/7 V, limitation de courant, mesure, OVP indépendante |
| Driver BUS+ | MOSFET/driver AEC-Q101 à sélectionner | SOA, RDS(on), VDS, courant de court-circuit, dissipation, slew-rate |
| Driver BUS− | MOSFET/driver AEC-Q101 à sélectionner | faible capacité, commutation rapide, état off sûr |
| Réception | comparateur automobile double ou quadruple à sélectionner | plage de mode commun, seuils, hystérésis, propagation, sortie compatible 3,3 V |
| Protection | TVS/ESD automobile par ligne à sélectionner | capacité faible, tenue transitoire, tension de clamp et fuite |
| Mesure | shunt + amplificateur de courant ou comparateur de surintensité | coupure matérielle et latched fault |

Aucun MPN discret n'est approuvé tant que les limites électriques SAE et les calculs de courant/thermique ne sont pas écrits.

## 5. Données nécessaires pour fermer le schéma

- limites électriques et chronogrammes exacts SAE J1850 VPW et PWM ;
- conditions de charge, impédances, capacité de bus et seuils de réception ;
- profils de court-circuit, batterie inversée, load-dump et ESD ;
- séquences d'activation, de réception seule, émission, loopback et arrêt ;
- courant de sortie maximal et dissipation thermique ;
- compatibilité des timings de capture avec les timers STM32G474 ;
- arbitrage avec la sortie programmable J2534 et le pin map J1962.

## 6. Sources de recherche

- NXP MC33390 : https://www.nxp.com/products/MC33390 — page officielle indiquant produit archivé, plus fabriqué, sans remplacement.
- NXP AU5780A : https://media.digikey.com/pdf/Data%20Sheets/NXP%20PDFs/AU5780A_2.pdf — datasheet historique VPW.
- NXP MC33990 : https://www.nxp.com/docs/en/data-sheet/MC33990.pdf — transceiver VPW historique.
- STN1110 datasheet : https://cdn.sparkfun.com/assets/6/4/9/f/6/stn1110-ds.pdf — décomposition de la voie J1850, utilisée comme référence d'architecture seulement.
- SAE J2534-1:2022 : https://www.normsplash.com/FreeDownload/175889317/SAE-J-2534-1-0500-2022-en.pdf.

Aucun circuit J1850 n'est encore prêt pour le PCB. La voie ne doit pas être déclarée supportée par le firmware tant que le schéma, les timings et les vérifications électriques ne sont pas établis.
