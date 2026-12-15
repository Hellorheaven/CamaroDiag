# CamaroDiag — journal de reprise 15/12/2026

## Règles de session
- Branche de travail existante : `chore/unified-ci` ; `main` est l'autre branche. Aucune nouvelle branche créée.
- Aucune opération Firebase, aucune release, aucun test de release par commit.
- Séparer code écrit / source analysée / validation compilée / validation sur véhicule.
- Ne pas réintégrer de code tiers OpenDash ou émulateur SH705x ; seulement des méthodes indépendantes.

## Réalisations de cette reprise
1. Nouveau `communication/.../FlexFuelOfflineBytePatch.kt` (commit `8e5d9ce43ea580aaec1199c6c3d204baa7bf5807`) :
   - préparation entièrement hors ligne des modifications d'octets,
   - SHA-256 source exigé, valeurs originales exigées, rejet des chevauchements, du changement de taille et des modifications nulles,
   - copie en mémoire seulement, liste de différences et SHA-256 du résultat ;
   - **aucun chargement automatique de paramètres candidats, aucun accès ECU ni autorisation de programmation**.
2. Tests source `FlexFuelOfflineBytePatchTest.kt` (commit `500a9ff4c1829feca520fe7d67933b5f15dd3584`) couvrant prévisualisation, refus d'empreinte, refus d'octets inattendus, chevauchement, hors limites, taille et no-op. **Non exécutés**, conformément à la campagne groupée de release.

## Vérification des anomalies de recette 2.1.1
- #137 console CAN : commentaires du ticket signalent des correctifs déjà intégrés dans la PR #139, y compris refus ATMA sans prompt, restauration de session, disponibilité du sélecteur. **Recette réelle et CI groupée non réalisées**. Ne pas traiter comme bug corrigé physiquement.
- #138 Odomètre : audit visible et états de réponse intégrés selon ticket, mais aucun DID propriétaire kilométrique confirmé sur ce véhicule. Pas de valeur 0 de substitution. **Recette réelle restante**.
- Autres menus à vérifier dans la campagne groupée ; ne pas inventer de résultat matériel.

## Corpus 2012 lu, conclusions établies avant cette reprise
Source : `CamaroDiag-Knowledge/pending/analysis/firmware/chevrolet/camaro/2012/CONCLUSIONS-2012.md`
- 3 ECM LFX OS 12648907, deux jeux de calibration ; les dumps peuvent différer même lorsque six segments nommés correspondent.
- 266 différences de calibration A/B, dont 13 Speedo, 174 EngineDiag, 79 Engine ; déduplication du binaire brut uniquement par empreinte complète.
- Matrice `lfx-2012-calibration-vs-flexfuel-matrix-v1.json` : 15 octets candidats FlexFuel identiques entre A/B/C, mais attribution sémantique NON confirmée ; ce ne sont pas des offsets ou valeurs autorisés pour modification.
- Aucun VIN, révision chronologique ou type de transmission ne peut être déduit de ces seules différences.

## Études GDS2 / OpenDash relues
Sources : `gds2-calibration-history-v1.json`, `gds2-dtc-and-polling-evidence-v1.json` et `gds2-independent-methods-v1.json` dans Knowledge.
- Historique CAL/CVN : candidat 92 octets, dix slots de 9, deux schémas possibles ; comparaison hors ligne déjà codée Android/Windows/Linux, aucun service de lecture Camaro confirmé.
- Catalogue : 126 variantes, associations DTC et profils de polling **candidats** ; les clés numériques de polling n'ont pas de sens/unité validé. Ne jamais transformer les fréquences candidates en configuration live sans capture.
- OpenDash : méthode de diagnostic dynamique et de streaming documentée sur Opel/Denso ; ni les identifiants, ni le cadencement, ni les définitions ne prouvent la prise en charge Camaro E39.
- Émulateur SH705x : approche J2534 intéressante, architecture CPU incompatible avec E39/E39A ; ne pas prétendre avoir une émulation GDS2 Camaro.
- Aucune API GDS2 de téléchargement firmware Camaro vérifiée.

## Points non terminés — prochaine reprise
1. Brancher le préparateur de patchs hors ligne à une interface de prévisualisation **uniquement après qualification indépendante des offsets, largeurs, valeurs et empreintes exactes par OS/calibration**. Une modification de dump hors ligne n'implique pas qu'on puisse écrire dans l'ECU.
2. Poursuivre la recherche de références de code E39/E39A et la sémantique des 15 octets candidats ; aucune valeur ou adresse inventée.
3. Étendre l'index corpus avec identité de dump vs identité de segments et provenance. Ne pas mélanger variantes moteur/TCM.
4. Qualifier les candidats GDS2 sur des captures d'interopérabilité autorisées, par ECU exact, sans TX inconnu ni code tiers recopié.
5. Conserver #137 et #138 dans la campagne de release unique, avec tests physiques utilisateur, sans bloquer les développements indépendants.

## Statut de validation
- Écriture GitHub : deux commits nouveaux confirmés.
- Compilation, tests unitaires, tests sur véhicule : **non exécutés pendant cette reprise**.
- Aucun firmware flashé ; aucun accès ECU ; aucun corpus signé publié.

## Reprise suivante — travaux concrets (15/12/2026)

### FlexFuel : recoupement indépendant hors ligne
- `FlexFuelOfflinePatchReview.kt` (commit `b18a1cceb5e1a0b0e5a78771cef7223b580b5e58`) prend la prévisualisation générée par `FlexFuelOfflineBytePatch` et la compare au moteur d'observation E39 existant.
- Le résultat est refusé pour un dump non reconnu, une taille courte, un octet hors des positions candidates, ou un changement dans les zones de contrôle. Aucun octet n'est émis vers le véhicule.
- `FlexFuelOfflinePatchReviewTest.kt` (commit `169af543f219d47e68e7989d7a73f4d02a75f8d4`) ajoute des cas de refus sur images non identifiées, sans exécuter de campagne.
- Ce rapprochement ne valide **ni la signification FlexFuel, ni l'algorithme de somme complète, ni le flashage E39**. Un contenu source dont la disposition candidate est cohérente peut encore être incompatible avec l'ECU réel.

### GDS2 : preuve de provenance du buffer local
- `GdsCalibrationHistoryPreview.kt` (commit `d2b46ad41a6cb59b2c7f558503da5a4e53fb2383`) conserve l'empreinte SHA-256 exacte des 92 octets originaux sans changer la sélection manuelle de l'ordre des octets ou du format.
- `GdsCalibrationHistoryPanel.kt` (commit `5016898255048db2cdad52359061300403f55793`) affiche l'empreinte ; libellés FR/EN ajoutés (commits `6bd59b1639828f3c2b0fc2ed42cb61a02eb79501`, `f12784a6ece36389f6c77b7eaa62c1b65fd955ab`).
- Tests source d'invariance de l'empreinte par format candidat et distinction de deux contenus (commit `a42219c9eb4da27d9d73f12816e45fdd3d3e7f57`), non exécutés.
- L'empreinte est une identité locale de contenu, **pas** une preuve de provenance constructeur, de compatibilité GDS2 ou d'historique ECU réel.

### Corpus Knowledge : contrôle des objets source
- Nouveau rapport `pending/analysis/firmware/chevrolet/camaro/2012/git-object-integrity-2026-12-15-v1.json` dans `Hellorheaven/CamaroDiag-Knowledge` (commit `766fef98af8e98cca3cbe5aa0907a66adfbb32ac`).
- Arbre Git Knowledge main `4874270073a5830df359d6c2ed82880046bac185` : cinq BIN 2012, cinq objets Git distincts ; trois ECM LFX OS 12648907 dont tailles 3 145 728 et 3 145 568 (deux).
- Cette vérification d'identité brute ne remplace pas l'analyse des segments, ne confirme aucun VIN et ne requalifie aucune référence du répertoire « flexfuel ».
- Rapport dans `pending` seulement ; aucune synchronisation automatique dans les connaissances signées.

### État et suivi
- Branche applicative inchangée (`chore/unified-ci`), aucune branche nouvelle.
- Correctifs #137 console CAN, #138 kilométrage déjà présents selon le suivi des tickets, toujours **non validés physiquement** ; pilotage à requalifier au banc utilisateur.
- Intégration IA : les modules locaux de dialogue, classement et brouillon restent présents. Aucun nouveau modèle ni service cloud déclaré opérationnel dans ce lot ; la validation de sources demeure obligatoire.
- Compilation, tests unitaires, tests de release et essais ECU : non exécutés dans cette reprise. Aucun travail Firebase.

### Durcissement de l'aperçu FlexFuel en mémoire
- `FlexFuelOfflineBytePatch.Preview.verifiedResultCopy()` refuse tout tampon modifié après calcul du SHA-256 et retourne une copie indépendante (commit `575b523f4682b200c5db00dbc636db2f461393ab`).
- `FlexFuelOfflinePatchReview` utilise désormais exclusivement la copie vérifiée (commit `5eafeb3503ceec089b053c39a713fded295ef66e`).
- Cas de régression ajouté pour mutation du résultat et copie indépendante (commit `abaafd0b3ea2ba1f1268929eef8e7c90355322c0`). Tests écrits, non exécutés avant la campagne groupée.

### GDS2 : empreintes bilatérales et API IA locale à permissions bornées
- La comparaison offline conserve désormais les **deux** empreintes SHA-256 d'entrée (commit `49d3759d2da5d08325c64ed519523a281d09d57e`).
- L'interface de comparaison affiche la paire d'empreintes et leurs avertissements FR/EN (commits `de8b72bd68e36f69637c4dd31c8aa050dbcf8452`, `1479e6e8fe5e74a196451c25a826b55d9b9c2d32`, `2f05ffe62de18351e0da229e52b5c8f70e89d4c1`). Tests source sur la conservation des deux empreintes (`8ec6e97b4982991824eee736c52e59d038c204b6`).
- `KnowledgeScanModel.prepareGdsHistoryComparison` (commit `26ecbdceca8ccbaaa473ca2ff236dad732f9e8b2`) construit pour Gemini Nano un paquet limité à des **compteurs et booléens** sans VIN, CAL, CVN, octets d'origine, identifiant bus, adresse ECU ou empreinte source.
- `AndroidKnowledgeModel.reviewGdsHistory` (commit `b08841f6a1e22ec7400793e69f46b54829cffc1b`) réutilise le backend Gemini Nano local existant, ses protections de session, expiration et validation d'une liste fermée de vérifications. Aucune alternative cloud ajoutée.
- Tests source pour la minimisation, l'absence de conclusion de reprogrammation et le vocabulaire modèle fermé (commit `a83ed78167f7cf7a1666805584b4f072b13702fe`).
- **Étape restante :** exposer la demande de revue IA GDS2 dans une interface explicitement opt-in, liée à l'identité et au cycle de vie, sans altérer la consultation hors ligne actuelle. Ne pas déclarer cette interface disponible avant raccordement.
- Toujours aucune qualification OEM, aucune programmation, aucun transfert des octets sources, aucune validation de release exécutée.

### Recoupement du travail IA avec Knowledge
- Rapport séparé `pending/analysis/diagnostic/chevrolet/camaro/gds2-local-ai-review-integration-2026-12-15-v1.json` créé dans le dépôt Knowledge, commit `e1c2cd246c277b38c3fa3b01613bc42a48e384cf`.
- Les preuves sont uniquement des références à des commits applicatifs et une liste exhaustive des données autorisées/interdites dans le paquet IA.
- Le modèle IA reste optionnel et local ; l'entrée GDS2 n'est pas encore reliée à un bouton utilisateur. Les résumés candidats ne remplacent ni les données source ni les preuves d'identité ECU.

### Recette 2.1.1 — accessibilité de Pilotage / Odomètre
- `ActionMenuGuideTest.kt` ajoute un contrôle de présence des deux routes de navigation pour propriétaire et non-propriétaire, de l'unicité de l'entrée Pilotage et du câblage de l'écran vers la sonde BCM (commit `5b9f01d4e5684cb5aebb74ee7ca711a9228d0b38`).
- L'accès effectif à des fonctionnalités premium conserve la politique de licence existante ; aucune dérogation autorisée.
- Ce test source n'établit pas le fonctionnement des commandes d'actionneur, ni la lecture kilométrique physique, ni une correction indépendante de la panne observée. La validation sur la Camaro reste dans la campagne de release.

## Reprise ultérieure du 15/12 — raccordement IA GDS2, corrections 2.1.1

### Défaut de compilation évité
- Audit de `AndroidKnowledgeModel.kt` : une méthode publique `reviewGdsHistory` avait été insérée à tort dans `Runner` avec une référence `runner` invalide. Déplacement de cette façade dans l'objet extérieur (commit `b63675f711f4e7a4ff7c2622ff57f5680c44824f`). Deux méthodes demeurent volontairement : moteur Runner + façade externe. Aucun test de build exécuté.

### Raccordement GDS2 → IA locale, opt-in
- Nouvelle UI `GdsHistoryAiReviewPanel.kt` (commit `834fdb14b291bfcc763db8159abf54df70cf7124`) avec deux actions explicites : vérifier la disponibilité Gemini Nano local, puis prioriser les vérifications documentaires. Aucun téléchargement automatique de modèle, aucun repli vers le cloud, aucune requête ECU.
- `GdsCalibrationHistoryPanel.kt` (commit `3e672b950084146508142d95af11c03e41d806d0`) ne propose cette UI qu'après comparaison locale de **deux buffers inchangés** et concordance des empreintes déjà calculées. Les changements de format, octets ou deuxième buffer réinitialisent la comparaison.
- Transmission du contexte de permission depuis l'écran Pilotage vers l'historique de trace GMLAN (commits `e58f52bf504b9a46633336a3a210d74105d3f24e`, `b6ffceec9211bf7dfa641c7b62615a61478a8002`). Le contrôle est présenté uniquement avec rôle propriétaire, licence confirmée et identité courante ; le code consulte l'identité de session déjà gérée, sans mutation Firebase.
- Annulation des travaux de modèle à la sortie du composant ou changement des empreintes/compte ; garde supplémentaire sur `Lifecycle.State.STARTED` et identité du compte avant/après l'appel asynchrone.
- Ressources EN/FR (commits `9201b281217bf63fd37ed62a5f736f95cee7e27b` et `85029d5f945d04529bb694f4b389a40ac88bcb1d`).
- Test de câblage et de garde ajouté, non exécuté (commit `e89dc1d6f2361ba7f5bf160b7915770e2a6e6504`).
- Rapport Knowledge `gds2-local-ai-review-integration-2026-12-15-v1.json` actualisé avec ces références (commit `be59af28bd87d14dce314504639bd6d4ffce4cd2`). Son statut demeure **code écrit, build et recette à faire**.

### Anomalies utilisateur 2.1.1
- #137 console CAN ELM327 : conserver les correctifs de refus ATMA, fin de surveillance, restauration OBD déjà dans la PR; vérifier sur appareil utilisateur avec la campagne de release.
- #138 Odomètre : ne jamais fabriquer un kilométrage total à partir de PID distance MIL/effacement ; matériels SW-CAN et identifiants propriétaires toujours à qualifier.
- Pilotage : menu présent et navigation sous couverture de tests source, mais aucune commande d'actionneur non qualifiée ne doit être déclarée opérationnelle.

### Suites immédiates
- Compiler/recetter **une seule fois au jalon de release** les sources Android/Windows/Linux regroupées, notamment la nouvelle UI IA GDS2.
- Étudier et qualifier les 15 octets candidats FlexFuel par références de code E39/E39A et mesures de provenance comparables ; aucune sémantique ou checksum complet présumés.
- Améliorer le mapping VIN/CALID/OSID dans le corpus à partir d'évidence vérifiée, sans déductions de compatibilité inter-OS.
- Ne pas toucher Firebase, ne pas créer de branche, ne pas publier de release ni promouvoir un rapport `pending` dans le corpus signé.

### Audit régression de la console et du kilométrage (lecture de source)
- `MainViewModel.startCanMonitor` conserve le slot de session pendant la capture ; `stopCanMonitor` attend `join` après annulation, avec fallback pour coroutine LAZY annulée avant démarrage. Aucun bug supplémentaire reproductible n'a été démontré à partir de la seule lecture de code ; ne pas créer un correctif spéculatif.
- `BluetoothObdManager.captureCanMonitor` borne l'attente de mutex à cinq secondes, journalise le refus du moniteur, tente la restauration OBD et vérifie le protocole réellement retrouvé. Les essais spécifiques ELM327 v1.5 restent une recette matérielle.
- L'inventaire kilométrique distingue route BCM/IPC théorique et preuve physique ; les routes SW-CAN restent marquées indisponibles lorsque le matériel ne les accepte pas. Pas de DID inventé.
- Le test `FlexFuelOfflinePatchReviewTest` gagne une image synthétique reconnue par marqueurs, un cas d'analyse positive des différences candidates et deux rejets (hors zone candidate, zone de contrôle), commit `3fa4a0892a5280e8a83b26954724bf321f190351`. **Les valeurs et marqueurs artificiels ne prouvent pas une configuration FlexFuel OEM.** Test source non exécuté.

### Corpus 2012 : comparaison complète/courte réellement exploitable dans Android
- Classe existante `Lfx2012SegmentEvidence` étendue avec `compareCrossLength` (commit `cc3f7333ed981f3b7bd6bd1aff9b73733c6c0965`). Profil strict : OS 12648907, deux tailles 3 145 728 et 3 145 568, six marqueurs connus **dans les deux sources**. Comparaison uniquement sur les positions logiques communes 160..3 145 727.
- `CrossLengthReport` distingue tailles, préfixes absents par source, longueurs comparées, différences par segment et région préalable. `rawFilesIdentical`, `missingBytesReconstructed`, `compatibleForProgramming` restent **false**.
- `KnowledgeAssetPanel.kt` (commit `9ba949d28449bb52d47c5a323789f5e8f4109d5a`) utilise le nouveau chemin dans le sélecteur local à deux BIN sans confondre avec `CalibrationVinResidualComparer` (qui reste **même taille uniquement**). Les buffers restent effacés en `finally`, aucun téléversement ni passage au modèle génératif.
- Un nouveau bloc de présentation indique les deux tailles, 160 octets non comparés et la différence des six segments. Le message de refus précise les deux modes disponibles (commit `7bf374d96b143924de0d415fed4fb5816d31c566`).
- Tests source pour comparaison bilatérale, zone de recouvrement, absence de reconstruction et marqueur invalide (commit `b528fbcafc6defadcddb2a5ef2842aeb36526f40`) ; tests de câblage UI (commit `1b0396522aa1d15283e7915b565149446772c225`). Non exécutés avant release.
- Rapport Knowledge `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-local-segment-corpus-integration-v1.json` actualisé (commit `f297b3d4a3abe687cbb33e54cad3a818348c03dc`), maintien du statut expérimental `pending`. Aucun lien chronologique, VIN ou compatibilité flash déduit.

### Corpus VIN LFX 2012 : résidu hors VIN même avec formats de tailles différentes
- `CalibrationVinResidualComparer.compareCrossLength2012` ajouté (commit `ddc5286575dae1139090ce431b1b377873873828`). Il refuse toute source non reconnue par l'alignement segmentaire E39 2012, les inventaires VIN candidats tronqués et tout couplage ambigu non présent aux mêmes coordonnées logiques.
- Sur la zone commune uniquement, il isole les différences appartenant à des fenêtres candidates ASCII de 17 octets, checksum ISO 3779 valide, WMI `2G1` et code d'année `C`, et calcule les autres différences sans supposer que le VIN candidat est le champ VIN ECU actif.
- Test source synthétique : deux VIN `2G1` factices valides à même offset, deux différences VIN et une autre différence pré-calibration, avec refus si marqueur source corrompu (commit `c257b14cab43e3cc256b6fafbdbe90f5f0d98bea`). Données factices uniquement, pas de VIN réel conservé.
- `KnowledgeAssetPanel` affiche côte à côte différences segmentaires, différences brutes sur recouvrement, dans/hors fenêtres VIN candidates (commit `d1d9e911384047620c511ef9a08e97b1cab558f1`) et réinitialise ces compteurs au changement de contexte (commit `0d1be317f642e4c1b6cc39341cf119bc501d1a2c`). Test de câblage mis à jour `17ec05f3cc93059642756cdf433c40e5aa904f25`.
- Rapport Knowledge `lfx-2012-local-segment-corpus-integration-v1.json` actualisé (commit `7d0fec370fa2d1aec4a31a0ee337b0f3bef29969`).
- Aucun VIN n'est transmis au corpus ou au modèle IA, aucun octet manquant reconstruit, aucune écriture de VIN ou de firmware. Les nouveaux tests ne sont pas exécutés avant la campagne de release.

### État en fin de cette reprise
- Application : travaux enregistrés sur la branche existante `chore/unified-ci` ; deux branches au maximum, aucune nouvelle branche.
- Knowledge : uniquement métadonnées et recherches `pending`, aucun BIN modifié.
- Tests ajoutés mais **aucune compilation / campagne de release / recette physique déclenchée**. Aucune opération backend Firebase.
- Reste : validation Android de l'opt-in IA GDS2, recette console CAN et Odomètre sur l'ELM327 réel, identification sémantique FlexFuel E39/E39A, qualification matérielle de la programmation.

## Nouvelle reprise — revue de solidité de l'IA et du corpus (15/12/2026)

### IA GDS2
- L'écran `GdsHistoryAiReviewPanel.kt` annule désormais les requêtes locales Gemini Nano lors de `ON_STOP`/`ON_DESTROY`, efface les résultats de session et retire l'observateur au démontage (commit `b1fc9f4cdf32db273c5bacac3bf5c9d07ff6c664`).
- Contrôle de câblage associé dans `GdsHistoryLocalAiWiringTest.kt` (commit `2a4b45112d0cba8e608db1bdb29a3e472f16ce67`).
- Régression dédiée avec backend IA factice : uniquement les métadonnées GDS2 autorisées passent dans le prompt, résultat absent si buffers identiques, annulation sur remplacement de session (commit `3a41fa95f08b25eb318b75cea12da4a76d7c6f78`). Non exécutée avant release.

### FlexFuel : suppression des copies et plafond des modifications
- `FlexFuelOfflinePatchReview` efface en `finally` la copie temporaire candidate et la prévisualisation modifiée, sans effacer le dump source (commits `6e45580788a7650a15a3ecb8aa590356c381d7bd`, `e8e7d76b3976709b92565070ae98c050b46a8121`). Tests source de non-rétention des copies (commit `09bb3aa1c08ecc8b8a4876e490d54781c11bb0e1`).
- `FlexFuelOfflineBytePatch` refuse désormais plus de 64 champs ou plus de 256 octets candidats au total, avec contrôle préalable à la copie du firmware (commit `60734f0c70cbe13dbcd6802063bffbd9016b56cb`). Régressions sur dépassement de champs et du budget en octets ajoutées (commit `09e35980b081a3cd7759f752f3330528b3f85758`).
- Ce plafond limite seulement l'outil expérimental de préparation **hors ligne** ; rien ne vérifie encore la sémantique FlexFuel des octets ni n'autorise une programmation ECU.

### GDS2 : inventaire des enveloppes réellement présentes
- `GmlanTraceReviewPanel.kt` affiche une ventilation par classes d'enveloppes GMLAN **observées** dans la trace chargée (commit `b3ed0144dea306dc62cfbec0cf8e54e58a0b2e8d`), ressources FR/EN (commits `b806bccd85d248cadf0968684d5ffa20b3f72e1c` et `0fff3eeb35b63728894de3c863c1b86bc1cbffc8`), contrat source (commit `d66b93512fb28a27d636722340de97fa3d3cbbfa`).
- Rapport `pending/analysis/diagnostic/chevrolet/camaro/gds2-dtc-and-polling-evidence-v1.json` actualisé avec ces références dans Knowledge (commit `bf2afc24777116ee66b57b66bec17b26cf0dc187`).
- Cette synthèse n'attribue **ni aptitude ECU, ni service de polling, ni interprétation DTC certifiée**.

### Suivi 2.1.1 revérifié sur issues GitHub
- #137 : refus ATMA/STM et restauration, correctifs précédemment consignés dans #139 ; le propriétaire a besoin d'une nouvelle recette sur son ELM327 v1.5. Ne pas déclarer la capture passive fonctionnelle sans celle-ci.
- #138 : inventaire kilométrique sans route mesurée, accès HS-CAN partiellement candidat et SW-CAN BCM/IPC dépendant de l'interface ; ne pas convertir les PID de distance OBD en kilométrage total.
- #60 Pilotage : premier lot BCM/scan/EVAP implémenté d'après le ticket ; huit actionneurs carrosserie restent **non implémentés**. Leur disponibilité ne doit pas être annoncée.

### Statut de session
- Aucun test de release, compilation de qualification, validation ELM327 ou validation de flashage exécutés.
- Aucune opération Firebase ni activation de fonctionnalité inconnue ; aucun fichier firmware brut réécrit.
- Conserver tous les résultats dans ce journal ; reprendre à partir des commits récents plutôt que répéter les audits déjà documentés.

### Alignement GDS2 Android / Windows / Linux : SHA-256 des historiques
- Windows `pc-bridge/CamaroDiag.J2534Bridge/GdsCalibrationHistoryPreview.cs` calcule le SHA-256 du buffer de 92 octets par `System.Security.Cryptography.SHA256.HashData`, l'inclut dans l'aperçu et restitue deux empreintes lorsque deux buffers sont comparés (commit `b5eca6bc45db7e2a63354aafde5fa10aec2fdcd6`). La cible .NET 8 existante propose cette API, aucune dépendance ajoutée.
- Linux `connectors/host/linux-native/include/gds_calibration_history_preview.hpp` réutilise `cd::evidenceio::sha256` déjà présent sur l'hôte natif, avec les mêmes identifiants de champ en JSON (commit `6f6aaa970e5c515a43f5e34c93d978a97da2f684`). Aucun nouveau paquet externe.
- Référence Knowledge `gds2-calibration-history-v1.json` enrichie (commit `f52ca935101f9c564aae3df7797dd4f3b9afa3ca`).
- Aucune conclusion OEM sur les historiques, aucune transmission, aucun accès firmware ni validation matérielle. La compilation des trois plateformes et leurs tests de parité restent à effectuer à la release.

### Rapports Knowledge remis en cohérence
- `gds2-local-ai-review-integration-2026-12-15-v1.json` contient les nouveaux commits de cycle de vie et privacy fake-backend (commit `2ccabebdff0a8c67a90acaedfb63953df85dae50`).
- `lfx-2012-calibration-vs-flexfuel-matrix-v1.json` consigne suppression des copies mémoire et budget d'édition hors ligne, avec mention explicite de la sémantique FlexFuel non confirmée (commit `34bd41cb8f8cf27de425c8fc944e7b10e2ecc5db`).

## Reprise suivante — correctifs de précision FlexFuel et IA GDS2 (15/12/2026)

### FlexFuel : corrections concrètes
- `FlexFuelOfflinePatchReview` comparait incorrectement toute la longueur d'un champ demandé à la liste des **octets réellement modifiés** calculée par `E39FlexFuelBinaryEvidence.compare`. Pour un champ sur 2 ou 4 octets dont un seul diffère, cela refusait abusivement le candidat. Correction : extraire les seuls offsets où `expected[i] != replacement[i]` et conserver les rejets hors zones/contrôle (commit `4c4fed8b53b7881775f5c723eac526ce5cb25618`).
- Nouveau test : champ candidat de 2 octets, un seul octet modifié, source inchangée, sémantique FlexFuel non certifiée (commit `3f3232381cacc41a514c39dfeb242dc5a5ea3881`).
- `FlexFuelOfflineBytePatch.prepare` valide maintenant **tous** les champs (hash source, taille, budget, recouvrement, octets d'origine) **avant** de copier le BIN ; en cas d'erreur après allocation, effacement du tampon candidat en `catch` (commit `807fa6f8cc6e6fe462601b9181f8f0d2e8f9de92`).
- Test de préparation à deux champs, invalidation du second et ordre déterministe des différences (commit `9ac92dc36e7f8bb76436c61a90c150b0eef56150`). Aucun test exécuté avant release.

### IA GDS2 : annulation robuste
- Sur un `ON_STOP` Android, un ancien travail Gemini Nano est annulé ; la réinitialisation prématurée de `checking=false` pouvait rendre les boutons actifs avant l'exécution du bloc `finally` de la tâche annulée. Correction : conserver le verrou jusqu'à la terminaison réelle (commit `d4901422aadfe0cb1652b6ed267243dd17aae25d`).
- Test de contrat ajouté pour interdire cette réouverture avant la fin (commit `252a776a7e2abe9a67e3fbd1160ead7860788d0d`).
- Aucun accès cloud, aucune donnée brute GDS2 dans le prompt ; la nouvelle revue reste facultative et déclenchée par l'utilisateur.

### Priorités préservées
- #137 console CAN ELM : corrections de refus capture/restauration dans le chantier existant, non validées physiquement. Ne pas modifier le transport sans observation probante.
- #138 Odomètre : ne pas inventer de total kilométrique en l'absence de DID/PID réellement confirmé.
- GDS2 Windows/Linux/Android : empreintes source ajoutées, tests de release et compilation de qualification restant à réaliser.
- Aucun changement Firebase, aucune nouvelle branche, aucun flashage ECU, aucun commit de code Python.

### Recette 2.1.1 — prévention d'un ancien résultat Odomètre présenté comme courant
- `MainViewModel.runMileageAudit` supprimait déjà le rapport courant au démarrage effectif, mais pas lorsque l'admission échouait (licence / transport occupé). L'écran pouvait afficher une ancienne mesure datée comme résultat actuel malgré une nouvelle lecture refusée.
- Correction : `_mileageReport.value=null` sur refus de licence et retour `BUSY`, sans effacer `_lastVerifiedMileageReport` qui reste l'historique daté indépendant (commit `dd62b387cb523d189218f8f18089bc706f052bce`).
- Contrat de non-régression dans `MileageAuditScreenContractTest.kt` (commit `01a178a150c7947867c3d077d0313b68e27d0e12`).
- La correction complète le message de licence explicite commit `ae0a7dabef8104cb4722fecfe820b808ade6c39d` et son test `d103b1c8e14ff17d5e16dfb0b52989606b25e77c`.
- Cela corrige un état d'affichage, **pas** la disponibilité d'un PID de kilométrage total ni le support SW-CAN de l'adaptateur ; #138 et #137 restent ouverts pour la recette physique.

### Recoupement indépendant du corpus 2012
- `CalibrationVinResidualComparer.compareCrossLength2012` confronte maintenant le total d'octets différents qu'il calcule au total des six segments + pré-calibration du moteur `Lfx2012SegmentEvidence`. Toute contradiction provoque un refus de publier le rapport VIN/hors VIN, sans transmettre les VIN sources (commit `37fa46e6ce9308aa7f7c58e4a0dcf7b643fcfc2b`).
- Contrôle de concordance ajouté au test synthétique LFX 2012 (commit `d3cf8c92651753e9a80b2b1b26db3e2b46c9235a`).
- Rapport Knowledge `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-local-segment-corpus-integration-v1.json` mis en cohérence avec ce refus d'évidence contradictoire (commit `3d184f4ac2bab7f168b0497fb94eb1312e6eb99b`). Aucun binaire source modifié, aucun VIN divulgué, aucun test de release exécuté.

### Corpus E39 au-delà de 2012 : trois OSID
- Nouveau rapport dérivé `pending/analysis/firmware/chevrolet/camaro/gen5-e39-three-os-calibration-equivalence-2026-12-15-v1.json` dans Knowledge, commit `1a793481ce758faa83782c7b15a2dcf7d7379f39`. Source exacte : `gen5-e39-verified-segments-3-os.json`, blob Git `72868b332d1857fe289ef90b4603dd7ff2880858`.
- OS `12648907` : 3 sources / 2 signatures des six segments ; différences nommées par paire 266, 0, 266 octets.
- OS `12644447` : 3 sources / 3 signatures ; différences nommées 10 834, 7 812, 3 412 octets.
- OS `12654753` : deux sources datées 2014 et 2015 / 1 signature des six segments, 0 différence dans ces régions, **sans conclure à l'égalité des dumps bruts**.
- Pas de nouvel examen des octets sources dans cette analyse dérivée. Aucune conclusion de version plus récente, de compatibilité inter-année ou de correspondance VIN. Ne pas promouvoir automatiquement dans le corpus signé.

### Recoupement GDS2 / OSID E39
- Matrice de limite d'applicabilité `pending/analysis/diagnostic/chevrolet/camaro/gds2-e39-os-applicability-gap-2026-12-15-v1.json` ajoutée dans Knowledge, commit `085820eda5322eeb7eaf7795d70804222ed18a1a`.
- Trois OS étudiés (12648907, 12644447, 12654753) et deux présentations GDS2 candidates `PER_SLOT_COUNTER` / `GLOBAL_EVENT_COUNT` : **aucune correspondance automatique OS → famille E39/E39A réelle → layout GDS2 autorisée** sans identité matérielle et capture corroborée.
- Test de contrat d'interface Android : choix manuel de l'endianness et du layout pour tous ces OS ; interdiction des raccourcis fondés sur l'OSID (commit `732a57d7a2d1c78078816faf3ae5705c9564f80e`).
- Il ne s'agit pas de la preuve d'une API de téléchargement firmware GDS2 ni d'une route de lecture en direct.

### Intégration de l'assistant documentaire au corpus LFX complet/court
- `KnowledgeAssetChatEvidence.CrossLengthSegmentComparison` ajouté avec vérification des tailles, du préfixe 160 octets, des deux marqueurs de variantes et des six plages nominatives, sans BIN, VIN, URI ou empreinte dans le rapport détaché (commit `d035b7d526fe129a9585534462a65992f347ce15`).
- `KnowledgeChatPanel` affiche le rapport **localement** : tailles des sources, recouvrement, différences segmentaires, absence des 160 octets. Il exclut expressément les conclusions de VIN, compatibilité ECU, chronologie et FlexFuel (commit `81bccced0b39cf285393c1db10b5d30a07fcf1a6`).
- `KnowledgeAssetPanel` propose « Expliquer le recouvrement dans l'assistant documentaire local » pour le contexte véhicule LFX 2012 seulement, sans modèle génératif ou publication (commit `ed6ba840bc466c8cbbfb559aaaa58959d5e94df2`).
- Tests de contrat de confidentialité/câblage et de validation du rapport détaché ajoutés (commits `4347af84447cb8d7d4492ebf83bb4fe44d6a3f60`, `5c983da3f619d24f8651b0cea07cea638e213524`). Leur exécution reste réservée au lot de release.
- Cette explication est une restitution documentaire locale, **pas** une interrogation Gemini Nano : le moteur génératif reste désactivé pour des analyses de fichiers attachés.

### Recoupement assistant documentaire / Knowledge
- Contrôle ciblé des consommateurs de `KnowledgeAssetChatEvidence` : la nouvelle variante `CrossLengthSegmentComparison` dispose d'un rendu explicite dans `KnowledgeChatPanel` ; `KnowledgeChat` relaie les preuves sans `when` exhaustif supplémentaire. Compilation réelle encore à réaliser à la release.
- Rapport Knowledge `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-local-segment-corpus-integration-v1.json` actualisé avec la liste des commits de la restitution documentaire (commit `f6040ff1f4a47091f6bd537032e05cdb32dad55c`).
- Aucun accès au modèle génératif n'est ouvert pour des BIN joints. Le rapport reste une agrégation locale de six décomptes de différence et de coordonnées déjà vérifiées.

## Reprise du 15/12 à 15 h 39 — contrôles de régression GDS2 et console 2.1.1

### GDS2 : référence d'empreinte identique sur les trois systèmes
- Une seule fixture documentaire commune : exactement 92 octets `00`, SHA-256 `62b14867e4e79d50673d2f7474335229f54c478f56d2a910235e1953c6d29206`.
- Test Android `GdsCalibrationHistoryPreviewTest.kt` : vérifie la même empreinte malgré deux mises en forme explicites différentes et refuse leur comparaison si les interprétations divergent, commit `b6f6d2583abb6b9e214b5a4b404bcee75c75f484`.
- Auto-test Windows C# `GdsCalibrationHistoryPreview.SelfTest` : même empreinte synthétique 92 octets sans dépendance additionnelle, commit `134a283aec2bd63f4360a3678c3bffa5d44eea47`.
- Fixture de release existante Linux `connectors/host/linux-native/tests/test_j1979_cli_parse.sh` : même empreinte en `per-slot/be`, `global/le`, et comparaison, refus de layout `auto`, commit `cad9cabc6b1e369ac557ac7f318f635ce4bf6844`. Pas de nouveau bouton de tests ajouté.
- Rapport Knowledge `pending/analysis/diagnostic/chevrolet/camaro/gds2-calibration-history-v1.json` épinglé à ces commits, commit `7d606142806b4ef17ada75c2f097d36918ea6662`.
- Tous ces tests ont été **écrits, pas exécutés** : toujours la campagne groupée à la release, sans validation physique ou inférence d'accès firmware par GDS2.

### Régression 2.1.1 vérifiée en lecture source
- `startCanMonitor` garde la sélection des profils de capture distincte de l'OBD standard, un slot `Job` lancé LAZY, un état `PREPARING`, une surveillance `MONITORING`, un état `RESTORING`, une annulation et des archives incomplètes non promues en capture réussie. Aucune nouvelle hypothèse de panne réseau déduite des seules traces refus ELM327.
- `MileageAuditEngine.standardVinStatus` distingue VIN absent/non vérifié/différent/correspondant ; `evaluate` ne déclare une discordance que lorsque plusieurs sources indépendantes qualifiées existent. La source 2.1.1 restant pauvre en DID réels, ne pas annoncer un kilométrage total restauré.
- Le chantier `#137/#138/#60` reste ouvert à la recette propriétaire groupée. Aucune commande d'actionneur non qualifiée ajoutée, aucun contournement de sécurité.

### Statut
- Aucun accès Firebase ni nouvelle branche. Aucune écriture de firmware, téléchargement de firmware via GDS2 ni tests de release.
- Reprendre sur les preuves vérifiables des captures utilisateur, les limites FlexFuel OS/E39A, et les interfaces de diagnostics effectivement supportées.

## Clarification d'architecture utilisateur — distinguer ponts CamaroDiag et compatibilité GDS2

- **Pont Windows / pont Linux** : logiciels hôtes de CamaroDiag qui permettent **à CamaroDiag** de dialoguer avec les interfaces et ECU via leurs transports respectifs. Ils **ne sont pas des ponts pour GDS2**, et n'ont pas à exposer de serveur à GDS2.
- **Android** : application CamaroDiag, capable d'utiliser ses transports directs compatibles et les ponts CamaroDiag selon le matériel ; le moteur de diagnostic GM natif est la cible fonctionnelle, sans dépendance d'exécution à GDS2.
- **Comportement « comme GDS2 »** : étudier les mécanismes techniques GDS2 pour implémenter nos propres échanges GM/UDS/GMLAN avec les ECU dans CamaroDiag et ses transports. Une interprétation documentaire de fichiers GDS2 ne vaut pas validation d'un échange ECU.
- **Connecteur CamaroDiag compatible avec GDS2** : objectif **séparé**, visant le connecteur physique et, selon les exigences du logiciel, son éventuel **pilote dédié Windows/J2534 ou autre interface reconnue par GDS2**. Ne jamais présenter le pont CamaroDiag Windows/Linux comme ce pilote, ni modifier leur rôle pour cela. La faisabilité et la prise en charge effective par GDS2 restent non vérifiées.
- **Simulateur J2534 virtuel CDPT/1 existant** : laboratoire synthétique uniquement, pas un pilote physique CamaroDiag ni une compatibilité GDS2 certifiée. Ne pas réutiliser son étiquette comme preuve.
- Ne pas introduire de commande GDS2 ni d'intégration au logiciel GDS2 dans les ponts sans instruction explicite. Poursuivre les correctifs 2.1.1, le moteur GM natif, FlexFuel, l'IA et le corpus avec cette séparation.

## Reprise suivante — moteur GM natif sur Android (2.1.2)

### Échanges ECU « à la manière GDS2 », sans exécuter GDS2
- `UdsClient.request` refuse désormais un NRC `7F` dont le SID ne correspond pas à la demande en cours, les codes zéro ou les tailles invalides : évite une attribution de refus à une commande différente (commit `df45b6f44e0df6a3f338bf2c8ea0520cb7b64511`).
- `UdsClient.readGmlanIdentityIdentifier` : service GM `1A`/réponse `5A`, identifiants strictement bornés `90` (VIN), `C1` et `C9` (OSID). NRC 11/12/31 = non supporté et repli documentaire ; les autres refus restent des échecs (commit `d92b188b33e1eaa61750d9201cff898afd8819b1`).
- `GmlanReadOnlyIdentity` : vérifie VIN lu, OSID big-endian non vide, effectue **deux passes indépendantes** et refuse les changements de VIN, OSID ou DID entre passes. Aucun choix automatique E39/E39A, aucune qualification de flash, aucune session sécurité (commit `7865e53c890145a5d223db53b15800095c2a72a2`).
- Tests synthétiques de lecture GM native, C9 en repli, NRC non corrélé, champs malformés, changement de valeur et interruption de session (commit `68646b05020b9ec0bf08137563192e7dae324592`).
- `BluetoothObdManager.readSelectedGmlanIdentity` effectue la lecture depuis un transport **déjà sélectionné** par CamaroDiag sous ses mutex, contrôle d'époque et restauration ELM/STN. Le pont J2534 Windows reste un client pour CamaroDiag, **pas** un pont pour GDS2 (commit `cfacdfa75a210c310401bbf2e4ecc1e905fc5a49`).
- `MainViewModel` : accès Android direct 1A seulement si un VIN physique est déjà associé au véhicule, que l'inventaire ECM a réellement vu `7E8`, et qu'un profil CAN 11 bits 500 kbit/s est admis. Le parcours J2534 Windows inchangé est conservé. Aucun ECU n'est interrogé à partir du seul modèle/OSID (commit `6f640528c7e5a4f64c49dab92f20f082f2fc62b7`).
- `FlexFuelIdentityAuditPanel` / `CamaroDiagApp` : écran raccordé au chemin direct et J2534, sans GDS2 externe (commits `f6f61f5fa08a9b9388987e3ede4390e688f2e6e8`, `df3465d28252c61b7ed5a64d2edbc06066bbe068`).
- Bouton conservé visible si la lecture GM n'est pas admise, mais désactivé avec explication VIN/répondant ECM/interface CAN ; historique affiché avec sa provenance. Ne jamais annoncer une fonction « inaccessible » sans état (commit `2c6c7fac1fc373ecdbe82829cd572ea82f54d791`).
- Test source de câblage et admission + suivi du cas bouton désactivé (commits `7055a456a5f4e43cb2a9b4d58eb8ef5bf774ce32`, `6faa01b34be271f6ea4935b88f7ee2bfe648e43a`).
- Knowledge `pending/analysis/diagnostic/chevrolet/camaro/gds2-dtc-and-polling-evidence-v1.json` annoté avec les étapes et limites (commit `4dc5dfd76d616dda9c2b30875486778827fa4363`).

### Limites explicites et autres sujets 2.1.2
- Lire le VIN et l'OSID physiquement ne prouve **ni** la disponibilité d'un service de lecture d'historique 1A29, **ni** la sémantique FlexFuel des positions BIN, **ni** la compatibilité firmware, **ni** la famille matérielle E39/E39A.
- Le connecteur CamaroDiag éventuellement utilisable par GDS2 fait l'objet d'un **pilote physique séparé**, non du pont Windows/Linux. Le PassThru virtuel existant reste un banc de simulation.
- Recette 2.1.1 : #137 console CAN, #138 kilométrage réel, #60 Pilotage actionneurs **restent ouverts**. Les corrections d'états et la lecture GM native ne certifient pas les fonctions propriétaires ou SW-CAN absentes.
- Tous les nouveaux tests sont ajoutés au code mais **non exécutés avant la campagne groupée de release**, sans validation ECU physique, aucun changement Firebase, aucun firmware flashé, aucune nouvelle branche.

### Reprise — correctifs transport GM et recoupement corpus

**Bloquant de la nouvelle lecture GM Android direct levé dans le code**
- `UdsClient.isGmlanIdentityRead` limite strictement les requêtes `1A90`, `1AC1` et `1AC9` (commit `1f31626aa8fd9de72e343d6ee475625f4e170e1b`).
- `ElmUdsPayloadTransport.exchangeInternal` refusait `1AC1` et `1AC9`, bien que son chemin historique de kilométrage autorise `1A90`. Ces deux identifiants sont maintenant admis **sans élargir** la lecture au candidat historique `1A29` ni aux services de contrôle (commit `cc6624678e3cac58304ca12049795283e6b6027f`).
- Test ELM ajouté : refus avant toute commande d'adaptateur sur DID GM non admis, lecture des deux OSID et VIN multitrame ISO-TP émise par la réponse de `7E8`, sans autre répondant admis (commit `a3f5b37cee4f1ca991b60203a84844d0d5783bd6`).
- Test STN ajouté : `1A90/C1/C9` sur STPX physiquement adressé, réponse VIN en PDU assemblé, NRC31 non supporté, pas de `STMA` ou de GDS2 externe (commit `736ba7832852743c286eb6bac541ef6106a77e04`). Le transport STN acceptait déjà `0x1A` sur `exchange` : pas de modification spéculative du pilote.
- `readFlexFuelIdentification` a été élargi : après la lecture Mode09 réelle, le GM natif peut être lancé sur Android direct **seulement** si les preuves de VIN et de route sont réunies, au lieu de n'enchaîner que sur J2534 (commit `a516b6a2c82c00991c67b3991770e3a0eafb1769`; contrat `25f6d8c8f2316f8d8be9c2ee3ca39f2c6d6f721d`).

**Correction supplémentaire de l'attribution physique à l'ECM**
- Un simple `PID 00` reçu de `7E8` n'établit pas l'origine du VIN Mode09, qui peut avoir été lu sur un autre module. `GmlanMode09Admission.physicallyAttributedEcmVin` exige une réponse VIN Mode09 PID02 enregistrée sous `7E8`, cohérente avec l'identité lue et non indiquée comme non résolue (commit `6c8d8fb0b222691d9fbf53ee7d5cb5e8cf35bab9`; tests de VIN anonyme/autre ECU / simulation commit `2bb4aec2cd1809243792b5faa39a126dff9b5dc1`).
- `CalibrationWorkspaceState.physicalEcmVinMode09Matched` conserve **un booléen**, pas un deuxième VIN. Les chemins initial + explicite de lecture Mode09 alimentent l'état ; les annulations de contexte, déconnexions et identités invalides le remettent à `false`. Le parcours GM Android direct exige ce booléen (commits `7123fec2af393c09e5f5f8d744005496cb38a927`, `9b755f419723165727aff7061e3800239f7afdf4`).
- Test de contrat du ViewModel et du stockage d'état mis à jour `b181052d4d9ab299d762fc92407a5a8d6f158d30`; optimisation d'assertion de source `7eaa484e4c1fac7bd6153e4724104c07b86b2619`.
- Test de protection des sessions ELM/STN/J2534 déjà ajouté `eae712f692f65c2ef9affab28ffb198e0f9c08db`. Écriture de tests uniquement, pas de tests/release exécutés.

**Corpus actuel : périmètre corrigé et comparaisons intermodèles**
- Le rapport antérieur `corpus-git-tree-metadata-audit-2026-12-15-v1.json` comptait correctement **161 BIN Camaro** ; un comptage naïf de tous les `pending/firmware/**/*.bin` en trouve **165**, car 4 autres sources appartiennent aux modèles Cavalier 2002, Tahoe 2002, Firebird 1999, Firebird 2000.
- Comparaison directe de l'arbre Git épinglé `92fbfe5a0966c0c1e8341bddf007b7de22d7d500` et de la branche courante avant ce rapport : **aucun des 165 BIN n'est nouveau ou remplacé** entre ces états. Pas de nouveau téléchargement à annoncer.
- Les deux Firebird partagent leurs identifiants d'en-tête de nom avec 6 et 17 BIN Camaro respectivement, sans égalité de blob Git, et sans prouver une compatibilité ECU ou flash. Rapport Knowledge séparé `pending/analysis/firmware/chevrolet/camaro/cross-model-corpus-scope-2026-12-15-v1.json`, commit `17847b3c1b53485e96b1c02a05e7334c6f5f282b`. Aucun BIN ni VIN ouvert, aucune suppression/déduplication par heuristique.

**Transversal / limites**
- Knowledge `gds2-dtc-and-polling-evidence-v1.json` a reçu ces progrès et les conditions d'attribution ECM, commit `a7cade3873c606b0e56e96ceb3f630640d993e3b`.
- Il s'agit de lecture GM native reproduisant des **échanges** ciblés, pas de pilotage ou d'interface GDS2 exécutée. Les ponts Windows/Linux restent réservés au client CamaroDiag ; la compatibilité GDS2 du **connecteur physique** est un lot distinct.
- Aucune identification de la sémantique FlexFuel des octets firmware, compatibilité d'écriture ou accès à une API de firmware GDS2 n'a été déduite. Les résultats restent hors Knowledge signé et hors véhicule.
- **Tests écrits mais non exécutés**, aucune compilation ou campagne de release, pas de Firebase, flash ECU, nouvelle branche ou PR. #137 console CAN, #138 kilométrage réel et #60 Pilotage actionneurs restent ouverts pour la prochaine recette utilisateur.


## Session de reprise — preuves ECM, timeout GM, historiques GDS2, FlexFuel et corpus (15/12/2026)

### Correctifs 2.1.1 et 2.1.2 — identité GM
- `MainViewModel` remet `physicalEcmVinMode09Matched=false` lorsque le parcours Odomètre ou un scan OBD complet substitue le VIN d'un module étranger. Plus de conservation indue d'une preuve Mode09 ECM antérieure (commit `77f196fce1bb8bc73e954cb58f74520971cfa407`; contrat `6337e094bc7a45cbcab68ea9e3abbd0b29dadbbd`).
- `BluetoothObdManager.readSelectedGmlanIdentity` borne à 45 secondes l'ensemble des 4-6 échanges d'identité 1A/5A et de l'admission transport. La restauration ELM/STN est dans la section `NonCancellable` du moteur existant, non supprimée par le timeout. Un dépassement devient `GmlanIdentityReadTimeoutException` (échec de lecture, **pas** une preuve de perte du lien), commit `f9e6a7f8e9af1b22a6da12310e8bcf431a41ee84` ; test contractuel `63ba8622dbc9eeb5779f95a4e8f2fc11f6612b1d`.
- Les anomalies physiques #137 (ELM327 v1.5 CAN passif refusé), #138 (kilométrage réel introuvable) et #60 (actionneurs de Pilotage non implémentés) restent ouvertes : aucun résultat véhicule nouveau.

### GDS2 — historique de calibrations hors ligne, aucune API firmware inférée
- `GdsCalibrationHistoryPreview.isCanonical` reconstruit uniquement localement l'en-tête 2 octets et les 10 entrées de 9 octets d'une Preview candidate, re-décode les 92 octets exacts et refuse les données non cohérentes avec l'empreinte SHA-256, l'endianness, le type d'événement/compteur et l'index de slot. `compare` et `repeatedReferences` ne traitent plus une Preview falsifiée (commit `9103c9ce35d1c19fc2a0abc5da2de55acb3d7a59`).
- Tests synthétiques sans ECU de hash/champs/taille/index/counter altérés `65c47e4e97be5fae513530b4b2ae87da15624493`. Le packet IA documentaire n'est plus préparé si la Preview est incohérente, test `92ecb77e3e3efd95a6d3c8ee97702c60040bd19d`.
- Knowledge JSON `pending/analysis/diagnostic/chevrolet/camaro/gds2-dtc-and-polling-evidence-v1.json` ajouté `offline_history_canonical_provenance` commit `a1dfe6a56f1c646094b7ed800fe2d2f8508bd729`.
- **Limite** : cette cohérence du rapport interne n'est pas une preuve d'authenticité ou de provenance du calculateur, ni une identification d'un reflash, ni une requête GDS2 vers le véhicule.

### FlexFuel 2012 E39 — recoupement des 15 octets candidats, aucune sémantique OEM établie
- Les 15 positions structurelles déjà observées (`0x48328`, `0x48329`, `0x29B3E`, `0x4831E/1F/1C/1D`, `0x48310..0x48317`) sont comparées **comme offsets logiques de fichier**, sans devenir des adresses ECU. `Lfx2012SegmentEvidence.compareCrossLength` calcule le nombre d'octets candidats distincts sur la zone réellement commune (plein vs court, 160 octets jamais reconstitués), commit `a9384fa8872d649e7f1c3db51bcd6377a7d9940a` ; test `c471a3e5597e2b9f5cfb4a8b089766d3adfb11f9`.
- La même métrique est ajoutée aux images 2012 **de même taille** via `Report`/ `compare` (commit `5d160dfd4ae9fdf80f0baaa7cd46d72dd0790579`, test `d3a90228aab80a59b5b42939cd9601da5a31338f`).
- `KnowledgeAssetChatEvidence` vérifie 15 positions comparées et 0..15 différences pour le rapport croisé et le rapport de même taille ; les objets agrégés n'exposent ni octets source, ni VIN, ni adresses de reprogrammation (commits `67fddfe9652da211d9287ccf8a65633f3894ff25`, `c88036c52cb980c41e6f34d4d0da92f7f0eca751`).
- Les deux interfaces d'analyse `KnowledgeAssetPanel` et de dialogue documentaire local `KnowledgeChatPanel` affichent distinctement ces compteurs (commits `337d71a2aedee123302d85ff1ac3113a20bfe124`, `04a84a72100126dbacc13229be5677a72614f93b`, `75d068c2b928e5ff9de3622ade03bdaf3f3847d3`, `2657b92f047b04a8f064cd7bcc36ba50fa51e387`). Les tests synthétiques du câblage et de bornage ont été ajoutés dans `Lfx2012SegmentEvidenceWiringTest` (commits `a8ccd132d65f16abd90345f926ef66ce785448ac`, `c47776cbe0863234531e1f2a1e4ce6ad5df16ba7`).
- Knowledge `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-calibration-vs-flexfuel-matrix-v1.json` documente l'intégration et son absence de pouvoir discriminant : **les 3 BIN de l'échantillon 2012 ont leurs 15 octets candidats égaux**, donc aucun état E85 activé/désactivé ne peut être confirmé par cette seule cohorte (commits `ad686f8a20d5345babb26229911e22936dc76266`, `8f474ebf1324d8cbfe0cd670ba72a8d0933b33f6`). La programmation et le checksum complet restent non qualifiés.

### T43 / corpus GM — recoupement externe, sans reclassement automatique
- Documentation constructeur GM 2010 `https://service-info.gm.com/gsi/mode6/pdf/2010/10OBDG08%20TRANS%20Diagnostics.pdf`, section 6L80E T43 p.44/60, désigne explicitement **Transmission Control Module (TCM)** à distinguer du calculateur moteur ECM.
- Matrice fournisseur Holley `https://documents.holley.com/867bdda7f12d9fb49aaa09aac23cc2c90d3391af.pdf`, document 199R12431 daté 14/01/2025, p.14 (index PDF 13), associe OSID `24249179` à des configurations **TCM** 6L80E/6L90E antérieures à 2010. Cette matrice est celle du produit Holley : pas une preuve de compatibilité VIN d'une Camaro donnée ni de sélection d'OS officiel.
- `24256025` reste associé aux dossiers `tcm` du dépôt sans corroboration OSID spécifique dans ces deux documents. Nouvel objet Knowledge `pending/analysis/firmware/chevrolet/camaro/2010/essence/6.2/t43-module-role-source-corroboration-2026-12-15-v1.json`, commit `b67144fc13f37074dc4f9067db22804a0529a537`. Pas de copie de tableau constructeur, aucun BIN déplacé/supprimé, aucune comparaison binaire ou VIN nouvellement effectuée.

### État et validations
- Développements ciblés sur `chore/unified-ci` et rapports `pending` sur Knowledge `main` ; pas de nouvelle branche, pas de merge ni nouvelle PR.
- Tous les tests cités sont **écrits**, non lancés conformément à la politique de campagne groupée à la release ; aucune compilation ou validation physique dans cette session.
- Aucun changement Firebase, aucune transmission ECU réelle, aucun firmware flashé, aucune promotion vers Knowledge signé, aucune interface GDS2 exécutée par les ponts Windows/Linux de CamaroDiag.


### Contrôle de cohérence approfondi — 15 octets candidats et sources documentaires
- Les 15 positions structurales candidates sont réparties entre un octet dans `EngineDiag` et quatorze dans `Engine`. Un agrégat prétendant un nombre de différences candidates supérieur aux différences effectivement observées dans ces segments est incohérent.
- Le validateur `KnowledgeAssetChatEvidence.candidateCountsFitSegments` limite donc ce compteur à `min(1, EngineDiag.changedBytes)+min(14, Engine.changedBytes)` pour les rapports LFX 2012 de même taille et de tailles mixtes. Le rapport reste une interprétation documentaire sans sémantique FlexFuel OEM, commit `cefda220cff080162cdb94ee536f47f53cf25ebe`.
- Tests synthétiques renforcés pour refuser des différences de candidats avec des segments identiques, `ee07848ac93cfe2a6485edf718ad7c4e43f4f9c3`, `d3f71e276fbbf72d156e0862408b5f308e02d779`. Tests non exécutés ; pas de diagnostic ni de flash.
- Vérification GitHub des fichiers modifiés et des deux branches actives de l'application : `main` et `chore/unified-ci` uniquement ; Knowledge conserve `main` uniquement. Aucun fichier BIN/firmware ajouté, déplacé ou modifié.


## Reprise suivante — admission GM non ambiguë et cohérence des marqueurs du corpus (15/12/2026)

- Reprise sur PR #139, parent `f8f251298c6d6ef7eda362d72f63d63e57f4e582`, après lecture des deux journaux du 15/12. Les deux branches applicatives et la seule branche Knowledge sont conservées.
- Commit applicatif `e948e5d8ba63e50d608afbc1c2536038ac517408` : `GmlanMode09Admission.kt` exige que **toutes** les valeurs VIN attribuées au répondant ECM 7E8 (y compris casse alternative de l'identifiant) correspondent au VIN sélectionné. Une valeur contradictoire ou vide ne peut plus être masquée par une valeur correcte. Les répétitions cohérentes restent admises ; aucune nouvelle requête ECU.
- Même commit : `KnowledgeAssetChatEvidence.kt` refuse les agrégats de comparaison LFX 2012 A/B (dans les deux sens, taille identique ou mixte) lorsque les nombres de différences Speedo/EngineDiag/Engine sont inférieurs respectivement à 4/5/1. Ces minimums proviennent de la distance caractère par caractère des chaînes ASCII déjà observées ; ils ne prouvent ni sémantique FlexFuel ni compatibilité de flash. Les 15 octets candidats restent une métrique distincte.
- Tests `GmlanMode09AdmissionTest.kt` et `Lfx2012SegmentEvidenceWiringTest.kt` complétés dans le même commit : ambiguïté ECM, répétitions valides, minimums A/B et B/A, correction des anciennes fixtures contradictoires. Tests écrits, non exécutés.
- Knowledge commit `59e76eb485c0b927d7513ee957ae535b150e525f` : ces deux règles ajoutées aux rapports `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-local-segment-corpus-integration-v1.json` et `pending/analysis/diagnostic/chevrolet/camaro/gds2-dtc-and-polling-evidence-v1.json`. Aucun nouveau BIN analysé ou modifié ; aucune donnée personnelle, aucune promotion signée.
- #137 console CAN, #138 kilométrage réel, #60 Pilotage et #52 FlexFuel restent ouverts. Pas de test par commit, pas de compilation, recette physique, merge, release, changement Firebase ou écriture ECU. Le connecteur physique compatible GDS2 reste distinct des ponts CamaroDiag. Suite : examiner les parcours de récupération réellement observés dans les tickets 2.1.1 et leurs chemins de code, ainsi que la parité des transports GM.


### Contrôle complémentaire des anomalies de recette 2.1.1 (#137/#138/#60/#52)
- Tickets relus avec les chemins `startCanMonitor`, `stopCanMonitor`, `captureCanMonitor`, `runMileageAudit` et leurs contrats UI. La navigation de récupération console est déjà présente si aucun profil passif n'est disponible ; ne pas la dupliquer. Le PID A6 reste conditionné à l'annonce et à l'attribution VIN ; les DID propriétaires BCM/IPC ne sont pas établis. Le menu Pilotage reste sans implémentation d'actionneurs qualifiée.
- Commit `d88e8f39486c9c202c4dacf07ca109c99bf5b9d2` : `MainViewModel.kt` utilise désormais `VehicleVinMatcher.admitsCamaroSpecificRead` dans les parcours Odomètre et scan complet pour révoquer l'ancienne preuve ECM Mode09 lorsqu'un VIN conflictuel est observé, **même s'il s'agit d'une autre Camaro**. Le comportement précédent ne révoquait cette preuve que pour les VIN non Camaro. Pas d'élargissement de la transmission GM, pas de réutilisation d'identité simulée. Contrat source `NativeGmlanAndroidWiringTest.kt` renforcé.
- Aucune cause physique du refus ATMA, de l'absence de valeur kilométrique ou des commandes Pilotage n'est nouvellement prouvée. Aucun test/compilation exécuté. Pas de nouvelle branche, pas de Firebase, pas de modification de firmware ni release. Conserver les quatre issues ouvertes.


## Reprise suivante — corrections recette et recoupement de quatre OS LFX (15/12/2026)

- Reprise sur PR #139, parent `f63519f75234410370b5574baa97236bedbf1170` après relecture du journal. Les deux branches applicatives et la seule branche Knowledge sont conservées.
- Application `24f998dadbbae3356c634fcfbbea3d125232ad83` : Odomètre #138 affiche maintenant la cause d'acquisition A6 FR/EN déjà calculée dans le ViewModel (PID non annoncé, inventaire incomplet, VIN non corroboré, autre répondant, réponse incomplète/contradictoire ou invalide) plutôt que la seule réserve générique. Le repli générique est conservé pour les anciens rapports sans motif. Aucun kilométrage ni DID ajouté.
- Même commit : `GdsHistoryAiReviewPanel` associe l'état de Gemini Nano local au compte, aux deux empreintes et à l'interprétation explicite (layout/ordre des octets). Changer de lecture des mêmes octets ne doit pas conserver une disponibilité ou un résultat antérieur. Contrats `MileageAuditScreenContractTest` et `GdsHistoryLocalAiWiringTest` renforcés, non exécutés. Aucun accès Firebase nouveau.
- Application `8851d86b10f3f749e74f2ea26ebd8e961aecc558` : le temporisateur de silence de capture CAN automatique ne doit plus annuler la session en cours de restauration. Le callback de restauration annule ce temporisateur ; le délai ne peut s'appliquer qu'en MONITORING, sans erreur de surveillance ni trame déjà reconnue. Contrat source `CanConsolePrimaryActionsTest` ajouté, non exécuté. La restauration transport bornée existante reste inchangée.
- Knowledge `6fa0db2e5df406ea894f1c8eae2f2e03e38931fa`, rapport `pending/analysis/firmware/chevrolet/camaro/gen5-e39-four-os-difference-partition-2026-12-15-v1.json` : rapprochement par identifiants de blobs des six rapports antérieurs, dix BIN, quatre OSID (12648907, 12655008, 12644447, 12654753), huit paires. Pour chaque paire, les compteurs de différences brutes sur le recouvrement, dans les fenêtres VIN candidates communes, autres différences pré-calibration et différences des segments nommés se réconcilient exactement. Huit paires ont des différences hors VIN candidat, six dans les segments nommés, deux n'en ont aucune dans ces segments. Le segment OS est identique dans chaque paire de cet échantillon. OS 12655008 (2013) : 9353 différences dont 28 VIN candidat, 1608 autres pré-calibration, 7717 segments. Frontière System/Fuel observée différente entre 2012 (147456) et les trois autres OS (143360) : ne pas généraliser le layout 2012. Aucun nouveau BIN téléchargé ni relu ; aucune preuve de chronologie, activation FlexFuel ou traduction CVN GDS2.
- Les anomalies physiques #137/#138 restent ouvertes, comme #60 et #52. Aucun test, build, recette ECU, flash, fusion, publication, changement Firebase, nouvelle branche ou promotion signée. Le moteur GM natif reste distinct du pilote physique compatible GDS2. Suite : qualification documentaire des définitions GM, parité des transports, contrôle des cas de lecture FlexFuel sans confusion avec un état réel d'activation.


### Suite de l'atelier FlexFuel et de l'assistant documentaire

- Commit applicatif `d8f32854baa5e124171f8d8ba1864325eb99ea94` : `FlexFuelArchiveStore.Compared` contient désormais, pour les deux tailles reconnues LFX 2012, le rapport de recouvrement `Lfx2012SegmentEvidence.compareCrossLength`. Il est calculé sur les octets d'archive vérifiés avant effacement des buffers. Le comparateur brut à offsets physiques égaux est conservé et explicitement distingué.
- `FlexFuelArchivePanel` affiche le recouvrement logique, les préfixes absents, les variantes, les différences par segment, les différences pré-calibration et le compteur des 15 positions expérimentales. L'assistant documentaire local reçoit l'agrégat aligné en priorité, jamais le BIN, le VIN, les empreintes ni des ordres d'écriture. Aucune reconstruction des 160 octets absents.
- `FlexFuelComparisonReceipt` ajoute un objet optionnel `alignedLfx2012` validé par le même contrat que le chat ; les anciens compteurs restent identifiés par `EQUAL_PHYSICAL_FILE_OFFSETS`. `MainViewModel` recontrôle aussi cet agrégat lors de l'export différé. Aucune identité ECU ni activation ni programmation revendiquée. Le comparateur collectif reste à tailles égales.
- Cinq anciennes fixtures (trois ArchiveStore, deux ComparisonReceipt) n'avaient que deux marqueurs sur les six exigés : les signatures synthétiques ont été complétées. Deux scénarios de régression ajoutés (plein/court dans les deux sens et reçu JSON avec compteurs séparés). Sources de tests non exécutées.
- Aucun test de release, compilation, Firebase, programmation, fichier BIN, branche supplémentaire, fusion ou publication. Suite : vérifier les autres fixtures de la même famille pour éviter les échecs de recette liés à l'ancienne hypothèse de deux marqueurs.

- Contrôle statique complémentaire des fixtures E39/FlexFuel dans les tests de l'application : les autres scénarios de reconnaissance du layout inspectés utilisent les six marqueurs, ou omettent volontairement un marqueur pour éprouver un refus. Aucun test exécuté.
- Knowledge `716e8c90b2e38c1672d132b4b01fd74445e2bb2c` : documentation de la portée de l'état IA par interprétation GDS2, de l'intégration du recouvrement dans les archives FlexFuel et clarification du nom du constat d'identité du segment OS au sein de chaque paire. Rapports en attente, aucun corpus signé publié.


## Reprise suivante — 15 décembre 2026 — PR #139

- `36abb9e5e317929a2682965620de44dbbf7ee655`: parité Android Kotlin / Windows C# / Linux C++ de la classification hors ligne des enveloppes GM d'inventaire et lecture des enregistrements de défauts, réponses candidates et NRC du service concerné. S'appuie sur le lecteur Linux existant. Aucun appariement requête/réponse, aucune interprétation du contenu, aucune émission ajoutée. Ressources FR/EN et régressions synthétiques écrites.
- `91ccda5e913c7f78fb11f0465d27da7fd772056a`: #137, passage au profil automatique depuis le manuel : invalide le contexte de capture précédent, le compteur, les identifiants observés, le rapport et l'archive temporaire ; conserve le journal global et ajoute un événement. Conserve le refus explicite de surveillance passive provenant de l'adaptateur lors des changements de profil. Même principe que le changement manuel existant : exporter la capture utile avant le changement de profil. Pas de validation matérielle.
- `5e3e2563ab45f49bc4b5ddf28ad314463098213a`: FlexFuel / IA, branchement du comparateur LFX 2012 de même taille à l'atelier d'archives. Six régions nommées, pré-calibration, variantes, préfixe manquant, réconciliation des totaux avec le comparateur brut et des candidats avec le comparateur expérimental. Transmission à l'assistant documentaire sous forme de preuve détachée validée ; export JSON optionnel et recomparaison avant export. Régressions écrites. Aucun offset ECU d'activation validé.
- Knowledge `8ae44d478212e76e8aadab1cebd97f2b9cb8b6f5`: mise à jour des preuves d'intégration précédentes et rapport documentaire #138. Le bulletin GM 07-08-49-020M d'octobre 2017, page 2 vérifiée visuellement, identifie le BCM comme stockage du kilométrage pour Camaro 2010–2018 (marchés US/Canada). Cette information ne fournit pas la définition diagnostique en lecture seule ni son échelle pour LFX 2012. Aucun DID supposé ni nouvelle lecture matérielle.
- Sources GDS2 : réutilisation des analyses précédentes et du code natif existant ; pas de nouvelle extraction des VATBIN ni de nouvelle lecture binaire de firmware pendant cette reprise.
- Tests, compilation et campagne de recette non exécutés conformément à la politique de validation groupée. Les tickets #137, #138, #60, #52 restent ouverts. Aucun changement Firebase, aucune nouvelle branche, aucun merge/release, aucun flash ni commande physique.
- Suite : retrouver la définition de lecture BCM dans une source qualifiée ; poursuivre l'analyse GDS2 et les interfaces natives ; comparer les candidats FlexFuel à une preuve indépendante d'activation. Ne pas déclarer les fonctions résolues avant validation.


## Reprise suivante — 15 décembre 2026 — contrôle natif, Odomètre et classement corpus

- Reprise sur PR #139 `aee19be4abeefd45261a1ca58fbc73e95314b426` et Knowledge `8ae44d478212e76e8aadab1cebd97f2b9cb8b6f5` ; journal relu avant modification.
- Application `aa2f5df54a9981805bb3a253294d095ba2e3bd13` : Windows J2534, `NativeGmlanIdentification.Read` valide chaque réponse avant la requête suivante. C9 seulement si C1 est explicitement non supporté ou son slot vide ; délai de transport conservé comme délai, jamais converti en faux NRC 31. VIN invalide, réponse terminale NRC 00/78 ou refus arrêtent la lecture. Le contrat hors ligne Compose reste disponible. Régressions sur la séquence réelle écrites, non exécutées. Android/Linux utilisent déjà le principe de repli conditionnel.
- Knowledge `037fc9c9fd368ef06b8ac1039f91a7364ad4d8b4` : trois blobs 2014 OS label 12656198 de 2 MiB relus intégralement. Deux occurrences ASCII concordantes par fichier, validées par syntaxe Camaro 2014 et chiffre de contrôle. GM VIN standard 2014 (NHTSA ORG9588, page 20 vérifiée visuellement) : J = L99 6,2 L, E = LS7 7,0 L, 3 = LFX 3,6 L. Blob `0096126874e6`, rangé en 3.6, contient deux candidats VIN L99 ; les deux autres contiennent des candidats LS7. Conserver la qualification documentaire de motorisation, pas preuve de provenance du contenu de calibration. Le rapport `gen5-12656198-embedded-engine-classification-2026-12-15-v1.json` recommande un reclassement 6.2 en attente de vérification des références. Ne pas utiliser ce blob comme référence LFX. Aucun VIN complet ni numéro de série reproduit.
- Différences directes : L99/LS7 105811 et 104387 octets, dont 101285 dans le second MiB ; LS7/LS7 6447, tous dans les premiers 64 KiB, dont 68 dans l'union des fenêtres VIN candidates (relocalisées), 6379 ailleurs. Ni doublon exact ni chronologie démontrée. Rapports précédents recoupés et complétés. Aucun BIN modifié ni déplacé.
- Application `99cd8601c6fcd9a72020a2e467dd24e4d0c87f9f` : Odomètre, le contrôle du VIN Camaro 2012 est cohérent avec Pilotage pour les routes propriétaires, dans l'UI et dans le ViewModel. Message de profil incohérent et navigation vers configuration ; la lecture OBD standard reste indépendante. Windows CLI de probe GM traite explicitement InvalidDataException. Contrat source rédigé, non exécuté.
- Recherche CHARM Camaro V6 2012 : index de procédure Speedometer and/or Odometer Malfunction et description du combiné retrouvés, mais la page détaillée du combiné n'a pas pu être ouverte par l'outil ; les résultats publics V8 2012 et V6 2013 corroborent la piste BCM/ECM mais pas un identifiant/encodage de lecture propriétaire LFX 2012. Aucun DID ni kilométrage supposé.
- Pas de nouvelle extraction VATBIN, pas d'activation FlexFuel démontrée, pas de test physique, compilation, tests groupés, changement Firebase, nouvelle branche, merge ou publication. Les quatre tickets #137, #138, #60 et #52 restent ouverts.


### Suite — qualification documentaire dans l'atelier FlexFuel
- Application `636ec6b5919d68bbeec8da646ae5bca62f9e78a1` : réutilisation du calcul de chiffre de contrôle de `CalibrationVinCandidateScanner` pour un scan ciblé Camaro 2014, conforme aux données GM vérifiées. Deux occurrences ou plus du même candidat complet et valide sont requises ; candidats contradictoires ou scan tronqué => aucun résultat détaché. Aucun résultat de VIN, empreinte ou offset n'est porté dans le nouvel objet de motorisation.
- `FlexFuelArchiveKnowledge` expose pour le contexte Camaro 2014 uniquement le RPO candidat, le nombre d'occurrences et la contradiction éventuelle avec un RPO sélectionné connu. L'atelier affiche FR/EN la différence éventuelle et précise que la sélection du catalogue reste relative au profil sélectionné. Ne change ni la compatibilité certifiée, ni les comparaisons manuelles, ni l'autorité d'écriture. Les données ne sont pas ajoutées au prompt du modèle génératif dans cette reprise. Régressions synthétiques écrites, non exécutées.
- Knowledge `ac46107a84a38ac470bb66d6d427985e4a3ff15b` : liens des rapports de preuve vers ce code, vers le correctif Windows du repli OS et vers les recherches Odomètre CHARM. Toujours en attente ; corpus signé et fichiers BIN inchangés.
- Total de la reprise à ce stade : trois commits applicatifs fonctionnels, deux commits Knowledge et deux mises à jour du journal. Aucun test, build, recette matérielle, merge, Firebase, programmation ou nouvelle branche. Suite prioritaire : qualification d'une définition de lecture BCM LFX 2012, analyse des données GDS2 encore non exploitées, preuve indépendante FlexFuel, intégration documentaire IA.


### Reprise — cohérence des références ECM dans le corpus FlexFuel
- Application `0dbb2269d076a3b7f94fd08bab2b7bb0b2014b9b` : séparation de la détection des familles ECM contradictoires et de la qualification de la portée documentaire. Une association GM ECM d'une famille distincte ne disparaît plus si sa source ou sa motorisation est incomplète. Les objets ambigus sont exclus des candidats de comparaison FlexFuel ; les correspondances exactes restent documentaires.
- Régression `af4b02f7e26682a34061e460b34e407432e2bfcc` : association E39A sans source ni motorisation opposée à E39 qualifié ; aucun candidat attendu. Test écrit, non exécuté.
- Décision conservatrice : privilégier l'exclusion des références contradictoires plutôt qu'un classement automatique incertain. Pas de modification des BIN, corpus signé, Firebase, programmation, nouvelle branche ou release. Pas de compilation ni de test lancé. Les correctifs #137/#138, Pilotage #60, FlexFuel #52, IA documentaire et analyses GDS2 restent à poursuivre ; aucune qualification physique nouvelle.


### Reprise — console CAN #137, export du journal
- Application `11fd58db0482cc3bd5f87e78283338c5cab90f83` : calcul SHA-256 hors du verrou de session du journal CAN. Métadonnées vérifiées avant et après lecture; une révision devenue obsolète est refusée sans invalider la nouvelle session. Un fichier tronqué/supprimé à révision courante invalide le journal. Ce correctif réduit un risque de contention lors d'exports longs, sans preuve que ce soit la cause du gel observé en 2.1.1.
- Régression `811b7f53560a7066775c31ea3f256cb7c5478176` : invalidation immédiate à troncature et récupération par nouvelle session. Tests écrits, non exécutés. Reste à qualifier concurrence réelle et export long à la recette groupée.
- Android GMLAN : relecture de la double identification VIN/OSID, contrôle du contexte à chaque échange et repli C1/C9 déjà présents. Pas de nouvelle extraction GDS2, pas de changement physique.

### Suite — IA documentaire et comparaison de corpus
- Application `0f6084278dd8f310e736ada0122d6578a28364c0` : KnowledgeAssetInsights distingue zéro différence dans les octets comparés de différences non classifiées. Une différence de longueur reste explicitement comptée dans appendedBytes/missingBytes ; absence de définition de régions reste visible par coverage=null. Aucune conclusion de compatibilité ajoutée.
- Régression `4472f3774686ca6be5def7f73e25cb7934752b3d` : fichiers identiques, suffixe supplémentaire avec préfixe identique, différences sans régions documentées. Tests non exécutés.


### Reprise — Odomètre #138, admission des hypothèses numériques
- Application `789967987db5bb008f74eb8ae0b120149b3537e3` : la conversion autonome de compteurs hypothétiques exige désormais une réponse positive brute corroborée, comme le chemin contextualisé. Les métadonnées contradictoires, une réponse absente ou une preuve de transport rejetée ne produisent plus de valeur. Une conversion autonome ne constitue toujours pas une identification VIN, une définition constructeur ni une mesure kilométrique indépendante.
- Régression `7db74fca8c0e88a8d4882b83d8ea237abf7f63bf` : six variantes incohérentes et conservation des sept échelles sur une réponse valide. Non exécutée. Ne résout pas la définition BCM LFX 2012 ni la recette physique.

### Suite — GDS2 / IA locale, comptage des différences
- Application `08707276dbbe7527f4c9a7dbfc72a9832f2451ea` : paquet documentaire GDS2 enrichi du nombre d'emplacements distincts modifiés, indépendamment des catégories CAL/CVN/octet final qui peuvent se chevaucher. Prompt clarifié ; aucun identifiant, octet brut, hash ni nouvelle action transmis. L'IA ne peut toujours que prioriser des vérifications prédéfinies.
- Régression `0aa3aaefbb659c355784030b445c0c17fdba71ff` : un emplacement où CAL et CVN changent compte une seule fois ; aucune programmation vérifiée. Non exécutée.
- Bilan de reprise : deux correctifs applicatifs, deux commits de régression et deux mises à jour du journal. Pas de nouvelle extraction GDS2, de modification de firmware/corpus signé, de définition kilométrique BCM validée ni d'activation FlexFuel démontrée. Aucun test, build, Firebase, merge, release ou nouvelle branche. Les correctifs 2.1.1 restent ouverts avant recette groupée ; reprendre Pilotage et preuves GDS2/FlexFuel.


### Reprise — cohérence GDS2 Android / ponts natifs
- Windows `0a88d1a3b73aff15abf17ec0d4bc999ae2d375e7` : validation canonique des previews avant comparaison et regroupement des références répétées. Reconstitution des 92 octets depuis les champs bruts, décodage sous le même ordre et layout, comparaison du SHA-256, des métadonnées et des slots ; aucun droit de programmation inféré.
- Windows `ac97cc75a4fa68a61c89e404e3cae9643f42aa95` : régressions synthétiques pour champs numériques, empreinte, compteur et drapeau altérés, non exécutées.
- Linux `eaaf4dd93aa9da798fd4763c6e8e2b2a83e99b60` : contrôle équivalent avant comparaison et sérialisation ; objet non canonique produit un objet JSON vide plutôt que des preuves falsifiées. Android possède déjà cette admission. Pas de nouvelle extraction GDS2 ni validation sur véhicule.

### Suite — Pilotage #60
- `eac5549e69981ef984a921aefb675ac355248cf1` : correction d'une assertion historique devenue contradictoire avec le contrat d'arrêt pendant le démarrage du probe BCM ; le bouton ne doit pas dépendre de la présence d'une observation.
- `6cb32763e97fd583d9c4ed27a20d5b1230104701` : un rapport OBD simulé affiche uniquement le contexte de simulation, jamais une portée de lecture physique contradictoire. Régression source `446993011146b7a4b4b8be541d3164fca67254a9` préparée, non exécutée. Aucun changement de droit, de commande active ou de définition constructeur.

### Suite — corpus et régression native Linux
- `26f002638b68459d4d5887bb1f1201da6f9a72a0` : régression Linux intégrée au test GMLAN existant, altération CAL, SHA-256, compteur de slot et événements globaux ; vérification du rejet avant comparaison/JSON. Non exécutée.
- Knowledge `88600231ce20185143b3d55c072806e3b26f5706` et `a3a736c4c5f5a8de8f0172ea51848196f4839740` : traçabilité du contrôle canonique sur les trois plateformes, de la régression Linux et du comptage des emplacements distincts pour l'IA locale. Rapports pending, sans promotion du corpus signé.
- Knowledge `65de748c3d1fc60fcb69588186a2ad992c189822` : recalcul indépendant des huit partitions du rapport des quatre OS LFX. Dans les six paires à différences de segments nommés, Engine + EngineDiag représentent 95,11–99,33 % de ces différences (pas de l'ensemble du BIN). Fenêtres VIN communes : au plus 0,30 % des différences de recouvrement. Deux paires sans différence nommée conservent de nombreuses différences pré-calibration. Priorité documentaire Engine/EngineDiag, sans attribution de sémantique FlexFuel. Aucun BIN relu dans cette reprise.
- Bilan : trois correctifs applicatifs (Windows, Linux, Pilotage), quatre commits de régression et trois mises à jour du journal, trois commits Knowledge. Aucun test/build exécuté, nouvelle branche, merge, Firebase, publication, commande physique ou extraction GDS2. Qualification physique #137/#138/#60/#52 et preuve indépendante FlexFuel restent ouvertes.


### Reprise — accès documentaire FlexFuel depuis le chat technique
- `a34a650364d43fc2805997afc4a6ccf58669009f` : reconnaissance stricte des questions FR/EN sur le paramètre permettant l'activation, avec qualification textuelle facultative E39/E39A, LFX ou Camaro 2012. Le contexte documentaire reste celui du véhicule sélectionné ; aucune commande, valeur ni preuve physique ajoutée. Les demandes d'exécution restent séparées.
- `10493e7d8ab20b5be8c6ad899271c1d1d9663155` : régressions sur trois formulations supplémentaires. Non exécutées.

### Suite — GDS2, provenance de capture et corpus 2013
- Application `e362977414d6e1937a8f64e35607687f05497543` : un endpoint détaché d'une observation GMLAN doit correspondre au bus, CAN ID et format de la PDU originale avant extraction du corps historique. Régression `fa57da61415baa885204b5b2f824ebe678e92b84` sur bus et répondant contradictoires. Non exécutée.
- Knowledge `c6fd024470b7316038845bb85f326c9c744da1a9` : deux BIN 2013 OS 12655008 récupérés intégralement en base64, 3 145 728 octets chacun, SHA Git recoupés et 9 353 octets différents. Vérification des sept comptes de régions précédents ; nouvelle mesure de dispersion par blocs de 256 octets et suites contiguës, Engine 6 194 octets, 1 700 suites, 89 blocs ; EngineDiag 1 471 octets, 465 suites, 25 blocs. OS inchangé. Pas de nouvelle définition FlexFuel, aucun VIN ni contenu brut retenu. Rapport pending `2013/lfx-12655008-difference-dispersion-v1.json`.

### Suite — console CAN #137, erreurs terminales sans prompt
- `f694362670477e647d7ea86495b6f222145b9f6f` et `b0860a23cb1cf12b49fca8b0f91c592f2773847e` : accès non consommant à une ligne incomplète bornée du framer, reconnaissance immédiate des statuts d'erreur complets (CAN ERROR, BUS ERROR, BUFFER FULL, NO DATA, UNABLE TO CONNECT, STOPPED, ERROR) même sans CR ni prompt. Le refus explicite de capacité reste distinct. Risque traité : capture qui ne rend pas la main après une erreur terminale sans séparateur. Cette variante n'est pas attestée par la recette physique 2.1.1.
- `fe26b5341b6ba54bd5587a8d2e8db0c53b117830` : régression sur sept statuts fragmentés et une trame valide fragmentée. Non exécutée.
- Bilan de reprise : neuf commits applicatifs avant ce journal (4 code, 3 régressions, 2 journaux), un commit Knowledge d'analyse directe. Aucun test/build, Firebase, merge, release, nouvelle branche ou commande physique. Aucun nouveau VATBIN extrait, ni définition BCM kilométrique ou activation FlexFuel certifiée. Odomètre/Pilotage : critères des tickets relus, correctifs précédents conservés.


### Reprise — correctifs 2.1.1, FlexFuel/IA documentaire et corpus GDS2
- Application `67c730dca047499660a0f93fb94fb6828c68b3d0` : une opposition explicite du transport à la capture passive ne peut plus être classée comme épuisement des profils automatiques, même s'il s'agit du dernier/seul profil admis. Préserve la possibilité de récupération ; aucune preuve que ce cas soit l'unique cause de #137.
- Régression `1fa51cf8971b34e193b77c6d284856774df13a54` : refus sur dernier profil et profil unique. Source écrite, non exécutée.
- Knowledge `df9faae420770246f61262d12fd576668bd1698b` : ajout de l'OS 12655008 (2013, deux fichiers) à la matrice GDS2 d'applicabilité. Quatre OS, dix fichiers ; le précédent scan exact des références GDS2 ne couvre que trois OS/huit images, donc aucune preuve nouvelle de correspondance GDS2 2013.
- Application `aebcf639ed50c0393e80e3a55c58dd06ee3aaee5` : segmentation lexicale des identifiants camelCase/PascalCase dans FlexFuelTableEvidence, permettant de distinguer les scalaires documentaires d'activation, capteur, diagnostic et carburants mixtes. Ne confère aucune sémantique ou permission d'écriture. Régression `12ebd21531a0f7ce23304f426023151758e50502` écrite, non exécutée.
- Knowledge `f6733aa81ded0e77a3d82e1eb149380bf48923f1` : trois BIN 2014 OS 12644447 lus en mémoire depuis GitHub, longueurs et SHA retournés vérifiés, 21 comptages de régions recoupés, dispersion par blocs logiques 256 octets/suites et motifs d'égalité à trois fichiers. Engine : 9 107/6 263/3 061 octets différents, 119/90/38 blocs affectés. OS identique sur les trois comparaisons. Aucun VIN ou contenu brut publié. Rapport pending `2014/lfx-12644447-difference-dispersion-v1.json`.
- Aucun test/build exécuté ni nouvelle branche, merge, release, modification Firebase, modification des BIN, promotion du corpus signé ou accès ECU. Le diagnostic matériel de #137/#138 et #60 reste à qualifier ; activation FlexFuel et récupération firmware GDS2 non démontrées. Prochaine étape : poursuivre l'étude de la dispersion 2012 et des correctifs Odomètre/Pilotage, sans réexécuter les analyses déjà consignées.


### Complément — dispersion du corpus 2012 prioritaire et relecture Odomètre
- Knowledge `c3141f0b8199e0d6a154390cd909931d94677251` : trois BIN 2012 OS 12648907 lus intégralement, longueurs et SHA retournés recoupés, 21 comptages régionaux reproduits, alignement logique -160 pour les deux sources courtes. Rapport pending `2012/lfx-12648907-difference-dispersion-v1.json`. Les 79 différences Engine concernent 10 blocs de 256 octets et 24 suites ; les 174 différences EngineDiag concernent trois blocs et six suites (plus longue : 162 octets). Ces différences sont propres au deuxième fichier par rapport aux deux autres sur les segments nommés ; cela ne démontre ni l'ordre de révision ni une activation FlexFuel. System, Fuel et OS identiques. La paire A/C diffère de 63 876 octets exclusivement en précalibration sur le recouvrement, sans réduction à des différences VIN.
- Odomètre #138 : relecture du modèle MileageSourceReading et de MileageSessionEvidenceJson. Le chemin export distingue bien valeur brute et kilométrage utilisable, ce dernier exigeant une valeur finie non négative, confiance non UNAVAILABLE et VIN concordant. Tests de contrat existants relus ; aucun changement supplémentaire sur ce point. La panne physique rapportée reste non résolue.
- GDS2 : relecture du panneau Android et de la revue IA locale. La comparaison invalide les états obsolètes et ne déduit pas de service de lecture/écriture. Aucun nouveau contrat de transport ni extraction VATBIN dans ce lot.
- Bilan total de cette reprise : deux correctifs de code, deux régressions écrites non exécutées, trois commits Knowledge et deux mises à jour du journal. Pas de build, test, merge, Firebase, publication ou modification des BIN.


### Reprise — sources GM/VinFast originales, décodage de la table VAT
- Les cinq ZIP d'origine sont réellement accessibles et leurs cinq fichiers vatbin.bin ont été lus directement. En-tête 0x04FF, longueur déclarée +20, début de table 458, fin exacte propre à chaque paquet, compteur de groupes langue 1 recoupé avec l'en-tête. 924 341 groupes, 4 011 861 enregistrements (langue u32 LE, drapeau u16 LE non interprété, chaîne UTF-16LE terminée par NUL). Aucun doublon de langue dans un groupe. Les libellés FlexFuel, odomètre et historique ont des traductions françaises ; la règle LFX 2012 est présente dans les quatre paquets GM mais son association aux opérations reste inconnue.
- Application `70dc016758c30a14274ff46767e71adab23cbbfc` : lecteur Kotlin en flux borné et import ZIP Android depuis la bibliothèque ECU, affichage d'agrégats FR/EN, fixtures synthétiques écrites. Aucune commande ECU, donnée brute, autorisation, téléchargement ou dépendance supplémentaire.
- Knowledge `c577befac58c71d29a22dfcd3386c719b00acf90` : rapport `pending/analysis/diagnostic/chevrolet/camaro/gds2-vat-string-table-audit-2026-12-15-v1.json`, comptages par source et limites. Pas de corpus signé modifié. Sources brutes conservées dans le projet de conversation, pas sur GitHub.
- Suite : analyser les références de la table dans les sections binaires suivantes, rattacher les définitions de paramètres et règles véhicules sans extrapoler. Correctifs #137/#138, Pilotage #60, IA, FlexFuel #52 restent à qualifier. Aucun build, test, CI, merge, nouvelle branche, release ni modification Firebase.


### Suite — structure DTC VAT, IA documentaire et correctifs 2.1.1
- Lecture directe des cinq VATBIN : compteur listes à 56, limites à 60/64 ; en-têtes de 12 octets, tableaux de références contigus, lignes de 28 octets (entier brut et six références textuelles). Toutes les références résolues sur des groupes de chaînes réels ou des positions de lignes alignées, toutes les lignes référencées. GM Global mai : 972 listes, 115 431 références, 33 791 lignes distinctes, 33 043 descriptions courtes françaises non vides. 212 divergences entier/texte parmi 21 398 codes de forme SAE cinq caractères, 43 parmi 12 257 de forme sept caractères. Aucune conversion automatique ni association ECU/variante déclarée.
- Knowledge `f7fa7763cc2fb9cbfa9586e44b87a29018880aea` : rapport pending `pending/analysis/diagnostic/chevrolet/camaro/gds2-vat-dtc-list-structure-2026-12-15-v1.json` avec mesures des cinq paquets et limites. Pas de données OEM brutes dans le dépôt.
- Application `4ae2b252282a8e0aad753c9662e9e4a5c98fec64` : raccordement des agrégats VAT au chat documentaire local, action explicite, synthèse FR/EN déterministe sans envoi du fichier au modèle génératif. `e934d0d19e4907f5fee3ee5ea47c64bcce93cc7c` : validation structurelle DTC intégrée au lecteur Kotlin, affichage des comptages et divergences, fixtures synthétiques. Le lecteur Kotlin n'a pas encore été exécuté sur les archives : analyse de source indépendante en Node.js uniquement.
- Application `2276352c60886b888f510e3e85e9cd6d6c161b73` : #137 motif de refus spécifique lorsqu'aucun profil automatique n'est admis, conservation de l'indicateur de refus également en mode manuel ; régression de contrat écrite. Pas de preuve de correction du blocage sur l'adaptateur physique.
- Application `2ba66d1c89735b280ac94cf09ef32a812a61509a` : #138 projection d'affichage liée au VIN sélectionné, conservation de l'horodatage et des valeurs brutes, exclusion des valeurs utilisables et écarts d'un autre VIN, historique vérifié non masqué par un rapport d'un autre véhicule ; régression écrite. Aucun DID BCM validé ni nouvelle lecture physique.
- FlexFuel : libellés de capteur, apprentissage, réinitialisation et teneur éthanol confirmés, mais aucune liaison prouvée entre la règle LFX 2012 et une définition exécutable. Suite : relier les définitions paramètres/variantes et rechercher les références de services. Pilotage #60 relu, pas de nouveau correctif dans ce lot ; ponts natifs non encore raccordés au nouveau lecteur VAT. Aucun firmware modifié, aucun test/build/CI, merge, release, nouvelle branche, Firebase ou promotion du corpus signé.


### Reprise — décodage structurel complet des deux régions typées VAT
- Les cinq archives originales ont été relues directement dans le conteneur. Découverte : à l'offset indiqué par le champ 52 de l'en-tête, objets à en-tête 12 octets (type, identifiant, nombre), champs 12 octets (tag, double IEEE754 LE) ; puis tableaux à en-tête 16 octets (marqueur 6, identifiant, type élément, nombre), éléments doubles de 8 octets. La frontière des tableaux et celle des DTC sont atteintes exactement sur les cinq paquets. Global mai : 1 148 906 objets, 5 754 283 champs, 1 411 820 tableaux et 2 536 705 valeurs. Les identifiants locaux se répètent ; seules les positions délimitent les objets dans une source.
- Vérification directe des références : 1 403 472 champs tag 6 du Global mai résolus sur une frontière de tableau, 16 698 champs typés >6 résolus avec type attendu ; 2 154 270 éléments de tableaux typés >6, dont deux différences de type, mais aucune destination absente. Ne pas réparer ces divergences. 244 champs tag 5 non nuls résolvent des tableaux d'un autre type, et non une chaîne ; neuf champs tag 5 nuls et deux valeurs de tableau de chaînes nulles. Les mêmes catégories existent dans les autres sources, avec comptes conservés séparément. XML : langue 10 explicitement French_Canada.
- Relation documentaire vérifiée : la règle exacte LFX 2012 se trouve dans quatre tableaux du Global mai et avril, directement référencés par deux objets de sélection T43-6L et deux FPCM ; Chine : un T43 et deux FPCM, VinFast : zéro. Elle ne prouve donc pas une activation FlexFuel ECM. La condition exacte Global Zeta / E39 six cylindres existe dans 12 objets de chacune des quatre sources GM, mais pas de lien direct démontré vers les paramètres FlexFuel sélectionnés.
- Global mai : 49 094 objets de la forme 16924 / [3,5,5,5] avec clé et libellés de module, dont quinze objets ECM pour les six libellés ciblés (capteur 2, apprentissage 4, reset 2, teneur alcool 3, odomètre 1, historique 3). L'apprentissage existe aussi sous un autre module ; historique également. Les parents directs sont des tableaux typés et les parents suivants des listes de données et de contrôles, dont les catégories carburant et historique. Ni DID ni contrat d'activation déduits.
- Knowledge `99297c68b4ae89474e0a710514ae9c7c6796fdb0` : rapport pending `pending/analysis/diagnostic/chevrolet/camaro/gds2-vat-object-graph-2026-12-15-v1.json` ; aucun contenu brut, aucune promotion signée.
- Application `7cf6c355254e7a8e9d261f970d2d37a16a6a360b` : lecteur Kotlin en flux, positions/types bornés, références de tableaux via BitSet, références typées corroborées, comptages ciblés et régressions synthétiques écrites. Pas de compilation ni exécution Kotlin sur archives. Suite : projection UI/IA locale, qualification de la navigation et des conditions, correctifs #137/#138/#60, adaptation des ponts. Pas de nouvelle branche, Firebase, merge, CI, test ou commande ECU.


### Reprise 19:55 — relations de paramètres, répertoire véhicule et correctifs
- Les cinq ZIP originaux étaient accessibles et ont été relus directement, au moyen d'une analyse indépendante locale Node.js, sans redistribuer les sources. Rapport Knowledge `94930419940e523130db57e18468a5ba258e04fc` : parents immédiats des six libellés ECM exacts. Global 416 parents distincts, China 183, VinFast 9. Global : 7 listes ECM Odometer toutes Freeze Frame/Failure Records, 14 objets de contrôle Fuel Composition Reset, 123 listes Calibration History Buffer ; mêmes comptes dans les deux versions de chaque marché GM. Pas de preuve de lecture live ou de fonction d'activation.
- Application `c960f030fd7676c9aec7f6bf8b9c3eeed85fc1c3` : lecteur Kotlin des parents directs ciblés et catalogue des fonctions (12 octets/entrée, ID unique et pointeurs contrôlés), UI et chat documentaire FR/EN, tests synthétiques écrits. Les compteurs de parents sont dédupliqués par position d'objet, par thème ; aucun identifiant de catalogue exécuté.
- Knowledge `243f58de351835c2f4747aca5e8370853296976e` : répertoire véhicule à préfixe 44 octets, enregistrements 44 octets, paires de propriétés et groupes enfants 16 octets. Global mai 97 249 lignes, 246 526 paires de propriétés, 40 140 groupes enfants ; quatre motorisations LFX/L99/LS3/LSA et deux choix de transmission. China deux versions : LFX, automatique/manuelle. VinFast : aucune entrée Camaro 2012. Aucune donnée machine privée publiée. Application `e0996e793cca1508e15aefd691175265388abbac` : lecteur borné, UI/IA locale, tests écrits ; choix documentaires sans modification de profil.
- Knowledge `226e733c137abec6b4f2fc3be9af2e4902154079` : jointure exacte clés/libellés ECM type 16924 vers définitions 17297, puis tableaux 17283 (numériques) et 17276 (formules). Global 38 définitions ciblées (6 capteur, 6 learn, 2 reset, 13 teneur, 1 odomètre, 10 historique), China 24, VinFast 5. Les quatre GM confirment candidat 0x34B2 (champ largeur-like 4) et brut/64 km en contexte freeze-frame, candidat 0x20A3 et brut ×1 Hz, variantes teneur 0x52 et 19716 décimal avec plusieurs échelles. Pas de preuve de service, endian, famille ECU, véhicule exact ou lecture live ; aucun payload de contrôle ni offset de calibration publié. Ces définitions ne sont pas encore reliées à une route native exécutable. Aucune activation FlexFuel certifiée.
- Application `83d643297112cc51ba0b5a9d6c2906ca2ecf12ae` : admission Console et Odomètre vérifie aussi états de propriété du canal publiés (capture, envoi, DoIP) ; export kilométrage distingue confiance brute et utilisable pour VIN sélectionné ; absence de route BCM dans Pilotage affiche un motif. Régressions source écrites, non exécutées. #137/#138/#60/#52 restent ouverts.
- Suite prioritaire : relier définition et variantes exactes (en particulier E39/E39A et autres libellés odomètre BCM/IPC), corroborer le service de lecture avec trace indépendante, porter les résultats qualifiés aux ponts Windows/Linux, poursuivre corpus firmware séparément. Pas de nouvelle comparaison BIN firmware dans cette session. Pas de compilation, test, CI, merge, nouvelle branche, release, modification Firebase ou du corpus signé. Les lecteurs Kotlin doivent encore être validés sur les archives à la recette groupée.


### Reprise — Odomètre BCM/IPC, corpus interannées et index navigation GDS2
- Les cinq ZIP étaient accessibles (copies VATBIN locales relues directement). Knowledge `01de5007bff76893f230514d2bb6aa7f5f1296d7` : jointure clé/libellé exacte des objets 16924/17297 pour BCM, IPC et ECM Odometer générique, dédupliquée par position de définition dans chaque module. Global mai : BCM 35, IPC 32, ECM 35 définitions (33/30/33 signatures distinctes) ; avril 36/33/36 ; China 20/20/20 ; VinFast 1/1/0. Des clés sont partagées entre modules : aucun stockage indépendant ni DID validé. Listes BCM identification (37 Global), IPC identification et affichage (41 Global), ECM générique aussi autres listes moteur ; distinguer du libellé exact ECM Odometer (7 listes freeze frame Global).
- Application `55e03282b33852cd655a578739eba61072eb79fd` : jointure exacte clé/libellé en Kotlin, six thèmes ECM + trois Odometer génériques séparés, déduplication et comptages bornés, UI FR/EN et chat local, fixture synthétique écrite. Les résultats des mêmes critères ont été recoupés sur les cinq fichiers en Node.js, pas par exécution Kotlin.
- Knowledge `72406f173e8adaabf9dbf5b2b8bb7fff29842950` : récupération complète base64 des deux BIN 2014/2015 OS 12654753, SHA retournés/longueurs recoupés ; alignement analytique +160 sur 2014. Les 66 078 différences connues se répartissent en 6 574 suites (maximum 1 119 octets) et 329 blocs 256 octets avant 131072 ; zéro écart après. 36 125 différences ne comportent ni 0x00 ni 0xFF sur aucun côté. Pas de datation, sémantique FlexFuel ou interchangeabilité déduite.
- Application `cbe375565f05db1bb5927ced10c57f2a71f3978a` : #137 échec après probe automatique affiche explicitement perte de liaison ou refus physique ; aucun verrou automatique d'épuisement si refus ou déconnexion. Pas de modification des règles TX. Régression source écrite. UI VAT protège le passage au chat d'un agrégat incohérent.
- Knowledge `61bde327079f197f40cd2b8f8f1b983c1bbe03a5` : nouvelle structure entre fin des groupes enfants du répertoire (préfixe +20) et champ en-tête 48. Index 12 octets : (racine 56 octets, ID état, référence objet/tableau), ou (0,0, référence ligne répertoire). Toutes les références résolues dans les cinq sources ; états 28 octets, IDs uniques par racine, contigus. Global mai 39 525 entrées (1 000 répertoire, 38 525 graphe), 21 racines, 4 407 états. China 20 racines et 4 386 états ; VinFast 20 et 4 013. Chaîne 17157 -> tableau 17157 -> objet 17160 Module Data Node -> tableau 17160 -> index : 257 références Navigation ECU ID Global, 117 China, 0 VinFast ; E39 83/E39A 230/communes 56 Global, 26/99/8 China. Les règles LFX existent pour les deux familles, y compris E39A 6cyl avec FPPM, sans année 2012 dans les conditions de sélection examinées. Aucune révision privée ou chaîne machine exportée.
- Application `e8af5cab582596b59ea0ddf3e1b3441f9cd7e3c0` : lecture Kotlin bornée de l'index, racines et états, corroboration des frontières du graphe, regroupement des références E39/E39A ciblées, UI/IA locale, tests synthétiques écrits. Les états ne sont jamais exécutés, les paramètres de fonctions et suffixes opaques ne sont pas interprétés. Aucun changement de profil physique.
- Suite : suivre les états et leurs références de paramètres dans les racines Data Display / Freeze Frame / ECU ID et rattacher au véhicule sélectionné, sans inférer de protocole ni exécuter des commandes non qualifiées. Porter les structures qualifiées aux ponts natifs, traiter les autres tickets #138/#60/#52 (pas de nouveau correctif spécifique à ces tickets dans ce lot). FlexFuel activation, lectures BCM/IPC sur véhicule et firmware via GDS2 restent non démontrés. Aucun test/build/CI, merge, release, nouvelle branche, modification Firebase, corpus signé ou écriture ECU.


### Reprise — couverture de navigation, odomètre J2534, FlexFuel et analyse des octets LFX
- GDS2 Android : commits `952a9211`, `5d431637`, `4335f67b`, `e569444d`, `bddeb480`, `853a04aa`, `ce403abe`, `fe5c005f`. Le lecteur distingue les occurrences des triples distincts (racine, état réel, cible) et la couverture des états avec entrée d'index. Compteurs de famille toujours en occurrences ; UI FR/EN et chat documentaire local valident et expliquent ces agrégats. Tests source du doublon, état non indexé et incohérences écrits, non exécutés. Knowledge `a0d2bd56` dérive les répétitions depuis le rapport original `61bde327` : Global mai 38 525 lignes, 18 935 triples distincts, 19 590 répétitions ; avril 19 516 répétitions, China 5 287/5 166, VinFast 56. Les ZIP originaux n'étaient pas visibles dans les fichiers de cette reprise ; aucune nouvelle lecture VAT directe ni valeur de couverture des états sur ces archives. Ce n'est pas une preuve de service ECU, ni de véhicule compatible. Portage natif restant.
- Correctif #138 : `cfe796db`, `65a57bb2`, `1562cb77`, `69cf5e78`. Sur J2534, un payload A6/D3 assemblé mais invalide est conservé comme observation brute, exclu du décodage et n'annule plus les autres lectures indépendantes. La validation seule est capturée ; les erreurs de transport et changements de scope continuent d'interrompre le relevé. L'admission PID annoncé et les deux VIN concordants restent requis. L'écran et la recette de release exposent les tentatives et les PID invalides. Contrat source écrit, non exécuté ; cas physique utilisateur toujours ouvert.
- FlexFuel : `80bcc497`, `938fd45d`, `4aac30b6`. La copie retournée est elle-même hachée ; le tampon source copié et les octets originaux attendus y sont revérifiés avant la prévisualisation hors ligne. Les champs bornés sont copiés pour éviter les mutations du demandeur. Cas de régression écrit. Aucun offset ni valeur d'activation qualifié, aucun mécanisme de programmation ajouté.
- Corpus : Knowledge `c2c32464`, rapport `pending/analysis/firmware/chevrolet/camaro/2012/lfx-12648907-fill-and-bit-difference-v1.json`. Les trois BIN LFX 2012 OS 12648907 ont réellement été récupérés intégralement en base64 via GitHub ; SHA de blob retournés et tailles recoupés, 21 comptages régionaux antérieurs reproduits. Nouvelle classification des différences par présence de 00/FF et popcount XOR, pages logiques 4 KiB. Précalibration AB 34 142, AC 34 731, BC 279 différences où aucune valeur n'est 00/FF ; BC 15 294 des 15 573 différences impliquent 00 ou FF. Les 266 différences des segments de calibration B contiennent 181 octets sans 00/FF. Ne pas déduire qu'une valeur 00/FF signifie mémoire effacée, qu'une page 4 KiB est un secteur ECU, ni un état FlexFuel/une date de firmware. Aucun VIN ou contenu brut publié.
- #137 Console et #60 Pilotage : aucun nouveau correctif spécifique dans cette reprise. Les correctifs antérieurs restent dans la PR #139 et la recette matérielle ouverte. Aucune compilation, exécution de tests, CI déclenchée volontairement, fusion, nouvelle branche, release, modification Firebase, publication signée ou programmation ECU.
- Suite : reprendre les liens racine/état/paramètre sur les ZIP originaux lorsqu'ils sont accessibles, portage des lecteurs VAT qualifiés aux ponts, qualification des définitions BCM/IPC et FlexFuel, et correction des défauts de recette encore reproductibles. Ne pas recommencer les comptages BIN validés ; rechercher des preuves indépendantes de la sémantique des champs.

## Reprise complémentaire — bornage des sélecteurs CAN, recoupement GDS2/CVN (15/12/2026)

- **Console CAN #137 — interface uniquement :** `7ab3f71cf7a9be34f2c62d358d525ce8316154c1` borne à 4 096 valeurs distinctes les sélecteurs de CAN ID issus de l'historique RX comme ceux issus des trames typées, avant tri et matérialisation. Les ID 11 et 29 bits restent séparés ; aucune trame d'origine n'est supprimée des archives par ce filtre. Régression synthétique 5 000 ID dans `d0e81d859516a5ce87f2d570305c3a81c6ddcf21` ; correction de type `CanTraceFrame.lineNumber: Int` dans `e40d811ae9e147e2d84680e24090cf36703b8654`. Ces tests sont écrits, non exécutés. Ne démontre pas la résolution du refus ATMA, des blocages de transport ni la disponibilité SW-CAN sur le matériel du propriétaire.
- **GDS2 — corrélation de deux historiques hors ligne :** `215a5fc301a1a6ba661e3d4fea07069903f9aa8c` ajoute `GdsCalibrationHistoryPreview.sharedReferences`, lecture seule, qui rejette les buffers forgés/incompatibles, élimine les références CAL vides/0xFFFFFFFF, conserve tous les emplacements et l'ensemble avec multiplicité des CVN 32 bits. Les références CAL communes sont cherchées hors ordre des slots, sans déduire une identité firmware. `9a67ac4e3e04f723cdf563bb008aa4c33d059614` ajoute les assertions synthétiques ; `51f862c393de741a230b26cb5b1c921f84968bf5` et `f260ea5bc3f97c8be41b9e2e2f7e172457f8e545` les libellés EN/FR ; `965a3065bb7402b5fe8c1a53a6b340845db88023` raccorde le résultat à l'aperçu Android et au panneau IA documentaire existant sans transmettre de CAL/CVN ni octets au modèle.
- **Corpus et hypothèses FlexFuel :** Knowledge `9860ac80fbe1edf40966c3fd4911fefec8a7dc47` publie uniquement un recoupement méthodologique en `pending/analysis/diagnostic/chevrolet/camaro/gds2-calibration-vs-e39-corpus-limits-2026-12-15-v1.json`. Il épingle deux rapports antérieurs : historique GDS2 candidat 92 octets / CVN brut 32 bits, index E39 2014 où la même référence System CAL 12654300 possède deux CVN stockés distincts (44224 / 13058). **Le lien de représentation entre le CVN brut GDS2 et le CVN indexé n'est pas établi** ; aucune association ECU/OS réelle, datation, adresse mémoire FlexFuel ou firmware téléchargeable via GDS2 n'est déduite. Les résultats BIN 2012 et paramètres FlexFuel candidats déjà consignés ne sont pas requalifiés.
- **Validation :** commits retournés par l'API GitHub ; aucune compilation, test Kotlin/JUnit, CI, Windows/Linux, recette physique, nouvelle branche, merge, release, modification Firebase, publication signée du Knowledge, accès véhicule ou flash. Les tests ajoutés attendent la campagne groupée 2.1.2. #137, #138, #60 et #52 restent ouverts.
- **Prochaine priorité :** poursuivre la qualification des captures GDS2 d'un ECU identifié et de la conversion CVN, sans transposer les valeurs de 16 bits en 32 bits ; inspecter les chemins réels de Pilotage/Odomètre sur l'adaptateur en recette ; poursuivre FlexFuel E39/E39A uniquement avec corroboration indépendante des champs et du checksum, jamais écriture spéculative.

### Recoupement officiel GDS2/SPS et consolidation IA documentaire

- GM distingue sur son site officiel la consultation diagnostique GDS2 / Tech2Win de la programmation de modules par SPS, avec couverture variable de GDS2/Tech2Win pour les véhicules antérieurs à 2014. Référence : https://www.gmparts.com/trade-professionals/diagnostic-support-resources . **La présence d'une définition documentaire LFX 2012 dans un VATBIN ne valide pas à elle seule une opération GDS2 sur ce calculateur ni une possibilité de récupération de firmware.**
- OpenDash et sh705x-emu restent des références méthodologiques limitées à l'adaptateur Scanmatik SM3/J2534 et au calculateur Denso SH7059 de l'Opel Astra J : https://github.com/PabloSoage/opendash et https://github.com/PabloSoage/sh705x-emu . Pas de transfert d'adresses, services, fréquences ou code vers un E39/E39A Camaro.
- Application `b11ce8c6c714420f8be8a54d7797c31a478bb943` : la revue IA locale de deux historiques GDS2 utilise maintenant uniquement `sharedCandidateCalReferences` et `sharedCandidateCalRawCvnDisagreements`, calculés sur les previews canoniques et sans aucune référence CAL/CVN ni octet transmis au modèle. Le prompt rappelle l'interdiction d'en déduire une identité firmware ou un reflash. Régression synthétique `ad897c21b3bcf2a00a118f11fba04d3abdf50f19` écrite et non exécutée.
- Corpus Knowledge `9aefcb6be01129a1dbdd7c1a43cfb35f02f27e91` et `3a3c9349a0760d3e1d4a437f54737b3b1c45b224` : preuve en attente enrichie des références officielles et du contrat IA agrégé, sans promotion signée, rediffusion des fichiers OEM ni données personnelles.
- Aucun test, build, CI, simulateur physique, release, fusion, Firebase ou ECU écriture dans ce lot. Les préconditions FlexFuel #52 (sens des champs, checksum, sauvegarde, restauration, interface physique) restent non satisfaites ; #137, #138 et #60 gardent leur statut ouvert.

### Parité Windows/Linux de l'analyse GDS2 hors ligne

- Windows C# `21ce54e5f7e2e56d1b3c559bd70dce00e59d9480` : la commande existante `--inspect-gds-calibration-history` et le panneau WinForms incluent automatiquement dans leur JSON de comparaison les compteurs `shared_cal_reference_count` et `shared_cal_raw_cvn_mismatch_count`. Références CAL non nulles et différentes de FFFFFFFF, égalité exacte sur 32 bits, multiplicité conservée des CVN bruts. Fixture synthétique ajoutée à `GdsCalibrationHistoryPreview.SelfTest`, non exécutée.
- Linux C++20 `90adbe595b293b581006e57c8cee91766807ae69` : mêmes compteurs, même politique sur les données brutes 32 bits, sans dépendance nouvelle ni commande ECU. Régression ajoutée au test natif existant `test_gmlan_identity.cpp` par `4d3b00c24a98a8440f69007b4cdafd196e512a71`, non exécutée.
- Android `25e079aff6a8c13e32150fe3abd3a7c7be9d4b33` : assertion supplémentaire de présence du panneau CAL commun seulement après concordance des empreintes de deux buffers, et présence des traductions FR/EN, non exécutée.
- Knowledge `f97a11418339f55f989975875f8b5f42c08a0603` : rapport provisoire de recoupement mis à jour avec la parité des trois plateformes. Aucun fait ECU supplémentaire, aucune preuve d'activation FlexFuel, de disponibilité SPS/GDS2 firmware ni conversion CVN justifiée. Les chemins de pont restent propres à CamaroDiag, pas à GDS2.
- Aucune compilation, test, CI, merge, release, modification Firebase ou promotion signée du corpus. Maintenir #137, #138, #60 et #52 ouverts ; réaliser la campagne de recette logicielle et physique au jalon prévu.

## Archive GM Global 2026.06.06 — analyse directe et intégration source

- **Source réelle fournie** : `deliverable_GM Global v2026.06.06.zip`, 45 979 006 octets, ZIP CRC de toutes les entrées valide, SHA-256 `951a79b8a9ed86bf30eddd8313a36d17bcdc9344edec87ad887664decb422c22`. Le `BinaryFile/vatbin.bin` original contient 254 686 256 octets (SHA-256 `c10ea1540d30aecd6ea2fb0fd14ac0cf763e08248559d762cfa02b9b09426a2d`), la date XML déclarée est 2026-06-06 14:57:50. L'original et les 8 866 HTML **ne sont pas** publiés dans GitHub.
- **Référencement véhicule** : XML 944 lignes de véhicules, Camaro 2010–2024. Le répertoire binaire Global confirme en 2012 six groupes de questions, LFX/L99/LS3/LSA et automatique/manuelle ; 111 780 lignes, 285 317 paires de propriétés, 46 567 groupes enfants. Aucune identification de VIN physique, de protocole ou de route ECU associée.
- **Structure vérifiée directement** : 284 011 groupes de chaînes et 1 087 069 enregistrements (fin exacte, sans doublons de langues) ; 1 276 669 objets / 6 430 386 champs, 1 623 254 tableaux / 2 928 953 valeurs ; 22 racines, 4 981 états, 43 082 entrées d'index ; 83 références E39, 230 E39A et 56 communes à l'inventaire documentaire de navigation, comme en 2024. Aucune référence tableau/origine d'objet non résolue ; deux discordances de type de valeur de tableau conservées sans correction.
- **DTC 2026** : 1 072 listes, 163 118 références et 41 943 positions de lignes, dont 40 468 descriptions courtes en français canadien. Toutes les lignes sont référencées ; aucun pointeur de liste ou de texte hors limite. Formes SAE à cinq caractères : 21 548 lignes, 216 discordances valeur/texte ; sept caractères : 20 259 lignes, 57 discordances. Aucune conversion automatique en service ou code émis. Par rapport à Global 2024.05.08, le nombre de lignes DTC augmente de 8 152, sans impliquer une augmentation de compatibilité Camaro.
- **FlexFuel et Odomètre** : la chaîne de sélection LFX 2012 existe dans quatre tableaux, parents directs : deux T43-6L et deux FPCM, **pas une preuve d'activation ECM FlexFuel**. En ECM, le jeu de libellés documentaires ciblés comporte Sensor 2, Learn 4, Reset 2, Fuel Alcohol Content 3, ECM Odometer 1 et Calibration History Buffer 3 lignes ; le libellé générique Odometer a cinq lignes BCM, deux IPC et cinq ECM. Ces occurrences ne qualifient ni service DID, capteur E85 installé, scalaire d'activation, lecture total kilométrique, transmission, checksum ni téléchargement de firmware via GDS2. Dans le ZIP, aucun fichier image de flash ECU ni API de téléchargement OEM n'est identifié.
- **Knowledge public : preuve seulement** `acad23889d8c2fbb2906676aaf575dfda0e07f6c`, actualisée par `737f780894242251e99256f2e60d298ceab4bad6`, rapport `pending/analysis/diagnostic/chevrolet/camaro/gds2-vat-gmglobal-2026-06-06-direct-audit-v1.json`. Inventaire des sources incrémenté à six ZIP, hash/CRC et origine privée `5a8bb77cffe4c80018a4105f4abec6d6d9cd759e`. Pas d'import brut, de signature de corpus ni de diffusion OEM.
- **Code Android natif** : `87a9eee51fee6c704751df1177244d0ab797f160` ajoute au résultat VAT un `declaredEdition` strictement limité au premier groupe anglais et à une forme `GM Global/China vAAAA.MM.JJ` ; c'est un **libellé auto-déclaré**, jamais une preuve OEM. UI `cedc9978ea0436f3f7615baf0cef67fbb9c7727d`, chaînes EN `902aeb6f0135cea91e3830da173b50605017fba4` et FR `cbd5a172886e05ad1491e619f48aab4cd8b5fad4`. `7f3fff9a4c20251ad578e979296ff9795d86ef9d` supprime ce texte avant la préparation des agrégats pour le chat IA, conservant les comptes uniquement. Sources de régression `0c1d39e6bbe939635270da3ca76723d454f56f4f` et `9dd6348c1e5dde835273bae0ca43965ba6399dd4`.
- **Validation** : analyse des octets originaux hors ligne réalisée avec un outil de préparation interne uniquement ; le chemin Kotlin de l'application **n'a pas encore été exécuté sur le ZIP 2026**, et aucune compilation, test, workflow, CI, banc ou commande ECU n'a été lancé. Tests à la release groupée 2.1.2. Aucun Firebase, nouvelle dépendance/langage applicatif, branche, fusion, publication de release ni écriture firmware. #137/#138/#60/#52 restent ouverts.
- **Suite sans refaire les acquis** : valider à la release l'import natif sur cette archive précise (temps, annulation et bornes), puis rejoindre les définitions de paramètres et états de navigation à une variante 2012 exacte et à un service d'acquisition observé indépendamment ; maintenir les mesures sans écriture sur E39/E39A, et continuer les correctifs 2.1.1 en parallèle.

### Découverte bloquante évitée — changement de disposition des définitions GDS2 2026

- **Analyse directe supplémentaire du nouveau `vatbin.bin`** : les 76 450 objets de type 17297 ont tous **neuf** champs, balises `[5,6,6,3,6,5,5,5,6]`. Le lecteur `VatObjectGraphReview` ne rapprochait que les huit champs `[5,6,6,3,6,5,5,5]` de 2024. Sans adaptation, **aucune des jointures ciblées de définitions 2026** n'aurait été reconnue : risque de faux zéro silencieux, notamment FlexFuel/Odomètre. Le neuvième champ est une référence de tableau `tag 6` dont la sémantique n'est pas déduite ; sa destination reste contrôlée par le parcours générique du graphe.
- **Correctif Kotlin** `c8d178230b9c2f7ed5df6980a85cf6c97a74b1dc` : les joints strictement documentaire clé/libellé acceptent les formes 8 champs historiques et 9 champs nouvelle édition, avec exigence expresse de `tags[8]==6`. Les huit premiers champs et les vérifications des références demeurent inchangés ; aucune nouvelle commande, DID, adresse, portage Windows/Linux ou droit d'écriture. **Régression synthétique source** `0154abb47f880d0db46aff4c78e3eda811850ec8` : parité 8/9 et refus d'une neuvième balise inattendue ; non exécutée.
- **Recalcul indépendant sur les octets 2026** : jointures ECM ciblées sensor 7 (2024 : 6), learn 6 (6), reset 3 (2), Fuel Alcohol Content 14 (13), ECM Odometer 1 (1), Calibration History Buffer 10 (10). Odometer générique BCM 38 (35), IPC 34 (32), ECM 38 (35). Ceci décrit des **définitions source**, pas des capacités d'un ECU Camaro 2012 ni une fréquence de capteur validée. Aucun format de requête BCM/IPC ni champ d'activation FlexFuel certifié.
- **Preuve Knowledge** `b538e91dd1b5ebc625b8f01f42899194379a833f` : le rapport de l'édition 2026 conserve la forme des tags, les comptes 2024/2026, la limitation du neuvième champ et les commits. L'original source reste uniquement local, hors GitHub.
- **État** : correctif de source effectué et journalisé, mais pas de build, JUnit, recette matérielle ni autorisation de programmation. Validation groupée 2.1.2 toujours requise avant d'annoncer l'import natif 2026 comme fonctionnel. Reprendre par analyse d'applicabilité réelle E39/E39A et qualification BCM/IPC, sans extrapoler des nouveaux comptes de définitions.

### Reprise source GDS2 2026 — typage du neuvième champ contrôlé

- Audit direct du ZIP nouvellement fourni et du membre `vatbin.bin` (SHA identiques à l'inventaire). Le premier groupe anglais est effectivement `GM Global v2026.06.06` ; compteurs structuraux d'en-tête 284 011 groupes, 1 072 listes DTC, 318 références de catalogue de fonctions. Lecture par Node.js **outil d'analyse interne**, pas un runtime applicatif.
- Nouveau résultat source : les **76 450** objets 17297 ont exactement les neuf balises `[5,6,6,3,6,5,5,5,6]`. Leur neuvième champ référence **76 450 positions distinctes**, toutes résolues, toutes des tableaux de type 5 à **zéro élément**. Le tag final ne fournit donc aucun champ non vide directement exploitable, et n'établit aucune activation FlexFuel, aucun service, aucun DID ni firmware.
- Application `e3b616a8e0e7738f01cb5576402a41df1c39fe80` : le lecteur Kotlin de graphe VAT conserve l'admission 8 champs (2024), mais une association 9 champs (2026) n'est admise que si le pointeur final rejoint bien un tableau vide de type 5, à une vraie frontière d'objet tableau. Les autres associations ou trames inconnues ne deviennent jamais une action ECU. Régression synthétique `53108b4f020a32923b4620869adb1d5dd5add9d4` contre types ou longueurs non conformes ; source enregistrée, **non exécutée**.
- Knowledge provisoire `b35645334e1eaeb91190784e96c9dd37dc177d4d` ajoute ces comptages et conditions au rapport source 2026. Aucun original publié, aucun code propriétaire intégré. Compilation/tests de release 2.1.2 toujours à faire ; #137/#138/#52/#60 restent ouverts.

## Session prolongée — GDS2 2026, odomètre multi-module, FlexFuel documentaire

### Nouvelles preuves directes de l'archive privée

- Source relue : `deliverable_GM Global v2026.06.06.zip` et VATBIN originel (empreintes déjà épinglées). Analyse directe hors ligne en Node.js interne, sans exécuter les lecteurs applicatifs : premier groupe anglais `GM Global v2026.06.06` ; en-tête 284 011 groupes, 1 072 listes DTC et 318 références de fonctions de catalogue. Ces éléments restent des **déclarations du fichier**, pas une preuve d'authenticité OEM ni une autorisation ECU.
- **Nouvelle vérification des 76 450 objets type 17297** : neuf tags exacts `[5,6,6,3,6,5,5,5,6]`. Les 76 450 neuvièmes pointeurs sont tous distincts et résolus vers des tableaux type **5**, chacun de **longueur nulle**. Aucun paramètre supplémentaire non vide ou code d'activation FlexFuel déduit.
- La jointure documentaire ciblée `16924 / 17297` retrouve 151 associations module/label/définition sur neuf thèmes, mais **38 positions source uniques** pour l'odomètre générique nommé BCM/IPC/ECM : BCM 38, ECM 38 (mêmes 38 objets), IPC 34 (tous parmi ces 38). 34 objets communs aux trois modules ; les définitions de menu **ne sont pas des mesures indépendantes** ni la preuve d'une mémoire kilométrique dans chacun.
- Parents directs des six libellés ECM exacts : 433 parents distincts en 2026 (416 en 2024). Sensor : 71 listes de données, Learn : 91, Reset : **15 objets de type contrôle** (2024 : 14), Alcohol Content : 263 listes, ECM Odometer : sept listes **toutes Freeze Frame/Failure Records** (comme 2024), Calibration History Buffer : 131 listes (2024 : 123). Type contrôle ne certifie pas le payload, la permission, la cible ni l'effet d'une commande.
- Analyse indépendante des références des 151 définitions : champs de référence de tableaux type 17283 à un élément et 17276 à zéro ou un élément ; objets cibles aux structures de huit champs conservées, sans traitement de leurs valeurs comme des services. L'ajout 2026 reste uniquement un tableau vide type 5. **Ni total odometer live, ni PID/DID BCM/IPC qualifié, ni activation FlexFuel.**
- Sous-archives originales : `HTML.zip` contient 8 866 fichiers **HTML** seulement ; `AppletData.zip` trois GIF et un PNG ; `Configuration.zip` un fichier properties ; `StyleSheets.zip` un fichier XSLT. Aucun fichier autonome firmware BIN/HPT/CAL/HEX dans ces archives imbriquées ; cela ne tranche pas l'existence éventuelle de services de téléchargement GM externes. Aucun contenu OEM publié sur GitHub.

### Sources modifiées, régressions préparées et statut

- Lecteur Kotlin `e3b616a8e0e7738f01cb5576402a41df1c39fe80` : vérification bornée, en parcours de graphe, du tableau vide type 5 référencé par un neuvième champ admis. Test synthétique de refus types/tailles non conformes `53108b4f020a32923b4620869adb1d5dd5add9d4`. La forme à huit champs reste acceptée.
- Modèle Kotlin `001a5e176af2862c69a37855c3d8b6ebd167dfc6` : `OdometerAliasAudit` calcule nombre de définitions source distinctes et intersections BCM/IPC/ECM à partir de la **même position d'objet 17297**, sans inventer stockage indépendant. Admissions de l'agrégat pour le chat local `253dcec765e7c239ebfda158926af745af05bc28`, correction d'accès aux constantes `f660e4a84875c4391f8f6184e7c519043d72d9fc` ; formule d'inclusion-exclusion, aucune valeur de kilométrage inventée.
- UI VAT Android `3bce2a0104ddbdc611a68871d306263505e3880c` et textes FR/EN `c481ce832c94d4a89cba508fc0c05cda4ae7db21`, `180cf7bdde3c4e53a0864b54dce0785832e151fa` : recouvrement documentaire explicite. `f3d48b7c8ffecfe9030c9fb934ba3f663f8a02eb` affiche le statut historique Freeze Frame seul pour le vrai libellé ECM Odometer (textes `0f9af7aa74b0307be23a060b0ee784c175f73279`, `b327c4e5be608348906fbef67a6b542425b5bac4`). `1a341cbe212370a7998b3bcdeafb3018d569b589` explique que les objets Reset documentaires ne sont pas des commandes FlexFuel validées (textes `c66d6b67df56abdaa0c9045b8e550661b6bac887`, `a1cfa938b9c7f9bbcd8d60a18a3f48585bd1590f`).
- Sources de régression `114bd0f0e48c8ae0fee7a0a1be0434c7b9fb6b06`, `9fb5f5d7a6b0e0e612cdec6b98978c9f763a31f0` et `acebd98e3e49a4f412b2b9dd73460c42498004ac` ; **non exécutées**. Le rapport Knowledge pending `pending/analysis/diagnostic/chevrolet/camaro/gds2-vat-gmglobal-2026-06-06-direct-audit-v1.json` est à jour au commit `212652e71ff5e1544691e3751c086fe3fb1570ef`, sans octets OEM ni promotion dans le corpus signé.
- **Bilan de validation** : modifications sources poussées sur la branche existante `chore/unified-ci`, PR #139 non fusionnée ; aucune compilation, JUnit, CI, banc, livraison de release, changement Firebase, nouvelle dépendance/langage applicatif, TX vers ECU, modification de BIN ou flashage. #137 console CAN, #138 kilométrage physique, #60 pilotage et #52 FlexFuel activation restent ouverts. Pour la campagne groupée 2.1.2 : tester les parsers 2024/2026 sur vrais ZIP, les alarmes de régression et la projection UI ; sur véhicule ne tenter que les services déjà qualifiés par des traces indépendantes.

## Rectification de source — archives **GM DPS** fournies par le propriétaire

- **Clarification explicite de l'utilisateur** : les nouveaux fichiers sont des **archives de GM DPS**, non un format de cartographie inconnu. Elles peuvent contenir des éléments d'utilitaire/programme de maintenance (`BIN`, `TBL`, `DTM`) ; la petite taille des membres **ne prouve pas** l'absence de procédures embarquées. Ne pas les décrire comme des images complètes de calibration ECU sans preuve.
- **Preuves directes, sans exécution** : 11 fichiers isolés initiaux dont `ClearSBAT_DID_FFdata*.bin`, `calfil00/01/02.DTM`, `BCM_MecToZero.bin` et TBL ; puis 28 ZIP GM DPS, famille ancienne `Set_MEC_to_zero_*` (11 archives BIN 143 octets + TBL 3 286 octets), famille `UDS_SetMecToZero_*` (17 archives BIN 143 octets + TBL 5 206 octets), CRC valides. Différences BIN intra-famille : un octet par rapport au module de référence ; aucun adressage/protocole/algorithme de sécurité déduit. Il s'agit d'utilitaires de programmation/maintenance GM DPS, **pas** de corrections kilométriques ni d'activation FlexFuel prouvées.
- **Knowledge public : rapports d'empreintes et métadonnées uniquement** `pending/analysis/diagnostic/chevrolet/camaro/dps-mec-utility-package-static-audit-2026-12-15-v1.json` (création `9aa2b776ce71b51f01158183fbe51294bc215a3d`, rectification de provenance `d21c299259cb4e3015e7d807455c676da537525f`) ; et `dps-mec-legacy-uds-package-cohort-2026-12-15-v1.json` (création `131faef7659cc7f3f6f641fb3a35945a221bbda6`, rectification `b6cd473a3b697e00121aeb14b75276a5133d9a6d`). Le propriétaire identifie la famille GM DPS ; **authentification cryptographique OEM et compatibilité exacte du véhicule non encore vérifiées**. Aucun octet brut ni script publié.
- **Intégration native 2.1.2** : `DpsUtilityArchiveReview.kt` `67e8b9ba736df2ba4850e7c2a94cac9e8bb34fe0` et `70befe4f133c78cf10c37503f12f6739e0b4d85e` classent les couples BIN/TBL des deux familles en lecture seule et bornée, avec SHA-256, tailles, signaux descriptifs, différences des noms de modules, aucune commande exécutable. Régressions source `4ad4d85182a6bdfb4e56ca79369e9785dd17b5f3` et `928fa5439317ad92aae9cf12a61cfe1acfa7b9cb` ; non exécutées.
- **Correctif de classement dans la console de calibration** : `CalibrationFileInspector.kt` `f48e571a1c100451dddeb89ad240a1f1820d81e5`, `5d1e3d217ad37b5ac7231f575111567f5fff8b05`, `ee7ef02d54928109816c603905892960c506e74a`, puis **`2c99a8cb06a7ce38c47e0fcb2a73da79ec5494b8`** : format explicite `GM_DPS_UTILITY` et reconnaissance des membres MEC/SBAT ainsi que `calfilNN.DTM`. L'import conserve le fichier opaque localement mais ne le qualifie pas `RAW_BINARY` pour édition de cartographie, ni archive ZIP de cartographie. `MainViewModel` `9dd43377fe32e772544de6c212b3b5e2a8b7ff97` affiche le format et les limites, libellés EN `aad2c8d83853617a7d73bb161bd8fe7224f28121`, FR `15568d15eeb44393a22206702e6b1c83afad1dbe`. Régressions : `918e4ba8b33eb08816f7f250e6f594c108c25631`, `72187d56a079704c72c7696b93733067d739cb25` ; non exécutées.
- **Limites** : mécanismes MEC liés à maintenance/sécurité/antidémarrage, pas de déploiement d'action, aucune commande UDS de programmation ni neutralisation sécurité, aucune manipulation ECU, aucun Firebase, changement d'architecture, nouvelle branche, CI, merge ou release. Qualifier la provenance et les procédures avec la documentation adaptée avant d'envisager des opérations, sans inférer la compatibilité Camaro 2012 à partir des noms ZIP.
