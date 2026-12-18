# E39 — 18/12/2026

Reprise au SHA fa280a72d83241577ae9e2ad10751e5f67ceb352. Original expérimental 3 MiB accessible localement. Recherche exhaustive des mots big-endian alignés sur 4 octets entre 0x80000 et 0x300000 : zéro occurrence pour chacun des sept offsets de calibration et pour 0x400010c4. Les valeurs originales fréquence 02D0, seuil 051E, volumes 000CCCCD et 0029999A sont confirmées. Aucun lien adresse runtime/offset fichier établi.

Commit 7442641ce31e76b8179b48e9f1a5a5d1a5e71c12 : rapport des références littérales dans l'inspecteur C++ existant, borné à 128 détails par valeur, après contrôle SHA de l'OS. Absence de littéral aligné ne prouve pas absence d'accès indirect, relatif ou non aligné. Suite : bases de calibration et adressages relatifs. Aucune compilation, recette, transmission ECU, nouvelle branche ou modification Firebase.
