# Découverte USB native Windows

Le CLI C# remplace désormais les commandes historiques Python de découverte USB sur Windows. Options natives : `--help`, `--list-ports` (aucune ouverture), `--port COM5 ping|caps|status|verify` (ASCII), et `--port COM5 verify --binary` (prototype binaire isolé). La forme antérieure `--port COM5` reste un alias binaire. Les ports sont énumérés sans envoyer de commande ; les descriptions, VID et PID non établis restent inconnus plutôt que supposés. Les échanges refusent toute identité ou capacité non canonique, les réponses incomplètes, les contrôles ASCII et les délais dépassés.


Uniquement le prototype ESP32-S3 binaire isolé. Aucun J2534, CAN réel ni flash implémenté par cet outil. Après reset du prototype, identifier le port COM dans Windows et lancer `dotnet run --project host/windows-discovery -- --port COM5` en remplaçant COM5. Les contrôles identité textuelle, statut, CRC et ordre n'authentifient pas cryptographiquement le périphérique. Ne pas connecter véhicule ou puce. `--self-test` effectue exclusivement des échanges simulés. .NET 8 requis. Le pilote Pass-Thru reste un lot distinct.

## Native CU/1 read campaign (development only)

`WindowsDiscovery --j1979-usb --port COM5 --key-file <32-byte-provisioned-key> --tx <hex> --rx <hex> --budget-ms 60000 --vehicle <label> --ecu <label> --connector <profile> --capture <new.cj> --output <new.json>` (add `--extended` only for a documented 29-bit pair). Requires interactive approval and qualified hardware/firmware. No discovery fallback, no mutating commands. The JSON includes independent frame and semantic campaign checks, observed VIN, per-step raw evidence and summary. Physical provenance is not established; the native offline CJ/1 decoder can independently inspect the raw capture.

`WindowsDiscovery export-j1979-capture --input campaign.cj --output campaign.json --vehicle "Camaro 2012" --ecu ECM --connector bench` (optional `--vin DOCUMENTED_VIN`; alias `--j1979-capture`). The same command is exposed in CamaroDiag.J2534Bridge.exe. It reuses the CJ/1 decoder and report serializer without opening a COM port, requiring a credential or claiming physical provenance. Output creation is exclusive. A partial or mismatched capture is retained as JSON with a nonzero exit status.

Recette distincte en lecture seule, port COM explicite, clé provisionnée hors session, fichiers exclusifs. Pas de support sur le firmware de découverte.
