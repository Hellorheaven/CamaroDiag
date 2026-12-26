# CamaroDiag — journal de développement du 20 décembre 2026

## Périmètre
Version de travail 2.1.2, PR #139 ; correction de la règle de confirmation des opérations FlexFuel et diagnostiques physiques.

## Fichiers analysés
- `app/src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt` : bouton de lecture FlexFuel LFX relié directement à `onReadLfx2012FuelSnapshot`, sans étape de consentement.
- `communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt` : `readPhysicalFuelSurvey()` est un parcours de lecture physique, sans paramètre `Approval`.
- `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FuelReadOnly.kt` : lecture SAE Mode 01 des PID 0x52, 0x06, 0x07, 0x08 et 0x09 ; aucun droit d'écriture.
- `communication/src/main/java/com/camarodiag/gen5/data/obd/Lfx2012FlexFuelPreflight.kt` : `readOnlyIdentityWarnings()` sépare déjà les constats d'identité des préconditions de flash.
- `communication/src/main/java/com/camarodiag/gen5/data/obd/EcuWriteConsentFlow.kt` et ses tests : double confirmation et rattachement au contexte pour les opérations mutatrices.

## Résultat et modifications
- Confirmation de l'état du code : la lecture physique FlexFuel LFX passe directement par l'action de lecture ; elle ne requiert pas `EcuWriteConsentFlow.Approval`. Les avertissements d'identité sont des informations diagnostiques et ne doivent pas être interprétés comme une autorisation de lecture.
- Clarification du contrat de `EcuWriteConsentFlow` : son périmètre est strictement limité aux écritures ECU et commandes CAN potentiellement mutatrices. Les lectures VIN, CALID/CVN, DTC, données temps réel et observations FlexFuel ne doivent pas afficher de demande de consentement.
- Renforcement du test `readOnlyInspectionDoesNotDependOnFlashQualification` : les prérequis firmware, sauvegarde et récupération manquants ne deviennent pas des blocages de lecture ; le blocage d'écriture reste explicitement vérifié.
- Commit `1129bfe950597432f5c3efb01089cb8396eff5b2` : clarification du périmètre de consentement.
- Commit `0f814ecaa5b61d1b5c21c8f82f03a6bf90deac2f` : test de non-régression FlexFuel lecture/écriture.
- Branche modifiée : `chore/unified-ci`, déjà utilisée par la PR #139. Aucun troisième branche créée.

## Règle fonctionnelle confirmée
- Lecture diagnostique physique : aucune confirmation préalable ; l'utilisateur déclenche la fonction quand il souhaite lire.
- Écriture ou modification physique : avertissement de risque/responsabilité puis confirmation explicite distincte avant transmission. Toute modification du véhicule, du VIN ou de la session invalide l'autorisation.
- La confirmation ne rend pas une écriture FlexFuel techniquement disponible : l'identification OEM exacte, la définition de calibration et la procédure de récupération doivent toujours être qualifiées.

## Validation et limites
- Aucun test, build ou campagne de release lancé dans cette session, conformément à la règle de validation groupée à la release.
- Aucun essai physique ECU effectué.
- Aucune écriture FlexFuel activée ; l'écriture reste désactivée tant que les données OEM et la procédure physique ne sont pas démontrées.
- Aucun changement Firebase, aucune fusion, aucune publication de release.

## Suite
1. Poursuivre le développement FlexFuel ciblé sans confondre lecture des données et activation de calibration.
2. Conserver la confirmation double uniquement sur les opérations mutatrices et vérifier les autres parcours de lecture physique de la 2.1.2.
3. Continuer les éléments restants de la PR #139 ; campagne de validation groupée seulement à la clôture du lot.
