# CamaroDiag 2.1.2 — 19 décembre 2026

## Reprise
Base bc6ab63. Sources relues : CanTraceFilter, CanTraceAnalyzer, CamaroDiagApp, VehicleControl, MileageAuditEngine et leurs tests associés.

## Modifications
- Filtrage CAN par largeur explicite 11/29 bits et par canal de capture observé. Un identifiant court sans largeur explicite accepte les deux formats. Une largeur ou un canal inconnu ne satisfait pas un filtre explicite.
- Affichage des identifiants étendus sur huit chiffres et du canal lorsqu'il est disponible. Saisie hexadécimale avec préfixe 0x prise en charge.
- Recherche séparée des métadonnées et du contenu CAN pour éviter les correspondances entre champs sans rapport.
- Signalement d'une identité VIN non vérifiée ou différente pour tous les rapports kilométriques, y compris sans ligne OBD A6.
- Catalogue HVAC : qualification limitée aux profils Camaro dont le millésime VIN correspond à 2012. Le texte des commandes qualifiées reflète leur état.

## Vérification
Cas de régression ajoutés aux suites de release pour les formats et canaux CAN ainsi que la qualification du catalogue HVAC. Ressources XML anglaises et françaises validées, sans noms de chaînes en double. Suite de release non lancée. Aucun essai véhicule effectué.

## Limites et suite
Les commandes HVAC physiques restent dépendantes de profils constructeur et de leur raccordement au transport. Le catalogue ne fournit pas de trames constructeur à lui seul. Valider les profils et les parcours sur véhicule lors des essais groupés. Aucun changement de workflow, de branche ou de corpus.
