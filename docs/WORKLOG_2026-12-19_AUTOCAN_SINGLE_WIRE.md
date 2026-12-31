# CamaroDiag 2.1.2 — 19 décembre 2026 — autodétection CAN monofils

## Reprise
Base 10ae435. Lecture de AutoCanFrameEvidence, MainViewModel, DiagnosticRouteSelector, CanConsoleRecordParser et des règles d'admission du transport.

## Développement
- L'autodétection essaie aussi les profils 61 et 62 lorsque le transport les admet. Les profils classiques restent prioritaires, sauf protocole négocié déjà connu.
- La sélection exige toujours un enregistrement RX valide, une largeur cohérente, un DLC vérifié et aucune erreur de moniteur. Une modification des capacités pendant la recherche empêche une conclusion prématurée.
- Le journal de capture affiche le libellé monofils approprié. Les restrictions d'émission et la sélection manuelle restent inchangées.

## Vérification
Cas de régression ajoutés pour les profils admis, la largeur et la modification des capacités. Suite de release non exécutée. Aucun essai sur matériel effectué. Le trafic observé après sélection ne constitue pas une mesure indépendante du bus physique.

## Suite
Validation groupée sur adaptateur compatible et véhicule, notamment sélection STN et retour au profil initial.
