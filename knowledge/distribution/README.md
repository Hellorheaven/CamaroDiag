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

Firebase est exclusivement réservé aux comptes, à l'authentification, aux
licences et aux droits existants. Toute autre modification ou intervention
Firebase est interdite sans demande expresse du propriétaire.

La clé de contenu est injectée lors de la compilation depuis les secrets
GitHub Actions existants, sous enveloppe AES-GCM. Les deux parties nécessaires
au déchiffrement sont distribuées avec le client : cette protection masque la
clé dans le code source et contre une inspection superficielle, mais elle
n'empêche pas la rétro-ingénierie. Aucun serveur de clés n'est nécessaire.
La clé de signature privée et les clés de publication ne sont jamais
distribuées. Une rotation de la clé de contenu requiert une nouvelle version
des applications. Les contrôles de signature et d'intégrité sont conservés.

Le client Android récupère le manifeste et les fichiers directement depuis
le dépôt Knowledge à un commit Git immuable. Les anciennes fonctions de
distribution Firebase ont été retirées du dépôt. Aucune ressource Firebase
distante n'a été lue, supprimée ou déployée.

## Portage natif Windows / Linux

Les installateurs ne distribuent plus Node.js. Le helper de compilation génère uniquement l’enveloppe chiffrée dans le code C# et C++ ; l’utilisateur n’a pas à installer un moteur de scripts. Les deux clients exposent la comparaison binaire locale ; Linux vérifie aussi le manifeste GitHub signé avec les bibliothèques OpenSSL/libcurl existantes. Le propriétaire a autorisé BouncyCastle.Cryptography et ZstdSharp.Port (C#, MIT) ainsi que libzstd (option BSD-3-Clause). Les DLL et leurs notices sont incluses au setup Windows ; libzstd1 est une dépendance native du DEB résolue par apt. Les deux ponts possèdent maintenant le chemin de téléchargement, vérification Ed25519/SHA-256, déchiffrement AES-GCM et décompression Zstandard en mémoire, avec contrôle du schéma et de la révision. Les deux ponts proposent maintenant un cache persistant contenant uniquement le manifeste signé, sa signature et le corpus chiffré. L'actualisation vérifie l'artefact avant remplacement atomique et refuse un retour de séquence ou un manifeste différent de même séquence. La recherche locale DTC affiche les textes, liens, limites et périmètres documentaires, sans établir une compatibilité véhicule. Les recherches peuvent être classées selon la marque, le modèle, l'année et le moteur déclarés, avec variantes documentaires et restrictions non résolues. Les sujets FlexFuel/PID carburant sont accessibles sans déduire une mesure ou activation physique. Ce premier portage est en attente de compilation et recette. Le cache est local au compte système, pas un nouveau mécanisme de licence. Le dialogue IA, le classement multi-DTC/symptômes complet et l'intégration des fichiers ECU restent à terminer. Aucun autre ajout de bibliothèque sans accord explicite.

## Restant à réaliser

1. Validation groupée des outils et revue cryptographique ; tests des limites Zstandard et formats sur les trois plateformes.
2. Préparation privée de la source, revue des droits et de l'anonymisation.
3. Gestion hors dépôt des clés ; seule l'enveloppe de la clé de contenu est intégrée à la compilation.
4. Vérifier l'injection de la clé de contenu sur les trois plateformes ; conserver les contrôles de droits existants sans nouveau serveur de clés.
5. Qualifier les caches chiffrés clients, porter le classement contextuel et les outils IA restants, conserver la dernière version valide. Aucun nouvel index persistant en clair.
6. Première release chiffrée et signée seulement après validation de toute la chaîne.

Un client local autorisé peut potentiellement extraire le contenu qu'il déchiffre ; la protection absolue contre l'utilisateur de l'appareil n'est pas possible. Aucun service de clés n'est requis ; la compilation et la synchronisation réelle des applications restent à valider.
