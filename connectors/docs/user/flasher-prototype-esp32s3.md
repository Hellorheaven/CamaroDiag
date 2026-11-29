# CamaroDiagConnectors ESP32-S3 v0.1.0 — banc uniquement / bench only

## Français

**Prototype de développement non validé sur matériel. Ne jamais brancher sur un véhicule, un calculateur ou son alimentation.**
Ce firmware réalise uniquement la découverte USB `PING`, `CAPS` et `STATUS`. Il n'active ni CAN, ni EEPROM, ni flash ECU, ni J2534.

**Matériel visé** : ESP32-S3 DevKitC-1 ; le fichier PlatformIO du projet ne garantit aucune compatibilité avec une carte personnalisée CamaroDiagConnectors. L'identité déclarée par USB n'est pas une preuve d'authenticité.

Deux images incompatibles entre elles sont fournies :
- `CamaroDiagConnectors-esp32s3-0.1.0-firmware.bin` : commandes USB ASCII (115200 bauds).
- `CamaroDiagConnectors-esp32s3-binary-discovery-0.1.0-firmware.bin` : protocole expérimental binaire CD/1.

**Avant flash** : vérifier le SHA-256 indiqué dans `SHA256SUMS.txt`, l'origine du dépôt GitHub, le `SOURCE_SHA` dans `BUILD-INFO.txt`, et surtout la référence physique ESP32-S3 DevKitC-1. Aucun flash à travers l'application Android n'est pris en charge. La publication d'un `.bin` ne prouve ni validation physique ni possibilité de récupération en cas d'échec.

**Flash conseillé pour une carte de développement isolée**, par câble USB et PlatformIO : partir du commit indiqué dans `BUILD-INFO.txt`, puis :

```sh
git clone https://github.com/Hellorheaven/CamaroDiag.git
cd CamaroDiag
git checkout <SOURCE_SHA>
python -m pip install platformio==6.1.18
# Version ASCII :
pio run -d connectors/firmware/esp32s3 -e esp32s3 -t upload
# OU version binaire : ne flasher qu'une variante à la fois
pio run -d connectors/firmware/esp32s3 -e esp32s3-binary-discovery -t upload
```

Cette méthode compile depuis le SHA connu et confie au profil PlatformIO les composants d'amorçage et offsets de flash. Le `firmware.bin` téléchargeable est fourni pour vérification et pour les outils spécialisés maîtrisant la disposition mémoire exacte ; ne pas supposer qu'il suffit à flasher une carte vierge. Brancher le câble USB uniquement à une carte de développement **hors véhicule**. En cas d'erreur, arrêter et examiner le journal ; ne pas improviser les adresses flash.

**Vérification après démarrage** : sur la variante ASCII, envoyer `PING\n` via le port USB CDC configuré à 115200 bauds ; la réponse attendue est `PONG CamaroDiagConnectors 0.1.0`. La variante binaire nécessite le client CD/1 compatible et ne doit pas être interrogée en ASCII. Cette vérification n'autorise aucune connexion au véhicule.

## English

**Unqualified development prototype for an isolated ESP32-S3 DevKitC-1 board only. Do not connect it to a car, ECU, or vehicle power.**
Only USB read-only discovery (`PING`, `CAPS`, `STATUS`) exists; CAN and other vehicle-facing functions are disabled. ASCII and binary discovery builds are mutually exclusive. This is **not** an Android OTA update.

Verify the downloaded SHA-256 hashes and exact source commit in `BUILD-INFO.txt`. For physical flashing, use the pinned PlatformIO environment in that commit with `pio run -d connectors/firmware/esp32s3 -e esp32s3 -t upload` (or `esp32s3-binary-discovery`, but never both). PlatformIO selects the required boot components and offsets. The standalone `.bin` does not guarantee a complete blank-device flash. A successful software build is not evidence of electrical qualification or recovery ability.

## Complete unsigned bootstrap artifacts

The GitHub Actions artifact named `CamaroDiagConnectors-first-install-unsigned-<commit>` contains separate archives for the ASCII and binary discovery builds, each with the four bootstrap components, offsets and checksums. These are development packages only. They do not contain a signed FIRST_INSTALL permit, do not qualify a physical board and must not be treated as production installation bundles.
