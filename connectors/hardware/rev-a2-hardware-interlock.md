# CamaroDiagConnector Rev A2 — interlock matériel et surveillance indépendante

**Statut :** architecture de sécurité préliminaire et candidat de watchdog. Les portes logiques, le superviseur de rails, les niveaux par PHY et les séquences restent à capturer dans le schéma et à vérifier.

## 1. Objectif de sûreté

La VCI ne doit jamais pouvoir maintenir une émission ou une tension programmable lorsque l'un des MCU est bloqué, qu'un rail est instable, qu'une session est incohérente, qu'une voie est en défaut ou que la communication hôte a été perdue.

L'autorisation d'émission est produite par une logique matérielle indépendante des deux MCU. Le firmware peut demander une session, mais ne peut pas forcer directement l'état actif des transceivers.

## 2. Surveillance des deux processeurs

Candidat retenu pour étude : **2 × TPS3435CAGBJDDFRQ1** (TI, SOT-23-8 DDF, AEC-Q100, actif).

Configuration identifiée dans la datasheet TI :
- pinout C : WDI, WD-EN, SET0, SET1 et MR accessibles ;
- sortie WDO active-bas open-drain ;
- timeout nominal 100 ms ;
- mise à l'échelle disponible 1× / 4× / 8× ;
- sortie latched (verrouillée) ;
- WD-EN disponible, MR disponible.

Un composant surveille le heartbeat ESP32-S3, l'autre celui du STM32G474. Leurs WDO sont séparés pour permettre le diagnostic, puis combinés en une ligne de défaut globale à logique câblée. Un watchdog expiré reste verrouillé jusqu'à une séquence de réarmement matérielle ; il ne suffit pas que le MCU recommence à battre.

Le pin WD-EN ne doit pas être piloté librement par le MCU surveillé. Son activation est conditionnée par un signal POWER_GOOD / délai de démarrage matériel. Les valeurs de cadence, la fenêtre d'acceptation et la séquence de réarmement doivent être définies avec le firmware, puis contrôlées dans le schéma.

**Limite connue :** TPS3435 est un watchdog timeout, pas un window watchdog ; un GPIO bloqué en oscillation pourrait encore produire des fronts. Le candidat est retenu pour sa sortie latched et son MPN orderable, mais la revue doit décider si une surveillance window dédiée ou une supervision externe supplémentaire est nécessaire avant gel du PCB.

## 3. Autorisation globale

Le signal logique SAFETY_OK doit être vrai uniquement si toutes les conditions matérielles sont vraies :
- 3V3_SYS et 5V_SYS stables ;
- ESP_WD_OK et STM_WD_OK actifs ;
- absence de FAULT_LATCH ;
- interlock et état de session cohérents ;
- absence de surintensité ou d'OVP ;
- reset et initialisation terminés.

Le circuit de coupure doit être câblé de sorte qu'une absence d'alimentation, une broche flottante, un reset ou une rupture de piste conduise à l'état inactif. Les signaux actifs sont donc tirés vers les états sûrs par résistances physiques, pas seulement par les pulls internes du MCU.

## 4. État inactif par couche physique

| Bloc | État matériel sûr | Condition d'activation |
|---|---|---|
| HS-CAN principal TCAN1042V-Q1 | STB tiré vers standby ; TXD récessif | SAFETY_OK + session FDCAN1 autorisée |
| Chassis HS-CAN TCAN1042V-Q1 | STB tiré vers standby ; TXD récessif | SAFETY_OK + session FDCAN2 autorisée |
| SWCAN NCV7356 | MODE0=0 et MODE1=0 (sleep/standby), TxD tiré haut | SAFETY_OK + mode explicitement choisi |
| K-Line L9637 | TX tiré haut, sortie K désactivée | SAFETY_OK + session K-Line |
| L-Line externe | transistor driver désactivé | SAFETY_OK + initialisation L-Line |
| J1850 VPW/PWM | tous drivers BUS+ / BUS− désactivés | SAFETY_OK + protocole et pin allocation autorisés |
| J2534 programmable supply | convertisseur inhibé et tous switches de broche ouverts | SAFETY_OK + commande explicite + pin libre |
| J2534 SHORT_TO_GROUND pin 15 | MOSFET bas-côté désactivé | SAFETY_OK + commande explicite et limite de courant |

La ligne SWCAN est particulièrement importante : onsemi spécifie MODE0=MODE1=0 comme sleep et indique que TxD haut/flottant donne l'état récessif. Les pulls externes doivent donc imposer ces valeurs pendant reset et absence d'alimentation logique.

## 5. Séquence de session matérielle

1. Au reset, les transceivers restent en standby/sleep, les sorties J2534 restent ouvertes, les drivers J1850/K-Line sont désactivés.
2. Les rails sont stabilisés et POWER_GOOD validé.
3. Les watchdogs démarrent ; chaque MCU fournit son heartbeat selon la cadence définie.
4. Le contrôleur de session valide l'identité de la voie, le protocole, le pin map et l'absence de conflit.
5. Le matériel autorise uniquement le PHY sélectionné ; les autres restent inactifs.
6. À la fin de session, le MCU demande l'arrêt ; la logique coupe d'abord TX, vérifie la libération, puis désactive le PHY.
7. Sur timeout, reset, brownout, surintensité, conflit de broches ou déconnexion, SAFETY_OK tombe immédiatement et l'état de défaut est mémorisé.
8. Le réarmement nécessite une action explicite après diagnostic du défaut ; aucune réactivation automatique ne doit relancer une émission.

## 6. Points de schéma à concevoir

- superviseur PGOOD pour 3V3_SYS/5V_SYS et séquence de démarrage ;
- deux watchdogs TPS3435CAGBJDDFRQ1, composants de temporisation, pulls et routage des WDO ;
- logique de combinaison SAFETY_OK et latch de défaut global ;
- gates/enable dédiés à chaque PHY et à chaque sortie de tension ;
- pull-ups/pull-downs externes qui garantissent le bon état même si un MCU est non alimenté ;
- protection contre injection d'un niveau logique par un MCU non alimenté ;
- séparation des domaines 5 V PHY, 3,3 V logique, VBAT, USB VBUS et rail programmable ;
- testpoints pour WDI, WDO, PGOOD, SAFETY_OK, FAULT_LATCH et chaque enable.

Pour le MVP ESP32-S3, le 74HC125 piloté directement par GPIO6 n'est qu'un verrouillage sûr au reset : un GPIO bloqué bas peut maintenir le buffer actif. Il ne satisfait donc pas encore l'exigence d'interlock indépendant. Ajouter un watchdog matériel externe dont la sortie autorise TX uniquement pendant des battements valides ; l'autorisation finale doit être une combinaison matérielle de la demande MCU et du signal watchdog. Aucun MPN de portes logiques, watchdog dédié MVP, superviseur PGOOD, latch externe ou valeur de pull n'est encore figé.

## 7. Références fabricant

- TI TPS3435-Q1 : https://www.ti.com/product/TPS3435-Q1
- TI datasheet TPS3435-Q1 : https://www.ti.com/lit/ds/symlink/tps3435-q1.pdf
- onsemi NCV7356 datasheet : https://www.onsemi.com/download/data-sheet/pdf/ncv7356-d.pdf
- TI TCAN1042V-Q1 : https://www.ti.com/product/TCAN1042V-Q1
- ST L9637 : https://www.st.com/resource/en/datasheet/l9637.pdf

Aucun essai de défaut, de watchdog, de coupure TX, de brownout ou de déconnexion n'a été exécuté. Ce document ne constitue pas une validation de sécurité.
