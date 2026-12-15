using System.Globalization;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private TabPage BuildGdsHistoryTab()
    {
        bool fr = CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "fr";
        string T(string french, string english) => fr ? french : english;
        var tab = new TabPage(T("Historique ECU / GMLAN", "ECU history / GMLAN"));
        var grid = new TableLayoutPanel { Dock = DockStyle.Fill, Padding = new Padding(12), ColumnCount = 1, RowCount = 8 };
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        for (int i = 0; i < 7; i++) grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
        var notice = new Label { AutoSize = true, Dock = DockStyle.Fill,
            Text = T("Aperçu hors ligne : corps historique de 92 octets ou message GMLAN TX/RX déjà réassemblé (sans en-tête CAN ni ISO-TP). Aucune requête ECU.",
                     "Offline preview: 92-byte history body or previously assembled TX/RX GMLAN message (without CAN or ISO-TP framing). No ECU request.") };
        var input = new TextBox { Multiline = true, ScrollBars = ScrollBars.Vertical, Height = 96, Dock = DockStyle.Fill, MaxLength = 16385 };
        var mode = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList, Dock = DockStyle.Fill };
        mode.Items.AddRange([T("Corps historique (92 octets)", "History body (92 bytes)"), "GMLAN TX", "GMLAN RX"]);
        mode.SelectedIndex = 0;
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
            bool history = mode.SelectedIndex == 0;
            int limit = history ? 1024 : 16384;
            layout.Enabled = order.Enabled = history;
            button.Enabled = mode.SelectedIndex >= 0 && input.TextLength > 0 && input.TextLength <= limit &&
                (!history || (layout.SelectedIndex >= 0 && order.SelectedIndex >= 0));
            if (input.TextLength > limit) status.Text = T("Entrée trop longue.", "Input too long.");
        }
        input.TextChanged += (_, _) => Reset();
        mode.SelectedIndexChanged += (_, _) => Reset();
        layout.SelectedIndexChanged += (_, _) => Reset();
        order.SelectedIndexChanged += (_, _) => Reset();
        button.Click += (_, _) =>
        {
            output.Clear();
            if (mode.SelectedIndex < 0) return;
            if (mode.SelectedIndex != 0)
            {
                var envelope = GmlanEnvelopePreview.Decode(mode.SelectedIndex == 1 ? "tx" : "rx", input.Text);
                status.Text = envelope is null
                    ? T("Message hexadécimal invalide.", "Invalid hexadecimal message.")
                    : T("Classification candidate uniquement — aucune association requête/réponse ni validation véhicule.",
                        "Candidate classification only — no request/reply pairing or vehicle verification.");
                if (envelope is not null)
                    output.Text = JsonSerializer.Serialize(envelope, new JsonSerializerOptions { WriteIndented = true });
                return;
            }
            if (input.TextLength > 1024 || layout.SelectedIndex < 0 || order.SelectedIndex < 0) return;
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
        grid.Controls.Add(mode, 0, 1);
        grid.Controls.Add(input, 0, 2);
        grid.Controls.Add(layout, 0, 3);
        grid.Controls.Add(order, 0, 4);
        grid.Controls.Add(button, 0, 5);
        grid.Controls.Add(status, 0, 6);
        grid.Controls.Add(output, 0, 7);
        tab.Controls.Add(grid);
        return tab;
    }
}
