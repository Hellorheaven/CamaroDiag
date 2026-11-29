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

## Nouvelle directive propriétaire — initialisation réservée à deux comptes, 29/11/2026

**Périmètre non négociable :** la toute première installation du firmware sur une carte **ESP32-S3 vierge** et les mises à jour ultérieures du firmware **CamaroDiagConnectors** doivent être prises en charge depuis **trois clients** : l'application Android (Kotlin), le pont Windows (C#) et le pont Linux (C++20 ARM/ARM64/x64), **uniquement par câble de données USB-C**. Ni Wi-Fi, ni BLE, ni J2534, ni réseau automobile ne peuvent être utilisés pour transférer l'image sur le connecteur. L'ordinateur n'est **pas** un outil de récupération seulement : ses deux ponts sont des voies de premier flash et d'update à part entière.

**Autorisation propriétaire sur l'initialisation :** seul le propriétaire du projet peut demander le **premier flash** depuis l'un de ces trois clients, au moyen de **l'un de ses deux comptes autorisés** (deux identités du même propriétaire, pas « deux validations simultanées »). Les identifiants stables de ces deux comptes ne sont pas fournis dans cette directive : ne jamais en inventer, ne pas déduire d'un nom d'utilisateur, e-mail libre, rôle GitHub ou simple login local et ne jamais incorporer d'identifiant personnel, secret ou clé privée au dépôt. Le registre des deux comptes autorisés doit être sécurisé côté service d'autorisation, administré exclusivement par le propriétaire, **refuser par défaut** tant qu'il n'est pas effectivement configuré, et fournir une preuve d'autorisation de courte durée, limitée à l'opération FIRST_INSTALL, au modèle de carte et au paquet signé ; journaliser les refus sans secrets. Un tiers et un compte authentifié non autorisé doivent être refusés avant toute écriture. Une session autorisée pour diagnostic ou mise à jour normale ne donne jamais automatiquement le droit FIRST_INSTALL.

**Limite physique fondamentale :** sur une ESP32-S3 réellement vierge, le chargeur ROM de fabrication peut être accessible via USB avant installation de notre firmware. Aucun contrôle d'accès ajouté à une application Android/Windows/Linux ne peut garantir qu'une personne disposant physiquement de cette carte ne puisse utiliser **un autre outil** pour écrire sa flash. L'exclusivité **matérielle**, si exigée contre les outils externes, implique un processus de préprovisionnement en usine et les protections matérielles du silicium (p. ex. secure boot/eFuses et politique du mode de téléchargement), avec analyse de récupération et approbation spécifique **avant** toute gravure irréversible. Ne pas prétendre cette exclusivité effective tant qu'une carte vierge n'a pas été provisionnée/qualifiée selon cette chaîne.

**Architecture :** premier flash par protocole USB du chargeur ROM ou dispositif de bootstrap qualifié, et mise à jour du firmware déjà installé par protocole d'update USB dédié ; les deux doivent être disponibles sur les trois hôtes. Pour les cartes vierges, un simple firmware.bin ne suffit pas nécessairement : déployer le bundle complet, décrire offsets/bootloader/table de partitions/app et identifier physiquement révision/capacités. Vérifier manifeste, provenance cryptographique, version et compatibilité ; aucun paquet ECU. La vérification SHA-256 GitHub n'est pas une signature éditeur et ne constitue pas une autorisation. Les tests sur matériel restent à la discrétion du propriétaire et aucune protection eFuse ne doit être activée sans son accord explicite.

**Acceptation** : tests logiciels de refus FIRST_INSTALL sur compte absent, compte tiers, signature invalide, profil carte invalide, version incompatible, paquet altéré, autorisation expirée ou réutilisée ; succès conditionné à chacun des deux comptes enregistrés, sur chacune des trois plateformes, avec chemin USB-C exclusivement. Tester séparément flash initial et mise à jour ; ne pas annoncer la fonctionnalité complète sur la base de tests simulés. **La PR #117 reste ouverte.**
