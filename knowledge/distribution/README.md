# Distribution indépendante chiffrée — CamaroDiag Knowledge

Décision propriétaire du 11/12/2026 : **dépôt public, corpus exclusivement chiffré**, exploitable via les droits CamaroDiag.

Dépôt effectivement créé : https://github.com/Hellorheaven/-CamaroDiag-Knowledge (le nom comporte un tiret initial).
Ne pas utiliser l'ancien nom sans tiret tant qu'aucun renommage n'est confirmé.

Les anciens outils de préparation et de vérification des releases JSON en clair sont volontairement désactivés. Leur historique ne constitue pas un format publiable.

Le nouveau dépôt contient le contrat de manifeste chiffré, les règles de confidentialité et un module Node de référence avec tests synthétiques :
- corpus UTF-8 et compression Zstandard ;
- AES-256-GCM, clé aléatoire par publication, nonce 96 bits et tag 128 bits ;
- signature Ed25519 du manifeste et SHA-256 du fichier chiffré ;
- vérification de signature avec une clé de confiance externe avant analyse du manifeste ;
- contrôle de version monotone, taille bornée, authentification avant décompression.

Aucun corpus ni clé privée/de déchiffrement ne doit être publié, même temporairement, dans Git, les PR, issues, journaux ou releases publics. Les 19 premières fiches historiques sont déjà présentes en clair dans l'historique du dépôt application public ; leur confidentialité ne peut pas être rétablie rétroactivement. Ne pas alimenter ce corpus public avec de nouvelles données confidentielles. Les futures sources de préparation doivent rester dans un espace privé contrôlé.

## Restant à réaliser

1. Validation groupée des outils et revue cryptographique ; tests des limites Zstandard et formats sur les trois plateformes.
2. Préparation privée de la source, revue des droits et de l'anonymisation.
3. Gestion hors dépôt de la clé de signature et des clés de contenu ; aucun secret dans le code ou les APK.
4. Contrat de délivrance de clés aux comptes autorisés après contrôle de licence, avec révocation des futures délivrances, cache et période hors connexion définie. Extension Firebase à concevoir et valider avant déploiement, sans coût présumé nul.
5. Intégration cliente Android/Windows/Linux, stockage chiffré, clés de confiance, contrôle de version persistant, import transactionnel SQLite/FTS, conservation de la dernière base valide.
6. Première release chiffrée et signée seulement après validation de toute la chaîne.

Un client local autorisé peut potentiellement extraire le contenu qu'il déchiffre ; la protection absolue contre l'utilisateur de l'appareil n'est pas possible. Aucun service de clés, synchronisation ou première release n'est actuellement actif.
