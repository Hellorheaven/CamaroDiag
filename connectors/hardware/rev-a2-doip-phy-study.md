# CamaroDiagConnector Rev A2 — étude PHY DoIP 100BASE-TX

**Statut :** présélection de PHY et contraintes d'interface. Pas de schéma validé, pas de magnétics choisis, pas de BOM d'achat.

## 1. Besoin exact

Le connecteur J1962 DoIP défini par ISO 13400-3 utilise IEEE 802.3 **100BASE-TX**. ISO 13400-4 décrit deux affectations de broches sur J1962. Il faut donc un PHY 10/100BASE-TX avec interface MAC MII ou RMII, une interface MDI différentielle via magnétics adaptés, protections, et un routage de pins conforme aux options 1/2.

Ne pas substituer un PHY 100BASE-T1 directement au PHY DLC. 100BASE-T1 est un lien mono-paire utilisé dans le réseau embarqué ; ce serait un port séparé si le périmètre CamaroDiagConnector l'exige ultérieurement.

## 2. Candidat principal — TI DP83848Q-Q1

Le TI DP83848Q-Q1 est un candidat cohérent pour le PHY DoIP DLC :
- statut fabricant : ACTIVE ;
- PHY automobile AEC-Q100 Grade 2, plage annoncée −40 à +105 °C ;
- 10/100 Mbps, 100BASE-TX ;
- interfaces MAC MII ou RMII ;
- interface 3,3 V ;
- auto-negotiation et Auto-MDIX ;
- boîtier WQFN 40 broches.

Source officielle : https://www.ti.com/product/DP83848Q-Q1

Ce candidat correspond à la couche physique 100BASE-TX requise par ISO 13400-3. Il ne comprend pas à lui seul le MAC Ethernet, les magnétics, la connectique, la protection de ligne ni la pile DoIP.

## 3. Architecture d'interface

- Domaine réseau : processeur/SoC avec MAC Ethernet MII ou RMII, MDIO/MDC et ressources DMA suffisantes.
- PHY : DP83848Q-Q1 à l'étude ; reset, strap pins, horloge de référence, alimentation analogique/numérique et découplages suivant datasheet exacte.
- MDI : paire TX et paire RX 100BASE-TX, magnétics/transformateur Ethernet adaptés à la bande, isolation et environnement véhicule.
- Côté DLC : affectation ISO 13400-4 option 1 ou option 2, ligne d'activation pin 8 contrôlée, matrice exclusive et protection ESD/transitoires dimensionnée.
- Côté hôte : Ethernet host distinct ou bridge réseau ; ne pas relier directement les broches DLC au RJ45 hôte sans isolation et architecture de routage.
- DoIP : découverte, activation, routage et diagnostic au niveau logiciel selon ISO 13400-2/-3, indépendamment du choix du PHY.

## 4. Impacts sur le choix du processeur réseau

Le processeur réseau doit disposer d'un MAC Ethernet MII/RMII exploitable et de broches dédiées pour MDC/MDIO, reset et interruptions/indications de lien. Le choix du SoC doit être revu en conséquence. Ne pas présumer que l'ESP32-S3 offre un MAC Ethernet MII/RMII natif adapté à ce raccordement ; si conservé, un contrôleur MAC externe ou un bridge Ethernet doit être explicitement ajouté et justifié.

Le lien interne entre le processeur réseau et le processeur temps réel reste à définir séparément : il ne doit pas consommer le port PHY DoIP DLC ni partager les signaux MDI du véhicule.

## 5. Composants non sélectionnés

Aucun MPN de magnétics, connecteur, protection ESD, filtre commun-mode, oscillateur ou alimentation analogique n'est retenu. Ils doivent être choisis à partir :
- du schéma de référence TI et des recommandations datasheet ;
- des exigences ISO 13400-3 sur le lien physique et le connecteur ;
- des contraintes de l'environnement véhicule, CEM, isolation et transitoires ;
- des options de broches J1962 utilisées ;
- des contraintes de routage contrôlé des paires et de retour de courant.

Le DP83848Q-Q1 est une **présélection**, pas une validation finale. Avant de le figer, confirmer le package exact, le statut de la référence de commande, l'horloge, les straps, la compatibilité MAC du SoC, les magnétics recommandés et la disponibilité de la documentation complète.

## 6. Comparaison avec 100BASE-T1

| Fonction | 100BASE-TX sur DLC DoIP | 100BASE-T1 embarqué |
|---|---|---|
| Standard physique | IEEE 802.3 100BASE-TX / ISO 13400-3 | IEEE 802.3bw / OPEN Alliance |
| Conducteurs | deux paires différentielles | une paire torsadée |
| PHY candidat | TI DP83848Q-Q1 | NXP TJA1103 ou TI DP83TC8xx selon interface |
| Usage VCI | raccordement J1962 DoIP | port distinct pour réseau embarqué |
| Interchangeabilité | non | non |

## 7. Conclusion

DP83848Q-Q1 devient le candidat principal pour le PHY DoIP **au connecteur J1962**. La sélection du MAC/SoC, des magnétics, de l'ESD, de la protection et du routage reste ouverte. Le TJA1103 et les DP83TC8xx restent des familles 100BASE-T1 distinctes, pas des remplaçants directs du PHY 100BASE-TX DLC.
