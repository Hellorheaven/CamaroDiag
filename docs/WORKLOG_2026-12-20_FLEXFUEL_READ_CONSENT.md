# CamaroDiag 2.1.2 — 20 décembre 2026 — séparation lecture / consentement FlexFuel

## Reprise
PR #139, branche `chore/unified-ci`, HEAD initial `1a5879b549623e2fef5b9f921d1d4df8de9b3528`.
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

## Vérification et limites
- Relecture du code après modifications : les chemins de lecture et préflight utilisent `requirePhysical`; la voie d'écriture conserve `requireConsent` avant `writeAttempted=true`.
- Tests Kotlin, compilation et CI non exécutés dans ce lot ; ils restent dans la campagne groupée de validation demandée.
- Aucun profil de paramètre FlexFuel E39/E39A de production n'est qualifié ; aucune écriture véhicule n'est activée par ces changements.
- Aucun essai physique, flash, déploiement Firebase, merge ou release effectué.

## Suite
Poursuivre la revue des appels UI pour confirmer que la boîte de dialogue de responsabilité est présentée au moment où l'utilisateur demande une écriture, après affichage des valeurs lues, puis vérifier l'ensemble du lot 2.1.2 dans la campagne groupée.
