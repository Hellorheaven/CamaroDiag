# CamaroDiag 2.1.2 — 19 décembre 2026 — export carburant

## Reprise
Base dbecb8e. Lecture de MainViewModel, Lfx2012FuelHistoryExportPolicy et du parcours CSV.

## Développement
- L'admission d'export distingue relevé en cours, historique vide, identité non vérifiée, historique modifié et données invalides.
- L'écran affiche la raison d'un refus initial en français ou en anglais.
- Les contrôles de contexte restent actifs jusqu'à la publication du fichier. Aucun échange véhicule ajouté.

## Vérification
Cas de régression ajoutés pour chaque décision. Tests de release non lancés.

## Suite
Validation groupée sur la distribution complète et lors d'un export physique.
