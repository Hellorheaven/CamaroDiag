# CamaroDiag — réconciliation du 18 décembre 2026

- PR 139, branche chore/unified-ci ; main f5bbed98cf4b592ef87f5f6911d03b3984ef089d, ancien HEAD 348af3ded56abbe5daaa475c210eb3820cddfabd.
- Comparaison complète des arbres à trois points : 2 211 chemins, 627 changements propres à la branche, sept chemins modifiés sur main (quatre communs et trois exclusifs).
- CAN : conservation de l'inspection manuelle dédiée, de la sélection des profils TX et de l'admission stricte de capture ; test de non-régression adapté.
- Transport ELM : ajout du détecteur de refus sans prompt au mécanisme d'arrêt commun existant ; conservation de la restauration NonCancellable et de la lecture par blocs sur USB/BLE/Wi-Fi/Bluetooth. Tests de détection repris ; échappements CR/LF corrigés dans ces ajouts.
- Kilométrage : explication explicite de l'absence de résultat sans supprimer les états et l'historique de session existants.
- FlexFuel : conservation du décodage vérifié par répondeur et documentation de la frontière numérique de découverte SAE.
- Journal du 16 décembre repris intégralement. Pas de changement Firebase, pas de troisième branche, pas de fusion vers main.
- Validation statique des points d'intégration ; compilation et recette groupées non exécutées. Écriture FlexFuel OEM non qualifiée.
