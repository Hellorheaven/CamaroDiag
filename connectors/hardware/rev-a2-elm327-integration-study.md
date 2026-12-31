# Étude d'intégration ELM327 — CamaroDiagConnector Rev A2

**Statut :** étude comparative conservée comme piste écartée par préférence utilisateur. L'architecture de référence CamaroDiagConnector ne doit pas dépendre d'un ELM327. Aucun achat ni intégration ELM ne sont prévus sauf demande ultérieure explicite. Cette étude répond à la piste d'un ELM intégré dans CamaroDiagConnector, sans adaptateur OBD tiers externe.

## 1. Décision d'architecture

L'utilisateur a exprimé une préférence pour ne pas utiliser d'ELM327. La cible de conception devient donc une architecture native CamaroDiagConnector : les contrôleurs, transceivers, étages de ligne, protections et interlocks nécessaires sont sélectionnés et pilotés directement par nos processeurs. Cette étude ELM327 est conservée uniquement comme comparaison technique et historique de décision ; elle ne constitue plus une option par défaut ni un bloc du schéma de référence.

Les protocoles OBD-II historiques seront couverts par des contrôleurs et PHY dédiés choisis dans la BOM native : CAN via contrôleur/transceiver CAN, K-Line via driver dédié, J1850 via étage physique dédié. SWCAN reste une voie native GM dédiée. Les fonctions CAN FD, Mid-Speed, DoIP et J2534 restent elles aussi dans les blocs natifs. Les composants CMS seront assemblés en usine ; les THT simples pourront être soudés par l'utilisateur si utile.

## 2. Capacités confirmées par le fabricant

La documentation Elm Electronics décrit l'ELM327 comme un interpréteur OBD vers UART/RS232. Les protocoles OBD-II annoncés sont :
- SAE J1850 PWM ;
- SAE J1850 VPW ;
- ISO 9141-2 ;
- ISO 14230-4 ;
- ISO 15765-4 (CAN).

La page fabricant indique également certaines capacités complémentaires, dont SAE J1939 et CAN à débits programmables jusqu'à 500 kbit/s selon les modes documentés. Les commandes AT configurent l'interpréteur, les en-têtes, les temporisations, les filtres et les modes de transport. Ce n'est pas une API J2534.

**Attention à la disponibilité :** la page officielle Elm Electronics affiche une note indiquant la fermeture de l'entreprise en juin 2022. L'existence d'une fiche technique en ligne ne prouve donc pas une chaîne d'approvisionnement actuelle. L'achat ne sera envisagé qu'après confirmation de composants authentiques, d'un canal de vente fiable, de la version et du marquage. Les adaptateurs « ELM327 » génériques de provenance inconnue ne sont pas une preuve d'authenticité.

## 3. Ce que la puce ne contient pas

L'ELM327 n'est pas un transceiver automobile intégré universel. Le constructeur précise que :
- les broches CAN Tx/Rx doivent être raccordées à un circuit transceiver CAN externe ;
- les sorties K-Line/L-Line nécessitent un étage électrique externe ;
- les voies J1850 VPW/PWM nécessitent des circuits de puissance et d'adaptation externes, dont la génération des niveaux adaptés ;
- l'entrée d'alimentation, la régulation, les protections et l'interface hôte sont des circuits externes.

Les schémas Elm sont des exemples de conception, pas une validation automobile de notre circuit. Leurs valeurs et composants ne seront pas copiés automatiquement : tension batterie, transitoires, dissipation, court-circuit, protection ESD, CEM et états sûrs doivent être redimensionnés pour notre architecture.

## 4. Limites déterminantes pour CamaroDiag / benchmark VCX FD

| Fonction | ELM327 | Conséquence pour CamaroDiagConnector |
|---|---|---|
| OBD-II CAN ISO 15765-4 | Oui | Peut aider pour le diagnostic OBD standard |
| J1850 VPW/PWM | Oui | Voies physiques externes toujours nécessaires |
| ISO 9141-2 / ISO 14230-4 | Oui | Étages K/L externes nécessaires |
| SAE J1939 | Capacités documentées | À traiter comme profil séparé, pas comme preuve de J2534 |
| GM SWCAN SAE J2411 | Marqué pris en charge dans la matrice officielle ELM327/ELM327L | Candidat possible pour la voie GM, mais interface physique à confirmer |
| Mid-Speed / fault-tolerant CAN ISO 11898-3 | Non établi | Conserver une voie dédiée |
| CAN FD | Non | Trois canaux CAN FD restent indépendants |
| DoIP / Ethernet ISO 13400 | Non | Domaine Ethernet/DoIP indépendant |
| LIN | Non établi | PHY et contrôleur séparés si requis |
| J2534-1 / J2534-2 | Non | Pile PassThru indépendante dans le firmware/driver |
| ISO 22900 D-PDU / RP1210 | Non | API distinctes, à implémenter et vérifier séparément |
| Accès constructeur / programmation ECU | Non garanti | Ne pas assimiler un ELM à un VCX FD |

Point important : la matrice officielle Elm Electronics marque SAE J2411 (SWCAN) comme pris en charge par l'ELM327 et l'ELM327L. La fiche technique ELM327DSH consultée décrit CAN Tx/Rx mais ne donne pas de section J2411 dédiée ni de schéma explicite de transceiver SWCAN. Il faut donc considérer le support comme déclaré par le fabricant, mais garder ouverts le mode de sélection, le transceiver externe, le brochage et les limites électriques avant de connecter le réseau GM. L'ELM329 est une autre variante orientée CAN qui ajoute deux commandes de contrôle de transceiver single-wire ; elle retire les protocoles J1850 et ISO 9141/14230. Ne pas mélanger les deux fiches techniques.

## 5. Interconnexion interne proposée

### 5.1 Liaison hôte

- L'ELM327 communique avec le processeur hôte par UART CMOS.
- Les niveaux de repos de l'interface série sont à VDD ; pour l'ELM327 standard, l'alimentation logique est de 4,2 à 5,5 V.
- L'ESP32-S3 n'est pas tolérant 5 V : aucune liaison UART 5 V ne doit être raccordée directement à ses GPIO.
- Prévoir un adaptateur de niveaux 5 V ↔ 3,3 V adapté à la direction et au débit, ainsi que les signaux RTS/Busy si retenus.
- La liaison doit rester interne et courte sur la carte ou le connecteur mezzanine ; le fabricant déconseille les longues liaisons CMOS directes.
- Reset, alimentation, état Busy, watchdog et comportement en perte de liaison doivent être gérés par l'hôte.

### 5.2 Connexion aux couches physiques

Deux variantes restent à comparer avant le schéma :

**A — ELM327 avec interfaces physiques propres.** La carte fille embarque le transceiver CAN et les étages K/L et J1850 nécessaires. Ses lignes OBD rejoignent la matrice DLC par des voies protégées et interverrouillées. Cette variante est plus autonome mais duplique une partie des PHY et augmente le nombre de routes DLC.

**B — ELM327 comme coprocesseur logique partageant les PHY CamaroDiag.** Les signaux logiques ELM et MCU sont sélectionnés en amont des transceivers existants au moyen de commutateurs/buffers adaptés. Un seul contrôleur peut émettre sur un bus à la fois ; le choix de source est interverrouillé matériellement. Cette variante réduit la duplication, mais exige une revue broche par broche des niveaux, polarités, états hors tension, délais, charge et comportement de reset de chaque interface ELM/PHY.

Cette variante n'est plus retenue comme cible de conception, puisque l'ELM327 est écarté de l'architecture de référence. Les règles de partage exclusif des bus restent néanmoins pertinentes pour les blocs natifs et les sessions multi-canaux.

## 6. Arbitrage et sécurité

- L'ELM327 ne pilote jamais directement une broche J1962.
- Les broches DLC restent derrière la protection et la matrice de routage.
- L'ELM et le MCU ne peuvent jamais piloter simultanément le TX d'un même PHY.
- Le passage d'un propriétaire à l'autre impose arrêt TX, vérification bus idle si applicable, désactivation du premier pilote, temps mort, sélection du second pilote puis validation d'état.
- Au reset, brownout, watchdog, perte UART ou défaut, les deux sources sont désactivées et les PHY restent dans leur état matériel sûr.
- L'ELM ne peut pas contourner les permissions logicielles, les interlocks matériels, la gestion de session, les règles de consentement avant écriture ECU ni les contrôles d'identité véhicule.
- Le MCU reste propriétaire des horodatages, des files multi-canaux, de la capture brute et des rapports de diagnostic.
- Aucun mode AT ne doit être autorisé à modifier silencieusement les paramètres partagés du bus ou à maintenir une émission périodique après perte de session.

## 7. Périmètre comparatif — non retenu comme architecture de référence

Pour CamaroDiagConnector :
1. conserver les trois voies CAN FD indépendantes et leur contrôle temps réel ;
2. étudier l'ELM327 comme coprocesseur potentiel pour SAE J2411 SWCAN, sous réserve de confirmer le PHY externe, le mode de sélection et les limites électriques ; conserver une voie SWCAN indépendante MCU/PHY tant que cette preuve manque ;
3. conserver la voie fault-tolerant/Mid-Speed si le besoin véhicule est confirmé ;
4. étudier l'ELM327 comme moteur optionnel pour OBD-II standard, principalement J1850, K-Line et interprétation ISO 15765-4 ;
5. ne pas faire dépendre le fonctionnement principal du véhicule Camaro 2012–2015 LFX de l'ELM327 ;
6. conserver J2534, DoIP et les protocoles constructeur dans les blocs natifs CamaroDiagConnector.

Conclusion de décision : l'ELM327 n'est pas retenu dans la conception actuelle. Il reste documenté pour comparer les protocoles et les besoins en circuits physiques, mais la compatibilité OBD sera réalisée nativement.

## 8. Décisions encore ouvertes avant capture KiCad

- preuve d'approvisionnement d'un ELM327 authentique et de sa révision exacte ;
- comparaison ELM327 / ELM329 selon les protocoles réellement requis ;
- schéma complet de la carte fille et sélection des composants externes à partir de datasheets actuelles ;
- choix entre PHY dédiés sur la carte fille et partage contrôlé des PHY CamaroDiag ;
- compatibilité électrique de chaque sortie logique ELM avec les transceivers retenus ;
- stratégie de sélection TX, interlocks, reset, watchdog et états hors tension ;
- impact sur les ressources UART, la latence et la gestion des sessions ;
- validation du périmètre logiciel et des commandes AT réellement utilisées.

Aucun MPN de transceiver, traducteur de niveau, commutateur, protection ou connecteur n'est approuvé par cette étude. Aucun schéma KiCad, PCB, BOM d'achat ou firmware ELM n'est créé ici. La contrainte d'assemblage est : aucune soudure CMS utilisateur ; composants THT simples éventuellement soudés par l'utilisateur ; faisceaux préfabriqués et présertis.

## 9. Sources fabricant

- Elm Electronics — page officielle OBD et matrice de protocoles ELM : https://www.elmelectronics.com/products/ics/obd/
- Elm Electronics — datasheet ELM327 v2.3, ELM327DSH : https://www.elmelectronics.com/wp-content/uploads/2016/07/ELM327DSH.pdf
- Elm Electronics — exemples de circuits et interface microprocesseur dans la datasheet, notamment CAN transceiver externe, circuits K/L, étages J1850 et UART CMOS.
- La page officielle OBD porte la note de fermeture Elm Electronics en juin 2022 ; la disponibilité et l'authenticité des stocks restent donc un risque d'approvisionnement non résolu.

---
**Conclusion :** intégrer un ELM comme coprocesseur optionnel est techniquement envisageable et peut économiser du développement logiciel sur l'OBD standard. Il ne remplace ni les PHY automobiles, ni les canaux CAN FD/SWCAN, ni DoIP, ni J2534. La décision reste conditionnée à la disponibilité d'un composant authentique et à la validation de son interconnexion avec nos PHY protégés.
