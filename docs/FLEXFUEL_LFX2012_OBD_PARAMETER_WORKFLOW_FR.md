# CamaroDiag 2.1.2 — FlexFuel LFX 2012 : réglages ciblés par la prise OBD

## Décision de conception du propriétaire — 16 décembre 2026

**Fonction recherchée :** lire l'état réel du FlexFuel d'une Camaro 2012 LFX E39/E39A, modifier uniquement les paramètres nécessaires (activation, mode/type de capteur d'éthanol et dépendances explicitement vérifiées), puis relire et comparer les valeurs par la **prise OBD**.

**Fonction non recherchée :** modifier un BIN, effacer la mémoire flash entière, fabriquer un firmware modifié et le réinjecter. La préparation hors ligne de différences de BIN est conservée uniquement comme outil d'investigation et de corroboration documentaire. Elle ne constitue pas le parcours utilisateur d'activation.

### Attention à la terminologie

- **Prise OBD** = connecteur et chemin physique. La communication peut employer un service constructeur GM, une session UDS ou un mécanisme de programmation propre à l'ECU.
- **OBD-II SAE J1979 Mode 01** = télémétrie, incluant la teneur en éthanol déclarée au PID 0x52 lorsque l'ECU l'annonce. **Ce PID ne permet pas de modifier l'activation FlexFuel.**
- **GDS2** = outil diagnostique constructeur et source documentaire d'identification des fonctions et routines ; une fonction affichée n'est pas nécessairement un DID d'écriture.
- **HP Tuners** = modèle d'expérience « lecture/édition ciblée depuis la prise OBD » demandé ; ne pas présumer que son implementation écrit des octets isolés en NVM plutôt que des segments de calibration. Le transport, les unités de programmation et le mécanisme de checksum doivent être établis pour cette famille ECU.
- `UdsClient.writeDataByIdentifier` existe dans le projet et exige un profil d'identité/sessions vérifié ; **ne pas assigner automatiquement les sept offsets de BIN à des DID 0x2E**.

## Dossier d'identification requis avant l'activation

Pour chaque version matérielle et logicielle E39 ou E39A réellement observée :
1. Capturer par OBD, en lecture seule : VIN, famille ECU, OSID, CAL ID, CVN, référence matérielle et adressage/répondant. Vérifier la concordance avec le véhicule sélectionné.
2. Associer individuellement chaque paramètre cible à son identifiant **sur le protocole réellement vérifié** (DID/service, objet de configuration, secteur partiel ou routine OEM), format, longueur, endianness, unités, valeurs permises, préconditions de session et réponses négatives. Une simple étiquette GDS2 ou un champ HPT B0178/B0184/B0185/B0186 n'est pas un service OBD qualifié.
3. Déterminer si la modification demande une écriture isolée de paramètre, l'effacement/écriture d'un secteur de calibration, une validation de checksum, ou une autre opération. **Ne pas promettre « quelques octets » tant que le firmware et le pilote ECU ne le prouvent pas.** Refuser l'activation si seule une réinjection complète est connue.
4. Capturer une **sauvegarde réellement relisible des valeurs concernées**, leurs identifiants, provenance, SHA et contraintes de rétablissement ; ne jamais présenter une simple identification ECU comme sauvegarde flash.
5. Qualification sur matériel contrôlé : lecture valeur initiale, consentement explicite avant écriture, écriture ciblée suivant la méthode OEM corroborée, réponse positive, relecture fraîche du même paramètre et comparaison exacte. Une absence de réponse ou une divergence n'autorise ni répétition aveugle ni rollback automatique.
6. Afficher séparément l'état d'activation lu, la présence du capteur physique, la teneur en éthanol déclarée, la compatibilité des calibrations et la réussite réelle de l'opération ; aucune de ces informations ne prouve automatiquement les autres.

## État des preuves

| Source | Connu | Non encore établi |
|---|---|---|
| BIN 2012 E39 OS 12648907 | 7 fenêtres structurales, 15 octets candidats | Sémantique de chaque octet, adresse ECU, DID/routine OEM correspondants |
| Références GM Global VAT/GDS2 | Labels Fuel Composition Sensor/Learn/Reset/Alcohol Content | Correspondance service/paramètre et qualification sur E39/E39A 2012 |
| HP Tuners | Noms de paramètres B0178/B0184/B0185/B0186 observés dans la recherche | Protocole d'écriture, granularité réelle, checksum/relecture |
| CamaroDiag | Lectures SAE J1979, client UDS paramétrable, identification physique et garde d'écriture | Profil FlexFuel E39/E39A vérifié, pilote d'écriture ciblée testé et procédure de récupération |

## Conséquences de développement 2.1.2

- **Parcours principal :** « Lire l'état FlexFuel ECU » → « Identifier le réglage constructeur » → « Lire la valeur courante » → « Proposer une modification ciblée » → « Sauvegarder l'état courant » → « Écrire avec consentement » → « Relire et comparer ». Les étapes non qualifiées restent affichées comme indisponibles, jamais simulées comme réussies.
- **GDS2 / DPS / OpenDash :** employer les formats, arborescences et catalogues comme sources pour découvrir le mécanisme, sans exécuter des routines DPS non documentées ni copier du code soumis à une licence incompatible.
- **Android + ponts Windows/Linux :** le même contrat de service ECU et les mêmes contrôles de réponse et de session ; les ponts Windows/Linux restent ceux de CamaroDiag. Ne pas considérer le pilote VCX Nano Android prévu en 2.1.3 comme déjà disponible.
- **Corpus :** conserver les identifiants vérifiés, versions et niveaux de preuve, sans VIN ni données propriétaires brutes et sans déclarer un DID sur la seule foi d'un libellé.
- **Interdiction de substitution :** si la méthode ciblée n'est pas démontrée, **ne pas remplacer silencieusement ce parcours par une reconstruction/réinjection du firmware entier**.

Cette note constitue un contrat produit et une grille de qualification, **pas** une validation ECU, une découverte de DID ni une autorisation d'écriture.

## Capture OSID GMLAN et export d'identité

L'audit GMLAN conserve séparément la capture OSID courante et la référence historique explicitement épinglée. L'export d'identité ECU (`CamaroDiag-ecu-identity-v1`) peut être généré à partir d'une identité Mode 09/GMLAN courante ou, si elle n'est plus disponible après une reconnexion, de la référence OSID épinglée correspondant toujours au VIN sélectionné.

Le bloc JSON `gmlanOperatingSystemEvidence` distingue `baseline` (`PINNED_HISTORICAL_BASELINE`) et `current` (`CURRENT_CAPTURE`). Chaque capture conserve son propre VIN, OSID, DID, répondant, horodatage, génération de connexion et d'acquisition, transport, epoch de transport, adaptateur, protocole, CAN IDs et mode CAN 11/29 bits. Les captures ne sont jamais fusionnées. Le statut de comparaison est `MATCHED_IDENTIFIERS`, `DIFFERENT_IDENTIFIERS`, `INCOMPARABLE`, `BASELINE_ONLY`, `CURRENT_ONLY` ou `NO_CAPTURE`.

Cette comparaison porte uniquement sur l'OSID observé. Elle ne démontre ni le contenu de calibration, ni la compatibilité firmware, ni l'activation FlexFuel, ni une capacité de programmation. Une modification de la référence pendant la génération de l'export invalide sa publication ; l'export ne peut donc pas publier une baseline devenue obsolète.

### Provenance d'une tentative VAT sans rapport

Lorsqu'une tentative VAT échoue avant la publication du moindre rapport, son CSV peut conserver un instantané local de la route physique sélectionnée au début de l'action : transport, classe d'adaptateur, identifiant matériel s'il est fourni, epoch, protocole et adressage configuré. Cette ligne est marquée `ATTEMPT_START_SNAPSHOT` et `session_admission=NOT_CONFIRMED`. Elle ne prouve pas qu'une session UDS a été admise ou qu'une requête a été transmise. Si une capture OSID GMLAN partielle antérieure existe, le CSV ne l'inclut que si son VIN, sa génération de connexion et l'intégralité de sa route (epoch, adaptateur, protocole et CAN IDs) correspondent encore à l'instantané du début de tentative. Cette ligne d'identité conserve alors son propre horodatage et sa propre génération d'acquisition, distincts de ceux de la tentative VAT ; elle reste une capture OSID partielle, pas une réponse VAT ni une empreinte ECU complète. Si une observation GMLAN existe sans correspondance de route complète — y compris si son VIN diffère du véhicule sélectionné — le CSV la marque `PARTIAL_IDENTITY_NOT_BOUND_TO_ATTEMPT_ROUTE` et n'exporte pas ses champs d'identité comme preuve attribuée ; `NOT_OBSERVED` est réservé à l'absence réelle de toute observation GMLAN. Les métadonnées de session du rapport VAT restent `NOT_CAPTURED_NO_REPORT` en l'absence de rapport.


Pour un rapport VAT publié, l'export ne rattache le rapport à la tentative courante que si la génération de connexion **et** la génération d'acquisition du rapport correspondent toutes deux à celles de la tentative conservée dans l'état. Les deux valeurs sont exportées séparément. Après une déconnexion, un rapport conservé peut donc rester attribué à sa tentative d'origine tout en étant marqué `HISTORICAL` ; une génération absente ou différente ne peut jamais le promouvoir en `LATEST_ATTEMPT`.

### Invalidation lors d'un changement de contexte d'accès

Toute modification du niveau de licence ou du profil de simulation invalide les identités Mode 09/GMLAN et les rapports VAT courants, y compris lors d'un passage entre deux niveaux qui autorisent tous deux les lectures Premium. Les lectures en cours sont annulées puis laissées terminer leur nettoyage de transport avant toute synchronisation d'état. Un changement de compte, de véhicule ou de VIN efface également le contexte de preuve associé. Une simple déconnexion conserve au contraire le rapport VAT déjà acquis comme historique, sans conserver l'identité ECU comme identité courante.

### Couverture d'interface par millésime LFX

Le panneau d'identité FlexFuel est présenté pour les Camaro LFX 2012 à 2015. La carte de relevé carburant et les sept correspondances de calibration HP Tuners/BIN restent limitées au périmètre de référence 2012 LFX / OSID 12648907. La lecture VAT `0x20A3` / `0x4D04` reste également limitée à ce profil ; pour 2013–2015, l'interface expose uniquement le parcours d'identité disponible et n'affiche pas ces données 2012 comme des paramètres de l'année sélectionnée. L'accès GMLAN reste disponible sur Bluetooth et J2534, sans doublon avec la commande déjà présente dans la carte carburant 2012.

Une capture OSID épinglée comme référence doit encore correspondre à l'identité GMLAN courante, à la génération de connexion et à la route physique capturée (transport, adaptateur, epoch, protocole et CAN IDs). Une capture conservée mais issue d'une autre route ou d'une ancienne génération ne peut pas être promue en nouvelle référence ; elle reste une observation historique.

Lors de l'export JSON d'identité, une capture OSID n'est étiquetée `CURRENT_CAPTURE` que si sa génération de connexion et son snapshot de route correspondent encore au transport actif. Si la capture reste conservée mais que sa route n'est plus courante, elle est exportée séparément sous `historicalCapture` et son statut est `HISTORICAL_CAPTURE` ; elle n'est jamais promue en preuve courante. Une même capture épinglée et courante n'est pas comparée à elle-même.
