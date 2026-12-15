# Recherche GMLAN — variation des octets CAN capturés (15/12/2026)

Le travail OpenDash distingue réponses diagnostic et trames spontanées ; cette implémentation est originale, sans dépendance au code externe.

- Inventaire hors ligne : groupes exacts par bus, CAN ID, largeur (11/29 bits) et sens. Pour chaque DLC valide (0 à 64), les octets sont comparés à la première trame capturée de même longueur. Positions variables en base zéro.
- Échantillons invalides (longueur >64, octets hors 0..255) : conservés dans le comptage brut, exclus de la variation. Aucune charge utile complète conservée dans les nouveaux résumés ; seuls compteurs et offsets sont produits.
- Un octet qui varie n'établit ni paramètre, ni échelle, ni service, ni contrôleur, ni périodicité. Les intervalles d'arrivée restent de simples observations.
- Android : relevé par longueur et adresse dans le panneau CAN brut, textes anglais/français. Aucun transport/écriture ECU ajouté.
- Régressions préparées et non exécutées : DLC distincts, détection par position, malformed CAN-FD. Qualification groupée à la release, aucune validation véhicule revendiquée.

À rapprocher ensuite de captures consenties et d'identifications ECU exactes avant proposition au corpus runtime.
