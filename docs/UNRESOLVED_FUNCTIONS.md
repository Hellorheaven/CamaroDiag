# Fonctions présentes mais non opérationnelles — registre de correction

Ce fichier recense les fonctions exposées dans CamaroDiag qui ne réalisent pas encore l'action annoncée. Une entrée ne peut être clôturée qu'après correction et vérification du comportement réel. Une simple présence dans l'interface, un message d'information ou un test statique ne vaut pas fonctionnalité opérationnelle.

## Règle de traitement

Pour chaque commande, bouton ou fonction :
1. retrouver son point d'entrée (UI, CLI, API ou protocole) et son implémentation ;
2. vérifier le chemin d'exécution jusqu'à l'effet attendu ;
3. corriger la fonction si la cause et la solution sont établies ;
4. sinon, conserver ici une fiche précise avec les éléments manquants et la question à résoudre ;
5. ne jamais annoncer la fonction comme terminée tant que son résultat réel n'est pas vérifié.

Les restrictions d'accès fonctionnel relèvent uniquement du profil et de la licence. Les contrôles de validité technique ne doivent pas servir de verrou d'accès arbitraire : ils doivent empêcher une opération techniquement invalide ou non prise en charge d'être présentée comme réussie.

---

## CD-UNRESOLVED-001 — Banc de premier test d'écriture ECU sur émulateur

- **État :** NON FONCTIONNEL / À INTÉGRER
- **Point d'entrée :** `app/src/main/java/com/camarodiag/gen5/ui/FunctionalTestsScreen.kt`
- **Ressources :** `functional_first_write_bench_*` dans `app/src/main/res/values/strings.xml` et `app/src/main/res/values-fr/strings.xml`
- **Test associé :** `app/src/test/java/com/camarodiag/gen5/ui/FunctionalTestsQuickAccessTest.kt`
- **Comportement actuel :** le bouton dédié ouvre uniquement une boîte de dialogue informative. Il ne lance aucun banc de test, ne communique pas avec un émulateur ECU, ne transmet aucune écriture et ne vérifie aucune relecture.
- **Écart avec le résultat attendu :** le bouton doit ouvrir/exécuter un parcours de test d'écriture dédié sur l'émulateur ECU chargé avec le firmware fourni par l'utilisateur, indépendamment de « Tout exécuter » et des tests physiques du véhicule.
- **Éléments établis :** le simulateur OBD intégré `CamaroLfxObdSimulator.kt` est en lecture seule et n'est pas un émulateur de programmation ECU chargeant un firmware utilisateur. Il ne peut donc pas servir à prétendre réaliser ce test.
- **Cause du blocage :** aucune interface de communication exploitable avec l'émulateur ECU cible n'a encore été identifiée dans le code examiné. Le modèle d'émulateur, son logiciel et son transport ne sont pas connus.
- **Correction à réaliser :** rechercher d'abord une interface d'émulateur déjà présente dans le dépôt. Si elle existe, connecter le bouton au vrai parcours de test, implémenter l'échange, contrôler la réponse et effectuer une relecture indépendante du paramètre. Si aucune interface n'existe, créer un adaptateur dédié au transport réellement supporté, sans inventer de protocole ni de commande ECU.
- **Informations nécessaires si aucune interface n'est trouvée :** marque/modèle de l'émulateur, logiciel ou API/SDK, mode de communication (USB série, CAN, J2534 ou autre), format de chargement du firmware et documentation du protocole de test.
- **Critère de clôture :** depuis le bouton dédié, le test s'exécute réellement sur l'émulateur identifié, journalise la commande et la réponse, vérifie l'état obtenu par une lecture indépendante et restitue un résultat explicite. Aucun test physique du véhicule ne doit être déclenché par ce parcours.
- **Validation actuelle :** aucune exécution du banc, aucun test automatisé exécuté et aucune validation matérielle confirmée dans la session ayant introduit le bouton.
