# CamaroDiag AI — socle de connaissances documentaires / Knowledge seed

Statut : **corpus documentaire initial, pas encore connecté au moteur IA**.
Rattachement : #126 (moteur local), #127 (diagnostic/réparation), #128 (Knowledge Network), #52 (FlexFuel), #137/#138 (recette physique).
Le corpus est préparé pendant la PR #139 sur décision propriétaire du 11/12/2026, sans ajouter de dépendance à la livraison FlexFuel ni ouvrir une autre PR.

## Décision de distribution — 11/12/2026

Le propriétaire a validé le dépôt public indépendant [Hellorheaven/-CamaroDiag-Knowledge](https://github.com/Hellorheaven/-CamaroDiag-Knowledge), avec **publication exclusivement chiffrée** et contrôle des accès CamaroDiag. Voir [distribution](distribution/README.md). Les outils historiques de publication en clair sont désactivés. Aucun nouveau contenu confidentiel en clair dans ce dépôt public. Les 19 fiches existantes restent un historique de préparation déjà exposé ; la future source doit être privée. Aucune release chiffrée ni délivrance de clés Firebase ni synchronisation cliente active.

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

Les contrôles structurels peuvent être effectués sans réseau via `node knowledge/validate-seed.mjs` (outil de développement Node, pas de dépendance runtime de l'IA). Le test d'indexation et d'injection hostile, la validation parité des clients et l'intégration SQLite ne sont pas encore implémentés.
