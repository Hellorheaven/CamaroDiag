# CamaroDiag 2.1.2 — Méthode d'écriture FlexFuel E39 par OBD (état des preuves au 16/12/2026)

## Conclusion précise

**Une voie de programmation limitée à la zone de calibration, par CAN via la prise OBD, est documentée commercialement pour les calculateurs GM E39/E39A (MPC5566).**
Cela répond à la contrainte **« pas de réinjection du firmware entier »**, mais **ne prouve pas** un service GM permettant de modifier chaque paramètre HP Tuners isolément avec une simple commande de type WriteDataByIdentifier.

L'écriture par OBD n'est pas nécessairement le « diagnostic OBD-II réglementaire » : il s'agit d'une procédure de programmation constructeur sur le transport CAN, potentiellement avec session dédiée, contrôle d'accès, chargeur RAM et transfert de modules de calibration. **Ne pas inventer les trames de l'OS 12648907** à partir de standards génériques ou de l'E39A d'une autre année.

## Sources externes vérifiées et leur portée

1. **BitBox, module GM ACDelco Petrol Gen1 CAN (fabricant)** :
   `https://bitsoftware.com/bitbox/catalog/22`
   - E39 (FID 100), MPC5566, mémoire Flash interne 3 Mo : lecture FullFlash et **écriture de la zone calibration via CAN**, avec correction de checksums annoncée.
   - E39A (FID 97), même type de procédure.
   - Ce descriptif n'expose **ni** les trames GM, ni le chargeur, ni la liste des modules réellement effacés, ni le support garanti de l'OS 12648907.
2. **BitBox, module Gen2 CAN (fabricant)** :
   `https://www.bitsoftware.com/bitbox/catalog/44`
   - E39A Gen2 (FID 129) : lecture FullFlash et **écriture de la zone calibration par CAN avec correction de checksums annoncée**. Ne pas traiter Gen1 et Gen2 comme une même procédure de déverrouillage.
3. **MD Flasher, licence GM ACDelco Exx Gen1/2 (revendeur, description produit)** :
   `https://ecutools.eu/odometrs/mdflasher/`
   - E39 et E39A MPC5566 : **lecture FullFlash / écriture zone calibration via OBD/CAN**.
   - Important : **ce module ne calcule pas les checksums**. Ne pas supposer que le calculateur les corrigera lui-même.
4. **Recherche communautaire E39A, publiée en septembre 2026 (témoignage technique non constructeur)** :
   `https://pcmhacking.net/forums/viewtopic.php?p=139983`
   - Décrit une chaîne **programmation GM / utilitaire temporaire en RAM / transferts** et rapporte des familles de services `$34`/`$36` et des modules MODxx, pour **une E39A d'un autre OS**.
   - Cette source corrobore la distinction entre téléchargement de routines et modules de calibration, **pas** des octets prêts à envoyer à la Camaro E39 OS 12648907. Aucun algorithme d'accès ni routine binaire constructeur ne sont repris dans CamaroDiag.
5. **Flashy — état public d'un outil de recherche** :
   `https://github.com/kidturbo/Flashy`
   - Le tableau public de support montre **E38/E67/T87/E92** mais ne donne **aucune implémentation E39**, donc ne pas annoncer un chemin source E39 exploitable dans ce projet.
6. **HP Tuners, documentation utilisateur VCM Editor** :
   `https://docs.hptuners.com/VCM_Editor/Reading%20_a_Vehicle/Writing_to_a_Vehicle/`
   - Différencie la modification d'un champ dans l'éditeur et **Write Calibration** vers l'ECU. L'édition individuelle de la valeur ne prouve pas une transaction GM individuelle.

## Recoupement supplémentaire : EFILive confirme le Cal-Flash **E39 millésime 2012**

**Source du développeur EFILive, 3 juillet 2011** :
`https://forum.efilive.com/archive/index.php/t-16756.html`
La note de version **V8.2.1 Build 160** mentionne explicitement : *Updated E39 cal flash to handle 2012 model year.* Ce n'est pas une extrapolation depuis l'E39A ni une capacité générique GDS2.

**Source du développeur EFILive, 26 septembre 2010** :
`https://forum.efilive.com/archive/index.php/t-14497.html`
L'auteur indique qu'un **E39 Cal-Flash programmait presque 400 Ko**. Ce chiffre est un exemple historique de la famille **E39**, **pas** la taille garantie d'une transaction sur OS 12648907. Cela confirme que l'édition de quelques octets dans l'interface d'un tuner peut entraîner une **programmation d'une zone de calibration entière** par OBD.

**Nouvelle hiérarchie des preuves :**
- Oui, **Cal-Flash E39 2012** existe dans un outil de calibration (EFILive, annonce du développeur datée).
- Oui, les fournisseurs BitBox/MD Flasher documentent l'écriture **calibration-only** sur E39/E39A via OBD/CAN.
- **Non démontré :** existence d'un DID constructeur pour modifier individuellement ECM 201 ou les autres réglages.
- **Non récupéré :** protocole binaire exact, adressage physique, routine RAM, gestion sécurisée des checksums et reprise après erreur pour notre ECU OS 12648907. Les 400 Ko historiques ne sont **pas** une valeur à coder en dur.

## Recoupement avec les BIN Camaro 2012 LFX déjà fournis

Les résultats expérimentaux déclarés **le 13/12/2026** ont comparé une série de BIN édités un paramètre HP Tuners à la fois, à partir de Camaro 2012 LFX, E39, OS **12648907**. Ils ne sont pas à confondre avec les trois autres dumps Camaro d'origine indexés dans Knowledge, ni avec des BIN Impala.

| ID éditeur HPT | Champ candidat | Position de **fichier** BIN | Région de **fichier** |
| --- | --- | --- | --- |
| ECM 330 | Diagnostic capteur | `0x29B3E` (1 octet) | EngineDiag |
| ECM 201 | Activation FlexFuel | `0x48328` (1 octet) | Engine |
| ECM 20220 | Virtual/Physical sensor | `0x48329` (1 octet) | Engine |
| ECM 3145 | Default Frequency | `0x4831E` (2 octets) | Engine |
| ECM 3146 | Composition threshold | `0x4831C` (2 octets) | Engine |
| ECM 3147 | Delay volume | `0x48310` (4 octets) | Engine |
| ECM 3148 | Transition volume | `0x48314` (4 octets) | Engine |

- Les enveloppes d'analyse du **fichier** de référence sont `EngineDiag [0x28000,0x38000)` et `Engine [0x38000,0x80000)`, déjà exploitées dans `E39FlexFuelBinaryEvidence`.
- Cela implique **deux régions candidates impactées** par une conversion utilisant les sept réglages ; ce n'est **pas** la preuve que l'ECU exige précisément deux commandes/module transfers, ni que les bornes fichier sont les adresses Flash.
- Les sept comparaisons HPT/BIN, y compris les résultats `00→01`, 90 Hz→une autre valeur, 2→5 %, 0,20→1 L et 0,65→2 L, sont conservées comme **constats historiques du 13 décembre non réextraits des sources BIN dans cette session**.
- ECM **201** est confirmé par l'utilisateur ; « 301 » était une faute de frappe.
- Les trois dumps **originaux** du corpus `lfx-2012-calibration-vs-flexfuel-matrix-v1.json` ont, eux, leurs 15 octets candidats identiques. Ils ne remplacent pas la série d'essais de BIN modifiés individuellement.

## Découverte déterminante dans le **code déjà existant du pont Windows**

L'analyse directe de la branche `chore/unified-ci` révèle que CamaroDiag dispose déjà de fondations bien plus avancées qu'un simple `UdsClient` :

- `NativeE39ProgrammingSession.cs` : session GMLAN GM (`0x10`, contrôle `0x28`, `0x27`, `0xA5`) avec identité ECU, tension, sécurité et reprise exigées.
- `NativeE39RamLoader.cs` : planificateur du téléchargement en RAM `0x34/0x36` (format GMLAN propre au constructeur, pas la séquence de blocs UDS standard) ; **aucun kernel physique qualifié livré dans le dépôt**.
- `NativeE39ImageInspector.cs` / `NativeE39ImagePreflight.cs` : inventaire **OS + cinq segments de calibration** et contrôles SUM/CVN ; comparaison de l'image initiale/finale et interdiction de modifier le boot.
- `NativeMpc5566FlashMap.cs` : géométrie **MPC5566 proposée** sur 3 MiB ; initialement marquée non qualifiée pour firmware exact (`VerifiedForExactFirmware=false`).
- `NativeE39WriteSequence.cs` / `NativeE39BenchWorkflow.cs` : gestion hors-interface des secteurs modifiés, sauvegardes durables, validation du contenu d'origine, contrôle tension, relecture complète et journal de récupération.
- `NativeE39QualifiedBenchCli.cs` : point d'entrée de **banc local Windows**; non exposé à Android/BridgeServer. Le fait qu'il existe et que `NativeEcuWriteAvailability` annonce son entrée locale disponible **n'est pas une preuve de qualification véhicule**.

**Correctif de sécurité de cette reprise** : `NativeE39BenchWorkflow.Prepare` construisait auparavant `E39PreviewLayout() with { VerifiedForExactFirmware = true }`, sans preuve du plan de secteurs correspondant à l'OS physique. Ce raccourci est désormais refusé :
- Une nouvelle propriété `QualifiedFirmwareLayout` doit être fournie **indépendamment** dans la politique de banc.
- La configuration JSON locale `NativeE39QualifiedBenchProfile` ne fabrique pas cette preuve ; elle passe `null` par défaut, donc le chemin physique refuse le précontrôle **avant tout I/O ECU**.
- Les tests simulés introduisent expressément une carte synthétique ; deux régressions refusent une carte absente et une carte provisoire et contrôlent **zéro échange ECU**. Ces tests sont écrits, **pas exécutés** avant la recette groupée.
- Commit source `705c5ecd571a2a0aa6c8f705b6866bac2dc4dcf5` ; test `51f8ff4286e40a3a88bb83ceb809614a3ba4c277`.

Cette correction sépare un **moteur générique déjà écrit** de la **preuve spécifique de compatibilité OS12648907**, qui n'existe toujours pas. Le prototype ne doit pas être promu automatiquement en fonction FlexFuel Android ou pont Windows/Linux.

## Autre voie diagnostique distincte : GMLAN `0x3B`

La spécification constructeur **GM GMW3110**, édition février 2010, section **8.14**, documente **WriteDataByIdentifier service `0x3B`**, réponse positive `0x7B`, et identifiant **sur un octet** ; un service d'écriture éventuel doit avoir son DID/longueur/conditions consignés dans la **CTS ECU** ou sa spécification annexe.
Source (copie documentaire consultable) : `https://studylib.net/doc/26162849/gmw3110-2010`.

Ceci est différent du `UdsClient.writeDataByIdentifier` existant, service ISO 14229 `0x2E` / DID sur deux octets. **Aucun DID GMLAN FlexFuel** n'est identifié dans nos documents GDS2/DPS pour **E39 OS 12648907**. Le service générique `0x3B` prouve une possibilité **de protocole**, **pas** que les calibrations ECM 201/20220/330/3145–3148 soient modifiables comme des données statiques.

L'option individuelle reste prioritaire si la CTS confirme une commande. À défaut, le **Cal-Flash 2012 E39 documenté chez EFILive et BitBox** reste la voie connue via OBD, mais nécessite la programmation de blocs de calibration et une qualification matérielle indépendante.

Le modèle de recherche Android conserve explicitement `gmlanWriteEvidence` : 0x3B/0x7B, taille DID 1, identifiant FlexFuel `null`, capacité physique `false`. Aucune requête `0x3B` n'est envoyée.

## Choix d'architecture pour CamaroDiag

Deux voies doivent rester distinctes :

**A. Écriture constructeur d'un paramètre individuel.**
- Préférée par l'utilisateur.
- **Non démontrée** pour les sept réglages de l'E39/OS 12648907. Les identifiants HP Tuners ECM 201/20220/330/3145–3148 **ne sont pas des DIDs** et les offsets BIN **ne sont pas des adresses diagnostiques**. La présence de `UdsClient.writeDataByIdentifier` ne rend pas le paramètre accessible.

**B. Programmation ciblée de calibration via CAN/OBD.**
- **Existance documentée** pour des E39/E39A par deux outils tiers indépendants (BitBox/MD Flasher).
- Voie potentielle sans reprogrammer les 3 Mo de firmware, mais il peut être nécessaire de réécrire un ou plusieurs **blocs entiers de calibration**, pas simplement 15 octets. L'outil tiers ne donne pas les trames, secteurs, données checksum ni procédure de récupération applicables à cet OS.
- Nécessite une **définition E39/OS 12648907**, identité/calibrations physiques vérifiées, intégrité de l'original, checksum/CVN et procédure de récupération du calculateur prouvées. Le VCX Nano ne devient pas automatiquement compatible avec ce flux sur Android/Windows/Linux à partir du seul support CAN/J2534.

### Ce qui est implémenté maintenant

- `E39FlexFuelCandidateInventory.writeMethodEvidence` : classe **documentaire**, regroupe les sept candidats selon Engine/EngineDiag, expose le niveau de preuve et les blocages. La propriété `physicalEcuWriteEnabled` reste **false** et `isExecutableObdWritePlan` **false**.
- Panneau Android FlexFuel : fait apparaître la voie **OBD zone calibration** avec les sources produit, les deux régions candidates, l'absence de preuve de DID individuel, l'absence de contrôle d'intégrité et de récupération validés.
- Tests source JUnit correspondants **préparés, non exécutés**, selon la règle de campagne groupée à la release.
- Aucun effacement, aucune requête `0x34/0x36`, aucune entrée en mode de programmation, aucun transfert de calibration, aucun changement Firebase.

### Prochain travail qui constitue réellement le blocage

Obtenir **la définition d'une session de programmation de calibration de l'E39 OS 12648907**, par source constructeur licite ou trace de programmation autorisée correspondant au même ECU/OS, et identifier exactement : contrôleur/profil/protocole, division des modules, taille/encodage, mode de checksum, relecture après écriture et récupération. **Ne pas renvoyer l'utilisateur chercher les sept BIN ou refaire leur analyse initiale**.

Si un mode de programmation **par paramètre individuel** se révèle exister, le qualifier à part et le privilégier ; sinon, expliquer clairement et demander validation du propriétaire du projet avant de remplacer la demande d'origine par une écriture plus large de zone calibration.

### Statut

- Capacité tierce de calibration-only OBD E39 : **documentée**, oui.
- Méthode de transmission **exacte** et exécutable pour la Camaro 2012 OS 12648907 dans CamaroDiag : **non établie**.
- Écriture d'un DID FlexFuel individuel : **non établie**.
- Build/tests, matériel, support VCX Nano et récupération ECU : **non exécutés/non vérifiés**.
