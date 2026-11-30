# Remplacement des composants Python — CamaroDiag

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
