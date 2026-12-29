> **Décision de périmètre du 29 décembre 2026 :** le VCX FD reste un benchmark uniquement. Le MVP est une interface DIY inférieure à 70 €, fondée sur ESP32-S3 TWAI + transceiver SN65HVD230, un seul canal CAN classique. CAN FD, multi-canaux, SWCAN, K-Line, J1850, DoIP et J2534 ne font pas partie du premier lot. Voir [rev-a2-diy-under-70-eur-mvp.md](rev-a2-diy-under-70-eur-mvp.md). Le firmware actuel contient déjà un adaptateur TWAI, mais le chemin USB direct reste à intégrer ; cette architecture n'est pas encore fonctionnelle.

---

> **Décision de périmètre du 29 décembre 2026 :** le VCX FD reste un benchmark fonctionnel uniquement. Il n'est pas la cible à cloner ni une BOM. La cible prioritaire est désormais un prototype DIY CamaroDiagConnector inférieur à 70 €, sans fabricant, sans PCBA sous-traitée et sans CMS à souder par l'utilisateur. Le premier lot est un canal CAN/CAN FD modulaire préassemblé ; les autres protocoles et les trois canaux simultanés ne sont pas promis dans le MVP. Voir [rev-a2-diy-under-70-eur-mvp.md](rev-a2-diy-under-70-eur-mvp.md).

---

# CamaroDiagConnector Rev A2 — référence fonctionnelle VXDIAG VCX FD

**Statut :** architecture de référence / étude de conception. Ce document ne constitue ni une rétro-ingénierie du VCX FD, ni un schéma électrique validé, ni une BOM prête à l'achat ou à la fabrication.

## 1. Décision de référence

Le VXDIAG VCX FD devient le benchmark fonctionnel principal de CamaroDiagConnector. Il remplace le VCX PLUS comme référence de comparaison, car le VCX FD ajoute explicitement CAN FD et une architecture double processeur. Il ne faut copier ni son PCB ni supposer connaître son schéma interne.

L'objectif CamaroDiagConnector est de construire une interface autonome : aucun adaptateur OBD/J2534 tiers ne doit être nécessaire entre le connecteur véhicule et l'interface. Les PHY, protections, commutateurs de broches, processeurs, alimentation, connectivité hôte et firmware sont intégrés dans notre propre matériel.

## 2. Faits publiés et limites de l'information

Les pages VXDIAG consultées décrivent le VCX FD avec :
- deux domaines processeur (processeur protocole ARM annoncé à 550 MHz et processeur réseau MIPS annoncé à 560 MHz) ;
- CAN FD et DoIP ISO 13400 Option 1/2 ;
- USB Type-C, Ethernet via adaptateur USB-C/RJ45 et WLAN 802.11 b/g/n ;
- alimentation véhicule annoncée 9–36 V ;
- famille de protocoles annoncée : ISO 15765 CAN/CAN FD, ISO 11898-2, ISO 11898-3, SWCAN SAE J2411, K-Line ISO 9141/14230, J1850 VPW/PWM, LIN, GM ALDL, CCD, UBP, UART spécifiques et autres profils constructeurs ;
- interfaces logicielles annoncées dans les documents fabricant/distributeur : SAE J2534-1/2, ISO 22900 D-PDU et RP1210 A/B/C.

Une page produit de l'écosystème fabricant annonce trois canaux CAN FD simultanés jusqu'à 5 Mbit/s. Cette quantité est retenue comme cible de comparaison, mais devra être confirmée par documentation fabricant révisionnée ou essais indépendants avant de la considérer comme caractéristique contractuelle.

**Limite de couverture de marques :** le nom « VCX FD » ne signifie pas que toutes les marques sont activables. La FAQ VXDIAG consultée indique que la version FD est actuellement centrée sur GM et Ford/Mazda, avec d'autres marques annoncées comme futures. Les licences et autorisations restent liées au matériel, au numéro de série, aux logiciels OEM et parfois aux comptes/abonnements OEM. Une licence ne peut pas ajouter un PHY ou une fonction électrique absente.

## 3. Cible fonctionnelle CamaroDiagConnector

| Domaine | Cible de conception | Règle |
|---|---|---|
| CAN FD | 3 canaux indépendants simultanés minimum | Chaque canal a contrôleur, PHY, protection, enable et mesure de défaut dédiés |
| CAN classique | Supporté sur les canaux CAN FD et profils dédiés | CAN FD n'est jamais supposé sur SWCAN ou fault-tolerant CAN |
| SWCAN / GMLAN LS | 1 canal indépendant | PHY SAE J2411 dédié ; FDCAN ne remplace pas le PHY |
| Fault-tolerant / Mid-Speed CAN | 1 canal indépendant, si besoin confirmé | PHY ISO 11898-3 dédié, distinct du HS-CAN ISO 11898-2 |
| K-Line | Au moins 1 voie dédiée, extensible à 2 | TX/RX, protection et contrôle de ligne indépendants |
| L-Line | Support matériel à décider selon J2534/OEM | Ne pas assimiler L-Line à une seconde K-Line sans étage adapté |
| J1850 VPW | 1 PHY dédié | Ne pas utiliser un PHY CAN |
| J1850 PWM | 1 PHY dédié | Driver BUS+ et BUS−, réception différentielle et protections propres |
| LIN | 1 canal dédié envisagé | PHY LIN automobile, pas GPIO direct |
| DoIP | Ethernet véhicule ISO 13400-4 Option 1/2 | Interface Ethernet physique dédiée, séparation du réseau hôte |
| Broches DLC | Routage configurable des broches utiles | Matrice protégée, break-before-make et interlocks matériels |
| Hôte | USB-C, Ethernet, WLAN | Les trois voies ne doivent pas dépendre d'un pont diagnostic externe |
| API | J2534-1/2, ISO 22900 D-PDU, RP1210 selon périmètre | Contrats logiciels et certification à traiter séparément |
| Alimentation | 12/24 V nominal, plage et transitoires automobiles à spécifier | Protection inverse, load dump, surtension, surintensité et arrêt sûr |
| Sécurité | Inhibition matérielle globale et par canal | MCU, expander ou logiciel ne peuvent pas neutraliser seuls l'interlock |

Le minimum de trois CAN FD simultanés est un objectif de capacité, pas une affirmation de compatibilité avec tous les véhicules ou toutes les marques. Les voies supplémentaires (SWCAN, ISO 11898-3, K/L, J1850, LIN) sont des couches physiques distinctes.

## 4. Révision de l'architecture processeur

La proposition ESP32-S3 + STM32G474 n'est plus considérée comme architecture finale figée.

### Domaine A — processeur réseau / hôte
Responsabilités :
- USB-C, Ethernet et WLAN ;
- routage IP et DoIP ;
- services de connexion, mise à jour et diagnostics distants ;
- API hôte et transport vers le processeur protocole ;
- isolation logique entre trafic IP et temps réel véhicule.

Exigence : SoC/MPU disposant des interfaces réseau nécessaires et d'un environnement logiciel maintenable. L'ESP32-S3 reste un candidat de prototypage WLAN/USB, mais ne doit pas être présenté comme équivalent direct au domaine réseau Linux/OpenWrt annoncé sur le VCX FD. Le choix final de SoC reste ouvert.

### Domaine B — processeur temps réel / protocoles véhicule
Responsabilités :
- arbitrage et horodatage multi-canaux CAN/CAN FD ;
- ISO-TP et transports bas niveau ;
- SWCAN, K-Line, LIN, J1850 et protocoles legacy ;
- commandes de multiplexage des broches ;
- acquisition des retours électriques et supervision des erreurs ;
- application des interlocks et arrêt des émissions.

Le STM32G474 conserve son intérêt comme prototype de trois contrôleurs FDCAN intégrés, mais son rôle final dépendra du nombre de canaux simultanés, des temporisations legacy, du DMA, des IRQ, du débit interprocesseur et de la capacité à gérer les voies supplémentaires. Il ne doit pas être figé avant cette revue.

### Interconnexion des domaines
Liaison interne Ethernet ou autre liaison haut débit déterministe à comparer. Le lien doit transporter plusieurs flux CAN horodatés, données DoIP et commandes de contrôle sans mélanger les files ni perdre l'état d'une session. Prévoir watchdogs indépendants, reset supervisé et comportement sûr lors de la perte du lien.

## 5. Architecture électrique hiérarchique — blocs à capturer

1. **J1962 / OBD-II** : connecteur véhicule, protection ESD/transitoires par broche, filtrage et mesure.
2. **DLC routing matrix** : commutateurs analogiques/automotive qualifiés, sélection exclusive des broches, retours de position/état, break-before-make. Aucun bus ne doit être connecté en parallèle par défaut.
3. **CAN-FD A/B/C** : contrôleur indépendant par canal, PHY ISO 11898-2 dédié, protection CAN dédiée, résistance de mode commun/termination uniquement si requise et commutable.
4. **CAN legacy** : PHY SWCAN ISO 11898-3 fault-tolerant distinct, PHY Mid-Speed distinct si le profil véhicule le demande.
5. **K/L-Line** : transceiver K-Line dédié, étage L-Line dédié si requis, protection et mesure séparées.
6. **J1850 VPW/PWM** : étage de transmission/réception propre à chaque variante, avec limites courant/tension matérielles.
7. **LIN / ALDL / UART propriétaires** : voies dédiées ou multiplexées uniquement après preuve de compatibilité électrique et de temporisation.
8. **DoIP** : PHY Ethernet automobile côté véhicule, isolation/protection adaptée, séparation d'avec Ethernet hôte.
9. **Power** : entrée batterie, reverse-battery, load-dump/transitoires, convertisseurs rails, alimentation programmable J2534, mesure et coupure indépendante.
10. **Safety supervisor** : watchdogs, latch de défaut, PGOOD, interlocks émission, inhibit de la sortie programmable et état sûr au reset.
11. **Network processor / protocol processor** : domaines distincts, liaison haut débit, debug sécurisé et testpoints.
12. **Host interfaces** : USB-C, Ethernet/RJ45 et WLAN, protection ESD et gestion d'alimentation.

### Règles de commutation DLC
- Un seul propriétaire actif par broche à un instant donné.
- Interdire la commutation à chaud d'une broche pendant une transaction active.
- Break-before-make matériel ou garanti par composants avec état de reset défini.
- Les broches non sélectionnées restent en haute impédance selon la norme/protocole.
- Les lignes de programmation et sorties de tension restent désactivées tant que l'identité de session, le profil, le consentement et l'interlock matériel ne sont pas valides.
- Aucun GPIO MCU ne pilote directement une broche DLC ou un bus véhicule.

## 6. Conséquences sur la Rev A2 existante

- Les trois FDCAN internes du STM32G474 peuvent satisfaire la cible de trois canaux CAN FD seulement si les trois PHY et chemins de protection sont effectivement dédiés et routés.
- Le MCP2518FD optionnel actuellement documenté ne doit pas être compté comme canal CAN FD supplémentaire tant que le MPN automotive exact, la disponibilité, le quartz, le PHY, l'IRQ, le débit SPI et les performances simultanées ne sont pas fermés.
- Le TJA1055T/3/2Z reste un candidat ISO 11898-3 Mid-Speed, pas un PHY HS-CAN ni un contrôleur CAN.
- Le NCV7356 reste un candidat SWCAN ; cette voie ne devient pas CAN FD.
- La carte actuelle ne comporte pas encore de vraie matrice universelle de routage DLC, de PHY DoIP complet, ni de capture KiCad. Les documents Rev A1 restent des feuilles d'étude et ne prouvent pas la réalisation matérielle.
- L'allocation de broches STM32G474 est provisoire. Elle devra être refaite après sélection du SoC/MCU et de la matrice DLC.

## 7. Critères avant BOM d'achat et PCB

Aucun composant ne passe au statut « à acheter pour PCB » avant :
- MPN exact et statut cycle de vie confirmé chez le fabricant ;
- datasheet officielle et package/footprint exacts ;
- tension, courant, tolérances, dissipation et limites transitoires calculés ;
- compatibilité logique entre SoC, contrôleur, PHY et commutateurs ;
- brochage DLC exact par protocole et profil de véhicule ;
- état au démarrage, reset, brownout et défaut démontré par schéma ;
- protections dimensionnées sur les normes automobiles pertinentes ;
- contraintes d'isolement, retour de masse, CEM, thermique et routage ;
- schéma hiérarchique et ERC/DRC réalisés lors d'une phase de validation explicitement autorisée.

La BOM actuelle reste une liste de candidats et de composants de banc, pas une liste d'achat PCB finale. Aucun achat ni fabrication n'est autorisé par cette étude.

## 8. Sources de référence consultées

- VXDIAG, comparaison officielle des familles VCX : https://vxdiag.com/pages/vxdiag-vcx-series-product-comparison
- VXDIAG, fiche officielle VCX FD GM/Ford/Mazda : https://vxdiag.com/products/vxdiag-vcx-fd-for-gm-ford-mazda
- VXDIAG, FAQ officielle VCX FD (périmètre de marques et licences) : https://vxdiag.com/pages/faqs-vxdiag-vcx-fd-for-gm-ford-mazda
- Automan, fiche fabricant VCX-FD (architecture, 3 canaux CAN FD annoncés, interfaces et API) : https://automan.co/productdetail/5096.html
- Documentation ST STM32G474 : https://www.st.com/resource/en/datasheet/stm32g474re.pdf
- Microchip MCP2518FD : https://www.microchip.com/en-us/product/mcp2518fd
- NXP TJA1055T : https://www.nxp.com/products/TJA1055T
- onsemi NCV7356 : https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf

## 9. État de maturité

**Architecture benchmark documentée ; schéma électrique détaillé non commencé dans KiCad ; PCB non commencé ; BOM finale non établie.** Les fonctions annoncées par VXDIAG sont des références de capacité, pas des preuves que CamaroDiagConnector les implémente. Aucune mesure, aucun test, aucun build, aucune CI, aucune validation électrique ou physique n'a été exécuté dans le cadre de cette révision.


## 10. Budget de contrôleurs CAN — clarification de simultanéité

La cible trois CAN FD ne peut pas partager FDCAN3 avec SWCAN. Le budget logique est donc de cinq contrôleurs CAN indépendants : trois contrôleurs CAN FD internes dédiés, un contrôleur externe SWCAN et un second contrôleur externe Mid-Speed/fault-tolerant. Le détail des contrôleurs/PHY et des contraintes SPI/IRQ est dans `rev-a2-vcx-fd-channel-controller-matrix.md`. Le nombre reste provisoire jusqu'à confirmation des réseaux simultanés du périmètre produit.

## 11. Routage DLC et DoIP — correction de couche physique

La matrice DLC est spécifiée dans rev-a2-dlc-routing-matrix.md, avec le net schedule rev-a2-dlc-net-schedule.csv.

Point important : DoIP sur le connecteur J1962 est défini par ISO 13400-3 sur **100BASE-TX**, et ISO 13400-4 définit deux affectations de broches (options 1 et 2). Ce n'est pas un lien 100BASE-T1 directement raccordé aux broches J1962. Le TJA1103 100BASE-T1 ne doit donc pas être retenu comme PHY direct du DLC DoIP ; il ne concerne qu'une éventuelle interface séparée vers un réseau embarqué 100BASE-T1. Le routage option 1/2 utilise pin 8 comme ligne d'activation et des paires différentes (pins 3/11 ou 1/9 pour Rx, pins 12/13 pour Tx). La matrice doit empêcher les conflits avec les usages OEM de ces broches discrétionnaires.

La technologie de commutation (relais / relais reed / switch protégé) n'est pas encore choisie. Les relais signal non qualifiés AEC ne sont pas validés pour production ; aucune référence de commutation ne passe au statut BOM finale.

## 12. PHY DoIP au connecteur J1962

Le PHY DLC DoIP est à traiter en 100BASE-TX selon ISO 13400-3. Le candidat principal documenté est TI DP83848Q-Q1 (actif, AEC-Q100 Grade 2, MII/RMII, 10/100BASE-TX) ; il ne comprend ni le MAC, ni les magnétics, ni la protection de ligne. Le domaine réseau doit fournir un MAC MII/RMII et MDC/MDIO. L'ESP32-S3 ne doit pas être présumé avoir un MAC MII/RMII natif adapté ; un MAC/bridge externe doit être justifié si ce SoC est conservé. Voir rev-a2-doip-phy-study.md. La présélection n'est pas une validation de schéma ni une autorisation d'achat.


## 13. Étude comparative ELM327 — non retenu dans l'architecture de référence

L'ELM327 a été étudié comme interpréteur OBD-II, mais l'utilisateur préfère ne pas l'utiliser. Il n'est donc pas retenu dans l'architecture de référence CamaroDiagConnector. Les informations ci-dessous sont conservées comme comparaison, sans engagement d'achat ni d'intégration. La page fabricant confirme J1850 PWM/VPW, ISO 9141-2, ISO 14230-4 et ISO 15765-4. Sa matrice officielle marque également SAE J2411 SWCAN comme pris en charge par ELM327/ELM327L. La datasheet ELM327DSH consultée ne détaille cependant pas la réalisation électrique J2411 ; le PHY externe, la sélection de mode et le brochage doivent être confirmés. L'ELM329 orienté CAN ajoute des contrôles single-wire mais retire les protocoles legacy J1850/K-Line. L'ELM327 ne fournit ni CAN FD, ni DoIP, ni API J2534/ISO 22900/RP1210.

La datasheet fabricant précise que CAN Tx/Rx doivent être reliés à un transceiver externe. Les interfaces K/L et J1850 nécessitent elles aussi leurs étages électriques externes. Le lien série MCU est une UART CMOS avec niveaux de repos à VDD ; pour l'ELM327 2.3 standard, VDD vaut 4,2–5,5 V. Aucun raccordement direct au GPIO 3,3 V de l'ESP32-S3 n'est autorisé : traducteur de niveau et liaison courte sont requis.

Aucune carte fille ELM327 n'est prévue. Les contrôleurs et PHY requis seront intégrés nativement, avec partage des ressources seulement lorsque le schéma et les interlocks garantissent l'exclusivité des émissions. Le coprocesseur ne doit jamais pouvoir émettre en parallèle du MCU sur un même bus. Si le partage d'un PHY n'est pas sûr, il faut une voie dédiée protégée ou exclure la fonction. L'ELM327 pourrait potentiellement couvrir la commande protocolaire SWCAN si le transceiver et le mode J2411 sont confirmés ; jusque-là, la voie SWCAN indépendante CamaroDiag reste obligatoire. L'ELM ne remplace pas les trois canaux CAN FD, la voie fault-tolerant/Mid-Speed ni le domaine DoIP.

Risque d'approvisionnement : la page officielle Elm Electronics affiche une note de fermeture de l'entreprise en juin 2022. Aucun ELM327 n'est retenu à l'achat avant preuve d'authenticité, version exacte et disponibilité durable. Les modules génériques « ELM327 » de provenance inconnue sont exclus du design de référence.

Ce document est conservé comme étude comparative uniquement. Aucun MPN ELM ou module tiers n'est approuvé ; aucun schéma KiCad/PCB ni firmware ELM n'a été créé.
