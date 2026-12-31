using System.Globalization;

namespace CamaroDiag.J2534Bridge;

internal static class BridgeCommandLineHelpSelfTests
{
    internal static int Run()
    {
        int checks = 0;
        void Require(bool valid, string description)
        {
            checks++;
            if (!valid) throw new InvalidOperationException(
                "Bridge CLI help test failed: " + description);
        }

        foreach (var option in new[] { "--help", "--HELP", "-h", "/?" })
            Require(BridgeCommandLineHelp.IsHelpToken(option), "supported help alias");
        Require(!BridgeCommandLineHelp.IsHelpToken("--self-test"), "not help");
        Require(!BridgeCommandLineHelp.IsHelpToken("--help--program"), "no substring matching");

        Require(BridgeCommandLineHelp.IsHelpRequest(["--help"]), "standalone help");
        Require(BridgeCommandLineHelp.IsHelpRequest(["--program-e39-bench", "--help"]),
            "help always wins over hardware command dispatch");
        Require(!BridgeCommandLineHelp.IsHelpRequest(["--self-test"]), "test remains separate");
        Require(BridgeCommandLineHelp.Run(["--help", "--program-e39-bench"]) == 2,
            "mixed help cannot proceed to programming or bridge startup");

        var english = BridgeCommandLineHelp.Render(CultureInfo.GetCultureInfo("en-US"));
        var french = BridgeCommandLineHelp.Render(CultureInfo.GetCultureInfo("fr-FR"));
        Require(english.Contains("Usage:", StringComparison.Ordinal), "English resource");
        Require(french.Contains("Utilisation", StringComparison.Ordinal), "French resource");
        foreach (var option in new[] {
            "--self-test", "--probe-drivers", "--list-ports", "--discover-connector",
            "--inspect-write-journal", "--inspect-e39-image", "--inspect-flexfuel-cross-os", "--port 35001"
        })
        {
            Require(english.Contains(option, StringComparison.Ordinal), "English " + option);
            Require(french.Contains(option, StringComparison.Ordinal), "French " + option);
        }
        foreach (var option in new[] {
            "--doip-discover", "--doip-status", "--doip-exchange", "--doip-backup", "--doip-verify-backup", "--confirm-read true",
            "--listen-ipv6-ifindex", "--multicast-ipv6-ifindex",
            "--doip-version", "--uds-p2-ms", "--uds-p2-star-ms", "--sequence", "--expected-vin",
            "--power-mode true", "--broadcast-ip", "--vin", "--eid",
            "--trace-file", "--routing-activation-type", "--routing-oem-data",
            "--monitor-did", "--obd-monitor-did", "--monitor-dids", "--obd-monitor-dids",
            "--samples", "--interval-ms", "--ecu-inventory",
            "--uds-did", "--uds-scaling-did", "--uds-dtc-mask", "--uds-dtc-count-mask",
            "--uds-snapshot", "--uds-snapshot-record", "--uds-extended-dtc", "--uds-extended-record",
            "--uds-supported-dtcs", "--uds-permanent-dtcs", "--uds-snapshot-index", "--uds-historical-dtc", "--uds-fault-counters", "--obd-identify",
            "--uds-severity-count", "--uds-severity-list", "--uds-severity-status", "--uds-severity-info",
            "--uds-memory", "--uds-memory-mask", "--uds-memory-snapshot", "--uds-memory-extended", "--uds-memory-record",
            "--uds-stored-record", "--uds-extended-record-support", "--uds-extended-record-data", "--uds-extended-record-size",
            "--uds-mirror-mask", "--uds-mirror-count", "--uds-mirror-extended", "--uds-mirror-record",
            "--uds-legacy-emissions-mask", "--uds-legacy-emissions-count",
            "--tls true", "--tester", "--ecu", "--payload"
        })
        {
            Require(english.Contains(option, StringComparison.Ordinal) &&
                    french.Contains(option, StringComparison.Ordinal),
                "DoIP CLI help options present in both languages: " + option);
        }
        Require(english.Contains("ACTIVE", StringComparison.Ordinal) &&
                french.Contains("ACTIVE", StringComparison.Ordinal),
            "DoIP multicast active discovery is distinguished from passive listening.");
        Require(english.Contains("version=0x02/0x03/0x04", StringComparison.Ordinal) &&
                french.Contains("version=0x02/0x03/0x04", StringComparison.Ordinal),
            "DoIP discovered protocol versions displayed in French and English.");
        Require(english.Contains("consent", StringComparison.OrdinalIgnoreCase) &&
                french.Contains("consentement", StringComparison.OrdinalIgnoreCase),
            "Both CLI help resources warn that DoIP exchanges require consent.");
        Require(BridgeCommandLineHelp.Run(["--doip-exchange", "--help"]) == 2,
            "Help with DoIP UDS exchange cannot reach any socket or ECU.");

        foreach (var option in new[] {"--j1979-mode09-info",
            "--inspect-j1979-mode09-availability", "--inspect-j1979-mode09-data",
            "--j1979-mode09-read", "--verify-j1979-mode09-data-report",
            "--info-type", "--output-json", "--timeout-ms"})
            Require(english.Contains(option, StringComparison.Ordinal) &&
                    french.Contains(option, StringComparison.Ordinal),
                "Mode 09 CLI and evidence options are localized in both help resources.");
        Require(english.Contains("no adapter", StringComparison.OrdinalIgnoreCase) &&
                french.Contains("sans ouverture", StringComparison.OrdinalIgnoreCase),
            "Offline Mode 09 inspection is clearly distinguished from physical CAN discovery.");
        Require(english.Contains("no hardware qualification", StringComparison.OrdinalIgnoreCase) &&
                french.Contains("sans qualification matérielle", StringComparison.OrdinalIgnoreCase),
            "Mode 09 documentation does not claim vehicle validation.");
        Require(english.Contains("--verify-j1979-mode09-report",
                    StringComparison.Ordinal) &&
                french.Contains("--verify-j1979-mode09-report",
                    StringComparison.Ordinal),
            "Mode 09 offline replay command documented in both languages.");
        Require(english.Contains("SHA-256", StringComparison.Ordinal) &&
                french.Contains("SHA-256", StringComparison.Ordinal),
            "Offline review distinguishes byte-bound proof from ECU authentication.");
        foreach (var option in new[] {"--j1979-pids",
            "--verify-j1979-pids-report", "--j1979-mode",
            "--freeze-frame", "--output-json"})
            Require(english.Contains(option,StringComparison.Ordinal) &&
                french.Contains(option,StringComparison.Ordinal),
                "Both locales document physical PID evidence and independent offline review.");
        Require(english.Contains("no automatic retry",StringComparison.OrdinalIgnoreCase) &&
            french.Contains("aucune mutation",StringComparison.OrdinalIgnoreCase),
            "Physical PID availability documents read-only scope and retry protection.");
        Require(english.Contains("issue #115", StringComparison.Ordinal) &&
                french.Contains("issue #115", StringComparison.Ordinal),
            "Windows/Linux CLI parity roadmap stays explicit");

        foreach(var command in new[]{"scan-can --adapter-index","--j1979-legacy --port COM5",
            "--confirm-dedicated-adapter","legacy-anonymous.json","legacy-selected.json"})
            Require(english.Contains(command,StringComparison.Ordinal)&&french.Contains(command,StringComparison.Ordinal),
                "Native migration command documented: "+command);
        Console.WriteLine($"PASS: {checks} Windows offline help checks.");
        return checks;
    }
}
