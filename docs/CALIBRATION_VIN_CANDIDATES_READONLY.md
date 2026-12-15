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
