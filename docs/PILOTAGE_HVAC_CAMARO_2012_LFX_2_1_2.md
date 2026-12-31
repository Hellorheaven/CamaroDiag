# CamaroDiag 2.1.2 — Pilotage CVC / chauffage / climatisation / désembuage

Date : 17 décembre 2026. **Statut : fonctions exigées + commandes UI codées, aucune commande HVAC physique encore qualifiée.**

## Objectif fonctionnel demandé par l'utilisateur

Le menu **Pilotage doit commander réellement les organes**, pas seulement afficher un catalogue. Cela inclut les huit fonctions carrosserie déjà demandées et désormais **la quasi-totalité des boutons du panneau climatisation/chauffage**. La liste est évolutive.

Sur la **Chevrolet Camaro 2012 LFX**, le manuel constructeur distingue : commande ventilateur, température, cinq modes de distribution, climatisation A/C, dégivrage/désembuage avant, dégivrage de lunette arrière, recyclage, sièges chauffants selon équipement.

- Manuel propriétaire GM 2012, section **Climate Controls pp. 8-1 à 8-4** : https://assets.gm.com/manuals/chevrolet/2012_chevrolet_camaro_owners.pdf
- Sources atelier 2012 V6 : https://charm.li/Chevrolet/2012/Camaro%20V6-3.6L/Repair%20and%20Diagnosis/Heating%20and%20Air%20Conditioning/Diagrams/Electrical%20Diagrams/
- Sources atelier 2012 Camaro SS (même famille de véhicule, **applicabilité moteur LFX à corroborer**) : https://lemon-manuals.org.ua/Chevrolet/2012/Camaro%20SS%2C%202D%20Coupe%2C%206.2L%20Eng%20VIN%20W/Repair%20and%20Diagnosis%20%28Single%20Page%29/General%20Information/OEM%20General%20Information/Vehicle%20Diagnostic%20Information%20-%20Scan%20Tool%20Information/Specifications/Heating%2C%20Ventilation%20and%20Air%20Conditioning%20Control%20Module%20Scan%20Tool%20Information/

## 18 actions ajoutées au modèle et à l'écran

| Famille | Actions utilisateur | Module/chemin de preuve |
| --- | --- | --- |
| Ventilation | +, −, arrêt | HVAC, soufflerie |
| Température | +, − | HVAC, volet de mélange |
| A/C | ON, OFF | HVAC et demande compresseur / ECM selon chaîne OEM |
| Recyclage | air intérieur, air extérieur | HVAC, volet d'admission |
| Distribution | visage, visage + pieds, pieds | HVAC, volet de mode |
| Désembuage avant | pare-brise + pieds | HVAC, mode « Defog » |
| Dégivrage avant | pare-brise et vitres latérales | HVAC, mode « Defrost » |
| Lunette arrière | ON, OFF | commande via panneau HVAC vers circuit de dégivrage/relais ; routage BCM exact à corroborer |
| Sièges chauffants (option) | conducteur, passager | équipement et contrôleur à confirmer |

**Règle GM 2012 vérifiée dans le manuel : le recyclage est indisponible en modes Defog et Defrost.** Ce n'est pas un mode configurable simultanément. Le panneau peut également laisser la clim A/C se déclencher automatiquement lors du dégivrage, selon la commande OEM ; ne jamais déduire qu'un affichage correspond à l'état physique sans relecture.

Pas de fonction « Auto » présumée sur la version manuelle 2012 ; ajout futur uniquement si l'équipement particulier est confirmé. Les commandes de chauffage des sièges sont optionnelles et ne doivent pas être envoyées par défaut à l'HVAC.

## Réalisation dans le code

- `control/.../VehicleControl.kt` : 18 nouveaux `VehicleControlId.HVAC_*`, groupe `CLIMATE`, cibles `HVAC`, `REAR_DEFOG_CIRCUIT`, `SEAT_HEATING`. Tous les boutons ont une description et une contrainte pour le véhicule.
- `app/.../CamaroDiagApp.kt` : nouvel ensemble de **18 boutons « Piloter/Control »** à côté des actions réellement attendues, avec indication du sous-système. La passerelle d'action a pour signature `onExecuteVehicleControl: (VehicleControlId)->Unit`; chaque action exige `ControlAvailability.AVAILABLE`, `qualifiedVehicleControlIds` explicite, identité Camaro VIN 2012, propriétaire autorisé, et session non occupée. Le callback est actuellement **null** ; aucun événement de bouton ne peut donc envoyer une trame ECU.
- Les actions climatisation passent désormais par **deux confirmations successives** dans `VehicleControlsScreen`. Tout changement de connexion/identité, compte ou état occupé annule la confirmation en attente. L'exécuteur doit répéter toutes les vérifications au moment de la transmission, sans accorder de droit à une confirmation UI seule. Commit `8abc3eb1602e2d9cced96a9567b7d3673d3d2fd4`.
- `control/.../HvacInterlocks.kt` et `GmlanDeviceControl.kt` : contrôle de la cohérence entre mode d'air observé et recyclage demandé ; preuve d'équipement par action ; pas de devinette basée sur l'état du dernier bouton touché.
- `control/.../GmlanDeviceControl.kt` : moteur natif GMLAN `0xAE`, réponse `0xEE`, restitution encadrée `0xAE 00` et `0x20`, développé au même moment pour Pilotage carrosserie. **Aucune preuve qu'une commande HVAC « bouton » corresponde à un CPID `0xAE`** : ne pas confondre test de sortie momentané et changement persistant d'un réglage chauffage. Il faudra qualifier le contrat de chaque action.
- Tests source ajoutés en vue de la campagne groupée : `control/.../HvacInterlocksTest.kt`, `app/.../V211ReportedScreensRecoverySourceTest.kt`. **Tests non exécutés**, aucun ECU branché.

## Qualification physique indispensable, commande par commande

1. **Identifier le calculateur réel** HVAC de la Camaro 2012 LFX : bus GMLAN, liaison du panneau HVAC via LIN, ECU hardware/software, paramètres disponibles dans GDS2, option sièges chauffants, route réelle de la lunette arrière.
2. Trouver la **définition du service OEM**, avec adresse/CPID ou autre méthode, tailles, valeurs autorisées, état lu avant/après, limites de durée, préconditions sécurité, éventuelle protection par session.
3. Distinguer une **commande de test d'actionneur momentanée** (sortie moteur/relais) et **un réglage durable du tableau de commande** (température/mode/recyclage) ; préférer la même sémantique que l'appui sur le bouton d'origine.
4. Mettre en place l'envoi réel sur Android / pont Windows / pont Linux / CamaroDiag Connecteur selon bus physique admis, sous verrou transport, avec reprise normale sûre et relecture d'état.
5. Validation en **banc sécurisé** puis Camaro immobilisée ; éviter les modifications imprévues de visibilité (dégivrage/recyclage), accessoires, sièges chauffants ou démarrage.
6. Rendre `ControlAvailability.AVAILABLE` uniquement après qualification ; `NOT_EQUIPPED` après vérification matérielle ; `NOT_VERIFIED` si commande logicielle codée mais recette physique absente.

**Interdiction** : inventer des CAN-ID, des CPID GMLAN, des commandes A/C/BCM ou des réponses EEPROM à partir du seul manuel, d'étiquettes VAT, des fichiers HPT/BIN FlexFuel ou d'une autre motorisation. Ne pas affirmer que le pilotage réel est déjà opérationnel.

## Sources liées du projet

- Ticket `#60`, commentaire utilisateur du 11/12/2026 : huit commandes carrosserie + Pilotage réellement utilisable.
- GDS2 VAT GM Global 2026.06.06 et autres rapports du corpus : disponibles comme recherche documentaire, pas comme trames OBD qualifiées.
- FlexFuel, CAN, odomètre, IA, corpus 2.1.2 poursuivis dans le journal ; aucune modification Firebase.
