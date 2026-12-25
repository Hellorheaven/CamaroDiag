# CamaroDiag — premier essai d’écriture FlexFuel physique (2012 LFX / E39-E39A)

Status: **BLOCKED — aucune cible OEM/OS sûre et vérifiée n’est actuellement enregistrée.**

Ce document décrit le blocage exact du premier essai d’écriture sur le calculateur réel. Il ne constitue pas une autorisation d’écriture.

## Comportement actuel

- La lecture diagnostique FlexFuel reste disponible selon les campagnes de lecture et les capacités réellement détectées.
- Le moteur `FlexFuelObdParameterTransaction` sait exécuter une transaction ciblée uniquement si une définition exacte et une qualification complète sont fournies.
- Aucune définition de production E39/E39A n'est installée pour le Camaro 2012 LFX / OSID de référence 12648907.
- Les observations candidates `0x20A3` et `0x4D04` sont des pistes de lecture uniquement. Leur sémantique FlexFuel et leur aptitude à l'écriture ne sont pas établies.
- Les services GMLAN `0x3B` et UDS `0x2E` sont des familles de transport, pas l'identification d'un paramètre OEM.
- Le banc logiciel `FlexFuelWriteSandbox` est une répétition en mémoire. Il n'est ni l'émulateur externe chargé du firmware, ni le calculateur réel, et ses résultats ne sont pas des preuves physiques.

## Pourquoi aucune écriture physique n'est activée

Une écriture réelle, même limitée à un octet ou à une valeur qui semble anodine, peut déclencher une action, changer un état persistant, modifier une stratégie moteur ou rendre le calculateur indisponible. Il n'existe pas de garantie honnête de « zéro risque » pour une écriture ECU.

Le premier essai physique ne peut donc pas être choisi à partir d'un DID candidat, d'un offset BIN, d'un numéro VCM Editor, d'un nom de calibration ou d'une hypothèse de valeur identique.

## Éléments précis manquants

1. Identification physique complète du contrôleur exact : E39 ou E39A, référence matérielle (Hardware Part Number), OSID, Calibration ID, CVN et VIN relevés et corroborés sur la même session physique. Le plan de qualification refuse désormais toute identité à laquelle manque l'un de ces champs ; une famille candidate ou un OS ID isolé ne suffisent pas.
2. Source OEM/OS traçable établissant le paramètre unique, sa largeur, son codage, ses valeurs admises et sa sémantique.
3. Méthode d'écriture exacte pour ce paramètre : service, DID/identifiant, session diagnostic, conditions de sécurité et prérequis.
4. Preuve que la modification ne commande aucun actionneur et ne crée aucun effet persistant non voulu.
5. Méthode de sauvegarde et de restauration de la valeur initiale, validée sur ce même OS.
6. Relecture indépendante après écriture et après restauration.
7. Procédure de récupération testée si la réponse est perdue ou si la valeur relue diffère.

## Mise en œuvre requise après qualification

- Ajouter une définition immuable, limitée à l'empreinte physique complète (famille, Hardware Part Number, OSID, Calibration ID, CVN, VIN) et au paramètre qualifiés.
- Maintenir une parité stricte entre le plan documentaire et le moteur transactionnel : le premier ne peut pas déclarer une identité complète si le second refuserait son empreinte matérielle ou de calibration.
- Lier lecture, sauvegarde, écriture et relecture à la même connexion physique, au même véhicule et au même calculateur.
- Exiger consentement explicite juste avant la transmission.
- Une seule écriture, aucun retry automatique et aucune restauration automatique en cas de résultat incertain.
- Présenter l'essai, son consentement, son résultat brut et son export dans la page **Tests fonctionnels** lorsque le véhicule et l'adaptateur sont connectés.
- Ne pas faire passer ce contrôle dans « Tout exécuter ».

## Décision actuelle

Ne pas sélectionner arbitrairement un paramètre et ne pas envoyer de trame d'écriture. Le premier essai physique reste désactivé jusqu'à obtention des preuves ci-dessus. Ce blocage est technique et documenté ; il ne doit pas être contourné par une valeur « supposée sans risque ».


## Contrôle de cohérence du plan de qualification — 24/12/2026

Le plan documentaire exige maintenant explicitement la référence matérielle, le Calibration ID et le CVN, en plus de la famille E39/E39A, de l'OSID huit chiffres et du VIN corroboré. Ces trois champs doivent être non vides et provenir de la même identité physique ; leur absence maintient le statut `MISSING_ECU_IDENTITY`.

Cette exigence aligne le prérequis documentaire avec l'empreinte que le moteur transactionnel compare avant l'écriture. Les tests couvrent chacun des champs manquants ou blancs. Cela ne qualifie toujours aucun OS OEM, aucun DID FlexFuel et aucune méthode d'écriture : le statut `READY_FOR_QUALIFIED_REVIEW` reste une invitation à revue, jamais une autorisation d'écriture.

Validation d'exécution Gradle/CI non réalisée dans cette session ; les tests ont été ajoutés pour le prochain passage groupé.


## Parité stricte de l'identité entre plan et transaction — 24/12/2026

Le contrôle a été étendu au format exact des identifiants, et pas seulement à leur présence :

- Famille ECU : uniquement `E39` ou `E39A`, sans normalisation de casse ou d'espaces dans le plan, comme dans la définition de transaction.
- OS ID : huit chiffres exacts, sans espaces périphériques et différent de `00000000`.
- Hardware Part Number, Calibration ID et CVN : non vides et sans espaces périphériques.
- VIN physique : format VIN de 17 caractères validé dans la définition de transaction ; le plan documentaire exige toujours la corroboration VIN.

La revue a trouvé que le plan retirait les espaces et convertissait la famille ECU en majuscules, alors que le moteur transactionnel refusait ces mêmes chaînes. Le plan pouvait donc annoncer une identité recevable que le moteur d'écriture refuserait. Cette normalisation divergente est supprimée ; les tests vérifient explicitement la parité et les formats invalides.

Aucun DID, service OEM, paramètre FlexFuel ou profil E39/E39A réel n'est ajouté par ce durcissement. Le premier write physique reste bloqué tant que les preuves OEM, sauvegarde/restauration, relecture indépendante et récupération ne sont pas réunies. Validation Gradle/CI non exécutée ici.

## Affichage des champs d'identité réellement manquants — 24/12/2026

Le statut de qualification ne se contente plus d'un unique avertissement « identité ECU manquante ». Le plan expose maintenant la liste structurée des six champs requis : famille ECU, OS ID, corroboration VIN, Hardware Part Number, Calibration ID et CVN. Le panneau FlexFuel affiche chaque champ absent séparément, avec libellés anglais/français.

État observé dans le parcours UI actuel : la famille candidate et l'OS ID peuvent provenir des captures physiques déjà corroborées ; le panneau ne raccorde pas encore une capture UDS complète portant simultanément Hardware Part Number, Calibration ID et CVN à cette même session/réponse ECU. Ces champs restent donc manquants au lieu d'être reconstitués à partir de valeurs provenant d'autres écrans ou captures. La lecture Mode 09 ou une identité UDS générique ne doit pas être fusionnée avec l'OS ID GMLAN sans preuve d'un même endpoint et d'une même acquisition.

Le prochain raccordement nécessite une capture immuable issue d'une seule session physique qui conserve le VIN, le répondant CAN, la famille, l'OS ID, le Hardware Part Number, le Calibration ID et le CVN. À défaut, le statut `MISSING_ECU_IDENTITY` reste actif. Aucun profil OEM, DID FlexFuel ou write physique n'est activé par cet affichage.

- Ajustement UI complémentaire : lorsque les six champs sont détaillés, le message générique `MISSING_ECU_IDENTITY` est masqué pour éviter une répétition ; il reste visible si le blocage concerne l'année ou le moteur plutôt qu'un champ de fingerprint.

## Capture UDS profilée et preuve d'identité sur une seule session — 24/12/2026

Le parcours diagnostic profilé expose désormais un objet `ProfiledUdsIdentityCapture` immuable, construit uniquement après lecture des six DID d'identité et validation de chaque valeur contre le même profil. Il conserve l'identifiant de profil, le module, la génération, les années, le RPO, les CAN ID requête/réponse, le VIN validé, la référence documentaire et les six valeurs réellement lues. L'inventaire de modules restitue cet objet avec son résultat read-only.

Le plan FlexFuel dispose d'un adaptateur strict `evidenceFromProfiledUdsCapture` : il ne retient que l'ECM Gen5 2012 LFX, avec famille E39/E39A, OS ID huit chiffres, HW Part Number, Calibration ID, CVN et VIN tous présents et concordants. Il refuse explicitement les sessions déclarées simulées, un autre module, une autre année/motorisation, un VIN divergent ou un fingerprint incomplet. Le service reste `UNKNOWN` : l'identité seule ne déverrouille aucune écriture.

Limite de raccordement : le panneau FlexFuel actuel n'est pas encore alimenté par un résultat `ProfiledUdsModuleInventory` ; il conserve donc les trois champs absents et le statut bloqué. Le booléen `physicalSessionConfirmed` est une assertion du futur appelant, pas une preuve matérielle intrinsèque du transport. Aucun caller ne doit le positionner à vrai avant d'avoir établi l'origine physique hors simulation. L'objet de capture lui-même documente explicitement qu'il ne certifie pas la nature physique du transport.

## Audit du raccordement applicatif UDS profilé — 24/12/2026

La revue du code d'exécution Android confirme que la capture profilée ajoutée au module diagnostic n'est pas encore un parcours utilisable depuis l'application :

- Les définitions `DocumentedUdsReadProfile` trouvées dans le dépôt sont actuellement des fixtures de tests ; aucune collection de profils OEM de production ECM E39/E39A 2012 LFX n'est enregistrée.
- `BluetoothObdManager` expose des profils de transport UDS disponibles et des sessions de lecture génériques, mais ces profils décrivent la capacité de transport CAN, pas les DIDs d'identité OEM d'un ECM précis.
- Le chemin Android `CalibrationViewModel.readUdsDid` lit un DID explicitement saisi via `withSelectedUdsReadSession` ; il ne constitue pas un `RawCanFrameTransport` de confiance injecté dans `ProfiledUdsModuleInventory` et ne possède pas de définition de six DIDs d'identité validée pour le calculateur cible.
- La lecture GMLAN existante est une voie séparée. Fusionner ses VIN/OSID avec des valeurs UDS génériques sans liaison démontrée du même endpoint et de la même session créerait une fausse preuve de fingerprint.

**Conséquence :** ne pas brancher `physicalSessionConfirmed = true` sur le seul fait que `isSimulationActive` est faux, ni convertir une saisie manuelle de DID en profil OEM. L'interface continue d'afficher les champs non établis comme absents.

**Travail nécessaire pour fermer ce blocage :** (1) obtenir et documenter les six définitions DID exactes pour un profil ECM OEM ciblé ; (2) fournir un adaptateur de transport qui conserve l'exclusivité de session, l'endpoint réellement interrogé et l'origine physique/non replay ; (3) faire produire le résultat depuis le ViewModel avec invalidation sur changement de VIN, adaptateur, compte et session ; (4) raccorder la capture à l'UI et à l'export ; (5) tester les chemins ELM/STN/J2534 séparément et les échecs/annulations. Aucune de ces étapes ne doit être simulée par des valeurs déduites.

## Vérification du point d'intégration Android — 25/12/2026

La lecture statique du chemin Android confirme une seconde contrainte concrète pour raccorder la capture profilée :

- `BluetoothObdManager.withSelectedUdsReadSession` (communication/.../BluetoothObdManager.kt) réserve correctement la session et remet un `UdsClient` au callback. Il sélectionne les transports J2534, STN et ELM, contrôle l'époque de connexion et interdit la simulation.
- `ProfiledUdsModuleInventory.scan` et `ProfiledUdsReadSession.open` (diagnostic/.../ProfiledUdsModuleInventory.kt et ReadOnlyUdsDiagnostics.kt) attendent actuellement un `RawCanFrameTransport` afin de construire leur propre client ISO-TP. Ce contrat n'est pas celui fourni par la session Android déjà réservée.
- Un adaptateur naïf ne doit pas ouvrir une seconde session, contourner le verrou, créer une seconde pile ISO-TP ou perdre les métadonnées de l'endpoint sélectionné. Une éventuelle intégration doit réutiliser le `UdsClient` déjà détenu par la réservation et conserver l'epoch, le VIN, les CAN ID, le protocole et la provenance du transport jusqu'au résultat.
- Même après résolution de ce raccordement, aucun profil OEM E39/E39A 2012 LFX n'est disponible : les six DID d'identité exacts et leur référence documentaire restent absents. Le code ne doit donc pas exposer une capture profilée en production ni fabriquer un profil depuis les DID saisis manuellement.

**État :** blocage d'intégration documenté, sans nouvelle fonction exposée. La prochaine implémentation admissible est un chemin de session profilée qui réutilise le client déjà réservé, mais son activation dans l'interface reste conditionnée à l'obtention d'un profil OEM exact et traçable. Aucun test, build, compilation, CI ou échange ECU effectué.



## Réévaluation du raccordement Android UDS profilé — 25/12/2026

La lecture de la branche actuelle montre que le blocage de transport décrit ci-dessus a depuis été résolu dans le code ; le statut historique du 25/12 doit être nuancé :

- `BluetoothObdManager.withSelectedProfiledUdsReadSession()` réutilise `withSelectedUdsReadSession()` et remet le `UdsClient` déjà réservé à `ProfiledUdsReadSession.open(client = ...)`. Le couple CAN physique et le format d'identifiants sont vérifiés contre le profil avant la capture. Aucun second adaptateur, second verrou ni pile ISO-TP n'est créé.
- `BluetoothObdManager.scanSelectedProfiledUdsModules()` raccorde l'inventaire au même chemin par `ProfiledUdsModuleInventory.scanSessions()`, avec une session bornée par module.
- Le blocage « RawCanFrameTransport incompatible avec le UdsClient réservé » est donc **résolu dans la couche communication**. La couche UI/présentation n'est pas encore raccordée à un résultat de scan produit par le ViewModel.
- Le blocage restant est externe et déterminant : aucun profil OEM de production E39/E39A 2012 LFX, avec les six DID d'identité exacts et leurs références documentaires traçables, n'est enregistré. Les définitions de test et les profils de transport disponibles ne constituent pas ces profils OEM.
- En conséquence, ne pas appeler le scan avec des DID inventés, ne pas transformer un DID saisi manuellement en définition OEM et ne pas définir `physicalSessionConfirmed = true` sur la seule absence de simulation. Le panneau conserve Hardware Part Number, CALID et CVN comme absents tant qu'une capture unique, physique et attribuée au même endpoint ne les fournit pas.
- Prochaine étape admissible : obtenir les définitions OEM vérifiables ; ensuite, raccorder une collection de profils de production au ViewModel, invalider le résultat sur changement de compte/VIN/connexion/profil, puis publier le même objet de capture immuable dans l'UI et l'export.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.
