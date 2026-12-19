# Journal de développement CamaroDiag — 19 décembre 2026

**Statut : entrée approuvée le 19/12/2026 par le propriétaire.**
**Version : 2.1.2 en développement — PR #139, branche `chore/unified-ci`.**

> Journal CamaroDiag du 19 décembre 2026 : j'approuve cette entrée pour intégration au journal officiel.

L'approbation documentaire concerne les travaux de reprise et de refactorisation présentés au propriétaire. Elle ne vaut ni validation matérielle ou fonctionnelle globale, ni autorisation de fusion ou de release. Cette entrée synthétise le périmètre vérifié dans la session ; les autres travaux du 19 décembre restent documentés dans leurs journaux spécialisés.

## Résultats vérifiés

| Chantier | État |
|---|---|
| Console CAN / OBD | Découpage logiciel validé sur la campagne 50524168841, sans recette véhicule |
| Calibration — état, archives, identification et jobs | Validation Android réussie sur 6786e76 (campagne 50526965614) |
| Calibration — intégration physique et DoIP | 12 actions déplacées, vérification statique des corps et du câblage réussie ; gate 50527532845 en cours |
| Odomètre | Régression de navigation corrigée ; garde de transport conservée, aucun kilométrage physique validé |
| IA / FlexFuel | Correction de désambiguïsation et des tests de câblage ; aucune nouvelle écriture FlexFuel qualifiée |
| Autres menus | Non démarrés dans cette reprise |

## Développements

- `CanConsoleViewModel.kt` possède l'état, les réservations de capture/requête et de nettoyage, les archives et le journal ; le transport commun demeure coordonné par le parent.
- `CalibrationViewModel.kt` possède désormais ses états, générations d'import, archives privées, historique carburant, réservations d'identité/GMLAN/FlexFuel/mémoire, analyse de traces, traitements locaux et opérations physiques propres au menu.
- Les opérations UDS/DoIP partagent le même registre d'admission et journal de transport. Les gardes de licence, changement de compte, connexion et identité, la double acquisition de sauvegarde et le consentement restent en place. Aucun envoi ECU ou test physique n'a été exécuté pendant cette session.
- Taille de `MainViewModel.kt` : 9 776 lignes au point de reprise, 6 585 après extraction ; `CanConsoleViewModel.kt` : 1 539 lignes ; `CalibrationViewModel.kt` : 3 310 lignes. Les interfaces publiques nécessaires aux écrans sont conservées.

## Preuves et décisions

- [Validation CAN 50524168841](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50524168841) : succès.
- [Calibration 50525304261](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50525304261) : 1 282 tests, 12 échecs de câblage, 1 ignoré.
- [Calibration 50526193569](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50526193569) : 1 282 tests, 1 échec de comptage VIN, 1 ignoré.
- [Calibration 50526965614](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50526965614) : succès sur le propriétaire des opérations.
- [Dernière extraction e551f41](https://github.com/Hellorheaven/CamaroDiag/commit/e551f418f8d781e99255c176ab45c47084e60d13) : fichiers publiés et arbre Git vérifié.
- [Gate 50527532845](https://github.com/Hellorheaven/CamaroDiag/actions/runs/50527532845) : en cours à l'approbation. Ne pas déclarer la dernière version testée avant le résultat exact.
- Journal technique détaillé : [WORKLOG_2026-12-19_CI_VALIDATION_CORRECTIONS.md](WORKLOG_2026-12-19_CI_VALIDATION_CORRECTIONS.md).

## Suite

Terminer le gate Calibration, corriger les éventuels échecs et retirer le déclencheur temporaire, puis poursuivre le découpage des autres menus dans l'ordre demandé. Conserver le journal persistant, les deux branches existantes, l'interdiction de Python et de déploiement Firebase non demandé. Aucune fusion ou publication de release autorisée par la seule approbation de cette entrée.
