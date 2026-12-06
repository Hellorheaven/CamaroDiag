# CamaroDiagConnectors ESP32-S3 v0.1.0 — banc uniquement / bench only

## Français

**Prototype logiciel non validé physiquement. Ne jamais brancher sur un véhicule ou un calculateur.** Le firmware actuel implémente la découverte USB ASCII ou CD/1 binaire et la maintenance USB-C. CAN, EEPROM, J2534 et les autres interfaces de diagnostic véhicule ne sont pas opérationnels dans ce prototype.

Profil de build : ESP32-S3 DevKitC-1 N8, flash 8 Mo. Les variantes ASCII et binaire sont proposées séparément sur GitHub. Vérifier la référence de la carte et le SHA source ; une compilation réussie ne vaut pas recette physique.

### Première installation

1. Télécharger sur GitHub l'archive first-install de la variante souhaitée, vérifier son SHA-256 dans `FIRST-INSTALL-SHA256.txt` puis extraire le dossier.
2. Isoler la carte du véhicule, brancher uniquement l'USB-C et entrer manuellement en mode ROM.
3. Dans CamaroDiag Android ou les ponts Windows/Linux, sélectionner le port, le dossier des quatre fichiers `bootloader.bin`, `partitions.bin`, `boot_app0.bin`, `firmware.bin` et leurs quatre fichiers `.sha256`.
4. Le compte Google propriétaire existant est contrôlé en direct via Firebase Auth. Aucun secret propre au firmware, permis signé ou clé par carte n'est demandé. Le programme vérifie le profil mémoire, la puce et la capacité JEDEC, la mémoire vierge et les SHA-256 source, puis compare les MD5 de la flash après écriture. Redémarrer manuellement uniquement après réussite.

### Mise à jour

Télécharger le fichier firmware binaire et son fichier `.sha256` individuel depuis GitHub. Débrancher la carte du véhicule et la redémarrer avec USB-C uniquement. Le premier message CDI/1 après le démarrage sélectionne le mode maintenance ; ne pas ouvrir la découverte avant la mise à jour. Choisir le fichier et son empreinte dans l'écran de mise à jour, confirmer et attendre la vérification. Aucun compte propriétaire ni clé n'est requis pour cette mise à jour ordinaire. Le firmware écrit la partition OTA inactive, relit son SHA-256 et ne la sélectionne au démarrage que si l'empreinte concorde. Le redémarrage et le contrôle fonctionnel sont manuels. Le slot précédent est conservé ; aucun rollback automatique n'est garanti par ce prototype.

Exemples Linux :
```sh
camarodiag-native --first-install-connector-firmware /dev/ttyACM0 ./esp32s3 --isolated
camarodiag-native --update-connector-firmware /dev/ttyACM0 firmware.bin firmware.bin.sha256 --isolated
```

Sous Windows, mêmes options avec `CamaroDiag.J2534Bridge.exe` et `COM5`. Sous Android, utiliser les boutons de l'écran des mises à jour et autoriser l'accès USB. En cas d'échec, ne pas redémarrer sans examiner le résultat ; conserver le mode ROM pour la récupération.

Après démarrage ASCII, envoyer `PING\n` à 115200 bauds ; réponse attendue : `PONG CamaroDiagConnectors 0.1.0`. La variante binaire utilise CD/1. Aucun résultat de découverte ne qualifie l'utilisation sur véhicule.

## English

**Unqualified development prototype for an isolated ESP32-S3 DevKitC-1 N8 board only. No vehicle connection.** The current ASCII and binary discovery builds support USB discovery and keyless USB maintenance, not CAN or vehicle-facing operations.

First installation: verify and extract the corresponding GitHub bootstrap archive; select the four standard binaries and individual SHA-256 files through the host's first-install screen. A live existing Firebase owner role is required. Native ROM identifies the chip and actual JEDEC flash capacity, verifies blank memory, programs the components and compares the MD5 of physical flash against the source. Restart manually after successful readback.

Ordinary update: download the binary and its individual SHA-256 file, disconnect from the vehicle and power-cycle the board on USB-C. The first CDI/1 request selects maintenance; do not use discovery first. Select the image and checksum and confirm. No firmware key or owner account is required. The inactive OTA slot is written and independently read back before activation. Restart manually and check operation. The previous slot is preserved, but automatic rollback and physical recovery have not been qualified.

All binaries and archives remain on GitHub. Software tests and compilation do not constitute hardware qualification.
