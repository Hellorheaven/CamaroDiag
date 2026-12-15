using System.Globalization;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private TabPage BuildGdsHistoryTab()
    {
        bool fr = CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "fr";
        string T(string french, string english) => fr ? french : english;
        var tab = new TabPage(T("Historique ECU", "ECU history"));
        var grid = new TableLayoutPanel { Dock = DockStyle.Fill, Padding = new Padding(12), ColumnCount = 1, RowCount = 7 };
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        for (int i = 0; i < 6; i++) grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
        var notice = new Label { AutoSize = true, Dock = DockStyle.Fill,
            Text = T("Aperçu expérimental hors ligne : 92 octets de données déjà capturés, sans en-tête CAN. Aucune requête ECU, aucune validation de compatibilité.",
                     "Experimental offline preview: 92 previously captured data bytes, without CAN framing. No ECU request or compatibility verification.") };
        var input = new TextBox { Multiline = true, ScrollBars = ScrollBars.Vertical, Height = 96, Dock = DockStyle.Fill, MaxLength = 1025 };
        var layout = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList, Dock = DockStyle.Fill };
        layout.Items.AddRange([T("Compteur par emplacement", "Per-slot counter"), T("Compteur global", "Global event count")]);
        var order = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList, Dock = DockStyle.Fill };
        order.Items.AddRange(["Big-endian", "Little-endian"]);
        var button = new Button { AutoSize = true, Text = T("Analyser hors ligne", "Preview offline"), Enabled = false };
        var status = new Label { AutoSize = true, Dock = DockStyle.Fill };
        var output = new TextBox { Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Both, WordWrap = false, Dock = DockStyle.Fill };
        void Reset()
        {
            output.Clear();
            status.Text = "";
            button.Enabled = input.TextLength > 0 && input.TextLength <= 1024 && layout.SelectedIndex >= 0 && order.SelectedIndex >= 0;
            if (input.TextLength > 1024) status.Text = T("Entrée trop longue.", "Input too long.");
        }
        input.TextChanged += (_, _) => Reset();
        layout.SelectedIndexChanged += (_, _) => Reset();
        order.SelectedIndexChanged += (_, _) => Reset();
        button.Click += (_, _) =>
        {
            output.Clear();
            if (layout.SelectedIndex < 0 || order.SelectedIndex < 0) return;
            var result = GdsCalibrationHistoryPreview.Decode(input.Text,
                layout.SelectedIndex == 0 ? "per-slot" : "global",
                order.SelectedIndex == 0 ? "be" : "le");
            status.Text = result is null
                ? T("Entrée invalide : exactement 92 octets hexadécimaux.", "Invalid input: exactly 92 hexadecimal bytes.")
                : T("Interprétation candidate — non validée sur véhicule.", "Candidate interpretation — not vehicle verified.");
            if (result is not null)
                output.Text = JsonSerializer.Serialize(result, new JsonSerializerOptions { WriteIndented = true });
        };
        grid.Controls.Add(notice, 0, 0);
        grid.Controls.Add(input, 0, 1);
        grid.Controls.Add(layout, 0, 2);
        grid.Controls.Add(order, 0, 3);
        grid.Controls.Add(button, 0, 4);
        grid.Controls.Add(status, 0, 5);
        grid.Controls.Add(output, 0, 6);
        tab.Controls.Add(grid);
        return tab;
    }
}
