# Export de la console CAN

L'export complet de la console CAN contient un en-tête lisible suivi du journal d'événements conservé et, lorsque disponible, de l'archive brute de réception.

## Métadonnées de capture

Les lignes `key=value` de l'en-tête décrivent exclusivement l'état logiciel du snapshot exporté :

| Champ | Signification |
|---|---|
| `capture_status` | `COMPLETE_RAW_CAPTURE_ARCHIVE` si une archive brute requise est incluse ; `RAW_ARCHIVE_INCLUDED` si une archive existe sans obligation de capture complète ; `CONSOLE_EVENTS_ONLY` pour un export limité aux événements ; une capture marquée incomplète ne peut pas être exportée comme archive complète. |
| `auto_profile_status` | `MANUAL`, `CONFIRMED`, `FAILED` ou `UNCONFIRMED` selon le mode et l'état de détection. |
| `passive_monitor_command_rejected` | Indique qu'un refus explicite de la commande de moniteur passif a été observé pour la capture. |
| `capture_archive_required` | Indique si l'action d'export exige l'archive brute complète. |
| `raw_archive_included` | Confirme la présence de l'archive brute dans le fichier exporté. |
| `event_journal_included` | Confirme la présence du journal complet d'événements. |
| `decoded_physical_rx_frames` | Nombre de trames physiques RX validées et décodées pendant la capture, indépendamment de la fenêtre d'affichage. |
| `analysis_frame_count` | Nombre de trames conservées dans la fenêtre transmise à l'analyseur. |
| `analysis_window_truncated` | Indique que la fenêtre d'analyse contient moins de trames que le compteur physique RX. |

Ces métadonnées ne constituent pas une preuve d'identité ECU, de réussite d'une commande, ni de couverture intégrale du bus. Un refus de moniteur passif ne signifie pas que le bus est silencieux. Un profil automatique confirmé signifie uniquement qu'une observation correspondante a été obtenue selon la politique de détection ; il ne certifie pas la topologie complète du véhicule.

## Portée

- L'export complet refuse de remplacer une archive brute requise mais absente par la seule fenêtre mémoire.
- L'export récent séparé reste explicitement limité à une fenêtre mémoire et ne doit pas être interprété comme une capture complète.
- Les validations d'exécution et la recette adaptateur/véhicule sont regroupées au jalon 2.1.2.


## Export récent limité (JSON)

L'action `CamaroDiag_CAN_recent_*.json` est volontairement distincte de l'archive complète. Son schéma `camarodiag-can-recent-diagnostics-v1` déclare toujours `completeCapture=false` et `captureCompletenessVerified=false`. Elle exporte uniquement la fenêtre mémoire d'événements et de réception brute : aucune archive brute sur disque ni aucun journal d'événements complet n'est inclus.

Les champs `rawArchiveIncluded=false` et `eventJournalIncluded=false` rendent cette portée explicite. `autoProfileStatus` distingue le mode manuel, le profil automatique confirmé, échoué ou non confirmé. `analysisFrameCount` et `analysisWindowTruncated` indiquent la couverture de la fenêtre d'analyse par rapport au compteur physique RX. Le fichier ne doit jamais être interprété comme un enregistrement complet du bus.

Avant publication, le ViewModel vérifie que le compte, le véhicule, la connexion, la génération de console, les événements, les données brutes, le profil, l'état d'autodétection, le statut d'archive et les compteurs correspondent toujours au snapshot demandé. Une modification concurrente annule la publication.
