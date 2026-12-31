# CamaroDiagConnector Rev A2 — matrice de routage DLC et DoIP

**Statut :** architecture de commutation et net schedule préliminaire. Ce document n'est pas un schéma électrique KiCad, une validation OEM, une BOM approuvée ou une autorisation de fabrication.

## 1. Références normatives et limite d'application

SAE J1962 définit les allocations générales des contacts. Les contacts 1, 3, 8, 9, 11, 12 et 13 sont discrétionnaires côté véhicule ; les fonctions généralement affectées aux contacts 2, 6, 7, 10, 14 et 15 peuvent aussi être réaffectées dans certains cas. Les contacts 4/5 sont les retours de masse et le contact 16 l'alimentation permanente. La définition exacte du véhicule, année, marché et options prime toujours sur une table générique.

ISO 13400-3 définit le lien physique DoIP filaire sur IEEE 802.3 100BASE-TX. ISO 13400-4 prévoit deux affectations J1962 pour Ethernet. La matrice doit donc supporter les deux variantes 100BASE-TX et leur ligne d'activation, sans supposer que le PHY 100BASE-T1 est directement le PHY du DLC.

Sources :
- SAE J1962:2016, Table 1, allocation générale : https://jaxengineer.com/wp-content/download/SAE-J1962-2016.pdf
- ISO 13400-3:2016, 100BASE-TX : https://www.iso.org/standard/68424.html
- ISO 13400-4:2016, options 1/2 : https://www.iso.org/standard/57317.html
- Exemple de brochage Type B J1962 : https://www.dashlogic.com/docs/technical/obdii_connector_pinout

## 2. Brochage fonctionnel à exposer à la matrice

| Broche J1962 | Allocation générale | Route/traitement côté VCI | État de conception |
|---:|---|---|---|
| 1 | discrétionnaire | voie commutable ; candidate SWCAN sur profils GM confirmés ; DoIP option 2 Rx+ | matrice requise |
| 2 | J1850 Bus+ | commutable vers VPW ou PWM Bus+ | voie J1850 dédiée |
| 3 | discrétionnaire | voie commutable ; CAN/GMLAN selon véhicule ; DoIP option 1 Rx+ | matrice requise |
| 4 | masse châssis | retour châssis séparé, liaison contrôlée au plan de masse | pas de commutation |
| 5 | masse signal | retour signal distinct, stratégie de liaison à définir | pas de commutation |
| 6 | CAN_H ISO 15765-4 | CAN FD A par défaut sur profil OBD confirmé ; reconfiguration seulement profil autorisé | paire avec 14 |
| 7 | K-Line ISO 9141/14230 | transceiver K-Line dédié | route dédiée/commutable |
| 8 | discrétionnaire | ligne d'activation DoIP ; éventuel usage OEM à détecter/qualifier | driver à haute impédance au repos |
| 9 | discrétionnaire | voie commutable ; DoIP option 2 Rx− | matrice requise |
| 10 | J1850 Bus− (PWM) | seconde ligne PWM ; haute impédance en VPW | route dédiée |
| 11 | discrétionnaire | voie commutable ; GMLAN/MS-CAN selon véhicule ; DoIP option 1 Rx− | matrice requise |
| 12 | discrétionnaire | DoIP Tx+ option 1/2 ; usage OEM alternatif possible | matrice requise |
| 13 | discrétionnaire | DoIP Tx− option 1/2 ; usage OEM alternatif possible | matrice requise |
| 14 | CAN_L ISO 15765-4 | CAN FD A par défaut sur profil OBD confirmé ; reconfiguration seulement profil autorisé | paire avec 6 |
| 15 | L-Line ISO 9141/14230 (optionnelle) | driver L-Line distinct ou voie K/L validée | ne pas supposer K-Line |
| 16 | VBAT permanent 12 V type A / 24 V type B | entrée batterie protégée uniquement ; mesure batterie | jamais reliée aux rails logiques |

**Important Camaro Gen 5 :** les documents secondaires déjà étudiés montrent pin 1 comme candidat Low-Speed GMLAN et pin 3/11 comme candidat Mid-Speed GMLAN sur certaines variantes/options. Ce n'est pas une règle universelle. Le profil doit provenir du schéma électrique correspondant au VIN, à l'année, au marché et aux options ; les broches 3/11 peuvent également être impliquées dans DoIP option 1.

## 3. Affectations DoIP J1962 à supporter

ISO 13400-4 décrit deux affectations 100BASE-TX :

| Signal côté VCI | Option 1 | Option 2 |
|---|---:|---:|
| TX+ VCI → RX+ véhicule | 3 | 1 |
| TX− VCI → RX− véhicule | 11 | 9 |
| RX+ VCI ← TX+ véhicule | 12 | 12 |
| RX− VCI ← TX− véhicule | 13 | 13 |
| Activation / identification | 8 | 8 |

Le PHY DLC est donc un PHY **100BASE-TX à deux paires** avec magnétics/isolement et protection adaptés à l'interface. Le TJA1103 (100BASE-T1) n'est pas le PHY à placer directement sur ce brochage J1962 DoIP. Il reste seulement un candidat si une interface distincte 100BASE-T1 vers le réseau embarqué est ajoutée au périmètre.

La détection/activation doit suivre ISO 13400-3, notamment l'identification de l'affectation et le traitement de la ligne d'activation. Ne jamais appliquer un pull-up permanent ou une tension arbitraire sur pin 8. La sélection Option 1/2 est exclusive et vérifiée avant d'activer le PHY.

## 4. Topologie de commutation proposée

### 4.1 Principes

- Connecteur J1962 → protection individuelle de chaque broche signal → nœud de mesure haute impédance → matrice de commutation → PHY/contrôleur.
- Broches 4 et 5 restent séparées au niveau connecteur et routage ; la liaison des plans/retours est décidée par une étude CEM et de sécurité, pas par un pont arbitraire.
- Broche 16 est une entrée batterie protégée ; elle ne doit pas être connectée aux rails logiques, à la sortie programmable ni aux lignes de communication.
- Broches 1/3/8/9/11/12/13 et, si la stratégie multimarque le demande, 2/6/7/10/14/15 sont affectées par un réseau de commutation configurable.
- Les deux conducteurs d'une paire différentielle sont commutés ensemble avec un composant/chemin apparié, longueur et impédance contrôlées.
- Les contacts non sélectionnés restent haute impédance ; aucune connexion permanente en parallèle entre PHY.
- Break-before-make matériel ou démontré par la topologie. Les sélections sont one-hot, avec interlock matériel indépendant du firmware.
- Le changement de profil est interdit pendant une transaction ; la VCI arrête TX, attend bus idle, désactive PHY, ouvre les contacts, applique le nouveau profil, vérifie l'état, puis réactive.
- En reset, brownout, watchdog expiré ou perte d'alimentation, tous les chemins de communication et sorties programmables reviennent à l'état déconnecté/inhibé.
- Les mesures de tension sur broches doivent rester haute impédance, protégées et ne pas charger les lignes.

### 4.2 Technologie de commutation — décision ouverte

Ne pas choisir un multiplexeur analogique CMOS générique sans vérifier sa plage de tension, ses courants d'injection, sa capacité parasite, son Ron, sa tenue aux transitoires et sa compatibilité avec les fronts CAN/100BASE-TX.

Ne pas figer non plus un relais signal non qualifié comme solution automobile. Un candidat Panasonic TXS2-12V-1 (ATXS20320) est un relais signal 2 Form C 12 V, contact faible niveau, 1 A / 30 V DC ; sa fiche fabricant ne revendique pas une qualification AEC-Q et sa température annoncée ne suffit pas à en faire une sélection production. Il peut seulement servir de référence de banc si la tension de contact, les transitoires protégés, l'environnement et la durée de vie sont acceptables. Référence fabricant : https://industry.panasonic.com/ap/en/products/control/relay/signal/number/atxs20320

**Décision Rev A2 :** topologie matricielle approuvée au niveau logique uniquement ; technologie et MPN de commutation non sélectionnés. Une étude comparative relais signal automobile / relais reed / switch protégé sera nécessaire avant capture schématique.

## 5. Partition des groupes de broches

| Groupe | Broches | Usage | Interlock |
|---|---|---|---|
| CAN principal | 6 + 14 | CAN FD A / CAN classique | paire exclusive |
| CAN secondaire/OEM | paires issues des pins discrétionnaires selon profil documenté | CAN FD B/C, SWCAN ou Mid-Speed selon PHY et véhicule | paire exclusive par voie |
| J1850 VPW/PWM | 2 et 10 | VPW sur 2 ; PWM sur 2/10 | modes exclusifs |
| K/L | 7 et 15 | K-Line et L-Line si supportées | drivers indépendants |
| DoIP option 1 | 3, 11, 12, 13 + 8 | 100BASE-TX, activation 8 | bloque routes OEM concurrentes |
| DoIP option 2 | 1, 9, 12, 13 + 8 | 100BASE-TX, activation 8 | bloque routes OEM concurrentes |
| VBAT | 16 | entrée protégée, sensing | aucun mode TX |
| Grounds | 4, 5 | retour châssis et signal | aucune commutation |

Les CAN FD B/C ne doivent pas être assignés à une paire de broches générique sans documentation du véhicule. Les 3 canaux CAN FD sont trois canaux physiques de la VCI ; la matrice doit pouvoir les connecter à des paires confirmées, mais la compatibilité effective dépend du brochage du véhicule.

## 6. Interlocks matériels et séquence de commutation

Signaux logiques proposés (noms de nets à réserver, brochages MCU à définir) :
- DLC_MATRIX_EN : permission globale délivrée par le superviseur matériel ;
- DLC_ROUTE_SEL[n] : demandes de sélection codées, non directement capables de forcer les relais/commutateurs sans validation ;
- DLC_ROUTE_VALID : résultat one-hot vérifié ;
- DLC_ALL_OPEN_FB : retour d'état indiquant que les chemins sont ouverts ;
- PHY_TX_INHIBIT[n] : inhibition indépendante de chaque PHY ;
- VPROG_ENABLE : coupure matérielle séparée de la matrice signal.

Séquence :
1. PHY TX inhibit et VPROG off.
2. Attendre l'arrêt de toute transaction et confirmer bus idle lorsque pertinent.
3. Ouvrir les chemins actifs.
4. Confirmer l'état ouvert / délai mécanique ou électrique garanti.
5. Sélectionner la nouvelle route et vérifier one-hot.
6. Contrôler que la tension observée est dans la fenêtre attendue et que la route n'est pas en conflit.
7. Activer le PHY en réception seule, puis autoriser TX après validation de session.
8. En défaut : TX inhibit, VPROG off, ouverture globale et latch défaut.

## 7. Net schedule DLC — noms canoniques

Le fichier rev-a2-dlc-net-schedule.csv fournit les nets connecteur, nœuds protégés, voies de commutation et statuts par contact. Les noms DLC_Pxx_RAW, DLC_Pxx_PROT, DLC_Pxx_SENSE, DLC_Pxx_SW distinguent explicitement la broche brute, le point protégé, la mesure et le chemin commuté. Ils ne constituent pas encore des pins de composants.

## 8. Points bloquants avant KiCad et achat

1. Obtenir les brochages OEM officiels par VIN/année/options pour les profils de départ.
2. Choisir la technologie de commutation et vérifier tenue électrique, parasites, isolement, température, durée de vie et fail-safe.
3. Dimensionner TVS/ESD, résistances série, filtres et diviseurs de mesure pour chaque classe de broche.
4. Définir la topologie de terre, les distances, le blindage et l'isolement Ethernet.
5. Sélectionner PHY Ethernet 100BASE-TX, magnétics, connectique et protection selon ISO 13400-3.
6. Définir les drivers des relais/commutateurs, leur état de reset et les retours de position.
7. Capturer les feuilles KiCad hiérarchiques, puis effectuer ERC/DRC seulement à la phase de validation autorisée.

## 9. Sources composants et standards associées

- TI TCAN1044A-Q1, PHY HS-CAN/CAN FD ISO 11898-2, fault protection ±58 V, jusqu'à 5 Mbit/s CAN FD qualifié, 8 Mbit/s en conditions simplifiées : https://www.ti.com/product/TCAN1044A-Q1
- Microchip MCP2518FD, contrôleur CAN FD externe SPI, 1 canal, versions automotive à code de commande spécifique : https://www.microchip.com/en-us/product/mcp2518fd
- NXP TJA1103, PHY 100BASE-T1, distinct du PHY DLC 100BASE-TX : https://www.nxp.com/products/TJA1103
- ISO 13400-3 et ISO 13400-4, voir références ci-dessus.

## 10. État de maturité

Matrice logique et nets DLC définis ; technologie de commutation, composants de protection, PHY Ethernet 100BASE-TX et MPN finaux non sélectionnés. Aucun schéma KiCad ni PCB n'est déclaré terminé. Aucun test, mesure, achat ou fabrication n'a été exécuté.
## 11. Présélection du PHY DoIP 100BASE-TX

TI DP83848Q-Q1 est désormais le candidat principal pour le PHY du DLC : statut ACTIVE, AEC-Q100 Grade 2, 10/100BASE-TX et interface MAC MII/RMII. Il faut encore sélectionner le MAC/SoC, magnétics, protections, horloge et alimentation analogique. Le TJA1103 100BASE-T1 reste réservé à une éventuelle interface mono-paire distincte. Détails : rev-a2-doip-phy-study.md.
