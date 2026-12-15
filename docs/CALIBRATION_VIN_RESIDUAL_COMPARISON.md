# BIN : comparaison résiduelle séparant les VIN ASCII candidats (15/12/2026)

Le rapport `CalibrationVinResidualComparer` est une mesure locale et hors ligne. Il ne modifie aucun fichier et ne conserve **aucun VIN** dans le résultat.

- Comparer uniquement deux images de **taille identique** au plus 16 Mio ; les dumps raccourcis de 160 octets exigent un alignement vérifié séparément, sans remplissage artificiel.
- Chaque image est analysée avec `CalibrationVinCandidateScanner` (ASCII 17 caractères, contrôle ISO 3779). Un segment candidat est pris en compte seulement si **les deux fichiers** possèdent un candidat au même offset. Les résultats restent hypothétiques.
- Compter les différences brutes sur tous les octets, puis isoler les positions différentes **à l'intérieur** des segments candidats communs, sans suppression physique. Toute autre différence reste dans `remainingDifferentBytes`.
- Les mêmes offsets ne prouvent ni qu'il s'agit d'une zone VIN constructeur, ni que les champs sont modifiables. Des différences résiduelles peuvent inclure individualisation, checksum, calibrations, code, ou données non décodées.
- La règle de déduplication du corpus **ne change pas** : deux BIN ne sont équivalents en tant que fichiers que lorsque leurs octets bruts / empreintes complètes coïncident. Même si `remainingDifferentBytes == 0`, un BIN différent reste distinct.
- En cas de trop nombreux candidats, de tailles différentes ou d'annulation, la comparaison refuse plutôt que produire un masque insuffisant.

Tests synthétiques préparés pour VIN distincts au même offset, écart supplémentaire hors VIN, VIN déplacé, longueurs différentes, identité parfaite et annulation. Aucun test de release exécuté, aucun BIN réel analysé dans cette intervention.

## Usage dans l'application Android — bibliothèque locale

Nouveau bouton « Comparer deux BIN locaux, hors VIN » dans la bibliothèque et l'analyse ECU. Le sélecteur SAF Android `OpenMultipleDocuments` exige exactement deux documents : lecture limitée à 16 Mio par fichier avec les contrôles existants, calcul sur le thread d'I/O, annulation possible, puis effacement en mémoire des deux tableaux d'octets **même en cas d'erreur**. L'interface affiche les nombres d'octets différents dans les deux catégories et le nombre d'offsets VIN candidats communs, jamais les VIN eux-mêmes. Des longueurs différentes ou un inventaire tronqué donnent un refus explicite. Aucun fichier modifié, aucun upload Knowledge/Firebase, aucune sortie de VIN via le chat. Le résultat ne signifie jamais « mêmes firmwares » pour des octets sources différents.
