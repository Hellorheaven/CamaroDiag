# Rev A3 — proposition de brochage du fond de panier modulaire

**Statut : proposition d'ingénierie pour revue, non fabricable.** Les positions A1…A12/B1…B12 sont des repères logiques de conception, pas encore la numérotation physique du connecteur. La vue d'accouplement, le détrompage, l'empreinte et le numéro de pièce exact restent à confirmer avant capture CAO.

## 1. Connecteur candidat

Famille étudiée : **Molex Micro-Fit 3.0, double rangée, 24 circuits**, avec embase PCB traversante et connecteur de faisceau verrouillé/détrompé. Cette famille existe en configurations double rangée jusqu'à 24 circuits ; la documentation Molex cite notamment les séries d'embases 43045/44914 et les boîtiers associés 43020/43025. La fiche de famille annonce « jusqu'à 10,5 A », mais cette valeur maximale ne vaut pas pour toute référence, tout nombre de circuits, tout calibre de fil ni toute température.

**Règle de conception :** aucun courant de conception n'est déduit du maximum catalogue. Le courant admissible de chaque contact et du connecteur complet sera calculé à partir de la référence exacte, du terminal, du fil, du nombre de circuits chargés, de la température ambiante, du cuivre PCB et de l'échauffement cumulé. La documentation Molex exige un déclassement adapté à ces facteurs.

Références fabricant :
- Molex, fiche de famille Micro-Fit : https://www.molex.com/content/dam/molex/molex-dot-com/en_us/pdf/datasheets/987650-5984.pdf
- Molex, catalogue de famille et configurations : https://www.molex.com/en-us/products/connectors/wire-to-board-connectors/micro-fit-connectors

## 2. Affectation fonctionnelle proposée

Le tableau utilise deux rangées de douze positions. La convention A/B est volontairement indépendante de la vue côté accouplement : le dessin d'empreinte devra figer cette vue et empêcher toute inversion miroir entre PCB et faisceau.

| Position logique | Net | Direction | Usage / état sûr |
|---|---|---|---|
| A1, A2 | +5V_LOGIC | base → module | Alimentation logique seulement, limitée et protégée ; jamais une alimentation ECU ou une tension de programmation |
| A3, A4, A5 | GND_LOGIC | commun | Retours logiques dédiés ; répartition pour réduire l'impédance de retour |
| A6 | MODULE_PRESENT_N | module → base | Présence active bas ; circuit ouvert = absent |
| A7 | MODULE_ID_SDA | bidirectionnel | Identification lente I²C ; pull-up côté base, bus isolable |
| A8 | MODULE_ID_SCL | base → module | Horloge d'identification I²C |
| A9 | TARGET_VSENSE | module → base | Mesure analogique de tension cible, uniquement après adaptation/protection sur le module |
| A10 | TARGET_ISENSE | module → base | Mesure analogique de courant cible, uniquement après adaptation/protection sur le module |
| A11 | TARGET_SENSE_RETURN | module → base | Référence analogique de mesure ; ne transporte pas le courant de puissance cible |
| A12 | RESERVED_A12 | — | Réservé, non raccordé sur Rev A3 initiale |
| B1 | MODULE_DATA_SCK | base → module | Horloge SPI du canal de données |
| B2 | MODULE_DATA_MOSI | base → module | Données base vers module |
| B3 | MODULE_DATA_MISO | module → base | Données module vers base |
| B4 | MODULE_DATA_CS_N | base → module | Sélection SPI, rappel inactif matériel |
| B5 | MODULE_READY_N | module → base | Prêt/IRQ actif bas ; rappel inactif et timeout côté base |
| B6 | MODULE_ENABLE | base → module | Activation logique non destructive ; inactive au reset |
| B7 | SAFE_PERMIT | base → module | Permission matérielle active haut ; rappel bas côté module, produite par watchdog/interlock indépendant |
| B8 | FAULT_N | module → base | Défaut actif bas ; circuit ouvert interprété selon diagnostic de ligne, jamais comme autorisation |
| B9 | INTERLOCK_RETURN | retour logique | Retour dédié de la chaîne de permission ; ne doit pas être ponté au hasard sur un module |
| B10–B12 | RESERVED_B10…B12 | — | Réservés, non raccordés sur Rev A3 initiale |

### Principes de séparation
- **Aucune broche +VBAT, VCC_ECU, VPROG ou alimentation cible** ne traverse le fond de panier.
- Le module BENCH crée et commute localement ses rails ECU ; le module banc d'essai crée localement VCC cible/programming selon le profil exact.
- Les modules OBD ne peuvent pas alimenter la cible par le connecteur interne : la tension véhicule reste sur leur entrée protégée dédiée.
- Les retours de mesure analogique et les retours de puissance cible restent locaux au module ; seule une mesure tamponnée et protégée traverse le fond de panier.
- Les positions réservées restent physiquement non peuplées jusqu'à une révision documentée.

## 3. Topologie de commande et interlock

Le bus d'identification I²C et le bus de données SPI sont distincts : l'identité peut être lue avant d'activer le module de données. Le module doit fournir un descripteur versionné et une classe de voie cohérente avec l'ID matériel.

Séquence logique :
1. Au reset, +5V_LOGIC reste limité ; MODULE_ENABLE = bas ; SAFE_PERMIT = bas ; CS_N inactif.
2. La base vérifie MODULE_PRESENT_N et lit l'identité.
3. Une identité absente, invalide ou non prise en charge garde le module désactivé.
4. La base active MODULE_ENABLE ; le module répond à l'inventaire de capacités.
5. Les contrôles de raccordement et les limites électriques propres au module sont vérifiés.
6. La chaîne indépendante de watchdog/interlock peut alors autoriser SAFE_PERMIT. Le MCU hôte ne doit pas pouvoir forcer cette permission par une GPIO seule.
7. FAULT_N bas, perte heartbeat, timeout, mesure hors plage ou retrait du module révoque la permission et coupe les sorties localement.
8. Le retrait n'est possible qu'après permission inactive, sorties désactivées et état de tension cible sûr confirmé par le module.

**SAFE_PERMIT n'est pas une alimentation.** C'est un signal logique de permission. Chaque module conserve une gate locale qui bloque ses propres sorties : TX bus pour OBD/BENCH, buffers/enable de programmation et commutation VCC pour le module banc.

## 4. Budgets électriques à fermer avant schéma

Les éléments suivants restent explicitement ouverts et doivent être calculés à partir des composants retenus :
- tension nominale et tolérance du rail +5V_LOGIC ;
- limite de courant par module et protection contre court-circuit/insertion incorrecte ;
- calibre et nombre de contacts d'alimentation réellement chargés ;
- pull-ups I²C, fréquence SPI et adaptation de niveaux éventuelle ;
- plage d'entrée, gain, impédance et protection des mesures TARGET_VSENSE/TARGET_ISENSE ;
- seuils et délais du watchdog, largeur/fréquence du heartbeat et temps maximal de retrait de permission ;
- comportement hors tension de chaque buffer, convertisseur de niveau et gate ;
- isolement galvanique ou référence commune, décidé module par module.

Le connecteur 24 circuits ne sera pas considéré comme validé avant revue de son déclassement thermique et mécanique. Si le courant logique calculé ou la robustesse de verrouillage ne convient pas, la famille sera remplacée avant routage.

## 5. Supervision indépendante — candidat à étudier

Le **TPS3850-Q1** de Texas Instruments est un candidat de supervision automobile à examiner : le fabricant le décrit comme un superviseur de fenêtre avec surveillance OV/UV et watchdog de fenêtre programmable, sortie active bas/open-drain et plage de température -40 à +125 °C. Il ne constitue pas encore une sélection : il faut vérifier le schéma d'application, le comportement au reset, les seuils réalisables, les temporisations, la logique heartbeat et la capacité de sa sortie à piloter l'étage d'interlock retenu.

Fiche fabricant : https://www.ti.com/product/TPS3850-Q1

Le watchdog ne doit pas piloter directement une charge de puissance. Sa sortie doit agir sur une logique matérielle/gate dont l'état par défaut est l'inhibition, avec chemin de défaut indépendant du firmware applicatif.

## 6. Décisions avant capture KiCad

1. Vérifier la référence exacte de l'embase 24 circuits, le boîtier de faisceau, les terminaux, le détrompage et la numérotation dans les dessins Molex.
2. Construire le tableau de déclassement du connecteur selon les courants réellement prévus ; ne pas appliquer « 10,5 A » à chaque contact.
3. Définir les niveaux logiques et vérifier les caractéristiques hors tension des deux côtés.
4. Choisir le superviseur/watchdog après calcul du heartbeat et des délais de sécurité.
5. Définir les gates locales par famille de module et prouver qu'aucun chemin de contournement ne subsiste.
6. Ajouter protections analogiques et filtres aux lignes de mesure.
7. Faire une revue de continuité logique et de séparation des domaines avant de publier un pinout physique numéroté.

Aucun schéma CAO, empreinte validée, BOM achetable, ERC/DRC ou essai électrique n'est revendiqué par cette proposition. Aucun test/build/CI ni essai matériel n'a été exécuté.
