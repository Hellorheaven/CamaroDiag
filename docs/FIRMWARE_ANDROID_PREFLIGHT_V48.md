# V48 — Preflight firmware sur Android (PR #117)

Ce lot est une **préparation de téléchargement de banc** et non un système OTA opérationnel.
La préversion publique du connecteur 0.1.0 ne dispose que de PING/CAPS/STATUS, sans transport de mise à jour et sans identité cryptographique de carte.

## Livré dans le code

- Depuis l'écran **Mises à jour**, rechercher les préversions GitHub strictement identifiées par leur tag, commit source, nom de fichier, taille et empreinte SHA-256 publiée.
- Ne proposer que les deux images ESP32-S3 de banc connues, sans autre image ou paquet ECU.
- Télécharger une image de banc en cache privé, avec limite de taille, contrôles de longueur exacte et SHA-256, suppression des fichiers partiels en cas d'erreur.
- La découverte USB existante reste en lecture seule ; le bouton **Installer firmware** est inactif. Cette étape n'utilise aucune connexion véhicule, aucun flash physique.

## Ce qui manque avant d'autoriser un flash

1. Confirmer l'identité physique/révision/partition de la carte et un protocole USB dédié authentifié, sans s'en remettre au nom de produit USB.
2. Signer les images et le manifeste de distribution avec une clé éditeur dédiée, et vérifier sa clé publique épinglée dans Android ET dans le bootloader/firmware.
3. Définir un transfert de blocs numérotés et bornés avec acquittements, reprises sans duplication et interruption sûre.
4. Appliquer protections de version, support A/B ou récupération déterministe, vérification de l'image avant commutation, version après redémarrage.
5. Vérifier logiciellement les scénarios de rejet et, **uniquement quand le propriétaire le souhaite**, faire la recette sur carte isolée.

Le SHA-256 GitHub vérifié par le client est une intégrité de transport contre ses métadonnées HTTPS, **pas** la signature cryptographique du fabricant. Le client de banc n'est jamais une autorisation d'écriture physique. La V48 ne doit pas être annoncée avec « mise à jour firmware opérationnelle » avant tous les points précédents.

Aucun test matériel, aucune release APK V48 et aucun merge PR #117 ne sont exécutés par ce lot.
