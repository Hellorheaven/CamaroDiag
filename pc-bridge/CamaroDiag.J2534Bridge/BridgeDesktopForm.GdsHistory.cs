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
        var grid = new TableLayoutPanel { Dock = DockStyle.Fill, Padding = new Padding(12), ColumnCount = 1, RowCount = 9 };
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100));
        for (int i = 0; i < 8; i++) grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
        var notice = new Label { AutoSize = true, Dock = DockStyle.Fill,
            Text = T("Aperçu hors ligne : corps historique de 92 octets ou message GMLAN TX/RX déjà réassemblé (sans en-tête CAN ni ISO-TP). Aucune requête ECU.",
                     "Offline preview: 92-byte history body or previously assembled TX/RX GMLAN message (without CAN or ISO-TP framing). No ECU request.") };
        var input = new TextBox { Multiline = true, ScrollBars = ScrollBars.Vertical, Height = 96, Dock = DockStyle.Fill, MaxLength = 16385 };
        var secondInput = new TextBox { Multiline = true, ScrollBars = ScrollBars.Vertical,
            Height = 68, Dock = DockStyle.Fill, MaxLength = 1025,
            AccessibleName = T("Second historique facultatif (92 octets hexadécimaux)",
                "Optional second history (92 hex bytes)") };
        var mode = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList, Dock = DockStyle.Fill };
        mode.Items.AddRange([T("Corps historique (92 octets)", "History body (92 bytes)"), "GMLAN TX", "GMLAN RX", T("Comparer TX / RX", "Compare TX / RX")]);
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
            bool pair = mode.SelectedIndex == 3;
            layout.Enabled = order.Enabled = history;
            secondInput.Enabled = history || pair;
            secondInput.MaxLength = pair ? 16385 : 1025;
            secondInput.AccessibleName = pair ? T("Réponse RX assemblée", "Assembled RX response") : T("Second historique facultatif", "Optional second history");
            button.Text = pair || (history && secondInput.TextLength > 0)
                ? T("Comparer hors ligne", "Compare offline")
                : T("Analyser hors ligne", "Preview offline");
            button.Enabled = mode.SelectedIndex >= 0 && input.TextLength > 0 && input.TextLength <= limit &&
                (!history || (layout.SelectedIndex >= 0 && order.SelectedIndex >= 0 &&
                              secondInput.TextLength <= 1024)) && (!pair || secondInput.TextLength is >0 and <=16384);
            if (input.TextLength > limit || (history && secondInput.TextLength > 1024))
                status.Text = T("Entrée trop longue.", "Input too long.");
        }
        input.TextChanged += (_, _) => Reset();
        secondInput.TextChanged += (_, _) => Reset();
        mode.SelectedIndexChanged += (_, _) => Reset();
        layout.SelectedIndexChanged += (_, _) => Reset();
        order.SelectedIndexChanged += (_, _) => Reset();
        button.Click += (_, _) =>
        {
            output.Clear();
            if (mode.SelectedIndex < 0) return;
            if (mode.SelectedIndex == 3)
            {
                var comparison=GmlanEnvelopePreview.Compare(input.Text,secondInput.Text);
                status.Text=comparison is null?T("Messages hexadécimaux invalides.","Invalid hexadecimal messages."):
                    T("Comparaison de forme seulement : aucun bus, route ou échange ECU vérifié.",
                      "Shape comparison only: no verified bus, route or ECU exchange.");
                if(comparison is not null)output.Text=JsonSerializer.Serialize(comparison,new JsonSerializerOptions{WriteIndented=true});
                return;
            }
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
            {
                if (secondInput.TextLength == 0)
                    output.Text = JsonSerializer.Serialize(result, new JsonSerializerOptions { WriteIndented = true });
                else
                {
                    var second = GdsCalibrationHistoryPreview.Decode(secondInput.Text,
                        layout.SelectedIndex == 0 ? "per-slot" : "global",
                        order.SelectedIndex == 0 ? "be" : "le");
                    var comparison = second is null ? null : GdsCalibrationHistoryPreview.Compare(result, second);
                    status.Text = comparison is null
                        ? T("Second buffer invalide : exactement 92 octets.", "Invalid second buffer: exactly 92 bytes.")
                        : T("Comparaison de deux historiques candidats, sans chronologie ECU vérifiée.",
                            "Comparing two candidate histories; ECU chronology unverified.");
                    if (comparison is not null)
                        output.Text = JsonSerializer.Serialize(comparison, new JsonSerializerOptions { WriteIndented = true });
                }
            }
        };
        grid.Controls.Add(notice, 0, 0);
        grid.Controls.Add(mode, 0, 1);
        grid.Controls.Add(input, 0, 2);
        grid.Controls.Add(secondInput, 0, 3);
        grid.Controls.Add(layout, 0, 4);
        grid.Controls.Add(order, 0, 5);
        grid.Controls.Add(button, 0, 6);
        grid.Controls.Add(status, 0, 7);
        grid.Controls.Add(output, 0, 8);
        tab.Controls.Add(grid);
        return tab;
    }
}
