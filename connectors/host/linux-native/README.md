# CamaroDiag — Pont Linux natif (migration C++20)

Première migration **sans Python** de l'inspection CF/1 SAE J1979 Mode 02
depuis l'outillage hôte expérimental vers un exécutable Linux C++20 (CLI, transports CF/1 et CL/1 et tests migrés vers C++20, validation de clôture encore à réaliser).

## Construction (ARM64, ARMv7, x86_64)

Prérequis : compilateur C++20 (g++), make, en-têtes et bibliothèque OpenSSL libcrypto.

~~~sh
sudo apt install build-essential libssl-dev libcurl4-openssl-dev libsqlite3-dev zlib1g-dev
make
./camarodiag-native --help
~~~

Le même code C++20 est construit nativement pour les architectures Linux ciblées (amd64, arm64 et armhf) dans le workflow de release. Le paquet `.deb` de livraison est construit depuis le commit exact de la release ; le workflow vérifie son architecture, sa version, ses dépendances et le contenu installé avant de le joindre à la release. La présence d'un paquet ne constitue pas une qualification du transport ni des fonctions ECU. L'utilisation ne requiert pas d'interpréteur Python ni de dépendance pyserial.

## Commandes déjà implémentées

La voie complète vérifie aussi l'enregistrement terminal, les états par frame,
la durée, les drapeaux et la cohérence avec le rejeu déterministe. L'absence
d'attestation du calculateur est toujours indiquée.


~~~sh
./camarodiag-native --inspect-j1979-freeze-native-prefix capture.cf VIN prefix.json
./camarodiag-native --inspect-j1979-freeze-native complete.cf VIN complete.json
./camarodiag-native --verify-j1979-freeze-native-prefix capture.cf prefix.json preuve.json VIN
~~~

Le VIN est fourni explicitement, indépendamment de la capture.
Le flux CF/1 est borné : en-têtes, séquences, tailles, CRC32, plan
CAN/VIN canonique, réponse et tentative transport, ordre exact des
requêtes Mode 09/02, inventaire propre à chaque freeze frame, PID 02
déclencheur, pages et relecture sont vérifiés en C++20. Les enregistrements
tronqués ne sont jamais comptés comme observations complètes. Une
requête à venir est **théorique**, jamais déclarée transmise.

Les JSON produits par cet outil C++20 sont canoniques pour son vérificateur
natif : le vérificateur impose une égalité octet à octet avec le rejeu
indépendant. Les rapports historiques Python/Kotlin/C# ont d'autres
projections et ne sont **pas encore acceptés par ce vérificateur**.
Les sorties refusent l'écrasement et les symlinks d'entrée, les entrées
sont relues avant publication et les fichiers sont créés en mode 0600.

La réussite d'une inspection est uniquement un résultat **hors ligne
sur préfixe incomplet** : jamais preuve de réponse authentifiée
d'un ECU, de fin de campagne ou de capacité à écrire.

## État de migration

Ce lot n'est **pas** la suppression globale de Python. Les acquisitions
réelles CU/2, les autres commandes SAE J1979, le pont J2534 Windows,
les autres outils hôtes et l'interface Linux ne sont pas encore portés.
Ne retirer les anciens outils qu'après remplacement complet de leurs
contrats, tests et interfaces. La CI de clôture protocolaire doit être
lancée uniquement lorsque tous ces raccordements sont terminés.

## Acquisition CU/2 native sur Linux

Le firmware compatible doit être qualifié et doté préalablement d'un secret
partagé de 32 octets. Le terminal local demande une seconde confirmation ;
aucun échange, recherche de port, découverte de véhicule ou réessai automatique
n'est déclenché par --help, ni par l'analyse hors connexion.

~~~sh
./camarodiag-native --j1979-freeze-native \
  --port /dev/ttyACM0 --key-file key.bin \
  --capture campagne.cf --output campagne.json \
  --tx 7E0 --rx 7E8 --vin 2G1FA1E30D7654321 \
  --frame 00 --pid 0C --budget-ms 60000 \
  --confirm-physical-channel
~~~

Le code C++20 authentifie le défi CU/2 par HMAC-SHA256 avant d'envoyer la preuve client,
puis enregistre les octets CF/1 de la liaison, y compris les fins tronquées.
L'outil relit le fichier et vérifie la campagne hors connexion avant export.
Un rapport d'échec reste non validé et une capture interrompue est conservée
pour analyse. Rien n'autorise la programmation ou une identification certaine
de l'ECU physique. Cette voie n'a pas encore subi la validation de clôture.

## Vérification indépendante d'une capture complète

~~~sh
./camarodiag-native --inspect-j1979-freeze-native complete.cf VIN complete.json
./camarodiag-native --verify-j1979-freeze-native complete.cf complete.json preuve.json VIN
~~~

Le contrôle de capture complète reconstitue les enregistrements, les champs
terminaux et leurs statuts. La preuve vérifie les originaux puis les relit
avant publication. **Le rapport enregistré par la voie live USB contient des
drapeaux d'authentification de session ; il ne se confond pas avec un rapport
hors ligne**, et ne peut être accepté par le vérificateur hors ligne que si
les champs et leur portée correspondent exactement. Ni rapport ni preuve ne
sont une attestation d'identité matérielle.

## Compatibilité et versionnement des preuves

Les sorties C++20 natives emploient intentionnellement les schémas
`*-linux-c-v1` : elles exposent un sous-ensemble strict des champs du rejeu
historique Python, C# et Kotlin, sans prétendre que le JSON est interchangeable.
Le nom de schéma commun ne doit **jamais** être conservé pour des objets dont
les champs de preuve diffèrent. Les vérificateurs C++20 n'acceptent que les
rapports exacts de leur propre sortie canonique. Un import portable complet
demande le rapprochement explicite des schémas et de leurs règles de contrôle.

## Paquet Linux natif (.deb)

Sur Debian, Ubuntu ou Raspberry Pi OS, installer la chaîne C++20 et `dpkg-dev`,
puis construire nativement sur l'architecture ciblée :

```sh
sudo apt install build-essential libssl-dev libcurl4-openssl-dev libsqlite3-dev zlib1g-dev dpkg-dev
make
make deb
# Fichier local : out/camarodiag-native-j1979_2.1.2_<arch>.deb
```

Le paquet CLI local ne comporte qu'un exécutable C++20 natif et de la documentation. Les dépendances des bibliothèques partagées sont calculées sur le système cible par `dpkg-shlibdeps`. Le workflow de release construit le paquet graphique `camarodiag-native-j1979-desktop` : il contient l'exécutable CLI, l'interface Qt, le lanceur `.desktop` et les mêmes dépendances calculées. Le paquet graphique remplace le paquet CLI autonome (les deux paquets sont déclarés en conflit car ils installent les mêmes chemins). Le paquet livré reste un **pont SAE J1979 partiel** ; il ne signifie pas que tous les protocoles, transports ou fonctions ECU sont qualifiés.

## SAE J1979 SocketCAN / ISO-TP directement en C++20 (sans Python)

La commande native `scan-can` reprend les options usuelles de l'ancien CLI CAN avec un résumé JSON `completed`, `stop_reason`, `steps` sur stdout. Elle écrit le rapport **natif** versionné. L'alias `camarodiagconnectors-j1979`, livré dans les paquets Debian et installable avec `make install-compat-cli`, ajoute dans le même rapport les projections historiques et dates UTC, sans deuxième acquisition ni revendication de schéma Python identique. Sans `--vin`, elle utilise la découverte du VIN et garde les valeurs
en brut. Elle n'active ni journal SCJ ni accès USB. Pour le journal natif,
utiliser `--j1979-can` avec un VIN documenté. L'interface CAN (`can0`, `can1`, ...), la
paire physique de CAN IDs et le VIN attendu sont sélectionnés **avant** toute
ouverture de canal. Aucun broadcast fonctionnel, aucun effacement de défauts,
aucune fonction Mode 08 de commande ou de programmation n'est envoyé.

```sh
./camarodiag-native --j1979-can --interface can0 --tx 7E0 --rx 7E8 \
  --vin 2G1FA1E30D7654321 --budget-ms 180000 \
  --output evidence.json --confirm-physical-channel
```

Exemple de remplacement, avec la même sélection explicite de l'interface
et du calculateur, et une seconde confirmation interactive :

```sh
camarodiag-native scan-can --interface can0 --tx 7E0 --rx 7E8 \
  --vin VIN_DOCUMENTE --budget 180 --output evidence.json --confirm-physical-channel
```

L'échec d'ouverture garde un rapport négatif avec la portée demandée et
zéro échange. Le rejeu peut vérifier la cohérence de ce dossier vide mais
n'atteste ni l'erreur système ni un accès à un calculateur.

Si le VIN n'est pas encore connu, le scan CAN **en lecture seule**, sans
journal SCJ ni surveillance live, dispose d'un mode de découverte explicite :

```sh
./camarodiag-native --j1979-can --interface can0 --tx 7E0 --rx 7E8 \
  --discover-vin --budget-ms 180000 \
  --output discovery.json --confirm-physical-channel
```

Cette voie exige une paire CAN physique choisie et la même confirmation locale.
Un VIN initial invalide interrompt immédiatement les échanges ; un VIN final
différent empêche la réussite du scan. L'export marque `declared_vin: null`,
`vin_match: NOT_REQUESTED` et `physical_vehicle_verified: false` : ce n'est ni
une attribution physique de l'ECU, ni une recette réelle, ni une autorisation
d'écriture. Les mesures numériques interprétées et les échelles physiques des
moniteurs Mode 06 restent `null` lorsqu'aucun VIN déclaré n'a été recontrôlé.
Les octets CAN, les compteurs et les valeurs encodées restent disponibles en
preuve brute ; les ratios interprétés Mode 09 restent également `null`
sans VIN de référence confirmé. La présence d'une réponse Mode 09 ne prouve
ni l'identité physique ni la conformité réglementaire.
`--discover-vin` et `--vin` s'excluent mutuellement ; `--j1979-live`
continue d'exiger `--vin`. Le scan `--j1979-can` peut désormais enregistrer
un journal SCJ/1 sans VIN de référence, puis le vérifier hors ligne :

```sh
camarodiag-native --j1979-can --interface can0 --tx 7E0 --rx 7E8 --discover-vin --journal raw.scj --output discovery.json --confirm-physical-channel
camarodiag-native verify-socketcan-journal --journal raw.scj --report discovery.json --tx 7E0 --rx 7E8 --discover-vin --output raw-proof.json
```

Le journal encode un VIN de référence vide dans son en-tête et le rapport
et la preuve JSON exposent `null`. Les anciens journaux avec VIN déclaré
restent inchangés ; aucune projection live ou autorisation d'écriture n'est
accordée. Un ancien lecteur peut refuser cette extension du périmètre SCJ/1.
Le paramètre historique Python `--budget` en secondes est également
accepté pour le scan physique, par exemple `--budget 180.5` (180 500 ms).
Il ne peut pas être combiné avec `--budget-ms` ; la conversion est exacte
à la milliseconde et n'accepte ni NaN ni valeurs hors limites.

Le rapport de découverte peut être inspecté hors ligne sans véhicule :

```sh
camarodiag-native --inspect-j1979-native-can-discovery 7E0 7E8 discovery.json proof.json
```

Cette commande contrôle l'ordre des requêtes, les réponses, la continuité du
VIN observé et les champs dérivés, puis lie le rapport source par SHA-256.
Elle n'accepte que les rapports SocketCAN sans VIN déclaré et ne transforme
jamais une découverte en preuve d'identité physique. Pour un rapport avec VIN
déclaré, utiliser la commande distincte `--inspect-j1979-native-can-plan`
avec le VIN connu indépendamment. Aucun fichier source n'est modifié, et le
fichier de preuve doit être nouveau.

Une confirmation interactive locale supplémentaire est nécessaire. Le
rapport privé JSON (mode `0600`) conserve l'ordre, les requêtes et réponses
hexadécimales brutes, les durées, le VIN observé, les inventaires indépendants
Mode 01/02/06/08/09, les DTC et les arrêts de campagne. Les statuts `RAW`
restent non interprétés; un NRC, un timeout ou un PID non documenté ne peut
pas être promu automatiquement en mesure étalonnée. Le socket Linux ISO-TP
contrôle les réponses obsolètes, la liaison et la fenêtre temporelle, sans
retransmission après une émission incertaine.

**État : raccordement C++20 nouvellement écrit et non encore compilé/testé** selon
le gate de clôture unique du protocole SAE J1979. Le rapport C++20 possède un
schéma distinct du rapport Python historique, et les autres sous-commandes
Python doivent encore être migrées puis comparées avant suppression du code.
L'absence de recette physique ne vaut ni validation ECU ni certificat SAE.

## Surveillance native SAE J1979 Mode 01 en C++20

```sh
./camarodiag-native --j1979-live --interface can0 --tx 7E0 --rx 7E8 \
  --vin 2G1FA1E30D7654321 --pid 0C --pid 0D --cycles 30 \
  --interval-ms 1000 --budget-ms 180000 --output live.json \
  --confirm-physical-channel
```

Le choix du VIN, des PID et la confirmation interactive sont obligatoires.
La limite est de 32 PID et 10 000 lectures. Le JSON conserve chaque réponse
RAW, son horodatage relatif, l'identité initiale et finale et toute interruption.
Une lecture manquante n'est pas promue en mesure ni en preuve physique. La
mise à l'échelle des valeurs et l'intégration CU/3 restent à porter depuis
les anciens outils Python. Tests non exécutés avant le gate de clôture.

## Rejeu CL/1 Mode 01 natif en C++20 (sans Python)

```sh
./camarodiag-native --inspect-j1979-live-native-prefix incomplete.cl VIN prefix.json
./camarodiag-native --inspect-j1979-live-native complete.cl VIN report.json
./camarodiag-native --verify-j1979-live-native-prefix incomplete.cl prefix.json proof.json VIN
./camarodiag-native --verify-j1979-live-native complete.cl report.json proof.json VIN
```

Le rejeu indépendant vérifie en C++20 les trames CL/1, l'ordre, CRC, les
horodatages, les requêtes et réponses Mode 01/09, les PID autorisés et
les compteurs du terminal. Un rapport incomplet reste explicitement
incomplet ; un rapport ancien ou réécrit ne passe pas la vérification
canonique octet par octet. Les sources sont relues avant création privée
et exclusive du rapport ou de la preuve. Aucun de ces contrôles
hors ligne ne contacte l'ECU ou n'authentifie un transport physique.

## Acquisition CU/3 USB CL/1 Mode 01 native en C++20

```sh
./camarodiag-native --j1979-live-usb-native \
  --port /dev/ttyACM0 --key-file secret.bin \
  --capture session.cl --output session.json \
  --tx 7E0 --rx 7E8 --vin 2G1FA1E30D7654321 \
  --pid 0C --pid 0D --cycles 30 --interval-ms 1000 \
  --budget-ms 180000 --confirm-physical-channel
```

Cette voie utilise une authentification CU/3 HMAC-SHA256, la conservation
en lecture seule des octets CL/1 (y compris troncatures), CRC/séquences,
puis un rejeu C++20 indépendant et relecture de la source avant le rapport.
Le fichier original est conservé en cas d'échec. Aucun repli sur Python,
CU/1/CU/2 ou autre ECU. Le rapport de succès est expressément une preuve
de cohérence CL/1 hors ligne, **pas une attestation de véhicule physique**.
Le secret est un fichier privé 32 octets, non écrit dans le JSON.

Intégration ajoutée mais non encore compilée/testée, conformément à la
consigne de gate unique. Le firmware connecté doit encore démontrer sa
capacité CU/3 réelle avant une utilisation sur véhicule.

## Moniteurs Mode 06 — mise à l'échelle native

`j1979_monitor_scaling.cpp` reprend les 79 définitions UASID explicites du
module Python `j1979_monitor_scaling.py`. Les rapports du scan `--j1979-can`
conservent les octets d'origine et présentent, pour une réponse CAN Mode 06
cohérente, chaque MONID/TID/UASID et ses valeurs encodées. Les définitions
connues exposent unité, valeur, minimum et maximum et la comparaison
`BELOW/WITHIN/ABOVE/INVERTED_LIMITS`; une définition inconnue reste
`scaled: null`. L'absence d'interprétation ne signifie pas échec du moniteur.
La comparaison numérique n'est **jamais** un verdict réglementaire ni
une preuve qu'un moniteur a effectivement fonctionné.

## Informations véhicule Mode 09 — reprise native

Le décodeur C++ `j1979_vehicle_info.cpp` reprend les règles du module Python
`j1979_vehicle_info.py` pour les InfoTypes 08 et 0B (compteurs IPT
essence/diesel) et 0D/0F (texte d'identification). Les rapports du scan
contiennent le nombre de cycles, les compteurs et les ratios uniquement
lorsque le format CAN complet est valide. Une division par zéro produit
`null`, et les formats inconnus ou fragments d'autres ECU ne sont pas
fusionnés. Les données restent des informations applicatives, pas une
attestation de conformité ni d'identité matérielle.

## Mesures physiques et trames figées Mode 01/02 natives

`j1979_measurement.cpp` transpose les 55 définitions numériques explicites
du décodeur Python historique, et l'odomètre 0xA6. Les rapports du scan
et de la surveillance live utilisent les mêmes valeurs strictement corrélées,
sans interpréter les PID inconnus. Pour les paramètres sensibles à la
configuration du calculateur (PID 4F/50), `context_required=true` et
`number=null` préservent l'absence de preuve. Les trames figées sont
attribuées uniquement à leur frame Mode 02; un deuxième octet de trim n'est
pas attribué à une banque supérieure sans preuve d'implantation.

## Transition vers C++20

Les nouveaux décodeurs, les campagnes CAN, la surveillance Mode 01 et le transport ISO-TP Linux sont maintenant en C++20. Les buffers sont bornés et les allocations temporaires protégées par RAII. La frontière ABI historique conserve encore des destructeurs explicites.

Les anciens parseurs CF/1/CL/1, le transport USB et le point d'entrée C restent à migrer ; la suppression finale des modules Python dépend aussi de leur remplacement fonctionnel. Aucun build/test intermédiaire ni APK v2.0.47 n'a été lancé à cette étape.

## Offline maintenance journal / Journal de maintenance hors ligne

The C++20 bridge can replay CM/1 journals with an independently supplied VIN.
The following commands never contact a vehicle or authorize a retry:

```sh
camarodiag-native --inspect-j1979-maintenance session.cm VIN report.json
camarodiag-native --verify-j1979-maintenance session.cm report.json proof.json VIN
camarodiag-native --inspect-j1979-maintenance-prefix interrupted.cm VIN prefix.json
camarodiag-native --verify-j1979-maintenance-prefix interrupted.cm prefix.json proof.json VIN
```

Exit codes: 0 = consistent evidence without a declared recovery requirement;
7 = recovery required, including missing terminal; 2 = rejected input or output.
Reports preserve CRC-checked original observations and SHA-256. Verification
requires exact canonical native report bytes; it does not yet accept differently
formatted Python reports. No physical provenance, monitor completion or ECU
programming permission is inferred. Linux CU/4 and CU/5 acquisition remain separate.

FR : ces commandes n'envoient aucune requête au véhicule. Le code 7 indique
une récupération nécessaire, pas une autorisation de réessayer. Conserver le
journal original ; ne jamais déduire une opération réussie d'un préfixe tronqué.

## CU/1 et réseau legacy ELM — développement non validé

Les commandes ci-dessous sont raccordées au code C++20 et au Makefile, sans exécution de test ni construction de paquet à ce stade. Le choix de la liaison reste explicite, et la confirmation locale n'autorise que les lectures. Les schémas natifs ne constituent pas encore une compatibilité intégrale avec les exports Python.

```sh
./camarodiag-native --j1979-usb --port /dev/ttyACM0 --key-file key.bin --capture session.cj --output session.json --tx 7E0 --rx 7E8 --vin VIN --confirm-physical-channel
./camarodiag-native --inspect-j1979-campaign session.cj VIN offline.json
./camarodiag-native export-j1979-capture --input session.cj --vehicle "Camaro 2012" --ecu ECM --connector bench --output historical.json
./camarodiag-native --verify-j1979-campaign session.cj offline.json proof.json VIN
./camarodiag-native --j1979-legacy-discover --port /dev/ttyUSB0 --protocol 2 --baud 38400 --output sources.json --confirm-physical-channel
./camarodiag-native --j1979-legacy --port /dev/ttyUSB0 --protocol 2 --source 10 --vin VIN --output scan.json --confirm-physical-channel
./camarodiag-native --inspect-j1979-legacy-discovery 2 response.txt atdpn.txt replay.json
```

Codes ELM fixes : 1 PWM, 2 VPW, 3 ISO 9141-2, 4 ISO 14230-4 lente, 5 ISO 14230-4 rapide. Le scan exige la source documentée et le VIN ; la découverte ne choisit jamais automatiquement un ECU. Les mesures dérivées et les preuves d'identité sont séparées de la capture brute. Une réponse valide n'atteste pas l'identité physique de l'ECU. Les opérations mutatrices, le rejeu indépendant complet du scan, les formats historiques et les autres fonctions Python restent à rapprocher avant suppression des outils existants.

## CU/4–CU/5, Mode 02 et Mode 01 legacy natifs (non validés)

Le transport de maintenance authentifié et la récupération d'archives sont des chemins distincts. Les journaux CM/1 originaux et la preuve hors ligne restent requis ; un reçu ou un CRC ne certifie pas une opération ECU. Aucun retry mutateur automatique.

Les captures legacy LFR/1 (freeze) et LLR/1 (live) conservent les réponses brutes, le périmètre sélectionné et les informations de recette. Elles sont relues et rejouées avant génération du rapport. Pour le live, la cadence et les contrôles périodiques du VIN sont inclus dans le rejeu. Les exports numériques nécessitent le contexte approprié ; un PID inconnu doit rester brut. Les preuves comparent les octets canoniques et les SHA-256. Ces schémas ne remplacent pas encore à l'identique les schémas Python historiques. Les captures legacy sont persistées en fin de recette (y compris arrêt contrôlé), pas en streaming ; une interruption brutale du processus peut perdre des observations non persistées.

```sh
camarodiag-native --inspect-j1979-legacy-freeze 2 10 VIN capture.lfr report.json
camarodiag-native --verify-j1979-legacy-freeze 2 10 VIN capture.lfr report.json proof.json
camarodiag-native --inspect-j1979-legacy-live 2 10 VIN capture.llr report.json
camarodiag-native --verify-j1979-legacy-live 2 10 VIN capture.llr report.json proof.json
```

Les tests sont raccordés au Makefile et réservés au gate de clôture. Aucune validation matérielle, compilation ou livraison APK ne résulte de ce portage.

## Rejeu de scan, maintenance, découverte réseau et catalogues locaux

Ce lot ajoute des chemins C++20 pour le scan legacy LSR/1, la maintenance legacy, la découverte CAN classique avec sélection physique explicite des calculateurs, et les catalogues de mesures fournis localement. Les projections sont calculées en fractions exactes et sont conditionnées à la vérification de la capture, du VIN, de la portée du transport et de l'empreinte SHA-256 de la référence. La CLI expose les options dans `--help`. Les rapports et preuves natifs ne sont pas automatiquement interchangeables avec les anciens schémas Python.

La maintenance legacy demande une confirmation interactive et des journaux distincts ; une commande d'incertitude ne doit jamais être relancée automatiquement. Les captures de lecture legacy restent enregistrées en fin d'acquisition. Les tests de ce lot sont intégrés mais non exécutés ; aucune qualification matérielle, parité totale ni couverture normative n'est revendiquée.

## Native J1979: direct CAN, ELM CAN and durable legacy journals

The following commands are implemented in C++20; regression tests are registered in the native Makefile but have not yet been run at the protocol closure gate.

- `--j1979-maintenance-can`: explicit primary physical ECM, private directory, CM/1 journal, independent inspection, one-shot operation and recovery marker. Local socket closure is not independent proof of physical transceiver shutdown. Retain the marker for manual review; do not automatically retry maintenance.
- `--j1979-freeze-can`: explicit SocketCAN physical scope, shared Mode 02 acquisition, incremental CF/1 evidence and offline replay.
- `--j1979-elm-can`, `--j1979-elm-live`: fixed ELM CAN profile, selected physical source and read-only diagnostic requests; raw adapter transcript retained in the report.
- Legacy scan, freeze and live create an exclusive `.lj` journal beside the capture (or beside the scan report if no capture was requested). Each observation is synced before proceeding; the terminal denotes the end of recording, not diagnostic success. Offline inspection accepts structurally verified prefixes without claiming completeness. Recovery requires a valid terminal and deterministic replay.

Offline journal commands (no vehicle transmission):

```sh
camarodiag-native --inspect-j1979-legacy-journal PROTOCOL SOURCE VIN JOURNAL.lj REPORT.json
camarodiag-native --recover-j1979-legacy-journal PROTOCOL SOURCE VIN JOURNAL.lj RECOVERED_CAPTURE
```

Use a new output path; existing files are never overwritten. The recovered capture uses the corresponding LSR/1, LFR/1 or LLR/1 format. CRC consistency is not cryptographic authentication or physical-vehicle verification. Consult `--help` for the live command parameters.

## ELM CAN Mode 02, maintenance et vérification des traces (28/11/2026)

Les profils CAN fixes 6–9 sont désormais raccordés aux commandes natives
`--j1979-elm-can-freeze` et `--j1979-elm-can-maintenance` avec sélection physique explicite.
La première utilise le plan CF/1 et la seconde le moteur partagé Mode 04/08
et le journal durable CM/1. La maintenance exclut les réponses CAN étrangères,
exige les contrôles de consentement, VIN et immobilité, et interdit tout réessai
automatique. La fermeture du descripteur série ne prouve pas l'arrêt physique
du transceiver.

L'option `--adapter-capture` conserve une trace ECR/1 pour les commandes ELM CAN
scan, live, freeze et maintenance. ECR/1 est écrit à la fin de session ; les
captures CF/1 et CM/1 restent incrémentales. Le contrôle hors ligne peut
rejouer les échanges ELM et les rapprocher des observations CF/1 ou CM/1.
Les preuves scan/live ECR/1 ne constituent pas encore un rejeu intégral de
leur recette. Utiliser `--help` pour les arguments exacts des commandes
`--inspect-j1979-elm-trace` et `--verify-j1979-elm-trace`.

Le rapport legacy expose également les décodages Mode 05/06, les identifiants
et compteurs Mode 09 et le contexte de mesure courant. Les mesures figées
numérotées ne sont interprétées qu'avec un trigger stable et un VIN recontrôlé,
sans emprunter les paramètres de mesure actuels. Les régressions ajoutées
n'ont pas été exécutées. Il ne s'agit ni d'une qualification du véhicule,
ni d'une parité Python complète, ni d'une release.

## Journal EJR/1, capture ECP/1 et maintenance historique

L'option `--adapter-journal trace.ejr` des commandes ELM CAN scan, live, freeze et maintenance conserve les échanges au fil de l'eau. Une erreur d'écriture ou de relecture retire la session. `--adapter-capture trace.ecr` conserve le format ECR/1 fermé existant. Le terminal EJR/1 prouve la fermeture du transcript, pas l'exécution physique réussie. Un préfixe interrompu est inspectable mais non convertible en ECR/1 complet.

Pour scan/live, `--campaign-capture capture.ecp` conserve le plan, le transcript ECR/1 et la chronologie des callbacks nécessaires au rejeu du moteur de recette. Le rapport d'inspection ECP/1 est le rapport natif interne (et non l'enveloppe ELM). Le format ECP/1 est persisté après la recette ; utiliser EJR/1 en complément pour les interruptions.

```sh
camarodiag-native --inspect-j1979-elm-journal 6 7E0 7E8 VIN trace.ejr proof.json
camarodiag-native --recover-j1979-elm-journal 6 7E0 7E8 VIN trace.ejr trace.ecr
camarodiag-native --inspect-j1979-elm-campaign 6 7E0 7E8 VIN capture.ecp native.json
camarodiag-native --verify-j1979-elm-campaign 6 7E0 7E8 VIN capture.ecp native.json proof.json
camarodiag-native --inspect-j1979-legacy-maintenance VIN result.json baseline.json intent.json proof.json
camarodiag-native --inspect-j1979-historical-can-maintenance VIN result.json baseline.json proof.json
```

VIN doit être remplacé par le VIN documenté. Les inspecteurs hors ligne n'ouvrent aucun canal véhicule et ne prouvent ni consentement, ni durabilité avant transmission, ni authenticité du calculateur. Le nouvel inspecteur legacy exige les deux préfixes séparés pour une commande déclarée tentée. Le vérificateur historique CAN distingue une baseline absente, séparée ou embarquée. Tests raccordés au Makefile, non exécutés.


### Historical legacy PID00 discovery inspection (offline)

`camarodiag-native --inspect-j1979-historical-legacy-discovery discovery.json proof.json`

Replays historical Android, ELM and J2534 discovery reports and checks the
recorded responder classifications, raw frames, bitmaps and eligibility.
The output includes the input SHA-256; the command never opens a transport,
does not select an ECU, and creates a new proof without overwriting a file.
J2534 driver frames do not supply independent link checksums. A consistent
historical report does not authorize a new session or prove vehicle coverage.
The discovery-to-native-scan comparison uses a replayed LSR/1 capture,
not claims in an edited scan JSON report:

`camarodiag-native --bind-j1979-historical-legacy-discovery 2 10 1G1YY22G965109876 discovery.json scan.lsr proof.json`

An explicitly chosen protocol, source and VIN are required. Both input
files are hashed and reread; changed PID00 bitmap is reported rather than
silently replacing the historical selection. A failed scan remains failed.
This does not yet port inspection of historical selected-source scan JSON
from Android, ELM or J2534.

### Historical classic CAN discovery verification

`camarodiag-native --inspect-j1979-can-discovery-report discovery.json proof.json`

Offline replay of native SocketCAN, historical Python, J2534 and Android discovery-only exports, including fixed Android ELM profile, short complete single-frame DLC, pending/terminal responses, conflict detection, exact responder evidence and eligible IDs. No physical scan, automatic selection or programming authority is inferred. Network reports containing selected physical scans must not be used with this command; the physical campaign verification remains a separate migration item.

### Selected legacy scan in the Linux desktop

In **Legacy — Lecture source**, choose the responder and the protocol. For a
scan without a reference VIN, check **Lecture sans VIN déclaré, rapport JSON
uniquement** and leave both VIN and capture blank. This still requires local
approval and cannot prove vehicle identity or create an LSR capture. For
VIN-bound scans the VIN and new LSR destination are both required, as before.
For a deliberately anonymous scan use **Lecture sans en-têtes ni source
sélectionnée** instead, leaving source, VIN and capture blank. This preserves the
CLI's anonymous report rather than guessing a responding ECU.

Native Linux discovery reports keep their original SocketCAN schema and are
identified as `LINUX_NATIVE` by offline verification. Cross-platform
historical discovery summaries instead contain
`camarodiag-j1979-historical-can-discovery-projection-v1`, with
`request_is_canonical_projection: true`. The functional PID00 request is a
canonical reconstruction, not additional captured wire evidence. Original
response bytes (including short ELM single frames) are preserved; the
projection is not accepted as a fresh acquisition report.

Les captures SocketCAN natives conservent leur schéma original. Les
projections historiques utilisent un schéma distinct et signalent que la
requête PID00 est reconstruite. Les octets de réponse d'origine sont
conservés, mais la projection ne peut pas être réimportée comme acquisition
native ni autoriser une nouvelle communication ECU.

### Historical physical CAN read sequence inspection

`camarodiag-native --inspect-j1979-historical-can-plan historical VIN report.json proof.json`

For a standalone `camarodiagconnectors-j1979` SocketCAN export, use
`camarodiag-native --inspect-j1979-historical-can-plan socketcan VIN report.json proof.json`
(use `-` if no VIN was declared). This also checks the original report
envelope and physical CAN ID pairing. Inspection is offline and does not
verify which vehicle or interface actually produced the report. In the Linux
desktop, select **Hors ligne — Plan CAN historique**, then enter `socketcan`
in **Format**. Leave the VIN field empty only for a report with no declared VIN.

The named command is `camarodiag-native verify-scan-can --report report.json
--output proof.json`. For a report from native `scan-can`, also supply
`--tx` and `--rx` from the independent ECU selection, not copied from the report.
For an original Python SocketCAN report omit both. In either case supply
`--vin` only if the scan had a declared VIN. The native and historical
proof schemas and the original reports are unchanged.

Use `android` for interleaved inventory and final VIN read. Historical Python/J2534 order is separate from the native SocketCAN recipe. Validates read-only scope, raw response envelopes, negative codes, inventory order, terminal cutoffs and raw VIN. The result explicitly does not attest derived projections, transport provenance or whole-network verification. Input JSON may contain finite measured decimals; integer fields remain exact. No live channel is opened.

The historical plan inspector additionally recomputes the scalar arithmetic, DTC lists and availability inventories and compares any saved basic summaries. These historical values are not a claim that current ECU-specific scaling has been established. Complex multi-signal, monitor, categorical and operating-context projections still require migration.

### Historical multi-ECU network plan verification

`camarodiag-native --inspect-j1979-historical-can-network VIN network.json proof.json`

Reconstructs admission, validates the exact ordered selected responder set, matches physical CAN pairs, and replays each ECU's read plan and basic summaries. A failed selection cannot carry physical read observations; terminal failures cannot be followed by new ECU reads. Windows duplicated discovery must match. Does not certify the complete derived catalogue or current hardware identity and does not operate any channel. Use discovery-only verification for an empty selection.

When a historical step includes structured application evidence, the verifier now compares its shape, NRC, DTCs, historical scalar, PID support page, freeze trigger, readiness, raw Mode 06 records, VIN and basic Mode 09 identity fields against original bytes. Unknown non-null application fields or missing evidence in a declared evidence-bearing successful step are rejected. Complex aggregate projections remain separately scoped.

### Offline verification of native live CAN reports

```sh
camarodiag-native --inspect-j1979-native-live 7E0 7E8 VIN17 LIVE.json PROOF.json
```
Use the independently known 17-character VIN instead of `VIN17`. The command replays the native Linux CAN live sequence (SocketCAN or ELM application report), checks the support pages, selected PIDs, identity checks, cycle timing, stop state and numeric projections. It compares the regenerated report, writes a new proof with the source SHA-256, never connects to a vehicle, and does not prove adapter authenticity, physical provenance or actual clock behavior. JSON timing contains only exchange timestamps, not every clock callback; exceptional clock regressions and some historical timing ambiguities may be rejected. Historical Python/Android/Windows live formats use the separate verify-live command below.

### Historical selected-source legacy campaigns

```sh
camarodiag-native verify-legacy --report ARCHIVE.json --vin VIN17 --output PROOF.json
``
The original report is read-only and the output must be new. Historical J1850 PWM/VPW, ISO 9141 and KWP slow/fast ELM, Android and J2534 source reports are inspected from application requests, raw frames, selected-source payloads and advertised inventory. Optional numeric, readiness, monitor and scaling claims are recomputed where supported. J2534 driver frames cannot establish the omitted link checksum. Historical completion is not native current identity recheck, hardware qualification or permission to transmit. Some historical schemas and extensions still require parity review before retiring Python.

### Historical Mode 02 evidence

```sh
camarodiag-native verify-freeze --report CAN-FREEZE.json --vin VIN17 --output PROOF.json
camarodiag-native verify-legacy-freeze --report LEGACY-FREEZE.json --vin VIN17 --output PROOF.json
```
The commands independently reconstruct each requested frame, support page, initial/final trigger, attempted read, stop condition and identity from saved responses. Android ISO-TP and headered ELM transcripts are replayed; J2534 header evidence does not prove driver-managed link checksums. Additional manufacturer-specific frame numbers remain raw except for the defined trigger and support inventory. Both commands require a new output file, recheck the original input and retain its SHA-256. These are offline consistency inspections, not authenticated physical tests.

### Historical live evidence

```sh
camarodiag-native verify-live --report LIVE.json --vin VIN17 --output PROOF.json
```
Replays chronological identity admission, selected PID inventory, configuration and trim layout, sample ordering, scalar and multisignal statistics, and available selected-source transport transcripts. Historical raw-only Android CAN data is reassembled independently; legacy ELM headers and checksums are checked and J2534 driver headers are compared without claiming link checksum verification. No vehicle connection, authenticity claim, programming permission or time alignment is implied.

```sh
camarodiag-native compare-live --report RUN1.json --report RUN2.json --vin VIN17 --output COMPARISON.json
```
Compares two to sixteen independently replayed recordings of the same VIN, ECU channel and numeric/raw mode. Duplicate inputs are rejected by SHA-256. Only shared PIDs are compared; missing channels remain null, not zero. A comparison does not synchronize vehicle time or infer diagnostic conclusions.

### Historical embedded evidence verification

```sh
camarodiag-native verify-j1979-capture --capture CAPTURE.cj1 --report HOST.json --vin VIN17 --output PROOF.json
camarodiag-native verify-native-freeze --capture CAPTURE.cf --report HOST.json --vin VIN17 --output PROOF.json
```
Historical Android, Windows and Python CJ/1 and CF/1 JSON reports are compared with the binary records. The CF/1 verifier independently reconstructs the full historical recipe and checks it against the native binary replay; partial captures cannot establish completion. Both commands preserve source SHA-256 and do not independently validate the declared live credentials or actual physical ECU. They require distinct inputs and a new proof path.

### Native raw live engineering projection

After a native SocketCAN or ELM ISO-TP raw recording, replay it using independent identifiers and VIN:

```sh
camarodiag-native project-native-live --report live.json --tx 7E0 --rx 7E8 --vin VIN17 --output projection.json
camarodiag-native export-native-live-csv --report live.json --tx 7E0 --rx 7E8 --vin VIN17 --output samples.csv
```
The source recording is never rewritten. The commands verify the raw request sequence and canonical report before projecting values, preserve missing values, and require initial/final VIN agreement before attaching engineering interpretations. Context-dependent scaling is never silently replaced by historic default arithmetic. Partial projections are retained with exit status 2. JSON binds the original SHA-256; CSV is a convenience view, not an independently authenticated proof. Neither command opens a vehicle connection.

```sh
camarodiag-native compare-native-live --report run1.json --report run2.json --tx 7E0 --rx 7E8 --vin VIN17 --output comparison.json
```
Comparison replays each raw native report, not its exported projections. It requires the same VIN and CAN pair, distinct input hashes, and at most sixteen recordings. Per-channel means are compared only when all recordings retain identity, numeric samples and identical scaling provenance (including configuration bytes where applicable). Missing channels and unverified identity are explicit, not zero. No diagnostic or time alignment claim is made.

```sh
camarodiag-native export-legacy-live-csv --capture session.llr --protocol 2 --source 10 --vin VIN17 --output samples.csv
```
The exporter replays binary LLR/1, verifies selected-source checksums and correlates each sample with its exact exchange timestamps. Unverified final identity or raw-only mode leaves engineering cells empty. It never opens the adapter and never overwrites an existing output.

### Journaled selected SocketCAN network

The network time budget is global, as in the historical Python command:
discovery, persistence of its transcript, context checks, and selected ECU
reads all consume it. Defaults: discovery window 1,500 ms, total budget
180,000 ms. The total budget must be at least the discovery window.
No ECU scan starts after expiry. Network reports produced by this CLI include
the discovery phase in their elapsed duration; older reports may measure
only the selected physical phase.

Native CLI reports also retain the declared interface, discovery window,
total budget, transport and UTC start/end labels in an optional
`acquisition` object. The monotonic campaign duration remains independent
of these wall-clock labels. Replay checks field shape and physical-report
interface consistency without asserting physical provenance. Older native
reports without this object remain readable. The CLI prints the same
per-responder status lines as the retired Python interface after the
exclusive evidence file has been persisted and read back.

If a reference VIN is unavailable, the native CLI also ports the historical
optional-VIN network workflow as an explicit raw scan:

```sh
camarodiag-native --j1979-can-network --interface can0 --rx 7E8 --rx 7E9 --discover-vin --window-ms 1500 --budget-ms 180000 --output raw-network.json --confirm-functional-scope
camarodiag-native verify-network --report raw-network.json --output raw-network-proof.json
```

Only the explicitly selected responders from the current functional
discovery are scanned. Each physical read campaign requires a valid
observed initial VIN and an unchanged final VIN. The report can contain
different observed VINs on different ECUs; without a declared reference
it does not assert that all ECUs belong to the same vehicle or promote
engineering projections. Its outer and nested declarations are JSON null.
`--discover-vin` excludes `--vin`, but is compatible with an optional
new private `--journal-directory`. For raw network journal verification,
select `--discover-vin` explicitly instead of `--vin`; every SCJ header
and the network report must have the same undeclared reference scope.

```sh
camarodiag-native --j1979-can-network --interface can0 --rx 7E8 --rx 7E9 --discover-vin --output raw-network.json --journal-directory NEW_DIR --confirm-functional-scope
camarodiag-native verify-network-journals --report raw-network.json --journal-directory NEW_DIR --interface can0 --discover-vin --output raw-network-proof.json
```

The observed VINs stay separate. An exact callback replay establishes
software consistency, not a common physical identity. A native network
report without journals must also retain a single interface and an outer
duration sufficient for all enclosed ECU campaigns (plus discovery if
included in the declared budget). An invalid outer clock retains raw
evidence without establishing completion. The Linux desktop exposes the
same explicit scopes for acquisition and offline journal inspection.

Les alias historiques du CLI Python sont acceptés par le même parseur
natif : `--addressing 11bit|29bit`, `--source RX` (répétable),
`--discovery-timeout SECONDS`, `--budget SECONDS` et
`--confirm-functional-pid00`. Il faut toujours choisir la commande
de découverte seule ou de campagne sélectionnée, déclarer un VIN ou
activer explicitement `--discover-vin` pour cette dernière, et répondre
à la confirmation interactive. Deux formes équivalentes d'une option
ne peuvent pas être combinées.

La commande commune avec le pont Windows est aussi disponible sous Linux :

```sh
camarodiag-native --j1979-network --interface can0 --addressing 11bit --discover-only --discovery-ms 1500 --budget-seconds 180 --output responders.json --confirm-functional-pid00
camarodiag-native --j1979-network --interface can0 --addressing 11bit --source 7E8 --vin VIN17 --output network.json --confirm-functional-pid00 --confirm-physical-channels
```

Elle réutilise le même parseur et le même moteur natif. Seuls les arguments
de sélection du transport diffèrent nécessairement de Windows
(SocketCAN `--interface` / J2534 `--adapter-index` et `--protocol`).
Sous Linux, la campagne sans VIN déclaré reste explicite via
`--discover-vin`. Les anciennes commandes restent disponibles.

```sh
camarodiag-native --j1979-can-network --interface can0 --rx 7E8 --rx 7E9 --vin VIN17 --window-ms 1500 --budget-ms 180000 --output network.json --journal-directory NEW_DIR --confirm-functional-scope
camarodiag-native verify-network-journals --report network.json --journal-directory NEW_DIR --interface can0 --vin VIN17 --output network-proof.json
```
The directory must not exist. Functional discovery is saved before physical scans; each attempted selected ECU receives a private SCJ journal. The verifier rejects unrelated entries, foreign scope, swapped journals, missing successful reports and invalid terminal states. Header-only or torn journals retain their interrupted status; the command never connects to an ECU. A completed proof requires all selected ECU journals to bind to the report. This does not independently authenticate the original vehicle, adapter or discovery transmission.

### Interface graphique native J1979 (Qt 6)

Installer les dépendances de développement C++20, OpenSSL et Qt 6 Widgets (`qt6-base-dev`, `pkg-config`).

```sh
make all gui
./camarodiag-j1979-desktop
make deb-gui
```
L’interface utilise le binaire `camarodiag-native` voisin, sans shell ni élévation de privilèges. Elle fournit les formulaires des acquisitions CAN, ELM, legacy, USB et des vérifications hors ligne, un aperçu de commande, un journal d’exécution borné et un lecteur de rapports JSON/CSV. La confirmation explicite est transmise uniquement après la demande du moteur via un pseudo-terminal local ; pas de réessai automatique. Les opérations mutatrices restent dans la CLI distincte. Le paquet desktop inclut le binaire CLI, sans Python ; les dépendances Qt sont résolues par `dpkg-shlibdeps`. Ne pas installer simultanément le paquet CLI et le paquet desktop (ils fournissent le même exécutable). Qualification ARM/x64 et tests à exécuter au gate de clôture.


## Exports numériques natifs — SocketCAN, ELM CAN, CU/3 et legacy

Les commandes d'acquisition restent en lecture seule, avec confirmation locale
et sélection indépendante du VIN et du calculateur. Les exports sont générés
après la fermeture du transport à partir des octets relus et rejoués.
Les exemples suivants utilisent des noms de fichiers nouveaux.

~~~sh
# SocketCAN : journal SCJ, rapport brut et exports distincts
./camarodiag-native --j1979-live --interface can0 --tx 7E0 --rx 7E8 \
  --vin VIN --pid 0C --pid 0D --cycles 30 --journal session.scj \
  --output raw.json --projection-output numeric.json --csv samples.csv \
  --confirm-physical-channel

# ELM CAN : capture ECP et journal EJR obligatoires pour le rapport brut séparé
./camarodiag-native --j1979-elm-live --port /dev/ttyUSB0 --profile 6 \
  --tx 7E0 --rx 7E8 --vin VIN --pid 0C --adapter-journal session.ejr \
  --campaign-capture session.ecp --output adapter.json \
  --native-report-output raw.json --projection-output numeric.json \
  --csv samples.csv --confirm-physical-channel

# CU/3 : export depuis une capture CL/1 déjà enregistrée, sans véhicule
./camarodiag-native project-cl1-live --capture session.cl --tx 7E0 --rx 7E8 \
  --vin VIN --output numeric.json
./camarodiag-native export-cl1-live-csv --capture session.cl --tx 7E0 --rx 7E8 \
  --vin VIN --output samples.csv
./camarodiag-native verify-cl1-live-projection --capture session.cl \
  --projection numeric.json --tx 7E0 --rx 7E8 --vin VIN --output proof.json

# Comparaison de deux preuves originelles (également possible avec deux CL/1)
./camarodiag-native compare-native-live --report raw.json --cl1 session.cl \
  --tx 7E0 --rx 7E8 --vin VIN --output comparison.json

# Legacy : PID sélectionnés et source documentée, pas d'adressage physique
./camarodiag-native --j1979-legacy-live --port /dev/ttyUSB0 --protocol 2 \
  --source 10 --vin VIN --pid 0C --capture legacy.llr --output legacy.json \
  --csv legacy.csv --confirm-physical-channel
~~~

Remplacer VIN par le VIN réel indépendant. L'acquisition CU/3 accepte aussi
les options --projection-output et --csv. Les variantes à terminal négatif
restent incomplètes ; un VIN final non vérifié supprime toute attribution de
valeur numérique. Une capture CL/1 peut ne pas couvrir la totalité des pages
PID lorsque tous les PID sélectionnés sont déjà annoncés ; ce résultat
ne constitue pas une découverte exhaustive. Les champs de contexte absents
ne sont pas déduits des échantillons. Aucun réessai automatique.

EN: Optional JSON and CSV outputs are separate from raw evidence and are
reserved before acquisition. CL/1 numeric replay and comparison use original
captures, never editable numeric summaries. Missing or unverified values are
not converted to zero. Completion of selected measurements is not proof of
whole-vehicle coverage or physical authenticity.

État : chemins natifs écrits, tests de régression ajoutés, validation de
clôture non exécutée. Les contrats historiques Python et les autres protocoles
restent à migrer intégralement avant leur suppression.


## Portable CL/1 scalar verification (Android / Windows / Linux)

The enriched Linux projection and the portable scalar projection are
different contracts. The portable schema
`camarodiag-j1979-cl1-scalar-projection-v1` deliberately excludes
context-dependent measurements without independent configuration evidence.

~~~sh
camarodiag-native --project-j1979-live-native session.cl VIN scalar.json
camarodiag-native --export-j1979-live-native-values-csv session.cl VIN scalar.csv
camarodiag-native --verify-j1979-live-native-projection session.cl VIN scalar.json proof.json
~~~

Same positional arguments on Windows with `CamaroDiag.J2534Bridge.exe`.
The verifier checks the original receipt, digest, independent VIN and every
report field, accepting property ordering and finite engineering rounding
differences only. A consistent partial recording returns 7; a rejected
input returns 2. Optional proof publication is exclusive. The explicit
pair commands remain available where an independent CAN pair is required.

FR : les écrans de tests fonctionnels Android et Windows proposent la
vérification du rapport scalaire avec la capture originale CL/1 et export
de preuve JSON. Le format portable reste distinct du format Linux enrichi.
Aucun de ces contrôles ne contacte le véhicule. Les tests synthétiques
des trois hôtes utilisent la même chronologie de température/régime ;
leur exécution reste réservée au gate de clôture.


## Journal-backed numerical projection and comparison

The live SocketCAN and ELM CAN paths now independently reconstruct the
report from the sealed SCJ/1 or ECP/1 recording before optional numerical
JSON/CSV publication. An independently replayed source is required for this
path; a standalone native JSON report can still be inspected, but is
explicitly distinguished from transport evidence.

~~~sh
camarodiag-native project-live-evidence --scj session.scj --tx 7E0 --rx 7E8 --vin VIN --output numeric.json
camarodiag-native export-live-evidence-csv --ecp session.ecp --profile 6 --tx 7E0 --rx 7E8 --vin VIN --output samples.csv
camarodiag-native verify-live-evidence --scj session.scj --projection numeric.json --tx 7E0 --rx 7E8 --vin VIN --output proof.json
camarodiag-native compare-native-live --scj session.scj --ecp session.ecp --profile 6 --tx 7E0 --rx 7E8 --vin VIN --output comparison.json
~~~

Each offline projection accepts exactly one of --scj, --ecp, --cl1 or
--report. ECP requires a separately selected ELM CAN profile; the comparison
uses that same profile for all ECP inputs. Maximum offline source size is
64 MiB, with a 128 MiB aggregate input limit for comparison. Source digests
and the digest of the replayed raw report are recorded separately. CSV
rows carry both digests, VIN, CAN pair, and completion/replay flags.
Existing report-only projection commands keep their original CSV layout.
A journal and its exact derived report cannot count twice as independent
recordings. These checks prove software consistency, not physical
authenticity or authorization.

FR : les sorties numériques produites en direct avec SocketCAN ou ELM CAN
se vérifient désormais avec verify-live-evidence et la preuve originale,
et non avec verify-native-live-projection et le seul rapport JSON.
Le format historique demeure disponible. La nouvelle provenance figure
aussi dans chaque ligne CSV. Les trois fonctions hors ligne sont
accessibles dans le bureau Linux. Aucun test de clôture exécuté à ce stade.


### Migration de la CLI live historique

Les chemins SocketCAN, ELM CAN et legacy acceptent désormais les durées
en secondes (\`--interval\` et \`--budget\`) en plus des variantes en
millisecondes. La conversion est exacte à la milliseconde et refuse
les doublons. La progression affiche les échantillons ou échanges
provisoires avant le contrôle VIN final ; \`--quiet\` désactive ces
lignes sans modifier le journal ni le rapport. Les valeurs numériques
attribuées restent réservées à la projection après vérification finale.
Le rejeu n'appelle jamais le callback d'affichage.


## Catalogue local documenté : projections exactes JSON et CSV

Le pont Linux permet d'inspecter le catalogue fourni localement, de
projeter les captures CL/1 (live USB), CF/1 (trames figées) et LLR/1
(live legacy brut), ainsi que de reconstruire une capture LLR/1 depuis
un journal LJ/1 terminé. Le SHA-256 de la référence doit être fourni
indépendamment. Les valeurs du CSV sont des fractions exactes, sans
arrondi, avec numérateur et dénominateur séparés. Les échantillons non
interprétés ne disparaissent pas du tableau.

~~~sh
camarodiag-native --inspect-j1979-catalogue live catalogue.json reference.pdf SHA256 inventory.json
camarodiag-native --project-j1979-catalogue cl1 catalogue.json reference.pdf SHA256 session.cl VIN projection.json
camarodiag-native --export-j1979-catalogue-csv lj1 catalogue.json reference.pdf SHA256 session.llr.lj VIN values.csv 2 10
camarodiag-native --verify-j1979-catalogue-csv lj1 catalogue.json reference.pdf SHA256 session.llr.lj VIN values.csv proof.json 2 10
~~~

Dans le dernier exemple, 2 désigne J1850 VPW et 10 la source de
réponse hexadécimale documentée. L'interface graphique expose les cinq
commandes hors ligne. Elle exige le protocole et la source uniquement
pour LLR/1 ou LJ/1. Les empreintes du journal original et de la capture
reconstituée sont distinctes. Les références locales ne constituent
pas une certification SAE ; un journal déchiré ne peut être promu
en preuve complète. Aucune connexion au véhicule n'est ouverte.


### Catalogues et campagnes CAN enregistrées

Les commandes de catalogue acceptent aussi scj1 (SocketCAN) et ecp1
(ELM CAN) pour les campagnes live terminées, même lorsque le résultat
diagnostic est incomplet. Le rejeu vérifie le journal avant d'exploiter
les réponses brutes. Les valeurs dérivées du rapport standard ne sont
pas utilisées comme entrée du catalogue.

~~~sh
camarodiag-native --project-j1979-catalogue scj1 catalogue.json reference.pdf SHA256 session.scj VIN numeric.json 7E0 7E8
camarodiag-native --export-j1979-catalogue-csv ecp1 catalogue.json reference.pdf SHA256 session.ecp VIN numeric.csv 7E0 7E8 6
camarodiag-native --verify-j1979-catalogue-csv ecp1 catalogue.json reference.pdf SHA256 session.ecp VIN numeric.csv proof.json 7E0 7E8 6
~~~

The independent CAN pair is mandatory for SCJ/ECP; the ELM profile is
mandatory only for ECP. All three operations are offline. JSON and CSV
retain the recording and reconstructed raw-report digests; they do not
claim physical authenticity or normative certification.


### Export CSV brut CL/1 historique (C++20)

~~~sh
camarodiag-native --export-j1979-live-native-raw-csv session.cl VIN raw.csv
~~~

Ce remplacement natif de l'export-csv Python conserve les neuf colonnes,
les majuscules hexadécimales, les cellules vides pour TIMEOUT et les fins
de lignes CRLF. Le fichier CL/1 complet est rejoué avant export et relu
avant création exclusive du CSV. La paire CAN provient de la capture ;
le VIN est indépendant. Le code 7 indique une campagne incomplète avec
preuve exportée ; 2 indique un refus. Aucune interprétation numérique,
authentification matérielle ou validation réelle n'est revendiquée.
L'opération est disponible dans la GUI Linux. Le CSV scalaire portable
et le CSV enrichi restent des formats distincts.

### Rejeu CSV brut SCJ/1 et ECP/1

Les campagnes CAN/ELM avec `--raw-only` conservent les octets, les délais et les statuts sans requêtes de contexte supplémentaires. Les exports numériques et projections catalogue natifs refusent ces campagnes : un export historique brut n'est pas une mesure d'ingénierie certifiée.

~~~sh
camarodiag-native export-raw-live-csv --scj session.scj --tx 7E0 --rx 7E8 --vin VIN --output raw.csv
camarodiag-native verify-raw-live-csv --scj session.scj --tx 7E0 --rx 7E8 --vin VIN --csv raw.csv --output proof.json
~~~

Pour ELM, remplacer `--scj session.scj` par `--ecp session.ecp --profile 6` (profil réellement utilisé). Les deux opérations sont hors ligne ; la preuve CSV compare exactement les octets. Codes 0 : complet ; 7 : exécution incomplète mais export cohérent ; 2 : refus ou incohérence. Aucun résultat ne certifie une communication physique.

### Fichiers de preuve natifs

Les commandes hors ligne utilisent une couche C++20 commune pour ouvrir les entrées régulières bornées sans suivre le lien final, vérifier leur identité et leurs horodatages, calculer SHA-256 puis relire les sources. Les nouvelles sorties sont privées, créées exclusivement, synchronisées avec leur répertoire et relues octet par octet. Une sortie incomplète reste conservée en cas d'échec : elle ne constitue pas une preuve valide et doit être examinée avant de choisir un autre nom. Les tests synthétiques de cette couche sont inclus dans `make test`.

Le contrat CSV CL/1 brut est partagé avec Windows. Les deux ponts acceptent les alias `--export-j1979-live-native-csv` et `--export-j1979-live-native-raw-csv`, et la commande `--verify-j1979-live-native-raw-csv CAPTURE.cl VIN RAW.csv PROOF.json`. La preuve JSON comporte les deux empreintes SHA-256, le nombre d'échantillons, la cohérence exacte et la complétude de la campagne. Le CSV doit correspondre octet pour octet, y compris CRLF. Les interfaces graphiques Windows et Linux exposent la vérification indépendante.

### Vérification CJ/1 multi-hôtes

`verify-j1979-capture --capture CAPTURE.cj --report REPORT.json --vin VIN --output PROOF.json` accepte les schémas historiques Python, Android/Windows et Linux natif. Toute empreinte source déclarée est contrôlée, les inventaires et DTC natifs sont recalculés, et une déclaration de preuve USB ne constitue jamais une authentification indépendante. Les rapports anciens dépourvus d'empreinte restent vérifiables à partir de la capture originale.

### CSV brut legacy LLR/1

`export-legacy-live-raw-csv --capture SESSION.llr --protocol 2 --source 10 --vin VIN --output RAW.csv` reconstruit le contrat historique à onze colonnes, CRLF, sans conversion numérique. `verify-legacy-live-raw-csv` accepte les mêmes arguments et `--csv RAW.csv` avec une sortie JSON distincte. Une capture numérique ne peut pas être présentée comme un enregistrement brut. L'ancien `export-legacy-live-csv` conserve son format natif. Le `--csv` d'une acquisition `--raw-only` utilise le format historique ; les statuts et temps proviennent de la recette native et ne constituent pas une attestation d'identité physique.

Les commandes `--export-j1979-legacy-live-journal-raw-csv PROTOCOL SOURCE VIN SESSION.lj RAW.csv` et `--verify-j1979-legacy-live-journal-raw-csv PROTOCOL SOURCE VIN SESSION.lj RAW.csv PROOF.json` permettent de rejouer directement le journal scellé LJ/1 sans fichier intermédiaire. La preuve lie les empreintes du journal, de la capture reconstruite et du CSV. Une campagne terminée avec échec conserve son export brut et le code 7 ; une incohérence ou un refus retourne 2. Un journal interrompu ne peut pas être promu à un journal scellé.

La commande `verify-live-evidence-csv --scj SESSION.scj --csv SAMPLES.csv --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json` vérifie aussi le CSV numérique enrichi depuis la preuve d'origine. Elle distingue un CSV cohérent mais incomplet (7), un CSV incohérent (2) et une projection complète (0). Le mode brut conserve son propre contrat. Pour ECP fournir le profil ELM, pour CL/1 ou un rapport autonome remplacer `--scj` par `--cl1` ou `--report` ; le rapport autonome ne constitue jamais une preuve de transport.

### Vérification EJR/1 et ECR/1 / EJR/1 and ECR/1 verification

`camarodiag-native --verify-j1979-elm-recovered-trace 6 7E0 7E8 VIN trace.ejr trace.ecr proof.json`

Le journal doit être scellé et la trace ECR/1 conservée dans un fichier distinct. La commande rejoue les deux entrées, compare exactement la trace reconstruite et lie leurs SHA-256, le VIN attendu, le profil, la paire CAN et l'opération. Elle est disponible dans l'interface Linux, hors ligne, sans émission véhicule. Le résultat n'atteste ni l'authenticité, ni la recette physique, ni une autorisation de programmation. Un préfixe interrompu ou un écart est refusé.

The journal must be sealed and the ECR/1 trace stored in a separate file. Both inputs are replayed, the recovered bytes are compared exactly, and the proof binds their SHA-256 digests, expected VIN, profile, CAN pair and operation. The Linux desktop offers this offline command without vehicle traffic. It does not establish authenticity, physical qualification or programming authorization. Interrupted prefixes and mismatches are rejected.

### Commande scalaire CSV commune Windows/Linux / Common Windows/Linux scalar CSV command

`camarodiag-native --verify-j1979-live-native-values-csv CAPTURE.cl VIN SCALAR.csv [PROOF.json]`

La commande de compatibilité utilise le VIN indépendant et la paire CAN déclarée par la capture. Pour une paire CAN fournie indépendamment, utiliser `verify-cl1-scalar-csv --capture CAPTURE.cl --csv SCALAR.csv --vin VIN --tx 7E0 --rx 7E8 --output PROOF.json`. Code 0 : projection complète ; 7 : cohérente mais incomplète ; 2 : refus ou incohérence. Les cellules numériques admettent les représentations décimales finies équivalentes ; une valeur non nulle arrondie à zéro par sous-dépassement est refusée.

The compatibility command uses an independently supplied VIN and the CAN pair declared by the capture. The named-option form additionally requires an independently supplied CAN pair. Exit 0 indicates a complete projection, 7 a consistent incomplete projection, and 2 a rejection or mismatch. Nonzero decimal values that underflow to zero are rejected consistently across hosts.


### Vérification des exports live legacy / Legacy live export verification

À partir du fichier original LLR/1 (capture) ou LJ/1 (journal scellé), l'opération hors ligne reconstruit le CSV long et compare exactement ses octets au fichier conservé. Le VIN, le protocole et la source sont fournis indépendamment. Aucun accès ECU n'est ouvert. / The offline operation reconstructs the long-form CSV from original LLR/1 capture or sealed LJ/1 journal and compares its exact bytes with the stored export. Supply VIN, protocol and response source independently. No ECU connection is opened.

```sh
camarodiag-native verify-legacy-live-csv --capture session.llr --protocol 2 --source 10 --vin "$VIN" --csv samples.csv --output llr-proof.json
camarodiag-native --verify-j1979-legacy-live-journal-csv 2 10 "$VIN" session.lj samples.csv lj-proof.json
```

Les chemins de sortie doivent être nouveaux et distincts. Le code 0 indique un export identique et une acquisition complète ; 7 indique un export identique mais une acquisition incomplète ; 2 indique une incohérence (ou un échec). Ces preuves ne certifient ni l'authenticité ni une recette physique. / Output paths must be new and distinct. Exit 0 means identical export and completed acquisition; 7 means identical export but incomplete acquisition; 2 means mismatch (or failure). These proofs do not certify authenticity or physical acceptance.


### Rapprochement des preuves legacy / Legacy evidence correlation

```sh
camarodiag-native --verify-j1979-legacy-journal-capture 2 10 "$VIN" session.lj session.llr capture-proof.json
camarodiag-native --verify-j1979-legacy-journal-report 2 10 "$VIN" session.lj session.llr session.json report-proof.json
```

Les mêmes commandes acceptent LSR/1 (scan), LFR/1 (freeze) et LLR/1 (live). La capture est reconstruite depuis le terminal LJ/1 ; le rapport natif est ensuite reconstruit à partir de cette capture. Les trois fichiers doivent être distincts ; un rapport historique Python ne constitue pas un rapport natif identique. / The same commands accept LSR/1, LFR/1 and LLR/1. The capture is reconstructed from the LJ/1 terminal; the native report is then independently replayed. All files must be distinct; historical Python reports are not byte-identical native reports. Exit 0: complete; 7: consistent but incomplete; 2: mismatch or error. No vehicle connection or proof of authenticity.

For interrupted LJ/1 journals, inspection replays only complete records, exposes the next unobserved command when known and never marks it transmitted. A missing terminal remains incomplete even if the recorded recipe had already ended. / Pour un journal LJ/1 interrompu, l’inspection rejoue uniquement les enregistrements complets, indique la prochaine commande non observée si connue et ne la marque jamais comme émise. Sans terminal, le journal demeure incomplet même si la recette enregistrée était arrivée à son terme.


### Comparaison live legacy / Legacy live comparison

```sh
camarodiag-native compare-legacy-live --recording first.llr --recording second.lj --protocol 2 --source 10 --vin "$VIN" --output comparison.json
```

Compare 2 à 16 acquisitions numériques originales de même VIN, protocole et source documentée. Un journal et sa capture reconstruite ne constituent pas deux acquisitions. Les canaux manquants restent nuls et les moyennes ne sont comparées que si leurs échelles sont compatibles. Les acquisitions ne sont pas synchronisées temporellement ; aucun verdict mécanique n'est calculé. Codes : 0 identités recontrôlées et recettes complètes, 7 acquisition incomplète, 2 identité non recontrôlée ou erreur. / Compare 2–16 original numeric recordings for the same declared VIN, protocol and response source. Duplicate recovered captures are rejected. Missing channels remain null, only comparable scales produce a mean range. No time alignment, diagnostic verdict or physical provenance.


### Inventaire SAE J1979 Mode 06 CAN / Mode 06 MID availability

```sh
camarodiag-native --inspect-j1979-mode06-availability 0600 460080000001 availability.json
camarodiag-native --inspect-j1979-mode06-tests 0621 462180240064000000C82181240065000000C8 tests.json
```

Le rapport JSON exporte les MID annoncés par une seule réponse déjà attribuée à un calculateur. Il ne démontre ni la provenance physique ni l'état des moniteurs. Pages MID 00, 20, ..., E0, écho exact et masque 32 bits validés. Code retour 0 = rapport créé ; 2 = réponse ou chemin refusé. / Decodes four-byte MID availability and one or more nine-byte test records from a selected ECU. Known historical Annex E scaling factors are explicitly labeled and unknown IDs remain raw. No hardware provenance, compliance conclusion, or monitor verdict is inferred; output must be a new file.

### Rapports CL/1 portables complets et interrompus / Portable full and interrupted CL/1 reports

Les deux ponts exposent les mêmes arguments, indépendamment de la connexion ECU. Remplacer le nom de l'exécutable par `CamaroDiag.J2534Bridge.exe` sous Windows.

```sh
camarodiag-native --inspect-j1979-live-portable live.cl "$VIN" inspected.json
camarodiag-native --verify-j1979-live-portable live.cl "$VIN" inspected.json proof.json
camarodiag-native --inspect-j1979-live-portable-prefix interrupted.cl "$VIN" partial.json
camarodiag-native --verify-j1979-live-portable-prefix interrupted.cl "$VIN" partial.json prefix-proof.json
camarodiag-native --compare-j1979-cl1-scalar --capture first.cl --capture second.cl --tx 7E0 --rx 7E8 --vin "$VIN" --output comparison.json
camarodiag-native --verify-j1979-cl1-scalar-comparison --capture first.cl --capture second.cl --tx 7E0 --rx 7E8 --vin "$VIN" --comparison comparison.json --output comparison-proof.json
```

Android propose ces inspections et vérifications depuis la recette SAE J1979, avec sélection SAF et VIN indépendant. Les rapports intégraux portables comprennent les observations, échantillons, inventaire et compteurs du terminal. La vérification du rapport intégral exige un terminal CL/1 valide ; si le rapport hôte CU/3 déclare un échec ou une annulation, la cohérence de ce rapport peut être établie sans valider son intégrité ni la réussite de la campagne. Elle accepte les métadonnées historiques documentées mais ne certifie pas les déclarations d'authentification CU/3. Les préfixes n'admettent pas de terminal valide ; le dernier enregistrement incomplet n'est pas interprété. Codes 0 (campagne complète), 7 (preuve cohérente, campagne incomplète) et 2 (refus). Les commandes Linux historiques de résumé restent disponibles.

Android exposes the operations from the SAE J1979 recipe with SAF file selection and independent VIN. Portable full reports retain every observation, sample, inventory and terminal counter. Full report verification requires a valid CL/1 terminal. A CU/3 host report declaring failure or cancellation may still be consistent with the saved original, but never inherits a verified integrity or campaign-completion claim. Verification proofs expose `original_terminal_completed` separately from `execution_completed`, plus explicit host failure and cancellation declarations; a failed host must state a bounded error or cancellation. Historical host metadata is checked without authenticating the CU/3 credential. Prefix reports exclude complete terminals; the torn tail is not replayed. No output overwrites an existing file. Legacy Linux summary commands remain available. Exit 0: complete; 7: consistent incomplete; 2: rejected. The synthetic regressions were authored; cross-host build and physical acceptance remain to be performed.

## SAE J1979 Mode 09 — inspection hors ligne (C++20)

Le pont Linux fournit maintenant l'équivalent de l'inspection Windows, sans ouverture
de `can0` ni pilote constructeur :

```sh
./camarodiag-native --inspect-j1979-mode09-availability 0920 492080000001 rapport.json
```

Les octets sont des exemples synthétiques. L'outil contrôle l'écho de page,
les quatre octets du masque et les débordements, conserve la trame d'entrée,
et écrit un nouveau JSON non écrasant. `physical_vehicle_verified=false` ; aucun
service d'écriture ou droit ECU n'est déduit. Le même schéma d'export
`camarodiag-j1979-mode09-availability-offline-v1` est utilisé côté Windows.

### Rejeu indépendant SAE J1979 Mode 09 (Windows vers Linux)

Le pont Linux C++20 peut relire le rapport complet des pages de disponibilité
émis par le pont Windows J2534. Le parseur JSON refuse les champs dupliqués ;
les séquences TX/RX, pages et InfoTypes sont rejouées avant export. Usage :

    ./camarodiag-native --verify-j1979-mode09-report capture-can.json revue-linux.json

Ce travail hors ligne ne connecte pas de VCI ; le SHA-256 attache la revue aux
octets originaux, sans authentifier le calculateur ni sa qualification véhicule.

### Acquisition physique Mode 09 avec SocketCAN

Commande Linux interactive, limitée à la paire de CAN IDs physique explicitement
choisie et au budget configuré :

    ./camarodiag-native --j1979-mode09-socketcan --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --output-json mode09-can.json --confirm-physical-channel

La vitesse est déclarée par l’opérateur ; vérifier séparément le réglage réel
de can0. Aucun test matériel n’est réputé réussi sans recette réelle. Le rapport
conserve les preuves applicatives par page et indique SOCKETCAN_PHYSICAL_LINK.

### Mode 06 / Mode 09 desktop operations

The Qt desktop lists physical SocketCAN monitor reads (Mode 06), InfoType discovery and data reads (Mode 09), and independent offline review of each JSON report. Select the ECU pair and the configured CAN bitrate (250 or 500 kbit/s), set a bounded global timeout and a new destination. The CLI checks the real interface configuration and requires separate interactive consent. Mode 06 accepts a single non-bitmap MID; Mode 09 data accepts 02, 04, 06, 08, 0A, 0B, 0D or 0F. Offline review never accesses the vehicle, overwrites the source or establishes vehicle identity or physical qualification.

L’interface Qt expose les lectures Mode 06/09 sur un ECU choisi et le rejeu hors ligne des rapports JSON. Débit réel contrôlé par le moteur, confirmation interactive séparée et nouvelle destination obligatoires. Aucune conclusion de conformité physique ni verdict automatique de moniteur.

### Mode 06/09 via ELM CAN (Linux)

The same read-only recipes are available through a fixed ELM CAN profile (6/7/8/9). Serial baud and bus profile are distinct; the engine verifies ATDPN, selects the exact CAN pair, reassembles ISO-TP replies, and checks the advertised MID or InfoType before reading. Reports identify the ELM source and profile rather than SocketCAN and remain compatible with the application-byte review commands. Setup has per-command time limits; the specified diagnostic budget covers discovery and the selected read. A second new JSON destination is mandatory (`--trace-output TRACE.json`). The raw AT commands and replies are replayed against the report before saving; both files can be reviewed offline. The trace is written first and an incomplete pair must not be interpreted as a successful acquisition. Replaying the trace does not establish authenticity or physical vehicle identity.

Recettes Mode 06/09 disponibles en CLI et interface Qt avec profil ELM fixe, consentement, portée physique et destination nouvelle. Le rapport désigne la source ELM ; le rejeu applicatif ne certifie ni le véhicule ni la négociation réelle de l’adaptateur. Aucun effacement ou actionnement.

Offline verification of the paired ELM report and transcript:

    ./camarodiag-native --verify-j1979-elm-monitor-trace REPORT.json TRACE.json NEW_REVIEW.json

Le rejeu vérifie le profil, la séquence de configuration AT, les trames ISO-TP sélectionnées, les échanges applicatifs et les empreintes SHA-256 des deux fichiers. Il ne certifie pas l’identité physique, l’authenticité des données ou les droits de programmation.

### Inventaire physique des moniteurs Mode 06

Avant de choisir un MID, l'utilisateur peut interroger uniquement les pages de disponibilité du calculateur sélectionné :

    ./camarodiag-native --j1979-mode06-discover --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --output-json mids.json --confirm-physical-channel
    ./camarodiag-native --j1979-mode06-elm-discover --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --output-json mids-elm.json --trace-output mids-trace.json --confirm-physical-channel
    ./camarodiag-native --verify-j1979-mode06-inventory mids.json review.json

The Qt operation catalogue exposes both inventory recipes and offline replay. Inventory does not read an individual monitor or imply that a monitor completed. The ELM inventory is also eligible for raw transcript correlation. Every selected read still independently checks current ECU availability.

### CU/5 archive verification / Vérification d’archive CU/5

```sh
camarodiag-native --verify-j1979-maintenance-archive recovered.cm archive.json review.json 1G1FA1RXXR0123456
```

Read-only offline verification of a Linux CU/5 report against the independently saved CM/1 journal. Exit 0: consistent without recovery required; 7: consistent but recovery still required; other nonzero: rejected. The verifier does not authenticate the original device or receipt, does not authorize a retry and never opens USB. Inputs must be distinct and the output must be new.

Vérification hors ligne du rapport CU/5 Linux et du journal CM/1. Le code 7 signale une récupération toujours nécessaire malgré un rejeu cohérent. Aucune communication véhicule et aucune relance de maintenance.

### Linux Release updates

`camarodiag-native --check-updates release 2.1.2 desktop` selects only a newer official package for the compiled Debian architecture and product. `camarodiag-native --download-update release 2.1.2 desktop 2.1.3 NEW.deb` rechecks the exact selected version, verifies length and GitHub SHA-256, and saves a new file without overwrite. Install separately with the normal Debian package manager and system permissions. No automatic root execution. Debug remains unavailable pending protected owner distribution. GitHub metadata integrity does not constitute an independent publisher signature.

### Linux Debug distribution

`camarodiag-native --check-debug-updates cli|desktop` starts Google sign-in using the existing desktop OAuth/Firebase configuration (CAMARODIAG_GOOGLE_DESKTOP_CLIENT_ID, CAMARODIAG_FIREBASE_WEB_API_KEY, CAMARODIAG_FIREBASE_PROJECT_ID and, if required, CAMARODIAG_GOOGLE_DESKTOP_CLIENT_SECRET). It verifies the Firebase-signed owner claim locally and retrieves only the active PR's matching architecture, distribution and product artifact on GitHub. `--open-debug-update cli|desktop RUN_ID ARTIFACT_ID` reauthenticates and revalidates the selected artifact before opening its GitHub download page. The desktop About screen uses these same commands. Tokens are not stored on disk; GitHub retains its own access rules. No Firebase storage or download service is used. Supported Debug package matrix: Debian/Raspberry Pi OS 13 (amd64, arm64, armhf) and Ubuntu 24.04 amd64; no compatibility claim for unbuilt combinations.

### Historical legacy discovery and selected-source scan comparison

The former Python offline entry points now use the native bridge:

```sh
camarodiag-native verify-legacy-discovery --report discovery.json --output discovery-proof.json
camarodiag-native compare-legacy-discovery-scan --discovery discovery.json --scan scan.json --output comparison.json
```

Both commands read original evidence only and reserve an exclusive output. They replay the five historical transports, including ELM/Android framing and J2534 records without a link checksum. They report the selected source's bitmap change without treating a prior discovery as current authorization. The JSON proof is also printed on stdout after durable publication. Native LSR/1 capture binding remains available separately with explicit scope.


### Inventaire live limité aux PID sélectionnés / Selected live inventory

Les commandes historiques `record-live` et `record-legacy-live` arrêtent la lecture des pages d'inventaire dès que chaque PID demandé est explicitement annoncé par la source sélectionnée et que les pages de configuration nécessaires à son interprétation ont été vérifiées. `--j1979-live` et `--j1979-legacy-live` gardent l'inventaire exhaustif par défaut ; ajouter `--selected-inventory-only` pour activer la même politique. Ce choix n'établit pas l'inventaire complet : `inventory_complete` reste faux lorsque des pages optionnelles n'ont pas été lues. Il n'autorise aucun PID non annoncé ni aucune écriture.

SCJ/1 conserve le champ optionnel canonique `selected_inventory_only:true` dans le plan ; LLR/1 réserve le bit 1 de l'octet de flags (bit 0 reste raw-only). LJ/1 conserve ce même plan. Les fichiers antérieurs sans ce champ/bit gardent leur recette exhaustive et leur représentation d'origine. Les lecteurs antérieurs peuvent refuser les nouveaux fichiers utilisant cette extension. Le rejeu vérifie la séquence exacte correspondant à la politique enregistrée, et non simplement un indicateur du rapport.

In numeric mode, a successful raw capture with no interpreted channels is exported as an incomplete historical report (`NO_VERIFIED_MEASUREMENT`); the original observations and capture remain available. No vehicle authentication or whole-vehicle coverage is asserted.


### Acquisition Freeze Frame au format historique

Les anciens points d'entrée Python `camarodiagconnectors-j1979-freeze` et `camarodiagconnectors-j1979-legacy-freeze` sont retirés au profit des commandes C++20 suivantes. Les bibliothèques Python partagées demeurent temporairement pour le portage des autres consommateurs. Le gate final n'a pas encore été exécuté.

```sh
camarodiag-native record-freeze --interface can0 --tx 7E0 --rx 7E8 --vin VIN --frame 00 --pid 0C --output freeze.json --confirm-physical-channel
camarodiag-native record-legacy-freeze --port /dev/ttyUSB0 --protocol 2 --source 10 --vin VIN --frame 00 --pid 0C --output freeze.json --confirm-dedicated-adapter --confirm-functional-scope
```

Utiliser le VIN documenté et des noms de sortie distincts. Ces commandes écrivent le rapport fonctionnel historique dans `--output` et conservent les originaux `.cf` ou `.lfr` / `.lfr.lj` et `.native.json`. Les confirmations interactives natives demeurent. Un échec avant ouverture/configuration donne un rapport négatif local sans réponse ECU inventée ; un préfixe ouvert sans terminal reste disponible dans son format natif. Certains arrêts legacy (notamment réponse tardive partielle, ambiguïté pendant la recette ou épuisement du délai après un sous-échange VIN) ne sont pas représentables fidèlement dans le format historique ; les originaux sont conservés sans fabriquer de rapport.

```sh
camarodiag-native export-freeze-report --capture freeze.json.cf --tx 7E0 --rx 7E8 --vin VIN --interface can0 --version VERSION --started-at UTC --finished-at UTC --output rebuilt.json
camarodiag-native export-legacy-freeze-report --capture freeze.json.lfr.lj --protocol 2 --source 10 --vin VIN --port /dev/ttyUSB0 --baud 38400 --version VERSION --started-at UTC --finished-at UTC --output rebuilt-legacy.json
```

Renseigner les métadonnées réellement conservées de la session (UTC ISO 8601, version et interface) et, si nécessaire, `--transport-problem CANCELLED` ou `TRANSPORT_ERROR`. Les commandes `verify-freeze-report` et `verify-legacy-freeze-report` acceptent les mêmes paramètres et `--report REPORT.json`, avec une nouvelle sortie de preuve SHA-256. Elles vérifient la reconstruction et les métadonnées fournies, mais ne peuvent pas attester les horodatages ni l'interface depuis le seul binaire. Les durées legacy reconstruites sont les sommes des durées des échanges retenus, non les temps morts de la session. Pas d'accès véhicule ni de vérification physique lors du rejeu.

Pour un CF/1 ou un LJ/1 dont seules les données de finalisation manquent, ajouter `--unsealed-prefix --transport-problem TRANSPORT_ERROR` (ou `CANCELLED`). Ce mode exige une recette intégralement rejouable et aucune donnée tronquée ; la preuve déclare explicitement `source_terminal_verified: false` et l'exécution reste incomplète. Les originaux ne sont jamais modifiés. Le champ version d'une acquisition native identifie le moteur C++20, et les durées reconstruites ne certifient pas un chronométrage indépendant.

### Inspection CF/1 historique (migration du client Python)

```sh
camarodiag-native inspect-native-freeze --capture original.cf --output report.json
camarodiag-native inspect-native-freeze-prefix --capture interrupted.cf --vin VIN --output prefix.json
camarodiag-native verify-native-freeze-prefix --capture interrupted.cf --report prefix.json --vin VIN --output proof.json
```

Ces commandes C++20 remplacent les sous-commandes Python `inspect`, `inspect-prefix` et `verify-prefix` de `camarodiagconnectors-j1979-freeze-native`. Le format historique des rapports est conservé, y compris les observations CRC-validées, les états provisoires et les empreintes des fichiers. Le VIN indépendant reste obligatoire pour un préfixe. Une capture avec terminal doit utiliser l'inspection complète. Un préfixe n'atteste aucune exécution complète, et une observation déduite pour arrêter le rejeu n'est jamais publiée comme observation du fichier.

La sous-commande USB Python `capture` est également remplacée :

```sh
camarodiag-native record-native-freeze --port /dev/ttyACM0 --key-file key.bin --capture original.cf --output report.json --tx 0x7E0 --rx 0x7E8 --vin VIN --frame 00 --pid 0C --confirm-physical-channel
```

Le parcours `record-native-freeze` réutilise le même enregistreur CU/2 que `--j1979-freeze-native` et reconstruit le schéma historique après relecture indépendante, comparaison SHA-256 des octets reçus et persistés et vérification de la portée. La variante préexistante conserve son schéma natif. Aucun accès standard tiers n'est soumis à cette preuve de campagne spécifique. Le CLI Python USB, son codec CF/1 et les tests correspondants sont retirés ; le gate logiciel complet reste à effectuer. Aucun test matériel revendiqué.



### Bibliothèques communes en cours de portage (hors CLI)

Les moteurs natifs Linux comprennent désormais la découverte USB ASCII/CD/1,
le planificateur EEPROM/NOR hors ligne, l'inspection CDJ/1, les manifestes de
sauvegarde, le journal SQLite compatible avec le schéma historique, le modèle
TLS 1.3 de référence pour simulation isolée et le vérificateur ZIP DoIP.
Leurs suites natives sont enregistrées dans le Makefile. Les dépendances
SQLite et zlib sont résolues par `dpkg-shlibdeps` lors de la construction
du paquet ; aucune dépendance Python supplémentaire n'est introduite.
Ces bibliothèques ne sont pas encore toutes raccordées au CLI et les anciens
modules Python restent disponibles pour rapprochement des contrats.


### Commandes hors ligne natives (migration de offline_cli.py)

Les commandes hors ligne du pont C++20 comprennent :
`backup`, `verify`, `verify-doip`, `plan`, `inspect-checkpoint`, `inspect-checkpoint-history` et `verify-checkpoint-report`.
Leurs moteurs partagés sont ceux des bibliothèques précédentes. Aucune
communication avec un calculateur ni autorisation de programmation.

```sh
camarodiag-native backup --target local-eeprom --capacity 8 --input image.bin --second-read second.bin --output-prefix saved
camarodiag-native verify --prefix saved
camarodiag-native verify-doip --archive scoped.zip --profile ecu-profile.json --output doip-proof.json
camarodiag-native plan --target local-eeprom --technology spi_eeprom --page-size 4 --input image.bin --patch 1:AABB --protected 4:8 --proposed-output preview.bin
camarodiag-native inspect-checkpoint --input original.cdj --output checkpoint.json
camarodiag-native inspect-checkpoint-history --input before.cdj --input after.cdj --output history.json
camarodiag-native verify-checkpoint-report --input original.cdj --report checkpoint.json --output proof.json
```

Chaque commande accepte --help. Les options inconnues ou simples répétées
sont refusées. Les rapports JSON sont écrits sur stdout et, pour les
checkpoints ou une vérification DoIP avec `--output`, dans une nouvelle destination. Code 2 : erreur d'admission,
d'intégrité ou d'E/S ; code 8 : checkpoint ou historique non SAFE_BUT_BLOCKED ;
code 0 : traitement local réussi, pas une autorisation de reprise.
Les images chargées par backup et plan sont limitées à 64 Mio, les
entrées sont relues avant et après publication et une seconde lecture doit être un
fichier distinct (inode différent). Les chemins de sortie ne sont pas écrasés ;
les répertoires parents sont créés si nécessaire.
`backup`, `verify`, `verify-doip` et `plan` ne sont plus distribuées dans le CLI
Python. Utiliser directement le binaire ci-dessus, sans interpréteur.
Les trois commandes CDJ/1 utilisent également uniquement le binaire natif.
Un rapport peut correspondre à un checkpoint qui exige encore une
intervention : le rejeu publie sa preuve mais renvoie alors le code 8.
Les commandes natives de récupération sont décrites ci-dessous.


### Inspection du journal SQLite hors ligne

`camarodiag-native inspect-programming-journal --input transaction.sqlite`
lit un **journal fermé** et imprime son historique JSON, son état enregistré
et son SHA-256. Si une transaction a été interrompue en cours, le rapport
indique qu'une récupération est requise, sans ajouter d'événement ni
autoriser de reprise. Un fichier de travail SQLite à côté du journal
(`-journal`, `-wal` ou `-shm`) fait refuser l'inspection ; ouvrir ce
dossier en lecture seule ne le répare pas. Le fichier historique Python
utilise le même schéma. Aucune communication avec un calculateur.

### Récupération : inspection et rejeu des dossiers Android et Windows

Les quatre commandes Recovery sont distribuées uniquement par
`camarodiag-native` ; le point d’entrée `camarodiagconnectors-offline` a été retiré. Les journaux, fichiers de secteurs et rapports historiques
restent compatibles par schéma ; aucune opération ECU n'est effectuée.

```sh
camarodiag-native verify-recovery --platform android --journal journal.tsv --family E39 --controller ECM --firmware OS-A --vin VIN --output assessment.json
camarodiag-native verify-recovery --platform windows --journal journal.jsonl --vin VIN --osid 123 --original-bin original.bin --output assessment.json
camarodiag-native verify-recovery-history --platform windows --journal oldest.jsonl --journal newest.jsonl --output history.json
camarodiag-native verify-recovery-history-report --platform windows --journal oldest.jsonl --journal newest.jsonl --report history.json --output proof.json
camarodiag-native verify-recovery-report --report desktop-assessment.json --journal journal.jsonl --original-bin original.bin --output proof.json
```

Utiliser le VIN réel de l'évidence, les identifiants réels pour Android et
deux à huit journaux distincts dans l'ordre ancien vers récent pour les
historiques. Les exemples sont indépendants : choisir de nouvelles sorties.
Le moteur vérifie l'inventaire exact des secteurs, les empreintes des
enveloppes, la chaîne Android ou les phases Windows, et relit les originaux.
Il compare l'intégralité des champs probants des historiques desktop
Windows et des historiques hors ligne. Les dossiers de secteurs et fichiers
originaux ne sont jamais modifiés. Les résultats négatifs d'inspection
peuvent être exportés (code 2) ; aucune preuve positive ne peut être
reconstruite à partir d'une déclaration négative.

Les métadonnées Windows exigent désormais un horodatage ISO 8601 avec
fuseau explicite, et les champs d'identité Android sont admis selon la
validation UTF-8 stricte commune. Le contrôle de stabilité protège des
modifications ordinaires, pas de toutes les courses hostiles sur les chemins.
Le portage des lecteurs et commandes ne constitue pas encore une parité
validée : tests écrits, gate non exécuté, anciennes références Python
conservées jusqu'au rapprochement final.


### Découverte USB publique du CamaroDiag Communicator

Le client historique Python de découverte ASCII et CD/1 dispose d'un
chemin natif Linux, sans pyserial ni compte CamaroDiag :

```sh
camarodiag-native discover-connector --list-ports
camarodiag-native discover-connector --port /dev/ttyACM0 ping
camarodiag-native discover-connector --port /dev/ttyACM0 caps
camarodiag-native discover-connector --port /dev/ttyACM0 status
camarodiag-native discover-connector --port /dev/ttyACM0 verify
camarodiag-native discover-connector --port /dev/ttyUSB0 verify --binary
```

La commande sans préfixe `--list-ports` et la forme historique commençant
par `--port` restent acceptées. L'inventaire Linux utilise uniquement
les entrées ttyACM/ttyUSB de sysfs et les métadonnées USB, sans ouvrir de
périphérique série. Les identifiants USB et la description ne sont pas
des preuves d'identité. Le mode binaire doit être choisi explicitement
sur un prototype compatible et frais ; aucun essai automatique ni ECU I/O.
La découverte exige les réponses historiques exactes du prototype et ne
certifie pas les fonctionnalités des firmwares plus récents.

Le transport CDC 115200 est commun aux sessions de découverte et CU/4-CU/5,
avec délais monotones, restauration locale et ouverture exclusive.
SIGINT et SIGTERM annulent les opérations de découverte et les quatre
commandes Recovery. Les lectures de preuves et recalculs SHA-256 vérifient
l'annulation entre blocs ; un rapport d'inspection interrompu reste
négatif, un rejeu interrompu ne publie pas de preuve positive. Une opération
système individuelle bloquante ou la publication finale déjà engagée ne
sont pas annulées atomiquement. Aucun nouveau contrôle d'accès au diagnostic.
Les suites de régression sont écrites, mais le gate natif reste à réaliser.


### DoIP natif — migration des commandes réseau et DID

Les commandes suivantes reprennent une partie du client Python direct ISO
13400, indépendamment de l'USB et des autres protocoles. Les adresses
numériques et VIN ci-dessous sont des exemples à remplacer par la cible
réellement sélectionnée.

```sh
camarodiag-native doip --host 192.0.2.10 discover
camarodiag-native doip --broadcast-ip 255.255.255.255 --vin VIN discover
camarodiag-native doip --listen --timeout 3 discover
camarodiag-native doip --multicast-ipv6-ifindex 2 discover
camarodiag-native doip --host 192.0.2.10 --trace-file power.jsonl power
camarodiag-native doip --host 192.0.2.10 --vin VIN --tester 0E00 --ecu 1234 vin
camarodiag-native doip --host 192.0.2.10 --vin VIN --tester 0E00 --ecu 1234 did --did F190
camarodiag-native doip --host 192.0.2.10 --vin VIN --tester 0E00 --ecu 1234 obd-dids --layout F40D:1,F40C:2
```

TLS 1.2+ par défaut (port 3496), TCP en clair uniquement avec `--tcp`
(port 13400). Pour TLS, la chaîne de confiance et le SAN IP sont vérifiés ;
`--ca-file`, `--client-cert`, `--client-key` sont facultatifs selon
l'installation. Les chemins de certificats sont admis avant tout trafic.
La découverte et le contrôle de passerelle utilisent UDP 13400, incluant
diffusion IPv4 et multicast/écoute IPv6 sur interface explicite.
La lecture DID utilise le même VIN avant et après lecture et, pour
OBDonUDS, F802/F810. Les réponses et refus sont corrélés aux adresses
logiques et services, avec gestion AliveCheck et NRC 78. Les PDU peuvent
être consignés en JSONL dans un nouveau fichier exclusif.
Les options historiques de délai, P2, P2*, routage et trace sont admises
sur ce périmètre ; les délais décimaux sont limités à trois chiffres
fractionnaires. Les temps de trace sont UTC à la seconde.

Le lot suivant raccorde les lectures DTC, le monitoring, l'inventaire ECU
et la sauvegarde DoIP au même moteur natif. La séquence brute confirmée est raccordée au moteur natif ; sa parité reste à valider. Ne pas supprimer le client Python ni annoncer la parité
avant le rapprochement des contrats, des tests et des consommateurs. Les tests de boucle locale TCP/UDP
et de transport simulé sont écrits, non exécutés ; la négociation TLS
réelle et les transports IPv6/broadcast restent à qualifier. Aucune
qualification physique ni authentification de l'ECU n'est déclarée.


### DoIP natif — DTC, monitoring, inventaire et sauvegarde

Le point d'entrée historique `camarodiagconnectors-doip` est raccordé au
même exécutable C++20 que `camarodiag-native doip`. Le paquet Debian et
`make install-compat-cli` installent cet alias, sans interpréteur Python.
Désinstaller d'abord l'ancien lanceur Python local ; ne pas écraser un
lanceur existant. Les formats de preuves natifs ne sont pas déclarés
identiques octet pour octet aux rapports historiques.

Les commandes historiques suivantes sont maintenant raccordées au moteur
de session C++20. Les lectures SID 19 ne permettent pas d'effacer des DTC.

- DTC/count, DTC supportés/permanents, index de snapshots, snapshots
  et extended records bruts ou décodés, stored records, sévérité,
  compteurs de détection, historiques, mémoire explicite et modes
  legacy mirror/emissions. OBDonUDS et WWH (groupes 42/55/56) vérifient
  F802/F810. Les 40 actions de lecture utilisent un seul sélecteur
  typé et les parseurs natifs de catalogues documentés.
- Monitoring DID simple ou multiple, UDS ou OBDonUDS : identité
  vérifiée après chaque échantillon, AliveCheck pendant les intervalles,
  événements `partial_sample` JSONL vers stderr et résumé négatif
  `monitor_summary` en cas d'interruption. `capture_complete` n'est
  publié qu'après la fermeture de la session et du fichier de trace.
- Inventaire de 1 à 16 adresses logiques explicitement choisies,
  sans balayage implicite, sessions séparées, revalidation de la
  passerelle avant/après chaque adresse, refus TLS fatal et progression
  `inventory_progress` non définitive. Une adresse vérifiée par VIN
  n'est pas une authentification physique du calculateur.
- Sauvegarde d'une région documentée par profil, maximum 8192 blocs
  par passe et 600 secondes pour la double acquisition. Identité VIN
  et DID du profil contrôlée avant, pendant et après chaque passe.
  L'archive n'est publiée qu'après fermeture de la session et du
  journal PDU, égalité des deux lectures et rejeu par le lecteur ZIP
  indépendant. Publication exclusive via un lien physique : aucun
  écrasement. ZIP classique non compressé avec les trois mêmes
  entrées et le manifeste historique ; l'empreinte reste identique.

Exemples (IP, VIN et adresses à remplacer par la cible sélectionnée) :

```sh
camarodiag-native doip --host IP --vin VIN --tester 0E00 --ecu 1234 dtcs --mask FF
camarodiag-native doip --host IP --vin VIN --tester 0E00 --ecu 1234 snapshot-decoded --dtc 123456 --record 01 --did-lengths F40D:1
camarodiag-native doip --host IP --vin VIN --tester 0E00 --ecu 1234 obd-monitor --did F40D --samples 10 --interval 1
camarodiag-native doip --host IP --vin VIN --tester 0E00 obd-ecu-inventory --ecus 1234,1235
camarodiag-native doip --host IP backup --profile scope.json --output capture.zip
```

La commande backup reprend VIN/tester/ECU du profil ; les valeurs
supplémentaires doivent lui correspondre. L'archive reste un rapport
de lecture, non une autorisation de restauration ou de flash.
La publication atomique exige un système de fichiers supportant les
liens physiques ; si une erreur de durabilité intervient après le lien,
le nom publié est conservé. Le ZIP n'est pas compressé et les
horodatages du manifeste sont UTC ; les traces et échantillons utilisent
l'horloge UTC commune à précision microseconde. La campagne de simulation
[47352402469](https://github.com/Hellorheaven/CamaroDiag/actions/runs/47352402469)
a réussi. Les essais physiques sur véhicule, certificats OEM et la
qualification C6 demeurent ouverts.


### Compatibilité des anciens CLI DoIP et CM/1

DoIP comprend désormais aussi l'action historique `sequence`, limitée
à une liste explicite et confirmée deux fois sur un terminal local. Aucune
confirmation redirigée depuis un pipe, aucune relance automatique.
La passerelle est vérifiée après consentement et après fermeture de la
session. Les événements JSONL `sequence_progress` et
`sequence_summary` distinguent réponses partielles et fin de séquence.
La disponibilité du code n'est pas une qualification des commandes ECU.

Pour les journaux de maintenance J1979, utiliser :

```sh
camarodiag-native maintenance-journal --help
camarodiag-native maintenance-journal inspect --journal session.cm --vin VIN --output inspection.json
camarodiag-native maintenance-journal verify --journal session.cm --report inspection.json --vin VIN --output proof.json
camarodiag-native maintenance-journal inspect-prefix --journal interrupted.cm --vin VIN --output prefix.json
```

Les commandes `capture` et `archive` conservent les arguments du CLI
Python et réutilisent les moteurs natifs CU/4 et CU/5. Le budget par
défaut est 60000 ms ; la clé doit être privée et inchangée après
consentement. L'aide détaille les paramètres et la confirmation locale.
Les rapports de compatibilité conservent le schéma historique, et les
commandes natives existantes conservent leur schéma Linux. Un préfixe
déchiré CU/5 reste récupérable avec la commande native dédiée.
Aucun test ni qualification physique n'est déclaré réussi à ce stade.

### Native replacements for the historical physical Mode 04/08 commands

`make install` and both Debian packages install `camarodiagconnectors-j1979-clear` and `camarodiagconnectors-j1979-evap` as aliases of `camarodiag-native`. The same commands are available as `camarodiag-native j1979-clear` and `camarodiag-native j1979-evap`. All paths require a real interactive terminal and two affirmative answers (`OK`, then `YES` or `OUI` with `--fr`). Existing evidence paths are rejected. The result uses the native schema, not a byte-identical reproduction of the historical Python report. Mode 04 writes the independent baseline to `OUTPUT.baseline.json`; both commands reserve `.camarodiag-maintenance/session.cm` in the output parent with a durable recovery marker. Review the existing journal before any new operation; there is no automatic retry or cleanup. Historical reports remain readable through the historical inspectors. The existing explicit-directory native CLI remains available.

### Historical CU/3 native Live console entry

The installed `camarodiagconnectors-j1979-live-native` is a symlink to the C++20 executable, not a Python console script. `camarodiag-native live-native` provides the six actions `capture`, `inspect`, `verify`, `inspect-prefix`, `verify-prefix`, and `export-csv`, with the original named arguments. The ordinary desktop USB Live action continues to use the same production CU/3 transport. The portable report path preserves the independent VIN, capture hash, raw observations and terminal verdict. A malformed original with a valid plan can produce an error-only receipt (exit 2); an independently consistent prefix is explicitly requested (exit 7). The native error text can differ from legacy Python failure receipts; no claim of byte-identical error messages is made. Complete successful and negative-terminal portable schemas are retained. The historical JSON path uses the 128 MiB bounded output limit. The provisioned credential and interactive local approval are unchanged for this dedicated CU/3 path. No new Python code, no vehicle communication in the regression fixtures.

### Historical legacy functional maintenance console

`camarodiag-native legacy-mutation --help` (installed alias `camarodiagconnectors-j1979-legacy-mutation`) replaces the historical Python command for the five fixed legacy protocols. The native engine preserves the dedicated-adapter argument, selected responder set and engine VIN, French or English operator confirmation, durable baseline, durable intent and one admitted operation. The result uses the native schema; `REPORT.json.baseline.json` and `REPORT.json.intent.json` are retained alongside it (empty reserved files do not mean a command was attempted). The old format can still be inspected with `verify-legacy-mutation`; for a native attempted result supply `--report REPORT.json --baseline REPORT.json.baseline.json --intent REPORT.json.intent.json --vin VIN --output PROOF.json`. This offline proof verifies the recorded sequence, not physical provenance or authorization. No automatic retry. An EVAP preparation acknowledgment is not a leak-test result. No Python interpreter is called by the new command.

### Décodage applicatif J1979 autonome

`camarodiag-native --inspect-j1979-application 010C 410C1AF8 application.json`
reconstruit la projection historique de `j1979_campaign_evidence.decode_observation`
à partir des octets, sans Python ni accès à un véhicule. Le moteur est aussi accessible
dans le catalogue graphique Linux, rubrique « Hors ligne — Réponse J1979 ».
Les valeurs arithmétiques historiques ne sont pas des mesures live validées.
Les réponses étrangères, les requêtes de mutation et les trames malformées sont refusées.
Le fichier de sortie doit être nouveau. Les pages de disponibilité, DTC et déclencheurs
Mode 02 utilisent désormais les décodeurs communs aux scans CAN et au rejeu historique.
La suppression du module Python reste subordonnée à la clôture de ses consommateurs.

## Analyse FlexFuel inter-OS (locale)

```sh
./camarodiag-native --inspect-flexfuel-cross-os reference-2012.bin candidat-2013.bin
```

Sous Windows, la même commande est disponible dans CamaroDiag.J2534Bridge.exe.
La référence est reconnue d'après les marqueurs cohérents de l'OS 12648907 ;
le second OS appartient au catalogue étudié (12655008, 12644447 ou 12654753).
Les fichiers complets et courts de 160 octets sont acceptés si leurs
marqueurs sont reconnus. L'ordre des deux fichiers est libre. Les trois
longueurs d'ancrage (16, 32, 64 octets) doivent identifier une position
unique commune avant de rapporter les champs candidats. Les résultats
sont des positions de fichier et des compteurs d'égalité, jamais des
identifiants OBD, valeurs de calibration authentifiées ou preuves d'activation.

L'onglet FlexFuel inter-OS de l'interface Qt lance cette même commande locale
sans shell ; il permet de sélectionner deux fichiers et d'annuler l'analyse.
Aucun adaptateur, VIN, réseau ou écriture de fichier n'est nécessaire.
Tests natifs et UI intégrés aux recettes existantes, non encore exécutés.

L'historique GDS2 candidat accepte également un second corps de 92 octets :

```sh
./camarodiag-native --inspect-gds-calibration-history per-slot be DATA_HEX SECOND_DATA_HEX
```

L'onglet Historique ECU / GMLAN propose le même choix en interface graphique.
Le format et l'ordre des octets restent explicitement sélectionnés ;
la comparaison ne constitue pas une chronologie ECU vérifiée.

## Lecture locale FlexFuel — candidats VAT, OS 12648907

```sh
./camarodiag-native probe-gmlan-identity --interface can0 --tx 7E0 --rx 7E8 --vin VIN_REEL_17_CARACTERES --output flexfuel-local.json --confirm-physical-channel --flexfuel-candidates
```

Le nom d'interface et le VIN sont à remplacer par les valeurs réelles. L'interface SocketCAN doit déjà être configurée sur le réseau physique sélectionné. Confirmation interactive requise, sortie privée créée sans écrasement. Mode exclusif des failure records. Identité stable avant/après, lectures 22 limitées à 20A3/4D04. Aucun balayage, changement de session ou service d'écriture. Le reçu contient des informations privées et ne doit pas être publié. Même méthode que le pont Windows, sans supposer la sémantique ni l'activation FlexFuel. Validation physique groupée en attente.

## Analyse locale des définitions GDS2/VAT (ECM et HVAC)

```
./camarodiag-native --inspect-vat-numeric "deliverable_GM Global v2026.06.06.zip"
./camarodiag-native --inspect-vat-numeric vatbin.bin
```

Cette commande hors ligne ouvre uniquement le membre exact `BinaryFile/vatbin.bin` (maximum 512 Mio) et contrôle sa longueur et son CRC32 si ZIP. Le fichier temporaire privé est supprimé à la fermeture. Le JSON local joint les objets 16924/17297 par clé et libellé exacts, les tableaux 17283/17276, et les parents de contrôle 16982 du même module/libellé. Les positions et scalaires sont des candidats documentaires, **pas** des identifiants DID/CPID qualifiés. Aucun envoi ECU. Extraction ciblée, pas de validation VAT complète ni de CRC des autres membres. Ne pas publier les tuples OEM ou les archives. Sortie bornée (2 048 lignes, 4 096 parents au total), indicateur de troncature explicite. Recette groupée en attente.

## Transactions OEM ciblées FlexFuel et HVAC (état 2.1.2)

Les points d'entrée natifs internes `cd::qualified::run_physical_parameter` et `run_physical_actuator` ouvrent un socket ISO-TP dédié, sur la route compilée. Le débit réel configuré est contrôlé avec netlink; seuls les profils CAN deux fils 33/34/35/36 sont admis, pas le SW-CAN non qualifié. Ils refusent avant l'ouverture toute identité sans profil OEM unique; les catalogues sont actuellement vides. Les décodeurs d'identité, d'admission et d'effet doivent être qualifiés pour la variante exacte et ne reçoivent qu'un lecteur DID borné. Aucun chargement de profil depuis le corpus/JSON, aucune nouvelle commande de mutation CLI ni opcode réseau.

Écriture ciblée: comparaison de l'original, identité et état physique frais, sauvegarde JSON privée à destination absolue nouvelle, réservée avant ouverture véhicule, mode 0600, fsync et relecture via ReservedOutput, une seule tentative de transmission et relecture indépendante. Pilotage: admission indépendante, réponse positive corrélée strictement au CPID, observation bornée, restitution uniquement sur la connexion d'origine si tentative réelle d'émission. Aucun reflash, aucune supposition sur un DID/CPID. La réservation locale n'est pas une garantie contre un autre outil physique branché ni un watchdog matériel; un pilote bloqué peut retarder la restitution. Les profils constructeur, décodeurs applicables, UI et recette physique restent à livrer/valider. Aucun test intermédiaire exécuté.

### Utilisation graphique VAT / FlexFuel

Onglet **VAT / FlexFuel** : choisir une archive GM ZIP ou VATBIN et lancer l'analyse hors ligne (processus enfant natif, annulation et sortie bornée). Dans le catalogue des opérations, choisir **GM / Chevrolet — Lire les candidats FlexFuel VAT**, renseigner l'interface SocketCAN, le VIN attendu et une nouvelle destination JSON. Confirmer localement après le message du moteur. La paire 7E0/7E8 est imposée, le débit réel 500 kbit/s est vérifié. Le rapport documentaire distingue également deux groupes de chaînes de modules portant le même nom grâce à `moduleStringPosition`; un parent de contrôle ne se propage pas à l'autre groupe. Les candidats 20A3 et 4D04 ne sont interrogés que pour l'OS 12648907. Aucun résultat n'autorise une écriture et aucun profil de commande OEM n'est activé. Pas de validation sur véhicule à ce stade.

### Inspection et capture passive CAN / SW-CAN

Dans le catalogue graphique : **CAN — État du contrôleur et débit**, puis **CAN / SW-CAN — Capture passive CSV**. La première opération lit les attributs du noyau, sans ouvrir de canal de diagnostic. Elle distingue CAN physique, interface virtuelle, état actif, mode écoute seule et débit observé. Un débit nominal de 33 333 bit/s est un indice de configuration, pas une identification du transceiver.

Pour la capture, sélectionner le matériel déjà raccordé et configuré en écoute seule par son pilote. Le moteur contrôle le type de lien, l'index, l'état ERROR-ACTIVE, le mode écoute seule (sans loopback) et le débit, avant ouverture puis pendant la capture. Il n'effectue aucune reconfiguration ni émission de trame ou réveil. Durée de 100 à 60 000 ms, maximum 10 000 trames classiques; débits 33 333, 250 000 et 500 000 bit/s. Nouvelle destination CSV privée obligatoire; aucun écrasement.

```sh
camarodiag-native --inspect-socketcan-link --interface can0
camarodiag-native --capture-socketcan-passive --interface can0 --baud 33333 --duration-ms 10000 --output NEW.csv
```

Importer le CSV dans l'analyseur de traces Android. Les horodatages noyau sont ramenés au premier paquet, les formats 11/29 bits et le bus sont conservés, la direction reste UNKNOWN. Les commentaires indiquent le résultat, les pertes de socket observées, les trames locales/remote/error écartées; ils ne constituent pas une preuve d'exhaustivité. Aucun appariement GDS2 automatique ou autorisation ECU. L'arrêt coopératif conserve un fichier local si la publication aboutit; un échec peut laisser un fichier vide ou partiel.

Le chemin actif des transactions ciblées exige désormais un contrôleur réellement actif, ni loopback ni écoute seule, avec état et débit confirmés par rtnetlink. Le SW-CAN ciblé n'est pas encore qualifié : il faut une preuve indépendante de l'adaptateur/transceiver monofilaire, de son mode électrique, de la route ECU et des commandes OEM. Ne pas brancher un simple transceiver CAN différentiel comme s'il était J2411.

Références : [documentation SocketCAN du noyau](https://docs.kernel.org/networking/can.html), [configuration neoVI FIRE 2 (débit SW-CAN 33333)](https://guide.intrepidcs.com/docs/neoVI-FIRE2/Device-Configuration.html), [convertisseur monofilaire PCAN-AU5790](https://www.peak-system.com/products/hardware/couplers-converters/pcan-au5790/). Ces références ne certifient pas un adaptateur effectivement présent. Source et fixtures intégrées; compilation et recette groupées restent à effectuer.


## Rôle du Raspberry Pi dans CamaroDiagConnector

Ce pont Linux est destiné à être exécuté directement sur les systèmes Raspberry Pi compatibles : il constitue le **pont Linux ARM** de CamaroDiag, et pas seulement un outil de développement ou un composant réservé à DoIP. La matrice de distribution du projet prévoit les paquets Linux CLI et GUI pour `armhf` (ARMv7 hard-float) et `arm64`, en plus de `amd64`.

Le Raspberry Pi peut être utilisé comme hôte Linux externe relié à la base ESP32-S3 + deux STM32G4. L'ESP32-S3 garde la connexion directe Android/PC ; le Pi fournit l'environnement Linux, les outils natifs, les services de passerelle et, avec une interface automobile 100BASE-T1 adaptée, les fonctions DoIP.

La disponibilité d'un paquet armhf/arm64 ne garantit pas la compatibilité de chaque génération de Raspberry Pi : le système d'exploitation, le jeu d'instructions, les bibliothèques, la mémoire et les périphériques doivent correspondre à la cible. Le pont Linux demeure partiel sur les transports/fonctions explicitement signalés dans ce README ; aucune parité complète ni qualification véhicule n'est revendiquée.
