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

## Complément — vérification documentaire Molex

- Consultation du dessin fabricant Molex SD-43025-002 (famille 43025, double rangée, 2 à 24 circuits).
- Le dessin confirme que le réceptacle 43025 s'accouple avec les headers 43045 et utilise les contacts femelles 43030 ou 46235 ; le tableau des variantes donne 43025-2010 pour 20 circuits. Cela confirme la cohérence de famille du candidat 43045-2013 / 43025-2010 / 43030-0001, sans remplacer la vérification des dessins spécifiques et de l'empreinte.
- Le dessin identifie le circuit 1 par une nervure ou un symbole « 1 » selon l'outillage et montre les positions 1/2 sur la vue deux circuits. La table complète contact 2×10 ↔ cavité 1–20 n'est pas encore gelée ; il faut encore rapprocher les vues orientées du connecteur 20 voies et du header accouplé.
- Référence fabricant consultée : https://www.molex.com/content/dam/molex/molex-dot-com/products/automated/en-us/salesdrawingpdf/430/43025/430251210_sd.pdf
- Mise à jour du contrat matériel/firmware, commit `4ab68b13ce221bfd291c00f06eb5772b3b25c21e`.
- Aucun code firmware, schéma, PCB ou test matériel ajouté/exécuté.
