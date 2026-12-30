# Matériel CamaroDiagConnector — MVP DIY sous 70 €

> **MVP matériel prioritaire :** interface construite par l'utilisateur, sans fabricant, sans PCBA et sans soudure CMS. Budget livré estimé 40–56 €, plafond absolu 70 €. Le premier lot vise un seul canal CAN classique pour la Camaro Gen 5 : ESP32-S3 TWAI + module SN65HVD230 + inhibition matérielle TX en 74HC125 DIP-14 THT. Cette première réalisation n'annule pas la voie STM32 : l'architecture STM32G4 reste conservée comme backend alternatif et évolution multi-protocoles, avec ses propres coûts et PCB.

Le VCX FD (~150 €) reste un benchmark, pas un modèle à cloner. On ne paie pas pour CAN FD, multi-canaux ou protocoles legacy qui ne sont pas nécessaires au premier objectif. ELM327 n'est pas retenu. L'intégration firmware USB directe et la revue électrique restent à faire ; l'interface n'est pas encore fonctionnelle ni autorisée au raccordement véhicule. Le choix ESP32-S3 est un jalon de prototypage économique, pas un verrou irréversible du produit.

Voir [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md), [nomenclature d'achat](rev-a2-purchase-bom.md), [plan d'interconnexion](rev-a2-assembly-interconnect-plan.md), [stratégie d'assemblage](rev-a2-assembly-and-sourcing-strategy.md) et [évaluation des modules](rev-a2-prototype-module-assessment.md).

---

# Archives matérielles multi-protocoles — hors MVP actif

> **IMPORTANT — deux voies matérielles sont conservées.** L'ESP32-S3/TWAI est le prototype MVP économique prioritaire. Les dossiers STM32G474 / FDCAN / J2534 / SWCAN / DoIP ne sont ni supprimés ni abandonnés : ils constituent une architecture alternative sérieuse pour une version multi-protocoles et pourront devenir la base matérielle si les besoins, les performances ou le coût global le justifient. Ils ne doivent simplement pas être mélangés à la BOM du premier prototype.
>
> **Prototype prioritaire :** ESP32-S3-DevKitC-1 + TWAI natif + module SN65HVD230 + inhibition TX 74HC125N THT, un seul canal CAN classique. Le STM32G474 reste une cible alternative conservée, avec ses études de pinout et firmware dans les dossiers ci-dessous. Pas de dépendance à un ELM327 ni à une interface OBD externe. Aucun PCB fabricable n'est encore disponible.

Les documents listés ci-dessous décrivent des pistes multi-protocoles antérieures ou des exigences futures. Ils ne sont pas la nomenclature du MVP et ne constituent pas une autorisation de raccordement véhicule.

1. ESP32-S3 comme contrôleur hôte USB, transport et interface Wi-Fi/BLE éventuelle ; il ne pilote jamais directement les lignes véhicule.
2. STM32G474RET6 comme contrôleur temps réel, avec trois contrôleurs FDCAN indépendants pour HS-GMLAN principal, HS-GMLAN chassis et SWCAN de la Camaro 2012 LFX.
3. Trois PHY physiques séparés pour DLC 6/14, 12/13 et 1 ; une quatrième voie DLC 3/11 optionnelle utilise un contrôleur MCP2518FD externe et un PHY GMLAN dédié. J2534 ajoute K-Line/L-Line et J1850 VPW/PWM. Chaque PHY possède ses protections et son interlock TX.
4. Alimentation VBAT protégée contre inversion, surtension, transitoires, court-circuit et ESD, avec rails 5 V/3,3 V et sortie programmable J2534 séparée.
5. Matrice J1962 haute impédance au repos, break-before-make et allocation des broches vérifiée ; aucune GPIO MCU n'est raccordée directement au DLC.
6. **Connecteur de banc séparé** pour mémoire/MCU, avec alimentation à tension sélectionnée/mesurée et interverrouillage ; adaptateurs I²C 24xx, SPI 25xx, Microwire 93xx et NOR SPI, socket ZIF/clip validé.

## Dossiers de conception
- [Architecture des trois voies de restauration ECU](../firmware/ECU_FIRMWARE_RECOVERY_MODULES.md) — OBD véhicule, BENCH ECU fermé par connecteurs externes et banc d'essai mémoire/MCU ; clips, ZIF, BOOT/BAM, BDM, JTAG/Nexus, SWD, BSL et ISP sont des adaptateurs de la troisième voie.
- [Contrat d'interconnexion Rev A3](rev-a3-recovery-module-backplane.md)
- [Sélection watchdog Rev A3](rev-a3-watchdog-supervisor-selection.md) — comparaison TPS3850-Q1 fenêtre et TPS3435-Q1 timeout, deux contrôleurs et latch externe. — responsabilités base/modules, signaux logiques réservés, séquence de sécurité et périmètre des trois modules ; pinout physique encore à concevoir.
- [Interlock matériel Rev A2](rev-a2-hardware-interlock.md) — surveillance séparée ESP32/STM32, watchdogs latched, états inactifs des PHY et séquence de coupure.
- [Étude PHY J1850 Rev A2](rev-a2-j1850-phy-study.md) — composants VPW historiques obsolètes, architecture discrète VPW/PWM et exigences avant choix des MOSFETs/comparateurs.
- [Arbre d'alimentation Rev A2](rev-a2-power-tree-candidates.md) — références candidates pour l'entrée VBAT, les rails 5/3,3 V et la sortie programmable J2534 ; valeurs et protections externes encore à dimensionner.
- [Allocation STM32G474RET6 Rev A2](rev-a2-stm32g474-pin-allocation.md) — trois contrôleurs FDCAN internes, quatrième contrôleur MCP2518FD optionnel via SPI2, mapping LQFP64, GPIO expander et correction des conflits de broches.
- [Architecture physique J2534 / GMLAN Rev A2](rev-a2-j2534-gmlan-architecture.md) — matrice DLC corrigée, ressources J2534-1, extensions GM, architecture des voies physiques et livrables requis avant fabrication.
- [Architecture d'interconnexion Rev A](rev-a-interconnect.md)
- [Proposition de brochage du fond de panier modulaire Rev A3](rev-a3-backplane-pinout-proposal.md) — connecteur candidat 24 circuits, affectation logique, séparation des rails et interlock. — blocs fonctionnels et liaisons candidates.
- [Rev A0 banc de développement](rev-a0-bench.md) — câblage des cartes de développement et simulateur, non destiné au véhicule.
- [Avant-projet électrique Rev A1](rev-a1-electrical-design.md) — domaines d'alimentation, nets, connecteurs, placement PCB, câblage broche-à-broche des voies HS-CAN/SWCAN et points de décision avant schéma CAO.
- [Nomenclature de câblage et registre BOM Rev A1](rev-a1-pinout-bom.md) — raccordement prototype pin-à-pin, mapping DLC fonctionnel, domaines USB/alimentation et BOM candidate non fabricable.
- [Liste d'achat prototype et BOM de production](rev-a1-purchase-bom.md) — références d'achat prioritaires, quantités, sources fabricant/distributeur et composants à ne pas commander avant dimensionnement.
- [Cahier de câblage et net schedule Rev A1](rev-a1-wiring-net-schedule.md) — mapping module ESP32-S3-WROOM-1, STM32G474RET6, nets de sécurité réservés, règles de routage et structure des feuilles KiCad.
- [Feuille de conception HS-CAN Rev A1](rev-a1-hs-can-sheet.md) — brochage TCAN1042VDRQ1, rails VCC/VIO, STB, interlock TX, protection différentielle et testpoints.
- [Feuille de conception SWCAN Rev A1](rev-a1-swc-can-sheet.md) — brochage NCV7356D1R2G, réseau CANH/LOAD, alimentation VBAT et niveaux logiques côté STM32.
- [Contrat électrique de l'interlock Rev A1](rev-a1-power-interlock.md) — permission matérielle TX, états sûrs HS-CAN/SWCAN, séquencement et testpoints.
- [Schéma fonctionnel de câblage Rev A1](rev-a1-wiring-topology.mmd) — vue globale des domaines, connecteurs, MCU, voies bus et signaux de sécurité ; diagramme préliminaire non fabricable.

À produire : schéma, BOM avec fiches constructeur, PCB, mesure thermique/transitoires, tests de compatibilité et prototype de banc. **Ne pas raccorder un prototype non validé à un calculateur réel.**

- [Registre de connectivité Rev A1](rev-a1-connectivity.csv) — broches, nets, références et statut de preuve pour préparer la capture CAO ; non netlist de fabrication.
- [Plan d'implantation PCB conceptuel Rev A1 (SVG)](rev-a1-pcb-floorplan-concept.svg) — placement relatif des zones DLC, puissance, transceivers, MCU, USB et interlock ; non à l'échelle et non fabricable.


## Archives d'architecture multicanal — benchmark VXDIAG VCX FD

Le VXDIAG VCX FD est désormais le benchmark fonctionnel principal (et non le VCX PLUS). La référence et les limites de ses spécifications sont consignées dans [rev-a2-vcx-fd-reference-architecture.md](rev-a2-vcx-fd-reference-architecture.md) et son schéma de blocs dans [rev-a2-vcx-fd-block-architecture.mmd](rev-a2-vcx-fd-block-architecture.mmd).

Cette section conserve les études multi-protocoles STM32 comme voie d'évolution maintenue. Elles ne constituent pas la BOM du premier prototype ESP32-S3 et ne doivent pas conduire à mélanger les deux architectures dans un même assemblage. Le firmware STM32G4 reste présent dans le dépôt ; la séparation des backends doit permettre de réutiliser les protocoles et règles de sécurité partagés.

- [Matrice contrôleurs/canaux](rev-a2-vcx-fd-channel-controller-matrix.md) : correction explicite pour conserver trois CAN FD indépendants tout en ajoutant SWCAN et Mid-Speed simultanés.

- [Matrice de routage DLC et DoIP](rev-a2-dlc-routing-matrix.md) et [net schedule J1962](rev-a2-dlc-net-schedule.csv) : brochage, DoIP 100BASE-TX option 1/2, activation pin 8, interlocks et état des routes.

- La couche DoIP sur le DLC est spécifiée en 100BASE-TX, avec deux affectations J1962 ISO 13400-4. Le TJA1103 100BASE-T1 ne remplace pas ce PHY DLC.

- [Étude PHY DoIP 100BASE-TX](rev-a2-doip-phy-study.md) : DP83848Q-Q1 présélectionné pour le DLC ; MAC réseau, magnétics et protections restent à fermer.

- [Stratégie d'assemblage DIY sans fabricant](rev-a2-assembly-and-sourcing-strategy.md) : modules préassemblés, composants THT simples et aucun composant CMS à souder par l'utilisateur.
- [Plan d'interconnexion modulaire](rev-a2-assembly-interconnect-plan.md) : câblage du canal CAN classique et inhibition TX en 74HC125 DIP-14.
- [Netlist point-à-point MVP](rev-a2-diy-netlist.csv) : connexions broche à broche, rappels sûrs et découplage local.
- [Évaluation des modules préassemblés](rev-a2-prototype-module-assessment.md) : sélection ESP32-S3, SN65HVD230 et buffer THT, avec limites électriques.

- [Étude comparative ELM327](rev-a2-elm327-integration-study.md) : analyse conservée à titre documentaire ; l'ELM327 n'est pas retenu dans l'architecture de référence, qui reste native.


## Priorité actuelle — prototype DIY sous 70 €
- [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md) — architecture, budget, périmètre et étapes.


## Priorité actuelle
- [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md)
- [BOM d'achat estimative sous 70 €](rev-a2-purchase-bom.md)
