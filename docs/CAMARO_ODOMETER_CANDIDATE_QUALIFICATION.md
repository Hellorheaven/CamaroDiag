# Piste de qualification kilométrique Camaro — 11/12/2026

## État de la preuve

Le manuel d'atelier Camaro 2012 décrit la valeur du compteur transmise par le BCM au combiné d'instruments via GMLAN. Voir [Odometer — Camaro 2012](https://lemon-manuals.org.ua/Chevrolet/2012/Camaro%20SS%2C%202D%20Coupe%2C%206.2L%20Eng%20VIN%20W/Repair%20and%20Diagnosis%20%28Single%20Page%29/Accessories%20%26%20Equipment/Gauges%20%26%20Instrument%20Panels/Instrument%20Panel%20System%20Displays%20And%20Gauges/Description%20and%20Operation/Driver%20Information%20Center%20%28DIC%29%20Description%20and%20Operation/Odometer/). Cela ne documente pas le DID de diagnostic.

La base communautaire [OBDb Chevrolet-Camaro](https://github.com/OBDb/Chevrolet-Camaro/blob/main/signalsets/v3/default.json) (blob Git 0967063ac374411e816545063bada659121db3ff) contient une piste nommée CAMARO_ODO avec statut debug, sans qualification explicite pour 2012 LFX. La route de ce signal n'est pas la route BCM 241/641 actuellement référencée. Aucune transposition d'adresse, de protocole ou de calibration n'est justifiée. Le statut reste CANDIDATE_ONLY. Aucun nouveau DID n'est activé automatiquement.

Les données OBDb sont sous CC BY-SA 4.0 ; respecter l'attribution et le partage à l'identique des données adaptées, ainsi que l'avis de prise de contact du projet (support@clutch.engineering) avant intégration commerciale. Ce document référence la source sans importer son catalogue.

## Qualification restante

1. Obtenir une capture de lecture kilométrique réelle sur le modèle 2012 LFX, avec outil de diagnostic compatible constructeur et transport physique qualifié.
2. Corréler le réseau, la paire d'adresses, les requêtes de lecture et les réponses complètes ; relever l'identité/calibration du module. Ne pas extrapoler depuis une autre génération.
3. Vérifier la concordance avec le VIN et la valeur affichée, puis comparer une seconde capture après un trajet normal. L'explorateur existant sait conserver les preuves brutes et tester des hypothèses d'échelle ; cette corrélation ne prouve pas une mémoire indépendante.
4. Promouvoir uniquement un profil documenté et corroboré. Aucune écriture de compteur, commande de sécurité, modification de mémoire ou programmation.
5. Pour Pilotage, les commandes d'actionneur exigent leurs propres définitions GM, critères d'admission et procédure de retour à l'état normal ; une réponse BCM de lecture ne les valide pas.

Issue #138 / #60, PR #139. Aucun essai véhicule ou validation CI effectué pour cette note.


## Provenance des captures historiques et exports

Les exports CSV/JSONL des explorations conservent le champ vehicle_profile_context séparément du VIN. Pour les captures créées avant le codec v3, cette valeur reste nulle : le profil sélectionné d'origine n'est pas reconstructible à partir du VIN seul. Ces observations brutes restent consultables, mais ne sont pas comparées aux captures profilées.

La colonne comparison_exclusion_reason distingue LEGACY_PROFILE_UNKNOWN, IDENTITY_CONFLICT et NO_COMPARABLE_BASELINE. Un VIN non recontrôlé mais sans conflit reste une hypothèse non certifiée ; le champ comparison_vin_rechecked garde cette distinction. Le contexte de profil sélectionné ne constitue pas un fingerprint physique ECU (HW PN/CALID/CVN) et ne qualifie ni une mémoire indépendante ni un DID OEM.
