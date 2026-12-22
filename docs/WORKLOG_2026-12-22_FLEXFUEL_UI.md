# CamaroDiag 2.1.2 — 22 décembre 2026 — interface FlexFuel FR/EN

## Chantier en cours

Poursuite du chantier fonctionnel FlexFuel #52 sur la branche existante `chore/unified-ci` / PR #139. Cette évolution concerne la cohérence de l'interface et de ses preuves ; elle ne constitue ni une clôture du chantier FlexFuel ni une qualification de programmation ECU.

## Résultat développé

- Le panneau d'audit d'identité FlexFuel LFX 2012 utilise désormais des ressources Android pour ses messages FR/EN : route GMLAN, disponibilité des lectures, relevés VAT 20A3/4D04, identité avant/après, DID C0, lecture mémoire, familles E39/E39A, rapprochement CAL ID/CVN/OS et provenance documentaire.
- Les libellés, avertissements et résultats dynamiques de ce panneau ne dépendent plus d'une sélection manuelle de langue ni de chaînes FR/EN codées en dur. La locale Android choisit la ressource.
- Le panneau de recommandation du capteur éthanol utilise également des ressources FR/EN pour les références, le périmètre fournisseur, les limites de compatibilité, les liens et l'avertissement de sécurité avant achat.
- La ligne du panneau de contexte moteur utilise une ressource formatée FR/EN au lieu d'une concaténation codée en dur.
- Les tests de non-régression contrôlent dynamiquement la présence des ressources de chaque panneau dans les deux langues et la parité des paramètres de format. Ils vérifient aussi l'absence de prose IHM codée en dur dans les trois panneaux et l'absence de clés XML dupliquées.

## Fichiers concernés

- `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt`
- `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelSensorRecommendationPanel.kt`
- `app/src/main/java/com/camarodiag/gen5/ui/FlexFuelOperatingContextPanel.kt`
- `app/src/main/res/values/flexfuel_identity_audit_strings.xml`
- `app/src/main/res/values-fr/flexfuel_identity_audit_strings.xml`
- `app/src/main/res/values/flexfuel_sensor_strings.xml`
- `app/src/main/res/values-fr/flexfuel_sensor_strings.xml`
- `app/src/test/java/com/camarodiag/gen5/ui/FlexFuelSnapshotWiringTest.kt`

## Contrôles effectués

- Relecture statique des trois panneaux et des quatre fichiers de ressources.
- Vérification automatisée par lecture des sources GitHub : 100 clés référencées par les trois panneaux, aucune clé manquante en anglais ou en français, aucun écart de paramètres de format entre les deux locales.
- Le panneau identité conserve seulement les termes techniques `LFX`, `CALID` et `CVN` comme littéraux ; les textes utilisateur sont externalisés.
- Les tests de parité sont ajoutés mais **pas exécutés**. Aucun Gradle, compilation Android, CI, campagne release ou essai physique n'a été lancé.

## Limites fonctionnelles inchangées

- Les observations GMLAN 20A3 / 4D04 et les lectures mémoire restent des preuves de lecture, pas une sémantique complète de paramètre ni une preuve d'activation.
- L'état FlexFuel actif/inactif reste indéterminé tant qu'une preuve qualifiée n'existe pas.
- Aucun profil de programmation E39/E39A OS 12648907 n'est ajouté ; aucune écriture, activation, désactivation, flash ou restauration physique n'est autorisée par ce travail.
- La comparaison binaire reste une analyse hors véhicule ; aucune valeur de fichier n'est transformée en DID ou adresse runtime.

## Git et suite

- HEAD du code de l'interface : `bfb8650ae1a788f1ba9a91e7f338bcc7cb458fd9` ; contrôles de non-régression complémentaires ajoutés ensuite sur la même branche.
- PR #139 : ouverte, brouillon, non fusionnée.
- Branches simultanées : `main` et `chore/unified-ci` uniquement.
- Aucun tag, merge, release, changement Firebase ou modification du dépôt Knowledge.
- Suite du chantier : poursuivre les critères fonctionnels FlexFuel 2.1.2 à partir des preuves et contrats déjà présents ; ne pas déclarer l'activation réelle terminée sans définition OEM et qualification matérielle exactes.
