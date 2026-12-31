# FlexFuel E39 — qualification statique de lecture mémoire et déclencheur de persistance

Reprise de cddacf281603a78052b40fef19ae9ec4925084b0 et de WORKLOG_2026-12-18_E39_LOCAL_DIDS. Original de l'archive privée du 17 décembre relu, SHA-256 ea44da6299bd981df99e0664f6f72c0a3245c740c0b6f66d9c1373d0e915f854. Aucun BIN ou HPT ajouté au dépôt. L'OS de référence a déjà été comparé aux dix variantes.

## Déclencheur de sauvegarde (preuve statique)

Le seul appel direct au relais 0x22BEDC (qui rejoint la sauvegarde 0x2270C4) est à 0x2714C8, dans la fonction 0x271458. Celle-ci attend qu'au moins un des trois indicateurs RAM (r15+17441, r14+23824, r15+17498) soit non nul. Elle effectue alors une séquence de préparation, le contrôle des groupes persistants précédemment identifié et le passage à une routine de transition à 0xC5A3C. Le chemin se termine par une boucle, et non par un retour normal auprès de la requête diagnostique. L'identification du rôle exact des trois états sur un véhicule reste à qualifier.

La table du planificateur à 0xC73D8 possède, à l'index zéro, le descripteur 0xC74A8, avec masque 1 dans sa sous-structure 0xC77C4. Son wrapper 0xC6BE4 appelle le corps de tâche 0xC4FD8 via 0xC6C2C ; 0xC4FE4 appelle 0x271458. Cela établit la route de cette tâche sans présumer la valeur effective du masque de tâches lors d'une commande.

Le service 34 (gestionnaire 0x245460) possède une branche conditionnelle qui écrit 1 dans r15+17498 à 0x2454C4 après avoir préparé une réponse en attente. La tâche de sauvegarde consulte également cet indicateur avant d'appeler 0x22BEE0 et de poursuivre la transition. Le gestionnaire 36 de cet OS ne contient pas une procédure opérationnelle de transfert de calibration ; son corps transmet un code négatif. Ce constat est cohérent avec une transition vers un autre programme plutôt qu'un écrivain de calibration dans le gestionnaire 3B. Aucun appel de programmation n'est ajouté au logiciel.

Le chemin direct de 3B 3B étudié précédemment modifie les groupes RAM, mais n'établit ni déclenchement de ce cycle ni écriture de calibration. Le lien dynamique entre cet état et les sept paramètres reste non démontré. Les éléments ci-dessus n'autorisent ni l'émission d'une commande de transition ni l'accès à une session protégée.

## Nouveau chemin de lecture (GM 23/63)

Le service 23 pointe à 0x2411D8. L'enveloppe statique observée dans le tampon inclut une longueur applicative de sept octets, puis SID, adresse big-endian sur quatre octets et longueur big-endian sur deux octets. La longueur utile est bornée à 1–16 dans ce gestionnaire. À 0x241208, la routine 0x25279C reconstitue l'adresse ; les contrôles sont appelés à 0x241250 et 0x2412A0 ; 0x2412E4 lit l'octet à l'adresse calculée ; la réponse positive 0x63 contient l'écho des quatre octets d'adresse puis les données lues. Il s'agit du format GM de l'OS étudié, pas du format ISO 14229 à ALFI.

Le contrôle 0x226D04 renvoie 1 lorsque la fenêtre ne croise aucune de ses exclusions (deux zones RAM codées en dur et deux plages lues à 0x22B858). Le contrôle 0x226C74 identifie l'appartenance à la plage RAM décrite à 0x22B830. Le gestionnaire possède d'autres branches conditionnelles ; l'inspecteur retient seulement le cas statique conservateur hors RAM et hors exclusions, et ne modélise pas les exceptions de session. Les sept localisations numériques des lectures de calibration déjà relevées satisfont ce prédicat dans l'image de référence.

| Paramètre éditeur | Taille | Résultat statique |
|---|---:|---|
| 201 | 1 | Hors exclusions |
| 20220 | 1 | Hors exclusions |
| 330 | 1 | Hors exclusions |
| 3145 | 2 | Hors exclusions |
| 3146 | 2 | Hors exclusions |
| 3147 | 4 | Hors exclusions |
| 3148 | 4 | Hors exclusions |

Les localisations numériques correspondent aux constantes déjà retrouvées dans le programme, mais aucune réponse physique n'a été acquise. Le passage du prédicat ne prouve pas à lui seul l'identité de la mémoire logique avec le fichier, l'accessibilité de la session sur véhicule, ni la signification d'une valeur. Les numéros éditeur ne sont pas des DID. Aucune commande nouvelle émise.

## Intégration 2.1.2

- Inspecteur natif E39 : analyse du format 23/63, des plages RAM/exclusions et des sept fenêtres existantes ; témoin de la tâche de sauvegarde et du chemin de transition 34. Les résultats restent attachés à l'empreinte OS.
- E39CalibrationReadTrace : comparaison passive limitée aux sept fenêtres exactes. Rejette l'ALFI UDS, les adresses inconnues, tailles incorrectes, échos différents et octets invalides ; conserve la valeur brute non signée (y compris les mots 32 bits). Aucun générateur de requêtes ni nouvelle permission.
- GmlanTraceReview et écran de traces : sélection explicite des deux messages capturés, contrôle du bus, des directions, de l'ordre et de l'absence d'ambiguïté. Projection E39 limitée à la paire 7E0/7E8 ; pas de DID fabriqué. Ressources françaises et anglaises ajoutées, état documentaire dans l'inventaire FlexFuel.
- Régressions synthétiques ajoutées pour les sept fenêtres, écho, taille, adresse, limites et provenance, sans déclenchement de CI.

85 instructions et branches témoins comparées séparément aux octets du BIN original. Pas de compilation ni campagne de tests lancée. Prochaine étape : qualification physique de lecture en campagne de release via un accès GM borné à ces champs, sans modifier la session, puis recherche d'une procédure constructeur documentée pour une modification ciblée. Le code de transmission 23 et la procédure d'écriture ne sont pas qualifiés ni intégrés à cette étape.
