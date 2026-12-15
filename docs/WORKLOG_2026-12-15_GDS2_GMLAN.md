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
