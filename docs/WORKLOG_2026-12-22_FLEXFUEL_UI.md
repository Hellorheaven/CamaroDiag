# CamaroDiag 2.1.2 — 22 décembre 2026 — interface FlexFuel FR/EN

## Chantier en cours

Poursuite du chantier fonctionnel FlexFuel #52 sur la branche existante `chore/unified-ci` / PR #139. Cette évolution concerne la cohérence de l'interface et de ses preuves ; elle ne constitue ni une clôture du chantier FlexFuel ni une qualification de programmation ECU.

## Résultat développé

- Le panneau d'audit d'identité FlexFuel LFX 2012 utilise désormais des ressources Android pour ses messages FR/EN : route GMLAN, disponibilité des lectures, relevés VAT 20A3/4D04, identité avant/après, DID C0, lecture mémoire, familles E39/E39A, rapprochement CAL ID/CVN/OS et provenance documentaire.
- Les libellés, avertissements et résultats dynamiques de ce panneau ne dépendent plus d'une sélection manuelle de langue ni de chaînes FR/EN codées en dur. La locale Android choisit la ressource.
- Le panneau de recommandation du capteur éthanol utilise également des ressources FR/EN pour les références, le périmètre fournisseur, les limites de compatibilité, les liens et l'avertissement de sécurité avant achat.
- La ligne du panneau de contexte moteur utilise une ressource formatée FR/EN au lieu d'une concaténation codée en dur.
- Les tests de non-régression contrôlent dynamiquement la présence des ressources de chaque panneau dans les deux langues et la parité des paramètres de format. Ils vérifient aussi l'absence de prose IHM codée en dur dans les trois panneaux et l'absence de clés XML dupliquées.

## Fichiers concernés

- `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`
- `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelSensorRecommendationPanel.kt`
- `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelOperatingContextPanel.kt`
- `app/src/main/res/values/flexfuel_identity_audit_strings.xml`
- `app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml`
- `app/src/main/res/values/flexfuel_sensor_strings.xml`
- `app/src/main/res/values-fr/flexfuel_sensor_strings.xml`
- `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`

## Contrôles effectués

- Relecture statique des trois panneaux et des quatre fichiers de ressources.
- Vérification automatisée par lecture des sources GitHub : 100 clés référencées par les trois panneaux, aucune clé manquante en anglais ou en français, aucun écart de paramètres de format entre les deux locales.
- Le panneau identité conserve seulement les termes techniques `LFX`, `CALID` et `CVN` comme littéraux ; les textes utilisateur sont externalisés.
- Les tests de parité sont ajoutés mais **pas exécutés**. Aucun Gradle, compilation Android, CI, campagne release ou essai physique n'a été lancé.

## Limites fonctionnelles inchangées

- Les observations GMLAN 20A3 / 4D04 et les lectures mémoire restent des preuves de lecture, pas une sémantique complète de paramètre ni une preuve d'activation.
- L'état FlexFuel actif/inactif reste indéterminé tant qu'une preuve qualifiée n'existe pas.
- Aucun profil de programmation E39/E39A OS 12648907 n'est ajouté ; aucune écriture, activation, désactivation, flash ou restauration physique n'est autorisée par ce travail.
- La comparaison binaire reste une analyse hors véhicule ; aucune valeur de fichier n'est transformée en DID ou adresse runtime.

## Git et suite

- HEAD du code de l'interface : `bfb8650ae1a788f1ba9a91e7f338bcc7cb458fd9` ; contrôles de non-régression complémentaires ajoutés ensuite sur la même branche.
- PR #139 : ouverte, brouillon, non fusionnée.
- Branches simultanées : `main` et `chore/unified-ci` uniquement.
- Aucun tag, merge, release, changement Firebase ou modification du dépôt Knowledge.
- Suite du chantier : poursuivre les critères fonctionnels FlexFuel 2.1.2 à partir des preuves et contrats déjà présents ; ne pas déclarer l'activation réelle terminée sans définition OEM et qualification matérielle exactes.


## 2026-12-22 — interruption during an ECU parameter write

Continuation of the existing FlexFuel transaction work (no new numbered micro-lot).

- In `FlexFuelObdParameterTransaction`, cancellation after crossing the physical write boundary is no longer propagated as an ordinary cancellation with no transaction context. It now throws `WriteInterruptedException`, still a `CancellationException`, carrying `Outcome.WRITE_OUTCOME_UNKNOWN` and the durable facts known at interruption: write attempted, original backup persisted, and whether a positive write acknowledgement had already arrived.
- The exception explicitly warns callers not to retry automatically. This matters when a transport cancellation occurs after ECU receipt, and when cancellation interrupts the subsequent readback. The transaction still performs no automatic rollback or retry.
- Added regression coverage for both interruption windows: after the synthetic ECU has applied the write but before the transport returns its acknowledgement, and during the final readback after a positive acknowledgement. Both cases assert one write only and preserve the unknown outcome; the second retains the acknowledgement fact.
- Commits: `58702321d677658a7276452f10d245edcd6c00d4` (transaction outcome), `bf1d0b2bc557a5d4e8eb8b5a999dce2f12e7b125` (retain acknowledgement state), `32733ebb82cc711b50c56e207a30774419990630` (regression cases).
- Review status: source changes inspected after commit. Automated tests, Android build, grouped in-app Functional Tests campaign, adapter/vehicle tests, and physical ECU validation were NOT run.
- This is transaction-safety hardening only. It does not create an OEM FlexFuel parameter definition, does not qualify E39/E39A write identifiers, and does not authorize or perform a vehicle write. The synthetic fixtures remain test-only.
- Functional validation remains grouped in the application's **Tests fonctionnels** page, to be run with the vehicle/adapter connected as agreed. No merge or release; PR #139 remains draft.


## 2026-12-22 — revue du premier essai physique contrôlé depuis Tests fonctionnels

- Règle de validation confirmée : les essais fonctionnels véhicule restent regroupés dans la page **Tests fonctionnels** de l'application, une fois l'adaptateur et le véhicule connectés. Aucun lancement de tests unitaires/build à chaque commit ni recette physique simulée.
- Revue du parcours SAE J1979 Mode 08 EVAP existant (ElmJ1979EvapTest) : il cible explicitement l'ECM principal sur CAN (requête/réponse 7E0/7E8 pour protocoles 6/8, ou adresses physiques 29 bits pour 7/9), vérifie le VIN physique, l'annonce du TID 01, puis exige vitesse nulle et régime nul avant la commande. Il conserve les échanges bruts, n'effectue aucun retry et classe une perte de réponse après transmission comme incertaine.
- Ce parcours est le candidat logiciel le plus circonscrit déjà présent pour un premier essai de commande physique. Il s'agit d'une commande temporaire de test d'actionneur EVAP SAE J1979 Mode 08, **pas** d'une écriture de calibration ou d'une modification persistante de paramètre. Un ACK ne prouve pas l'achèvement du moniteur EVAP et la commande ne peut pas être qualifiée de « sans aucun risque » : compatibilité réelle du véhicule, procédure constructeur, état du système et validation physique restent requis.
- L'effacement Mode 04 n'est pas retenu comme premier essai : il modifie l'état des défauts et des moniteurs et n'apporte pas de bénéfice de sécurité.
- Le test ciblé FlexFuel reste bloqué à juste titre : aucun paramètre OEM exact, route d'écriture E39/E39A OS 12648907, procédure de restauration et preuve de readback n'ont été qualifiés. Aucun identifiant HP Tuners n'est utilisé comme DID.
- **Aucune commande physique n'a été envoyée.** La campagne groupée de la page Tests fonctionnels n'a pas été lancée ; aucun test/build local n'a été exécuté dans cette revue.
- Aucun changement de code, commit, fusion ou release dans cette revue. PR #139 reste brouillon/non fusionnée. Cette entrée documente les capacités déjà présentes et ne les présente pas comme une nouvelle implémentation.


## 2026-12-22 — séparation explicite entre campagne Run All et premier essai d'écriture FlexFuel

- La ligne FlexFuel de `releaseReadChecks()` est désormais libellée comme une **qualification de sécurité uniquement**, et non comme une écriture/relecture à exécuter par la campagne générale.
- Le détail affiché en anglais et en français précise explicitement que **Run All n'envoie jamais d'écriture ECU**. Le premier essai physique reste bloqué jusqu'à qualification du paramètre OEM/OS exact, de l'absence d'actionnement/effet persistant indésirable, de la restauration, de la relecture indépendante et de la récupération.
- Ajout de régressions statiques vérifiant le libellé « qualification uniquement », l'interdiction d'écriture dans la ligne de campagne et l'absence de tout appel à `FlexFuelObdParameterTransaction`, `writeDataByIdentifier`, `writeGmlanDataByIdentifier`, `restore()` ou `execute()` dans le corps de `runFunctionalTests()`, et l'absence de la clé `release:flex-targeted-parameter` dans cette campagne. Tests ajoutés, non exécutés.
- Aucun ordre ECU, test physique, build ou test automatisé exécuté. Les essais physiques restent lancés uniquement depuis la page **Tests fonctionnels**, véhicule et adaptateur connectés.

## 2026-12-22 — clarification de la commande temporaire EVAP Mode 08

- Mise à jour des libellés anglais et français de la page **Tests fonctionnels** : le parcours EVAP est maintenant décrit comme une commande temporaire unique SAE J1979 Mode 08 adressée à l'ECM principal physique, et non comme une écriture de calibration ou un changement persistant.
- L'avertissement de consentement précise désormais qu'un composant EVAP peut être actionné, que la commande ne réalise/ne valide pas le test de fuite, que la procédure constructeur doit être vérifiée pour le véhicule exact et que la perte de réponse laisse un résultat incertain sans nouvelle tentative automatique.
- Aucun protocole, identifiant, précondition technique ou comportement de transmission n'a été modifié. Aucun ordre physique n'a été envoyé.
- Contrôle effectué : les deux chaînes ciblées ont été remplacées dans les ressources EN/FR. Compilation, tests automatisés et campagne physique non exécutés ; validation fonctionnelle à faire dans la page **Tests fonctionnels** avec l'adaptateur et le véhicule.


## 2026-12-22 — sémantique EVAP conservée dans le rapport exporté

- Le rapport JSON de la campagne EVAP Mode 08 expose maintenant explicitement `commandSemantics=TEMPORARY_MODE08_ACTUATION_REQUEST`, `calibrationWritePerformed=false` et `persistentSettingChangePerformed=false`.
- L'avertissement exporté précise qu'un composant EVAP peut être actionné, qu'un ACK ne prouve ni la fin du test de fuite ni la fin du moniteur, et qu'aucune nouvelle tentative automatique ne doit être faite après un résultat incertain.
- Il s'agit d'une clarification additive du rapport ; la commande, ses conditions d'exécution et le protocole n'ont pas été changés. Aucun ordre physique envoyé.
- Vérification statique de la zone modifiée effectuée par relecture du code source. Compilation et tests non exécutés ; campagne véhicule toujours réservée à la page **Tests fonctionnels**.


## 2026-12-22 — restauration explicite d'un paramètre ECU ciblé

- Ajout de `FlexFuelObdParameterTransaction.restore(...)` : restauration explicite d'une valeur antérieure, via une nouvelle transaction complète et une approbation distincte. Ce n'est pas un rollback automatique.
- La restauration réutilise les gardes déjà présentes : valeur de destination dans l'allow-list exacte du profil, identité ECU et connexion physique revalidées, lecture de la valeur courante, sauvegarde durable de cette valeur, contrôle du consentement juste avant transmission, une seule écriture puis relecture.
- Si la restauration n'est pas autorisée par l'allow-list, elle est refusée avant toute lecture ou écriture. Si le résultat est incertain, aucune nouvelle tentative automatique n'est effectuée.
- Ajout de tests synthétiques pour la restauration confirmée et le refus d'une valeur non autorisée. Ces tests sont des tests de code sur transport simulé, pas des essais véhicule ; ils n'ont pas été exécutés dans cette session.
- Aucun profil OEM E39/E39A réel n'est ajouté : aucun premier essai physique n'est donc déclaré prêt. Il faudra encore une définition OEM exacte et une procédure de restauration documentée et validée pour le paramètre choisi. Aucun ordre physique envoyé.
- Les essais physiques restent exclusivement dans la page **Tests fonctionnels** de l'application, véhicule et adaptateur connectés.

- Complément de traçabilité : le résultat de transaction distingue maintenant `APPLY` et `RESTORE`. Le marqueur `RESTORE` est conservé également lorsqu'une interruption survient après la frontière d'écriture et que le résultat doit rester classé inconnu. Les tests synthétiques vérifient le marqueur en cas de restauration confirmée et de refus. Aucun essai véhicule n'a été exécuté.
- Test supplémentaire : interruption de la restauration après émission de la commande ; le résultat conserve le type `RESTORE`, reste `WRITE_OUTCOME_UNKNOWN` et n'autorise aucune relance automatique.


## 2026-12-22 — verrou de qualification du premier essai d'écriture

- Le moteur `FlexFuelObdParameterTransaction.execute` refuse désormais toute écriture si la définition OEM/OS ne transporte pas une qualification complète du premier essai.
- Les cinq preuves obligatoires sont : absence d'actionnement ou d'effet persistant, restauration vérifiée, méthode d'écriture OEM vérifiée, relecture indépendante vérifiée et procédure de récupération vérifiée. Une simple référence de fichier BIN, un numéro HP Tuners ou un DID supposé ne satisfait pas ce verrou.
- Le refus intervient avant toute communication ECU. Une qualification absente ou incomplète ne peut donc pas produire de trame de lecture ou d'écriture via cette transaction.
- Deux tests synthétiques ajoutés : qualification absente et qualification incomplète, avec vérification de zéro échange ECU. Les tests de transaction existants utilisent une qualification de fixture explicitement synthétique ; cela ne qualifie aucun véhicule.
- Le statut de la page « Tests fonctionnels » précise maintenant les conditions bloquantes du premier essai. Les tests physiques restent à exécuter depuis cette page, véhicule connecté, et n'ont pas été lancés ici.
- Aucun profil de production E39/E39A n'est qualifié à ce stade. Aucune écriture physique n'est autorisée par ces changements.


## 2026-12-22 — qualification liée à la cible exacte

- Renforcement du verrou ajouté précédemment : les cinq preuves de sécurité ne sont plus seulement des booléens génériques. La qualification porte maintenant l'identité ECU complète, le numéro de paramètre éditeur, l'identifiant d'écriture, la famille de service et la révision de procédure.
- `isCompleteFor(definition)` compare ces éléments à la définition réellement demandée. Une preuve valable pour ECM 20220 / DID 0xA2 ne peut pas autoriser ECM 201 / DID 0xA1, ni une autre identité E39/E39A.
- Ajout d'un test synthétique de non-transfert de qualification entre deux paramètres. La qualification de fixture reste explicitement artificielle et ne qualifie aucun véhicule.
- Le premier essai réel reste bloqué : les sources de recherche confirment une programmation de zone de calibration E39 2012, mais ne fournissent pas de procédure OEM d'écriture individuelle sûre et réversible sur OS 12648907. Un « no-op » n'est pas assimilé à une opération sans risque : l'écriture peut tout de même provoquer une programmation ou un effet non réversible.
- Aucun test physique ni aucune commande ECU n'ont été exécutés. Les tests fonctionnels physiques restent exclusivement lancés depuis la page « Tests fonctionnels » lorsque le véhicule et l'interface sont connectés. Les tests JUnit ajoutés sont à intégrer à la campagne logicielle groupée, pas exécutés à chaque commit.


## 2026-12-22 — qualification de sécurité propagée jusqu'au statut FlexFuel

- Renforcement du contrat documentaire `FlexFuelObdParameterPlan` : même avec identité, méthode OEM, paramètre ciblé, sauvegarde, récupération et readback renseignés, le plan reste bloqué tant que deux preuves supplémentaires manquent : absence d'actionnement/effet persistant et relecture indépendante.
- Nouveau statut `MISSING_FIRST_WRITE_SAFETY_QUALIFICATION`, affiché dans le panneau FlexFuel avec textes anglais/français. Le statut « prêt pour revue qualifiée » ne peut être atteint que si ces critères sont présents ; cela ne constitue toujours pas une autorisation d'écriture.
- Tests synthétiques ajoutés pour les preuves absentes, indépendantes et les effets secondaires. Ils vérifient que l'ancien jeu de prérequis ne suffit plus.
- Le verrou d'exécution dans `FlexFuelObdParameterTransaction` reste plus strict : qualification liée à l'identité ECU, au numéro de paramètre, au DID, au service et à la révision de procédure exacte.
- Contrôles effectués dans les sources GitHub : branche, références de statut, branche UI, ressources EN/FR et présence des tests relues. **Aucune compilation ni exécution Gradle/JUnit n'a été effectuée** ; aucun essai physique n'a été lancé.
- Les tests véhicule restent exclusivement dans la page **Tests fonctionnels**, avec adaptateur et véhicule connectés. Aucun candidat de première écriture E39/E39A n'est qualifié à ce jour ; aucune écriture physique autorisée ou envoyée.


- Durcissement complémentaire du contrat de qualification d'écriture : les preuves sont désormais liées à la référence documentaire exacte, à l'identité complète du calculateur, au numéro d'éditeur, au DID de lecture, au DID d'écriture, au service et à la révision de procédure. Une qualification issue d'un autre profil ou d'une autre route ne peut pas être réutilisée.
- Test synthétique ajouté pour les substitutions de référence, DID de lecture, DID d'écriture, numéro de paramètre et OS. Les tests restent non exécutés ; aucune validation matérielle n'a été tentée.

## 2026-12-22 — cohérence des fixtures de qualification DID de lecture

- Relecture croisée du contrat `FirstWriteQualification` et de ses tests : le moteur exige bien que la preuve soit liée au DID de lecture exact, au DID d'écriture, à l'identité, au numéro d'éditeur, au service et à la référence documentaire.
- Deux fixtures synthétiques de tests ne renseignaient pas le nouveau champ `qualifiedReadDid` alors que la fixture principale le faisait. Elles sont maintenant alignées sur le DID de lecture synthétique `0x1234` ; le test de non-réutilisation continue de vérifier explicitement qu'un autre DID de lecture invalide la qualification.
- Correction de cohérence source/tests uniquement. Tests non exécutés, compilation non exécutée, aucune campagne véhicule et aucune écriture ECU. La première écriture réelle reste bloquée tant qu'un paramètre OEM/OS sûr et restaurable n'est pas prouvé.

- Complément UI Tests fonctionnels : le texte de qualification précise maintenant qu'une écriture de la valeur déjà présente (« no-op ») n'est pas présumée inoffensive. Cela évite de choisir artificiellement un premier essai en écrivant la même valeur pour contourner l'absence de preuve OEM. « Tout exécuter » reste strictement sans écriture ECU.

## 2026-12-22 — non-opération si la valeur demandée est déjà présente

- Ajout d'une régression ciblée sur le chemin `NO_CHANGE` de `FlexFuelObdParameterTransaction.execute`.
- Quand la valeur relue correspond déjà à la valeur demandée, la transaction doit s'arrêter avant la sauvegarde et avant toute commande d'écriture. Le test vérifie le résultat `NO_CHANGE`, `writeAttempted=false`, aucune sauvegarde persistée, aucune trame GMLAN `0x3B` ni UDS `0x2E`, et conservation de la valeur initiale.
- Ce contrôle empêche de transformer un contrôle de valeur identique en écriture inutile. Il ne qualifie pas un premier paramètre réel et ne remplace pas les preuves OEM/OS. Test ajouté mais non exécuté ; aucun build ni essai véhicule lancé.

## 2026-12-22 — refus d'une écriture dont la valeur d'origine n'est pas restaurable

- Revue de sécurité du chemin APPLY : la transaction vérifiait que la valeur cible appartenait à l'allow-list, mais ne vérifiait pas que la valeur d'origine relue y appartenait aussi avant de programmer.
- Correction : la valeur d'origine examinée et la valeur cible doivent toutes deux appartenir à l'allow-list exacte du profil avant le moindre échange ECU. Une valeur d'origine hors liste est refusée avant lecture physique, sauvegarde ou écriture ; la restauration explicite ne pourra donc pas être promise à tort.
- Régression synthétique ajoutée : valeur initiale hors allow-list => `REFUSED`, zéro échange ECU, aucune sauvegarde, aucune écriture. Un second test vérifie que la valeur déjà présente donne `NO_CHANGE` sans sauvegarde ni trame d'écriture.
- Tests ajoutés, non exécutés. Aucun build, aucun test véhicule, aucune écriture ECU. Le candidat réel E39/E39A reste non qualifié ; la page **Tests fonctionnels** reste le seul point d'entrée de validation physique.


## 2026-12-22 — entrée dédiée au premier essai d’écriture sur émulateur ECU

- Ajout dans la page **Tests fonctionnels** d'une carte et d'un bouton autonomes « Premier essai d’écriture — banc émulateur ECU uniquement ». Ce contrôle est visuellement séparé de « Tout exécuter » et ne transmet aucune commande.
- Le bouton ouvre un avertissement dédié. Il précise que le simulateur OBD Android actuel est strictement en lecture seule et refuse les commandes de programmation ; il ne charge pas le firmware utilisateur et ne constitue pas un émulateur de programmation ECU.
- Le premier essai reste bloqué tant que le transport vers l'émulateur chargé avec le firmware, l'identité ECU exacte, un paramètre OEM qualifié, la relecture indépendante et la restauration vérifiée ne sont pas raccordés. Aucun fallback vers le véhicule physique et aucun appel à Run All.
- Textes externalisés en anglais et français. Régression statique ajoutée pour l'existence de l'entrée dédiée, sa séparation de Run All et l'absence de second bouton Run All.
- **Non réalisé dans cette modification :** raccordement au protocole du logiciel/boîtier d'émulation externe et transmission d'une écriture réelle vers son firmware. Il faut identifier son interface de communication avant d'implémenter ce transport ; aucune commande n'a été envoyée.
- Aucun test automatisé, build Android, test fonctionnel applicatif ni test matériel exécuté. Les tests fonctionnels véhicule restent à lancer uniquement depuis la page de l'application, une fois l'adaptateur et le véhicule connectés. Pour le premier essai d'écriture, la cible prévue est l'émulateur firmware, pas le véhicule.


## 2026-12-22 — correction du parcours du premier essai

- Retrait du caractère bloquant du bouton dédié : il reste cliquable indépendamment de l'état de la campagne générale. L'ouverture présente l'espace de travail du premier essai, sans lancer de commande.
- Remplacement du libellé « bloqué » par une description honnête de l'état du raccordement : le simulateur Android existant est en lecture seule ; l'interface et le protocole de l'émulateur firmware doivent encore être intégrés.
- Le bouton reste distinct de « Tout exécuter » et n'appelle aucune campagne véhicule.
- Régression statique ajustée pour vérifier que l'entrée dédiée ne dépend pas de `state.running`.
- Aucun test automatisé/build/essai physique exécuté.


## 2026-12-22 — banc logiciel isolé pour le premier essai d’écriture FlexFuel

- Ajout de `FlexFuelWriteSandbox`, un bac à sable déterministe en mémoire : valeur synthétique binaire, pré-image obligatoire, refus si la valeur a changé, arrêt sans écriture si la valeur est déjà identique, une seule transition par appel et relecture immédiate.
- La restauration est une opération distincte, explicite et relue ; elle apparaît comme une seconde écriture synthétique dans le journal d'audit.
- Isolation structurelle : le sandbox n'expose aucun `UdsClient`, adaptateur, socket, identifiant CAN/DID, service diagnostic, accès firmware ou point d'injection vers un transport physique. Ce n'est pas un profil OEM, pas un test ECU et pas une preuve de compatibilité E39/E39A.
- Ajout de cinq tests JUnit : première transition + readback, pré-image modifiée refusée, valeur identique sans écriture, restauration distincte, absence de surface transport véhicule.
- Tests ajoutés mais non exécutés ; compilation non exécutée. Aucun test physique, aucune commande véhicule et aucune écriture ECU. La campagne physique reste exclusivement dans la page **Tests fonctionnels**, véhicule et adaptateur connectés.
- Commits : `8155c34cd8652e7473cd2ae04bfed2de064a9c99` (sandbox), `1b8538b68654d2bfe353041bf65a11200ab88fb2` (tests).


- Intégration dans la page **Tests fonctionnels** : le bouton dédié ouvre maintenant le bac à sable interactif ; l'opérateur peut effectuer une transition synthétique DISABLED → ENABLED, observer le compteur et le journal, puis lancer une restauration séparée. Les actions restent indépendantes de Run All et des campagnes véhicule.
- Correction des descriptions EN/FR : l'écran indique désormais explicitement que le banc est uniquement en mémoire, que le réglage n'est pas OEM, et qu'aucune trame CAN/UDS, commande adaptateur ou écriture ECU n'est envoyée. L'interface d'émulateur externe n'est pas encore intégrée.
- Tests de non-régression UI ajustés pour vérifier les actions apply/restore et leur séparation du Run All. Tests non exécutés.
- Commits UI : `45c8ee698793723aea912c10e5182a9413002fa3`, `d6dad517836efcf5bbdfd642128e9725ddc4fe9b`, `c9132597a4ce43ae4e92bf456ed8cbd530f28083`, `5d49fd3f5fc97fa01b20e6706063a37098e0a4b2`, `5f512ac48ea620668cec1648ab4147b36c892b85`.


## 2026-12-22 — premier scénario d'écriture logiciel depuis Tests fonctionnels

- Le bouton dédié ne se limite plus à ouvrir une boîte de dialogue : il lance FirstWriteBench.run() et affiche les résultats étape par étape dans la page Tests fonctionnels, indépendamment de « Tout exécuter ».
- Le simulateur CDPT/1 J2534 interne implémente maintenant le DID fictif F1A0 : lecture UDS 22 et écriture UDS 2E sur deux octets de RAM volatile. L'écriture n'est acceptée que sur l'adresse physique de l'ECM synthétique, jamais en adressage fonctionnel/broadcast.
- Le scénario lit 0000, écrit 5AA5, effectue une relecture indépendante, restaure 0000, vérifie la restauration par une nouvelle lecture, puis ferme la session.
- Aucun flash, aucune calibration, aucun actionneur, aucun ECU physique et aucun émulateur externe chargé avec un firmware ne sont sollicités. Il s'agit d'un banc logiciel contrôlé, pas encore du test sur émulateur externe demandé.
- Régressions ajoutées pour la séquence complète, l'adressage physique uniquement et la restauration.
- Build Android et tests automatisés non exécutés dans cette session distante ; aucun résultat n'est déclaré validé sur appareil.

## 2026-12-22 — dossier de blocage du premier essai physique

- Création de `docs/FLEXFUEL_FIRST_PHYSICAL_WRITE_BLOCKER.md` : comportement actuel, raisons du blocage, identifiants candidats non qualifiés, éléments OEM/OS manquants et étapes exactes pour débloquer le premier essai.
- Clarification essentielle : le banc en mémoire ajouté précédemment est une répétition logicielle seulement ; il ne valide ni l'émulateur externe chargé du firmware, ni une écriture sur le Camaro.
- Aucun paramètre, DID ou service arbitraire n'est choisi. Aucun essai physique et aucune écriture ECU exécutés.
- Commit : `2bf33a83d732e572a8a4f008ed540ffa134f2ea6`.


## 2026-12-22 — exécution réelle du bouton « Premier essai » dans Tests fonctionnels

- Le bouton de la page **Tests fonctionnels** appelait `MainViewModel.runFirstWriteBench()`, mais l'implémentation `FirstWriteBench` n'existait pas dans l'arbre source. Ajout de l'objet manquant et raccordement effectif au bac à sable `FlexFuelWriteSandbox`.
- Le bouton exécute maintenant quatre contrôles en mémoire et affiche leurs résultats : transition synthétique unique avec relecture, restauration explicite vers la valeur initiale immuable, demande identique sans écriture, absence de méthodes de transport véhicule.
- Renforcement du sandbox : une seule écriture aller par session ; restauration limitée à la valeur initiale capturée à la création ; session clôturée après restauration ; aucune seconde écriture aller possible dans la même session.
- Ajout de tests de régression pour la machine d'état du sandbox et pour le runner utilisé par l'écran.
- Important : cette action ne nécessite pas de véhicule branché, car elle n'émet aucune communication. Elle ne constitue pas le premier essai d'écriture sur l'émulateur firmware ni sur l'ECU. Les essais physiques continuent exclusivement depuis **Tests fonctionnels** avec véhicule et adaptateur connectés, après qualification.
- Tests ajoutés mais non exécutés ; compilation non exécutée ; aucun essai physique ni écriture ECU.
- Commits : `58412d2beaf594d46db71124b22d15b1a593c988`, `9fd9c7aa282ca33dc8314843d000091968cbfda9`, `ae5b5d92a097023e233be206df2059aa7631ddb2`, `dcd026d151ef7c2cd69f61012b24192d84e5c3da`, `382f3afe1e75f01cbdfa18c450fc06ef756d8c2b`.


- Le runner `FirstWriteBench.run()` est maintenant implémenté dans le package UI appelé par `MainViewModel.runFirstWriteBench()` et le callback de `FunctionalTestsScreen`. Il renvoie quatre résultats structurés affichés par la page : transition, restauration, no-op et isolation transport.
- Libellés FR/EN revus : le bouton annonce une répétition logicielle isolée, pas un essai sur émulateur firmware ou sur véhicule. Il précise explicitement qu'aucun adaptateur ni calculateur n'est contacté.
- Le sandbox est désormais strictement à usage unique : une seule transition aller, restauration uniquement vers la valeur immuable capturée, puis clôture. Un deuxième essai aller dans la même session est refusé.
- Tests ajoutés : 7 tests sandbox et 1 test du runner. Non exécutés dans cette session.


## 2026-12-22 — essai UDS sur le moteur du simulateur ECU de l'application

- Remplacement du runner purement mémoire par un scénario utilisant directement `OwnerElmFixture`, le moteur ELM/UDS déjà utilisé par le service **Owner OBD Simulator**.
- Ajout d'un unique DID de laboratoire fictif `F200`, octet unique, stocké uniquement dans la RAM de l'instance du simulateur. Il n'est ni un DID OEM, ni un paramètre FlexFuel, ni un emplacement EEPROM/NVM. Une nouvelle instance repart à zéro.
- Le runner de la page **Tests fonctionnels** effectue maintenant la séquence protocolaire simulée : sélection CAN classique et adressage physique de l'ECM simulé, lecture `22 F2 00`, écriture `2E F2 00 01`, lecture indépendante, restauration `2E F2 00 00`, puis nouvelle lecture. Il vérifie également le refus d'un DID arbitraire, d'une valeur non autorisée et de l'adressage fonctionnel.
- L'implémentation respecte les défauts de communication injectés dans le simulateur. Le chemin n'ajoute aucune commande au transport physique.
- Tests ajoutés au fixture pour l'aller/retour, le refus des autres DID/valeurs/adressages et l'absence de persistance entre deux instances. Test du runner UI actualisé. Tests non exécutés et compilation non exécutée.
- Limite explicitement conservée : cela valide le chemin UDS d'écriture de l'émulateur intégré de CamaroDiag, pas une écriture dans un émulateur externe chargé avec un BIN OEM et encore moins dans l'ECU du Camaro. Aucun DID OEM sûr n'est établi pour le LFX/E39/E39A ; aucune écriture véhicule ne doit être tentée sur la base de F200.


- Réduction supplémentaire de la surface du banc : le DID fictif F200 n'est admis que sur le profil simulé CAN classique 11 bits / 500 kbit/s, avec en-tête physique simulé exact `7E0`. Les profils CAN 29 bits, 250 kbit/s, K-Line et l'adressage fonctionnel sont refusés. Test de régression ajouté.
- Le runner de la page utilise l'implémentation du simulateur de l'application et non la classe sandbox précédente. Il ne se connecte toutefois pas à un émulateur externe chargé d'un BIN OEM.


- Ajout d'une admission explicite au simulateur pour le DID de laboratoire : si `labAdmission=false`, l'écriture renvoie un refus UDS `7F 2E 22` et la lecture confirme que l'octet n'a pas changé. Test de régression ajouté. Le runner dédié utilise l'admission synthétique par défaut uniquement dans son instance locale.


## 2026-12-22 — lot complet banc UDS simulé, admission fermée par défaut

- Séparation stricte entre `labAdmission` (lecture des fixtures de recherche) et `labWriteAdmission` (autorisation d'écriture du seul octet fictif F200). La nouvelle autorisation d'écriture vaut **false par défaut**. Lire un DID de laboratoire ne donne donc jamais implicitement le droit d'écrire.
- Le runner de la page **Tests fonctionnels** ouvre explicitement l'admission uniquement dans ses instances locales jetables ; aucun paramètre d'admission n'est transmis au transport véhicule.
- Extension du runner en scénario complet à six contrôles : écriture UDS + relecture distincte, restauration + relecture, refus par défaut avec NRC 0x22, isolation des erreurs de communication, allowlist DID/valeurs/adressages/profils CAN, et volatilité entre instances.
- Ajout de tests de régression couvrant l'admission séparée, le refus par défaut, NO DATA/BUS ERROR/UNABLE TO CONNECT sans mutation, le CAN étendu et le profil CAN 250 kbit/s refusés, ainsi que l'état initial d'une nouvelle instance.
- Le bouton de la page **Tests fonctionnels** reste le point d'entrée de ce scénario local ; il ne démarre pas `Run All`, n'ouvre pas l'adaptateur et ne lance aucune campagne physique.
- Tests et compilation toujours non exécutés dans cet environnement. Les contrôles sont ajoutés au code mais leur statut d'exécution n'est pas revendiqué. Aucun essai véhicule.

- Relecture statique du runner après extension : correction du littéral Kotlin de séparation CR afin d'éviter une erreur de compilation. Contrôle du texte source et des six clés de résultats effectué ; aucune compilation n'a été exécutée.


## 2026-12-22 — intégration bout en bout du banc UDS via le serveur TCP loopback de l'application

- Remplacement de l'appel direct à `OwnerElmFixture.exchange()` dans le runner par un scénario client/serveur TCP sur `127.0.0.1`, en démarrant le vrai `OwnerObdSimulator` de l'application sur un port éphémère.
- Le runner envoie désormais les commandes ELM via le socket accepté par le serveur, et lit les réponses jusqu'au prompt ELM. Le moteur ELM/UDS de production du simulateur traite les commandes dans son chemin normal ; ce n'est plus un appel direct au fixture.
- Les scénarios sont séparés en sessions jetables : cycle écriture/relecture/restauration, refus d'écriture par défaut, injection de trois erreurs de communication, contrôle des DID/valeurs/adressages/profils, et nouvelle instance vierge.
- L'admission d'écriture est activée uniquement par `updateParameters()` sur l'instance loopback après connexion du client. L'instance démarre avec `labWriteAdmission=false`. Aucun transport Bluetooth/Wi-Fi/J2534 ou adaptateur véhicule n'est sélectionné par le runner.
- Les captures natives du simulateur sont contrôlées : entête `SYNTHETIC_LOOPBACK_ONLY`, événements RX_COMMAND/TX_INTENT, trames d'écriture/restauration et paramètres d'admission. Les contrôles d'erreur inspectent les octets capturés (hexadécimal), pas des chaînes non présentes dans le journal.
- La page **Tests fonctionnels** conserve son bouton dédié, isolé de Run All et des campagnes véhicule. Les libellés FR/EN précisent maintenant que le test passe par le serveur TCP local et conserve une preuve TX/RX.
- Test unitaire du runner actualisé pour exiger six contrôles PASS et la preuve d'exécution par boucle locale. Tests non exécutés et compilation non exécutée dans cette session.
- Aucun test physique, aucune commande envoyée à un adaptateur, aucun DID OEM modifié. F200 reste un registre synthétique RAM volatil, sans correspondance avec le calculateur LFX/E39/E39A.

- Complément d'intégration UI : exécution du banc déplacée sur `Dispatchers.IO`, bouton désactivé pendant le scénario, indicateur de progression, nettoyage des anciens résultats au redémarrage et message d'erreur localisé FR/EN. L'interface Compose ne réalise plus les échanges socket sur le thread principal.
- Durcissement du cycle de vie du client loopback : fermeture du socket même si la connexion ou la préparation ELM échoue avant la création de la session.
- Les six contrôles retournent désormais un détail d'échec explicite si une réponse ou une preuve attendue manque, au lieu d'afficher le texte de succès en cas de résultat négatif.
- La coroutine UI propage désormais correctement `CancellationException` au lieu de la traiter comme une panne ordinaire ; le nettoyage de l'état de progression reste dans `finally`.
- Ajustement de la formulation FR/EN de l'écran : il indique que le journal TX/RX du serveur est vérifié pendant le scénario, sans laisser entendre que la capture est automatiquement exportée ou conservée après la session.


## 2026-12-22 — banc loopback : diagnostic exploitable des échecs

- Reprise du lot de banc d'écriture synthétique TCP, sans toucher au transport véhicule ni aux profils OEM.
- Les commandes du client de test sont désormais limitées à des tokens ASCII alphanumériques ; les réponses sont bornées à 4 096 caractères et les erreurs distinguent fermeture de socket, délai d'attente, réponse vide, rejet de configuration et capture indisponible.
- Les six scénarios renvoient maintenant leur diagnostic concret : réponses réellement observées, relectures, état de restauration et présence/absence des éléments de capture. Les erreurs d'exécution ne sont plus réduites à un échec générique.
- La première transaction et sa restauration restent séparées en deux contrôles visibles, même si elles partagent la même session synthétique ; un échec global ne peut pas produire un PASS partiel.
- Les tests de non-régression vérifient l'ordre des six contrôles, leur groupe, leurs détails FR/EN et les points fonctionnels clés.
- Vérification effectuée : relecture du code écrit et contrôle des contenus GitHub après chaque mise à jour. **Aucune compilation, aucun test automatisé, aucune CI et aucun essai véhicule n'ont été exécutés.**
- Limite inchangée : la capture est exportée depuis le simulateur pendant le scénario pour vérification, mais n'est pas encore remise à l'utilisateur comme fichier durable. Ce banc ne valide ni un firmware OEM ni une écriture ECU réelle.
- Git : branche existante `chore/unified-ci`, PR #139 conservée en brouillon ; aucune branche supplémentaire, aucun changement Firebase.


### Correction de la granularité des résultats écriture / restauration

- Le résultat de l'écriture initiale et celui de la restauration sont maintenant calculés séparément. Un échec pendant la restauration ne rétrograde plus artificiellement une écriture déjà confirmée par sa relecture indépendante.
- Si la session s'interrompt après une écriture confirmée mais avant la restauration, le banc conserve le PASS de l'écriture et marque la restauration en échec avec le diagnostic d'interruption ; il n'invente pas une restauration réussie.
- La preuve de capture de la trame d'écriture est contrôlée après l'écriture ; la preuve de la trame de restauration est contrôlée après la restauration.
- Source et journal relus après commit. Tests non exécutés ; comportement à confirmer dans la page **Tests fonctionnels** lors de la recette applicative.


## 2026-12-22 — extension du banc loopback aux pannes de liaison

- Extension du runner appelé depuis **Tests fonctionnels** : deux scénarios supplémentaires exercent maintenant les pannes de liaison déjà prises en charge par le serveur de simulation, sans transport physique.
- **Silence / délai dépassé :** le serveur capture la commande puis l'abandonne sans réponse (RX_DROPPED). Le client doit obtenir un SocketTimeoutException ; le banc rétablit ensuite la liaison dans la même session et relit le DID fictif pour confirmer que l'octet est resté à 00.
- **Déconnexion injectée :** le serveur capture la demande puis injecte CLIENT_DISCONNECT_INJECTED avant le traitement de la fixture. Le contrôle exige la fermeture du socket, la preuve de la demande et l'absence d'accusé UDS positif d'écriture dans la capture.
- Le résultat visible passe de six à huit contrôles : cycle écriture/relecture, restauration, refus par défaut, erreurs de réponse, silence de liaison, déconnexion de liaison, allowlist/adressage, durée de vie volatile.
- Le test JUnit du runner vérifie maintenant les huit clés dans l'ordre, leur statut PASS, le groupe, les libellés de diagnostic et la présence des nouveaux cas de panne.
- Les deux nouveaux scénarios sont isolés dans des instances loopback jetables et restent hors de **Run All** et de toute campagne physique. F200 reste un octet fictif en RAM ; aucune commande adaptateur, aucun DID OEM et aucune écriture véhicule ne sont impliqués.
- Vérification effectuée dans cette session : lecture des sources avant modification, mise à jour des deux fichiers Kotlin et relecture des changements sur GitHub. **Compilation, tests JUnit, CI et tests sur appareil non exécutés** ; aucun résultat d'exécution n'est revendiqué.
- Git : branche existante chore/unified-ci, PR #139 conservée en brouillon ; aucune branche supplémentaire, aucun changement Firebase.


### Extension du banc aux pertes de liaison

- Deux scénarios supplémentaires sont raccordés au vrai serveur TCP local : abandon silencieux d'une requête avec expiration du délai côté client, et déconnexion forcée avant dispatch de la commande UDS.
- Pour le scénario silencieux, le banc exige une exception `SocketTimeoutException`, une relecture ultérieure de la valeur initiale et les événements de capture `RX_DROPPED` / compteur de requêtes abandonnées.
- Pour la déconnexion, il exige la fermeture observée côté client, la capture de la requête entrante, l'événement de déconnexion injectée et l'absence d'accusé positif `6E F200`. Le serveur ne doit donc pas avoir traité l'écriture.
- Le test de campagne vérifie maintenant huit contrôles ordonnés. Ces cas restent intégralement synthétiques et ne passent jamais par un adaptateur véhicule.
- Contrôle statique : les deux scénarios existent dans `FirstWriteBench.run()` et les clés/libellés attendus sont présents dans le test. Aucune exécution JUnit/Gradle ni CI n'a été effectuée.


## 2026-12-22 — détails observés visibles après réussite du banc

- Les lignes PASS du banc ne se limitent plus à une phrase générique : elles affichent maintenant aussi les observations réellement relevées pendant l'exécution (réponses ELM, relectures, type d'exception attendu et contrôles de capture).
- Les détails techniques sont ajoutés en complément du texte FR/EN, sans remplacer les libellés localisés. Les échecs conservent leur diagnostic concret.
- Le test JUnit vérifie explicitement que les scénarios silence et déconnexion exposent respectivement le timeout observé et l'absence d'accusé UDS positif.
- Contrôle de cohérence des sources GitHub effectué. Tests et compilation non exécutés ; pas de validation d'exécution revendiquée.


## 2026-12-22 — timeout après traitement : résultat d'écriture ambigu

- Ajout d'un neuvième scénario au banc loopback : le simulateur traite une écriture UDS synthétique puis retarde volontairement son accusé positif au-delà du timeout client (2,5 s contre 2 s).
- Le client constate d'abord SocketTimeoutException, récupère ensuite l'accusé retardé sans renvoyer la commande, puis effectue une lecture 0x22 indépendante. Le résultat attendu confirme que la valeur est déjà passée à 01.
- Le contrôle vérifie aussi la capture TX_DELAY_MS et l'accusé positif retardé. Il démontre explicitement qu'un timeout côté client ne prouve pas l'absence d'application de l'écriture ; aucune relance automatique n'est effectuée.
- Refactorisation du lecteur de prompt ELM pour permettre de récupérer une réponse tardive déjà présente dans le flux sans envoyer une nouvelle commande et sans confondre l'accusé avec la réponse d'une lecture ultérieure. La récupération utilise une fenêtre bornée de 5 s après le timeout initial de 2 s afin d'éviter une course d'ordonnancement tout en empêchant une attente infinie.
- Le test JUnit attend maintenant neuf résultats dans l'ordre et contrôle les éléments clés du scénario d'issue ambiguë.
- Ce cas est strictement synthétique et loopback. Il n'autorise aucune stratégie de retry sur un ECU réel ; une transaction physique dont l'accusé est perdu doit rester en état d'issue inconnue jusqu'à une lecture de réconciliation OEM sûre.
- Sources mises à jour et relues sur GitHub. Tests, compilation, CI et essai sur appareil non exécutés.


## 2026-12-22 — activation de la validation complète sur les Pull Requests

- Analyse du dépôt : le workflow `.github/workflows/pr-unit-tests.yml` était uniquement déclaré avec `workflow_call`. Il était appelé par le workflow de release, mais aucun workflow ne le déclenchait sur les événements Pull Request.
- Conséquence : les commits de la PR #139 ne produisaient pas de runs CI associés, même si la recette complète existait déjà. L'absence de check n'était donc pas un résultat de test, mais une absence de déclencheur.
- Ajout de `.github/workflows/pull-request-validation.yml` : déclenchement sur ouverture, synchronisation, réouverture et sortie du brouillon ; possibilité de lancer manuellement la même campagne ; appel du workflow complet existant.
- La validation inclut les tests unitaires Android, couverture FR/EN, lint, compilation APK et instrumentation sur API 29 à 36, compilation/self-tests du bridge Windows, tests natifs Linux et connecteurs. Les simulateurs de laboratoire facultatifs restent désactivés par défaut et activables manuellement.
- Concurrence configurée sans annulation d'une campagne déjà démarrée ; permissions limitées à la lecture du contenu. Aucun secret Firebase ou accès d'écriture GitHub ajouté.
- Le nouveau workflow est poussé sur la branche de la PR. Il doit maintenant être déclenché par GitHub Actions ; aucun résultat de run n'est encore revendiqué dans cette session.


### Renforcement de la preuve de l'accusé UDS retardé

- Le scénario de timeout ambigu ne se contente plus de trouver les octets de l'accusé dans le journal global.
- Ajout d'une corrélation ordonnée : recherche du TX_INTENT correspondant à l'accusé positif 6E F200, puis exigence d'un événement TX_STREAM_WRITTEN avant la requête RX_COMMAND suivante.
- Le contrôle distingue ainsi la réponse préparée par le simulateur de son écriture effective dans le flux TCP local. Cela reste une preuve locale de sortie socket, pas un accusé de réception applicatif du client ni une preuve ECU.
- Le test JUnit exige maintenant ackStreamWritten=true en plus du timeout, de l'accusé retardé et de la relecture 62 F200 01.


## 2026-12-22 — corrections de compilation révélées par la première CI PR

- Les premiers jobs de validation ont révélé deux défauts indépendants dans la lecture de la version produit :
  - MSBuild utilisait des ancres de fin de ligne qui ne toléraient pas le caractère CR des fichiers CRLF sur Windows. Les deux expressions de lecture VERSION_PREFIX et VERSION_PATCH acceptent maintenant un CR optionnel.
  - Le Makefile Linux utilisait un dollar final dans une expression passée à `$(shell ...)` sans l'échapper pour GNU Make. Make interprétait ce dollar comme une référence de variable et la commande shell recevait une quote incomplète. Le dollar final de l'expression régulière est maintenant doublé pour être transmis littéralement au shell.
- Les deux corrections sont appliquées aux fichiers communs du build ; aucune version de produit ni donnée de configuration Firebase n'a été modifiée.
- La première CI a également validé `verify-pr95-readonly.ps1` et le job `native-ecu-debug`. Les jobs Windows bridge, Windows discovery et Linux native parser ont échoué sur les erreurs de version/Makefile ci-dessus. Les autres jobs étaient encore en cours au relevé.
- Une nouvelle exécution est attendue sur le HEAD corrigé ; les corrections ne sont pas déclarées validées avant les résultats de cette nouvelle campagne.


## 2026-12-22 — deuxième vague de corrections après lecture des logs CI

- Analyse des logs complets de la première campagne :
  - Android échouait avant les tests, à la compilation des ressources : le hint anglais du banc contenait deux apostrophes ASCII non échappées. Reformulation sans apostrophes pour lever l'ambiguïté du parseur AAPT.
  - Les jobs de packaging Linux ARM64/AMD64 copient uniquement `connectors/` dans un répertoire temporaire, alors que le Makefile lit `../../../version.properties`. Le staging copie maintenant aussi le fichier de version canonique à la racine temporaire.
  - Les erreurs Windows MSBuild et le parsing Makefile restent corrigés dans les commits précédents.
- Les erreurs Android/Linux observées provenaient de la configuration de build et du packaging de la CI ; elles ne démontrent pas un échec du code UDS du banc. Le banc n'a pas encore été exécuté par JUnit tant que la compilation des ressources échoue.
- Correctifs poussés : ressource Android anglaise, staging du workflow connecteurs Linux. Une nouvelle campagne doit confirmer les résultats sur le HEAD actualisé.


## 2026-12-22 — correction du contrôle d'identité du firmware du pont Windows

- La nouvelle CI a franchi la compilation .NET du bridge, mais son auto-test a révélé que le contrôle « Mismatched firmware commit rejected » était mensonger : `SelectConnectorImage` vérifiait seulement que `target_commitish` avait la forme d'un SHA-1, sans le comparer au commit du tag attendu.
- Le sélecteur exige maintenant un `expectedCommit` et compare exactement le `target_commitish` du release avec ce commit.
- Avant de sélectionner le binaire, le téléchargeur résout le tag officiel `v<version installée>` via l'API Git refs, exige le nom de ref exact, un objet de type commit et un SHA-1 de 40 caractères hexadécimaux. Les tags annotés ou métadonnées incohérentes échouent fermés.
- Le pipeline de release crée déjà un tag léger directement sur `github.sha` et fixe `target_commitish` au même SHA ; le contrôle est donc aligné sur le contrat de publication existant.
- Le test de bridge utilise désormais le commit attendu distinct du champ testé : un `target_commitish` différent doit réellement être rejeté.
- Aucun firmware n'a été téléchargé ou flashé pendant ce travail. La validation attend le nouvel auto-test Windows dans la prochaine exécution CI.


### Correction AAPT complémentaire — ressources françaises

- La campagne suivante a confirmé que la ressource anglaise était corrigée, mais a révélé deux apostrophes ASCII non échappées dans les ressources françaises du même lot (`functional_first_write_bench_description` et `functional_first_write_bench_result_title`).
- Remplacement par les apostrophes typographiques françaises dans ces deux valeurs. Le reste des libellés et les identifiants de ressources restent inchangés.
- Les tests Android n'avaient pas encore atteint l'exécution JUnit : l'échec survenait à `mergeDebugResources`. La correction attend une nouvelle compilation AAPT.


### Correction du build natif Linux — sortie de version

- Les logs Linux AMD64/ARM64 ont dépassé le parsing de version et la préparation du paquet, puis ont révélé une erreur C++ dans `main.cpp` : concaténation directe de deux littéraux/pointeurs `const char[]` pour `--version`.
- Remplacement par un appel formaté `printf("CamaroDiag %s\n", CAMARODIAG_VERSION)`, compatible C++20 et sans allocation temporaire.
- Les erreurs de version/Makefile précédentes ne masquaient donc pas uniquement un problème de configuration : la compilation native comporte aussi ce défaut latent. Le nouveau HEAD doit confirmer la correction par les jobs Linux.


- Vérification locale isolée des deux corrections portables : le fragment GNU Make avec le dollar final échappé valide bien `2.1.2`, l'expression régulière MSBuild normalisée accepte un fichier CRLF, et un petit programme C++20 compilé avec `-Wall -Wextra -Werror` affiche correctement `CamaroDiag 2.1.2`. Le SDK .NET et l'environnement Android complets ne sont pas disponibles dans ce conteneur ; la CI reste la validation de référence.


## 2026-12-22 — corrélation stricte des preuves TX/RX du banc UDS

- Le banc premier essai ne se contente plus de repérer une intention de réponse dans la capture : chaque scénario d'écriture/restauration corrèle la commande ELM exacte (RX_COMMAND), l'intention de réponse UDS (TX_INTENT) et l'événement TX_STREAM_WRITTEN correspondant avant la commande suivante.
- Le refus par défaut exige désormais la preuve de transmission locale du NRC 0x22 et de la relecture indépendante de la valeur inchangée.
- Le scénario d'erreurs de transport exige la preuve de la relecture après les erreurs injectées ; les événements NO DATA / BUS ERROR / UNABLE TO CONNECT restent également contrôlés.
- Le timeout avec ACK retardé utilise la même corrélation commande/réponse que les autres scénarios. Cela évite qu'un événement TX d'une autre commande valide artificiellement le test.
- Les assertions JUnit vérifient les nouveaux critères de capture pour écriture, restauration, refus par défaut et erreurs de transport.
- Limite explicitement conservée : TX_STREAM_WRITTEN prouve seulement que le serveur local a terminé son écriture dans le flux socket. Cela ne prouve ni réception par le client, ni ACK applicatif, ni comportement d'un ECU.
- Aucun adaptateur, véhicule ou calculateur utilisé ; aucun test physique exécuté. Les tests restent regroupés dans la page Tests fonctionnels pour la validation de release convenue.


- Couverture supplémentaire du parseur de capture : cas positif avec séquence complète, refus si la commande ou la réponse ne correspond pas, refus si seule l'intention TX existe, et refus si l'événement de fin d'écriture précède la réponse. Le helper est exposé uniquement au module de test (visibilité internal), sans nouvelle API applicative.


- Durcissement final de la corrélation : la requête RX doit maintenant correspondre exactement à la commande ASCII suivie du terminateur CR, et la recherche de fin de flux s'arrête aussi devant une nouvelle intention TX. Les fixtures couvrent les commandes intercalées et les intentions de réponse concurrentes, pour empêcher qu'un événement de transmission étranger valide la mauvaise commande.


## 2026-12-22 — maîtrise de la file CI des Pull Requests

- Analyse des exécutions GitHub Actions : le workflow PR conservait les anciennes campagnes en cours (cancel-in-progress=false) tout en mettant les validations du dernier commit en attente. Le job Linux ARMv7 peut durer nettement plus longtemps que les autres architectures ; il retardait donc la validation du code le plus récent.
- Le workflow PR annule maintenant les campagnes devenues obsolètes lorsqu'un nouveau commit arrive sur la même PR. Le job de compilation/packaging Linux multi-architecture reçoit en plus une limite de 45 minutes, afin qu'une émulation ARM bloquée ne monopolise pas indéfiniment la file.
- La CI est un contrôle automatisé de build et de tests logiciels ; elle ne remplace pas la campagne de tests fonctionnels dans l'application, et ne déclenche aucun essai ECU physique.

## 2026-12-22 — réparation groupée des échecs de compilation Android et Linux

- La CI du commit 52d3183 a révélé une erreur de dépendance de module : le module `diagnostic` utilisait `EcuWriteConsentFlow`, mais cette classe vivait dans `communication`, qui dépend déjà de `diagnostic`. Déplacement de l'unique contrat de consentement vers `diagnostic` (même package/API), puis suppression de l'ancienne définition pour éviter les doublons. `communication` consomme maintenant le contrat depuis sa dépendance existante vers `diagnostic` ; les appelants Android conservent le même nom qualifié et les mêmes règles OK puis Oui.
- `IsoTpUdsPayloadTransport` exposait ses identifiants physiques par des getters qui capturaient des paramètres de constructeur non propriétés. Ceux-ci sont désormais des propriétés privées immuables, ce qui corrige les références Kotlin non résolues signalées par la CI.
- Ajout de tests de régression couvrant l'exposition des IDs physiques standard 11 bits et étendus 29 bits, ainsi que le rejet des identifiants hors plage.
- Le job Linux compilait aussi le même affichage de version défectueux dans l'interface Qt que celui corrigé précédemment dans le CLI. Remplacement de la concaténation illégale de chaînes C par `printf` avec format explicite.
- La CI précédente avait aussi signalé le même échec de compilation pour AMD64 et ARM64. Ces correctifs portent sur les sources communes ; la validation doit encore confirmer les trois architectures.
- Aucun test ECU physique et aucune écriture de calculateur. Le consentement double reste inchangé et obligatoire uniquement pour les opérations mutantes ; les lectures diagnostiques restent sans consentement.
- Durcissement complémentaire de l'ISO-TP : les identifiants TX/RX sont contrôlés dès la construction du canal selon le format 11/29 bits et doivent être distincts. Le test vérifie aussi le rejet d'un couple TX/RX identique, avant tout trafic CAN.
- Le contrat de consentement et ses tests unitaires résident maintenant dans `diagnostic`, leur module propriétaire. La dépendance `communication -> diagnostic` est déclarée `api` car les signatures publiques du bridge/transport exposent `EcuWriteConsentFlow.Approval` ; les consommateurs obtiennent ainsi le type via le contrat Gradle transitif, sans devoir connaître une dépendance d'implémentation cachée.
- Le test `EcuWriteConsentFlowTest` a été déplacé avec le contrat : les règles warning/OK puis confirmation Oui, invalidation de génération et revalidation juste avant transmission sont désormais testées dans le module qui porte le code.

## 2026-12-22 — affichage exhaustif des blocages de qualification FlexFuel

- Développement groupé du contrat de qualification et de son affichage : `FlexFuelObdParameterPlan.missingRequirements` renvoie maintenant la liste complète et ordonnée des prérequis encore absents, au lieu de masquer tous les blocages derrière le premier statut rencontré.
- Les catégories restent distinctes : identité physique ECU/VIN/OS, service OEM ciblé, profil de programmation calibration lorsqu'un outil documente seulement une écriture de zone, définition de relecture, sauvegarde/récupération, puis preuve d'absence d'actionnement/effet persistant et relecture indépendante.
- `FlexFuelObdParameterStatusPanel` affiche toutes les raisons bloquantes simultanément. Cela évite de faire croire qu'il ne reste qu'une seule étape alors que plusieurs preuves manquent. Les textes FR/EN existants sont réutilisés ; aucun protocole ou identifiant n'est inventé.
- Le résultat `READY_FOR_QUALIFIED_REVIEW` reste une étape de revue, jamais une autorisation d'écriture. L'état réel actuel reste bloqué : aucune définition de paramètre OEM E39/E39A n'est fournie par le panneau.
- Régressions ajoutées pour l'ordre exhaustif des blocages, le cas sans identité physique, le cas spécifique de programmation de zone calibration et le cas complet documentaire. Tests ajoutés mais non exécutés.
- Aucun test véhicule, aucune campagne de la page **Tests fonctionnels**, aucun build ni test automatisé exécuté dans cette session. Ces essais physiques restent exclusivement lancés depuis la page **Tests fonctionnels**, véhicule et adaptateur connectés. Aucune écriture ECU envoyée.
- Modifications commitées directement sur la branche existante `chore/unified-ci`, sans créer de branche. PR #139 reste brouillon/non fusionnée.


- Complément de couverture : le test source du panneau vérifie également qu'il consomme la liste complète `missingRequirements` et parcourt chaque blocage ; il ne peut pas revenir silencieusement à l'ancien affichage d'un seul statut.


## 2026-12-22 — correction du compteur de définitions OEM FlexFuel

- Revue du panneau de qualification : il affichait `0/7` alors que `FlexFuelObdParameterTransaction.qualifiedEditorNumbers` est explicitement vide (`emptySet()`). Le dénominateur 7 n'était relié à aucun catalogue de sept paramètres OEM qualifiés et donnait une information trompeuse.
- Correction complète de la chaîne de données et de l'IHM : le panneau affiche maintenant le nombre réel de définitions OEM de production qualifiées, sans dénominateur fictif. Libellés anglais et français corrigés.
- Régression ajoutée pour vérifier que le panneau transmet uniquement le nombre réel, que le catalogue de production reste explicitement vide à ce stade et que les deux ressources n'attendent plus un second argument.
- Cela confirme le statut actuel sans ambiguïté : **0 définition OEM de production qualifiée**. Le moteur de transaction et ses fixtures de test ne constituent pas une définition OEM applicable au véhicule.
- Tests ajoutés mais non exécutés ; compilation/build non exécutés. Aucun test physique, aucune commande ECU, aucune écriture. Les essais physiques restent exclusivement dans la page **Tests fonctionnels**, véhicule et adaptateur connectés.


## 2026-12-22 — consentement d'écriture à usage unique par opération

- Revue du cycle de vie du consentement : un objet `Approval` pouvait être réutilisé après une première mutation, tant que la connexion et le contexte restaient identiques. Les revalidations répétées étaient nécessaires pendant une opération (file d'attente, configuration adaptateur, frontière TX), mais elles ne devaient pas autoriser une seconde opération distincte.
- Ajout d'une prise de possession atomique `claimForOperation()` : un consentement OK + Oui ne peut être affecté qu'à une seule opération mutante. Les contrôles de contexte restent réévaluables plusieurs fois pendant cette même opération ; un consentement non revendiqué ou déjà consommé est refusé à la frontière de transmission.
- Raccordement des entrées de mutation physiques : effacement DTC J2534/ELM, recettes EVAP/effacement, mutations legacy, trame CAN brute, contrôle GMLAN qualifié, transaction FlexFuel qualifiée et commandes UDS opérateur J2534. Le lot DoIP revendique également le consentement avant de lancer sa séquence de commandes.
- Ajout de tests unitaires du contrat (consentement revendiqué une seule fois, refus d'un consentement non revendiqué) et d'un test de câblage qui couvre les entrées de mutation et le chemin DoIP.
- Aucun identifiant OEM ni aucune route d'écriture véhicule ajoutés. Le catalogue de définitions OEM FlexFuel reste vide ; cette correction ne débloque donc aucune écriture FlexFuel.
- Tests/build/CI non exécutés après ces changements. Aucun adaptateur, véhicule ou calculateur utilisé ; aucune commande ECU ni écriture physique envoyée.


## 2026-12-22 — fermeture de la frontière de mutation J2534 et concurrence

- Durcissement de la dernière frontière dans `J2534BridgeTransport` : les opérations `clearStandardObdDtcs`, `exchangeOperatorUds` et `sendOperatorUdsOnly` revalident désormais que l'autorisation a bien été revendiquée pour une opération unique, après le callback de contexte et juste avant la requête TLS vers le pont.
- Cette vérification ne revendique pas une deuxième fois le consentement : elle valide le jeton à usage unique déjà pris par l'entrée de mutation, tout en conservant la revalidation du contexte courant.
- Test de câblage renforcé pour inspecter le corps de chaque méthode individuellement (et non une plage de fichier trop large) et vérifier l'ordre callback de contexte puis garde finale J2534.
- Test de concurrence ajouté : douze tentatives simultanées sur un même consentement doivent produire exactement un gagnant.
- Aucun changement de protocole ou de commande OEM ; aucune écriture physique autorisée par ce lot. Les tests sont ajoutés mais restent à exécuter par la CI.


- Complément de couverture : test de câblage vérifiant que la session de mutation ELM garde le contrôle de contexte autour des commandes de la recette ; test unitaire confirmant qu'une autorisation sans OK ou sans Oui ne peut jamais être revendiquée.
- La garde de transport J2534 refuse désormais aussi un appel direct avec un objet d'autorisation non revendiqué, même si le callback fourni par l'appelant est vide. Le chemin normal revendique une seule fois à l'entrée manager, puis la couche pont vérifie le même jeton sans le consommer à nouveau.
- La CI observée pendant cette session porte encore sur le commit `725804f`, alors que les derniers tests sont dans un commit ultérieur ; aucun résultat vert n'est donc revendiqué pour le HEAD courant.


## 2026-12-22 — fermeture du chemin public de commande ELM

- L'inventaire des méthodes de transport a révélé un point d'entrée public générique `sendAtCommand` avec callback de contexte optionnel. Même s'il est destiné à la configuration ELM/STN, il pouvait accepter un payload ECU tel que `04`, `2E...` ou `3B...` sans passer par les politiques typées et le consentement d'écriture.
- Création de `AdapterAtCommandPolicy` : la méthode publique n'accepte désormais que des commandes AT sur une seule ligne, bornées à 64 caractères. Les payloads OBD/UDS/CAN sont refusés avant toute opération de transport et doivent passer par leurs entrées dédiées.
- Tests ajoutés pour ATZ/ATSH/ATSP, les payloads ECU représentatifs, les commandes vides/incomplètes et les tentatives d'injection CR/LF/NUL/fin de ligne. Test de câblage vérifiant que la politique est appelée avant `sendAtCommandInternal`.
- Aucun protocole ECU ni commande d'écriture ajoutés. Les lectures continuent à utiliser les API diagnostiques de lecture ; aucune confirmation n'est ajoutée à leur parcours.
- CI non encore validée pour le HEAD courant ; tests ajoutés mais non exécutés localement.


- Durcissement final de la grammaire AT : seuls les caractères ASCII alphanumériques, espaces et `@` sont acceptés après normalisation. Les séparateurs `;`, `|`, antislash, CR/LF, NUL et caractères de fin de ligne sont refusés ; cela ferme aussi les variantes d'injection par séparateur qui ne reposent pas sur un saut de ligne.


## 2026-12-22 — limitation des API génériques J2534/STN

- La revue des transports a montré que les méthodes génériques `J2534BridgeTransport.exchange` et `sendOnly` pouvaient accepter un payload arbitraire en dehors des méthodes opérateur avec consentement. Ajout d'une politique read-only pour `exchange` (sessions, lectures DID/DTC/mémoire et identité uniquement) ; les services d'état/écriture sont refusés et doivent utiliser `exchangeOperatorUds` / `sendOperatorUdsOnly`.
- `sendOnly` J2534 est désormais limité au TesterPresent supprimant la réponse (`3E 80`), seul usage observé dans `UdsClient`.
- Même restriction sur `StnUdsPayloadTransport.sendOnly`, avec test garantissant le refus avant toute configuration ou émission adaptateur pour les autres payloads. Le chemin STN d'écriture reste celui des wrappers qualifiés qui vérifient le consentement avant STPX.
- Tests unitaires et tests de câblage ajoutés. À exécuter dans la campagne CI du lot ; aucune écriture physique envoyée.

- Le service SessionControl générique J2534 est lui aussi limité au retour/maintien de la session par défaut (`10 01`) ; les sessions étendues/programming ne passent pas par la voie générique read-only.


## 2026-12-22 — séparation STN lecture / écriture opérateur

- Le transport STN partageait la même API publique `exchange` pour les lectures et les services de modification. Ajout de la même politique read-only générique que pour J2534 sur `exchange`, et création d'une méthode interne `exchangeOperator` qui exige un callback de garde opérateur avant le premier STPX ECU.
- Raccordement de la méthode interne aux deux seuls parcours de mutation STN actuellement qualifiés dans le manager : action GMLAN et transaction de paramètre FlexFuel. Les callbacks revérifient le contexte physique et, pour les écritures, le consentement courant ; la garde existante au niveau de la commande STPX reste également en place.
- Les chemins STN de lecture continuent à utiliser `exchange` read-only ; les observations dédiées conservent leurs contrôles de payload propres. `sendOnly` reste limité à TesterPresent supprimé.
- Tests ajoutés : refus des services mutateurs avant toute commande adaptateur sur l'API générique, ordre configuration → garde → STPX sur la voie opérateur, et absence de STPX si le contexte est refusé. Test de câblage confirmant que GMLAN et FlexFuel utilisent la voie opérateur interne.
- Aucun identifiant ou service OEM supplémentaire introduit. Aucune commande physique envoyée.


## 2026-12-22 — garde du moteur de flash générique

- Le moteur de programmation mémoire `EcuWriteTransaction.execute` disposait déjà d'une admission par registre matériel validé (registre actuellement vide), d'une sauvegarde persistante et d'un journal durable, mais son API publique ne demandait pas de consentement opérateur.
- L'entrée publique exige maintenant un `Approval` OK + Oui et un callback de contexte courant. Elle revendique le consentement une seule fois après la préparation et la présence d'un pilote validé, puis transmet une garde au moteur.
- Le moteur réévalue cette garde immédiatement avant chaque effacement de secteur et chaque unité d'écriture. Les lectures de préflight/readback ne consomment pas le consentement. Les tests vérifient le nombre de contrôles, le refus d'une autorisation non revendiquée et l'arrêt si le contexte est devenu obsolète avant le premier effacement.
- Le moteur interne de test reste utilisable avec pilote synthétique et journal mémoire ; il n'est pas exposé à l'application. Aucun pilote matériel n'a été ajouté au registre et aucune écriture physique n'a été tentée.


## 2026-12-22 — couverture du transport ISO-TP CAN générique

- La politique read-only UDS a été déplacée dans le module diagnostic afin d'être partagée par les transports. Le transport ISO-TP CAN brut l'applique désormais lui aussi : `exchange` refuse les services de modification et `sendOnly` n'autorise que TesterPresent supprimé (`3E 80`).
- Tests synthétiques ajoutés avec un faux transport CAN : lecture DID autorisée, services 0x2E/0x3B/0x14/0x31 refusés sans ajouter de trame, et send-only mutateur refusé sans émission.
- Les voies d'écriture physiques restent les chemins opérateur qualifiés (consentement, identité, contexte et readback) ; les transports génériques ne constituent plus un raccourci d'écriture.


- Renforcement complémentaire de la voie STN interne : `exchangeOperator` ne reçoit plus un callback arbitraire pouvant être vide ; il exige maintenant l'objet `Approval` revendiqué et le prédicat de contexte courant, puis appelle lui-même `requireCurrentForTransmit` après configuration adaptateur et avant STPX. Les chemins GMLAN et FlexFuel transmettent leur consentement et leur contexte physique/compte/véhicule.


## 2026-12-22 — conformance de la frontière UDS ELM et pont Windows

- Extension de la revue au transport ELM et au point d'entrée natif Windows. ELM possédait déjà une liste blanche lecture stricte ; ajout d'une matrice de régression couvrant les changements de session, reset, clear DTC, SecurityAccess, communication control, écritures DID/mémoire, routines, téléchargement/transfert, GMLAN write et contrôle DTC. Chaque refus doit arriver avant toute commande AT ou payload ECU.
- Le contrat `UdsPayloadTransport` documente maintenant explicitement que `exchange` générique est read-only et que `sendOnly` est réservé à TesterPresent supprimé.
- Le pont J2534 Windows n'acceptait déjà dans `SendOnly` que des services classés lecture par son validateur. La frontière est désormais plus étroite : uniquement `3E 80`, avec tests natifs couvrant `3E 00`, lectures, écritures et payloads vides. Cela évite qu'un client réseau authentifié utilise le mode sans réponse comme raccourci diagnostique ou de mutation.
- Aucun protocole OEM ni DID ajouté. Aucun changement de la voie d'écriture opérateur `exchangeRaw`, qui reste distincte et exige les deux confirmations explicites. Aucun ECU/adaptateur physique utilisé.


## 2026-12-22 — mémoire UDS réservée aux routes à portée vérifiée

- La revue croisée des transports a identifié que la forme UDS `23 ReadMemoryByAddress` était autorisée par la liste read-only commune, mais que STN et ISO-TP CAN bruts ne disposent pas du même mécanisme de portée VIN/adresse que le pont J2534.
- Ajout de `allowsUnscopedExchange` : les lectures DID/DTC restent possibles, mais `0x23` est refusé sur les transports sans admission mémoire dédiée. Le validateur de forme de base reste disponible au pont J2534, où le pilote Windows exige son profil mémoire courant et son VIN correspondant.
- STN et ISO-TP CAN appliquent désormais cette variante non scopée avant toute configuration adaptateur ou trame CAN. Les routes E39 dédiées `observeE39CalibrationRead` / `observeE39BootPartRead` restent distinctes et conservent leurs contrôles exacts de requête et de contexte.
- Tests ajoutés : la forme mémoire reste reconnue par le validateur de base, mais est refusée par la politique non scopée ; STN et ISO-TP prouvent le refus avant toute E/S. Aucun accès mémoire physique n'a été exécuté.


## 2026-12-22 — lot CDPT/1 natif : premier cycle écriture / relecture / restauration sur banc

- Extension du moteur C++ `CdptSession` du simulateur de banc : DID privé F1A0, scratchpad RAM volatile de deux octets, initialisé à 0000 et remis à zéro à la déconnexion/fermeture.
- Les PDU 22F1A0 et 2EF1A0xxxx sont admis uniquement sur l'adresse physique ECM et avec filtre ECM. Les adresses fonctionnelles/broadcast et TCM sont refusées. Aucune autre écriture UDS n'est ajoutée.
- Admission, état de faute et capacité de file sont vérifiés avant mutation. NO_DATA n'écrit pas ; BUS_ERROR refuse sans mutation. L'écriture n'est validée que par un acquittement de banc, puis par une nouvelle lecture indépendante.
- Tests natifs CDPT couvrent CAN 11/29 bits, lecture initiale, écriture 5AA5, acquittement, relecture, restauration 0000, relecture de restauration, refus des autres cibles et absence de mutation sous fautes.
- Tests du client DLL PassThru couvrent le même cycle sur les deux formats CAN, en passant par les appels PassThruWriteMsgs/ReadMsgs réels de la DLL virtuelle ; broadcast refusé.
- Documentation du protocole et limites mises à jour.
- Limite critique maintenue : CDPT/1 reste un émulateur synthétique de laboratoire, il ne charge pas de firmware OEM ou de l'émulateur ECU externe demandé dans l'issue #141. Le scénario valide l'intégration de transport virtuel PC, pas une écriture sur firmware cible. L'identifiant F1A0 ne doit jamais être repris comme DID GM.
- Tests ajoutés mais non exécutés dans cet environnement ; compilation C++/Windows et campagne CI attendues. Aucun véhicule, VCI physique ou calculateur n'a été connecté.


### Complément Android au lot CDPT/1 — parité de cycle de vie

- Le simulateur J2534 synthétique Kotlin utilisé par le bouton « premier essai » remet lui aussi F1A0 à 0000 à DISCONNECT/CLOSE, comme le moteur C++ PC. Une régression vérifie écriture, déconnexion, reconnexion, lecture indépendante à zéro.
- Le test de scénario Android existant continue de couvrir l'aller-retour 0000 → 5AA5 → 0000, avec acquittement, relecture et restauration.
- La DLL Windows virtuelle exerce le même cycle par l'ABI PassThru, en CAN 11 et 29 bits. Les réponses de lecture sont contrôlées comme PDUs de cinq octets (ID de quatre octets + payload de cinq octets).
- Révision de correction des fins de trame dans le test C++ de déconnexion et dans le test Kotlin de cycle de vie ; ces tests restent à exécuter par la CI.
- Références de commits du lot : `1a69fd2`, `26fcd09`, `09c761e`, `d01f243`, `8402c85`.


### Recette Qt TCP du premier essai CDPT/1

- Le test d'intégration Qt `widget_transport_tests` exerce maintenant la séquence complète au travers du vrai serveur TCP de banc : HELLO, OPEN, CONNECT, FILTER, lecture initiale, écriture 5AA5, acquittement, relecture, restauration 0000 et relecture finale.
- Il vérifie l'ordre exact des 16 réponses de commandes, sans raccourci direct vers `CdptSession`. Les tests C++ de cœur et la DLL PassThru complètent cette couverture sur les mêmes règles.
- Cette recette reste une simulation logicielle CDPT/1 et n'émule pas un firmware OEM chargé dans un boîtier externe.


### Garantie d'atomicité du premier essai sous saturation de file

- Revue croisée Kotlin/C++ : le moteur Kotlin vérifiait la capacité de file après avoir modifié le scratchpad. Un banc saturé pouvait donc changer la RAM alors que l'appelant recevait ERR_BUFFER_FULL sans acquittement.
- Correction : réserver la place de l'acquittement avant toute mutation, comme dans le moteur C++.
- Tests ajoutés sur Android et CDPT natif : remplir la file à 32 réponses, tenter une écriture, vider la file puis relire F1A0 ; la valeur doit rester 0000.
- Aucun scénario d'écriture n'est accepté sans possibilité d'acquitter et de relire son résultat.


### Correction de transparence IHM du bouton Android

- Vérification du raccordement réel dans `MainViewModel.runFirstWriteBench()` : le bouton Android appelle `FirstWriteBench.run()`, qui utilise directement `OwnerJ2534Simulator` en mémoire. Il n'ouvre pas le serveur TCP local et ne produit pas de capture réseau, contrairement à l'ancien texte d'aide FR/EN.
- Les libellés FR/EN sont corrigés pour annoncer précisément le banc synthétique en mémoire, le DID privé F1A0 et l'absence de TCP/J2534/véhicule/firmware OEM. L'interface ne présente donc plus ce scénario local comme une validation de l'émulateur externe.
- Le serveur TCP CDPT/1 natif et la DLL PassThru PC disposent désormais de leur propre scénario testé par CTest ; le bouton Android reste volontairement identifié comme simulation interne tant que l'interface du véritable émulateur externe n'est pas fournie.


### Non-régression des libellés de banc Android

- Test FR/EN ajouté pour empêcher le retour d'une description qui prétendrait utiliser un serveur TCP ou un firmware externe alors que le callback Android exécute le simulateur en mémoire.


### Résultat de la première CI du lot et correction AAPT FR

- Sur le SHA `c7fff33`, les tests unitaires Android ont terminé avec succès et la couverture des ressources FR/EN a réussi.
- La compilation des ressources Android a ensuite échoué dans `values-fr/strings.xml` sur les nouvelles chaînes du banc de premier essai (erreur AAPT « Invalid unicode escape sequence »). Le lint et les builds Android aval ont donc été bloqués par cette compilation, pas par un échec des tests unitaires.
- Le texte français a été simplifié pour éviter les séquences d'apostrophes typographiques/échappements problématiques. Correction poussée en `4553fef`.
- CI de la révision corrigée : run `51062366262`, en attente au moment de cette note. Aucun succès de compilation n'est revendiqué avant son résultat.


## CI failure analysis and repair — 22/12/2026

- Lecture des journaux de la validation complète sur le commit `01a955e` : les builds Windows, native ECU debug, Android discovery, ESP32, STM32, native USB et les paquets Linux amd64/arm64 étaient verts ; les jobs Android unit/lint et native-parser échouaient.
- Cause Android : la fonction `sendRawCanFrameWithStatus` utilisait `run { withContext { commandSessionMutex.withLock { ... }}}` mais ne fermait pas les deux portées externes. Le compilateur interprétait alors les méthodes suivantes comme locales, provoquant une cascade de symboles non résolus (`sendAtCommandInternal`, `sendAtCommand`) et des erreurs de types secondaires.
- Cause C++ : le test du catalogue de firmware construisait le champ JSON `target_commitish` avec des antislashs non échappés correctement dans le littéral C++ ; correction vers le littéral JSON exact `"target_commitish":"<sha>",`.
- Corrections ciblées appliquées avant toute nouvelle validation. Aucune règle d'accès ECU ou configuration Firebase modifiée.


- La correction de portée Kotlin ajoute la fermeture du bloc `run` autour de l'opération CAN ; le bloc `withContext(IO)` et le verrou de session restent tous deux bornés avant la déclaration des méthodes suivantes.
- Le littéral C++ du test catalogue produit désormais un JSON valide avec des guillemets échappés une seule fois.
- La révision de correction doit être revalidée par une nouvelle exécution complète de CI ; le run précédent était attaché au SHA antérieur et ne peut pas valider ces changements.


### Correction finale de portée Kotlin et parité CAN étendu

- La première correction de portée a révélé une accolade devenue surnuméraire après la fermeture correcte de `run { withContext { ... }}) : l'ancienne accolade de compensation, située après `sendAtCommandInternal`, fermait désormais prématurément la classe. Elle est supprimée ; toutes les méthodes qui suivent restent membres de `BluetoothObdManager`.
- Test Android supplémentaire du scénario F1A0 en CAN 29 bits / 500 kbit/s : filtre ECM étendu, lecture initiale, écriture 5AA5, acquittement, relecture, restauration 0000 et relecture finale ; les cibles fonctionnelle/broadcast et TCM sont refusées.
- La couverture du premier essai Android correspond désormais aux deux formats d'adressage classiques CAN 11/29 bits déjà exercés par le moteur C++ et la DLL PassThru Windows.
- Une nouvelle CI complète est nécessaire sur cette révision, car la précédente a mis en évidence cette accolade résiduelle.


### Non-régression de saturation via l'API PassThru Windows

- Le test de la DLL virtuelle Windows couvre maintenant le cas où les 32 emplacements de réception sont occupés : une tentative d'écriture F1A0 doit renvoyer `BufferFull` avec zéro message accepté.
- Après vidage explicite de la file via l'IOCTL de banc, une lecture indépendante doit encore retourner `0000`. La garantie d'atomicité est donc testée au niveau du moteur Kotlin, du moteur C++ et de l'ABI PassThru réellement appelée par le client Windows.
- Les deux formats CAN 11/29 bits sont parcourus par la boucle de test existante.


## Correction des échecs CI — Android et catalogue firmware — 22/12/2026

- Analyse des journaux du run GitHub Actions `51065747575` : le job Android échouait à la compilation, avant exécution des tests. Le test `ReadOnlyUdsPayloadPolicyTest` fermait sa classe trop tôt ; le nouveau cas de contrôle de portée mémoire se retrouvait hors classe et ne pouvait plus accéder à son helper `bytes()`. Le bloc de test est replacé dans la classe.
- Le lint/build diagnostique révélait aussi une collision de nom entre le banc J2534 en mémoire déjà raccordé au bouton de l'application et le nouveau banc TCP loopback. Le banc TCP reçoit un nom distinct (`FirstWriteLoopbackBench`) ; le scénario existant du bouton et ses tests restent inchangés.
- Les écrans FlexFuel transmettaient des champs de calibration et de référence fournisseur nullables à `stringResource`, qui attend des arguments non nuls. Les valeurs absentes sont maintenant affichées explicitement par un tiret, sans fabriquer de référence.
- `FunctionalTestsScreen` utilisait `fr` sans le définir. La langue est maintenant dérivée de la configuration Compose locale, ce qui aligne les libellés de résultat avec la langue active.
- Le test du catalogue Linux supposait à tort que deux chaînes de 40 caractères hexadécimaux minuscules différentes pouvaient être distinguées comme « bon/mauvais commit » alors qu'aucun commit de référence n'est fourni à la fonction. La règle testée est corrigée : rejet d'une longueur incorrecte et d'un SHA hexadécimal majuscule, tout en conservant la validation stricte du format 40 caractères minuscules.
- Ces corrections sont groupées dans un seul commit afin d'éviter une succession de déclenchements CI. Elles restent à valider par le run attaché au nouveau HEAD ; aucun résultat vert n'est revendiqué à ce stade.


## 2026-12-23 — conformance ReadMemoryByAddress et réparation du garde CI Android

- Le run CI `51071157617` a confirmé que le lint, les ressources FR/EN, les APK debug/instrumentation, Windows, les connecteurs ESP32/STM32, les paquets Linux (amd64/arm64/armhf), le parser natif et le replay J1979 passaient. Le job Android restait en échec car `ReadOnlyUdsPayloadPolicyTest.kt` n'avait pas son accolade finale de classe après l'édition précédente. La cause exacte est corrigée et la classe conserve désormais tous ses cas dans sa portée.
- La revue fonctionnelle de la même politique a révélé un défaut réel supplémentaire : `validReadMemoryShape` rejetait tout payload de moins de cinq octets, alors qu'un ALFID avec une longueur d'adresse d'un octet et une longueur de taille d'un octet produit un service `23` de quatre octets (SID + ALFID + adresse + taille). Le minimum est corrigé à quatre octets ; les longueurs déclarées restent bornées indépendamment à 1..4.
- La matrice de tests couvre maintenant les 16 combinaisons valides d'ALFID (largeur d'adresse et de taille de 1 à 4), vérifie qu'elles restent refusées par les transports non scopés, et rejette les largeurs nulles/supérieures à quatre, les payloads tronqués et les octets surnuméraires.
- Les chemins non scopés continuent de refuser intégralement le service `0x23`. Aucun changement d'autorisation d'écriture, de consentement, de transport opérateur, de DID FlexFuel ou de profil OEM. Aucun échange ECU physique.
- Les tests sont ajoutés pour la validation groupée CI ; ils ne sont pas déclarés passés avant le résultat du run attaché au nouveau HEAD.

- Contrôle final de la matrice ALFID : le cas de largeur 4+1 reste valide ; le cas de largeur 5+1 est utilisé pour le rejet hors plage. L'accolade fermante de la classe de test est explicitement présente. Cette correction est intégrée au même lot avant validation finale.

- Vérification d'intégration avant recette : le transport STN conserve son test de refus de `0x23` avant toute E/S adaptateur ; la politique commune est appelée par le pont J2534 avec portée mémoire dédiée. La nouvelle matrice vérifie les formes autorisées au niveau du contrat commun, sans ouvrir la voie mémoire des transports non scopés.


## 2026-12-23 — lot de cohérence transaction FlexFuel / frontière UDS générique

- Analyse des rapports JUnit CI : les transactions FlexFuel synthétiques qualifiées étaient toutes refusées parce que `execute()` appelait `requireCurrentForTransmit()` sans jamais consommer le consentement par `Approval.claimForOperation()`. Le claim atomique est maintenant effectué après validation du profil et des valeurs, mais avant la première lecture ECU. Une même approbation ne peut plus démarrer une seconde transaction ; un test dédié vérifie l'absence de seconde E/S.
- Le fixture de test UDS FlexFuel est maintenant qualifié sur son DID/service exact, comme le fixture GMLAN, afin que les scénarios de révocation et de restauration couvrent réellement les deux dialectes plutôt que d'être arrêtés prématurément par un profil volontairement incomplet.
- Les tests UDS génériques ont été réalignés sur la frontière physique actuelle : une `UdsAccessPolicy.verified` ne rend pas le transport ISO-TP générique inscriptible. Les demandes de changement de session, d'écriture DID et le TesterPresent non supprimé sont rejetés avant toute trame CAN ; les tests ne prétendent plus que l'allowlist seule constitue un chemin opérateur qualifié.
- Correction des attentes de trames de lecture DID : les DIDs 0x20A3 et 0x4D04 sont encodés sur deux octets (`22 20 A3`, `22 4D 04`), sans octet nul supplémentaire.
- Correction du fixture boot-part : le NRC terminal 0x31 est émis uniquement sur la première observation ; la seconde lecture synthétique retourne la valeur prévue par le scénario, permettant de tester la vérification avant/après sans incohérence du simulateur.
- Aucun élargissement de la politique d'écriture physique, aucun bypass ISO-TP, aucune modification Firebase. Aucun calculateur réel sollicité.
- Les tests sont intégrés au prochain passage CI groupé ; aucun résultat n'est présumé avant exécution.


## 2026-12-23 — Odomètre : résultat explicite même sans canal OBD standard

- Correction de l'entrée automatique dans l'onglet Odomètre : elle ne dépend plus de `readAvailable`. Cette dépendance empêchait précisément l'audit de démarrer lorsqu'aucun canal OBD standard n'était disponible, laissant l'écran sans rapport ni diagnostic exploitable.
- Le ViewModel possède déjà une branche de refus sans E/S : `MileageAuditEngine.unavailableStandardReading(...)` construit une ligne `DEMO`, `J2534` ou `NO_PHYSICAL_CONNECTION`, puis l'audit publie ce résultat. La branche ne lance ni PID ni session diagnostique. L'interface déclenche désormais aussi ce chemin.
- Le garde d'admission, les droits Premium, les jobs concurrents et les changements de contexte restent inchangés. Quand le canal devient disponible ou que la génération de connexion change, les dépendances de l'effet permettent une nouvelle tentative.
- Ajout d'une régression UI vérifiant que l'audit démarre sans canal standard et que le chemin indisponible ne lance aucun échange ECU. Les tests existants du moteur vérifient déjà les états DEMO / absence de connexion / pont J2534 et l'absence de valeur kilométrique.
- Aucun DID BCM/IPC supposé, aucune lecture exploratoire automatique, aucune écriture compteur, aucune donnée véhicule personnelle ajoutée.


## 2026-12-23 — distinction entre preuve carburant et preuve FlexFuel

- Revue du parcours physique SAE J1979 de la page **Tests fonctionnels** : le contrôle global `release:flex-fuel` utilisait `Snapshot.hasReportedFuelData`. Cette propriété est volontairement vraie dès qu'une correction carburant (PID 06/07/08/09) est rapportée, même si les PID FlexFuel 51/52 ne fournissent aucune donnée.
- Cela pouvait faire apparaître le contrôle global FlexFuel comme réussi sur la seule base des trims moteur. Les lignes détaillées restaient indépendantes, mais le statut global était trop permissif et ambigu.
- Correction complète du contrat : ajout de `Snapshot.hasReportedFlexFuelSignal`, vrai uniquement lorsqu'une teneur en éthanol PID 52 est réellement rapportée (y compris 0 %) ou lorsqu'un type de carburant PID 51 reconnu autre que `NONE` est rapporté. Les trims restent disponibles et évalués séparément ; ils ne suffisent plus à faire réussir le contrôle FlexFuel.
- Raccordement de `FunctionalTestsViewModel` à cette propriété pour le statut de la ligne globale. Aucun nouvel échange ECU n'est ajouté ; aucune commande d'écriture n'est introduite.
- Régression ajoutée : trims seuls = données carburant présentes mais aucun signal FlexFuel ; PID 52 à zéro = signal rapporté ; PID 51 code ETH = signal reconnu ; PID 51 code NONE = pas de preuve FlexFuel.
- Commits sur `chore/unified-ci` : `a64e34d334c920733f6e8c86cb64ca3d6b5d7706`, `6c038e911add5f962e990fc5697d8d4e289ae977`, `6d7840b55ccd30587e9e2f29b63f0974f2359a92`. Fichiers relus après écriture GitHub et présence du nouveau contrat vérifiée.
- Tests automatisés, compilation Android, CI, campagne groupée depuis **Tests fonctionnels** et essai physique non exécutés dans cette session. Aucun essai ECU, merge, release ou changement Firebase.


## 2026-12-23 — qualification stricte du type de carburant PID 51 dans le lot FlexFuel

- La revue croisée du relevé SAE Mode 01, du planificateur de la campagne release et des tests a révélé un second faux positif : tout code PID 51 différent de `NONE` (y compris essence ou méthanol) était considéré comme un indice FlexFuel.
- Correction du modèle : `FuelTypeReading.isEthanolBlend` n'accepte que les familles explicitement éthanol de la table SAE déjà présente : `ETH` (3), `BI_ETH` (11) et `HYB_ETH` (18). Les codes essence, méthanol, autres carburants, `NONE` et valeurs réservées/inconnues ne prouvent pas une capacité éthanol. Une lecture PID 52 valide, y compris 0 %, reste une preuve de mesure indépendante.
- Correction du planificateur `flexFuelSignalChecks` : la ligne PID 51 utilise maintenant cette qualification, pas le simple critère « non NONE ». Le détail de résultat inclut l'indicateur éthanol et est localisé EN/FR. Le statut global reste rattaché à `hasReportedFlexFuelSignal`; les trims seuls ne le valident pas.
- Régressions renforcées dans le module communication et la campagne fonctionnelle : trims seuls refusés ; PID 52 à 0 accepté comme mesure ; codes 1 (GAS) et 2 (METH) refusés ; 3 (ETH), 11 (BI_ETH) et 18 (HYB_ETH) acceptés ; code 0 (NONE) refusé ; campagne avec essence seule sans PID 52 ne passe aucun contrôle FlexFuel.
- Commits de ce complément : `1023d4d2b83800e81cd702b1dc81b36a412570c8`, `1901353ead67e361435cb25acbe486d6b83a0dba`, `025cd16b9201b43b9265840730efa555070c139e`, `8574974d8aaca61401f80e4db3459359009bd634`.
- Ces corrections sont intégrées sur la branche existante `chore/unified-ci` / PR #139. Aucun nouveau branchement, aucune écriture ECU, aucun changement Firebase. Tests automatisés et compilation non exécutés dans cette session ; leur exécution reste groupée avec la validation release.


- Complément de robustesse après revue Kotlin : le getter `isEthanolBlend` traite explicitement un mnemonic absent comme `false` sans déballage nullable. Commit : `5f5e48d8f67068d51ec0b8c1bab4eba867dbc456`.
- Dernier contrôle GitHub de ce commit : aucun workflow run ni statut CI retourné pour ce SHA ; cela ne vaut pas résultat de tests. La compilation et les tests restent à effectuer lors de la validation groupée.

- Régression UI complétée : la campagne vérifie aussi le détail FR/EN affiché pour essence seule (`ethanol blend=false`) et type éthanol (`true`). Commit : `167939cccfd0a689e9279b1cba6d992a69596a0c`.


## 2026-12-24 — identité physique visible dans le statut OBD FlexFuel

- Le panneau `FlexFuelObdParameterStatusPanel` affiche maintenant les éléments d'identité effectivement observés en lecture seule : famille ECU candidate, OS ID corroboré (ou tiret si absent) et état explicite de concordance VIN.
- Les trois libellés sont externalisés dans les ressources Android anglaises et françaises ; l'état VIN est localisé indépendamment. Cela évite de laisser l'utilisateur déduire l'identité à partir de la seule liste de prérequis bloquants.
- La famille ECU reste présentée comme une observation candidate, et l'OS ID n'est affiché que si le VIN physique, le profil sélectionné, la session et le répondant GMLAN sont corroborés par le code existant. Aucun identifiant manquant n'est extrapolé.
- Ajout d'un test de non-régression qui vérifie la présence des ressources dans les deux locales, leur raccordement au panneau et les gardes de corroboration VIN/session/répondant qui conditionnent l'affichage de l'OS ID.
- Commits de cette évolution : `a692164f2b6dbde8c316e3e7f74376e308273482` (panneau), `f2ccb400e08255ee90de3628fa62e3ead898b167` (EN), `ff9f90c860adb1f1eb47787d7b292a8a1d000797` (FR), `40f420a6df035842b42c9c8b7f2b85c1ef62b3db` (première version du test), `cff5cbf36053a23d8fc813e0d3fc03827f9b75b2` (test replacé dans la classe), `2d7e27aaacf5a3cde3c8b7cd5ee559fa4ac0d2a6` (format), `a60d919510f55f47c9587b1a6387de2669fd9304` (gardes de corroboration), `62a5d04c4e39a6b9c46b07445f2e9c55ca519bc8` (journal), `7a03250179622ba5a849d5d1fe891e68380ef64d` (mise à jour des références).
- **Validation non exécutée** : ni Gradle, ni tests unitaires, ni campagne groupée de tests fonctionnels, ni essai physique. Le test ajouté est une protection source/ressources, pas une preuve d'exécution.
- Le blocage OEM reste inchangé : aucune définition qualifiée du service ciblé E39/E39A, du paramètre exact, de la lecture indépendante, de la sauvegarde/restauration ou de la procédure de programmation n'est introduite. Aucun write ECU n'est déclenché.


## 2026-12-24 — consolidation des tests du statut FlexFuel

- Revue du lot précédent : les assertions de rendu d'identité avaient été placées dans le test générique de campagne. Elles sont maintenant regroupées dans `FlexFuelObdParameterStatusPanelTest`, le test dédié au panneau, et le doublon a été retiré de `FunctionalTestSuiteTest`.
- Le test dédié vérifie désormais les trois nouvelles ressources en anglais et français, leur raccordement au panneau, le filtrage E39/E39A, ainsi que les conditions physiques qui empêchent d'afficher un OS ID non corroboré : VIN physique concordant, absence d'échec GMLAN, capture présente et répondant identique.
- Correction des littéraux Kotlin du test de source : chaînes XML et famille ECU comparées avec des chaînes Kotlin correctement échappées.
- Commits de consolidation : `a7d3ea333034311ee63554286b7b14f57d1cf2d1` et `b7b209357f1f1f6d66c9c38616148fade6caa3bb` (correction des littéraux), `e22ef07d6230732ecacdcfb8f74c4a42c3d1c3e1` (test dédié), `78ed71a499bb447aa55376fc33f9c367c36b6177` (retrait du doublon).
- Contrôle statique via relecture GitHub : les trois clés existent exactement une fois dans chaque locale, le panneau les utilise, et les gardes de corroboration sont présentes.
- **Non exécuté** : compilation Kotlin/Android et tests Gradle. Le contrôle statique du contenu ne remplace pas leur exécution.


- Complément de couverture du même lot : le test dédié inclut maintenant aussi la ressource du blocage de sécurité du premier write et vérifie que l'identité candidate ne vient pas d'une simulation, que le VIN de capture correspond au véhicule sélectionné et que l'OS ID est lié au même répondant physique. Commit test : `a704532d818bc1efba1b5d08a038d5a81601d679`.


- Clarification IHM EN/FR : la famille est explicitement qualifiée de **candidate**, tandis que l'OS ID est présenté comme **corroboré**. Le texte ne confond donc plus un nom de contrôleur observé avec une identification OEM qualifiée. Ressources : `73187dbf764ae19de4376f9dc271136cf77d6877` (EN), `e5b0a60f746a3d93b1129d7ab2dc99eb216c7bd6` (FR).
- La couverture du test dédié a été étendue aux formulations candidate/corroborated et aux ressources de tous les blocages ; corrections de placement et de littéraux Kotlin effectuées après relecture. Commits de test successifs : `a704532d818bc1efba1b5d08a038d5a81601d679`, `6b53b5b877a13b252d8acf1a6e2b5e3ae5bfaefb`, `00c52a63cee7f5da8741163c348b999a2ec2b487`, `5175a6ab8ac4597f327147fb9e32f1b6f0ab730d`, `9c0069047a27da001241fa8432450ba091f152ed`.
- Contrôle statique final à refaire après cette dernière correction ; aucun test Gradle n'est déclaré exécuté.


## 2026-12-24 — alignement identité FlexFuel entre plan documentaire et transaction physique

- Revue croisée de `FlexFuelObdParameterPlan.Evidence` et de `FlexFuelObdParameterTransaction.Definition` : le plan documentaire pouvait atteindre `READY_FOR_QUALIFIED_REVIEW` avec famille ECU, OSID et VIN, alors que le moteur transactionnel compare aussi la référence matérielle, le Calibration ID et le CVN. Le feu vert documentaire était donc moins strict que l'empreinte réellement utilisée avant écriture.
- Le modèle `Evidence` porte maintenant `hardwarePartNumber`, `calibrationId` et `calibrationVerificationNumber`. Les trois valeurs doivent être présentes et non blanches pour que l'identité soit considérée complète ; sinon le plan retourne `MISSING_ECU_IDENTITY`.
- Les tests du plan couvrent les trois champs absents et les valeurs blanches, en plus de conserver les scénarios existants E39/E39A, LFX, OSID et VIN. Le helper de test représente désormais une empreinte complète.
- Le document `FLEXFUEL_FIRST_PHYSICAL_WRITE_BLOCKER.md` décrit la même empreinte physique complète et explicite la parité obligatoire entre plan documentaire et moteur transactionnel.
- Commits sur `chore/unified-ci` : `f86d8ff3cfcda71fe27c7299259746db39906c81` (contrat), `d6759ee070b4aa38eea870e60c8175e54cb80faa` (tests), `ac88e63897cf164190093cecd6243601e79ec3c2` (blocage/documentation).
- Aucun profil OEM, DID FlexFuel ou service d'écriture n'a été inventé ou ajouté. Aucun échange ECU physique, aucune modification Firebase, aucun merge.
- Validation d'exécution non réalisée : Gradle et les tests automatisés n'ont pas été lancés dans cette session. Les régressions sont ajoutées au prochain passage groupé de validation.


- Complément de non-régression transactionnelle du même lot : le test de dérive d'identité pendant la relecture post-écriture couvre maintenant OSID, Hardware Part Number, Calibration ID, VIN et famille ECU. Toute dérive de ces champs rend la relecture non concluante ; le CVN reste volontairement traité à part, car il peut légitimement évoluer après une modification de calibration, comme couvert par le test existant. Commit : `229d1c00aa2e5dae953a4109126eefd8f0324665`.
- Relecture du modèle `UdsEcuIdentity` sur la branche : les noms de propriétés utilisés par les nouveaux tests correspondent bien au modèle (`controllerFamily`, `hardwarePartNumber`, `operatingSystemId`, `calibrationId`, `calibrationVerificationNumber`, `vin`). Compilation et exécution des tests toujours non réalisées.


- Durcissement de la même empreinte : les champs Hardware Part Number, Calibration ID et CVN doivent maintenant être canoniques (non vides, sans espaces parasites en bordure), car la comparaison transactionnelle est exacte et ne normalise pas ces identifiants. Tests négatifs ajoutés pour les valeurs préfixées/suffixées d'espaces. Commits : `f33a63beaf11e993e63089cbdce62e0aabda0014` (contrat), `72b417bfbdf65548e87bd1dd6e6af5616ef5f80c` (tests).


- État CI observé après les derniers commits : le run PR `51555003272` a été annulé sur ses jobs Android/Windows/natifs/unitaires (connecteurs ignorés), et aucun run n'est encore associé au dernier commit documentaire `e55f470b1c2cf3ba33c1b1aed8650dbe77461b46`. Aucun résultat vert n'est revendiqué ; la validation doit être relancée en un seul passage groupé une fois le lot stabilisé.


## 2026-12-24 — parité stricte du fingerprint physique FlexFuel

- Revue de sécurité du contrat de qualification et de la définition de transaction : le plan normalisait la casse de la famille ECU et les espaces de l'OS ID, tandis que `Definition` exigeait les valeurs exactes. Un candidat pouvait donc obtenir un statut documentaire plus favorable qu'il ne pouvait satisfaire le profil transactionnel.
- Le plan n'effectue plus cette normalisation pour les champs physiques : famille exacte `E39`/`E39A`, OS ID exact sur huit chiffres non nul. Le RPO moteur conserve sa comparaison insensible à la casse/aux espaces, car il s'agit d'une métadonnée de sélection et non d'un token du fingerprint transport.
- Le moteur transactionnel impose maintenant des tokens non vides et canoniques (sans espaces en bordure) pour Hardware Part Number, Calibration ID et CVN. Les règles exactes de famille, OS ID et VIN restent également appliquées à la construction de la définition.
- Tests ajoutés : plan refusant famille en minuscules/espaces et OS ID entouré d'espaces ; définition transactionnelle refusant tokens matériels/calibration manquants, blancs ou paddés, famille non canonique, OS ID invalide et VIN de longueur incorrecte. Les fixtures valides restent acceptées.
- Commits : `3607cb57a68bc39910d0b9dfc8d50d1b494af9c3` (validation de la définition), `79c2cbca61894f3d9eed49aff7334b6093d321c9` (tests tokens), `5797ced04e8fc766a399b4ad2ec49fe0094dc087` (plan strict), `5a388153041a55a0b4015840fb0512c9ab061872` (tests plan), `912d116472c620820d14cbd17b324724b74ade25` (tests famille/OS/VIN), `1614ffc13573aa75491cadb97236595239709d72` (document blocage).
- Le CVN est comparé à l'identité initiale avant écriture ; après écriture, le contrôle d'endpoint permet son évolution éventuelle tout en exigeant VIN, famille, hardware, OS ID et Calibration ID identiques. Ce comportement est couvert par le test existant `changedCvnAfterWriteDoesNotInvalidateOtherwiseIdenticalEndpoint`.
- Aucun DID, profil OEM, service d'écriture ou valeur FlexFuel n'a été inventé. Aucune écriture physique, aucun changement Firebase, aucun merge. Les tests restent à exécuter en validation groupée ; aucun résultat Gradle/CI n'est revendiqué.


- Relecture Kotlin finale du constructeur transactionnel : la validation canonique des trois tokens a été rendue autonome dans le bloc `init` (sans référence de fonction vers un membre englobant), pour éviter toute ambiguïté de résolution d'un membre privé depuis la classe imbriquée. Commit : `d00e5ba4bdca936d8dd46130ee6ff39e5d74244c`.
- Relecture GitHub après écriture : les six fichiers du lot sont présents sur `chore/unified-ci`, avec les deux tests de parité et les deux documents mis à jour. Aucun workflow CI n'est encore retourné pour le dernier commit ; compilation et tests restent non exécutés.

## 2026-12-24 — lot complet : détail des preuves physiques FlexFuel manquantes

- Le panneau de qualification affichait un seul blocage générique pour l'identité ECU, alors que le plan exige six éléments distincts. Ajout de `IdentityField` et de `missingIdentityFields()` dans le plan : famille E39/E39A, OS ID huit chiffres, corroboration VIN, Hardware Part Number, Calibration ID et CVN sont maintenant listés séparément et dans un ordre stable.
- Le calcul de `MISSING_ECU_IDENTITY` réutilise cette liste structurée, afin que le détail UI et la décision du plan partagent exactement les mêmes règles.
- Le panneau FlexFuel affiche chaque champ absent. Les sept nouveaux libellés sont localisés EN/FR et les tests source du panneau vérifient leur raccordement et leur présence dans les bons fichiers de ressources.
- Ajout de tests unitaires du plan : identité complète sans champ manquant, six champs absents simultanément, Hardware Part Number blanc et OS ID non canonique.
- Revue de la provenance : le panneau actuel ne possède pas encore une capture UDS unique et immuable réunissant famille, OS ID, Hardware Part Number, Calibration ID, CVN, VIN et répondant physique. Les valeurs d'autres écrans/captures ne sont pas fusionnées artificiellement. Ce manque est décrit dans le document de blocage et reste visible à l'utilisateur.
- Aucun DID ni service OEM inventé, aucune écriture physique, aucun changement Firebase, aucun merge. Validation Gradle/CI non exécutée dans ce lot ; aucun test n'est déclaré passé.

- Finition UI du lot : suppression du message générique d'identité lorsqu'il ferait doublon avec la liste détaillée ; le garde générique reste disponible pour un mauvais millésime ou RPO. Test source ajouté pour cette règle. Relecture des assertions Kotlin de ressources corrigée. Le run GitHub Actions interrogé sur le HEAD `fe6e6a426b2ce2d35b050a364f0a40c25e7eee3c` ne retourne aucun workflow ; tests Gradle et compilation non exécutés.

- Dernier durcissement du lot : les trois champs Hardware Part Number / Calibration ID / CVN sont explicitement transmis comme absents par le panneau tant qu'aucune capture `ProfiledUdsReadSession` complète n'est raccordée. Le test du panneau empêche leur remplacement par des valeurs Mode 09 ou d'un autre écran. Cela rend la cause du blocage déterministe au lieu de dépendre de valeurs par défaut implicites.

- État CI réactualisé après les derniers commits du lot : run PR `51593515615` créé pour le HEAD de la branche, job `verify-revision` encore en file d'attente au dernier contrôle. Il ne s'agit pas d'un résultat vert ; attendre la fin du pipeline groupé avant de conclure sur compilation/tests.

- Résultat ultérieur du run `51593515615` : `verify-revision` a terminé avec succès, mais les jobs Android unit-tests, Windows et plusieurs connecteurs ont été annulés pendant les mises à jour successives de la branche. Les jobs natifs ECU / STM32 / USB étaient encore en cours au dernier relevé. Le HEAD documentaire courant n'a pas de nouveau run associé. Aucun résultat de compilation Android ni de tests unitaires n'est donc revendiqué pour ce lot.

## 2026-12-24 — lot de raccordement UDS profilé / fingerprint FlexFuel

- `ProfiledUdsReadSession` expose maintenant `identityCapture`, un fingerprint immuable assemblé après lecture des six champs d'identité au cours de la même session et après validation par le profil.
- La capture conserve le profil, module, génération, plage d'années, RPO, CAN request/response, VIN validé, référence documentaire et identité ECU décodée.
- `ProfiledUdsModuleInventory.Result` retourne cette capture à côté de l'identité read-only, sans accorder de qualification matérielle ou d'autorisation de programmation.
- `FlexFuelObdParameterPlan.evidenceFromProfiledUdsCapture` transforme cette capture en preuves FlexFuel seulement pour ECM / Gen5 / 2012 / LFX / E39 ou E39A, OS ID à huit chiffres, six champs concordants et VIN du véhicule sélectionné. Il rejette simulation déclarée, autre module, mauvais millésime/moteur, VIN divergent et champs incomplets.
- Tests ajoutés : propagation des identifiants CAN et des champs au sein de la capture d'inventaire ; adaptation positive ; refus de simulation, TCM, VIN divergent, 2013, LLT et tokens incomplets/non canoniques.
- La limite de transport est explicitée : `physicalSessionConfirmed` doit provenir d'une preuve d'origine physique externe au modèle de capture. Le modèle ne prétend pas, à lui seul, distinguer transport physique, replay ou simulation.
- Le panneau FlexFuel n'est pas encore relié à un appelant de cet inventaire profilé ; les valeurs restent donc absentes dans l'UI. Aucun DID OEM FlexFuel n'est inventé et aucune écriture n'est activée.
- Tests Gradle locaux non exécutés. CI groupée à contrôler après stabilisation du lot.
- Compatibilité de l'API d'inventaire préservée : `identityCapture` est ajouté en fin de résultat pour ne pas déplacer les composants positionnels existants ; les tests vérifient qu'aucune capture n'est exposée pour un profil absent, invalide ou un ECU sans réponse.


## 2026-12-24 — audit de fermeture du raccordement UDS profilé

- Parcours vérifié sur la branche : `CalibrationViewModel.readUdsDid` utilise une session UDS générique avec un DID saisi ; `BluetoothObdManager` expose les profils de transport, mais pas de registre de définitions OEM des six DID d'identité pour ECM E39/E39A 2012 LFX.
- Les occurrences de `DocumentedUdsReadProfile` disponibles sont le contrat diagnostic et des fixtures de tests ; aucune collection de profils de production n'est enregistrée. L'inventaire profilé ne peut donc pas encore être lancé honnêtement depuis l'application.
- Le raccordement ne sera pas fabriqué à partir d'une simple liste de CAN IDs ou de valeurs Mode 09 : cela mélangerait des acquisitions et transformerait une capacité de transport en preuve d'identité ECU.
- Document de blocage complété avec les constats de code, l'impact sur l'UI et les étapes nécessaires à une intégration réellement physique. `physicalSessionConfirmed` reste une assertion explicite du futur appelant et ne doit pas être forcée à vrai sans preuve de provenance du transport.
- Aucun profil OEM, DID, VIN, OSID ou service d'écriture inventé ; aucune modification Firebase ; aucune écriture physique. Validation Gradle/CI toujours à faire en passage groupé, aucun test déclaré passé.

## 2026-12-24 — lot complet : admission stricte de lecture des candidats FlexFuel VAT

- La condition d'accès à la lecture des candidats VAT était intégralement enfouie dans `CalibrationViewModel` et ne disposait pas d'une matrice de tests unitaires directe. Extraction vers `FlexFuelVatCandidateReadPolicy` : la règle de production et les tests partagent maintenant un unique prédicat pur.
- Le garde conserve toutes les exigences précédentes : Camaro Gen5 2012 LFX, Camaro physique correspondant, absence de mode démo/simulation, VIN Mode 09 attribué au répondant ECM et concordant, OSID GMLAN attendu `12648907`, VIN GMLAN identique, répondant `7E8`, absence d'échec GMLAN et profil de transport CAN standard 33 disponible.
- La méthode ViewModel construit explicitement l'observation GMLAN depuis la capture courante ; aucune valeur n'est récupérée d'un autre écran ou d'une ancienne capture. Le prédicat ne crée pas de transport et n'envoie aucune trame.
- Tests ajoutés : admission positive ; rejet année/moteur ; rejet démo/simulation/contexte véhicule ; rejet VIN Mode 09 absent ou divergent ; rejet GMLAN absent/en échec/OSID incorrect/VIN incorrect/répondant incorrect ; rejet des profils de transport absents ou différents.
- Ce lot ne modifie pas les opérations de lecture elles-mêmes, n'autorise aucune écriture et ne change pas le statut du blocage OEM FlexFuel. Les tests Gradle et la CI restent à exécuter en validation groupée ; aucun résultat vert n'est revendiqué.

## 2026-12-24 — durcissement de l'annulation du balayage VAT

- Ajout de deux tests de séquencement à `GmlanFlexFuelCandidateReadTest` : annulation entre les deux DIDs candidats et annulation pendant les lectures mémoire bornées.
- Les tests vérifient qu'aucune requête suivante n'est émise après invalidation du contexte, et qu'aucune seconde adresse mémoire de la liste autorisée ne part après l'annulation.
- Le comportement testé est celui du chemin commun ELM/STN/J2534 via `UdsClient` : l'acquisition propage `CancellationException` ; le gestionnaire de transport retire la session et ne présente pas un rapport incomplet comme une qualification terminée.
- Validation CI du commit exact contenant ces nouveaux tests non encore disponible ; les tests ne sont pas déclarés passés. La validation groupée précédemment déclenchée est suivie séparément et ne couvre pas automatiquement les commits postérieurs à son SHA.


## 2026-12-25 — lot fonctionnel : export local des preuves VAT

- Ajout de `FlexFuelVatCandidateCsv`, sérialiseur CSV qui conserve VIN, OSID, horodatage, identifiants CAN, protocole, requêtes/réponses TX/RX, statuts, données DID brutes, observations mémoire et lectures Boot Part avant/après.
- Les champs sont échappés au format CSV (guillemets doublés, retours de ligne neutralisés) ; les valeurs brutes restent textuelles et ne reçoivent aucune interprétation FlexFuel/calibration non démontrée.
- Ajout dans l'audit d'identité d'une action de copie CSV, directement sur le rapport associé au VIN sélectionné. Aucun envoi réseau, aucune persistance distante et aucun changement de permission ECU.
- Le rapport historique reste exportable même après déconnexion ; le bouton est présenté avec le rapport conservé, pas uniquement pendant une session physique active.
- Aucun test exécuté conformément à la consigne : aucun test avant le jalon 2.1.2 sans demande expresse. Aucun accès Firebase et aucune écriture ECU.


## 2026-12-25 — extension du lot VAT : export partageable et qualification explicite

- Le rapport CSV inclut maintenant une ligne de synthèse de qualification : statut d'identité finale, stabilité/changement du Boot Part, comparaison documentaire à la référence, et indicateurs explicites `permits_writing=false` / `parameter_semantics_verified=false`.
- Les lignes mémoire conservent séparément la largeur de lecture et la valeur brute ; aucune unité ou signification fonctionnelle n'est ajoutée.
- Ajout d'une action Android de partage natif du CSV (ACTION_SEND, type `text/csv`) en complément de la copie presse-papiers. L'utilisateur peut transmettre le rapport vers une application locale de son choix sans que CamaroDiag l'envoie lui-même.
- Libellés anglais/français externalisés dans les ressources dédiées.
- Aucun test, build ou CI lancé. Aucun accès Firebase, aucune écriture ECU et aucune autorisation de programmation ajoutée.


## 2026-12-25 — finition du parcours d'export VAT

- Le partage Android natif et la copie presse-papiers disposent maintenant de libellés FR/EN dédiés ; la copie affiche un retour utilisateur local.
- Le CSV expose explicitement la projection documentaire issue du BIN de référence pour 20A3 uniquement lorsque les conditions strictes de `referenceSourceRange` sont satisfaites. La ligne est marquée `REFERENCE_HYPOTHESIS`, ou `UNAVAILABLE`, et précise que l'unité reste inconnue, qu'il ne s'agit pas d'une mesure carburant en direct et que cela n'autorise aucune écriture.
- Les requêtes sont normalisées sans séparateurs dans les champs hexadécimaux. Les données restent locales jusqu'à une action explicite de copie ou de partage Android par l'utilisateur.
- Aucun test, build ou CI lancé conformément à la consigne pré-2.1.2.


## 2026-12-25 — export fichier CSV via sélecteur Android

- Ajout d'un enregistrement natif du rapport VAT au moyen du sélecteur de destination Android (`CreateDocument`, MIME `text/csv`). L'utilisateur choisit lui-même l'emplacement et le nom du fichier ; aucune permission de stockage globale n'est requise.
- Le contenu exporté est figé au lancement du sélecteur pour éviter qu'un changement de rapport pendant le dialogue n'exporte une autre acquisition. L'annulation ne crée aucun fichier ; l'échec d'ouverture/écriture et la réussite produisent un retour local distinct.
- Le flux d'export comprend désormais trois actions explicites : copie presse-papiers, partage Android, enregistrement du fichier. Les trois partent du rapport historique correspondant au VIN affiché.
- Aucun test, build ou CI lancé. Aucun accès Firebase, aucune donnée envoyée automatiquement et aucune écriture ECU.


## 2026-12-25 — cohérence des identifiants CAN dans le CSV

- Tous les identifiants CAN source/destination sont désormais exportés au même format hexadécimal explicite (`0x...`) dans chaque ligne du rapport, au lieu de mélanger hexadécimal et décimal selon la catégorie d'observation.
- Aucun test/build/CI lancé.


## 2026-12-25 — fiabilisation de l’export local des preuves VAT

- L’export CSV ajoute maintenant un BOM UTF-8 pour améliorer la détection de l’encodage par les tableurs et préserver les accents dans les détails exportés.
- Le bouton de copie ne signale plus un succès lorsque le service presse-papiers Android est indisponible : le résultat de l’opération est vérifié et un message d’échec localisé EN/FR est affiché.
- Les parcours Enregistrer et Partager restent inchangés ; aucune donnée n’est envoyée automatiquement. L’export demeure déclenché par l’utilisateur depuis le rapport historique correspondant au VIN sélectionné.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/res/values/flexfuel_identity_audit_strings.xml`, `app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml`.
- Aucune lecture ECU, écriture ECU, modification Firebase, compilation, build, test ou CI n’a été effectuée.
- Prochaine étape : poursuivre l’intégration FlexFuel 2.1.2 en séparant plus explicitement dans l’interface les observations brutes, les rapprochements documentaires et les critères encore non qualifiés ; ne pas présenter une hypothèse VAT comme un paramètre activable.


- Complément export : l’ouverture de la feuille de partage Android est maintenant protégée ; si aucune activité de partage ne peut être ouverte, l’utilisateur reçoit un retour explicite au lieu d’une fermeture inattendue. La documentation du CSV décrit désormais précisément un export cité/perte zéro, sans prétendre neutraliser les formules de tableur.
- Fichiers complémentaires : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/main/res/values/flexfuel_identity_audit_strings.xml`, `app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml`.

## 2026-12-25 — séparation visuelle des observations VAT et des rapprochements documentaires

- Le panneau d'audit VAT distingue maintenant visuellement les données d'identité et observations capturées, les réponses ECU brutes et le rapprochement documentaire issu du BIN.
- Les trois intitulés sont localisés EN/FR. Le libellé documentaire précise qu'il ne s'agit pas d'une mesure en direct ; les observations brutes restent présentées comme des réponses du calculateur.
- Le changement ne modifie ni les lectures, ni les critères d'admission, ni les valeurs exportées, ni les permissions. Aucune sémantique FlexFuel ou calibration n'est déduite des observations.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/res/values/flexfuel_identity_audit_strings.xml`, `app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml`.
- Aucun test, build, compilation, CI, accès Firebase ou échange ECU effectué.
- Suite : poursuivre le raccordement des captures d'identité UDS profilées à l'interface uniquement lorsqu'un profil de production documenté et une provenance de transport physique vérifiable sont disponibles ; ne pas fabriquer de profil/DID pour débloquer artificiellement l'écran.

## 2026-12-25 — conservation du CSV pendant le sélecteur de destination Android

- Correction d'un défaut de cycle de vie dans l'export VAT : le contenu CSV en attente était mémorisé avec une clé liée au VIN sélectionné. Si l'utilisateur changeait de véhicule pendant que le sélecteur Android était ouvert, Compose réinitialisait cette valeur et le retour du sélecteur pouvait ne rien enregistrer.
- La capture CSV reste maintenant mémorisée indépendamment du VIN courant jusqu'au retour du sélecteur. Le contenu demeure celui figé au clic sur « Enregistrer » ; un changement de sélection ne peut ni le remplacer par un autre rapport ni l'effacer avant l'écriture.
- Aucun changement de lecture ECU, de qualification, de permission, de protocole ou de stockage distant. Aucun test, build, compilation ou CI lancé.

## 2026-12-25 — gestion de l'indisponibilité du sélecteur Android CSV

- Le lancement du sélecteur « Enregistrer » est maintenant protégé comme les parcours Copier et Partager. Si aucune activité système ne peut ouvrir le contrat de création de document, le CSV en attente est libéré et l'utilisateur reçoit le message d'échec localisé déjà prévu.
- Cela évite un bouton sans retour utilisateur et évite de conserver un ancien export en mémoire après l'échec d'ouverture. Le succès et l'annulation du sélecteur conservent leur comportement existant.
- Aucun test, build, compilation ou CI lancé ; aucune communication ECU, écriture, permission supplémentaire ou modification Firebase.

## 2026-12-25 — traçabilité de la projection documentaire dans le CSV VAT

- La ligne `reference_bin_projection` ne fabrique plus la requête `2220A3` et ne laisse plus la réponse vide : elle reprend maintenant les octets TX/RX de l'observation DID 0x20A3 réellement conservée dans le rapport.
- La projection reste séparée de la ligne DID brute et garde son statut `REFERENCE_HYPOTHESIS` / `UNAVAILABLE`. Le détail indique explicitement qu'elle est dérivée de la réponse DID capturée, sans unité confirmée, sans mesure carburant directe et sans autorisation d'écriture.
- Aucun protocole ni échange ECU modifié. Aucun test, build, compilation ou CI lancé.

## 2026-12-25 — retour explicite si le CSV en attente est perdu au retour du sélecteur

- Le callback du sélecteur Android affichait auparavant un résultat uniquement lorsque l'URI et le snapshot CSV étaient tous deux présents. Si Android retournait une destination après une recréation de l'écran ayant perdu l'état mémoire, aucune écriture n'avait lieu et aucun message n'était affiché.
- Le callback traite maintenant toute URI retournée comme une tentative d'enregistrement : absence de snapshot, flux impossible à ouvrir ou écriture en échec déclenchent le message localisé d'échec. L'annulation (URI nulle) reste silencieuse.
- Aucun changement de format CSV, d'acquisition, de qualification ou de protocole. Aucun test, build, compilation ou CI lancé.

## 2026-12-25 — précision du blocage d'intégration UDS profilée

- Relecture statique de `BluetoothObdManager.withSelectedUdsReadSession`, `ProfiledUdsModuleInventory.scan` et `ProfiledUdsReadSession.open` : la réservation Android remet déjà un `UdsClient` issu des routes J2534/STN/ELM, tandis que l'inventaire profilé ouvre aujourd'hui sa propre pile depuis un `RawCanFrameTransport`. Un raccordement direct serait donc incorrect s'il ouvrait une deuxième session ou contournait le verrou/epoch.
- Le blocage dédié précise maintenant le contrat d'intégration à respecter et maintient l'absence de profil OEM de production comme prérequis distinct. Aucun DID ni profil inventé, aucun nouveau bouton ou statut de qualification exposé.
- Aucun test, build, compilation, CI ou échange ECU effectué.

## 2026-12-25 — état explicite lorsque la projection VAT est indisponible

- Le panneau affichait le titre « rapprochement documentaire » sans contenu lorsque la projection 20A3 ne pouvait pas être calculée, sauf dans un seul cas particulier de référence C0 différente. L'absence pouvait être interprétée comme un oubli d'affichage.
- Le panneau affiche maintenant soit l'intervalle documentaire disponible, soit un état neutre indiquant qu'aucune projection n'est calculable et renvoyant aux observations ECU brutes. Le message ne prétend pas attribuer une cause unique lorsque plusieurs critères peuvent manquer.
- Le libellé spécifique limité au cas C0 a été remplacé par le message générique ; ressources EN/FR alignées. Aucune valeur ni règle d'acquisition/qualification modifiée.
- Aucun test, build, compilation, CI ou échange ECU lancé.

## 2026-12-25 — alignement de la documentation FlexFuel sur le jalon de validation 2.1.2

- Les guides LFX 2012 EN/FR indiquaient que compilation et essais physiques étaient « en attente sur la PR », ce qui pouvait laisser entendre une validation intermédiaire à effectuer.
- Les deux versions précisent maintenant que compilation, contrôles automatisés et validation physique sont regroupés au jalon de release 2.1.2, conformément au mode de développement demandé. Les limites fonctionnelles et l'absence de preuve d'activation FlexFuel restent inchangées.
- Aucun test, build, compilation, CI ou échange ECU lancé.


## 2026-12-25 — blocage formalisé du raccordement UDS profilé Android

- Relecture des contrats réellement présents dans `diagnostic/ReadOnlyUdsDiagnostics.kt`, `diagnostic/ProfiledUdsModuleInventory.kt` et `communication/BluetoothObdManager.kt`.
- Confirmation : `ProfiledUdsReadSession.open` consomme des trames CAN brutes via `RawCanFrameTransport`, tandis que la session Android réservée remet un `UdsClient` sur `UdsPayloadTransport`. Le STN réalise ISO-TP dans son firmware via STPX et n’expose pas les trames brutes.
- Création de `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md` : comportement actuel, incompatibilité précise, éléments manquants, risques d’un transport parallèle et solution proposée par client UDS profilé sur PDU complet, appelé à l’intérieur de la session Android réservée.
- Le document maintient les gardes mutex/epoch/restauration, l’attribution physique, l’usage de `observeRead` pour les observations et l’exigence d’un profil OEM sourcé. Aucun DID ou profil OEM inventé.
- Commit : `516b04c1b3a43328a7d18b95e84b13704e0b572e`.
- Aucun test, build, compilation, CI, échange ECU, accès Firebase ou écriture ECU.
- Suite concrète : implémenter le client UDS en lecture seule sur `UdsPayloadTransport` et factoriser la validation d’identité sans ouvrir de transport parallèle, puis raccorder le callback à la session Android réservée.


## 2026-12-25 — raccordement du client UDS profilé au transport Android réservé

- `UdsReadOnlyClient` accepte désormais `UdsPayloadTransport` et conserve le constructeur `RawCanFrameTransport` via `IsoTpUdsPayloadTransport`.
- `ProfiledUdsReadSession.open` ajoute une surcharge PDU complet. Elle refuse le transport si les CAN IDs physiques request/response ou le format standard/étendu ne correspondent pas exactement au profil, avant tout échange ECU.
- `UdsClient.readOnlyPayloadTransport` expose le transport de lecture de la session pour le raccordement inter-module ; aucun service d'écriture n'est ajouté au client profilé.
- `BluetoothObdManager.withSelectedProfiledUdsReadSession` ouvre la capture profilée à l'intérieur de `withSelectedUdsReadSession`, en réutilisant le verrou de commande, l'epoch et les mécanismes de restauration STN/J2534/ELM existants. Aucun transport parallèle n'est créé.
- Fichiers modifiés : `diagnostic/.../ReadOnlyUdsDiagnostics.kt`, `diagnostic/.../UdsClient.kt`, `communication/.../BluetoothObdManager.kt`.
- L'interface FlexFuel n'appelle pas encore cette API : aucun profil OEM de production sourcé n'est disponible pour autoriser une sélection. Le document `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md` a été actualisé pour distinguer le blocage de contrat désormais levé du blocage documentaire restant.
- Aucun test, build, compilation, CI, lecture ECU, écriture ECU ou accès Firebase effectué.
- Suite concrète : examiner les profils documentaires réellement présents et vérifier si un profil ECM 2012–2015 LFX admissible existe ; si aucun, conserver l'état non qualifié sans créer de DID.


- Renforcement du cloisonnement inter-module : le gestionnaire transmet désormais le `UdsClient` de la session réservée à `ProfiledUdsReadSession.open(client, ...)`, et non le transport PDU sous-jacent. L'allowlist `readDids` de la session reste donc appliquée par `UdsClient.readDataByIdentifier`; la vue de transport précédemment envisagée a été retirée pour ne pas exposer une interface d'échange plus générale.
- Recherche statique des constructions de `DocumentedUdsReadProfile` : seuls les profils synthétiques des sources de tests ont été trouvés ; aucun profil ECM de production documenté n'est présent dans le dépôt. Aucun test exécuté.


## 2026-12-25 — précontrôle du profil avant réservation du transport UDS

- `BluetoothObdManager.withSelectedProfiledUdsReadSession` valide maintenant le timeout, la famille de protocoles et la cohérence `extendedCanId`/protocole avant de réserver le connecteur.
- Les contraintes complètes du profil (année/génération/RPO, VIN sélectionné et VIN documentaire, identifiants non-placeholder, endpoint, six champs d'identité, inclusion de chaque DID dans l'allowlist et référence traçable) sont évaluées avant toute négociation STN/J2534/ELM. Un profil invalide échoue donc sans configurer l'adaptateur ni déclencher de requête ECU.
- La vérification des métadonnées physiques du client réservé reste dans `ProfiledUdsReadSession.open`, avant la première lecture d'identité. Le callback conserve la même session réservée et son allowlist.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Aucun profil ECM LFX de production n'a été ajouté ; aucune UI n'appelle encore ce parcours tant qu'une source OEM exploitable n'est pas disponible. Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


- Nettoyage du document de blocage : retrait des anciens prérequis désormais réalisés (client PDU, ouverture sur client réservé, validation d'identité commune). Les éléments restants sont explicitement limités au profil ECM OEM de production, à son appel conditionnel depuis l'UI FlexFuel, à la provenance physique persistée et au rattachement des observations brutes au rapport. Aucun élément non réalisé n'est marqué terminé.


## 2026-12-25 — affichage explicite du profil OEM indisponible

- Le panneau `FlexFuelObdParameterStatusPanel` indiquait les champs d'identité absents et les prérequis non satisfaits, mais ne disait pas explicitement qu'aucun profil d'identité OEM de production n'est chargé dans le produit.
- Ajout d'un état visible, non interactif et non trompeur, en anglais et en français : le profil de production n'est pas disponible, donc l'identification UDS profilée et l'activation restent indisponibles. L'état d'identité observée et les motifs de non-qualification existants restent affichés séparément.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values-fr/strings.xml`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Aucun profil, DID, service, adresse ou procédure OEM ajouté. Aucun bouton d'acquisition supplémentaire ni aucune autorisation d'écriture. Aucun test, build, compilation, CI, échange ECU ou accès Firebase.


## 2026-12-25 — capture d'identité UDS unifiée entre transports

- Les trois surcharges `ProfiledUdsReadSession.open` du client Android réservé, du transport PDU et du transport CAN brut avaient chacune leur propre bloc de lecture/décodage/comparaison des six champs d'identité.
- Factorisation dans `createSession(approved, client, vehicle)` : lecture selon l'allowlist, décodage selon les définitions du profil, comparaison stricte au véhicule/profil, puis construction de la session et de son fingerprint sont désormais communes.
- Les contrôles spécifiques de chaque transport restent dans leur surcharge : timeout, compatibilité du profil, métadonnées physiques exactes et construction du client de lecture. Le chemin Android continue à passer par le `UdsClient` réservé et son allowlist figée.
- Fichier modifié : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt` ; document de blocage mis à jour.
- Relecture statique des trois points d'entrée et du gestionnaire : aucune API d'écriture ajoutée, aucun transport parallèle, aucune nouvelle hypothèse OEM.
- Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


## 2026-12-25 — extension de la qualification FlexFuel LFX aux millésimes 2012–2015

- `FlexFuelObdParameterPlan.supportedModelYears` définit maintenant la plage Gen5 LFX 2012–2015. `evidenceFromProfiledUdsCapture` exige que l'année du véhicule soit dans cette plage et dans `capture.modelYears`; il ne suppose plus que 2012 doit appartenir à chaque capture.
- `missingRequirements` n'écarte plus 2013–2015 pour la seule année modèle ; les contrôles d'identité exacts E39/E39A, OSID, VIN, HW Part Number, Calibration ID et CVN restent inchangés.
- `FlexFuelObdParameterStatusPanel` ne force plus artificiellement `modelYear = 2012`. Il utilise `vinModelYear` uniquement si le VIN ECU est déjà corroboré physiquement au VIN sélectionné et si l'année est dans la plage prise en charge ; sinon l'année est invalide et l'état reste non qualifié.
- Couverture source mise à jour dans `FlexFuelObdParameterPlanTest.kt` pour accepter 2013 et 2015 et refuser 2016. Les tests sont uniquement modifiés, jamais exécutés conformément à la consigne.
- Le panneau d'inventaire HPT/BIN reste limité aux observations historiques 2012 ; aucune extrapolation de ses offsets ou paramètres vers 2013–2015. Aucun profil ECM OEM 2013–2015 ajouté.
- Fichiers modifiés : `diagnostic/.../FlexFuelObdParameterPlan.kt`, `diagnostic/src/test/.../FlexFuelObdParameterPlanTest.kt`, `app/.../FlexFuelObdParameterStatusPanel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Aucun test, build, compilation, CI, échange ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — inventaire UDS multi-module sur sessions physiques réservées

- Refactorisation de `ProfiledUdsModuleInventory` : les chemins CAN brut et UDS payload utilisent désormais le même traitement d'admission et de classification ; ajout de `scanPayloads` pour les transports qui fournissent déjà les PDU complets, avec contrôle obligatoire des métadonnées physiques par `ProfiledUdsReadSession.open`.
- Ajout de `scanSessions` pour consommer des sessions profilées déjà ouvertes par le gestionnaire de transport, sans contourner le verrou, l'epoch ou la restauration du connecteur.
- Raccordement dans `BluetoothObdManager.scanSelectedProfiledUdsModules` : inventaire séquentiel des modules, chaque module avec profil unique compatible obtient sa propre session physique profilée. Les profils manquants/ambigus sont classés avant l'ouverture du connecteur ; aucune adresse ni aucun DID n'est fabriqué.
- Les résultats restent strictement `IDENTIFIED_READ_ONLY`, `PROFILE_REQUIRED`, `IDENTITY_UNVERIFIED` ou `NOT_EQUIPPED` ; aucune qualification de flash, autorisation d'écriture ou commande ECU mutante n'est ajoutée.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ProfiledUdsModuleInventory.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- L'interface FlexFuel reste volontairement non raccordée à cet inventaire en l'absence de profils OEM de production vérifiables. Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


## 2026-12-25 — rejet des identifiants ECU FlexFuel factices

- Revue statique de `FlexFuelObdParameterPlan` : le helper `hasCanonicalIdentityToken` acceptait jusque-là toute chaîne non vide sans espaces périphériques. Des valeurs `unknown`, `n/a`, `00000000` ou `FFFFFFFF` pouvaient donc être considérées comme Hardware Part Number, Calibration ID ou CVN présents.
- Le helper rejette maintenant les placeholders connus, les chaînes composées uniquement de zéros ou de F, ainsi que les valeurs vides/non canoniques. Cette règle s'applique à la qualification d'une capture UDS et à l'énumération des champs d'identité manquants.
- Fichier de régression mis à jour avec des cas `unknown`, `n/a`, `00000000` et `FFFFFFFF`; aucune exécution.
- Fichiers modifiés : `diagnostic/.../FlexFuelObdParameterPlan.kt`, `diagnostic/src/test/.../FlexFuelObdParameterPlanTest.kt`.
- Aucun test, build, compilation, CI, échange ECU, écriture ECU ou accès Firebase.

- Durcissement complémentaire : chaque session fournie au chemin `scanSessions` doit maintenant exposer un `session.profile` strictement égal au profil approuvé et figé pour le module. Une callback qui renverrait une capture d'un autre profil/VIN/endpoint ne peut pas être classée comme identification réussie ; elle devient `IDENTITY_UNVERIFIED`.


## 2026-12-25 — raccordement réel du statut de qualification FlexFuel

- Relecture du workspace et de la carte `Lfx2012FlexFuelCard` : le composable `FlexFuelObdParameterStatusPanel` existait et affichait l'absence de profil OEM, mais aucun appel n'était présent dans le parcours actif du workspace.
- Raccordement effectué dans `CalibrationWorkspaceScreen.kt`, immédiatement après le titre de la carte FlexFuel. Le statut de qualification, les champs d'identité manquants et les prérequis bloquants sont désormais présentés dans l'interface utilisée.
- Le panneau reste strictement informatif ; aucun bouton d'acquisition, service ECU, DID, activation ou écriture n'a été ajouté. La carte de télémétrie historique reste limitée à son périmètre LFX 2012 documenté.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit UI : `e7689d7a43cb4c669d6de6f604c2aceebfbb5331`.
- Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


- Relecture statique complémentaire après raccordement UI : suppression d'un paramètre `modelYear` inutilisé qui avait été ajouté à la signature de `FlexFuelObdParameterStatusPanel` sans être fourni par son appelant. La signature existante à deux paramètres est restaurée ; l'année corroborée reste calculée depuis `state.vinModelYear` dans le panneau. Le garde `physicalEcmVinMode09Matched` est présent dans les deux panneaux d'identité au moment de cette relecture et reste obligatoire.
- Commits de ce lot : `a10fc24` (plage 2012–2015), `4bcb0b4` et `a2ed81c` (couverture source mise à jour), `129865b` (année VIN corroborée dans le statut), `b333e81` (documentation de portée), `6d15dc8` (journal), `ec847e5` (rejet des placeholders), `cec00e1` (cas de régression ajoutés), `d910cd5` (journal), `a8452b2` (signature UI rétablie).


## 2026-12-25 — durcissement de la corroboration VIN ECM FlexFuel

- Constat statique : plusieurs surfaces FlexFuel utilisaient `ecuIdentityFromSimulation == false`, l'égalité du VIN Mode 09 et `vinComparison.matches`, sans exiger le marqueur distinct `physicalEcmVinMode09Matched` pourtant déjà calculé par `GmlanMode09Admission.physicallyAttributedEcmVin`.
- Ajout de cette preuve d'attribution ECM physique au panneau d'audit, au panneau de statut des paramètres, à l'affichage du fingerprint LFX et aux deux actions de mémorisation du fingerprint et de l'identité OS. Une égalité VIN seule n'est plus suffisante pour présenter/mémoriser ces observations comme corroborées.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- La portée reste celle déjà qualifiée par le code : parcours d'audit LFX 2012. Aucun élargissement non vérifié aux années 2013–2015. Le profil UDS OEM de production et le raccordement UI correspondant restent bloqués par l'absence de source documentaire constructeur vérifiable.
- Aucun test, build, compilation, CI, échange ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — extension prudente de la section FlexFuel aux LFX 2013–2015

- Extension du gate de navigation du workspace à Gen5 LFX 2012–2015.
- 2012 conserve la carte existante (historique/observations SAE explicitement limitée à son profil documenté), avec le panneau de statut de qualification maintenant raccordé.
- 2013–2015 affichent une carte dédiée au seul statut de qualification FlexFuel. Aucune mesure SAE/PID, donnée VAT, procédure ou capacité propre à 2012 n'est extrapolée.
- Les deux parcours partagent les mêmes gardes d'identité : VIN physique corroboré, famille E39/E39A observée, OSID lié au VIN et répondant, autres champs d'empreinte explicitement absents tant qu'ils ne sont pas capturés ensemble.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit UI : `3d952fe3459b0b787a2351a1073fd126c88542bc`.
- Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.

- Document de blocage synchronisé avec cette dernière garde : le contrat multi-module précise désormais le binding strict de chaque capture à son profil approuvé, sans élargir le périmètre à l'UI tant qu'aucune définition OEM n'est disponible.


## 2026-12-25 — conservation des réponses brutes d'identité UDS

- `ProfiledUdsIdentityCapture` conserve désormais les octets exacts reçus pour chacun des six champs d'identité, séparément des chaînes décodées de `UdsEcuIdentity`.
- Les tableaux d'octets sont copiés lors de la création de la capture et à chaque lecture de la propriété `rawIdentity`; les appelants ne peuvent donc pas modifier rétroactivement les observations retenues.
- La factorisation précédente `createSession` fournit le même jeu d'observations aux trois transports (client Android réservé, PDU, CAN brut), après lecture selon l'allowlist et validation stricte du profil.
- Le rapport CSV/audit FlexFuel n'expose pas encore ces octets : leur rattachement à l'export et la persistance de la provenance physique restent à faire après disponibilité d'un profil OEM de production vérifié.
- Fichier modifié : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt`. Commit de conservation : `d3107e5aa2c96b014661e9f8f72f6e16dff3f00c`; factorisation commune : `04f18d437b30011a4105a9a837b3252f92e73975`.
- Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


## 2026-12-25 — fiabilisation de l'identité candidate E39/E39A sur 2013–2015

- La carte de statut FlexFuel 2013–2015 ne dépend plus de `fuelIdentityCurrent`, capture rattachée au parcours d'historique LFX 2012. Elle lit le nom ECU Mode 09 courant uniquement lorsque `physicalEcmVinMode09Matched`, le VIN lu et le VIN sélectionné concordent ; seules les chaînes exactes E39/E39A sont présentées comme famille observée candidate.
- L'OSID conserve une garde plus stricte : il n'est affiché que si le répondant GMLAN correspond au répondant de la capture d'identité associée. En l'absence de cette preuve pour les parcours 2013–2015, il reste absent plutôt que d'être rapproché d'un répondant supposé.
- Le panneau précise toujours que le fingerprint six champs d'une session UDS profilée n'est pas disponible dans l'interface et ne qualifie ni l'ECU ni une écriture.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Aucun profil OEM, DID ou adresse ajouté ; aucun test, build, compilation, CI, échange ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — correction du périmètre UI et liaison stricte du millésime au VIN

- Relecture du workspace après les modifications concurrentes : le panneau de statut est désormais réellement appelé dans la section d'identification ECU pour les véhicules LFX 2012–2015. Le gate de la carte FlexFuel historique reste donc limité à 2012 ; aucune seconde carte de statut n'est créée dans la carte de télémétrie.
- Correction du contrat du composable : ajout du paramètre `modelYear` (défaut 2012 pour l'appel depuis la carte 2012). La qualification n'utilise ce millésime que si le VIN ECM est physiquement corroboré, si le millésime décodé du VIN est connu et égal au véhicule sélectionné, et s'il appartient à 2012–2015. Une incohérence produit un millésime invalide et bloque la qualification.
- La carte SAE/historique reste uniquement 2012 ; les millésimes 2013–2015 ne reçoivent pas de PID, mesure ou historique extrapolé.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commits : `70d97e95e1515b2020581af8bee56e322c208bb6`, `5e6b289082eab50f44b4b1ee633bb693577f9ac5`.
- Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


## 2026-12-25 — validation syntaxique du VIN dans la qualification FlexFuel

- Renforcement de `evidenceFromProfiledUdsCapture` : le VIN du véhicule sélectionné, le VIN décodé de la capture et le VIN documentaire du profil doivent chacun respecter le format VIN de 17 caractères avant toute création d'`Evidence`. Une capture et un véhicule portant ensemble la même chaîne arbitraire/invalide ne sont plus acceptés.
- Ajout d'un cas source correspondant dans `FlexFuelObdParameterPlanTest.kt`. Aucun test exécuté.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterPlan.kt`, `diagnostic/src/test/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterPlanTest.kt`.
- Commits : `39b526b` (garde VIN), `ab026d0` (couverture source).
- Aucun build, compilation, CI, lecture/écriture ECU ou accès Firebase.


## 2026-12-25 — cohérence du fingerprint à la frontière de transaction

- Revue statique de `FlexFuelObdParameterPlan` et `FlexFuelObdParameterTransaction.Definition` : le plan rejetait les valeurs placeholders dans Hardware Part Number, Calibration ID et CVN, mais le constructeur de définition transactionnelle n'exigeait que des chaînes non vides et sans espaces périphériques.
- Le validateur canonique est maintenant partagé entre les deux couches. Une définition de transaction rejette également `unknown`, `n/a`, `not available`, `00000000`, `FFFFFFFF` et les chaînes équivalentes composées uniquement de zéros ou de F, ainsi que les valeurs vides/non canoniques.
- Cela aligne la validation d'une capture UDS et la validation de la définition au dernier point avant qu'une transaction puisse être envisagée. Cela ne crée aucune définition OEM, ne contourne pas l'approbation opérateur et ne rend pas les écritures disponibles.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterPlan.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransaction.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


## 2026-12-25 — politique canonique commune pour les profils UDS et références de preuve

- La validation des jetons dans `DocumentedUdsReadProfile` dupliquait une liste de placeholders moins complète que celle utilisée par `FlexFuelObdParameterPlan` et les définitions de transaction. Le contrôle de profil délègue maintenant à `FlexFuelObdParameterPlan.hasCanonicalIdentityToken`, de sorte que `not available`, `unavailable` et les autres placeholders sont refusés de manière cohérente.
- Les références documentaires des profils UDS et les références de preuve des définitions de transaction utilisent la même validation : elles doivent être non vides et ne peuvent pas être un placeholder connu. Les fixtures de tests consultées restent explicitement synthétiques ; aucune n'est utilisée comme profil de production.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransaction.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commits : `b836386`, `0837c58`, `fe132df`.
- Lecture statique uniquement ; aucun test, build, compilation, CI, échange ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — attribution OSID GMLAN au répondant Mode 09 pour 2013–2015

- Revue statique du ViewModel : `readGmlanIdentification` ouvre le chemin physique uniquement après corroboration VIN et présence du répondant ECM dans Mode 09 ; la lecture GMLAN conserve son VIN et son `responseCanId`.
- Défaut identifié dans `FlexFuelObdParameterStatusPanel` : l'OSID était aussi conditionné à `fuelIdentityCurrent`, capture historique alimentée uniquement par le parcours LFX 2012. Cela masquait à tort l'OSID GMLAN pour les véhicules 2013–2015 même lorsque le répondant était vérifié.
- Correction : comparaison directe du `responseCanId` GMLAN avec les identifiants CAN des répondants Mode 09 courants, en plus des gardes VIN physique, absence de simulation et absence d'échec GMLAN. Aucun fallback par millésime ou OSID seul.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit code : `116a9783a189d8761e23dd295da981b9c29f77d9`.
- Aucun test, build, compilation, CI, lecture/écriture ECU ou accès Firebase.


- Raffinement de sécurité immédiatement après revue de `GmlanMode09Admission` : la preuve VIN Mode 09 est attribuée spécifiquement au répondant ECM `0x7E8`. La condition d'affichage OSID exige donc désormais `responseCanId == 0x7E8` en plus de l'appartenance à la liste des répondants observés. Un OSID provenant d'un autre ECU observé ne peut pas être présenté comme celui de l'ECM.
- Commit complémentaire : `ad34ac5dc51e5fe77de40c622fbda10c4a0161dd`.


## 2026-12-25 — attribution stricte de l'OSID dans l'inventaire BIN/HPT

- Défaut corrigé dans `FlexFuelIdentityAuditPanel` : l'OSID GMLAN transmis à `E39FlexFuelCandidateInventoryPanel` était filtré par VIN et état de lecture, sans exiger que le répondant soit l'ECM physique `0x7E8` déjà observé en Mode 09.
- Le panneau calcule maintenant les répondants Mode 09 courants et ne transmet l'OSID à l'inventaire documentaire que si le VIN est physiquement corroboré, que la lecture GMLAN a réussi, que le VIN GMLAN concorde et que `responseCanId == 0x7E8` appartient aux répondants observés. La garde correspond au contrat du panneau de statut.
- Cela évite qu'un OSID appartenant à un autre calculateur influence le filtrage des références BIN/HPT. L'OSID reste une observation documentaire, pas une preuve de compatibilité ni une autorisation d'écriture.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit code : `8e12008219a62b372084adfccd2f14f6afac5d6b`. Commit documentation : `8c4b91f9f677840aff58e7d3dd683a661286f728`.
- Aucun test, build, compilation, CI, échange ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — attribution ECM physique du sous-ensemble Mode 09 exporté

- Revue de `exportEcuIdentification` : le JSON exporté ajoutait `primaryMode09Evidence` si le VIN du snapshot correspondait au véhicule et si la source n'était pas simulée, sans exiger explicitement le marqueur d'attribution physique ECM Mode 09.
- Le sous-ensemble n'est maintenant inclus que si `physicalEcmVinMode09Matched` et `vinComparison.matches` sont vrais, si le VIN capturé correspond au VIN sélectionné et si le répondant de capture est `0x7E8`. Les champs Mode 09 aplatis restent exportés séparément comme observations non attribuées ; la non-attribution CALID/CVN reste explicitement false.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit code : `34aa6e491bdab69c6404d4d2188eda8fe3117da5`. Commit documentation : `57f107837319cdcc19923c48d77b7b8bcbb15b82`.
- Aucun test, build, compilation, CI, échange ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — validation de la borne d'inventaire Mode 01 LFX

- Revue croisée de `Lfx2012FuelReadOnly.Survey`, `inspectVerified`, `J2534StandardObd.discoverPartialSupport` et du raccordement `BluetoothObdManager.readPhysicalFuelSurvey`. La borne stockée est le premier PID non résolu (ex. `0x41`, `0x61`) et peut valoir `0x100` après la dernière page d'un espace PID sur un octet ; elle n'est pas limitée aux cinq PID de mesure.
- Ajout d'une validation d'entrée `firstUnresolvedPid == null || firstUnresolvedPid in 1..0x100` dans `Survey`. Une valeur négative ou supérieure à la borne exclusive ne peut plus reclasser silencieusement les PIDs mesurés comme `UNSUPPORTED` ou masquer un défaut d'inventaire.
- Le comportement des pages déjà validées est conservé ; aucune donnée de page inconnue n'est promue en mesure et aucune donnée absente n'est transformée en zéro.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit code : `6e3fff5f80efe3bcfcc0d44e3b2c911906d2482a`. Commit documentation : `a15c10fd290ff5ea453f342ee82a7110b3272ba9`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.

- Durcissement complémentaire du même contrat `Survey` : `supportedPids` doit contenir exclusivement des PID Mode 01 valides `0x01..0xFF`. Les bitmaps standard construisent ces valeurs par page ; les valeurs nulles, négatives ou supérieures à un octet sont rejetées à l'entrée au lieu d'être silencieusement conservées dans l'inventaire.
- Commit code complémentaire : `b3b6f9c528248b8074ca24fa33f96c209e2be40a`. Commit documentation : `21d65c0cca8e65ea9143e4cab7441553e814bb08`.


## 2026-12-25 — cohérence de la borne non résolue J2534 dans Survey

- Revue croisée de `J2534StandardObd.discoverPartialSupport`, `BluetoothObdManager.readPhysicalFuelSurvey` et `Lfx2012FuelReadOnly.Survey` : la découverte J2534 conserve les bitmaps des pages valides puis expose le premier PID de la page non résolue comme borne inclusive (`support.firstUnresolvedPid + 1` après conversion de la base de page).
- Le constructeur `Survey` rejetait déjà les PID hors espace un octet, mais permettait à un inventaire J2534 incohérent de contenir des PID annoncés à partir de la borne non résolue. Il impose maintenant `supportedPids < firstUnresolvedPid` pour la source J2534 lorsque cette borne existe.
- La règle n'est pas appliquée à ELM : le marqueur `1` peut représenter une attribution multi-répondants incomplète et non une borne numérique de bitmap. Le chemin ELM conserve donc ses observations partielles valides.
- Fichier code : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`. Fichier documentaire : `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit code : `69ada16c40a80a51115dfb672ca3b5049a9fc471`. Commit documentation : `e9c51fb1e830778aae65840dde6576128f9053a6`.
- Lecture statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — cohérence des octets vérifiés avec les réponses brutes FlexFuel

- Revue statique de `Lfx2012FuelReadOnly.Survey` et du raccordement physique `BluetoothObdManager.readPhysicalFuelSurvey` : les octets décodés étaient conservés séparément des réponses brutes. Le constructeur exigeait une réponse non vide, mais ne comparait pas la valeur vérifiée à cette réponse exacte.
- Correction du contrat : chaque valeur de `verifiedBytes` doit maintenant être égale au résultat du parseur partagé sur sa réponse brute et son PID. Le byte de type de carburant est également lié à sa réponse brute ; chaque valeur du contexte moteur est comparée au parseur dédié du PID correspondant.
- Cette garde empêche de mélanger un octet issu d'une autre tentative ou réponse avec le texte brut conservé dans le même relevé. Les gardes VIN/répondant, epoch et session physique restent indépendantes et nécessaires.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit code : `536d995b9b4082c95f0b42e136118b18a8d7ea18`. Commit documentation : `47842b4acaff909f00ad37479e3907b203c97b6a`.
- Lecture statique uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite immédiate : revoir la persistance/export du relevé afin de conserver cette association réponse brute / valeur décodée et sa provenance sans promouvoir les observations non attribuées.


## 2026-12-25 — conservation et export de la provenance brute FlexFuel

- `Snapshot` conserve maintenant les réponses OBD brutes exactes des PID carburant, du PID type carburant et du contexte moteur, séparément des octets décodés. Les invariants relient chaque réponse parseable à la valeur de mesure correspondante ; une réponse invalide peut rester présente comme observation brute sans être promue en mesure.
- `Lfx2012FuelHistoryWindow` détache les cartes brutes à l'admission et à la copie, afin qu'une mutation externe ne modifie pas un historique déjà accepté.
- `Lfx2012FuelHistoryCsv.exportDetailed` produit le schéma `lfx-fuel-v3` avec une colonne `raw_response` distincte de `raw_hex`. Le ViewModel utilise cet export détaillé pour tous les exports, y compris les historiques simples, et non uniquement les comparaisons épinglées ou les relevés avec contexte moteur.
- Les relevés historiques créés sans réponse brute source (ancien chemin générique `inspect`) conservent une cellule vide ; aucune trame n'est reconstruite ou inventée.
- Fichiers modifiés : `Lfx2012FuelReadOnly.kt`, `Lfx2012FuelHistoryWindow.kt`, `Lfx2012FuelHistoryCsv.kt`, `CalibrationViewModel.kt`, document de blocage UDS et journal.
- Commits code : `87ed004c7bd460e6d2f05fcb01a84b115b48a6c2`, `9a1177acc850142139b388f41e88f35a2fe358b6`, `89343802ffaa03567f578bb440356996349a2a99`, `80b8902d48a5eab576fe84f862c974fd8132f4c9`, `615ef43a10688985a5190a61901f19f051b2bb00`, `466f95856d8d9cfa43dba9a878269eb58e60d636`. Documentation : `28396d4283fc62f7db4f777010364a85c609b606`.
- Lecture statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limite restante : la provenance brute est disponible pour le chemin physique `inspectVerified`. Les anciens snapshots ou snapshots hors de ce chemin ne peuvent pas récupérer une réponse source absente.


- Précision statique après raccordement : une réponse brute parseable mais non admise dans `verifiedBytes` doit rester une observation brute et ne doit pas faire échouer le snapshot ni être promue en mesure. Les invariants comparent désormais le parseur à l'octet uniquement si un octet qualifié existe ; même règle pour le type carburant et le contexte moteur.
- L'action UI `exportLfx2012FuelHistory` utilise désormais systématiquement `exportDetailed` ; le schéma documenté est `lfx-fuel-v3`. Les copies d'historique et d'export détachent aussi les cartes de réponses brutes.
- Correctifs complémentaires : `90c2c203422b6c21fd8a753e44d6d788a99f18d1` (séparation observation brute/mesure qualifiée), `6e72d3f75eda285b233a0a417b140e203dd6fa42` (contrat CSV détaillé). Documentation : `743bf187c0487f4d51896a8e223b22f118504a87`.


## 2026-12-25 — rattachement des réponses brutes à l'identité physique

- Revue statique du chemin `BluetoothObdManager.readPhysicalFuelSurvey` → `Lfx2012FuelReadOnly.inspectVerified` → `Snapshot` → fenêtre/export. Le chemin de production fournit le VIN et le répondant vérifiés avant acquisition et les transporte jusqu'au snapshot.
- Le constructeur `Snapshot` refuse désormais les réponses brutes carburant/type/contexte lorsqu'aucune identité physique vérifiée n'est présente. Il refuse aussi les réponses type carburant sans observation de type associée et les réponses contexte sans ligne de contexte correspondante. Les contrôles parseur/réponse pour les octets qualifiés restent inchangés.
- Fichier code : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`. Commits : `c90311437e9e3255a5472b809881bb10a2fbd0e6`, `addb2ed13147c9a51a74bca32d8c465e8c1337c7`. Documentation : `72a466ecf7b4b508dd2154def3fa4998635103fe`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite : poursuivre la revue statique des frontières d'acquisition et d'export FlexFuel ; profil de production E39/E39A toujours bloqué faute de source OEM qualifiée.


## 2026-12-25 — cohérence support PID / réponses brutes persistées

- Revue statique de `Lfx2012FuelReadOnly.Snapshot`, de la fenêtre d'historique, du CSV détaillé et de `Lfx2012FuelSessionHistory`.
- Correction : rejet des réponses brutes vides dans les champs carburant, type carburant et contexte moteur. Une réponse brute ne peut plus être attachée à un PID déclaré `UNSUPPORTED`. Les réponses brutes parseables mais non qualifiées restent possibles uniquement pour un PID qui n'est pas déclaré non supporté ; aucune promotion en mesure n'est effectuée. Les valeurs qualifiées restent comparées au parseur partagé.
- Fichier code modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`. Commits code : `dcd430fe74686fa622410038e61a3b1126b33b71`, `a33eb0209a5385acc9970ec16b429f72597ea790`. Documentation : `4636d9f67acc736b7e1c44961cec85f9a2a04a3d`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Profil E39/E39A de production non résolu ; prochaine revue : raccordement de l'identité 2012–2015 et vérification des actions exposées FlexFuel sans élargir le périmètre d'acquisition 2012 documenté.


## 2026-12-25 — rejet des réponses vides et des contradictions de support

- Revue statique supplémentaire de `Lfx2012FuelReadOnly.Snapshot`, `Lfx2012FuelHistoryWindow`, `Lfx2012FuelHistoryCsv`, `Lfx2012FuelSessionHistory` et `Lfx2012FuelEvidence`.
- Les réponses brutes vides sont maintenant refusées ; une réponse conservée ne peut pas correspondre à un PID marqué non supporté (PID carburant, type carburant ou contexte moteur). Une réponse parseable mais non qualifiée reste une observation brute seulement si son PID n'est pas déclaré non supporté. Les valeurs qualifiées restent soumises à l'égalité avec le parseur partagé.
- Code : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`. Commits : `dcd430fe74686fa622410038e61a3b1126b33b71`, `a33eb0209a5385acc9970ec16b429f72597ea790`. Document de blocage : `e86864f044e66f191da9edb31fc909e4121df150`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Points non résolus : absence de profil OEM E39/E39A de production ; fingerprint complet (VIN, OSID, Hardware Part Number, Calibration ID, CVN) non exposé par une même capture UDS physique qualifiée. Le périmètre de lecture PID reste explicitement distinct de l'identification E39/E39A 2012–2015.


## 2026-12-25 — extension de l'audit d'identité FlexFuel LFX 2012–2015

- Relecture du journal et du document de blocage, vérification de la branche chore/unified-ci, de son HEAD initial 863773d45f7e94164c28cc1e5da9a35808a4ff23 et de la PR #139 ouverte en brouillon.
- Audit statique des raccordements CamaroDiagApp.kt → FlexFuelIdentityAuditPanel.kt → FlexFuelObdParameterStatusPanel.kt, de l'inventaire documentaire E39FlexFuelCandidateInventoryPanel, et des méthodes readGmlanIdentification / pinFlexFuelOperatingSystemBaseline dans CalibrationViewModel.kt.
- Correction du périmètre UI : le panneau d'audit d'identité est affiché pour les Camaro 2012–2015 LFX ; l'année réelle est transmise au statut OBD et l'inventaire BIN/HPT reste automatiquement absent hors de son unique périmètre 2012.
- Les relevés carburant, l'archive BIN et le panneau de connaissance restent 2012 uniquement. Le bouton de lecture VAT n'est pas exposé hors de 2012. Le message global « véhicule non qualifié » n'est plus affiché pour le cas 2013–2015 LFX où seul l'audit d'identité est proposé.
- readGmlanIdentification ne crée une capture OS FlexFuel que si le VIN Mode 09 est corroboré sur le répondant physique ECM 0x7E8, correspond au véhicule sélectionné et décode l'année attendue ; le véhicule doit être LFX 2012–2015 et hors simulation. La mise en référence OS accepte désormais ces années tout en conservant la contrainte de pont J2534 et les autres gardes physiques.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt, CamaroDiagApp.kt, CalibrationViewModel.kt, docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md.
- Commits code : ea644bf070704464f3178e071229d3f9d624524b, b7919130071bf3a17a881bb00bff5d99ecb33b8d, 19195278460da637aac5efe75f21903edccadfac, ddea6a9dd9996947a4a58c24512fc6fc5a34b7a8, 61f20447bfdd9757bba65cfc3fa102dee65f4448, 5165f4d8b475badbdd297f41ed533a7f0134cff5 (import explicite de la politique d'années supportées).
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limites restantes : profil OEM E39/E39A de production absent ; fingerprint complet VIN/OSID/Hardware Part Number/Calibration ID/CVN toujours non exposé par une même capture UDS physique qualifiée ; lecture VAT et relevé PID toujours limités à 2012.


## 2026-12-25 — durcissement de l'identité FlexFuel et correction de l'attribution CAN

- Relecture du journal et du blocage UDS ; vérification de `chore/unified-ci`, de la PR #139 et du HEAD `013d66c5317bfa2257cd9b52e4db5d70fd947956` avant les changements.
- Revue de `ProfiledUdsModuleInventory`, `ReadOnlyUdsDiagnostics`, `ProfiledUdsReadSession`, `ProfiledUdsIdentityCapture`, `FlexFuelObdParameterPlan`, `GmlanIdentityEvidence`, `FlexFuelObdParameterStatusPanel`, `FlexFuelIdentityAuditPanel`, `E39FlexFuelCandidateInventory` et des ressources FR/EN.
- Correction de qualification : le nom ECU Mode 09 `E39`/`E39A` reste une étiquette candidate visible, mais n'alimente plus `Evidence.ecuFamily`. La famille matérielle reste manquante jusqu'à une capture UDS profilée complète ; aucun rapprochement du nom ECU ne peut réduire artificiellement la liste des preuves manquantes.
- Correction de deux comparaisons de type : `GmlanIdentityEvidence.responseCanId` est une chaîne hexadécimale ; les deux panneaux convertissent désormais explicitement l'identifiant en entier avant de vérifier `0x7E8` et son appartenance aux répondants Mode 09 observés.
- Fichiers modifiés : `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelIdentityAuditPanel.kt`, `PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`, `WORKLOG_2026-12-22_FLEXFUEL_UI.md`.
- Commits code : `d9215750758384d87fe4756d29c09f13b16c1476` (nom ECU candidat distinct de la famille), `9e58605daf7820c64505856a7a4a2ef3b7781b5b` (normalisation CAN dans le panneau OBD), `569f313064b18984ac5cddfc56104731ced2cb35` (normalisation CAN dans le panneau d'audit).
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite : continuer la revue de la chaîne de capture profilée vers l'interface ; aucun profil OEM E39/E39A de production n'est actuellement qualifié, donc ne pas créer de lecture active sans profil documenté.


## 2026-12-25 — alignement du bouton de référence OS sur son véritable prérequis

- Revue du chemin `canReadGmlanIdentification` → `readGmlanIdentification` → `pinFlexFuelOperatingSystemBaseline` et des états `gmlanPhysicalRouteAvailable`, `canPin` et `osCurrent` dans l'interface.
- Défaut corrigé : le bouton de mise en référence OS pouvait être activé sur une route de lecture non-J2534, alors que le ViewModel exigeait le pont J2534 et retournait silencieusement sans action. Le nouveau prédicat `canPinFlexFuelOperatingSystemBaseline()` expose les mêmes gardes que l'action ; l'UI l'utilise pour l'état `enabled`. La méthode d'action réutilise le prédicat pour éviter une divergence future.
- Gardes conservées : licence active, absence d'acquisition concurrente/simulation, véhicule physique LFX 2012–2015, VIN Mode 09 et répondant ECM corroborés, année VIN cohérente, capture OS actuelle liée au VIN, pont J2534 connecté.
- Fichiers modifiés : `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `CamaroDiagApp.kt`, document de blocage UDS et journal.
- Commits code : `ccf917ea2fa3b1439b76ee296945469854ad2a3d`, `3212cf43e7edf645a2eb0310fa8795315daa186e`, `55e4bace2d62a497ef2562dec5c315ea8cd249a4`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limite restante : la lecture OSID hors pont J2534 peut être affichée comme observation physique si attribuée, mais la mise en référence persistante reste volontairement réservée au pont J2534 ; profil UDS OEM E39/E39A toujours absent.


## 2026-12-25 — concordance du millésime VIN dans le statut FlexFuel

- Dernière revue statique du panneau de statut : la corroboration physique du VIN ne vérifiait que l'égalité textuelle et le flag Mode 09, tandis que le gate de l'année décodée était appliqué séparément au seul champ `modelYear`.
- Correction : `physicallyCorroborated` exige maintenant également un millésime décodé égal à celui du véhicule sélectionné et compris dans 2012–2015. En cas d'année inconnue/incohérente, le VIN n'est plus présenté comme preuve corroborée dans le plan FlexFuel ; le nom ECU candidat et l'OSID ne sont pas retenus dans cette preuve.
- Fichier modifié : `FlexFuelObdParameterStatusPanel.kt`, document de blocage UDS et journal.
- Commit code : `f3de2e119abd6104fb1d0999fde9c53891c03a71`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — format standard 11 bits du répondant ECM

- Durcissement de l'attribution GMLAN dans les deux panneaux : l'identifiant réponse doit être de trois caractères hexadécimaux, puis convertir en `0x7E8` et correspondre au répondant Mode 09 courant. Cela écarte une représentation 29 bits de même valeur numérique sur le chemin standard 7E0→7E8.
- Fichiers modifiés : `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelIdentityAuditPanel.kt`, document de blocage et journal.
- Commits code : `4f42d65c93e51db55b01c06905febbf0bf53089c`, `ff77073527769f732c68d57f04dbca5163eff440`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — séparation du périmètre OSID 2012–2015 et des relevés PID 2012

- Relecture du journal et du blocage UDS ; vérification du HEAD initial `dab3d630c897ce912c3afe24d38c368628ce19d1`, de la branche `chore/unified-ci` et de la PR #139 (ouverte, brouillon, base `main`).
- Analyse statique de `Lfx2012IdentityComparison.captureOperatingSystem`, `Lfx2012FuelReadOnly.isTargetProfile`, `CalibrationViewModel.readGmlanIdentification`, `isLfxFlexFuelIdentityVehicle`, `canReadGmlanIdentification`, `GmlanIdentityEvidence` et des panneaux d'audit.
- Défaut corrigé : la capture OSID utilisait encore le prédicat `isTargetProfile(2012, ...)`, strictement réservé aux relevés PID carburant 2012. Les Camaro LFX 2013–2015 ne pouvaient donc jamais obtenir de capture OSID épinglable malgré le chemin GMLAN étendu.
- Nouvelle admission OSID indépendante : génération Gen5, années 2012–2015, RPO LFX, VIN Camaro valide et décodé au même millésime, VIN de l'observation GMLAN identique, répondant standard ECM `7E8`, observation read-only non flash-qualified. Les relevés PID carburant restent limités à 2012.
- Le ViewModel transmet maintenant le millésime et le RPO sélectionnés à la capture OSID ; son prédicat de véhicule FlexFuel vérifie également la génération et le millésime VIN.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012IdentityComparison.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, ce document et le journal.
- Commits code : `962dd762a6de28da57fe90e0f5620c29b329ad00`, `c4dbe9f43197e2248f2215557c59bb091b936da8`, `d4f2bdb5f274bd488a3757dac924a2c73df59d6f`, `032445c12199c88173497b724667d4bd12772bd4`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limites restantes : pas de profil OEM de production E39/E39A, donc pas de capture UDS complète VIN/OSID/Hardware Part Number/Calibration ID/CVN par un profil documentaire réel. La capture OSID indépendante ne qualifie ni famille ECU, ni compatibilité FlexFuel, ni service d'écriture.


### Précision statique — maintien des captures GMLAN génériques

- Revue du test source existant `Lfx2012IdentityComparisonTest.kt` (lecture uniquement, aucun lancement) : le comparateur générique doit continuer à accepter une capture `18DAF110` afin de démontrer que deux répondants différents sont incomparables. Le filtre `7E8` a donc été déplacé vers le flux ViewModel FlexFuel LFX 2012–2015, où la preuve Mode 09 exige déjà `7E8` ; le garde est aussi répété dans `canPinFlexFuelOperatingSystemBaseline`.
- `captureOperatingSystem` conserve les deux formats primaires pour les usages génériques. La qualification spécifique FlexFuel n'enregistre et n'épingle que l'observation `7E8` correspondante.
- Commits complémentaires : `3b8bce8042158b7bf9e01d00b4411f0964892c83`, `a921812d48f84c136764fb87502293ce2adc3228`.

## 2026-12-25 — alignement des actions de référence d'identité sur leurs gardes réelles

- Revue statique du parcours FlexFuelIdentityAuditPanel → CalibrationViewModel pour les actions de mise en référence de l'identité ECU et de lecture des candidats VAT.
- Défaut relevé : le bouton de mise en référence d'identité pouvait être présenté comme disponible sur la seule base de l'identité physique visible, alors que le ViewModel exige également une licence Premium, le profil LFX 2012 ciblé, la disponibilité du relevé physique et l'absence de toute acquisition concurrente/simulation. L'interface possède maintenant un état dédié identityBaselinePinAvailable, alimenté par canPinFlexFuelIdentityBaseline() ; le ViewModel réutilise le même prédicat au moment de l'action.
- Le prédicat canReadFlexFuelVatCandidates() inclut désormais le prérequis de licence Premium déjà appliqué par readFlexFuelVatCandidates(). Le bouton VAT ne peut donc plus paraître disponible puis ne rien faire en cas de licence insuffisante. Les gardes de VIN, OSID, répondant, millésime et profil UDS restent inchangées.
- Fichiers modifiés dans ce lot : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt, app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt. Le paramètre UI identityBaselinePinAvailable et son utilisation dans FlexFuelIdentityAuditPanel.kt étaient présents dans la branche au moment du raccordement ; ils sont maintenant alimentés par le ViewModel réel.
- Commits de ce lot : bd5b54a740c26eb0c61aecc959312d79380d734c (prédicats et gardes ViewModel), f0cd4bcf328ccc1360c50d8e94990a90462b75e2 (raccordement Compose).
- Lecture statique uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite : poursuivre la comparaison systématique des états enabled des actions FlexFuel avec leurs gardes ViewModel, puis examiner le raccordement de capture profilée sans inventer de profil OEM E39/E39A.


### Admission des captures UDS pour le futur raccordement FlexFuel

- Revue de `FlexFuelObdParameterPlan.evidenceFromProfiledUdsCapture` et de `ProfiledUdsIdentityCapture` : le convertisseur d'identité ne vérifiait pas lui-même l'endpoint physique alors que le statut FlexFuel repose sur le VIN Mode 09 du répondant ECM standard `7E8`.
- Correction : rejet des captures hors endpoint standard exact `0x7E0 → 0x7E8`, des CAN étendus, d'un VIN non Camaro ou dont le millésime décodé diffère du véhicule, d'un RPO non LFX (après normalisation) et d'une référence documentaire placeholder. Les six champs de fingerprint restent exigés dans la même capture profilée.
- Fichier modifié : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterPlan.kt`.
- Commits : `4f1951ca8e50f9b7b986e459265d8a780d585598`, `cae5e3709769d7721c316dd4b21e9ec3841deb17`.
- Limite : aucun profil de production E39/E39A n'est encore fourni, donc le convertisseur ne peut pas être raccordé à une lecture physique réelle sans fabriquer des définitions OEM.


## 2026-12-25 — alignement des actions d'identité FlexFuel sur leurs prérequis réels

- Revue statique des actions exposées dans `FlexFuelIdentityAuditPanel` et de leurs gardes ViewModel : lecture GMLAN, lecture VAT, épinglage d'identité et épinglage OS.
- Défaut corrigé dans l'interface : le bouton d'épinglage de l'identité VIN/CALID/CVN reposait sur un garde générique `physicalMatch && !acquisitionBusy`, moins strict que l'action ViewModel. Le panneau reçoit maintenant `identityBaselinePinAvailable`, alimenté par `canPinFlexFuelIdentityBaseline()`, qui reprend les conditions réelles de licence, route physique, VIN/ECM corroborés, cible LFX 2012 et absence de simulation/acquisition concurrente. Le bouton n'apparaît donc plus activable lorsque l'action aurait retourné sans effet.
- Les boutons de lecture GMLAN et VAT utilisent un garde distinct `canStartPhysicalRead`, afin de ne pas confondre admission de lecture et autorisation d'épinglage. Les prédicats ViewModel GMLAN/VAT tiennent désormais compte de la licence Premium ; le prédicat VAT prend également en compte le blocage de campagne fonctionnelle. Les actions continuent de revalider leurs gardes avant et pendant l'acquisition.
- Fichiers modifiés : `FlexFuelIdentityAuditPanel.kt`, `CalibrationViewModel.kt`, `CamaroDiagApp.kt`. Commits de ce lot identifiés : `6c13877a72090764e0b9a5264c09278557d6c603` (panneau), `422f9a2bc1522feeff6bf26f1e0a9048203ebf8b` (prédicats ViewModel) ; le raccordement Compose est présent sur la branche.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limites inchangées : aucune définition OEM de production E39/E39A qualifiée ; pas de fingerprint complet provenant d'une même capture UDS physique profilée. Les lectures VAT restent des observations brutes de candidats, jamais une mesure d'éthanol ni une activation.


## 2026-12-25 — admission exclusive des acquisitions d'identité et VAT

- Revue statique des gardes ViewModel de `readGmlanIdentification()` et `readFlexFuelVatCandidates()`, en regard de l'état d'acquisition exposé par le panneau d'audit.
- Défaut corrigé : les deux actions refusaient déjà une autre lecture GMLAN et la campagne fonctionnelle, mais pouvaient être appelées directement pendant une lecture Mode 09, un relevé carburant ou une capture mémoire J2534 en cours. L'interface désactivait ces boutons, mais le ViewModel ne répétait pas tous ces prérequis. Les deux actions vérifient maintenant également `isReading`, `isFuelSnapshotReading` et `isJ2534MemoryCapturing` avant de réserver l'état GMLAN et de lancer le transport.
- Aucun DID, service, protocole, périmètre d'année ou ordre ECU ajouté. La lecture VAT reste strictement read-only et son admission existante inchangée.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`. Commit : `cf2af6d757e61c530454d6c51369b4c1bf0d5d7b`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite : poursuivre la revue statique des actions exposées du panneau FlexFuel et de leurs gardes ViewModel ; profil OEM E39/E39A de production et capture UDS complète restent non résolus.


## 2026-12-25 — millésime VIN requis avant les actions de l'audit FlexFuel

- Revue croisée de `FlexFuelIdentityAuditPanel.physicalMatch`, `FlexFuelObdParameterStatusPanel.physicallyCorroborated` et des prédicats ViewModel GMLAN/VAT.
- Défaut : le panneau d'audit permettait de lancer la lecture GMLAN et de rattacher l'OSID au VIN Mode 09 sans vérifier que le millésime VIN décodé correspondait à l'année sélectionnée ; le panneau de statut OBD appliquait déjà cette condition.
- Correction : `physicalMatch` exige maintenant un millésime décodé égal à `modelYear` et inclus dans `FlexFuelObdParameterPlan.supportedModelYears`. Les actions de lecture et les rapprochements documentaires du panneau ne démarrent plus avec une identité VIN d'année inconnue ou incohérente.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`.
- Commit code : `de72683913bf78a5ab292cc656531c7917b83284` ; commit documentaire : `16e8f68cfe1f37d08fb8b5e6377bac2ad1863088`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite : poursuivre l'audit des gardes d'actions et de la provenance de l'identité, puis mettre à jour le journal après chaque lot fonctionnel.


### Sérialisation des acquisitions GMLAN et VAT

- La revue du HEAD courant confirme un durcissement complémentaire de `readFlexFuelVatCandidates` et `readGmlanIdentification` : chaque action capture l'état avant lecture et refuse le démarrage lorsqu'une lecture GMLAN, une lecture Mode 09, un relevé carburant ou une capture mémoire J2534 est déjà en cours. Cela évite de lancer deux acquisitions concurrentes sur le même contexte de diagnostic.
- Commit observé sur la branche : `cf2af6d757e61c530454d6c51369b4c1bf0d5d7b` (`fix(flexfuel): serialize identity and VAT acquisitions`). Revue statique du diff uniquement ; aucun test ou build.
- Ce verrou complète les prédicats UI et ViewModel consignés ci-dessus. Il ne constitue pas un profil OEM UDS et ne modifie pas les limites d'identification E39/E39A.


## 2026-12-25 — preuve Mode 09 obligatoire avant lecture GMLAN sur J2534

- Revue de la différence entre le transport J2534 et l'attribution physique du calculateur dans `canReadGmlanIdentification()` / `readGmlanIdentification()`.
- Défaut corrigé : la branche J2534 retournait « disponible » avant de vérifier le VIN Mode 09, le millésime décodé et le répondant ECM. L'interface imposait séparément la corroboration VIN, mais l'action ViewModel pouvait être appelée sans cette preuve. Le prédicat commun exige désormais, pour J2534 comme pour la route UDS profilée, un VIN Mode 09 physique égal au véhicule, une comparaison VIN concordante, le millésime VIN cohérent et le répondant standard 7E8 observé. L'action revalide ce prédicat avant toute lecture.
- J2534 reste un moyen de transport et n'est jamais considéré comme une preuve d'identité ECU. Aucun profil, DID ou service OEM ajouté.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`. Commit : `b1fd25768cf051871e6bc117139e1d054145d818`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


### Nettoyage du garde VIN physique du panneau d'audit

- La revue des actions UI après les derniers commits a trouvé plusieurs répétitions identiques du contrôle `modelYear` dans `physicalMatch` (ajouts successifs de la même condition). Le bloc a été ramené à une seule vérification de millésime pris en charge et de concordance avec le millésime VIN, sans modifier les autres conditions d'attribution physique.
- Fichier : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`.
- Commit : `5bab3b5209c760f44e1716388ca6a998fa84b333`.
- Lecture statique uniquement ; aucun test, build, compilation ou CI.


## 2026-12-25 — preuve Mode 09 obligatoire avant lecture GMLAN sur J2534

- Revue de la différence entre le transport J2534 et l'attribution physique du calculateur dans `canReadGmlanIdentification()` / `readGmlanIdentification()`.
- Défaut corrigé : la branche J2534 retournait « disponible » avant de vérifier le VIN Mode 09, le millésime décodé et le répondant ECM. L'interface imposait séparément la corroboration VIN, mais l'action ViewModel pouvait être appelée sans cette preuve. Le prédicat commun exige désormais, pour J2534 comme pour la route UDS profilée, un VIN Mode 09 physique égal au véhicule, une comparaison VIN concordante, le millésime VIN cohérent et le répondant standard 7E8 observé. L'action revalide ce prédicat avant toute lecture.
- J2534 reste un moyen de transport et n'est jamais considéré comme une preuve d'identité ECU. Aucun profil, DID ou service OEM ajouté.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`. Commit : `b1fd25768cf051871e6bc117139e1d054145d818`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


### Consolidation du correctif d'attribution VIN/OSID

- Une modification concurrente avait introduit une seconde fois le même contrôle d'année VIN dans `FlexFuelIdentityAuditPanel`. La condition a été ramenée à une seule vérification par le commit `5bab3b5209c760f44e1716388ca6a998fa84b333` ; le comportement final conserve les deux exigences (année prise en charge et année décodée concordante).
- Le doublon d'import de `FlexFuelObdParameterPlan` apparu lors du raccordement a été supprimé dans le commit `675f5f3bf6552321aa15542d75e34167caf03698`. L'import final est unique.
- Aucun test, build, compilation ou CI.


### Clarification visuelle de l'OSID GMLAN non attribué

- La revue des éléments visibles a relevé que le panneau affichait tout OSID GMLAN dont le VIN correspondait sous le libellé générique « GM operating system ID », même si son répondant CAN n'était pas celui du VIN Mode 09 ECM corroboré. L'observation brute reste visible, mais le libellé devient explicitement « observé, répondant non rattaché à l'ECM physique » tant que l'attribution 7E8 n'est pas établie. La couleur d'accent est réservée à l'observation attribuée.
- Raccordement effectué dans `FlexFuelIdentityAuditPanel.kt`, ressources EN `values/gmlan_strings.xml` et FR `values-fr/gmlan_strings.xml`.
- Commits : `cbf33d47184971ef337f1f59be248fbb73596ff5`, `1e6aa7b3380be0c8b2ee35e46326d10b90fc0788`, `fbb20bff286dbf296ad410f9a3664d83c5eb3750`.
- Aucun test, build, compilation ou CI.

## 2026-12-25 — disponibilité des actions de référence carburant

- Revue du bouton de mise en référence carburant dans Lfx2012FlexFuelCard et des gardes de pinLfx2012FuelReference / clearLfx2012FuelReference dans CalibrationViewModel.
- Défaut : le bouton pouvait être actif avec une mesure visible mais une licence absente, une lecture en cours/échouée, un contexte de session différent, un VIN ou répondant différent, ou une référence déjà épinglée. L'interface ne reflétait qu'une partie des prérequis du ViewModel.
- Ajout de canPinLfx2012FuelReference() et canClearLfx2012FuelReference(), réutilisés par les actions elles-mêmes. L'état est raccordé à Lfx2012FlexFuelCard ; le bouton Retain/Replace exige maintenant le prédicat complet et le bouton Clear exige son propre prédicat. La boîte de confirmation conserve le recontrôle au clic final.
- Fichiers : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt, app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt, app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt.
- Commits : 01a51cd7047ff908dac550fe295bc5d107668625 (gardes ViewModel), 82f67b79152475f6bdd4fd3e92a34f53c6fbb78a (boutons carte), 89f5a4a0593b17fe1934e1b56e5aadcd3bdf3f18 (raccordement UI).
- Lecture statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — raccordement des prédicats de référence carburant aux deux entrées UI

- Revue statique des deux points d'entrée de `Lfx2012FlexFuelCard` : onglet FlexFuel dédié et écran Calibration. Le correctif précédent avait ajouté les prédicats `canPinFuelReference` / `canClearFuelReference` au composant carte, mais le raccordement des paramètres nommés était incomplet : arguments dupliqués dans l'appel dédié et absence des deux arguments dans l'appel de l'écran Calibration.
- Correction : l'onglet dédié et l'écran Calibration transmettent chacun `viewModel.canPinLfx2012FuelReference()` et `viewModel.canClearLfx2012FuelReference()`. `CalibrationWorkspaceScreen` relaie les valeurs à `Lfx2012FlexFuelCard`. Les boutons Retain/Replace/Clear utilisent donc les prédicats réels aux deux emplacements ; les actions ViewModel revalident toujours les prérequis au clic.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt`.
- Commits : `535f2ee847a1fd6d8b36366f49bec8cdb409d2fb` (paramètres de la carte et relais Calibration), `ecbb55c26fcd557a4eaebd3bf2c90f3947089ddd` (premier raccordement des appels), `77b4ecad426e3cf77cb694de594c7d7c2d78c6f8` (déduplication et raccordement final des deux entrées).
- Contrôle statique après modification : deux appels UI, chacun avec exactement un prédicat Pin et un prédicat Clear ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — garde LFX dédiée et normalisation des preuves VIN

- Revue croisée du garde de lecture GMLAN, du garde d'épinglage d'identité, du panneau d'audit et de `Lfx2012FuelReadOnly.isTargetProfile`.
- Défaut de périmètre corrigé : le prédicat de disponibilité GMLAN reposait sur la présence d'un VIN physique corroboré et d'un transport, sans imposer lui-même que le véhicule sélectionné soit une Camaro Gen5 LFX 2012–2015. Le prédicat commun exige maintenant `isLfxFlexFuelIdentityVehicle`, ce qui empêche un appel direct de la fonction dédiée FlexFuel hors de son périmètre, y compris via J2534.
- Le prédicat d'épinglage de l'identité carburant vérifie désormais également le millésime VIN corroboré, le répondant Mode 09 standard 7E8, la normalisation VIN et l'absence d'épinglage identique. Le panneau et l'épinglage OS normalisent la comparaison VIN sans relâcher les exigences de correspondance.
- Fichiers modifiés : `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`. Commits : `41e8f03a7f6778216ec987930ef404231416592f`, `e2fa9339afb69a064140a23a219854b64edd690e`, `4d8f4f9a5ee03cf4b1044654cc20b5703b5a5a55`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limites inchangées : la lecture de carburant PID et l'épinglage de son fingerprint restent strictement 2012 LFX ; aucun profil OEM E39/E39A de production n'est qualifié. Les observations OSID/VAT ne constituent ni mesure d'éthanol ni autorisation d'écriture.


## 2026-12-25 — gardes d'effacement des références d'identité FlexFuel

- Revue des actions de suppression des références d'identité VIN/CALID/CVN et OSID dans `FlexFuelIdentityAuditPanel` et `CalibrationViewModel`.
- Défaut corrigé : les boutons Clear étaient désactivés pendant les acquisitions dans l'interface, mais les méthodes ViewModel pouvaient être appelées directement sans recontrôler l'état d'acquisition. Ajout de `canClearFlexFuelIdentityBaseline()` et `canClearFlexFuelOperatingSystemBaseline()`; les actions réutilisent leurs prédicats et les boutons reçoivent désormais ces mêmes disponibilités depuis `CamaroDiagApp`.
- L'effacement local reste possible sans licence Premium lorsqu'aucune acquisition n'est active ; il n'est pas assimilé à une opération ECU et ne touche aucune donnée véhicule distante. Il est refusé si aucune référence n'existe ou si une acquisition est en cours.
- Fichiers modifiés : `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `CamaroDiagApp.kt`.
- Commits : `2d257b1d5647a7d2acd46e21d513bdc64129be12`, `ef746fd0f35bc0e5c0331f36c04822f65a636cca`, `e66657c8005814a493aee6f57a53d8de1ce96d5e`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — désactivation du bouton Mode 09 pendant les acquisitions concurrentes

- Revue du bouton de lecture d'identification ECU dans la section véhicule de `CalibrationWorkspaceScreen`. Le ViewModel refusait déjà la lecture Mode 09 pendant une lecture UDS/DoIP, une lecture d'identité, GMLAN, un relevé carburant ou une capture mémoire J2534 ; le bouton ne reflétait qu'une partie de ces états et pouvait donc rester visuellement actif sans effet.
- Le bouton exige maintenant une connexion physique/J2534 et l'absence de `consoleBusy`, UDS, DoIP, Mode 09, GMLAN, relevé carburant et capture mémoire J2534. Les gardes du ViewModel restent la seconde ligne de défense.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`. Commit : `c1668ad887585bcf30c25804e502a8c8a9e5249f`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


### Conservation du rapport VAT pendant le sélecteur d'export

- Revue du chemin d'export CSV VAT dans `FlexFuelIdentityAuditPanel` : le rapport est correctement figé avant ouverture du sélecteur SAF, mais son instantané était conservé avec `remember` uniquement. Une recréation de l'activité pendant que le sélecteur système est ouvert pouvait donc perdre le CSV en attente alors que le résultat du sélecteur revenait ensuite.
- Correction : `pendingVatCsv` utilise maintenant `rememberSaveable`, afin de restaurer l'instantané texte lors d'une recréation d'activité et de permettre au callback du sélecteur de terminer l'écriture du rapport initial, même si le véhicule ou l'écran a changé entre-temps.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`. Commit : `25fd261206659f6f4ca3fa229be66198da41a2d0`.
- Lecture statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limite : si l'utilisateur annule le sélecteur, aucun fichier n'est créé et l'instantané est libéré au retour du callback ; aucun contenu VAT n'est envoyé automatiquement.


## 2026-12-25 — sérialisation complète des acquisitions FlexFuel et des canaux UDS/DoIP

- Revue croisée des entrées d'acquisition dans `CalibrationViewModel`, de la carte LFX partagée entre l'onglet FlexFuel et l'écran Calibration, et du panneau d'audit E39/E39A.
- Défaut corrigé : la lecture du snapshot carburant 2012 ne refusait pas explicitement une lecture GMLAN, une capture mémoire J2534, une lecture UDS ou une session DoIP déjà active. Les gardes de démarrage de `readLfx2012FuelSnapshot`, `readFlexFuelIdentification` et `readCalibrationIdentification` vérifient maintenant ces états en plus des autres acquisitions concurrentes.
- Les actions GMLAN et VAT ont été alignées sur les mêmes états de contention UDS/DoIP. La carte LFX dans l'écran Calibration transmet maintenant un état `busy` couvrant toutes les acquisitions d'identité, carburant, UDS, DoIP et mémoire J2534. Le bouton GMLAN de l'écran Calibration tient également compte d'une session DoIP active.
- Le panneau d'audit inclut directement les états UDS et DoIP dans son verrou local, sans dépendre uniquement du booléen transmis par son parent. L'onglet FlexFuel agrège également les acquisitions d'identité Mode 09, GMLAN, carburant et mémoire J2534 dans son état occupé.
- Fichiers modifiés : `CalibrationViewModel.kt`, `CamaroDiagApp.kt`, `CalibrationWorkspaceScreen.kt`, `FlexFuelIdentityAuditPanel.kt`.
- Commits : `d5086c40b751f7f7836b01adeac56b163e5c29ee`, `acf589450393f33098e53e3b5ef7c8ea70717a64`, `418c7d2a15c5dd51febc0d9531472e51678fbb64`, `ddf6c2fca5e448d0a8ba6a800dc292baa186045d`, `bf83a86ac8f652361bb5f464ad43959ef8c722c5`, `b1b4875edaed57ef2a1d4d2f49f5788b9b14dc4f`.
- Lecture statique uniquement : aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limites inchangées : le verrou d'admission n'ajoute aucun DID/profil OEM ; aucun profil E39/E39A de production n'est qualifié. Les lectures VAT/OSID restent des observations, pas une mesure d'éthanol ni une activation.


## 2026-12-25 — revalidation des actions d'épinglage et d'effacement dans les dialogues FlexFuel

- Audit statique complémentaire des actions d'épinglage/effacement dans `FlexFuelIdentityAuditPanel` et du dialogue de remplacement de référence carburant dans `CalibrationWorkspaceScreen`.
- Défaut corrigé dans le panneau d'identité : les quatre actions locales OSID et fingerprint VIN/CALID/CVN ne tenaient pas compte du verrou global `busy` transmis par l'écran (campagne fonctionnelle, acquisition diagnostique, balayage OBD, audit kilométrique, moniteur CAN/DoIP, lectures UDS/DoIP). Elles reprennent maintenant `!busy` en plus de leurs prédicats ViewModel dédiés. Cela évite de laisser ces actions activables pendant une autre opération diagnostique, sans confondre l'effacement local avec une commande ECU.
- Défaut corrigé dans le dialogue de remplacement de la référence carburant : le bouton de confirmation restait actif après l'ouverture du dialogue même si le contexte d'acquisition ou la mesure avait changé. Il revalide maintenant `!busy`, `canPinFuelReference`, la présence d'une mesure rapportée, l'identifiant temporel différent de la référence et l'absence de lecture carburant en cours. Le ViewModel conserve son propre contrôle au clic.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`.
- Commits : `4e9361e97da88464f5ae0485c060c8865e29540f`, `fa46ef1843928c7431b1c4f3381941c6451e3741`.
- Lecture statique des conditions et raccordements uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limites restantes : profil OEM E39/E39A de production et capture UDS complète VIN/OSID/Hardware Part Number/Calibration ID/CVN toujours absents. Aucune hypothèse VAT ne devient une mesure ou une activation.


## 2026-12-25 — propagation du délai de lecture dans les sessions UDS profilées

- Revue statique de `ProfiledUdsReadSession.open(UdsClient, ...)`, `UdsReadOnlyClient` et du client UDS délégué dans `UdsClient.kt`.
- Défaut corrigé : la surcharge de session Android acceptait un `timeoutMs` explicite, mais construisait son lecteur délégué avec le délai par défaut de 3 000 ms. Le délai demandé n'était donc pas propagé aux lectures DID d'identité ; la configuration pouvait diverger silencieusement entre la session réservée et son lecteur.
- `UdsReadOnlyClient` transmet maintenant son budget borné à la lecture DID déléguée. `UdsClient` vérifie que ce délai reste dans le budget maximal configuré sur le transport et applique ce délai à l'échange UDS. La session profilée utilise le minimum entre le délai demandé et le budget réel du client sous-jacent : elle peut raccourcir l'attente, mais ne peut pas prolonger artificiellement le timeout du transport.
- Aucun changement de DID, d'adresse, de profil OEM, de format d'identité ou de capacité d'écriture. La voie reste strictement en lecture seule ; aucun transport parallèle n'est créé.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/UdsClient.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt`.
- Commits : `f7cc5302112662bfb5fb98f00935150877be8873`, `7290bdd127188ef4fcbd100bacabee99acf1bd6f`, `29b89ab975050490cd1b829255b6668f015ba193`, `441d6d7485c007a14a5e9861e3ff9bd8466e5d85`.
- Relecture statique uniquement après publication des modifications. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Blocages inchangés : aucun profil OEM E39/E39A de production sourcé pour LFX 2012–2015 ; aucune capture UDS physique complète raccordée à l'interface tant que ce profil n'existe pas. La prochaine tâche doit poursuivre la traçabilité/provenance de session et la qualification de l'acquisition sans fabriquer de DID ni de profil.


### Verrouillage symétrique des lectures mémoire J2534, UDS et DoIP

- La revue des chemins inverses a montré que la capture mémoire J2534 et certains contrôles UDS/DoIP pouvaient encore être présentés comme disponibles pendant une acquisition FlexFuel, même si les gardes FlexFuel avaient été renforcés.
- `captureJ2534Memory` refuse désormais de démarrer pendant une lecture Mode 09, GMLAN, carburant, UDS, DoIP ou signal OBD-B, en plus de sa propre capture et du blocage de campagne.
- Les champs et boutons DoIP, UDS DID/DTC et capture mémoire J2534 de `CalibrationWorkspaceScreen` reflètent maintenant les mêmes états de contention. Les opérations mémoire restent read-only et leur politique d'accès existante n'est pas modifiée.
- Fichiers modifiés : `CalibrationViewModel.kt`, `CalibrationWorkspaceScreen.kt`. Commits : `8a0a9ce107e5412265b29b6aea0a889f91bcab6a`, `b7f4f9c112ec3c79336f173b16711102340c4751`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


### Précision sur la référence du capteur éthanol LFX

- Revue documentaire du catalogue capteurs affiché dans `FlexFuelSensorRecommendationPanel` et `FlexFuelSensorCatalog`, avec comparaison de la fiche du kit DSX 2012–2015 Camaro LFX et du catalogue d'applications officiel Continental.
- Constat : DSX indique que son kit LFX comprend un capteur GM Flex Fuel d'origine, mais ne publie pas son numéro de pièce. Le catalogue Continental associe bien SE1004S à GM 13577429, mais sa liste d'applications publiée ne cite pas la Camaro LFX 2012–2015. La référence était déjà marquée « candidate » et non confirmée ; le texte UI a été précisé pour dire explicitement qu'il ne s'agit pas d'une compatibilité de kit vérifiée.
- Ressources modifiées : `app/src/main/res/values/flexfuel_sensor_strings.xml` et `app/src/main/res/values-fr/flexfuel_sensor_strings.xml`. Commits : `9bc697e60d9667ed710fe6f67f526e62a64bbc19`, `df08adef005e482f8ee81b5e9b4ef801f05f7983`.
- Sources documentaires : fiche fournisseur DSX (kit Camaro LFX) et catalogue officiel Continental « OE Flex Fuel Sensors Application Coverage » (SE1004S / 13577429, applications publiées). Ces sources ne permettent pas d'attribuer le 13577429 au kit DSX ni de certifier son montage sur le LFX.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — exclusion des acquisitions DoIP/OBD concurrentes dans les gardes FlexFuel

- Revue croisée des entrées ViewModel de relevé PID carburant 2012, lecture d'identité GMLAN et lecture de candidats VAT. Les états `doIpGatewayReading` et `isObdbSignalReading` étaient bloqués par l'interface globale mais absents de plusieurs gardes ViewModel ; un appel direct ou un événement différé pouvait donc démarrer une acquisition FlexFuel pendant ces opérations.
- Les prédicats de disponibilité GMLAN/VAT et les méthodes d'acquisition GMLAN/VAT refusent maintenant également ces deux états. Le relevé physique carburant 2012 applique les mêmes gardes. Les prédicats d'effacement des références d'identité VIN/CALID/CVN et OSID refusent aussi l'effacement pendant UDS, DoIP, découverte de passerelle DoIP ou acquisition de signaux OBD.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`. Commits : `c124a50f4cacbeb118c328ac3700d67ab76a4d3a` (effacement) et `4b722789db9475f76be97d17720c7912473dc7c4` (admission des acquisitions).
- Lecture statique des états et raccordements uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Les lectures restent bornées aux politiques et transports déjà définis ; aucun DID, service, profil ou comportement OEM n'a été ajouté.


### Extension du budget profilé aux lectures DTC

- La même divergence de délai concernait les lectures DTC exposées par `ProfiledUdsReadSession` : elles passaient par le client délégué avec son délai par défaut, au lieu du budget borné de la session.
- Ajout d'une surcharge interne de lecture DTC avec délai explicite, validation contre le budget maximal configuré sur le client et propagation par `UdsReadOnlyClient`. Les chemins DID d'identité et DTC respectent maintenant le même budget profilé borné.
- Fichiers : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/UdsClient.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt`.
- Commits : `63c2e26005b2bc8c03a8c583639bfec6918eb84f`, `75e4143305780888c6d2895c11b40dd03e1a44ac`.
- Relecture statique uniquement ; aucun test, build, compilation, CI ou communication ECU.


## 2026-12-25 — disponibilité réelle du bouton de lecture d'identité ECU

- Audit du bouton `Lire les identifiants ECU` dans `Lfx2012FlexFuelCard`, partagé entre l'onglet FlexFuel et l'écran Calibration. Le bouton reposait sur la connexion et les indicateurs busy, mais ne reflétait pas le contrôle Premium et le blocage de campagne de `readCalibrationIdentification` / `readFlexFuelIdentification`. Il pouvait donc être visuellement actif alors que l'action ViewModel retournait immédiatement.
- Ajout dans `CalibrationViewModel` d'un prédicat commun `canStartCalibrationIdentityRead()`, exposé via `canReadCalibrationIdentification()` et `canReadFlexFuelIdentification()`. Il vérifie licence Premium, campagne non bloquée, absence de lecture Mode 09/GMLAN/carburant/J2534/UDS/DoIP et disponibilité d'un canal OBD ou d'un pont J2534.
- Raccordement du prédicat correspondant aux deux entrées UI : onglet FlexFuel dédié et écran Calibration. Le composant partagé désactive désormais le bouton tant que le prédicat ViewModel n'autorise pas réellement l'action ; il conserve en plus ses vérifications de connexion et d'état local.
- Fichiers modifiés : `CalibrationViewModel.kt`, `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`.
- Commits : `4cfce8aa9b986445091a1e22c1fd4a92b35a92e5`, `a86e57241803cadf21517c5c28591d85b2f75eab`, `734a397e849e67fe8a8f90133ddb46e0ce1c5e54`.
- Contrôle statique des deux appels et du paramètre transmis uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Limites restantes : le prédicat indique seulement si une lecture d'identité peut démarrer ; il ne qualifie pas E39/E39A et n'autorise aucune écriture. Profil OEM de production et capture UDS complète toujours manquants.


### Références carburant — cohérence des actions locales avec les acquisitions

- Extension du même audit aux actions Retain/Replace/Clear de la référence carburant LFX 2012. Les prédicats ViewModel Pin et Clear vérifient maintenant aussi les acquisitions Mode 09, GMLAN, capture mémoire J2534, UDS, DoIP, découverte DoIP et signaux OBD, en plus du relevé carburant. L'interface FlexFuel les désactivait déjà via `fuelBusy`; les actions ViewModel sont désormais cohérentes pour les appels directs et événements différés.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`. Commit : `acd2917e595275870417459a43cfdf74f4539014`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


### Disponibilité du bouton d'export des identifiants ECU

- L'audit du bouton d'export du fingerprint ECU a révélé une divergence : l'interface se basait uniquement sur `state.canExportIdentification`, alors que l'action `exportEcuIdentification` exige aussi une licence Premium et un compte authentifié. En l'absence de licence/session, le bouton pouvait rester actif puis l'action retourner sans export.
- Ajout de `canExportEcuIdentification()` dans le ViewModel, qui exige Premium, UID de compte non vide et observation exportable. L'action revalide maintenant également l'UID non vide. Le prédicat est raccordé à la carte LFX partagée dans l'onglet FlexFuel et l'écran Calibration ; l'export reste un rapport d'identification en lecture seule, jamais un backup mémoire ni une autorisation d'écriture.
- Fichiers modifiés : `CalibrationViewModel.kt`, `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`. Commits : `a412e55034d808e8fd31d93ef487f8d3483f8f24`, `0f0c8090cbab46f4fdd8dc199bfd1a7bc822bb10`, `3c300bbea1c0bca029ccc2ce37d75b654f2518d2`.
- Vérification statique du prédicat et des deux raccordements UI uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — correction de la description du banc synthétique de premier essai

- Relecture croisée de `FirstWriteBench.kt`, du raccordement `FunctionalTestsScreen.kt` → `CamaroDiagApp.kt` et des ressources EN/FR.
- Le bouton de la page **Tests fonctionnels** exécute `FirstWriteLoopbackBench` sur un `OwnerObdSimulator` local via `127.0.0.1` et un socket TCP de boucle locale ; il ne se connecte ni à un émulateur firmware externe, ni à un adaptateur, ni à un véhicule.
- Les ressources EN/FR indiquaient à tort un DID `F1A0`, une valeur `5AA5` et l'absence de serveur TCP. Le scénario réellement codé utilise le DID fictif temporaire `F200`, écrit l'octet RAM `01`, relit puis restaure `00`, via le serveur TCP local.
- Correction des descriptions et avertissements EN/FR pour correspondre au transport local, au DID et aux valeurs réellement utilisés, tout en distinguant explicitement l'absence de serveur TCP externe et de toute communication physique.
- Aucun code de transport ECU, profil OEM, service ou comportement d'écriture physique modifié. Aucun test, build, CI, communication ECU ou essai physique exécuté.
- Le banc reste une répétition logicielle synthétique ; l'intégration à un émulateur firmware externe demeure distincte et non réalisée faute de protocole/interface externe documenté.


## 2026-12-25 — raccordement du bouton au véritable banc de boucle locale

- L'inspection statique du chemin UI `FunctionalTestsScreen` → `CamaroDiagApp` → `MainViewModel` → `FirstWriteBench.kt` a révélé un appel résiduel à `FirstWriteBench.run()`, alors que l'objet effectivement défini et implémenté dans le fichier est `FirstWriteLoopbackBench`.
- Correction du point d'entrée `MainViewModel.runFirstWriteBench()` pour appeler `FirstWriteLoopbackBench.run()`. Le bouton existant est ainsi raccordé au nom réel de l'implémentation et non à un objet inexistant.
- Aucun changement au scénario synthétique, aux commandes, aux protections d'écriture ou au transport physique. Ce banc demeure exclusivement un simulateur TCP de boucle locale, sans émulateur firmware externe ni véhicule.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`, présent journal.
- Vérification statique des déclarations et références uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.
- À confirmer lors de la validation groupée 2.1.2 : compilation/intégration et exécution réelle du bouton. La session ne revendique pas cette validation.


## 2026-12-25 — verrou de session du compte pour l'export d'identité ECU

- Revue du parcours d'export JSON depuis les deux écrans LFX, du prédicat ViewModel jusqu'à la publication du fichier.
- Défaut corrigé : le bouton et l'action d'export vérifiaient la présence d'un UID local et le niveau Premium, mais ne confirmaient pas que cet UID correspondait encore à la session Firebase Auth actuellement ouverte. En cas de désynchronisation temporaire entre l'état de compte propagé à l'application et la session Auth active, l'export pouvait rester présenté comme disponible ou poursuivre son travail avec un contexte de compte périmé.
- Le prédicat canExportEcuIdentification() et le garde current() de l'export exigent maintenant canResumeExport(accountGeneration, owner), qui vérifie simultanément la génération de session et l'UID du compte Auth actif. Le contrôle est répété avant la construction/publication du rapport via le garde existant beforePublish.
- Le périmètre reste un export local d'identifiants en lecture seule. Aucun appel réseau, changement de configuration Firebase, lecture ECU, écriture ECU ou modification de licence n'est ajouté.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt et présent journal.
- Vérification statique des gardes et de leur usage uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.
- État : export mieux verrouillé contre un changement/décalage de compte ; le profil OEM E39/E39A et la qualification FlexFuel restent distincts et non terminés. Validation logicielle groupée réservée au jalon 2.1.2.


## 2026-12-25 — alignement du bouton d'export GMLAN sur le verrou de compte

- Inspection du second bouton d'export situé dans la carte GMLAN/J2534 de l'écran Calibration. Contrairement au bouton d'export situé dans le panneau d'audit LFX, celui-ci utilisait uniquement `state.canExportIdentification` et ignorait le prédicat de compte/licence `canExportEcuIdentity` pourtant fourni par le ViewModel.
- Correction de l'état `enabled` pour exiger simultanément le prédicat de compte/licence et la disponibilité de l'observation. Le callback conserve son garde de sélection du dossier et le ViewModel revalide la session active avant de publier le rapport.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`.
- Contrôle statique du paramètre transmis depuis `CamaroDiagApp` et des deux conditions du bouton uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.
- État : les deux boutons d'export visibles dans Calibration utilisent désormais le même verrou de disponibilité. L'export reste un rapport d'identification en lecture seule ; la qualification OEM E39/E39A et la validation physique restent incomplètes.


## 2026-12-25 — cohérence des verrous de lecture d'identité

- Audit croisé du prédicat partagé `canStartCalibrationIdentityRead()` et des gardes d'entrée de `readFlexFuelIdentification()` / `readCalibrationIdentification()`.
- Défaut corrigé : les acquisitions de découverte DoIP (`doIpGatewayReading`) et de signaux OBDb (`isObdbSignalReading`) n'étaient pas incluses dans les gardes de disponibilité/entrée de lecture d'identité. Le bouton pouvait donc être annoncé disponible ou lancer une acquisition concurrente pendant ces opérations, alors que les autres chemins GMLAN et captures protègent déjà ces états.
- Ajout des deux états occupés au prédicat commun et aux deux gardes d'entrée ; les lectures FlexFuel et Calibration refusent maintenant de démarrer tant qu'une de ces opérations est active.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Contrôle statique des trois chemins d'entrée uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.
- État : disponibilité et exécution des lectures d'identité mieux synchronisées avec les acquisitions DoIP/OBDb ; la validation de comportement reste réservée au jalon 2.1.2.


### Raccordement du bouton de lecture d'identité à son prédicat ViewModel

- La revue du même parcours a montré que le bouton principal de lecture d'identifiants dans Calibration recevait `canReadIdentification`, mais ne l'utilisait pas dans son état `enabled`. Il se basait sur une liste locale d'états occupés, différente du garde ViewModel, ce qui pouvait afficher une action disponible alors que le ViewModel la refusait.
- Le bouton exige maintenant le prédicat ViewModel `canReadIdentification` en plus des conditions locales de connexion/console, et bloque explicitement la découverte DoIP et la lecture de signaux OBDb.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`.
- Contrôle statique du paramètre transmis depuis `CamaroDiagApp`, du prédicat partagé et du bouton uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.



## 2026-12-25 — alignement des actions de mémorisation des références d'identité

- Revue croisée des actions locales de mémorisation des références VIN/CALID/CVN et OSID avec leurs actions de suppression et les acquisitions actives.
- Défaut corrigé : les prédicats `canPinFlexFuelIdentityBaseline()` et `canPinFlexFuelOperatingSystemBaseline()` ne bloquaient pas les lectures UDS, DoIP, découverte de passerelle DoIP et signaux OBDb. Les actions de suppression appliquaient déjà ces exclusions ; un appel direct ou un événement différé pouvait donc mémoriser une référence pendant une acquisition concurrente.
- Les deux prédicats de mémorisation exigent maintenant l'absence des mêmes états occupés. Les méthodes d'action continuent de revalider leur prédicat immédiatement avant la mise à jour locale.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Contrôle statique : comparaison des gardes Pin/Clear et vérification des deux prédicats raccordés. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : les actions de mémorisation et de suppression des deux références d'identité partagent désormais les exclusions UDS/DoIP/OBDb. La qualification OEM E39/E39A et la validation physique restent incomplètes.



## 2026-12-25 — publication atomique des références d'identité FlexFuel

- Revue du chemin d'action « Retenir » après l'alignement des prédicats Pin/Clear : la validation du prédicat et la publication de la référence étaient deux opérations distinctes. Une nouvelle observation ou un changement de contexte pouvait s'intercaler entre la lecture de l'identité et la mise à jour de la référence.
- Correction de `pinFlexFuelIdentityBaseline()` et `pinFlexFuelOperatingSystemBaseline()` : capture préalable du véhicule, de la génération de compte et de la génération de connexion ; la mise à jour atomique du StateFlow revalide ensuite l'identité observée, la référence précédente, l'état d'inactivité, l'attribution physique VIN/ECM 7E8, l'absence de simulation, la licence et le contexte courant.
- Une observation remplacée, une acquisition concurrente ou un changement de véhicule/compte/connexion empêche maintenant la mémorisation de la référence. Les références restent locales et comparatives ; elles ne qualifient ni le firmware ni une autorisation d'écriture.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, présent journal.
- Contrôle statique : comparaison des conditions d'admission initiales et des conditions revalidées dans les deux mises à jour atomiques. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : la mémorisation VIN/CALID/CVN et OSID refuse les observations périmées au moment de publier la référence. Qualification OEM E39/E39A, profils d'activation et validation physique restent incomplets.



## 2026-12-25 — suppression conditionnelle des références d'identité FlexFuel

- Extension de la protection atomique aux actions « Supprimer la référence » VIN/CALID/CVN et OSID. Le contrôle initial de disponibilité ne suffisait pas à empêcher un événement différé de supprimer une référence qui aurait été remplacée entre-temps.
- Les deux actions capturent maintenant la référence visée puis ne l'effacent dans le StateFlow que si cette même référence est encore présente et si aucune acquisition d'identité, carburant, mémoire J2534, UDS, DoIP, découverte DoIP ou OBDb n'est active.
- Le comportement UI reste inchangé ; les suppressions locales ne touchent ni les archives BIN ni les observations brutes. Aucun droit d'écriture ECU n'est impliqué.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, présent journal.
- Contrôle statique : les deux actions Pin atomiques et les deux actions Clear conditionnelles utilisent maintenant une vérification au moment de la mutation. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : cycle Retenir/Remplacer/Supprimer des deux références protégé contre les actions différées et les acquisitions concurrentes ; la validation physique et la qualification OEM E39/E39A restent à effectuer.


## 2026-12-25 — correction des gardes internes des acquisitions GMLAN et VAT

- Relecture des prédicats d'admission et des fonctions `readGmlanIdentification()` / `readFlexFuelVatCandidates()`.
- Défaut bloquant : après avoir positionné `isGmlanReading=true`, les deux opérations rappelaient leur prédicat public, lequel refuse par conception toute lecture déjà en cours. Les gardes internes annulaient donc leur propre acquisition avant ou pendant l'échange.
- Séparation explicite entre admission UI (`allowOwnRead=false`) et continuation de l'opération propriétaire (`allowOwnRead=true`). La continuation exige que l'état occupé soit bien actif pour cette opération, tout en conservant les exclusions de toutes les autres acquisitions, la licence, le contexte véhicule, l'identité Mode 09, l'absence de simulation et les capacités transport.
- Les appels UI et les contrôles avant démarrage restent inchangés ; seuls les contrôles internes après réservation utilisent le prédicat de continuation. Aucun DID, service, profil OEM, ordre ECU ou comportement de qualification n'est modifié.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt` et présent journal.
- Vérification statique des chemins d'admission/continuation uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.
- État : défaut logiciel des gardes internes corrigé dans le code source ; validation intégrée réservée au jalon 2.1.2. La qualification OEM E39/E39A et l'activation réelle restent non établies.


## 2026-12-25 — invalidation complète des acquisitions GMLAN / VAT

- Revue du cycle d'annulation de `gmlanIdentityJob` et de ses appels d'invalidation.
- Défaut : `invalidateGmlanIdentity()` augmentait la génération et annulait le job, mais ne libérait pas `isGmlanReading` et ne supprimait pas les observations physiques liées à la session invalidée. Le `finally` des jobs ne pouvait pas corriger cela, car son garde `current()` devient faux précisément lors de l'invalidation.
- Correction : l'invalidation libère maintenant immédiatement l'état occupé et efface les observations GMLAN, VAT et OSID courant ainsi que leurs états d'échec. Les références comparatives explicitement épinglées ne sont pas modifiées.
- Cette remise à zéro évite de bloquer durablement les actions de lecture après un changement de contexte et empêche de présenter comme actuelles des observations issues d'une connexion/identité invalidée. L'annulation reste générationnée ; aucun résultat tardif de l'ancien job ne peut être publié par ses gardes existants.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt` et présent journal.
- Contrôle statique uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : cycle logiciel d'invalidation et nettoyage de l'observation courante corrigé ; la validation intégrée reste réservée au jalon 2.1.2. La qualification OEM E39/E39A et la validation physique restent en attente.



## 2026-12-25 — audit du nettoyage d'identité aux transitions de transport

- Relecture du point central `ConnectionViewModel.nextConnectionGeneration()` et de ses appelants. Ce point de transition incrémente la génération, invalide déjà les acquisitions Mode 09, GMLAN/VAT et mémoire J2534, invalide les lectures UDS/DoIP, puis efface les observations courantes avant le changement de transport.
- Les chemins `MainViewModel.reportConnectionLoss()`, `disconnectSelectedAdapter()`, la connexion J2534 de remplacement et les autres transitions d'adaptateur passent par ce point central. Les appels d'invalidation supplémentaires initialement envisagés dans ces méthodes ont été retirés afin de ne pas incrémenter inutilement les générations ni annuler deux fois les mêmes jobs.
- Renforcement conservé dans `CalibrationViewModel.invalidateCalibrationIdentity()` : la méthode libère elle-même `isReading`, efface VIN, CALID, CVN, attribution ECM, comparaison VIN et observations courantes lorsque son job est invalidé. Les références comparatives explicitement épinglées sont conservées.
- Fichiers modifiés dans le lot final : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt` et présent journal. Les fichiers `MainViewModel.kt` et `ConnectionViewModel.kt` ne conservent aucune invalidation redondante.
- Contrôle statique : lecture du point central et de ses appels sur les transitions de connexion/déconnexion, puis inspection des gardes de publication Mode 09 et GMLAN/VAT. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.
- État : nettoyage des preuves d'identité rattaché à la génération de transport et renforcé dans l'invalidation Mode 09 ; validation intégrée réservée au jalon 2.1.2. La qualification OEM E39/E39A et la validation physique restent en attente.



## 2026-12-25 — alignement des gardes FlexFuel avec les transitions J2534

- Défaut : les prédicats FlexFuel Mode 09, GMLAN et VAT ainsi que les gardes des actions de lecture ne tenaient pas compte de `isJ2534BridgeConnecting`. Une lecture pouvait donc être présentée comme disponible pendant la négociation d'un nouveau transport J2534. Le panneau local omettait aussi les états DoIP passerelle et OBDb dans son calcul visuel `acquisitionBusy`, alors que le ViewModel les refusait.
- Correction : ajout de l'état de connexion J2534 aux prédicats d'admission partagés et aux gardes d'action Mode 09, GMLAN et VAT. Le même état bloque la mémorisation d'une référence FlexFuel pendant la transition.
- Correction UI : le panneau FlexFuel tient désormais compte de la connexion J2534, de la lecture DoIP passerelle et de l'acquisition OBDb avant d'activer les commandes de lecture.
- Aucun protocole, DID, paramètre OEM, profil de programmation ou droit d'écriture n'a été ajouté. Aucune lecture ECU réelle, écriture, test, build, compilation, CI ou accès Firebase n'a été exécuté.
- État : admission des acquisitions et disponibilité visuelle mieux alignées sur l'état réel du transport ; validation intégrée réservée au jalon 2.1.2. Qualification OEM E39/E39A et validation physique restent en attente.



- Complément de cohérence UI : le panneau FlexFuel exige aussi que le VIN observé passe la même admission Camaro spécifique que le ViewModel et que le responder Mode 09 7E8 soit présent. Cela évite d'afficher la lecture GMLAN comme disponible si le ViewModel la refuserait faute d'attribution physique ECM.



- Extension du même verrou au relevé carburant LFX 2012 : le démarrage du relevé, l'action de mémorisation de référence et la suppression de référence refusent désormais une transition J2534 en cours. Le verrou `fuelBusy` du tab FlexFuel inclut également cette transition ainsi que DoIP passerelle et OBDb ; les deux cartes du tab affichent donc le même état d'occupation.



## 2026-12-25 — réévaluation du raccordement UDS profilé FlexFuel

- Relecture du point d'intégration de `ProfiledUdsReadSession` dans `BluetoothObdManager`. Le chemin `withSelectedProfiledUdsReadSession()` réutilise le `UdsClient` déjà réservé par `withSelectedUdsReadSession()` et `scanSelectedProfiledUdsModules()` le raccorde à `ProfiledUdsModuleInventory.scanSessions()`. Le blocage de transport RawCanFrameTransport décrit dans le relevé historique n'est donc plus actuel.
- Le raccordement UI/ ViewModel reste incomplet, mais ne doit pas être activé sans profil OEM de production E39/E39A 2012 LFX contenant les six DID d'identité exacts et leurs sources documentaires. Aucun profil de test ni DID saisi manuellement ne doit être promu.
- Mise à jour de `docs/FLEXFUEL_FIRST_PHYSICAL_WRITE_BLOCKER.md` pour distinguer le blocage de transport résolu du blocage OEM toujours actif.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase exécuté.


## 2026-12-25 — invalidation autonome du relevé carburant LFX

- Défaut de cohérence : `clearFuelAcquisition()` incrémentait la génération, annulait le job et vidait l'historique, mais ne libérait pas lui-même `isFuelSnapshotReading` et ne supprimait pas le snapshot courant ni son résumé. Les appelants principaux compensaient en réinitialisant séparément le StateFlow dans `MainViewModel`, ce qui répartissait une seule transition d'invalidation entre deux propriétaires.
- Correction : `CalibrationViewModel.clearFuelAcquisition()` possède maintenant l'invalidation complète : nouvelle génération, annulation du job, purge de l'historique et remise à zéro atomique de l'état de lecture, du snapshot courant, du compteur, du résumé et de l'erreur.
- `MainViewModel.invalidateFuelHistoryForConnectionChange()` délègue désormais cette transition au propriétaire de l'acquisition au lieu de dupliquer la remise à zéro. Les autres nettoyages de contexte conservent leurs réinitialisations globales déjà nécessaires.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt` et présent journal.
- Contrôle statique : vérification des deux appelants de `clearFuelAcquisition()`, de l'ordre génération/annulation/purge/publication et de l'absence de réinitialisation concurrente du même relevé dans le délégataire. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : l'invalidation du relevé carburant LFX est désormais autonome dans son ViewModel ; la validation intégrée reste réservée au jalon 2.1.2. La qualification OEM E39/E39A et la validation physique restent en attente.


## 2026-12-25 — verrouillage des références d'identité pendant la connexion J2534

- Relecture des quatre actions de référence FlexFuel (retenir/supprimer VIN-CALID-CVN et OSID) et de leurs mutations atomiques dans `CalibrationViewModel`.
- Défaut corrigé : les prédicats publics de suppression des références, le prédicat de mémorisation OSID et plusieurs revalidations au moment de la mutation ne tenaient pas compte de `isJ2534BridgeConnecting`. Une action différée pouvait donc modifier une référence pendant la négociation d'un nouveau transport, même si les gardes d'autres acquisitions étaient déjà actives.
- Ajout du même verrou de transition J2534 aux prédicats et aux contrôles atomiques des quatre actions. La mémorisation/suppression ne peut plus être publiée tant que la connexion J2534 est en cours ; les références déjà épinglées restent comparatives et locales.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Vérification statique uniquement : relecture des sept gardes ajoutées dans les quatre actions. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : le verrou de transition J2534 est maintenant cohérent entre disponibilité UI et mutation atomique pour les références FlexFuel VIN/CALID/CVN et OSID. La qualification OEM E39/E39A et la validation physique restent incomplètes.
- Commit code : `611bbfe380574dee4c6f008389b93b8b30561474`. La branche a ensuite avancé de deux commits supplémentaires ; les gardes sont toujours présentes dans le fichier à la tête actuelle.


## 2026-12-25 — publication protégée des références carburant LFX

- Audit du cycle Retenir/Supprimer de la référence de relevé carburant LFX 2012, après centralisation de l'invalidation de session.
- Défaut corrigé : les actions appelaient `fuelHistory.pinLatest()` ou `clearReference()`, puis publiaient le résumé dans le StateFlow sans revérifier le contexte. Un événement différé pouvait donc republier un résumé d'une session après un changement de connexion, de véhicule ou de compte ayant déjà vidé l'historique.
- Les deux actions capturent maintenant l'échantillon/résumé, le véhicule et les générations compte/connexion/acquisition. La publication StateFlow est conditionnée à la persistance du même contexte et des mêmes observations, ainsi qu'à l'absence d'acquisition ou de transition transport. Une invalidation intervenue entre l'action et sa publication empêche donc l'affichage du résultat ancien.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Contrôle statique : relecture des gardes de contexte avant mutation et avant publication pour les deux actions. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : publication des références LFX protégée contre les événements différés après invalidation ; validation intégrée réservée au jalon 2.1.2. La qualification OEM E39/E39A et la validation physique restent incomplètes.


## 2026-12-25 — revalidation complète des gardes de référence carburant

- Complément à la correction de publication protégée : les mutations différées de référence LFX revalident maintenant aussi les acquisitions Mode 09 et GMLAN dans leur état courant, et la référence carburant est liée au profil d'accès de la session capturée.
- Défaut corrigé : les prédicats initiaux bloquaient Mode 09/GMLAN, mais les gardes atomiques des callbacks ne répétaient pas ces deux exclusions. Le contrôle de contexte de la référence à mémoriser ne vérifiait pas non plus un changement de profil d'accès sans changement de compte/connexion.
- Les actions Retenir et Supprimer vérifient maintenant le même ensemble d'états occupés au moment de publier, et le profil d'accès reste identique entre capture et publication. L'admission de la lecture physique et les données de l'historique ne sont pas modifiées.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Contrôle statique : comparaison des gardes initiales et des gardes de mutation, relecture des deux actions et des champs de génération capturés. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : cycle Retenir/Supprimer LFX cohérent avec les acquisitions concurrentes et le profil de session ; validation intégrée réservée au jalon 2.1.2. La qualification OEM E39/E39A et la validation physique restent incomplètes.


## 2026-12-25 — suppression de référence liée à l'observation affichée

- Audit du parcours de suppression de la référence carburant LFX après protection des publications différées.
- Défaut corrigé : `clearLfx2012FuelReference()` vérifiait le contexte avant mutation, mais appelait ensuite `clearReference()` sans identité attendue. Une action UI différée pouvait donc effacer une référence nouvellement créée après remplacement du dernier échantillon, malgré l'invalidation de la session d'origine.
- `Lfx2012FuelHistoryWindow` expose maintenant une variante synchronisée de `clearReference` qui exige l'identité de session et l'horodatage exacts de l'observation encore en tête. Le ViewModel ne l'appelle qu'avec le résumé et le snapshot actuellement affichés ; il revalide aussi leur présence et leur égalité avant publication. Le prédicat UI désactive l'action si aucun couple observation/résumé n'existe.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelHistoryWindow.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Contrôle statique : lecture des signatures et du chemin UI→ViewModel→historique synchronisé ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : la suppression ne peut plus effacer une référence appartenant à une observation plus récente que celle qui a activé l'action. Validation intégrée toujours réservée au jalon 2.1.2.
- Commits : `865eb97d75fa4dfe239df91662942fdfde5c46b6` (historique), `dfdf1fa6d0e38f94c9dd57272176a24c2b4d5f0c` (ViewModel).


## 2026-12-25 — exclusion du mode démonstration pendant toute la transaction carburant

- Relecture du parcours complet `readLfx2012FuelSnapshot()` : l'admission initiale déléguait correctement à `isPhysicalFuelSurveyAvailable()`, qui refuse simulation et démonstration, et le transport réévaluait ses conditions physiques pendant les échanges.
- Défaut de défense en profondeur : le prédicat de génération `current()` du ViewModel ne revalidait pas explicitement `isDemoMode` après le démarrage de l'acquisition ; le même oubli existait dans la garde de publication d'export. Le gestionnaire de transport refuse déjà les opérations de démonstration, mais l'état applicatif doit aussi invalider les callbacks et exports différés si ce contexte change.
- Correction : `!obdManager.isDemoMode` est désormais requis dans les gardes de génération de lecture et d'export. Les résultats d'une acquisition ou d'un export ne peuvent donc pas être publiés si le mode démonstration devient actif entre l'admission et la publication.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Contrôle statique : comparaison des gardes d'admission transport et des gardes `current()` de lecture/export ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit : `4a733df5326bd3d2bc6b936358b1a8f1db146ffe`.
- État : invalidation de génération et de publication explicitement interdite en mode démonstration ; validation intégrée réservée au jalon 2.1.2.


## 2026-12-25 — arrêt de l’inventaire UDS profilé après perte de session physique

- Relecture statique de ProfiledUdsModuleInventory.scanWithSession, BluetoothObdManager.scanSelectedProfiledUdsModules, withSelectedProfiledUdsReadSession et de la politique ObdTransportFailurePolicy.
- Défaut : le bloc catch (Exception) de l’inventaire classait toute erreur d’ouverture de session comme IDENTITY_UNVERIFIED. Cela masquait les pertes de transport, les échecs de restauration adaptateur et les sessions remplacées ; l’inventaire pouvait alors poursuivre avec les modules suivants alors que la session physique ne devait plus être considérée fiable.
- Correction : ajout de ProfiledUdsInventoryAbortedException, portant le module et la cause d’origine. Le gestionnaire lève cette exception pour les pertes de transport reconnues par ObdTransportFailurePolicy et pour ObdSupersededSessionException. L’inventaire la propage et s’arrête ; les erreurs ECU ordinaires (NRC, réponse absente/malformée, identité incomplète) restent IDENTITY_UNVERIFIED tant que le transport reste exploitable.
- La session remplacée arrête le scan sans déconnecter le nouvel adaptateur. Les timeouts de prompt isolés conservent la classification existante et ne sont pas assimilés automatiquement à une perte de connexion.
- Fichiers modifiés : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ProfiledUdsModuleInventory.kt, communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt, docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md et ce journal.
- Contrôle statique : lecture des contrats et des blocs de gestion d’erreur ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : la frontière entre identité ECU non vérifiée et transport physique invalidé est explicite dans le chemin d’inventaire profilé. Le chemin UI reste volontairement inactif tant qu’aucun profil OEM de production vérifiable n’existe.
- Suite : poursuivre l’audit du cycle d’annulation/publication du relevé FlexFuel et de ses exports, sans ouvrir de nouveau périmètre ni inventer de profil E39/E39A.


## 2026-12-25 — alignement des actions de référence carburant sur le mode physique

- Relecture croisée de canPinLfx2012FuelReference, pinLfx2012FuelReference, canClearLfx2012FuelReference et clearLfx2012FuelReference.
- Défaut : le prédicat UI de mise en référence refusait le mode simulation mais pas explicitement le mode démonstration, alors que l’action réelle le refusait déjà. Le bouton pouvait donc être affiché actif puis ne rien faire. La suppression de référence, elle, ne revalidait ni simulation ni démonstration au niveau du prédicat et de la garde de publication.
- Correction : alignement du prédicat de pin sur les gardes de l’action (simulation et démonstration interdites) ; le prédicat et le contexte d’exécution/publication de clear exigent désormais également un contexte physique hors simulation/démonstration.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt et ce journal.
- Contrôle statique : comparaison des prérequis UI et des gardes d’action ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : les boutons de référence ne peuvent plus être proposés dans un contexte où l’action correspondante est refusée par le ViewModel ; la suppression de référence ne modifie plus l’historique épinglé en mode démonstration/simulation.


### Complément statique — couverture des transports UDS génériques

- La première correction protégeait le parcours Android réservé via BluetoothObdManager. Relecture des deux autres entrées publiques de ProfiledUdsModuleInventory (`scan` Raw CAN et `scanPayloads`) : elles partageaient le même catch générique et pouvaient encore convertir une IOException de transport en IDENTITY_UNVERIFIED.
- Correction complémentaire : classification locale de la chaîne de causes. Une IOException sans SocketTimeoutException interrompt l’inventaire ; un timeout de socket/prompt, isolé ou enveloppé, reste une identité non vérifiée plutôt qu’une perte de connexion présumée. La classe d’abandon commune conserve le module et la cause d’origine.
- Fichiers modifiés : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ProfiledUdsModuleInventory.kt, docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md et ce journal.
- Lecture statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


## 2026-12-25 — alignement des actions de relevé et d’export FlexFuel avec leurs droits UI

- Relecture des deux points d’entrée de Lfx2012FlexFuelCard (onglet FlexFuel et espace Calibration) et des gardes réelles de CalibrationViewModel.
- Défauts : le bouton de relevé SAE Mode 01 ne tenait pas compte du prédicat d’accès Premium déjà utilisé pour la lecture d’identité ; il pouvait donc être actif alors que readLfx2012FuelSnapshot refusait l’action. Les boutons d’export historique et comparaison étaient activés sur le seul état d’occupation, alors que exportLfx2012FuelHistory exige une licence Premium et une fenêtre d’observations exportable.
- Correction : la lecture UI exige maintenant canReadIdentification (prédicat d’accès Premium et disponibilité du canal), en plus de la disponibilité spécifique du relevé physique. Ajout de canExportLfx2012FuelHistory(pinnedComparison) dans le ViewModel : il applique la même politique READY/READING/EMPTY/UNVERIFIED/CHANGED que l’action, sur une copie de la fenêtre sélectionnée, sans exiger une connexion physique pour exporter un historique local déjà acquis. Les deux états exportables (historique et paire épinglée) sont raccordés dans l’onglet FlexFuel et l’espace Calibration.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt, app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt, app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt et ce journal.
- Commits : `41f1a2d7867b0c37c920c10e0fe59d2b99443b51` (raccordement des prédicats UI) et `7a8ce049296457ddac6a589914bfcdf4a5be10d8` (correspondance VIN/session pour l’export).
- Contrôle statique : vérification des deux appels du composant, de la signature de l’écran, des prédicats UI et de la politique appelée par l’action. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Complément : le prédicat d’export vérifie aussi le VIN sélectionné et l’identité de session compte/connexion de chaque échantillon, comme le fait l’action avant écriture du fichier. Il n’exige pas un canal physique actif pour exporter, mais toute invalidation de session efface préalablement l’historique concerné.
- Durcissement complémentaire : le prédicat UI reprend maintenant les mêmes gardes de contexte que l’action d’export (génération de compte, profil, génération d’acquisition, véhicule inchangé, simulation/démonstration interdites), avec une relecture finale avant activation. Il ne demande toujours pas de canal physique actif pour un export local d’un historique valide.


## 2026-12-26 — clarification des preuves candidates FlexFuel dans le workspace

- Le panneau de statut indiquait déjà une famille ECU candidate (Mode 09) et un OS ID corroboré (GMLAN), tout en listant les champs d’identité manquants. Il ne rappelait pas explicitement que ces deux observations ne prouvent ni le matériel E39/E39A, ni la calibration, ni la compatibilité FlexFuel.
- Ajout d’une note directement sous les observations, en anglais et en français : les étiquettes Mode 09/OS ID restent candidates ; le numéro matériel, CALID et CVN exigent toujours un profil ECU physique documenté.
- Fichiers modifiés : `FlexFuelObdParameterStatusPanel.kt`, `values/strings.xml`, `values-fr/strings.xml`, et ce journal.
- Statut : clarification UI terminée et raccordée au panneau réellement affiché. Aucun profil OEM, DID, acquisition ou autorisation d’écriture ajouté. Aucun test, build, compilation, CI, communication ECU ou accès Firebase.
- Correction de précision UI : le libellé de statut ne qualifie plus le moteur de transaction de fonctionnalité opérationnelle. Il indique désormais qu’un socle logiciel existe, mais qu’aucune définition OEM de production n’est disponible et qu’aucun paramètre ne peut actuellement être appliqué. La liste `qualifiedEditorNumbers` est effectivement vide ; le panneau n’expose aucune action d’écriture.
- Raccordement UI contrôlé : le panneau FlexFuel est affiché à côté de l’action standard d’identification ECU, mais celle-ci passe par Mode 09/GMLAN et ne déclenche pas l’inventaire UDS profilé. Le texte du parcours précise maintenant explicitement cette séparation et indique que le panneau est informatif, non exécutable.
- Fichiers modifiés : `values/strings.xml`, `values-fr/strings.xml`, `values/flexfuel_evidence_strings.xml`, `values-fr/flexfuel_evidence_strings.xml`, `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`.
- Commits : `edc3fbe8bf08a68a8e577aade179a718fc5962f0` (libellé de statut) ; `9e3bb61536226f6f0d3a7539d69a73ca8ba4352b` (distinction du parcours UDS planifié et de l’identification Mode 09/GMLAN réellement disponible).
- Document de blocage mis à jour : `docs/PROFILED_UDS_TRANSPORT_INTEGRATION_BLOCKER.md`, avec l'état exact du panneau informatif, l'absence d'appel UI au scan profilé et l'absence de définitions OEM qualifiées.
- Commit : `f0ba07ed2c788717a0566b2067e3053ce27268ef` (UI et ressources) ; commit de journalisation ci-dessous.
- Commit : `40e0f3c2d4bd62ddf2012cdeb22a4b590a4003be`.
- État : les trois actions ne sont plus proposées actives lorsque le ViewModel les refuserait pour absence de droits, de données exportables ou de correspondance avec le véhicule/session sélectionnés. La lecture reste strictement physique ; l’export reste local et en lecture seule.

## 2026-12-26 — verrou des références carburant pendant la campagne fonctionnelle

- Relecture croisée des prédicats et actions `canPinLfx2012FuelReference` / `pinLfx2012FuelReference` et `canClearLfx2012FuelReference` / `clearLfx2012FuelReference`, ainsi que de leur raccordement dans `CamaroDiagApp` et `CalibrationWorkspaceScreen`.
- Défaut : les actions locales d'épinglage et de suppression vérifiaient les acquisitions concurrentes explicites, mais ne revalidaient pas l'état global `functionalCampaignBlocked()`. Le panneau pouvait donc recevoir un prédicat positif dans une fenêtre où la campagne de validation release devait bloquer les opérations, ou un callback différé pouvait contourner l'état visuel.
- Correction : le prédicat d'épinglage et celui de suppression refusent maintenant la campagne bloquée ; les fonctions d'action réévaluent également ce verrou dans leur contexte capturé avant mutation et dans la publication StateFlow. L'action différée ne peut donc ni modifier la référence ni publier son résumé si la campagne devient bloquante entre-temps.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Raccordement existant conservé : `CamaroDiagApp` transmet les prédicats ViewModel aux deux surfaces FlexFuel ; `CalibrationWorkspaceScreen` et la carte répercutent leur disponibilité dans l'interface. Aucun bouton ni nouveau parcours ajouté.
- Contrôle statique : relecture du code après écriture GitHub, vérification des quatre gardes et de leur raccordement UI. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit code : `85b3ef5f0c641f8230c62b457c16f0f9b822bed9`.
- État : le verrou de campagne est maintenant cohérent entre disponibilité UI, mutation locale et publication différée des références carburant. Le périmètre UDS profilé reste informatif/non exécutable sans profil OEM de production vérifiable ; la qualification E39/E39A et la validation physique restent incomplètes.
- Suite concrète : poursuivre l'audit du cycle d'annulation et d'export du relevé carburant, en particulier la cohérence entre le résultat de sauvegarde local et l'invalidation de session, sans lancer de tests ni créer de profil OEM.

## 2026-12-26 — libération du verrou de lecture après invalidation de capacité

- Audit du chemin `readLfx2012FuelSnapshot()`, notamment de son `finally` après annulation, changement de mode et perte de droits.
- Défaut : le `finally` ne libérait `isFuelSnapshotReading` que si le prédicat complet `current()` restait vrai. Or ce prédicat inclut notamment la licence Premium et les modes simulation/démonstration. Une invalidation de capacité sans changement de génération ni passage par `clearFuelAcquisition()` pouvait donc laisser l'interface bloquée en « lecture en cours » après que le job avait terminé.
- Correction : la libération du drapeau est maintenant conditionnée à la génération d'acquisition propriétaire, et non à la validité de publication. Le contrôle est répété dans la mutation `StateFlow.update` : un ancien job ne peut pas effacer le drapeau d'une acquisition successeur, tandis qu'un job terminé libère bien son propre état même si la licence ou le mode a invalidé son résultat.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Les règles de publication restent inchangées : si le contexte n'est plus valide, aucune observation n'est publiée et l'ancienne session n'est pas restaurée dans l'interface. L'invalidation explicite continue d'incrémenter la génération et de vider l'état.
- Contrôle statique : relecture du bloc `try/catch/finally` et de `clearFuelAcquisition()` ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit code : `d6f07b5b7ad07ed4a1c36ef94b49d59c19459819`.
- Suite concrète : poursuivre l'inspection de l'export CSV et du raccordement des retours d'erreur, sans changer le schéma ni lancer de validation.

## 2026-12-26 — export lié au profil LFX 2012 sélectionné

- Relecture statique de `canExportLfx2012FuelHistory()`, `exportLfx2012FuelHistory()`, `Lfx2012FuelHistoryExportPolicy` et `Lfx2012FuelHistoryCsv.exportDetailed()`, ainsi que de la publication via `CamaroDiagExportStorage.write()`.
- Défaut : l'export contrôlait le VIN et la génération de session, mais ne réexigeait pas explicitement que le véhicule sélectionné soit encore le profil cible LFX 2012. Une action différée ou un appel direct pouvait donc exporter l'historique conservé si le véhicule gardait le même VIN mais que son année/moteur avait été modifié.
- Correction : le prédicat UI et l'action d'export exigent désormais `Lfx2012FuelReadOnly.isTargetProfile(modelYear, engine.rpo, VIN)`. L'action directe retourne un message localisé de profil requis ; le contrôle est effectué avant la création du fichier.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Contrôles de cohérence relus : fenêtre d'historique bornée et synchronisée, paire épinglée distincte de la fenêtre glissante, politique `READY/READING/EMPTY/UNVERIFIED/CHANGED/INVALID`, CSV détaillé avec réponses brutes, écriture temporaire, relecture binaire et contrôle `beforePublish` avant renommage final. Aucun schéma CSV ni octet ECU modifié.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit code : `a1c1d633a3e964336d32e3f33c3050c2de4497c7`.
- État : le bouton et l'action d'export refusent maintenant un véhicule hors profil LFX 2012 même si un historique de même VIN subsiste. La validation intégrée reste réservée au jalon 2.1.2.
- Suite concrète : relire la version finale du parcours de lecture, d'annulation et d'export à la tête de branche, puis vérifier l'état PR/HEAD sans déclencher de pipeline.


## 2026-12-26 — garde de contexte complète pour l'export d'historique carburant LFX 2012

- Relecture du parcours final readLfx2012FuelSnapshot() : l'acquisition physique exige le profil cible, un canal physique disponible, une session Premium et l'absence de campagne/acquisition concurrente. Le finally libère isFuelSnapshotReading selon la génération propriétaire, sans qu'un ancien job puisse effacer l'état d'un successeur. La publication des observations reste conditionnée au contexte valide ; aucune donnée obsolète n'est republiée après invalidation.
- Défaut relevé dans l'export : les contrôles initiaux de VIN/profil et de session étaient présents, mais le prédicat current() réévalué pendant l'export asynchrone et juste avant publication ne revalidait pas le profil LFX cible, l'identité VIN/session de tous les échantillons ni le verrou de campagne fonctionnelle. Le bouton pouvait également rester admissible pendant une campagne bloquante.
- Correction dans CalibrationViewModel.kt : canExportLfx2012FuelHistory() refuse désormais une campagne fonctionnelle bloquée. Le garde current() de l'action d'export vérifie à chaque étape le profil LFX 2012, le format VIN, l'identité VIN/session de chaque échantillon sélectionné et l'absence de campagne bloquante ; CamaroDiagExportStorage.write(beforePublish=...) réutilise ce garde avant publication finale.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt.
- Commit code : 7be2f2ab6c35903fc64b88b7621d1c0dfbfede0d.
- Contrôle statique : relecture du chemin d'acquisition, du finally, du prédicat UI, de l'action asynchrone et de son beforePublish après modification. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : correction de cohérence d'export implémentée et raccordée au prédicat UI existant et au garde de publication. Cela ne clôt pas le périmètre FlexFuel 2.1.2 ; la qualification OEM E39/E39A et la validation physique restent distinctement incomplètes.
- Suite concrète : poursuivre l'audit statique du cycle d'annulation et d'invalidation de session, puis vérifier les retours/commentaires PR et l'état exact de la tête de branche sans déclencher de pipeline.


## 2026-12-26 — invalidation immédiate d'une lecture LFX si la campagne release devient bloquante

- Reprise à la tête réelle de chore/unified-ci : branche confirmée, PR #139 toujours ouverte et brouillon, aucun thread de revue inline ni avis de revue soumis. HEAD observé avant ce lot : 443dd8e448866b94bc5fb6220ccb4ad384c5e98e. Le journal et CalibrationViewModel.kt ont été relus avant modification.
- Défaut trouvé dans readLfx2012FuelSnapshot() : le verrou functionalCampaignBlocked() était vérifié au démarrage, mais absent du prédicat current() utilisé ensuite par les gardes avant/après l'IO et avant publication sur Main. Si la campagne release devenait bloquante pendant une lecture déjà lancée, le résultat pouvait encore être accepté et ajouté à l'historique.
- Correction : current() revalide maintenant functionalCampaignBlocked() tout au long du parcours. Le garde passé à obdManager.readPhysicalFuelSurvey() interrompt ainsi le relevé dès que le verrou de campagne change ; le contrôle Main interdit également la publication tardive. Le finally conserve sa règle de propriété par génération pour libérer uniquement le drapeau de son acquisition.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt.
- Commit code : 6cfdb860060861cd51d20751d16c2073c165d6b2.
- Contrôle statique après écriture : relu le prédicat current(), le guard injecté dans readPhysicalFuelSurvey(), le bloc Main, catch/finally, stopLfx2012FuelSnapshot() et clearFuelAcquisition(). Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : la lecture LFX ne peut plus publier un relevé si la campagne fonctionnelle devient bloquante en cours d'acquisition. Le reste de la qualification OEM E39/E39A et la validation physique ne sont pas résolus par ce correctif.
- Suite concrète : poursuivre l'audit des mutations locales de référence et du comportement des retours UI différés, puis reprendre les actions FlexFuel exposées qui peuvent encore diverger entre disponibilité et garde d'exécution.


## 2026-12-26 — suppression de référence liée à la session LFX vérifiée

- Audit statique des prédicats et actions d'épinglage/suppression de référence dans CalibrationViewModel.kt, après le correctif du verrou de campagne en cours de lecture.
- Défaut : canClearLfx2012FuelReference() et clearLfx2012FuelReference() vérifiaient la licence, les opérations concurrentes et les invalidations de génération, mais ne confirmaient pas explicitement que l'échantillon et le résumé de référence appartenaient toujours au profil LFX cible, au VIN sélectionné et à la session account/connection courante. Une action différée ou un état résiduel pouvait donc autoriser la suppression sur un contexte véhicule/session qui ne correspondait plus aux preuves.
- Correction : le prédicat UI exige désormais le profil LFX, la correspondance VIN, session, source et répondant entre l'échantillon physique et son résumé, ainsi qu'une référence effectivement épinglée. L'action répète ces contrôles dans contextCurrent() avant la mutation et avant la publication StateFlow.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt.
- Commit code : 0c2441c378644ceba8787ecb531ec86142c72d30.
- Contrôle statique : relecture du prédicat et de l'action après écriture ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : l'action de suppression de référence est maintenant rattachée aux preuves et à la session LFX effectivement sélectionnées. L'acquisition et l'export restent distincts de toute autorisation d'écriture ECU. Qualification OEM E39/E39A et validation physique toujours ouvertes.
- Suite concrète : poursuivre l'inspection de la disponibilité et du résultat des actions dans les deux points d'entrée UI FlexFuel afin d'éviter une action présentée comme disponible lorsque le ViewModel la refuserait.

## 2026-12-26 — pinning et suppression de référence liées au contexte LFX courant

- Audit statique repris sur `CalibrationViewModel.kt`, `CamaroDiagApp.kt` et `CalibrationWorkspaceScreen.kt`. Les deux points d'entrée UI (espace Calibration et carte FlexFuel) transmettent les prédicats `canPinFuelReference` / `canClearFuelReference` et les callbacks du ViewModel. Les boutons de mémorisation/remplacement et de suppression sont conditionnés par ces prédicats et par l'état occupé ; le bouton d'arrêt n'est affiché que pendant une acquisition.
- Défaut trouvé dans `pinLfx2012FuelReference()` : après le contrôle initial de disponibilité, son garde de contexte ne revalidait pas le VIN LFX cible, l'identité de session compte/connexion, la source et le répondant physiques. Un échantillon ou résumé devenu obsolète pouvait donc encore atteindre la mutation locale.
- Correction : le pin vérifie désormais le profil LFX, le VIN vérifié, la session `account-…-connection-…`, la source, le répondant et la présence de données carburant rapportées. Avant mutation et avant publication, il vérifie aussi que l'échantillon et le résumé sont toujours ceux affichés et qu'aucune opération concurrente n'a commencé.
- Durcissement cohérent de `clearLfx2012FuelReference()` : le garde de contexte vérifie maintenant lui aussi l'identité des objets encore présents dans l'espace de travail et l'absence de lecture/opération concurrente avant la mutation, puis à la publication.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `fabf1c45df89b15ec0e66d65c3e230211e7e5a7c` (pin lié à la session LFX vérifiée) ; `9bdc2798bf4122772513b44590c8ff2a9039a826` (refus des mutations sur contexte obsolète).
- Contrôle statique : lecture des prédicats, callbacks, conditions d'activation et chemins de publication dans les deux points d'entrée UI ; lecture des gardes pin/clear/export/acquisition. Aucun test, build, compilation ou CI lancé.
- État : pin et clear sont raccordés aux deux points d'entrée et leurs mutations sont désormais protégées contre un contexte VIN/session devenu obsolète. La qualification physique du contenu carburant et l'activation ECU restent non démontrées ; aucune écriture ECU ni donnée OEM inventée.
- Suite concrète : poursuivre l'audit du cycle de lecture/export LFX et des états d'erreur/annulation, puis traiter les éventuelles incohérences restantes du même parcours 2.1.2.

### Complément de revue statique — acquisition et export LFX

- Le bouton de lecture est raccordé au ViewModel dans les deux points d'entrée ; le prédicat d'identification exige une licence Premium, l'absence de campagne bloquante et un canal physique disponible. L'action de lecture recontrôle licence, profil LFX, état occupé, campagne et canal avant de démarrer.
- La lecture physique BluetoothObdManager.readPhysicalFuelSurvey capture l'époque de transport, applique le garde avant/après les requêtes, refuse le repli ELM lorsque J2534 est sélectionné, vérifie le VIN primaire avant et après le relevé et attribue le répondant à la route utilisée. Le callback du ViewModel invalide aussi l'acquisition si le compte, le véhicule, la connexion, la simulation ou la campagne changent.
- L'export est raccordé à l'action de stockage utilisateur ; la politique refuse les séries vides, non vérifiées, modifiées ou en cours d'acquisition. Le ViewModel lie les échantillons au VIN et à la session courante et revalide l'immuabilité avant écriture et publication. Le CSV détaillé conserve les réponses brutes séparément des octets décodés et distingue les mesures absentes des valeurs numériques.
- Revue documentaire/source uniquement : aucun test ou build n'a été exécuté. Aucun défaut additionnel suffisamment établi pour justifier une modification du chemin acquisition/export n'a été identifié dans cette passe.

- Complément UI : la carte conserve l'historique du VIN sélectionné, mais ne marque un échantillon comme courant que si le VIN, le répondant, la source et l'horodatage concordent et que la connexion/capacité physique est active sans lecture en cours ni erreur. Une référence existante ne rend pas les actions de pin, clear ou export disponibles si le ViewModel ne confirme plus la session courante. L'annulation et les erreurs distinguent ainsi l'observation conservée d'une mesure fraîche.

## 2026-12-26 — disponibilité physique revalidée au moment de l'épinglage LFX

- Reprise après relecture du journal, de l'état de la PR #139, des deux branches présentes et des gardes d'acquisition, d'épinglage, de suppression et d'export.
- Défaut trouvé : le prédicat UI de `canPinLfx2012FuelReference()` exigeait un canal physique disponible, mais le garde `contextCurrent()` de l'action ne le revalidait pas. Entre l'affichage du bouton et son exécution, la route physique pouvait donc devenir indisponible sans que le garde d'action la détecte si les générations de session n'avaient pas encore changé.
- Correction dans `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt` : `contextCurrent()` recontrôle désormais `canReadPhysicalFuelSurvey()`, la fin de la tâche d'acquisition et l'absence d'erreur d'acquisition, en plus du VIN/session/source/répondant et de l'identité de l'échantillon/résumé déjà validés. Ce contrôle est exécuté avant l'épinglage et lors de la publication du résumé.
- Commit : `cacf0a2eee89e831aa3eb5e2041b316869211387`.
- Revue statique complémentaire : le parcours de lecture conserve l'invalidation de campagne, de compte, de véhicule et de connexion ; l'export reste lié aux échantillons immuables de la session et à la politique d'export. La suppression reste une action locale de retrait de référence et ne dépend pas de la présence du canal physique pour permettre le nettoyage d'un état ancien.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase. Aucun changement de branche ni fusion.
- État : épinglage toujours raccordé aux deux points d'entrée UI ; sa garde d'exécution vérifie maintenant la disponibilité physique réelle au moment de la mutation. La qualification de l'activation E39/E39A reste non démontrée et hors de ce correctif.
- Suite concrète : poursuivre l'audit des autres mutations de référence et du parcours de qualification/affichage d'identité FlexFuel 2012, en distinguant strictement preuve Mode 09, observation GMLAN/VAT et état d'activation.


## 2026-12-26 — invalidation des preuves Mode 09 / GMLAN / VAT pendant la campagne

- Reprise avec relecture du journal et vérification GitHub : PR #139 ouverte en brouillon, branche `chore/unified-ci`, seulement `main` et la branche de travail actives ; aucun commentaire récent, thread ou avis de revue en attente.
- Audit statique des références d'identité FlexFuel : les épinglages VIN/OSID capturent les générations de compte et de connexion, le véhicule et l'identité physique 7E8 ; les changements de compte/véhicule passent par `clearVehicleEvidence()` et réinitialisent les baselines. Les invalidations de transport conservent uniquement les baselines prévues pour une comparaison après reconnexion ; les observations courantes sont supprimées. Les actions de suppression de baseline restent des nettoyages locaux, bornés à l'état capturé et aux opérations inactives.
- Défaut identifié dans les lectures asynchrones Mode 09, GMLAN et VAT : le verrou de campagne était vérifié au démarrage (et, pour certains chemins, par les gardes transport), mais le prédicat de contexte durable ne l'incluait pas systématiquement. Une campagne pouvant devenir bloquante en cours d'acquisition, les opérations pouvaient conserver un contexte valide trop longtemps ; les publications tardives n'étaient pas toutes revalidées dans la mutation d'état.
- Corrections dans `CalibrationViewModel.kt` :
  - Mode 09 : `current()` invalide maintenant la requête si la campagne devient bloquante ; la publication du fingerprint/identité est recontrôlée dans la mutation `StateFlow.update`.
  - GMLAN : le contexte courant inclut le verrou de campagne et l'identité GMLAN/OSID n'est publiée que si le contexte est encore valide dans la mutation d'état.
  - VAT : même invalidation de contexte ; les rapports complets, partiels et états d'erreur ne sont publiés que si la campagne et la session sont encore admissibles.
  - Dans les trois chemins concernés, le drapeau occupé est libéré par la génération propriétaire à la sortie, même lorsque le contexte de publication est devenu invalide. Une ancienne tâche ne peut pas libérer le drapeau d'une acquisition successeur.
- Commits code : `5fc1f3704e83082fae3c0cbd4dd98ec4e1535cae` (verrous GMLAN/VAT), `99d364f7e6b3a845358b7c949428cd6103faf5c8` (publication GMLAN), `ded72ca816fc1d6ee826f9183fbcd950f94f4c13` (Mode 09).
- Contrôle statique après écriture : relecture des gardes, mutations de publication, chemins d'erreur/annulation et libération par génération. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : le parcours de lecture d'identité garde la séparation entre VIN Mode 09, observation GMLAN/OSID, observations VAT et état d'activation FlexFuel. Aucune conclusion d'activation ni compatibilité E39/E39A n'est déduite.
- Suite concrète : poursuivre l'audit des autres chemins asynchrones qui alimentent l'identité/calibration FlexFuel, puis contrôler leurs publications, annulations et libérations de verrous avant de considérer ce sous-parcours 2.1.2 stabilisé.


### Complément de raccordement UI — action GMLAN dans l'espace Calibration

- Relecture de l'unique appel à `CalibrationWorkspaceScreen`, de sa signature et du bouton GMLAN exposé dans la section J2534.
- Défaut : ce bouton ne tenait compte que des indicateurs occupés. Il pouvait rester actif sans preuve Mode 09/ECM 7E8 ou pendant une campagne bloquante, alors que le ViewModel refusait l'action.
- Correction : ajout du prédicat `canReadGmlanIdentification` à l'interface de `CalibrationWorkspaceScreen`, raccordé à `viewModel.canReadGmlanIdentification()` dans `CamaroDiagApp`, puis utilisé dans `enabled` du bouton. Les deux points d'entrée GMLAN exposés reflètent maintenant le même prédicat métier du ViewModel.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt`.
- Commits : `8d0d69333639fb03ba77afa732c27de87dbdc18d` (prédicat dans l'écran), `12b3bb90c33c6fed3cfc0f0534057aa01c59e3f7` (raccordement façade UI).
- Contrôle statique : un seul appel de l'écran trouvé ; argument raccordé ; bouton désormais conditionné par la capacité physique réellement admise. Aucun test, build, compilation ou CI lancé.


## 2026-12-26 — épinglage OSID compatible avec les deux transports physiques pris en charge

- Reprise avec relecture du journal et contrôle de la PR #139, des branches, des commentaires et des avis : PR toujours ouverte en brouillon vers `main`, branche `chore/unified-ci`, seulement `main` et la branche de travail ; aucun nouveau commentaire, thread ou avis de revue.
- Audit ciblé de `CalibrationViewModel.kt`, `MainViewModel.kt`, `VehicleViewModel.kt`, `FlexFuelIdentityAuditPanel.kt` et de `communication/.../Lfx2012IdentityComparison.kt`.
- Défaut confirmé : la lecture GMLAN admettait deux voies physiques explicites — J2534 connecté ou profil UDS physique 33 disponible sur la route OBD — mais les prédicats et le garde d'exécution de l'épinglage de baseline OSID exigeaient exclusivement J2534. Un OSID capturé via la voie OBD admise pouvait donc être affiché comme observation courante sans pouvoir être épinglé, alors que le chemin de lecture le considérait valide.
- Correction dans `CalibrationViewModel.kt` : les deux contrôles de pin OSID (prédicat UI et revalidation dans la mutation atomique) acceptent maintenant exactement les deux voies physiques déjà reconnues par `canReadGmlanIdentification()` : J2534 connecté ou profil UDS 33 disponible pour 0x7E0/0x7E8. Les gardes VIN Mode 09/ECM 7E8, profil LFX, compte, véhicule, connexion, simulation/démo et identité de capture restent inchangés.
- Commit code : `8dd157f15999b7cd246a755eb52950792c5fb375`.
- Raccordement UI vérifié : le panneau FlexFuel utilise le prédicat ViewModel `osBaselinePinAvailable` et la route physique GMLAN ; aucune action UI supplémentaire n'a été créée.
- Invalidation du contexte vérifiée statiquement dans `VehicleViewModel` : `updateVehicle()` et `updateVin()` appellent `clearVehicleEvidence()`, qui invalide les identités courantes et retire les baselines lors d'un changement de véhicule. `onAccountSessionChanged()` incrémente les générations compte/connexion, déconnecte le transport et réinitialise l'espace de travail. Les baselines peuvent être conservées lors des seules transitions de transport prévues afin de permettre une comparaison après reconnexion ; les observations courantes sont supprimées.
- Le modèle `Lfx2012IdentityComparison` maintient l'OSID comme capture GMLAN séparée du fingerprint Mode 09 ; aucune association CALID/CVN par index, preuve de flash ou activation FlexFuel n'est déduite.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase. Aucun changement de branche et aucune fusion.
- État : le pin de baseline OSID est raccordé au chemin OBD physique pris en charge comme au chemin J2534, sous les mêmes preuves d'identité ; la qualification OEM E39/E39A et l'activation FlexFuel restent non démontrées.
- Suite concrète : poursuivre l'audit des autres chemins d'identification/calibration qui peuvent publier une identité partielle ou conserver une baseline après une erreur de transport ; documenter les limites OEM qui ne peuvent pas être levées par le code seul.


### Complément de sûreté — publication initiale des lectures d'identité

- L'audit des chemins asynchrones Mode 09, GMLAN et VAT a révélé une fenêtre de concurrence au démarrage : après le premier contrôle de génération, une transition de compte/connexion/campagne pouvait invalider la tâche avant son affectation directe de l'état `isReading` / `isGmlanReading`. Une publication initiale tardive risquait alors de réintroduire un indicateur occupé ou d'effacer un résultat plus récent.
- Correction dans `CalibrationViewModel.kt` : les publications initiales des états occupés et de l'état « aucun canal disponible » sont maintenant conditionnées par le prédicat de contexte courant dans la mutation d'état ; les tâches Mode 09, GMLAN et VAT recontrôlent également leur contexte à l'entrée de leur coroutine avant de poursuivre.
- Commit code : `e99c694961a86470066bae9a0dd08ff1b8b26ce0`.
- Les chemins de résultat, d'erreur, d'annulation et de libération des verrous restent inchangés et conservent leurs gardes par génération propriétaire.
- Contrôle statique : relecture des trois points d'entrée et des mutations d'état modifiées. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


- Relecture statique après le commit : suppression immédiate d'un contrôle de contexte GMLAN dupliqué introduit dans le même lot (le contrôle unique requis reste présent à l'entrée de la coroutine).
- Commit correctif : `6cb0c10a243b9e56b24101b2b245144d3f288eaa`.


## 2026-12-26 — publication atomique des erreurs Mode 09 / GMLAN

- Reprise du parcours d'identification FlexFuel sur la branche existante, après relecture du journal, de la PR #139, des deux branches actives et des retours de revue.
- Défaut confirmé dans les blocs catch de readCalibrationIdentification() et readGmlanIdentification() : après un contrôle current(), l'état était affecté via une lecture puis une écriture directe de _calibrationWorkspace.value. Une invalidation de compte, véhicule, connexion ou campagne pouvait intervenir entre ces opérations et permettre à l'ancien traitement de publier son erreur sur le nouvel état.
- Correction dans app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt : les deux publications d'erreur utilisent maintenant StateFlow.update et réévaluent current() dans la mutation atomique. Si le contexte a changé, l'état courant reste inchangé.
- Commit : 4221bb978f864c6cbb01558843e3f07958cd1ed1.
- Relecture statique après écriture : les blocs Mode 09 et GMLAN ne contiennent plus d'affectation directe _calibrationWorkspace.value = dans les chemins d'erreur. Le rendu des erreurs reste raccordé : le panneau Calibration affiche l'échec GMLAN et le panneau FlexFuel affiche les états d'interruption VAT et les rapports partiels conservés.
- Invalidation véhicule/compte vérifiée dans MainViewModel.clearVehicleEvidence() et onAccountSessionChanged() : les lectures d'identité sont invalidées, les observations courantes supprimées et les baselines effacées ou conservées uniquement selon le chemin de transition déjà prévu.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : publication des erreurs Mode 09/GMLAN protégée contre les changements de contexte entre vérification et mutation. Le parcours UI existant conserve ses boutons, états d'erreur et rapports partiels ; aucun nouveau chantier ouvert.
- Suite concrète : poursuivre la vérification des contrats de capture et d'affichage des rapports VAT partiels, notamment l'export CSV et la cohérence entre statut interrompu et contenu exporté.


### Complément — métadonnées complètes dans l'export VAT CSV

- Revue du modèle GmlanFlexFuelCandidateRead.Report, du panneau FlexFuelIdentityAuditPanel et de l'encodeur partagé par les actions copier / enregistrer / partager.
- Défaut : la ligne qualification du CSV omettait les indicateurs memoryTransportAvailable et bootPartTransportAvailable, ainsi que finalIdentityMatched et stoppedOnUnresolvedResponse. L'absence de lignes mémoire/boot ne permettait donc pas, dans l'export seul, de distinguer une capacité non disponible d'une observation non obtenue.
- Correction dans app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt : ajout de ces quatre indicateurs à la ligne qualification, avec conservation des états bootPartStable, bootPartChanged et bootPartMatchesReference. Les deux marqueurs de sûreté parameterSemanticsVerified et permitsWriting restent explicitement exportés (tous deux faux dans le modèle actuel).
- Commit : c07d5dfcfd73423e1d5b382ed4f44d8435526bf5.
- Relecture statique du bloc encodé : les champs du rapport et les indicateurs de transport sont présents dans le CSV ; les exports presse-papiers, fichier et partage utilisent tous FlexFuelVatCandidateCsv.encode(report), donc bénéficient du même correctif.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : export VAT enrichi sans modifier la lecture physique, les classifications d'observation ou les autorisations. Suite : continuer la revue du parcours d'acquisition/présentation et de ses erreurs, sans ouvrir de chantier indépendant.


### Complément — restitution d'un rapport VAT après retrait intentionnel du transport

- Revue croisée de GmlanFlexFuelCandidateRead.acquire(), BluetoothObdManager.readSelectedFlexFuelVatCandidates(), CalibrationViewModel.readFlexFuelVatCandidates() et FlexFuelIdentityAuditPanel.
- Défaut confirmé : lorsque les deux observations C0 différaient, l'acquisition produisait un rapport explicite non confirmé, puis le gestionnaire retirait volontairement le transport avant de retourner ce rapport. Le ViewModel rappelait ensuite son garde complet, qui exige aussi la disponibilité du profil UDS 33 ; le retrait intentionnel rendait ce garde faux et le rapport était abandonné par annulation.
- Correction dans app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt : après le retour du gestionnaire, la publication revalide maintenant uniquement le propriétaire et le contexte applicatif (compte, connexion logique, véhicule, licence et campagne). Le contrôle de capacité physique reste appliqué avant et pendant l'acquisition par le garde transmis au gestionnaire. Le retrait intentionnel du transport ne supprime donc plus le rapport qui l'explique.
- Commit : 45e7f894615fd4fcbbf86a4c44abd10de733cfd6.
- Relecture statique : le panneau affiche l'identité finale non confirmée, les deux observations C0, l'état C0 modifié, les trames TX/RX et les actions copier/enregistrer/partager. Les rapports interrompus sur réponse non résolue conservent leur chemin typé existant.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : le rapport de capture C0 contradictoire n'est plus perdu à cause du retrait de transport qu'il déclenche. L'état reste un rapport de lecture non confirmé, jamais une autorisation d'écriture.


## 2026-12-26 — restitution explicite des fenêtres mémoire VAT non acquises

- Reprise du parcours VAT directement après les correctifs précédents ; aucun nouveau travail de qualification d'identité n'a été lancé.
- Défaut UI confirmé dans FlexFuelIdentityAuditPanel : lorsque le transport mémoire GM 23/63 était disponible mais que la capture s'arrêtait avant la première fenêtre (par exemple réponse DID/C0 non résolue), l'écran affichait seulement le titre des sept fenêtres et aucune ligne. L'utilisateur ne pouvait pas distinguer « non tenté à cause de l'interruption » d'un résultat vide.
- Correction UI : indication explicite « aucune fenêtre lue, arrêt antérieur sur réponse non résolue » ou « lecture partielle, N fenêtres acquises » lorsque le rapport s'arrête avant la fin.
- Correction export dans FlexFuelVatCandidateCsv : la ligne qualification exporte désormais le nombre de fenêtres mémoire et un état déterministe (UNAVAILABLE, NOT_ATTEMPTED_AFTER_UNRESOLVED_RESPONSE, NO_OBSERVATIONS, PARTIAL_STOPPED, PARTIAL ou COMPLETE). Les lignes de chaque observation restent inchangées et brutes.
- Ressources localisées ajoutées dans values-fr/flexfuel_identity_audit_strings.xml et values/flexfuel_identity_audit_strings.xml.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt ; app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt ; app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml ; app/src/main/res/values/flexfuel_identity_audit_strings.xml.
- Commits : 5ec6b7f1c5836c0d95e113e80df500fae46ce3ae ; fdea57b7e5fa92dd4c3eacb54c6b7411c69d79af ; d21e823a1bf925ffb5c1adfe49c96d6f7b4ac83a ; 1f743ccf3d442f93e8faa8634e4590dff8336135.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : le parcours VAT distingue maintenant à l'écran et dans le CSV le transport indisponible, la lecture non commencée après interruption, la lecture partielle et la lecture complète. Les valeurs brutes ne sont ni interprétées comme mesure d'éthanol ni utilisées comme autorisation d'écriture.
- Suite : continuer la finalisation du flux de capture et d'export côté utilisateur, en privilégiant les défauts de restitution et d'exploitation des résultats plutôt que de répéter les contrôles d'identité.


## 2026-12-26 — conservation des preuves VAT lors d'un délai de réponse

- Reprise du flux d'acquisition VAT après relecture du journal et contrôle de la PR #139, de ses retours et des branches actives. Aucun nouveau chantier indépendant.
- Défaut confirmé dans `GmlanFlexFuelCandidateRead.acquire()` : un délai de réponse sur une lecture DID, mémoire GM 23/63 ou lecture C0 pouvait lever `TimeoutCancellationException`. Le gestionnaire retirait alors correctement le transport pour éviter qu'une réponse tardive pollue la session suivante, mais le rapport local n'était pas retourné ; le ViewModel ne conservait que `flexFuelVatReadFailed`. Les observations déjà obtenues pendant la même acquisition étaient donc perdues pour l'utilisateur.
- Correction dans `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt` : les délais propres à chaque échange sont maintenant convertis en observations `PENDING` et en rapport interrompu, en conservant les observations antérieures et le contexte de la requête concernée. Un délai de la relecture finale d'identité conserve les candidats déjà acquis mais marque explicitement l'identité finale `UNCONFIRMED` ; aucune projection documentaire fondée sur une identité confirmée n'est alors possible.
- Le contrôle `currentCoroutineContext().ensureActive()` est exécuté avant de transformer un délai en rapport : une annulation du travail parent (changement de véhicule, compte, connexion ou campagne) continue donc d'être propagée et n'est pas maquillée en délai de transport. Le gestionnaire existant retire le transport lorsqu'il reçoit le rapport interrompu, puis transmet son exception typée au ViewModel ; le panneau VAT existant affiche le rapport partiel et ses actions d'export.
- Ajout de quatre cas de régression dans `diagnostic/src/test/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateReadTest.kt` : délai sur DID, sur première fenêtre mémoire, sur C0 initial et sur relecture finale d'identité. Les assertions vérifient la conservation des observations, l'arrêt avant toute requête suivante et l'absence d'autorisation d'écriture. **Ces tests ont été ajoutés mais ne sont pas exécutés.**
- Commits du lot : `155937b5a9b890a77861b52f4c85417a132f0227` (rapport partiel sur délais), `4f6b234314b5652e0ffd0c86c042974ffef6a906` (cas de régression), `923937a40d855c11122ae9fc1c9d5159a79be8c4` (contexte TX des requêtes expirées), `25ada685882ad17e5958af927b1e1b5e0f581510` (comptages des échanges dans les fixtures).
- Relecture statique des blocs de timeout, des quatre nouveaux cas et du chemin de publication ViewModel/gestionnaire. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : les timeouts propres aux échanges VAT conservent désormais les preuves déjà recueillies et sont présentés comme une acquisition interrompue ; les annulations de contexte restent des annulations, et le canal est toujours retiré avant réutilisation. La limite demeure qu'un timeout avant la première identité stable ne peut produire aucun rapport VIN/OSID fiable.
- Suite concrète : poursuivre l'audit du parcours utilisateur VAT sur les transitions de rapport, relance et export, sans revenir sur la qualification d'identité déjà couverte.


## 2026-12-26 — clarification UI des réponses VAT non résolues

- Reprise après relecture du journal et contrôle de la PR #139, des branches et des retours. Le parcours de capture VAT conserve désormais les rapports partiels par délai d'échange ; l'audit du chemin UI a identifié une ambiguïté de libellé : le statut interne `PENDING` peut aussi représenter une réponse expirée ou mal formée, alors que le transport a déjà été retiré et qu'une reconnexion est nécessaire.
- Correction des ressources FR/EN du message `flexfuel_identity_vat_pending` : le texte indique maintenant explicitement « réponse non résolue » et cite le délai dépassé, l'absence ou la réponse mal formée. Il ne présente plus l'état comme une simple attente encore en cours.
- Fichiers modifiés : `app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml`, `app/src/main/res/values/flexfuel_identity_audit_strings.xml`.
- Commits : `2b375c9cd0649964c147c84fdd763e7b25a03f95` (FR), `0d6347a493aeab2bc5276d036dcf6eb2475de865` (EN).
- Contrôle statique : les deux ressources conservent la même clé et le message reste raccordé au chemin existant de restitution des rapports VAT interrompus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : clarification de restitution terminée et raccordée aux deux locales. Le délai global externe de 90 secondes du gestionnaire peut encore produire une interruption sans rapport partiel ; ce cas reste présenté comme une lecture interrompue, sans inventer d'observations. Prochaine tâche : revoir le comportement du bouton de relance et la conservation du dernier rapport lors des transitions de capture, sans réouvrir la qualification d'identité.


### Complément UI — progression visible de l'acquisition VAT

- Relecture du bouton « Lire les candidats VAT » : il partage déjà le verrou métier `isGmlanReading` avec la lecture GMLAN et est désactivé pendant l'acquisition, mais son contenu restait identique. L'utilisateur ne voyait donc aucun retour visuel propre à l'action VAT en cours.
- Correction dans `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt` : le bouton VAT affiche maintenant un indicateur de progression pendant que le ViewModel détient le verrou de lecture ; il retrouve son libellé normal à la fin ou à l'interruption. Aucun nouvel état métier ni nouveau chemin de transport ajouté.
- Commit : `97a0d3ea9279b3560f9cc56c8681dcf4a4d3dac5`.
- Contrôle statique : le bouton reste désactivé par `canStartPhysicalRead && vatReadAvailable` pendant la lecture et l'indicateur suit le même `state.isGmlanReading` que le verrou existant. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : progression visuelle du bouton VAT raccordée à l'état réel du ViewModel. La validation d'usage reste regroupée au jalon 2.1.2.


## 2026-12-26 — conservation du rapport VAT lors du délai global d'acquisition

- Reprise : journal relu avant modification ; PR #139 toujours ouverte en brouillon, branche `chore/unified-ci`, deux branches actives (`main` et `chore/unified-ci`), aucun retour/review en attente. Aucun test/build/CI déclenché.
- Défaut confirmé dans `BluetoothObdManager.readSelectedFlexFuelVatCandidates()` : le budget global de 90 s encadrait toute la réservation UDS et l'acquisition. Les timeouts individuels étaient convertis en rapports partiels, mais si le budget global expirait après plusieurs observations, la coroutine était annulée sans restituer les observations locales. Le ViewModel ne pouvait alors signaler qu'une interruption sans preuves.
- Correction dans `GmlanFlexFuelCandidateRead.acquire()` : ajout d'un callback facultatif de progression qui publie des instantanés immuables après chaque observation boot-part, DID et fenêtre mémoire. La signature conserve sa compatibilité grâce au callback par défaut.
- Correction dans `BluetoothObdManager.readSelectedFlexFuelVatCandidates()` : mémorisation du dernier instantané pendant le budget global. À l'expiration de ce budget, le manager vérifie d'abord que l'annulation ne vient pas du parent, retire le transport physique, puis renvoie l'exception typée contenant le dernier rapport marqué interrompu et identité finale non confirmée. Si aucune observation n'a encore été produite, le timeout d'admission reste un timeout ordinaire ; aucune preuve n'est fabriquée.
- Raccordement dans `CalibrationViewModel.readFlexFuelVatCandidates()` : les instantanés sont publiés dans l'état de travail uniquement si le compte, la connexion logique, le véhicule, la campagne et la génération de lecture restent courants. Le chemin existant de l'exception typée affiche le dernier rapport et signale l'interruption.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `9f8d7a54b37dc80e469c10a916d76dc2b1481291` (instantanés), `c3504f7d69682ce3fa96ef34ba6cd59a5acbca4d` (timeout global), `38d6b0be259f81bc87c190369b550105f0a4db51` (publication ViewModel).
- Contrôle statique : signatures/call-sites inspectés dans le code de production et le fichier de tests existant ; l'appel de test à trois arguments reste compatible avec le callback facultatif. Le timeout global n'est converti en rapport que si le contexte parent est encore actif. Aucun test n'a été exécuté, aucun build/compilation/CI, aucune communication ou écriture ECU, aucun accès Firebase.
- État : conservation des preuves en cas de timeout global après le début des observations — terminé et raccordé. Timeout avant la première observation — interruption sans rapport, explicitement conservée comme limite honnête. Les snapshots intermédiaires sont des observations brutes non confirmées, jamais une mesure d'éthanol ni une autorisation d'écriture.
- Prochaine tâche : revoir les transitions de conservation/effacement du rapport lors d'une nouvelle acquisition et d'un changement de VIN, puis vérifier les retours des actions d'export en cas d'annulation ou d'absence de cible.


## 2026-12-26 — conservation du dernier rapport lors d'une relance VAT

- Audit du chemin de relance dans `CalibrationViewModel.readFlexFuelVatCandidates()` et de la restitution dans `FlexFuelIdentityAuditPanel.kt`. Le panneau étiquette déjà explicitement chaque rapport comme preuve historique et les actions copier/enregistrer/partager utilisent un instantané CSV du rapport affiché.
- Défaut confirmé : au démarrage d'une nouvelle acquisition VAT, le ViewModel mettait immédiatement `flexFuelVatRead=null`. Une erreur d'admission, un délai avant le premier instantané ou une annulation pouvait donc faire perdre à l'utilisateur le dernier rapport exploitable alors qu'aucune observation nouvelle ne l'avait remplacé.
- Correction : la transition de démarrage conserve désormais le dernier rapport et remet uniquement le drapeau d'échec à zéro. Le premier instantané de progression de la nouvelle acquisition le remplace ; si aucune observation n'est produite, l'ancien rapport reste disponible et garde son libellé « preuve historique ». Les chemins d'invalidation de session/VIN continuent, eux, à effacer les preuves liées à l'ancienne session.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit : `a6279a1c7ea50d4f61083e9dba94b235884ac2f2`.
- Contrôle statique : le changement est limité à la transition de démarrage VAT ; les callbacks de progression, le rapport final, les exceptions typées, les gardes de génération et le nettoyage du verrou restent inchangés. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Export : le picker d'enregistrement remet déjà à zéro le CSV en attente après succès ou annulation ; l'écriture de flux nul/exception est signalée comme échec et l'ouverture du picker qui échoue est également signalée. L'annulation volontaire du picker reste silencieuse, comportement attendu et non une fausse réussite.
- État : conservation du dernier rapport pendant l'admission d'une relance — terminée et raccordée. La validation d'usage reste regroupée au jalon 2.1.2.
- Suite concrète : poursuivre l'inspection statique du contrat d'export CSV et des transitions d'invalidation VIN/session pour s'assurer qu'aucune preuve d'un autre véhicule ou d'une ancienne connexion ne peut être présentée comme courante.


### Audit complémentaire — export CSV et invalidation des preuves VAT

- Relecture statique de `FlexFuelVatCandidateCsv.kt` : export UTF-8 avec BOM, colonnes fixes, toutes les cellules entre guillemets, guillemets internes doublés et retours de ligne neutralisés. Le rapport, l'état de qualification, les observations DID, les fenêtres mémoire et les relevés boot-part sont exportés séparément ; les champs indiquent explicitement que la projection 20A3 reste une hypothèse d'unité non confirmée et non une mesure carburant.
- Relecture des trois actions UI : copie avec résultat de succès/échec ; sauvegarde SAF avec instantané conservé pendant l'ouverture du picker, flux nul/exception signalé et remise à zéro après retour ; partage ACTION_SEND avec échec de lancement signalé. L'annulation volontaire du picker n'est pas assimilée à un échec ni à une sauvegarde réussie, et reste silencieuse.
- Invalidation : `invalidateGmlanIdentity()` efface le rapport et annule la lecture associée ; une nouvelle lecture d'identité GMLAN ou une nouvelle capture Mode 09 efface également le rapport VAT courant afin de ne pas réutiliser une preuve rattachée à l'ancien contexte d'identité. Le rapport conservé lors d'une simple relance VAT reste donc borné au contexte physique/identité courant.
- Aucun défaut supplémentaire confirmé dans le chemin d'export ; aucune modification superflue effectuée dans le panneau ou l'encodeur CSV.
- Fichiers inspectés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite concrète : examiner la cohérence de la restitution d'erreur lorsque la relance échoue avant le premier instantané, puis continuer le même parcours VAT ; ne pas élargir le périmètre.


## 2026-12-26 — statut d'échec VAT rattaché à la tentative courante

- Défaut confirmé dans le panneau : le libellé d'échec « réponse non résolue » ou « interrompue » était déduit de `flexFuelVatRead.stoppedOnUnresolvedResponse`. Depuis la conservation du dernier rapport, cette donnée peut appartenir à la tentative précédente. Exemple : un ancien rapport partiel arrêté sur réponse non résolue, suivi d'un timeout avant toute nouvelle observation, affichait à tort le libellé « réponse non résolue » pour la nouvelle tentative.
- Correction : ajout de `FlexFuelVatFailureReason` dans `CalibrationWorkspaceScreen.kt`, distinct du rapport conservé. Le ViewModel affecte `UNRESOLVED_RESPONSE` uniquement à l'exception de rapport partiel correspondante, et `INTERRUPTED` aux timeouts/erreurs ordinaires. Démarrage, succès et invalidation d'identité réinitialisent cette raison. Le panneau choisit désormais son message à partir de cette raison, jamais à partir du rapport historique.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`.
- Commits : `ed7d764dcebb7b615f77c6ab40f5b05640bf6cef` (état), `7e113b06fb0197c976d20da52ebaad4b6b0e409a` (transitions ViewModel), `e9650b9706dc14e813b72c1ef34144d555154664` (affichage).
- Contrôle statique : toutes les transitions de démarrage, succès, rapport partiel, timeout, erreur générique et invalidation VIN/identité ont été relues. La propriété booléenne historique est conservée pour compatibilité des consommateurs éventuels ; la raison est un champ optionnel avec valeur par défaut. Aucun test, build, compilation ou CI lancé.
- État : distinction entre preuve historique conservée et cause d'échec de la tentative courante — implémentée et raccordée. La validation reste au jalon 2.1.2.
- Prochaine tâche : poursuivre l'audit du chemin d'erreur VAT et des libérations de réservation/canal lors des échecs avant première observation ; conserver les preuves uniquement tant que leur contexte d'identité/transport reste valide.


### Audit statique complémentaire — réservation UDS et retrait du transport

- Relecture de `BluetoothObdManager.readSelectedFlexFuelVatCandidates()`, `withSelectedUdsReadSession()`, `withStnUdsSessionAtEpoch()`, `withElmUdsReadSession()` et `withJ2534BridgeUdsSessionAtEpoch()`.
- Résultat : le délai global de 90 s enveloppe la réservation UDS entière. Les voies ELM/STN restaurent le profil d'origine dans `NonCancellable` avant de libérer le mutex, tant que l'époque de transport est toujours la même. La voie J2534 garde la réservation jusqu'à la fin du bloc ; en timeout global, le gestionnaire retire ensuite uniquement le transport dont l'époque correspond. Les exceptions de rapport partiel sont explicitement propagées sans être remplacées par une erreur d'époque.
- `disconnectIfCurrent(epoch)` est protégé par `adapterLifecycleLock` et vérifie l'époque avant de fermer quoi que ce soit : une opération VAT ancienne ne peut donc pas fermer une reconnexion plus récente.
- Aucun défaut de libération/réservation confirmé ; aucune modification du gestionnaire nécessaire.
- Fichiers inspectés : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`, `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite concrète : audit de la cohérence de l'état après reconnexion et nouvelle tentative VAT, notamment du bouton de relance et de la disponibilité de la route physique ; ne pas élargir le périmètre.


### Audit statique complémentaire — nouvelle connexion et disponibilité de la relance

- Relecture de `CalibrationViewModel.canReadFlexFuelVatCandidates()`, `ConnectionViewModel.nextConnectionGeneration()`, `markAdapterDisconnected()` et `clearVehicleEvidence()`.
- Résultat : une sélection/reconnexion d'adaptateur incrémente la génération de connexion et invalide explicitement l'identité GMLAN, le rapport VAT, les identifiants Mode 09 et la capture physique. La route VAT n'est réadmise qu'après une nouvelle identité Mode 09 attribuée à l'ECM 7E8, une nouvelle observation GMLAN compatible et la disponibilité actuelle du profil UDS 33 ou du bridge J2534 connecté. Le bouton UI reçoit le même prédicat de capacité et reste désactivé pendant les autres acquisitions.
- Le rapport historique conservé lors d'une relance VAT ne survit donc pas à un changement de connexion ou de véhicule ; il reste seulement disponible pendant une relance au sein du même contexte valide.
- Aucun défaut de disponibilité/ré-admission confirmé ; aucune modification supplémentaire nécessaire.
- Fichiers inspectés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite concrète : poursuivre l'inspection des cas de cancellation et de cycle de vie du ViewModel afin de garantir qu'une acquisition annulée ne laisse ni verrou UI actif ni rapport associé à une génération obsolète.


### Audit statique complémentaire — annulation et cycle de vie VAT

- Relecture de `CalibrationViewModel.invalidateGmlanIdentity()`, du cycle `launch/try/catch/finally` de `readFlexFuelVatCandidates()`, des références à `gmlanIdentityJob` et du nettoyage du ViewModel hôte.
- Résultat : le changement de génération précède l'annulation ; l'invalidation remet immédiatement `isGmlanReading` à faux et efface les preuves de l'ancienne session. Le `finally` de l'ancien job ne peut pas effacer l'indicateur d'une opération successeur, car il ne publie que si sa génération est toujours propriétaire. L'annulation parent est propagée et n'est pas convertie en échec de transport. Les erreurs non liées à une perte de transport restent affichées comme tentative interrompue ; les pertes physiques passent par la politique commune de retrait de connexion.
- Le job est également inclus dans le nettoyage global du ViewModel hôte avant la déconnexion finale.
- Aucun défaut de verrou UI ou de publication tardive confirmé ; aucune modification supplémentaire nécessaire.
- Fichiers inspectés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite concrète : effectuer une dernière lecture cohérente des transitions et du panneau après les nouveaux champs d'état, puis confirmer l'état de la PR et du journal.


## 2026-12-26 — externalisation des libellés de la carte carburant LFX 2012

- Reprise après clôture du parcours de restitution VAT : sélection d'une finition UI existante dans la même carte FlexFuel LFX 2012, sans ouvrir de nouveau protocole ni de nouvelle fonction ECU.
- Défaut de cohérence : les libellés de référence carburant avant intervention, remplacement/suppression, confirmation, aide de comparaison et export étaient codés en ternaires FR/EN dans le composable. Les libellés CAN RX, recherche de références de pièce, avertissement d'identité agrégée, CALID et CVN étaient également écrits directement dans le panneau.
- Correction : extraction des 18 ressources utilisées par la carte vers `values/flexfuel_lfx2012_strings.xml` et `values-fr/flexfuel_lfx2012_strings.xml`. Le composable utilise désormais `stringResource` pour ces libellés et paramètres formatés ; la locale Android choisit la langue, sans logique FR/EN dupliquée dans ces textes.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/res/values/flexfuel_lfx2012_strings.xml`, `app/src/main/res/values-fr/flexfuel_lfx2012_strings.xml`.
- Commits : `ce7500d6b7ee52140e85921233415bd11f616d26` (raccordement UI), `49934f262ffa605df5151eac259642ad7a90c86a` (ressources EN), `3c4e638d8ff4a212afcb3d2a4d9fed3f3184bfc2` (ressources FR).
- Contrôle statique uniquement : 18 clés présentes dans les deux fichiers, aucune clé manquante côté FR ou code, aucune clé dupliquée. Les références formatées sont transmises via `stringResource`. Aucune suite de tests, compilation, build, CI ou validation physique lancée.
- État : localisation des libellés ciblés — terminée et raccordée. Les actions métier de lecture, épinglage, comparaison et export n'ont pas été modifiées.
- Suite concrète : poursuivre la finition du même écran LFX 2012 en recherchant les autres libellés utilisateurs encore codés en dur et vérifier les transitions d'affichage après échec/annulation, sans toucher à la qualification d'identité déjà couverte.


- Complément du même lot de localisation : les libellés de comparaison du type de carburant PID 51 et le suffixe hexadécimal de sa valeur sont maintenant eux aussi externalisés en ressources EN/FR. Le PID reste explicitement un code de type carburant, jamais un pourcentage d'éthanol.
- Commits complémentaires : `3e14dd260c7adecaf9cd9409e0a4b436c068b9c3` (raccordement UI), `9d9f3aae1c239db68bee64d43754d213ee3321d7` (EN), `47671610caf676bd6ffee9864c5a6129b1750409` (FR).


## 2026-12-26 — distinction UI entre annulation manuelle et échec de lecture LFX

- Défaut confirmé dans le parcours utilisateur : le bouton « Stop » annulait correctement le job, mais l'interface affichait ensuite le texte d'échec de lecture suivi du message « lecture annulée ». Une annulation volontaire était donc présentée visuellement comme une erreur.
- Correction : ajout de `fuelSnapshotCancelled` à `CalibrationWorkspaceState`. Le ViewModel remet ce marqueur à faux au début d'une lecture, après succès, lors des erreurs ordinaires, des refus de préconditions et de l'invalidation du contexte ; il ne le positionne à vrai que lorsque le job courant est annulé alors que son contexte reste valide (cas du Stop explicite). Le panneau affiche alors le message d'annulation dédié, neutre, sans préfixe d'échec rouge. Les véritables exceptions gardent leur message d'échec.
- Conservation du comportement de données : l'annulation manuelle peut restaurer le dernier relevé vérifié du même VIN/répondant ; ce relevé reste signalé comme conservé/non courant et n'est pas réutilisé comme mesure fraîche. Une annulation provoquée par une invalidation de compte, véhicule ou connexion ne restaure rien, car le contexte n'est plus courant.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commits : `3198c12ed09956971acbac2334e7d371612e797b` (état UI et libellé), `87cba23ebb8c3b22c33dbec7d9a45b040d0293a6` (transitions ViewModel).
- Contrôle statique : marqueur réinitialisé sur effacement, début, succès, refus de préconditions et erreur ordinaire ; positionné uniquement dans le catch d'annulation du job courant. Le panneau distingue l'annulation des erreurs. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : distinction annulation/échec — implémentée et raccordée. Le comportement réel de l'annulation reste à valider physiquement au jalon 2.1.2.
- Suite concrète : examiner la présentation des erreurs ordinaires et des erreurs de transport dans le même panneau, en conservant le message détaillé quand il existe et en évitant les états visuels ambigus.


- Complément de traitement d'erreur du même panneau : si une exception de lecture ne fournit aucun message (ou seulement des espaces), le ViewModel fournit désormais un détail de repli localisé au lieu d'afficher un libellé d'échec vide. Les détails d'exception non vides restent conservés et limités à 180 caractères.
- Ressources EN/FR ajoutées dans `app/src/main/res/values/strings.xml` et `app/src/main/res/values-fr/strings.xml` ; raccordement dans `CalibrationViewModel.kt`.
- Commits : `35f76a08ff6d70429a45491c2805768da5e9c67e` (fallback ViewModel), `568166031c1eba93b4dcda6db9449c74a310b231` (EN), `6e6ee495ed8e232a21c3e3b57ecd6f81d5ea4850` (FR).
- Contrôle statique : la clé de repli existe dans les deux ressources et le catch d'erreur l'utilise uniquement lorsque le détail d'exception est vide. Aucun test, build, compilation ou CI lancé.


## 2026-12-26 — restitution du détail des erreurs d'acquisition VAT

- Défaut confirmé dans le même panneau : les erreurs VAT ordinaires étaient réduites à un état générique « interrompu », même lorsque l'exception contenait un détail utile. Les timeouts n'avaient pas non plus de précision propre à l'acquisition.
- Correction : ajout de `flexFuelVatFailureDetail` à l'état de l'atelier, séparé du rapport brut conservé. Le ViewModel conserve un message d'exception non vide (180 caractères maximum), fournit un repli localisé si le message est vide et expose un détail localisé dédié aux timeouts. Les réponses non résolues gardent leur libellé spécifique sans être transformées en erreur de transport.
- Le panneau VAT affiche le détail sous le statut d'échec. Les détails sont réinitialisés au démarrage d'une nouvelle tentative, après succès et lors de l'invalidation de l'identité. Une perte physique de transport reste traitée par le gestionnaire commun : retrait de la liaison et notification globale de perte de connexion ; aucune preuve de l'ancienne session n'est restaurée.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/res/values/flexfuel_identity_audit_strings.xml`, `app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml`.
- Contrôle statique : raccordement du champ d'état, transitions démarrage/succès/rapport partiel/timeout/exception/invalidation et affichage relus dans les sources GitHub. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : détail des erreurs ordinaires et timeouts — implémenté et raccordé ; perte de transport — reste gérée par le chemin global de déconnexion et invalidation, sans réutiliser le rapport comme preuve courante.
- Suite concrète : poursuivre l'inspection de la carte LFX 2012 sur les états de conservation et de fraîcheur après une acquisition VAT partielle ou interrompue, puis documenter les limites réellement restantes du parcours utilisateur.


### Complément du même parcours VAT — provenance du rapport affiché

- L'inspection de l'écran a révélé une ambiguïté d'état : tout rapport visible portait le libellé « preuve historique », y compris le snapshot de progression et le rapport final de la tentative en cours/dernière. À l'inverse, une ancienne preuve conservée pendant une relance sans nouvelle observation devait rester explicitement historique.
- Ajout de `flexFuelVatReadFromLatestAttempt` dans l'état UI. Il passe à faux au début d'une tentative et lors de l'invalidation ; il passe à vrai uniquement lorsqu'un snapshot de progression, un rapport complet ou un rapport partiel de la tentative est effectivement publié. Un timeout avant toute observation conserve donc correctement l'étiquette historique de l'ancien rapport.
- Le panneau choisit désormais entre « dernière acquisition » et « preuve historique » à partir de cette provenance explicite. Le détail d'erreur nullable utilise en outre une présentation sûre sans dépendre d'un smart-cast nullable.
- Contrôle statique : transitions de provenance et ressources FR/EN raccordées, sans modifier la politique d'acquisition, les observations brutes ni les règles d'invalidation. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.


### Références GitHub — lot de restitution VAT et provenance UI

- Détail d'erreur : `47280865fc1b5f162694f1d99ca8fecbf84d4609` (état), `3532304e191abc48a726062f910c57b3ea939317` (ViewModel), `3ea5d3ce49a313f350633fd1f1781b9ab46c7651` (panneau), `b976d3b82d142fd212e6b2412028ec248f63fbc8` (EN), `c8d93ccf80384b607086944fb8e15ae23f05b4da` (FR), `73e042b0fe81108e2503949cce45ece33562c0e2` (journal).
- Provenance du rapport : `491816210776eb484a9f99c10f014656c93edd0e` (état), `921569dea9ad4e8a6f5be41d626cf6894a8b5044` (ViewModel), `52518e3a0c0842e091e47e2bbbd4fe6ffcfac380` (panneau), `002130147b979fdae988e8aeb6a253eae84b1f0a` (EN), `223a2f622eced6c84f991737b085cb1035fb590b` (FR), `c40243fc8538b16b74b03a6013f42c7906ece844` (journal).
- Dernier balayage statique de `FlexFuelIdentityAuditPanel.kt` : aucune prose visible supplémentaire codée en dur détectée ; les chaînes littérales restantes correspondent aux préfixes de trames TX, au format d'observation hexadécimal et à un libellé de presse-papiers.


### Complément du même parcours VAT — provenance et motif dans l'export CSV

- Lacune confirmée : l'interface montrait le statut de la tentative (historique, dernière acquisition, en cours ou échec) et son détail, mais le CSV exportait uniquement le rapport d'observations. Un export de preuve partielle pouvait donc perdre le contexte expliquant son arrêt.
- Correction : l'encodeur CSV accepte maintenant la provenance de tentative, l'état en cours, le booléen d'échec, la catégorie d'échec et le détail. Il ajoute une ligne `acquisition` au même schéma CSV, avec états explicites `HISTORICAL`, `IN_PROGRESS`, catégorie d'échec ou dernière tentative sans échec enregistré. Le détail reste limité à 180 caractères et bénéficie du même échappement CSV que les autres champs.
- Les trois actions UI (copier, enregistrer via SAF, partager) transmettent le même snapshot de rapport et le même contexte d'état. L'export historique reste marqué historique même si une tentative suivante a échoué avant sa première observation ; un rapport partiel courant conserve son motif.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`.
- Contrôle statique : trois appels UI raccordés au nouvel encodeur ; ligne d'acquisition émise avant les lignes d'observation ; aucune valeur technique calculée ou qualifiée ajoutée. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : export du contexte de provenance/échec — implémenté et raccordé aux trois voies d'export ; validation des fichiers dans les applications tableur et essais physiques réservés au jalon 2.1.2.


- Commits du lot CSV : `d801d3bf1f37bd276b21d75c670aa51d31af5eea` (encodeur), `6f2e90445fcd481f7b9ec340142176b6ed11ac42` (raccordement des trois actions), `ea9bd9cf2f115587467630025b115f91b497a04c` (journal), `9c07adb70403dcfdb574dee800e56c0a7fefb5a4` (caractère BOM UTF-8), `d4c4ed0833d6c9b3d175abf90f9a62ee5857cae6` (séparation de la provenance du rapport et de l'état de la dernière tentative).
- Précision de format : la ligne `acquisition` sépare désormais `reportProvenance` (rapport courant ou historique) de `latestAttemptStatus` (en cours, interrompu ou sans échec enregistré). Ainsi, un timeout avant la première observation ne rattache pas à tort son détail au rapport historique conservé.


## 2026-12-26 — cohérence des invalidations VAT lors d'une nouvelle identification

- Inspection ciblée des transitions qui effacent `flexFuelVatRead` : trois chemins distincts (démarrage d'une identification GMLAN, échec de cette identification, démarrage d'une nouvelle capture d'identité Mode 09) effaçaient le rapport et le booléen d'échec mais laissaient subsister la provenance de tentative et/ou le détail d'erreur VAT précédent.
- Défaut : état interne incohérent après remplacement de l'identité. Même si le panneau ne montrait pas le détail sans rapport associé, un ancien motif pouvait rester dans le ViewModel et contaminer une future évolution de l'affichage/export.
- Correction dans `CalibrationViewModel.kt` : les trois chemins réinitialisent maintenant ensemble le rapport VAT, l'état d'échec, la provenance `flexFuelVatReadFromLatestAttempt`, le motif et le détail. Les invalidations de contexte existantes conservent leur nettoyage complet.
- Contrôle statique : les trois sites d'effacement du rapport ont été relus et alignés sur le même invariant ; aucun protocole, DID, transport ou comportement d'acquisition modifié. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : nettoyage des états VAT lors des transitions d'identité — implémenté dans les trois chemins concernés. Validation d'intégration toujours réservée au jalon 2.1.2.


## 2026-12-26 — indicateur d'activité propre à la lecture VAT

- Défaut UI confirmé : l'identification GMLAN et la lecture VAT partageaient volontairement le verrou `isGmlanReading`, mais le bouton VAT utilisait aussi ce verrou pour afficher son spinner. Pendant une simple lecture d'identité GMLAN, les deux boutons affichaient donc simultanément une activité VAT/GMLAN, alors qu'une seule opération VAT n'était pas en cours.
- Correction : ajout de `isFlexFuelVatReading` à l'état de l'atelier. Le ViewModel l'active uniquement au démarrage VAT et le libère dans le `finally` propriétaire de cette tentative ; invalidation, démarrage/échec d'une identification GMLAN et nouvelle capture Mode 09 le réinitialisent également. Le verrou global `isGmlanReading` reste inchangé pour préserver l'exclusion mutuelle.
- Le bouton VAT affiche désormais son indicateur uniquement pour une acquisition VAT réelle ; le bouton d'identification continue d'utiliser le verrou GMLAN commun.
- Fichiers modifiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`.
- Contrôle statique : activation VAT limitée à `readFlexFuelVatCandidates`, libération dans son `finally`, indicateurs UI séparés ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : indication d'activité des deux actions GMLAN/VAT — corrigée côté état et interface. Validation fonctionnelle réservée au jalon 2.1.2.


### Références GitHub — cohérence des états VAT et indicateur d'activité

- Nettoyage des transitions d'identité : `1a290b104dfeb1b139679946a2569ee6b9f98fa4` (ViewModel), `eefca9e0a16ba908cbd0b350cc612f3b696522af` (journal).
- Indicateur VAT dédié : `7fe6bc9a543d8c0491b8f9de8aeaa3e48bf4c6ea` (état UI), `1baa847bfc3497683c6eabcb0ac482235f9633e8` (ViewModel), `665afc27617728c0c8dd9c8ecce92308f12aaeb3` (panneau), `ef0e44aa10f3c333f8e3aaebaacdbf3a433c5072` (journal).


## 2026-12-26 — cohérence du statut d'acquisition dans les exports VAT

- Relecture des trois voies d'export du panneau (copie, SAF/enregistrement, partage) après séparation des indicateurs GMLAN/VAT.
- Défaut de cohérence : les trois encodeurs recevaient encore `state.isGmlanReading` pour produire le statut `IN_PROGRESS`, alors que l'interface dispose maintenant de `isFlexFuelVatReading`. Les invariants actuels empêchent normalement l'export d'un ancien rapport pendant une nouvelle identification GMLAN, mais le statut exporté doit décrire explicitement l'acquisition VAT, pas le verrou de transport partagé.
- Correction : les trois actions transmettent désormais `state.isFlexFuelVatReading` à l'encodeur. Le verrou `isGmlanReading` reste réservé à l'exclusion mutuelle et à l'état global d'identification.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`.
- Contrôle statique : trois appels d'export alignés sur le nouvel état dédié ; aucune modification du schéma CSV, des observations, des règles d'identité ou du transport. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : statut d'activité exporté — aligné sur l'activité VAT réelle.


## 2026-12-26 — précision de qualification du relevé mémoire dans le CSV VAT

- L'audit du chemin d'export a montré que `memory_read_state=COMPLETE` était calculé uniquement à partir du nombre de fenêtres tentées (7), même si une ou plusieurs réponses étaient négatives. Le même libellé pouvait apparaître après sept tentatives suivies d'un échec de la relecture d'identité finale.
- Correction : le statut terminal devient `ALL_FIELDS_ATTEMPTED`, qui décrit uniquement la couverture des sept requêtes et ne suggère pas que toutes les réponses sont positives ni que l'identité finale a été confirmée. L'export expose également les nombres de réponses positives, négatives, pending et malformées. Les lignes brutes individuelles restent inchangées.
- Les états `UNAVAILABLE`, `NOT_ATTEMPTED_AFTER_UNRESOLVED_RESPONSE`, `NO_OBSERVATIONS`, `PARTIAL_STOPPED` et `PARTIAL` sont conservés.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`.
- Contrôle statique : agrégats dérivés exclusivement des statuts déjà présents dans les observations ; aucune valeur constructeur ou qualification d'étalonnage ajoutée. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : qualification de couverture mémoire dans l'export — clarifiée sans confondre couverture des requêtes et succès des réponses.


### Références GitHub — cohérence des exports et couverture mémoire VAT

- Statut d'activité exporté depuis le booléen VAT dédié : `12eb520651e459c0a715481693b92832b4fd4162` (panneau), `b1ca43ed3bf73bb38191e8f42df8975ff249c516` (journal).
- Qualification de couverture et compteurs de statuts mémoire : `18f0374c9e1c1e566e951470aefd096d18fe85f3` (CSV), `594a7622e9def128234f7d1013c979ac53cf7b96` (journal).


## 2026-12-26 — raccordement réel du panneau d'audit VAT au parcours LFX 2012

- Défaut d'intégration confirmé dans le parcours utilisateur : `FlexFuelIdentityAuditPanel` contenait les actions GMLAN/VAT, les baselines et les trois exports, mais `CalibrationWorkspaceScreen` ne l'appelait pas. Les méthodes ViewModel existaient, cependant le panneau VAT n'était pas exposé dans l'écran atelier.
- Correction : insertion du panneau dans la carte LFX 2012 de `CalibrationWorkspaceScreen`, immédiatement après le relevé physique LFX. Le panneau reçoit l'état de l'atelier, le VIN et l'année du véhicule, la disponibilité réelle des routes, les quatre opérations de pin/clear des baselines et leurs prédicats d'admission, ainsi que les callbacks de lecture GMLAN et VAT.
- Raccordement à `CamaroDiagApp` : les actions et états proviennent directement de `CalibrationViewModel` (`canReadFlexFuelVatCandidates`, `readFlexFuelVatCandidates`, pin/clear identité et OS). Aucun traitement simulé ou valeur d'identité ajoutée.
- Évitement du doublon : lorsque le pont J2534 est connecté, le bouton et l'identité GMLAN déjà présents dans le panneau de pont restent la voie visible ; le nouveau panneau masque ses contrôles GMLAN équivalents, tout en conservant ses fonctions VAT et baseline. Hors J2534, le panneau d'audit expose l'action GMLAN via la capacité de route réellement calculée par le ViewModel.
- Fichiers modifiés : `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`, `FlexFuelIdentityAuditPanel.kt`.
- Contrôle statique : appel du panneau depuis l'item LFX 2012, callback ViewModel vers la lecture VAT, états d'admission des baselines, absence de double bouton GMLAN sur la route J2534. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : panneau d'audit VAT — désormais raccordé à l'écran LFX 2012 et à ses traitements ViewModel. Les validations d'exécution et physiques restent réservées au jalon 2.1.2.

## 2026-12-26 — export d'une première tentative VAT échouée sans rapport publié

- Lacune confirmée : lorsqu'une première acquisition VAT échouait avant le premier snapshot d'observation, l'écran affichait le motif et le détail, mais les actions CSV n'existaient que dans le bloc d'un rapport. Aucun export ne permettait donc de conserver le contexte de cet échec initial.
- Correction : ajout de `encodeAttemptWithoutReport` dans `FlexFuelVatCandidateCsv.kt`. Le CSV conserve le VIN sélectionné, l'OSID et le CAN répondant déjà observés, le motif d'échec et le détail borné à 180 caractères. Il indique explicitement `NO_REPORT` et `no_observation_report_published`; les champs de date de capture, requête, protocole et réponses restent vides plutôt que d'être inventés. Le détail passe par le même échappement CSV.
- Raccordement UI : lorsque aucun rapport correspondant au VIN n'est disponible et que la dernière tentative a échoué, le panneau propose copier, enregistrer via SAF et partager, avec le même traitement d'erreur que les exports de rapport. Si un rapport historique existe pour le VIN, le chemin existant continue d'exporter ce rapport et le statut distinct de la dernière tentative.
- Ressources EN/FR ajoutées pour préciser qu'il s'agit uniquement du contexte d'échec et qu'aucune réponse ECU n'est présente.
- Fichiers modifiés : `FlexFuelVatCandidateCsv.kt`, `FlexFuelIdentityAuditPanel.kt`, `values/flexfuel_lfx2012_strings.xml`, `values-fr/flexfuel_lfx2012_strings.xml`.
- Commits : `c3a4bb6697f96e21c1c70bcd3c7f65c4f9354e9f` (encodeur), `67cde39d73a7b563bfec48bb44ca0b104ce373cf` (EN), `14d365a1aa00c65b001622b65aec95fb70147cda` (FR), `337c1022e32c922e0b8ca4701e5dc20f0de17dd3` (raccordement UI).
- Contrôle statique : méthode présente, appel UI présent, trois actions raccordées, ressources EN/FR présentes. Aucune valeur de mesure, réponse ou date d'acquisition synthétique. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : export du contexte d'échec sans rapport — implémenté et raccordé aux trois voies ; validation d'exécution réservée au jalon 2.1.2.
- Suite concrète : poursuivre l'audit de cohérence des états affichés/exportés lorsque l'identité GMLAN n'est plus disponible après une perte de transport, afin de ne pas masquer un échec ni rattacher des métadonnées à une identité devenue obsolète.

 
## 2026-12-26 — statut explicite après annulation d’une acquisition VAT

- Défaut : lorsque le job VAT était annulé alors que son contexte d’identité restait valide (par exemple annulation interne après progression), le `CancellationException` était simplement propagé. Le `finally` libérait bien les indicateurs, mais une éventuelle preuve partielle restait marquée comme dernière acquisition sans motif d’interruption ; le CSV pouvait donc exporter `NO_RECORDED_FAILURE`.
- Correction : dans le `catch (CancellationException)`, si la génération possède toujours le contexte courant, l'état VAT reçoit `readFailed=true`, le motif `INTERRUPTED` et un détail explicite FR/EN. Si le contexte a été invalidé ou remplacé, `current()` est faux et aucune donnée de l'ancienne session n'est republiée. L'exception continue d'être propagée et le `finally` existant reste responsable de libérer les indicateurs appartenant à cette génération.
- Fichiers modifiés : `CalibrationViewModel.kt`, ressources `values/flexfuel_identity_audit_strings.xml` et `values-fr/flexfuel_identity_audit_strings.xml`.
- État : interruption d’une acquisition VAT encore propriétaire de son contexte — explicitement reflétée dans l'interface et l'export ; invalidation de contexte — toujours silencieuse et sans pollution de la nouvelle session. Contrôle statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Prochaine étape : poursuivre la vérification des transitions de conservation/invalidation des preuves et de leur représentation dans les exports du même parcours LFX 2012.
- Complément de l'audit après perte de transport : `reportConnectionLoss` termine par `markAdapterDisconnected`; `ConnectionViewModel.markAdapterDisconnected` appelle `clearVehicleEvidence`, tandis que la transition de connexion invalide explicitement `gmlanIdentity` et les preuves VAT. Le nouvel export sans rapport n'est donc proposé que si l'identité GMLAN de la tentative est encore dans le contexte courant (notamment timeout sans perte de liaison). Après perte réelle de transport, le contexte est volontairement invalidé et aucune exportation ne réutilise l'ancien OSID/CAN comme identité courante. Ce comportement est conservé : préserver ces métadonnées exigerait un état d'archive historique séparé, explicitement détaché de la session active, et ne doit pas être ajouté implicitement dans ce correctif.


## 2026-12-26 — détail d'arrêt conservé pour une réponse VAT non résolue

- Défaut : le chemin `FlexFuelCandidateReadIncompleteException` publiait bien le rapport partiel et le motif `UNRESOLVED_RESPONSE`, mais laissait `flexFuelVatFailureDetail` à `null`. L'interface affichait l'avertissement générique, tandis que le CSV ne conservait que le code de motif et le marqueur d'arrêt ; l'explication de la retraite du transport n'était pas attachée à la tentative.
- Correction : le ViewModel associe maintenant à cette tentative un détail localisé FR/EN qui précise que la réponse ECU est restée non résolue, que le transport a été retiré et que les observations sont partielles. Le même détail est visible dans le panneau et transmis par les trois exports CSV existants.
- Fichiers modifiés : `CalibrationViewModel.kt`, `values/flexfuel_identity_audit_strings.xml`, `values-fr/flexfuel_identity_audit_strings.xml`, présent journal.
- Contrôle statique : le détail n'est défini que dans le catch de l'exception d'acquisition incomplète ; le rapport partiel, le motif `UNRESOLVED_RESPONSE` et le retrait de transport ne sont pas modifiés. Les deux ressources utilisent la même clé. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : détail d'interruption VAT non résolue — raccordé à l'état, à l'interface et aux exports ; validation d'exécution réservée au jalon 2.1.2.


## 2026-12-26 — provenance exacte du relevé conservé après expiration VAT

- Défaut : le détail de timeout affirmait que tout relevé conservé était historique. Or le callback de progression publie explicitement les snapshots de l'acquisition courante avec `flexFuelVatReadFromLatestAttempt=true` ; un timeout peut donc laisser une preuve partielle de la tentative en cours.
- Correction : les ressources EN/FR indiquent maintenant que les observations conservées peuvent appartenir à la tentative courante, qu'elles restent partielles et qu'elles ne prouvent pas une lecture achevée. La provenance reste déterminée par l'état réel du ViewModel et non par le texte.
- Fichiers modifiés : ressources `flexfuel_identity_audit_strings.xml` EN/FR et présent journal.
- Contrôle statique : les deux textes correspondent au chemin `TimeoutCancellationException` ; aucune modification du statut, de la provenance ou des données capturées. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : formulation de timeout — corrigée pour ne plus contredire la provenance latest/historique.


## 2026-12-26 — statut CSV distinct pour acquisition achevée et rapport historique

- Défaut : l'encodeur VAT utilisait `NO_RECORDED_FAILURE` aussi bien pour une acquisition courante achevée sans erreur que pour un rapport historique. Le champ `latest_attempt_status` ne décrivait donc pas explicitement une réussite et pouvait sembler qualifier la tentative courante alors que la ligne portait un rapport historique.
- Correction : statut dérivé des indicateurs de la dernière tentative, indépendamment de la provenance du rapport : `IN_PROGRESS` pendant la lecture, motif d'échec ou `FAILED_WITHOUT_CLASSIFICATION` en cas d'échec, `COMPLETED` si le rapport exporté est celui de la dernière acquisition publiée sans échec, et `NO_RECORDED_FAILURE` lorsqu'aucun échec n'est enregistré pour la dernière tentative. Aucun statut n'est déduit des observations ECU.
- Fichiers modifiés : `FlexFuelVatCandidateCsv.kt` et présent journal.
- Contrôle statique : les trois exports de rapport appellent le même encodeur ; l'export sans rapport garde son statut d'échec propre. La provenance `LATEST_ATTEMPT/HISTORICAL` reste distincte du statut de tentative. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : qualification de statut CSV — corrigée dans l'encodeur partagé et donc raccordée aux actions copier/enregistrer/partager.
- Commits du lot : `5c09b91e97b35cd2d95fb2fcc833435ceea1ac2d` (première qualification), `f0b38b867f83b9b1c6a912adc1a10141599962cd` (séparation stricte provenance/statut), `502de07fa92b91ced24c9aaa366eb3dc2eeb89f2` (journal aligné sur la sémantique finale).


- Précision de cohérence du statut : la provenance du rapport et le statut de la dernière tentative sont deux dimensions indépendantes. Le statut de tentative reste donc calculé à partir de `isReading/readFailed` même lorsque le rapport exporté est historique ; `COMPLETED` n'est émis que lorsque le rapport exporté appartient à la dernière tentative et que celle-ci n'a pas échoué. Le libellé `NOT_CURRENT_ATTEMPT` a été écarté pour ne pas masquer l'échec éventuel de la dernière tentative lors de l'export d'un rapport historique.


## 2026-12-26 — provenance explicite de la référence épinglée dans l'export carburant LFX

- Défaut de traçabilité : l'export détaillé V3 conservait les lignes physiques et leurs horodatages, mais n'identifiait pas le relevé choisi comme référence. Cette référence peut aussi survivre à l'éviction de son échantillon de la fenêtre glissante de 512 relevés ; l'export de l'historique ne signalait alors pas que le point de comparaison n'était plus inclus.
- Correction : chaque relevé exporté porte maintenant un rôle explicite `HISTORY`, `PINNED_REFERENCE`, `LATEST` ou `PINNED_REFERENCE_AND_LATEST`. Si la référence épinglée est absente de la fenêtre exportée, une ligne de métadonnées dédiée indique son horodatage et `PINNED_REFERENCE_NOT_INCLUDED`, sans fabriquer de valeurs PID.
- Cohérence de publication : le ViewModel capture l'horodatage de référence avec le jeu d'échantillons et refuse la publication si la référence est remplacée ou effacée pendant l'export.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelHistoryCsv.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, présent journal.
- Contrôle statique : en-tête et largeur de ligne alignés sur 15 colonnes ; chaque ligne de mesure reçoit le rôle de son échantillon ; la ligne de référence absente contient uniquement les métadonnées connues. Aucune valeur mesurée ou réponse ECU ajoutée. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : provenance de référence dans le CSV détaillé — implémentée et raccordée à l'export historique et à l'export de comparaison épinglée ; le schéma est incrémenté en V4 pour signaler la nouvelle colonne ; validation d'exécution réservée au jalon 2.1.2.
- Suite concrète : auditer statiquement `LfxFuelEndpointComparison` contre les lignes `OBSERVATION` V5 : unités, disponibilité, timestamps exacts des deux endpoints et absence de delta lorsque l'une des réponses est manquante ou non prise en charge.


### Références GitHub — provenance de la référence LFX

- `19ed7ec89280a6256edd9ddebf838524b2267679` : ajout des rôles d'échantillon et de la ligne de référence absente ; capture et contrôle de stabilité de l'horodatage épinglé dans le ViewModel.
- `294b2f6791d884b8fee48a7cbd0eed2f259e38f5` : incrément du marqueur de schéma de V3 à V4 pour rendre explicite l'évolution de la structure CSV.


## 2026-12-26 — parité entre synthèse affichée et export de comparaison LFX

- Défaut confirmé : le panneau `FlexFuelEvidencePanel` affiche `pairedEvidence` calculé sur toute la fenêtre glissante ; l'action d'export de comparaison épinglée exporte volontairement uniquement les deux endpoints. Le CSV détaillé ne contenait donc pas les compteurs/plages agrégés visibles dans le panneau, et ne permettait pas de rattacher clairement la synthèse affichée à son périmètre.
- Correction : le CSV passe en V5 et ajoute des lignes typées `EVIDENCE_SUMMARY` / `DERIVED_EVIDENCE`, distinctes des lignes physiques `OBSERVATION`. Elles reprennent les compteurs d'identité, les couvertures éthanol/type carburant/contexte, les distributions de trims par paire, les valeurs courantes qualifiées et les horodatages. Les métriques dérivées ne sont jamais présentées comme des mesures brutes.
- Raccordement : le ViewModel capture séparément le jeu d'observations exporté et la fenêtre complète qui alimente le panneau. Pour une comparaison épinglée, les lignes physiques restent limitées aux deux endpoints, tandis que les lignes de synthèse décrivent explicitement la fenêtre glissante affichée. La publication est annulée si cette fenêtre change pendant l'export.
- Fichiers modifiés : `Lfx2012FuelHistoryCsv.kt`, `CalibrationViewModel.kt`, présent journal.
- Statut : export détaillé — parité de périmètre avec la synthèse affichée implémentée et raccordée ; contrôle statique uniquement, aucune exécution de test/build/CI, aucune communication ou écriture ECU, aucun accès Firebase. Validation d'exécution réservée au jalon 2.1.2.


- Précision de cohérence V5 : la fenêtre agrégée peut contenir des relevés non vérifiés ; ils restent dans le dénominateur de `survey_count` et sont exclus des valeurs qualifiées selon la logique partagée avec l'écran. Le contrôle export exige une identité de session commune, mais ne supprime pas ces observations du calcul de couverture. Les bornes temporelles de la fenêtre et `latest_survey_verified` sont exportées explicitement.


- Sémantique des lignes V5 : les valeurs courantes brutes restent portées par les lignes `OBSERVATION` des endpoints ; les lignes `EVIDENCE_SUMMARY` ne dupliquent que les compteurs, plages et écarts dérivés. Les observations non vérifiées restent comptabilisées dans la fenêtre mais ne sont pas promues en valeurs qualifiées.


### Références GitHub — parité synthèse / export V5

- `a4191e30fb048611faf03bcd4a9a287457863750` : lignes d'observations et de synthèse V5 ; capture de la fenêtre complète et raccordement du ViewModel.
- `7291c77a712be657bc26dd3fe0df46401bab7180` : alignement des indicateurs de vérification, bornes temporelles et portée de comparaison.
- `1dd5d98c0145b8fcf02633fa0d9db35a44f5f0a0` : séparation stricte des observations courantes et des métriques dérivées.


- Documentation utilisateur FR/EN mise à jour : schéma CSV V5, distinction OBSERVATION / EVIDENCE_SUMMARY, portée rolling-window des statistiques, export des deux endpoints épinglés et comportement lorsque la référence est évincée.

- `21d19e4c492fe064d5848a3c382f8bab42122e62` : documentation utilisateur FR/EN du schéma V5 et de ses périmètres d'export.


## 2026-12-26 — comparaison des endpoints LFX raccordée à l'export détaillé

- Audit statique : le modèle partagé `Lfx2012FuelSessionHistory.EndpointComparison` calcule les écarts uniquement à partir des valeurs qualifiées des deux endpoints ; les lectures PID exposent explicitement leur disponibilité, et le contexte moteur conserve ses lectures éventuellement absentes. Le CSV V5 exportait les observations physiques et la synthèse glissante, mais ne sérialisait pas cette comparaison exacte.
- Correction : passage du schéma à V6 et ajout de lignes `ENDPOINT_COMPARISON` produites par le même `compareEndpoints(first,last)` que l'historique. Elles exposent les timestamps exacts, la disponibilité avant/après, les deltas de PID en points de pourcentage et les deltas du contexte dans leurs unités. Les deltas ne sont pas émis si l'une des deux valeurs est absente ou non rapportée ; les lectures de type carburant restent des codes d'énumération, jamais des pourcentages. Pour les contextes non numériques, seule l'égalité des octets est fournie lorsqu'elle est observable.
- Raccordement : export détaillé commun aux parcours historique et comparaison épinglée ; les observations brutes restent distinctes des lignes calculées. Le modèle endpoint ne transforme pas les relevés séquentiels en preuve de conditions moteur équivalentes.
- Fichiers modifiés : `Lfx2012FuelHistoryCsv.kt`, documentation utilisateur FR/EN, présent journal.
- Statut : sérialisation des endpoints implémentée dans l'encodeur partagé ; vérification statique uniquement. Aucun test/build/CI, aucune communication/écriture ECU, aucun accès Firebase. Validation d'exécution réservée au jalon 2.1.2.
- Suite concrète : audit statique de la portée d'export lorsque la référence épinglée est évincée de la fenêtre glissante et de la cohérence entre les actions UI d'historique et de comparaison.


## 2026-12-26 — parité des métadonnées dans l'export récent CAN

- Défaut : l'export JSON récent indiquait correctement `completeCapture=false`, mais omettait l'état d'autodétection et la taille de la fenêtre d'analyse. Il n'explicitait pas non plus que l'archive brute et le journal complet étaient absents. Sa garde de publication ne comparait pas tous les métadonnées de profil/capture au snapshot initial.
- Correction : ajout de `rawArchiveIncluded`, `eventJournalIncluded`, `autoProfileStatus`, `analysisFrameCount` et `analysisWindowTruncated`. La vérification avant publication compare aussi profil, statut automatique, refus passif, obligation/échec d'archive, compteur RX et taille de rapport.
- Raccordement : mêmes distinctions sémantiques que l'export texte complet, tout en conservant le contrat du JSON récent comme export borné non complet. Aucun champ ne suggère une validation physique.
- Fichiers modifiés : `CanConsoleViewModel.kt`, `docs/CAN_CONSOLE_EXPORT.md`, présent journal.
- Garde affinée : la publication compare la liste complète des trames analysées, et pas seulement sa taille, afin de refuser un rapport remplacé à cardinalité identique. Commit complémentaire : `d71eec85b5055adcc6bf15ac543dff29b15d501a`.
- Statut : métadonnées de l'export récent — implémentées et raccordées à son chemin de publication ; validation d'exécution réservée au jalon 2.1.2. Console CAN globale non clôturée.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.

## 2026-12-26 — métadonnées de complétude dans l'export CAN

- Défaut : l'export complet indiquait le profil et les événements, mais ne rendait pas explicites dans le fichier la différence entre une capture physique complète, un journal de console seul, un profil automatique non confirmé et un refus de moniteur passif.
- Correction : ajout d'un bloc de métadonnées machine `key=value` à l'en-tête : état de capture, qualification du profil automatique, refus passif, obligation/inclusion de l'archive brute, inclusion du journal d'événements, nombre de trames RX physiques décodées, taille de la fenêtre d'analyse et indicateur de troncature.
- Raccordement : les champs sont calculés depuis le snapshot réellement exporté et les fichiers validés au moment de la publication ; ils ne sont pas déduits d'un ACK ECU ni présentés comme une validation de communication.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CanConsoleViewModel.kt`, `docs/CAN_CONSOLE_EXPORT.md`, présent journal.
- Statut : métadonnées exportées — implémentées dans le chemin d'export complet ; l'exécution reste à valider au jalon 2.1.2. La console CAN globale n'est pas déclarée clôturée.
- Précision après relecture du contrat fail-closed : l'export complet étant refusé lorsque `rawArchiveFailed=true`, aucun état `INCOMPLETE` n'est émis dans un fichier complet. Le marqueur de troncature considère aussi l'absence de rapport comme une fenêtre d'analyse de zéro trame.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.

## 2026-12-26 — garde TX CAN réappliquée au point d'envoi

- Audit statique du parcours CAN : l'interface appelait bien `confirmRawCanConsoleFrame`, qui vérifiait génération de contexte, profil admis, capacité TX et disponibilité. Toutefois, la méthode interne `sendRawCanConsoleFrame` conservait une seconde entrée appelable qui ne réappliquait pas cette politique et ne vérifiait pas que le texte journalisé correspondait exactement à la trame fournie.
- Correction : la méthode d'envoi revalide désormais elle-même le contexte de confirmation, l'admission du profil courant, la capacité matérielle TX, l'absence de campagne concurrente et l'identité exacte de la trame (ID, format étendu et octets). Une entrée incohérente ou un contexte périmé est refusé avant tout appel transport.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CanConsoleViewModel.kt`.
- Statut : garde de sécurité raccordée au point d'envoi réel ; aucune transmission CAN/ECU effectuée. Vérification statique uniquement. Aucun test, build, compilation, CI ou accès Firebase.
- Commit : `733bfb25e6ab19fdaca268b6e91fc44f2b548e58` (garde TX au point d'envoi).
- Suite concrète : audit des actions de console et des états finaux exportables après annulation/perte de transport, puis clôture du raccordement CAN avant de revenir aux autres modules 2.1.2.


## 2026-12-26 — remise à l'état prêt après terminaison de capture CAN

- Défaut : le callback de restauration plaçait la console en phase `RESTORING`, mais les chemins de succès, arrêt utilisateur, échec de transport, échec de détection automatique et arrêt d'un job annulé avant son démarrage ne remettaient pas systématiquement la phase à l'état initial. La capture pouvait donc être inactive tout en conservant une phase de restauration obsolète. L'action Effacer conservait également le dernier message terminal après suppression des preuves.
- Correction : chaque chemin terminal de capture remet maintenant `capturePhase` à `PREPARING` lorsque `isCapturing=false`. L'action Effacer remet aussi la phase à l'état prêt et efface le message associé aux preuves supprimées. Les résultats d'autodétection, l'état du profil et les indicateurs d'échec restent conservés lorsqu'ils sont encore pertinents ; aucune preuve n'est promue ou effacée implicitement hors de l'action Effacer.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CanConsoleViewModel.kt`.
- Contrôle : relecture statique des chemins de fin normaux, annulation pendant découverte automatique, annulation pendant capture, exception transport/écriture et fallback de job annulé avant exécution. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État : cohérence de phase terminale et du message après Effacer — correction du ViewModel raccordé aux callbacks UI existants ; validation d'exécution réservée au jalon 2.1.2. Console CAN globale toujours non clôturée.
- Suite concrète : poursuivre la clôture du parcours CAN, puis reprendre les raccordements logiciels FlexFuel #52 sans prétendre qualifier les profils OEM E39/E39A.


### Complément d'audit — transitions gérées par le ViewModel parent

- La relecture des appels de `discardCanMonitor()` a révélé trois autres sorties qui terminent la capture depuis `MainViewModel` : changement de compte, perte de transport et changement de véhicule avec conservation de la console. Elles forçaient `isCapturing=false` sans réinitialiser `capturePhase`.
- Ces trois transitions remettent maintenant aussi la phase à `PREPARING`. La perte de transport conserve son indicateur d'archive interrompue ; le changement de véhicule conserve sa politique d'invalidation/conservation existante. Aucun changement de comportement transport ou de conservation des preuves.
- Fichier supplémentaire modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Contrôle statique : les trois écritures parentales de `isCapturing=false` sont maintenant alignées avec l'état terminal. Aucun test/build/CI/ECU/Firebase.


## 2026-12-26 — horodatage exact des lignes de comparaison FlexFuel V6

- Défaut : dans les lignes `ENDPOINT_COMPARISON`, la colonne `utc_millis` était toujours renseignée avec l'horodatage final, y compris pour les lignes `before.*`. La valeur `before.utc_millis` était correcte, mais la colonne d'horodatage de la ligne pouvait faire attribuer à tort une disponibilité ou une observation de référence au relevé final.
- Correction : l'encodeur accepte désormais l'horodatage de l'endpoint associé. Les disponibilités et valeurs brutes `before` portent le timestamp de référence ; les lignes `after` portent celui du dernier relevé ; les deltas et indicateurs de comparaison restent horodatés sur l'endpoint final. Le schéma reste V6, aucun champ n'est supprimé.
- Raccordement : export historique et export de comparaison épinglée utilisent le même encodeur ; seules les lignes calculées concernées changent de timestamp de ligne. Aucune acquisition ni commande ECU modifiée.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelHistoryCsv.kt`, son test de contrat, documentation FR/EN et présent journal.
- Contrôle : assertion ajoutée pour les timestamps des lignes `before`, `after` et `delta`. Test non exécuté conformément à l'interdiction avant 2.1.2 ; aucun build/compilation/CI, aucune communication ou écriture ECU, aucun accès Firebase.
- Statut : correction du contrat de sérialisation implémentée et raccordée à l'encodeur détaillé partagé ; validation automatisée réservée au jalon 2.1.2. La qualification d'activation FlexFuel E39/E39A reste bloquée par les preuves OEM et la validation physique décrites dans `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md`.

- Complément de précision : les lignes `fuel_type.*_availability=NOT_CAPTURED` conservent elles aussi le timestamp de leur endpoint, même en l'absence de réponse PID 51.


## 2026-12-26 — capture atomique et export de comparaison historique FlexFuel

- Défaut : le ViewModel capturait séparément la paire épinglée, la fenêtre complète et l'horodatage de référence via plusieurs appels synchronisés distincts. Les gardes ultérieures rejetaient déjà la plupart des changements concurrents, mais le contrat reposait sur plusieurs instantanés au lieu d'un seul état cohérent. Côté interface, l'export de comparaison était en plus désactivé si la dernière lecture courante n'était plus affichable, même lorsque la paire physique vérifiée restait conservée après un échec de lecture ultérieur.
- Correction : ajout de `snapshotForExport` et `matchesExportSnapshot` à `Lfx2012FuelHistoryWindow`. La paire sélectionnée, les observations agrégées et le timestamp épinglé sont désormais détachés sous un même verrou ; le ViewModel vérifie exactement ce snapshot avant le traitement et avant publication.
- Interface : l'export de comparaison reste accessible lorsque le couple physique conservé est encore valide dans la session courante, même si une tentative de lecture plus récente a échoué. L'interface affiche alors explicitement que la comparaison n'est pas actuelle. La publication continue d'être bloquée pendant une acquisition ou si le compte, le véhicule, la connexion, la référence ou l'historique changent.
- Tests ajoutés au code : conservation de la référence évincée dans le snapshot d'export et refus après ajout d'un nouveau relevé ou remplacement de la référence. Non exécutés conformément à l'interdiction avant 2.1.2.
- Documentation FR/EN et journal mis à jour. Aucun test/build/compilation/CI, aucune communication ou écriture ECU, aucun accès Firebase.
- Statut : capture atomique et garde de publication implémentées et raccordées au ViewModel ; export historique conservé après échec d'une lecture ultérieure accessible avec indication de données non actuelles. Validation automatisée réservée au jalon 2.1.2.


## 2026-12-26 — réservation du transport pendant le nettoyage d'une acquisition FlexFuel annulée

- Défaut identifié dans le cycle d'acquisition : `clearFuelAcquisition()` invalide immédiatement la génération, annule le job et remet l'indicateur UI à l'état inactif. L'annulation coroutine reste toutefois asynchrone ; pendant ce délai, les gardes de plusieurs entrées OBD/ECU ne consultaient que les indicateurs UI et pouvaient admettre une nouvelle lecture avant la fin effective du nettoyage de l'ancien job.
- Correction : ajout de `hasPendingFuelSnapshotCleanup()`, fondé sur l'état réel du `Job` et non sur le seul état d'affichage. Les prédicats et points d'entrée de lecture FlexFuel/identité, GMLAN et VAT refusent désormais une nouvelle opération tant que l'ancien job n'est pas terminé. Le verrou est libéré automatiquement à la fin effective du job ; les chemins normaux restent inchangés.
- Le verrou ne conserve ni ne republie les données d'une ancienne génération. Il complète les gardes de génération, VIN, compte, connexion et époque de transport déjà présentes.
- Documentation FR/EN mise à jour. Fichiers modifiés : `CalibrationViewModel.kt`, `FLEXFUEL_LFX2012_READ_ONLY_FR.md`, `FLEXFUEL_LFX2012_READ_ONLY_EN.md`, présent journal.
- Vérification statique uniquement : points d'entrée et prédicats concernés relus. Aucun test, build, compilation, CI, communication ou écriture ECU ; aucun accès Firebase. Validation d'exécution réservée au jalon 2.1.2.


## 2026-12-26 — admission des acquisitions : exclusion du job propriétaire

- Défaut structurel identifié par lecture statique : `diagnosticCampaignPending()` comptabilisait tous les jobs actifs, y compris le job qui exécutait lui-même la lecture. Les gardes `current()` de l'acquisition LFX 2012, de l'identification GMLAN, de la lecture des candidats VAT et de l'identification Mode 09 réappelaient `functionalCampaignBlocked()` après suspension. Elles pouvaient donc s'auto-invalider dès que leur propre Job était enregistré dans le ViewModel.
- Correction : admission centrale paramétrée par un `Job?` propriétaire à exclure. Les opérations continuent d'être bloquées par tous les autres jobs actifs ; seule l'opération appelante est ignorée dans son propre contrôle de continuation. Les chemins d'admission UI et les actions externes gardent le comportement global inchangé.
- Raccordements : LFX, GMLAN, VAT et identification Mode 09 capturent le Job racine de leur coroutine et le transmettent aux gardes de capacité qui doivent autoriser leur propre opération. Les états de busy et les générations restent en place pour empêcher les opérations concurrentes et la publication d'une ancienne génération.
- Fichiers modifiés : `MainViewModel.kt`, `CalibrationViewModel.kt`, présent journal et documentation FR/EN.
- Vérification statique uniquement : signatures, appels d'admission, capture du Job propriétaire et gardes de publication relus. Aucun test, build, compilation, CI, communication ou écriture ECU ; aucun accès Firebase. Validation d'exécution réservée au jalon 2.1.2.


## 2026-12-26 — attendre le nettoyage FlexFuel avant une transition de transport

- Défaut identifié par inspection croisée de `ConnectionViewModel.kt`, `CalibrationViewModel.kt` et `MainViewModel.kt` : les transitions de connexion/déconnexion invalidaient et annulaient les acquisitions LFX, Mode 09 et GMLAN/VAT, mais ne joignaient pas systématiquement leurs jobs avant `markAdapterDisconnected()`, `disconnect()` ou l'ouverture du transport suivant. L'annulation coroutine étant asynchrone, la fermeture pouvait précéder la fin du nettoyage d'une session OBD/J2534 déjà engagée.
- Correction dans `ConnectionViewModel.kt` : ajout de `awaitFlexFuelReadCleanup()`, qui capture les jobs LFX, Mode 09 et GMLAN/VAT invalidés et attend leur terminaison effective avec `join()`.
- Raccordements : attente ajoutée aux quatre transitions concernées — connexion J2534, connexion d'un adaptateur physique, déconnexion volontaire et basculement vers le simulateur. Chaque transition vérifie encore sa génération après l'attente avant d'accéder au transport.
- Aucun nouvel échange ECU, aucune écriture, aucun profil OEM ajouté. Les données historiques restent invalidées selon les règles de compte, véhicule et connexion déjà en place.
- Fichiers modifiés pour ce lot : `ConnectionViewModel.kt`, documentation FR/EN et présent journal.
- Inspection statique : les quatre sites d'attente et leur ordre par rapport à `markAdapterDisconnected()`/à l'ouverture du transport ont été relus. Aucun test, build, compilation, CI, communication ECU ou accès Firebase.
- Suite concrète : examiner la même frontière d'annulation lors des changements de compte et de la perte de communication, sans affaiblir la fermeture immédiate de sécurité ni mélanger les générations d'identité.


## 2026-12-26 — sérialisation des nettoyages FlexFuel lors d'un changement de compte ou d'une perte de transport

- Défaut : le changement de compte et le traitement d'une perte de communication invalidaient les générations et annulaient les acquisitions, mais appelaient immédiatement `obdManager.disconnect()`. L'annulation coroutine étant asynchrone, la fermeture physique pouvait précéder la sortie des sessions OBD/J2534 des lectures LFX, Mode 09 ou GMLAN/VAT.
- Correction : les deux chemins capturent les jobs de diagnostic concernés avant invalidation, annulent/invalident les opérations et attendent leur terminaison avec `join()` dans une coroutine de nettoyage. Le transport est ensuite fermé et son état UI réinitialisé.
- Protection contre les courses : le nettoyage différé vérifie la génération de connexion (et, pour le changement de compte, la génération de session). Si une nouvelle connexion ou un autre compte a pris la main, l'ancien nettoyage ne ferme jamais le nouveau transport.
- `clearVehicleEvidence` accepte désormais `disconnectTransport=false` pour le changement de compte : l'invalidation des preuves reste immédiate, mais la fermeture physique est reportée après le nettoyage des jobs.
- Fichier modifié : `MainViewModel.kt`. Les transitions de connexion existantes continuent d'utiliser leur attente FlexFuel avant de réutiliser le transport.
- Contrôle statique uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase. La validation d'exécution reste regroupée au jalon 2.1.2.


## 2026-12-26 — changement de véhicule pendant une acquisition FlexFuel

- Défaut : clearVehicleEvidence invalidait les acquisitions et fermait immédiatement le pont J2534. L'annulation coroutine étant asynchrone, une session de lecture LFX, Mode 09 ou GMLAN/VAT pouvait encore utiliser le transport au moment de sa fermeture.
- Correction : capture des jobs de lecture avant invalidation ; lorsque l'un d'eux est encore actif, la fermeture J2534 attend leur terminaison effective. L'invalidation des preuves et de l'identité reste immédiate.
- Protection contre les courses : une génération de nettoyage propre aux changements de contexte véhicule et la génération de connexion empêchent un nettoyage ancien de fermer un pont repris par une transition plus récente.
- Raccordement : le chemin commun est utilisé par VehicleViewModel.updateVehicle() et updateVin(), y compris la sélection d'un véhicule sauvegardé et la synchronisation du VIN.
- Fichiers modifiés : MainViewModel.kt, FLEXFUEL_LFX2012_READ_ONLY_FR.md, FLEXFUEL_LFX2012_READ_ONLY_EN.md, présent journal.
- Contrôle statique : capture des jobs avant invalidation, attente avant fermeture J2534 et vérification des générations relues dans le chemin de clearVehicleEvidence. Aucun test, build, compilation, CI, communication/écriture ECU ou accès Firebase.
- Suite concrète : poursuivre l'audit de l'identité physique avant/après acquisition et vérifier que les exports refusent tout contexte véhicule remplacé, sans supprimer les références épinglées valides dans la même session.

- Précision de course : la condition d'attente considère aussi les jobs en cours d'annulation (`!isCompleted`), et pas uniquement ceux encore `isActive`. Un job annulé mais dont le nettoyage n'est pas terminé doit continuer à réserver le transport.

- Complément de portée : la réservation avant fermeture J2534 inclut aussi les jobs de capture mémoire J2534, de lecture UDS améliorée et de scan OBD, car le même nettoyage invalide/annule ces parcours dans clearVehicleEvidence(). Leur annulation ne doit pas non plus être confondue avec la fin effective de leur session transport.


## 2026-12-26 — réservation complète du transport lors des transitions de compte et de liaison

- Défaut : les chemins `onAccountSessionChanged()` et `reportConnectionLoss()` attendaient les acquisitions FlexFuel et les identifications, mais omettaient plusieurs jobs diagnostiques pouvant encore posséder une session physique. La même liste utilisée par le changement de véhicule était également incomplète pour les opérations CAN et les audits kilométriques.
- Correction : les trois chemins capturent désormais avant invalidation/annulation la même liste de jobs susceptibles de détenir le transport : connexion/découverte, campagne fonctionnelle et nettoyage natif, scan OBD, audit et restauration kilométriques, UDS, identifications Mode 09/GMLAN, acquisition FlexFuel, capture mémoire J2534, capture/requête CAN et leurs variantes détachées.
- La déconnexion attend la fin de chaque job capturé (`join()`), puis vérifie la génération de connexion (et la génération de compte sur changement de compte) avant de fermer le transport. Un nettoyage obsolète ne peut donc pas fermer une liaison de remplacement.
- Les traitements locaux de catalogue et d'archives ne sont pas inclus : ils n'utilisent pas de session OBD/J2534.
- Fichiers modifiés : `MainViewModel.kt`, documentation FlexFuel FR/EN et présent journal.
- Contrôle statique : les trois listes de réservation ont été alignées sur les jobs de diagnostic de `onCleared()` et incluent les jobs CAN actifs/détachés. Aucun test, build, compilation, CI, communication/écriture ECU ou accès Firebase.
- Suite concrète : poursuivre l'inspection des chemins de reconnexion et de restauration des jobs kilométriques/diagnostiques afin de confirmer que leurs propres générations rejettent tout résultat produit après invalidation du compte ou de la liaison.

- Correction complémentaire de la perte de liaison : `reportConnectionLoss()` capturait les jobs concernés mais n'invalidait pas explicitement toutes leurs générations. Il appelle maintenant aussi `invalidateEnhancedUdsReads()`, `invalidateCalibrationIdentity()`, `invalidateGmlanIdentity()` et `invalidateMemoryCapture()` après avoir capturé les jobs et avancé la génération de connexion. Les lectures UDS, scans OBD, audits kilométriques, identifications et captures mémoire sont donc annulés/infirmés avant la présentation de l'état déconnecté ; leur nettoyage reste attendu avant la fermeture du transport.


## 2026-12-26 — sérialisation des reconnexions et du débranchement explicite

- Défaut : les transitions de `ConnectionViewModel` attendaient uniquement LFX/Mode 09/GMLAN avant de réutiliser le transport. Les générations invalidées annulaient aussi UDS, scan OBD, audit kilométrique, restauration d'historique et capture mémoire J2534, mais ces jobs n'étaient pas tous joints. De plus, `markAdapterDisconnected()` déclenchait son propre nettoyage J2534 différé alors que l'appelant pouvait ouvrir une nouvelle connexion sans attendre ce nettoyage.
- Correction : capture des jobs de lecture avant `nextConnectionGeneration()` (important car la restauration kilométrique efface ensuite sa référence), puis `join()` après invalidation. Après arrêt et jointure des jobs CAN actifs/détachés, l'ancien transport est fermé explicitement avant toute nouvelle connexion ou activation du simulateur.
- `markAdapterDisconnected(disconnectTransport=false)` est utilisé dans ces transitions sérialisées pour empêcher un deuxième nettoyage différé concurrent. Le chemin de déconnexion conserve sa fermeture explicite, puis marque l'adaptateur sans relancer de fermeture.
- Périmètre du helper : acquisition FlexFuel, identifications Mode 09/GMLAN, capture mémoire J2534, UDS, scan OBD et tâches d'audit/restauration kilométriques. Les jobs CAN restent arrêtés et joints dans leur séquence dédiée.
- Fichiers modifiés : `ConnectionViewModel.kt`, `MainViewModel.kt`, documentation FlexFuel FR/EN et présent journal.
- Contrôle statique : quatre transitions vérifiées pour capture avant invalidation, attente avant fermeture, puis ouverture ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite concrète : examiner les transitions de permission USB/Bluetooth et les chemins de reconnexion automatique afin de vérifier qu'ils passent tous par la même séquence sérialisée.

- Complément de sérialisation : les transitions J2534 et simulateur attendent également la fin du nettoyage natif déjà engagé (après l'avoir annulé), comme le faisaient déjà les chemins USB/Bluetooth/Wi-Fi et déconnexion. Ce job est aussi conservé dans la capture commune des opérations susceptibles de réserver le transport.


## 2026-12-26 — découverte Bluetooth et fermeture unique sur toutes les transitions

- Relecture du journal et du code après le commit `0444d7d`. La transition vers le simulateur annulait `nativeFunctionalCleanup` mais ne joignait pas ce job avant de fermer l'ancien transport et d'activer le simulateur. Elle ne réservait pas non plus la découverte Bluetooth déjà en cours. Les transitions J2534 et déconnexion explicite ne capturaient/joignaient pas davantage cette découverte.
- Correction dans `ConnectionViewModel.kt` : les transitions J2534, déconnexion explicite et simulateur capturent le job `bluetoothDiscoveryJob`, l'annulent avant l'invalidation de génération et le joignent avant toute fermeture/réutilisation du transport. Les jobs de nettoyage natif restent capturés dans la liste commune de jobs diagnostiques et sont attendus via `awaitDiagnosticReadCleanup()`.
- Correction dans `MainViewModel.kt` : la perte de liaison annule également une découverte Bluetooth encore active. Après l'appel explicite à `obdManager.disconnect()`, les chemins de perte de liaison et de changement de compte appellent maintenant `markAdapterDisconnected(disconnectTransport = false)`. Cela évite de déclencher un second nettoyage J2534 asynchrone après la fermeture déjà attendue, lequel aurait pu entrer en concurrence avec une nouvelle liaison.
- Le wrapper MainViewModel propage désormais le paramètre `disconnectTransport` avec sa valeur par défaut conservée ; les appels existants sans argument gardent leur comportement. Les transitions qui possèdent déjà la fermeture passent explicitement `false`.
- Fichiers modifiés : `ConnectionViewModel.kt`, `MainViewModel.kt`, présent journal.
- Commits : `9ae77d1` (attente de la découverte Bluetooth sur J2534/déconnexion/simulateur) ; `f19dfb9` (annulation de la découverte à la perte de liaison et suppression des doubles fermetures différées après perte/changement de compte).
- Contrôle : relecture statique des chemins J2534, USB/Bluetooth/Wi-Fi via `connectWithResult`, déconnexion explicite, simulateur, changement de compte et perte de liaison ; confirmation de la capture avant invalidation et des `join()` avant fermeture. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État GitHub après le lot initial : branche `chore/unified-ci`, HEAD `f19dfb9512b9f3f94b56499e91657030dbb23f8f`, PR #139 ouverte/brouillon/non fusionnée ; branches `main` et `chore/unified-ci` uniquement. Aucune revue ni nouveau commentaire en attente identifié. Le journal a ensuite été actualisé par `87afdf7`, `29598def` puis `3130d4f`; ces commits sont documentaires et ne changent pas le code du lot.
- Suite concrète : auditer les résultats publiés par les acquisitions kilométriques et diagnostiques suspendues (notamment les points de commit UI/DAO/export) pour vérifier qu'elles contrôlent la génération de compte, de véhicule et de connexion juste avant publication durable, et pas seulement après le retour du transport.


- Complément de l'audit de réservation : `refreshPairedDevices()` refusait une nouvelle découverte uniquement lorsque l'ancien scan ou une transition de connexion était `isActive`. Après `cancel()`, un job peut être inactif tout en poursuivant son nettoyage ; une seconde découverte pouvait alors remplacer la référence du premier job avant sa terminaison. Le garde utilise maintenant `isCompleted == false` pour conserver la réservation jusqu'à la fin effective. Dans `connectWithResult()`, les deux `nativeCleanup.join()` redondants ont été retirés : le même job est déjà capturé dans `pendingReadCleanup` et joint par le helper commun.
- Audit statique complémentaire de publication : les explorations kilométriques sont admises par `launchEnhancedUdsRead()`, dont le prédicat de contexte lie génération UDS, compte, connexion, profil véhicule, profil simulation et licence. Les mises à jour d'exploration vérifient ce prédicat ; `MileageHistoryStore.append()` le revérifie avant lecture/encodage, avant écriture et avant validation atomique. Le scan OBD complet lie également son résultat à ses générations compte/connexion/véhicule/profil avant publication ; son export vérifie la même connexion et l'identité de l'objet rapport avant publication du fichier. L'audit kilométrique lie le résultat à sa génération dédiée, au compte, à la connexion, au profil de simulation et au véhicule sélectionné avant publication. Ces protections ont été relues, pas exécutées.
- Commit complémentaire : `5a741aeecf167da2ad9dec7f2bc263315cfd3d67` — réservation de la découverte jusqu'à terminaison de l'annulation et suppression des jointures natives redondantes.


## 2026-12-26 — garde de contexte sur l'export des explorations kilométriques

- Relecture statique du parcours runMileageExploration() et de exportMileageExploration().
- Constat : l'acquisition est admise par launchEnhancedUdsRead avec garde de compte, véhicule, profil de simulation et connexion ; en revanche, l'export ne revérifiait que le compte, la licence, l'objet rapport et le VIN. Un changement de profil/connexion pendant l'export, notamment avec le même VIN, n'était donc pas couvert par le garde de publication.
- Correction dans MileageViewModel.kt : l'export capture maintenant le profil véhicule complet, la génération de connexion et le profil de simulation. Le garde vérifie ces trois éléments avant encodage, avant publication du fichier et avant affichage du chemin, ainsi que l'absence d'une nouvelle acquisition/audit concurrente. Le VIN est normalisé avec Locale.ROOT.
- Portée : protection contre une publication sous un contexte UI remplacé pendant l'export. Les relevés historiques conservés par VIN restent exportables lorsqu'ils sont sélectionnés dans le contexte courant ; aucune identité ECU physique supplémentaire n'est inventée.
- Contrôle statique : lecture du code d'admission, de l'export et du contrat MileageHistoryStore.append(..., requireCurrent). Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/MileageViewModel.kt, présent journal.
- Commit code : 2518da2cf2a792e6e4ee3c020766c73672683286.
- Suite concrète : poursuivre l'audit des rapports kilométriques et de leur provenance persistée (notamment les relevés restaurés) avant de toucher aux autres exports.


## 2026-12-26 — identité véhicule complète lors de la restauration de l'historique kilométrique

- Relecture statique de restoreMileageExploration() et du stockage local MileageHistoryStore.
- Défaut : la restauration vérifiait le compte, le VIN, la génération de connexion et le profil de simulation, mais pas l'intégralité du VehicleProfile. Un changement de génération/motorisation/transmission conservant le même VIN pouvait donc laisser la restauration asynchrone publier l'historique dans un contexte véhicule remplacé.
- Correction : capture du VehicleProfile complet au démarrage et comparaison d'égalité dans le garde avant publication de l'historique, des candidats, du rapport sélectionné et du message de résultat.
- La portée reste limitée à la publication asynchrone ; l'historique demeure stocké localement, cloisonné par compte et VIN, sans modification de Firebase ni suppression des captures antérieures.
- Contrôle statique : lecture du chemin de restauration, du merge VIN-scopé et du contrat de stockage atomique. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/MileageViewModel.kt, présent journal.
- Commit code : c23484e9b5b50532ecc319b09025c01b34551dbe.
- Suite concrète : examiner la sélection des captures historiques et la comparaison des relevés afin de confirmer que chaque résultat reste attaché au VIN et au véhicule qui l'a sélectionné.


## 2026-12-26 — audit de sélection et comparaison de l'historique kilométrique

- Relecture de `MileageViewModel.kt`, `MileageHistoryStore.kt`, `MileageHistoryCodec.kt`, `MileageAuditEngine.kt`, `CamaroDiagApp.kt` et du dossier antérieur `WORKLOG_2026-12-19_MILEAGE_COMPARISON_VIN.md`.
- Sélection UI : la liste historique est restaurée pour le VIN courant ; l'action sélectionne un relevé par couple (horodatage, route), refuse les doublons ambigus (`singleOrNull`), annule une restauration concurrente, puis recalcule les comparaisons uniquement avec les relevés antérieurs. Aucun accès ECU n'est déclenché par la sélection.
- Comparaison : `reviewHistory()` impose VIN et route identiques, état de revalidation VIN cohérent entre les deux captures, absence de conflit d'identité et antériorité stricte. Les octets de réponse sont reclassifiés à partir de la trame brute ; largeur, progression du compteur et delta kilométrique sont contrôlés. Les corrélations sans VIN relu aux deux extrémités restent explicitement des hypothèses et l'UI l'affiche ; ne pas rétrograder cette distinction historique.
- Persistance : `MileageHistoryStore` isole par compte et VIN, `AtomicFile` et CRC/version protègent l'écriture et la lecture. `MileageHistoryCodec` v2 conserve les captures brutes et les observations de contexte, limite le nombre/volume des captures et rejette les doublons de clé (horodatage, route).
- Limite concrète découverte : le schéma historique persiste VIN + route + échanges, mais pas le `VehicleProfile` complet ni une identité ECU indépendante (HW PN/Calibration ID/CVN corroborés). Les gardes ajoutés aux restaurations/exportations empêchent une publication asynchrone sous un profil remplacé, mais ne permettent pas de requalifier rétrospectivement deux profils différents ayant le même VIN. Le VIN et l'adresse de route ne sont pas une preuve d'identité physique ECU. Une évolution de schéma/migration serait nécessaire pour isoler durablement les historiques par profil sans détruire les anciennes captures ; décision de conception à demander avant ce changement.
- Résultat : sélection et comparaison existantes sont raccordées et leurs limites sont documentées ; pas de nouvelle fonctionnalité déclarée terminée. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Fichiers étudiés : `MileageViewModel.kt`, `MileageHistoryStore.kt`, `MileageHistoryCodec.kt`, `MileageAuditEngine.kt`, `CamaroDiagApp.kt`, `WORKLOG_2026-12-19_MILEAGE_COMPARISON_VIN.md`. Aucun fichier applicatif modifié dans ce complément.
- Suite concrète dans le même jalon : reprendre FlexFuel lecture seule et vérifier que l'UI ne présente aucune observation VAT/GDS2 candidate comme une mesure réelle d'éthanol ou comme une fonction activée ; conserver séparément la décision future sur le versionnement de l'historique kilométrique.


## 2026-12-26 — réservation de restauration kilométrique jusqu'à terminaison

- Relecture de `MileageViewModel.restoreMileageExploration()`, `selectMileageHistoryCapture()` et `MileageHistoryStore.load()` ; conservation du contrat `MileageHistoryCodec` (historique local par compte/VIN, versionné, borné, CRC, observations brutes conservées et champs dérivés reconstruits).
- Défaut : l'admission d'une restauration refusait uniquement `mileageHistoryRestoreJob?.isActive == true`. Après `cancel()`, un job peut ne plus être actif tout en poursuivant la sortie de son bloc IO/nettoyage ; une nouvelle restauration pouvait alors être admise et partager le même emplacement de job avant la fin effective de la précédente.
- Correction : le slot reste réservé tant que `isCompleted == false`. Une annulation demandée ne libère plus prématurément l'admission ; le nettoyage doit être terminé avant qu'une nouvelle restauration puisse démarrer.
- Portée : correction de concurrence du chargement historique ; aucune modification du format des archives, des preuves historiques ou des règles d'identité VIN. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Fichiers étudiés : `MileageViewModel.kt`, `MileageHistoryStore.kt`, `MileageHistoryCodec.kt`. Fichier modifié : `MileageViewModel.kt`, présent journal.
- Commit code : bf36def11b7d6a39b4829bb602cd0c6d57a1585b.
- Suite concrète : poursuivre l'inspection statique du cycle sélection/restauration/export et de l'attachement des observations historiques au même contexte, sans élargir le périmètre ni relancer de tests.


## 2026-12-26 — cohérence du profil de simulation pendant la lecture VAT FlexFuel

- Relecture du parcours `readFlexFuelVatCandidates()` (admission, garde avant/après les échanges et publication), de `canReadFlexFuelVatCandidates()` et de `FlexFuelVatCandidateReadPolicy`.
- Défaut précis : le jeton de lecture VAT capturait le compte, la génération de connexion, le `VehicleProfile` et la licence, mais pas `currentSimulationProfile`. Le garde d'admission consultait bien les états démo/simulation courants ; toutefois un remplacement du profil de simulation sans changement du profil véhicule ni de génération de connexion n'était pas directement lié au jeton de publication.
- Correction dans `CalibrationViewModel.kt` : capture de `currentSimulationProfile` au lancement et comparaison dans `contextCurrent()`. Les progressions partielles, rapports complets et états d'interruption ne peuvent plus être publiés après remplacement de ce profil.
- Les résultats VAT restent des observations candidates issues de lectures, distinctes des mesures OBD Mode 01 et de toute preuve d'activation FlexFuel. Aucun DID/service/offset supplémentaire ajouté ; les preuves historiques LFX/E39/E39A, OSID 12648907, paramètres HP Tuners/offsets et identifiants GDS2/VAT restent inchangés.
- Contrôle statique : lecture du garde, de la politique d'admission, de la publication des rapports et de l'invalidation GMLAN/VAT. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, présent journal.
- Commit code : 63c44443b2d1f52e0a2a6270548e8d202d505e23.
- Suite concrète : poursuivre l'audit des exports VAT et des comparaisons d'identité E39/E39A, en vérifiant que le contexte et la qualification affichés correspondent à l'instantané réellement exporté.


## 2026-12-26 — audit de raccordement FlexFuel lecture seule / VAT E39

- Relecture des fichiers `FLEXFUEL_LFX2012_READ_ONLY_FR.md`, `FlexFuelEvidencePanel.kt`, `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelOperatingContextPanel.kt`, `FlexFuelVatCandidateReadPolicy.kt`, `FlexFuelSensorCatalog.kt`, `FlexFuelSensorRecommendationPanel.kt`, `FlexFuelIdentityAuditPanel.kt`, `FlexFuelVatCandidateCsv.kt`, `CalibrationViewModel.kt`, `BluetoothObdManager.kt` et `GmlanFlexFuelCandidateRead.kt`.
- Lecture LFX : `readLfx2012FuelSnapshot()` exige le profil 2012/LFX/VIN, licence, canal physique, absence de simulation/démo et admission exclusive. L'acquisition passe par `readPhysicalFuelSurvey(expectedVin, guard)`, puis `inspectVerified`; la publication est sérialisée sur Main et lie compte, profil, génération de connexion et véhicule. L'historique de session distingue VIN, session, source et répondant ; les exports CSV V6 conservent réponses brutes, disponibilité, observations et données dérivées séparées. Épinglage et export revalident le même échantillon, répondant, session et fenêtre atomique.
- VAT : le bouton est explicite et non automatique. L'admission exige VIN Mode 09 physiquement attribué à l'ECM, OS GMLAN 12648907 sur 7E8, profil physique 2012 LFX et capacité de lecture 33. La session réserve le transport, relit l'identité avant/après, conserve les TX/RX, arrête après réponse non résolue, et retire la liaison lorsqu'une réponse tardive pourrait polluer les échanges suivants. Le CSV distingue dernière tentative/historique, identité finale, disponibilité mémoire, réponses DID, lectures mémoire et projection documentaire.
- Conservation des preuves E39 : les sources historiques `WORKLOG_2026-12-18_E39_LOCAL_DIDS.md`, `WORKLOG_2026-12-18_E39_REFERENCE_TRACE.md` et `WORKLOG_2026-12-18_E39_MEMORY_READ.md` ont été relues. Elles conservent notamment les 71 entrées locales 1A, la distinction 1A 3B / 22 0052, la table 22, le bit PID 52 nul dans les dix BIN, les offsets RAM, la tâche de persistance, le format GM 23/63 et les sept fenêtres éditeur (201, 20220, 330, 3145–3148). Ces résultats restent des preuves statiques sur l'OS/BIN de référence ; ils ne sont ni une validation physique de lecture ni une autorisation d'écriture. Les sept identifiants éditeur restent distincts des adresses/offsets et des candidats GDS2/VAT.
- Limite restante confirmée : le panneau OBD d'écriture ne dispose pas encore du fingerprint complet (famille ECU qualifiée, OSID, HW PN, CALID, CVN), ni d'un service ciblé OEM/readback/backup/recovery qualifié. `FlexFuelObdParameterPlan` reste bloqué ; `GmlanFlexFuelCandidateRead.Report.parameterSemanticsVerified` et `permitsWriting` restent faux. Ne pas ajouter de DID ou d'écriture à partir de la seule projection BIN.
- Conclusion statique : les parcours lecture seule et leurs actions UI/exports sont raccordés dans le code examiné ; aucune correction applicative sûre supplémentaire n'a été identifiée dans ces fichiers sans inventer une qualification constructeur. La fonctionnalité d'activation ciblée OBD demeure partiellement implémentée/bloquée par l'absence de procédure OEM et de fingerprint complet, sans déplacer cette tâche hors 2.1.2.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase. Fichiers étudiés uniquement ; aucun code applicatif modifié dans ce complément.
- Suite concrète : poursuivre l'audit statique des chemins de qualification et de présentation des résultats FlexFuel (en particulier distinction « observation VAT », « valeur brute mémoire », « projection documentaire » et « paramètre OEM qualifié »), puis traiter les raccordements logiciels indépendants de la procédure d'écriture constructeur.


### Complément — invalidation VAT lors du renouvellement de l'identité Mode 09

- Poursuite de la lecture statique du cycle VAT : `readFlexFuelVatCandidates()` dépend d'une identité Mode 09 physique fraîche pour son admission, puis conserve les rapports partiels pendant la lecture. Le gestionnaire peut retirer volontairement le transport après une capture bornée non résolue ; le contrôle de publication ne doit donc pas exiger que le transport soit encore connecté.
- Défaut complémentaire : le jeton VAT ne capturait pas `calibrationIdentityGeneration`. Un renouvellement/invalidation indépendant de l'identité Mode 09 pouvait donc ne pas être reflété par le seul jeton de compte/connexion/profil.
- Correction : capture de la génération d'identité physique à l'admission et contrôle dans `contextCurrent()`. Les progressions, rapports et erreurs VAT ne sont plus publiés si une nouvelle lecture/invalidation Mode 09 a commencé entre-temps. La correction conserve le cas de capture VAT bornée qui termine en retirant volontairement le transport.
- Fichier applicatif : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`. Aucun changement des identifiants/offsets techniques historiques ; aucun test, build, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit code : fc6fe472a6d8b52a637c977881a35295eaa25825.


## 2026-12-26 — cloisonnement des relevés kilométriques par profil véhicule

- Reprise à partir des deux corrections précédentes de `MileageViewModel.kt` (garde de contexte export et restauration), sans relancer les recherches FlexFuel historiques. État de branche vérifié : `chore/unified-ci`, PR #139 ouverte/brouillon/non fusionnée, branches `main` + `chore/unified-ci`, aucune revue ni thread inline ouvert.
- Défaut identifié dans le chemin existant : l'historique local et `MileageHistoryCodec` étaient cloisonnés par compte et VIN, mais les captures ne conservaient pas le profil sélectionné (année, moteur, transmission, marché). `reviewHistory()` comparait donc des compteurs de deux captures de même VIN et route sans pouvoir distinguer un changement de profil. Les exports d'exploration et l'inventaire de routes ne portaient pas non plus ce contexte.
- Correction `MileageAuditEngine.kt` : `ExplorePlan.vehicleContext` facultatif et stable ; les comparaisons exigent une égalité de contexte. Les captures historiques v1/v2 sans provenance de profil restent consultables et exportables comme preuves brutes, mais sont exclues des comparaisons candidates (pas de rapprochement rétroactif supposé). Les exports CSV/JSONL ajoutent `vehicle_profile_context` et refusent les lots multi-profils. L'export d'inventaire de routes porte aussi le contexte du profil.
- Correction `MileageHistoryCodec.kt` : format local version 3, sérialisation du profil sélectionné. Décodage conservé pour versions 1 et 2 : l'ancien contenu est restauré avec `vehicleContext=null`, sans perte ni réécriture arbitraire de preuves. La prochaine sauvegarde réencode le lot en v3 tout en conservant les captures historiques non qualifiables pour comparaison.
- Correction `MileageViewModel.kt` : contexte construit à partir de l'année modèle, moteur, transmission et marché du `VehicleProfile` sélectionné ; il est attaché à chaque nouvelle exploration. L'inventaire et l'export filtrent sur ce contexte, et les candidats sont comparés uniquement à des captures du même contexte.
- Limite explicitement conservée : ce contexte identifie le profil véhicule sélectionné, pas l'identité matérielle d'un calculateur. Les observations VIN et réponses brutes restent les preuves ECU disponibles ; aucun OSID, Hardware Part Number, Calibration ID, CVN ou identité physique ECU n'est inventé ni déduit. Une qualification par ECU nécessitera d'intégrer des identifiants réellement lus et corroborés.
- Fichiers modifiés : `mileageaudit/src/main/java/com/camarodiag/gen5/mileageaudit/MileageAuditEngine.kt`, `mileageaudit/src/main/java/com/camarodiag/gen5/mileageaudit/MileageHistoryCodec.kt`, `app/src/main/java/com/camarodiag/gen5/ui/MileageViewModel.kt`, présent journal.
- Commits code : `8cca6f97061eba880e43280bade37e1332626cdb` (comparaison profil), `af24aadefafd092830a8a5d8a5732cf4df2ed3e5` (codec v3), `3de92c915d75dea410b5577d9e1200db522aa6e7` (raccordement UI), `f32c347c486d04ff9dc4a2f9f91c791b69159f46` (provenance export), `8d5a5fbc16da35b286861efe55a9ef299c7c0a36` (inventaire), `c9b22b6c2260a8fe448ab1d3274a7aabd7c15529` (appel UI inventaire), `f793eca04a5b39bcd778b02786ebc7c629caeb8b` (refus exports multi-profils), `4dd216c6cdc267a0f4d4ceedc6f816393d60bd00` (exclusion des comparaisons legacy sans profil).
- Contrôle statique seulement : relus les chemins `runMileageExploration`, `restoreMileageExploration`, `selectMileageHistoryCapture`, `exportMileageExploration`, `mileageRouteInventory`, `MileageHistoryStore`, `MileageHistoryCodec` v1/v2/v3, `reviewHistory`, CSV/JSONL et inventaire. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- État après le lot : tête PR #139 = `4dd216c6cdc267a0f4d4ceedc6f816393d60bd00`; PR ouverte/brouillon/non fusionnée. Aucune revue/thread inline en attente identifiée.
- Suite concrète : poursuivre l'audit de l'interface d'historique pour rendre visibles les captures legacy sans provenance et leur statut non comparable, puis traiter l'identification ECU seulement à partir des lectures d'identité déjà raccordées ; ne pas assimiler le profil sélectionné à un calculateur physique.


## 2026-12-26 — présentation explicite des captures kilométriques legacy non comparables

- Relecture du panneau MileageScreen dans CamaroDiagApp.kt après le versionnement du contexte véhicule (codec v3 et filtrage des comparaisons par profil).
- Défaut UX : les captures v1/v2 restaurées sans vehicleContext restaient visibles et leurs observations brutes étaient conservées, mais l'interface n'expliquait pas pourquoi aucune comparaison inter-captures n'était produite ; l'utilisateur ne voyait que l'état VIN non revérifié et un résumé sans corrélation.
- Correction : ajout d'un message FR/EN sur le rapport sélectionné indiquant que le profil véhicule n'a pas été conservé, que les observations brutes restent consultables et que la comparaison est désactivée. Aucune donnée legacy n'est supprimée ou requalifiée.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt, présent journal. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit code : 4d74cdd3bdbf27cac49ac57c2a77994d65d96646.
- Suite concrète : poursuivre l'audit de la présentation des exports kilométriques legacy afin que le statut « profil inconnu / non comparable » soit également explicite dans les fichiers partagés, sans reconstruire artificiellement un profil pour les anciennes captures.


## 2026-12-26 — exclusion des comparaisons sur capture courante en conflit d'identité

- Audit du garde de comparaison après séparation des captures legacy sans profil.
- Défaut : reviewHistory() excluait les captures antérieures en conflit, mais ne refusait pas explicitement une capture courante dont identityConflict est vrai. Le panneau affichait « aucune hypothèse exploitable » alors que des lignes DID pouvaient encore être évaluées contre un historique antérieur.
- Correction : retour sans comparaison lorsque la capture courante porte un conflit d'identité. Les captures avec VIN non recontrôlé mais sans conflit restent traitées comme hypothèses (comportement historique conservé et explicitement signalé) ; les captures legacy sans vehicleContext restent non comparables.
- Fichier modifié : mileageaudit/src/main/java/com/camarodiag/gen5/mileageaudit/MileageAuditEngine.kt, présent journal. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit code : 2080d53972c3adcf757fb572389129131b45f56a.
- Suite concrète : ajouter au CSV/JSONL une raison d'exclusion explicite pour les lignes dont la comparaison est indisponible en raison du profil legacy ou d'un conflit d'identité.

## 2026-12-26 — qualification explicite dans les exports VAT

- Reprise du chemin d'export existant `FlexFuelVatCandidateCsv` et du raccordement dans `FlexFuelIdentityAuditPanel` : copie presse-papiers, sauvegarde via CreateDocument et partage sont déjà reliés à la même capture CSV immuable. Le cas d'échec sans rapport publié dispose aussi d'un export distinct ; aucun nouvel écran ni action parallèle n'a été ajouté.
- Le CSV complet conservait déjà les trames TX/RX, VIN, OSID, horodatage epoch, CAN IDs, protocole, statuts DID/mémoire, observations boot-part, provenance latest/historical et les drapeaux `parameter_semantics_verified=false` / `permits_writing=false`.
- Correction apportée à `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt` : ajout de lignes `schema` et `qualification_scope` aux exports avec et sans rapport. Le fichier porte désormais explicitement `observation_only=true`, `ethanol_measurement=false`, `flexfuel_activation_verified=false`, `parameter_semantics_verified=false` et `permits_writing=false`. Les exports d'échec précisent qu'aucun rapport d'observation n'a été publié et n'inventent pas de trames ou de mesures.
- La correspondance documentaire/binaire historique `0x20A3` reste explicitement une projection de référence, unité non confirmée ; `0x4D04` reste une observation séparée. Le code `GmlanFlexFuelCandidateRead` conserve `parameterSemanticsVerified=false` et `permitsWriting=false`. Aucun résultat de recherche historique n'a été rétrogradé.
- Contrôle statique seulement : relecture du générateur CSV, de son raccordement UI, du producteur de rapports et des gardes de génération VIN/session/profil. Aucun test, build, compilation, CI, transport ECU, commande ECU ni Firebase.
- Commit : `1c3a2b2e14a774d7222760d22c1e13ae5fc26b1e` (`fix(flexfuel): make VAT export qualification limits explicit`).
- État après commit : branche `chore/unified-ci`, PR #139 toujours ouverte/brouillon/non fusionnée. Suite : vérifier les métadonnées de qualification de l'interface (identité physique/respondant/OSID et statut latest/historical) contre les champs réellement exportés, puis poursuivre les interruptions et pertes de communication sans mélanger les captures.


## 2026-12-26 — provenance explicite des comparaisons exclues dans CSV/JSONL

- Complément au garde de comparaison : les exports partageables exposaient déjà vehicle_profile_context et candidate_correlation_eligible, mais une ligne DID non comparée ne portait pas la raison de l'exclusion.
- Ajout de la colonne comparison_exclusion_reason, propagée automatiquement au CSV et au JSONL : IDENTITY_CONFLICT, LEGACY_PROFILE_UNKNOWN ou NO_COMPARABLE_BASELINE. Les lignes qui ne sont pas candidates restent sans raison d'exclusion.
- Aucun champ brut n'est supprimé et aucune identité physique ECU n'est inférée. Les candidats issus de captures VIN non recontrôlées mais sans conflit gardent leur statut d'hypothèse existant et leur indicateur comparison_vin_rechecked.
- Fichier modifié : mileageaudit/src/main/java/com/camarodiag/gen5/mileageaudit/MileageAuditEngine.kt, présent journal. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Commit code : abf474c45818c2970ae92ea99ab74eee9d177a5a.
- Suite concrète : relire les entêtes et la documentation d'export pour consigner cette extension de schéma, puis reprendre la clôture du périmètre FlexFuel lecture seule.


## 2026-12-26 — documentation du statut de provenance dans les exports kilométriques

- Mise à jour de docs/CAMARO_ODOMETER_CANDIDATE_QUALIFICATION.md pour documenter vehicle_profile_context, le traitement des captures legacy sans profil et la nouvelle colonne comparison_exclusion_reason.
- Le document distingue toujours contexte véhicule sélectionné, VIN recontrôlé et identité physique ECU ; aucune équivalence HW PN/CALID/CVN ou qualification de mémoire indépendante n'est revendiquée.
- Commit documentaire : 003d936da33e1836811f180a603f4a373fc6fe85. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Suite concrète : revenir à la revue finale du périmètre FlexFuel lecture seule et aux éventuels raccordements UI non couverts par les preuves existantes.

## 2026-12-26 — provenance d'identité explicitée dans le CSV VAT

- Le contrôle croisé du rapport `GmlanFlexFuelCandidateRead.Report` et du CSV a confirmé que le rapport porte VIN, OSID, horodatage, route CAN/protocole, résultat de relecture d'identité et trames DID/mémoire/boot-part, mais ne transporte pas Hardware Part Number, CAL ID, CVN, famille E39/E39A ni identifiant de session.
- Le CSV complet ajoute maintenant une ligne `identity_scope` qui qualifie le contexte réellement disponible : source `GMLAN_UDS_READ_ONLY`, VIN/OSID recontrôlés selon `finalIdentityMatched` et statut final, famille ECU non confirmée, HPN/CAL ID/CVN non capturés et session non présente dans le rapport. Il ne complète pas artificiellement ces champs.
- L'export sans rapport ajoute également une ligne distincte `identity_scope` marquée `IDENTITY_CONTEXT_ONLY` : elle indique qu'il ne s'agit que du contexte d'identité antérieur et qu'aucune relecture finale/capture VAT n'est publiée.
- Les lignes de sécurité ajoutées dans le commit précédent restent présentes : observation seule, aucune mesure éthanol, aucune activation FlexFuel vérifiée, sémantique paramètre non vérifiée, écriture interdite. La séparation entre `0x20A3`, `0x4D04`, valeurs BIN candidates et IDs GDS2/VAT est inchangée.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`. Commit : `488d5b99815b6816f03b2f5d66d5a8d97b88ca2a` (`fix(flexfuel): qualify VAT export identity provenance`).
- Contrôle statique seulement ; aucun test/build/CI, aucune communication ou écriture ECU, aucun Firebase. Suite : poursuivre les chemins d'interruption/perte de communication et s'assurer que les rapports partiels ne sont jamais présentés comme une relecture finale confirmée.


## 2026-12-26 — revue complémentaire des exports VAT et de l'audit d'identité E39

- Relecture statique de FlexFuelVatCandidateCsv.kt, FlexFuelIdentityAuditPanel.kt, FlexFuelObdParameterStatusPanel.kt, FlexFuelVatCandidateReadPolicy.kt et des chemins readFlexFuelVatCandidates()/readCalibrationIdentification() dans CalibrationViewModel.kt.
- CSV VAT : les lignes acquisition/rapport/qualification sont séparées des réponses DID, lectures mémoire brutes et projection documentaire 0x20A3. La projection est explicitement REFERENCE_HYPOTHESIS, unité non confirmée, non-mesure et non-autorisation. Le rapport exporte parameter_semantics_verified=false et permits_writing=false. Les états de lecture mémoire distinguent indisponible, non tenté après réponse non résolue, aucune observation, partiel et champs tous tentés.
- Identité E39/E39A : le nom Mode 09 reste un libellé de famille candidate ; l'OSID GMLAN n'est attribué à l'ECM que si VIN physique, répondant 7E8 et répondant observé concordent. Les comparaisons d'identité/CALID/CVN conservent leurs statuts matched/different/incomparable et les limites de provenance ; le numéro de service saisi manuellement reste une consultation locale, non une preuve physique.
- Invalidation : readCalibrationIdentification() retire l'ancien OSID et l'ancien rapport VAT avant une nouvelle lecture Mode 09 ; le jeton VAT capture aussi calibrationIdentityGeneration. Les rapports partiels sont conservés si une acquisition bornée retire volontairement le transport, sans être publiés après changement de génération.
- Conclusion : les distinctions de qualification et les exports examinés sont déjà raccordés ; aucune modification FlexFuel supplémentaire sûre n'a été identifiée sans nouvelle preuve OEM. Le blocage écriture reste limité au fingerprint complet et à la définition de service/procédure/readback/backup/recovery. Les preuves historiques BIN/OSID/offsets/HPT/VAT sont conservées et ne sont pas promues en autorisation d'écriture.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase. Fichiers étudiés uniquement pour ce complément.
- Suite concrète : poursuivre la clôture 2.1.2 sur les raccordements logiciels indépendants de la procédure constructeur, sans ouvrir de chantier 2.1.3.

## 2026-12-26 — statut d'export corrigé pour identité finale non confirmée

- Revue du chemin `GmlanFlexFuelCandidateRead.acquire` : une acquisition peut se terminer sans exception et sans arrêt sur réponse non résolue, tout en retournant `finalIdentityMatched=false` (notamment lorsque le boot-part avant/après diffère). Le ViewModel conserve alors un rapport visible avec `readFailed=false` ; le CSV précédent affichait à tort `latest_attempt_status=COMPLETED`.
- Correction de `FlexFuelVatCandidateCsv` : le statut exporté distingue désormais `COMPLETED_IDENTITY_MATCHED`, `COMPLETED_IDENTITY_UNCONFIRMED`, `STOPPED_UNRESOLVED_RESPONSE`, `IN_PROGRESS`, l'échec classifié et `NOT_CURRENT_ATTEMPT`. Le statut ne déduit plus une identité confirmée du simple retour sans exception.
- Le statut détaillé `finalIdentityStatus` dans la ligne report et le drapeau `vin_osid_rechecked` restent conservés ; la correction complète la provenance sans modifier l'acquisition ni le transport.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`. Commit : `9ed282da812e2f8fdfb467c215ea6d3129a8d137` (`fix(flexfuel): distinguish completed unconfirmed VAT captures`).
- Contrôle statique seulement ; aucun test, build, CI, communication ECU, écriture ou Firebase. Suite : examiner l'état du rapport lors d'une annulation explicite et d'un timeout au niveau transport, puis vérifier que le panneau et les exports gardent le même statut.

## 2026-12-26 — export d'une ancienne capture après échec d'une nouvelle tentative

- Revue du chemin complet de l'annulation/timeout : `readFlexFuelVatCandidates()` conserve volontairement le dernier rapport tant qu'une nouvelle tentative n'a pas publié sa première observation (`flexFuelVatReadFromLatestAttempt=false`). Le panneau l'affiche alors comme historique, tout en affichant séparément l'échec de la tentative courante. Les actions copier/enregistrer/partager exportent bien ce même état.
- Défaut trouvé dans `FlexFuelVatCandidateCsv.encode()` : la priorité de `readFailed` sur `!isLatestAttempt` faisait étiqueter l'ancien rapport avec le code d'échec de la nouvelle tentative, comme si l'échec concernait le rapport lui-même. Cela brouillait la chronologie des preuves.
- Correction : les statuts `LATEST_ATTEMPT_FAILED_PRIOR_REPORT_RETAINED` et `NO_REPORT_FOR_LATEST_ATTEMPT` sont désormais sélectionnés avant le statut d'échec associé à un rapport issu de la tentative courante. Le rapport reste `HISTORICAL`; le détail de l'échec reste attaché à la ligne acquisition. Les captures courantes échouées et les rapports interrompus gardent leurs statuts propres.
- Fichiers étudiés : `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `FlexFuelVatCandidateCsv.kt`, `BluetoothObdManager.kt`. Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`.
- Commit : `bbebf34b00a2dbc9db07d979eae4899831a2e295` (`fix(flexfuel): keep retained VAT reports historical on failed retry`).
- Contrôle statique seulement. Aucun test/build/CI, aucune communication ECU, aucune écriture, aucun Firebase. Les timeouts du manager continuent à retirer le transport et à conserver les preuves partielles; une annulation de contexte ne publie pas dans la nouvelle identité/session.

## 2026-12-26 — timeout VAT séparé d'une réponse ECU non résolue

- Revue du timeout global de 90 s dans `BluetoothObdManager.readSelectedFlexFuelVatCandidates()`. Le chemin précédent convertissait tout timeout avec une progression disponible en `FlexFuelCandidateReadIncompleteException` et forçait `stoppedOnUnresolvedResponse=true`. Cela classait à tort un dépassement de budget comme une réponse PDU non résolue, alors que le rapport d'acquisition n'établissait pas cette cause.
- Correction : le timeout global retire toujours le transport courant et distingue l'annulation parent via `currentCoroutineContext().ensureActive()`, mais propage maintenant `TimeoutCancellationException`. Le ViewModel le qualifie comme `INTERRUPTED`, sans inventer un PDU non résolu. Seul `observed.stoppedOnUnresolvedResponse` produit `FlexFuelCandidateReadIncompleteException`/`UNRESOLVED_RESPONSE`.
- Le chemin de progression a été raccordé explicitement : `readSelectedFlexFuelVatCandidates` expose désormais `onProgress` et transmet chaque snapshot de `GmlanFlexFuelCandidateRead.acquire` après liaison à la route physique `0x7E0 → 0x7E8`, protocole 33. Le ViewModel peut ainsi conserver le dernier rapport partiel lors d'un timeout ou d'une annulation, sans que le manager transforme la cause de l'interruption.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`. Commits : `aed0b6d60a19db59bc801bf67b90bd62d2639e1e` (séparation du timeout) et `b712b41dac831156197916fffc87edc03e6f9ad3` (raccordement du callback de progression).
- Cette correction complète `bbebf34b00a2dbc9db07d979eae4899831a2e295` : un rapport antérieur reste historique si la nouvelle tentative échoue avant toute nouvelle observation; si une observation partielle existe, elle reste associée à la tentative courante et l'échec est classé `INTERRUPTED`.
- Contrôle statique seulement : aucune compilation/test/CI. Aucun échange ECU, aucune écriture, aucun Firebase. Suite : audit statique du cycle d'annulation côté ViewModel (arrêt utilisateur vs invalidation de contexte) et du rendu/export des snapshots partiels.


## 2026-12-26 — annulation utilisateur de l'acquisition VAT raccordée

- L'audit du chemin d'annulation a montré que le ViewModel savait traiter une `CancellationException` en conservant le dernier snapshot de progression et en classant la tentative comme `INTERRUPTED`, mais aucune action utilisateur n'était exposée dans le panneau FlexFuel VAT. Les seules annulations provenaient de l'invalidation du contexte/identité.
- Ajout de `cancelFlexFuelVatCandidates()` dans `CalibrationViewModel`. La méthode ne cible que le job lorsque `isFlexFuelVatReading` est vrai ; elle ne peut donc pas interrompre la lecture GMLAN d'identité qui partage le même emplacement de job.
- Raccordement d'un bouton « Stop VAT acquisition » / « Arrêter l'acquisition VAT » dans `FlexFuelIdentityAuditPanel`, affiché uniquement pendant une acquisition VAT active. Le callback est transmis depuis les deux points d'entrée UI : panneau FlexFuel direct et écran Calibration Workspace.
- Le bouton annule le job courant sans publier de résultat de succès. Le gestionnaire retire volontairement le transport concerné pour empêcher une réponse PDU tardive de contaminer une commande ultérieure ; le ViewModel synchronise ensuite l'état adaptateur et conserve le dernier snapshot déjà publié comme historique. Une invalidation d'identité/session continue, elle, à effacer les observations de l'ancien contexte.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`, ressources EN/FR `flexfuel_identity_audit_strings.xml`.
- Commits : `d330bd83a4af5945dbc6809efd742c2ae31577e2`, `673db907d5591e78ab92592fad71a8d30039708c`, `52a5b8f6c1809540c31377dd0e0e1a9064de758a`, `edb70a1f464f3fa795e4a321a9b48e9e4070806b`, plus les commits de ressources consignés dans l'historique Git.
- Contrôle statique uniquement : signatures/callbacks des deux points d'entrée relus, la commande d'annulation est conditionnée à `isFlexFuelVatReading`, et le chemin existant de catch/finally garde le statut `INTERRUPTED` et les snapshots partiels. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : vérifier la synchronisation du statut de l'annulation entre panneau, CSV et acquisition interrompue ; puis poursuivre les pertes de transport et la fermeture de session sans mélanger les contextes.


## 2026-12-26 — cohérence statique du statut après annulation VAT

- Relecture croisée après raccordement du bouton d'arrêt : le panneau montre le détail d'interruption et conserve le rapport partiel publié par `onProgress`. Le CSV utilise le même état : rapport de la tentative courante avec `latest_attempt_status=INTERRUPTED`, ou ancien rapport marqué `HISTORICAL` avec échec de la tentative courante séparé ; sans aucun rapport, `encodeAttemptWithoutReport` exporte uniquement le contexte d'échec.
- Les chemins existants distinguent toujours l'annulation utilisateur (job courant encore propriétaire, statut `INTERRUPTED`) de l'invalidation de contexte (génération changée, aucune publication dans le nouveau contexte et observations invalidées). Le bouton n'est rendu que lorsque `isFlexFuelVatReading` est vrai.
- Cette vérification est statique : aucune exécution, test, build ou communication ECU. Le raccordement du bouton et la cohérence UI/CSV sont implémentés ; le cycle de perte de transport et l'état de connexion après fermeture volontaire du canal restent à examiner.
- Prochaine tâche concrète : tracer la fermeture du canal sur annulation/timeout jusqu'à l'état de connexion exposé à l'interface, en séparant une fermeture volontaire de la détection d'une panne réelle ; ne pas effacer le rapport partiel.


## 2026-12-26 — état adaptateur synchronisé après arrêt volontaire VAT

- L'inspection du teardown a révélé un défaut de raccordement : le gestionnaire retirait correctement le transport après annulation pour éviter qu'une réponse PDU tardive ne soit consommée par une commande ultérieure, mais l'état `ConnectionViewModel._adapter` pouvait rester affiché comme connecté. Le panneau conservait le rapport partiel, mais l'état de connexion exposé à l'application n'était pas synchronisé.
- Correction : `ConnectionViewModel.markAdapterDisconnectedAfterFlexFuelVatTransportRetirement()` applique le chemin existant de déconnexion logique (`AdapterCapabilities()`, topologie recalculée et nettoyage des autres preuves attachées à l'ancienne session), puis restaure uniquement le rapport VAT capturé et son statut d'interruption. Ce rapport reste une observation historique, sans restaurer l'identité physique ni le transport.
- `MainViewModel` expose un relais interne dédié ; le ViewModel FlexFuel l'appelle uniquement lorsque l'annulation est volontaire et que son jeton de contexte est encore courant. Les invalidations de contexte restent sur leur chemin existant et ne republient rien.
- Fichiers modifiés : `ConnectionViewModel.kt`, `MainViewModel.kt`, `CalibrationViewModel.kt`. Commits : `ed2933cfd48ed8b7217209c39bf1235b6520bd76`, `d5742b86ba3453d2f43a3663ff1c1bc6a84564b0`, `6a053d710a572c150de1da20ffa88fd175382b86`.
- Contrôle statique seulement : l'arrêt explicite retire le transport, met l'adaptateur UI à l'état déconnecté et conserve le dernier rapport VAT comme historique ; les changements d'identité continuent à invalider les rapports. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : auditer les autres chemins de perte de transport pendant l'acquisition VAT (perte spontanée, restauration ELM impossible, déconnexion J2534) pour vérifier qu'ils synchronisent également l'état adaptateur sans effacer les snapshots partiels.


## 2026-12-26 — conservation des snapshots VAT sur les pertes de transport

- Extension de la correction au-delà de l'arrêt utilisateur : les chemins UNRESOLVED_RESPONSE et timeout global 90 s synchronisent désormais l'état adaptateur après retrait du canal. Les exceptions qui retirent le canal sans être classées par la politique générale disposent également d'un garde de synchronisation.
- Le chemin commun markAdapterDisconnectedAfterFlexFuelVatTransportRetirement() capture le rapport VAT et son indicateur latest/historical, applique la déconnexion logique existante (adaptateur/topologie et nettoyage des preuves de l'ancienne session), puis restaure uniquement le rapport et le statut INTERRUPTED/échec. L'identité physique et la disponibilité du transport ne sont jamais restaurées.
- Le chemin global reportConnectionLoss() conserve aussi le rapport si une acquisition VAT était active au moment de la perte ; après la fermeture coordonnée et le nettoyage de l'ancienne session, il republie ce rapport comme preuve historique/interrompue. Cela évite que l'invalidation normale de toutes les preuves de session efface les observations brutes déjà reçues.
- Fichiers modifiés : ConnectionViewModel.kt, MainViewModel.kt, CalibrationViewModel.kt. Commits : 5e973caa7106f31177bd1ba07484bb1e970c4b69, 850eec142adf7ddac462d575f6a213631aa54e06, df4b9c213015568cac4e94eaf9f964771eb7630f, df0b07be51642b7b49afa57ebbeadc45ae356279, 32fbf1f62fe703eecdba6f9d8c46583969f96fa7.
- Contrôle statique seulement : arrêt utilisateur, réponse non résolue, timeout, exception de transport non classée et perte de connexion classifiée ont maintenant chacun un chemin explicite de synchronisation/retention. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : relire les chemins de restauration ELM/STN et de fermeture J2534 afin de confirmer qu'aucun callback tardif ne peut republier un rapport après changement de génération, et que les états de pont restent cohérents après la déconnexion.


## 2026-12-26 — retrait du canal J2534 lors d'une annulation VAT

- Audit statique des sessions de lecture UDS : le chemin ELM/STN restaure sa configuration dans `finally` uniquement si l'époque de transport est toujours courante. Pour l'acquisition VAT, timeout, annulation et réponse non résolue retirent déjà cette époque avant la sortie ; la restauration ELM n'est donc pas tentée sur un canal volontairement fermé. Une restauration impossible passe par `failUnrestorableSession`, qui retire le transport et remonte une erreur typée.
- Lacune trouvée côté J2534 : `withJ2534BridgeUdsSessionAtEpoch` conservait le pont après une `CancellationException` levée pendant le bloc de lecture. Contrairement au chemin ELM, aucune restauration de profil n'est nécessaire sur J2534, mais le flux TLS JSON-lines peut encore avoir une réponse en attente. Libérer le verrou sans retirer le pont risquait de laisser cette réponse en concurrence avec la commande suivante.
- Correction : lorsque l'annulation survient après admission dans la session J2534 réservée, le gestionnaire appelle `disconnectIfCurrent(epoch)` avant de relancer l'annulation. Le verrou de commande est encore détenu pendant ce retrait ; le contrôle d'époque empêche de fermer un pont de reconnexion plus récent. Une annulation pendant l'attente du verrou n'entre pas dans ce bloc et ne retire donc pas un canal qui n'a pas été utilisé par cette session.
- Le chemin existant de `CalibrationViewModel` classe ensuite l'acquisition comme `INTERRUPTED`, conserve le dernier snapshot VAT déjà publié et synchronise l'interface en état déconnecté. Aucune identité physique n'est restaurée et aucune observation tardive ne peut être publiée dans une nouvelle génération.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`. Commit : `0c50e6352bdd3b254bb13278d77c759593828d0c` (`fix(flexfuel): retire J2534 session on VAT cancellation`).
- Contrôle statique seulement : chemins ELM/STN, session J2534, fermeture du pont, génération de transport et catch d'annulation du ViewModel relus sur la branche. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Reste à examiner : cohérence de l'état de pont lors d'une annulation qui intervient pendant la phase de connexion TLS, et conservation des snapshots en cas de perte spontanée pendant une session J2534.


## 2026-12-26 — clôture de la revue des interruptions J2534/ELM et de la connexion

- Vérification complémentaire de la connexion J2534 : le gestionnaire ferme l'objet pont local dans ses chemins d'annulation et d'échec de handshake ; la classe de transport vérifie l'activité et l'époque de fermeture après le handshake TLS et avant l'envoi du jeton/commande `open`, puis avant publication des capacités. Le ViewModel remet `isJ2534BridgeConnecting` à faux si l'annulation appartient encore à sa génération ; un changement de génération plus récent garde la propriété de l'état.
- Perte spontanée pendant une acquisition VAT : l'acquisition retire l'époque de transport dans son catch d'erreur ; les erreurs I/O et les déconnexions explicites passent par `reportConnectionLoss`, qui capture le snapshot VAT avant invalidation et le restaure comme historique après fermeture coordonnée. Les erreurs non classées disposent du fallback dans `CalibrationViewModel` lorsque ni canal OBD ni pont J2534 ne sont encore disponibles.
- Publication tardive : chaque progression VAT est publiée seulement si les générations compte, connexion, véhicule, simulation, identité physique et acquisition restent courantes. La fermeture du transport invalide son époque ; une reconnexion ne peut pas recevoir l'ancien résultat. Le helper UI conserve uniquement le rapport VAT, jamais l'identité ni les capacités de l'ancien adaptateur.
- Conclusion de périmètre : restauration ELM/STN, retrait J2534 à l'annulation, fermeture TLS en cours de connexion, synchronisation UI et conservation des snapshots en cas de perte spontanée sont couverts par les chemins existants et la correction J2534 ci-dessus. Aucun autre défaut logiciel indépendant n'a été établi dans cette passe statique ; les validations physiques et OEM restent distinctes.
- Fichiers étudiés : `BluetoothObdManager.kt`, `J2534BridgeTransport.kt`, `ConnectionViewModel.kt`, `CalibrationViewModel.kt`, `MainViewModel.kt`, `ObdTransportFailurePolicy.kt`. Aucun fichier de code supplémentaire modifié dans cette revue.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase. Prochaine tâche : reprendre le registre 2.1.2 des critères FlexFuel et identifier le prochain raccordement logiciel inachevé, sans rouvrir l'analyse déjà clôturée des interruptions VAT.


## 2026-12-26 — état UI après capture VAT terminée avec changement de boot-part

- L'audit du chemin de succès a révélé un cas distinct des interruptions : `readSelectedFlexFuelVatCandidates` retire volontairement le transport lorsque `report.bootPartChanged` est vrai, puis retourne normalement le rapport. Le ViewModel publiait bien le résultat, mais ne synchronisait pas l'adaptateur ; l'interface pouvait donc afficher un pont encore connecté alors que son époque avait été invalidée.
- Correction : ajout d'un chemin de déconnexion logique dédié aux captures VAT terminées avec identité finale non confirmée. Il conserve le rapport, le statut de tentative courante et les champs d'échec tels quels, au lieu de les convertir à tort en `INTERRUPTED`. Le résultat conserve donc sa qualification réelle `COMPLETED_IDENTITY_UNCONFIRMED` dans le CSV ; l'adaptateur et les autres preuves de session sont invalidés.
- Raccordement : `CalibrationViewModel` appelle ce chemin uniquement après publication d'un rapport courant dont `bootPartChanged` est vrai ; `MainViewModel` relaie vers `ConnectionViewModel`. La génération GMLAN est ensuite invalidée par la déconnexion normale, et le snapshot VAT est restauré sans restaurer l'identité ni le canal.
- Fichiers modifiés : `ConnectionViewModel.kt`, `MainViewModel.kt`, `CalibrationViewModel.kt`. Commits : `b90255a6fc4c914fe8e779274ec083c9f87838ed`, `37bcbbfa948b387c96da6afba91a87dd8f3ad09c`, `16fd1303a0cf6abebbb543c646c1fbd7309b6d54`.
- Contrôle statique seulement : branche de succès, garde de génération, invalidation de session et restauration du rapport examinées. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- La revue des interruptions et de la fermeture des transports VAT est maintenant complétée pour les chemins examinés : annulation utilisateur, timeout, réponse non résolue, erreur/perte de communication, restauration ELM impossible, annulation J2534, annulation du handshake J2534 et retrait après boot-part modifié.



## 2026-12-26 — invalidation de l'époque manager après perte spontanée J2534

- Audit complémentaire du contrat `withJ2534BridgeUdsSessionAtEpoch` après clôture du cycle VAT : `J2534BridgeTransport.request()` ferme son socket sur erreur I/O/TLS, trame JSON invalide ou révocation de session, mais le gestionnaire ne traitait explicitement que l'annulation et le rapport VAT incomplet. Une erreur de transport pouvait donc laisser l'époque du gestionnaire nominalement courante alors que le pont interne était déjà fermé.
- Correction : le catch générique de la session UDS vérifie désormais `isJ2534BridgeConnected()`. Si le transport n'est plus connecté, il appelle `disconnectIfCurrent(epoch)` avant de propager l'erreur. Le retrait est limité à l'époque capturée ; une reconnexion plus récente n'est jamais fermée. Une réponse ECU négative ou une erreur de protocole avec pont toujours connecté conserve le canal.
- Cette garde complète la gestion existante des annulations : elle ne remplace pas le classement métier de l'erreur et ne transforme pas une erreur ECU en perte de connexion. Les callers conservent leur responsabilité de présenter l'erreur et de synchroniser leur état UI.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`. Commit : `20345b8ceed52e597cd1b4b63b50eca5aea20e93` (`fix(j2534): retire manager epoch after bridge loss`).
- Contrôle statique : bloc de session relu après écriture ; vérification que le catch d'annulation reste prioritaire, que l'erreur générique ne retire le canal que si le pont est effectivement tombé, et que `disconnectIfCurrent` protège l'époque. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite : reprendre le registre des critères FlexFuel 2.1.2 pour identifier le prochain raccordement logiciel non terminé ; ne pas relancer l'audit VAT/ELM/J2534 déjà couvert.


## 2026-12-26 — état adaptateur après invalidation de licence pendant VAT

- Le chemin `setLicenseLevel()` invalide bien les observations FlexFuel et annule `gmlanIdentityJob` à la perte du droit Premium. La revue des transports a établi qu'une annulation après admission dans une session ELM/STN/J2534 retire l'époque physique pour éviter qu'une réponse tardive ne contamine la commande suivante. Le chemin de licence effaçait les observations, mais ne synchronisait pas l'état adaptateur après ce retrait.
- Correction dans `MainViewModel` : capturer le job VAT actif et la génération de connexion avant invalidation ; attendre la fin du job annulé ; si le même snapshot de licence et la même génération de connexion sont toujours courants et qu'aucun canal OBD/J2534 n'est encore disponible, appeler la déconnexion logique existante sans refermer le transport.
- Une annulation avant admission qui laisse le canal disponible ne provoque aucune déconnexion. Une reconnexion ou un changement de compte pendant l'attente rend la garde fausse. Les rapports VAT restent effacés lors de la perte de licence : aucun snapshot d'un contexte devenu invalide n'est restauré.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`. Journal mis à jour. Contrôle statique des générations, de l'attente du job et des deux indicateurs de disponibilité ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Commit : `64399340437d9e28a55fd34b2561b76dad47e799`. Suite : poursuivre le registre des critères FlexFuel 2.1.2 et vérifier les transitions de compte/connexion déjà documentées, sans rouvrir l'audit VAT/ELM/J2534 clôturé.


## 2026-12-26 — reprise du registre FlexFuel 2.1.2 après clôture des interruptions VAT

- Relecture du présent journal jusqu'à la dernière entrée, de l'issue #52 et du contrat produit `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md`. Les preuves historiques BIN/OSID/HPT/VAT et leurs limites restent inchangées ; aucune recherche de découverte n'a été relancée.
- Le cycle d'interruption VAT ELM/STN/J2534 est désormais documenté comme couvert côté logiciel : annulation utilisateur, timeout distinct d'une réponse non résolue, fermeture de session, synchronisation de l'adaptateur, conservation des snapshots partiels et rejet des publications après changement de génération. Cette conclusion reste une revue statique, pas une recette de transport physique.
- Contrôle du parcours lecture seule LFX : l'historique borné, la référence épinglée, la comparaison exacte des deux endpoints et l'export CSV V6 sont déjà implémentés. Les actions de pin/clear/export sont raccordées au ViewModel ; la capture d'export est atomique et reste liée au VIN/session/source. Les deux points d'entrée (onglet FlexFuel et espace Calibration) exposent l'historique et l'export de comparaison.
- Contrôle du gestionnaire d'archives FlexFuel : import binaire/PHZ, intégrité, sélection de fichier de travail, comparaison deux fichiers/cohortes et export de reçus sont raccordés. Le libellé et l'état `workingSelection` désignent une sélection de travail locale ; ils ne signifient jamais que cette calibration est active dans l'ECU.
- Contrôle de l'assistance documentaire : `FlexFuelKnowledgePanel` est déjà monté dans l'onglet FlexFuel et délègue au `KnowledgePanel` partagé (recherche, chat technique local et outils d'assets). Les informations PID transmises au panneau sont limitées à la disponibilité observée ; l'identité/OSID est fournie seulement via les observations physiques qualifiées. Ce raccordement documentaire ne doit pas être confondu avec la livraison complète du moteur d'optimisation portable et multiplateforme de l'issue #126, qui reste un périmètre avancé distinct et ne doit pas retarder la clôture du noyau FlexFuel.
- Limite externe inchangée : l'activation/écriture ciblée E39/E39A demeure bloquée par l'absence de définition OEM/OS exacte, méthode de programmation, sauvegarde/restauration, relecture indépendante et récupération qualifiées. Aucun DID, offset BIN ou identifiant HPT n'est promu en service d'écriture.
- Fichiers relus : `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `FlexFuelArchivePanel.kt`, `FlexFuelArchiveStore.kt`, `FlexFuelComparisonReceipt.kt`, `FlexFuelKnowledgePanel.kt`, `KnowledgePanel.kt`, `Lfx2012FuelHistoryWindow.kt`, `Lfx2012FuelHistoryCsv.kt`, `CamaroDiagApp.kt` et les documents produit précités. Aucun fichier applicatif modifié dans cette revue.
- Branche vérifiée avant cette entrée : `chore/unified-ci`, HEAD `f25296ebcf248c67b5ef7bfd7540326d5d247466`; seules branches présentes : `main` et `chore/unified-ci`. PR #139 ouverte, brouillon, non fusionnée. Aucun thread inline de revue ouvert ; des commentaires de conversation historiques sont présents.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, opération Firebase ou fusion exécuté.
- Suite concrète : poursuivre l'audit des raccordements restants du périmètre 2.1.2 en commençant par les transitions de sélection/rafraîchissement/suppression de l'archive FlexFuel et la cohérence du résultat affiché/exporté ; ne pas rouvrir le parcours VAT déjà audité ni démarrer les extensions IA avancées non bloquantes.


## 2026-12-26 — invalidation VAT lors d'un changement de profil de simulation

- Le changement de profil local (`REAL`, `LICENSED`, `STANDARD`) modifie le contexte capturé par `readFlexFuelVatCandidates()`. Le garde de génération empêchait déjà la publication sous le nouveau profil, mais le chemin `setLicenseLevel()` n'annulait pas immédiatement une acquisition VAT active ; une annulation tardive pouvait retirer le transport sans synchroniser l'état adaptateur.
- Correction : lorsque le profil change et qu'une acquisition VAT est active, capturer son job et la génération de connexion, invalider explicitement le contexte GMLAN/VAT, puis attendre la fin du job. L'adaptateur n'est marqué déconnecté que si le profil courant est toujours celui attendu, si aucune connexion plus récente n'a pris la main et si ni le canal OBD ni le pont J2534 ne sont encore disponibles.
- Les changements de profil sans acquisition VAT ne modifient pas le transport. Un job annulé avant admission qui laisse le canal disponible ne provoque pas de déconnexion. Les observations de l'ancien profil sont effacées et ne sont jamais restaurées.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`. Contrôle statique seulement ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Commit : `7808cfb85d4473a6b1ec61758cdbb93ecb1b7825`. Suite : poursuivre le registre des critères FlexFuel 2.1.2 ; transitions licence/profil désormais raccordées à la fin de la réservation VAT et à l'état adaptateur réel.


## 2026-12-26 — garde de contexte avant suppression d'une archive FlexFuel

- Reprise du registre de clôture après l'audit VAT/ELM/J2534 déjà documenté. La revue ciblée du parcours d'archive a confirmé que l'import, le rafraîchissement, la sélection de travail, la vérification d'intégrité, la suppression, la comparaison et les exports sont raccordés à l'interface et au ViewModel ; les reçus de comparaison recalculent les endpoints avant publication et refusent un résultat différent de celui affiché.
- Défaut de concurrence identifié dans `FlexFuelArchiveStore.delete` : lorsque l'entrée supprimée était la sélection de travail persistée, la méthode effaçait d'abord ce marqueur via `select(scope, null, guard)` puis supprimait le binaire sans nouvelle garde. Une annulation ou invalidation du contexte survenant pendant le nettoyage du marqueur pouvait donc laisser la suppression du fichier se poursuivre malgré l'invalidation du job.
- Correction : nouvelle vérification `guard()` après l'effacement éventuel de la sélection et immédiatement avant la suppression du binaire. Si le contexte est devenu obsolète à ce point, le fichier est conservé et simplement désélectionné. Après suppression effective du binaire, le nettoyage du sidecar de provenance est volontairement mené à terme pour éviter un marqueur orphelin.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelArchiveStore.kt`.
- Commit : `3f476c700e9cedc46f193034525bd272b2af6a05`.
- Contrôle statique : bloc `delete` relu avant/après ; la garde est placée après la mutation de sélection et avant l'opération irréversible sur le binaire. Aucun test, build, compilation, CI, communication ECU, écriture ECU, opération Firebase ou fusion exécuté.
- Les résultats historiques BIN/OSID/HPT/VAT et les sept rapprochements HP Tuners/offsets restent inchangés ; aucune nouvelle interprétation de paramètre ou de service OEM n'est introduite.
- Suite concrète : poursuivre l'inspection des transitions de sélection/rafraîchissement/suppression et de la cohérence des reçus d'archive, sans rouvrir l'audit d'interruption VAT déjà couvert.



## 2026-12-26 — revue du registre FlexFuel 2.1.2 après clôture des interruptions VAT

- État Git vérifié avant cette revue : branche `chore/unified-ci`, HEAD `ba07863718e71ac1e334e0a14bc31be3dcd6410f`, PR #139 ouverte en brouillon vers `main`, non fusionnée. Deux branches seulement (`main`, `chore/unified-ci`). Aucun review ni thread en attente ; les 11 commentaires de PR sont historiques. Issue #52 reste ouverte.
- Relecture de l'issue #52 et de son historique : le périmètre prioritaire reste Camaro Gen 5 LFX 2012–2015, avec séparation stricte entre lecture physique, identification, archive de calibrations et activation ECU. Les critères physiques/OEM non qualifiés ne sont pas assimilés à des tâches logicielles terminées.
- Audit statique du relevé carburant LFX : acquisition physique groupée, historique limité à 512 échantillons, liaison VIN/session/source/répondant, chronologie stricte, mesures absentes distinctes de 0 %, référence épinglée conservée hors de la fenêtre glissante, comparaison avant/après, export V6 des observations brutes et des éléments dérivés. Les actions pin/remplacement/effacement/export sont raccordées au ViewModel et revérifient identité, compte, connexion, simulation, licence et snapshot immuable. Aucun défaut de raccordement indépendant établi dans ces chemins lors de cette revue.
- Audit statique de l'archive locale : import BIN et extraction PHZ main E39/E39A, hash SHA-256, audit d'intégrité, dédoublonnage par contenu, rôles déclaratifs, sélection de travail locale, comparaisons binaires et cohortes, exports de rapports, suppression et analyses documentaires sont reliés à `FlexFuelArchiveStore`, `CalibrationViewModel` et `FlexFuelArchivePanel`. La sélection locale reste explicitement distincte de la calibration réellement active dans l'ECU.
- Audit du catalogue capteur : le kit DSX LFX est référencé pour 2012–2015. GM 13577429 / Continental SE1004S reste un rapprochement candidat provenant d'applications différentes ; la ressource FR précise qu'il ne s'agit pas d'une compatibilité confirmée LFX. Aucun numéro de capteur par année ne doit être affiché comme compatible sans source fournisseur/constructeur propre à cette application.
- Lacune d'identification examinée : `FlexFuelObdParameterStatusPanel` ne reçoit pas de `ProfiledUdsIdentityCapture`. Le moteur `ProfiledUdsReadSession` sait produire cette capture, mais son admission exige un `DocumentedUdsReadProfile` exact, VIN-spécifique et corroboré (famille, HW, OS, CAL ID, CVN, répondant et source). Les seules constructions de profils trouvées dans le dépôt sont des fixtures de tests (BCM) ; aucun profil ECM E39/E39A LFX de production n'est défini. Il serait incorrect d'ajouter un DID, un profil ou une lecture générique pour remplir ces champs. Le panneau laisse donc correctement ces valeurs absentes et l'écriture bloquée. **Blocage : définition de profil ECM OEM documentée, pas un simple raccordement UI.**
- Les acquis binaires/documentaires historiques demeurent inchangés : OSID 12648907, références HP Tuners/offsets distinctes, observations VAT 20A3/4D04, tables GDS2 17160/17157/17423 et les 24 lectures PowerPC restent des preuves de leurs niveaux respectifs ; aucun de ces éléments ne devient un DID d'écriture ou un profil E39.
- Fichiers étudiés : `Lfx2012FuelSessionHistory.kt`, `Lfx2012FuelHistoryWindow.kt`, `Lfx2012FuelHistoryCsv.kt`, `Lfx2012FuelHistoryExportPolicy.kt`, `CalibrationViewModel.kt`, `CalibrationWorkspaceScreen.kt`, `FlexFuelArchivePanel.kt`, `FlexFuelArchiveStore.kt`, `FlexFuelSensorCatalog.kt`, `FlexFuelSensorRecommendationPanel.kt`, `FlexFuelObdParameterStatusPanel.kt`, `ReadOnlyUdsDiagnostics.kt`, `ProfiledUdsModuleInventory.kt`, `GmlanFlexFuelCandidateRead.kt`, `FlexFuelObdParameterPlan.kt`.
- Aucun code applicatif modifié dans cette revue. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase ou fusion. La revue est statique.
- Prochaine tâche concrète : audit de bout en bout de l'export VAT (capture, statut de tentative, CSV, dialogue de sauvegarde et invalidation de contexte), puis revue des raccordements restants de la carte de statut FlexFuel sans créer de profil OEM absent. Continuer exclusivement le périmètre 2.1.2.


## 2026-12-26 — cohérence de l'archive FlexFuel et libellés de provenance moteur

- Reprise de la tâche d'archive prévue au dernier point de continuité. Relecture statique de `FlexFuelArchivePanel.kt`, `FlexFuelArchiveStore.kt`, des chemins `runFlexFuelArchive` / import / sélection / suppression dans `CalibrationViewModel.kt`, et des reçus de comparaison/récupération.
- Les transitions de contexte restent protégées par le jeton compte/véhicule/génération ; les opérations de stockage sont sérialisées par le store, les lectures et exports revérifient le SHA-256, la sélection persistée est revérifiée avant restitution et les reçus de comparaison/récupération ne déclarent ni activation ni autorisation de programmation. Aucun nouveau défaut de concurrence indépendant n'a été établi dans les chemins examinés.
- Défaut UI confirmé : les trois messages de provenance du VIN interne candidat (motorisation détectée, conflit avec le véhicule sélectionné, limite de l'indice de personnalisation) étaient codés en dur en FR/EN dans le panneau d'archive au lieu d'utiliser les ressources Android.
- Correction raccordée : ajout des trois ressources formatées dans `values/flexfuel_lfx2012_strings.xml` et `values-fr/flexfuel_lfx2012_strings.xml`, puis remplacement des chaînes conditionnelles par `stringResource` dans `FlexFuelArchivePanel.kt`. Les valeurs moteur et le nombre d'occurrences restent des données observées injectées comme paramètres ; aucune conclusion de compatibilité n'est ajoutée.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelArchivePanel.kt`, `app/src/main/res/values/flexfuel_lfx2012_strings.xml`, `app/src/main/res/values-fr/flexfuel_lfx2012_strings.xml`.
- Commits : `10b92a7a0a5f4b8d412ca2132bf4cf62c515bf68`, `aef0cd27e12c439f05bf03d58203324379e043a2`, `1441b691ec1eb1dbfc51ec3fb4056e72a55a04f8`.
- Limite : d'autres libellés bilingues restent encore écrits directement dans les sous-panneaux d'analyse de l'archive ; ce lot ne prétend pas avoir achevé toute leur externalisation.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release. Les preuves historiques BIN/OSID/HPT/VAT et les rapprochements d'offsets restent préservés sans modification.
- Suite concrète : continuer la clôture du noyau FlexFuel 2.1.2 en auditant la comparaison des relevés épinglés et la traçabilité de leurs exports ; ne pas rouvrir les chemins VAT/ELM/J2534 déjà clôturés.


## 2026-12-26 — synchronisation adaptateur après changement de véhicule pendant VAT

- La revue du nettoyage déclenché par VehicleViewModel.updateVehicle() / updateVin() a révélé un défaut distinct des chemins d'annulation déjà traités : clearVehicleEvidence() attendait les lecteurs annulés, mais son teardown ne synchronisait l'adaptateur que lorsqu'un pont J2534 était encore connecté. Si une lecture VAT ELM/STN avait déjà retiré son canal, ou si le pont J2534 était fermé par le changement de véhicule, _adapter pouvait rester affiché avec les anciennes capacités.
- ConnectionViewModel.markAdapterDisconnected() accepte maintenant le choix preserveCanConsole en plus de disconnectTransport. Les appels existants conservent leurs valeurs par défaut ; le teardown véhicule peut donc réutiliser le chemin central de déconnexion sans relancer une fermeture du transport ni modifier la politique de conservation de la console.
- Dans MainViewModel.clearVehicleEvidence(), après la fin des acquisitions réservées et après le contrôle de génération déjà présent, le teardown :
  - ferme le pont J2534 s'il est encore connecté ;
  - détecte également le cas où aucun canal OBD ELM/STN ni pont J2534 ne subsiste, notamment après l'annulation VAT ;
  - synchronise alors l'adaptateur et la topologie via markAdapterDisconnected(disconnectTransport = false, preserveCanConsole = preserveCanConsole).
- Si un canal OBD reste disponible et qu'aucun pont J2534 n'a été retiré, l'adaptateur n'est pas déconnecté artificiellement. Les gardes vehicleEvidenceCleanupGeneration et connectionAttemptGeneration restent en place : un nettoyage ancien ne peut pas fermer une reconnexion plus récente. Les observations de l'ancien véhicule restent invalidées par clearVehicleEvidence() ; aucun rapport VAT n'est restauré dans le nouveau contexte.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt, app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt.
- Commits : 626bd5188892106649aa432b208cf7d7a957807d et 1a10289c18083c1df8b6b0103bca3621aa161a39.
- Contrôle statique uniquement : signatures et appels existants de markAdapterDisconnected, teardown immédiat/différé de clearVehicleEvidence(), fermeture J2534, disponibilité OBD et gardes de génération relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : poursuivre l'audit des transitions de contexte FlexFuel, en priorité la cohérence des relevés d'historique et des comparaisons épinglées après changement de VIN, de profil de véhicule et de compte ; conserver l'isolation des preuves et ne pas réouvrir le cycle VAT/ELM/J2534 déjà traité.


## 2026-12-26 — protections finales sur suppression d'archive et reçu inter-OS

- Complément à la revue de cohérence de l'archive : dans `FlexFuelArchiveStore.delete`, lorsque le fichier supprimé était la sélection de travail, le marqueur de sélection était effacé avant le binaire sans garde supplémentaire. Une annulation/invalidation pendant ce nettoyage pouvait donc laisser la suppression du binaire continuer. Une garde de contexte est maintenant répétée après le nettoyage du marqueur et avant la suppression irréversible ; si le contexte a changé, le binaire reste présent et simplement désélectionné. Après suppression effective, le sidecar de provenance est nettoyé pour éviter un résidu.
- Commit : `3f476c700e9cedc46f193034525bd272b2af6a05` — `FlexFuelArchiveStore.kt`.
- Défaut supplémentaire dans l'export du reçu binaire : le recalcul comparait les deltas, le layout expérimental et les rapports segmentaires, mais omettait `crossOsFlexFuel`, alors que ce rapport est inclus dans le JSON exporté. La garde vérifie désormais également l'égalité du rapport inter-OS entre la comparaison affichée et le recalcul des octets archivés.
- Commit : `139fce762113240e55f5169c62da36afe60ec279` — `CalibrationViewModel.kt`.
- Contrôle statique seulement : suppression, sélection persistée, recalcul de comparaison et sérialisation du reçu relus ensemble. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release.
- Les éléments historiques BIN/OSID/HPT/VAT, les sept identifiants HP Tuners et leurs offsets candidats, les tables GDS2/VAT et les 24 lectures PowerPC restent préservés à leur niveau de preuve existant ; aucun paramètre n'est promu en DID/service d'écriture.


## 2026-12-26 — comparaison épinglée visible après une tentative de lecture échouée

- Revue du rendu LFX 2012 après acquisition échouée/annulée sans perte de la session : `CalibrationViewModel` conservait bien le dernier historique et `Lfx2012FuelHistoryWindow` conservait la paire épinglée ; l'export comparatif restait autorisé sous les mêmes gardes d'identité et de session. En revanche, `CalibrationWorkspaceScreen` masquait entièrement `EndpointComparison` dès que `freshSample` était nul ou que son horodatage ne correspondait plus à l'extrémité après.
- Correction UI : la paire déjà acquise est désormais affichée même lorsqu'elle est historique. Une comparaison non épinglée non courante reçoit explicitement l'avertissement « relevé non courant » ; la comparaison épinglée conserve son avertissement dédié. L'analyse documentaire de comparaison reste réservée à une extrémité fraîche, pour éviter de présenter l'ancien relevé comme contexte courant.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`. Commit : `62e5a5983d6d7b1949a90214ad4ecad7e84f0196`.
- Les règles de capture, d'identité VIN/session/répondant, de pinning, d'effacement, de calcul des deltas et d'export CSV ne sont pas modifiées. Les données historiques restent en mémoire et limitées à la session physique ; aucun archivage persistant inter-session n'est ajouté.
- Contrôle statique seulement : chemin `freshSample` / `pinnedEndpoints` / `endpoints` et garde d'accès à `KnowledgeFuelComparisonReview` relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release.
- Suite concrète : poursuivre l'audit des transitions de contexte (VIN, profil de véhicule, compte) et confirmer que l'invalidation retire bien les données courantes sans exposer une référence d'une autre identité ; ne pas rouvrir le cycle VAT/ELM/J2534.


## 2026-12-26 — export épinglé : signaler une référence sortie de la fenêtre glissante

- Reprise de la tâche suivante du registre : cohérence entre relevés épinglés, fenêtre d'historique et CSV détaillé. Les contrats déjà en place conservent séparément la paire épinglée (référence exacte + dernier relevé) et les 512 observations maximum de la fenêtre glissante utilisée pour les statistiques globales.
- Défaut trouvé dans `Lfx2012FuelHistoryCsv.exportDetailed` : le marqueur `PINNED_REFERENCE_NOT_INCLUDED` était conditionné par l'absence de la référence dans `frozen`, qui représente les lignes exportées. Or, en mode comparaison épinglée, `frozen` contient précisément la référence détachée, même après son éviction de la fenêtre de 512 relevés. Le marqueur d'éviction ne pouvait donc jamais apparaître dans ce cas.
- Correction : la présence de la référence est maintenant vérifiée dans `frozenEvidence`, qui représente réellement la fenêtre glissante. Le CSV conserve les deux endpoints de comparaison tout en indiquant séparément que la référence ne fait plus partie de la fenêtre agrégée lorsqu'elle en a été évincée.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelHistoryCsv.kt`.
- Commit : `5f3d9935eebaa8d98056e243800fae2947a69e79`.
- Aucun test, build, compilation, CI ou essai physique exécuté. Contrôle statique de la construction `ExportSnapshot` et du chemin `exportDetailed` uniquement.


## 2026-12-26 — audit des transitions VIN, profil véhicule et compte

- Relecture statique de `VehicleViewModel.updateVehicle/updateVin/selectSavedVehicle/syncVehicleVinFromEcu/createVehicleFromEcuVin`, de `MainViewModel.clearVehicleEvidence/onAccountSessionChanged/setLicenseLevel`, et de `CalibrationViewModel.clearFuelAcquisition/invalidateFlexFuelArchive`.
- Les changements de VIN/profil invalident la génération d'acquisition, effacent la fenêtre glissante et sa référence épinglée, vident le snapshot et le résumé exposés à l'interface, invalident les contextes VAT/GMLAN/mémoire et l'archive de véhicule. La sélection d'un véhicule sauvegardé passe par les mêmes chemins avant d'enregistrer le nouvel identifiant.
- Le changement de compte capture les jobs de transport avant invalidation, efface les preuves locales de l'ancien contexte, attend leur nettoyage puis ne ferme le transport que si aucune génération de compte/connexion plus récente n'en a pris la propriété. La perte de licence suit un chemin distinct : les preuves FlexFuel sont effacées et l'état adaptateur n'est synchronisé qu'après fin du job VAT capturé si le canal a effectivement été retiré.
- Les relevés épinglés ne sont pas persistés hors de leur session ; ils ne peuvent donc pas réapparaître dans une autre identité. Les données archivées sur disque sont séparées par propriétaire et clé véhicule ; le token d'archive inclut également les générations de compte et de contexte.
- Aucun défaut de mélange d'identité ou de republication inter-compte n'a été établi dans les chemins examinés. Aucun fichier applicatif modifié dans cette revue.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release. Les preuves binaires/documentaires historiques et les rapprochements HP Tuners/offsets/GDS2/VAT restent inchangés.
- Suite concrète : poursuivre l'inventaire des critères FlexFuel 2.1.2 non clôturés et traiter les éventuelles lacunes logicielles restantes sans déplacer vers 2.1.3 les fonctions déjà commencées.


## 2026-12-26 — suppression du repère carburant après une tentative de lecture échouée

- L'audit du parcours de comparaison épinglée a révélé un défaut d'action UI : après un relevé physique valide et l'épinglage d'une référence, une tentative ultérieure pouvait échouer sans perte de session. Le ViewModel conservait alors l'historique et le repère, mais mettait à null le snapshot courant ; canClearLfx2012FuelReference() exigeait encore ce snapshot courant, rendant le bouton de suppression indisponible malgré la présence d'un repère valide.
- Correction dans CalibrationViewModel : la disponibilité et l'action de suppression reposent désormais sur le rapport d'historique de la session courante, son VIN, son identifiant compte/connexion, son horodatage de fin et le marqueur de référence épinglée. Elles ne dépendent plus de fuelReadOnlySnapshot, qui décrit uniquement la dernière tentative affichable.
- La suppression appelle clearReference(session, endedAtUtcMillis) : le store vérifie que le dernier échantillon de l'historique correspond toujours à cet endpoint avant de retirer le repère. Une action UI devenue obsolète ne peut donc pas effacer une référence d'une acquisition plus récente. Les gardes compte, véhicule, connexion, génération, licence et opérations concurrentes restent appliquées.
- Le comportement reste limité à la même session physique : un changement de VIN, de véhicule, de compte ou de génération de connexion efface l'historique et le repère via le chemin existant ; aucune référence n'est transférée à une autre session.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt.
- Commit : 663f9bd4a1c1deb63d2a5a89002944c9efb02410.
- Contrôle statique uniquement : action de suppression, identité de session, endpoint d'historique, garde du store et visibilité UI du bouton relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : poursuivre l'audit de l'export comparatif épinglé, notamment la cohérence entre les deux endpoints observés, le résumé de toute la fenêtre roulante et les métadonnées d'une référence sortie de la fenêtre de 512 échantillons.


## 2026-12-26 — export VAT d'une tentative échouée avant toute réponse

- Reprise de la tâche d'export VAT annoncée au point précédent. Relecture de `FlexFuelIdentityAuditPanel.kt`, `FlexFuelVatCandidateCsv.kt`, de l'état `CalibrationWorkspaceState`, de `CalibrationViewModel.readFlexFuelVatCandidates`, des helpers de déconnexion et de `MainViewModel.reportConnectionLoss`.
- Défaut établi : lorsque la première réponse VAT n'arrivait jamais, aucun rapport n'était publié. Le chemin de perte/annulation retirait ensuite l'identité GMLAN courante avec l'adaptateur. Le panneau ne proposait l'export « sans rapport » qu'en présence de `gmlanIdentity` ; après le retrait, le bouton d'export disparaissait alors même que le statut de tentative échouée était conservé.
- Correction : ajout de `flexFuelVatFailureIdentity` à l'état atelier. Au démarrage de l'acquisition VAT, il capture l'identité GMLAN préalablement qualifiée pour ce contexte. Les chemins de retrait volontaire et de perte de connexion conservent cette seule métadonnée comme contexte historique d'export, sans la republier comme identité ECU courante. L'interface utilise ce snapshot pour proposer l'export failure-only lorsque aucun rapport VAT n'a été publié.
- Cycle de vie : le snapshot est effacé au démarrage d'une nouvelle lecture d'identité GMLAN/Mode 09, lors de l'invalidation de l'identité et lors des changements de compte/véhicule/connexion qui effacent les preuves. Les chemins de restauration après déconnexion réinjectent uniquement le contexte requis pour l'export et n'autorisent ni lecture ni écriture.
- Export existant réutilisé : `FlexFuelVatCandidateCsv.encodeAttemptWithoutReport` distingue explicitement `NO_REPORT`, contexte d'identité antérieur et absence de mesure. Le CSV continue de déclarer `ethanol_measurement=false`, `flexfuel_activation_verified=false`, `parameter_semantics_verified=false` et `permits_writing=false`.
- Fichiers modifiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `ConnectionViewModel.kt`, `MainViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`. Commits : `776c00a`, `8c5c95a`, `868733d`, `bfe4332`, `3485025`, `d741981`, `1a7e736`, `9eadf3c`, `3756b1e`, `bc639c0`, `72b9791`, `5c4427c`.
- Contrôle statique seulement : présence du champ, capture à l'admission VAT, conservation dans les deux familles de retrait, usage par le panneau d'export, et effacement lors des nouvelles identifications vérifiés dans les fichiers distants. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Limite restante : cet export sans rapport décrit la tentative et le contexte d'identité préalable ; il ne peut pas inclure de trame VAT qui n'a jamais été reçue. Le CSV le dit explicitement. Les chemins copy/save/share utilisent la même chaîne d'export générée au moment de l'action.
- Prochaine tâche : poursuivre l'audit des raccordements VAT UI/CSV (notamment cas de rapport historique conservé après une nouvelle tentative échouée), puis revenir au registre FlexFuel 2.1.2.


## 2026-12-26 — identité de secours VAT invalidée au démarrage d'une nouvelle lecture GMLAN

- Le HEAD courant contient le correctif `3756b1e32adffe349edc644c51e590bb6a66c53b` (`fix(flexfuel): clear stale VAT failure identity context`). La lecture statique confirme qu'un nouveau relevé d'identité GMLAN efface maintenant aussi `flexFuelVatFailureIdentity`, en plus du rapport VAT, de l'identité GMLAN et des statuts d'échec précédents.
- Ce champ n'est qu'un contexte de secours pour exporter l'échec d'une acquisition VAT sans rapport ; il ne doit pas survivre au démarrage d'une nouvelle lecture d'identité qui change le contexte de preuve. Les autres transitions de démarrage/invalidations relues effacent également ce champ ; le démarrage VAT, lui, le capture volontairement depuis l'identité GMLAN courante pour le seul export d'échec de cette tentative.
- Contrôle statique : usages de `flexFuelVatFailureIdentity` et chemins de démarrage/erreur/invalidation dans `CalibrationViewModel.kt` relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Commit source déjà présent sur la branche : `3756b1e32adffe349edc644c51e590bb6a66c53b`. Aucun changement applicatif supplémentaire dans cette vérification.


## 2026-12-26 — invalidation de l'historique carburant au changement de profil d'accès

- Audit des transitions de contexte VIN/profil/compte : les changements de VIN et de profil véhicule appellent `clearVehicleEvidence()`, les changements de compte et la perte Premium appellent `clearFuelAcquisition()`, et les transitions de connexion invalident également la fenêtre d'historique.
- Lacune trouvée : dans `MainViewModel.setLicenseLevel`, le changement de profil entre deux profils qui conservent Premium invalidait les lectures UDS et annulait une acquisition VAT active, mais ne supprimait pas l'historique carburant et n'annulait pas une acquisition LFX en cours. Les gardes du job empêchaient une publication sous le nouveau profil, mais l'ancien relevé restait visible et l'acquisition pouvait conserver son état occupé jusqu'au retour du transport.
- Correction : le chemin `previous.profile != next.profile` appelle maintenant `invalidateFuelHistoryForConnectionChange()`, qui incrémente la génération, annule l'acquisition, efface le pin et remet à zéro les données/états de relevé avant de poursuivre le changement de profil.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Commit : `80d771626658b6cfe399e1074e9e965e0cfa2613`.
- Contrôle statique seulement : branche de transition profil, garde `contextCurrent` de la lecture LFX, fonction `clearFuelAcquisition` et transitions véhicule/compte relues ensemble. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release.


## 2026-12-26 — attente du nettoyage de la lecture carburant lors d'un changement de profil

- L'audit des transitions de profil a confirmé que `setLicenseLevel()` invalidait bien l'historique LFX 2012 et annulait une acquisition carburant active via `invalidateFuelHistoryForConnectionChange()`. Le job VAT était attendu avant la synchronisation de l'adaptateur, mais le job `fuelSnapshotJob` n'était pas inclus dans cette attente.
- Défaut : une annulation pendant une requête J2534 de relevé carburant ferme le flux TLS JSON-lines afin d'éviter une réponse tardive, mais l'UI adaptateur pouvait rester affichée connectée puisque le changement de profil ne rejoignait que le job VAT. Le nettoyage ELM/STN pouvait également être encore en cours au moment de publier le nouvel état de profil.
- Correction : capturer le job de relevé carburant actif avant invalidation, puis attendre conjointement les jobs VAT et carburant capturés. L'adaptateur n'est synchronisé à l'état déconnecté que si le profil demandé est toujours courant, si la génération de connexion n'a pas changé et si aucun canal OBD/J2534 n'est encore disponible. Un job annulé avant admission, qui laisse le canal utilisable, ne provoque pas de déconnexion artificielle.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`. Commit : `6162566cfb9963333f03c2ede5f4ac887ffc4843`.
- Le nettoyage de l'historique/référence épinglée lors du changement de profil reste effectué par le chemin existant ; aucune mesure historique n'est réattribuée au nouveau profil.
- Contrôle statique seulement : capture des jobs avant annulation, invalidation, attente groupée et gardes de profil/génération/capacité relues. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release.
- Suite concrète : poursuivre la vérification des transitions de contexte VIN/profil/compte et de la conservation des données historiques, puis auditer l'export VAT de bout en bout selon le registre de clôture.


## 2026-12-26 — affichage des mesures courantes sur le pont J2534

- Audit du raccordement de la carte LFX 2012 dans `CalibrationWorkspaceScreen.kt` : la disponibilité de lecture physique incluait bien le canal J2534 et le bouton pouvait lancer le relevé, mais `freshSample` exigeait uniquement `isConnected`, alimenté par l'état de l'adaptateur natif. Le pont J2534 expose son état réel séparément dans `state.isJ2534BridgeConnected`. La carte pouvait donc traiter un relevé J2534 terminé comme historique/non courant et masquer les actions de référence associées, malgré un canal physique encore disponible.
- Correction : définir une seule condition `physicalRouteConnected = isConnected || state.isJ2534BridgeConnected` et la réutiliser pour l'attribution de l'identité et la qualification de la mesure courante. La condition reste combinée à `fuelSurveyAvailable`, qui vérifie le canal physique sélectionné et ses capacités ; un ancien snapshot ne devient donc pas courant après une déconnexion.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`. Contrôle statique des deux points d'utilisation et du prédicat de disponibilité physique ; aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Commit : `91ffc1c6b99af91f43d53d5525d0e4e38a442160`. Suite : poursuivre le contrôle de cohérence des relevés épinglés et de leurs exports dans les deux points d'entrée UI, sans relancer les analyses déjà clôturées.


## 2026-12-26 — synchronisation adaptateur après annulation du relevé LFX à la perte Premium

- L'inspection de `readPhysicalFuelSurvey` et du transport J2534 a confirmé que l'annulation d'une lecture standard J2534 peut fermer le socket via le chemin d'échange I/O, afin qu'une réponse tardive ne soit pas réutilisée. Le parcours VAT avait déjà une synchronisation d'état adaptateur après libération de son job.
- Lacune : la branche de perte Premium dans `MainViewModel.setLicenseLevel` capturait/attendait le job VAT, mais annulait aussi l'acquisition LFX via `invalidateFuelHistoryForConnectionChange()` sans attendre son nettoyage. Si la lecture LFX était le seul job actif et retirait le canal J2534, l'interface pouvait conserver un état adaptateur connecté alors que le socket était fermé.
- Correction : capturer le job LFX encore actif avant invalidation, joindre les jobs VAT/LFX après annulation, puis synchroniser l'adaptateur uniquement si le même instantané de licence et la même génération de connexion sont toujours courants et qu'aucun canal OBD/J2534 n'est disponible. Une lecture annulée avant admission qui laisse le canal utilisable ne force pas de déconnexion.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Commit : `23249208f0be7494a74177a34566abb36314bace`.
- Contrôle statique : capture des jobs avant invalidation, attente de leur terminaison et garde de génération/état de canal relues avec `readPhysicalFuelSurvey` et `J2534BridgeTransport.exchangeScoped/request`. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release.


## 2026-12-26 — revue statique des comparaisons épinglées et de l'export carburant

- Relecture de `Lfx2012FuelHistoryWindow`, `Lfx2012FuelSessionHistory`, `Lfx2012FuelHistoryCsv`, `Lfx2012FuelHistoryExportPolicy`, des actions de `CalibrationViewModel` et des deux raccordements UI dans `CamaroDiagApp` / `CalibrationWorkspaceScreen`.
- La référence épinglée est conservée séparément de la fenêtre glissante de 512 échantillons ; `snapshotForExport` capture sous verrou le jeu exporté, la fenêtre complète de preuves et l'horodatage de référence. `matchesExportSnapshot` revérifie les trois éléments avant publication et dans le garde `beforePublish`.
- Le CSV V6 distingue les lignes de référence et dernière mesure, exporte les réponses brutes et les dimensions physiques, calcule la comparaison exacte des endpoints et indique explicitement `PINNED_REFERENCE_NOT_INCLUDED` si la référence a quitté la fenêtre roulante. La référence et les mesures restent liées au même VIN/session/source/répondant ; les valeurs absentes ne deviennent pas 0 %.
- Les contrôles de pin/clear/export sont raccordés aux deux points d'entrée UI. Le défaut d'affichage J2534 dans l'espace Calibration est corrigé par le commit `91ffc1c6b99af91f43d53d5525d0e4e38a442160` : la carte considère désormais le canal J2534 comme route physique connectée pour afficher le snapshot courant, sous réserve de la disponibilité réelle du survey.
- La suppression du repère épinglé après une tentative ultérieure échouée est également corrigée dans le HEAD courant par le commit `663f9bd4a1c1deb63d2a5a89002944c9efb02410` ; elle est bornée à l'endpoint de la dernière session et ne dépend plus d'un snapshot de tentative qui peut être nul après échec.
- Aucun défaut supplémentaire établi dans le chemin de comparaison/export lors de cette passe statique. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : audit de bout en bout de l'export VAT lorsqu'un ancien rapport est conservé après une nouvelle tentative échouée, en vérifiant le statut `fromLatestAttempt`, le contexte d'identité de secours et la cohérence du CSV FR/EN.


## 2026-12-26 — audit de l'export VAT après échec d'une nouvelle tentative

- Relecture croisée de `readFlexFuelVatCandidates()`, `FlexFuelIdentityAuditPanel`, `FlexFuelVatCandidateCsv` et des chemins `invalidateGmlanIdentity` / invalidation véhicule-compte-profil.
- Cas vérifié : lorsqu'une nouvelle acquisition échoue avant sa première observation, le ViewModel conserve l'ancien rapport, le marque `flexFuelVatReadFromLatestAttempt=false`, conserve séparément l'identité de secours de la tentative et publie le motif/détail d'échec. Le panneau ne confond pas cet ancien rapport avec la tentative courante ; les trois exports utilisent le même encodeur, qui produit `HISTORICAL` + `LATEST_ATTEMPT_FAILED_PRIOR_REPORT_RETAINED`.
- Si aucun rapport n'a jamais été publié, les actions copie/sauvegarde/partage utilisent `encodeAttemptWithoutReport`, avec `NO_REPORT`, `IDENTITY_CONTEXT_ONLY` et l'absence explicite de toute capture finale. Les rapports partiels publiés par `onProgress` restent au contraire attachés à la tentative courante et portent leur état d'interruption/non-résolution.
- Le dialogue Android de sauvegarde conserve le CSV immuable déjà encodé pendant que le sélecteur est ouvert ; un changement de VIN après ouverture ne substitue pas les données d'une autre identité. Les invalidations de génération effacent rapport et identité de secours avant la nouvelle session.
- Vérification des deux points d'entrée UI : `FlexFuelIdentityAuditPanel` est raccordé à l'onglet FlexFuel et à l'espace Calibration ; les actions d'export sont communes au composant et ne dépendent pas d'un callback oublié dans l'un des écrans.
- Aucun défaut supplémentaire établi ; aucune modification de code nécessaire dans cette passe. Les statuts CSV restent distincts des mesures d'éthanol et de l'activation FlexFuel, toutes deux non qualifiées.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release. Suite : revue de clôture des critères logiciels FlexFuel 2.1.2 et des seuls blocages OEM précisément documentés.


## 2026-12-26 — externalisation complète des textes du panneau de recherche E39 FlexFuel

- Reprise de l'inventaire des critères FlexFuel 2.1.2 : le panneau E39 de recherche HPT/BIN affichait encore plusieurs paragraphes techniques en chaînes FR/EN codées directement dans le composable, avec sélection manuelle de langue via LocalConfiguration.
- Les libellés de champs candidats et les textes explicatifs sont maintenant portés par les ressources Android anglaises et françaises : voie GMLAN distincte de UDS, méthode OBD tierce non qualifiée, régions de fichier candidates (pas des secteurs ECU), protocole/checksum/récupération non qualifiés, programme boot, paramètres HPT, libellés GDS2, comparaison des dix BIN, sept positions, lectures PowerPC/GM et limites d'interprétation.
- Le composable utilise stringResource pour tous ces textes et pour les sept libellés de champs. Le paramètre de langue manuel et l'import LocalConfiguration ont été supprimés ; la langue suit désormais la configuration Android. Les valeurs techniques variables (OSID, références, identifiants, valeurs avant/après, offsets de fichier et compteurs) restent injectées comme paramètres.
- Aucun résultat technique n'a été requalifié : les sept correspondances HPT/offsets restent des rapprochements au niveau fichier BIN ; les identifiants GDS2, les services GMLAN et les méthodes d'écriture tierces restent distincts et non qualifiés pour une écriture E39/OS 12648907.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/knowledge/E39FlexFuelCandidateInventoryPanel.kt, app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt, app/src/main/res/values/flexfuel_candidate_research_strings.xml, app/src/main/res/values-fr/flexfuel_candidate_research_strings.xml.
- Commits : 9f681cc83379f2d11a5c801b7beac914a3bc2173, 11c2b10b778d528f2b90e2a52655cb28c5011a70, 13233926d1b4fac5f9a8bb2a6a6b4471eec2364d, 17d2c284ec1ab13e088cb501f64bae3ce7f0a04b.
- Contrôle statique seulement : toutes les références R.string du panneau sont présentes en anglais/français ; 32 clés dans chaque fichier, aucune clé manquante ou dupliquée, paramètres de format identiques ; aucune sélection manuelle de langue ne subsiste dans le composant ou son appel. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : poursuivre l'inventaire des critères FlexFuel 2.1.2 et vérifier le raccordement des actions d'analyse documentaire/contextuelle sur les relevés et comparaisons, sans introduire de dépendance IA distante ni de fonction de calibration non qualifiée.


## 2026-12-26 — inventaire des critères FlexFuel et dépendances IA 2.1.2

- État vérifié : PR #139 toujours ouverte en brouillon, branche de tête `chore/unified-ci` (`36c5e11a75a4276083b9095002731d70551cd5df`), base `main`, non fusionnée. Le dépôt conserve les deux branches de travail prévues : `main` et `chore/unified-ci`.
- Référence fonctionnelle relue : issue #52 « Gestion FlexFuel et calibrations multi-carburants », ainsi que les décisions #126/#128. Le périmètre initial reste LFX Gen5 2012, sans extrapolation automatique à d'autres millésimes ou moteurs.
- **Logiciel déjà raccordé, à ne pas recommencer :** enquête physique SAE PID 52/51 et contexte moteur; historique VIN/session/répondant, fenêtre 512, référence épinglée, comparaison et export détaillé; archive locale de BIN/PHZ main, intégrité SHA-256, comparaison paire/cohorte, sélection de travail distincte de l'ECU actif, reçus et corrélation de récupération; acquisition VAT bornée, annulation et conservation des rapports/échecs; cartes d'identité et d'état FlexFuel dans l'interface.
- **IA documentaire déjà intégrée partiellement :** le panneau FlexFuel réutilise le corpus privé et le chat commun; le contexte véhicule, l'identité documentaire corroborée, l'OSID observé et les seuls identifiants PID rapportés sont transmis aux analyses. Les comparaisons de relevés n'ouvrent l'analyse documentaire que sur un relevé courant. AndroidKnowledgeModel est un backend local Gemini Nano optionnel sans fallback cloud et les sorties sont validées contre des paquets de preuves. Ce n'est pas encore le moteur portable C++/JNI Windows/Linux, ni le RAG SQLite/FTS complet ou l'optimiseur déterministe multi-plateforme de #126/#128. Les extensions avancées sont explicitement non bloquantes pour la clôture FlexFuel.
- **Configuration OEM / conversion / capteur seul :** aucune classification positive ne peut être émise avec les preuves actuellement admises. Le RPO LFX, les réponses PID 51/52, un OSID ou une similarité BIN ne prouvent ni une calibration FlexFuel OEM, ni un kit de conversion installé, ni la seule présence physique d'un capteur. Le statut réel reste indéterminé tant qu'une preuve physique et une calibration exacte ne sont pas corroborées.
- **Écriture ciblée :** `FlexFuelObdParameterTransaction` ne contient aucune définition de production (`qualifiedEditorNumbers` est vide). Le moteur de transaction fail-closed existe, mais il n'y a pas de profil E39/E39A LFX qualifié, de service OEM exact, de définition de lecture/écriture/readback ou de procédure de récupération vérifiée. Aucune action d'écriture n'est disponible via le panneau.
- **Capteur :** le catalogue expose le kit DSX LFX 2012–2015; GM 13577429 / Continental SE1004S reste un rapprochement candidat issu d'autres applications et explicitement non confirmé pour le LFX. Ne pas le promouvoir en référence compatible par année.
- **Décision de clôture :** ces blocages matériels/constructeur restent dans l'issue #52 et ne justifient pas de supprimer les acquis logiciels ni de déclarer l'activation terminée. La prochaine tâche logicielle doit rester dans le périmètre 2.1.2 : audit final des actions visibles du parcours FlexFuel (état de configuration, export/receipts et séparation des preuves), puis documenter les points réellement impossibles sans profil OEM ou inspection physique. Pas de nouvelle branche, pas de test/build/CI, pas de Firebase, pas de communication/écriture ECU.

## 2026-12-26 — export VAT d'un échec récent malgré un rapport historique conservé

- Reprise du raccordement UI/CSV VAT : le ViewModel conserve volontairement le dernier rapport partiel/terminé lors de l'admission d'une nouvelle lecture, puis marque ce rapport comme historique (flexFuelVatReadFromLatestAttempt=false) jusqu'à la première observation de la nouvelle tentative.
- Défaut établi dans app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt : le bloc d'export « sans rapport » était masqué dès qu'un rapport du VIN sélectionné existait, même si ce rapport provenait d'une tentative précédente et que la tentative la plus récente avait échoué avant toute réponse. L'utilisateur pouvait voir l'ancien rapport historique mais ne pouvait pas exporter le contexte d'échec de la tentative actuelle.
- Correction : le bloc d'export failure-only s'affiche maintenant lorsque le rapport visible n'appartient pas à la tentative la plus récente (ou ne correspond pas au VIN sélectionné). Si la tentative actuelle a publié un rapport partiel, son export normal conserve le statut d'échec et le bloc failure-only reste masqué pour éviter un doublon trompeur.
- Les deux exports restent distincts : l'ancien rapport conserve ses observations brutes et son statut historique ; l'export failure-only décrit uniquement l'échec courant et le contexte d'identité préalable. Il n'invente aucune trame VAT et conserve les indicateurs ethanol_measurement=false, flexfuel_activation_verified=false, parameter_semantics_verified=false, permits_writing=false.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt. Contrôle statique : état de provenance flexFuelVatReadFromLatestAttempt, visibilité des deux chemins d'export, filtre VIN et transitions d'admission/observation du ViewModel relus ensemble.
- Commit applicatif : 906b278c3365aa0886da71e594f688a9f35c15d4.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase. Aucune nouvelle branche, fusion ou release.
- Suite concrète : poursuivre l'audit des transitions VAT (rapport partiel de la tentative courante, annulation avant première réponse, invalidation de contexte) et confirmer que l'interface ne mélange jamais l'échec courant et les observations historiques.

## 2026-12-26 — conservation de la classification VAT pendant le retrait du transport

- La revue du chemin d'interruption a révélé une incohérence entre statut et détail : le cas FlexFuelCandidateReadIncompleteException publiait UNRESOLVED_RESPONSE, puis le helper de retrait du transport écrasait systématiquement ce statut en INTERRUPTED. Le détail restait « réponse non résolue », mais le libellé principal affichait « interrompu ».
- Correction dans ConnectionViewModel : le retrait du transport conserve désormais la raison déjà classifiée ; INTERRUPTED n'est utilisé qu'en valeur de secours lorsqu'aucune raison n'a été fournie. Cela conserve UNRESOLVED_RESPONSE pour une acquisition partielle arrêtée sur réponse non résolue, et INTERRUPTED pour annulation/timeout.
- Correction parallèle dans MainViewModel.reportConnectionLoss : la raison déjà présente est capturée avant invalidation et restaurée avec le rapport historique, avec INTERRUPTED comme fallback pour une perte générique. Les détails et l'identité de secours restent conservés selon les gardes existantes.
- Fichiers modifiés : app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt et app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt.
- Commits applicatifs : 878459a17a97d2e4b1c01c316e04f26b0f58aa27 ; ee264ead69e069a8646b20caba0cfc13341a7989.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase. Contrôle statique seulement des raisons UNRESOLVED_RESPONSE/INTERRUPTED et des deux chemins de restauration d'état.
- Suite concrète : poursuivre l'audit VAT sur la distinction entre rapport partiel de la tentative courante et rapport historique, puis vérifier les transitions d'invalidation de VIN/connexion sans effacer les preuves de la mauvaise session ni les réattribuer.


## 2026-12-26 — raccordement de l'analyse documentaire locale des comparaisons carburant

- Revue de `KnowledgeComparisonReview`, `KnowledgeScanModel.prepareFuelComparison`, `AndroidKnowledgeModel.reviewFuelComparison`, `FlexFuelKnowledgePanel` et des appels depuis `CalibrationWorkspaceScreen`.
- La revue d'une paire carburant est une action explicite, disponible uniquement lorsque l'endpoint après correspond à une mesure physique fraîche et que l'identité de compte/lifecycle reste valide. L'action appelle le backend Gemini Nano système sur l'appareil, sans repli cloud ; le résultat généré est limité à une liste de contrôles autorisés et l'indisponibilité du modèle conserve la comparaison originale.
- Le paquet envoyé au modèle local ne contient que les identifiants PID connus, états de disponibilité, valeurs numériques, types carburant et contexte moteur autorisé. Il exclut VIN, répondant, horodatages et réponses brutes. `operatingConditionsEquivalent=false` et `activationVerified=false` sont transmis explicitement ; l'analyse ne peut donc pas déclarer une activation ou une équivalence de conditions.
- Les analyses documentaires du corpus sont exécutées sur `Dispatchers.Default` à partir du corpus déjà chargé ; les erreurs ont une action de relance et les actions d'analyse de comparaison restent annulables/invalidation lifecycle/compte. Aucun nouvel envoi automatique de relevé ou de VIN n'est introduit.
- Résultat : raccordement présent et borné ; aucun défaut logiciel supplémentaire établi. Aucun changement de code dans cette passe.
- Fichiers étudiés : `KnowledgeComparisonReview.kt`, `KnowledgeScanModel.kt`, `AndroidKnowledgeModel.kt`, `FlexFuelKnowledgePanel.kt`, `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release. Suite : poursuivre la revue finale du périmètre logiciel FlexFuel 2.1.2 ; le profil OEM E39/E39A et tout service d'écriture restent bloqués par les définitions constructeur manquantes, sans altérer les preuves historiques déjà établies.

- Complément UI FR/EN : le texte d'aide de l'export failure-only précise maintenant qu'il concerne la dernière tentative et qu'un rapport antérieur reste un relevé historique distinct. Cela évite de laisser croire qu'aucun rapport n'existe lorsque l'ancien rapport est toujours affiché.
- Les trois actions de chaque bloc (copier, enregistrer, partager) utilisent le même CSV construit une seule fois à partir du rapport historique ou du contexte d'échec courant. Le CSV d'un rapport historique porte explicitement HISTORICAL et LATEST_ATTEMPT_FAILED_PRIOR_REPORT_RETAINED ; ce comportement est conservé car il sépare la provenance du rapport de l'état de la tentative la plus récente.
- Ressources modifiées : app/src/main/res/values/flexfuel_lfx2012_strings.xml et app/src/main/res/values-fr/flexfuel_lfx2012_strings.xml. Commits ressources : 61ac502336d303803b3491800a170af106f3b44a ; 1861e456f81a98744680dbb2a47eaee00af0b0b1.


## 2026-12-26 — raccordement de l'analyse locale Gemini Nano aux deux vues FlexFuel

- Revue de l'intégration contextuelle prévue par #126/#128 : KnowledgeFuelComparisonReview utilise AndroidKnowledgeModel.reviewFuelComparison et le backend local Gemini Nano. KnowledgeScanModel.prepareFuelComparison ne transmet au modèle que les PID connus, disponibilités, pourcentages, états de carburant et contexte moteur borné ; VIN, répondant, horodatages et réponses brutes sont exclus du paquet.
- Défaut de raccordement : les deux points d'entrée UI (carte FlexFuel et espace Calibration) ne transmettaient l'UID au composant local que si privateKnowledge.remoteActive était vrai. Cela liait à tort une action Gemini Nano locale à l'activation du service Knowledge distant.
- Correction : les deux points d'entrée transmettent maintenant l'UID authentifié indépendamment de remoteActive. Le blocage en simulation reste appliqué ; le composant conserve ses gardes Firebase UID, cycle de vie, annulation et invalidation de contexte. Aucune API distante ou synchronisation Knowledge n'est appelée par cette action.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt.
- Commit : 979a6cdc8efa4e5aa2b956b6a89246595ab5450a.
- Contrôle statique : deux raccordements localisés, condition remoteActive retirée uniquement pour le bouton d'analyse locale ; KnowledgeFuelComparisonReview, AndroidKnowledgeModel.reviewFuelComparison et le schéma camarodiag-local-fuel-comparison-v1 relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Limite restante : Gemini Nano est le backend Android disponible ; l'interchangeabilité des LLM et les clients Windows/Linux de #126 restent des critères transverses non nécessaires à l'analyse FlexFuel Android de base et ne sont pas déclarés terminés ici.


## 2026-12-26 — indépendance de l'analyse documentaire locale vis-à-vis du service distant

- L'audit des actions visibles du panneau FlexFuel a relevé un couplage sans justification : l'expansion du panneau et l'analyse locale déterministe des lacunes documentaires (FlexFuelKnowledge.reviewCoverage) étaient mémorisées et relancées sur chaque changement de ui.remoteActive.
- Cette analyse lit uniquement le corpus déjà chargé et le contexte véhicule ; elle n'appelle ni API communautaire ni service distant. Le statut du service distant ne doit donc ni réinitialiser son état d'interface ni annuler/rejouer son calcul.
- Correction : retrait de ui.remoteActive des clés remember de l'expansion et du rapport documentaire, ainsi que des clés de LaunchedEffect. Le message d'information affiché lorsque le service distant est inactif est conservé : il décrit toujours l'état de la fonction communautaire, sans contrôler l'analyse locale.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/knowledge/FlexFuelKnowledgePanel.kt.
- Contrôle statique : les clés de cycle de vie de l'analyse locale ne dépendent plus de remoteActive ; les appels communautaires du panneau restent séparés et inchangés. Aucun test, build, compilation, CI, Firebase, accès/écriture ECU, fusion ou release.
- Les preuves FlexFuel historiques (OSID 12648907, observations BIN, sept couples HPT/offsets et identifiants GDS2/VAT) ne sont pas modifiées ni requalifiées.
- Suite concrète : poursuivre l'audit des transitions de contexte et de la publication des reçus d'archive/récupération ; les rapports restent des comparaisons hors véhicule et ne constituent pas une sauvegarde ECU ni une autorisation de restauration.


## 2026-12-26 — annulation VAT avant admission du transport

- Revue statique des chemins withElmUdsReadSession, withStnUdsSessionAtEpoch, withJ2534BridgeUdsSessionAtEpoch et readSelectedFlexFuelVatCandidates, ainsi que des transitions UI dans CalibrationViewModel, ConnectionViewModel et MainViewModel.
- Défaut établi : le budget VAT de 90 s englobait l'attente de commandSessionMutex ; son expiration appelait systématiquement disconnectIfCurrent(epoch), pouvant fermer le transport alors qu'une autre opération en détenait encore la réservation et qu'aucune commande VAT n'avait été admise.
- Correction : readSelectedFlexFuelVatCandidates suit maintenant l'entrée effective dans la session réservée (sessionEntered). Un timeout en file d'attente n'invalide plus le transport du propriétaire courant. Une fois la session admise, les chemins d'annulation/timeout conservent le retrait conservateur lorsque des PDU tardifs peuvent contaminer la commande suivante.
- Défaut UI associé : l'annulation utilisateur appelait systématiquement markAdapterDisconnectedAfterFlexFuelVatTransportRetirement, même si l'annulation avait eu lieu avant l'admission et que le transport était resté connecté. Le ViewModel ne synchronise désormais l'UI en état déconnecté que si aucun canal ELM/STN ni J2534 n'est encore actif.
- Les chemins de restauration ELM/STN restent exécutés en NonCancellable lorsque l'époque est toujours active. Si l'acquisition retire volontairement l'époque pour isoler une réponse tardive, la restauration ne peut plus être tentée sur ce transport fermé. J2534 retire son socket uniquement après admission et annulation de l'échange réservé. Une annulation pendant l'attente du mutex ne passe pas dans le bloc de session J2534.
- Fichiers modifiés : communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt, app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt.
- Commits : 13d0f2a5b31bbca64ff337e0fb81a14b2611da9d, 048cd435d1a03e28a5ad1af9e86f3f0a0a6ccf99.
- Contrôle statique seulement : branches d'admission/timeout, annulation avant et après entrée en session, conditions de publication et disponibilité réelle des transports relues. Aucun test, build, compilation ou CI lancé ; aucune communication ECU, écriture ECU, Firebase, fusion ou release.
- Suite : poursuivre la vérification des reçus d'archive/récupération et de leur invalidation lors des changements de contexte, comme prévu dans l'entrée précédente.


## 2026-12-26 — isolation des réponses tardives lors de l'annulation UDS ELM/STN

- Suite à l'entrée précédente sur l'annulation VAT avant admission : le chemin VAT retire déjà son epoch à l'intérieur de la session réservée lorsqu'une exception/annulation survient après admission. Le `finally` ELM/STN saute alors correctement la restauration. Le cas non couvert était l'annulation d'autres opérations UDS ELM/STN dont le bloc appelant ne retire pas lui-même le transport.
- Correction dans les wrappers communs `withElmUdsReadSession` et `withStnUdsSessionAtEpoch` : une `CancellationException` reçue après acquisition du mutex retire le transport uniquement si l'epoch de cette session est encore courant, puis propage l'annulation. Le `finally` non annulable voit l'epoch invalidé et n'émet aucune commande de restauration sur un flux susceptible de contenir une réponse ECU tardive.
- L'annulation pendant l'attente de `commandSessionMutex` reste hors du bloc protégé : elle ne retire pas le canal du diagnostic qui détient déjà le mutex. Le chemin J2534 avait déjà ce comportement de retrait après admission ; il reste inchangé.
- La garde d'epoch protège une reconnexion concurrente : le nettoyage d'une ancienne lecture ne peut pas fermer le transport nouvellement connecté.
- Le retrait de transport est déjà raccordé à l'état VAT via le helper de déconnexion et la conservation des rapports historiques ; les transitions de changement de véhicule/connexion attendent les jobs de lecture avant de réutiliser le canal.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`.
- Preuves historiques FlexFuel (BIN OSID 12648907, observations comparatives, couples HPT/offsets et IDs GDS2/VAT) inchangées ; aucune sémantique ou autorisation d'écriture ajoutée.
- Contrôle statique seulement : branches d'exception, acquisition mutex, epoch, finally ELM/STN et retrait J2534 relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : audit des erreurs non-annulation et des états UI pour les autres opérations UDS ELM/STN qui peuvent provoquer un retrait du canal, sans modifier les protocoles.


## 2026-12-26 — retrait ELM/STN sur réponse UDS ResponsePending non résolue

- Audit des erreurs non-annulation dans UdsClient, ElmUdsPayloadTransport, StnUdsPayloadTransport, les wrappers ELM/STN du BluetoothObdManager et la politique de perte de transport.
- Défaut établi : ELM transformait un NRC 0x78 en IllegalStateException ; STN pouvait dépasser cinq réponses pending ou échouer pendant STMA 1. Ces erreurs ordinaires passaient ensuite dans le finally de restauration ELM/STN alors que la réponse finale ECU pouvait encore arriver sur le flux.
- Ajout de ObdUdsResponsePendingException, sous-type de ObdTransportDisconnectedException : le signal est reconnu par ObdTransportFailurePolicy comme perte explicite de transport. Les wrappers retirent uniquement l'epoch capturé avant leur finally ; la restauration NonCancellable est donc sautée pour ce flux désynchronisé.
- ELM émet ce signal pour le NRC 0x78 corrélé au SID demandé. STN l'émet au dépassement de sa borne pending, en cas d'échec de STMA/parse pendant l'attente, ou si la réponse reçue ne correspond plus au service attendu. Une CancellationException reste propagée séparément et n'est pas reclassée en perte pending.
- Revue J2534 associée : le pont Windows attend déjà une réponse finale sous son budget global ; un dépassement avec réponses pending produit une IOException, classée terminale par BridgeServer.RequiresSessionTermination, qui termine la session TLS/J2534. Aucun changement de ce chemin dans ce lot.
- Fichiers modifiés : communication/src/main/java/com/camarodiag/gen5/data/obd/ObdTransportConnectionState.kt, ElmUdsPayloadTransport.kt, StnUdsPayloadTransport.kt, BluetoothObdManager.kt.
- Commits : 20fc1b2b14df86093c89ae324a17789a6c3241dc, 8f7dba9f996bb2ef9ffd97ed77246aaa22e1f1bc, 48c2ace69a42df28d0572987e6be2ad308f7dc94, 1571e1a21c95f002b278db73a48c655f6241f546, 702511e33e5b0063cea40d4b900dcea07a5c7d5a.
- Contrôle statique seulement : héritage de l'exception, classification comme perte de transport, branches pending ELM/STN, retrait d'epoch avant restauration, et drapeau sessionTerminated du pont J2534 relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release.
- Suite concrète : poursuivre l'audit des réponses UDS malformées/non corrélées reçues après transmission ELM/STN, pour distinguer les refus ECU terminaux des flux dont la synchronisation n'est plus démontrable.

## 2026-12-26 — propagation UI des timeouts J2534 ayant fermé le pont

- L'audit statique des erreurs UDS ELM/STN/J2534 a isolé un cas de désynchronisation UI propre au pont J2534 : `J2534BridgeTransport.request()` ferme effectivement le socket sur un `SocketTimeoutException`, mais `ObdTransportFailurePolicy` exclut volontairement les timeouts simples pour préserver les adaptateurs ELM dont le prompt peut expirer sans perte de connexion.
- Le wrapper UDS J2534 retirait déjà l'epoch lorsque le socket était fermé, mais retransmettait le timeout d'origine. Le gestionnaire UI ne reconnaissait donc pas nécessairement cette fermeture comme une perte physique et pouvait conserver un état de pont connecté alors que le canal TLS était fermé.
- Correction dans `BluetoothObdManager.withJ2534BridgeUdsSessionAtEpoch` : l'état du socket et l'epoch capturé sont arbitrés sous `adapterLifecycleLock`. Si l'epoch a été remplacé, l'erreur devient `ObdSupersededSessionException` et ne peut pas déconnecter le successeur. Si le pont de cet epoch est fermé, le manager retire la session et propage `ObdTransportDisconnectedException` avec l'erreur d'origine comme cause ; le chemin existant `MainViewModel.reportConnectionLoss` synchronise alors l'interface. Une erreur ECU ordinaire avec pont toujours vivant reste inchangée.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`.
- Les wrappers ELM/STN et les protections de réponse pending ajoutées dans les commits précédents restent inchangés. Aucun protocole ni service ECU ajouté ; aucune communication ou écriture ECU.
- Contrôle statique : catch J2534, fermeture effective dans `request()`, politique de classification, epoch et garde contre la reconnexion concurrente relus ensemble. Aucun test, build, compilation ou CI lancé.
- Suite concrète : poursuivre l'audit des réponses UDS malformées/non corrélées et des autres opérations J2534 hors wrapper UDS, sans requalifier un timeout ELM non terminal.

## 2026-12-26 — classification uniforme des fermetures du transport J2534

- L'audit a étendu le défaut de statut UI au-delà du wrapper UDS : plusieurs opérations J2534 directes (VIN/Mode 09, relevé carburant, odomètre, lectures E39 et observations mémoire) utilisent `J2534BridgeTransport.request()` sans passer par `withJ2534BridgeUdsSessionAtEpoch`. Les erreurs de framing, JSON ou payload pouvaient fermer le socket puis remonter comme `IllegalStateException` / `DiagnosticWireRejectedException`, non reconnues comme perte physique par `ObdTransportFailurePolicy`.
- Ajout de `retireAfterFailure` dans `J2534BridgeTransport` : toute erreur runtime qui retire le socket est propagée comme `ObdTransportDisconnectedException`, avec sa cause d'origine. Une fermeture/reconnexion explicite reste `ObdSupersededSessionException` ; une annulation coroutine est propagée comme annulation après fermeture du flux. Les timeouts d'observation explicitement non terminaux et les refus ECU reçus sur une connexion encore ouverte ne sont pas reclassés.
- Les chemins JSON invalide, I/O/EOF/socket timeout, réponse physique malformée, rejet de trame observée et décodage E39 sont maintenant cohérents. Le wrapper UDS conserve sa garde d'epoch et ne double pas l'exception de transport déjà typée.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt` et `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt` ; journal actualisé.
- Contrôle statique : tous les sites runtime `closeInternal()` qui propagent une erreur ont été revus ; distinction annulation / fermeture explicite / transport retiré conservée. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : audit des opérations J2534 qui gèrent leur propre `TimeoutException` sans fermeture du socket, puis revue des erreurs UDS ELM/STN malformées/non corrélées restantes.

## 2026-12-26 — retrait des sessions UDS sur réponse malformée ou non corrélée

- Reprise au HEAD GitHub `415ec93be6e086064a44c7b77ee46a2bf321b9fb` sur `chore/unified-ci`, PR #139 ouverte en brouillon. Relecture du présent journal, des transports ELM/STN/J2534 et des wrappers de session ; aucun avis de revue ni commentaire inline en attente.
- Défaut établi : ELM/STN classaient déjà les NRC `0x78` non résolus comme pertes de transport, mais un PDU malformé, un mauvais SID ou un DID/sous-fonction non écho pouvait remonter comme `IllegalStateException`. Les wrappers pouvaient alors exécuter leur restauration ELM/STN ou conserver un pont J2534 encore ouvert, alors que la réponse ne pouvait pas être attribuée de façon fiable à la requête active.
- Ajout de `ObdUdsResponseUncorrelatedException` (sous-type de `ObdTransportDisconnectedException`) pour les erreurs de framing/parse ELM-STN et les SID inattendus. Les wrappers retirent uniquement l'epoch réservé avant leur `finally`, ce qui empêche les commandes de restauration de consommer une réponse tardive.
- Ajout de `UdsResponseCorrelationException` dans le module diagnostic pour les réponses UDS vides, NRC malformés/non corrélés, SID positif inattendu, DID différent/incomplet, identifiant GMLAN incorrect et sous-fonction DTC non écho. Les wrappers ELM/STN/J2534 retirent le transport exact et propagent une perte de connexion typée.
- Une réponse négative ECU correctement corrélée et terminale (`UdsNegativeResponseException`, NRC différent de `0x78`) reste un refus ECU normal et ne provoque pas de déconnexion. Les NRC `0x78` restent traités par les chemins pending existants. Les epochs empêchent toujours le nettoyage d'une ancienne session de fermer une reconnexion.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/UdsClient.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/ElmUdsPayloadTransport.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/StnUdsPayloadTransport.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/ObdTransportConnectionState.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`.
- Contrôle statique seulement : classification des exceptions, ordre des `catch`, retrait d'epoch avant `finally`, préservation des preuves `DiagnosticWireEvidence` pour les observations, et distinction NRC terminal / pending / réponse non corrélée relus dans les trois transports. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, fusion ou release.
- Les preuves FlexFuel historiques (BIN OSID `12648907`, comparaisons binaires, couples HP Tuners/offsets et IDs GDS2/VAT) restent inchangées.
- Suite concrète : relire les wrappers ELM/STN/J2534 et l'UI qui consomme `ObdTransportDisconnectedException`, puis vérifier la conservation du rapport VAT et de l'identité historique lors d'une réponse non corrélée.

- Addendum opérationnel : l'événement `pull_request/synchronize` a automatiquement placé la validation complète en file d'attente malgré le statut draft. Aucun moyen d'annulation d'exécution n'est exposé par la connexion GitHub disponible. Pour empêcher l'exécution effective sur cette PR brouillon, `.github/workflows/pull-request-validation.yml` conditionne désormais le job complet à une PR non-brouillon (ou à un déclenchement manuel). Le passage explicite en Ready for review réactive la validation groupée ; aucun test n'a été exécuté manuellement.

## 2026-12-26 — extension de la corrélation UDS aux échos de service

- L'inventaire statique des validations post-réponse de `UdsClient` a montré que plusieurs services vérifiaient bien leur écho (session, DID, routine, bloc, sous-fonction) mais remontaient encore un `IllegalArgumentException` générique. Ces échecs n'étaient donc pas distinguables d'une erreur de profil et ne déclenchaient pas le retrait sûr du transport.
- Les vérifications d'écho/structure de réponse ont été typées avec `UdsResponseCorrelationException` pour TesterPresent, reset, SecurityAccess, routine control, lecture/écriture DID, GMLAN ID, mémoire, RequestDownload/Upload, transfert de bloc, I/O control, communication control et DTC setting. Les NRC valides restent des refus terminaux distincts ; les erreurs de requête locale et les validations de politique pré-transmission ne sont pas requalifiées.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/UdsClient.kt` et ce journal. Contrôle statique seulement des chemins d'écho et de l'exception commune ; aucun test, build, compilation, CI volontaire, communication ECU, écriture ECU ou Firebase.
- Suite : relire les wrappers pour les services directs et l'UI qui consomme `ObdTransportDisconnectedException`, puis poursuivre l'audit VAT/historique après perte de transport.

- Complément de l'audit des échos : l'accusé de `DiagnosticSessionControl` (longueur de réponse et session demandée) est lui aussi typé `UdsResponseCorrelationException`. L'ancienne validation générique ne laissait donc plus de contrôle d'écho de session hors de la politique de retrait. Contrôle statique seulement, aucun test/build/CI volontaire.

- Références GitHub de ce lot : `f396421c11d9bc0501619ae8c6956ed50924b425` (classification des réponses non corrélées), `0f23940c24ce68c75c1164613096321b3a271b08` (garde de validation PR brouillon), `c6ce74da756e2d738268f95ab8aa01bbe7338191` (échos de services), `661bf0969d9bfea494d8705b7ddd79e422ddc46f` (écho DiagnosticSessionControl). Tête au moment de cette note : `661bf0969d9bfea494d8705b7ddd79e422ddc46f`.
- Recherche statique après typage : aucun `require(response...)` non typé ne reste dans `UdsClient.kt`. Cette constatation ne remplace pas une validation d'exécution. La PR reste brouillon.
- Incident à signaler sans ambiguïté : le push du commit `f396421` a déclenché automatiquement la validation PR #52006257287 avant que le garde-fou draft soit ajouté. Le run a ensuite été annulé par la concurrence GitHub, mais **plusieurs étapes ont réellement été exécutées** : contrôle de révision, build Debug du pont J2534, build Debug + self-test de `WindowsDiscovery`, compilation du client USB natif et préparation/build d'images de dépendances Linux. Le job Android `unit-tests` a été annulé pendant la génération du wrapper Gradle ; l'étape `Run unit tests` a été `skipped`. Les autres campagnes ont été interrompues à des étapes différentes. Il s'agit d'une exécution CI automatique non souhaitée, et non d'une validation demandée ; elle contrevient à la consigne d'absence de builds/tests avant 2.1.2. Le garde-fou de `.github/workflows/pull-request-validation.yml` a ensuite provoqué des runs `skipped` sur les commits suivants de la PR draft. Aucun accès ECU, écriture ECU, Firebase, merge ou release.


## 2026-12-26 — préservation des timeouts d'observation E39 non terminaux sur J2534

- Suite de l'audit des opérations J2534 qui gèrent leur propre `TimeoutException` sans fermeture du socket.
- Défaut établi dans `J2534BridgeTransport.observeE39CalibrationRead` et `observeE39BootPartRead` : leur `catch(Exception)` englobait à la fois le décodage du payload et l'appel `request()`. Or `request()` distingue explicitement le timeout d'observation déclaré non terminal par le pont (`observationTimeout=true`, session non terminée) et le remonte comme `TimeoutException` sans retirer le socket. Le catch large appelait ensuite `retireAfterFailure`, transformant à tort ce timeout opérationnel en perte de connexion.
- Correction : l'appel `request()` est désormais hors du catch de décodage. Seul un `DiagnosticWireRejectedException` émis par `decodeObservedPayload` retire le transport, car le payload physique reçu est alors invalide. Les timeouts non terminaux, refus de commande non terminaux et autres erreurs déjà classifiées par `request()` conservent leur sémantique et ne sont plus convertis artificiellement en déconnexion.
- Les timeouts d'admission (<100 ms) restent inchangés et ne transmettent aucune requête. Les erreurs I/O/framing/JSON restent retirées et typées par `request()`; une session explicitement révoquée conserve son exception dédiée.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt` (deux chemins E39).
- Commit : `5fdebf703f98bca8719e8f26f68df0e3758dcace`.
- Contrôle statique : relecture des deux méthodes et du contrat `request()` / `retireAfterFailure()`. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : poursuivre la revue des autres opérations J2534 à deadline (`observeRead`, relevés kilométriques et chemins E39) pour confirmer que seuls les timeouts explicitement non terminaux préservent le canal, sans conserver un canal après une réponse tardive non corrélée.

- Complément de cohérence : le message de timeout remonté par `request()` ne mentionne plus uniquement le kilométrage ; il décrit maintenant une échéance d'observation J2534 générique, utilisée aussi par les lectures E39. Commit : `b23b64fea1d9b5bf33adb1d3ca10a8d098b4e65f`.
- Revue statique complémentaire : `decodeObservedPayload` ne produit que `DiagnosticWireRejectedException` pour une valeur absente, non textuelle, vide, impaire, trop longue ou non hexadécimale ; le catch ciblé couvre donc les défauts de payload sans absorber les timeouts ou refus remontés par `request()`. `observeRead` avait déjà le même découplage request/décodage. `J2534SessionRevokedException` hérite d'`IOException` et reste reconnue par `ObdTransportFailurePolicy` comme perte de connexion explicite.


## 2026-12-26 — conservation des rapports VAT après déconnexion

- Reprise au HEAD `57fc4d4f4319fa71a16630bd60cb894bb895721c`, PR #139 toujours ouverte en brouillon sur `chore/unified-ci`. Journal relu ; aucune revue formelle ni thread inline ouvert. Les résultats BIN OSID `12648907`, comparaisons binaires, sept couples HP Tuners/offsets et IDs GDS2/VAT restent inchangés.
- Audit du raccordement UI/export : `FlexFuelIdentityAuditPanel` affiche un rapport conservé comme historique selon son VIN et alimente copie/CSV/partage via `FlexFuelVatCandidateCsv`. Le CSV distingue déjà `LATEST_ATTEMPT` de `HISTORICAL`, et encode l'état du dernier essai séparément du rapport observé.
- Défaut établi : `reportConnectionLoss` capturait le rapport VAT avant invalidation d'identité, mais ne le restaurait qu'en cas de lecture active. Une perte de transport après une lecture VAT terminée effaçait donc le rapport malgré le contrat UI d'historique. De plus, le chemin générique `ConnectionViewModel.markAdapterDisconnected` appelait `clearVehicleEvidence`, qui efface l'identité et le rapport, sans restaurer les observations lors d'une simple déconnexion volontaire.
- Correction dans `MainViewModel.reportConnectionLoss` : restaurer aussi les rapports VAT déjà terminés ; les requalifier en historique (`flexFuelVatReadFromLatestAttempt=false`) sans marquer artificiellement la lecture terminée comme échouée. Une lecture encore en cours conserve son rapport partiel, est marquée interrompue, garde sa provenance de dernière tentative et reçoit une raison/détail d'échec si nécessaire. Les métadonnées d'échec déjà présentes restent intactes.
- Correction dans `ConnectionViewModel.markAdapterDisconnected` : capturer le rapport et ses métadonnées avant l'invalidation générique, puis restaurer les preuves VIN-scopées après une simple déconnexion. Une acquisition active est marquée interrompue. Le chemin de changement de véhicule/VIN reste distinct : `VehicleViewModel.updateVehicle/updateVin` appelle `clearVehicleEvidence`, qui efface les anciennes observations ; les transitions d'adaptateur via `nextConnectionGeneration` conservent désormais uniquement le rapport VIN-scopé en historique.
- Raccordement UI existant confirmé statiquement : affichage conditionné par le VIN du rapport ; copie, sauvegarde CSV et partage passent les drapeaux de provenance/échec au même encodeur. Le CSV marque les rapports conservés `HISTORICAL`, conserve les lignes brutes et rappelle qu'il ne s'agit ni d'une mesure d'éthanol ni d'une preuve d'activation ou d'autorisation d'écriture.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt`, présent journal.
- Contrôle statique seulement : ordre capture → invalidation → déconnexion → restauration, distinction déconnexion simple / changement VIN, garde de génération et paramètres transmis au CSV relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, merge ou release.
- Commits applicatifs : `ba8ca8fb548ce00c2a396278c3a00119e57db0a9` (rétention après perte de transport), `ccf69ea4bdd24331aa28fb488b45b444aef4c076` (rétention après déconnexion adaptateur).
- Suite concrète : poursuivre l'audit des autres chemins d'invalidation de contexte et de fermeture de transport afin de vérifier qu'aucune transition n'efface les preuves VAT historiques sans changement effectif de véhicule/VIN ; vérifier ensuite l'export de rapport sans identité live courante et les cas où seul un échec sans rapport est disponible.

- Extension du même correctif après inventaire de toutes les remises à `null` de `flexFuelVatRead` : `ConnectionViewModel.nextConnectionGeneration` effaçait aussi les rapports à chaque connexion/déconnexion d'adaptateur. Cette transition ne constitue pas un changement de véhicule/VIN. Elle conserve désormais le rapport et les métadonnées d'échec en historique, invalide toujours l'identité live, et marque comme interrompue une lecture qui était réellement en cours. Les changements de véhicule/VIN restent effacés par `VehicleViewModel.updateVehicle/updateVin` → `clearVehicleEvidence`.
- `CalibrationViewModel.readGmlanIdentification` effaçait également l'historique VAT à chaque rafraîchissement d'identité, y compris si la nouvelle lecture échouait. Le rafraîchissement ne touche désormais qu'à l'identité live et met la provenance du rapport conservé en historique ; les métadonnées d'un échec sans rapport restent disponibles pour l'export d'échec. Un nouveau relevé VAT conserve le comportement distinct existant : l'ancien rapport est historique jusqu'à la première nouvelle observation, puis remplacé par le nouveau rapport.
- Les chemins de déconnexion conservent aussi un contexte d'échec sans rapport lorsque `flexFuelVatReadFailed` et une identité d'échec sont présents ; cela garde l'action CSV d'échec disponible sans inventer d'observations.
- Fichiers applicatifs complémentaires : `app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Commits complémentaires : `6afa21252e7022a6847d25529d0b55fa047a8eaf` (transition adaptateur), `84e6cd252cdb2bd490ae825ce808de617134c888` (rafraîchissement identité), `e857995cc1e7a7eb880c87a8bbd91015352feb58` et `f4594f27c397eff1704c4ab6ebf75a8151a7f698` (conservation du contexte d'échec sans rapport).
- Contrôle statique : les appels de changement de véhicule/VIN effacent toujours les observations ; les transitions d'adaptateur conservent uniquement des preuves rattachées à leur VIN, sans reporter l'identité live ; le panneau filtre toujours les rapports par VIN sélectionné et les exports distinguent rapport historique, rapport de dernière tentative et échec sans rapport. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.

## 2026-12-26 — timeout VAT avant admission : état adaptateur conservé

- Reprise au HEAD PR #139 sur `chore/unified-ci` ; journal relu jusqu'aux derniers lots de transport UDS et de conservation des rapports VAT. Deux branches simultanées seulement (`main`, `chore/unified-ci`) ; PR ouverte, brouillon, non fusionnée ; aucune revue formelle ni discussion inline en attente.
- Audit ciblé de `readSelectedFlexFuelVatCandidates` et de son appel depuis `CalibrationViewModel.readFlexFuelVatCandidates` : le budget global de 90 s couvre aussi l'attente de `commandSessionMutex`. Le gestionnaire conserve explicitement le canal lorsqu'il expire avant admission (`sessionEntered=false`) afin de ne pas couper le transport appartenant à une autre opération.
- Défaut raccordement UI : le `catch TimeoutCancellationException` de `CalibrationViewModel` appelait malgré tout `markAdapterDisconnectedAfterFlexFuelVatTransportRetirement()`, même lorsque le gestionnaire avait conservé le canal. L'interface pouvait donc afficher un adaptateur déconnecté alors que le transport physique restait ouvert et réservé à l'opération concurrente.
- Correction : le statut VAT conserve l'échec/interruption et son détail, mais le retrait UI de l'adaptateur n'est maintenant déclenché que si aucun canal OBD n'est disponible et si le pont J2534 n'est pas connecté. Un timeout avant admission ne déconnecte plus artificiellement l'adaptateur ; un timeout après admission conserve le retrait effectué par le gestionnaire et synchronise l'interface.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`.
- Commit applicatif : `7bf0f6000cef579b2352ea744115b747baadb95a`.
- Contrôle statique : contrat `sessionEntered`/timeout global du gestionnaire et branche d'exception UI relus ensemble ; les chemins d'annulation et d'erreur générique conservent leurs gardes de disponibilité existantes. Aucun test, build, compilation, CI volontaire, communication ECU, écriture ECU, Firebase, merge ou release.
- Preuves historiques inchangées : BIN Camaro 2012 LFX / OSID `12648907`, comparaisons binaires, sept couples HP Tuners/offsets, 24 instructions PowerPC, identifiants GDS2/VAT et documentation E39/E39A. Ce correctif ne modifie ni leur qualification ni leur interprétation.
- Suite concrète : poursuivre l'audit statique des chemins de fin/annulation VAT et de l'état de réservation du diagnostic partagé, en particulier les transitions de compte/vehicule qui attendent le nettoyage du job avant de libérer ou remplacer le transport.

- Revue de continuité du même chantier après correction : les transitions de connexion/déconnexion physiques capturent les jobs de lecture et les joignent avant fermeture/remplacement du transport ; les transitions de compte et de profil attendent également les lectures VAT/carburant capturées et ne synchronisent l'interface comme déconnectée qu'après constat d'absence de canal. Le rafraîchissement GMLAN conserve le rapport VAT en historique, tandis que le changement de véhicule/VIN et la perte d'accès Premium effacent volontairement les preuves selon leur frontière de contexte.
- Aucun autre appel inconditionnel à `markAdapterDisconnectedAfterFlexFuelVatTransportRetirement()` n'a été identifié dans les branches d'annulation/erreur ordinaires : le rapport incomplet unresolved est déjà accompagné d'un retrait explicite par le gestionnaire ; les chemins annulation et erreur générique vérifient la disponibilité du canal. Le chemin timeout est maintenant aligné sur cette règle.
- État Git vérifié après le commit applicatif et avant l'addendum documentaire : branche `chore/unified-ci`, HEAD `534523c92f1f856324520715b522105de43ea0bc`; PR #139 `open`, `draft=true`, `merged=false`, base `main`. Après l'addendum documentaire, le HEAD avance avec son commit de journal ; les deux seules branches simultanées restent `main` et `chore/unified-ci`.

## 2026-12-26 — conservation des observations FlexFuel après timeout J2534 non terminal

- Revue croisée de `J2534BridgeTransport.request`, `observeRead`, `observeE39CalibrationRead`, `observeE39BootPartRead` et de `GmlanFlexFuelCandidateRead.acquire`.
- Défaut établi : le pont Windows peut répondre par une enveloppe JSON complète `observationTimeout=true` / `sessionTerminated=false`. Le transport conservait correctement la connexion et levait un `TimeoutException` générique, mais le lecteur VAT ne capturait que `TimeoutCancellationException`. Le timeout J2534 sortait donc du lecteur avant la construction du rapport partiel, et le gestionnaire retirait ensuite la session, perdant les observations précédentes déjà acquises.
- Correction : ajout de `DiagnosticObservationTimeoutException`, réservée au timeout non terminal explicitement déclaré par une enveloppe complète du pont. Les timeouts de lecture locale/framing et les erreurs I/O restent distincts et continuent de retirer le transport lorsqu'une réponse partielle peut contaminer le flux.
- Le lecteur VAT convertit maintenant ce signal en observation `PENDING` pour l'étape exacte (boot-part, DID ou fenêtre mémoire), publie le rapport partiel avec `stoppedOnUnresolvedResponse=true`, puis laisse le gestionnaire retirer le canal avant sa réutilisation. Les observations antérieures et leur provenance restent exportables ; aucune réponse ECU n'est inventée.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/UdsClient.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt`, présent journal.
- Contrôle statique seulement : distinction timeout non terminal complet / budget insuffisant avant transmission / timeout socket ou framing, trois étapes d'acquisition VAT et chemin de retrait dans le gestionnaire relus ensemble. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Les preuves historiques BIN OSID `12648907`, couples HP Tuners/offsets et IDs GDS2/VAT restent inchangées. Aucun DID, offset ou service d'écriture supplémentaire n'est inféré.
- Suite concrète : poursuivre l'audit des autres chemins J2534 à deadline et vérifier que chaque résultat partiel est publié avant le retrait de session, sans confondre timeout non terminal, refus ECU terminal et perte de transport.

- Complément de couverture : le second relevé C0 (boot-part après les lectures VAT/mémoire) intercepte lui aussi le timeout non terminal J2534 et publie `bootPartAfter=PENDING` dans le rapport partiel. Le premier C0, les DID VAT et les fenêtres mémoire étaient déjà raccordés ; le contrôle statique confirme désormais les quatre points d'observation ainsi que le contrôle final d'identité.

## 2026-12-26 — absence de déconnexion J2534 si le budget expire avant transmission

- Audit complémentaire des budgets locaux dans `J2534BridgeTransport.observeRead`, `observeE39CalibrationRead`, `observeE39BootPartRead` et dans le `request()` JSON-lines.
- Défaut établi : un budget déjà épuisé (ou inférieur au minimum d'admission de 100 ms) avant l'envoi ne laissait aucun PDU en attente, mais remontait comme un `TimeoutException` générique. Le wrapper VAT retirait alors la session comme s'il existait une réponse ECU tardive possible.
- Correction : `J2534ObservationBudgetExhaustedException` identifie exclusivement l'épuisement du budget avant transmission. Le calcul du délai initial dans `request()` et les trois admissions d'observation utilisent cette classification. Si le délai expire après l'envoi, l'exception de deadline survient dans le lecteur de trame et reste convertie en perte de transport, car la réponse peut être partielle.
- Le wrapper VAT ne retire plus le canal pour le seul cas pré-transmission ; il propage l'erreur afin que l'interface conserve le dernier snapshot déjà publié et affiche l'échec, tout en maintenant l'adaptateur connecté. Les erreurs après admission, annulations et réponses non corrélées gardent leur retrait conservateur.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, présent journal.
- Contrôle statique seulement : admission <100 ms, expiration avant écriture JSON, expiration pendant lecture de la ligne, timeout déclaré par le pont et branches du gestionnaire VAT distingués. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : poursuivre l'audit des autres chemins d'observation J2534 et vérifier les publications UI en cas d'erreur pré-transmission après un ou plusieurs snapshots.

## 2026-12-26 — conservation du rapport VAT après perte I/O en cours d'observation

- Revue des quatre fenêtres d'acquisition dans `GmlanFlexFuelCandidateRead.acquire` : C0 initial, DID VAT, lectures mémoire E39 et C0 final. Le timeout J2534 non terminal avait été traité explicitement, mais une perte I/O après admission pouvait encore remonter directement depuis le transport et court-circuiter la construction du rapport partiel.
- Correction : les exceptions `IOException` des quatre appels d'observation sont maintenant converties en statut `PENDING` sur l'étape exacte, avec conservation des observations déjà publiées. Le gestionnaire reçoit le rapport incomplet typé et maintient le transport retiré avant de libérer la réservation ; aucune opération suivante ne peut consommer une réponse tardive.
- Les erreurs de validation locale (DID/OSID/profil), les refus ECU correctement corrélés (`NEGATIVE`), les réponses malformées (`MALFORMED`) et les annulations de contexte restent sur leurs chemins distincts. Une perte I/O n'est pas transformée en valeur positive ni en mesure d'éthanol.
- Fichier modifié : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`, présent journal.
- Contrôle statique seulement : quatre appels d'observation, propagation de l'exception jusqu'au gestionnaire, publication du rapport incomplet et retrait de session relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Suite concrète : audit des frontières de publication entre snapshots VAT partiels, changement de compte/VIN et invalidation de session, sans élargir le périmètre au-delà de FlexFuel 2.1.2.

## Références Git du lot J2534/VAT du 26 décembre

- `4b053e231c34f66760071167ffb3919086edb283` — type dédié au timeout d'observation non terminal du pont et conservation du rapport partiel VAT.
- `bfa1b53a01a1020a033ad95f29961ff8c06b6c45` — couverture du second relevé C0 après les lectures VAT/mémoire.
- `2a05ac23eef8fe0334d329abe4debd4cb28dbf8b` — distinction du budget J2534 épuisé avant transmission et maintien du canal.
- `9d10c0172da5082d8d7ae6ecdf0c610d35b4eac0` — conservation des snapshots VAT en cas de perte I/O pendant l'une des quatre étapes d'observation.
- Relecture statique finale du raccordement existant : `FlexFuelIdentityAuditPanel` affiche les états `PENDING` pour les observations DID, mémoire et C0 ; `FlexFuelVatCandidateCsv` conserve request/response bruts, provenance `LATEST_ATTEMPT/HISTORICAL`, état de dernière tentative et indicateurs de qualification. Aucun changement UI/CSV supplémentaire nécessaire dans ce lot.
- Ces commits sont sur `chore/unified-ci` / PR #139 ; aucun n'a été fusionné. Aucun test, build ou CI volontaire n'a été lancé.

## 2026-12-26 — invalidation des preuves VAT lors d'un changement de profil d'accès

- Audit de la frontière de publication entre acquisition VAT, changement de compte/profil et export historique.
- Défaut établi dans `MainViewModel.setLicenseLevel` : lors d'un changement entre profils d'accès Premium (par exemple REAL/preview), l'invalidation GMLAN/VAT n'était appelée que si `isFlexFuelVatReading` était vrai. Un rapport VAT déjà terminé, ou une identité GMLAN déjà acquise sans lecture VAT active, pouvait donc rester visible et exportable sous le nouveau profil. Cela contredisait le contrat local qui lie les observations au profil exact capturé à l'admission.
- Correction : toute transition de profil invalide maintenant l'identité GMLAN et les preuves VAT via `invalidateGmlanIdentity()`, même lorsqu'aucune acquisition n'est active. Le job de lecture GMLAN/VAT actif est capturé à partir de `isGmlanReading` avant invalidation et joint avec les autres lectures physiques avant toute synchronisation éventuelle de l'état adaptateur. Une lecture mise en attente qui n'a pas acquis le canal ne force toujours pas une déconnexion.
- Fichier modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Commit applicatif : `eaa843eb95d7b88f82042e4b7bc6d8e8f5ad7ce6`.
- Contrôle statique : branche de changement de profil, capture du job, invalidation de génération, nettoyage transport et liste de jointure relus. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Les changements de véhicule/VIN restent une frontière d'effacement distincte ; les simples transitions d'adaptateur continuent de préserver les rapports VAT VIN-scopés en historique. Les preuves BIN Camaro 2012 LFX / OSID `12648907`, les comparaisons binaires, les sept couples HP Tuners/offsets, les 24 instructions PowerPC et les identifiants GDS2/VAT ne sont pas modifiés ni rétrogradés.
- Suite concrète : poursuivre l'audit des autres frontières de contexte (expiration de licence, changement de compte, profil et VIN) ainsi que du comportement de l'export quand une lecture est annulée avant sa première observation.

- Revue de continuité après correction : le changement de compte passe par `onAccountSessionChanged`, incrémente la génération de compte, invalide l'identité GMLAN/VAT via `clearVehicleEvidence`, puis remplace l'espace de travail ; le changement de véhicule/VIN passe également par `clearVehicleEvidence`. Ces deux frontières effacent bien rapport, identité d'échec, provenance et métadonnées, sans les confondre avec une simple déconnexion d'adaptateur.
- Relecture du parcours d'annulation avant la première observation : l'ancienne preuve reste marquée historique ; l'identité capturée au démarrage est conservée uniquement comme contexte d'échec ; le CSV sans rapport est proposé seulement si une identité VIN-compatible existe. Après une première observation, le snapshot partiel reste affiché et exporté avec `LATEST_ATTEMPT` et le statut d'interruption. Aucun octet ECU absent n'est synthétisé.
- Raccordement UI confirmé : l'action Annuler est visible uniquement pendant `isFlexFuelVatReading` et appelle `cancelFlexFuelVatCandidates()`; le gestionnaire retire le canal seulement si une session a été admise et qu'une réponse tardive pourrait contaminer le flux. Une annulation en attente du mutex ne déconnecte pas l'adaptateur.
- Aucun défaut supplémentaire établi dans ces chemins lors de cette revue statique. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
## 2026-12-26 — attendre aussi la fin d'une lecture GMLAN lors de la perte de licence Premium

- Reprise du journal, de la PR #139, des deux branches et des chemins setLicenseLevel, invalidateGmlanIdentity, onAccountSessionChanged, clearVehicleEvidence, nextConnectionGeneration et des lectures VAT/GMLAN.
- Défaut supplémentaire établi dans MainViewModel.setLicenseLevel : la branche de perte de Premium capturait le job à joindre uniquement lorsque isFlexFuelVatReading était vrai. Une lecture d'identité GMLAN seule (isGmlanReading=true, VAT=false) était pourtant annulée par invalidateGmlanIdentity(), mais son job n'était pas inclus dans licenseCleanupJobs. Si cette annulation retirait un canal ELM/STN/J2534 déjà admis, la synchronisation différée de l'état adaptateur pouvait donc être omise.
- Correction : capturer le job GMLAN dès que isGmlanReading est vrai, puis le joindre avec les autres acquisitions physiques avant la synchronisation de transport. Le même contrat de capture/attente est ainsi appliqué à la perte de licence et au changement de profil. Les opérations en attente d'admission restent distinguées des sessions ayant réellement pris le canal par la logique de nettoyage existante.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt.
- Commit applicatif : c6c2070b7cc3d7610e7bed23508335e683ae7ad4.
- Contrôle statique : relecture du chemin de perte de Premium, du job GMLAN, de l'invalidation générationnelle et de la jointure avant synchronisation. Les chemins changement de compte, véhicule/VIN et transition adaptateur ont été relus et conservent leurs frontières distinctes.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU ou Firebase.
- Les preuves historiques Camaro 2012 LFX / OSID 12648907, comparaisons BIN, sept couples HP Tuners/offsets, 24 instructions PowerPC, références GM E39/E39A, filtre documentaire et IDs GDS2/VAT sont conservés sans changement de niveau de qualification.
- Suite concrète : audit des publications d'identité GMLAN après perte de transport et de la cohérence des exports d'échec lorsque l'acquisition n'a jamais reçu sa première observation.
## 2026-12-27 — conservation du détail d'échec VAT lors d'une perte de transport

- Reprise sur le HEAD `5c56db20f52b1aa70895d9228f8a7f40e6192d8d` : journal relu intégralement, PR #139 ouverte/brouillon/non fusionnée, branches `main` et `chore/unified-ci` uniquement, aucun commentaire/review inline en attente.
- Audit ciblé de `MainViewModel.reportConnectionLoss`, `CalibrationViewModel.readFlexFuelVatCandidates`, `CalibrationViewModel.readGmlanIdentification`, `FlexFuelIdentityAuditPanel` et `FlexFuelVatCandidateCsv`.
- Défaut établi : sur une erreur de transport pendant l'acquisition VAT, le gestionnaire capturait le rapport partiel et l'identité de contexte avant invalidation, mais conservait le détail d'échec encore vide. L'appelant ne pouvait pas le compléter après `reportConnectionLoss`, car l'invalidation générationnelle rendait alors son garde de publication faux. Le CSV NO_REPORT/échec pouvait donc perdre le message concret de l'erreur et retomber sur le libellé générique.
- Correction dans `MainViewModel.reportConnectionLoss` : lorsque l'acquisition VAT était active, la raison d'interruption et le détail borné à 180 caractères sont désormais capturés avant l'invalidation du contexte. Si l'exception ne fournit aucun message utile, le détail déjà présent est conservé ; le chemin de restauration garde son fallback localisé. Aucun octet ni résultat ECU n'est créé.
- Fichier applicatif modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Commit applicatif : `c8e8131ce15bb01fe0395cb2c90e32429a9f4da2`.
- Revue de la frontière GMLAN seule : en cas de perte de transport, `invalidateGmlanIdentity()` invalide bien la génération, annule la lecture, retire l'identité live et libère l'état busy ; la bannière globale de perte de connexion est publiée par `reportConnectionLoss`. Le drapeau `gmlanIdentityFailed` n'est pas réactivé par l'ancien job après invalidation, ce qui évite une publication tardive sous une nouvelle session. Les erreurs GMLAN non classées comme perte de transport gardent leur état d'échec dédié.
- Export sans rapport : le bouton reste volontairement conditionné à une identité GMLAN antérieure VIN-compatible, car le format actuel exige un OSID et un répondant observés. Sans cette preuve, aucun OSID ni CAN ID n'est fabriqué pour rendre artificiellement l'export possible. En cas d'identité précédente disponible, le chemin `encodeAttemptWithoutReport` conserve le statut NO_REPORT et le contexte d'échec distinct du rapport historique.
- Les métadonnées `flexFuelVatFailureIdentity`, `flexFuelVatFailureReason`, `flexFuelVatFailureDetail` et `flexFuelVatReadFromLatestAttempt` restent séparées : le rapport précédent reste historique, l'échec courant est exporté à part, et le détail d'erreur est maintenant préservé lors de la perte de transport.
- Contrôle statique par relecture des chemins concernés et du nouveau bloc de capture uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, merge ou release.
- Les preuves historiques BIN OSID `12648907`, couples HP Tuners/offsets, 24 instructions PowerPC, références GM E39/E39A, filtre documentaire et IDs GDS2/VAT sont conservés sans changement de niveau.
- Suite concrète : poursuivre la vérification des frontières de publication des résultats VAT/GMLAN et vérifier les autres chemins d'erreur pré-observation qui ne passent pas par `reportConnectionLoss`, sans élargir le périmètre FlexFuel 2.1.2.

## 2026-12-27 — empêcher la restauration différée de preuves VAT dans un contexte remplacé

- Poursuite du même audit : `reportConnectionLoss` conservait correctement un rapport VAT pendant le nettoyage asynchrone, mais sa coroutine de restauration ne vérifiait que `connectionAttemptGeneration`.
- Défaut établi : un changement de profil/licence ou un effacement de preuves véhicule peut invalider l'espace FlexFuel pendant que les jobs transport se terminent, sans nécessairement modifier la génération de connexion. La coroutine de perte de transport pouvait alors republier le rapport et ses métadonnées après cet effacement.
- Correction dans `MainViewModel.reportConnectionLoss` : la restauration différée est maintenant liée à la génération de compte, au `AccountAccessSnapshot` exact, au véhicule sélectionné et à `vehicleEvidenceCleanupGeneration`, en plus de la génération de connexion. Si un de ces contextes change pendant le nettoyage, la restauration s'arrête avant toute publication.
- Fichier applicatif modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Commit applicatif : `21d7ff3b046cd05fe4a64ad4388b15a17d65aa64`.
- Ce garde complète la correction précédente du détail d'échec : un rapport VAT peut toujours être conservé après une simple perte de transport sur le même véhicule/compte/profil, mais ne peut pas ressusciter après changement de compte, profil d'accès, véhicule ou invalidation explicite des preuves véhicule.
- Contrôle statique : capture des quatre dimensions de contexte avant l'invalidation, comparaison après `join()` et avant `disconnect()`/restauration ; aucune modification des chemins d'acquisition, des observations brutes, de l'identité de panne ni du CSV.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, merge ou release.
- Suite concrète : relire les autres restaurations différées VAT/GMLAN et vérifier qu'elles utilisent le même contrat de propriété de contexte, puis poursuivre les erreurs pré-observation hors du chemin `reportConnectionLoss`.

## 2026-12-27 — invalider l'identité Mode 09 lors d'un changement de profil d'accès

- Revue complète des transitions de profil/licence dans `MainViewModel.setLicenseLevel`, des parcours `CalibrationViewModel.readCalibrationIdentification`, `readGmlanIdentification` et `readFlexFuelVatCandidates`, ainsi que des invalidations et nettoyages différés associés.
- Défaut établi : lors d'un changement entre deux profils Premium, le code invalidait l'identité GMLAN/VAT et les observations carburant, mais ne révoquait pas les observations d'identité Mode 09 qui servent de base à l'admission GMLAN/VAT. La lecture Mode 09 en cours ne liait pas directement son garde au profil de simulation ; elle pouvait donc publier sous le profil remplacé. Son job n'était pas non plus joint avant la synchronisation différée de l'état du transport.
- Correction dans `MainViewModel.setLicenseLevel` : les transitions de profil capturent maintenant aussi le job d'identification Mode 09, appellent `invalidateCalibrationIdentity()` avant toute publication obsolète possible, puis attendent ce job avec les lectures GMLAN et carburant avant de synchroniser l'adaptateur.
- Même réservation de nettoyage ajoutée à la perte de licence Premium : une lecture Mode 09 annulée est désormais jointe avant la synchronisation du transport.
- Fichier applicatif modifié : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Revue statique : capture des jobs avant invalidation ; incrément de génération et annulation via `invalidateCalibrationIdentity()` ; effacement de VIN, CALID/CVN et attribution physique ; jointure des opérations capturées ; gardes `accessSnapshot` et `connectionAttemptGeneration` conservées avant synchronisation. Les parcours compte, véhicule/VIN et perte de transport déjà audités restent inchangés.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, Firebase, merge ou release.
- Les rapports VAT historiques et les preuves BIN/HP Tuners/GDS2/VAT ne sont pas modifiés par ce changement ; seules les observations Mode 09 liées à l'ancien profil sont invalidées.
- Suite concrète : poursuivre l'audit des annulations et erreurs VAT avant la première observation, notamment la séparation entre échec avant admission du canal, interruption après admission et conservation du rapport historique.

## 2026-12-27 — revue statique des annulations et erreurs VAT avant la première observation

- Reprise du journal principal, de la branche `chore/unified-ci`, de la PR #139 et des derniers changements de contexte. PR #139 reste ouverte, en brouillon et non fusionnée ; les seules branches présentes sont `main` et `chore/unified-ci`. Aucun avis de revue ni thread inline ouvert.
- Parcours relus ensemble : `CalibrationViewModel.readFlexFuelVatCandidates/cancelFlexFuelVatCandidates/canReadFlexFuelVatCandidates`, `MainViewModel.reportConnectionLoss/setLicenseLevel/onAccountSessionChanged`, `BluetoothObdManager.readSelectedFlexFuelVatCandidates/withSelectedUdsReadSession`, les sessions ELM/STN/J2534, et `GmlanFlexFuelCandidateRead.acquire`.
- Résultat de la revue statique : les trois situations d'admission restent distinctes. Une annulation ou un timeout avant acquisition du mutex ne retire pas le transport d'une autre opération ; après admission, une annulation ou une réponse non corrélée retire l'époque exacte avant libération de la réservation ; un timeout d'observation J2534 explicitement pré-transmission est propagé sans déconnexion, tandis qu'une échéance après émission conserve le traitement conservateur du PDU potentiellement tardif.
- Avant la première observation VAT, l'identité de contexte est capturée séparément pour l'export d'échec. Les erreurs de transport passent par `reportConnectionLoss`, qui capture raison/détail avant invalidation et ne restaure qu'après nettoyage si les générations de connexion, compte, accès, véhicule et preuves véhicule sont toujours identiques. Les erreurs locales/non classées conservent le chemin d'échec sans être transformées en observations ECU.
- Après une première observation, les snapshots partiels restent publiés avec provenance de tentative courante ; les réponses manquantes restent `PENDING`, sans octets ni valeurs synthétiques. Les changements de compte, de profil et la perte de licence Premium capturent les jobs avant invalidation et attendent leur nettoyage avant synchronisation du transport. Les annulations obsolètes ne peuvent pas réactiver les états busy via leur ancien `finally`.
- Aucun défaut supplémentaire établi dans ce sous-parcours lors de cette revue ; aucune modification applicative n'est justifiée par les éléments examinés. Cette conclusion ne clôt ni l'acquisition VAT ni le lot FlexFuel.
- Fichiers étudiés : `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`, `app/src/main/java/com/camarodiag/gen5/auth/AccountSimulationPolicy.kt`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Suite concrète : examiner le contrat d'export VAT pour les quatre cas distincts (rapport partiel, annulation avant première observation avec identité de panne disponible, échec sans identité exportable, et rapport historique conservé pendant une nouvelle tentative), puis corriger uniquement si un défaut de provenance ou de contexte est démontré.
 
## 2026-12-27 — conserver le transport après une échéance J2534 explicitement non terminale

- Revue statique du cycle complet VAT : `GmlanFlexFuelCandidateRead.acquire`, `UdsClient`, `J2534BridgeTransport.request/observeRead`, `J2534Device.ObserveMileageRead/ExchangeCore`, `BridgeServer.observeMileageRead`, `BluetoothObdManager.readSelectedFlexFuelVatCandidates/withJ2534BridgeUdsSessionAtEpoch`, publication `CalibrationViewModel` et export CSV.
- Défaut établi : le pont renvoie, pour une échéance d'observation non terminale, une enveloppe JSON-lines complète avec `observationTimeout=true` et `sessionTerminated=false`. Le transport Kotlin l'expose sous `DiagnosticObservationTimeoutException` sans fermer le socket. Le lecteur VAT conservait correctement une observation `PENDING`, mais le gestionnaire retirait ensuite systématiquement le transport dès que `stoppedOnUnresolvedResponse` était vrai. Cela transformait un timeout explicitement synchronisé en déconnexion injustifiée.
- Correction groupée : le rapport VAT porte maintenant le marqueur `transportSynchronizedAfterObservationTimeout`, activé uniquement sur cette exception explicite ; le gestionnaire ne retire plus le canal pour ce cas, tout en conservant le retrait pour les réponses non corrélées, mal formées ou potentiellement tardives. Le ViewModel publie le rapport comme échec/interruption avec le détail de timeout, sans prétendre à une lecture terminée. L'export CSV conserve ce marqueur de provenance.
- Les échéances E39 dont le pont annonce `sessionTerminated=true` continuent d'être traitées comme terminales : le transport Kotlin ferme la session avant de lever l'exception de révocation ; elles ne passent donc pas par le nouveau chemin réutilisable.
- Scénarios statiquement couverts : timeout explicite non terminal au premier DID, au second DID ou à une observation de fenêtre/boot ; timeout terminal de pont ; PDU pending/mal formé ; perte I/O ; annulation du job ; garde de génération et conservation du rapport historique. Aucune nouvelle requête n'est lancée après le timeout de la tentative en cours.
- Fichiers modifiés : `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt` et le présent journal.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Suite : poursuivre la revue statique des restaurations de session J2534 et du cycle de vie des observations VAT après timeout, puis examiner les autres parcours FlexFuel encore incomplets.

## 2026-12-27 — revue statique du contrat d'export VAT et de sa présentation

- Parcours vérifié de bout en bout : `FlexFuelVatCandidateCsv.encode/encodeAttemptWithoutReport`, `FlexFuelIdentityAuditPanel` (copie, SAF document picker, partage), état `CalibrationWorkspaceState`, admission/acquisition/annulation dans `CalibrationViewModel.readFlexFuelVatCandidates`, et conservation/invalidation dans `MainViewModel.reportConnectionLoss`, changements de licence et nettoyage du contexte véhicule.
- Les rapports publiés et les échecs sans rapport sont exportés par deux chemins explicites. Le CSV d'un rapport distingue `LATEST_ATTEMPT` de `HISTORICAL`, décrit l'état de la dernière tentative, conserve les observations TX/RX, les états PENDING/MALFORMED/NEGATIVE/POSITIVE et les drapeaux de qualification sans fabriquer de mesure d'éthanol ni d'autorisation d'écriture. L'export sans rapport déclare explicitement `NO_REPORT` et `IDENTITY_CONTEXT_ONLY`, sans inventer d'observation ou de revalidation ECU.
- Le panneau capture le contenu CSV avant l'ouverture du sélecteur de document : un changement de VIN pendant que le sélecteur est ouvert ne réécrit pas le contenu déjà préparé. Les actions copier/enregistrer/partager utilisent le même snapshot encodé.
- Les pertes de transport conservent le rapport déjà publié comme historique et capturent l'identité de panne avant invalidation ; les gardes de génération/contexte empêchent la restauration différée après changement de compte, profil, véhicule ou connexion. La perte de licence et le nettoyage du véhicule effacent les données VAT et leur identité de panne conformément à leur portée.
- Limite documentaire constatée et volontairement explicite : lorsqu'aucun rapport n'a été publié, l'export de panne laisse date de capture, protocole, CAN ID de requête et identifiants de session vides ; il ne possède que le VIN/OSID et le CAN répondant issus de l'observation d'identité précédente. Il ne faut pas présenter ce contexte comme une trace de requête VAT réellement envoyée.
- Aucun défaut de mélange historique/tentative courante ou de publication tardive établi dans les fichiers examinés ; aucune correction applicative n'est justifiée par cette revue. L'export sans rapport reste volontairement un contexte d'échec, pas une preuve d'acquisition.
- Fichiers étudiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Suite concrète : revenir au cycle d'observation VAT après timeout et à la synchronisation/restauration J2534 ; ensuite traiter les parcours FlexFuel encore incomplets au lieu de multiplier les modifications documentaires.


## 2026-12-27 — raccordement de la qualification BIN / HP Tuners au modèle FlexFuel

- Reprise sur `chore/unified-ci`, HEAD précédent `438effad344998474c437dbc1f2d40108bcfd8e0`, PR #139 ouverte/non fusionnée. Journal relu avant intervention.
- Le modèle ne représentait que le catalogue de transactions OBD de production (vide à juste titre en l'absence de profil OEM unitaire), et l'interface affichait ce zéro sans exposer la qualification calibration BIN / HP Tuners déjà obtenue.
- Ajout dans `FlexFuelObdParameterPlan` d'un catalogue distinct `qualifiedBinCalibrationParameters` contenant les sept correspondances qualifiées : 201/`0x48328`, 20220/`0x48329`, 330/`0x29B3E`, 3145/`0x4831E`, 3146/`0x4831C`, 3147/`0x48310`, 3148/`0x48314`.
- Le panneau FlexFuel présente les sept paramètres comme qualifiés au niveau calibration, avec les offsets BIN et le périmètre OSID 12648907. Les textes FR/EN précisent que ces offsets ne sont ni des adresses ECU ni des identifiants OBD.
- Le statut du catalogue exécutable OBD compte exclusivement les définitions OEM unitaires de production ; il ne contredit plus la qualification des sept paramètres BIN / HP Tuners.
- Le message « profil indisponible » distingue désormais l'absence du profil de service OEM d'écriture OBD de la qualification calibration déjà établie.
- Ajout de `docs/FLEXFUEL_BIN_HPTUNERS_QUALIFICATION.md` avec les sept offsets et les valeurs brutes historiques connues : 201/20220/330 (`00→01`), 3145 (90/100/110 Hz), 3146 (2/5 %), 3147 (0,20/1 L), 3148 (0,65/2 L), ainsi que l'observation croisée 3146 `051E→051F` associée à une comparaison 3147.
- Ajout d'un test de contrat vérifiant les sept correspondances et l'indépendance du catalogue OBD. Test ajouté mais non exécuté conformément à la règle de version 2.1.2.
- Revue statique des contrats de plan, transaction, panneau UI et ressources FR/EN modifiés. Le moteur de transaction, ses gardes d'identité/consentement, et `qualifiedEditorNumbers` restent inchangés et vides : aucune route OBD ou écriture n'est inventée/activée.
- Aucun test, build, compilation, CI, communication ECU, écriture physique, Firebase ou merge exécuté.
- Prochaine action : poursuivre le raccordement des opérations de lecture et du dossier FlexFuel aux paramètres qualifiés sans assimiler les offsets BIN aux identifiants runtime ; garder la définition de la route d'écriture dans un contrat distinct.


## 2026-12-27 — conservation des comparaisons originales/modifiées dans le parcours FlexFuel

- Reprise sur HEAD `86ea631cb1d9b62934404535d1bddeb15585ef69`, branche `chore/unified-ci`, PR #139 ouverte/non fusionnée. Journal et dernier commit relus ; aucun changement concurrent de branche.
- Analyse du parcours : modèle de qualification `FlexFuelObdParameterPlan` → panneau `FlexFuelObdParameterStatusPanel` → export CSV `FlexFuelVatCandidateCsv` → actions copie/enregistrement/partage du panneau `FlexFuelIdentityAuditPanel`. Le CSV est le snapshot unique utilisé par les trois actions ; l'ajout est donc conservé sans créer une voie d'export divergente.
- Le modèle qualifié porte désormais, pour chaque champ HP Tuners, les comparaisons observées originales/modifiées : 201, 20220 et 330 (`00→01`), 3145 (90/100/110 Hz et valeurs raw), 3146 (2/5 %), 3147 (0,20/1 L), 3148 (0,65/2 L).
- L'interface affiche ces observations avec chaque numéro et offset BIN. L'observation croisée de 3146 (`0x051E→0x051F`) lors d'une comparaison du 3147 est affichée séparément.
- Le CSV VAT inclut maintenant sept lignes `bin_calibration_parameter` et une ligne `bin_calibration_cross_observation`. Elles sont explicitement qualifiées comme preuves historiques de calibration BIN, référence OSID 12648907, non converties en adresses mémoire, DID ou paramètres VAT.
- Le document `FLEXFUEL_BIN_HPTUNERS_QUALIFICATION.md` et le test de contrat ont été alignés sur les valeurs détaillées.
- Revue statique : le schéma CSV conserve ses colonnes existantes ; les lignes additionnelles réutilisent le sérialiseur avec échappement CSV existant ; les exports sans rapport restent des exports de contexte d'échec et n'inventent pas de preuve de calibration courante ; aucune modification du moteur de transaction, des gardes d'identité, du consentement ou du transport.
- Aucun test, build, compilation, CI, communication ECU, écriture physique, Firebase, merge ou release exécuté.
- Prochaine action : poursuivre le raccordement de la lecture FlexFuel aux preuves qualifiées sans déduire une correspondance DID depuis un offset BIN ; examiner ensuite le parcours targeted OBD et son éventuelle définition documentaire de zone calibration séparément du catalogue de paramètres unitaires.
## 2026-12-27 — conserver les preuves BIN dans les exports VAT sans rapport

- Revue du parcours d'export complet : `FlexFuelVatCandidateCsv.encode`, `encodeAttemptWithoutReport`, capture du snapshot dans `FlexFuelIdentityAuditPanel`, puis copie/enregistrement/partage via le même contenu CSV.
- Écart établi : les sept correspondances HP Tuners/BIN et l'observation croisée 3146/3147 étaient présentes dans l'export lorsqu'un rapport VAT existait, mais disparaissaient entièrement de l'export d'échec sans rapport. Ces preuves historiques sont indépendantes de la réussite de la tentative VAT et doivent rester archivées sans être transformées en observations courantes.
- Correction : extraction dans un sérialiseur commun `appendBinCalibrationEvidence`, appelé par les deux variantes d'export. Le chemin sans rapport conserve les sept lignes et l'observation croisée, avec date de capture, protocole, requête et session laissés vides ; le détail conserve explicitement la référence OSID 12648907 et les limites « pas une adresse ECU / pas un DID / pas un mapping VAT ». Le statut `NO_REPORT` et l'absence de trace de requête VAT restent inchangés.
- Ajout d'un contrôle de contrat statique dans `FlexFuelSnapshotWiringTest` couvrant les deux chemins et la provenance indépendante. Test ajouté, non exécuté.
- Revue statique du sérialiseur partagé, des deux appelants et des métadonnées : mêmes lignes historiques dans les deux exports, aucune métadonnée de tentative inventée, échappement CSV existant conservé, aucun changement de transport, d'acquisition, d'identité ou de transaction ECU.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`, présent journal.
- Aucun test, build, compilation, CI, communication ECU, écriture physique, action Firebase, merge ou release.
- Suite : poursuivre le raccordement des opérations de lecture aux preuves calibration qualifiées sans déduire d'identifiants runtime depuis les offsets BIN.
## 2026-12-27 — isoler la provenance historique des BIN dans les exports

- Revue de cohérence après le raccordement des preuves BIN aux deux exports VAT : les lignes historiques reprenaient encore le VIN, l'OSID et certains identifiants de transport de la tentative courante. Cela attribuait à tort une comparaison de fichiers hors véhicule à l'ECU et à la session du rapport.
- Correction du sérialiseur commun : les lignes BIN utilisent désormais uniquement l'OSID de référence historique 12648907 ; VIN, horodatage, CAN IDs, extension CAN et protocole restent vides. Le détail précise `vin_not_attributed` et `no_ecu_session`. Les deux chemins d'export appellent le helper sans lui transmettre de métadonnées de tentative.
- Les lignes de rapport VAT conservent leurs propres métadonnées de capture. La correction ne change ni les observations GMLAN, ni la classification des réponses, ni les statuts `NO_REPORT`, ni le contenu des preuves HP Tuners déjà qualifiées.
- Contrat statique ajusté pour vérifier l'absence de propagation des métadonnées de tentative vers les lignes BIN. Test ajouté/modifié, non exécuté.
- Revue statique : provenance distincte pour rapport courant, tentative sans rapport et comparaisons BIN historiques ; aucun VIN supposé ni endpoint ECU inventé ; CSV toujours sérialisé par le même échappement.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`, présent journal.
- Aucun test, build, compilation, CI, communication ECU, écriture physique, Firebase, merge ou release.

## 2026-12-27 — lier la qualification d'écriture à la révision exacte de procédure

- Revue du parcours complet de FlexFuelObdParameterTransaction : le contrat FirstWriteQualification transportait une procedureRevision, mais Definition ne portait aucune révision attendue. isCompleteFor() vérifiait seulement que la révision fournie n'était pas vide ; une qualification pouvait donc être réutilisée après changement de procédure, alors que l'identité, le paramètre, les DID et le service étaient comparés exactement.
- Correction : une définition accompagnée d'une qualification doit maintenant déclarer une révision canonique non vide ; isCompleteFor() exige l'égalité stricte entre la révision qualifiée et celle de la définition. Une définition non qualifiée conserve la possibilité de ne pas déclarer de révision et reste refusée par le moteur.
- Les fixtures synthétiques qualifiées épinglent explicitement synthetic-v1. Le contrat statique vérifie qu'une substitution par synthetic-v2 ne correspond plus. Aucun profil de production ni DID réel n'est ajouté.
- Fichiers modifiés : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransaction.kt, diagnostic/src/test/java/com/camarodiag/gen5/data/obd/FlexFuelObdParameterTransactionTest.kt, et ce journal.
- Revue statique : constructeur de définition, validation de qualification, chemin execute(), chemin restore() (qui réutilise execute() et conserve son étiquette), fixtures qualifiées/non qualifiées et assertions de refus. La révision est vérifiée avant toute admission/communication ECU, via le même test isCompleteFor() que le contrôle d'écriture.
- Tests/compilation/build/CI non exécutés. Aucun échange ni écriture ECU, aucune modification Firebase, aucun merge/release.
- PR #139 reste ouverte, brouillon et non fusionnée. Prochaine action : poursuivre le raccordement des profils de lecture diagnostique qualifiés sans dériver d'identifiants runtime depuis les offsets BIN.


## 2026-12-27 — séparation stricte des offsets BIN et des adresses ECU dans la lecture FlexFuel

- Revue du parcours complet qui envoyait les sept valeurs de E39CalibrationReadTrace dans des requêtes physiques service 0x23 : GmlanFlexFuelCandidateRead.acquire → UdsClient.observeE39CalibrationRead → transports ISO-TP/ELM/STN/J2534 → affichage FlexFuelIdentityAuditPanel → export FlexFuelVatCandidateCsv.
- Défaut de qualification : les requêtes utilisaient directement les offsets BIN 0x48328, 0x48329, 0x29B3E, 0x4831E, 0x4831C, 0x48310 et 0x48314 comme adresses runtime. Les comparaisons BIN/HP Tuners qualifient les emplacements dans le fichier, pas une traduction d'adresse mémoire ECU. L'écho d'une adresse par le service 0x23 ne suffit pas à démontrer cette correspondance.
- Correction du parcours : retrait de la boucle service 0x23 de l'acquisition FlexFuel et suppression de l'API dédiée dans le client UDS et les transports physiques. Le lecteur ne transmet plus les offsets BIN comme adresses. L'observation boot-part 0x1AC0 reste indépendante et son admission n'est plus conditionnée par la capacité mémoire service 0x23.
- L'interface FR/EN explique explicitement pourquoi aucune lecture mémoire n'est tentée. Le rapport et le CSV portent NOT_ATTEMPTED_NO_VERIFIED_ECU_ADDRESS_MAP, sans ligne de lecture mémoire inventée. Les lectures VAT 0x20A3/0x4D04 et le PID SAE 0x52 restent séparés.
- Les fixtures synthétiques sont alignées : suppression des scénarios qui validaient artificiellement l'usage des offsets comme adresses ; ajout d'un contrat vérifiant l'absence de requête service 0x23 et l'indépendance du chemin boot-part. Contrat statique d'intégration mis à jour ; tests non exécutés.
- Fichiers étudiés : GmlanFlexFuelCandidateRead.kt, GmlanFlexFuelCandidateReadTest.kt, UdsClient.kt, ReadOnlyUdsDiagnostics.kt, ElmUdsPayloadTransport.kt, StnUdsPayloadTransport.kt, J2534BridgeTransport.kt, FlexFuelIdentityAuditPanel.kt, FlexFuelVatCandidateCsv.kt, ressources FR/EN et FLEXFUEL_BIN_HPTUNERS_QUALIFICATION.md.
- Fichiers modifiés : les fichiers ci-dessus et le présent journal ; suppression de E39CalibrationReadTrace.kt, qui n'a plus de rôle runtime distinct.
- Revue statique : l'acquisition VAT garde ses gardes de génération, identité, session et transport ; les branches de réponse pending/malformée, annulation et perte de lien restent inchangées pour les DID VAT ; le C0 reste encadré avant/après ; les exports gardent la provenance historique BIN sans VIN/session ; aucun état d'une tentative précédente n'est réattribué.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : poursuivre le raccordement des profils de lecture diagnostique qualifiés sans réutiliser les offsets BIN comme adresses ni confondre les identifiants VAT/GDS2 avec les paramètres HP Tuners.


## 2026-12-27 — complément de revue statique du lot service 0x23

- La revue du diff complet après publication a détecté trois défauts de cohérence dans le lot précédent : la fixture Wire avait perdu son échange DID après suppression du faux transport mémoire, le remplacement du bloc Compose conservait une accolade devenue inutile et la concaténation du champ qualification CSV avait perdu son opérateur de chaîne.
- Corrections apportées : restauration de la fixture exchange/observeRead pour VIN et DID VAT, suppression de l'accolade surnuméraire dans le panneau, rétablissement de la concaténation CSV. Le champ memoryReadDisposition a été déplacé en fin de Report pour préserver l'ordre des paramètres positionnels existants.
- Ces corrections ont été revues statiquement dans les quatre fichiers et dans le journal. Aucun test, build ou compilation n'a été exécuté ; aucune communication ECU ou écriture n'a eu lieu.


## 2026-12-27 — réalignement du contrat statique du panneau de paramètres FlexFuel

- La revue croisée du panneau `FlexFuelObdParameterStatusPanel` et de son contrat source `FlexFuelObdParameterStatusPanelTest` a révélé plusieurs assertions positives restées attachées à une ancienne version du panneau : ancien nom de variable de famille ECU, ancien accès à l'identité GMLAN, ancien contrôle du répondant et ancien parcours de liste des prérequis.
- Le panneau actuel utilise `reportedFamilyCandidate`, vérifie l'identité GMLAN via `identity.vin`, puis contrôle explicitement que le répondant est `0x7E8` et qu'il figure parmi les répondants physiques observés. Le test statique a été réaligné sur ces expressions réellement présentes, sans assouplir les conditions d'identité ni modifier le comportement de l'application.
- Revue statique effectuée : chaque assertion positive littérale du contrat correspond désormais au source courant du panneau ; les assertions négatives et les contrôles de ressources EN/FR sont conservés. Le test n'a pas été exécuté.
- Aucun changement du protocole, de l'acquisition ECU, du profil d'écriture ou des données FlexFuel. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase.
- Fichiers modifiés : `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanelTest.kt` et le présent journal.
- PR #139 reste sur `chore/unified-ci`, non fusionnée. Prochaine action : poursuivre le raccordement des profils de lecture diagnostique sans inférer de DID ou d'adresse ECU depuis les offsets BIN.


- Complément de revue après publication : la vérification du fichier de test lui-même a détecté un échappement de guillemet incorrect dans l'assertion du libellé de famille. La ligne a été corrigée ; les 29 assertions positives littérales du contrat sont de nouveau contrôlées contre le panneau source. Aucun test n'a été exécuté.


## 2026-12-27 — traçabilité du raccordement de l'identité UDS profilée

- Reprise effectuée sur `chore/unified-ci` et PR #139 ; journal relu avant intervention. La PR est toujours ouverte, brouillon et non fusionnée. Le commit `d2c7433b3d80f7c5cd8f3d2cb33be40407848379` existe et porte le dernier réalignement du contrat statique du panneau de paramètres.
- Revue du parcours identité → statut ciblé : `FlexFuelObdParameterStatusPanel` construit encore son `Evidence` depuis Mode 09/GMLAN, en laissant famille ECU, numéro matériel, Calibration ID et CVN explicitement absents. Le commentaire du panneau confirme qu'aucune capture `ProfiledUdsReadSession` complète ne lui est actuellement raccordée.
- `FlexFuelObdParameterPlan.evidenceFromProfiledUdsCapture(...)` existe déjà comme convertisseur strict, mais son résultat n'est pas consommé par le parcours ViewModel FlexFuel examiné. Il serait incorrect de remplir ces champs depuis le nom ECM Mode 09, l'OSID GMLAN ou une capture d'une autre session.
- Issue dédiée créée : #143 — https://github.com/Hellorheaven/CamaroDiag/issues/143. Elle décrit le producteur de capture à retrouver, le transport de l'empreinte immuable jusqu'au Workspace, les gardes de génération/contexte, l'invalidation, l'historique et les exports. Elle est liée au chantier #52 et à la PR #139.
- Fichiers étudiés : `GmlanFlexFuelCandidateRead.kt`, `GmlanReadOnlyIdentity.kt`, `UdsClient.kt`, `FlexFuelObdParameterPlan.kt`, `FlexFuelObdParameterStatusPanel.kt`, `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `FLEXFUEL_LFX2012_READ_ONLY_EN.md` et `FLEXFUEL_BIN_HPTUNERS_QUALIFICATION.md`.
- Les lectures VAT 0x20A3/0x4D04 restent distinctes du PID SAE 0x52 et des sept paramètres HP Tuners/BIN. Aucun service 0x23 ni offset BIN n'a été réintroduit. Les preuves BIN restent qualifiées au niveau fichier/calibration uniquement.
- Aucun changement de code fonctionnel dans cette reprise : l'implémentation est suspendue au raccordement de la source réelle `ProfiledUdsIdentityCapture`, qui n'est pas présente dans les parcours ViewModel inspectés. Ne pas fabriquer cette capture à partir de champs disparates.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : localiser le producteur réel de `ProfiledUdsIdentityCapture` et sa session de lecture profilée ; reprendre ensuite le raccordement bout en bout avec capture immuable et invalidation générationnelle. 


## 2026-12-27 — analyse des deux exports physiques de la console CAN

- Deux exports utilisateur examinés : capture récente JSON bornée et export chronologique texte. Ils concernent la console CAN passive, pas l'acquisition d'identité UDS profilée.
- Capture JSON : adaptateur Bluetooth identifié comme ELM327 v1.5 ; les commandes ATZ, ATH1 et ATSP 0 sont acceptées ; le PID 01 00 reçoit des réponses physiques sur 0x7EB et 0x7E8 ; ATDPN rapporte A6, puis la sélection du profil 6 (500 kbit/s, identifiants 11 bits) est vérifiée. Les commandes de préparation de la capture sont acceptées, mais ATMA renvoie immédiatement le caractère isolé « ? » sans prompt. L'archive brute échoue, la capture est incomplète et aucune trame RX n'est décodée.
- Conclusion bornée : le canal OBD physique et le profil CAN classique 6 sont opérationnels ; l'adaptateur refuse explicitement la commande de surveillance passive ATMA. Les données ne démontrent ni une panne du bus du véhicule, ni une absence de trafic CAN, ni une erreur de bitrate ou d'identifiants.
- L'export texte suivant indique que le canal OBD et les en-têtes restent disponibles, mais qu'aucun profil d'écoute n'est proposé et que la surveillance passive est refusée avant l'envoi d'une nouvelle commande. Cela correspond au verrou local de refus explicite conservé pour la durée de la connexion ; le code le réinitialise à la fermeture/déconnexion de l'adaptateur. Ce second export n'est donc pas une seconde tentative ATMA.
- Revue du code existant : BluetoothObdManager sélectionne ATMA pour un ELM et STM uniquement pour un adaptateur STN ; le détecteur traite le « ? » isolé sans attendre le prompt, marque le refus, arrête la lecture et restaure le profil OBD. Le refus désactive les profils d'écoute pour cette connexion sans désactiver les lectures OBD standard. Aucun remplacement par STM sur cet ELM n'est justifié.
- Aucun changement fonctionnel effectué : les traces confirment le comportement fail-closed déjà implémenté et ne justifient pas de contourner le refus de l'adaptateur. Une capture avec un adaptateur explicitement compatible avec la surveillance brute (par exemple STN prenant en charge STM) ou une interface CAN/J2534 adaptée serait nécessaire pour obtenir des trames passives.
- Aucun test, build, compilation, CI, communication ECU supplémentaire, écriture ECU, action Firebase, merge ou release.

## 2026-12-27 — comparaison des réponses Mode 09 entre inventaire et scan OBD

- Trois exports utilisateur examinés en détail : deux exports d'inventaire ECU espacés de 3,599 s et un export de scan OBD ultérieur ; un export de campagne de tests contient également le scan OBD associé. Les deux inventaires ont un contenu strictement identique hors horodatage d'export : ils ne constituent pas deux acquisitions indépendantes.
- Dans l'inventaire, la lecture physique Mode 09 PID 0A contient des trames complètes et réassemblées pour les deux répondants : 7E8 → ECM-EngineControl, 7EB → FPCM-FuelPumpCtrl. Le champ est complet, sans répondant non résolu ni valeur anonyme.
- Dans le scan OBD ultérieur et dans le scan embarqué à l'export de campagne, PID 0A contient les premières trames des deux répondants, mais les trames consécutives nécessaires au nom ECM 7E8 sont absentes des deux tentatives physiques. Le nom FPCM 7EB est complet ; 7E8 reste explicitement non résolu. Les journaux bruts et les tentatives sont conservés.
- Cette différence est dans les réponses physiques reçues, pas dans la projection : les deux acquisitions ont le même nombre de tentatives physiques bornées ; l'une a reçu les continuations ECM au second essai, l'autre non. Il serait incorrect de recopier le nom ECM de l'ancien inventaire dans le rapport du scan ultérieur ou de traiter la première trame comme un nom complet.
- Les PID 04 et 06 restent également partiels dans ces acquisitions : les fragments intercalés entre 7E8 et 7EB ne permettent pas d'attribuer les CAL ID ou le CVN ECM. Les trois CVN présents restent attribués au seul répondant 7EB.
- Revue du parcours logiciel : Obd2FeatureEngine.readIdentityField conserve les tentatives, réassemble les réponses physiques par CAN ID, refuse les sources incomplètes ou contradictoires et effectue une seule reprise bornée ; ObdScanViewModel.runFullObdScan publie uniquement le rapport de la génération/session courante ; ObdScanScreen affiche les sources et répondants non résolus ; ObdScanJsonExport préserve les preuves et tentatives ; ModulesViewModel.exportModuleInventory projette les champs depuis recordsByResponder sans fusionner les noms anonymes dans les répondants.
- Conclusion : aucune correction de parseur ou de provenance n'est justifiée par ces fichiers. Le comportement actuel est fail-closed et distingue correctement l'observation historique complète de l'acquisition courante incomplète. Aucun changement de code fonctionnel ni nouvelle acquisition ECU n'a été effectué.
- L'inventaire établit un nom ECM déclaré par Mode 09, pas une famille OEM vérifiée, un numéro matériel, un CAL ID ECM, un CVN ECM ou une capture UDS profilée. L'issue #143 reste donc ouverte ; aucune donnée disparate n'est injectée dans l'identité FlexFuel courante.
- Fichiers étudiés : Obd2FeatureEngine.kt, ObdScanViewModel.kt, ObdScanScreen.kt, ObdScanJsonExport.kt, ModulesViewModel.kt, CamaroDiagApp.kt, ObdIdentityMultiResponderTest.kt, ElmObdSessionProfile.kt, BluetoothObdManager.kt et les quatre exports utilisateur concernés.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.

## 2026-12-27 — revue statique complémentaire du raccordement d'identité FlexFuel (#143)

## Revue statique complémentaire — 27 décembre 2026

L'analyse du parcours confirme que le raccordement UDS prévu dans cette issue n'a pas encore de producteur applicatif exploitable :

- `ProfiledUdsReadSession.open(...)` exige, avant toute lecture, un `DocumentedUdsReadProfile` déjà complet : famille contrôleur, VIN vérifié, HW PN, OSID, CALID, CVN, endpoint CAN, allowlist de lecture et exactement six définitions DID d'identité. Ce contrat vérifie un profil déjà connu ; il ne découvre pas les DID ni les valeurs.
- `BluetoothObdManager.withSelectedProfiledUdsReadSession(...)` existe et conserve le mutex/epoch/restauration du transport, mais aucun appelant applicatif de ce parcours FlexFuel ni profil de production E39/E39A n'a été trouvé dans les fichiers de l'application examinés.
- Le chemin GM actuellement raccordé est distinct : `GmlanReadOnlyIdentity.readStable` relit deux fois VIN par identifiant `0x1A/0x90`, puis OSID via `0x1A/0xC1` ou `0x1A/0xC9`. Il établit une identité VIN/OSID stable sur la session ; il ne produit pas HW PN, CALID ou CVN et ne vérifie pas à lui seul la famille matérielle.
- Les lectures VAT `0x20A3` et `0x4D04` sont un troisième parcours, par requêtes de lecture `0x22`. Une réponse positive établit seulement l'observation de la réponse sur l'endpoint ; aucune sémantique complète de paramètre ni écriture n'en découle. Le PID SAE 09/52, les identifiants GDS2 et les offsets BIN restent des sources distinctes.
- Les exports physiques Mode 09 déjà journalisés confirment que PID 04/06 et parfois PID 0A sont incomplets ou non attribuables au 7E8 dans certaines acquisitions. Ils ne peuvent pas compléter les champs manquants de la session GMLAN.
- Les références Charm.li du LFX 2012 documentent l'architecture carburant (pompe électrique de réservoir, pompe haute pression mécanique, consigne basse pression ECM→FPCM sur GMLAN) ; elles ne définissent pas le service diagnostic FlexFuel ciblé.
- Le guide GM DPS décrit les archives de programmation et les fichiers Utility (en-tête 24 octets, instructions interpréteur de 16 octets, routines spécifiques). Les archives MEC Set-to-zero analysées sont des utilitaires de maintenance distincts ; elles ne constituent pas une définition de paramètre FlexFuel. Les tables GDS2 17160/17157/17423 et le filtre BCD restent des éléments de navigation/sélection documentaire, pas des DID ou services d'écriture.
- Les 24 instructions PowerPC et les correspondances HP Tuners↔offsets BIN restent des preuves d'analyse de calibration/fichier. Elles ne sont pas converties en adresses runtime ECU sans une table de correspondance démontrée.

Décision : ne pas raccorder artificiellement `ProfiledUdsIdentityCapture` au panneau et ne pas créer de profil E39/E39A à partir d'OSID seul. Le code actuel conserve séparément l'identité GMLAN, les observations VAT, Mode 09 et les preuves BIN. Le blocage exact est l'absence, dans les sources examinées, d'une définition documentaire OEM des DID d'identité et d'une route de découverte/lecture E39 correspondante ; l'API profilée actuelle est un validateur post-définition, non un mécanisme de découverte.

Aucun code fonctionnel modifié dans cette revue. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release. La suite logicielle possible reste la conception d'un profil de découverte strictement adossé à des identifiants GM effectivement documentés ; aucune requête supplémentaire ne sera envoyée sur véhicule pour combler cette lacune.


## 2026-12-27 — préserver le VIN physique indépendant dans l'export de campagne

- Analyse de l'export Functional Tests fourni : le contrôle `service:vin` avait reçu un VIN physique, mais l'export final exposait `vin=""` et `observedVin=null`, alors que le scan OBD embarqué conservait correctement `vin=null` parce que son PID Mode 09 02 était incomplet.
- Origine précise dans le code : `FunctionalTestsViewModel.runFunctionalTests` lit d'abord le VIN physique par `readVinForVerification()` et le publie dans `FunctionalTestContext.observedVin`. Ensuite, `FunctionalTestPlanner.combinedJ1979Results` appelle `j1979Results`, qui transmet systématiquement `report.vin` à `withObservedIdentity`. Lorsque le scan complet n'a pas de VIN complet, cette valeur nulle écrasait la preuve physique indépendante déjà enregistrée. L'export JSON lit ensuite le contexte écrasé pour ses champs de premier niveau.
- Correction dans `FunctionalTestPlanner.withObservedIdentity` : une nouvelle observation non nulle remplace toujours l'ancienne (et une contradiction reste visible), mais une valeur nulle signifie désormais « aucune nouvelle observation VIN », pas « invalider le VIN physique précédemment lu dans la même génération de connexion ». Le rapport OBD imbriqué conserve son propre VIN nul et ses détails Mode 09 incomplets ; les deux sources ne sont pas fusionnées.
- Revue du cycle de vie : le contexte est recréé au début de chaque campagne avec le VIN sélectionné, l'adaptateur et la génération de connexion. Les publications de VIN et du scan passent par les gardes de génération, de compte, de véhicule et de connexion ; une nouvelle campagne ne réutilise donc pas le contexte précédent. Une nouvelle valeur VIN contradictoire reste prioritaire et fait échouer la comparaison de profil.
- Revue des conséquences : l'interface et l'export principal conservent le VIN physique réellement observé ; le sous-rapport OBD reste explicitement incomplet. Les répondants/attributions Mode 09 ne gagnent aucune identité supplémentaire et aucun champ CALID/CVN n'est déduit.
- Régression statique ajoutée au contrat existant : VIN physique correspondant puis scan ultérieur sans VIN conserve la preuve ; VIN physique ultérieur contradictoire remplace la valeur et invalide la topologie OEM. Le test est ajouté mais **non exécuté**.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FunctionalTestSuite.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FunctionalTestSuiteTest.kt`, présent journal.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.


## 2026-12-27 — gel des déclencheurs automatiques de validation avant finalisation 2.1.2

- Revue des workflows présents sur `chore/unified-ci` : `.github/workflows/private-intake-validation.yml` déclenchait une suite de tests Node sur les pushes ciblant certains chemins de Knowledge ; `.github/workflows/pull-request-validation.yml` déclenchait la validation groupée lors des événements de PR dès que celle-ci n'était plus en brouillon.
- Ces déclencheurs automatiques étaient incompatibles avec la règle actuelle : aucun test, build, compilation ou CI avant la finalisation 2.1.2 et une demande explicite.
- Modifications : les deux workflows ne sont désormais déclenchables que par `workflow_dispatch`. Les workflows réutilisables `workflow_call` restent disponibles comme mécanismes internes de la validation groupée, sans déclencheur autonome.
- La validation groupée manuelle reste disponible pour le jalon autorisé ; aucun workflow, test, build ou compilation n'a été lancé pendant cette modification.
- Aucun changement Firebase, aucune communication ou écriture ECU, aucun merge ni release.
- Revue statique : contrôle des événements `on`, des conditions de jobs et des références `workflow_call` ; les étapes de validation restent inchangées et ne sont pas exécutées.
- Fichiers modifiés : `.github/workflows/private-intake-validation.yml`, `.github/workflows/pull-request-validation.yml` et le présent journal.
- Branche et PR vérifiées avant publication : `chore/unified-ci`, PR #139 ouverte/brouillon/non fusionnée, HEAD parent `513c9250e5a6833b3d874035205e22264245b3cb`.
- Suite : reprendre le lot logiciel fonctionnel 2.1.2 ; les validations restent différées jusqu'au jalon de finalisation et à la demande explicite.


## 2026-12-27 — provenance réelle du transport dans l'export d'identité GMLAN

- Revue du parcours `readGmlanIdentification()` → `CalibrationWorkspaceState` → `exportEcuIdentification()` : l'identité physique peut être acquise soit par le pont J2534, soit par la session OBD Bluetooth (ELM/STN), mais l'export étiquetait systématiquement toute identité GMLAN comme `GMLAN-1A-physical-J2534`. Pour une lecture Bluetooth, cette provenance était fausse.
- Correction : ajout d'un champ de provenance typé `GmlanIdentityTransport` au seul état d'identité courant. Le ViewModel mémorise le transport effectivement sélectionné au démarrage de la lecture et publie le transport avec l'identité dans la même mise à jour gardée par compte, véhicule, connexion et génération.
- L'export expose maintenant le transport réel (`BLUETOOTH_OBD` ou `J2534_BRIDGE`), une source GMLAN distincte, et la liste des sources présentes. Si une ancienne/partielle observation ne transporte pas cette métadonnée, elle est explicitement marquée `UNKNOWN_NOT_RECORDED` au lieu d'être attribuée arbitrairement à J2534.
- Cycle de vie revu : la provenance est effacée à l'invalidation GMLAN, au démarrage d'une nouvelle lecture d'identité et au démarrage d'une nouvelle acquisition Mode 09 qui invalide l'OSID courant ; l'échec d'une lecture efface également le transport avec l'identité. Le rapport VAT conserve sa propre provenance d'acquisition et n'est pas réétiqueté.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`, présent journal.
- Contrat statique ajouté pour les deux transports, l'export et les invalidations. Il n'a pas été exécuté. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Revue statique du lot : la provenance reste attachée à la même identité immutable ; aucun champ Mode 09, VIN, CALID, CVN, OSID ou endpoint d'une autre acquisition n'est emprunté. L'export conserve son format v1 et ajoute des champs JSON optionnels rétrocompatibles.
- Prochaine action : poursuivre le raccordement des observations d'identité partielles et des rapports VAT à leur provenance de session sans fabriquer de capture UDS complète ni de profil OEM E39/E39A.

## 2026-12-27 — conserver le pont J2534 après timeout d'observation pendant l'identité initiale

- Reprise sur la branche `chore/unified-ci`, HEAD vérifié `332ad0136349e12199afc391addbba3dd0fe1277`, PR #139 ouverte/brouillon/non fusionnée. Journal complet relu ; issues #142 et #143 relues.
- Revue du parcours complet : `CalibrationViewModel.readFlexFuelVatCandidates` → `BluetoothObdManager.readSelectedFlexFuelVatCandidates` → réservation `withSelectedUdsReadSession` → `GmlanFlexFuelCandidateRead.acquire` → `GmlanReadOnlyIdentity.readStable` → client UDS → transport J2534/TLS JSON-lines.
- Défaut précis : les timeouts d'observation J2534 non terminaux sont traités comme synchronisés lorsqu'ils surviennent pendant les lectures VAT ou boot-part, mais un timeout pendant le premier passage VIN/OSID survient avant la construction du rapport. Le catch générique du gestionnaire déconnectait alors le pont malgré l'enveloppe complète `observationTimeout` avec `sessionTerminated=false`.
- Correction : le gestionnaire propage désormais séparément `DiagnosticObservationTimeoutException` sans retirer l'epoch J2534. Le ViewModel marque la tentative interrompue, conserve les rapports précédents comme historiques, ne fabrique pas de rapport d'identité partiel et n'appelle pas le traitement de perte physique de connexion. Les timeouts coroutine après admission et les erreurs de transport/framing restent sur leurs chemins de retrait existants.
- Contrat statique ajouté à `FlexFuelSnapshotWiringTest` pour vérifier la branche typée côté gestionnaire et ViewModel, l'absence de déconnexion et l'absence de faux signal de perte de lien.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`, présent journal.
- Revue statique du cycle : timeout avant rapport (pas de nouvelle preuve), timeout avec enveloppe synchronisée (pont conservé), timeout coroutine après admission (retrait conservé), annulation de contexte (publication empêchée par génération), erreur socket/JSON/framing (retrait conservé), historique VAT précédent non réattribué à la nouvelle tentative.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release exécuté.
- Prochaine action : poursuivre la revue statique des chemins d'acquisition J2534/ELM/STN et des résultats partiels ; conserver les distinctions entre timeout synchronisé et réponse tardive potentiellement non corrélée.

- **Précision issue de la revue croisée après modification :** le chemin VIN/OSID initial de `GmlanReadOnlyIdentity.readStable` passe actuellement par `UdsClient.request` → `channel.exchange`. L'exception `DiagnosticObservationTimeoutException` n'est émise par le transport J2534 que sur les opérations `observeRead` et boot-part ; ces deux appels sont déjà interceptés dans `GmlanFlexFuelCandidateRead.acquire` et convertis en rapport partiel synchronisé. La branche typée ajoutée au gestionnaire/ViewModel est donc une garde défensive si le chemin d'acquisition évolue, et non la correction d'un timeout initial VIN/OSID reproductible dans le code actuel. Un timeout socket de l'échange initial reste un échec de transport et suit le retrait normal du pont. Aucun changement de cette sémantique n'est revendiqué.



## 2026-12-27 — provenance de session de l'acquisition VAT et correction de l'interface

- Revue du parcours complet de lecture : sélection du transport dans `BluetoothObdManager.readSelectedFlexFuelVatCandidates`, admission ELM/STN/J2534, génération de session transport, création des rapports de progression/final, état `CalibrationWorkspaceState`, panneau d'audit et export CSV.
- Défaut d'interface confirmé : les ressources EN/FR annonçaient encore « seven GM memory windows » / « sept fenêtres de lecture mémoire GM », alors que les lectures mémoire basées sur les offsets BIN ont été supprimées. Le texte est corrigé : seuls les DIDs VAT 20A3/4D04 sont lus ; le DID C0 est observé avant/après lorsqu'il est pris en charge ; aucune fenêtre mémoire de calibration BIN n'est lue.
- Le rapport VAT conserve maintenant, en plus de l'endpoint/protocole/horodatage déjà présents, la classe d'adaptateur sélectionnée (ELM compatible, STN ou pont J2534), l'identifiant matériel rapporté lorsqu'il existe, le type de liaison physique (Bluetooth classique, BLE, Wi-Fi, USB ou pont J2534), l'époque de session transport et l'heure de début d'acquisition. Les champs sont attachés à chaque rapport de progression et au rapport final dans la même génération de session.
- Le CSV expose une ligne `transport_provenance` dédiée et remplace l'affirmation `session_id=NOT_CAPTURED_IN_REPORT` par l'époque de session réellement capturée. L'export d'échec sans rapport indique explicitement que la session d'acquisition n'a pas été capturée, sans réattribuer l'endpoint de l'identité historique à une nouvelle tentative.
- Le panneau affiche l'adaptateur, la liaison et l'époque de session pour les preuves VAT conservées, y compris lorsqu'elles sont historiques.
- Aucun service, DID, adresse mémoire, protocole, comportement de lecture ou procédure d'écriture n'a été ajouté. Aucun service 0x23 n'est envoyé ; aucune écriture ECU ni opération Firebase.
- Fichiers modifiés : `GmlanFlexFuelCandidateRead.kt`, `BluetoothObdManager.kt`, `FlexFuelVatCandidateCsv.kt`, `FlexFuelIdentityAuditPanel.kt`, ressources EN/FR, `FlexFuelSnapshotWiringTest.kt`, présent journal.
- Revue statique : compatibilité des constructeurs `Report` préservée par des champs optionnels ajoutés en fin de data class ; provenance ajoutée par `copy` au point de sélection du transport ; les gardes d'époque et de génération existantes restent en place ; les preuves historiques restent marquées HISTORICAL ; les lignes BIN historiques restent sans VIN ni session. Contrats statiques ajoutés mais non exécutés.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Issues #142 et #143 inchangées : aucune adresse runtime ni capture UDS profilée OEM n'a été nouvellement qualifiée.
- Suite technique : revue croisée des chemins ELM/STN/J2534 et du cycle d'annulation/timeout avec cette provenance ajoutée ; conserver l'absence de session admise distincte d'une acquisition physique commencée.


- **Revue statique post-publication — export sans rapport :** le VIN, l'OSID et l'endpoint conservés depuis l'identité précédente sont désormais confinés à la ligne `identity_scope` marquée `IDENTITY_CONTEXT_ONLY`. Les lignes `schema`, `qualification_scope`, `acquisition` et `report` n'empruntent plus ces champs historiques pour décrire la tentative échouée. Le timestamp `acquisitionStartedAtEpochMillis` est maintenant fixé à l'entrée effective dans la session physique, après admission du mutex ; un timeout en attente ne peut donc pas être présenté comme une acquisition physique commencée.
- Contrat statique ajouté pour l'isolation des champs historiques et l'ordre admission/horodatage ; non exécuté. Aucun test, build, compilation, CI ou accès ECU.


- **Revue statique des contrats UI FR/EN :** trois contrats de `FlexFuelSnapshotWiringTest` cherchaient encore les traductions directement dans le fichier Compose alors que les libellés ont été externalisés dans les ressources Android. Ils vérifient désormais les références de ressources dans le panneau et les textes dans les fichiers EN/FR. Le contrat « transport déconnecté » est rattaché au seul chemin `UNRESOLVED_RESPONSE` où le gestionnaire retire effectivement un rapport non synchronisé ; le timeout synchronisé reste traité comme interruption sans retrait. Aucun test n'a été exécuté.


## 2026-12-27 — lier les rapports VAT aux générations de connexion et d'acquisition (#143)

- Revue du parcours complet : admission physique Mode 09/GMLAN → `CalibrationViewModel.readFlexFuelVatCandidates` → `BluetoothObdManager.readSelectedFlexFuelVatCandidates` → `GmlanFlexFuelCandidateRead.Report` → exports CSV du panneau identité.
- Le rapport conservait déjà l'adaptateur, son identifiant matériel lorsqu'il existe, le transport physique, l'epoch du transport et l'heure de début. Il manquait les deux générations applicatives qui permettent de relier sans ambiguïté une observation à la connexion et à l'acquisition qui l'ont produite.
- Ajout des champs `connectionGeneration` et `acquisitionGeneration` au rapport, renseignés par le ViewModel et propagés à chaque snapshot de progression et au rapport final. Les rapports historiques conservent leurs propres valeurs ; aucune génération courante n'est substituée à un rapport antérieur.
- L'état conserve également ces deux générations pour un échec survenu avant la publication du premier rapport. L'export « sans rapport » les indique comme contexte applicatif uniquement et précise que l'epoch, l'adaptateur et la session physique ne sont pas capturés ; aucune provenance physique n'est inventée.
- La perte de transport conserve le contexte de l'échec après invalidation de l'identité courante. Les invalidations normales (nouvelle identité, changement de connexion ou perte de licence) effacent les générations de tentative courante.
- Les champs de l'état ont été ajoutés en fin de constructeur CalibrationWorkspaceState et ceux du rapport en fin de constructeur Report afin de préserver les appels positionnels existants. L'ancienne signature du gestionnaire reste disponible ; un overload ajoute les générations sans casser les appelants historiques.
- Fichiers modifiés : diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt, communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt, app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt, app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt, app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt, app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt, app/src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt, app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt, docs/FLEXFUEL_LFX2012_READ_ONLY_FR.md, docs/FLEXFUEL_LFX2012_READ_ONLY_EN.md et le présent journal.
- Contrat statique ajouté ; non exécuté. Revue statique du cycle : progression, rapport final, réponse incomplète, timeout J2534 sans rapport, annulation, perte de transport, export historique et export sans rapport. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- PR #139 reste ouverte/brouillon/non fusionnée.

- **Revue statique post-publication — export d'échec sans rapport :** correction de la ligne `transport_provenance` pour qu'elle n'emprunte ni le VIN/OSID historique ni le CAN ID de l'identité précédente. Seules les générations applicatives de la tentative sont exportées ; la ligne `identity_scope` reste la seule à porter l'ancienne identité, explicitement marquée `IDENTITY_CONTEXT_ONLY`. Contrat statique renforcé, non exécuté. Aucun test, build, compilation, CI ou accès ECU.

## 2026-12-27 — conserver l'epoch de transport de bout en bout pour l'acquisition VAT

- Revue du parcours complet de réservation UDS : readSelectedFlexFuelVatCandidates capturait un epoch de transport puis validait cet epoch avant d'appeler withSelectedUdsReadSession, qui en capturait un second indépendamment.
- Défaut de concurrence identifié : si une reconnexion remplaçait l'adaptateur entre ces deux captures, le travail FlexFuel obsolète pouvait entrer dans la session du nouvel epoch. Son garde initial rejetait ensuite l'ancien contexte, mais le chemin d'annulation du wrapper interne pouvait retirer le nouvel epoch, donc la connexion de remplacement.
- Correction regroupée dans BluetoothObdManager : extraction de withSelectedUdsReadSessionAtEpoch(...). L'API générale conserve son comportement en capturant son epoch puis en déléguant ; l'acquisition FlexFuel transmet désormais explicitement l'epoch qu'elle a capturé avant son garde. La sélection J2534/STN/ELM, l'attente du mutex, les chemins d'annulation et les retraits conditionnels utilisent ainsi le même epoch de bout en bout. Une opération obsolète ne peut plus adopter ni fermer une connexion de remplacement.
- Revue statique du cycle : reconnexion avant admission (refus sur epoch obsolète, sans toucher au nouveau lien), attente du mutex (epoch conservé et timeout non destructif avant admission), annulation après admission (retrait conditionnel de l'ancien epoch), restauration ELM/STN et erreurs J2534 (chemins existants conservés), publication des rapports (gardes de contexte et générations inchangés).
- Contrat statique ajouté dans FlexFuelSnapshotWiringTest.kt pour vérifier que l'acquisition FlexFuel transmet l'epoch initial aux trois transports et que le helper ne le recapture pas. La signature source est recherchée avec des échappements Kotlin correspondant aux sauts de ligne réels. Contrat ajouté mais non exécuté.
- Fichiers modifiés : communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt, app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt, présent journal.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot unique sur chore/unified-ci, PR #139 ; le HEAD parent était 0b8344caa3be82d9a4c12c92fc8249e954e3cd30. La PR reste ouverte/brouillon/non fusionnée.
- Suite technique : poursuivre la revue statique des chemins de fin de session et d'invalidation pour vérifier que les rapports VAT partiels/historiques restent rattachés au même epoch sans être republiés après invalidation.


## 2026-12-27 — préserver les générations des tentatives VAT lors du retrait d'adaptateur

- Revue croisée de `ConnectionViewModel.markAdapterDisconnected` avec `CalibrationViewModel.invalidateGmlanIdentity`, `MainViewModel.reportConnectionLoss`, les chemins de retrait VAT dédiés et `FlexFuelIdentityAuditPanel`.
- Défaut confirmé : le retrait d'adaptateur sauvegardait le rapport VAT, l'identité de contexte et l'état d'échec avant d'appeler `clearVehicleEvidence`, mais ne sauvegardait pas `flexFuelVatAttemptConnectionGeneration` ni `flexFuelVatAttemptAcquisitionGeneration`. L'invalidation les mettait à null. Pour une tentative interrompue avant le premier rapport de progression, l'export « sans rapport » perdait donc les deux identifiants applicatifs de la tentative, alors qu'ils étaient capturés à son démarrage.
- Correction : capture des deux générations avant invalidation et restauration avec les éléments VAT historiques après le nettoyage de l'adaptateur. Le statut d'échec est également conservé lorsqu'il n'existe pas de rapport ni d'identité de contexte ; aucune identité ou provenance physique n'est fabriquée. Les générations restent nulles lors des invalidations de contexte (compte, profil, VIN/véhicule ou identité), car ces parcours ne restaurent pas l'historique VAT.
- Le rapport physique publié garde ses propres générations internes ; les deux champs restaurés concernent uniquement le contexte applicatif d'une tentative sans rapport. Ils ne sont jamais présentés comme une connexion active ou une session transport.
- Contrat statique ajouté à `FlexFuelSnapshotWiringTest.kt` : vérifie la capture/restauration dans le chemin de déconnexion et la remise à null lors d'une invalidation réelle. Contrat ajouté mais **non exécuté**.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`, présent journal.
- Revue statique du lot : retrait adaptateur simple, interruption VAT avant rapport, rapport partiel déjà publié, rapport complet conservé en historique, invalidation de compte/profil/véhicule, et absence de rapport sans identité de contexte. Les chemins de perte de transport de `MainViewModel` qui restaurent déjà ces générations restent inchangés.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : corrections liées regroupées sur `chore/unified-ci`, PR #139 ; aucune branche nouvelle. La PR reste ouverte/brouillon/non fusionnée.
- Suite technique : poursuivre la revue statique des rapports VAT partiels, des exports d'échec et des métadonnées historiques après reconnexion, puis corriger tout autre défaut concret du cycle.


- **Revue statique post-publication du lot :** vérification du constructeur `state.copy` et de la branche de restauration VAT dans `ConnectionViewModel`. Une ponctuation manquante dans la liste des arguments nommés a été repérée à la lecture de la source et corrigée immédiatement dans `f10100487f52bc7fb0be61d922baef668dc1f4be`. Ce contrôle est une inspection de source uniquement ; aucun compilateur, test ou build n'a été lancé.


## 2026-12-27 — distinguer un rapport VAT historique d'une tentative sans rapport

- Revue du parcours d'export après déconnexion : `ConnectionViewModel` et `MainViewModel` marquent à juste titre comme historiques les rapports d'une ancienne connexion. Le panneau interprétait toutefois `flexFuelVatReadFromLatestAttempt=false` comme la preuve qu'une nouvelle tentative n'avait produit aucun rapport.
- Défaut observé dans le flux d'état : lorsqu'un rapport partiel était le résultat de la dernière tentative puis que l'adaptateur était déconnecté après la fin de la coroutine, le panneau pouvait proposer un second export `NO_REPORT` pour la même tentative. Le CSV pouvait également classer ce rapport comme `LATEST_ATTEMPT_FAILED_PRIOR_REPORT_RETAINED`, alors que son acquisitionGeneration correspondait exactement à celle de la tentative concernée.
- Correction UI : calcul de `latestVatAttemptHasReport` par comparaison du VIN affiché et de `report.acquisitionGeneration` avec `flexFuelVatAttemptAcquisitionGeneration`. L'export « sans rapport » n'est proposé que si le rapport visible ne correspond réellement pas à la dernière tentative.
- Correction CSV : `encode` reçoit la génération d'acquisition de la dernière tentative, distingue `LATEST_ATTEMPT_REPORT_RETAINED_AS_HISTORICAL` de `LATEST_ATTEMPT_FAILED_PRIOR_REPORT_RETAINED`, et exporte les deux générations ainsi que le résultat de leur comparaison. Les métadonnées physiques du rapport ne sont pas remplacées.
- Contrat statique ajouté à `FlexFuelSnapshotWiringTest.kt` pour le garde UI, les trois actions d'export et la classification CSV. Contrat ajouté mais **non exécuté**.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`, présent journal.
- Revue statique : tentative interrompue avant rapport (ancienne génération), rapport partiel de la tentative courante devenu historique après déconnexion, nouvelle tentative sans rapport avec conservation d'un ancien rapport, rapport courant non déconnecté. Aucune identité, mesure éthanol ou sémantique OEM n'est déduite.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot cohérent sur `chore/unified-ci`, PR #139 ; aucune branche nouvelle. La PR reste ouverte/brouillon/non fusionnée.
- Suite technique : continuer la revue des invalidations et de l'export des rapports partiels sans fusionner les sessions ni emprunter des métadonnées d'une acquisition antérieure.


## 2026-12-27 — préserver la provenance VAT pendant une transition de connexion

- Revue croisée de `ConnectionViewModel.nextConnectionGeneration()`, `CalibrationViewModel.invalidateGmlanIdentity()`, `markAdapterDisconnected()`, des exports VAT et du contrat statique `FlexFuelSnapshotWiringTest`.
- Défaut confirmé : une transition d'adaptateur (connexion, déconnexion sélectionnée ou sélection du simulateur) sauvegardait le rapport VAT VIN-scopé, puis appelait `invalidateGmlanIdentity()`, qui remettait à `null` les générations de tentative. La copie d'état de `nextConnectionGeneration()` restaurait le rapport mais pas `flexFuelVatAttemptConnectionGeneration` ni `flexFuelVatAttemptAcquisitionGeneration`. L'export suivant perdait donc le lien applicatif entre le rapport historique et sa tentative d'origine ; le correctif précédent du seul chemin `markAdapterDisconnected()` ne couvrait pas cette frontière de génération.
- Correction : capture des deux générations avant invalidation et restauration explicite dans la même transition d'état que le rapport, sans les présenter comme une connexion ou session physique active. Les transitions explicites de véhicule/VIN continuent d'utiliser leurs invalidations propres et ne récupèrent pas ces générations historiques.
- Contrat statique étendu dans `FlexFuelSnapshotWiringTest.kt` pour contrôler la capture avant invalidation et la restauration dans `nextConnectionGeneration()`, en plus du contrat de déconnexion simple.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt`, `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`, présent journal.
- Revue statique : transition de génération avant connexion, déconnexion sélectionnée, remplacement d'adaptateur et simulateur ; séparation maintenue entre rapport historique, identité live et provenance de tentative. Contrat ajouté mais **non exécuté**. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot unique sur `chore/unified-ci`, PR #139 ; aucune branche nouvelle. La PR reste ouverte/brouillon/non fusionnée.
- Suite technique : poursuivre la revue statique des invalidations explicites de véhicule/VIN, compte, profil et licence pour confirmer qu'elles effacent bien les générations et les rapports courants sans réimporter de contexte historique.


## 2026-12-27 — exporter une tentative VAT sans identité GMLAN

- Reprise sur le HEAD réel 8629e629a1e994f981aac889d116842df0618fad, PR #139 ouverte en brouillon et non fusionnée ; les deux seules branches du dépôt restent main et chore/unified-ci.
- Défaut traité : l'export d'échec sans rapport dépendait d'une identité GMLAN conservée. Une tentative échouant avant toute observation, sans identité disponible, n'avait donc aucun export malgré la présence de ses générations applicatives.
- Ajout d'un FlexFuelVatAttemptContext capturé au démarrage : VIN du véhicule sélectionné, année-modèle, code moteur, horodatage applicatif, génération de connexion et génération d'acquisition. Il est explicitement distinct de GmlanIdentityEvidence.
- Le CSV d'échec utilise désormais un schéma v2 et ajoute une ligne attempt_vehicle_context. Sans identité GMLAN, les champs VIN/OSID/répondant ECU sont exportés comme NOT_OBSERVED. Une identité disponible avant le démarrage reste une ligne séparée GMLAN_IDENTITY_CONTEXT_AT_ATTEMPT_START, sans être attribuée à la tentative. Les champs adaptateur/transport/protocole/endpoint/epoch restent NOT_CAPTURED_NO_REPORT.
- Le panneau rend l'export disponible dès lors que le contexte de tentative appartient au VIN sélectionné ; il n'exige plus une identité GMLAN. Le nom de fichier et le sujet de partage indiquent identity-unresolved si l'OSID n'est pas disponible.
- Les transitions de connexion et déconnexions conservent le contexte de tentative avec les générations VAT déjà préservées. La perte de transport le restaure également même sans rapport ni identité. Les invalidations de compte/profil/licence/véhicule passent par le nettoyage existant et effacent le contexte ; une nouvelle acquisition remplace le contexte précédent.
- Fichiers modifiés : CalibrationWorkspaceScreen.kt, CalibrationViewModel.kt, ConnectionViewModel.kt, MainViewModel.kt, FlexFuelVatCandidateCsv.kt, FlexFuelIdentityAuditPanel.kt, ressources FR/EN de l'audit, FlexFuelSnapshotWiringTest.kt, documentations FlexFuel FR/EN et présent journal.
- Revue statique du lot : la capture du contexte est effectuée avant le lancement de la coroutine ; les gardes de génération protègent les publications VAT ; les transitions de connexion et pertes de transport restaurent le contexte avec les générations ; les invalidations de compte/profil/licence/véhicule passent par le nettoyage qui l'efface. L'interface n'autorise l'export que pour le VIN sélectionné correspondant au contexte capturé. Le CSV distingue le VIN du profil sélectionné d'une identité GMLAN observée, et laisse les métadonnées physiques non capturées explicitement inconnues. Contrats statiques ajoutés mais non exécutés.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Issues #142 et #143 inchangées : aucune adresse mémoire ECU ni capture UDS profilée OEM n'a été nouvellement qualifiée.
- Publication : revue statique terminée ; lot prêt à être publié sur chore/unified-ci.


- **Contrôle statique post-publication :** l'inspection de la ligne BOM du nouvel export a détecté un échappement de caractère trop doublé dans le littéral Kotlin. Correction du littéral vers un caractère BOM unique dans le CSV ; aucune compilation ni aucun test n'a été lancé.


- **Publication effective du lot sans identité GMLAN :** commit de fonctionnalité `c8182a82de544a842cda148514c7d682fb9b8d1f` ; correction du littéral BOM CSV `b85721a894a778ece7ea92964be10efeb02f80fe`. Les changements et le présent journal sont publiés dans la PR #139, toujours ouverte, en brouillon et non fusionnée. Aucun test, build, compilation, CI ou validation physique exécuté.

## 28 décembre 2026 — visibilité des champs Mode 09 sans répondant exploitable

- Reprise après le lot d'export VAT sans identité GMLAN. Le lot était déjà présent et publié (c8182a82, b85721a8, puis entrée de journal 20eef445) : aucun doublon ni nouvelle implémentation du contexte de tentative.
- Revue statique du cycle de vie VAT : CalibrationViewModel.kt, ConnectionViewModel.kt, MainViewModel.kt, CalibrationWorkspaceScreen.kt, FlexFuelIdentityAuditPanel.kt, FlexFuelVatCandidateCsv.kt et FlexFuelSnapshotWiringTest.kt. Les rapports partiels restent associés à leurs générations ; les rapports conservés après déconnexion sont distingués d'une nouvelle acquisition par acquisitionGeneration. Aucun défaut démontré dans ce parcours ; aucune modification VAT supplémentaire.
- Revue du chemin Mode 09 : Obd2FeatureEngine.kt, ObdNumberedIdentityFrames.kt, ObdScanScreen.kt, ObdScanJsonExport.kt et ObdScanOperatingContextExportTest.kt. L'assemblage physique est regroupé par répondant, les séquences ISO-TP ne sont pas jointes entre tentatives et les répondants incomplets restent non résolus. Les exports JSON conservent les répondants, les états incomplets et les tentatives brutes.
- Défaut UI identifié : lorsque la map mode09IdentityEvidence n'était pas vide à cause d'un autre InfoType, un champ interrogé sans enregistrement décodable et sans répondant connu n'avait aucune ligne visible. La branche d'affichage par répondant ne pouvait pas l'afficher et le fallback historique n'était utilisé que si toute la map était vide.
- Correction : ObdScanScreen.kt affiche maintenant un état propre à chaque champ interrogé sans donnée décodable ni répondant/headerless connu. physicalAttributionIncomplete=true affiche que l'enregistrement n'a pas pu être attribué et que les échanges bruts restent dans l'export ; sinon l'écran indique qu'aucun enregistrement exploitable n'a été retourné. Les champs qui possèdent déjà des valeurs, des répondants non résolus ou des valeurs headerless gardent leur affichage existant.
- Ressources ajoutées dans app/src/main/res/values/strings.xml et app/src/main/res/values-fr/strings.xml. Aucun champ d'identité, aucune attribution CAN, aucun contenu d'export et aucune règle de décodage n'ont été modifiés.
- Revue statique post-publication : insertion placée dans la carte d'identification, après l'affichage par répondant et avant le bloc headerless ; les deux identifiants de ressources sont présents dans les fichiers anglais et français ; les statuts ambre/gris suivent le booléen de provenance existant. Aucun test ni build exécuté.
- Commits publiés sur chore/unified-ci : a6e4b427 (affichage), b0d0f113 (ressources anglaises), ef154ca4 (ressources françaises). PR #139 conservée ouverte en brouillon, sans fusion.
- Non réalisés : tests, build, compilation, CI, communication ECU, écriture ECU, action Firebase, modification des issues #142/#143, merge ou release.
- Suite technique immédiate : poursuivre la revue statique des champs Mode 09 sur le parcours applicatif complet et de leur présentation exportée, puis reprendre le raccordement UDS profilé uniquement à partir d'une capture réellement produite ; aucun DID/profil E39/E39A ne sera inventé.


## 2026-12-28 — visibilité des tentatives d'identification Mode 09 dans OBD Scan

- Revue du parcours existant : Obd2FeatureEngine conserve les échanges indépendants dans ObdMode09IdentityEvidence.rawAttempts en ordre d'acquisition ; ObdScanJsonExport exporte déjà cette liste par type d'information ; ObdScanScreen affichait les valeurs décodées, les répondants et les états incomplets, mais pas les tentatives brutes regroupées par champ.
- Modification de ObdScanScreen.kt : affichage de chaque tentative brute pour VIN (0x02), CAL ID (0x04), CVN (0x06) et nom ECU (0x0A), sous le champ correspondant. L'ordre de la liste est conservé et les tentatives ne sont ni concaténées ni fusionnées. Chaque réponse est limitée à 1 024 caractères dans l'interface, avec une ellipse visible si elle est plus longue ; le modèle et l'export JSON restent inchangés et conservent la réponse complète.
- Aucun changement de décodage, d'attribution physique, d'identité agrégée, de provenance, de statut OEM ou de transport. Aucune nouvelle requête ECU ; le rendu consomme exclusivement les preuves déjà présentes dans le rapport.
- Fichier modifié : app/src/main/java/com/camarodiag/gen5/ui/ObdScanScreen.kt. Journal mis à jour.
- Revue statique : contrôle du point d'insertion dans la carte Identification véhicule / ECU ; lecture de rawAttempts uniquement depuis mode09IdentityEvidence[type] ; parcours forEachIndexed sans tri ; affichage borné à 1 024 caractères ; l'export ObdScanJsonExport conserve déjà JSONArray(evidence.rawAttempts). Aucun test, build, compilation ou CI exécuté.
- Publication : commit 2aea2d1a370a853150a7fe8925d68a0734847a66 sur chore/unified-ci, PR #139. Aucun nouveau branchement, aucune fusion, aucun changement de version.
- Aucun accès ECU, écriture ECU, action Firebase, merge ou release.
- Issues #142 et #143 inchangées : aucune adresse mémoire ECU, DID, profil E39/E39A ou capture UDS OEM de production nouvellement qualifiée.
- Suite technique : poursuivre la revue statique du parcours d'identité UDS profilée et de ses producteurs réels, sans créer de profil OEM artificiel ni exposer une capture non produite par une session physique admissible.


## 2026-12-28 — revue des producteurs UDS profilés et du parcours Mode 09

- Reprise vérifiée sur `chore/unified-ci`, HEAD `634c1122f86b5d72770c15408022e1a0354bb8d7`, PR #139 ouverte en brouillon et non fusionnée ; les seules branches restent `main` et `chore/unified-ci`. Issues #142 et #143 ouvertes.
- Revue du producteur UDS : `ReadOnlyUdsDiagnostics.kt`, `BluetoothObdManager.kt`, `ProfiledUdsModuleInventory.kt`, `CamaroModuleDtcScanner.kt`, `FlexFuelObdParameterPlan.kt`, `FlexFuelObdParameterStatusPanel.kt`, `CalibrationViewModel.kt` et `MainViewModel.kt`.
- Confirmation du contrat : `ProfiledUdsReadSession.open` exige un `DocumentedUdsReadProfile` complet et validé avant les lectures d'identité ; la session lit les six champs déclarés puis vérifie leur égalité exacte au profil. `ProfiledUdsIdentityCapture` conserve le profil, l'endpoint, les valeurs décodées et une copie défensive des octets bruts.
- Le gestionnaire expose déjà `withSelectedProfiledUdsReadSession` et `scanSelectedProfiledUdsModules`. Le second retourne une capture par `ProfiledUdsModuleInventory.Result.identityCapture`. Ces API sont des producteurs génériques conditionnés par des profils fournis par l'appelant ; elles ne découvrent pas les DIDs et ne créent pas un profil constructeur.
- Aucun appelant applicatif FlexFuel de ces API, aucun constructeur de profil E39/E39A de production et aucune source OEM des six DID d'identité n'ont été trouvés dans les parcours applicatifs et les sources de production examinés. Les constructions de profils retrouvées dans les résultats de recherche sont des fixtures de test. L'issue #143 documente déjà ce blocage ; aucun commentaire redondant n'a été ajouté.
- Le panneau FlexFuel conserve donc volontairement la famille candidate Mode 09 distincte de la famille qualifiée, l'OSID GMLAN uniquement lorsqu'il est attribué au 7E8 et corroboré par le VIN physique, et les champs HW PN/CALID/CVN à null. `evidenceFromProfiledUdsCapture` exige une capture unique, physique, ECM 7E0→7E8, VIN concordant et famille E39/E39A ; aucun raccordement partiel artificiel n'a été ajouté.
- Revue ciblée de `FlexFuelObdParameterTransaction` et `FlexFuelWriteSandbox` : le moteur transactionnel reste générique, les définitions de production sont absentes (`qualifiedEditorNumbers` vide), le banc est uniquement en mémoire et ne possède aucun accès transport/ECU. Aucune commande d'écriture n'est activée par cette revue.
- Revue statique Mode 09 : `ObdNumberedIdentityFrames.parsePhysicalByResponder` reconstitue les trames ISO-TP séparément par répondant et rejette les lignes non attribuables ; `readIdentityField` conserve les tentatives dans l'ordre d'acquisition, ne concatène pas les fragments entre requêtes et n'adopte une reprise que si elle apporte des répondants complets supplémentaires sans remplacer les valeurs déjà établies. Les répondants incomplets restent non résolus. `ObdScanJsonExport` conserve `rawAttempts` et `ObdScanScreen` les affiche par champ avec une limite de rendu ; aucun défaut concret supplémentaire n'a été démontré.
- Fichiers également relus pour ce contrôle : `Obd2FeatureEngine.kt`, `ObdNumberedIdentityFrames.kt`, `ObdScanJsonExport.kt`, `ObdScanScreen.kt`, `ObdScanViewModel.kt` et `ObdScanOperatingContextExportTest.kt`.
- Aucune modification fonctionnelle nécessaire issue de cette revue ; journal seul mis à jour pour conserver les résultats et éviter de répéter ces investigations. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action technique : reprendre le lot logiciel FlexFuel qui ne dépend pas d'un profil OEM absent, en auditant le parcours complet des archives BIN et des reçus de sauvegarde/restauration afin de préserver la séparation entre fichier de calibration offline et sauvegarde physique d'un paramètre ECU.


## 2026-12-28 — revue des archives, des sauvegardes et du banc d'écriture

- Revue du parcours d'archives : `FlexFuelArchiveStore.kt`, `FlexFuelArchivePanel.kt`, `FlexFuelComparisonReceipt.kt`, `FlexFuelRecoveryReceipt.kt`, `E39FlexFuelBinaryEvidence.kt`, `FlexFuelOfflinePatchReview.kt`, `CalibrationViewModel.kt` et `MainViewModel.kt`.
- Les BIN bruts et images principales extraites de PHZ restent des fichiers locaux identifiés par SHA-256 et provenance d'import. Les comparaisons portent sur des offsets de fichiers et leurs reçus déclarent explicitement l'absence de vérification d'identité physique, checksum ECU, activation et autorisation de programmation.
- La corrélation avec une sauvegarde physique ECU est un rapprochement offline à adresse/zone déclarée. L'interface affiche explicitement « aucune restauration » ; les reçus conservent les indicateurs de restauration/programmation à faux. Ce parcours n'est pas une fonction de flash ou de restauration.
- Vérification du cycle de purge compte : `MainViewModel.onAccountDeleted` invalide le contexte actif et annule le job d'archive avant la purge ; `FlexFuelArchiveStore.deleteOwner` est déjà annotée `@Synchronized`, comme les opérations de mutation/lecture vérifiée. Le soupçon initial de course sur cette méthode est infirmé par le code ; aucun correctif ni test artificiel n'a été ajouté.
- `FlexFuelParameterPrivateBackup.persist` est distinct de l'archive BIN : il enregistre uniquement la valeur originale d'un paramètre, son identité complète, ses DID/service, la référence de preuve et son SHA-256 dans un fichier local atomiquement publié. Ce n'est pas une image ECM. Aucun chargeur de restauration ni implémentation de production de `FlexFuelObdParameterTransaction.PhysicalSession` n'a été trouvé ; les définitions de paramètres de production restent absentes et `qualifiedEditorNumbers` reste vide. Aucune écriture ciblée n'est donc raccordée.
- Revue du banc Tests fonctionnels : le bouton dédié appelle `MainViewModel.runFirstWriteBench` puis `FirstWriteLoopbackBench.run`, sur `OwnerObdSimulator(0)` via serveur TCP loopback et DID RAM fictif `F200`. Il effectue lecture, écriture volatile, relecture, restauration et vérification. Il ne charge pas le firmware d'un émulateur externe et ne constitue pas un essai sur firmware utilisateur.
- Issue #141 mise à jour avec ce chemin Android exact et le blocage externe restant : modèle/version de l'émulateur, interface documentée, transport/protocole de chargement, firmware cible et zone de test avec lecture/restauration indépendantes. L'issue reste ouverte ; aucune nouvelle issue en doublon.
- Revue de l'approche firmware complet : `EcuBenchExpertPlan` indique explicitement qu'aucun driver matériel ni routine de programmation n'est enregistré ; `DoIpMemoryBackup` et `EcuBackupManifest` décrivent des acquisitions de mémoire bornées/read-only et ne certifient pas la provenance matérielle ni la restaurabilité ; `Lfx2012ProgrammingAudit` est une checklist avant/après sans action active ; `Lfx2012FlexFuelPreflight` conserve toujours `WRITE_NOT_VALIDATED`. Les cartes ROM/package de `FirmwareRomInspectionCard` et `FirmwarePackageInspectionCard` concernent le firmware du boîtier CamaroDiag ESP32-S3, pas le firmware de l'ECM véhicule. L'approche B ECU reste donc distincte et non opérationnelle ; aucun bouton de flash ECU n'a été activé.
- Point de conformité existant laissé intact : `FirmwareUpdatesViewModel.firstInstallConnectorFirmware` appelle la fonction Firebase `checkConnectorFirstInstallOwner` pour l'installation initiale du firmware du boîtier. Ce n'est pas un appel de licence. Aucun appel ni changement Firebase n'a été effectué ; une décision explicite est nécessaire avant toute modification de ce service, conformément à la règle Firebase du projet.
- Aucun changement fonctionnel de code dans cette revue. Aucun test, build, compilation, CI, communication ECU, écriture physique, flash, action Firebase ou merge.
- Prochaine action : poursuivre le raccordement FlexFuel logiciel qui peut être finalisé sans profil OEM, en reprenant les actions expert de la page Calibration et leurs prévisualisations/exportations, sans les confondre avec une programmation ECU active.


## 2026-12-28 — correction du cycle de vie des prévisualisations d'écriture partielle

- Parcours complet vérifié : bouton `CalibrationWorkspaceScreen.onPreviewPartialWrite` → `CamaroDiagApp` → `MainViewModel.previewPartialCalibrationWrite` → `CalibrationViewModel.previewPartialCalibrationWrite` → `EcuPartialWritePlanner.preview`. Cette action ne programme rien : elle calcule uniquement les secteurs d'effacement impactés à partir de deux BIN locaux et d'une géométrie saisie par l'utilisateur, toujours non vérifiée.
- Défaut démontré : les appels pouvaient s'exécuter en parallèle ; l'ancien calcul pouvait publier son résultat ou son erreur après une demande plus récente. Le snapshot des fichiers était également lu à l'intérieur de la coroutine IO, après le clic, et non au déclenchement de la demande.
- Correction : capture du véhicule, de la génération d'import, des chemins/format du workspace et de la génération de demande avant lancement ; annulation du calcul précédent ; publication et erreur conditionnées par le même jeton, le compte/licence, le véhicule et les chemins de fichiers ; comparaison-and-set pour empêcher l'écrasement d'un état plus récent. Les tableaux d'octets et secteurs temporaires continuent d'être effacés dans `finally`.
- Contrat statique ajouté à `CalibrationWorkspaceNavigationTest.kt` pour la capture avant lancement, le jeton de dernière demande, les gardes de contexte et le maintien de `mapVerifiedForTargetEcu = false`. Test non exécuté.
- Aucun service de lecture/écriture ECU ajouté ; aucune autorisation de programmation déduite de cette prévisualisation.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/test/java/com/camarodiag/gen5/ui/CalibrationWorkspaceNavigationTest.kt`, présent journal.
- Revue statique du lot effectuée sur les transitions compte, véhicule, import BIN, import comparaison, édition de table et suppression du workspace. Aucune publication tardive ne peut survivre aux gardes compte/véhicule/génération/chemins ; une nouvelle demande invalide immédiatement la précédente.
- Publication dans la PR #139, branche `chore/unified-ci`. Aucun test, build, compilation ou CI exécuté.

 
## 2026-12-28 — isoler le retour UI de l'export du modèle de tables

- Revue du parcours expert concerné : bouton d'export du modèle TSV dans `CalibrationWorkspaceScreen` → `CamaroDiagApp` → `MainViewModel` → `CalibrationViewModel.exportCalibrationDefinitionTemplate` → `CamaroDiagExportStorage.write`.
- Défaut concret : le stockage vérifiait déjà le compte et la licence juste avant publication du fichier, mais les branches succès et erreur mettaient ensuite à jour `CalibrationWorkspaceState` sans revérifier la génération. Si le compte changeait pendant l'opération, l'ancien export pouvait donc afficher son message de succès/erreur dans l'espace Calibration du nouveau compte.
- Correction : une même garde `current()` (génération de compte et licence) est maintenant utilisée avant publication et dans les deux mises à jour d'état. Le fichier modèle générique reste exportable comme auparavant ; seul le retour UI d'une opération devenue obsolète est supprimé.
- Contrat statique ajouté à `CalibrationWorkspaceNavigationTest.kt` pour vérifier la garde de publication et les deux branches de retour UI. Contrat ajouté mais non exécuté.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/test/java/com/camarodiag/gen5/ui/CalibrationWorkspaceNavigationTest.kt`, présent journal.
- Revue statique du lot : export réussi, échec de stockage, changement de compte avant publication (refus par `beforePublish`) et changement de compte après publication mais avant retour UI (message supprimé). Aucun contenu de définition, BIN, identité ECU ou provenance n'est modifié.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot unique sur `chore/unified-ci`, PR #139.

 
## 2026-12-28 — lier l'export BIN au workspace réellement exporté

- Revue du parcours : action Exporter le fichier depuis le workflow local et la section Fichiers → `CamaroDiagApp` → `MainViewModel.exportCalibrationFile` → `CalibrationViewModel.exportCalibrationFile` → `CamaroDiagExportStorage.write`.
- Défaut confirmé : l'export capturait le chemin du BIN, mais sa garde ne vérifiait que le compte, la licence et le véhicule. Un nouvel import, un remplacement du fichier actif ou l'apparition d'éditions non enregistrées pouvait donc laisser l'export publier une image devenue obsolète par rapport au workspace courant.
- Correction : capture du snapshot du workspace et de la génération d'import au clic ; les gardes avant lecture, avant publication et avant retour UI exigent désormais le même BIN importé/actif, la même génération, l'absence d'éditions non enregistrées et le même chemin sélectionné. Les branches succès et erreur n'écrivent plus dans un workspace remplacé.
- Le comportement UI existant est conservé : l'export reste indisponible lorsque des modifications de table ne sont pas enregistrées. Aucun contenu de BIN ni mécanisme de programmation n'est modifié.
- Contrat statique ajouté à `CalibrationWorkspaceNavigationTest.kt` pour les chemins importé/actif, la génération d'import, l'état d'édition et les gardes de publication/retour. Contrat ajouté mais non exécuté.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/test/java/com/camarodiag/gen5/ui/CalibrationWorkspaceNavigationTest.kt`, présent journal.
- Revue statique : export nominal ; nouvel import principal ou de comparaison en cours ; remplacement du fichier actif par application d'une table ; suppression du workspace ; modification de cellule pendant l'export ; changement de compte, licence ou véhicule ; erreur de lecture et erreur de stockage. Un résultat obsolète ne peut plus être publié dans l'espace courant.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot unique sur `chore/unified-ci`, PR #139.


## 2026-12-28 — lier les actions expertes binaires à l'état réel du workspace

- Revue du parcours complet : panneau expert de `CalibrationWorkspaceScreen` → callbacks de `CamaroDiagApp` → `CalibrationViewModel.previewPartialCalibrationWrite` et `exportExternalDumpPair` → `EcuPartialWritePlanner.preview` / `EcuExternalDumpPair.export` → publication des résultats et exports.
- Défaut confirmé : la prévisualisation d'impact pouvait continuer et publier son résultat après que l'utilisateur avait modifié des cellules de table sans appliquer ces changements. Le calcul porte sur les BIN persistés, pas sur les cellules en attente ; l'état `mapDirty` n'était ni inclus dans la garde du workspace ni exigé à l'entrée.
- Défaut connexe : l'export ZIP des deux dumps identiques ne capturait pas la génération d'import. Le démarrage d'un nouvel import de comparaison incrémente cette génération avant de remplacer le chemin courant ; l'export déjà en cours pouvait donc publier l'ancienne paire pendant cette fenêtre. L'interface laissait aussi l'action visible avec des éditions de table non enregistrées.
- Correction : la prévisualisation compare désormais l'état `mapDirty` au snapshot et refuse une planification tant que les éditions ne sont pas appliquées ou abandonnées. Le bouton correspondant suit la même règle. L'export des dumps capture la génération d'import, vérifie dès l'entrée le snapshot exact (deux chemins, format brut, comparaison identique, aucune édition en attente), puis revalide la génération, les chemins et l'état avant publication et retour UI. Le bouton d'export applique le même critère.
- Les données sources, les archives BIN, les méthodes d'accès et les régions mémoire ne sont pas modifiées. L'export conserve l'origine `IMPORTED_FILE` et ne certifie toujours ni acquisition physique indépendante, ni carte mémoire ECU, ni sauvegarde/restauration ECU. Aucun accès transport ou écriture ECU n'a été ajouté.
- Contrat statique ajouté à `CalibrationWorkspaceNavigationTest.kt` pour les gardes de génération, les éditions en attente et la cohérence UI/ViewModel. Contrat ajouté mais non exécuté.
- Revue statique du lot : édition de table avant clic ; édition pendant prévisualisation ; nouvel import de comparaison pendant export ; remplacement/suppression du BIN ; changement de compte, licence ou véhicule ; paire non identique ; format non brut ; retour UI après invalidation. Les résultats obsolètes ne peuvent plus être publiés.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot cohérent sur `chore/unified-ci`, PR #139.


## 2026-12-28 — empêcher les décodages de tables obsolètes dans Calibration

- Revue du parcours : import de définitions TSV et sélection d'une table → lecture bornée du BIN actif → décodage `CalibrationTableCodec` → publication atomique dans `CalibrationWorkspaceState` ; interactions avec édition de cellule, application des modifications, import/remplacement de BIN, compte, licence et véhicule.
- Défaut confirmé : deux sélections rapides de tables (ou une sélection concurrente à l'import d'un fichier de définitions) pouvaient capturer le même état initial. Le premier décodage terminé gagnait le compare-and-set, même si une demande plus récente avait été formulée entre-temps. Le compare-and-set empêchait l'écrasement d'un état déjà modifié, mais ne garantissait pas la priorité de la dernière intention utilisateur lorsque les requêtes partaient du même snapshot.
- Correction : génération de requête partagée entre import de définitions et sélection/décodage de table ; chaque nouvelle demande annule la précédente et protège ses publications/ses erreurs. Une édition de cellule invalide immédiatement un décodage en attente. Le nettoyage du job ne peut pas effacer la référence d'une demande plus récente.
- Les gardes existantes compte/profil/licence/génération d'import, le compare-and-set du workspace et l'effacement des buffers BIN sont conservés. Aucun format de définition, contenu BIN, donnée ECU ou parcours de programmation n'est modifié.
- Contrat statique ajouté à `CalibrationWorkspaceNavigationTest.kt` pour la priorité de la dernière demande, l'annulation et l'invalidation par édition. Non exécuté.
- Revue statique : sélection A puis B avant fin de A ; import de définitions puis sélection ; sélection puis import de définitions ; édition pendant lecture ; changement de compte/licence/véhicule ; remplacement ou suppression du BIN ; échec et annulation. Une réponse ancienne ne peut plus publier après une demande plus récente.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot cohérent sur `chore/unified-ci`, PR #139.


## 2026-12-28 — protéger le retour UI des exports experts par le snapshot atomique

- Revue du parcours complet : boutons d'export expert de `CalibrationWorkspaceScreen` → callbacks de `CamaroDiagApp` (sélection du dossier et capture des chemins) → délégations `MainViewModel` → `CalibrationViewModel.exportExternalDumpPair` / `exportCalibrationFile` → `CamaroDiagExportStorage.write` et publication du message dans `CalibrationWorkspaceState`.
- Défaut confirmé dans les deux exports : les gardes de génération de compte, licence, véhicule, import et chemins étaient vérifiées avant l'appel à `MutableStateFlow.update`, mais l'état pouvait changer entre cette vérification et la transformation atomique. Un message de réussite/échec pouvait donc être associé à un workspace remplacé.
- Correction regroupée : `current` accepte désormais le snapshot reçu par la transformation `update`; les branches succès et erreur ne modifient le message que si ce snapshot satisfait encore les gardes de compte/licence/véhicule/génération/chemins et l'absence d'éditions non enregistrées. Les contrôles précédant la lecture et la publication du fichier restent inchangés.
- Les octets exportés, les reçus, les métadonnées ECU, les sources et les critères de publication ne changent pas. Le correctif ne crée aucune capacité de lecture ou d'écriture ECU.
- Contrats statiques ajustés dans `CalibrationWorkspaceNavigationTest.kt` pour les deux branches de retour UI des deux exports. Contrats non exécutés.
- Fichiers étudiés : `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`, `MainViewModel.kt`, `CalibrationViewModel.kt`, `CalibrationWorkspaceNavigationTest.kt` et les appels existants à `CamaroDiagExportStorage`.
- Fichiers modifiés : `CalibrationViewModel.kt`, `CalibrationWorkspaceNavigationTest.kt`, présent journal.
- Revue statique : export nominal ; erreur de lecture/écriture ; changement de compte/licence/véhicule ; import/remplacement/suppression du BIN ; édition de table pendant l'export ; changement de workspace entre la vérification initiale et le retour UI. Une publication de message obsolète est désormais rejetée dans la transformation d'état.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : PR #139, branche `chore/unified-ci`.

## 2026-12-28 — arbitrer les actions concurrentes d'édition et d'abandon des tables

- Revue du parcours complet : boutons Appliquer / Abandonner / modification de cellule dans `CalibrationWorkspaceScreen` → callbacks de `CamaroDiagApp` → `MainViewModel` → `CalibrationViewModel.applyCalibrationTableEdits`, `discardCalibrationTableChanges`, `loadCalibrationMap` et `updateCalibrationCell` → `CalibrationTableCodec.applyEdits` → fichier BIN local temporaire → publication atomique du workspace.
- Défaut démontré : Appliquer et Abandonner restent tous deux accessibles pendant le décodage asynchrone. Si Abandonner démarrait après Appliquer mais avant sa publication, le décodage pouvait être encore en cours ; l'ancien traitement Appliquer ne partageait pas le jeton des décodages et pouvait donc publier le BIN modifié avant que l'abandon ne termine. Le compare-and-set protégeait les snapshots déjà remplacés, mais ne garantissait pas la priorité de la dernière action demandée.
- Correction : la génération devient une génération commune des opérations de table. Le démarrage d'Appliquer invalide/annule un décodage en attente et capture son jeton ; toute sélection, import de définitions, édition ou abandon ultérieur invalide le traitement Appliquer. Les contrôles sont vérifiés après le calcul, après l'écriture du fichier temporaire et avant publication. Une sortie temporaire obsolète est supprimée dans `finally`, sans remplacer le workspace ni publier son erreur.
- Les autres gardes restent en place : compte, licence, véhicule, génération d'import, compare-and-set, effacement des buffers BIN et suppression de l'ancien fichier actif uniquement après publication réussie. La règle « dernière action utilisateur gagnante » s'applique également à deux demandes Appliquer successives.
- Fichiers étudiés : `CalibrationWorkspaceScreen.kt`, `CamaroDiagApp.kt`, `MainViewModel.kt`, `CalibrationViewModel.kt`, `CalibrationTableCodec.kt` et `CalibrationWorkspaceNavigationTest.kt`.
- Fichiers modifiés : `CalibrationViewModel.kt`, `CalibrationWorkspaceNavigationTest.kt`, présent journal.
- Revue statique : Appliquer puis Abandonner avant fin du décodage ; Abandonner puis Appliquer ; deux demandes Appliquer ; édition pendant l'écriture temporaire ; sélection/import de définitions concurrent ; changement compte/licence/véhicule ; import/remplacement/suppression du BIN ; échec et annulation. Aucun résultat obsolète ne peut publier le fichier ou le message d'erreur dans le workspace courant.
- Contrats statiques ajoutés/ajustés, non exécutés. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : PR #139, branche `chore/unified-ci`.
- Suite : poursuivre le contrôle des actions expertes Calibration et leurs raccordements, puis revenir à la finalisation FlexFuel 2.1.2 sans dépendre d'une identité UDS E39/E39A non documentée.

- Revue statique post-publication du lot : correction du contrat source qui conservait encore l'ancien nom local `decodeGeneration` après renommage de la génération commune ; ajout de contrôles statiques ordonnés pour vérifier les gardes après calcul du BIN et après écriture du fichier temporaire. Aucun test exécuté.


## 28 décembre 2026 — cycle de vie unifié des opérations de tables Calibration

- Reprise vérifiée sur le HEAD `2064b8cee99a25d837a4e734863fe5b7bcb3847b`, branche `chore/unified-ci`, PR #139 ouverte en brouillon et non fusionnée. Journal relu intégralement ; issues #142 et #143 relues et conservées ouvertes.
- Revue du parcours utilisateur : actions de la page Calibration (import BIN, import définitions, sélection/abandon de table, édition, application, effacement du workspace) → callbacks de l'écran → `CalibrationViewModel` → lecture/décodage, fichier temporaire, publication du workspace et nettoyage.
- Défaut confirmé : `applyCalibrationTableEdits` partageait la génération logique avec les décodages, mais son `Job` n'était pas conservé. Une opération ultérieure pouvait invalider son jeton sans pouvoir l'annuler explicitement. Les remplacements/effacements de BIN invalidaient les publications via la génération de fichier, mais laissaient aussi le décodage/import de table actif jusqu'à sa prochaine garde.
- Défaut connexe : l'import de définitions et la sélection de table invalidaient/annulaient l'opération courante avant de vérifier `mapDirty`. Une action refusée parce que des cellules étaient modifiées pouvait donc annuler une application déjà en cours, sans effectuer l'action demandée.
- Correction : génération et `Job` de l'opération de table unifiés ; le Job couvre maintenant import de définitions, décodage et application. Un helper unique invalide/cancel le propriétaire précédent. L'import d'un nouveau BIN et l'effacement du workspace appellent ce helper avant remplacement/suppression des sources. Les préconditions `mapDirty` sont évaluées avant l'invalidation pour les actions qui doivent être refusées.
- Les gardes de génération, compte, licence, véhicule, import de fichier, compare-and-set, contrôles après calcul et écriture temporaire, suppression des sorties temporaires et publication atomique sont conservés. Aucun format BIN/TSV, donnée ECU, adresse mémoire, transport ou parcours de programmation n'est modifié.
- Fichiers étudiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `CalibrationWorkspaceNavigationTest.kt`, `MainViewModel.kt` et le câblage d'écran Calibration. Fichiers modifiés : `CalibrationViewModel.kt`, `CalibrationWorkspaceNavigationTest.kt`, présent journal.
- Revue statique du lot : application puis import/suppression BIN ; application puis sélection/import définitions refusé ; abandon explicite ; deux opérations successives ; annulation avant lecture, pendant lecture et après création du temporaire ; changement compte/licence/véhicule ; échec et nettoyage. Les Jobs obsolètes sont annulés, leurs générations interdisent toute publication tardive et les temporaires restent supprimés dans `finally`.
- Contrats statiques ajoutés/ajustés mais non exécutés. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : poursuivre le contrôle des raccordements des actions expertes Calibration, puis reprendre les fonctions FlexFuel logicielles indépendantes des identifiants OEM absents.

- Revue statique post-publication du lot : l'unification du propriétaire de Job avait rendu obsolètes trois assertions textuelles héritées des anciens appels directs à la génération/annulation. Les contrats statiques ont été alignés sur le helper commun et sur le nouveau propriétaire de Job. Aucun test exécuté.

## 28 décembre 2026 — préserver l'absence d'identité ECU dans les dumps importés

- Revue du parcours : action ZIP des dumps externes dans `CalibrationWorkspaceScreen` → callback `CamaroDiagApp` → délégation `MainViewModel` → `CalibrationViewModel.exportExternalDumpPair` → `EcuExternalDumpPair.export` → manifeste `EcuBackupManifest`.
- Défaut confirmé : le manifeste de fichiers importés recevait `controllerLabel = profile.engine.ecmType + " / " + method.name`. Le profil moteur sélectionné et la méthode d'accès choisie par l'opérateur ne démontrent ni le calculateur source des BIN ni leur correspondance avec le véhicule.
- Correction : l'export des deux dumps n'attribue plus de `controllerLabel`. L'origine reste `IMPORTED_FILE`, la couverture reste partielle et la provenance matérielle reste explicitement non vérifiée. Le VIN et le canal physique restent absents de cet export hors véhicule.
- Contrat statique ajouté à `CalibrationWorkspaceNavigationTest.kt` pour interdire la réintroduction d'une identité déduite du profil dans ce parcours.
- Revue statique : les contrôles de fichiers distincts, format RAW, égalité binaire, taille, adresse, compatibilité méthode/région, génération d'import, compte/licence/véhicule et état des éditions non enregistrées restent inchangés. Aucun chemin d'écriture ou accès ECU n'est ajouté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : PR #139, branche `chore/unified-ci`.


## 28 décembre 2026 — provenance propre de la capture OSID GMLAN FlexFuel

- Revue du parcours : bouton de lecture GMLAN dans l'audit FlexFuel → CalibrationViewModel.readGmlanIdentification → BluetoothObdManager (route OBD physique ou pont J2534) → GmlanIdentityEvidence → Lfx2012IdentityComparison.OperatingSystemCapture → affichage baseline/courante et export JSON d'identité ECU.
- Défaut : la capture OSID partielle conservait le VIN, l'OSID, le DID, le répondant et l'heure, mais perdait la génération de connexion, la génération d'acquisition et le transport lorsqu'elle était épinglée comme baseline. Le JSON d'identité exportait le transport courant mais pas l'horodatage ni les générations de la capture elle-même.
- Correction : OperatingSystemCapture porte maintenant explicitement connectionGeneration, acquisitionGeneration et un transport typé (BLUETOOTH_OBD / J2534_BRIDGE). Les valeurs proviennent du contexte capturé au démarrage de la lecture et du transport réellement choisi. Les captures refusent une génération d'acquisition nulle ou une génération de connexion négative.
- L'écran d'audit affiche ces métadonnées pour les captures courantes et épinglées. L'export JSON les ajoute sous gmlanIdentity.acquisition. Les informations non fournies par ce parcours (transport-session epoch, adaptateur matériel, protocole et CAN ID de requête) restent explicitement null dans ce bloc, sans emprunt depuis un autre relevé.
- Aucun champ hardware part number, CAL ID, CVN, famille E39/E39A ni capture UDS complète n'est créé. Les champs absents restent absents ; la capture GMLAN demeure partielle et documentaire. Aucune identité de deux sessions n'est fusionnée. La comparaison baseline/courante reste possible entre générations différentes, avec leur provenance conservée.
- Fichiers étudiés : CalibrationViewModel.kt, CalibrationWorkspaceScreen.kt, FlexFuelIdentityAuditPanel.kt, Lfx2012IdentityComparison.kt, Lfx2012IdentityComparisonTest.kt, CalibrationWorkspaceNavigationTest.kt, ressources FR/EN et issue #143.
- Fichiers modifiés : Lfx2012IdentityComparison.kt, Lfx2012IdentityComparisonTest.kt, CalibrationViewModel.kt, FlexFuelIdentityAuditPanel.kt, CalibrationWorkspaceNavigationTest.kt, ressources FR/EN, présent journal.
- Revue statique : capture OBD Bluetooth et capture J2534 ; générations valides/invalides ; comparaison entre sessions distinctes ; invalidation de la capture courante ; conservation des captures épinglées ; export d'une capture courante et absence de métadonnées fabriquées lorsqu'aucune capture OSID LFX n'existe. Les tests statiques ont été ajoutés/ajustés mais non exécutés.
- Limite restante de l'issue #143 : aucun profil UDS de production E39/E39A ni producteur de capture complète six champs n'est disponible. Cette modification améliore la traçabilité de l'identité GMLAN partielle, sans débloquer ni simuler l'identité UDS complète.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication effective : commit `6bc5e478d3931862f9e29dad89ed7f41dc9c3c30` (`feat(flexfuel): preserve GMLAN OS capture provenance`) sur `chore/unified-ci`, PR #139. Issue #143 actualisée par commentaire GitHub `8153305493` ; issue maintenue ouverte.

## 28 décembre 2026 — compléter la provenance physique des captures OSID GMLAN

- Revue du parcours complet : lecture GMLAN depuis l'audit FlexFuel → réservation/epoch de BluetoothObdManager → route OBD ELM/STN/BLE/USB/Wi-Fi ou pont J2534 → GmlanIdentityEvidence → OperatingSystemCapture → baseline, affichage et export JSON.
- Lacune confirmée dans le lot précédent : les captures conservaient le transport logique et les générations applicatives, mais l'export inscrivait systématiquement à null l'epoch du transport, le type/identifiant matériel d'adaptateur, le protocole et le CAN ID de requête, alors que le gestionnaire possède ces informations pour la session physique active.
- Correction : ajout d'un instantané immuable GmlanIdentityRouteMetadata produit depuis l'état du gestionnaire, avec transport, classe d'adaptateur, identifiant matériel lorsqu'il existe, epoch, protocole, IDs CAN et mode 11/29 bits. Le pont J2534 conserve maintenant aussi son indicateur 29 bits réellement configuré.
- Le ViewModel capture cet instantané avant et après la lecture. Il ne l'attache à l'OSID que si les deux snapshots sont identiques ; un changement/rebranchement d'adaptateur ou de profil pendant la lecture laisse la capture OSID non épinglable plutôt que de lui attribuer les métadonnées d'une autre session.
- OperatingSystemCapture, son affichage et l'export JSON portent désormais les champs réels de route. Les valeurs non fournies par le connecteur (notamment hardware ID J2534) restent nulles ; aucune valeur n'est déduite d'un autre relevé. L'identité GMLAN reste partielle et distincte de Mode 09 et de l'identité UDS profilée.
- Fichiers étudiés : BluetoothObdManager.kt, GmlanIdentityEvidence.kt, CalibrationViewModel.kt, Lfx2012IdentityComparison.kt, FlexFuelIdentityAuditPanel.kt, ressources FR/EN et contrats statiques.
- Fichiers modifiés : les fichiers ci-dessus, Lfx2012IdentityComparisonTest.kt, GmlanIdentityEvidenceTest.kt, CalibrationWorkspaceNavigationTest.kt et présent journal.
- Revue statique : route Bluetooth OBD et route J2534 ; adaptateur STN/ELM ; ID matériel absent ; transport epoch remplacé entre les deux snapshots ; CAN IDs 11/29 bits ; cohérence du répondant avec l'identité ; invalidation de la capture courante ; export JSON et affichage d'une capture épinglée. Les contrats ont été ajoutés/ajustés mais non exécutés.
- Limite restante #143 : cette avancée complète la provenance de l'identité GMLAN partielle ; elle ne crée toujours ni profil UDS E39/E39A, ni producteur de capture complète HW PN/CALID/CVN/famille. L'issue reste ouverte.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot cohérent sur chore/unified-ci, PR #139.

## 28 décembre 2026 — raccorder explicitement les actions expertes FlexFuel de Calibration

- Revue du parcours complet : CalibrationWorkspaceScreen → FlexFuelIdentityAuditPanel → callbacks de CamaroDiagApp → délégations MainViewModel → opérations de CalibrationViewModel pour lecture/annulation VAT et épinglage/effacement des deux références d'identité.
- Défauts confirmés : les six callbacks FlexFuel et les cinq indicateurs de capacité de la page possédaient des valeurs par défaut silencieuses ({}/false), alors que les boutons correspondants restaient affichables. En outre, CamaroDiagApp référençait viewModel::cancelFlexFuelVatCandidates, mais MainViewModel ne possédait aucune méthode de délégation correspondante : l'action d'annulation n'était donc pas raccordée au propriétaire CalibrationViewModel.
- Correction : les six callbacks et les cinq indicateurs sont désormais des paramètres obligatoires de CalibrationWorkspaceScreen. Ajout de la délégation MainViewModel.cancelFlexFuelVatCandidates() vers CalibrationViewModel.cancelFlexFuelVatCandidates(). Le seul appelant applicatif fournit les six callbacks et les capacités recalculées depuis le ViewModel.
- Le contrôle de capacité reste distinct de l'action : lecture VAT toujours conditionnée par la licence et les vérifications techniques de cible/session ; annulation déléguée à l'acquisition en cours ; les opérations de baseline conservent leurs contrôles de contexte physique et de génération. Le verrou functionalCampaignBlocked a été conservé car il arbitre les opérations concurrentes sur le transport partagé et n'est pas un verrou de campagne arbitraire.
- Fichiers étudiés : CalibrationWorkspaceScreen.kt, FlexFuelIdentityAuditPanel.kt, CamaroDiagApp.kt, MainViewModel.kt, CalibrationViewModel.kt, CalibrationWorkspaceNavigationTest.kt.
- Fichiers modifiés : CalibrationWorkspaceScreen.kt, MainViewModel.kt, CalibrationWorkspaceNavigationTest.kt, présent journal.
- Contrôle statique : unique appel applicatif repéré ; les six callbacks sont transmis comme références réelles viewModel::..., les cinq capacités proviennent du ViewModel et les six méthodes MainViewModel délèguent maintenant au propriétaire CalibrationViewModel. Contrat source ajouté pour interdire les valeurs par défaut silencieuses et vérifier chaque délégation. Aucun test exécuté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Suite : poursuivre le parcours FlexFuel logiciel après la provenance GMLAN, en ciblant les écarts de statut/acquisition/export qui peuvent être résolus sans profil UDS OEM E39/E39A.

## 28 décembre 2026 — export autonome de la référence OSID FlexFuel épinglée

- Revue du parcours complet : épinglage de la capture OSID GMLAN dans `FlexFuelIdentityAuditPanel` → `CalibrationViewModel.pinFlexFuelOperatingSystemBaseline` / `clearFlexFuelOperatingSystemBaseline` → état `CalibrationWorkspaceState` → bouton Export identité ECU → `exportEcuIdentification` → publication JSON par `CamaroDiagExportStorage`.
- Lacune confirmée : la capture OSID épinglée était conservée et comparée à une capture courante dans l'interface, mais le JSON d'identité n'exportait que l'identité GMLAN courante. Après reconnexion, le rapport d'identité courant pouvait disparaître alors que la référence historique épinglée restait valide ; elle n'était alors ni exportable seule ni incluse comme baseline dans un export ultérieur.
- Correction : l'export est maintenant disponible pour une baseline OSID épinglée correspondant au VIN sélectionné, même sans identité Mode 09/GMLAN courante. Le JSON ajoute `gmlanOperatingSystemEvidence` avec des objets distincts `baseline` et `current`, le statut de comparaison OSID et les métadonnées propres à chaque capture (VIN, OSID, DID, répondant, date, générations applicatives, transport, epoch, adaptateur, protocole, CAN IDs et mode 11/29 bits). Le bloc historique est explicitement marqué `PINNED_HISTORICAL_BASELINE` ; il n'est jamais fusionné avec l'identité courante.
- La garde d'export compare désormais aussi les captures baseline et courante avec l'instantané initial. Un épinglage ou un effacement concurrent invalide la publication avant le dépôt du fichier, en complément des gardes compte, licence, véhicule et générations d'identité.
- Les sources du rapport distinguent le Mode 09 courant, le GMLAN courant et une baseline GMLAN historique exportée seule. Les indicateurs `activationVerified` et `firmwareCompatibilityValidated` restent explicitement faux ; une comparaison OSID ne prouve ni contenu de calibration, ni activation FlexFuel, ni compatibilité firmware.
- Fichiers étudiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt`, `Lfx2012IdentityComparison.kt`, `GmlanIdentityEvidence.kt`, `CamaroDiagApp.kt`, `FlexFuelSnapshotWiringTest.kt`, documentation de parcours FlexFuel et issues #142/#143.
- Fichiers modifiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `FlexFuelSnapshotWiringTest.kt`, `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md` et présent journal.
- Revue statique : export baseline seule après invalidation de l'identité courante ; export baseline + nouvelle capture ; captures d'un VIN différent ; absence de capture ; comparaison chronologiquement incompatible ; effacement/épinglage concurrent pendant export ; changement compte/licence/véhicule et génération Mode 09/GMLAN. Les deux captures conservent leurs sessions et routes propres.
- Contrat statique ajouté mais non exécuté. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Publication : lot cohérent sur la branche `chore/unified-ci`, PR #139.
## 28 décembre 2026 — provenance de route disponible dans un export VAT sans rapport

- Revue du parcours complet : admission de `readFlexFuelVatCandidates` → capture locale de la route par `BluetoothObdManager.captureGmlanIdentityRouteMetadata` → `FlexFuelVatAttemptContext` conservé dans `CalibrationWorkspaceState` → invalidation/perte de transport via `CalibrationViewModel` et `ConnectionViewModel` → export sans rapport `FlexFuelVatCandidateCsv.encodeAttemptWithoutReport` → boutons copie/sauvegarde/partage de `FlexFuelIdentityAuditPanel`.
- Lacune confirmée : un échec avant le premier rapport conservait les générations applicatives et le contexte véhicule, mais perdait l'instantané de la route physique sélectionnée au début de l'action, alors que le gestionnaire pouvait fournir localement transport, adaptateur, epoch, protocole et adressage configuré.
- Correction : `FlexFuelVatAttemptContext` conserve maintenant `routeMetadataAtAttemptStart`, capturé sans échange ECU au début de la tentative. Le CSV sans rapport ajoute une ligne `attempt_route_snapshot` séparée, sans VIN, OSID ni répondant dans les colonnes d'identité ; les CAN IDs et le protocole sont étiquetés comme adressage configuré, pas comme réponse observée.
- Limite explicitement conservée : `ATTEMPT_START_SNAPSHOT` et `session_admission=NOT_CONFIRMED` ne prouvent pas qu'une session UDS a été admise ni qu'une requête a été transmise. L'epoch/adaptateur/transport du rapport physique restent `NOT_CAPTURED_NO_REPORT` si aucun rapport n'a été publié. Aucun champ d'une identité précédente n'est réutilisé pour compléter cette route.
- Les transitions qui retiennent le contexte d'échec transportent l'objet `FlexFuelVatAttemptContext` sans le reconstruire ; le champ de route reste donc attaché à cette tentative précise. L'invalidation explicite de l'identité/véhicule continue de supprimer le contexte, et les rapports VAT réussis conservent leur propre provenance de session.
- Fichiers étudiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `BluetoothObdManager.kt`, `FlexFuelVatCandidateCsv.kt`, `FlexFuelIdentityAuditPanel.kt`, `ConnectionViewModel.kt`, `FlexFuelSnapshotWiringTest.kt` et documentation FlexFuel.
- Fichiers modifiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `FlexFuelVatCandidateCsv.kt`, `FlexFuelSnapshotWiringTest.kt`, `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md` et présent journal.
- Revue statique : route disponible/indisponible ; ELM/STN et J2534 ; échec avant session ; session admise mais aucun rapport publié ; perte de transport ; annulation avant première observation ; rétention historique après reconnexion ; distinction entre adressage configuré et répondant observé. Contrat statique ajouté, non exécuté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release. Le snapshot de route est une lecture de métadonnées locales, pas une commande véhicule.
- Publication : branche `chore/unified-ci`, PR #139. Commit précédent de continuité : `6fa7c9f2f8c9f4baa7dc507acfb29c6b42b77b0d`.


## 28 décembre 2026 — provenance de l'identité GMLAN jointe à un échec VAT sans rapport

- Revue du parcours complet : lecture GMLAN → `fuelOsIdentityCurrent` (capture OSID partielle avec horodatage, générations, transport et route) → démarrage d'une nouvelle tentative VAT → `FlexFuelVatAttemptContext` → conservation du contexte à la déconnexion/perte de transport → export CSV sans rapport → copie, sauvegarde et partage dans `FlexFuelIdentityAuditPanel`.
- Lacune confirmée : l'export d'échec reprenait `flexFuelVatFailureIdentity` (VIN/OSID/répondant seuls) et le qualifiait de contexte GMLAN au début de tentative, sans transporter l'horodatage, la génération d'acquisition, le transport, l'epoch ni l'adressage de la capture d'origine. Une simple observation GMLAN pouvait ainsi être jointe sans démontrer qu'elle appartenait à la même route physique.
- Correction : `FlexFuelVatAttemptContext` capture maintenant la `OperatingSystemCapture` antérieure uniquement si son identité est exactement celle de l'état GMLAN courant, son VIN correspond au véhicule sélectionné, sa génération de connexion correspond à la tentative et son instantané complet `GmlanIdentityRouteMetadata` est égal à la route capturée au début de tentative. La capture conserve ses propres horodatage, génération d'acquisition, transport, adaptateur, identifiant matériel, epoch, protocole et CAN IDs.
- L'export sans rapport utilise exclusivement cette capture immuable. Si une observation GMLAN existe sans capture route-liée correspondante, il indique `PARTIAL_IDENTITY_NOT_BOUND_TO_ATTEMPT_ROUTE` et n'exporte aucun VIN/OSID/répondant comme preuve attribuée. En l'absence d'observation, il indique `NOT_OBSERVED`. L'identité antérieure n'est jamais présentée comme une réponse de la tentative VAT.
- Le nom de fichier et l'objet exporté utilisent uniquement l'OSID de la capture route-liée ; aucune identité partielle non corroborée n'est utilisée pour nommer ou compléter l'export. Le snapshot de route de la tentative reste distinct de la route et de l'horodatage de la capture OSID antérieure.
- Fichiers étudiés : `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `FlexFuelVatCandidateCsv.kt`, `FlexFuelIdentityAuditPanel.kt`, `FlexFuelSnapshotWiringTest.kt`, `Lfx2012IdentityComparison.kt`, `ConnectionViewModel.kt` et documentation FlexFuel.
- Fichiers modifiés : les cinq fichiers applicatifs/test ci-dessus et `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md`, présent journal.
- Revue statique : capture absente ; capture existante de même VIN mais génération différente ; route identique ; changement d'epoch/adaptateur/protocole/CAN ID ; identité non liée à la route ; déconnexion avec conservation du contexte ; réexport après perte de transport ; distinction entre horodatage/génération de la capture GMLAN et de la tentative VAT. Contrat statique ajouté, non exécuté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : poursuivre le contrôle des exports FlexFuel et des transitions d'identité/acquisition, puis traiter les fonctions logicielles 2.1.2 restantes indépendantes des profils OEM absents.

## 28 décembre 2026 — préserver le statut d'une identité GMLAN non liée, même en cas de VIN contradictoire

- Revue du parcours complet déjà raccordé : observation GMLAN partielle → capture OSID route-liée éventuelle → contexte immuable de tentative VAT → transitions de déconnexion/perte de transport → export CSV sans rapport → affichage, copie, sauvegarde et partage.
- Défaut statique identifié : `identityObservationPresentAtAttemptStart` n'était vrai que si le VIN de l'observation GMLAN égalait le VIN sélectionné. Une observation réellement présente mais portant un VIN différent était donc exportée comme `NOT_OBSERVED`, ce qui effaçait le conflit au lieu de le signaler comme identité partielle non liée.
- Correction : toute présence de `gmlanIdentity` est maintenant conservée comme observation existante. Les champs VIN/OSID/répondant ne restent exportables que si une capture OSID complète au sens de sa provenance (VIN, génération de connexion et route intégrale) correspond à l'instantané du début de tentative. Une observation contradictoire ou de route différente est marquée `PARTIAL_IDENTITY_NOT_BOUND_TO_ATTEMPT_ROUTE` sans publier ses champs comme preuve attribuée ; `NOT_OBSERVED` signifie désormais réellement qu'aucune observation GMLAN n'existait.
- Fichiers modifiés : `CalibrationViewModel.kt`, `FlexFuelSnapshotWiringTest.kt`, `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md` et présent journal.
- Revue statique : capture OSID route-liée identique ; capture absente ; observation présente sans capture ; VIN GMLAN différent du véhicule sélectionné ; génération de connexion différente ; changement d'epoch/adaptateur/protocole/CAN ID ; déconnexion avec conservation de l'export d'échec ; invalidation lors du changement de compte/profil/véhicule. Le contrat statique vérifie que la présence est basée sur l'existence de l'observation, indépendamment de son VIN. Aucun test exécuté.
- Aucun build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : poursuivre la revue statique des exports VAT avec rapport et des transitions d'identité/acquisition avant de clôturer le lot FlexFuel logiciel.

## 28 décembre 2026 — rattachement des exports VAT aux deux générations de leur tentative

- Revue du parcours rapport : acquisition physique dans `BluetoothObdManager.readSelectedFlexFuelVatCandidates` → ajout de l'epoch transport et des générations connexion/acquisition au rapport → état conservé après déconnexion/perte de transport → calcul de l'état « tentative courante » dans `FlexFuelIdentityAuditPanel` → génération du CSV pour copie, sauvegarde et partage.
- Lacune confirmée : l'export du rapport comparait uniquement `acquisitionGeneration` seul, alors que `connectionGeneration` était pourtant disponible dans le rapport et conservé dans `CalibrationWorkspaceState`. Un rapport dont la génération d'acquisition correspondait mais dont la génération de connexion différait pouvait être présenté comme appartenant à la tentative courante ; l'indicateur UI de rapport de la tentative utilisait la même comparaison incomplète.
- Correction : le panneau n'assimile un rapport à celui de la tentative que si VIN, génération de connexion non nulle et génération d'acquisition correspondent. Le CSV exige les deux générations, les exporte séparément et n'étiquette `LATEST_ATTEMPT` que si le rapport correspond à ces deux valeurs et que l'état le considère encore courant. Un rapport conservé après déconnexion reste `HISTORICAL` ; une génération absente ou contradictoire ne peut pas être promue.
- Fichiers étudiés : `FlexFuelIdentityAuditPanel.kt`, `FlexFuelVatCandidateCsv.kt`, `CalibrationWorkspaceScreen.kt`, `CalibrationViewModel.kt`, `ConnectionViewModel.kt`, `BluetoothObdManager.kt`, `GmlanFlexFuelCandidateRead.kt` et contrats statiques FlexFuel.
- Fichiers modifiés : `FlexFuelIdentityAuditPanel.kt`, `FlexFuelVatCandidateCsv.kt`, `FlexFuelSnapshotWiringTest.kt`, `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md` et présent journal.
- Revue statique : générations de connexion et acquisition identiques ; génération de connexion différente avec acquisition identique ; génération d'acquisition différente ; génération manquante ; rapport retenu comme historique après déconnexion ; tentative en cours avec rapport antérieur conservé. Contrats statiques ajoutés, non exécutés.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : poursuivre la revue statique des transitions de VIN, compte et profil qui invalident ou conservent les rapports, puis finaliser les raccordements logiciels FlexFuel restants.

## 28 décembre 2026 — invalider les preuves FlexFuel sur tout changement de niveau de licence

- Revue du parcours complet d'accès : `setLicenseLevel` → capture des jobs Mode 09/GMLAN/VAT en cours → invalidation des générations et des identités → attente du nettoyage des sessions OBD/J2534 → synchronisation de l'état de connexion. Comparaison avec `onAccountSessionChanged`, `clearVehicleEvidence`, `VehicleViewModel.updateVehicle/updateVin` et les transitions de déconnexion.
- Lacune confirmée : la branche d'invalidation des preuves pour un contexte Premium conservait uniquement le changement de profil. Un passage entre deux niveaux de licence Premium avec profil inchangé laissait donc les identités et rapports VAT acquis sous l'ancien niveau visibles/exportables.
- Correction : la branche couvre maintenant tout changement de niveau de licence ou de profil de simulation. Elle invalide Mode 09/GMLAN, les rapports VAT courants, les relevés carburant et les lectures UDS concernées ; les jobs capturés sont joints avant la synchronisation différée du transport, gardée par l'instantané d'accès et la génération de connexion. Les changements de compte et de véhicule/VIN effacent déjà le workspace ; une simple déconnexion conserve le rapport VAT comme historique tout en invalidant l'identité courante.
- Fichiers étudiés : `MainViewModel.kt`, `VehicleViewModel.kt`, `CalibrationViewModel.kt`, `ConnectionViewModel.kt`, `FlexFuelIdentityAuditPanel.kt` et `FlexFuelVatCandidateCsv.kt`.
- Fichiers modifiés : `MainViewModel.kt`, `FlexFuelSnapshotWiringTest.kt`, `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md` et présent journal.
- Revue statique : changement de profil Premium ; passage entre niveaux Premium avec profil identique ; perte de Premium ; changement de compte ; changement de VIN/véhicule ; déconnexion simple avec conservation historique ; annulation d'une lecture active et nettoyage différé ; garde contre une reconnexion plus récente. Contrat statique ajouté, non exécuté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : poursuivre la vérification des raccordements FlexFuel et des autres changements d'accès, puis traiter les derniers parcours logiciels 2.1.2 indépendants des profils OEM absents.

## 28 décembre 2026 — étendre le panneau d'identité FlexFuel aux LFX 2013–2015 sans étendre les preuves 2012

- Revue du parcours d'interface : condition d'insertion dans `CalibrationWorkspaceScreen` → carte carburant dédiée 2012 → `FlexFuelIdentityAuditPanel` → `FlexFuelObdParameterStatusPanel` et inventaire documentaire E39 → actions Mode 09/GMLAN/VAT.
- Lacune confirmée : l'interface FlexFuel complète était insérée uniquement lorsque le véhicule était un LFX 2012, alors que le panneau de statut et le plan d'identité annoncent une portée LFX 2012–2015. Les millésimes 2013–2015 n'avaient donc pas accès au panneau d'identité GMLAN et au statut de paramètres ciblés.
- Correction : le panneau d'identité est maintenant présenté pour les LFX 2012–2015 ; la carte de relevé carburant reste strictement 2012. Les sept correspondances HP Tuners/BIN ne sont affichées que pour 2012 et conservent leur mention de référence OSID 12648907. La lecture VAT `0x20A3/0x4D04` reste réservée au profil 2012/OSID 12648907 ; les années 2013–2015 reçoivent une note explicite au lieu d'un bouton de lecture inopérant. Le bouton GMLAN reste accessible sur J2534 pour 2013–2015, tandis que le bouton déjà présent dans la carte 2012 évite un doublon.
- Fichiers étudiés : `CalibrationWorkspaceScreen.kt`, `FlexFuelIdentityAuditPanel.kt`, `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelVatCandidateReadPolicy.kt`, `Lfx2012FlexFuelCard` et ressources FlexFuel FR/EN.
- Fichiers modifiés : `CalibrationWorkspaceScreen.kt`, `FlexFuelIdentityAuditPanel.kt`, `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelObdParameterStatusPanelTest.kt`, ressources FlexFuel FR/EN, documentation et journal.
- Issue #143 : ajout de l'avancée de provenance et d'invalidation de contexte d'accès ; l'issue reste ouverte car aucun producteur applicatif UDS complet ni profil OEM E39/E39A n'est disponible.
- Revue statique : LFX 2012 Bluetooth/J2534 ; LFX 2013–2015 Bluetooth/J2534 ; non-LFX et millésimes hors plage ; séparation carte carburant 2012 ; absence des correspondances BIN 2012 sur les années ultérieures ; absence du bouton VAT hors OSID de référence ; disponibilité GMLAN sans doublon J2534 en 2012. Contrat statique ajouté, non exécuté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : poursuivre le contrôle des raccordements FlexFuel, notamment la cohérence du statut d'identité avec les exports et les captures épinglées, puis terminer les autres lots logiciels 2.1.2.

## Publications et suivi GitHub — 28 décembre 2026

- `6f42f4b7ebc2a46dadf572e351a405cb02159202` — `fix(flexfuel): preserve unbound identity observations`.
- `b9cef36bb2d25b026c27009357e4184be46399df` — `fix(flexfuel): bind VAT report exports to session generations`.
- `71e9e5e5209d355c193607f67731622ad2ec9144` — `fix(flexfuel): invalidate evidence on license tier changes`.
- `a0439b1c7837f949e368eb1b41c3bfef5f7a67df` — `fix(flexfuel): expose identity audit across LFX years`.
- Tous les commits sont publiés sur `chore/unified-ci` et la PR `#139` ; PR toujours ouverte, en brouillon et non fusionnée. HEAD après ces lots : `a0439b1c7837f949e368eb1b41c3bfef5f7a67df`.
- Issue #143 actualisée avec les avancées de provenance, d'invalidation du contexte d'accès et de couverture d'interface ; elle reste ouverte faute de producteur applicatif UDS profilé complet et de profil OEM E39/E39A. Issue #142 reste ouverte : aucune nouvelle preuve d'adresse mémoire ECU n'a été obtenue.
- Aucun test, build, compilation ou CI exécuté ; aucune opération ECU, écriture, action Firebase ou fusion réalisée.

## 28 décembre 2026 — rattacher l'épinglage OSID à l'identité et à la route encore courantes

- Revue du parcours d'épinglage : `readGmlanIdentification` → `captureOperatingSystem` avec route avant/après → stockage de `fuelOsIdentityCurrent` et `gmlanIdentity` → `canPinFlexFuelOperatingSystemBaseline` → transaction atomique de pin → comparaison et affichage du baseline.
- Lacune confirmée : les contrôles de pin vérifiaient le VIN, le répondant, le transport disponible et la génération de connexion au moment de la demande, mais ne vérifiaient pas explicitement que la capture OSID était toujours la même identité GMLAN courante et que sa route metadata correspondait encore à la route du manager.
- Correction : ajout d'un contrôle commun qui exige la même génération de connexion et l'égalité exacte du snapshot de route (transport, adaptateur, epoch, protocole, CAN IDs et mode étendu). `canPinFlexFuelOperatingSystemBaseline` et la mise à jour atomique revérifient également que `gmlanIdentity` est exactement l'identité contenue dans la capture épinglée. Les captures non liées restent consultables comme historiques mais ne sont pas promues en référence courante.
- Fichiers étudiés : `CalibrationViewModel.kt`, `Lfx2012IdentityComparison.kt`, `BluetoothObdManager.kt`, `FlexFuelIdentityAuditPanel.kt` et contrats statiques FlexFuel.
- Fichiers modifiés : `CalibrationViewModel.kt`, `FlexFuelSnapshotWiringTest.kt`, `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md` et présent journal.
- Revue statique : identité GMLAN identique/différente ; génération de connexion ancienne ; epoch de transport changé ; adaptateur remplacé ; protocole ou CAN ID différent ; session J2534/ELM ; nouvelle lecture GMLAN ; nouvelle lecture VAT qui conserve l'observation OSID historique ; changement de véhicule ou de licence. Contrat statique ajouté, non exécuté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : vérifier les exports d'identité épinglée et les transitions qui conservent les baselines, puis terminer le raccordement des parcours FlexFuel restants.

## 28 décembre 2026 — préserver l'OSID historique dans l'export sans le déclarer courant

- Revue du parcours export : `canExportEcuIdentification` → instantané véhicule/compte/identité → construction JSON → métadonnées de capture OSID → contrôle `beforePublish` du stockage → publication du fichier.
- Lacune confirmée : `exportEcuIdentification` étiquetait toute capture OSID conservée avec le VIN attendu comme `CURRENT_CAPTURE`, même si sa génération de connexion ou sa route transport/adaptateur/epoch/protocole/CAN ID ne correspondait plus à la session active. Le statut de comparaison pouvait aussi comparer un baseline à lui-même.
- Correction : séparation entre `retainedOsCapture`, `currentOsCapture` et `historicalOsCapture`. Une capture n'est courante que si son identité correspond à `gmlanIdentity`, sa génération de connexion est actuelle et son snapshot de route correspond encore au manager. Sinon elle reste exportée comme historique, avec rôle explicite et statut de route. La garde d'export revérifie la route jusqu'à `beforePublish`. Le même objet baseline/current reçoit un statut distinct et n'est pas comparé à lui-même.
- Fichiers étudiés : `CalibrationViewModel.kt`, `FlexFuelSnapshotWiringTest.kt`, `Lfx2012IdentityComparison.kt` et `BluetoothObdManager.kt`.
- Fichiers modifiés : `CalibrationViewModel.kt`, `FlexFuelSnapshotWiringTest.kt`, `FLEXFUEL_LFX2012_OBD_PARAMETER_WORKFLOW_FR.md` et présent journal.
- Revue statique : capture courante avec route identique ; route devenue obsolète avant export ; route changée pendant la préparation du fichier ; capture sans provenance complète ; baseline seule ; baseline et capture distinctes ; même objet épinglé et courant ; capture conservée historique après déconnexion. Contrat statique ajouté, non exécuté.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : vérifier les transitions de baseline sur les changements de VIN, de compte et de profil, puis finaliser les derniers raccordements FlexFuel.

## 28 décembre 2026 — correction de la garde de publication de l'export OSID

- La revue du diff publié de `fdab9acc` a détecté une conjonction `&&` manquante entre la vérification du baseline inchangé et la vérification de route courante dans `current()`.
- Correction appliquée immédiatement avant toute exécution de test/build : la garde de publication reste une chaîne de conditions booléennes valide et continue de revalider la route jusqu'à `beforePublish`. Le contrat statique d'export vérifie désormais explicitement cette conjonction.
- Fichiers modifiés : `CalibrationViewModel.kt`, `FlexFuelSnapshotWiringTest.kt` et présent journal. Aucun test, build, compilation ou CI exécuté.
- Revue statique refaite sur la garde `current()`, les filtres `retained/current/historical`, les statuts de comparaison et les trois emplacements JSON d'identité.

## Publications complémentaires — 28 décembre 2026

- `7bd53f512da2857f224c841bb5c9de7ffd5ff15c` — `fix(flexfuel): verify current route before pinning OSID`.
- `fdab9accda7626ec1cb1cff18b46204b802bb9e5` — `fix(flexfuel): preserve stale OSID captures as historical exports`.
- `37306996763734c0056faa97d1bf985c2a34aad5` — `fix(flexfuel): keep OSID export guard valid`.
- Issue #143 mise à jour avec ces trois commits et le maintien explicite de l'absence de capture UDS profilée complète. Issue #142 reste ouverte, sans nouvelle preuve d'adresse mémoire ECU.
- PR #139 reste ouverte, en brouillon et non fusionnée ; branche `chore/unified-ci`, HEAD `37306996763734c0056faa97d1bf985c2a34aad5`.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase ou merge exécuté.

## 28 décembre 2026 — audit des transitions de baseline et des actions exposées FlexFuel

- Transitions vérifiées : `onAccountSessionChanged` incrémente la génération de compte et appelle `clearVehicleEvidence` ; les changements de véhicule/VIN passent également par ce nettoyage et effacent les baselines locales. Les changements de niveau de licence/profil invalident les preuves courantes ; un baseline OSID déjà épinglé reste une référence historique lorsque le niveau reste Premium. Une déconnexion simple invalide l'identité courante mais conserve le rapport VAT comme historique et le baseline OSID séparé.
- Raccordements d'interface vérifiés de `CamaroDiagApp` jusqu'à `MainViewModel` / `CalibrationViewModel` : lecture Mode 09, lecture GMLAN, lecture/annulation VAT, épinglage/effacement des baselines OSID et identité, relevé carburant 2012, arrêt, épinglage/effacement du relevé et export. Chaque bouton d'action affiché possède un callback réel.
- Le champ `manualServiceNumber` est une transcription locale `remember(selectedVin)` limitée à la carte 2012 ; il n'envoie aucune commande, n'est pas persisté ni partagé et ne sert qu'à l'évaluation documentaire de famille. Aucun bouton de lecture/écriture fictif n'est exposé dans le panneau FlexFuel.
- Le panneau FlexFuel affiche le statut ciblé mais n'expose aucune écriture OBD : les paramètres HP Tuners/BIN restent des observations de calibration et `NOT_ATTEMPTED_NO_VERIFIED_ECU_ADDRESS_MAP` reste explicite. Les issues #142 et #143 demeurent ouvertes et ne bloquent pas les autres travaux logiciels 2.1.2.
- Fichiers étudiés : `CamaroDiagApp.kt`, `CalibrationWorkspaceScreen.kt`, `FlexFuelIdentityAuditPanel.kt`, `FlexFuelObdParameterStatusPanel.kt`, `FlexFuelObdParameterTransaction.kt`, `MainViewModel.kt`, `VehicleViewModel.kt`, `ConnectionViewModel.kt` et `CalibrationViewModel.kt`.
- Aucun code modifié dans cette revue. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : revue finale de la séparation entre le parcours OBD ciblé et le parcours firmware complet, puis reprise des corrections 2.1.2 déjà identifiées pour la console CAN, le kilométrage et le pilotage.

## 28 décembre 2026 — revue de séparation OBD ciblé / calibration firmware

- `FlexFuelObdParameterPlan` reste un plan de statut/documentation : `implementsEcuWrite=false`, exigences de profil exact, identité complète et qualification indépendante ; les offsets BIN et libellés HP Tuners ne sont jamais transformés en DID/adresses ECU.
- `FlexFuelObdParameterTransaction` contient le moteur transactionnel de sécurité (identité exacte, route physique réservée, backup durable, consentement distinct, relecture et résultat explicite), mais `qualifiedEditorNumbers` reste vide et aucune définition OEM de production n'est installée. Aucun appel de production ni bouton d'écriture FlexFuel n'est raccordé dans le panneau d'identité/statut.
- Le parcours calibration/fichier/DoIP reste distinct du plan OBD ciblé FlexFuel ; aucune des sept correspondances BIN n'est utilisée pour déclencher un service de programmation ou une écriture mémoire. La validation physique ultérieure ne bloque pas la préparation logicielle.
- Cette revue confirme la limite logicielle actuelle : les lectures d'identité et VAT documentées sont raccordées ; les écritures ciblées attendent toujours une qualification OEM indépendante des adresses/procédures (issues #142/#143). Aucun bouton fictif n'est ajouté pour masquer cette limite.
- Aucun code modifié dans cette revue. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : reprendre le lot de correction CAN console déjà identifié pour 2.1.2, après analyse complète du cycle de sélection du mode de communication, démarrage, annulation et restauration du profil OBD.

## 28 décembre 2026 — revue de clôture logicielle du parcours CAN (#137)

- Issue #137 et ses deux commentaires relus. Les correctifs de sélection manuelle, de refus passif, de restauration et de séparation OBD standard/TX/capture passive étaient déjà présents sur la branche ; aucune réécriture du parcours n'est justifiée.
- Revue de bout en bout : `CamaroDiagApp` → `CanSnifferScreen` → `CanConsoleViewModel.startSelectedCanMonitor` / `startCanMonitor` → `BluetoothObdManager.captureCanMonitor` → restauration/validation du profil → `stopCanMonitor` / annulation → publication de l'historique et export.
- Contrôles confirmés : profil automatique par défaut ; sélection manuelle conservée ; profil de capture passive séparé du profil TX ; le refus ELM `ATMA` ne bascule pas vers `STM` ; le canal OBD standard et les requêtes restent distincts de la capture ; récupération adaptateur accessible sans réactiver une capacité non admise ; états RESTORING/refus/liaison perdue ; admission bornée ; arrêt et restauration non annulables ; déconnexion contrôlée si restauration impossible ; aucun RX ne conserve le moniteur actif avec Stop disponible.
- Contrats statiques déjà présents dans `CanConsolePrimaryActionsTest.kt` couvrent notamment refus, profil manuel, admission, absence de RX, annulation pendant setup, restauration, OBD standard, export incomplet et récupération. Ils n'ont pas été exécutés. Aucun test matériel ni CI lancé.
- Issue #137 reste ouverte : la partie logicielle est couverte par le code et les contrats statiques existants ; la recette physique ELM et la campagne de validation sont reportées au jalon 2.1.2 conformément à la règle de non-test actuelle. Aucun changement de code n'a été nécessaire dans cette revue.
- Prochaine action : reprendre l'audit des menus Kilométrage et Pilotage/Direction, en suivant leurs callbacks depuis `CamaroDiagApp` et `MainViewModel` jusqu'aux ViewModels et services réellement appelés.

## 28 décembre 2026 — revue des menus Kilométrage et Pilotage

- Issue #138 et commentaires relus. `DiagTab.MILEAGE` est raccordé à `MileageScreen` et à `MileageViewModel.runMileageAudit` : audit standard automatique lorsque la session est libre, rapport explicite même si le canal standard est indisponible, historique vérifié séparé, inventaire BCM/IPC, exploration manuelle, export et arrêt. La valeur numérique n'est publiée que pour PID A6 annoncé par le répondant ayant corroboré le VIN ; PID D3 reste brut et BCM/IPC restent « non lus » sans profil DID/adressage validé. L'écran affiche un état « aucun kilométrage vérifié » et les raisons, il n'est pas vide dans le code actuel.
- Issue #60 et commentaires relus. `DiagTab.CONTROL` appelle `VehicleControlsScreen` ; `VehicleControlCatalog.forVehicle` retourne les huit fonctions carrosserie et les dix-huit fonctions HVAC. L'écran affiche leurs états `NOT_IMPLEMENTED` et les explications, ainsi que le scan standard, la sonde BCM lecture seule et le test EVAP actif soumis aux droits propriétaire et à la double confirmation. Aucun callback `onExecuteVehicleControl` de commande carrosserie/HVAC n'est fourni en production ; aucun actionneur n'est déclaré disponible sans profil OEM exact, conditions, retour à l'état normal et qualification banc/véhicule.
- Ces deux menus sont raccordés et présentent désormais des informations de diagnostic/état. Le besoin de kilométrage propriétaire et les commandes physiques de carrosserie/HVAC restent bloqués par des identifiants/procédures OEM non qualifiés ; ne pas inventer de DID ni de trames. Issues #138 et #60 restent ouvertes.
- Fichiers étudiés : `MileageViewModel.kt`, `ControlViewModel.kt`, `CamaroDiagApp.kt`, `VehicleControl.kt`, `MileageRecoveryWiringTest.kt`, `PilotageWiringTest.kt`, `VehicleControlCatalogAvailabilityTest.kt` et les issues #138/#60.
- Aucun code modifié dans cette revue. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release.
- Prochaine action : vérifier la répartition effective des responsabilités entre `MainViewModel` et les ViewModels de menus déjà créés, puis reprendre uniquement les raccordements réellement incomplets sans déplacer mécaniquement des états partagés.


## 29 décembre 2026 — audit de continuité MainViewModel et des déclencheurs de validation

- Reprise vérifiée sur la branche existante `chore/unified-ci` et la PR #139 (ouverte, brouillon, non fusionnée, base `main`). La comparaison depuis le dernier HEAD documenté `37306996763734c0056faa97d1bf985c2a34aad5` montre cinq commits supplémentaires, limités au journal ; aucun changement applicatif ultérieur n'est donc présumé à partir de ces commits.
- Le journal a été relu jusqu'à sa dernière entrée du 28 décembre. Les issues #142 et #143 ont été relues : elles restent ouvertes avec leurs limites OEM respectives ; aucune nouvelle preuve ne justifie de les fermer ou de réintroduire une lecture mémoire 0x23.
- Revue de `MainViewModel.kt` et des ViewModels de menus : le fichier principal est actuellement de 2 199 lignes (et non plus le fichier monolithique historique d'environ 9 098 lignes). Les dix ViewModels prévus existent : CAN, calibration, véhicule, kilométrage, OBD Scan, connexion, modules, télémétrie, DTC et pilotage. `MainViewModel` conserve principalement l'orchestration transversale (compte/licence, génération de session, admission diagnostic, invalidation multi-menus, façade de compatibilité et arrêt global). Les responsabilités ne doivent pas être redistribuées mécaniquement : plusieurs opérations dépendent volontairement des mêmes gardes et états de session.
- Cycle de vie statiquement examiné : les opérations des ViewModels secondaires examinées sont lancées dans le contexte du `host` via `with(host)` ou explicitement via `host.viewModelScope` ; `MainViewModel.onCleared()` capture les jobs de diagnostic, prend les jobs CAN pour arrêt, invalide la génération de connexion, dispose le journal CAN et coordonne l'annulation/nettoyage avant déconnexion. Aucun défaut de scope enfant indépendant n'a été démontré dans ce parcours ; aucune correction spéculative n'a été apportée.
- Workflows GitHub relus : `.github/workflows/pull-request-validation.yml` n'expose que `workflow_dispatch` et appelle le workflow de validation groupée ; `pr-unit-tests.yml` et `connectors-ci.yml` sont des workflows réutilisables (`workflow_call`). Le workflow de release est également déclenché explicitement et exige `main`. Aucun workflow de validation automatique sur push/PR n'a été identifié dans les fichiers examinés. Aucun workflow n'a été lancé.
- Le banc `FirstWriteLoopbackBench` utilise le simulateur TCP local et un octet RAM fictif `F200`, explicitement marqué synthétique ; il ne constitue pas un essai sur firmware utilisateur ni une validation physique ECU. Il ne doit pas être présenté comme tel.
- Fichiers étudiés : `MainViewModel.kt`, `CamaroDiagApp.kt`, `CanConsoleViewModel.kt`, `CalibrationViewModel.kt`, `VehicleViewModel.kt`, `MileageViewModel.kt`, `ObdScanViewModel.kt`, `ConnectionViewModel.kt`, `ModulesViewModel.kt`, `LiveTelemetryViewModel.kt`, `DtcViewModel.kt`, `ControlViewModel.kt`, `FunctionalTestsViewModel.kt`, `FirmwareUpdatesViewModel.kt`, `OwnerSimulatorViewModel.kt`, `FirstWriteBench.kt` et les quatre workflows de validation/release cités ci-dessus.
- Aucun fichier applicatif modifié. Aucun test, build, compilation, CI, communication ECU, écriture ECU, action Firebase, merge ou release. Cette entrée consigne une revue statique, pas une validation d'exécution.
- Prochaine action : poursuivre sur un défaut fonctionnel 2.1.2 démontré dans le parcours de détection/admission de protocole commun, en suivant les appels depuis l'interface et les ViewModels jusqu'au sélecteur de route et aux transports, sans modifier la répartition des responsabilités déjà établie.

## 29 décembre 2026 — audit de l'admission de protocole J2534 et détection automatique

- Reprise effectuée sur le HEAD c5ae2690381ef3fe9ab0b4cbe589bd3073fce4fe. Le journal, la PR #139, les issues #142/#143 et les fichiers de connexion concernés ont été relus avant intervention.
- Revue du parcours ELM Bluetooth/USB/Wi-Fi : probeConnectedAdapterLocked applique ATSP 0, demande 0100, lit ATDPN, décode le PID 00 selon le protocole annoncé et ne conserve le protocole observé que si la réponse positive est complète. Le choix automatique est donc déjà présent sur ce chemin.
- Lacune démontrée sur le chemin J2534 : CalibrationWorkspaceScreen initialise udsCanProtocol à 33 et exige un numéro explicite ; J2534BridgeConnectionForm.parse refuse l'absence de profil ; ConnectionViewModel.connectJ2534Bridge transmet un profil fixe ; J2534BridgeTransport.connect et BridgeServer ouvrent/confirment un seul canal physique. Le mode manuel est actuellement le seul mode de connexion du pont et n'est pas présenté comme un choix avancé après détection.
- Distinction importante : ObdCanProtocolDetection côté PC détecte OBDonUDS/J1979 sur un lien ISO-TP déjà ouvert. Il ne détecte pas le protocole physique J2534, le débit ni la largeur CAN. Un simple succès de PassThruConnect ou un ACK du driver ne constituerait pas une détection ECU.
- Issue #144 créée : [2.1.2][J2534] Ajouter une détection automatique du profil physique avec sélection manuelle avancée. Elle décrit le parcours à compléter, les critères de corrélation ECU, les essais de découverte strictement lecture seule et bornés, la conservation de provenance/epoch et le maintien de la sélection manuelle en secours. Aucun doublon des issues #142/#143.
- Fichiers étudiés : CalibrationWorkspaceScreen.kt, ConnectionViewModel.kt, J2534BridgeConnectionForm.kt, J2534BridgeConnectionPreflight.kt, J2534BridgeTransport.kt, BluetoothObdManager.kt, BridgeServer.cs, ObdCanProtocolDetection.cs, DiagnosticRouteSelector.kt, ElmObdSessionProfile.kt et leurs contrats statiques associés.
- Aucun code applicatif modifié dans cette revue : la détection J2534 exige un parcours coordonné Android/PC et une méthode de découverte physique confirmée ; ne pas masquer ce manque en choisissant automatiquement le profil 33 ou en interprétant un ACK driver comme une réponse ECU.
- Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, action Firebase, merge ou release.
- PR #139 reste ouverte, en brouillon et non fusionnée. Issue #144 est ouverte et rattachée au périmètre 2.1.2.
- Prochaine action : poursuivre l'audit du chemin d'admission commun côté transports ELM/J2534 et déterminer si un défaut plus circonscrit peut être corrigé sans inventer de profil physique ni modifier l'architecture de détection avant sa conception complète.

## 29 décembre 2026 — audit du mécanisme J2534 de découverte partiellement préparé

- Reprise vérifiée sur le HEAD 225469dd25c4f6be0acd327a852ee5eb60b0a3e2, PR #139 toujours ouverte, brouillon et non fusionnée, branche chore/unified-ci.
- L'audit croisé Android/Windows confirme que le chemin ELM a déjà une négociation automatique effective : ATSP 0, interrogation physique Mode 01 PID 00, lecture ATDPN, puis conservation du protocole observé seulement si la réponse positive est complète et décodable. Les essais ATTP restent des observations de capacité adaptateur et ne remplacent pas cette preuve.
- Découverte complémentaire côté pont J2534 : J2534Device.Open(..., automaticDiscovery = false) contient déjà un traitement spécifique des rejets de profil du pilote via DiscoveryProfileRejectedException et IsDiscoveryProfileRejection (statuts PassThruConnect 0x03, 0x06, 0x19). Ce traitement ne concerne que le rejet de configuration par le pilote ; il ne constitue pas une détection de réponse ECU.
- Le raccordement n'existe pas encore : BridgeServer traite l'opération open en appelant device.Open(requestId, responseId, can29, protocolNumber) sans activer automaticDiscovery, puis renvoie les paramètres du canal ouvert. Android impose toujours un numéro de profil explicite dans J2534BridgeConnectionForm.parse, initialise udsCanProtocol à 33 dans l'écran et transmet un profil unique via ConnectionViewModel / J2534BridgeTransport.connect.
- Le transport Android vérifie la confirmation du pont sur le caractère read-only, les CAN IDs et le numéro de profil, mais cette confirmation reste une confirmation du canal pilote/pont ; aucune réponse ECU positive corrélée n'est produite par l'ouverture elle-même. Le détecteur PC ObdCanProtocolDetection intervient sur un lien ISO-TP déjà ouvert et ne découvre pas le profil physique J2534.
- Conséquence : ne pas simplement passer automaticDiscovery = true ni choisir le profil 33 par défaut. Une détection réelle doit coordonner l'essai borné des profils compatibles, la largeur CAN/IDs, la fermeture contrôlée de chaque canal candidat, une réponse ECU strictement lecture seule et corrélée, la provenance de l'échange et les gardes d'epoch Android/Windows. Les profils SW-CAN exigent en outre leur configuration physique dédiée. Ce raccordement est une décision architecturale inter-processus ; aucun changement applicatif n'est engagé avant présentation de cette architecture à l'utilisateur.
- Issue #144 complétée par un commentaire de suivi décrivant le mécanisme existant et sa limite exacte. Les issues #142 et #143 restent inchangées ; aucune preuve nouvelle ne qualifie une adresse ECU ou une identité UDS complète.
- Fichiers étudiés dans cette reprise : J2534BridgeConnectionForm.kt, J2534BridgeConnectionPreflight.kt, J2534BridgeTransport.kt, ConnectionViewModel.kt, CalibrationWorkspaceScreen.kt, BluetoothObdManager.kt, BridgeServer.cs, J2534Device.cs et ObdCanProtocolDetection.cs.
- Aucun fichier applicatif modifié. Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, action Firebase, merge ou release.
- Prochaine action : présenter la conception du raccordement de découverte J2534 automatique avec sélection manuelle avancée pour décision, puis reprendre les corrections 2.1.2 indépendantes de cette décision. La détection ELM existante ne doit pas être réécrite.

## 29 décembre 2026 — audit transversal des quatre composants de connexion

- Relecture statique complémentaire du périmètre Android / CamaroDiagConnector / pont Windows / pont Linux sur la branche `chore/unified-ci`. Cette entrée complète l'audit J2534 précédent ; elle ne prétend pas qu'une intégration inter-composants existe déjà.
- **CamaroDiag Android :** les transports ELM existants couvrent déjà des connexions directes selon le matériel (USB, Bluetooth et Wi-Fi). Le chemin dédié CamaroDiagConnector est distinct : `CamaroDiagConnectorDiscovery` ouvre un canal USB à 115200 bauds et n'effectue que PING/CAPS/STATUS. Son rapport déclare explicitement `authenticated=false` et `vehicleAccessAllowed=false`; il ne crée pas de session diagnostique. `CamaroDiagConnectorBinaryDiscovery` est également limité à la découverte CD/1.
- **Firmware CamaroDiagConnector :** `connectors/docs/PROTOCOLE.md` confirme que le firmware ESP32-S3 ASCII ne fournit que PING/CAPS/STATUS et qu'aucun opcode d'accès au bus ou à la mémoire véhicule n'existe. La variante binaire expérimentale expose les mêmes seules opérations. Les capacités annoncées sont explicitement désactivées : HS-CAN, SW-CAN, lecture/écriture EEPROM, flash ECU et J2534. Le protocole public et son CRC ne constituent pas une authentification.
- **Hôte Android du Connector :** `connectors/host/android/.../BinaryDiscovery.kt` implémente uniquement le dialogue de découverte CD/1 sur une interface Link abstraite. Les réponses canoniques confirment un périphérique prototype sans accès ECU ; aucun transport diagnostique USB/Bluetooth/Wi-Fi n'est défini par cette classe.
- **Pont Windows :** `J2534BridgeTransport` utilise une liaison TLS épinglée vers `BridgeServer`. Le formulaire Android exige encore un profil numérique explicite parmi 33/34/35/36/63/64. `BridgeServer` appelle `J2534Device.Open` avec ce profil unique. Le paramètre `automaticDiscovery` de `J2534Device.Open` ne fait que classifier certains rejets PassThruConnect ; il n'énumère pas les profils et ne prouve aucune réponse ECU. La lacune #144 reste donc entière.
- **Pont Linux :** `connectors/host/linux-native` est un outil natif C++20 distinct, avec CLI, interface Qt et packaging Debian multi-architecture documenté. Les voies déjà présentes comprennent notamment SocketCAN/ISO-TP et des acquisitions série USB CU/2/CU/3 sous contrats firmware spécifiques. Le README qualifie explicitement la migration de partielle : plusieurs outils et contrats historiques restent à migrer ; le paquet n'est pas une parité complète du pont Windows/J2534. Les transports Bluetooth/Wi-Fi et une passerelle réseau Android équivalente au serveur Windows ne sont pas établis par les fichiers examinés.
- **Contrat transversal :** la découverte publique du Connector ne doit pas être promue en capacité diagnostique. Les capacités doivent provenir d'un échange de session sécurisé et d'un transport réellement implémenté ; chaque transport doit conserver son identité, sa génération, ses réponses corrélées et ses limites propres.
- **Limite de conception à résoudre avant implémentation Connector :** les fichiers actuels identifient un ESP32-S3 prototype, mais ne documentent pas un transceiver CAN/SW-CAN monté, le câblage, les interfaces radio réellement présentes ni les capacités électriques du matériel final. Aucun accès ECU ne peut être ajouté de façon sûre en inventant ces caractéristiques.
- Aucun code applicatif ou firmware modifié dans cet audit. Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, action Firebase, merge ou release.
- Prochaine action : arrêter le contrat de découverte J2534 automatique sur des IDs CAN explicitement fournis et une réponse ECU positive corrélée (sans balayage d'identifiants ni choix arbitraire), puis obtenir les caractéristiques matérielles exactes du CamaroDiagConnector avant d'implémenter son transport véhicule. Les travaux Android/Linux indépendants peuvent continuer sans prétendre à une compatibilité Connector encore absente.

## 29 décembre 2026 — premier raccordement de l'autodétection J2534 Android ↔ pont Windows (#144)

- Architecture approuvée par l'utilisateur. Implémentation commencée et raccordée sur la branche existante `chore/unified-ci`, sans modifier le mode manuel.
- **Pont Windows / J2534Device.cs :** ajout de `OpenAutomatic`. Les IDs TX/RX restent explicitement fournis. Le mécanisme vérifie les deux profils HS-CAN compatibles avec la largeur (33/35 pour 11 bits ; 34/36 pour 29 bits), un par un. Il ne balaie aucun ID CAN. Chaque canal candidat est fermé avant le suivant. Le profil n'est accepté que sur réponse complète et corrélée au service OBD Mode 01 PID 00, exactement `41 00` sur six octets. Les deux candidats sont examinés ; zéro ou plusieurs candidats positifs refusent l'autodétection. Un candidat unique est rouvert et confirmé à nouveau avant publication. Seuls les rejets PassThruConnect classifiés 0x03/0x06/0x19 permettent d'essayer le candidat suivant ; une erreur native non classifiée interrompt la procédure.
- **Annulation :** `ExchangeCore` accepte un garde de validité vérifié avant transmission et entre les lectures J2534 bornées. Le pont contrôle la fermeture de la socket client au fil des lectures (maximum une tranche de 250 ms), puis ferme le canal candidat si Android annule ou se déconnecte.
- **BridgeServer.cs :** le sentinelle `protocolNumber=0` désigne le mode automatique. Le pont retourne le protocole réellement retenu, les IDs, la requête brute `0100`, la réponse brute et l'ID répondant. Le mode manuel conserve son comportement antérieur.
- **Android :** `J2534BridgeConnectionForm` et `J2534BridgeConnectionPreflight` acceptent le sentinelle 0 en préservant la validation des IDs. `J2534BridgeTransport` exige une preuve automatique exacte (mode auto, réponse positive, protocole compatible avec la largeur, payload `0100`, réponse `4100` complète, répondant égal à l'ID configuré), conserve le protocole négocié et la preuve dans la session. Le scope mémoire n'est jamais activé par le mode automatique. `BluetoothObdManager` publie le protocole réel négocié dans l'état de connexion afin que les opérations ultérieures ne voient jamais le sentinelle 0.
- **Interface :** `CalibrationWorkspaceScreen` propose une case « détection automatique » cochée par défaut ; le choix de profil reste accessible en désactivant cette case. Les ressources FR/EN ont été ajoutées.
- **Contrats statiques :** ajout d'un cas de formulaire Android acceptant le sentinelle automatique en 11/29 bits et d'assertions PC sur les candidats 11/29 bits. Les fichiers de tests ont été modifiés mais aucun test n'a été exécuté.
- **Fichiers modifiés :** `J2534Device.cs`, `BridgeServer.cs`, `J2534BridgeTransport.kt`, `J2534BridgeConnectionForm.kt`, `J2534BridgeConnectionPreflight.kt`, `BluetoothObdManager.kt`, `CalibrationWorkspaceScreen.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values-fr/strings.xml`, `BridgeSelfTests.cs`, `J2534BridgeConnectionFormTest.kt`.
- **Limites explicites :** l'autodétection est actuellement limitée aux profils HS-CAN 33/35 et 34/36 et aux paires physiques admises par la politique OBD standard. SW-CAN (63/64) reste manuel en raison de la configuration de broches J1962. Les paires non standard sans réponse OBD PID 00 ne sont pas automatiquement qualifiées. Les profils de lecture mémoire préconfigurés refusent l'autodétection. La preuve est conservée dans la session transport et affichée à la connexion ; son intégration aux exports et historiques persistants reste à réaliser. Issues #142 et #143 inchangées.
- **Revue statique des effets secondaires :** fermeture des canaux entre essais, garde de session pendant la découverte, invalidation de la preuve à la déconnexion/reconnexion, conservation du protocole réellement négocié dans le gestionnaire, non-réutilisation du sentinelle 0 par les routes UDS, refus du scope mémoire non lié. Aucune modification Firebase.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, actionnement, merge ou release. Il s'agit d'une implémentation statiquement relue, pas d'une validation d'exécution ou matérielle.
- Issue #144 mise à jour et maintenue ouverte.
- Prochaine action : intégrer la preuve de découverte à la métadonnée persistante de session et aux exports concernés, puis reprendre la matrice des chemins Linux/Android directs et via pont sans annoncer de compatibilité non raccordée.

## 29 décembre 2026 — correction du repli manuel J2534 dans l'interface

- La première version de l'interface réutilisait la liste de profils UDS dépendante du transport actif ; celle-ci pouvait ne pas contenir les profils du pilote Windows à connecter. Cette dépendance rendait le repli manuel incomplet dans certains états.
- Ajout d'un état dédié `j2534ManualProfile` et d'un menu manuel autonome proposant les six profils déjà supportés par le pont. Il n'est affiché que lorsque la case d'autodétection est désactivée. La validation des IDs est recalculée selon ce profil dédié.
- La liste de profils UDS des opérations diagnostiques Android reste inchangée. Les libellés EN/FR sont présents.
- Fichiers modifiés : `CalibrationWorkspaceScreen.kt`, `values/strings.xml`, `values-fr/strings.xml`.
- Aucun test, build, compilation, CI ou accès ECU exécuté.


## 29 décembre 2026 — première persistance de la preuve de découverte J2534 dans l'export d'identité

- **BluetoothObdManager :** ajout de `captureJ2534ProfileDiscoveryEvidence()`. Le getter ne publie la preuve que si le pont J2534 exact est toujours le transport actif, connecté, physique et non simulé. Il recoupe protocole réellement négocié, largeur CAN et IDs TX/RX avec la preuve de transport. Les connexions manuelles, les sessions fermées et les états de simulation ne produisent aucune preuve de découverte.
- **CalibrationViewModel / export JSON d'identité ECU :** capture séparée de la preuve J2534 et de la métadonnée de route au début de l'export. Le garde d'export vérifie que la même route et la même preuve sont encore courantes avant publication ; une reconnexion, une déconnexion ou un changement de transport annule la publication au lieu de réutiliser une preuve obsolète.
- Le JSON ajoute `j2534ProfileDiscovery` avec IDs, protocole, requête/réponse brutes, epoch de transport et provenance. Le champ indique explicitement `ecuIdentityEstablished=false` : une réponse PID 00 prouve le profil de communication, pas l'identité du calculateur. En l'absence de preuve auto courante, l'export indique `NO_CURRENT_AUTOMATIC_DISCOVERY_EVIDENCE`, sans reprendre une capture historique.
- **Revue statique :** les gardes de génération de compte, véhicule, connexion et identité déjà présents restent actifs ; la preuve J2534 est un champ distinct des preuves Mode 09 et GMLAN. Aucun champ ECU n'est inféré depuis le profil. Le mode manuel reste sans preuve auto.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`.
- Limite restante : la preuve est maintenant persistée dans l'export JSON d'identité, mais pas encore dans les enregistrements historiques de sessions OBD/FlexFuel ni dans tous les exports de diagnostic. Ce premier raccordement ne clôt donc pas l'issue #144.
- Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release. La revue est statique uniquement.
- Prochaine action : propager la même preuve session-scoped aux historiques d'acquisition concernés, puis vérifier les exports OBD génériques sans mélanger les sessions ni les transports.


## 29 décembre 2026 — preuve J2534 liée aux historiques FlexFuel et à leur export détaillé

- **Modèle de session — `Lfx2012FuelSessionHistory.kt` :** `SessionIdentity` conserve désormais, en option, la preuve `J2534ProfileDiscoveryEvidence` et l'epoch de transport associé. Les invariants refusent une preuve sans epoch, un epoch sans preuve, l'attachement à une source autre que J2534 et les profils/payloads qui ne correspondent pas au contrat de découverte en lecture seule. Les identités historiques ELM et J2534 manuel restent valides sans ces champs.
- **Acquisition — `CalibrationViewModel.kt` :** capture de la route et de la preuve au début de la lecture FlexFuel. Pour une route J2534, la route et la preuve sont recapturées après l'acquisition ; toute différence (déconnexion, reconnexion, remplacement de transport/profil) invalide la publication. La preuve et l'epoch ne sont ajoutés à l'identité historique que pour une acquisition J2534 possédant réellement une preuve automatique. La génération compte/véhicule/connexion/licence et les contrôles VIN/répondant préexistants restent en place.
- **Export — `Lfx2012FuelHistoryCsv.kt` :** l'export détaillé ajoute des lignes de métadonnées dans la section `EVIDENCE_SUMMARY` existante : statut (profil confirmé dans la session, J2534 manuel/indisponible ou non applicable), epoch, IDs CAN, numéro de protocole et payloads bruts requête/réponse. Il marque explicitement `ecu_identity_established=false`. Aucune donnée ECU n'est inférée de la preuve de transport. Les lignes restent liées à l'identité commune déjà imposée par le modèle d'historique ; les historiques mélangés restent refusés.
- **Fichiers modifiés :** `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelSessionHistory.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelHistoryCsv.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, et ce journal. Le getter de preuve ajouté précédemment dans `BluetoothObdManager.kt` et l'export JSON d'identité restent le point de capture déjà raccordé.
- **Revue statique :** les constructeurs existants conservent leurs valeurs par défaut ; le chemin d'export détaillé possède déjà une ligne par observation et des lignes `EVIDENCE_SUMMARY`, réutilisées sans changer le schéma CSV ni fusionner des sessions. Les connexions ELM et les profils J2534 manuels n'obtiennent pas de preuve automatique. Le changement de session pendant la lecture est contrôlé avant l'ajout à l'historique.
- **Limites restantes :** cette intégration couvre l'historique FlexFuel et son export CSV détaillé, ainsi que l'export JSON d'identité précédent. Elle ne couvre pas encore les exports OBD génériques ni les historiques génériques de sessions. L'issue #144 reste ouverte tant que le parcours complet des exports et de la session J2534 n'est pas achevé et revu.
- Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release. Aucun fichier de tests n'a été exécuté ; revue statique uniquement.
- **Prochaine action :** examiner les modèles d'historique et d'export OBD génériques pour déterminer lesquels sont réellement session-scoped, puis propager la même preuve uniquement dans les exports dont le transport et l'epoch sont garantis ; ensuite reprendre les chemins Android directs, CamaroDiagConnector et Linux.


## 29 décembre 2026 — matrice de compatibilité des quatre chemins de connexion 2.1.2

- **Continuité vérifiée :** journal relu avant intervention ; branche `chore/unified-ci` présente ; PR #139 ouverte, en brouillon et non fusionnée, HEAD `489fc228e9b8501d972d43bf3004df200b8a4819` avant ce lot. Issues #142, #143 et #144 restent ouvertes.
- **Android — revue statique :** les transports directs sont séparés dans le code : Bluetooth classique ELM/STN, USB série ELM/STN, Wi-Fi TCP et BLE OBDLink spécifique. Le BLE n'est pas générique. Le parcours USB CamaroDiagConnector est une découverte séparée et ne doit pas être traité comme ELM.
- **CamaroDiagConnector — revue statique :** les firmwares ASCII et CD/1 exposent PING/CAPS/STATUS seulement ; les capacités CAN/EEPROM/flash/J2534 sont explicitement désactivées. Le client Android conserve `vehicleAccessAllowed=false`. Le CRC CD/1 ne constitue pas une authentification. Aucun transport ECU réel ne peut être annoncé.
- **Pont Windows — revue statique :** le backend J2534 dépend des DLL et pilotes du fournisseur Windows. L'autodétection raccordée demeure limitée aux profils HS-CAN 11/29 bits et aux IDs explicites, avec confirmation par réponse PID 00 complète/corrélée. SW-CAN reste manuel ; PID 00 n'établit pas l'identité ECU.
- **Pont Linux — revue statique :** le dépôt possède un moteur C++20, une CLI, une interface Qt optionnelle, un paquetage Debian et des backends SocketCAN/DoIP pour des parcours définis. Le README qualifie explicitement le pont de partiel. Le contrat Android ↔ serveur Linux équivalent au pont Windows n'est pas établi ; J2534 Linux n'est pas démontré. Les DLL Windows ne sont pas réutilisables par hypothèse.
- **Nouveau document :** `docs/CONNECTION_COMPATIBILITY_2_1_2.md`, matrice des chemins, capacités, limites et décisions de cohérence des quatre composants. Il distingue « implémenté logiciel », « conditionnel », « découverte uniquement », « partiel » et « non établi » ; ne transforme pas « non vérifié » en « incompatible ».
- **Effets secondaires examinés :** séparation USB Connector/ELM, pas d'activation de capacités à partir de PING/CAPS, distinction BLE spécifique, pas de claim J2534 Linux, pas de fusion des sessions/protocoles et maintien des chemins Android directs.
- **Limites / décisions restantes :** le contrat commun Android↔Linux et le partage avec le protocole TLS Windows nécessitent une décision architecturale préalable ; ne pas créer un serveur concurrent ni dupliquer le protocole avant de présenter cette décision. Le Connector nécessite un firmware et un backend RX/TX réels, actuellement non fournis par les capacités déclarées.
- **Commits :** document de matrice créé dans `bfc7679b6949a18cf2011a3dcadb5bd6176c119a`. Journal mis à jour dans le commit suivant. PR #139 reste l'axe ; aucun merge.
- **Validation :** revue statique uniquement. Aucun test, build, compilation, CI, communication ECU, essai matériel, écriture, actionnement ou changement Firebase.
- **Prochaine action précise :** reprendre le raccordement des preuves de transport aux autres historiques uniquement lorsqu'ils sont réellement session-scoped ; en parallèle, préparer la décision de contrat du pont Linux (réutilisation du protocole TLS Android/Windows ou adaptation versionnée du contrat) avant toute modification architecturale. Examiner les chemins Android directs indépendamment.


## 29 décembre 2026 — correction de l'interprétation des capacités CamaroDiagConnector

- **Correction explicite :** aucune consigne utilisateur ne demandait de désactiver les capacités ECU du Connector. La revue précédente a constaté les drapeaux disabled déjà présents dans le firmware et les refus Android, mais les a présentés à tort comme une limitation acceptable de la cible produit.
- **Preuves source :** connectors/firmware/esp32s3/src/main.cpp répond actuellement avec HS-CAN, SW-CAN, EEPROM read/write, ECU flash et J2534 à disabled ; connectors/docs/PROTOCOLE.md documente seulement PING/CAPS/STATUS ; CamaroDiagConnectorDiscovery.kt fixe vehicleAccessAllowed=false et rejette toute capacité différente du prototype ; le client CD/1 impose les mêmes réponses canoniques.
- **Décision produit corrigée :** CamaroDiagConnector doit disposer de la pleine capacité ECU prévue par le produit. Le bridage du firmware de prototype n'est pas une exigence et ne doit pas être conservé comme cible. Il faut implémenter les chemins matériels et logiciels complets et déclarer les capacités réellement disponibles, sans se contenter de remplacer les chaînes disabled par enabled.
- **Sécurité distincte :** la pleine capacité fonctionnelle n'autorise pas une écriture sans consentement. Les opérations restent soumises aux protections techniques, à l'identification de cible, au transport, aux conditions d'exécution et au consentement explicite avant écriture. Aucune capacité ne doit être artificiellement masquée ou bridée par une politique générique.
- **Documentation corrigée :** docs/CONNECTION_COMPATIBILITY_2_1_2.md distingue désormais l'état incomplet du prototype de la cible produit et inscrit l'implémentation complète du Connector comme reliquat 2.1.2 prioritaire.
- **État technique inchangé à ce stade :** aucun chemin CAN/ECU RX/TX matériel n'a été ajouté dans cette correction documentaire. Le firmware ESP32-S3/STM32G4, transceivers, interconnexion et contrats hôte doivent être étudiés avant le lot d'implémentation. Ne pas annoncer une capacité réelle avant raccordement.
- Aucun test, build, compilation, CI, essai matériel ou ECU exécuté. Aucun changement Firebase, aucune écriture physique, aucun merge.
- **Prochaine action :** analyser le chemin matériel complet du Connector (ESP32-S3, STM32G474, interconnexion, transceivers CAN, alimentation/isolation, transport USB et clients Android/Windows/Linux) puis implémenter le lot cohérent de capacité ECU ; ne pas conserver l'état « découverte uniquement » comme cible.


## 2026-12-29 — clarification de l'intention produit CamaroDiagConnector et compatibilité tierce

- L'intention produit est confirmée : CamaroDiagConnector a toujours été conçu comme une VCI universelle mult protocole, destinée à fonctionner avec CamaroDiag et les logiciels de diagnostic tiers. Ce n'est pas une demande d'extension de périmètre.
- La compatibilité tierce doit être apportée par des interfaces hôtes standard réellement implémentées : Pass-Thru SAE J2534 sur Windows (DLL 32/64 bits), commandes ELM327/STN pour les logiciels qui les utilisent, SocketCAN sous Linux, et USB Host/transports sans fil réels sous Android.
- Cette exigence ne justifie pas une promesse techniquement impossible concernant les logiciels fermés qui imposent un pilote propriétaire, une authentification fournisseur ou des extensions privées. La compatibilité doit être qualifiée par API, plateforme, protocole et fonctions.
- Revue statique effectuée : `connectors/README.md`, `connectors/ROADMAP.md`, `connectors/hardware/README.md`, `connectors/hardware/rev-a-interconnect.md`, `connectors/hardware/rev-a0-bench.md`, `connectors/firmware/esp32s3/src/main.cpp`, `connectors/firmware/stm32g4/README.md`, `docs/CONNECTION_COMPATIBILITY_2_1_2.md`.
- État constaté : firmware ESP32-S3 actuel limité à la découverte PING/CAPS/STATUS ou à des routes binaires de banc ; README du sous-projet déclare explicitement l'absence de pilotage CAN, de lecture/écriture mémoire et de pilote J2534 opérationnels. Le prototype STM32G4 reste isolé, sorties haute impédance ; le dossier matériel est un avant-projet sans PCB ni schéma validé. La feuille de route marque encore J2534 Windows et plusieurs chemins matériels comme à développer.
- Conséquence : ne pas « activer » artificiellement les capacités. Le chemin VCI complet requiert une décision d'architecture matérielle et des composants hôtes standard. Le câblage Rev A0 ne fournit pas l'interverrouillage physique indépendant requis et ne peut pas être promu en matériel de diagnostic véhicule.
- Modifications documentaires de ce lot : explicitation de l'intention produit et des contrats de compatibilité tierce dans le README Connector et la matrice 2.1.2 ; journalisation de l'état réel et du blocage matériel. Aucun code firmware, pilote J2534 ou protocole ECU n'est prétendu implémenté par cette clarification.
- Aucun test, build, compilation, CI, essai matériel ou ECU exécuté ; aucune écriture physique, aucun changement Firebase, aucun merge/release.
- Prochaine action : poursuivre les éléments logiciels indépendants de cette décision matérielle, en priorité le raccordement de l'identité UDS profilée de l'issue #143 ; conserver séparément le chantier VCI matériel/hôte jusqu'à décision et preuve de conception sur les interfaces physiques et les API tierces.


## 2026-12-29 — matrice multimarque et architecture cible CamaroDiagConnector

- Reprise sur `chore/unified-ci`, PR active #139 ; issues déjà existantes vérifiées : #80, #82, #86, #90, #92, #93. Aucun PR distinct Connectors identifié dans la recherche des PR du dépôt ; pas de PR/branche concurrente créée.
- Sources examinées dans le dépôt : `connectors/README.md`, `connectors/ROADMAP.md`, `connectors/hardware/README.md`, `connectors/hardware/rev-a-interconnect.md`, `connectors/hardware/rev-a0-bench.md`, `connectors/docs/ARCHITECTURE.md`, `docs/CONNECTION_COMPATIBILITY_2_1_2.md` et le manifeste d'import.
- Sources externes consultées : SAE J2534-1:2022 (protocoles, canaux et combinaisons simultanées), SAE J2411 (couche physique SW-CAN), SAE J2819 (TP2.0 sur certains véhicules VW/Audi), documentation Ford IDS/VCM (HS-CAN, MS-CAN, FD-CAN, ISO 9141, J1850) et documentation Toyota TIS (distinction diagnostic Techstream / J2534 approuvé pour reprogrammation).
- Créé `connectors/docs/MULTIBRAND_PROTOCOL_MATRIX_AND_CONNECTOR_ARCHITECTURE.md` : matrice initiale par constructeur avec statuts de preuve, priorité Camaro LFX, séparation physique/transport/services/API, architecture matérielle autonome, architecture firmware multi-protocoles, coexistence des canaux et plan de livraison 2.1.2 / 2.1.3 / versions futures.
- Mis à jour `connectors/ROADMAP.md` pour référencer le document et préciser le séquencement : 2.1.2 reste centré sur le lot applicatif actif (FlexFuel LFX, #143, #144), GMLAN suit en 2.1.3 selon #122, VCI autonome et protocoles multimarques relèvent des lots Connectors ultérieurs.
- Décision technique explicitée : firmware principal multi-protocoles avec profils/modules OEM ; pas de firmware par marque imposant un reflash. Les variantes d'image ne seront envisagées qu'en cas de limites mesurées et ne devront pas interrompre une session ou empêcher le changement de marque.
- Limites maintenues : matrice indicative par familles tant que les sources OEM modèle/année/ECU manquent ; aucun brochage universel déduit ; ESP32-S3/STM32G4 et transceivers restent candidats ; pas de schéma de fabrication, PCB/BOM de production ou firmware diagnostic complet revendiqué.
- Aucun test, build, compilation, CI, essai matériel ou ECU exécuté ; aucune écriture physique, aucun changement Firebase, aucun merge/release.
- Prochaine action 2.1.2 : reprendre l'issue #143 et le raccordement de l'identité UDS profilée au statut FlexFuel ; ne pas élargir le lot à la VCI matérielle. Les suivis matériels/firmware restent dans #80–#93.


## 2026-12-29 — recentrage Chevrolet Camaro LFX et preuves GM

- Reprise confirmée sur `chore/unified-ci`, HEAD précédent `ba28b5cf3936ebbcad07a3696b8f0be5e3965503`, PR #139 toujours ouverte/non fusionnée. Le périmètre de cette reprise est Chevrolet Camaro, en priorité Gen 5 2012–2015 V6 3.6 LFX / ECM E39-E39A ; la recherche Ford ne pilote pas ce lot.
- Relecture de l'issue #143 et de ses commentaires : le raccordement `ProfiledUdsIdentityCapture` n'a toujours pas de producteur applicatif FlexFuel. Le validateur UDS profilé exige déjà un profil complet et ne découvre pas les DIDs ni les valeurs. Le parcours GM actuel fournit séparément VIN/OSID, tandis que les lectures VAT restent des observations distinctes.
- Sources GM supplémentaires vérifiées : le tableau officiel GDS2 inclut Camaro 2012 ; le bulletin GM 09-06-04-026I couvre explicitement Camaro 2012–2015 V6 LFX ; la procédure GDS2 Calibration History expose l'historique CAL ID/CVN ; le manuel 2012 Camaro V6 présente plusieurs réseaux GMLAN/LIN ; GMW3110 distingue les services GM legacy `0x1A` (lecture) et `0x3B` (écriture), avec DIDs définis au niveau projet.
- Mise à jour de `connectors/docs/MULTIBRAND_PROTOCOL_MATRIX_AND_CONNECTOR_ARCHITECTURE.md` : ajout d'une sous-matrice GM spécifique Camaro LFX, des preuves GDS2/CAL ID/CVN et des conséquences pour la provenance. Clarification explicite : la procédure GDS2 n'est pas une définition de trame/DID, les données Mode 09/GMLAN/VAT/GDS2/BIN restent séparées, aucun DID FlexFuel ou identifiant d'écriture E39/E39A n'est inféré.
- Aucun changement fonctionnel de l'application dans cette étape : l'absence de profil OEM E39/E39A complet et de producteur de capture profilée demeure un blocage exact de #143. La suite doit chercher la définition GM applicable à l'OSID exact, sans fabriquer de valeurs. Les tâches applicatives indépendantes restent dans 2.1.2 / PR #139.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, essai matériel, action Firebase, merge ou release exécuté.


## 2026-12-29 — revue sémantique des DID GM d'identité E39

- Analyse complémentaire de GMW3110 (édition 2018, Global A uniquement) : `0xC0` = Boot Software Part Number ; `0xC1` à `0xCA` = Software Module Identifiers par emplacement ; `0xCB` = End Model Part Number (combinaison matériel + boot + logiciels/calibrations) ; `0xCC` = Base Model Part Number (matériel + logiciels non reprogrammables) ; `0xDD` = liste de SWMI additionnels au-delà de dix modules.
- Constat important dans les sources CamaroDiag : Android `GmlanReadOnlyIdentity` et le pont Windows `NativeGmlanIdentification` traitent actuellement `0xC1` puis `0xC9` comme un « OSID » générique. La norme GM décrit ces identifiants comme les emplacements SWMI 1 et 9 ; elle ne permet pas, seule, de conclure que l'un des deux est le module OS/calibration principal de l'ECM E39. Le repli C1→C9 est donc à vérifier contre la définition E39/E39A spécifique.
- Ajout dans la matrice Chevrolet d'une alerte sémantique et des DID corporate potentiellement pertinents. Aucun DID supplémentaire n'est envoyé, aucune valeur existante n'est requalifiée et aucun code n'est modifié avant d'avoir la correspondance OEM module→DID exacte. Cette prudence évite de publier une identité ECM faussement qualifiée.
- Aucun test, build, compilation, CI, communication ECU, écriture ECU, essai matériel, action Firebase, merge ou release exécuté.


## 29 décembre 2026 — conservation de la capture UDS profilée dans le résultat DTC

- **Correction du constat précédent sur #143 :** le producteur de capture n'est pas absent du module diagnostic. `ProfiledUdsReadSession.identityCapture` construit déjà une empreinte immuable des six champs et des octets bruts d'une seule session ; `ProfiledUdsModuleInventory.Result` la propage également. Le manque principal reste le profil de lecture de production ECM E39/E39A, lié à des définitions OEM vérifiables, ainsi que le raccordement au workspace FlexFuel.
- **Défaut de propagation corrigé :** `CamaroModuleDtcScanner.scanProfiled()` conservait seulement `session.identity` dans `ModuleDiagnosticResult.DtcRead` et perdait la capture complète. Le résultat transporte maintenant aussi `session.identityCapture`. Le parcours legacy adresse seule garde cette propriété à `null` et ne gagne aucune qualification d'identité.
- **Régression source ajoutée :** le cas synthétique de scan profilé vérifie que le résultat conserve le profile ID, le module, le VIN vérifié et les octets bruts de la capture. Ce scénario est un fixture logiciel synthétique, pas une preuve véhicule.
- **Fichiers modifiés :** `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/CamaroModuleDtcScanner.kt`, `diagnostic/src/test/java/com/camarodiag/gen5/data/obd/CamaroModuleDtcScannerTest.kt`, et ce journal.
- **Limite restante :** aucun appel applicatif de production ne fournit actuellement un profil UDS ECM LFX E39/E39A validé à `scanProfiled()` ou `ProfiledUdsModuleInventory`. `CalibrationViewModel` ne reçoit donc toujours aucune capture UDS de production ; aucune valeur HW PN/CALID/CVN ne doit être fabriquée ou empruntée aux observations Mode 09/GMLAN/VAT. L'issue #143 reste ouverte et son critère de raccordement FlexFuel n'est pas terminé.
- **Commits réellement créés sur `chore/unified-ci` / PR #139 :** `b9673e80125d52c597f89c1ee87d6342848642ee` (propagation de la capture) et `acafa7abdbf8accb052cb06af2404002ec59d592` (assertions de régression source).
- Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release exécuté. La revue est statique ; les assertions ajoutées ne sont pas déclarées passées.
- **Prochaine action :** poursuivre le raccordement des captures uniquement via un profil de lecture ECM E39/E39A documenté par une source OEM exacte ; en parallèle, développer les parties FlexFuel indépendantes de cette définition sans promouvoir l'identité ni le statut des paramètres.


## 29 décembre 2026 — suppression de la qualification OSID non démontrée dans le parcours VAT

- **Défaut identifié dans le code actif :** `GmlanReadOnlyIdentity.readStable()` lisait `0x1AC1`, puis utilisait `0x1AC9` en repli, en nommant la valeur `OSID`. `GmlanFlexFuelCandidateRead.acquire()` utilisait ensuite cette valeur pour autoriser les observations VAT limitées à l'OS de référence `12648907`. Cette chaîne transformait donc un identifiant de slot logiciel en preuve OS sans définition ECM E39/E39A établie.
- **Correction implémentée :** `GmlanReadOnlyIdentity` effectue désormais deux observations VIN `0x1A90` concordantes et ne sollicite plus `0x1AC1` ni `0x1AC9`. Les champs `osid` et `osDid` restent explicitement nuls tant qu'une table OEM module→DID E39/E39A n'est pas disponible.
- **Garde FlexFuel corrigée :** `GmlanFlexFuelCandidateRead.acquire()` exige maintenant un OSID non nul et vérifié avant toute requête VAT `0x22 20A3` / `0x22 4D04` ou observation boot-part `0x1AC0`. En l'absence de définition OEM, le parcours s'arrête après la double vérification VIN et retourne une erreur explicite ; aucune observation VAT dépendante de l'OS n'est démarrée. Le statut de mémoire reste `NOT_ATTEMPTED_NO_VERIFIED_ECU_ADDRESS_MAP`.
- **Tests source ajustés, non exécutés :** les tests d'identité vérifient que seuls deux VIN `1A90` sont demandés et que les DID C1/C9 ne sont plus sollicités. Le test du lecteur VAT vérifie qu'il s'arrête avant tout DID VAT ou boot-part en l'absence de correspondance OEM.
- **Fichiers modifiés :** `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanReadOnlyIdentity.kt`, `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt`, `diagnostic/src/test/java/com/camarodiag/gen5/data/obd/GmlanReadOnlyIdentityTest.kt`, `diagnostic/src/test/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateReadTest.kt`, et ce journal.
- **Commits réellement créés sur `chore/unified-ci` / PR #139 :** `fe350362d0ae84493e7b76258bb35bad95eb6089`, `5bcf07018a0a5c02f7c7d14231fa3de100fbec31`, `b1941a606f5c32292542d5a5972237be75376795`, `4658fdb944356441417ab2c8c9d2a6fd7dbd6b95`, `aad427e76b28361c5235879fffc8b5617e6f8f11`.
- **Limite restante :** aucune source OEM exacte retrouvée ne donne la correspondance module logiciel→DID OS pour le Camaro LFX E39/E39A / OS 12648907. Les bulletins GM consultés documentent la récupération CAL ID/CVN via Tech 2/GDS2, mais ne publient pas une table brute DID pour créer ce profil. Le lecteur VAT spécifique à cet OS reste donc volontairement inactif ; les données BIN ne sont pas utilisées comme adresses ECU.
- Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release exécuté. La revue est statique ; les tests source modifiés ne sont pas déclarés passés.
- **Prochaine action :** poursuivre le raccordement des captures UDS profilées au workspace uniquement à partir d'un profil ECM E39/E39A OEM traçable ; poursuivre en parallèle les fonctions FlexFuel indépendantes de cette définition, sans réactiver les lectures VAT spécifiques à l'OS tant que la correspondance n'est pas prouvée.

## 29 décembre 2026 — récupération CAN après refus explicite et relance Odomètre après résolution de licence

- Correction #137 — refus de capture passive : une réponse explicite de refus ELM/STN rend désormais la capture passive indisponible pour le reste de la session adaptateur. canMonitorAvailable() reflète ce refus et startCanMonitor() le contrôle également côté ViewModel avant toute nouvelle commande, y compris si un appel contourne l'état du bouton. La voie OBD standard n'est pas désactivée. Le sélecteur manuel reste accessible pour consulter les profils disponibles, mais l'option Auto et le démarrage ne présentent plus une capacité de capture refusée comme disponible. La récupération passe par la page adaptateur et une nouvelle session physique.
- Correction #138 — audit Odomètre et licence : l'état local qui empêche les audits automatiques répétés est maintenant réinitialisé lorsque le niveau ou la confirmation de licence change. Un audit qui avait été admis puis interrompu par une transition de droits peut donc être relancé sans changer de VIN ni de connexion.
- Fichiers modifiés : CanConsoleViewModel.kt, CamaroDiagApp.kt, CanConsolePrimaryActionsTest.kt, MileageAuditScreenContractTest.kt et ce journal.
- Revue statique : les gardes restent dans le ViewModel et non uniquement dans l'interface ; les profils manuels restent visibles indépendamment de la capacité de capture ; le canal OBD standard et la navigation de récupération restent distincts. La clé de relance Odomètre suit maintenant les mêmes dimensions de licence que l'effet qui déclenche l'audit.
- Validation : assertions statiques ajoutées, non exécutées. Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release.
- Limites : aucune adresse/DID BCM/IPC de kilométrage n'est inventée. Les lectures propriétaires restent conditionnées à une définition GM vérifiée ; cette correction ne transforme pas les routes de référence en mesures.

## 29 décembre 2026 — invalidation des acquisitions lors d'un changement de confirmation de licence

- Défaut fonctionnel corrigé : setLicenseLevel() mettait bien à jour accessSnapshot, mais son retour anticipé ne comparait que le niveau, le profil et l'UID. Une transition de confirmed seule (droits encore en résolution → confirmés, ou confirmation perdue) pouvait donc éviter l'invalidation des acquisitions physiques en cours. Cela laissait une session de lecture admise sous un état de confirmation précédent continuer jusqu'à son prochain garde, sans invalider immédiatement sa génération ni ses résultats.
- Correction : la confirmation fait maintenant partie des dimensions qui déclenchent la transition du contexte d'accès. Une perte de confirmation suit le chemin de retrait des droits Premium ; une confirmation acquise suit le chemin de changement de contexte, qui invalide les identités et rapports Odomètre/FlexFuel/UDS liés à l'ancien état. La nouvelle clé de relance Odomètre ajoutée dans le lot précédent peut ensuite lancer une acquisition sous le contexte confirmé.
- Fichiers modifiés : MainViewModel.kt, MileageAuditScreenContractTest.kt et ce journal.
- Régression source ajoutée, non exécutée : vérifie que la confirmation participe au retour anticipé et au chemin d'invalidation, y compris l'invalidation du rapport kilométrique.
- Cohérence version/plateformes revue statiquement : version.properties reste la source commune 2.1.2 ; app/build.gradle.kts, Directory.Build.props, le firmware ESP32-S3, le Makefile et le paquet Debian Linux consomment cette source. Les identités de découverte Android/Windows/Linux sont contrôlées par tools/verify-product-version.mjs. La découverte J2534 automatique est déjà raccordée Android ↔ pont Windows avec conservation de la preuve dans la session ; l'export persistant de cette preuve reste une limite documentée, pas une fonction déclarée terminée.
- Validation : revue statique uniquement. Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release.

## 29 décembre 2026 — persistance de la preuve d'autodétection J2534 dans les exports OBD

- Défaut de cohérence #144 : le pont Windows et Android validaient déjà le profil J2534 automatique à partir d'une réponse ECU positive corrélée et conservaient la preuve dans l'objet de transport actif. Toutefois, le scan OBD construisait son champ adapterInfo sans cette preuve ; l'export JSON, qui sérialise adapterInfo, perdait donc les éléments de provenance après la session.
- Correction : la preuve de découverte validée (CAN TX/RX, numéro de protocole réellement retenu, payload 0100, réponse 4100... et portée de session) est maintenant projetée dans les métadonnées de l'adaptateur transmises à Obd2FeatureEngine. ObdScanJsonExport sérialise déjà intégralement cette map sous adapterInfo ; les rapports exportés conservent donc le résultat de la négociation automatique. La sélection manuelle ne reçoit aucune fausse preuve automatique. La fermeture/reconnexion continue d'effacer la preuve de transport.
- Fichiers modifiés : J2534BridgeTransport.kt, J2534BridgeProtocolTest.kt et ce journal. ObdScanJsonExport.kt a été inspecté : son champ adapterInfo existant assure la sérialisation sans modification supplémentaire.
- Régression source ajoutée, non exécutée : contrôle les valeurs exactes de la projection et l'absence de métadonnées lorsqu'aucune découverte automatique n'a eu lieu.
- Validation : revue statique uniquement ; aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release.

## 29 décembre 2026 — conservation des métadonnées J2534 dans la sauvegarde de session

- Extension du raccordement #144 : après ajout des métadonnées au rapport de scan OBD, la sauvegarde de session générale ne les incluait toujours pas. Le JSON de session contient maintenant `obdScanAdapterInfo` lorsque le rapport OBD associé au VIN actuellement sélectionné existe. Les données proviennent du snapshot du rapport au moment du clic ; elles sont omises (JSON null) en l'absence de rapport correspondant au VIN.
- Les champs exportés peuvent inclure la sélection automatique confirmée, les IDs CAN, le protocole et les octets 0100/4100 déjà validés. Un rapport d'un autre VIN n'est jamais réutilisé. Le schéma de base de données des sessions listées n'est pas modifié ; il s'agit de la sauvegarde JSON exportée.
- Fichiers modifiés : MainViewModel.kt, MileageAuditScreenContractTest.kt et ce journal. Régression source ajoutée, non exécutée.
- Validation : revue statique seulement ; aucun test, build, compilation, CI, communication ECU, écriture, actionnement, modification Firebase, merge ou release.


## 29 décembre 2026 — garde anti-trames supplémentaires sur le canal USB natif du Connector

- Correction du chemin firmware ESP32-S3 CU/1 : après réception du proof hôte et avant toute admission CAN, le service exige désormais un canal USB toujours présent et l'absence de tout octet supplémentaire déjà en tampon. Une entrée excédentaire, une déconnexion ou un échec de cette vérification ferme la session et révoque l'autorisation avant `runApplication()` ; aucune commande de diagnostic n'est démarrée.
- Le contrat `J1979UsbService::Channel` expose maintenant `checkNoBufferedInput()`. `EspJ1979UsbChannel` l'implémente par une vérification bornée de `Stream.available()` avec contrôle de présence avant/après. Le fake natif couvre le chemin nominal et le rejet d'une entrée excédentaire, avec assertion qu'aucun démarrage de canal CAN ni deuxième écriture USB n'a lieu dans le cas rejeté.
- Fichiers modifiés : `connectors/firmware/esp32s3/src/j1979_usb_service.h`, `connectors/firmware/esp32s3/src/j1979_usb_runtime.h`, `connectors/firmware/esp32s3/native-tests/j1979_usb_auth_test.cpp`, et ce journal.
- Revue statique uniquement. Les tests sources sont ajoutés/ajustés mais non exécutés conformément à la consigne de ne pas lancer de tests/build/CI avant la finalisation 2.1.2. Aucun firmware flashé, aucune communication ECU, aucune écriture physique.


## 29 décembre 2026 — terminaison propre du mailbox SPI CI/2

- Correction du cycle terminal du lien interprocesseur : lorsqu'un endpoint CI/2 ferme après avoir produit sa dernière réponse (notamment une réponse terminale Fault ou l'épuisement de séquence), l'esclave SPI ne traite plus la réception suivante comme une erreur de trame. Il transmet la réponse déjà armée, abaisse READY via `finishResponse()`, puis passe à l'état Closed.
- Le runtime STM32G4 reconnaît désormais cet état terminal après la fin du slot et appelle l'arrêt normal vérifié de la session au lieu de repoller un mailbox fermé, ce qui déclenchait auparavant le chemin de faute.
- Le test natif source `j1979_spi_transport_test.cpp` couvre le cas d'une réponse terminale : état Closed, READY bas et aucun déclenchement de faute SPI. Test non exécuté.
- Fichiers modifiés : `connectors/firmware/shared/j1979_spi_transport.h`, `connectors/firmware/shared/native-tests/j1979_spi_transport_test.cpp`, `connectors/firmware/stm32g4/src/j1979_runtime.h`, et ce journal.
- Revue statique uniquement ; aucun test, build, compilation, CI, flash, communication ECU ou écriture physique.


## 29 décembre 2026 — contrôle d'admission entre fragments SPI du Connector ESP32-S3

- Le maître SPI ESP32-S3 transférait auparavant les 32 octets d'un slot CI/2 en un seul appel synchrone, puis ne revérifiait l'admission et le délai qu'après le transfert complet.
- Le transfert conserve désormais une seule assertion CS sur l'intégralité du slot, mais découpe les 32 octets en fragments synchrones de 4 octets. L'admission locale et le budget temporel sont revérifiés avant chaque fragment ; toute révocation ou expiration interrompt le slot, remonte CS et termine la transaction SPI sans retry. Le transport supérieur traite ce slot partiel comme une faute terminale, selon le contrat existant.
- Fichier modifié : `connectors/firmware/esp32s3/src/j1979_spi_port.cpp`, et ce journal.
- Revue statique uniquement : maintien du framing CI/2 (CS reste bas pendant les 32 octets), fermeture CS/transaction sur le chemin d'interruption, aucune répétition d'un slot partiel. La durée maximale d'un appel individuel reste dépendante de l'implémentation SPI Arduino/ESP32 ; cette modification réduit la fenêtre non interruptible sans prétendre fournir une préemption matérielle.
- Aucun test, build, compilation, CI, flash, communication ECU, écriture physique, action Firebase, merge ou release exécuté.


## 29 décembre 2026 — avant-projet électrique et câblage PCB CamaroDiagConnector Rev A1

- Création de `connectors/hardware/rev-a1-electrical-design.md` : partition des domaines d'alimentation, schéma fonctionnel, nomenclature des nets, interconnexion SPI ESP32-S3/STM32G4, voies HS-CAN et SWCAN séparées, connecteurs/testpoints, contraintes de placement/routage et liste de décisions nécessaires avant schéma CAO fabricable.
- Le document reprend le câblage Rev A0 uniquement comme référence de banc (DevKitC-1, TXU0304, NUCLEO-G474RE). Il ne transforme pas les GPIO candidats en brochage de carte finale. READY/IRQ/heartbeat restent non alloués car le dépôt ne fournit pas de mapping production vérifié ; les références TCAN1042V-Q1, NCV7356 et TXU0304 restent candidates soumises à vérification de variante/datasheet.
- Mise à jour de `connectors/hardware/README.md` pour référencer le dossier Rev A1.
- Revue statique des docs matériels Rev A, Rev A0, des interfaces SPI firmware et de HARDWARE_VALIDATION.md. Aucun schéma KiCad, BOM fabricable, PCB, Gerber ou empreinte finale n'est revendiqué : le dépôt ne contient pas les sources CAO et les signaux de contrôle/puissance de production ne sont pas qualifiés.
- Aucun test, build, compilation, CI, raccordement ECU, flash, écriture physique ou validation électrique exécuté.


## 29 décembre 2026 — recoupement fabricant des blocs Rev A1

- Complément de `connectors/hardware/rev-a1-electrical-design.md` à partir des documents fabricants consultés : ESP32-S3 USB D−=GPIO19 et D+=GPIO20 ; contraintes de routage USB 90 Ω ±10 % ; options d'alimentation mutuellement exclusives de la DevKitC-1 ; TCAN1042V-Q1 STB haut=standby / bas=normal ; brochage SOIC-8 du NCV7356 (TxD, MODE0, MODE1, RxD, VBAT, LOAD, CANH, GND) et nécessité du réseau d'application ; nécessité de vérifier les AF STM32G474 au package exact.
- Ces vérifications précisent les connexions et contraintes de layout sans figer les composants, valeurs, empreintes ou GPIO non établis. La variante NCV7356 SOIC-14 n'est pas interchangeable avec le tableau SOIC-8.
- Sources fabricants consultées : guides Espressif ESP32-S3 schematic/layout et guide DevKitC-1 v1.1 ; datasheet ST STM32G474RE ; datasheet TI TCAN1042-Q1 ; datasheet onsemi NCV7356 rev.14 (février 2026).
- Aucun schéma KiCad, ERC/DRC, build, test, fabrication, Gerber ou validation électrique n'a été exécuté. Aucun raccordement ECU/OBD réel.


## 29 décembre 2026 — affectation SPI1/FDCAN1 candidate vérifiée pour le STM32G474RET6

- Recoupement du runtime `StmJ1979SpiPort` (SPI1 esclave, mode 0, 8 bits, MSB) et du lien FDCAN avec les documents fabricants ST du STM32G474RE et du schéma NUCLEO-G474RE MB1367 Rev C05.
- Ajout à `connectors/hardware/rev-a1-electrical-design.md` d'une table candidate pour le prototype STM32G474RET6 : PA5/PA6/PA7 (pins LQFP64 19/20/21, AF5 SPI1 SCK/MISO/MOSI), PA11/PA12 (pins 45/46, AF9 FDCAN1 RX/TX), PB6 (pin 59, GPIO de surveillance NSS logiciel selon le profil Rev A0). Les directions RX/TX sont indiquées du point de vue MCU/transceiver.
- Cette table ne prétend pas allouer READY, heartbeat ou l'interlock, et ne transforme pas le prototype Nucleo en pinout de production. Les états de reset, conflits de périphériques et disponibilité physique restent à contrôler pour le PCB final.
- Sources fabricant consignées dans le document : datasheet ST DS12288 Rev 6 et schéma MB1367 Rev C05.
- Revue documentaire et statique uniquement. Aucun fichier KiCad n'existe dans le dépôt ; aucun schéma CAD, ERC/DRC, build, test, fabrication, Gerber ou validation électrique n'a été exécuté. Aucun raccordement ECU/OBD réel.


## 29 décembre 2026 — détail DLC/USB/banc et zonage PCB Rev A1

- Extension de `connectors/hardware/rev-a1-electrical-design.md` avec l'affectation de nets du DLC standard (broches 1, 4, 5, 6, 14 et 16, sous réserve de confirmation véhicule), les fonctions USB-C ESP32-S3, les signaux réservés du connecteur banc, le zonage de placement PCB, une proposition d'empilage 4 couches et le découpage hiérarchique des feuilles CAO.
- Le détail ne transforme pas les nets en brochage ECU Camaro certifié : la fonction réelle des lignes et leur raccordement au véhicule restent à confirmer par documentation GM du millésime. Le port banc reste distinct du DLC et sans brochage physique final.
- Les recommandations de placement sont préliminaires ; aucune valeur d'impédance, stack-up fabricant, clearance, largeur de piste ou dimensionnement de cuivre n'est figé sans calcul électrique et retour fabricant.
- Fichiers modifiés : `connectors/hardware/rev-a1-electrical-design.md` et ce journal.
- Aucun fichier KiCad, footprint, Gerber ou BOM de fabrication créé. Aucun ERC/DRC, build, test, CI, mesure électrique, raccordement ECU ou fabrication effectué.


## 29 décembre 2026 — détail broche-à-broche des voies HS-CAN et SWCAN Rev A1

- Extension de `connectors/hardware/rev-a1-electrical-design.md` avec une table de câblage J1962, le raccordement SOIC-8 du TCAN1042V-Q1 et du NCV7356D1R2G, les nets côté Connector, les exigences d'état sûr STB/MODE/TX et la séparation physique des deux voies.
- Ajout des valeurs de circuit d'application publiées par onsemi pour le NCV7356 SOIC-8 (diode MRA4004T3, capacité VBAT_ECU >1 µF recommandée, pull-up RXD 2,7 kΩ, filtrage CANH/LOAD et NUP1105L) et des recommandations TI de découplage du TCAN1042V-Q1 (4,7 µF bulk, 100 nF VCC et VIO). Ces valeurs restent des références d'application à recalculer/intégrer au budget d'alimentation et de protection du produit, pas une BOM approuvée.
- La documentation précise désormais les différences de brochage SOIC-8/SOIC-14 NCV7356 et de fonction VIO entre variantes TCAN1042-Q1 et TCAN1042V-Q1. Le HS-CAN reste sur DLC 6/14, le SWCAN sur DLC 1 ; aucune liaison électrique entre les deux voies.
- Fichiers modifiés : `connectors/hardware/rev-a1-electrical-design.md`, `connectors/hardware/README.md`, et ce journal.
- Sources fabricant consultées : datasheet TI TCAN1042-Q1/TCAN1042V-Q1 (SLLSES9D, révision octobre 2021), datasheet onsemi NCV7356 Rev. 14 (février 2026), guide de conception ESP32-S3 Espressif. Revue documentaire et statique uniquement.
- Toujours aucun fichier KiCad, BOM fabricable, PCB, Gerber, ERC/DRC ou validation électrique. Aucun test/build/CI, mesure, flash, communication ECU, écriture physique, Firebase ou merge.


## 29 décembre 2026 — nomenclature de câblage et registre BOM Rev A1

- Création de `connectors/hardware/rev-a1-pinout-bom.md` : transcription structurée du câblage prototype DevKitC-1/TXU0304/NUCLEO-G474RE, tableau DLC J_OBD, nets USB-C, séparation des rails et registre BOM par fonction avec états de sélection et preuves nécessaires.
- Le tableau sépare explicitement les broches du prototype A0 des affectations de production. READY, IRQ et heartbeat restent non alloués ; aucun brochage de faisceau Camaro n'est revendiqué sans schéma GM du millésime/marché. Les MPN transceivers restent candidats ; les composants de protection, alimentation et interlock ne sont pas choisis faute de profils électriques et de calculs validés.
- Mise à jour de `connectors/hardware/README.md` pour référencer le nouveau registre.
- Revue statique documentaire uniquement. Aucun fichier KiCad, footprint, Gerber, BOM achetable, ERC/DRC, build, test, fabrication, mesure électrique ou raccordement ECU n'a été produit/exécuté.


## 29 décembre 2026 — correction du brochage TXU0304 et des headers DevKitC-1

- Revue de la table prototype dans `connectors/hardware/rev-a1-pinout-bom.md` contre la datasheet TI TXU0304 SCES935A : la table précédente attribuait MISO à A3/B3 et CS à A4/B4, ce qui ne correspond pas au brochage réel. Correction : SCK A1(2)→B1Y(13), MOSI A2(3)→B2Y(12), CS A3(4)→B3Y(11), MISO B4(10)→A4Y(5). Le quatrième canal est le seul sens B→A.
- Correction des références des connecteurs ESP32-S3-DevKitC-1 v1.1 de J2 vers J1 conformément au guide Espressif : GPIO4 sur J1-4, GPIO10/11/12/13 sur J1-16/17/18/19, 3V3 J1-1 et GND J1-22.
- Fichiers modifiés : `connectors/hardware/rev-a1-pinout-bom.md`, `connectors/hardware/rev-a0-bench.md`, et ce journal.
- Revue documentaire uniquement ; aucun câblage physique, fichier KiCad, ERC/DRC, build, test, fabrication, mesure électrique ou raccordement ECU effectué.


## 29 décembre 2026 — contrat logique fail-safe de l'interlock TX Rev A1

- Ajout à connectors/hardware/rev-a1-electrical-design.md d'une table de vérité de l'autorisation TX, des signaux surveillés, des exigences reset/brown-out, du verrou de récupération et des contraintes de placement PCB.
- Le contrat sépare demande de session et autorisation matérielle. HS-CAN doit être inhibé à la fois par TXD récessif et STB standby ; SWCAN conserve une commande dédiée dont la polarité reste dépendante de la variante NCV7356D1R2G et de son application fabricant.
- Les heartbeats sont surveillés temporellement ; un niveau bloqué n'est pas une preuve de vie. La reconnexion USB/SPI ne peut pas effacer un défaut ni réarmer automatiquement les transceivers.
- Cette section prépare la capture de la feuille 02_POWER_SUPERVISOR et les liaisons de la feuille 01_DLC_PROTECTION. Aucun MPN de superviseur, gate, valeur passive, footprint ou pinout non vérifié n'a été ajouté.
- Fichiers modifiés : connectors/hardware/rev-a1-electrical-design.md et docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md.
- Revue documentaire et statique uniquement. Aucun schéma KiCad/PCB, ERC/DRC, build, test, CI, mesure, flash, communication ECU ou fabrication effectué.

## 29 décembre 2026 — feuille de conception SWCAN Rev A1 détaillée

- Création de connectors/hardware/rev-a1-swc-can-sheet.md comme feuille de câblage fonctionnelle destinée à préparer la future feuille CAO : brochage exact NCV7356D1R2G SOIC-8, nets U5, topologie du circuit d'application onsemi, valeurs de référence, connecteur J_OBD-1, réseau CANH/LOAD, filtrage et protections.
- Clarification électrique importante : la broche 5 du NCV7356 est une entrée VBAT (plage opérationnelle documentée 5–27 V), pas une alimentation logique 5 V. Le net proposé est donc VBAT_SWCAN_PROT, distinct de +5V_SYS. Le rappel RxD du schéma fabricant vers +5 V ne doit pas être repris tel quel vers le STM32 3,3 V ; le pull-up 3,3 V est consigné comme candidat à confirmer, ou à remplacer par une adaptation de niveau. MODE0/MODE1 restent au niveau bas par défaut (Sleep Mode) et leur activation dépend d'un interlock indépendant.
- Mise à jour de connectors/hardware/README.md pour référencer cette feuille. Le registre de câblage Rev A1 conserve les corrections de brochage TXU0304 et d'en-tête DevKitC-1 introduites sur la branche pendant cette session.
- Sources fabricant consultées : datasheet onsemi NCV7356 Rev. 14, notamment brochage SOIC-8, caractéristiques TXD/MODE/RXD, plage VBAT et circuit d'application Figure 11. Les valeurs d'application restent à recalculer/qualifier avec le profil de protection véhicule retenu.
- Revue documentaire et statique uniquement. Aucun fichier KiCad, footprint, PCB, Gerber, BOM achetable, ERC/DRC, build, test, mesure électrique, flash, communication ECU ou fabrication créé/exécuté. Aucun raccordement véhicule autorisé par cette documentation.


## 29 décembre 2026 — feuille de conception HS-CAN Rev A1

- Création de `connectors/hardware/rev-a1-hs-can-sheet.md` pour la voie différentielle DLC 6/14 autour du candidat exact TI TCAN1042VDRQ1 SOIC-8.
- La feuille détaille les huit broches, la séparation VCC 5 V / VIO 3,3 V, les signaux TXD/RXD/STB, les états sûrs, les nets CAO, le chemin protection/filtrage, les testpoints et les conditions d'entrée en CAO. Elle interdit la terminaison 120 Ω permanente en configuration véhicule et maintient HS-CAN séparé de SWCAN.
- La source fabricant TI SLLSES9D a été recoupée pour le brochage, la broche VIO de la variante V, le contrôle STB et l'application 3,3 V. Les protections, valeurs de filtrage, gate matériel, empreinte et budget thermique restent non sélectionnés faute de profil électrique et de composants finaux.
- Mise à jour de `connectors/hardware/README.md` pour référencer la feuille HS-CAN.
- Revue documentaire et statique uniquement. Aucun fichier KiCad, symbole/footprint validé, ERC/DRC, BOM achetable, PCB, Gerber, build, test, mesure électrique, flash, communication ECU ou fabrication créé/exécuté.


## 29 décembre 2026 — correction USB et net schedule module Rev A1

- Correction des affectations USB natives ESP32-S3 dans rev-a1-electrical-design.md, rev-a-interconnect.md et rev-a1-pinout-bom.md : D+ = GPIO19, D− = GPIO20, conformément au schéma périphérique Espressif ESP32-S3-WROOM-1/WROOM-1U v1.8.
- Création de rev-a1-wiring-net-schedule.md : mapping candidat ESP32-S3-WROOM-1 vers SPI, mapping STM32G474RET6 déjà documenté, signaux de sécurité laissés en TBD, classes de routage PCB et structure hiérarchique des feuilles KiCad.
- Les signaux READY, heartbeats, PGOOD, RECOVERY_LATCH et TX_ALLOW restent sans broche physique ; ils doivent être affectés avec le superviseur matériel et le contrat fail-safe, pas sur des GPIO libres.
- Sources fabricants recoupées : Espressif ESP32-S3-WROOM-1 datasheet v1.8, ST DS12288 Rev 6 / MB1367 Rev C05.
- Fichiers modifiés : rev-a1-electrical-design.md, rev-a-interconnect.md, rev-a1-pinout-bom.md, README.md, création de rev-a1-wiring-net-schedule.md et ce journal.
- Revue documentaire et statique uniquement. Aucun fichier KiCad, symbole/empreinte CAO, ERC/DRC, build, test, fabrication, Gerber ou validation électrique n'a été exécuté. Aucun raccordement ECU/OBD réel.


## 29 décembre 2026 — détail électrique du réceptacle USB-C Rev A1

- Complément de `connectors/hardware/rev-a1-electrical-design.md` : affectation des contacts A/B VBUS, GND, D+/D−, CC1/CC2, SBU et blindage ; D+ vers ESP32-S3 GPIO20, D− vers GPIO19 ; réseau ESD à placer côté connecteur.
- Clarification de l'indépendance des deux résistances Rd et de l'absence de lien passif entre VBUS USB, VBAT véhicule, rail système et VREF_BENCH. L'alimentation USB de maintenance reste optionnelle et non décidée.
- Le MPN/footprint de J_USB, les protections ESD, le réseau CC, la détection VBUS et le raccordement du blindage restent à sélectionner et contrôler. Aucun pin number de footprint propriétaire ni valeur non sourcée n'a été inventé.
- Revue documentaire et statique uniquement. Aucun schéma KiCad, ERC/DRC, PCB, Gerber, build, test, CI, mesure, flash, raccordement ECU ou fabrication effectué.


## 29 décembre 2026 — registre machine-lisible de connectivité Rev A1

- Création de `connectors/hardware/rev-a1-connectivity.csv` pour consolider les broches DLC/USB, les affectations candidates du module ESP32-S3-WROOM-1, le mapping prototype STM32G474RET6, le TXU0304 du banc A0, les transceivers HS-CAN/SWCAN et les signaux du contrat d'interlock TX.
- Le registre corrige explicitement l'USB natif ESP32-S3 : D+ = GPIO19 (broche module 13), D− = GPIO20 (broche module 14). Les statuts distinguent DATASHEET_PIN, PROTOTYPE_ONLY, APPLICATION_CANDIDATE et TBD. Les broches physiques READY, heartbeats, superviseur, demande d'autorisation, entrée d'alimentation, masses et connecteur BENCH restent non affectés lorsqu'aucune preuve de carte n'existe.
- Fichiers modifiés : `connectors/hardware/rev-a1-connectivity.csv` (créé), `connectors/hardware/README.md`, et ce journal.
- Ce CSV est un registre de pré-capture, pas un netlist KiCad vérifié. Aucun schéma KiCad, footprint, PCB, Gerber, BOM fabricable, ERC/DRC ou validation électrique n'est revendiqué. Aucun test, build, compilation, CI, mesure, flash, communication ECU ou fabrication effectué.


## 29 décembre 2026 — alignement du détail des contacts USB-C avec le pinout ESP32-S3

- Correction du détail des contacts USB-C dans rev-a1-electrical-design.md : A6/B6 (D+) aboutissent à GPIO19 ; A7/B7 (D−) aboutissent à GPIO20. Les nets USB_DP/USB_DM du registre CSV étaient déjà conformes au datasheet.
- Source : Espressif ESP32-S3-WROOM-1/WROOM-1U Datasheet v1.8, schéma périphérique et définition des broches. Aucun autre mapping USB n'est modifié.
- Fichiers modifiés : rev-a1-electrical-design.md et ce journal. Revue documentaire uniquement ; aucun ERC/DRC, build, test, mesure, raccordement ou fabrication.


## 29 décembre 2026 — candidat ESD HS-CAN ajouté à la capture préparatoire

- Ajout de TI ESD2CANFD36-Q1 DBZ/SOT-23-3 comme candidat précis à la feuille HS-CAN et au registre de connectivité. Broches : 1=CAN-H, 2=CAN-L, 3=GND_PROTECT. Le MPN candidat ESD2CANFD36QDBZRQ1 reste à confirmer avant achat.
- Mise à jour du registre BOM et du CSV de connectivité ; séparation explicite des nets DLC et transceiver pour empêcher que le chemin ESD soit contourné dans la future capture.
- Datasheet TI SLVSH16B Rev. B : 36 V de tension de service, 2,8 pF typiques, AEC-Q101, ±18 kV IEC 61000-4-2 et 3 A IEC 61000-4-5 pour la variante FD. Ce composant n'est pas une protection load-dump ou court-circuit batterie.
- Aucun schéma KiCad, symbole/empreinte, ERC/DRC, PCB, Gerber, BOM achetable, mesure électrique, test/build/CI, flash ou connexion ECU créé/exécuté.


## 29 décembre 2026 — correction du mapping USB natif ESP32-S3 après vérification Espressif

- Vérification directe des guides matériels officiels Espressif : GPIO19 = USB D− et GPIO20 = USB D+. Le mapping inverse introduit dans une mise à jour documentaire récente était incorrect.
- Correction cohérente de `rev-a1-electrical-design.md`, `rev-a1-wiring-net-schedule.md`, `rev-a1-pinout-bom.md` et de la notation dans `rev-a-interconnect.md`. Les contacts USB-C A6/B6 (D+) vont désormais à GPIO20 ; A7/B7 (D−) vont à GPIO19.
- Sources : https://docs.espressif.com/projects/esp-hardware-design-guidelines/en/latest/esp32s3/schematic-checklist.html ; https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html
- Revue documentaire et statique uniquement. Aucun schéma KiCad, ERC/DRC, PCB, Gerber, build, test, CI, mesure, flash, raccordement ECU ou fabrication effectué.


## 29 décembre 2026 — schéma global et registre USB-C consolidés Rev A1

- Ajout de connectors/hardware/rev-a1-wiring-topology.mmd : diagramme Mermaid global reliant le DLC, l’entrée d’alimentation, USB-C/ESP32-S3, SPI/STM32G4, transceivers HS-CAN/SWCAN, supervision TX et séparation du port BENCH.
- Le diagramme distingue explicitement les candidats et les signaux TBD. Il reste une vue fonctionnelle non KiCad, non fabricable ; aucun brochage de production ou circuit d’interlock non résolu n’est inventé.
- Correction des quatre lignes USB du registre connectors/hardware/rev-a1-connectivity.csv : GPIO19/module pad 13 = D− ; GPIO20/module pad 14 = D+. Cette correction aligne le CSV sur les feuilles et le guide matériel Espressif officiel.
- Mise à jour de connectors/hardware/README.md pour référencer le diagramme.
- Revue documentaire et statique uniquement. Aucun ERC/DRC, build, test, CI, mesure, flash, raccordement ECU, écriture physique ou fabrication effectué.

## 29 décembre 2026 — clarification de la plage d'alimentation NCV7356

- Correction de la feuille SWCAN et du registre BOM : distinction entre la plage de caractérisation 5–27 V, le fonctionnement complet 6–18 V, le fonctionnement à tension réduite entre 5 et 6 V et la limite 18–27 V (une minute à 85 °C), conformément à la section VBAT de la datasheet onsemi NCV7356/D Rev.14.
- La broche 5 reste alimentée par un net batterie protégé dédié, jamais par le rail logique +5V_SYS. Les limites absolues du transceiver ne qualifient pas l'entrée d'alimentation globale du Connector.
- Fichiers modifiés : `rev-a1-swc-can-sheet.md`, `rev-a1-pinout-bom.md`, et ce journal. Revue documentaire uniquement ; aucun schéma KiCad, ERC/DRC, PCB, Gerber, build, test, mesure ou raccordement effectué.


## 29 décembre 2026 — contrat électrique détaillé de l'interlock Rev A1

- Création de `connectors/hardware/rev-a1-power-interlock.md` comme spécification de capture de la feuille superviseur/interlock : nets de surveillance, logique de permission TX, table OFF/STARTUP/IDLE/READ_SESSION/FAULT, séquencement et testpoints.
- Recoupement du mode sûr SWCAN avec la feuille NCV7356D1R2G : MODE0=0 et MODE1=0 maintiennent le transceiver en Sleep Mode ; le HS-CAN conserve STB haut en standby. Les gates TX restent indépendantes du contrôle logiciel.
- Le premier PCB reste limité au diagnostic OBD ; TARGET_VCC_SW et BENCH_BUF_OE sont réservés à une future carte fille et restent hors DLC.
- Aucune temporisation, valeur de composant, GPIO de production ou MPN d'interlock n'a été inventé. La sélection du watchdog, des gates, des protections et du régulateur dépend encore des datasheets et du budget électrique.
- Mise à jour de `connectors/hardware/README.md`. Revue documentaire et logique uniquement ; aucun KiCad, footprint, PCB, Gerber, BOM achetable, ERC/DRC, build, test, mesure, flash, communication ECU ou fabrication.


## 29 décembre 2026 — plan d'implantation PCB conceptuel Rev A1

- Création de `connectors/hardware/rev-a1-pcb-floorplan-concept.svg` : plan de placement relatif des zones DLC/protections, transceivers HS-CAN et SWCAN, MCU, USB-C, puissance et superviseur/interlock.
- Le placement suit les contraintes déjà consignées : protections au bord DLC, transceivers proches des protections, voies bus séparées, boucle de puissance éloignée USB/RF et logique sensible, zone RF réservée au module exact, supervision près des commandes d'inhibition TX.
- Le diagramme reprend le mapping USB confirmé GPIO19 = D− et GPIO20 = D+. Il ne donne aucune dimension, empreinte, largeur de piste ou clearance non calculée ; il est explicitement non à l'échelle.
- Le schéma fonctionnel Mermaid `rev-a1-wiring-topology.mmd` reste la vue de connectivité ; ce SVG ajoute uniquement l'intention d'implantation PCB.
- Aucun fichier KiCad, footprint, PCB routé, Gerber, ERC/DRC, BOM fabricable, mesure, test/build/CI, raccordement ECU ou fabrication effectué.

## 29 décembre 2026 — liste d'achat prototype CamaroDiagConnector Rev A1

- Relecture du dossier matériel Rev A1, du pinout/BOM, des feuilles HS-CAN/SWCAN et du contrat d'interlock avant préparation de l'approvisionnement.
- Création de `connectors/hardware/rev-a1-purchase-bom.md` : séparation entre achat prototype de banc, composants de couche physique, équipement de mesure et composants interdits d'achat avant dimensionnement. Quantités proposées : une ESP32-S3-DevKitC-1-N8R8, une NUCLEO-G474RE, une TCAN-SOIC8-EVM, deux TCAN1042VDRQ1, deux NCV7356D1R2G, deux ESD2CANFD36DBZRQ1 et deux SZNUP1105LT1G (ces derniers après confirmation de la variante et du brochage).
- Point de vigilance d'approvisionnement ajouté : ne pas confondre NCV7356D1R2G avec NCV7356D1G. La fiche onsemi et les distributeurs n'expriment pas le statut de conditionnement de la même façon ; l'achat doit conserver le code exact, la traçabilité et le lot. Le TCAN1042DEVM historique est indiqué obsolète par TI ; la TCAN-SOIC8-EVM est retenue comme carte d'évaluation actuelle.
- Les composants d'entrée VBAT, TVS load-dump, eFuse, buck, superviseur, watchdog, gates TX, USB-C et connecteurs PCB restent exclus de l'achat : leurs profils électriques, valeurs et MPN ne sont pas encore dimensionnés.
- Mise à jour de `connectors/hardware/README.md` pour référencer la liste d'achat.
- Fichiers modifiés : `connectors/hardware/rev-a1-purchase-bom.md` (créé), `connectors/hardware/README.md`, et ce journal.
- Revue documentaire et statique uniquement. Aucun schéma KiCad, footprint, ERC/DRC, build, test, CI, mesure électrique, flash, communication ECU, fabrication ou achat réel effectué. Aucun raccordement à la Camaro.
- Prochaine action : finaliser le choix documenté du superviseur/watchdog et des gates TX, puis dimensionner l'entrée VBAT et les rails avant de créer les feuilles CAO détaillées. La liste d'achat prototype ne vaut pas BOM de production.

## 29 décembre 2026 — clarification du périmètre GMLAN/J2534 du Connector

- Après revue du registre de câblage DLC, clarification que la liste d'achat prototype Rev A1 ne couvre que les voies candidates HS-CAN et SWCAN ; elle n'est pas une BOM complète GMLAN ni une interface J2534.
- Ajout à la BOM d'une section bloquant explicitement les achats de transceivers/multiplexeurs supplémentaires tant que les schémas électriques GM exacts de la Camaro cible et les protocoles J2534 retenus ne sont pas confirmés.
- Réseaux à vérifier sur la cible : DLC 1 Low Speed GMLAN, 6/14 High Speed GMLAN, 3/11 Mid Speed GMLAN et 12/13 Chassis High Speed GMLAN. Ce sont des allocations documentaires GM à confirmer sur le schéma exact du véhicule, pas des affirmations que chaque réseau est présent.
- Rappel architectural ajouté : J2534 est un contrat Pass-Thru matériel/firmware/driver/API, pas un composant à acheter. La conformité exige un périmètre de versions, protocoles et fonctions implémentés et documentés.
- Aucun composant additionnel n'est déclaré achetable ; aucun MPN VPW/PWM/K-Line/multiplexage n'est inventé.
- Aucun test, build, CI, mesure électrique, connexion véhicule ou fabrication effectués.


## 2026-12-29 — Connector : architecture physique multi-protocoles Rev A2

Poursuite du lot matériel CamaroDiagConnector à la demande de l'utilisateur, avec objectif de produire le PCB autonome complet et non une simple carte HS-CAN/SWCAN.

- Relecture du cahier matériel, du pinout/BOM Rev A1, de l'avant-projet électrique, du contrat d'interlock, du net schedule, de la topologie et de la liste d'achat. Aucun projet KiCad (.kicad_sch/.kicad_pcb) n'existait dans les résultats de recherche du dépôt : les fichiers existants sont des spécifications textuelles/diagrammes, pas des artefacts CAO.
- Recherche des affectations DLC et des exigences J2534 : la définition GM du DLC X84 distingue DLC 1 Low-Speed GMLAN, DLC 2 Class 2, DLC 3/11 Mid-Speed GMLAN (+/−) ou Object High-Speed (+/−), DLC 6/14 HS-GMLAN, DLC 7 K-Line, DLC 12/13 Chassis HS-GMLAN et DLC 16 VBAT. La présence réelle doit encore être confirmée sur le schéma OEM exact de chaque variante Camaro ciblée.
- Correction d'architecture : DLC 3/11 est une voie différentielle CAN indépendante, et non une seconde SWCAN. SWCAN GM reste sur DLC 1. Ajout de voies distinctes pour CAN 6/14, chassis CAN 12/13, CAN 3/11, J1850 VPW (2), J1850 PWM (2/10), K-Line/L-Line (7/15), et ressources programmables J2534 à traiter dans le périmètre de conformité retenu.
- Création de `connectors/hardware/rev-a2-j2534-gmlan-architecture.md` : matrice DLC, mapping de ressources J2534-1, extensions J2534-2 orientées GM, partition du PCB en blocs, interlocks, conditions de sélection des PHY et livrables requis pour déclarer le PCB complet.
- Mise à jour de `connectors/hardware/README.md` pour faire de Rev A2 la référence de périmètre et de `rev-a1-pinout-bom.md` / `rev-a1-electrical-design.md` pour marquer les hypothèses Rev A1 supersédées. Correction du MPN TI de protection ESD dans le registre : `ESD2CANFD36DBZRQ1` (DBZ/SOT-23-3), confirmé par TI ; la variante candidate `ESD2CANFD36QDBZRQ1` était erronée.
- Sources externes consultées : documentation de service GM DLC X84 (2013 Camaro ZL1, définition générique des circuits DLC), procédure de diagnostic Camaro 2012 (liste des réseaux DLC), SAE J2534-1_0500:2022 (ProtocolID, brochage et alimentation programmable), fiche TI ESD2CANFD36-Q1 et fiche onsemi NCV7356.
- Aucun composant de puissance, PHY VPW/PWM/K-Line, commutateur de broches, superviseur ou générateur programmable n'est encore figé. Aucun schéma KiCad, footprint, PCB, Gerber ou BOM de fabrication n'est revendiqué ; aucune mesure électrique, compilation, test, CI ou connexion véhicule n'a été effectuée.
- Commit(s) de cette reprise : `1707a25d375a39d711bdb26f118153c6cfb26034`, `6886c7cfd06f0fb5dbd259691a787181bb4b501d`, `147547d4752b65973ab8e372c350dd74dca6e097`, `588b7ae4118f5f0a3c7b9a5d8798b2b769fef5a1`, `bacffc594c382cc9d5e094fdf933660c3a2d501c`.
- Suite immédiate : vérifier les schémas électriques OEM Camaro 2012–2015 3.6 LFX par année/marché, établir le profil de conformité J2534-1/-2 réellement visé, sélectionner les PHY et composants de protection par datasheet, puis capturer les feuilles KiCad hiérarchiques. Le PCB reste non fabricable jusqu'à revue ERC/DRC et validation électrique au jalon explicitement autorisé.


## 2026-12-29 — étude des PHY J1850 et correction Mid-Speed GMLAN

- Complément de recherche sur les couches physiques : AU5780A est bien un transceiver J1850 VPW historique, mais les références de commande consultées sont obsolètes/non fabriquées ; il est exclu de la BOM de production. J1850 PWM n'a pas été associé à un transceiver intégré actif fiable : les sources techniques consultées décrivent un étage discret BUS+/BUS− avec réception et contrôle dédiés. Aucun schéma de tiers n'est copié ni déclaré validé.
- La documentation GM Mid-Speed GMLAN consultée décrit un bus différentiel jusqu'à 125 kbit/s avec des niveaux dominant/récessif distincts de la couche HS-CAN ISO 11898-2. La voie DLC 3/11 est donc maintenant spécifiée comme PHY GMLAN dédié à déterminer, et non comme un canal TCAN1042 générique.
- L9637 de ST est identifié comme candidat actif pour ISO 9141 K-Line, sans approbation de footprint, niveaux logiques ou réseau L-Line à ce stade.
- Mise à jour de connectors/hardware/rev-a2-j2534-gmlan-architecture.md avec cette étude et ses conséquences d'achat. Références documentaires : datasheet onsemi NCV7356, TI TCAN1042V-Q1 / ESD2CANFD36-Q1, ST L9637, documentation AU5780A et SAE J2534-1:2022.
- Aucun achat recommandé pour AU5780A ou les étages discrets J1850 avant conception et revue. Aucun composant VPW/PWM final, aucun PHY Mid-Speed, aucune protection d'entrée ou alimentation finale n'est encore sélectionné.
- Aucun schéma KiCad, footprint, PCB, Gerber ou BOM de fabrication n'est revendiqué. Aucun test, build, CI, mesure électrique ou essai véhicule n'a été exécuté.
- Commit : b4441e5c6b25b2bd2fe61849c8e3da8a38a2b192.


## 2026-12-29 — première matrice réseau OEM Camaro LFX

- Consultation des schémas de service 2012 Chevrolet Camaro V6-3.6L (moteur LFX) : le manuel présente séparément High Speed GMLAN, High Speed GMLAN Bus 2 et Low Speed GMLAN. Les schémas X84 associent la voie low-speed à DLC 1, la voie HS principale à DLC 6/14 et la seconde voie HS à DLC 12/13. Aucun Mid-Speed/Object GMLAN DLC 3/11 n'apparaît dans les schémas de communication 2012 V6 consultés.
- Mise à jour de la section données véhicule de rev-a2-j2534-gmlan-architecture.md : le premier lot LFX ne doit pas recevoir un PHY 3/11 sans preuve OEM ; la carte garde une architecture modulaire, mais la présence des réseaux 2013–2015 et des variantes marché/options reste à vérifier individuellement.
- Source : https://charm.li/Chevrolet/2012/Camaro%20V6-3.6L/Repair%20and%20Diagnosis/Powertrain%20Management/Computers%20and%20Control%20Systems/Information%20Bus/Diagrams/Electrical%20Diagrams/ (schémas de communication OEM reproduits dans la documentation de service).
- Aucun brochage ECM complet, MPN de PHY, schéma KiCad ou routage PCB n'est déclaré validé par cette seule source. Pas de tests/build/CI/mesures ou essai véhicule.
- Commit : f0f48886b18f247cca285b80dc3d9eef9a9c7c6b.


## 2026-12-29 — allocation MCU des trois réseaux Camaro 2012 LFX

- Vérification directe de la datasheet officielle ST DS12288 Rev 6 : STM32G474RET6 dispose de trois contrôleurs FDCAN indépendants, pas seulement un ou deux. Le pinout LQFP64 confirme FDCAN1 RX/TX sur PA11/PA12 (pads 45/46), FDCAN2 RX/TX sur PB5/PB6 (pads 58/59) et FDCAN3 RX/TX sur PA8/PA15 (pads 42/51).
- Décision matérielle : conserver STM32G474RET6 pour piloter sans contrôleur CAN externe les trois réseaux observés dans les schémas Camaro 2012 V6-3.6L : HS-GMLAN principal, HS-GMLAN Bus 2/chassis et Low-Speed GMLAN/SWCAN. Chaque contrôleur garde son transceiver physique et son gate TX indépendant.
- Création de connectors/hardware/rev-a2-stm32g474-pin-allocation.md avec le mapping complet candidat. Détection d'un conflit dans le registre Rev A1 : PB6 était attribué au SPI CS alors qu'il est nécessaire à FDCAN2_TX. Le CS candidat est déplacé vers PB7 (pad 60), à intégrer au firmware/Board HAL avant activation. Les GPIO READY/heartbeats/interlock restent à allouer après table complète.
- README matériel et architecture Rev A2 mis à jour pour référencer cette décision. Le firmware actuel n'est pas déclaré compatible avec FDCAN2/FDCAN3 : leur intégration logicielle reste à faire.
- Source fabricant : https://www.st.com/resource/en/datasheet/stm32g474re.pdf (Table 1, trois FDCAN ; Table 12, AF/pads LQFP64). Aucun test FDCAN, build, CI, mesure électrique ou essai véhicule n'a été exécuté.
- Commits : 66bd8221cea4e1e7b8f08a4fee5e5ba08eaba0cf ; a166d9eadaa0986b4d79aead956c7fd13ed6ac14 ; 1dbdc973be3d11699fac531ed5d83bb46a6581cf.


## 2026-12-29 — arbre d'alimentation Rev A2 et shortlist MPN

- Création de connectors/hardware/rev-a2-power-tree-candidates.md et référencement dans README + architecture Rev A2.
- Shortlist documentée (non BOM approuvée) : LM74800QDRRRQ1 pour chemin VBAT/reverse/OVP avec deux MOSFETs externes ; LM65635SRZTRQ1 pour +5V_SYS (3–65 V, 3,5 A, 70 V transitoire <100 ms, AEC-Q100) ; TPS62133AQRGTRQ1 pour +3V3_SYS depuis 5 V (3–17 V, 3 A) ; LM5176QPWPRQ1 pour la sortie J2534 programmable 5–20 V (buck-boost 4,2–55 V, quatre MOSFETs externes).
- La sélection conserve les composants externes à dimensionner comme décisions ouvertes : TVS et fuse d'entrée, MOSFETs back-to-back, inductances/capacités, sense resistors, compensation, DAC, OVP indépendante, matrice de routage, courant sink pin 15 et supervision/watchdogs. Aucun seuil, valeur passive ou largeur de piste n'est inventé.
- Sources fabricant : pages produit TI LM74800-Q1, LM65635-Q1, TPS62133A-Q1 et LM5176-Q1. Les MPN exacts sont des candidats actifs repérés ; les stocks ne sont pas confirmés et aucune commande n'est passée.
- Aucun schéma de puissance KiCad, calcul thermique/transitoire final, ERC/DRC, build, test ou mesure n'a été exécuté.
- Commits : dbbe8a8cd4f9aa72e1b35c4f2238f12e300e7e0e ; 185f61a0920c5fe726b5075c2e8adf9a714ebde2 ; 682e07ae65e994e1ac24f75b7f22ef9b216a5be0.


## 2026-12-29 — validation documentaire du PHY K-Line

- Vérification de la page produit ST et de la datasheet L9637 : le MPN automobile E-L9637D013TR est actif, SO-8, interface ISO 9141, VS 4,5–36 V (40 V transitoires), VCC 3–7 V, entrée TX TTL, sorties RX/LO référencées à VCC et limite K typique 60 mA.
- La conception peut étudier VCC=3,3 V pour les GPIO STM32, mais la datasheet indique les essais caractéristiques à 5 V et garantit la plage VCC par conception : la revue détaillée des seuils reste requise. L9637 n'est pas assimilé à un driver L-Line complet : LI/LO forment le comparateur L, un étage de sortie L-Line externe reste à concevoir.
- Mise à jour de rev-a2-j2534-gmlan-architecture.md avec MPN exact et limites. Pas d'achat recommandé, pas de footprint ni de schéma K/L final.
- Source : https://www.st.com/resource/en/datasheet/l9637.pdf ; https://www.st.com/en/automotive-analog-and-power/l9637.html.
- Commit : f7feaaaa5eb5c54db3ff3f311ff5e3215ba5c232.


## 2026-12-29 — voie J1850 VPW/PWM : architecture discrète

- Recherche des composants intégrés : NXP confirme MC33390 archivé/non fabriqué sans remplacement ; AU5780A est historique et non retenu ; MC33990 reste ancien/non qualifié pour achat. Aucun transceiver VPW intégré actif n'a été validé. La voie J1850 doit donc être étudiée en architecture discrète.
- Création de connectors/hardware/rev-a2-j1850-phy-study.md : décomposition VPW (BUS+ 7 V) et PWM (BUS+/BUS− 5 V), drivers séparés, récepteurs comparateurs, rail V_J1850, protections et interlocks. La datasheet STN1110 est utilisée uniquement comme référence de décomposition fonctionnelle ; aucune valeur ni schéma tiers n'est copié tel quel.
- Le rail buck-boost LM5176-Q1 existant peut être étudié comme source 5–7 V de la voie J1850 ou comme sortie J2534, mais la matrice doit rendre les deux usages mutuellement exclusifs. Pas de connexion simultanée à un bus et à une broche J2534.
- README matériel et architecture Rev A2 mis à jour. Aucun MPN discret de puissance/comparateur/TVS n'est approuvé ; pas de schéma J1850 final, pas d'achat recommandé, pas de tests/build/CI/mesures ou essais véhicule.
- Sources : https://www.nxp.com/products/MC33390 ; https://media.digikey.com/pdf/Data%20Sheets/NXP%20PDFs/AU5780A_2.pdf ; https://cdn.sparkfun.com/assets/6/4/9/f/6/stn1110-ds.pdf.
- Commits : 074d240f0bc9310533ed0ed8022acaf8a28de763 ; c46e66a87711dae20da7f943dc1f8aa55a4d9f7a ; 34e5cc43508068d09977d163697387edfe7715a2.


## 2026-12-29 — interlock matériel Rev A2 et watchdogs MCU

- Création de connectors/hardware/rev-a2-hardware-interlock.md : état sûr par PHY, surveillance séparée ESP32-S3/STM32G474, autorisation SAFETY_OK, coupure sur brownout/timeout/conflit/déconnexion, séquence de session et points de schéma.
- Candidat watchdog identifié : 2 × TPS3435CAGBJDDFRQ1 (TI, SOT-23-8, pinout C, timeout 100 ms, sortie active-bas open-drain, latched, WD-EN/MR accessibles). Chaque MCU est surveillé indépendamment ; WDO doit inhiber les trois voies CAN/SWCAN et les autres sorties, avec réarmement explicite. Le watchdog timeout ne détecte pas un heartbeat trop rapide : cette limite est documentée et une surveillance window complémentaire reste à décider.
- Règles d'état sûr confirmées sur datasheet : TCAN1042 en standby via STB ; NCV7356 en sleep avec MODE0=MODE1=0 et TxD récessif ; L9637 TX haut ; J1850 drivers et sortie programmable inhibés. Les pull externes et la séquence de rails doivent assurer ces états même si un MCU est non alimenté.
- README et architecture Rev A2 référencent ce document. Aucun MPN de portes logiques, PGOOD, latch externe, MOSFET de coupure ou valeurs de pull n'est encore figé. Aucun essai de défaut/watchdog/coupure, build, test, CI ou mesure n'a été exécuté.
- Sources : https://www.ti.com/product/TPS3435-Q1 ; https://www.ti.com/lit/ds/symlink/tps3435-q1.pdf ; https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf ; https://www.ti.com/product/TCAN1042V-Q1 ; https://www.st.com/resource/en/datasheet/l9637.pdf.
- Commits : 3a0f9973529f1b128a6814716c60ab1ad95f54c7 ; 170eecc0cfa020d009816451131a08de6626d04e ; 7578226ea7db526c5abbb3b9dc23785717073e38.


## 2026-12-29 — allocation étendue des IO STM32G474

- Extension de rev-a2-stm32g474-pin-allocation.md avec les périphériques restants vérifiés dans la datasheet ST DS12288 Rev 6 : USART2 PA2/PA3 pour K-Line, DAC1_OUT1 PA4 pour consigne de sortie programmable, ADC PA0/PA1/PC0–PC4 pour mesures, TIM3_CH1..CH4 PC6..PC9 pour la voie J1850, TIM15_CH1 PB14 pour capture PWM RX, et GPIO PB0/PB2/PB10–PB15/PC10–PC13/PA9–PA10 pour heartbeat, ready, modes, enables et retours sécurité.
- Tous les pads LQFP64 sont consignés dans le tableau. La répartition sépare les 3 FDCAN, SPI1, UART, DAC, ADC, timers et interlock ; PB6 reste FDCAN2_TX et PB7 reste SPI CS.
- Contrôle des contraintes : PA13/PA14 conservés pour SWD, PA15 utilisé FDCAN3_TX avec JTAG désactivé (SWD uniquement), PB8-BOOT0 réservé, PC13 seulement entrée statique, les sorties véhicules passent par gates matériels et non directement depuis les GPIO.
- Le mapping est candidat de capture ; il reste à importer dans CubeMX et à confronter au firmware Board HAL. Aucun firmware modifié, build, test, CI, mesure ou essai véhicule.
- Source : ST DS12288 Rev 6, Table 12 (pins/AF LQFP64) et Table 13 (AF), https://www.st.com/resource/en/datasheet/stm32g474re.pdf.
- Commit : 51d34745aee5490a1c2b39d4ff70478db47f4d27.


## 2026-12-29 — harmonisation README et pinout Rev A2

- Mise à jour du README matériel : retrait du descriptif Rev A1 devenu obsolète (contrôleur temps réel optionnel, un seul transceiver HS-CAN/SWCAN) et remplacement par l'architecture Rev A2 : ESP32-S3 hôte, STM32G474RET6 trois FDCAN, trois PHY Camaro LFX, canaux J2534 additionnels, matrice DLC haute impédance et alimentation programmable protégée.
- Correction des contradictions internes du pin allocation : les GPIO READY/heartbeats/modes/retours sécurité sont maintenant référencées à la section 7, les états reset et gates matériels restent à détailler. La documentation ne dit plus que ces GPIO sont « non allouées ».
- Aucun schéma KiCad/PCB ni fichier de fabrication n'est encore présent. Aucun test/build/CI/mesure ou essai véhicule.
- Commits : 0c921a26896c5cc590be17656a9201a39b4408f3 ; f67cd42178fc143f8a5ef7c4b463da03c56e64bf.


## 2026-12-29 — contrainte d'entrée LM5176 / protection VBAT

- Revue croisée des plages VIN du chemin de puissance : LM74800-Q1 est limité à 65 V, alors que le LM5176-Q1 de la sortie programmable accepte 4,2–55 V. Ajout d'une exigence explicite : l'OVP réel du rail U_PROG doit rester sous 55 V avec marges/tolérances, et la sortie programmable doit être matériellement inhibée si VBAT chute sous 4,2 V pendant le démarrage moteur. Le buck 5 V principal LM65635-Q1 conserve sa plage 3–65 V / transitoire 70 V <100 ms.
- Mise à jour de rev-a2-power-tree-candidates.md ; aucun seuil OVP, TVS, MOSFET ou calcul transitoire n'est encore figé.
- Commit : 786dce2c255049e537e73001e7ab381281ee4945.


## 2026-12-29 — quatrième voie GMLAN optionnelle DLC 3/11

- Nouvelle preuve variante : une documentation de câblage Camaro 2013 V6 3.6L LFX indique Mid-Speed GMLAN (+/−) sur DLC 3/11 avec l'option UPH. Les documents 2012 V6 consultés montrent trois réseaux (LS pin1, HS 6/14, HS Bus2 12/13), tandis que des fiches de connecteur 2015 ZL1 montrent aussi le pin 3/11 et une fiche 2016 LT 3.6L hors cible le montre non occupé. Conclusion : présence conditionnelle par année/options ; ne pas supposer absence ou présence générale.
- Correction de l'architecture Rev A2 : une quatrième voie différentielle optionnelle est réservée sur DLC 3/11, avec PHY GMLAN dédié à qualifier (Mid-Speed ou Object HS) et contrôleur CAN externe MCP2518FD via SPI2. Ne pas l'assimiler à un transceiver HS-CAN ISO 11898-2 ou à une deuxième SWCAN.
- Extension du mapping STM32G474 : SPI2 PB13/PB14/PB15, CS PB12, INT PB1 ; quartz 40 MHz externe. Les trois FDCAN internes restent dédiés aux réseaux HS principal, chassis et SWCAN. Les demandes de mode/enable sont regroupées sur un TCA9539-Q1 16-bit (MPN TCA9539QPWRQ1, TSSOP-24, AEC-Q100) piloté par I2C logiciel sur PB10/PB11 ; sorties de l'expander non-safety et maintenues dans des états sûrs par pulls externes.
- Mise à jour du README matériel et de l'architecture/pin allocation. Le MPN automobile exact MCP2518FD et le PHY de DLC 3/11 restent à sélectionner ; aucun contrôleur CAN externe ni PHY n'est encore figé.
- Sources : https://es.scribd.com/document/884793514/Diagrama-Electrico-Chevrolet-Camaro-2013-3-6l (source secondaire, à corroborer par GM natif) ; https://www.microchip.com/en-us/products/interface-networking-connectivity/can/can-external-controllers ; https://ww1.microchip.com/downloads/aemDocuments/documents/OTH/ProductDocuments/DataSheets/External-CAN-FD-Controller-with-SPI-Interface-DS20006027B.pdf ; https://www.ti.com/product/TCA9539-Q1.
- Aucun schéma KiCad/PCB, build, test, CI, mesure ou essai véhicule.
- Commits : cc477cfe0a539f9da7295628eb5dcd6532cf0aa0 ; 8d0ab4822b07a4933d511e9a6479a4417ec59310 ; 4c8c308a4be98c404d1bc6b7f74b45730321c64d ; 3b190e25936586e9a19a2df0e7e91baec6c66178.


## 2026-12-29 — harmonisation contrôleurs internes et externe

- Mise à jour du bloc conséquences PCB de rev-a2-stm32g474-pin-allocation.md : trois voies internes FDCAN1/2/3 vers HS principal, chassis et SWCAN ; quatrième voie DLC3/11 optionnelle via MCP2518FD/SPI2 avec son PHY dédié et son enable propre. L'interlock global coupe les quatre voies.
- Aucun autre mapping de pin n'a été changé dans cette correction.
- Commit : a7813736d71ba67155061f8e81b34e23d2a8bd86.


## 2026-12-29 — correction pinout SPI2 / GPIO expander

- Revue de la table d'allocation après ajout MCP2518FD : suppression du doublon J1850_PWM_RX qui était encore listé PB14 alors que PB14 est maintenant SPI2_MISO. La capture PWM RX est conservée uniquement sur PC5 en entrée EXTI.
- Ajout des sources Microchip MCP2518FD et TI TCA9539-Q1 dans le pinout ; documentation des pads SPI2 PB13/PB14/PB15, CS PB12, INT PB1, I2C logiciel PB10/PB11 et PC5 EXTI. README mis à jour pour refléter trois FDCAN internes + contrôleur externe optionnel.
- Aucun test de conflit pin, configuration CubeMX, schéma KiCad ou ERC/DRC exécuté ; allocation candidate uniquement.
- Commits : 67e405c8ac1f2a8984b0570e17eb189cb983f4bf ; 0b234e1065d119d20b23f618aa8a6e8ecdd88ba7.


## 2026-12-29 — sélection du PHY Mid-Speed GMLAN

- Recherche de la couche physique ISO 11898-3 / CAN fault-tolerant : NXP TJA1054A est en fin de vie, mais le TJA1055T reste actif. La variante TJA1055T/3/2Z est annoncée pour logique MCU 3 V, SO14, fonctionnement jusqu'à 125 kbit/s et transmission/réception différentielle avec modes de secours single-wire.
- Les niveaux documentés pour Mid-Speed GMLAN (CAN+ récessif 0 V/dominant 3,6 V ; CAN− récessif 5 V/dominant 1,4 V) correspondent à la famille fault-tolerant CAN ISO 11898-3. TJA1055T/3/2Z devient le candidat prioritaire pour DLC 3/11 Mid-Speed ; si le réseau s'avère Object HS, un PHY HS-CAN ISO 11898-2 distinct sera requis. Aucun TJA1054A obsolète ne sera acheté.
- Architecture Rev A2 et pin allocation mis à jour avec ce candidat. MCP2518FD reste le contrôleur de liaison externe ; son code de commande automotive special-order et son PHY exact doivent encore être confirmés. Le TJA1055 ne remplace pas le contrôleur.
- Sources : https://www.nxp.com/products/TJA1055T ; https://www.nxp.com/docs/en/data-sheet/TJA1055.pdf ; https://www.nxp.com/products/TJA1054A ; https://www.seattleautomotive.com/files/EL06-7401SEM-1.pdf.
- Aucun achat, schéma KiCad, calcul thermique, test, build, CI ou mesure électrique.
- Commits : a951a6bae7e7b84ce57aaadba2c868666c4ac757 ; 259cce53cef36061e426243a7f150ff5a0895755.


## 2026-12-29 — re-baseline CamaroDiagConnector sur VXDIAG VCX FD

- À la demande de l'utilisateur, le benchmark matériel est corrigé : la référence est le **VXDIAG VCX FD**, pas le VCX PLUS.
- Relecture de l'état réel de la branche et de la PR : branche `chore/unified-ci`, PR #139 ouverte/draft/non fusionnée, HEAD initial `5d8f29d263e893e7d027c48428ea97047fcb9e9a). Le worklog principal a été relu avant modification.
- Sources fabricant consultées : comparaison officielle VCX, page produit VCX FD et FAQ officielle. La FAQ indique que le VCX FD est actuellement centré sur GM et Ford/Mazda ; il ne faut donc pas présenter la licence comme une activation instantanée de toutes les marques. La page produit/fabricant annonce double processeur, DoIP, CAN FD, USB-C/WLAN/Ethernet et alimentation 9–36 V. La fiche Automan annonce trois canaux CAN FD simultanés jusqu'à 5 Mbit/s ; ce chiffre est conservé comme cible de benchmark, à confirmer contractuellement.
- Nouveau document `connectors/hardware/rev-a2-vcx-fd-reference-architecture.md` : matrice fonctionnelle, distinction matériel/licence/API OEM, architecture processeur réseau + protocole, blocs électriques, règles de commutation DLC et critères de gel BOM/PCB.
- Nouveau diagramme logique `connectors/hardware/rev-a2-vcx-fd-block-architecture.mmd` : entrée DLC, matrice protégée, trois canaux CAN FD, PHY legacy séparés, DoIP, double domaine processeur, alimentation et superviseur de sécurité.
- README, architecture J2534/GMLAN et pin allocation STM32G474 complétés pour marquer les anciennes hypothèses comme provisoires. Le STM32G474 reste un candidat de prototype trois-FDCAN ; ESP32-S3 n'est plus figé comme processeur réseau final.
- Les documents Rev A1/Rev A2 restent des études : aucun schéma KiCad, PCB, matrice DLC détaillée, PHY DoIP, BOM finale ni qualification des composants n'est déclaré terminé.
- Aucun achat, fabrication, test, build, CI, mesure électrique ou essai véhicule exécuté. Aucun firmware, Firebase, licence ou donnée ECU modifié.


## 2026-12-29 — correction du budget de contrôleurs CAN

- Revue de cohérence après re-baseline VCX FD : l'ancien pinout affectait FDCAN3 au SWCAN, ce qui ne laissait que deux canaux CAN FD simultanés. Cette répartition ne répondait pas à la cible de trois canaux CAN FD.
- Correction documentaire : FDCAN1/2/3 sont désormais réservés aux trois canaux CAN FD A/B/C. SWCAN et Mid-Speed/fault-tolerant CAN reçoivent chacun un contrôleur externe indépendant et un PHY dédié s'ils doivent fonctionner simultanément.
- Nouveau document `connectors/hardware/rev-a2-vcx-fd-channel-controller-matrix.md` : matrice des cinq contrôleurs CAN logiques, séparation contrôleur/PHY, contraintes SPI/CS/IRQ/clock/reset et critères de gel.
- Le MCP2518FD reste un candidat pour les deux voies externes, mais deux composants séparés seraient nécessaires ; MPN automotive, fréquence, débit SPI, IRQ, DMA et pinout restent ouverts.
- Pinout et architecture J2534/GMLAN annotés : les anciennes affectations FDCAN3→SWCAN sont supersédées.
- Aucun schéma KiCad, achat, test, build, CI, mesure électrique ou essai véhicule. Pas de modification firmware.

## 2026-12-29 — conception logique de la matrice DLC et clarification DoIP

- Étude des allocations générales SAE J1962 et des options DoIP ISO 13400-3/-4. Le lien DoIP sur DLC est 100BASE-TX (deux paires), et non 100BASE-T1 directement sur le connecteur.
- Documenté les deux affectations DoIP : option 1 RX sur pins 3/11, option 2 RX sur pins 1/9, TX sur 12/13 et ligne activation sur pin 8. Ces broches pouvant être utilisées par des fonctions OEM, la matrice doit assurer une sélection exclusive et un profil validé.
- Créé connectors/hardware/rev-a2-dlc-routing-matrix.md : affectation de chaque contact J1962, topologie protection→sensing→commutation→PHY, séquence break-before-make, interlocks, contraintes de terre, séparation pin 16 et DoIP.
- Créé connectors/hardware/rev-a2-dlc-net-schedule.csv : nets canoniques DLC_Pxx_RAW/PROT/SENSE/SW et contraintes de paires/interlocks.
- Clarification de composant : NXP TJA1103 est un PHY 100BASE-T1 et ne convient pas comme PHY direct du DLC DoIP ISO 13400-3 (100BASE-TX). Le choix du PHY 100BASE-TX et des magnétics reste ouvert.
- Étude relais : Panasonic TXS2-12V-1 est un relais signal 2 Form C, 1 A/30 V DC, mais la documentation consultée ne le qualifie pas AEC-Q et ne justifie pas son usage production. Il n'est pas sélectionné. Les multiplexeurs analogiques génériques ne sont pas non plus retenus sans preuve de tenue transitoire, capacité, Ron et bande passante.
- Le profil Camaro Gen 5 peut réutiliser certaines broches discrétionnaires (pin 1 SWCAN candidate, pins 3/11 Mid-Speed candidate sur certaines options) ; aucun mapping universel n'est déduit. Validation OEM par VIN/année/options obligatoire.
- README, architecture de référence et diagramme de blocs mis à jour. Pas de schéma KiCad, PCB, BOM finale, achat, build, test, CI, mesure électrique ou essai véhicule. Aucune modification firmware/Firebase.

## 2026-12-29 — présélection PHY DoIP DLC

- Recherche de PHY 100BASE-TX automobile : TI DP83848Q-Q1 est ACTIVE, AEC-Q100 Grade 2, 10/100BASE-TX, MII/RMII, 3,3 V ; il devient le candidat principal PHY du DLC DoIP.
- Nouveau document connectors/hardware/rev-a2-doip-phy-study.md : besoin ISO 13400-3, candidat DP83848Q-Q1, architecture MAC/PHY/MDI/magnétics, implications sur SoC réseau et distinction 100BASE-TX DLC vs 100BASE-T1 embarqué.
- L'ESP32-S3 ne doit pas être supposé fournir un MAC MII/RMII natif pour ce PHY ; un MAC/bridge externe doit être justifié si ce SoC reste retenu pour le réseau.
- Aucun magnétics, protection, oscillateur ou MPN d'alimentation n'est encore sélectionné. DP83848Q-Q1 est une présélection et non une BOM approuvée.
- Aucun schéma KiCad, achat, test, build, CI, mesure ou essai véhicule. Pas de modification firmware/Firebase.


## 2026-12-29 — stratégie d'assemblage CamaroDiagConnector sans soudure CMS utilisateur

- Contrainte utilisateur intégrée à la conception : l'utilisateur ne dispose pas de l'équipement nécessaire à la soudure CMS. Aucun composant CMS ne doit lui être confié pour soudure ou reprise ; l'objectif est de limiter son assemblage au montage mécanique, au branchement de faisceaux détrompés et au serrage de borniers.
- Création de `connectors/hardware/rev-a2-assembly-and-sourcing-strategy.md` : séparation prototype de banc sur modules préassemblés / version intégrée sur PCBA assemblée en usine ; règles de connectique, partition fonctionnelle, contrat de livraison PCBA, nomenclature par catégories et critères avant achat/fabrication.
- Mise à jour de `connectors/hardware/README.md` pour rendre cette stratégie visible dans le dossier matériel.
- La stratégie ne fige pas de modules tiers non vérifiés, de MPN, de fabricant PCBA, de coût ou de PCB. Les modules d'évaluation restent réservés au banc tant que leurs limites électriques et protections ne sont pas validées.
- État matériel inchangé : schéma KiCad non commencé, PCB non commencé, BOM finale non établie, aucun achat/fabrication/assemblage effectué.
- Aucun test, build, CI, mesure électrique, essai sur véhicule ou programmation ECU exécuté. PR #139 reste ouverte et en brouillon ; aucune fusion ni release.


## 2026-12-29 — interconnexion modulaire et zéro soudure utilisateur

- Extension de la contrainte d'assemblage : aucune soudure manuelle ne sera demandée à l'utilisateur, y compris THT ou broches de modules ; les cartes/modules doivent être livrés avec connecteurs déjà montés et les faisceaux sertis industriellement.
- Création de `connectors/hardware/rev-a2-assembly-interconnect-plan.md` : découpage physique par domaines (calcul, temps réel, contrôleurs, PHY/protections, matrice DLC, puissance, DoIP), règles de connectique détrompée, séquence d'assemblage du prototype de banc, contrat PCBA et outillage utilisateur visé.
- Mise à jour du README matériel pour référencer le plan d'interconnexion modulaire.
- Les connecteurs et MPN restent volontairement non sélectionnés : courants, débits, impédances, environnement, distances d'isolement et retours de masse doivent être fermés avant achat. Aucun module de loisir ou carte d'évaluation n'est assimilé à une interface automobile qualifiée.
- Aucun schéma KiCad, PCB, BOM finale, achat, fabrication, assemblage, mesure, test, build, CI ou essai véhicule exécuté. Aucun firmware, Firebase ou profil ECU modifié.
- Commits : `277cd62d3cfdc0923d86cfef638dd0aa96854695` (plan d'interconnexion), `19dc4fa7a817e787977ad62704c81b2e4dccdbcf` (README).


## 2026-12-29 — évaluation des modules préassemblés pour le prototype

- Relecture du worklog et des documents d'assemblage Rev A2 avant poursuite. PR #139 toujours ouverte, draft, non fusionnée ; HEAD de départ `fd58f46b6d7451ffaae47ae40aa7ea29f6fe8fac`.
- Création de `connectors/hardware/rev-a2-prototype-module-assessment.md` et ajout au README matériel.
- NUCLEO-G474RE : produit ST actif et documentation fabricant disponible ; candidat de banc uniquement, à acheter seulement dans une variante où les headers requis sont déjà montés.
- ESP32-S3-DevKitC-1 v1.1 : candidat de banc uniquement ; le guide officiel décrit les headers d'E/S, mais la variante commandée doit être confirmée avec connecteurs installés. Aucun header à souder par l'utilisateur.
- MCP2518FD Click / MCP251863 Click : modules avec PHY HS-CAN documentés, mais pages consultées indiquent indisponibilité ; leur PHY HS-CAN ne convient pas aux voies SWCAN ou ISO 11898-3 Mid-Speed. Non retenus à l'achat.
- ADM00576 est une carte mère d'évaluation nécessitant un Click séparé et ajoutant un MCU PIC32 ; elle ne remplace pas les contrôleurs SPI externes dédiés de l'architecture.
- Architecture de prototype conservée : trois FDCAN Nucleo pour CAN FD A/B/C ; deux contrôleurs externes indépendants sur une future petite PCBA usine pour SWCAN et Mid-Speed, chacun avec PHY dédié ; carte de protection/matrice DLC séparée. Aucun raccordement véhicule du prototype.
- Aucun MPN de connecteur ou module n'est approuvé à l'achat. Aucun schéma KiCad, PCB, commande, fabrication, assemblage, mesure, test, build, CI ou essai véhicule exécuté.
- Sources fabricant consignées dans le document : ST NUCLEO-G474RE, guide Espressif DevKitC-1 v1.1, Microchip MCP2518FD/ADM00576, MikroElektronika MCP2518FD Click/MCP251863 Click.
- Commits : `d6b19592a9f9c8efd48501c8443303028d4314b5` (évaluation modules), `12e5c5f87b76dfffed81ec20928eb3fc7ba66287` (README).


## 2026-12-29 — étude d'intégration ELM327

- Reprise de la branche `chore/unified-ci` après relecture du worklog, de l'architecture VXDIAG VCX FD, du README matériel, de l'étude des modules préassemblés et de la PR #139. HEAD initial confirmé : `829994af5364e1b59a1f3e8aa54d25366eb48293`. PR #139 ouverte, draft, non fusionnée.
- Recherche des documents officiels Elm Electronics. La page fabricant confirme les protocoles ELM327 : J1850 PWM/VPW, ISO 9141-2, ISO 14230-4 et ISO 15765-4. Elle distingue l'ELM329, orienté CAN et doté de commandes de contrôle single-wire, de l'ELM327. La page officielle porte une note de fermeture de l'entreprise en juin 2022 : approvisionnement/authenticité deviennent des risques à lever avant achat.
- La datasheet ELM327 confirme que CAN Tx/Rx nécessitent un transceiver externe ; K/L et J1850 ont également besoin d'étages électriques externes. UART CMOS avec niveaux 5 V pour ELM327 standard : aucun raccordement direct aux GPIO 3,3 V de l'ESP32-S3 ; adaptation de niveau et liaison courte requises.
- Création de `connectors/hardware/rev-a2-elm327-integration-study.md` : architecture de coprocesseur OBD interne, limites protocole, risques d'approvisionnement, options de partage contrôlé des PHY, arbitrage TX et exigences zéro soudure utilisateur.
- Mise à jour de `rev-a2-vcx-fd-reference-architecture.md` et `connectors/hardware/README.md`. L'ELM327 est positionné comme coprocesseur optionnel OBD standard, pas comme remplaçant du VCX FD, des trois CAN FD, du SWCAN GM, du Mid-Speed, de DoIP ou de J2534. L'ELM329 est une alternative à étudier, sans mélanger ses capacités avec l'ELM327.
- Sources fabricant : https://www.elmelectronics.com/products/ics/obd/ ; https://www.elmelectronics.com/wp-content/uploads/2016/07/ELM327DSH.pdf.
- Aucun composant ELM acheté, aucun module générique retenu, aucun MPN externe sélectionné. Pas de schéma KiCad, PCB, firmware, achat, fabrication, mesure électrique, test, build, CI ou essai véhicule. Aucune modification Firebase, licence ou donnée ECU.


- Correction de précision après relecture de la matrice officielle complète : contrairement à la première synthèse, la matrice Elm Electronics coche SAE J2411 SWCAN pour ELM327/ELM327L. La datasheet ELM327DSH consultée ne documente pas le circuit J2411 ni le transceiver externe correspondant. L'étude et l'architecture de référence ont été corrigées : SWCAN devient une capacité potentielle de l'ELM327, mais ne sera pas routé vers le véhicule avant confirmation du PHY, du mode et du brochage exacts. L'ELM329 ajoute des contrôles single-wire mais supprime les protocoles J1850/ISO legacy ; il ne constitue donc pas un remplacement direct de l'ELM327.


## 2026-12-29 — décision d'architecture native, sans ELM327

- L'utilisateur confirme savoir souder les composants traversants (THT), mais pas les composants CMS, et exprime une préférence pour ne pas utiliser d'ELM327.
- Décision mise à jour : CamaroDiagConnector reste une interface autonome à architecture native. Aucun ELM327/ELM329 ne sera intégré par défaut ; l'étude ELM est conservée comme comparaison historique seulement. Les fonctions OBD legacy seront réalisées avec contrôleurs/PHY natifs dédiés (CAN, K-Line, J1850, SWCAN selon besoins prouvés), sans dépendance à un adaptateur externe.
- Contrat d'assemblage corrigé : aucun CMS à souder par l'utilisateur ; CMS et fonctions critiques assemblés en usine. Les composants THT simples, accessibles et non critiques peuvent être soudés par l'utilisateur lorsque cela simplifie le prototype. Faisceaux toujours présertis et connecteurs détrompés.
- Mise à jour des documents : `rev-a2-assembly-interconnect-plan.md`, `rev-a2-assembly-and-sourcing-strategy.md`, `rev-a2-elm327-integration-study.md`, `rev-a2-vcx-fd-reference-architecture.md`, `connectors/hardware/README.md`.
- Aucun achat, schéma KiCad, PCB, build, test, CI, mesure électrique ou essai véhicule effectué. Aucune modification Firebase, licences ou données ECU.


- Revue de cohérence native : l'allocation STM32G474 existante réservait FDCAN3 à SWCAN, ce qui contredisait l'objectif de trois CAN FD indépendants + SWCAN + Mid-Speed simultanés. Ajout d'une correction explicite dans `rev-a2-stm32g474-pin-allocation.md` : les trois FDCAN internes doivent être réservés aux trois CAN FD ; SWCAN et Mid-Speed requièrent deux contrôleurs externes indépendants avec leurs PHY distincts. Le MCP2518FD unique documenté ne suffit donc pas à lui seul. L'ancienne allocation reste marquée historique/non fabricable jusqu'à révision du pinout, SPI/IRQ, horloges et budget temps réel.


## 2026-12-29 — réorientation CamaroDiagConnector vers un MVP DIY inférieur à 70 €

- L'utilisateur a clarifié que l'objectif n'est pas de répliquer un VCX FD à 400–500 € : le VCX FD étant disponible autour de 150 €, CamaroDiagConnector doit coûter nettement moins cher, avec un plafond de 70 €.
- Décision : aucun fabricant de PCB/PCBA, aucun assembleur, aucune soudure CMS utilisateur. Cartes de développement et modules déjà assemblés uniquement ; câblage enfichable et THT simple possibles.
- Revue de l'architecture Rev A2 : l'ESP32 + STM32G474 multi-FDCAN, trois voies CAN FD, SWCAN, Mid-Speed, DoIP, matrice DLC et PCBA n'est pas adaptée au budget. Ces éléments sont rétrogradés au rang de benchmark/évolutions éventuelles, pas de cible MVP.
- Présélection économique documentée : ESP32-WROOM DevKit (7–15 € indicatifs) + module CAN FD DomoticX ECF01 MCP2518/ISO1042 isolé avec TVS/ESD (13,67 € affichés) + connecteur J1962 (5 € HT) + câbles/boîtier/fournitures. Enveloppe matérielle calculée 37,67–53,67 €, avec réserve de livraison pour viser 46–66 €.
- Le module ECF01 annonce MCP2518, transceiver ISO1042 isolé, convertisseur DC/DC isolé, TVS/ESD et headers fournis. La disponibilité affichée par le vendeur est incohérente et doit être reconfirmée ; aucune commande n'a été passée.
- Périmètre MVP : un seul canal CAN classique/CAN FD par SPI, via J1962 pins 6/14 et masses 4/5. Pin 16 VBAT non connectée. SWCAN, K-Line, J1850, Mid-Speed, LIN, ALDL, CCD, DoIP, multi-canaux et API J2534 hors périmètre initial.
- Le firmware ESP32/MCP2518FD, le protocole USB série vers CamaroDiag et l'intégration hôte restent à développer. Le matériel sélectionné n'est pas encore une interface fonctionnelle.
- Fichiers modifiés : `connectors/hardware/README.md`, `rev-a2-diy-under-70-eur-mvp.md` (créé), `rev-a2-prototype-module-assessment.md`, `rev-a2-vcx-fd-reference-architecture.md`, `rev-a2-assembly-and-sourcing-strategy.md`, `rev-a2-assembly-interconnect-plan.md`.
- Aucun achat, test, build, CI, raccordement véhicule, essai ECU, merge ou release. PR #139 reste ouverte en brouillon.
- Prochaine action : vérifier la disponibilité et la documentation exacte du module ECF01, puis implémenter le firmware MCP2518FD/ESP32 et son protocole USB série dans un lot cohérent. Ne pas démarrer une architecture multi-protocoles avant que cette première liaison soit opérationnelle.


## 2026-12-29 — correction après revue du firmware Connector existant

- La première présélection MCP2518FD/ISO1042 aurait ajouté un contrôleur externe CAN FD et un nouveau chemin SPI alors que le dépôt possède déjà une base ESP32-S3/TWAI pour CAN classique. Elle n'était donc pas le chemin le plus court vers une interface CamaroDiag opérationnelle.
- Revue de `connectors/firmware/esp32s3/platformio.ini`, `main.cpp`, `j1979_twai_read_link.cpp/.h`, `j1979_usb_runtime.h`, `j1979_usb_service.h`, `j1979_usb_campaign.h` et `j1979_local_usb_owner.h`.
- Faits constatés : PlatformIO cible ESP32-S3 ; `TwaiJ1979ReadLink` gère déjà CAN classique 11/29 bits, DLC 1–8, single-shot et surveillance des erreurs/pertes ; le chemin USB diagnostic actuel compose cependant un transport SPI vers STM32 ; le firmware de démarrage ne fait que la découverte. Le chemin direct TWAI n'est donc pas encore intégré.
- Architecture MVP corrigée : ESP32-S3-DevKitC-1 avec headers soudés (10,50 € TTC affichés chez Neven) + module Waveshare SN65HVD230 préassemblé (4,75 € TTC chez Go Tronic) + connecteur J1962 (5 € HT) + boîtier/câblage. Sous-total estimé 32,25–39,25 €, livraison multi-fournisseurs estimée 8–15 €, total cible 40,25–54,25 €.
- Le transceiver SN65HVD230 est uniquement la couche physique CAN ; il utilise le contrôleur TWAI de l'ESP32-S3 et ne supporte pas CAN FD. Sa protection antistatique ne prouve pas une qualification complète aux transitoires automobiles.
- Fichiers révisés : README matériel, MVP <70 €, évaluation modules, référence VCX FD, stratégie d'assemblage et plan d'interconnexion.
- Prochaine action logicielle : analyser et intégrer le chemin direct TWAI dans le service USB authentifié, avec propriétaire matériel, configuration TWAI, état sûr TX/RS, démarrage/arrêt et quiescence. Conserver les contrôles d'authentification, consentement local, bail exclusif et journal durable ; ne pas réutiliser à tort le transport SPI STM32.
- Aucun test, build, CI, raccordement véhicule, achat, écriture ECU, merge ou release.


---

## 29 décembre 2026 — CamaroDiagConnector : sécurisation du MVP DIY sous 70 €

### Décision de conception
- Confirmation du véritable objectif : interface DIY fonctionnelle nettement moins chère que le VXDIAG VCX FD (~150 €), budget matériel livré estimé 40–56 €, plafond absolu 70 €.
- Pas de fabricant, pas de sous-traitance PCBA, pas de CMS à souder par l'utilisateur, pas d'ELM327 obligatoire.
- Le MVP reste un seul canal CAN classique pour la Camaro Gen 5 LFX ; CAN FD, SWCAN, K-Line, J1850, Mid-Speed, DoIP et J2534 restent hors périmètre initial.

### Revue technique et correction matérielle
- Reconsultation de la fiche vendeur Go Tronic du module Waveshare SN65HVD230 : alimentation 3,3 V, bornier CAN, broches mâles, protection antistatique ; le brochage publié n'expose pas de broche RS/standby.
- Correction du plan : ajout d'un 74HC125N DIP-14 THT en série entre TWAI_TX et TXD, avec /OE rappelé haut et TXD rappelé à l'état recessif. Le TX reste bloqué matériellement au reset ; le firmware doit explicitement autoriser le buffer pendant une session admise.
- Ajout des limites : le module n'est pas isolé galvaniquement et sa protection ESD n'est pas une qualification complète aux transitoires automobiles. Le 74HC125 est un inhibiteur TX, pas une protection de ligne. J1962 pin 16 reste non connecté ; pins 4/5 restent séparées ; aucune résistance 120 Ω ajoutée.
- Brochage GPIO 4/5/6 documenté comme candidat seulement, à confirmer sur la révision exacte de la DevKitC-1.

### Chiffrage et sources consultées
- ESP32-S3-DevKitC-1 avec headers soudés : 10,50 € TTC affichés.
- Waveshare SN65HVD230 : 4,75 € TTC affichés, stock affiché par Go Tronic.
- 74HC125N DIP-14 THT : 0,73 € TTC affichés.
- J1962, boîtier, câbles et petites fournitures : estimations à reconfirmer.
- Total estimé livré : 40,03–55,63 €, sous le plafond de 70 €. Aucun achat effectué.

### Fichiers modifiés / créés
- Modifié : `connectors/hardware/rev-a2-diy-under-70-eur-mvp.md` — architecture, TX gate, budget, périmètre et limites électriques.
- Modifié : `connectors/hardware/rev-a2-assembly-interconnect-plan.md` — brochage 74HC125, rappels, GPIO candidats, masses et état sûr.
- Modifié : `connectors/hardware/rev-a2-assembly-and-sourcing-strategy.md` — montage THT sans fabricant ni CMS.
- Modifié : `connectors/hardware/rev-a2-prototype-module-assessment.md` — sources et vérification de l'absence de RS/standby sur le module.
- Modifié : `connectors/hardware/rev-a2-vcx-fd-reference-architecture.md` — benchmark VCX FD explicitement séparé du MVP.
- Modifié : `connectors/hardware/README.md` — cible active simplifiée et lien vers BOM.
- Créé : `connectors/hardware/rev-a2-purchase-bom.md` — nomenclature estimative sous 70 €.

### État GitHub
- Branche : `chore/unified-ci`.
- PR #139 : ouverte, draft, non fusionnée.
- HEAD après les corrections documentaires et budgétaires : `262b71865638777a3e6fc4f8c72176bc22567271`.
- Aucun merge, aucun achat, aucun test/build/CI, aucun raccordement véhicule.
- Commits documentaires successifs : `be69b58`, `b360ee0`, `8c13fa5`, `7618fa8`, `9fdfa6a`, `be29d3e`, `d8a6ee0`, `2a7b05c`, `47726f0`, `4aa32ef`, `ccd046a`, puis mise à jour du journal `262b718`.

### Prochaine action de développement
- Implémenter le propriétaire matériel direct ESP32-S3/TWAI, l'initialisation et l'arrêt du contrôleur, le pilotage fail-closed du TX gate et la composition USB authentifiée avec `TwaiJ1979ReadLink`.
- Préserver l'admission de session, le bail exclusif, le journal durable et la vérification de quiescence. Ne pas réutiliser par erreur le chemin SPI interprocesseur STM32.
- La revue des protections CAN et des masses reste obligatoire avant tout raccordement au véhicule.


## 29 décembre 2026 — intégration du chemin USB natif ESP32-S3/TWAI

### Décision d'architecture clarifiée
- Le seul matériel actif du MVP DIY sous 70 € est ESP32-S3-DevKitC-1 + TWAI natif + module Waveshare SN65HVD230 + inhibition TX 74HC125N DIP-14 THT, un canal CAN classique.
- STM32G474 / NUCLEO / FDCAN / architecture multi-protocoles restent des études historiques ou d'évolution ; ils ne font pas partie du MVP à assembler. ELM327 n'est pas retenu.
- Correction de la documentation matérielle pour empêcher qu'une section d'architecture STM32 archivée soit prise pour la nomenclature active.

### Développement logiciel effectué
- Ajout de `J1979UsbAuthSessionT::executeNative` : vérification du challenge CU/1, revalidation de la présence USB et de l'approbation locale, consommation unique du challenge, puis lancement du chemin natif `J1979UsbCampaign::run` sur `J1979CanReadLink`. Les variantes Freeze/Live sont explicitement refusées sur ce chemin brut.
- Ajout de `J1979UsbService::serveNative` et de son traitement USB dédié : même authentification, preuve unique, contrôle d'absence de données USB surnuméraires, puis campagne native sans SPI.
- Ajout de `serveJ1979NativeUsb` dans le runtime ESP32-S3 pour composer le canal USB avec le lien TWAI natif.
- Correction du contrat documentaire de `J1979LocalUsbOwner` : le propriétaire de carte doit désormais gérer le pilote TWAI ESP32-S3 et le TX gate physique, et non un propriétaire STM32.
- README matériel : séparation explicite des archives STM32/multi-protocoles et du MVP actif.

### Fichiers modifiés
- `connectors/firmware/esp32s3/src/j1979_usb_auth.h`
- `connectors/firmware/esp32s3/src/j1979_usb_service.h`
- `connectors/firmware/esp32s3/src/j1979_usb_runtime.h`
- `connectors/firmware/esp32s3/src/j1979_local_usb_owner.h`
- `connectors/hardware/README.md`
- `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`

### Limites restantes — travail non terminé
- Le pilote/propriétaire concret de carte ESP32-S3 n'est pas encore implémenté : installation/configuration TWAI, choix final et vérification des GPIO, commande fail-closed du 74HC125, admission locale, détection USB fiable, persistance du journal de lecture et implémentation de `J1979LocalUsbOwner::Board`.
- Le chemin natif est maintenant composable au niveau des interfaces, mais il n'est pas encore instancié dans `main.cpp` et ne constitue pas un firmware fonctionnel prêt à brancher.
- Le choix GPIO4/5/6 reste candidat, non qualifié pour la révision exacte de la DevKitC-1. Aucun raccordement véhicule.
- Le plan d'interconnexion n'est pas encore un schéma électrique complet : protections automobiles, masses, alimentation, connectique et sécurité doivent être finalisées.
- Aucun test, build, CI, essai matériel, achat, écriture ECU, merge ou release n'a été effectué.

### Prochaine action
- Implémenter le propriétaire concret ESP32-S3/TWAI et le gate TX en profil matériel explicite, sans broches supposées : initialisation/arrêt déterministes, état sûr au reset, perte USB/session, arrêt vérifié, récupération latched et intégration à l'owner local. Puis traiter stockage durable et identité réelle de connexion USB. Ne pas lancer de tests/build/CI avant autorisation.


## 29 décembre 2026 — couche matérielle TWAI ESP32-S3

### Développement effectué
- Ajout de `connectors/firmware/esp32s3/src/esp32s3_twai_hardware.h` avec une couche de cycle de vie TWAI dédiée au MVP mono-canal :
  - broches TX/RX/TX_GATE_N injectées par un profil explicite, sans brochage DevKitC supposé ;
  - initialisation du TX gate en état inhibé ;
  - configuration TWAI classique 500 kbit/s, file TX limitée à un message, file RX bornée et alertes de défaut activées ;
  - démarrage du contrôleur avant l'ouverture du gate matériel ;
  - fermeture physique du gate avant l'arrêt du contrôleur ;
  - vérification du statut arrêté et de la file TX vide avant désinstallation ;
  - verrouillage de récupération si l'arrêt ou la vérification est incertain.
- Correction du commentaire de contrat de `J1979LocalUsbOwner` : le matériel actif est ESP32-S3/TWAI, pas STM32.
- Suppression du statut ambigu des GPIO4/5/6 dans le plan de câblage : aucun GPIO n'est retenu avant qualification de la révision réelle de la carte et de ses fonctions réservées.

### État exact — non terminé
- Cette couche TWAI est un composant matériel concret, mais elle n'est pas encore instanciée dans `main.cpp`.
- Le `J1979LocalUsbOwner::Board` concret manque toujours : il doit assembler le snapshot de qualification/consentement, l'identité de connexion USB, le fournisseur de clé HMAC, l'entropie, le stockage durable du `J1979ReadGuard`, et le démarrage/arrêt de `Esp32S3TwaiHardware`.
- `TwaiJ1979ReadLink` existe déjà mais attend un contrôleur initialisé et une admission propriétaire stable ; la jonction des callbacks de l'owner avec `running()` doit être faite dans le Board concret.
- Le TX gate logiciel dépend d'un rappel matériel externe au niveau haut au reset. La couche logicielle ne remplace ni cette résistance ni les protections automobiles.
- Pas de schéma KiCad final, pas de PCB, pas de brochage GPIO qualifié, pas de qualification électrique du module SN65HVD230.

### Fichiers modifiés dans cette étape
- `connectors/firmware/esp32s3/src/esp32s3_twai_hardware.h` (créé)
- `connectors/firmware/esp32s3/src/j1979_local_usb_owner.h`
- `connectors/hardware/rev-a2-assembly-interconnect-plan.md`
- `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`

### Vérifications et restrictions
- Aucun build, test, CI, essai matériel, achat, raccordement véhicule, écriture ECU, merge ou release.
- Le composant reste non qualifié tant que son profil de carte et son Board concret ne sont pas raccordés et revus.
- Prochaine action : implémenter le stockage durable NVS du read-guard avec lecture de retour, puis construire le Board ESP32-S3 concret autour de cette couche TWAI, sans inventer d'identité USB ou de secret de production.


## 29 décembre 2026 — persistance NVS du verrou de session lecture

### Développement effectué
- Création de `connectors/firmware/esp32s3/src/esp32s3_nvs_read_guard_store.h` :
  - implémentation concrète de `J1979ReadGuard::Store` avec Preferences/NVS ;
  - lecture refusée si l'enregistrement est absent ou de taille incorrecte ;
  - écriture suivie d'une relecture et comparaison octet par octet ;
  - aucune création implicite d'un état CLEAN au premier démarrage ;
  - provisionnement initial explicite possible uniquement si le TX gate a été initialisé et vérifié inhibé, si TWAI est arrêté et si aucun enregistrement n'existe déjà ;
  - un enregistrement existant, même corrompu, n'est jamais écrasé par le provisionnement.
- Renforcement de `Esp32S3TwaiHardware` : le démarrage TWAI et le provisionnement NVS exigent désormais que l'initialisation du TX gate ait réellement été effectuée et que son niveau haut ait été relu.

### Limites restantes
- Le Board concret n'est pas encore assemblé : il doit implémenter l'identité USB non falsifiable, le snapshot d'approbation/qualification, la gestion du secret HMAC par génération, l'entropie et l'assemblage du TWAI + read guard + owner.
- Le provisionnement NVS est une primitive ; aucune procédure de fabrication ou d'initialisation de carte n'est encore intégrée à `main.cpp`.
- Aucun profil GPIO réel n'est défini ; la révision de carte et les broches USB/JTAG doivent être vérifiées.
- Le canal USB diagnostique natif n'est toujours pas activé dans le firmware de démarrage.

### Fichiers modifiés
- `connectors/firmware/esp32s3/src/esp32s3_nvs_read_guard_store.h` (créé)
- `connectors/firmware/esp32s3/src/esp32s3_twai_hardware.h`

### Vérifications
- Aucun build, test, CI, essai matériel, achat ou raccordement véhicule. Aucun changement de version, aucune fusion ni release.
- Prochaine action : réaliser l'adaptateur de stockage/identité et le Board concret sans stocker de clé par défaut ni prétendre qu'une connexion USB CDC équivaut à une identité de câble/hôte fiable.


## 29 décembre 2026 — admission CAN indépendante du transport

- Ajout de `J1979LocalUsbOwner::canAdmitted()` comme nom de contrat transport-neutre pour l'admission du canal CAN natif.
- Conservation de `spiAdmitted()` comme alias de compatibilité pour l'ancien runtime interprocesseur archivé.
- Cette étape prépare le branchement de `TwaiJ1979ReadLink` sur l'owner local sans faire dépendre le MVP du SPI.
- Aucun test/build/CI exécuté. Le callback concret reste à fournir par le Board ESP32-S3 et n'est pas encore câblé dans `main.cpp`.


## 29 décembre 2026 — composition du Board natif ESP32-S3

### Développement effectué
- Ajout de `esp32s3_native_can_board.h` :
  - composition concrète de `J1979LocalUsbOwner::Board` avec le contrôleur TWAI et `TwaiJ1979ReadLink` ;
  - liaison de l'admission du TX gate et du lien CAN à l'instance du propriétaire local, sans singleton global ;
  - le gate et le lien CAN restent refusés tant que le propriétaire n'est pas explicitement lié ;
  - le Board refuse les profils différents de celui approuvé et ne démarre que le CAN classique standard ;
  - l'état de récupération matériel est propagé dans le snapshot local ;
  - HMAC et génération d'aléa sont délégués à une interface TrustServices explicite, sans secret par défaut.
- Conversion des callbacks de `Esp32S3TwaiHardware` et `TwaiJ1979ReadLink` en callbacks avec contexte d'instance. Cela permet de relier le vrai objet owner sans variable globale ou callback statique ambigu.
- Correction du plan de câblage : suppression des dernières références impératives GPIO4/5/6 dans les descriptions SN65HVD230 et 74HC125. Les signaux sont désormais désignés par leur rôle (TWAI_TX, TWAI_RX, TX_GATE_N) jusqu'à validation du profil de carte.

### Fichiers modifiés
- `connectors/firmware/esp32s3/src/esp32s3_twai_hardware.h`
- `connectors/firmware/esp32s3/src/j1979_twai_read_link.h`
- `connectors/firmware/esp32s3/src/j1979_twai_read_link.cpp`
- `connectors/firmware/esp32s3/src/esp32s3_native_can_board.h` (créé)
- `connectors/hardware/rev-a2-assembly-interconnect-plan.md`

### Limites restantes — intégration volontairement non activée
- `Esp32S3CanTrustServices` est une frontière d'intégration, pas un fournisseur de sécurité prêt à produire : l'identité USB hôte, les générations d'approbation/credentials, le secret HMAC matériellement protégé, l'entropie et les preuves électriques doivent encore être fournis par une implémentation qualifiée.
- `main.cpp` n'instancie pas ce Board et ne bascule pas encore de la découverte vers le service diagnostic CU/1. Aucun profil GPIO n'est fourni.
- Le stockage NVS du verrou de session existe, mais il n'y a pas encore de procédure de provisionnement de production ni de protection contre l'extraction physique du secret hôte.
- Le plan matériel reste une interconnexion de principe, pas un schéma final : protection transitoires/ESD automobile, alimentation, connectique, masses, valeurs et empreintes doivent encore être arbitrées.

### Restrictions
- Aucun build, test, CI, essai matériel, raccordement véhicule, écriture ECU, merge ou release.
- Prochaine action : implémenter une frontière de confiance de production fondée sur une identité hôte réellement vérifiable et un stockage de credentials approprié ; ne pas assimiler l'ouverture d'un port CDC ou un numéro de série USB à une identité cryptographique.


## 29 décembre 2026 — conservation explicite de la voie STM32

### Développement effectué
- Clarification du README matériel : ESP32-S3/TWAI est le prototype MVP économique prioritaire, mais le STM32G4 n'est ni supprimé ni abandonné.
- Ajout de `connectors/firmware/BACKEND_PORTABILITY.md` qui formalise :
  - le backend ESP32-S3 autonome pour le premier canal CAN ;
  - l'architecture hybride ESP32-S3 hôte + STM32G4 temps réel pour les évolutions multi-protocoles ;
  - les contrats communs à garder dans `firmware/shared/` ;
  - les exigences de sécurité communes aux deux backends ;
  - le protocole interprocesseur SPI avec READY/NSS, générations, longueurs exactes, watchdogs et interlocks locaux.
- Mise à jour du README STM32G4 pour marquer explicitement ce firmware comme backend alternatif conservé et non comme code abandonné.

### Décision d'architecture
- Ne pas mélanger les BOM et brochages ESP32-S3 et STM32G4.
- Continuer le prototype économique ESP32-S3 sans fermer la possibilité de basculer vers l'architecture hybride.
- Réutiliser les contrats et protocoles partagés ; garder les drivers TWAI et FDCAN propres à chaque backend.
- Un changement de cible principale nécessitera une décision explicite après comparaison des coûts, performances, complexité d'assemblage et couverture des protocoles.

### Fichiers modifiés/créés
- `connectors/hardware/README.md`
- `connectors/firmware/BACKEND_PORTABILITY.md` (créé)
- `connectors/firmware/stm32g4/README.md`
- `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`

### Limites
- Le backend STM32 n'est pas encore raccordé au contrat de Board natif ESP32 ni au même propriétaire de session.
- La couche SPI hybride et les interlocks bilatéraux restent à intégrer et qualifier.
- Aucun schéma final ni PCB fabricable n'est produit par cette étape.

### Restrictions
- Aucun build, test, CI, essai matériel, raccordement véhicule, écriture ECU, merge ou release.
- Prochaine action : extraire/figer les contrats de backend réellement communs et préparer l'adaptateur STM32 sans toucher au comportement validé des protocoles partagés.


## 2026-12-29 — correction du contrat de callbacks TWAI ESP32-S3

- Revue croisée de `Esp32S3TwaiHardware`, `Esp32S3NativeCanBoard`, `J1979LocalUsbOwner` et de l'adaptateur TWAI après conservation du backend STM32G4.
- Correction d'un défaut d'intégration concret dans `esp32s3_twai_hardware.h` : les callbacks `qualified_` et `admitted_` ont désormais leur contexte d'instance transmis à chaque appel, conformément au type `Check = bool(*)(void*)`. Les appels sans argument ne correspondaient plus à la signature et empêchaient l'intégration de cette classe.
- Le contrat reste fail-closed : aucune broche n'est inventée, aucune identité USB ni clé HMAC n'est simulée, et le backend STM32G4 reste une cible alternative séparée.
- **Limite restante avant un connecteur utilisable :** `Esp32S3NativeCanBoard` n'est pas encore instancié dans `main.cpp`; le service CU/1 natif n'est donc pas exposé par le firmware normal. Le fournisseur `Esp32S3CanTrustServices` n'a pas d'implémentation de production (identité/génération USB, credential protégé, consentement local, qualification électrique et RNG). Le profil de broches exact, la procédure de provisionnement NVS, le schéma électrique final et le PCB restent à fermer.
- Contrôle effectué : lecture statique des signatures et des appels après modification. **Aucun build, test, CI, essai matériel ou raccordement véhicule exécuté.**
- Commit : `f258ee3b7b96b523e7c7ba245c91ae354fbc7247`. PR #139 conservée ouverte en brouillon sur `chore/unified-ci`.


## 2026-12-29 — contrat de flux USB natif rendu compatible avec les transports CDC concrets

- Le canal CU/1 natif n'utilise plus `Stream&` comme type statique pour l'écriture : l'API Arduino abstraite `Stream` ne garantit pas `availableForWrite()`, nécessaire ici pour borner les écritures et éviter de supposer une disponibilité infinie.
- `EspJ1979UsbChannel` devient un adaptateur template sur le type USB concret, et ses callbacks de présence/fermeture reçoivent un contexte d'instance. Cela permet d'injecter un moniteur USB CDC propre à la carte sans callbacks globaux ni dépendance à un singleton.
- Le comportement fail-closed est conservé : écriture courte/incertaine refusée sans retry, taille et délai bornés, contrôle de présence pendant les transferts, et fermeture logique unique.
- Cette évolution ne résout pas à elle seule l'identité de l'hôte : le callback `present` devra provenir d'un mécanisme USB réellement fiable et lié à une génération de connexion ; `available()` seul reste explicitement insuffisant.
- Aucun branchement dans `main.cpp`, aucun credential ni consentement simulé. Aucun build/test/CI ou essai matériel exécuté.
- Commit : `2aa02dd706dd58377db9cff16760ddec3f15a8b9`.


## 2026-12-29 — première brique de confiance cryptographique matérielle ESP32-S3

- Ajout de `esp32s3_efuse_hmac.h` : adaptateur vers le périphérique HMAC SHA-256 matériel de l'ESP32-S3. La clé doit être provisionnée hors bande dans un bloc eFuse HMAC_UP ; aucun secret ni bloc par défaut n'est inclus dans le code. Le message est séparé par domaine et lié à la génération de credential locale.
- Ajout de `EFUSE_HMAC_PROVISIONING.md` : procédure de fabrication à formaliser pour clé aléatoire par appareil, stockage correspondant côté hôte, vérification, puis verrouillage irréversible des permissions eFuse. Aucun provisionnement n'a été exécuté.
- Ajout de `esp32s3_efuse_can_trust_services.h` : composition qui fournit HMAC eFuse et RNG ESP-IDF, tout en déléguant explicitement les preuves USB, consentement local, stabilité électrique, allowlist et qualification à un fournisseur de preuves de carte. Il n'y a pas de fournisseur factice.
- Référence technique utilisée : documentation officielle ESP-IDF 4.4.7 pour ESP32-S3, API `esp_hmac_calculate` et purpose HMAC_UP. La version correspond à la famille d'outils épinglée dans PlatformIO.
- Limite : la couche `Esp32S3LocalCanEvidence` reste à implémenter ; la présence réelle du host USB, les générations et l'approbation locale ne sont pas encore raccordées. Le firmware normal ne lance toujours pas CU/1 depuis `main.cpp`.
- Aucun build, test, CI, provisionnement eFuse, essai matériel ou connexion véhicule exécuté.
- Commits : `addb691afac00dba2d3c1406c55a169f4d20daf4`, `5aad0113bd6e06a74926835f082b3008f88188da`, `0672a21f66756cc988a860739f348a146cd86311` et `7751ddf8369dbd4585abac91bfc76bc98af3411a`.


## 2026-12-29 — suivi événementiel de la session USB CDC native

- Ajout de `esp32s3_usb_cdc_connection.h` : suivi des événements CDC CONNECTED/DISCONNECTED, génération de connexion monotone en RAM et état présent/non présent. Une reconnexion invalide ainsi la génération précédente ; le helper est volontairement mono-instance pour l'interface CDC native unique.
- Correction intégrée après lecture de l'API Arduino-ESP32 : le callback enregistré par `USBCDC::onEvent` reçoit l'objet `USBCDC` comme contexte, pas un contexte fourni par l'appelant. Le dispatch vérifie désormais l'objet attendu avant de toucher l'état de session.
- Le suivi CDC indique seulement qu'une session série hôte est ouverte/fermée. Il ne prouve pas l'identité de l'hôte ; l'authentification CU/1 reste liée au credential HMAC eFuse par appareil.
- `platformio.ini` fixe explicitement `ARDUINO_USB_MODE=0` pour la voie USB OTG/TinyUSB CDC native, au lieu de laisser ce choix implicite. Les profils de mise à jour gardent CDC au démarrage désactivé selon leur contrat séparé.
- Référence : API USB CDC Arduino-ESP32 (événements CONNECTED/DISCONNECTED et contrat de callback). Aucun branchement de ce suivi dans `main.cpp` à ce stade.
- Aucun build, test, CI ou essai physique exécuté.
- Commits : `f0bfa63d369ad16999b0b21b3c643fedb505b0cf`, `9b3647a6ee8a441f8c3c922dd9d46b2ec729f4aa` et `6ff2ff30691224a6bf1b0689f43dc666828a4aec`.


## 2026-12-29 — brochage ESP32-S3-DevKitC-1 N16R8 figé pour le MVP

- La BOM existante désigne maintenant explicitement l'ESP32-S3-DevKitC-1 N16R8 avec headers soudés. Le pinout officiel Espressif expose GPIO4, GPIO5 et GPIO6 sur l'en-tête J1 ; le USB natif reste sur GPIO19/20. Les révisions DevKitC-1 peuvent changer l'affectation de la LED RGB, mais pas les trois broches retenues dans le tableau de brochage consulté.
- Ajout de `esp32s3_devkitc1_n16r8_profile.h` : GPIO4 = TWAI_TX, GPIO5 = TWAI_RX, GPIO6 = TX_GATE_N. Le profil retourne les `Pins` injectés dans le cycle TWAI, sans numéro caché dans le pilote générique.
- Mise à jour du plan d'interconnexion et du dossier MVP : le mapping est désormais retenu pour la variante de BOM, avec contrôle visuel et de continuité à réception avant montage. Il ne s'agit pas d'une qualification électrique ni d'une autorisation de raccordement véhicule.
- Référence fabricant : guide ESP32-S3-DevKitC-1, pin layout / header J1, documentation Espressif. URL : https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html
- Aucun achat, build, test, CI, essai matériel ou raccordement véhicule exécuté.
- Commits : `98d81cf1045317757523558eae956a94e19b4f43`, `aed0de8849f0ea5c1dbd7d11b5e6bffc09edad14` et `44ac5a1a6dc0c66471e51bc791d0e0ad7663a51c`.


## 2026-12-29 — netlist THT complète du canal CAN MVP

- Création de `connectors/hardware/rev-a2-diy-netlist.csv` avec les connexions point-à-point de l'ESP32-S3 DevKitC-1 N16R8, du SN65HVD230, du 74HC125N et du connecteur J1962.
- Détail complet des 14 broches du 74HC125 PDIP : canal 1 affecté au TX, trois entrées inutilisées forcées à GND, trois /OE inutilisés forcés à 3V3, sorties inutilisées laissées NC, et découplage local C1 100 nF entre VCC/GND. Les deux résistances 10 kΩ conservent le TX inhibé au reset et TXD récessif lorsque la sortie du buffer est en haute impédance.
- Mise à jour du plan d'interconnexion, du README matériel et de la BOM pour inclure la netlist et le condensateur THT. Le coût livré estimé reste inférieur au plafond de 70 € ; aucun achat n'est réalisé.
- Brochage 74HC125 contrôlé dans la fiche TI SN74HC125 (PDIP-14, sortie tri-state, /OE actif bas). URL : https://www.ti.com/lit/ds/symlink/sn74hc125.pdf
- Le document est une netlist de câblage prototype, pas un schéma CAO électrique complet : les protections de ligne CAN, le contrôle des masses et le comportement aux défauts restent à concevoir/revoir avant tout branchement véhicule.
- Aucun build, test, CI, mesure électrique ou essai véhicule exécuté.
- Commits : `2dc50df7179d239ce0f733f40711feb9ccdb40a7`, `941cfb08a8c0bb03030c47af88df4f6ce68149db`, `a3d7e7812a7b310c0be5cd3917754e3f6a014f0c`, `79237ceae4723201ff21743bd03488cecf2a294f`, `1f63d805aafab6777f893bcf922d8cbc1ff8eaa3`, `e148224cd8374a9d778d3f6c54ecc066f2175540` et `878ad63924dc5f4e1e083224dfa8159464a98c08`.


## 2026-12-29 — alignement du consentement CU/1 avec la règle des lectures sans confirmation supplémentaire

- Revue du parcours complet `hello → challenge HMAC → preuve hôte → grantRead → HostSessionArbiter → démarrage TWAI → capture → arrêt vérifié → rapport`.
- Correction de `J1979LocalUsbOwner` : une lecture diagnostique authentifiée ne dépend plus d'un second indicateur `Snapshot.consented` (bouton physique ou confirmation redondante). Le consentement de lecture dans `InterfaceEvidence` est matérialisé par `granted_`, qui n'est accordé qu'après validation du challenge CU/1 et du credential hôte. Les exigences de qualification, stabilité électrique, profil exact, allowlist, générations et recovery restent obligatoires.
- Le champ `Snapshot.consented` est conservé pour compatibilité et réservé à d'éventuels workflows mutateurs distincts ; il n'est pas consommé par la voie lecture.
- Clarification des contrats de campagne et de politique : pour DiagnosticRead, le consentement est la requête authentifiée initiée par l'utilisateur dans CamaroDiag, pas une seconde demande sur le boîtier. Les écritures restent séparées et nécessitent leur consentement explicite.
- Aucun test existant n'a été exécuté ; aucun build, CI, commande CAN ou essai physique n'a été lancé. Les tests natifs conservent le champ Snapshot pour rester source-compatibles.
- Commits : `01612dbc472d467ae492fd917f9ca69abecc0da8`, `b46ab0567262ca1e37d78f0e41cc0fb9007a37dd`, `9a18560328b7ae5e6109b852753dc1a38a19d3da` et `a28afde5359f2f7871fd4c58a10ff49eea580795`.


## 2026-12-29 — limite de sûreté identifié sur le TX gate du MVP

- Revue de défaillance du câblage GPIO6 → /OE1 du 74HC125 : le rappel matériel haut protège le reset et la perte de commande haute impédance, mais un MCU bloqué avec GPIO6 maintenu bas peut laisser le buffer TX actif. Ce n'est donc pas un interlock indépendant complet.
- Correction documentaire dans le plan d'interconnexion, le dossier MVP et l'étude d'interlock : un watchdog matériel externe doit conditionner la permission TX par une combinaison logique de la demande MCU et d'un heartbeat valide avant tout usage véhicule. Aucun composant ni temporisation n'est figé sans revue de datasheet et de schéma.
- Cette limite interdit de qualifier le montage actuel de connecteur véhicule fonctionnel/sûr. Le prototype reste un montage de banc non raccordable au véhicule jusqu'à fermeture de ce point et des protections de ligne.
- Aucun essai de blocage MCU, aucun test de watchdog, aucun build ni essai véhicule exécuté.
- Commits : `24dabd783a08ed21b132154f860468672ee2b5ab`, `93bd9a2b07982af7c0aca8cf9a536a720c2eeefd` et `a1deb1cf8f0f685238e1e32a75f6747a0b620517`.


## 2026-12-30 — architecture modulaire des trois voies de restauration firmware ECU

### Décision intégrée
- La restauration complète n'est plus décrite comme un accès universel à chaque puce. Le connecteur principal reçoit trois modules matériels spécialisés et interchangeables :
  1. module OBD / faisceau de banc, pour le bootloader externe réellement exposé par le calculateur ;
  2. module contacts directs, avec clips, pogo-pins, supports ZIF ou fils/pinces adaptés aux pastilles et broches accessibles ;
  3. module interfaces MCU, avec adaptateurs JTAG, SWD, BSL, ISP et variantes spécifiques effectivement supportées.
- Les trois voies sont séparées des lectures OBD et de la modification ciblée de paramètres. Aucune compatibilité n'est déduite d'une famille ECU sans identification et preuve.
- Formalisation d'une interface de module commune : identification/révision, descripteur de capacités, données/commande, alimentation cible commutée, mesures tension/courant, détection de présence et interlock matériel.
- Formalisation du workflow commun : identification cible, capacités et plages électriques, sauvegarde lorsque possible, validation de l'image, consentement explicite avant opération destructive, programmation, vérification et rapport.
- Les pinces crocodile sont réservées aux points suffisamment robustes et espacés ; elles ne sont pas proposées comme raccordement direct universel aux pattes CMS fines. Les clips, adaptateurs et faisceaux sont spécifiques au composant ou à la carte.
- Les accès externes OBD et directs ne sont pas garantis : bootloader désactivé/verrouillé, ports absents, protections, composants in-circuit ou pinout non confirmé doivent conduire à un refus propre plutôt qu'à une séquence supposée.
- Le MVP ESP32-S3/TWAI reste le prototype diagnostic économique ; les fonctions de programmation nécessitent des circuits et contrôleurs spécialisés sur les modules. Le backend STM32G4 reste une voie d'évolution possible.

### Fichiers créés/modifiés
- `connectors/firmware/ECU_FIRMWARE_RECOVERY_MODULES.md` (créé) — architecture, limites, contrats logiciels, sécurité électrique et séquence de réalisation des trois modules.
- `connectors/hardware/README.md` — ajout du lien vers la spécification modulaire.

### Limites restantes
- L'interface électrique commune base/modules n'est pas encore dimensionnée ni schématisée.
- Aucun choix de connecteur modulaire, convertisseur de niveau, commutateur d'alimentation cible ou programmateur spécialisé n'est figé.
- Aucun profil de puce/ECU concret, brochage, tension de programmation, séquence de boot ou méthode de déverrouillage n'est supposé.
- Les trois modules restent à concevoir individuellement avec schémas, BOM, PCB et profils de cible documentés.

### Restrictions
- Aucun build, test, CI, essai matériel, raccordement véhicule, effacement ou écriture ECU exécuté.
- Aucun changement de version, aucune fusion ni release.


## 2026-12-30 — séparation OBD véhicule et faisceau ECU de banc fermé

- Correction de l'architecture modulaire : la prise OBD J1962 du véhicule et le raccordement au calculateur fermé sur banc sont deux modules distincts, et non deux variantes d'un seul module.
- Architecture désormais définie en quatre modules :
  1. OBD véhicule (J1962) ;
  2. faisceau de banc ECU sur les connecteurs externes d'origine, boîtier fermé ;
  3. contacts directs / clips / adaptateurs mémoire ;
  4. interfaces MCU JTAG/SWD/BSL/ISP et variantes documentées.
- Le module de banc fermé comprend son faisceau détrompé propre à chaque ECU, l'alimentation de banc contrôlée et mesurée, les protections, les lignes de réveil si nécessaires et les transceivers des réseaux réellement présents. Il permet le diagnostic et la reprogrammation externe lorsque les fonctions sont exposées par les connecteurs ECU, sans ouverture du boîtier.
- Distinction importante : l'accès via connecteurs externes ECU peut être différent du chemin OBD véhicule, mais il n'offre pas automatiquement un accès mémoire complet ni une restauration si le calculateur ne l'expose pas.
- Mise à jour de `connectors/firmware/ECU_FIRMWARE_RECOVERY_MODULES.md` et du README matériel. Aucun pinout, brochage d'alimentation ou protocole ECU universel n'est inventé.
- Aucun build, test, CI, essai matériel, raccordement véhicule ou écriture ECU exécuté.


## 2026-12-30 — rétablissement des trois voies et première conception du backplane Rev A3

### Développement effectué
- Réécriture de `connectors/firmware/ECU_FIRMWARE_RECOVERY_MODULES.md` pour rétablir les trois voies principales voulues : OBD véhicule, BENCH sur connecteurs externes ECU boîtier fermé, et BANC D'ESSAI pour accès mémoire/MCU.
- Regroupement des clips, pinces adaptées, pogo-pins, supports ZIF, EEPROM/Flash, BOOT/BAM, BDM, JTAG/Nexus, SWD, BSL et ISP comme adaptateurs/sous-interfaces de la troisième voie, et non comme voies principales séparées.
- Création de `connectors/hardware/rev-a3-recovery-module-backplane.md` : contrat logique base ↔ module, responsabilités de la base et des trois modules, signaux réservés, séquence fail-safe, exigences de mesure et interlock matériel.
- Mise à jour de `connectors/hardware/README.md` pour pointer vers les deux documents de référence.

### Décisions conservées
- Le BENCH ECU fermé reste distinct de l'OBD véhicule : il utilise les connecteurs externes d'origine du calculateur déposé, sans ouverture du boîtier.
- La voie banc d'essai regroupe programmation mémoire et interfaces MCU spécialisées ; les adaptateurs restent identifiés par composant/cible.
- Aucun brochage de faisceau, ordre de réveil, tension ou courant ECU n'est inventé. Le backplane Rev A3 définit les fonctions logiques, pas encore le pinout physique.
- Le MVP ESP32-S3/TWAI reste un prototype diagnostic économique et n'est pas présenté comme programmateur mémoire. Le backend STM32G4 reste conservé.

### Limites et prochaine étape
- Choisir le connecteur modulaire après bilan de courant par contact, contraintes mécaniques, nombre de cycles et besoin éventuel d'isolation.
- Produire le schéma électrique du backplane, notamment watchdog/interlock indépendant, détection de module, mesure tension/courant et coupure locale.
- Développer ensuite le module OBD, le module BENCH fermé et le module banc d'essai séparément, avec profils de cibles documentés.
- Les signaux logiques et le protocole de données restent des propositions d'architecture ; SPI est une piste, pas un choix figé.

### Restrictions
- Aucun build, test, CI, essai matériel, raccordement véhicule, effacement ou écriture ECU exécuté.
- Aucun changement de version, aucune fusion ni release.


## 2026-12-30 — proposition de brochage du fond de panier modulaire Rev A3

- Reprise de l'architecture des trois voies (OBD véhicule, BENCH ECU fermé, banc d'essai mémoire/MCU) et du contrat de signaux Rev A3.
- Création de `connectors/hardware/rev-a3-backplane-pinout-proposal.md` : étude d'un connecteur Molex Micro-Fit 3.0 double rangée 24 circuits, affectation logique A1…A12/B1…B12, séparation I²C d'identification / SPI de données, présence module, enable, SAFE_PERMIT, FAULT_N et retours de mesures analogiques.
- Décision de conception explicitée : aucun VBAT, VCC_ECU ou VPROG ne traverse le fond de panier. Les alimentations de cible sont générées et commutées localement par chaque module. SAFE_PERMIT reste une permission logique, avec gate locale par module et état inhibé par défaut.
- Le maximum catalogue Micro-Fit « jusqu'à 10,5 A » n'est pas utilisé comme courant de conception. Le déclassement par référence, terminal, fil, nombre de contacts chargés, température et cuivre PCB doit être établi avant capture CAO. Le TPS3850-Q1 est seulement un candidat de watchdog/supervision, pas une sélection définitive.
- Mise à jour de `rev-a3-recovery-module-backplane.md` et de l'index `connectors/hardware/README.md`.
- Références fabricant ajoutées dans le document : fiche Molex Micro-Fit et fiche TI TPS3850-Q1.
- Limites : repères A/B logiques uniquement ; vue d'accouplement, numéro de pièce exact, niveaux, limites de courant, seuils watchdog et schémas de gates restent à fermer. Aucun schéma KiCad final, BOM fabricable ou validation électrique revendiqués.
- Aucun build, test, CI, essai matériel, raccordement véhicule ou programmation ECU exécuté.


## 2026-12-30 — architecture de la chaîne d'interlock indépendante Rev A3

- Création de connectors/hardware/rev-a3-independent-interlock.md pour détailler les conditions cumulatives de permission, la supervision des heartbeats, la séparation base/module, les gates locales et la matrice minimale de défauts.
- Point technique établi à partir de la fiche TI : le TPS3850-Q1 dispose d'une entrée watchdog WDI unique. Il peut être étudié pour une branche de surveillance, mais ne suffit pas seul à surveiller indépendamment ESP32-S3 et STM32G4. Deux canaux indépendants ou une architecture différente dûment démontrée sont nécessaires.
- La note interdit de considérer un fil ouvert comme un état sain par simple pull-up d'une sortie fault open-drain ; la table vérité, les états power-off/reset et la polarité doivent être établis sur la datasheet du composant exact.
- Mise à jour du document parent rev-a3-recovery-module-backplane.md avec le lien vers cette architecture.
- Aucun MPN de gate, aucune valeur de temporisation/seuil/résistance, aucun pinout physique et aucune BOM finale ne sont revendiqués. Aucun build, test, CI ou essai matériel exécuté.


## 2026-12-30 — étude de sélection des watchdogs Rev A3

- Relecture du contrat interlock Rev A1, de l'étude Rev A2 (2 × TPS3435-Q1) et des documents Rev A3 avant de poursuivre le schéma de base.
- Création de connectors/hardware/rev-a3-watchdog-supervisor-selection.md : proposition de deux TPS3850-Q1 indépendants, un par heartbeat ESP32-S3/STM32G4, avec watchdog à fenêtre ; description du brochage fonctionnel VSON-10 DRC ; combinaison conjointe de RESET et WDO ; latch externe requis car WDO est temporisé.
- Comparaison documentée avec TPS3435-Q1 : watchdog de timeout et option WDO latched, mais pas de fenêtre ; il ne détecte donc pas un heartbeat trop rapide. La décision finale reste ouverte selon le heartbeat firmware et les états power-off.
- Précaution importante : TPS3850-Q1 met WDO en haute impédance lorsque RESET est bas ; le contrat exige donc de surveiller RESET et WDO ensemble. Les rappels et la logique finale doivent maintenir SAFE_PERMIT bas hors tension et en cas de fil ouvert.
- Mise à jour des documents parent Rev A3, de la note d'interlock et de l'index matériel.
- Aucun condensateur, résistance, seuil, fréquence, délai, latch MPN ou gate n'est figé ; aucun schéma KiCad ni validation électrique n'est revendiqué. Aucun build, test, CI ou essai matériel exécuté.


## 2026-12-30 — réorientation vers une plateforme modulaire commune ESP32-S3 + STM32G4

- Retour utilisateur : l'architecture doit être étudiée comme une base permanente ESP32 + STM32, reconfigurée par firmware/profil selon les besoins OBD, BENCH ou banc d'essai, avec des modules électroniques interchangeables selon le mode ; ne pas poursuivre comme si les trois voies étaient trois appareils ou comme si ESP32 seul et STM32 étaient deux produits concurrents.
- Création de `connectors/hardware/rev-a4-modular-dual-mcu-platform-architecture.md` : répartition proposée ESP32-S3 (hôte/orchestration) et STM32G4 (temps réel/PHY), trois modes sur une base commune, modules M-OBD / M-BENCH / M-PROG, extensions possibles, comparaison slot universel/multi-slots, firmware commun avec profils, interlocks base + gates locales et stratégie de réalisation.
- Clarification importante : le changement de mode doit normalement charger une configuration à l'exécution ; le reflash des MCU n'est réservé qu'aux mises à jour de pilotes/capacités, avec bootloader et récupération communs. Les modules déclarent leurs capacités, qui sont croisées avec les pilotes et le profil de cible.
- Révision de `connectors/hardware/README.md` : Rev A4 devient l'orientation à étudier ; l'ESP32-S3 seul est reclassé comme prototype de bring-up CAN, et le budget sous 70 € n'est plus présenté comme budget acquis pour la base complète.
- Les documents Rev A2/A3 restent conservés comme études sources ; ils ne sont pas déclarés compatibles automatiquement avec la nouvelle architecture. Le brochage, le nombre de slots, les bus de fond de panier, les MPN et le coût complet restent ouverts.
- Aucun schéma fabricable, BOM finale, build, test, CI, essai matériel, raccordement véhicule ou programmation ECU réalisé.
- Aucun changement de version, aucune fusion ni release.


## 2026-12-30 — reprise CamaroDiagConnector Rev A4 (suite)

- Relecture du worklog, de la PR #139, de l'architecture Rev A4, de l'allocation STM32G474RET6, du brochage logique Rev A3 et du backend firmware STM32G4.
- Constat de cohérence à corriger : le README STM32 décrivait encore le STM32 comme une voie alternative alors que Rev A4 en fait le contrôleur temps réel permanent ; le prototype ESP32-S3 seul est désormais explicitement un bring-up, non une architecture produit concurrente.
- Création de `connectors/hardware/rev-a4-implementation-baseline.md` : contrat inter-MCU, signaux logiques, limites du paquet SPI diagnostic existant, contrat base-module, séquence de démarrage/arrêt, séparation des rails, périmètre M-OBD-CAN initial et critères d'entrée en capture KiCad.
- Le slot universel unique est retenu comme décision de travail pour la première révision afin de limiter les conflits ; le connecteur mécanique exact, le pinout physique et le déclassement restent ouverts.
- Mise à jour de `connectors/hardware/README.md` et `connectors/firmware/stm32g4/README.md` pour aligner l'index et le rôle du STM32 sur Rev A4.
- Aucun schéma KiCad, BOM finale, PCB, firmware opérationnel supplémentaire, ERC/DRC, build, test, CI ou essai matériel n'a été réalisé. Aucun câble véhicule/ECU ne doit être raccordé à une carte non qualifiée.
- Aucun changement de version, aucune fusion, release ou modification Firebase. PR #139 reste le chantier logiciel distinct ; le matériel continue sur la branche existante sans nouvelle branche.


## 2026-12-30 — audit des processeurs et périphériques Rev A4

- Reprise de l'architecture existante et confrontation des décisions Rev A4 avec les fiches constructeur Espressif et ST.
- Ajout de `connectors/hardware/rev-a4-processor-peripheral-audit.md` et lien depuis le README matériel.
- Conclusion documentée : ESP32-S3 + STM32G474RET6 restent suffisants comme paire de processeurs pour la base actuelle ; aucun troisième MCU généraliste n'est justifié à ce stade.
- Capacités vérifiées : ESP32-S3 = USB 2.0 Full-Speed OTG, Wi-Fi/BLE et TWAI CAN classique ; STM32G474RET6 = trois contrôleurs FDCAN, sous réserve du pin-mux LQFP64. Les transceivers physiques restent obligatoires.
- Point matériel mis en évidence : DoIP sur Ethernet automobile nécessite un contrôleur MAC et un PHY adaptés au média 100BASE-T1 ; aucun des deux MCU retenus ne fournit à lui seul cette interface Ethernet. À traiter comme module dédié, sans ajouter automatiquement un troisième processeur.
- Les extensions SWCAN, K-Line, J1850, canaux CAN additionnels et supervision requièrent des périphériques physiques dédiés ; leur présence ne doit pas être confondue avec un besoin de MCU supplémentaire.
- Aucun brochage final, schéma KiCad, BOM, PCB, firmware opérationnel ou capacité véhicule n'est revendiqué par cet audit. Aucun build, test, CI, essai matériel, accès ECU, écriture ou changement Firebase effectué. PR #139 reste ouverte, brouillon et non fusionnée.


## 2026-12-30 — correction du budget de contrôleurs pour la cible complète

- Confrontation de l'audit Rev A4 à `rev-a2-vcx-fd-channel-controller-matrix.md` : la cible multibus complète demande trois CAN FD simultanés + SWCAN + Mid-Speed/fault-tolerant CAN, soit cinq contrôleurs CAN indépendants lorsque ces réseaux sont présents et doivent fonctionner en parallèle.
- Le budget cible est donc FDCAN1/2/3 internes au STM32G474 pour les trois CAN FD, plus deux contrôleurs CAN externes indépendants avec leurs PHY distincts pour SWCAN et Mid-Speed. Un MCP2518FD seul ne couvre qu'une voie externe ; deux circuits sont nécessaires ou un contrôleur multi-canaux réellement indépendant.
- Les deux contrôleurs externes peuvent partager SPI sous réserve de CS/IRQ distincts et d'une étude de débit, DMA, horodatage, buffers et latence en simultané. Les IRQ ne doivent pas transiter par l'expander GPIO.
- Cette contrainte ne justifie pas encore un troisième MCU ; elle impose une étude de performance avant gel du pinout. Si le budget STM32/SPI échoue, l'architecture processeur devra être réévaluée avant schéma final.
- La première carte demeure limitée à un seul canal HS-CAN classique ; aucune prétention de parité VCX FD complète n'est faite pour ce premier PCB.


## 2026-12-30 — réouverture de l'architecture matérielle : deux STM32G4 et Raspberry Pi optionnel

- Relecture de la baseline Rev A4, de l'audit processeurs/périphériques et de la matrice des canaux type VCX FD.
- Décision de travail réorientée : étudier deux STM32G474RET6 comme contrôleurs temps réel, avec jusqu'à six FDCAN matériels disponibles sous réserve du pin-mux et du dimensionnement. L'objectif est de traiter trois CAN FD et les réseaux SWCAN/Mid-Speed avec leurs PHY dédiés sans dépendre obligatoirement de contrôleurs CAN externes SPI.
- Le processeur réseau devient optionnel : ESP32-S3 pour une version compacte, Raspberry Pi pour une variante Linux. Les Raspberry Pi déjà possédés par l'utilisateur peuvent servir de plateformes de développement ; modèle exact à identifier avant toute intégration physique.
- La chaîne de sécurité reste indépendante : le Pi/ESP32 ne produit pas SAFE_PERMIT et ne commande pas directement les gates TX, rails ECU ou VPROG. USB direct doit rester possible sans Pi ; la perte du Pi ou d'un MCU doit laisser les voies concernées inhibées.
- Documents créés/mis à jour : étude dédiée `connectors/hardware/rev-a4-dual-stm32g4-network-processor-study.md`, audit processeurs et baseline Rev A4. Le choix « deux MCU sur carte principale ou second MCU en module » reste ouvert jusqu'à étude du coût, du pinout, des retours de masse et du routage.
- DoIP reste non acquis : le Raspberry Pi ne remplace pas le PHY automobile 100BASE-T1 ni son adaptation électrique.
- PR #139 vérifiée ouverte, brouillon, non fusionnée ; branche `chore/unified-ci`. Aucun build, test, CI, schéma KiCad, PCB ou essai physique exécuté dans cette étape.
- Prochaine action : relever le modèle exact des deux Raspberry Pi disponibles, puis établir le pin-mux des deux STM32G474 et le schéma de liaison inter-MCU avant tout gel d'architecture.


## 2026-12-30 — inventaire provisoire Raspberry Pi

- L'utilisateur indique posséder probablement un Pi 3B, un Pi 2B et peut-être un Pi 1B.
- Le Pi 3B devient la plateforme Linux de développement prioritaire (1 Go RAM, quad-core 1,2 GHz, Wi-Fi 2,4 GHz, Ethernet 100 Mb/s, USB 2.0). Le Pi 2B est retenu pour les essais de compatibilité (1 Go RAM, Ethernet 100 Mb/s, pas de Wi-Fi intégré). Le Pi 1B/B+ est réservé aux essais legacy et doit être identifié précisément (GPIO 26 ou 40 broches selon version).
- L'étude matérielle a été complétée avec les caractéristiques et les rôles proposés. Sources officielles Raspberry Pi référencées dans le document.
- Modèles/révisions encore incertains : aucune intégration physique n'est décidée. Prochaine action pratique : identifier les cartes par sérigraphie et photos, puis préparer une image logicielle et un protocole hôte ↔ STM32 sans rendre le Pi obligatoire.


## 2026-12-30 — connectivité Android directe et extension Raspberry Pi optionnelle

- Retour utilisateur : conserver une base permanente ESP32 + STM32 et ajouter le Raspberry Pi uniquement lorsque les fonctions Linux ou DoIP le nécessitent ; le connecteur doit rester directement utilisable depuis Android.
- Décision d'architecture de travail clarifiée : **2 × STM32G4 + ESP32-S3** dans la base autonome ; Raspberry Pi en module/extension Linux optionnel, sans dépendance pour le diagnostic courant.
- La base doit offrir Android USB-C direct (connecteur en périphérique USB, téléphone en hôte OTG) et Wi-Fi direct via SoftAP ESP32-S3 ; PC USB direct conservé. BLE reste auxiliaire pour appairage/provisionnement ou commandes légères.
- Un protocole applicatif versionné et borné est partagé entre USB et Wi-Fi. Une seule session maître de diagnostic est admise à la fois, sauf futur mode observateur défini. L'application Android ne commande jamais directement les broches TXD/gates ; les demandes passent par les STM32G4 et l'interlock indépendant.
- Le Pi devient une extension pour services Linux, stockage, outils et passerelle avancée. Pour DoIP, il faut en plus une interface MAC et un PHY automobile 100BASE-T1 avec adaptation électrique ; le Pi seul ne fournit pas cette interface.
- Le Pi 3B peut être étudié pour SoftAP après vérification ; les Pi 2B/1B/B+ nécessiteraient un adaptateur Wi-Fi. Les ports USB-A standard des Pi considérés sont des ports hôtes : ne pas supposer qu'ils remplacent l'USB périphérique direct Android de l'ESP32-S3.
- Fichiers créés/mis à jour :
  - `connectors/hardware/rev-a4-android-connectivity-and-optional-linux-module.md` — contrat de connectivité Android directe, rôles ESP32/Pi, protocole hôte et conditions DoIP.
  - `connectors/hardware/rev-a4-implementation-baseline.md` — ajout des exigences hôte et de la configuration de base/extension.
- Aucun schéma KiCad, BOM finale, firmware, build, test, CI ou validation matérielle exécuté. Aucun changement de version, aucune fusion ni release. PR #139 reste sur la branche existante.


## 2026-12-30 — confirmation du Raspberry Pi comme pont Linux ARM32/ARM64

- Correction demandée par l'utilisateur : le Raspberry Pi était déjà destiné au rôle de pont Linux CamaroDiag, en cohérence avec la demande antérieure de compiler/distribuer les ponts Linux en ARM32 et ARM64. Ce rôle n'est pas une option à réinventer et ne se limite pas à DoIP.
- Répartition désormais explicite :
  - ESP32-S3 : connectivité directe Android USB-C/Wi-Fi et PC USB de la base autonome ;
  - deux STM32G4 : gestion temps réel des bus et interfaces physiques ;
  - Raspberry Pi : pont Linux natif ARM32/ARM64, outils et services de passerelle ; DoIP comme extension nécessitant une interface 100BASE-T1 dédiée ;
  - PC Linux : même pont natif sur amd64 ; Windows conserve son propre pont.
- La matrice logicielle déjà présente prévoit `armhf` (ARMv7 hard-float), `arm64` et `amd64`, avec distribution CLI/GUI dans la Release unifiée. Le README Linux documente la construction C++20 native et les paquets Debian.
- Précision de statut : le pont Linux natif est encore partiel sur certains protocoles/transports. La présence d'une cible de compilation ou d'un paquet ne vaut pas parité fonctionnelle complète ni validation de chaque génération de Raspberry Pi.
- Fichiers mis à jour :
  - `connectors/hardware/rev-a4-android-connectivity-and-optional-linux-module.md`
  - `connectors/hardware/rev-a4-implementation-baseline.md`
  - `connectors/host/linux-native/README.md`
- Commits de documentation : `976f961f54c3e22522c509be80ecd2d58d5d6c44`, `5b25e976a8b3ddfa8d54373ea4b572df6a9711fb`, `0a5857cc765b9ad11b01226a49c327b52fa78784`.
- Aucun build, test, CI, essai matériel, nouvelle compilation ARM, changement de version, fusion ou release exécuté.


## 2026-12-30 — contrat d'interconnexion du pont Linux Raspberry Pi

- Poursuite de l'intégration matérielle après confirmation que le Raspberry Pi est le pont Linux ARM32/ARM64 déjà prévu dans CamaroDiag.
- Création de `connectors/hardware/rev-a4-linux-bridge-interconnect.md` : topologie Pi↔ESP32-S3, séparation du port USB-C Android/PC, transport interne candidat, framing commun, arbitrage des sessions, modes dégradés et extension DoIP.
- Proposition de travail : UART 3,3 V full-duplex avec RTS/CTS entre Pi et ESP32-S3, sans partager l'USB-C externe et sans connecter le Pi comme second maître SPI aux STM32. Le choix reste provisoire jusqu'à étude du pin-mux, des niveaux électriques, des états au démarrage et mesure de débit ; SPI/Ethernet interne restent des alternatives si nécessaire.
- L'ESP32-S3 reste le broker unique vers les deux STM32G4. Android, PC et Pi ne peuvent pas lancer des commandes concurrentes ; une seule session maître de diagnostic est admise. Le Pi ne peut ni piloter TXD/gates ni réarmer l'interlock.
- Le document est référencé depuis la baseline Rev A4, l'étude de connectivité Android et l'index matériel.
- Aucun pilote UART Linux/ESP32, schéma, PCB, build, test, CI, compilation ARM, essai matériel ou validation DoIP n'a été réalisé. Cette étape fixe une interface candidate à instruire, pas une implémentation terminée.
- Commits : `22a588455df53afa68e7f0e3107b5b6307b30765`, `1c459a702ecf451ebec4c03007d3958c93a55118`, `f597770e68c4fac0d25035868e984df23d9642ad`, `7817591e54fbabb0f30c2482c15503eb246c37ea`.

## 2026-12-30 — séparation du framing de découverte et du futur protocole hôte Raspberry Pi

- Relecture du worklog, de la note d'interconnexion Pi↔ESP32-S3, du firmware ESP32-S3 (`main.cpp`, `binary_frame.h`, `frame_receiver.h`, `discovery_session.h`, `host_session_arbiter.h`, `host_interface_policy.h`) et du pont Linux natif (`native_cdc_serial.hpp`, `connector_discovery.hpp`, `connector_discovery.cpp`, `connector_discovery_cli.cpp`).
- Constat confirmé : le framing binaire `CD/1` n'est qu'une découverte publique à trois opérations ordonnées (PING/CAPS/STATUS), sans authentification ni accès véhicule. Le CRC32 ne constitue pas une authentification ; ce framing ne sera pas détourné en protocole diagnostic.
- Le client série Linux existant accepte uniquement `/dev/ttyACM*` et `/dev/ttyUSB*`, à 115200 bauds. Il ne gère pas les UART GPIO Raspberry Pi (`ttyAMA*` / `ttyS*`) ni RTS/CTS. Le firmware ESP32-S3 actuel ne présente pas non plus de transport hôte UART.
- Mise à jour de `connectors/hardware/rev-a4-linux-bridge-interconnect.md` : séparation explicite entre transport physique et protocole hôte authentifié commun ; découverte CD/1 conservée hors du chemin diagnostic ; backend UART Linux et endpoint firmware à réaliser ensemble après gel du brochage UART/RTS/CTS. Aucun GPIO n'est inventé.
- Commit documentation : 745455289529e146be8da6904b456eda38850b80.
- Aucun code firmware/host modifié, aucun build, test, CI, essai matériel ou échange ECU exécuté. Aucune modification Firebase, de version, de branche ou de PR ; PR #139 reste non fusionnée.
- Prochaine action technique : examiner les primitives d'authentification/sessions déjà présentes dans le firmware pour définir le contrat commun USB/Wi-Fi/UART, puis seulement implémenter le transport UART avec le brochage de carte validé.

## 2026-12-30 — revue des authentifications CU/1 et de la composition MCU

- Revue de `j1979_usb_auth.h`, `j1979_local_usb_owner.h`, `j1979_usb_runtime.h`, du client Linux `firmware_usb_authenticated.hpp` et du protocole séparé `firmware_update_auth.h`.
- CU/1 fournit déjà un challenge HMAC liant les nonces et le profil de campagne, avec approbation locale, durée limitée et consommation du challenge. Il peut servir de base à un contrat hôte multi-transport, mais son implémentation actuelle reste USB-spécifique : propriétaire lié à `NativeUsb`, présence de connexion USB et client Linux USB.
- CDA/1 authentifie la mise à jour firmware et doit rester distinct de l'authentification diagnostic CU/1.
- Incohérence de composition détectée : `j1979_usb_runtime.h` décrit le chemin actif comme ESP32-S3/TWAI mono-MCU et le chemin SPI interprocesseur comme archivé, alors que la cible Rev A4 retenue pour le connecteur est ESP32-S3 broker + deux STM32G4. Le runtime actuel ne peut pas être simplement réutilisé pour le Pi avant résolution de cette frontière matérielle.
- Mise à jour de `connectors/hardware/rev-a4-linux-bridge-interconnect.md` avec ces limites et l'ordre de conception requis : contrat CU/1 indépendant du transport, adaptateurs USB/Wi-Fi/UART, puis propriétaire de campagne relié au STM32G4 sélectionné.
- Commit documentation : d62e76db59374e2caa499394adaf4233c426fa71.
- Aucun code de transport, d'authentification ou de commande bus modifié. Aucun build, test, CI, essai matériel ou échange ECU exécuté.
- Prochaine action : réconcilier la composition firmware active avec l'architecture Rev A4 dual-STM32 avant de créer le backend UART ; ne pas développer un chemin Pi qui contournerait le propriétaire réel du bus.


## 2026-12-30 — réconciliation des points d'entrée firmware avec la cible Rev A4

- Relecture du point d'entrée `esp32s3/src/main.cpp`, des profils `platformio.ini`, de `j1979_usb_runtime.h/.cpp`, des ports SPI/TWAI, du point d'entrée STM32G4, de ses adaptateurs FDCAN/SPI et de la baseline Rev A4.
- Correction importante du constat précédent : `j1979_usb_runtime.h` contient des helpers de composition TWAI mono-MCU et SPI distant, mais **aucune de ces compositions n'est instanciée par le `main.cpp` actuel**. Le profil `esp32s3-binary-discovery` instancie seulement la découverte CD/1 ; le profil générique retombe sur le parseur texte historique. Il était donc incorrect de qualifier le runtime TWAI de chemin diagnostic USB actif.
- Le `main.cpp` STM32G4 maintient les broches candidates en haute impédance et ne démarre ni FDCAN ni serveur SPI. Les adaptateurs HAL présents ne constituent pas encore un runtime matériel opérationnel.
- La cible produit Rev A4 reste ESP32-S3 broker + deux STM32G4 propriétaires des bus + Raspberry Pi pont Linux ARM32/ARM64. Le Pi n'est pas une simple extension DoIP : son rôle de pont Linux est confirmé. Il reste absent du chemin Android/PC direct.
- Fichiers mis à jour : `connectors/hardware/rev-a4-implementation-baseline.md` (rôle Pi corrigé) et `connectors/hardware/rev-a4-linux-bridge-interconnect.md` (statut réel des compositions firmware et ordre d'intégration).
- Aucun firmware, transport, brochage ou chemin TX modifié. Aucun build, test, CI, compilation ARM, essai matériel ou échange ECU lancé.
- Suite concrète : implémenter d'abord le contrat inter-MCU STM32G4 (serveur SPI esclave, admission, FDCAN propriétaire et arrêt vérifié), puis son broker ESP32-S3 ; seulement après, raccorder le transport UART du pont Linux Raspberry Pi.


## 2026-12-30 — inspection du backend SPI esclave STM32G4 existant

- Inspection des sources `stm32g4/src/j1979_spi_port.h/.cpp`, `j1979_read_session.h`, `j1979_hal_board.h/.cpp`, du transport partagé `j1979_spi_transport.h`, du protocole `j1979_interprocessor_read.h`, du profil PlatformIO et des études Rev A4.
- Découverte/correction : un adaptateur HAL SPI esclave `StmJ1979SpiPort` existe déjà et appelle `HAL_SPI_TransmitReceive_IT`; il relie la machine d'état `readlink::SpiSlave` après vérification de la taille fixe et du compte d'horloges fourni par la couche carte. Ce n'est pas un backend DMA : le transfert est actuellement en interruption.
- Limites concrètes : `main.cpp` STM32G4 n'instancie toujours pas ce port ; la détection NSS et le comptage exact des bits, les callbacks Admission/READY/Fault, le raccordement à l'interlock et le pin-mux SPI1 restent à implémenter dans la couche carte. L'adaptateur existant ne doit pas être dupliqué.
- Correction des études Rev A4 : architecture cohérente avec les décisions utilisateur, soit deux STM32G4 + ESP32-S3 permanent + Raspberry Pi pont Linux ARM32/ARM64. Le Pi n'est pas un substitut à l'ESP32 et n'est pas maître SPI direct des STM32 ; son transport candidat passe par le broker ESP32. DoIP reste une extension avec PHY 100BASE-T1.
- Fichiers mis à jour : étude dual-STM32, audit processeurs/périphériques et interconnexion Linux.
- Aucun code exécutable ni brochage modifié. Aucun build, test, CI, compilation ARM, essai matériel ou échange ECU lancé.
- Prochaine action : définir la couche carte STM32G4 à partir du pin-mux réel et des ressources IRQ/DMA/NSS, instancier le port SPI esclave existant et relier ses callbacks à l'admission et à l'interlock ; ensuite intégrer le broker ESP32-S3.


## 2026-12-30 — matrice pin-mux candidate STM32G474RET6

- Relecture du journal et des sources firmware STM32G4 : `platformio.ini`, `j1979_hal_board.h/.cpp` et `main.cpp`.
- Vérification du composant `STM32G474RET6` en boîtier LQFP64 et des AF dans le datasheet ST DS12288 Rev 6 (Tables 12 et 13).
- Ajout de `connectors/hardware/rev-a4-stm32g474ret6-pinmux-matrix.md` : allocation candidate SPI1 PA4–PA7, FDCAN1 PA11/PA12, réserves FDCAN2 PB5/PB6 et FDCAN3 PA8/PB4, SWD PA13/PA14, avec conflits USB, JTAG/JTRST et UCPD PB6 explicités.
- Constat concret : la liste de broches de `main.cpp` correspond à des candidats haute impédance, mais omet PA4/NSS, PB5/FDCAN2_RX et PB4/FDCAN3_TX. Elle ne configure aucun périphérique. Le profil HAL actuel exige FDCAN1 + SPI1 et convient uniquement au canal initial, pas à une allocation multi-FDCAN.
- Le backend `StmJ1979SpiPort` n'a pas été modifié ni dupliqué. Aucun pin-mux n'a été activé dans le firmware : la détection NSS/longueur de trame, les signaux READY/FAULT, les IRQ/DMA/DMAMUX et la répartition des FDCAN entre les deux MCU restent à décider.
- Aucun build, test, CI ou essai physique exécuté. Aucun ordre ECU envoyé.


## 2026-12-30 — répartition SPI/FDCAN et ressources DMA/IRQ des deux STM32G4

- Ajout de `connectors/hardware/rev-a4-dual-stm32g4-resource-allocation.md` pour transformer la matrice de broches précédente en répartition concrète des responsabilités des deux STM32G474RET6.
- Proposition retenue pour étude : SPI1 esclave indépendant sur chaque STM32 (PA4–PA7), avec sélection NSS distincte vers l'ESP32-S3 broker. STM32G4-A réserve FDCAN1/2/3 aux trois réseaux HS-CAN/CAN FD ; STM32G4-B réserve FDCAN1 au SWCAN via PHY SAE J2411, FDCAN2 au Mid-Speed via PHY ISO 11898-3 et garde FDCAN3 en réserve. Le MVP ne peuple que la voie HS-CAN #1 ; aucune autre voie n'est activée implicitement.
- Analyse des ressources : le backend SPI existant reste en interruption HAL (`HAL_SPI_TransmitReceive_IT`). Les requêtes DMAMUX SPI1_RX=10 et SPI1_TX=11 sont documentées pour une évolution éventuelle, mais aucun canal DMA n'est réservé sans matrice complète. Le FDCAN G4 utilise sa Message RAM et ses lignes d'interruption ; pas de canal DMA FDCAN à prévoir.
- Point matériel important ajouté : la Message RAM FDCAN est partagée entre les trois instances du sous-système et doit être partitionnée avec des offsets sans chevauchement. Le profil HAL actuel mono-FDCAN1 ne suffit donc pas à activer FDCAN2/3.
- Le comptage exact des horloges SPI reste ouvert : le callback HAL seul n'est pas accepté comme preuve. Aucun GPIO de comptage, READY/FAULT, EXTI ou timer n'a été inventé ; ces signaux restent à affecter après étude de la carte et du circuit d'interlock.
- Aucun firmware activé ou modifié. Aucun build, test, CI, compilation ARM ou essai physique exécuté ; aucun ordre ECU envoyé.


## 2026-12-30 — proposition de comptage matériel des horloges SPI

- Complément de l'allocation Rev A4 : le datasheet DS12288 Rev 6 donne PA0 (broche 12) en TIM2_ETR AF14 et PA1 (broche 13) en TIM2_CH2 AF1.
- Proposition candidate ajoutée à `rev-a4-dual-stm32g4-resource-allocation.md` : dupliquer le net SCK vers PA0 pour compter les fronts via TIM2 ETR, et le net NSS vers PA1 pour capturer les compteurs aux fronts de sélection via TIM2_CH2. La différence des captures fournit une mesure indépendante du nombre d'horloges, sans dépendre de la latence d'une ISR pour réinitialiser le compteur.
- Ce mécanisme reste une proposition : modes timer, capture deux fronts, limites de fréquence ETR, filtres, charge électrique et traitement des transactions interrompues doivent être confirmés dans RM0440 et dans le schéma avant toute implémentation.
- Aucun GPIO de sécurité attribué et aucun changement de firmware. Aucun build, test, CI ou essai physique exécuté.


- Vérification complémentaire dans ST RM0440 Rev 9 : TIM2 accepte le comptage ETR en mode externe 2 combiné à un autre mode esclave utilisant une autre entrée ; les timers généraux documentent aussi la capture d'entrée sur les deux fronts. La limite ETR correctement capturable est au plus TIMxCLK/4. La proposition PA0/PA1 est donc techniquement cohérente, mais impose une limite SPI issue de l'horloge TIM2 avec marge, un prescaler ETR 1:1 pour compter chaque bit et une gestion explicite des captures perdues/glitchées. Aucun débit SPI n'est fixé.


## 2026-12-30 — comparaison des plateformes Linux hôtes ARM64 et x86-64

- Relecture du présent worklog, de `rev-a4-linux-bridge-interconnect.md`, de `rev-a4-implementation-baseline.md` et du README matériel avant de remettre en question le choix Raspberry Pi.
- Comparaison documentaire initiale : Radxa ROCK 5B/5B+ et Orange Pi 5 Plus (RK3588) comme candidates ARM64 ; UP 7000 Intel N-series et cartes/mini-PC Intel N100 comme pistes x86-64 ; Raspberry Pi conservé comme option de compatibilité et de prototypage, non comme dépendance d'architecture.
- Décision de conception clarifiée : l'architecture autonome reste ESP32-S3 permanent + deux STM32G4. La carte Linux devient interchangeable et optionnelle ; elle communique avec le broker ESP32-S3 et n'accède jamais directement au SPI STM32 ni aux commandes de sécurité.
- Distinction explicitée entre ARM64 (aarch64), ARM32 hard-float (armhf), x86-64 (amd64) et x86 32 bits (i686). i686 n'est pas retenu comme cible matérielle neuve ; maintien éventuel limité à la compatibilité logicielle héritée.
- Nouveau document : `connectors/hardware/rev-a4-linux-host-platforms.md`, avec comparaison des familles, recommandation provisoire, contrat logiciel portable et critères de sélection.
- Mise à jour de `connectors/hardware/rev-a4-implementation-baseline.md` pour supprimer le Raspberry Pi comme modèle imposé et renvoyer vers l'étude comparative ; README matériel complété.
- Références fabricant consultées : documentation Radxa ROCK 5B/5B+ et UP 7000 ; fiche de gamme Orange Pi 5 Plus. Les modèles et révisions restent candidats, aucune carte n'est sélectionnée.
- Aucun firmware, transport UART, brochage, alimentation ou schéma PCB modifié. Aucun achat, benchmark, compilation, build, test, CI ou essai physique exécuté.
- Prochaine action technique : examiner le pont Linux C++20 existant et ses dépendances pour vérifier la portabilité effective ARM64/x86-64, les ABI déjà construites et les dépendances matérielles, puis définir un contrat UART abstrait sans figer de carte avant validation des besoins.


## 2026-12-30 — vérification des architectures déjà prévues pour le pont Linux

- Inspection de `connectors/host/linux-native/README.md` et de la matrice `.github/workflows/connectors-ci.yml` sur la branche de travail.
- Constat : le pont C++20 et les paquets Debian déclarent déjà `amd64`, `arm64` et `armhf` ; le workflow de distribution prévoit Debian 13 pour ces trois cibles. Une carte Intel/AMD x86-64 ne nécessite donc pas d'ajouter une architecture logicielle nouvelle : `amd64` est déjà prévue dans le dépôt.
- Aucune cible `i686` n'apparaît dans cette matrice. Elle ne doit pas être confondue avec `armhf`.
- Complément de `rev-a4-linux-host-platforms.md` pour distinguer compatibilité déclarée dans le dépôt et validation effective : aucun workflow, build ou test n'a été exécuté pendant cette reprise.
- Le backend série documenté reste USB CDC ; la compatibilité des paquets amd64/arm64/armhf ne prouve pas encore le fonctionnement du transport UART GPIO vers l'ESP32-S3.


## 2026-12-30 — extension de la comparaison aux fabricants ODROID et SBC concurrents

- Élargissement de la comparaison au-delà de Raspberry Pi, Radxa et Orange Pi : ODROID (Hardkernel), Banana Pi, FriendlyElec/NanoPi et Khadas.
- Candidats relevés sur documentation fabricant : ODROID-H5 (Intel N300 x86-64, UART TX/RX/RTS/CTS 3,3 V sur connecteur 24 broches, entrée 11–20 V, idle headless annoncé ~3,3 W, format 120 × 120 mm) ; ODROID-M2 (RK3588S2 ARM64, eMMC, M.2 NVMe, UART console) ; ODROID-C5 (S905X5M, eMMC optionnel, UART console, sans PCIe ni USB 3).
- Autres candidats : Banana Pi BPI-M7 (RK3588, jusqu'à 32 Go et double Ethernet 2,5 Gb/s), NanoPi R6S (RK3588S, eMMC, UART 3,3 V et UART additionnels), Khadas Edge2 (RK3588S2, eMMC et UART via pogo).
- Mise à jour du tableau comparatif et ajout des liens fabricant dans `connectors/hardware/rev-a4-linux-host-platforms.md`.
- Aucun modèle sélectionné : le H5 est intéressant pour son UART RTS/CTS directement exposé, mais son format, son alimentation et son prix sont des désavantages ; les cartes ARM64 doivent être évaluées sur le support Linux et le vrai accès UART, pas seulement sur le SoC.
- Aucun achat, build, test, benchmark, CI ou essai physique exécuté.


## 2026-12-30 — filtre prix des cartes Linux optionnelles

- Consigne rappelée : le prix est un critère prioritaire ; ne pas faire absorber l'objectif de coût du connecteur par une carte Linux.
- Vérification de prix publics européens : Raspberry Pi Zero 2 W autour de 17,90–17,94 € ; ODROID-C4 2 Go autour de 61,35 € ; ODROID-C4 4 Go autour de 94,90 € ; ODROID-C5 autour de 92,04 € ; ODROID-M2 16 Go autour de 280,08 € ; ODROID-H5 à 230 USD hors taxes/frais ; Banana Pi BPI-M7 autour de 476,85 € chez le vendeur consulté. Prix indicatifs, stocks, frais et configurations non homogènes.
- Conclusion : les modèles ODROID M2/H5, C5, C4 4 Go et BPI-M7 ne sont pas des choix économiques au prix relevé. Le C4 2 Go consomme presque toute l'enveloppe cible du connecteur. Le Zero 2 W est très abordable mais ses 512 Mo RAM et sa connectique limitent son adéquation ; il n'est pas retenu sans étude du besoin logiciel.
- Mise à jour de `rev-a4-linux-host-platforms.md` : ajout d'un filtre budgétaire, des prix observés, de leurs limites et d'une règle de coût complet.
- Règle renforcée : base ESP32-S3 + deux STM32G4 autonome et sous 70 € cible ; Linux optionnel et séparé du budget de base. Recherche d'une carte autour de 20–35 € carte seule, sans la déclarer adaptée avant vérification du transport UART et du support Linux.
- Aucun modèle sélectionné, aucun achat, build, test, benchmark, CI ou essai physique exécuté.


## 2026-12-30 — prise en compte du marché de l'occasion SBC

- Nouvelle orientation : rechercher les cartes Linux en occasion avant de recommander un achat neuf ; conserver la carte Linux comme option facultative et indépendante du budget de la base autonome.
- Exemples d'annonces publiques observées le 2026-12-30 : ODROID-C2 2 Go + RTC/boîtier DIN à 24,63 € sur eBay ; Raspberry Pi 2 avec boîtier/alimentation à 20 € sur Leboncoin ; Raspberry Pi 3 B+ à 40 € à Valence ; Orange Pi 3 LTS 2 Go / 8 Go eMMC à 45 € sur Leboncoin. Ces annonces sont des instantanés, pas des prix moyens ni des choix validés.
- Mise à jour du comparatif matériel avec ces exemples et les contrôles à faire avant achat : support Linux maintenu, SoC, RAM, stockage, UART/RTS/CTS réellement accessibles, état et accessoires inclus.
- Aucun achat ni sélection finale ; aucun build, test, CI ou essai physique exécuté.


## 2026-12-30 — standardisation de l'interface SBC interchangeable

- Décision d'architecture : toutes les SBC retenues devront présenter le même connecteur d'extension côté CamaroDiagConnector, le même brochage fonctionnel et le même contrat logiciel vers l'ESP32-S3.
- Précision électrique/mécanique : les SBC du commerce n'ont pas toutes les mêmes broches natives. L'interchangeabilité sera assurée par une carte porteuse ou un adaptateur propre à chaque modèle ; les cartes filles ne dépendront jamais du GPIO natif de la SBC.
- Ajout d'un brochage fonctionnel candidat (GND, alimentation hôte à définir, UART TX/RX 3,3 V, RTS/CTS, détection de présence ; signaux réservés) et des points restant à figer : connecteur/détrompage, numéros de broches, alimentation, protections et états au démarrage.
- Contrat logiciel : service et CLI communs, protocole de liaison versionné, configuration déclarative par modèle et paquets adaptés à chaque architecture ; pas de promesse d'une image binaire universelle.
- Aucun brochage physique ni adaptateur spécifique déclaré validé ; aucun build, test, CI ou essai physique exécuté.

## 2026-12-30 — spécification du connecteur hôte SBC interchangeable

- Relecture du worklog, de la baseline Rev A4, de la matrice des plateformes Linux et du README matériel sur `chore/unified-ci`.
- Création de `connectors/hardware/rev-a4-sbc-host-connector-spec.md` : connecteur mécanique candidat 2×10 au pas de 2,54 mm, brochage fonctionnel candidat, UART 3,3 V TX/RX + RTS/CTS, présence, réveil optionnel, identification d'adaptateur, masses et alimentation +5V_HOST limitée base→adaptateur.
- Règle d'interchangeabilité explicitée : chaque modèle SBC utilise un adaptateur propre à sa révision ; les cartes filles CamaroDiag et le logiciel hôte ne dépendent jamais du GPIO natif du fabricant. L'ESP32-S3 reste permanent et arbitre les sessions ; la SBC Linux est optionnelle.
- Les règles de reset, haute impédance, absence de back-powering, protection, retrait et admission de session sont consignées. Les broches réservées restent non connectées.
- Correction de la baseline : suppression de l'ancienne formulation contradictoire présentant Raspberry Pi comme variante du processeur réseau ; ESP32-S3 reste présent dans toutes les configurations, la SBC est une extension optionnelle reliée uniquement à lui.
- Liens ajoutés depuis `rev-a4-implementation-baseline.md`, `rev-a4-linux-host-platforms.md` et le README matériel.
- Le connecteur 2×10/2,54 mm reste un candidat, pas une référence gelée. Le courant +5V_HOST, le détrompage final, l'empreinte, les protections, le codage HOST_ID et les adaptateurs concrets restent à fermer sur fiches techniques exactes.
- Aucun schéma KiCad, firmware, achat, build, test, CI ou essai physique exécuté.
- Prochaine action : relever les brochages et fonctions UART/RTS/CTS réels des cartes d'occasion candidates (en priorité A20-LIME2, ODROID-C2, Raspberry Pi 2/3 et Orange Pi 3 LTS), puis établir les premiers schémas d'adaptateurs vers le connecteur commun sans figer de carte avant preuve documentaire.

## 2026-12-30 — premier adaptateur UART documenté : Olimex A20-LIME2

- Croisement du manuel Olimex A20-LIME2 Rev H, du manuel Allwinner A20, du Device Tree Linux sun7i-a20 et de la documentation d'overlays UART.
- Constat documentaire : le GPIO-1 de la LIME2 expose PG6/PG7/PG8/PG9 aux broches 17/19/21/23 ; le SoC A20 associe ces broches à UART3 TX/RX/RTS/CTS. Un overlay Linux UART3 existe avec contrôle RTS/CTS activable.
- La LIME2 devient la première candidate d'adaptateur SBC à étudier en priorité pour le connecteur commun ; les quatre signaux peuvent rejoindre HOST_TX/RX/RTS/CTS sans émulation GPIO.
- Réserve consignée : PG8/PG9 sont multiplexés avec d'autres fonctions ; réserver les broches dans le Device Tree, vérifier la révision PCB et le schéma exacts, désactiver la console série concurrente et confirmer l'image Linux maintenue avant de déclarer l'adaptateur compatible.
- Mise à jour de la spécification du connecteur et de la matrice des plateformes. Aucun achat ni test matériel ; aucune compilation, build, CI ou essai physique exécuté.
- Prochaine action : documenter les broches natives exactes et les alternatives UART/RTS/CTS des ODROID-C2, Raspberry Pi 2/3 et Orange Pi 3 LTS afin de comparer les coûts d'adaptation réels à la LIME2.

## 2026-12-30 — comparaison des UART/RTS/CTS des SBC d'occasion

- Ajout d'une matrice documentaire dans la spécification du connecteur pour Raspberry Pi 2/3, ODROID-C2 et Orange Pi 3 LTS.
- A20-LIME2 reste la candidate la plus simple identifiée à ce stade : UART3 TX/RX/RTS/CTS sur GPIO-1 17/19/21/23, sous réserve du pin-mux et du Device Tree.
- Raspberry Pi 2 et 3 peuvent exposer les signaux CTS0/RTS0 sur GPIO16/17 ; sur Pi 3, la route PL011 et le Bluetooth doivent être configurés explicitement pour éviter un conflit avec le port série primaire.
- ODROID-C2 : les sources consultées confirment UART TX/RX sur le header, mais pas un couple RTS/CTS utilisable ; ne pas le déclarer compatible au brochage complet sans identifier une route matérielle documentée.
- Orange Pi 3 LTS : le schéma H6 expose UART1 TX/RX/RTS/CTS, mais ce groupe est affecté à la fonction Wi-Fi/Bluetooth ; il faut identifier une autre route libre avant de concevoir l'adaptateur.
- Aucun brochage SBC natif n'est câblé directement au produit ; les adaptateurs gardent le connecteur CamaroDiag standard. Aucune carte n'est achetée ni testée.


## 2026-12-30 — correction du kit Connector selon la contrainte zéro soudure

- Reprise du worklog, de la branche `chore/unified-ci`, de la PR #139 et des issues FlexFuel #142/#143/#144. PR #139 reste ouverte, brouillon et non fusionnée ; aucun merge ni release.
- Revue statique du firmware ESP32-S3 : le chemin standard `main.cpp` répond actuellement à PING/CAPS/STATUS et annonce les capacités ECU désactivées. Le chemin TWAI diagnostic USB n'est pas encore raccordé ; aucune capacité ne doit être activée uniquement en changeant les chaînes CAPS.
- Revue de l'évaluation modules et du plan d'assemblage : l'ancien 74HC125N DIP-14 exigeait une soudure THT utilisateur et contrevenait à la contrainte sans soudure. Cette procédure et sa ligne d'achat ont été explicitement annulées par addenda.
- Mise à jour de `rev-a2-assembly-interconnect-plan.md`, `rev-a2-prototype-module-assessment.md` et `connectors/hardware/README.md` : achat limité à une carte ESP32-S3-DevKitC-1 N16R8 avec headers montés et un module Waveshare SN65HVD230 préassemblé, uniquement pour bring-up sur table ; aucun J1962/faisceau véhicule, passif nu, 74HC125 ou ELM327 externe à acheter maintenant. Prix précédemment relevés (10,50 € et 4,75 €) non revérifiés dans cette session.
- Le SN65HVD230 reste un PHY CAN classique non isolé, sans CAN FD ni protection automobile complète. L'interlock TX matériel préassemblé reste non sélectionné ; pas de connexion véhicule ni transmission autorisée. Le firmware USB→TWAI doit être raccordé avant de qualifier le prototype.
- Revue statique FlexFuel : `FlexFuelObdParameterStatusPanel` conserve volontairement les champs HW PN/CALID/CVN à null et ne promeut pas le nom Mode 09 en famille ECM. Issue #143 reste bloquée par l'absence d'un profil OEM de lecture E39/E39A vérifiable ; aucune capture complète ne peut être produite sans inventer des DID/valeurs. La correction GMLAN du 29/12 a supprimé le repli C1/C9 non prouvé ; l'OSID reste donc absent tant que la correspondance OEM n'est pas établie.
- Les derniers commentaires PR confirment les corrections CAN #137, kilométrage #138 et la persistance des preuves de découverte J2534 #144. Elles restent soumises à revue/recette ; les issues restent ouvertes.
- Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, achat, fabrication, modification Firebase ou essai physique n'a été exécuté.
- Prochaine action logicielle : reprendre un parcours FlexFuel indépendant de l'identité UDS complète (provenance et état des acquisitions existantes) sans inventer de profil ; poursuivre le raccordement réel ESP32-S3/TWAI→USB en parallèle de la sélection d'un interlock préassemblé.


## 2026-12-30 — normalisation VIN dans le statut FlexFuel

- Correction applicative dans `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelObdParameterStatusPanel.kt` : les comparaisons du VIN Mode 09 et du VIN de l'observation GMLAN normalisent désormais les espaces périphériques et la casse avant comparaison avec le VIN sélectionné.
- Cette normalisation ne crée aucune preuve nouvelle : les gardes existantes restent obligatoires (identité physique non simulée, rapprochement Mode 09, VIN décodé, année modèle, répondant ECM 7E8 observé et identité GMLAN non en échec). Aucun OSID n'est déduit ou complété.
- Commit : `204619abdb478457d8693671ea8bd4f1497d8cbb`.
- Revue statique du diff uniquement. Aucun test, build, compilation, CI ou accès ECU exécuté.

## 2026-12-30 — choix de la première famille d'adaptateurs : Raspberry Pi 2 / 3

- Priorité utilisateur confirmée : commencer par Raspberry Pi 2 et Raspberry Pi 3, avant la LIME2 et les autres SBC.
- Vérification des sources officielles Raspberry Pi et du manuel BCM2835 : header GPIO 40 broches commun ; UART0 PL011 TXD0/RXD0 sur GPIO14/15 (broches physiques 8/10) et CTS0/RTS0 sur GPIO16/17 (broches physiques 36/11). Niveaux logiques UART 3,3 V.
- Correction de la matrice précédente : Raspberry Pi 2 utilise UART0 PL011 en port primaire par défaut. Raspberry Pi 3 affecte UART0/PL011 au Bluetooth et place le mini-UART sur GPIO14/15 par défaut ; le profil Pi 3 doit désactiver Bluetooth ou utiliser l'overlay miniuart-bt avec fréquence VPU fixe, puis désactiver la console série.
- Conclusion de conception : un seul adaptateur physique 40 broches vers le connecteur CamaroDiag 2×10 peut servir Pi 2 et Pi 3 ; les profils logiciels diffèrent. Direction des signaux explicitée, et broches réservées à la liaison.
- Mise à jour de la spécification du connecteur, de la matrice des plateformes et de la baseline. La LIME2 reste candidate secondaire, pas priorité immédiate.
- Aucun achat, schéma KiCad, build, test, CI ou essai physique exécuté. La fiche est documentaire ; alimentation, ESD, résistances série, connecteur exact et validation matérielle restent à traiter.
- Prochaine action : relever les révisions Pi 2 Model B et Pi 3 Model B/B+ pour confirmer les détails d'implantation et d'alimentation, puis dessiner la carte adaptatrice unique et son profil logiciel commun.


## 2026-12-30 — schéma fonctionnel de l'adaptateur Raspberry Pi 2/3

- Relecture du worklog et de la spécification du connecteur SBC avant de poursuivre la conception.
- Définition d'une netlist fonctionnelle pour l'adaptateur unique Pi 2/3 : J8 GPIO14/TXD0 → HOST_TX (contact 5), GPIO15/RXD0 ← HOST_RX (6), GPIO17/RTS0 → HOST_RTS (7), GPIO16/CTS0 ← HOST_CTS (8), avec retours GND vers les contacts 1/2/11/12/19/20.
- Décision de prototype : alimentation 5 V indépendante par l'entrée micro-USB/USB du Pi. Aucun raccordement du 5 V J8 vers +5V_HOST ; les contacts +5V_HOST 3/4 restent NC afin d'éviter back-powering et contournement des protections d'entrée avant dimensionnement.
- Définition des traitements à prévoir sur le schéma : empreintes de résistances série initialement 0 Ω, protection ESD faible capacité à sélectionner, HOST_PRESENT_N actif bas, straps HOST_ID0/1 à coder ultérieurement, HOST_WAKE_N et contacts réservés non connectés.
- Ajout des exigences mécaniques et d'assemblage : connecteur empilable 2×20 et connecteur 2×10 montés en usine, détrompage, contrôle de hauteur/encombrement Pi 2/3 ; aucune soudure demandée à l'utilisateur.
- Mise à jour de `connectors/hardware/rev-a4-sbc-host-connector-spec.md`, section 8.4. Commit : `ea240fd7446f258bc568c0ccf8d21dd03e9a4a06`.
- Les références de connecteurs, composants ESD, résistances série, codage ID, dimensions et empreintes restent à sélectionner. Aucun schéma KiCad/PCB créé ; aucun achat, build, test, CI ou essai physique exécuté.
- Prochaine action : relever les références mécaniques exactes du header empilable Pi 40 broches et du connecteur 2×10 détrompé, puis établir une nomenclature indicative avec composants assemblés en usine.


## 2026-12-30 — console CAN : séparer profils de capture passive et profils TX

- Revue statique de `CanSnifferScreen` dans `app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt` à partir de l'issue #137 et du contrat de capacités du transport.
- Correction : le menu de sélection du profil de capture passive ne propose désormais que `availableRawCanProfiles` parmi les profils CAN classiques/SW-CAN connus. Les profils disponibles uniquement pour l'émission brute ne sont plus présentés comme des profils de surveillance passive ; les profils génériques 6/7/8/9 ne sont plus affichés sans admission du transport.
- Le gate d'émission brute reste séparé et continue d'utiliser `transmitRawCanProfiles` via `rawProfileAvailable` et les contrôles d'autorisation existants. Aucun profil non admis n'est activé, aucun fallback n'est ajouté.
- Commit : `b6a10e3a65211819f5913c9f98421ab10975323f` (remplace le commit intermédiaire `34219a9` dans le même fichier ; le résultat final n'inclut que la séparation passive/TX).
- Revue statique des références : le menu configure le profil de capture/monitoring ; les profils TX demeurent consommés par la voie distincte de trame brute. Aucune modification du moteur de transport, du démarrage, de l'arrêt ou des autorisations TX.
- Connector : le firmware ESP32-S3 conserve volontairement PING/CAPS/STATUS uniquement. `TwaiJ1979ReadLink` existe mais suppose un TWAI déjà initialisé et une admission matérielle externe ; aucun brochage de carte, interlock indépendant ou profil électrique qualifié n'est encore établi. Il serait incorrect de l'instancier dans le firmware USB ou d'annoncer CAN actif sans ces prérequis. Le raccordement USB/TWAI reste donc en attente de fermeture du profil de carte et de l'interlock.
- FlexFuel : le producteur `ProfiledUdsReadSession.identityCapture` existe dans le module diagnostic, mais les seules constructions de `DocumentedUdsReadProfile` trouvées dans le dépôt sont synthétiques dans les tests ; aucune définition de profil OEM de production E39/E39A n'est disponible pour appeler ce producteur sur la cible. L'issue #143 ne peut pas être raccordée honnêtement au statut avec les DID synthétiques des tests.
- Aucun test, build, compilation, CI, communication ECU, écriture, actionnement, achat, fabrication, Firebase ou essai physique exécuté.
- Prochaine action : continuer les corrections applicatives indépendantes (notamment le parcours de récupération CAN et l'affichage des états kilométriques) ; pour FlexFuel, intégrer la capture dès qu'une définition OEM E39/E39A traçable existe, sans introduire de DID supposé.


## 2026-12-31 — présélection des connecteurs de l'adaptateur Raspberry Pi 2/3

- Relecture du worklog et de la spécification SBC avant poursuite du lot matériel.
- Présélection côté CamaroDiag de la famille Molex Micro-Fit 3.0, 20 circuits / 2 rangées / pas 3,00 mm, avec embase PCB verticale traversante, boîtier câble verrouillé et contacts sertis en usine. Références candidates : 43045-2013, 43025-2010 et 43030-0001. Les dessins d'assemblage et la compatibilité explicite du couple restent à confirmer avant empreinte.
- Côté Raspberry Pi, définition de la cible mécanique header empilable femelle 2×20 au pas 2,54 mm, version extra-haute si le dégagement USB/Ethernet l'exige. Le numéro de pièce fabricant reste ouvert ; les produits fournisseurs observés ne sont que des références dimensionnelles.
- Présélection d'un réseau ESD quatre voies TI TPD4E05U06-Q1 (DFN2510, capacité typique 0,5 pF, données ESD fabricant) pour étude sur les quatre lignes UART. Ce composant ne protège pas contre les surtensions continues ou les erreurs de câblage ; son clamp doit être vérifié contre les limites GPIO.
- Ajout d'une nomenclature préliminaire : header 2×20, connecteur PCB 20 voies, boîtier câble, contacts, protection ESD, quatre résistances série configurables, straps d'identification, PCB et faisceau préassemblé. Aucun coût total avancé, car assemblage, faisceau et références exactes restent à confirmer.
- Mise à jour de `connectors/hardware/rev-a4-sbc-host-connector-spec.md`, section 8.5. Commit : `3068b446fb3f3415c100dd827ce4217262208a38`.
- Aucun schéma KiCad/PCB créé ; aucun achat, build, test, CI, fabrication ou essai physique exécuté.
- Prochaine action : vérifier les couples d'accouplement Molex et les dessins mécaniques exacts, puis fermer l'orientation et le brochage du faisceau 20 voies avant de figer les empreintes.



## 2026-12-31 — preuve ECU après restauration OBD du moniteur CAN

- Reprise du parcours de refus de capture de l'issue #137 dans `BluetoothObdManager.captureCanMonitor`. Le nettoyage existant envoyait ESC si nécessaire, rétablissait la configuration ELM/STN, puis vérifiait `ATDPN` pour les profils CAN classiques. Cette vérification confirmait le protocole de l'adaptateur, mais pas le retour effectif d'une réponse véhicule.
- Après les ACK de restauration et la vérification `ATDPN`, le gestionnaire envoie maintenant une seule requête standard en lecture seule `0100`. La restauration n'est considérée réussie que si le parseur retrouve une réponse Mode 01 PID 00 complète (quatre octets) attribuée à un répondant powertrain reconnu (`7E8` ou `18DAF1xx`). Une réponse absente, tronquée, anonyme ou non corrélée maintient l'échec de restauration et déclenche la déconnexion contrôlée déjà présente ; aucune nouvelle tentative n'est lancée.
- La portée reste limitée à la récupération du canal OBD après capture CAN ; aucune commande brute, écriture ou actionnement n'est ajouté. Le refus explicite de la commande de capture reste mémorisé pour la connexion courante : la correction ne réessaie pas automatiquement un moniteur refusé et ne transforme pas le refus en capacité disponible.
- Fichier modifié : `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt`.
- Commit : `06aa54853d5b9b71e2b79761e9c2867f1c1493a2`.
- Revue statique du bloc modifié et du parseur `CamaroUdsProtocol.parsePidObservations`; aucun test, build, compilation, CI, connexion physique ou essai ECU exécuté.
- L'issue #137 reste ouverte jusqu'à recette groupée. Prochaine action applicative : poursuivre le raccordement FlexFuel de l'identité profilée sans introduire de profil E39/E39A synthétique de production ; examiner ensuite le parcours Odomètre #138.


## 2026-12-31 — présélection d'achat Rev A4 sans soudure pour bring-up de table

- Relecture de l'architecture matérielle Rev A4 : la cible produit reste une base commune ESP32-S3 + STM32G4 avec un module M-OBD-CAN initial. Les études de brochage, d'interlock, d'alimentation et de PHY ne constituent pas une BOM fabricable.
- Création de `connectors/hardware/rev-a4-prototype-purchase-list.md` et lien depuis `connectors/hardware/README.md`.
- Liste limitée au bring-up hors véhicule : ESP32-S3-DevKitC-1 N16R8 avec headers montés en usine, module Waveshare SN65HVD230 avec broches et bornier montés, câble USB de données à choisir selon le connecteur réel de la carte, et cordons Dupont femelle-femelle préfabriqués. Les deux prix relevés sont 10,50 € et 4,75 € TTC ; total connu 15,25 €, hors câbles et port.
- Confirmation fournisseur : NEVEN distingue les variantes avec et sans broches ; Go Tronic décrit le SN65HVD230 3,3 V avec broches mâles et bornier. Ce module est un PHY CAN classique seulement, non isolé et sans qualification automobile complète.
- L'ancienne proposition 74HC125N/passifs/THT reste exclue de l'achat utilisateur. Aucun J1962, faisceau véhicule, module MCU/PHY additionnel ou composant de protection véhicule n'est recommandé avant fermeture du schéma et de l'interlock.
- Commits : `cb15ba3694db7ad4357479b26716d67aa3a43bdf` (liste d'achat), `d8219b7c2bb14c2de5f5fe8b62c499f1fc86b43f` (index matériel).
- Aucun achat, schéma KiCad, PCB, build, test, CI, raccordement véhicule ou essai physique effectué.


## 2026-12-31 — exposition des observations Mode 09 dans le panneau FlexFuel

- Reprise du parcours de lecture d'identification déjà raccordé à `CalibrationViewModel` : `readCalibrationIdentification` publie les listes Mode 09 CALID et CVN dans `CalibrationWorkspaceState`, puis le panneau FlexFuel ne les affichait pas.
- `FlexFuelObdParameterStatusPanel.kt` affiche désormais les valeurs CALID et CVN présentes dans la capture courante, en limitant chaque liste à six entrées. Les libellés précisent qu'il s'agit d'observations Mode 09 dont le répondant individuel n'est pas conservé par l'API.
- Ces valeurs ne sont volontairement pas injectées dans `FlexFuelObdParameterPlan.Evidence` : l'identité du répondant CALID/CVN n'est pas établie, elles ne remplacent pas le numéro matériel ni une identité ECU profilée et ne qualifient pas l'E39/E39A. Les gardes VIN/session et l'absence de profil OEM restent inchangées.
- Ressources EN/FR ajoutées dans `app/src/main/res/values/strings.xml` et `app/src/main/res/values-fr/strings.xml`.
- Commits : `91bb0e892d63716b83f6a75e7fc31d181a9341ec` (panneau), `60cd37acf807360ea07570b3f96cba17c9cd2173` (EN), `09428be41ee81f8b7c4420b61fcfd62fe4a98e09` (FR).
- Revue statique des sources et des libellés uniquement ; aucun test, build, compilation, CI ou lecture ECU exécuté.
- L'issue #143 reste ouverte : aucun profil de production E39/E39A ni capture UDS profilée réellement fournie au parcours FlexFuel Android. Prochaine action : raccorder une capture profilée seulement lorsqu'une définition OEM documentée existe ; en attendant, poursuivre les corrections indépendantes de la 2.1.2.


## 2026-12-31 — précision du câble et des cordons préassemblés

- La documentation Rev A4 précise désormais le câble de programmation USB-A vers Micro-B data à brancher sur le port USB-to-UART de la DevKitC-1, selon le guide Espressif. Un câble charge-only est exclu.
- Le jeu de cordons est maintenant identifié : 40 Dupont femelle-femelle, 20 cm, pas 2,54 mm, Otronic AA043, contacts préassemblés et nappe séparable. Prix fournisseur observé : 1,85 € TTC.
- Le total connu des trois références matérielles (DevKitC-1 10,50 €, SN65HVD230 4,75 €, cordons 1,85 €) est 17,10 € TTC, hors câble USB et livraison.
- Fichier modifié : `connectors/hardware/rev-a4-prototype-purchase-list.md`. Commit : `321ecaaa292e90afba8d9b04f995d78e2231c90b`.
- Aucune commande passée. Usage toujours limité à la table, sans DLC, véhicule ou ECU.


## 2026-12-31 — correction de l'identité firmware du Connector dans Android

- Revue du parcours USB direct : `ConnectionViewModel.discoverCamaroDiagConnector` → `BluetoothObdManager.discoverCamaroDiagConnector` → découverte ASCII ou CD/1 binaire → fermeture de la sonde USB isolée. Le chemin reste strictement découverte seulement et ne crée pas de canal ECU.
- Écart bloquant trouvé entre les clients Android et le firmware embarqué : les deux validateurs Android attendaient `PONG CamaroDiagConnectors 2.1.2`, alors que les réponses réellement codées dans `connectors/firmware/esp32s3/src/main.cpp` et `discovery_session.h`, ainsi que les clients Windows/Linux de référence, annoncent `PONG CamaroDiagConnectors 0.1.0`. L'identification Android rejetait donc systématiquement la réponse canonique du firmware.
- Correction des validateurs ASCII et CD/1 Android vers la version firmware effectivement annoncée `0.1.0`. Le `firmwareId` de la capacité rapportée par la découverte ASCII est aligné sur cette même valeur. La version de l'application CamaroDiag reste distincte et n'est pas modifiée.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorDiscovery.kt`, `communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorBinaryDiscovery.kt`.
- Commits : `eb5b7ecfb66c2979f49a76405cf9aad7e905285a` (ASCII), `1c9c187f6e3db6b0ce660a1f20746fdc429715ba` (CD/1).
- Revue statique des chaînes canoniques et du chemin d'appel uniquement. Aucun test, build, compilation, CI, appareil USB ou firmware physique utilisé.
- Limite restante : la découverte doit encore être qualifiée sur la carte réelle ; les capacités CAN/ECU restent désactivées. Prochaine action : poursuivre le raccordement des couches de transport et de session du Connector sans activer TWAI tant que le profil de carte et l'interlock matériel ne sont pas définis.


## 2026-12-31 — correction de la version canonique de découverte du Connector

- Revue croisée du firmware, de la version produit et des clients de référence après la correction Android précédente.
- La conclusion précédente « firmware 0.1.0 » était erronée : `connectors/firmware/esp32s3/src/main.cpp` et `discovery_session.h` construisent la réponse PONG avec `CD_RELEASE_VERSION`. Le fallback contrôlé dans `cd_product_version.h` vaut `2.1.2`, et `version.properties` définit également la version produit `2.1.2`. Les fixtures des clients Android de référence et des tests de communication attendent déjà `2.1.2`.
- Correction des deux validateurs de l'application CamaroDiag : découverte ASCII et CD/1 binaire attendent maintenant `PONG CamaroDiagConnectors 2.1.2`. Le rapport ASCII expose aussi `firmwareId=2.1.2`. La version de l'application et la version firmware restent cohérentes avec la source unique du dépôt.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorDiscovery.kt` et `communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorBinaryDiscovery.kt`.
- Commits : `912b5ff9fd0ca2c52b081bcedc29f371929997db` (ASCII), `8fa9845ea0bb2a115709619b4218cc6c1379e706` (CD/1).
- Revue statique des valeurs source et des fixtures de référence uniquement. Aucun test, build, compilation, CI, appareil USB ou firmware physique utilisé.
- Cette correction remplace la conclusion erronée de l'entrée précédente du même jour ; aucun fichier firmware n'a été modifié.


## 2026-12-31 — restitution des résultats de détection automatique J2534

- Revue du parcours Android → pont J2534 Windows → `J2534Device.OpenAutomatic` : la détection automatique est déjà activée par défaut dans l'écran Calibration, et le pont essaie les profils HS-CAN compatibles avec la largeur CAN déclarée. Il ne retient un profil qu'après une réponse positive complète Mode 01 PID 00, puis rouvre et confirme le profil unique. Le SW-CAN reste explicitement manuel en raison de sa configuration de broche dédiée.
- Défaut d'intégration trouvé : `ConnectionViewModel.connectJ2534Bridge` supprimait tous les détails des erreurs et affichait le même message générique, y compris lorsqu'aucun profil ne répondait, que plusieurs profils répondaient (ambiguïté) ou que la confirmation finale échouait.
- Correction : ces trois résultats de détection sont maintenant traduits séparément en français et en anglais. Le message précise que la sélection automatique a échoué sans conserver de profil, et invite à vérifier les identifiants/câblage ou à choisir le profil manuellement. Les erreurs non reconnues conservent le message générique ; aucun texte brut d'exception ni secret de jumelage n'est affiché.
- Fichiers modifiés : `app/src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt`, `app/src/main/res/values/strings.xml` et `app/src/main/res/values-fr/strings.xml`.
- Revue statique des trois messages exacts émis par `J2534Device.OpenAutomatic` et du bloc de présentation Android. Aucun test, build, compilation, CI, connexion J2534 réelle ou communication ECU exécuté.
- L'issue #144 reste ouverte : la détection HS-CAN est déjà implémentée, mais la couverture SW-CAN automatique et la validation physique des profils restent distinctes et ne sont pas déclarées résolues par cette amélioration d'affichage.

## 2026-12-31 — extension du relevé SAE carburant LFX 2013–2015

- Le transport physique possédait déjà un relevé SAE Mode 01 strict : découverte des pages de PID annoncés, lecture des PID 0x51/0x52 et corrections 0x06–0x09, attribution au répondant primaire 7E8/18DAF110, contrôle du VIN avant/après et absence de fallback ELM lorsque J2534 est sélectionné.
- Le relevé et son historique étaient néanmoins bloqués au profil LFX 2012, alors que ces échanges restent des PID SAE standard et que le périmètre applicatif FlexFuel couvre les Camaro LFX 2012–2015.
- Ajout de `isFuelSurveyProfile` pour la plage 2012–2015 ; la garde `isTargetProfile` reste strictement limitée à 2012 pour le parcours d'identité/calibration spécifique. Les fonctions de relevé, épinglage et export de l'historique utilisent la nouvelle garde ; aucune garde d'identité OEM n'est élargie.
- Ajout d'une carte de relevé autonome pour LFX 2013–2015 dans l'onglet FlexFuel. Elle affiche les valeurs ECU réellement rapportées, les états PID non annoncé/absence de réponse, le type carburant SAE, le répondant, l'horodatage et l'export d'historique. Elle ne réutilise pas les références de pièces, l'identité ou le précontrôle spécifiques à 2012.
- Les ressources FR/EN précisent le périmètre et les limites. Aucun DID, service GM, adresse mémoire ou statut d'activation FlexFuel n'est ajouté. Aucune écriture ni action ECU.
- Fichiers modifiés : `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt`, `app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt`, nouveau `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelFuelSurveyCard.kt`, ressources `values/strings.xml` et `values-fr/strings.xml`.
- Revue statique des gardes et du chemin d'acquisition uniquement. Aucun test, build, compilation, CI, communication ECU ou essai physique exécuté.

- Complément de revue statique : la carte 2013–2015 signale aussi explicitement lorsque la plage d'historique ne possède pas de mesure actuelle, afin de ne pas présenter un relevé ancien comme une valeur live. Le commentaire du lecteur partagé précise désormais le périmètre LFX 2012–2015.

## 2026-12-31 — correction de ressource du panneau FlexFuel LFX 2013–2015

- La revue statique du nouveau composant `FlexFuelFuelSurveyCard.kt` a détecté une référence à `R.string.flexfuel_lfx2012_can_rx` absente des ressources française et anglaise.
- Ajout des deux traductions avec le paramètre de format correspondant au répondant CAN vérifié.
- Fichiers modifiés : `app/src/main/res/values/strings.xml`, `app/src/main/res/values-fr/strings.xml` et ce journal.
- Revue statique des clés de ressources référencées par la carte ; aucun build, compilation, test ou CI exécuté.
