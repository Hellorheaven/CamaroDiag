# Firebase accounts — recette et maîtrise des coûts (11/12/2026)

Projet camarodiag-e1ed1, europe-west1, Node.js 22, cinq callables v2.
Les cinq fonctions sont ACTIVE et la CLI Firebase les liste. Recette propriétaire :
Auth 1425 ms, adminGetAccount 722 ms, adminListAccounts 1127 ms,
getMyLicenseStatus 608 ms ; requête vide adminUpdateAccount refusée INVALID_ARGUMENT
513 ms ; premier flash refusé PERMISSION_DENIED 515 ms (session Google non récente).
Ces résultats ne démontrent ni écriture Firestore, ni succès du premier flash.

## Corrections en développement, non déployées

- minInstances=0 et maxInstances=3 pour chaque callable, soit 15 instances
  nominales au total. Ce plafond ne constitue pas un budget financier ni une
  protection absolue contre les appels abusifs. Ne pas imposer App Check aux
  clients Windows/Linux avant qualification des attestations.
- adminListAccounts accepte verifyFirestore=true, réservé au rôle privilégié
  authentifié : une lecture du document de licence de l'acteur, même absent,
  sans créer de document ni divulguer ses données. Réponse booléenne
  firestoreReadVerified ; absence de champ sur ancien backend = contrôle non
  démontré. Réponse false = contrôle en échec.
- Les règles Firestore versionnées refusent toutes lectures/écritures directes
  des clients. Vérifier séparément leur version déployée dans Firebase Console.
- Aucun changement des rôles, de la promotion gratuite, des comptes réels
  ou de la protection du premier flash. Aucun déploiement implicite.

## Recette réelle — uniquement compte de test dédié

Ne jamais utiliser un compte propriétaire existant comme cible de mutation.
Créer un compte ordinaire de test, vérifier son e-mail, puis :

1. Depuis le compte ordinaire, vérifier que les callables admin refusent l'accès.
   Vérifier la licence promotionnelle et la présence du document licenses/{uid}.
2. Depuis le propriétaire, retrouver le compte de test et confirmer le statut
   Firestore. Basculer sa licence à NON puis OUI ; relire depuis le compte
   ordinaire après actualisation explicite. Vérifier la persistance du refus.
3. Désactiver puis réactiver le compte de test ; vérifier le refus de connexion
   et la révocation de session. Révoquer les sessions séparément et confirmer
   qu'une reconnexion est requise.
4. Attribuer puis retirer le rôle administrateur au seul compte de test, vérifier
   que les deux alias historiques sont retirés et que les autres claims restent.
5. Avec le vrai compte propriétaire, se reconnecter via Google et relancer
   immédiatement le contrôle premier flash (5 minutes). Il doit confirmer
   l'éligibilité mais renvoyer firstInstallFlashAuthorized=false : le contrôle
   USB et d'intégrité local reste obligatoire. Aucun flash dans ce test.
6. Supprimer le compte de test uniquement après accord ; la politique actuelle
   conserve son document de licence historique. Ne pas modifier de compte réel.

## Dépendances

Le déploiement a résolu firebase-admin 13.10.0 et firebase-functions 6.6.0.
npm a signalé @firebase/util 1.15.4 exigeant Node >=24.12, uuid 9 obsolète,
neuf vulnérabilités modérées, et SDK Functions ancien. Le dépôt ne contient
pas de lockfile functions/package-lock.json à la révision inspectée.
Ne pas utiliser npm audit fix --force ni forcer une dépendance transitive
sans connaître sa chaîne exacte. Node 22 reste le runtime déclaré.

Sur un environnement disposant du registre npm, sans déployer :
```bash
cd functions
npm ls @firebase/util uuid firebase-admin firebase-functions --all
npm explain @firebase/util
npm run audit:production -- --json > /tmp/camarodiag-npm-audit.json
```
Analyser les avis et les chemins, sélectionner les versions compatibles Node 22,
générer et commiter le lockfile, vérifier npm ci et npm test ainsi que le chargement
réel des SDK. La campagne CI reste groupée conformément aux règles du dépôt.
Pas de modification des versions sans preuve de compatibilité. Ne pas publier
de jetons, identifiants de comptes ou journaux sensibles.

## Production

Vérifier minInstances=0, maxInstances=3 après un futur déploiement autorisé.
Conserver la politique de nettoyage Artifact Registry à un jour et une alerte
de budget de 1 EUR (alerte non bloquante). Les quotas gratuits ne garantissent
pas une facture nulle ; surveiller les coûts Auth, Firestore, Cloud Run,
Artifact Registry et logging. Aucune nouvelle fonction ni serveur permanent.
