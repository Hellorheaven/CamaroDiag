# V48 — Preflight firmware sur Android (PR #117)

## Décision propriétaire du 30/11/2026 — recette matérielle reportée

La publication V48 ne dépend plus de la réalisation d'un flash sur une carte physique. Le propriétaire effectuera cette recette ultérieurement. Les chemins logiciels des trois hôtes et les contrôles de sécurité restent à développer et à tester. Un résultat simulé ne prouve pas une écriture réelle ; une installation sans clés, identité ou admission requises doit rester refusée. Les sections historiques ci-dessous décrivent les étapes de développement et ne réintroduisent pas une obligation de test matériel avant publication.

Ce lot est une **préparation de téléchargement de banc** et non un système OTA opérationnel.
La préversion publique du connecteur 0.1.0 ne dispose que de PING/CAPS/STATUS, sans transport de mise à jour et sans identité cryptographique de carte.

## Livré dans le code

- Depuis l'écran **Mises à jour**, rechercher les préversions GitHub strictement identifiées par leur tag, commit source, nom de fichier, taille et empreinte SHA-256 publiée.
- Ne proposer que les deux images ESP32-S3 de banc connues, sans autre image ou paquet ECU.
- Télécharger une image de banc en cache privé, avec limite de taille, contrôles de longueur exacte et SHA-256, suppression des fichiers partiels en cas d'erreur.
- La découverte USB existante reste en lecture seule ; le bouton **Installer firmware** est inactif. Cette étape n'utilise aucune connexion véhicule, aucun flash physique.

## Ce qui manque avant d'autoriser un flash

1. Confirmer l'identité physique/révision/partition de la carte et un protocole USB dédié authentifié, sans s'en remettre au nom de produit USB.
2. Signer les images et le manifeste de distribution avec une clé éditeur dédiée, et vérifier sa clé publique épinglée dans Android ET dans le bootloader/firmware.
3. Définir un transfert de blocs numérotés et bornés avec acquittements, reprises sans duplication et interruption sûre.
4. Appliquer protections de version, support A/B ou récupération déterministe, vérification de l'image avant commutation, version après redémarrage.
5. Vérifier logiciellement les scénarios de rejet et, **uniquement quand le propriétaire le souhaite**, faire la recette sur carte isolée.

Le SHA-256 GitHub vérifié par le client est une intégrité de transport contre ses métadonnées HTTPS, **pas** la signature cryptographique du fabricant. Le client de banc n'est jamais une autorisation d'écriture physique. La V48 ne doit pas être annoncée avec « mise à jour firmware opérationnelle » avant tous les points précédents.

Aucun test matériel, aucune release APK V48 et aucun merge PR #117 ne sont exécutés par ce lot.

## Directive corrigée — premier flash réservé au rôle Propriétaire Firebase, 29/11/2026

**Périmètre non négociable :** la toute première installation du firmware sur une carte **ESP32-S3 vierge** et les mises à jour ultérieures du firmware **CamaroDiagConnectors** doivent être prises en charge depuis **trois clients** : l'application Android (Kotlin), le pont Windows (C#) et le pont Linux (C++20 ARM/ARM64/x64), **uniquement par câble de données USB-C**. Ni Wi-Fi, ni BLE, ni J2534, ni réseau automobile ne peuvent être utilisés pour transférer l'image sur le connecteur. L'ordinateur n'est **pas** un outil de récupération seulement : ses deux ponts sont des voies de premier flash et d'update à part entière.

**Autorisation propriétaire — correction demandée :** le premier flash des ESP32-S3 est réservé aux **comptes professionnels déjà déclarés propriétaires dans Firebase Auth**, et uniquement ceux-là. Le code Firebase existant utilise le custom claim `owner_functional_tests === true` : il est l'unique source de ce rôle ; ne jamais créer de liste de deux comptes parallèle. Relire les claims actuels dans Firebase Admin SDK, vérifier l'ID token Firebase, la session Google, la vérification de l'e-mail, le statut actif, la révocation et la fraîcheur de la connexion. Les comptes `admin_accounts`, les licences Premium ou les permissions GitHub ne confèrent pas la propriété. Les deux comptes professionnels du propriétaire sont gérés par Firebase, sans copies locales ni secrets dans le dépôt.

La vérification d'éligibilité Firebase est **lecture seule** : elle n'est pas une autorisation de programmer la flash. Le premier flash ne sera activé qu'après mise en place du manifeste signé, de l'identification matérielle et d'une autorisation FIRST_INSTALL cryptographiquement liée au paquet, au matériel et à un nonce à usage unique. Le chargeur ROM d'une ESP32 réellement vierge peut rester accessible à d'autres outils USB tant que les mécanismes matériels ne sont pas provisionnés ; voir ci-dessous.

**Limite physique fondamentale :** sur une ESP32-S3 réellement vierge, le chargeur ROM de fabrication peut être accessible via USB avant installation de notre firmware. Aucun contrôle d'accès ajouté à une application Android/Windows/Linux ne peut garantir qu'une personne disposant physiquement de cette carte ne puisse utiliser **un autre outil** pour écrire sa flash. L'exclusivité **matérielle**, si exigée contre les outils externes, implique un processus de préprovisionnement en usine et les protections matérielles du silicium (p. ex. secure boot/eFuses et politique du mode de téléchargement), avec analyse de récupération et approbation spécifique **avant** toute gravure irréversible. Ne pas prétendre cette exclusivité effective tant qu'une carte vierge n'a pas été provisionnée/qualifiée selon cette chaîne.

**Architecture :** premier flash par protocole USB du chargeur ROM ou dispositif de bootstrap qualifié, et mise à jour du firmware déjà installé par protocole d'update USB dédié ; les deux doivent être disponibles sur les trois hôtes. Pour les cartes vierges, un simple firmware.bin ne suffit pas nécessairement : déployer le bundle complet, décrire offsets/bootloader/table de partitions/app et identifier physiquement révision/capacités. Vérifier manifeste, provenance cryptographique, version et compatibilité ; aucun paquet ECU. La vérification SHA-256 GitHub n'est pas une signature éditeur et ne constitue pas une autorisation. Les tests sur matériel restent à la discrétion du propriétaire et aucune protection eFuse ne doit être activée sans son accord explicite.

**Acceptation** : tests logiciels de refus FIRST_INSTALL sur compte absent, compte tiers, signature invalide, profil carte invalide, version incompatible, paquet altéré, autorisation expirée ou réutilisée ; succès conditionné au rôle Propriétaire Firebase valide sur chacune des trois plateformes, avec refus de tout autre rôle, avec chemin USB-C exclusivement. Tester séparément flash initial et mise à jour ; ne pas annoncer la fonctionnalité complète sur la base de tests simulés. **La PR #117 reste ouverte.**

## Contrat de transfert USB CDU/1 — développement

Le moteur `firmware_update_session.h` sépare le transfert du firmware connecteur de tout accès ECU. Il impose un manifeste signé, la révision matérielle et la taille exactes, une version strictement supérieure, un nonce non nul, un support de récupération et une session USB exclusive. Les blocs sont limités à 1024 octets, avec numéro et offset exacts, et un doublon du dernier bloc n'est acquitté que si les octets sont identiques. La vérification de l'image complète précède toute activation ; aucune réussite n'est déclarée avant redémarrage et relecture d'identité. Le support flash physique et le vérificateur de signature doivent être fournis par la cible qualifiée. Les tests natifs utilisent un support mémoire simulé. Le premier flash ROM, les hôtes et la clé éditeur restent à raccorder ; aucune écriture physique ni activation de protection irréversible n'est effectuée par ce lot.

### CDU/1 framing and acknowledgement
The separate binary codec uses the magic CDU, version 1, opcode, reserved byte, little-endian request ID (32 bits), payload length (16 bits), payload and CRC32. It is bounded to 1048 bytes; CRC detects accidental corruption only. Requests start at ID 1; an identical immediate retransmission returns the previous ACK without executing a physical operation twice. A changed replay, out-of-order frame, timeout or unauthenticated transport aborts staging. ACK contains result, phase, next block sequence and accepted bytes. Manifest signing bytes are the domain CDU1-MAN followed by exactly 88 canonical bytes (board, version, image length, digest, nonce). No remote opcode accepts a supplied reboot identity. The endpoint is ready for an independently authenticated USB transport, but the production discovery loop remains read-only until the pinned signing verifier and qualified flash medium are integrated. First-install ROM is separate.

### Support physique ESP-IDF — adaptateur de partition applicative inactive

L'adaptateur Esp32OtaMedium raccorde le moteur aux fonctions ESP-IDF esp_ota_begin/write/end, à la relecture SHA-256 de la partition et à la sélection du prochain boot. Il refuse l'écriture en l'absence de secure boot actif, de rollback configuré et d'identité qualifiée. Aucun eFuse, bootloader, table de partitions ni ECU n'est modifié. Le firmware de découverte ne crée pas encore de session d'update ; l'admission USB authentifiée, les clés, le provisioning et la recette du redémarrage restent nécessaires. Documentation de référence : https://docs.espressif.com/projects/esp-idf/en/release-v4.4/esp32s3/api-reference/system/ota.html.

### Clients CDU/1 natifs

Les moteurs clients Kotlin, C# et C++20 vérifient les mêmes octets canoniques, la signature RSA PKCS#1 v1.5/SHA-256 (clé éditeur de confiance 2048–4096 bits), la taille, le nonce USB et l'identité matérielle avant staging. Aucun succès n'est retourné sans identité authentifiée après redémarrage. Ces moteurs exigent un adaptateur USB authentifié fourni par le client ; ils ne raccordent pas encore un périphérique physique, ne constituent pas le premier flash ROM et n'activent pas le bouton de production. Le signataire doit délivrer un manifeste lié au nonce de session, indépendamment de Firebase ; aucun secret éditeur ne doit être intégré aux clients.

### Vérification de confiance embarquée

BoundManifestVerifier exige le nonce de session USB attendu et la signature canonique avant consommation. Esp32PublisherSignature vérifie la clé publique DER contre son empreinte provisionnée puis RSA PKCS#1/SHA-256 ; Esp32NonceLedger enregistre et relit le nonce consommé dans les métadonnées NVS locales, jamais sur Firebase. La fraîcheur du nonce et sa liaison à la session USB authentifiée doivent être assurées par le futur transport ; le dernier nonce persistant seul ne constitue pas une protection générale contre les replays. Aucun secret éditeur ni clé de confiance inventée n'est livré. Le firmware prototype ne raccorde pas encore ces classes à une session active.

### Boucle d'échange USB

UsbUpdatePump relie le récepteur borné CDU à Session, relit l'autorisation sur chaque itération, coupe le staging sur perte de transport, erreur de trame, ACK non délivré ou expiration, et ne redémarre jamais automatiquement. La boucle ne lit que 64 octets par itération. Son interface QualifiedUsb reste à implémenter sur le périphérique USB-C authentifié ; aucun Serial de découverte n'est implicitement autorisé. Tests de simulation : lecture fragmentée, retransmission, perte d'authentification, ACK en échec, déconnexion et délais.

### Identification ROM du premier flash

Les trois clients natifs disposent d'un codec SLIP borné pour le chargeur ROM ESP32-S3, avec SYNC et GET_SECURITY_INFO, validation du statut ROM et du chip-id 9. Les commandes de flash, RAM, eFuse et registres sont refusées par ce probe. Une réponse ROM ne prouve ni l'identité cryptographique, ni la capacité flash, ni l'état vierge du matériel : ces contrôles et l'autorisation FIRST_INSTALL restent requis. Référence : https://docs.espressif.com/projects/esptool/en/latest/esp32s3/advanced-topics/serial-protocol.html.

### Autorisation FIRST_INSTALL native

Contrat CDFI1MAN distinct de CDU/1 : identité et nonce USB, chip-id, révision, capacité, version, émission et expiration (300 s maximum), quatre régions fixes du profil Arduino ESP32-S3 et SHA-256 de chacune. Les clients Kotlin/C#/C++20 vérifient la signature RSA, le rôle propriétaire relu et l'identité qualifiée, le header des images et les limites de la partition initiale. Une autorisation est consommée une seule fois avec un registre durable externe ; le snapshot des octets signés reste indépendant du fichier d'origine. Le profil doit être confirmé sur un vrai bundle de production et le registre durable, la source de preuve de carte vierge et le signataire restent à intégrer. Aucun service Firebase de signature ou de stockage n'est créé.

### Transaction ROM de premier flash Linux

Le moteur C++20 limite les commandes au chargeur ROM ESP32-S3 et exige une session USB qualifiée, le propriétaire courant, la signature CDFI1MAN, un consentement et un nonce consommé durablement. Il vérifie l'état vierge du flash par MD5 ROM sur toute sa capacité déclarée, transfère les quatre régions par blocs avec ACK et vérifie leur MD5 relu (intégrité de transport, pas authenticité). Il programme le bootloader en dernier, ne relance pas automatiquement une opération interrompue et exige la nouvelle identité authentifiée après redémarrage. Le moteur n'est pas encore raccordé à un périphérique USB réel ou une commande GUI/CLI ; le profil de carte, la preuve matérielle, le signataire et le stockage durable de nonce doivent être qualifiés avant activation. Aucun eFuse, stub RAM ou accès ECU.

### Transactions ROM Android et Windows

Les moteurs Kotlin et C# suivent la même séquence ROM que C++20 : profil vierge strict, SPI attach/paramètres, MD5 flash vierge, confirmation et consommation durable du permis, quatre régions signées avec bootloader en dernier, ACK de chaque bloc, MD5 relu, fin et contrôle post-redémarrage. Le transport USB réel et le provisioning restent à intégrer. Le premier flash ne doit pas être proposé en production sur la seule base de ces moteurs.

### Transport physique Android USB

FirmwareUsbCdc ouvre explicitement le profil USB natif Espressif 303A:1001, vérifie les permissions et la sélection à chaque transfert, revendique les interfaces CDC sans forcer, borne les lectures/écritures et ne modifie pas DTR/RTS. AndroidFirmwareRomProbe utilise ce transport pour une identification ROM en lecture seule. Le transport fournit aussi une lecture d'ACK CDU bornée. Ce n'est pas encore une preuve d'identité, de carte vierge ou un raccordement au bouton d'installation ; l'admission propriétaire/cryptographique et le cycle de redémarrage restent requis.

### Paquets complets de premier flash sur GitHub Actions

Le workflow construit désormais deux archives de banc indépendantes comprenant bootloader, partitions, boot_app0 et application, avec offsets explicites, SHA-256 et SHA source. Le validateur C++20 réutilise le contrôle de disposition FIRST_INSTALL sur les composants issus du build réel (profil 8 Mio). Les archives sont distinctes des images de mise à jour et restent non signées/non autorisées. Aucun fichier ni clé n'est envoyé à Firebase.

### Conteneur de premier flash signé CDFI1MAN

Format binaire borné : 252 octets canoniques CDFI1MAN, longueur de signature u16 little-endian, signature RSA, quatre composants exacts dans l'ordre du manifeste. Aucun chemin d'archive, aucune clé publique embarquée. Les parseurs Kotlin/C#/C++20 rejettent les tailles/offsets hors profil, hashes erronés, données tronquées ou excédentaires et manifestes non canoniques. La lecture seule n'autorise rien : vérification avec une clé provisionnée séparément, propriétaire actuel, preuve matérielle, nonce et confirmation restent obligatoires. Aucun service Firebase ajouté.

### Registre local de consommation des permis

Les trois hôtes disposent d'un registre local de nonce avec création exclusive, écriture synchronisée et relecture. Un échec conserve la réservation, sans écrasement ni suppression automatique. Android et Linux imposent aussi la synchronisation du répertoire ; Windows utilise une écriture write-through et Flush(true). Le répertoire doit être privé, hors sauvegarde/synchronisation ; une autorité durable inter-hôtes, le provisionnement et la qualification après perte de courant ne sont pas remplacés par ce registre. Aucune donnée Firebase supplémentaire.

### Poste éditeur hors ligne

L'utilitaire C++20 `sign_esp32_bootstrap` produit le conteneur CDFI à partir des quatre composants du build, d'une clé RSA privée déjà détenue par l'éditeur (fichier local privé, non fourni), de l'identité et du défi de la carte qualifiée. Il contrôle la disposition, signe et vérifie les octets, puis réserve un fichier neuf avec relecture ; aucun écrasement, appel réseau ou flash. La fenêtre est de 300 secondes. L'opérateur doit vérifier indépendamment le rôle propriétaire et l'identité du matériel avant de signer. La clé de production, la station qualifiée et le parcours d'autorisation restent à provisionner ; aucun secret ou service Firebase n'est ajouté. L'outil n'est pas inclus dans les ponts distribués.

### Authentification mutuelle CDA/1 du connecteur installé

Le protocole firmware-only CDA1 utilise une clé HMAC-SHA256 par périphérique provisionnée séparément, deux nonces aléatoires, une identité authentifiée (carte/version/digest/capacité/récupération), des preuves directionnelles et une clé de session dérivée. Les enveloppes CDU sont authentifiées par HMAC et séquences strictement croissantes dans chaque direction. Une erreur détruit la session. Aucun identifiant USB ou compte Firebase seul ne peut établir la confiance ; la clé éditeur de signature reste distincte. Le backend ESP32 mbedTLS est disponible, mais la boucle physique et le provisionnement de clés ne sont pas encore raccordés. Les tests OpenSSL emploient uniquement des clés fictives.

### Composition embarquée CDA + CDU + signature + flash

SecureUsbUpdateSession raccorde le handshake mutuel, les enveloppes HMAC, le vérificateur du manifeste lié au nonce, le registre local, le moteur de transfert et le support mémoire. Aucun Session d'écriture avant preuve mutuelle. La composition ESP32 Esp32SecureUpdate utilise mbedTLS, NVS et Esp32OtaMedium ; elle exige une interface PhysicalUpdateUsb effectivement exclusive et isolée, une identité mesurée et des clés provisionnées. La boucle découverte n'est pas modifiée et ne bascule pas en mode update sans la qualification du matériel. L'ACK d'activation ne redémarre jamais automatiquement. Test intégration complet simulé, sans ECU.


### Raccordement CDA/1 aux transports natifs des trois hôtes

Le client Kotlin `Esp32FirmwareUsbAuth`, le client C# du même nom et le client C++20 `AuthenticatedSession` implémentent la négociation CDA, la vérification de l'identité attendue et les enveloppes HMAC ordonnées. Les adaptateurs Android USB CDC, Windows COM natif et Linux ttyACM natif raccordent le canal au moteur CDU. Ils ferment la session dès qu'une preuve est invalide, la liaison est perdue ou l'admission cesse. Après activation, une reconnexion physique explicite est requise, suivie d'une nouvelle authentification et d'un nonce différent ; le moteur CDU contrôle ensuite la carte, la version et le digest de l'application. Aucun secret de production n'est inclus. Les parcours GUI/CLI de mise à jour doivent encore fournir les identifiants provisionnés, la clé éditeur épinglée, l'admission et la reconnexion. Les tests de rejet de la carte inattendue, du MAC falsifié et du rejeu sont écrits ; leur résultat dépend du prochain gate pertinent.

### Géométrie du premier flash et vérification intégrale avant démarrage

Les validateurs Kotlin, C# et C++20 refusent désormais les régions de partition qui se chevauchent, les mauvais alignements, les entrées tronquées, les marqueurs inconnus et les sommes MD5 de table incorrectes lorsqu'elles sont présentes. La région bootstrap OTA ne doit pas recouvrir une partition étrangère. Après les quatre écritures et leurs relectures, le moteur compare en plus le MD5 ROM de toute la capacité déclarée à une image attendue construite par flux (octets signés, remplissage FF dans les zones restées vierges). Une divergence empêche la fin de programmation et le redémarrage automatique ; l'état nécessite une récupération explicite. MD5 est ici une vérification de cohérence de relecture imposée par le protocole ROM, et ne remplace pas la signature RSA/SHA-256 du paquet. Tests de géométrie, de remplissage et de corruption hors zone ajoutés ; aucune qualification matérielle revendiquée.


### Paquet de mise à jour CDU signé, propre à la session

Les trois hôtes lisent le même conteneur `.cdu` : 96 octets canoniques CDU1-MAN, longueur de signature u16 little-endian, signature RSA PKCS#1/SHA-256 et image applicative exacte. Le lecteur vérifie taille, SHA-256, domaine et absence de données supplémentaires ; la vérification d'admission compare ensuite la carte, le nonce CDA courant, la version strictement supérieure et la capacité disponible, avec la clé éditeur provisionnée indépendamment. Un conteneur CDFI de premier flash ou un binaire de banc seul ne constitue pas une mise à jour autorisée. Le poste éditeur local `sign_esp32_bootstrap --sign-update` produit ce format sans réseau, sans écraser un fichier existant et sans inclure la clé dans le paquet. Les tests des trois langages couvrent l'import et le transfert simulé ainsi que les rejets d'intégrité, de signature et de session. Le nonce doit provenir de la session authentifiée encore ouverte ; après déconnexion, il faut recommencer l'autorisation. Le provisionnement réel, le parcours opérateur et la qualification matérielle restent requis.


### Raccordement du mode embarqué USB dédié — V48

Le profil PlatformIO `esp32s3-secure-usb-update` raccorde désormais `setup/loop`, le pilote natif USB Serial/JTAG, CDA/CDU, les vérificateurs et l'OTA. Aucun service CAN, Bluetooth, Wi-Fi ou ECU ne démarre dans ce mode. Le profil générique est volontairement inerte sans `CD_UPDATE_ISOLATION_GPIO` défini par le schéma de la carte ; aucune broche n'est supposée. L'entrée active-haut doit être pilotée par un interverrouillage indépendant attestant USB exclusif et isolation véhicule, avec état par défaut bas. La configuration doit être adaptée au matériel et exclure les broches réservées. Le pilote refuse les écritures partielles, borne les délais, et ne redémarre pas automatiquement.

Le provisionnement indépendant (NVS `cdu_provision`, lecture seule par ce runtime) comporte `board` (16 octets), `credential` (32 octets), `publisher_pin` (SHA-256 de 32 octets) et `publisher_der` (DER RSA de 2048 octets maximum). Aucun secret n'est inclus dans le dépôt. Le registre `cdu_slots` utilise des entrées `slotXX` (sous-type partition OTA en hexadécimal) : version u32 LE, longueur u32 LE, SHA-256 de l'image exacte (40 octets). Le premier slot doit être initialisé par le provisionnement approuvé, indépendamment du paquet reçu. Les métadonnées de la cible sont enregistrées et relues avant de sélectionner le prochain boot ; l'isolation est revérifiée après cette opération. Au redémarrage, le digest est recalculé depuis la partition effectivement exécutée. Le bootloader doit réellement disposer du secure boot et du rollback ; la validation d'un boot pending n'est effectuée que dans le mode USB dédié après les contrôles locaux d'identité, de confiance, de crypto et de disponibilité USB, et uniquement si l'anti-rollback à effet eFuse n'est pas configuré. Aucun eFuse n'est programmé par ce lot.

Cette implémentation ne fournit pas les valeurs de provisionnement, ne qualifie pas la carte et ne remplace pas les raccordements opérateur sur les trois hôtes. Le build embarqué et les régressions logicielles de ce nouveau lot doivent encore être exécutés. Conformément à la décision propriétaire du 30/11/2026, la recette physique est reportée et ne bloque pas la V48.

### Génération de confiance indépendante — lot V48

Le poste de provisionnement hors ligne dispose désormais de `connectors/host/linux-native/tools/provision_esp32_keys.cpp` (C++20/OpenSSL, non distribué avec les ponts). Compilation locale :
```sh
g++ -std=c++20 -Wall -Wextra -Werror -pedantic connectors/host/linux-native/tools/provision_esp32_keys.cpp -lcrypto -o provision_esp32_keys
```
Sur une station de confiance, créer un répertoire parent privé (0700), puis utiliser `--init-publisher NOUVEAU_REPERTOIRE` une seule fois. La paire RSA 3072 est générée localement ; la clé privée PKCS#8 est chiffrée AES-256 par une phrase secrète saisie sans écho (aucun argument, variable d'environnement ou journal). Conserver le fichier `publisher.pem` et sa sauvegarde chiffrée exclusivement dans le coffre de signature. `publisher.der` et `publisher.sha256` sont publics mais leur distribution doit être authentifiée indépendamment. Ne jamais régénérer la racine pour chaque release ou carte.

Pour chaque carte, `--init-board REPERTOIRE_EDITEUR NOUVEAU_REPERTOIRE_CARTE` vérifie l'empreinte éditeur, génère une identité de 16 octets et une clé HMAC de 32 octets distinctes, et produit `board.bin`, `<board_hex>.key`, les deux fichiers publics et `provision-nvs.csv` (références relatives aux fichiers, aucun secret dans le CSV). Les répertoires et fichiers sont créés exclusivement (0700/0600), sans écrasement. Les secrets ne sont pas affichés. Une sortie partielle doit être mise en quarantaine, sans écrasement ni réutilisation.

Le répertoire de confiance hôte est séparé par SHA-256 hexadécimal de l'UID Firebase vérifié : Android `noBackupFilesDir/firmware-trust/<uid_sha256>`, Windows `%LOCALAPPDATA%/CamaroDiag/firmware-trust/<uid_sha256>`, Linux `~/.local/share/CamaroDiag/firmware-trust/<uid_sha256>`. Provisionner indépendamment les fichiers publics et les seules clés de carte autorisées via un canal privé. Ne pas transférer `publisher.pem` aux hôtes ou à l'ESP32-S3. Ne rien stocker dans Firebase ou publier comme artefact GitHub. Linux exige une vraie session propriétaire et les fichiers privés locaux ; `camarodiag-native --update-connector-firmware /dev/ttyACM0 BOARD_HEX --isolated` affiche le défi courant et demande le fichier signé puis les confirmations de transfert et d'activation, et la reconnexion physique authentifiée.

Le générateur **n'admet aucune carte au premier flash** : l'identité aléatoire doit être liée indépendamment à une carte physique qualifiée ; les fichiers produits ne prouvent ni l'état vierge, ni secure boot/rollback, ni l'interlock. Le CSV est une entrée pour une future procédure de provisionnement NVS locale et approuvée, pas une image NVS créée, une opération flash ou une qualification. Il reste à intégrer cette étape au parcours premier flash et à établir les métadonnées du slot initial. La recette physique est différée. Les tests CI emploient uniquement des clés éphémères, détruites à la fin de la fixture, jamais des clés de production.
