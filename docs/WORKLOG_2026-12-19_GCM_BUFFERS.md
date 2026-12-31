# CamaroDiag — 19 décembre 2026 — chiffrement du corpus

## Reprise
Commit a68f85b, journal E39_PROJECTION.

## Correction
Le déchiffrement des lots et des enveloppes de file partage un helper AES-GCM. Les tampons temporaires produits par update() sont effacés même lorsque final() rejette le tag. Le résultat authentifié reste à la charge de l'appelant, qui l'efface après usage. Le format, les clés et les données du corpus restent inchangés.

## Vérification
Contrôle syntaxique Node effectué. Cas synthétiques ajoutés pour altération du nonce, du contenu, du tag et du contexte authentifié. Suite de release non lancée.

## Suite
Validation groupée du corpus et poursuite de l'identification de l'utilitaire de persistance FlexFuel.
