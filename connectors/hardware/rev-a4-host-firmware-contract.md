# CamaroDiagConnector — contrat matériel et firmware hôte rev-A4

Statut : document de conception, non qualifié sur matériel. Cette note complète la spécification du connecteur hôte rev-A4 ; elle ne fige pas les empreintes, le brochage de cavités du faisceau ni les sorties automobiles.

## 1. Périmètre et responsabilités

| Élément | Responsabilité | Interdictions |
|---|---|---|
| Android / PC | Client de diagnostic et interface opérateur | Ne pas contourner les autorisations du contrôleur |
| SBC Linux optionnelle | Services hôte, compatibilité logiciels tiers, routage vers l'ESP32-S3 | Ne pas commander directement les sorties automobiles |
| ESP32-S3 | USB/BLE/Wi-Fi selon révision, courtier de session hôte, protocole hôte, surveillance de liaison | Ne pilote pas TXD automobile, SAFE_PERMIT, alimentation ECU ni VPROG |
| STM32G4 | Contrôle déterministe des états matériels, interverrouillages et interfaces de bas niveau selon profil qualifié | Ne pas accepter une autorisation implicite issue d'une simple connexion hôte |
| Étages/transceivers | Interface électrique véhicule ou banc, uniquement lorsqu'un profil matériel est qualifié | Inactifs au démarrage, reset, défaut ou perte d'autorisation |

Une seule session maître est admise à la fois. L'ESP32-S3 arbitre l'hôte actif et relaie les demandes autorisées ; il ne devient pas l'autorité physique. Le STM32 et les interverrouillages matériels gardent la maîtrise des sorties sensibles.

Le Raspberry Pi est facultatif. Android ou un PC doivent pouvoir dialoguer directement avec l'ESP32-S3 sans SBC. L'adaptateur Pi reste passif et ne doit pas créer de chemin d'alimentation vers la base.

## 2. Contrat électrique du lien SBC

Le premier adaptateur Pi 2/3 utilise UART0/PL011 3,3 V et RTS/CTS :
- Pi J8 pin 8 / GPIO14 TXD0 vers HOST_TX ;
- Pi J8 pin 10 / GPIO15 RXD0 depuis HOST_RX ;
- Pi J8 pin 11 / GPIO17 RTS0 vers HOST_RTS ;
- Pi J8 pin 36 / GPIO16 CTS0 depuis HOST_CTS ;
- masses communes sur plusieurs contacts.

Les contacts +5V_HOST 3/4 restent NC ; le Pi reçoit son alimentation séparée par son entrée USB. Aucun 5 V n'est injecté dans le header GPIO. La console série Linux doit être désactivée et les quatre GPIO réservées au lien CamaroDiag pendant la session.

### Faisceau 20 voies — règle de gel

Les dessins fabricants SD-43025-002 et SD-43045-005 confirment le réceptacle 43025-2010 20 voies et le header vertical traversant 43045-2013 20 voies. Le dessin SD-43030-XXXX classe 43030-0002 comme contact femelle 20–24 AWG, finition B or sélectif. Cette finition correspond au header 43045-2013 finition B : 0,381 µm d'or sélectif sur la zone de contact et étain sur la terminaison. Le candidat initial 43030-0001 (contact étamé) est écarté pour cette combinaison. Les trois références sont cohérentes en nombre de circuits, séries et finition de contact.

| Contact logique CamaroDiag 2×10 | Signal | Traitement côté adaptateur Pi |
|---:|---|---|
| 1, 2, 11, 12, 19, 20 | GND | Retours de masse |
| 5 | HOST_TX | GPIO14 / TXD0 |
| 6 | HOST_RX | GPIO15 / RXD0 |
| 7 | HOST_RTS | GPIO17 / RTS0 |
| 8 | HOST_CTS | GPIO16 / CTS0 |
| 9 | HOST_PRESENT_N | Relié à GND sur adaptateur Pi |
| 10 | HOST_WAKE_N | NC sur cette première révision |
| 13 | HOST_ID0 | Strap d'identification, codage à définir |
| 14 | HOST_ID1 | Strap d'identification, codage à définir |
| 3, 4 | +5V_HOST | NC |
| 15–18 | Réservés | NC |

**Repérage de cavités Micro-Fit 20 voies (vue face d'accouplement du réceptacle câble 43025-2010, regard dans les alvéoles, avec le repère du circuit 1 en bas à gauche) :** rangée basse de gauche à droite = cavités 1 à 10 ; rangée haute de gauche à droite = cavités 11 à 20. Le dessin du header 43045-2013 en vue côté composants est le miroir horizontal : rangée basse de gauche à droite = 10 à 1 ; rangée haute de gauche à droite = 20 à 11. Le circuit 1 est identifié sur le corps par nervure ou symbole « 1 » selon l'outillage ; ne pas se fier uniquement au verrou. Pour ce faisceau, le plan logique utilise une correspondance directe cavité Micro-Fit N ↔ contact fonctionnel CamaroDiag N (1 à 20).


### Plan de cavités 20 voies — correspondance logique directe

| Cavité Micro-Fit | Contact logique 2×10 | Signal |
|---:|---:|---|
| 1 | 1 | GND |
| 2 | 2 | GND |
| 3 | 3 | +5V_HOST — NC |
| 4 | 4 | +5V_HOST — NC |
| 5 | 5 | HOST_TX |
| 6 | 6 | HOST_RX |
| 7 | 7 | HOST_RTS |
| 8 | 8 | HOST_CTS |
| 9 | 9 | HOST_PRESENT_N |
| 10 | 10 | HOST_WAKE_N — NC côté adaptateur Pi |
| 11 | 11 | GND |
| 12 | 12 | GND |
| 13 | 13 | HOST_ID0 |
| 14 | 14 | HOST_ID1 |
| 15–18 | 15–18 | NC |
| 19 | 19 | GND |
| 20 | 20 | GND |

Vue face d'accouplement du boîtier câble femelle, regard dans les alvéoles, repère circuit 1 en bas à gauche :

```
HAUT :  11  12  13  14  15  16  17  18  19  20
BAS  :   1   2   3   4   5   6   7   8   9  10
```

Vue côté composants du header mâle vertical monté sur PCB, vue du dessus :

```
HAUT :  20  19  18  17  16  15  14  13  12  11
BAS  :  10   9   8   7   6   5   4   3   2   1
```

Cette correspondance fixe les cavités Molex par rapport aux numéros fonctionnels. Le connecteur standard côté base est désormais sélectionné : header 43045-2013 ; le dessin SD-43045-005 donne la vue côté composants et le repère du circuit 1. Le plan de fabrication du faisceau doit encore reprendre ces deux vues et préciser les longueurs/sections de fils. Le faisceau doit être contrôlé contact par contact par le fabricant. Références de dessins : Molex SD-43025-002, SD-43045-005 et SD-43030-XXXX.

Le faisceau doit être livré entièrement serti en usine. Le fabricant doit contrôler la rétention des contacts et la continuité de chaque voie, ainsi que l'absence de court-circuit entre voies et vers les alimentations. Les cavités NC restent isolées et ne sont pas raccordées « par commodité ». La section de fil et la longueur restent à choisir après vérification du terminal, de la tenue mécanique, du débit série et de l'environnement CEM.

## 3. Identification de l'adaptateur

HOST_PRESENT_N indique uniquement la présence électrique de l'adaptateur. HOST_ID0/1 permettent d'identifier le type d'adaptateur, pas d'authentifier la SBC ni de prouver sa provenance.

Règles :
1. présence absente, état instable ou code ID inconnu : pas d'admission de session SBC ;
2. code ID reconnu : charger le profil logiciel correspondant, puis vérifier les capacités UART réellement disponibles ;
3. une discordance entre ID matériel, profil demandé et capacités détectées entraîne un refus fermé ;
4. l'ID ne donne aucune autorisation CAN, K-Line, alimentation ECU ou programmation.

Le codage des deux straps et les résistances de rappel doivent être définis avant le schéma final. Les entrées doivent avoir un état déterministe pendant reset et lorsque l'adaptateur est retiré.

## 4. Contrat firmware hôte — états

Le firmware ESP32-S3 doit exposer un automate de session indépendant des états des transceivers :

1. **BOOT_SAFE** : toutes les demandes de sortie sont inactives ; aucune session restaurée automatiquement.
2. **DISCOVERY** : annonce version, identifiant de carte, transports hôtes et capacités logicielles réellement compilées ; aucune commande véhicule.
3. **HOST_PRESENT** : présence et profil d'adaptateur contrôlés ; aucun droit d'action implicite.
4. **SESSION_GRANTED** : un seul hôte maître possède un jeton de session volatile et une échéance.
5. **REQUEST_PENDING** : demande bornée transmise au contrôleur de sécurité ; l'ESP32 ne modifie pas les sorties matérielles.
6. **SESSION_CLOSING** : arrêt demandé, attente d'un état d'arrêt confirmé par le propriétaire matériel.
7. **FAULT_LOCKED** : erreur de transport, perte de heartbeat, incohérence d'identité ou arrêt non confirmé ; aucune nouvelle session tant que l'état sûr n'est pas rétabli et constaté.

Le redémarrage, la déconnexion USB, la perte UART, l'expiration du heartbeat ou le changement d'hôte invalident le jeton de session. Ils ne doivent jamais réactiver une session précédente.


## 4 bis. État du code de session hôte existant

Le dépôt contient déjà `host_interface_policy.h` et `host_session_arbiter.h`, ainsi qu'un fichier de tests natifs dédié. Leur portée actuelle est limitée :
- la politique filtre une admission de lecture selon qualification, demande utilisateur, authentification pour les interfaces natives, profil exact, stabilité électrique et allowlist de lecture ;
- l'arbitre donne un propriétaire unique et un numéro de génération local, bloque les acquisitions concurrentes et peut verrouiller la récupération ;
- le numéro de génération est un garde contre les callbacks obsolètes, pas un secret ni une authentification ;
- l'arbitre ne possède pas encore de heartbeat, de bail temporel, de détection de déconnexion ou de protocole de transport ;
- il n'effectue aucune E/S matérielle et ne communique pas avec les STM32 ;
- le `main.cpp` ESP32-S3 actuel exécute la découverte USB ASCII ou CD/1 selon l'environnement PlatformIO ; il n'intègre pas encore cet arbitre dans un service hôte.

Il s'agit donc d'une base logique existante, pas d'un broker matériel opérationnel. Ne pas annoncer USB natif, radio, UART SBC ou J2534 comme transports effectivement intégrés tant que chaque runtime et sa liaison avec le propriétaire matériel n'existent pas. Le firmware de découverte CD/1 reste public et sans accès cible.

## 5. Contrat de messages

Le lien SBC ↔ ESP32-S3 doit utiliser le protocole binaire versionné CH/1, distinct de la découverte USB CD/1 et du flux de preuves J1979 CJ/1. La proposition de trame, les types de messages, les séquences, les règles de bail et les défauts sont documentés dans [host-link-ch1.md](../protocol/host-link-ch1.md). CH/1 reste une spécification non intégrée : l'authentification, les temporisations finales, les GPIO et le runtime UART doivent être revus avant implémentation.

Familles de messages requises :
- HELLO / HELLO_ACK : version du protocole et identités logicielles ;
- GET_CAPABILITIES / CAPABILITIES : capacités réellement disponibles, sans promesse de compatibilité non implémentée ;
- OPEN_SESSION / SESSION_GRANTED / SESSION_DENIED : admission exclusive ;
- HEARTBEAT / HEARTBEAT_ACK : surveillance et durée de validité ;
- REQUEST / RESPONSE : requête de service autorisée, identifiée et bornée ;
- CANCEL : annulation logique, sans prétendre annuler une trame déjà soumise au pilote ;
- CLOSE_SESSION / SAFE_STOPPED : fermeture et preuve d'arrêt ;
- FAULT / RECOVERY_STATUS : état de défaut et conditions de réadmission.

Chaque message doit comporter une version, une longueur bornée, un type, un identifiant de séquence et une intégrité de trame. Les messages inconnus, tronqués, trop longs, dupliqués hors politique ou reçus dans un état incompatible sont rejetés. Une réponse est corrélée à une session et à une requête ; un ancien paquet ne peut pas être réutilisé après reconnexion. CRC et séquence détectent corruption et désordre, mais ne constituent pas une authentification cryptographique.

Le protocole ne doit pas fournir de commande générique « set GPIO », « power ECU » ou « force enable ». Les opérations sont des requêtes typées, filtrées par le profil matériel et arbitrées par le STM32/interverrouillage.

## 6. Perte de liaison et erreurs

- Heartbeat manquant au-delà de l'échéance : invalider le maître, demander l'arrêt au contrôleur matériel et passer en FAULT_LOCKED si l'arrêt n'est pas confirmé.
- Réponse absente après transmission : résultat inconnu, pas de répétition automatique d'une commande potentiellement déjà reçue.
- Déconnexion pendant une opération : conserver l'identifiant de transaction et l'état incertain ; ne pas relancer à la reconnexion.
- Erreur de séquence/CRC : rejeter la trame ; après seuil d'erreurs défini, fermer la session et demander un état sûr.
- Perte de communication ESP32 ↔ STM32 : sorties sensibles maintenues inactives par conception matérielle ; aucune autorisation mémorisée ne doit survivre.
- Réadmission : seulement après retour d'un état sûr explicite et nouvelle ouverture de session.

Les temporisations numériques, seuils d'erreur et stratégie de reprise doivent être spécifiés avec les contraintes de débit et de latence avant codage. Ne pas inventer ici des valeurs qui ne sont pas encore mesurées ou justifiées.

## 7. Séquencement de développement

1. Finaliser les vues mécaniques et le brochage du faisceau, puis geler les références de connecteurs et l'orientation.
2. Spécifier les trames du lien hôte et les codes d'erreur ; conserver CD/1 pour la découverte USB existante.
3. Implémenter l'automate d'exclusivité et le heartbeat sur ESP32-S3 sans accès aux sorties automobiles.
4. Implémenter le contrat de messages correspondant côté client Linux SBC et côté STM32 (interface de contrôle uniquement).
5. Ajouter les profils Pi 2 et Pi 3, puis les adaptateurs alternatifs via le même connecteur 2×10 et le même contrat logiciel.
6. Qualifier séparément alimentation, reset, niveaux, ESD, UART/RTS/CTS, perte de liaison et arrêt matériel avant toute activation de transport véhicule.

## 8. Éléments explicitement non réalisés

Le brochage logique cavité Micro-Fit 1–20 ↔ contact fonctionnel 2×10 1–20 est défini sur la base des dessins fabricants ; le couple mécanique standard côté base est sélectionné au niveau documentaire (43045-2013 / 43025-2010), mais l'empreinte KiCad, le montage dans le boîtier et le plan de faisceau de production restent à réaliser. Aucun dessin d'empreinte KiCad, schéma, PCB, broker de session intégré au runtime, protocole binaire final, profil électrique automobile ou test matériel n'est créé ou qualifié par cette note. Le firmware USB PING/CAPS/STATUS reste un prototype de découverte uniquement. Aucune communication ECU, écriture, programmation ou commande physique n'est autorisée par ce document.

## 9. Profil GPIO candidat — ESP32-S3-DevKitC-1-N16R8

La documentation officielle Espressif du DevKitC-1 v1.1 identifie le module N16R8 comme un ESP32-S3-WROOM-1 avec 16 Mo de flash et 8 Mo de PSRAM, et publie les broches de ses connecteurs J1/J3. Elle confirme notamment GPIO17 avec la fonction U1TXD, GPIO18 avec U1RXD, GPIO15/16 exposés sur J1, GPIO19/20 réservés aux lignes USB natives, GPIO43/44 affectés à l'UART0 du pont USB-série et GPIO35–37 utilisés par la mémoire Octal du N16R8.

**Affectation de travail proposée pour la liaison SBC UART1 — non gelée :**

| Fonction du connecteur hôte | Sens vu de la base | GPIO ESP32-S3 | Fonction UART |
|---|---|---:|---|
| HOST_TX | SBC → ESP32-S3 | GPIO18 | UART1 RX |
| HOST_RX | ESP32-S3 → SBC | GPIO17 | UART1 TX |
| HOST_RTS | SBC → ESP32-S3 | GPIO16 | UART1 CTS (entrée de contrôle de flux) |
| HOST_CTS | ESP32-S3 → SBC | GPIO15 | UART1 RTS (sortie de contrôle de flux) |

Cette proposition conserve GPIO4/5/6 (TWAI TX/RX et TX_GATE_N du profil existant), GPIO19/20 (USB natif) et GPIO43/44 (pont USB-série/UART0). GPIO35/36/37 sont exclus pour le N16R8 avec mémoire Octal. GPIO15/16 sont utilisables comme E/S sur le DevKitC-1 documenté, mais leurs fonctions alternatives XTAL_32K_P/N imposent de ne pas y raccorder un oscillateur 32,768 kHz dans cette variante. Le contrôle RTS/CTS doit être routé via la matrice GPIO de l'UART1 ; les noms RTS/CTS du connecteur restent définis du point de vue SBC, d'où l'inversion fonctionnelle indiquée dans le tableau.

**Conditions avant gel électrique et code :**
- confirmer la révision exacte du DevKitC-1 (v1.0 ou v1.1) et le marquage du module N16R8 réellement acheté ;
- vérifier sur le schéma fabricant de cette révision que GPIO15/16 ne sont pas chargés par un composant ou une option montée ;
- vérifier le pin-mux complet avec les liaisons SPI séparées prévues vers les deux STM32G4, les signaux READY/FAULT, les fonctions de boot, le debug et les périphériques déjà utilisés ;
- dimensionner résistances série/pull, ESD, état haute impédance au reset, niveaux 3,3 V et comportement en absence d'alimentation d'un côté ;
- confirmer le mapping RTS/CTS dans le pilote UART choisi et le mapping des broches côté adaptateur Pi ;
- conserver le transport inactif tant que le profil de carte, le protocole CH/1, l'authentification multi-transport et la fermeture sûre ne sont pas intégrés.

Ce tableau est une **proposition de pinout de développement**, pas une validation du produit ni une affectation déjà présente dans le firmware. Aucun GPIO UART n'a été ajouté au profil C++ et aucun runtime CH/1 n'a été activé.

Source fabricant : [Espressif — ESP32-S3-DevKitC-1 v1.1, Hardware Reference et Header Block](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html).

## 10. Réservation GPIO candidate des liens internes STM32

Pour compléter le candidat UART hôte, une première réservation de douze GPIO est proposée sur ESP32-S3-DevKitC-1 v1.1 :

| Signal | GPIO | Signal | GPIO |
|---|---:|---|---:|
| STM32-A SPI2 SCK/MOSI/MISO/NSS | 7 / 8 / 9 / 10 | STM32-A READY / FAULT_N | 11 / 12 |
| STM32-B SPI3 SCK/MOSI/MISO/NSS | 13 / 14 / 21 / 1 | STM32-B READY / FAULT_N | 2 / 47 |

Les deux bus SPI sont distincts, y compris SCK, MOSI et MISO. Les lignes READY et FAULT_N sont des retours séparés ; FAULT_N reste une supervision et ne remplace pas l'interlock local. Les directions sont SCK/MOSI/NSS en sortie ESP32, MISO/READY/FAULT_N en entrée ESP32.

Cette réservation complète le candidat UART1 GPIO17/18/15/16 et le profil TWAI GPIO4/5/6. Elle laisse GPIO48 libre et évite GPIO19/20 (USB natif), GPIO43/44 (UART0), GPIO35–37 (mémoire Octal N16R8), GPIO0/3/45/46 (strapping) et GPIO39–42 (réserve debug JTAG). Les fonctions alternatives FSPI des GPIO11–14/47 et la variante de carte doivent encore être revues.

**Non gelé :** il faut confirmer le support simultané des deux SPI maîtres sur SPI2/SPI3 dans la version ESP-IDF retenue, le pin-mux réel, les états au reset, les pulls, les protections et l'intégrité des signaux. Aucun GPIO SPI n'est ajouté au profil C++ et aucun transport inter-MCU n'est instancié.


## 7. Revue du pin-mux ESP32-S3 — budget candidat

La revue croisée du datasheet ESP32-S3 v2.2, du guide DevKitC-1 et des règles GPIO ESP-IDF confirme que les signaux de périphériques peuvent être routés par la matrice GPIO : les entrées périphériques peuvent venir d'un GPIO disponible et les sorties périphériques peuvent être dirigées vers un GPIO disponible. Le brochage proposé pour SPI2/SPI3 n'est donc pas bloqué par l'absence d'une broche « SPI2 » ou « SPI3 » dédiée. Il devra être configuré explicitement via la matrice GPIO dans le futur pilote ; aucune performance ni fréquence maximale n'est déduite de cette possibilité.

Contrôle de disponibilité sur DevKitC-1 :
- GPIO7–14 sont exposés sur J1 ; leurs fonctions alternatives FSPI ne constituent pas une réservation logicielle permanente. Le profil N16R8 doit toutefois continuer à exclure les broches utilisées par la mémoire Octal du module (GPIO35–37 selon le guide de la carte).
- GPIO1/2 et GPIO21 sont exposés sur J3 ; GPIO47 est également exposé. GPIO47 possède une fonction alternative SPICLK_P différentielle, mais reste utilisable comme GPIO via le routage approprié.
- GPIO0/3/45/46 sont écartés du budget à cause des contraintes de strapping. GPIO19/20 restent réservés à l'USB natif, GPIO43/44 au pont USB-UART et GPIO39–42 sont gardés comme réserve JTAG.
- GPIO48 reste non affecté : il commande la LED RGB sur la révision initiale DevKitC-1, alors que la v1.1 utilise GPIO38. Le profil ne doit donc pas dépendre de GPIO48 tant que la révision de carte n'est pas identifiée.
- GPIO15/16 restent candidats pour RTS/CTS UART1, mais leur fonction alternative XTAL_32K_P/N interdit d'y monter un cristal externe 32,768 kHz si ces lignes sont utilisées.

Le mapping proposé (SPI2 : GPIO7/8/9/10, READY/FAULT : GPIO11/12 ; SPI3 : GPIO13/14/21/1, READY/FAULT : GPIO2/47) est donc **compatible au niveau des ressources GPIO et de la matrice**, sans être encore gelé. La revue ne valide ni la charge électrique, ni les états au reset, ni le câblage, ni les délais SPI, ni le DMA, ni la tenue CEM. Les fonctions alternatives FSPI des GPIO9–14 imposent de documenter explicitement le choix de routage IO_MUX/matrice dans le pilote, sans supposer que le pinout standard du contrôleur est déjà sélectionné.

### États électriques à définir avant le profil firmware

Le profil C++ ne doit être ajouté qu'après définition du schéma de reset :
- NSS_A_N et NSS_B_N doivent être maintenus désélectionnés matériellement pendant le reset et la haute impédance de l'ESP32 ; prévoir des résistances externes de rappel au niveau inactif côté STM32.
- READY doit rester dans son état « non prêt » au démarrage ; FAULT doit prendre par défaut l'état qui interdit toute admission. La polarité, le type de sortie (push-pull/open-drain), le rail de rappel et les seuils doivent être fixés ensemble au schéma.
- SCK doit avoir un état de repos déterminé compatible avec le mode SPI finalement choisi ; aucune hypothèse CPOL/CPHA n'est figée dans cette revue.
- MISO de chaque STM32 doit rester électriquement inactif hors sélection de son NSS ; vérifier le comportement réel du périphérique SPI esclave et l'absence de contention entre les deux liens.
- Ne pas compter sur les pulls internes du SoC comme unique mécanisme de sécurité. Les résistances externes et l'interlock local STM32 restent déterminants.
- La séquence d'initialisation devra configurer les sorties NSS à l'état inactif avant d'initialiser les bus, vérifier READY/FAULT, puis seulement permettre les transactions ; aucun démarrage de bus ne vaut autorisation d'émission automobile.

### Vérification du chemin de mise à jour isolé

Le fichier `connectors/firmware/esp32s3/platformio.ini` ne définit actuellement aucune valeur `CD_UPDATE_ISOLATION_GPIO` dans les environnements `esp32s3-secure-usb-update` et `esp32s3-integrity-usb-update`. Le `main.cpp` garde donc ces compositions inactives tant qu'un profil de carte explicite ne fournit pas cette broche. Aucun GPIO candidat du budget SPI/UART n'est implicitement réservé ou utilisé par ces environnements à ce stade. Ne pas attribuer arbitrairement une broche d'isolation : elle doit provenir du schéma d'un interverrouillage USB exclusif indépendant, avec polarité et état sûr documentés.

**Conclusion :** la faisabilité logique du budget GPIO est confirmée, mais la révision de la carte, les états électriques de reset et le schéma de l'interlock restent des conditions de gel. Aucun profil C++ GPIO, runtime UART/CH/1 ou pilote SPI inter-MCU n'est ajouté par cette revue.


## 8. Correction de sélection NSS après revue des glitches au démarrage

Le tableau 7 ci-dessus décrivait un mapping préliminaire. La lecture du tableau 2-2 du datasheet ESP32-S3 v2.2 montre que GPIO1 et GPIO10, utilisés auparavant comme NSS, présentent un glitch bas typique d'environ 60 µs au démarrage. Ces broches ne doivent donc pas être retenues comme sélections actives-bas directes des STM32.

**Mapping candidat corrigé — il remplace le précédent :**

| Fonction | SPI2 / STM32-A | SPI3 / STM32-B |
|---|---:|---:|
| SCK | GPIO7 | GPIO12 |
| MOSI | GPIO8 | GPIO13 |
| MISO | GPIO9 | GPIO14 |
| NSS_N | GPIO47 | GPIO21 |
| READY | GPIO10 | GPIO1 |
| FAULT_N | GPIO11 | GPIO2 |

Les deux NSS sont ainsi placés sur GPIO21 et GPIO47, non répertoriés parmi les broches présentant le glitch bas de démarrage du tableau 2-2. Les GPIO1/2 et GPIO7–14 affectés aux signaux de données ou de supervision peuvent présenter ce glitch : READY doit donc être défini actif haut (un glitch bas reste « non prêt ») et FAULT_N actif bas (un glitch bas reste « défaut »). Les NSS doivent en plus recevoir des résistances externes de rappel à l'état inactif côté STM32. SCK doit être défini au repos bas si le mode SPI choisi le permet ; aucune transaction n'est acceptée avant READY stable et validation de framing côté STM32.

Ce pinout route **les deux bus par matrice GPIO**. SPI2 ne peut pas conserver son chemin IO_MUX natif puisque NSS_A est déplacé sur GPIO47 ; SPI3 utilise également la matrice. La documentation ESP-IDF v4.4.7 indique une limite générale de 40 MHz pour SPI via matrice et une limite de 26 MHz pour le full-duplex via matrice. Ces chiffres sont des limites du pilote documentées, pas une qualification du matériel ; la fréquence d'exploitation devra être déterminée ultérieurement avec les délais MISO, le routage et les charges réelles. Aucun débit ni fréquence de production n'est déclaré.

Cette correction évite le risque de sélection parasite associé aux glitches des GPIO1/10. Elle ne remplace pas l'interlock matériel local, le maintien en reset des STM32 si nécessaire, ni la vérification des états de toutes les lignes au démarrage. Le profil C++ reste volontairement inchangé.


Le backend STM32 déjà écrit confirme également le mode de bus attendu par son helper : `SPI_MODE_SLAVE`, deux lignes, 8 bits, MSB first, CPOL bas et première transition d'échantillonnage (mode SPI 0). Le SCK au repos bas est donc cohérent avec le code existant et avec les glitches bas transitoires documentés. Cette configuration n'est pas encore instanciée par le point d'entrée STM32G4 ; elle ne constitue pas une preuve de fonctionnement physique.

## 7. Contrat de reset du lien ESP32-S3 ↔ STM32G4

Les GPIO de sélection NSS (ESP32 GPIO47 et GPIO21) sont haute impédance au reset selon le tableau « Pin Settings — At Reset » du datasheet ESP32-S3 v2.2 ; aucun pull interne n'est spécifié pour ces deux broches. Le firmware ne peut donc pas garantir seul l'état inactif pendant le démarrage.

Le schéma doit assurer les états suivants sans dépendre du logiciel :

| Signal | Polarité | État passif exigé | Autorité de changement |
|---|---|---|---|
| NSS_A_N / NSS_B_N | Actif bas | Haut, STM32 désélectionné | ESP32 via isolation matérielle activée après initialisation |
| READY_A / READY_B | Actif haut | Bas, STM32 non prêt | STM32 après configuration et armement |
| FAULT_A_N / FAULT_B_N | Actif bas | Bas, défaut présent | STM32 pousse haut seulement après autocontrôle valide |
| SCK_A / SCK_B | Repos bas, SPI mode 0 | Bas | Maître SPI après admission |
| MOSI_A / MOSI_B | Données | Bas recommandé | Maître SPI pendant transaction |
| MISO_A / MISO_B | Retour | Haute impédance hors sélection | STM32 esclave sélectionné |

Chaque NSS reçoit un rappel haut du côté STM32. Une isolation/buffer tolérant l'alimentation partielle (Ioff ou équivalent) sépare les domaines ESP32 et STM32 pour éviter le back-power lorsque l'un des côtés est hors tension. Le buffer est désactivé par défaut au reset/brownout ; son activation dépend d'un signal matériel de power-good/enable, pas d'un simple état logiciel. Le choix du composant, la logique d'activation et les valeurs de résistances restent à calculer au schéma.

READY reçoit un rappel bas et ne passe à haut qu'après initialisation du STM32. FAULT_N reçoit également un rappel bas ; le STM32 ne le pousse à haut qu'après validation de son autocontrôle et de l'interlock. Une sortie open-drain avec simple pull-up est interdite pour ce signal si elle rendrait l'état reset indistinguable de l'absence de défaut.

Aucune transaction SPI ne peut être considérée valide avant : (1) alimentation stable, (2) reset STM32 relâché, (3) interlock local valide, (4) SPI configuré en esclave mode 0, (5) READY haut et FAULT_N haut, puis (6) sélection NSS explicite. Perte de l'un de ces états ferme l'admission. Cette règle ne confère jamais à l'ESP32 la commande des gates TX, SAFE_PERMIT, alimentation ECU ou VPROG.

