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
