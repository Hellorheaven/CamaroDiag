# FlexFuel — qualification des paramètres BIN / HP Tuners

## Périmètre qualifié

Les sept correspondances ci-dessous sont **qualifiées au niveau calibration BIN / HP Tuners** à partir des modifications individuelles contrôlées effectuées dans HP Tuners sur une Camaro 2012 3.6 LFX, puis des comparaisons entre le BIN original et les BIN modifiés. Référence de travail : OSID `12648907`.

| Paramètre HP Tuners | Offset BIN | Comparaisons originales/modifiées conservées |
|---:|---:|---|
| `201` | `0x48328` | `00 → 01` |
| `20220` | `0x48329` | `00 → 01` |
| `330` | `0x29B3E` | `00 → 01` |
| `3145` | `0x4831E` | 90 Hz = `0x02D0`, 100 Hz = `0x0320`, 110 Hz = `0x0370` (raw/8) |
| `3146` | `0x4831C` | 2 % = `0x051E`, 5 % = `0x0CCD` |
| `3147` | `0x48310` | 0,20 L = `000CCCCD`, 1 L = `00400000` |
| `3148` | `0x48314` | 0,65 L = `0029999A`, 2 L = `00800000` |

## Résultats binaires historiques conservés

- `201`, `20220`, `330` : changements `00 → 01` aux offsets respectifs. Les comparaisons rapportées entre BIN Camaro 0941/2525/9780 et Impala 5587 (valeurs `0/0/0`) d'une part, Impala 5993 FlexFuel (valeurs `1/1/1`) d'autre part, sont cohérentes avec les champs HP Tuners.
- `3145` : valeurs étudiées 90, 100 et 110 Hz ; valeurs brutes documentées `0x02D0`, `0x0320`, `0x0370` (échelle raw/8).
- `3146` : valeurs étudiées 2 % et 5 % ; valeurs brutes documentées `0x051E` et `0x0CCD`.
- `3147` : valeurs étudiées 0,20 L et 1 L ; valeurs brutes documentées `000CCCCD` et `00400000`.
- `3148` : valeurs étudiées 0,65 L et 2 L ; valeurs brutes documentées `0029999A` et `00800000`.
- Une comparaison associée à `3147` a également observé une variation de `3146` de `051E` à `051F` ; cette observation croisée est conservée.
- L'historique de travail mentionne dix BIN expérimentaux E39, OS `12648907`, VIN se terminant par `9780`.

## Observation croisée

Lors d'une comparaison visant le paramètre `3147`, le paramètre `3146` a également varié de `0x051E` à `0x051F`. Cette variation est conservée comme observation couplée, sans modifier la correspondance individuelle déjà établie pour chacun des champs.

## Export des preuves

Le CSV VAT inclut maintenant une section distincte `bin_calibration_parameter` pour les sept paramètres qualifiés et leurs comparaisons originales/modifiées. Cette section est explicitement historique et rattachée au BIN de référence OSID `12648907`. Elle ne relie pas les offsets aux observations DID/VAT du rapport courant et ne modifie pas les indicateurs de sémantique VAT ou d'autorisation d'écriture.

## Signification de « qualifié »

La qualification signifie que les champs HP Tuners et leurs offsets dans les fichiers BIN ont été identifiés par modifications individuelles et comparaison binaire. CamaroDiag les enregistre donc comme paramètres de calibration qualifiés, et non comme simples candidats.

Cette qualification **ne transforme pas** un offset de fichier en adresse mémoire ECU, DID, identifiant GMLAN, service UDS, méthode de programmation ou autorisation d'écriture. Les identifiants GDS2/VAT `0x20A3`, `0x4D04` et `0x0052` restent un jeu d'observations distinct. Aucune correspondance entre ces identifiants et les sept paramètres n'est présumée.

## Raccordement logiciel

- Le catalogue de calibration expose les sept paramètres et leurs offsets à l'interface FlexFuel.
- Le catalogue exécutable de transactions OBD reste séparé. Il ne contient pas de définition de production tant qu'un profil OEM exact (identité ECU/OS, service, identifiant de lecture/écriture, sauvegarde, relecture et restauration) n'est pas établi.
- La voie de calibration ciblée et la programmation du firmware complet restent deux modes distincts.
- Aucun ordre d'écriture ECU n'est envoyé par ce catalogue.

## Sources et provenance

Ce document consigne les résultats de comparaison BIN / HP Tuners rapportés lors du travail CamaroDiag des 13–16 décembre 2026 et confirmés dans la continuité du chantier le 27 décembre 2026. Les valeurs sont conservées comme données historiques du projet ; les BIN expérimentaux originaux ne sont pas inclus dans ce commit.


## Lecture mémoire ECU : correspondance d'adresse non qualifiée

Les sept offsets HP Tuners ci-dessus restent des **offsets de fichiers BIN**. Ils ne sont pas utilisés comme adresses d'une requête ECU service 0x23. L'ancien parcours expérimental qui construisait directement les requêtes 0x23 avec ces valeurs a été retiré : une réponse qui échoïte une adresse ne démontre pas à elle seule que l'adresse correspond au champ de calibration dans la mémoire physique du calculateur.

Le parcours physique FlexFuel conserve les lectures documentaires VAT 0x20A3 et 0x4D04, ainsi que l'observation d'identité de démarrage 0x1AC0 lorsqu'elle est prise en charge. Le PID SAE Mode 01 0x52 reste un autre parcours distinct. Aucun de ces éléments n'est fusionné avec les offsets BIN.

Pour réintroduire une lecture mémoire ciblée, il faudra une correspondance d'adresses runtime établie indépendamment pour l'identité ECU/OS exacte, et non la réutilisation directe d'un offset BIN. Le CSV et l'interface indiquent explicitement que cette lecture n'a pas été tentée faute de cette correspondance.
