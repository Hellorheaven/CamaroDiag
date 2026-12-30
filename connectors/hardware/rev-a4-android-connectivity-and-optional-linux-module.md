# Rev A4 — connectivité Android directe et module Linux/DoIP optionnel

**Date : 30 décembre 2026**  
**Statut : décision d'architecture de travail, à confirmer par schéma et essais de débit.**

## 1. Décision d'architecture

La configuration de base retenue pour poursuivre l'étude est :

- **2 × STM32G4** pour les interfaces de bus automobiles, les horodatages et le traitement temps réel ;
- **1 × ESP32-S3 intégré** pour la connectivité hôte, le lien direct Android/PC et les services réseau embarqués ;
- **un emplacement ou module Raspberry Pi optionnel**, installé uniquement lorsqu'un besoin Linux plus riche ou une fonction DoIP le justifie.

Le Raspberry Pi n'est donc ni obligatoire pour le diagnostic courant, ni nécessaire pour connecter un téléphone ou une tablette Android. L'ESP32-S3 reste présent dans la configuration de base ; le Pi étend les capacités au lieu de remplacer le chemin de connectivité essentiel.

## 2. Connexion directe Android — exigence de base

Le connecteur doit fonctionner directement avec un téléphone ou une tablette Android, sans PC, Raspberry Pi, routeur externe ni adaptateur OBD intermédiaire.

Deux transports directs sont à prévoir :

1. **USB-C filaire** : le connecteur agit comme périphérique USB ; Android agit comme hôte USB via USB OTG/USB Host. Le schéma devra préciser le rôle USB-C/CC, l'alimentation, la protection ESD et le comportement si le téléphone ne fournit pas assez de courant. Le protocole applicatif devra être supporté par l'application Android (par exemple USB CDC si les pilotes Android visés le permettent, sinon interface USB spécifique avec gestion explicite des permissions).
2. **Wi-Fi direct** : l'ESP32-S3 peut créer un point d'accès local (SoftAP) auquel Android se connecte sans routeur. Le protocole applicatif doit être identique à celui d'USB autant que possible.

Le BLE peut être conservé pour l'appairage, la configuration ou des commandes légères ; il ne constitue pas le transport principal des flux de diagnostic sans mesure démontrant un débit et une latence suffisants.

Le PC doit également pouvoir se connecter directement en USB. Les sessions Android et PC ne doivent pas devenir deux maîtres concurrents : un seul contrôleur de diagnostic actif à la fois, sauf définition ultérieure d'un mode observateur explicitement limité.

## 3. Rôle de l'ESP32-S3

L'ESP32-S3 assure le point d'entrée hôte et réseau de la version de base :

- USB périphérique vers Android et PC, selon le mode USB et le protocole finalement retenus ;
- Wi-Fi SoftAP et éventuellement mode station ;
- BLE facultatif pour appairage/provisionnement ;
- transport de messages versionnés vers STM32G4-A ;
- découverte du connecteur, gestion des sessions et transfert des journaux.

Il ne commande jamais directement les broches TXD des transceivers, les gates de sécurité, les rails ECU ou VPROG. Il ne peut pas produire SAFE_PERMIT. Les deux STM32G4 et la chaîne matérielle d'interlock conservent leurs responsabilités.

## 4. Rôle du Raspberry Pi optionnel

Le Raspberry Pi est ajouté comme module Linux ou plateforme compagnon lorsque le besoin est réel :

- pile et services Linux spécifiques ;
- outils ou bibliothèques qui ne sont pas raisonnablement portables sur ESP32 ;
- journalisation et stockage plus importants ;
- passerelle réseau ou interface applicative évoluée ;
- traitement DoIP, **à condition** d'ajouter l'interface Ethernet automobile appropriée.

Pour DoIP, le Pi ne suffit pas à lui seul : il faut une interface MAC/contrôleur Ethernet exploitable et un PHY 100BASE-T1 automobile, avec couplage, protection et câblage adaptés. L'Ethernet 100BASE-TX/100 Mb/s d'un Pi n'est pas directement un port 100BASE-T1.

Le module Pi communique avec le contrôleur temps réel par une liaison définie et bornée (SPI ou Ethernet interne selon l'étude de module). Sa panne, son retrait ou son absence ne doivent pas empêcher l'utilisation directe Android/USB/Wi-Fi de la base ni altérer l'état sûr des bus.

## 5. Pourquoi ne pas remplacer simplement l'ESP32-S3 par un Pi ?

Un Pi 3B peut potentiellement offrir une connexion Android en Wi-Fi si son interface Wi-Fi et le mode point d'accès sont configurés et validés. Un Pi 2B ou Pi 1B/B+ ne dispose pas du Wi-Fi intégré ; il faudrait un adaptateur additionnel.

La connexion USB directe Android est un autre sujet : les ports USB-A standard des Pi 3B/2B/1B sont des ports hôtes. Il ne faut pas supposer qu'ils fournissent un port USB périphérique/gadget adapté à Android. Le connecteur micro-USB d'alimentation d'un Pi standard n'est pas à considérer comme une interface USB device sans preuve spécifique à la carte et à sa révision.

Ainsi, une variante Pi-only pourrait éventuellement assurer Android par Wi-Fi après validation, mais elle ne remplace pas proprement et universellement le chemin USB périphérique direct. La base ESP32-S3 + 2 STM32G4 évite cette dépendance et garde le Pi comme extension.

## 6. Contrat logiciel commun USB/Wi-Fi

USB et Wi-Fi doivent transporter le même protocole applicatif autant que possible :

- négociation de version et capacités ;
- identifiant de session et identifiant unique du connecteur ;
- longueur maximale explicite et framing borné ;
- séquence, type de message, statut et CRC ;
- délais, contrôle de flux et comportement sur perte de liaison ;
- authentification/appairage pour le réseau ;
- rejet des commandes hors session et des versions incompatibles.

Le CRC protège contre les corruptions accidentelles ; il ne remplace pas l'authentification. Le Wi-Fi SoftAP doit utiliser des identifiants uniques par appareil, sans mot de passe partagé par défaut. Le provisionnement et la rotation des identifiants devront être définis.

L'application Android ne doit jamais pouvoir piloter directement une émission physique : elle soumet une demande au service hôte, qui la transmet au contrôleur temps réel ; l'autorisation de transmission reste soumise aux conditions techniques et à l'interlock indépendant.

## 7. Périmètre produit proposé

| Configuration | Composition | Usage |
|---|---|---|
| Base autonome | 2 × STM32G4 + ESP32-S3 | OBD/diagnostic courant, Android USB-C direct, Android Wi-Fi direct, PC USB |
| Extension Linux | Base + module Raspberry Pi | Services Linux, stockage, outils et passerelle avancée |
| Extension DoIP | Base + module Linux + interface 100BASE-T1 dédiée | DoIP après sélection et validation du PHY, du couplage et de la cible |

Le Raspberry Pi déjà possédé par l'utilisateur sert d'abord au prototypage externe. Son intégration physique dans le boîtier ne sera décidée qu'après étude de l'alimentation, du démarrage, du stockage, de la température, des vibrations, du connecteur et du coût.

## 8. Points à vérifier avant gel

- mode USB device réellement retenu sur ESP32-S3 et compatibilité avec les versions Android ciblées ;
- alimentation USB-C, rôles CC, limites de courant et comportement OTG ;
- débit réel simultané USB/Wi-Fi ↔ ESP32 ↔ SPI ↔ STM32G4 ;
- SoftAP, sécurité, provisionnement et reconnexion Android ;
- protocole de session et arbitrage Android/PC/Pi ;
- interface exacte du module Pi vers la base ;
- PHY 100BASE-T1 et architecture MAC pour DoIP ;
- coût additionnel du slot/module Pi et intérêt d'une version DoIP distincte.

Aucun schéma, routage, BOM finale, firmware opérationnel, test, build ou validation matérielle n'est revendiqué par cette note.
