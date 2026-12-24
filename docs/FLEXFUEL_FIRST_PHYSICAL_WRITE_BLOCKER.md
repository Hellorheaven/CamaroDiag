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
