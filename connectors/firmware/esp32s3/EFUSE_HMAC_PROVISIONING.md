# Provisionnement HMAC eFuse — ESP32-S3

## But et périmètre

Le backend natif peut utiliser le périphérique HMAC matériel de l'ESP32-S3. La clé est stockée dans un bloc eFuse avec le purpose **HMAC_UP** ; le firmware appelle uniquement `esp_hmac_calculate()`. La clé n'est jamais embarquée dans le dépôt, l'image firmware ou un fichier de configuration.

Référence API : ESP-IDF 4.4.7, `esp_hmac_calculate(hmac_key_id_t, message, message_len, hmac)`, SHA-256, blocs HMAC_KEY0 à HMAC_KEY5. Le purpose du bloc doit être HMAC_UP (valeur 8). Voir la documentation Espressif ESP32-S3 HMAC v4.4.7.

## Règles impératives

- Le choix du bloc eFuse est un paramètre de profil de fabrication (`CD_HMAC_EFUSE_KEY_ID`) ; aucun bloc n'est sélectionné par défaut.
- Générer une clé aléatoire indépendante de 256 bits par connecteur, hors ligne et sur poste de provisionnement contrôlé.
- Provisionner la même clé dans le magasin de credentials protégé de l'hôte autorisé. Le secret ne doit jamais transiter dans les journaux, les arguments de ligne de commande, les tickets ou le dépôt.
- Programmer le bloc eFuse choisi avec le purpose HMAC_UP uniquement après vérification de l'identité de la carte et du numéro de série de fabrication.
- Vérifier le HMAC par challenge connu avant de verrouiller les permissions de lecture/écriture eFuse. Les opérations de verrouillage sont irréversibles : elles exigent une procédure de fabrication dédiée, une double vérification humaine et un enregistrement de traçabilité sans secret.
- Après verrouillage, vérifier que le calcul HMAC fonctionne encore et qu'une lecture logicielle du secret est impossible.
- Un bloc absent, déjà utilisé, mal configuré ou non verrouillé selon la politique de fabrication doit conduire à un refus d'admission. Aucun fallback vers une clé logicielle.
- Une perte de credential hôte nécessite une procédure de révocation/remplacement hors bande ; ne jamais réécrire automatiquement un bloc eFuse ni réinitialiser la génération depuis le firmware.

## Liaison au protocole CU/1

`Esp32S3EfuseHmac` préfixe chaque message avec un domaine constant et la génération de credential fournie par le propriétaire local, puis demande le HMAC matériel. La génération n'est pas acceptée depuis les octets USB. La même construction doit être reproduite par le client hôte.

Le helper ne réalise pas le provisionnement, ne déclare pas une carte qualifiée et ne fournit ni identité USB ni consentement opérateur. Ces preuves restent à fournir par le service de confiance de la carte. Le HMAC matériel ne remplace ni Secure Boot, ni Flash Encryption, ni les protections anti-rollback.

## Statut

Le helper est ajouté dans `src/esp32s3_efuse_hmac.h`. Le code est volontairement inerte tant que `CD_HMAC_EFUSE_KEY_ID` n'est pas défini. Aucune clé eFuse n'a été programmée ; aucune opération irréversible n'a été exécutée. Le protocole de provisionnement est une spécification de fabrication à implémenter et à vérifier sur carte dédiée.
