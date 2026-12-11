# CamaroDiag-Knowledge — distribution indépendante

Décision propriétaire du 11/12/2026 : dépôt de connaissances séparé
`Hellorheaven/CamaroDiag-Knowledge`. Le dépôt application conserve un corpus
initial hors ligne et le contrat de lecture, pas un deuxième corpus à maintenir
après migration. Jusqu'à création et vérification du dépôt cible, le corpus
`../seed/automotive-reference-v1.json` reste la référence de préparation.

## Distribution
- Le dépôt cible contient les fiches documentaires, leurs sources, les règles de
  contribution et les outils de validation. Les données privées restent locales.
- Publication versionnée via GitHub Releases uniquement après revue humaine des
  sources, de l'applicabilité et des droits. Une branche ou un commit arbitraire
  n'est pas une publication validée.
- Les clients téléchargent un manifeste signé et le corpus JSON associé, avec
  cache HTTP, contrôle de taille, SHA-256, version monotone, vérification de
  signature avec une clé publique de confiance embarquée, et import transactionnel
  SQLite/FTS5. Une erreur laisse la dernière base valide disponible hors ligne.
- Vérification de signature AVANT interprétation du manifeste. La clé publique
  ne provient jamais du manifeste téléchargé. Une clé privée n'est jamais stockée
  dans le dépôt, ni dans l'application. Rotation/révocation des clés à qualifier.
- Synchronisation manuelle ou à intervalle configurable, sans polling continu.
  Premier format : instantané complet léger, transfert évité par cache et version;
  mises à jour différentielles ultérieures si le volume le justifie.
- Pas de cloud Firebase supplémentaire, ni jeton de mainteneur côté client.
  Les quotas GitHub et droits de redistribution doivent être respectés.

## Initialisation du dépôt dédié
1. Créer le dépôt dans le compte Hellorheaven, privé pour la préparation.
   Passer en public après revue des droits et des contenus publiables.
2. Donner à l'intégration GitHub accès à ce nouveau dépôt.
3. Copier les fichiers du corpus et outils (voir `prepare-repository.mjs`).
   Conserver les identifiants de fiches et de sources.
4. Mettre en place une protection de main, revue obligatoire selon les capacités
   du plan GitHub, contrôle de validation et revue humaine; ne pas autoriser les
   contributions brutes à entrer directement dans une release.
5. Configurer une clé Ed25519 de publication hors dépôt, épingler la clé publique
   dans les clients après revue, puis publier la première release signée.
6. Tester téléchargement et import SQLite, refus d'un paquet altéré, obsolète ou
   mal signé, interruption de connexion, fonctionnement hors réseau et parité.

## Contributions
Export facultatif, prévisualisé et confirmé par l'utilisateur. Soumission par
fork/PR avec son propre compte GitHub (ou transmission manuelle au mainteneur).
Ne pas exiger de compte GitHub pour consulter les releases publiques.
Pas de publication automatique depuis un diagnostic, ni de jeton partagé.
Une contribution non qualifiée reste dans la PR, hors corpus publié.
Aucune donnée ne doit déclencher une commande ECU ou modifier une calibration.

## État
Ce dossier prépare le dépôt externe et son format de distribution. Il ne prouve
ni l'existence du dépôt cible, ni l'activation d'une release, ni la présence
d'un client SQLite, ni d'une infrastructure de signature en production.
Le paquet initial doit rester non publié tant que la revue et la clé de confiance
ne sont pas établies. Ne pas supprimer le corpus de secours de l'application.
