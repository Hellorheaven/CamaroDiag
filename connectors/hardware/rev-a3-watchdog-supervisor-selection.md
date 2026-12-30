# Rev A3 — choix d'architecture de surveillance des deux contrôleurs

**Statut : candidat d'architecture documenté, pas une BOM approuvée ni un schéma fabricable.** Cette note concerne la base multi-contrôleur ESP32-S3 + STM32G4. Elle ne doit pas être confondue avec le MVP économique ESP32-S3 seul, qui nécessite son propre watchdog indépendant et sa propre gate TX.

## 1. Décision d'architecture proposée

Étudier **deux TPS3850-Q1 indépendants**, un par contrôleur :
- U_WD_HOST surveille exclusivement le heartbeat ESP32-S3 ;
- U_WD_RT surveille exclusivement le heartbeat STM32G4.

Chaque circuit reçoit son propre WDI. Aucun heartbeat n'est multiplexé ou recalculé par l'autre MCU. Les deux sorties de supervision de chaque composant (RESET et WDO) participent à l'autorisation globale : la permission n'est valide que si les deux rails supervisés sont bons et si les deux watchdogs sont dans leur fenêtre valide.

Le TPS3850-Q1 est un **candidat plus adapté à l'analyse d'un heartbeat anormal** que le TPS3435-Q1, car son watchdog est à fenêtre : une transition WDI doit survenir après la limite basse et avant la limite haute. Le TPS3435-Q1 reste un candidat alternatif si le besoin se limite à un timeout simple avec sortie latched, mais il ne détecte pas un heartbeat trop rapide.

## 2. Données fabricant confirmées

Pour TPS3850-Q1 :
- qualification automobile AEC-Q100, température de jonction/ambiante spécifiée jusqu'à +125 °C ;
- alimentation VDD de 1,6 à 6,5 V ;
- watchdog à fenêtre programmable ;
- WDI déclenché sur front descendant ;
- WDO open-drain, actif bas, asserté lors d'une erreur watchdog ; il revient après le délai tRST configuré ;
- RESET open-drain, actif bas, maintenu pendant reset et lorsque SENSE est hors fenêtre ;
- lorsque RESET est bas, WDO est en haute impédance : **RESET et WDO doivent donc être examinés ensemble**, pas seulement WDO ;
- en mode watchdog désactivé, WDI doit tout de même être maintenu à un niveau logique défini.

Références fabricant :
- Produit : https://www.ti.com/product/TPS3850-Q1
- Datasheet Rev. B : https://www.ti.com/lit/ds/symlink/tps3850-q1.pdf

Pour TPS3435-Q1 :
- watchdog de timeout programmable, pas de fenêtre ;
- variantes avec sortie WDO latched disponibles ;
- sortie WDO active bas, open-drain ou push-pull selon variante ;
- entrée WDI déclenchée par front descendant ;
- plage VDD 1,04 à 6,0 V et qualification AEC-Q100 selon fiche fabricant.

Références :
- Produit : https://www.ti.com/product/TPS3435-Q1
- Datasheet Rev. B : https://www.ti.com/lit/ds/symlink/tps3435-q1.pdf

## 3. Brochage fonctionnel TPS3850-Q1 — boîtier VSON-10 DRC

Le brochage ci-dessous est celui du package DRC, vue de dessus, extrait de la datasheet TI. Il ne valide pas encore l'empreinte KiCad ni le land pattern :

| Broche | Signal | Rôle dans le schéma |
|---:|---|---|
| 1 | VDD | alimentation du superviseur depuis le rail logique choisi |
| 2 | CWD | programmation du timeout/fenêtre par condensateur ou configuration fabricant |
| 3 | SET0 | configuration fenêtre/timeout selon table TI |
| 4 | CRST | programmation du délai RESET/WDO |
| 5 | GND | masse logique |
| 6 | SET1 | configuration fenêtre/timeout selon table TI |
| 7 | WDI | heartbeat du contrôleur surveillé, front descendant |
| 8 | WDO | défaut watchdog, open-drain actif bas |
| 9 | RESET | reset rail/supervision, open-drain actif bas |
| 10 | SENSE | mesure du rail supervisé |
| Pad | Thermal pad | connexion au plan GND selon land pattern TI |

Le mode de configuration des broches SET0/SET1/CWD et les condensateurs CWD/CRST doivent être choisis à partir des tableaux et équations de la révision datasheet effectivement retenue. Aucune valeur n'est figée dans cette note.

## 4. Logique d'autorisation — contrat de schéma

Pour chaque watchdog i (HOST et RT), définir :
- WD_i_RESET_OK : RESET haut (sortie libérée) ;
- WD_i_WINDOW_OK : WDO haut (sortie libérée) ;
- WD_i_VALID = WD_i_RESET_OK AND WD_i_WINDOW_OK.

Puis :

    SAFETY_OK =
        PWR_GOOD_SYS
      AND WD_HOST_VALID
      AND WD_RT_VALID
      AND MODULE_VALID
      AND MODULE_FAULT_CLEAR
      AND SESSION_OWNER_VALID
      AND NOT FAULT_LATCH

La permission SAFE_PERMIT est générée par logique matérielle et ne vient jamais d'une GPIO. Elle possède un pull-down physique et des gates locales qui restent inhibées si le superviseur, la logique ou leur alimentation disparaît.

Attention à l'état open-drain : RESET et WDO ont chacun leur rappel vers le domaine logique approprié, mais une absence de VDD, un circuit non peuplé ou une rupture de piste ne doivent jamais être interprétés comme une autorisation. La logique d'autorisation doit être conçue en mode « permission positive » avec pull-down matériel sur la sortie finale, et analysée en état power-off.

## 5. Verrouillage du défaut et réarmement

WDO TPS3850-Q1 est une sortie temporisée, pas un verrou permanent. La base doit donc mémoriser le défaut watchdog dans un latch externe :
- toute assertion WDO ou RESET provoque la mise en défaut ;
- la permission tombe immédiatement et les gates locales coupent les sorties ;
- le défaut reste mémorisé après le retour du heartbeat ;
- le réarmement exige une action locale distincte, hors session, après vérification des deux watchdogs, des rails, de l'absence de cible active et du retour des sorties à l'état sûr ;
- le redémarrage USB ou la reconnexion du module ne réarme jamais le latch.

Le composant de latch et sa logique de remise à zéro restent à sélectionner. La mise à zéro ne doit pas pouvoir être demandée par un simple paquet USB ou SPI.

## 6. Limites et points à fermer

1. Confirmer si les deux MCU sont réellement présents dans la révision matérielle concernée. Le MVP ESP32-S3 seul n'utilise pas U_WD_RT.
2. Choisir le rail de VDD et le rail mesuré par SENSE pour chaque superviseur ; analyser les états pendant la montée/descente des alimentations.
3. Choisir la fenêtre WDI à partir du heartbeat firmware réel, des tolérances d'horloge et des latences maximales ; inclure les cas trop rapide et trop lent.
4. Dimensionner CWD/CRST depuis les équations TI et les tolérances des condensateurs.
5. Sélectionner la logique de latch et les gates locales en tenant compte des états power-off, des entrées flottantes et du back-power.
6. Vérifier le package, le land pattern, le pad thermique et les règles d'assemblage usine.
7. Établir la table de défauts fil ouvert/court-circuit pour WDI, WDO, RESET, SAFE_PERMIT et les retours de masse.
8. Définir les testpoints sans permettre de forcer WDI, WDO ou SAFE_PERMIT.

**Aucun heartbeat firmware, délai, fréquence, seuil, condensateur, résistance, latch ou MPN de gate n'est fixé ici.** Le TPS3850-Q1 reste une présélection à comparer à une implémentation watchdog timeout + latch TPS3435-Q1. Aucun schéma KiCad, ERC/DRC, build, test ou essai matériel n'a été exécuté.
