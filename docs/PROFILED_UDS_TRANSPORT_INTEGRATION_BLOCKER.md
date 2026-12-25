# Blocage d’intégration — sessions UDS profilées sur transport Android

Date : 2026-12-25  
Périmètre : CamaroDiag 2.1.2 — FlexFuel / identification E39-E39A  
Branche : `chore/unified-ci` — PR #139

## État après le raccordement du 25 décembre 2026

Le blocage de contrat de transport est levé au niveau de l’API : `UdsReadOnlyClient` accepte maintenant un `UdsPayloadTransport` en plus du transport CAN brut, et `ProfiledUdsReadSession.open` possède une surcharge qui accepte le `UdsClient` de la session réservée et exige la correspondance exacte de ses métadonnées physiques avec le profil. `BluetoothObdManager.withSelectedProfiledUdsReadSession` appelle cette surcharge à l’intérieur de `withSelectedUdsReadSession` ; il réutilise donc le mutex, l’epoch, la restauration STN et les routes J2534/ELM existantes. La capture reste une identification en lecture seule et ne qualifie ni une écriture ni une activation FlexFuel.

Le gestionnaire effectue maintenant le précontrôle du profil et de la cohérence protocole/format CAN avant de réserver ou négocier un transport. Le blocage restant concerne l’absence de profil OEM de production sourcé et l’absence d’appel depuis un parcours UI FlexFuel avec un profil réellement documenté. Aucun profil ou DID n’a été ajouté.

## Comportement initial constaté

- `ProfiledUdsReadSession.open` dans `diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt` accepte exclusivement un `RawCanFrameTransport`.
- Cette session construit un `UdsReadOnlyClient` qui gère lui-même ISO-TP sur des trames CAN brutes.
- Le parcours Android existant expose les sessions physiques via `BluetoothObdManager.withStnUdsSession` / `withSelectedUdsReadSession` et remet un `UdsClient` fondé sur `UdsPayloadTransport`.
- Pour STN/OBDLink, `StnUdsPayloadTransport` délègue segmentation et réassemblage ISO-TP au firmware STN via STPX. Il ne fournit volontairement pas de trames CAN brutes.
- La réservation Android protège déjà la session par mutex, epoch de connexion, contrôle de présence physique et restauration de la configuration adaptateur à la sortie.

## Problème précis

Les deux contrats ne sont pas interchangeables. Adapter artificiellement un transport de PDU UDS en `RawCanFrameTransport` ferait croire à l’inventaire profilé qu’il possède les trames ISO-TP alors que le STN ne les expose pas. Ouvrir un deuxième transport depuis l’inventaire contournerait la réservation Android et risquerait une interférence avec la télémétrie, une connexion remplacée ou la restauration de l’adaptateur.

En conséquence, les captures `ProfiledUdsIdentityCapture` ne sont pas encore raccordées à la session Android FlexFuel. Leurs valeurs ne doivent pas être présentées comme une capture physique obtenue par l’interface.

## Éléments manquants

1. Un client de lecture profilée acceptant le contrat `UdsPayloadTransport` en plus du transport CAN brut.
2. Une surcharge de `ProfiledUdsReadSession.open` qui valide l’identité au travers de ce client sans dupliquer ou affaiblir les contrôles de profil, de VIN, d’OSID et de champs obligatoires.
3. Un point d’intégration dans le callback de session réservé par `BluetoothObdManager`, conservant le même mutex, le même epoch et la restauration STN/J2534/ELM.
4. Une provenance explicite indiquant le fournisseur de transport, le caractère physique de la connexion et les identifiants de réponse réellement attribués. La simple présence de métadonnées de CAN ID ne prouve pas à elle seule l’identité physique du calculateur.
5. Un profil de lecture de production documenté pour l’ECM concerné. Aucun DID OEM manquant ne doit être inventé pour satisfaire le contrat.

## Solution technique envisageable

Ajouter dans le module `diagnostic` un client UDS en lecture seule sur `UdsPayloadTransport`, puis factoriser la validation d’identité de `ProfiledUdsReadSession` afin que les deux clients (CAN brut et PDU complet) produisent exactement le même `UdsEcuIdentity` et le même `ProfiledUdsIdentityCapture`. Le callback Android devra appeler cette surcharge à l’intérieur de la session physique déjà réservée, sans créer de transport parallèle. Les capacités de lecture devront rester limitées à la liste blanche du profil.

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
