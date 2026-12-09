# SAE J1979 — clôture fonctionnelle après PR #117

Base immuable : `0916c922aa193a7f848eb0fa06de4b37946c749f`. Campagne Debug complète réussie sur son parent PR `d34aafeec247ac7d88919bddc8d6014c8f40c95c` ([48322692278](https://github.com/Hellorheaven/CamaroDiag/actions/runs/48322692278)), revue [48334384042](https://github.com/Hellorheaven/CamaroDiag/actions/runs/48334384042). Ne pas relancer ces campagnes pour ce document. Release [48336289991](https://github.com/Hellorheaven/CamaroDiag/actions/runs/48336289991) distincte.

## État vérifié dans les sources
- Mode 05 historique : les trois moteurs `ElmJ1979LegacyRead.kt`, `ObdJ1979LegacyScan.cs`, `j1979_legacy_scan.cpp` vérifient les réponses 45/TID/masque capteur, longueurs 4 ou 6 selon TID. Ce mode n'est donc pas absent. Vérifier exhaustivité des définitions et unités historiques et chemins de bout en bout ; ne pas réimplémenter le parseur.
- Mode 08 : `ObdJ1979Mode08Definition.cs` distingue disponibilité et qualification ; TID 01 qualifié au niveau définition, autres TID provisoires ; TID 02/03 restent non exécutables conformément à la décision du 08/12. Pas de recette physique déduite.
- Mode 01 : `ObdJ1979DocumentedCatalogue.cs` offre un catalogue déclaratif avec édition et empreintes ; présence du moteur ne prouve pas exhaustivité des données.

## Critères restants à prouver (ne pas confondre absence de preuve et absence de code)
- [ ] Inventaire exhaustif par édition applicable des services 01–0A, sélecteurs, longueurs, unités, valeurs réservées et références SAE/GM ; juillet 2026 exclu. Établir la différence exacte entre catalogue documenté et référence, y compris 9–12 cylindres.
- [ ] Matrice fonction × transport × plateforme (Android, Windows, Linux, CamaroDiag Connecteur) : identifier les chemins réellement raccordés, distinguer non applicable et non implémenté ; CAN 11/29, ISO 9141-2, ISO 14230 et J1850 selon profils et matériel.
- [ ] Vérifier Mode 05 historique, Mode 06 UASID/MID/TID et variantes non-CAN, Mode 09 InfoTypes, Mode 02 et PID complexes ; corriger uniquement les écarts documentés.
- [ ] Vérifier séparation inventaire/exécution des Modes 04/08, consentements, corrélation ECU, refus et annulation ; préserver l'exclusion TID 02/03 de l'exécution.
- [ ] Recette logicielle positive/négative des écarts corrigés puis un checkpoint groupé ; tests matériels séparés, sans prétendre à une certification universelle.
- [ ] Vérifier reliquats Android #120/#121 selon priorité propriétaire ; conserver C1/C2/C4/C6/C8 et #110 ouverts selon leurs critères.

## Suite
GMLAN prioritaire avant finalisation J2534, selon #113 ; réutiliser les transports existants. Une PR active, deux branches maximum. Appellation utilisateur : CamaroDiag Connecteur. Ne pas déclarer J1979 complet sans preuve ; aucune publication ou fusion suivante implicite.
