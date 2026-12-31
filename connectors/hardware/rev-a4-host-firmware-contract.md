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

Le couple de la famille Micro-Fit 3.0 est maintenant corroboré par le dessin officiel Molex SD-43025-002 : le réceptacle série 43025 s'accouple avec les headers série 43045 et utilise les contacts femelles série 43030 ou 46235. La nomenclature 20 circuits associe 43025-2010 au réceptacle 20 voies ; le header 43045-2013 est le candidat PCB 20 voies et 43030-0001 un terminal femelle 20–24 AWG. Le couple exact est donc cohérent au niveau des séries et du nombre de circuits, sous réserve de confirmer les variantes et la révision des dessins avant fabrication. La correspondance fonctionnelle à transporter est :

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

**Ne pas déduire le numéro de cavité Micro-Fit à partir du numéro du contact 2×10.** Le dessin Molex SD-43025-002 confirme l'existence d'un repère physique de circuit 1 (nervure ou symbole « 1 », selon l'outillage), montre les positions 1 et 2 dans la vue de logement 2 circuits et donne le tableau des références de réceptacle, dont 43025-2010 pour 20 circuits. Avant le gel du faisceau, il faut encore exploiter le dessin propre au 20 circuits et produire les deux vues d'accouplement orientées, la position du verrou, les numéros de cavités 1–20 et une table explicite contact 2×10 ↔ cavité Micro-Fit. Aucune table de correspondance entre les 20 contacts logiques et les 20 cavités n'est encore gelée.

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

## 5. Contrat de messages

Le lien SBC ↔ ESP32-S3 doit utiliser un protocole binaire versionné, distinct de la découverte USB CD/1 et du flux de preuves J1979 CJ/1. Les détails d'encodage (magic, version, longueur maximale, CRC, numéros de séquence et codes d'erreur) doivent être définis dans une spécification de trame avant l'implémentation.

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

Aucun brochage de cavité Micro-Fit ↔ contact logique 2×10 final, dessin d'empreinte, schéma KiCad, PCB, firmware de session, protocole binaire final, profil électrique automobile ou test matériel n'est créé ou qualifié par cette note. Le firmware USB PING/CAPS/STATUS reste un prototype de découverte uniquement. Aucune communication ECU, écriture, programmation ou commande physique n'est autorisée par ce document.
