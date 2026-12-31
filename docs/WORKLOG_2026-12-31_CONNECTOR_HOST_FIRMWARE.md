# Journal CamaroDiagConnector — 31 décembre 2026

## Contrat matériel et firmware hôte rev-A4

- Relecture du journal principal `docs/WORKLOG_2026-12-22_FLEXFUEL_UI.md`, de la spécification `connectors/hardware/rev-a4-sbc-host-connector-spec.md` et de l'état documentaire de `connectors/README.md`.
- Création de `connectors/hardware/rev-a4-host-firmware-contract.md`.
- Formalisation des rôles : SBC facultative, ESP32-S3 courtier de session hôte, STM32G4 et interverrouillages comme autorité matérielle ; une seule session maître ; aucune autorité de sortie automobile confiée à l'ESP32-S3.
- Ajout du tableau fonctionnel des contacts du faisceau et des règles d'assemblage usine. La numérotation des cavités Micro-Fit n'est volontairement pas inventée : les vues d'accouplement, le repère de cavité 1 et les tableaux Molex restent à confirmer avant gel.
- Définition documentaire de l'automate ESP32-S3 (BOOT_SAFE, DISCOVERY, HOST_PRESENT, SESSION_GRANTED, REQUEST_PENDING, SESSION_CLOSING, FAULT_LOCKED), des familles de messages et des réactions à perte de liaison. Le protocole binaire hôte reste à spécifier ; CD/1 découverte et CJ/1 preuves restent séparés.
- Commit : `31527be2c741fcec261ac03089fdf31343892b7d` — `docs(hardware): define host link and firmware session contract`.
- Aucun code firmware modifié, aucun schéma KiCad/PCB créé, aucune empreinte ou cavité gelée, aucun achat, build, test, CI, essai matériel ou commande ECU exécuté.
- Suite : vérifier les dessins et accouplements Molex, établir le plan de cavités avec vues orientées, puis spécifier les trames binaires (longueur maximale, séquence, CRC, codes d'erreur, timeout) avant toute implémentation ESP32-S3.
