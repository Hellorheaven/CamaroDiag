# Matériel CamaroDiagConnector — plateforme modulaire

> **Orientation d'architecture à étudier en priorité : Rev A4.** La cible proposée est une base commune permanente ESP32-S3 + STM32G4, avec des modules électroniques interchangeables selon le mode OBD véhicule, BENCH ECU fermé ou banc d'essai/programmation. Le changement de mode se fait normalement par profil firmware/configuration, sans reflasher systématiquement les contrôleurs. Voir [étude Rev A4 — plateforme modulaire double MCU](rev-a4-modular-dual-mcu-platform-architecture.md). Cette étude réoriente les choix précédents ; elle n'est pas encore un schéma fabricable ni une BOM approuvée.


> **Prototype de bring-up historique :** l'ensemble ESP32-S3 TWAI + module SN65HVD230 + inhibition TX 74HC125 DIP-14 THT reste documenté comme moyen de valider à faible coût un canal CAN classique. Il ne constitue plus, à lui seul, l'architecture produit cible proposée. L'étude Rev A4 examine une base finale ESP32-S3 + STM32G4 et des modules de mode interchangeables. Le budget inférieur à 70 € doit donc être réévalué pour cette base complète et ne doit pas être présenté comme acquis.

Le VCX FD (~150 €) reste un benchmark fonctionnel, pas un modèle à cloner. ELM327 n'est pas retenu comme interface intermédiaire : CamaroDiagConnector reste autonome. Aucun prototype décrit ici n'est autorisé au raccordement véhicule avant revue électrique et validation appropriées.

**Achats possibles pour le seul prototype de table (zéro soudure) :** voir [liste d'achat Rev A4](rev-a4-prototype-purchase-list.md). Elle ne constitue pas la BOM véhicule ; aucune connexion J1962 ni alimentation automobile n'est autorisée.\n\nVoir la [spécification du connecteur hôte SBC interchangeable](rev-a4-sbc-host-connector-spec.md), qui fixe le brochage fonctionnel commun candidat, les règles électriques et la structure des adaptateurs propres à chaque carte. Voir [audit des processeurs et périphériques Rev A4](rev-a4-processor-peripheral-audit.md), qui confirme qu'aucun troisième MCU n'est actuellement justifié et identifie les contrôleurs/PHY externes requis, notamment pour un futur module DoIP. Voir également [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md), [nomenclature d'achat](rev-a2-purchase-bom.md), [plan d'interconnexion](rev-a2-assembly-interconnect-plan.md), [stratégie d'assemblage](rev-a2-assembly-and-sourcing-strategy.md) et [évaluation des modules](rev-a2-prototype-module-assessment.md).

---

# Études et prototypes matériels antérieurs

> Les dossiers ESP32-S3 seul et STM32G4 multi-protocoles ont été produits avant l'étude Rev A4. Ils sont conservés comme sources techniques et prototypes de bring-up, mais ne doivent plus être traités comme deux produits concurrents ni comme deux architectures finales séparées. La cible à instruire est désormais la base commune ESP32-S3 + STM32G4 avec modules de mode interchangeables.
>
> Le prototype ESP32-S3-DevKitC-1 + TWAI + SN65HVD230 + 74HC125N reste utile pour valider un canal CAN classique. Les études STM32G4/FDCAN, J2534, SWCAN et DoIP alimentent la conception des modules futurs. Aucun PCB fabricable n'est encore disponible.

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

Ces études sont à réexaminer dans le cadre de la base commune Rev A4 : le STM32G4 est proposé comme contrôleur temps réel permanent, tandis que l'ESP32-S3 assure l'hôte et l'orchestration. Les circuits PHY et d'alimentation restent répartis dans les modules spécialisés selon le mode.

- [Matrice contrôleurs/canaux](rev-a2-vcx-fd-channel-controller-matrix.md) : correction explicite pour conserver trois CAN FD indépendants tout en ajoutant SWCAN et Mid-Speed simultanés.

- [Matrice de routage DLC et DoIP](rev-a2-dlc-routing-matrix.md) et [net schedule J1962](rev-a2-dlc-net-schedule.csv) : brochage, DoIP 100BASE-TX option 1/2, activation pin 8, interlocks et état des routes.

- La couche DoIP sur le DLC est spécifiée en 100BASE-TX, avec deux affectations J1962 ISO 13400-4. Le TJA1103 100BASE-T1 ne remplace pas ce PHY DLC.

- [Étude PHY DoIP 100BASE-TX](rev-a2-doip-phy-study.md) : DP83848Q-Q1 présélectionné pour le DLC ; MAC réseau, magnétics et protections restent à fermer.

- [Stratégie d'assemblage DIY sans fabricant](rev-a2-assembly-and-sourcing-strategy.md) : modules préassemblés, composants THT simples et aucun composant CMS à souder par l'utilisateur.
- [Plan d'interconnexion modulaire](rev-a2-assembly-interconnect-plan.md) : câblage du canal CAN classique et inhibition TX en 74HC125 DIP-14.
- [Netlist point-à-point MVP](rev-a2-diy-netlist.csv) : connexions broche à broche, rappels sûrs et découplage local.
- [Évaluation des modules préassemblés](rev-a2-prototype-module-assessment.md) : sélection ESP32-S3, SN65HVD230 et buffer THT, avec limites électriques.

- [Étude comparative ELM327](rev-a2-elm327-integration-study.md) : analyse conservée à titre documentaire ; l'ELM327 n'est pas retenu dans l'architecture de référence, qui reste native.


## Prochaine étape d'architecture
- La répartition permanente ESP32-S3 / STM32G4 est proposée dans Rev A4.
- Le slot universel unique est retenu comme décision de travail pour le premier prototype ; la référence mécanique et le brochage physique restent ouverts.
- Les contrats logiques base-module et inter-MCU sont consignés dans Rev A4 implementation baseline.
- Recalculer le coût de la base complète et de chaque module après sélection des MPN et dimensionnement électrique.

## Prototype de bring-up conservé
- [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md) — ancien périmètre ESP32-S3 seul, conservé comme prototype de validation CAN.
- [BOM d'achat estimative sous 70 €](rev-a2-purchase-bom.md) — estimation de cet ancien prototype, pas de la base Rev A4.


## Interconnexion du pont Linux
- [Rev A4 — liaison Raspberry Pi ↔ ESP32-S3](rev-a4-linux-bridge-interconnect.md) — proposition de transport interne distinct de l'USB-C Android, arbitrage des sessions et extension DoIP.
- [Rev A4 — comparaison des plateformes Linux hôtes](rev-a4-linux-host-platforms.md) — alternatives ARM64 et x86-64 au Raspberry Pi, contrat logiciel portable et critères avant sélection.


> **Correction d'assemblage du 30/12/2026 :** la procédure 74HC125N DIP-14/THT et les passifs nus ne sont pas destinés à l'utilisateur et sont annulés comme kit d'achat. La contrainte est désormais zéro soudure, y compris traversante : modules avec connecteurs montés en usine et faisceaux préfabriqués uniquement. Voir l'addendum de [l'évaluation des modules](rev-a2-prototype-module-assessment.md) et du [plan d'interconnexion](rev-a2-assembly-interconnect-plan.md). Seuls l'ESP32-S3-DevKitC-1 prééquipé et le module SN65HVD230 préassemblé peuvent être achetés pour un prototype de table non connecté au véhicule ; aucun faisceau J1962 ni circuit d'interlock TX n'est encore approuvé.
