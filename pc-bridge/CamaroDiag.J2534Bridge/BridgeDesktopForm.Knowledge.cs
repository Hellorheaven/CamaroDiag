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
                ? "Clé Knowledge intégrée à la compilation. Vérification du corpus disponible."
                : "Version de développement sans clé Knowledge. Comparaison locale disponible."
        }, 42);
        var inspectCorpus = Button("Vérifier le corpus Knowledge");
        inspectCorpus.Enabled = KnowledgeBuildKey.Configured;
        WideRow(panel, inspectCorpus, 46);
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
            selectReference.Enabled = selectCandidate.Enabled = compare.Enabled = inspectCorpus.Enabled = false;
            result.Text = "Comparaison locale…";
            try
            {
                var report = await Task.Run(() => KnowledgeNativeComparison.CompareFiles(a, b));
                if (IsDisposed || Disposing || result.IsDisposed) return;
                result.Text = $"Référence : {report.ReferenceSize:N0} octets\r\n" +
                    $"Fichier local : {report.CandidateSize:N0} octets\r\n" +
                    $"Octets comparés : {report.Compared:N0}\r\n" +
                    $"Octets différents : {report.Changed:N0}\r\n" +
                    $"Plages modifiées : {report.ChangedRanges:N0}\r\n" +
                    $"Octets supplémentaires — référence : {report.ReferenceOnly:N0}, candidat : {report.CandidateOnly:N0}\r\n" +
                    (report.Equal ? "Fichiers identiques." : "Fichiers différents.");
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
                    inspectCorpus.Enabled = KnowledgeBuildKey.Configured;
                }
            }
        };
        inspectCorpus.Click += async (_, _) =>
        {
            selectReference.Enabled = selectCandidate.Enabled = compare.Enabled = inspectCorpus.Enabled = false;
            result.Text = "Téléchargement et vérification du corpus signé…";
            try
            {
                var info = await KnowledgeNativeNetwork.InspectAsync();
                if (IsDisposed || Disposing || result.IsDisposed) return;
                result.Text = $"Corpus authentifié et déchiffré en mémoire.\r\n" +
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
                    inspectCorpus.Enabled = KnowledgeBuildKey.Configured;
                }
            }
        };
        tab.Controls.Add(panel);
        return tab;
    }
}
