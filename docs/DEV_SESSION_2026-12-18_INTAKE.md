# Knowledge — ajout chiffré du 18 décembre 2026

L’ancien workflow relisait les fichiers suivis du dépôt public après migration. Cette source ne contient plus l’arborescence privée. Le nouveau traitement repart de l’archive désignée par CORPUS.json, contrôle sa taille et son SHA-256 puis restaure les enveloppes authentifiées.

## Import sous Windows

Depuis CamaroDiag à jour avec Node 22 et GitHub CLI authentifié, lancer une première fois **Encrypted Knowledge intake** sur main avec le champ batch vide. Copier uniquement la clé publique du résumé de cette exécution de confiance. La conserver localement et renouveler cette opération si KNOWLEDGE_QUEUE_KEY change.

```powershell
$env:KNOWLEDGE_INTAKE_PUBLIC = 'REMPLACER_PAR_LA_CLE_PUBLIQUE'
node knowledge/network/corpus-intake.cjs send "D:\Lots\Camaro"
```

Utiliser un dossier dédié hors des dépôts. Tous ses fichiers, y compris cachés, sont inclus. Limite de 1 000 fichiers et 128 Mio en comptant les chemins et en-têtes. Ne jamais déposer les originaux dans GitHub. Les envois Git directs restent possibles et exposeraient immédiatement leur contenu.

Le client chiffre les chemins et les octets avant transfert avec X25519 éphémère, HKDF-SHA256 et AES-256-GCM. Il crée un brouillon chiffré dans Knowledge puis demande explicitement le traitement sur CamaroDiag. Il faut les droits de création de release sur Knowledge et de lancement du workflow sur CamaroDiag. La clé publique ne prouve pas l’identité de l’expéditeur. Réserver ces droits aux opérateurs autorisés.

Attendre la fin avant le lot suivant. En cas d’interruption après transfert, reprendre avec le tag intake-… affiché dans le champ batch. Contrôler le résultat avant de supprimer les originaux locaux. Les brouillons et archives précédentes restent chiffrés. Un lot déjà intégré aux mêmes chemins est ignoré. Renommer tout fichier différent en conflit.

## Journal

- corpus-intake.cjs réutilise queue-envelope-codec.cjs, restore-corpus-snapshot.cjs et migrate-corpus-snapshot.cjs. Les ajouts restent sous pending/ en attente de classement. Le contrôle final compare les arbres Git avant publication.
- knowledge-corpus-encryption.yml utilise exclusivement workflow_dispatch. Le jeton KNOWLEDGE_REPO_TOKEN doit permettre la mise à jour de CORPUS.json sur main. Le fichier est mis à jour avec son SHA précédent après comparaison de l’archive téléchargée. Un échec de mise à jour peut laisser une release chiffrée non référencée.
- corpus-intake.test.cjs validé localement sur données synthétiques avec restauration octet par octet, nom Unicode, fichier vide, mauvaise clé, altération, répétition et conflit. Simulation locale des commandes du workflow réussie avec GitHub simulé.
- Aucun lot réel traité pendant ce développement. Au premier import, vérifier les droits, le bilan des fichiers et la nouvelle référence publiée. Aucun changement des tests automatiques de release.
