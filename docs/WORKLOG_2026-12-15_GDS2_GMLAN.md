# Journal de reprise persistant — CamaroDiag (15 décembre 2026)

## État de départ constaté

- Application `Hellorheaven/CamaroDiag`, PR **#139** vers `main`, branche **`chore/unified-ci`**. Les deux seules branches observées côté application sont `main` et `chore/unified-ci`.
- Corpus `Hellorheaven/CamaroDiag-Knowledge` sur `main`, uniquement des preuves dans `pending/analysis` pour ce lot ; aucun manifest signé ou corpus de production modifié.
- Analyses GDS2 précédentes : historique des calibrations de 92 octets candidat, inventaires DTC / contrôle et regroupements CAN bruts ; les fichiers GDS2 binaires originaux ne sont pas accessibles dans cette session. Ne pas prétendre avoir rouvert leurs octets.

## Travaux effectivement enregistrés

| Dépôt | Commit | Changement |
| --- | --- | --- |
| CamaroDiag | `fa4e1eb0df877d2f793658b536ab5f999e6a44b9` | Inventaire CAN hors ligne : changement d'octets par longueur de charge utile 0–64, par bus/ID/format/sens. UI Android FR/EN, tests sources et note technique. |
| Knowledge | `c595acae5a43e5e7303cf1f38a579cd222663a80` | Trace l'implémentation et son statut dans les preuves GDS2 de capture CAN. |
| CamaroDiag | `904c1d65192f25b76e110639f5f75de196e5d6cd` | Détection hors ligne d'enveloppes 0x2C/0x6C et NRC 0x7F/0x2C en conservant le sens et le bus ; UI FR/EN et tests sources. Aucune commande ne part sur l'ECU. |
| Knowledge | `97e8f52af04d34976dfd811bbbe689b7068e812e` | Recherche comparative OpenDash/émulateur SH705x ; distinction stricte Denso Astra J et GM Camaro. |
| Knowledge | `c767dce59028476952f9df32594039a780ce83bd` | Matrice 2012 LFX à trois ECM : comparaison des différences pré-calibration, des six segments vérifiés et de 15 octets FlexFuel candidats. `README.md` lié. |

## Analyse et limites attestées

- OpenDash expose une expérimentation de définitions 0x2C et de flux AA 04 sur un **Denso Opel Astra J**, non sur un E39/E39A Camaro. L'émulateur SH705x n'exécute pas de firmware MPC5566. Les mécanismes de filtrage J2534 et trames non-ISO-TP sont une référence de méthode, pas une preuve de compatibilité ni une dépendance importée.
- Les nouveaux résumés CAN ne retiennent pas les octets des charges utiles : seulement longueurs, comptes, positions variables et chronologie agrégée. Aucune identification d'un signal, fréquence de polling ou route depuis ces mesures.
- Pairwise 2012 A/B : 57 558 octets différents avant calibration ; 266 dans les segments vérifiés. A/C : 63 876 avant ; 0 dans les segments vérifiés. B/C : 15 573 avant ; 266 dans les segments vérifiés. Les 15 octets candidats FlexFuel sont égaux dans les trois sources ; **fonction, adresse ECU et sécurité d'écriture non qualifiées**.
- Aucune récupération de firmware / API de téléchargement par GDS2 n'a été vérifiée. Aucune instruction de programmation, de remplacement de VIN ou de flash déduite.
- Les fichiers `pending/analysis` restent hors distribution signée ; pas d'élévation des hypothèses en tables validées.

## Contrôle et validation

Commits confirmés via GitHub après écriture. **Aucune compilation, exécution de tests, recette véhicule ou CI de release effectuée dans cette session**. Les classes de test ont été complétées mais doivent être exécutées avec la campagne de release existante. Aucune nouvelle dépendance, aucun code externe copié, aucune modification Firebase, aucune branche ou PR créée, aucun déploiement.

## Reprise suivante — points précis

1. Recevoir et traiter, si accessibles, les octets originaux des deux éditions GDS2 pour lever les ambiguïtés de descripteurs sans redémarrer les analyses déjà consignées. Ne pas inventer de contrat de transport à partir des nœuds de catalogue.
2. Examiner les captures CAN réelles par identité ECU connue, bus, sens, ID, DLC, variation, contexte et éventuelles définitions dynamiques ; distinguer les réponses ISO-TP et la diffusion spontanée. Aucune commande inconnue sur véhicule.
3. Vérifier le pipeline natif Windows/Linux/Android d'import des traces et l'usage des mêmes conventions de provenance ; privilégier des tests source à soumettre au gate de release.
4. Continuer les analyses des variantes de calibration / firmware identiques en OS mais distinctes hors VIN. Garder les formes BIN 3 145 728 et 3 145 568 sans les reconstruire.
5. Conserver l'état des correctifs v2.1.2 (#137 console, #138 kilométrage, FlexFuel expérimental) et les restrictions de recette physique déjà établies ; aucune intervention Firebase sans instruction explicite.

## Complément — format UDS des définitions dynamiques

- `231be5d41d7a0a0f2b20ca2731cc266292fcd4c1` : la lecture générique des traces identifie désormais 0x2C/0x6C/0x7F-2C comme `DynamicallyDefineDataIdentifier`, avec cas de régression de libellé. Identification d'un service standard dans un fichier importé, pas validation de support sur Camaro.
- `d4c93fd1b89c3453ff30fb9ea4e1feddcb85658a` : correction de longueur minimale des enveloppes 0x2C et 0x6C. Le cas UDS `2C 03` (effacement de définition sans DID) peut être long de deux octets et la réponse `6C` peut n'échoer que la sous-fonction. Le filtrage initial >=4 rejetait ces observations ; le nouveau filtrage >=2 n'interprète pas les paramètres. Tests de traces synthétiques ajoutés mais non exécutés.
- Knowledge `e8e355691a5eb2fad3c3e20a57aea25b06830fad` : preuve GDS2 actualisée (sans extraction OEM).
- Références de format, non d'applicabilité : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html#dynamicallydefinedataidentifier-0x2c ; https://udsoncan.readthedocs.io/en/latest/_modules/udsoncan/services/DynamicallyDefineDataIdentifier.html .
- Les restrictions précédentes ne changent pas : zéro commande ECU, zéro lien route supposé, aucune compilation ou campagne de tests exécutée.

- `664fed6252d44c15bda8d81e4f304b48ccc0d045` : correction des attentes de régression existantes, qui supposaient encore l'exclusion des enveloppes 0x2C/0x6C courtes après l'élargissement de l'inventaire. Ce sont des observations brutes, y compris si leur format complet est inconnu, sans validation fonctionnelle. Test écrit, non exécuté.

## Poursuite — GDS2, analyse des bits CAN et VIN local

| Dépôt | Commit | Preuve |
| --- | --- | --- |
| CamaroDiag | `d9262bf7d2cb99d19d5271419e57218fd7ff702c` | Windows (.NET) et Linux (C++20) : classification d'enveloppes GMLAN assemblées 0x2C, 0x6C et NRC 0x7F-2C ; même contrat de lecture hors ligne qu'Android, sans TX. Tests synthétiques ajoutés aux suites existantes. |
| CamaroDiag | `6faaae8f74ded2f676cb2f4dc509c325ad7607f2` | Comptage par bus/CAN ID/format/sens des préfixes bruts hors types PCI ISO-TP 0..3 ; pas d'inférence de service périodique ni d'identification ECU. Présentation Android FR/EN et test. |
| CamaroDiag | `d94e5d276ef50fe1f5ba46d2d6935a79c04c4339` | Masque de bits variables : OR des XOR octet par octet par rapport à la première trame valide de même longueur, sans stocker les valeurs brutes dans le résumé. Affichage limité en Android et tests. |
| Knowledge | `02ef139784aef63de2c4a31f812a3cfc369cf0c6` | Trace l'inventaire CAN et l'examen actualisé d'OpenDash / émulateur SH705x ; documente l'absence de compatibilité streaming GDS2 de notre J2534 virtuel actuel. |
| CamaroDiag | `c58547a6ab7e40540bf51da2907bd1da23f62a37` | Nouveau scanner local `CalibrationVinCandidateScanner` : candidats VIN ASCII 17 octets, translittération et contrôle ISO 3779, offsets de fichier non reconstruits, seuil 64, annulation et aucun mécanisme d'écriture. |
| CamaroDiag | `2909206bc6bbb79aee320098fb6b7dc009180ceb` | Interface Android : sur inspection locale, révélateur explicite des VIN candidats et de leurs offsets ; pas de transfert dans `KnowledgeAssetChatEvidence.Structure` ni dans la base partagée. |
| Knowledge | `4388b14aef0a8738985217007a0150f5c7f04b21` | Métadonnées de provenance et de non-validation, nouvelle fiche de méthodologie VIN sans VIN personnel. |
| CamaroDiag | `4b5a3e2440093eef227671902e6bc958eb98bf77` | Test de l'offset de fichier pour un dump court 3 145 568 octets, cas de confidentialité UI et suppression d'une assertion tautologique. |

### Vérifications de l'état réel et limites

- Analyse des dépôts publics `PabloSoage/opendash` et `PabloSoage/sh705x-emu` (licences GPL-3.0). Leurs méthodes montrent une distinction nécessaire entre filtres J2534 raw CAN et messages ISO-TP sur l'Opel Denso étudié, mais **aucune source n'établit un service équivalent sur Camaro E39/E39A**. Aucune ligne de code GPL importée.
- Relecture des issues #137 / #138 / #52 et des écrans `CamaroDiagApp.kt` actuels : la navigation console vers les paramètres d'adaptateur est **déjà câblée** et déjà protégée par un test ; aucun faux correctif apporté sur ce point. Les recettes matérielles et les défauts restants restent ouverts.
- Les VIN locaux sont des **candidats ASCII** vérifiés par chiffre de contrôle, pas une preuve d'identité du calculateur ni une adresse ECU pour modifier le VIN. N'affirmer aucun résultat d'analyse des BIN réels à partir de tests synthétiques.
- Les sources `VAT.bin` GDS2 d'origine n'ont pas été relues dans cette session ; les résultats précédents restent le seul fondement GDS2 local. Le corpus signé et les binaires sources sont inchangés.
- **Tests écrits mais non exécutés**, aucune compilation, aucun gate de release, aucune recette physique. Pas de nouvelle branche, pas de fusion, pas de publication APK, pas de modification Firebase ou clés.

### Suites prioritaires

1. Vérifier compilation et tests de ces lots au gate de release unique, notamment l'UI VIN locale et la parité des classifications 0x2C/0x6C sur trois plateformes.
2. Qualifier avec captures autorisées les trames brutes et identifier les vrais champs par ECU/révision ; conserver les hypothèses GDS2 hors du corpus runtime signé.
3. Étendre éventuellement la détection VIN aux encodages réellement constatés dans les BIN, après découverte de leurs octets ; ne pas programmer de changement VIN tant que checksum GM et zone mémoire ne sont pas établis.
4. Continuer les correctifs 2.1.2 (#137, #138, #52) avec états explicites et sans bloquer la lecture OBD standard sur un refus de capture passive.

## Poursuite — analyse directe des BIN 2012 à 2014 et interface comparative

*Cet addendum remplace la mention antérieure « aucun BIN réel analysé » pour cette session après l'accès aux sources du dépôt Knowledge. Les BIN n'ont jamais été modifiés.*

| Dépôt | Commit | Résultat et statut |
| --- | --- | --- |
| CamaroDiag | `7c191c5313cf37fbfad280ff6319e5a5b09a362d` | `CalibrationVinResidualComparer` : compare les fichiers locaux de taille égale, sépare les octets modifiés dans les fenêtres de VIN ASCII vérifiées présentes au même offset des écarts résiduels. Sources synthétiques de tests, non exécutées. |
| CamaroDiag | `cc2d4952b750ef2d58dab66aeb5aa67f6289f3c2` | Rejette les faux VIN formés par séries ASCII numériques (`333…`, `000…`) dont le chiffre ISO 3779 peut être correct accidentellement. Profil de recherche orienté GM/Camaro, contenant une lettre dans les trois caractères WMI et un mélange chiffre/lettre. |
| Knowledge | `07823339a310a02adc67d72302dbbc161397c427` | Relecture *effective des octets* des cinq BIN 2012 (trois ECM LFX, un TCM LFX, un ECM LSA) par le connecteur GitHub en base64, SHA et tailles vérifiés. Offsets VIN `2G1` et résidus anonymes enregistrés. La correspondance du VIN candidat ECM A/TCM a été confirmée. |
| CamaroDiag | `bb186fb0ea125e5eba6b2c16c94d1fb5896f5eec` | Bouton de comparaison entre deux BIN locaux dans la bibliothèque Android, sélecteur double SAF, opérations en I/O avec annulation, effacement des deux tableaux d'octets en `finally`, UI sans valeur VIN. Tests source écrits, non exécutés. |
| Knowledge | `9e4b5f7300a522fd820c8c95c0ee7b024188bf1e` | Relecture de deux BIN ECM LFX **2013** de même OS `12655008` : 9 353 octets différents, dont 28 dans les quatre fenêtres VIN candidates communes, **9 325 ailleurs**, chiffres de l'ancien rapport reproduits directement sur les sources. |
| Knowledge | `ef24c0a72cfa764c939e1359376489e8bd1ff623` | Relecture de trois BIN ECM LFX **2014** de même OS `12644447` : différences résiduelles hors VIN 71 057 / 69 899 / 10 139 (paires D/E, D/F, E/F). Pour E/F, 151 octets différents dans la région System confirment l'ancien audit des mêmes références de calibration et de leurs CVN distincts. |

### Matrice d'évidence requalifiée

- Les trois ECM LFX 2012 ont un candidat VIN `2G1` distinct dans chaque BIN ; leurs offsets physiques sont dans `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-vin-byte-overlap-residual-v1.json`. Le TCM partage exactement le VIN candidat de l'ECM A, mais comporte aussi cinq signatures alphanumériques `1F0` non promues comme VIN Camaro. Les sources sont identifiées uniquement par SHA et leurs VIN personnels restent absents des rapports publics.
- 2012 LFX (A/B, A/C, B/C) : octets modifiés au sein de fenêtres VIN communes alignées = **16, 16, 14** ; différences résiduelles = **57 808, 63 860, 15 825**. La comparaison A/B et A/C applique une transformation de coordonnées **+160** en mémoire aux dumps courts ; ce n'est pas une fonction de réécriture ou d'alignement automatique du comparateur Android.
- 2013 LFX : deux BIN de 3 145 728 octets, quatre offsets VIN identiques, deux valeurs VIN différentes, résidu 9 325 octets. 2014 LFX : sources 3 145 728 / 3 145 568 / 3 145 568 octets, trois VIN distincts, résidu jusqu'à 71 057 octets. Les observations contredisent toute déduplication « VIN seul » ou « OS seul ».
- Aucune identification d'adresse mémoire ECU, aucune édition ou flash VIN, aucun checksum GM de programmation, aucune preuve d'immobilizer/interchangeabilité, aucune classification sémantique définitive des octets hors VIN.
- **Tests unitaires, compilation Android/Windows/Linux et recette véhicule restent non exécutés** dans ce lot. Les tests ajoutés sont intégrés aux sources et attendent la validation groupée de la version 2.1.2. Aucun firmware n'a été changé ni aucun secret ou VIN divulgué, aucune nouvelle branche ou PR, aucune modification Firebase, aucune fusion.

### Suite recommandée

1. Reprise depuis ce journal et les trois rapports annuels 2012/2013/2014 déjà validés en provenance SHA et comparaison des octets : ne pas relancer les mêmes scans sans source nouvelle.
2. Pour l'analyse FlexFuel, lier offsets candidats aux vrais accès mémoire / instructions de l'ECM MPC5566 avec une corroboration indépendante ; ne pas assimiler répétition d'octets et sémantique d'un paramètre.
3. Vérifier la visibilité Android du comparateur local et la régression des fichiers trop nombreux/différents à la release, sans ajouter un deuxième bouton de tests ou dupliquer les contrôles.
4. Retenir la distinction GDS2/OpenDash entre références méthodologiques Opel Denso et capacités Camaro. Poursuivre la qualification des captures et des descripteurs sur ECU/OS exact.

## Poursuite — V8 2015 et comparaison LFX entre millésimes

- `df2f1fef6b2abe6acd95341691b27884dd7cbe64` dans Knowledge : deux BIN V8 du corpus Camaro 2015 sous le même OS `12658778`. Octets sources relus avec SHA et tailles vérifiés ; deux offsets VIN candidats `2G1` communs ; **8 299 différences brutes, dont 8 dans les fenêtres VIN, 8 291 ailleurs**. Réplication directe du rapport précédent, sans lecture ou stockage des VIN personnels dans les preuves.
- `e95a6daca5229c9054f42654dfe014a286501e74` dans CamaroDiag : le scanner a été renforcé après observation dans un BIN LFX 2015 d'un faux VIN à un offset précédant celui du vrai candidat `2G1`. Une fenêtre `02G` décalée passe accidentellement le contrôle ISO 3779 ; le scanner orienté GM/Camaro écarte désormais les candidats commençant par `0`. Test synthétique ajouté, **non exécuté**. Ce filtre n'est pas présenté comme une validation WMI universelle.
- `e290bb1cfbad79554285f756e153189a96bf140d` dans Knowledge : croisement des BIN LFX Camaro 2014 et 2015 sous OS `12654753`. Après alignement *analytique uniquement* du fichier court 2014 (+160 octets en coordonnées logiques), **tous les octets de [131072, 3145728) sont identiques** entre les deux fichiers. Avant cet offset, **66 078** octets diffèrent, dont **18** dans les deux fenêtres VIN communes, soit **66 060** hors VIN. Ces résultats ne prouvent pas qu'un des deux OS ou des calibrations représente une révision plus récente ou qu'un ECU puisse recevoir l'autre fichier.

### Décisions et état de validation

La comparaison résiduelle en application Android est volontairement limitée aux **fichiers locaux de même taille**. Les comparaisons entre captures courtes et longues restent des analyses de corpus à coordonnées explicites, **sans reconstruction ni réécriture automatique**. Les VIN complets restent uniquement dans les BIN originaux ; ni les journaux publics ni le Knowledge signé ne les reçoivent. La borne [131072, 3145728) est une constatation d'égalité binaire, **pas** la qualification d'une géométrie flash physique.

Aucun test unitaire/Android/Windows/Linux n'a été exécuté, aucun test matériel, aucune fusion, aucune publication ni changement Firebase. Prochain ordre logique : qualification des hypothèses des zones pré-calibration, identification indépendante des segments ECU et recette 2.1.2 groupée sur la version finale.

## Session complémentaire — transitions CAN et comparaison de deux historiques GDS2 (15/12/2026)

### Inventaire brut CAN : transitions entre échantillons valides
- App `82d633cbec0a7300987bb670c8d1183f5cd5a208` : ajout d'un compteur par position d'octet pour chaque différence entre **trames successives valides du même groupe bus, ID, largeur, direction et DLC**, indépendamment du masque XOR à la première trame. Les échantillons de longueurs différentes ou incorrects ne remplacent pas le précédent échantillon valide. Aucune charge utile enregistrée dans le résumé.
- App `55e1291a738f32544655d15a9b1d6620a3d64092` : assertions de régression synthétiques, DLC entrelacés et données malformées ; sources écrites, **non exécutées**.
- App `9f9b2f735be6f93afb110b3d2d71b2fab1acaaaf`, `a41fbda2b615a7184312c4e49238178862de8892`, `79ff16fa11b29a99e1148016698fbc57f79a090e` : affichage Android borné aux 12 premières positions et libellés EN/FR. Le compteur ne représente ni une fréquence de capteur, ni une cadence d'émission déduite.
- App `6b3f9544dfef6bbcbdd631cf73d495503542b8f2` et Knowledge `54a708e8e29a6c438fa8cbb439a28e8eac03cbd5` : méthode, limites de confidentialité et statut conservés dans les preuves GDS2 en attente.

### Deux buffers GDS2 d'historique de calibration : comparaison strictement hors ligne
- App `1f758f0c89a3586dff47c52b204ff9ff6503d736` : comparaison de deux buffers de 92 octets déjà interprétés selon **le même** format candidat et ordre des octets explicitement choisis ; différences par emplacement 1–10 sur référence CAL brute, CVN 32 bits, dernier octet, ainsi que l'en-tête brut.
- App `9abc7febba1232e0757c59312535bdb24437dcde` : scénarios synthétiques de régression ; **non exécutés**.
- App `c8c6c13e3561ff1b87e0e0d4cbfeca8fb86231c0`, `b31282fac29821f2249194ff68e311e623c9004c`, `2f2dbb4311f64af6a9f676fc5d8c4e7aa2bca0e0` : second buffer facultatif dans l'aperçu Android et résultat synthétique FR/EN. Aucune requête, téléchargement, correction automatique, écriture, déduction d'ordre chronologique ou preuve d'une calibration installée.
- Knowledge `b78d05dc887a6cc49ce35ea3e565a2f4c9867b1e` : preuve `offline_pair_comparison` enregistrée dans `pending/analysis/diagnostic/chevrolet/camaro/gds2-calibration-history-v1.json`.

### Statut de ce lot
- Fichiers modifiés : Kotlin `diagnostic/` et `app/`, assertions JUnit, ressources Android EN/FR, documentation, deux rapports Knowledge en attente. Aucun BIN source modifié.
- **11 commits applicatifs et 2 commits Knowledge** avant la mise à jour de ce journal ; tous confirmés par la réponse de GitHub.
- **Compilation et tests non exécutés**, y compris Android, Windows, Linux et recette physique. À intégrer à la campagne groupée de la version 2.1.2 ; ne pas annoncer un résultat de release.
- Pas de Firebase, pas de fusion, pas de publication, pas de commande ECU, pas de modification de corpus signé, pas de création de branche/PR, pas de code GPL/OpenDash copié.
- Suite : vérifier le contrat source et la parité éventuelle avec les aperçus hors ligne Windows/Linux, maintenir les anomalies #137 (console), #138 (odomètre) et #52 (FlexFuel) ouvertes tant que leur recette reste incomplète. Les nouveaux compteurs ne valident aucun signal GDS2/GM.

## Session complémentaire — parité Android / pont Windows / pont Linux pour deux historiques GDS2

| Dépôt | Commit | Résultat |
| --- | --- | --- |
| CamaroDiag | `b9bae19b497995054ff83ed91f2e0925be668a51` | `GdsCalibrationHistoryPreview.cs` : comparaison CAL/CVN/dernier octet/en-tête de deux buffers de 92 octets; seconde entrée facultative dans la CLI native Windows, JSON commun et autotest synthétique ajouté, non exécuté. |
| CamaroDiag | `1ff1fb5c8bf18c8a28532b9fd609de90397025d9` | `gds_calibration_history_preview.hpp` : même comparaison hors ligne et second paramètre facultatif dans la CLI native Linux. Aucune opération matérielle ni mode automatique. |
| CamaroDiag | `ce22a930b7deb27230fe0e36ad01183a062719ee` | Assertions de comparaison dans la suite native Linux existante (en-tête, CAL, CVN, octet final, format incompatibles et entrée incorrecte), sources non exécutées. |
| CamaroDiag | `f570211115239a54b2e796471434cc70b1a16b13` | L'onglet historique GDS2 du pont Windows accepte un second buffer facultatif et affiche la comparaison candidate sans conserver ni transmettre les octets. |
| Knowledge | `192f0b122013889ebf5344a27c01e1ac11248f1c` | Preuve de parité multi-hôtes et d'absence de qualification de programmation ajoutée à `pending/analysis/diagnostic/chevrolet/camaro/gds2-calibration-history-v1.json`. |

Le schéma JSON de résultat commun Windows/Linux est `camarodiag-gds-calibration-history-comparison-v1` avec positions de slots modifiées en base 1 et indicateurs explicites `layout_verified=false`, `vehicle_verified=false`, `permits_programming=false`. Android présente une synthèse analogue dans son interface. C'est une comparaison positionnelle, non une chronologie SPS, un contrôle CVN OEM ou une preuve de réécriture.

**Validation :** aucune compilation ni autotest natif, test JUnit, CI ou recette physique déclenché. Aucune modification Firebase, de firmware, de branche/PR, de code GPL importé, de publication ou du corpus signé. Reprendre à la campagne groupée 2.1.2 et conserver #137, #138, #52 ouverts.

### Relecture statique complémentaire — cohérence source avant recette
- `b537ebc1f6c92d66b8370ada0269194570fbf05b` : documentation des deux formes CLI (un ou deux buffers) et du schéma de comparaison dans `docs/GMLAN_RAW_VARIABILITY_RESEARCH.md`.
- `7ce1877c89f1c904470f693b87f4bd3c35995a4c` : correction d'une chaîne littérale JSON suréchappée dans l'assertion native Linux, trouvée en relisant les octets du fichier GitHub. Pas d'exécution de tests.
- Audit ciblé source `CamaroDiagApp.kt` / `MainViewModel.kt` : la console CAN sépare déjà explicitement disponibilité des lectures OBD classiques, profils de capture passive et profils d'émission ; son sélecteur conserve les quatre profils CAN classiques à l'écran. L'écran kilométrage déclenche déjà un audit en lecture seule sous admission explicite, et ne déclenche pas automatiquement de scan DID GM exploratoire. **Ces constats ne prouvent pas la résolution physique de #137 et #138.** Il n'y a pas de correctif spéculatif de routage, d'accès SW-CAN ou de contournement de refus ELM dans ce lot.
- **Reste à faire :** compilation et exécution groupées, tests de régression de la console et du kilométrage sur les adaptateurs concernés, qualification des buffers d'historique GDS2 par une capture attribuée à une identité ECU. Aucun résultat de recette ni firmware flashé à ce stade.

## Reprise v2.1.2 — corrections recette 2.1.1, IA et corpus, GDS2

### Recette 2.1.1 : navigation de récupération CAN et odomètre
- `6c9d603225a64b9288ab8c6c03797502c32c302b` et test source `4541e5737627b09889409fd745718630f93b02cb` : la console CAN conserve un raccourci direct vers l'adaptateur après un refus de surveillance passive ou un échec du profil automatique. La navigation est utilisable dès la fin des opérations en cours, même si une admission générique est encore occupée ; elle ne commande ni TX ni déconnexion.
- `640f937bef96a34da18f948aa6d175c11207e040` et test source `edbaf9d3ce97302dad8f04ecea69b5e8f757fca3` : l'odomètre conserve l'accès aux paramètres d'adaptateur lorsque la session de diagnostic est occupée, même si le canal OBD standard est présent. La lecture automatique existante reste conditionnelle à l'admission. **Aucune lecture de kilométrage total n'est inventée**.
- Les anomalies physiques #137 (refus ATMA, état de capture) et #138 (absence de mesure kilométrique attribuable sur le matériel testé) restent **ouvertes**. Ces corrections sont une récupération/navigation vérifiable en source, non la preuve qu'un ELM327 limité peut lire le BCM/IPC, ni une correction matérielle du refus ATMA. Le menu Pilotage reste ouvert en consultation avec ses restrictions de fonction.

### Corpus 2012 LFX E39 et intégration documentaire de l'IA
- `3a34245b52d6d5bf2aa3399c7d5b7b0a15d404d2`, `c4c55316bae44d0b6b8c2398f814d640da2cd65b` : nouvel inspecteur source Kotlin `Lfx2012SegmentEvidence` et fixtures unitaires synthétiques. Le comparateur n'accepte que deux BIN de même taille (3 145 728 ou 3 145 568), possédant les marqueurs connus du jeu de calibrations LFX 2012 OS 12648907. Il compte les différences par segment System/Fuel/Speedo/EngineDiag/Engine/OS et hors segments, en coordonnées physiques de fichier. Il ne remplit pas les 160 octets manquants et ne qualifie pas les écritures ECU.
- `c4aa6c1ea0d2f04f4f8f7b115108e82838988d2d` et `c08f29fd8a306e3cd17d1dd37739067ce5a50432` : intégration directe à la comparaison privée de deux BIN dans la bibliothèque Android, avec indicateurs FR/EN et vérification source de l'effacement des tableaux d'octets en `finally`.
- `ba2bdd65be67b516e961964a71ac9c579b29d50a` : la comparaison des segments ne peut jamais être invoquée comme un critère d'autorisation de déduplication ; seules les empreintes des fichiers bruts entiers avec provenance permettent d'envisager la déduplication des copies.
- `701a36cdbf30e6b19ae356e360737d380b10f8b4`, `618600e7ec10894a1057ecb7884643df3a7f79c0`, `2d461a52f7a4dc3e4374cc6c79d3c3d68885182e`, `4f431773e1c480e187e0f58ea35ce23eaa2271b3` : le résultat de comparaison de segments, **strictement agrégé, borné et sans VIN**, peut être partagé explicitement avec le chat documentaire de CamaroDiag. Le modèle génératif facultatif reste **désactivé sur toute pièce jointe** ; le chat fournit une synthèse locale déterministe sans inventer des fonctions de cartographie ni d'ordre chronologique. Les protections FlexFuel #52 restent intactes.
- Analyse directe des trois blobs 2012 du dépôt Knowledge, octets base64 décodés pour les huit caractères du marqueur OS, en complément des cinq autres marqueurs : `12648907` est à l'offset logique `0xCB010` et non à `0x80010`. En position physique, `0xCB010` pour le BIN long et `0xCAF70` pour les BIN courts. Correction du code et des fixtures `17cf70c7920bdbb5d26daa9ae6495e7773bfeaf8`, `4647d921a100ee44b89ac2c8694fc9afd210e25b`. Des erreurs de détection auraient autrement rejeté tous les BIN observés ; le chemin d'octets a été vérifié sur les **trois** blobs. Aucune valeur VIN n'a été transmise au journal.
- Knowledge `3e227a8ae31907e629b355116dfc174849cfaf05`, `8c20bc298ec4a5ecd5de3d4209bfaf101291df1b` : rapport de méthodologie et preuve directe `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-local-segment-corpus-integration-v1.json`.

### GDS2 : prudence face à la réorganisation des historiques
- `10496f99d8112eefcd3267494a22120fb41e75be`, `ceaeb9f7a499c265e22f4b2b42403d4366db3c72`, `13834ff3cd6d290f692b1683307ab2abdf64657b`, `0e2c9f45d745f30fc4ad2acb4ab0c85fabdadcb4` : Android compare les multisets de dix enregistrements bruts de 9 octets, en plus de la comparaison positionnelle, pour différencier une simple réorganisation candidate des contenus modifiés. Ce statut ne certifie pas une nouvelle programmation ECU.
- `a74a40c656aad6342598a642ce683fce6a7139bd`, `907fccdfd725a27f712a2f80791e22417df59d4c`, `d35bfd6583d78b1318ecab27cb8bc5898c5063be`, `4980293f2db06d0865383243de482a070e919cc3`, `70a5c16af86c13e4fb4ffa9ad52b49cece396a5c` : régressions synthétiques Android, parité JSON native Windows/Linux et fixtures natives **écrites, non exécutées**.
- Knowledge `a55b64bc03cdd35af6d6c1082e4611caa90c5400` : ajout de l'étude de réorganisation dans les preuves GDS2 `pending/analysis`.

### État et prochaines étapes vérifiables
- **Aucune compilation, aucun test fonctionnel, aucune CI, aucune recette véhicule exécutés** dans cette session. Les sources de tests sont ajoutées mais restent à lancer par le bouton de campagne groupée à la release, conformément à la décision propriétaire.
- **Aucune release, fusion, modification Firebase, publication signée du corpus, VIN public, commande ECU ou écriture de firmware**. Branche de travail unique `chore/unified-ci`, PR #139 vers `main` ; Knowledge `main` uniquement pour `pending/analysis`.
- Reprendre sur les preuves de #137 et #138 pendant la recette physique : l'ELM v1.5 n'est pas assimilé à une interface compatible SW-CAN ni à GDS2. Pour FlexFuel, l'identité des sept champs candidats et leurs formats d'écriture restent à confirmer par références indépendantes du code PowerPC/GM ; aucune programmation n'est permise. Ne pas répéter les comparaisons de corpus déjà consignées sans source nouvelle.

### Poursuite FlexFuel #52 — deuxième jeu de calibration 2012 reconnu hors ligne
- `22abdb8ea0ca17860e5bd20e76ddb3a719aa6a68` : `E39FlexFuelBinaryEvidence.layoutMatches` reconnaît désormais **les deux paires cohérentes de marqueurs EngineDiag + Engine observées** sous OS 12648907, et non uniquement `12655337/12650588` : `12649180/12650587` est également admis pour l'analyse de fichiers BIN locaux. Le code rejette les couples mélangés/endommagés. Les images courtes restent lues à leurs offsets de fichier réels ; aucun préfixe n'est reconstruit.
- `0f53205f102337e511bb57d7d8409b699ab3f54d` : fixtures de régression synthétiques couvrant la paire A/C, les formats longs/courts, le rejet des marqueurs incohérents et la non-autorisation de programmation. **Sources de tests écrites, non exécutées.**
- Knowledge `96b1e8ca3c3be21ed786946b1a008321b167bb29` : l'étude `lfx-2012-local-segment-corpus-integration-v1.json` conserve cette qualification de présentation hors ligne. Les 15 octets candidats FlexFuel sont égaux entre les trois BIN précédemment comparés ; leur interprétation fonctionnelle, la possibilité de les modifier dans un ECU physique, le contrôle du checksum OEM, la récupération après coupure et la procédure de flash **ne sont pas établis**. Aucun moteur/ECU programmé.

## Session 15/12/2026 — contrôle supplémentaire des identités FlexFuel 2012

- Application commit `595c12a22593dfeb4042ef3dccc684fa17828bdd` : le lecteur expérimental `E39FlexFuelBinaryEvidence` exige maintenant, **en plus** de l'une des deux paires EngineDiag/Engine observées, la signature ASCII OS `12648907` à l'offset logique `0xCB010`. Un BIN court de 160 octets garde son offset de fichier réel `0xCAF70`. Cela écarte les dispositions de calibration ressemblantes sans signature OS du jeu 2012 ; la signature ne certifie ni l'identité ECU physique ni la sémantique FlexFuel.
- Application commit `e7544cd664a867dcee51e5d0addb97878988f55b` : fixture 2012 enrichie du marqueur OS observé ; régressions **écrites, non exécutées** pour rejet de fausses associations sur les deux variantes et sur les deux tailles de BIN. Les chemins de comparaison, de lecture et de somme additive ont la même barrière ; toute autorisation d'écriture reste `false`.
- Preuve préexistante utilisée : offsets `0xCB010/0xCAF70` relus sur les trois BIN du corpus Knowledge et consignés ci-dessus. Aucun BIN relu ou modifié dans ce complément, aucune cartographie ni VIN publié. Aucune commande, service GDS2 ni récupération firmware déduits.
- Pas de compilation, test ou CI par commit, pas de test véhicule, pas de changement Firebase, dépendance, branche, PR, corpus signé ou release. Restent #137 (refus capture ELM), #138 (kilométrage réel non observé), #52 (qualification write/checksum) et le gate de recette 2.1.2.

## Session complémentaire — GDS2 comparaison contextualisée, corpus en attente (15/12/2026)

- En parallèle de #137/#138, relecture du chemin réel de capture passive dans `BluetoothObdManager.captureCanMonitor` : la commande `ATMA` ou `STM` et la vérification `ATDPN` existent déjà, avec blocage de session, restauration contrôlée et traitement distinct d'un refus explicite. Aucun changement de routage spéculatif et **aucune résolution matérielle** prétendue sur l'ELM327 v1.5. Le kilométrage reste non confirmé sur BCM/IPC.
- `cad2ba8087b550a73f8dddb8e4cfbd7b2c1b993e` : dans `GmlanTraceReview`, recherche **strictement locale** d'un unique autre historique candidat `0x5A 0x29 + 92 octets` sur **le même bus, identifiant CAN et format 11/29 bits** dans une capture déjà importée. Deux candidats alternatifs entraînent un refus ; aucune paire diagnostic ni ordre chronologique n'est inféré.
- `544f742d2c4681f06aa19b2be61e3ffa32db0e80` : refus supplémentaire lorsque le bus ou la largeur CAN de l'observation sélectionnée manque ; deux valeurs inconnues identiques ne justifient pas un appariement.
- `eedfa3cae27ad1af9da6d1ffd9a36514b88f1147`, `ee4c4ce2a00a3e05ca86fd6977cceae90cde6833` : le panneau Android GDS2 expose le **préremplissage facultatif** du second buffer, uniquement sur action explicite et sous identité de point de capture ; le format et l'ordre des octets restent manuels. Il ne lance aucune lecture, analyse automatique, transmission ou programmation. `8ce96166b8fdca5f8d1b85cddb03145834cec036` élimine les résultats devenus obsolètes lors du changement de second buffer.
- `e39e7d878540dbec3cef289b6da11ef66cd7c48a`, `1f02c7e0e73067a47eeabd4f6348fa84c1b18a27` : textes anglais/français. Tests de contrat et de parité logique écrits, **non exécutés** : `d19ba1bc929abc35e6b80d8b687f807f8953e2e6`, `07eec9022353e43d7e1c79bdb50da2a227630f2d`, `6dbdc21703853165e458a9480c6a7bdd08ebe5f7` et `7989b1d8955e534f40f3cc9a0fbb553742fbf72f`.
- Dépôt `Hellorheaven/CamaroDiag-Knowledge`, **uniquement** `pending/analysis` : commit `87d6ef02a4acf0bd504c53e86ddc42a814477f5b` pour la barrière OS/segments 2012 FlexFuel et `800926442add602a6a84ddc8d35ea996fb7ca25f` pour la méthode de comparaison contextuelle GDS2. Aucune réédition de BIN ni modification de `knowledge.enc`, `manifest.json`, `manifest.sig` ou promotion en corpus signé.
- Toutes les observations demeurent provisoires, sans attribution ECU garantie, accès aux API OEM de firmware, autonomie GDS2 ou activation FlexFuel. Le chat documentaire IA déjà présent reste local et fondé sur les agrégats, jamais alimenté par les BIN/VIN ou buffers GDS2 bruts.
- Aucune compilation, CI, tests JUnit/natifs, campagne fonctionnelle ni recette véhicule exécutés. Prochain gate : campagne **unique** 2.1.2 par le mécanisme de release existant ; #137, #138 et #52 restent ouverts.

## Précision sur les signatures FlexFuel 2012 — même session

- `5166e33a98f5aae1234136a5da48453f4a2789a3` remplace le contrôle partiel (OS + paire EngineDiag/Engine) par **six marques de segments conjointes**, exactement celles observées dans les trois BIN 2012 du corpus : System `12639121` à `0x20010`, Fuel `12649183` à `0x24010`, OS `12648907` à `0xCB010` et triples cohérents A (`12639126` Speedo, `12649180` EngineDiag, `12650587` Engine) / B (`12645286`, `12655337`, `12650588`) à `0x27810/0x28010/0x38010`. Pour la source courte, décalage physique `-160`. Le jeu d'octets candidats peut rester inconnu ailleurs : il ne s'agit pas d'une qualification FlexFuel et aucun fichier n'est modifié.
- `2427366347cac5660a3c11ad5378cecfc1d2ddac` : fixtures A/B complètes et refus de marqueurs partiels, absents ou mélangés, sur BIN longs/courts, sans exécuter les tests. Cela n'exclut **pas** qu'une autre disposition GM officielle existe ; simplement, elle n'est pas reconnue par ce détecteur expérimental.
- Knowledge `pending/analysis/firmware/chevrolet/camaro/2012/lfx-2012-local-segment-corpus-integration-v1.json` actualisé par `92fbfe5a0966c0c1e8341bddf007b7de22d7d500`. Knowledge GDS2 précisé pour refuser bus/largeur CAN inconnus par `9f3f73d22e8f0d7a546beafda5170f6626c3a86c`. Corpus signé inchangé, pas de tests/compilation/lecture ECU.

## Inventaire de l'arborescence des BIN dans Knowledge — audit méta-données

- Snapshot de l'arbre Git `Hellorheaven/CamaroDiag-Knowledge/main` à `92fbfe5a0966c0c1e8341bddf007b7de22d7d500` ; seules les métadonnées des objets `pending/firmware/chevrolet/camaro/**/*.bin` ont été interrogées, sans récupérer les octets ni les VIN.
- **161 BIN Camaro**, **12 années de répertoires** (1997–2015, années non continues), **161 identifiants de blob Git distincts**, **0 doublon d'objet Git exact**, **22 groupes année/carburant/motorisation/module/identifiant principal réunissant plusieurs blobs distincts**. Le sous-groupe LFX 2012 OS `12648907` reste composé de trois sources distinctes : une de 3 145 728 octets, deux de 3 145 568 octets. Les quatre autres BIN présents dans l'arbre global ne sont pas inclus dans le périmètre Camaro.
- Résultat durable : Knowledge commit `4874270073a5830df359d6c2ed82880046bac185`, rapport `pending/analysis/firmware/chevrolet/camaro/corpus-git-tree-metadata-audit-2026-12-15-v1.json`. Les fichiers portant un même identifiant principal ne sont pas des doublons démontrés ; distinction VIN, calibration et région pré-calibration nécessite les analyses profondes déjà enregistrées. Aucun retrait/déplacement de BIN, aucune promotion signée, aucun calcul de checksum constructeur et aucun test d'écriture.


### Complément — graphe VAT, catalogue et corrections 2.1.1

- `f0403ef4` : intégration des agrégats du graphe dans le panneau VAT Android et le chat documentaire local (FR/EN), contrôle des compteurs détachés et séparation entre association documentaire et capacité opérationnelle. Verrouillage des autres analyses binaires pendant la revue VAT, annulation prévue. Tests synthétiques écrits, non exécutés.
- `a2eaf2f3` : conservation du refus physique de surveillance CAN lors de l'effacement du journal (#137) ; projection du résumé/écart kilométrique enregistré selon le VIN sélectionné tout en préservant la preuve brute (#138) ; message de licence non vide dans le Pilotage (#60). Contrats de régression ajoutés, non exécutés. Ne pas considérer les tickets clos sans recette physique.
- Knowledge `04d06cfdf6d782c18b33f123336ce185068897df` : lecture directe du catalogue de fonctions des cinq VATBIN. En-tête 72/76/80, records de 12 octets, identifiants uniques et pointeurs de chaînes résolus ; GM Global 306 records, GM China 305, VinFast 299. Les deux révisions de chaque famille GM ont les mêmes tuples. Les identifiants ne sont pas des services CAN ou DID ; les DLL et leur exécution ne sont pas établies.
- Références de répertoire Camaro 2012 confirmées dans les quatre archives GM selon leur marché. VinFast contient les chaînes Global/China sans entrée de répertoire correspondante. Ne pas déduire une applicabilité depuis une chaîne seule.
- Prochaine recherche : rattacher les listes de données et leurs définitions aux sélections véhicule/module, comparer les encodages de lecture documentés à des traces corroborées, poursuivre l'identification E39/E39A et FlexFuel sans extrapoler des règles FPCM/T43. Le catalogue des fonctions n'est pas encore intégré au lecteur Kotlin ; le graphe n'est pas encore porté aux ponts natifs Windows/Linux. Le corpus signé reste intact.
- Aucune compilation, aucun test de release, aucune commande véhicule, aucun flash, aucune modification Firebase, aucune fusion, aucune publication. Les ZIP originaux restent sources locales du projet.
