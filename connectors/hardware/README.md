# Matériel CamaroDiagConnector — MVP DIY sous 70 €

> **Décision prioritaire du 29 décembre 2026 :** interface construite par l'utilisateur, sans fabricant, sans PCBA, sans soudure CMS, budget plafond 70 €. Le premier lot utilise ESP32-S3 TWAI + module transceiver SN65HVD230 pour un seul canal CAN classique. Voir [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md).

Le VCX FD reste un benchmark, pas un modèle à cloner. CAN FD multi-canaux, SWCAN, K-Line, J1850, DoIP et J2534 sont hors périmètre initial. La compatibilité logicielle directe TWAI doit encore être intégrée : le firmware actuel n'active pas encore ce chemin.

Les documents de grande architecture ci-dessous restent des références comparatives/historiques et ne sont pas la BOM du MVP.

---

# Matériel CamaroDiagConnector — priorité au MVP DIY inférieur à 70 €

> **Décision prioritaire du 29 décembre 2026 :** le premier objectif n'est plus de répliquer toutes les fonctions du VXDIAG VCX FD. Construire une interface DIY fonctionnelle pour CamaroDiag, nettement moins chère que le VCX FD (~150 €), avec un plafond matériel de 70 €, sans fabricant ni assemblage PCBA et sans soudure CMS utilisateur. Voir [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md).

Le premier prototype cible un canal CAN classique/CAN FD par module préassemblé MCP2518FD + ISO1042 isolé + TVS/ESD, piloté par ESP32, relié directement à J1962. Les fonctions SWCAN, K-Line, J1850, DoIP, multi-canaux et J2534 sont hors périmètre initial tant qu'une extension économique et réellement intégrable n'est pas démontrée.

Les documents de grande architecture ci-dessous restent des références comparatives/historiques et ne sont plus des objectifs d'achat ou de fabrication pour le MVP.

---

# Matériel — cahier des charges, pas de PCB validé

> **Révision d'architecture :** `rev-a2-j2534-gmlan-architecture.md` est désormais la référence de périmètre pour la VCI multi-protocoles. Les documents Rev A1 restent des notes historiques de prototype ; leurs tables DLC qui marquent 3/11/12/13 comme NC ou supposent une seconde SWCAN sont supersédées. Aucun schéma KiCad ni PCB fabricable n'est encore présent.

1. ESP32-S3 comme contrôleur hôte USB, transport et interface Wi-Fi/BLE éventuelle ; il ne pilote jamais directement les lignes véhicule.
2. STM32G474RET6 comme contrôleur temps réel, avec trois contrôleurs FDCAN indépendants pour HS-GMLAN principal, HS-GMLAN chassis et SWCAN de la Camaro 2012 LFX.
3. Trois PHY physiques séparés pour DLC 6/14, 12/13 et 1 ; une quatrième voie DLC 3/11 optionnelle utilise un contrôleur MCP2518FD externe et un PHY GMLAN dédié. J2534 ajoute K-Line/L-Line et J1850 VPW/PWM. Chaque PHY possède ses protections et son interlock TX.
4. Alimentation VBAT protégée contre inversion, surtension, transitoires, court-circuit et ESD, avec rails 5 V/3,3 V et sortie programmable J2534 séparée.
5. Matrice J1962 haute impédance au repos, break-before-make et allocation des broches vérifiée ; aucune GPIO MCU n'est raccordée directement au DLC.
6. **Connecteur de banc séparé** pour mémoire/MCU, avec alimentation à tension sélectionnée/mesurée et interverrouillage ; adaptateurs I²C 24xx, SPI 25xx, Microwire 93xx et NOR SPI, socket ZIF/clip validé.

## Dossiers de conception
- [Interlock matériel Rev A2](rev-a2-hardware-interlock.md) — surveillance séparée ESP32/STM32, watchdogs latched, états inactifs des PHY et séquence de coupure.
- [Étude PHY J1850 Rev A2](rev-a2-j1850-phy-study.md) — composants VPW historiques obsolètes, architecture discrète VPW/PWM et exigences avant choix des MOSFETs/comparateurs.
- [Arbre d'alimentation Rev A2](rev-a2-power-tree-candidates.md) — références candidates pour l'entrée VBAT, les rails 5/3,3 V et la sortie programmable J2534 ; valeurs et protections externes encore à dimensionner.
- [Allocation STM32G474RET6 Rev A2](rev-a2-stm32g474-pin-allocation.md) — trois contrôleurs FDCAN internes, quatrième contrôleur MCP2518FD optionnel via SPI2, mapping LQFP64, GPIO expander et correction des conflits de broches.
- [Architecture physique J2534 / GMLAN Rev A2](rev-a2-j2534-gmlan-architecture.md) — matrice DLC corrigée, ressources J2534-1, extensions GM, architecture des voies physiques et livrables requis avant fabrication.
- [Architecture d'interconnexion Rev A](rev-a-interconnect.md) — blocs fonctionnels et liaisons candidates.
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


## Rev A2 — benchmark VXDIAG VCX FD

Le VXDIAG VCX FD est désormais le benchmark fonctionnel principal (et non le VCX PLUS). La référence et les limites de ses spécifications sont consignées dans [rev-a2-vcx-fd-reference-architecture.md](rev-a2-vcx-fd-reference-architecture.md) et son schéma de blocs dans [rev-a2-vcx-fd-block-architecture.mmd](rev-a2-vcx-fd-block-architecture.mmd).

La Rev A2 actuelle reste une étude préliminaire : trois FDCAN du STM32G474 sont des candidats pour trois canaux CAN FD, mais la matrice de routage DLC, les PHY legacy, le DoIP, le choix du processeur réseau et les interlocks doivent être consolidés avant le schéma KiCad et la BOM finale. Aucun composant candidat ne doit être acheté pour le PCB sur la seule base de cette architecture.

- [Matrice contrôleurs/canaux](rev-a2-vcx-fd-channel-controller-matrix.md) : correction explicite pour conserver trois CAN FD indépendants tout en ajoutant SWCAN et Mid-Speed simultanés.

- [Matrice de routage DLC et DoIP](rev-a2-dlc-routing-matrix.md) et [net schedule J1962](rev-a2-dlc-net-schedule.csv) : brochage, DoIP 100BASE-TX option 1/2, activation pin 8, interlocks et état des routes.

- La couche DoIP sur le DLC est spécifiée en 100BASE-TX, avec deux affectations J1962 ISO 13400-4. Le TJA1103 100BASE-T1 ne remplace pas ce PHY DLC.

- [Étude PHY DoIP 100BASE-TX](rev-a2-doip-phy-study.md) : DP83848Q-Q1 présélectionné pour le DLC ; MAC réseau, magnétics et protections restent à fermer.

- [Stratégie d'assemblage sans soudure CMS utilisateur](rev-a2-assembly-and-sourcing-strategy.md) : modules préassemblés pour le prototype, PCBA assemblée en usine pour la version intégrée, faisceaux détrompés et aucun composant CMS à souder par l'utilisateur.
- [Plan d'interconnexion modulaire sans soudure utilisateur](rev-a2-assembly-interconnect-plan.md) : découpage des cartes, règles de connectique, séquence de montage du prototype de banc et exigences PCBA. Aucune soudure CMS utilisateur ; soudure THT simple possible si explicitement prévue.
- [Évaluation des modules préassemblés pour prototype](rev-a2-prototype-module-assessment.md) : vérification des cartes Nucleo/ESP32 et des modules CAN FD, limites de disponibilité et séparation stricte entre banc et interface véhicule.

- [Étude comparative ELM327](rev-a2-elm327-integration-study.md) : analyse conservée à titre documentaire ; l'ELM327 n'est pas retenu dans l'architecture de référence, qui reste native.


## Priorité actuelle — prototype DIY sous 70 €
- [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md) — architecture, budget, périmètre et étapes.


## Priorité actuelle
- [MVP DIY économique](rev-a2-diy-under-70-eur-mvp.md)
