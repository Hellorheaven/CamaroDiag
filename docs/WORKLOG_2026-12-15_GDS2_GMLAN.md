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
