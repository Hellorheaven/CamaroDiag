# CamaroDiagConnector Rev A2 — plan d'interconnexion modulaire sans soudure utilisateur

**Statut :** architecture d'assemblage préliminaire. Ce document prépare le passage de la stratégie sans CMS utilisateur à une architecture physique modulaire. Il ne constitue ni un schéma électrique, ni une BOM d'achat, ni un dossier de fabrication.

## 1. Contrat d'assemblage utilisateur

L'utilisateur ne doit avoir à réaliser :
- aucune soudure CMS ;
- aucune soudure THT ou de broche de module ;
- aucun sertissage de contact ;
- aucune reprise de piste ou de composant ;
- aucun câblage volant sur les réseaux véhicule.

Les opérations prévues côté utilisateur sont limitées au montage mécanique, au branchement de faisceaux préfabriqués et détrompés, au serrage de borniers protégés lorsqu'ils sont nécessaires, et au raccordement USB/Ethernet.

Les modules achetés doivent être livrés avec leurs connecteurs déjà montés. Une carte de développement avec des pastilles ou des barrettes non soudées n'est pas considérée comme prête à assembler par l'utilisateur.

## 2. Découpage physique proposé

La conception doit séparer les fonctions par rôle électrique, sans figer prématurément le nombre de PCB :

| Sous-ensemble | Contenu | Mode d'approvisionnement | Liaison entre cartes |
|---|---|---|---|
| Calcul / hôte | processeur réseau, USB, WLAN et services hôte | carte/module livré assemblé pour le banc ; PCBA en version intégrée | connecteur verrouillable numérique |
| Temps réel | MCU, contrôleurs CAN internes, horloges et debug | carte/module livré assemblé pour le banc ; PCBA en version intégrée | connecteur verrouillable numérique |
| Contrôleurs CAN externes | contrôleurs nécessaires aux voies indépendantes supplémentaires | modules préassemblés si interfaces documentées ; sinon PCBA usine | SPI, IRQ, reset et alimentation via connecteur dédié |
| PHY et protections bus | CAN FD, SWCAN, Mid-Speed, K-Line, LIN, J1850 | modules préassemblés seulement si limites adaptées au banc ; sinon PCBA usine | faisceaux courts, repérés et verrouillés |
| Matrice DLC | commutation J1962, mesure et interlocks | carte assemblée en usine | connecteur interne multipoints détrompé |
| Puissance | entrée VBAT, protection, rails et sortie programmable | carte assemblée en usine | connecteurs verrouillés dimensionnés en courant |
| DoIP | MAC, PHY 100BASE-TX, magnétics et protections | module documenté ou PCBA usine | paire Ethernet contrôlée et connecteur adapté |
| Faisceau DLC | connecteur J1962 et conducteurs associés | faisceau industriel serti et testé | aucun fil nu à raccorder |
| Boîtier | supports, entretoises, blindage et fixation | pièces mécaniques finies | visserie standard |

La répartition finale dépendra du routage, des distances d'isolement, des retours de courant, de la CEM, de la thermique et des contraintes de fabrication. La modularité ne doit pas introduire de connecteur supplémentaire sur un chemin analogique ou différentiel si cela dégrade ses performances.

## 3. Règles des interconnexions

1. Chaque connecteur interne est polarisé, verrouillable et identifié par sérigraphie.
2. Les familles de connecteurs sont limitées et différenciées mécaniquement entre puissance, logique et bus véhicule.
3. Aucun connecteur ne doit permettre d'insérer un faisceau de puissance dans un port logique.
4. Les signaux CAN/CAN FD restent en paires différentielles courtes, avec continuité d'impédance contrôlée et dérivations minimales.
5. Le DoIP 100BASE-TX conserve ses deux paires différentielles et son routage contrôlé ; ne pas le faire passer par un faisceau générique non caractérisé.
6. Les retours de masse, blindages et séparations entre masse châssis et masse signal sont définis dans le schéma, pas improvisés au montage.
7. Les lignes d'interlock, watchdog, PGOOD et inhibit ont des états sûrs définis matériellement ; leur présence sur un connecteur ne remplace pas les pulls et gates de sécurité sur les cartes.
8. Les lignes DLC ne sont jamais accessibles par des borniers ouverts ou des Dupont ; elles restent sur la carte matrice/PHY et le faisceau J1962.
9. Les connecteurs de test sont accessibles sans dessouder et sans ouvrir un chemin de transmission vers le véhicule.
10. Les faisceaux sont fournis coupés, sertis, repérés et contrôlés par le fournisseur.

## 4. Prototype de banc : séquence d'assemblage

Le premier prototype doit être réalisé avec des cartes déjà assemblées, sur table, sans connexion à un véhicule :

1. Fixer les cartes de calcul préassemblées sur un support isolant.
2. Fixer les cartes d'interface bus préassemblées ou les modules d'évaluation documentés.
3. Relier calcul et temps réel avec un faisceau numérique verrouillable.
4. Relier chaque contrôleur externe à son propre PHY par un faisceau court dédié.
5. Raccorder la carte de sécurité et la carte d'alimentation avec leurs connecteurs détrompés.
6. Raccorder les entrées/sorties à un simulateur de banc ou à une charge de test adaptée.
7. Utiliser uniquement des câbles USB/Ethernet prêts à l'emploi pour l'hôte.
8. Maintenir le connecteur DLC véhicule physiquement absent ou obturé sur cette première configuration.

**Interdiction de substituer** une breadboard, des fils Dupont ou des pinces crocodile aux interconnexions prévues sur les lignes bus et de puissance. Les cartes d'évaluation ne sont pas automatiquement qualifiées pour l'automobile.

## 5. Version intégrée : assemblage industriel

Pour la version compacte, les cartes qui portent des fonctions critiques (protection VBAT, commutation DLC, PHY, interlocks et drivers) seront livrées en PCBA assemblée et inspectée. Les connecteurs THT peuvent être montés par le fabricant lors du même processus ; ils ne sont pas une tâche de soudure utilisateur.

Le dossier de commande PCBA devra inclure, après conception :
- schémas et netlists cohérents ;
- BOM avec MPN exacts, alternatives approuvées et statut lifecycle ;
- Gerber/ODB++, perçages, stack-up et règles d'impédance ;
- fichiers pick-and-place, orientations et notes d'assemblage ;
- exigences AOI/inspection et traçabilité ;
- procédure de programmation et contrôle de banc ;
- critères d'acceptation électrique, sécurité et thermique.

Aucune commande PCBA ne doit être passée avant fermeture des calculs de protection, des empreintes, du routage, des tolérances et de la stratégie de test.

## 6. Outillage utilisateur visé

L'assemblage final doit être possible avec des outils courants :
- tournevis adaptés à la visserie ;
- clé ou outil de fixation du boîtier si nécessaire ;
- ordinateur et câbles USB/Ethernet standards ;
- multimètre pour les contrôles de continuité/absence de court-circuit explicitement prévus.

Aucune station à air chaud, fer à souder, microscope, pochoir, pâte à braser, outil de sertissage ou programmateur nécessitant un raccordement sur pastilles n'est attendu côté utilisateur. Les opérations spécialisées sont confiées au fournisseur PCBA ou au fabricant des faisceaux.

## 7. Points à fermer avant choix des connecteurs et achats

- Courants continus et transitoires de chaque rail et faisceau.
- Débits, impédances, longueurs et topologie de chaque liaison différentielle.
- Tension de service, tenue aux défauts et environnement de chaque connecteur.
- Distances d'isolement et stratégie de masse/blindage.
- Nombre de cycles d'insertion, verrouillage, détrompage et accessibilité.
- Disponibilité des câbles préfabriqués et faisceaux sur mesure.
- Coût, MOQ et capacités du fabricant PCBA.

Aucune référence de connecteur, aucun câble, aucune carte d'évaluation et aucun module ne sont approuvés à l'achat dans cette étape. Les références ne seront retenues qu'après vérification des datasheets et des contraintes électriques.

## 8. État de réalisation

**Décidé :** zéro soudure utilisateur, y compris THT et broches de modules ; cartes critiques assemblées en usine ; faisceaux préfabriqués et détrompés.

**Préparé :** découpage physique fonctionnel, règles de connectique, séquence de montage du prototype de banc et contrat de livraison PCBA.

**Non réalisé :** sélection finale des connecteurs, schéma KiCad, PCB, BOM finale, fichiers de fabrication, commande de modules, assemblage, inspection, mesures et essais véhicule.

Ne pas acheter ni fabriquer sur la seule base de ce plan.
