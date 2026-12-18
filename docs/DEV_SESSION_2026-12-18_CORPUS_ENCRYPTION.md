# Journal de développement — 18 décembre 2026 — chiffrement du corpus

## Résultats vérifiés
- Workflow de chiffrement 50286998714 : succès. 296 fichiers, 235971985 octets originaux. Chiffrement AES-256-GCM via le codec existant, clé dérivée de KNOWLEDGE_QUEUE_KEY, téléchargement et déchiffrement de contrôle réussis.
- Commit e72bdc236ae9cad2d6cb585482d859e2bb38a3a6 : migration du corpus suivi par Git.
- Commit 72b1579009c63758935e812fc65863d175cd9528 : workflow d'archive chiffrée, release encrypted-corpus-50286998714-1.
- Commit 9f90baa4824b85738e2f981917579fa41ecf101d : restauration indépendante vers un arbre Git sans checkout de fichiers non vérifiés. Essai local sur fichiers binaires, JSON et vide ; arbre identique.
- Commit e32f5ba0017a66f5fe0518f7bff5d12cd0a1a358 : activation du corpus chiffré. Workflow 50294956017, succès ; restauration et comparaison avant retrait des données en clair de main. CORPUS.json contient uniquement le pointeur et l'empreinte du conteneur chiffré.
- Commit Knowledge e76b331b5dfaee0ce551a2b8206bb5858e621b76 : workflow de vérification des chemins autorisés. Exécution 50295414320, succès. Ce contrôle détecte les écarts ; il ne remplace pas une règle de protection de branche.
- Commit ad50c1baa5e38f5c46a005803d93440a59f29f93 : backup chiffré du Git bundle historique, restauration indépendante, puis remplacement atomique de main et des tags avec leases. Test local de réécriture sur dépôt de fixture avec tags léger et annoté : succès.

## Non encore validé
- Exécution historique 50295814585 : SUCCÈS. Bundle historique de 48361586 octets, restauration octet par octet et références identiques. Toutes les références main/tags pointent maintenant vers un commit racine unique 42cbb662f1085ffb1b9d9e2661822ea015f1519d ; zéro référence PR exposée. Vérification du dépôt : exactement un commit dans l'historique de main et une seule branche. Un ancien commit était néanmoins encore accessible directement par SHA via API après réécriture : purge physique par GitHub non confirmée. Backup chiffré : release encrypted-history-50295814585-1.
- Les objets GitHub non référencés, caches, éventuels forks et références PR peuvent survivre à une réécriture. Ne pas assimiler réécriture et effacement physique chez le fournisseur.
- Intégration de lecture du conteneur dans les clients et chaîne d'ingestion avant publication restent à terminer. Ne pas intégrer la clé serveur de file d'attente dans les applications.
- Ne pas recréer le corpus en clair dans Git. Aucun changement de Firebase, aucun Python, aucune branche supplémentaire.
