# CamaroDiag — FlexFuel LFX 2012 (lecture seule)

## À quoi sert ce relevé ?

Dans l'atelier de calibration d'une Camaro de **2012 à moteur LFX**, CamaroDiag peut lire les informations carburant que le calculateur **annonce réellement** au travers du diagnostic OBD-II SAE Mode 01. Le relevé est ponctuel et n'envoie aucune commande de programmation.

## Matériel et connexion

- Un adaptateur ELM/STN compatible et réellement connecté au véhicule, ou un pont Windows J2534 physique avec un canal OBD standard autorisé.
- Une Camaro Gen 5 de millésime 2012, moteur LFX, sélectionnée dans le garage.
- Un calculateur qui répond aux PID demandés. Tous les calculateurs et toutes les calibrations LFX ne sont **pas** présumés compatibles avec le PID éthanol.

## Utilisation

1. Connecter l'interface physique, puis sélectionner le véhicule.
2. Ouvrir **Atelier de calibration → FlexFuel LFX 2012**.
3. Choisir **Lire l'éthanol ECU et les corrections carburant (lecture seule)**.
4. Consulter la valeur de **teneur en éthanol déclarée par l'ECU** (PID 52) et les corrections de carburant à court et long termes des bancs 1 et 2 (PID 06, 07, 08 et 09).
5. Pour un suivi répété si le calculateur le permet, ouvrir **Télémétrie Live** : le relevé de l'atelier n'est pas une acquisition en continu.

Chaque PID est présenté avec une valeur provenant d'une réponse valide, ou comme **non annoncé par l'ECU**, ou **annoncé mais sans réponse valide**. Une absence de résultat **n'est jamais interprétée comme 0 %**. Le système avertit lorsque le VIN sélectionné n'a pas été rapproché d'une identité ECU physique vérifiée.

## Historique des relevés et export CSV

Vous pouvez relancer **Lire l'éthanol ECU et les corrections carburant** plusieurs fois pendant la même connexion. L'atelier conserve les **512 derniers relevés au maximum** en mémoire, affiche le nombre de mesures éthanol valides ainsi que les valeurs minimale et maximale observées, et propose **Exporter les relevés carburant (CSV)**.

L'export détaillé utilise le schéma CSV **V6** et conserve le VIN, la session, la source, les horodatages, les PID, leur disponibilité, les valeurs décodées, les octets et les réponses OBD brutes lorsqu'elles existent. Pour l'audit VAT GMLAN séparé, chaque rapport conserve aussi l'epoch du transport physique ainsi que les générations de connexion et d'acquisition de l'application ; un export sans rapport indique explicitement que la session physique n'a pas été capturée. Les lignes `OBSERVATION` portent les données relevées ; les lignes `EVIDENCE_SUMMARY` portent séparément les compteurs, plages et écarts calculés. Les lignes `ENDPOINT_COMPARISON` reprennent la comparaison du premier et du dernier relevé : disponibilités propres à chaque endpoint, horodatages exacts et écarts calculés uniquement lorsque les deux valeurs sont qualifiées. La colonne `utc_millis` de chaque ligne `before` ou `after` porte l'horodatage de cet endpoint ; les deltas sont horodatés sur l'endpoint final. Ces deux types de lignes calculées sont marqués `DERIVED_EVIDENCE` et ne doivent pas être interprétés comme des mesures brutes. Une cellule numérique vide ne signifie jamais zéro.

L'export de l'historique décrit les relevés de la fenêtre conservée (512 maximum). L'export de comparaison épinglée contient les deux relevés physiques de référence et le plus récent, tout en joignant la synthèse calculée sur la fenêtre glissante complète affichée dans le panneau. La capture des relevés, de la fenêtre de synthèse et de l'horodatage épinglé est atomique ; la publication est refusée si l'un de ces éléments change pendant l'export. Si une tentative de lecture ultérieure échoue mais que l'historique physique reste valide dans la session courante, la comparaison conservée peut encore être exportée et est signalée comme non actuelle dans l'interface. Le rôle de chaque relevé (`HISTORY`, `PINNED_REFERENCE`, `LATEST`) est explicite. Si la référence épinglée a été évincée de la fenêtre, l'export d'historique conserve son horodatage et indique qu'elle n'est pas incluse ; l'export de comparaison conserve séparément l'observation épinglée elle-même.

Un changement de véhicule ou de connexion, ou une nouvelle série de relevés non chronologiques, réinitialise l'historique courant. Lorsqu'une acquisition est annulée par une invalidation de compte ou de liaison, les nouvelles lectures OBD/ECU restent bloquées jusqu'à la fin effective du nettoyage de la coroutine précédente : l'annulation ne libère pas prématurément le transport. Il ne s'agit ni d'une sauvegarde permanente de la télémétrie, ni d'une acquisition automatique en continu.

**Validation de release** : la compilation, les contrôles automatisés et la validation sur matériel sont regroupés au jalon de release CamaroDiag 2.1.2 ; aucun test ni build intermédiaire n'est lancé pendant le développement. Ne pas interpréter les statistiques comme une preuve d'activation FlexFuel.

## Ce que ce relevé ne prouve pas

Une valeur éthanol, même plausible, ne prouve pas l'installation d'un capteur physique, l'activation logicielle FlexFuel, la compatibilité E85, ni la présence d'une cartographie adéquate. Les corrections STFT/LTFT ne mesurent pas la teneur en éthanol. Les références de calculateur ou de pièces ne qualifient pas non plus le firmware réellement installé.

**Aucune activation E85, aucune écriture ECU, aucune modification des cartographies ni restauration ne sont effectuées par ce parcours.** Une vérification sur véhicule équipé reste nécessaire avant d'affirmer une compatibilité matérielle.

## Tests fonctionnels de release

Le bouton habituel de lancement de la campagne effectue un seul relevé carburant physique lorsque le véhicule et la connexion sont compatibles. Le rapport distingue le relevé global, la réponse éthanol (PID 52), le type de carburant reconnu (PID 51), les quatre corrections STFT/LTFT et les quatre paramètres de contexte moteur (état du système carburant, charge, température du liquide de refroidissement, régime). Chaque résultat non obtenu reste NOT_TESTED ; une réponse à un PID ne valide pas les autres. Une valeur de 0 % réellement reçue est une mesure valide, mais ne confirme ni la présence du capteur ni l’activation FlexFuel. Aucun nouvel essai physique n’est requis avant la release.

## Objectif de développement v2.1.2 : modification ciblée via le diagnostic OBD

**Décision explicite du propriétaire (16 décembre 2026) :** CamaroDiag doit proposer, pour une Camaro 2012 LFX E39/E39A compatible, l'activation/désactivation FlexFuel et les paramètres associés **directement via la prise de diagnostic OBD** ; ne pas demander d'éditer un BIN puis de réinjecter le firmware entier. Les fonctions de comparaison BIN sont une **source de recherche et de vérification** et non le parcours utilisateur d'activation.

Le chemin à développer est : identifier VIN/ECU/OS/CAL ID/CVN et interface → lire les paramètres constructeur réellement exposés → conserver leurs valeurs originales avec preuve de provenance → présenter les différences ciblées → recueillir le consentement spécifique → envoyer **seulement la transaction constructeur validée** pour le ou les paramètres sélectionnés → relire et comparer avant/après → expliquer le résultat, y compris si la modification n'a pas persisté.

**Point de protocole :** « via OBD » désigne la liaison par connecteur et l'interface compatible (J2534, VCX Nano sur transport pris en charge, etc.), pas obligatoirement les services OBD-II réglementaires Mode 01/09. Selon l'ECU et sa calibration, le changement ciblé peut nécessiter un service UDS/GM propriétaire, une procédure de codage ou une écriture de segment de calibration. **Ne pas présumer que UDS 0x2E est disponible**, et ne jamais déguiser un flash de secteur ou de firmware en « simple changement de paramètre ».

Le moteur standard `UdsClient` sait déjà modéliser des écritures de DID sous profil qualifié ; ce fait ne prouve **aucun DID FlexFuel E39**. La classe `FlexFuelObdParameterPlan` centralise uniquement les conditions de preuve manquantes et laisse l'écriture désactivée. Les sept fenêtres candidates du BIN OS 12648907, les références B0178/B0184 et les noms Fuel Composition vus dans GDS2/VAT ne sont pas, seuls, des identifiants de service constructeur. À compléter : procédure constructeur exacte par OS et profil, tailles et échelles, préconditions électriques et moteur, stratégie de relecture et restauration des valeurs d'origine réellement écrites.

**Critère de livraison :** l'utilisateur ne doit pas voir une activation E85 déclarée réussie tant qu'une modification ciblée n'a pas été confirmée par lecture après écriture sur une configuration physiquement qualifiée. Pas de flashage complet substitué en silence, et aucune écriture à partir des seuls offsets BIN.


Le contrôle d'admission des lectures distingue maintenant le job propriétaire de ses opérations concurrentes : l'acquisition LFX, l'identification GMLAN, la lecture VAT et l'identification Mode 09 ne se bloquent plus elles-mêmes lorsqu'elles réévaluent leur contexte après une suspension. Tous les autres jobs de diagnostic restent bloquants jusqu'à leur terminaison effective.


## Transitions de transport et nettoyage des lectures

Les changements d'interface physique, la déconnexion volontaire et le basculement vers le simulateur invalident d'abord les générations des lectures FlexFuel/identité. Avant de fermer ou de réutiliser le transport, le ViewModel de connexion attend maintenant la terminaison effective des jobs d'acquisition LFX, d'identification Mode 09 et d'identification GMLAN/VAT. L'attente porte sur les jobs coroutine eux-mêmes, pas sur les seuls indicateurs d'activité de l'interface ; elle laisse donc se terminer le nettoyage des sessions OBD/J2534 déjà engagées. Une transition remplacée reste annulable et revérifie sa génération avant de poursuivre.

Cette correction ne valide aucun profil d'écriture. Elle n'ajoute aucun échange ECU et ne modifie pas les preuves historiques conservées.


## 2026-12-26 — sérialisation des nettoyages FlexFuel lors d'un changement de compte ou d'une perte de transport

- Défaut : le changement de compte et le traitement d'une perte de communication invalidaient les générations et annulaient les acquisitions, mais appelaient immédiatement `obdManager.disconnect()`. L'annulation coroutine étant asynchrone, la fermeture physique pouvait précéder la sortie des sessions OBD/J2534 des lectures LFX, Mode 09 ou GMLAN/VAT.
- Correction : les deux chemins capturent les jobs de diagnostic concernés avant invalidation, annulent/invalident les opérations et attendent leur terminaison avec `join()` dans une coroutine de nettoyage. Le transport est ensuite fermé et son état UI réinitialisé.
- Protection contre les courses : le nettoyage différé vérifie la génération de connexion (et, pour le changement de compte, la génération de session). Si une nouvelle connexion ou un autre compte a pris la main, l'ancien nettoyage ne ferme jamais le nouveau transport.
- `clearVehicleEvidence` accepte désormais `disconnectTransport=false` pour le changement de compte : l'invalidation des preuves reste immédiate, mais la fermeture physique est reportée après le nettoyage des jobs.
- Fichier modifié : `MainViewModel.kt`. Les transitions de connexion existantes continuent d'utiliser leur attente FlexFuel avant de réutiliser le transport.
- Contrôle statique uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase. La validation d'exécution reste regroupée au jalon 2.1.2.


## 2026-12-26 — changement de véhicule pendant une acquisition FlexFuel

Lorsqu'un VIN ou un profil véhicule change, l'invalidation des preuves reste immédiate : les générations d'identité sont avancées, l'historique courant est vidé et les résultats de l'ancien contexte ne sont plus publiables. La fermeture du pont J2534 est maintenant différée si une acquisition LFX, une identification Mode 09 ou une lecture d'identité GMLAN/VAT détient encore une session. Le nettoyage attend la terminaison effective de ces jobs avant de fermer le pont.

Un compteur de nettoyage propre aux transitions véhicule et la génération de connexion empêchent un nettoyage devenu obsolète de fermer un pont repris par une nouvelle sélection ou une nouvelle connexion. Si aucun job de lecture n'est actif, le comportement de déconnexion J2534 existant reste immédiat. Les adaptateurs OBD standard ne sont pas déconnectés par ce chemin, conformément au comportement antérieur.

Contrôle statique uniquement. Aucun test, build, compilation, CI, communication ECU, écriture ECU ou accès Firebase. La validation d'exécution reste regroupée au jalon 2.1.2.


### Nettoyage du transport lors des transitions de compte et de liaison

Le changement de compte et la perte de communication réservent le transport jusqu'à la fin des jobs diagnostiques susceptibles de détenir une session : acquisition FlexFuel, identification Mode 09/GMLAN, capture mémoire J2534, lecture UDS, scan OBD, audit kilométrique, restauration d'historique, campagne fonctionnelle et capture/requête CAN (y compris jobs détachés). Les jobs sont capturés avant invalidation/annulation ; la déconnexion différée attend leur fin réelle. Une génération de connexion empêche le nettoyage d'une ancienne session de fermer une nouvelle liaison. Les traitements locaux de catalogue et d'archives FlexFuel ne sont pas inclus dans cette réservation car ils ne détiennent pas de session de transport.

La perte de liaison invalide également les générations et annule les lectures UDS, scans OBD, audits kilométriques, identifications Mode 09/GMLAN et captures mémoire J2534 avant d'afficher l'état déconnecté. Le nettoyage attend ensuite la terminaison des jobs capturés avant de fermer le transport ; les résultats suspendus de l'ancienne liaison ne peuvent pas être publiés.

Les transitions explicites de connexion (J2534, USB/Bluetooth/Wi-Fi et simulateur) capturent les jobs de lecture avant l'invalidation de génération, attendent leur fin, arrêtent ensuite les jobs CAN, puis ferment l'ancien transport avant d'ouvrir le suivant. Le chemin de déconnexion utilise le même ordre. `markAdapterDisconnected` peut être appelé sans lancer un second nettoyage asynchrone lorsque le gestionnaire de connexion possède déjà la séquence de fermeture ; cela évite qu'un ancien nettoyage différé ferme la nouvelle liaison.


## Export d'une tentative VAT sans rapport ni identité GMLAN

Le contexte d'une tentative est capturé à son démarrage : VIN du véhicule sélectionné, année-modèle, code moteur, horodatage applicatif et générations de connexion/acquisition. Ces champs décrivent le profil choisi et l'opération applicative ; ils ne sont jamais présentés comme une identité physique ECM. Si aucune identité GMLAN n'est disponible, l'export porte explicitement NOT_OBSERVED pour le VIN, l'OSID et le répondant ECU. Si une identité antérieure est conservée, elle reste dans une ligne distincte marquée comme contexte d'observation GMLAN retenu, et n'est pas attribuée à la tentative échouée.

Une perte de transport conserve le contexte et les générations de la tentative comme historique. Les invalidations de compte, profil, licence, véhicule ou VIN effacent ce contexte. Aucun adaptateur, transport, protocole, endpoint ou epoch physique n'est déduit : en l'absence de rapport VAT, ces champs restent NOT_CAPTURED_NO_REPORT. L'export continue de joindre les correspondances BIN historiques avec leur provenance indépendante.
