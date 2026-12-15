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
