# Blocage d’intégration — sessions UDS profilées sur transport Android

Date : 2026-12-25  
Périmètre : CamaroDiag 2.1.2 — FlexFuel / identification E39-E39A  
Branche : `chore/unified-ci` — PR #139

## État après le raccordement du 25 décembre 2026

Le blocage de contrat de transport est levé au niveau de l’API : `UdsReadOnlyClient` accepte maintenant un `UdsPayloadTransport` en plus du transport CAN brut, et `ProfiledUdsReadSession.open` possède une surcharge qui accepte le `UdsClient` de la session réservée et exige la correspondance exacte de ses métadonnées physiques avec le profil. `BluetoothObdManager.withSelectedProfiledUdsReadSession` appelle cette surcharge à l’intérieur de `withSelectedUdsReadSession` ; il réutilise donc le mutex, l’epoch, la restauration STN et les routes J2534/ELM existantes. La capture reste une identification en lecture seule et ne qualifie ni une écriture ni une activation FlexFuel.

Le gestionnaire effectue maintenant le précontrôle du profil et de la cohérence protocole/format CAN avant de réserver ou négocier un transport. Le panneau de statut `FlexFuelObdParameterStatusPanel` est raccordé au workspace d'identification ECU pour les LFX 2012–2015 ; il expose les observations candidates et les prérequis manquants sans lancer de capture UDS. Le blocage restant pour l'identification profilée est l'absence de profil OEM de production sourcé et donc l'absence d'appel UI à `withSelectedProfiledUdsReadSession` avec un profil admissible. Aucun profil ou DID n’a été ajouté.

## Comportement initial constaté

- `ProfiledUdsReadSession.open` dans `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt` accepte exclusivement un `RawCanFrameTransport`.
- Cette session construit un `UdsReadOnlyClient` qui gère lui-même ISO-TP sur des trames CAN brutes.
- Le parcours Android existant expose les sessions physiques via `BluetoothObdManager.withStnUdsSession` / `withSelectedUdsReadSession` et remet un `UdsClient` fondé sur `UdsPayloadTransport`.
- Pour STN/OBDLink, `StnUdsPayloadTransport` délègue segmentation et réassemblage ISO-TP au firmware STN via STPX. Il ne fournit volontairement pas de trames CAN brutes.
- La réservation Android protège déjà la session par mutex, epoch de connexion, contrôle de présence physique et restauration de la configuration adaptateur à la sortie.

## Problème précis

Les deux contrats ne sont pas interchangeables. Adapter artificiellement un transport de PDU UDS en `RawCanFrameTransport` ferait croire à l’inventaire profilé qu’il possède les trames ISO-TP alors que le STN ne les expose pas. Ouvrir un deuxième transport depuis l’inventaire contournerait la réservation Android et risquerait une interférence avec la télémétrie, une connexion remplacée ou la restauration de l’adaptateur.

En conséquence, les captures `ProfiledUdsIdentityCapture` ne sont pas encore raccordées à la session Android FlexFuel. Leurs valeurs ne doivent pas être présentées comme une capture physique obtenue par l’interface.

## Éléments encore manquants

1. Un profil de lecture ECM de production documenté pour Camaro 2012–2015 3.6 LFX, avec les six DID d'identité, leur encodage, les adresses physiques, les identifiants matériels/OS/calibration/CVN et une référence documentaire traçable. Aucun de ces éléments ne sera déduit d'un OSID seul ou inventé.
2. Un appel depuis le parcours UI FlexFuel qui ne propose la capture que lorsqu'un profil de production admissible est effectivement chargé. Aucun bouton d'identification ne doit annoncer une capacité inexistante.
3. Une provenance explicite et persistée pour chaque capture : type de connecteur, preuve de session physique, endpoint attribué et epoch/session. Les seuls CAN IDs et le VIN du véhicule sélectionné ne suffisent pas à certifier l'origine physique.
4. Le raccordement des observations brutes de chaque réponse au rapport d'audit FlexFuel, avec distinction entre capture d'identité, données mesurées, hypothèses et qualification. La capture d'identité seule ne doit pas produire de statut d'activation.

## Solution technique envisageable

Le client de lecture profilée et la surcharge sur `UdsClient` sont désormais présents. Le gestionnaire Android appelle l'ouverture profilée dans `withSelectedUdsReadSession`, après un précontrôle véhicule/profil/protocole et avant toute requête d'identité ; la correspondance des métadonnées physiques du client est vérifiée dans `ProfiledUdsReadSession.open`. La prochaine implémentation dépend d'un profil OEM de production vérifiable : une fois cette preuve disponible, raccorder ce profil au parcours UI FlexFuel, puis conserver les observations brutes et leur provenance dans le rapport. La liste blanche des DIDs est transmise à la session UDS réservée et vérifiée à chaque lecture.

Le chemin STN doit utiliser `observeRead` pour les observations qui exigent la conservation des réponses brutes et ne doit pas convertir une réponse NRC 0x78 en identité complète. Toute interruption, perte d’epoch ou restauration adaptateur échouée doit invalider la capture.

## Décision / autorisation

Aucune décision utilisateur n’est requise pour le simple ajout du client de lecture profilée si le contrat reste strictement en lecture seule et réutilise la session Android réservée. En revanche, tout nouveau profil OEM, DID d’identité ou mécanisme de transport parallèle est exclu sans source constructeur vérifiable et sans décision technique explicite.

## État de sécurité

- Aucun DID ni profil OEM ajouté par ce document.
- Aucune lecture ECU déclenchée.
- Aucune écriture, programmation, restauration ou activation FlexFuel autorisée.
- Aucun test, build, compilation ou CI exécuté.
- Firebase non touché.


## Modifications de raccordement

- `diagnostic/.../ReadOnlyUdsDiagnostics.kt` : `UdsReadOnlyClient` fonctionne désormais sur le contrat PDU complet `UdsPayloadTransport`; la surcharge profilée vérifie les métadonnées physiques request/response/format avant toute lecture d’identité. Le constructeur CAN brut existant reste disponible via un adaptateur ISO-TP.
- `diagnostic/.../UdsClient.kt` : le module communication transmet le `UdsClient` sans exposer son transport sous-jacent.
- `communication/.../BluetoothObdManager.kt` : ajoute `withSelectedProfiledUdsReadSession`, qui appelle l’ouverture profilée dans `withSelectedUdsReadSession`; aucun transport parallèle ni seconde réservation n’est créé.
- Le raccordement n’est pas encore appelé par l’interface FlexFuel : aucun profil de production documenté n’est présent pour justifier une sélection réelle. Cette étape reste volontairement bloquée jusqu’à disposer des preuves OEM nécessaires.


## Précontrôle avant réservation (25 décembre 2026)

`BluetoothObdManager.withSelectedProfiledUdsReadSession` refuse désormais avant toute admission de connecteur : un timeout hors de 1 à 30000 ms, un protocole non pris en charge, un format CAN étendu qui ne correspond pas au protocole choisi, ou un profil dont les contraintes véhicule/VIN/identité/allowlist/référence documentaire sont invalides. Cela évite de négocier/configurer un adaptateur pour un profil qui sera de toute façon rejeté par `ProfiledUdsReadSession.open`. La vérification physique de l'endpoint exact reste effectuée dans `open` après création du client réservé et avant toute requête d'identité.


## Unification de la capture d'identité (25 décembre 2026)

Les trois entrées `ProfiledUdsReadSession.open` (client UDS Android déjà réservé, transport PDU et transport CAN brut) déléguaient auparavant à trois blocs copiés de décodage et de comparaison des six champs d'identité. Ces blocs sont maintenant centralisés dans `createSession(approved, client, vehicle)`. Chaque transport conserve son contrôle d'admission et son endpoint ; la capture, le décodage ASCII/HEX, la comparaison stricte VIN/famille/HW/OS/calibration/CVN et la création du fingerprint utilisent une implémentation commune. Cela réduit le risque qu'une surcharge valide une identité différemment des autres. Cette modification est une factorisation de code, pas une preuve de profil OEM ni un raccordement UI.


## Portée FlexFuel 2012–2015 (25 décembre 2026)

Le moteur de qualification documentaire `FlexFuelObdParameterPlan` couvre maintenant les années modèle Gen5 LFX 2012 à 2015. Une capture UDS n'est admissible que si l'année du véhicule sélectionné appartient elle-même à l'intervalle `capture.modelYears`; elle n'est plus artificiellement rejetée au motif qu'elle ne vaut pas 2012. Le panneau de statut utilise l'année décodée du VIN ECU uniquement lorsque ce VIN est physiquement corroboré avec le VIN sélectionné et que l'année est dans la plage prise en charge. Une année absente, non corroborée ou hors plage ne retombe pas silencieusement sur 2012 : l'identité reste non qualifiée.

Cette extension de périmètre ne crée aucun profil OEM 2013–2015, ne généralise pas les observations expérimentales de BIN 2012, et ne transforme pas les données E39/E39A en procédure de programmation. Les documents et associations HPT/BIN spécifiques au millésime 2012 restent explicitement des éléments de recherche 2012.


## Inventaire multi-module raccordé au gestionnaire physique (25 décembre 2026)

Le diagnostic dispose maintenant d'un parcours d'inventaire séquentiel sur les sessions UDS physiques déjà réservées : `BluetoothObdManager.scanSelectedProfiledUdsModules` délègue à `ProfiledUdsModuleInventory.scanSessions`, qui n'appelle le gestionnaire que pour un module disposant d'un unique profil compatible. Chaque module admis passe par `withSelectedProfiledUdsReadSession` et récupère sa propre fermeture/restauration de session, son verrou et son contrôle d'epoch. Les modules sans profil ou avec profils ambigus restent `PROFILE_REQUIRED` sans ouverture de connecteur. Le parcours ne réalise que l'identification read-only et n'autorise jamais la programmation.

Ce raccordement est une API de diagnostic, pas encore une fonctionnalité affichée dans l'interface : aucun profil ECM/TCM/BCM/etc. de production correctement sourcé n'est actuellement disponible pour Camaro 2012–2015 LFX. Il ne faut donc pas exposer un bouton d'inventaire tant que le jeu de profils n'est pas alimenté par des définitions OEM vérifiables.


## Raccordement effectif du statut dans le workspace (25 décembre 2026)

Le panneau `FlexFuelObdParameterStatusPanel` est maintenant appelé depuis `Lfx2012FlexFuelCard` dans `CalibrationWorkspaceScreen.kt`, juste après le titre de la carte FlexFuel. Le message « profil OEM de production indisponible » et les champs d'identité/prérequis manquants sont ainsi visibles dans le parcours utilisateur réel du workspace, et non uniquement dans un composable isolé. Ce raccordement est informatif : aucun bouton d'acquisition, service ECU ou autorisation d'écriture n'est ajouté. Le raccordement de la capture UDS physique reste bloqué par l'absence de profil OEM de production sourcé et de provenance de capture persistée.


## Corroboration VIN ECM dans le parcours FlexFuel (25 décembre 2026)

Le panneau d'audit, le panneau de statut OBD, l'affichage du fingerprint LFX et les deux actions de mémorisation (identité et OS) exigent désormais `physicalEcmVinMode09Matched` en plus de l'égalité VIN et de `vinComparison.matches`. Ce booléen provient de `GmlanMode09Admission.physicallyAttributedEcmVin` et atteste l'attribution du VIN Mode 09 au répondant ECM physique ; une simple égalité de chaînes VIN ou une réponse provenant d'un simulateur ne suffit plus. Cette garde ne qualifie pas le calculateur pour FlexFuel et ne remplace pas le profil UDS OEM manquant.

- Garde de liaison ajoutée à l'inventaire : la session retournée par le fournisseur doit porter exactement le profil figé et approuvé pour ce module (profilId, VIN, endpoint, allowlist et définitions d'identité inclus via l'égalité du profil complet). Une session étrangère ne peut pas faire passer un autre calculateur pour le module demandé.


## Couverture UI LFX 2012–2015 (25 décembre 2026)

Le workspace expose maintenant une section FlexFuel pour les véhicules Gen5 LFX des années 2012 à 2015. Pour 2012, la carte historique existante reste inchangée et contient le statut de qualification. Pour 2013–2015, seule une carte de statut de qualification est affichée : aucune télémétrie SAE, PID ou procédure spécifique à 2012 n'est extrapolée aux millésimes suivants. Le statut reste fondé sur la corroboration VIN et les champs d'identité effectivement observés ; le profil OEM de production reste indisponible.


## Conservation des octets d'identité observés (25 décembre 2026)

`ProfiledUdsIdentityCapture` conserve désormais, en plus des valeurs décodées de `UdsEcuIdentity`, les octets de données exacts retournés pour chacun des six champs d'identité, indexés par `UdsIdentityField`. La capture copie les tableaux à l'entrée et retourne des copies à chaque accès, afin qu'un appelant ne puisse pas altérer les observations conservées. Cela sépare explicitement octets observés et libellés décodés. Ces octets ne sont pas encore rattachés au rapport d'audit/export FlexFuel et ne fournissent pas, à eux seuls, une preuve de transport physique ou une qualification d'écriture.


## Raccordement du statut multi-années (25 décembre 2026)

Le workspace expose maintenant une carte FlexFuel pour les Camaro Gen5 LFX 2012–2015. La carte 2012 conserve ses contrôles de relevé SAE historiques ; les années 2013–2015 n'affichent que le statut de qualification, sans extrapoler les PID ou les observations propres au parcours 2012. Le nom E39/E39A affiché comme famille observée provient désormais du champ ECU Mode 09 seulement lorsque le VIN est attribué au répondant ECM physique (garde `physicalEcmVinMode09Matched`). Il reste une observation candidate, pas une preuve d'identité suffisante. L'OSID n'est affiché que si son répondant correspond également au répondant de la capture d'identité LFX existante ; en l'absence de cette liaison pour 2013–2015, il reste volontairement absent.


## Cohérence millésime / VIN dans l'interface (25 décembre 2026)

Le panneau de qualification reçoit maintenant le millésime du véhicule sélectionné. Il ne retient ce millésime que si le VIN ECM est physiquement corroboré et si le millésime décodé depuis ce VIN correspond exactement au véhicule sélectionné et appartient à 2012–2015. En cas de VIN non corroboré, inconnu ou contradictoire, le millésime de preuve devient invalide et l'identité reste non qualifiée. Le statut est affiché dans la section d'identification ECU pour les LFX 2012–2015 ; la carte de télémétrie SAE/historique spécifique à 2012 demeure strictement limitée à 2012. Le panneau n'est pas dupliqué dans cette carte.


## Contrat de fingerprint pour les transactions (25 décembre 2026)

Le validateur `FlexFuelObdParameterPlan.hasCanonicalIdentityToken` est partagé avec le constructeur de `FlexFuelObdParameterTransaction.Definition`. Les champs Hardware Part Number, Calibration ID et CVN d'une définition transactionnelle rejettent donc aussi les valeurs placeholder (`unknown`, `n/a`, `not available`, etc.), les chaînes nulles/vides/non canoniques et les motifs composés uniquement de zéros ou de `F`. La validation de qualification et la validation à la frontière de définition ne divergent plus sur ces champs. Aucun profil de production ni transaction exécutable n'est créé par ce durcissement.


## Politique unique des jetons d'identité et références de preuve (25 décembre 2026)

`DocumentedUdsReadProfile` réutilise maintenant la validation canonique partagée de `FlexFuelObdParameterPlan` pour les quatre jetons d'identité, au lieu de maintenir une seconde liste de placeholders. La référence documentaire du profil et celle d'une définition de transaction sont également refusées si elles sont vides ou portent un placeholder connu (`unknown`, `TBD`, `not available`, valeur entièrement nulle ou `FF`, etc.). Les références synthétiques des fixtures restent clairement synthétiques ; aucune ne devient un profil de production. Aucun profil ECM LFX OEM n'a été ajouté.


## Attribution OSID indépendante de l'historique LFX 2012 (25 décembre 2026)

Correction de l'affichage du statut FlexFuel : le panneau ne conditionne plus l'OSID GMLAN à `fuelIdentityCurrent`, capture propre au parcours historique LFX 2012. Il exige désormais que le VIN GMLAN corresponde au VIN sélectionné et physiquement corroboré, que la lecture ne soit pas en échec et que le `responseCanId` GMLAN soit présent dans la liste des répondants effectivement observés lors de l'identification Mode 09 courante. Cela permet d'afficher l'OSID attribué au même répondant sur les millésimes 2013–2015 sans emprunter une capture 2012, ni relâcher la liaison au répondant. L'OSID reste une observation d'identité, jamais une preuve suffisante de compatibilité ou une autorisation d'écriture.


La garde OSID est en outre restreinte au répondant `0x7E8` lui-même, et pas simplement à n'importe quelle adresse présente dans la liste Mode 09. La preuve VIN utilisée par `GmlanMode09Admission` est explicitement attribuée au répondant ECM 7E8 ; l'OSID n'est donc affiché que si son VIN concorde et si son adresse de réponse est exactement celle de ce même ECM observé.


## Filtrage OSID de l'inventaire documentaire BIN/HPT (25 décembre 2026)

Le panneau d'audit FlexFuel transmettait auparavant l'OSID GMLAN à l'inventaire documentaire après une simple égalité de VIN et l'absence d'échec de lecture. Cette garde était moins stricte que celle du panneau de statut : elle ne liait pas l'OSID au répondant ECM physique Mode 09. Le raccordement utilise maintenant la même attribution stricte : VIN ECM physiquement corroboré, VIN GMLAN concordant, lecture sans échec, réponse exactement `0x7E8` et présence de ce répondant dans les adresses Mode 09 observées. Un OSID provenant d'un autre calculateur ne peut donc plus sélectionner les références BIN/HPT de l'inventaire FlexFuel. Cette correction ne transforme pas l'OSID en preuve de compatibilité ECU et ne qualifie aucun firmware ou paramètre.


## Attribution physique du sous-ensemble Mode 09 exporté (25 décembre 2026)

Le JSON d'identification ECU pouvait inclure `primaryMode09Evidence` sur la seule base d'un VIN capturé égal au véhicule sélectionné et de l'absence de simulation. Le sous-ensemble est maintenant émis uniquement si `physicalEcmVinMode09Matched` et `vinComparison.matches` sont vrais et si la capture provient exactement du répondant `0x7E8`. Les champs Mode 09 aplatis restent exportés comme observations non attribuées ; l'export ne transforme pas les listes CALID/CVN en association certifiée. Cette garde n'ajoute aucune qualification de compatibilité firmware.


## Validation de la borne d'inventaire Mode 01 pour le relevé LFX (25 décembre 2026)

Le relevé LFX stocke `firstUnresolvedPid` comme la première valeur PID dont la page de support n'est pas résolue, et non comme un membre de la liste des cinq PID carburant demandés. La borne est désormais contrainte à `0x01..0x100` : `0x100` représente la borne exclusive après la dernière page PID sur un octet. Cela conserve les frontières intermédiaires telles que `0x41` ou `0x61` tout en rejetant une sentinelle négative ou hors plage qui pourrait fausser l'état `UNSUPPORTED` / `NO_VALID_RESPONSE`. Les pages déjà observées restent utilisables ; aucune absence n'est déduite d'une page non résolue.

La même frontière d'entrée rejette désormais également toute valeur de `supportedPids` hors de `0x01..0xFF`. Les pages Mode 01 ne peuvent annoncer que des PID sur un octet non nuls ; une valeur hors domaine indique une observation de support invalide et ne doit pas être conservée dans un relevé physique.


## Cohérence entre inventaire Mode 01 J2534 et borne non résolue (25 décembre 2026)

Le modèle `Lfx2012FuelReadOnly.Survey` valide désormais une propriété spécifique à la source J2534 : lorsqu'une page de support Mode 01 est non résolue, aucun PID annoncé ne peut être égal ou supérieur au premier PID de cette page. La découverte J2534 conserve les pages précédentes et convertit la base de page non résolue en borne inclusive du premier PID (`firstUnresolvedPid`). Cette règle n'est volontairement pas appliquée au chemin ELM : son marqueur `1` peut signaler une attribution multi-répondants incomplète tout en conservant des bitmaps d'autres répondants, et ne constitue donc pas une borne numérique comparable. Aucun PID au-delà d'une page J2534 non vérifiée ne peut ainsi être porté dans un `Survey` comme supporté.


## Liaison des octets vérifiés aux réponses brutes du relevé FlexFuel (25 décembre 2026)

Le constructeur de `Lfx2012FuelReadOnly.Survey` acceptait auparavant un octet décodé dans `verifiedBytes` dès lors que la réponse brute correspondante était non vide. Le contrat ne prouvait donc pas, à sa frontière, que l'octet présenté comme vérifié était bien celui contenu dans la réponse conservée. Le même écart existait pour le byte du type de carburant et pour les tableaux d'octets du contexte moteur.

Le constructeur exige maintenant que chaque valeur de `verifiedBytes` soit exactement celle extraite de la réponse brute par le parseur partagé `CamaroUdsProtocol.parseLfxFuelPidBytes`. Le byte de type de carburant est lié de la même façon à sa réponse, et chaque champ de contexte est comparé au résultat de `LfxFuelOperatingContext.parsePinnedReply`. Une valeur décodée issue d'une autre réponse ou d'une autre tentative ne peut plus être associée à un texte brut simplement non vide.

Cette vérification ne qualifie pas le transport ni l'ECU à elle seule : la corroboration VIN/répondant et les gardes de session du gestionnaire physique restent nécessaires. Aucun DID, profil OEM, seuil ou paramètre FlexFuel n'est ajouté.


## Conservation de la provenance brute des relevés physiques FlexFuel (25 décembre 2026)

Le relevé validé par `inspectVerified` conserve désormais les réponses OBD textuelles exactes pour les PID carburant, le type de carburant et le contexte moteur, en plus des octets décodés. Les invariants du snapshot lient les réponses conservées aux octets observés ; les réponses invalides restent conservées comme données brutes sans devenir des mesures.

La fenêtre d'historique détache également les cartes de réponses brutes lors de l'admission et de la copie. L'export CSV détaillé passe au schéma `lfx-fuel-v3` et ajoute la colonne `raw_response`, distincte de `raw_hex` (octet décodé). Le ViewModel utilise maintenant cet export détaillé pour tous les exports d'historique : le bouton existant ne perd donc plus la trame textuelle brute lorsque le contexte moteur ou une comparaison épinglée est absent.

Cette provenance n'ajoute aucune qualification OEM et ne transforme pas les réponses non attribuées en mesures. Les relevés créés par l'ancien chemin générique `inspect` n'ont pas de réponse brute source associée ; les colonnes restent alors vides, sans reconstruction artificielle.


### Précision sur les observations brutes non qualifiées

La conservation d'une réponse brute ne signifie pas que son octet est qualifié. Les invariants du snapshot imposent l'égalité uniquement lorsqu'un octet décodé est effectivement marqué comme mesure ; une réponse parseable mais non admise dans les champs vérifiés reste conservée dans `raw_response` sans promotion. Les réponses invalides restent également visibles comme texte brut. L'export détaillé est maintenant systématique depuis l'action UI d'export d'historique ; le schéma est `lfx-fuel-v3`.


## Cohérence d'identité des réponses brutes persistées (25 décembre 2026)

Les réponses OBD brutes conservées dans un `Snapshot` sont désormais explicitement liées à l'identité physique vérifiée du même relevé. Le constructeur refuse une carte de réponses carburant, une réponse de type carburant ou des réponses de contexte moteur si le snapshot ne porte pas le VIN et le répondant physique vérifiés. Il refuse également une réponse de type carburant sans observation de type correspondante et une réponse de contexte sans ligne de contexte correspondante. Ces contrôles empêchent de rattacher à un snapshot des octets de transport orphelins ou provenant d'une acquisition non identifiée. Ils ne qualifient pas à eux seuls les réponses : les octets promus en mesures restent soumis aux contrôles de correspondance parseur/réponse brute.

Fichier : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`. Commits code : `c90311437e9e3255a5472b809881bb10a2fbd0e6`, `addb2ed13147c9a51a74bca32d8c465e8c1337c7`. Lecture statique uniquement ; aucun test, build, compilation, CI ou communication ECU.


## Rejet des réponses brutes vides ou contradictoires avec le support PID (25 décembre 2026)

Le contrat de `Lfx2012FuelReadOnly.Snapshot` a été resserré sur les réponses de transport persistées : une chaîne vide ne peut pas être conservée comme observation brute ; une réponse carburant, type carburant ou contexte moteur ne peut pas être associée à un PID marqué `UNSUPPORTED`. Les réponses parseables mais non qualifiées restent admissibles comme texte brut uniquement lorsque le PID n'est pas déclaré non supporté ; elles ne deviennent pas des mesures. Pour les valeurs qualifiées, l'égalité avec le parseur partagé reste obligatoire.

Fichier : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`. Commits : `dcd430fe74686fa622410038e61a3b1126b33b71` et `a33eb0209a5385acc9970ec16b429f72597ea790`. Aucun test/build/compilation/CI n'a été exécuté.


## Cohérence finale des observations brutes et du support PID (25 décembre 2026)

Le modèle `Snapshot` interdit maintenant trois incohérences supplémentaires : les chaînes vides ne sont pas des réponses brutes conservables ; une réponse carburant ne peut pas exister pour un PID déclaré non supporté ; la même règle vaut pour le PID type carburant et les PID de contexte moteur. Une réponse brute parseable mais non qualifiée reste une observation brute possible si le PID n'est pas marqué `UNSUPPORTED`, sans devenir une mesure. Les champs qualifiés restent comparés aux octets du parseur correspondant. Cela complète les contrôles d'identité VIN/répondant et d'association entre réponse et observation.

Fichier : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`. Commits : `dcd430fe74686fa622410038e61a3b1126b33b71`, `a33eb0209a5385acc9970ec16b429f72597ea790`.


## Extension de l'audit d'identité FlexFuel LFX 2012–2015 (25 décembre 2026)

Le panneau d'audit d'identité de l'onglet FlexFuel est maintenant affiché pour les Camaro LFX des années 2012 à 2015. L'année du véhicule est transmise au panneau de statut OBD ; l'évaluation ne retombe donc pas implicitement sur 2012 pour les VIN 2013–2015. L'inventaire expérimental HPT/BIN reste strictement limité à 2012 par son propre contrôle de périmètre, et les fonctions de relevé PID carburant, d'archive BIN et de connaissance liée aux relevés restent limitées à 2012.

La lecture OSID GMLAN peut maintenant produire une capture d'identité OS pour 2012–2015 LFX uniquement si le VIN Mode 09 est attribué au répondant ECM physique 0x7E8, si le VIN correspond au véhicule sélectionné, si le millésime décodé du VIN correspond à l'année du véhicule, et si la capture n'est pas issue d'une simulation. La possibilité de comparer un OSID ne qualifie ni E39/E39A, ni la compatibilité FlexFuel, ni un service d'écriture. La mise en référence OS conserve en outre les contraintes de transport physique J2534 déjà existantes.

Limites non levées : aucun profil OEM E39/E39A de production qualifié pour les Camaro 2012–2015 LFX ; aucun DID/service FlexFuel ciblé validé ; le fingerprint complet VIN/OSID/Hardware Part Number/Calibration ID/CVN n'est toujours pas exposé par une même capture UDS physique qualifiée. Les fonctions VAT et relevé PID sont toujours 2012 uniquement et ne doivent pas être interprétées comme une mesure d'éthanol ni une activation.


## Séparation du nom ECU Mode 09 et de la famille matérielle E39/E39A (25 décembre 2026)

Le panneau FlexFuel affichait un nom ECU Mode 09 `E39`/`E39A` comme candidat, mais le réutilisait aussi comme champ `ecuFamily` de l'objet de qualification. Cette réutilisation était trop permissive : un nom rapporté n'est pas le champ famille lu et validé par un `ProfiledUdsReadSession`. Le nom Mode 09 reste visible comme candidat documentaire ; `ecuFamily` reste absent jusqu'à réception d'une capture UDS profilée complète. La liste des preuves manquantes continue donc d'indiquer la famille ECU non qualifiée.

La revue a aussi relevé deux comparaisons de type incohérentes dans les panneaux UI : `GmlanIdentityEvidence.responseCanId` est une chaîne hexadécimale, pas un entier. Les deux contrôles d'attribution au répondant 0x7E8 convertissent maintenant explicitement cette chaîne en identifiant CAN avant comparaison avec les adresses Mode 09 observées. Cela évite de comparer un `String` à un `Int` et conserve la contrainte d'attribution au répondant ECM physique.

Fichiers concernés : `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelIdentityAuditPanel.kt`. Ces corrections sont de la revue statique ; aucun test, build ou compilation n'a été exécuté.


## Disponibilité réelle de l'action de mise en référence OS (25 décembre 2026)

Le bouton de mise en référence OS était affiché activable dès qu'une lecture GMLAN était disponible, alors que le ViewModel refusait l'action hors du pont J2534 physique. Cela créait une action apparemment disponible mais sans effet sur les autres routes. Le ViewModel expose maintenant un prédicat unique `canPinFlexFuelOperatingSystemBaseline()` qui reprend les gardes exactes de l'action (licence, session physique non simulée, VIN/répondant ECM corroborés, millésime LFX 2012–2015, OS courant et pont J2534). L'action de mise en référence réutilise ce prédicat et l'interface désactive explicitement le bouton lorsque la condition n'est pas satisfaite. Le contrôle de suppression du baseline reste indépendant et local.

Fichiers : `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `CamaroDiagApp.kt`. Aucun test, build ou compilation exécuté.


## Concordance explicite du millésime VIN dans l'évidence FlexFuel UI (25 décembre 2026)

La qualification de corroboration physique du panneau OBD exige maintenant que le millésime décodé du VIN Mode 09 soit égal au millésime du véhicule sélectionné et appartienne à la plage LFX prise en charge (2012–2015). Un VIN qui correspond textuellement mais dont le millésime décodé est absent ou incohérent ne suffit donc plus à marquer la corroboration VIN comme acquise dans le plan FlexFuel ; l'OSID et le nom ECU candidat sont également écartés de cette preuve UI.

Fichier : `FlexFuelObdParameterStatusPanel.kt`. Commit : `f3de2e119abd6104fb1d0999fde9c53891c03a71`. Aucun test, build ou compilation exécuté.


## Format d'adressage du répondant ECM (25 décembre 2026)

Les deux panneaux FlexFuel vérifient maintenant également que l'identifiant GMLAN du répondant est au format standard 11 bits (trois chiffres hexadécimaux) avant de le comparer à 0x7E8. La comparaison numérique seule aurait aussi accepté une représentation 29 bits telle que `000007E8`, alors que la voie LFX admise ici est le canal standard 7E0→7E8. La correspondance avec les répondants Mode 09 de la session courante reste obligatoire.

Fichiers : `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelIdentityAuditPanel.kt`. Commits : `4f42d65c93e51db55b01c06905febbf0bf53089c`, `ff77073527769f732c68d57f04dbca5163eff440`. Aucun test/build/compilation exécuté.


## Correction du périmètre de capture OSID pour LFX 2012–2015 (25 décembre 2026)

La voie ViewModel avait été étendue aux Camaro LFX 2012–2015, mais `Lfx2012IdentityComparison.captureOperatingSystem` réutilisait encore `Lfx2012FuelReadOnly.isTargetProfile(2012, ...)`. Cette fonction refuse volontairement tout millésime autre que 2012 pour les relevés PID carburant. Conséquence : même après une lecture GMLAN valide, les millésimes 2013–2015 ne pouvaient pas produire de capture OSID FlexFuel à épingler. La capture OSID dispose maintenant d'un contrôle distinct : VIN Camaro valide, millésime VIN égal au véhicule (2012–2015), moteur LFX, VIN GMLAN identique et répondant ECM standard `7E8`. La restriction `isTargetProfile(2012, ...)` reste intacte pour les relevés carburant 2012.

Le contrôle d'éligibilité du véhicule dans le ViewModel exige également explicitement la génération Gen5, RPO LFX et la concordance entre millésime sélectionné et millésime décodé du VIN. La capture OSID ne doit pas accepter le répondant étendu `18DAF110` sur ce chemin, car la preuve Mode 09 utilisée par ce flux exige actuellement le répondant ECM standard `7E8` ; accepter les deux formats créait une possibilité de mélanger deux endpoints physiques différents.

Fichiers : `Lfx2012IdentityComparison.kt`, `CalibrationViewModel.kt`. Aucun test, build ou compilation exécuté.


## Précision sur la portée du répondant GMLAN (25 décembre 2026)

La fonction générique `Lfx2012IdentityComparison.captureOperatingSystem` conserve l'acceptation des deux adresses primaires documentées dans son modèle d'observation (`7E8` et `18DAF110`) : elle sert aussi à comparer des captures génériques de répondants différents et doit préserver cette possibilité. En revanche, le flux d'épinglage FlexFuel LFX 2012–2015 exige une attribution stricte au même répondant ECM standard `7E8` que le VIN Mode 09 corroboré. Le ViewModel applique donc ce filtre avant de créer `fuelOsIdentityCurrent`, et `canPinFlexFuelOperatingSystemBaseline` le revérifie avant d'activer l'action. Le panneau ne peut ainsi pas épingler une observation étendue `18DAF110` comme si elle provenait du répondant standard `7E8`.


## Admission stricte des captures UDS destinées à FlexFuel (25 décembre 2026)

`FlexFuelObdParameterPlan.evidenceFromProfiledUdsCapture` transforme une capture `ProfiledUdsIdentityCapture` en évidence FlexFuel, mais le contrôle local n'exigeait pas que la capture provienne du canal ECM standard utilisé par le flux Mode 09 corroboré. Le contrôle exige maintenant le module ECM Gen5, LFX 2012–2015, VIN Camaro valide avec millésime décodé égal au véhicule, référence documentaire canonique, et endpoint standard exact `0x7E0 → 0x7E8` (pas d'identifiant étendu). Le profil doit couvrir le millésime sélectionné et les six champs d'identité doivent toujours être présents et canoniques. Cette fonction demeure un convertisseur de preuve ; elle ne crée pas de profil OEM, ne lance pas de lecture et n'autorise aucune écriture.

## Cohérence des disponibilités des actions de référence FlexFuel (25 décembre 2026)

La revue des actions UI a identifié deux cas où l'interface pouvait annoncer une action disponible alors que le ViewModel la refusait silencieusement : mise en référence de l'identité LFX 2012 sans licence Premium / disponibilité du relevé physique / profil cible exact, et lecture des candidats VAT sans licence Premium. Le ViewModel expose maintenant canPinFlexFuelIdentityBaseline() avec les mêmes prérequis que l'action, puis l'action réutilise ce prédicat. Le panneau reçoit ce résultat par identityBaselinePinAvailable et désactive le bouton lorsque la garde n'est pas satisfaite. canReadFlexFuelVatCandidates() tient désormais compte de la licence Premium, prérequis déjà imposé par la méthode de lecture.

Cette correction ne modifie aucun DID, service UDS, profil OEM, donnée d'identité ni protocole d'acquisition. La lecture VAT reste une collecte d'observations candidates 2012 uniquement ; elle ne constitue ni une mesure d'éthanol ni une activation. Aucun profil de production E39/E39A n'est ajouté et aucune écriture ECU n'est rendue disponible.

Fichiers : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt, app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt ; raccordement UI existant dans FlexFuelIdentityAuditPanel.kt.
Commits : bd5b54a740c26eb0c61aecc959312d79380d734c, f0cd4bcf328ccc1360c50d8e94990a90462b75e2. Lecture statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## Cohérence des actions exposées FlexFuel avec les prérequis ViewModel

La revue de l'interface a identifié et corrigé une divergence entre l'état activé du bouton d'épinglage de l'identité et les gardes réellement appliquées par `CalibrationViewModel`. L'épinglage d'identité utilise maintenant un prédicat dédié qui reprend la licence Premium, la route physique de relevé, l'absence de simulation et d'acquisition concurrente, le VIN Mode 09 corroboré, la correspondance VIN/répondant et le périmètre LFX 2012. Le panneau ne s'appuie plus sur le seul booléen générique de correspondance physique pour activer cette action.

Les lectures GMLAN et VAT ont des gardes d'admission distincts de l'épinglage. Les prédicats de disponibilité prennent maintenant en compte la licence Premium ; la disponibilité VAT tient aussi compte du blocage de campagne fonctionnelle. Le raccordement du panneau à ces prédicats est effectué dans `CamaroDiagApp`.

Cette correction concerne l'honnêteté de l'interface et l'admission des lectures. Elle ne lève aucun blocage de qualification OEM : aucun profil E39/E39A de production, DID FlexFuel ou service d'écriture n'est établi ici. Aucun test, build, compilation, CI, communication ECU ou écriture ECU n'a été exécuté.


## Concordance du millésime VIN dans les actions de l'audit FlexFuel (25 décembre 2026)

La revue de `FlexFuelIdentityAuditPanel` a trouvé que son garde local `physicalMatch` vérifiait l'attribution physique du VIN Mode 09 et son égalité textuelle avec le véhicule sélectionné, mais ne contrôlait pas le millésime décodé du VIN. Le panneau pouvait donc activer les actions de lecture d'identité GMLAN (et afficher comme attribuées des observations OSID) alors que le statut de qualification OBD, plus strict, rejetait cette même identité faute de millésime concordant.

Le panneau exige maintenant également `vinModelYear == modelYear` et un millésime compris dans `FlexFuelObdParameterPlan.supportedModelYears` avant de considérer le VIN comme preuve physique admissible pour ses actions et ses rapprochements. La garde de lecture VAT reste complétée par sa propre politique ViewModel ; ce correctif aligne le point d'entrée UI et l'attribution documentaire, sans remplacer cette politique.

Aucun DID, service, profil OEM, donnée de mesure ou autorisation d'écriture n'est ajouté. Aucune lecture ECU n'a été exécutée. Lecture statique uniquement ; aucun test, build, compilation, CI ou accès Firebase.


## Admission concurrente des acquisitions FlexFuel (25 décembre 2026)

Les actions ViewModel `readGmlanIdentification()` et `readFlexFuelVatCandidates()` contrôlaient la campagne fonctionnelle et l'absence d'une autre lecture GMLAN, mais ne répétaient pas toutes les gardes d'acquisition présentes dans l'interface. Un appel direct ou un événement UI devenu obsolète pouvait donc tenter de démarrer une lecture GMLAN/VAT pendant une lecture d'identité Mode 09, un relevé carburant ou une capture mémoire J2534. Les deux actions vérifient maintenant ces états avant de réserver `isGmlanReading` et de démarrer le transport. Cela complète la garde d'interface sans changer les protocoles, les données lues ou les autorisations ECU. Aucun test/build/compilation exécuté.


## Attribution physique requise avant la lecture GMLAN via J2534 (25 décembre 2026)

Le chemin J2534 de `canReadGmlanIdentification()` considérait auparavant le pont connecté comme suffisant pour déclarer la lecture disponible. L'interface appliquait aussi un garde VIN Mode 09, mais l'action ViewModel pouvait être appelée sans cette corroboration. Le prédicat est maintenant commun aux routes J2534 et UDS profilée : VIN Mode 09 physique identique au véhicule, comparaison VIN positive, millésime VIN concordant et répondant standard ECM 7E8 présent dans la session. L'action réévalue le prédicat avant le transport. Le pont J2534 reste un transport, jamais une preuve d'identité. Aucun profil OEM, DID ou service nouveau n'est supposé. Aucun test/build/compilation exécuté.


## Présentation explicite d'une observation OSID GMLAN non attribuée

Le panneau d'audit affichait un OSID GMLAN avec un libellé générique dès que le VIN de l'observation correspondait, même si le répondant CAN n'était pas celui de l'ECM physique corroboré par Mode 09. L'OSID brut reste consultable avec son identifiant de répondant, mais l'interface indique désormais explicitement qu'il n'est pas rattaché à l'ECM physique. Le libellé d'OSID corroboré et la couleur d'accent ne sont utilisés que lorsque l'observation répond aux conditions d'attribution au même ECM `7E8`.


## Raccordement des actions de référence carburant aux deux écrans (25 décembre 2026)

Le panneau LFX 2012 est partagé par l'onglet FlexFuel dédié et l'écran Calibration. Les prédicats ViewModel `canPinLfx2012FuelReference()` et `canClearLfx2012FuelReference()` sont maintenant transmis par les deux chemins jusqu'à `Lfx2012FlexFuelCard`, via les paramètres de `CalibrationWorkspaceScreen` pour le second chemin. L'interface reflète ainsi les prérequis de licence, de profil, de VIN/répondant, de mesure courante et de session pour les deux entrées ; les actions réexécutent leur propre garde au clic. Cette correction d'interface ne change pas la qualification des mesures et n'autorise aucune écriture ECU.

Fichiers : `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`. Commits : `535f2ee847a1fd6d8b36366f49bec8cdb409d2fb`, `ecbb55c26fcd557a4eaebd3bf2c90f3947089ddd`, `77b4ecad426e3cf77cb694de594c7d7c2d78c6f8`. Lecture statique uniquement ; aucun test, build, compilation, CI, communication ECU ou écriture ECU.


## Périmètre du point d'entrée GMLAN et épinglage d'identité

Le point d'entrée `canReadGmlanIdentification()` est propre au flux d'audit FlexFuel. Son garde vérifie désormais explicitement que le véhicule est une Camaro Gen5 LFX 2012–2015, avec VIN Camaro valide et millésime décodé concordant, en plus de la corroboration physique Mode 09 ECM 7E8 et du transport disponible. La présence d'un pont J2534 ne suffit donc jamais à elle seule et ne permet plus d'appeler ce flux pour un autre véhicule.

Le garde d'épinglage du fingerprint carburant 2012 reprend le millésime de l'observation Mode 09, le répondant 7E8 et la normalisation des VIN. Les comparaisons VIN du panneau et de l'épinglage OS sont insensibles à la casse, sans accepter un VIN différent. Ces changements ne qualifient pas un profil OEM E39/E39A et ne débloquent aucun service d'écriture. La lecture VAT demeure un inventaire de candidats en lecture seule.

Commits code : `41e8f03a7f6778216ec987930ef404231416592f`, `e2fa9339afb69a064140a23a219854b64edd690e`, `4d8f4f9a5ee03cf4b1044654cc20b5703b5a5a55`. Aucun test, build, compilation, CI ou communication ECU exécuté.


## Effacement local des références d'identité — garde d'acquisition

Les boutons de suppression des références d'identité et OSID étaient désactivés pendant une acquisition, mais les méthodes ViewModel ne revalidaient pas elles-mêmes cette condition. Des prédicats dédiés `canClearFlexFuelIdentityBaseline()` et `canClearFlexFuelOperatingSystemBaseline()` sont désormais partagés entre l'interface et les actions. L'effacement local reste autorisé sans licence lorsque le système est au repos ; il ne réalise aucune communication ECU. Les actions refusent maintenant un effacement sans référence existante ou pendant une lecture/capture.


## Bouton de lecture Mode 09 — cohérence avec les gardes d'acquisition

Le bouton de lecture d'identification ECU dans l'écran Calibration ne reflétait pas tous les états d'acquisition déjà bloqués par `readCalibrationIdentification()`. Il pouvait rester activé pendant une acquisition UDS/DoIP, GMLAN, relevé carburant ou capture mémoire J2534. Son état est désormais aligné sur ces gardes et sur l'occupation du canal CAN ; l'action ViewModel continue de refuser toute lecture concurrente. Aucun protocole ou identifiant constructeur n'a été ajouté.


## Sérialisation des acquisitions carburant avec les sessions UDS et DoIP

Les lectures FlexFuel et carburant 2012 partagent les interfaces physiques et les sessions de diagnostic. Les gardes de démarrage du relevé carburant, de l'identification Mode 09, de la lecture GMLAN et de l'inventaire VAT refusent maintenant de démarrer lorsqu'une autre acquisition concernée est déjà active : identité Mode 09, GMLAN/VAT, relevé carburant, capture mémoire J2534, lecture UDS ou session DoIP. Les entrées UI dédiées (onglet FlexFuel, carte LFX de Calibration et panneau d'audit) reflètent également ces états pour éviter de présenter une action comme disponible pendant une session concurrente.

Cette correction ne crée aucun profil constructeur, DID ou autorisation d'écriture. Elle traite uniquement la contention des acquisitions. Aucun test, build, compilation, CI ou communication ECU exécuté.


## Cohérence des commandes locales d'identité avec les opérations diagnostiques actives

Les boutons de pin/clear OSID et fingerprint VIN/CALID/CVN du panneau d'audit tiennent maintenant compte du verrou global `busy` transmis par l'écran, en plus des prédicats locaux ViewModel. Le verrou couvre les campagnes fonctionnelles et acquisitions diagnostiques globales, y compris les activités qui ne sont pas représentées par les seuls indicateurs de lecture FlexFuel. Les méthodes ViewModel continuent à revalider leurs prérequis locaux ; l'effacement demeure une opération locale et ne génère aucun trafic ECU.

Le dialogue de remplacement de référence carburant désactive également sa confirmation si le contexte n'autorise plus l'épinglage, si la mesure n'est plus rapportée, si elle correspond déjà à la référence ou si une lecture carburant est en cours. Cela évite une confirmation visuellement disponible qui aboutirait à un retour silencieux du ViewModel.

Commits UI : `4e9361e97da88464f5ae0485c060c8865e29540f`, `fa46ef1843928c7431b1c4f3381941c6451e3741`. Aucun test, build, compilation, CI, communication ECU ou écriture ECU exécuté.


## Admission symétrique des lectures mémoire J2534 et UDS/DoIP

Les contrôles UI et l'action ViewModel de capture mémoire J2534 refusent maintenant le démarrage lorsqu'une lecture d'identité Mode 09, GMLAN, carburant, UDS, DoIP ou signal OBD-B est active. Les champs et actions UDS DID/DTC et DoIP de l'écran Calibration sont également désactivés pendant les acquisitions d'identité/carburant/GMLAN et les captures mémoire. Ce verrou est une protection contre les transactions concurrentes ; il ne qualifie aucun accès mémoire supplémentaire et n'autorise aucune écriture ECU. Aucun test/build/compilation/CI/communication ECU exécuté.


## Référence capteur LFX : compatibilité kit non démontrée

La référence affichée pour le profil LFX 2012–2015 doit rester une piste documentaire et non une pièce déclarée compatible. La fiche DSX du kit Camaro LFX indique « Genuine GM Flex Fuel sensor » sans publier le numéro de pièce. Le catalogue d'applications Continental associe SE1004S à GM 13577429, mais ne répertorie pas la Camaro LFX dans les applications citées. En conséquence, CamaroDiag affiche maintenant explicitement que 13577429 / SE1004S n'est pas une compatibilité de kit vérifiée et que la référence exacte du capteur monté dans le kit DSX reste à confirmer auprès du fournisseur. Aucune recommandation d'achat ferme ni activation ECU ne découle de cette piste.


## Verrouillage des acquisitions FlexFuel face aux opérations DoIP/OBD

La disponibilité et les méthodes d'acquisition GMLAN/VAT, ainsi que le relevé PID carburant LFX 2012, excluent désormais explicitement une découverte de passerelle DoIP et une acquisition de signaux OBD déjà actives. Les prédicats de disponibilité réutilisent ces états afin que l'interface se désactive avant l'appel ; les méthodes ViewModel répètent la vérification à l'entrée pour couvrir les appels directs ou les événements UI différés. Les effacements locaux des références d'identité VIN/CALID/CVN et OSID utilisent également ces états comme garde. Cette correction ne modifie aucun transport ni service OEM et n'ajoute aucune autorisation ECU.

Fichier de code : `CalibrationViewModel.kt`. Commits : `c124a50f4cacbeb118c328ac3700d67ab76a4d3a`, `4b722789db9475f76be97d17720c7912473dc7c4`. Aucun test, build, compilation, CI ou accès ECU n'a été exécuté.


## Admission UI du relevé d'identité ECU

Le bouton partagé de lecture d'identité ECU dans l'onglet FlexFuel et l'écran Calibration dépend maintenant d'un prédicat ViewModel explicite. Celui-ci reflète la licence Premium, le blocage de campagne fonctionnelle, les acquisitions Mode 09/GMLAN/carburant/J2534/UDS/DoIP et la disponibilité d'un canal OBD ou d'un pont J2534. Les deux points d'entrée UI transmettent le prédicat correspondant au composant ; une lecture ne peut plus être présentée comme disponible lorsque le ViewModel la refuserait immédiatement pour absence de licence, campagne bloquée, acquisition concurrente ou transport absent.

Cette disponibilité ne constitue ni une identification ECU qualifiée ni une autorisation d'écriture. La lecture peut rester informative ou simulée selon la route ; le fingerprint FlexFuel n'est publié que par le chemin physique corroboré existant. Aucun DID/profil OEM n'a été ajouté. Commits : `4cfce8aa9b986445091a1e22c1fd4a92b35a92e5`, `a86e57241803cadf21517c5c28591d85b2f75eab`, `734a397e849e67fe8a8f90133ddb46e0ce1c5e54`. Aucun test, build, compilation, CI ou communication ECU exécuté.


## Actions de référence carburant et sérialisation des acquisitions

Les prédicats ViewModel des actions locales de référence carburant LFX 2012 (épinglage/remplacement et effacement) refusent désormais toute opération pendant les acquisitions Mode 09, GMLAN, capture mémoire J2534, UDS, DoIP, découverte DoIP, signaux OBD ou relevé carburant. Cela aligne les appels ViewModel sur l'état global qui désactive déjà les boutons dans l'interface. Ces actions ne déclenchent aucune écriture ECU ; la correction concerne uniquement la cohérence des opérations locales de référence.

Commit : `acd2917e595275870417459a43cfdf74f4539014`. Aucun test/build/compilation/CI exécuté.


## Export du fingerprint ECU et état de licence/session

Le bouton d'export des identifiants ECU utilisait auparavant uniquement la présence d'une observation exportable dans l'état UI. Or l'action exige également une licence Premium et un compte authentifié ; le bouton pouvait donc être actif sans que l'action puisse produire de fichier. Le ViewModel expose maintenant `canExportEcuIdentification()`, qui reprend ces prérequis, et la carte LFX reçoit ce prédicat dans l'onglet FlexFuel et dans l'écran Calibration. L'action vérifie à nouveau l'UID au moment de l'exécution. L'export est un rapport JSON d'identification en lecture seule ; il ne constitue pas un backup mémoire ni une permission d'écriture ECU.

Commits : `a412e55034d808e8fd31d93ef487f8d3483f8f24`, `0f0c8090cbab46f4fdd8dc199bfd1a7bc822bb10`, `3c300bbea1c0bca029ccc2ce37d75b654f2518d2`. Aucun test/build/compilation/CI exécuté.


## Propagation des pertes de session dans l’inventaire UDS profilé — 25 décembre 2026

Le parcours scanSelectedProfiledUdsModules distingue désormais les erreurs d’identité ECU des erreurs qui invalident le transport physique :

- Une réponse absente, négative, malformée ou une identité incomplète reste classée IDENTITY_UNVERIFIED pour le module concerné, lorsque la session physique reste exploitable.
- Une perte de transport reconnue par ObdTransportFailurePolicy, un échec de restauration adaptateur ou une session remplacée (ObdSupersededSessionException) déclenche ProfiledUdsInventoryAbortedException. L’exception porte le module concerné et la cause d’origine ; elle remonte à l’appelant au lieu d’être convertie en simple identité non vérifiée.
- La session remplacée interrompt également l’inventaire, mais ne provoque pas la déconnexion de l’adaptateur successeur. Les timeouts de prompt isolés restent traités comme réponse ECU incomplète selon la politique de transport existante.
- Aucun module suivant n’est interrogé après une perte de session ou un état adaptateur non restauré.
- Aucun profil OEM, DID ou bouton d’acquisition n’est ajouté. En l’absence actuelle de profil de production, l’interface continue d’afficher l’indisponibilité sans lancer de capture physique.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


### Extension aux transports CAN brut et payload UDS

La même règle d’arrêt s’applique désormais aux entrées génériques ProfiledUdsModuleInventory.scan et scanPayloads : une IOException dans la chaîne de causes interrompt l’inventaire avec ProfiledUdsInventoryAbortedException. Une SocketTimeoutException isolée ou enveloppée reste une réponse incomplète (IDENTITY_UNVERIFIED), conformément à la distinction entre timeout de réponse et perte physique du transport. Les erreurs d’identité ECU non liées à une perte I/O restent locales au module. Aucun transport n’est ouvert pour les modules sans profil compatible.

## Clarification UI et état du socle transactionnel (26 décembre 2026)

- Le panneau `FlexFuelObdParameterStatusPanel` reste informatif : il n'appelle pas `withSelectedProfiledUdsReadSession` ni `scanSelectedProfiledUdsModules`. Le bouton d'identification ECU adjacent exécute le parcours standard Mode 09/GMLAN ; il ne constitue pas un scan UDS profilé.
- Les libellés UI précisent désormais que le parcours UDS est prévisionnel, et non une action actuellement exécutable. Le statut du moteur de transaction précise qu'il s'agit d'un socle logiciel ; `FlexFuelObdParameterTransaction.qualifiedEditorNumbers` est vide, donc aucune définition de paramètre OEM de production n'est qualifiée et aucun paramètre ne peut être appliqué.
- L'API d'inventaire multi-module et le transport profilé restent disponibles côté diagnostic, mais l'absence de profils de production exacts et sourcés interdit leur exposition comme scan opérationnel pour Camaro 2012–2015 LFX.
- Les prochaines données nécessaires restent externes : profils ECM E39/E39A de production avec DID d'identité exacts, encodages et preuve documentaire traçable, puis validation de provenance physique. Aucun DID, profil, service ou comportement simulé n'est ajouté pour contourner ce blocage.
- Aucune lecture ECU, écriture, programmation, test, build, compilation, CI ou opération Firebase n'a été exécutée.
