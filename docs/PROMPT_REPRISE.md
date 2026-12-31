## 15/12/2026 — reprise après index de navigation VAT et définitions BCM/IPC/ECM

Relire [journal FlexFuel/GDS2/corpus](WORKLOG_2026-12-15_FLEXFUEL_GDS2_CORPUS.md). Sources originales accessibles durant la dernière session, analyses directes Knowledge `01de5007` (odomètre par module), `72406f17` (dispersion BIN OS 12654753), `61bde327` (index navigation). Application `55e03282`, `cbe37556`, `e8af5cab` sur PR #139. Poursuivre les références d'états et la liaison exacte véhicule/module/paramètre ; 257 références E39/E39A Global atteignent Navigation ECU ID, ce n'est pas une identification sur VIN. Ne pas répéter les comptages validés ; pas de test/build avant recette groupée, aucun changement Firebase, nouvelle branche, merge ou publication. Portage natif Windows/Linux restant ; tickets physiques #137/#138/#60/#52 ouverts.

## 15/12/2026 — reprise après répertoire et jointure de définitions VAT (19:55)

Relire [le journal FlexFuel/GDS2/corpus](WORKLOG_2026-12-15_FLEXFUEL_GDS2_CORPUS.md). Les cinq ZIP ont été directement analysés. Rapports Knowledge `94930419` (parents), `243f58de` (répertoire), `226e733c` (jointure des définitions). Application `c960f030`, `e0996e79`, `83d64329` sur PR #139. Ne pas répéter les comptages ; poursuivre la liaison type 17297 aux conditions de variante, identification ECU et preuves de service, recherche BCM/IPC et FlexFuel, corpus firmware. Les candidats 34B2 et 20A3 ne sont pas des DIDs validés : aucune interrogation automatique, écriture ou activation autorisée par la recherche. Portage Windows/Linux non réalisé, pas de test/build ni Firebase, pas de nouvelle branche, merge ou publication.

## 15/12/2026 — reprise prioritaire après analyse des cinq VATBIN originaux

Relire [le journal de travail](WORKLOG_2026-12-15_GDS2_GMLAN.md) et les deux rapports Knowledge pending `99297c68b4ae89474e0a710514ae9c7c6796fdb0` (graphe) et `04d06cfdf6d782c18b33f123336ce185068897df` (catalogue). Les cinq ZIP ont été directement disponibles et analysés lors de cette session ; vérifier leur disponibilité au début de la suivante, ne pas répéter les comptages validés sans raison. Derniers changements applicatifs : `7cf6c355`, `f0403ef4`, `a2eaf2f3`. Reprendre le rattachement des listes aux variantes et aux définitions de lecture, la qualification FlexFuel E39/E39A, et les correctifs matériels #137/#138/#60/#52. Catalogue non encore intégré, portage natif du graphe restant à faire. PR #139 seule, aucun changement Firebase ni fusion ni publication. Recette groupée non exécutée, corpus signé intact.

## 15/12/2026 — reprise GDS2/OpenDash, CAN brut et corpus 2012

Relire en premier [le journal de cette session](WORKLOG_2026-12-15_GDS2_GMLAN.md), puis les preuves Knowledge référencées. Développement poursuivi sur la PR #139 `chore/unified-ci` ; pas de nouvelle branche, aucun changement Firebase, aucune fusion, aucun test de release exécuté. Les preuves GDS2 et les méthodes OpenDash/SH705x restent de la recherche : pas de service de streaming Camaro déclaré qualifié et pas de firmware récupéré par GDS2. Les correctifs et les tests préparés doivent être qualifiés lors de la recette groupée. Conserver les restrictions déjà établies.

## 09/12/2026 — gel des développements et validation groupée J1979 2.1.0

Sur demande du propriétaire de terminer sans élargir continuellement le chantier, arrêter les corrections exploratoires du rejeu et les extensions sans rapport avec un critère bloquant. Le code candidat des dix modes est figé au SHA 37140c434de32bbab498eb70fc74fb8ffd2d6da4. Déclencher le workflow existant PR unit tests via son marqueur dédié sur le commit de qualification (aucune modification du code d'exécution dans ce commit).

Ordre de clôture : (1) compiler et tester les trois hôtes et firmwares sur le même SHA, (2) corriger uniquement les échecs bloquants reproductibles, (3) rapprocher les limites documentaires historiques identifiées et les critères de couverture déjà convenus, (4) obtenir le gate réussi puis le préflight APK exact 2.1.0 et la signature selon AGENTS.md. Ne pas déclarer la clôture sur un workflow ignoré, un simple résultat de compilation ou un test matériel non réalisé. Les PID AD/DB et InfoTypes 14/16/1A/1B/1C restent des lacunes documentaires identifiées, sans encodage inventé ; leur statut au regard du périmètre de livraison doit être explicitement établi avant publication. TID 02/03 restent non exécutables conformément à la décision du 08/12. J1979DA_202607 exclue. Aucune fusion, modification Firebase ou publication dans cette qualification.

## 08/12/2026 — réassemblage Mode 02 CAN physique Android

Le scan Mode 02 CAN sélectionné et ELM avec en-têtes utilise le réassemblage strict pour les PDU 42 complets et les séquences ISO-TP. Les observations sont dérivées des mêmes PDU que la validation d'enveloppe (source, PID, frame 00, largeur), sans modifier les règles du parseur historique. Régression DC sur 41 octets de données : direct, segmenté, groupé, dernier fragment incomplet, bourrage non nul court, autre ECU, NRC, PDU intercalé et numéro de frame différent. Commits 06a8252, 2d740e9, efc53e6 ; tests écrits, non exécutés dans cette intervention. Aucun changement TX ni gate final, aucune fusion ou release. Mode 08 et écarts documentaires restent ouverts.

## 08/12/2026 — acquisition Android des PID longs

Le scan Mode 01 Android utilise maintenant le même réassemblage adressé strict que la console (PDU complet sans PCI, séquences ISO-TP et contrôle du bourrage des trames courtes). Tests de bout en bout sur DC : 41 octets de données, dix compteurs, trames groupées ou séparées, dernier fragment incomplet, autre ECU, NRC et PDU intercalé. Les réponses malformées restent dans le journal brut ; aucune association à un autre ECU. Le parseur historique d'identité ne change pas. Les quatre workflows du précédent SHA 680d9fe sont verts ; nouveaux tests non exécutés. La présentation SAE du 14/01/2025, UN GTR 22, identifie DB comme distance totale du stockage énergétique et le distingue de A6 ; l'encodage exact ne figure pas dans cette présentation. Pas de conversion spéculative DB/AD ni d'intégration au kilométrage. Source : https://wiki.unece.org/download/attachments/265977864/EVE-80-06e%20-%20UN%20GTR%2022%20SAE%20J1979DA%20swappable%20battery.pdf . Pas de clôture prématurée.

## 08/12/2026 — C9/CB et longueurs figées étendues

C9 (huit signaux O2/lambda bancs 1/2 capteurs 5/6) et CB (deux pressions échappement capteur 2) intégrés aux moteurs natifs et à l'admission firmware sélectionnée. Tables secondaires Pelican, révision exacte à confirmer. Les tests de largeur Mode 02 couvrent les extensions C9..DC jusqu'à 41 octets sans transposer les masques Mode 01. Les quatre workflows du précédent SHA 0af4f68 étaient verts ; nouveaux tests non exécutés. Aucun gate intermédiaire ni commande Mode 08.

## 08/12/2026 — six PID D3/D5/D6/D7/D8/DC

Raccordés aux trois décodeurs natifs et à l'admission firmware sélectionnée : distance moteur distincte de l'odomètre A6, pile à combustible, cycles propulsion, doseur DEF B et états, état du calcul de capacité, AECD 21..25 (dix compteurs). Tests écrits des largeurs, échelles et masques, y compris les trames de 41 octets. Source secondaire Pelican, catalogue 2024 déclaré OBDAI. Pas de nouvelle capacité mutatrice, DB non documenté dans Pelican, annexe normative officielle nécessaire. Nouveau lot non validé, aucun gate intermédiaire.

## 08/12/2026 — huit PID EVAP, catalyseur et batterie supplémentaires

CE/CF/D0/D1/D2/D4/D9/DA intégrés aux tables Kotlin/C#/C++ et à l'admission CAN sélectionnée firmware. Sources secondaires Pelican et OBDAI catalogue avril 2024 ; détail et limites dans les recettes. Tests de décodage, masques et longueurs écrits. Les quatre workflows du précédent SHA e248a23 étaient verts ; nouveaux tests non exécutés. Ne pas assimiler cette extension à une certification normative exhaustive. Mode 08 non clos, aucun gate intermédiaire.

## 08/12/2026 — régime et couple des huit moteurs électriques (CC/CD)

Décodage des deux PID CAN Mode 01, 17 octets de données chacun, huit mots signés indépendants du masque de support. Sources secondaires Pelican et OBDAI (catalogue avril 2024 déclaré), voir recettes. Trois moteurs hôtes et admission firmware sélectionnée ; tests des 256 masques, des signes et des longueurs écrits. Les quatre workflows du précédent SHA ea4e640 étaient verts ; nouveaux tests non exécutés. Catalogue complet des extensions et commandes Mode 08 non clos ; pas de gate intermédiaire.

## 08/12/2026 — admission du scan CAN Linux et extensions Mode 09

Le scan CAN courant Linux rejette les CALID, champs de nom ECU et identifiants 0D/0F uniquement composés de blancs/bourrage, après validation structurelle. Le nouveau motif d'échec est recalculé au rejeu ; les anciennes lignes v1 conservent leur contrat historique. Le rejeu inter-hôtes positif exige l'admission live. Tests synthétiques des trois extensions 10/11/12 de l'acquisition au rapport et à son rejeu, cas tronqués et identifiant vide. Les quatre workflows du précédent SHA 852574d étaient verts ; nouveaux tests Linux non exécutés. Aucun changement de commande Mode 08 ni de version d'archive.

## 08/12/2026 — projection Windows des InfoTypes CAN 10/11/12

Le scan CAN sélectionné Windows utilise désormais la validation live Mode 09 pour les types implémentés. Les trois extensions 10/11/12 sont projetées dans l'interface et dans une section facultative du CLI courant, après vérification des bitmaps du même ECU et de la cohérence des répétitions. PortableReport historique inchangé. Tests de scan et de projection ajoutés. Les quatre workflows du précédent SHA 7c7fce9 étaient verts ; nouveaux tests Windows non exécutés. Pas de nouvelle définition normative non vérifiée.

## 08/12/2026 — acquisition Android des InfoTypes CAN 10/11/12

Les deux campagnes Android (scan physique et multi-ECU) utilisent désormais le même catalogue de types décodés que le décodeur Mode 09, et la validation live des identifiants. Les InfoTypes 10/11/12 annoncés ne restent plus de simples réponses RAW sans projection : données exactes, états étendus et export existant sont raccordés. Régression sur les trois types valides et malformés dans les deux parcours ; les anciennes règles de rejeu CJ/1 restent inchangées. Les quatre workflows du précédent SHA e0d0b6d étaient verts ; nouveaux tests non exécutés. La documentation publique confirme que des extensions postérieures existent aussi pour l'EVAP (InfoType 14, EPA Tier 3 2014) et les véhicules électrifiés (InfoTypes 16/1A/1B/1C, Elektor), mais leurs formats complets restent à obtenir. Ne pas inventer les longueurs/formules. Aucun changement de commande Mode 08.

## 08/12/2026 — CALID legacy Windows

Le parcours sélectionné Windows Mode 09 InfoType 04 impose maintenant un nombre de fragments multiple de quatre, comme Android et Linux. Un compteur et une séquence cohérents ne suffisent pas lorsqu'un identifiant de calibration de 16 octets reste tronqué. Tests de 1 à 8 fragments (cas incomplets et deux identifiants complets). Les quatre workflows du précédent SHA 0779aac étaient verts ; nouveaux tests Windows à intégrer au gate groupé. Pas de modification des commandes Mode 08. La recherche sur PID 83 a confirmé que les flags modernes de non-résultat sont déjà implémentés ; référence historique 2011 et catalogue secondaire Pelican divergent quant aux bits hauts, aucune nouvelle modification de ce PID.

## 08/12/2026 — identification Mode 09 non vide en acquisition courante

Les nouveaux parcours dédiés Windows/Linux, la console Android et l'admission CAN sélectionnée firmware rejettent les champs CALID/nom ECU/identification étendue qui ne contiennent que des espaces et du bourrage. Le nom ECU est vérifié à ses offsets fixes, pas au premier tiret rencontré. Les décodeurs hors ligne et le classificateur CJ/1 historique restent inchangés, ainsi que les limites de compteurs existantes. Tests ajoutés ; les quatre workflows du précédent SHA 55dbc38 étaient verts. Nouveau lot non validé, pas de qualification matérielle. Aucun changement de commande Mode 08.

## 08/12/2026 — réassemblage ISO-TP de la console Android

La console Mode 01/09 exploite les réponses adressées regroupées sur une ligne, sépare les ECU et accepte les PDU complets dont l'adaptateur a retiré le PCI au sein d'une réponse mixte. Les trames ISO-TP courtes ne peuvent masquer des octets non nuls derrière la longueur annoncée ; une trame CAN complète conserve son bourrage autorisé. Le mode strict est limité à la console ; les archives et autres consommateurs gardent le comportement précédent. Régressions sur PID 94 long, trames courtes, NRC, mélange de sources et séquences incomplètes. Les quatre workflows de 7dfe78d sont verts ; nouveaux tests non exécutés. Pas de modification des commandes Mode 08 ni de clôture normative.

## 08/12/2026 — corrélation des réponses courtes Mode 01

La console Android conserve les réponses dynamiques valides d'un même ECU, mais ne laisse plus une réponse courte positive masquer un autre PDU malformé, un PID différent ou un NRC de ce même répondant. Les autres ECU sont indépendants ; aucune attribution d'un PDU anonyme à une adresse. Le prompt ELM final est retiré avant admission positive/négative. Régressions sur CAN 11/29 bits, ordre des réponses, sources partielles et prompt. Les quatre workflows du précédent SHA 2645780 sont verts ; nouveaux tests non exécutés. Les sources publiques divergent encore sur A9 et ne suffisent pas à établir le contrat AD des éditions récentes ; pas de nouvelle définition inventée ni de clôture prématurée.

## 08/12/2026 — rattachement inventaire TID 03 et CLI Windows

La projection Windows TID 03 vérifie la chaîne des bitmaps Mode 01 à partir des octets corrélés, écarte les PID non annoncés et arrête la validation au premier bitmap ambigu. Le CLI scan-can courant expose le résultat dérivé facultatif uniquement quand TID 03 est annoncé ; PortableReport et archives desktop inchangés. Linux utilise la locale numérique classique pour le JSON d'inspection. Fixture d'acquisition sélectionnée PID 94 et test de bitmap dupliqué ajoutés ; nouveaux tests hôtes non exécutés. Les quatre workflows ciblés précédents (da486a5) étaient verts. Aucune commande TID 02/03 activée ni qualification OEM.

## 08/12/2026 — projection de surveillance TID 03 Windows et Linux

Le pont Windows réutilise les observations corrélées des campagnes sélectionnées pour présenter l'annonce TID 03 et les états/mesures 94/C6/C8. Linux ajoute cette projection au rapport d'inspection native rejoué, sans changer les captures historiques ni les rapports de comparaison FAP. Tests ajoutés, pas de qualification matérielle ni d'autorisation d'exécution. Les quatre workflows du précédent SHA 13a702a étaient verts ; les nouveaux tests hôtes restent à valider dans le gate groupé.

## 08/12/2026 — projection de surveillance TID 03 Android

Le scan Android relie désormais les observations Mode 01 94/C6/C8 à l'annonce TID 03 dans le bitmap Mode 08 du même répondant. Les états et mesures déjà définis sont décodés sans inférer une réparation, une réinitialisation ou une autorisation ; la projection réutilise la corrélation brute existante de l'évaluation FAP. Interface et export JSON facultatif, sans modification de l'acquisition ni du format de commande. Annexe SAE J1979DA_201110 F1 (p.130) confirme le contrat TID 02 mais laisse les critères OEM au constructeur ; TID 03 reste documentaire d'après le manuel Au 2023. Tests ajoutés, pas de gate final. Les quatre workflows du précédent SHA 6eba785 étaient verts. Raccordement équivalent Windows/Linux et qualification du contrat d'exécution TID 02/03 encore ouverts.

## 08/12/2026 — refus ECU des modes DTC CAN Android

Les modes 03/07/0A conservent désormais la preuve RX d'un NRC terminal correctement encadré par répondant, même lorsqu'un résultat positif contradictoire empêche de valider l'inventaire. Formats PDU, PCI, DLC et prompt ELM couverts ; NRC 00/78, service incorrect, réponse tronquée et bourrage invalide ne sont pas assimilés à un refus final. Régressions écrites ; aucune modification TX, aucun gate final. Les quatre workflows du précédent SHA 6297df7 étaient verts. La réglementation UE confirme la réinitialisation de l'inducement après réparation (règlement 2018/1832, https://eur-lex.europa.eu/legal-content/EN/TXT/?uri=CELEX%3A02018R1832-20181127), sans fournir le contrat exact TID 03 ; aucune activation ajoutée.

## 08/12/2026 — validation des DTC CAN adressés courts Android

Les modes 03/07/0A de la console utilisent le parseur par répondant pour toutes les réponses CAN adressées, y compris les PDU sans PCI. Le compteur CAN est obligatoire, une contradiction ou une réponse invalide ne peut pas être masquée par un autre PDU du même ECU. La compatibilité legacy anonyme et les archives restent inchangées. Tests ajoutés pour 11/29 bits, format PCI ou PDU, contradictions, NRC et résultats partiels. Aucun changement de TX ni de qualification matérielle. Les quatre workflows du précédent SHA 8456b81 étaient verts, pas le gate final.

## 08/12/2026 — validation commune des InfoTypes CAN étendus Linux

Le classificateur natif C++ et le décodeur typé partagent maintenant les mêmes contrôles de longueur, compte et format pour 08/0B/0D/0F/10/11/12. Les InfoTypes inconnus restent bruts ; le contrat historique CJ/1 embarqué reste inchangé. Tests de régression ajoutés, pas de gate global ni d’action véhicule. Les quatre workflows ciblés du SHA précédent 0f4c0fc étaient verts ; ce n’est pas une preuve de compilation du nouveau SHA.

## 08/12/2026 — intégration des InfoTypes CAN 10/11/12

55d09ef : lectures sélectionnées Linux/Windows, inspection hors ligne, validation de scan et export Android. c292dbb : campagnes v2 si les nouveaux types sont annoncés, anciens rapports v1 rejoués avec leur catalogue figé, sélecteur Windows bilingue. Le lot suivant identifie TID03 dans l'inventaire documentaire sans autoriser sa transmission. TID02/03 nécessitent des spécifications OEM vérifiables. Régressions écrites ; ne pas assimiler les quatre workflows ciblés au gate global.

## 08/12/2026 — export et rejeu applicatif des acquisitions legacy strictes

PR #117 : becfc7e relie les captures natives LFR/2 à un rapport applicatif legacy v2 et à son rejeu indépendant. La version v2 exige le marqueur strict dans le plan, une provenance Linux ELM legacy, et contrôle les largeurs de données figées de chaque frame sans contexte live. La version historique v1 et les autres transports gardent leur contrat ; la commande de compatibilité record-legacy-freeze reste en v1. La commande native accepte maintenant l'export historique v2. Le test LFR couvre cinq profils, deux numéros de frame, quatre largeurs, refus de rétrogradation du schéma et démarrage échoué ; le cas ancien PID 01 frame 00 malformé reste non représentable en v1 historique, sans réécriture rétroactive. Tests ajoutés, non exécutés.

## 08/12/2026 — contrôle natif des données figées legacy

PR #117 : LFR/2 lie au format de capture le contrôle des largeurs Mode 02 actuelles (7eee324), sans reclasser les archives LFR/1. La commande native sans export historique utilise LFR/2 ; le parcours explicite de compatibilité historique conserve LFR/1, car son contrat de rejeu est indépendant. Réponse malformée conservée en brut, état FAILED et frame PARTIAL ; aucun contexte moteur actuel appliqué au freeze. Rejeu du préfixe et vérification du journal reconnaissent les deux révisions. Régressions sur cinq profils et quatre longueurs, non exécutées. Le parcours historique reste à auditer pour une future projection stricte versionnée.

## 08/12/2026 — cohérence des délais et des preuves Linux J1979

PR #117 : 61300e6, 00e3b9c, 0c27b86 corrigent les délais stricts et l'invalidation de la session ELM pour les acquisitions legacy freeze, live et scan. Les réponses tardives restent exclues des mesures ; LSR/1 ne conserve le brut tardif que si le budget global est dépassé, sans nouvelle variante de format. e1332c0 journalise les interruptions du planificateur et les horloges invalides dans les parcours legacy (cinq protocoles), sans transmission supplémentaire. c2cd3c4 conserve le prompt CAN ELM tardif comme faute terminale ECR/1, autorise la durée réelle bornée d'une faute sans modifier la règle des réponses positives, et refuse d'envoyer une requête si l'horloge de départ est indisponible. 977d548 convertit les exceptions du planificateur CAN ELM/SocketCAN en annulation rejouable ; ECP/1 accepte le réveil anticipé sans assouplir les délais d'échange ni la cadence vérifiée par le moteur. Tests écrits sur cinq profils legacy et quatre profils CAN, rejet de l'admission d'une mesure tardive, cadence, rejeu et journaux. Dépendances Makefile du nouveau test ECR/1 raccordées. Aucun test ni build lancé, aucune preuve matérielle, aucune modification Firebase, fusion ou release. L'audit de compatibilité des anciens parcours freeze dédiés et les conditions OEM TID02 restent ouverts ; aucune extension de commande mutatrice.

## 08/12/2026 — cohérence des données figées Mode 02 et attribution DTC

PR #117 : a44d18a valide les largeurs connues des PID composés/catégoriels Mode 02 sur Linux CAN natif et campagne legacy courante, sans appliquer la configuration du moteur actuel aux données figées. Le classificateur historique legacy pid_shape reste inchangé ; l'ancienne recette legacy freeze dédiée qui l'utilise reste à auditer (compatibilité des archives). b074ca1 ajoute à l'écran Android une preuve DTC adressée au niveau du code et du service avant d'afficher les conseils GM spécifiques : le VIN et l'adresse de découverte 7E8 ne suffisent plus seuls ; les codes anonymes conservent leur description générique. 2e9d34e applique les largeurs connues des enregistrements figés à l'acquisition CAN sélectionnée des firmwares partagés ESP32-S3/STM32 sans changer classify historique CJ/1 ni les masques sémantiques du Mode 01. ad2f102 mutualise la vérification des largeurs figées Windows CAN et legacy sélectionné/anonyme, y compris les trames complexes ; aucune modification du classificateur historique J1979CampaignSemantics. e6b11ad élargit la régression Linux aux réponses multitrames. Les PID inconnus demeurent bruts ; aucun décodage constructeur ni donnée de contexte figé inventés. Régressions écrites sur les longueurs et l'attribution DTC, non exécutées dans le gate groupé. Workflows ciblés automatiques observés verts sur b074ca1 uniquement, sans preuve de validation globale du dernier SHA. Aucune action véhicule, Firebase, fusion ni publication. Restent audit des chemins freeze historiques/dédiés, catalogue applicable et qualification OEM TID02 avant validation finale 2.1.0.

## 08/12/2026 — inventaire Mode 08 et tests fonctionnels autonomes

PR #117 : 8ce266b ajoute au scan fonctionnel CAN ELM une relance par page d'inventaire Mode 08 sur NO DATA exclusivement, au maximum deux dans le budget monotone existant de 20 s. Les pages 0800/0820/.../08E0 restent les seules commandes générées ; pas de relance NRC, erreur CAN ou actionnement. rawAttempts exporte les essais indépendants, rawResponse reste la réponse retenue. 9acdcfb : continuation des seuls répondants adressés ayant fourni un bitmap valide et annoncé la suite, même si un autre répondant échoue ; l'inventaire global reste incomplet. Les parcours legacy/anonymes et sélectionnés conservent leur arrêt sur page partielle. 2e4febe : écran du scan affiche les répondants PID annoncés non résolus et les DTC anonymes séparément, test d'export Mode 08. ebd80cb : le parcours autonome de tests fonctionnels utilise un snapshot DTC structuré avec protocole négocié et couverture des répondants connus ; les comptes non complets restent non vérifiés, les codes observés ne sont pas effacés ni attribués par supposition. Les tests de régression sont ajoutés, pas encore exécutés dans le gate groupé. Aucune action sur le véhicule, aucun déploiement Firebase, fusion ou release. TID02 demeure en lecture seule faute de conditions constructeur documentées et de qualification ; pas de changement des protections d'écriture. Restent catalogue J1979 applicable, audit et validation finale 2.1.0.

## 08/12/2026 — fiabilisation des acquisitions CAN après retours V49

PR #117 : f86b395 ajoute une relance par PID annoncé retournant exclusivement NO DATA sur scan CAN ELM avec inventaire adressé vérifié, six relances supplémentaires maximum par scan. 51851fe ajoute jusqu'à quatre relances Mode 06 sur NO DATA dans le budget monotone original de 20 s ; les API de lecture autonome et les transports physiques sélectionnés ne changent pas. Pas de relance sur NRC, trame contradictoire, refus, erreur CAN ou flux mixte. Les deux tentatives figurent dans rawLog et les nouveaux tableaux rawAttempts des lectures PID/pages et résultats MID ; rawResponse reste l'échange sélectionné, sans fusion de fragments. 3f51ad6 : les tests fonctionnels conservent les répondants génériques découverts lors du scan complet et exigent la couverture de chaque répondant ayant annoncé le PID ; une réponse partielle conserve son nombre de valeurs mais n'est pas PASS. 0049265 : CAN négocié, réponse DTC anonyme valide malgré ATH1 conservée en anonymousRecords et dans les codes affichés, mais aucune attribution aux ECU et mode toujours incomplet. Les réponses tronquées ou mélangées ne sont pas acceptées. 6742264 : régressions JSON des tentatives et des DTC anonymes. Le plafond de relances est un choix de fiabilité, pas un réglage constructeur. Aucun changement de TX mutateur ni des droits/Firebase. Les tests ajoutés n'ont pas encore été exécutés dans le gate groupé ; les workflows ciblés étaient verts sur cf201b3, pas preuve de validation globale des nouveaux commits. Restent validation matérielle ELM/Mode 08, catalogue J1979 applicable, audit et gate final signé 2.1.0.

## 08/12/2026 — retours physiques Android 2.0.49, corrections sur PR #117

Les exports de recette V49 (Camaro 2012, ELM327 Bluetooth, CAN 11/500) ont été comparés au code courant, sans importer le VIN ni les captures personnelles. Deux répondants OBD 7E8/7EB et 44 PID union ; les PID 06/0B ont répondu lors d'une seconde acquisition, le mode 06 a fourni des résultats partiels, et le mode 08 n'a pas répondu. Aucune qualification de l'ensemble des ECU OEM ni des écritures.

Déjà présents avant ce lot : séparation ISO-TP physique par répondant, traitement des noms ECU avec remplissage NUL par champ, conservation des CALID/CVN incomplets comme non résolus, rapprochement inventaire/scan dans MainViewModel, mode 06/08 adressés et refus explicite ATMA distinct de la capacité OBD. Les captures passives 6/7/8/9 refusées par l'adaptateur ne prouvent ni silence du bus ni panne disque. Pas de contournement de ce refus ni d'inférence d'adresse OEM.

Nouveaux correctifs : 9063049 DTC ELM courts intercalés entre lignes numérotées (Mode 0A), b2faa8c/8459c33 réutilisation Readiness validée dans le même scan et fixture de configuration, 5321ead union des répondants corroborés par inventaire, 6792a6b DTC CAN incomplets lorsque des sources connues ne répondent pas, 1ce74a5 bilan fonctionnel Mode 06 fondé sur données structurées (inventaire complet distinct des résultats partiels), bb8c1a9 relance bornée CALID/CVN/noms ECU incomplets et rejet de contradictions sans fusion de fragments, 2e20613/989f672 relance bornée InfoType étendu et fixture ISO-TP. Les traces d'échanges conservent les deux essais ; seule une réponse indépendante valide peut remplacer la précédente. Les DTC permanents de la capture complète doivent être restitués sans inventer leur attribution dans un flux anonyme. Pas d'effacement ni d'action sur le véhicule.

Tests de régression ajoutés ; certains workflows ciblés étaient verts sur bb8c1a9 (préflight intermédiaire, tests UI V48, owner ESP32 et firmware natif), ce n'est pas le gate global du dernier SHA. Compilation/tests/lint Android et recette matérielle sur version 2.1.0 encore nécessaires. Pas de modification Firebase, de fusion ou de release. Vérifier les PID manquants de manière bornée si les nouveaux essais révèlent des pertes persistantes ; poursuivre catalogue J1979 applicable et conditions OEM TID02.

## 07/12/2026 — validation embarquée PID 01 et inventaires Windows

PR #117 : classifySelectedCan firmware partagé ESP32-S3/STM32 applique la validation sémantique du PID 01 (e8a9da0), sans modifier le classificateur historique CJ/1 ni le contrat live raw-only. Les campagnes CAN sélectionnées refusent le PID 01 malformé ; le contrat Fault existant ne conserve pas le PDU rejeté dans la preuve de campagne (60a2e60). Le décodeur Windows ObdJ1979PidSupport couvre désormais les cinq services d'inventaire CAN 01/02/06/08/09 et est réutilisé par FunctionalScan (8c58dfa), sans élargir les autorisations ou les commandes GUI. Les sélecteurs de continuation restent exclus des identifiants de données interrogés. Régressions écrites : 1 536 configurations PID 01, 3 cas NRC/longueur, 2 campagnes embarquées et 10 240 configurations Windows plus 80 longueurs invalides. Non exécutées avant validation groupée ; aucun binaire firmware produit, ni déploiement, fusion, Firebase ou release. Restent catalogue documenté, audit des autres consommateurs, conditions OEM TID02 et validation finale 2.1.0.

## 07/12/2026 — validation commune des inventaires CAN Linux

PR #117 : j1979_can_classify_read valide les bitmaps des Modes 01/02/06/08/09 avec support_page avant de produire un état RAW (ea60fda). Les longueurs incorrectes et la continuation impossible sur E0 sont rejetées, sans compter les PID de la page invalide. Les acquisitions numériques et raw-only gardent la réponse brute ; l'inspection native live réutilise le classificateur. Le motif d'arrêt des nouveaux enregistrements à page E0 invalide devient INVALID_SUPPORT_BITMAP. Régressions écrites sur 10 240 configurations de pages, 80 longueurs incorrectes et deux parcours live/rejeu (84690da), non exécutées avant validation groupée. Les anciens journaux malformés pourront être reclassés à la relecture. Aucun changement de TX, Firebase, fusion ou release ; restent catalogue documenté, audit des autres consommateurs, conditions OEM TID02 et validation finale 2.1.0.

## 07/12/2026 — validation PID 01 des acquisitions Linux CAN et legacy

PR #117 : le classificateur CAN Linux et la nouvelle admission current_pid_shape des acquisitions legacy réutilisent cd::j1979::readiness (ed9b6e5). Le MIL/compteur DTC conserve toutes ses valeurs, les bits réservés B/C/D sont rejetés selon le type d'allumage. Le contrat structurel pid_shape utilisé pour les archives legacy historiques reste inchangé, ainsi que les formats et les octets capturés. Le rejeu des transcriptions natives d'acquisition applique la règle actuelle : une réponse ancienne contenant des bits réservés peut donc être reclassée invalide. Les acquisitions RAW_ONLY restent distinctes. Tests écrits pour 1 536 configurations de champs par parcours CAN/legacy, NRC et longueur incorrecte, non exécutés avant validation groupée. Aucune modification du TX, Firebase, fusion ou release. Restent audit des consommateurs et catalogue documenté, conditions OEM TID02 et validation finale 2.1.0.

## 07/12/2026 — validation du PID 01 de référence antipollution

PR #117 : Android réutilise la validation du PID 01 dans SafeObdRequestPolicy et le contexte de cycle courant (643c5f1). Windows applique la même règle dans les acquisitions CAN et legacy sélectionnées/anonymes (7eff5b2). Le premier octet MIL/compteur DTC reste intégralement défini ; rejet du bit réservé B7 et des masques réservés C/D selon l'allumage. Les décodeurs d'archives historiques CJ/1 restent inchangés, les observations brutes Android et CAN Windows sont conservées. Linux possède déjà la validation stricte readiness et la distinction historical_readiness ; ses autres consommateurs restent à auditer. Régressions écrites sur 1 536 configurations de champs par moteur Android/Windows et parcours d'acquisition, non exécutées avant validation groupée. Aucune modification du TX, Firebase, fusion ou release. Restent audit des consommateurs, catalogue documenté et conditions OEM TID02 avant validation finale 2.1.0.

## 07/12/2026 — validation commune du cycle courant Mode01 PID 41

PR #117 : Android SafeObdRequestPolicy réutilise ObdJ1979OperatingContext.decodeCycle et Linux known_shape réutilise drive_cycle pour écarter les bits réservés et les longueurs incorrectes (7ed233b). L'absence du PID 01 de référence ne rend pas le PID 41 invalide et ne prouve aucun état de préparation ; les observations Android restent disponibles en brut. Windows contrôlait déjà le cycle dans ses scans legacy et CAN ; le classificateur CAN Linux gardait déjà ce contrôle. Régressions écrites sur 1 536 configurations de champs dans chacun des deux moteurs, en complément des tests console J2534/ELM et accesseur live ; aucune exécution/compilation avant validation groupée. Aucune modification du TX, des droits, de Firebase, fusion ou release. Restent audit des consommateurs, catalogue documenté et conditions OEM TID02 avant validation finale 2.1.0.

## 07/12/2026 — parité sémantique des pages PID et configurations de mesure Android

PR #117 : le validateur Mode01 partagé refuse désormais la continuation impossible sur la dernière page E0 (06dda07, 9263a54) et réutilise ObdJ1979ScalingContext.validConfiguration pour 4F/50 (64c7b6a). Les trois octets réservés du PID 50 doivent être nuls ; les quatre octets de 4F restent utilisables. Console ELM/STN, console physique J2534 et accesseur de mesures live bénéficient du même contrôle ; observations brutes et largeur structurelle inchangées. Tests écrits pour les huit pages et 256 derniers octets, les 256 valeurs des champs de configuration, la parité J2534 et la préservation des octets. Vérification statique : Windows possède déjà les contrôles d'inventaire et de configuration dans ses décodeurs dédiés ; Linux contrôle 4F/50 dans known_shape. Pas de compilation ni exécution des tests avant gate groupé, aucune qualification physique, modification TX, Firebase, fusion ou release. Restent audit des consommateurs, catalogue documenté et conditions OEM TID02 avant validation finale 2.1.0.

## 07/12/2026 — validation sémantique des consommateurs Mode01 J2534 et mesures live Android

PR #117 : la console physique Android J2534 utilise désormais SafeObdRequestPolicy.acceptsMode01Data après contrôle du service, PID et longueur (947bbea). Régressions ciblées 65/B1/C3, parité ELM/STN, conservation des octets via J2534StandardObd.pidData (442e1c1). L'accesseur live CamaroUdsProtocol.parsePidBytes applique le même contrat à la première observation, sans substituer un autre répondant en cas de rejet (04abe5c). parsePidObservations conserve les octets structurés, y compris les champs réservés invalides ; Mode02 et PIDs inconnus restent inchangés. Régressions C3/65, identifiant inconnu, provenance CAN et réponse suivante (c8badf7). Tests écrits, non exécutés avant validation groupée ; aucune qualification physique, modification TX, Firebase, fusion ou release. Restent audit des autres consommateurs et catalogue documenté, conditions OEM TID02 et validation finale 2.1.0.

## 07/12/2026 — niveaux de carburant et surveillance des particules C3/C4/C6

PR #117 : C3 (3 octets, deux niveaux carburant A/B indépendants x100/255 %, masque 03), C4 (8 octets, durée diagnostic particules en secondes et nombre d'occurrences 32 bits non signés), C6 (8 octets, trois durées moteur liées au FAP/reagent/surveillance et quatre états distincts avertissement et trois niveaux d'inducement). Source secondaire https://pelican.clutch.engineering/cars/toyota/bz4x/parameters, champs documentés sur millésime 2023 ; les longueurs et bits réservés sont déduits des positions publiées, C3 diffère des tableaux publics résumés à deux octets. L'annexe SAE officielle reste à confirmer. Aucune assimilation des compteurs C4 à un nombre de régénérations, aucune interprétation du niveau de restriction comme autorisation de régénération. Kotlin/C#/C++ et admission firmware CAN sélectionnée, tests écrits pour masques, états, maximum 32 bits et longueurs. Comparaison statique avant ajout : 107 définitions, 406 champs identiques entre trois tables numériques ; contrôle des dispositions firmware étendues sans écart. Tests non exécutés conformément au regroupement demandé ; archives historiques et mode RAW-only inchangés. Restent catalogue post-2011, conditions OEM TID02 et validation finale.

## 07/12/2026 — admission des consommateurs Android Mode01

PR #117 : SafeObdRequestPolicy.acceptsMode01Data centralise largeur, octets et validité des décodeurs numériques/catégoriels. Console, scans et enregistrements numériques Android utilisent ce contrat ; une réponse malformée peut conserver les octets/source mais ne devient pas eligibleForDecode. Une liste de signaux vide et un PID inconnu restent distincts d'un rejet ; le mode RAW_ONLY de l'enregistreur reste inchangé. Tests écrits pour les champs réservés 65/B1/AC, longueurs AE et préservation de l'enregistrement brut. Pas de compilation ni exécution des tests avant gate groupé, ni modification du transport, droits, archives existantes ou émission ECU. Reste audit consommateurs, catalogue documenté et conditions OEM TID02.

## 07/12/2026 — Mode01 AE et B1

PR #117 : AE, deux pressions de purge EVAP signées (5 octets, bits de support 0/1, /4000 et /500 kPa) ; B1, quatre corrections carburant à allumage par compression (6 octets, bits de support 2..5, x100/128−100 %) et six indicateurs de boucle distincts, support banque 1/2 bits 0/1. Source secondaire https://pelican.clutch.engineering/cars/saej1979/parameters (EVAP_PP/PPW, SHRTFT/LONGFT_CI, FUELSYSx) : numérotation des bits MSB-first convertie vers bits physiques LSB. Masques de support 03/3F déduits des champs publiés ; bits 3 et 7 du second octet B1 non interprétés, pas de règle one-hot inventée. Annexe SAE et date exacte d'introduction non vérifiées : pas de certification. Kotlin/C#/C++ et admission firmware sélectionnée, console Android dérivée des décodeurs. Tests écrits pour les 256 masques et états, bornes signées, longueurs exactes. Pas de compilation/CI intermédiaire, ni émission ECU, ni publication. Reste audit consommateurs et catalogue post-2011, conditions OEM TID02 et validation groupée.

## 07/12/2026 — affichage Mode06 Linux et distinction NRC pending Mode08

PR #117 : raccordement de TEST_IDENTITY_2011 dans la vue Qt Linux, y compris les TID standard non appariés à un MID/UASID, sans modifier les archives. Mode08 : le codec hors ligne distingue désormais NRC 78 (NRC_78_PENDING) d'une réponse malformée, tout en conservant l'issue historique UNCERTAIN. Les 254 NRC finaux non nuls différents de 78 restent REFUSED ; 00, mauvaise longueur ou service différent restent invalides. Kotlin/C#/C++ et tests des 256 NRC pour chaque TID 01/02 et transport CAN/legacy, sans exécution des tests avant gate groupé. Aucune émission, aucun retry automatique, aucune autorisation de régénération, aucun changement de politique TX. TID02 : la préparation documentaire, l'inventaire et l'observation sont implémentés ; l'activation réelle reste conditionnée aux règles OEM attestées, au parcours de consentement et à la qualification physique. Restent vérification consommateurs, définitions PID manquantes, validation groupée et release.

## 07/12/2026 — identification explicite des tests Mode 06 C2

PR #117 : classification documentaire STANDARD_MATCHED / STANDARD_UNMATCHED / MANUFACTURER_DEFINED / RESERVED (INVALID pour identifiants hors domaine), conforme à SAE J1979DA_201110 C2, p.104 (https://doi.org/10.4271/J1979DA_201110). Les TID standard hors MID/UASID attendu deviennent explicitement non appariés, notamment compteurs 0B/0C sur AE–B1 et autres MID non autorisés. Ne pas supprimer ni invalider les mesures brutes, ne pas inventer un défaut ni appliquer de verdict ou d'applicabilité OEM. Android et Windows : annotation console ; Linux : fonction publique du moteur et tests, reste à raccorder à l'affichage natif. Aucun changement de schéma historique/portable. Régression sur tous les MID/TID et quatre UASID témoins (253 952 combinaisons par moteur, hors sélecteurs de pages), tests de console et bornes écrits, non exécutés. Comparaison statique des dispositions Mode01 firmware étendues sans écart avec Kotlin. Aucun merge, CI intermédiaire, release ou matériel. Restent finalisation consommateurs Mode06, TID02 et PID non sourcés, validation groupée.

## 07/12/2026 — validation console Android dérivée des décodeurs

PR #117 : SafeObdRequestPolicy utilise désormais tous les décodeurs Mode01 multicanaux et d'états réellement présents, au lieu de dupliquer une liste de PID récemment ajoutés. Une réponse mixte doit satisfaire les deux décodeurs ; l'absence de capteurs (liste vide valide) ne devient pas une erreur. Les modes autres que 01, les workflows RAW, les autorisations et émissions restent inchangés. Tests écrits : parité sur toutes les définitions et 256 valeurs du premier octet, longueurs/masks ciblés 65,70,1E,8F,C5. Pas de CI intermédiaire, ni qualification physique. Reste AE/B1 et définitions non obtenues, audit autres consommateurs, Mode06, TID02 et validation finale. Pas de fusion ni publication.

## 07/12/2026 — Mode 01 limites de courant HV et pressions carburant

PR #117 : BA (5 octets, pourcentage de puissance disponible et limites de courant continu de charge/décharge signées sur 16 bits, /10 A) et C5 (masque de disponibilité A/B suivi de deux pressions basses sur 16 bits, x79/1000 kPa). Source secondaire Toyota bZ4X 2023 https://pelican.clutch.engineering/cars/toyota/bz4x/parameters, champs et positions détaillées. C5 est implémenté pour la disposition documentée de cinq octets : des tableaux publics résumés indiquent quatre octets, divergence à confirmer avec l'annexe SAE, pas de reconnaissance automatique d'une seconde disposition. Kotlin/C#/C++, admission console Android et acquisition CAN firmware ESP32/STM32. Tests écrits : bornes signées, conservation des valeurs brutes, indépendance A/B, 256 masques et tailles exactes. Pas de CI intermédiaire, ni certification SAE, ni essais physiques. AE/B1 et autres PID insuffisamment documentés restent à résoudre ; audit consommateurs, Mode06, TID02 et validation finale restent ouverts. Aucune fusion, Firebase ou release.

## 07/12/2026 — données haute tension étendues Mode 01

PR #117 : nouveaux PID B3 (puissance de charge mesurée), B7 (5 températures et état thermique), B8 (minutes depuis équilibrage), B9 (tensions min/max cellules), BB/BC/BD (énergies cumulées entrée/sortie et transit), BE (SOH système/packs, 0,4 %/bit), BF/C1 (SOC minimal/maximal recommandé), C2 (capacité de décharge). Champs système distincts des packs A..H ; aucune somme, extrapolation de diagnostic, action de charge ou programmation. Les compteurs 32 bits restent non signés. Sources secondaires consultées : https://pelican.clutch.engineering/cars/saej1979/parameters et https://pelican.clutch.engineering/cars/toyota/bz4x/parameters (2023), B3 également https://obdai.app/support/does-obdai-work-with-hybrid-and-electric-vehicles/ (référence J1979DA avril 2024). Les positions de support Pelican sont numérotées MSB-first : pack A bit physique 0, H bit 7. Conversion/longueur issues de ces descriptions, non certification SAE ; B7 masque 0x3f et largeur 7 déduits des champs publiés. Kotlin/C#/C++ et admission firmware sélectionnée, console Android, régressions écrites pour chaque pack, maximum non signé, tailles, températures, états. Aucune CI intermédiaire ni validation matérielle. Restent AE/B1/BA et autres définitions historiques suffisamment sourcées, audit des consommateurs, Mode06, TID02 et validation finale. Pas de fusion, Firebase ou release.

## 07/12/2026 — admission firmware des nouveaux PID Mode 01

PR #117 : mise à jour de la couche commune ESP32/STM32 J1979ReadEvidence : 21 nouvelles dispositions de réponse CAN sélectionnée (longueur et masque exactement alignés sur les trois hôtes), refus du couple de friction 8E négatif, extension du masque NOx 83 pour les indicateurs no-result. Les nouveaux enregistrements restent RAW, sans calcul ni certification firmware ; les anciens enregistrements RAW restent rejouables, le seul élargissement de la classification historique concerne les bits supérieurs 83 désormais documentés. Les échanges Mode02, legacy et live raw-only restent inchangés. Tests écrits : 256 masques par disposition, tailles incorrectes, NRC/pending, préservation de la sémantique historique, 256 valeurs 8E. Pas de compilation ni CI intermédiaire, aucune qualification ECU/matériel. Restent audit des consommateurs, AE/B1/B3/B7 et autres données documentées, Mode06, TID02 et gate groupé. Aucune fusion, Firebase ou release.

## 07/12/2026 — Mode 01 EGR et batterie haute tension

PR #117 : B0 (débit massique EGR A/B, 5 octets), B2 (SOH traction en %, 1 octet), B4/B5/B6 (température, courant et tension HV agrégés et jusqu'à huit packs A..H, 10/19/19 octets). Données indépendantes des packs selon masque, aucune somme des mesures ni extrapolation de SOH ou SOC. Kotlin/C#/C++ et admission console Android, tests écrits pour les masques et longueurs, 256 valeurs SOH. Sources secondaires consultées : Ford Escape 2023 https://pelican.clutch.engineering/cars/ford/escape/parameters ; Subaru Crosstrek 2021 https://pelican.clutch.engineering/cars/subaru/crosstrek/parameters ; Toyota bZ4X 2023 https://pelican.clutch.engineering/cars/toyota/bz4x/parameters ; catalogue https://pelican.clutch.engineering/cars/saej1979. Annexe SAE complète non obtenue : largeur et conversion des champs agrégés à confirmer formellement ; pas de certification. Restent AE, B1/B3/B7 et autres données documentées antérieures à juillet 2026, audit consommateurs/firmware, Mode06, TID02 et validation groupée. Aucune CI intermédiaire, fusion, Firebase, publication ou recette physique.

## 07/12/2026 — extensions Mode 01, carburants alternatifs, doseur DEF, air frais

PR #117 : ajout des PID AB (5 mesures : pression rail /32 kPa, température rail -40 °C, pression réservoir /8 kPa, pression large kPa, température réservoir x2-256 °C ; 9 octets, support bits 0..4), AC (mode doseur DEF A, débit maximal /10000 x3 kg/h ; 4 octets, support bits 0..1), AF (débit d'air frais demandé /20 kg/h, 2 octets). Mode AC : OFF=0, 1..253 codes constructeur sans interprétation inventée, 254 erreur sans dosage, 255 indisponible, jamais une valeur mesurée. Trois moteurs Kotlin/C#/C++, console Android, tests écrits (support indépendant, 256 codes AC, longueurs, réservés). Références secondaires effectivement consultées : https://pelican.clutch.engineering/cars/subaru/crosstrek/parameters (AB/AC, millésime 2021) et https://pelican.clutch.engineering/cars/ford/escape/parameters (AF, 2023) ; annexe SAE complète non obtenue. AE identifié mais disposition et conversions non vérifiées : ne pas inventer. Pas de CI intermédiaire, d'écriture ECU, de fusion, de Firebase ni de release. Restent AE et autres PID antérieurs à juillet 2026, audit consommateurs/firmware, Mode06, TID02 et validation groupée.

## 07/12/2026 — extensions Mode 01, DEF, EVAP et limite déclarée

PR #117 : nouveaux PID 9B (concentration DEF, température, niveau et état du fluide ; forme 4 octets), A3 (quatre pressions EVAP signées, deux étendues par circuit, état de fermeture distinct) et AA (limite actuelle de vitesse déclarée, un octet en km/h, lecture seule et non limite réglementaire). Trois moteurs Kotlin/C#/C++ et validation console Android, tests écrits non exécutés. Sources secondaires : Ford Mondeo 2019 https://pelican.clutch.engineering/cars/ford/mondeo/parameters ; Ford F-150 2021 https://pelican.clutch.engineering/cars/ford/f-150/parameters ; Subaru Crosstrek 2021 https://pelican.clutch.engineering/cars/subaru/crosstrek/parameters ; longueur 9B et A3 corroborée par tableau public OBD-II PIDs, autres longueurs non extrapolées. Annexe SAE complète non obtenue, notamment variantes éventuelles 9B à vérifier ; pas de certification. Aucun déclenchement EVAP ou changement de limite. Restent AB, AC, AE et autres PID, consommateurs/firmware, Mode06, TID02 et validation logicielle. Aucune fusion, Firebase, publication ou recette physique.

## 07/12/2026 — cohérence NOx PID 83

PR #117 : mise à jour des trois moteurs Kotlin/C#/C++ pour traiter les bits 4..7 du PID 83 comme indicateurs de résultat indisponible des quatre capteurs NOx, conformément aux descriptions postérieures à 2011 du catalogue secondaire Pelican (https://pelican.clutch.engineering/cars/saej1979), cohérentes avec A1/A7/A8. Le support (bits 0..3) reste distinct ; une valeur de zéro n'est pas assimilée à une indisponibilité, et le comportement des enregistrements historiques aux bits hauts nuls est préservé. Les états et mesures sont exposés séparément ; contrôle console Android aligné. Régressions sur les 256 masques et longueurs invalides ajoutées ; non exécutées avant gate groupé. Annexe SAE récente complète non obtenue : mapping post-2011 à confirmer formellement, pas de certification. Reste 9B, A3, AA, AB, AC, AE et autres PID documentés, audit consommateurs/firmware, Mode06, TID02 et validation logicielle. Aucune fusion, Firebase, publication ou recette physique.

## 07/12/2026 — extensions Mode 01 après 2011, lot 1

PR #117, départ 21ca87a : 10 nouveaux PID dans les trois moteurs Kotlin/C#/C++ (a44d6de, 96734e3, 9c422e7, 6f1f40b, 091a888, 762b961) : 9A tension/courant batterie hybride, 9D deux débits carburant massiques, 9E débit échappement, 9F utilisation A/B par banc, A1 NOx corrigé 1/2, A2 débit cylindre, A4 code rapport et ratio, A5 dosage DEF et consommation cycle, A7/A8 NOx brut/corrigé capteurs 3/4. États 9A/A1/A7/A8 (f453699, 52d4912, 0531949), no-result NOx distinct du zéro mesuré. Console Android (3d0baca), tests 148a5bd/4d8086c/1c92990/f7ccb3b/95d8f80/de9511f non exécutés. Comparaison statique à de9511f : 81 tables multicanaux identiques, 30 nouveaux champs numériques potentiels. Sources secondaires CSS Electronics, Pelican (Kia 2018, Silverado/F-150 2021, Dacia 2021–2025) référencées dans PROTOCOL_FUNCTIONAL_RECIPES.md (2647504). Annexe SAE 2017/2024 complète non obtenue : ne pas prétendre certification ni exhaustivité, vérifier masques/ranges, notamment A5 plage encodée vs 100 %. Reste à compléter 9B, A3, AA, AB, AC, AE et autres définitions documentées avant juillet 2026 ; auditer les changements de sémantique du PID 83 (no-result), les consommateurs et firmware, Mode06 puis TID02 avec conditions OEM attestées et validation groupée. Aucune fusion, Firebase, publication ou recette physique.

## 07/12/2026 — audit historique Mode 01 et corrections effectives

PR #117, départ deb18cf. Rapprochement statique : les 146 identifiants de données SAE J1979DA_201110 (01..94 hors 02 et sélecteurs 20/40/60/80, plus 98/99/9C) sont présents dans les familles scalaire, multicanal, état et contexte Kotlin/C#/C++. PID 02 déclencheur du Mode 02 ; pages de disponibilité distinctes. Source DOI 10.4271/J1979DA_201110, copie consultée notamment pp.8, 35–36, 90, 99–102. Les 71 tables multicanaux sont identiques (largeurs, masques, champs, formules, sentinelles) par comparaison statique des trois sources. Pas de preuve exhaustive des conversions ou consommateurs, ni des éditions ultérieures. Aucun identifiant manquant pour cet ensemble historique précis. PID 8E B121 : rejet couple de friction négatif (octet <125) Kotlin 5908073, C# e350057, C++ e77d0e2 et console Android 14cca89 ; tests sur 256 octets et troncatures 2ee82b1/377f991/d14d5e7/16b5e6e. Windows console : longueurs 41/4F/50 dans réponses multi-PID, validation configuration 4F/50 et réservés PID50, 6f76091 + test 169af9e. Régression inventaire Android 40793f3. Documentation 3301cc5. Tests non exécutés conformément au gate groupé. Suite prioritaire : établir l'inventaire exact des ajouts postérieurs à 2011 documentés et réellement applicables (hors juillet 2026), corriger écarts, puis audit Mode06, TID02 avec conditions OEM attestées, raccordement firmware et validation exacte. Ne plus étendre les comparaisons FAP hors ligne. Aucune fusion, Firebase, publication ou recette physique.

## 07/12/2026 — import des archives FAP Android physiques dans Windows/Linux

PR #117 : ObdJ1979AndroidDpfArchive (1c4a1b9, 45ccb92) et raccordement ObdJ1979DpfReportComparison (93fb5be) sous Windows ; inspect_android_dpf dans inspect_dpf_archive Linux (80b90ed). Les deux ponts acceptent le schéma camarodiag-obd-scan-v1 pour le sous-ensemble CAN physique explicitement sélectionné, PDU assemblés hexadécimaux canoniques, sans ELM ni projection USB native. Rejeu des inventaires 01/08 à partir du rawLog, comparaison des projections par ECU, VIN brut indépendant, pages Mode 08 et lectures FAP admissibles ; refus des mutations, relevés simulés, inventaires incomplets, doublons et réponses ambiguës. Adresse TX standard déduite du RX, jamais prétendue enregistrée ; paire indépendante contrôlée par CLI, débit inconnu. Rejeu de projection FAP seulement, pas certification de campagne complète ni de provenance. Comparaisons Android/Windows/Linux et export des limites intégrés ; interface et aide (340e4a0, 3f84ed4, 685b268, 7ac272d, 7e21b91, 149959f). Tests C# 8b9cd3b, C++ 69c09fa, non exécutés. Documentation 71c054b. Les trois familles de fichiers sont désormais lisibles sur les trois plateformes pour ce sous-ensemble ; l'ELM Android multirépondant reste exclu des imports Windows/Linux. Ne pas étendre indéfiniment le chantier de comparaison documentaire : priorité restante à l'audit historique J1979, aux conditions OEM et à la recette d'exécution TID 02, à la validation logicielle exacte et à l'APK 2.1.0. Aucun déploiement Firebase, fusion, publication ou recette physique.

## 07/12/2026 — import interplateforme des rapports FAP sous Android

PR #117 : ObdDpfDesktopReplay (89ad54c) rejoue les séquences physiques CAN Windows/Linux sur Kotlin, vérifie le VIN initial/final, la paire CAN 11/29 bits, la chaîne des inventaires 01/02/06/08/09, l'ordre des membres et les enveloppes positives, refuse les mutations et recalcule la projection FAP. ObdDpfArchiveJson (1079324) reconnaît les trois schémas d'archives, conserve les empreintes des fichiers/transcripts et leurs métadonnées propres ; comparaison mixte sur VIN et répondant communs, rejet d'un conflit de paire ou de débit déclaré, sans inventer le TX Android ou le débit Linux absents. L'import Android natif et ses contrôles restent inchangés. UI FR/EN actualisée (8d7824e, 6425958), sans connexion OBD ; aucun droit TX ni certification de provenance, de chronologie, de réussite ou de captures physiques distinctes. Les rapports étrangers sont admis uniquement complets et positifs, et le rejeu ne certifie pas tous leurs champs dérivés. Tests 22654b9, 4108093, 6600171 pour Windows/Linux et Android natif/ELM, deux ordres, identités/paires/protocoles et mutations ; non exécutés. Documentation e5125e3. Android importe maintenant les trois formats ; Windows et Linux importent les deux formats de bureau, mais pas les exports Android. Aucun nouveau format d'entrée ni changement des rapports existants. Restent audit historique, conditions OEM et recette d'exécution TID 02, validation exacte et APK 2.1.0 ; interopérabilité inverse des fichiers Android à terminer si retenue. Aucun déploiement Firebase, fusion, publication ou recette physique.

## 07/12/2026 — interopérabilité des archives FAP Windows/Linux

PR #117 : Windows accepte les rapports Linux natifs dans ObdJ1979DpfReportComparison (8dee90d, 2b22657) ; Linux accepte les exports Windows desktop dans inspect_dpf_archive (413e440, 9af4208, 7c106dd, 5755c0e, 0235b00), uniquement dans le parcours de comparaison FAP, sans affaiblir inspect_native_plan. Import étranger : séquence complète, réponses positives PASSED/RAW redécodées localement, inventaires complets, VIN indépendant initial/final, paire physique commune, champs de durée bornés. Les deux moteurs rejettent le même transcript réexporté sous un autre format et les deux profils CAN déclarés incompatibles. Le débit absent des exports Linux n'est pas inventé : protocoles déclarés et limites d'authenticité/chronologie/provenance sont explicites ; aucun droit TX. Les projections sérialisées Linux natives sont vérifiées par l'inspecteur Linux existant ; les projections étrangères ne sont pas certifiées. CLI existante commune et UI des deux ponts, documentation FR/EN (8bbdac2, c389ed7, 61e0df2, 444edd3, 07ca6df, 538fe24). Tests croisés C++ et C# (fb4f99d, fdae082), non exécutés : deux formats, deux ordres, refus doublons, VIN/paires/profils incompatibles, réponse négative, campagne incomplète. Android conserve son import natif mais n'accepte pas encore les deux formats de bureau. Restent interopérabilité Android, audit historique J1979, conditions OEM et recette d'exécution TID 02, validation logicielle exacte et APK 2.1.0. Aucun déploiement Firebase, fusion, publication ou recette physique.

## 07/12/2026 — import et comparaison FAP hors ligne Android

PR #117 : moteur ObdDpfArchiveReplay (c2bc876, bf2b0d0, 6f98d16) reconstruit les inventaires 01/08 à partir du rawLog, écarte la découverte fonctionnelle initiale avant ATDPN, vérifie les chaînes de continuation, l'égalité des cartes par répondant, les pages Mode 08, les réponses VIN et la cohérence des lectures FAP retenues. Le VIN indépendant est obligatoire ; les adresses CAN étendues réservées et incohérences de largeur du protocole ELM sont rejetées. ObdDpfArchiveJson (686192a, bb1a2b8) lit les exports camarodiag-obd-scan-v1 bornés à 16 Mio, refuse simulation, inventaire incomplet, relevé USB natif non projeté, et réexport d'un journal identique ; ignore les résultats FAP dérivés archivés. Deux SHA-256 de fichiers et de journaux, projections et transitions par répondant dans l'export camarodiag-j1979-dpf-android-comparison-v1. UI Android (3694ba4, eb756dc, 075bd22, a6b2c86) depuis le scan OBD sans connexion, saisie VIN, sélection des deux sources via SAF, validation JSON stricte sans doublons/profondeur excessive, relecture des sources avant export, FR/EN, largeur pleine. L'atomicité d'écriture dépend du fournisseur SAF, aucune preuve d'authenticité/chronologie ou permission TX ; le rejeu Android porte sur les preuves FAP et inventaires, pas l'intégralité de la séquence du scan. Pour un PDU physique assemblé l'adresse est déclarée, le débit non attesté. Tests 9763cf9/829487e : fixtures ELM et physiques, 11/29 bits, VIN et inventaires, mutations, export, relecture, statut dérivé falsifié ; non exécutés. Recette 069282c. Comparaison de fichiers désormais implémentée sur les trois plateformes mais formats d'entrée distincts. Restent interopérabilité éventuelle des formats, audit historique, conditions OEM et recette d'exécution TID 02, validation logicielle exacte et APK 2.1.0. Aucun déploiement Firebase, fusion, publication ou recette physique.

## 07/12/2026 — comparaison hors ligne des exports FAP Windows

PR #117 : nouveau moteur ObdJ1979DpfReportComparison (da04742) pour les exports graphiques Windows camarodiag-functional-j1979-can-v1, bornés à 32 Mio, JSON sans clés dupliquées, VIN indépendant et paire CAN réglementaire. Rejeu de la recette en mémoire à partir des PDU archivés, ordre/requêtes/réponses/statuts contrôlés, refus d'un scan incomplet, d'un inventaire 01/08 incomplet, d'une mutation ou d'une identité finale non corroborée. Deux archives doivent avoir le même profil/paire/VIN et des échanges distincts. UI privée FR/EN (46c1161, 5b25d7b, c664a2d, 08d276d, 4a66521), sans connexion adaptateur. CLI de même syntaxe que Linux --compare-j1979-dpf-reports TX RX VIN FIRST.json SECOND.json COMPARISON.json (29c1c61, b105fe7, aide 08c6b07/b9c7bf4), impose la paire indépendante. Les formats d'entrée Windows et Linux restent distincts. Export atomique sans remplacement, deux SHA-256 et relecture sources avant publication (6ba5bad). Tests 608df8d et 195322e : séquence, identité, contexte, mutations, statuts, doublons, CLI et intégrité ; non exécutés avant gate groupé. Documentation bc86cb9. Le rejeu Windows ne certifie pas tous les champs dérivés archivés, l'authenticité, la chronologie ni la réussite/causalité de régénération. Android : import de deux fichiers à intégrer ; comparaison en mémoire existante conservée. TID 02 actif, conditions OEM, audit historique et gate restent ouverts. Aucune fusion, Firebase, recette physique ou publication.

## 07/12/2026 — comparaison FAP dans les interfaces Android et Windows

PR #117 : Android dispose d'une référence de scan temporaire, propre à l'écran/compte/véhicule sélectionné, et compare un nouveau relevé par VIN observé, protocole et répondant communs, sans persistance des privilèges ni besoin de connexion OBD pour comparer les données retenues. Exclusion des rapports simulés/USB sans projection compatible, des inventaires incomplets et de toute identité anonyme, contradictoire ou attribuée à un autre ECU. Lorsque TID 02 est effectivement annoncé sur ELM avec en-têtes et que le VIN n'est pas encore attribué, une seule confirmation VIN adressée est demandée ; un conflit rend le VIN non exploitable. Windows compare deux scans consécutifs de la même autorisation, sur même adaptateur, protocole, paire CAN et VIN de référence revérifié avant/après les deux campagnes ; une campagne partielle ou sans identité ne produit pas de transition. Messages français/anglais, contrôles Android pleine largeur. APIs et UI a75a694, 2e166bb, f58b8b2, ccbe60a, 21f78e4, 20f636c, e088b96 ; régressions ab31368, 21f2059, fd93074, c4c1969. Recette actualisée 91857a8. Les comparaisons Android/Windows restent en mémoire, pas d'import de deux rapports ni rejeu de fichiers comme Linux. Aucune preuve de causalité, de réussite ou de fin de régénération, aucune permission TID 02. Tests écrits, non exécutés avant validation groupée ; audit historique, conditions OEM et recette d'exécution TID 02 encore ouverts. Aucune fusion, modification Firebase, publication ou recette physique.

## 07/12/2026 — comparaison de deux observations FAP

PR #117 : API native de comparaison Kotlin/C#/C++ (3b6d8e0, 0d4b02c, b5323da), avec états OBSERVED_INACTIVE_TO_ACTIVE, OBSERVED_ACTIVE_TO_INACTIVE, NO_OBSERVED_STATE_CHANGE, FUEL_TYPE_CHANGED et INSUFFICIENT_EVIDENCE. Le pont Linux rejoue deux rapports CAN natifs distincts avec VIN et paire indépendants communs (ff5e7e2, cd6f251) ; refuse les rapports canoniques identiques et le contexte incohérent, ne conclut pas sur une campagne partielle. Nouvelle commande --compare-j1979-dpf-reports TX RX VIN FIRST.json SECOND.json COMPARISON.json (7f5618d) et action Qt (87f789f) ; deux SHA-256, contrôle de stabilité des sources et export sans écrasement. L'ordre est fourni par l'utilisateur, non attesté ; aucune preuve de causalité, de réussite ou de fin de régénération, aucune permission TX. Les interfaces Android/Windows ne proposent pas encore la comparaison de deux fichiers ; leur API est prête. Tests de comparaison, contexte, paramètres Qt et cas négatifs ajoutés (38fcc98, 4644a71, d73e625, b606cf8) ; non exécutés avant validation groupée. Recette documentée (2af012b). TID 02 actif, conditions OEM, audit historique restant et gate logiciel toujours ouverts. Aucune fusion, modification Firebase, publication ou recette physique.

## 07/12/2026 — codec natif commun Mode 08 F1

PR #117 : vérification directe de SAE J1979-DA OCT2011, annexe F, table F1, page 130 ([document](https://zpost.com/forums/attachment.php?attachmentid=1460101&d=1468796937)). Les moteurs Kotlin, C# et C++ disposent maintenant d'un encodeur de PDU pour les deux TID documentés et d'un classificateur d'échange qui valide la requête originale (service, TID, longueur, remplissage legacy), avant de décoder la réponse. Les TID réservés ne produisent pas de requête standard. Réutilisation de l'encodeur dans les parcours EVAP CAN Android et legacy Android/Windows/Linux ; la recette CAN Windows utilise le codec pour ses preuves d'échange, son callback de transmission approuvé reste inchangé. Aucun élargissement de la politique TX, aucun changement de consentement ou d'adressage. La construction hors ligne du PDU TID 02 n'autorise pas son émission : les critères OEM d'admission, de démarrage et d'arrêt ainsi que la recette physique restent à établir. Tests natifs couvrant toutes les valeurs TID, mauvais format CAN/legacy, mauvais service, octet supplémentaire, remplissage non nul, réponse corrélée, ajoutés aux commits bbd5da1, c866f74, f88bd8c. Non exécutés avant validation groupée ; aucune fusion, Firebase, recette matérielle ni publication. Le catalogue GM reste à 708 triplets.

## 07/12/2026 — références GM Mode 06 sans triplet résolu

PR #117 : rapprochement direct du [PDF GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf), pages physiques 18, 20, 34 et 35. La ligne MID 39/TID 3B ne publie ni UASID ni conversion ; la note 2 vise les Cadillac XLR/SRX 4.6 VIN A de 2004 et signale un test non supporté avec valeurs invalides. La ligne 3D/C6/11 renvoie à la note 5, mais son texte mentionne 3D/6C pour la Buick Lucerne 3.8 VIN 2 de 2007 : incohérence documentaire conservée, aucun remappage ni verdict automatique à partir de P0446. Les trois moteurs exposent séparément les avertissements MID/TID `UASID_NOT_PUBLISHED` et `NOTE_TID_MISMATCH`, uniquement documentaires ; console Android/Windows et vue Linux les restituent avec la note et l'applicabilité non vérifiée. Le catalogue exact de 708 triplets et la conversion SAE restent inchangés ; aucune nouvelle conversion GM. Commits de code 8277894, 1a94dfc, e47c3ed, a7cee79, ed55d0c, 90bf2c5 ; régressions e57b1f1, 5924022, 032f54a (256 UASID pour chaque paire, non-extrapolation, préservation de C6). Tests non exécutés avant le gate groupé. Pas de changement de schéma JSON canonique, émission mutatrice, fusion, Firebase, recette physique ou publication. Recette TID 02, audit historique restant et validation groupée ouverts.

## 07/12/2026 — corrélation des bitmaps Modes 01/02 et découverte fonctionnelle Android

PR #117 : `428c025` exige un PDU bitmap unique pour chaque ECU Mode 01 adressé/sélectionné ; une répétition identique ou un bit de continuation E0 interdit ne peut plus être masqué par déduplication ou filtrage. Les pairs valides continuent, avec inventaire incomplet ; l'agrégat Mode 01 anonyme (recette Mach-E) est conservé. Pour Mode 02, les pages bitmap doivent être uniques et valides dans le contexte de la source épinglée, y compris les pages anonymes : une réponse mixte, répétée ou incorrecte ne déclenche pas la continuation, ne produit pas de nouveaux PID et reste brute. Le déclencheur freeze et les mesures ne changent pas. `a9cee8b`/`8fd8b16` appliquent le contrôle par source à la découverte fonctionnelle 0100 : réponse unique, PDU exact, pas d'erreur adaptateur ; les identifiants de requête et observations anonymes ne sont pas promus en ECU. Restauration ELM conservée. Régressions `a760c26` et `885ed77` écrites, non exécutées avant le gate groupé J1979. Aucun changement de format, émission mutatrice, Firebase, fusion, recette physique ou publication. Audit historique et recette TID 02 restent ouverts.

## 07/12/2026 — corrélation des bitmaps Mode 09 Android

PR #117 : `4a7ee59` refuse les répétitions de PDU bitmap par répondant adressé ou sélectionné, même identiques. Les autres répondants valides continuent indépendamment sans certifier l'inventaire global. Les premières pages anonymes multiples CAN/legacy avec continuation restent des observations partielles ; aucune page suivante n'est demandée. Une continuation anonyme multiple reste brute sans nouveaux InfoTypes admis ; une première page terminale anonyme multiple conserve l'agrégat sans attribution. `2bbb124` ajoute les régressions CAN/legacy, répétitions identiques, répondant sélectionné et continuation valide. Les lectures de données et identités Mode 09 ne sont pas modifiées. L'union Mode 01 anonyme, explicitement couverte par la recette Mach-E, est conservée. Tests non exécutés avant le gate groupé J1979 ; pas de fusion, Firebase, recette physique ou publication. Audit historique et recette TID 02 restent ouverts.

## 07/12/2026 — corrélation des bitmaps Modes 05/06 Android

PR #117 : `defc70b` et `f0efd34` exigent un seul PDU bitmap par ECU CAN sélectionné/adressé (répétitions identiques également rejetées). Une première page anonyme mixte avec continuation conserve ses observations partielles mais ne déclenche pas la page suivante ; une continuation anonyme mixte reste brute, sans inventaire admis. La première page terminale anonyme multiple conserve l’agrégat sans identité ECU. Les réponses de mesure Mode 06 et leurs répétitions cohérentes restent inchangées ; les autres répondants adressés valides peuvent poursuivre indépendamment. `71892d0` applique la même règle de pagination aux Modes 05/06 legacy et conserve les données brutes rejetées. Les requêtes de mesure restent limitées aux identifiants effectivement admis. Régressions CAN `4cfdf90` et legacy `2e85ef7` écrites, non exécutées avant le gate groupé J1979 ; pas de fusion, Firebase, publication ou recette physique. Suite : audit historique J1979, recette TID 02 et validation groupée ; aucune autorisation de régénération déduite des observations.

## 07/12/2026 — Mode 08 : ambiguïté des réponses ELM Android

PR #117 : `83edb158cf25ce79f254f04328bafbd01bc67ea6` refuse les PDU bitmap répétés d'un même répondant adressé, sans fusionner les répétitions en une preuve unique. Les autres répondants valides restent visibles, avec inventaire incomplet. Pour CAN sans en-tête et legacy, conserver la première page anonyme comme observations partielles si plusieurs réponses annoncent une continuation ; ne pas poursuivre une chaîne dont les répondants ne sont pas corrélables. Une page de continuation anonyme contenant plusieurs réponses n'est pas admise ; les données brutes restent disponibles. Les réponses terminales de première page anonymes restent des observations agrégées, sans identité ECU ni autorisation de test. `169b108474405d665bc4f9f82aa6dc52c646bda9` ajoute les régressions correspondantes. Compilation/tests non exécutés avant gate groupé J1979 ; aucune nouvelle capacité d'actionnement, aucune fusion, Firebase ou publication. La recette TID 02 et l'audit historique restent ouverts.

## 07/12/2026 — délais de scan, données FAP et inventaire USB natif

PR #117 : `7625bb1` rejette les bitmaps tardifs et impose le PDU corrélé unique pour les données FAP Android ; `713fa0e` mutualise les délais monotones des Modes 05/06/08, avec refus à l'échéance, verrouillage après expiration ou recul d'horloge et conservation des réponses brutes non admises. `3114954` enrichit les trois moteurs avec les signaux documentés des PID 78/79, 7A/7B/7C, 8B et 98/99 déjà décodés : températures, pressions et statistiques de régénération, par calculateur ; l'indicateur normalisé de déclenchement ne représente pas un taux de suie. `7259444` raccorde l'inventaire CU/1 au répondant USB sélectionné et interdit le repli sur l'union des PID si une carte par répondant existe. Pas de nouvelle émission mutatrice, pas de permission de régénération, pas de seuil OEM supposé. Régressions écrites ; build et tests non lancés avant gate groupé. Recette TID 02, audit historique restant et validation matérielle restent ouverts. Aucune fusion, modification Firebase ou publication 2.1.0.

## 07/12/2026 — Mode 08 : préqualification FAP et refus legacy

PR #117 : `4ab62f1` introduit l'évaluation documentaire TID 02 à partir des réponses corrélées 0800, 0151, 018B, 010D et 010C (SAE J1979-DA OCT2011 F1 et B118). `fe2eabd` raccorde le scan et l'export Android par répondant, et la vue de scan Windows. `f7ca8d8` ajoute le rejeu indépendant Linux `--inspect-j1979-dpf-report TX RX VIN REPORT.json ASSESSMENT.json` et son action Qt hors ligne, sans changer le schéma canonique des scans. Aucun de ces chemins n'autorise l'activation TID 02 ; critères de démarrage/arrêt OEM applicables, consentement et transport qualifié restent à établir. `84df3c2` préserve les refus Data A EVAP legacy exacts par source, distincts des NRC, dans les trois moteurs et le rejeu Linux ; compatibilité avec les anciens rapports UNCERTAIN uniquement pour ce sous-ensemble, sans reconnaître un ACK inventé ni changer l'issue globale UNCERTAIN. Aucun retry. Régressions écrites, compilation et tests volontairement non exécutés avant gate groupé ; pas de fusion, Firebase, recette physique ni publication 2.1.0. Suite : compléter l'audit J1979 historique et les recettes applicables restantes, sans supposer de conditions OEM.

## 07/12/2026 — notes GM, identités SAE 2011 et Mode 08

Sur PR #117, quatre lots : `0dfd0a9` rend consultables les 21 notes GM GMLAN rev4, pages physiques 34–40, dans les trois moteurs, sans application automatique aux véhicules ; les 708 triplets et conversions historiques restent inchangés. `f467751` partage le contrat de statut ECU natif entre acquisition réseau, export et rejeu Linux ; FAILED sans rapport réservé à PHYSICAL_SCAN_FAILED, un succès exige un rapport sans erreur et les absences de rapport sont bornées aux motifs prévus. `c1ffd1c5` introduit le catalogue SAE J1979DA_201110 D1 séparé des 70 identités historiques : 86 MID, dont 16 supplémentaires, et contrôle C2 de l'identité TID/UASID ; aucune extrapolation des compteurs de ratés 0B/0C aux cylindres 13–16. `a3d37dc` ajoute la définition F1 des TID 01 et 02 du Mode 08, la classification pure de réponses CAN/legacy et les libellés des inventaires ; le décodeur CAN EVAP existant Android/Windows est raccordé au classificateur commun de chaque moteur sans modifier les autorisations. TID 02 (régénération FAP) identifié, **recette d'exécution non implémentée** ; conditions OEM et consentement distinct à établir, aucune émission à partir d'un inventaire. Les réponses acquittées ne démontrent ni achèvement, ni réussite fonctionnelle. Régressions écrites, non exécutées volontairement, compilation et gate groupé restent à faire ; pas de fusion, Firebase, recette physique ou release. Suite : compléter l'audit J1979 classique, notamment recettes Mode 08 applicables et rapprochement historique restant, puis gate unique.

## 07/12/2026 — rapprochement GM Mode 06 et fermeture de transport Linux

Sur PR #117, ajout de 31 triplets MID/TID/UASID exacts dans les trois moteurs : 7 variantes EGR/EVAP non résolues (31/AE,AF/24 et 3C/E0, E1/0A, E2,E3/FD, E4/2E), puis 24 références GM de tests lambda standard pour MID 01/05 et 02/06. Source : [GM GMLAN rev4](https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf), pages physiques 1–20 consultées par extraits. 708 triplets uniques avec clé et note identiques statiquement entre Kotlin/C#/C++. Aucun changement de conversion, de namespace SAE, ni d’applicabilité véhicule. Les lignes sans UASID explicite et les ambiguïtés de notes restent à rapprocher (notamment 39/3B et note 5). Commits 28b54f1 et 65aea6c. Le scan réseau SocketCAN contrôle également la fermeture avant export, conserve les observations en TRANSPORT_CLOSE_ERROR et refuse au rejeu les incohérences entre statut externe et présence de rapport ; FAILED sans rapport réservé à PHYSICAL_SCAN_FAILED, les autres arrêts sans rapport restent NOT_TESTED (584479d). Régressions écrites sur les trois moteurs et le rejeu Linux, non exécutées. Audit documentaire complet, compilation et gate de clôture restent ouverts ; aucune fusion, release, modification Firebase ou validation physique.

## 07/12/2026 — journaux SCJ sans VIN déclaré et rejeu J1979

Sur la PR #117, le rejeu indépendant reconnaît maintenant l'arrêt terminal INVALID_MODE06_SELECTED_DATA, garde la réponse brute et refuse les échanges ajoutés après l'arrêt (fb9d354). Les scans CAN natifs mono et multi-ECU peuvent enregistrer des journaux SCJ/1 même en découverte VIN brute ; l'en-tête porte une référence vide et les rapports et preuves JSON un VIN déclaré null. Les identités observées restent séparées, aucune identité physique commune ni projection live n'est déduite. Les journaux avec référence existants ne changent pas ; live exige toujours un VIN. Vérification hors ligne via --discover-vin explicite, exclusif de --vin, sur les quatre commandes SCJ/réseau ; raccordement CLI et Qt Linux (d33b2cf, 94c3e4b). Les rapports réseau natifs sans journaux sont désormais contrôlés sur l'interface déclarée commune et la somme des durées internes, avec découverte incluse selon la portée du budget et conservation des preuves en CLOCK_INVALID (b61cb4b). README actualisé, régressions moteur, rejeu, GUI et parseur écrites. Aucun test ni gate volontaire lancé, aucune fusion, Firebase, recette physique ou release. Le chemin scan-can avec projections historiques reste distinct, sans option de journal ajoutée dans ce lot. Poursuivre la couverture J1979 historique et les transports restants avant clôture logicielle.

## 07/12/2026 — arrêt définitif du contexte SocketCAN et délai SCJ/1

Sur la PR #117, la découverte fonctionnelle PID00 transforme désormais toute exception du fournisseur de contexte en annulation définitive pour cette campagne, conserve les trames déjà reçues sans sélectionner de nouveaux ECU et revérifie l'interface et l'échéance juste avant l'émission unique. Le journal SCJ/1 comptabilise le temps de revalidation du contexte après persistance de l'intention et avant dispatch ; un contexte perdu ou une échéance consommée ne provoque aucune émission et l'issue sans dispatch reste journalisée et rejouable. Commits `6c9982e` et `9ba2760`. Quatre cas de régression ajoutés (refus initial, exception initiale, contrôle lent avant dispatch, exception avant dispatch). Aucun changement de format, de fonctions mutatrices, de droits Firebase ni de protocole hors J1979. Tests écrits, non lancés conformément au gate unique de clôture ; aucune qualification physique, fusion ou release effectuée. Reprendre le rapprochement des acquisitions et la couverture historique documentée avant clôture logicielle.

## 07/12/2026 — références GM Mode 06 à variantes historiques non résolues

Comparaison directe des pages physiques 26–33 du PDF GM GMLAN rev4 (https://gsi.ext.gm.com/gmspo/mode6/pdf/GM%20CAN%20mode%20%2406%20data%20final_dm.pdf). Les triplets 98/90/84 et 98/97/84 sont documentés avec des descriptions alternatives ; A2–A9/0B,0C/24 présentent plusieurs contextes (convention historique, hybridation, calcul ECU selon millésime). Ajout de 18 références exactes à clé variant-unresolved dans Kotlin/C#/C++, sans sélection automatique ni changement de conversion. Note 19 commune pour 98/97/84 ; note unique omise lorsque plusieurs notes ou lignes s'appliquent. Aucun verdict ou changement d'applicabilité ; les clés standard SAE restent identiques. Catalogue de 677 triplets uniques vérifié statiquement entre les trois moteurs, régressions écrites. Le rapprochement des pages restantes et des définitions SAE historiques reste ouvert ; aucun gate ou release.

## 07/12/2026 — exhaustivité des lectures de membres Linux

Le contrôle d'export vérifie maintenant que les membres lus proviennent de l'inventaire terminal du même service, sont uniques et ordonnés et que la campagne complète a réellement interrogé tous les membres annoncés applicables (hors sélecteurs et VIN séparé), ainsi que les trois modes DTC. Les inventaires de commandes restent sans actionnement ; Mode 02 exige un déclencheur présent, distinct de la lecture ultérieure éventuelle du PID 02. Les préfixes incomplets peuvent conserver les lectures déjà réalisées sans inventer les suivantes. Cinq régressions ABI supplémentaires : membre omis, dupliqué, non annoncé, avant inventaire, mode DTC omis. Pas de changement de schéma, gate, publication ou fusion. Tests non exécutés explicitement.

## 07/12/2026 — rapprochement des métadonnées agrégées Linux

Le sérialiseur CAN natif vérifie désormais les totaux d'échecs/NRC/délais, les pages et IDs annoncés par service, leurs compteurs, le déclencheur freeze et les VIN initial/final depuis les observations. Les pages hors ordre, après terminal ou après échec sont rejetées. Une campagne interrompue garde son inventaire partiel sans inventer d'ID ; le statut PASSED du trigger initial est distingué d'une lecture RAW du PID 02 comme membre. Une réussite déclarée exige les inventaires requis et deux VIN valides sans échecs. Onze régressions de métadonnées ajoutées, y compris substitution simultanée du VIN de référence et des deux VIN déclarés. Aucun changement de format, gate intermédiaire, merge, Firebase ou release. Les quatre workflows automatiques du lot 8c9d28d ont réussi ; ils ne prouvent pas les nouveaux tests Linux.

## 07/12/2026 — validation des observations positives à la sérialisation Linux

Le sérialiseur CAN natif recontrôle chaque observation positive depuis les octets retenus avant d'écrire le JSON : service autorisé, forme, PID connus, DTC, Mode 06 cohérent, pages support, VIN et freeze trigger. Les promotions PASSED sont réservées aux formes déjà promues par la recette ; NRC terminal et motif doivent correspondre. Les lignes FAILED et délais restent exportables en brut ; les statuts inconnus et requêtes hors périmètre de lecture sont refusés. Régressions ABI de rejet sans sortie ajoutées. Pas de modification du schéma ni prétention d'authentification ; les métadonnées agrégées ne sont pas entièrement rejouées par ce changement. CI du SHA 1c349ce : firmware, ESP32, Android écran et préflight réussis ; validation ciblée Linux de ce nouveau lot à réaliser lors du gate groupé. Pas de merge, Firebase, matériel ou release.

## 06/12/2026 — rapprochement des projections physiques Windows

Le rapport Windows recalcule les observations applicatives DTC, mesures, inventaires et champs portables depuis les octets retenus avec statut corrélé, contrôles Mode 06 sélectionné et PID connus ; les InfoTypes étendus réutilisent TryRaw borné. Les caches de décodage ne sont plus une autorité de rapport. Les données brutes malformées restent présentes, sans projection positive. Tests de cache obsolète, écho de page, statut DTC et export JSON ajoutés. CI automatique du lot 2c42d39 verte pour Android écran, firmware, ESP32 et préflight ; tests de ce nouveau lot non exécutés explicitement. Aucun checkpoint volontaire, aucune fusion ou release ; gate J1979 ouvert.

## 06/12/2026 — corrélation des projections multi-signaux et InfoTypes étendus Android

Le rapport physique recalcule les projections multi-signaux et les InfoTypes étendus à partir des octets et du statut retenus, puis vérifie leur égalité avec le décodage acquis. Un statut incorrect, un PID/InfoType différent, une réponse absente/modifiée ou un objet dérivé altéré ne produit plus de projection. Les données brutes et les autres étapes restent intactes. Tests unitaires et export JSON enrichis ; aucune modification de schéma historique. CI automatique du lot 2190140 verte (Android écran, firmware, ESP32, préflight), nouveaux tests non exécutés explicitement. Aucun merge, Firebase, matériel ou release ; gate final ouvert.

## 06/12/2026 — restitution PID 65 dans le rapport physique Android

Le filtre résiduel 0165 a été retiré de J1979PhysicalScanResult.statusRecords : les mesures catégorielles valides sont désormais exportées, comme dans le scan réseau, sans inventer les états non annoncés. Les réponses rejetées restent absentes des projections. La régression d'acquisition couvre maintenant aussi l'export JSON (masque nul, quatre indicateurs, prise de force seule, réponses invalides). Les workflows automatiques du lot 1127d3f ont réussi pour Android écran, firmware, ESP32 et préflight ; cela ne prouve pas l'exécution de ce test de communication. Aucun checkpoint volontaire, aucune fusion, Firebase ou release. Gate final J1979 encore ouvert.

## 06/12/2026 — validation PID 65 dans le scan physique et le firmware

Suppression de l'exception PID 65 du scan physique Android : le décodeur catégoriel commun contrôle maintenant longueur, support et bits réservés, préserve la réponse en cas de rejet et n'émet aucune projection invalide. Firmware classifySelectedCan : deux octets et nibbles supérieurs réservés, en cohérence avec les définitions Kotlin/C#/C++ existantes. Statut RAW historique et USB Live raw-only inchangés. Tests de transport simulé et de toutes les combinaisons support/état ajoutés. Dernier lot 5F/86/88 : CI Android, firmware, ESP32 et préflight réussies au SHA b2c31bded76d23861727c273654bfe97a71150d0 ; nouveau lot non validé. Aucun checkpoint volontaire, aucune fusion, Firebase, matériel ou publication.

## 06/12/2026 — rapprochement des acquisitions firmware Mode 01

Les trois définitions historiques 5F (exigences d'émissions déclarées), 86 (concentrations PM) et 88 (historique SCR), déjà présentes sur les hôtes, sont contrôlées dans classifySelectedCan : largeur 1/5/13 octets, masque PM 03 et état SCR cohérent avec bits réservés. Statut RAW conservé, y compris les codes 5F inconnus. Le classificateur historique CJ/1 et le parcours USB Live brut restent inchangés. Tests exhaustifs des 256 octets de code/masque/état pour chaque PID, longueurs et NRC ajoutés ; non exécutés sur ce nouveau SHA. Aucun checkpoint volontaire, aucune qualification physique ou publication. J1979 reste en cours.

## 06/12/2026 — validation Mode 06 dans le firmware sélectionné

Le classificateur d'acquisition CAN du firmware, le contrôle du lien applicatif alternatif et le producteur CJ/1 refusent désormais les valeurs ou limites contradictoires pour un TID/UASID identique, sans changer le classificateur générique historique. Répétitions identiques et unités distinctes conservées. En cas de contradiction, arrêt de campagne LinkFault ; le format CJ/1 existant ne conserve pas les octets d'une réponse en état Fault, contrairement aux rapports hôtes. Tests synthétiques ajoutés (valeur, limite, répétitions, unités, écriture de preuve). Pas de lancement volontaire de checkpoint intermédiaire ni de validation matérielle. Gate J1979 final encore ouvert.

## 06/12/2026 — cohérence Mode 06 dans les campagnes générales Windows/Linux

Les recettes CAN sélectionnées des deux ponts refusent les contradictions TID/UASID, arrêtent les échanges, gardent les octets et omettent les projections invalides. Le classificateur Linux conserve le motif INVALID_MODE06_RECORDS pour la trame malformée et ajoute INVALID_MODE06_SELECTED_DATA pour les contradictions ; le sérialiseur refuse un résultat positif incohérent fourni par un appelant. Windows projette les résultats sélectionnés sans changer le décodeur générique. Tests de scans simulés, répétitions identiques et UASID distincts ajoutés. CI à vérifier ; aucun merge, Firebase, matériel ou publication.

## 06/12/2026 — validation Mode 06 dans les campagnes Android générales

Les scans réseau et physiques sélectionnés valident maintenant les réponses Mode 06 de données via projectSelected avant de retenir un résultat positif. Une contradiction TID/UASID stoppe la campagne avec INVALID_MODE06_SELECTED_DATA, conserve la réponse brute et retire la preuve applicative. Les projections dérivées utilisent également projectSelected. Régressions sur acquisition réseau et physique, répétitions identiques et unités distinctes ajoutées ; CI non encore validée. Aucun merge, Firebase, matériel ou publication ; clôture J1979 ouverte.

## 06/12/2026 — cohérence des preuves physiques Mode 06 sur les trois hôtes

Android export et relecture, Windows acquisition/encodage/relecture et Linux acquisition/relecture refusent les valeurs ou limites contradictoires d'un même TID/UASID pour une source sélectionnée. Les répétitions identiques et leurs index sont conservés dans les preuves brutes, les UASID différents restent admis. Les décodeurs hors ligne génériques et schémas de rapport ne changent pas. Tests natifs ajoutés et borne Linux de certificat alignée à 454. CI à vérifier, pas de qualification physique, merge, Firebase ou Release ; clôture J1979 ouverte.

## 06/12/2026 — cohérence des résultats Mode 06 Android par calculateur

La lecture ciblée et l'acquisition avec attribution physique partagent maintenant la validation d'une source unique : les doublons strictement identiques sont dédupliqués, les mesures contradictoires d'un même TID/UASID sont refusées. Des UASID distincts restent autorisés, même TID. La lecture sans attribution conserve les enregistrements bruts et n'invente aucune identité. Tests avec et sans en-tête physique ajoutés ; compilation/CI à vérifier. Catalogue GM inchangé (659), aucun merge, Firebase, matériel ou publication.

## 06/12/2026 — projections GM NOx et périmètre complet confirmé

Le propriétaire confirme la couverture intégrale des définitions SAE J1979 applicables et des extensions GM documentées, sans exclusion sur le nombre de cylindres. Ajout de 19 projections de référence NOx exactes (12 ppm et 7 AF), distinctes du décodage SAE, dans les trois moteurs. Tests limites, brut, non-extrapolation. 659 triplets catalogue inchangés. CI à valider ; clôture J1979 et release non réalisées. Aucun merge, Firebase, matériel.

## 06/12/2026 — rapprochement GM Mode 06, ratés cylindres 9–12

Huit triplets AA–AD/0B–0C/24 documentés pp.31–32 et note 16 (2017+) ajoutés aux trois moteurs et fixtures, soit 659 triplets uniques identiques. Les variantes des cylindres 1–8 et exceptions des notes 4/7/13 restent contextuelles ; aucun remappage ni recalcul sans identification du véhicule. Notes historiques documentées. SAE générique inchangé. CI en attente, aucun merge, publication, Firebase ou matériel ; gate final ouvert.

## 06/12/2026 — projection GM résistance de chauffage

Six triplets D3/84 existants (MID 41/42/43/45/46/47) projetés séparément en ohms signés à 0,001/bit, conversion SAE historique conservée. Tests limites, brut et non-extrapolation ajoutés Android/Windows/Linux. Catalogue inchangé 651. Référence GM pp.20–24. Validation groupée à effectuer, aucun merge, publication, Firebase ou matériel ; gate final ouvert.

## 06/12/2026 — rapprochement GM Mode 06, chauffage/NOx

15 triplets documentés pp.20–25 ajoutés aux trois moteurs et fixtures, soit 651 triplets uniques identiques. ED/24 capteur 3 explicitement, même pour MID 41/42 ; 44/ED/24 non extrapolé. Vérification statique uniquement ; validation Android/hôtes à effectuer. Aucun merge, publication, Firebase ou matériel ; gate final ouvert.

## 06/12/2026 — rapprochement GM Mode 06, EGR/VVT/EVAP

62 triplets exacts GMLAN rev4 pp.16–19 ajoutés aux trois moteurs et fixtures, soit 636 triplets uniques identiques. 3C/E0–E4 non résolus sans contexte, 39/3B sans UASID explicite. Validation groupée Android et hôtes à effectuer. Aucun merge, publication, Firebase ou matériel ; rapprochement historique et gate final ouverts.

## 06/12/2026 — rapprochement GM Mode 06, MID 07/21/31

34 triplets exacts GMLAN rev4 pp.14–15 ajoutés aux trois moteurs et fixtures, soit 574 triplets uniques identiques. 31/AE/24 et 31/AF/24 exclus (ambiguïté), pas de nouvelle conversion de 21/A7/83 (incohérence documentaire). Validation groupée Android et hôtes à effectuer. Aucun merge, publication, Firebase ou matériel ; rapprochement historique et gate final ouverts.

## 06/12/2026 — borne PDU Mode 06 Windows

Le décodeur direct Windows DecodeTests accepte désormais au plus 4095 octets comme les moteurs CAN classiques Linux/Android et la projection portable existante. Régression ajoutée : 454 enregistrements (4087 octets) acceptés, 455 (4096 octets) refusés sans projection partielle. Commits 0d6af57 et 445f628. Tests écrits, non exécutés sur ces commits ; intégrer à la prochaine validation hôtes groupée avec le rapprochement GM. Aucune nouvelle définition ni preuve matérielle, aucun merge, Firebase ou Release. Gate J1979 final encore ouvert.

## 06/12/2026 — rapprochement GM Mode 06, MID 03/04

115 triplets exacts des pages physiques 7–11 GMLAN rev4 ajoutés aux trois moteurs et testés par fixtures (691fa5e à 1d1a64a). Contrôle statique : 540 triplets uniques identiques Kotlin/C#/C++. Aucun nouveau calcul ni présomption de support véhicule. Relevé du lot précédent : 47693952401 completed/success, 47693952367 in_progress/pending, 47693952370 completed/success, 47693952379 completed/success, 47693943064 in_progress/pending. Nouveau lot à valider de manière groupée ; rapprochement historique et gate final ouverts. Aucun merge, publication, Firebase ou matériel.

## 06/12/2026 — rapprochement GM Mode 06, fin MID 01 et MID 02

81 triplets exacts des pages physiques 4–7 GMLAN rev4 ajoutés aux trois moteurs et testés par fixtures (4b1dcee à e801ef0). Contrôle statique : 425 triplets uniques identiques Kotlin/C#/C++. Aucun nouveau calcul ni présomption de support véhicule. Relevé du lot précédent : 47693381025 completed/success, 47693381169 in_progress/pending, 47693381127 completed/success, 47693381028 completed/success, 47693366762 completed/success. Nouveau lot à valider de manière groupée ; rapprochement historique et gate final ouverts. Aucun merge, publication, Firebase ou matériel.

## 06/12/2026 — rapprochement GM Mode 06, MID 01

66 nouveaux triplets exacts des pages physiques 1–3 GMLAN rev4 (lambda, PM et NOx, variantes de conversion et notes) ajoutés aux trois moteurs et testés par fixtures (177e85f à 58bc8c2). Contrôle statique : 344 triplets uniques identiques Kotlin/C#/C++. Aucun nouveau calcul ni présomption de support Camaro. Relevé du lot précédent : 47692827193 completed/success, 47692827221 completed/success, 47692827338 completed/success, 47692827190 completed/success, 47692817334 completed/success. Nouveau lot à valider de manière groupée ; rapprochement historique et gate final ouverts. Aucun merge, publication, Firebase ou matériel.

## 06/12/2026 — rapprochement GM Mode 06, sondes lambda banc 2

33 triplets MID 05/06 documentés dans GMLAN rev4 pp.11–13 ajoutés aux trois moteurs et testés par fixtures (2a147f7 à fefc60b). Contrôle statique : 278 triplets uniques et identiques, clés et notes, aucune extrapolation à la Camaro 2012. Workflow Android 47691984666 (job android-ui effectivement réussi), hôtes 47691976956 (Windows/Linux/rejeu croisé réussis), firmware 47691984562, ESP32 47691984564 et préflight 47691984631 du lot précédent réussis. Nouveau lot à valider de manière groupée ; rapprochement historique et gate final ouverts. Aucun merge, publication, Firebase ou matériel.

## 06/12/2026 — rapprochement GM Mode 06, ratés et DPF

Ajout de 27 triplets exacts GMLAN rev4 (pp.29–33) Kotlin/C#/C++ et tests de chacun, total 245 candidats, notes conservées et aucune présomption de support véhicule (7568a3e à 01bd044). Les TID 0B/0C historiques et conversions existantes sont inchangés. Validation Android 47690926908 et hôtes 47691291231 réussie ; autres checkpoints Android 47691301578, 47691563144 et hôtes 47691551367 en cours au relevé initial ; firmware/ESP32/préflight du lot 70/71/8B réussis. Nouveau lot à valider, rapprochement historique et gate final ouverts ; aucun merge, publication, Firebase ou matériel.

## 06/12/2026 — cohérence des projections mixtes PID 70/71/8B

Les trois décodeurs numériques Kotlin/C#/C++ rejettent désormais les bits réservés des octets J/F/B des PID 70/71/8B, comme leurs décodeurs catégoriels existants. Tests exhaustifs 256 valeurs par PID et par moteur (d2eb8ee à c4bc73a). Pas de nouvelle définition normative ni d'inférence de support véhicule. Checkpoints précédents Android 47690926908, 47691301578 et hôtes 47691291231 encore en cours au relevé ; firmware, ESP32 et préflight du lot 93/94 réussis. Nouveau lot à valider de manière groupée, aucun merge, publication, Firebase ou matériel. Rapprochement historique et gate final ouverts.

## 06/12/2026 — rapprochement PID 93/94

B126–B127 de J1979DA_201110 pp.95–98 vérifiées. PID 93 : la source Linux actuelle possédait déjà le bon bit de disponibilité, aucun correctif de production nécessaire ; ajout de tests de frontière dans les trois moteurs. PID 94 : FFFF ignoré dans les cinq compteurs NOx, bit réservé B7 refusé dans la projection numérique, états d'incitation indépendants du voyant. Kotlin/C#/C++ et tests (ff9173d à 7dde86e). Workflow Android 47690560170 échoué sur l'ancien test 5F, déjà corrigé par 28a684b ; ne pas confondre avec le checkpoint suivant. Relevé du lot 8F/90/91 : 47690926927 completed/success, 47690926975 completed/success, 47690926926 completed/success, 47690926908 in_progress/pending, 47690914247 completed/success. Nouveau lot à valider ; rapprochement historique et gate final ouverts. Aucun merge, publication, Firebase ou matériel.

## 06/12/2026 — rapprochement PID 8F, 90, 91 et recette Android 5F

Le workflow hôtes 47690233197 (correction C# et PID 5F/86) réussit. Le workflow Android 47690243776 a échoué sur un test historique attendant la présentation brute du PID 5F (304 tests, 1 échec). Le test applicatif vérifie maintenant la catégorie décodée et l'octet brut (28a684b), et couvre aussi l'exposition SCR 88 (26 valeurs). Rapprochement J1979DA_201110 pp.91–93 : sorties PM 8F signées à 0,01 %/bit, validation des bits réservés ; ajout des trois compteurs horaires WWH-OBD 90/91 aux projections existantes Kotlin/C#/C++. Tests limites et négatifs (bd16c0a à 8066167). Relevé du lot 88 : 47690560082 completed/success, 47690560146 completed/success, 47690560039 completed/success, 47690560170 in_progress/pending, 47690549345 completed/success. Nouveau lot à valider ; rapprochement historique et gate final ouverts. Aucun merge, publication, Firebase ou matériel.

## 06/12/2026 — rapprochement historique PID 88

J1979DA_201110 B115 pp.82–84 consultées : ajout des projections SCR du PID 88 aux trois moteurs natifs (21 états, 5 distances glissantes, aucun kilométrage total ni effacement). Longueur 13, contrôle des bits réservés et état inactif contradictoire ; tests des projections et console, commits 7b54cd8 à 147840e. Relevé CI précédent : 47690243778 completed/success, 47690243776 in_progress/pending, 47690243858 completed/success, 47690243866 completed/success, 47690233197 in_progress/pending. Nouveau lot à valider ; rapprochement historique et gate final ouverts. Aucun merge, publication, Firebase ou recette physique.

## 06/12/2026 — rapprochement historique PID 86

Ajout du PID 86 J1979DA_201110 B113 p.80 aux projections multi-signaux Kotlin/C#/C++ : deux concentrations PM indépendantes, 1/80 mg/m3, masque 03 et largeur 5. Tests limites, présence, troncature et console ; commits 82467ed à 884fe28. Référence historique vérifiée sur la table et documentée dans PROTOCOL_FUNCTIONAL_RECIPES.md ; aucune présomption de support Camaro. Relevé CI : 47689418375 completed/success, 47689418283 completed/success, 47689418282 completed/success, 47689418258 completed/success, 47689853219 completed/failure. Nouveau lot à valider ; aucun merge, Firebase, publication ou recette physique. Rapprochement historique et gate final ouverts.

## 06/12/2026 — rapprochement historique Mode01 PID 5F

Ajout du PID 5F (J1979DA_201110 B76, p.43) aux décodeurs catégoriels Kotlin/C#/C++ et tests des 256 octets possibles. 0E/0F/10 documentés, autres codes UNKNOWN avec brut ; déclaration poids lourds, aucune déduction d'applicabilité Camaro ni conformité. Référence et limites dans PROTOCOL_FUNCTIONAL_RECIPES.md. Commits 13a5b97 à e4c69db. Le vrai checkpoint Android précédent 47689418258 est encore en cours ; firmware 47689418282, ESP32 47689418283 et préflight 47689418375 réussis. Nouveau lot 5F à valider de manière groupée ; aucun merge, publication, Firebase ou matériel. Rapprochement historique et gate final ouverts.

## 06/12/2026 — correction de la recette Android après extension Mode09

Le job Android réel 146206708901 du workflow 47688911310 a échoué sur J1979NetworkCampaignTest.directPhysicalMode09UsesSameRecordBoundsAsNetworkCampaign (55 tests, 1 échec) : l'ancien test imposait encore 16 CALID, alors que le nouveau contrat accepte 255. Le workflow 47689268447 est vert mais le job android-ui a été sauté : il ne valide pas les derniers changements. Le test accepte maintenant 255 CALID, vérifie leur export et refuse un octet manquant ; la validation doit être relancée réellement. Hôtes 47688898662 réussis, trois jobs Linux/Windows/rejeu croisé. Aucun merge, publication, Firebase ou validation matérielle. Gate final et rapprochement historique ouverts.

## 06/12/2026 — validation stricte Mode09 dans la console Android

La console réutilise maintenant ObdJ1979Mode09Data pour les InfoTypes de données : plus de validation parallèle permissive du nom ECU, des compteurs ou du bourrage NUL. Un nom ECU exige un enregistrement et ses deux champs non vides, les blocs numérotés ne peuvent plus ignorer des réponses étrangères/négatives. La whitelist de lecture seule ne change pas. Tests du nom ECU, du CALID à NUL initial, de 255 CVN et de blocs mixtes, commits 5691a3f et dd60434. Nouveau lot Android à valider ; aucune qualification physique, fusion, Firebase ou publication. Rapprochement normatif historique et gate final ouverts.

## 06/12/2026 — parité des campagnes et rapports Mode09 CAN dédiés

Les checkpoints hôtes 47688367939 (f81f803) et Android 47688535743 (af2b5fd), firmware 47688535858, ESP32 47688535805 et préflight 47688535783 réussissent. Les décodeurs dédiés Android/Windows/Linux, acquisition physique dédiée et relecture/export des rapports acceptent désormais la longueur ISO-TP classique jusqu'à 4095 octets et les compteurs CALID/CVN de 1 à 255. Les bornes des scans génériques Linux, la limite de rapport 64 Kio, la corrélation des demandes et les protections de source restent inchangées. Tests synthétiques de 4083 octets CALID, 255 CVN nuls présents, troncature, dépassement, falsification et acquisition sélectionnée (série b072d6c à 821f680). Validation groupée nécessaire ; aucune preuve matérielle, fusion, Firebase ou publication. Rapprochement normatif et gate final ouverts.

## 06/12/2026 — admission des identités Mode09 Android par source

Le moteur Android ne valide plus un ensemble anonyme mélangé avec une réponse négative, un autre InfoType ou une erreur adaptateur. Une PDU à zéro enregistrement invalide le lot du même répondant ; les autres répondants complets restent indépendants et les octets originaux conservés. Tests de mélange et d'attribution explicite : 928aab3, 48e4b1c. La validation Android du checkpoint f81f803 (47688370695) a réussi ; hôtes 47688367939 et Android 47688379172 du lot suivant étaient encore en cours au relevé. Nouveau lot à valider, aucun merge, publication, Firebase ou essai physique. Rapprochement normatif et gate final ouverts.

## 06/12/2026 — cohérence de la longueur ISO-TP Android

Le checkpoint hôtes 47687907699 sur 7ff80d1 réussit (correctifs Windows sans enregistrements et Linux délai final). Le parseur Android d'enveloppes d'identification limitait les trames physiques à 1024 octets et les réponses assemblées/numérotées à 255, alors que le décodeur admet une PDU classique de 4095 octets. Alignement des trois formes à 4095, contrôle hexadécimal linéaire et séquence CF conservée. Tests de 255 CALID (4083 octets), troncature et dépassement. Commits 8672b46, d148f83. Les nouvelles régressions Android et Windows legacy (8644558, 8104c86) restent à valider ensemble. Aucun merge, publication, Firebase ou essai physique ; rapprochement historique et gate final ouverts.

## 06/12/2026 — borne de fragments Mode09 legacy J2534 Windows

Les chemins ELM et le décodeur Linux limitent déjà les lots legacy à 128 fragments. Le moteur Windows sélectionné applique maintenant également cette borne aux réponses du fournisseur J2534 et aux compteurs Mode09 : aucun succès ou CVN publié au-delà de la limite locale. Tests de 128 et 129 fragments sur la recette sélectionnée, sans modifier la limite CAN ISO-TP historique. Commits 8644558, 8104c86. Sur 7ff80d1 Android 47687909964, firmware 47687909979, ESP32 47687909958 et préflight 47687910316 réussis ; hôtes 47687907699 en cours au relevé. Le nouveau lot Windows nécessite encore validation groupée, aucun merge, publication, Firebase ou essai physique. Clôture normative J1979 et gate final ouverts.

## 06/12/2026 — contrôle final de la campagne Mode09 Linux

Le moteur Linux vérifie désormais le délai global et la monotonie de l'horloge une dernière fois avant de restituer les résultats, y compris si aucun InfoType implémenté n'a été annoncé. Le contexte doit toujours être actif. Tests injectés à la limite exacte du budget avec zéro et un enregistrement : 48a58a1, 5429915. Validation groupée des hôtes avec les correctifs Windows du lot précédent ; aucune qualification physique, fusion, Firebase ou publication. Clôture normative J1979 et gate final ouverts.

## 06/12/2026 — cohérence des observations Mode09 Windows sans enregistrements

La console Windows signalait un succès pour les réponses CAN 49 04 00 et 49 06 00 (aucun enregistrement), contrairement à la politique Android/Linux. L'interprétation diagnostique refuse maintenant ces observations vides, sans modifier le contrat structurel du décodeur bas niveau. Un CVN présent de quatre octets nuls reste distinct d'une absence de CVN. Tests de régression ajoutés : f4320f6, f07e699. Validation hôtes groupée requise ; aucun merge, publication, Firebase ou essai physique. Clôture normative J1979 et gate final ouverts.

## 06/12/2026 — conservation du nom ECU constructeur non standard

Les checkpoints 38490c1 (Android 47686828278, 301/302 tests) et 8661775 (Android 47687095629, 302/303 tests) échouent tous deux au même test de capture Mach-E interleavedPhysicalEcuNamesAndCvnsRetainActualResponders : 7EF transmet TCRD1_MCBK3X04, sans séparateur 2D à l'offset standard. Les autres workflows firmware, ESP32 et préflight sont réussis. Correctif : conserver le décodage SAE strict mais restituer séparément les candidats non standard imprimables à longueur et compteur exacts (par source ou anonymes), sans déclarer la conformité du nom ; valeur brute visible à l'écran avec label RAW et export JSON distinct. La source reste non résolue pour le nom standard, les autres ECU et CVN restent indépendants. Tests de capture réelle rejouée et export ajoutés. Commits a18160f, cac6017, 07aa3da, 778fd15, dd91076. Nouveau checkpoint à valider ; ne pas annoncer un succès Android avant résultat. Aucun changement de Firebase, merge, publication ou recette physique. Clôture normative J1979 et gate final ouverts.

## 06/12/2026 — compteurs Mode09 Android et distinction CAN/compatibilité anonyme

Sur 38490c12ad5f3c8fc1a3ba27bd34a3c06df93336, firmware 47686828280, ESP32 47686828274 et préflight 47686828282 réussissent ; Android 47686828278 encore en cours au relevé. Nouveau lot Android : compter les enregistrements Mode09 sur tout l'octet de compteur, avec PDU ISO-TP classique bornée à 4095 octets. Exiger le compteur exact pour les réponses physiques adressées, les blocs numérotés et la voie physique sélectionnée, y compris VIN, CALID, CVN et nom ECU ; VIN/nom ECU à un enregistrement par PDU. Conserver la compatibilité historique des réponses anonymes non numérotées sans attribuer une preuve physique. Zéro enregistrement ne produit pas de valeur. Tests de 33 CVN, réponse tronquée, compteur nul et refus d'une attribution physique sans compteur. Commits a4775a5, 7cc325b. Nouveau checkpoint Android à valider ; aucune qualification physique, publication, fusion ni modification Firebase. Rapprochement normatif historique et gate final encore ouverts.

## 06/12/2026 — validation admission Mode02 Android et nom ECU Mode09

Sur c9c9467886a707a7f466a76e15e0e60219130ac2, Android 47685353515 (incluant ObdFreezeFrameResponderTest), firmware 47685353521, ESP32 47685353519 et préflight 47685353525 réussissent. Pas de nouveau workflow hôte sur ce SHA Android uniquement. Nouveau correctif Android Mode09 : nom ECU CAN en champs indépendants (acronyme 4 octets, séparateur 2D, description 15 octets), remplissage NUL terminal propre à chaque champ, rejet des contrôles internes et champs vides ; convention d'affichage sans espaces de remplissage conservée. CALID rejette aussi le NUL initial suivi de caractères. Vecteurs valides et invalides ajoutés, deux anciens exemples synthétiques corrigés pour le format documenté. Commits 8d31b5d, d5496c5. Nouveau checkpoint Android nécessaire. Ne pas assimiler cette correction à un rapprochement exhaustif historique ni à une validation matérielle. Aucun changement Firebase, merge ou publication.

## 06/12/2026 — validation Mode02 Windows et admission des PID de trame figée Android

Sur c1185d7da7a64473a06dddbe51e79317b306eb33, les cinq workflows réussissent : hôtes Windows/Linux/cross-host 47684384127 (jobs 146192505586, 146192505319, 146192977016), Android 47684392595, firmware 47684392599, ESP32 47684392632, préflight 47684392621. Nouveau correctif Android : readFreezeFrame ne traite plus les PID fournis par l'appelant comme preuve d'annonce ; établit le DTC déclencheur s'il manque, exige l'inventaire Mode02 et intersecte la sélection avec les PID réellement annoncés par la source. Nouvelle lecture du déclencheur invalide l'inventaire antérieur. Découverte explicite seule reste disponible, campagne complète inchangée. Tests de sélection non annoncée, déclencheur absent, invalidation de l'inventaire et conservation de l'attribution ECU ; ajout explicite de la classe de tests au workflow ciblé. Commits 9f3cc9f, 3754d95, 0ca8322. Validation groupée requise ; pas de qualification physique, merge, changement Firebase ou publication. Rapprochement historique et gate final ouverts.

## 06/12/2026 — cohérence du décodage des trames figées constructeur Windows

Sur c9e837b, Android 47684091510, firmware 47684091504, ESP32 47684091573, préflight 47684091501 réussissent, Windows 146191573594 réussi ; Linux et cross-host du run 47684085897 encore en cours au relevé. Nouveau lot : alignement console Windows et décodeur scalaire sur la politique Mode02 de la campagne dédiée : trame 00 standard, trames supplémentaires données brutes après contrôle de la corrélation et de la présence de données. Le décodage multiparamètres cesse de découper au premier enregistrement de données constructeur de largeur inconnue et conserve le suffixe brut ; les pages et DTC déclencheurs restent décodés. Tests de corrélation, réponse sans données, préservation du suffixe et absence d'échelle non documentée. Commits ca37ad8, c61fc20, f90fc15, 5b4a632. Validation groupée requise. Aucun essai physique, changement Firebase, merge ou publication ; rapprochement normatif et gate final ouverts.

## 06/12/2026 — validation complète du contrat V2 et contrôle des structures applicatives

Sur 43b93c728d0718c97224e371c0b1e5e60bb41142, les cinq workflows réussissent : hôtes Windows/Linux/cross-host 47683558990 (jobs 146189919776, 146189920124, 146190372910), préflight 47683564832, firmware 47683564801, Android 47683564866, ESP32 47683564873. Nouveau lot : contrôle indépendant des structures RAW multisignal et InfoTypes étendus, et des identifications PASSED Mode09, dans le contrat V2, avant comparaison des résumés ; tests de rejet avec motif précis sur PID9C tronqué, IPT invalide, identifiant de suivi tronqué et CALID à NUL interne. La revue expose current_native_recorded_evidence_verified pour différencier le contrat V2 vérifié des anciennes archives. Ce booléen ne prouve ni complétude d'acquisition, ni authenticité, ni qualification physique. Commits 66b18c1, 76f2684, ec9d3a4, 4c63c89, 606e5a6. Validation groupée à effectuer. Le rapprochement normatif historique et le gate final restent ouverts ; aucun merge, publication, Firebase ou essai physique.

## 06/12/2026 — validation PID9C et contrat de preuves complet Windows V2

Sur 733bfaf7aefd428d189a19379598d2b0a89d8e09, Windows 146188581817, Linux 146188581587 et cross-host 146189061664 (run 47683146393) réussissent. Android 47683151783, firmware 47683151788, ESP32 47683151703 et préflight 47683151718 réussissent également. Nouveau lot : contrat réseau Windows PER_ECU_FINAL_VIN_V2, le rejeu Linux exige les quatre groupes de résumé de base et le champ application_evidence pour chaque observation, les six groupes dérivés non nuls, le catalogue courant Mode06/PID65/multisignal. Les archives V1 et sans contrat restent compatibles et n'obtiennent pas cette garantie. Tests croisés de suppression/null des dix groupes, suppression d'une preuve d'application et métadonnée de moniteur. Ce contrat n'authentifie pas le rapport, la source physique ni la conformité normative ; un ancien format reste explicitement ancien. Commits a304c77, 5db0eac, 3a9f8cf, a551fc5, 93a5c47, f9f3c39, a856ae1. Validation groupée nécessaire avant clôture. Aucun merge, publication, Firebase ou essai physique.

## 06/12/2026 — validation Mode 09 et descriptions multicanales Mode 01

Sur f61583857e3f655a42a905cdb8d5533541b6dff3, Windows 146187437522, Linux 146187437183 et cross-host 146187854486 (run 47682783927) réussissent. Android 47682789584, firmware 47682789695, ESP32 47682789625 et préflight 47682789669 réussissent également. Le vrai export synthétique Windows avec 40 DTC, 16 CALID, 32 CVN et InfoTypes étendus est relu correctement sur Linux. Nouveau correctif : limite de détail RAW Mode 01 proportionnelle au nombre de champs réellement décodables (256 + 128 par signal/état), sans modifier les motifs d'échec ni la limite des PID inconnus. Ajout du PID 9C à huit signaux dans le vrai export, et tests indépendants de limite, réponse tronquée et détail d'échec. Commits 8a45410, 2e341d4, 2856ce1, df65c78. Nouveau checkpoint à valider avant clôture ; aucune qualification physique, publication, fusion ou modification Firebase.

## 06/12/2026 — validation consoles et extension de la recette croisée Mode 09

Sur 72e201b, les cinq workflows réussissent : hôtes Windows/Linux/cross-host 47681809964, Android 47681816418, préflight 47681816471, ESP32 47681816567, firmware 47681816485. La validation Android précédente 47681522463 réussit également. Nouveau lot : le rejeu Linux conserve les descriptions longues de DTC, CALID et CVN corrélés avec limite proportionnelle au nombre d'enregistrements validés (256 + 8/17/9 octets par entrée), sans étendre les motifs d'échec. Tests indépendants de limites, données malformées et détails d'échec. Le vrai sérialiseur Windows produit maintenant 40 DTC, 16 CALID, 32 CVN, nom ECU, InfoTypes 08/0B/0D/0F, et Linux vérifie les compteurs IPT, identifiants et ratios dont dénominateur nul (ratio null, jamais zéro fabriqué). Commits abf71d0, 4546cb9, 6db1b19, 6fc2af6, 9d2c344, a68e7bd, 49cd7a9. Validation groupée nécessaire avant clôture. Ne pas annoncer une couverture normative exhaustive, un flash réel ou une publication. Aucun merge ni changement Firebase.

## 06/12/2026 — rapprochement des mesures multicanales et console Windows Mode 06

Comparaison statique des 230 champs multicanaux Mode 01 entre Kotlin, C# et C++ : mêmes clés, unités, offsets, tailles, facteurs/diviseurs, biais, bits, signe et sentinelles. Ne pas confondre parité de ces champs et exhaustivité normative. Windows : ajout des identités MID/TID, conversions SAE 2011 et références GM candidates (note et applicabilité non vérifiée), conversions GM distinctes dans le texte de console. Linux : limite de détail positif Mode 06 à 256 + 512 octets par enregistrement brut validable pour conserver les descriptions enrichies, limites des autres détails inchangées. Tests de console et rejet au-delà de 768 pour un enregistrement. Commits e5c82b3, eee1135, 2b4d892, eef6eee. Sur 0c71693, préflight 47681522536, ESP32 47681522500 et firmware 47681522450 réussis ; Android 47681522463 encore en cours au relevé. Validation hôtes groupée nécessaire. Aucun gate final, publication, fusion, modification Firebase ou essai physique.

## 06/12/2026 — checkpoint J1979 croisé entièrement réussi et console GM Android

Sur 02ed08bf415ef5c565614287a5464e7ddec580d8 : run 47681087155, jobs Windows 146182040366, Linux 146182040697 et cross-host 146182491241 tous réussis. Android 47681092623, firmware 47681092566, ESP32 47681092486, préflight 47681092525 réussis. Le PID65 est vérifié dans les vrais exports synthétiques. Comparaison statique Kotlin/C#/C++ des 218 triplets GM, 92 conversions historiques/2011 et deux conversions GM conditionnelles : correspondance. La console Android omettait les références GM et leurs conversions propres dans rawText ; ajout des champs GM_CANDIDATE/REFERENCE/FOOTNOTE/APPLICABILITY et GM_VALUE/MIN/MAX/UNIT séparés, sans modifier les projections portables historiques ; tests ajoutés (b22c0f1, e2fb9e9). Matrice de preuves actualisée dans PROTOCOL_FUNCTIONAL_RECIPES.md (f968863). Validation Android groupée à demander. Le rapprochement exhaustif au référentiel historique et le gate final restent à établir ; aucun essai physique, merge, déploiement Firebase ou publication.

## 06/12/2026 — réussite du gate croisé Mode 06 et parité PID65

Sur a41f04e, le vrai export Windows vers Linux réussit (job 146181690613, run 47680832652) et Windows 146181231302 réussit ; Android 47680836822, préflight 47680836833, firmware 47680836939, ESP32 47680836847 réussis. Linux 146181230974 encore en cours au relevé. L'écart de note GM est résolu. Le relecteur accepte désormais aussi le catalogue courant de statuts avec PID65, en comparant intégralement les champs aux octets ; les archives du catalogue historique sans PID65 restent admises. Tests autonomes et vrais rapports Windows enrichis avec PID65 et pages de support ; commits 7048656, e9f3b72, 7261fa1, 3ccb8ac. À valider ensemble, sans déclarer la clôture exhaustive J1979. Aucun merge, publication, Firebase ou recette matérielle.

## 06/12/2026 — parité exacte des références GM Mode 06

Sur 9034765, Windows 146179360670 et Linux 146179360831 réussissent ; Android 47680246308, préflight 47680246134, firmware 47680246334, ESP32 47680246175 réussissent. Le test croisé 146179704387 échouait encore sur la projection enrichie Mode 06 : le catalogue C++ représente l'absence de note GM par 0 en interne, Windows par null. Comparaison des 218 triples GM C++/C# : aucun écart de clé ou de note après cette conversion. Correction de sérialisation (null si absence, numéro sinon), tests indépendants de rejet des notes modifiées, assertion du vrai export et diagnostic du chemin de champ divergent sans afficher les valeurs. Commits 927131c, 10c88d8, 48d5db4, a45a0ed. Nouveau checkpoint nécessaire ; ne pas considérer J1979 clos avant réussite exacte du gate. Aucune fusion, publication, modification Firebase ou recette matérielle.

## 06/12/2026 — correction des deux régressions du checkpoint Mode 06

Sur 2de337f : Android 47679890607, ESP32 47679890586, préflight 47679890523, firmware 47679890601 et Windows 146178226393 réussis. Linux 146178226778 échoue à la compilation du test (variable extended déclarée deux fois) ; le rejeu réel Windows/Linux 146178575294 échoue sur la longueur du texte de présentation. Corrigé : renommage et mutations de test aux longueurs exactes ; limite de détail Mode 06 positif calculée à 256 + 256 octets par enregistrement brut validable, autres motifs et champs inchangés. Test de description admise à 400 caractères et refus à 513 pour un enregistrement. Commits d1618e5, 8bc6d49, bf746a4. Nouveau checkpoint nécessaire ; ne pas annoncer une clôture ni une recette physique. Pas de release, fusion ou Firebase.

## 06/12/2026 — validation ergonomie et correction de rejeu Mode 06 enrichi

Sur c76e566, les quatre workflows Android/firmware/ESP32/préflight (47679256879, 47679256866, 47679256882, 47679256904) et les jobs natifs Windows/Linux du run 47679252047 réussissent. Le seul job d'interopérabilité J1979 échouait sur les données dérivées : Windows exporte des métadonnées Mode 06 enrichies, Linux comparait uniquement l'ancien format. Le relecteur reconstruit désormais les deux schémas exacts à partir des octets (Annexes D/E, GM rev4, ajouts 2011), en vérifiant aussi les métadonnées et les conversions, sans attribuer une applicabilité OEM. Tests de rapport enrichi, métadonnées falsifiées et véritable export Windows comportant trois enregistrements (standard, candidat GM, ajout 2011). Commits 61a6591, 2002afc, b5803e9, 0850813. Nouveau checkpoint à valider avant clôture. Aucun merge, publication, déploiement Firebase ou essai physique.

## 06/12/2026 — harmonisation graphique et mise à jour ESP32 automatique sur les trois hôtes

Android : précédent lot 454d24f validé par les quatre workflows (Android 47677995935, firmware 47677996108, ESP32 47677995915, préflight 47677995946). Ajout de la surface commune des cartes Mise à jour, application à 27 cartes de l'écran principal, tests de régression des titres Live/CAN. Windows : bouton unique avec catalogue officiel GitHub, validation exacte du tag/commit/asset/URL/longueur/SHA-256, puis moteur USB existant et contrôle flash ; palette globale WinForms avec onglets et champs, action principale orange. Linux : même sélection officielle et contrôle SHA-256 en mémoire, option --official --isolated dans le CLI et bouton Qt sans sélecteur de fichiers, thème global Fusion sombre commun. CLI Windows également --official ; anciens CLI explicites et premier flash propriétaire distinct conservés. Tests de sélection binaire/CLI et compilation hôtes ajoutés. Dernier SHA source 5063948. Recette CI des nouvelles modifications à effectuer ; pas de flash matériel ni audit visuel réel. Attention : le précédent gate J1979 cross-host 47677065375 échoue sur 'Derived report differs from recorded bytes', indépendamment des correctifs graphiques ; les deux jobs Windows/Linux de ce run étaient réussis. Ne pas déclarer la clôture J1979 ni publier 2.1.0 avant résolution et validations. Aucun merge ou déploiement Firebase.

## 06/12/2026 — correction ergonomie propriétaire, mise à jour ESP32-S3 en un clic

Le propriétaire demande un seul bouton qui télécharge le binaire officiel, contrôle le SHA-256 et déploie sur ESP32-S3, sans sélection manuelle de binaire ou de fichier checksum. Android : FirmwareUsbUpdateCard sélectionne automatiquement l’asset BINARY_IMAGE GitHub existant, vérifie que le périphérique USB isolé et autorisé est toujours le même, appelle le chemin de téléchargement et flash avec contrôle d’intégrité existant, affiche progression et erreur. Aucun flash sans permission USB et confirmation d’isolation ; aucun ajout de clé, aucun changement de droits ; premier flash propriétaire distinct inchangé. Les actions manuelles sont retirées du parcours public, pas les API sous-jacentes. Corrections des titres Données moteur / Historique CAN et des actions qui se comprimaient en portrait. Tests de structure et textes FR/EN actualisés. La généralisation du thème de la page Mise à jour à tous les écrans Android et aux hôtes Windows/Linux reste un chantier distinct à terminer. Commits 17a55d5, 4187eb0, acfa0c0, 44870a8, 7e9dcd6 ; valider sur CI et appareil réel avant annonce de qualification. Aucune fusion, publication ou modification Firebase.

## J1979 — test d'interopérabilité Windows vers Linux avec vrais sérialiseurs

Checkpoint 47676313203 réussi sur fe413e0 (Windows/Linux), ainsi que les quatre workflows Android, firmware, ESP32 et préflight. Nouveau gate j1979-cross-host-replay : Windows génère via le moteur réseau et le sérialiseur CLI cinq fichiers JSON synthétiques (complet, VIN divergent, VIN final indisponible, annulation et découverte brute sans VIN), puis Linux les vérifie avec inspect_network sans véhicule ni pilote. Les fixtures couvrent deux ECU, DTC distincts, PID05, MID01 et InfoType06/CVN, avec vérification des preuves d'application. Nouveau CLI de self-test exclusivement synthétique. Commits dd54911, 8cdf952, d9b53bb, 3c857dd, f324b20, aa094bc à valider ensemble. Le nouveau gate doit réussir avant de considérer l'interopérabilité acquise ; aucune fusion, publication, modification Firebase ou qualification physique.

## J1979 — intégrité des sélections et arrêts multi-ECU Windows

Checkpoint 47675986040 réussi sur b8f33ac (Windows et Linux) ; Android 47675990460, firmware 47675990468, ESP32 47675990507 et préflight 47675990370 réussis. Les nouveaux rapports réseau Windows déclarent NativeNetworkContract=PER_ECU_FINAL_VIN_V1. Le rejeu Linux impose alors tous les ECU sélectionnés dans leur ordre, l'identité finale requise pour un VIN déclaré, la cohérence de la fin de chaque scan et le motif terminal conservé pour chaque ECU non interrogé. Les anciennes archives sans marqueur restent compatibles. Tests de sérialisation Windows et de rejet des rapports tronqués ou modifiés ajoutés (f17022f, ae04fc0, b54efbd, 74fc949). Valider au prochain checkpoint groupé avant toute clôture J1979. Aucun déploiement Firebase, merge, release ou qualification véhicule.

## J1979 — continuité VIN dans le diagnostic multi-ECU Windows

Checkpoint 47675621640 : Windows et Linux réussis sur ac7a1fe ; Android 47675626456, préflight 47675626465, firmware 47675626451 et ESP32 47675626496 réussis. Le scan réseau Windows relit désormais le VIN de chaque ECU sélectionné si une référence a été fournie ; une divergence ou absence finale arrête les ECU suivants et conserve le préfixe. La découverte sans VIN conserve son comportement. Le résultat imbriqué indique NativeFinalIdentityRequired ; Linux ne reconnaît ce contrat imbriqué que dans le contexte J2534 établi, vérifie la seconde observation et les motifs de refus, et préserve le rejeu des rapports historiques sans marqueur. Tests Windows et Linux ajoutés. Commits 45045ee, 5003b03, 4cd6722, 13d1339, 46f9f35, f881f60, bf76e5f à valider ensemble. Aucune clôture exhaustive, qualification physique, fusion, publication ni modification Firebase.

## J1979 — rejeu natif Windows avec VIN final et preuves par identifiant

Le checkpoint 47675284944 a réussi Windows et Linux sur 5ade0a5 ; Android 47675290207, firmware 47675290241, ESP32 47675290243 et préflight 47675290210 réussis. Linux reconnaît désormais explicitement le contrat Windows scan-can avec VIN final, vérifie la seconde observation, l'état de relecture et les cas d'interruption ; la séquence des anciennes archives Python reste inchangée. Le relecteur vérifie également la projection optionnelle monitor_and_info_reads contre l'inventaire et les observations chronologiques brutes (identifiant, statut, réponse, durée, motif d'échec). Tests des VIN concordants, divergents, absents et des résumés falsifiés. Changements e70e4da, 1ca50a5, c16ae62, c4f3cef à valider au prochain checkpoint groupé. Aucune clôture J1979 ni publication anticipée ; pas de déploiement Firebase ni merge.

## J1979 — parité des rapports de lecture Mode 06/09 des ponts natifs

Windows : `monitor_and_info_reads` expose les MID/InfoTypes annoncés, toutes les observations par identifiant et leur statut initial ; une limite de budget avant TX reste NOT_QUERIED avec motif conservé. Linux : même champ additif dans la projection historique native et le JSON du CLI compatible, en conservant les statuts natifs RAW/NOT_TESTED et la condition existante de relecture VIN pour les inventaires dérivés. Les pages de continuation ne sont pas des données à lire ; le VIN initial et final reste distinct. Tests de non-régression des lectures interrompues, absentes et des deux VIN. Checkpoint précédent 47674773765 : Windows et Linux réussis ; Android 47674780111, préflight 47674780135, firmware 47674780128 et ESP32 47674780121 réussis sur ee66562. Nouveau checkpoint groupé nécessaire pour les changements b773718, c600b17, f5312ad, df4d69a, 2592f18. Ne pas déclarer la clôture J1979 historique ni publier avant les gates exacts. Aucun déploiement Firebase, merge ou recette physique.

## J1979 — provenance du VIN Mode 09

Le VIN rejoint les CAL ID/CVN/nom dans mode09IdentityEvidence : réponse brute et observations indépendantes des ECU, distinction des lectures anonymes, conservation du conflit sans VIN global certifié, invalidation de la preuve lors d'une nouvelle acquisition ; transport physique sélectionné rattaché à son ECU uniquement. Erreur adaptateur interdit l'admission VIN. Écran et JSON réutilisent la même preuve. Tests des conflits, VIN multiples identiques, absence et invalidation, et voie physique ajoutés. Commits cdeb339, ce5f870, 1a67db3. Android 47673911921 : tests ciblés réussis, vérifier résultat terminal avant le prochain checkpoint groupé (DTC anonymes et VIN). Aucune release, fusion ni Firebase.

## J1979 — DTC anonymes selon le protocole négocié

Le scan legacy conserve désormais une preuve par mode 03/07/0A avec réponses brutes et résultats anonymes ; zéro vérifié est une liste vide, absence de preuve est null. Pour le CAN négocié sans en-têtes, seuls les PDU au format compté exact (simples ou numérotés) sont admis, aucune réinterprétation legacy. Les API historiques hors protocole déterminé restent compatibles. JSON additif et régressions scan/export. Android 47673209215 entièrement réussi, APK compris ; dernier checkpoint 47673911921 lancé pour les écrans Mode 06 et continuation Mode 09. Regrouper ces nouveaux tests après conclusion du checkpoint. Pas de release, fusion ni Firebase.

## J1979 — rapport structuré Mode 06 legacy

Les protocoles ELM 1–5 disposent désormais d'un rapport ObdLegacyMode06Report séparé du CAN : pages TID brutes, réponses, budget, TID non interrogés, CID/type de limite et mots encodés via ObdLegacyMonitorValues, sans attribution ECU ni unité OEM inventée. Scan, JSON et écran consomment ce rapport ; ancienne synthèse texte conservée. Tests budget et export ajoutés. Nouveau checkpoint groupe également l'écran CAN Mode 06 et la continuation Mode 09. Android 47673209215 avait réussi les régressions et atteint l'assemblage APK ; vérifier résultat terminal. Pas de release, fusion ou Firebase.

## J1979 — poursuite des pages Mode 09 par source valide

Mode 09 : une page CAN partiellement valide ne bloque plus les pages de continuation annoncées par un ECU indépendant correctement attribué. Les sources malformées/inattendues ne peuvent pas réintégrer la chaîne, et l'état global incomplet reste irréversible même si la dernière page est correcte. Aucun changement de comportement pour les chemins anonymes/legacy ou physiques sélectionnés. Test trois pages, deux calculateurs, lecture des InfoTypes 21/41 et exclusion 22. Commits 290d0ad et 0b4c9b2. Android 47673209215 : compilation et régressions ciblées réussies, étape operating-context en cours au relevé ; ne pas certifier le job complet avant sa conclusion. Regrouper les nouveaux tests Mode 09 et l'écran Mode 06 sur le prochain checkpoint. Pas de release ni déploiement Firebase.

## J1979 — écran Mode 06 sur le rapport structuré natif

L'écran de scan Android exploite ObdCanMode06Report : MID annoncés par ECU, lectures manquantes/inattendues/non interrogées, données anonymes distinctes, TID/UASID, valeurs encodées et limites en unités documentées ISO 2006 / SAE 2011, références GM candidates explicitement non validées. Aucun verdict moniteur inféré. Fallback historique pour legacy et données USB existantes conservés. Ressources FR/EN ajoutées, commits 55c6c98, a5f96bf, 4d98cbb. Checkpoint précédent 47673209215 en cours au relevé, compilation/tests ciblés ; firmware 47673209207 et ESP32 47673209193 réussis. Regrouper la prochaine validation Android après sa fin, ne pas annoncer une validation des écrans non exécutée. Aucun marqueur release, merge ou Firebase. Clôture historique à établir selon les critères propriétaire.

## J1979 — DTC segmentés en console et correction de recette physique

Sur e950059, Android 47672212479 a échoué sur physicalScanKeepsOtherModesWhenConfirmedIsExplicitlyUnavailable : le faux transport retournait NO DATA sur les trois modes, mais son décodeur simulait un résultat positif pour 07/0A. Corrigé pour produire les PDU CAN comptées 47010100 et 4A00, en exigeant que le décodeur ne soit pas appelé pour le mode 03 indisponible. Console : réutilisation de ObdNumberedDtcRecords pour 03/07/0A segmentés ; contrôle du nombre de DTC, source sélectionnée, séquences, réponses étrangères et NRC. Commits 2b88277, eb985e1, 84a716a. Validation groupée demandée après l'échec. Le checkpoint précédent 47670801510 a réussi ses deux jobs. Aucune clôture ou publication anticipée, aucune modification Firebase.

## J1979 — preuve DTC physique et API structurée Mode 06 CAN

Checkpoint Android 47670801510 au SHA f4aaaa8 entièrement réussi, APK compris ; firmware 47670801016 et ESP32 47670801014 réussis. Les scans J2534 physiques gardent désormais la preuve DTC par mode/ECU, filtrent les PDU au format compté exact et refusent les en-têtes étrangers avant le décodeur transport. Mode 06 : poursuivre les bitmaps des sources valides malgré un pair non résolu ; nouveau rapport natif ObdCanMode06Report et API readCanMonitorEvidence, pages brutes, MID annoncés par ECU, résultats attendus/manquants/inattendus, interrogations hors budget, données anonymes distinctes. Export JSON additif, valeurs encodées et échelles historiques, candidats GM rev4 explicitement non vérifiés, verdict moniteur non inféré ; rapport texte compatible et legacy distinct. Tests de scan et d'export ajoutés. Commits 9a69220, e4b2174, c7ff7b7, ee6d0e9, 48ac38a, a82acf9, bd63f0c. Actualisation des anciens états Python dans les recettes (validation V49, pas de réouverture artificielle). Nouveau checkpoint groupé demandé. Aucune release ni fusion ni déploiement Firebase. Ne pas confondre couverture des modes avec conformité historique exhaustive ; recette physique distincte.

## J1979 — couverture de la console de lecture native et ISO-TP segmenté

La console J1979 en lecture seule déduit les PID Mode 01 autorisés des largeurs documentées existantes (pas de nouvelle définition inventée), ajoute les pages de support Mode 09, contrôle les bitmaps terminaux et recompose les réponses segmentées/numérotées Mode 01/09 avant admission. Aucune commande mutatrice ajoutée ; le chemin brut distinct reste disponible. Régressions sur tout le catalogue natif, les longueurs et l'attribution des fragments ajoutées. Commits d10a3c3 et 3c96677. Checkpoint précédent Android 47669878241 entièrement réussi, APK compris ; firmware 47669878270 et ESP32 47669878276 réussis. Nouveau checkpoint regroupant les PID 53/54, configurations 4F/50 et la console native demandé. Aucune publication, fusion ni modification Firebase. Ne pas déclarer la clôture normative exhaustive sur ce seul lot ; juillet 2026 hors périmètre, recette physique séparée.

## J1979 — parité des PID historiques 53/54 et configuration 4F/50

Le scan Android décode désormais PID 53 (pression EVAP absolue en kPa, résolution 0,005) et PID 54 (pression EVAP décalée, Pa), conformément aux décodeurs natifs historiques Windows et J1979CampaignSemantics. Contrôle de largeur exacte des quatre PID 4F/50/53/54 et accès de lecture console dédié, aucune commande mutatrice ajoutée. La configuration ECU 4F/50 dupliquée ou contradictoire ne peut plus autoriser une échelle dans le scan courant ; conserver le brut sans conversion si non vérifiée. Tests des bornes, zéro, précision, troncature et configuration étrangère/ambiguë. Commits 480c5e6, 0394d0b, 57a2e15, 66783ab, e0723bc, 75deab7. Le checkpoint précédent 47669878241 a réussi ses tests ciblés et atteint l'assemblage APK Debug ; confirmer conclusion globale. Regrouper la validation de ce lot après la fin de ce build. Pas de release ni déploiement Firebase. La décision propriétaire sur le périmètre historique reste applicable ; pas de clôture exhaustive prétendue.

## J1979 — couverture Mode 09 et matrice des fonctions historiques

Le dernier checkpoint Android 47667783418, au SHA bec0c2a, a entièrement réussi, APK compris ; firmware 47667783400 et ESP32 47667783475 réussis. Mode 09 : API par calculateur des InfoTypes annoncés, réponses attendues/non résolues/inattendues, complétude indépendante des bitmaps, données brutes conservées, corps connus invalides non certifiés ; affichage et export JSON mis à jour. Tests fonctionnels et export ajoutés. Matrice historique des services 01 à 0A et chemins natifs renseignée dans PROTOCOL_FUNCTIONAL_RECIPES.md ; elle ne prétend pas encore à une couverture normative exhaustive. Nouveau checkpoint groupé demandé. Pas de release ni déploiement Firebase. Périmètre juillet 2026 exclu, qualification physique distincte.

## J1979 — intégration des échelles historiques Mode 05 dans le scan courant

Le moteur de scan anonyme legacy utilise désormais le décodeur partagé ObdLegacyMonitorValues pour les TID documentés de l'annexe C ISO 15031-5:2006 : données encodées conservées, valeurs et limites dérivées, unité et relation numérique, verdict moniteur non vérifié. TID sans définition = brut ; aucune attribution moteur/banc déduite. Affichage Android et JSON autonome complétés, avec tests d'export et d'échelles. Commits 33a6d16, aaf0688, 603dbd5, cefdffb, d6beacb. Le checkpoint Android 47667138171 est entièrement réussi, incluant la compilation APK, les filtres dédiés Mode 04/05/08 et les exports antérieurs. Le checkpoint natif 47666918424 a réussi sur Windows et Linux. Nouveau checkpoint groupé pour la complétude DTC 03/07/0A et cette intégration Mode 05 ; vérifier son résultat exact. Aucun marqueur de release ni déploiement Firebase. J1979 historique reste à clôturer via la revue de couverture applicative et le gate final, sans exigence de l'édition juillet 2026.

## J1979 — complétude DTC distincte des codes observés

Modes 03/07/0A : conserver les défauts de chaque répondant CAN valablement décodé, mais retirer le mode des modes vérifiés lorsque la réponse est incomplète. Les nouveaux enregistrements dtcModeReads exposent le brut, les codes par adresse et les sources non résolues dans l'API, le JSON et l'écran Android. Aucun code valide perdu et aucune absence de défaut déduite d'un répondant invalide. Tests de scan et d'export ajoutés. Dernier checkpoint natif 47666918424 : Linux et Windows entièrement réussis. Checkpoint Android 47667138171 encore en cours lors de ce lot ; regrouper la prochaine validation après son résultat, y compris les tests Mode 04/08 et 05. Aucun marqueur de release ni déploiement Firebase. La clôture historique reste à confirmer et la recette physique est distincte.

## J1979 — intégration des inventaires 05/08/09 dans les exports

Le JSON autonome camarodiag-obd-scan-v1 conserve les nouveaux champs additifs : présence legacy par PID, inventaires TID et résultats encodés par masque, tests non interrogés, sans résultat ou avec réponse partielle ; Mode 08 par répondant et PDU de bitmap (actuationPerformed=false) ; Mode 09 PDU et décodages par répondant. Les anciennes clés restent inchangées ; aucune attribution ECU pour les observations anonymes. Tests d'export ajoutés, commits 4960f4f et d727446. Dernier checkpoint Android 47666394894 entièrement réussi. Checkpoint natif 47666918424 : Windows réussi, Linux en cours au relevé. Nouveau checkpoint Android demandé pour les recettes mutatrices 04/08 et l'export, avec les filtres de tests ajoutés au lot précédent. Aucune publication, fusion ni déploiement Firebase. Clôture finale J1979 historique non encore attestée.

## J1979 Modes 04 et 08 — cohérence du VIN avant et après intervention

Parité renforcée Android Kotlin / Windows C# avec le parcours legacy Linux C++ : relire le VIN depuis le calculateur moteur et la portée déclarée après sauvegarde de la preuve initiale ; pour la préparation EVAP revérifier l'annonce du TID, puis immobilité et contexte avant la seule transmission consentie. Pour l'effacement legacy, relire la portée/VIN après le snapshot final ; VIN perdu/changé = ACKNOWLEDGED_PARTIAL, pas de réessai. Un Mode 07 manquant reste partiel même si d'autres DTC subsistent. Le Mode 04 CAN Android/Windows relit également le VIN après le snapshot. Tests synthétiques des changements d'identité et de support, aucun essai physique. Commits 711e10d, f400f2d, bb8ad40, 6d111b8, e5a0dc8, f3233ea, 175e0b7, b55d061 ; filtre CI Android complété par ae8972f pour ObdLegacyOxygenTestsTest, ElmJ1979LegacyMutationTest et ElmJ1979ClearRecipeTest. Le checkpoint précédent 47666394894 a passé les étapes de régression et atteint l'assemblage Debug ; confirmer conclusion globale. Checkpoint natif Windows/Linux demandé ; regrouper la prochaine validation Android après fin du précédent build. Pas de publication ni fusion ni déploiement Firebase. Clôture logicielle J1979 historique et gate final encore à confirmer.

## J1979 Mode 05 — inventaire et résultats structurés des sondes O2 legacy

API native : masques de présence par PID 13/1D, inventaire de TID par masque, TID effectivement interrogés, résultats encodés, TID non interrogés, sans résultat ou avec réponse incomplète. Aucun banc ou ECU déduit d'un masque anonyme, aucun PASS moniteur. Respect du budget existant. Interface Android FR/EN et régressions ajoutées ; commits 4d23c33, 42b9ba8, 553df16, 1905ff0, 73f1b8d, c63ec0f, 69078a9. Le checkpoint précédent 47665965948 a échoué sur MultiResponderPidTest.discoversMultipleRespondersWithoutBorrowingContinuationPages : ancienne attente de complétude malgré la page étrangère. Maintenir le rejet de cette page, signaler explicitement l'attribution incomplète et conserver les résultats légitimes ; adapter l'assertion de régression à ce contrat renforcé. Nouvelle validation groupée demandée, résultat à vérifier. Pas de release ni déploiement Firebase. Juillet 2026 hors périmètre.

## J1979 Mode 01 — validation des enveloppes et attribution des PID

L'inventaire et les données instantanées valident les PDU CAN réassemblées par source avant le décodage. Rejet de l'enveloppe physique comportant une source étrangère, du mauvais PID, des réponses négatives mêlées à une réponse positive du même ECU et du mélange adressé/anonyme. Une réponse fonctionnelle adressée valide peut être conservée si un autre ECU est invalide, mais l'inventaire est signalé incomplet. Les continuations étrangères ou terminales ne certifient pas la complétude. Le contrôle MIL/readiness utilise la même vérification ; les données anonymes legacy restent distinctes. Reconnaissance DLC pour tous les services positifs J1979. Tests ajoutés, commits 0af5f2d, d8e8e8a, 8124207. Checkpoint précédent DTC 47665086894 entièrement réussi. Validation groupée des Modes 01, 08 et 09 demandée. Aucun changement de production Firebase, fusion ou publication ; édition juillet 2026 hors périmètre, clôture logicielle et gate final encore à effectuer.

## J1979 Modes 09 et 08 — inventaires et résultats par calculateur

Mode 09 : les en-têtes CAN restent actifs lors de l'inventaire des InfoTypes et de la lecture des types supplémentaires, avec conservation des PDU admises par ECU dans l'API native. Seuls les ECU ayant annoncé le type sont admis, les pages étrangères, changements de portée et mélanges anonymes/adressés sont refusés ; la voie legacy et les lecteurs d'identité existants restent distincts. Mode 08 : exposer les bitmaps et TID par ECU sans inventer une attribution anonyme ni un succès d'actionnement. Android affiche les sources et les résultats décodés associés ; tests de régression ajoutés. Commits 861603b, f7c715c, 9a1ffa0, ab05d23, 803cf63, 6e151b8. Dernier checkpoint DTC 47665086894 : tests ciblés réussis, assemblage APK en cours au dernier relevé. Regrouper la prochaine validation après la fin du checkpoint précédent. Périmètre historique selon la décision propriétaire du 06/12 ; juillet 2026 exclu. Ne pas déclarer la clôture intégrale sur ce seul lot. Aucun déploiement Firebase ni publication.

## Décision propriétaire du 06/12/2026 — périmètre normatif J1979 pour v2.1.0

- L'édition SAE J1979DA_202607 (juillet 2026) et les nouvelles définitions propres à cette édition sont hors du périmètre de clôture de la 2.1.0. Son absence n'est plus un blocage. Cette décision supplante toutes les mentions antérieures exigeant spécifiquement ce catalogue.
- Prioriser SAE J1979 classique et les versions effectivement applicables aux véhicules du parc cible déjà en circulation, notamment Camaro 2012, puis les autres véhicules et transports prévus. Vérifier les définitions historiques et extensions GM/Chevrolet sur des sources documentées ; ne pas inventer de PID, unité, service ou applicabilité. Conserver les mécanismes de catalogue extensible et les capacités existantes.
- La clôture logicielle doit couvrir les services 01 à 0A applicables, y compris les opérations mutatrices prises en charge avec les protections convenues, les API natives, les transports applicables, la recette indépendante et le gate final. Le matériel réel reste une recette séparée. Ne pas annoncer une conformité universelle aux éditions exclues ou une qualification physique.
- Autorisation propriétaire maintenue : publier l'APK Android Release v2.1.0 signé, versionCode 67, après cette clôture logicielle et les validations exactes requises. Aucune fusion ni modification Firebase de production autorisée par cette décision. J1979-2 reste un chantier distinct.

## J1979 Modes 03/07/0A — intégrité des DTC CAN

Les réponses CAN adressées sont réassemblées indépendamment par ECU, y compris les single frames ; format compté exact et refus des paires legacy pour un CAN explicite. Une réponse incomplète, contradictoire ou négative d'un ECU ne peut transformer un zéro d'un autre ECU en preuve globale de zéro DTC ; conserver les codes positifs valides et journaliser les ECU non résolus. Rejet des réponses mixtes anonymes/adressées et erreurs adaptateur. Le scan ELM sur protocole CAN négocié 6..9 conserve ses en-têtes pour 03/07/0A ; voie legacy et API historique headerless conservées. Deux tests de régression ajoutés. Commits 97a1616, 0586e43, 1e2160f. Checkpoint Mode 02 précédent 47662438132 réussi (checkpoint et android-ui), nouveau checkpoint demandé, résultat à vérifier. Aucune commande mutatrice ajoutée, modification Firebase, fusion ou publication. La référence normative autorisée J1979DA_202607 manque toujours ; ne pas assimiler ces corrections à la clôture exhaustive.

## Autorisation de Release 2.1.0 — 06/12/2026

Décision explicite propriétaire : poursuivre et terminer SAE J1979, puis publier la Release Android signée v2.1.0 (versionCode 67). Cette autorisation conditionnelle ne permet pas de publier avant clôture logicielle J1979, ni de fusionner la PR #117 ou de déployer Firebase. Conserver la branche chore/unified-ci. Le pipeline et le préflight refusent désormais protocol-closure: pending ; ne produire le marqueur de publication qu'après clôture documentée, recette fonctionnelle dédiée, préflight Android et validation native effectivement réussis sur le même SHA exact. Vérifier la signature, le tag, l'APK et les métadonnées publiques. Ne pas déclarer la qualification physique ; les autres protocoles restent hors de cette clôture.

## J1979 Mode 02 — complément et validation groupée

Éviter la double interprétation d'un octet de longueur après réassemblage ISO-TP : vérifier directement le service, PID, frame et largeur de chaque PDU applicative. Régression avec DLC explicite et octet parasite. Le checkpoint précédent Mode 06 (47661776771) a réussi, assemblage Debug compris. Validation ciblée Mode 02 demandée sur le nouveau HEAD. Les nouvelles conditions de Release ne sont pas un résultat de conformité J1979 ; la couverture normative, intégration et recette de clôture restent à vérifier. Aucun marqueur de publication créé.

## J1979 Mode 02 — intégrité des réponses et attribution du freeze frame

Validation intégrale de l'enveloppe physique avant le décodage tolérant : une réponse négative, étrangère, tronquée ou portant sur un autre PID/frame ne peut être ignorée au profit d'une réponse positive. La voie physique déjà négociée accepte les PDU assemblées ; la voie ELM fonctionnelle à en-têtes exige des identifiants CAN vérifiables, conserve le répondant sélectionné et ne déduit pas l'absence de freeze frame si un ECU répond négativement. Les observations et le journal brut restent disponibles. Deux tests de régression couvrent les voies physique et ELM, commits 315ea8b, 5a8ddef, f7474b1, 21b69c2. Le checkpoint précédent Mode 06 (47661776771) a atteint l'assemblage Debug après les tests ciblés ; résultat global à confirmer. Regrouper la prochaine validation Mode 02 après la fin de ce checkpoint. Aucune modification Firebase, publication, fusion ni qualification matérielle.

## J1979 Mode 06 — attribution fonctionnelle des moniteurs CAN

Les en-têtes CAN restent actifs lors du diagnostic Mode 06. Les pages de support sont corrélées par ECU ; seules les sources ayant annoncé une continuation peuvent fournir la page suivante. Chaque mesure est admise uniquement pour un ECU ayant annoncé ce MID ; les réponses valides indépendantes sont conservées avec ECU=CAN ID, les absences, contradictions ou sources étrangères marquent PARTIAL. Rejet des réponses anonymes dans une session ELM à en-têtes, des changements de portée, des erreurs adaptateur et des mesures contradictoires pour un même TID/UASID. Budget commun et comportement des canaux physiques/anonymes conservés. Deux tests de régression ajoutés. Commits da88039, 23e6618, dd81a2e ; validation groupée demandée, résultat à vérifier. Le checkpoint précédent Mode 08 (47660390713) a réussi, Android et assemblage Debug compris. Pas de changement Firebase, fusion, Release ni qualification matérielle.

## J1979 Mode 08 — conserver l'attribution CAN lors du scan Android

Le scan complet ELM désactivait les en-têtes CAN juste avant l'inventaire Mode 08, annulant la preuve d'attribution des pages de continuation. Correction : conserver les en-têtes sur CAN (bitmap de six octets), refuser les PDU anonymes dans une session ELM fonctionnelle à en-têtes, conserver l'assemblage anonyme du transport physique déjà validé et le comportement legacy. Test du parcours scan complet : continuation correcte, ECU étranger et réponse anonyme, preuve brute et état des en-têtes. Commits 90ea378, 40e678d et 5afddf3 ; checkpoint Android groupé demandé, résultat à vérifier. Aucune commande d'actionnement, modification Firebase, publication ou fusion.

## J1979 Mode 08 — inventaire des contrôles, lecture seule

Le Mode 08 d'inventaire pouvait attribuer un bitmap d'un ECU étranger au répondant physique sélectionné et accepter une continuation d'un ECU qui ne l'avait pas annoncée. Correction : périmètre physique strict, pages fonctionnelles adressées corrélées aux seuls répondants annonçant la continuation, refus d'un changement adressé/anonyme, bitmaps contradictoires ou erreurs adaptateur ; conservation des pages brutes et des seuls tests admissibles. Aucun actionnement ajouté ou déclenché. Tests unitaires ajoutés et inclus dans le checkpoint groupé. La validation précédente Mode 06 (47657063756) a échoué avant compilation des tests à cause du téléchargement Maven Central HTTP 429 (JUnit, JSON, Hamcrest), pas d'erreur Kotlin constatée. Nouvelle demande groupée Modes 06/08. Le menu Firebase individuel est validé par 47656732413, [APK Debug](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47656732413/artifacts/15990209171). Aucune modification Firebase.

## J1979 Mode 06 — correction du périmètre physique

Reprise du développement pendant la validation Android des tests Firebase individuels (47656732413). Les pages MID et mesures Mode 06 du scan physique sont désormais liées au CAN ID sélectionné, en 11/29 bits ; rejet des réponses étrangères, mixtes, contradictoires ou erreurs adaptateur, préservation du journal brut, poursuite des MIDs déjà vérifiés si une page de continuation est refusée. Le chemin fonctionnel anonyme conserve son comportement ; aucune commande de contrôle ECU supplémentaire. Tests unitaires et intégration du scan physique ajoutés, non encore exécutés sur ce commit. Aucun changement Firebase.

## Tests Firebase — complément de recette téléphone

Le premier menu a passé la CI Android et produit le Debug 2.1.0 ([run 47651082125](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47651082125), [APK](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47651082125/artifacts/15988537483)). Complément : bouton par fonction, authentification systématique préalable, relecture du rôle avant test de licence individuel, vérification des enveloppes et statuts de licence de la première page, distinction explicite entre accès Auth et preuve d'une lecture de licence ordinaire. Chaque lancement constitue un rapport indépendant. Aucun changement backend. La vérification de licence utilise le callable existant qui peut auto-provisionner un utilisateur ordinaire si son rôle change entre deux appels : le contrôle préalable réduit ce risque sans constituer une transaction atomique. La recette réelle et le test d'écriture sur un compte dédié restent distincts.

## Tests Firebase depuis Android — 06/12/2026

Nouvelle entrée Plus > Tests Firebase réservée au profil réel administrateur/propriétaire. Vérifier les cinq fonctions déjà existantes dans europe-west1 et Auth par appels réels explicites ; aucun besoin d'OBD. Rapport local expurgé (état, code d'erreur, durée, projet/région), copiable. Consultation du compte réel et de la première page ; vérifier l'équivalence des flags et l'origine owner. Le contrôle getMyLicenseStatus est conditionné à une confirmation fraîche du rôle serveur, pour éviter l'attribution promotionnelle d'un utilisateur ordinaire. Le contrôle adminUpdateAccount ne transmet aucun UID, action ni valeur ; seul le refus de requête invalide est testé, aucune mutation. Premier flash : distinction refus attendu (Google récent requis) et éligibilité, jamais un flash. Aucun appel au montage de l'écran, interruption des prochains appels si sortie/changement de profil/compte. Ne pas modifier le backend ni déployer. Les résultats prouvent les comportements observés, pas un SHA déployé. Valider Android avant remise de l'APK.

## Reprise J1979 après les corrections de droits — 06/12/2026

Les corrections #103/#105 et Mode 09 ont passé le checkpoint Android 47648500757 (y compris les tests serveur et l'assemblage Debug). Reprise du diagnostic physique J1979 en lecture seule : Mode 09 VIN, CAL ID, CVN, nom ECU et enregistrements étendus doivent appartenir au calculateur sélectionné. Une PDU assemblée est attribuable uniquement grâce au transport physique déjà validé ; une réponse avec en-têtes étrangers, mélangés, erreur adaptateur ou service inattendu est rejetée mais conservée dans les preuves brutes. Les lecteurs fonctionnels restent indépendants. Tests de non-régression sur réponses assemblées, adressées et contradictoires. Ne pas déclarer la qualification sur véhicule ni le J1979 complet.

## Correction complémentaire #103/#105 — droits en mémoire uniquement

La relecture du contrat licence révèle un cache historique de sept jours pour les droits Premium et les booléens de rôle. Il ne respecte pas #103/#105. Suppression de toute lecture/écriture locale persistante de ces droits et purge des anciennes clés pour tous les UID au démarrage de la validation. Le délai existant de validation d'identité hors Internet ne donne accès qu'aux fonctions de base ; la licence reste « indisponible », pas « Non ». Un nouveau jeton signé rétablit le rôle administrateur/propriétaire et le service de licence confirme les droits ordinaires en mémoire. Aucun contrôle lors de l'ouverture de Mon compte ni au changement de transport OBD. Le précédent APK validé ne contient pas cette correction ; nouvelle validation Android ciblée requise. Aucun changement de modèle Firebase ou de déploiement.

## Clôture du lot logiciel droits / licences — 06/12/2026

**Validé au SHA `dffe3ead5dd6959d29e7daa125bf35fa00676fb3`.** Android : [run 47640736560](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47640736560), tous les contrôles ciblés réussis (y compris les fonctions callable avec SDK doublé) et [APK Debug 2.1.0, versionCode 67](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47640736560/artifacts/15984535361). Windows/Linux et premier flash Firebase validés au SHA `d2826a3` ; aucun changement natif depuis. Ceci clôt les corrections et validations logicielles ciblées, pas la recette de production ni les campagnes ECU physiques.

### Contrat de droits définitif

- Rôle unique administrateur/propriétaire : tous droits Premium, administration, gestion des licences, simulation, tests fonctionnels, Debug. `admin_accounts: true` canonique, `owner_functional_tests: true` alias de compatibilité uniquement. Retrait des deux claims ; conservation de tous les autres claims. Identité/roles dans Auth, seuls documents de licence dans `licenses/{uid}`. Pas de migration obligatoire.
- Compte ordinaire licencié : fonctions Premium sans accès administration, simulation, tests privés ou Debug. Compte standard : temps réel, lecture/effacement DTC et fonctions de base ; fonctions Premium visibles mais bloquées.
- Aucune dépendance des droits locaux à l'OBD. Distinguer connexion Internet, session Firebase et disponibilité physique du matériel. Simulation locale, aucun changement de rôle/licence Firebase, aucun achat ; sortie et invalidation du profil si changement de compte/perte des droits. Bouton de tests de droits indépendant des campagnes physiques ; un test sans ECU ne valide pas l'ECU.
- Ne pas réintroduire de rôle admin restreint, de liste parallèle de propriétaires ni de dépendance OBD pour les droits. Les prérequis opérationnels du premier flash et du Debug restent identiques pour les deux alias.

- Contrôle complémentaire avant déploiement : exécuter les handlers de licence et d'administration réels ensemble avec Auth/Firestore en mémoire (lecture seule du tableau, promotion unique, refus manuel durable, preuve d'achat intacte, comptes invalides). Workflow Firebase ciblé, sans reconstruction Android ni accès production. Projet configuré : `camarodiag-e1ed1` (app/google-services.json).

### Déploiement et recette restants (autorisation séparée)

Ne déployer ni Firestore rules, ni données, ni paiement Stripe. Après autorisation explicite, vérifier le projet Firebase cible et les droits de déploiement, puis cibler exclusivement les cinq fonctions déjà exportées dans `functions/index.js` : `getMyLicenseStatus`, `adminListAccounts`, `adminGetAccount`, `adminUpdateAccount`, `checkConnectorFirstInstallOwner` (codebase accounts, région europe-west1). Vérifier que les versions des fonctions sont actives et les logs exempts d'erreur. Aucun lancement du script de provisionnement et aucune modification manuelle des comptes de production.

Recette Android sur vrais comptes : actualiser depuis Mon compte, vérifier l'équivalence des deux alias existants, ouvrir le tableau des utilisateurs, essayer les deux profils simulés et en sortir, vérifier les restrictions de navigation et l'absence de mutation Firebase. Lancer les cinq contrôles locaux sans OBD. Vérifier l'attribution/retrait de licence et de rôle uniquement sur un compte de test autorisé, puis restaurer son état initial. Refaire le contrôle avec OBD connecté sans modifier les droits. Les essais physiques restent distincts. Ne pas fermer les issues #118/#121 avant recette appropriée ni fusionner PR #117. Aucun changement de canal Release.

## Décision définitive droits — 06/12/2026

- Administrateur = propriétaire, sans distinction de privilèges : trois profils effectifs (administrateur/propriétaire, licencié, standard). Commits `e30333c`, `fd427e0` : un rôle commun dans Auth Android/Firebase/Windows/Linux, alias historique préservé, attribution canonique `admin_accounts`, retrait des deux claims, simulation et tests pour tous les administrateurs, gestion symétrique des pairs. Pas de migration ni déploiement de Firebase. Les protections de session Google pour Debug/premier flash restent identiques pour les deux alias. L'ancien lot Android 956a4b4 a passé le run 47634093312 mais ne valide pas cette correction. Vérifier les checkpoints Android/backend et natifs du nouveau HEAD.

- Validation du rôle unifié : Android [47636194330](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47636194330), Windows/Linux [47636188135](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47636188135) et Firebase premier flash [47636194323](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47636194323) réussis au SHA d2826a3. APK Debug [15981329566](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47636194330/artifacts/15981329566). Le commit 1c49582 ajoute un bouton de tests de droits indépendant des campagnes physiques et corrige le message de refus Google obsolète. La nouvelle validation couvre également les handlers d'administration avec doublures SDK ; ce n'est pas une recette Firebase réelle.

## Reprise prioritaire droits / licences — 06/12/2026

- PR #117, branche `chore/unified-ci`. Demande propriétaire du 06/12 : terminer en priorité droits, licences, simulation propriétaire et tests fonctionnels, avant de reprendre J1979. Les corrections J1979 / kilométriques précédentes ont passé les tests Android et produit un Debug au SHA `66b53f0c52655027fe06d79c8b1df1305072423f` ([run 47631052060](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47631052060)).
- Commits droits `4a504fc`, `2129e84`, `3cf5756`, `2ad7aa6`, `6dba158` : rôle réel distinct du profil effectif, simulation propriétaire seulement, droits locaux sans connexion OBD, rafraîchissement depuis Mon compte, statut licence vérifié, refus explicite de session, administration et contrôles locaux, annulation et refus de callbacks obsolètes. Les tests Android et backend ont été ajoutés ; vérifier le résultat du checkpoint ciblé avant de déclarer le lot logiciel validé. Le backend Firebase modifié n'est pas déployé ; la recette avec les vrais comptes et matériel reste distincte. Ne pas activer les paiements ni publier une Release.

## Reprise actuelle après V49 — 04/12/2026

**Cette section remplace les états historiques de reprise ci-dessous.** PR #117, branche `chore/unified-ci`, à conserver ouverte. Reprendre son HEAD réel avant toute modification.

- **Prochaine Release décidée par le propriétaire : v2.1.0 / versionCode 67.** La configuration et le pipeline sont préparés, mais aucune publication demandée à ce stade. Ne pas réutiliser le marqueur V49. Les nouveaux Debug de la branche portent 2.1.0.
- V49 : version 2.0.49 / versionCode 66. La migration de langage (zéro source/entrée Python first-party) a été validée à `e081375bdd1e0d5719419f1dd3c349b66235fe05` par les campagnes [native Linux/Windows](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47392141271) et [Android](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47392141267). Ne pas reprendre une ancienne liste de modules Python comme des travaux actuels.
- Priorité immédiate propriétaire : terminer et valider le parcours kilométrage Camaro 2012 en lecture seule pour la recette du lundi 07/12. L'ancien [Debug e6dd1f5](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47424466959) est validé mais antérieur aux corrections suivantes. Générer uniquement un nouveau Debug propriétaire après succès des tests ciblés autorisés. Ne pas modifier le canal Release V49.
- Les corrections post-V49 couvrent l'attribution Mode 09, les réponses ISO-TP, la cohérence VIN, l'admission de `19 02 FF`, les délais et preuves brutes, ainsi que l'exclusion de VIN non corroborés. Les tests ajoutés ne constituent pas une qualification physique, ni une preuve de couverture constructeur intégrale.
- Base logicielle validée le 05/12/2026 : `1fdf20a4c628cec92c0e227cd8058d1503941416` ([Android tests/lint/Debug](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47496028789), [Windows/Linux natifs](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47496028802), [APK Debug propriétaire 2.1.0](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47496028789/artifacts/15922786990)). Les derniers contrôles de typage des champs hexadécimaux Mode 09 ajoutés ensuite ne sont pas inclus ; la recette véhicule et la clôture normative J1979 restent ouvertes.
- Développement kilométrique Android postérieur au Debug validé : historique local versionné et vérifié par CRC, privé et exclu de la sauvegarde Android, limité à 12 relevés DID plus la dernière identification VIN seule par route (18 captures au maximum) et 32 Mio par VIN/compte. L'explorateur recharge les captures avant une nouvelle passe et permet leur sélection par route/date sans connexion OBD. Les exports CSV/JSONL restent les preuves portables ; aucun envoi Firebase. Après un premier relevé stationnaire BCM/IPC/ECM sur les routes réellement disponibles, effectuer le trajet, restaurer l'historique du même VIN, choisir le relevé du calculateur puis préparer la liste de DID après trajet. Les hypothèses restent des corrélations, pas des définitions GM ni des compteurs indépendants qualifiés. Ne pas forcer un accès SW-CAN si le matériel ne le supporte pas. Ces ajouts restent à compiler et tester ; ne pas assimiler un checkpoint CI ignoré à une compilation réussie.
- Inventaire kilométrique : six routes de référence, capacités du connecteur courant séparées de la dernière preuve historique et du dernier relevé DID. L'action VIN seul utilise la même session en lecture seule et les mêmes contrôles de contexte, sans balayage DID ni historique de défauts ; aucune valeur kilométrique fictive dans l'export. Le rapport JSON d'inventaire inclut les routes indisponibles et non observées, horodatage et statut, sans présenter une restauration locale comme une lecture ECU. Les probes ne remplacent pas les 12 relevés de mesure. Le codec local v2 accepte aussi le format v1 avec CRC. Aucun adressage, DID ou stockage indépendant constructeur n'est réputé confirmé par cette seule fonction. Ces ajouts restent à valider au prochain checkpoint Debug autorisé.
- Analyse DID postérieure : l'écran kilométrage présente toutes les tentatives par pages de 20, avec filtres distance affichée/corrélation après trajet/non résolu. La relecture ciblée prépare uniquement les DID effectivement observés compatibles à ±2 km avec le compteur saisi ; la relecture exhaustive reste possible. L'export CSV/JSONL conserve aussi les motifs de non-corrélation, les compteurs bruts comparés, l'horodatage et la largeur du relevé de référence. Une corrélation ne valide ni une définition GM ni un stockage indépendant. Les tests de non-régression sont écrits, pas encore exécutés pour ce lot.
- Après cette validation prioritaire, poursuivre la clôture fonctionnelle SAE J1979, en conservant toutes les fonctions natives et USB Live ; puis traiter #120 et #121 dans le lot prioritaire suivant selon AGENTS.md. Aucun merge, nouvelle Release ou changement d'ordre non autorisé.

---

## Ordre d'exécution obligatoire — décision propriétaire du 28/11/2026 (priorité maximale)

1. Reprendre la PR #117 et son HEAD réel, sans créer une autre branche ou PR.
2. Terminer intégralement SAE J1979, protocole actuellement actif, y compris les migrations natives strictement indispensables à sa clôture, puis effectuer son unique gate de clôture logicielle. Préparer la recette physique séparément.
3. **Avant toute migration générale et avant de reprendre les autres protocoles : produire, signer, vérifier et publier l'APK Release v2.0.47 (versionCode 64), comme la v2.0.46.** Le propriétaire autorise expressément cette release. Ne pas fusionner prématurément la PR pour déclencher la publication. Ne pas annoncer la publication sans preuve de l'artefact signé et du SHA réellement validé.
4. Après publication de la v2.0.47, migrer tout le Python et le C restant dans l'ensemble du programme vers Kotlin (Android), C# (Windows), C++20 (Linux ARM/ARM64/x64), C++ moderne privilégié pour ESP32 et les composants firmware natifs, sans perte de fonctionnalité ni simple renommage. Vérifier la parité avant suppression et traiter aussi les appels et dépendances de livraison. Ne pas remplacer du C++ existant par du C.
5. Ensuite terminer les autres protocoles et chantiers, et finaliser la PR #117 selon les critères de clôture et règles de fusion applicables.

Cet ordre supplante tout calendrier antérieur contradictoire. Objectif par session : lots complets d'au moins 10 000 lignes utiles et plusieurs dizaines de commits fonctionnels cohérents, sans inflation ni fractionnement artificiel. Ne pas lancer de gate intermédiaire ; ne pas passer à une étape ultérieure tant que sa condition préalable n'est pas satisfaite. Rapporter les résultats effectivement obtenus et les blocages.

Dernier HEAD de développement avant enregistrement de cet ordre : `943dbd33da58afe7250aa3134a1aca149002eb77` (7 commits, 17 fichiers, +869/-38 depuis `f51ddc82c950950d1f2efe48fa710c6dc44ef5a0`). Rejeu CAN historique et natif, CLI verify-network, classification et acquisition live ; compilation non exécutée, parité non attestée.

## Reprise PR117 — compatibilité historique et projections live natives (28/11/2026)

- Dernier SHA code : `4162bc40a37894f0e8f5f2f00bebca0e31da6399`. Depuis le dernier bilan visible `fc733622ae7a9af45472ec8d539e2561394861c3` : **17 commits, 37 fichiers, +2106/-68 lignes** (comparaison GitHub avant ce point documentaire). Depuis la reprise `d9fc7c98018db0b9e8eb2b96720163501f778599` : 8 commits, 22 fichiers, +580/-55. Objectif de volume non atteint.
- Portage des commandes historiques J1979 hors ligne (comparaison live, captures CJ/1 et CF/1, maintenance CAN/legacy et découverte/rapprochement legacy). Compatibilité des formats et parité à qualifier ; aucune suppression anticipée du Python.
- Rejeu live : horodatages de début de cycle compatibles avec les délais réels d'ordonnancement ; vérification des inventaires, états historiques, VIN, champs de portée et annulation ; projections live natives JSON/CSV et statistiques par PID/canal après rejeu indépendant, identité finale et contexte vérifiés pour les valeurs interprétées. Reconstruction des mesures, identifications Mode 09, DTC, inventaires et moniteurs legacy.
- Durcissement CAN physique : taille maximale ISO-TP, longueur de réponse invalide lors d'un échec transport, refus des réponses positives hors délai, préservation du motif terminal lors d'une interruption locale. Sérialisation JSON bornée commune et régressions écrites.
- Restent notamment la parité de l'acquisition live numérique Python, les raccordements produit et firmware, le contrôle des exports historiques sur corpus réel, la référence normative J1979DA_202607 et la qualification logicielle. Interface Linux graphique encore à réaliser selon le périmètre de clôture. Aucun build/test exécuté ; gate unique de fin de protocole non déclenché.
- Dernière release publiée vérifiée : v2.0.46. APK v2.0.47 non produite, non signée et non publiée. Le connecteur GitHub disponible ne fournit pas de déclenchement de workflow ou de publication de release, et le workflow de release est limité à main ; ne pas fusionner prématurément pour contourner cette limite. Migration générale Python/C et autres protocoles après v47.

## Reprise PR117 — journaux ELM, campagnes et inspection de maintenance historique (28/11/2026)

- Base `5bb8f0be3eee83cdec13fad9a093f6a3eb999d6e`, dernier SHA code `c0ece3575a372c0ab12d83f499b78b1ed47fc033`. Comparaison GitHub avant documentation : **20 commits de développement, 27 fichiers, +1872/-108 lignes**. Objectif 10 000 lignes non atteint. Aucun build ou test lancé.
- Linux C++20 : EJR/1 append-only avec écriture, fsync et relecture à chaque échange ELM CAN (scan/live/Mode 02/maintenance), récupération ECR/1 après terminal, inspection de préfixe interrompu ; erreur de persistance retire la session. Le CRC n'est pas une authentification.
- ECP/1 : plan immuable, ECR/1 et trace horodatée des appels horloge/contexte/attente/échange ; rejeu hors ligne du moteur scan/live, comparaison du rapport, CLI et preuve SHA-256. ECP/1 reste enregistré après la recette ; l'EJR/1 optionnel conserve les échanges au fil de l'eau. Rejeu du même moteur, pas deuxième implémentation indépendante du moteur.
- Maintenance legacy : lecture JSON native, rapprochement du baseline et de l'intention séparés, rejeu des séquences et des réponses brutes, contrôle de fraîcheur avant mutation, revalidation EVAP et VIN final après clear ; absence d'attestation physique ou autorisation de réessai.
- Inspection historique CAN : portage C++20 de la vérification des rapports Mode 04/08 SocketCAN, Android et J2534 (schémas historiques et alias snake/camel), baseline séparé/embarqué, DTC/readiness et refus/ACK, export compatible et tests synthétiques écrits. Compatibilité exacte avec tous les exports réels pas encore attestée.
- Arbre Git : 128 Python, 19 C MPC5566, zéro Java ; aucun fichier Python ou C supprimé dans ce lot. Reste la parité des rapports et CLI historiques non encore portés, raccordements produit/firmware, référence normative J1979DA_202607 non fournie et qualification de clôture. Ne pas lancer le gate avant clôture réelle, ni supprimer le corpus historique avant validation.
- Release APK 2.0.47 non trouvée sur GitHub (404), pas de compilation, signature ou publication, PR #117 toujours ouverte. Gate unique de clôture puis release signée comme v46 ; pas de merge automatique.

## Reprise PR117 — Mode 02 et maintenance ELM CAN, décodage legacy (28/11/2026)

- Base `23d213871e14c9fe362fd791becb064add26647c`, dernier SHA code `1b237cb012a57b9a0a13ffb852e37e3d46379949`. Comparaison GitHub avant documentation : **20 commits, 33 fichiers, +1451/-97 lignes**. Objectif 10 000 lignes non atteint. Aucun build/test lancé conformément au gate unique de fin de protocole.
- Linux C++20 : ELM CAN profils fixes 6–9, Mode 02 avec plan CF/1, capture incrémentale, reprise hors ligne et rapport adaptateur ; maintenance primaire Mode 04/08 avec journal CM/1, contrôle de l'immobilité/VIN, refus avant mutation, intention durable, arrêt local et refus de réponse CAN étrangère. Aucun réessai automatique ni attestation physique.
- Traces ECR/1 : format binaire borné et CRC, rejeu des configurations et des réponses adaptateur, rapprochement avec captures CF/1 et CM/1, option de conservation pour scan/live/freeze/maintenance. Persistance ECR/1 en fin de session, pas encore incrémentale ; la capture CF/1 et le journal CM/1 restent progressifs. Le rejeu ECR/1 scan/live porte sur la trace adaptateur, pas encore sur le plan complet.
- Legacy : portage du décodage Mode 05/06, Mode 09 CALID/CVN/nom ECU/identification et compteurs IPT, largeur PID et statut RAW, valeurs figées pour frames numérotées uniquement si identité recontrôlée et trigger stable ; contexte opérationnel courant distinct du freeze. Régressions écrites non exécutées.
- Arbre Git : 128 fichiers Python, 19 C, zéro Java. Les anciennes implémentations restent présentes ; migration totale non réalisée. Reste : parité des rapports/commandes et raccordements produit, autres outils Python, C MPC5566, référence normative J1979DA_202607 non disponible, qualification logicielle au gate puis validation matérielle séparée.
- APK 2.0.47 (versionCode 64) absente des releases au contrôle. Pas de build, signature, publication ni merge. J1979 et PR #117 restent ouverts ; conserver les étapes C6/C8 et autres protocoles selon l'ordre convenu.

## Reprise PR117 — CAN physique, ELM CAN et journaux legacy (27/11/2026)

- Base `fb100dc4ddca650b446b2c38425cbde3805ce3a1`, dernier SHA code `ceda2b44d7920fe74dcb9d661750dd79dc101c34`. Comparaison GitHub avant documentation : **19 commits, 29 fichiers, +1883/-39 lignes**. Objectif 10 000 lignes non atteint ; aucun build/test lancé.
- Linux C++20 : maintenance CAN physique primaire Mode 04/08 via moteur partagé, consentement, journal CM/1 durable, verrouillage du répertoire et marqueur de récupération ; rapprochement indépendant du rapport. La fermeture du socket local n'atteste pas la désactivation physique du transceiver.
- ELM CAN : profils fixes 6–9, configuration et sélection physique, décodage ISO-TP borné, attribution des réponses, scan/live et traces adaptateur ; aucune mutation via ce nouveau chemin.
- Mode 02 direct SocketCAN : plan figé, moteur partagé, capture CF/1 persistée progressivement, inspection et preuve hors ligne existantes.
- Legacy : journaux append-only LJ/1 pour scan LSR/1, freeze LFR/1 et live LLR/1 ; synchronisation par échange, contrôle CRC/ordre/portée, récupération canonique uniquement après terminal et rejeu, comparaison avec la capture finale. Un préfixe interrompu ne prouve pas la complétude.
- Tests de régression ajoutés, **non exécutés**. Reste : qualification logicielle au gate unique, parité Python complète, notamment ELM CAN Mode 02/maintenance, rapports et raccordements produit ; données normatives J1979DA_202607 non disponibles. Qualification véhicule physique distincte.
- Arbre Git : 128 fichiers Python, 19 C, zéro Java. Ne pas supprimer les implémentations historiques avant remplacement et validation. APK 2.0.47 absente des releases au contrôle ; pas de build, signature, publication ni merge. PR117 ouverte.

## Reprise PR117 — rejeu legacy, maintenance, découverte CAN et catalogues (27/11/2026)

- Base `c0f582ad45c45de3a2f5cd26d729e85a26a89215`, dernier SHA code `d4b042da2f48991c48a2846b55d5899483420b1d`. Comparaison GitHub avant documentation : **20 commits, 33 fichiers, +2702/-36 lignes**. Objectif de 10 000 lignes non atteint ; aucun build/test exécuté.
- Linux C++20 : rejeu déterministe du scan legacy, format LSR/1 borné, CLI et preuve canonique ; maintenance legacy Mode 04/08 avec sources et moteur explicites, consentement, vérifications du VIN et de l'immobilité, journal initial/intention distincts, écriture exclusive et relecture, aucune relance automatique.
- Découverte CAN classique 11/29 bits : classification PID00, réponses contradictoires exclues, sélection physique explicite par calculateur, liens ISO-TP isolés, budget commun, rapports, tests synthétiques. Aucun certificat de couverture véhicule.
- Catalogues locaux : JSON strict et borné, SHA-256 de la référence, définitions live/freeze et portée transport, fractions exactes avec OpenSSL, extraction de bits, valeurs indisponibles et énumérations ; projection CL/1, CF/1 et LLR/1 rejouées, inventaire et vérification des exports. Aucun contenu normatif J1979DA_202607 inventé.
- Reste avant clôture : parité complète avec Python (dont maintenance CAN directe, chemins ELM CAN, compatibilité des rapports historiques et persistance incrémentale des captures legacy), rapprochement indépendant de maintenance et raccordements produit. Les tests ajoutés sont non exécutés. Qualification matérielle séparée. Les fichiers historiques ne sont pas supprimés sans parité démontrée.
- APK 2.0.47 (versionCode 64) non générée, signée ni publiée ; PR #117 ouverte. Respecter le gate unique de clôture J1979 avant publication, puis autres protocoles et C6/C8 selon l'ordre convenu. Aucun merge non autorisé.

## Reprise PR117 — maintenance CU/4–CU/5, Mode 02 et Mode 01 legacy (27/11/2026)

- Base `e881d4b155e55312be6913f371917e28202280a0`, dernier SHA de code `f52c360ab516c96f19363e58ccac9b9b70ee8090` ; comparaison GitHub avant documentation : **21 commits, 33 fichiers, +2762/-38 lignes**. Objectif 10 000 lignes non atteint. Aucun build, test ou APK exécuté.
- Maintenance Linux C++20 : authentification HMAC CU/4 et CU/5 sur périmètre CM/1 canonique, moteur de session à usage unique, transport série exclusif, conservation journal, reçu d'archive et rapprochement CM/1, états d'incertitude et de récupération, rapports, CLI et scénarios synthétiques. Aucun rejeu automatique d'une mutation.
- Legacy ELM, cinq variantes : Mode 02 sur frames explicites avec inventaire, DTC initial/final, provenance ECU, VIN et protocole recontrôlés ; LFR/1, replay, rapport, preuve SHA-256 et tests synthétiques.
- Mode 01 legacy : plans PID explicites, inventaire, cadence, VIN périodique/final, contexte d'échelle, samples bruts ou numériques, statistiques, LLR/1 et replay indépendant, CLI et scénarios synthétiques. Les formats LFR/LLR sont natifs distincts ; les fichiers sont persistés après la recette et non en flux au fil des observations. Ne pas déclarer une parité totale avec Python.
- Arbre Git vérifié : 128 fichiers Python, 19 fichiers C (MPC5566), aucun Java. Ne pas supprimer les implémentations historiques avant preuve de parité fonctionnelle et validation. Aucun passage à C6/C8 ni clôture J1979. Restent notamment mutation legacy, parité des rapports et des interfaces, rejeu complet scan, référence normative J1979DA_202607 non fournie, qualification logicielle et matérielle séparées.
- PR #117 ouverte ; APK 2.0.47 non construite, signée ni publiée. Respecter le gate unique de fin de protocole, valider le SHA exact, puis produire et publier l'APK comme v46 sans fusion non autorisée. Les nouveaux tests ne sont pas encore exécutés.

## Reprise PR117 — CU/1, projections et SAE J1979 legacy Linux ; Android sans Java (27/11/2026)

- Base `e0073b48b888e28a495783254acb0fb4db2b6e4f`, dernier SHA de code `96ff7fbd2660d45feb17db87a7960f6895ad2ab6` ; comparaison GitHub avant documentation : **20 commits, 39 fichiers, +3454/-754 lignes**. Cible de 10 000 lignes non atteinte. Aucune compilation/test de clôture lancée, aucun APK publié.
- Linux C++20 : transport CU/1 HMAC, acquisition CJ/1 et vérification canonique hors ligne ; projections de 67 PID multicanaux (230 champs) et 17 définitions catégorielles issues du corpus existant, états de préparation, VIN, DTC, inventaires, projections CAN et live. Tests synthétiques écrits, non exécutés.
- Portage ELM série J1850 PWM/VPW, ISO 9141-2, ISO 14230-4 init lente/rapide : trames, CRC/checksum, configuration fixe, découverte PID00, rejeu brut et scan sélectionné avec VIN initial/final, inventaires, Mode 05/06 brut, Mode 08 disponibilité uniquement, rapports et CLI. Les nouveaux schémas sont distincts des anciens, le rejeu complet du scan et la parité des opérations legacy, de l'attribution et des exports restent à achever. Pas de promesse de qualification matérielle ni d'autorisation d'écriture.
- Android : cinq derniers tests Java remplacés par des tests Kotlin ; workflow de test adapté. Arbre Git complet : zéro fichier .java, zéro .c dans le pont Linux, 19 fichiers .c MPC5566 et 128 fichiers .py encore présents. Ne supprimer les références Python qu'après parité réelle.
- Reste avant clôture J1979 : compléter les fonctions applicables manquantes (notamment opérations legacy, maintenance USB CU/4–5 Linux, rejeu indépendant et interopérabilité des preuves), vérifier la couverture normative autorisée, raccordements de bout en bout et lancer le gate de clôture unique. Les tests matériels relèvent de la recette distincte. La référence J1979DA_202607 reste indisponible. APK signée v2.0.47 (versionCode 64) non produite ; ne publier qu'après validation du SHA et contrôle de signature. PR ouverte, ne pas fusionner à ce stade. C6 et autres protocoles en attente.

## Reprise PR117 — lot natif CJ/1 et CM/1 (27/11/2026)

- Base du lot : `62c8ac6b6eb58b29e9eb80313e90ee4dca1e82ed`. Sept commits de code, 18 fichiers, +2086/-882 lignes, jusqu'à `ab25a62b0d2b318d3d62c54ab1fd10e10625341d`. Aucun build/test lancé et aucune validation revendiquée.
- Android : rejeu CJ/1, journal CM/1, découverte binaire et adaptateur USB désormais en Kotlin. Il ne reste que cinq fichiers Java de tests, à migrer sans perdre les assertions.
- Linux C++20 : inspection et vérification CM/1 (complet et préfixe déchiré), SHA-256, rapports et régressions synthétiques ; inspection CJ/1 et validation de l'ordre, CRC, compteurs, flags, services en lecture et rapports partiels. Les tests sont intégrés au Makefile, pas exécutés.
- Reste : CU/1 et parité des données dérivées du rapport Python CJ/1, autres fonctions Python et migration des 19 fichiers C MPC5566 selon contraintes de cible. Le corpus Python reste présent (128 fichiers) comme référence jusqu'à parité démontrée. Ne pas le supprimer par simple renommage.
- Protocole SAE J1979 toujours ouvert ; aucun passage à C6 ni aux autres protocoles. Référence normative J1979DA_202607 toujours non disponible, qualification physique encore à établir. Aucun checkpoint intermédiaire. APK v2.0.47 (versionCode 64) non produite : poursuivre jusqu'à clôture réelle, gate final unique, puis production et vérification de l'APK signée selon la procédure de v2.0.46. PR non fusionnée.

## Reprise SAE J1979 — 27/11/2026 — transports Android Kotlin et contexte Linux C++20

PR #117, branche `chore/unified-ci`. Base `e063c8914d299c02df98761d3c422a40e013ee23`, dernier SHA code `2f466499f6e0b3a2e9b506b4dd5675cc7291f77b`. Comparaison GitHub : **9 commits, 28 fichiers, +2681/-1609 lignes**. Objectif 10 000 lignes et dizaines de commits non atteint ; pas de gonflement artificiel.

- Android : portage de l'authentification CU/1, CU/2, CU/3, des transports de capture, de l'adaptateur OTG, des sessions CU/4–CU/5 et du rejeu CL/1 indépendant vers Kotlin. Helpers bornés, contrôle des délais/révocation, conservation des preuves et refus de relance automatique. Huit sources Java remplacées. Tests Java historiques et les autres sources Java encore présentes restent à migrer ; CI adaptée mais non exécutée.
- Linux : C++20 uniquement dans le pont ; admission des PID de contexte 1D/4F/50/01 selon capacités et besoins, calculs d'échelles dépendant de l'ECU, attribution des corrections carburant, moniteurs, exports de contexte, tests de régression écrits. Le rejeu indépendant et les autres fonctions Python doivent encore être portés avant suppression des originaux. Le noyau MPC5566 C (19 fichiers source/tests recensés) reste à migrer dans son périmètre, sans casser l'ABI ni la chaîne embarquée.
- C6 et autres protocoles en pause. Aucun build, test, gate ni Release exécuté ; J1979 non clôturé. Référence J1979DA_202607 autorisée indisponible. Après intégration et gate unique réussi sur SHA exact, produire APK v2.0.47 signée (versionCode 64), avec preuve de signature et SHA-256 comme v2.0.46. Le workflow Release actuel est réservé à main ; circuit de publication depuis PR à adapter sans fusion. Aucune APK 47 produite et aucune fusion effectuée.

---

## Reprise SAE J1979 — migration C++20 Linux, 27/11/2026 (directive définitive)

- PR #117, branche `chore/unified-ci`. Android exclusivement Kotlin, Windows exclusivement C#, Linux exclusivement C++20 ; choix natif ESP32 délégué, moteurs C++ conservés.
- Commits `418e339971d263dc4f0fab7ee74de5efafa777e4`, `10c866f9fdc455d1d3641484ba525e0466c6826e`, `170d8af5836146358c5c455a3e6a13b40d42268d` : portage des deux sources Linux restantes (`cf1_usb`, `main`) et des sept tests C vers C++20 ; allocations de capture et de preuves à propriété unique, contrôle de délais et restauration du port préservés, Makefile sans règle C. Les noms de schéma existants restent inchangés pour compatibilité. Diff GitHub avant cette note : 3 commits, 12 fichiers, +180/-170 lignes (renommages détectés).
- Non compilé/non testé à ce stade : gate à la clôture effective uniquement. Reste la migration fonctionnelle Python et Java, le raccordement et la revue de SAE J1979, la référence normative autorisée, puis gate unique et APK v2.0.47 signée. Pas de release ni fusion effectuée. Ne pas confondre cette conversion de langage avec une clôture protocole ou une validation matérielle.

---

## Directive prioritaire actualisée — utiliser C++20, pas C (27/11/2026)

L'utilisateur a expressément corrigé les échanges précédents : pour Linux ARM/x64 et ESP32-S3, **développer en C++**, pas en C. Sur Android conserver Kotlin, sur Windows C#. Ne plus écrire de nouveau Python ni de nouveau C pour les protocoles. Le C++ moderne n'est pas intrinsèquement sûr : exiger RAII, propriété claire, containers bornés, spans et validation stricte des octets/tailles.

La PR #117, branche `chore/unified-ci`, porte désormais les nouveaux modules de décodage J1979, le moteur CAN, le moteur Mode01 live, la CLI et SocketCAN en C++20. Le précédent noyau partagé `j1979_native_c.c` a été remplacé par le C++ `j1979_policy.cpp`. Le firmware ESP32 conserve ses composants C++ sans doublon C ajouté.

**Transition non terminée** : CF/1, CL/1, USB et point d'entrée Linux ont encore du C historique ; Python n'est pas entièrement supprimé ; SAE J1979 n'a pas passé la validation finale ; **aucune APK v2.0.47 n'a été produite ou signée**. Respecter l'interdiction des builds/tests intermédiaires ; ne déclencher le gate final qu'à la clôture du protocole. Reprendre la migration C++ des derniers hôtes et les fonctionnalités Python manquantes, puis traiter les autres protocoles et le reliquat PR.

---
## Correction du périmètre natif — directive propriétaire (27/11/2026)

L'objectif est **zéro Python dans le produit final**, avec le langage natif pertinent par plateforme : Kotlin Android, C# Windows, C/C++ Linux, C++ ESP32. Le développement C++ existant doit être préservé et prolongé, non réécrit arbitrairement en C. Prioriser le remplacement effectif des fonctionnalités Python par leurs équivalents natifs, puis supprimer leurs appels, dépendances, scripts et modules seulement après parité fonctionnelle prouvée. Continuer uniquement le protocole SAE J1979 tant qu'il n'est pas clôturé ; les autres domaines Python seront migrés dans leur chantier dédié. Aucune APK Release tant que la PR n'a pas passé la validation finale prescrite.

---

## Reprise SAE J1979 — 27/11/2026 — directive native et migration Linux C

PR #117, branche `chore/unified-ci`, base du lot `bf19d75ee91a54119acae078c0e818b797de2fb8`.
Décision propriétaire corrigée : remplacer **tout le Python** par des langages adaptés aux plateformes, sans convertir le C++ en C.
- Android : Kotlin ; Windows : C# ; Linux ARM/x64 : C ou C++ ; ESP32-S3 : conserver C++/ESP-IDF/Arduino et ses transports natifs existants.
- Les petits modules C Linux partagés restent permis lorsqu'ils sont utiles, mais ne doivent ni dupliquer ni remplacer des composants embarqués C++ déjà fonctionnels.
- Ne plus développer de fonctionnalités Python. Retirer les modules Python seulement après reprise fonctionnelle de leurs usages, CLI/API/GUI, preuves, tests et packaging natifs, sans régression. Tout le périmètre Python du dépôt devra être éliminé, pas seulement Mode 01/02.
- L'essai de second observateur ISO-TP en C pour ESP32 n'était pas demandé ; retirer ce doublon et garder `connectors/firmware/shared/j1979_can_read_session.h` et l'observateur C++ existants.

- Windows C# : les commandes CLI CF/1 préfixe, vérification et acquisition
  sont désormais toutes dispatchées par `Program.cs`. Correction des
  sauts de ligne C# des premières modifications, tests du routage écrits.
- Linux C11 : ajout de `connectors/host/linux-native` avec analyse stricte
  de capture CF/1 interrompue et complète, séquence/CRC/VIN/pair CAN/Mode 02,
  rejeu d'observations, contrôle du résumé terminal, CSPRNG et preuve
  réciproque CU/2 HMAC-SHA256, acquisition série CDC physique explicite et
  confirmation opérateur, conservation des fragments reçus, rapports JSON
  avec SHA256, vérification indépendante des sources, Makefile, fixtures C,
  recette native inscrite dans le workflow Connectors final, et préparation
  de paquet .deb ARM/x64. Les schémas Linux sont distingués explicitement
  de ceux Python/C#/Kotlin pour éviter une fausse promesse de compatibilité.
- Le code C est nouveau et **non compilé / non testé** à cette étape, selon
  l'interdiction des validations intermédiaires. Aucun gate, APK, package .deb
  compilé, merge ou Release n'a été exécuté.
- **Important : ni protocole SAE J1979 complet, ni suppression totale du
  Python, ni APK Release atteint.** Ne jamais supprimer les anciens modules
  Python tant que leurs fonctions uniques ne sont pas remplacées et raccordées.
  Couverture normative autorisée J1979DA_202607 non fournie ; ne rien inventer.
  La recette matérielle demeure « à tester en réel » mais ne bloque pas la
  clôture logicielle lorsque ses critères applicables seront remplis.
- Après intégration complète des fonctions et interfaces du protocole, seul
  le gate final `.github/ci-final-checkpoint-request.txt` est autorisé.
  APK signé et vérifié selon le processus v2.0.46 sur SHA qualifié uniquement
  à ce moment. Le workflow Release existant ne build que depuis `main`,
  donc une publication de la PR sans fusion demandera un circuit adapté.

---

## Reprise SAE J1979 — 27/11/2026 — enquête CF/1 interrompue et vérification trois hôtes

PR #117, branche `chore/unified-ci`, base `9ad7f914e81bbf089f04d7a775d129ef3a4be85c`. Avant cette note, au SHA `2c6ab94e887270747b7c9b09870085458e63ddf2` : **15 commits, 20 fichiers, +576/-14 lignes** selon comparaison GitHub. Cible de 10 000 lignes utiles non atteinte ; aucun code de remplissage.

- Python, Windows, Android : inspection hors ligne des captures CF/1 interrompues, suivi de progression provisoire par trame Mode 02 (PID annoncés/lus, DTC et recontrôle, mesures et statuts non finalisés). Prochaine requête *théorique non observée* indiquée sans émission, sans retry. Le terminal manquant, les octets finaux tronqués et l'absence de preuve physique restent explicites.
- Vérification indépendante d'un export précédemment enregistré : conservation des originaux, rejeu strict, contrôle du VIN et des deux SHA-256, refus de rapports falsifiés, normalisation JSON et relecture avant publication. CLI Python et Windows, GUI Windows et Android avec import de deux fichiers et contrôle du propriétaire/session. Schéma `camarodiag-j1979-native-freeze-prefix-verification-v1` commun, offset du dernier enregistrement complet et longueur de fin non vérifiée.
- Correction effective des arguments Windows `--verify-j1979-freeze-native-prefix source.cf report.json proof.json VIN`, affichage FR/EN de l'interruption, révalidation d'autorisation Windows juste avant l'écriture. Régressions de captures synthétiques, annulations et exports écrites, **non exécutées**.
- C6 et les autres protocoles demeurent en pause ; aucun test, build, checkpoint/gate, fusion, APK ou Release lancé. Pas de validation matérielle implicite.
- **Avant clôture SAE J1979** : source normative autorisée J1979DA_202607 non disponible, qualification matérielle réelle CU/5–CI/5 à documenter, revue d'intégration et gate de validation de fin de protocole. APK Release signé et vérifié selon v2.0.46 uniquement après clôture logicielle réussie et autorisation ; ne pas livrer une APK non vérifiée.

---

## Reprise SAE J1979 — 27/11/2026 — Mode 02, audit CF/1 et cohérence des routes

PR #117, branche `chore/unified-ci`, base avant le lot `45201077447c37622a1810e3cd2b2a72a8fb5345`. Au SHA `a394e65eea3f179c22503996ef199c5a1bdb01d5` : **10 commits, 15 fichiers, +623/-40 lignes** (comparaison GitHub). Volume souhaité de 10 000 lignes utiles non atteint, aucun remplissage artificiel.

- Catalogue SAE J1979 Mode 02 / CF/1 : nouveau bloc `catalogue_coverage` identique Python/C#/Kotlin pour chaque frame explicitement demandée (PID documentés, annoncés, interrogés, effectivement répondus, projetés, non documentés et non demandés). Si l'inventaire est incomplet ou la frame non visitée, ne jamais déduire l'absence d'annonce de certains PID. Les valeurs restent rejetées si la comparaison VIN finale ou la stabilité du DTC déclencheur n'est pas établie. Pas de déclaration normative ou matérielle.
- GUI Windows : affichage du résumé des PID inconnus et non interrogés par frame, ressources FR/EN. Tests CF/1 Kotlin/C# de changement DTC et VIN final sur capture synthétique avec CRC et terminal recalculés, non exécutés.
- Acquisition Mode 02 Python, Windows J2534 et Android : préflight de délai et contexte ECU avant tout marquage de transmission, révocation contrôlée après réponse, pas de promotion d'un ancien contexte ni de relance automatique. En Python, les booléens ne sont plus des délais numériques acceptables. Nouvelles régressions Python/C#/Kotlin écrites, non exécutées.
- **État** : commits publiés seulement. Aucun test, build, gate de clôture, fusion, APK ou Release pendant ce lot ; ne pas annoncer la compilation ni l'APK disponible.
- **Blocages avant livraison** : exécuter le gate de clôture unique après finition du protocole, qualifier l'intégration matérielle CU/5/CI/5, vérifier l'intégralité du périmètre SAE avec une source autorisée J1979DA_202607 sans inventer le contenu. Lorsque le protocole et son gate sont terminés, reproduire sur le SHA exact le build APK Release signé et vérifié tel que pour v2.0.46, puis publier en prerelease sans fusion.

---

## Reprise SAE J1979 — 27/11/2026 — cohérence hôtes et CF/1

PR #117, branche `chore/unified-ci`. Base du lot 1bf6c9933f55c2c48173cfa7248ed7872dd64f73 ; avant cette note 93cda522bea945a2a2cde9e5423aeb326dcd6342 : 11 commits, 11 fichiers, +137/-17 selon comparaison GitHub. Objectif 10 000 lignes non atteint.

- Contexte Mode 01 : Python, Kotlin et C# rejettent les bits réservés du baseline PID 01 et les réponses positives ambiguës PID 01/1D ; régressions ajoutées. Ne pas sélectionner arbitrairement une réponse valide parmi des doublons contradictoires.
- Mode 02 : régressions Android et Windows avec même fixture CF/1 synthétique à deux frames, définitions distinctes du même PID, PID inconnu, contrôle VIN, empreinte, troncature et référence. Libellés Android FR/EN corrigés ; CLI Windows distingue le rejeu d'une capture native du rejeu d'un rapport applicatif. Ces tests sont écrits, pas exécutés.
- Reste à couvrir les variantes CF/1 changement DTC/VIN sur les deux hôtes, vérifier compilation et intégration matérielle CU/5/CI/5, obtenir la référence normative autorisée J1979DA_202607 et compléter la couverture sans inventer de définitions.
- C6 en pause, aucun autre protocole, aucun test/build/gate volontairement lancé ; aucune fusion ni APK. Gate final SAE J1979 puis APK Release signé/vérifié selon v2.0.46 sur SHA exact, prerelease sans fusion.

## Reprise SAE J1979 — 27/11/2026 — CU/5, CI/5 et projection CF/1

Base du lot : 04124ea274245301bc0cafa028899fb679288eea. Avant cette note : e9b2a79688fbf1843f80d453dc46497a565b3459 ; comparaison GitHub 38 commits, 33 fichiers, +1392/-79. Aucun gate ni test lancé. C6 en pause, pas d'autre protocole ni C8, pas de fusion.

- CU/5 reçu terminal de fermeture (12 octets, CU 05 05, taille LE32 et CRC32 LE32) requis côté Python/Java/C#. Export incomplet si absent ou invalide. Écran Windows branché à acquisition archive avec consentement distinct. Stockage en lecture seule, vérification en fin de lecture et libération du bail avant reçu. Propriétaire indépendant de carte intégré aux compositions locales ESP32/STM32, exclusivité contre nouveaux écrivains jusqu'au reçu. Qualification carte physique et intégration du fournisseur réel de snapshots restent ouvertes.
- Suites de régression archive C++ CI/5 et CU/5, Python, Java, C# ajoutées au code, non exécutées. Gate final unique selon AGENTS.md. Ne pas prétendre que les nouveaux tests passent.
- Catalogue Mode 02 dédié par frame/PID, projection CF/1 indépendante Python, Windows et Android. Schéma camarodiag-j1979-freeze-catalogue-v1, 25000 signaux max, CAN, pas de réemploi des définitions live. CLI Python inspect-freeze-catalogue / project-native-freeze / verify-native-freeze-projection. Tests Python synthétiques ajoutés ; compléter les tests croisés C#/Kotlin, revoir signatures et compilation et les libellés de sélection du catalogue. Les valeurs ne sont admises qu'après relecture VIN finale et stabilité du déclencheur DTC. Référence J1979DA_202607 autorisée toujours manquante, ne pas inventer.
- Avant clôture : audit de compilation complet et de couverture fonctionnelle, finaliser l'intégration carte réelle sans activer le firmware de découverte non qualifié, exécuter le gate protocol final. Une fois terminé, APK signé et vérifié selon la procédure v2.0.46 sur le SHA exact ; pas de fusion. Aucun APK produit pendant ce lot.

# Reprise SAE J1979 — stockage, archives CU/5 et CI/5 — 27/11/2026

PR #117, branche `chore/unified-ci`, base du lot `3ae7a3dcd2098ea634c58bf53540dd2e0adf62ea`. Exclusivement SAE J1979 ; C6 et autres protocoles en pause.

- MG/1 persistant, stockage CM/1 immuable : backend NVS ESP32 et flash STM32 à régions réservées, détection coupure/redémarrage, verrou de récupération. HAL FDCAN maintenance distincte de SPI. Aucun adressage mémoire ou câblage inventé ; aucun démarrage sur firmware découverte.
- Corrections HMAC CU/3-CU/4, révocation partielle, fenêtre fraîcheur incluant relecture de l'intention, délais bornés. Tests de stockage et régressions CU/4 Java/C# écrits et inscrits au gate, non exécutés.
- Inspection préfixe CM/1 sur Python/Android/C#, UI et CLI ; CRC invalide d'un enregistrement complet refusé, terminal absent jamais assimilé à une réussite.
- CU/5–CI/5 lecture seule distincte, récupération archive persistante malgré queue interrompue, preuve HMAC R/r, aucun Start ni commande de maintenance, sans effacement du verrou. Clients Android (sélection UI), CLI Windows et Python raccordés, preuves séparées. Restent tests dédiés CU/5/CI/5 et UI graphique Windows, revue de compilation, intégration et qualification matérielle des contrats de carte.
- Source autorisée J1979DA_202607 toujours absente : ne pas inventer les définitions. Pas de clôture ni de gate exécuté, pas d'APK. Après clôture logicielle et gate unique réussi, procédure v2.0.46 de release signée sur SHA exact sans fusion.
- Diff intermédiaire au SHA b03c78105162d04d38ac87573970c27c60182b02 : 75 commits, 54 fichiers, +2656/-123. Objectif 10000 lignes non atteint ; ne pas gonfler artificiellement.

---

# Reprise SAE J1979 — maintenance native CU/4, CI/4, CM/1 — 27/11/2026

PR #117, branche `chore/unified-ci`, base du lot `fa6d365ac48286953ded269d0d63c3cde7133f9a`. Exclusivement SAE J1979. C6 et autres protocoles en pause.

- Firmware : recette native Mode 04 et Mode 08 préparation EVAP, périmètre immuable ECM principal CAN classique, VIN, immobilité et régime, baseline puis intention persistante avant émission, tentative unique, état terminal après arrêt vérifié. CM/1 append-only avec CRC et relecture. CU/4 authentifié dédié, CI/4 distinct des mailboxes en lecture, tâches et composition ESP32/STM32 séparées, transfert ordonné des journaux. Les firmwares de découverte ne démarrent pas ces recettes.
- Hôtes Android, Windows, Linux : clients CU/4, inspection/rejeu CM/1, export original et JSON, double consentement explicite, marqueurs de tentative et résultat incertain, intégration UI Android/Windows. Aucune relance automatique ni déclaration de validation physique.
- Tests C++ recette/CI4 et Python inspection écrits ; intégration gate existant, aucun test ni compilation déclenché. Reste à compléter les régressions Java/C# CU4 et qualification des contrats de carte (stockage durable réel, bail, interverrouillages, ordonnancement et arrêt indépendant), puis revue globale. Ne pas activer les opérations sur la carte de découverte sans ces conditions.
- Catalogue exhaustif J1979DA_202607 : source autorisée toujours absente. Ne pas inventer de définitions ni annoncer conformité complète. Après clôture logicielle et gate unique réussi, APK Release signé et vérifié selon procédure v2.0.46 sur SHA exact, sans fusion. Aucun APK ou Release généré dans ce lot.
- Comparaison intermédiaire GitHub au SHA `03495cf8575b8241464855c5fc65710437b11275` : 67 commits, 49 fichiers, +4580/-26 lignes. Objectif 10000 lignes non atteint. Recalculer le diff final.

---

# Reprise SAE J1979 — CI/3 et captures interrompues — 27/11/2026

PR #117, branche `chore/unified-ci`, base du lot `44712c16ad4998deb238e51759cb28aa68fc0d3e`. Exclusivement SAE J1979 ; C6 et autres protocoles en pause. Au SHA `4e9e94bf41c3bd2e359cdd41767063dc5c961c62`, comparaison GitHub : 48 commits, 38 fichiers, +1149/-62 lignes. Objectif des 10 000 lignes utiles non atteint.

- Firmware : CI/3 pour acquisition native Mode 01 avec séquence 24 bits ; CI/2 conservé pour scan et trames figées. Même taille de paquet ; version fixée par le scope local, rejet croisé et pas de repli. Contrôle du délai absolu et du budget du scope sur fragments ; vérifier ensemble les deux MCU. Régression de bout en bout simulant plus de 65535 paquets écrite, non exécutée.
- Limite de preuves CL/1 : réserver avant requête la taille maximale de réponse ; terminal partiel EVIDENCE_LIMIT vérifiable par firmware et moteurs Android, Windows et Python, sans réponse tronquée ni faux succès.
- Capture interrompue : nouveau schéma distinct native-live-prefix-v1, seules les trames complètes CRC/ordre/sémantique valides sont inspectées ; rejet de corruption complète, pas de terminal ni preuve physique, empreinte et positions exactes, octets de fin non vérifiés. UI propriétaire Android/Windows, CLI Windows/Linux, vérification indépendante Python des exports des trois hôtes. Pas de projection catalogue ni CSV normal depuis un préfixe. Tests écrits.
- Correction statique des déclarations Java J1979 vers com.camarodiag.connectors et déplacement vérifié de CamaroDiagConnectorLiveCampaign.kt du chemin erroné vers le chemin Kotlin canonique, sans perte de contenu. Sélecteur de credential lié au contexte de véhicule, périphérique et génération.
- L'éditeur SAE identifie J1979DA_202607, révision du 16/07/2026, accès réservé : https://saemobilus.sae.org/standards/j1979da_202607-j1979-da-digital-annex-e-e-diagnostic-test-modes. Il manque le contenu autorisé des définitions exhaustives ; ne pas inventer de tables ni déduire conformité de la fiche publique. Restent aussi les services mutateurs natifs applicables et la revue globale de cohérence, puis gate unique de clôture. Le firmware n'est pas qualifié matériellement ; aucune activation mutatrice ajoutée dans ce lot.
- Aucun test, build ou checkpoint volontairement déclenché avant clôture ; aucun APK, Release ni merge. Après clôture logicielle réussie, APK Release signé et vérifié selon v2.0.46, SHA exact de la PR, prerelease sans fusion.

---

# Reprise SAE J1979 Mode 01 natif — intégration hôtes et exports — 27/11/2026

PR #117, branche `chore/unified-ci`, base `1f1cfc1153911885331d4a4cae750e18e6f1d20f`. Exclusivement SAE J1979, C6 et autres protocoles en pause. Au SHA `b7bb19636099dd276e6f647f6327b6c49f3f15b3`, comparaison GitHub : 48 commits, 32 fichiers, +1149/-34 lignes. Le volume de 10 000 lignes utiles demandé n'est pas atteint ; ne pas l'annoncer atteint.

- Android : sélection explicite CU/3 dans le panneau USB (exclusif de CU/1 et CU/2), état fonctionnel et ViewModel sous contrôle propriétaire, génération de connexion et VIN, conservation privée, export CL/1 et JSON avec SHA-256 et contexte ; affichage des compteurs et export CSV après rejeu du fichier original ; ressources FR/EN. Le raccordement bloqué au lot précédent a été effectué.
- Windows : GUI du pont avec capture, inspection et CSV CL/1, contrôle du VIN indépendant, consentement, port et session exclusive, CLI du connecteur et du pont, aide FR/EN, données de contexte de la recette. Linux : export CSV après rejeu, vérification des métadonnées déclarées de l'export.
- Catalogue documenté : Android/Windows acceptent directement les octets CL/1 et produisent le schéma natif du moteur Python ; aucune promotion en preuve de transport physique. Même jeu de capture synthétique sur Android et Windows ; tests de falsification, profil, HMAC, annulation, CSV, projection rationnelle, refus de mauvais VIN et de fichier tronqué. Tests Java/C# raccordés à la CI, non exécutés. La documentation de recette comprend commandes et cas attendus.
- Restant avant clôture logicielle : revue complète des nouveaux parcours, notamment séquences/limites de la liaison CI/2 et comportement des preuves partielles, périmètre natif des services mutateurs applicables sans activer matériel non qualifié, inventaire normatif par édition et catalogue J1979DA autorisé (non présent dans le dépôt), puis gate unique. Ne pas présenter le code committé comme compilé ou validé. Les essais matériels du propriétaire ne conditionnent pas la clôture logicielle.
- Aucun test, build ni checkpoint volontairement déclenché pendant le développement ; aucun merge, APK ou Release. Après clôture logicielle réussie seulement, produire APK Release signé et vérifié depuis SHA exact de la PR selon v2.0.46, prerelease sans fusion.

---

# Reprise du lot J1979 natif Mode 01 — 27/11/2026

PR #117, branche `chore/unified-ci`, base du lot `e9d143567078e99a021fe18cd53d190758d53a04`. Exclusivement SAE J1979 ; C6 et autres protocoles en pause.

- Firmware ESP32-S3 / STM32G4 : périmètre raw-only explicite VIN/PID/cycles/cadence/budget, admission par pages de PID, revalidation VIN, séquence indépendante CI/2, échéances, limites mémoire et transport. CU/3 authentifie le périmètre avec des domaines HMAC distincts ; CL/1 enregistre les observations et le bilan rejoué, sans revendiquer une preuve physique.
- Linux : client CU/3, inspection/rejeu CL/1 et projection via catalogue documenté depuis les octets originaux ; CLI et tests de falsification CRC valide.
- Windows : client natif et inspection hors ligne, commandes de la console du connecteur et du pont J2534.
- Android : profil et preuve CU/3, capture USB exclusive, rejeu CL/1, couche Kotlin de conservation privée et empreinte. Le raccordement complet de l'écran, de l'état ViewModel et des exports reste à faire : plusieurs lectures de fichiers par l'API GitHub ont retourné 404 ou un contenu incohérent avec l'ancre attendue. Ne pas considérer l'interface terminée.
- Tests firmware et Python ajoutés et test firmware inscrit à la CI, non exécutés ; compléter les tests Android/C# et qualification de la liaison réelle. Ne pas confondre code committé et recette validée.
- Catalogue J1979DA exhaustif : source normative autorisée toujours nécessaire, aucune définition inventée. Pas de fusion, pas d'APK, pas de gate intermédiaire volontairement déclenché. Après clôture logicielle : gate de validation puis APK Release signé et vérifié selon v2.0.46, depuis le SHA exact, prerelease sans fusion.
- Les chiffres du lot se vérifient par comparaison GitHub avec la base ci-dessus ; objectif de 10 000 lignes utiles non atteint à ce stade.

---

## Reprise — SAE J1979 exclusivement, projection documentée multiplateforme (27 novembre 2026)

PR #117 / chore/unified-ci. Demande propriétaire : grands lots de 10 000 lignes utiles et une dizaine de commits, exclusivement SAE J1979 ; C6 et les autres protocoles en pause. APK Release signé uniquement après clôture logicielle validée, selon le précédent v2.0.46, sans fusion.

- Base de ce lot : 7fbf713fcb2ff4e5bebdd14c948cc0e66aa8a1f1. Au SHA fad8fcc7a28a8448c9a0f1146c11377b98eda9b5, comparaison GitHub : 37 commits, 27 fichiers, +2391/-11. Objectif de 10 000 lignes non atteint ; ne pas le revendiquer.
- Windows : catalogue strict déclaratif et calcul rationnel exact, rejeu applicatif Mode 01 brut (VIN initial/périodique/final, inventaires, chronologie, corrélation des réponses, état terminal), empreintes, sortie exclusive ; commande --j1979-project-catalogue, GUI tests fonctionnels et ressources FR/EN.
- Android : parseur JSON strict borné, même moteur de catalogue et rejeu applicatif, imports SAF avec empreintes et relecture des fichiers avant publication, contexte propriétaire/véhicule/session, export autorisé et panneau tests fonctionnels FR/EN.
- Python : verify-local-projection pour vérifier les exports natifs contre le rapport original et le rejeu indépendant ; rejet des alias ambigus, PID base64 non canonique et incohérences. Les exports locaux Android/Windows ne revendiquent pas un rejeu indépendant du transport.
- Régressions C#, Kotlin, Python ajoutées (valeurs 64 bits, rationnels, présence, sentinelles, entrées invalides, annulation, incohérences de VIN/bitmap). Aucun test, build ni CI lancé conformément au gate de fin de protocole. Ne pas présenter ces tests comme passés.
- Prochain périmètre : obtenir la référence normative autorisée J1979DA et intégrer ses définitions vérifiables (pas de tables fictives), compléter acquisition Mode 01 raw-only continue côté firmware natif et clients CU/CI avec scope authentifié et séquence de preuves, vérifier la couverture et cohérence complète J1979, puis lancer le gate unique de clôture. Aucun essai physique revendiqué.
- Après gate réussi seulement : reprendre le workflow Release APK de la v2.0.46 sur SHA exact de la PR, vérification de signature et publication prerelease sans fusion ; vérifier les limites d'une clé éphémère pour l'installation par-dessus un APK signé par une autre clé. Aucun APK généré durant ce lot.

## Reprise — correction Android et SAE J1979 exclusivement (27 novembre 2026)

PR #117 / chore/unified-ci. Demande propriétaire : corriger l'affichage des capacités de l'interface OBD-II sur téléphone, poursuivre exclusivement SAE J1979 (mettre C6 en pause pour ce lot), puis APK Release signé selon v2.0.46 après clôture logicielle validée, sans fusion.

- Android : la branche avait déjà remplacé la rangée de badges débordante par quatre lignes explicites. Les deux colonnes ont désormais des largeurs contraintes, les boutons de simulation sont empilés et le titre déconnecté est traduit sans doublon. Le quatrième indicateur est la lecture des réponses diagnostiques longues (ATAL). Commit 8fa2aa2025afc72e3141250eddbafebfd8fd637f ; rendu sur téléphone non vérifié.
- J1979 : rejeu des enregistrements ELM legacy numériques et bruts ; comparaison intégrale des trames projetées avec le texte original, bornes de taille, rejet de la contradiction ATDPN et du PID00 initial non conforme, validation des statuts de l'inventaire VIN. Préservation de l'ancien callback Python qui ne produit qu'un numéro de protocole et de la distinction J2534 sans checksum exposé. Régressions ajoutées (transcript manquant, altéré malgré CRC valide, autre source, probe contradictoire et étapes VIN échouées). Commits daf38049ec81f156cf76b1a2a4a90591c700494c, 79a236c8cfc3991c93d34632df0ac87400e9a827, 4c3181f5cd7fc759968af4dc672e93dde9eec0b2.
- Aucun test, build ou checkpoint intermédiaire. Le catalogue normatif complet n'est pas disponible dans le dépôt ; acquisition de la référence autorisée et intégration des définitions documentées sur les hôtes, couverture firmware et gate de clôture restent à faire. SAE J1979 non terminé. Aucun travail C6, aucune fusion, aucun APK ni Release. Ne pas annoncer les 10 000 lignes atteintes.

## Reprise — J1979 : capture Mode 01 brute et catalogue documenté (27 novembre 2026)

PR #117 / chore/unified-ci. Continuer le chantier C6 et le protocole SAE J1979; C8 reste en dernier.

- Mode 02 : corrections de rejet des réponses applicatives vides, de limites de délai CU/2 et du code retour CLI natif si les trames ne sont pas stables. Revue statique seulement.
- Mode 01 : option explicite raw-only dans les CLI Python et Windows, dans l'interface Windows et dans les tests fonctionnels Android. Sélection de PID annoncés par bitmap, contrôle VIN et de la source; préservation des réponses brutes, sans unité, valeur numérique ni extrapolation. Compteurs séparés des mesures décodées et exports JSON/CSV. Rejeu hors ligne du rapport et, pour Android CAN brut, comparaison de la réponse avec les trames ISO-TP du répondant sélectionné.
- Catalogue hors ligne : nouveau module j1979_catalogue.py, CLI camarodiagconnectors-j1979-catalogue (inspect-catalogue, project-live, verify-projection). Définitions déclaratives bornées, référence locale et SHA-256 épinglés indépendamment, contrôle de la largeur et du protocole, extraction de bits, signe, échelles rationnelles exactes, sentinelles, présence conditionnelle et énumérations. Projection séparée de la capture originale, sans authentification ou conformité normative prétendue. Aucun catalogue SAE J1979DA moderne n'a été inventé ou inclus : obtenir la référence autorisée et compléter les définitions documentées.
- Tests unitaires de projection ajoutés, non exécutés. Aucune compilation ni CI intermédiaire, conformément à la consigne de validation en fin de protocole/chantier. Pas de release ni de fusion. Prochaines tâches : revue de cohérence complète du nouveau mode brut (transport legacy, sérialisation Android et Windows), scénarios de replay multi-hôte, intégration des catalogues documentés Windows/Android, clôture des points J1979/C6 avec gate unique lorsque le périmètre est terminé. Ne pas déclarer de validation physique.

## Reprise — SAE J1979 Mode 02 natif et legacy multi-hôtes (27 novembre 2026)

- PR #117 / chore/unified-ci, base du lot 75206349ac903cb0f14f2b9204ceaed7790222b4. CU/2 et CF/1 : clients Windows et Android, capture USB exclusive sous autorisation, profil canonique, HMAC séparé de CU/1, limites de taille et de temps, sauvegarde brute, rejeu déterministe et export JSON. Écrans propriétaires et CLI Windows, écran Android. Comparaison du fichier persistant et du résultat, SHA-256 exporté. Linux : même contrôle de persistance, commande hors ligne verify-native-freeze. Le credential ne prouve pas la provenance physique.
- Mode 02 legacy : Linux ELM série, Android ELM/STN, Windows J2534. J1850 PWM/VPW, ISO 9141-2, ISO 14230 slow/fast init, sélection explicite de la source des réponses, VIN reconstitué sur cinq fragments et contrôle du protocole, inventaire par trame et PID sélectionnés. Requêtes fonctionnelles : aucune affirmation d'adressage physique. Les checksums ELM sont vérifiés ; J2534 conserve les en-têtes fournis par le pilote sans prétendre vérifier le checksum absent. Commande verify-legacy-freeze pour le rejeu indépendant. Les trames optionnelles constructeur restent brutes.
- Firmware CI/2 : séquence indépendante côté endpoint et client. VIN initial avant Mode 02, ordre de trames du périmètre approuvé, inventaire et déclencheur avant les valeurs, PID annoncés seulement, VIN final, refus de toute requête supplémentaire. Régression native pour VIN erroné et saut d'étape.
- Tests de régression C++, C#, Java et Python écrits/raccordés, non exécutés. Aucun build, CI intermédiaire, merge, Release, APK signé ou test physique. Les changements sont des implémentations de développement non validées. À reprendre : revue de cohérence des exports, gestion des interruptions et preuves partielles, catalogue J1979DA moderne, qualification de la chaîne réelle, validation au gate de clôture de SAE J1979 et C6. C8 non démarré.

## Reprise — SAE J1979 Mode 02 multi-trames sur hôtes et connecteurs (27 novembre 2026)

- PR #117 / chore/unified-ci. Windows : recette Mode 02 physique explicite, CLI `--j1979-freeze`, dialogue FR/EN, rapport JSON exporté sans remplacement, garde de session J2534, contrôle du VIN initial/final et déclencheur initial/final. Android : recette ELM/STN sous mutex/epoch, vérification du profil ATDPN et restauration, écran tests fonctionnels et export JSON. Linux : rejeu indépendant des exports Windows et Android avec reconstruction des réponses ISO-TP ELM du calculateur sélectionné.
- Firmware : périmètre immuable VIN/trames/PID, contrôle indépendant des requêtes CI/2 et des réponses, campagne bornée, flux CF/1 à séquence/CRC, authentification CU/2 séparée de CU/1 avec approbation locale. Composition ESP32-S3 et endpoint STM32 scoped ; aucun changement de découverte ni activation physique automatique. Python : CLI `camarodiagconnectors-j1979-freeze-native capture|inspect`, capture brute exclusive et rejeu du plan/terminal. Les preuves de credential et d'intégrité restent distinctes de la provenance matérielle.
- Tests de régression C#/Kotlin/Python/C++ ajoutés et raccordés au gate de clôture ; aucun test exécuté ni compilation/CI intermédiaire. Restent les clients USB natifs CU/2 Windows et Android, les parcours legacy multi-trames si documentés, le catalogue J1979DA moderne, la qualification physique et la validation de clôture. C6 et SAE J1979 ouverts ; C8 non démarré. Pas de merge, Release ni APK signé.

## Reprise — C6 / historique multiplateforme et SAE J1979 Mode 02 explicite (27 novembre 2026)

- PR #117 / chore/unified-ci. C6 : rejeu indépendant Python du format natif Windows (empreintes, secteurs, identité, compteurs, états et transitions) ; protection de la destination d'export Windows unitaire. Android : sélection/ordre de 2 à 8 dossiers SAF, comparaison de préfixes de journaux, empreintes et inventaires originaux, contrôle de contexte compte/véhicule, relecture avant export JSON portable, interface FR/EN. Régressions Kotlin et Python écrites.
- SAE J1979 : correction de validation de largeur des PID de richesse multibancs côté Python ; campagne Linux Mode 02 explicite de 1 à 8 trames, support bitmap propre à chaque trame, déclencheur PID02, sélection de PID annoncés, contrôle VIN initial/final et déclencheur après mesures. Valeurs des trames optionnelles brutes, sans échelle OEM présumée. Le scan historique 00 et le firmware ne changent pas. Commandes `camarodiagconnectors-j1979-freeze` et `camarodiagconnectors-offline verify-freeze`. Rejeu de la campagne depuis les observations, régressions écrites. Windows/Android acquisition live multi-trames et firmware restent à raccorder.
- Aucun test exécuté, aucun build ni checkpoint intermédiaire, aucune fusion, aucune Release. C6 et SAE J1979 restent ouverts ; C8 non démarré. Aucun essai matériel ou qualification physique revendiqué.

## Reprise — C6 / historique des preuves de récupération (27 novembre 2026)

- PR #117 / chore/unified-ci : historique natif Windows de 2 à 8 journaux ordonnés explicitement, vérification de chaque inventaire, préfixe octet par octet, identité et enveloppes originales invariantes. Comparaison des états enregistrés, refus des divergences et des extensions après état terminal, relecture de toutes les sources avant export JSON exclusif.
- Interface Windows : sélection/réorganisation des journaux, présentation FR/EN, état et empreintes des captures, transitions, avertissement hors ligne. Aucun accès ECU ni autorisation de restauration.
- CLI Python : rejeu indépendant des rapports d'historique Python via `verify-recovery-history-report`, contrôle des champs et de la stabilité des sources, identité Android attendue effectivement comparée et protection des répertoires de sauvegarde lors des exports. Le schéma JSON d'historique natif Windows reste distinct du schéma Python ; le rejeu croisé de ces deux formats reste à intégrer.
- Régressions Python et C# ajoutées, non exécutées. Aucun build, checkpoint CI, merge ni Release. C6 et SAE J1979 restent ouverts ; C8 non démarré. Les preuves hors ligne ne constituent ni preuve matérielle ni autorisation de programmation.

## Reprise — SAE J1979 / richesse quatre bancs et cycle courant (27 novembre 2026)

- PR #117 / chore/unified-ci : PID 06–09 et 55–58 à longueur variable (un/deux octets), valeurs par banc, attribution du second octet uniquement avec preuve positive PID 1D du calculateur sélectionné. Une absence de preuve n'établit pas l'absence de banc ; conserver l'octet brut, sans inventer de valeur. PID 41 séparé du PID 01 : support, activation et complétude du cycle courant, états essence/diesel, bits réservés et incohérences.
- Décodeurs et projections Android/Kotlin, Windows/C# et Linux/Python ; scans CAN/legacy/USB, console, affichages diagnostic, export JSON et vérification indépendante. Live : admission PID 1D si annoncé, statistiques par canal, CSV et comparaison de rapports sans imputation des bancs manquants. Mode 02 frame 0 pris en charge par les projections de richesse corrélées.
- Lot précédent conservé : inspections indépendantes des rapports de mutation legacy/CAN et de découverte legacy, commandes CLI, renforcement des preuves pré-effacement. Aucun nouveau droit de mutation firmware.
- Régressions écrites pour Python/Kotlin/C#/C++ et intégrations non compilées/non exécutées conformément à AGENTS.md. Catalogue J1979DA moderne et couverture firmware restant à compléter. J1979 et C6 ouverts ; C8 non démarré. Aucun lancement CI intermédiaire, aucune fusion ni Release.

## Reprise — SAE J1979 — moniteurs et vérification legacy (27 novembre 2026)

- PR #117 / chore/unified-ci : 79 UASID CAN historiques (Annexe E 2006), décodeurs Mode 05 standard TID 01–0A (Annexe C), distinction du Mode 06 legacy et des échelles OEM. Projections Android/Windows/Linux, réexamen des captures natives, affichage réseau et USB. Correction du courant large bande personnalisé (PID 4F, complément à deux), sans changer l'encodage par défaut.
- Nouvelle commande Python hors ligne `verify-legacy --report ... --vin ... --output ...` : reconstruction des réponses sélectionnées, vérification des chaînes d'inventaire, VIN, défauts, mesures et champs dérivés pris en charge. CRC/checksum ELM contrôlé ; pas de prétention de checksum pour le pilote J2534. Aucun rapport anonyme promu en preuve physique.
- Régressions Python/Kotlin/C# écrites ; aucune compilation ni exécution de tests intermédiaires conformément à AGENTS.md. Les anciens rapports et valeurs brutes sont conservés. Le catalogue J1979DA moderne exhaustif et les cas firmware restant ouverts doivent être traités avant le gate de clôture ; ni SAE J1979 ni C6 ne sont déclarés terminés. La demande de prerelease APK signé après clôture validée reste applicable ; aucun lancement de Release ni merge.
 
## Reprise — 27 novembre 2026 — SAE J1979 / échelles par calculateur

- PR #117, branche chore/unified-ci : moteur contextuel Mode 01 PID 4F/50 sur Android, Windows et Linux ; dépendances MAP, MAF, lambda commandée et sondes large bande ; projection Mode 02 frame 0.
- Inventaire corrélé, distinction absence démontrée / configuration reçue / non vérifiée, aucune réutilisation entre ECU. Acquisition continue conditionnée à la configuration nécessaire, exports réseau/legacy/USB et vérification indépendante Python. Affichage contextuel Android réseau ; les anciennes projections restent disponibles pour compatibilité et ne sont pas la référence contextuelle.
- Réconciliation des sources Kotlin dupliquées sous com/camaradiag et com/camarodiag (chemin canonique : camaro + diag), conservation des versions enrichies. Régressions ajoutées Python/Kotlin/C#/C++, non exécutées.
- Restent la qualification des échelles (notamment courant large bande personnalisé selon édition normative), les parcours d'affichage historiques/natifs, les cas de protocole encore ouverts et la validation globale de clôture. Firmware natif toujours lecture seule ; pas de déclaration de conformité physique. C6 demeure ouvert. Aucun APK, merge, compilation ou CI déclenché par ce lot.

## Reprise — SAE J1979 diesel et états catégoriels (27 novembre 2026)

- Extension du catalogue multicanal : 18 PID supplémentaires (67 au total, 230 champs potentiels), notamment AECD 32 bits, NOx, réactif SCR, FAP, oxygène, compteurs d'incitation. Masques de présence, plages alternatives EGR/pression et longueurs exactes.
- Décodeurs d'états catégoriels pour 17 PID Mode 01 : carburant, boucle de régulation, air secondaire, présence des sondes, norme déclarée, PTO, turbo, zones NTE, régénération, PM, WWH et incitation NOx. États distincts des moyennes numériques. Diagnostic Android, console et scans CAN/legacy Windows, scans CAN/legacy Python ; vues dérivées CJ/1 et vérification réseau Python. Firmware vérifie les longueurs et bits réservés sans autoriser d'écriture. Ancienne projection des 49 PID vérifiable séparément.
- Régressions Python, Android, Windows et C++ écrites mais non exécutées. Accès GitHub aux deux sources Android J1979NetworkCampaign.kt / ElmJ1979LegacyRead.kt renvoie 404 malgré leur présence dans la liste de fichiers PR : intégration des nouveaux états dans ces deux parcours et correction de la sélection RAW à reprendre, sans recréer de fichier existant.
- Catalogue J1979DA encore incomplet, échelles dépendantes des PID 4F/50 à traiter, activation matérielle firmware non démontrée. Mode 08 EVAP normalisé historique déjà implémenté côté hôtes, pas de TID d'actionnement inventé. C6 et J1979 restent ouverts. Aucun gate intermédiaire, merge, APK signé ou Release.

## Reprise — SAE J1979 Mode 01 multicanal (27 novembre 2026)

- 49 PID multicanaux / 144 champs potentiels : O2, couple, débit, températures, EGR, admission, injection, turbo, échappement, DPF et durées. Décodeurs stricts Kotlin/C#/Python, longueur exacte, masques de présence, signés/non signés, absence distincte de zéro ; pas d'attribution de banc O2 non justifiée. Sous-ensemble historique, pas le J1979DA complet.
- Intégrations diagnostic Android, Windows J2534, Linux/Python, réseau/legacy, projections USB natives et relecture indépendante des rapports. Enregistrement continu sur les trois plateformes, statistiques isolées par canal, export CSV multicanal compatible avec l'ancien en-tête scalaire ; legacy limité à cinq octets de données par PID multicanal. CJ/1 RAW conservé.
- Régressions écrites Android, Windows et Python, non exécutées selon AGENTS.md. C6 et SAE J1979 ouverts. Reste catalogue complet, Mode 08 et intégration firmware ; aucune CI de clôture, fusion ou APK signé. Release après validation de clôture uniquement.

## Reprise — SAE J1979 Mode 09 étendu (27 novembre 2026)

- Décodage 08/0B IUPR essence/diesel, 0D/0F et 0A legacy, compteurs non signés, dénominateurs nuls, longueurs exactes et fragments corrélés. Compteur legacy 07 partagé par 08 et 0B ; correction firmware du classement des types 0B/0C/0D/0E/0F, sans revendiquer l'activation physique legacy.
- Intégration Android (diagnostic, multi-ECU, legacy, projection USB), Windows (J2534 et USB), Linux/Python (CAN/legacy, capture et inspection). Export des valeurs étendues et affichage FR/EN Android. CJ/1 garde son statut RAW historique ; les nouvelles valeurs sont des vues dérivées, pas un changement rétroactif du format.
- Régressions ajoutées, non exécutées. SAE J1979 et C6 restent ouverts. Catalogue J1979DA et fonctions Mode 08 encore à compléter ; aucune CI de clôture, Release ou fusion. Demande APK signé inchangée, après clôture validée.

## Reprise — SAE J1979 / demande de Release signée (27 novembre 2026)

Lot Mode 06 CAN : 16 UASID historiques ISO 15031-5:2006, conversions Android/Windows/Linux, mots signés, limites et valeurs inconnues conservées, export structuré Windows/Linux. Tests de régression écrits, non exécutés (pas de checkpoint avant clôture). Les anciennes preuves natives CJ/1 restent inchangées. Le catalogue J1979DA complet, les InfoTypes et contrôles normalisés encore manquants et la couverture firmware restent à terminer avant le gate de clôture. Ne pas déclarer SAE J1979 terminé sur ce seul lot.

Demande du propriétaire : clôturer SAE J1979 puis produire un APK Release signé comme v2.0.46, sans fusionner PR #117. Procédure précédente : workflow `.github/workflows/release-pr117-apk.yml` sur main, épinglé sur le SHA de la PR, compilation avec clé éphémère, signature et vérification séparées, publication prerelease. Référence historique : commit main `036249d7d2e5429495182a0840f3fb32e1a4ac30`, tag `v2.0.46-pr117-26009f1`. Réutiliser après succès du gate J1979, sans modifier la release précédente, ni supprimer la branche. Aucun workflow Release déclenché dans ce lot.

## J1979 et C6 — relecture croisée des preuves et historique (27/11/2026)

- J1979 : `verify-j1979-capture` rapproche le binaire CJ/1 et le rapport natif Android/Windows ou Python, avec limites de taille, SHA-256, relecture indépendante, contrôle du profil, de chaque étape et des champs dérivés, du résumé et des compteurs. Comparaison VIN indépendante facultative. Un rapport négatif ou annulé ne devient pas positif ; aucune authentification de la capture ni qualification physique.
- C6 : `verify-recovery-history` inspecte deux à huit instantanés Android ou Windows explicitement ordonnés, compare les journaux octet pour octet (extension stricte), cible/métadonnées et empreintes des enveloppes originales ; refuse doublons, forks, rollback et changements de preuves. Dernier état enregistré distinct de l'état ECU réel. Aucune autorisation de restauration.
- Les deux commandes exportent un JSON exclusif, les régressions sont écrites mais non exécutées ; documentation FR/EN dans `docs/PROTOCOL_FUNCTIONAL_RECIPES.md`. C6 et SAE J1979 restent actifs. Aucun gate intermédiaire, merge, Release ou essai matériel. Ce lot n'atteint pas l'objectif de 10 000 lignes utiles ; ne pas prétendre à une clôture.

## C6 — inspection hôte multiplateforme des sauvegardes ECU (27/11/2026)

- CLI offline verify-recovery pour journaux Android hash-chaînés et Windows E39/E39A JSONL, inventaire borné des secteurs originaux, vérification des enveloppes Java writeUTF et JSON, identité déclarée, séquences, empreintes de chaque fichier et SHA256 composite compatible applications, relecture indépendante des sources. Comparaison facultative de l'empreinte attendue et du BIN complet E39, rapport exclusif. Pas d'adressage générique des BIN Android ni écriture/restauration ECU. Régressions écrites non exécutées. C6/J1979 ouverts.

## SAE J1979 — enregistrement legacy Android ELM/STN (27/11/2026)

- Extension du moteur d'enregistrement Android aux cinq variantes legacy négociées : source de réponse documentée, PID00/ATDPN et fragments VIN avant admission et aux contrôles périodiques/final, séparation des trames d'origine et du payload normalisé. Configuration et restauration ELM exclusives, interface et exports JSON/CSV existants, aucun adressage physique revendiqué. Tests écrits non exécutés, aucune qualification matérielle. C6/J1979 restent ouverts.

## SAE J1979 — enregistrement legacy J2534 Windows (27/11/2026)

- Les cinq variantes J2534 legacy sont accessibles depuis le même enregistreur privé Windows, sélection de la variante/source/VIN, confirmations distinctes de la portée fonctionnelle. Réassemblage VIN 0900/0901/0902 sur la source filtrée, traces du pilote distinctes de la réponse normalisée, budget logique partagé, cycles et statistiques réutilisés, CLI --j1979-legacy-live et JSON/CSV. Pas de prétention d'adressage physique ou de contrôle du checksum par l'application J2534 ; aucun Mode 04/08. Régressions écrites non exécutées, C6/J1979 ouverts.

## SAE J1979 — enregistreur legacy ELM hôte (27/11/2026)

- Nouvelle recette continue sur les cinq variantes ELM, source documentée et VIN vérifié par cinq fragments avec PID00 et ATDPN à chaque contrôle d'identité. Moteur de cycles réutilisé avec budget par requête logique et conservation de toutes les trames brutes, distinction explicite entre réponse normalisée et transport legacy. CLI, JSON/CSV, documentation FR/EN, régressions écrites non exécutées. Aucun adressage physique revendiqué, aucune mutation. C6/J1979 ouverts.

## SAE J1979 — enregistrement continu Android ELM/STN (27/11/2026)

- Moteur Mode 01 numérique sur adresse physique explicite, VIN et ATDPN initial/périodique/final, inventaire de support, cycles à budget global et mesures horodatées indépendantes, statistiques, préfixe d'annulation conservé après restauration du profil. Intégration dans tests privés Android, paramètres FR/EN, affichage progressif, JSON et CSV dans stockage autorisé. Aucune mutation ni qualification physique. Tests écrits non exécutés ; C6 et J1979 ouverts. Chemins Kotlin canoniques contrôlés avant publication.

## SAE J1979 — enregistrement de mesures Windows (27/11/2026)

- Moteur de cycles Mode 01 numériques J2534, sélection explicite de PID confirmés par bitmaps, contrôle VIN initial/périodique/final, horodatage et statistiques, délais et annulation avec préfixe. CLI --j1979-live, écran privé FR/EN avec affichage progressif borné, JSON/CSV exclusifs et contrôle de l’autorisation originale. Régressions écrites non exécutées ; C6/J1979 ouverts, aucune qualification matérielle.

## SAE J1979 — enregistrement de mesures physiques Linux (27/11/2026)

- Nouveau moteur de cycles Mode 01 numériques, VIN initial/périodique/final, inventaire continu des PID choisis, contrôle strict des formes, temporisation sans rattrapage en rafale, horodatage individuel, conservation du préfixe, statistiques des seules valeurs vérifiées. CLI SocketCAN avec JSON et CSV privés exclusifs, régressions écrites non exécutées. Aucune mutation ni qualification réelle ; C6/J1979 ouverts.

## C6 — rapport Android de récupération et revalidation à l’export (27/11/2026)

- Inspection : empreintes individuelles des enveloppes, journal et audit complet. Affichage FR/EN des compteurs d’audit. Export JSON lié à l’URI et au rapport vérifié affiché, nouvelle inspection avant écriture et avant publication du fichier SAF, relecture exacte du JSON. Une modification du dossier invalide le résultat affiché, les preuves incomplètes restent visibles mais ne sont pas exportées comme vérifiées. Régressions écrites non exécutées. C6/J1979 ouverts, aucune CI intermédiaire.

## SAE J1979 — découverte et campagnes CAN multi-ECU Windows (27/11/2026)

- Découverte classique J2534 11/29 bits à profil explicite 33–36, PID00 seul, filtre RAW et purge, classification des sources et conflits, campagnes physiques distinctes sur les seules sources confirmées, budget partagé et VIN facultatif. Nouvelle CLI --j1979-network et écran privé FR/EN, JSON exclusif, export lié à l'autorisation originale. Régressions écrites, non exécutées. Aucun merge, Release, CI intermédiaire ni qualification réelle. C6 et J1979 restent ouverts. Le compteur précédent affichant plus de 10 000 additions incluait quatre fichiers Android préexistants comptés intégralement comme ajoutés ; ne pas le présenter comme développement net.

## SAE J1979 — découverte CAN Linux et campagne multi-calculateurs (27/11/2026)

- SocketCAN RAW classique, découverte PID 00 fonctionnelle 11/29 bits à famille explicite, filtration et décodage bornés, classification par répondant avec réponses conflictuelles exclues. Nouveau CLI : découverte seule ou liste de sources explicitement confirmées, campagnes ISO-TP physiques séparées à budget partagé, VIN facultatif strict par ECU, JSON exclusif et synchronisé. Pas de scan implicite des sources non sélectionnées ni fallback. Régressions écrites non exécutées, aucune preuve matérielle. C6/J1979 ouverts.

## SAE J1979 — intégration Android de la lecture legacy par source (27/11/2026)

- Recette dédiée Android, source explicite et VIN attendu du véhicule sélectionné, session ELM exclusive ATH1 et restauration du profil, vérification PID00/ATDPN, inventaires et mesures typées, DTC, readiness, VIN/CALID/CVN, freeze et moniteurs legacy. Export JSON dans les tests privés, conservation des autres trames en preuve sans mélange des mesures. Pas de mutation ni revendication d'adressage physique, pas de qualification réelle. Régressions écrites sur les cinq variantes, non exécutées. C6/J1979 ouverts.
- Nouvelle consigne propriétaire : lots de 10 000 lignes minimum de développement utile, sans découpage ou remplissage artificiel ; indiquer le volume effectivement publié et les éventuels écarts.

## C6 — parité CDJ/1 Android et Windows (27/11/2026)

- Android : inspection CDJ/1 sur deux acquisitions bornées, empreinte SHA-256, transaction/manifeste facultatifs, rapport JSON sans autorisation de programmation ni restauration. Écran FR/EN avec nouvelle inspection, sélection du dossier CamaroDiag autorisé et export via le stockage vérifié existant, nouvelle acquisition avant publication. Régressions de capture et JSON écrites sans exécution. Windows : traitement explicite des erreurs de taille et de changement de checkpoint. Les deux plateformes ne prétendent pas authentifier les preuves ni qualifier la récupération physique. C6/J1979 ouverts, aucune CI intermédiaire, fusion ou Release.

## J1979 — recettes legacy Windows : résultat structuré et contrôle VIN (27/11/2026)

- Recette J2534 legacy : inventaires par mode et sonde, DTC zéro distinct d'inconnu, mesures Mode 01/02, readiness, déclencheur freeze, CALID/CVN/VIN et résultats encodés Mode 05/06. Contrôle VIN facultatif dans la sélection GUI et CLI --vin ; arrêt avant les autres mesures si discordant ou indisponible, découverte sans VIN. Présentation structurée et ressources FR/EN, préservation du résultat lors d'une erreur de fermeture. Aucun changement mutateur ni preuve de couverture véhicule. Régressions écrites, non exécutées. C6/J1979 ouverts.

## C6 — rapport CDJ/1 et export de preuves connecteur (27/11/2026)

- Lecture bornée et double acquisition des 64 octets, SHA-256 de l'instantané, comparaison optionnelle transaction/manifeste via CLI, export JSON exclusif réévalué avant publication. Windows : sélection CDJ/1 distincte du journal E39, export du rapport correspondant, états localisés FR/EN et conservation des avertissements utiles ; aucune autorisation implicite. Rapports corrompus de taille exacte exportables comme preuves négatives, fichiers de taille incorrecte sans empreinte non exportables. Régressions CLI/JSON écrites non exécutées ; C6/J1979 ouverts, aucune CI intermédiaire.

## C6 — rapport de récupération Windows exportable (27/11/2026)

- Rapport JSON hors ligne E39 : identité déclarée, état journal, secteurs, hash des enveloppes et preuves, nombre d'octets contrôlés, comparaison BIN optionnelle et absence explicite d'autorisation de restauration. Relecture complète avant export et création exclusive, rejet du rapport si les preuves affichées ont changé. L'écran remplace le résultat précédent au lieu d'ajouter une comparaison à un ancien journal. Ressources FR/EN, régressions écrites non exécutées. Aucun accès ECU ni qualification matérielle. C6/J1979 ouverts.

## SAE J1979 — recette legacy ELM attribuée au répondant (27/11/2026)

- Nouvelle découverte PID 00 avec en-têtes et checksums, classification individuelle des répondants (support, conflit, refus), confirmation de la variante et aucun repli anonyme. Le CLI Python accepte --source discover ou un identifiant documenté et --vin facultatif ; la recette filtre les réponses du calculateur choisi, conserve toutes les trames en preuve et exporte les inventaires, VIN/CALID/CVN, DTC, mesures, readiness, freeze et moniteurs. Pas de requête mutatrice, pas d'adressage physique revendiqué, pas de couverture intégrale. Régressions sur les cinq variantes et CLI écrites, non exécutées. C6/J1979 restent ouverts ; aucune CI intermédiaire, fusion ou Release.

## Lots J1979 et C6 — reprise du 27/11/2026

- Dix commits fonctionnels successifs sur PR #117 : échéances et annulation ELM legacy, contrôle du répondant et NRC terminal J2534 legacy, conservation du rapport CAN SocketCAN après échec de fermeture, mesures numériques legacy anonymes de largeur vérifiée, identité des enveloppes de sauvegarde Android, identité du journal actif Android, contrôle VIN optionnel intégré au scan CAN Windows (ressources FR/EN), lecture bornée des enveloppes Windows, DTC legacy structurés par réponse et résultats Mode 05/06 et déclencheurs de trame figée legacy structurés sans attribution inventée.
- Les tests de régression ont été ajoutés ou étendus, sans exécution intermédiaire conformément à la règle du propriétaire. Les identités de fichiers restent dépendantes du support du système et ne garantissent pas l'atomicité des chemins. Les données de moniteurs sont encodées, pas des verdicts ou valeurs physiques certifiés. C6 et J1979 restent ouverts ; aucun merge, Release ou gate de clôture.
- Demande du propriétaire pour cette reprise : au moins dix commits fonctionnels, sans découpage artificiel. Poursuivre les lots substantiels et privilégier les fonctions intégrées et la clôture effective.

## J1979 — intégration des recettes CAN : VIN Linux et annulation Windows (27/11/2026)

- SocketCAN : paramètre VIN facultatif vérifié avant ouverture, comparaison sur première lecture ; arrêt avant les autres requêtes en cas de VIN discordant/non vérifié, export JSON du résultat et code non nul. Windows J2534 : conservation du préfixe accepté lors d'une annulation opérateur, uniquement si l'autorisation initiale reste valable ; aucune publication après expiration/remplacement. Inventaire indisponible distinct de partiel, ressources FR/EN. Régressions écrites sans exécution ; C6/J1979 ouverts, aucune CI intermédiaire, fusion ou Release.

## C6 — revalidation du préfixe journal aux frontières matérielles (27/11/2026)

- Android relit le journal actif après le contrôle alimentation/identité et avant l'effacement, puis après le marqueur final ; un rollback vers un préfixe pourtant valide invalide définitivement le journal actif. Windows vérifie le préfixe du journal sur descripteur et chemin avant/après la relecture des originaux ; une divergence invalide également l'écriture du journal lui-même. Correction d'une ancienne attente de test incompatible avec l'invalidation définitive. Régression Android écrite, non exécutée. Aucun changement de capacité matérielle, aucun test intermédiaire, fusion ou Release. C6/J1979 ouverts.

## J1979 — recettes CAN physiques : réponses brutes, échéance et interruption (27/11/2026)

- Windows J2534 et Linux SocketCAN distinguent désormais RAW de PASSED dans les étapes, sans décodage inventé ; les réponses reçues hors budget restent brutes et ne publient pas de mesure/VIN. Linux conserve le préfixe lors de Ctrl+C pendant un échange, arrête les transmissions et synchronise le rapport JSON exclusif sur disque. Les observations antérieures restent des observations, non une preuve physique. Régressions Windows/Python écrites, non exécutées. C6/J1979 ouverts, aucune CI intermédiaire, fusion ou Release.

## C6 — nettoyage borné du staging de récupération Android (27/11/2026)

- Le nettoyage ne parcourt plus récursivement les dossiers : inventaire des seuls chemins créés, identité/type vérifiés avant suppression, refus des entrées inattendues, des substitutions et alias, suppression non récursive. Les fichiers partiellement copiés sont enregistrés dès l'ouverture. Une erreur secondaire de nettoyage est attachée à l'erreur d'inspection initiale, y compris annulation ; en cas de succès elle invalide le rapport. Les vérifications de chemin ne garantissent pas l'absence de races ; stockage privé requis. Deux régressions écrites, non exécutées. C6/J1979 ouverts, aucune CI intermédiaire, fusion ou Release.

## J1979 — revalidation des observations JSON Android (27/11/2026)

- Le décodeur Java CU/1 vérifie désormais chaque ligne exportée (requête lecture seule, état, forme positive/RAW/NRC, absence de réponse en timeout/échec). Android refuse la cohérence et toute publication de VIN/scan si une ligne est invalide ou si le nombre d'étapes déclaré diverge, même lorsqu'elle est sans rapport avec les valeurs affichées. Compatibilité RAW A6 préservée. Régressions Java et Kotlin écrites, non exécutées. C6/J1979 restent ouverts ; aucun test intermédiaire, fusion ou Release.

## J1979 — cohérence de la recette (27/11/2026)

- Les doublons dans les requêtes invalident aussi le contrôle d'intégrité Android et empêchent la publication du VIN. Correction des variables locales homonymes des recettes Java et .NET (détectées à la lecture, compilation non lancée). Tests écrits non exécutés.

## J1979 — même périmètre de valeurs pour Scan OBD et affichage natif (27/11/2026)

- Les valeurs affichées dans le scan courant, y compris readiness, résultats Mode 06 et identité, sont limitées à la chaîne d'inventaire vérifiée. La recette indépendante conserve les observations brutes ; aucun résultat hors inventaire ne devient une mesure ordinaire. Régressions écrites non exécutées.

## J1979 — inventaires natifs et projection Android (27/11/2026)

- Inventaires reconstruits depuis une chaîne continue de bitmaps vérifiés, pas depuis le seul résumé. Pages orphelines ignorées, doublons refusés, PID non annoncés exclus du scan courant, contrôle de forme et trigger freeze requis. Les réponses brutes restent exportées. Régressions écrites non exécutées ; C6/J1979 restent ouverts, aucune CI intermédiaire.

## J1979 — harmonisation des recettes physiques J2534 et SocketCAN (26/11/2026)

- Le décodeur d'observations CAN du connecteur natif devient réutilisable par les recettes standard Windows et Linux : valeurs numériques, DTC/NRC, readiness, identification, Mode 06, freeze et bitmaps en champs structurés avec brut conservé. Rapport par service des inventaires complets/partiels/indisponibles et absence vérifiée de freeze-frame, indépendant de la simple fin de campagne. DTC zéro distinct d'inconnu, affichage de synthèse Windows FR/EN. Régressions écrites non exécutées. Aucune extension mutatrice ; C6/J1979 ouverts, aucune CI intermédiaire, fusion ou Release.

## J1979 — valeurs, VIN et DTC relus depuis les octets (26/11/2026)

- Les écrans Android et Scan OBD recalculent le VIN, les listes DTC et les mesures numériques via le décodeur de forme CU/1 commun, rejetant les champs JSON contradictoires ; la réussite DTC nécessite une liste positive vérifiée. Recettes firmware/Python A6 multi-pages et compatibilité ancienne observation RAW écrites, non exécutées. C6/J1979 ouverts ; aucune CI intermédiaire, fusion ou Release.

## J1979 — kilométrage total standard PID A6 (26/11/2026)

- Alignement du firmware, des hôtes CU/1 Java/.NET/Python, du pont Windows et du scan SocketCAN sur le PID A6 déjà décodé par Android : 4 octets non signés big-endian, 0,1 km, aucune lecture si non annoncé, refus des longueurs invalides. Les anciennes observations RAW ne deviennent pas automatiquement des mesures. Tests de largeur, scaling et overflow écrits, non exécutés. Ne pas confondre kilométrage déclaré par ECU avec kilométrage certifié. C6/J1979 ouverts, aucune CI intermédiaire, fusion ou Release.

## Méthode de développement — lots quadruplés (26/11/2026)

- **Décision propriétaire 26/11/2026 — quadrupler la taille des lots de développement.** Viser un volume fonctionnel environ quatre fois supérieur aux reprises récentes, en enchaînant les implémentations de bout en bout (transport, logique, interfaces, exports, erreurs, tests écrits et documentation) tant que les capacités de la session le permettent. Ne pas s'arrêter à un nombre prédéfini de commits ou de lignes ; ne pas gonfler artificiellement le volume, ne pas fragmenter un changement cohérent, ne pas différer un travail réalisable. Publier les modifications réellement réalisées et indiquer les limites effectives si l'objectif n'est pas atteint. Respecter la PR unique, un chantier et un protocole actifs, les protections et consentements, et l'interdiction de lancer des validations intermédiaires. Aucun merge ni Release sans accord.

C6 et SAE J1979 restent les deux périmètres actifs ; DoIP terminé logiciellement, C8 dernier. Priorité à l'intégration des fonctionnalités applicables plutôt qu'aux comptes de commits. Cette modification fixe la consigne de reprise ; elle ne constitue pas une implémentation fonctionnelle ni une validation.

## C6 — identité des fichiers de récupération SAF mis en cache (26/11/2026)

- L'inspection Android contrôle désormais les identités de fichiers/répertoires privés quand le système expose fileKey, en plus des inventaires et SHA-256 existants ; refuse les remplacements même à octets identiques, les alias connus et les types inattendus. Contrôle avant copie, autour des relectures et avant nettoyage ; si le root a changé, ne pas effacer le substitut. Limite : fileKey peut être absent, SAF n'offre pas un instantané atomique et ces vérifications ne constituent pas une preuve matérielle. Régression écrite non exécutée. C6/J1979 ouverts, aucune CI intermédiaire, fusion ou Release.

## J1979 — présentation commune des résultats natifs (26/11/2026)

- Scan OBD et recette Android partagent désormais les composants de présentation MIL/readiness et Mode 06. Dans le scan natif, absence explicite, déclencheur freeze non vérifié et valeurs freeze non obtenues sont distingués. Mots Mode 06 encodés affichés sans verdict inventé. Ressources FR/EN. C6/J1979 ouverts, aucun test intermédiaire, fusion ou Release.

## J1979 — scan OBD courant Android via CU/1 (26/11/2026)

- Écran Scan OBD : lancement du scan USB natif avec le même sélecteur, consentement local, credential et contrôle propriétaire que la recette. Instantané mono-ECU distinct d'une connexion continue, arrêt, messages partiel/rejet/terminé, choix de capteurs transitoire et export Scan OBD standard incluant capture JSON. Publication uniquement VIN concordant, génération et compte courants ; ne remplace pas les DTC globaux ni ne débloque les opérations Camaro. Invalidation sur nouvelle génération. Régressions de projection écrites au lot précédent, non exécutées. C6/J1979 ouverts ; aucun test intermédiaire, fusion ou Release.

## J1979 — projection du scan natif vers le modèle Scan OBD (26/11/2026)

- Conversion locale de la capture CU/1 authentifiée, non annulée, cohérente et VIN concordant vers ObdScanReport limité au seul calculateur physique choisi. PID, mesures Mode 01, DTC distincts des modes inconnus, identité, freeze frame, inventaires et réponses brutes conservés ; export Scan OBD embarque le JSON natif original. Pas d'autorisation d'écriture, pas d'attribution à d'autres calculateurs. Régressions écrites non exécutées ; branchement UI à poursuivre. C6/J1979 ouverts, aucun test intermédiaire, fusion ou Release.

## J1979 — inventaires et freeze frame visibles (26/11/2026)

- Pages annoncées Modes 01/02/06/08/09 et DTC déclencheur des données figées visibles Android/Windows, ressources FR/EN ; Android recalcule les identifiants et le DTC depuis la réponse brute avant affichage, distingue aucun déclencheur et indisponible. Aucun identifiant de continuation présenté comme commande disponible. Régression écrite non exécutée. C6/J1979 ouverts, aucun test intermédiaire, fusion ou Release.

## J1979 — inventaire explicite et déclencheur freeze frame (26/11/2026)

- Hôtes Android/Windows/Python : projection des pages positives de support Modes 01/02/06/08/09 en liste d'identifiants annoncés, indicateur de continuation distinct (pas une mesure ni une autorisation d'actionnement) ; Mode 02 PID 02 trame 0 : DTC déclencheur décodé, absence explicite distincte d'une réponse indisponible. JSON harmonisé, régressions écrites non exécutées. Aucun changement de plan firmware ni requête mutante. C6/J1979 ouverts, aucun test intermédiaire, fusion ou Release.

## C6 — journal Windows : contrôle du préfixe durable (26/11/2026)

- Descripteur ouvert en lecture/écriture exclusive vis-à-vis des autres écrivains ; longueur et SHA-256 du dernier préfixe accepté comparés avant append, relecture après flush sur descripteur et chemin, refus des points de réanalyse. Une divergence rend l'écrivain inutilisable ; aucune garantie d'atomicité du répertoire contre un adversaire local. Régression remplacement/restauration ou verrouillage Windows écrite, non exécutée. C6/J1979 ouverts ; aucun flash, CI intermédiaire, fusion ou Release.

## J1979 — présentation readiness Android et Windows (26/11/2026)

- MIL, nombre de DTC déclaré, type d'allumage et états de préparation des seuls moniteurs supportés affichés avec ressources FR/EN ; Android recalcule et compare l'intégralité des champs à la réponse 4101. Aucune confusion entre moniteur absent, incomplet et prêt. Régression de projection écrite non exécutée. C6/J1979 ouverts ; pas de CI intermédiaire, fusion ou Release.

## J1979 — readiness PID 01 natif structuré (26/11/2026)

- Exports Android/Windows/Python : MIL, nombre DTC confirmé annoncé par le PID 01, type d'allumage, octets B/C/D et dictionnaire des moniteurs effectivement supportés avec état ready/incomplete. Réutilisation du mapping existant ObdJ1979MonitorStatus ; bits réservés non interprétés, aucun moniteur absent présumé prêt. Régressions essence/diesel écrites, non exécutées. C6/J1979 ouverts ; aucun test intermédiaire, merge ou Release.

## C6 — journal Android : création et append vérifiés sur descripteur (26/11/2026)

- CREATE_NEW atomique, aucun suivi de lien symbolique en création/lecture/append ; comparaison de l'instantané attendu sur le descripteur qui écrit, force(true), relecture exacte sur ce descripteur et réouverture du chemin avant de confirmer. Une divergence invalide la session, même si le fichier est ensuite restauré. Régression de redirection symbolique et restauration écrite (non exécutée). Pas de garantie contre toutes les races ni de validation matérielle. C6/J1979 ouverts ; aucun flash, test intermédiaire, merge ou Release.

## J1979 — identification Mode 09 affichée (26/11/2026)

- Recettes Android et Windows : affichage CALID, CVN, nom ECU, ressources FR/EN. Android recoupe les valeurs avec la réponse brute et vérifie les longueurs, les caractères et le padding ; les valeurs contradictoires restent absentes de l'écran. Régression UI ajoutée, non exécutée. Aucun test intermédiaire, fusion ou Release ; C6/J1979 ouverts.

## J1979 — identification Mode 09 dans les recettes USB (26/11/2026)

- Android, Windows et Python exportent les InfoTypes CAN 02 (VIN), 04 (CALID), 06 (CVN) et 0A (nom ECU) structurés ; longueur, padding ASCII et séparateur du nom vérifiés avant projection. Les champs non décodables gardent leur réponse brute, sans identité inventée. Un CVN n'est pas une signature de calibration ni une preuve OEM. Régressions ajoutées, non exécutées. C6/J1979 en cours ; pas de CI intermédiaire, fusion ou Release.

## J1979 — présentation Mode 06 Android/Windows (26/11/2026)

- Les recettes USB affichent les MID/TID, échelles et mots encodés avec ressources FR/EN, uniquement après vérification de la capture ; Android recoupe chaque enregistrement avec les octets de réponse et ne publie pas de ligne contradictoire. Windows conserve aussi les observations après erreur de fermeture/synchronisation du fichier, sans valider la campagne. Régression UI écrite non exécutée. Aucune interprétation d'unité ou verdict moniteur sans table normative. C6 et J1979 ouverts ; aucun test intermédiaire, merge ou Release.

## J1979 — résultats Mode 06 natifs structurés (26/11/2026)

- Les trois hôtes CU/1 exposent désormais les enregistrements CAN Mode 06 positifs vérifiés : MID, TID, identifiant d'unité/échelle et mots valeur/min/max encodés. Bitmaps, NRC et timeout restent sans enregistrement ; aucune unité, comparaison ni réussite de moniteur inventée en l'absence de table SAE applicable. Export JSON Android/Windows/Python, régressions de deux enregistrements et distinction bitmap écrites sans exécution. C6/J1979 toujours en cours ; aucun merge, Release ou CI intermédiaire.

## J1979 — annulation CLI et échéances USB (26/11/2026)

- Python : interruption opérateur conservée comme résultat annulé, préfixe CJ/1 conservé, échéance vérifiée avant/après les deux écritures et la lecture finale, aucun renvoi automatique. Windows : Ctrl+C révoque la session série sans tuer immédiatement le processus, export JSON annulé, conservation des observations déjà acquises lors d'une erreur de synchronisation disque/fermeture. Régressions Python écrites, non exécutées ; clôture logicielle J1979/C6 toujours ouverte, aucun test intermédiaire ni Release.

## J1979 — comparaison VIN et cohérence des rapports USB (26/11/2026)

- Android et Windows GUI enregistrent le VIN déclaré et l'état MATCH/MISMATCH/UNVERIFIED ; CLI Windows et Python live/offline acceptent désormais --vin facultatif et retournent un code non nul si la comparaison demandée échoue. Python conserve le préfixe de rapport en cas d'échec de persistance et invalide son intégrité. La comparaison ne prouve pas la provenance physique. Régressions écrites, aucune exécution. C6/J1979 ouverts ; pas de CI, merge ou Release.

## C6 — invalidation de la session de sauvegarde E39 (26/11/2026)

- Android : création atomique CREATE_NEW sans suivi de lien symbolique, synchronisation du même descripteur, relectures NOFOLLOW_LINKS. Windows et Android : une anomalie lors de la relecture des originaux invalide définitivement l'objet de transaction, même si les fichiers redeviennent identiques ; nouvelle transaction et nouvelle autorisation nécessaires. Windows permet encore la journalisation RecoveryRequired, refuse les autres phases après invalidation. Tests de corruption puis restauration, ajout/retrait de fichier et refus Completed écrits sans exécution. Ne garantit pas l'absence de toutes les races de fichiers ni la durabilité matérielle ; aucun flash ni CI, C6/J1979 ouverts, pas de fusion/Release.

## J1979 — couverture observée et annulation de recette native (26/11/2026)

- Les exports USB Android/Windows et décodeur Python distinguent par mode les observations tentées, positives, brutes, négatives, expirées ou échouées. Ces compteurs ne prouvent ni la couverture complète du service ni la réussite d'un moniteur. Android ne publie plus de valeurs validées après annulation/révocation et classe une réponse DTC négative ou expirée comme échec de la lecture, non comme absence de test. Le VIN non vérifié reste dans la trace brute, pas dans le contexte de recette. Régressions écrites, non exécutées. C6/J1979 ouverts ; aucun déclenchement de CI, merge ou Release.

## J1979 — valeurs et défauts observés dans les interfaces de recette (26/11/2026)

- Android : projection des mesures positives et DTC par mode (null distinct de zéro), VIN observé et affichage des unités en dessous des checks, filtrage des valeurs indisponibles ou captures incohérentes. Windows : détails numériques/DTC/NRC ajoutés aux lignes de recette, modes non vérifiés explicitement indisponibles. Ressources FR/EN et régression de projection écrites sans exécution. Les valeurs sont des observations enregistrées, pas un flux temps réel ni une provenance physique prouvée. C6/J1979 ouverts, aucune CI/fusion/Release.

## J1979 — mesures PID numériques dans les rapports natifs (26/11/2026)

- Réutilisation des 55 formules explicitement définies dans ObdJ1979PidValues : Mode 01/02 uniquement sur réponse positive validée, unité, PID, valeur et mode ; pas de valeur pour PID brut/inconnu, inventaire ni déclencheur freeze. Export commun Android/Windows/Python, régressions RPM, température freeze et PID inconnu écrites, non exécutées. C6/J1979 ouverts, aucune CI/fusion/Release.

## J1979 — décodage DTC et NRC commun aux captures natives (26/11/2026)

- Exports Android, Windows et Python enrichis par étape : DTC SAE à cinq caractères (P/C/B/U), NRC terminal, différence explicite entre liste vide vérifiée et absence de réponse positive. Aucune traduction OEM inventée. Tests de quatre familles, réponse négative et zéro défaut rédigés sans exécution. C6/J1979 ouverts, aucune CI/fusion/Release.

## C6 — maintien des preuves jusqu'à la clôture E39 (26/11/2026)

- Audit du workflow E39 : la relecture intégrale des zones voisines/protégées était déjà implémentée dans CompletionGuard. Conservée sans duplication ; raccordement obligatoire de la nouvelle revalidation des sauvegardes au décorateur, relecture avant Completed dans le moteur puis après le contrôle du BIN entier dans le workflow. Corruption tardive interdit Completed et conserve RecoveryRequired. Fake journal et régression de bout en bout mis à jour sans exécution. Aucun test/CI/fusion/Release ; C6/J1979 ouverts.

## C6 — relecture des sauvegardes durables Android avant chaque effacement (26/11/2026)

- Parité Windows : capture figée avant SHA, digest de l'enveloppe complète calculé pendant la relecture initiale, inventaire exact et relecture bornée de toutes les enveloppes avant chaque erase, puis vérification de puissance/identité. Annulation contrôlée pendant les lectures. Store sans revalidation refusé, harness mémoire vérifie les hashes. Régressions de corruption après marqueur et d'ajout de fichier, non exécutées. Aucun pilote réel ajouté ni activation matérielle ; C6/J1979 ouverts, aucune CI/fusion/Release.

## C6 — contrôle des sauvegardes persistées avant chaque effacement E39 (26/11/2026)

- Windows : copie des octets avant tout await, limite de taille, empreinte de l'enveloppe complète conservée ; nouvelle vérification obligatoire de l'intégralité de l'inventaire et des enveloppes originales avant chaque effacement, après le journal durable EraseStarted, puis contrôle alimentation. Refus du dépassement des bornes de l'image. Aucun effet sur ECU réel, tests de corruption après préflight et sur enveloppe écrits sans exécution. Toute implémentation de journal sans relecture échoue fermée. C6/J1979 ouverts, aucune CI/fusion/Release.

## J1979 — recette Connectors USB dans le pont Windows (26/11/2026)

- Bouton propriétaire dans Tests fonctionnels Windows : sélection COM explicite, VIN et paire CAN du profil confirmé, clé locale, dossier choisi et confirmation ; blocage si pont/console occupés, annulation et expiration contrôlées pendant chaque lecture/écriture. Codecs et moteur partagés avec CLI par Compile Include ; extraction du lien série et sérialiseur JSON commun. Captures exclusives synchronisées, résultats affichés, VIN comparé, provenance physique non déduite. Ressources FR/EN, états des boutons harmonisés. Dépendance org.json JVM pour régressions Android. Aucune validation lancée, J1979/C6 ouverts, aucune fusion/Release.

## J1979 — recette USB native dans Android (26/11/2026)

- Écran propriétaire Tests fonctionnels : sélection USB et permission explicites, CDC non ambigu, paire CAN saisie, clé locale via sélecteur sans stockage de secret, consentement. ViewModel vérifie propriétaire Firebase, véhicule/génération et absence d'opérations concurrentes, garde le job natif jusqu'à fermeture avant changement de connexion, conserve rapports privés isolés par compte et export JSON individuel. Contrôles distincts auth, intégrité, VIN, inventaires, DTC par mode et provenance non testée. Ressources FR/EN et régressions de classification ajoutées sans exécution. Carte/firmware non qualifiés, aucun test ni CI, aucune fusion/Release.

## J1979 — export JSON natif détaillé Android/Windows (26/11/2026)

- Raccordement des validateurs natifs aux exports : étapes, requêtes/réponses brutes, VIN observé, durée, résumé, flags et état d'intégrité sémantique. Code retour Windows succès seulement pour une campagne COMPLETE cohérente ; Android expose également captureIntegrityVerified et campaignComplete. Données partielles conservées, signature/provenance physique non déduites. Source Kotlin canonique modifiée depuis son blob exact. Aucun test exécuté ni CI ; J1979/C6 ouverts, aucun merge/Release.

## J1979 — validation sémantique des campagnes Java/.NET (26/11/2026)

- Moteurs natifs indépendants : allowlist lecture, classification exacte PID/DTC/moniteurs/VIN, tailles et réponses négatives terminales, rejeu ordre/bitmaps/membres, cohérence flags et raison d'arrêt. Captures incohérentes gardent les observations valides sans validation intégrale. Tests de résumé falsifié et étapes manquantes écrits, non exécutés. Raccordement JSON détaillé reste à faire ; J1979/C6 ouverts, aucune CI ni fusion/Release.

## J1979 — raccordement USB OTG Android / COM Windows (26/11/2026)

- Adaptateur CDC Android explicite (permission, interfaces, bulk avec tampon, deadline, annulation/génération et fermeture) ; sources Java communes compilées dans communication, entrée Kotlin de campagne en IO avec capture CJ/1 et JSON privés exclusifs, secret non journalisé. Windows : sous-commande --j1979-usb, port COM et profil documentés, consentement, clé locale, captures exclusives synchronisées, lecture bornée et fermeture. Rapports frame-level distincts de l'intégrité sémantique/physique ; pas de claim VIN ni de succès protocole, pas de repli découverte. IHM Android/Windows principale et validation sémantique complète restent à raccorder, carte et firmware non qualifiés. Aucun test/CI, merge ou Release.

## J1979 — clients natifs Java Android et .NET Windows CU/1 (26/11/2026)

- Codecs HMAC-SHA256 interopérables avec ESP/Python, contrôle profil/nonce, vérification de preuve boîtier avant envoi du client. Capture CJ/1 bornée avec CRC, séquence, tailles, profil et compteurs, conservation des fragments reçus et fermeture unique ; résultat distinct frameIntegrityVerified, pas de preuve de campagne sémantique ni physique. Vecteur HMAC indépendant commun Java/.NET, régressions challenge invalide et troncature ajoutées au gate sans exécution. Restent adaptation USB/CDC et UI/CLI, validation sémantique complète des rapports et propriétaire matériel. Aucune CI ni merge/Release, J1979/C6 ouverts.

## J1979 / C6 — cycle matériel HAL STM32 et contrôle du bail SPI (26/11/2026)

- Propriétaire HAL FDCAN/SPI : filtre RX exact unique 11/29 bits, rejet des autres trames/RTR, FIFO bloquante, démarrage FDCAN sous interlock TX fermé, contrôle de génération et d'états physiques avant admission, inhibition TX avant annulation et arrêt HAL, preuve de quiescence indépendante et verrou recovery. Les callbacks doivent provenir du véritable superviseur local ; GPIO/bitrate/horloge et qualification non inventés. ESP32 : vérification après persistance de l'intention et contrôle du bail exact à chaque transaction SPI ; régression de bail révoqué écrite. Aucun test exécuté ni CI, fusion ou Release. J1979/C6 ouverts.

## C6 / J1979 — verrou électrique durable NVS avant ouverture (26/11/2026)

- Journal séparé du flash ECU : état Clean/Active avec génération et CRC ; marqueur Active durabilisé et relu AVANT démarrage électrique, retour Clean uniquement après arrêt physique vérifié dans la même session. NVS absent/corrompu, état Active au reboot, écriture incertaine et débordement verrouillent. Le propriétaire USB utilise ce garde obligatoirement ; aucun effacement ni remise à zéro via l'API. Provisionnement initial Clean et résolution recovery restent à réaliser sous procédure locale qualifiée ; le firmware de découverte ne les expose pas. Tests natifs de redémarrage, corruption, panne disque et démarrage/arrêt écrits, non exécutés. J1979/C6 ouverts ; aucun test, CI, fusion ni Release.

## J1979 / C6 — propriétaire local USB et liaison des générations (26/11/2026)

- Propriétaire concret de politique J1979 : génération de connexion, clé et consentement local figées ; profil CAN ET budget exacts ; preuve locale d'entropie avant nonce ; droit USB accordé une fois ; démarrage seulement sous bail natif ; arrêt même après activation partielle, révocation et verrou partagé sur arrêt incertain. Aucun arrêt de canal appartenant à un autre hôte. Tests natifs écrits (générations, profil, entropie, concurrence, démarrage partiel et récupération). Interface de carte à implémenter sur preuves électriques réelles, pas de qualification inventée. Aucune CI ni fusion/Release. J1979/C6 ouverts.

## J1979 / C6 — composition des runtimes STM32 et ESP32 (26/11/2026)

- Runtime STM32 composé FDCAN/HAL SPI/endpoint/session locale, entrée tâche pour preuve NSS et suivi de défaut ; runtime ESP32 composé SPI maître/client CI/2/service CU/1 avec canal Arduino Stream borné et fermeture par callback d'identité de connexion. Recontrôle d'admission après publication READY, tests service USB bout en bout simulés (challenge, preuve, sortie, fermeture, déconnexion, échec export). Sources de composition incluses au build sans instanciation dans main. Reste propriétaire matériel concret, pinout READY/horloge et interlock qualifiés, provisionnement des clés et liaison USB réelle ; aucune activation ni revendication de qualification. Tests non exécutés, J1979/C6 ouverts, aucun merge ni Release.

## J1979 — service USB CU/1 et recette hôte active (26/11/2026)

- Service firmware dédié liant lecture bornée hello/proof, session HMAC, bail USB et sortie CJ/1, fermeture systématique sans repli découverte. Hôte Python live : échanges uniques, deadline absolue, lecture bornée par trame, contrôle de profil, capture brute même tronquée, JSON indépendant, fichiers exclusifs et synchronisés, confirmation opérateur. Tests simulés challenge incorrect, troncature, données surnuméraires et profil différent. Le flux CJ/1 n'est pas signé et l'authentification du boîtier ne prouve pas la provenance physique. Pas de binding USB matériel, provisionnement ni activation main ; recette documentée non déployable sur découverte. Aucun test, CI, fusion ni Release. J1979/C6 ouverts.

## J1979 / C6 — point d'entrée USB authentifié CU/1 (26/11/2026)

- Contrat dédié hors découverte : challenge à deux nonces, preuves HMAC-SHA256 client/boîtier distinctes liées au profil CAN et budget, expiration 30 s, autorisation locale et présence USB revérifiées, challenge consommé une seule fois et révocation en sortie. Adaptateur cryptographique ESP32 mbedTLS + nonce matériel sous précondition entropie qualifiée ; aucun secret en dur. Codec Python de génération demande et vérification de preuve du boîtier. Tests natifs structurels et Python HMAC écrits, non exécutés. Provisionnement des clés, liaison au propriétaire USB réel, preuve entropie et câblage restent ouverts ; main découverte inchangé, aucune revendication de sécurité déployée. Aucun test, CI, fusion ni Release.

## C6 — relecture intégrale des enveloppes et plages Android (26/11/2026)

- Inspection des sauvegardes physiques : SHA-256 de l'enveloppe complète pendant la lecture initiale, puis relecture bornée de chaque enveloppe et comparaison, indépendamment des métadonnées fichier. Inventaire et journal revérifiés en dernier. Refus de plages chevauchantes au sein d'une région, négatives ou overflow, et contrôle d'overflow dès la persistance. Aucun plan mémoire OEM inventé. Régressions de modification de même taille/date, chevauchement des secteurs journalisés et débordement ajoutées, non exécutées. C6/J1979 ouverts ; aucun test, CI, fusion ni Release.

## J1979 / C6 — pilotes STM32 HAL et cycle de session local (26/11/2026)

- Lot intégré : adaptateur FDCAN classique sous canal exclusif déjà qualifié, contrôle flags d'erreurs, événements d'émission corrélés (pas simple enqueue), RX borné et aucun retry ; SPI esclave HAL IT sous preuve indépendante NSS/horloges, vérification du transfert complet, interlock avant abort. Coordinateur STM32 de session unique, qualification préalable, arrêt vérifié et verrou recovery. Le build STM32 inclut le module HAL FDCAN ; recette native du cycle ajoutée au gate, non exécutée. Aucun choix de GPIO/bitrate/READY ni activation dans main ; reste le propriétaire de carte mesuré, le câblage et le dispatch USB authentifié. API HAL consultée chez ST, compilation à la clôture. J1979/C6 ouverts, aucune CI, fusion ni Release.

## J1979 / C6 — campagne USB déportée via transport applicatif (26/11/2026)

- Le propriétaire USB peut désormais exécuter la campagne sur client CI/2 sans passer par CAN local, sous le même bail, la même vérification de profil, les mêmes gardes d'admission et l'arrêt vérifié avant résumé CJ/1. Les gardes CAN locales restent au niveau trame ; le transport distant doit contrôler ses propres transactions et le STM32 son admission locale. Tests de succès, profil divergent et révocation déportée écrits. Correction du calcul de délai SPI pour éviter un sous-dépassement si l'horloge avance entre deux lectures. Aucun dispatch USB ni activation matérielle, aucun test exécuté, CI, fusion ou Release.

## J1979 / C6 — transport SPI CI/2 en deux phases (26/11/2026)

- Transport maître borné (requête CS puis réponse CS, READY bas/haut/bas, CRC et corrélation, aucun rejeu) ; machine esclave armant les buffers avant publication READY, exécution endpoint en tâche, refus transfert partiel/dummy non nul, expiration et callback de défaut. Adaptateur ESP32 Arduino SPI concret sur instance et GPIO déjà configurés par propriétaire qualifié ; pas d'initialisation de broches ni d'OE. SPIClass synchrone sous exclusivité, pas de garantie temps réel si pilote bloqué. Rev A0 ne définit pas de READY validé : aucun choix de broche ni activation. Tests natifs de transport, phases et défauts inscrits au gate, non exécutés. Reste adaptateur esclave HAL, FDCAN, propriétaire matériel et USB. J1979/C6 ouverts, aucune CI, fusion ni Release.

## J1979 — liaison des preuves CI/2 au profil CAN exact (26/11/2026)

- Le client fixe la paire TX/RX et la variante 11/29 bits, le moteur vérifie cette paire avant la campagne et chaque requête CI/2 la transporte pour vérification indépendante par le STM32 avant toute émission. Profil divergent refusé sans TX, aucune attribution au mauvais ECU. Régressions des divergences client/campagne et client/endpoint écrites. CI/2 encore interne non déployé ; aucun test, compilation, fusion ni Release. J1979/C6 ouverts.

## J1979 — raccordement de CI/2 à la campagne commune (26/11/2026)

- Le moteur de campagne accepte désormais un transport applicatif corrélé en plus du CAN local. Client CI/2 raccordé directement à ce contrat, contrôle indépendant des formes de réponse avant lecture des bitmaps, budget absolu partagé par la requête et tous les fragments. Régression campagne complète sur boucle interprocesseur et expiration pendant récupération de fragments, non exécutée. Aucun démarrage matériel ni authentification USB ajouté. J1979/C6 ouverts ; pas de CI, fusion ou Release.

## J1979 / C6 — boîte aux lettres lecture ESP32–STM32 CI/2 (26/11/2026)

- Nouveau codec fixe CI/2 distinct de CI/1 découverte, client et endpoint d'échanges applicatifs J1979 CAN physique. L'endpoint local exécute le noyau ISO-TP sur un canal qualifié fourni ; pas de CAN brut ni de mutateur. CRC, séquence, corrélation, fragments de réponse jusqu'à 4095 octets, validation indépendante de forme et verrouillage sur erreur sans réessai. Tests natifs de boucle, refus Mode04, rejeu, CRC et révocation inscrits au gate, non exécutés. Pas de SPI GPIO ni de FDCAN activé, ni authentification déduite du CRC. Restent transport SPI matériel, propriétaire STM32, raccordement USB et qualification. J1979/C6 ouverts, aucune CI, fusion ni Release.

## C6 — cohérence spatiale des sauvegardes E39 Windows (26/11/2026)

- Inspection des secteurs E39_MAIN_FLASH : rejet des plages qui se chevauchent, débordent de l'image 3 Mio ou présentent une longueur invalide, même avec hashes et reçus individuels cohérents. Plages adjacentes acceptées indépendamment de l'ordre. Régressions journal/enveloppes pour chevauchement, dépassement et overflow écrites. Ce contrôle hors ligne ne prouve ni géométrie d'effacement OEM ni restauration physique. Aucun test exécuté ni CI, fusion ou Release. C6/J1979 restent ouverts.

## J1979 / C6 — ouverture électrique sous bail exclusif (26/11/2026)

- Connectors : ajout du point d'entrée startReadChannel au propriétaire matériel, exclusivement après acquisition du bail et recontrôle d'autorisation. Démarrage partiel/échoué, révocation pendant démarrage ou arrêt non prouvé imposent nettoyage et, si nécessaire, verrou de récupération partagé. Aucun TX ni résumé avant ouverture autorisée. Régressions de concurrence, démarrage échoué, révocation, arrêt non vérifié et récupération préexistante ajoutées, non exécutées. La carte Rev A0 documente CAN sur STM32, pas sur les GPIO ESP32 ; aucun câblage inventé ni activation firmware de découverte. L'implémentation du propriétaire matériel/dispatch réel reste ouverte. Aucun test, CI, merge ni Release.

## J1979 — cohérence IHM et JSON du Scan OBD (26/11/2026)

- Android : l'écran Scan OBD et l'export utilisent désormais les mêmes modes DTC non vérifiés que la recette fonctionnelle ; un rapport vide sans preuves ne peut plus afficher « aucun DTC » en vert. Les codes effectivement présents restent affichés avec les modes indisponibles. Un inventaire PID absent ou sans réponse initiale est affiché indisponible plutôt que zéro. Régressions du modèle ajoutées, non exécutées. J1979/C6 restent ouverts ; aucune CI ni Release.

## J1979 — preuve explicite des inventaires et DTC Android (26/11/2026)

- Scan OBD : champ explicite pidInventoryComplete, modes DTC réellement vérifiés et export JSON enrichi. Inventaire vide vérifié distinct d'un inventaire absent ; aucun PASS DTC zéro sans mode effectivement répondu. La recette accepte un bitmap vide valide, distingue attribution ECU incomplète et ne valide pas un transport sur simple identifiant sans réponse initiale. Continuation E0 impossible marquée non résolue (E1). Régressions moteur et recette fonctionnelle écrites, non exécutées. J1979/C6 ouverts, aucune CI, fusion ou Release.

## C6 — verrou de récupération partagé après arrêt USB (26/11/2026)

- Connectors : si le propriétaire matériel indique une récupération non résolue après arrêt ou export, l'arbitre partagé reste verrouillé au lieu de simplement libérer le bail. Un autre hôte ne peut pas contourner ce verrou par un nouveau bail. Régression native pour un hôte alternatif ajoutée, non exécutée. Un flux CJ/1 éventuellement déjà écrit avant une révocation ne constitue pas une authentification matérielle. Aucune activation physique, CI, fusion ou Release.

## J1979 / C6 — intégrité des campagnes CJ/1 et continuité TWAI (26/11/2026)

- Hôte Python : relecture du plan exact de campagne embarquée depuis les observations et bitmaps, vérification indépendante de l'ordre, des étapes obligatoires, de la raison d'arrêt et des drapeaux d'inventaire. Un résumé COMPLETE avec étapes omises ou inventaires inventés est rejeté même si CRC et compteurs correspondent. Préfixe conservé, aucune preuve d'origine matérielle déduite. Fixtures de campagne complète et régressions falsification/troncature/arrêt écrites.
- ESP32-S3 : le lien TWAI conserve ses compteurs de pertes/erreurs sur la durée de l'instance, sans les réinitialiser à chaque requête ; état non actif verrouillé, perte entre échanges et erreurs de bus refusées. Le résumé USB est refusé si une récupération devient nécessaire pendant l'arrêt. Régression native ajoutée pour ce dernier cas ; la voie TWAI reste à vérifier au gate et sur matériel. Aucune activation du firmware de découverte, aucun test exécuté, aucun merge/Release. J1979 et C6 ouverts.

## C6 — contrôle de fraîcheur des sources SAF après inspection (26/11/2026)

- Android : l'inspection des preuves de récupération relit à nouveau les documents originaux SAF et leur inventaire après l'inspection du cache, avant d'accepter le rapport. Le même vérificateur SHA-256 borné est utilisé pour les lectures source/cache ; annulation, taille erronée ou changement des octets refusés. Contrôle final du cache conservé ; aucune écriture ECU et aucune prétention de snapshot atomique. Régressions sur modification de même taille, troncature, ajout et annulation écrites, non exécutées. Coût : une passe source supplémentaire au maximum borné existant. C6/J1979 ouverts, aucune CI, fusion ou Release.

## J1979 — cohérence des verdicts legacy Windows et Python (26/11/2026)

- Windows et Python : alignement sur Android, absence de relecture Mode 07 après ACK et Mode 03 propre = ACKNOWLEDGED_PARTIAL / PENDING_READBACK_UNAVAILABLE. Un DTC confirmé ou en attente encore présent conserve DTCS_STILL_PRESENT. CLI Windows : code 0 uniquement pour la relecture complète propre ou l'ACK de préparation EVAP explicitement limité à cette opération ; motif affiché. Aucun réessai ajouté.
- Régressions Windows et Python écrites pour réponse en attente absente, DTC en attente persistant, succès de relecture et distinction EVAP/effacement ; pas exécutées. J1979 et C6 restent ouverts, DoIP terminé logiciellement sur SHA historique, C8 dernier. Aucun lancement de CI, fusion ou Release.

## J1979 / C6 — découverte Android, clôture de capture et intégrité de preuve (26/11/2026)

- Android : découverte legacy PID00 distincte après campagne de lecture de variante confirmée, sous session ELM exclusive ; ATDPN fixe concordant, en-têtes et CRC/checksum vérifiés, restauration du profil ou déconnexion. Sources observées et bitmap, doublons identiques conservés, contradictions et refus distingués ; JSON et cartes de résultats, aucune sélection automatique du calculateur moteur ni preuve exhaustive. Tests cinq variantes ajoutés.
- Connectors : le résumé terminal CJ/1 n'est émis qu'après arrêt matériel vérifié, sous bail du même hôte et consentement encore valide. Le canal arrêté n'a pas besoin de rester électriquement actif pour exporter le résumé hors ligne. Si arrêt non vérifié, verrou de récupération et capture sans résumé ; si révocation pendant l'arrêt, aucun résumé. Tests natifs écrits.
- C6 : empreinte SHA-256 du journal exact et des enveloppes complètes de secteurs (ordre stable, noms et hashes) ; l'inspection du BIN compare cette empreinte entre ses lectures, même si les champs décodés et l'état sont identiques. Régressions changements de format du journal/enveloppe et reproductibilité, sans accès ECU. Pas une garantie de snapshot atomique ni de provenance cryptographique.
- J1979 et C6 restent ouverts. Restent notamment qualification du propriétaire matériel et point d'entrée USB, audit global de cohérence et gate de clôture. Statut CLI Windows legacy pour relecture pending indisponible encore à traiter. Aucun test exécuté, compilation, fusion ni Release.

## J1979 / C6 — recettes mutatrices Android legacy (26/11/2026)

- Android : `ElmLegacyResponseFrames` vérifie les en-têtes source et CRC J1850/checksum K-Line, rejette réponses anonymes/mélangées, borne les records et distingue ATDPN fixe de l'auto. Correction du profil initial legacy : PID00 headered vérifié au lieu du parseur CAN ; un adaptateur legacy sans CAN n'est plus exclu pour cette seule raison. `ElmJ1979LegacyMutation` et `BluetoothObdManager.runElmLegacyMutation` : session exclusive, variante 1..5 observée, sources documentées et VIN attribué, vitesse/régime zéro et support, baseline durable, recontrôle puis une seule demande fonctionnelle Mode04 ou préparation EVAP. ACK et DTC 03/07/0A par source, null si indisponible, pas de claim exhaustif ni test de fuite achevé, restauration ELM ou déconnexion.
- Tests privés Android : choix variante, sources hex moteur/documentées, profil explicite et double confirmation OK/Oui ; vérification propriétaire/génération/connexion/véhicule, baseline fichier privé exclusif avec fd.sync, export JSON indépendant et baseline disponible même si annulation après sauvegarde ; ressources FR/EN. Tests de parser, cinq variantes, refus conditions, absence ACK, régression verdicts et non-réessai écrits, non exécutés. Cette implémentation reste à valider ; le stockage initial privé n'est pas encore un écran d'historique.
- C6 : staging SAF vérifié sans suivre de liens symboliques, création exclusive NOFOLLOW, contrôle racine et suppression avec walkFileTree sans traverser les liens. Régression symlink écrite ; vérifier compatibilité Android du fournisseur NIO lors du gate.
- J1979 et C6 ouverts. Restants : audit de cohérence complet des variantes et statut CLI Windows legacy, propriétaire matériel/dispatch USB Connectors qualifié, validation globale. DoIP terminé sur SHA historique, C8 dernier. Aucun test, compilation, CI de clôture, fusion ni Release.

## J1979 / C6 — flux de preuve embarqué et intégrité des imports (26/11/2026)

- Connectors : nouveau format de preuve CJ/1 indépendant de la découverte CD/1, collecteur `j1979_campaign_evidence.h` (début, observations, résumé, CRC/sequence, limite de records, vérification forme/statuts/comptages) ; parseur Python `j1979_campaign_evidence.py` conserve le préfixe si troncature/corruption, vérifie réponse et statut indépendamment ; commande `camarodiagconnectors-j1979-capture` exporte un JSON individuel exclusif à partir d'une capture existante, provenance physique non vérifiée. Régressions C++/Python ajoutées et inscrites pour clôture.
- `j1979_usb_campaign.h` raccorde le noyau et le collecteur au bail NativeUsb, avec preuves d'admission fraîches fournies par un propriétaire matériel abstrait, garde autour des opérations et du flux de données, arrêt vérifié obligatoire, verrou de récupération si quiescence non démontrée. Tests de révocation/exclusivité/arrêt écrits. Aucune activation GPIO/TWAI, aucun point d'entrée USB véhicule, aucune authentification créée par CJ/1 ; le firmware de découverte reste inchangé. Restent propriétaire matériel concret, dispatch authentifié et qualification, plus recettes legacy Android mutatrices.
- C6 : correction précédemment bloquée par 404 désormais publiée dans `PhysicalRecoveryFolder.kt` : rejet d'alias ID sur l'ensemble du dossier SAF, validation SHA-256/longueur des fichiers de staging et vérification d'inventaire avant et après inspection, sans accès ECU. Tests pour alias et altération de même longueur ajoutés.
- J1979 et C6 ouverts ; DoIP terminé sur SHA historique, C8 dernier. Aucun test exécuté, compilation, CI, fusion ou Release.

## J1979 — reprise des changements legacy et campagne embarquée (26/11/2026)

- Session précédente interrompue : code des recettes mutatrices legacy Windows J2534 local et ELM série hôte publié ; portée fonctionnelle véhicule, sources documentées, VIN, immobilité, double consentement, sauvegarde initiale durable et rapport final par source. Les nouveaux parcours sont non validés ; vérifier les statuts CLI et la cohérence des lectures avant/après, sans supposer le succès. Android legacy mutateur reste à traiter. Pas de prétention d'exhaustivité des calculateurs.
- Connectors : session ISO-TP physique 11/29 bits et échange borné sur liaison explicitement fournie ; interface TWAI ESP32-S3 exigeant canal préconfiguré, exclusif, TX_SUCCESS et absence de pertes. Ajout d'un verrou d'erreur pour éviter la réutilisation après transmission incertaine. Campagne lecture seule `j1979_can_campaign.h` : PID00 initial obligatoire, VIN/DTC, PID annoncés, trame figée 00, inventaires moniteurs, contrôle (inventaire seul) et identité ; preuves transmises par étape à un collecteur. Statut RAW pour largeur inconnue, aucun verdict de mesure inventé ; indicateurs indépendants de complétude des inventaires. Régressions C++11 ajoutées au workflow de clôture, non exécutées.
- Firmware de découverte USB non modifié : aucun transport véhicule annoncé ou activé. Restent profil électrique, gestion de session matérielle qualifiée, export hôte embarqué et intégration des variantes applicables. Le code préparatoire ne prouve pas un accès ECU réel. Aucun test/compilation/CI de clôture, fusion ni Release.
- C6 : tentative de correction supplémentaire des alias SAF inter-niveaux et des octets du cache privé non publiée (404 GitHub sur le fichier existant, même après vérification HEAD). Ne pas recréer le fichier ; reprendre depuis le blob vérifié. C6 et J1979 restent ouverts, C8 dernier. DoIP terminé sur son SHA historique.

## J1979 — transport natif legacy J2534 et découverte (26/11/2026)

- Windows natif : `ObdLegacyJ2534Transport`, cinq variantes (mapping ELM 1..5 vers vrais ID J2534 distincts), en-têtes fonctionnels ISO 15031-5:2006 tableau 13, initialisation 5 baud / fast via pilote, filtre et validation de la source RX, CLEAR_RX_BUFFER avant requête, aucune réémission automatique. PWM : config NODE_ADDRESS F1 et table fonctionnelle 6B, gestion des octets IFR J2534 04.04 séparés de la charge applicative ; les autres contrats de lecture existants restent inchangés. Pas de bascule silencieuse vers CAN.
- `ObdJ1979LegacyScan` : PID00 obligatoire, lecture 01/02/03/05/06/07/08 inventaire/09/0A si applicable, données brutes TX/RX par source, DTC legacy sans compteur, reconstruction VIN ordonnée par source et CALID/CVN, budget borné, rapport partiel en cas de perte de transport ou annulation. `ObdJ1979LegacyDiscovery` : PID00 uniquement sans source présélectionnée, regroupement des réponses, rejet conflits ; ne pas inférer topologie exhaustive ou identité OEM. Le choix d'une source RX ne change PAS la portée TX fonctionnelle.
- CLI `--j1979-legacy` (variant 1..5, source hex ou discover, confirmation du profil, output nouveau JSON, budget) et onglet Windows tests privés raccordés, FR/EN, autorisation existante, arrêt du pont/console. Export indépendant et exclusif. Tests natifs écrits, enregistrés dans BridgeSelfTests, non exécutés. Documentation recettes et aide FR/EN actualisées.
- Correction sémantique EVAP Android/Windows/Linux : ISO 15031-5:2006 annexe F TID01 prépare les conditions du test de fuite sans réaliser le test ; ACK ne prouve pas le résultat. Ne pas présenter cet acquittement comme un test de fuite réussi.
- Restant : variantes mutatrices legacy à portée fonctionnelle entière avec consentement/protections et attribution, plus intégration firmware Connectors physique et validation logicielle globale J1979. C6 reste ouvert, aucun nouveau lot récupération indépendant cette session. DoIP terminé logiciellement sur SHA historique, C8 dernier. Aucune compilation, CI déclenchée, fusion ou Release.

## J1979 — variantes legacy ELM, preuves Android et noyau partagé (26/11/2026)

- Hôte Python Windows/Linux : `j1979_legacy.py`, `j1979_legacy_cli.py`, commande `camarodiagconnectors-j1979-legacy`. ELM série dédié, choix explicite 1..5 (PWM, VPW, ISO9141, KWP slow/fast), ATZ/configuration acceptée, réponse PID00 puis ATDPN concordant, pas de repli. Scan 01/02/03/05/06/07/08 inventaire/09/0A si disponible, records legacy distincts des CAN, bornage des requêtes, arrêt sur perte du prompt, export JSON exclusif. VIN candidat anonyme distinct de l'identité ECU. Tests Python écrits.
- Android : cinq sélections J1979 legacy distinctes dans tests fonctionnels privés et noms JSON propres ; pas de confusion avec la clôture des protocoles de transport ISO9141/KWP/J1850. Mode 09 legacy bitmap à compteur, fragments ordonnés et VIN candidat anonyme ; DTC legacy trois paires sans compteur CAN ; lecture legacy avec format ELM headerless, protocole exporté si PID00 positif ; Mode 05/06 parse strict et continuation finale rejetée. L'identité VIN physique n'est pas déduite du candidat anonyme. CALID/CVN legacy conservés comme records bruts dans l'inventaire. Ressources FR/EN et candidats véhicules. Tests ajoutés, non exécutés.
- Connectors : `firmware/shared/j1979_read_evidence.h`, classificateur passif CAN/legacy sur records application, distinction NRC/pending/positif, contrôle de forme, aucun accès physique ni mutateur. Régression native incluant réassemblage ISO-TP passif, inscrite dans connectors-ci.yml pour la prochaine clôture seulement. Firmware ESP32-S3 reste en découverte ; STM32 et transceivers non activés.
- J1979 reste ouvert : compléter J2534 legacy natif, attribution ECU legacy et recettes mutatrices compatibles documentées, intégration physique Connectors, puis gate unique. C6 reste ouvert : aucun lot indépendant de récupération cette session. DoIP terminé sur SHA de référence, C8 dernier. Aucune compilation, test, CI déclenchée, Release ou fusion.

## J1979 / C6 — campagnes Mode 04 indépendantes (26/11/2026)

- Windows : nouvelle recette locale `ObdJ1979ClearRecipe`, intégrée à `J2534Device` et onglet des tests privés, bouton séparé, VIN explicite, ECM physique principal et double confirmation. Enregistrement avant/après 03/07/0A et PID 01, baseline 03 obligatoire, contrôles vitesse/régime, une seule demande 04. Rapport JSON distinct : ACKNOWLEDGED_READBACK, ACKNOWLEDGED_PARTIAL, REFUSED, UNCERTAIN, NOT_TESTED ; défauts persistants signalés, jamais de zéro inféré ni suppression des permanents. Ressources FR/EN. Pas d'élargissement du pont réseau.
- Android : `ElmJ1979ClearRecipe`, session ELM primaire réservée partagée avec EVAP mais allowlist de requêtes et commande mutatrice unique spécifique. Authentification privée, VIN/profil/connexion et double consentement, export distinct avec verdicts baseline, ACK, relecture, résidu et permanents. Annulation/échec signale état potentiellement incertain ; ne pas relancer automatiquement. Restauration ELM comme EVAP. Les échecs de transport peuvent interrompre la recette avant ou après ACK ; aucune validation inférée. Pas de J2534 réseau pour cette recette indépendante.
- Linux : `j1979_clear.py` et `j1979_clear_cli.py`, commande `camarodiagconnectors-j1979-clear`, deux confirmations interactives, rapport privé sans écrasement, verdict séparé des défauts persistants, lecture générique inchangée. Firmware USB inchangé. Documentation des véhicules candidats et procédures.
- C6 Windows : les types JSON erronés des métadonnées, du journal ou des enveloppes de sauvegarde provoquent un rejet contrôlé au lieu d'une exception sortant de l'inspection ; test de régression métadonnées ajouté.
- Régressions Android/Windows/Python écrites, non exécutées. J1979 et C6 ouverts : variantes legacy, firmware Connectors physique et validation logicielle finale encore à traiter. Ne pas confondre un ACK avec validation matérielle. DoIP terminé sur son SHA de référence, C8 dernier. Aucune compilation/CI intermédiaire, fusion ni Release.

## J1979 / C6 — recettes EVAP Android et Linux (26/11/2026)

- Android : recette indépendante Mode 08 TID 01 dans tests privés, autorisation Firebase existante, profil/VIN et génération de connexion figés, OK puis Oui, contrôle du transport ELM/STN négocié 6–9. Réservation de session, configuration ISO-TP du canal physique ECM principal 11/29 bits, filtrage réponse, contrôle VIN/bitmap/vitesse/régime puis demande unique, nettoyage ELM en finally et déconnexion si restauration échoue. Rapport JSON indépendant (ACK/REFUSED/UNCERTAIN/NOT_TESTED), fin du moniteur non vérifiée ; annulation ou erreur après possible émission signalée comme incertaine, pas de retry. Aucun repli vers J2534 réseau ; recette Windows locale disponible.
- Linux : client SocketCAN `run_evap` + CLI interactive séparée `camarodiagconnectors-j1979-evap`, mêmes contrôles et deux confirmations, export exclusif, aucun élargissement du chemin lecture générique. Confirmation opérateur ne prouve pas la qualification physique. Documentation FR/EN. Référence de format CAN ISO 15031-5:2006 tables 177–178.
- C6 : ajout d'empreinte SHA-256 du snapshot intégral des métadonnées E39/E39A à la comparaison originale Windows, détecte aussi une modification sans changement VIN/OSID. Régression ajoutée.
- Tests Android/Python/Windows écrits, non exécutés. J1979 reste ouvert : recettes mutatrices 04 indépendantes, autres variantes legacy, intégration physique Connectors et validation logicielle de clôture restent à traiter. C6 ouvert, DoIP terminé sur SHA de référence, C8 dernier. Aucune fusion, Release ou CI intermédiaire.

## J1979 / C6 — Mode 08 EVAP Windows et vérifications (26/11/2026)

- Windows J1979 : nouveau parcours local indépendant TID 01 EVAP ISO 15031-5:2006 §7.8.4.2, réservé à un ECM CAN physique principal. Confirmation du profil, VIN explicite, authentification privée existante, deux dialogues OK puis Oui, lecture fraîche VIN/bitmap/vitesse/régime avant une seule commande. Pas de commande générique ni exposition au pont réseau, pas de retry. ACK exact distinct de REFUSED et UNCERTAIN ; aucun verdict de réussite du moniteur. Export JSON séparé, ressources FR/EN et régressions enregistrées. Autres TID et parcours Android/Linux/legacy restent à réaliser.
- Android J1979 : Mode 04 ELM bloqué sans lectures positives vitesse/régime à zéro, consentement revalidé au TX, message FR/EN. Mode 08 inventaire borné et continuation E0 impossible rejetée. Mode 06 : inventaire vide distingué des vrais résultats moniteurs dans la recette. Tests écrits, non exécutés.
- C6 Windows : état du journal et reçus des secteurs issus du même snapshot ; rejet fichiers/répertoires liés ou entrées surnuméraires, relecture des enveloppes et du journal avant conclusion, absence de preuve de complétion si journal modifié sur échec. Comparaison du BIN original revérifie également empreinte, métadonnées et inventaire. Ces contrôles détectent les modifications observables, sans garantir un instantané atomique ni une restauration physique. Régression écrite, non exécutée.
- J1979 et C6 restent ouverts. Pas de CI de clôture, aucune compilation/tests intermédiaires, fusion ou Release. DoIP terminé logiciellement sur SHA historique, C8 dernier.

## J1979 / C6 — hôte Linux et intégrité import SAF (26/11/2026)

- J1979 Connectors : nouveau client Python `j1979.py` et CLI `j1979_cli.py` (entrée `camarodiagconnectors-j1979`). SocketCAN ISO-TP Linux externe déjà configuré, paire physique ISO 15765-4 explicite 11/29 bits, sans diffusion ni modification du réseau. Campagne indépendante VIN/DTC/PID/trame figée/moniteurs/inventaires Mode 08/09 ; contrôles de longueur des données connues, gestion des NRC et réponses en attente, purge bornée RX avant chaque requête, arrêt sur faute transport. Rapport JSON privé exclusif avec échanges et résultats par requête, VIN observé, version, canal et durées. La confirmation de l'opérateur ne prouve pas un véhicule physique. Aucun accès CAN ajouté au firmware USB de découverte, aucune écriture. Tests Python ajoutés, non exécutés. Documentation FR/EN.
- C6 Android : import SAF rejette les identifiants de documents dupliqués/alias et vérifie l'inventaire de la source avant et après une deuxième lecture bornée des fichiers d'origine. Comparaison taille/SHA-256 avec les fichiers copiés dans le cache privé avant inspection. Cela détecte les modifications observables, sans garantir un instantané atomique du fournisseur SAF. Régression inventaire écrite, non exécutée. Aucun accès ECU.
- J1979 et C6 restent ouverts. Mode 04/08 : recettes mutatrices consenties et exécution 08 encore à développer, legacy Windows/Linux et firmware non qualifiés. Aucun gate intermédiaire, aucune Release ou fusion. DoIP terminé logiciellement à son SHA de référence, C8 dernier.

## J1979 — recette Windows indépendante CAN (26/11/2026)

- Nouvel exécuteur `ObdJ1979FunctionalScan` : un canal ISO 15765-4 physique explicitement choisi, VIN et DTC prioritaires, lecture de tous les PID annoncés, trame figée 00 seulement si DTC déclencheur, moniteurs Mode 06, inventaires Mode 08 et 09, lecture des InfoTypes 09 annoncés. Réponses brutes et statut par requête, NRC/timeout distincts d'un résultat positif ; aucune conversion UASID inventée. Temps de campagne borné, abandon après erreur transport terminale avec rapport partiel. Pas de repli simulé, pas de broadcast ni d'écriture.
- Bouton SAE J1979 CAN dans l'onglet privé Windows, authentification existante, profil physique confirmé, pont/console à l'arrêt, export JSON indépendant avec VIN observé, version, pilote, CAN IDs, profil, dates et résultats. Ressources FR/EN. Le profil est analysé avec le parseur existant, sans envoi GMLAN.
- J2534 : rejet des réponses Mode 08 correspondant à un autre identifiant que la requête. Régressions enregistrées dans BridgeSelfTests (lecture uniquement, annulation, mauvais identifiant, preuve zéro DTC, transport interrompu). Aucun test/compilation exécuté.
- **Limites** : recette Windows CAN en lecture, pas de Mode 05 legacy Windows, ni recette mutatrice 04/08, ni preuve physique ou prise en charge Connectors. C6 reste ouvert ; aucun nouveau développement indépendant C6 durant cette session. J1979 non clos, DoIP terminé logiciellement sur son ancien SHA, C8 dernier. Aucun merge ni Release.

## J1979 — Modes 04 et 08 (26/11/2026)

- Mode 04 : réutilisation du parcours existant avec double consentement. ELM : ACK strict 44, gestion des en-têtes CAN/DLC et bourrage nul, puis relecture 03/07/0A dans une seule réservation de session. J2534 : même réservation de session pendant la commande autorisée et sa relecture. L'IHM ne supprime plus arbitrairement des défauts sur simple ACK ; conserve modes indisponibles et autres calculateurs, affiche les nombres réellement relus (FR/EN). Aucun retry d'effacement. Un ACK fonctionnel ne prouve pas tous les calculateurs. En cas de perte de connexion pendant la relecture, l'état reste incertain : ne pas renvoyer 04 automatiquement. Les confirmations, droits du pont et protections existants sont conservés. Le scénario de recette mutatrice avec export individuel reste à raccorder.
- Mode 08 : découverte seule des bitmaps TID sur CAN et legacy identifié (ISO 15031-5:2006, §6.8 et §7.8 ; https://studylib.net/doc/25827573/iso-15031-5-2006). Android, canal physique J2534, politique du pont Windows, Scan OBD FR/EN et export JSON. Recette J1979 distingue inventaire vérifié et exécution de commande (toujours NOT_TESTED). Aucun actionnement automatique ; l'exécution dédiée consentie et sa preuve restent à implémenter. Aucun support ECU particulier déduit d'un bitmap anonyme.
- Régressions Android et Windows écrites, non exécutées ; pas de CI de clôture tant que le périmètre reste incomplet. C6 n'a pas reçu de nouveau développement indépendant dans cette session. DoIP reste terminé logiciellement ; J1979 et C6 ouverts. C8 dernier, pas de Release ni fusion.

## J1979 — Modes 05 et 06 legacy (26/11/2026)

- Les commits de la session précédente (jusqu'à `0ea9a8d`) ajoutent les lecteurs de tests lambda et moniteurs legacy selon protocole ELM négocié, intégration scan/JSON/recette, tests non exécutés. Vérifier la conformité exacte et la couverture des variantes lors de la clôture J1979.

## SAE J1979 / C6 — preuves Mode 09 et inspection finale (26/11/2026)

- J1979 Android : l'inventaire Mode 09 accepte l'écho exact de la commande (espaces et casse compris), conserve les réponses brutes et n'annonce plus une découverte complète lorsqu'une page mélange un bitmap valide et une réponse mal formée ou étrangère. Les types positivement annoncés restent consultables. Commits `4e72a56`, `0c2cbce` : code et deux régressions écrites, non exécutées.
- C6 Android : le rapport d'inspection hors ligne vérifie l'annulation pendant la dernière revue des fichiers et juste avant publication. En cas d'échec d'intégrité, le diagnostic d'interruption du journal n'est repris que si son identité de fichier et ses octets restent identiques avant/après la nouvelle lecture ; aucun lien symbolique accepté. Commits `6b9a346`, `d698f57` : code et régression d'annulation finale écrite, non exécutée. Ceci ne garantit pas l'absence de modification concurrente sophistiquée.
- J1979 et C6 restent actifs ; DoIP clos logiciellement sur e3b5f2a, qualification réelle à faire. Restent notamment Mode 05 legacy, services 04/08 avec consentement, intégration Windows/Connectors et clôtures logicielles. Aucun lancement CI, aucune Release ni fusion.

## C6 — stabilité des fichiers de récupération (26/11/2026)

- L'inspection hors ligne refuse les liens symboliques et vérifie taille, dates et identité de fichier avant/après lecture puis sur l'inventaire complet en fin de campagne. Un bloc modifié pendant l'inspection ne donne plus de résultat positif sur une empreinte antérieure. Cette vérification de stabilité n'est pas une protection cryptographique contre une modification concurrente sophistiquée ; les empreintes du journal restent la preuve des octets lus. Régression écrite, non exécutée. Aucun accès ECU.

## SAE J1979 — réponses PID multitrames (26/11/2026)

- Le parseur Mode 01/02 réutilise l'assemblage ISO-TP par répondant pour les réponses segmentées, y compris entrelacées. Aucun repli sur une trame isolée si une séquence est incomplète ; conservation des réponses ELM numérotées sans adresse inventée et des payloads déjà assemblés jusqu'à 255 octets. Les longueurs connues restent contrôlées. Les PID inconnus restent des octets bruts, pas des mesures. Régressions écrites, non exécutées. J1979 en cours ; pas de nouveau protocole actif.

## C6 — distinction incident mémoire et corruption sauvegarde (26/11/2026)

- Conserver l'avertissement d'interruption si un bloc est corrompu mais le journal strictement identique au snapshot audité. Distinguer secteur d'effacement incertain (adresse et région) du bloc de sauvegarde invalide. Aucun secteur déclaré vérifié si l'ensemble invalide. UI, JSON et régression adaptés. Tests non exécutés. Aucune écriture ECU.

## SAE J1979 — inventaire Mode 09 et données constructeur brutes (26/11/2026)

- Scan complet : bitmaps 0900/continuations, union annoncée (pas une attribution par ECU), lecture des InfoTypes supplémentaires annoncés, conservation des réponses et enregistrements bruts. VIN/CAL ID/CVN/nom gardent les lecteurs existants et leur repli. Export JSON, écran et recette fonctionnelle distincte ; transport physique J2534 autorise les lectures Mode 09 de deux octets sans étendre les écritures. Régressions Android/Windows écrites, non exécutées. Limites : pas de décodage IUPR ni de preuve individuelle par ECU à ce stade. Référence SAE J1979/ISO 15031-5, https://phprell.github.io/obd-diag/en/technik/dienste.html.

## C6 — export de preuve de récupération Android (26/11/2026)

- Export JSON dédié de l'inspection hors ligne, succès ou échec, identité, état journal, adresse incertaine, secteur/adresse/taille/SHA-256 pour tous les blocs, erreur et version. Garde compte/profil de preuve avant publication, aucun octet original ni autorisation de restauration exportés. Aucun nouveau test exécuté.

## SAE J1979 — Mode 02 exhaustif sur les PID annoncés (26/11/2026)

- Le scan lit tous les PID de trame figée annoncés pour la source du DTC déclencheur (hors pages et PID 02 déjà lu), conserve les réponses brutes non décodées, le répondant et l'état complet/partiel du bitmap. Export JSON et UI FR/EN, recette J1979 ne valide plus un Mode 02 partiel. Aucun scan si DTC déclencheur absent. Les limites du parseur et le profil legacy restent à traiter. Régression écrite, non exécutée.

## Recette DoIP Android — 26/11/2026

- Parcours autonome ISO 13400 dans Tests fonctionnels : IP/adresses/VIN explicites, confirmation opérateur réseau physique, TLS configurable sans fallback ; découverte UDP, statut et alimentation, routage et VIN ECU, comptage/lecture DTC après identité confirmée. Export JSON propre avec paramètres et traces horodatées, écriture non testée. Aucun besoin ELM. Candidats Mach-E/X1 sous réserve de confirmation. Les tests de formulaire/planner sont écrits, non exécutés. La déclaration de l'opérateur ne constitue pas une preuve indépendante contre un simulateur. Recette Windows/Connectors et autres variantes à compléter. DoIP clôture logicielle historique inchangée, J1979 reste protocole actif, C6 actif.

## Recette par protocole — premier parcours Android J1979 (26/11/2026)

- Sélecteur des protocoles/variantes avec état de disponibilité du test distinct du statut logiciel. J1979 : scan physique complet, résultats par mode, export JSON spécifique avec version application, contexte et rapport brut imbriqué. Modes 04/08 non exécutés par ce scan ; 05 et services restant à intégrer. Les autres parcours, dont DoIP, restent à implémenter. Tests écrits/non exécutés. C6 + J1979 actifs ; aucune nouvelle campagne.

## Recette par protocole — décision propriétaire du 26/11/2026 (prioritaire)
- Deux axes distincts : développement logiciel (À faire / En cours / Terminé) et recette physique (À tester en réel / Validé en réel / Anomalie). Après intégration complète des fonctions et réussite du gate de clôture, afficher **Terminé — à tester en réel**, passer au protocole suivant sans attendre les essais du propriétaire. Une anomalie physique déclenche une correction ciblée, sans inventer de validation. Une recette physique réussie permet **Terminé — validé en réel** pour le périmètre exact testé.
- Pour chaque protocole/variante, préparer avant clôture un test fonctionnel indépendant dans les applications applicables, export JSON individuel (identifiant, version/SHA disponible, VIN observé, véhicule, ECU, connecteur, protocole effectivement observé, étapes, résultats PASSED/FAILED/NOT_TESTED, requêtes/réponses, erreurs, durée, conditions). Distinguer simulation, preuve physique et test non exécuté. Aucun scan automatique mutateur ; effacement, actionnement, programmation/restauration en recette séparée avec consentement et protections existantes. DoIP déjà clos logiciellement nécessite le complément de recette fonctionnelle, sans rouvrir sa clôture sur l'ancien SHA.
- Priorité Camaro 2012 puis autres Camaro si génération compatible, puis parc disponible : Peugeot 207 CC 2010, Ducati 848 2008, Ford Mustang Mach-E 2023, Toyota Corolla 2023, BMW X1 F48 2020 (B53 déclaré, motorisation à confirmer). Indiquer interface, variante et compatibilité à vérifier, puis véhicule alternatif ou banc si aucun candidat. Aucune obligation d'achat. Voir docs/PROTOCOL_FUNCTIONAL_RECIPES.md. Les essais physiques se font sur Release autorisée et ne bloquent ni le passage au protocole suivant, ni la clôture logicielle, ni C8. Aucun merge/Release sans accord.

## Protocole actif après DoIP — SAE J1979 OBD-II (26/11/2026)

- Choix du prochain protocole : SAE J1979 classique, priorité au scan multimarque demandé par le propriétaire. C6 reste actif en parallèle ; aucun second protocole ouvert. Le scan Android lit maintenant chaque PID annoncé Mode 01 (hors bitmaps de continuation), conserve les observations brutes par répondant et la réponse complète, distingue absence de réponse, conflit/attribution et absence de décodage ; export JSON et rubrique FR/EN dédiés. Pas de PID arbitraire, ni interprétation inventée. Tests écrits, non exécutés. Restent services 02/05/06/08/09, preuves par transport et intégration Windows/Connectors ; ne pas déclarer J1979 terminé.

## C6 — inspection interrompue et adresse incertaine (26/11/2026)

- Propagation de l'adresse du secteur en cours d'effacement lorsque les originaux sont intègres mais la transaction interrompue. Le calcul de SHA-256 vérifie l'annulation et le contexte à chaque bloc de lecture, propage l'annulation plutôt que d'afficher une fausse erreur d'intégrité. Tests de régression ajoutés, non exécutés. Aucun accès ECU.

## C6 — inspection de récupération dans Android (26/11/2026)

- Écran cartographie > mémoire : saisie indépendante VIN/famille/contrôleur/firmware, sélection SAF du dossier contenant un journal Android et son dossier .blocks, inspection hors connexion avec copies temporaires privées bornées (256 Mio), effacées après traitement. Résultat lié au compte et à l'identité saisie, sans opération ECU. FR/EN ; état de transaction distinct de l'intégrité, adresses et SHA-256 des 20 premiers secteurs. Limite : pas de récupération active, ni format Windows interchangeable, ni validation matérielle. Tests écrits/non exécutés avant clôture C6.

## Reprise C6 — cohérence du journal de récupération (26/11/2026)

- Après les correctifs Android Mach-E, poursuite C6 : l'inspecteur hors ligne des secteurs physiques vérifie la chaîne SHA-256 sur **les mêmes octets** utilisés pour extraire les baselines ; refuse un journal modifié entre le début et la fin de l'inspection. Régression ajoutée sur snapshots avant/après et troncature. Aucune autorisation d'écriture/restauration déduite, aucune protection existante supprimée. Tests non exécutés avant clôture C6.

## PR117 — navigation de la cartographie ECU (26/11/2026)

- Ajout du menu de navigation fixe par rubrique (véhicule, identification, signaux, traces, fichiers, éditeur, mémoire, expert, DoIP), suppression du doublon de titre, identification explicite du profil sélectionné et rappel si VIN divergent. Aucun contrôle de sécurité ou opération existante retiré ; DoIP reste repliable et visible pendant découverte/lecture. Non compilé avant clôture du chantier.

## Retour propriétaire — suivi des correctifs Mach-E (26/11/2026)

- PID Mode 01 5B : le propriétaire confirme que 71,37 % correspond au SOC de sa Mach-E, non au SOH. Libellé générique neutre dans live, catalogue et scan ; définition spécifique par modèle à qualifier via #42, ne pas généraliser le SOC à tout véhicule. Aucun VIN réel ajouté au dépôt.
- Menu calculateurs : remonte désormais les répondants observés lors de l'identification initiale sans imposer un scan complet ou les tests propriétaire ; état invalidé par génération de preuve, pas d'identité OEM inventée. Sélection live : case directement interactive et texte cliquable, seulement signaux mesurés. Enregistrement CSV : arrêt si génération de preuve change même si VIN inconnu.
- Capacités CAN : libellés compréhensibles FR/EN. Export JSON complet des commits précédents conservé. Aucun test/CI intermédiaire ; qualification physique sur Release autorisée.

## Retour propriétaire Android / ELM327 sur Mach-E — 26/11/2026

- Deux exports fonctionnels identiques : 27 PID annoncés, répondants 7E8/7EA/7EC/7EE/7EF, VIN Ford lu, modes DTC 03/07/0A positifs sans code. CSV 51 valeurs / 12 paramètres, VIN vide et profil Camaro erroné. Ne pas déduire l'identité OEM des adresses ni l'état de santé batterie de PID 5B.
- Commits d4eb9bc et 0e120e6 : export JSON intégral du rapport OBD (rawLog et provenance inclus) dans Reports via stockage existant, VIN physique figé pour CSV live, affichage répondants OBD indépendamment de la topologie GM, capacités adaptateur lisibles, DoIP avancé replié par défaut, restauration CAN distinguant refus de configuration et perte réelle de session ; ESC seulement si le mode moniteur peut encore être actif.
- Suite : affichage des répondants issus d'un test fonctionnel terminé de la même connexion et du même profil, avec régression écrite ; possibilité d'adopter le VIN avant le premier échantillon CSV uniquement.
- **Non compilé, non testé** conformément aux consignes de clôture de chantier/protocole ; comportement ELM327 réel non confirmé. Restent à vérifier : traces TX/RX de chaque mode CAN, restauration de profil sur clones, ergonomie complète cartographie et qualification réelle. Ne pas déclarer ces anomalies closes sans preuves. Pas de Release, merge, nouvelle branche ou clôture C6/C8.

## PR117 — C6 : sauvegardes physiques et BIN original — dernier état (26/11/2026)

- **HEAD de reprise avant cette note : `f158e980100d990602c9979f09ac564e657a70e5`; PR #117 ouverte (brouillon), `chore/unified-ci` non fusionnée.** Six commits de code : `a5d55ad`, `1916d4c`, `7c1eced`, `1ff30dd`, `3ff17f7`, `f158e98`.
- **Windows E39 — récupération hors ligne :** vérification de l'unicité des métadonnées JSON de blocs, lecture bornée, contrôle des preuves `Prepared` + `OriginalCrcVerified` + `OriginalBytesVerified` avant le premier `EraseStarted`. L'absence, l'ordre erroné ou la corruption des preuves empêche de déclarer les originaux intègres. Comparaison facultative du BIN original 3 Mio avec son empreinte dans le manifeste et tous les secteurs physiques ; bouton Windows FR/EN et argument facultatif `--inspect-write-journal <journal> [original-3MiB.bin]`.
- **Android C6 — inspection sans connexion ECU :** `EcuPhysicalBackupInspection.inspect` vérifie le journal chaîné d'une transaction terminée ou interrompue, les secteurs `BASELINE_CHECKED`, l'identité VIN/ECU/firmware et chaque fichier physique sur disque par lecture SHA-256 bornée. `EcuWriteTransaction.inspectRecoveryEvidence` expose le rapport, incluant `journalDisposition` distinct de l'intégrité des blocs. **Cette API Android n'est pas encore un écran UI de récupération** ; aucune prétention de programmation matériellement qualifiée.
- **Tests ajoutés mais non exécutés :** falsification des blocs et métadonnées JSON, absence d'accusé de lecture/CRC, fichier BIN incorrect, mauvais VIN/OSID, sauvegarde Android manquante/altérée et état de journal après erase. Pas de compilation ni campagne intermédiaire conformément aux consignes ; l'ancienne CI verte `e3b5f2a` concerne la clôture logicielle DoIP et ne valide pas ce HEAD.
- **Limites :** géométries et pilotes matériels ECU supplémentaires, autorisations OEM, restauration physique et raccordement UI Android restent à qualifier/implémenter ; aucun rollback automatique. C6 **non clôturé**, C8 non entamé ; ni fusion, ni nouveau Release effectué. L'APK 2.0.46 publiée précédemment ne contient pas ces commits.

## PR117 — C6 : inspection Android des sauvegardes ECU après interruption (26/11/2026)

- **Cette reprise** : `EcuPhysicalBackupInspection.inspect` relit en lecture seule le journal Android SHA-256 chaîné, vérifie la cible ECU (famille, firmware, VIN) et compare chaque `BASELINE_CHECKED` avec son fichier `.ecu-block` strictement identifié. Relecture par blocs bornés, sans charger tout le flash en mémoire ; données et fichiers supplémentaires/manquants/incohérents refusés. Un état de journal **écriture/effacement potentiellement incomplet** est exposé séparément de l'intégrité des originaux. L'API publique `EcuWriteTransaction.inspectRecoveryEvidence` permet à l'application de consulter la preuve sans démarrer le pilote.
- **Windows E39** : inspecteur des originaux renforcé contre les métadonnées JSON ambiguës et exigence de correspondance avec les événements `OriginalBytesVerified` du journal ; lecture des fichiers à taille bornée. Ajout de la comparaison d'un BIN original de 3 Mio (SHA complet du manifeste et octets par secteur physique), par commande `--inspect-write-journal <journal> [original-3MiB.bin]` et via bouton localisé FR/EN dans l'onglet de récupération.
- **Commits de cette session :** `a5d55ad`, `1916d4c`, `7c1eced`, `1ff30dd` et correctifs de reprise. Toutes les opérations nouvelles sont **hors ligne et sans écriture ECU**. Les tests unitaires ont été ajoutés mais **pas exécutés** avant clôture C6 ; DoIP reste clos côté logiciel sur `e3b5f2a`, C8 dernier, aucune fusion/Release/branche créée.

## PR117 — C6 : traçabilité des preuves E39 et conclusion de cette session (26/11/2026)

- **PR #117** : chantier C6 en développement. Dernier ensemble de commits de cette session sur `chore/unified-ci` : `6cef80e` (annulation E39 Windows), `4998f61` (annulation aux frontières ECU Android), `8fbdfa6` puis `cc9fc55` (réservation exclusive de DLL J2534, même profil Windows, vérification tension/identité), `26dc559` (sauvegarde physique + géométrie secteur dans GUI/CLI), `d11ed2a` (aide FR/EN et documentation), `68f1221` (contrôle de manifeste VIN/OSID), `a008668` (erreurs CLI exactes selon preuve manquante).
- La vérification hors ligne distingue **trois preuves** : journal séquentiellement cohérent, blocs physiques intègres, manifeste cible VIN/OSID structurellement valide ; l'affichage de géométrie MPC5566 est seulement une cohérence silicium. Aucune de ces preuves ne démontre à elle seule l'identité physique ECU courante, les protections OEM ou la possibilité de restauration.
- Régressions écrites (incluant désormais l'absence de manifeste, OSID nul et empreinte mal formée), **aucun test/compilation intermédiaire exécutés**. Le registre Android de pilotes flash physiques demeure non qualifié, C6 et les protocoles restants sont ouverts. DoIP déjà validé logiciellement sur `e3b5f2a`, C8 dernier. Aucun merge ni Release dans cette session.

## PR117 — C6 : vérification physique des sauvegardes dans la console Windows (26/11/2026)

- **Commit `26dc559`** : `--inspect-write-journal` inspecte le journal et les blocs originaux physiquement sauvegardés, signale les fichiers absents/modifiés, retourne un résultat non positif si les sauvegardes d'une transaction achevée sont manquantes. L'onglet Windows « Récupération ECU » affiche les secteurs originaux, tailles et SHA-256 avec un contrôle hors ligne des bornes d'effacement du silicium MPC5566.
- **Limitation non contournée :** la géométrie silicium cohérente n'atteste pas que la carte E39/E39A, le constructeur ou le chemin de récupération matériel sont qualifiés ; aucun effacement, reflash, restauration ou accès réseau n'est réalisé par cet inspecteur.
- Documentation utilisateur FR/EN et tests de cohérence géométrique écrits, non exécutés. La clôture de C6 et la campagne de validation restent à réaliser.

## PR117 — C6 : annulation fail-closed et verrou pilote J2534 (26/11/2026)

- **PR #117, branche `chore/unified-ci`, C6 toujours actif.** Commits `6cef80e`, `4998f61`, `8fbdfa6` et cette reprise : annulation contrôlée aux frontières du pilote ECU et du journal durable, sans autoriser de commande tardive si le pilote retourne après annulation.
- **Windows E39** : contrôles d'annulation après les réponses d'identification, d'entrée en programmation, sécurité OEM, transfert du chargeur RAM, sonde CD39, lecture/écriture et mesure de tension. Régressions offline simulant quatre réponses tardives ; aucune campagne lancée.
- **Android** : la transaction d'écriture ECU vérifie l'annulation avant/après chaque callback externe (identité, tension, lectures, sauvegardes, journal, effacement, écriture). Régressions pour réponse tardive de tension, lecture mémoire et journal de référence ; **pas de pilote flash Android réel enregistré**.
- **J2534 local** : ajout d'une réservation de fichier exclusive pour le chemin de la DLL constructeur couvrant la lecture physique initiale, la programmation et le journal. Plusieurs processus CamaroDiag utilisant cette même DLL ne peuvent pas mener deux programmations E39 simultanées ; les pilotes distincts restent indépendants. Les entrées Windows x86/x64 d'une même DLL partagent cette réservation. Les autres logiciels ne respectent pas nécessairement ce mécanisme : il ne garantit pas à lui seul l'exclusivité physique de l'ECU.
- **Tests écrits, non exécutés** : conformément au choix propriétaire, aucune validation C6 intermédiaire. DoIP est déjà clos logiciellement sur `e3b5f2a` (Actions #45805147429), C8 reste dernier chantier. Aucun nouveau test matériel, merge ni Release effectué dans cette reprise.

## PR117 — C6 : isolation ECU, annulation et capacités réelles (26/11/2026)

- **Protocole DoIP déjà validé logiciellement** sur `e3b5f2a5a0ef704da7a5d622ef8b11116f337d96` (Actions #45805147429), aucune modification des moteurs DoIP après cette acceptation. **Chantier C6 toujours ouvert**.
- Android `EcuWriteExecutionEngine` : réservation exclusive non bloquante **par instance de pilote physique** pendant tout le préflight, lecture ECU, preuve durable, effacement, programmation, relecture et journal de fin. L'instance en concurrence est refusée sans émission ECU. Annulation/erreur libère toujours la réservation. Vérification explicite de l'annulation avant chaque effacement/commande d'écriture et avant/après la publication finale ; les journaux/drivers non coopératifs ne permettent ni écriture tardive ni faux succès. Tests coroutine d'accès concurrent, liaison indépendante, annulation et journal en échec écrits, **non exécutés**.
- CLI locale E39 : le résultat de programmation n'est désormais affiché **qu'après** la fermeture complète et le flush du journal durable ; si cette fermeture ou l'annulation échoue, il n'y a ni message de succès ni code de sortie 0. Commit `73bea169` ; non testé avant la clôture C6.
- Windows E39 : verrou de `NativeE39WriteSequence` déjà présent conservé. Le niveau `NativeE39BenchWorkflow` réserve maintenant la **même instance ITransport** de l'identification/VIN jusqu'à la fermeture logique de la séquence, couvrant préparation OEM/seed-key, chargement RAM, prélecture complète et sortie du journal. Deux workflows utilisant cette instance ne peuvent s'intercaler, les transports distincts restent indépendants, annulation libère la réservation. `NativeE39WriteSequence` revérifie aussi le token **après** une lecture de tension potentiellement non coopérative et **après** un append de complétude, avant la moindre nouvelle émission ou succès déclaré. Trois scénarios de simulation couvrent annulation avant erase, après erase et lors de Completed, sans retry et avec preuve de récupération. **Non exécutés**.
- Préparation des capacités : `EcuBenchExpertPlan` exige l'identité contrôleur et firmware observée ainsi que le type de mémoire exact (CALIBRATION vs PROGRAM_FLASH vs DATA_FLASH vs EEPROM) et la voie qualifiée du pilote. `DiagnosticRouteSelector` conserve les diagnostics, la console, les sauvegardes et les opérations en lecture vérifiées ; seuls `PROGRAM`/`RESTORE` exigent le pilote matériel **effectivement enregistré** et compatible firmware/région/accès, sans liste noire artificielle des noms ELM/J2534. Les modèles de faux descripteurs servent exclusivement aux tests hors ligne, ne s'enregistrent jamais comme pilotes réels. Suites de tests écrites, non exécutées.
- ELM/STN : `ElmObdSessionProfile.fromObservation` préserve désormais un protocole réellement annoncé `1..A` après réponse positive PID00, y compris J1850/ISO9141/KWP/J1939, sans configurer d'en-tête CAN sur un protocole non CAN ; sans réponse physique observée il restaure le mode auto. Régressions écrites, non exécutées. Ne pas prétendre que tous les clones ELM prennent en charge tous les protocoles.
- **Limites / suite C6 :** registre de pilotes de flash matériels Android encore vide ; géométries, OEM, restauration, expérience sur adaptateur réel et routes/calculateurs supplémentaires non qualifiés. Les réservations en mémoire sont par **instance**, pas un mutex matériel universel ni un verrou interprocessus ; un autre logiciel/boîtier peut accéder au même ECU et la sécurité OEM demeure indispensable. Poursuivre les fonctionnalités logicielles et écrire les tests sans lancer de gate jusqu'à la **clôture effective de C6**, conformément à AGENTS.md. C8 reste final.
- Commits de cette reprise : `54d78c4`, `ea671eee`, `046ba7d`, `b84e44d`, `ded1e11`, `6da31bf`, `5f058329`, `656260d`. PR #117, branche `chore/unified-ci` ; aucune fusion ni Release.

## PR117 — DoIP ISO 13400 : clôture logicielle VALIDÉE (26/11/2026)

- **Preuve : [GitHub Actions #45805147429](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45805147429), conclusion SUCCESS sur le SHA exact `e3b5f2a5a0ef704da7a5d622ef8b11116f337d96`.** Réussites : tests Android Debug, lint et `app:assembleDebug` ; build et autotests Windows (y compris exclusion mutuelle E39 C6), Python Connectors 3.11/3.12/3.13, ECU natif, parsers/USB et firmwares ESP32/STM32. Aucun résultat matériel inventé.
- **DoIP est clôturé sur le périmètre logiciel ISO 13400 implémenté et simulé**, avec intégration Android, Windows GUI/CLI et Connectors Python, incluant découverte, routage, TCP/TLS, réponses UDS/NACK, DTC/DID, progression, sauvegardes bornées, confirmations de commande et protection de session. Les capacités OEM non implémentées ne sont pas présumées ; les essais réseau/passerelle/ECU physiques seront faits sur Release avec preuves.
- **C6 reste ACTIF :** la sûreté et les transports sont renforcés, mais les pilotes matériels effectifs et la restauration/programming OEM complète restent à développer/qualifier selon les issues #109/#110. C8 n'est pas entamé. Aucune fusion ni Release sans instruction expresse.
- La campagne valide les sources au SHA cité. Les changements documentaires ultérieurs ne sont pas une preuve logicielle supplémentaire. Les notes historiques ci-dessous décrivent des étapes *antérieures* à cette acceptation, y compris celles qui mentionnent des tests non exécutés.

## PR117 — clôture logicielle DoIP / sûreté C6 (26/11/2026, reprise de 11 h 37 CET)

- PR unique #117 sur `chore/unified-ci`. Campagne de clôture logicielle DoIP en cours : [GitHub Actions #45805147429](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45805147429), **SHA exact testé `e3b5f2a5a0ef704da7a5d622ef8b11116f337d96`**. Dernière observation : Debug Windows **succès** (y compris nouvelle régression de concurrence E39), Python 3.11/3.12/3.13 **succès**, tests ECU natifs/parseurs/USB et firmware ESP32/STM32 **succès** ; Android `unit-tests` encore **en cours** à ce point de reprise. Ne jamais marquer DoIP clôturé avant le verdict complet du job Android.
- Côté diagnostic Android : correction du simulateur LFX pour attacher les données Mode 01, le DTC Mode 02 et ses données freeze-frame au même répondant simulé CAN `7E8`, sans assouplir l'attribution physique des vrais véhicules. Ajout du test `freezeFrameDtcAndValuesRemainPinnedToSyntheticPhysicalEcu`. Commits `e7720e4`, `f07bb76`, correction syntaxique `520750d`.
- Côté app Android : compilation corrigée pour le vrai namespace de `UdsNegativeResponseException` (conservation des NRC) et l'import `androidx.compose.foundation.clickable` de la carte DTC. Commit `e0730ea`.
- C6 Windows : `NativeE39WriteSequence` acquiert un verrou non bloquant **par instance de liaison IKernelLink**, empêchant deux écritures concurrentes sur la même session ECU, sans bloquer les liaisons indépendantes. Un `using` libère le verrou même après annulation et erreur ; les nouvelles régressions utilisent un journal suspendu et une annulation de préflight. Commit `7b6c904`. Les autotests Windows du gate ci-dessus sont **verts en simulation** ; aucune qualification ECU physique ou pilote flash n'est revendiquée.
- Les passages antérieurs de clôture DoIP ont mis au jour puis fait corriger : Python fixtures inventaire/monitoring, doublon de ressources FR/EN, six décodeurs C# `ReadOnlySpan`/await, test de commande UDS, packages Kotlin réconciliés, ancien constructeur LFX et absence de provenance freeze-frame. Ne pas réappliquer les variantes historiques. La correction du chemin absolu `--rx-file` est `fd642d3`.
- **Reprise suivante :** lire l'état de la campagne #45805147429. Si le job Android échoue, récupérer ses logs et, si nécessaire, l'archive JUnit, corriger les erreurs de manière groupée avant **une unique nouvelle campagne de clôture**. Si tous les jobs réussissent, enregistrer le périmètre logiciel DoIP comme validé **uniquement sur le SHA de la campagne** ; les tests matériels restent pour la Release. C6 reste actif : compléter les vrais pilotes et l'intégration des capacités ECU/transport selon [#109](https://github.com/Hellorheaven/CamaroDiag/issues/109) et les exigences [#110](https://github.com/Hellorheaven/CamaroDiag/issues/110) avant clôture du chantier. C8 reste final, ni merge ni Release sans accord.
- Aucune nouvelle PR, branche, fusion ou Release ; tout reste sur `chore/unified-ci`. La modification de ce document de reprise après le SHA du gate n'affecte pas les sources testées.

## PR117 — DoIP Python : refus corrélés, inventaire progressif et verrou VIN (26/11/2026)

- C6/DoIP : correction fonctionnelle du transport Python. `Session.exchange_sequence` était resté en appels `exchange` séparément verrouillés malgré les déclarations antérieures ; il partage désormais réellement `_exchange_owned` avec l'échange simple et garde un verrou unique pour tout le lot, y compris les callbacks. `expected_vin` impose une relecture ECU F190 sous ce verrou avant toute commande, avec fermeture sans émission mutante en cas de divergence ou réponse invalide. `doip_cli` transmet ce VIN ; annulation, échec ou callbacks incertains retirent la session. Tests mock et socketpair/loopback ajoutés mais non exécutés.
- Refus réseau Python corrigés : `TransportRefusal(layer, code)` dissocie NACK d'en-tête validé, routage refusé, NACK diagnostique et `NegativeResponse` UDS (SID/NRC). Validation de version avant classification ; ACK de mauvaise adresse/écho ou code positif invalide reste une erreur de protocole. Un NACK idle n'est jamais imputé à l'échange suivant. L'inventaire et `main()` émettent `failure_code`, `reason`, et les champs UDS le cas échéant, sans retour réussi fictif.
- `inventory_ecus` émet `on_progress` uniquement après clôture du socket ECU et nouvelle vérification de l'identité de passerelle ; copie détachée des lignes et conservation des codes d'erreur/timeout, arrêt en cas d'échec de callback, trace ou changement de passerelle. La CLI sérialise le statut `inventory_progress` en JSON partiel sur stderr avant de rendre le résultat final seulement après fermeture du journal. Les régressions précédemment rédigées ont été réconciliées et complétées ; aucune exécution de test, compilation ni CI n'a été déclenchée.
- C6/DoIP toujours **en cours**. Aucun protocole nouveau, fusion ni Release. Poursuivre les fonctionnalités applicables et réservations de sessions ; réserver la campagne de validation au seul critère de clôture défini dans AGENTS.md.
- Commits de ce lot : 829af5bcb680646886e8b66be4ad841dee229e11, 6a98e555c4d9de141a4b7910d2f4bd8ce905ff92, 14081b0dc638aa270cf7b45d57304b4e8e6b92dd, b7ae7c59292fbf9e5f68755c603d8cf4ecb52bc7, c525ccca86328bce703736aab8d88e5087cae61c, fec6c8ca00420da0b0307b84e30dfc93c560b867, 6298bebc2d2ac7fbfc893d3ae73c88dc8f8b8eb4, 3d3e848a23f577c26ac7d0b623c1d3c39119310a, 53d9d5e6121d5a251d0a1c721f0ee09a33dc3a23, 728bff045cd5eb3938f7cc4c0cee2c21f5beadf7, 7e56382c30af539e13dd030f0d9cdfe63f6fa08d, 78ed1abf4f0f681a2e5c151c6d89f019f3f9a1cc.

## PR117 — consolidation des sources Android et progression DoIP (26/11/2026)

- C6 / DoIP : les répertoires fautifs `com/camaradiag/` créés lors de reprises concurrentes coexistaient avec les sources `com/camarodiag/`, avec le **même package Kotlin**. Réconciliation atomique, blob/SHA vérifiés : huit sources `communication/main` (DoIP, sauvegardes/ZIP, ELM, Bluetooth, PID et échecs transport), cinq tests `communication/test`, quatre sources `app/main` (ViewModel, UI, scan et calibration), les moteurs DTC multitrames `diagnostic/main`, et leurs suites de test. Les deux fichiers orphelins `ObdCanMonitorRecords` (source et test) sont également dans le chemin canonique ; aucune copie `com/camaradiag/` ne reste dans l'arbre Git. La version `SafeObdRequestPolicy.kt` conservée est celle qui préserve les validations multiréponses `parseAll` et DTC numérotés (la copie raccourcie a été écartée).
- Android : `MainViewModel.readDirectDoIp` préserve les réponses déjà vérifiées dans l'écran et distingue le résultat final de l'état partiel ou annulé. Le message de complétude est émis seulement après retour de `DoIpDirectRead.read` (socket fermé) avec tous les retours attendus ; la version FR/EN indique `X/Y réponses vérifiées`. `DoIpCommandProgress` refuse index hors ordre, duplication, réponse vide ou complétude prématurée, avec deux tests JVM écrits. Les consentements existants et contrôles de génération de session sont préservés.
- Vérification statique de l'arbre Git réalisée : zéro fichier sous un chemin `/camaradiag/` dans le HEAD après consolidation ; aucune compilation, test JVM, CI ou qualification matérielle exécuté. Refaire les vérifications de compilation Android/Windows/Connectors **uniquement à la clôture du protocole ou chantier**. C6 et DoIP restent ouverts. Les anciennes copies restent accessibles dans l'historique Git mais ne font plus partie des sources du HEAD.
- Commits : 121c4379120c6e4621f47e18a5adcd9045cb28bc, cc6e9c4fd18c47477e3b5735c7594c8fc71e5d6e, 2cc99c61f8f55d7c4b3e68cc41eb14d5baebcd70, f60226e0374471ace016e3b9edfa0bb262b61274, 0f2d21450665b2cd61dd6d741a4dee99b32b57a3, f8fd457173ed3100bf9f3045340e48f6c2aa81dc, a7974fcde21dd0c76df4a67dd56bdc7bdf75e341, 8eb366041b4866d4d848319025a920cb5f2ec8a9, a5f6443c1bd5e4b8d65e4f7feae475bc8bf01447, 31b7072c2bb6fa016990467035d0bf625c3265a3.

## PR117 — séquences DoIP et publication après fermeture, Windows/Python (26/11/2026)

- C6 / DoIP : Python CLI `sequence` émet désormais chaque réponse validée sur stderr comme `sequence_progress` avec `partial:true`, `complete:false`, numéro, réponse hexadécimale, VIN, ECU, testeur, passerelle, transport et compteur. La réussite `sequence_complete:true` n'est publiée qu'après fermeture réussie de la session et des traces ; en cas d'échec de commande ou de fermeture, `sequence_summary` conserve le nombre de réponses publiées et `complete:false`. Aucune réémission automatique.
- Windows : `DoIpDiagnosticTransport` ajoute une réservation de session exclusive partagée entre l'échange simple et la séquence, couvrant le contrôle du VIN UDS F190 et toutes les commandes + callbacks. `DoIpVinReader.ExchangeSequenceVerifiedAsync` utilise cette opération atomique. Les appels concurrents sont refusés sans interrompre le propriétaire ; échec de callback = session retirée. `DoIpSequenceProgress` publie désormais aussi des événements JSON `sequence_progress` et `sequence_summary` sur stderr, avec cible/route, compteurs, réponse brute et indication de complétude. La CLI Windows n'affiche ni `sequence_complete:true` ni le message localisé `SequenceComplete` avant la fermeture du transport et du journal ; même si toutes les réponses sont reçues, une fermeture en erreur produit un résumé incomplet.
- Tests écrits, non exécutés : Python progression, échec second paquet et fermeture en erreur ; Windows conflit de requête depuis callback et session retirée sur callback en erreur ; validité et ordre des événements JSON Windows, impossibilité de déclarer un succès prématuré, échec de fermeture malgré toutes les réponses reçues. Documentation de qualification FR/EN révisée. C6/DoIP restent ouverts ; aucune compilation, CI ni essai matériel.
- Note historique désormais résolue par la consolidation Android ci-dessus : les anciennes copies `com/camaradiag/` ont été réconciliées et retirées du HEAD. L'arbre canonique est `com/camarodiag/`. Vérifier la compilation de l'ensemble à la clôture, sans recréer les doublons.
- Commits : 05fe12a3e0d1a9bc3369d7ab8857192bdb7b9dfd, 4ebcac459b3e326ffc63f9c3c5cf25181892127a, 2e28fc1ea45d952837eb482235b1018b508d1d52, 587ea3d5370614eea0264dfc1bbe334aa082a3c4, 7c7855418981ddb281d20b93c912078b23406799, 4797d62c26fac7c3d4cdb99ad28b788877c1bd9f, ec9551bfb6d3297740e2ef41aafc33a68876598b, f507ded7f4c0266f4a24952ac71f5165a379b226, f0d06e28c3845d1e9b35fee2668f2e030f07db0f, 0d14fdf04d6a44a34e511fca223b92b30be31284, 06d3e60e7adbcc9191ec853bf33d02ae030d774c, 6baf226e9e70e22ff84449e5f2cb807a971ffcc0, 4f7087a943966e8805637296d80c9ea879aa9494, b40d8b265ec615fcba6133bb882b2f18a4541b90.

## PR117 — séquences diagnostiques DoIP atomiques, Connectors Python (26/11/2026)

- C6/DoIP : `Session.exchange_sequence` garde désormais un seul verrou d'opération pour tous les échanges et callbacks de progression d'une séquence. Un échange, une attente ou une seconde séquence concurrente est refusé sans fermer le propriétaire actif. `Session.exchange` et la séquence partagent le même moteur de réponse `_exchange_owned`, qui n'acquiert pas le verrou de façon réentrante. Les échecs d'échange ou de callback retirent la session, avec libération du verrou même en cas d'exception. Aucun retry.
- Quatre régressions écrites : verrou pendant les callbacks, refus de concurrence depuis le callback, vrai thread concurrent, fermeture/libération après erreur d'échange ou de callback. Documentation FR/EN mise à jour. Tests et compilations **non exécutés** selon la décision du propriétaire ; C6 et DoIP restent ouverts, sans qualification matérielle.
- Commits : ed000189441068e0588d5c1ebc4bcce1b4efe7d5, 564bc4d0dced5d6e94e474dfd0f42bc27e2788ef, 68abf559821c5e60e404657baf427a8a907f1a72, e3a8d07a9653d9428328aca60c3474cf211ba1c3, 91d15de2ca4b337e70f979cf5169da78c20b5000.

## PR117 — qualification des refus DoIP et NRC UDS (26/11/2026)

- C6/DoIP : les trois moteurs conservent séparément les refus d'en-tête DoIP (NACK générique valide de longueur 1), le refus d'activation de routage, le NACK diagnostique et le NRC UDS. Les erreurs sont typées, avec code brut et, pour UDS, SID demandé lorsque disponible. La version, les adresses et l'écho éventuel de la requête sont contrôlés avant attribution ; ACK positif non nul, mauvais écho et mauvaise adresse restent des erreurs de protocole, pas des refus corrélés. Android/Python n'attribuent pas un NACK reçu à l'inactivité à la prochaine requête non émise. Windows vérifie la version avant attribution d'un NACK d'en-tête. Aucun retry automatique et aucune extension des autorisations ECU. Le parseur Windows d'état de passerelle refuse le nombre de sockets actifs supérieur au maximum, comme les deux autres moteurs.
- Les inventaires Android/Windows affichent le type et le code hexadécimal en FR/EN ; Android expose aussi ces motifs dans les parcours passerelle, lecture/échange et sauvegarde. Les rapports CLI Python et Windows incluent failure_code et, pour UDS, nrc/requested_service ; les refus terminaux sont des objets diagnostic_error sur stderr avec complete:false, sans succès stdout ni changement du code de sortie. Le journal brut reste disponible. Un code inconnu n'est pas interprété comme un code constructeur connu.
- Régressions écrites sur sockets loopback/pair (Android/Python) : refus de routage/diagnostic, mauvais écho/adresse, ACK positif invalide, NACK d'en-tête, fermeture sans retry et isolation au repos ; Windows : codec, NRC UDS, inventaire et compteur de sockets ; Python : sortie CLI d'échec et classification. Documentation FR/EN actualisée. Tests et compilation non exécutés selon directive du propriétaire. C6 et DoIP restent ouverts ; la recette physique reste pour Release.
- Base du lot : 9b8e150a1c1fcbea7cd40a1442d6026543e7379c. Dernier commit fonctionnel de ce lot : 3639a36f737a7bdf9edffaf06a8f30a0519c3ff9 ; documentation de qualification : 911ce6858aec0e930b9e4e1ff28120b53315ff10.

## PR117 — inventaire ECU DoIP progressif (26/11/2026)

- C6/DoIP : Android, Windows et Connectors Python publient des observations détachées au fur et à mesure des interrogations d'adresses logiques explicites UDS F190 ou OBDonUDS F802/F810. Chaque ligne, y compris échec, est exposée seulement après fermeture du socket de l'ECU et revalidation de la passerelle. Les erreurs de trace, d'observateur, de TLS et de changement de passerelle restent fatales ; aucune nouvelle cible après ces erreurs. Les erreurs de communication ne prouvent jamais l'absence d'ECU. Android distingue VIN, protocole, NRC, timeout et communication ; Windows distingue timeout, réponse/identité invalide et communication ; Python conserve notamment le NRC numérique et le timeout.
- Interface Android : résultat partiel mis à jour par callback, cause localisée FR/EN, erreur finale ajoutée aux observations déjà présentées tant que le contexte reste courant. Windows : console mise à jour par ECU, compteur de cibles interrogées et cause FR/EN, vérification du journal et du contexte avant affichage. Les deux CLI émettent des événements JSON inventory_progress sur stderr avec complete:false ; seul le résultat final après fermeture du journal est complet sur stdout. Pas de nouvelle autorisation de programmation.
- Régressions écrites : Android loopback UDP/TCP, NRC, fermeture avant publication et changement EID ; Windows orchestration réelle via délégués, ordre de fermeture et revalidation, timeout et arrêt si passerelle modifiée ; Python ordre de revalidation, snapshots détachés, timeout, changement de passerelle et échec de callback. Aucun test, compilation ou checkpoint exécuté. Qualification FR/EN actualisée. C6 et DoIP restent ouverts.
- Commits du lot : 05169e684205c421cf4721f2e165dd9c7a5d425a, 0add88959d52595b01d9d01607615604311d46fd, df0f0c5f6b788724ce430a5cd20555308dcf1387, 775f318369f412c3ba45a0646b4dde05bac1e55e, a7459b75bbdd5d8a5b849f9267d944c35d22c868, 0234c13c84dfe0e362b8916c2de21c1a92017bd7, 4063822d34e10b33d9e9b6b223200f342e1d85d9, e7ca79c8a0dc084d90f6981631f3752c8bd4d586, 17d2b9a327a739deb709bb55e03c3b743339c5fb, e4b5a82a9182f3fab5856d7f4b0ae0acd55e1520, 7f2b953ff38796f5474913696a7afa9a51552953, 09c0608bb1a6a8bff90fac7dbd88583a23d84228, e5b77bd180aa42b371e7d985af2c7f8c8a9128d1, 00ed4119c5cdb5f7209f51ad0421072d9d727fb9, 2937b25f90f5f125e42600f00eb92e75bf9807c7, e937ca03ae472bf13c8f13b591cb53b48a9b3c55, d4d12836ab7ceb9f41ed7909e318b272303395f8, 53d87aef572ffa8d1a417bdee251cbfc3ed7c18a.

## PR117 — intégrité interplateforme des sauvegardes DoIP (26/11/2026)

- C6/DoIP : Android réutilise EcuZipCompletionGuard pour le contrôle de complétude des archives de mémoire DoIP à l'import et avant publication. Le garde contrôle les en-têtes locaux, le nom, la méthode, les flags, les tailles et CRC après décompression, les descripteurs éventuels avec ou sans signature, les offsets exacts du répertoire central et sa fin. Les trois entrées sont contiguës, sans préfixe, chevauchement, entrée cachée ni suffixe hors commentaire ZIP déclaré. Archive classique stockée/DEFLATE, taille compressée bornée à 33 Mio. Le garde conserve une fenêtre circulaire de 512 Kio ; l'ancien appel des autres archives reste compatible. Android conserve une seule région de référence à l'import et compare l'autre par blocs de 8 Kio ; la vérification temporaire compare directement par blocs aux captures. Syntaxe horodatage explicite harmonisée.
- Windows : contrôle indépendant de la structure ZIP (répertoire, CRC et tailles, en-têtes locaux et descripteurs), CRC-32 calculé sur les données, SHA-256 incrémental et comparaison des deux régions de 64 Kio en 64 Kio. La comparaison de chaînes JSON accepte des échappements équivalents, pas une modification du périmètre. Profil lu sur un seul handle borné à 16 Kio, adresses hexadécimales de longueur explicite et identité canonique ; la publication impose aussi le budget d'acquisition.
- Python : même validation de fin de ZIP et de disposition locale, descripteurs, absence de préfixe/suffixe/chevauchement, CRC via ZipFile et comparaison par blocs de 64 Kio avec hash incrémental. Les erreurs de décompression sont rapportées comme archives invalides. Réconciliation de doip_capture.py et doip_cli.py : réapplication conditionnée aux SHA des versions déjà publiées comportant délai global et publication après fermeture des ressources ; vérification du HEAD effectuée, tests de capture antérieurs conservés.
- Scénarios de régression ajoutés pour les trois plateformes : fin tronquée, répertoire contradictoire, CRC, tailles, offsets, et pour Python en-têtes locaux, descripteurs de flux non seekable, ordre inversé, dernier octet divergent, horodatages invalides ; pour Windows échappement JSON équivalent. Documentation de qualification FR/EN actualisée. Limites : ce contrôle atteste l'intégrité locale, pas l'origine matérielle ni une autorisation d'écriture ; les formats ZIP64 et archives à préfixe/suffixe ne font pas partie du format DoIP de sauvegarde défini. Aucun essai de véhicule ni compilation/tests exécutés ; les scénarios ajoutés et l'interopérabilité réelle des archives restent à valider à la clôture de C6/DoIP.
- Commits de ce lot : a7a080558548b29118e89f7b5795f4bcda6e6f98, 735792d575788276d277846d2f63e2ebf766c15e, 3336282caa358e1f63359679d0794256c60f6be4, 0f70d527c55e1ec142eb598e4a3d1d992db0692e, f48feb22b55533e8860155f21dcfe39d95d7f86c, e125b8da492aed78813c1eab5bbd31f8d21e5b3d, 81344b96c32d22b2969bee7f6f6c38803551cdc7, 6889e2f165710e9ff176a331870261519b14a0cd, c06d697e27c7355747d50b65634189cdebed4b9f, 668288e7447790b2898f01c25450913c9b8ddd3f, d48bacbd04d06d1859dc09e9af8b29be8fd15eba, 93a4b4d247d2266240c85a52cb62af50fd4e1fbd, dd94a4aabff3b0c85c9db5f5a7a874fa584d8731, c98c095e0350b17ee9444bb1031cbf13b741536b, eb50d01d7b55f656a187492ab5c4968b57ca8dee, 937ea09aa0a8fb780d0667b2c41a50a724ee943a, fb7ae9a9860430c00e9324ac9593ea181b771745, 195c414b3c3a63d97ec9a774c3382f28a3af4ecf. C6/DoIP restent actifs.

## PR117 — reprise Bluetooth ELM et sélection temps réel (26/11/2026)

- C6 : l'interface ne déclenche plus une recherche BLE en parallèle d'une sélection Bluetooth, y compris après autorisation Android. Une seule recherche est admise à la fois ; elle est annulée et rejointe avant une nouvelle connexion générique, ses résultats sont liés à la génération du compte et de la connexion. Les interrogations Bluetooth/USB de la liste s'exécutent sur IO ; annulation de la recherche lors du changement de compte et de la destruction du ViewModel.
- L'initialisation ELM s'effectue dans une session de commandes exclusive, avec une échéance coopérative globale de 45 s pour les sondes, un délai ATZ de 3,5 s et publication de la disponibilité seulement après la réussite du lot et vérification de génération. Les ouvertures RFCOMM/BLE/USB/Wi-Fi conservent leurs propres délais. Avant ATZ, l'ouverture RFCOMM purge le flux résiduel jusqu'à une fenêtre calme ; si un ancien monitoring produit encore des données, un seul ESC est envoyé, jamais de CR seul, et le prompt suivi du calme est exigé. Limites de synchronisation 2 s/64 Kio, hors éventuelle latence native du pilote. Échec = fermeture, pas de reconnexion automatique.
- Les écritures RFCOMM sont bornées sur un worker, avec fermeture du socket exact lors d'un timeout ou d'une annulation (au plus 4 s pour la phase d'écriture ordinaire ; 1,5 s pour ESC initial). L'autorisation d'émission est revérifiée après purge et avant l'écriture physique. Aucune réémission automatique après transmission incertaine. La fermeture RFCOMM précède celle des flux. La politique d'erreur différencie un timeout de prompt (pas de perte physique présumée) d'une fermeture explicite suite à un timeout d'écriture ; les erreurs d'une génération révolue restent ignorées. Les délais coopératifs ne garantissent pas le retour d'une API Bluetooth native défaillante, notamment close().
- Le polling n'est plus lancé pendant la transition de connexion. Après sélection explicite d'un adaptateur prenant réellement en charge OBD standard, la nouvelle session réactive la découverte temps réel (y compris après une perte de lien ou un changement de compte). Les données restent liées à la génération de la connexion. Dans le véritable écran LiveDataScreen, une seule cible toggleable accessible pour ligne et case, choix anonyme lié à la connexion et dialogue fermé si aucun signal observé. Aucun changement de protocole actif.
- Régressions ajoutées : flux résiduel, ancien moniteur, absence de prompt, socket remplacé, écriture native bloquée, timeout du pilote, distinction fermeture/timeout et erreur périmée. Aucun test ni compilation ni checkpoint. Le défaut de démarrage rapporté avec l'ELM déjà connecté au téléphone reste à reproduire sur matériel ; il n'est pas considéré comme définitivement résolu. Le code du démarrage ne demande toujours ni connexion automatique ni permission Bluetooth sans action utilisateur.
- Commits de ce lot : 7e72504934af3defeb239308b67035fcb62ecbd3, 23c717a7d744c2f3eeda726a602bea4e8dd782f6, 6eb5282e2cf1f2bbda5df0a1281a22fd8d5d3b79, 2a09afa5da6a472a4032abe7d9a126c452594f35, 70d026df00c1354f2a5c3efea71bc890d63c43b5, 102e13a0fe5afcc0fd24f2c3a918cf0047b81a26, ccb8a658be5b43349e099ebe9cb5f5956d63c316, 77fe33c0a45b9fcb5cf24f2d72379e54f7869cea, 07dfe7186406d8cffdae1b1cac0d7414c29e1c1a, 33a3c01ab232e783229a2bfffd62a448cf047751, a1ca292cfc708ff90edfa7d16aa8e75b18775f75, ee7e44f82079d02267b29252207c103fe6a3e6f7, 8b5f6907cf9ca2bc7320ceaa0a0fb1fe7e11c82e, 35ac021a12187969c9ce552a6c9e637f55a05bf5, fa499bf7ef38e96c2ad1c3b5f58b344879e63bbc. C6/DoIP restent ouverts.

## PR117 — corrections DTC multitrames et sélection temps réel (26/11/2026)

- C6 : le décodeur de modes 03/07/0A réassemble désormais les réponses CAN ISO-TP multitrames à en-têtes physiques 11/29 bits par répondant, avec validation du DLC éventuel, longueur, séquence, compteur DTC et absence de doublon contradictoire. En présence de multitrames incomplètes ou ambiguës, la lecture du mode reste indisponible plutôt que de fabriquer une liste de défauts vide. Le comportement historique des réponses simples et numérotées est conservé. Régressions réseau de trames simulées : deux ECU entremêlés, fragment manquant, mauvais répondant, mauvaise séquence, longueur incohérente, code zéro et répétition ; correction d'une fixture ELM numérotée dont la première ligne n'avait que cinq octets au lieu de six.
- Réconciliation des deux variantes de Obd2FeatureEngine/ObdScanScreen : couverture des PID par répondant, première page non résolue, attribution incomplète, budget Mode 06 existant et libellé PID 5B conservés avec la sélection limitée aux valeurs lues, la préférence fondée sur VIN physique et le refus d'étiqueter arbitrairement ECM un DTC générique. Tests Mach-E exacts et tests de bitmaps anonymes/physiques réunis.
- Données temps réel : le cache de disponibilité conserve les ensembles PID par adresse et les fige dans la génération de la connexion. Le chemin ELM du ViewModel consomme les observations filtrées dans la même session exclusive ; si les adresses sont connues, seules les réponses des ECU qui ont annoncé le PID sont admises (pas d'attribution d'une réponse anonyme à un ECU). Le chemin J2534 garde le répondant physique contrôlé par le pont. Les signaux sélectionnables restent ceux effectivement mesurés ; la case du sélecteur OBD et sa ligne partagent une seule cible toggleable, fermeture du dialogue si connexion interrompue, scan en cours ou plus aucun PID mesuré. Régressions de cache et d'attribution écrites.
- Commits : f2ba18b79987358c7f7c6f9f308769fa9a53adbc, ca8a34a1eaccfa203f68f2437da9a9b4fff463ce, 7c29d012353adbb8c130c6c1c7e0f2a04fdbd34f, 2919602fa74dec9755e75c9308ffc5dda596560e, 60987aa56f0cae81d4e34821a38b749f616c0ac7, 432955d788e07cef7f8a0514acdd43331e2bfd9e, cdae8c97df8cdb7d2b95059b5ee4fbd7346b5202, e0c2a4c2093399ea19904a820fb76e63bf74ff73, 4941aadbf6790d8e7cdfceffb65d3442aea7d094, 908c8f55aba12747cb0327de21e91586bde4bfe9, 38064f6c0e2fe26e32f3276e6492e0988d192dc7. Aucune compilation ni exécution de tests ou checkpoint. C6/DoIP restent ouverts ; comportement réel ELM327/Mach-E et interaction tactile à qualifier. Aucun changement de protocole actif.

## PR117 — isolation des échanges DoIP et inventaire Connectors (26/11/2026)

- C6/DoIP : l'inventaire Python ne publie plus de résultat positif avant fermeture réussie de la session, ce qui évite les doubles lignes pour un même ECU après une erreur de fermeture. L'accès au socket Python est sérialisé par un verrou non bloquant entre échange et attente ; les appels concurrents sont refusés sans fermer la session de l'autre propriétaire. Avant nouvelle requête, les trames disponibles sont examinées (select TCP, données TLS en attente, sonde bornée) : AliveCheck traité, diagnostic non sollicité journalisé et session fermée sans émettre la nouvelle requête. Le budget global inclut ce contrôle.
- Android : contrôle similaire avant envoi (disponibilité TCP, sonde TLS de 1 ms), réutilisation du parseur de trames au repos, journalisation de la PDU complète sans attribution UDS pour les diagnostics non sollicités, contrôle d'échéance après journalisation. La session n'est jamais réutilisée après une erreur. La détection est préventive, sans garantie contre une réponse identique tardive arrivant après l'envoi suivant ; Windows dispose déjà d'un lecteur permanent.
- Régressions écrites : fermeture inventaire en erreur sans double résultat, accès concurrent, réponse déjà en file, AliveCheck avant échange (Python), réponse spontanée ressemblant à celle du DID suivant (Android loopback). Aucun test ni compilation ni checkpoint. Documentation de qualification FR/EN complétée. C6/DoIP restent ouverts.
- Accès GitHub : les lectures Contents et arbres ont donné temporairement des SHA divergents pour plusieurs fichiers. Après vérification, les blobs Android de sauvegarde et ViewModel du lot précédent étaient toujours disponibles ; le blob Python de ce lot a été réappliqué par mise à jour conditionnée au SHA. Vérifier les empreintes au HEAD plutôt que supposer une perte ou écraser des fichiers. Commits fonctionnels 72c353798dedeff2e9b7ae403bb6916be6ee816e, 75da3cfd306923cb524c4b08f6ee966c8326ca79, c259bc007ba5d423cb077beaec44f1b0fb89ea08, 1faf2ec1485ba54202c9a7625a60f101aa05fd3b, e01e59f2b3dce69f15a1dc9e057b3aa7585c82bf, 7ba15c6aff25675b5c7e80fa5b54faf0aded3514, ac2375102ea40ce63fcc71e94b3719848ca3ee61.

## PR117 — parité Android/Windows GUI des sauvegardes DoIP (26/11/2026)

- C6/DoIP : récupération des blobs Android par l'arbre Git du HEAD malgré les erreurs Contents 404 (ne pas réécrire un fichier sans SHA vérifié). Android partage une échéance monotone pour les échanges de sauvegarde, contrôle le VIN et le DID d'identité après chaque lot de 32 blocs/fin de passe avant progression, et redécouvre la même passerelle après fermeture TCP/TLS avant de retourner la capture. Annulation et changement de contexte revérifiés à la publication. La boucle Android existante de 600 s inclut TCP/TLS/routage ; UDP initial/final et export sont hors budget.
- GUI Windows : validation du budget avant la connexion, vérification de la passerelle après acquisition, contrôle du contexte, de la trace et relecture du profil avant publication ZIP ; renommage de la variable locale de sauvegarde pour éviter son conflit avec la progression du monitoring.
- Android : séparation entre profil vérifiable hors ligne (16 Mio) et acquisition (8192 blocs par passe, au plus 2 Mio). Vérification des deux entrées ZIP octet par octet, quel que soit leur ordre, avec une seule région entière en mémoire ; refus de longueur incorrecte, entrées inattendues/dupliquées et UTF-8 invalide. Interface FR/EN : un profil hors budget reste vérifiable mais ne peut pas démarrer de capture ; contrôle également dans le ViewModel et le moteur avant le réseau. L'intégrité locale ne prouve pas la provenance matérielle. Le lecteur Android utilise les entrées ZIP locales, pas un contrôle exhaustif du répertoire central.
- Régressions réseau loopback et archive ajoutées : succès, changement d'identité, substitution de passerelle après la lecture, limite de blocs, comparaison de régions de plus de 2 Mio. Dépendance org.json de test JVM alignée sur la version déjà employée dans le dépôt. Documentation FR/EN mise à jour. Aucun test ni compilation ni checkpoint déclenché ; C6 et DoIP restent ouverts. Les limites réelles du véhicule et la recette physique restent à vérifier sur Release.

## PR117 — acquisition mémoire DoIP bornée et publication après fermeture (26/11/2026)

- C6/DoIP : Windows et Connectors Python bornent chaque passe à 8192 blocs et les deux lectures mémoire à une enveloppe de 600 s (hors découverte/routage, vérification UDP finale et écriture ZIP). Windows applique un jeton lié à la durée totale et rejette les profils trop grands avant découverte CLI ; Python propage une échéance monotone unique à chaque échange (P2/P2* inclus), y compris VIN/DID d'identité. Les deux implémentations revérifient le VIN et l'identité après chaque lot de 32 blocs ou fin de passe avant publication de progression, puis avant comparaison finale. Python fige les champs du profil pendant l'acquisition. Aucun retry ni commande modificatrice.
- Les CLI Windows et Python ne publient plus le ZIP avant la fermeture réussie de la session et du journal de traces. Windows revalide aussi l'identité UDP de la passerelle et recharge le profil avant publication ; Python conserve sa revalidation UDP et son contrôle du profil. Le contrôle d'intégrité du ZIP n'est pas une preuve indépendante de provenance matérielle.
- Régressions écrites : limite exacte du nombre de blocs, changement d'identité avant progression, même échéance par requête Python, fermeture échouée avant sauvegarde, préservation du périmètre de lecture. Commits 70fb68b49fe66071f8671be2873d5ab8f0dd1d99, 773792192f8edbf593a90222337467ba7a08e607, e62475a2be386b4a526d45ca9f52a6e1dac5dd12, 8f079359e75cd9dd86596c61bf015ab5a03828e7, 4e0efab882d06f7c831c8b674548cf23ebb96bd2, 6bdedb9587c10a8c57eaa89f5b1c2df17e5f5b84, 1a129c3d2956e15a154087cb2e2d2e494b1c5d34, 56ee606a35ba6d821d26f8771eb34db4f5571792, 54f14dac0af8139e216c2f5ccff6e230db25403e. Android DoIpMemoryBackup.kt reste inaccessible par Contents API (404), parité à vérifier sans écrasement. Récupération par blob SHA connu utilisée pour certains fichiers Python, mise à jour conditionnée au SHA. Aucun test ni compilation ni checkpoint ; C6/DoIP restent ouverts.

## PR117 — réconciliation des corrections Mach-E dans les blobs courants (26/11/2026)

- C6 : les versions effectivement retournées par GitHub de l'écran scan et du moteur OBD ne contenaient pas toutes les corrections déjà décrites ci-dessous. Réintégration ciblée sans remplacer les autres fonctions : préférence des capteurs liée au VIN physique valide, aucune persistance pour une simulation ou VIN absent, sélection locale au rapport sans identité, bouton seulement si des mesures existent en connexion stable ; suppression de l'attribution ECM non prouvée pour les DTC génériques. Union des bitmaps fonctionnels anonymes, refus d'une union ambiguë en enquête moteur seule, conservation des bitmaps physiques vides et rejet des mesures anonymes lorsque l'inventaire est attribué. Deux régressions écrites dans Obd2FeatureEngineTest. Commits e76dfc709bbf8f2382ae161d5e64908f08d59865, 5bafff2efb0091ba7425b7d5c5decc1199732df2, 3d36c1f1a7be2a6fb3a4b9c74cd61777b46788af. Plusieurs autres fichiers Kotlin restent inaccessibles par Contents API (404) ; ne pas les recréer à l'aveugle. Aucun test/compilation/checkpoint déclenché, C6/DoIP restent ouverts.

## PR117 — restauration du budget Mode 06 et preuve de réponse (26/11/2026)

- C6 : réintégration de la version bornée du Mode 06 (budget partagé 20 s, annulation, MID non interrogés et résultat partiel), absente du blob courant après réconciliation des modifications parallèles. Les nouveaux parcours PID par répondant, A6 et identité sont préservés. Le bitmap réel Mach-E 460000000001 déclenche une tentative de page 0620 ; sans réponse valide, le résultat reste partiel et ne prétend pas que les tests sont absents. Les régressions existantes ObdCanMonitorRecordsTest couvrent ces cas ; non exécutées. Aucun checkpoint.

## PR117 — A6 et libellés réels dans les données temps réel (26/11/2026)

- C6 : odomètre A6 en temps réel seulement lorsqu'annoncé et effectivement lu, décodage quatre octets non signé /10, km/miles, source stable existante. Traductions A6 et PID 5B dans le catalogue, le scan et les cartes ; 5B n'est ni SOC traction ni mesure certifiée de santé. Cartes temps réel réutilisent les libellés localisés et indiquent le répondant physique. Les préférences de capteurs ne sont persistées que pour le VIN observé et ne contaminent plus le garage Camaro lors d'un essai Ford. Régressions catalogue écrites, non exécutées. Aucun checkpoint.

## PR117 — découverte PID multiréponses et attribution Mach-E (26/11/2026)

- C6 : la découverte fonctionnelle sans en-têtes fusionne les bitmaps valides en union, sans prétendre connaître le calculateur d'origine ; elle ne valide pas une enquête limitée au groupe motopropulseur en cas de bitmaps anonymes contradictoires. Les réponses physiques conservent les ensembles par ECU, y compris les ensembles vides. Une mesure anonyme ne complète pas un catalogue attribué. Le scan affiche la couverture par répondant, l'attribution incomplète et la première page non résolue. Régression avec les six bitmaps réels Mach-E et le PID A6, non exécutée. Aucun checkpoint.

## PR117 — VIN et odomètre sur canal J2534 (26/11/2026)

- C6 : lecture Mode 09 PID 02 avant/après les PID kilométriques sur le même canal physique J2534 sous verrou de session et contrôle d'époque. Décodage VIN strict, aucune attribution si une des deux lectures est indisponible, refus de VIN contradictoires. A6/D3 gardent leur décodage et l'absence de VIN n'est pas remplacée par le profil du garage. Régressions écrites, non exécutées. Aucun checkpoint.

## PR117 — qualification des températures extrêmes OBD (26/11/2026)

- C6 : les PID température à un octet 05/0F/46/5C signalent explicitement les limites de codage 00/FF dans le scan, en conservant valeur décodée, brut et adresse du répondant. Ne pas assimiler arbitrairement ces valeurs à un capteur absent ni à une température physique confirmée. Régression Mach-E 215/-40/15 °C enrichie, non exécutée. Aucun checkpoint.

## PR117 — admission des fonctions OEM après retour Mach-E (26/11/2026)

- C6 : les lectures catalogue OBDb Camaro, enquête LFX et identification GMLAN exigent un VIN Camaro candidat observé sur connexion physique, concordant avec le profil sélectionné. Les vérifications sont répétées pendant les parcours concernés ; les diagnostics génériques restent distincts. Le VIN observé est actualisé aussi lors de l'identification initiale et manuelle, pas uniquement au scan complet. Les topologies incompatibles ne sont pas conservées. Régressions de la politique VIN écrites, non exécutées. Ce contrôle n'est pas une autorisation d'écriture ni une preuve de calibration. Aucun checkpoint.

## PR117 — identité Mode 09 multicalculateur après retour Mach-E (26/11/2026)

- C6 : lorsque les CAL ID, CVN ou noms ECU ne peuvent être décodés sans en-têtes, nouvelle interrogation bornée en conservant les en-têtes CAN restaurés. Réassemblage ISO-TP classique indépendant par adresse, refus des trames tronquées, séquences incohérentes et blocs intercalés sans provenance. Le VIN existant reste sur son parcours éprouvé. Les identités ne sont pas attribuées à un nom de module OEM sans profil. Régressions sur réponses synthétiques intercalées (format observé dans les traces Mach-E), non exécutées. Aucun checkpoint.

## PR117 — odomètre Mach-E et identité réelle du véhicule (26/11/2026)

- C6 : audit ELM lit le VIN réel avant et après A6/D3 dans une session exclusive, refuse un changement de VIN et ne substitue plus le VIN du garage à une identité non observée. J2534 conserve sa lecture kilométrique sans attribution VIN tant que la transaction ne fournit pas cette preuve. Le VIN réel non-Camaro remplace le descriptif Camaro dans le bandeau de connexion après scan/audit ; modules GM non vérifiés retirés de la liste, sans modifier le véhicule du garage. L'observation est invalidée sur changement de connexion/contexte. Le rapport conserve toutes les preuves ; l'écran odomètre masque les sources indisponibles lorsqu'une valeur est exploitable et distingue valeur déclarée d'une vérification indépendante. Ressources FR/EN. Pas de compilation/test ; la protection exhaustive de toutes les fonctions GM et le VIN J2534 atomique restent à compléter.

## PR117 — retour réel Mach-E : scan OBD multicalculateur (26/11/2026)

- C6 : le scan conserve les réponses Mode 01 par adresse CAN, les associe aux bitmaps annoncés et refuse une valeur arbitraire en cas de contradiction sans adresse. Les mesures du scan portent leur répondant, la sélection ne propose que les PID effectivement mesurés et les clés UI distinguent les réponses et unités. A6 est intégré au scan lorsque annoncé ; 31 reste la distance depuis effacement. Le relevé réel A6 41A6000BD967 (77655,1 km) est conservé en régression ; aucune modification de sa formule, refus des kilométrages contradictoires. Les réponses aplaties de PID sont séparées sans concaténation aveugle. Readiness affiche les observations distinctes. Libellés FR/EN. Tests écrits non exécutés ; aucun checkpoint. Les valeurs extrêmes réelles restent brutes, pas de suppression arbitraire des 0xFF. Le réassemblage Mode 09 intercalé, l'identité de l'audit et l'attribution des PID sur ELM sans en-têtes restent à traiter.

## PR117 — arrêt de l'inventaire Android en cas de perte de journal (26/11/2026)

- C6/DoIP : les callbacks de trace UDP/TCP/TLS d'un inventaire Android sont isolés des exceptions de transport. Un échec du journal ne devient plus une ligne ECU indisponible et interrompt les interrogations suivantes. L'annulation reste une annulation ; contrôle du contexte avant publication, testeur distinct de la passerelle. Point d'entrée interne à ports personnalisés limité au loopback TCP pour la régression écrite, non exécutée. Aucun checkpoint.

## PR117 — attribution des échecs de journal pendant inventaire Windows (26/11/2026)

- C6/DoIP : une exception du callback de trace TCP/TLS est distinguée d'une erreur réseau, y compris lorsqu'elle est de type IOException. L'inventaire n'enchaîne plus les ECU après une erreur de journal constatée durant une transaction ; un résultat vérifié n'est ajouté qu'après fermeture de sa session afin d'éviter une double ligne si la fermeture échoue. Annulation revérifiée avant publication. Régression loopback écrite, non exécutée ; aucun checkpoint.

## PR117 — parité WWH Android et Windows (26/11/2026)

- C6/DoIP : les interfaces Android et Windows affichent les masques demandés et effectifs d'état et de sévérité pour WWH 19/42, uniquement quand ces filtres ont réellement été transmis. Les rapports 19/55 et 19/56 n'inventent aucun filtre. Les octets DTC/sevérité restent bruts et les états Android sont interprétés selon les bits disponibles. Un filtre WWH indisponible ne peut pas conclure à l'absence de défauts. Ressources FR/EN et régressions écrites, non exécutées. Aucun checkpoint.

## PR117 — états WWH et filtres effectivement transmis (26/11/2026)

- C6/DoIP Connectors : les rapports WWH 19/42, 19/55 et 19/56 exposent les états normalisés selon le masque disponible, en conservant les octets bruts. 19/42 distingue les intersections effectives des filtres d'état et de sévérité ; aucun filtre artificiel n'est attribué aux requêtes 19/55 et 19/56. Documentation FR/EN et régressions écrites, non exécutées. Aucun checkpoint.

## PR117 — cohérence du comptage DTC Windows et Android (26/11/2026)

- C6/DoIP : le comptage Windows 19/01 affiche aussi le masque effectif et signale un filtre indisponible, y compris si le compteur est nul. Régression FR/EN écrite. Ajustement de compatibilité Kotlin du rendu des états Android (liste d'identifiants de ressources, concaténation explicite). Aucune compilation ni test exécuté.

## PR117 — disponibilité des filtres DTC Android (26/11/2026)

- C6/DoIP : Android affiche le masque effectif pour les résultats DTC 19/01 et 19/02, y compris les listes de mémoire et historiques filtrées. Les états DTC sont traduits FR/EN en ne décodant que les bits disponibles ; le code et l'octet bruts restent affichés. Une lecture sans bit disponible ne remplace plus l'inventaire précédent du calculateur, en DoIP et sur le parcours UDS CAN. Une requête filtrée ne remplace pas l'inventaire complet. Tests de politique écrits, non exécutés ; aucun checkpoint.

## PR117 — masques DTC structurés Connectors DoIP (26/11/2026)

- C6/DoIP : les opérations 19/01 et 19/02 UDS/OBDonUDS des Connectors retournent le masque effectif et la disponibilité du filtre ; les listes 19/02 exposent en plus les identifiants des bits d'état normalisés, sans perdre l'octet brut. Filtre vide distinct d'un résultat sans défaut sur un filtre disponible, masques invalides refusés avant émission. Documentation CLI FR/EN et régressions écrites, non exécutées. Aucun checkpoint.

## PR117 — interprétation DTC DoIP Windows (26/11/2026)

- Console Windows : interprétation des huit bits d'état ISO 14229, filtrée par le masque de disponibilité réellement retourné. Le code DTC 24 bits et l'octet d'état brut restent affichés. Les rapports 19/02 indiquent le masque effectif ; aucun bit disponible ne signifie pas absence de défaut. Inventaires supportés/permanents et WWH affichent aussi les états disponibles sans inventer les définitions OEM. Ressources FR/EN et régressions écrites, non exécutées. Aucun checkpoint.

## PR117 — disponibilité des commandes DoIP GUI Windows (26/11/2026)

- C6/DoIP : activation distincte des commandes passerelle, ECU individuel, opérations exigeant un VIN explicitement concordant et inventaire multi-ECU. Les adresses testeur/ECU doivent être valides et différentes ; l'inventaire peut fonctionner sans ECU individuel. La modification du type de routage et des octets OEM invalide le contexte sélectionné, comme les changements d'adresse et TLS. Les boutons ne constituent pas une preuve de support du service par l'ECU ; les réponses réelles restent nécessaires. Régressions de disponibilité écrites, non exécutées. Aucun checkpoint.

## PR117 — fermeture et publication DoIP Connectors Python (26/11/2026)

- Le transport vérifie que le socket reste courant après chaque callback de trace TX/RX et que le délai reste respecté après décodage final. Une fermeture déclenchée par l'observateur du dernier RX ne valide pas la réponse ni un nouvel échange ; une erreur de close ne conserve pas un socket réutilisable. Régressions TCP loopback et fermeture en erreur ajoutées, non exécutées. Aucun checkpoint.

## PR117 — frontière de fin de transaction DoIP Windows (26/11/2026)

- C6/DoIP : le transport Windows contrôle de nouveau l'annulation et le délai global sous verrou au moment de rendre le socket disponible après une réponse finale. Une réponse devenue hors délai ou annulée retire la connexion, sans réémission. Le contrôle s'applique également juste avant l'écriture après acquisition du verrou TX. Régression TCP loopback d'annulation au dernier RX ajoutée, non exécutée. Aucun checkpoint.

## PR117 — bilan de capture Connectors DoIP CLI (26/11/2026)

- Les sorties stderr partial_sample sont désormais attribuées au VIN, à la passerelle, au testeur, à l'ECU, au transport et au service réellement sélectionnés. Le bilan stdout ne devient complet qu'après fermeture de la session et du journal ; en échec un monitor_summary incomplet conserve le compteur de mesures publiées. Index vérifiés, aucun succès si fermeture échouée ; si stderr lui-même est inutilisable, la cause originale est propagée. Documentation utilisateur FR/EN corrigée, régressions écrites non exécutées. Aucun checkpoint.

## PR117 — parité monitoring DoIP Connectors Python (26/11/2026)

- C6/DoIP : les captures mono et multi-DID UDS/OBDonUDS revérifient le VIN et, pour OBDonUDS, le protocole après chaque lecture avant publication du résultat. Les callbacks ne reçoivent plus de mesure provisoire ; un échec ultérieur conserve les échantillons précédemment vérifiés et retire la session. Une expiration de pause avant le premier octet est normale, une trame incomplète reste fatale. Régressions ajustées et ajoutées, non exécutées. Les délais par échange restent inchangés, la cadence dépend des contrôles supplémentaires. Aucun checkpoint.

## PR117 — invalidation de la découverte DoIP UDP Android (25/11/2026)

- C6/DoIP : le contrôle d'activité s'applique maintenant aux datagrammes de découverte directe, broadcast, multicast, écoute et requêtes d'état/alimentation. La découverte liée à une opération ou un inventaire vérifie en plus le contexte véhicule avant transmission et après observation. Une annonce reçue après invalidation ne peut pas ouvrir une session TCP. Régression loopback ajoutée ; isolation des échecs attendus dans la coroutine du test de monitoring. Aucun test exécuté, aucun checkpoint.

## PR117 — annulation DoIP Android à la frontière de publication (25/11/2026)

- C6/DoIP : l'activité de la continuation réseau est désormais intégrée au contrôle du contexte de session TCP. Une annulation détectée empêche les nouvelles émissions et la publication tardive des mesures vérifiées, réponses de commandes et progressions de sauvegarde ; les traces TCP ne sont plus transmises à un observateur devenu obsolète. Fermeture du socket existante conservée, pas de réémission automatique. Une callback déjà commencée ne peut pas être annulée rétroactivement. Le test loopback existant couvre désormais annulation au dernier RX d'identité UDS et OBDonUDS. Tests écrits, non exécutés ; aucun checkpoint.

## PR117 — délai global des acquisitions DoIP Android (25/11/2026)

- C6/DoIP : le budget TCP global de capture tient compte de chaque lecture DID et de chaque contrôle d'identité supplémentaire (VIN UDS, VIN et F810 OBDonUDS), pour les parcours mono/multi-DID. Il inclut la fin d'une trame Alive Check reçue en bord de période d'attente. Les limites individuelles P2/P2* et le nombre maximal de mesures restent inchangés. Expiration avant le premier octet pendant une pause traitée comme fin normale ; changement de contexte détecté pendant la pause. Régressions déterministes écrites, non exécutées. Aucun checkpoint.

## PR117 — délais de lecture ELM multi-transport (25/11/2026)

- C6 Android : horloge monotone pour la phase RX USB, BLE, Wi-Fi et Bluetooth classique ; chaque attente est limitée au temps restant. Le socket Wi-Fi applique le délai demandé sur le socket courant au lieu de bloquer systématiquement 1200 ms. Les contrôles de session et de prompt restent en place ; durée d'écriture/configuration et latence système hors budget RX. Régressions ajoutées, non exécutées. Aucun checkpoint intermédiaire.

## PR117 — budget commun de lecture Mode 06 (25/11/2026)

- C6 Android : budget monotone de 20 s pour les requêtes Mode 06 (configuration/restauration ELM hors budget), délai de chaque commande limité au temps restant, aucune nouvelle émission après expiration. Les résultats vérifiés sont conservés ; les MID annoncés non interrogés sont explicitement distingués des réponses manquantes et le rapport est partiel. Un bitmap vide valide est distingué d'une absence de réponse ; continuation impossible après E0 rejetée. Le respect temporel dépend du canal sous-jacent. Régressions déterministes écrites, non exécutées ; C6/DoIP restent ouverts, aucun checkpoint ni Release.

## PR117 — alignement des régressions Windows Mode 06 (25/11/2026)

- Les assertions J2534 couvrent les lectures MID et les pages suivantes, tout en refusant les requêtes incomplètes ou trop longues. Tests non exécutés. Le budget temporel global Mode 06 reste à intégrer : récupération du moteur Android et de certains diffs à nouveau intermittente ; ne pas considérer cette limitation comme publiée. C6/DoIP ouverts, aucun checkpoint.

## PR117 — lecture des moniteurs CAN OBD Mode 06 (25/11/2026)

- C6 : parcours borné des bitmaps Mode 06, lecture des MID effectivement annoncés et décodage de leurs enregistrements CAN de 9 octets (MID/TID/UASID, valeur et seuils bruts). Aucun calcul d'unités ni verdict inventé sans table SAE J1979-DA ; résultats partiels explicitement marqués. J2534 Windows/Android autorise ces lectures normalisées (pas d'écriture). Le rapport existant présente les résultats, pas le bitmap comme mesure. Sources : SAE J1979 / ISO 15031-5, https://phprell.github.io/obd-diag/en/technik/dienste.html. Fichiers Android reconstitués depuis blobs et diffs vérifiés, lecture classique 404. Tests écrits non exécutés ; aucun checkpoint C6/DoIP.

## PR117 — cohérence des freeze frames OBD Mode 02 (25/11/2026)

- C6 : contrôle strict service/PID/numéro de trame/longueur Mode 02, avec provenance CAN 11/29 bits. Une image figée sélectionne un seul répondant pour le DTC déclencheur, ses bitmaps et ses valeurs ; un autre ECU ne remplace pas silencieusement un PID absent. Réponses contradictoires du même ECU rejetées. Régressions écrites non exécutées ; aucun checkpoint C6/DoIP.

## PR117 — identité OBD multicalculateur (25/11/2026)

- C6 : les lectures Mode 09 décodent séparément les blocs ELM numérotés et les réponses complètes anonymes, sans concaténer plusieurs ECU. VIN identiques acceptés, VIN divergents ou enregistrement tronqué refusés ; identifiants de calibration et CVN conservés par enregistrement. Console compatible avec plusieurs blocs valides. Aucun changement de droits d'écriture. Lecture des fichiers confirmée par SHA/blob avant modification. Régressions ajoutées non exécutées, aucun checkpoint C6/DoIP.

## PR117 — clôture fiable de la capture DoIP CLI (25/11/2026)

- Le bilan NDJSON complet est désormais émis après fermeture du transport et fermeture/flush du journal, jamais avant ; une erreur de fermeture conserve les échantillons déjà publiés mais laisse la capture incomplète. Documentation FR/EN du flux et de ses limites mise à jour. Aucun test ni checkpoint intermédiaire. C6/DoIP restent ouverts.

## PR117 — DoIP : distinction fermeture TCP et trame tronquée (25/11/2026)

- Windows DoIP : une fermeture propre entre deux PDU peut conserver la dernière réponse finale déjà validée ; une trame tronquée, invalide ou un débordement constaté avant retour de l'échange interdit le succès et retire le socket. Aucune réémission automatique. Scénario loopback ajouté, non exécuté ; une anomalie arrivant après le retour ne peut pas invalider rétroactivement une réponse. C6/DoIP ouverts, aucun checkpoint.

## PR117 — décodage commun des DTC ELM numérotés (25/11/2026)

- C6 : console et scan utilisent le même assemblage des blocs DTC CAN auto-formatés ELM (longueur, lignes 0..F, découpage, nombre de DTC et absence de code nul déclaré). Plusieurs réponses sont traitées séparément, sans joindre des fragments d'ECU distincts ; réponse incomplète ou compteur incohérent non validés. Les NRC finaux restent distincts d'une lecture réussie. Un bloc anonyme ne prouve pas l'adresse physique. Tests ajoutés non exécutés ; aucun checkpoint C6/DoIP.

## PR117 — intégration console OBD des formats ELM/J2534 (25/11/2026)

- C6 : console opérateur ELM conserve les lignes physiques pour PID ; Mode 09 et DTC utilisent temporairement le format sans en-tête pour l'assemblage natif, puis restaurent ATH1/ATS0 sous verrou et invalident la session en cas d'échec. La console J2534 conserve l'adresse du répondant physique déjà vérifiée avec la réponse assemblée. Tests de régression ELM et progression DoIP Windows écrits non exécutés. Aucun checkpoint C6/DoIP.

## PR117 — suivi des acquisitions DoIP interrompues Windows / CLI (25/11/2026)

- C6/DoIP : CLI NDJSON publie les échantillons vérifiés avec adresse passerelle/testeur/ECU, transport et temps écoulé ; bilan final explicite même en échec ou annulation, sans transformer l'erreur en succès. Console Windows affiche le nombre réellement vérifié en cas de capture partielle (FR/EN), contrôle le journal avant chaque publication. Suivi séquentiel partagé ; aucune mesure non vérifiée déclarée complète. Régressions de ressources écrites non exécutées ; aucun checkpoint. C6/DoIP restent actifs.

## PR117 — classification console OBD des répondants CAN secondaires (25/11/2026)

- C6 : la console accepte les réponses positives et négatives SAE provenant de répondants 29 bits secondaires, au même titre que les 11 bits ; support DLC explicite et bourrage d'une trame classique complète. Option d'adresse exacte pour vérification physique, sans accepter de réponse anonyme pour cette preuve. Aucune extension des commandes modifiant les ECU. Régressions écrites non exécutées. C6/DoIP restent actifs ; aucun checkpoint.

## PR117 — attribution des DTC et sélection télémétrie par ECU (25/11/2026)

- C6 : les DTC SAE sur canal J2534 physique sont identifiés par adresse CAN, les DTC ELM fonctionnels restent OBD sans attribution ECM inventée. Les listes standard et UDS sont distinctes ; un rescan ne remplace que les modes confirmés du répondant courant. Effacement J2534 ne retire que les défauts standard non permanents du canal confirmé ; ACK fonctionnel ELM ne prouve pas l'effacement de tous les répondants, conserve le snapshot jusqu'à rescan. La télémétrie générique accepte les ECU secondaires même sur Camaro, restriction FlexFuel primaire maintenue. Mode 03 explicitement non supporté toléré dans le scan J2534 partiel. Tests écrits non exécutés. Aucun checkpoint C6/DoIP.

## PR117 — parité Android des canaux J2534 secondaires (25/11/2026)

- C6 Android : même politique de paires physiques que le pont Windows ; lecture sur ECU secondaire explicitement sélectionné, pas d'effacement ni de FlexFuel sur ces canaux. Adresse réelle du répondant conservée en télémétrie ; longueurs strictes pour PID 5B, E0 et sondes large bande supplémentaires. Tests ajoutés non exécutés. Accès aux fichiers rétabli après correction du chemin. C6/DoIP restent ouverts, aucun checkpoint.

## PR117 — extension des canaux OBD J2534 physiques (25/11/2026)

- C6 pont Windows : lecture SAE J1979 sur paires physiques ISO 15765-4 11 bits 7E0..7E7 / 7E8..7EF et 29 bits 18DAxxF1 / 18DAF1xx corrélées strictement. Aucun broadcast ou changement d'ECU ; effacement réservé au canal primaire avec autorisations et contrôle de vitesse/régime existants. Régressions Windows écrites non exécutées. Parité Android à réaliser (accès GitHub à certains fichiers intermittent). C6/DoIP restent ouverts, aucun checkpoint.

## PR117 — découverte PID multicalculateur et télémétrie générique (25/11/2026)

- C6 : collecte des bitmaps SAE Mode 01 par répondant réel avec suivi indépendant des pages, rejet des doublons contradictoires et conservation du statut incomplet lorsqu'une page manque. Télémétrie standard générique : source stable par PID, pas de substitution silencieuse si le répondant disparaît, identifiant CAN dans les libellés des mesures/CSV ; restriction ECM conservée pour Camaro confirmé. Ajout du PID 5B lorsque réellement annoncé et lu (durée de vie batterie hybride, pas état de charge ni capacité EV propriétaire). Tests écrits non exécutés ; aucune CI. C6/DoIP restent actifs.

## PR117 — export des mesures DoIP partielles vérifiées (25/11/2026)

- C6/DoIP Android : chaque échantillon validé porte le VIN et l'adresse logique de passerelle observés ; un rapport partiel est constitué immédiatement et reste exportable après annulation ou erreur ultérieure, exclusivement pour le contexte véhicule/compte courant. CSV avec capture_complete, requested_samples et verified_samples ; statut partiel visible en FR/EN. Aucun résultat non vérifié ajouté ; changement de contexte efface toujours les données. Régressions écrites non exécutées, aucun checkpoint. C6/DoIP restent actifs.

## PR117 — parité Android / CLI des échantillons DoIP (25/11/2026)

- C6/DoIP : Android mono/multi-DID et OBDonUDS, CLI Windows DID simple : chaque mesure est vérifiée sur la même connexion avant publication. Recontrôle du contexte Android après la vérification ; résultats déjà confirmés conservés en cas d'échec ultérieur. Régression Android UDP/TCP loopback écrite pour deux mesures, VIN ou protocole divergent sur la deuxième ; aucune exécution. Cadence dépendante des temps ECU supplémentaires, pas de promesse de temps réel déterministe. Aucun checkpoint CI. C6 et DoIP restent actifs.

## PR117 — DoIP temps réel vérifié avant publication (25/11/2026)

- Windows C6/DoIP : monitoring DID simple, multi-DID et OBDonUDS vérifie désormais l'identité après chaque échantillon avant de le transmettre au callback UI/CLI/export, au lieu de publier des mesures provisoires et vérifier seulement en fin de session. Le premier échantillon vérifié reste disponible si le suivant échoue ; le nouvel échantillon incohérent n'est jamais publié. Aucun replay ou changement d'ECU. Tests loopback adaptés aux lectures d'identité supplémentaires, non exécutés. Coût réseau accru et cadence réelle dépendante du temps de réponse ECU. Aucun checkpoint CI ; C6/DoIP restent ouverts.

## PR117 — séparation des réponses ELM et restauration des en-têtes (25/11/2026)

- C6 Android : les commandes du moteur OBD conservent désormais les véritables séparations de lignes ; le scan Live emploie le décodeur strict PID au lieu de concaténer plusieurs répondants. Mode 09 et inventaire DTC passent temporairement en format ELM sans en-tête pour bénéficier de l'assemblage interne, puis restaurent ATH1/ATS0 sous verrou, même en annulation. Une restauration non confirmée invalide la session physique, jamais une connexion de remplacement. Correction des imports de régression console 29 bits. Régressions écrites non exécutées ; aucun checkpoint CI. C6 et DoIP restent ouverts.

## PR117 — arrêt CAN monitor et corrélation fonctionnelle 29 bits (25/11/2026)

- C6 : arrêt monitor ELM/STN par octet ESC sans CR supplémentaire ; la purge RX Bluetooth bornée ne retarde plus l'interruption d'un flux continu. Attente du prompt obligatoire, données résiduelles ignorées pendant l'arrêt. La console corrèle les réponses fonctionnelles 29 bits séparément par répondant, sans émission automatique sur l'adresse déduite ; conserve RX et ACK pour trames brutes non diagnostiques sans exception de corrélation. Régressions écrites non exécutées ; aucun checkpoint, C6/DoIP restent ouverts.

## PR117 — négociation ELM et restauration du protocole (25/11/2026)

- C6 Android : sélection initiale automatique ATSP0 et relevé ATDPN, preuve ECU 0100 séparée des capacités annoncées ; aucune preuve CAN issue d'un protocole non CAN, aucun ajout artificiel du protocole 6. Le profil CAN 6/7/8/9 n'est conservé que sur réponse positive ; à défaut retour automatique. Console capture/TX, ELM UDS et STN UDS restaurent le profil et l'en-tête fonctionnel correspondant, sans basculement systématique vers 11 bits/500 kbit/s. En cas de nettoyage incomplet, fermeture de la session selon politique existante. Tests écrits non exécutés. Les protocoles legacy annoncés ne constituent pas une validation des décodeurs K-Line/J1850 ; DoIP et C6 restent ouverts. Aucun checkpoint CI.

## PR117 — démarrage Android avec ELM Bluetooth déjà connecté (25/11/2026)

- Retour propriétaire : chargement en boucle si Bluetooth ELM connecté avant ouverture. Cause exacte non reproduite. C6 : accès au service Bluetooth différé ; connexion RFCOMM bornée à 12 s avec fermeture du socket exact sur annulation ; purge RX bornée à 500 ms/8192 octets. Authentification Firebase : attente bornée à 15 s, message FR/EN et retry, invalidation des callbacks tardifs, aucun privilège ni accès hors ligne sur timeout. Régressions écrites non exécutées. Aucun checkpoint CI, C6/DoIP restent actifs.

## PR117 — scan OBD complet sans changement de protocole et parité DTC J2534 (25/11/2026)

- C6 : le scan complet interroge les métadonnées du connecteur déjà configuré, sans ATZ/ATSP imposant CAN 11 bits 500 kbit/s. Les trois modes DTC conservent leur preuve indépendante ; un mode 03 non confirmé n'efface ni les défauts antérieurs ni les résultats 07/0A. J2534 accepte l'indisponibilité explicite de chacun des trois modes en inventaire, tout en rejetant les réponses malformées. Rapport propriétaire J2534 avec lignes par mode, statut partiel et bitmap vide valide. Tests de régression écrits, non exécutés. Le choix initial du protocole et les restaurations après capture restent à auditer ; aucun checkpoint CI, C6/DoIP restent actifs.

## PR117 — preuves OBD réelles dans le rapport fonctionnel (25/11/2026)

- Rapport propriétaire Android : conservation bornée des véritables commandes/réponses OBD de VIN, répondants, bitmaps, DTC et readiness, y compris réponses négatives et NO DATA. Pas de données J2534 synthétiques. Le JSON peut contenir VIN et informations ECU : partage volontaire uniquement. Régressions écrites, non exécutées. Aucun checkpoint, C6/DoIP restent actifs.

## PR117 — fiabilité découverte PID (25/11/2026)

- C6 : cache Mode 01 ELM/J2534 lié à une génération ; découverte incomplète renouvelée après 10 s même non vide, bitmap complet valide même vide conservé, horloge monotone et rejet des opérations obsolètes. Le parseur accepte le remplissage d'une trame CAN physique complète avec PCI cohérent et longueur SAE exacte, et le DLC explicite. Réponses tronquées refusées. Régressions écrites non exécutées ; aucun checkpoint. C6/DoIP restent actifs.

## PR117 — retour Mustang : sélection Live et lecture DTC (25/11/2026)

- Android C6 : le sélecteur Live ne présente que les signaux réellement décodés dans le contexte courant ; disponibilité mémorisée séparément de la fraîcheur des valeurs, cases sélectionnables, catalogue OEM non lu masqué, remise à zéro sur changement véhicule/connexion et rejet des lots obsolètes. Les préférences restent par véhicule/compte. Un PID annoncé mais jamais décodé n'est pas affiché.
- DTC OBD : messages de résultat dans l'écran DTC, zéro défaut vert uniquement après réponse complète ; absence ou réponse partielle distincte. Décodeur prend en charge réponses CAN single-frame avec padding/PCI et réponses ELM multi-lignes numérotées complètes, sans interpréter les fragments ni modifier les ECU. Régressions écrites non exécutées. La cause exacte sur la Mustang reste inconnue faute de traces brutes ; recette CAN/DTC sur Release par le propriétaire. Aucun test/build/checkpoint, C6/DoIP restent ouverts.

## PR117 — séparation lecture VIN et concordance profil (25/11/2026)

- C6 Android : lecture VIN physique et concordance du profil sont deux preuves distinctes ; un VIN Ford valide reste une lecture réussie mais une discordance avec le profil Camaro est signalée séparément. Même filtrage de topologie pour OBD et J2534, y compris VIN absent. Export : un rapport interrompu ne peut être entièrement réussi. Tests écrits, non exécutés ; aucun checkpoint CI. DoIP/C6 restent actifs, aucune qualification matérielle supplémentaire.

## PR117 — retour matériel Mustang Mach-E 2023, diagnostic OBD générique (25/11/2026)

- Rapport physique fourni par le propriétaire : Bluetooth Classic connecté, réponse OBD 7E8 à 0100 et réponse readiness ; VIN exporté vide, lecture VIN/PID/DTC déclarée échouée. Le propriétaire confirme séparément avoir vu le VIN exact de sa Ford à l'écran lors de la connexion. Aucun VIN Ford réel ni contenu brut de réponse n'a été fourni ; pas de preuve matérielle DoIP.
- Correction Android C6 : le rapport enregistre séparément VIN sélectionné et VIN fraîchement observé, vérifie celui-ci avec un délai allongé et un nouvel essai borné (aucune substitution par le VIN enregistré). Un répondant 7E8 ou 29 bits confirmé est un répondant OBD générique, jamais une validation d'ECU GM. Suppression des lignes de topologie GM dans le rapport sans VIN Camaro compatible sélectionné et observé ; aucune déduction d'ECU précis. Protection de la sauvegarde/synchronisation du profil Camaro contre un VIN hors Gen5/6 et des scans automatiques spécifiques au mauvais véhicule. Le scan générique reste disponible.
- PID : vérification de la longueur exacte du bitmap positif et distinction bitmap vide/réponse manquante. DTC : rapport par mode 03/07/0A, zéro code positif distinct d'une absence de réponse, conservation des codes précédents du mode indisponible. Readiness : vérification stricte de la longueur. Ressources et messages FR/EN.
- Régressions écrites, non exécutées. Le motif physique précis des échecs initiaux reste à confirmer sur un nouveau rapport après livraison ; ne pas déclarer Ford compatible avec les fonctions constructeur. Aucun checkpoint CI, aucune compilation ni Release. La priorité reste Camaro ; reprendre DoIP/C6 et valider en fin de protocole selon AGENTS.md.

## PR117 — simulation TCP Android et enregistrement 19/05 individuel décodé (25/11/2026)

- Android : le parcours public read conserve les ports ISO standard (UDP/TCP 13400, TLS 3496) ; un point d'entrée interne readAt permet uniquement les ports alternatifs sur loopback TCP non TLS. Les tests de simulation UDP/TCP empruntent le même parcours réel : découverte, activation, Alive Check, ACK, requête physique exacte, VIN initial et final. Sept opérations (19/04, 19/05 FF, 19/06, 19/18, 19/19 et variantes OBDonUDS 19/04/06), cas concordants et divergents écrits, non exécutés.
- UDS 19/05 individuel décodé sur Connectors, Android, Windows GUI/CLI : DID:longueur documenté, même décodeur structuré que FF mais sélection exacte d'un seul enregistrement et absence distinguée. Réponse originale conservée, refus des enregistrements supplémentaires ou inconnus, VIN F190 avant/après. Parcours brut historique maintenu. CLI Connectors stored-record --record 01 --did-lengths F40D:1 ; Windows --uds-stored-record 0x01 --stored-did-lengths F40D:1 avec VIN. FR/EN.
- Régressions écrites sur les trois plateformes. Aucun test, build ou checkpoint CI déclenché. C6 et DoIP restent ouverts ; ne pas considérer cette simulation écrite comme validée, ni la qualification physique comme acquise. Restent l'audit des fonctions DoIP applicables, les corrections de cohérence et la validation de clôture.

## PR117 — décodage des mémoires DTC utilisateur (25/11/2026)

- UDS 19/18 et 19/19 : parcours structurés Connectors Python, Android et Windows GUI/CLI. Sélection mémoire explicite, écho mémoire/DTC vérifié, longueurs documentées, VIN F190 avant/après et réponse brute originale conservée. Aucun repli vers la mémoire principale.
- CLI Connectors : memory-snapshot-decoded / memory-extended-decoded avec --memory, --dtc, --record et --did-lengths / --record-lengths. Windows : sélecteurs --uds-memory-snapshot / --uds-memory-extended et catalogues existants --snapshot-did-lengths / --extended-record-lengths. Ressources FR/EN.
- Régressions écrites sur trois plateformes et loopback Windows 19/18–19 avec VIN divergent. Aucun test ni build lancé. Restent simulation TCP Android et validation de clôture, autres intégrations DoIP applicables ; C6/DoIP restent actifs. Aucun merge ou Release.
- Référence : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html (19/18 et 19/19).

## PR117 — données DTC étendues UDS 19/06 décodées (25/11/2026)

- Nouveau parcours 19/06 structuré sur Connectors Python, Android, Windows GUI et CLI : DTC et sélecteur explicites, catalogue numéro d'enregistrement:longueur documenté, découpage exact et conservation brute. 01..EF individuel, FE réglementaire OBD (90..9F), FF tous. Refus des numéros réservés, doublons, longueur inconnue, troncatures et réponses hors du sélecteur.
- UDS F190 et OBDonUDS F802/F810 avant/après sur la même session, sans repli automatique ni interprétation physique inventée. Parcours brut historique conservé. FR/EN.
- CLI Python `extended-decoded --dtc 010203 --record FF --record-lengths 01:2,90:1` (ou `obd-extended-decoded`). Windows `--uds-extended-dtc 0x010203 --uds-extended-record 0xFF --extended-record-lengths 01:2,90:1` (ou sélecteurs OBD), VIN obligatoire. Longueurs illustratives à remplacer par les définitions ECU.
- Tests de régression écrits sur les trois plateformes, scénarios Windows TCP loopback pour 19/04 et 19/06 avec VIN final divergent, exemples Connectors et aide Windows actualisés. Aucun test, build ou checkpoint CI déclenché. DoIP/C6 restent en cours ; aucune fusion ou Release. Reste notamment à compléter les parcours Android de simulation TCP, les autres fonctions applicables et la validation de clôture.
- Référence du format : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html (19/06).

## PR117 — snapshots UDS 19/04 décodés et consolidation 19/05 FF (25/11/2026)

- Nouveau parcours 19 04 pour un DTC et un numéro explicite (00 réglementaire si applicable, 01..FE individuel, FF multiple), avec catalogue DID:longueur documenté. Android et Windows GUI/CLI, Connectors Python. Modes UDS (F190) et OBDonUDS (F802/F810) vérifiés avant/après sur la même session. Les valeurs historiques sont conservées en octets, sans extrapolation physique ni conversion en live data.
- Connectors : `snapshot-decoded --dtc 010203 --record FF --did-lengths F40C:2,F40D:1` et `obd-snapshot-decoded`. Windows : `--uds-snapshot 0x010203 --uds-snapshot-record 0xFF --snapshot-did-lengths F40C:2,F40D:1` avec VIN attendu, ou variantes `--obd-snapshot` et `--obd-snapshot-record`. Exemples de syntaxe : longueurs à confirmer pour chaque ECU. FR/EN.
- Refus des DTC/records inattendus, doublons, DID inconnus et troncatures. Pas de basculement automatique UDS vers OBDonUDS. Conservation du parcours brut existant.
- Régressions codec/CLI des snapshots écrites sur les trois plateformes, et scénarios 19/05 FF Windows loopback avec contrôle VIN et Android validation transport écrits. Aucun test ou build exécuté. Le loopback complet Android et les scénarios d'intégration des snapshots restent à compléter à la clôture. C6/DoIP restent actifs ; aucune CI intermédiaire, aucune fusion, Release ou qualification physique.
- Format de référence : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html (19/04, 19/05).

## PR117 — lecture multiple UDS 19/05 FF (25/11/2026)

- Android, Windows GUI/CLI et Connectors CLI Python : requête 19 05 FF, catalogue DID:longueur explicite issu de la documentation ECU, vérification F190 avant/après sur la même session, découpage des enregistrements et DID, conservation des réponses brutes, refus des enregistrements dupliqués, DID inconnus et troncatures. Aucun calcul de longueur OEM par heuristique.
- CLI Python : `stored-records --did-lengths F40C:2,F40D:1` ; Windows : `--uds-all-stored-records F40C:2,F40D:1` avec VIN et adresses de la cible. Exemples de syntaxe uniquement, longueurs à confirmer pour chaque ECU. Interface FR/EN.
- Régressions codec, CLI et identité Python écrites, non exécutées. Restent à compléter : loopback de clôture Windows/Android, couverture d'intégration et validation finale DoIP. Aucun checkpoint CI, fusion, Release ou qualification physique.
- Référence structure du service : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html#reportdtcstoreddata-by-record-number-0x05 (section 19/05).

## PR117 — consolidation 19/05 (25/11/2026)

- Implémentation Windows concurrente GUI/CLI conservée ; les deux méthodes redondantes et la validation dupliquée ajoutées pendant cette reprise ont été retirées. Un seul parcours typé Windows demeure.
- Le nombre de DID annoncé par l'ECU est désormais exposé séparément dans le JSON des CLI Python/Windows et les écrans Android/Windows (FR/EN), sans prétendre déduire les longueurs des DID constructeur. La réponse brute est préservée ; absence de donnée distincte.
- Aucun test, compilation ou checkpoint CI lancé. DoIP/C6 restent ouverts ; 19/05 FF et les autres intégrations DoIP restent à examiner avec définitions réelles et validation de clôture.

## PR117 — UDS 19/05 Windows GUI/CLI (25/11/2026)

- Parité Android/Windows/Connectors : numéro explicite, interface FR/EN, CLI --uds-stored-record avec VIN obligatoire, F190 avant/après, validation de l'écho et des bornes minimales DID, préservation brute et absence de données distincte. Tests parseur, codec, aide et loopback écrits, non exécutés. FF multi-record reste non proposé sans définition OEM. Aucun checkpoint CI ; DoIP/C6 restent ouverts.

## PR117 — UDS 19/05 Connectors et Android (25/11/2026)

- Lecture d'un enregistrement mémorisé explicite 00..FE, sans FF (découpage multi-record OEM non défini), F190 avant/après, réponse vide distinguée, écho et structure DID minimale contrôlés, données brutes conservées. Actions CLI Python/Android FR/EN ; 00 réservé au cas réglementaire compatible. Tests écrits non exécutés. Windows reste à raccorder. Référence https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html . Aucun checkpoint CI.

## PR117 — consolidation des lectures UDS historiques (25/11/2026)

- Loopback Windows 19/0F–13 : contrôle des requêtes physiques exactes, du résultat séparé et de la revalidation du VIN avant publication. Exemples CLI Connectors FR/EN. Tests écrits non exécutés ; aucun checkpoint CI. DoIP/C6 restent ouverts, prochaine analyse 19/05 et intégrations restantes.

## PR117 — lectures UDS historiques Windows (25/11/2026)

- Parité 19/0F–13 sur les trois plateformes : cinq actions GUI FR/EN, CLI explicite, contrôles identité, masque, longueur, écho et données brutes, scope miroir ou émissions historiques sans repli vers OBDonUDS. Tests écrits non exécutés, aucun checkpoint CI. DoIP/C6 toujours actifs.

## PR117 — lectures historiques Android (25/11/2026)

- UDS 19/0F–13 : cinq actions FR/EN distinctes, validation des paramètres avant réseau, rapport historique séparé de la liste active, F190 avant/après et contrôles des réponses. Tests écrits non exécutés. Windows reste à raccorder ; aucun checkpoint CI.

## PR117 — lectures UDS historiques Connectors (25/11/2026)

- 19/0F, 10, 11 (mémoire miroir) et 19/12, 13 (émissions historiques) : commandes explicites, F190 avant/après, résultats distincts des DTC actifs et OBDonUDS, contrôles masque/longueur/écho/doublons, conservation brute des détails. Ces variantes retirées en ISO 14229-1:2020 restent utiles uniquement pour ECU compatibles, aucun repli automatique. Référence https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html . Tests écrits non exécutés ; Android/Windows à raccorder. Aucun checkpoint CI.

## PR117 — parcours applicatifs des données étendues (25/11/2026)

- Tests loopback Windows pour 19/16 et 19/1A avec contrôle VIN final et conservation des octets, exemples utilisateur Connectors FR/EN. Tests écrits non exécutés. Aucun checkpoint CI. Taille uniforme documentée indispensable ; les dispositions variables OEM restent à fournir. DoIP/C6 actifs.

## PR117 — données étendues par numéro Windows (25/11/2026)

- Parité UDS 19/1A et 19/16 Android/Windows/Connectors : GUI/CLI FR/EN, numéro explicite et taille uniforme documentée pour les données, VIN F190 avant/après, corrélation écho/longueur/statut/doublons. Tests écrits non exécutés ; aucun checkpoint CI. DoIP/C6 restent actifs.

## PR117 — données étendues par numéro Android (25/11/2026)

- UDS 19/1A et 19/16 : deux actions FR/EN, numéro explicite et taille uniforme documentée pour 19/16, vérification écho/longueur/doublons/masque, F190 avant/après, résultat distinct de la liste active. Tests écrits non exécutés. Windows reste à raccorder, aucun checkpoint CI.

## PR117 — données étendues par numéro Connectors (25/11/2026)

- UDS 19/1A inventorie les DTC qui prennent en charge un numéro d'enregistrement ; 19/16 lit ses données pour plusieurs DTC avec taille uniforme explicite (pas de découpage OEM inventé). Écho, doublons, longueur et statut disponible contrôlés ; statut nul accepté pour 1A. VIN F190 avant/après, TLS par défaut, CLI FR/EN, tests écrits non exécutés. Référence : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html . Android/Windows restent à raccorder ; aucun checkpoint CI.

## PR117 — consolidation du parcours mémoire DTC (25/11/2026)

- Libellé Android corrigé pour distinguer liste filtrée et inventaire, test loopback Windows de relecture VIN après 19/17, exemple Connectors FR/EN. Tests écrits, non exécutés ; aucun checkpoint CI. DoIP/C6 toujours en cours.

## PR117 — mémoire DTC sélectionnée Windows GUI/CLI (25/11/2026)

- Parité UDS 19/17–19 Android/Windows/Connectors : mémoire explicite, trois actions FR/EN, CLI avec VIN et sélecteur exclusif, F190 avant/après sur même session, corrélation mémoire/DTC/record, résultats bruts séparés de la liste active. Tests de codec/CLI/aide écrits non exécutés ; aucun checkpoint CI. DoIP/C6 restent ouverts.

## PR117 — mémoire DTC sélectionnée Android (25/11/2026)

- UDS 19/17–19 : décodeur commun, vérification mémoire/DTC/record, masque et octets bruts, session DoIP F190 avant/après, trois actions FR/EN et résultat distinct des défauts actifs. Tests écrits non exécutés. Windows reste à raccorder. Aucun checkpoint CI.

## PR117 — lecture DTC en mémoire sélectionnée Connectors (25/11/2026)

- CLI Python : `memory-dtcs`, `memory-snapshot`, `memory-extended` (UDS 19/17–19), mémoire explicite, masque ou DTC/enregistrement explicites, vérification de l'écho mémoire/DTC/enregistrement, statut et octets OEM conservés, VIN F190 avant/après, aucun contournement de sécurité OEM. Tests écrits non exécutés. Android et Windows restent à raccorder. Référence de format https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html . Aucun checkpoint CI.

## PR117 — journal JSONL DoIP Connectors (25/11/2026)

- Parité CLI Windows : `--trace-file` conserve les PDU UDP/TCP/TLS réels, horodatés UTC, avec attribution des événements d'inventaire à l'ECU concerné. Création exclusive, permissions POSIX restrictives, fichier distinct des sauvegardes/profils/certificats, fermeture et traces partielles conservées lors d'un échec. Les erreurs de journal interrompent le parcours. Aide et exemple FR/EN ; tests écrits non exécutés. Aucun checkpoint CI.

## PR117 — parcours applicatifs DTC permanents (25/11/2026)

- Tests loopback Windows F190 → 19/15 → F190 avec rejet du VIN final différent, sélection CLI Connectors TLS/UDS et exemple utilisateur FR/EN. Tests écrits, non exécutés ; aucune campagne CI.

## PR117 — DTC permanents UDS Windows GUI/CLI (25/11/2026)

- Parité Android/Windows/Connectors : lecture 19/15, bouton FR/EN et CLI --uds-permanent-dtcs avec VIN obligatoire, vérification F190 avant/après, résultat distinct du WWH et de la liste active. Tests parseur, transport et aide écrits sans exécution. Aucun checkpoint CI ; DoIP/C6 restent ouverts.

## PR117 — DTC permanents UDS Android (25/11/2026)

- Bouton FR/EN distinct, émission 19/15 sur session DoIP F190 vérifiée avant/après, statut courant brut et masque disponibles, liste active inchangée. Tests du décodeur écrits sans exécution. Windows reste à raccorder. Aucun checkpoint CI.

## PR117 — DTC permanents UDS Connectors (25/11/2026)

- CLI Python `permanent-dtcs` : lecture 19/15 distincte de 19/0A et WWH 19/55, VIN F190 avant/après, statut brut et masque de disponibilité, liste vide possible, refus des réponses tronquées, doublons et bits non disponibles. Tests écrits non exécutés. Référence de format : https://udsoncan.readthedocs.io/en/latest/_modules/udsoncan/services/ReadDTCInformation.html . Android et Windows restent à raccorder. Aucun checkpoint CI.

## PR117 — attribution des traces d'inventaire Connectors (25/11/2026)

- Parité des journaux multi-ECU avec Android/Windows : `--trace` ajoute inventory_target sur les échanges réels de découverte et de session associés à chaque adresse, sans attribuer la découverte finale à un ECU. Une erreur du collecteur de trace interrompt l'inventaire au lieu de simuler un ECU non vérifié. Tests écrits, non exécutés. Aucun checkpoint CI.

## PR117 — inventaire OBDonUDS Android et consolidation des sources (25/11/2026)

- Parité de l'inventaire OBDonUDS Android/Windows/Connectors : bouton FR/EN, F802/F810 stables par session, résultat VIN séparé du protocole brut, erreurs d'identité ECU traitées comme non vérifiées, pas de repli F190. Tests écrits sans exécution.
- Deux doublons Kotlin sous `com/camaradiag/gen5/ui` avaient été introduits dans les lots sévérité/inventaire. Les versions récentes ont été comparées aux versions canoniques : uniquement des insertions, aucune ligne ancienne perdue. Intégration dans `com/camarodiag/gen5/ui` et suppression des chemins erronés. Aucun test/compilation ni marqueur de clôture modifié. DoIP/C6 restent ouverts.

## PR117 — inventaire OBDonUDS Windows GUI/CLI (25/11/2026)

- Parité Windows/Connectors : `--obd-ecu-inventory` et bouton FR/EN, mêmes adresses explicites, F802/F810 vérifiés deux fois sur chaque session. VIN et protocole distingués, aucun repli F190, journal par ECU et annulation existants. Tests de parseur écrits, non exécutés. Android reste à raccorder. Aucun checkpoint CI.

## PR117 — inventaire OBDonUDS explicite Connectors (25/11/2026)

- Nouvelle opération `obd-ecu-inventory --ecus 1234,1235` : identité réglementaire F802/F810 vérifiée deux fois sur chaque session, VIN vérifié distingué de la prise en charge OBDonUDS ; valeur F810 inconnue conservée, aucune bascule F190. Échec TLS interrompt l'inventaire, VIN non ASCII traité comme erreur de protocole. CLI FR/EN et tests écrits, non exécutés. Android et Windows restent à raccorder pour cette variante. Aucun checkpoint CI.

## PR117 — inventaire explicite des ECU DoIP Android (25/11/2026)

- Parité Android/Windows/Connectors : liste d'adresses explicites (1–16), session F190 par ECU, sélection et revalidation de passerelle, arrêt si contexte révoqué ou TLS échoue. Résultat vérifié/non vérifié distinct, journal par adresse, UI FR/EN, aucune topologie ni capacité OEM déduite. Tests parseur et contexte écrits, non exécutés. Aucun checkpoint CI. Récupération des blobs Git du HEAD après réponses 404 intermittentes de l'API Contents.

## PR117 — inventaire explicite des ECU dans la console Windows (25/11/2026)

- Champ liste d'adresses logiques et bouton d'inventaire FR/EN ; utilisation du moteur partagé CLI, contrôles VIN/passerelle, résultats vérifiés/non vérifiés distincts, annulation, journal UDP et PDU attribués à chaque ECU. Le champ ECU unitaire n'est pas utilisé pour cet inventaire. Pas de modification du profil ni de découverte d'adresses supposées. Android reste à raccorder. Aucun test/compilation lancé.

## PR117 — inventaire explicite ECU DoIP Windows CLI (25/11/2026)

- Parité Connectors/Windows CLI : --ecu-inventory 1234,1235 remplace --ecu, 1–16 adresses connues, F190 par session, revalidation passerelle à chaque étape et en fin, TLS sans repli, résultat vérifié/non vérifié. Journal PDU attribué à l'adresse réellement interrogée. Annulation et refus des arguments concurrents. Moteur réutilisable pour GUI Windows. Tests écrits sans exécution ; Android et GUI Windows restent à raccorder. Aucun checkpoint CI.

## PR117 — inventaire explicite des ECU DoIP Connectors (25/11/2026)

- CLI ecu-inventory --ecus 1234,1235 (1 à 16 adresses explicites, aucun balayage implicite), VIN/testeur obligatoires, TLS par défaut, sessions séparées, F190 et revalidation de passerelle avant chaque ECU et après inventaire. Distinction VIN vérifié/non vérifié ; NRC conservé, échec TLS bloque sans repli, aucune capacité de programmation déduite. Tests écrits non exécutés. Android et Windows à raccorder. Aucun checkpoint CI.

## PR117 — validation stricte des paramètres CLI DoIP Windows (25/11/2026)

- Refus avant réseau des options inconnues, doublons, valeurs manquantes et sorties RX déjà présentes ; découverte/statut et échanges typés/bruts concernés. Adresse logique hexadécimale validée sans suppression incorrecte des zéros initiaux. Les commandes brutes restent bidirectionnelles. Tests de régression écrits non exécutés, aucune CI.

## PR117 — lectures sévérité DTC Windows (25/11/2026)

- Parité UDS 19/07–09 Android/Windows/Connectors : masques sévérité/statut, sévérité et unité fonctionnelle brutes, sélection DTC 24 bits, compte/format, validation réponse et F190 avant/après. Console FR/EN et CLI --uds-severity-count/list/status/info. Tests écrits non exécutés, aucun checkpoint CI. Sources de format : py-uds et udsoncan ReadDTCInformation.

## PR117 — lectures sévérité DTC Android (25/11/2026)

- UDS 19/07, 19/08, 19/09 : masques explicites, sévérité/unité/statut bruts et compte/format, réponse vide possible, validation du DTC et des filtres, F190 avant/après, résultats séparés de la liste active. UI FR/EN, tests écrits non exécutés. Windows reste à raccorder. Aucun checkpoint CI.

## PR117 — sévérité DTC UDS 19/07 à 19/09 Connectors (25/11/2026)

- CLI severity-count, severity-dtcs (masques sévérité/statut explicites), severity-info (DTC 24 bits). Compte et format bruts, sévérité/unité fonctionnelle/statut séparés ; résultat vide possible, corrélation du DTC et des masques, refus des doublons/troncatures et revalidation F190. Référence de format https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html et https://udsoncan.readthedocs.io/en/latest/_modules/udsoncan/services/ReadDTCInformation.html ; pas de conformité matérielle revendiquée. Tests écrits non exécutés. Android et Windows à raccorder.

## PR117 — trace et paramètres de session sauvegarde DoIP Windows (25/11/2026)

- CLI --doip-backup : --trace-file distinct du ZIP, conserve découverte et deux lectures réelles même en cas d'interruption ; options P2/P2*, routage ISO 13400 et quatre octets OEM explicites. Contrôle VIN/passerelle au départ et revalidation avant ouverture du socket, identité ECU et double lecture inchangées. Vérification offline reste sans réseau. Aide FR/EN et tests écrits non exécutés, aucune CI. Ne pas partager les traces contenant des données ECU ou VIN sans autorisation.

## PR117 — journal UDP DoIP Windows (25/11/2026)

- Extension de --trace-file aux découvertes unicast/broadcast/multicast IPv6, écoute passive IPv4/IPv6, état/alimentation, et identification UDP des sessions vérifiées. JSONL conserve endpoint, port, direction, données réelles, UTC. Les opérations de découverte peuvent être journalisées avant consentement ; aucun PDU diagnostique mutateur avant consentement. Monitoring revalide l'identité de passerelle avant connexion. Tests écrits non exécutés. Aucun checkpoint CI.

## PR117 — journal DoIP CLI Windows (25/11/2026)

- --trace-file NEW.jsonl pour les échanges bruts, séquences vérifiées, lectures typées et monitoring simple/multi-DID. Journal des PDU réels de session TCP/TLS (contrôle et diagnostic), UTC/direction/adresses/octets, écrit après consentement, CreateNew, jamais écrasé, conservé en cas d'erreur ; distinction du fichier RX. Ne couvre pas encore les datagrammes UDP de découverte. Aide FR/EN et tests écrits non exécutés. Aucun checkpoint CI.

## PR117 — UDS 19/14 Windows GUI/CLI (25/11/2026)

- Parité FDC Android/Windows/Connectors : compteurs signés, aucune confusion avec statut DTC, réponse vide valide, rejet des doublons et longueurs incohérentes, F190 avant/après. Bouton FR/EN et --uds-fault-counters. Tests écrits sans exécution. Aucun checkpoint ni clôture DoIP.

## PR117 — UDS 19/14 compteurs FDC Android/Connectors (25/11/2026)

- Lecture des compteurs de détection FDC, distincts des statuts DTC ; octet signé préservé y compris valeur nonpositive atypique, aucun défaut confirmé inféré, réponse vide possible, doublons et troncatures refusés. F190 avant/après, UI FR/EN et CLI fault-counters. Références : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html#reportdtcfaultdetectioncounter-0x14 et documentation DTC py-uds. Tests écrits non exécutés. Windows reste à raccorder.

## PR117 — DTC historiques Windows GUI/CLI (25/11/2026)

- Parité avec Android et Connectors : quatre boutons FR/EN, --uds-historical-dtc 0x0B..0x0E, VIN F190 avant/après, statut courant brut, zéro ou un DTC. Aucun remplacement de la liste active ni interprétation OEM inventée. Tests écrits non exécutés ; aucun marqueur CI.

## PR117 — DTC historiques Connectors (25/11/2026)

- CLI Python : first-failed-dtc, first-confirmed-dtc, recent-failed-dtc et recent-confirmed-dtc ; VIN F190 vérifié avant/après, résultat JSON nul ou unique, statut courant brut et détection des réponses incohérentes. Tests écrits non exécutés. Windows reste à raccorder. Aucun checkpoint CI.

## PR117 — DTC historiques UDS 19/0B à 19/0E Android (25/11/2026)

- Premier/dernier DTC détecté et premier/dernier confirmé : quatre actions de lecture, résultat absent ou unique, statut courant brut, F190 avant/après, pas de modification de la liste de défauts actifs. Android FR/EN et tests écrits. Windows et Connectors à raccorder. Référence : https://udsoncan.readthedocs.io/en/latest/udsoncan/client.html (ReadDTCInformation). Aucune CI lancée.

## PR117 — identité des mesures DID simples (25/11/2026)

- Windows GUI/CLI : monitoring DID simple vérifie chaque VIN F190/F802 et protocole F810 demandé avant publication, comme le multi-DID. Connectors : lecture DID simple via méthode vérifiée ; F190 renvoie le VIN observé sans seconde lecture contradictoire, autres DID revalidation sur la même session. Tests de régression écrits, non lancés. DoIP reste actif, aucune CI intermédiaire.

## PR117 — corrélation des DID d'identité dans les mesures (25/11/2026)

- Multi-DID Android/Windows/Connectors et monitoring Android/Connectors : si la réponse contient le VIN ou la valeur F810 correspondant à la route, vérifier également ces octets dans chaque réponse avant publication (pas seulement avant/après la campagne). CLI Windows : même contrôle des DID simples et multi-DID. Budget Android identification stable ajusté. Exemples utilisateur Connectors FR/EN, tests écrits. Aucun lancement CI.

## PR117 — identification OBDonUDS vérifiée sur DoIP (25/11/2026)

- CLI Windows : --obd-identify avec --expected-vin, TLS par défaut, découverte F802/F810 répétée sur même session, résultat JSON stable y compris valeur non reconnue sans prétendre à une route OBDonUDS. Android, Windows GUI et Connectors CLI : même revalidation d'identification. CLI Windows contrôle également les données DID simples OBD, notamment VIN et valeur F810 retournés. Aide FR/EN, tests écrits, aucun lancement CI.

## PR117 — cohérence des routes et index vide DoIP (25/11/2026)

- Transport Android/Python/Windows : accepte 59 03 sans enregistrement (index réellement vide), refuse les index tronqués et les inventaires 59 0A sans masque. Android : sélecteur de route OBDonUDS vérifie l'opération DTC ou monitoring selon la demande et n'admet pas la programmation sur ces capacités de lecture ; vérification de contexte avant toute émission de session et avant restitution, sauvegardes liées au profil sélectionné. Tests de régression écrits, aucune exécution ni compilation intermédiaire.

## PR117 — monitoring multi-DID DoIP Windows (25/11/2026)

- Parité GUI et CLI Windows : --monitor-dids / --obd-monitor-dids, une requête 22 par échantillon, géométrie explicite et limitée à 4096 octets, F190 ou F802/F810 avant/après même connexion, annulation, mesures provisoires puis verdict final, journal existant. Aide FR/EN, tests parseur et loopback écrits. Aucun build/test lancé ni marqueur de clôture modifié.

## PR117 — monitoring multi-DID DoIP Android et Connectors (25/11/2026)

- Monitoring UDS/OBDonUDS de plusieurs DID dans chaque requête 22, disposition explicite, plafond 4096 octets par échantillon, validation de chaque réponse et identité avant/après sur le même socket. Android : UI FR/EN, rendu par DID, export CSV avec une ligne par DID et même index d'échantillon ; journal complet et fenêtre récente glissante. Connectors CLI : monitor-dids et obd-monitor-dids avec --layout, mesures provisoires sur stderr et résultat complet uniquement après revalidation. Tests écrits, non exécutés. Windows reste à raccorder. Aucun marqueur CI modifié.

## PR117 — inventaire DTC et index snapshots DoIP Windows (25/11/2026)

- Parité Windows GUI/CLI avec Android et Connectors : UDS 19/0A et 19/03, F190 avant/après, résultats séparés des défauts actifs. Ressources FR/EN, sélecteurs CLI exclusifs avec VIN, tests écrits. Aucun test ni compilation lancé. Référence de comportement : documentation udsoncan ReadDTCInformation (ISO 14229), sans revendication de conformité normative complète.

## PR117 — inventaire DTC et index snapshots DoIP Android/Connectors (25/11/2026)

- UDS 19/0A (DTC pris en charge, y compris statut zéro) et 19/03 (paires DTC/enregistrement snapshot), Android et Connectors CLI. Même session vérifiée F190 avant/après ; résultats séparés de la liste des défauts actifs. Rejet des doublons, formats tronqués et statuts non disponibles. Ressources FR/EN et tests écrits, non exécutés. Windows reste à raccorder. Aucun marqueur CI modifié.

## PR117 — DTC OBDonUDS classiques sur DoIP (25/11/2026)

- Android et Windows GUI : accès distinct aux DTC 19/01, 19/02, 19/04 et 19/06 sur ECU OBDonUDS ; vérification F802/F810 avant et après sur la même session, aucun repli implicite F190, journal et contrôle de contexte conservés. Android n'écrase pas la liste générique par le rapport réglementaire. Connectors CLI : obd-dtcs, obd-count, obd-snapshot, obd-extended ; tests Python ajoutés, aide FR/EN. Aucun lancement de tests ou compilation intermédiaire ; à valider uniquement à la fin du protocole. Aucune qualification physique.

## PR117 — décision propriétaire du 25/11/2026 : tests uniquement en clôture

- Aucun test ni build de validation pendant les développements, y compris les sous-lots et les seuils de 50 commits. Écrire les tests sans les exécuter. Une seule campagne à la fin effective du chantier ou du protocole ; corriger en bloc si échec. Gate global : nouveau marqueur .github/ci-final-checkpoint-request.txt avec scope: chantier ou scope: protocol, nom et critères de clôture. Ancien marqueur historique inactif. Pas de campagnes parallèles redondantes. C6/DoIP toujours actifs ; poursuivre les fonctionnalités sans déclencher de CI. Run 45556023009 lancé avant cette décision ; aucun nouveau run demandé ici.

## PR117 — parité CLI Windows DTC UDS génériques (25/11/2026)

- Services 19/01, 19/02, 19/04, 19/06 accessibles via sélecteurs UDS génériques distincts des commandes OBDonUDS. VIN F190 avant/après, TLS par défaut, choix exclusif, DTC et enregistrement explicites. Aide FR/EN et tests parseur. Le checkpoint 45556023009 valide le parent fc4270f754e509d2409acb14eb0787a712c2d63b, pas ce complément ; prochaine validation groupée nécessaire. Pas de qualification matérielle ni clôture C6/DoIP.

## PR117 — parité CLI Windows UDS DID et scaling (25/11/2026)

- Checkpoint 45553393453 sur ba811a855c781d93471a8adc8a02213a28ac2e07 : succès des 12 jobs techniques (revue ignorée PR draft). CLI Windows ajoute les sélecteurs exclusifs --uds-did et --uds-scaling-did (SID 22/24), VIN obligatoire, F190 avant/après, TLS par défaut, validation SID/DID/données non vides, JSON brut et aide FR/EN. Tests de parseur et décodage ajoutés. Ce nouveau lot nécessite validation ; aucune qualification physique ni clôture C6/DoIP.

## PR117 — vérification finale des défauts DoIP (25/11/2026)

- Android, Windows GUI et Connectors CLI : lectures DTC 19/01, 19/02, 19/04, 19/06 vérifient désormais le VIN F190 avant et après sur la même session, sans publier le résultat typé si l'identité a changé. Trace brute conservée. Tests Windows loopback et Python ajoutés. Checkpoint groupé demandé ; aucun résultat de compilation ou qualification matérielle revendiqué.

## PR117 — correction du simulateur Windows (25/11/2026)

- Checkpoint 45548303381 : compilation Windows 0 erreur/0 avertissement, autotest interrompu car serveur simulé ne répondait pas aux nouvelles vérifications F802/F810 de fin de lecture. Scénario ajusté au véritable dialogue, cas de protocole changé ajouté. Aucun retrait de test ni de contrôle de production. Nouvelle validation nécessaire.

## PR117 — service UDS 24 DoIP (25/11/2026)

- Lecture réelle ReadScalingDataByIdentifier sur Android, console Windows et CLI Connectors (`scaling-did --did F40C`). Contrôle du DID, données non vides, VIN relu avant/après même session, retour brut sans coefficients inventés. Interface FR/EN et tests Python. Postérieur au checkpoint 45548303381 ; pas encore validé par CI.

## PR117 — checkpoint multi-DID et contrôle d'identité (25/11/2026)

- Connectors CLI : revalidation F190 après la lecture simple UDS, avant retour JSON. Validation groupée demandée pour la parité multi-DID Android/Windows/Python, CLI Windows vérifiée, corrélation SID/DTC/WWH et lectures simples. Checkpoint précédent 45501625699 vert 12/12. Aucune fusion ni qualification matérielle.

## PR117 — vérification après lecture DID (25/11/2026)

- Lecture simple DoIP Android/Windows : rejet des données vides et relecture de l'identité avant publication du résultat (F190 pour UDS, F802/F810 pour OBDonUDS). Connectors : même protection OBDonUDS, test de changement du protocole en cours de session. Checkpoint WWH 45501625699 terminé avec 12/12 jobs techniques réussis ; lot multi-DID et durcissement suivants à valider.

## PR117 — corrélation UDS DoIP Android/Connectors (24/11/2026)

- Alignement du contrôle de réponse brute sur le comportement déjà présent Windows : SID 24, DTC 19/04 et 19/06 avec identifiant 24 bits et numéro de record spécifique (sélecteurs FE/FF préservés), groupe fonctionnel WWH et groupe 19/56. Les réponses contradictoires sont refusées au niveau transport, pas seulement dans les écrans spécialisés. Tests positifs/négatifs ajoutés, aucune restriction d’émission SID.

## PR117 — lecture CLI Windows vérifiée (24/11/2026)

- Les lectures typées existantes (WWH/OBD/DTC/multi-DID) peuvent sélectionner explicitement `--expected-vin` : relecture passerelle après consentement, F802/F810 pour OBD ou F190 pour multi-DID générique avant/après sur même session, TLS par défaut dans ce mode, options P2/P2* bornées, résultat complet seulement après vérification. `--obd-verified true` pour multi-DID réglementaires ; échange brut historique et séquence bidirectionnelle conservés. Tests de parseur ajoutés, validation à venir.

## PR117 — multi-DID console Windows DoIP (24/11/2026)

- Accès UI FR/EN aux requêtes multi-DID UDS/OBDonUDS, format CLI Windows déjà existant conservé (0xHHHH:longueur), vérification VIN et protocole avant/après sur une connexion unique, décodage via UdsMultiDidCli et journal existant. Validation à venir avec Android et Connectors multi-DID.

## PR117 — multi-DID Android DoIP (24/11/2026)

- Requête UDS 22 multi-DID et variante OBDonUDS, géométrie explicitement fournie, validation avant réseau, vérification VIN/protocole avant/après sur le même socket. Interface FR/EN, contrôles stricts d’ordre/longueur/doublons, tests ajoutés. Ce lot est postérieur au checkpoint WWH 45501625699.

## PR117 — multi-DID Connectors DoIP (24/11/2026)

- CLI `dids` / `obd-dids --layout DID:longueur,...` : vraie requête UDS 22 multi-DID, longueur explicite d'après définitions ECU, décodage strict des réponses dans l'ordre, limites et refus des doublons/troncatures. Identité vérifiée avant/après sur même connexion ; F802/F810 pour OBDonUDS. Aucun scaling supposé. Tests ajoutés, postérieurs au checkpoint WWH 45501625699 en cours.

## PR117 — checkpoint WWH multi-plateforme (24/11/2026)

- Run 45498873150 sur 876015f : réussi. Nouveau checkpoint demandé sur 81013db5c12775018c1c8b397f959e76cdce8275 incluant WWH Python, Android et Windows. Aucune qualification matérielle ni fusion.

## PR117 — WWH-OBD sur DoIP Windows GUI (24/11/2026)

- Console Windows : accès 19/42, 19/55, 19/56 avec masques et groupe explicites ; lecteur vérifié F802/F810 avant et après sur le même socket, réutilisation des codecs Windows, journal, annulation et réglages TLS/routage existants ; rendu FR/EN. À valider avec le lot Android/Python.

## PR117 — WWH-OBD sur DoIP Android (24/11/2026)

- Services 19/42, 19/55 et 19/56 groupe émissions 33 intégrés au transport Android, sélection explicite des masques et du groupe, vérification F802/F810 avant et après sur la même connexion, décodage structuré des défauts et métadonnées FR/EN. Aucune signification OEM inventée, aucune substitution de la liste DTC générale par un rapport filtré. Tests de codec et erreurs ajoutés. CI 45498873150 réussie sur 876015f ; ce nouveau lot et le précédent Python restent à valider.

## PR117 — services WWH-OBD Connectors sur DoIP (24/11/2026)

- CLI Python : `obd-wwh-dtcs`, `obd-wwh-permanent`, `obd-wwh-readiness` ; services 19/42, 19/55, 19/56 groupe émissions 33, selon les codecs existants Windows. Contrôle F802/F810 avant et après, même ECU/même socket, validation groupe et longueurs, décodage DTC/statut/sévérité sans inventer de signification OEM. Tests d’échanges et refus ajoutés ; nouveau lot postérieur au checkpoint 876015f, non validé matériellement.

## PR117 — checkpoint de correction Android (24/11/2026)

- Validation groupée demandée sur le lot corrigé b618d3477a3e42a8a4f5d0526abe5febb6a113dc. Aucun essai matériel ni Release.

## PR117 — correction du gate Android (24/11/2026)

- Run 45459305032 sur 8c2c607 : Windows, firmware, natif, Python et vérification de révision verts (11/12 jobs techniques). Android : InvalidTestClassError dans DoIpGatewayControlTraceTest ; deux tests runBlocking inféraient un retour Future.get non-void. Retour Unit explicite, aucune suppression de tests. Correction des trois avertissements Kotlin relevés (visibilité copy des cibles/certificats et propriété système nullable). Nouvelle validation nécessaire.

## PR117 — validation groupée DoIP (24/11/2026)

- Run 45456278234 sur d3e91f2 : 12/12 jobs techniques réussis. Demande du checkpoint suivant contenant 3a129db2739762ef77288a95cb01b8a478776901 : Android EID/IPv6/écoute passive et sélection interface, contrôle de passerelle Android/Windows/Python, P2/P2* monitoring CLI Windows. Le lot est implémenté, pas encore validé sur ce SHA. Ne pas déclarer le DoIP physiquement qualifié ni clôturer C6/C8.

## PR117 — sélection de l’interface IPv6 Android (24/11/2026)

- Liste réseau réelle, hors thread UI, des interfaces actives non-loopback capables de multicast IPv6 link-local ; menu de sélection FR/EN, saisie manuelle conservée. Aucun choix automatique, nouvelle lecture à l’ouverture du menu. La sélection reste à qualifier sur le matériel réel.

## PR117 — découverte réseau DoIP Android IPv4 passive et IPv6 (24/11/2026)

- Découverte active IPv6 link-local ff02::1 sur index d’interface explicitement choisi et écoute passive IPv4/IPv6, limitée au VIN sélectionné ; même collecte bornée et refus des identités concurrentes. L’écoute n’émet aucune demande diagnostique ou UDP DoIP ; verrou multicast Wi-Fi Android limité à la durée de l’opération, libéré sur annulation/erreur. Boutons FR/EN et tests de filtrage scope ajoutés. Interface numérique requise, multicast physique à qualifier. Validation groupée nécessaire.

## PR117 — parité monitoring CLI et contrôle Connectors (24/11/2026)

- Monitoring Windows CLI : P2/P2* optionnels dans le délai global, appliqués à toutes les requêtes de la session (identification et mesures), validation avant connexion, aide FR/EN. Connectors Python : contrôle d’identité avant status/power, contrôle du type de nœud annoncé dans EntityStatus, refus de substitution sans émission du contrôle. Tests ajoutés. Aucune qualification physique ; validation groupée à venir.

## PR117 — identité passerelle et IPv6 Windows (24/11/2026)

- Statut et alimentation DoIP dans la console Windows : revalidation de l’identité sélectionnée avant requête, sans effacer la sélection sur erreur de contrôle ; nouvelle découverte explicite nécessaire pour substituer la passerelle. Adresses IPv4 multicast et IPv6 link-local sans scope rejetées en unicast, scope exclu du nom TLS sans désactiver la vérification du certificat. Tests de validation ajoutés. Checkpoint précédent 45456278234 vert ; ce lot reste à valider.

## PR117 — contrôle d’identité avant status/power Android (24/11/2026)

- Les requêtes de contrôle conservent et revérifient l’identité de passerelle déjà sélectionnée avant d’émettre le statut/alimentation. Refus de substitution, ancienne sélection conservée en cas d’échec ; une nouvelle découverte explicite permet de choisir une nouvelle passerelle. EID filtré avant lecture VIN d’une réponse non demandée. Tests négatifs UDP ajoutés. Validation à venir avec le lot Android EID.

## PR117 — identification EID Android et portée IPv6 (24/11/2026)

- Découverte unicast ciblée par EID (champ optionnel FR/EN) et contrôle de la réponse avant sélection ; affiche aussi les octets d’action supplémentaire et de synchronisation VIN/GID sans interprétation OEM. Les changements d’état d’annonce ne sont pas confondus avec une substitution d’identité. IPv6 link-local : scope obligatoire, comparaison des hôtes avec scope et nom IP TLS sans scope, contrôle d’identité même si VIN UDP indisponible. Tests UDP loopback et scope ajoutés. Postérieur au checkpoint en cours 45456278234 ; nouvelle validation nécessaire. C6/DoIP actifs.

## PR117 — validation DoIP (24/11/2026)

- Run 45454645809 sur 8b4672f : succès de tous les 12 jobs techniques, dont Windows (0 erreur/avertissement), Android et Connectors. Revue ignorée sur PR draft.
- Nouveau checkpoint demandé sur le lot contenant 962a70b66d96670d006d89d2c3ecc6a25aebdf7b (IPv6 Python, paramètres session Android et Windows). Ce dernier lot reste à vérifier. C6 et DoIP actifs ; aucune fusion/Release.

## PR117 — paramètres de session DoIP dans la console Windows (24/11/2026)

- Paramètres P2/P2*, type d’activation et quatre octets OEM facultatifs disponibles dans la GUI Windows, défaut historique conservé, valeurs validées avant réseau. Transmission du contexte immuable à tous les parcours (identification, DID/DTC, monitoring, sauvegarde et séquences) ; paramètres visibles lors du double consentement. Ressources FR/EN et tests de validation ajoutés. Ce complément et les deux précédents ne sont pas inclus dans la CI 45454645809 ; prochain checkpoint nécessaire. C6/DoIP restent actifs.

## PR117 — options de session DoIP Android (24/11/2026)

- Réglages avancés facultatifs de routage et temporisation UDS sur Android, valeurs par défaut inchangées (5 s), validation P2/P2*/délai global et type d’activation/4 octets OEM avant réseau. Réponse NRC 78 seule renouvelle P2* dans le délai global ; ACK/AliveCheck ne le prolongent pas. Les paramètres choisis sont immuables pour la commande confirmée et affichés dans le dialogue ; sauvegardes et monitoring utilisent les mêmes options. Ressources FR/EN et tests de bornes/format ajoutés. Aucune valeur OEM supposée. À valider au prochain checkpoint (postérieur au run 45454645809).

## PR117 — découverte IPv6 link-local DoIP Connectors (24/11/2026)

- Client hôte Python : découverte active ff02::1 limitée à une interface explicite et écoute passive sur cette même interface, filtrage port/source link-local/scope, déduplication, VIN/EID et limite 32 résultats. CLI FR/EN `--multicast-ipv6-ifindex` et `--listen-ipv6-ifindex` ; aucune commande diagnostique émise pendant la découverte, aucune émission en mode passif. Les IP link-local unicast exigent un scope ; le scope de routage est distinct de l’identité IP vérifiée par TLS. Tests sockets simulés et parsing CLI ajoutés ; multicast réel non qualifié. Ce complément est postérieur au checkpoint 45454645809, qui valide le SHA précédent.

## PR117 — checkpoint de validation groupée DoIP (24/11/2026)

- Campagne 45453585549 sur `9afc5ff` : 11/12 jobs techniques réussis, Android y compris compilation/tests/lint/assemble du gate, ESP32/STM32, Python 3.11/3.12/3.13 et autres jobs Connectors/native. Windows : compilation 0 erreur / 0 avertissement, self-test monitoring en échec. Revue ignorée sur PR draft. Le correctif de concurrence et les compléments Windows/Connectors ultérieurs ne sont pas validés par cette campagne.
- Nouveau marqueur demandé sur le HEAD contenant `e888c091d1e669a638fb86f8da139058fadd1af0` : validation groupée des correctifs et fonctions DoIP. C6 / DoIP restent actifs, C8 non commencé. Ne pas clore un protocole ou déclarer une qualification physique sans preuve correspondante.

## PR117 — corrélation DoIP après consentement et TLS Windows (24/11/2026)

- Windows console : relecture UDP avant chaque ouverture diagnostique, comparaison IP/VIN/adresse/version/EID/GID avec la sélection et journal UDP existant. Windows CLI séquence et Python CLI séquence : nouvelle découverte après confirmation et avant connexion, refus de substitution ; pas de réémission automatique. Les annonces UDP ne sont pas authentifiées.
- Windows TLS : si certificat client explicitement choisi, exige authentification mutuelle et vérifie le certificat local effectivement utilisé avant activation du routage. Pas de repli en TCP. Régression de comparaison de passerelle et de non-connexion après substitution Python ajoutée. À compiler et valider ; aucun matériel qualifié.

## PR117 — monitoring DoIP en CLI Windows (24/11/2026)

- Options `--monitor-did` et `--obd-monitor-did` sur `--doip-exchange`, VIN obligatoire, sélection TCP/TLS (TLS par défaut), DID et bornes validés avant réseau, vérification de l’identité avant et après les mesures. Sortie JSONL horodatée, mesures provisoires jusqu’au résultat final, annulation Ctrl+C, aide FR/EN, tests parseur. Les options de temporisation P2/P2* spécialisées restent réservées aux échanges unitaires/séquences ; monitoring utilise le délai global. Aucune mutation ECU. À valider sur le prochain checkpoint.

## PR117 — découverte DoIP Connectors IPv4 / EID (24/11/2026)

- Extension du client Python et de sa CLI FR/EN : identification unicast par EID, découverte IPv4 explicite générique/VIN/EID, écoute passive, adresse locale de liaison, filtre port/source, déduplication et limite 32 passerelles. L’identification automatique VIN conserve le refus d’ambiguïté. La découverte ne vaut ni authentification ni autorisation d’écriture. Tests UDP locaux et écoute sans émission ajoutés. Qualification matérielle non réalisée ; validation CI à demander avec le lot courant.

## PR117 — correction de concurrence du transport DoIP Windows (24/11/2026)

- Run 45453585549 : compilation Windows 0 erreur / 0 avertissement mais échec du test de monitoring (session fermée entre deux requêtes). Cause probable identifiée : le producteur vérifiait l'état de l'échange après publication de la réponse, alors que le consommateur pouvait légitimement avoir terminé. Sérialisation de la publication, admission, vérification des doublons et transition à l'état inactif ; maintien du refus des données non sollicitées et de la retraite de connexion après incertitude. Test 128 requêtes successives ajouté. Nouvelle validation indispensable. Les réponses tardives identiques sur un socket réutilisé restent intrinsèquement ambiguës.

## PR117 — monitoring DoIP OBDonUDS Windows (24/11/2026)

- Bouton de monitoring réglementaire dans la console Windows, contrôle VIN F802/F810 avant et après mesures sur une seule connexion TCP/TLS, échantillons identifiés OBDonUDS, ressources FR/EN, annulation et trace existantes. Refus de terminer en succès si identification finale différente. Test réseau loopback ajouté. La campagne 45453585549 vise le HEAD précédent ; ce complément attend la prochaine validation groupée, sans interrompre la CI en cours.

## PR117 — monitoring DoIP OBDonUDS Android et Connectors (24/11/2026)

- Android : bouton de monitoring réglementaire, validation F802/F810 sur le même ECU avant et après mesures, vérification du DID et du contenu, même socket TCP/TLS et certificat choisi, journal/annulation existants, export CSV complet uniquement avec colonne service_protocol (UDS ou OBDonUDS). Mesures partielles visibles mais non exportables comme campagne réussie.
- Connectors Python : action CLI `obd-monitor`, identification réglementaire avant et après, mesures horodatées et partielles sur stderr, résultat complet uniquement après validation ; le monitoring UDS générique conserve F190. Aucune conversion de DID inventée. Tests ciblés ajoutés. CI groupée demandée via marqueur, résultats à constater.
- C6 et DoIP restent actifs ; pas de fusion, Release ni déploiement.

## PR117 — consolidation des chemins Kotlin et reprise CI (24/11/2026)

- Run 45452211613 sur `7321099` : échec Android (déclarations en double et import assertArrayEquals absent dans la copie historique) ; 11 autres jobs techniques réussis, revue ignorée sur PR draft. Cause : sept fichiers avaient été créés sous `com/camaradiag` au lieu de `com/camarodiag`. Historique et différences vérifiés ; les cinq versions enrichies remplacent leurs anciennes copies, les deux fichiers CanTraceFilter et son test sont déplacés sans modification. Les sept chemins erronés sont retirés. Les changements TLS, sélection passerelle, OBDonUDS et import JUnit sont conservés.
- Validation groupée à reprendre sur le HEAD corrigé avec le lot DoIP hôte ci-dessous. Aucun merge ni Release ; C6 et DoIP toujours actifs.

## PR117 — parité DoIP Connectors : temporisations UDS et routage configurable (24/11/2026)

- Client hôte Python : P2/P2* configurables, délai global indépendant, NRC 78 seul prolonge le délai de réponse sans dépasser le délai global. ACK et AliveCheck ne prolongent pas ce délai ; socket retiré après expiration ou erreur. Valeurs par défaut conservées (délai global).
- CLI FR/EN : `--p2-ms`, `--p2-star-ms`, `--routing-activation-type` (2 hex), `--routing-oem-data` (8 hex). Activation normalisée 7 ou 11 octets ; paramètres invalides refusés avant réseau. Aucune valeur OEM inventée. Tests d'horloge déterministe, routage TCP loopback et refus avant connexion ajoutés. Tests de cette tranche à confirmer par CI.
- C6/DoIP restent actifs ; aucune fusion, Release, qualification physique ou déploiement.

## PR117 — correctif compilation tests Android (24/11/2026)

Le run GitHub Actions push 45450659055 sur `70a6c6c` a terminé en échec sur `:diagnostic:compileDebugUnitTestKotlin` : import JUnit assertArrayEquals absent de UdsDtcDecoderTest.kt. Les autres jobs techniques ont réussi (review ignorée sur PR draft). Import ajouté ; aucune modification du protocole liée au correctif. Nouvelle demande de validation à ce HEAD. Le run intermédiaire 45451927382 a été déclenché sur `d11dab8` mais n'est pas une preuve pour le HEAD corrigé.

## PR117 — sélection de route DoIP et identification OBDonUDS (24/11/2026)

- `4ea1eaf` : Android conserve EID/GID, version, VIN et adresse logique de la passerelle choisie (y compris découverte VIN automatique) ; vérification à la nouvelle découverte avant ouverture TCP/TLS. Affichage EID/GID, invalidation à changement de contexte, tests de substitution. Ce contrôle corrèle les annonces UDP, ne les authentifie pas.
- `4ffc898` : Android distingue explicitement le parcours OBDonUDS de l'UDS générique. Lecture F802 (VIN réglementaire) et F810 (identification de protocole) sur le même ECU ; sélection de route ETHERNET/DOIP/OBD par le sélecteur commun uniquement avec VIN correspondant et F810=01 ; DID réglementaires F400–F8FF accessibles après contrôle, données brutes. Le parcours UDS F190 reste distinct.
- Parité console Windows et CLI Python Connectors : F802/F810, contrôle du VIN explicite et de la valeur de protocole, lecture DID réglementaire après identification. Pas d'inférence de disponibilité de tous les DIDs ni de décodage/scaling constructeur. Tests ciblés ajoutés. C6/DoIP restent actifs, C8 non commencé ; validation groupée demandée. Pas de fusion, déploiement, publication ou qualification physique.

## PR117 — authentification mutuelle TLS Android / KeyChain (24/11/2026)

- `1dcc903` : sélection de certificat client par le gestionnaire Android KeyChain, installation des identités PKCS#12 (.p12/.pfx) par l'interface système, alias + empreinte SHA-256 liés au compte sélectionné (état UI), VIN et IP de passerelle. Choisir la passerelle avant le certificat. Clé privée utilisée via KeyChain, ni export, ni stockage du mot de passe dans CamaroDiag. Relecture de l'identité à chaque opération ; validation de la période, usage TLS client et empreinte. Aucune sélection de remplacement automatique.
- Tous les parcours DoIP Android TCP/TLS (VIN, DID, DTC, détail, monitoring, sauvegarde, séquence confirmée) utilisent le même contexte TLS si certificat sélectionné. Vérification de confiance serveur et IP maintenue, TLS 1.2/1.3, mTLS doit présenter le certificat choisi avant activation du routage ; pas de repli automatique. Découverte/état/alimentation UDP ne présentent pas de certificat. Pour une AC privée, une chaîne reconnue par la politique de confiance Android/application est nécessaire ; aucun contournement ni ajout global de confiance.
- Sélection conservée pendant la session écran pour le compte/VIN/IP/TLS, pas persistée entre relances. Annulation de la sélection bloque l'envoi jusqu'à nouvelle sélection ou retrait explicite. Tests JVM de gestionnaire de clé et handshake loopback mTLS avec PKCS12 de test générés localement par keytool ; vérification du refus d'un autre VIN/IP/TCP, d'une mauvaise AC et d'un serveur n'ayant pas demandé le certificat. Validation complète Android/KeyChain reste à confirmer sur appareil. C6/DoIP actifs ; C8 non commencé.

## PR117 — client réseau Connectors, sauvegardes et sessions DoIP multiplateformes (24/11/2026)

- `6994f23` : client Python réseau ISO 13400 du sous-projet Connectors (hors firmware USB), identification/état/alimentation UDP, routage TCP/TLS, AliveCheck, ACK/NACK, UDS VIN/DID/DTC/19-01/19-04/19-06, monitoring sur même socket et traces PDU. `8abe505` : double lecture de zone mémoire avec profil VIN/adresses/identité, contrôle de données, ZIP compatible Android/Windows, publication exclusive après vérification, aucun écrasement.
- `85b9035` : séquences de 1 à 16 commandes UDS, séparateur point-virgule, total 4091 octets, même socket Android/Windows, consentement sur séquence et cible, arrêt à la première erreur, réponses et historique conservés. `17ba6af` : découverte VIN unique sur réseau IPv4 hôte, revalidation EID/GID, certificats clients TLS, CLI Connectors séquence avec deux confirmations interactives, conservation de résultats partiels Android, dialogues défilants.
- Complément CLI Windows : `--doip-exchange --sequence ... --expected-vin ...`, TLS par défaut pour ce mode, options P2/P2* et routage/certificat, revalidation VIN sur même session, pas de reprise automatique, aide FR/EN. Les séquences sont explicitement fournies, pas un workflow constructeur automatique ni une promesse de flash. Aucun firmware de carte modifié.
- Tests logiciels Python loopback et faux ECU, vérification archive, parsing de séquence et consentement ; tests C#/Kotlin écrits. Aucun build local (pas de copie réseau ni SDK .NET dans l'environnement) ; CI push demandée au marqueur et résultat non confirmé. C6 et DoIP actifs : restent sélection globale par fonction/ECU/connecteur, intégration des services et profils applicables, validation logicielle complète. C8 non commencé. Aucune qualification sur véhicule, fusion, publication ou déploiement.

## PR117 — console DoIP Android et détails DTC Windows/Android (24/11/2026)

- `b3b2a42` : commande UDS hexadécimale unitaire dans l'espace calibration Android, double consentement existant OK puis Oui/Non, contexte véhicule et génération console, payload figé, VIN annoncé et F190 vérifiés avant émission, réponse corrélée par SID et échos applicables. Pas de réémission automatique. Historique UDS TX après écriture socket; pas de preuve de réception ou d'écriture persistée sur le calculateur.
- `103a959` : lectures détaillées DTC 19/04 (instantanés) et 19/06 (données étendues) Android et Windows, numéro DTC/record explicites, contrôle du DTC retourné, statut et données brutes préservées sans inventer de définition OEM. Interfaces et chaînes FR/EN raccordées, tests ciblés ajoutés.
- Limites : commande unitaire, pas de session de programmation OEM persistante ni de profil arbitraire ; vérification F190 requise pour les parcours actuels. Reste intégration Connectors/transport/profils et workflows DoIP selon capacités, sélection globale par fonction, validation logicielle. C6/DoIP actifs, C8 non commencé. Les tests de ce lot ne sont pas déclarés exécutés ; demande de CI groupée au prochain marqueur. Pas de merge, déploiement, publication ni qualification matérielle.

## PR117 — lots fonctionnels groupés, console DoIP et comptage DTC (24/11/2026)

- `6bda16f` : console Windows DoIP avec commande UDS hexadécimale explicite, cible VIN/IP/adresses/logical/TLS et octets figés, double consentement OK puis Oui/Non, lecture F190 sur même session avant envoi, pas de réémission automatique en cas d'échec. Réponse et PDU réelles dans l'historique, FR/EN. Commande unitaire, pas de session OEM de programmation persistante; les ECU ne répondant pas à F190 ne disposent pas de ce parcours vérifié.
- `33709b5` : Android, masque de statut DTC configurable, 19/01 comptage natif et 19/02 liste filtrée, format et disponibilité affichés ; une liste filtrée ne remplace pas les DTC globaux. Complément Windows : comptage 19/01 sur même cible, ressources FR/EN et tests de réponse/validation VIN/commande.
- Développer en lots multi-fichiers cohérents plutôt que découper par fichier ou viser le nombre de commits. CI groupée demandée sur le marqueur de ce lot. Tests écrits mais résultats non confirmés ; le HEAD précédent e78fb8f ne retourne pas de runs via le connecteur. C6 et DoIP restent actifs, C8 non commencé. Pas de merge, déploiement ni release. Aucun profil OEM inventé.

## PR117 — journal DoIP TCP/TLS Windows et résolution automatique Android (24/11/2026)

- HEAD fonctionnel `72d8e0b8c211a62eb6c2b23d5c914e7cd0249d92`. Windows : raccordement des PDU DoIP réellement échangées (routage, alive checks, ACK/NACK, diagnostic) à la console et aux lectures VIN/DID/DTC, monitoring et sauvegardes mémoire (`5c9b1d2`, `fdea179`, `72d2071`, `ec0e2de`). Horodatage à l'observation, tampon interthreads borné à 16 Mio, vidage sur le thread WinForms, échec explicite si incomplet, export refusé pendant une opération. Pas de capture de paquets Ethernet/TLS chiffrés. Aucune duplication volontaire des requêtes UDS dans le journal GUI.
- Android : résolution du point de connexion par VIN lorsque l'IP est vide, vérification de la passerelle sélectionnée avant routage, contrôle de la passerelle du profil de sauvegarde et remplissage des adresses logiques depuis le profil importé (`271abb1`, `6825c7e`, `e5cb21e`). Les adresses logiques ne sont pas déduites du VIN, aucun profil constructeur n'est inventé. Le mode IP explicite reste disponible.
- Tests de simulation et ressources FR/EN ajoutés (`5b72dc6`, `2b81c46`, `72d8e0b`), non exécutés à ce stade. Le dernier marqueur 03029d6 n'a retourné aucun résultat de runs/statuts via le connecteur GitHub. Ne pas déclarer la compilation validée. Demande Debug groupée sur le prochain marqueur.
- C6 et ISO 13400 restent actifs. Sélection complète véhicule/ECU/connecteur/fonction et intégration de tous les transports restent à poursuivre, notamment SW-CAN brut TX et GMLAN ELM du ticket #110. C8 final non commencé. Une seule PR, aucun merge, déploiement, publication ni qualification physique.

## PR117 — découverte VIN Windows, contrôle identité ECU, cohérence Android (24/11/2026)

- HEAD fonctionnel `92ff94c5bb7737f11ab785ee1c1ac090e839debc`. Windows : découverte IPv4 VIN avec IP vide, sélection d'une passerelle unique (EID/GID compris), renseignement IP automatique, invalidation sur changement VIN/ECU/session, ressources FR/EN et journal TX/RX des octets de contrôle UDP (`ea81112`, `8d73938`, `d34362c`, `74537cb`). Découverte unicast manuelle conservée et filtrée par VIN lorsqu'il est renseigné.
- Lectures Windows DID/DTC et monitoring vérifient F190 sur la même session routée avant l'opération et le monitoring revérifie le VIN à la fin (`3dc09f3`). Android distingue aussi les EID/GID lors de la découverte VIN (`5755d11`). Pas d'attribution inventée d'adresses ECU, ni programmation DoIP qualifiée. La trace Windows des contrôles TCP/TLS reste à raccorder intégralement ; pas de capture réseau exhaustive.
- Autotests loopback UDP Windows/Android, F190 positif/discordant et ressources FR/EN écrits (`3abbec6`, `f87b33e`, `edf38f8`, `92ff94c`). Résultats de la CI précédente au SHA deb94e6 non accessibles via consultation des runs et statuts ; ne pas déclarer cette tranche compilée ou testée. Validation groupée sur le prochain marqueur.
- C6 + DoIP toujours actifs, C8 non commencé. Suite : intégration par fonction et sélection complète, journal TCP/TLS Windows, SW-CAN brut TX et GMLAN ELM dans la suite du périmètre #110. Une seule PR, aucun merge/Release/déploiement, qualification physique sur Release #48 seulement.

## PR117 — journal DoIP complet des contrôles et découverte VIN Android (24/11/2026)

- HEAD fonctionnel de cette tranche : `a7b3d408f79bbb6a11fc9f4f77abbf7a90814e7f`. Transport `266fdb6` et raccordement console `4100916` : journal commun TX/RX/CSV des contrôles UDP, activation de routage TCP/TLS, alive checks et ACK/NACK, en complément des UDS PDUs déjà raccordées. Les événements de contrôle contiennent les octets de PDU observés et le transport, pas des identifiants CAN artificiels. Pas de capture réseau exhaustive (paquets étrangers, invalides/tronqués ou chiffrement TLS).
- Découverte VIN IPv4 broadcast (ISO 13400 type 0003), adresse sélectionnée seulement si une seule passerelle annonce le VIN demandé, refus des ambiguïtés, remplissage Android et FR/EN (`c104a2b`, `2c4c9f6`, `13a144d`, `ec1b270`, `36c820f`). Adresse logique ECU et profil restent à établir, aucune attribution DoIP inventée pour LFX 2012. Annulation de la passerelle distincte de l'annulation monitoring/sauvegarde (`192e07b`).
- Tests loopback UDP écrits (statut, alimentation, NACK, octets, découverte VIN/ambiguïté) `2c67d20`, `a7b3d40` ; pas de résultat de compilation/tests sur ce HEAD à ce stade. Reste intégration complète par fonction, choix véhicule/ECU/protocole, SW-CAN brut TX, GMLAN ELM et autres standards #110. C6 + DoIP actifs, C8 non lancé. Aucune qualification matérielle avant Release #48, aucun merge/Release/déploiement autorisé.

## PR117 — DoIP vérification, monitoring, SW-CAN et Connectors (24/11/2026)

- Dernière CI complète réussie #45437800068 au SHA 00b2edf3efab9e0005774919800afd1322b7187c : 12 jobs techniques, revue sautée pour PR draft.
- Nouveaux raccordements : vérification ZIP DoIP Android 09f0cf1 ; monitoring Android en direct, TX/RX horodatés et export CSV VIN/ECU/DID 5333419 ; SW-CAN brut 61/62 capture silencieuse et détection STN c0eeff5 ; identification/état/alimentation passerelle Android UDP 9389efb ; vérificateur ZIP DoIP hôte Connectors 8afb0f8. Android limite de zone 1 Mio ; Windows/hôte 16 Mio. La trace DoIP Android demeure une fenêtre de 128 entrées ; l'archive globale console doit encore intégrer l'intégralité de ce trafic. SW-CAN brut TX non intégré ; UDS SW-CAN via STN déjà distinct.
- Annulation utilisateur préserve le résultat partiel affiché et interdit export de mesures incomplètes ; changement véhicule/compte/connecteur invalide le contexte.
- C6 + DoIP actifs. LFX 2012 ne doit pas recevoir de profil DoIP ou DID FlexFuel inventé ; qualification OEM/physique Release #48 uniquement. Reste : intégration intégrale console, sélection véhicule/calculateur/fonction, GMLAN ELM, autres capacités et protocoles de #110. Ne pas ouvrir C8 ni autre PR/branche. Checkpoint groupé intermédiaire, pas de fusion/Release/déploiement.

## PR117 — DoIP Android/Windows, sauvegardes et sélection de profils (24/11/2026)

- Dernière CI Debug complète réussie : #45431900505, SHA c6e634970337be47e63d9c2d0c27f6c5d8b459b0 (12 jobs techniques). Ne valide pas les changements ci-dessous.
- Depuis : sauvegarde mémoire DoIP Windows profil logique/VIN/identité, acquisition double et vérification ZIP, interface et CLI FR/EN (15203e3, b224cdf, e58a8ab, df0c557, 69d4cdf, 643430b). Android : sélection UDS/OBDb par capacités 3291f5a, correction DTC UDS db2e940, transport direct DoIP 1f2b709, interface VIN/DID/DTC et annulation 1626d32, monitoring 30 mesures ebaa4f4, console CAN filtrée 58314f0, sauvegarde DoIP 1 Mio avec profil JSON, deux lectures et export vérifié 9a4b53f/84be7d7. Dernier HEAD fonctionnel 84be7d7ed407c785f96631d08cdf895e9b1e9fef.
- Limites : Android DoIP unicast TCP/TLS, pas de certificat client OEM ni programmation ; mémoire limitée à 1 Mio/8192 blocs par passe/600 s, pas de carte ECU inventée, ZIP compatible format Windows mais compatibilité à tester. Trace Android sauvegarde limitée aux 128 dernières entrées. Pas de preuve physique, aucune qualification constructeur ; C6 et DoIP restent actifs, refonte globale véhicule/calculateur/fonction incomplète.
- Checkpoint groupé demandé sur le SHA du marqueur ci-dessous. Corriger les échecs avant progression. C8 final non commencé, une PR active, aucun merge/Release/déploiement Firebase sans autorisation. Priorité propriétaire : intégration fonctionnelle avant multiplication des tests.

## PR117 — intégrations fonctionnelles prioritaires, capacités et contexte (24/11/2026)

- Dernier checkpoint vert connu : #45423976707 sur 6f3545b8 ; **ne valide pas les commits ultérieurs**. Nouvelle CI groupée demandée à la révision exacte de ce lot.
- Gestion comptes Android/Firebase (#118) : liste paginée, droits modifiables, suppression confirmée (propriétaire, compte courant et administrateurs protégés côté serveur) c7f1cab, 9a07cca, 6595958. Aucun déploiement Firebase. Conserver historique licences ; déploiement séparé explicitement autorisé.
- C6 intégration : sélecteur commun ae8bb11, e30ca4b. ELM ISO-TP lectures 19/22 et réassemblage normal 11/29-bit 250/500 kbit/s, raccordements DID/DTC/OBDb caf5474. Réponses multiligne et liaison epoch f767011 ; invalidation véhicule/compte/connexion 26a1bd5. Console RAW CAN capture/TX 250/500 et consentement lié au débit 2a65975. Inventaire ATTP1..A, STDI et séparation configuration acceptée / réponse physique 08ce831, cd14aa0. Ne pas assimiler l'inventaire à une implémentation J1850/K-Line/J1939. ELM lecture seulement ; requêtes multitrames TX, NRC pending persistant, SW-CAN ELM et CAN-FD non disponibles via ce transport. La sélection véhicule/ECU/service complète demeure à raccorder à toutes les fonctions.
- DoIP actif : DID Windows 4805f75, FR/EN 25e96bd/b037cbd ; monitoring même socket 70d99a9, intervalle 250–60000 ms, 1–3600 échantillons et annulation. Tests ciblés ELM et DoIP c0ea895. Restent sauvegarde DoIP avec vrai profil logique/VIN (ne pas réutiliser artificiellement des IDs CAN), services compatibles FlexFuel, raccordement Android/Connectors et autres opérations #110. Ne pas inventer de profil ECU ni de qualification matérielle.
- Priorité utilisateur : intégrer les fonctions des protocoles et des chantiers ; tests proportionnés, checkpoint regroupé. C6 et DoIP actifs, C8 final non commencé. Une seule PR/branche ; aucune fusion ni Release sans accord. Après checkpoint, traiter ses échecs avant nouveau chantier.

## PR117 — nettoyage interface et checkpoint intermédiaire (24/11/2026)

- Console Windows `4bf89e5`, règle permanente `01024b3`, autres écrans Windows/Android `284ef69`, seconde passe `8ad4445`. Les anciens appels d'affichage sont commentés, ressources préservées ; conserver les états, erreurs, avertissements et limites utiles. Connectors : panneau expérimental et confirmations d'isolement conservés pour sécurité ; pas de GUI indépendante identifiée dans l'inventaire de sources.
- Inventaire et revue des écrans principaux Windows/Android réalisés ; pas de recette visuelle exhaustive ni de test physique. Déclencher checkpoint Debug groupé au HEAD exact, corriger les échecs avant clôture. C6/DoIP restent actifs ; DID générique `d303cbd`, ressources `3e7305c` / `38c9868`, raccordement graphique DID restant. C8 non commencé.

## Continuation immédiate après fusion PR95 — 24/11/2026

PR95 fermée et fusionnée dans main au SHA `02c26ffcc79eb25d0b04735020e9ed7985590fd4`. CI Debug #45410206158 et revue #45414433916 réussies sur bf850b3. La branche existante est synchronisée avec main et réutilisée faute d'action de suppression de branche accessible ; une seule PR active. Reprendre C6/DoIP immédiatement : raccordement GUI de la lecture DTC 19/02, tests et FR/EN, puis toutes les intégrations restantes selon le triplet connecteur + ECU + opération. Les reliquats C1/C2/C4, #63, #110 et C8 final restent dus. Aucune qualification physique revendiquée. Les références historiques à PR95 ne désignent plus la PR active.

---

## Décision propriétaire — scission PR95 et continuité immédiate (24/11/2026)

Le propriétaire autorise la scission, la validation puis la fusion de PR95 et la création immédiate de sa PR de continuation. Cette autorisation ne dispense pas du checkpoint Debug complet sur le HEAD exact ni du contrôle de fusionnabilité. Ne pas fusionner en cas d'échec, ne pas publier de Release intermédiaire volontairement. Conserver tous les commits et les issues ouvertes.

### Périmètre transféré, sans perte d'exigences
- C1 console CAN/OBD, C2 sauvegardes ECU (#63), C4 FlexFuel lecture seule : conserver les acquis et transférer toute exigence non satisfaite des issues et de l'audit PR95.
- C6 et DoIP restent le chantier et le protocole actifs. Dernier code au SHA a7ffed89063fafba41bd29ff2e5e245213562733 : lecture DTC UDS 19/02 via passerelle DoIP observée ; raccordement GUI, tests loopback et présentation FR/EN non terminés.
- #110 : toutes les couches et services ISO/SAE encore incomplets, intégration Android/Windows/Connectors par triplet connecteur + ECU + opération, distinction CAN brut/diagnostic, preuves RX/TX, revalidation contexte et erreurs.
- C8 demeure exclusivement la validation finale du périmètre global ; la validation de PR95 est intermédiaire. #106 audit, #108 chantiers ultérieurs et #48 recette Release restent dus, sans suppression d'engagement.
- Après succès des jobs sur le HEAD de clôture, vérifier le contrôle review, fusionner sans perdre les commits, puis supprimer l'ancienne branche si possible et ouvrir immédiatement une unique PR Draft de continuation depuis main. Si la suppression automatique dépend d'une Release, réutiliser la branche existante une fois synchronisée avec main plutôt que créer une troisième branche. Reporter le numéro réel de la nouvelle PR dans les consignes et le suivi.
- Aucun statut terminé pour un travail non achevé, aucun test matériel revendiqué, aucune fermeture des issues de reliquat.

---

## Reprise C6/DoIP — annulation et changement de contexte (24/11/2026)

- `fcfbc672544a12ad5c1ca4ee577534bcd636b9c9` : réutilisation de ReadDid F190 et contrôle d'annulation après callback RX et avant publication du VIN corrélé.
- `acea1693eee0287ab0f3111767348db714f75c57` : test loopback d'annulation pendant callback RX, écrit mais non exécuté.
- `b3c3819085a91a488afbd3df89f4ea3fb7f5e6f1` : invalidation de la découverte et annulation lors du changement d'adresse logique testeur/ECU, TLS ou certificat client. Nouvelle découverte requise. Aucun nouveau chemin d'écriture.
- C6/DoIP restent actifs ; intégration transversale incomplète, C8 non commencé. Aucun résultat CI PR visible au HEAD initial e3766b0 ; ne pas assimiler cette absence à un résultat de CI push. Aucun merge ou Release.

---

## Reprise C6/DoIP — lecture VIN ECU UDS Windows (24/11/2026)

- `7201e38` : contrôle facultatif de l'adresse logique annoncée par la passerelle lors du routage TCP/TLS. `47ddb6a` : service UDS F190 lecture seule, VIN ASCII 17 caractères valides, concordance avec le VIN UDP disponible, adresses explicites, copie indépendante TX/RX. `613bac4`, `6ba26de`, `d3b25a5` : ressources EN/FR et raccordement console Windows, TLS par défaut, certificat client facultatif, annulation et invalidation après erreur. `49a84bb` : historique TX demandé/RX corrélé distinct.
- `7239385`, `c6155fd` : tests loopback du service VIN et refus de routage vers une passerelle logique différente avant toute émission UDS ; 17 assertions supplémentaires écrites, non exécutées. Le checkpoint précédent `d5842eb` n'est pas observable avec la vue GitHub limitée aux événements PR. Ne pas dupliquer sans contrôle ; aucune compilation locale disponible (pas de dotnet, accès git réseau indisponible).
- Intégration limitée à lecture VIN, pas à une authentification, ni à l'écriture, ni à un sélecteur global. C6 et DoIP restent actifs ; C8 non commencé. Aucun test physique, merge, Release ou nouvelle branche.

---

## Reprise C6/DoIP — état passerelle dans la console (24/11/2026)

- `859401d`, `ad8c010`, `52dc2fc` : présentation commune FR/EN des réponses EntityStatus et PowerMode. `981bead` : raccordement graphique aux requêtes UDP réelles, version reprise de l'identification observée pour l'adresse exacte, invalidation au changement de contexte, annulation ou échec. `7435f65` : même décodage pour CLI. `d21ca1f` : 22 assertions supplémentaires dans les autotests existants (taille présente/absente, trois modes, type incorrect, ressources FR/EN).
- Aucun résultat de compilation ou de test nouveau constaté. C6 et DoIP restent actifs, C8 non démarré. État passerelle informatif, aucune autorisation ECU, aucun nouveau chemin d'écriture. Sélection transversale et intégration aux autres fonctions restent incomplètes.
- Un checkpoint groupé de la tranche console et des correctifs précédents est demandé après ce lot ; ne pas assimiler le déclenchement à une réussite. Aucun merge, Release ou essai matériel.

---

## Reprise C6/DoIP — intégration console Windows (24/11/2026)

- `15ad57b`, `8720d40`, `337cb86` : présentation commune de l'identité de passerelle et ressources FR/EN. `a62a69b` : découverte UDP unicast DoIP depuis la console graphique, avec adresse explicite, timeout, annulation et historique. `b181f75` : annulation à la fermeture et protection UI disposée. `ba9ad23` : CLI réutilise la présentation. `3c04f3f` et `e9a3c70` : vingt assertions de présentation et ressources enregistrées dans la suite d'autotests Windows.
- Intégration limitée à l'identification UDP de passerelle, pas à l'authentification ECU, à la console UDS, au diagnostic live ni aux écritures. Pas de faux support, ni d'assimilation au CAN brut. Sélection automatique par fonction et autres parcours encore à réaliser.
- Tests non exécutés à ce stade. C6/DoIP actifs, C8 strictement final, aucun merge/Release/essai physique. Demander un checkpoint groupé de cette tranche et des correctifs UDP/TCP précédents ; ne pas confondre le SHA de la demande avec un résultat.

---

## Reprise DoIP/C6 — correctifs supplémentaires du 24/11/2026

- `54e0486317c5290d19fa5331ea56775a4c68c40a` : les quatre collectes UDP propagent l'annulation externe avant de publier les résultats.
- `4007d981f5a574a406f7611b26b73b5d307584b6` : copie des octets OEM d'activation avant connexion et annulation préalable ; test TCP `383759a675fa68fb7f514b96309ee0e1f692326b`.
- `e8cd617ab6a2ef3b8596d55e8ba0e92d93fcd151` : EID figé avant émission, corrélation sur ce même EID pour unicast, broadcast et multicast ; deux assertions loopback `d678b4bb1e1e0cca49ec313ff4d4166746344e60`.
- Tests ajoutés, non exécutés. Aucun nouveau protocole, aucun C8, aucune qualification physique ni modification du consentement. Intégration par fonction toujours à réaliser, C6 et DoIP restent actifs. Le connecteur GitHub ne liste que les runs déclenchés par PR, pas les runs push du checkpoint ; ne pas confondre absence de résultat et absence de CI.

---

## Reprise DoIP/C6 — 24/11/2026

- `9fb924bfde58073e8938ac48a86369752a50b5f1` : validation du socket UDP déjà lié, durée et port source bornés, annulation préalable explicite.
- `6dc73472c3cfd0f28994f05c4bd6afa93b6f44c3` : six contrôles de régression ajoutés ; **non exécutés**. Aucun changement de capacité matérielle ni de consentement.
- Les consultations du checkpoint `266279ef` et de l'ancien HEAD `1b4864f7` ne renvoient aucun run via la vue limitée aux événements PR ; cela ne prouve pas l'absence de runs push. Ne pas dupliquer une campagne sans vérification. DoIP et C6 restent actifs. Sélection automatique par connecteur + ECU + opération et intégration applicative de tous les protocoles toujours à réaliser avant C8.

---

## Décision propriétaire — sélection par fonction (prioritaire)

- Résoudre automatiquement la pile de communication par **connecteur + ECU + fonction/opération** ; le même couple peut utiliser CAN brut en console et ISO-TP/UDS ou SAE J1979 en diagnostic selon capacités réelles. Distinguer transport, segmentation et service. Ne pas imposer un protocole unique à tout le couple.
- Revalider à chaque changement de contexte, afficher la pile réellement utilisée, conserver les sessions cohérentes et le double consentement lié à l'opération. Aucun repli automatique après émission mutante incertaine. Tester plusieurs fonctions sur un même couple, incompatibilités et changement de contexte. Cette décision précise et prévaut sur la règle précédente à deux critères. C6 et DoIP actifs ; C8 strictement final. Implémentation et tests non réalisés par ce commit documentaire.

---

## Décision propriétaire — sélection automatique des protocoles

- Le protocole est automatiquement sélectionné à partir du **couple connecteur effectivement utilisé + ECU cible**, en fonction des capacités négociées du connecteur/pilote, du profil ECU et de réponses de découverte non mutantes. Pas de sélecteur manuel obligatoire pour le parcours normal, pas de choix fondé sur le seul véhicule ou le seul connecteur.
- Invalider la sélection au changement de connecteur, ECU ou session ; afficher le transport/service réellement utilisé ; signaler explicitement les incompatibilités et ambiguïtés sans inventer de capacité. La détection n'autorise aucune écriture : conserver le consentement et les contrôles techniques existants.
- Intégrer et tester cette sélection dans chaque fonction applicable avant clôture du protocole. DoIP et C6 restent actifs ; C8 exclusivement après tous les autres chantiers et protocoles intégrés et validés. Règle AGENTS.md : 0b1990c1. Exigence enregistrée, implémentation et tests à réaliser.

---

## Décision propriétaire prioritaire — intégration des protocoles et C8 final (24/11/2026)

- C8 est strictement le dernier chantier, après C1/C2/C4/C6 ET la clôture logicielle de tous les protocoles du périmètre PR95, y compris leur intégration aux fonctions applicables Android, Windows GUI/CLI, Connectors, console, diagnostic, sauvegardes, calibration/programmation et récupération selon les capacités réelles. Les tests d'intégration font partie de chaque protocole, pas d'un reliquat à reporter à C8.
- Un seul chat, un chantier et un protocole actifs au maximum. Matrice de couverture par fonction/protocole/transport, parcours de bout en bout positifs et négatifs, consentement OK puis Oui/Non, sauvegardes et contrôles d'intégrité conservés. Cas non applicables justifiés, aucune capacité matérielle fictive.
- Checkpoint C6/DoIP demandé au SHA `266279ef79327541519ffcaec2789102d9a3a479` : aucun run retourné par la consultation actuelle ; résultat non établi, ne pas dupliquer le déclenchement ni passer à SAE J1979/C8 prématurément. Règle durable AGENTS.md commit `2b6db9ae`. Aucun essai physique avant Release #48, aucune fusion sans accord.

---

## Reprise unifiée — 24/11/2026, C6 + correction DoIP

- Décision propriétaire : ce chat unique pilote désormais les chantiers et protocoles. Les réservations historiques de fichiers à un autre chat sont obsolètes. Un chantier et un protocole actifs au maximum, validation avant passage au suivant. C6 actif ; DoIP rouvert pour corriger la régression Windows avant reprise SAE J1979.
- Run #45365181139, SHA c8660bdde1978fa5794c09d49b207c6bca104a82 : 11 jobs réussis, Windows échoué, review ignorée (draft). Logs Windows : build Debug 0 erreur/avertissement, SocketException 10013 au bind UDP passif.
- Correctifs 306094ae et b273b18c : réception passive commune sur socket UDP déjà lié ; autotest utilise un vrai port UDP éphémère attribué par OS au lieu d'un port réservé en TCP. Filtrage des sources conservé ; port production 13400 inchangé. Tests à exécuter au checkpoint groupé ; aucune réussite revendiquée sur ces nouveaux commits.
- AGENTS.md actualisé (abfd1656). Aucun essai physique avant Release #48, aucun merge/Release sans consentement. C8 final reste en attente de clôture C6.

---

## Reprise C6 — 24/11/2026, appairage et CI

- C4 validé logiciel : run #45363634459 SUCCESS, SHA c508902f43fa397554fcb8618fa605ab41ae4880, 12 jobs techniques réussis.
- C6 actif : commits 5e30f6bd, bf10d7a1 (code d'appairage TLS refusant les caractères de contrôle avant trim), d557f8ec et 99ab3761 (tests). Aucun fichier protocole modifié.
- Checkpoint C6 #45365181139 au SHA c8660bdde1978fa5794c09d49b207c6bca104a82 : Windows compile Debug avec zéro erreur et avertissement puis self-test DoIP FAIL SocketException 10013 sur Socket.Bind dans DoIpVehicleDiscovery.ListenAsync ligne 218, test DoIpUdpDiscoverySelfTests ligne 248. Session protocole propriétaire avertie via issue #110 commentaire 7127450558 ; ne pas modifier ces fichiers depuis C6. **Android SUCCESS** : `testDebugUnitTest lintDebug app:assembleDebug --warning-mode=fail`, BUILD SUCCESSFUL en 4m19 (tests communication/app exécutés). Natif et tous jobs Connectors SUCCESS ; **Windows FAILURE DoIP UDP seulement**, compilation 0 avertissement/erreur. Run complet FAILURE, aucune validation globale C6 ; attendre un correctif protocole puis revalider groupé.
- Pas d'essai matériel pendant PR95. Consentement OK puis Oui/Non et vérification physique pré-écriture impératifs. C8 qualité finale uniquement après clôture C6 ; aucun merge/Release sans autorisation.

---

## Reprise coordonnée — 24/11/2026, C4 export CSV (session de 10 h 14)

- **Chantier unique C4 (#52), protocole SAE J1979 classique réservé à l'autre session (#110)**. Relecture de `AGENTS.md`, de cette reprise, du suivi PR95 et de l'issue sauvegardes #63 ; aucune intervention sur ISO/SAE, aucune branche/PR nouvelle.
- `4f9b98b44a58ac10f7eada178f3ab886ec08a735` : `Lfx2012FuelHistoryCsv.export` fige la liste et les listes internes des lectures avant contrôle et écriture. Empêche l'utilisateur d'exporter une collection validée puis modifiée pendant le `Writer` CSV.
- `25b9feb7961e92a869c5cf48c413a78ac5ae6f3c` : régression avec `StringWriter` modifiant liste et octets éthanol après l'en-tête. Les tests supplémentaires `3be145c5` couvrent valeurs changées à horodatage identique et session mixte.
- Checkpoint **C4 regroupé, NON C8 final**, demandé via `c508902f43fa397554fcb8618fa605ab41ae4880` : [GitHub Actions #45363634459](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45363634459). Au dernier contrôle : `verify-revision`, Windows Debug (1 848 autotests hardware-free PASS), noyau natif et **tous** les jobs Connectors (ESP32, STM32, USB, parser, découverte Windows, Python 3.11–3.13) SUCCESS ; revue SKIPPED car PR draft ; Android `unit-tests` **SUCCESS**, `testDebugUnitTest lintDebug app:assembleDebug --warning-mode=fail` **BUILD SUCCESSFUL** (5m36). Campagne **SUCCESS, 12 jobs techniques réussis** au SHA exact `c508902f43fa397554fcb8618fa605ab41ae4880` ; review-gate SKIPPED car PR draft. **C4 clos côté logiciel dans son périmètre lecture seule**, sans qualification matérielle. Le commit de reprise `5df5a104` est postérieur au SHA testé et ne modifie pas le code exécuté. **C6 devient le chantier suivant autorisé**, puis C8 qualité finale.
- Aucun test physique en PR95 ; aucune qualification capteur FlexFuel, activation E85, sauvegarde/restauration OEM complète ; recette sur Release propriétaire #48 uniquement. Pas de merge, de Release ni de fermeture de PR sans accord.

---

## Point de reprise coordonnée — 24/11/2026 (C4 uniquement, pas de bascule de chantier)

- PR #95 toujours en draft, branche unique `chore/unified-ci`. Les instructions AGENTS.md, la priorité C1 → C2 → C4 → C6 → C8, l'issue #110 et #63 ont été relues.
- C1 et C2 : clôtures logicielles et campagnes antérieures consignées ci-dessous ; C2 gate #45351021895 : 2 jobs success. Ne pas convertir cette preuve en qualification véhicule.
- **C4 actif** : commit `3be145c5b4c3a177fb7e16c5b19dbb8630f7f66e` ajoute deux tests de non-régression de `Lfx2012FuelHistoryExportPolicy` : export rejeté si un échantillon conserve le même horodatage mais change sa valeur éthanol, et rejet d'un historique mixant deux sessions pourtant identique à son instantané. Aucun moteur protocoles ISO/SAE touché ; l'autre session garde SAE J1979 (#110).
- **Validation du nouveau commit** : tests ajoutés mais **non exécutés à ce stade**. Attendre la fin du développement C4 avant la campagne ciblée groupée, conformément à AGENTS.md. Ne pas déclarer ce HEAD vert sur la base d'une campagne antérieure. Contrôler également les jobs du HEAD final avant C6.
- Les jobs de la campagne DoIP #45334468537 sont success (review skipped car draft) au SHA historique documenté dans #110, **pas** sur le commit C4 ci-dessus. Consentement OK puis Oui/Non, contrôle octets/blocs et préservation des originaux restent non négociables pour toute voie mutante. Aucun merge/Release ni essai physique pendant PR #95.

---

# Reprise PR #95 — 24 novembre 2026, C4 et SAE J1979 classique

- C1 console clôturé côté logiciel (#59, campagne #45332946454).
- C2 : le périmètre logiciel de PR95 est terminé sur `cb5241a35635d80f0b9803e615ad77b4868d6ff6`. Les deux jobs de la [campagne C2 dédiée](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45351021895) ont réussi : Android communication/app et Windows Debug/autotests. Les correctifs `aba34286`, `ef009f03` et `5d1e1186` protègent les octets d’origine et leur couverture, le canal J2534, le firmware observé et le profil de lecture à l’export. Le rapport reste partiel pour une plage isolée. La couverture de toute la mémoire constructeur et la restauration physique relèvent des essais Release #48 et du suivi #63.
- Chantier actif suivant : C4 (#52), relevés éthanol/corrections carburant en lecture sur LFX 2012. C6 puis C8 qualité finale suivent dans cet ordre.
- DoIP : acceptation logicielle du correctif VIN ASCII `574d6de5` confirmée au SHA `5b9f8c00c3cdff01d77d70db92107ab9f9eacb7c` par la [campagne Debug](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45350268159). Le protocole actif devient SAE J1979 classique (#110). `60c1b123` décode le nom de calculateur Mode 09 sur CAN. Le Mode 02 PID 02 identifie le code ayant déclenché une image figée et signale aussi l’absence d’image.

# Reprise C6/Connectors hors protocoles — 24 novembre 2026

- **Décision propriétaire définitive** : PR #95 reste en draft sur `chore/unified-ci`, **aucun test réel sur voiture ou ECU pendant cette PR**. Seule la **Release après fermeture de PR** sera testée physiquement par le propriétaire via le **Lot 8, issue #48**. Une CI verte prouve le logiciel, pas la compatibilité physique ; ne plus présenter les essais véhicule comme un bloqueur de fusion. Règles reprises dans `AGENTS.md`, `docs/VALIDATION_LOGICIELLE.md`, `docs/AUDIT_PR95_C1_C2_C4_C6_C8.md` et issue #48. Toujours aucun merge, Release, branche ou PR nouvelle sans autorisation.
- **Périmètre séparé** : autre chat responsable exclusivement des piles **ISO/SAE**. Dans cette tranche, travail **C6, C1, USB/BLE/Wi-Fi/J2534 et clients Connectors**. C2 sauvegardes et C4 éthanol lecture seule ne deviennent pas « qualifiés matériellement ».
- **C6 Android Wi-Fi** : sockets remplacés/annulés isolés par identité de session ; anciennes connexions et lectures/écritures tardives ne peuvent fermer ou contaminer la nouvelle. Échecs E/S marqués sous verrou du socket courant, input invalide ou création de socket en échec laisse l'adaptateur actif ; faux sockets et tests concurrents (`dc903ee`, `12f9792`, `9dd4306`, `3af8db3`).
- **BLE / Bluetooth** : notifications bornées (128 paquets / 514 octets maximum), copie défensive, arrêt de session si file saturée, fermeture GATT avant callbacks et connexions GATT sérialisées ; publication Classic SPP/BLE liée à la génération de l'adaptateur (`6e58137`, `c783228`, `b2d9251`, `1c7709e`, `80c2074`).
- **USB Android** : `ObdConnectionSlot` atomique empêche publication/fermeture d'une session obsolète, tests de concurrence (8 ouvreurs) ; l'état perte E/S appartient au **port original**. La librairie `UsbSerialPort.write` retourne **Unit**, pas le nombre d'octets : correctif `8321ae4` et garde de commande non vide. Ne prétendre ni compter des octets acceptés par le driver ni prouver leur livraison bus. Prévalidation deviceId/baud avant déconnexion (`d33632f`, `af5d8a2`, `64357c1`, `58d69ba`, `4cfc701`, `6060cf0`).
- **J2534** : rejet du TLS PIN/hôte privé/port/profil CAN incohérents **avant** déconnexion de l'adaptateur ; publication d'une session TLS uniquement si génération encore courante. Pour l'effacement DTC et la console UDS brute, callbacks de contexte obligatoires au TX. **C1 console CAN brute** : ancien chemin TX sans approbation supprimé, signature exige un `EcuWriteConsentFlow.Approval` issu des deux écrans et revalidation live au payload physique. Mode simulation périmé ne remplace pas une connexion réelle (`1a11b78`, `efc66a0`, `67cca1b`, `0c6a4f1`, `6d5a0b6`, `2ab1895`, `0320514`).
- **CLI/connecteurs sans ECU** : Windows `--list-ports` avant tout dispatch protocole, option mélangée rejetée ; Python `--list-ports` liste descripteurs en lignes JSON échappées sans ouvrir les ports. Découverte de firmware prototype reste **non authentifiée, sans RX/TX ECU activé** ; pont Linux x64/ARM64 GUI/.deb reste **issue future #115** (`aca416e`, `370bc27`, `5cedb4e`, `627ca85`, `21f2e6c`).
- **C8** : [run #45311771440](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45311771440) sur `0bf30352` **totalement vert** (Android, Windows, natif, Connectors) ; [run #45312756165](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45312756165) sur `31077a5e` teste la dernière série C1/C6/USB au SHA exact, **vérifier le verdict avant affirmation**. L'échec Windows DoIP précédent (CS1929, run #45310320249) a été corrigé dans le chantier protocoles et Windows a réussi dans le checkpoint #45311771440. Le diff PR demeure parfois `mergeable_state=dirty` face au commit protocole présent dans `main` ; ne pas toucher aux fichiers de conflit ISO/SAE ni merger sans accord.
- **Recette future** : cas détaillés C6-CON-01 à C6-CON-13 ajoutés à [issue #48](https://github.com/Hellorheaven/CamaroDiag/issues/48#issuecomment-7120165373) pour le classeur Excel de la Release. Ce ne sont **pas** des résultats de tests physiques.

---

# Hors protocoles — connecteurs, C2, C6 et C8 (23 novembre 2026, dernière tranche)

- **Branche/PR** : `chore/unified-ci`, PR #95 unique en draft. La couche ISO/SAE est traitée dans l'autre chat ; les changements ci-dessous portent sur les connexions et sauvegardes hors protocole.
- **Connecteur Android USB** : `CamaroDiagConnectorBinaryDiscovery` utilise une limite globale de 3 s depuis **avant l'écriture USB**, contrôles d'annulation après write, tests de port bloqué / session remplacée (`6560598`, `5dfed01`). Cela reste uniquement la découverte du firmware prototype, **sans RX/TX ECU authentifié**.
- **Pont Windows / connecteur COM** : refus d'une sélection COM absente ou dupliquée à l'instant de la tentative (pas une preuve d'identité de périphérique), tests simulés (`8abec52`, `504ca9d`).
- **C6 / pont Windows J2534** : la copie du code d'appairage TLS valide exactement le format Android actuel (token base64url 43 caractères + empreinte SHA-256 64 hex), rejette les retours à la ligne et valeurs malformées (`e646551`, `a0852e9`, `e855158`). Sans authentification physique du boîtier Connectors.
- **C2 / client Python Connectors** : écriture exclusive d'une image et d'un manifeste **hors ligne**, synchronisation de fichiers/dossier POSIX quand disponible, relecture indépendante, publication du manifeste en dernier, nettoyage après échec et test de défaut (`bab2225`, `13888dc`). Réduction mémoire par comparaison incrémentale en blocs de 1 Mio avec test image multi-Mio (`32202fd`, `cb4c321`). Vérification d'un fichier ≠ preuve de source ECU physique ou de récupération.
- **C8 / CI** : campagne complète demandée au SHA `9d9a723` (run #45277412678) **annulée**, remplacée par la campagne lancée par l'autre chat au SHA `8524168` (run [#45277509716](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45277509716)). A cette étape : Windows/natif/connecteurs y sont réussis, Android encore en cours. Les deux commits C2 `32202fd` et `cb4c321` sont postérieurs à ce checkpoint et nécessitent un contrôle à leur HEAD. N'annoncer aucun résultat final global sans vérification.
- **Non résolu / blocage** : PR #95 régulièrement marquée `mergeable_state=dirty` ; ne pas merger automatiquement, ne pas toucher aux sources ISO-TP concurrentes. C2/C6 restent **ouverts** sur sauvegarde/restauration réelle, pilotes firmware, vrai RX/TX, alimentation et banc ECU ; C4 lecture seule. Le pont Linux CLI/GUI/.deb est l'évolution future issue #115, **pas** une seconde PR active.

---

## ISO-TP CAN classique — tests end-to-end J2534 simulés (23/11/2026)

- Périmètre exclusif : ISO 15765-2 sur CAN classique uniquement. Ne pas poursuivre avec un nouveau protocole tant que la qualification VCI/ECU du CAN classique manque. PR #95 unique (Draft), issue #110 ouverte, aucun merge/Release.
- Nouveaux autotests sans matériel `5b910cf8` : chemin complet ISO-TP FF/FC/CF par `IsoTpJ2534RawCanLink` simulé sur 11 bits, fenêtres BS=1, filtrage des ID parasites, réponses FC et arrêt sur OVERFLOW. `c592e2a4` : CAN classique 29 bits, flag CAN_29BIT_ID et absence de FD_CAN_FORMAT/BRS à l'émission, réception SF.
- Corrections précédentes `07621a4e` et `a0e14673` : échos/statuts et réponses après annulation écartés, filtres CAN 29 bits corrects. L'adaptateur reste dépendant d'un vrai pilote SAE J2534 dont le fonctionnement physique n'a pas été prouvé.
- Checkpoint groupé **#45275140467 sur `69018081` : Windows/J2534 et Android réussis**. Il est antérieur aux nouveaux tests ; ne pas leur attribuer ce résultat. Vérifier le prochain checkpoint complet sur un SHA exact avant de conclure.
- **Non terminé** : horodatages de bus STmin, qualification 11/29 bits sur équipement autorisé, erreurs VCI/bus-off, évaluation en lecture et écriture ECU selon identité/sauvegardes et consentement. Procédure : `docs/QUALIFICATION_ISOTP_CAN_CLASSIQUE.md`. Aucune preuve ECU/flash/rollback et aucun protocole suivant engagé.

---

# ISO-TP CAN classique — correctifs J2534 et checkpoint Windows (23/11/2026)

- **Protocole exclusif actif** : ISO 15765-2 / ISO-TP CAN classique, sur PR #95 Draft et branche unique `chore/unified-ci`. Aucun passage au protocole suivant ni fusion/Release.
- **Corrections committées** : `07621a4` protège la réception RAW J2534 contre les échos/status, les ProtocolID non corrélés et les réponses arrivant après annulation ; tests d'interface hors matériel. `a0e1467` passe le TxFlags CAN_29BIT_ID (0x100) aux filtres J2534 à identifiant 29 bits, contrairement à 11 bits (0), avec régressions. La spécification SAE J2534-1 §7.3.14 confirme ce bit sur le masque ET le modèle du filtre.
- **Checkpoint groupé** : `743fdd3b7b01d2efd7c2e7ec33d836bf04c3698e`, [Actions #45276201139](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45276201139) : **Windows Debug PASS, 0 erreur, 0 avertissement, 1621 autotests J2534 software/hardware-free PASS** ; noyau natif et connecteurs terminés PASS. Consulter le run pour le dernier statut Android/global : ne pas inférer le verdict d'un job encore actif.
- **Blocages de clôture ISO-TP** : pilotes/VCI J2534 réels, capture indépendante CAN 11 et 29 bits avec STmin entre CF, pertes et bus-off sur banc isolé, relevés N_Bs/N_Cr et preuve sur ECU autorisé. Aucune habilitation de flash, restauration ou confirmation constructeur déduite de ces autotests. Critères et commande sans mutation dans `docs/QUALIFICATION_ISOTP_CAN_CLASSIQUE.md`. Couverture indicative historique code hôte 75 %, pas conformité normative. Issue #110.

---

# Résultat de la campagne C6 regroupée — 23/11/2026

- **HEAD de code testé :** `690180812c38e7f324df7715a9427132a5c5fb60`, [GitHub Actions #45275140467](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45275140467), **success** sur les 2 jobs.
- **Windows/J2534 :** Debug `-warnaserror`, garde C6 anti-verrou artificiel et autotests du pont **réussis**, **1 618 self-tests hardware-free** recensés dans le journal.
- **Android :** `:communication:testDebugUnitTest :diagnostic:testDebugUnitTest :app:testDebugUnitTest --warning-mode=fail` **réussi**. Les deux défauts révélés dans le run précédent sont corrigés : compteur de contexte C6 et libération du writer d'archive CAN après `flush` échoué C1.
- **Écriture et console :** double consentement OK puis Oui/Non, revalidation utilisateur/compte/adaptateur/véhicule juste avant émission DTC et CAN brute, y compris pont TLS J2534. Aucune restriction OEM artificielle.
- **Limites :** pas de preuve d'essai physique de trame CAN, d'écriture sur ECU réel, de sauvegarde/restauration intégralement qualifiée ni de programmation d'un boîtier prototype. C2/C6 restent ouverts côté matériel et récupération, C4 lecture seule, C8 global/merge encore ouvert. Ce checkpoint **n'est pas une qualification complète Release ni un merge**.
- Cette mise à jour documentaire ultérieure à `6901808` ne change aucun code exécuté dans la campagne. Garder la **PR #95** unique et la branche `chore/unified-ci`; l'autre chat traite les protocoles. Pont Linux : future issue #115.

---

# Correctifs C1/C6 après le premier checkpoint C6 du 23/11/2026

- Premier checkpoint [#45274227208](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45274227208), SHA `d2ac70f` : **Windows/J2534 success**, Android compilé mais `:communication:testDebugUnitTest` a échoué **2/574 tests**, sur `EcuWriteConsentFlowTest.operatorAuthorizationIsRecheckedWhenQueuedWriteActuallyStarts` et `CanConsoleRawArchiveWriterTest.failedFlushMakesArchivePermanentlyIncomplete`. **Aucun statut vert global** sur cette campagne.
- C6 test corrigé : le contrôle de contexte est appelé cinq fois, pas quatre (`ed26b75`).
- C1 archive CAN : après un `flush` déjà en erreur, `close()` ne retente plus ce `flush` mais libère toujours le writer, en conservant `hasFailed=true` et `isComplete=false` (`85d031d`), test renforcé (`ae5b9b6`).
- C6 console CAN brute : l'objet de consentement issu des deux écrans de l'UI est désormais passé jusqu'au ViewModel (`8b475e0`). Le ViewModel compare compte, véhicule, génération d'adaptateur et génération console ; la fonction de validation est exécutée par le transport ELM **immédiatement avant l'émission du payload CAN** et non à la simple mise en file (`78e5530`, `20365b5`). Les commandes de configuration du transceiver ne sont pas des preuves d'émission ECU.
- Règle : aucun protocole ISO/SAE modifié, aucune capacité ECU/VCI simulée. C6 **ouvert** pour qualification physique et récupération. Regrouper la prochaine campagne C6 au nouveau HEAD ; ne pas merger, publier de Release ni annoncer des tests passés avant résultats.

---

# 23/11/2026 — ISO-TP CAN CLASSIQUE : point de reprise de fin de tranche

- Chantier de protocole **exclusivement ISO 15765-2 ISO-TP CAN classique**. Aucun nouveau protocole démarré, aucune autre branche/PR, aucune fusion. PR #95 Draft `chore/unified-ci`, issue #110.
- Logiciel : FF/CF/FC, DLC/longueurs, N_Bs/N_Cr et limite globale, STmin entre CF successives et **repli 127 ms verrouillé pour le transfert entier si un FC annonce un STmin réservé**, prise en charge des blocages FC/WAIT/OVFLW.
- Frontière pilote J2534 couverte par simulation ; nouvel enregistrement facultatif `--trace-file <chemin-neuf.csv>` autour de `--isotp-exchange` : `TX_REQUEST/TX_QUEUED/RX` et timestamp **hôte uniquement**, fichier CreateNew (ne pas écraser), données ECU/VIN à garder privées. `TX_QUEUED` n'est PAS un acquittement ou un timestamp sur bus.
- **Preuve vérifiée : commit `bf7953fcb66b3397da05106d1bbdc6efc5fdba67`, Actions #45274333738 : Windows Debug succès, 0 erreur, 0 warning, 1618 autotests hardware-free exécutés et réussis.** Native ECU et la majorité des connecteurs réussis ; Android et ESP32 étaient encore en cours lors de cette vérification. Ne pas conclure CI globale verte sans contrôler le rapport final. Les changements ultérieurs éventuels sur la branche ne sont pas couverts par ce SHA.
- Le protocole reste **non terminé physiquement** : qualification réelle VCI J2534/ECU, CAN 11/29, timing de bus (STmin), réponse aux pertes/bus-off, preuves de lecture/écriture OEM avec sauvegardes physiques. Critères de tests dans `docs/QUALIFICATION_ISOTP_CAN_CLASSIQUE.md`. Valeur indicative historique de couverture globale ISO-TP CAN classique : 75 % ; pas une mesure normative.
- Les autres protocoles restent en attente. Ne pas modifier leurs moteurs pendant cette tranche ; respecter les fichiers de C6/C2/Android possédés par les autres sessions. **Ne pas merger / Release.**

# Session hors protocoles — reprise C6 / ponts / C2 / C4 (23/11/2026)

**PR unique** : #95 sur `chore/unified-ci`. L'autre chat reste responsable des standards/protocoles ISO/SAE. **C6 reste OUVERT**, en particulier les essais matériels, l'intégrité physique, la sauvegarde/restauration prouvées et la qualification OEM. N'ajouter ni signature/clé de programmation CamaroDiag, ni blocage universel de services d'écriture. Ne pas fusionner.

## C6 — suppression DTC et contexte actuel à l'instant TX
- Le consentement opérateur a toujours deux écrans (OK puis Oui/Non) ; ajout de `EcuWriteConsentFlow.requireCurrentForTransmit` (commit `51ac6fe`) et tests pour refus après changement de génération d'adaptateur, véhicule ou compte (`cca08b3`).
- L'effacement standard sur **ELM/USB/BLE/Wi-Fi** repasse désormais une fonction de vérification de contexte sous les mutex de commande, **juste avant émission physique** (`BluetoothObdManager.sendAtCommandInternal`, `c34bf9e`).
- Même vérification pour le **pont Windows J2534** avant l'appel réseau `clearStandardObdDtcs`, après acquisition du mutex transport (`d99e18b`) ; le ViewModel lie les deux voies à la session opérateur en cours (`fd18159`, `a78a145`).
- Ces vérifications protègent des confirmations devenues obsolètes lors de commandes en file d'attente ; elles n'attestent pas la programmation ECU, le bench ou un éventuel rollback.

## Réparations de compilation C2/C4
- Runs antérieurs #45272690164 et #45273390209 : Windows, natif, connecteurs réussis, mais compilation Android en échec sur `EcuRestorePortableBundleTest.kt:136` (ByteArray au lieu d'InputStream) et `CalibrationWorkspaceScreen.kt:400-401` (smart cast multi-module). Correctifs `bfd5dba` et `7144db3`.
- Les nouveaux commits de cette tranche **ne sont pas encore validés** par CI à la rédaction ; ne pas annoncer build vert sur le HEAD. Une campagne groupée est nécessaire à la fin du lot, sans exécution par commit.

## Linux
- Pont Linux natif x64/ARM64, GUI, CLI, aide hiérarchique avec exemples et paquets .deb : issue [#115](https://github.com/Hellorheaven/CamaroDiag/issues/115), **future PR après #95**, pas de deuxième branche.

---

# Tranche hors protocoles — connexions et C6, 23/11/2026 (soir)

- **PR #95** sur l'unique branche `chore/unified-ci`. **C6 reste actif**, sans aucun verrou logiciel artificiel d'écriture. Les vrais prérequis ECU/OEM, la sauvegarde physique, le contrôle des blocs et le double consentement restent obligatoires. Aucune programmation/restauration de véhicule démontrée.
- **USB Android** : `UsbPermissionReconnectPolicy` rattache maintenant la reprise à la famille USB explicitement choisie (ELM/OBDLink ordinaire, KKL isolé, CamaroDiagConnectors découverte dédiée) et refuse les collisions d'identifiant dans l'énumération ; tests unitaires ajoutés. Commits `8d06118`, `136856c`.
- **Bluetooth BLE** : l'OBDLink CX n'est plus refusé par son seul nom dans `MainViewModel`; le pilote BLE existant détermine les capacités réellement accessibles. Une annulation de tentative BLE est propagée tandis que son timeout local est signalé comme échec. Commits `394a43b`, `eef9066`, `930c56d`. Pas de qualification matérielle CX ni de service GM prétendu.
- **C4 / CI** : dans le run [#45270916895](https://github.com/Hellorheaven/CamaroDiag/actions/runs/45270916895), Windows/natif/connecteurs réussis mais Android a échoué à compiler `Lfx2012FuelHistoryCsv.kt` (7 appels `Writer.write(Char)` invalides). Correction Kotlin `Writer.write(','.code)` dans `1837bbe`. **Aucune CI après cette correction n'a été lancée par cette tranche ; ne pas annoncer que le HEAD passe.**
- Développement logiciel hors normes ISO/SAE seulement ; l'autre chat traite les protocoles. Ne pas toucher à ses fichiers. Pas de nouvelle branche/PR, merge, Release ou workflow déclenché à chaque commit ; tests groupés après achèvement du chantier. C1/C2/C4/C6/C8 restent soumis aux preuves manquantes de l'audit.

---

# 23/11/2026 — ISO-TP CAN classique : seule famille de protocole active

- PR #95, branche unique `chore/unified-ci`, issue #110. **Ne commencer aucun autre protocole avant de clôturer ISO-TP classique** ; correction transversale des tests C# ne constitue pas un nouveau chantier protocole.
- Travaux logiciels : FC/OVFLW sur FF >1 MiB, tests limites 7/8 et 4095/4096, FC avec adressage logique, N_Bs/N_Cr indépendants et bornés par le budget global, STmin réservé reçu traité à 127 ms sans publicité locale réservée. Commits d'implémentation : `2371a0c`, `3551e42`, `1aa147e`.
- **Checkpoint testé : `23bbbe6474f7f82d4c48598c24ab578bc3e5adb4`, run #45268234408. Windows Debug BUILD avec 0 erreur, 0 avertissement ; 1593 autotests logiciel/pont J2534 réussis, dont ISO-TP et deadlines ; natif et connecteurs réussis. Android encore en cours lors de l'enregistrement de cette note ; ne pas annoncer globalement « CI verte » avant résultat.**
- Ce n'est **pas un protocole terminé physiquement** : qualification J2534/ECU CAN classique, 11/29 bits, N_Bs/N_Cr/STmin sur vrais adaptateurs, erreurs bus-off, lecture/écriture et scénarios d'interruption, attestation de capacité VCI restent exigés. Aucun flash/rollback constructeur physiquement prouvé. Statut ouvert, progrès logiciel indicatif historique 75 %, aucun 100 % inventé.
- Issue #110 mise à jour par commentaire avec les résultats. Aucun merge/Release, aucune autre PR, aucun test automatique par commit.

## C2 / C4 — fin de tranche indépendante des protocoles (23/11/2026, soir)

- **C2, toujours incomplet physiquement :** `EcuRestoreCoveragePreview` produit un inventaire exact des plages d'adresses absentes ou non issues de deux lectures déclarées physiques et concordantes ; les captures hors carte sont distinguées. La création du dossier de restauration hors ligne réclame désormais la couverture de la **carte fournie** avant publication. Ceci ne démontre PAS que cette carte est la carte mémoire OEM exhaustive, que l'origine physique a été authentifiée ou que le calculateur est récupérable. Tests dédiés ajoutés.
- **C4, lecture uniquement :** `currentSnapshotPercent` distingue une mesure réellement reçue dans la dernière enquête d'une mesure historique ; en cas d'absence de réponse éthanol, l'écran affiche le statut « historique seulement » en FR/EN. Aucun E85 activé et aucun profil moteur supposé.
- **C6 reste ouvert et NON BLOQUANT ARTIFICIELLEMENT :** la couche CAN valide seulement le format des trames ; test de non-régression sur charges utiles constructeur sécurité/écriture. Le double consentement utilisateur et les vérifications physiques exactes restent requis.
- **C8 :** GitHub ne renvoyait aucune exécution de workflows pour la demande groupée de la précédente tranche au moment de la consultation. Ne pas conclure tests verts. Nouvelle demande après stabilisation du lot ; aucun merge/Release.

## REPRISE DU CHANTIER HORS PROTOCOLES — C6 ACTIF (23/11/2026, soir)

- Ne pas perdre le chantier **C6** : il traite l'authentification constructeur réelle, le consentement utilisateur OK puis Oui/Non, l'intégrité des opérations et la sauvegarde/récupération ECU, **jamais** un verrou logiciel de programmation CamaroDiag. Les trames CAN valides restent admises quelle que soit leur commande OEM (test `SafeRawCanTransmitPolicyTest`), dans les limites du transport physique et de la confirmation utilisateur.
- Nouveau raccordement USB Android : retour de permission reçu par `UsbPermissionReceiver`, vérification effective de la permission, reprise uniquement de l'adaptateur et de la session sélectionnés grâce à `UsbPermissionReconnectPolicy` ; le choix CD/1 ASCII/binaire est conservé, le refus est localisé FR/EN. Aucun accès ECU certifié par la permission USB.
- Déconnexion J2534/USB/BLE/Wi-Fi unifiée et sérialisée au niveau du ViewModel. Annulation de la sonde ELM propagée au lieu d'être transformée en erreur.
- C1 : SHA-256 de l'instantané CSV pour déceler une modification à taille constante ; C4 : mesure PID actuelle distinguée d'une valeur historique non actualisée.
- C2 conserve la demande d'**image ECU entière physiquement restaurable**, pas de prétention de clôture. C8 : campagne Debug regroupée seulement après stabilisation de ce lot et du HEAD visé ; tests ajoutés ne valent pas tests exécutés.
- Développement standard ISO/SAE/UDS dans l'autre chat sur la même PR #95. Ne pas éditer ses fichiers de protocole ni publier un verdict de validation de ses changements. Une seule branche `chore/unified-ci` ; pas de fusion ni Release.

# Tranche ISO14230 KWP2000 — 23/11/2026

Corrélation facultative des premiers paramètres réémis après SID sur une réponse positive KWP (`--kwp-echo-bytes`), refus des réponses appartenant à un autre identifiant, statut NRC/0x78 préservé, tests offline ajoutés. PR #95 inchangée, aucune CI compil ni essai VCI/ECU pendant ce lot.

# Tranche J1979-2 / OBDonUDS DTC — 23/11/2026

Ajout d'une validation de corrélation sur réponse ISO 14229 19/02 avec masque de statut effectivement demandé, filtrage des entrées incohérentes et doublons, branchement CLI CAN/DoIP et tests offline `ObdOnUdsDtcStatusSelfTests` (non lancés). Même branche PR #95, aucune CI ni essai ECU, aucun merge. Garder distinctions pile logicielle / VCI / flash physique.

# Tranche protocoles SAE J1979 classique — 23/11/2026

PR #95 / branche `chore/unified-ci` / chantier #110 : extension offline du décodeur PID Mode 01/02 avec 35 nouvelles formules standard (pressions, évaporation signée, EGR, charge, catalyseurs, ratio, couple et temporisations), tests négatifs de taille et de freeze-frame. Aucune CI, compilation, essai véhicule ou validation matérielle sur cette tranche ; ne pas confondre décodeur et ECU pris en charge. Le chantier reste ouvert, matrice et protocole suivant à établir après revue. Ne pas merger/créer d'autre branche ou PR.

# Reprise — suivi développement 20h du 23/11/2026, protocoles par lots
Sur `Hellorheaven/CamaroDiag` PR #95 `chore/unified-ci`, chantier #110, dernière tranche (code hôte) : SAE J1979-2 0x19/01 DTC count (ISO-TP et DoIP, option `--obd-dtc-count-mask`), ISO-TP CAN/CAN-FD délai de transfert global et filtrage de trafic jusqu'au deadline (sans limite arbitraire de 64 trames), budget d'échange TX+RX Windows, UDS rejet réponses tardives après NRC 0x78, et ISO 14230 KWP2000 validation optionnelle des réponses positives/négatives/attente avec adresses RX (sans whitelist arbitraire SID). Nouveaux autotests offline ajoutés à `BridgeSelfTests`, non exécutés. La matrice des **15 familles de protocoles** et leurs pourcentages logiciels indicatifs (NON certifiés) est actualisée dans `docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md`. Pas de build, CI, tests physiques ni qualification flash/rollback dans cette tranche ; PR ouverte en draft, ne pas merger/créer de branche, regrouper les tests à la clôture du chantier. Garder les exigences de sauvegardes réellement relues et de double confirmation avant écriture.

# Suivi protocoles — lot J1979/J1979-2 et matrice (23/11/2026)
PR #95 `chore/unified-ci` et issue #110 : ajout J1979 classique de dix PID normalisés et des données Mode 06 CAN (bitmap MID, enregistrements TID/UASID avec valeurs brutes et sans verdict inventé) ; puis J1979-2 OBDonUDS : détection CAN fonctionnelle prioritaire `22 F8 10` avant fallback classique `01 00`, rejet des réponses F810 contradictoires, VIN `22 F8 02` décodé séparément du Mode 09 classique. Cmds nouvelles `--obd-auto-detect-can` et prise en charge `--obd-did F802` dans l'affichage ISO-TP/DoIP. Tests offline ajoutés aux autotests, **pas encore exécutés**, zéro workflow confirmé sur HEAD vérifié avant cette note. Matrice indicative des pourcentages détaillée dans `docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md` : J1979 classique 60 %, J1979-2 40 %, autres estimations inchangées. Aucune capacité physique universelle ni restauration ECU revendiquée. Maintenir seule PR #95 ; ne pas lancer CI par commit, merger ou supprimer de branche.

# Actualisation chantier protocoles SAE J1979 — 23/11/2026
PR95 `chore/unified-ci`, issue #110 : traitement protocole par protocole, J1979 actif. Les modes 03/07/0A sur CAN utilisent un count DTC avant les paires ; InfoTypes/CALID/CVN du mode 09 et statut MIL/DTC du PID 01 décodés ; séparation explicite entre J1979 classique et OBDonUDS. Dernier HEAD de référence lors de cette note : `4c472a60a5cfd4eecc69b739e91e1477fa228672`. Tests ajoutés **non exécutés**, aucune qualification véhicule ni CI finale ; la matrice d'estimation par standard est dans le commentaire de l'issue #110 du 23/11/2026. Respecter la règle d'un seul chantier actif, une seule PR, tests groupés et aucun merge sans accord.

# Addendum prioritaire 23/11/2026 — normes ECU et recette post-flash (issue #110)
La PR #95 sur chore/unified-ci couvre maintenant une première tranche ISO/SAE et contrôle offline de sauvegardes physiques ; état détaillé docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md. Exiger pile standard ISO 14229/13400/15765-2 (CAN-FD compris), 9141-2/14230 K-Line, SAE J1850/J2534/J1979/J1939 ; niveau réel transport/matériel/flash distingué. Après écriture, test ECU + véhicule, comparatif DTC et VIN, statut PASS/FAIL/INCONCLUSIF ; toute restauration est une nouvelle écriture avec backup original physique vérifié et double consentement OK puis Oui/Non, jamais automatique ; ECU muet nécessite récupération qualifiée sur banc. Respecter AGENTS.md. Ne pas créer nouvelle branche/PR, ne pas lancer CI par commit.

# PROMPT DE REPRISE — CamaroDiag

> Fichier de continuité du projet. À lire en premier dans tout nouveau chat consacré à CamaroDiag. Mettre ce fichier à jour dès qu'une décision durable, un changement de périmètre, une modification GitHub/PR, un résultat CI ou un état technique important est confirmé. Tenir le changelog propre à chaque PR (`docs/CHANGELOG_PR<number>.md`) à jour sur la branche de cette PR.

## CLARIFICATION PRIORITAIRE DU PROPRIÉTAIRE — C6 NE DOIT PAS BLOQUER L'ÉCRITURE (23/11/2026)

**C6 est un chantier de fiabilisation, PAS un chantier de remise en lecture seule.** Interdiction de réintroduire un verrou général `read-only`, une whitelist de pilotes ou d'ECU, un certificat/signature ou une permission CamaroDiag de programmation inventée, un interrupteur d'écriture désactivé par défaut, ou de transformer une fonction d'écriture réellement implémentée en fonction indisponible par prudence générique. Ne pas réinterpréter les anciennes notes « toute écriture interdite », « pilotes enregistrés uniquement » ou « read-only PR95 » comme une consigne actuelle : elles sont remplacées par cette décision.

**Conserver** le consentement explicite de l'utilisateur en deux étapes (avertissement OK, puis Oui/Non), les contrôles réels imposés par le matériel/constructeur/ECU, la vérification de l'identité, des secteurs et octets envoyés, la sauvegarde préalable réellement restaurable, les checksums, la relecture et le rollback prévus. Ce sont des conditions de cohérence d'une opération physique, **pas des licences ou freins artificiels à la programmation**.

Si un véritable pilote ou une capacité n'existe pas, le signaler précisément et développer la capacité manquante ; ne pas prétendre qu'une opération est opérationnelle et ne pas ajouter de verrou technique générique pour remplacer le développement. Ne pas modifier les protocoles actuellement confiés à l'autre chat. Respecter ce principe dans C6, C2, l'interface Android, le pont Windows, les tests et la documentation.

## ÉTAT DE REPRISE — C6 ET CONNECTEURS (23/11/2026, PR #95)

- **C6 n'est pas disparu et ne doit pas être clôturé.** Il couvre le consentement OK puis Oui/Non, l'identité de l'ECU, le bloc d'écriture exact, le pont TLS J2534, le pré-flash et la récupération après écriture. L'audit `docs/AUDIT_PR95_C1_C2_C4_C6_C8.md` et le contrôle `docs/C8_PARALLEL_NON_PROTOCOL_REVIEW.md` le suivent explicitement.
- Une correction C6 vient de lier le consentement d'effacement DTC à la génération de connexion au moment de l'avertissement ; toute reconnexion/déconnexion/expiration de compte invalide le « Oui » précédent. Tests unitaires ajoutés. La même exigence vaut pour toute future écriture physique, sans clé ni licence artificielle.
- C2 conserve les régions et les octets exacts des images hors ligne. Si la vérification finale d'un paquet de restauration échoue, supprimer l'index plutôt que laisser une image apparemment complète. **Toujours pas de preuve d'une image complète et physiquement restaurable sur ECU.**
- L'UI Adaptateur possède une commande générale de déconnexion pour USB, Wi-Fi, Bluetooth/BLE, J2534 et simulation. Les périphériques USB sont vérifiés par numéro Android final, puis par énumération ; les annulations USB/Wi-Fi propagent correctement leur `CancellationException`.
- Les développements protocoles SAE/ISO, l'écriture et les transports physiques du firmware connecteurs relèvent de l'autre chat. Pour cette intervention : connexions, sécurité de session, C1/C2/C4/C6/C8 et leurs tests ; pas de création de branche/PR, pas de merge, CI groupée en fin de chantier. Ne pas présenter l'ajout des tests comme une réussite CI.

## DERNIER LOT HORS PROTOCOLES — C6 ET PONT WINDOWS (23/11/2026)

- C6 : double validation DTC désormais liée au même adaptateur **et** à l'identité du véhicule/VIN depuis l'avertissement jusqu'au ViewModel. Même une reconnection rapide, un changement de profil véhicule ou un changement de compte invalide l'autorisation. Tests `EcuWriteConsentFlowTest` étendus.
- J2534 : le pont TLS appairé est visible distinctement de l'adaptateur ELM, sans affichage trompeur des capacités ELM ni prétention d'accès ECU. Le formulaire de connexion masque son jeton + empreinte TLS dans `toString()` et possède un test de confidentialité.
- C1 : la console brute revérifie déjà son contexte avant TX, ne pas supprimer cette protection. C2 : l'index d'un paquet de sauvegarde hors ligne est supprimé en cas d'échec de finalisation ; toujours pas de preuve de restauration physique.
- CI : une validation groupée Android/communication/Windows a été demandée via `.github/c1-console-gate-request.txt` au commit `671bbbe`. **Son résultat n'est pas confirmé** ; aucune validation C8 complète au HEAD final ni essai physique n'est revendiqué.
- C6 **reste actif** en lien avec C2 et le chantier des pilotes physiques. Ne pas annoncer programmation, sauvegarde complète, rollback ou prise en charge complète des connecteurs à la seule vue d'une UI ou d'une suite de tests.

## DÉCISIONS LES PLUS RÉCENTES — À APPLIQUER DANS TOUT NOUVEAU CHAT (23/11/2026)

**Lire impérativement [AGENTS.md](../AGENTS.md) et [l'audit de PR #95](AUDIT_PR95_C1_C2_C4_C6_C8.md).** Ces règles priment sur les anciennes indications de PR #35, branche `feat/live-can-monitor`, CI à chaque ~50 commits, verrouillage ECU globalement lecture seule et anciens blocages d'écriture décrits plus bas. Sur GitHub au 23/11/2026 : PR **#95** et branche **`chore/unified-ci`**, non fusionnée ; toujours rafraîchir ce statut en temps réel.

**Demande définitive du propriétaire :** aucun verrou ou licence d'écriture inventé par CamaroDiag. Conserver seulement les licences commerciales, les vraies exigences constructeur/ECU et les vérifications techniques de cohérence/integrité. Pour chaque opération pouvant écrire, afficher **avertissement de risque + responsabilité CamaroDiag (dans les limites légales) + OK**, puis une **deuxième confirmation Oui/Non** : Non, fermer ou perdre la session = zéro transmission. **Avant le premier effacement, faire une vraie lecture physique des octets d'origine de TOUS les secteurs à modifier, une double comparaison indépendante à l'image d'origine, une sauvegarde durable propre à chaque bloc avec adresse/longueur/région/ECU et une relecture du fichier de sauvegarde. Ne jamais se contenter d'un fichier BIN fourni par l'utilisateur ou d'un hash comme sauvegarde du bloc réel.** Vérifier avant la transmission que **l'adresse ECU, la région, le secteur d'effacement, la taille, les données et le checksum du bloc réellement envoyé** correspondent exactement au changement demandé ; contrôle pré-effacement et pré-trame ; lecture de vérification après écriture. Si sauvegarde / identité / géométrie / octets ne concordent pas, aucune commande d'effacement ou écriture. Ceci concerne tout ECU, tout protocole et tout adaptateur dès lors qu'un pilote réel existe ; pas de fausse compatibilité. Les commandes RAW sans définition mémoire cible ne peuvent pas être déclarées vérifiées bloc-à-bloc.

**Processus** : une seule branche+PR active ; ne pas fusionner sans accord ; une campagne de tests après un chantier terminé, correctifs groupés puis revalidation ; C1/C2/C4/C6/C8 à reprendre/auditer. Les validations logicielles ne prouvent pas la capacité de programmation physique.


## Conservation obligatoire de ce fichier

`docs/PROMPT_REPRISE.md` est le document de continuité demandé par l'utilisateur. Il est indispensable pour reprendre un développement complet et répondre précisément à la question « où en est le développement ? ».
- Ne jamais supprimer, renommer, déplacer, vider ou remplacer ce fichier par un autre document.
- Le maintenir sur `main` et le mettre à jour dès qu'un état durable change.
- Toute modification structurelle ou suppression de son contenu nécessite l'accord explicite de l'utilisateur.
- Lors de chaque reprise, le lire avant toute action et vérifier ensuite l'état GitHub réel.

## Instruction de démarrage pour l'assistant

Tu reprends le développement et le pilotage du dépôt **Hellorheaven/CamaroDiag** :
https://github.com/Hellorheaven/CamaroDiag

Commence par lire :
1. `docs/PROMPT_REPRISE.md` (ce fichier),
2. `docs/FUTURE_FEATURES_CAN_VEHICLE_GARAGE.md` (backlog détaillé, conservé en miroir pendant la période de vérification),
3. les GitHub Issues liées depuis ce prompt et le backlog, puis les PR associées,
4. les changelogs `docs/CHANGELOG_PR<number>.md` des PR pertinentes,
5. puis l'état GitHub réel : branche principale, PR ouvertes, branches, derniers commits, workflows, jobs, logs, tests et fichiers modifiés.

Ne traite jamais les informations d'état ci-dessous comme éternellement actuelles : elles sont le dernier état connu à la rédaction. **Rafraîchis les données GitHub avant toute affirmation sur l'état actuel.** Ne prétends jamais avoir travaillé en arrière-plan entre deux conversations. Ne dis pas qu'un fichier, une PR ou un build est terminé sans preuve de l'action ou du résultat.

## Synchronisation documentaire obligatoire

Cette règle est prioritaire et s'applique en continu :
- **Sur `main` uniquement :** maintenir `docs/PROMPT_REPRISE.md` et `docs/FUTURE_FEATURES_CAN_VEHICLE_GARAGE.md`. Le prompt de reprise conserve les décisions, contraintes et procédure de reprise ; le backlog conserve les demandes, lots, priorités et dépendances. Pendant la période de vérification demandée par l'utilisateur, les exigences sont maintenues dans le backlog Markdown ET dans les GitHub Issues correspondantes : les deux supports doivent rester synchronisés.
- **Dans chaque PR :** maintenir un changelog propre à la PR sur sa branche, nommé `docs/CHANGELOG_PR<number>.md` (par exemple `docs/CHANGELOG_PR35.md`). Il trace les changements effectivement réalisés dans cette PR, corrections, décisions propres à son périmètre, tests et résultats de validation avec les SHA/runs pertinents.
- Ne pas ajouter les entrées de changelog d'une PR directement sur `main` avant sa fusion. Le changelog entre dans `main` naturellement avec la PR fusionnée.
- Mettre à jour ces fichiers dans le même lot de travail que le changement concerné, sans attendre la fin de la conversation. Une modification de périmètre ou une décision durable met à jour prompt/backlog sur `main` ; chaque évolution de code ou validation de PR met à jour le changelog de cette PR.
- **Priorité aux fonctions natives GitHub :** utiliser les Pull Requests, Issues, GitHub Actions, checks et releases réellement disponibles. Les Issues sont le suivi opérationnel des lots ; les PR portent les changements ; Actions/checks portent les résultats CI. Le backlog Markdown reste en miroir détaillé pendant la période de vérification demandée. Ne pas annoncer GitHub Projects, labels, milestones ou automatisations comme configurés sans les avoir créés et vérifiés.
- **Synchronisation backlog ↔ PR :** lorsqu'une PR réalise une fonctionnalité inscrite au backlog, celle-ci doit être retirée du backlog des travaux à faire dès que la fonctionnalité est effectivement intégrée à `main` (PR fusionnée et contenu vérifié). Tant que la PR n'est pas fusionnée, conserver l'élément dans le backlog en indiquant qu'il est « en cours dans PR #… » afin de ne pas faire disparaître un travail non encore livré. Le changelog de la PR conserve l'historique de ce qui a été livré ; ne pas conserver la fonctionnalité terminée dans la liste des tâches futures. Si seule une partie est livrée, retirer uniquement la partie achevée et laisser le reliquat clairement décrit.
- Ne jamais inscrire un test/build comme réussi sans résultat observable ; noter explicitement `en attente`, `skipped`, `échoué` ou `non exécuté` le cas échéant.
- Si une modification du prompt ou du backlog sur `main` est nécessaire pendant une PR, effectuer ce commit documentaire séparément sur `main` et ne pas mélanger le contenu de la PR dans ces fichiers.

## Décision impérative du propriétaire — jamais de sécurité ECU artificielle (23/11/2026)

Ne JAMAIS ajouter ni réintroduire, sans demande et accord explicites de l'utilisateur, des clés de confiance, signatures de profils, certificats de programmation, listes figées de pilotes ou interrupteurs bloqués par défaut qui ne sont pas exigés par le protocole réel ECU/transport. C'est une perte de temps et empêche les essais réels. Cette interdiction s'applique aussi aux tests, à la CI et aux futures PR. Toujours expliquer toute restriction nouvelle et obtenir une validation avant de l'implémenter.

Séparer les licences Firebase de CamaroDiag (droits d'utilisation), le jeton et le TLS du pont (sécurité réseau) et le seed/key GM `0x27` (véritable échange ECU). Aucun ne justifie une clé de signature CamaroDiag pour programmer un E39. En revanche, conserver les vérifications techniques qui évitent un ECU inutilisable : identité exacte, sauvegarde complète et réellement restaurable, mémoire/firmware compatible, alimentation stable, checksums OEM, vérification après écriture, récupération réelle. La disponibilité du code ne prouve pas sa validation sur matériel.

Une seule PR et une seule branche actives ; pas de fusion sans autorisation. C2 reste INCOMPLET jusqu'à preuve d'une image entière restaurable. Respecter cette décision sur toute reprise du développement.

**Nouvelle exigence UI confirmée le 23/11/2026 : avant chaque opération utilisateur susceptible d'écrire sur un ECU ou un élément connecté**, afficher deux écrans successifs : (1) avertissement sur les risques de dommage et mention que CamaroDiag décline toute responsabilité dans les limites de la loi, à acquitter avec **OK** ; (2) confirmation explicite **Oui / Non**, avec **Non** ou fermeture entraînant immédiatement l'annulation **sans envoyer la commande**. L'OK initial ne vaut jamais autorisation d'écriture. Réafficher pour toute nouvelle opération (pas à chaque paquet interne d'une écriture continue). Appliquer à tous les futurs pilotes, écrans, protocoles et adaptateurs, y compris consoles brutes et voies J2534 ; vérifier que le contexte de connexion n'a pas changé au moment de l'envoi. **Cette double confirmation est expressément souhaitée par l'utilisateur et ne doit pas servir de prétexte pour réintroduire d'autres clés ou blocages artificiels.**

## Règles de collaboration non négociables

- Répondre en français, de façon directe, avec un état concret et honnête.
- Distinguer systématiquement : demandé / backlog / spécifié / codé / testé automatiquement / compilé / validé sur véhicule.
- Ne jamais inventer un pourcentage d'avancement. Si un pourcentage est demandé, l'établir à partir des critères d'acceptation vérifiés et expliquer le calcul ; sinon donner les éléments terminés et restants.
- Une CI verte avec des jobs de compilation ignorés (`skipped`) ne prouve pas que l'application compile.
- Ne pas confondre test unitaire, simulation, analyse de traces, build réel et essai physique.
- Ne jamais annoncer une compatibilité véhicule, ECU, adaptateur, protocole, écriture ou programmation sans preuve technique.
- Travailler par PR fonctionnelle cohérente. La PR #35 est réservée au Sniffer / Console CAN. Les autres demandes vont au backlog puis dans des PR distinctes, par lots.
- Ne jamais fusionner une PR sans autorisation explicite de l'utilisateur.
- Ne pas fermer/supprimer des branches ou modifier des noms/structures sans raison et vérification.
- Le fichier `docs/PROMPT_REPRISE.md` est essentiel à la continuité du projet : **ne jamais le supprimer, le déplacer ou le renommer sans demande explicite de l'utilisateur**. Le maintenir à jour sur `main` conformément à la synchronisation documentaire.
- Conserver `main` et au plus une branche de travail associée à l'unique PR active ; vérifier les noms dans GitHub. Au 23/11/2026 : `chore/unified-ci`, PR #95. Ne jamais créer une nouvelle branche/PR de sa propre initiative.
- Tous les documents destinés aux utilisateurs doivent expliquer les fonctions, les véhicules, le matériel compatible, l'utilisation et les limites, sans exposer les détails internes de développement. Seuls le backlog et les documents d'évolutions futures sont exemptés et peuvent rester techniques.
- Respecter le périmètre validé. Pas de dérive fonctionnelle dans une PR en cours.
- L'utilisateur travaille souvent depuis Android et GitHub Actions ; privilégier les opérations directes dans le dépôt plutôt que de lui demander de téléverser des fichiers quand le dépôt suffit.
- Fournir des fichiers complets lorsqu'il demande un fichier, pas des extraits incomplets.
- Appliquer la synchronisation documentaire obligatoire décrite ci-dessus. Enregistrer les SHA et liens utiles ; marquer les incertitudes au lieu de les transformer en faits.

## Projet et objectifs

CamaroDiag est une application Android de diagnostic et d'atelier automobile, d'abord pour Chevrolet Camaro Gen 5 et Gen 6, V6 et V8 selon compatibilité réellement démontrée. Architecture prévue extensible à d'autres plateformes sans supposer qu'elles partagent les mêmes protocoles.

Objectifs généraux :
- Diagnostic multi-calculateurs et données OBD/constructeur selon véhicule et interface.
- Garage multi-véhicules avec VIN, profils et historique isolé.
- Tableau de bord temps réel personnalisable donnant accès à toutes les données réellement exposées.
- Module unifié Sniffer / Console CAN : capture, analyse, décodage, console et émission si matériellement supportée.
- Outils de service, dont codage injecteurs uniquement si la procédure ECU le requiert et est documentée.
- Atelier de calibration avec tables colorées, édition, comparaison et import/export réellement interprétés.
- Adaptation téléphone/tablette, langues complètes et robustesse de session.
- Cahier de recette Excel complet à remettre à l'utilisateur lorsque le périmètre sera stabilisé.

## Véhicule et matériel utilisateur connus

Profil de test déclaré :
- Chevrolet Camaro 2012, moteur LFX 3.6L V6, boîte manuelle.
- Interface actuellement déclarée pour ce véhicule : ELM327 Bluetooth.
- Android cible : Android 10 à 16.
- L'utilisateur avait indiqué ne pas avoir accès à sa Camaro pendant une période et devait la récupérer environ une semaine après les échanges du 18 novembre 2026. **Vérifier la disponibilité actuelle avant de planifier des essais physiques.**

Autres interfaces possédées/déclarées :
- ELM327 Bluetooth ; variantes USB/Wi-Fi envisagées, modèles exacts à identifier.
- VXDIAG VCX Nano utilisé pour Ford/Mazda ; variante, firmware, licences et capacités exactes à vérifier. Ne pas présumer compatible GM.
- Interface Autocom pour PSA, logiciel estimé 2021.24 ; référence matérielle exacte à vérifier.
- Câble KKL USB destiné à des motos (Aprilia/KTM/Triumph/Moto Guzzi/Ducati) ; chipset et capacités exacts à vérifier. Le fait qu'Android affiche BHELI32 dans un sélecteur USB ne démontre aucune compatibilité automobile ; BHELI32 est associé à un outil de firmware ESC drone.
- L'utilisateur a évoqué TuneECU comme source d'inspiration fonctionnelle pour les calibrations moto ; étudier les concepts utiles, sans copier ni déclarer une compatibilité non vérifiée.

Ne pas supposer que le VCX Nano Ford/Mazda peut devenir un outil GM par simple changement de logiciel ou de licence. Séparer matériel, firmware, licence, transceiver, protocole et droits. Ne pas contourner ni forger des licences/authentifications fournisseur.

## Plateformes envisagées

- Priorité : Camaro Gen 5 et Gen 6, V6/V8.
- Corvette : extension GM potentielle à étudier séparément.
- Dodge Challenger, Charger et RAM : véhicules non-GM, architecture/profils indépendants.
- Peugeot 207 CC phase 1, moteur 1.6 VTi, année estimée 2008 ou 2010 : plateforme PSA séparée ; année exacte à confirmer.
- Aucune prise en charge ne doit être inférée de la marque, du moteur ou de la proximité de génération.

## Décisions fonctionnelles déjà établies

### Sniffer / Console CAN — PR #35 seulement
- L'utilisateur considère sniffer et console comme **un seul module fonctionnel**, pas deux modules indépendants.
- Le module ne doit pas être arbitrairement limité à la lecture seule : si l'interface et le bus permettent réellement l'émission, l'utilisateur veut pouvoir préparer et envoyer des trames/requêtes.
- Montrer les trames brutes, décodages, filtres, recherche, historique, capture, export et console.
- Les capacités réelles de chaque interface doivent être détectées/qualifiées. Ne jamais faire croire qu'un ELM327 courant peut capturer ou émettre toutes les trames CAN.
- PR #35 reste strictement limitée à ce module. Tableau de bord télémétrie, garage, calibration, injecteurs, déconnexion globale, matrice complète des interfaces, multi-marque et adaptation tablette/langues restent hors de cette PR.
- Ne pas fusionner sans autorisation et sans tests/builds réels requis.

### Déconnexion
Comportement volontairement simple, à appliquer à tous les écrans : déconnexion véhicule/interface/Bluetooth => arrêt immédiat de l'opération ou de la session, message bref précisant la cause et demande de relancer. Pas de reconnexion automatique, reprise silencieuse ou logique de récupération inutile.

### Télémétrie temps réel
L'utilisateur veut pouvoir sélectionner **toutes les données réellement disponibles** sur les calculateurs accessibles, pas uniquement quelques PIDs moteur. Inclure, selon disponibilité réelle, sondes lambda/O2 amont/aval par banc, trims, températures, pressions, MAF, ratés, transmission, ABS, vitesses de roues, ESP, TPMS, carrosserie, portes, vitres, ceintures et éclairage. Distinguer non supporté, non exposé, inaccessible avec l'interface et définition inconnue. Ne jamais inventer de valeurs.

### Calibration
- Interface atelier avec tableaux de calibration et cellules colorées, axes/unités, comparaison et édition.
- Enregistrement partiel ou complet **de la zone de calibration uniquement** ; ne pas confondre avec une sauvegarde complète de la mémoire ECU.
- Gérer plusieurs cartographies/configurations, notamment flexfuel.
- Import/export HP Tuners .hpt demandé ; étudier EFILive également, mais ne revendiquer que les formats réellement interprétés.
- Les écritures ne sont permises que si la zone mémoire et la compatibilité ECU/interface sont documentées. Pas d'écriture aveugle, ni de reprise automatique en cas de coupure.
- L'utilisateur souhaite un niveau fonctionnel comparable aux ateliers EFI/HP Tuners, sans prétendre à une équivalence avant réalisation et validation.

### Injecteurs
- Étudier le codage uniquement pour les moteurs/ECU qui l'exigent effectivement.
- Aide visuelle pour localiser le code sur l'injecteur et l'associer au cylindre.
- Représenter sans ambiguïté l'avant du moteur et l'orientation vue par une personne face au moteur ; clarifier gauche/droite côté véhicule et observateur.

### Langues
- Couvrir les 24 langues officielles de l'UE.
- Conserver aussi hébreu, russe, chinois simplifié, japonais, coréen et arabe.
- Premier lancement : langue système si intégralement supportée, sinon anglais.
- Sélecteur manuel indépendant de la langue du téléphone, avec option explicite « Suivre la langue du téléphone » ; choix mémorisé.
- Android 10–16, RTL, formats régionaux, aucune langue annoncée si traductions incomplètes.
- État de code antérieurement observé : ressources pour plusieurs langues et sélecteur manuel déjà présents ; la liste exacte et la complétude doivent être réauditées. L'option « suivre le téléphone » n'était pas clairement établie. Ne pas prétendre que les 24 langues sont déjà développées.

### Tablettes
- Profils de recette demandés : **8 pouces, 10 pouces, 12 pouces**.
- 10 pouces comme référence équilibrée ; 8 pouces compact ; 12 pouces grand format.
- Tester portrait/paysage, tactile, clavier/souris, redimensionnement et multi-fenêtre.
- Implémenter une interface réellement responsive selon largeur de fenêtre en dp et classes de taille, jamais selon la seule diagonale physique.
- L'adaptation tablette n'était pas confirmée dans l'audit antérieur.

## Backlog canonique

Le document détaillé et prioritaire pour les lots différés est :
`docs/FUTURE_FEATURES_CAN_VEHICLE_GARAGE.md`

Il contient le périmètre de la PR #35, les principes transverses et les lots fonctionnels :
1. Couche d'adaptation et matrice des capacités matérielles.
2. Garage et profils véhicules.
3. Robustesse commune des sessions/déconnexions.
4. Tableau de bord télémétrie multi-calculateurs.
5. Outils d'entretien et procédures de service / injecteurs.
6. Atelier de calibration professionnel.
7. Extension plateformes et multi-marques.
8. Cahier de tests utilisateur Excel.
9. Internationalisation complète.
10. Adaptation tablette et grands écrans, avec profils 8/10/12 pouces.

Respecter les dépendances précisées dans ce document et ouvrir une PR distincte par lot cohérent.

## Règles CI / livraison demandées

- Releases uniquement depuis `main`.
- PR : validations Debug et tests adaptés.
- Déclenchement d'un build complet périodique tous les 50 commits de PR depuis le dernier build complet réussi (seuil configurable). Si le commit du seuil est intermédiaire/incomplet, différer au premier commit cohérent suivant, puis réévaluer chaque commit tant qu'un build complet n'a pas réussi.
- Build complet périodique : tests unitaires, lint, Android Debug compilation/package, Windows bridge x64 et x86 compilation/package lorsque ces modules sont concernés.
- Attacher journaux et artefacts au SHA précis.
- Un job skipped ne compte jamais comme un succès.
- Passage Ready for review : validations complètes réelles ; les commits ultérieurs doivent relancer les validations appropriées.

## État GitHub connu — photographie du 20 novembre 2026, à rafraîchir à chaque reprise

- Dépôt : https://github.com/Hellorheaven/CamaroDiag
- PR unique en cours : [#35 — Sniffer / Console CAN](https://github.com/Hellorheaven/CamaroDiag/pull/35).
- État observé : **Open, Draft, non fusionnée**. Ne pas fusionner sans autorisation explicite de l'utilisateur.
- Branche de travail : `feat/live-can-monitor`.
- Branches existantes vérifiées : uniquement `main` et `feat/live-can-monitor`. Conserver strictement ces deux branches et une seule PR ; ne créer ni branche ni PR supplémentaire sans accord explicite.
- Dernière photographie GitHub vérifiée le 20 novembre 2026, avant la présente synchronisation : PR head `0993e41263e322cfc7210f3327977572840a6abe`, 609 commits d'avance sur `main`, 0 en retard, 67 fichiers modifiés. Le SHA changera lors des prochains commits ; toujours rafraîchir ces données au démarrage d'un nouveau chat. Ces chiffres sont une photographie et doivent être rafraîchis au démarrage de tout nouveau chat.
- PR : https://github.com/Hellorheaven/CamaroDiag/pull/35
- Le périmètre reste le module unifié Sniffer / Console CAN. L'envoi de commandes/trames est autorisé dans l'interface uniquement lorsque les capacités réelles du matériel et du réseau le permettent.
- Aucun merge n'a été effectué.

### Avancement concret récent dans la PR #35

**Transport BLE**
- Écritures GATT sérialisées et invalidation de la session lorsqu'une écriture échoue, expire ou est annulée avec un résultat ambigu.
- Protection contre les callbacks tardifs et contre la fermeture d'une nouvelle session par une ancienne coroutine.
- Les lectures BLE en attente disposent désormais d'un signal de fermeture dédié ; les lectures sont sérialisées et associées à l'instance GATT qui les a commencées.
- Un contrôle supplémentaire de l'identité GATT après l'enregistrement du lecteur ferme la course où `close()` s'exécute juste avant l'inscription du lecteur et où le signal one-shot pourrait être manqué. Code : commit `5cd3ad5d8463d4f6fc0878732ad0548f5b9543b8` ; changelog PR35 mis à jour au commit `5fb56de19ac5c36780bbfb439577256544058b4c`.
- Test unitaire ajouté : `communication/src/test/java/com/camarodiag/gen5/data/obd/ObdReadWakeupTest.kt`.
- Ces changements sont **codés mais pas encore validés par exécution**. Le test ciblé, la suite des tests, lint et builds Android/Windows doivent encore être exécutés sur un SHA précis. Aucun essai physique BLE n'a été possible.

**Connexions et écrans : jalon de travail du 20 novembre**
- La PR #35 comprend maintenant des corrections additionnelles sur les reconnexions USB/Wi-Fi et Bluetooth classique, le suivi du pont PC J2534 et la fermeture immédiate des lectures/écritures après coupure.
- Le ViewModel propage les pertes physiques détectées aux lectures UDS/OBDb, scans DTC/OBD, identification ECU, audit kilométrique et télémétrie. Le flux/son enregistrement s'arrêtent à la coupure, sans reprise silencieuse.
- La console CAN conserve l'historique RX/TX après une coupure ou changement d'adaptateur.
- Les messages de déconnexion distinguent Bluetooth, USB, Wi-Fi et pont PC, avec chaînes FR/EN.
- Le suivi de l'issue #43 et le changelog de la PR ont été mis à jour. **Toutes ces évolutions restent non validées par compilation, tests, lint ou essais physiques sur le dernier head.**

**Protection des reconnexions rapides — 20 novembre 2026**
- L'identité de la session OBD est désormais contrôlée par un compteur atomique invalidé à chaque déconnexion. Les commandes en cours vérifient cette identité pendant et après les lectures USB, BLE, Wi-Fi et Bluetooth classique.
- Les défaillances tardives d'une session remplacée sont classées séparément afin qu'une ancienne lecture ne déconnecte pas le nouvel adaptateur. Tests unitaires ajoutés mais non exécutés : `ObdTransportConnectionStateTest` et `ObdTransportFailurePolicyTest`.
- L'ouverture avortée de la connexion TCP du pont PC J2534 ferme le socket créé.
- Les instructions README Android/Windows renvoient à présent vers les APK et installateurs des Releases, plutôt que vers les artefacts Debug et les archives de développement.
- Les travaux sont présents sur PR #35 mais **ne doivent pas être annoncés comme validés** : aucun build, test unitaire, lint ou essai véhicule n'a été exécuté sur le SHA courant depuis ces corrections.

**Authentification et isolation des sessions — 20 novembre 2026**
- Vérification GitHub : l'issue #53 concerne bien Google et e-mail/mot de passe ; `CamaroAuthGate.kt`, `MainActivity.kt`, les configurations Firebase Debug/Release et les clients OAuth sont sur PR #35. Un accès « Mon compte » de base, la vérification de l'e-mail après rafraîchissement et les confirmations d'envoi ont été ajoutés. Restent à traiter : isolation des véhicules/historiques locaux par compte avec migration explicite, liaison Google/e-mail, suppression de compte et données associées, recette et validations Android ; l'issue reste ouverte.
- Le développement de la console CAN a repris en évitant les fichiers d'authentification simultanément modifiés dans l'autre conversation.
- Les commandes OBD en attente, les opérations multicommandes, le monitor CAN, l'envoi CAN brut et leur nettoyage sont liés à l'identité de la session initiale ; une reconnexion ne doit pas déclencher de commande tardive sur l'adaptateur suivant.
- Tests de classification d'anciennes sessions ajoutés, **mais non exécutés**. Aucun build/lint de validation confirmé sur le head actuel. PR #35 toujours Draft, non fusionnée.

- Synchronisation : `main` a volontairement supprimé le workflow temporaire d'empreintes Firebase (`6c3cf1aabc12`) ; cette suppression est maintenant aussi intégrée à la branche PR #35. Le fichier `google-services.json` et les clients OAuth restent présents. La branche a été synchronisée depuis `main` par merge sans fusionner la PR.
- Aucun test Android, lint, APK ou essai matériel ne doit être déclaré réussi sur la base des seuls commits ; lancement manuel du workflow Android CI nécessaire sur le SHA final.

**Suite des travaux d'authentification (session de développement unique, 20 novembre 2026)**
- L'autre conversation a été supprimée par l'utilisateur : ne plus supposer de développeur/conversation parallèle.
- `main` est désormais intégré dans la branche PR #35, sans fusionner la PR vers `main`. Le workflow temporaire de récupération des empreintes Firebase a été supprimé de la branche, conformément au commit de sécurité de `main`.
- Ajouts sur PR #35 : correction de la reprise après vérification d'e-mail, retour exact de l'envoi de vérification, boîte « Mon compte » de base avec adresse/fournisseur et déconnexion ; arrêt des captures, connexions et données diagnostiques transitoires lors du changement de compte ; réinitialisation de la sélection Google Credential Manager à la déconnexion.
- **Point non résolu sur l'issue #53 :** les véhicules et historiques locaux ne sont PAS encore isolés par UID Firebase. Ne pas prétendre que les données sont protégées entre utilisateurs du même appareil. Avant toute livraison finalisée : concevoir une migration explicite des données existantes, lier les identités Google/e-mail, gérer la suppression du compte et les données locales, valider les sessions hors ligne/révoquées.
- Les validations Android CI, lint, tests d'authentification et de transport, packaging et essais physiques restent à exécuter sur un SHA final. La PR demeure Draft et ne doit pas être fusionnée avant validation.

**Jalon PR #35 — estimation et reprise du développement, 20/11/2026**
- Estimation indicative donnée à l'utilisateur : environ 80 % d'avancement global, non mesurée automatiquement. Le code des principales fonctions est avancé mais tests et validations restent largement à faire ; ne pas la transformer en pourcentage certifié.
- Après les changements de l'issue #53, le garage et l'historique Room sont séparés par UID ; import volontaire des données antérieures sans attribution silencieuse ; suppression de compte et liaison Google/e-mail codées, validations Android encore requises.
- Correctif de reprise des imports interrompus : pas de doublons de fiches lors d'un nouvel essai (`53647f18`). Les métadonnées de validation hors ligne sont supprimées lors de la suppression du compte (`a507e679`).
- Les sessions Firebase sont revérifiées régulièrement même lorsque l'application reste ouverte ; une validation réussie ne démonte pas l'écran diagnostic. Reprise après retour d'une validation valide et rejet des callbacks anciens : `c08b43d9`, `b37ffd28`, `3550b6c4`, `720c4a48`.
- Les enregistrements de sessions, scans OBD, DTC, identification ECU et audits kilométriques sont protégés contre les réponses tardives après changement de compte : `3f9a87a3`, `bb446d9f`, `432c5e19`, `4efc0ae7`, `fbbee40b`.
- Les issues #41, #43 et #53 demeurent ouvertes. Tests Gradle, lint, APK, pont Windows et essais matériels non validés sur le SHA actuel ; PR Draft non fusionnée. Continuer l'audit des opérations asynchrones puis finaliser les fonctions avant le checkpoint de validation demandé par l'utilisateur.

**Documentation utilisateur**
- Guides réécrits : analyse de traces CAN/UDS, utilisation ELM327, disponibilité des signaux Camaro et matrice de compatibilité Camaro/adaptateurs.
- README complété avec des liens vers les guides.
- Changelog général rendu orienté utilisateur.
- Les documents de backlog et d'évolutions restent des documents de planification et peuvent conserver leurs détails techniques.
- Le guide `pc-bridge/README.md` et le README principal doivent encore être revus pour vérifier qu'ils respectent entièrement la règle documentaire utilisateur.

**Suivi des issues**
- Issue #41 — matrice des capacités matérielles : toujours ouverte. Les capacités exactes de chaque interface, leurs limites et leurs preuves restent à établir.
- Issue #43 — robustesse des sessions/déconnexions : toujours ouverte. Un commentaire d'avancement a été ajouté le 20 novembre (commentaire ID `7034719506`) pour le progrès BLE. Les transports USB, Wi-Fi, pont PC et l'application globale à tous les écrans restent à traiter.
- Ne fermer aucune issue avant intégration à `main`, tests/builds réels, documentation et accord utilisateur.

**Validation**
- Sur le head `59f850e6960b2bdbc0b8cb240d52cf02fb809842`, aucun workflow PR n'a été retourné par la vérification GitHub effectuée le 20 novembre.
- Pas de preuve d'exécution du nouveau test unitaire, de la suite complète, de lint, d'un APK Debug/Release ou des packages Windows sur ce head.
- Aucun test sur une Camaro ou un adaptateur physique n'a été réalisé. Le véhicule et l'adaptateur ne doivent pas être déclarés validés sur cette base.

## Points techniques antérieurement signalés — vérifier s'ils sont encore présents

- Gradle JVM target mismatch Java 1.8 vs Kotlin 17 dans `:core:compileDebugKotlin`.
- `Divider` déprécié à remplacer par `HorizontalDivider` dans `CamaroDiagApp.kt`.
- Condition toujours vraie dans `CamaroDiagApp.kt`.
- `OBDLinkBleTransport.kt` : API `value: ByteArray` dépréciée.
- `UdsClient.kt` : avertissement visibilité copy de data class.
- `CalibrationWorkspaceScreen.kt` : symboles `CalibrationAxisDefinition`, `fileOffset`, `count`, `unit` non résolus, puis problème `String?` vs `Any`.
- Échecs de dépendances de tests unitaires.
Ces alertes peuvent être corrigées ou obsolètes : consulter le code et les derniers workflows avant de les présenter comme anomalies actuelles.

## Procédure de reprise à chaque nouveau chat

1. Confirmer le dépôt et lire ce fichier, le changelog et le backlog.
2. Interroger GitHub pour l'état réel de `main`, PR ouvertes, branches, commits, derniers workflows/checks et logs.
3. Pour la PR #35, inspecter le diff réel et rapprocher chaque critère de la section 1 du backlog du code et des tests présents.
4. Vérifier si les workflows exécutent réellement compilation, tests, lint et packaging ; distinguer explicitement skipped/success/failure.
5. Donner un état synthétique factuel : réalisé, en cours, bloqué, non commencé, preuves/liens, prochaine action.
6. Continuer uniquement dans le périmètre autorisé. Les autres idées restent dans le backlog jusqu'à leur PR dédiée.
7. Après chaque changement effectif, mettre à jour le prompt et le backlog sur `main` si les décisions/exigences changent, synchroniser l'Issue GitHub concernée, et mettre à jour `docs/CHANGELOG_PR<number>.md` sur la branche de la PR avec date, description, liens et SHA.
8. Ne jamais fusionner sans autorisation explicite.

## Première action recommandée à la reprise

Auditer à nouveau la PR #35 et la CI sur son **head SHA actuel**, comparer le code au périmètre Sniffer / Console CAN (capture + analyse + console + émission si supportée), identifier précisément les critères non implémentés et les tests/builds réellement exécutés. Ne pas ouvrir de PR de backlog tant que l'utilisateur ne le demande pas.


## Décisions de périmètre et reprise — 20 novembre 2026

- **PR #35 est l'unique PR de développement active** sur `feat/live-can-monitor` ; conserver seulement `main` et cette branche. Ne pas créer de PR ni de branche concurrente. Terminer toutes les fonctionnalités du périmètre, puis exécuter Android et Windows (build, lint, tests), corriger erreurs et avertissements, fusionner dans `main` seulement une fois la PR complètement achevée et validée, et supprimer la branche.
- **Issue #53** : terminer les comptes Google/e-mail, les validations de session et l'isolation des garages/historiques dans PR #35. La recette Firebase réelle exige une configuration signée et des comptes de test ; ne pas confondre tests automatiques et validation sur un compte réel.
- **Issue #43** : priorité aux déconnexions de la console CAN, capture et émission ; conserver les protections communes existantes. Les autres parcours sont à inclure s'ils sont presque achevés ou nécessaires à la sécurité.
- **Issue #41** : ne jamais cacher les modules ECU en raison d'une incompatibilité de l'interface ; les laisser visibles, grisés et non utilisables lorsque non disponibles ou non vérifiés, avec motif visible. Matrice matérielle exhaustive reportable ; maintenir les protections essentielles.
- **Issue #52 FlexFuel** : hors PR #35 ; ouvrir une nouvelle PR dédiée immédiatement après la fusion de #35, avec priorité à la Camaro Gen 5 2012 LFX (production août 2011), sans prétendre valider une calibration ou un flash non testés sur véhicule.
- **CI** : éviter les déclenchements à chaque commit ; points de contrôle manuels avec `.github/workflows/pr35-validation-kickoff.yml`. Le checkpoint 5 sur `aed247d` a été déclenché ; consulter les résultats avant toute conclusion. Les commits ultérieurs (annulation J2534, grisage modules) nécessiteront un nouveau contrôle final.
- **Développement récent** : les tentatives de connexion sont invalidées lors d'un changement de compte ou de simulation, et lors d'une perte de transport ; les anciennes tentatives attendent leur nettoyage avant la suivante. Les annulations Bluetooth/Wi-Fi/USB et J2534 sont propagées après fermeture du transport. Les modules ECU restent visibles et grisés si indisponibles. Ces modifications doivent être validées par CI.
- Les consignes anciennes de ce fichier demandant une autorisation explicite pour chaque fusion ou une PR par issue sont remplacées par ces décisions plus récentes : **une seule PR active**, fusion seulement lorsqu'elle est complètement terminée et vérifiée.

### Reprise agent — 20/11/2026, correctifs après checkpoint 6

- La PR #35 reste l'unique PR ouverte et la branche de développement est `feat/live-can-monitor` ; branches constatées : `main` et `feat/live-can-monitor`.
- Le checkpoint 6 sur `1eeeb188` est **réussi** pour Android (tests, lint, builds, émulateurs API 29/33/36) et Windows (pont J2534), mais **ne couvre pas** les commits plus récents.
- Correctifs récents : simulation et pont J2534 coordonnés avec les tentatives de connexion précédentes (`2870c25`, `aab8b7d`, `94aca55`) ; conservation du job de connexion annulé pour attendre son nettoyage lors du changement de compte ou d'une perte de transport (`052bf41`) ; déconnexion explicite du pont J2534 qui annule et attend une connexion en cours (`5bb82e1`) ; annulation des requêtes TX CAN avant changement d'adaptateur, simulation ou pont PC (`d11a587`).
- **Action prioritaire :** déclencher le prochain checkpoint Android/Windows sur le SHA final après ces modifications, inspecter chaque job et corriger toute erreur/avertissement. Ne pas confondre réussite du checkpoint 6 et validation des nouveaux commits.
- Les scénarios Firebase Google/e-mail avec comptes réels et APK signés, ainsi que les essais CAN sur matériel et véhicule, ne sont pas validés. Ne pas fusionner tant que les validations requises ne sont pas satisfaites.

### Suite de l'audit CAN — 20/11/2026

- Correctif supplémentaire : lors d'un changement de véhicule/compte ou d'une déconnexion, les jobs de capture CAN et de requête TX détachés de l'interface restent suivis jusqu'à la fin de leur nettoyage transport (`12e3fe5`, `a73bc75`, `baaf633`). La console refuse une nouvelle capture ou émission tant que l'ancien nettoyage est actif ; les changements de transport attendent ces jobs et la destruction du ViewModel les prend en compte.
- Le checkpoint 7 `7fabba2` a été lancé et les workflows Android et Windows sont en cours. Les correctifs CAN ci-dessus sont **postérieurs** au checkpoint 7 : ils nécessitent un nouveau checkpoint sur un SHA final avant fusion.
- Les tests réels sur véhicule et l'authentification Firebase de bout en bout restent non validés.

### Diagnostic CI checkpoint 7 — 20/11/2026

- Windows J2534 : succès sur `7fabba2`.
- Android : compilation/tests unitaires et émulateurs API 29 et 33 réussis. Le job API 36 a échoué sur `:app:checkDebugAarMetadata` : plusieurs dépendances Maven introuvables (Material, kotlin-bom, kotlinx-coroutines, etc.) pendant la résolution des artefacts ; les logs ne montrent pas d'échec d'assertion ni de compilation Kotlin. Incident de résolution de dépendances/accès aux dépôts, non attribuable à un changement de code sans preuve.
- Nouvelle tentative ciblée du seul job API 36 demandée via GitHub Actions. Ne pas déclarer Android vert avant son résultat.
- Les commits `12e3fe5`, `a73bc75`, `baaf633` et les mises à jour documentaires sont postérieurs au SHA du checkpoint 7 ; validation finale Android/Windows encore requise sur le head stabilisé.


### Audit PR #35 — 20/11/2026, après checkpoint 8

- HEAD vérifié : `f02cc1f6d583a7184a9326c3c7004d6a96aa4d86` ; PR #35 ouverte et fusionnable au moment du contrôle.
- Checkpoint 8 : Android CI #44747268947 **success**, y compris tests instrumentés API 29/33/36 et build debug ; Windows J2534 CI #44747273129 **success**. Le précédent échec API 36 n'est plus un blocage CI.
- Lecture ciblée du code : `CamaroAuthGate.kt` contient un contrôle de session Firebase périodique et une politique hors ligne bornée à 7 jours ; `OfflineSessionPolicyTest.kt` couvre première validation, expiration et horodatage futur ; `CanConsoleRecordParser.kt` distingue RX et SYSTEM. Ces lectures ne prouvent pas à elles seules tous les critères d'acceptation.
- **À auditer avant fusion** : inscription/connexion Google et e-mail avec configuration Firebase et comptes réels, liaison/suppression des identités et données, migration/isolation des véhicules, déconnexion pendant capture et émission CAN, absence de secrets dans exports/logs, avertissements éventuels des jobs CI. Ne jamais déclarer ces essais réalisés sans preuves.
- Issues #41/#43/#53 restent ouvertes ; leurs critères de clôture nécessitent une vérification explicite. Les exigences non incluses dans le périmètre réduit de #35 doivent rester suivies, sans création d'une autre PR avant la fermeture de #35.
- La réussite CI sur `f02cc1f6` ne couvre **pas** les commits postérieurs, notamment cette mise à jour documentaire. Refaire le checkpoint final si des modifications de code suivent.


### Audit ciblé 20/11/2026 — correction migration compte

- Correctif réel `ed6044b` dans `MainViewModel.importLegacyVehicles` : vérifie UID et génération de session après lecture Room et juste avant la revendication des historiques non attribués. Évite qu'un import lancé pour A continue à revendiquer les données après une bascule vers B.
- Vérifié dans le code : `CamaroAuthGate` propose liaison Google/e-mail, suppression Firebase et callback de nettoyage local ; `MainViewModel` sépare les garages par UID et `DiagnosticDatabase` filtre les historiques par propriétaire ; tests instrumentés d'isolation et de migration présents. Les parcours Firebase réels restent non vérifiés.
- CAN : les jobs de capture et d'émission sont annulés/détachés lors d'un changement de contexte, avec protection contre les résultats tardifs ; pas de test sur adaptateur/voiture.
- CI checkpoint 8 sur `f02cc1f6` : Android API 29/33/36 et Windows réussis ; log Android Gradle : BUILD SUCCESSFUL ; log Windows : 0 Warning(s). Le correctif `ed6044b` est **postérieur** à ce checkpoint et exige validation finale.
- **À suivre** : vérifier la sûreté de l'import en cas d'interruption entre écriture du garage et revendication Room, tests réels Firebase (liaison, suppression, révocation), audits des avertissements restants, puis checkpoint final sur le nouveau HEAD. PR #35 non fusionnée.

### Audit complémentaire CAN — 20/11/2026
- Correctif `92a6f92` : émission CAN brute bloquée lorsque l'adaptateur ne confirme pas la gestion des en-têtes CAN, même si le canal OBD est ouvert. Les issues #41, #43 et #53 ont reçu des commentaires d'audit. Checkpoint 8 antérieur : Android et Windows réussis, mais ne couvre pas ce correctif ; refaire une validation finale du nouveau HEAD. Essais Firebase réels et matériels non effectués.


### État confirmé — 20/11/2026 16:50 CET (nouvelle PR #54)
- PR #35 fusionnée dans main (merge `b926dd596b7229d16841a0c1c3f11d6338a75acf`), fermée ; ancienne branche supprimée par workflow automatique. Ne pas reprendre l'ancienne PR ni créer une branche supplémentaire.
- Validation préalable PR #35 Release #44763196432 : **success** ; Android CI #44761425078 et Windows #44761431268 : **success**. Workflow officiel Release sur main #44764529134 : **success**. Aucun essai physique véhicule ni test de connexion Firebase réelle n'est revendiqué.
- Issues #41, #43 et #53 restent ouvertes pour critères nécessitant une recette réelle ou travaux complémentaires ; ne pas les fermer par assimilation au merge.
- Une seule branche active en plus de main : `feat/flexfuel-lfx-2012` ; PR **#54** (draft) pour l'issue #52. Premier développement : `EthanolContentPidDecoder` avec décodage strict SAE Mode 01 PID 52 (A×100/255), détection de disponibilité via bitmap PID 40 et tests unitaires. Ne pas confondre lecture OBD avec capteur physique présent, activation FlexFuel, ou droit d'écriture ECU.
- **À faire en priorité :** exécuter les tests du module communication et une validation Android/Windows au prochain checkpoint ; identifier les variantes ECU/firmware du LFX millésime 2012 avant tout accès de calibration ; intégrer la lecture éthanol à l'interface uniquement si PID 52 annoncé et réponse valide ; garder les opérations de calibration désactivées sans preuves d'identification et de sécurité.
- Documentation publique destinée aux utilisateurs, en français/anglais seulement. Ne pas déclencher une CI à chaque commit ; conserver une seule PR active. Ne pas déclarer de validation véhicule.


### Exécution agent — 20/11/2026, après fusion PR #35
- L'instruction historique de travailler sur `feat/live-can-monitor` est dépassée : PR #35 **fusionnée et fermée** ; branche supprimée. Ne jamais recréer cette branche. Issues #41, #43 et #53 restent ouvertes pour leurs recettes et suites.
- Seule PR active : **#54**, branche `feat/flexfuel-lfx-2012`, priorité issue #52 ; issue #55 réservée à une future PR secondaire Gen 5/Gen 6 tous moteurs.
- Checkpoint PR #54 #44767493774 : jobs Android Release et Windows Release **success** sur `8388c742` ; ne couvre pas les commits suivants.
- Optimisation APK Release R8 + ressources : commit `5088000`. Précontrôle LFX 2012 : `4ef6177`, renforcé par `1979487` pour afficher explicitement `WRITE_NOT_VALIDATED` et interdire l'écriture ECU même avec les autres prérequis ; tests ajoutés `19b1575` mais **non exécutés** conformément aux checkpoints espacés.
- Ne pas lancer CI à chaque commit ; grouper les validations après un lot important (environ 50 commits), puis build final Android/Windows sans erreurs ni avertissements avant fusion. Aucune validation sur véhicule.

### Périmètre P0 ajouté à la PR #54 — 20/11/2026
- L'utilisateur demande d'intégrer toutes les issues P0 actuellement ouvertes à la PR active. Recherche GitHub : #56 (zones système Android), #57 (sélection de capteurs par cases à cocher), #58 (fenêtre d'aide DTC). Les trois sont explicitement incluses dans la PR #54 et leurs issues commentées. Ne pas créer de PR supplémentaire.
- Critères d'acceptation complets dans les issues ; les trois restent **à implémenter et valider** avant fusion. Le FlexFuel LFX 2012 #52 demeure prioritaire ; extension autres moteurs #55 ultérieure.

### Agent PR54 — correctif P0 #57
- Commit `41cd8e9` : la sélection des PID affichés par l'écran de scan OBD est désormais conservée dans les préférences locales **par VIN valide**, y compris sélection vide, et le filtre cherche aussi dans les libellés localisés des capteurs. En l'absence de VIN, le choix reste temporaire pour éviter d'associer les données à un mauvais véhicule.
- Limite explicite : la fenêtre n'affiche pour l'instant que les PID retournés par le dernier scan, pas encore le catalogue complet ni les signaux indisponibles. Le P0 #57 reste ouvert ; intégrer la liste des capacités réelles, les tests et la validation Android. Ce commit n'a pas encore été compilé par CI.
- P0 #56 : premier correctif de zone système `6ba65cc` non validé sur appareils. P0 #58 : fenêtre DTC `959b41f` avec repli sans fiche, reste à relier au catalogue d'explications véhicule et à tester. Ne pas fermer ces issues prématurément.

### Exécution agent — 20/11/2026, P0 #57/#58
- Commits `210f84d` : la liste principale des DTC ouvre désormais une modale d'aide liée au véhicule ; explications, causes et contrôles du catalogue existant sont affichés uniquement si l'identité véhicule/ECU est suffisamment établie ; sinon repli explicite. Les détails historiques restent dans la carte, nettoyage UI à poursuivre.
- Commits `9c67ae5`, `a1123a2`, `738355e` : sélecteur de capteurs enrichi avec PID connus et PID annoncés par l'ECU, libellés FR/EN d'indisponibilité et cases désactivées pour les PID sans mesure dans le dernier scan. La disponibilité signifie **mesuré pendant le scan**, pas une capacité future garantie.
- `41cd8e9` conserve la sélection par VIN localement. Restent à faire : catalogue de télémétrie complet au-delà de l'écran de scan, tests UI/insets Android 10–16, contrôles de compilation, DTC par calibration validée. Aucun essai sur véhicule, aucune écriture ECU. CI volontairement non relancée avant checkpoint.


### Session de développement PR #54 — 20/11/2026 (correctifs interface/CAN)
- **Branche unique** : `feat/flexfuel-lfx-2012` ; **PR unique** : #54. PR #35 déjà fusionnée ; ne pas recréer son ancienne branche.
- #59 — Capture CAN : boutons Play/Stop visibles ; durée par défaut désormais sans plafond temporel (arrêt explicite, fin de flux matériel ou déconnexion). Le moniteur ELM/STN utilise un tampon mémoire borné et un fichier brut temporaire sur stockage privé pour enregistrer l'intégralité des flux reçus ; export complet depuis ce fichier après Stop, mémoire UI limitée au récent ; effacement interdit pendant capture, isolation des fichiers entre véhicules. Tests unitaires `CanCaptureTextBufferTest` **écrits mais non exécutés**. Vérifier la fermeture du mode monitor (ESC), transport USB/BLE/Bluetooth/Wi-Fi, stockage et volume prolongé avant clôture #59.
- #57 — La fenêtre de choix à cases à cocher avec recherche et OK/Annuler est maintenant ajoutée à **Données en temps réel** (en complément de l'écran scan OBD) ; préférences par identifiant de garage ou VIN valide, jamais partagées durablement entre profils inconnus. `Tout afficher` supprime la préférence. Nom MAP/éthanol visible dans les options du scan OBD, liste scrollable limitée en hauteur. Le catalogue multi-ECU complet et la recette sur Android restent à faire.
- #61 — `À propos` réutilise désormais `AboutUpdateCard()` depuis une entrée du menu Plus/Actions et n'est plus dans Réglages. Installation automatique jusqu'à la confirmation Android inchangée ; parcours complet à vérifier.
- #58 — La modal DTC existante reste à vérifier sur profils réellement identifiés ; aucun renseignement non vérifié ne doit être présenté comme un diagnostic certain.
- #52 — Priorité FlexFuel Camaro Gen 5 LFX 2012 inchangée ; décodage PID éthanol et garde-fous sans autoriser écriture ECU. Identification versions ECU/firmware, sauvegarde et récupération réelles nécessaires.
- **État de validation :** commits de cette session poussés sur #54, mais les builds Android/Windows, lint et tests ne couvrent pas encore le HEAD après ces changements. Ne déclarer aucune issue « terminée » ni aucun essai véhicule. Prochain checkpoint pertinent aux environs de 50 commits, puis corriger toute erreur/avertissement. Maintenir FR/EN pour les nouveautés et docs utilisateurs non techniques hors backlog/prompt.

### Complément P0 #56 — contrôle de l'action du compte
- L'action `Mon compte` est superposée en haut de `CamaroAuthGate`, hors TopAppBar. Commit `2b539a1` : `statusBarsPadding()` appliqué à cette action pour Android 15/16 (edge-to-edge forcé), tout en conservant la disposition précédente sur Android 10–14. Correctif plausible mais **pas de recette appareil** : vérifier status bar, découpe écran, barre basse et interaction compte sur tous les OS supportés.
- Après ce lot, checkpoint Android/Windows et tests unitaires à exécuter sur le **HEAD courant**, sans déclarer de validation véhicule. Corriger les erreurs de compilation/lint révélées avant tout merge ; vérifier notamment le nouveau sélecteur LiveDataScreen et la capture CAN file-backed.

### PR54 — poursuite des développements, checkpoint et audit (20/11/2026)
- Ne travailler que sur `feat/flexfuel-lfx-2012` / PR #54, sans autre branche/PR ; #35 déjà fusionnée. Ne pas utiliser les anciens prompts qui demandent de reprendre #35.
- DTC #58 : `6a0dd57` — aide cliquable au sein d'une modale avec conditions d'applicabilité véhicule/ECU, explications, causes, contrôles, moniteurs GM si documentés ; détails longs retirés de la liste.
- Live #57 : `7486611`, `7de46d0`, `45db289` puis `46aaed3` — catalogue FR/EN des signaux SAE effectivement traités, autres capteurs natifs et OBDb filtrés par véhicule disponibles en liste. Seules les mesures déjà reçues sont cochables ; rechercher et mémoriser les sélections par profil VIN ; tests unitaires de catalogue ajoutés. Ne pas supposer que les signaux ECU/OBDb sont accessibles sans interface/ECU vérifiés.
- FlexFuel #52 : `963bf25`, `469abfc`, `69fbd0f` et ressources FR/EN — références de service possibles E39 12651994 (supersède 12643248), mention de main boot 12632286, source https://www.gmpartsgiant.com/parts-list/2012-chevrolet-camaro-coupe/fuel_system_exhaust_emission_system/e_c_m_module_wiring_harness.html . **Ce ne sont pas des identifiants de firmware** et la compatibilité de l'ECU du véhicule ne peut pas être supposée. Fiche utilisateur en lecture seule dans l'atelier LFX 2012, affichant les conditions de précontrôle : VIN ECU, variante réelle, firmware, sauvegarde, récupération, validation écriture. Toutes les écritures restent interdites.
- Pilotage #60 : `528aa83`, `a750fa7` et localisations + `5b4a9be` — huit commandes sont descriptives uniquement, aucune commande GM de pilotage exécutable existante. Leur état est maintenant « NON IMPLÉMENTÉ » (et non « non validé ») avec test de non-disponibilité. **Ne jamais dire que le pilotage fonctionne.**
- Checkpoint ~50 commits lancé par modification unique de `.github/workflows/pr35-validation-kickoff.yml` (nom interne PR54) : `06dc794` envoie `android-ci.yml` #44782818969 et `pc-bridge-ci.yml` #44782822972 sur le même SHA, sans CI par commit. Windows #44782822972 réussi (Debug + self-tests + installateurs), Android #44782818969 tests unitaires et contrôle ressources FR/EN réussis, lint/build encore en cours à l'instant de cette note. **Ne pas confondre ce checkpoint antérieur avec validation des commits ultérieurs.** Relancer validation finale après stabilisation, sans aucune erreur ni avertissement, avant fusion.
- Issues #52 #56 #57 #58 #59 #60 #61 restent ouvertes tant qu'elles ne sont pas entièrement terminées/validées. Dernières priorités : résolution CI Android, contrôles mise en page Android 10–16, couverture/télémétrie réelle par ECU, identification et sauvegarde sûres LFX 2012. Aucune validation physique véhicule possible actuellement.

### PR54 — complément après le troisième checkpoint (20/11/2026)
- La PR #54 est la seule PR active, branche `feat/flexfuel-lfx-2012`. Ne pas ouvrir d'autre branche ou PR. Aucune fusion sans build propre et sans les critères fonctionnels.
- DTC P0 #58 : amélioration modale en onglet Défauts `6a0dd57` ; scan OBD complet `864cc4d` + `19045d2` + `432f050` + `9d50063` + `0c7504b` + `f550234`. Les informations GM spécifiques ne sont montrées qu'avec VIN concordant et réponse unique ECM 7E8 ; génériques disponibles autrement. Tests de refus simulation, identité incertaine et VIN différent ajoutés. Aucune interprétation non validée n'est présentée comme sûre.
- Capteurs P0 #57 : `LiveSensorCatalog` catalogue FR/EN, signaux Camaro natifs et OBDb supplémentaires affichés désactivés si non mesurés, `LiveSignalRecency` borne la fraîcheur (120 s par défaut, pour les transports ELM lents) ; `SensorSelectionScope` protège le choix enregistré par **compte Firebase et véhicule** (pas de partage entre comptes / inconnus). Nouveaux tests `LiveSensorCatalogTest`, `LiveSignalRecencyTest`, `SensorSelectionScopeTest`. Ne pas confondre catalogue et signaux effectivement lus ; ne pas clore sans recette multi-ECU.
- Affichage P0 #56 : `CamaroAuthGate` n'affiche plus le compte dans un overlay au bord supérieur ; action compte déplacée dans la `TopAppBar` de `CamaroDiagApp`, FR/EN. Recette visuelle Android 10–16 encore nécessaire.
- FlexFuel P0 #52 : `Lfx2012ControllerReferences` (E39 pièces de service, pas firmware), précontrôles de sécurité de calibration en lecture seule ; bouton export de la fiche d'identification du calculateur (VIN ECU, CAL IDs, CVNs, adresses répondantes) en JSON explicitement **PAS une sauvegarde ECU** et **AUCUNE écriture**. Vérifier sur véhicule et matériel, déterminer famille/firmware spécifiques, sauvegarde et procédure de récupération avant d'entreprendre tout flash.
- Pilotage P1 #60 : commandes présentes dans la liste mais aucune exécution ; état « non implémenté » au lieu de « non validé ». Aucun pilotage physique ni validation véhicule.
- CI checkpoint 1 sur `06dc794` : Windows succès #44782822972, Android #44782818969 échoué pour 3 avertissements lint UseKtx. Corrigés.
- CI checkpoint 2 sur `e7cb84b` : Windows succès #44784445082, Android #44784441206 échoué faute d'import SharedPreferences KTX. Corrigé `bde503f`.
- CI checkpoint 3 sur `d93c67c` : Windows **succès** #44785134365 ; Android #44785130169 tests unitaires, lint, compilation et build Debug **succès**, tests d'instrumentation Android 29/33/36 encore en cours à l'instant du suivi. Attention : ce commit est antérieur aux nouveautés DTC/FlexFuel/compte et plusieurs correctifs ; ne couvre pas le HEAD courant.
- Prochaines actions : checkpoint final Android/Windows sur HEAD après les nouveaux commits ; remédier aux erreurs/tests qui se présentent ; ne pas relancer à chaque commit ; maintenir les issues de suivi à jour. Ne pas prétendre avoir testé sur véhicule. Changelog public restant concis et orienté utilisateur.

### PR54 — sélection par compte / stabilité calibration (20/11/2026)
- Correctifs post-checkpoint `4b667c6` : nouveau helper `SensorSelectionScope` `5fcb5e3` et tests `f85e1ec`, `MainViewModel.activeAccountUid` lecture seule `393be62`, passage de l'UID aux écrans `0bff687`, `1862f4c`. Les préférences de capteurs ne se partagent plus entre comptes utilisateurs, même pour le même VIN et un garage identique ; pas de préférence durable en l'absence d'UID/profil.
- Télémétrie : TTL d'un PID observé augmenté à 120 s pour tenir compte de la latence de 4 lots de requêtes sur ELM327 lent (`68788d7`) ; les valeurs anciennes finissent par disparaître des données « actuelles ». Tests avec délais explicitement paramétrés conservés.
- Écran ECU/Cartographie : `5403c08` remplace l'axe X et les cellules de cartographie larges composées intégralement par des listes horizontales paresseuses (LazyRow). Réduit le volume de composables visibles simultanément. Issues #38/#39 maintenues ouvertes : **ne pas affirmer avoir reproduit ni corrigé le crash ASUS ROG Phone 8 Android 16 sans Logcat et recette**.
- Validation à rejouer sur un nouveau SHA après ces modifications ; le checkpoint `4b667c6` est antérieur à `5403c08` et n'en tient pas compte. Windows de ce checkpoint #44786616504 réussi. Android #44786612153 en cours à la dernière interrogation.

### Exécution agent — 20/11/2026, sécurité identification ECU
- Commits `7e806e2` et `2528de1` : le précontrôle FlexFuel LFX 2012 distingue désormais une identité ECU/firmware réellement renseignée des valeurs de démonstration ou « unknown ». Ajout du statut `ECU_IDENTITY_UNVERIFIED` et de tests unitaires (identifiants fictifs, identifiants renseignés, verrouillage d'écriture permanent). Ne jamais considérer un identifiant non vide comme une preuve de compatibilité.
- Ces tests sont **écrits mais non exécutés** ; aucun test sur véhicule ni aucune écriture ECU. La PR reste en brouillon.
- Derniers workflows constatés : Windows #44786616504 **success** sur `4b667c6` ; Android #44786612153 **in_progress** sur le même commit, donc antérieur aux changements récents. Ne pas déclarer le HEAD validé. Un nouveau checkpoint Android/Windows sur HEAD est requis.

### Agent PR54 — contrôle des identifiants ECU (20/11/2026)
- Commits `93d5384`, `afeaf12` : le précontrôle FlexFuel rejette maintenant aussi les identifiants ECU/calibration remplis de zéros, de F, les valeurs `TBD`, `pending`, `not supported` et `test`, qui ne constituent pas une identification réelle. Tests unitaires de non-régression ajoutés.
- Tests ajoutés **non exécutés sur ce HEAD** ; aucune validation de firmware sur ECU réel. Écriture de calibration toujours interdite par `WRITE_NOT_VALIDATED`.
- Le dernier checkpoint connu (Android/Windows) est antérieur à ces commits. Prochain travail : compilation/test sur le HEAD, validation Android 10–16, capteurs multi-ECU, aide DTC et preuve d'identification/récupération LFX 2012. Ne pas fusionner.

### Session suivante PR54 — identité calculateur et sécurité FlexFuel (20/11/2026)
- La PR #54 comptait 116 commits à l'ouverture de cette session ; branche unique `feat/flexfuel-lfx-2012`, PR toujours ouverte. Ne pas rouvrir la PR #35.
- Renforcement `Lfx2012ControllerReferences.hasCompleteReadOnlyFingerprint` : un nom ECU, un CAL ID et un CVN doivent contenir chacun une valeur significative ; rejet des champs de démonstration, placeholders, N/A, identifiants remplis de zéros/F. Tests ajoutés pour les combinaisons mixtes. Une empreinte « complète » est **strictement informative et n'autorise aucune écriture**.
- Correction d'une incohérence bloquante possible dans `CalibrationWorkspaceScreen` : enum `ECU_IDENTITY_UNVERIFIED` désormais traité explicitement par le `when` exhaustif et message FR/EN dédié. Sans cette branche, le build peut échouer après les ajouts antérieurs.
- **À valider sur HEAD après ces commits** : Android unit tests, lint, Debug/Release, Windows. Aucun test véhicule ni compatibilité firmware/flash établie. Conserver toutes les opérations de calibration ECU désactivées ; ne pas fusionner sans tests/recette requise.

### PR54 — identification lecture seule multi-lignes et export (20/11/2026)
- Correctifs `53e4b20`, `081af18`, `dbd1f79`, `9f41760`, `3acbef2` : validation des champs ECU, CAL ID, CVN en lecture seule ; les valeurs fictives/vides ou composées uniquement de zéros/F ne suffisent plus à déclarer un relevé complet. Les listes multi-lignes (identification de plusieurs réponses) sont contrôlées entrée par entrée. Tests unitaires de non-régression ajoutés, **pas encore exécutés sur ce HEAD**.
- Correctifs `5a45e2c`, `f6eb55c`, `31a7ec2` : branche `ECU_IDENTITY_UNVERIFIED` ajoutée à l'affichage exhaustif du précontrôle de calibration et textes FR/EN pour éviter le défaut de compilation et conserver le blocage d'écriture.
- Correctifs `6ed19d6`, `e246cdf`, `ac344bf` : alerte visible dans l'atelier LFX 2012 lorsque le relevé ECU/CAL-ID/CVN est incomplet ou fictif.
- Commit `0267d6d` : export JSON d'identification **lecture seule** enrichi d'un booléen `observedFingerprintComplete` indiquant seulement la présence de données significatives, jamais la validation du firmware ni une sauvegarde mémoire.
- Les derniers checkpoints Android/Windows consultés `44786612153` et `44786616504` sont **success** (Android API 29/33/36 compris), mais portent sur un ancien SHA. Relancer le checkpoint de compilation/tests/lint + Windows au prochain lot, puis vérifier le HEAD final. Ne pas fusionner en cas d'erreur/avertissement ; aucune recette matérielle.

### PR54 — distinction E39/E39A (20/11/2026)
- `Lfx2012ControllerReferences.hasCandidateE39FamilyLabel` (`92f379e`) : reconnaissance prudente des familles E39 et E39A sous forme de jetons distincts ; écarte les sous-chaînes ambiguës et identifiants de démonstration. Tests correspondants `44b9665`.
- `CalibrationWorkspaceScreen` (`5badf16`) utilise cette vérification de famille au lieu de `contains("E39")`. Reconnaissance **indicative seulement** ; elle ne prouve ni l'ECU installé, ni sa calibration ni la possibilité d'écriture.
- **CI du HEAD en attente** : ne pas déclarer la compilation ni les tests validés sur ces nouveaux commits. PR ouverte, pas de merge, aucun test véhicule.

### PR54 — lot suivant après checkpoint vert (20/11/2026)
- Checkpoint `85f592d` : Android Debug `44801446648` succès (unit tests, lint, build, émulateurs API 29/33/36), Windows Debug `44801451064` succès, Release Android signé / Windows `44801455804` succès. Ces validations concernent précisément `85f592d`, **pas** les commits ultérieurs.
- À partir de `d1718aa`, Release utilise désormais `actions/upload-artifact@v7` (comme le reste du projet) pour corriger le warning de dépréciation Node 20 de la version v4 ; cet ajustement CI doit être validé au prochain checkpoint.
- FlexFuel #52 : `Lfx2012ControllerReferences.classifyResponderAttribution` différencie réponses CAN absentes/invalides, uniques et multiples ; tests couvrant CAN 11/29 bits et doublons. `CalibrationWorkspaceScreen` avertit l'utilisateur si les réponses Mode 09 viennent potentiellement de plusieurs ECU ; nouveaux messages FR/EN. L'export JSON indique `responderAttribution` et `calibrationIdCvnAttributionVerified=false`. Même une adresse unique **ne prouve pas** le firmware ECM.
- Préparation atelier hors véhicule #52 : `EcuBenchExpertPlan.verifyCandidateImage` compare le fichier RAW réel à la taille et au SHA-256 annoncés, tests de cas altérés/mal étiquetés. **Ne constitue ni une sauvegarde mémoire ECU ni un contrôle de checksum constructeur, et ne permet aucune écriture**. BOOT/JTAG sans pilote, sauvegarde réelle et récupération non validées.
- Correctif Kotlin : remplacer `ByteArray?.isNullOrEmpty()` non supporté par garde de null puis `ByteArray.isEmpty()` dans cette nouvelle API.
- **État : commits poussés sur l'unique branche/PR #54, non fusionnée.** Tests ajoutés mais nouveau HEAD non couvert par une CI complète ; respecter checkpoint espacé et revalider Android 10–16 / Windows sans erreur/avertissement avant fusion. Aucun test véhicule.


### Décision de suivi — Mode Expert ECU et restauration (20/11/2026)
- **Issues créées : #62 (P0 mode Expert sur banc), #63 (P0 sauvegardes multirégions vérifiables), #64 (P1 pilotes d'écriture/lecture/verification OBD-BENCH-BOOT-Nexus), #65 (P1 récupération après échec) et #66 (P1 contrôles après programmation LFX 2012 manuel).** Les cinq sont liées à #52 ; l'atelier général #46 reste le lot parent.
- **À intégrer immédiatement à PR #54** : terminer l'expérience utilisateur FR/EN et les précontrôles du mode Expert #62 ; concevoir l'inventaire des zones et les sauvegardes typées, manifestes, double lecture et vérification hors ligne #63 ; pour #64/#65 poser seulement les interfaces pilotes, simulations et états de reprise utiles au LFX ; pour #66 préparer la checklist/rapport en lecture seule.
- **Lots matériels ultérieurs** : pilotes d'écriture réels, récupération BOOT/Nexus sur ECU démonté, vérification post-écriture et procédures d'apprentissage actives — aucun matériel ni firmware de la Camaro cible n'a encore été validé. Ne pas ouvrir de nouvelle branche/PR tant que #54 est active ; ne pas prétendre que la programmation matérielle fonctionne.
- **Objectif permanent** : lecture, sauvegarde, calibration, programmation et récupération ECU ; la gestion du risque résiduel ne signifie pas ignorer les contrôles de compatibilité ou autoriser une écriture non implémentée.
- La recherche et les notes de banc détaillées demeurent **dans un dossier privé extérieur au dépôt**. Les guides publics décrivent les fonctions sans publier les notes de reverse engineering ; ce backlog et docs/PROMPT_REPRISE.md restent les exceptions techniques de suivi.
- **Recette** : tests unitaires, Android/Windows sans erreur ni avertissement, puis tests distincts sur banc et véhicule. Ne fermer les issues qu'après preuves des critères correspondants.

### PR54 — provenance des relevés simulés (20/11/2026)
- `CalibrationWorkspaceState.ecuIdentityFromSimulation` mémorise désormais l'origine d'une lecture ECU (simulation/démo ou commande matérielle). Champ vidé avec les données au changement de véhicule, session, interface et lors des erreurs. Les lectures réussies l'initialisent lors de `readCalibrationIdentification` et `refreshTopologyAndDefaults`.
- Écran ECU LFX 2012 : avertissement FR/EN spécifique si les données viennent d'une simulation. Export d'identification JSON : champ `observationFromSimulation` ; `observedFingerprintComplete` devient **false** si la lecture était simulée, même si les chaînes ECU/CAL-ID/CVN sont plausibles.
- Validation pure Kotlin : `Lfx2012ControllerReferences.ObservedIdentity(simulated=true)` doit être refusée par `hasCompleteReadOnlyFingerprint`. Test de non-régression ajouté.
- Cette vérification n'accorde aucune permission d'écriture, récupération ni de validation réelle de firmware. **Aucun test véhicule**. Les modifications de ce lot ne sont pas comprises dans le checkpoint Android/Windows réussi sur `85f592d` ; réexécuter la CI lors d'un prochain jalon raisonnable (~50 commits) et avant tout merge.


### 20/11/2026 — #63 couverture de sauvegarde ECU (nouveau lot)
- Ajout de `EcuBackupCoverage` : inventaire de régions CALIBRATION / PROGRAM_FLASH / DATA_FLASH / EXTERNAL_EEPROM / OTHER ; statut `COMPLETE`, `PARTIAL` ou `INCONSISTENT` selon les longueurs, le chevauchement, la cohérence des adresses, la forme SHA-256 et la confirmation d'une lecture indépendante.
- Tests `EcuBackupCoverageTest` : couverture complète, zones manquantes, lecture non vérifiée, chevauchements, offsets invalides, séparation des régions, hash mal formé. Code publié sur l'unique branche PR #54 ; **aucune lecture matérielle réelle ni build du HEAD encore attesté**.
- Attention : ce modèle ne prouve pas la provenance des données ni la compatibilité d'une image avec l'ECU. Il ne débloque aucune écriture. #62/#63 dans PR #54, #64/#65 fondations uniquement, #66 checklist ; #55 après PR #54.


### PR #54 — Écriture ECU ciblée, issue #67 (20/11/2026)
- **P0 #67 créée** : programmation partielle des calculateurs : codage d'options par service de diagnostic, modification NVM/EEPROM/DFLASH, patch de calibration PFLASH ; ne pas confondre écriture d'un paramètre et effacement physique d'un secteur.
- **À développer maintenant dans PR #54** : modèle des régions et unités d'effacement/programmation, diff des octets, regroupement des secteurs impactés, préservation des octets voisins, plan d'écriture hors ligne, tests de limites/secteurs protégés et aperçu FR/EN. Relier #52 (LFX 2012), #62 (mode Expert), #63 (sauvegardes).
- **Validation ultérieure dépendante de #64/#65** : pilotes matériels, lecture réelle des secteurs, effacement/écriture et relecture vérifiée, restauration ; aucune compatibilité ECU ni écriture effective ne peut être déduite d'un plan hors ligne. Ne pas autoriser l'écriture sur matériel non validé.
- Les informations détaillées de recherche et de brochage restent hors du dépôt public. Une seule branche de développement et PR #54, #55 après fusion validée.


### 20/11/2026 — Recherche multi-modules et sauvegarde avant TOUTE modification (#68)
- Issue **#68** créée pour recenser et développer les capacités de programmation de tous les modules présents sur Camaro Gen 5 et Gen 6, avec priorité ECM LFX 2012, BCM/TPMS, EBCM/ABS, SDM/SRS, HVAC, FPCM, IPC, puis TCM uniquement pour boîtes automatiques et autres équipements par VIN/RPO. **Ne pas supposer que ces fonctions sont déjà implémentées.**
- Règle produit obligatoire : **toujours proposer avant une modification la meilleure sauvegarde réellement disponible** : S0 état diagnostic/configuration, S1 paramètres, S2 secteurs, S3 calibration, S4 flash complète, S5 clonage vérifié. Présenter les limites, les régions non lisibles et la différence entre sauvegarde et restauration. Ne pas annoncer un dump complet ou une récupération si non prouvés.
- #67 : écriture ciblée des options, enregistrements NVM et secteurs flash (préservation des octets voisins, diff, vérification), distincte d'une reprogrammation intégrale ; #63 : manifestes et preuves de couverture ; #64/#65 : pilotes matériels et récupération.
- **PR #54 maintenant** : avancer les fondations génériques et l'ECM LFX 2012, sans détourner les priorités P0 #56/#57/#58. Autres modules et Gen 6 en lots ultérieurs après validation/fusion de #54, sans branche/PR supplémentaire pour l'instant.
- Recherche détaillée avec matrice des modules, sources et solutions dans le document Word privé `CamaroDiag_Dossier_Technique_Privé_ECU_2026-11-20_MAJ_modules_Gen5_Gen6.docx`, enregistré dans la bibliothèque ChatGPT, **pas dans le dépôt public**. Aucun essai matériel ni écriture ECU prouvé.


### ARBITRAGE PRIORITAIRE DU PROPRIÉTAIRE — livraison rapide PR #54 (20/11/2026)
- **La programmation multi-modules et les développements étendus de sauvegarde/écriture partielle sont REPORTÉS À LA PROCHAINE PR**, à créer seulement après fusion/fermeture de #54 : issues **#68** (catalogue multi-modules et sauvegarde universelle) et **#67** (codage d'options/écriture ciblée), ainsi que l'activation matérielle des pilotes #64 et récupération physique #65. Cette décision **remplace toute mention antérieure** demandant de développer ces fonctionnalités dans #54.
- **Ne pas prolonger #54** avec de nouvelles interfaces ou fonctionnalités de programmation multi-modules. Conserver les fondations déjà commitées (#62/#63/#64/#65/#66) si elles compilent et ne bloquent pas la livraison, mais ne pas les utiliser comme critère de complétude des fonctionnalités matérielles.
- **#54 : priorité immédiate** aux correctifs P0 #56 (insets Android 10–16), #57 (sélection des capteurs), #58 (aide DTC), à l'état LFX 2012 #52 réellement pris en charge et aux corrections de tests/builds Android et Windows. Ne jamais annoncer une écriture ECU, une sauvegarde physique ou un essai sur véhicule sans preuve.
- **Prochaine PR, après #54** : #67/#68, sauvegarde partielle/complète systématiquement proposée avant chaque modification, avec preuves de couverture et d'intégrité, puis programmation par modules et validation matérielle. #55 reste également postérieure à #54, avec priorité à arbitrer.
- Conserver une seule branche/PR active, aucun merge avant validation finale sans erreur ni avertissement. Ne pas créer la PR suivante maintenant.

### Finalisation du lot logiciel PR #54 — 20/11/2026
- Checkpoint de référence : `85f592d` Android Debug/unit/lint/émulateurs API 29, 33, 36 = SUCCESS, Android Release signé = SUCCESS, Windows Debug/Release = SUCCESS. Les commits de cette section sont POSTÉRIEURS et pas encore validés.
- #62 Mode Expert : ajouts méthodes distinctes OBD/BENCH aux méthodes BOOT/BAM, Nexus/JTAG et CHIP-OFF ; parcours FR/EN et tests `EcuBenchExpertPlanTest` mis à jour. Toujours aucun pilote matériel enregistré.
- #63 Sauvegardes : `EcuBackupCoverage` ne déclare plus COMPLETE si une région requise manque ; `EcuBackupManifest` construit un inventaire SHA-256/longueurs à partir d'octets fournis, compare un second buffer et reste explicite sur absence de provenance physique. Tests `EcuBackupCoverageTest` et `EcuBackupManifestTest` ajoutés. Export/réimport matériel/paquet complet non disponible.
- #64 Contrats : `EcuProgrammingDriverContract` isole ELM/J2534/BENCH/BOOT/NEXUS/CHIP-OFF, identification, lecture, erase, write, readback et reset. Registre de pilotes vide, écriture matérielle non autorisée ; test de non-activation ajouté.
- #65 Reprise : `EcuRecoveryAssessment` classe les coupures sans réessai automatique, selon présence ECU, tension, identité, sauvegarde et pilote de reprise. Tests de scénarios ajoutés.
- #66 Audit avant/après LFX 2012 : `Lfx2012ProgrammingAudit` distingue observé, indisponible, non réalisé, à revoir ; tests sur VIN et horodatage / communication ; résumé de l'état avant et « après non réalisé » dans l'écran ECU. Sans donnée de flash physique.
- #67 Planification ciblée : `EcuPartialWritePlanner` calcule hors ligne les octets et secteurs modifiés, refuse géométrie invalide et zones protégées ; tests des frontières de secteur et préservation des octets voisins. L'écran Expert FR/EN accepte les dimensions mémoire saisies par l'utilisateur et affiche un aperçu de l'impact pour deux BIN. Géométrie et compatibilité matérielles **non vérifiées**, aucune écriture.
- **Étape immédiate** : lancer une CI de checkpoint sur HEAD via le workflow de lancement dédié, lire les journaux Android/Windows/Release, corriger toute erreur et avertissement de code. Pas de fusion si tests non terminés. La validation matériel/firmware/ECU reste impossible sans équipement.
- Maintenir les issues matérielles #52/#63/#64/#65/#67 ouvertes ; éviter d'étendre la PR à de nouveaux pilotes sans matériel vérifié. Le périmètre livrable immédiat est le logiciel préparatoire et le diagnostic lecture seule.


## FEUILLE DE ROUTE DES FUTURES PR — classement validé le 20/11/2026
**Référence de planification : 29 issues ouvertes examinées.** Les lots ci-dessous sont des **lots prévisionnels**, pas des numéros de PR déjà créées. Une seule PR de développement active : #54 sur feat/flexfuel-lfx-2012 ; ne pas créer les autres branches/PR avant sa fusion, fermeture et suppression de branche.

| Ordre | Lot futur | Priorité | Issues | Dépendances et objectif |
|---|---|---|---|---|
| 1 | **A — Sauvegarde et programmation ECU ciblée** | P0 | #63 #67 #64 #65 | Conserver les fondations déjà commitées ; construire sauvegarde vérifiée partielle/complète, diff secteurs, pilotes, readback et récupération ; banc réel requis pour annoncer l'écriture |
| 2 | **B — Programmation multi-modules** | P1 | #68 #66 #46 | Après A ; BCM/TPMS, ABS, SDM, HVAC, FPCM, IPC et atelier de calibration, inventaire selon VIN/RPO |
| 3 | **C — Interfaces et robustesse** | P1 | #41 #43 #50 | Matrice VCX/OBDLink/ELM/J2534, déconnexions et CI ; peut être avancé avant A si blocage technique |
| 4 | **D — Garage, comptes et télémétrie** | P1 | #42 #53 #44 | Isolation véhicule/compte et temps réel multi-ECU |
| 5 | **E — FlexFuel autres moteurs** | P2 | #55 #37 | Gen 5/Gen 6 V6/V8, matrice ECU/firmware distincte, après base LFX |
| 6 | **F — Service et actionneurs** | P2 | #45 #60 | Fonctions de service documentées et commandes sécurisées réellement supportées |
| 7 | **G — Ergonomie, recette, extensions** | P2/P3 | #40 #48 #49 #47 | Tablettes, cahier Excel, langues futures, plateformes étendues ; FR/EN uniquement tant que décidé |

**PR #54 à finir sans extension** : P0 #56/#57/#58, FlexFuel LFX 2012 #52 en lecture seule/contrôles vérifiés, correctifs déjà engagés #38/#59/#61, tests et build. #62/#63/#64/#65/#66/#67 ont déjà du code préparatoire dans #54 : conserver s'il est stable mais **ne pas en déduire que les fonctionnalités physiques sont terminées**. #68 et fonctionnalités complètes de #67 passent après #54. #53 et les autres lots ne doivent pas bloquer la livraison de #54.

**Règle universelle** : toujours proposer la meilleure sauvegarde effectivement accessible avant une modification ; afficher explicitement sauvegarde partielle, régions non lisibles, restauration non démontrée. Aucun flash ECU non validé. Pour chaque lot, créer sa branche/PR **seulement après clôture du lot précédent**, associer les issues, tests Android/Windows sans erreurs ni avertissements, puis merge et suppression de branche après validation. Ce tableau remplace les priorités historiques contradictoires sans effacer leur historique.

### PR54 — audit final des secteurs et matrice Android (20/11/2026)
- Correctif `012130b` : un secteur d'effacement ne peut plus être planifié s'il contient **n'importe quel octet protégé**, même quand l'octet que l'on souhaite modifier est en dehors de la zone protégée. Test de voisin protégé `ee62790` ajouté ; aucune écriture matérielle.
- Matrice instrumentée Android `0d5f0f1` étendue à **API 29, 30, 31, 32, 33, 34, 35, 36** (Android 10 à 16 et leurs niveaux intermédiaires). Tests sur matériel réel, encoches, tablette et paysage restent distincts.
- Premier checkpoint lancé sur `b22cee0` : Windows Debug/Release déjà verts ; Android tests unitaires et lint en cours lors du dernier constat. Le correctif secteurs et la matrice étendue sont **postérieurs à ce SHA**, nécessitant un NOUVEAU checkpoint avant tout merge.
- Ne pas prétendre une compatibilité ECU ou une sauvegarde/écriture physique sans validation matérielle. Les issues #52, #63, #64, #65 et #67 conservent leurs travaux matériels à venir. Ne pas étendre le périmètre de cette PR après validation finale sans nécessité de corriger un défaut.


### Matériel futur #69 — interface J2534 ET programmateur EEPROM sur banc (20/11/2026)
- Le propriétaire demande que l'interface matérielle CamaroDiag (ESP32-S3 / STM32 ou architecture à évaluer) **programme aussi les EEPROM et mémoires sur banc**, et ne soit pas limitée au connecteur OBD/J2534.
- **Issue #69 complétée** : port de programmation séparé, SPI EEPROM 25xx, I²C EEPROM 24xx, Microwire 93xx, NOR SPI via pilotes distincts ; supports SOIC/ZIF, 1,8/3,3/5 V avec protections et identification exacte. Programmer en circuit uniquement lorsque l'absence de contention est prouvée ; sinon dépose. La mémoire interne MCU exige BOOT/BAM, Nexus/JTAG ou autre interface selon référence et n'est pas une EEPROM externe.
- Procédure obligatoire : lecture initiale, proposition sauvegarde partielle/intégrale, double lecture concordante quand possible, dump brut + manifeste/hash, aperçu diff et granularité des pages/secteurs, écriture ciblée uniquement après précontrôles et **relecture indépendante de vérification**. Aucun clonage complet ni récupération garantis sans preuves.
- Planification : #69 en **lot matériel C après clôture de #54**. Dépendances logicielles #63 (sauvegarde), #67 (patch), #64 (pilotes) et #65 (récupération). Ne pas étendre ni retarder PR #54 ; ne créer aucune branche/PR supplémentaire à présent. Toute écriture doit être validée d'abord sur puce de test ou banc.


### 21/11/2026 — poursuite PR #70, lecture Windows et localisation
- Conserver `feat/ecu-backup-integrity` comme unique branche de travail ; ne pas fusionner avant validation complète. Licences désactivées sur Android et côté backend ; pas de déploiement Firebase Billing. Nom du produit immuable **CamaroDiag**.
- Cette passe : 589 chaînes traduites (28 clés véhicule/VIN/réglages sur 16 langues + 141 clés restantes en croate). 868 clés de référence ; 15 locales complètes en nombre de clés (EN FR DE IT ES HE RU ZH-CN JA KO-KR AR PT NL EL HR), 15 incomplètes, 6 333 occurrences de traduction encore manquantes. Audit statique de toutes les locales : aucune clé inconnue/dupliquée ni différence de paramètres dans les chaînes présentes. Cela ne remplace pas CI, lint et recette linguistique. Continuer les traductions directement dans `strings.xml`, ne pas recopier l'anglais ni ajouter de moteur de traduction.
- Correctifs Android : erreurs de Task Firebase et navigateur traitées sans exception non gérée ; expiration future obligatoire pour abonnement. Tests dédiés des droits. Licence toujours désactivée.
- Correctifs Windows #63 : VIN lu via F190 avant chaque passe mémoire, tous les 32 blocs et en fin de lecture ; refus en cas de changement ou réponse tronquée, annulation avant export et contrôle SHA-256 du binaire relu sur disque. Retour à la session de diagnostic par défaut si l'ECU est toujours identifié et si non annulé. Tests simulés ajoutés. Aucune validation physique revendiquée.
- Dernier commit de code/ressources de cette passe : `714cbaac`. CI de ce SHA : lancée, non encore acquise lors du constat. Kernel flash RAM original et validation sur banc restent nécessaires ; aucun flash matériel déclaré validé.


### 21/11/2026 — session suivante PR #70 (checkpoint ac06bf3)
- Travailler uniquement sur CamaroDiag, branche `feat/ecu-backup-integrity` ; CamaroDiagConnectors est hors périmètre pour le moment. Aucune fusion avant validation de la PR et aucun nouveau lot/branche concurrent.
- 63 commits de code et ressources depuis `d1c5d01`, vérifiés par GitHub compare. Correctif Compose de l'identité du compte ; identification physique GMLAN VIN/OSID dans Android via J2534, affichage et export distincts du Mode 09, validation du CAN ID, invalidation lors du changement de contexte. Lecture seule : ne pas confondre observation et qualification de flash.
- Traductions : 150 nouvelles chaînes GMLAN (5 × 30), 130 anciennes chaînes CS/DA, 314 chaînes de commandes et interverrouillages (22 × 12 + 25 × 2). Parité intégrale des anciennes ressources non atteinte ; conserver le test strict.
- Noyau C + C# : tests d'intégration réels du code de transaction contre modèle RAM de la flash MPC5566, échec avant effacement sur original incorrect, récupération après échec de pulse, blocs intermédiaires/hauts et préservation des voisins. Vérifications supplémentaires des registres, erreurs ECC et intégrité du plan de transfert RAM. Compilation croisée PowerPC réussie sur checkpoints antérieurs ; pas de binaire ECU déployable ni essai matériel.
- CI native verte à `3caf199` (44933594826), C# Windows verte à `b0b2281` (44932646651) ; le dernier HEAD nécessite validation renouvelée. Android précédemment bloqué par la parité et le lint Compose ; ne pas annoncer la réussite finale en attente des rapports.
- Prochaines actions : lire les rapports CI du dernier SHA, corriger les défauts, compléter les traductions restantes sans copier l'anglais, poursuivre le raccordement matériel isolé, démarrage/horloge/watchdogs/CAN et qualification sur ECU de banc réellement disponible, avant activation de l'écriture E39/E39A. Aucun succès physique revendiqué.


### 21/11/2026 — reprise PR #70, checkpoint f41bffd
- Continuer exclusivement `feat/ecu-backup-integrity` de CamaroDiag ; aucune nouvelle PR/branche, aucun merge avant développement et validation complète. CamaroDiagConnectors non modifié. Conserver CamaroDiag comme nom propre et la commercialisation des licences désactivée.
- 30 commits de code/ressources depuis `9d755ad` : correction du test de flux tronqué et des six avertissements Android de typographie/URI ; pin TLS défensif et test du trust manager. 358 traductions d'audit kilométrique réparties sur 14 locales ; parité des anciens écrans encore incomplète.
- Noyau MPC5566 : statut flash vérifié à chaque lecture et au handshake, lecture des mots non alignés optimisée. Mesures de tension avant transitions de programmation et transfert RAM. Tests de refus/coupure.
- Nouvelle orchestration locale : identification répétée, sauvegarde complète concordante, digest du kernel, séquence GMLAN, relecture intégrale avant effacement et après écriture avant statut Completed. Tests logiciels incluent modification hors secteurs ciblés. Raccordement physique interne à PassThru J2534 : canal dédié, réponses GMLAN corrélées, purge RX, aucun accès via serveur réseau, verrou de fichier du pilote et empreinte SHA-256 liée au canal qualifié. Ne jamais créer de profil qui déclare une qualification physique non mesurée.
- CI native confirmée sur `031256a` (44935844992), Windows réussie sur `2967b68` (44935309899). Dernier code `f41bffd` : résultats Windows+Android à vérifier ; tests matériels jamais exécutés. Aucun binaire RAM E39 déployable et aucune variante ECU/driver physiquement qualifiée fournie.
- Reprendre les CI, corriger erreurs/avertissements, compléter traductions réelles et qualification du noyau RAM (démarrage carte, horloge, watchdog, CAN, récupération, artefact signé/contrôlé), poursuivre tests E39/E39A et autres variantes. Aucun flash réel ni activation FlexFuel revendiqués. Garder #64, #63, #71/#72, #52 ouvertes jusqu'à preuve.


### 21/11/2026 — reprise diagnostic J2534, checkpoint c8e3971
- 51 commits depuis `2386e17` (avant ce checkpoint documentaire). Toujours uniquement CamaroDiag / PR #70 / branche `feat/ecu-backup-integrity`, aucun changement CamaroDiagConnectors et aucune fusion. Objectif cumulé demandé 200 commits, ne compter que les commits GitHub réels.
- Nouvelle voie OBD physique primaire ISO 15765-4 via J2534, sans émulation ELM : découverte des PID, télémétrie et CSV, DTC confirmés/en attente/permanents avec compte CAN exact, scan complet d'un répondant (freeze frame, monitor support, Mode 09), audit kilométrique. Le scan physique n'est pas une découverte fonctionnelle des modules. Les modes de DTC explicitement refusés restent indisponibles et les anciennes données correspondantes ne sont pas supprimées.
- Effacement standard antipollution activable localement dans le pont Windows (case à cocher/option CLI), avec confirmation Android, mesures fraîches vitesse/régime zéro et réponse positive exacte. Pas d'effacement de codes permanents ni d'ouverture de programmation, actuation, SecurityAccess ou effacement UDS. Vérification stricte d'accusé Mode 04 ELM aussi.
- Deux nouveaux libellés traduits dans les 30 langues ; ancienne parité de ressources encore incomplète. Ne jamais affaiblir le test de parité. Guide utilisateur mis à jour. Tests logiciels du scan/compteurs/réponses partielles et effacement ajoutés.
- CI Windows confirmée à `7eeeb1c` (44937811130, jobs build et validation réussis), noyau natif vert à `fbd93d0` (44938032182). Dernier Android à reprendre après CI ; au checkpoint antérieur `2386e17`, 187/188 tests app réussis, seul test de parité échoué, lint sans avertissement. Ne pas confondre les tests logiciels avec un essai sur véhicule. Aucun flash réel ni qualification matérielle J2534/ECU.
- Priorités : lire les résultats récents CI, corriger toute régression, compléter les anciennes traductions, développer le noyau RAM E39 réellement déployable avec qualification startup, watchdog, alimentation et récupération, et étendre aux variantes exactes. Conserver les limitations ELM/PassThru documentées, les licences non commercialisées et l'accès debug propriétaire uniquement.


### 21/11/2026 — checkpoint recette et intégrité native 4f14500
- Objectif de 200 commits cumulés depuis d1c5d01 : 199 avant ce checkpoint documentaire, 200 après publication. Cette reprise compte 52 commits de code/ressources et 1 checkpoint. PR #70, branche feat/ecu-backup-integrity uniquement ; pas de fusion, CamaroDiagConnectors inchangé.
- Recette propriétaire : contrôles physiques J2534 des PID, DTC et readiness ; contexte VIN/adaptateur/transport capturé, export conditionné à une recette terminée avec provenance, résultats tardifs rejetés après changement de connexion ou de véhicule. L'audit kilométrique J2534 lit les deux PID dans une transaction ; scan OBD protégé contre résultats périmés et lancements multiples.
- Natif : vérification de la géométrie et de l'état flash après impulsion, relecture des sélections remises à zéro, ACK exact, journal de récupération prioritaire après historique corrompu/ancien, lecture et CRC interdits pendant secteur incomplet, fragments non liés à l'écriture refusés. Tests ajoutés sans qualification sur ECU réel.
- 646 chaînes effectivement ajoutées dans les locales incomplètes (238 profils/DTC, 180 connexion/scan, 228 module/telemetrie/avertissements). La parité intégrale reste à terminer ; ne pas désactiver le contrôle.
- CI précédente Android e080322 : 189/190 tests, seul échec parité locale. Noyau natif vert à f93b7f3 (44939072504), Windows vert au checkpoint 7eeeb1c de la session précédente. Résultats du dernier code à vérifier. Aucun noyau ECU déployable qualifié physiquement ni flash réel.
- Suite : corriger toute régression CI, compléter les chaînes restantes, intégrer un démarrage RAM qualifié par carte et procédure de récupération vérifiée, tester les interfaces et variantes exactes sur matériel. Conserver les droits/licences en attente de commercialisation, les tests privés et l'absence de dépendance PCM Hammer. 


### 22/11/2026 — reprise PR #70 (checkpoint f2c91de)
- 17 commits de code/tests/ressources depuis 6b31a2f ; uniquement CamaroDiag, branche feat/ecu-backup-integrity, aucune fusion. À l'entrée : 194/195 tests Android réussis, parité locale en échec ; Windows et noyau natif verts. Douze avertissements TypographyDashes sur le nom normalisé J2534-2 corrigés localement, sans désactiver le lint global.
- Audit direct de strings.xml : 870 clés de référence ; 2 989 manquantes dans ET/FI/HU/GA/LV/LT/MT/PL/RO/SK/SL/SV. BG, CS, DA complets en nombre de clés. Test de parité désormais exhaustif dans son rapport (toutes les locales et toutes les clés manquantes), reste bloquant.
- Sauvegarde J2534 : export lié à l'empreinte originale vérifiée, copies figées, rejet si les deux buffers ont été modifiés ensemble, annulation respectée après retour en session par défaut. Deux tests de régression.
- Mise à jour APK : refus d'un même ID DownloadManager associé à des versions divergentes ; les entrées ambiguës ne permettent ni reprise ni suppression. Tests de régression ajoutés.
- Dernier SHA de code/tests f2c91de : CI à confirmer ; aucune validation physique ECU, aucun nouveau profil qualifié, ne pas activer le flash sur un appareil non qualifié. Poursuivre développement fonctionnel restant, puis traductions réelles fichier par fichier, vraie CI Android/Windows/native complète, et recette matérielle.


### 22/11/2026 — session suivante PR #70 (checkpoint 29aa0e2)
- 13 commits de code, tests et ressources depuis 30ce459, uniquement sur feat/ecu-backup-integrity. Aucun merge, aucun changement CamaroDiagConnectors.
- 510 chaînes traduites (255 SV + 255 RO). Les trois fichiers de chaînes agrégés contiennent 881/881 clés dans ces deux locales, aucune clé inconnue ou dupliquée et aucun écart de paramètres détecté. Reste 2 479 chaînes de strings.xml réparties dans 10 langues. Conserver le test bloquant de parité et prévoir validation linguistique et lint.
- Sauvegarde ECU : vérification renforcée des acquisitions partageant un même buffer, segments vides et VIN mal formé ; refus d'export avant toute écriture ZIP si les buffers sont aliasés ; 4 tests supplémentaires. Une paire de buffers distincts ne prouve pas une acquisition physique indépendante.
- CI à l'entrée 30ce459 : 196/197 tests Android, seul échec de parité, noyau natif vert. CI du nouveau HEAD à confirmer. L'écriture physique reste non qualifiée ; ne pas activer le flash sur un ECU non validé.


### 22/11/2026 — grande session PR #70 (checkpoint 6c5e400)
- 48 commits GitHub réels supplémentaires depuis le point de départ à 1423 commits, avant ce checkpoint documentaire. Branche feat/ecu-backup-integrity uniquement, aucune fusion, aucun changement CamaroDiagConnectors.
- Exports Android : dossier public /CamaroDiag/ avec permission SAF limitée et persistante, vérification de présence et réautorisation si supprimé, contexte compte/véhicule vérifié, fichier temporaire .partial, relecture indépendante et contrôle SHA-256 avant publication. Erreurs de stockage séparées de la liaison ECU. APK toujours dans Download.
- ECU : relecture indépendante de chaque secteur immédiatement avant effacement sur Kotlin et C#, surveillance tension renforcée, contrôle d'identité Kotlin après journalisation et avant effacement. Tests de régression sur perturbation du secteur suivant et tension. Windows conserve les deux acquisitions physiques séparées et peut créer un ZIP vérifiable par Android, ou un BIN brut sans preuve d'archive. Nouveau panneau de récupération hors ligne et rapport de progression du journal.
- Entrée locale E39/E39A conditionnée par un profil exact signé ECDSA P-256 (VIN, OS, DLL, canal, noyau, preuves de carte/récupération, limites). Registre de confiance de production volontairement vide ; aucune clé, carte ou signature matériellement qualifiée. Aucun flash physique possible dans cette configuration. Aucun accès réseau à ces opérations. Métadonnées et journal forcés sur disque avant ouverture ECU, consentement local explicite, aucun retry automatique. Les clés de test éphémères restent uniquement utilisées en simulation.
- 755 chaînes supplémentaires réellement traduites : SK 255, SL 255, PL 245. 873/873 clés strings.xml pour chacune, aucune inconnue/dupliquée ni écart de paramètres détecté. Reste 1724 clés réparties sur ET/FI/HU/MT (245 chacune), GA/LV/LT (248 chacune). Contrôle de parité maintenu bloquant.
- CI Windows compilation, tests sans matériel et installation x86/x64 réussis au SHA 24ccfd5 (run 44988059612). Noyau natif vert à 6c14bfe (44988379080). Ces résultats ne couvrent pas tous les commits ultérieurs. Contrôles Android et Windows ultérieurs à confirmer. CI renforcée pour imposer une compilation après modifications de programmation et d'export non encore validées. Ne pas fusionner tant que l'intégralité de la CI n'est pas verte.
- Suite : compléter les 7 locales réellement, contrôler les warnings et tests du HEAD, corriger tout défaut logiciel, puis qualifier noyau RAM/révision de carte/démarrage/transport et récupération sur matériel réel avant activation. Licences non commercialisées, aucun essai physique réalisé.


### 22/11/2026 — reprise PR #70, parité des langues (checkpoint ba9c351)
- La PR est passée de 1472 à 1506 commits avant ce checkpoint. Contributions de cette reprise et changements parallèles du dépôt conservés, sans écrasement ni nouvelle branche.
- Audit des 30 fichiers strings.xml au SHA ba9c351 : 873 clés chacun, aucune clé manquante, supplémentaire ou dupliquée, aucun écart de paramètres de format détecté. Les 1724 clés manquantes du checkpoint précédent sont désormais présentes. FI/HU/ET/LV/LT/GA terminés dans cette reprise (1479 chaînes), MT complété par les commits parallèles. La qualité linguistique et le test JVM complet restent distincts de cet audit statique.
- Correction ciblée des deux warnings TypographyDashes polonais sur les références exactes des bulletins GM, sans désactiver le lint global.
- Noyau natif : interdiction de traiter des trames après un échec d'initialisation du runtime ou de liaison CAN ; arrêt définitif et récupération requise après rejet d'une commande sur un secteur partiellement réécrit. Tests de non-régression ajoutés, suite native verte à dbe5086 (run 44989413490).
- CI Windows complète verte à edbd2be, Android alors 204/205 tests (seule parité linguistique en échec), lint avec deux avertissements polonais. Les contrôles du nouveau HEAD doivent être confirmés, notamment lint, compilation APK et tests JVM. Aucune programmation physique réalisée ni qualifiée ; ne pas fusionner avant validation complète et respect des exigences du lot.


### 22/11/2026 — reprise PR #70, checkpoint 7d61b31
- PR ouverte, branche feat/ecu-backup-integrity uniquement. 1515 commits au point de contrôle, contre 1493 au démarrage de cette reprise (22 commits supplémentaires sur la branche). Aucune fusion, aucune modification CamaroDiagConnectors.
- Les 30 locales contiennent les 873 clés de strings.xml : audit à ba9c351, aucune clé manquante, inconnue ou dupliquée, aucun écart de paramètres. Maltais : 245 traductions supplémentaires. Les autres locales restantes ont été complétées sur la branche. Contrôles de chaînes non vides et messages localisés du dossier /CamaroDiag/ ajoutés. Ne pas annoncer une recette linguistique humaine ni un build final avant résultats.
- Stockage Android : empreinte stable après fermeture réussie, relecture bornée à la taille écrite, rejet du contenu supplémentaire et de la fermeture en erreur ; trois tests. Exports de calibration, CAN et télémétrie liés au compte et au profil sélectionnés au lancement ; mise à jour des écrans seulement si contexte toujours courant.
- Journal Windows : refus des nouvelles écritures après append interrompu, fermeture fiable du flux et tests annulation/fermeture. Noyau MPC5566 : contrôle de chaque unité ECC avant impulsion, contrôle de toute la plage après programmation, modèle de perturbation d'unités adjacentes et intégration C/C# avec journal de récupération. CI native verte à 80e2df8 (44990046652) et 022934e (44990100782).
- Le dernier build Windows complet confirmé est celui de edbd2be (44988584266). Les builds Android/Windows du nouveau code doivent être confirmés. Les anciens résultats Android (204/205, parité + 2 warnings polonais) précèdent la complétion des langues et les corrections. Ne pas fusionner avant tests et lint verts.
- Qualification physique E39/E39A, carte/initialisation RAM, firmware exact, transport et récupération banc restent à réaliser. Aucun faux profil validé, aucune activation réelle de la programmation ni vente de licence.


### 22/11/2026 — périmètre matériel séparé, PR70 / Connectors #7
- Décision utilisateur : CamaroDiagConnectors devient la couche commune de communication et programmation matérielle Android/Windows, développée à part. Issue chapeau https://github.com/Hellorheaven/CamaroDiag/issues/86 créée, couvre OBD, CAN direct, BENCH, BOOT/BAM, BDM, JTAG/Nexus, SWD, EEPROM/NOR ISP et chip-off, et fédère les issues 1 à 5. Aucun fichier du dépôt Connectors modifié.
- CamaroDiag #79 et PR70 : contrat de pilotes distincts, qualification par cible/firmware/région/route exacte, sélecteur Expert huit modes, sauvegarde ZIP des deux BIN d'origine identiques importés depuis un programmateur externe (15 Mio par lecture max, /CamaroDiag/, provenance importée, couverture partielle). EEPROM externe exclue de l'effacement flash par secteurs. Tests de non-interchangeabilité et d'intégrité ajoutés. Import des deux BIN protégé contre changements de compte/véhicule et annulation. CI Android renforcée pour ces fichiers.
- Le socle J2534 et noyau E39/E39A existant reste conservé ; aucune connexion physique universelle ni écriture validée n'est revendiquée. L'intégration du futur module Connectors et sa qualification matérielle seront traitées séparément. Activation FlexFuel réelle toujours tributaire des définitions de cartographie exactes et de la qualification du pilote.
- Au checkpoint 115fc7b : 1539 commits, 30 locales complètes. Ancien HEAD 926933b : tests unitaires, noyau natif et Windows réussis ; build Android réussi mais instrumentation annulée. Ne pas annoncer dernière CI verte sans vérifier tous les jobs attendus au nouveau HEAD. Ne pas fusionner en cas d'erreur, warning ou validation requise incomplète.


### 22/11/2026 — Reprise PR70, Android natif CamaroDiagConnectors
- Exigence utilisateur : CamaroDiagConnectors fonctionne directement avec Android via USB-C/OTG, sans pont PC, Windows/J2534 facultatif. Exigence inscrite dans CamaroDiagConnectors #7 et #4. Le dépôt Connectors reste développé séparément, aucun fichier de ce dépôt modifié.
- Vérification de Connectors/main : firmware ESP32-S3 0.1.0 fournit uniquement PING, CAPS, STATUS en ASCII à 115200 ; fonctions CAN, EEPROM, flash et J2534 désactivées. Aucun protocole binaire opérationnel ou qualification physique. PR70 : découverte USB native dans Adaptateurs à partir de l'interface USB existante, strictement séparée des commandes ELM et du pont PC. Les trois réponses sont vérifiées avec taille/délai bornés et protocole/version stricts. Le rapport est historique, la liaison est refermée et aucun scan ECU ni profil de connexion opérationnel n'est activé. Action explicite même si la carte se présente sous un nom générique. Cinq tests unitaires et guide utilisateur ajoutés.
- Correction du test EcuFamilyCatalogCompatibilityTest (qualification exacte de la région/route dans son fixture). PR unit tests run 44991165861 au SHA 0a6245d réussi, après la correction et l'intégration de la découverte USB. Native ECU kernel tests au même SHA réussi. PC J2534 Bridge CI checkpoint vert, build Windows ignoré car non modifié (précédent checkpoint 277b7cb vert sans nouveau build Windows ; build complet confirmé à edbd2be). Validation Android complète déclenchée, résultat final à vérifier.
- Sauvegarde ciblée J2534 Android : couverture PARTIAL en absence de carte complète qualifiée, cohérente avec Windows/import externe ; origine et double acquisition conservées. Test mis à jour. Journal Android : l'écriture en cours refuse le retour à un préfixe valide antérieur et toute nouvelle tentative après erreur d'I/O/flush ; lecture bornée et test de régression. Ces derniers changements sont postérieurs au dernier résultat unitaire confirmé.
- Checkpoint 7005bed : 1552 commits avant mise à jour du document, 30 langues. Le registre des pilotes physiques reste vide faute de qualification ; le futur pilote Connectors devra respecter les routes, régions et cibles exactes et utiliser le protocole natif versionné réellement fourni. Aucun pilote universel fictif, aucun faux flash ni activation FlexFuel. Ne pas fusionner tant que CI complète du périmètre final et critères restants ne sont pas remplis. Le firmware et sa qualification, ainsi que l'intégration de ses commandes matérielles, relèvent des travaux indépendants liés aux issues Connectors #4/#7.


### 22/11/2026 — PR70, intégration des exigences Connectors P0 sécurité / anti-brick
- Sources : https://github.com/Hellorheaven/CamaroDiag/issues/86, https://github.com/Hellorheaven/CamaroDiag/issues/87 et https://github.com/Hellorheaven/CamaroDiag/issues/88. Aucun développement firmware Connectors effectué dans CamaroDiag.
- Le rapport ASCII 0.1.0 est explicitement non authentifié et ne donne aucune capacité de trafic ECU. Le gestionnaire USB refuse de sonder un connecteur nommé comme ELM, y compris en appel direct (nom USB = indice de routage, jamais preuve cryptographique). Tests ajoutés en 15d18e7.
- Séquenceur ECU : comparaison indépendante des secteurs non modifiés de la région qualifiée avant le premier effacement et après les écritures ; divergence = arrêt sans succès, sans retry ni reset automatique. Trois nouveaux tests simulés en 1574a0f. Aucune qualification sur banc revendiquée.
- Futur transport natif : appairage hors ligne et authentification mutuelle PC/Android ↔ boîtier, session anti-rejeu, isolation de la découverte, qualification et autorisation exacte par route/cible/firmware/région. Android sans PC. USB en priorité ; Wi-Fi/BLE non destructifs jusqu'à qualification. Ne pas traiter le nom USB, une capacité déclarée ou un checksum comme preuve d'authentification ou de restaurabilité.
- Couvrir OBD, CAN HS/SWCAN/FD, BENCH, BOOT/BAM, BDM, JTAG/Nexus, SWD, EEPROM/NOR ISP/chip-off (SWD et distinction sous-routes restent à intégrer explicitement). Les pilotes existants ne sont pas universels. Les opérations critiques et le journal de récupération doivent être locaux au futur boîtier ; ne pas prolonger aveuglément une opération interrompue depuis Android.
- Signature/secure boot du boîtier uniquement ; image ECU au format natif constructeur, checksum/signature OEM seulement si requis. Pas de chiffrement ou d'en-tête arbitraire sur CAN/EEPROM. Vérification complète, protections électriques, procédure de récupération qualifiée par profil, et sauvegardes /CamaroDiag/. Ne pas activer la programmation physique tant que les preuves et le firmware correspondant ne sont pas disponibles.
- HEAD initial d5a14d4 : quatre workflows GitHub terminés avec succès ; vérifier les jobs réellement exécutés (un checkpoint vert ne garantit pas un build complet). Dernier code 1574a0f : CI à confirmer. PR #70 maintenue en brouillon et unique branche de travail.


### 22/11/2026 — PR70, raccordements et SWD (Connectors #10)
- Nouvelle exigence : https://github.com/Hellorheaven/CamaroDiag/issues/89. Documentation du dépôt Connectors consultée à 04883775d7f97de4cd89da0de75c46bf076f3332 ; fiches LFX 2012 E39 candidat, E38 LS3/L99 2012 et E39A indépendante, toutes non qualifiées. Ne pas réutiliser les pins E39 pour E39A, ni inventer une séquence d'alimentation. USB 5 V logique, 12 V externe protégé dédié cible, VCC mémoire selon composant ; continuité de l'alimentation logique indépendante des données exigée pour opérations critiques.
- dd8a1cb : SWD ajouté au modèle, au sélecteur Expert et aux contraintes de routes/régions ; tests d'étanchéité entre SWD, BDM, JTAG/Nexus, CAN et mémoires externes. Aucun support matériel déclaré.
- cd6f181 : accès au guide et fiches documentaires dans Expert, sélection stricte année/RPO/famille saisie, repli catalogue sans rapprochement approximatif. Trois tests du catalogue. Liens figés sur la révision Connectors examinée, non autorisants.
- 8a60674 : indication non vérifiée, gestion de l'échec d'ouverture, CI Android complète requise pour tout changement de ce catalogue. Aucun nouveau texte non traduit (réutilisation des ressources).
- CI du checkpoint cbafdf7 : tests unitaires et noyau natif réussis, PC J2534 contrôle réussi mais vérifier si compilation effective, Android à vérifier. Nouveau code : CI en cours. Ne pas fusionner avant contrôle final et qualification du périmètre matériel revendiqué.
- Prochain lot : transport authentifié Android direct quand le contrat natif est établi, politique d'admission électrique liée au firmware et à une qualification réelle ; distinction des sous-routes EEPROM/NOR et des variantes CAN, journal local et récupération. Aucune branche supplémentaire, aucun fichier Connectors modifié.


### 22/11/2026 — PR70, finalisation logicielle et nouveau prototype binaire
- Point de départ 88f0114 : 1564 commits, 305 fichiers. Tests unitaires et noyau natif verts ; Windows checkpoint vert (compilation ignorée) ; Android en cours. Pour cbafdf7, tests Android, lint et rejet des warnings, compilation APK instrumenté réussis ; build APK alors en cours. Recontrôler le vrai dernier HEAD.
- Connectors PR #6 au SHA e8593d29 : nouveau mode expérimental USB binaire CD/1, hôte Python de découverte et TLS 1.3 de simulation ; pas de TLS USB embarqué ni de protocole ECU opérationnel. ef2c2e3 : intégration Android de la découverte CD/1, choix explicite du mode, aucune rétrogradation automatique, aucune capacité véhicule. 7c67738 et 61ec3ac : paquets complets et fragmentés, CRC32, longueur, correlation, refus de concaténation, tests de non-régression. 9c60c33 : journal ECU mono-région et test.
- Pour finaliser PR70, vérifier tests unitaires, build Debug et lint Android, instrumentation, build Windows x86/x64 et autotests ainsi que les critères utilisateur encore ouverts (#63,#64,#71,#73 à #79 et lot pertinent). Ne pas confondre le succès d'un checkpoint avec compilation complète. Maintenir licence commerciale désactivée, exports /CamaroDiag/ et fonctions physiques non qualifiées bloquées.
- Conseil de découpage : finaliser le socle logiciel de PR70 sans attendre la fin du développement indépendant du boîtier, mais ne pas retirer un critère obligatoire ni fusionner avant validation et arbitrage si un essai matériel reste requis. Les routes physiques, authentification USB embarquée, qualification électrique, reprise après coupure et FlexFuel sur ECU exact ne sont pas terminées. Aucun faux statut. Aucun changement dans Connectors.


### 22/11/2026 — Synchronisation PR70 avec Connectors PR #6 (77d9590)
- Connectors : 116 commits au moment de la consultation, clients Java Android CDC et .NET Windows, modèle de journal NVS embarqué CDJ/1, pas de commande USB permettant de le lire ni d'accès physique aux ECU. Aucun changement effectué dans ce dépôt.
- 9683d32 : alignement CD/1 sur les réponses canoniques des clients de référence, port CDC unique pour binaire ; refus d'une sélection ambiguë, handle de découverte séparé du canal partagé ELM, contrôle de l'époque de transport et de l'annulation ; une ancienne découverte ne ferme pas un nouveau canal OBD. Compatibilité réelle USB CDC/JTAG Espressif à vérifier, aucun repli ASCII automatique. Le firmware isolé doit être redémarré entre sessions.
- 0888671 : inspection hors ligne du checkpoint CDJ/1 (64 octets, CRC32, identifiant transaction, digest du manifeste, étape/sequence et transitions atteignables). Aucun accès au NVS depuis l'application ; aucun nouveau protocole, aucune autorisation de reprise ni preuve d'authenticité. Quatre tests ajoutés ; test de réponse CD/1 canonique supplémentaire. Aucune écriture physique activée.
- Statut initial : 1569 commits, 307 fichiers, branche unique de travail feat/ecu-backup-integrity. CI du nouveau code à confirmer. Conserver les pilotes et fonctions existants, ne pas fusionner tant que les vérifications complètes ne sont pas réussies. Le véritable contrat de transport authentifié reste une dépendance de Connectors #8 ; la liaison avec son journal embarqué dépend du protocole et de la recette de #9.


### 22/11/2026 — Développement synchronisé des deux PR
- Décision utilisateur : développer CamaroDiag #70 et CamaroDiagConnectors #6 ensemble, une seule branche active par dépôt ; maintenir les critères de fusion indépendants et des tests de compatibilité communs.
- Connectors 410a356 : session CD/1 canonique unique, firmware et Python ; 4d04244 : cohérence étapes/séquences CDJ/1 et verrouillage du writer après persistance incertaine. Révision du contrat et du vecteur partagé : 790d212aba2d8b7aae5d0fac2d274ed78402bda9.
- CamaroDiag : test d'interopérabilité du même vecteur synthétique CDJ/1, récupération requise et écriture bloquée. Les deux dépôts ont le test du même vecteur fixe, non authentifiant. Nouveau code à valider par CI. Le transport authentifié et les tests physiques restent bloquants pour toute programmation réelle.


### 22/11/2026 — Extension multimarque et TuneECU
- Décision : Connectors #11, #12 ; VCI automobile/moto multimarque et logiciels tiers autorisés. Android direct, pont PC facultatif, DLL/API standard et mode natif restent distincts. Ne pas confondre capacités J2534, CDC ou FTDI KKL ; les noms USB ne sont que des indices. Référence Connectors 1d4de23 : politique de séparation des modes et sécurité, schéma candidat FTDI K/L-Line et Bluetooth Classic additionnel (S3 BLE uniquement). Aucun accès moto physique qualifié.
- PR70 : protéger les ports explicitement nommés KKL/K-Line des sondes ELM/CDC dans le gestionnaire et l'UI, préserver les adaptateurs FTDI non identifiés comme KKL. Test de routage ajouté. Ne pas déduire un type de câble du seul VID FTDI ; un câble générique non identifié reste à sélectionner avec prudence. TuneECU doit pouvoir fonctionner indépendamment de CamaroDiag, sans imitation d'identité ni contournement des restrictions de l'éditeur. Aucun firmware ou mode reprogrammation tiers activé.


### 22/11/2026 — Socle commun K-Line passif
- Connectors ee9927f : analyse hors ligne ISO 14230-2 adressage physique, longueur courte/étendue, checksum, adresses exactes ; tests C++ et CI. Aucun TX, initialisation K-Line, ISO 9141 ou accès ECU.
- Côté CamaroDiag : KwpFrameInspector et tests Kotlin, mêmes vecteurs synthétiques que le firmware (82 F1 12 61 01 E7 et 80 F1 12 02 61 01 E7). Aucun support TuneECU réel déduit, aucune capacité K-Line active. Maintenir les tests physiques #12 séparés.


### 22/11/2026 — Session coordonnée pont Windows et protections
- PR70 a026fbf : découverte locale CD/1 dans le pont Windows, CLI explicite COM, test simulé et package System.IO.Ports ; pas de backend ECU ni relais réseau. 13445d8 / Connectors c5349e3 : délai Windows global par échange, test de réponse lente et réutilisation refusée.
- Connectors ad92a68 : arbitre de sessions exclusives de lecture, générations locales, refus de callback obsolète et verrou de récupération ; modèle isolé sans I/O. Le précédent lot ee9927f a ses quatre workflows verts.
- PR70 : snapshot privé unique avant contrôle/planification et protections pendant la double lecture baseline ; tests de coupure et mutation des images. Aucune activation de driver ECU. Attendre les CI complètes, pas de fusion avant build sans avertissements et validation des critères existants.

- Connectors 6c95fac : délais de découverte Android Java et Python, vérification des octets USB encore en tampon, tests de fragmentation lente. PR70 : onglet graphique local de découverte CD/1, sélection COM explicite, confirmation carte isolée, aucun sondage automatique, blocage si pont/console occupés ; même implémentation que CLI. CI du nouveau HEAD à vérifier.

- Pont Windows : inspection hors ligne CDJ/1 et test du vecteur commun avec firmware/Android ; UI récupération et CLI explicite. Toute étape reste bloquante pour les opérations physiques ; pas de commande embarquée d'export. Vérifier CI avant fusion.


### 22/11/2026 — Autorisation mutuelle TLS de référence
- Connectors 4d897e4 : CA + empreinte exacte des clients autorisés et du boîtier, révocation à la prochaine connexion, rejet reprise TLS ; tests socket Python. PR70 : fondation Android IP TLS1.3 dédiée (CA provisionnée, client KeyManager, vérification nom/ALPN/empreintes locales et distantes). Tests Kotlin de la politique post-handshake. Ne pas confondre avec CD/1 USB ou appairage du pont actuel ; non connecté à l'UI ni à une route ECU. Provisionnement sécurisé et tests croisés réels restent bloquants.


### 22/11/2026 — Finalisation PR70 : parité de récupération Android et intégrité export
- Ajout d'une analyse locale CDJ/1 en mode Expert, choix SAF explicite, lecture plafonnée à 65 octets (record 64), rejet des données surnuméraires, aucun accès ECU ni reprise automatique, UI reprend les ressources localisées existantes. Tests de lecture bornée. Le firmware ne fournit pas encore d'export de checkpoint.
- Exports /CamaroDiag : flux empoisonné après toute écriture/flush échoué, aucune empreinte de succès même si appelant intercepte l'erreur et fermeture réussie. Deux tests.
- CI 21cc16a : tests unitaires, Windows et natifs verts, build APK et lint Android sans warnings confirmés ; instrumentation encore en cours au moment du changement. Revalider le dernier SHA. Les issues Connectors #11 à #14 (interop OEM, TuneECU et packs) sont des dépendances séparées ; aucune implémentation firmware dans PR70. Ne pas fusionner avant recette requise et CI du dernier HEAD.


### 22/11/2026 — Décision de centralisation logiciel (#80)
- Remplace la politique antérieure de deux dépôts logiciels : tout firmware, code hôte, pilotes, tests, CI et backlog logiciel CamaroDiagConnectors sont centralisés dans CamaroDiag, PR #70 / branche feat/ecu-backup-integrity. Ne plus développer de code dans l'ancien dépôt. Celui-ci conserve le matériel (PCB, BOM, schémas, câblages, alimentation et validation électrique).
- Import de l'inventaire Git source PR6 81b578571a56c8d96b46932f24c55f34aacd1a65, y compris les fichiers déjà sur main. Module `connectors/`, quatre workflows `.github/workflows/connectors-*`. Inventaire : `connectors/IMPORT_MANIFEST.json`. Les documents matériels sont des liens vers la révision de référence, non des copies. Distinguer l'import d'un snapshot et l'intégration effective aux transports ; dédupliquer progressivement les clients de référence sous tests. L'historique Git reste dans l'ancien dépôt, aucune suppression avant contrôle.
- Issues source #1–5 et #7–14 à centraliser avec leurs liens et discussions ; tableau de correspondance dans #80. Toutes exigences, notamment #11 multimarque, #12 TuneECU, #13 GDS2/Tech2Win/DiagBox lecture/écriture, #14 packs firmware, restent en vigueur. Aucune branche/PR concurrente. Après validation du nouvel emplacement, fermer PR6 sans merger de nouveaux développements logiciels dans l'ancien dépôt et retirer le code de celui-ci de manière contrôlée en préservant les documents matériels. Ne pas annoncer les CI vertes avant résultats réels. Aucun nouveau pilote ECU physique activé.


### 22/11/2026 — Décision finale utilisateur (remplace les règles de répartition précédentes)
- Un seul dépôt actif : CamaroDiag. Intégrer intégralement les deux main et développements PR70/PR6, logiciel ET matériel, schémas/PCB/BOM/documentation et futurs développements dans `connectors/`. Aucun dépôt matériel indépendant à maintenir désormais. Toutes les sources utiles et les exigences sont suivies directement dans CamaroDiag (issues #80 à #93). Les 13 issues migrées #81–#93 sont canoniques, #80 pilote la migration.
- Les neuf références matérielles de la première importation sont remplacées par les fichiers complets d'origine. Les 84 chemins de l'instantané source sont présents ; quatre workflows relocalisés. Demande explicite de fusion de la consolidation dans main maintenant même si la qualification fonctionnelle/physique reste incomplète. Ne pas confondre consolidation Git et livraison/validation fonctionnelle ; inscrire les blocages restants dans les issues et maintenir les écritures non qualifiées bloquées. Aucune nouvelle branche de développement parallèle.

- Liens de câblage de l'application repointés vers l'instantané complet CamaroDiag 84c21a5, toujours non qualifié. Les références matérielles et PCB futurs sont maintenus dans le même dépôt.


### 22/11/2026 — Rationalisation CI post-consolidation (#94)
- Toutes les évolutions sont dans CamaroDiag, logiciel ET matériel sous connectors/. PR70 et ancienne PR6 fusionnées. Ne pas reprendre anciens refs/PR70/PR6 ni ouvrir deux PR de développement.
- 12 workflows identifiés, cible 8 : Android CI, PC J2534 Bridge CI, PR unit tests (y compris Firebase/licences), Native ECU kernel tests, Connectors CI (ESP32/STM32, C++, Java USB, Python 3.11/3.12/3.13, Windows), Release validation sans publication, Release CamaroDiag, nettoyage des branches fusionnées. Supprimer kickoff PR35/70 et remplacer quatre anciennes CI Connectors par une seule. Aucune perte volontaire de tests ; préserver cadence draft 50 commits et build complet ready-for-review.
- Android et Windows : lancement manuel sur main ou ref explicite avec SHA résolu pour artefacts ; supprimer référence à l'ancienne branche. Préflight signé sans publication uniquement main ; publication automatique conservée pour changements produit, pas les seuls documents/PCB. Nettoyage uniquement sur PR fusionnée, branche locale et SHA inchangé, aucune PR ouverte réutilisant le nom. Contrôle de CI avant fusion.
- Catalogue Android Debug existant #76 reste lié à ancienne PR70 ; adapter explicitement dans un lot avec tests de provenance GitHub, ne jamais ouvrir aux artefacts de forks ou prétendre que télécharger est anonyme.


### Règle impérative de gestion Git — issue #96
- Un seul dépôt actif : CamaroDiag. Une seule PR ouverte à la fois (brouillon inclus), ciblant main depuis sa branche locale unique. Il ne peut exister que main et cette branche. Sans PR, main seule.
- Avant toute création, interroger GitHub pour les PR ouvertes et toutes les branches. Si une PR existe, reprendre exclusivement celle-ci. Ne pas créer de branche ni de PR en parallèle, même pour un autre composant. En l'absence de PR, vérifier que seule main subsiste avant de créer la prochaine branche et sa PR.
- Après acceptation et CI obligatoires réussies sur le HEAD exact, fusionner la PR vers main ; vérifier sa fermeture et la suppression de sa branche. Ne travailler sur le prochain lot qu'après contrôle de main seule et zéro PR ouverte. Ne jamais supprimer main, une branche ayant avancé ou du travail non fusionné. Une CI signale les violations mais ne bloque pas atomiquement les créations GitHub : ces préconditions restent obligatoires pour chaque session et agent. En cas de violation, arrêter toute nouvelle création, examiner le travail existant et corriger sans perte.


### Reprise des développements PR6/PR70 après consolidation
- Continuer sur l'unique PR ouverte #95. CDJ/USB/1 : variante firmware de service isolée, lecture réelle du checkpoint NVS, export borné en hex ASCII, un ordre exact par boot, aucune écriture, aucun clear, aucune activation de route. Client Python `--port COM5 checkpoint --isolated --output checkpoint.cdj` refuse corruption, suffixes, troncatures, CRC/états invalides et écrasement. Fichier 64 octets compatible lecteurs Android/Windows existants. Ne pas effacer NVS, ne pas reflasher un boîtier en transaction ou récupération ; variante pour validation isolée uniquement, pas une procédure de restauration validée. Vérifier compilation/CI et tester sur vrai boîtier avant qualification. Durcissement de l'inspection NVS si le record possédé disparaît/change.

- PR95 : 1ccd8eb ajoute la capture USB CDJ/1 dans l'onglet Connectors Windows et CLI, tests hors ligne et conservation exclusive de preuve. Le contrôle Android des secteurs inchangés vérifie identité et alimentation entre acquisitions et après lecture ; test de coupure supplémentaire. Qualifier sur matériel réel, les protections restent actives. Une seule PR ouverte ; pas de fusion sans CI requises.

- Reprise PR95 : capture CDJ/USB/1 directement depuis Android, port CDC unique explicite, confirmation carte isolée, propriétaire/licence et profil contrôlés, réutilise l'arbitrage USB de découverte (pas d'ELM ni de session ECU), export via stockage vérifié `/CamaroDiag/`. Tests parseur/lecture fragmentée et refus données supplémentaires ; aucune autorisation d'écriture, aucune qualification physique.

- Organisation utilisateur (#78) : classification Android sous `/CamaroDiag/` (Backups/ECU, Backups/Diagnostics, Calibrations, Reports, Logs/Console, Logs/Recovery, Telemetry, Tests, Exports). Parité Windows dans Documents/CamaroDiag avec les mêmes catégories et Profiles ; dialogues de sauvegarde prépositionnés, noms uniques, chemin alternatif uniquement au choix explicite, refus des conflits/répertoires redirigés. Préserver fichiers existants et stockage privé. Tests Windows ajoutés ; vérifier CI.

- Stockage Android : catégorie obligatoire à chaque appel d'export (10 appels existants), vérification d'identité des documents temporaires et publiés ; le chemin complet est renvoyé dans chaque message de succès. Tests supplémentaires (#78). Les applications d'installation utilisent toujours DownloadManager et vérification de signature, hors du classement des exports.

- Demande #97 : sous-répertoire `/CamaroDiag/APK/`, téléchargement updater en transit privé puis signature/package/version et copie SAF vérifiée avant lancement installateur. Rétention cinq fichiers archivés gérés (versionCode puis ID), nettoyage après publication et démarrage, indépendamment de la suppression du transit après installation. Aucun fichier hors APK, aucun APK navigateur externe ni ancienne sauvegarde supprimés. Autorisation SAF explicite ; retenter si accès perdu. Tests et CI nécessaires.

- Complément utilisateur #97 : afficher le chemin exact `/storage/emulated/0/CamaroDiag/APK/` dans la modale de téléchargement et la notification, conserver la progression jusqu'à publication vérifiée, possibilité de masquer/réouvrir la modale sans annuler le transfert. Les libellés existants sont réutilisés pour les langues ; rétention cinq APK complets gérés. Continuer sur PR95, ne pas créer une autre branche.


- Hotfix #98 (main et PR95, demande explicite) : logo Google 18dp, vérification fondée sur le claim Firebase signé email_verified après renouvellement, relecture au retour du navigateur, feedback erreurs, actualisation après ajout d'un fournisseur, grâce hors ligne seulement sur même adresse précédemment confirmée, sans privilèges propriétaire offline. L'objet des mails nécessite la configuration Firebase Authentication (nom public CamaroDiag et modèle de vérification). Ne pas modifier l'ID projet/OAuth ni annoncer une modification serveur sans confirmation.


### UX Auth #99 — compte Google et mots de passe
- Google devient la connexion par défaut ; aucun champ e-mail/mot de passe n'est affiché tant que l'utilisateur n'a pas explicitement choisi « Connexion avec e-mail et mot de passe ». Lors du changement de mode, nettoyer les saisies.
- Aucun champ « ajouter/créer mot de passe » sur compte lié Google, même si `password` est présent parmi les fournisseurs ; aucun changement de mot de passe sur compte Google. Seuls les comptes e-mail purs (`password` et non `google.com`) ont dans « Mon compte » une action Changer mon mot de passe, avec ancien mot de passe + double saisie du nouveau. Vérifier ≥8 caractères, égalité, différence de l'ancien ; appeler `reauthenticate` puis `updatePassword` Firebase ; ne pas toucher aux UID, e-mails ou claims. Tests de la politique.

## Suivi protocole PR95 — session du 23 novembre 2026 (complément, non validé)

Travaux ajoutés sur `chore/unified-ci` sans nouvelle branche/PR : ISO-TP mixte 11/29 bits avec N_AE et tests SF/FF/CF/FC ; J1939-81 décodage passif Address Claimed NAME ; J1939-21 requêtes PGN EA00, réponses ACKM E800 et tests négatifs ; DoIP sécurisé TLS TCP 3496 sans contournement de certificat, écoute UDP passive, états entité/alimentation, ACK et activation stricts ; J2534 mode réception réellement passif (initialisation K-Line exclue). État détaillé : `docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md` et `docs/CHANGELOG_PR95.md`.

**Ne pas annoncer d'implémentation complète ni de compatibilité véhicule** : J1939-22 FD.TP, revendication d'adresse active J1939-81, authentification client/certificats OEM DoIP, J1979-2 complet, pilotes physiques/firmware et flash/rollback ECU restent incomplets ; les nouveaux tests sont écrits mais **aucune CI sur le HEAD de cette session n'a été constatée**. Dernier HEAD observé avant ce complément : `357c962b3f750a5b3b470dc8bf72a8468c69d0f1` ; PR #95 ouverte, draft, non fusionnable au moment de cette lecture (contrôler à nouveau). Tests à exécuter par lot selon AGENTS.md, sans déclenchement par commit. Ne jamais fusionner sans accord utilisateur.


## Reprise protocoles — SAE J1939-22 CAN-FD, complément du 23/11/2026

Le chantier SAE J1939-22 a progressé directement sur la branche PR95 `chore/unified-ci`. Fichiers ajoutés : `pc-bridge/CamaroDiag.J2534Bridge/J1939FdMultiPg.cs`, `J1939FdTransportFrames.cs`, `J1939FdBamSession.cs`, `J1939FdCmdtSession.cs` et suites de tests `*SelfTests.cs`. La CLI Windows `StandardProtocolCli.cs` et son dispatch dans `Program.cs` exposent les commandes `--j1939-fd-multipg`, `--j1939-fd-bam` et `--j1939-fd-cmdt`, en send/receive, avec J2534 FD_CAN brut et double confirmation des émissions. Tests enregistrés dans `BridgeSelfTests`. Une partie OBDonUDS SAE J1979-2, la corrélation UDS DoIP, et les corrections J1939 classique / ISO-TP ont également progressé ; détails dans `docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md` et `docs/CHANGELOG_PR95.md`.

**Validation obligatoire avant clôture du chantier** : compiler Windows Debug avec warnings as errors puis lancer `--self-test` une seule fois au checkpoint de chantier ; corriger groupément les échecs. Sur l'état observé, les tests sont seulement écrits, **pas exécutés** sur le dernier HEAD. Ne pas présumer que la nouvelle couche FD.TP satisfait intégralement SAE J1939-22, les variantes d'assurance, les sessions multiples ou les timings hardware : vérifier les références SAE et tester un vrai adaptateur compatible FD_CAN. Le support physique J1939-81 (NAME revendiqué et conflits), certificats OEM, SAE J1979-2 complet et les sauvegardes/restaurations ECU éprouvées restent des chantiers. PR95 doit rester ouverte/brouillon, aucune fusion sans instruction du propriétaire. Re-vérifier l'état GitHub avant chaque écriture car plusieurs chats interviennent.


## Reprise des protocoles — session longue du 23 novembre 2026 (complément)

Tous les travaux ci-dessous sont enregistrés sur `chore/unified-ci` dans PR #95 **sans nouvelle branche ni fusion**. Suite à la tranche J1939-22 CAN-FD, les corrections incluent : délais FD.TP globaux/par phase, abort CMDT corrélé sur numéros de segments et EOM incohérent, claim NAME J1939-81 explicite avec arbitrage initial et réponse à PGN EE00, parser et constructeur KWP ISO14230 en adressage physique/fonctionnel, correction checksum J2534 (automatique par défaut, manuel `--flags 0x200`), SW_ISO15765_PS `0x8007` vs SW_CAN_PS `0x8008` et configuration optionnelle `SW_CAN_HS_DATA_RATE`, services applicatifs UDS 0x24/0x28/0x2A/0x2F/0x85, réponses NRC 0x78 validées jusqu'à la réponse finale, DoIP v0x02/0x03/v0x04, versions routage attente confirmation 0x11, generic NACK, certificat client du magasin Windows, et découverte OBDonUDS fonctionnelle F810 CAN 11 bits à plusieurs ECU (source fixe 0x7DF, réponses 0x7E8..0x7EF). Les nouveaux fichiers et tests sont cités dans `docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md` et `docs/CHANGELOG_PR95.md`.

**Ne pas déclarer le développement terminé.** Compilation Windows Debug, auto-tests intégrés `BridgeSelfTests`, pilote J2534 réel, pile connecteurs, matériel CAN-FD/SW-CAN/K-Line, ECU OEM et récupération post-écriture restent à qualifier. Pas de preuve de CI sur HEAD de cette session. L'identification F810 CAN 11 bits ne couvre pas automatiquement les variantes 29 bits ni toutes les éditions J1979-2 ; J1939-22 avec assurance data et concurrence multi-nœuds, revendication NAME persistante et tous les services applicatifs SAE/ISO restent inachevés. Préserver la double confirmation pour toute émission potentiellement mutante et tous les contrôles de vrais blocs/secteurs avant écriture. Pas de flash ni de rollback OEM revendiqué sans matériel/validation. **Ne lancer la campagne CI complète qu'au checkpoint d'un chantier fini**, jamais à chaque commit. Une autre conversation développe en parallèle sur la même branche : toujours refetch la version de fichier et le HEAD et ne jamais forcer ou fusionner la PR.


## Reprise protocoles — session de développement 23 novembre 2026 (13h57–14h20)

Chantier continué **uniquement dans la PR #95 / `chore/unified-ci`**. Ajouts SAE J1939-22 : support Multi-PG **FBFF 11-bit CAN-FD** en complément FEFF 29-bit, option `--fbff true` avec canal J2534 ouvert réellement en 11-bit, codec et CLI multi-C-PG `--groups '0xF004:010203;0xFECA:C7FF'` avec vérification de taille avant émission et SHA-256 des vrais octets de trame ; prise en charge des C-PG vides explicitement, tests sur modes, DLC, drapeaux et contradictions. Protection FD.TP BAM/CMDT : contrôle du padding FF après la longueur de dernier segment et Abort CMDT si incorrect.

SAE J1979-2 et ISO 14229 : groupes DID F4/F5, F6 surveillance historique, F7, F8 informations véhicule dont F810 ; requêtes et parseurs WWH DTC `19 42` (statut/sévérité), `19 55` (permanent), `19 56` (readiness group), `19 04` (snapshot DTC), `19 06` (données DTC étendues). CLI ISO-TP et DoIP : `--obd-did`, `--obd-wwh-status`, `--obd-wwh-severity`, `--obd-wwh-permanent`, `--obd-readiness-group`, `--obd-snapshot`, `--obd-snapshot-record`, `--obd-extended-dtc`, `--obd-extended-record`. Décodage brut sans supposer les longueurs et unités des données OEM. Corrélation supplémentaire des groupes WWH 0x33, groupes de readiness, DTC 24 bits et identifiants précis de records (sauf demande all-record FE/FF). Tests ajoutés dans les `*SelfTests.cs` existants, **non exécutés**. Aucun build/CI de cette tranche, aucun matériel J2534/ECU/DoIP disponible dans la session.

Respecter le point d'arrêt : une seule PR, pas de création de branche, pas de fusion, pas de CI à chaque commit. **La réalisation logicielle n'est pas égale à la conformité physique**. Relecture finale Windows avec warnings-as-errors, tests regroupés, diagnostics sur adaptateurs réels et qualification ECU restent nécessaires. État de détail : `docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md`, `docs/CHANGELOG_PR95.md`.


### Reprise protocoles — correctifs complémentaires après tests de trames

- Nouveau chemin OBDonUDS pour DTC WWH : `19 42` (masques de statut/sévérité, groupe émission 33), `19 55` (permanents), `19 56` (readiness), `19 04` (snapshot) et `19 06` (données étendues). Sélecteurs CLI documentés dans `docs/PROTOCOLES_STANDARDS_ET_RECUPERATION.md`.
- Les réponses `19 04`/`19 06` contrôlent désormais le DTC 24 bits et le numéro de record lorsqu'une seule valeur est demandée ; les demandes `FF` ou `FE` multi-record sont préservées. Valeurs brutes non interprétées sans schéma ECU/OEM.
- J1939-22 : FEFF CAN-FD 29 bits / FBFF 11 bits négociés comme tels dans le pilote J2534, C-PG explicitement vide accepté, vérification du padding FD.TP, gestion d'une expiration intermédiaire de 30 secondes J2534 pendant une attente BAM/RTS à délai global plus long, sans modifier les délais courts des phases CTS/DT/EOM.
- Suites de tests ajoutées dans `UdsStandardServicesSelfTests`, `StandardVehicleProtocolsSelfTests`, `IsoTpCanFdSelfTests`, `J1939FdBamSelfTests`, `J1939FdCmdtSelfTests`, `J1939FdMultiPgSelfTests`. **Aucune compilation locale ni CI vérifiée sur cette session ; ne pas prétendre les avoir exécutées.** Aucun flash ni test physique.


## Complément chantiers standards du 23/11/2026 — UDS/J1850/J2534

Ce créneau est resté sur la PR #95 `chore/unified-ci` : aucune nouvelle branche, aucun merge et aucune publication. Les travaux concernent les transports ISO/SAE **et leurs tests hors matériel**, pas la certification d'un ECU. Actualiser le HEAD GitHub avant toute reprise : d'autres sessions écrivent sur cette branche.

- **ISO 14229 / UDS** : `UdsStandardServices.ReadDids/DecodeDids` pour plusieurs DID dans une même requête, avec longueurs explicites issues des définitions ECU et contrôle d'ordre, de longueur et de trames supplémentaires ; CLI ISO-TP/DoIP `--uds-dids` et autotests.
- **Download/Upload UDS** : `DecodeTransferParameters` traite le LFI et maxNumberOfBlockLength des réponses `0x74/0x75`, y compris les champs jusqu'à huit octets. `NativeUdsDownloadProtocol` réutilise le parseur commun en gardant sa limite native. Les constructeurs `RequestDownload/Upload` ont un ALFI explicite adresse/taille sur 1–8 octets ; les anciennes signatures 32 bits conservent le contrôle anti-dépassement de l'espace 32 bits.
- **Lecture UDS 0x35/0x36/0x37** : `NativeUdsUploadProtocol` reconstruit la longueur exacte, valide chaque compteur y compris `0xFF -> 0x00`, refuse les NRC et trames trop longues, et expose `UploadTwiceAsync` : deux lectures physiques indépendantes, égalité octet à octet et SHA-256 uniquement si cohérentes. `NativeUdsUploadSelfTests` est enregistré dans `BridgeSelfTests`. **Ce moteur générique n'est PAS encore raccordé à une cartographie/identité ECU complète ni à un stockage/restauration physique qualifiés.** Les tests sont simulés, pas des lectures de voiture.
- **J1850 VPW/PWM** : `J1850Crc` calcule CRC-8 SAE (vecteur `123456789 = 4B`) et peut valider une frame brute. L'option J2534 `--j1850-wire-crc true` s'applique uniquement aux DLL qui conservent le CRC physique dans RX ; pas de deuxième CRC injecté à l'émission, ignorer les événements de statut et ne pas confondre codec avec transceiver J1850 réel.
- **J2534 CAN brut** : `IsoTpJ2534RawCanLink.Unpack` vérifie l'indicateur de réception `CAN_29BIT_ID` cohérent avec le canal 11/29 bits et la présence de format FD. Autotests ajoutés.
- **CLI et catalogue** : erreurs numériques invalides attrapées proprement dans les principales commandes, matrice protocolaire synchronisée avec l'état réellement codé, test du nombre d'entrées du catalogue passé de 13 à 14.

**Point bloquant** : aucune campagne Windows Debug (warnings as errors), aucun `--self-test` réellement lancé au dernier HEAD de cette tranche, aucun pilote J2534 ou calculateur physique vérifié. Ne déclarer ni « 100 % standard » ni « sauvegarde intégralement restaurable ». Restent la qualification physique, J1979-2 intégral, OEM seed/key/routines/checksums/bootloader par ECU, J2411 et les différents adaptateurs, plus les chantiers C1/C2/C4/C6/C8 détaillés dans l'audit. Exécuter une campagne regroupée au checkpoint de chantier et corriger sans lancer une CI par commit.


### C6 — Empreinte de preuves physiques Android
Inspection bornée des entrées, ouverture NOFOLLOW, identité du répertoire et rejet des alias connus. Empreinte SHA-256 canonique du journal et des enveloppes complètes affichée et exportée, uniquement si inspection réussie. Empreinte ≠ signature, autorisation ou récupération physique démontrée. Tests ajoutés, non exécutés (validation groupée C6).


### C6 — Cohérence des preuves Windows
Rapport composite journal/secteurs/manifeste, avec empreinte de journal et contrôle de stabilité, séquence invalide refusée hors marqueur RecoveryRequired conservé. Le rapprochement BIN relit chaque enveloppe avec son empreinte issue d'un seul snapshot et revalide l'ensemble avant restitution, sans rescanner tous les secteurs pour chaque secteur. Tests écrits non exécutés.


### SAE J1979 — Cohérence du décodage ELM/J2534
Le PID 32 est signé sur 16 bits à 0,25 Pa/bit (SAE J1979 APR2002, tableau B23), sans biais de 32768. Contrôle exact des longueurs des PIDs connus côté J2534, rejet du bit de continuation à la page E0. Cas limites et réponses tronquées/surnuméraires ajoutés aux tests non exécutés.

- J1979 : relecture hôte hors ligne des exports live Android, Windows et Python, recalcul des mesures, vérification des cycles, VIN, bitmaps, source et fragments legacy, comparaison de statistiques de même canal sans synchronisation ni verdict physique. `verify-live` / `compare-live`, tests ajoutés non exécutés. Correction statique du type nullable de la sélection Android. C6/J1979 restent ouverts.

- Android J1979 CAN : découverte fonctionnelle PID00 à protocole fixe, sources 11/29 bits, conflits et réponses négatives, sélection explicite et nouvelle découverte avant lectures séparées, VIN initial/final pour chaque calculateur, inventaires et lecture Mode 01/02/03/06/07/08-support/09/0A, journal brut et JSON propriétaire. Aucune mutation, aucune preuve de couverture du véhicule. Tests écrits non exécutés ; C6 et J1979 restent ouverts.

- C6 : parité hôte CDJ/1, contrôle CRC/états accessibles/identité, lecture stable à deux acquisitions, rapprochement des rapports Android/Windows avec le binaire, inspection de suites explicitement ordonnées sans reconstruction des états manquants ni authentification. Aucun accès matériel, aucun droit de programmation ou reprise, régressions écrites non exécutées.

- J1979 : vérification hors ligne des campagnes CAN réseau Android/Windows/Linux, relecture des trames PID00, classification et sélection explicite, rejeu des plans de lecture par ECU et recalcul des observations, inventaires, DTC et mesures. Continuité bitmap Windows distincte d'un PID de mesure. CLI verify-network, régressions écrites non exécutées.

### Relecture indépendante des rapports de récupération Android / Windows

La CLI hôte `verify-recovery-report --report assessment.json --journal transaction.journal --output verification.json` relit les secteurs originaux et le journal, compare les empreintes du rapport exporté, l'identité déclarée, l'état et les compteurs d'audit, et la couverture des secteurs. Pour un rapport Windows incluant une comparaison positive du BIN E39/E39A, fournir `--original-bin`. `--vin` impose une identité attendue indépendamment du rapport. Un rapport négatif ou incohérent ne devient jamais une validation positive ; aucun accès ECU ni autorisation de restauration. Les régressions ont été écrites, pas exécutées avant le gate C6.
