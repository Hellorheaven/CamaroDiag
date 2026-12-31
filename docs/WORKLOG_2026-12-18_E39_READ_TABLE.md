# FlexFuel E39 — lectures de l’OS 12648907, 18 décembre 2026

Reprise de la PR 139 à d8128026b5413d5cc88048af2d2c8e16dfe5ae52. Sources relues dans les journaux E39_LITERAL_SCAN, E39_STORE_TRACE et E39_7C_INDIRECT. Analyse indépendante en lecture seule du BIN original de 3 Mio de l’archive du 17 décembre. Aucune copie de BIN ou de HPT ajoutée au dépôt.

- SHA-256 du BIN `ea44da6299bd981df99e0664f6f72c0a3245c740c0b6f66d9c1373d0e915f854`
- SHA-256 à partir de 0x80000 `95922425e2ccea5f4ea5e0fc5abb6950d661952fc4564df60a12d4bcbbc4e543`

## Table de lecture et deux pistes VAT

Le gestionnaire 0x22 à la position de fichier 0x240F24 traite séparément FE00–FE3F et FF00–FF3F. La recherche à 0x242228 utilise une borne supérieure inclusive 0x3C3. Les 964 identifiants 16 bits big-endian à 0x242E38 sont strictement croissants. Le même index sélectionne un pointeur à 0x2435C0 et une longueur à 0x2444D0. Les 964 pointeurs sont alignés dans la zone OS, les longueurs vont de 1 à 13 octets.

- 20A3 figure à l’index 501, gestionnaire 0x12B524, un octet utile. Le chargement à 0x12B538 lit un mot de 16 bits relatif à r14, déplacement 0x1E8E. L’appel à 0x25280C avec limite 0x7F8 donne min(255, plancher(brut × 256 / 2040)). Seul l’octet résultant est déposé dans la réponse. Par exemple 0x5A correspond à 718–725 inclus, et 0xFF à 2033–65535. Ces intervalles concernent le BIN de référence. L’unité physique reste à confirmer.
- Le stockage à 0x12BB60 peut copier cette variable vers r14+0x1E90. Un autre chemin, à 0x12BB80–0x12BB84, y copie la valeur candidate de fréquence par défaut issue de 0x4831E. La lecture 20A3 porte sur la première variable, distincte de cette destination. Elle ne permet pas de relire directement ECM 3145.
- 4D04 est absent entre les entrées 3A06 et 9005. L’observation VAT explicite existante reste distincte et brute. L’absence de ligne dans cette image ne prouve pas l’absence universelle de prise en charge.

## Croisement statique des chemins

Relevé indépendant de l’inspecteur par parcours des branches et appels directs avec retour possible et résolution du switch vérifié 7C. Union sur les positions d’instruction, hors hypothèses de cibles calculées. Les 24 lectures numériques des sept champs ont été recherchées par position de chargement, en excluant les constructions d’adresse seules.

| Groupe | Entrées | Instructions distinctes | Sites de branchement non résolus | Lectures retrouvées |
| --- | ---: | ---: | ---: | ---: |
| 22 statique | 964 | 15 538 | 39 | 0 sur 24 |
| 3B | 28 | 3 664 | 5 | 0 sur 24 |

Aucun dépassement du budget de 100 000 instructions par entrée. Le groupe 22 comprend 37 branchements conditionnels via LR, un appel via CTR et un autre branchement non résolu. Côté 3B, deux branchements conditionnels via LR et trois appels via CTR restent distincts. Les 28 parcours 3B atteignent respectivement à 23, 12 et 9 reprises les trois sites de stockage RAM déjà documentés, avec recouvrement entre groupes.

Les deux appels à 0x89DA8 et 0x89DE0 utilisent des emplacements relatifs à r13. Le chemin d’initialisation observé à 0xA82C0–0xA82C8 et 0x9A1B0–0x9A1C0 donne deux cibles candidates à 0xC6E08 et 0xC6DB0 via la table à 0x8230C. Leur sélection effective dépend de l’état courant. Le troisième appel à 0xC6B78 dépend d’un descripteur sélectionné dynamiquement. Ces hypothèses n’ont pas été injectées dans les parcours.

## Intégration 2.1.2

- e39_diagnostic_dispatch.hpp et test_flexfuel_cross_os.cpp couvrent la table statique, les sites partagés et les limites du graphe.
- GmlanFlexFuelCandidateRead.kt, NativeFlexFuelVatProbe.cs et gmlan_identity.cpp vérifient la taille de 20A3. Les rapports et interfaces séparent les deux niveaux de preuve. Aucun nouvel identifiant physique interrogé.
- FlexFuelIdentityAuditPanel.kt présente l’intervalle brut uniquement après confirmation finale de l’identité. E39FlexFuelCandidateInventory et son panneau regroupent les sept références avec leurs comptes de lectures. Le test obsolète du panneau pointe désormais vers son hôte réel, cohérent avec FlexFuelObdParameterStatusPanelTest.
- Régressions préparées pour la recette groupée. Aucune compilation, exécution de tests de release, interrogation véhicule ou écriture. Aucun des sept contrats OEM de programmation démontré.
- Prochaine preuve utile sur banc autorisé, comparer 20A3 à une mesure de fréquence indépendante et simultanée, en consignant le comportement de repli. Examiner les chemins de copie RAM et les définitions constructeur de la calibration exacte.
