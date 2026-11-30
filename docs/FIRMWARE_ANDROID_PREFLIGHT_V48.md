# V48 — Premier flash et mise à jour ESP32-S3 (PR #117)

## Décision propriétaire du 30/11/2026

La recette physique est reportée : ne pas effectuer de flash matériel avant V48. Les parcours logiciels sur Android Kotlin, Windows C# et Linux C++20 (ARM/ARM64/x64), écrans et commandes doivent être développés et compilés. La PR reste ouverte. Les anciennes exigences CDFI/CDU/CDA de clés, signatures, nonces et provisionnement sont **supersédées** par la décision d'intégrité simple. Elles ne doivent pas être réintroduites. Les protections des opérations ECU et la signature APK Android ne sont pas concernées.

- Le connecteur est librement utilisable par tous les logiciels compatibles, sans compte Firebase ou licence CamaroDiag. Ne pas annoncer une interface tierce non implémentée.
- Premier flash officiel depuis les trois hôtes : compte propriétaire Firebase existant, claim `owner_functional_tests === true`, contrôlé en direct via le callable `checkConnectorFirstInstallOwner` (Firebase Admin SDK). Pas de liste parallèle, pas de rôle inventé. Le callable ne stocke rien et ne programme aucune carte ; il contrôle seulement les droits.
- Mises à jour ordinaires : aucun compte propriétaire, secret par carte, RSA, HMAC ou signature spécifique au firmware.
- Dans les deux cas, exclusivement USB-C natif, carte isolée du véhicule, confirmation utilisateur, profil matériel compatible, et comparaison des empreintes. Aucun accès ECU, Wi-Fi, BLE ou opération eFuse.

## Premier flash — profil Arduino ESP32-S3 DevKitC-1 N8

Le dossier extrait du ZIP GitHub contient quatre composants standards et leurs fichiers `.sha256` individuels :

| Fichier | Offset |
|---|---|
| bootloader.bin | 0x00000000 |
| partitions.bin | 0x00008000 |
| boot_app0.bin | 0x0000e000 |
| firmware.bin | 0x00010000 |

Le programme lit un snapshot borné, vérifie chaque SHA-256, la puce et les partitions. Le code ROM USB vérifie le modèle ESP32-S3 et lit la capacité JEDEC physique (SPI RDID 0x9f, registres SPI1 de la cible). Refuser si la capacité ne concorde pas avec le profil du bootloader, si la flash est non vierge ou protégée, si les droits sont perdus ou si la disposition ne correspond pas. Après confirmation et contrôle propriétaire en direct, écrire les quatre régions avec ACK, bootloader en dernier. Comparer le MD5 calculé localement au MD5 ROM des mêmes octets et à la relecture de la flash entière (zones non écrites à 0xff). Ne pas redémarrer automatiquement. Le succès est « mémoire vérifiée », pas « fonctionnement physique qualifié ».

Un ESP32-S3 vierge reste flashable par les outils ROM tiers : le droit propriétaire contrôle uniquement les applications CamaroDiag. Ne programmer aucune eFuse pour imposer un verrouillage matériel.

## Mise à jour ordinaire — CDI/1

Les trois hôtes chargent un fichier .bin et son .sha256 GitHub, vérifient SHA-256 et header ESP32-S3. Le protocole CDI/1 utilise une trame bornée (CRC32, ID, longueur, opcode) et un en-tête d'image de 36 octets (longueur + SHA-256). Les opérations sont begin, block, finalize, activate et cancel. Les blocs de 1024 octets sont séquentiels ; un ACK doit correspondre à l'ID, phase, séquence et nombre d'octets. Pas de reprise automatique ambiguë. Le firmware écrit uniquement la partition OTA inactive, valide l'image ESP-IDF, relit les octets et compare leur SHA-256. L'activation n'est permise qu'après égalité. Le slot antérieur reste intact ; ne pas annoncer de rollback automatique ou recette matérielle sans preuve.

Les deux variantes de découverte USB actuelles sélectionnent CDI/1 comme premier message après un démarrage à froid. Redémarrer la carte isolée sur USB avant l'update et ne pas lancer la découverte au préalable. Cette entrée est limitée au firmware de banc actuel qui n'initialise aucune interface véhicule ; un futur firmware véhicule devra isoler/désactiver réellement les transceivers dans son mode maintenance, sans introduire de clés inutiles.

## Distribution et usage

GitHub Actions/Release uniquement : binaires et SHA-256 individuels, ZIP complets et SHA-256 d'archive. Firebase Auth uniquement pour comptes/droits existants. Voir [guide utilisateur](../connectors/docs/user/flasher-prototype-esp32s3.md). Les APK conservent leur signature Android de production.

CLI identiques sur Windows et Linux :
```text
--first-install-connector-firmware PORT COMPONENT_DIRECTORY --isolated
--update-connector-firmware PORT firmware.bin firmware.bin.sha256 --isolated
```

Les chemins de production doivent être validés avec les vrais projets Android/Windows/Linux et le build ESP32-S3, ainsi que les fixtures sans matériel : fichier corrompu, MD5/SHA-256 flash divergent, mauvais profil ou capacité, propriétaire absent pour le premier flash, annulation, séquence/ACK erronés. Les clés de test historiques éventuelles ne constituent pas un mécanisme nécessaire à l'installation. Retirer les moteurs historiques non utilisés après validation de la migration. Ne pas fusionner la PR ni annoncer V48 publiée sans APK signé et disponibilité vérifiée.

Références Espressif : [protocole ROM ESP32-S3](https://docs.espressif.com/projects/esptool/en/latest/esp32s3/advanced-topics/serial-protocol.html), [OTA ESP-IDF](https://docs.espressif.com/projects/esp-idf/en/release-v4.4/esp32s3/api-reference/system/ota.html).
