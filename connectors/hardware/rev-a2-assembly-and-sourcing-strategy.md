# CamaroDiagConnector — stratégie d'assemblage DIY sans fabricant

**Décision prioritaire :** prototype assemblable par l'utilisateur, budget total inférieur à 70 €. Aucun recours à un fabricant de PCB/PCBA ou à un assembleur. Aucun CMS à souder par l'utilisateur.

## 1. Règles non négociables

- Acheter des cartes de développement et modules entièrement assemblés.
- Vérifier que les headers, borniers et connecteurs sont déjà installés.
- Aucune soudure CMS, aucun travail à air chaud, aucun pochoir ni reprise fine.
- L'utilisateur peut réaliser les soudures THT simples nécessaires au connecteur J1962 et au câblage.
- Privilégier les borniers à ressort, headers montés, câbles préfabriqués et connecteurs enfichables.
- Aucun achat sans accord explicite.
- Budget total cible 40–55 €, plafond absolu 70 € livré.

## 2. Assemblage du MVP

1. Fixer la carte ESP32-WROOM DevKit dans un petit boîtier.
2. Fixer le module CAN FD préassemblé MCP2518FD + ISO1042 isolé + TVS/ESD.
3. Relier SPI, interruption, reset et alimentation logique par connecteurs enfichables courts.
4. Relier le bornier CAN du module au connecteur J1962 : pins 6/14 et masses 4/5 uniquement.
5. Laisser J1962 pin 16 (VBAT) et toutes les lignes legacy non connectées.
6. Alimenter l'ESP32 par USB depuis l'hôte ; aucun prélèvement de puissance sur le véhicule.
7. Fermer le boîtier et immobiliser le faisceau pour éviter traction et court-circuit.

Le module CAN doit être livré avec ses headers et bornier déjà installés. Si une variante impose une soudure CMS ou une opération non réalisable au fer classique, elle est rejetée.

## 3. Ce que nous ne fabriquons pas

Aucun PCB personnalisé, carte mère, matrice DLC universelle, carte de puissance J2534, carte DoIP ou sous-ensemble CMS. Les documents Rev A2 historiques décrivant ces cartes ne sont pas des instructions d'achat ou de fabrication du MVP.

## 4. Limites

L'isolation et la TVS annoncées par le fabricant du module doivent être confirmées sur la référence livrée. Cela ne démontre pas à lui seul une qualification complète aux transitoires automobiles. Pas de raccordement véhicule avant revue du brochage, de la protection et des états sûrs du module réel. Ne pas câbler la broche 16 dans cette version.

Aucun fabricant, aucune commande, aucun montage et aucun essai n'ont été effectués.
