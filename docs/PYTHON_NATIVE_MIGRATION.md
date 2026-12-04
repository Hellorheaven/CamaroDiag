# Remplacement des composants Python — CamaroDiag

## État de référence après V49 — 04/12/2026

**La suppression du Python first-party est terminée et a été validée avant la V49.** Les paragraphes historiques ci-dessous décrivent les états intermédiaires (dont les inventaires de 20 fichiers) et ne constituent pas le backlog actuel.

- SHA de validation : `e081375bdd1e0d5719419f1dd3c349b66235fe05`. [Validation native Linux/Windows](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47392141271) : les deux jobs réussis, contrôle strict zéro Python, inventaire des références exécutables, tests de parité natifs et alias CLI natifs. [Préflight Android](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47392141267) : contrôle zéro Python, tests, lint et APK Debug réussis. Le fichier `.github/release-v49-request.txt` lie ces deux campagnes au SHA exact de la V49.
- Les sources et points d'entrée Python historiques ne doivent pas être réintroduits. Les outils externes de compilation restent distincts des sources propriétaires.
- La clôture de la migration de langage n'est pas la clôture de SAE J1979 ni de toutes les extensions GM/Chevrolet. Les fonctions documentées non couvertes, les limites des transports et la qualification physique restent à traiter selon AGENTS.md.
- Les correctifs Android postérieurs à la V49 (VIN, Mode 09, ISO-TP, kilométrage et exports) nécessitent leur propre validation logicielle ; les succès au SHA de la V49 ne les valident pas. USB Live, lecture seule et PR #117 restent préservés.

## J1979 CAN physique : moteur Kotlin et rapport natif — 04/12/2026

Windows et Linux du précédent checkpoint 47305433084 sont réussis ; Android 47305444265 a échoué sur Files.readString dans un autotest legacy (remplacé par readAllBytes). Le moteur de diagnostic Android expose désormais le parcours physique traduit de j1979.scan, sans broadcast, avec confirmation de canal et VIN déclaré, filtre ISO-TP, vérification du VIN initial/final et du protocole, restauration du profil et arrêt sur réponse pending non continuable. Le rapport natif Android possède un schéma distinct du Python historique ; les projections arithmétiques restent explicitement historiques, avec preuves applicatives brutes et données dérivées. La destination est réservée avant la campagne, sans écrasement ; un échec de transport/restauration conserve le préfixe et ne devient pas un succès. Le checkpoint Android inclut les tests du moteur et de persistance, résultat à confirmer. Aucun Python supprimé (20 restants), aucune modification USB Live, aucune qualification physique ni clôture.

## J1979 legacy : raccordement Windows et Android — 04/12/2026

Le CLI Windows `--j1979-legacy` route explicitement la sélection série ELM (`--port`) ou J2534 (`--adapter-index`) sans repli. La découverte, les sources sélectionnées et les lectures anonymes empruntent les moteurs C# déjà portés. Android expose `BluetoothObdManager.runDedicatedElmLegacyUsb` : sélection USB explicite, permission Android, exclusion KKL/Connectors et des interfaces ambiguës, réservation exclusive du rapport avant ouverture, fermeture du port sous le même contexte IO, exclusion du canal partagé et invalidation de la génération lors d'une nouvelle sélection. Les alias de budget et de confirmation restent compatibles Linux. Correctif CS0136 du précédent autotest Windows. Les tests et checkpoints ciblés sont ajoutés ; résultats de cette révision non attestés, aucune recette physique. Les 20 fichiers Python restent jusqu'au rapprochement complet des contrats et consommateurs. USB Live préservé, aucun merge/release.

## J1979 CAN : raccordement du CLI natif Windows — 04/12/2026

La commande `scan-can` appelle le portage C# de `j1979_cli.run` via le moteur J2534 déjà existant, sans découverte fonctionnelle ni repli sur un autre ECU. L'adaptateur et le profil CAN sont explicites et inscrits dans le rapport historique, le VIN reste facultatif comme dans le contrat Python, les budgets en secondes ou millisecondes sont exclusifs et le fichier est réservé avant ouverture du canal. Les confirmations et la politique de lecture seule restent obligatoires. Les tests de parseur, de capture synthétique et de conservation des preuves sur échec sont présents ; le checkpoint CI est demandé, résultat non attesté à cette révision. Aucun fichier Python supprimé (20 restants, dont 14 J1979), aucune modification USB Live ni validation matérielle. Le CLI Python reste une référence jusqu'à rapprochement intégral des contrats et des consommateurs.

## J1979 et identification constructeur GM/Chevrolet — 03/12/2026

- Les identifications CAN Mode 09 VIN/CALID/CVN/nom ECU ont un décodeur C++20 commun aux rapports natifs, au CLI d'inspection et au rejeu des anciennes données Python. La lecture actuelle conserve ses limites ; la compatibilité des anciens rapports natifs v1 accepte uniquement l'ancien champ d'identification nul et reconstruit les valeurs depuis les octets. Toute valeur fournie est comparée.
- Le pont Linux possède une commande distincte `probe-gmlan-identity` et son entrée dans le catalogue graphique GM / Chevrolet. Elle reprend les identifiants VIN/OSID 1A/90, C1 et C9 de l'implémentation Windows existante. Deux lectures concordantes sur une paire physique documentée et un VIN indépendant sont requises. Seuls les identifiants non pris en charge ou les emplacements OSID vides déclenchent le repli C9 ; les refus, réponses malformées, changements de contexte ou d'identité arrêtent la lecture. Aucun élargissement de la liste J1979, ni accès sécurité, effacement, programmation ou flash.
- Suites de tests ajoutées pour le décodeur, le moteur GM, le CLI et la préparation de commande graphique. Compilation Linux et tests non exécutés dans ce lot ; l'accès matériel n'est pas qualifié.
- **Critère de clôture propriétaire :** terminer le portage des fonctions standard et des extensions constructeur documentées, les raccorder aux moteurs et aux appelants de l'application (y compris les API métier non encore exposées à l'écran), conserver USB Live, vérifier la parité et supprimer les Python du protocole seulement ensuite. Ne pas marquer un service constructeur ou un PID inconnu comme implémenté. Le catalogue GM par VIN/calibration et les données normatives intégrales restent à compléter ; ce lot n'est pas une implémentation exhaustive des extensions GM.
- Inventaire constaté sur l'arbre de départ : 20 fichiers Python, dont 14 J1979, quatre modules DoIP, un fichier de tests DoIP et l'initialisation du paquet. Aucun retrait Python dans ce lot.

## DoIP : preuve d'archive hors ligne et retrait de la suite Python (03/12/2026)

`verify-doip` peut désormais enregistrer la preuve JSON avec `--output`, sans changer la sortie standard historique. Le chemin doit désigner un nouveau fichier distinct de l'archive et du profil. En cas d'archive incohérente, aucune preuve n'est publiée. Les tests natifs couvrent le chemin CLI, les formats ZIP stockés ou compressés, les descripteurs, la lecture par blocs et les corruptions historiquement testées en Python. `test_doip_archive.py` est remplacé ; le module Python reste utilisé par l'ancien parcours de capture et de sauvegarde. Le traitement est hors ligne, sans attestation physique ni autorisation d'écriture.

## J1979 : projections multi-capteurs et moniteurs legacy anonymes (03/12/2026)

Le pont Linux expose les champs encodés des moniteurs Mode 05/06 dans le rapport anonyme, par réponse, sans échelle physique ni verdict attribué à un calculateur. Les trois enregistrements simulés correspondent à la projection brute Python. Les régressions du catalogue multi-capteurs passent en C++ : 368 jeux d'octets sur 67 PID comparés avec le décodeur historique, notamment masques interdits, valeurs signées et compteurs 32 bits. Le scan natif vérifie aussi la découverte et le rejet d'un PID 67 mal formé. Le fichier de tests Python multi-capteurs est retiré ; le module Python reste importé par les deux anciens CLI. La suite de projection rejoint la validation groupée Linux. USB Live n'est pas modifié.

## J1979 Mode 02 SocketCAN : moteur Python retiré (03/12/2026)

La commande native `record-freeze` reprend l'acquisition Mode 02 explicitement limitée aux numéros de trame demandés. Elle conserve la capture CF/1, la relecture des VIN initial et final, les DTC déclencheurs et l'export de rapport historique. `verify-freeze` rejoue 14 rapports synthétiques issus du moteur Python, y compris les rapports incomplets, sans convertir un refus en succès. Les régressions C++ couvrent aussi la perte du contexte pendant l'échange : la tentative reste tracée mais la réponse n'est pas retenue et la lecture n'est pas relancée. Le module `j1979_freeze.py`, son test et le point d'appel Python sans consommateur restant sont retirés. Le scan CAN historique de la trame zéro et USB Live restent en place.

## J1979 legacy : acquisition anonyme en mode natif (03/12/2026)

Sans `--source` ni `--vin`, la commande Linux `--j1979-legacy` réutilise le moteur de scan C++ avec les en-têtes ELM désactivés et la confirmation locale. Les réponses restent indexées séparément, sans attribution par ECU : un VIN éventuel est seulement un candidat anonyme, et les valeurs ne réutilisent pas le contexte d'autres réponses. Les fonctions mutatrices restent hors périmètre. Le rapport natif utilise un schéma distinct ; le CLI Python est conservé pour la compatibilité du rapport historique et les autres variantes non couvertes. Le format LSR/1, lié à une source et à un VIN, n'est pas utilisé pour cette acquisition. USB Live n'est pas modifié.

## Bundles et historiques de récupération hors ligne — retrait des références Python (03/12/2026)

Les commandes Linux natives `verify-recovery`, `verify-recovery-history` et `verify-recovery-history-report` remplacent les trois derniers modules Python de récupération hors ligne. Les vérifications regroupées couvrent les historiques Android et Windows, les rapports historiques Python (dont l'ancien identifiant `camaradiag-offline-recovery-history-v1`) et Windows, ainsi que la comparaison d'une image originale indépendante. Les cas de rejet incluent les préfixes dupliqués ou divergents, les données modifiées pendant la lecture et les rapports incomplets. Les protections et les fonctions USB Live sont conservées ; aucune opération sur un calculateur n'est exécutée.

## Vérification des rapports de récupération — retrait de la référence Python (03/12/2026)

Le module applicatif `recovery_report_inspection.py` était encore invoqué par deux tests Python historiques, mais plus par les autres modules applicatifs. Son moteur natif `recovery_report_inspection.cpp` prend en charge les rapports d'évaluation Android et Windows, recontrôle les journaux et les enveloppes d'origine, lie les empreintes SHA-256 et refuse toute assertion de provenance physique ou d'autorisation de restauration. Les cas Python restants sont repris dans `test_recovery_journal.cpp`, notamment l'altération de l'adresse incertaine et du SHA journal, l'exigence d'un original BIN indépendant lors d'un rapport Windows avec comparaison, et le refus d'un nombre de secteurs falsifié. La suite native est ajoutée au lot CI Linux ; le module et l'ancienne classe de tests Python sont retirés.


## J1979 legacy : options CLI Python traduites et arrêt anticipé de découverte — 03/12/2026

- Le CLI Linux natif `--j1979-legacy` accepte maintenant `--budget SECONDES` avec une précision exacte au milliseconde, `--confirm-dedicated-adapter`, et `--source discover` pour déléguer la découverte read-only PID 00 à l'implémentation native existante, sans sélection implicite du premier ECU. `--j1979-legacy-discover` reconnaît également l'option explicite `--source discover`. Les anciens `--budget-ms` et `--confirm-physical-channel` sont maintenus. La validation de baud ELM se fait avant toute ouverture de port ou réservation du résultat, en accord avec les six valeurs permises par le Python historique.
- Le budget de découverte natif passe de 8 s par défaut à 15 s (comme le Python) et sa borne supérieure de 60 s à 600 s. Une réponse PID 00 absente ou malformée est désormais refusée **avant** la commande supplémentaire ATDPN. Aucun accès ECU n'est effectué en cas d'échec de l'analyse de ce premier message. La validation du protocole reste obligatoire pour les réponses valides.
- Les cas de régression sont ajoutés aux tests natifs déjà présents `test_j1979_legacy.cpp` et `test_j1979_cli_parse.sh`. Le module Python `j1979_legacy_cli.py` **reste présent** car les CLI historiques acceptent aussi le scan anonyme, non encore migré dans le nouveau CLI ; cette étape ne revendique pas le retrait de fichiers Python. Les fonctions USB Live n'ont pas été modifiées.


## Journal de programmation SQLite : retrait de la référence Python (03/12/2026)

Le module `programming_journal.py` et ses tests sont remplacés par `connectors/host/linux-native/src/programming_journal.cpp`, déjà capable de rouvrir le schéma SQLite de l'ancienne implémentation Python. Le moteur C++ conserve toutes les étapes `prepared → erase_intent → program_intent → verify_intent → verified → restart_intent → postcheck → completed`, le passage irréversible à `recovery_required` en cas de reprise interrompue, le refus des transitions obsolètes, la création exclusive et la persistance `synchronous=FULL`. La suite native `test-programming-journal` rejoint le CI Linux ; le journal ne commande ni flash ni écriture physique sur un calculateur. Pas de suppression USB Live.


## Sauvegardes hors ligne — retrait de la référence Python (03/12/2026)

Le moteur `offline_backup.cpp` reprend la création et vérification des bundles originaux, la preuve d'intégrité SHA-256, la publication exclusive du manifeste, le refus des liens symboliques, des attributs de provenance forgés et des tailles incohérentes. La comparaison de la seconde lecture est sécurisée pour une longueur plus courte **ou plus longue** avant toute lecture mémoire. La suite native `test-offline-backup` est ajoutée au CI Linux ; `backup.py` et `test_backup.py` sont retirés. Il s'agit d'une preuve d'intégrité de fichiers hors ligne, pas d'une authenticité de calculateur ni d'une autorisation d'écriture. Les fonctions USB Live restent disponibles.


## TLS 1.3 de découverte — migration de la référence Python (03/12/2026)

Le prototype `secure_transport.py` a son équivalent fonctionnel Linux C++20 dans `connector_tls_reference.cpp` et Windows C# dans `ConnectorTlsReference.cs`. La suite C++ `test-connector-tls-reference` génère des certificats de simulation éphémères et vérifie la négociation TLS 1.3, l'authentification mutuelle, l'ALPN, les empreintes SHA-256 explicitement autorisées, la révocation par changement de liste locale, les délais bornés et la fermeture des sockets non authentifiés. La référence Python et sa suite de tests sont retirées au profit de ce chemin natif ; les fonctions USB Live ne sont pas concernées. Ce test isolé ne prouve aucune authenticité matérielle ni aucune autorisation de programmation ECU.


## Mesures natives SAE J1979 — PID 55–58 (03/12/2026)

Le décodeur de mesures C++20 `j1979_measurement_decode` expose maintenant les quatre corrections carburant secondaires des sondes à oxygène (PID 55–58), déjà définies dans le module Python `j1979_drive_cycle.py` et dans `j1979_context.cpp`. Les mesures du premier octet sont disponibles via l'API existante ; le second octet reste indiqué comme banque haute non vérifiée sans contexte PID 1D du calculateur sélectionné. Les réponses Mode 02 restent dépendantes du contexte et de leur frame explicitement corrélée. Les tests `test-j1979-measurement` et `test-j1979-can` rejoignent le checkpoint CI hôte Linux, avec contrôle de la classification CAN (largeur valide/invalide et écho de frame Mode 02). Aucun changement des fonctions USB Live ni ajout de fichiers fonctionnels parallèles.


## Contrôle de suppression des points d'entrée Python — 03/12/2026

L'audit de migration échoue désormais explicitement en présence de déclarations `[project.scripts]` non reconnues, au lieu d'ignorer silencieusement les éventuelles commandes Python. Les imports de modules au niveau du paquet (`from camarodiagconnectors import ...` ou `from . import ...` dans le paquet) sont également contrôlés. Ces vérifications garantissent la cohérence des références avant suppression d'un module, **pas la parité des comportements natifs**. La validation groupée Debug cible le parseur legacy C++20 et les ponts hôtes ; l'acceptation finale reste bloquée tant que du Python subsiste.


## Normalisation des échos ELM327 legacy — 03/12/2026

Le lecteur natif C++20 ignore désormais correctement l'écho d'une commande hexadécimale saisie en minuscules lorsque l'ELM327 la renvoie en majuscules, éventuellement avec des espaces. L'attribution des réponses reste fondée sur les trames adressées, contrôlées par checksum et par source ECU ; aucun repli anonyme ni changement des fonctions USB Live. La suite C++20 `test-j1979-legacy` vérifie les cinq transports, et le checkpoint hôte Debug l'exécute explicitement avec les suites de scan et de décodage. La parité globale Python n'est pas revendiquée.


## Parité des états catégoriels J1979 — 03/12/2026

- Le rejeu réseau CAN valide désormais les réponses Mode 01 catégorielles avec le même décodeur que le scan natif. Il refuse une réponse tronquée ou invalide présentée comme RAW, sans modifier le classement PASSED/RAW des réponses valides ni interpréter ces états comme des mesures numériques.
- Les huit scénarios Python ont été consolidés dans les suites C++20 existantes. Quatre suites natives, le rejeu CLI réseau d’un rapport synthétique valide et le refus de sa variante tronquée passent sous Linux. Seul le fichier de tests Python est retiré ; le module d’exécution reste requis. Aucun changement USB Live.

## SAE J1979 legacy Mode 05/06 — portage de la suite Python (03/12/2026)

- Les assertions de l'ancien `test_j1979_legacy_monitor.py` sont reprises et étendues dans les tests C++20 existants `test_j1979_legacy_decoding.cpp` et `test_j1979_legacy_scan.cpp` : 10 TID Mode 05, seuils et unités, directions des limites Mode 06 sans UASID CAN, réponses malformées, plusieurs réponses sélectionnées, absence de résultat partiel sur lot corrompu, identité vérifiée et export JSON.
- **Validation native avant retrait** : run ciblé `47051866666`, jobs Linux **et** Windows réussis à la révision `37d13832e27a423e0ed103106480af1b64e73351`. L'ancien fichier de test Python est retiré ; le module métier `j1979_legacy_monitor.py` et ses consommateurs historiques restent tant que le raccordement complet des CLI J1979 legacy n'est pas terminé.
- Le rapport historique à nombres décimaux est lu par `cd::json::parse_report`, pas par le lecteur réservé aux entiers exacts. Aucun essai ECU ni acquisition live n'est revendiqué.

## Migration effective de la découverte USB — 03/12/2026 (PR #117)

- Vérification renforcée après retrait : `node tools/admin/verify-python-migration.cjs --check-references` détecte les imports relatifs Python et points d'entrée CLI déclarés manquants, indépendamment du contrôle strict final de zéro fichier. Ce contrôle est désormais inclus dans les tests ciblés du pont Linux et couvre également les appels résiduels à un module supprimé.

- Les quatre anciens modules Python de découverte (`__main__.py`, `protocol.py`, `binary_discovery.py`, `framing.py`) et leurs quatre suites Python ont été remplacés par les clients natifs existants sur Linux C++20 et Android Kotlin, et par l'extension du client Windows C# (`AsciiDiscovery` et `PrototypeDiscoveryCli`). Le point d'entrée `camarodiagconnectors` n'est plus publié dans `pyproject.toml`. Les quatre commandes Python restantes sont conservées pour les lots non terminés.
- Le CLI Windows accepte désormais `--help`, `--list-ports`, `--port COM5 ping|caps|status|verify`, `--port COM5 verify --binary` et l'ancienne forme binaire `--port COM5`. L'énumération Windows n'attribue pas de VID/PID ou nom de périphérique non vérifiés. Le CLI Linux conserve `discover-connector`, la découverte ASCII et le binaire explicite.
- **Validation sur le code avant retrait** : workflow Debug hôte `47050568519` réussi pour les deux jobs Linux et Windows. Compilation WindowsDiscovery et ses autotests de découverte ASCII/binaire, tests Linux `test-connector-discovery`, compilation et scénarios J1979/legacy. Les réponses USB sont simulées ; aucune recette ESP32-S3 ni physique n'est revendiquée.
- Aucun module J1979, DoIP ou USB Live n'a été supprimé. **Après portage des tests legacy Mode 05/06** : **50 fichiers Python** (30 modules et 20 tests), dont **28 J1979**, et **4 commandes console Python**. La clôture globale reste bloquée jusqu'à suppression et validation des autres composants.


## Migration des checkpoints CDJ/1 — 03/12/2026

- `inspect-checkpoint`, `inspect-checkpoint-history` et `verify-checkpoint-report` sont désormais servis uniquement par `camarodiag-native`. Le CLI Python transitoire conserve les quatre commandes Recovery, mais ne contient plus de route CDJ/1.
- Cinq inspections comparées au CLI Python (état préparé, effacement en attente, corruption, abandon, intervention nécessaire) donnent les mêmes JSON. Le pont Linux rejoue un rapport historique Python et conserve la compatibilité des rapports Windows. Le code 8 signale une disposition non sûre, même si le rapport importé correspond aux octets originaux.
- Validation groupée : suite CDJ/1, bloc CLI hors ligne et 17 tests Python Recovery Bundle. Deux fichiers Python retirés : **59 fichiers restent**, dont **29 J1979**. Aucun changement USB Live.

## Compatibilité des historiques Recovery — 03/12/2026

- `camarodiag-native verify-recovery-history-report` accepte désormais l’identifiant mal orthographié réellement émis par l’ancien CLI Python. Le rejeu conserve le nom de schéma lu et l’empreinte du fichier original. Seul cet identifiant est normalisé avant comparaison ; les différences de résultats, d’empreintes ou d’autorisation entraînent toujours un refus.
- La suite Recovery C++20 passe. Deux historiques synthétiques générés par le CLI Python (Android et Windows) ont été relus par le binaire Linux : résultats identiques hors identifiant de schéma ; les mêmes historiques falsifiés sont rejetés. Le CLI Linux écrit toujours l’identifiant canonique. Aucune interaction avec un calculateur.
- Aucun retrait Python dans ce lot : **61 fichiers**, dont **29 J1979**. Le portage complet du CLI Recovery et CDJ/1 reste à valider avant retrait.

## Migration des commandes hors ligne — 03/12/2026

- `backup`, `verify`, `verify-doip` et `plan` sont servis uniquement par `camarodiag-native`. Les quatre allers-retours de parité comparés au CLI Python correspondent en JSON, ainsi que les octets des sauvegardes et simulations. Les formats restent lisibles entre les deux versions.
- Le planificateur Python `memory.py` et ses tests sont retirés. Les cas EEPROM et NOR restent dans la suite native existante ; le CLI couvre maintenant le secteur NOR entier, la protection d’un voisin et la conservation de l’entrée. `backup.py` reste comme référence pour les tests de panne d’écriture. Le CLI Python transitoire ne conserve que les commandes Recovery et CDJ/1.
- Validation locale ciblée : trois suites C++20, bloc CLI hors ligne et suites Python DoIP/backup restantes. Les 8 échecs et 3 erreurs de la suite Python Recovery préexistaient sur le commit parent ; résultats identiques après le lot. Inventaire : **61 fichiers Python**, dont **29 liés à J1979** ; aucun changement USB Live.

## Portage des régressions Mode 09 — 03/12/2026

- Les numéros de série acceptés par le pont Linux passent par le même décodeur C++20 pour CAN et legacy. Le chemin legacy vérifie encore l’ordre, la complétude et les octets de remplissage du transport avant le décodage.
- Quatre suites ciblées Linux et deux scénarios CLI hors ligne valident notamment les compteurs IPT non signés, les fragments non corrélés et le refus des réponses tronquées. Les quatre tests Python de référence passent avant retrait du fichier de tests.
- Inventaire : **64 fichiers Python**, dont **17 modules et 12 tests J1979**. Le module Python reste nécessaire à ses appelants historiques ; aucun changement USB Live.

## Portage des régressions CAN Mode 06 — 03/12/2026

- Le décodeur natif applique la borne historique de 4095 octets. Les tests C++20 reprennent les 79 identifiants exacts, les échelles signées, les limites, les TID répétés et les valeurs brutes sans verdict. Le scénario de campagne multi-MID a été sorti de la lambda d’échange, où il empêchait le test de compiler.
- Validation locale groupée : trois binaires ciblés, six scénarios hors ligne avec `--inspect-j1979-mode06-tests` et les quatre tests historiques Python de référence. Le module d’exécution reste en place, ainsi que les points d’entrée et l’USB Live.
- Inventaire : **65 fichiers Python** (36 modules, 29 tests), dont **17 modules et 13 tests J1979**.

## Portage des régressions d’échelle J1979 — 03/12/2026

- Les neuf scénarios de `test_j1979_scaling_context.py` passent sur la référence historique et sont couverts par le test C++20 `test-j1979-context` : plages ECU, courant signé, inventaire incomplet, configurations absentes ou invalides, doublons, corrélation Mode 02, séparation des sources et conservation des octets bruts. Le fichier de tests Python correspondant est retiré, pas le module Python ni ses appelants.
- Le même contexte natif est exporté dans les rapports historiques Linux LLR/1 et LJ/1 après rejeu, sans interpréter un autre ECU ni attribuer des valeurs non vérifiées. Les fonctions USB Live ne sont pas modifiées.
- Inventaire après ce lot : **66 fichiers Python** (36 modules, 30 tests), dont **17 modules et 14 tests J1979**. Les cinq points d’entrée Python restent en place. La clôture n’est pas acquise.

## Audit reproductible de migration — 02/12/2026 (PR #117)

Inventaire Git suivi sur `6221e6fcea518b31a590b842af46887c33295670` : **67 fichiers Python** dans le dépôt, dont **36 modules applicatifs** (17 J1979, 19 autres) et **31 tests** (15 J1979, 16 autres). Le fichier `connectors/host/python/pyproject.toml` déclare encore **5 points d'entrée console Python**, y compris J1979 et J1979 legacy. Ces fichiers ne sont pas présumés remplacés simplement parce que des moteurs C++20, Kotlin ou C# similaires existent.

- Inventaire vérifiable : `node tools/admin/verify-python-migration.cjs --json` ; tests du vérificateur : `node --test tools/admin/verify-python-migration.test.cjs`.
- Clôture stricte : `node tools/admin/verify-python-migration.cjs --strict` doit refuser tant qu'il subsiste des fichiers `.py` suivis ou des points d'entrée Python déclarés. Cette vérification est intégrée uniquement au **gate de validation finale volontaire** de la PR ; elle ne lance pas prématurément ce gate.
- **Portée limitée** : zéro fichier Python et zéro point d'entrée sont nécessaires mais insuffisants pour attester la parité. Les appels applicatifs, les transports USB Live, CAN et legacy, les opérations Mode 01/02/03/04/06/07/08/09/0A, les fonctions GM/Chevrolet documentées, les schémas historiques, les cas d'erreur, les suites Android/Windows/Linux et les essais matériels restent à rapprocher fonction par fonction.
- Les tests Android ciblés et les tests Debug hôtes sont déclenchés séparément ; un job « skipped » ou un contrôle de checkpoint seul ne vaut jamais exécution des tests.


Directive utilisateur : **supprimer tout Python du projet livré**, sans réécrire les composants natifs existants pour changer de langage. Le C++ ESP32 est conservé. Les scripts Python restent transitoirement en dépôt tant que le remplacement natif de leurs capacités n'est pas complet et validé : ne pas provoquer de régression par suppression prématurée.

## Critère de clôture J1979 — décision du 30/11/2026

Le propriétaire précise que **la totalité du Python SAE J1979 doit disparaître avant la clôture du protocole**, y compris ses tests et commandes. Le portage est une exigence de livraison J1979 et non une tâche reportée à la migration générale. Les anciens formats de rapports et captures restent lisibles. Aucun nouveau wrapper Python n'est autorisé. Les modules indépendants des autres protocoles restent hors de ce lot.

Inventaire initial du HEAD `997416cab1f5de672c48120759c3865889c6b603` : 56 modules `j1979*.py` sous `connectors/host/python/camarodiagconnectors`, 37 fichiers de tests `test_j1979*.py` sous `connectors/host/python/tests` et 16 points d'entrée J1979 sous `pyproject.toml`. Les fichiers génériques, références CI et scripts restent à recenser. Ces fichiers restent des références temporaires de portage, pas des livrables à conserver à la clôture. Les équivalences fonctionnelles ne sont pas encore validées.

## Séquencement prioritaire (28/11/2026)

Clôturer SAE J1979 avec ses seules migrations indispensables, puis publier l'APK signée v2.0.47 avant la migration générale de tout le Python et C restant. La finalisation des autres protocoles et de la PR #117 vient ensuite. Voir l'ordre obligatoire en tête de `AGENTS.md`. Les anciennes mentions d'une migration par chantier n'autorisent pas à différer la release 47 au profit d'une migration générale.

## Cibles techniques

| Plateforme | Implémentation native à privilégier |
|---|---|
| Android | Kotlin exclusivement, code métier et UI Compose existants ; migrer les sources Java internes |
| Windows | C# exclusivement (.NET), pont J2534 et interface existants |
| Linux ARM/x64 | **C++20 exclusivement** pour le développement natif, avec migration progressive des anciens fichiers C, paquet .deb sans interpréteur |
| Firmware ESP32-S3 | **C++ existant** (ESP-IDF/Arduino/PlatformIO) ; aucun nouveau moteur de protocole en C |
| STM32G4 | C/C++ de son firmware et de ses pilotes, selon les modules existants |

## SAE J1979 : migration en cours dans la PR #117

Les implémentations Python comprennent des commandes et bibliothèques pour : découverte et inventaire CAN, DTC/VIN et Mode 01/02, trames figées et rapports CF/1, capture CL/1 CU/3 et Mode 01 live, anciennes liaisons J1850/K-Line, catalogues et échelles, surveillance, effacement Mode 04, EVAP Mode 08, opérations mutatrices distinctes, maintenance/journaux et preuves. Le pont Linux en migration **C++20** couvre **une partie seulement** des lectures CAN, du rejeu CF/1 et CL/1 et des captures CU/2 et CU/3. La reprise Android Kotlin et Windows C# est également partielle. Ne pas annoncer la parité globale avant comparaison fonctionnalité par fonctionnalité et validation finale.

Les modules Python hors SAE J1979 (DoIP, mémoire, découverte générique, récupération, transport sécurisé et journal de programmation) ne seront pas arbitrairement mélangés dans le chantier J1979 : prévoir leur migration native dans les chantiers associés **après** clôture du protocole actif, sans effacer leurs contrats encore nécessaires.

## Conditions de suppression définitive du Python

1. Pour chaque commande Python et chacune de ses fonctions métier, identifier au moins un appelant natif équivalent dans le produit réellement distribué ; vérifier arguments, portée ECU, réponses et modes d'échec.
2. Raccorder les tests et recettes au code natif, conserver l'intégrité des preuves et rapports, maintenir les services autorisés et refuser les fonctions non qualifiées sans inventer de prise en charge.
3. Supprimer les routes encore câblées vers Python, les entrées `pyproject.toml`, dépendances `pyserial`, invocations CI, scripts et fichiers `.py` correspondants, uniquement après parité attestée.
4. Exécuter **le gate unique de fin de protocole** après développement complet, corriger ses échecs, puis générer l'APK Release signée et vérifiée suivant le processus v2.0.46. Ne pas annoncer d'APK compilée ou de protocole terminé avant la preuve.

## Correction de portée effectuée

Les nouveaux fichiers ISO-TP `connectors/firmware/shared/j1979_isotp_native_c.{c,h}` et l'inclusion provisoire `connectors/firmware/esp32s3/src/j1979_native_c.c` ne faisaient que dupliquer un moteur embarqué C++ existant. Ils sont retirés. Le pont Linux a migré ses sources `main` et `cf1_usb` et les sept tests C vers C++20 (SHA `170d8af5836146358c5c455a3e6a13b40d42268d`, non compilé à ce stade) ; le firmware ESP32 conserve les classes C++ existantes. Aucun développement Python nouveau n'est autorisé.

## Lot 27/11/2026 — Android / Linux

SHA code : `2f466499f6e0b3a2e9b506b4dd5675cc7291f77b`. Authentification et transports CU/1–CU/5, OTG et rejeu CL/1 portés en Kotlin ; le pont Linux C++20 couvre désormais une partie des échelles ECU et des moniteurs/corrections carburant Python, avec tests non exécutés. Les 128 fichiers Python recensés restent présents : parité du rejeu, CLI, rapports et fonctionnalités non achevée. Il reste également des sources et tests Java Android et les 19 fichiers C du noyau MPC5566. Aucun de ces composants ne doit être supprimé avant remplacement effectif et validation. Aucun gate ou APK dans ce lot.


## Reprise PR117 — lot natif CJ/1 et CM/1 (27/11/2026)

- Base du lot : `62c8ac6b6eb58b29e9eb80313e90ee4dca1e82ed`. Sept commits de code, 18 fichiers, +2086/-882 lignes, jusqu'à `ab25a62b0d2b318d3d62c54ab1fd10e10625341d`. Aucun build/test lancé et aucune validation revendiquée.
- Android : rejeu CJ/1, journal CM/1, découverte binaire et adaptateur USB désormais en Kotlin. Il ne reste que cinq fichiers Java de tests, à migrer sans perdre les assertions.
- Linux C++20 : inspection et vérification CM/1 (complet et préfixe déchiré), SHA-256, rapports et régressions synthétiques ; inspection CJ/1 et validation de l'ordre, CRC, compteurs, flags, services en lecture et rapports partiels. Les tests sont intégrés au Makefile, pas exécutés.
- Reste : CU/1 et parité des données dérivées du rapport Python CJ/1, autres fonctions Python et migration des 19 fichiers C MPC5566 selon contraintes de cible. Le corpus Python reste présent (128 fichiers) comme référence jusqu'à parité démontrée. Ne pas le supprimer par simple renommage.
- Protocole SAE J1979 toujours ouvert ; aucun passage à C6 ni aux autres protocoles. Référence normative J1979DA_202607 toujours non disponible, qualification physique encore à établir. Aucun checkpoint intermédiaire. APK v2.0.47 (versionCode 64) non produite : poursuivre jusqu'à clôture réelle, gate final unique, puis production et vérification de l'APK signée selon la procédure de v2.0.46. PR non fusionnée.


## Reprise du lot natif — 27/11/2026

SHA code : `d4b042da2f48991c48a2846b55d5899483420b1d`. Le scan legacy LSR/1, la maintenance fonctionnelle legacy, la découverte CAN et les campagnes physiques multi-ECU, ainsi que les catalogues locaux et leurs projections CL/1, CF/1 et LLR/1 disposent maintenant de chemins C++20 et de tests de régression écrits. Les schémas et la compatibilité historique restent à rapprocher. Le journal de maintenance et son intention sont persistés et relus avant commande ; la persistance des captures de lecture n'est pas encore incrémentale. Pas de validation exécutée, pas de suppression du corpus Python ni du noyau C MPC5566, pas de release APK.

## Reprise 28/11/2026 — ELM CAN et inspection maintenance

SHA code `c0ece3575a372c0ab12d83f499b78b1ed47fc033`. Journal EJR/1 progressif, capture et rejeu ECP/1 scan/live, inspection native des rapports de maintenance legacy (baseline et intent), portage des schémas historiques CAN Mode 04/08 SocketCAN/Android/J2534 et tests écrits. Les autres exports historiques, les appels produits, les outils Python hors J1979 et les sources C MPC5566 restent à migrer/valider. Ne pas déclarer de parité globale ni de clôture de protocole. Aucun test/build/release exécuté.

## Retrait progressif J1979 — capture CJ/1 (30/11/2026)

- `j1979_campaign_capture_cli.py` et son point d'entrée de distribution retirés : remplacement par `export-j1979-capture` / `--j1979-capture` dans les exécutables Linux C++20 et Windows C#, avec les mêmes arguments déclaratifs, VIN normalisé, export JSON exclusif et code de sortie distinct pour capture incomplète ou VIN différent.
- Les tests CLI de création exclusive, labels, VIN et provenance sont portés vers `test_j1979_cli_parse.sh` (fixture C++20 existante) et `J1979UsbSelfTests.cs`. Le moteur C# de décodage CJ/1 est partagé entre lecture USB et fichiers hors ligne. Les tests de décodage Python restent temporairement présents pour la comparaison avec le moteur natif; seule la commande autonome de conversion est retirée ici.
- Après ce retrait, 55 modules Python J1979, 37 fichiers de tests et 15 points d'entrée spécifiques restent dans le périmètre initial. La suppression est un portage statique documenté, pas une validation exécutée ; le gate de clôture devra vérifier les deux hôtes. Aucun test ou build déclenché dans ce lot.

## Retrait du CLI réseau CAN (30/11/2026)

- `j1979_can_network_cli.py` et son point d'entrée de distribution retirés au profit de `camarodiag-native --j1979-network`. Le moteur C++20 réutilise la découverte canonique, les scans physiques bornés, les rapports et la réservation de preuve existants. Les noms d'options historiques sont admis; la découverte VIN brute nécessite le choix explicite `--discover-vin` et l'accord interactif reste requis.
- Les tests CLI de sélection invalide, doublons, portée, budget et destination exclusive sont portés vers `test_j1979_cli_parse.sh` (test TTY de réservation si `script` est disponible). Les tests de moteur et d'inspection Python restent pour l'instant : `j1979_network_inspection.py` importe encore `j1979_can_network.py`. Ne pas supprimer ce moteur avant retrait de cette dépendance.
- Les rapports natifs conservent les labels d'acquisition (interface, fenêtre, budget et heures UTC), séparés du rejeu des trames; `verify-network` relit aussi les anciens rapports. Les compteurs du périmètre initial sont désormais 54 modules, 37 fichiers de tests, 14 points d'entrée CLI. Portage statique; aucune validation intermédiaire.

## Retrait du moteur et de l'inspection réseau Python (30/11/2026)

- `j1979_can_network.py`, `j1979_network_inspection.py` et leurs deux fichiers de tests spécifiques sont retirés après le portage des cas de régression vers les suites C++20 existantes. L'inspection réseau est prise en charge par `camarodiag-native verify-network` (fichiers natifs Linux et historiques Python, Android, J2534). Le CLI générique Python conserve ses autres sous-commandes, sans import de l'inspecteur réseau retiré.
- Les deux fonctions de comparaison encore utilisées par l'inspecteur legacy sont **déplacées sans changement fonctionnel** vers cet inspecteur, sans conserver un module réseau artificiel ni introduire un nouveau fichier. Elles disparaîtront à la migration du legacy. Les tests natifs couvrent les trames mal formées, les sélections et DTC distincts par ECU, les rapports historiques altérés, le VIN, l'export de preuve exclusif et la conservation des données d'origine. Le lecteur hors ligne réseau directement sous Windows reste à harmoniser ; à ce stade le lecteur Linux traite également les fichiers J2534.
- Périmètre initial restant : **52 modules J1979 Python, 35 fichiers de tests Python, 14 points d'entrée spécifiques**. Aucun build ou test déclenché. La suppression est un portage statique, à valider au gate de clôture. Les nouveaux schémas natifs ne sont pas présentés comme une compatibilité JSON octet à octet avec les anciens rapports ; le rejeu historique reste pris en charge.

## Retrait de l'inspection CJ/1 Python (30/11/2026)

- `j1979_capture_inspection.py` et `test_j1979_capture_inspection.py` retirés ; le vérificateur C++20 `camarodiag-native verify-j1979-capture --capture CAPTURE --report REPORT --output PROOF [--vin VIN]` est l'entrée distribuée. Les rapports historiques Python, Android et Windows sont acceptés par le vérificateur natif, avec les mêmes arguments et un résultat JSON imprimé après persistance exclusive.
- Les cas de rapports modifiés (type, champs, ordre, dérivés), identité Android, préfixes tronqués, annulation et refus de provenance ont été transférés dans la suite CJ/1 existante. Les tests CLI réutilisent son générateur synthétique et couvrent les destinations déjà existantes, l'alias des entrées, les JSON invalides et le VIN indépendant. Aucun nouveau fichier ni moteur.
- Restent **51 modules Python J1979, 34 fichiers de tests, 14 points d'entrée spécifiques**. La bibliothèque `j1979_campaign_evidence.py` reste requise par d'autres modules Python encore en cours de portage. La recette de vérification s'exécute actuellement dans le pont Linux et non dans le pont Windows. Aucun build/test exécuté dans ce lot ; parité finale non revendiquée.

## Retrait de l'inspection de découverte legacy Python (30/11/2026)

- `j1979_legacy_discovery_inspection.py` et son fichier de tests supprimés. Les commandes `verify-legacy-discovery` et `compare-legacy-discovery-scan` sont conservées dans l'exécutable C++20 avec les paramètres historiques. Le portage réutilise le lecteur de découverte et le moteur de scan historique existants pour J1850 PWM/VPW, ISO 9141 et KWP2000 lent/rapide.
- Cas de régression transférés : cinq transports, réponses positives, conflits et NRC, intégrité des trames, protocole discordant, sélection non éligible, changement du bitmap, liens et écrasements refusés, preuves JSON sur stdout. La comparaison de deux rapports nécessite des entrées distinctes ; les entrées natives LSR/1 demeurent prises en charge indépendamment.
- Restent **50 modules Python J1979, 33 fichiers de tests, 14 points d'entrée spécifiques**. `j1979_legacy_discovery.py` reste provisoirement présent car il fournit encore les fonctions utilisées par les campagnes legacy Python. Aucun build ou test exécuté dans ce lot ; la recette de rejeu sur Windows reste à harmoniser.

## Retrait de l'inspection binaire/JSON CF/1 Python (30/11/2026)

- `j1979_freeze_native_inspection.py` et la sous-commande Python générique `verify-native-freeze` sont retirées. Remplacement : `camarodiag-native verify-native-freeze --capture CAPTURE.cf --report HOST.json --output PROOF.json [--vin VIN]`. Le moteur C++20 existant recalcule le plan, les observations, les états terminaux, les résultats et les empreintes des fichiers. La sortie standard contient désormais le même JSON que le fichier publié, y compris pour un résultat cohérent mais non vérifié (code 2).
- Les cas de falsification du rapport, de la mesure et de l'identité, les revendications de provenance, l'absence de résumé/résultat et la déclaration de session ont été transférés dans `test_cf1.cpp`. Le test CLI réutilise la fixture C++ existante et vérifie la publication exclusive, les alias, les liens, le VIN, les empreintes et la préservation des sources. Le Makefile raccorde ces tests au gate natif existant.
- Restent **49 modules Python J1979, 33 fichiers de tests, 14 points d'entrée spécifiques** selon le périmètre initial. Le fichier Python `test_j1979_freeze_native.py` reste requis pour les autres fonctions CF/1/CU/2 non encore retirées ; seule l'inspection binaire/JSON y a été supprimée. Aucun nouveau fichier ni moteur. Aucun build ou test exécuté dans ce lot ; la recherche de références sur l'ensemble de la branche et la parité finale restent à confirmer au gate. La PR demeure ouverte.

## Retrait de l'inspection Mode 02 legacy Python (30/11/2026)

- `j1979_legacy_freeze_inspection.py` et la sous-commande Python `verify-legacy-freeze` sont retirées au profit de `camarodiag-native verify-legacy-freeze --report HOST.json --output PROOF.json [--vin VIN]`. Le moteur C++20 préexistant réinterprète les en-têtes J1850 PWM/VPW, ISO 9141 et KWP2000 lent/rapide, recompose le VIN, corrèle chaque échange au plan et distingue les trames ELM avec checksum des trames J2534 gérées par le pilote.
- Corrections du contrat CLI : JSON imprimé après publication exclusive ; code 2 en cas de campagne Mode 02 cohérente mais non stable (CAN et legacy). Le rejeu legacy exige un inventaire ordonné des sources, les champs des trames ELM et la déclaration du probe série ; le probe accepte l'écho en minuscules.
- Tests ajoutés au moteur existant pour 5 variantes × 3 formats hôtes, en-têtes falsifiés, sources multiples, VIN, annulation et refus de provenance ; tests CLI de code retour, empreinte, liens, alias de sortie et non-écrasement. Le fichier Python d'acquisition conserve ses tests spécifiques, sans import de l'inspecteur. Aucun nouveau fichier ni moteur.
- Restent **48 modules Python J1979, 33 fichiers de tests, 14 points d'entrée spécifiques** selon l'inventaire initial. Le moteur commun Python `j1979_freeze_inspection.py` reste requis par les autres fonctionnalités. Aucun build/test exécuté ; les références résiduelles et les tests devront être contrôlés sur la branche complète au gate unique. La PR demeure ouverte.

## Retrait de l'inspection maintenance CAN Python (30/11/2026)

- `j1979_can_mutation_inspection.py` et `test_j1979_can_mutation_inspection.py` retirés ; la sous-commande `verify-can-mutation` est disponible dans le pont Linux C++20, avec les mêmes arguments `--report`, `--baseline` facultatif, `--vin` facultatif et `--output`. Aucun accès ECU dans ce parcours.
- Le vérificateur de maintenance conserve la preuve JSON et la restitue sur stdout après création exclusive. Le code retour 7 signale une référence avant opération manquante lorsque celle-ci était nécessaire, y compris pour le vérificateur legacy commun. Un fichier de référence explicitement fourni mais vide est refusé. Contrôles supplémentaires des champs de réponse, erreurs vides, ambiguïtés de nommage et revendications de provenance dans les références intégrées.
- Les tests existants C++20 couvrent désormais aussi le readback partiel (DTC inconnus distincts des listes vides), le DTC permanent, les modifications de portée, la répétition de commande, les références intégrées falsifiées, le VIN, les empreintes des deux sources et le refus d'écrasement. Le script de test CLI réutilise la fixture C++ existante ; aucun nouveau fichier. Les mécanismes de maintenance physiques ne sont pas modifiés par ce lot.
- Restent **47 modules Python J1979, 32 fichiers de tests, 14 points d'entrée spécifiques** selon l'inventaire initial. Aucun build ni test exécuté dans ce lot ; la recherche exhaustive des appels résiduels et la parité réelle restent à vérifier au gate. La PR demeure ouverte.

## Retrait de l'inspection maintenance legacy Python (30/11/2026)

- `j1979_mutation_inspection.py` et `test_j1979_mutation_inspection.py` retirés ; le pont Linux C++20 conserve `verify-legacy-mutation --report HOST.json [--baseline BASE.json] [--vin VIN] --output PROOF.json`. La vérification est exclusivement hors ligne ; aucune commande de maintenance n'est transmise par cet inspecteur.
- Les contrôles natifs refusent désormais les affirmations non justifiées de consentement, de persistance et de vérification du protocole, les métadonnées de référence intégrée contradictoires, les mélanges de preuves série et J2534 et les champs ELM supplémentaires. Le nombre de trames est explicitement borné.
- Les tests existants sont étendus aux enveloppes Android et J2534 pour les cinq variantes, au changement de périmètre après sauvegarde, à l'échec de sauvegarde, aux DTC permanents et aux données altérées. Le CLI réutilise la fixture C++ existante pour vérifier les empreintes, les codes de retour et la protection des sources.
- Restent **46 modules Python J1979, 31 fichiers de tests, 14 points d'entrée spécifiques** selon l'inventaire initial. Aucun nouveau fichier. Aucun build ou test lancé ; la recherche exhaustive des appels résiduels et la parité réelle restent à vérifier au gate. La PR demeure ouverte.

## Retrait de l'inspection Mode 02 CAN Python (30/11/2026)

- `j1979_freeze_inspection.py` et `test_j1979_freeze_cross_host.py` retirés ; le pont Linux C++20 conserve `verify-freeze --report HOST.json [--vin VIN] --output PROOF.json`. Le moteur existant rejoue les observations et vérifie les données SocketCAN, J2534 et Android ELM ISO-TP, sans transmission vers le véhicule.
- Le rejeu natif contrôle la forme des identifiants CAN et rejette une cause de transport vide. Les tests ajoutés couvrent CAN 29 bits, en-têtes ELM groupés ou séparés, profil discordant, séquences ISO-TP incomplètes ou dupliquées, ordre des échanges, valeurs booléennes falsifiées, identité indépendante, erreur de fermeture et conservation des preuves originales. La fixture de test CLI existante est réutilisée pour le contrôle du statut négatif 2 et du SHA-256.
- Les tests d'acquisition Python restent présents. La constante de taille maximale des rapports CF/1 encore utilisée est déplacée dans son CLI ; les fonctions partagées de décodage ELM de `j1979_freeze_elm.py` restent provisoirement utilisées par `j1979_live_inspection.py`, mais la fonction spécifique de vérification Mode 02 est retirée.
- Restent **45 modules Python J1979, 30 fichiers de tests, 14 points d'entrée spécifiques** selon l'inventaire précédent. Aucun nouveau fichier. Aucun build ou test exécuté dans ce lot ; la recherche de références sur toute la branche et le gate final restent nécessaires. La PR demeure ouverte.

## Migration des commandes d'inspection live et du comparateur historique (30/11/2026)

- Les commandes Python `verify-live` et `compare-live` de `offline_cli.py` sont retirées au profit du pont Linux C++20. Les arguments historiques restent disponibles côté natif. Le comparateur écrit exclusivement une nouvelle preuve, réexamine les fichiers sources et restitue le JSON sur stdout après publication.
- Le rejeu legacy natif impose les requêtes canoniques, limite chaque transcript à 32768 caractères, accepte les échos ATDPN en minuscules et distingue les statuts positifs des refus pour l'admission VIN.
- Les tests existants couvrent désormais les enveloppes ambiguës, les alias contradictoires, les transcripts legacy altérés, le rejeu des rapports de température multicanal et de correction carburant par banc, les canaux absents (jamais convertis en zéro) et les preuves CLI sans alignement temporel, sans verdict diagnostic ni écrasement des originaux. Les deux tests Python de comparaison et la fonction `compare_files` sont retirés.
- **L'inspecteur Python `j1979_live_inspection.py` n'est pas encore supprimé** : le CLI de catalogue `j1979_catalogue_cli.py` utilise `inspect`, `_unwrap` et `MAX_REPORT_BYTES` ; l'inspecteur legacy réutilise les helpers JSON. Les tests Python associés et le décodeur ELM partagé restent donc en place jusqu'à migration de ces consommateurs. La prochaine étape est de terminer la projection catalogue native puis de retirer les dépendances résiduelles, sans créer de nouveau module.
- Inventaire de fichiers inchangé : **45 modules Python J1979, 30 fichiers de tests, 14 points d'entrée spécifiques** selon le décompte précédent (les deux sous-commandes génériques ne sont pas des points d'entrée distincts). Aucun nouveau fichier. Aucun build ni test exécuté dans ce lot ; la couverture ajoutée n'est pas encore validée. La PR demeure ouverte.

## Migration du catalogue PID historique et des inventaires (30/11/2026)

- Les commandes `inspect-catalogue`, `inspect-freeze-catalogue`, `project-live`, `verify-projection` et `verify-local-projection` sont désormais prises en charge par `camarodiag-native` avec leurs options historiques. Les deux inventaires réutilisent le parseur natif et la vérification du document de référence. Les commandes historiques de projection réutilisent le moteur natif de rejeu live, le moteur de calcul rationnel exact et le sérialiseur de signaux existants.
- La compatibilité d'archives v1 conserve les deux schémas JSON historiques, la portée déclarée par le rapport et le VIN indépendant, les indicateurs de rejeu d'origine ainsi que les absences, énumérations, largeurs incorrectes et valeurs rationnelles exactes. La comparaison structurelle de chaque champ accepte uniquement les différences de présentation du JSON ; les doublons de clés, falsifications, changements d'identité et d'empreintes sont refusés. Les sources sont relues avant publication et ne sont jamais écrasées.
- Le mode archive v1 reste distinct des preuves Linux actuelles à portée CAN/legacy explicitement indépendante. Il conserve les observations partielles telles que les anciens exports les représentaient, sans promouvoir la complétude, l'authenticité ou la vérification physique et sans permettre de les réétiqueter comme preuves natives ou CSV. Une annulation de l'hôte Windows est conservée même si le résultat interne est complet.
- Les cinq sous-commandes correspondantes et le rejeu de rapport live sont retirés de `j1979_catalogue_cli.py` ; les tests historiques multiplateformes sont portés vers les suites C++20 existantes. Les tests ajoutés couvrent notamment le rapport encapsulé annulé, les schémas historiques et locaux, la fraction signée -1/6, les signaux absents ou indisponibles, les définitions manquantes, les largeurs incompatibles, les empreintes et le refus d'écrasement. Aucun nouveau fichier.
- Le CLI Python de catalogue ne dépend plus de `j1979_live_inspection.py`. Il conserve provisoirement les quatre commandes de projection/vérification d'archives binaires CL/1 et CF/1 : les schémas historiques doivent encore être rapprochés des exports natifs. L'inspecteur live Python demeure utilisé par des tests et par les helpers de l'inspection legacy ; ne pas le supprimer avant leur portage. La suppression de son décodeur ELM partagé dépend de ce travail.
- Inventaire de fichiers inchangé : **45 modules Python J1979, 30 fichiers de tests, 14 points d'entrée spécifiques** selon le décompte précédent. Les cinq sous-commandes ne sont pas cinq points d'entrée de distribution distincts. Aucun build ou test exécuté dans ce lot ; la parité et les références résiduelles restent à vérifier au gate final. La PR demeure ouverte.

## Retrait du catalogue PID Python et compatibilité CL/1–CF/1 (30/11/2026)

- Les quatre dernières commandes de catalogue `project-native-live`, `verify-native-projection`, `project-native-freeze` et `verify-native-freeze-projection` utilisent désormais le pont Linux C++20. Les options historiques `--catalogue --reference --reference-sha256 --capture --vin` et `--output` ou `--projection` sont conservées ; l'ancien chemin natif `project-native-live --report ...` reste distinct. Le code de refus reste 2. La vérification JSON historique compare les champs et publie le résultat sur stdout.
- Les archives CL/1 réutilisent le parseur natif et la sélection des observations admises ; CF/1 réutilise le rejeu applicatif existant pour conserver les statuts historiques, les DTC déclencheurs, les trames visitées ou non, la complétude d'inventaire et les ensembles de couverture. Les définitions PID par freeze frame sont distinctes et les valeurs restent rationnelles exactes. Les projections CF/1 ne produisent pas de valeurs interprétées en cas d'identité finale non confirmée ou de déclencheur instable. Pour CL/1, le mode archive conserve le comportement de l'ancien export même si l'identité finale manque ; il reste séparé des preuves natives actuelles, ne prétend pas authentifier le véhicule et n'est pas exportable en CSV natif.
- Les tests CLI synthétiques CL/1 et CF/1 couvrent les captures valides, tronquées, les délais, la largeur incompatible, les changements de VIN et de DTC, les multiples frames, les inventaires incomplets et les frames non visitées, les falsifications et le refus d'écrasement. Les tests de schéma sont enrichis ; le test Python restant de l'enveloppe d'acquisition brute est déplacé dans le fichier de tests live existant pour être porté lors de ce chantier.
- Suppression de `j1979_catalogue_cli.py`, `j1979_catalogue.py`, `j1979_freeze_catalogue.py`, `test_j1979_catalogue.py`, `test_j1979_freeze_catalogue.py` et du point d'entrée `camarodiagconnectors-j1979-catalogue` du pyproject. Aucun nouveau fichier. Les consommateurs directs connus et les workflows principaux ont été examinés ; les références exhaustives de la branche et les anciennes instructions documentaires restent à réconcilier.
- Inventaire recalculé à partir du décompte précédent : **42 modules Python J1979, 28 fichiers de tests, 13 points d'entrée spécifiques** (les 13 points d'entrée sont également constatés dans pyproject.toml). Le prochain chantier est l'inspection legacy et ses helpers partagés avec l'inspecteur live, puis le décodeur ELM résiduel. Aucun build ni test exécuté dans ce lot ; la parité réelle reste à vérifier au gate final. La PR demeure ouverte.

## Retrait des inspecteurs legacy et live Python (30/11/2026)

- Le rejeu natif des rapports legacy à source sélectionnée conserve désormais également le format historique plat de `verify-legacy` (schéma v1, VIN, protocole, source, réponses normalisées, inventaires dans l'ordre d'observation et résumés recalculés). Le format de preuve Linux existant reste disponible dans son chemin natif distinct.
- Les contrôles legacy sont renforcés sur les alias Android, les commandes canoniques, les motifs d'arrêt vides et la sonde de protocole. Les réponses J2534 live doivent être liées à une trame de requête ; un statut négatif ne peut pas justifier une mesure positive.
- Les suites C++20 existantes sont enrichies pour les résumés falsifiés, les enveloppes Android, le VIN, l'isolation des sources, les canaux réordonnés ou ajoutés, l'admission des corrections carburant et le refus d'écrasement. Les cas synthétiques ne constituent pas une validation physique.
- Suppression de `j1979_legacy_inspection.py`, `j1979_live_inspection.py`, `j1979_freeze_elm.py`, `test_j1979_legacy_inspection.py`, `test_j1979_live_inspection.py`. La sous-commande Python `verify-legacy` est retirée d'offline_cli ; les tests d'acquisition multicanaux et de corrections carburant restent dans leurs suites d'origine, sans dépendance au vérificateur Python.
- Inventaire recalculé : **39 modules Python J1979, 26 fichiers de tests, 13 points d'entrée spécifiques**. Aucun nouveau fichier. Les consommateurs directs connus ont été examinés ; une recherche exhaustive des références de branche et la parité des formats doivent encore être vérifiées. Aucun build ou test exécuté dans ce lot. La PR demeure ouverte. Le prochain chantier porte sur les moteurs d'acquisition natifs et les CLI Python encore présents.

## Acquisition live native : rapprochement des CLI historiques (30/11/2026)

- Ajout des commandes natives `record-live` (SocketCAN) et `record-legacy-live` (ELM legacy). Elles réutilisent les moteurs d'acquisition et de rejeu existants, sans interpréteur ni nouveau fichier source. Les arguments historiques de sélection VIN/PID, durée en secondes, `--raw-only`, `--quiet`, CSV et confirmations sont pris en charge. La validation des PID/identifiants hexadécimaux, du débit série et des limites est effectuée avant ouverture du transport.
- Pour SocketCAN, le chemin de compatibilité réserve automatiquement un journal `.scj` et, en mode numérique, une projection `.values.json` (sauf chemins explicites). Pour legacy, il réserve une capture `.llr` et son journal `.lj`. Les chemins générés doivent rester distincts des exports. Les fichiers d'origine et CSV sont réservés et synchronisés avant I/O physique, et les exports legacy sont liés aux fichiers privés relus. Le résumé JSON de fin est écrit sur stdout après sauvegarde. La confirmation interactive native est conservée à ce stade.
- Nouvelle commande `export-live-csv --report ARCHIVED.json [--vin VIN] --output SAMPLES.csv` : rejeu indépendant d'un rapport historique CAN/legacy, contrôle des échantillons, génération des 11 colonnes historiques ou 13 avec signaux multiples, fins de ligne CRLF, champs absents laissés vides. Aucun accès véhicule, aucun écrasement de la source. Les valeurs sont recalculées depuis les observations, et non reprises aveuglément du résumé.
- Tests natifs étendus : options compatibles, 5 profils legacy, sélection brute ou numérique, durées et doublons, conflits de chemins automatiques, exports historiques scalaires et multicanaux, VIN et mesures altérés, préservation des sources. Tests non exécutés dans ce lot.
- **Écarts à traiter avant retrait de j1979_live_cli.py et j1979_legacy_live_cli.py :** les nouvelles acquisitions produisent les formats natifs (rapport brut, projection séparée, journal), pas encore le JSON Python d'acquisition historique exact ; leur CSV numérique courant est plus riche et distinct de l'export historique. Le budget natif minimal reste 1000 ms, les secondes sont converties exactement en millisecondes et la confirmation interactive reste obligatoire. La progression avant VIN final n'annonce pas de valeurs interprétées. Les comportements de complétude partielle et d'échec avant ouverture du transport doivent encore être rapprochés. Ne pas supprimer arbitrairement les helpers Python partagés.
- Inventaire inchangé : **39 modules Python J1979, 26 fichiers de tests, 13 points d'entrée spécifiques** selon le décompte précédent. Aucun nouveau fichier source. Aucun build, test ou accès véhicule réalisé. La PR #117 reste ouverte en brouillon.

## Reconstruction des rapports d'acquisition historiques SocketCAN (30/11/2026)

- Nouveau chemin C++20 `historical_socket_live` : reconstruction du rapport applicatif v1 depuis un journal SCJ/1 scellé, en exigeant une paire CAN et un VIN indépendants, puis rejeu de la séquence native. Les mêmes fonctions d'interprétation historique, d'inventaire et de statistiques servent à la construction et à la vérification, sans nouvelle acquisition ni duplication de moteur. Les preuves conservent les empreintes du journal et du rapport natif.
- Les commandes `export-live-report` et `verify-live-report` permettent de reconstruire puis de comparer un rapport historique à son original SCJ. L'export CSV historique utilise ce rapport. Le chemin `record-live` produit désormais par défaut le fichier `.historical.json`, réservé avant I/O, et conserve le rapport natif, son journal et la projection numérique séparée. `--historical-output` permet de choisir le chemin ; l'option existe également sur `--j1979-live` avec journal explicite.
- La publication contrôle les deux fichiers originaux privés et leur contenu avant et après écriture. Les préfixes sans terminal sont refusés ; une acquisition interrompue n'est jamais promue en acquisition terminée. En cas d'échec à l'ouverture, un résumé stdout négatif conserve le chemin du journal non scellé et ne revendique aucun rapport natif produit. Une identité finale non confirmée interdit l'attribution de mesures numériques dans le rapport historique, sans effacer les données natives.
- Tests intégrés dans les suites existantes : reconstruction numérique/brute, timeout, VIN final modifié, préfixes, preuve, CSV, conflits de chemins, protection des originaux et destination non écrasable. Correction de la conversion de vecteur en span dans le CSV historique. Tests/build non exécutés dans ce lot.
- **Écarts résiduels :** l'ancien chemin `--output` Python contient directement le format historique, alors que le chemin natif actuel conserve l'original brut et génère un fichier historique séparé. Le rapport reconstruit ne reprend pas toutes les métadonnées historiques de version et d'horodatage UTC ; certaines phases contextuelles exclusivement natives ne sont pas exportables au schéma v1. Le portage du rapport d'acquisition ELM legacy reste à faire. Les CLI et helpers Python demeurent jusqu'au rapprochement de leurs contrats. Inventaire inchangé : 39 modules Python J1979, 26 fichiers de tests, 13 points d'entrée spécifiques. Aucun nouveau fichier source. PR #117 ouverte en brouillon.

## Reconstruction legacy et retrait des CLI d'acquisition live Python (30/11/2026)

- Refactorisation du moteur de reconstruction historique CAN/legacy : un seul formateur applicatif, avec les mêmes décodeurs, le même calcul de statistiques et le même inspecteur indépendant. `historical_legacy_live` accepte les originaux LLR/1 ou les journaux LJ/1 scellés, sélection explicite du protocole, source et VIN ; les requêtes de VIN sont regroupées sans perdre les trames, fragments, autres sources, statuts et temps des échanges. WAIT reste dans la preuve native, pas dans les requêtes ECU historiques. Les préfixes sans terminal sont refusés. Les mesures numériques à identité finale non confirmée restent exclusivement dans les preuves brutes natives, jamais attribuées au VIN.
- Commandes `export-legacy-live-report` et `verify-legacy-live-report` ajoutées au CLI C++20, avec la même infrastructure d'export et de preuve que SocketCAN. Vérification des SHA-256 du rapport natif et de la capture ; original LJ et capture LLR extraite identifiés séparément. Les exports historiques sont produits après relecture de l'original et non par une seconde acquisition.
- Compatibilité des chemins rétablie : `record-live` et `record-legacy-live` écrivent le format historique dans `--output` et le CSV historique dans `--csv`. Le rapport natif est placé dans `OUTPUT.native.json`, sauf si `--historical-output` est explicitement donné (alors `--output` reste natif). Les journaux, captures et projections séparées sont préservés. Tous les chemins sont réservés avant I/O physique. En cas d'échec local à l'ouverture/configuration avant acquisition, le rapport négatif contient le plan, zéro observation, aucune empreinte de capture scellée et aucun résultat numérique ; CSV avec en-tête seul. Une erreur pendant la campagne n'est pas assimilée à un démarrage en échec.
- Tests intégrés : cinq profils legacy, LLR/LJ, données numériques/brutes, sources concurrentes, timeout, VIN final modifié, préfixes, falsification, comparaison de preuves, conflits de fichiers, CSV historiques et échecs de démarrage. Correction du contrôle de provenance : aucune preuve de checksum legacy sans trames observées. Tests et build non exécutés dans ce lot conformément au gate natif de clôture ; aucune recette matérielle.
- Suppression de `j1979_live_cli.py` et `j1979_legacy_live_cli.py`, des deux points d'entrée correspondants dans pyproject.toml et des seuls tests CLI Python dédiés (les moteurs et tests d'acquisition restent provisoirement). Vérification des 47 autres modules Python modifiés dans la PR et des 33 fichiers de tests Python modifiés : seuls les deux tests retirés importaient encore les anciens CLI. Les workflows principaux examinés ne les invoquent pas explicitement ; les exemples actifs du README connecteurs ont été remplacés. Vérification globale des références hors de cette liste et validation native encore nécessaires.
- Écarts volontaires à vérifier au gate : budget minimal 1000 ms, confirmation interactive en lecture conservée jusqu'à l'audit C8, refus de publier des valeurs numériques sans VIN final confirmé ; métadonnées historiques de version et UTC ne peuvent pas être reconstruites depuis les originaux binaires qui ne les contiennent pas. Les fichiers natifs ne sont pas déclarés compatibles octet pour octet avec les anciens rapports Python. Le rapport d'acquisition legacy ne prétend jamais une adresse physique. Aucun nouveau fichier source.
- Inventaire recalculé : **37 modules Python J1979, 26 fichiers de tests, 11 points d'entrée spécifiques**. Prochain chantier : portage des moteurs `j1979_live.py` et `j1979_legacy_live.py` et de leurs tests résiduels (scaling, trim, CSV, largeur, arrêt, délais), puis acquisition freeze. PR #117 ouverte en brouillon.


## Acquisition live : inventaire sélectionné, délais et mesures absentes (30/11/2026)

- Rapprochement de la recette historique et des moteurs C++20 CAN/legacy : arrêt des pages d'inventaire optionnelles lorsque tous les PID sélectionnés sont annoncés par la source et que les pages nécessaires aux configurations sont connues. Une seule règle partagée dans `j1979_context.hpp` ; l'acquisition CAN et son inspecteur indépendant l'utilisent, ainsi que la recette commune legacy. Aucune valeur issue d'un autre ECU, aucun PID non admis, aucune déclaration d'inventaire exhaustif en cas d'arrêt anticipé.
- Les commandes `record-live` et `record-legacy-live` utilisent cette politique par défaut. Les commandes natives existantes gardent l'inventaire exhaustif sauf option `--selected-inventory-only`. SCJ/1 conserve un champ optionnel canonique et LLR/1/LJ/1 un nouveau bit de plan ; les anciens fichiers conservent leurs octets et leur recette. Les anciennes versions du lecteur peuvent refuser cette extension. Contrôle du plan au rejeu et contrôle de l'admission avant sérialisation d'une acquisition partielle terminée.
- Correction du scheduler legacy : un WAIT dont l'horloge ne progresse pas est borné et annule la suite de l'acquisition ; conservation de la trace. Portage des régressions sur budget expiré, checksum, protocole modifié, VIN incomplet, largeurs admissibles et PID bruts inconnus (mauvais écho, réponse sans données, NRC terminal et pending).
- Reconstruction historique : une capture native brute terminée sans aucune mesure numérique exploitable reste un rapport historique incomplet `NO_VERIFIED_MEASUREMENT`, avec toutes ses observations. Tests ajoutés sur l'acquisition puis le rejeu SCJ des corrections carburant, disposition de banques présente/absente, capteurs de température et masque vide, en plus de la couverture historique synthétique existante.
- Tests ajoutés dans les suites existantes : SCJ, LLR, LJ, cinq variantes legacy, options CLI et falsification du plan. Pas de nouveau fichier source ni duplication de moteur. Aucun build ou test exécuté dans ce lot conformément à la politique du gate final ; les nouveaux cas n'ont pas encore de résultat confirmé.
- **Inventaire inchangé : 37 modules Python J1979, 26 fichiers de tests, 11 points d'entrée spécifiques.** Le contrôle des dépendances confirme notamment que `j1979_legacy_freeze.py` hérite encore de `LegacyLiveLink`, et que les tests Python drive-cycle et multi-signal importent toujours les helpers live. Ne pas supprimer ces moteurs avant portage des consommateurs et rapprochement des assertions. Les autres écarts résiduels incluent les critères de complétude d'une acquisition avec des réponses manquantes (plus stricts dans la recette CAN native), les délais minimaux et certains contextes exclusivement natifs. Prochain chantier : retirer les dépendances live restantes en portant la recette Freeze Frame et les tests associés. PR #117 ouverte en brouillon.


## Freeze Frame Mode 02 : acquisition et reconstruction du format fonctionnel (30/11/2026)

- Le chemin SocketCAN `record-freeze` réutilise la recette CF/1 existante, infère l'adressage étendu pour les paires 29 bits historiques, réserve les sorties avant ouverture et reconstruit le schéma historique après rejeu du CF/1 scellé. Le préfixe natif reste disponible sans terminal ; un échec local avant ouverture, identifié séparément, produit un rapport négatif sans transmission prétendue.
- Le chemin `record-legacy-freeze` réutilise la recette LFR/1 et le journal LJ/1. Il accepte les confirmations fonctionnelles/dédiées historiques, contrôle les débits série, reconstruit les groupes VIN et les traces des réponses de la source sélectionnée, et passe le rapport reconstruit dans l'inspecteur historique existant. Les checksums ne sont déclarés indépendamment vérifiés que lorsqu'au moins une trame sélectionnée a été contrôlée.
- `--output` retrouve le format fonctionnel, avec originaux et rapport natif séparés ; `--capture` et `--historical-output` permettent de choisir les chemins. Les originaux sont relus avant/après publication. Aucun deuxième accès ECU ni moteur de diagnostic dupliqué.
- Les commandes hors ligne `export-freeze-report`, `verify-freeze-report`, `export-legacy-freeze-report` et `verify-legacy-freeze-report` reconstruisent et comparent les rapports avec les originaux CF/1, LFR/1 ou LJ/1 scellés. Les métadonnées de session sont explicitement fournies, non attestées par les captures. En acquisition, UTC est relevé localement et le champ historique version contient provisoirement le libellé native-cxx20. La durée legacy reconstruite est une somme des durées observées, pas un horodatage complet.
- Cas de tests ajoutés aux suites existantes : cinq variantes legacy, trace sélectionnée et checksum, démarrage impossible, changement de trigger, VIN incorrect, timeout, préfixes, alias, rapports falsifiés et comparaison LFR/LJ. Tests et build non exécutés ; pas de recette véhicule.
- **Restent à porter avant suppression des deux CLI Python Freeze Frame :** les arrêts après transmission sans terminal, les réponses legacy tardives et ambiguës, les épuisements du budget au milieu d'un VIN fragmenté, et la compatibilité des métadonnées de version et de durée. Le chemin natif conserve les preuves plutôt que fabriquer des résultats pour ces cas. Aucun nouveau fichier ni suppression Python dans ce lot ; inventaire précédent maintenu (37 modules, 26 fichiers de tests, 11 points d'entrée spécifiques). PR #117 reste ouverte en brouillon. Prochain lot : rapprocher ces arrêts de la recette historique, retirer les CLI puis les dépendances Python de Mode 02.

## Freeze Frame Mode 02 : interruptions legacy et attribution (01/12/2026)

- Le moteur C++20 arrête la recette si une demande à réponse unique reçoit plusieurs enregistrements de la source sélectionnée, même identiques. Le LFR/1 conserve les trames originales ; aucune réponse arbitraire n'est choisie et aucune interrogation suivante n'est admise. Les réponses d'autres sources restent distinguées de cette ambiguïté.
- L'inspecteur historique conserve les transcriptions tardives non décodées, y compris incomplètes, sans leur attribuer de valeur ni de vérification de checksum. La projection d'une mesure tardive complète et isolée distingue son statut corrélé de celui d'une ancienne transcription sans réponse logique ; elle n'en fait pas une mesure exploitable.
- Lorsqu'une identité VIN initiale ou finale est interrompue après le début du groupe, le rapport fonctionnel retrouve le résultat TIMEOUT de l'ancienne interface logique. La sous-requête terminale conserve BUDGET, LATE_RESPONSE ou LATE_PROTOCOL, ainsi que les octets reçus si présents ; aucun VIN n'est assemblé avec ces octets tardifs. Le LFR/1 demeure la source du motif natif BUDGET_EXHAUSTED et de l'état précis de transmission.
- Régressions écrites dans la suite native existante pour les cinq variantes : ambiguïté PID00/VIN/mesure, refus d'échanges surnuméraires, rejeu et export, transcriptions tardives valides ou incomplètes, falsification des statuts, interruption à chaque frontière du groupe VIN initial/final. Tests non exécutés ; pas de compilation ni de validation véhicule. Les contributions concurrentes sur la même branche ont été prises en compte sans écrasement volontaire.
- Reste avant retrait des CLI Python Mode 02 : traitement des préfixes sans terminal après transmission, rapprochement des métadonnées version/durée et des autres comportements historiques, validation logicielle au gate prévu. Ne pas supprimer les moteurs Python ou leurs tests tant que leurs dépendances et la parité ne sont pas démontrées. Aucun nouveau fichier ni suppression Python dans ce lot ; PR #117 reste ouverte en brouillon.


## Freeze Frame Mode 02 — réponses tardives et ambiguës (01/12/2026)

- Le pont Linux conserve dans le journal LFR/LJ une réponse ELM complète dont le prompt est reçu après l'échéance, sans réutiliser la session série. Le cas demeure une erreur de transport pour les autres consommateurs. Une réponse partielle sans prompt reste une erreur de transport, non une réponse normalisée.
- Le rapport historique peut représenter un unique paquet tardif attribué à la source choisie, avec marqueur distinct `LATE_CORRELATED_RESPONSE`, statut logique `LATE_RESPONSE` et aucune mesure interprétée. Les traces historiques `LATE_RESPONSE` sans trame normalisée restent des preuves brutes, non des mesures. Le vérificateur rejette une promotion de ces données en observations valides.
- Les réponses multiples de la source sélectionnée interrompent la recette legacy comme dans le moteur Python ; les tests existants sont étendus aux cinq variantes, à la propagation d'un prompt tardif, au journal, au rejeu et aux altérations du rapport. Les réponses tardives mixtes, les VIN fragmentés tardifs et les budgets épuisés au milieu du VIN restent exclusivement représentables par la preuve native, pas par l'ancien format.
- SHA de développement `ade61aab28ee45b48e6b1e0f76d4caa72bc91592`. Aucun build ni test exécuté dans ce lot ; aucun module Python retiré, aucune clôture du protocole, aucune publication ni fusion. Poursuivre la parité des interruptions et des métadonnées avant retrait des commandes Python Mode 02, puis gate unique conformément à AGENTS.md.


## Freeze Frame Mode 02 — rapports après interruption de finalisation (01/12/2026)

- Le chemin SocketCAN conserve les observations réellement présentes après absence du terminal CF/1 : reconstruction du rapport fonctionnel seulement si le rejeu indépendant ne demande aucune observation supplémentaire et que le fichier ne comporte aucun fragment résiduel. Le champ `transport_problem` est obligatoire et `execution_completed` reste faux. La durée reconstruite est la somme des durées observées, pas la durée réelle intégrale de la session.
- Les commandes `export-freeze-report`, `verify-freeze-report`, `export-legacy-freeze-report` et `verify-legacy-freeze-report` acceptent explicitement `--unsealed-prefix --transport-problem TRANSPORT_ERROR|CANCELLED` pour un CF/1 ou un LJ/1 freeze non scellé mais intégralement rejouable. La preuve distingue l'absence de terminal, conserve l'empreinte du fichier original et refuse les sources tronquées, les portées différentes et les prétentions de réussite. Le mode normal exige toujours un original complet.
- L'acquisition legacy vérifie la fermeture locale effective du lien série et conserve un rapport historique négatif après échec de finalisation du journal lorsqu'un rejeu complet et indépendant reste possible. Aucun faux terminal ni remplacement du journal original. Tests de rejeu C++ et CLI ajoutés aux suites existantes, cinq variantes legacy.
- SHA du code : `eb0b081d01a0c7924bc4c4b5673861dc4243593b`. Tests et compilation non exécutés. Reste notamment la parité des interruptions au milieu des observations, les métadonnées et l'inventaire complet des dépendances des CLI. Les deux CLI Python Mode 02 restent présents ; aucun effacement prématuré, aucune clôture du protocole ni publication de release.


## Retrait des CLI Freeze Frame et de l'acquisition legacy Python (01/12/2026)

- Audit des 98 fichiers Python, workflows GitHub et README connecteurs : les deux anciens CLI fonctionnels n'avaient plus qu'un test d'acquisition SocketCAN dédié comme consommateur direct. Remplacement de ce test par des cas CLI natifs de réservation exclusive, symlink, échec local sans ECU, conservation des fichiers ; retrait atomique des deux modules CLI et des deux points d'entrée.
- Le moteur legacy C++20 couvre les cinq profils, attribution des sources, VIN initial/final, checksum, fragments hors ordre et zéro DTC déclencheur. Les régressions Python résiduelles sont portées dans la suite native existante. Audit des 96 fichiers Python et workflows : seul le pont legacy Python et son test dédié référençaient le module d'acquisition legacy freeze. Retrait de ces deux fichiers et de la méthode `LegacyElmSerial.run_freeze`.
- Portage des rapports historiques CF/1 partiels et de leur vérification : réutilisation de l'inspecteur binaire natif et du moteur de rejeu historique, arrêt contextuel interne sans observation publiée, états provisoires, empreintes et absence de prétention de complétude. Commandes `inspect-native-freeze`, `inspect-native-freeze-prefix`, `verify-native-freeze-prefix`. Tests écrits pour les positions de troncature, VIN indépendant, rapports falsifiés et changement de source. Retrait des sous-commandes offline du CLI USB Python, du module préfixe et de son test dédié.
- Le parcours USB CU/2 natif réserve le rapport et l'original avant ouverture/configuration série, contrôle la prise exclusive et la fermeture locale ; test CLI sans périphérique écrit. Le sous-parcours Python `capture` reste provisoirement car le rapport live natif ne respecte pas encore intégralement le schéma historique. Les moteurs Python de recette CAN Mode 02 et de CF/1 complet restent également présents pour leurs consommateurs.
- Inventaire recalculé au SHA `7ac5438b9d5b6706dc9002b5a4598e70a3f68de7` : **33 modules et 24 tests Python J1979, 9 points d'entrée spécifiques, 92 fichiers Python dans tout le dépôt**. Six fichiers Python réellement retirés dans ce lot. Aucun nouveau fichier source, aucune duplication de moteur, aucune exécution du gate, aucune qualification matérielle. Les audits ont couvert les modules et tests Python et workflows identifiés ; une recherche globale de toutes les références documentaires et scripts reste nécessaire avant clôture. PR #117 ouverte en brouillon. Prochain chantier : sortie historique live CU/2 et retrait du CLI USB Python, puis consommateurs des moteurs CF/1 et acquisition live.


## Retrait du client Python USB CU/2 et du codec CF/1 (01/12/2026)

- La commande C++20 `record-native-freeze` remplace la sous-commande Python USB `capture`. Elle conserve le schéma historique live et réutilise le même enregistreur que `--j1979-freeze-native` (dont le schéma de sortie ne change pas). Les preuves de campagne CU/2 demeurent distinctes des interfaces de diagnostic standard et de la maintenance firmware.
- Le rapport historique conserve le résultat rejoué, les observations, la portée, la durée hôte, l'état de la preuve CU/2, l'annulation, le nom de l'original et son empreinte SHA-256. Un échec du transport, une erreur locale, un original changé ou une portée différente ne peut produire une acquisition déclarée vérifiée. Le rapport n'authentifie ni l'ECU ni les données véhicule.
- Le transport et le rejeu sont liés par l'empreinte des octets reçus ; les fichiers vides issus d'une tentative échouée sont admis explicitement sans modifier la règle d'admission par défaut des autres lecteurs. Le premier octet inattendu après le terminal est conservé. Le moteur d'enregistrement a été extrait dans une fonction commune utilisée par le vrai port série et les tests sur socketpair, sans nouveau moteur ni nouvelle commande ECU.
- Tests natifs écrits : fragmentation de la preuve et du flux, preuve incorrecte sans envoi du client, CRC incorrect, portée différente, octet résiduel, rapport historique live, échec de transport avec terminal valide, trame absente et sélection multiframe, padding non canonique, VIN différent, original vide et protection des sorties. Les suites existantes et leur Makefile ont été complétés. Aucune compilation ou exécution des nouveaux tests dans cette session.
- Audit des 92 fichiers Python et des 19 workflows : aucun consommateur Python du codec ou du CLI CU/2 autre que son propre test. Retrait atomique de `j1979_freeze_native.py`, `j1979_freeze_native_cli.py`, `test_j1979_freeze_native.py` et du point d'entrée de distribution correspondant. Les trois anciens CLI Freeze Frame Python sont désormais retirés ; le moteur générique CAN Mode 02 et ses tests restent à migrer.
- Inventaire réel au SHA `1e00eeff14f6099d526437444a771f0089dfa5bd` : 31 modules et 23 tests Python J1979 (54 fichiers), 8 points d'entrée spécifiques, 89 fichiers Python dans tout le dépôt. Trois fichiers retirés dans ce lot. Les références documentaires et scripts hors périmètre audité restent à recenser au gate. PR #117 conservée ouverte en brouillon. Prochaine priorité : retrait du moteur générique Mode 02 après vérification de ses consommateurs, puis acquisition Live et maintenance.


## Migration globale Python — lots de bibliothèques communes (01/12/2026)

La priorité propriétaire est désormais la migration de tout le Python de
CamaroDiag conjointement à la finalisation SAE J1979. Inventaire au démarrage
de ce lot : 89 fichiers Python, dont 54 propres à J1979 et 35 communs ou
relatifs aux autres protocoles. Les nouveaux moteurs natifs sont conservés
dans le bridge Linux existant ; pas de wrapper exécutant Python.

| Référence Python | Implémentation C++20 | Situation |
|---|---|---|
| framing.py, protocol.py, binary_discovery.py | connector_discovery | Portage et tests écrits ; CLI à raccorder |
| memory.py | offline_memory | Portage et tests écrits ; CLI à raccorder |
| connector_checkpoint.py | connector_checkpoint | Portage et tests écrits ; CLI à raccorder |
| backup.py | offline_backup, native_evidence_io | Portage et tests écrits ; CLI et usages recovery à raccorder |
| programming_journal.py | programming_journal | Référence Python retirée ; schéma historique, transitions et inspection hors ligne natifs |
| secure_transport.py | connector_tls_reference | Transport TLS de référence isolé et tests écrits ; pas de changement de sécurité firmware |
| doip_archive.py | doip_archive_scope, doip_archive | Lecture profil, ZIP classique, comparaison en blocs et tests écrits ; CLI à raccorder |

Notes de parité : la publication de sauvegardes natives préserve les fichiers
déjà créés en cas d'échec au lieu de supprimer un chemin potentiellement
remplacé ; le rapprochement du comportement de publication en cas d'erreur
disque reste à valider. Le journal conserve les deux tables SQLite originales,
mais rejette les schémas modifiés et chaînes de transitions incohérentes.
Les sessions TLS natives consomment explicitement le descripteur transmis,
même en cas d'admission refusée. Le ZIP DoIP n'accepte que les trois entrées
attendues, la compression stockée ou deflate et les descripteurs classiques.
Les nouveaux tests J1979 couvrent aussi les limites de projection des trims
et du cycle courant. Aucun test matériel, aucune exécution du gate, aucune
suppression des références Python du lot avant intégration.


## Migration globale — raccordement du CLI hors ligne (01/12/2026)

- Sept sous-commandes de `offline_cli.py` sont désormais raccordées au bridge C++20 : backup, verify, verify-doip, plan, inspect-checkpoint, inspect-checkpoint-history et verify-checkpoint-report. Réutilisation des moteurs natifs existants, sans fichier source supplémentaire ni appel Python.
- Contrat JSON et codes de sortie historiques conservés pour ces opérations. Admission stricte des options, nombres bornés, patchs hexadécimaux, plages protégées, relecture des entrées, fichiers de sortie exclusifs et refus de déclarer une autorisation de programmation. Différences explicites : taille maximale d'image de 64 Mio, seconde lecture dans un fichier distinct, sérialisation JSON non indentée. Les deux contributions concurrentes ont été consolidées en un seul parseur et une seule suite de régression.
- Tests CLI ajoutés à la suite existante : sauvegarde et vérification, image proposée et original inchangé, patch protégé ou chevauchant, hex invalide, sortie existante et symlink, seconde lecture identique par chemin, arguments dupliqués, archive absente, checkpoint invalide (exit 8) et historique vide. Aucun accès matériel.
- Le CLI Python ne peut pas encore être retiré car les quatre commandes recovery Android/Windows restent à porter. Aucun fichier Python supprimé dans ce lot ; aucun test ou build exécuté conformément au gate unique. PR117 reste ouverte, aucune release ni fusion. Poursuivre les moteurs de récupération et les autres dépendances Python avant suppression.


## Migration J1979 — chemin historique CU/1 (01/12/2026)

- Le CLI Linux C++20 `record-j1979-capture` reprend les arguments du client Python USB (profil physique explicite, labels, VIN facultatif normalisé, original CJ/1 et rapport séparés). La confirmation interactive demeure obligatoire. Le parcours partage le moteur de `--j1979-usb`, le codec de preuve CU/1 et l'export historique CJ/1 existants ; aucune duplication de moteur, aucune modification du diagnostic standard tiers ni des règles de maintenance firmware.
- Le transport conserve l'empreinte des octets retenus, le premier octet inattendu après le terminal, la durée et l'annulation ; les erreurs de synchronisation, de fermeture et de rétablissement du port série bloquent la réussite. Le rapport relit le fichier original (même vide en cas d'échec), compare l'empreinte et la taille au transport, conserve séparément les résultats rejoués, et publie le JSON dans une sortie exclusive avec readback. Ni le rapport ni la vérification hors ligne ne prétendent authentifier les données du véhicule.
- Le vérificateur de rapports historiques admet explicitement un original vide de tentative échouée et refuse les affirmations contradictoires de liaison au transport, de preuve client ou de taille. Tests écrits dans les suites CJ/1 et CLI existantes : consentement, absence de périphérique, fichiers préexistants, VIN facultatif ou normalisé, empreinte, échec tardif après terminal, fausse revendication de preuve. Aucune exécution des nouveaux tests, aucune qualification matérielle.
- Dernier SHA de code de ce lot : `47e4142645f19828c20c0af0724ac577e672ab19`. Les fichiers Python CU/1 et leurs tests restent temporairement présents jusqu'au rapprochement exhaustif des consommateurs et de la parité, puis retrait au fur et à mesure. Les quatre commandes de récupération hors ligne Android/Windows restent également à migrer ; SAE J1979, la migration globale et la PR #117 ne sont pas déclarés terminés. Aucun gate, aucune fusion ni release.


## Migration globale — dossiers Recovery et historiques Android/Windows (01/12/2026)

- Portage des journaux Android TSV (chaîne SHA-256, identité base64url et transitions), Windows E39 JSONL (reçus, phases, marqueur RecoveryRequired), enveloppes Android Java modified UTF-8/UTF-16 et Windows JSON, calcul d'empreinte canonique SHA256_JOURNAL_AND_ENVELOPES_V1. Lecteurs hors ligne uniquement.
- Inspecteur commun : inventaire exact et borné, refus des liens/alias d'inode, comparaison du BIN Windows, vérification des plages et empreintes, relecture des sources, rapport négatif conservateur. Historique de deux à huit originaux, préfixes stricts, refus des forks/rollbacks/doublons, identité et enveloppes stables ; rejeu des rapports historiques Python et desktop Windows. Vérificateur d'exports individuels Android et Windows, y compris les compteurs nuls natifs lors d'un RecoveryRequired. Aucun résultat n'autorise une restauration ou une écriture ECU.
- Quatre commandes raccordées au CLI existant : verify-recovery, verify-recovery-history, verify-recovery-history-report, verify-recovery-report. Réutilisation du même inspecteur, parseur JSON et infrastructure de fichiers. Sorties exclusives en dehors des dossiers de secteurs ; inspection négative code 2 et rapport conservé, rejeu non reproductible refusé.
- Régressions écrites et intégrées dans le Makefile et suite CLI : journaux, encodages, empreintes, secteurs falsifiés, métadonnées, image BIN, rapports importés, états terminaux, rollback, protection des chemins, échec local. Aucune compilation ou exécution des tests. La validation lexicale des délimiteurs ne remplace pas un build.
- Écarts explicites : horodatage ISO 8601 avec fuseau pour les métadonnées Windows et rapports natifs ; validation d'identité UTF-8 plus stricte que le Python pour contrôles et espaces en bordure, limite explicite du nom de fichier, rejet supplémentaire d'alias d'inode du BIN. Les chemins sont revérifiés sans garantie contre toutes les courses hostiles. La gestion d'annulation par callback Python n'est pas encore portée ; ne pas revendiquer une parité totale.
- Les quatre sous-commandes Recovery et les sept sous-commandes précédentes ont maintenant un chemin natif. Aucun fichier Python supprimé dans ce lot : le rapprochement des assertions, la validation logicielle et les références de distribution restent à traiter. Maintenir PR117 ouverte, sans gate anticipé, fusion ou release.


## Migration globale — découverte USB et annulation Recovery (01/12/2026)

- Portage du point d'entrée de découverte `camarodiagconnectors.__main__` vers `camarodiag-native discover-connector` : inventaire passif sysfs/ttyACM/ttyUSB, JSON échappé des ports, PING/CAPS/STATUS, vérification ASCII et CD/1. Réutilisation de connector_discovery et du transport CDC auparavant interne à CU/4-CU/5, sans nouveau moteur de protocole ni authentification de découverte.
- Conservation des formes historiques commençant par --port ou --list-ports. Périmètre Linux explicite ttyACM/ttyUSB (indices 0–999), sans énumération des ports COM, Bluetooth ou UART génériques ; les autres ordres d'arguments utilisent le préfixe discover-connector pour éviter les collisions avec le CLI global. Métadonnées USB bornées et UTF-8 contrôlé ; absence de preuve matérielle.
- Portage de l'annulation des inspections Recovery : callback coopératif dans les lecteurs de preuves communs (surcharges conservant les anciens appels), vérification entre blocs, contrôle pendant inventaire et revalidation, arrêt du rejeu, rapport négatif CANCELLED et aucun snapshot partiel publié. Guard SIGINT/SIGTERM partagé entre découverte et Recovery. L'annulation n'interrompt pas atomiquement un appel système bloquant ou une publication finale engagée.
- Tests ajoutés aux suites existantes : admission du CLI, métadonnées sysfs simulées, port absent, annulation de lecture et empreinte, inspection et rejeu Recovery. Aucun test ou build exécuté ; le portage ne constitue pas encore une parité validée. Les sources Python restent présentes jusqu'au rapprochement exhaustif de leurs consommateurs et des tests.
- PR117 reste ouverte, aucune fusion ou release. Poursuivre les autres dépendances, le retrait effectif du Python et la finalisation J1979.


## Migration globale — socle DoIP réseau, sessions et DID (01/12/2026)

- Portage partiel de `doip.py` : trames ISO 13400 v2/v3/v4, requêtes de découverte vFF, refus générique structuré, identification VIN/EID/GID, contrôle de statut et alimentation ; IPv4 unicast/broadcast/passif, IPv6 link-local multicast/passif avec index explicite, sélection VIN sans ambiguïté et revalidation de passerelle. Moteur UDP borné avec annulation et trace, sans émission UDS pour ces commandes.
- Corrélation UDS et catalogues documentés : ordre/longueur multi-DID, masques DTC, records mémorisés/snapshot/extended avec refus des inconnus, doublons et troncatures, analyse des séquences et inventaires explicites sans émission. Raccordement des lecteurs routés VIN, DID, scaling-DID, multi-DID et OBDonUDS au même moteur natif. Activation, AliveCheck, P2/P2*, NRC 78, ACK/NACK, contrôle des adresses et identifiants ; retraite de session sur erreur, vérification VIN et F802/F810.
- Transport TCP/TLS natif à IP numérique : TLS 1.2+ et chaîne/SAN IP obligatoires, TCP explicite, certificats clients facultatifs, délai commun connexion/handshake/activation. Mutualisation des parseurs d'adresses et de la protection thread-local SIGPIPE avec le TLS de référence existant, sans réutiliser sa politique de pins/ALPN propriétaire pour DoIP. Aucun nouveau contrôle d'accès au diagnostic standard.
- Dix commandes historiques raccordées à `camarodiag-native doip` : discover, status, power, vin, did, scaling-did, dids, obd-identify, obd-did, obd-dids. Sorties JSON et erreurs structurées historiques, trace PDU exclusive, aide EN/FR. Écarts connus : millisecondes fixes pour délais, horodatage trace à la seconde, garde de session plus stricte pour VIN, sous-ensemble des commandes. Reste à porter le monitoring, les inventaires, les lectures DTC routées, la séquence confirmée et la capture/archive en écriture de fichier, ainsi que leurs tests et appels.
- Tests de trames, catalogues, corrélation, refus et annulation, transport simulé, boucles locales UDP/TCP, admission TLS et CLI écrits et ajoutés au Makefile ; pas exécutés. Négociation TLS réelle et IPv6/broadcast à qualifier, aucune validation physique. Aucun fichier Python retiré, aucune mutation ECU ajoutée. La migration globale et SAE J1979 restent ouvertes ; aucun gate, fusion ni release.


## Migration globale — DoIP DTC, monitoring, inventaire et capture (01/12/2026)

- 40 actions DTC portées via un sélecteur SID 19 typé, catalogue de longueurs commun, contrôle des échos, masques, sévérité, DTC historiques, index et enregistrements bruts/décodés, mémoires sélectionnées, scopes legacy et WWH. Réutilisation des décodeurs natifs de snapshot/extended/stored records. Aucun effacement de DTC, aucun moteur de transport dupliqué. Vérification VIN avant/après sur la session ; F802/F810 pour OBDonUDS.
- Quatre commandes de monitoring (simple/multiple DID, UDS/OBDonUDS) : 1..3600 mesures, 250 ms..60 s, identité avant/après échantillon, AliveCheck en veille, arrêt coopératif et événements de progression historiques. Les échantillons partiels déjà publiés ne sont pas déclarés capture complète avant fermeture de session et trace.
- Deux commandes d'inventaire ECU : liste de 1..16 adresses explicites, revalidation de passerelle avant/après chaque session et après l'ensemble, traces corrélées par cible, résultats provisoires. TLS refusé fatal, distinction entre NACK/NRC, timeout et échec communication/identité, aucune rétrogradation TCP.
- Capture DoIP : reprise du profil existant et de son lecteur, deux acquisitions SID 23 sur la région définie, 8192 blocs par passe, délai global 600 s, contrôle périodique VIN et identité, égalité exacte. Publication du ZIP après fermeture et vérification indépendante via le lecteur historique natif, avec trois entrées, manifeste et SHA-256 compatibles. Sortie exclusive sans remplacement ; ZIP stored au lieu de deflate, horodatage UTC à la seconde, fichier public conservé si durabilité non confirmée après lien. Pas de garantie face à toutes les courses du système de fichiers ; annulation coopérative avant publication, pas d'annulation atomique d'un lien déjà engagé.
- 47 commandes supplémentaires raccordées (40 DTC + 4 monitoring + 2 inventaire + backup), soit 57 actions historiques DoIP désormais implémentées côté natif. Reste notamment la séquence brute avec confirmation interactive, rapprochement exhaustif de parité, retrait des sources Python et de leurs points d'appel ; aucune qualification TLS/physique ni exécution des nouveaux tests. Tests C++ et CLI écrits pour corrélation, refus, annulation, inventaire, double lecture et archive. Maintenir PR117 ouverte, pas de gate, fusion ou release prématurés. La clôture SAE J1979 et le retrait global du Python ne sont pas acquis.


## Migration globale — séquence DoIP et compatibilité CM/1 (01/12/2026)

- Dernière action historique DoIP `sequence` raccordée à la session C++20 existante. Liste figée de 1 à 16 requêtes, 4091 octets au total, affichage de la route et du contenu, double confirmation interactive et refus de l'entrée redirigée. L'accord est lié au VIN, à la passerelle, aux adresses logiques et au transport ; revalidation après confirmation et contrôle VIN sur la session sous verrou exclusif. Les réponses partielles sont journalisées et la fin n'est déclarée qu'après fermeture et revalidation de passerelle. Aucun nouvel accès ECU réalisé. Tests de consentement et de progression rédigés avec requêtes de lecture simulées.
- 58 actions historiques DoIP disposent maintenant d'une implémentation C++20. Les références Python, leurs consommateurs et la qualification des transports restent à rapprocher ; ce compteur d'actions n'est pas une preuve de parité matérielle ni de validation logicielle.
- J1979 : `camarodiag-native maintenance-journal` raccorde les six actions historiques inspect, verify, inspect-prefix, verify-prefix, capture et archive aux moteurs CM/1 et CU/4-CU/5 existants. Arguments historiques, défaut 60000 ms, preuve hors ligne au schéma historique, résumé JSON et code 7 RecoveryRequired. Capture et archive conservent le consentement local, les sorties exclusives, le journal d'intention et la revalidation de l'empreinte du fichier de clé. Projection des rapports historiques sans moteur dupliqué. Le parcours natif CU/5 conserve la récupération de préfixe déchiré ; la projection historique la signale comme non complète, conformément à la limitation du lecteur Python d'origine. Le fichier de clé reste soumis aux permissions privées exigées par le moteur natif. Horodatages à la seconde.
- Tests ajoutés au fixture CM/1 et au script CLI : rapports, résumé, refus de pipe, vérification hors ligne des fichiers complets et tronqués, falsifications et non-écrasement. Aucun build ni test exécuté, aucun gate prématuré.
- Inventaire de l'arbre Git non tronqué au SHA `06804cb36247c20de6c3188ad5bf11b51840963e` : 89 fichiers .py, dont 31 modules et 23 tests J1979 (54). Le scan exhaustif des consommateurs du CLI CM/1 n'a pas abouti à cause de la limite d'appels du connecteur ; les fichiers Python et points d'entrée sont donc conservés à ce stade. Ne pas considérer le retrait J1979 comme acquis. PR117 ouverte, sans fusion ni release.


## Retrait effectif — CM/1, CU/4, CU/5 et CLI CU/1 (01/12/2026)

- Audit de tous les 89 fichiers Python de l'arbre Git au SHA `5c1a6239e8cbb7ef52e3649593d1f003bf11317d` pour les imports et appels nommés CM/1/CU/4/CU/5 et les CLI CU/1, Mode 04/08 et Freeze. Le groupe maintenance n'avait aucun consommateur Python externe à ses quatre modules et deux tests ; le CLI CU/1 n'était importé par aucun autre fichier Python. Les recettes fonctionnelles et les workflows principaux concernés ont été contrôlés ; ce n'est pas un audit de tous les appels dynamiques possibles.
- Retrait atomique au SHA `410dd4043aff83a8b453f4f5dc1654ad5bdaf478` des quatre modules `j1979_maintenance_journal.py`, `j1979_maintenance_journal_cli.py`, `j1979_maintenance_usb.py`, `j1979_maintenance_archive_usb.py` et de leurs deux suites Python. Point d'entrée supprimé de pyproject ; recette Linux réorientée vers `camarodiag-native maintenance-journal`. Les six actions historiques restent disponibles, et les chemins natifs existants sont conservés.
- Parité CU/5 améliorée : une déclaration de dommage peut concerner un suffixe qui ne figure pas dans les octets exportés. Rejeu strict des octets complets d'abord ; à défaut, analyse de préfixe exclusivement si le dommage a été déclaré. La récupération reste obligatoire si dommage déclaré, même si les octets exportés sont cohérents. Régressions portées : fragmentation (1/7/16/256/1024 octets), troncatures, corruption de chaque octet du reçu, refus des déclarations contradictoires, coupure de contexte, échec d'écriture du sink, pas de réémission, préfixes et rapports historiques.
- CU/1 : contrôle des alias de chemins et de non-écrasement avant consentement, timestamp d'inspection à la fin de l'acquisition, aide spécifique. Correction du bloc de test CU/1 dupliqué qui interrompait une assertion Recovery. Retrait de `j1979_usb_live_cli.py` et de son point d'entrée au SHA `097a7a066f8e5eaa3f744bdfd9ab040fd3f6427d` ; recette Linux `record-j1979-capture` avec mêmes arguments historiques, clé privée et consentement TTY. Les bibliothèques `j1979_usb_live.py`, `j1979_usb_auth.py` et leurs tests restent à rapprocher du transport natif avant suppression. Aucun nouveau Python.
- Inventaire attendu après ce lot : 82 fichiers .py, dont 26 modules J1979 et 21 tests J1979 (47), 35 autres fichiers. Ne pas assimiler le retrait statique à un gate exécuté. Aucun build, test, gate, fusion, publication APK ou opération matérielle lancé.


## Retrait CU/1 et audit des consommateurs natifs (01/12/2026)

- Contrôle des 82 fichiers Python de l'arbre `29fa07c6e8525c35a3ca988db228ab72d6a29e12`. Seuls le transport CU/1, ses tests et `j1979_live_native.py` consommaient le module d'authentification CU/1 ; CU/3 n'en utilisait que la validation du profil CAN. Déplacement à l'identique de cette validation vers son dernier consommateur, sans nouvelle fonctionnalité Python. Les quatre fichiers CU/1 (authentification, acquisition et deux suites de tests) sont retirés ensemble au SHA `be5938748ae14e8a64dde4b1b6e4adffea65259f`.
- C++ : `cd::cu1::capture` reste l'admission de production ; `cd::cu1::record_stream` est le même moteur de lecture extrait pour les tests sur descripteurs locaux. Préservation des captures originales, empreinte, retrait des descripteurs, absence de réémission. Tests synthétiques ajoutés à la suite de transport existante : fragmentation, authentification invalide ou expirée, octet non sollicité avant preuve, profil incohérent, CRC, troncature, octet après terminal et annulation par signal.
- Consommateurs statiquement constatés : Android `FunctionalTestsScreen` / `NativeUsbFunctionalPanel` et `MainViewModel.runNativeUsbFunctionalTest` ou `runNativeUsbObdScan`, puis `CamaroDiagConnectorNativeCampaign.run` → `UsbJ1979.capture`. Le rapport Android utilise également les projecteurs Kotlin de statut, mesures multi-signaux, contexte et informations véhicule. Linux : opération graphique existante `usb-scan` → `--j1979-usb` → `capture_cu1` → `cd::cu1::capture` ; CLI historique `record-j1979-capture` sur le même moteur. Windows : `windows-discovery/Program.cs` → `J1979UsbCli.Run` → `J1979UsbCapture.Run`. Ce dernier constat concerne le host Windows, pas une preuve de l'intégration graphique au pont J2534.
- Aucun panneau supplémentaire nécessaire pour CU/1 : l'opération utilisateur est déjà exposée sur Android et dans le bureau Linux ; les fonctions HMAC, transport et parsing sont internes. Ajout d'une régression de raccordement de l'opération Linux (consentement, VIN, paire CAN et adressage, séparation des preuves). Le test CLI autonome dépend explicitement du générateur de fixtures CM/1.
- Restent 78 fichiers Python, dont 43 J1979 (24 modules et 19 tests), 35 hors J1979. L'audit des autres fonctions et leurs raccordements reste à poursuivre ; pas de conclusion sur l'exécution matérielle, aucune compilation ni suite de tests exécutée dans ce lot.


## Modes 04 et 08 — export indépendant de la référence native (02/12/2026)

- Le moteur partagé `J1979MaintenanceCampaign` et le journal CM/1 restent la seule implémentation de la séquence de maintenance SocketCAN/ELM native. Les rapports C++ projettent désormais les codes DTC confirmés, en attente et permanents avant/après, les états de préparation, le VIN initial/revérifié/final et un motif textuel. Une réponse manquante, négative, malformée ou ambiguë reste nulle, jamais assimilée à zéro DTC. Le décodage DTC utilise le décodeur natif commun.
- L'API host `BaselineSink` permet à tout consommateur de persister les observations de référence avant autorisation de la commande. Le store natif délègue toujours au journal CM/1 ; un échec ou une exception de l'export bloque l'opération avant l'intention et la transmission. Le CLI expose `--baseline-output` pour SocketCAN et ELM, avec création exclusive, relecture exacte, refus des alias et confirmation locale inchangée. Le format de référence natif est `camarodiag-j1979-native-maintenance-baseline-v1`, distinct de l'ancien JSON Python ; il ne revendique pas encore la persistance du journal CM/1.
- Tests synthétiques écrits : DTC permanents et absence de données, état MIL/readiness, doublons et tailles incohérentes, référence complète, refus/exception du sink avant transmission, séparation des chemins et refus des entrées redirigées. Le Mode 08 reste une préparation du test EVAP, non une preuve d'exécution ou de résultat du test de fuite.
- Les modules Python Mode 04/08 et leurs tests ne sont pas encore retirés : l'ancien format, les paramètres CLI, les consommateurs historiques et les différences de séquence (revérification de l'identité, de l'immobilité et de la disponibilité EVAP) restent à rapprocher. Ne pas supprimer la fonctionnalité ou les preuves pour faire baisser le compteur Python. Aucun test, build, gate, release ou accès véhicule exécuté.


## Modes 04/08 — projections historiques et vérification de la référence (02/12/2026)

- Les observations du rapport natif et de la référence préalable exposent désormais `legacy_stage`, `interpretation` et `error` en plus des champs numériques et des trames existantes. DTC et readiness partagent les mêmes décodeurs que les résumés ; une réponse négative conserve le NRC, une absence de réponse ou une trame invalide ne devient jamais une liste vide. Il s'agit d'une extension du format natif, pas d'une réémission exacte des anciens schémas Python. Aucun ACK EVAP ne prouve la réalisation du test de fuite.
- Avant l'export préalable, les observations sont rejouées par `J1979MaintenanceSequence` jusqu'à la frontière Persist, avec contrôle du VIN, de l'immobilité, de l'ordre et des délais, et rapprochement du résumé. Une référence altérée est refusée ; le journal CM/1 et les conditions d'autorisation restent inchangés.
- Régressions écrites pour les interprétations, les réponses manquantes ou négatives, les étapes historiques et les références altérées. Tests non exécutés. Aucun retrait Python, changement USB Live, gate, release ou fusion. La compatibilité exacte des anciens fichiers et des CLI reste à établir avant suppression des implémentations historiques.

### 02/12/2026 — Portage des commandes physiques Mode 04/08 (Linux)

- `j1979_clear_cli.py` et `j1979_evap_cli.py` sont remplacés par des points d'entrée C++20 dans le CLI natif, reliés au moteur partagé SocketCAN, au journal CM/1, aux exports natifs et aux deux confirmations FR/EN. Les anciens noms de commandes deviennent des alias de l'exécutable natif dans `make install` et dans les deux paquets Debian. Aucun interpréteur Python n'est invoqué par ces commandes.
- Audit statique des 78 fichiers Python au SHA `9b7c102e3c0c89ecbcbf72cc0563e2ae2131f88d` : seuls les deux tests spécifiques importent les anciens modules CLI. Leurs scénarios de refus, arguments et non-écrasement sont portés vers les tests CLI natifs ; les tests historiques du moteur Python restent présents à ce stade. Les deux modules CLI et leurs entrées pyproject sont retirés ensemble. Les recettes publiques sont raccordées aux commandes natives. Le schéma de sortie est volontairement natif, enrichi de métadonnées ; il n'est pas identique aux anciens schémas JSON. Les inspecteurs historiques restent disponibles.
- Le journal privé fixe dans le dossier parent du rapport empêche un simple changement de nom de sortie de contourner le marqueur de récupération. Les protections natives restent en place. Aucun test ni build exécuté dans ce lot ; pas de recette véhicule, fusion ou publication.

### 02/12/2026 — Retrait du moteur historique Python Mode 04/08

- Audit statique des 76 fichiers Python au SHA `2974dde6918199950b319ba64b94e2489bd47152` : `clear_recipe`, `evap_recipe`, `run_clear` et `run_evap` ne sont utilisés que par leurs propres modules et suites spécifiques. Les parcours Linux natifs et les moteurs Android/Windows/firmware existants sont conservés.
- Les cas de régression Python sont raccordés aux tests C++ du moteur partagé (VIN, vitesse/régime, revérification, inventaire EVAP, refus et absence d'ACK, préservation des DTC permanents, baseline manquante, lecture partielle, séparation lecture seule) et aux tests du pont Linux (projection du rapport ELM, consentement et cible physique). Suppression des deux méthodes de mutation et de l'ancienne recette EVAP de `j1979.py`, du module `j1979_clear.py` et des deux suites Python remplacées. Les fonctions de lecture et Freeze du module partagé Python restent inchangées en attente de leur propre portage. Aucun changement USB Live.
- Inventaire attendu après retrait : 73 Python (21 modules J1979, 17 tests J1979, 35 hors J1979). Tests rédigés mais non exécutés ; pas de qualification matérielle ni de gate intermédiaire. Les rapports natifs conservent les trames et leurs interprétations, pas une reproduction octet à octet de l'ancien JSON.

### 02/12/2026 — Portage du CLI USB Live CU/3 et des preuves CL/1

- Les six actions de `j1979_live_native_cli.py` sont raccordées au CLI C++20 (`camarodiag-native live-native`), alias historique natif installé par Makefile et les paquets Debian. Capture sur le transport CU/3 existant, vérification portable complète/préfixe et CSV brut sur les relecteurs existants ; aucune duplication de moteur. Les arguments historiques, l'aide, les codes 0/7/2, le plafond de rapport 128 Mio et les sorties exclusives sont conservés pour les nouveaux rapports natifs.
- Le transport USB CU/3 de production réserve la capture avant l'accès série exclusif, calcule l'empreinte des octets retenus, conserve un octet inattendu après le terminal, remonte durée/annulation et contrôle les fermetures. Le rapport Live est lié à ces octets et au profil approuvé ; pas de preuve matérielle déduite d'un HMAC. Les échecs avec plan valide peuvent être exportés et comparés comme échecs, sans données qualifiées ni réussite ; les textes d'erreur historiques Python ne sont pas garantis identiques. Les sorties partielles sans plan valide restent des enveloppes forensiques. Aucun changement de fonctionnalité USB Live ni de firmware.
- Audit statique des 73 fichiers Python au SHA `9c00af3f8f5205cf46cbaf17f87d90e42579a87e` : seul `test_j1979_live_native.py` importait le CLI. Suppression du CLI et de son entrée pyproject après portage des régressions CLI, falsifications préfixe et captures synthétiques fragmentées sur le transport de production ; conservation du module Python `j1979_live_native.py` et de ses tests métier restants jusqu'au rapprochement complet du parseur. Le bureau Linux utilise déjà `--j1979-live-usb-native` et les inspecteurs CL/1 portables. Android conserve l'opération `NativeUsbFunctionalPanel` et son callback natif. Aucun écran supplémentaire.
- Inventaire attendu : 72 fichiers Python (20 modules J1979, 17 tests J1979, 35 hors J1979). Tests rédigés mais non exécutés, aucun build/gate, fusion, APK ni qualification véhicule. Limites d'acceptation des anciens rapports d'échec à vérifier au gate final.

### 02/12/2026 — Retrait du moteur historique Python CU/3 / CL/1

- Audit statique des 72 fichiers Python au SHA `079270389025f5621d395b1760d62e816a4073f0` : seuls le module `j1979_live_native.py` et ses propres tests utilisent ce module ou `NativeLiveProfile`. Les profils et restrictions physiques correspondent au parseur natif (y compris les adresses étendues réservées).
- Transfert des régressions restantes vers les suites C++20 existantes : modifications sémantiques malgré CRC recalculé, troncatures, ordre des observations et PID, terminal omis ou prématuré, préfixes corrompus, vraie limite de 16 Mio, séparation HMAC CU/3 et profil physique. Les tests utilisent les mêmes moteurs que les commandes de production, sans duplicata. Retrait du module et de sa suite Python. Le CLI et les interfaces natives restent en place.
- Inventaire attendu après retrait : 70 fichiers Python (19 modules J1979, 16 tests J1979, 35 hors J1979). Tests rédigés non exécutés ; pas de gate, compilation, validation véhicule, fusion ou publication. La compatibilité des anciens textes d'échec JSON reste à qualifier au gate final.

### 02/12/2026 — Portage maintenance fonctionnelle J1979 legacy (Modes 04/08)

- Le CLI historique `j1979_legacy_mutation_cli.py` est raccordé au moteur natif C++20 déjà partagé avec le bureau Linux : `camarodiag-native legacy-mutation`, alias `camarodiagconnectors-j1979-legacy-mutation` dans Makefile et paquet Debian. Les paramètres historiques (port, baud, protocole 1..5, opération, VIN, moteur, sources CSV, sortie, consentement et langue) restent disponibles. Les cinq transports J1850 PWM/VPW, ISO 9141-2, ISO 14230-4 slow/fast et les deux opérations sont conservés, sans duplication de recette. Aucun changement de fonctionnalité USB Live.
- Le moteur conserve la vérification fonctionnelle par source, le VIN, l'immobilité, la référence durable, la revérification, l'intention durable et l'unique mutation. Les réservations exclusives utilisent le composant natif partagé et sa vérification de contenu ; aucun changement de fichier après réservation ne doit autoriser une nouvelle émission. Les résultats d'EVAP ne prouvent jamais un test de fuite. Le rapport native conserve désormais les déclarations de port, baud, version, variante, sources et horodatages UTC ; ces déclarations sont contrôlées entre les trois journaux, sans attester une origine physique.
- `verify-legacy-mutation` accepte les anciens rapports Python et les nouveaux rapports natifs, avec intention et VIN indépendant pour le format natif. Le bureau réutilise la même commande et son champ d'intention facultatif ; les anciens rapports restent vérifiables. Les nouveaux rapports utilisent volontairement le schéma natif `camarodiag-j1979-legacy-maintenance-linux-v1` avec contrôles et observations supplémentaires, et non une réémission exacte des anciens JSON. La baseline native est intitulée BASELINE, pas BASELINE_SAVED. Le port série reste limité aux périphériques et débits admis par le moteur Linux existant.
- Audit statique des 70 fichiers Python au SHA `0bc332affb3c2f056213519978d1c9ddd7ca88a5` : les seuls appels à `mutation_recipe` et `run_vehicle_mutation` proviennent du module, de son CLI, de la méthode de LegacyElmSerial et de leur suite. Portage des régressions restantes (sources étrangères, changement de portée, VIN, mouvement, référence/intention non durables, annulation, ACK incomplet, perte après ACK, DTC permanent/pending, EVAP ambigu, métadonnées et CLI). Retrait des deux modules, de la méthode Python et de la suite remplacée. Les lectures legacy et les autres méthodes de LegacyElmSerial sont conservées.
- Inventaire attendu : 67 fichiers Python (17 modules J1979, 15 tests J1979, 35 hors J1979). Tests rédigés non exécutés ; pas de compilation, recette physique, gate intermédiaire, release ou fusion. La compatibilité des consommateurs externes qui exigent strictement l'ancien schéma de sortie reste à qualifier.


### Retrait du CLI Python hors ligne

Les quatre dernières commandes (`verify-recovery`, `verify-recovery-report`,
`verify-recovery-history`, `verify-recovery-history-report`) passent par
`camarodiag-native` ; le script de distribution `camarodiagconnectors-offline`
et son module sont supprimés. Les rapports Python historiques restent
vérifiables, y compris l'ancien identifiant de schéma mal orthographié.
Après migration, un historique négatif renvoie 2, sans écraser un rapport
existant ni modifier les dossiers sources. Les bibliothèques et tests
Python de référence restent en place pour la parité restante.

### Contexte du cycle J1979 et corrections carburant

Le rejeu CAN historique réutilise le décodeur natif du PID 41 et rejette
les réponses affirmées positives qui ne respectent pas la structure du
cycle courant. Les PID 4F/50 mal formés ne sont plus acceptés comme
lectures brutes valides ; une réponse enregistrée en échec demeure
consultable. Les tests natifs reprennent les cas du fichier Python retiré :
contexte d'un seul calculateur, état des moniteurs, corrections par banc,
acquisition live et export CSV avec ou sans disposition des sondes
confirmée. Le module Python reste utilisé par les anciennes commandes.


### Scan CAN physique : première commande de remplacement autonome

`camarodiag-native scan-can` raccorde les options et le résumé usuels de
`j1979_cli` au moteur physique C++20 partagé, sans nouveau moteur ni
modification de l'USB. L'absence de VIN déclenche la découverte brute
avec conservation du VIN observé. Une ouverture impossible laisse un
rapport natif borné, sans observations, dont la cohérence peut être
contrôlée hors ligne. Le fichier Python est conservé tant que les
consommateurs de l'ancien schéma plat n'ont pas été rapprochés ; le
nouveau rapport décrit la séquence native incluant le VIN final.


### Retrait du lecteur binaire CJ/1 Python

Les captures CJ/1 hors ligne passent uniquement par le moteur natif
(`export-j1979-capture`, `verify-j1979-capture`). Le module Python a été
réduit au décodage des réponses unitaires et au résumé des scans encore
actifs ; le lecteur binaire, le rejeu et les tests CJ/1 Python sont retirés.
Les tests C++ couvrent les rapports plats, les DTC, les moniteurs, les
identifiants, le kilométrage et les préfixes intègres de captures abîmées.
Le natif ne reprend pas l'ancien statut positif Python pour un CALID
mal formé : la capture source reste intacte et seules les observations
antérieures valides sont exportées. La comparaison hors ligne n'atteste
ni l'origine physique ni l'authenticité du connecteur.

### Retrait du journal SQLite Python

Le journal SQLite de référence est maintenu uniquement en C++20. Les
fichiers historiques gardent leur schéma. Le test natif couvre les
transitions, une interruption de processus avant et après validation du
journal, et l'interdiction de reprendre automatiquement une phase incomplète.
`inspect-programming-journal --input CLOSED.sqlite` expose l'historique et
l'état sur une copie bornée en mémoire, sans modifier le fichier ni ouvrir
un canal de diagnostic. La présence d'un journal de travail SQLite fait
refuser l'inspection. Ce résultat ne qualifie ni une intervention sur un
calculateur ni la durabilité sur un matériel particulier.


### Retrait du moteur d'enregistrement live legacy Python

`record-legacy-live` utilise uniquement le moteur C++20 partagé. Les
archives JSON historiques restent relisibles par `verify-live` et
`export-live-csv`. Le rejeu compare désormais la liste des autres sources
déclarées aux trames ELM reçues lors d'un enregistrement complet. Il ne
prend jamais une réponse d'une autre source pour un échantillon du
calculateur sélectionné. Les cas Python sont portés dans les tests natifs
(les cinq protocoles, le VIN fragmenté, les trames invalides, les silences,
le brut et la largeur admissible). L'USB Live n'est pas modifié.


### Retrait du moteur d'enregistrement live SocketCAN Python

Le chemin de production `record-live` et les exports `verify-live` /
`export-live-csv` utilisent le moteur C++20. La référence Python et ses
tests d'acquisition sont remplacés par les suites natives (cadence et
progression, mesures multicanaux, délais et réponses négatives, identité
finale et maintien des échantillons bruts). Le rejeu historique refuse
désormais qu'un timeout revendique une réponse applicative ; les réponses
tardives peuvent toujours être conservées comme non testées. Le format
CSV historique continue de distinguer l'absence de mesure d'un zéro.
Aucun changement du chemin USB Live.


### 03/12/2026 — Contrôle du PID 50 et inventaire Python restant

- Alignement de l'admission native J1979 Mode 01 PID `0x50` sur la référence Python `j1979_scaling_context.config_data` : les quatre octets de configuration sont requis, mais les octets B, C et D doivent rester nuls. Le contrôle commun `j1979_projection.cpp` s'applique au décodage CAN et le scan ELM legacy le réutilise via `j1979_legacy_shape.cpp`, sans nouvelle implémentation parallèle. PID `0x4F` conserve ses quatre octets configurables. Tests synthétiques ajoutés aux suites `test_j1979_projection.cpp` et `test_j1979_legacy_decoding.cpp` (valides, réservés et troncatures).
- Inventaire de l'arbre Git **non tronqué** au commit `26de9b149bcd48fcf9f6cc6690e1efe0e5aea0ee` : **29 fichiers .py** restant dans le dépôt, dont 20 modules (`15` J1979, `4` DoIP, `__init__.py`) et 9 tests (`6` J1979, `3` DoIP). Les trois points d'entrée Python du `pyproject.toml` (DoIP, J1979 CAN et J1979 legacy) sont encore déclarés ; ni la clôture J1979 ni la migration globale ne sont acquises.
- Le retrait des points d'entrée doit attendre la parité de leurs rapports historiques, des consommateurs externes, des refus d'admission et des parcours réels. Les fonctions USB Live et les moteurs natifs existants sont conservés. **Aucune compilation, suite native, CI, validation véhicule, fusion ou publication exécutée durant ce contrôle.**


### 03/12/2026 — Parité des scans ELM J1979 et conservation des réponses tardives

- L'acquisition native `j1979_legacy_scan.cpp` ne confond plus une réponse reçue après la limite globale avec un succès. Les octets ASCII effectivement retournés par l'adaptateur sont conservés dans le journal brut de la requête, mais la lecture est marquée `NOT_TESTED / LATE_RESPONSE`, sans PID accepté, sans mesure, sans attribution ECU ni conclusion sur le véhicule. L'annulation locale reste `CANCELLED` sans inventer de réponse.
- Le codec LSR/1 `j1979_legacy_scan_wire.cpp` admet ces octets uniquement si la requête avait débuté **avant** l'expiration du budget et si les octets sont arrivés à/après cette limite ; le CRC, les bornes, le rejeu strict, la politique d'accès en lecture seule et la séparation des traces restent en vigueur. Les réponses déjà expirées avant émission, les états transport/annulation avec des octets, les faux ACK et les horodatages incompatibles sont refusés.
- Les régressions C++ reprises de Python couvrent expiration, réponse brute tardive, annulation et arrêt immédiat, mesures de refroidissement anonymes distinctes, RPM tronqué, DTC avec bourrage nul, moniteurs/freeze anonymes, puis un scan sélectionné dans **les cinq** transports ELM legacy (J1850 PWM/VPW, ISO 9141-2, ISO 14230-4 slow/fast). Les réponses de sources voisines ne peuvent fournir VIN, DTC ni mesure à la source choisie ; un VIN fragmenté incomplet bloque le scan avant les lectures suivantes.
- Inventaire de l'arbre Git complet au SHA `0e1ae353293ba8d8f09c171db429f0021a6c11e8` : **26 fichiers Python** restants, dont **18** J1979 (14 modules, 4 tests) et **8** autres (5 modules, 3 tests). Les trois points d'entrée Python de `pyproject.toml` restent déclarés. La fermeture J1979 attend toujours la compatibilité des CLI/rapports historiques, les consommateurs et le gate de tests natifs.
- Les nouveaux tests sont **écrits, pas exécutés** : aucune compilation complète, CI, recette physique, fusion ou publication dans cette tranche. Les anciens tests Python et tous les chemins USB Live sont conservés jusqu'à validation de la parité.


### 03/12/2026 — Audit des consommateurs Python avant suppression

Le vérificateur de migration existant `tools/admin/verify-python-migration.cjs` propose désormais l'option `--consumers` pour identifier, par module Python suivi par Git, les **importations statiques internes** et les points d'entrée `[project.scripts]` encore actifs.

```sh
node tools/admin/verify-python-migration.cjs --consumers
node tools/admin/verify-python-migration.cjs --consumers --json
node tools/admin/verify-python-migration.cjs --check-references
```

Cette observation complète `referenceAudit` sans modifier la règle `--strict` : un module sans importateur Python visible n'est **pas** déclaré migré ni supprimable. Les importations dynamiques, processus externes, usages natifs, intégrations hors dépôt et fichiers illisibles sont explicitement distingués. Deux régressions Node.js contrôlent les importations directes et depuis le paquet, les alias, le rattachement aux commandes et l'exclusion des appels dynamiques. Un contrôle isolé de la fonction a été exécuté localement avec Node.js, sans compilation Linux native du dépôt.

Réconciliation des modules J1979 encore présents (chemins natifs candidats existants, **non** équivalence attestée) :

| Référence Python | Implémentations natives à rapprocher | Validation avant suppression |
| --- | --- | --- |
| `j1979.py`, `j1979_cli.py` | `j1979_can.cpp`, `j1979_can_cli.cpp`, `main.cpp` | Contrats CLI, sortie historique CAN, refus et consommateurs |
| `j1979_legacy.py`, `j1979_legacy_cli.py` | `j1979_legacy_scan.cpp`, `j1979_legacy_report.cpp`, `main.cpp` | Sorties sélectionnées et anonymes, compatibilité JSON, ELM série |
| `j1979_legacy_discovery.py`, `j1979_legacy_frames.py` | `j1979_discovery.cpp`, `j1979_legacy.cpp` | Tous transports, checksums, attribution par source |
| `j1979_multi_signal.py`, `j1979_status.py` | `j1979_multi.cpp`, `j1979_status.cpp` | Décodage et projection sans identité inventée |
| `j1979_drive_cycle.py`, `j1979_scaling_context.py` | `j1979_context.cpp` | Contexte Mode 01/02, PIDs configurables, trames inconnues |
| `j1979_monitor_scaling.py`, `j1979_legacy_monitor.py` | `j1979_monitor_scaling.cpp`, `j1979_legacy_monitor.cpp` | Direction de limites, données codées, verdict absent |
| `j1979_vehicle_info.py` | `j1979_vehicle_info.cpp`, `j1979_legacy_info.cpp` | Comptages Mode 09 et séquences fragmentées |
| `j1979_campaign_evidence.py` | `j1979_native_can_inspection.cpp`, `j1979_legacy_report.cpp` | Preuves brutes, pertes/erreurs et formats historiques |

Le retrait des références Python et de leurs tests n'interviendra qu'après qualification groupée, relecture des consommateurs et comparaison avec les contrats natifs réels. Aucun chemin USB Live supprimé ; pas de fusion/release.

### 03/12/2026 — Preuve CI ciblée et retrait du test Python legacy remplacé

- Le contrôle ciblé Linux/Windows `V48 targeted native host UI compilation` (exécution GitHub `47110266408`, commit `05655767b142e2965eef0677763ad362f20e2463`) est **réussi** sur les deux hôtes. Les commandes exécutées comprennent `test-j1979-legacy`, `test-j1979-legacy-decoding`, `test-j1979-legacy-scan`, `test-j1979-context`, `test-j1979-projection` et les tests du pont Windows. La précédente exécution `47109983302` avait identifié une erreur de conversion `string_view` vers `std::string` dans quatre fixtures `ScanCapture`, corrigée avant ce contrôle. Il s'agit de tests synthétiques, non d'une recette sur véhicule.
- Les **cinq** cas de `test_j1979_legacy_boundaries.py` sont désormais couverts par `tests/test_j1979_legacy_scan.cpp` (réponse PID00 tardive, interruption et préfixe, mesures anonymes avec largeur erronée, DTC/padding nul, monitor et freeze anonymes). Ce fichier Python de tests a été retiré après ce succès. Les autres modules Python de production restent présents jusqu'à qualification de leurs consommateurs.
- `build.gradle.kts` fournit désormais un seul décodeur XML sécurisé partagé pour les clés FR/EN et les contrôles Lint Debug/Release, plus un rapport de taille APK via `ZipFile` JDK. Les deux workflows Release ont perdu **trois** blocs Python propriétaires ; les étapes de signature APK ne sont pas modifiées. La compilation Gradle Android ciblée est distincte et ne constitue pas une publication Release.
- L'audit JavaScript `--embedded` a été renforcé pour repérer aussi les scripts Python appelés directement et `pytest`, en plus des `python -m` et des heredocs. Les appels externes nécessaires à PlatformIO et à la gestion de l'interpréteur sont signalés à part. Le statut de clôture Python ne devient pas vrai par simple suppression de `.py` alors que des scripts exécutables sont encore référencés.


### 03/12/2026 — Parité native legacy/J1979 et DoIP double lecture

- **SAE J1979 ELM legacy** : `test_j1979_legacy_scan.cpp` reprend sur les cinq protocoles J1850 PWM/VPW, ISO 9141-2 et KWP2000 slow/fast les cas Python de scan sélectionné PID 01 (readiness), PID 05 (température), PID 0C (régime), DTC 03/07/0A, Mode 06 (limites brutes) et disponibilité Mode 08 sans commande de contrôle. Les valeurs d'autres ECU ne deviennent pas des mesures du calculateur sélectionné. Tests complémentaires : PID00 contradictoire et CRC corrompu, protocoles incohérents, abandon lors de la disparition du prompt ELM, VIN anonyme incomplet et octets reçus après la limite globale.
- **DoIP natif** : le moteur existant `Session::capture_region` et les suites `test_doip_wire.cpp` / `test_doip_archive.cpp` couvrent désormais la comparaison de deux lectures, les cinq revérifications d'identité, l'interruption avant publication si le DID d'identité change, la fermeture de session, l'exclusivité de l'archive, et l'immuabilité de la plage approuvée même si un callback modifie le profil du demandeur. Aucun moteur de capture parallèle ajouté.
- **Validation exécutée** : GitHub Actions `V48 targeted native host UI compilation`, run `47116894848` au SHA `5383ad147a056c0fa5372dd26ff10e35af6ba733`, **succès sur Linux et Windows**. Côté Linux, `test-doip-wire` et les cibles J1979 legacy, contexte, projections et décodeurs ont été compilées et exécutées ; côté Windows, suite de pont native Debug. **Aucun test matériel, ni gate de clôture du protocole, ni publication.**
- Le fichier `connectors/host/python/tests/test_doip_capture.py` a été retiré après ce contrôle. Les modules `doip_capture.py`, `doip_archive.py`, les trois CLI Python déclarés et les tests non migrés restent pour conserver les contrats fonctionnels.
- Inventaire exhaustif Git non tronqué au commit `5e96216f5104db2146907346c93a838490307511` : **23 fichiers .py** restants, soit **19 modules** et **4 tests**, dont **17 J1979**, **5 DoIP** et **1 `__init__.py`**. Les fonctions USB Live sont inchangées.

## SAE J1979 — synthèses legacy natives et disponibilité CAN partagée (03/12/2026)

Le rapport natif existant (`j1979_legacy_report.cpp`) propose maintenant, **sans nouveau moteur**, les champs `expected_protocol`, `observed_protocol`, `scope`, `responder_attribution`, `declared_vin`, `observed_vin`, `vin_match`, `stop_reason`, `cancelled` et `duration_ms`. Les inventaires contiennent un état explicite et `advertised_control_tests` liste **uniquement** les capacités annoncées par la page de disponibilité Mode 08 ; aucune commande Mode 08 de commande d'actionneur n'est envoyée.

Les synthèses `dtc_modes` (03/07/0A), `freeze_triggers`, `monitor_records` (modes 05/06, octets bruts) et `measurements` (index de réponse) sont projetées depuis les observations déjà retenues dans le moteur C++20. La source reste `null` pour les lectures sans en-tête ELM ; elle est liée à la source sélectionnée uniquement si le VIN est finalement revérifié. Les agrégats d'ECU différents ne sont jamais réunis. En particulier les DTC en réponse anonyme restent des vecteurs séparés, et un Mode 06 legacy n'acquiert pas par défaut les échelles CAN.

La **disponibilité antipollution Mode 01 PID 01** est décodée par **un unique sérialiseur** `cd::j1979::readiness_json` (`j1979_status.cpp`), employé maintenant par les scans legacy sélectionnés, l'inspection/relecture historique et l'export **SocketCAN ISO-TP** `j1979_can.cpp`. Une réponse négative, mal dimensionnée, anonyme, ou un VIN non déclaré ou changé empêche d'affirmer la disponibilité de cet ECU. Cette projection ne prouve ni couverture du véhicule entier ni conformité antipollution.

**Contrôles exécutés** : `V48 targeted native host UI compilation`, run `47121633948`, au commit `6ba0ad4622ecbb40476569dc88916791ec026382`, résultat **Linux et Windows SUCCESS**. Le parcours Linux compile et exécute notamment `test-j1979-can`, `test-j1979-legacy`, `test-j1979-legacy-decoding`, `test-j1979-legacy-scan`, `test-j1979-legacy-scan-history` et `test-j1979-projection`; le contrôle Windows exécute les tests du pont natif. Le contrôle intermédiaire `47120156885` a détecté un doublon de clé JSON ; celui-ci a été corrigé avant les passages verts suivants.

**Limites conservées** : les schémas de fichiers natifs diffèrent encore des anciens exports Python et la parité intégrale des CLI, de tous les consommateurs et services J1979 n'est pas déclarée. Les 3 `[project.scripts]` Python du paquet hôte demeurent nécessaires jusqu'au remplacement de leurs contrats ; rien ne justifie encore de retirer ces modules de production. Inventaire Git exhaustif au même commit : **23 fichiers Python** (19 modules, 4 tests ; 17 rattachés à J1979, 5 à DoIP, plus l'initialiseur du paquet). Les fonctions USB Live ne sont ni remplacées ni supprimées. La PR #117 reste ouverte ; aucun gate global de clôture, essai physique, merge ou release.


## 03/12/2026 — Source legacy ELM sans VIN déclaré et retrait du test Python

Le moteur Linux C++20 existant `scan_selected` autorise désormais la sélection explicite d'une adresse de réponse ECU en lecture seule, **même sans déclaration préalable de VIN** (fonction historique de `j1979_legacy.py`). Le CLI natif `--j1979-legacy --source 10` accepte le cas avec et sans `--vin`. Il conserve l'initialisation ELM à protocole fixe, le consentement interactif, la séparation des trames par source, l'inventaire des capacités, les moniteurs et les DTC, ainsi que le contrôle final du protocole.

En cas de VIN communiqué par l'ECU, une nouvelle lecture en fin de campagne doit confirmer sa stabilité avant de projeter une mesure identifiée. Si le calculateur n'annonce aucun VIN et qu'aucun VIN n'a été déclaré, le rapport reste un **relevé brut d'une adresse de réponse**, avec `vin_match=NOT_REQUESTED`, `declared_vin=null`, `observed_vin=null`, `identity_rechecked=false` et `physical_vehicle_verified=false`. Une campagne sans VIN ne produit **aucun** journal ni capture LSR/1 (cette archive reste liée à un VIN explicitement déclaré). Toutes les commandes de contrôle Mode 08 et d'effacement Mode 04 demeurent interdites pour ces scans.

Le rapport natif fournit désormais des valeurs historiques distinctes `stop_reason=VIN_UNVERIFIED` et `stop_reason=VIN_MISMATCH` lorsque l'utilisateur a déclaré un VIN, **sans modifier** les chaînes d'erreur internes utilisées pour le rejeu. Les tests couvrent les cinq transports ELM legacy avec et sans VIN déclaré, l'absence de VIN annoncée en Mode 09, les fragments VIN étrangers, les collisions de PID00 entre calculateurs et l'arrêt avant lectures DTC/mesures lorsque l'identité déclarée échoue.

La compilation native du CLI est testée dans le CI ciblé, avec vérification du refus d'une capture sans VIN, du refus d'écrasement d'un rapport existant et d'une destination par lien symbolique **avant tout accès au port série**. Cette preuve n'est ni une recette sur véhicule ni une simulation intégrale de port série. Les suites Linux/Windows du [run 47124786635](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47124786635), SHA `ee1a4dd5cc23ef7c730bf1e98ed438d2da07794e`, sont **SUCCESS**.

Après rapprochement de ces contrats, les huit tests de `connectors/host/python/tests/test_j1979_legacy_source.py` sont couverts par les suites natives et le fichier Python historique est retiré ; le code de production Python demeure accessible pour la migration des CLI restants. Inventaire Git non tronqué au commit `b77a8673e4bc9f34f501e2f2355c8e5721354474` : **22 fichiers Python**, dont **19 modules** et **3 tests**, **16 liés à J1979**, **5 à DoIP** et **1 initialiseur de paquet**. Aucune suppression USB Live, fusion ni publication ; J1979 n'est pas clos et aucun gate final n'a été lancé.


## 03/12/2026 — Deuxième suite Python legacy migrée, 21 fichiers Python restants

Le fichier `connectors/host/python/tests/test_j1979_legacy.py` (six méthodes de test) a été retiré **après** le portage de ses scénarios vers les moteurs et tests C++20 existants. La suite `test_j1979_legacy_scan.cpp` couvre les cinq protocoles ELM327 legacy en mode anonyme et avec source sélectionnée, la lecture seule de la disponibilité Mode 08 y compris lorsque le bit de test 01 est annoncé, le refus d'émettre le contrôle `08010000000000` ou l'effacement `04`, les réponses DTC remplies de zéros, les échos de commandes, `SEARCHING...`, les données `NO DATA`, les trames malformées, les protocoles incohérents, l'identification VIN incomplète et l'arrêt sur perte du prompt de transport.

La CLI Linux réellement compilée `camarodiag-native` reprend l'export exclusif du Python : `--j1979-legacy` anonyme, `--j1979-legacy --source 10`, et découverte PID 00, sans jamais écraser un rapport existant ni suivre un lien symbolique. La suite CI utilise un pseudo-terminal pour le consentement et un port série inexistant, donc **aucun ECU connecté**. Elle vérifie l'échec transport honnêtement exporté, `declared_vin=null`, `vin_match=NOT_REQUESTED`, `completed=false`, `physical_vehicle_verified=false`, et l'absence de capture LSR/1 sans VIN déclaré. Le budget configuré est conservé même lorsque la connexion série échoue.

**Preuves CI** : le run hôte natif **47126193824** sur `12ae12f144b10502ee0eea8763581197d367a819` et le run **47126369601** sur `cb2e795a28e7eb616b3e7119c558b979e734b2b0` ont tous deux terminé **Linux SUCCESS et Windows SUCCESS**. Des régressions intermédiaires de compilation des tests C++20 (`-Werror=range-loop-construct`, fixture `control_available` dans une fonction incorrecte) ont été corrigées avant ces résultats verts. La validation ciblée post-retrait du fichier Python reste une opération distincte ; cette étape ne représente pas le gate final du protocole.

Inventaire Git non tronqué au commit `a849935cb6aff7028a16dfe641e54e270a6a2c7e` : **21 fichiers Python restants** (19 modules de production et 2 fichiers de tests : `test_j1979.py` et `test_doip.py`), dont **15 liés à J1979**, **5 liés à DoIP**, et `__init__.py`. Les commandes de production Python `camarodiagconnectors-j1979`, `camarodiagconnectors-j1979-legacy` et `camarodiagconnectors-doip` restent présentes pour la migration de leurs derniers contrats. Aucune fonction USB Live supprimée ; PR #117 ouverte sans merge ni release.


## 03/12/2026 — J1979 SocketCAN C++/CLI : retrait des 13 tests Python CAN

La suite native **`test-j1979-can`** conserve désormais les mêmes cas d'échec que `connectors/host/python/tests/test_j1979.py` : réponses 09 VIN tronquées, Mode 03 DTC malformés, NRC 0x78 non terminé, PID RPM incohérent, annulation après une première lecture VIN, expiration stricte de budget, réponses tardives, variation du VIN à la lecture finale, absence de lecture mutatrice et conservation des observations si la fermeture ISO-TP échoue après un scan réussi. La routine de production `j1979_can_note_transport_close_failure()` est appelée par le CLI natif ; le test C++ vérifie le rapport final `completed=false`, les VIN et octets/étapes d'origine conservés, `stop_reason=TRANSPORT_CLOSE_ERROR` et `physical_vehicle_verified=false`.

Les suites **`test-j1979-isotp`** (vrai transport local UNIX datagram, jamais de véhicule : files d'attente périmées ou occupées, réponse positive tardive, NRC, réception mal appariée, rejet de paires CAN non physiques avant toute ouverture) et **`test-j1979-monitor`** (79 UASID explicitement déclarés, signés et non signés, borne stricte des octets, unités et absence de verdict de monitor) sont exécutées dans le même gate Linux. L'existant `test-j1979-can` couvre également l'odomètre PID A6 uniquement annoncé, la séquence des modes, l'InfoType 09/01 conservé en `RAW`, le Mode 08 disponibilité positive mais aucun actionnement, la lecture seule et la corrélation de l'ECU sélectionné.

La validation CLI exécute le **vrai** `camarodiag-native --j1979-can` avec approbation locale simulée via pseudo-terminal et interface réseau inexistante `cdnoif0000` : interdiction d'écraser un JSON ou de suivre un lien symbolique, et restitution d'un rapport sans VIN déclaré avec `TRANSPORT_UNAVAILABLE`, aucune étape inventée et aucune authentification physique revendiquée. Cette vérification d'un canal absent **n'est pas** une recette ECU réelle.

**Preuve ciblée** : workflow hôte [#47142317298](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47142317298), SHA `dc2a1c7a3f6ccadf04fc0bf8dd3b1134b53f74f5`, verdict **Linux SUCCESS / Windows SUCCESS**, y compris compilation complète du CLI et les tests J1979 CAN, ISO-TP, Mode06, ELM legacy. Après passage au vert, le fichier de référence `connectors/host/python/tests/test_j1979.py` (13 cas) a été supprimé.

L'inventaire Git non tronqué au commit `42cf43828028e8b20221e19b2d1c3217e145c9c0` comporte désormais **20 fichiers Python** : **19 modules de production** et **1 suite de test `test_doip.py`**, soit **14 fichiers J1979**, **5 fichiers DoIP** et l'initialiseur `__init__.py`. Les modules Python de production et les 3 points d'entrée console restent volontairement en place tant que leurs consommateurs ne sont pas tous passés au natif. Aucun doublon de moteur ajouté, aucune fonctionnalité USB Live supprimée, pas d'essai réel sur véhicule, pas de gate de livraison global, de fusion ni de release.


## 03/12/2026 — Projection Mode 08 CAN et migration DoIP DTC/NACK

Le rapport J1979 natif SocketCAN `j1979_can_write_json_transport` expose maintenant `advertised_control_tests` depuis la **page de disponibilité** Mode 08 déjà lue par le moteur C++20. Cette liste est publiée uniquement si l'inventaire Mode 08 est `COMPLETE` ; si le support est partiel, aucune capacité n'est affirmée. Le moteur ne transmet jamais `0801` ni d'autre requête d'actionnement Mode 08. Les tests natifs `test-j1979-can` distinguent `[]` et `[1]` tout en vérifiant les requêtes réellement envoyées et l'identité VIN.

Dans `test-doip-wire`, le portage progressif du **dernier test Python `test_doip.py`** couvre désormais : réponse UDS 0x19/02, drapeaux de DTC *test failed/pending/confirmed* rapportés et non déduits, filtrage de statut indisponible sans faux résultat, rejet de DTC dont les bits ne sont pas annoncés, NACK DoIP générique de longueur exactement 1 avec code 0..4, et refus d'attribuer un NACK à un statut de passerelle de version différente. Ces vérifications sont purement logicielles. Les tests DoIP de découverte IPv4/IPv6, TLS, inventaires multi-ECU, séquences et archives restent nombreux ; **`test_doip.py` n'est pas supprimé**.

Le contrôle intermédiaire 47143334614 a relevé un avertissement C++ `-Werror=range-loop-construct` dans un nouveau scénario NACK ; la boucle a été corrigée dans `6bc6b62c4af87b3881f9df2d8db9fb57de6baeb0`. Le run 47143692928 a déjà passé la compilation `test-doip-wire`, les régressions J1979 CAN/ISO-TP/Mode06 et l'audit Node Python, avec le pont Windows vert ; la suite CI complète et le contrôle du nouveau champ Mode08 sont suivis séparément. Le dernier contrôle ne doit pas être présenté comme matériel ou gate de livraison final.

Inventaire maintenu : **20 fichiers .py** (19 modules de production et `test_doip.py`), dont **14 J1979**, **5 DoIP** et **1 `__init__.py`**. Les CLI historiques de production ne sont pas retirés sans migration des points d'entrée et consommateurs. Aucun changement USB Live, fusion ou release.

## 04/12/2026 — Raccordement des acquisitions physiques et des projections historiques

- Linux C++20 : `scan-can --historical-output NEW.json` publie une projection des mêmes observations du scan natif (aucune seconde acquisition). Les anciens calculs Python d'évidence applicative, inventaire, mesures, DTC, Mode 06, statuts, contexte de mise à l'échelle, multi-signal et cycle sont réutilisés via les décodeurs historiques natifs existants. Les réponses tardives/FAILED ne sont pas promues ; les projections sont retenues sans VIN déclaré et doublement contrôlé. Le schéma distinct ne prétend pas reproduire l'ordre de la recette historique. Les destinations sont réservées avant l'ouverture du canal ; le test CLI couvre un SocketCAN absent, pas un véhicule.
- Android Kotlin : le bouton de scan CAN physique d'un seul ECU est raccordé à `runJ1979PhysicalScanToFile` depuis les tests fonctionnels propriétaire et une découverte de la connexion courante. Le reçu natif privé est exportable avec contrôle de génération, VIN et adresses ; aucun second moteur ni remplacement USB Live. La parité des trois CLI historiques n'est pas déclarée complète.
- Audit kilométrique (hors migration) : données étendues UDS 19/06 à partir des DTC annoncés, hypothèses de conversion distinctes des valeurs validées, heures cumulées distinctes des heures de cycle. Correction du profil J2534 SW_ISO15765_PS à 33333 bit/s et sélection obligatoire de broche 1 avant tout envoi. Référence : SAE J2534-2 et capture MDI GDS2 publique (SavvyCAN #552). Les DID kilométriques et heures propres à la Camaro 2012 restent à identifier. Le pilote matériel doit accepter la sélection de broche ; pas de repli silencieux.
- Inventaire : 20 fichiers Python (14 J1979, 5 DoIP y compris le dernier test, 1 initialiseur). Pas de retrait anticipé des contrats de production. CI ciblé précédent au SHA 11e5a2197a8e8a1fa3e8d1c5df84d65d23071e88 : Android 47316590397 et hôtes natifs 47316580354 réussis ; nouveau lot au SHA 4aad2eb6b38a305c2a6260a70edeee0ebc364d13 à vérifier séparément. Aucun essai physique, merge, release ou gate global.


## 04/12/2026 — Complément GMLAN et migration des tests DoIP

- C++20 : service GMLAN 12, inventaire 1201 et lecture 1202 des seuls identifiants de quatre octets annoncés, avec VIN 1A90 contrôlé avant et après. Réutilisation de la liaison ISO-TP native et du CLI existant `probe-gmlan-identity --failure-records` ; rapport JSON brut, sans interprétation kilométrique ni autorisation de programmation. Les contraintes de paires CAN physiques existantes restent en place ; routes GM hors paires standard non qualifiées.
- Kotlin : annulation après dernier callback de VIN/DID, contrôle strict du format VIN et exclusion des candidats lorsqu'une observation F190 importée contredit le VIN. Tests de régression ajoutés.
- Migration DoIP C++20 : quatre scénarios d'inventaire historiques (échec fermeture, état OBD et NRC, échec du callback trace TCP, échec du callback progression) intégrés aux tests natifs existants. Horodatage JSONL UTC à la microseconde compatible avec le format Python.
- Inventaire de référence inchangé : 20 fichiers Python ; aucun retrait de module, suite de test ou point d'entrée non encore intégralement migré. USB Live intact. Les nouveaux tests sont à vérifier par CI ciblée ; ni recette véhicule, ni fusion, ni release.


## 04/12/2026 — APK kilométrage de recette et portage du journal DoIP

- Le run Android ciblé [47325147869](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47325147869), SHA `3ffdca08308acbc9a9c8c41126761123ab940d13`, a passé la compilation, les tests ciblés GMLAN/km, J1979 et les régressions des écrans. L'APK Debug propriétaire est disponible dans l'artefact GitHub [15835288533](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47325147869/artifacts/15835288533). Recette physique prévue le 07/12 en lecture seule ; aucun nouveau canal Release.
- Le CLI DoIP C++20 existant préserve au mieux sur disque le préfixe JSONL déjà acquis en cas de défaillance, sans masquer l'erreur originale. Les chemins normaux imposent toujours la réussite de la synchronisation et de la fermeture.
- Portage dans `test_doip_wire.cpp` des quatre tests Python de journal : découverte UDP réelle sur boucle locale, non-écrasement et refus de lien symbolique, conservation du préfixe sur timeout, attribution des PDU d'inventaire TCP/UDP au calculateur sélectionné indépendamment du drapeau stderr, refus de collision trace/profil/sauvegarde avant réseau. Le test utilise le véritable CLI natif et une passerelle synthétique locale ; aucun accès véhicule. Raccordement au Makefile et à la CI hôte ciblée, validation à confirmer.
- Inventaire du sous-arbre Python vérifié : 20 fichiers .py, dont 19 modules et la dernière suite `tests/test_doip.py`. Les consommateurs et autres scénarios restant à rapprocher interdisent leur suppression anticipée. Aucune suppression USB Live, fusion, publication ou gate final.


## 04/12/2026 — V49 conditionnée à la migration intégrale ; consoles J1979 natives

- Autorisation propriétaire : APK Release v2.0.49, versionCode 66, seulement après migration first-party complète, raccordement et retrait des anciens modules. V48 publique et Debug kilométrique de recette demeurent inchangés. Le workflow de publication historique reste borné à V48 pour PR117 et nécessitera une adaptation contrôlée à V49 après clôture, avec validation et signature ; aucun lancement Release.
- CI native Linux/Windows [47335291617](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47335291617) : réussite des tests DoIP console JSONL et des régressions précédentes sur `b7a474040bba1743450e341b76664f9bc994cc47`. Quatre méthodes Python DoIP de trace sont retirées après ce résultat ; les autres scénarios restent conservés dans `test_doip.py`.
- Le lanceur natif historique `camarodiagconnectors-j1979` produit désormais dans son unique `--output` le rapport du scan natif avec dates UTC, confirmation opérateur, projections historiques de mesures/DTC, contexte, statuts, Mode 06/09 et preuves applicatives. Aucune seconde acquisition, pas de nouvelle interprétation si le VIN n'est pas déclaré et recontrôlé, et pas d'identification matérielle revendiquée. Le schéma reste natif : la séquence et les protections ne sont pas exactement celles du Python ; ne pas prétendre à une parité binaire. Échec de projection : conservation du rapport natif et statut CLI négatif.
- Le lanceur `camarodiagconnectors-j1979-legacy` restitue directement les métadonnées port/baud/transport/UTC et résumé JSON après fermeture et persistance ; la découverte ne fabrique pas de requête en l'absence d'ouverture ELM. Horodatage UTC microseconde mutualisé dans `native_evidence_io`, également réutilisé pour DoIP.
- Tests CI écrits pour les deux véritables lanceurs sur interface ou port inexistant : rapport privé, absence de fausse observation, pas de duplication de fichier, métadonnées, résumé, interdiction d'écraser. Validation ciblée à confirmer. Les 19 modules de production et le dernier fichier de tests Python restent présents ; aucun retrait prématuré ni suppression USB Live.


## 04/12/2026 — Retrait des 14 derniers modules J1979

- Prérequis : run [47336566478](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47336566478) sur `f2d39e50f9660afc7bf9174a46939524672867ce`, Linux et Windows SUCCESS. Validation des deux vrais lanceurs natifs, des décodeurs, du scan CAN/ISO-TP, du scan legacy, des moniteurs et du rejeu. Le pont Windows C# `ObdJ1979LegacyCli.RunDedicated/RunElm` possède bien un transport série ELM natif distinct de J2534, avec découverte, sélection, scan anonyme et tests des cinq protocoles.
- Inventaire Git non tronqué, contrôle des imports de tous les fichiers Python conservés et des deux points d'entrée. Les 14 derniers modules J1979 (CAN, CLI, legacy et décodeurs partagés) sont supprimés après le remplacement. Les deux scripts du paquet Python et l'extra pyserial sont retirés. Les guides d'utilisation pointent vers les commandes natives Windows/Linux ; les deux alias sont désormais inclus dans les paquets Debian et le contrôle CI vérifie qu'ils se résolvent sur le binaire compilé. L'installation locale de compatibilité reste explicite et refuse un lanceur existant.
- Le commit `7713a5e71808a3f7ddd2e1232710efe590ab0d84` contient exactement **6 fichiers Python** : quatre modules DoIP, `test_doip.py` et `__init__.py`. Aucun module ou test J1979 Python ; un seul point d'entrée Python, DoIP. La CI ciblée post-retrait contrôle l'intégrité des imports restants et interdit la réintroduction de Python J1979. Les références historiques restent dans la documentation et les fixtures d'archives, non exécutables.
- Les schémas natifs et séquences renforcées de contrôle d'identité ne sont pas une réplique octet pour octet des anciens rapports. Les anciens rapports restent inspectables. La suppression du Python J1979 ne clôt pas l'ensemble du périmètre normatif et constructeur ni la qualification physique. USB Live intact. DoIP reste à terminer avant l'APK Release V49 ; aucun gate global, merge ou publication.


## 04/12/2026 — DoIP : découverte et décodeurs DTC historiques

- CI ciblée [47340288371](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47340288371) sur `faebf9b48003ef8f252c3d3b3d60267de3991ee5` : Linux et Windows SUCCESS, y compris le vrai CLI DoIP sur boucle locale. Sept scénarios historiques Python retirés après cette preuve (validation des paramètres, TLS absent, refus typés, DTC permanents, records stockés, inventaire explicite, NACK). Le fichier `test_doip.py` contient 74 méthodes restantes ; les autres méthodes ne sont pas supprimées avant contrôle de leur remplacement.
- Le collecteur natif utilise un seul filtre d'admission de datagrammes IPv4/IPv6. Tests du port source, de l'adresse IPv6 link-local et de l'interface de réception, découverte IPv4 EID et déduplication sur socket réel, absence d'émission en écoute IPv4, revalidation avant statut et avant ouverture TCP du CLI. Le test IPv6 de filtre n'est pas une qualification multicast sur un réseau véhicule.
- Les fixtures historiques de DTC (inventaires supportés/permanents, sévérité, miroir, émissions, compteurs signés, historiques, mémoire utilisateur, snapshots et enregistrements étendus/stockés) sont intégrées au test C++20 existant. Les décodeurs de production sont réutilisés ; pas de nouveau moteur. Vérification du contrôle VIN initial/final et F802/F810 pour les variantes OBDonUDS, retrait de session après réponse invalide.
- Nouveau lot à valider par CI ciblée. Toujours 6 fichiers Python, 1 point d'entrée DoIP ; J1979 sans Python. Pas d'essai véhicule, de suppression USB Live, de clôture globale ni de Release V49.


## 04/12/2026 — DoIP : temporisation, exclusivité des séquences et publication des captures

- CI ciblée [47347880601](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47347880601) sur `a7d7b0e14adb92ca80258211af1b8f9364b31e61` : Linux et Windows SUCCESS, y compris les tests de découverte et de DTC natifs. Quatorze tests Python correspondants sont retirés après cette validation. Il reste 60 méthodes de test dans `test_doip.py`.
- Dans le test C++ existant, le stream injecté enregistre les échéances effectives, vérifie que l'ACK ne prolonge pas P2, que NRC 78 peut déclencher P2* sans dépasser l'échéance globale, et qu'une erreur de délai ferme la session. Vérification des octets de routage OEM, des VIN invalides avant la première commande, de la concurrence entre séquences et des callbacks sous possession exclusive du canal. Refus non corrélé en attente avant TX. Les tests de délais ne prétendent pas reproduire chaque scénario d'horloge virtuelle Python.
- Vrai CLI sur boucle locale : sauvegarde de quatre octets fictifs en deux passes égales, revalidation finale de passerelle après fermeture du transport, vérification indépendante de l'archive native et absence de publication si la passerelle change. Ajout des contrôles d'arguments de routage et délais avant réseau. Le Makefile lie le vérificateur ZIP natif au test et construit le binaire requis lors d'un make test propre.
- Ces nouveaux tests restent à valider. Aucun trafic réel ni restauration ECU ; aucune suppression USB Live. Six fichiers Python et un point d'entrée subsistent. V49 toujours conditionnée à zéro Python first-party et validation logicielle.


## 04/12/2026 — DoIP : DID, WWH, inventaire et confirmations sur terminal

- CI [47348592148](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47348592148) sur `fe27675b76e7d95ccf4bc05d2d3c7f36f4c91002` : Linux et Windows SUCCESS. Dix-huit scénarios historiques supplémentaires retirés après le contrôle natif (routage, possession exclusive, refus, enregistrements DTC et double lecture). Il reste **42 méthodes** dans `test_doip.py`, six fichiers Python et le point d'entrée DoIP.
- Les tests natifs existants couvrent désormais scaling DID 0x24, VIN F190/F802, stabilité F810, multi-DID et isolation des échantillons, conservation du statut WWH brut et masques réellement disponibles. Inventaire : certificat non vérifié ou dérive de passerelle interrompent avant la cible suivante, sans publication de résultat vérifié.
- Une seule implémentation de découverte VIN unique est utilisée en production (broadcast standard inchangé) et dans le test sur boucle locale : annonces identiques dédupliquées, identités concurrentes rejetées, nouvelle vérification unicast avant sélection.
- Tests du vrai CLI natif avec pseudo-terminal : les deux confirmations exigées, refus opérateur, réponses partielles, dérive après consentement et après fermeture TCP. Les séquences du test ne font que lire des DID fictifs. Aucun essai ECU réel. Ce lot reste à valider par CI ; pas de suppression des modules DoIP ni de Release V49 avant la clôture.


## 04/12/2026 — DoIP : derniers scénarios de lecture et fermeture du CLI

- CI [47352402469](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47352402469) sur `65278f696a485b12c7768a19ec06c968053425b1` : Linux et Windows SUCCESS. 22 scénarios historiques retirés après validation. **20 méthodes Python restent** dans `test_doip.py` ; six fichiers Python et un point d'entrée.
- La fonction CLI native reste unique. Une couture interne C++ permet de préparer un flux injecté pour les tests de fermeture en échec, sans option externe ni remplacement de la préparation TLS réelle en production. Tests sur découverte UDP locale : publication interdite d'une archive après erreur de fermeture, résumés incomplets de monitor et séquence malgré toutes les réponses, inventaire OBDonUDS avec statut provisoire et TLS sélectionné par défaut, lecture mémoire DTC explicite.
- Tests complémentaires : décodage multi-DID, vérification finale du VIN et F810 pour snapshots, enregistrements étendus et stockés, refus WWH, moniteur OBDonUDS, annulation depuis observateur RX, classification des quatre refus d'inventaire, traces AliveCheck/ACK/NRC pending et comptage. Pas de nouveau fichier ou moteur Python, pas d'essai véhicule.
- Ce lot attend la CI. Le filtrage IPv6 est testé séparément ; aucune qualification multicast sur véhicule. La validation intégrale des derniers cas et la vérification des consommateurs/packaging restent requises avant retrait des modules DoIP et Release V49.


## 04/12/2026 — DoIP : derniers six scénarios et distribution native

- CI [47375828325](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47375828325) sur `d0764bee6e65e56226c06151789dcac80d8fe16c` : Linux et Windows SUCCESS, notamment l'authentification TLS de référence, les tests de fermeture en échec et de nonpublication et le CLI DoIP simulé. Quatorze méthodes Python retirées après cette validation ; **six méthodes restent**.
- Inventaire de l'arbre Git complet non tronqué sur `256fd0f2691ec3cac7c8245e1e6a3892c307018a` (1825 entrées) : exactement six fichiers .py, tous dans l'ancien paquet DoIP (quatre modules, un initialiseur, un test). Aucun autre fichier Python.
- Le paquet Debian installe désormais aussi l'alias natif `camarodiagconnectors-doip`, vérifié par le nouveau contrôle d'extraction et d'aide dans la CI. Recettes actives remplacées dans les README. Désinstaller les anciens scripts locaux avant installation ; pas d'écrasement par l'installateur de compatibilité. Les formats historiques de preuves restent distincts des projections natives.
- Les derniers scénarios sont portés : écoute IPv6 sur interface loopback sans émission, admission source/port/scope (testée dans le lot précédent), inventaire UDS avec refus NRC, CLI extended-record-data avec TLS par défaut, réponse tardive refusée, extensions P2* bornées et fin d'intervalle de monitoring sans fermeture. Les essais physiques IPv6 multicast sur réseau véhicule demeurent à réaliser ; le nouveau lot n'est pas encore validé par CI.
- Un contrôle CI inventorie les références exécutables au paquet Python historique avant retrait, sans modifier la logique métier. Le job Python transitoire et les six fichiers restent jusqu'au passage vert. Ensuite seulement retirer ces fichiers et le pyproject/job, exécuter l'audit strict, vérifier la distribution native et la compilation Android avant Release V49.


## 04/12/2026 — Retrait des dernières sources Python et préflight V49

- CI native [47377060319](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47377060319) sur `9ecee3d3ff2aa1db973ea103c7a7a947b809b43c` : Linux et Windows SUCCESS, tests DoIP sur boucle locale et paquet Debian avec alias natif DoIP. Les six dernières méthodes de test ont été retirées après validation.
- Les six derniers fichiers .py, le pyproject et le job de tests Python sont retirés. Arbre Git récursif non tronqué sur `16dab17c6e412c6ce3d17dfe1320961f95e7358a` : zéro fichier .py et aucun fichier dans l'ancien répertoire hôte. Le manifeste d'import et la référence de provenance dans le commentaire C++ sont historiques, non exécutables. PlatformIO et son outillage Python externe restent nécessaires à la compilation firmware.
- Le checkpoint natif impose maintenant l'audit strict (sources, points d'entrée, imports, commandes Python intégrées aux workflows) et l'absence de références actives au paquet historique. La même révision doit réussir le préflight Android V49 (tests, lint, APK Debug) avant tout marqueur de publication. Les contrôles de publication exigent les deux campagnes exactes et réussies, la version 2.0.49 / code 66 et la continuité de signature avec la V48 publiée. Aucun installateur de pont ni firmware, aucune fusion ou fermeture de PR.
- La suppression des sources est constatée ; la validation après retrait est encore à exécuter. Les essais physiques sur véhicule et la clôture générale des protocoles restent distincts.
