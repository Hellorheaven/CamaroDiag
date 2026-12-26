using System.Drawing;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private TabPage BuildKnowledgeTab()
    {
        var tab = new TabPage("Knowledge / FlexFuel");
        var panel = Grid();
        var reference = new TextBox { ReadOnly = true, Dock = DockStyle.Fill };
        var candidate = new TextBox { ReadOnly = true, Dock = DockStyle.Fill };
        var result = new TextBox
        {
            Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical,
            Dock = DockStyle.Fill, Font = new Font("Consolas", 10)
        };
        var selectReference = Button("Choisir la référence");
        var selectCandidate = Button("Choisir le fichier");
        var compare = Button("Comparer les fichiers");
        const string filter = "Images binaires (*.bin)|*.bin|Tous les fichiers (*.*)|*.*";
        selectReference.Click += (_, _) => { ChooseFile(reference, false, filter); result.Clear(); };
        selectCandidate.Click += (_, _) => { ChooseFile(candidate, false, filter); result.Clear(); };
        Row(panel, "Image de référence", reference, selectReference);
        Row(panel, "Image à comparer", candidate, selectCandidate);
        WideRow(panel, new Label
        {
            AutoSize = true,
            Text = KnowledgeBuildKey.Configured
                ? "Clé Knowledge intégrée à la compilation. Actualisez le corpus, puis consultez-le hors connexion."
                : "Version de développement sans clé Knowledge. Comparaison locale disponible."
        }, 42);
        var inspectCorpus = Button("Actualiser Knowledge");
        var cacheStatus = Button("État du cache");
        var search = Button("Rechercher");
        var dtc = new TextBox { Dock = DockStyle.Fill, MaxLength = 9, CharacterCasing = CharacterCasing.Upper };
        cacheStatus.Enabled = search.Enabled = KnowledgeBuildKey.Configured;
        inspectCorpus.Enabled = KnowledgeBuildKey.Configured;
        var knowledgeActions = new FlowLayoutPanel { Dock = DockStyle.Fill };
        knowledgeActions.Controls.Add(inspectCorpus);
        knowledgeActions.Controls.Add(cacheStatus);
        WideRow(panel, knowledgeActions, 46);
        var make = new TextBox { Dock = DockStyle.Fill, MaxLength = 96 };
        var model = new TextBox { Dock = DockStyle.Fill, MaxLength = 96 };
        var year = new TextBox { Dock = DockStyle.Fill, MaxLength = 4 };
        var engine = new TextBox { Dock = DockStyle.Fill, MaxLength = 96 };
        Row(panel, "Marque (facultatif)", make);
        Row(panel, "Modèle", model);
        Row(panel, "Année modèle", year);
        Row(panel, "Code moteur (facultatif)", engine);
        Row(panel, "DTC / FLEXFUEL / PID:01:52", dtc, search);
        WideRow(panel, compare, 46);
        WideRow(panel, result, 240);
        WideRow(panel, new Label
        {
            AutoSize = true,
            Text = "Comparaison binaire locale, sans écriture ni envoi de fichier. Les différences d’octets ne permettent pas d’identifier une table ou de confirmer l’activation FlexFuel."
        }, 62);
        compare.Click += async (_, _) =>
        {
            if (string.IsNullOrWhiteSpace(reference.Text) || string.IsNullOrWhiteSpace(candidate.Text))
            {
                result.Text = "Sélectionnez les deux fichiers.";
                return;
            }
            string a = reference.Text, b = candidate.Text;
            selectReference.Enabled = selectCandidate.Enabled = compare.Enabled = inspectCorpus.Enabled = cacheStatus.Enabled = search.Enabled = false;
            result.Text = "Comparaison locale…";
            try
            {
                var detail = await Task.Run(() => KnowledgeNativeComparison.CompareFilesDetailed(a, b));
                var report = detail.Binary;
                if (IsDisposed || Disposing || result.IsDisposed) return;
                result.Text = $"Référence : {report.ReferenceSize:N0} octets\r\n" +
                    $"Fichier local : {report.CandidateSize:N0} octets\r\n" +
                    $"Octets comparés : {report.Compared:N0}\r\n" +
                    $"Octets différents : {report.Changed:N0}\r\n" +
                    $"Plages modifiées : {report.ChangedRanges:N0}\r\n" +
                    $"Octets supplémentaires — référence : {report.ReferenceOnly:N0}, candidat : {report.CandidateOnly:N0}\r\n" +
                    (report.Equal ? "Fichiers identiques." : "Fichiers différents.");
                if (detail.FlexFuel is { } flex)
                {
                    result.AppendText($"\r\n\r\nFlexFuel inter-OS : 12648907 → {flex.candidateOs}, {flex.matchedFieldCount}/7 champs candidats.\r\n");
                    result.AppendText(flex.referenceIsFirst ? "Le premier fichier est la référence 2012.\r\n" : "Le second fichier est la référence 2012.\r\n");
                    foreach (var window in flex.windows)
                    {
                        result.AppendText($"{window.region} — ancrages 16/32/64 : {string.Join("/", window.matchCounts)}\r\n");
                        foreach (var field in window.fields)
                            result.AppendText($"{field.key} : position fichier 0x{field.candidateFileOffset:X}, {field.equalBytes}/{field.length} octets égaux.\r\n");
                    }
                    result.AppendText("Correspondances structurelles uniquement ; aucune définition OBD ni activation prouvée.");
                }
            }
            catch (Exception ex) when (ex is IOException or InvalidDataException or ArgumentException or UnauthorizedAccessException or NotSupportedException)
            {
                if (!result.IsDisposed) result.Text = "Impossible de comparer les fichiers. Vérifiez leur accès et leur taille (64 Mio maximum).";
            }
            finally
            {
                if (!compare.IsDisposed)
                {
                    selectReference.Enabled = selectCandidate.Enabled = compare.Enabled = true;
                    inspectCorpus.Enabled = cacheStatus.Enabled = search.Enabled = KnowledgeBuildKey.Configured;
                }
            }
        };
        inspectCorpus.Click += async (_, _) =>
        {
            selectReference.Enabled = selectCandidate.Enabled = compare.Enabled = inspectCorpus.Enabled = cacheStatus.Enabled = search.Enabled = false;
            result.Text = "Téléchargement et vérification du corpus signé…";
            try
            {
                var info = await KnowledgeNativeNetwork.SyncAsync();
                if (IsDisposed || Disposing || result.IsDisposed) return;
                result.Text = $"Corpus authentifié et cache chiffré actualisé.\r\n" +
                    $"Séquence : {info.Sequence}, révision : {info.Revision}\r\n" +
                    $"Fiches : {info.Entries:N0}, sources : {info.Sources:N0}\r\n" +
                    "Aucune donnée locale envoyée. Aucun corpus en clair enregistré.";
            }
            catch (Exception)
            {
                if (!result.IsDisposed) result.Text = "Corpus non accessible ou non valide. Vérifiez la connexion et la version de l’application.";
            }
            finally
            {
                if (!compare.IsDisposed)
                {
                    selectReference.Enabled = selectCandidate.Enabled = compare.Enabled = true;
                    inspectCorpus.Enabled = cacheStatus.Enabled = search.Enabled = KnowledgeBuildKey.Configured;
                }
            }
        };
        async Task LocalOperation(Func<string> action)
        {
            selectReference.Enabled = selectCandidate.Enabled = compare.Enabled =
                inspectCorpus.Enabled = cacheStatus.Enabled = search.Enabled = false;
            result.Text = "Consultation du cache local…";
            try
            {
                string text = await Task.Run(action);
                if (!IsDisposed && !Disposing && !result.IsDisposed) result.Text = text;
            }
            catch (Exception)
            {
                if (!result.IsDisposed) result.Text = "Cache absent, invalide ou code défaut incorrect. Actualisez Knowledge si nécessaire.";
            }
            finally
            {
                if (!compare.IsDisposed)
                {
                    selectReference.Enabled = selectCandidate.Enabled = compare.Enabled = true;
                    inspectCorpus.Enabled = cacheStatus.Enabled = search.Enabled = KnowledgeBuildKey.Configured;
                }
            }
        }
        cacheStatus.Click += async (_, _) => await LocalOperation(() =>
        {
            var info = KnowledgeNativeCache.Status();
            return $"Cache local vérifié.\r\nSéquence : {info.Sequence}, révision : {info.Revision}\r\nFiches : {info.Entries:N0}, sources : {info.Sources:N0}";
        });
        search.Click += async (_, _) =>
        {
            string code = dtc.Text;
            KnowledgeNativeScope.Vehicle? vehicle = null;
            if (new[] { make.Text, model.Text, year.Text, engine.Text }.Any(v=>!string.IsNullOrWhiteSpace(v)))
            {
                if (!int.TryParse(year.Text, out int modelYear)) { result.Text = "Renseignez la marque, le modèle et une année modèle valide."; return; }
                vehicle = new(make.Text, model.Text, modelYear, engine.Text);
            }
            await LocalOperation(() =>
            {
                var response = KnowledgeNativeSearch.QueryCache(code, true, vehicle);
                var output = new System.Text.StringBuilder();
                output.AppendLine($"Recherche {response.Code} — révision {response.Revision}");
                if (response.Code=="FLEXFUEL" || response.Code.StartsWith("PID:01:",StringComparison.Ordinal))
                    output.AppendLine("Documentation carburant uniquement : aucune mesure physique ni activation FlexFuel déduite.");
                output.AppendLine("Références documentaires : applicabilité au véhicule non confirmée.");
                if (response.Hits.Count == 0) output.AppendLine("Aucune fiche correspondante.");
                foreach (var hit in response.Hits)
                {
                    output.AppendLine().AppendLine(hit.Topic + " — " + hit.Id);
                    output.AppendLine(hit.ScopeStatus == "documented_scope" ? "Périmètre documentaire concordant (véhicule non vérifié)." : "Périmètre à confirmer.");
                    output.AppendLine(hit.Summary);
                    if (hit.Scope.Length > 0) output.AppendLine("Périmètre : " + hit.Scope);
                    output.AppendLine("Limites : " + hit.Limitations);
                    foreach (var source in hit.Sources)
                        output.AppendLine("Source : " + source.Id + " · " + source.Url + (source.Locator.Length == 0 ? "" : " · " + source.Locator));
                }
                if (response.Truncated) output.AppendLine("Résultats limités aux 30 premières fiches.");
                return output.ToString();
            });
        };
        tab.Controls.Add(panel);
        return tab;
    }
}
