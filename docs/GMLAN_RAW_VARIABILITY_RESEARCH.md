# Recherche GMLAN — variation des octets CAN capturés (15/12/2026)

Le travail OpenDash distingue réponses diagnostic et trames spontanées ; cette implémentation est originale, sans dépendance au code externe.

- Inventaire hors ligne : groupes exacts par bus, CAN ID, largeur (11/29 bits) et sens. Pour chaque DLC valide (0 à 64), les octets sont comparés à la première trame capturée de même longueur. Positions variables en base zéro.
- Échantillons invalides (longueur >64, octets hors 0..255) : conservés dans le comptage brut, exclus de la variation. Aucune charge utile complète conservée dans les nouveaux résumés ; seuls compteurs et offsets sont produits.
- Un octet qui varie n'établit ni paramètre, ni échelle, ni service, ni contrôleur, ni périodicité. Les intervalles d'arrivée restent de simples observations.
- Android : relevé par longueur et adresse dans le panneau CAN brut, textes anglais/français. Aucun transport/écriture ECU ajouté.
- Régressions préparées et non exécutées : DLC distincts, détection par position, malformed CAN-FD. Qualification groupée à la release, aucune validation véhicule revendiquée.

À rapprocher ensuite de captures consenties et d'identifications ECU exactes avant proposition au corpus runtime.

## Définition dynamique 0x2C (étude OpenDash, 15/12/2026)

La documentation publique OpenDash décrit un enchaînement 0x2C suivi d'une activation de streaming sur un **Denso Opel Astra J** et l'émulateur SH705x livre des trames CAN brutes non-ISO-TP à GDS2. Il ne s'agit pas d'une qualification des moteurs ni des trames Camaro. La lecture hors ligne recense désormais les enveloppes TX 0x2C et RX 0x6C suffisamment longues, ainsi que les NRC 0x7F/0x2C de trois octets. Pas d'association de route, de format d'argument ou de fréquence ; aucun streaming n'est initié. Les trames comme 0xAA 0x04 restent uniquement dans l'inventaire brut.

Sources de méthode (code **non copié**) : https://github.com/PabloSoage/opendash ; https://github.com/PabloSoage/sh705x-emu .

Le libellé générique UDS `DynamicallyDefineDataIdentifier` a été ajouté pour le service standard 0x2C et son enveloppe positive 0x6C. Il s'agit uniquement d'un intitulé lors de la lecture de traces, pas d'une autorisation à exécuter ce service. Test source de cohérence requête/réponse/NRC préparé, non exécuté.

**Cas de longueur courte confirmé dans les références UDS** : une demande `2C 03` peut effacer les définitions dynamiques existantes sans DID précisé ; la réponse `6C` peut ne contenir que la sous-fonction. En conséquence, l'inventaire d'enveloppes capture les messages 0x2C/0x6C à partir de deux octets, sans déclarer leur sous-fonction, leur route, leur DID ou le succès d'exécution. Une trame d'un seul octet est ignorée. L'outil reste strictement hors ligne.

Référence de format : https://uds.readthedocs.io/en/stable/pages/knowledge_base/service.html#dynamicallydefinedataidentifier-0x2c et https://udsoncan.readthedocs.io/en/latest/_modules/udsoncan/services/DynamicallyDefineDataIdentifier.html . Tests synthétiques ajoutés sans les exécuter.

## Parité de lecture hors ligne Windows/Linux (15/12/2026)

Les inspecteurs de PDU assemblées `GmlanEnvelopePreview.cs` (Windows .NET) et `gmlan_envelope_preview.hpp` (Linux C++20) classent maintenant les requêtes observées `0x2C`, réponses candidates `0x6C` et réponses négatives `0x7F 0x2C` comme Android. Cas courts (`2C 03` et `6C 03`) conservés ; simple octet rejeté comme inconnu. Les contrôles existants n'associent pas les requêtes aux réponses et ne déduisent pas l'applicabilité. Les tests intégrés existants reçoivent les cas synthétiques ; exécution regroupée à la release.

## Préfixes bruts hors PCI ISO-TP (15/12/2026)

L'inventaire dénombre maintenant les trames valides non vides dont le premier demi-octet n'est pas de type PCI ISO-TP 0/1/2/3 (par ex. `AA 04` comme exemple **de laboratoire Opel**, pas comme message Camaro). Le compteur reste séparé par bus, ID, largeur et sens. Une trame peut être CAN brute, applicative sans PCI, ou un autre format ; aucun protocole, service, ECU, flux périodique ou fréquence n'est reconnu sur cette seule base. Test synthétique sur cas valides, vides, octets malformés et directions distinctes. Pas de nouvelle émission.

## Masques de bits variables (15/12/2026)

Pour chaque groupe identique bus/ID/format/sens/longueur, la comparaison produit maintenant un **OR des XOR par position** par rapport à la première trame valide. Exemple : `00,80,01,81` donne un masque `0x81` pour cet octet. Ce masque n'est **pas** une valeur de paramètre ni une preuve de bits codant un équipement. Les valeurs d'origine ne sont pas conservées dans le résumé. L'interface limite l'aperçu des masques aux douze premières positions ; les positions variables complètes restent connues en mémoire. Tests de régression ajoutés ; exécution groupée à la release.

## Comptage des transitions entre trames consécutives de même longueur (15/12/2026)

- Pour chaque bus, CAN ID, largeur, direction et DLC, compter à chaque position d'octet le nombre de différences **entre deux observations valides successives de ce même groupe** (la première n'a pas de prédécesseur). Les trames de longueurs différentes ou malformées ne changent pas la référence précédente du groupe.
- La valeur est le nombre de transitions observées et non une fréquence, un taux d'échantillonnage, une mesure de capteur ou une qualification de trame périodique. Une position peut changer plusieurs fois même si son masque XOR par rapport à la première trame est faible. Aucun octet véhicule n'est inclus dans la synthèse.
- Kotlin : analyse et affichage Android par groupe, 12 premières positions visibles ; tests synthétiques ajoutés (DLC entrelacés, valeurs invalides, transitions répétées). Tests non exécutés, vérification à la campagne groupée de 2.1.2. Aucun accès ECU, aucune dépendance externe ou copie de code tiers.

## Comparaison de deux historiques GDS2 92 octets sur les trois hôtes

L'aperçu Android accepte désormais deux buffers hexadécimaux *locaux* de 92 octets. L'opérateur doit sélectionner un même format candidat (`per-slot` ou `global`) et un même ordre d'octets (`be` ou `le`). Les dix emplacements sont comparés **position par position** ; les différences d'en-tête brut, de référence CAL à 32 bits, de CVN à 32 bits et d'octet final sont séparées. La position des emplacements commence à 1. Aucun VIN ou contenu brut n'est exporté par le résultat de comparaison.

Les inspecteurs natifs Windows et Linux prennent la même entrée facultative dans leur commande déjà existante :

```text
--inspect-gds-calibration-history per-slot|global be|le FIRST_DATA_HEX [SECOND_DATA_HEX]
```

- **Quatre arguments utilisateur** après le nom du programme (commande, format, ordre, premier buffer) : comportement historique d'aperçu du premier buffer, conservé.
- **Cinq arguments utilisateur** après le nom du programme (commande, format, ordre, deux buffers) : comparaison candidate, schéma `camarodiag-gds-calibration-history-comparison-v1`. Une entrée malformée ou trop longue donne une erreur sans repli vers des commandes J2534 ou ECU.
- L'onglet « Historique ECU / GMLAN » du pont Windows accepte aussi un second buffer facultatif. En mode messages GMLAN TX/RX, ce second champ est désactivé.
- Le résultat de comparaison contient des listes d'emplacements modifiés, sans les références CAL/CVN ni les valeurs brutes. Il ne prouve **ni ancienneté/reprogrammation, ni correspondance d'un firmware, ni capacité de flash**.

Seules les implémentations sources et les scénarios synthétiques sont enregistrés ; **aucun build, aucun test ni essai véhicule n'a été exécuté dans ce lot**. Les formats GDS2 et interprétations de ces buffers restent candidats, à qualifier sur les ECU concernés.
