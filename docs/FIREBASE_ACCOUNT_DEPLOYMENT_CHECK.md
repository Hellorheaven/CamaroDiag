# Recette Firebase — production camarodiag-e1ed1

Constat du 11/12/2026 : Auth OK, rôle propriétaire confirmé, adminListAccounts NOT_FOUND.
Les cinq fonctions sont exportées dans functions/index.js ; leur existence dans Git
ne prouve pas leur déploiement. Région attendue : europe-west1. Codebase : accounts.

## Vérification sans modification

Depuis la racine d'une révision approuvée, avec une identité Firebase disposant
des autorisations de lecture Cloud Functions :

```sh
firebase functions:list --project camarodiag-e1ed1
```

Vérifier la présence de adminGetAccount, adminListAccounts, getMyLicenseStatus,
adminUpdateAccount et checkConnectorFirstInstallOwner dans europe-west1.
Si la liste échoue, résoudre les permissions/API avant de conclure à l'absence
des fonctions. Ne pas confondre NOT_FOUND avec un refus IAM ou une licence.

## Déploiement distinct, uniquement après autorisation de production

Vérifier la révision du backend, les tests hors ligne, l'identité de déploiement,
les fonctions déjà présentes et les paramètres d'App Check. Depuis le dépôt :

```sh
node --test functions/*.test.js
firebase deploy --only functions:accounts --project camarodiag-e1ed1
firebase functions:list --project camarodiag-e1ed1
```

Ne pas utiliser --force ni accepter une suppression inattendue. Ne pas déployer
Firestore, Hosting ni modifier les rôles pour masquer l'erreur. Ne pas publier
de clés de service ou jetons. L'application doit ensuite relancer Firebase Tests
avec un propriétaire authentifié. Le test adminUpdateAccount utilise uniquement
une requête vide ; le refus attendu ne démontre pas une écriture réelle.
Le premier flash ne doit jamais être exécuté par cette recette.

Source : https://firebase.google.com/docs/cli et
https://firebase.google.com/docs/functions/locations.

État : aucune commande de production exécutée dans la PR #139 ; accès IAM et
déploiement restent à établir. Issue #118.
