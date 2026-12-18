# E39 — 18/12/2026

Reprise au SHA fa280a72d83241577ae9e2ad10751e5f67ceb352. Original expérimental 3 MiB accessible localement. Recherche exhaustive des mots big-endian alignés sur 4 octets entre 0x80000 et 0x300000 : zéro occurrence pour chacun des sept offsets de calibration et pour 0x400010c4. Les valeurs originales fréquence 02D0, seuil 051E, volumes 000CCCCD et 0029999A sont confirmées. Aucun lien adresse runtime/offset fichier établi.

Commit 7442641ce31e76b8179b48e9f1a5a5d1a5e71c12 : rapport des références littérales dans l'inspecteur C++ existant, borné à 128 détails par valeur, après contrôle SHA de l'OS. Absence de littéral aligné ne prouve pas absence d'accès indirect, relatif ou non aligné. Suite : bases de calibration et adressages relatifs. Aucune compilation, recette, transmission ECU, nouvelle branche ou modification Firebase.

## Accès relatifs PowerPC sur 12648907

Reprise sur 0b0cf962. Archive des originaux du 17/12, BIN original de 3 MiB, SHA-256 ea44da6299bd981df99e0664f6f72c0a3245c740c0b6f66d9c1373d0e915f854. Empreinte de la zone OS 95922425e2ccea5f4ea5e0fc5abb6950d661952fc4564df60a12d4bcbbc4e543 vérifiée.

Analyse indépendante en lecture seule sur le BIN, depuis les lis hors r0 sur 12 instructions au plus, arrêt sur rupture de flot ou instruction inconnue. Les 24 lectures numériques correspondent aux largeurs des champs. Comptes par offset : 0x48328 (8), 0x48329 (9), 0x29b3e (2), 0x4831e (2), 0x4831c (1), 0x48310 (1), 0x48314 (1). Aucun store correspondant dans ce périmètre. À 0x131520, 3cc00005 38c68328 construit 0x48328 dans r6. Le premier lwzu 84e60004 à 0x131530 lit à 0x4832c. Cette construction ne compte donc pas comme lecture des indicateurs.

connectors/host/linux-native/include/e39_diagnostic_dispatch.hpp ajoute le relevé par champ, les recouvrements et les comptes distincts par origine lis visitée dans chaque graphe 3B. Les compteurs incluent les paires adjacentes et ne se cumulent pas avec le relevé historique. Cas synthétiques dans tests/test_flexfuel_cross_os.cpp. Compilation et exécution des tests réservées à la clôture groupée. Aucune opération véhicule.

Limites : candidats numériques uniquement, sans preuve de correspondance mémoire ni de DID. Les bases persistantes, les accès indexés et les transferts via appels restent hors fenêtre. Suite proposée : examiner les bases persistantes et distinguer leurs usages des copies RAM.
