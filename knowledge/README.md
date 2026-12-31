# CamaroDiag AI — socle de connaissances documentaires / Knowledge seed

Statut : **premier accès privé Android et moteur de recherche documentaire intégrés au code de la PR #139 ; compilation APK non validée**.
Rattachement : #126 (moteur local), #127 (diagnostic/réparation), #128 (Knowledge Network), #52 (FlexFuel), #137/#138 (recette physique).
Le corpus est préparé pendant la PR #139 sur décision propriétaire du 11/12/2026, sans ajouter de dépendance à la livraison FlexFuel ni ouvrir une autre PR.

## Décision de distribution — 11/12/2026

Le propriétaire a validé le dépôt public indépendant [Hellorheaven/CamaroDiag-Knowledge](https://github.com/Hellorheaven/CamaroDiag-Knowledge), avec **publication exclusivement chiffrée** et contrôle des accès CamaroDiag. Voir [distribution](distribution/README.md). Les outils historiques de publication en clair sont désactivés. Aucun nouveau contenu confidentiel en clair dans ce dépôt public. Les 19 fiches existantes restent un historique de préparation déjà exposé ; la future source doit être privée. Aucune release chiffrée ni délivrance de clés Firebase ni synchronisation cliente active.

## Corpus commun FR/EN

[seed/automotive-reference-v1.json](seed/automotive-reference-v1.json) contient des synthèses originales courtes et vérifiables, pas des copies de manuels.
Révision 2 : 19 fiches, 16 sources, principalement Camaro Gen 5 / LFX 2012, stockage kilométrique, DTC, FlexFuel, identification de calibration, ELM/STN, ISO-TP et OBD.
Les documents publics restent chez leurs éditeurs : pas de PDF, images, texte intégral, VIN d'exemple, données personnelles ou exports utilisateur copiés dans ce corpus. L'accessibilité publique n'établit pas à elle seule une licence de redistribution. Vérifier les droits avant tout partage ou empaquetage de contenus externes. Les liens ne sont pas un permis de téléchargement automatique massif.

## Contrat versionné v1

- Racine : `schema`, `revision`, `reviewed_on`, `purpose`, `distribution`, `sources[]`, `entries[]`.
- Source : identifiant stable, éditeur, titre et URL HTTPS, type, date de consultation, note sur les droits. Le titre d'un bulletin inclut sa révision. La date de consultation ne garantit pas qu'il s'agit de la dernière révision.
- Fiche : identifiant stable, domaine, applicabilité (`scope`: modèle, année, moteur/RPO, marché ou protocole/interface selon le cas), mots-clés FR/EN, synthèse et limites FR/EN, références pointant vers une source + page/section.
- `documented_reference` = affirmation documentaire, pas une mesure sur véhicule. `vehicle_verified=false` et `execution_authorized=false` obligatoires pour ce corpus.
- Les limites doivent accompagner la synthèse dans toute restitution, y compris si plusieurs fiches se contredisent. L'absence de définition ne prouve pas l'absence de capacité.

## Premier parcours Android intégré (11/12/2026)

Dans Défauts, le compte propriétaire réel, confirmé et identifié peut importer un fichier JSON `camarodiag-knowledge-seed-v1` (par exemple le lot GM 29 fiches), le remplacer après confirmation, le supprimer et rechercher en FR/EN. Le moteur respecte la variante déclarée, l'année, le moteur, le marché et le calculateur ; les incompatibilités sont écartées, les critères non établis restent explicitement inconnus. La recherche manuelle accepte les autres marques et modèles GM sans modifier le profil véhicule connecté. La fenêtre DTC utilise uniquement les références au code exact et au périmètre compatible, derrière le contrôle existant d'identité véhicule/ECU. Il n'y a pas d'interprétation générative ni de commande de calculateur.

Les imports privés sont distincts des futures releases GitHub : sélection explicite du document, limite 8 Mio, validation du schéma, des identifiants, citations HTTPS, langues, années et indicateurs non exécutables, chiffrement AES-GCM par clé Android Keystore spécifique au compte, écriture atomique dans noBackupFilesDir. Pas de transmission ni d'export automatique. Déconnexion/changement de compte masquent le corpus ; suppression du compte déclenche l'effacement local de son fichier et de sa clé. Le document d'origine choisi par l'utilisateur n'est pas effacé. Un inventaire de couverture (`camarodiag-knowledge-coverage-v1`) n'est pas une preuve technique et n'est pas importé comme corpus. Le parcours privé est une première version propriétaire ; ce n'est pas la future distribution publique, ni une protection absolue contre l'utilisateur autorisé.

Le code est dans `app/src/main/java/com/camarodiag/gen5/knowledge/`. Tests JUnit écrits pour le parseur et le classement. Contrôles JVM autonomes exécutés sur le blob exact KnowledgeIndex (c4ea66681ba110f818de7f629fee7a4fdacf4568) : 11 contrôles synthétiques, 7 contrôles sur des objets construits depuis les 29 fiches privées, tous réussis. Ces derniers ne testent pas org.json ni le Keystore. Compilation Android, tests instrumentés du stockage, intégration UI, parité Windows/Linux et moteur C++/SQLite/FTS restent à qualifier. Aucun LLM embarqué ou entraîné.

La politique serveur `functions/knowledge-key-policy.js` prépare l'accès à une clé de release exacte, pour un propriétaire vérifié et une requête App Check, sans lecture des secrets avant autorisation. Elle n'est ni exportée comme Cloud Function ni déployée. Le choix du stockage des secrets, les clés de confiance, la vérification/lecture Zstandard et la synchronisation cliente GitHub doivent être validés avant activation. Aucune clé de production ou donnée technique nouvelle dans le dépôt public.

## Future indexation RAG locale

Le moteur commun C++20 (#126) importera ces données vers SQLite/FTS, avec jointure fiche/source, recherche par mots-clés et texte FR/EN, filtres d'applicabilité avant classement, citations de la révision exacte. Prévoir migration versionnée, mise à jour atomique et retour à une révision validée. Les clients Android, Windows et Linux utiliseront le même contrat et les mêmes fixtures. Le corpus restera consultable hors ligne après installation. Pas de LLM/API distante obligatoire.

Le moteur doit pouvoir répondre « applicabilité indéterminée » si année/RPO/firmware ne sont pas établis. Ne jamais associer une fiche de catalogue à un VIN lu, ni des mesures issues de répondants différents. Les preuves issues d'un véhicule, d'une simulation ou d'une importation privée restent dans des stores distincts, jamais dans ce corpus public. Les notes constructeur ne sont pas des autorisations de commande. L'agent ne peut pas déclencher des écritures ou changer une calibration depuis le corpus.

## Enrichissement

Privilégier documentation constructeur et bulletins NHTSA, sources publiques institutionnelles (DOE/EPA/NHTSA), manuels d'interface et documentation d'implémentation. Enregistrer portée, version, provenance, contradicteurs, absence de preuve. Pour les sources secondaires : conserver comme pistes à recouper, pas comme définitions qualifiées. Ne jamais inventer un PID/DID, une formule, une adresse mémoire ou une procédure de pilotage. Pour les bulletins anciens, vérifier une éventuelle révision plus récente avant de recommander une réparation. Un DTC est une piste, jamais une condamnation de pièce.

Le Knowledge Network n'est pas activé par ce fichier. Partage futur volontaire, minimisé, signé, validé, révocable, après revue des droits; aucun envoi automatique de VIN, télémétrie, calibration ou diagnostic à Firebase ou à un tiers. Aucun abonnement ni infrastructure supplémentaire pour préparer le corpus.

## Contrôles de livraison

- Identifiants de fiches et sources uniques, références résolues, deux langues, plages d'années cohérentes, limites non vides et provenance.
- Vérification de l'applicabilité avant récupération; test négatif notamment Camaro V8 vs LFX et US vs France.
- Cas P0300 : plusieurs hypothèses possibles, preuves manquantes explicites, pas de remplacement automatique.
- Cas E85 : distinguer compatibilité matérielle, calibration, composition observée et activation effective. Pas d'activation déduite d'un PID d'éthanol.
- Cas odomètre BCM : stockage documenté != DID vérifié != valeur lue != stockage indépendant.
- Cas ATMA refusé : OBD actif possible, capture non démontrée.
- Cas CALID/CVN : comparaison de références requise, pas de certification d'origine automatique.

Les contrôles structurels peuvent être effectués sans réseau via `node knowledge/validate-seed.mjs` (outil de développement Node, pas de dépendance runtime de l'IA). Les tests du premier moteur documentaire Kotlin existent ; indexation SQLite/FTS, tests de résistance aux injections pour un éventuel LLM et parité des clients restent à réaliser.
