# SAE J1979 — clôture fonctionnelle après PR #117

Base immuable : `0916c922aa193a7f848eb0fa06de4b37946c749f`. Campagne Debug complète réussie sur son parent PR `d34aafeec247ac7d88919bddc8d6014c8f40c95c` ([48322692278](https://github.com/Hellorheaven/CamaroDiag/actions/runs/48322692278)), revue [48334384042](https://github.com/Hellorheaven/CamaroDiag/actions/runs/48334384042). Ne pas relancer ces campagnes pour ce document. Release [48336289991](https://github.com/Hellorheaven/CamaroDiag/actions/runs/48336289991) distincte.

## État vérifié dans les sources
- Mode 05 historique : les trois moteurs `ElmJ1979LegacyRead.kt`, `ObdJ1979LegacyScan.cs`, `j1979_legacy_scan.cpp` vérifient les réponses 45/TID/masque capteur, longueurs 4 ou 6 selon TID. Ce mode n'est donc pas absent. Vérifier exhaustivité des définitions et unités historiques et chemins de bout en bout ; ne pas réimplémenter le parseur.
- Mode 08 : `ObdJ1979Mode08Definition.cs` distingue disponibilité et qualification ; TID 01 qualifié au niveau définition, autres TID provisoires ; TID 02/03 restent non exécutables dans la base 2.1.0 ; la décision propriétaire du 09/12 rouvre leur implémentation complète. Pas de recette physique déduite.
- Mode 01 : `ObdJ1979DocumentedCatalogue.cs` offre un catalogue déclaratif avec édition et empreintes ; présence du moteur ne prouve pas exhaustivité des données.

## Critères restants à prouver (ne pas confondre absence de preuve et absence de code)
- [ ] Inventaire exhaustif par édition applicable des services 01–0A, sélecteurs, longueurs, unités, valeurs réservées et références SAE/GM ; juillet 2026 exclu. Établir la différence exacte entre catalogue documenté et référence, y compris 9–12 cylindres.
- [ ] Matrice fonction × transport × plateforme (Android, Windows, Linux, CamaroDiag Connecteur) : identifier les chemins réellement raccordés, distinguer non applicable et non implémenté ; CAN 11/29, ISO 9141-2, ISO 14230 et J1850 selon profils et matériel.
- [ ] Vérifier Mode 05 historique, Mode 06 UASID/MID/TID et variantes non-CAN, Mode 09 InfoTypes, Mode 02 et PID complexes ; corriger uniquement les écarts documentés.
- [ ] Vérifier séparation inventaire/exécution des Modes 04/08, consentements, corrélation ECU, refus et annulation ; qualifier TID 02/03 selon le nouveau contrat ci-dessous avant activation.
- [ ] Recette logicielle positive/négative des écarts corrigés puis un checkpoint groupé ; tests matériels séparés, sans prétendre à une certification universelle.
- [ ] Vérifier reliquats Android #120/#121 selon priorité propriétaire ; conserver C1/C2/C4/C6/C8 et #110 ouverts selon leurs critères.

## Suite
GMLAN prioritaire avant finalisation J2534, selon #113 ; réutiliser les transports existants. Une PR active, deux branches maximum. Appellation utilisateur : CamaroDiag Connecteur. Ne pas déclarer J1979 complet sans preuve ; aucune publication ou fusion suivante implicite.

## Mode 08 — nouvelle décision propriétaire du 09/12/2026
Objectif : rendre TID 02 et 03 fonctionnels, et non simplement inventoriés. La dérogation provisoire de la 2.1.0 n'est plus un objectif de clôture de la PR #122.

- TID 02 : régénération FAP. SAE J1979DA OCT2011, annexe F, p.130 : https://www.academia.edu/27708026/2011_List_of_Universal_parameters_pdf . Contrat CAN sans record A–E ; transports historiques record fixe nul ; conditions d'activation et d'arrêt propres au constructeur. Ne pas inventer de seuils, exiger un profil OEM applicable et une recette sûre en atelier.
- TID 03 : réinitialisation de l'incitation antipollution après réparation. Identification et correspondance E003 confirmées par Au Group Electronics, manuel Rev A, tableau 4-12 p.29 : https://auelectronics.com/downloads/usermanual_simobd2can_reva.pdf#page=29 . Ce simulateur ne prouve pas le format normatif exact ni les conditions OEM. Recherche annexe F postérieure à 2011 indispensable. Contexte réglementaire : https://eur-lex.europa.eu/legal-content/en/TXT/?uri=CELEX%3A32008R0692 (annexe XVI, §8.4) ; réinitialisation après réparation uniquement, jamais suppression permanente des restrictions.
- [ ] Définir profils applicables et preuves de préconditions, intégrer aux quatre plateformes, réutiliser inventaire/consentement/corrélation existants. Vérifier état avant/après, distinguer demande acceptée et opération achevée ; aucune répétition automatique après réponse incertaine.
- [ ] Tests hors ligne des refus, mauvais ECU, absence de support, conditions non satisfaites, interruption ; qualification physique séparée. Ne pas activer un contrat incomplet. J1979-2 reste distinct.

### Audit ciblé Windows — 09/12/2026
`ObdJ1979Mode08Definition.cs` possède déjà RequestPayload(2), ClassifyExchange, Classify, AssessDpf, CompareDpfState et AssessInducement. Ne pas dupliquer ces moteurs. AssessDpf et AssessInducement refusent actuellement toute autorisation d'activation. DocumentaryKey(3) identifie le TID mais Key(3) ne fournit pas de contrat exécutable. Les PID DPF 78/79/7A/7B/7C/8B/98/99 et les PID incitation 94/C6/C8 sont déjà exploités en lecture selon leurs définitions. Une transition d'état observée n'est pas une preuve de réussite de la réparation.
Sources complémentaires : SAE J1979DA_201702 https://saemobilus.sae.org/standards/j1979da_201702-j1979-da-digital-annex-e-e-diagnostic-test-modes ; SAE J1979DA_201905 https://saemobilus.sae.org/standards/j1979da_201905-j1979-da-digital-annex-e-e-diagnostic-test-modes ; manuel Au Group Rev C 2025 https://www.auelectronics.com/downloads/usermanual_simobd2can.pdf . Les pages publiques SAE indexent les annexes mais ne livrent pas ici la table normative TID 03. Acquérir une édition applicable antérieure à juillet 2026 et confronter la table exacte, puis intégrer uniquement les écarts. Aucun format TID 03 déduit par analogie avec TID 02.

### Recoupement J1699 et premier profil constructeur — 09/12/2026

- SAE J1699-2 SEP2017, p.132, §9.2.35/36, cas 30108000/30108001 : https://www.normsplash.com/Samples/SAE/149495733/SAE-J-1699-2-2017-en-2.pdf#page=6 . Extrait vérifié : découverte des TID du service 08 en CAN 11/29 bits à 500 kbit/s ; le cas publié vérifie le support du TID 01. Ne démontre pas la commande d'exécution des TID 02/03. Les deux variantes d'adressage existent déjà dans les tests de découverte.
- SAE J1699-3 APR2021 : https://saemobilus.sae.org/standards/j16993_202104-vehicle-obd-ii-compliance-test-cases . Référence de conformité du véhicule et non catalogue normatif des TID. Implémentation de référence v17.00.00 (31/08/2021) : https://sourceforge.net/projects/j1699-3/files/j1699/j1699-17.00.00/ ; notes de version indiquant l'intégration de J1979DA_201905. Le contenu ZIP n'a pas pu être téléchargé depuis l'environnement de travail. Ne pas attribuer à son code des contrats non lus. Dépôt CVS également disponible : https://sourceforge.net/p/j1699-3/code/ . Licence GPL : comparer les comportements, sans incorporation automatique du code.
- Manuel GM 2010 G/H Full Size Van, pages A-42 à A-44 : https://www.gmupfitter.com/wp-content/uploads/2021/05/2010_GH_Van_Elec_1_7_D1_100813.pdf#page=52 . Conditions de fonctionnement et de sécurité, arrêt et observation de la régénération documentés pour cette application uniquement. Évaluateurs documentaires Android, Windows et Linux : profil GM-GH-2010-DIESEL-SERVICE-REGENERATION. Ils distinguent vérifié/satisfait, non satisfait et inconnu ; exigent notamment une indication de procédure d'atelier, des conditions et capteurs attribués, une vérification humaine et un DTC actif pertinent sans autre DTC actif. Cette dernière exigence est volontairement conservatrice. Ils ne sont pas raccordés à une commande physique ni à une interface utilisateur, et leur résultat ne vaut ni qualification d'un véhicule ni autorisation TX.
- GM TechLink, décembre 2017, p.3 : https://techlink.mynetworkcontent.com/wp-content/uploads/2018/01/GM_TechLink_24_Mid-December_2017.pdf#page=3 . Distingue la régénération de service d'une régénération différée et documente des différences entre applications LWN, L5P et LH7. Ne pas transposer les seuils du profil 2010 à ces véhicules.
- Lacunes persistantes : lien exact entre commande SAE TID 02 et procédure GM, correspondance PID/paramètres OEM par ECU et CALID, contrat F du TID 03, procédure de réinitialisation après réparation, intégration UI/transport, recette groupée et qualification physique. Les tests ajoutés n'ont pas encore été exécutés. Ne pas déclarer la clôture du lot.

### Fiche documentaire GM — interface et CLI hors ligne

Android : fiche accessible depuis le diagnostic OBD, sans connexion, avec préconditions et contrôles après intervention. Windows et Linux : même commande, sortie JSON sur stdout, code 0 si le document est analysable (même si les conditions ne sont pas satisfaites), code 2 en cas de rejet sur Windows ; aucun adaptateur ouvert.

Exemples :
```sh
CamaroDiag.J2534Bridge.exe --assess-j1979-gm-dpf worksheet.json
camarodiag-native --assess-j1979-gm-dpf worksheet.json
```

Entrée minimale pour une analyse incomplète :
```json
{
  "schema": "camarodiag-gm-dpf-worksheet-v1",
  "profile": "GM-GH-2010-DIESEL-SERVICE-REGENERATION",
  "preflight": {}
}
```

Les champs non fournis ou null restent inconnus. Le document peut contenir un objet completion avec before/after (vin, ecu_identity, calibration_id, captured_at_ms, completed_regenerations) et procedure_completed, p2002_verification_passed, post_service_fluid_levels_verified. Les deux CLI rejettent les champs inconnus et dupliqués ; elles ne produisent aucune commande ECU. La sortie inclut SHA-256 de l'entrée, résultats par contrôle et indicateurs explicites de non-autorisation. Le profil reste limité à la documentation GM G/H diesel 2010 ; la correspondance SAE TID 02 et le contrat exact TID 03 restent à qualifier. Les tests de parsing ont été ajoutés aux suites existantes, sans exécution CI intermédiaire.

### Audit de conservation SCR (PID 88) — rotation de bloc

SAE J1979-DA OCT2011, tableau B115, p.84 : https://zpost.com/forums/attachment.php?attachmentid=1460101&d=1468796937#page=84 . Les moteurs Android, Windows et Linux contrôlent désormais la cohérence de deux observations du même ECU, dont le contexte et la distance entière parcourue ont été vérifiés indépendamment, y compris au passage d'un bloc de 10 000 km au suivant. Le compteur terminé reste borné par la distance parcourue avant la frontière ; les motifs historiques et les deux blocs antérieurs encore conservés doivent être déplacés sans perte. Deux ou trois rotations permettent désormais de contrôler uniquement les blocs historiques encore communs aux deux observations ; le résultat CONSISTENT_RETAINED_HISTORY ne certifie pas les blocs disparus ni les événements intervenus entre les captures. À partir de quatre rotations, aucun bloc initial n'est encore conservé et le résultat reste ROTATION_UNVERIFIED. Une nouvelle raison enregistrée à zéro kilomètre entier est signalée comme non vérifiée, et non comme anomalie démontrée. Les tests de parité couvrent les limites, la perte de données, la distance et le contexte. Aucun effacement de l'historique, aucun lien causal avec un TID 03 et aucune qualification de réparation ne sont déduits de ce contrôle. Campagne groupée non exécutée.

### Revue SCR conditionnelle hors ligne
Windows et Linux partagent la commande `--audit-j1979-scr-history BEFORE_HEX AFTER_HEX DECLARED_KM`. Android expose `ObdMode08Definition.reviewScrHistoryHex`. Les deux réponses sont des PDU applicatifs complets de 15 octets, en hexadécimal majuscule sans séparateurs. La distance entière positive ou nulle est déclarée par l'opérateur. Exemple sur données synthétiques :

```sh
camarodiag-native --audit-j1979-scr-history 4188812143000A270E0014001E0028 418800303200000000000C0014001E 2
```

La sortie JSON `camarodiag-j1979-scr-history-review-v1` indique `CONSISTENT_SINGLE_ROTATION` pour cet exemple, `conditional_only: true`, `context_verified: false` et `reinitialization_verified: false`. Les hypothèses de même ECU, ordre chronologique et distance ne sont pas prouvées par ces entrées ; aucun adaptateur n'est ouvert. Le résultat ne constitue ni une recette de réparation ni une autorisation du TID 03. Tests de parité et de rejet des arguments ajoutés, non exécutés.

### Accès Android à la revue SCR
Le diagnostic OBD propose un bouton « Contrôle de l’historique SCR (PID 88) », y compris sans adaptateur connecté. Les réponses validées dans le rapport TID 03 sont sélectionnables pour copie. La boîte de dialogue compare deux PDU complets et la distance déclarée, accepte les octets séparés par des espaces et normalise la casse sans altérer les octets. Les résultats sont localisés FR/EN ; aucune communication ECU ni conclusion de réparation. Les tests de parsing, de dépassement des bornes et de comparaison conditionnelle sont ajoutés, non exécutés.

### Mode 09 — InfoType 17, données de distance et consommation (OBFCM)
Le manuel Au Group Electronics Rev C, mai 2025, tableau 4-13 p.34, documente 16 octets de données pour ITID 17 : https://www.auelectronics.com/downloads/usermanual_simobd2can.pdf#page=34 . Une capture Ford rapportée dans https://github.com/Anush-aj/obfcm/blob/main/obfcm/layouts.py confirme un exemple CAN avec un octet 01 et quatre groupes de 4 octets, mais son auteur marque le layout universel non vérifié. Le document ACEA publié au Bundestag, p.26, confirme une résolution de 0,01 L/bit pour le carburant cumulé, sans établir tous les offsets : https://www.lobbyregister.bundestag.de/media/2d/5e/332925/Stellungnahme-Gutachten-SG2407100009.pdf#page=26 . Android, Windows et Linux inspectent désormais hors ligne cette enveloppe observée de 19 octets, conservent les quatre groupes hexadécimaux sans conversion physique et indiquent layout_status=UNVERIFIED. Le contrat d'acquisition live et les anciens schémas de campagne restent inchangés. Tests de parité et de refus ajoutés, non exécutés. Il reste à vérifier la définition SAE complète, y compris les valeurs indisponibles, les offsets et les variantes. Le manuel Innova 5160RS p.31 confirme le rôle de TID 03 et les préconditions propres au constructeur, mais ne publie pas ses octets de commande : https://www.manualslib.com/manual/3983612/Innova-Fixassist-5160rs.html?page=37 .

La revue SCR conditionnelle fournit aussi `inducement_transition` dans les deux CLI et un libellé FR/EN sur Android : `OBSERVED_ACTIVE_TO_INACTIVE`, `OBSERVED_INACTIVE_TO_ACTIVE`, `OBSERVED_STILL_ACTIVE`, `OBSERVED_STILL_INACTIVE` ou `UNVERIFIED` si un enregistrement est invalide. Ce champ décrit le bit d'état courant des deux réponses indépendamment du contrôle de continuité historique. Un changement observé ne prouve ni la réparation ni la causalité du TID 03. Les tests de parité couvrent les quatre transitions, une réponse invalide et une distance incohérente. Non exécutés à ce stade.

### Rejeu CAN Mode 08 : ambiguïté persistante
Lorsqu'une demande Mode 08 non résolue est interrompue par une autre demande ou une diffusion, les réponses ultérieures sur ce canal physique restent non attribuables dans la capture, faute de frontière de session fiable. Une diffusion Mode 08 antérieure rend également ambiguës les observations physiques ultérieures du même bus et du même format d'identifiant. Un autre ECU ou un autre bus n'est pas contaminé par l'ambiguïté d'un canal physique. Choix conservateur : des réponses potentiellement valides peuvent rester non corrélées ; aucune autorisation ni conclusion de routine. Trois tests de régression ajoutés, non exécutés.

### Admission des mesures PID 88 dans le rapport TID 03
Les trois moteurs appliquent désormais le contrôle de cohérence d'un enregistrement SCR à lui-même avant de projeter ses états, compteurs et PDU de comparaison dans l'évaluation TID 03. Si les compteurs dépassent les bornes du bloc ou si la distance sous incitation dépasse la distance du bloc courant, aucune projection PID 88 n'est publiée dans cette évaluation. Les réponses brutes du scan, la disponibilité TID 03 et les mesures indépendantes des autres PID restent conservées. Les tests de parité couvrent les bornes des quatre compteurs de distance, les compteurs actifs incohérents et la conservation des données de réactif. Tests écrits, non exécutés.

Le classificateur CAN sélectionné du firmware commun ESP32-S3/STM32 applique les mêmes bornes de compteurs PID 88 que la projection TID 03 des hôtes. Le rejeu historique générique reste inchangé. Les trois moteurs de comparaison donnent désormais priorité à une contradiction des blocs antérieurs sur un changement non concluant à distance entière nulle. Tests de limites et de priorité ajoutés ; compilation et campagne groupée non exécutées.

### Mode 09 — parité des réponses longues firmware / CJ/1
Le classificateur CAN sélectionné commun ESP32-S3/STM32 accepte désormais les 255 éléments du compteur CALID (16 octets par élément, PDU maximal 4083 octets) et CVN (4 octets par élément, PDU maximal 1023 octets). Les CALID doivent comporter un texte ASCII non vide et non uniquement composé d'espaces, suivi éventuellement de zéros de bourrage. Le classificateur historique générique conserve ses anciennes limites de 16/64 éléments ; les lecteurs CJ/1 Android, Windows et Linux acceptent les nouveaux enregistrements longs avec validation du format, sans changer l'admission des anciennes réponses courtes. Tests de toutes les valeurs non nulles du compteur, de reconstitution ISO-TP maximale, de séquence modulo 16 et de rejeu des journaux ajoutés. Aucun accès physique ni validation groupée effectués.

### Diagnostic USB : InfoTypes 10/11/12 et contrôle Mode 02
La projection courante Android et Windows affiche désormais les InfoTypes CAN 10 (identifiant du protocole), 11 (révision GTR) et 12 (cycles avec injection de carburant), uniquement depuis une réponse RAW conforme au format déjà implémenté. Le lecteur Linux décode déjà ces enregistrements dans sa projection CJ/1. Les méthodes historiques Kotlin/C# restent inchangées ; aucune promotion du statut RAW ni validation physique implicite. La vue diagnostic Android continue de filtrer par l'inventaire annoncé. Le classificateur firmware de lecture explicite Mode 02 réutilise également les contrôles de longueur du parcours CAN sélectionné pour la trame zéro ; les autres numéros de trame restent bruts, sans extrapolation de layout. Tests de projection, de rejet et de séparation des trames ajoutés, non exécutés.

### Mode 09 — cohérence des observations répétées par ECU
Les projections réseau et physique Android regroupent désormais les observations d'un même InfoType hors VIN au sein du même calculateur. Un doublon strictement identique et intégralement redécodable n'est publié qu'une fois ; une réponse différente, un échec ou une incohérence avec le décodage conservé exclut l'ensemble du groupe de la projection concernée, sans supprimer les échanges bruts. Les observations initiale et finale du VIN restent séparées. La projection Windows des informations étendues historiques applique également cette règle de cohérence ; la projection additionnelle 10/11/12 la possédait déjà. Le rejeu natif Linux impose déjà l'ordre exact des demandes : un test dédié vérifie le rejet des répétitions de CALID. Tests ajoutés, non exécutés ; aucune preuve physique nouvelle.

### Mode 09 — parcours CAN Linux général
Le parcours courant `j1979_can_classify_live_read` accepte les 255 éléments CALID/CVN, avec contrôle du nombre exact d'octets et des champs CALID non vides. Le rapport JSON restitue tous les éléments des réponses acceptées. Le classificateur historique `j1979_can_classify_read` conserve les anciennes limites 16/64 ; le rejeu distingue les nouveaux enregistrements longs RAW et les refus historiques, sans changement de schéma ni de réponse brute. Tests ajoutés pour les 255 valeurs du compteur, les réponses tronquées ou surnuméraires, le dernier CALID vide, et une campagne synthétique complète avec export/rejeu des deux InfoTypes maximaux. Tests non exécutés ; pas de qualification matérielle.


### Recoupement complémentaire Mode 08 — 09/12/2026
- Alliance for Automotive Innovation, catalogue public : https://portal.autosinnovate.org/obd-certification-public-access/ ; version J1699-3 17.07.02 datée du 10/07/2025, antérieure à l’édition exclue. Le catalogue est indexé mais la page de téléchargement et le contenu du logiciel n’ont pas été accessibles. Respecter les conditions de licence ; aucune définition TID 03 déduite.
- SAE J1979 FEB2017, §7.8.1 et §7.8.3.2, pages 79–81 : https://www.normsplash.com/Samples/SAE/127259432/SAE-J-1979-2017-en-2.pdf#page=9 . L’annexe F définit les octets propres à chaque TID ; le document général ne suffit pas à autoriser TID 03.
- Relecture GM G/H 2010 A-43/A-44 : distinguer conditions d’admission et phases de la procédure atelier ; le compteur final et la vérification P2002 restent des preuves distinctes du simple retour à l’état inactif. La vérification P2002 dans la fenêtre OEM après régénération et la chronologie des contrôles doivent encore être raccordées aux preuves horodatées. La fiche reste documentaire ; aucune équivalence SAE/OEM démontrée.
- Correction Android/Windows/Linux : une température EGT physiquement impossible (au zéro absolu ou en dessous) ne satisfait plus le contrôle de borne haute. État UNVERIFIED, aucune nouvelle limite constructeur ni autorisation TX. Tests de parité ajoutés, non exécutés.
