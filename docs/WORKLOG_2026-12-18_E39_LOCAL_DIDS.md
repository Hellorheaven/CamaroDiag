# FlexFuel — poursuite des DID E39 / 12648907

## Sources et résultats

Reprise du commit d69562d et du journal E39_READ_TABLE. Original de l'archive du 17 décembre 2026. SHA-256 du BIN et empreinte OS identiques au journal précédent. Désassemblage PowerPC en lecture seule et parcours indépendant. Les dix variantes ont la même zone OS.

Le service 1A utilise une table de 71 identifiants locaux (0x242928, stride 12) séparée de la table de 28 entrées 3B et de celle de 964 entrées 22. Toutes les entrées 3B ont une entrée de même identifiant et largeur dans 1A. La longueur de 1A 29 est de 92 octets, exception liée au tampon historique déjà identifié. Le parcours des 71 gestionnaires couvre 1 757 instructions distinctes, quatre sites de branchement non résolus, aucun dépassement et aucune des 24 lectures numériques des sept positions de calibration précédemment établies.

## Lecture et écriture de fonctionnement

Le BIN de référence initialise r14 à 0x40001000 et r15 à 0x40011000 (0xC5784–0xC5790). Les accès ci-dessous utilisent ces bases dans le chemin de référence. Une position de fichier de calibration ne devient pas pour autant une adresse RAM.

| Service / identifiant | Taille utile | Observation statique |
| --- | ---: | --- |
| 1A 3B et 22 0052 | 1 | Les deux gestionnaires utilisent le même demi-mot relatif à r15, déplacement -15538, et la même conversion saturante, limite 65535. |
| 22 2025 | 1 | Deux indicateurs internes, combinaison dans les bits 0 et 1. |
| 22 209B, 209C, 209D | 1 chacun | Échantillons convertis par des routines communes, puis réduits à un octet avec limite 65535. La conversion interne utilise aussi des coefficients de calibration voisins des champs étudiés. |
| 22 209E | 1 | Échantillon signé, borné et réduit par pas de 128 entre -5120 et 27648. |
| 22 209F et 20A2 | 1 chacun | Compteurs internes, conversion avec limite 255. |
| 22 20A0 | 2 | Mot non signé réduit par décalage de 12 bits et saturation à 65535. |
| 22 20A1 | 1 | Octet calculé par une autre routine, unité non établie. |
| 22 20A3 | 1 | Demi-mot distinct relatif à r14, déplacement 7822, conversion avec limite 2040. |

L'équivalence des deux lecteurs 1A 3B / 22 0052 est établie par comparaison de leurs corps et de leur appel à la même routine. Le mode 01, lui, consulte un masque dans la calibration avant d'utiliser la table 22 pour les PID autorisés. Le bit de support du PID 52 est nul dans les dix BIN, y compris les variantes activation/sensor. Une entrée dans la table 22 n'établit pas le support du PID SAE par le mode 01.

L'entrée 3B d'identifiant local 3B existe et prend un octet. Son gestionnaire applique des conditions d'état, convertit la donnée, puis passe par des routines qui modifient une variable et quatre variables auxiliaires en RAM avec mise à jour d'une somme de contrôle. Les lecteurs 1A 3B et 22 0052 lisent un autre emplacement, alimenté par plusieurs chemins de fonctionnement. Identifiant et longueur communs ne prouvent donc pas que l'octet lu est exactement celui écrit ni que le réglage de calibration est conservé après redémarrage. Cette voie ne fournit aucun contrat OEM d'écriture pour les sept paramètres FlexFuel.

Correction du journal précédent : les positions 0xC6458, 0xC64DC et 0xC657C sont les prologues des routines de mise à jour. Les instructions effectives de stockage de données sont 0xC64B8, 0xC6558, 0xC6618. L'instruction précédente de chacune met à jour le contrôle. Le nouveau parcours des 28 gestionnaires retrouve effectivement les trois sites respectivement dans 23, 12 et 9 parcours. Les 71 lecteurs locaux n'en retrouvent aucun. Une mise à jour RAM, même avec somme de contrôle, n'établit pas à elle seule une écriture flash.

## Développement

- e39_diagnostic_dispatch.hpp : lecture des 71 entrées, rapprochement structurel 1A/3B, comparaison des deux lecteurs, examen du bit PID 52 du BIN fourni, correction des positions de stockage. Régressions synthétiques ajoutées au test natif existant.
- E39DidTrace.kt : projection documentaire des réponses déjà capturées. Les encodages quantifiés retournent l'intervalle de valeurs brutes compatible, y compris la saturation. Le calcul de 20A3 est partagé avec la lecture existante.
- GmlanTraceReview.kt et GmlanTraceReviewPanel.kt : sélection explicite requête/réponse 1A 3B, comparaison E39 sur paire 7E0/7E8, distinction entre une enveloppe valide et la référence documentaire. Projeté sans prétendre identifier l'OS ni une unité sur le véhicule. Aucune nouvelle commande envoyée.
- E39FlexFuelCandidateInventoryPanel.kt : mise à jour du bilan des chemins 1A. Tests Kotlin de quantification, saturation, longueur/écho, identité de l'alias et absence de permission ajoutés.

Contrôle indépendant des intervalles sur les 65 536 entrées de chacun des trois encodages non signés et de l'encodage signé : cohérence. Compilation et tests de release non lancés, conformément à la campagne groupée. Aucune action GitHub volontaire, aucun nouvel envoi de BIN/HPT, aucune modification Firebase. Les sept localisations de calibration restent démontrées uniquement au niveau des fichiers. Prochaine recherche : persistance du groupe RAM concerné et service de programmation OEM exact de l'OS.

## Suite — persistance des variables du service 3B

L'OS de référence identique dans les dix variantes contient une table de cinq groupes RAM avec contrôle additif 16 bits (0x225AF4 ; nombre 5 dans le demi-mot supérieur). Les entrées donnent le début du contenu et l'adresse du checksum, exclu du calcul. Les cinq groupes ont les bornes suivantes, qui sont des adresses RAM et non des offsets BIN :

| Groupe | Début RAM | Checksum |
| --- | --- | --- |
| 1 | 0x40000000 | 0x400005FE |
| 2 | 0x40000600 | 0x40000B7E |
| 3 | 0x40000B80 | 0x4000147E |
| 4 | 0x40002000 | 0x400021FE |
| 5 | 0x40002200 | 0x40006FFE |

Le gestionnaire 3B 3B (0x12B68C) passe par 0x1D47F8 puis 0xC657C. Il modifie le mot RAM 0x400009D0 ; le chemin auxiliaire 0x126BCC met à jour quatre autres mots à 0x40000638, 0x4000063C, 0x40000640 et 0x40000644. Tous appartiennent au groupe 2 ; le pointeur du checksum est celui de la table (0x40000B7E). Le lecteur 1A 3B / 22 0052 utilise le demi-mot 0x4000D34E, hors des cinq groupes.

**Restauration et sauvegarde statiques identifiées :** 0x226138 appelle 0xBA3D4 avec le début du groupe 2. La copie de la zone non volatile vers la RAM (destination héritée du registre d'entrée) est effectuée à 0xBA47C puis comparée à 0xBA48C ; 0x226158 déclenche le contrôle du groupe. Les groupes 2 et 3 sont contigus et totalisent 3 712 octets, checksums inclus. Dans le chemin de sauvegarde 0x2270C4, les deux checksums sont recalculés et comparés à leur valeur présente ; si les deux correspondent, 0x227224 rejoint 0x226F88. Ce dernier transmet le début du groupe 2 à 0xBB754. La routine compare l'ancien enregistrement et, dans un chemin conditionnel, transmet la source RAM et la longueur 3 712 à 0xB9E2C, puis 0xB8C9C. Les lectures du tampon source et les stockages vers la mémoire destination sont visibles dans cette dernière routine (0xB908C–0xB90A8), avec contrôle flash. C'est une preuve de l'existence d'un mécanisme de conservation de ces blocs, pas de son déclenchement garanti par le service 3B 3B. Le parcours des 214 instructions directement atteignables depuis ce gestionnaire ne retrouve aucune de ces routines de restauration ou de sauvegarde. Aucun des sept paramètres de calibration n'est encore relié à ce mécanisme.

Deux appels indirects fréquents (0x89DA8, 0x89DE0) chargent les pointeurs initialisés par 0x9A198 à partir d'un descripteur transmis par 0xA82C8. Dans le chemin d'initialisation identifié, 0x9A1C0/0x9A1B8 placent 0xC6E08/0xC6DB0 dans les cases relatives à r13 -29876/-29872, et 0x9A298/0x9A294 les réinitialisent. Leurs corps gèrent les sections critiques (compteur d'imbrication et interruptions) ; ce ne sont pas des écritures de persistance. Le chemin de planification indirect 0xC6B78 et les retours conditionnels doivent toujours être distingués des appels réellement résolus.

**Intégration :** l'inspecteur local vérifie le tableau, les bornes des groupes, les instructions témoins de mise à jour et les chemins statiques de restauration et de sauvegarde. L'écran FlexFuel distingue cette nouvelle preuve de l'autorisation d'une écriture de calibration. Régressions synthétiques ajoutées pour limites, chevauchement, absence de signatures et distinction des branches. Aucun déclenchement de CI, aucune programmation de calculateur, aucune publication des originaux. Les tests de release restent groupés. Prochaine recherche : déterminer le déclencheur du chemin de sauvegarde et le lien éventuel entre des paramètres de calibration et une fonction de programmation OEM spécifique à cet OS.
