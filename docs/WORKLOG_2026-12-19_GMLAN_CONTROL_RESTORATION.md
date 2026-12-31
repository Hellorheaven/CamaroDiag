# CamaroDiag 2.1.2 — 19 décembre 2026 — traces de pilotage GM

## Reprise
Base f7e6723. Lecture de GmlanTraceReview, du panneau de traces et du moteur de contrôle GMLAN.

## Développement
- Après sélection d'une activation AE et de son acquittement EE, recherche de la séquence de restitution AE 00 / EE 00 puis 20 / 60.
- Vérification de l'ordre, des deux extrémités, du bus, de la largeur CAN et des horodatages. Un échange ambigu interrompt la recherche.
- Le panneau indique l'étape manquante ou la séquence observée. La trace ne prouve pas l'état physique, le VIN ni l'affectation HVAC.
- Aucun envoi de commande ni profil d'actionnement ajouté.

## Vérification
- Cas synthétiques ajoutés pour séquence complète, bus différent, réponse absente, échange intercalé et dépassement temporel.
- Tests de release non lancés. Aucun essai physique.

## Suite
Qualifier les commandes HVAC avec les captures constructeur et un contrôle physique indépendant.
