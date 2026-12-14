# Distribution indépendante chiffrée — CamaroDiag Knowledge

Décision propriétaire du 11/12/2026 : **dépôt public, corpus exclusivement chiffré**, exploitable via les droits CamaroDiag.

Dépôt effectivement créé : https://github.com/Hellorheaven/CamaroDiag-Knowledge.
Renommage sans tiret initial confirmé le 11/12/2026. Utiliser uniquement le nom canonique ci-dessus.

Les anciens outils de préparation et de vérification des releases JSON en clair sont volontairement désactivés. Leur historique ne constitue pas un format publiable.

Le nouveau dépôt contient le contrat de manifeste chiffré, les règles de confidentialité et un module Node de référence avec tests synthétiques :
- corpus UTF-8 et compression Zstandard ;
- AES-256-GCM, clé aléatoire par publication, nonce 96 bits et tag 128 bits ;
- signature Ed25519 du manifeste et SHA-256 du fichier chiffré ;
- vérification de signature avec une clé de confiance externe avant analyse du manifeste ;
- contrôle de version monotone, taille bornée, authentification avant décompression.

Aucun corpus ni clé privée/de déchiffrement ne doit être publié, même temporairement, dans Git, les PR, issues, journaux ou releases publics. Les 19 premières fiches historiques sont déjà présentes en clair dans l'historique du dépôt application public ; leur confidentialité ne peut pas être rétablie rétroactivement. Ne pas alimenter ce corpus public avec de nouvelles données confidentielles. Les futures sources de préparation doivent rester dans un espace privé contrôlé.

## Frontière Firebase — décision propriétaire du 14/12/2026

Firebase est réservé aux comptes, à l'authentification, aux licences et aux
droits associés. Aucun corpus, firmware, cartographie, dialogue, traitement IA,
contribution, publication ou secret de contenu Knowledge ne doit y être hébergé.
Le dépôt CamaroDiag-Knowledge reste la source de distribution des artefacts
signés et chiffrés. Le service Knowledge indépendant doit contrôler les droits
existants avant délivrance d'une clé ; aucune clé dans le dépôt public ou
dans les applications.

Écart constaté dans le code : les callables historiques getKnowledgeHead et
getKnowledgeReleaseKey et leur adaptateur Android sont encore présents. Ils
ne sont pas à déployer comme prérequis IA. Migrer leurs consommateurs vers
le service Knowledge indépendant avant de supprimer les anciennes routes ;
ne pas inventer d'URL de production ni affaiblir le contrôle de licence.
Aucune migration opérationnelle ni suppression de ressources distantes n'est
déclarée par cette décision documentaire.

## Restant à réaliser

1. Validation groupée des outils et revue cryptographique ; tests des limites Zstandard et formats sur les trois plateformes.
2. Préparation privée de la source, revue des droits et de l'anonymisation.
3. Gestion hors dépôt de la clé de signature et des clés de contenu ; aucun secret dans le code ou les APK.
4. Contrat de délivrance de clés aux comptes autorisés après contrôle de licence, avec révocation des futures délivrances, cache et période hors connexion définie. La gestion des connaissances et la distribution des clés doivent être indépendantes de Firebase ; l'authentification et les droits de licence existants peuvent être vérifiés par le service de distribution.
5. Intégration cliente Android/Windows/Linux, stockage chiffré, clés de confiance, contrôle de version persistant, import transactionnel SQLite/FTS, conservation de la dernière base valide.
6. Première release chiffrée et signée seulement après validation de toute la chaîne.

Un client local autorisé peut potentiellement extraire le contenu qu'il déchiffre ; la protection absolue contre l'utilisateur de l'appareil n'est pas possible. Aucun service de clés, synchronisation ou première release n'est actuellement actif.
