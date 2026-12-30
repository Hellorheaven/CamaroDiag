# Rev A3 — chaîne d'interlock matérielle indépendante

**Statut : architecture électrique fonctionnelle à capturer en schéma, non fabricable.** Cette note complète le contrat du fond de panier et la proposition de brochage. Elle ne sélectionne pas encore les portes logiques, transistors, superviseurs secondaires, résistances ou empreintes.

## 1. But et frontière de sécurité

La chaîne doit empêcher qu'un blocage logiciel, une GPIO figée, un reset partiel ou une perte de communication laisse une sortie active. Elle couvre :
- émission des transceivers OBD et BENCH ;
- activation des buffers de programmation du module banc d'essai ;
- activation des alimentations commutées de cible lorsqu'elles existent.

La chaîne n'autorise jamais directement une écriture ECU. Elle fournit uniquement une permission matérielle de sortie ; l'autorisation logicielle, l'identité de cible et le consentement restent des contrôles séparés.

## 2. Conditions cumulatives

La permission globale n'est valide que si toutes les conditions ci-dessous sont réunies :

| Condition | Source | Défaut / absence |
|---|---|---|
| SYS_PGOOD | superviseur des rails logiques | permission retirée |
| HOST_WD_OK | watchdog indépendant du contrôleur hôte | permission retirée |
| RT_WD_OK | surveillance indépendante du contrôleur temps réel, si présent | permission retirée |
| MODULE_VALID | présence + identité + révision vérifiées | module inhibé |
| MODULE_FAULT_CLEAR | FAULT_N et diagnostics du module | permission retirée |
| LOCAL_SESSION_VALID | propriétaire de session local, pas un paquet USB brut | permission retirée |
| TARGET_POWER_OK | mesures et limites propres au module, si alimentation cible | permission retirée |
| OUTPUT_REQUEST | demande de sortie issue du pilote local | sortie inactive |

La logique de permission doit être câblée de façon que la perte de son alimentation, le reset ou l'absence de commande maintienne les gates locales dans leur état inhibé. Le signal SAFE_PERMIT du fond de panier ne doit pas être piloté directement par une GPIO MCU.

## 3. Partition recommandée

### Base commune
- supervision de +5V_LOGIC et des rails internes ;
- surveillance temporelle des heartbeats des contrôleurs réellement présents ;
- génération de SAFE_PERMIT par logique matérielle indépendante ;
- résistance de rappel imposant l'état interdit lorsque la logique est hors tension ;
- mémorisation/verrouillage d'un défaut jusqu'à une séquence de réarmement explicite ;
- retour d'état indépendant vers le firmware pour journalisation, sans lui déléguer la coupure.

### Chaque module
- gate locale placée au plus près des drivers/buffers ;
- rappels passifs imposant TX inactif / buffers désactivés / alimentation cible coupée ;
- entrée de permission qui ne peut pas forcer une sortie si le module est non alimenté ;
- coupure locale sur défaut propre au module, même si la base maintient par erreur SAFE_PERMIT ;
- détection de retrait et de perte de liaison.

Cette duplication est volontaire : la base retire l'autorisation globale, le module coupe physiquement sa propre voie.

## 4. Candidat de supervision : TPS3850-Q1

La fiche TI décrit le TPS3850-Q1 comme un superviseur automobile avec fenêtre OV/UV et watchdog de fenêtre programmable, sorties open-drain, entrée WDI unique, plage VDD 1,6 à 6,5 V et température -40 à +125 °C. Cela en fait un **candidat pour une branche de surveillance**, pas un interlock complet validé.

Limite architecturale importante : une entrée WDI unique ne surveille pas indépendamment deux MCU. Si ESP32-S3 et STM32G4 restent tous deux présents, il faut soit :
- deux canaux de watchdog indépendants et une combinaison matérielle de leurs états de défaut ;
- soit un superviseur multi-entrées réellement adapté, avec preuve documentaire de son comportement ;
- soit modifier l'architecture de contrôle et démontrer qu'un seul contrôleur indépendant est propriétaire de toutes les sorties.

Il ne faut pas relier deux heartbeats sur WDI ni faire calculer par un MCU le heartbeat de l'autre : cela détruirait l'indépendance recherchée.

Autres points à vérifier sur la fiche complète avant sélection : configuration des seuils SENSE, fonctionnement du WDI/WDO, temporisations, états pendant la montée/descente des rails, comportement des sorties lorsque VDD est absent, limites de courant des sorties et stratégie de réarmement. La désactivation du watchdog par broche ne doit pas être accessible en fonctionnement normal.

Fiche fabricant : https://www.ti.com/product/TPS3850-Q1

## 5. Sortie de permission et états électriques

La polarité finale des signaux du watchdog ne doit pas être choisie par intuition. Avant capture :
1. établir la table vérité du composant exact à partir de sa datasheet ;
2. vérifier l'état de chaque sortie en power-off, power-up, brownout, timeout, défaut OV/UV et fil ouvert ;
3. concevoir une adaptation qui transforme chaque défaut en inhibition locale ;
4. vérifier qu'un fil coupé, un connecteur absent ou un buffer non alimenté ne peut pas être interprété comme une permission ;
5. ajouter une résistance matérielle qui maintient chaque gate en état interdit en l'absence de commande ;
6. vérifier qu'aucune broche de test, aucun jumper et aucun mode boot ne peut forcer la permission.

Les sorties open-drain d'un superviseur ne sont pas automatiquement fail-safe contre un fil ouvert. La polarité, les résistances de rappel et l'étage logique doivent être conçus ensemble ; un simple pull-up d'une sortie « fault active low » peut transformer un fil coupé en faux état sain.

## 6. Matrice de défauts minimale à couvrir au schéma

| Défaut injecté | Résultat matériel exigé |
|---|---|
| Base non alimentée | toutes les gates locales inhibées |
| Reset d'un MCU | permission retirée |
| Heartbeat absent, trop lent ou trop rapide | défaut watchdog, permission retirée |
| MCU bloqué avec GPIO de demande à 1 | watchdog retire la permission |
| SPI bloqué / CS actif | aucune permission supplémentaire accordée |
| Module absent ou ID invalide | module désactivé |
| FAULT_N actif ou incohérent | sorties locales coupées, session verrouillée |
| Mesure hors plage / ADC invalide | alimentation cible coupée si applicable |
| SAFE_PERMIT interrompu | module en état interdit |
| Module retiré en session | coupure locale immédiate et invalidation session |
| Réapparition de l'alimentation | aucun redémarrage automatique d'une sortie ; nouvelle séquence d'admission |

## 7. Livrables nécessaires avant schéma final

- choix documenté du watchdog par heartbeat indépendant ;
- table vérité complète de chaque sortie et de son adaptation ;
- schéma de logique de combinaison et de verrouillage de défaut ;
- schéma de gate locale M-OBD, M-BENCH et M-TEST ;
- analyse des chemins de back-power et des fils ouverts/courts-circuits ;
- valeurs de résistances et délais calculés à partir des composants exacts ;
- testpoints de mesure sans possibilité de forcer les sorties ;
- revue croisée des états OFF, STARTUP, IDLE, SESSION et FAULT.

Aucune valeur de fréquence heartbeat, délai, seuil de tension, résistance ou numéro de broche n'est inventé dans cette note. Aucun test matériel, test logiciel, build ou CI n'a été exécuté.


## 8. Surveillance des deux contrôleurs — comparaison des watchdogs

La proposition de deux TPS3850-Q1 (un WDI indépendant par MCU), le traitement conjoint des sorties RESET/WDO et le latch externe requis sont détaillés dans [rev-a3-watchdog-supervisor-selection.md](rev-a3-watchdog-supervisor-selection.md). Le TPS3435-Q1 de l'étude Rev A2 reste l'alternative à timeout simple avec sortie latched ; il ne détecte pas un heartbeat trop rapide.
