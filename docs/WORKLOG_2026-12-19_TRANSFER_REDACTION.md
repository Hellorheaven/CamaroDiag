# CamaroDiag 2.1.2 — 19 décembre 2026

## Reprise
Commit dfbde84, journal E39_BOOT_PART_SESSION.

## Correction
Les données d'un transfert 36 peuvent contenir des octets de firmware. La vue Android masque désormais le corps dès que le premier octet est 36, indépendamment de la route ou de la validité du format de référence. Les exports d'inspection Windows et Linux appliquent aussi le masquage aux deux directions. Les comparateurs restent disponibles pour l'analyse explicite des traces.

## Vérification
Cas synthétiques ajoutés aux suites de release pour les transferts non reconnus et reçus. Vérification syntaxique locale du header C++ réussie. Suites complètes non exécutées. Le masquage concerne les vues et exports d'inspection cités, pas les fichiers de capture originaux.

## Suite
L'écriture persistante ciblée FlexFuel reste à démontrer avec l'utilitaire SPS/DPS correspondant. Aucun changement de workflow, de corpus ni de transmission ECU.
