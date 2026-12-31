# E39 OS 12648907 — reprise du 18 décembre 2026

Après réconciliation de PR 139 (1e77bcc731f900ed472b106d568c47bd165b5966).

- Sources relues : WORKLOG_2026-12-17_E39_7C_INDIRECT.md, FLEXFUEL_E39_OBD_WRITE_METHOD_RESEARCH_2026-12-16.md et e39_diagnostic_dispatch.hpp.
- Développement hors ligne : l'inspecteur C++ distingue maintenant construction d'adresse, chargement et stockage pour les paires immédiates PowerPC adjacentes ; prend aussi en compte lis/ori (immédiat non signé).
- Pour chaque DID, les preuves candidates sont localisées par offset d'instruction et adresse numérique ; la zone RAM documentée de 0x7C est séparée des valeurs numériques ressemblant aux offsets de calibration. Nombre de détails plafonné, omissions déclarées.
- Régressions synthétiques ajoutées au test natif FlexFuel existant. Non exécutées : compilation et tests réservés à la recette groupée.
- Les fichiers BIN/HPT originaux ne sont pas accessibles dans cette session ; aucune nouvelle observation binaire réelle revendiquée. Le manifeste Knowledge 2a393743 demeure la référence expérimentale.
- Aucun nouveau DID FlexFuel démontré ; aucun accès ECU, flash ou écriture autorisés par ces changements. Prochaine preuve nécessaire : suivi des pointeurs et persistance des enregistrements, à partir des originaux exacts ou CTS/Utility correspondants.
