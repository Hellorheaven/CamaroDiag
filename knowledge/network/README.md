# Knowledge Network — décision propriétaire du 11/12/2026

Les clients Android, Windows et Linux doivent synchroniser automatiquement les
connaissances dès leur publication lorsqu'ils sont connectés. L'utilisateur
confirme le résultat (réparation, correction documentaire, évolution). Le partage
s'effectue automatiquement si la participation a été activée lors du premier
usage ou dans les réglages, sans nouveau consentement par fiche. Aucun partage
de télémétrie brute.

## Participation et anonymisation

Voir [texte de première utilisation FR/EN](participation-notice.md).
Le choix est explicite et distinct de l'accès à l'IA. Le serveur vérifie la
participation actuelle par compte et révision lors de l'admission et de la
publication ; le retrait invalide les contributions en attente. Un ancien
consentement, une réactivation ou un booléen du client ne suffisent pas.
Le contrat contribution-v2 remplace contribution-v1 et rejette son ancien
champ shareConsent. La preuve du résultat technique reste requise.

La base distribuée ne doit contenir que des connaissances réellement
anonymisées et généralisées, sans identité de compte, identifiant de requête,
VIN, plaque, localisation, horodatage individuel, données brutes ou texte
identifiant. Les métadonnées d'authentification et de participation nécessaires
au traitement restent distinctes et protégées. Ne pas considérer les fiches
comme anonymes uniquement parce que VIN et nom sont absents : les recoupements
et variantes rares doivent également être évalués. Une publication n'est
possible qu'après anonymisation effectivement contrôlée. Les expressions
régulières d'admission ne sont pas une preuve d'anonymisation. La base légale,
les durées et l'information complète doivent être qualifiées avant production.

## Interdiction stricte des données personnelles dans la base

La base de connaissances, y compris les paquets chiffrés GitHub, les deltas,
les index locaux collectifs et les sauvegardes de ces paquets, ne contient
aucun renseignement personnel ou pseudonyme d'utilisateur. Un hash de VIN,
d'UID ou d'identifiant d'appareil est également interdit. Le chiffrement
n'autorise pas la conservation de données personnelles dans cette base.
Le compte et le choix de participation relèvent d'un traitement distinct ;
ils ne sont jamais indexés ni exportés vers les connaissances.

Le module `publication-privacy.cjs` construit un nouvel enregistrement à
partir de codes techniques d'un catalogue de confiance, sans copier le texte
libre ni les métadonnées des propositions privées. Il refuse les champs
supplémentaires et les codes inconnus. La publication exige une évaluation
indépendante de l'anonymisation réelle, incluant la réidentification par
recoupement, les descriptions du catalogue et les variantes rares, liée au
digest du candidat exact. Les nouveaux concepts techniques sont d'abord
généralisés et qualifiés dans le catalogue. Le catalogue lui-même devra
respecter la même interdiction. Aucun modèle ou client ne décide seul qu'un
contenu est anonyme. Une approbation manuelle ne peut jamais lever cette
interdiction. En cas de doute sur la présence d'une donnée personnelle, ne
pas intégrer la fiche ; la rejeter ou la généraliser puis la réévaluer.

Ce contrôle est un module de politique non encore raccordé au service de
publication. Il ne prouve pas l'anonymisation de toutes les futures données.
Le stockage de réception, l'évaluateur indépendant, le catalogue de confiance,
la suppression des données refusées et la vérification finale du paquet
complet restent à implémenter et tester avant toute mise en production.

## Validation automatique par défaut

1. Réception privée authentifiée, dédoublonnée, limitée en volume, sans VIN,
   export véhicule ni identifiant personnel dans la fiche. Une proposition
   est immédiatement enregistrée en pending_validation.
2. Évaluation automatique indépendante par le moteur de validation serveur :
   variante exacte, preuve du résultat, références vérifiées (CHARM, Chevrolet,
   GM et autres sources autorisées), cohérence, droits et confidentialité,
   classification du risque, recherche de contradictions et d'abus.
3. Si tous les contrôles aboutissent et que le risque est faible :
   auto_accepted, mise en file de publication. Pas de second clic humain.
4. Si un contrôle manque, si le résultat est contradictoire ou sensible :
   approval_required. Demander uniquement les précisions manquantes à
   l'utilisateur ou une revue indépendante par un expert selon le doute.
   Aucun partage collectif pendant cette phase. Réévaluer la fiche corrigée ;
   l'approbation humaine ne contourne jamais confidentialité/droits/sécurité.
5. Les contenus interdits sont rejetés, pas publiés. Même une confirmation
   utilisateur reste une observation communautaire, distincte d'une donnée
   constructeur. Aucune exécution ECU autorisée par la base de connaissances.

Le score du LLM n'est pas une preuve. Les indicateurs d'évaluation doivent être
dérivés par un évaluateur serveur fiable et non acceptés depuis le client.
Les décisions techniques critiques restent soumises à une revue qualifiée.
Pour les nouvelles fiches et les corrections, publier uniquement une version
minimisée relue par les contrôles ; ne jamais publier le texte privé brut,
l'identité du contributeur ou les données en clair sur GitHub.

## Synchronisation temps réel

- Serveur isolé : stockage privé transactionnel des propositions, état, file
  de publication et canal SSE/WebSocket authentifié ; aucun stockage diagnostic
  dans Firestore (règle #104 conservée).
- Le service de publication produit une nouvelle version chiffrée signée,
  éventuellement un delta après qualification du format. GitHub héberge
  exclusivement les paquets et manifestes publics non sensibles.
- Après publication vérifiée, une notification de nouvelle version réveille
  les clients connectés. Elle ne contient aucune fiche, clé ou donnée privée.
  Le client récupère le dernier manifeste authentifié, contrôle signature,
  séquence, hash, droits et clé, puis importe de façon atomique.
- Reconnexion : rattrapage de la dernière version, dédoublonnage des événements,
  une synchronisation à la fois, reprises bornées avec backoff. Hors ligne :
  conserver dernière base valide ; resynchroniser à la reconnexion.
- Pas de promesse de délai strict : validation, publication et réseau influent
  sur la latence. Android en veille dépend des mécanismes OS de notification
  et restrictions d'arrière-plan. Le téléchargement est automatique lorsque
  le client est en mesure de le faire.

## État réel

Les modules participation-policy.cjs, contribution-flow.cjs, validation-policy.cjs et sync-policy.cjs
implémentent la logique de décision et des contrats de service indépendants
de la plateforme. Tests unitaires Node écrits, non exécutés dans cette session.
Restent à implémenter et qualifier : adaptateur authentifié, stockage durable,
évaluateur IA/source, interface de confirmation et résolution des doutes,
publication et gestion des clés, service de notification et clients natifs.
Les callbacks de stockage sont des contrats, pas un stockage opérationnel.
Aucun déploiement, nouvelle ressource Firebase, secret ou publication de
connaissances privées n'a été effectué. La mise en service du transport devra
faire l'objet d'une estimation de coût et d'une validation d'infrastructure.
