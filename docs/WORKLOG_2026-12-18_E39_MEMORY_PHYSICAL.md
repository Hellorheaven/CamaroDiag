# CamaroDiag 2.1.2 — 18 décembre 2026 — qualification physique E39 GM 23/63

## Reprise
Journal de référence : WORKLOG_2026-12-18_E39_MEMORY_READ.md, commit e6035b303aa80624c394fd196cdef46684f1b2e0. La preuve statique portait sur le format GM 23/63 et sept localisations dans l'image OS 12648907. Ne pas répéter cette analyse en l'absence de nouvelle image ou preuve.

## Développement
- Diagnostic Android (E39CalibrationReadTrace, GmlanFlexFuelCandidateRead, UdsClient, ReadOnlyUdsDiagnostics) : liste fermée des sept fenêtres de référence 201, 20220, 330, 3145–3148. Le parcours VAT existant ajoute une lecture GM legacy ciblée après les deux DID candidats ; double lecture VIN/OS avant et après. Valeurs brutes non signées uniquement ; réponse 63 avec écho exact de 4 octets et taille attendue, ou NRC 7F 23. Pas de service de secours, transition de session, écriture ni scan mémoire.
- Communication Android : ELM/STN sur la paire physique 7E0/7E8, profil 33 ; opération J2534 dédiée, annoncée par le pont et refusée sans capacité négociée. BluetoothObdManager retire la connexion sur exception ou réponse non résolue dans cette réservation. Les anciennes versions du pont continuent les deux lectures VAT sans tentative 23. L'écran FlexFuel distingue les résultats et n'en déduit aucune activation.
- Windows : NativeE39CalibrationRead, NativeFlexFuelVatProbe, J2534Device, BridgeServer, BridgeDesktopForm.Vat : même liste fermée, vérification native du VIN/OS sur le pont avant chaque fenêtre, limite temporelle, arrêt de la session sur une réponse 23 non résolue. Le rapport du bouton local et de la CLI comporte les observations mémoire. La commande générique n'est pas élargie.
- Linux natif SocketCAN : gmlan_identity.hpp/cpp, gmlan_identity_cli.cpp, j1979_isotp.cpp. Même liste et format ; chemin CLI physique existant --flexfuel-candidates, paire 7E0/7E8 et débit 500 kbit/s vérifié. Réponse 63 contrôlée sur adresse et largeur ; rapport distinct des DID. Pas de nouvelle opération de pont réseau Linux dans cette étape.
- Régressions synthétiques ajoutées dans GmlanFlexFuelCandidateReadTest, NativeFlexFuelVatProbe.SelfTest et test_gmlan_identity : séquence exacte, OS différent, écho erroné, pending, valeurs uint32 maximales et compatibilité de l'ancien chemin.

## État de preuve
La disponibilité du code d'acquisition n'est pas une réponse ECU observée. Le VIN/OS ne prouve pas l'empreinte complète du firmware, le modèle de calculateur, le mapping mémoire logique ou l'unité des valeurs, ni l'autorisation d'écrire. Les numéros d'éditeur ne sont pas des DID. Aucun firmware brut, clé ou donnée déchiffrée n'est ajouté au corpus. Aucun changement de Firebase, aucun workflow, ni branche nouvelle. Pas de compilation ni suite de tests lancée conformément au cycle de validation groupée.

## Prochaine étape
Acquérir les réponses réelles lors de la campagne physique de release, comparer aux valeurs du BIN et aux définitions OEM, puis qualifier la procédure d'écriture ciblée par OS et calculateur. Tant que la correspondance et le mécanisme de persistance ne sont pas démontrés, aucune écriture de ces fenêtres n'est intégrée.
