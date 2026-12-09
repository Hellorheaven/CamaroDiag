# Recettes fonctionnelles par protocole / Protocol acceptance

### Complément Mode 01 C9/CB — 08/12/2026

C9 : 17 octets, concentrations O2 et lambda des capteurs 5/6 des bancs 1/2, huit bits de support indépendants. Conversions selon la table secondaire [Pelican](https://pelican.clutch.engineering/cars/saej1979/parameters) : concentration ×100/65535 %, lambda /8192. CB : 5 octets, pression d'échappement du capteur 2 de chaque banc /100 kPa, support A0/A1. Les anciens PID 8C/9C et 73 restent inchangés. Trois moteurs hôtes et admission firmware ; tests des masques, des limites et des largeurs, y compris les données figées jusqu'à 41 octets pour DC. Révision normative exacte à confirmer ; tests écrits, non exécutés.

### Complément Mode 01 D3/D5/D6/D7/D8/DC — 08/12/2026

Six définitions supplémentaires : D3 (distance moteur, mot non signé de 32 bits /10 km, distinct du kilométrage total A6), D5 (11 octets, tension /20 V, débit carburant /2000 g/s, courant moyen ×72/1000 A et puissance moyenne ×36/100000 kW de la pile à combustible), D6 (nombre de cycles propulsion depuis effacement des DTC, 16 bits), D7 (5 octets : dosage demandé /2 %, mode brut et débit maximal ×3/10000 kg/h du doseur DEF B), D8 (octet de disponibilité du calcul de capacité, 0 non prêt, 1 prêt, autres codes inconnus), DC (41 octets, deux compteurs non signés de 32 bits en secondes pour chacun des cinq dispositifs AECD 21..25). Les masques de support filtrent les canaux, y compris les paires AECD ; conserver les valeurs encodées, pas de déduction de commande admissible ni de kilométrage véhicule depuis D3. Sources secondaires [Pelican](https://pelican.clutch.engineering/cars/saej1979/parameters), [OBDAI](https://obdai.app/support/does-obdai-work-with-hybrid-and-electric-vehicles/). Le catalogue secondaire Pelican n'identifie pas DB ; aucune définition inventée. Tests écrits, non exécutés. Annexe officielle à confirmer.

### Complément Mode 01 CE/CF/D0/D1/D2/D4/D9/DA — 08/12/2026

Huit définitions en lecture seule : CE (9 octets, quatre pressions EVAP C/D signées /4000 ou /500 kPa), CF (9 octets, quatre températures catalyseur /10−40 °C), D0 (7 octets, distance depuis actualisation SOH et deux énergies de réserve /10 kWh), D1 (4 octets, limite et puissance effective de charge /20 kW), D2 (3 octets, SOCE et SOCR ×100/255 %), D4 (4 octets signés, puissance moyenne dernière seconde ×36/10000000 kW), D9 (4 octets non signés, énergie utile calculée /1000 kWh), DA (4 octets signés, courant moyen dernière seconde ×36/10000 A). CE/CF/D0/D2 filtrent les canaux par les bits de support. Sources secondaires : [Pelican, champs et conversions](https://pelican.clutch.engineering/cars/saej1979/parameters), [OBDAI, catalogue avril 2024](https://obdai.app/support/what-obd2-data-can-obdai-read/) et [détail électrification](https://obdai.app/support/does-obdai-work-with-hybrid-and-electric-vehicles/). Le catalogue secondaire déclaré couvre les PID 00..DC sauf CA ; annexe normative officielle complète à confirmer. Aucune commande, aucune déduction d'applicabilité réelle. Trois moteurs hôtes et admission firmware CAN sélectionnée ; tests de masques, signe, unités, largeur et limite 32 bits écrits, non exécutés.

### Complément Mode 01 CC/CD — 08/12/2026

Deux définitions supplémentaires pré-juillet 2026 pour les véhicules électrifiés : PID CC régime et CD couple des moteurs A à H. Les huit bits de support de l'octet A correspondent respectivement aux huit mots signés big-endian de 16 bits (17 octets de données), sans échelle additionnelle, rpm ou N·m. Canaux non annoncés omis ; zéro et valeurs négatives sont des mesures, non des commandes. Sources secondaires : [Pelican, champs EMA_RPM à EMH_TQ et bits de support](https://pelican.clutch.engineering/cars/saej1979/parameters), [OBDAI, catalogue déclaré avril 2024](https://obdai.app/support/does-obdai-work-with-hybrid-and-electric-vehicles/). L'annexe officielle complète reste à vérifier. Kotlin/C#/C++ et admission firmware sélectionnée, sans nouvelle commande ni changement de classificateur CJ/1 historique. Tests écrits des 256 masques et des limites signées, longueurs exactes ; non exécutés.

### Complément Mode 01 A9 — 08/12/2026

A9 (ABS disable switch state) : projection en lecture seule du bit B0 uniquement si A0 indique son support, disposition historique de quatre octets selon [archive janvier 2024](https://offline.goud.so/content/wikipedia_en_all_maxi_2024-01/A/OBD-II_PIDs), fonction également citée dans [Elektor, 2016](https://www.elektormagazine.com/labs/obd2-for-raspberry-pi). Les autres bits restent non interprétés ; aucune inférence de désactivation effective du freinage, aucune commande ABS. Les tableaux secondaires divergent sur la longueur ; la révision normative autorisée reste à confirmer. Kotlin/C#/C++ et admission firmware CAN sélectionnée ; tests écrits, non exécutés. Les archives historiques restent inchangées.

### Complément de rapprochement — 08/12/2026

Mode 09 : lecture individuelle, inspection hors ligne, vérification, interface Windows et campagnes dédiées Android/Windows/Linux raccordées aux InfoTypes CAN 10/11/12. Une nouvelle campagne qui annonce ces types utilise le schéma v2 et doit les observer ; v1 reste vérifiable selon son ensemble initial. Les nouvelles lectures ne changent pas le protocole de transport. Les annexes G16/G17 (OCT2011, p.142) établissent 10/11 ; le manuel simulateur Au OBD2 CAN (mars 2023, tableau 4-13) corrobore 10/12. TID 03 nommé dans l'inventaire documentaire, sans constructeur de PDU ni accès écriture : tableau 4-12 du même manuel. La qualification de TID 02/03 reste ouverte.


- Mode 01 : 114 définitions multicanaux et 32 définitions catégorielles rapprochées entre les trois moteurs hôtes ; les longueurs multicanaux sont couvertes côté ESP32/STM32. Les cinq nouvelles admissions sélectionnées sont 95/96/97/C7/C8. Les archives conservent leurs règles historiques.
- Mode 09 : décodage CAN des InfoTypes 10 (identifiant protocole brut), 11 (révision GTR, uniquement si applicable et annoncée), 12 (compteur non signé de cycles moteur alimenté). Sources historiques G16/G17 J1979DA OCT2011 et manuel de simulateur 2023, table 4-13 : https://device.report/m/3439fa282db6521c708d30e310a89fafd95c0be00635c2932907dd8fe7f0e47b . Aucun changement automatique de transport, aucune déduction de conformité. Les recettes legacy et historiques gardent leurs sélections d'origine. Validation d'intégration et campagne multi-hôtes restantes.
- Mode 08 : le même manuel, table 4-12, atteste aussi TID 03 (inducement system re-initialization) avant l'édition exclue de juillet 2026. Cette mention documentaire ne suffit pas à définir son PDU exact, ses conditions OEM ou son acquittement ; aucune transmission 0803 ajoutée. TID 02 : préconditions et arrêt dépendants du constructeur ; le cas Silverado 2020 documente une procédure de service, mais ne démontre pas son équivalence avec 0802. Aucune activation déduite des seules télémétries.


## Tableau de rapprochement J1979 classique — Release 2.1.0 (06/12/2026)

Référentiel de travail : ISO 15031-5:2006 (services classiques, annexes C/E/F), définitions J1979DA d'octobre 2011 G8–G15 déjà intégrées et autres définitions historiques explicitement sourcées dans le moteur. Ceci est une **matrice des fonctions identifiées**, pas une certification exhaustive de toutes les tables normatives. Edition juillet 2026 hors périmètre sur décision propriétaire. Les réponses et fonctions GM/Chevrolet non documentées restent à identifier, sans extrapolation. Chaque ligne conserve l'applicabilité au véhicule et au transport.

| Mode | Android (API native et consommateurs) | Windows / Linux (natif) | Applicabilité / limite |
| --- | --- | --- | --- |
| 01 | Obd2FeatureEngine, J1979LiveRecorder, diagnostic et recettes | ObdJ1979LiveRecorder / j1979_live et j1979_legacy_live, campagnes réseau | PID annoncés, échelles documentées, inconnu brut ; inventaire normatif historique à rapprocher |
| 02 | Obd2FeatureEngine, J1979FreezeCampaign, J1979FreezePanel | ObdJ1979FreezeCampaign / j1979_host_freeze et j1979_legacy_freeze | Frame 00 et campagne explicite multiframe, support propre à chaque frame, jamais de balayage OEM supposé |
| 03/07/0A | Obd2FeatureEngine, ObdDtcModeRead, ObdScanJsonExport | ObdJ1979FunctionalScan et ObdJ1979LegacyScan / j1979_can_network_scan, j1979_legacy_scan | DTC confirmés/en attente/permanents, preuves incomplètes ; 0A seulement si applicable |
| 04 | ElmJ1979ClearRecipe, ElmJ1979LegacyMutation | ObdJ1979ClearRecipe, ObdJ1979LegacyMutation / recette CAN et j1979_legacy_mutation | Intervention indépendante, deux confirmations, baseline, réponse et relecture ; pas de programmation OEM |
| 05 | ObdLegacyOxygenTests, ObdLegacyMonitorValues, écran/export scan | ObdJ1979LegacyScan, ObdJ1979LegacyMonitorValues / j1979_legacy_monitor | Protocoles 1..5 seulement ; TID historiques documentés, valeurs brutes sinon ; CAN utilise Mode 06 |
| 06 | Obd2FeatureEngine.readCanMonitorEvidence, ObdCanMode06Report, ObdCanMonitorRecords, ObdLegacyMonitorValues | ObdJ1979FunctionalScan, ObdJ1979LegacyScan / j1979_monitor_scaling, j1979_legacy_monitor | CAN MID/TID/UASID, legacy TID/CID/limites ; unités connues uniquement |
| 08 | ObdMode08Inventory, ObdMode08Definition, ElmJ1979EvapTest, ElmJ1979LegacyMutation, évaluation FAP par répondant et export | ObdJ1979Mode08Definition, ObdJ1979EvapTest, ObdJ1979LegacyMutation / j1979_mode08_definition, recettes CAN/legacy, inspect-dpf-report | Inventaire TID 01/02, classification F1 et refus Data A legacy par source ; préqualification FAP 02 en lecture seule sur 0800/0151/018B/010D/010C ; activation non autorisée, conditions OEM de démarrage/arrêt à établir ; ACK distinct de fin du test |
| 09 | Obd2FeatureEngine, ObdJ1979ExtendedVehicleInfo, ObdScanJsonExport | ObdJ1979VehicleInfoDiscovery, ObdJ1979ExtendedVehicleInfo / j1979_vehicle_info, j1979_legacy_info | VIN/CALID/CVN/nom, compteurs et textes documentés ; données inconnues brutes, réponses manquantes explicites |

**Mode 01 — inventaire historique SAE J1979DA_201110 (07/12/2026).** Rapprochement statique des tables de code Kotlin/C#/C++ au SHA `16b5e6e` : les 146 identifiants de données du périmètre d'octobre 2011 (01..94 hors 02 et sélecteurs de pages 20/40/60/80, plus 98/99/9C) sont présents dans les familles scalaire, multicanal, état ou contexte des trois moteurs. Le PID 02 déclencheur de trame figée est traité par le Mode 02 ; les pages d'inventaire relèvent de l'annexe A. Les identifiants réservés dans cette édition (95..97, 9A/9B, 9D..FF hors sélecteurs de pages) ne deviennent pas des fonctions fictives ; les définitions ultérieures déjà documentées, notamment A6, sont conservées. Les 71 tables multicanaux (largeurs, masques, champs, formules et sentinelles) correspondent exactement entre les trois langages. Ce constat est une couverture des identifiants et une parité des tables, pas un audit exhaustif de toutes les valeurs ni des consommateurs. Source : [SAE J1979DA_201110](https://doi.org/10.4271/J1979DA_201110), [copie de consultation](https://f30.bimmerpost.com/forums/attachment.php?attachmentid=1800282&d=1523076762), annexe B, notamment B131 p.102. Corrections : B121 p.90, PID 8E — le couple de friction ne doit pas être négatif ; rejet d'une valeur brute inférieure à 125 dans les trois décodeurs et la console Android, conservation du brut dans les chemins d'erreur existants. B60/B61 pp.34–36 : configuration 4F/50 explicitement validée dans la console Windows ; les PID 41/4F/50 ont une largeur de quatre octets dans le décodeur de réponses multi-PID, ce qui évite de masquer les PID suivants. Tests de couverture et de frontière écrits, non exécutés. Reste à inventorier les ajouts des éditions ultérieures réellement applicables (hors juillet 2026), puis vérifier les conversions, applicabilités et raccordements. Aucune conclusion de conformité universelle.

**Mode 01 — extensions postérieures à octobre 2011 (07/12/2026, lot 1).** Dix nouveaux identifiants en lecture seule : 9A (6 octets, tension /64 V, courant signé /10 A et états de charge), 9D (4 octets, deux débits massiques indépendants /50 g/s), 9E (2 octets, débit d'échappement /5 kg/h), 9F (9 octets, 8 pourcentages A/B par banc /255 × 100 conditionnés par les bits de support), A1 (9 octets, concentrations NOx corrigées bancs 1/2 capteurs 1/2), A2 (2 octets, débit par cycle cylindre /32 mg/stroke), A4 (4 octets, code de rapport B7..4 et rapport C/D /1000), A5 (4 octets, dosage DEF B/2 % et consommation du cycle C/D /2000 L), A7/A8 (9 octets chacun, concentrations NOx brutes/corrigées bancs 1/2 capteurs 3/4). A1/A7/A8 : bit de disponibilité du résultat distinct du support du capteur ; pas de valeur numérique en l'absence de résultat. A4 : code 1 non discriminant entre premier rapport et marche arrière ; pas d'inférence de direction. A5 : conserver l'échelle encodée, sans affirmer qu'une valeur supérieure à 100 % est une commande physiquement admissible. Aucune commande de boîte ou de dosage.

Sources secondaires publiques corroborant les champs : [CSS Electronics, table J1979](https://www.csselectronics.com/pages/obd2-pid-table-on-board-diagnostics-j1979), [Pelican, Dacia Sandero — 9D/9E/9F/A2](https://pelican.clutch.engineering/cars/dacia/sandero/parameters), [Kia Ceed — A4, support 2018](https://pelican.clutch.engineering/cars/kia/ceed/parameters), [Chevrolet Silverado 1500 — A1/A5/A7/A8, support 2021](https://pelican.clutch.engineering/cars/chevrolet/silverado-1500/parameters), [Ford F-150 — 9A, support depuis 2021](https://pelican.clutch.engineering/cars/ford/f-150/parameters). Référence d'édition à examiner : [J1979DA_201702](https://doi.org/10.4271/J1979DA_201702), [J1979DA_202404](https://doi.org/10.4271/J1979DA_202404). L'annexe normative complète de ces éditions n'a pas été obtenue : ces ajouts ne constituent pas une certification de conformité à une édition. Ne pas attribuer aux véhicules cités les capacités réelles sans interrogation de l'ECU. Masques non documentés conservateurs ; les données rejetées restent brutes dans les parcours d'acquisition.

Contrôle statique au SHA `de9511f` : 81 définitions multicanaux identiques Kotlin/C#/C++, dont les 10 ajouts (30 champs numériques potentiels). Les quatre nouvelles projections d'état (9A, A1, A7, A8) utilisent le même mécanisme existant. Tests écrits sur bornes, longueurs, support et non-disponibilité, pas encore exécutés. Reste notamment à sourcer et implémenter 9B, A3, AA, AB, AC et AE ainsi que les autres identifiants documentés des éditions applicables avant juillet 2026 ; vérifier les changements de sémantique de PID historiques (ex. flags de résultat du 83). Ne pas prétendre avoir clôturé le catalogue plus récent.

**Mode 08 — comparaison de deux états FAP (07/12/2026).** Les moteurs natifs distinguent une transition observée actif/inactif, l'absence de changement, le changement de carburant déclaré et les preuves insuffisantes. Le pont Linux expose la commande `camarodiag-native --compare-j1979-dpf-reports 7E0 7E8 VIN PREMIER.json SECOND.json COMPARAISON.json` et l'action Qt « Hors ligne — Comparer deux états FAP ». Deux rapports natifs distincts sont rejoués avec le même VIN indépendant et la même paire CAN ; les empreintes des fichiers sources sont conservées, les fichiers sont relus avant l'export, aucune écriture du véhicule n'est effectuée. Les rapports partiels ne permettent pas de conclure à un changement d'état. L'ordre est fourni par l'utilisateur, non attesté ; une transition active vers inactive n'est pas une preuve de réussite, d'achèvement ou de causalité. Android : dans la carte Mode 08, conserver le relevé courant comme référence temporaire, puis relancer le scan ; comparaison par même VIN observé, protocole et répondant, inventaires complets, aucune association anonyme. Un ELM dont les en-têtes sont activables effectue une confirmation VIN adressée supplémentaire uniquement si TID 02 est annoncé et la preuve manque. Windows : comparaison du scan précédent et du scan courant dans la même autorisation, sur le même adaptateur, protocole, paire CAN et VIN de référence revérifié avant/après les deux campagnes. Les deux parcours de comparaison des scans courants restent en mémoire. Windows propose en plus « Comparer les scans FAP sauvegardés » dans les tests privés, avec VIN de référence saisi, sélection de deux exports CAN Windows `camarodiag-functional-j1979-can-v1` complets et revérifiés, rejeu de la séquence de lecture et comparaison des statuts avec les octets archivés. Le CLI Windows utilise le même ordre de paramètres que Linux : `CamaroDiag.J2534Bridge.exe --compare-j1979-dpf-reports 7E0 7E8 VIN PREMIER.json SECOND.json COMPARAISON.json` ; la paire CAN indépendante est obligatoire sur le CLI. Les ponts Windows et Linux acceptent désormais les deux formats CAN de bureau (`camarodiag-functional-j1979-can-v1` et `camarodiag-functional-j1979-can-linux-c-v1`) dans cette commande et leurs interfaces de comparaison FAP. Chaque moteur rejoue indépendamment les séquences du rapport étranger ; seuls les rapports étrangers complets dont chaque échange est positif et redécodable sont admis. La vérification stricte des projections du rapport Linux natif reste inchangée et distincte. Un même transcript réexporté sous un autre format est refusé. Le VIN indépendant et la paire CAN sont communs ; deux débits déclarés différents sont refusés, mais le débit absent des exports Linux n'est pas inventé ni physiquement attesté. Les formats sources et les limites de vérification figurent dans les résultats. La sortie Windows conserve les deux SHA-256, est publiée sans écraser un fichier existant et refuse les entrées modifiées. Android : bouton « Comparer les scans FAP sauvegardés » depuis le scan OBD, même sans scan courant ni adaptateur. Saisir le VIN indépendant, sélectionner deux exports CAN Android `camarodiag-obd-scan-v1`, Windows `camarodiag-functional-j1979-can-v1` ou Linux `camarodiag-functional-j1979-can-linux-c-v1` (16 Mio maximum chacun), puis comparer. Pour les formats de bureau, Android rejoue la séquence de lecture et les pages de disponibilité, exige les réponses positives, le VIN initial/final identique à la référence et une paire physique standard ; la projection FAP est recalculée à partir des octets. Les captures Android ELM adressées peuvent être rapprochées des exports de bureau par VIN et répondant communs, avec rejet d'un conflit de protocole déclaré. L'adresse de requête absente de l'archive Android et le débit absent de l'archive Linux restent inconnus. Le rejeu des rapports de bureau ne certifie pas toutes les projections dérivées étrangères. Reconstitution des inventaires 01/08 à partir du journal des échanges, rapprochement des pages et des lectures FAP, validation des réponses VIN et de la largeur CAN ELM. Refus des relevés anonymes non attribuables, simulés, USB sans projection compatible, incomplets ou contradictoires. Les valeurs FAP dérivées archivées ne sont pas utilisées. Export Android `camarodiag-j1979-dpf-android-comparison-v1` via le sélecteur de documents, avec deux SHA-256 sources et des journaux, état par répondant, nouvelle lecture des sources avant écriture ; pas de garantie d'atomicité du fournisseur de documents Android. Le rejeu Android est limité à la projection FAP et ne valide pas toute la séquence du scan ni l'authenticité de l'adressage déclaré. Pour le CAN physique assemblé, l'adresse déclarée est comparée mais le débit n'est pas attesté dans cet export. Les trois logiciels acceptent les trois familles de fichiers pour cette comparaison. Sur Windows/Linux, les exports Android sont admis uniquement si le calculateur CAN physique est explicitement sélectionné et les PDU utiles assemblés sous forme hexadécimale canonique, sans en-tête. Les moteurs de bureau reconstruisent les inventaires 01/08 à partir du rawLog, vérifient le VIN brut et les projections par répondant, et recalculent l'état FAP. Ils refusent les mutations, les relevés simulés, les inventaires incomplets, les réponses FAP ambiguës et l'ELM Android non sélectionné. L'adresse TX standard est déduite du répondant déclaré, jamais présentée comme enregistrée dans le rapport Android ; le CLI la confronte à la paire indépendante. La projection FAP Android ne certifie pas la séquence complète du scan, contrairement au rejeu de campagne native de bureau. Les archives ELM Android avec plusieurs répondants restent lisibles sur Android seulement. Les empreintes identifient les sources ; elles ne certifient pas que deux fichiers de familles différentes proviennent de captures physiques distinctes. Le rejeu des fichiers Windows porte sur la séquence, les réponses et les statuts, pas sur l'authenticité du véhicule ni sur tous les champs dérivés de présentation. Aucune activation ni conclusion de réussite. Tests écrits ; validation logicielle et matérielle en attente.

**Modes 05/06/08 — délais et données FAP (07/12/2026).** Android : échéance monotone commune, réponse brute conservée mais non admise après expiration, aucun nouveau dispatch après clôture du budget. Mode 08 : réanalyse du PDU unique par répondant, rejet des réponses mélangées et des PID empruntés à un autre calculateur ; inventaire CU/1 raccordé au répondant physique sélectionné. Les trois moteurs exposent les signaux SAE documentés des PID 78/79, 7A/7B/7C, 8B, 98/99 (températures, pressions, statistiques de régénération), sans assimiler le critère de déclenchement à une masse de suie ni inventer de position de sonde. Aucun de ces éléments ne suffit à autoriser TID 02. Régressions écrites, gate groupé et qualification véhicule non effectués.

**Mode 06 — notes GM et catalogue d'octobre 2011 (07/12/2026).** Les 21 notes GM GMLAN rev4 (pp. physiques 34–40) sont consultables, sans correction automatique ni verdict OEM ; 708 triplets inchangés. [SAE J1979DA_201110](https://doi.org/10.4271/J1979DA_201110), [copie de consultation](https://f30.bimmerpost.com/forums/attachment.php?attachmentid=1800282&d=1523076762), tables C2/D1 pp. 104–107 : 86 identités MID dans le catalogue versionné (70 historiques conservées, 16 supplémentaires). Contrôle des associations TID/UASID strictement définies ; MID cylindres 13–16 identifiables, pas d'extrapolation des TID de compteurs 0B/0C. Vues et régressions trois moteurs ; validation en attente.

**Mode 08 — catalogue et réponses F1 (07/12/2026).** [SAE J1979DA_201110](https://doi.org/10.4271/J1979DA_201110), [copie de consultation](https://f30.bimmerpost.com/forums/attachment.php?attachmentid=1800282&d=1523076762), annexe F table F1, p. 130 : 01 préparation du test de fuite EVAP, 02 demande de régénération du filtre à particules diesel. Les inventaires n'actionnent aucun test. Classification pure de réponses déjà corrélées : acquittement exact, refus terminal NRC, raison legacy DATA_A conservée sans interprétation constructeur ; réponses pendantes, hors service, TID erroné, tronquées ou avec remplissage incorrect restent incertaines. Aucun ACK n'est une preuve de fin ou de réussite. Kotlin/C#/C++ et libellés GUI ; réutilisation du classificateur pour EVAP CAN Android/Windows, sans extension des droits. **Recette d'exécution TID 02 non implémentée**, à concevoir avec conditions constructeur applicables et contrôle d'état indépendant ; aucun dispatch de régénération depuis le catalogue. Tests écrits, non exécutés.

**Rapprochement historique complémentaire — PID 5F (06/12/2026).** SAE J1979DA_201110, table B76, p. 43, DOI [10.4271/J1979DA_201110](https://doi.org/10.4271/J1979DA_201110) ([copie de consultation, p. 43](https://zpost.com/forums/attachment.php?attachmentid=1460101#page=43)). Mode 01, un octet, déclaration d'exigences d'émissions poids lourds : 0E/0F/10 mappés aux catégories Euro IV B1, Euro V B2, EEV C ; autres valeurs conservées en UNKNOWN avec octet brut. Kotlin/C#/C++ intégrés aux projections catégorielles existantes ; console Android/Windows et rapports natifs selon leur périmètre. Tests couvrant les 256 codes, largeur et corrélation. Applicabilité à déterminer par véhicule et PID annoncé ; aucune preuve de conformité réglementaire ni présomption de support Camaro 2012. Aucune nouvelle hypothèse Mode 02 ou J1979-2. Validation du nouveau lot en attente.

**PID 86 — rapprochement historique complémentaire (06/12/2026).** J1979DA_201110, table B113, p.80 ([référence SAE](https://doi.org/10.4271/J1979DA_201110), [copie de consultation](https://zpost.com/forums/attachment.php?attachmentid=1460101#page=80)). Mode 01, cinq octets, bits de présence 0 et 1 indépendants, 2–7 réservés ; deux concentrations massiques PM (bancs 1/2, capteur 1), valeurs non signées sur deux octets, 1/80 mg/m3 par bit. Aucun signal si non annoncé, aucun résultat décodé si longueur ou masque invalide. Intégration dans les projections natives Kotlin/C#/C++ et tests des masques, des bornes et du routage console ; applicabilité conditionnée par le véhicule et la réponse ECU, pas de qualification physique ni de présomption pour Camaro 2012. Validation à confirmer.

**PID 88 — rapprochement historique complémentaire (06/12/2026).** J1979DA_201110, B115, pp.82–84 ([référence SAE](https://doi.org/10.4271/J1979DA_201110), [copie consultée](https://f30.bimmerpost.com/forums/attachment.php?attachmentid=1800282&d=1523076762#page=82)). Mode 01, 13 octets : état actuel SCR, quatre groupes de causes historiques, cinq distances de la fenêtre glissante (km, compteurs non signés de 16 bits). Décodeurs catégoriels et multi-signaux Kotlin/C#/C++ ; refus des bits réservés et des causes actuelles avec état inactif. Conservation des valeurs encodées, sans les assimiler au kilométrage total, ni autoriser un effacement. Applicabilité conditionnée au véhicule et à la réponse ECU. Tests des deux projections et de leur exposition, validation en attente.

**PID 8F, 90 et 91 — rapprochement historique (06/12/2026).** J1979DA_201110, pp.91–93, tables B122, 123 et 124 ([référence SAE](https://doi.org/10.4271/J1979DA_201110), [copie consultée](https://f30.bimmerpost.com/forums/attachment.php?attachmentid=1800282&d=1523076762#page=91)). Les deux sorties PM normalisées 8F sont signées sur 16 bits, 0,01 % par bit ; contrôle des bits réservés également dans la projection numérique. Les PID 90 et 91 WWH-OBD combinent les états existants avec trois compteurs horaires distincts (véhicule, ECU, maximum B1), non signés à 1 h/bit. Aucun de ces compteurs ne représente les heures totales moteur ou une autorisation de remise à zéro. Décodeurs Kotlin/C#/C++ et tests des bornes, valeurs négatives, bits réservés et octets bruts. Applicabilité conditionnée au véhicule ; validation logicielle en attente.

**PID 93 et 94 — rapprochement historique (06/12/2026).** J1979DA_201110, B126–B127, pp.95–98 ([référence SAE](https://doi.org/10.4271/J1979DA_201110)). Le PID 93 est déjà correctement conditionné au bit de disponibilité dans les trois moteurs ; ajout de tests de frontière. Pour le PID 94, les cinq compteurs NOx de 16 bits ne doivent pas afficher FFFF comme 65535 heures : cette valeur signale une donnée non disponible. La projection numérique refuse aussi le bit réservé B7 ; les trois états d'incitation restent indépendants du bit de support du voyant NOx. Les valeurs 0 et FFFE demeurent des mesures valides. Implémentation et régressions Kotlin/C#/C++, lecture seule, sans présomption de support véhicule ni recette physique. Validation à confirmer.

**PID 70/71/8B — cohérence des projections mixtes (06/12/2026).** Les définitions catégorielles existantes imposent déjà le rejet du quartet supérieur réservé dans l'octet J (70), F (71) ou B (8B). La projection numérique indépendante applique maintenant ces mêmes contrôles sur Kotlin/C#/C++ afin de ne pas publier de mesures dérivées d'un enregistrement rejeté par le décodeur d'état. Tests exhaustifs des 256 valeurs de chacun des trois octets, sans nouvelle hypothèse normative ni modification d'applicabilité. Validation du nouveau lot en attente.

**Mode 06 GM GMLAN rev4 — extension de 27 triplets (06/12/2026).** Pages physiques 29–33 du [référentiel constructeur](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf) : cinq associations spécifiques TID A5/UASID 24 pour cylindres 4 à 8 uniquement, et 22 associations B2/B3 concernant la surveillance DPF, injection, température, efficacité, pression et substrat. Total de 245 triplets candidats identiques Kotlin/C#/C++. Les notes 14/15/16/21 sont conservées ; les variantes standard de ratés 0B/0C restent inchangées en raison des restrictions selon millésime et motorisation. B2/F0/17 existe avec et sans note 16, même famille de test ; aucun millésime présumé. La note 21 concerne les millésimes 2022 et suivants. Aucun nouveau calcul ni verdict constructeur, aucune extrapolation à d'autres cylindres ou bancs. Tests exacts sur les 27 associations et cas négatifs ; applicabilité non vérifiée, validation logicielle à confirmer.

**Mode 06 GM — sondes lambda banc 2 (06/12/2026).** Pages physiques 11–13 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=11) : 33 triplets supplémentaires MID 05/06 pour réponse lambda, transitions, pente, temps de réponse et tests après catalyseur. Les clés des tests standard déjà présentes restent inchangées ; aucune conversion nouvelle. Notes 1/9/16 conservées là où le triplet est annoté sans variante générale. La note 9 concerne certains modèles 2010, dont Camaro 3.6 VIN X ; une mesure égale à la limite peut alors correspondre à un test échoué. Ne pas appliquer cette exception automatiquement à la Camaro 2012 LFX. Le contrôle statique sur fefc60b confirme 278 triplets uniques identiques entre Kotlin/C#/C++ (clés et notes). Tests des 33 associations exactes et refus des extrapolations ; validation logicielle de ce lot en attente, applicabilité véhicule non vérifiée.

**Mode 06 GM — MID 01, complément (06/12/2026).** Pages physiques 1–3 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf) : 66 nouveaux triplets exacts pour la réponse dynamique et la plausibilité lambda, les contrôles PM/NOx et variantes de conversion. Les tests standard historiques ne sont pas redéfinis. Les variantes partageant une même famille de test avec et sans note de millésime conservent le libellé générique sans présumer d'applicabilité ; les notes spécifiques sont conservées pour les autres triplets. Les cas F0/F2 UASID 90 identifient le capteur 2 comme indiqué dans la source, sans renommer le MID. Pas de nouvelle conversion ni de verdict constructeur. Contrôle statique au SHA 58bc8c2 : 344 triplets uniques et identiques dans les trois moteurs. Fixtures positives et refus des UASID extrapolés ; validation logicielle en attente.

**Mode 06 GM — fin MID 01 et MID 02 (06/12/2026).** Pages physiques 4–7 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=4) : 81 nouveaux triplets exacts (6 MID 01, 75 MID 02) concernant les capteurs aval, la dynamique lambda, les contrôles PM/NOx et les variantes de conversion. Les descriptions identiques répétées avec et sans note de millésime ne sont pas dédoublées ; aucune applicabilité véhicule n'est présumée. Les tests standard historiques et conversions restent inchangés. Contrôle statique au SHA e801ef0 : 425 triplets uniques identiques entre Kotlin/C#/C++. Tests positifs et négatifs ajoutés, validation logicielle en attente.

**Mode 06 GM — MID 03 et 04 (06/12/2026).** Pages physiques 7–11 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=7) : 115 nouveaux triplets exacts pour la surveillance des capteurs supplémentaires du banc 1, PM, NOx, réponse dynamique et plausibilité. Les références explicites à des capteurs différents du MID (notamment E0/E2, F0/F2, FB/FC du MID 04) sont conservées sans déduction de câblage ou d'applicabilité. Les doublons documentaires de même signification ne sont pas dédoublés. Aucune nouvelle conversion et aucun verdict constructeur ; contrôle statique au SHA 1d1a64a : 540 triplets uniques identiques entre Kotlin/C#/C++. Tests positifs et négatifs ajoutés, validation logicielle en attente.

Transport de recette : CAN classique ISO 15765-4 (ELM 6–9, J2534 Windows, SocketCAN Linux) et J1850 PWM/VPW, ISO 9141-2, ISO 14230-4 (ELM 1–5, variantes J2534 legacy documentées). USB natif : captures et autorisations existantes à conserver, qualification de carte séparée. Ne pas assimiler la présence d'un codec à un chemin matériel validé.

Preuves intermédiaires : Android [47667783418](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47667783418) au SHA bec0c2a4e7ae09cf8efb30604bf59ad82aeb71d5, natifs Windows/Linux [47666918424](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47666918424) au SHA 9aae3a1a3e935d38e202e00fb2da0f6b72a866db, firmware [47667783400](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47667783400). Ces lots ne sont pas le préflight final. Restent le rapprochement des définitions historiques par édition et extensions GM/Chevrolet applicables, l'inventaire des cas non applicables et le gate complet sur un SHA unique. Les essais véhicule réel sont une recette distincte, non bloquante pour la clôture logicielle.

**Extensions Mode 01 C7/C8 — 08/12/2026.** C7 : distance depuis reprogrammation ou remplacement du module, deux octets non signés à 1 km/bit, distincte du kilométrage total et du PID A6. C8 : trois états de témoins PCD/NCD/commun, champs de deux bits (décalages 4, 2, 0), quatre états OFF/ON/BLINK/NOT_USED ; les deux bits supérieurs ne sont pas interprétés. Sources secondaires : [archive janvier 2024](https://offline.goud.so/content/wikipedia_en_all_maxi_2024-01/A/OBD-II_PIDs), [paramètres détaillés Pelican](https://pelican.clutch.engineering/cars/saej1979/parameters), [discussion datée mars 2024 C7](https://github.com/brendan-w/python-OBD/issues/272). Définitions préexistantes à l'édition exclue ; pas de présomption de support véhicule ni d'interprétation d'un historique de programmation. Kotlin/C#/C++ : projections, validation par catalogue et régressions. Validation groupée restante.

**Extensions Mode 01 95/96/97 — 08/12/2026.** Les trois définitions réservées dans l'édition 2011 sont documentées dans les tables secondaires actuelles et correspondent aux paramètres réglementaires déjà exigés pour les millésimes 2022–2024. [13 CCR §1971.1](https://www.law.cornell.edu/regulations/california/13-CCR-1971.1), [Pelican](https://pelican.clutch.engineering/cars/saej1979/parameters), [liste TouchScan](https://www.obdsoftware.net/software/touchscan). 95 (9 octets) : quatre densités NH3 cible/modélisée des catalyseurs SCR A/B, /10000 g/L. 96 (6 octets) : débit du doseur hydrocarbure /1200 g/s, rapport cyclique /255 × 100 %, pression /10 kPa. 97 (5 octets) : débit massique NOx sortie moteur et échappement, /10000 g/s. Bits de support indépendants, masque limité aux champs documentés, valeurs brutes conservées. Pas de nouvelle opération mutatrice ni d'hypothèse de support. Sources secondaires pour les encodages, pas de certification d'une édition SAE. Tests trois moteurs, non exécutés.

## État des preuves logicielles J1979 au 06/12/2026

Checkpoint exact `02ed08bf415ef5c565614287a5464e7ddec580d8` :

- [Windows, Linux et rejeu croisé](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47681087155) : les trois jobs réussissent, notamment le rejeu indépendant sur Linux de cinq rapports produits par le sérialiseur Windows réel sur données synthétiques, avec PID 05/65, DTC, Mode 06 enrichi, Mode 09, VIN final, interruptions et découverte sans VIN déclaré.
- [Android](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47681092623), [firmware natif](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47681092566), [ESP32 premier flash](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47681092486) et [préflight](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47681092525) : réussis sur ce SHA.
- Rapprochement statique des catalogues Mode 06 sur ce SHA : 218 triplets GM rev4 identiques sur Kotlin/C#/C++ (clés et notes, absence de note représentée en interne par 0 en C++), 92 définitions de conversion standard et additions 2011 identiques, et les deux conversions GM conditionnelles 8F/FB identiques. Ce contrôle de parité du code ne constitue pas un rapprochement exhaustif à la norme ni une preuve d'applicabilité OEM.
- Le texte de console Android est complété pour conserver les clés GM candidates, notes et conversions conditionnelles explicitement séparées, avec applicabilité non vérifiée. Le nouveau lot doit être testé.

Ces preuves ne remplacent pas le gate final sur le futur SHA de livraison ni les recettes matérielles. Les lacunes normatives historiques identifiées et les critères de clôture restent à traiter ; ne pas publier 2.1.0 sur la seule foi de ces checkpoints.

## Périmètre de clôture J1979 pour v2.1.0 — décision du 06/12/2026

La révision J1979DA_202607 est exclue du gate de cette version. Tester les services et définitions documentés applicables aux générations de véhicules déjà en circulation et au parc cible, sans extrapoler les nouvelles éditions. Les références historiques à l'annexe de juillet 2026 comme préalable sont caduques. Les catalogues extensibles restent disponibles ; l'absence de cette édition ne doit pas bloquer la recette. Les contrôles de couverture logicielle, intégration et recettes restent exigés ; qualification physique distincte.

### Repli Mode 08 — décision du 08/12/2026

Le périmètre logiciel de la 2.1.0 autorise une disponibilité provisoire de TID 02/03 : lecture du masque, états et mesures déjà documentés, identification par ECU, libellé explicite et aucun dispatch. Les commandes de régénération et de réinitialisation sont différées jusqu'à obtention des spécifications applicables. Elles ne constituent plus à elles seules un blocage de la PR #117 ; cela ne dispense pas de la validation des garde-fous, du reste de J1979 ou du gate final.

Les modèles Kotlin/C#/C++ distinguent UNKNOWN (preuve manquante), UNSUPPORTED (bitmap négatif vérifié), SUPPORTED_VERIFIED (définition TID 01), PROVISIONAL_UNVERIFIED et SPEC_INCOMPLETE. NRC 11/12, 13/31, 22, 33 et 78 classés sur échange déjà corrélé uniquement, avec brut retenu ; aucune émission supplémentaire. Un NRC du bitmap ne peut être attribué à TID 02/03. La définition exacte du NRC 13/31 ne démontre pas à elle seule l'absence de paramètres OEM ; 33 ne prouve pas une séquence de déverrouillage particulière. Référence terminologique : [ISO 14229 — NRC](https://uds.readthedocs.io/en/v0.2.0/pages/knowledge_base/diagnostic_message.html).

Nouveaux rapports dérivés : tableau générique de statuts TID (brut, source lorsque disponible, NRC éventuel), sans modifier les PDU historiques ni les données Firebase. Les anciens rapports Linux sans ce tableau restent rejouables ; un tableau présent doit correspondre aux octets. Interface Android/Windows et aperçu Linux. Tests de classification et de compatibilité écrits ; pas de gate exécuté, pas de qualification physique ou de fusion revendiquée.

**Analyse passive des traces externes — 08/12/2026.** La vue d'analyse CAN Android (ASC/CSV) présente les échanges 08 02/03 déjà présents dans un fichier importé, après réassemblage ISO-TP. Elle exige une paire physique standard 11/29 bits, directions explicites, ordre temporel et une demande non concurrencée ; un nouveau TX ou broadcast invalide la demande ouverte. Le NRC 78 est observé sans renvoi ; les NRC terminaux sont classés par le modèle générique. Les réponses positives dont l'enveloppe correspond au TID restent des observations brutes, pas une preuve d'annonce par le bitmap, de réussite ni d'identification du véhicule. Les trames originales avec PCI restent dans le rapport d'analyse, les PDU assemblés sont affichés séparément. Un fichier ELM sans directions demeure non corrélé ; aucune commande de capture ou d'exécution n'est générée. Les routines UDS/GMLAN ne sont pas assimilées à un TID SAE. Les tests ASC synthétiques 11/29 bits, multitrames, refus, ambiguïtés et broadcast sont ajoutés ; aucune trace constructeur réelle n'est disponible ici.

Qualification future hors périmètre de livraison : conserver pour chaque cas le fichier original, VIN/millésime/motorisation, référence et calibration ECM, outil et version, protocole/adresses, procédure OEM autorisée, préconditions et observations indépendantes de fin/arrêt. Une trace ne permet pas à elle seule d'activer une commande sur d'autres ECU ni de contourner un contrôle constructeur. Les TID 02/03 restent non exécutables dans toutes les versions 2.1.0 ; aucun flag expérimental activable en release. Le rapprochement des captures constructeur reste un chantier distinct.

## SAE J1979 — nouvelle voie Linux C (27/11/2026)

La voie `connectors/host/linux-native` peut recevoir un plan Mode 02
explicitement confirmé, vérifier le défi CU/2 en HMAC-SHA256 avant l'envoi de
la preuve client, enregistrer les octets CF/1 sur le port CDC sélectionné,
et inspecter une capture interrompue ou complète indépendamment des données
déclarées dans les rapports. Un préfixe sans terminal reste incomplet, une
capture complète sans VIN final lié ou DTC stable n'est pas une recette réussie.

**Recettes à exécuter au gate final, pas lors des sous-lots :** captures
synthétiques C pour plan, PID, VIN, en-têtes, CRC, doublons, corruption,
fin tronquée, preuve HMAC valide et invalide, contrôle après interruption,
interdiction de réessai et frontières d'autorisation ; validation Android
Kotlin et Windows C# et des firmwares avec warnings fatals ; construction
Linux ARM et x64 ; contrôle du package .deb. Captures et JSON source sont
rejoués sur le même SHA. Les schémas JSON Linux C ont un suffixe
`linux-c-v1` tant que la projection commune Windows/Android n'est pas
complète. Un résultat logiciel réussi ne remplace pas la recette ECU réelle.

**État actualisé au 06/12/2026 :** ce paragraphe du 27/11 est historique.
La migration de langage zéro Python first-party a été validée sur V49,
SHA e081375bdd1e0d5719419f1dd3c349b66235fe05, campagnes 47392141271 et
47392141267. Les fonctions natives des autres modes sont intégrées (voir
matrice ci-dessus). La 2.1.0 exige encore le rapprochement fonctionnel des
définitions historiques et extensions GM applicables, la validation des
derniers lots et le gate final sur un SHA unique. La qualification
matérielle est distincte ; J1979DA_202607 exclue. Ne pas réouvrir un
chantier Python sur la seule foi d'un état ancien. L'APK 2.1.0 signé
n'est pas encore généré.

---

Les modèles ci-dessous sont des candidats, pas des confirmations de compatibilité sur un VIN. Vérifier ECU, marché, variante, câblage et interface. / Candidates only: verify actual ECU, market, variant, wiring and interface. Priorité Camaro puis parc disponible / Camaro first, then owner's fleet.
Statut logiciel distinct de la recette physique : **Terminé — à tester en réel** (software complete — physical test pending), puis **Terminé — validé en réel** sur le périmètre prouvé. DoIP : logiciel validé au SHA e3b5f2a5a0ef704da7a5d622ef8b11116f337d96 ; recette fonctionnelle dédiée à compléter ; aucun essai réel revendiqué. J1979 : en cours (migration de langage validée sur V49, fonctions natives des dix modes documentées, clôture fonctionnelle et gate 2.1.0 non attestés).
| Protocole | Candidats prioritaires / candidates | Interface et preuve / interface and evidence |
|---|---|---|
| SAE J1979 | Camaro 2012; Mach-E 2023 (réponse OBD déjà observée); 207 CC 2010; Corolla 2023; X1 F48 2020 | ELM/STN/J2534 compatible; PID, DTC, VIN, services applicables |
| SAE J1979-2 | Mach-E / Corolla à vérifier; aucun Camaro confirmé | CAN ou DoIP; identification réglementaire et DID/DTC |
| CAN classique | Camaro 2012; 207 CC; Mach-E; Corolla; X1 | CAN, débit et adresses observés; capture et lecture |
| CAN-FD | Mach-E candidate; Corolla à vérifier | interface FD; preuve trame FD et débit |
| ISO 15765-2 classique | Camaro 2012; 207 CC; Mach-E; Corolla; X1 | CAN ISO-TP; VIN multitrames et contrôle de flux |
| ISO 15765-2 FD | Mach-E candidate, Corolla à vérifier | FD et profil ISO-TP confirmé |
| ISO 14229 UDS | Camaro selon ECU; X1; Mach-E; Corolla | transport et ECU documentés; DID, DTC, NRC |
| ISO 13400 DoIP | Mach-E à vérifier; X1 F48 à vérifier (ENET ne prouve pas DoIP); aucune Camaro confirmée | Ethernet, IP/adresses documentées, découverte UDP et routage TCP/TLS, VIN, DTC |
| ISO 9141-2 | Ducati 848 2008 candidate K-Line, dialecte à vérifier; anciens véhicules | KKL/ELM compatible et câble moto documenté |
| ISO 14230 KWP2000 | Ducati 848 2008 candidate; 207 CC selon ECU | K-Line documentée; ne pas confondre KWP sur CAN et K-Line |
| SAE J1850 VPW | Camaro Gen4 1996–2002 candidate (hors parc) | interface VPW; identification OBD |
| SAE J1850 PWM | Ford ancien (hors parc) | interface PWM; identification OBD |
| SAE J2411 SW-CAN / GM GMLAN | Camaro 2012 selon réseau/ECU | interface SW-CAN et broche documentée; preuve séparée par protocole |
| GM Class 2 | Camaro Gen4 candidate (hors parc) | matériel GM VPW compatible; identité |
| GM ALDL | Camaro Gen3/ancienne Gen4 selon ECU (hors parc) | interface ALDL selon débit et brochage |
| ISO 17987 LIN | Camaro 2012 ou autres selon sous-réseau, accès direct non garanti | banc LIN ou réseau documenté; capture passive |
| SAE J1939-21 / -22 / -81 | poids lourd ou banc (hors parc), aucun confirmé | J1939 classique/FD selon variante, PGN, adresse et transport |
| SAE J1708 / J1587 | poids lourd ancien ou banc (hors parc) | matériel J1708, trames MID/PID et checksum |
| KWP1281 / TP2.0 | VAG ancien (hors parc) | K-Line / CAN selon protocole, interface documentée |
| SAE J2534-1 / -2 | Camaro 2012 puis véhicules compatibles | pont Windows et DLL fabricant; preuve séparée par variante |
| SAE RP1210 | poids lourd ou banc (hors parc) | DLL RP1210 compatible |
| ISO 22900-2 D-PDU API | Camaro ou autres selon VCI et module logiciel OEM disponible | VCI et D-PDU API fournisseur, identification et diagnostic |
## Export / evidence
Un JSON par campagne et protocole, jamais un faux PASS. Champs : identifiant stable du protocole et variante, version, horodatage, véhicule choisi, VIN observé, ECU/adresse, transport, connecteur, résultats de chaque étape, données brutes, erreurs, contexte réel/simulé. Les VIN et traces réels restent privés. Tests read-only par défaut ; essais mutateurs distincts et explicitement autorisés. Les véhicules hors parc ne sont pas des achats prescrits.

### Android — DoIP
Tests fonctionnels > ISO 13400 : connecter le réseau Ethernet de diagnostic isolé, confirmer le VIN exact et renseigner IP + adresses logiques documentées, TLS selon passerelle. Exécuter puis exporter le JSON individuel. UDP identification, status/power, VIN ECU, DTC count/read ; écriture reste non testée. Ne pas choisir d'adresses au hasard. / Use documented addresses and the isolated vehicle network. No write, no automatic TLS fallback.

### Android — J1979 legacy / anciens réseaux
Sur un véhicule dont le réseau réglementaire J1850 VPW/PWM, ISO 9141-2 ou ISO 14230-4 est confirmé, lancer la recette J1979 avec un adaptateur compatible. Le scan sélectionne le Mode 05 et le format Mode 06 legacy seulement après lecture du numéro de protocole ELM. Les requêtes de tests dépendent des bitmaps effectivement annoncés ; un véhicule sans bitmap optionnel reste non testé pour ce périmètre. Les réponses Mode 05 sont visibles dans le scan et dans le JSON autonome ; les résultats Mode 06 conservent TID, CID, type de limite, valeur/limite encodées et échanges bruts. Aucun résultat de monitorisation ou attribution ECU ne doit être déduit du seul succès de lecture. Aucun Mode 04/08 envoyé par ce scan.
Les Camaro 2012 et véhicules récents sur CAN ne sont pas des candidats pour le Mode 05. Candidat alternatif : Camaro Gen4 équipée du diagnostic réglementaire J1850 VPW, à confirmer selon millésime/marché. Ducati 848 et autres véhicules du parc : le simple usage de K-Line ne démontre pas le support de J1979.
On a confirmed legacy emissions link, run the independent J1979 recipe with a compatible interface. Only advertised oxygen sensors/test IDs are read; optional bitmap absence leaves coverage untested. The report retains encoded records, not ECU attribution or monitor completion. No automatic Mode 04/08.
Reference: ISO 15031-5:2006, sections 6.5 and 6.6 (https://studylib.net/doc/25827573/iso-15031-5-2006).

### Mode 06 physique — interopérabilité Android / Windows / Linux

Le chemin Mode 06 CAN est lié à **un seul ECU sélectionné**, son CAN ID
physique, le débit effectivement vérifié et la preuve d'annonce des MID.
Il existe désormais sur les trois produits :

- **Android Kotlin / ELM327** : après une campagne réseau complète avec
  protocole négocié et VIN stable, saisir les deux caractères hexadécimaux
  d'un MID figurant dans les observations du calculateur, puis exporter sa
  preuve. Un MID non annoncé, un doublon, une réponse incomplète ou un
  calculateur non qualifié par la campagne interdit la création du fichier.
  Les pages de continuation ne sont jamais envoyées une deuxième fois comme
  demandes de données ordinaires.
- **Windows C# / J2534** :
  `--j1979-mode06-read --adapter-index 0 --tx-id 7E0 --rx-id 7E8 --baud 500000 --timeout-ms 10000 --mid 21 --confirm-physical-channel yes --output-json NOUVEAU.json`.
  La même fonction et la vérification indépendante sont accessibles dans
  l'interface des recettes privées.
- **Linux C++20 / SocketCAN** :
  `camarodiag-native --j1979-mode06-read --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --mid 21 --output-json NOUVEAU.json --confirm-physical-channel`.
  L'opérateur local doit confirmer, le noyau doit attester le débit déclaré
  et les réponses ISO-TP sont bornées ; aucun repli automatique n'est permis.

Les vérificateurs Windows et Linux disposent de
`--verify-j1979-mode06-report SOURCE.json NOUVELLE_REVUE.json`.
L'application Android vérifie et exporte également une revue hors ligne.
La revue ne contacte aucun véhicule ; elle rejoue chaque page de support
et chaque résultat de moniteur à partir des octets applicatifs bruts,
exige les IDs physiques cohérents et calcule le SHA-256 exact de la source.
Trois marqueurs d'acquisition sont distingués :
`J2534_PHYSICAL_CAN_LINK`, `SOCKETCAN_PHYSICAL_LINK` et
`ELM327_PHYSICAL_CAN_LINK`. Aucun de ces marqueurs n'authentifie le
véhicule ou le calculateur ; les comparaisons numériques de moniteurs ne
valident pas l'achèvement réglementaire d'un contrôle.

Mode 06 physical CAN — cross-host contract: one explicitly selected ECU
and advertised MID only, no actuator/mutation or automatic fallback.
Windows J2534, Linux SocketCAN and Android ELM327 retain exact application
TX/RX and the complete ECU-local MID bitmap transcript in a compatible JSON
schema. Their independent offline replay computes the original SHA-256, not
hardware or regulatory qualification. Automated regressions are written,
**not run** until the single SAE J1979 closure gate.

### Windows — Mode 06 MID physique avec preuve indépendante

Dans le pont J2534 Windows, la commande de lecture seule
`--j1979-mode06-read --adapter-index 0 --tx-id 7E0 --rx-id 7E8 --baud 500000 --timeout-ms 10000 --mid 21 --confirm-physical-channel yes --output-json NOUVEAU.json`
découvre d'abord les pages de moniteurs 06 00 / 06 20 / … sur **le même ECU physique**,
avec des réponses en attente bornées et une seule échéance cumulative. Elle refuse
un MID non annoncé, une autre réponse ECU, un changement de contexte, un dépassement
de budget et toute option de mutation. Une fois l'inventaire prouvé, elle lit un
seul MID et conserve la réponse ISO-TP réassemblée, les valeurs encodées et les
échelles historiques connues, **sans prétendre que le moniteur est réussi**.

`--verify-j1979-mode06-report SOURCE.json NOUVELLE_REVUE.json` vérifie séparément,
sans ouvrir de pilote, les échanges d'inventaire, la corrélation MID/ECU, les
champs dérivés et l'empreinte SHA-256 de la preuve d'origine. Les tests synthétiques
sont écrits pour le gate unique de clôture SAE J1979, non exécuté ici.
La recette sur voiture reste distincte de la qualification logicielle.

### Windows — SAE J1979 sur ISO 15765-4 CAN
Dans les tests fonctionnels privés, authentifiez-vous, sélectionnez votre pilote J2534, le profil CAN et les adresses physiques documentées, puis confirmez le profil du calculateur. Arrêtez le pont et la console avant de lancer **SAE J1979 CAN**. Le test vise un seul calculateur à la fois, sans GMLAN implicite ni diffusion fonctionnelle. Candidats prioritaires : Camaro 2012, Peugeot 207 CC 2010, Ford Mustang Mach-E 2023, Toyota Corolla 2023 et BMW X1 F48 2020, sous réserve de compatibilité du profil et de l'interface. VIN et DTC lus en priorité, puis PID, trame figée si DTC déclencheur, moniteurs 06, inventaires 08 et 09 et types 09 annoncés. Export JSON autonome : version, pilote, CAN IDs, profil, durée, VIN réellement reçu, requête/réponse et résultat par étape. Un NRC ou un silence ne signifie jamais zéro défaut ; un résultat positif ne prouve pas la réussite d'un moniteur embarqué. La campagne a une limite de temps ; les Modes 04, 05 legacy et l'actionnement 08 ne sont pas exécutés.
In private functional tests, authenticate, select a documented J2534 physical ISO 15765-4 CAN profile, confirm the ECU and stop bridge/console. Run **SAE J1979 CAN**, then export its independent JSON. The candidate vehicles above are not confirmed compatible with every ECU or interface. Only read requests are emitted; no broadcast, mutation or simulated fallback.

### Connectors — hôte Linux ISO-TP CAN (J1979)
Recette indépendante depuis l'hôte Python avec adaptateur SocketCAN compatible, explicitement configuré et sélectionné. Voir `connectors/README.md` pour la commande. Utiliser d'abord Camaro 2012, puis les autres voitures du parc dont le profil réglementaire et la paire physique sont confirmés. Export JSON individuel. Lecture seule, avec Mode 08 inventaire uniquement ; les opérations 04/08 mutatrices et le Mode 05 legacy sont non exécutés. Le firmware de découverte ne constitue pas un adaptateur CAN validé. La confirmation opérateur n'est pas une preuve indépendante de véhicule réel.
Independent Linux host ISO-TP CAN recipe and JSON export; use a verified compatible external CAN interface and physical ECU profile. No broadcast, writes or claims of physical verification. Firmware USB discovery capability unchanged.

### Windows — recette séparée Mode 08 EVAP (TID 01)
Sur un ECM CAN ISO 15765-4 compatible, sélectionner le profil physique principal, saisir le VIN documenté et confirmer le profil. Le bouton Mode 08 — EVAP est indépendant du scan en lecture seule. Respecter la procédure constructeur, véhicule immobilisé, moteur arrêté et conditions de sécurité réunies. Deux confirmations distinctes (OK puis Oui) ; contrôle du VIN réellement lu, du bitmap TID et des PID vitesse/régime à zéro immédiatement avant une seule demande. Le calculateur peut refuser les conditions de test. Le rapport JSON séparé distingue NOT_TESTED, ACKNOWLEDGED, REFUSED et UNCERTAIN ; aucun acquittement ne prouve la fin du test ni son résultat. Pas de retry automatique. Les autres TID nécessitent des définitions et parcours distincts ; aucune commande générique n'est autorisée. Priorité Camaro 2012 si l'ECM annonce TID 01, puis autres véhicules thermiques compatibles du parc ; ne pas présumer la compatibilité d'un véhicule électrique.
Reference: ISO 15031-5:2006 §7.8.4.2, https://studylib.net/doc/25827573/iso-15031-5-2006. The independent local Windows EVAP recipe requires a documented physical ECM/VIN, two confirmations, advertised test and actual zero speed/RPM. It never runs automatically and does not establish monitor completion.

### Android ELM/STN et Linux — Mode 08 EVAP indépendant

Android : tests fonctionnels privés, SAE J1979, profil de véhicule contenant le VIN exact, interface ELM/STN compatible avec le protocole CAN effectivement négocié. Confirmer le calculateur principal, sélectionner la recette Mode 08 — EVAP, acquitter l'avertissement puis confirmer séparément. Le transport réserve la session et configure une paire CAN physique primaire ; la lecture du VIN réel, du bitmap de contrôle, de la vitesse et du régime doit être cohérente. La session restaure le format ELM habituel en fin de parcours. Export JSON distinct, acquittement et fin du moniteur séparés. Pas de repli J2534 réseau ; utiliser la recette Windows locale avec J2534.

Linux : recette native `camarodiag-native j1979-evap` (alias installé `camarodiagconnectors-j1979-evap`), sur adaptateur SocketCAN externe configuré, ECM physique principal et VIN explicites. Double confirmation interactive et export JSON exclusif. Réf. ISO 15031-5:2006 §7.8.4.2, tables 177–178 (CAN). Respecter la procédure constructeur, les conditions de sécurité et l'arrêt moteur ; ne pas relancer automatiquement après un état incertain. Priorité Camaro 2012 puis Peugeot 207 CC, Corolla et BMW X1 thermiques compatibles, seulement si TID 01 annoncé et procédure applicable.

Android and Linux have independent CAN EVAP recipes with positive live preconditions, physical ECU routing and separate JSON. The Android network J2534 path is not supported for this action. Acknowledgment never establishes monitor completion. Legacy variants and further supported control definitions are not implemented here.

### Mode 04 — campagne indépendante Android, Windows et hôte Linux

Exporter le scan OBD complet initial avant toute demande d'effacement. Le Mode 04 peut effacer des défauts antipollution, trames figées et états de préparation. Ne pas l'utiliser pour masquer un défaut non résolu. Priorité Camaro 2012, autres véhicules thermiques CAN du parc selon leur documentation et leur compatibilité. Respecter la procédure constructeur avec moteur arrêté et véhicule immobilisé.

Android : tests privés SAE J1979, confirmer le profil/VIN et sélectionner Mode 04 (ELM/STN CAN physique seulement). Windows : tests privés, ECM physique principal sélectionné, VIN explicite et bouton Mode 04 dédié. Linux : `camarodiag-native j1979-clear` (alias installé `camarodiagconnectors-j1979-clear`), adaptateur SocketCAN externe déjà configuré. Dans chaque cas deux confirmations distinctes, VIN lu comparé, baseline confirmée Mode 03 et lectures positives vitesse/régime à zéro. Une seule demande autorisée, aucune diffusion ni retry. Rapports JSON individuels avec phases BEFORE/AFTER, lectures 03/07/0A, PID 01 (MIL/readiness), réponses brutes, ACK et statut. Un silence, NRC ou trame malformée ne signifie jamais zéro défaut. Les défauts permanents sont observés et non présumés effacés. Un ACK avec relecture partielle ou défauts persistants n'est pas une validation de leur disparition. Le parcours Android vers pont J2534 réseau reste celui du diagnostic ordinaire ; utiliser Windows local pour la campagne indépendante J2534. Variantes legacy non qualifiées dans cette recette.

Independent physical CAN Mode 04 campaign for Android ELM/STN, local Windows J2534 and Linux SocketCAN host. Save the complete original scan, follow manufacturer procedure and use separate confirmations. Baseline and readback evidence never infer zero from missing replies. No automatic retry or generic write access.

### SAE J1979 legacy — cinq recettes distinctes

Android : choisir SAE J1979 — J1850 PWM / J1850 VPW / ISO 9141-2 / KWP slow init / KWP fast init dans les tests privés, avec un ELM/STN compatible et déjà connecté sur cette variante. Le scan vérifie ATDPN et une réponse initiale PID 00, refuse la variante différente sans repli, et produit le JSON propre à cette variante. Les records non-CAN des DTC, Mode 05/06/08 et Mode 09 sont traités séparément du CAN. Le VIN anonyme éventuel est conservé en candidat et non en identité de calculateur ; CALID/CVN et autres fragments restent bruts lorsque l'attribution n'est pas possible.

Windows/Linux : utiliser la recette ELM série native `CamaroDiag.J2534Bridge.exe --j1979-legacy` ou `camarodiag-native --j1979-legacy` (alias Linux `camarodiagconnectors-j1979-legacy`), décrite dans `connectors/README.md`. Le transport ELM reste distinct du transport J2534 legacy natif. Les campagnes sont indépendantes de l'OBD CAN et des protocoles génériques J1850/ISO9141/KWP, qui ne sont pas clôturés.

| Variante | Candidat prioritaire / alternatif à confirmer |
|---|---|
| VPW | Camaro Gen4, p. ex. Z28 1998 ; pas Camaro 2012 |
| PWM | Mustang thermique ancienne, p. ex. années 1996–2004 ; pas Mach-E 2023 |
| ISO 9141-2 | Toyota/Honda essence début années 2000, variante documentée |
| KWP slow init | Ancienne voiture européenne essence avec OBD ISO 14230-4 slow init confirmé |
| KWP fast init | Ancienne voiture européenne essence avec OBD ISO 14230-4 fast init confirmé |

La Ducati 848 2008 peut être candidate à l'étude K-Line constructeur mais ne prouve pas SAE J1979 ; Peugeot 207 CC 2010 et les voitures récentes du parc ne sont pas des candidats legacy présumés. Utiliser un banc si aucun véhicule compatible n'est disponible. Références : ISO 15031-5:2006 §6.3/6.5/6.6/6.8/6.9, https://studylib.net/doc/25827573/iso-15031-5-2006 ; historique indicatif des véhicules https://www.obdtester.com/obd2_protocols et https://www.blafusel.de/obd/obd2_scanned.php?order=usb . Vérifier année, marché, moteur, adaptateur et vraie réponse, sans déduire le protocole de la seule prise DLC.

Separate legacy read recipes on Android and serial ELM host, with variant-specific JSON and raw anonymous records. Mutating legacy recipes and native J2534 legacy integration remain open. Firmware passive application classifier is not a vehicle transport.

### SAE J1979 legacy — J2534 natif Windows

Le pont Windows dispose maintenant d'une recette locale distincte pour les cinq variantes legacy. Dans l'onglet des tests privés, arrêter le pont et fermer la console, sélectionner l'interface J2534 puis le bouton J1979 legacy. Choisir le protocole documenté. Si la source de réponse ECU est inconnue, utiliser Découvrir les sources (PID 00 uniquement), puis sélectionner explicitement la source observée appropriée lors d'une nouvelle recette. Une source numérique n'identifie pas à elle seule un calculateur constructeur.

En CLI, exemples illustratifs (remplacer index, variante et source par les valeurs vérifiées) :
```powershell
CamaroDiag.J2534Bridge.exe --j1979-legacy --adapter-index 0 --variant 2 --source discover --confirm-legacy-profile --output vpw-sources.json
CamaroDiag.J2534Bridge.exe --j1979-legacy --adapter-index 0 --variant 2 --source 10 --confirm-legacy-profile --output vpw-ecu10.json
```
Variantes 1 PWM, 2 VPW, 3 ISO 9141-2, 4 KWP slow init, 5 KWP fast init. Budget 180 s, option `--budget-seconds` 1–600. Le pilote doit accepter la configuration, le filtre, l'initialisation applicable et CLEAR_RX_BUFFER. Les entêtes sont ceux des requêtes fonctionnelles antipollution, pas un adressage physique de transmission. La sélection de source est un filtre de réponse. PWM : adresse testeur F1 et table fonctionnelle de réponse configurées ; IFR J2534 04.04 séparés des données applicatives. Les autres trames suivent le contrat habituel où le pilote gère CRC/checksum.

La recette conserve les octets TX/RX, source, horodatage pilote, NRC, statut et VIN reconstitué sur cette seule source si les cinq fragments et le compteur concordent. Elle lit 01/02/03/05/06/07/08 inventaire/09/0A si disponibles ; CALID/CVN legacy et DTC décodés quand leur format est vérifié. Une donnée brute de PID à largeur inconnue n'est pas une mesure décodée. Une recette terminée ne signifie pas que tous les services ont répondu. Les exports sont distincts (découverte / source sélectionnée), sans écrasement. Ne pas présenter un silence comme zéro DTC.

Aucun Mode 04 ni actionnement 08 dans cette campagne. La transmission normative legacy fonctionnelle peut affecter plusieurs ECU : les futures recettes mutatrices doivent traiter la portée véhicule entière avec consentements distincts ; ne pas réutiliser la sélection de réponse comme preuve d'adressage physique. Le transport J2534 générique existant reste distinct. Réf. ISO 15031-5:2006 tableau 13 et §6 (https://studylib.net/doc/25827573/iso-15031-5-2006), SAE J2534-1 04.04 §8.5 (https://netcult.ch/elmue/HUD%20ECU%20Hacker/J2534%20PassThrough.pdf). EVAP : l'annexe F définit TID 01 comme préparation des conditions du contrôle de fuite, pas la réalisation du contrôle ; messages de confirmation CAN corrigés en conséquence.

Native Windows J2534 legacy: independent read-only campaign and bounded source discovery on a documented protocol, with source-specific JSON, driver-managed framing and separate PWM IFR evidence. No automatic ECU selection, write, or claim of whole-vehicle coverage. The ELM serial host remains available on Windows/Linux. Hardware/driver validation is separate.

### J1979 — état des recettes legacy mutatrices et du noyau embarqué

Les parcours legacy Windows J2534 local et hôte ELM série comportent désormais une implémentation séparée Mode 04 / préparation EVAP TID 01, avec portée fonctionnelle véhicule, sources documentées, VIN, immobilité, double confirmation et rapport initial exclusif avant émission. Le filtre RX ne limite jamais la portée de la requête. Les calculateurs silencieux peuvent être affectés. Ces parcours ne sont pas validés logiciellement ou physiquement. Les commandes legacy Android restent à compléter ; aucun repli implicite vers CAN ou pont réseau.

Connectors : campagne CAN embarquée de lecture sur une liaison qualifiée, avec flux de preuves et états positifs/négatifs/RAW/délai/défaut. Fin de parcours distincte de la complétude des inventaires. L'adaptateur ESP32-S3 TWAI ne possède pas encore de profil électrique qualifié ni de point d'entrée USB véhicule actif. La recette physique et son export hôte ne sont donc pas disponibles via le firmware de découverte. Priorité Camaro 2012 sur banc qualifié, puis véhicules CAN compatibles du parc.

### J1979 embarqué — export de preuve hors ligne

Le flux CJ/1 contient les étapes de lecture de la campagne embarquée et son résumé. Le convertisseur natif `export-j1979-capture` (Linux C++20 ou Windows C#, alias `--j1979-capture`) produit un JSON individuel avec identifiants CAN, durée, réponses, VIN si valide, états RAW/PASSED/NEGATIVE/TIMEOUT/FAILED, inventaires et erreurs. L'intégrité du format ne certifie pas le matériel. Le gestionnaire NativeUsb protège l'exclusivité, l'autorisation et l'arrêt du canal, mais la recette USB physique reste indisponible jusqu'à l'intégration du propriétaire matériel qualifié et du point d'entrée authentifié. Le parcours de découverte public ne change pas.

### Android — SAE J1979 legacy, opérations distinctes

Dans les tests privés Android, choisir la variante legacy effectivement connectée (J1850 PWM/VPW, ISO 9141-2, KWP slow/fast). La recette exige des réponses ELM/STN avec en-têtes et contrôle CRC/checksum ; une liaison sans attribution ne suffit pas. Renseigner la source moteur et les sources antipollution documentées, confirmer le profil/VIN et utiliser le bouton séparé Mode 04 ou préparation EVAP. Les demandes legacy sont fonctionnelles véhicule : la liste des sources de réponse ne limite pas les calculateurs potentiellement affectés. Exporter le scan complet initial et suivre la procédure constructeur, moteur arrêté, véhicule immobilisé. OK puis Oui sont requis ; aucune relance automatique.

La session exclusive vérifie un PID00 positif par source déclarée, ATDPN fixé (pas de mode auto), VIN fragmenté attribué, vitesse/régime et support applicable. Elle sauvegarde un rapport initial dans le stockage privé Android (fichier exclusif synchronisé avant émission), recontrôle les conditions et autorise une seule demande. L'export fonctionnel distinct contient la baseline disponible, les ACK par source, les DTC 03/07/0A avant/après, réponses brutes et verdicts ; absence de réponse = null, pas zéro. Un rapport interrompu peut ne contenir que la baseline. Le TID 01 ne réalise pas le test de fuite. La restauration de configuration ELM est obligatoire ; si elle échoue, déconnexion. Ces parcours ne sont pas encore validés logiciellement ou physiquement. Les candidats véhicules restent ceux des cinq variantes décrites précédemment.

Android legacy : après le test de lecture de la variante réellement négociée, la découverte PID00 à en-têtes vérifiés liste les sources observées et leur bitmap. L'export `legacySourceDiscovery` distingue succès, refus et contradictions, conserve les réponses brutes, et n'établit ni identité OEM ni couverture exhaustive. Utiliser cette liste comme information de préparation, jamais comme sélection automatique de moteur pour une opération fonctionnelle véhicule.

### Connectors — recette USB native CU/1 (développement, pas encore déployée)
Sur firmware et carte qualifiés uniquement, avec clé hôte provisionnée localement, profil physique documenté et véhicule immobilisé. Candidats Camaro 2012 en priorité, puis parc compatible CAN J1979. Commande Linux `camarodiag-native record-j1979-capture --port /dev/ttyACM0 --key-file <cle> --tx <id> --rx <id> --vehicle <vehicule> --ecu <ecu> --connector <profil> --capture <nouveau.cj> --output <nouveau.json>` ; ajouter `--extended` pour un profil 29 bits. Pas de commande mutatrice, pas de repli sur découverte. Le rapport distingue authentification du boîtier, intégrité du flux CJ/1, profil observé et preuve physique non établie. Ne pas utiliser sur le firmware de découverte. / Qualified hardware and provisioned host credential required; preserve raw and independent JSON, no write or simulated fallback.


### USB natif — interprétation des compteurs par mode / native USB service observations
`service_observations` contient les compteurs `attempted`, `passed`, `raw`, `negative`, `timeout`, `failed` pour les modes 01, 02, 03, 06, 07, 08, 09 et 0A. Ils décrivent les étapes enregistrées (y compris le préfixe d'une capture incomplète), non une validation exhaustive du mode ; consulter les flags d'intégrité et la raison d'arrêt. `passed` indique une réponse de forme positive vérifiée, jamais le succès d'un moniteur ni une preuve de véhicule physique. Le Mode 08 reste uniquement un inventaire dans cette campagne. / Counts describe recorded requests, not service coverage or monitor outcomes. Consult integrity, cancellation and stop reason; an absent response is not zero faults.


### Comparaison VIN USB / USB VIN comparison
Les CLI Windows et Python acceptent `--vin` suivi d'un VIN attendu (17 caractères). Les rapports distinguent `declared_vin`, `observed_vin` et `vin_match` (`MATCH`, `MISMATCH`, `UNVERIFIED`, `NOT_REQUESTED`). Une comparaison demandée non confirmée produit un code de sortie non nul ; les traces sont conservées. La comparaison hors ligne n'authentifie pas le boîtier ou la voiture. / Optional expected VIN comparison is separate from campaign integrity and physical provenance.

### Linux — J1979 CAN discovery and selected responder set

La recette native `camarodiag-native --j1979-network` (remplaçant le CLI Python) ajoute une découverte PID 00 sur une seule famille 11/29 bits documentée, puis des campagnes ISO-TP physiques distinctes pour les seules sources sélectionnées. Le rapport conserve toutes les réponses éligibles, contradictoires, négatives, les adresses, budgets et preuves individuelles. Aucun essai physique n'est revendiqué ; voir les commandes dans connectors/README.md. / One bounded functional PID00 discovery, then explicitly selected separate physical scans. No fallback, mutation or coverage claim.

### Windows — CAN network / réseau multicalculateurs

Tests privés : sélectionner l'interface J2534, arrêter le pont et la console, ouvrir Réseau CAN J1979. Découverte seule sur profil 33–36 documenté, puis nouvelle campagne avec les identifiants de réponse documentés (séparés par virgules). CLI `--j1979-network` : voir `--help`. Un VIN facultatif impose une correspondance par ECU. Aucun Mode 04/08, aucun balayage physique implicite. / One functional PID00 discovery, explicit selected physical channels, individual evidence and no whole-vehicle claim.

### J1979 — enregistrement physique des mesures / physical live recording

Linux SocketCAN `camarodiag-native record-live`, Windows J2534 `--j1979-live` ou bouton Enregistrement J1979 dans les tests privés. Canal physique et VIN attendus explicites, PID numériques sélectionnés et annoncés, limite de cycles/temps, contrôle VIN initial et final et périodique pour les campagnes longues. Export JSON/CSV : aucune mesure inventée à la suite d'un silence. Les lectures d'un cycle ne sont pas simultanées. Aucune mutation, aucun essai physique revendiqué.

### J1979 legacy — enregistrement continu / legacy live

CLI hôte ELM `camarodiag-native record-legacy-live` : cinq variantes fixes, sélection de la source de réponse, contrôle du VIN fragmenté et du protocole, acquisition des seuls PID numériques annoncés, rapport et CSV exclusifs. La source filtre la réponse, non la portée de transmission. Traces originales et représentation applicative normalisée distinctes. Aucun Mode 04/08. Les essais matériels sont à réaliser séparément.

Windows J2534 local : bouton Enregistrement J1979, sélectionner CAN classique physique ou une des cinq variantes legacy. La CLI `--j1979-legacy-live` utilise `--variant`, `--source`, `--confirm-legacy-profile` et `--confirm-functional-scope` au lieu du canal CAN. Même moteur de cycles, rapport des trames gérées par le pilote et VIN fragmenté ; source filtrée, transmission fonctionnelle. / Same live recorder with explicit legacy variant and source, no physical-address claim.

Android : sélectionner la variante SAE J1979 legacy effectivement connectée dans les tests privés, ouvrir Enregistrement J1979 et renseigner source de réponse, PID numériques, VIN du véhicule sélectionné et durée. Le rapport conserve les en-têtes/checksums et fragments VIN d'origine. Réutilise le moteur de mesure, pas les en-têtes ISO-TP CAN. Export JSON/CSV. / Select the negotiated legacy variant and documented response source; no physical-address claim or mutation.


### J1979 — relecture indépendante des preuves USB CJ/1 / independent USB evidence replay

Conserver le fichier binaire CJ/1 et le JSON individuel exporté par Android, Windows ou l'hôte Python. Sur un ordinateur hors véhicule :

```sh
camarodiag-native verify-j1979-capture \
  --capture capture.cj --report campaign.json --vin 1G1FA1RXXR0123456 \
  --output inspection.json
```

Remplacer le VIN d'exemple par celui du véhicule documenté ; l'option est facultative. Le vérificateur relit deux fois les fichiers bornés et recalcule les étapes, profils, inventaires, défauts, mesures, données figées, moniteurs, identifiants et résumé à partir des octets CJ/1. Le rapport conserve les deux SHA-256 et les différences. Une campagne interrompue ou un rapport négatif ne devient pas positif ; le code de sortie 2 signale une vérification non concluante ou négative. Le VIN indépendant ne prouve pas l'origine physique. Aucune communication véhicule ni authentification de la capture non signée ; ne pas transmettre publiquement les VIN et traces.

Keep the original CJ/1 binary and individual host JSON. Run the same offline command, optionally with an independently documented VIN. It checks the profile, every recorded row and derived observation, service counters and summary. A partial/cancelled run cannot pass. The output is exclusive, contains hashes and mismatches, and does not authenticate the hardware, capture or vehicle.

### C6 — historique des sauvegardes originales / original-sector snapshot history

Conserver chaque instantané dans un répertoire distinct, avec le journal, son dossier `.blocks` et les métadonnées Windows `.meta.json` le cas échéant. Ne pas reconstruire ni modifier les journaux pour créer un historique. Fournir entre deux et huit instantanés dans l'ordre explicite du plus ancien au plus récent :

```sh
camarodiag-native verify-recovery-history --platform windows \
  --journal old/journal.jsonl --journal new/journal.jsonl \
  --vin 1G1FA1RXXR0123456 --output history.json
```

Android : utiliser `--platform android --family E39 --controller ECM --firmware OS-A --vin VIN_DOCUMENTE` avec les journaux TSV correspondants ; remplacer toutes les valeurs d'exemple par les identifiants exacts du manifeste. Windows accepte aussi `--osid` pour comparer un OSID connu. Chaque jeu est réinspecté intégralement ; le journal doit s'étendre strictement octet pour octet, la cible et les enveloppes originales doivent rester identiques. Les duplications, retours arrière et bifurcations sont rejetés. Le dernier état enregistré n'est pas l'état actuel du calculateur. Le rapport n'autorise ni restauration ni écriture, même lorsqu'il établit une continuité locale. Le code de sortie 2 signale un historique non vérifié.

Keep snapshots in separate folders with their original sector envelopes and Windows metadata if applicable. Select two to eight in explicit oldest-to-newest order. Every bundle is independently rechecked; strict journal extension and unchanged target/original envelopes are required. Duplicate, reverted or forked inputs are rejected. The latest recorded disposition is not the current ECU state; no hardware or restore authorization is inferred. The commands above have written regression cases; execution is deferred to the respective protocol/ chantier closure.

### SAE J1979 — Mode 06 engineering values / valeurs physiques

FR : Les résultats CAN Mode 06 sur Android, le pont Windows et le scan Linux conservent les mots bruts et décodent 16 identifiants UASID documentés dans ISO 15031-5:2006, annexe E. Les valeurs signées sont interprétées en complément à deux. Une unité inconnue reste brute. Les limites inversées sont signalées dans la vue structurée ; aucune comparaison numérique ne constitue un verdict du moniteur ni une preuve de conformité antipollution. Les anciennes preuves CJ/1 restent inchangées. Les échelles ne s'appliquent pas aux modes legacy 05/06.

EN: Android, the Windows bridge and Linux scan retain raw CAN Mode 06 words and decode 16 documented UASIDs from ISO 15031-5:2006 Annex E. Signed words use two's complement. Unknown units stay raw. Structured views distinguish inverted limits; numerical comparisons never establish a monitor verdict or emissions compliance. Historical CJ/1 evidence is unchanged. These scales do not apply to legacy Mode 05/06.

Scope: historical subset, not the complete SAE J1979DA catalogue. Regression tests written; execution remains pending the protocol closure gate. Reference: ISO 15031-5:2006 Annex E.

### J1979 — Mode 09 étendu / Extended vehicle information

Périmètre logiciel : InfoTypes 08 (essence) et 0B (diesel), compteurs IUPR non signés, rapports numériques avec dénominateur non nul, identification moteur 0D, homologation 0F, nom ECU legacy 0A. Sur legacy, le compteur 07 est partagé par 08 et 0B ; 0C et 0E annoncent respectivement 0D et 0F. Vérifier les fragments numérotés, leur longueur, la source sélectionnée et les longueurs CAN exactes. Référence de définition : SAE J1979DA, octobre 2011, G8–G15 ; profils et variantes plus récents à confirmer. Ne pas déduire de verdict réglementaire des rapports numériques.

Android : diagnostic OBD CAN, campagnes multi-ECU, recettes legacy et projection de capture native. Windows : console/scan J2534, recettes legacy et USB natif. Linux/Python : scans CAN/legacy, décodage CJ/1 et inspection indépendante. Le champ dérivé `extended_vehicle_info` est facultatif pour les anciens rapports CJ/1 ; si présent, l'inspection hôte le compare aux octets originaux. Une réponse historiquement RAW reste RAW. Les anciennes captures ne sont pas réécrites.

Acceptance: use a confirmed responding ECU, read its Mode 09 inventory and request only advertised InfoTypes; distinguish spark and compression-ignition counter layouts, unavailable ratios, missing fragments and invalid padding. Check CAN/legacy reports against actual bytes and compare Android/Windows/Linux views. Reject forged decoded values in offline inspection. Tests added, not executed yet. No claim of physical legacy support in the connector firmware or regulatory compliance. SAE J1979 remains in progress.

### J1979 — Mode 01 multicanal / Multi-signal measurements

49 définitions explicites (144 champs possibles) : 14–1B, 24–2B, 34–3B, 64, 66–6A, 6C–6E, 70–7C, 7F, 98–99. Exiger une longueur exacte, respecter les masques de présence, conserver les octets d'origine, omettre les valeurs indisponibles (notamment le trim O2 FF), ne pas inventer le banc à partir d'un ordinal O2. Les champs signés et les durées 32 bits sont décodés sans troncature. Référence publique de travail : https://www.dashlogic.com/docs/technical/obdii_pids ; sous-ensemble historique, pas une certification du catalogue SAE J1979DA intégral.

Integration: Android diagnostic, network/legacy/native projection and live recorder; Windows J2534 scan/console, legacy and native reports, live recorder; Linux/Python scan, network/legacy, live recorder, and offline evidence inspection. Legacy live selection limits multi-signal data width to five bytes. Native CJ/1 RAW status is preserved; decoded channels are derived from the original response. Each live channel has its own count, missing count, min/max/mean and last verified sample. CSV adds signal_name and raw_encoded only for multi-signal plans; scalar-only header is unchanged. Independent inspection replays each channel and its statistics, rejecting tampered values.

Acceptance cases written: exact lengths, masks, reserved bits, signed pressure, unsigned runtime, missing second sensor, independent channel mean, CSV and tampered replay. No tests executed yet. Firmware physical transport, remaining Mode 08 controls and full J1979DA coverage remain outside this lot. No release or closure claimed.


### J1979 contextual measurements (Mode 01 equipment configuration)

The ECU-specific interpretation of MAP (0B), MAF (10), commanded equivalence
ratio (44), and wideband oxygen sensor PIDs (24–2B, 34–3B) uses the equipment
configuration advertised by the same ECU (4F and 50). A complete terminating
support page can establish absence; a failed or missing advertised configuration
cannot. Freeze-frame zero uses the correlated ECU's Mode 01 equipment settings.
Reports preserve the original application evidence and include a separate
contextual_measurements projection, with raw encoding, scale source and nullable
engineering value. Legacy anonymous observations cannot establish ECU scope.

Continuous recording on Android, Windows and Linux resolves the required
configuration before acquisition; SCALING_UNVERIFIED prevents publishing
statistics calculated using an assumed scale. Historical exports retain their
original interpretation. Custom current scaling requires qualification against the
applicable J1979 revision and real ECU responses before claiming conformity.

### Mesures contextuelles J1979

Les PID 4F et 50 fournissent les plages propres au calculateur sélectionné.
Une configuration annoncée mais non obtenue reste non vérifiée, contrairement
à une absence démontrée par les bitmaps. Le rapport conserve les octets bruts,
la provenance de l'échelle et les valeurs physiques éventuellement nulles.
L'enregistrement continu ne calcule pas de statistiques sur une échelle supposée.
Les scénarios de régression couvrent les plages spécifiques, l'absence vérifiée,
les réponses tronquées, les doublons et l'isolation des sources. Leur exécution
reste réservée à la validation de clôture du protocole.


### J1979 — vérification legacy et moniteurs / Legacy replay and monitors

La commande hors ligne `verify-legacy --report source.json --vin VIN --output verification.json` relit un rapport de diagnostic à source sélectionnée (ELM Android/Linux ou J2534 Windows). Elle reconstitue les réponses à partir des trames enregistrées, vérifie les requêtes et les chaînes d'inventaire, le VIN fragmenté, l'attribution des réponses, les défauts et les projections numériques/moniteurs prises en charge. Les champs historiques non vérifiés ne sont pas assimilés à des preuves. Le résultat indique précisément les champs de synthèse contrôlés. Le fichier d'entrée n'est pas modifié. Le CRC ou checksum ELM est revérifié ; un pilote J2534 ne fournit pas nécessairement ce byte, donc son rapport ne peut pas attester ce contrôle. Pas de preuve physique ni d'autorisation d'actionnement.

The historical ISO 15031-5:2006 Annex E table now contains 79 supported CAN Mode 06 scaling identifiers. Mode 05 uses the ten historical standard oxygen test definitions from Annex C, with constant versus bounded results kept distinct. Legacy Mode 06 is a separate record layout: component ID, single encoded limit and limit direction; no OEM engineering units are guessed. Numerical relations do not establish monitor completion or emissions compliance. Custom wideband oxygen current uses signed two's-complement when PID 4F specifies a nonzero current range; the default encoding remains offset binary. Source reference: ISO 15031-5:2006 sections 6.5/6.6, B.60 and Annexes C/E (https://studylib.net/doc/25827573/iso-15031-5-2006).

Android, Windows and Linux host reports preserve original raw values and expose derived projections. Native USB scan and network display consume independently decoded contextual values. Regression vectors cover reserved IDs, signed extrema, unknown OEM tests, source substitution, corrupted checksum, unadvertised requests and incomplete VIN. Written, not executed; J1979DA newer-revision coverage, remaining firmware transport/action paths and closing validation remain open. No physical qualification or closure claimed.


## SAE J1979 — acquisition explicite des trames figées / explicit freeze-frame acquisition

Le scan standard conserve sa lecture historique de la trame 00. La recette Linux dédiée sélectionne de 1 à 8 numéros explicites ; elle ne balaie pas les 256 numéros. Utiliser exclusivement le calculateur et la paire CAN physique documentés. La trame 00 utilise les définitions historiques de PID applicables ; les données des trames supplémentaires restent brutes, car leurs définitions peuvent être propres au constructeur (ISO 15031-5:2006, sections 6.2 et 7.2). Aucun nouveau droit dans le pont réseau ou le firmware.

Exemple de syntaxe, avec VIN et adresses fictifs à remplacer par les valeurs vérifiées du véhicule :

```sh
camarodiagconnectors-j1979-freeze --interface can0 --tx 7E0 --rx 7E8 \
  --vin 1G1FA1E30D1234567 --frame 00 --frame 01 --pid 0C --pid 0D \
  --confirm-physical-channel --output freeze.json
camarodiag-native verify-freeze --report freeze.json \
  --vin 1G1FA1E30D1234567 --output freeze-verification.json
```

La disponibilité est propre à chaque numéro de trame : PID00, éventuelles pages suivantes, PID02 déclencheur annoncé, puis uniquement les PID de données annoncés. Une valeur de déclenchement nulle empêche la lecture des valeurs. Le déclencheur est revérifié après les mesures et le VIN avant/après la campagne ; cela ne garantit pas une capture atomique de l'ECU. Les erreurs, les limites de temps, les numéros indisponibles, les lectures non envoyées et les réponses brutes restent visibles. L'export n'écrase aucun fichier. Le vérificateur reconstruit la campagne à partir des observations et rejette toute divergence ; l'intégrité logique du rapport ne prouve pas l'identité physique, l'authenticité du matériel ou le minutage réel.

The dedicated Linux recipe selects one to eight explicit frame numbers, uses an independently documented physical CAN channel and an expected VIN. It never guesses additional frame numbers or OEM-specific measurement scales. Each frame has its own support map and trigger. Only advertised measurement PIDs are requested. A zero trigger prevents value reads; a changed trigger or unavailable final VIN prevents a positive overall stable result. The independent offline command checks the exact request order, response echoes, summaries and safety flags. No programming authority is granted. Windows and Android live acquisition for additional frames and firmware coverage remain open. Regression tests written, not executed before the closing protocol gate.

## C6 — historique de récupération multiplateforme / cross-platform recovery history

Android permet de sélectionner et d'ordonner plusieurs dossiers de preuves de récupération via SAF, de comparer leurs journaux exacts et leurs inventaires de secteurs originaux, puis d'exporter un rapport JSON après relecture des sources. Le contrôle exige une identité attendue et un contexte de compte/véhicule inchangé. Les exports restent des constats hors ligne ; ni restauration, ni écriture sur le calculateur.

Le vérificateur Python `verify-recovery-history-report` prend désormais en charge le rapport d'historique natif Windows en plus du format portable utilisé par Python et Android. Les journaux originaux doivent être fournis dans l'ordre déclaré ; les empreintes, secteurs, états, transitions et résultats sont recalculés indépendamment. Les exports unitaires Windows sont aussi interdits dans les répertoires de preuves d'origine.

Android supports explicit ordered selection of recovery evidence folders, byte-prefix and invariant original-sector comparison, source reinspection and portable JSON export. Python independently replays native Windows history reports and the portable Android/Python shape from the actual source journals. These checks are offline, not hardware attestation or permission to recover an ECU. Regression cases are written, not executed. C6 remains open.


### SAE J1979 Mode 02 — inspection d'une capture CF/1 interrompue

Cette opération est strictement **hors ligne**, sur une capture CF/1 fournie explicitement. Le VIN doit être connu et fourni indépendamment de la capture. Les implémentations Python, Android et Windows inspectent les enregistrements complets (CRC, taille, séquence, requêtes et réponses corrélées au plan Mode 02). Le dernier enregistrement tronqué n'est jamais interprété. Un enregistrement complet mais corrompu, un VIN erroné, une requête inattendue ou une capture possédant un terminal complet sont rejetés.

Le rapport `camarodiag-j1979-native-freeze-prefix-v1` comporte l'empreinte du fichier original, l'offset du dernier enregistrement complet, le nombre d'octets finaux non vérifiés, les étapes relues et une indication explicite que l'état de la campagne n'est **pas validé**.

Le rapport sépare désormais l'avancement **provisoire** de chaque trame : PID annoncés/lus, déclencheur DTC constaté, statut non finalisé, et nombre d'observations mesurées. Il indique aussi la dernière requête effectivement observée, la prochaine requête théorique non observée et les trames non visitées, **sans jamais émettre cette demande**, et sans la considérer comme transmise ou comme une instruction de reprise. Aucun inventaire non terminé ne prouve qu'un PID est absent du calculateur.

**Vérification d'un rapport existant** : fournir la capture CF/1 originale, le rapport JSON précédemment exporté et le VIN connu indépendamment. Python `verify-prefix`, Windows `--verify-j1979-freeze-native-prefix` et les interfaces de tests fonctionnels Windows/Android recalculent strictement la projection depuis les octets originaux. Les deux fichiers sont bornés en taille, soumis à une empreinte SHA-256 et relus avant publication. Un rapport modifié (y compris en changeant le drapeau « terminé ») est refusé. La sortie distincte `camarodiag-j1979-native-freeze-prefix-verification-v1` reste en lecture seule et conserve l'offset valide et la longueur réelle du dernier fragment non vérifié. Les étapes « inspecter » et « vérifier » sont accessibles séparément sur Android et Windows, avec contrôle de session propriétaire et messages FR/EN. Les nouveaux tests logiciels ont été écrits mais **pas exécutés**, selon la règle de clôture par protocole.
 Il ne peut servir de capture complète pour une projection Mode 02, un verdict de véhicule, une commande d'écriture ou une reprise automatique. Les imports Android utilisent SAF et recontrôlent les octets avant la publication de l'export.

Exemples Linux / Python (sans bus, sortie nouvelle uniquement) :

```sh
camarodiagconnectors-j1979-freeze-native inspect-prefix --capture interrupted.cf --vin 1G1FA1E30D1234567 --output partial.json
camarodiagconnectors-j1979-freeze-native verify-prefix --capture interrupted.cf --vin 1G1FA1E30D1234567 --report partial.json --output verification.json
```

Exemples Windows (pont J2534, sans adaptateur) :

```powershell
CamaroDiag.J2534Bridge.exe --inspect-j1979-freeze-native-prefix interrupted.cf 1G1FA1E30D1234567 partial.json
CamaroDiag.J2534Bridge.exe --verify-j1979-freeze-native-prefix interrupted.cf partial.json verification.json 1G1FA1E30D1234567
```

Les chemins des sorties ne peuvent remplacer les sources. Les contrôles sont des tests de cohérence logicielle, non une preuve de transport physique. Le contenu normatif J1979DA_202607 est hors périmètre de la 2.1.0 et la qualification des cartes CU/5–CI/5 constitue une recette physique distincte.

### SAE J1979 Mode 02 — parcours multi-trames natif et legacy (développement)

| Parcours | Acquisition | Vérification |
|---|---|---|
| Windows J2534 CAN | `--j1979-freeze`, écran tests fonctionnels | `verify-freeze` |
| Windows USB natif | `--j1979-freeze-native`, écran tests fonctionnels | `--inspect-j1979-freeze-native`, `verify-native-freeze` |
| Android CAN ELM/STN | Écran Mode 02 | `verify-freeze` |
| Android USB natif CU/2 | Écran connecteur USB, capture CF/1 et JSON | `verify-native-freeze` |
| Linux SocketCAN | `camarodiagconnectors-j1979-freeze` | `verify-freeze` |
| Linux USB natif | `camarodiagconnectors-j1979-freeze-native capture` | `inspect`, `verify-native-freeze` |
| Linux/Android legacy ELM, Windows J2534 legacy | Profil legacy, source documentée, VIN, trames explicites | `verify-legacy-freeze` |

Exemples de rejeu sans connecter le véhicule (nouveaux fichiers de sortie uniquement) :

```sh
camarodiag-native verify-native-freeze --capture freeze.cf --report freeze.json --vin 1G1FA1E30D1234567 --output inspection.json
camarodiag-native verify-legacy-freeze --report legacy.json --vin 1G1FA1E30D1234567 --output inspection-legacy.json
```

Le VIN d'exemple est fictif. Pour une acquisition réelle, sélectionner le véhicule et le calculateur documentés, le connecteur qualifié, et les numéros de trames explicitement autorisés. Les adresses CAN et la source legacy ne sont pas interchangeables. Le Mode 02 ne constitue pas une autorisation d'effacement ou de programmation. Une absence de DTC déclencheur empêche la lecture des mesures ; les valeurs OEM hors trame 00 restent brutes. L'intégrité CRC, la preuve de credential et le rejeu indépendant n'attestent pas l'origine physique de la capture. Les tests simulés sont préparés mais non exécutés ; la recette reste ouverte.


## SAE J1979 Mode 01 — projection documentée hors ligne / offline documented projection

La capture Mode 01 **raw-only** constitue l'entrée ; elle reste inchangée. Le catalogue JSON déclaratif, la référence locale autorisée et son SHA-256 épinglé indépendamment sont nécessaires. Sélectionner le VIN attendu indépendamment de la capture. Aucun catalogue J1979DA moderne complet n'est fourni ni simulé.

- Android : Tests fonctionnels J1979, section catalogue ; sélectionner la capture JSON, le catalogue et le document de référence, saisir l'empreinte et confirmer. L'export passe par le dossier autorisé, avec contrôle du contexte propriétaire, véhicule et session.
- Windows : Tests fonctionnels, projection de catalogue ; ou commande hors ligne du bridge ci-dessous. Aucun pilote ni transport ouvert.
- Python : `project-live` effectue le rejeu indépendant de la capture originale puis la projection ; `verify-local-projection` vérifie un export Android ou Windows contre le rejeu indépendant et les mêmes fichiers de référence.

```text
CamaroDiag.J2534Bridge.exe --j1979-project-catalogue --catalogue catalogue.json --reference reference.txt --reference-sha256 <SHA256> --report raw.json --vin <VIN> --output projection.json
camarodiagconnectors-j1979-catalogue verify-local-projection --catalogue catalogue.json --reference reference.txt --reference-sha256 <SHA256> --report raw.json --vin <VIN> --projection projection.json
```

Remplacer les paramètres entre chevrons par les valeurs réelles ; conserver les quatre fichiers originaux et le rapport produit. Les définitions doivent être documentées et respecter le schéma de `j1979_catalogue.py` ; les exemples unitaires sont synthétiques et non normatifs. Un PID inconnu, une valeur indisponible ou une longueur non conforme ne devient jamais une mesure numérique.

Android et Windows contrôlent la structure des preuves applicatives, la séquence VIN/inventaire/échantillons, les réponses brutes et les empreintes. Leurs exports locaux ne revendiquent pas un rejeu indépendant du transport : celui-ci relève du vérificateur Python sur le rapport original. Ni une empreinte correcte ni une projection exacte ne certifient l'authenticité de la référence, la conformité SAE ou une validation physique.

**EN:** Use an original raw-only Mode 01 report, an authorized documented JSON catalogue, its local reference and an independently pinned SHA-256. Enter the expected VIN independently. Native Android and Windows outputs are local application-evidence projections; use the Python command above for independent verification against the original report. Unknown or unavailable values remain unknown, and neither integrity nor replay proves vehicle provenance or normative compliance. No transport, write, DTC clear or programming operation is performed by the offline projector. Tests have been added but not run; full J1979 acceptance and the release gate remain open.


## SAE J1979 Mode 01 — enregistrement USB natif CU/3 / CL/1

**Statut : développement, non validé par compilation ni recette réelle.** Une carte et un profil physique qualifiés et un credential local provisionné sont nécessaires ; le firmware de découverte ne peut pas effectuer cette recette. Le Mode 01 natif ne modifie pas le calculateur.

### Parcours fonctionnels

| Plateforme | Acquisition | Inspection et export |
| --- | --- | --- |
| Android | Tests fonctionnels J1979 → Connecteur USB natif → Enregistrement USB natif ; choisir périphérique, CAN TX/RX, VIN du véhicule, PID, cadence, nombre de cycles et budget ; sélectionner credential et confirmer. | Export JSON et capture CL/1, CSV des échantillons bruts ; projection documentée depuis le fichier CL/1. |
| Windows | Tests fonctionnels privés → Enregistrement USB natif ; arrêter le pont et la console, sélectionner port COM, adresse physique, VIN, PID, cadence, credential, dossier et confirmer. | Inspecter CL/1, exporter CL/1 en CSV, projection catalogue hors ligne. |
| Linux | `camarodiag-native live-native capture` (alias installé `camarodiagconnectors-j1979-live-native capture`) sur port série explicitement choisi. | `inspect`, `verify`, `export-csv`; projection catalogue `project-native-live` et `verify-native-projection`. |

Le VIN attendu doit être obtenu indépendamment du fichier inspecté. Les chemins de sortie doivent être nouveaux. Une absence de réponse, un résultat partiel, une annulation ou un changement de contexte ne devient jamais une mesure numérique. Les données du VIN, de l'inventaire et des PID sont des réponses applicatives enregistrées, non une attestation du véhicule ni une trace CAN physique.

Les six actions Linux sont désormais natives C++20, sans dépendance d’exécution Python. `make install` et les paquets Debian conservent le nom de commande historique. Les sorties portables conservent les observations CL/1 et les empreintes des originaux ; un rapport d’échec reste distinct d’un préfixe cohérent. Les messages d’erreur natifs peuvent différer de l’ancien texte Python.

### Exemples de commandes (adresses et fichiers illustratifs)

```text
camarodiagconnectors-j1979-live-native capture --port /dev/ttyACM0 --key-file host.key --tx 7E0 --rx 7E8 --vin DOCUMENTED_VIN --pid 05 --pid 0C --cycles 30 --interval-ms 1000 --budget-ms 180000 --confirm-physical-channel --capture live.cl --output live.json
camarodiagconnectors-j1979-live-native inspect --capture live.cl --vin DOCUMENTED_VIN --output inspected.json
camarodiagconnectors-j1979-live-native verify --capture live.cl --report live.json --vin DOCUMENTED_VIN --output verified.json
camarodiagconnectors-j1979-live-native export-csv --capture live.cl --vin DOCUMENTED_VIN --output live.csv
camarodiagconnectors-j1979-catalogue project-native-live --capture live.cl --vin DOCUMENTED_VIN --catalogue catalogue.json --reference reference.pdf --reference-sha256 PINNED_SHA256 --output projection.json
camarodiagconnectors-j1979-catalogue verify-native-projection --capture live.cl --vin DOCUMENTED_VIN --catalogue catalogue.json --reference reference.pdf --reference-sha256 PINNED_SHA256 --projection projection.json
CamaroDiag.J2534Bridge.exe --j1979-live-native --port COM5 --key-file host.key --tx 7E0 --rx 7E8 --vin DOCUMENTED_VIN --pid 05 --pid 0C --cycles 30 --interval-ms 1000 --confirm-physical-channel --capture live.cl --output live.json
CamaroDiag.J2534Bridge.exe --inspect-j1979-live-native live.cl DOCUMENTED_VIN inspected.json
CamaroDiag.J2534Bridge.exe --export-j1979-live-native-csv live.cl DOCUMENTED_VIN live.csv
CamaroDiag.J2534Bridge.exe --project-j1979-live-native live.cl DOCUMENTED_VIN scalar.json
CamaroDiag.J2534Bridge.exe --verify-j1979-live-native-projection live.cl DOCUMENTED_VIN scalar.json
```

La vérification scalaire Windows régénère le JSON canonique depuis la capture originale et le VIN fourni séparément. Elle compare tous les octets, y compris le SHA-256 de la capture, sans ouvrir de port série. Une projection concordante et complète retourne 0, une projection concordante et partielle retourne 7, et un écart retourne 2. Conserver le JSON original pour cette vérification.

Pour le catalogue Windows, la commande existante `--j1979-project-catalogue` accepte le fichier CL/1 via `--report`. Android accepte également l'original CL/1 dans le sélecteur de source du catalogue. Les projections natives utilisent le même schéma que Linux, avec empreinte SHA-256 de la capture et distinction entre rejeu applicatif et preuve des trames physiques.

### Cas de recette à exécuter au gate et sur la Release autorisée

| Cas | Résultat logiciel attendu |
| --- | --- |
| Profil exact, VIN correct, PID annoncés, cycles terminés, réponse brute pour chaque PID | Capture complète, terminal cohérent, CSV et JSON dérivés des mêmes octets. |
| VIN incorrect, mauvais credential, PID non annoncé, canal différent | Refus avant échantillonnage ; aucun repli automatique. |
| Réponse négative et silence sur un PID | Compteurs distincts ; pas de conversion arbitraire en valeur zéro. |
| Réponse de longueur inconnue avec PID corrélé | Conservation brute ; projection uniquement si une définition documentée accepte la longueur. |
| CRC invalide, troncature, ordre modifié avec CRC recalculé, terminal falsifié | Rejeu refusé ; pas de verdict complet. |
| Annulation, déconnexion, changement de véhicule/compte, fichier remplacé | Arrêt de session et rejet de la publication qui ne correspond plus au contexte. |
| Catalogue modifié ou empreinte de référence différente | Projection rejetée, capture originale inchangée. |

**EN:** Native live capture is a read-only, explicitly approved physical CAN recording for qualified boards. The CU/3 credential exchange binds the selected scope, and the CL/1 stream preserves ordered application responses and a replayable terminal summary. Android, Windows and Linux can export raw CSV; catalogue projection reads the original binary stream. Neither replay nor HMAC establishes vehicle provenance or full normative compliance. Firmware, host and GUI regression cases have been written but have not been executed. The normative J1979DA catalogue and the closing software validation remain open; real-vehicle tests are separate.



### SAE J1979 Mode 01 — longues captures et interruptions (développement)

La liaison interprocesseur du Mode 01 natif passe à **CI/3**, toujours 32 octets par paquet, séquence 24 bits et CRC. Les campagnes de scan et trames figées gardent CI/2 (séquence 16 bits, octet réservé à zéro). Les deux microcontrôleurs choisissent la version depuis le périmètre local approuvé ; aucune négociation ou repli sur CI/2 à partir de données reçues. Mettre à jour ensemble les deux firmwares si le Mode 01 natif est déployé. Le format USB CU/3 et le flux hôte CL/1 ne changent pas de version.

Avant chaque demande, réserver la capacité maximale de réponse applicative (20 octets VIN, 6 octets bitmap, 4095 octets PID brut). Un manque de capacité donne un terminal partiel `EVIDENCE_LIMIT` seulement si le rejeu indépendant confirme que la prochaine réponse ne peut être conservée dans le plafond 16 Mio. Aucun paquet ne peut prolonger indéfiniment le délai en envoyant des fragments ; les réponses d'une autre version ou d'une autre séquence sont refusées.

En cas de déconnexion ou arrêt avant le terminal, conserver le fichier original. L'inspection partielle est distincte des exports de capture complète :

- Android : Tests fonctionnels SAE J1979 → Inspecter une capture CL/1 interrompue → sélectionner le fichier, confirmer le VIN connu indépendamment, exporter JSON.
- Windows : bouton Inspecter CL/1 interrompu, VIN indépendant dans le formulaire, sélection du fichier et d'un nouveau chemin JSON.
- Linux : `camarodiagconnectors-j1979-live-native inspect-prefix --capture interrupted.cl --vin DOCUMENTED_VIN --output partial.json`.
- Vérification indépendante des exports des trois hôtes : `camarodiagconnectors-j1979-live-native verify-prefix --capture interrupted.cl --report partial.json --vin DOCUMENTED_VIN --output checked.json`.

Les rapports `camarodiag-j1979-native-live-prefix-v1` distinguent nombre d'enregistrements vérifiés, position de fin du dernier enregistrement, octets finaux incomplets non vérifiés, échantillons corrélés, VIN initial/final observé. Ils gardent `capture_integrity_verified=false`, `execution_completed=false`, `terminal_present=false`. Pas de CSV normal, projection catalogue normalisée, preuve matérielle ni verdict positif à partir de ce rapport. Un enregistrement complet à CRC incorrect, séquence incohérente ou terminal suivi d'octets supplémentaires invalide l'inspection entière ; on ne saute pas les erreurs. Un flux doté d'un terminal valide, même partiel, relève d'`inspect`, pas d'`inspect-prefix`. Les commandes de préfixe retournent 7 pour un rapport partiel cohérent, 2 en cas de rejet.

**EN:** CU/3 raw live recording uses a new CI/3 interprocessor envelope with a 24-bit sequence. CI/2 scan and freeze remain unchanged. Both microcontrollers must be updated together; no automatic downgrade. A capacity stop is independently replayable. The separate interrupted-capture inspection retains only complete, ordered and CRC-valid application records, verifies the expected VIN and source digest, and cannot claim a verified complete capture or allow programming. Android, Windows and Linux expose the same prefix schema; Linux independently verifies exported reports. The added positive/negative regression cases, including a simulated mailbox sequence beyond 65,535, remain unexecuted until the protocol closure gate.

Référence normative : le catalogue public de l'éditeur SAE identifie [J1979DA_202607](https://saemobilus.sae.org/standards/j1979da_202607-j1979-da-digital-annex-e-e-diagnostic-test-modes), révision du 16 juillet 2026. La fiche publique ne contient pas les tables détaillées sous accès réservé. Le moteur de catalogue accepte une référence autorisée locale ; aucune donnée normative exhaustive de cette édition n'est revendiquée sans son contenu.



### SAE J1979 — maintenance native CU/4, CI/4, CM/1 (en développement)

Périmètre limité aux recettes Mode 04 et Mode 08 préparation EVAP, ECM réglementaire principal CAN classique et VIN vérifié. Aucune commande arbitraire, programmation, effacement automatique ou activation dans le firmware de découverte. La préparation EVAP ne prouve pas le résultat du test EVAP ; effacer les DTC ne répare pas le véhicule et remet en cause les états de préparation.

- Android : panneau USB propriétaire, choisir l'opération dédiée, vérifier le VIN et le contexte, accepter l'avertissement puis confirmer l'opération. Exporter le CM/1 original et le rapport JSON. Windows : panneau fonctionnel natif et inspecteur indépendant. Linux : outil `camarodiag-native maintenance-journal` (voir `--help` et sous-commandes capture/inspect/verify/archive). Pas d'essai mutateur dans la recette de lecture habituelle.
- CU/4 : authentification de périmètre exacte, nonce et preuve HMAC ; une seule tentative. CI/4 : enveloppes distinctes de CI/2 et CI/3, scope local identique, démarrage unique, consultation, transfert ordonné du journal et fermeture vérifiée. Tâche de maintenance STM32 séparée de la tâche SPI. Le propriétaire de carte fournit le bail, les interverrouillages électriques, le stockage durable et les callbacks de sécurité, indépendamment du demandeur USB.
- CM/1 : journal append-only, baseline et intention relues avant émission mutatrice, terminal seulement après vérification physique de l'arrêt. Une intention sans terminal, une preuve perdue, une révocation ou un arrêt non vérifié interdisent toute relance automatique. Conserver les fichiers originaux, y compris incomplets, et les marqueurs hôtes en attente ; inspection hors ligne et vérification de cohérence ne prouvent pas l'exécution physique.
- Cas d'acceptation synthétiques : refus avant action (VIN incorrect, véhicule en mouvement, périmètre incompatible, consentement révoqué), journal corrompu ou persistance en échec, réponse négative, réponse perdue après envoi, DTC restant, confirmation manquante, transfert CI/4 désordonné, expiration et accusé de démarrage perdu. Aucun de ces tests ne constitue un essai sur véhicule.

Statut : code publié, gate non exécuté. Le stockage persistant et les interverrouillages propres à la carte doivent encore être raccordés/qualifiés ; la couverture exhaustive J1979DA exige la source autorisée. Ne pas annoncer la clôture ni générer l'APK de clôture avant le gate.


### SAE J1979 — conservation et récupération native CM/1 (27/11/2026)
- Stockage MG/1 indépendant du journal CM/1 : état actif persistant avant l'opération, emplacements immuables, relecture et CRC, verrou après interruption, aucune remise à zéro automatique. ESP32 NVS et STM32 flash : réservations explicites à qualifier, pas d'adresse flash implicite.
- CU/5 et CI/5 : récupération en lecture seule d'un journal existant, domaine HMAC R/r distinct du CU/4, sélection VIN/ECM/opération/budget d'origine, autorisation locale indépendante, aucun démarrage CAN ni commande de maintenance. Le préfixe complet peut être récupéré même après interruption ; un terminal manquant ou une queue endommagée impose une récupération. Les CRC ne constituent pas une preuve cryptographique du contenu ou de l'arrêt physique.
- Android : sélection archive explicite et consentement distinct, aucun verdict de test véhicule à partir d'une archive. CLI Windows : `--j1979-maintenance-archive` ; CLI Python : sous-commande `archive`. Inspection de préfixe CM/1 et export des preuves sans modification de l'original.
- Recettes à exécuter au gate final : coupure avant/après chaque commit de stockage, redémarrage actif, verrou persistant, refus du mauvais périmètre, refus de Start CI/5, révocation, troncature, CRC altéré et absence de relance. Tests CU/4 Java/C# et stockage écrits, tests CU/5 à compléter. Interface graphique Windows CU/5 et qualification/assemblage sur carte restent à terminer.
- Statut : en développement ; pas de gate exécuté ni de validation physique. Source normative exhaustive J1979DA autorisée toujours requise.

### SAE J1979 — clôture CU/5 et catalogue Mode 02 explicite (27/11/2026)
- CU/5 : reçu final `CU 05 05` + taille et CRC32 du journal, produit uniquement après fermeture confirmée du propriétaire local/CI/5. Sans reçu valide, aucun export ne peut être déclaré intégralement vérifié. Le CRC ne constitue pas une authentification du contenu.
- Les propriétaires de lecture d'archive ESP32/STM32 sont liés à une autorisation locale indépendante et à une inhibition TX; la lecture ne modifie pas les enregistrements persistants. Interface Windows disponible avec consentement distinct.
- Catalogue Mode 02 `camarodiag-j1979-freeze-catalogue-v1` : référence locale et SHA256 épinglé, définitions par numéro de trame et PID, jamais de réemploi implicite du Mode 01. Projection CF/1 Android/Windows/Python, réinterprétation seulement après VIN final concordant, déclencheur DTC stable et réponse corrélée. Les définitions synthétiques des tests ne sont pas normatives.
- CLI Python : `inspect-freeze-catalogue`, `project-native-freeze`, `verify-native-freeze-projection`. La vérification indépendante compare le document entier aux données d'origine; aucune revendication de provenance physique ni d'autorisation de programmation.
- Tests CU/5/CI/5 et catalogue CF/1 ajoutés, non exécutés. La qualification du propriétaire de carte réel et la revue intégrale du gate restent ouvertes; référence J1979DA autorisée absente. Pas de release avant clôture logicielle.

### SAE J1979 — échange de preuves Mode 09 entre Android, Windows et Linux (29/11/2026)

**Android** : dans le panneau des tests fonctionnels J1979, effectuer d'abord
la découverte CAN explicite, sélectionner l'ECU trouvé, puis démarrer une
campagne en lecture seule avec VIN confirmé. Lorsque la campagne est complète
et que le VIN observé est stable, le bouton d'export Mode 09 de cet ECU crée
un fichier JSON indépendant via le sélecteur Android. Ce fichier contient les
pages `09 00`, `09 20`, etc., les applications TX/RX exactes, les deux IDs
CAN corrélés, le débit demandé et l'interface déclarée. L'export est refusé
pour un ECU non sélectionné, une campagne incomplète, un protocole imprécis,
un VIN divergent, des pages manquantes, une requête mutatrice ou une cible
fonctionnelle `7DF`.

Le schéma commun est `camarodiag-j1979-mode09-availability-can-v1`, la
provenance Android `ELM327_PHYSICAL_CAN_LINK`. La provenance n'est pas une
preuve cryptographique du matériel et les champs restent explicites :
`physical_vehicle_verified=false`, `ecu_identity_verified=false`,
`permits_programming=false`, `writes_executed=false`.

**Vérification indépendante** : le même rapport peut être relu dans l'application
Android, la CLI Windows `--verify-j1979-mode09-report SOURCE.json PROOF.json`,
ou le pont Linux `--verify-j1979-mode09-report SOURCE.json PROOF.json`.
Les trois vérificateurs décodent à nouveau les réponses, contrôlent ordre,
continuation, intégralité des adresses physiques et valeurs annoncées,
puis fixent l'empreinte SHA-256 des octets originaux dans un **nouveau** JSON.
Ils n'ouvrent aucun calculateur pour le rejeu. Un résultat
`CONSISTENT_OFFLINE` ne remplace ni une campagne d'essais physiques ni
l'attestation d'identité ECU. Aucun test matériel n'est déclaré exécuté ici.

La qualification logicielle des vérificateurs Linux doit relier explicitement la
fonction de validation d'appairage physique depuis le module natif Mode 09,
y compris pour la cible de test autonome `test-j1979-mode09-review`.
La preuve d'export est non destructive mais une interruption d'écriture via
le fournisseur documentaire mobile peut laisser un document partiel :
l'interface ne revendique pas une absence de modification sans relecture.

Avant d'afficher le fichier source CAN exportable sur Android, le programme
soumet sa représentation JSON complète au vérificateur hors ligne indépendant,
qui reconstruit toutes les pages depuis les octets observés, contrôle le
calculateur, le schéma partagé, les tailles, la provenance et les droits,
puis compare le résultat à l'inventaire par ECU. Un rapport invalide n'est pas
proposé à l'enregistrement. Cette double vérification reste un contrôle
**logiciel**, sans qualification de véhicule ni de connecteur en réel.

L'inspection Windows des Modes 01/02 peut maintenant conserver une preuve
PID brute par ECU (`--j1979-pids ... --output-json PIDS.json`) et la rejouer
sans pilote ni matériel (`--verify-j1979-pids-report PIDS.json PROOF.json`).
La vérification recalculée du masque de disponibilité est distincte d'un
test fonctionnel complet d'un capteur, d'une qualification réelle ou de
toute permission d'écriture ECU. Une trame gelée du Mode 02 doit garder son
numéro dans la requête, l'écho du calculateur et le rapport.


### SAE J1979 — Mode 09, preuves de données ECU Windows/Linux (nouvelle tranche)

En mode hors ligne (sans adaptateur), Windows et Linux peuvent désormais
interpréter les octets applicatifs ISO-TP déjà réassemblés : `09 02` / VIN,
`09 04` / CALID, `09 06` / CVN et `09 0A` / nom de calculateur. Chaque
décodeur valide le service `49`, l'InfoType demandé, les compteurs, tailles,
padding ASCII et caractère VIN ; l'export JSON commun distingue explicitement
`source=OFFLINE_RAW_APPLICATION_PAYLOADS` de toute preuve matérielle.
Un identifiant de calibration ou un CVN ne démontre aucune authenticité OEM.

Pour la lecture physique Windows J2534 et Linux SocketCAN, sélectionner
l'adresse ECU exacte, le profil CAN classique et un fichier JSON inédit,
puis confirmer localement l'opération lorsque demandé. L'outil redécouvre
les pages de disponibilité `09 00/20/...` du même calculateur, exige que
l'InfoType soit annoncé, et émet **une seule** demande 09 du type sélectionné.
Les échanges bruts, l'ECU ciblé, le débit demandé et la preuve de disponibilité
sont enregistrés sans déclarer la réception comme un essai réel validé.
Cette recette est **lecture seule**, indépendante des commandes d'effacement
Mode 04 et d'actionnement Mode 08.

**Limites de clôture** : nouveaux tests écrits, non exécutés ; qualification
J2534/SocketCAN réelle requise ultérieurement. Cette fonctionnalité ne
couvre pas encore exhaustivement SAE J1979DA, les variantes héritées non-CAN,
la parité totale Python vers C++20, les autres ECU ou les transports firmware.
Ni gate de clôture ni APK signée v2.0.47 réalisés à ce stade.


#### Contrôle indépendant Mode 09 / independent Mode 09 review

Le JSON d'un `--j1979-mode09-read` physique doit pouvoir être revérifié
hors ligne, aussi bien par Windows C# que Linux C++20, à l'aide de la commande
`--verify-j1979-mode09-data-report ORIGINAL.json NOUVEAU.json`.
Le contrôleur vérifie le schéma, l'absence de clés dupliquées, la source,
les adresses physiques, les pages de disponibilité originales, l'InfoType
annoncé, le service et les données `49`, puis calcule le SHA-256 sur
le fichier d'origine. Aucun lien réseau vers l'ECU n'est ouvert, et le
résultat `CONSISTENT_OFFLINE` n'est **pas** une validation de véhicule ni
une signature OEM. Test software-only de clôture encore à exécuter.

### SAE J1979 — vérification du débit réel SocketCAN / actual link speed

Le chemin Linux `--j1979-mode09-socketcan` et la lecture ciblée `--j1979-mode09-read` vérifient désormais la configuration CAN réelle via RTM_GETLINK/IFLA_CAN_BITTIMING, avant la première requête et avant le rapport JSON. Un débit déclaré qui ne correspond pas à l'interface, une interface virtuelle sans débit configuré, une interface désactivée ou une réponse noyau non exploitable sont refusés. La vitesse est une propriété de l'interface et non une preuve d'identité du véhicule. Les tests de parsing netlink sont des fixtures hors matériel et ne constituent pas une recette ECU.

Linux Mode 09 SocketCAN support discovery and selected InfoType reads fail closed if the kernel does not confirm the declared 250/500 kbit/s bitrate on an UP real CAN link, both before transmission and before evidence export. This guards against a misleading `requested_baud` field; it does not authenticate the ECU or replace physical testing.

### SAE J1979 — isolation de bus dans les captures CAN (09/12/2026)

Le parseur Android conserve le canal explicite ASC ou CSV et l'utilise dans le réassemblage ISO-TP, la corrélation des échanges et la projection Mode 08. Deux bus portant le même identifiant CAN ne partagent jamais leurs fragments ni leurs NRC. Les observations PID, DTC, DID et Flow Control conservent leur canal ; les anciennes captures sans indication gardent une provenance de bus inconnue. Régressions synthétiques sur les bus simultanés, les broadcasts et les fragments étrangers ; aucune modification de l'émission véhicule.

### SAE J1979 — campagne CAN Mode 09 partielle v3 (09/12/2026)

Sur un ECU physique sélectionné, une réponse terminale exacte `7F 09 NRC` (NRC différent de 00 et 78) est liée à la requête en cours. Elle n'est ni une mesure ni une preuve que l'InfoType est universellement non supporté. Les campagnes Windows J2534, Linux SocketCAN/ELM et Android conservent les refus et les observations positives sans transformer un timeout, une erreur transport, une réponse en attente ou un conflit en refus terminal. Le contrôle VIN initial/final des exports réseau Android reste obligatoire.

Le rapport `camarodiag-j1979-mode09-campaign-can-v3` utilise `PARTIAL_INFO_TYPES` ; chaque InfoType implémenté annoncé est représenté dans l'ordre des bitmaps, avec `values: []` uniquement pour un NRC terminal. `observed_count` compte les réponses positives, non les refus. Le rejeu indépendant établit les partitions observées, refusées et non implémentées depuis les octets et les bitmaps. Il rejette un changement d'ordre, une réponse étrangère, un NRC 00/78, une valeur forgée et un compte incohérent. L'extraction individuelle est réservée à une réponse positive après rejeu intégral. Les schémas historiques v1/v2 restent relisibles ; le v3 est réservé aux campagnes avec au moins un refus. Le transcript ELM doit correspondre exactement aux échanges, y compris les refus.

Recette synthétique : refus avant/après un succès, plusieurs refus (aucune extraction possible), InfoTypes étendus, preuves contradictoires, contrôle de la partition et de la trace ELM ; vérifier les trois moteurs. Aucun test physique ni gate final revendiqué.

### SAE J1979 — données Mode 09 étendues sur trois plateformes

Les InfoTypes 08 et 0B sont désormais décodés dans la même chaîne de preuve que VIN, CALID et CVN sur Android Kotlin, Windows J2534 C# et Linux SocketCAN C++20. Les valeurs sont conservées sous la représentation portable `general_denominator=N`, `ignition_cycles=N`, puis `nom-moniteur=numérateur/dénominateur` ; un dénominateur nul n'est jamais remplacé ni interprété comme un contrôle réussi. Les InfoTypes 0D et 0F conservent l'identifiant de suivi ASCII exact après validation de sa longueur et de son remplissage. Les lectures physiques ne sont lancées que si le calculateur *sélectionné* annonce l'InfoType, avec budget et annulation ; les exports contiennent les pages de disponibilité du même ECU et les requêtes/réponses applicatives. Le rejeu indépendant n'authentifie ni véhicule ni ECU ; les tests synthétiques ne sont pas une recette sur matériel réel.

Windows / Linux / Android preserve Mode 09 IPT 08/0B counter pairs and tracking IDs 0D/0F using the same transport-free decoding and ECU-scoped physical support evidence. The exported strings deliberately describe raw unsigned counters, not monitor completion, calibration authenticity or emissions compliance. The separate hardware recipe remains to be performed.

### SAE J1979 — inventaire PID physique portable Linux/Windows

Linux C++20 : commandes `--j1979-pids` (SocketCAN) et `--j1979-elm-pids` (ELM CAN fixe), également accessibles dans le bureau Qt. Le Mode 01 ne prend aucun sélecteur ; le Mode 02 exige `--freeze-frame 0..255` (décimal). Les pages suivantes ne sont demandées que sur annonce de continuation. Le chemin dédié ne permet pas de lire d'autres données Mode 02 ni de modifier le calculateur. L'ELM conserve une trace AT/CAN séparée.

Exemples de recette sur véhicule à l'arrêt, paire CAN réellement confirmée par l'opérateur :

```text
camarodiag-native --j1979-pids --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --j1979-mode 1 --timeout-ms 10000 --output-json pids.json --confirm-physical-channel
camarodiag-native --j1979-elm-pids --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --j1979-mode 2 --freeze-frame 7 --timeout-ms 10000 --output-json frame.json --trace-output frame-trace.json --confirm-physical-channel
camarodiag-native --verify-j1979-pids-report frame.json review.json
camarodiag-native --verify-j1979-elm-monitor-trace frame.json frame-trace.json trace-review.json
```

Le schéma commun Windows/Linux est `camarodiag-j1979-pid-availability-can-v1`. Le rejeu indépendant compare les octets, les sélecteurs et toutes les pages, puis lie la preuve au SHA-256. Les régressions sont écrites ; aucune validation logicielle ou physique n'est revendiquée dans cette tranche.

EN: Linux SocketCAN and fixed-profile ELM now expose physical PID bitmap discovery and standalone replay; Windows accepts the same source schema. Mode 02 requires an explicit frame number. No vehicle authentication, measurement or write permission follows from the availability report.

### Camaro 2012 — comparaison kilométrique en lecture seule (préparation 2.1.0)

- Faire les acquisitions à l'arrêt, avec un VIN sélectionné et une paire CAN confirmée. Ne jamais présenter une adresse candidate comme une identité ECU certifiée. Les DID à lire restent explicitement saisis, aucune exploration automatique ni écriture.
- Avant/après trajet : saisir le kilométrage affiché en km et conserver les captures du même véhicule. L'écart minimal de référence est de 2 km. Chaque DID de 3 ou 4 octets est rapproché du relevé antérieur compatible le plus récent (même route, VIN, largeur et niveau de vérification du VIN). Ne pas remplacer un résultat contradictoire récent par un résultat plus ancien concordant.
- L'écran et les exports CSV/JSONL utilisent le même critère d'admission. La colonne `event_index` préserve l'ordre acquisition initiale / DID / VIN final même si l'horloge civile recule. Les colonnes `comparison_before_started_ms`, `comparison_before_raw`, `comparison_after_raw`, `comparison_display_delta_km` et `comparison_scales` identifient les rapprochements recalculables à partir des 12 dernières acquisitions retenues ; une absence de rapprochement n'est pas une valeur zéro.
- Les réponses invalides restent des preuves brutes, distinctes d'une PDU exploitable. Le nouveau pont Windows annonce `mileageObservationAvailable` et propose `observeMileageRead` uniquement pour les formes de lecture admises. Un ancien pont conserve son échange strict et ne garantit pas la conservation de tous les PDU rejetés.
- Référence logicielle : APK Debug 2.1.0 / versionCode 67 à `129a23675d55c9dbd8cfdb7096c3f6784bb7f567`, [tests Android ciblés réussis](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47431664680). Les modifications ultérieures de rapprochement et d'export ainsi que le nouveau pont Windows doivent être compilés et testés. Pas de recette physique ni de Release publique revendiquée.

### SAE J1979 — identification des moniteurs Mode 06 (05/12/2026)

Les moteurs Kotlin, C# et C++20 reconnaissent 70 identifiants de moniteur CAN historiques de l'annexe D, table D.1, ISO 15031-5:2006 : sondes O2 et chauffage, catalyseur et chauffage, EGR, EVAP, air secondaire, alimentation et ratés d'allumage. Les clés stables (par exemple `misfire-cylinder-1`) sont distinctes du MID, du TID, de l'UASID et du verdict. Les identifiants de pages et les identifiants non documentés restent sans libellé. Ne jamais extrapoler les attributions OEM ni les nouvelles éditions. Référence historique déjà utilisée par le projet : https://studylib.net/doc/25827573/iso-15031-5-2006 (annexe D).

Android : diagnostic texte et rapports dérivés ; Windows : résultat de capture Mode 06 ; Linux : aperçu structuré des rapports Mode 06. Les fichiers sources portables et leurs règles de rejeu restent inchangés. Tester les 256 valeurs possibles, les limites des familles, la conservation du MID brut et l'absence de libellé inventé. L'édition J1979DA_202607 est hors périmètre 2.1.0 ; aucune couverture normative moderne intégrale ni qualification physique revendiquée.

### SAE J1979 — identification des tests Mode 06 (05/12/2026)

Les tables 161–162 de la référence historique ISO 15031-5:2006 §7.6.3.3 définissent douze TID standard. Les moteurs natifs exposent leur classification historique et des clés de test contextualisées : dix paramètres de transition des sondes O2 et deux compteurs de ratés par cylindre (MID A2–AD, UASID 24). Les TID constructeur 80–FE restent bruts, sans inventer leur signification. Les TID non définis en 2006 ne sont pas déclarés réservés dans les éditions modernes. Le libellé et l'unité ne constituent pas un verdict de réussite du moniteur ; zéro compteurs ne prouve pas sa complétion.

La projection est utilisée par le diagnostic Android et ses rapports dérivés, les rapports dérivés Windows et l'aperçu Linux. Les schémas portables de preuve d'acquisition restent inchangés. Tests de familles, contextes contradictoires et limites des espaces TID ajoutés aux trois moteurs. Référence historique : https://studylib.net/doc/25827573/iso-15031-5-2006 (tables 161–162, §7.6.3.4). Les définitions spécifiques GM applicables restent à rapprocher ; J1979DA_202607 est hors périmètre 2.1.0.

### SAE J1979 — conversions UASID supplémentaires (05/12/2026)

Treize définitions supplémentaires de l'annexe E de SAE J1979-DA OCT2011 sont maintenant disponibles dans les moteurs Kotlin, C# et C++20. Les identifiants 3A–41, 87, 99, AD, AE et FC couvrent notamment masse, durée en microsecondes, courant, aire, volume, concentration, pression et masse par course. Référence : SAE J1979-DA OCT2011, tables E58–E65, E72, E80, E85–E86 et E90 (https://www.academia.edu/27708026/2011_List_of_Universal_parameters_pdf). Le document GM GMLAN rev4 confirme notamment les conversions 3C et FC pour des tests d'injection et de suralimentation (https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf).

Les projections supplémentaires portent la référence `SAE-J1979DA:2011-ANNEX-E-ADDITIONS`. Elles enrichissent le diagnostic texte et les rapports dérivés Android, les rapports dérivés Windows et l'aperçu Linux. Les formats de preuve historiques continuent à utiliser leur table 2006 : aucun changement rétroactif du champ `scaled`. Les valeurs brutes restent disponibles, un identifiant non documenté ne reçoit pas de conversion inventée, et la comparaison numérique ne constitue pas un verdict du moniteur. Des tests couvrent les 256 identifiants, les signes et bornes ainsi que la compatibilité des preuves historiques. Aucune couverture intégrale de J1979DA_202607 ni qualification physique revendiquée.

### SAE J1979 — premières correspondances GM GMLAN Mode 06 (05/12/2026)

Le référentiel GM GMLAN rev4, pages 1 et 14–18, a permis d'ajouter 45 triplets exacts MID/TID/UASID couvrant des tests lambda, catalyseur, VVT et EVAP. Source : https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf . Les libellés synthétiques et numéros de notes sont conservés dans les moteurs Kotlin, C# et C++20. Les notes constructeur doivent être vérifiées selon véhicule, moteur et millésime ; notamment la note 16 vise les millésimes 2017 et ultérieurs. Le résultat est une correspondance documentaire, non une qualification d'applicabilité au véhicule. Aucun élargissement implicite à d'autres MID, ni conversion propriétaire inventée. Les associations ambiguës restent non résolues.

Les rapports dérivés Android/Windows comportent `gm_reference_candidate` avec référence, clé, note et `applicability_verified=false`. L'aperçu Linux indique explicitement le caractère candidat. Les formats portables ne changent pas. Les tests ajoutés couvrent la distinction des UASID pour un même MID/TID, les deux bancs VVT, la conservation des notes et le rejet des triples ambigus. Le reste du référentiel GM et la qualification des applications par millésime/moteur restent ouverts.

### SAE J1979 — extension GM Mode 06 : purge, chauffage et air secondaire (05/12/2026)

Les pages 20–24 (numérotation physique du PDF) du référentiel GM GMLAN rev4 ont permis d'ajouter 79 triplets exacts : 16 pour l'EVAP/purge, 48 pour le chauffage des capteurs et les contrôles associés, 12 pour l'air secondaire, 3 pour le calage d'injection. Total catalogue candidat : 124 triplets. Source : https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf . Les variantes de pression, volume, courant, résistance et temps restent distinctes. Les libellés communs aux lignes de différents millésimes ne sélectionnent pas implicitement une variante ; les restrictions de la source doivent toujours être consultées. Les rapports conservent applicability_verified=false. Aucun verdict constructeur, aucune conversion spécifique non documentée ni nouvelle commande ECU. Tests de parité des triplets ajoutés aux trois moteurs ; qualification logicielle du lot et couverture des autres pages encore ouvertes.

### SAE J1979 — GM Mode 06 : injection, suralimentation et post-traitement (05/12/2026)

Les pages physiques 25–28 du PDF GM GMLAN rev4 fournissent 94 triplets supplémentaires (218 au total) : 67 carburant/injection, 15 suralimentation et 12 NOx/SCR. Les identifiants 98/90/84 et 98/97/84 restent exclus en raison de leurs descriptions multiples. Les associations de ratés hybrides/thermiques ne sont pas assimilées à un compteur universel. Deux projections supplémentaires sont limitées aux triplets documentés : UASID 8F = entier signé 16 bits, 1 microseconde/bit ; FB = entier signé 16 bits, 10 kPa/bit. Elles sont présentées dans `gm_reference_scaled` (Android/Windows) et dans l'aperçu Linux, avec applicabilité non vérifiée. Le contrat historique et le champ `additional_scaled_2011` restent inchangés. Source : https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf . Tests des huit cylindres, limites signées, variantes de pression et absence d'extrapolation ajoutés ; validation logicielle du lot à effectuer. Aucun verdict ou essai physique revendiqué.

**Mode 06 GM — MID 07, 21 et 31 (06/12/2026).** Pages physiques 14–15 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=14) : 34 nouveaux triplets exacts pour le capteur aval B2S3, le catalyseur et l'EGR. Les triplets 31/AE/24 et 31/AF/24 restent non résolus (descriptions incompatibles selon la variante). Les doublons documentaires de même signification ne sont pas dédoublés. Le triplet 21/A7/83 contient une incohérence entre plage et résolution dans le document constructeur ; aucune conversion spécifique ni verdict nouveau n'est ajouté. Aucune présomption de support véhicule. Contrôle statique : 574 triplets uniques identiques Kotlin/C#/C++. Tests positifs et négatifs ajoutés ; validation CI en attente.

**Mode 06 GM — complément EGR, VVT et EVAP (06/12/2026).** Pages physiques 16–19 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=16) : 62 nouveaux triplets exacts pour la surveillance EGR haute/basse pression, VVT/VVLR, arbres à cames coulissants et détection de fuites EVAP. Les références 35/D0–D1 et 36/C4–C5 désignent les capteurs de position de manchon, et non les actionneurs. Les références 3C/E0–E4 restent non résolues sans contexte de variante EREV/EVAP ; 39/3B ne fournit pas d'UASID explicite. Les associations génériques et leurs variantes annotées de même signification ne sont pas dédoublées. Aucune nouvelle conversion ni verdict constructeur ; 636 triplets uniques identiques entre Kotlin/C#/C++. Notes 16/19 conservées pour les associations concernées ; applicabilité véhicule non vérifiée. Tests ajoutés, validation CI en attente.

**Mode 06 GM — complément chauffage et NOx (06/12/2026).** Vérification visuelle des pages physiques 20–25 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=20). 15 associations supplémentaires : contrôle du chauffage MID 43 et circuits de mesure NOx MID 41–44. ED/24 désigne explicitement le capteur 3 même pour MID 41 ou 42 ; la ligne répétée 43/ED/24 sous le groupe MID 44 ne justifie pas une association 44/ED/24. 43/D0/11 reste générique car le document comporte des variantes de capteurs. Pas d'extrapolation à MID 45 ou d'autres UASID. 651 triplets uniques identiques entre Kotlin/C#/C++. Notes 16/21 conservées lorsqu'explicites et sans variante générique. Pas de nouvelle conversion ni verdict constructeur, applicabilité véhicule non vérifiée. Tests ajoutés, CI en attente.

**Mode 06 GM — résistance différentielle de chauffage (06/12/2026).** Vérification des pages physiques 20–24 du [référentiel GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=20). Projection GM distincte pour MID 41/42/43/45/46/47, TID D3, UASID 84 : signé 16 bits, 0,001 ohm/bit. La conversion historique UASID 84 reste sans unité (1). Le MID 44/D3/13 est distinct ; pas de projection GM sur les autres UASID 84 (notamment 81/B1/84). Six associations existantes, catalogue inchangé à 651. Tests de limites et de non-extrapolation, aucune qualification physique ou verdict OEM. Les pages 26–33 ont également été relues pour injection/NOx/ratés/DPF ; les variantes ambiguës et les notes de millésime restent à traiter séparément. Validation CI à effectuer.

**Mode 06 GM — ratés, cylindres 9–12 et notes historiques (06/12/2026).** Vérification des pages physiques 31–32 et 34–40 du [référentiel GM GMLAN](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=31). Huit triplets AA–AD/0B–0C/24 ajoutés avec note 16 (millésime 2017+), compteur EWMA et compteur de cycle calculés par le véhicule ; pas de recalcul sur l'hôte. Le décodage SAE générique est conservé. Pour A2–A9, plusieurs variantes partagent les mêmes triplets ; ne pas sélectionner sans contexte. Notes 4 (certains modèles 2005, valeur 0B multipliée par dix), 7 (Solstice/Sky 2007, remappage A3/A4/A5), 13 (hybrides/électriques jusqu'à 2013) et 16 sont distinctes. Les notes 8/9 ne s'étendent pas à la Camaro 2012 ; note 12 avertit que la valeur peut coïncider avec la limite malgré un échec. Notes 17 à 21 : millésimes minimaux 2018 à 2022 respectivement. Aucune correction de valeur ou de cylindre automatique sans contexte vérifié. 659 triplets uniques identiques entre Kotlin/C#/C++. Tests positifs et négatifs ajoutés, CI en attente.

**Mode 06 GM — projections NOx par triplet exact (06/12/2026).** Référentiel [GM GMLAN rev4, pages physiques 2–3, 5–11](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=2) : douze triplets MID 01–04/TID F4,F5,F7/UASID 82 en ppm signés à 0,1/bit. Sept triplets UASID AF ont une projection constructeur distincte : 01/D5 à 0,003052 %/bit ; 02–04/D5 et 02/E1 à 1 %/bit ; 02–03/E0 sans unité à 1/bit. Ces projections informatives ne remplacent pas la conversion normative J1979 ; le brut, la projection SAE et l'applicabilité non vérifiée sont conservés. Les autres triplets AF (VVLR, turbo) et 82 (EGR) restent inchangés. Tests de limites et de non-extrapolation Android/Windows/Linux. Le catalogue reste à 659 références ; la présence d'un TID standard 0B/0C dans la documentation GM ne change pas sa classification SAE ni ne démontre la présence de cylindres 9–12. Aucun verdict ou essai physique. CI à valider.

**Mode 06 Android — cohérence des résultats sélectionnés (06/12/2026).** Les chemins `results` avec source sélectionnée et `addressedResults` appliquent le même contrôle de cohérence par couple TID/UASID. Refus des résultats contradictoires, déduplication des répétitions identiques, conservation des unités distinctes et du comportement brut sans attribution. Régression avec en-têtes physiques et réponses sans en-têtes. Aucun nouveau verdict ni définition normative ; validation groupée requise.

**Mode 06 — cohérence des preuves physiques multi-hôtes (06/12/2026).** Acquisition physique, export et relecture des campagnes sélectionnées appliquent un contrôle commun par TID/UASID ; les contradictions portant sur les valeurs ou limites encodées sont refusées. Les répétitions identiques sont conservées dans les preuves avec leurs index et octets originaux (distinct du dédoublonnage des mesures affichées), les unités différentes restent admises. Les décodeurs génériques hors ligne restent permissifs pour l'analyse brute ; aucun nouveau verdict, schéma ou présomption de support. Borne de certificat Linux 454. Tests positifs/négatifs sur les trois moteurs, CI à valider.

**Mode 06 — campagnes Android générales (06/12/2026).** Les campagnes réseau avec ECU sélectionné et les scans CAN physiques réutilisent la validation projectSelected du moteur natif. Les réponses contradictoires sont conservées en brut mais marquées FAILED, sans projection ni preuve applicative, et arrêtent le scan. Les réponses cohérentes gardent leurs index, y compris les répétitions identiques. Les inventaires de disponibilité et les services autres que Mode 06 sont inchangés. Tests de transport simulé ajoutés ; validation CI requise.

**Mode 06 — campagnes générales des ponts (06/12/2026).** Les scans Windows et Linux d'un calculateur sélectionné interrompent la campagne sur contradiction TID/UASID avec INVALID_MODE06_SELECTED_DATA. Les données brutes invalides restent disponibles, mais les projections sont exclues. Linux conserve le motif de trame malformée distinct et vérifie aussi le résultat positif fourni au sérialiseur. Les répétitions identiques et les UASID différents restent admis, les décodeurs génériques hors ligne sont inchangés. Tests de transport simulé ajoutés ; validation CI requise.

**Mode 06 — firmware CAN sélectionné (06/12/2026).** `classifySelectedCan` complète la classification des nouvelles acquisitions sans modifier le format CJ/1 ni la classification générique historique. Trois frontières protégées : session ISO-TP, application distante de campagne, émission de preuve CJ/1. Une contradiction de valeur ou limite entraîne LinkFault et interdit un résultat positif ; la preuve CJ/1 de défaut ne transporte pas la réponse invalide, conformément à son contrat actuel. Les répétitions identiques et UASID distincts sont acceptés. Tests synthétiques écrits, non exécutés dans ce lot ; qualification physique séparée.

**Mode 01 — alignement des nouvelles acquisitions CAN firmware (06/12/2026).** Les définitions existantes des hôtes pour 5F, 86 et 88 sont reprises au niveau du contrôle de structure sélectionné : largeur exacte, masque de présence PM et cohérence de l'état SCR. Les valeurs 5F inconnues restent brutes, pas de verdict d'émissions. Le statut RAW de CJ/1, le classificateur historique et les acquisitions USB Live raw-only sont inchangés. Tests des 256 valeurs de chacun des octets de code/masque/état, des longueurs et réponses négatives. Gate logiciel non exécuté dans ce lot.

**Mode 01 — PID 65 (06/12/2026).** Le scan physique Android applique désormais le décodeur catégoriel commun comme le scan réseau, sans exception pour les données auxiliaires. Le firmware sélectionné exige deux octets avec bits supérieurs réservés à zéro. Les quatre indicateurs indépendants restent conditionnés par leurs bits de support, aucun état n'est inventé si absent. Réponses malformées conservées côté hôte avec statut FAILED, sans données dérivées ; format CJ/1 historique et capture USB Live brute inchangés. Régressions acquisition et masques écrites, gate final non exécuté.

**Mode 01 — restitution PID 65 dans la recette physique Android (06/12/2026).** Suppression du filtre résiduel excluant 0165 du rapport physique ; la projection catégorielle commune est maintenant exportée dans status_records. Les bits de disponibilité déterminent les champs présents et une réponse invalide ne produit aucune projection. Tests d'acquisition et export JSON enrichis ; aucun changement de schéma, aucun gate final exécuté.

**Mode 01 multi-signaux et Mode 09 étendu — cohérence du rapport physique Android (06/12/2026).** Les objets dérivés retenus sont désormais contrôlés par redécodage complet des octets et égalité avec la projection originale, à l'instar du Mode 09 data. Une divergence de statut, identifiant, contenu ou projection retire uniquement les données dérivées concernées ; la réponse brute est préservée. Régressions JSON écrites sans modification du schéma ni prétention de qualification physique.

**Rapport physique Windows — projections corrélées (06/12/2026).** Les mesures, DTC, inventaires et données applicatives de l'export portable sont redécodés à partir des octets retenus, avec vérification du statut, du Mode 06 sélectionné et des PID catégoriels/multi-signaux connus. Les InfoTypes étendus passent par TryRaw. Les réponses invalides restent brutes sans projection positive. Il ne s'agit pas d'une authentification de la capture. Tests de régression ajoutés ; gate final non exécuté.

**Rapport CAN natif Linux — validation des observations à l'export (07/12/2026).** Le sérialiseur réutilise le classificateur d'acquisition avant toute écriture et contrôle les promotions PASSED (support, VIN, freeze trigger et DTC). Les NRC déclarés sont vérifiés sur les octets. Les réponses FAILED restent exportables sans interprétation positive, même malformées. Les statuts inconnus ou les requêtes mutatrices sont refusés dans cette recette de lecture. Tests de rejet ABI sans octets écrits ajoutés. Pas de modification du format ni de qualification physique ; gate groupé restant.

**Rapport CAN natif Linux — métadonnées agrégées (07/12/2026).** Vérification avant export des compteurs d'observations, inventaires ordonnés et masques annoncés, déclencheur freeze et correspondance des VIN retenus avec les octets. Un résultat complet doit être justifié par les pages terminales des services requis, le trigger et les deux VIN sans échecs. Les interruptions avant une première page gardent l'état partiel sans ID inventé. Régressions sur altération de métadonnées et substitution de VIN ajoutées. Pas d'authentification cryptographique ni de changement de schéma ; gate final non exécuté.

**Rapport CAN natif Linux — exhaustivité des membres (07/12/2026).** L'export vérifie les lectures réellement présentes par rapport à l'inventaire du service : après page terminale, membres annoncés uniques et ordonnés, aucune action Mode 08. La complétude requiert chaque membre applicable et les trois modes DTC, sans confondre le VIN indépendant, le déclencheur freeze et les sélecteurs. Un préfixe incomplet reste exportable. Cinq régressions ABI ajoutées ; qualification logicielle de clôture non exécutée.

**Mode 06 GM — variantes non résolues (07/12/2026).** Vérification directe des pages physiques 26–33 du [PDF GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf#page=26). Les 18 triplets 98/90/84, 98/97/84 et A2–A9/0B,0C/24 disposent désormais d'une référence neutre variant-unresolved. Les descriptions alternatives ne sont pas choisies sans contexte applicable ; aucune modification d'unité ou de calcul SAE, aucun changement de namespace. 98/97/84 conserve la note 19 commune. Les autres variantes ne reçoivent pas de note unique trompeuse. Cette présence documentaire ne démontre ni l'applicabilité ni la conformité du véhicule. 677 triplets uniques, identiques statiquement entre les trois moteurs ; tests ajoutés, gate restant.

**Mode 06 GM — complément EGR/EVAP et tests lambda standard (07/12/2026).** 31 nouveaux triplets documentaires : 7 références neutres pour les variantes EGR/EVAP et 24 références exactes pour les tests lambda standard MID 01/05 et 02/06. Source [GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf), pages physiques consultées par extraits. Parité statique de 708 triplets uniques (clé et note) entre les trois moteurs ; aucun changement de calcul SAE, d'applicabilité ou de verdict. Les lignes sans UASID explicite et divergences de notes ne sont pas extrapolées. Régressions positives et négatives écrites, gate non exécuté.

**SocketCAN réseau — fermeture et statut de preuve (07/12/2026).** La fermeture physique est contrôlée avant export de chaque ECU. Une erreur de fermeture rend le scan incomplet et conserve les observations. Au rejeu, une preuve acquise mais interrompue reste NOT_TESTED ; FAILED sans rapport est réservé à PHYSICAL_SCAN_FAILED. Les ECU suivants ne sont pas interrogés. Régressions des combinaisons statut/erreur et de la fermeture écrites, non exécutées.
