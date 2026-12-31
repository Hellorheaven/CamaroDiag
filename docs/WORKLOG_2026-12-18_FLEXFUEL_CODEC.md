# 18/12/2026 — FlexFuel E39

Reprise PR 139 au commit 37e24d061e2130ee4fa31a974abdaff397c5f98a. Lecture de E39FlexFuelCalibrationCodec.kt et E39FlexFuelBinaryEvidence.kt. Les quatre conversions numériques déjà documentées sont maintenant utilisées par snapshot(), donc par inspection et comparaison des BIN complets et des variantes à préfixe manquant. Les contrôles de disposition existants restent inchangés. Commit b14dbf38f9b94834b293a5e0a7817849b293571b.

Aucune nouvelle analyse des originaux pendant cette passe, aucune compilation ni recette. Aucun DID OEM, accès physique ou droit de programmation ajouté. Prochaine étape : établir le lien entre les accès aux champs de calibration et les gestionnaires diagnostiques; ne pas assimiler les offsets de fichier aux adresses runtime. Pas de nouvelle branche, fusion ou modification Firebase.
