# CamaroDiag 2.1.2 — 20 décembre 2026 — séparation lecture / consentement FlexFuel

## Reprise
PR #139, branche `chore/unified-ci`, HEAD initial de la reprise précédente `1a5879b549623e2fef5b9f921d1d4df8de9b3528`; HEAD après ce lot `1674d29af0d119d7a4b74ed4cd4b4ccc6424bc3b`.
Le parcours FlexFuel dans `BluetoothObdManager` appliquait le contrôle de consentement d'écriture aux lectures physiques, y compris l'identification ECU, la découverte PID et la vérification RPM/vitesse.

## Développement
- La découverte standard Mode 01 appelée par la lecture J2534 n'exige plus de consentement d'écriture.
- Dans `executeQualifiedFlexFuelParameter`, les lectures d'identité, la lecture du paramètre, la découverte des PID RPM/vitesse et les mesures de vitesse/régime vérifient la validité du transport et du contexte physique, mais ne réclament plus de consentement de mutation.
- Le contrôle de consentement reste obligatoire au point de mutation : après les contrôles d'identité, la sauvegarde locale et la vérification physique d'arrêt, immédiatement avant l'envoi de la trame d'écriture. Le consentement est recontrôlé au transport pendant la mutation.
- La sauvegarde originale locale n'est plus bloquée par une nouvelle vérification de consentement ; elle reste liée à la session et précède l'écriture.
- Test source ajouté pour verrouiller la distinction : lectures sans consentement, écriture ciblée avec consentement avant émission.

## Commits
- `76fd04b208fe8f2208974bbadf045f1d9cc16272` — lecture Mode 01 sans consentement de mutation et séparation initiale des contrôles.
- `a2844289a70883018b08b85f85503506af2a5a5b` — correction du dernier contrôle de consentement résiduel sur la lecture de vitesse STN.
- `59bffd31075b6fec9106d2bfd4cc1e263671dcee` — test de régression lecture libre / écriture confirmée.

## Poursuite du 20 décembre
- Relecture de `readFlexFuelIdentification`, `readCalibrationIdentification` et `readLfx2012CalibrationIdentity` : les lectures physiques Mode 09/identité LFX 2012 restent indépendantes de `EcuWriteConsentFlow` et conservent leurs contrôles de session, génération de connexion, VIN et attribution du calculateur.
- Ajout du test `physicalFlexFuelIdentityReadsNeverEnterWriteConsentFlow` dans `FlexFuelSnapshotWiringTest` : il verrouille l'absence de consentement/Approval dans l'UI de lecture et dans le transport d'identification physique.
- Confirmation de l'état fonctionnel : `FlexFuelObdParameterStatusPanel` ne propose actuellement aucune écriture. C'est volontaire tant que les identifiants/services OEM exacts E39/E39A, la lecture retour et la procédure de récupération ne sont pas qualifiés. Ne pas fabriquer une boîte de dialogue qui donnerait l'impression qu'une écriture réelle est disponible.
- Commit additionnel : `1674d29af0d119d7a4b74ed4cd4b4ccc6424bc3b` — test de non-régression UI/transport pour les lectures physiques sans consentement.

- Mise à jour des textes UI anglais/français : la lecture diagnostique est explicitement annoncée sans consentement ; avertissement et confirmation explicite sont exigés avant une écriture. L'écran indique toujours que l'écriture FlexFuel reste désactivée tant que les définitions OEM ne sont pas qualifiées.
- Test de non-régression des deux ressources linguistiques ajouté dans `FlexFuelSnapshotWiringTest`.
- Commits UI : `e2756d5e3a5174b2cd6c83c91ccf6aa18876789d` (EN), `bf5aa61b62d0aee7d3f22b0ed9a860c1a1271871` (FR), `f2a30cb16aa94a84a0374bcc14116db863ed89b3` (test bilingue).

## Vérification et limites
- Relecture du code après modifications : les chemins de lecture et préflight utilisent `requirePhysical`; la voie d'écriture conserve `requireConsent` avant `writeAttempted=true`.
- Tests Kotlin, compilation et CI non exécutés dans ce lot ; ils restent dans la campagne groupée de validation demandée.
- Aucun profil de paramètre FlexFuel E39/E39A de production n'est qualifié ; aucune écriture véhicule n'est activée par ces changements.
- Aucun essai physique, flash, déploiement Firebase, merge ou release effectué.

## Suite
Poursuivre la revue des appels UI pour confirmer que la boîte de dialogue de responsabilité est présentée au moment où l'utilisateur demande une écriture, après affichage des valeurs lues, puis vérifier l'ensemble du lot 2.1.2 dans la campagne groupée.


## Poursuite supplémentaire — garde transactionnelle FlexFuel
- Ajout de `missingExplicitConfirmationAndUnlistedValueNeverStartPhysicalTransaction` dans `FlexFuelObdParameterTransactionTest`.
- Le test couvre séparément les deux dialectes simulés (GM 0x3B et UDS 0x2E) : sans confirmation explicite, ou avec une valeur absente de la liste autorisée, la transaction doit être refusée avant toute lecture physique, sauvegarde locale ou émission.
- Ce test complète les scénarios déjà présents de refus d'admission, révocation pendant la sauvegarde, changement d'identité, accusé incorrect et perte de session.
- Commit : `7ec432f5e04c129554981efbe7addabf4c6fd870`.
- Validation : test ajouté mais non exécuté ; aucune validation physique. Aucun identifiant OEM ni paramètre de production ajouté, car les preuves exactes E39/E39A manquent toujours.


## État du dépôt après la poursuite
- HEAD PR #139 après les deux commits de cette séquence : `1a343659fc17a91d92d1a5a1e22d56da5acd6baf`.
- Comparaison GitHub `main...chore/unified-ci` : 3 113 commits en avance, 0 en retard selon l'API de comparaison ; 300 fichiers rapportés par cette comparaison.
- Métadonnées PR #139 : toujours ouverte et brouillon ; GitHub rapporte actuellement `mergeable=false`. Ce résultat a varié au cours des consultations, donc aucune fusion n'est tentée. Il faut examiner le conflit/état de fusion effectif avant la clôture du lot.
- La modification de test et ce journal sont présents sur la branche. Aucune compilation, exécution de tests ou CI n'a été lancée.


## Poursuite — limites de comparaison de relecture FlexFuel
- Ajout de `readbackReviewAcceptsMaximumBoundAndRejectsEmptyOrWrongWidthPayloads` dans `FlexFuelObdReadbackReviewTest.kt`.
- Couvre la borne maximale prise en charge (64 octets), le rejet d'un paramètre vide, d'une relecture de largeur incorrecte et d'une relecture trop longue (65 octets).
- Vérifie également que les tableaux fournis par l'appelant ne sont pas modifiés par la comparaison.
- Commit : `b812adeacb52b168c4458421ef3a9b46e1aff596`.
- Test ajouté mais non exécuté ; aucune validation sur ECU réel.

## Poursuite — identité ECU revalidée après la lecture initiale du paramètre
- Revue de la transaction ciblée : après la première lecture du paramètre, le code ne vérifiait que la continuité de session avant de comparer puis sauvegarder les octets. Un changement d'ECU intervenu pendant cette lecture pouvait donc faire enregistrer comme « valeur originale » des octets provenant d'un autre calculateur. L'écriture était ensuite bloquée par une revalidation ultérieure, mais la sauvegarde aurait été mal attribuée.
- Correction dans `FlexFuelObdParameterTransaction.execute` : relecture de l'identité complète de l'ECU sur la même session immédiatement après la lecture initiale, avant comparaison et persistance de la sauvegarde. En cas de dérive, refus sans backup ni écriture.
- Test de régression `identityChangeDuringInitialParameterReadCannotBePersistedAsOriginalBackup` : changement d'OSID simulé pendant la première lecture ; vérifie refus, absence de sauvegarde, absence d'écriture et une seule requête de lecture.
- Commits :
  - `4c36d4bc6e34bfd264040c91055ae95cc020bd54` — correction transactionnelle.
  - `e1278f469fb98ed3d7f093fd099df49243eeffca` — test de non-régression.
- Le test est ajouté mais non exécuté, conformément à la campagne groupée prévue. Aucune validation physique.

## État PR #139 au contrôle de reprise
- GitHub rapporte PR #139 ouverte, brouillon, base `main`, HEAD `55dfc28fbfe8752ce7a8c8822fe0a097a3ba31b6` au moment de la consultation initiale ; l'indicateur `mergeable` est maintenant `true` (il était `false` lors du contrôle précédent).
- Les métadonnées indiquent 3 116 commits, 734 fichiers, 88 324 ajouts et 9 443 suppressions. Ce volume reste à examiner avant toute fusion ; le statut mergeable ne suffit pas à démontrer que le contenu du lot 2.1.2 est isolé et cohérent.
- Aucun merge, release, compilation, test Kotlin ou lancement CI effectué.

## Actualisation après les commits de durcissement
- HEAD confirmé sur `chore/unified-ci` : `44b5e690ccc0d52295af1d4f0a706d66be7ce924`.
- PR #139 : 3 119 commits en avance, 0 en retard selon `main...chore/unified-ci`; comparaison `status=ahead`. L'API PR indique à nouveau `mergeable=false` (l'indicateur avait brièvement renvoyé `true` juste avant les deux derniers commits). La valeur est donc instable et aucune fusion n'est tentée.
- La comparaison expose un périmètre très large (734 fichiers sur les métadonnées PR), bien au-delà des deux fichiers FlexFuel modifiés dans ce dernier correctif. Le travail de séparation/qualification du contenu de PR reste nécessaire avant release.

## Poursuite longue session — codec expérimental et correspondance HPT/BIN
- Relecture des sources de preuve : `E39FlexFuelBinaryEvidence.kt`, `E39FlexFuelCalibrationCodec.kt`, `E39FlexFuelCandidateInventory.kt`, `Lfx2012ControllerReferences.kt`, `Lfx2012CalibrationReferenceMatch.kt` et du journal `WORKLOG_2026-12-18_E39_READ_TABLE.md`.
- Ajout de `E39FlexFuelCalibrationCodecTest.kt` : vérifie les échantillons bruts documentés (90/100/110 Hz, seuils, volumes), les aller-retours encode/decode sur les quatre formats et les refus OS incorrect, largeur incorrecte, NaN, infini, valeur négative et dépassement de capacité. Ces tests verrouillent uniquement le codec expérimental de fichier pour OS 12648907 ; ils ne transforment pas les facteurs d'échelle inférés en définition OEM.
- Extension de `E39FlexFuelCandidateInventoryTest.kt` : verrouille les sept numéros de paramètres HP Tuners (201, 20220, 330, 3145–3148), leur distinction avec DID/offsets, la différence GMLAN WriteDataByIdentifier 0x3B / réponse 0x7B (DID 1 octet) et UDS 0x2E, l'absence de DID FlexFuel E39 qualifié, et l'absence de plan OBD exécutable.
- Le test de répartition par région a été corrigé après vérification des offsets : le champ 330 (diagnostic, 0x29B3E) est dans la région fichier EngineDiag ; les six autres paramètres sont dans la région fichier Engine. Il s'agit de régions BIN documentaires, pas de secteurs physiques d'effacement/flash.
- Fichiers modifiés : `app/src/test/java/com/camarodiag/gen5/knowledge/E39FlexFuelCalibrationCodecTest.kt` (créé), `app/src/test/java/com/camarodiag/gen5/knowledge/E39FlexFuelCandidateInventoryTest.kt` (étendu).
- Commits :
  - `298b1161dcb43f349ed358b218fddd6ab683eb5a` — tests du codec.
  - `c1d376c590731bc9d9aac8591b4bc980f725d5f6` — imports JUnit.
  - `a8ba7746372bd7ee8592335f780a8eea209ca153` — tests de l'inventaire et des frontières de preuve.
  - `6d93aa7579a01c1ce11ee6b1c6b0d23515297729` — correction du regroupement par région.
- Tests ajoutés mais non exécutés ; pas de compilation ni de validation physique. Aucun DID, transport de programmation, loader, checksum complet ou mécanisme de récupération E39 12648907 qualifié par ces changements.

## Complément — association exacte des sept paramètres éditeur
- Ajout dans `E39FlexFuelCandidateInventoryTest` d'une assertion bijective entre les sept numéros HPT et les sept champs expérimentaux BIN : 201→activation, 20220→sensor, 330→diagnostic, 3145→frequency, 3146→composition-threshold, 3147→delay-volume, 3148→transition-volume.
- Le test garde explicitement la réserve sur le paramètre 3147 : l'expérience de volume de retard modifie aussi le seuil d'un compte brut. Elle ne doit donc pas être présentée comme une modification parfaitement isolée.
- Commit `359ab91c8009f92b925bb267bec8b9ac6e48eddd`.
- HEAD de développement après ce lot de tests : `359ab91c8009f92b925bb267bec8b9ac6e48eddd` (le présent ajout au journal produira le commit suivant).
- Dépendance de test app confirmée dans `app/build.gradle.kts` : JUnit 4.13.2, compatible avec `Assert.assertThrows`. Aucun test exécuté.

## Contrôle PR après ce lot
- HEAD avant cette mise à jour du journal : `9d8b4a9aa1fc2866030b2b2a2a8b072af3545ce1`.
- PR #139 : ouverte, brouillon, non fusionnée. L'API a momentanément renvoyé `mergeable=true`, alors que les contrôles précédents avaient alterné entre `false` et `true`. Ce champ reste une estimation GitHub et ne valide pas le contenu.
- Comparaison `main...chore/unified-ci` : `ahead`, 3 127 commits en avance, 0 derrière ; endpoint compare limité à 300 fichiers, tandis que la liste paginée PR remonte 735 fichiers modifiés. Le delta global doit être réconcilié avant fusion.
- Statuts de commit vides et aucun workflow pull_request trouvé pour ce SHA ; aucune validation CI ne peut être déclarée réussie.
- Aucun merge ni tag/release effectué. Firebase non modifié.

## Poursuite longue session — normalisation stricte de l'identité FlexFuel
- Revue de `FlexFuelObdParameterPlan.assess` : les libellés de famille ECU et RPO étaient comparés sans normalisation, alors que les autres chemins d'identification acceptent les espaces périphériques et la casse variable. Cela pouvait produire un faux refus sur une identité valide transcrite avec espaces/casse, sans apporter de sécurité supplémentaire.
- Correction limitée à la normalisation des espaces périphériques et de la casse de famille/RPO. L'OS reste strictement huit chiffres après trim ; aucun parsing permissif, troncature, préfixe hexadécimal ou valeur nulle n'est accepté. La validation VIN corroborée et les préconditions de programmation restent inchangées.
- Test ajouté : `harmlessIdentityWhitespaceAndFamilyCaseAreNormalizedWithoutWeakeningOsValidation`, couvrant E39A, LFX et OS avec espaces, puis OS trop court et OS suffixé rejetés.
- Commits :
  - `66e0e5d2443c9d6e9150f50f6fa8879b874f28d0` — normalisation contrôlée.
  - `04f31a0cf5c5be6f257d096ec62f65d3ff057f24` — tests de frontière.
- Contrôle complémentaire du codec BIN : encodage/décodage reste limité à OS 12648907 et aux largeurs définies ; aucun DID ni adresse ECU n'est dérivé. Les valeurs sont des observations expérimentales, pas des paramètres OEM qualifiés.
- Relecture de la suite transactionnelle : scénarios déjà présents pour refus si dérive d'identité à la lecture initiale, à la relecture avant écriture et pendant readback, changement CVN, backup défaillant, révocation, client remplacé et PDU élargi. Aucun DID FlexFuel de production n'est défini.
- Les nouveaux tests sont ajoutés mais non exécutés ; pas de compilation, CI ou validation physique dans cette campagne de développement.

## Contrôle CI/PR après la normalisation
- HEAD contrôlé : `a71554e377de922ef20a9bb7d68c26063a1a0079`.
- Aucun workflow `pull_request` trouvé pour ce commit et aucun status check attaché. Ce n'est pas un succès de tests : aucun résultat CI n'est disponible.
- PR #139 toujours ouverte, brouillon, `mergeable=false`. Métadonnées actualisées : 3 131 commits, 735 fichiers, 88 530 ajouts et 9 443 suppressions. L'écart reste un problème de périmètre à résoudre avant fusion.
- Décision inchangée : ne pas lancer de validation intermédiaire, ne pas merger, ne pas publier, et ne pas toucher à Firebase.

## Poursuite longue session — propriété des buffers de paramètres
- Relecture de bout en bout de `FlexFuelObdParameterTransaction.execute` et de ses tests synthétiques GMLAN/UDS.
- Vérification du cycle mémoire : les valeurs fournies par l'appelant sont copiées avant transaction ; les copies temporaires, la sauvegarde intermédiaire, la seconde lecture et le readback sont effacés dans leurs blocs `finally`. La transaction ne doit pas effacer ni muter les tableaux appartenant à l'appelant.
- Test de non-régression ajouté : `transactionDoesNotWipeOrMutateCallerOwnedParameterBuffers`. Il vérifie après une transaction simulée réussie que la valeur originale et la valeur demandée restent inchangées chez l'appelant, tandis que la sauvegarde persistée contient la valeur originale.
- Commit : `e719d978b7e9f7a8bdbeab540313b8ca70327bec`.
- Les tests existants couvrent déjà les deux dialectes, refus sans consentement, valeurs hors liste, changement d'ECU avant sauvegarde/écriture/readback, changement de CVN après écriture, perte de session, client remplacé, acquittement incorrect et absence de retry. Les tests restent non exécutés jusqu'à la campagne groupée.

## Point de contrôle de fin de séquence
- Branche et PR #139 confirmées au même HEAD : `6432baa379ed3e225c527e75f1bad5f072bae73c`.
- PR ouverte, brouillon, `mergeable=false`, 3 134 commits en avance déclarés, 735 fichiers modifiés, 88 556 ajouts et 9 443 suppressions.
- Aucun workflow pull_request ni status check n'avait été observé au contrôle précédent ; aucun nouveau test/CI n'a été déclenché.
- Aucun changement de périmètre : 2.1.2 uniquement, pas de branche supplémentaire, pas de Firebase, pas de merge/release.


## Poursuite — refus des encodages de calibration avec perte
- Relecture du codec expérimental `E39FlexFuelCalibrationCodec` (OS 12648907 uniquement) et de ses tests. Le décodage expose des valeurs issues des octets observés ; l'encodage arrondissait auparavant toute valeur d'ingénierie finie et dans la plage vers le pas brut le plus proche. Cela pouvait transformer silencieusement une consigne non représentable en une autre valeur.
- Correction : l'encodage refuse désormais toute valeur dont la multiplication par l'échelle ne correspond pas à un entier brut dans une tolérance numérique étroite. Il ne quantifie plus implicitement la valeur demandée. Cette fonction reste un codec BIN hors ligne, pas une définition OEM ni une autorisation d'écriture ECU.
- Régressions ajoutées pour les valeurs non représentables : 90,1 Hz et 2,5 % sont refusés ; les valeurs exactes déjà documentées restent couvertes par les tests de round-trip.
- Commits :
  - `2a71fd64f976e4f8479893656f8c8f0e77ea4d3f` — refus de l'encodage avec perte.
  - `f32108439ac5fc9018a17170668163fcdd2b0064` — tests des valeurs non représentables.
- Tests ajoutés mais non exécutés conformément à la campagne groupée prévue ; aucune compilation ni validation physique effectuée.


## Revue des lectures physiques E39 — séparation des preuves
- Relecture croisée de `GmlanFlexFuelCandidateRead`, `E39CalibrationReadTrace`, `E39BootProgrammingTrace`, `GmlanReadOnlyIdentity` et des entrées correspondantes de `UdsClient`.
- Confirmé dans le code : l'acquisition exige deux passes VIN/OSID stables, limite les DID explorés à 20A3/4D04, n'enchaîne pas une requête après une réponse pending/malformée, et n'accepte les lectures mémoire qu'à partir des sept descripteurs de référence. Les réponses mémoire exigent le SID 0x63, l'écho exact des quatre octets d'adresse et la largeur attendue.
- La lecture boot 1A/C0 encadre l'acquisition lorsqu'un transport qualifié l'expose ; le numéro de programme ne vaut ni état boot actif ni autorisation de programmation. Les chemins de transfert 34/36 restent des traces passives : aucun paquet de programmation n'est construit.
- Vérification de cohérence : 20A3 est lu comme donnée brute à un octet ; sa projection vers l'intervalle de la variable runtime est une transformation observée dans le BIN, pas une fréquence FlexFuel mesurée. 4D04 reste une observation VAT distincte et absente de la table statique du BIN de référence.
- Aucun raccordement de transport physique supplémentaire n'a été démontré par les sources relues : les capacités `supportsE39CalibrationRead` et `supportsE39BootPartRead` restent conditionnées aux transports qui les implémentent. Les recherches de code GitHub sur la branche par défaut ne constituent pas une preuve d'absence sur la branche PR ; ne pas conclure que les transports sont inexistants sur cette seule base.
- Aucun DID FlexFuel OEM, service d'écriture E39 OS 12648907, loader ciblé, checksum complet ou procédure de récupération n'a été découvert dans ce lot. Pas de nouveau test lancé ; la qualification physique reste dans la campagne groupée.


## 2026-12-20 — Qualification des enveloppes de lecture E39 côté bridge Windows

- Relecture du raccordement physique existant : l'acquisition Android des candidats FlexFuel utilise une session UDS sélectionnée et bornée ; le bridge J2534 n'annonce les capacités E39 que sur le routage classique 11 bits 0x7E0 → 0x7E8 / protocole 33, et le serveur revalide VIN + OS 12648907 avant chaque lecture de fenêtre.
- Les fenêtres mémoire restent strictement limitées aux sept descripteurs de référence. Les réponses positives doivent reprendre le SID 0x63, l'adresse exacte sur quatre octets et la largeur exacte. Les NRC 0x78 sont des réponses en attente et ne sont pas assimilés à un refus terminal.
- Ajout de `pc-bridge/CamaroDiag.J2534Bridge/NativeE39ReadSelfTests.cs` : couverture des sept enveloppes autorisées, unicité des adresses, longueurs exactes, écho d'adresse, troncature/surplus, adresse et largeur hors liste, forme UDS ALFI générique refusée, NRC pending/terminal, et lecture d'identifiant boot 1A/C0.
- Intégration de ces contrôles à `BridgeSelfTests.Run()` afin qu'ils fassent partie de la campagne fonctionnelle groupée du bridge.
- Commits : `f7620f2` (tests E39), `1a15373` (raccordement au runner), `81c05b3` (correction du vecteur d'adresse hors liste).
- Non exécuté dans cette session : compilation .NET, runner du bridge, tests Kotlin et validation physique. Aucun échange ECU, aucune écriture et aucun flash effectués.
- Limite restante : la lecture des fenêtres E39 est toujours disponible uniquement lorsque le bridge Windows annonce la capacité correspondante sur la route 7E0/7E8 qualifiée. Les chemins ELM/STN ne sont pas promus à cette capacité ; les DID candidats restent des observations brutes sans sémantique FlexFuel qualifiée.

- Complément de contrôle : le test du numéro de programme boot compare maintenant explicitement la réponse décodée à la constante de référence `NativeE39BootPartRead.ReferencePart` (0x00C0C0DE), et non à une valeur de fixture indépendante. Commit : `7294791`.


## 2026-12-20 — Admission stricte des capacités E39 négociées avec le bridge

- Revue du handshake Android/Windows : le bridge annonce séparément les capacités de lecture mémoire E39 et d'identifiant boot ; Android ne les publie qu'après validation du canal TLS et des identifiants de route.
- Extraction de la règle d'admission dans `J2534BridgeProtocol.supportsE39ReferenceRead` : activation uniquement si le bridge renvoie le booléen JSON littéral `true`, sur CAN classique 11 bits, requête `0x7E0`, réponse `0x7E8`, protocole J2534 33.
- Les valeurs coercitives (`"true"`, `1`), le CAN 29 bits, les autres ID, les profils 34/63 et les capacités absentes sont explicitement refusés.
- Les deux capacités (fenêtres calibration et boot-part) utilisent désormais la même admission stricte. Cela évite toute divergence entre leurs règles de négociation.
- Test ajouté dans `J2534BridgeProtocolTest.e39ReadCapabilitiesRequireExactClassicEcmRouteAndLiteralTrue`.
- Commits : `0288f4a` (règle d'admission), `daab5e0` (tests).
- Non exécuté dans cette session : tests Kotlin, compilation .NET, campagne fonctionnelle groupée et validation physique. Aucun échange ECU ou aucune écriture effectués.

- Complément côté bridge Windows : extraction de `J2534Device.IsE39ReferenceReadRoute` et tests directs de la route physique annoncée par le serveur. Seul `7E0 → 7E8`, CAN 11 bits, protocole 33 est admis ; CAN 29 bits, mauvais identifiants et protocoles 34/63 sont refusés. Commits : `4e876ff` et `9557ed9`.


## 2026-12-20 — Traçabilité des échanges mémoire E39 dans l'audit FlexFuel

- Le rapport d'acquisition des sept fenêtres E39 conservait jusque-là le champ, le statut et la valeur brute, mais pas les octets de la requête/réponse effectivement classifiés. Cela rendait l'écran insuffisant pour auditer une réponse précise après acquisition.
- `GmlanFlexFuelCandidateRead.MemoryObservation` conserve désormais, pour chaque fenêtre, l'enveloppe TX exacte et la réponse RX hexadécimale, y compris les réponses NRC, pending et mal formées. Les tableaux RX temporaires continuent d'être effacés dans le `finally` après classification.
- `FlexFuelIdentityAuditPanel` affiche TX/RX sous chaque résultat mémoire, en plus de la valeur brute ou du NRC. Les libellés maintiennent explicitement que les valeurs sont brutes, que les échos d'adresse ne qualifient ni les paramètres ni les unités, et qu'aucune écriture n'est effectuée.
- Tests ajoutés : comparaison exacte des enveloppes de la première et de la dernière fenêtre, conservation TX/RX même en cas de réponse non résolue, et contrôle du raccordement d'affichage.
- Commits : `af01203` (rapport), `3aa784d` (UI), `5a81f9e` (tests diagnostic), `8d08877` (test de câblage UI).
- Non exécuté dans cette session : tests Kotlin/Gradle, compilation .NET, campagne fonctionnelle groupée et validation physique. Aucun échange ECU, aucune écriture ni flash effectués.


## 2026-12-20 — Vérification exhaustive des enveloppes mémoire E39

- Extension des tests de lecture mémoire pour vérifier les sept requêtes TX, dans l'ordre exact des descripteurs autorisés, et les sept réponses RX positives avec leurs largeurs respectives (1, 1, 1, 2, 2, 4, 4 octets).
- Ajout de cas de conservation RX pour un NRC terminal 0x31, une réponse pending 0x78 et un écho d'adresse erroné. Le NRC terminal est conservé et permet de poursuivre vers la fenêtre blanche suivante ; pending et écho incorrect arrêtent la séquence avant toute nouvelle requête.
- Les tests vérifient également que le rapport reste non autorisant et que le nombre d'échanges correspond au chemin attendu.
- Commits : `baaa65d` (sept enveloppes), `ce3d341` (pending/écho erroné), `6cc8b68` (qualification des statuts), `db4f97c` et `fdc1828` (NRC terminal isolé sur la première fenêtre).
- Non exécuté : tests Gradle/Kotlin, compilation bridge, campagne fonctionnelle groupée et validation physique. Les tests sont ajoutés au dépôt mais leur passage n'est pas revendiqué.


## 2026-12-20 — Traçabilité de l'identifiant boot E39

- Étendu `BootPartObservation` pour conserver la requête fixe `1A C0` et la réponse RX exacte, qu'elle soit positive, NRC, pending ou mal formée.
- L'écran d'audit affiche séparément les échanges avant et après les lectures candidates. Les deux réponses restent visibles lorsqu'elles divergent ; aucune interprétation n'en fait une preuve de mode boot actif ou une autorisation de programmation.
- Tests ajoutés sur les huit profils de réponse de la fixture (positif de référence, valeur différente, NRC terminal, pending, mauvais SID/echo, valeurs nulles et saturées), ainsi qu'un test de raccordement UI.
- Commits : `5d72e7f` (modèle/classification), `7f528f7` (interface), `263485e` et `a009569` (tests de traces boot), `22db237` (test UI).
- Non exécuté : tests Gradle/Kotlin, compilation bridge, campagne fonctionnelle groupée et validation physique.


## 2026-12-20 — Traçabilité des DID candidats E39 20A3 / 4D04

- `Observation` conserve désormais la requête UDS `22 DID-H DID-L` exacte et la réponse RX complète pour les deux candidats 20A3 et 4D04, y compris les NRC, pending et réponses mal formées.
- L'écran d'audit affiche TX/RX sous chaque résultat DID. Les buffers locaux de requête et de réponse sont effacés après classification ; seules les représentations hexadécimales destinées au rapport sont conservées.
- Tests ajoutés pour les enveloppes exactes `22 20 A3` et `22 4D 04`, les réponses positives/NRC, ainsi que pending, écho incorrect et réponse trop longue. Un test de raccordement vérifie l'affichage.
- Une assertion de test de statut pending/malformed issue du lot précédent a également été corrigée avant de poursuivre.
- Commits : `12b53ea` (correction assertion), `e835f64` (rapport), `1850663` (UI), `ec95561` et `0e422bb` (tests), `1c74048` (test UI).
- Non exécuté : tests Gradle/Kotlin, compilation .NET, campagne fonctionnelle groupée et validation physique. Aucune lecture véhicule, écriture ou programmation effectuée dans cette session.


- Revue statique supplémentaire : correction d'un séparateur de ligne échappé littéralement dans la déclaration `BootPartObservation`, introduit lors de l'ajout TX/RX boot. Commit correctif : `219e92b`. La compilation n'a toujours pas été exécutée ; cette correction ne vaut pas validation de build.


## 2026-12-20 — Durcissement de la conservation des réponses DID

- Suppression d'une copie intermédiaire du payload positif 0x62 : l'extraction hexadécimale de la donnée 20A3 se fait désormais directement depuis le buffer RX, lequel est effacé ensuite par le bloc `finally`.
- Ajout d'une fixture 4D04 positive à longueur non nulle variable. Le test vérifie la conservation exacte de `11 22 33` sans attribuer de largeur fixe, d'unité ou de sémantique FlexFuel au candidat VAT.
- Le rapport reste explicitement non autorisant (`parameterSemanticsVerified=false`, `permitsWriting=false`).
- Commits : `a306ba3` (suppression de la copie temporaire), `4cb38df` (test de réponse 4D04 positive).
- La correction syntaxique de `BootPartObservation` est également enregistrée au commit `219e92b`.
- Tests non exécutés ; pas de build ni de validation véhicule revendiqués.

## 2026-12-20 — Conservation des rapports E39 interrompus

- Défaut identifié dans `readSelectedFlexFuelVatCandidates` : une réponse pending ou mal formée provoquait bien le retrait de la connexion physique pour empêcher qu'une réponse tardive soit consommée par la télémétrie, mais l'exception générique supprimait le rapport partiel et ses preuves TX/RX.
- Ajout de `FlexFuelCandidateReadIncompleteException`, qui transporte le rapport borné déjà classifié après retrait de la connexion. La protection de transport n'est pas affaiblie : la reconnexion reste nécessaire et aucune nouvelle requête n'est émise sur la session ambiguë.
- `CalibrationViewModel.readFlexFuelVatCandidates` intercepte ce cas précis, conserve le rapport partiel dans `flexFuelVatRead` et maintient `flexFuelVatReadFailed=true`. Il ne transforme pas cette déconnexion de sécurité en diagnostic générique de panne de connexion.
- Test de raccordement ajouté : `unresolvedE39CandidateReadKeepsPartialEvidenceAfterRetiringTransport`. Il vérifie la déconnexion, le transport du rapport dans l'exception et sa conservation côté UI.
- Commits : `39d598b22c7d63ae472c54d127b40d99228f7b27` (exception et transport), `b570c412ce889374d9080be0bd21d1e5e07957e5` (conservation ViewModel), `d7c4ac0cbe79b288bcc5184a9a154403ce571e0e` (test).
- Tests et compilation non exécutés ; pas de validation physique. Aucun DID, service d'écriture ou capacité de programmation ajouté. Aucune modification Firebase.

- Complément UI : le panneau indique désormais explicitement qu'une réponse pending/mal formée a entraîné le retrait du transport pour sécurité et qu'une reconnexion est requise avant une nouvelle tentative. Test de libellé bilingue ajouté.
- Commits complémentaires : `daba170a69f4ba0ad0e9259d66813426a58643a0` (message UI), `0149407c7613a1a74e50d64bdd3f2eb65823f51a` (test).

## Complément — visibilité des preuves après déconnexion E39

- Défaut UI identifié après la conservation des rapports partiels : le rendu de `flexFuelVatRead` exigeait encore `vatReadAvailable`. La déconnexion de sécurité rend cette condition fausse et masquait le rapport pourtant conservé.
- Le bouton de lancement reste soumis à `canPin && vatReadAvailable`. En revanche, l'affichage d'une observation existante dépend maintenant du rapprochement physique et du VIN sélectionné, pas de l'état courant du transport. Une preuve n'est donc pas effacée/masquée par le retrait du transport, et ne peut pas être présentée pour un autre VIN.
- Test ajouté : `storedE39EvidenceRemainsVisibleAfterTransportDisconnect`.
- Commits : `1189d6a1cc2b5022f7dd9ca3d51d1feca04e0d7f` (rendu), `978cc2208f7d80b4445187beca412ca1f06827fe` (test).
- Tests et compilation toujours non exécutés ; cette correction est vérifiée par lecture des sources et ajout de test seulement.

## Complément — propagation de l'exception après retrait d'un transport

- Revue du cycle de vie des sessions ELM, STN et J2534 : le retrait volontaire de l'epoch au milieu du callback faisait ensuite échouer le contrôle d'epoch final des wrappers. Sans traitement dédié, cette erreur générique pouvait remplacer `FlexFuelCandidateReadIncompleteException` et faire perdre le rapport avant son arrivée au ViewModel.
- Les trois wrappers propagent maintenant explicitement l'exception typée après leur nettoyage/restauration applicable. Ils ne réutilisent pas l'ancienne session et ne neutralisent pas les contrôles d'epoch pour les résultats ordinaires.
- Test source/wiring ajouté : `typedE39PartialReportSurvivesEpochRetirementAcrossPhysicalTransports`, qui couvre ELM, STN et J2534 et vérifie que le retrait précède le transport du rapport.
- Commits : `27b1a6600d9dcf6cb2cb5e584c5525b272bf02e8` (propagation dans les trois wrappers), `595cb997d4dc6c148168e0cbcf065af99349d54f` (test).
- Tests et compilation non exécutés. Le comportement est corrigé au niveau source et couvert par un test ajouté, sans prétendre à une validation runtime/physique.

## Complément — propagation du rapport et horodatage d'acquisition

- Revue du chemin d'exception : le rapport typé doit traverser les wrappers ELM, STN et J2534 après retrait de l'epoch, sans être remplacé par une erreur générique de session périmée. Le test de raccordement couvre explicitement les trois wrappers.
- La preuve E39 conservée est désormais horodatée à sa création (`capturedAtEpochMillis`) et cet horodatage est rendu dans le panneau. Cela distingue une observation historique d'une nouvelle lecture, notamment après reconnexion au même VIN ; le VIN/OSID et les trames brutes restent les éléments techniques de corrélation.
- Tests ajoutés : propagation typée sur les trois transports, horodatage explicite du modèle, affichage de l'heure d'acquisition.
- Commits : `27b1a6600d9dcf6cb2cb5e584c5525b272bf02e8`, `595cb997d4dc6c148168e0cbcf065af99349d54f`, `1ff1fd8c1764c394d61c74c2d2743cca5b3ca750`, `2b64c99b6ae505e3e3b27f0b8e80dec9df025695`, `9f29b746c9fe44fb6818ab789fa0609528ccd0ef`, `e3b0f1390c88a33824097b72f0d67c90df36f790`.
- Tests et compilation non exécutés ; horodatage et affichage vérifiés au niveau source uniquement. Aucune lecture véhicule réelle ni écriture ECU réalisée.

## Complément — provenance de la route physique E39

- Chaque rapport E39 inclut désormais l'horodatage d'acquisition et la route réellement utilisée par ce parcours borné : requête CAN `0x7E0`, réponse ECM `0x7E8`, profil protocole `33`. Ces valeurs sont injectées depuis les arguments du chemin physique effectivement exécuté, pas déduites du VIN ni du BIN.
- Le panneau affiche l'heure locale d'acquisition et la route CAN/protocole à côté du VIN/OSID et des trames TX/RX. Les rapports partiels après déconnexion conservent ces métadonnées.
- Tests ajoutés/étendus : `reportRetainsExplicitAcquisitionTimestamp` vérifie l'horodatage et les trois champs de route ; le test UI vérifie l'affichage des champs.
- Commits : `993015352c118b96a30007fff5733bae4bee6508` (modèle), `dc50380334500384888f9aa3b236e36e5b6f713e` (liaison route réelle), `ef7925bed2bb5f114027640f13286d3150ccedc8` (UI), `d34c5e6174dd31d2c8d03338ab9ab8713ceb6296` (test modèle), `2becb21dedaa6dcf7d7da61208a2846ca8986464` (test UI).
- Compilation et tests non exécutés ; pas de validation sur véhicule. La route est celle déjà imposée par la fonction (`7E0/7E8/33`) et aucune autre adresse/protocole n'a été activée.

## Complément — preuve historique indépendante de l'état de connexion

- Revue du garde UI : `physicalMatch` dépend de l'identité physique actuellement chargée. Même si la connexion était retirée correctement, l'effacement ultérieur de cette identité courante pouvait masquer une preuve déjà acquise.
- L'affichage du rapport conservé est désormais limité par son VIN propre (`report.vin == selected`) et non par l'état courant de la connexion ou de l'identification. Le bouton de nouvelle lecture reste, lui, soumis à `canPin && vatReadAvailable`.
- Le panneau marque explicitement l'entrée comme preuve historique et affiche le VIN et l'OSID associés. Un rapport d'un autre VIN ne s'affiche pas.
- Test ajouté : `storedE39EvidenceRemainsVisibleAfterTransportDisconnect` vérifie le nouveau critère VIN, l'absence de dépendance à `physicalMatch` et les libellés historiques français/anglais.
- Commits : `14cb4b5006c9b24b604e9ec72103a6bff0e79610` (UI), `88eed61774b8725c75f713680d9cd2a95f5ba5fb` (test).
- Tests et compilation non exécutés ; pas de validation véhicule. Aucune permission d'écriture n'est créée par cette preuve.

## Complément — conservation des observations si la vérification finale d'identité échoue

- Défaut identifié dans `GmlanFlexFuelCandidateRead.acquire` : après acquisition des DID et des éventuelles fenêtres mémoire, l'échec de la seconde vérification VIN/OSID levait une exception et faisait perdre toutes les observations déjà obtenues.
- Le modèle distingue maintenant `FinalIdentityStatus.MATCHED` et `UNCONFIRMED`. Si la dernière lecture stable d'identité échoue ou ne concorde pas, les observations antérieures sont conservées dans un rapport partiel (`finalIdentityMatched=false`, `stoppedOnUnresolvedResponse=true`). L'annulation coroutine reste propagée normalement ; aucune lecture supplémentaire ni écriture n'est tentée.
- Le gestionnaire existant traite ce rapport comme incomplet, retire la connexion concernée pour sécurité et transmet le rapport typé à l'interface. L'écran explique que le VIN/OSID final n'a pas pu être relu ou a changé.
- Fixture existante `changedFinalVin` réutilisée : le test vérifie désormais la conservation des deux DID et le statut non confirmé au lieu d'attendre la perte du rapport. Test UI ajouté pour le message explicite.
- Commits : `e3ef316cf0170259a44be34cf52a01f2cd480864` (modèle/acquisition), `02d8fbc08651ed0421f3fd745238418c0ba2f6de` (fixture), `7493f8975adc52abcbcd6f56a28e1c9fcff163b7` (UI), `5d57eb6af6b4aa977534d0567c5b9a039a7c6abd` (compte de trames fixture), `975f87eec0abbc3ea208287dbe5bd4ceb3f25ac3` (test UI).
- Tests et compilation non exécutés. Aucun essai physique ; aucune capacité d'écriture ou d'activation ajoutée.


## Contrôle de reprise GitHub — 20/12/2026, 21:56 (heure locale)

- HEAD réel de `chore/unified-ci` confirmé par la référence Git : `fa1c0115790de42ad10c47e3d0757cc5551362e1`.
- PR #139 : ouverte, brouillon, non fusionnée ; HEAD PR identique à la référence de branche. Le statut GitHub renvoie `pending` avec zéro status check, ce qui ne constitue pas une validation.
- Le commit `39d598b22c7d63ae472c54d127b40d99228f7b27` existe et est ancêtre du HEAD actuel ; la comparaison de ces deux commits montre 32 commits supplémentaires sur la branche. Les correctifs de conservation des rapports partiels ne sont donc pas perdus.
- Relecture croisée de `GmlanFlexFuelCandidateRead.kt`, `UdsClient.kt`, `BluetoothObdManager.kt`, `CalibrationViewModel.kt`, `FlexFuelIdentityAuditPanel.kt` et du test `GmlanFlexFuelCandidateReadTest.kt` :
  - le rapport d'acquisition reçoit l'horodatage à sa construction ;
  - la route `0x7E0 → 0x7E8 / protocole 33` est attachée au rapport par le chemin physique sélectionné dans `readSelectedFlexFuelVatCandidates`, y compris au rapport partiel retourné ;
  - le ViewModel conserve l'exception typée après retrait de la session ; l'interface affiche la preuve historique seulement pour le VIN sélectionné ;
  - aucune sémantique FlexFuel ni permission d'écriture n'est déduite des observations 20A3/4D04 ou des fenêtres mémoire.
- Point de vigilance majeur avant fusion : la comparaison `main...chore/unified-ci` renvoie 3 214 commits en avance, zéro en retard ; l'API de comparaison ne rapporte que 300 fichiers. Les métadonnées PR indiquent 737 fichiers modifiés. Ce delta très large ne peut pas être assimilé au seul chantier FlexFuel et doit être réconcilié intégralement avant merge/release.
- Aucun code produit modifié dans ce contrôle ; aucune compilation, test Kotlin, CI ou validation physique exécutée. Aucun merge, release ou changement Firebase.


## Revue complémentaire du périmètre PR #139 — 20/12/2026

### Inventaire exhaustif du diff PR
- Pagination de l'API GitHub effectuée sur les huit pages du diff : 737 chemins distincts récupérés, sans doublon.
- Statuts : 582 ajouts et 155 modifications.
- Répartition par racine : `.github` 6 ; `AGENTS.md` 1 ; `app` 243 ; `communication` 55 ; `connectors` 40 ; `control` 9 ; `core` 2 ; `diagnostic` 71 ; `docs` 50 ; `functions` 5 ; `knowledge` 192 ; `mileageaudit` 2 ; `pc-bridge` 46 ; `tools` 15.
- Cela confirme que le delta n'est pas limité à FlexFuel : il englobe l'application, les transports, la base de connaissances, les fonctions serveur, les outils de laboratoire et le bridge Windows. La PR doit donc être traitée comme une livraison intégrée complète, pas comme un petit correctif isolé.

### Revue des workflows de validation et de release
- `.github/workflows/pr-unit-tests.yml` orchestre les tests Android unitaires, la couverture FR/EN, lint, compilation APK Debug, tests instrumentés Android API 29 à 36 et build/self-tests du bridge Windows. Les tests unitaires sont marqués `continue-on-error` uniquement pour permettre les diagnostics suivants ; une étape finale fait échouer le job si leur résultat n'est pas positif.
- Le workflow comporte aussi un contrôle de frontière lecture seule PR95 et un contrôle de l'absence de recherche en clair dans `knowledge/research/`.
- `.github/workflows/release-apk.yml` n'autorise la publication que depuis `main`, appelle le workflow de validation groupée, effectue un préflight .NET Release, construit l'APK signé, vérifie signature/version/SHA-256 et prépare les paquets Linux multi-architecture avant publication.
- Le workflow release n'a pas été déclenché. Aucune clé de signature, aucun secret de build, aucun déploiement n'a été utilisé.
- Le contrôle de release est cohérent avec le principe d'une campagne groupée à déclenchement unique ; aucun test individuel n'a été lancé pendant cette revue.

### Conclusion et suite
- Le diff PR complet est désormais inventorié. Les 3 214 commits d'avance correspondent à un historique de branche très long, tandis que le diff de contenu représente 737 fichiers. L'API de comparaison est tronquée à 300 entrées, d'où la pagination du endpoint PR pour obtenir l'inventaire complet.
- Il reste à faire la revue ciblée des changements sensibles (notamment limites Firebase/licences, permissions CI, knowledge/community, transports et fichiers de release) et à comparer les comportements essentiels à la version main.
- Aucun changement applicatif effectué dans ce lot ; aucun test, build, merge, release ou déploiement exécuté.


## Vérification de la frontière Firebase — 20/12/2026

Inspection ciblée des clients Knowledge/community, de l'administration des comptes, des tests Firebase et des fonctions serveur :
- `AccountLicensePanel` appelle les fonctions d'administration de comptes et la réinitialisation de mot de passe Auth.
- `license-status.js` limite explicitement les documents Firestore à `licenses/{firebaseUid}`.
- `account-admin.js` effectue les lectures de diagnostic uniquement dans la collection `licenses` et les écritures de licence dans cette même collection.
- `CommunityContributionClient` utilise toutefois `FirebaseAuth.getInstance().currentUser` pour identifier et authentifier l'auteur avant l'envoi vers son service communautaire ; il n'utilise pas Firestore ni une fonction Firebase communautaire.
- `RemoteKnowledgeStore` et `PrivateKnowledgeStore` vérifient également le compte via Firebase Auth, mais ne lisent/écrivent pas Firestore.
- `KnowledgeSyncClient` n'expose pas de référence Firebase dans le fichier inspecté ; les flux de synchronisation sont séparés des fonctions de licence.
- `FirebaseTestsScreen` reste un outil de diagnostic explicite, non un appel automatique à l'ouverture du panneau de licence.

### Point de conformité à arbitrer avant release
La frontière Firestore semble rester limitée aux licences. En revanche, Firebase Authentication est aussi réutilisé comme identité de compte pour les fonctions communautaires et les stores Knowledge. Cela ne touche pas la base Firestore des licences, mais dépasse une interprétation stricte de « Firebase uniquement pour la gestion des licences ». Aucun changement n'a été apporté à ce comportement : le retirer ou remplacer l'identité communautaire serait une décision d'architecture et doit être demandé explicitement. Firebase n'a été ni déployé ni modifié.


## Correction CAN — erreurs de stockage runtime de l'archive — 20/12/2026

### Défaut trouvé
La politique d'intégrité de l'archive CAN interceptait les `IOException`, mais pas les exceptions runtime pouvant être levées par le writer (par exemple une révocation d'accès au stockage). À la fermeture, une exception runtime pouvait interrompre `close()` avant que `failed` soit positionné ; comme `closed` avait déjà été positionné, `isComplete` pouvait alors rester vrai à tort. Cela risquait de laisser exporter une archive incomplète comme si elle était complète.

### Correction appliquée
- `CanCaptureArchiveWriteException` conserve désormais toute cause `Throwable`, pas seulement `IOException`.
- `append` et `flush` marquent aussi définitivement l'archive en échec lorsqu'un writer lève une `RuntimeException`.
- `close` intercepte les erreurs IO et runtime de flush/close, tente toujours de libérer le writer, conserve les erreurs secondaires comme causes supprimées, puis marque l'archive incomplète.
- Ces erreurs restent classées comme erreurs locales de capture, jamais comme déconnexion de l'adaptateur.

### Tests ajoutés
- Écriture interrompue par `SecurityException` : archive marquée failed, non complète et sans faux signal de perte transport.
- Fermeture interrompue par `SecurityException` : fermeture tentée une fois, archive marquée failed/non complète et sans faux signal de perte transport.
- Les tests existants couvrent toujours les erreurs IOException, flush, close, doubles erreurs et grandes captures fragmentées.

### Commits
- `42496e1` — type de cause élargi pour l'erreur d'archive.
- `1e5df43` — échec fermé pour les erreurs runtime du writer.
- `9c5d05e` — tests runtime d'écriture et fermeture.
- Journal actualisé dans le commit suivant.

Aucune compilation ni exécution de tests n'a été effectuée dans ce lot. La correction est statiquement relue dans les trois fichiers ; la validation automatisée reste réservée à la campagne groupée Debug. Aucun essai véhicule, écriture ECU, merge, release ou modification Firebase.


## Intégrité du journal chronologique CAN — erreurs runtime de stockage — 20/12/2026

### Défaut trouvé
Le journal chronologique TX/RX/SYSTEM (`CanConsoleEventJournalWriter`) ne traitait que les `IOException`. Le writer de capture RAW venait d'être durci pour les exceptions runtime, mais le journal associé conservait une faiblesse analogue : une exception runtime pendant append/flush/close pouvait échapper à la classification de stockage et, à la fermeture, empêcher la libération propre du writer ou l'invalidation explicite de l'archive.

### Correction appliquée
- `writeOrFail` marque désormais le journal comme définitivement incomplet et convertit les erreurs IO et runtime en `CanCaptureArchiveWriteException`.
- `close` conserve une cause `Throwable`, intercepte les erreurs IO/runtime de flush et close, tente la fermeture même si le flush échoue, et conserve l'erreur secondaire en cause supprimée.
- Les erreurs du stockage local restent distinctes des pertes de liaison véhicule/adaptateur.
- Le compteur d'événements n'est incrémenté qu'après une écriture d'événement réussie.

### Tests ajoutés
- Erreur runtime pendant append : compteur inchangé, journal invalidé, pas de fausse déconnexion.
- Erreurs runtime simultanées pendant flush et close : deux causes conservées, fermeture tentée une fois, journal incomplet.
- Pour le writer RAW, test runtime flush : pas de nouvelle écriture après échec, fermeture tentée, archive non exportable.

### Commits
- `7ac5201` — test d'échec runtime du flush RAW.
- `f3f70b0` — durcissement du journal chronologique.
- `794d6f0` — tests runtime du journal chronologique.
- Journal actualisé dans le commit suivant.

### Limites de validation
Les modifications et les tests ont été relus dans les fichiers GitHub. La compilation et l'exécution des tests ne sont pas déclarées : elles restent à effectuer dans la campagne groupée Debug. Aucun essai physique, écriture ECU, merge, release ou changement Firebase.


## Conservation du texte brut CAN — encodage de l'archive — 20/12/2026

### Défaut trouvé
Le fichier de capture était ouvert avec `US_ASCII`. Or le writer reçoit des chaînes déjà décodées par le transport : tout caractère hors ASCII pouvait être remplacé par `?` à l'archivage. Les trames hexadécimales classiques sont ASCII, mais les diagnostics ou messages texte renvoyés par certains adaptateurs ne le sont pas nécessairement. L'archive ne pouvait donc pas garantir la conservation exacte du texte fourni au writer.

### Correction appliquée
- L'archive RAW est maintenant écrite en UTF-8 dans `CanConsoleViewModel`.
- Test de round-trip avec texte non ASCII, CRLF et trame CAN : le contenu relu doit être identique caractère pour caractère.
- Le framing/parsing CAN reste inchangé ; cette modification ne transforme pas les messages texte en trames CAN et ne modifie aucune donnée ECU.

### Commits
- `fdeef8d` — passage de l'archive RAW en UTF-8.
- `4b37e16` — test de conservation UTF-8.
- Journal actualisé dans le commit suivant.

### Validation
Lecture statique des fichiers modifiés uniquement ; test non exécuté. Aucun essai physique, écriture ECU, merge, release ou changement Firebase.


## Revue complémentaire export CAN — clôture de session — 20/12/2026

### Chemins relus
- `CanConsoleViewModel.exportCanCapture` : snapshot compte/véhicule/session, journal et archive RAW, vérification avant publication, export complet obligatoire lorsque `captureArchiveRequired` est vrai.
- `CamaroDiagExportStorage.writeNamed` : écriture vers fichier temporaire, fermeture, empreinte SHA-256, relecture indépendante, comparaison octet par octet, contrôle `beforePublish`, renommage final uniquement après vérification ; suppression du temporaire si la publication échoue.
- `CanConsoleRawArchiveIntegrity` : taille et SHA-256 du fichier capturé, revalidation à la fin de la préparation.
- `CanConsoleEventJournalStore` : génération, nombre d'événements, taille et empreinte ; les mutations concurrentes invalident le snapshot.
- `CanConsoleStreamFramer` : conservation des lignes complètes, abandon des lignes surdimensionnées sans fabriquer de trame plausible.

### Conclusion
Aucun défaut supplémentaire démontré dans le contrôle de publication de l'export lors de cette lecture. La validation des octets est faite sur le document temporaire réel avant renommage ; l'export ne se contente pas du retour d'écriture du fournisseur Android. Les exports sont annulés si le compte, véhicule, contexte console, journal ou archive change pendant le travail.

### Lot de corrections ajouté à cette session
- RAW archive : erreurs runtime append/flush/close.
- Journal chronologique TX/RX/SYSTEM : erreurs runtime append/flush/close.
- Encodage UTF-8 de l'archive RAW pour ne pas remplacer le texte adaptateur non ASCII.
- Tests ciblés ajoutés pour ces cas.

### Commits de la session
- `42496e1`, `1e5df43`, `9c5d05e`, `4b67435`
- `7ac5201`, `f3f70b0`, `794d6f0`, `87f24f7`
- `fdeef8d`, `4b37e16`, `6b845f9`

### Statut
Lecture statique seulement. Aucun test/build exécuté. Aucune validation physique. PR #139 reste draft et non mergée ; aucun APK ou paquet Linux publié ; aucun changement Firebase.


## Revue sécurité publication Knowledge et intake privé — 20/12/2026

### Workflows examinés
- `.github/workflows/knowledge-publisher.yml` : déclencheurs planifié, manuel et repository_dispatch ; exécution conditionnée à `refs/heads/main`, permissions GitHub `contents: read`, checkout sans credentials persistants. Les secrets de publication sont injectés uniquement dans l'étape qui exécute le publisher.
- `.github/workflows/knowledge-corpus-encryption.yml` : exécution main-only ; lot chiffré contrôlé par tag SHA-256, taille, signature de format et contenu de l'archive ; le snapshot chiffré est téléchargé à nouveau et comparé octet par octet avant mise à jour du pointeur CORPUS.json. Nettoyage du répertoire temporaire prévu en `always()`.
- `.github/workflows/private-intake-validation.yml` : validation déclenchée sur la branche de développement et permissions limitées à `contents: read` ; aucun secret de publication injecté dans ce workflow.
- `.github/workflows/research-plaintext-guard.yml` : garde explicite contre le suivi Git de `knowledge/research/` en clair.

### Modules examinés
- `knowledge/network/run-publication.cjs` : validation de la configuration, séparation des clés de chiffrement du contenu et de la file, dérivation de la clé publique de signature, effacement des buffers de clés dans `finally`, erreurs de publication non détaillées dans les logs.
- `knowledge/network/corpus-intake.cjs` : chiffrement X25519/AES-256-GCM avant envoi ; effacement des buffers en clair et des clés dérivées ; validation des chemins, tailles, collisions de noms normalisés et intégrité du snapshot restauré avant publication.
- `knowledge/network/github-publication-queue.cjs` et `github-package-store.cjs` : changements de file et remplacement du paquet sérialisés par CAS sur la même référence Git ; les arrivées concurrentes sont conservées et les états de publication sont atomiques avec les reçus.
- `knowledge/network/private-research-intake.cjs` : intake local privé hors dépôt Git, répertoires et fichiers contrôlés, refus des liens symboliques et fichiers à liens multiples, limites de taille, reçus d'examen distincts des propositions brutes.
- `knowledge/network/table-review-attestation.cjs` : attestations documentaires signées Ed25519 vérifiées contre une liste de clés publiques approuvées, distinctes de la clé de signature de release.

### Résultat de la revue
Aucun défaut exploitable démontré dans les chemins examinés lors de cette lecture statique. La séparation entre intake privé, file chiffrée, validation de revue et publication du corpus est cohérente dans les fichiers inspectés. Ce résultat ne vaut ni audit cryptographique indépendant ni validation de production ; les workflows n'ont pas été déclenchés et aucun secret n'a été lu ou utilisé.

### Point de statut PR
L'API GitHub retourne toujours `state=open`, `draft=true` et `merged_at=null` pour la PR #139. Le champ `merge_commit_sha` renseigné n'est donc pas interprété comme une fusion effective. HEAD de la branche au moment de la revue : `051147d638b405473c414334871259a901b93b6b`.

### Validation et limites
Revue statique uniquement. Aucun test, build ou workflow exécuté ; aucune donnée privée traitée ; aucune écriture ECU, aucun merge/release, aucun changement Firebase. La prochaine étape reste la revue des autres surfaces sensibles de la PR et les corrections démontrées avant la campagne CI groupée.


## Correction du mécanisme de reprise de release — 20/12/2026

### Défaut démontré à la lecture du workflow
Dans `.github/workflows/release-apk.yml`, le calcul de version refusait tout tag déjà existant. Or le workflow crée le tag après la construction de tous les composants, puis crée/téléverse la release brouillon et ne la publie qu'après vérification des assets. Si une étape échouait après la création du tag, une relance avec la même version recalculait le patch suivant à partir du tag existant et rejetait la version attendue : la reprise du même lot était impossible.

### Correction appliquée
- Le workflow accepte maintenant une version demandée uniquement si elle correspond strictement au préfixe MAJOR.MINOR défini dans `version.properties` et à un numéro de patch décimal canonique.
- Si le tag demandé existe déjà, la reprise est autorisée seulement si ce tag pointe exactement sur le commit courant.
- Si une release GitHub existe déjà pour ce tag, elle doit impérativement être encore en brouillon. Une release publiée reste immuable et est refusée.
- Si le tag existe mais que la release n'a pas encore été créée, le workflow autorise la reprise du même commit ; les étapes ultérieures peuvent créer la release brouillon.
- L'état de la release est interrogé avec le jeton du workflow ; toute erreur API autre qu'une réponse 404 est bloquante (fail closed).
- Le chemin normal sans tag existant conserve le calcul du prochain patch et exige toujours l'égalité avec la version explicitement demandée.

### Fichier et commits
- `.github/workflows/release-apk.yml`.
- `cce2554` — première correction de reprise idempotente.
- `83801a8` — refus si l'état de release ne peut pas être vérifié.
- `a478cb5` — fourniture du jeton GitHub au contrôle de brouillon.
- `284d5c0` — parsing strict de la version demandée.

### Validation et limites
Lecture statique du workflow après modification et vérification que le HEAD de la PR #139 correspond au commit final. Aucun workflow GitHub Actions déclenché, aucun tag créé, aucune release publiée, aucun secret consulté, aucun build/test exécuté. La reprise n'est donc pas encore éprouvée en exécution réelle.


## Revue cohérence des versions et paquets de release — 20/12/2026

### Fichiers examinés
- `version.properties`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`.
- `.github/workflows/release-apk.yml` (calcul version, APK, Windows, Linux, connecteur, assemblage des assets).
- `pc-bridge/CamaroDiag.J2534Bridge/CamaroDiag.J2534Bridge.csproj` et `pc-bridge/installer/CamaroDiag.J2534Bridge.iss`.
- `connectors/host/linux-native/Makefile` et `connectors/host/linux-native/packaging/build-deb.sh`.
- `connectors/IMPORT_MANIFEST.json`.

### Cohérence constatée
- `version.properties` est la source commune du préfixe Android/release : `VERSION_PREFIX=2.1`, `VERSION_CODE_BASE=68`. Gradle dérive `versionName=2.1.<patch>` et `versionCode=68+patch`.
- Le workflow de release dérive les mêmes valeurs du fichier, puis injecte le patch dans la construction APK et la version complète dans les paquets Debian.
- Les paquets Debian sont construits depuis le checkout du SHA de release ; le script `build-deb.sh` consomme `CAMARODIAG_PACKAGE_VERSION`, valide le format MAJOR.MINOR.PATCH, inscrit la version dans le control Debian et échoue si le paquet de sortie existe déjà.
- Les installateurs Windows publient le projet .NET avec `Version`, `AssemblyVersion` et `FileVersion` dérivées de la version release ; Inno Setup reçoit explicitement `/DAppVersion` avec cette même version.
- Les images du connecteur embarquent l'identité de release CamaroDiag, tandis que `FIRMWARE_VERSION=0.1.0` reste une version indépendante du firmware de banc. Les fichiers BUILD-INFO indiquent explicitement validation host/build uniquement et interdisent l'usage véhicule pour ces images prototypes.
- Les assets attendus par l'assemblage final sont explicitement listés et les paquets Linux sont contrôlés par architecture et version avant staging.

### Réserves relevées, sans défaut de release démontré
- Le projet .NET conserve des valeurs de secours historiques (`1.6.6`) et le script Inno Setup une valeur de secours (`1.0.0`) pour une compilation manuelle sans paramètres. Le workflow de release les surcharge tous deux explicitement avec la version calculée ; aucune divergence dans le chemin de release décrit n'est démontrée. Une compilation manuelle hors workflow peut toutefois afficher une version différente.
- Le script Debian conserve `0.1.0` comme valeur par défaut hors environnement de release ; le workflow injecte et vérifie la version exacte avant de conserver l'artefact.
- Cette revue confirme la cohérence statique des paramètres et contrôles, pas le contenu réel des exécutables finaux : aucun build, inspection d'artefact ou workflow n'a été exécuté.

### Conclusion
Aucun défaut concret de cohérence de version ou de sélection de source n'a été démontré dans le chemin de release inspecté. Les versions de secours historiques sont neutralisées dans le workflow de release par des overrides explicites. Aucune modification du packaging n'est justifiée à ce stade.

### Validation et limites
Revue statique uniquement. Aucun build/test/workflow lancé ; aucun secret consulté ; aucun tag, asset ou release créé ; aucune fusion ; aucun changement Firebase. PR #139 reste à valider en campagne groupée avant toute fusion.


## Revue du contenu réel des paquets Linux et des installateurs Windows — 20/12/2026

### Fichiers examinés
- `connectors/host/linux-native/packaging/build-deb.sh`, `Makefile`, `packaging/camarodiag-j1979.desktop`, `README.md`.
- `pc-bridge/installer/CamaroDiag.J2534Bridge.iss`, `pc-bridge/CamaroDiag.J2534Bridge/CamaroDiag.J2534Bridge.csproj`, `Knowledge-LICENSES.txt`.
- Étapes Linux/Windows et liste d'assets de `.github/workflows/release-apk.yml`.
- `connectors/IMPORT_MANIFEST.json`.

### Contrôles statiques
- Inno Setup installe récursivement le dossier de publication .NET ; le workflow publie en self-contained pour win-x64 et win-x86, vérifie les bibliothèques de chiffrement/compression et notices de licences, puis exécute les self-tests de l'exécutable publié avant compilation de l'installateur.
- L'installation Windows est par utilisateur (`PrivilegesRequired=lowest`), séparée par canal et architecture, désinstallable, et n'exécute pas de script de programmation ECU à l'installation.
- Le paquet Debian est assemblé depuis les binaires produits dans le conteneur ciblé ; dépendances partagées calculées par `dpkg-shlibdeps`, chemins de commandes et lanceur GUI déclarés, version/architecture contrôlées dans le workflow. Le paquet graphique embarque le CLI et Qt, et remplace le paquet CLI autonome car ils partagent les mêmes chemins d'installation.
- Le workflow extrait le paquet graphique et vérifie l'exécutabilité du CLI/GUI, le fichier .desktop et l'absence de répertoire Knowledge externe ; il exige exactement un paquet Debian par architecture et vérifie l'asset final.
- Les images du connecteur restent signalées comme prototypes de banc dans leurs métadonnées de build ; elles ne sont pas promues en firmware qualifié véhicule.

### Défaut documentaire corrigé
Le README Linux disait encore qu'aucun paquet .deb précompilé n'était livré et que l'interface graphique n'était pas encore portée. Ces phrases étaient devenues fausses par rapport au workflow de release, qui construit un paquet Debian graphique et le publie comme asset obligatoire. Le README a été corrigé pour décrire séparément le paquet CLI local et le paquet GUI de release, leur conflit de chemins et la portée SAE J1979 encore partielle.
- Fichier : `connectors/host/linux-native/README.md`.
- Commit : `e5e8ea3d874b9a92b5c2bf712d38b76f223f2f7c`.

### Réserves
- La revue des scripts et listes de fichiers ne remplace pas l'inspection d'installations réelles : aucun installateur Windows n'a été exécuté, aucun .deb n'a été construit/extrait dans cette session et aucun workflow n'a été déclenché.
- Le manifeste `connectors/IMPORT_MANIFEST.json` documente le snapshot d'origine et les chemins intégrés ; il ne constitue pas à lui seul une attestation cryptographique de provenance de chaque fichier après évolutions ultérieures.
- La portée fonctionnelle Linux reste partielle, comme indiqué dans le README corrigé ; aucune capacité de communication ECU non démontrée n'est revendiquée.

### Statut
Revue statique et correction documentaire seulement. Aucun test/build, aucun secret consulté, aucun firmware flashé, aucune écriture ECU, aucun changement Firebase, aucun merge/release/tag. La campagne groupée de validation reste nécessaire.


## 2026-12-21 — Unification stricte de la version produit

### Règle rappelée et appliquée
- Règle projet : tous les logiciels CamaroDiag distribués portent le même numéro de version produit. La source centrale reste `version.properties` (état de la branche : `2.1.2`, patch 2).
- La version du firmware CamaroDiagConnectors reste séparée : elle identifie le firmware matériel/protocole et ne doit pas être confondue avec la version des logiciels hôtes.
- Les versions de dépendances, schémas de données, protocoles et backend non distribué ne sont pas des versions de logiciel produit.

### Modifications effectuées
- `Directory.Build.props` : lecture de `version.properties` pour tous les projets .NET SDK et validation bloquante si Version, AssemblyVersion ou FileVersion divergent de la version centrale.
- `app/build.gradle.kts` : la version Android reste issue de `version.properties`; un override Gradle de patch différent est désormais refusé.
- `pc-bridge/CamaroDiag.J2534Bridge.csproj` : suppression des anciennes versions locales ; la version .NET vient du fichier central.
- `pc-bridge/installer/CamaroDiag.J2534Bridge.iss` : la version doit être fournie explicitement ; les workflows PR et release la calculent depuis la source centrale au lieu d'utiliser 0.0.0 ou une valeur par défaut historique.
- `connectors/host/linux-native/Makefile` : version lue depuis la racine du dépôt et injectée dans les compilations CLI et GUI ; échec si la version centrale est absente/invalide.
- CLI Linux : ajout de `--version` / `-V`, affichant la version produit compilée.
- GUI Linux : même commande de version et métadonnée d'application identique.
- `packaging/build-deb.sh` : version locale calculée depuis `version.properties`; un override d'environnement différent est refusé. Le workflow Linux copie aussi le fichier central dans son espace de compilation Docker et vérifie que CLI, GUI et paquet Debian ont la même version.
- Workflow Windows release : vérification de la FileVersion du binaire publié par rapport à la version produit.
- README Linux : exemples d'installation et de mise à jour corrigés pour refléter la version unifiée.

### Contrôles effectués
- Relecture des fichiers modifiés après écriture GitHub.
- Contrôle statique : Android, projets .NET, installateur Windows, CLI/GUI Linux et paquets Debian pointent maintenant vers la même source/version ; les anciens marqueurs de versions logicielles locales ne sont plus utilisés dans les chemins de build ciblés.
- Les builds, tests unitaires, installateurs et paquets n'ont PAS été exécutés dans cette session. Les vérifications d'exécution restent regroupées dans la campagne de validation release.
- Aucun merge, tag ou release effectué. PR #139 reste ouverte en draft sur `chore/unified-ci`.

### Commits principaux
- `775d2769` — validation stricte version .NET.
- `70cf7b09` — refus de divergence version Android.
- `4387c582` — version Debian canonique et contrôle d'override.
- `adbb5d86` / `4387c582` — injection de version Linux CLI/GUI.
- `6fc7e5ff` / `b1e4797e` — commande de version CLI.
- `91e62888` — métadonnée et commande de version GUI.
- `ea07f5ee` — installateurs de PR Windows sur la version centrale.
- `b0fa1d23` — contrôle version binaire Windows en release.
- `415c09d3` — contrôle version CLI/GUI Linux et copie du fichier central dans Docker.
- Dernière correction Makefile : normalisation CRLF en cours de vérification statique.

### Suite
- Terminer la revue des autres exécutables/outils réellement distribués afin de confirmer qu'aucun autre composant hôte ne conserve un numéro indépendant.
- Lancer uniquement la campagne groupée de validation lorsque le lot 2.1.2 est prêt ; ne pas merger ni publier avant fermeture des critères.


### Addendum de contrôle — 21 décembre 2026
- Correction des expressions Make/PowerShell de validation de version (échappement des points et du séparateur de ligne).
- Le Makefile injecte désormais la macro de version dans toutes les règles de compilation concernées, y compris les objets de la GUI.
- Le script Debian lit les métadonnées centrales et refuse explicitement une variable `CAMARODIAG_PACKAGE_VERSION` divergente.
- Le workflow PR Windows lit la version centrale ; suppression du numéro artificiel `0.0.0`.
- Vérification statique finale des chemins Linux, Windows, Android et des workflows. Toujours aucun build/test exécuté localement ou sur Actions par cette session.
