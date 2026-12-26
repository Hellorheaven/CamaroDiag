# Repérage de VIN candidats dans un BIN local — 15 décembre 2026

L'objectif est de reconnaître les octets réellement présents dans un fichier de firmware/calibration local **sans** demander le VIN depuis le réseau ni extrapoler la zone mémoire d'un ECU. C'est une première brique de lecture pour le corpus 2012 et les autres millésimes Camaro ; il ne s'agit pas encore d'une édition de VIN.

## Fonction

- `CalibrationVinCandidateScanner` (module `diagnostic`, Kotlin) examine les 17 octets ASCII **majuscules contigus** et valide la translittération ISO 3779, l'exclusion I/O/Q et le chiffre de contrôle en position 9 (0–9 ou X).
- Les résultats portent l'offset du **fichier fourni**, le VIN candidat et les indicateurs `installedEcuVerified=false` / `writeOffsetVerified=false`. La limite est de 64 candidats, avec signalement de troncature. Annulation par garde pendant l'analyse, fichier limité à 16 Mio.
- Les fichiers de 3 145 568 octets ne sont **jamais** reconstitués : leur offset physique reste distinct de l'offset logique d'un fichier 3 145 728 octets. Une correspondance de VIN ne suffit pas à affirmer une même version ou un même jeu de calibration.
- Aucune réécriture, calcul de checksum constructeur, proposition de patch, adaptation immo, publication Knowledge, ou accès CAN/J2534. Les valeurs personnelles ne doivent pas être envoyées dans les journaux publics.
- La méthode ne couvre pas les VIN compressés, chiffrés, répartis ou encodés autrement qu'en ASCII direct ; elle peut omettre des VIN légitimes sans chiffre de contrôle ISO exploitable. Une coïncidence syntaxique n'identifie pas l'ECU installé.

Cas de régression préparés : deux copies d'un VIN synthétique à offsets distincts, chiffre X, invalidation I/O/Q et minuscules, absence de candidat sur zone binaire, annulation et immutabilité du tableau d'entrée. **Tests non exécutés**, destinés au gate de release.

## Présentation Android (inspection locale)

Le panneau « Bibliothèque et analyse ECU » exécute la détection sur le même fichier local sélectionné pour l'inspection statistique, sous la même annulation, puis efface le tableau binaire initial. Il affiche seulement le nombre de correspondances ; le VIN et l'offset de **fichier** restent masqués avant clic explicite. L'interface limite l'affichage à 20 correspondances et le scanner à 64. Ces valeurs ne sont pas incluses dans `KnowledgeAssetChatEvidence.Structure`, dans le corpus public ou dans les journaux. L'interface ne propose ni modification de VIN ni programmation.

## Faux positifs des séries numériques dans les vrais dumps LFX (15/12/2026)

La relecture directe des trois BIN ECM LFX 2012 (trois SHA Git vérifiés) a mis en évidence de longues séries ASCII numériques telles que `333…` : certaines satisfont par accident le chiffre de contrôle ISO 3779 et saturent les listes de candidats. Le scanner **orienté GM/Camaro** exige maintenant un mélange de lettres majuscules et de chiffres et au moins une lettre dans les trois caractères WMI, sans affirmer un WMI ou pays constructeur particulier. Cette heuristique peut manquer certains VIN purement numériques d'autres fabricants ; elle est préférable pour cet usage GM à l'acceptation de remplissages numériques. Cas de régression `000…` et `333…` ajoutés. Les VIN réels n'apparaissent pas dans ces tests ni cette documentation.

## Fenêtre chevauchante `02G` observée (15/12/2026)

Dans le BIN 2015 LFX `ff689102160f...`, la recherche brute trouvait deux fenêtres commençant par `02G`, chacune décalée d'un octet par rapport à un VIN candidat `2G1` et avec un chiffre de contrôle apparemment correct. Ce n'est pas un WMI Camaro crédible ; l'heuristique de recherche *GM/Camaro* écarte désormais les candidats commençant par `0`. La règle ne se substitue **pas** à une base des WMI officiels ; elle réduit les faux positifs de cet outil. Test sur exemple entièrement fictif `02G12345478901234` ajouté, sans VIN réel.
