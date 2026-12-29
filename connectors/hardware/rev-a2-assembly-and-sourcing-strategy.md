# CamaroDiagConnector Rev A2 — stratégie d'assemblage sans soudure CMS utilisateur

**Statut :** règle de conception et stratégie d'approvisionnement. Ce document ne constitue pas un schéma électrique, une BOM finale, une qualification automobile ni une autorisation de fabrication.

## 1. Exigence utilisateur non négociable

L'assemblage final doit être réalisable sans station à air chaud, fer à panne fine, microscope, pochoir de pâte à braser ou reprise manuelle de composants CMS.

**Aucun composant CMS ne doit être confié à l'utilisateur pour soudure ou reprise.** Les CMS indispensables seront :
- soit déjà montés sur un module acheté assemblé ;
- soit assemblés par le fabricant du PCB dans une commande PCBA ;
- soit remplacés par une solution traversante ou un sous-ensemble prêt à connecter, si cela ne dégrade pas la sécurité ni les performances.

L'utilisateur sait réaliser des soudures traversantes (THT) avec un fer classique. Nous pouvons donc laisser certains composants THT simples à monter par lui, si cela facilite le prototype ou réduit le coût. Les CMS, y compris les composants fins ou les connecteurs CMS, seront toujours assemblés en usine. Les faisceaux restent présertis par le fournisseur.

## 2. Deux niveaux de réalisation

### A. Prototype de banc — cartes et modules préassemblés

Pour avancer sans fabriquer immédiatement une carte complexe :
- utiliser des cartes de développement déjà assemblées pour les processeurs ;
- utiliser des modules transceiver/PHY préassemblés uniquement lorsqu'ils exposent les signaux nécessaires et que leurs limites électriques sont documentées ;
- relier les sous-ensembles avec des faisceaux détrompés et des connecteurs verrouillables ;
- garder les protections et l'interlock sur une carte porteuse dédiée, sans câblage volant sur les lignes véhicule ;
- identifier clairement chaque module comme prototype de banc, jamais comme interface prête à connecter à une voiture.

Un module de loisir ou une carte d'évaluation ne devient pas automatiquement adapté à l'environnement automobile. Il faut vérifier tension, température, protection, isolation éventuelle, disponibilité, brochage et comportement au défaut.

### B. Carte intégrée — PCBA assemblée par le fabricant

Pour la version compacte et robuste :
- concevoir les circuits imprimés avec les CMS indispensables ;
- commander les cartes avec assemblage SMT/THT auprès d'un fabricant PCBA ;
- faire livrer les cartes terminées, inspectées et repérées ;
- conserver des connecteurs traversants ou connecteurs carte-à-carte verrouillables pour les sous-ensembles remplaçables ;
- prévoir les points de test accessibles et un contrôle de programmation en usine ou sur banc, sans soudure utilisateur.

Le choix du fabricant et du procédé d'assemblage interviendra après fermeture du schéma et des empreintes. Aucun prix ni délai n'est garanti à ce stade.

## 3. Partition matérielle recommandée

| Sous-ensemble | Stratégie d'assemblage | Connexion utilisateur |
|---|---|---|
| Processeur réseau / hôte | Module préassemblé au prototype ; module ou PCBA assemblé en usine en version intégrée | Connecteur verrouillable |
| Processeur temps réel | Carte/module préassemblé au prototype ; CMS montés en usine en version intégrée | Connecteur verrouillable |
| Canaux HS-CAN / CAN FD | Transceivers et protections CMS montés en usine, ou modules qualifiés préassemblés au prototype | Faisceaux/connecteurs détrompés |
| SWCAN et Mid-Speed CAN | Sous-cartes ou PCBA usine ; aucun PHY nu à souder par l'utilisateur | Connecteurs dédiés |
| K-Line, LIN, J1850 | Sous-ensembles préassemblés ; drivers discrets uniquement sur PCBA usine | Connecteurs dédiés |
| DoIP Ethernet | PHY, magnétics et protections assemblés en usine ou module Ethernet documenté | RJ45/USB-C selon l'architecture |
| Alimentation et protection VBAT | Carte de puissance assemblée en usine ; composants de puissance accessibles seulement si remplaçables sans soudure | Connecteurs verrouillés et borniers protégés |
| Matrice DLC et interlocks | Carte dédiée assemblée en usine ; aucun relais ou switch à câbler librement | Connecteur DLC et faisceaux internes |
| Boîtier | Pièces mécaniques standard, inserts et vis | Tournevis standard |
| Faisceaux | Câbles sertis industriellement, détrompés et étiquetés | Plug-and-play / vis |

Cette partition est une cible d'organisation. Elle ne fige ni le nombre final de cartes ni les références de composants.

## 4. Règles de conception PCB pour éviter les opérations fines

1. Aucun composant CMS en vrac dans le kit utilisateur.
2. Aucun connecteur CMS nécessitant une soudure manuelle.
3. Tous les connecteurs manipulés par l'utilisateur doivent être traversants ou montés en usine.
4. Utiliser des connecteurs verrouillables, polarisés et de familles limitées pour éviter les inversions.
5. Séparer les cartes de puissance, de protocoles véhicule et de calcul lorsque cela réduit les risques et facilite le remplacement.
6. Prévoir des points de fixation, entretoises, détrompeurs, sérigraphie lisible et accès aux vis.
7. Éviter les nappes FFC/FPC fragiles pour les liaisons fréquemment manipulées ; préférer des faisceaux verrouillés adaptés au courant et au débit.
8. Ne pas utiliser de breadboard, Dupont ou fils volants sur les circuits reliés au DLC.
9. Prévoir un remplacement de sous-carte complet plutôt qu'une réparation CMS par l'utilisateur.
10. Ne pas agrandir arbitrairement les empreintes ou remplacer un composant par une version THT si cela compromet les performances, les distances d'isolement ou la tenue automobile.

## 5. Règles d'achat et de nomenclature

La future nomenclature devra séparer explicitement :
- **PCBA assemblée** : référence de carte, révision, quantité, fabricant et statut d'assemblage ;
- **module préassemblé** : référence exacte, fabricant, brochage, limites et statut de qualification ;
- **connectique/faisceau** : boîtier, contacts, section de fil, outil de sertissage requis côté fabricant et longueur ;
- **mécanique** : boîtier, vis, entretoises, supports ;
- **consommables/outillage utilisateur** : uniquement outils courants de montage, sans équipement de soudure CMS.

Aucune ligne ne doit être marquée « acheter » tant que le MPN exact, la fiche constructeur, le footprint, les contraintes électriques et le statut de disponibilité n'ont pas été vérifiés. Les cartes de développement ne doivent pas être confondues avec la BOM de la version intégrée.

## 6. Contrat de livraison PCBA

Avant de commander une carte assemblée, le dossier devra contenir :
- schéma électrique relu et nomenclature avec MPN exacts ;
- fichiers de fabrication et d'assemblage cohérents (Gerber/ODB++, perçages, BOM, pick-and-place, notes d'assemblage) ;
- empreintes et orientations vérifiées ;
- règles de fabrication, épaisseurs cuivre, stack-up, impédances et finitions définies ;
- exigences de contrôle visuel/AOI et traçabilité ;
- procédure de programmation et contrôle de banc ;
- procédure de test de sécurité électrique et critères d'acceptation ;
- version matérielle et firmware compatibles.

Cette liste décrit les prérequis futurs. Aucun fichier de fabrication n'est déclaré disponible aujourd'hui.

## 7. Conséquences pour l'architecture Rev A2

- Les ESP32-S3 et STM32G474 sur cartes de développement restent acceptables pour le prototype de banc, mais ne doivent pas dicter à eux seuls le format de la version intégrée.
- Les PHY CAN, K-Line, LIN et Ethernet CMS ne seront pas soudés par l'utilisateur.
- Les composants de protection, de commutation DLC et d'interlock seront assemblés en usine sur des cartes identifiées.
- Les modules tiers ne seront retenus que si leurs interfaces, performances et protections sont compatibles avec l'architecture autonome CamaroDiagConnector.
- Les fonctions électriques critiques ne seront jamais remplacées par un simple adaptateur USB/OBD externe : le Connector conserve ses propres transceivers, protections, matrice DLC et interlocks.
- Le benchmark VXDIAG VCX FD reste une référence fonctionnelle ; cette stratégie d'assemblage est une contrainte de réalisation propre à CamaroDiagConnector.

## 8. État et prochaines décisions

**Décidé :** aucune soudure CMS utilisateur ; soudure THT utilisateur possible pour les composants simples et accessibles ; PCBA usine pour tous les CMS et les fonctions critiques.

**À décider après fermeture de l'architecture électrique :** nombre de cartes, formats de modules, familles de connecteurs, fabricant PCBA, stack-up, épaisseur cuivre, coûts et quantité minimale.

**Non réalisé :** schéma KiCad, PCB, fichiers Gerber/ODB++, BOM finale, commande de cartes, inspection PCBA, mesure électrique et essai sur véhicule.

Ne pas commander de composants ou faire fabriquer une carte à partir de ce document seul.
