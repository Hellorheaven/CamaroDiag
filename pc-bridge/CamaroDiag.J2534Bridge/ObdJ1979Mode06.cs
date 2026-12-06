namespace CamaroDiag.J2534Bridge;

/// <summary>
/// SAE J1979 classic Mode 06 ISO 15765-4 CAN on-board monitor records.
/// Availability bitmaps and individual test records use different response
/// layouts. Known engineering scales use an explicit historical Annex E
/// subset; unknown IDs remain raw, and no monitor verdict is inferred.
/// </summary>
internal static class ObdJ1979Mode06
{
    // ISO 15031-5:2006 Annex D historical identities, not an exhaustive
    // current J1979DA or OEM catalogue. Unassigned IDs remain unnamed.
    internal static string? MonitorKey(byte mid) => mid switch
    {
        >= 0x01 and <= 0x10 => $"o2-b{(mid-1)/4+1}-s{(mid-1)%4+1}",
        >= 0x21 and <= 0x24 => $"catalyst-b{mid-0x20}",
        >= 0x31 and <= 0x34 => $"egr-b{mid-0x30}",
        0x39 => "evap-cap-off",
        0x3A => "evap-leak-090in",
        0x3B => "evap-leak-040in",
        0x3C => "evap-leak-020in",
        0x3D => "evap-purge-flow",
        >= 0x41 and <= 0x50 => $"o2-heater-b{(mid-0x41)/4+1}-s{(mid-0x41)%4+1}",
        >= 0x61 and <= 0x64 => $"heated-catalyst-b{mid-0x60}",
        >= 0x71 and <= 0x74 => $"secondary-air-{mid-0x70}",
        >= 0x81 and <= 0x84 => $"fuel-system-b{mid-0x80}",
        0xA1 => "misfire-general",
        >= 0xA2 and <= 0xAD => $"misfire-cylinder-{mid-0xA1}",
        _ => null
    };

    // Historical ISO 15031-5:2006 tables 161–162. Never infer OEM TIDs.
    internal static string? TestKey(byte mid,byte tid,byte uasid) =>
        mid is >= 1 and <= 0x10 ? tid switch
        {
            1 => "rich-lean-threshold",
            2 => "lean-rich-threshold",
            3 => "switch-voltage-low",
            4 => "switch-voltage-high",
            5 => "rich-lean-time",
            6 => "lean-rich-time",
            7 => "cycle-voltage-min",
            8 => "cycle-voltage-max",
            9 => "transition-interval",
            10 => "sensor-period",
            _ => null
        } : mid is >= 0xA2 and <= 0xAD && uasid==0x24 ? tid switch
        {
            0x0B => "misfire-ewma",
            0x0C => "misfire-cycle-count",
            _ => null
        } : null;

    internal static string TestNamespace(byte tid) => tid switch
    {
        >= 1 and <= 12 => "STANDARD_2006",
        >= 0x80 and <= 0xFE => "MANUFACTURER_DEFINED_2006",
        _ => "RESERVED_2006"
    };

    // GM GMLAN rev4 candidate definitions, not an assertion of ECU applicability.
    internal const string GmMode06Reference="GM-GMLAN-MODE06-REV4";
    internal sealed record GmCandidate(string Key,int? Footnote);
    internal static GmCandidate? FindGmCandidate(byte mid,byte tid,byte uasid) =>
        ((mid<<16)|(tid<<8)|uasid) switch
    {
        0x018220 => new("lambda-transition-ratio",null),
        0x018305 => new("lambda-dynamic-response",null),
        0x01830A => new("lambda-half-period-low-threshold",null),
        0x01840A => new("lambda-half-period-high-threshold",null),
        0x018485 => new("lambda-secondary-trim",null),
        0x018510 => new("lambda-half-period-rich-to-lean",null),
        0x018610 => new("lambda-half-period-lean-to-rich",null),
        0x018710 => new("lambda-half-period-sum",null),
        0x018890 => new("lambda-transition-asymmetry",3),
        0x018906 => new("wideband-slow-response",null),
        0x018EB1 => new("lambda-average-slope",null),
        0x011006 => new("wideband-slow-response",1),
        0x018016 => new("pm-temperature-plausibility",null),
        0x01802B => new("lambda-rich-to-lean-switch-count",10),
        0x018124 => new("pm-temperature-performance-count",16),
        0x01812B => new("lambda-lean-to-rich-switch-count",10),
        0x018241 => new("pm-shunt-current",16),
        0x018341 => new("pm-regeneration-electrode-current",16),
        0x018404 => new("pm-regeneration-electrode-difference",16),
        0x01850C => new("pm-protection-tube-voltage",16),
        0x018724 => new("pm-sensitivity-count",16),
        0x018941 => new("pm-circuit-low-current",21),
        0x018FB1 => new("lambda-positive-slope",null),
        0x0190B1 => new("lambda-negative-slope",null),
        0x019190 => new("lambda-delayed-rich-to-lean",11),
        0x019290 => new("lambda-delayed-lean-to-rich",11),
        0x019310 => new("lambda-dynamic-period",16),
        0x019490 => new("lambda-dynamic-symmetry",16),
        0x019583 => new("pm-protection-tube-signed-performance",21),
        0x019641 => new("pm-processor-current",21),
        0x01981E => new("lambda-stuck-lean-ratio",null),
        0x01990A => new("lambda-stuck-lean-voltage",null),
        0x019A10 => new("lambda-stuck-lean-time",null),
        0x019B10 => new("lambda-stuck-rich-time",null),
        0x01D024 => new("lambda-overrun-plausibility-count",null),
        0x01D124 => new("lambda-dynamic-signal-count",null),
        0x01D210 => new("nox-high-to-low-time",null),
        0x01D211 => new("nox-dynamic-response-time",null),
        0x01D386 => new("nox-high-signal",null),
        0x01D424 => new("nox-signal-debounce-count",null),
        0x01D486 => new("nox-low-signal",null),
        0x01D5AF => new("nox-signal-ewma",null),
        0x01D5B0 => new("nox-signal-ewma",null),
        0x01E010 => new("lambda-increasing-low-time",null),
        0x01E090 => new("lambda-increasing-signed-time",16),
        0x01E110 => new("lambda-increasing-high-time",null),
        0x01E210 => new("lambda-decreasing-low-time",null),
        0x01E290 => new("lambda-decreasing-signed-time",16),
        0x01E310 => new("lambda-decreasing-high-time",14),
        0x01E320 => new("lambda-decreasing-high-ratio",15),
        0x01E430 => new("oxygen-part-load-high",null),
        0x01E530 => new("oxygen-part-load-low",null),
        0x01E610 => new("nox-low-to-high-delay",15),
        0x01E611 => new("nox-low-to-high-time",14),
        0x01E720 => new("nox-low-to-high-ratio",null),
        0x01E8B0 => new("oxygen-overrun-plausibility-percent",null),
        0x01E824 => new("oxygen-overrun-plausibility-count",17),
        0x01E9B0 => new("oxygen-load-plausibility-percent",null),
        0x01E924 => new("oxygen-load-plausibility-count",17),
        0x01EA24 => new("nox-heater-sense-count",null),
        0x01D624 => new("nox-high-to-low-count",16),
        0x01ED24 => new("oxygen-load-plausibility-count",17),
        0x01EDB0 => new("oxygen-overrun-plausibility-percent",16),
        0x01EE24 => new("oxygen-load-plausibility-count",17),
        0x01EEB0 => new("oxygen-load-plausibility-percent",16),
        0x01EF20 => new("nox-self-diagnostic-ratio",16),
        0x01F010 => new("lambda-increasing-low-time",16),
        0x01F090 => new("lambda-sensor2-increasing-signed-time",16),
        0x01F110 => new("lambda-increasing-high-time",16),
        0x01F210 => new("lambda-decreasing-low-time",16),
        0x01F290 => new("lambda-sensor2-decreasing-signed-time",16),
        0x01F320 => new("lambda-decreasing-high-ratio",16),
        0x01F482 => new("nox-sensor1-min-offset",16),
        0x01F582 => new("nox-sensor2-min-offset",16),
        0x01F604 => new("nox-sensor2-slow-response",16),
        0x01F782 => new("nox-sensor3-min-offset",16),
        0x01F820 => new("nox-sensor3-self-diagnostic-ratio",16),
        0x01F990 => new("lambda-sensor3-increasing-time",16),
        0x01FA90 => new("lambda-sensor3-decreasing-time",16),
        0x01FB24 => new("oxygen-sensor3-overrun-count",17),
        0x01FBB0 => new("oxygen-sensor3-overrun-percent",16),
        0x01FC24 => new("oxygen-sensor3-load-count",17),
        0x01FCB0 => new("oxygen-sensor3-load-percent",16),
        0x020520 => new("post-catalyst-fuel-cut-transition",null),
        0x028016 => new("pm-temperature-plausibility",16),
        0x028124 => new("pm-temperature-performance-count",16),
        0x02810A => new("lambda-functional-max-voltage",8),
        0x028241 => new("pm-shunt-current",16),
        0x02820A => new("lambda-functional-min-voltage",8),
        0x028341 => new("pm-regeneration-electrode-current",16),
        0x028404 => new("pm-regeneration-electrode-difference",16),
        0x02850C => new("pm-protection-tube-voltage",16),
        0x028610 => new("post-catalyst-rich-to-lean-delay",null),
        0x028635 => new("post-catalyst-rich-to-lean-delay",null),
        0x028724 => new("pm-sensitivity-count",16),
        0x028941 => new("pm-circuit-low-current",21),
        0x028A24 => new("post-catalyst-open-test",null),
        0x028B0A => new("post-catalyst-rich-test",null),
        0x028C0A => new("post-catalyst-lean-test",null),
        0x02910A => new("post-catalyst-initial-rich-to-lean-delay",null),
        0x02920A => new("post-catalyst-initial-lean-to-rich-delay",null),
        0x029303 => new("post-catalyst-slow-rich-to-lean",null),
        0x029311 => new("post-catalyst-rich-to-lean-gradient-time",16),
        0x029403 => new("post-catalyst-slow-lean-to-rich",null),
        0x029583 => new("pm-protection-tube-signed-performance",21),
        0x029641 => new("pm-processor-current",21),
        0x02D024 => new("lambda-overrun-plausibility-count",16),
        0x02D030 => new("lambda-overrun-plausibility-percent",16),
        0x02D124 => new("lambda-dynamic-signal-count",16),
        0x02D210 => new("nox-high-to-low-time",16),
        0x02D424 => new("nox-signal-debounce-count",16),
        0x02D501 => new("nox-insufficient-peak",null),
        0x02D5AF => new("nox-signal-ewma",null),
        0x02D5B0 => new("nox-signal-ewma",16),
        0x02D601 => new("nox-performance",14),
        0x02D730 => new("oxygen-part-load-high",null),
        0x02D830 => new("oxygen-part-load-low",null),
        0x02E010 => new("lambda-increasing-low-time",16),
        0x02E020 => new("nox-self-diagnostic-ratio",15),
        0x02E081 => new("nox-self-diagnostic-signed",14),
        0x02E090 => new("lambda-sensor1-increasing-signed-time",16),
        0x02E0AF => new("nox-self-diagnostic-signed",16),
        0x02E110 => new("lambda-increasing-high-time",16),
        0x02E181 => new("nox-stuck-in-range",null),
        0x02E1AF => new("nox-stuck-in-range",16),
        0x02E210 => new("lambda-decreasing-low-time",16),
        0x02E281 => new("nox-self-diagnostic-abort",null),
        0x02E290 => new("lambda-sensor1-decreasing-signed-time",16),
        0x02E320 => new("lambda-decreasing-high-ratio",16),
        0x02E610 => new("nox-low-to-high-delay",16),
        0x02E720 => new("nox-low-to-high-ratio",16),
        0x02E824 => new("oxygen-overrun-plausibility-count",17),
        0x02E8B0 => new("oxygen-overrun-plausibility-percent",null),
        0x02E924 => new("oxygen-load-plausibility-count",17),
        0x02E9B0 => new("oxygen-load-plausibility-percent",null),
        0x02EA24 => new("nox-heater-sense-count",null),
        0x02ED24 => new("oxygen-overrun-plausibility-count",17),
        0x02EDB0 => new("oxygen-overrun-plausibility-percent",16),
        0x02EE24 => new("oxygen-load-plausibility-count",17),
        0x02EEB0 => new("oxygen-load-plausibility-percent",16),
        0x02EF20 => new("nox-self-diagnostic-ratio",16),
        0x02F010 => new("lambda-increasing-low-time",null),
        0x02F090 => new("lambda-increasing-signed-time",16),
        0x02F110 => new("lambda-increasing-high-time",null),
        0x02F210 => new("lambda-decreasing-low-time",null),
        0x02F290 => new("lambda-decreasing-signed-time",16),
        0x02F320 => new("lambda-decreasing-high-ratio",null),
        0x02F482 => new("nox-sensor1-min-offset",16),
        0x02F582 => new("nox-sensor2-min-offset",16),
        0x02F604 => new("nox-sensor2-slow-response",16),
        0x02F782 => new("nox-sensor3-min-offset",16),
        0x02F820 => new("nox-sensor3-self-diagnostic-ratio",16),
        0x02F990 => new("lambda-sensor3-increasing-time",16),
        0x02FA90 => new("lambda-sensor3-decreasing-time",16),
        0x02FB24 => new("oxygen-sensor3-overrun-count",17),
        0x02FBB0 => new("oxygen-sensor3-overrun-percent",16),
        0x02FC24 => new("oxygen-sensor3-load-count",17),
        0x02FCB0 => new("oxygen-sensor3-load-percent",16),
        0x051006 => new("wideband-slow-response",1),
        0x05802B => new("lambda-rich-to-lean-switch-count",null),
        0x05812B => new("lambda-lean-to-rich-switch-count",null),
        0x058220 => new("lambda-transition-ratio",null),
        0x05830A => new("lambda-half-period-low-threshold",null),
        0x05840A => new("lambda-half-period-high-threshold",null),
        0x058510 => new("lambda-half-period-rich-to-lean",null),
        0x058610 => new("lambda-half-period-lean-to-rich",null),
        0x058710 => new("lambda-half-period-sum",null),
        0x058890 => new("lambda-transition-asymmetry",null),
        0x058906 => new("wideband-slow-response",null),
        0x058EB1 => new("lambda-average-slope",null),
        0x058FB1 => new("lambda-positive-slope",null),
        0x0590B1 => new("lambda-negative-slope",null),
        0x059190 => new("lambda-delayed-rich-to-lean",null),
        0x059290 => new("lambda-delayed-lean-to-rich",null),
        0x059310 => new("lambda-dynamic-period",16),
        0x059490 => new("lambda-dynamic-symmetry",16),
        0x05981E => new("lambda-stuck-lean-ratio",null),
        0x05990A => new("lambda-stuck-lean-voltage",null),
        0x059A10 => new("lambda-stuck-lean-time",null),
        0x059B10 => new("lambda-stuck-rich-time",null),
        0x060520 => new("post-catalyst-fuel-cut-transition",null),
        0x06810A => new("post-catalyst-below-target-voltage",9),
        0x06820A => new("post-catalyst-above-target-voltage",null),
        0x068610 => new("post-catalyst-rich-to-lean-delay",null),
        0x068A24 => new("post-catalyst-open-test",null),
        0x068B0A => new("post-catalyst-rich-test",null),
        0x068C0A => new("post-catalyst-lean-test",null),
        0x06910A => new("post-catalyst-initial-rich-to-lean-delay",null),
        0x06920A => new("post-catalyst-initial-lean-to-rich-delay",null),
        0x069303 => new("post-catalyst-slow-rich-to-lean",null),
        0x069403 => new("post-catalyst-slow-lean-to-rich",null),
        0x218405 => new("catalyst-normalized-ewma",8),
        0x21A001 => new("catalyst-fuel-cut-exit",null),
        0x21A005 => new("catalyst-normalized-diagnostic",null),
        0x21A086 => new("catalyst-signed-osc-ratio",null),
        0x21A090 => new("catalyst-osc-time-compensation",null),
        0x21A101 => new("catalyst-fuel-cut-exit",null),
        0x228405 => new("catalyst-normalized-ewma",9),
        0x22A001 => new("catalyst-fuel-cut-exit",null),
        0x22A005 => new("catalyst-normalized-diagnostic",null),
        0x22A086 => new("catalyst-signed-osc-ratio",null),
        0x22A090 => new("catalyst-osc-time-compensation",null),
        0x22A101 => new("catalyst-fuel-cut-exit",16),
        0x359A9C => new("vvt-exhaust-response",8),
        0x359B9C => new("vvt-exhaust-angle-error",8),
        0x359D9C => new("vvt-intake-response",8),
        0x359E9C => new("vvt-intake-angle-error",8),
        0x35B024 => new("vvt-intake-phaser-plausibility",null),
        0x35B124 => new("vvt-exhaust-phaser-plausibility",null),
        0x369A9C => new("vvt-exhaust-response",9),
        0x369B9C => new("vvt-exhaust-angle-error",9),
        0x369D9C => new("vvt-intake-response",9),
        0x369E9C => new("vvt-intake-angle-error",9),
        0x36B024 => new("vvt-intake-phaser-plausibility",null),
        0x36B124 => new("vvt-exhaust-phaser-plausibility",null),
        0x398081 => new("evap-tank-gross-leak",null),
        0x39B0FE => new("evap-gross-leak-pressure",null),
        0x39B132 => new("evap-gross-leak-diameter",null),
        0x3AC031 => new("evap-weak-vacuum-volume",12),
        0x3AC03F => new("evap-weak-vacuum-volume",null),
        0x3AC0FD => new("evap-weak-vacuum-pressure",null),
        0x3AC111 => new("evap-weak-vacuum-followup",null),
        0x3BC232 => new("evap-small-leak-diameter",null),
        0x3BC2B0 => new("evap-small-leak-slope",null),
        0x3C8005 => new("evap-natural-vacuum-ewma",null),
        0x3CEA2E => new("evap-pump-tank-restriction",17),
        0x3D8881 => new("purge-valve-leak",null),
        0x3D8C81 => new("canister-vent-restriction",null),
        0x3DC411 => new("evap-purge-natural-vacuum-duration",null),
        0x3DC5FE => new("purge-vacuum-pressure",null),
        0x3DC611 => new("vent-restriction-duration",5),
        0x3DC7FD => new("vent-restriction-pressure",null),
        0x3DC731 => new("vent-restriction-volume",null),
        0x3DEAFE => new("erev-vent-pressure",null),
        0x3DEBFD => new("erev-purge-flow-pressure",null),
        0x3DEC24 => new("erev-vent-performance-count",null),
        0x3DED24 => new("purge-pump-off-speed",16),
        0x3DEE24 => new("purge-pump-on-speed",16),
        0x3DEFFD => new("purge-pump-system-pressure",16),
        0x3DF0FD => new("purge-pump-assembly-pressure",16),
        0x3DF120 => new("purge-pump-pressure-ratio",16),
        0x41D011 => new("heater-activation-duration",null),
        0x41D10F => new("heater-current-feedback",null),
        0x41D224 => new("heater-feedback-sample-count",null),
        0x41D384 => new("heater-resistance-deviation",null),
        0x42D011 => new("heater-activation-duration",null),
        0x42D10F => new("heater-current-feedback",null),
        0x42D224 => new("heater-feedback-sample-count",null),
        0x42D384 => new("heater-resistance-deviation",null),
        0x45D011 => new("heater-activation-duration",null),
        0x45D10F => new("heater-current-feedback",null),
        0x45D224 => new("heater-feedback-sample-count",null),
        0x45D384 => new("heater-resistance-deviation",null),
        0x46D011 => new("heater-activation-duration",null),
        0x46D10F => new("heater-current-feedback",null),
        0x46D224 => new("heater-feedback-sample-count",null),
        0x46D384 => new("heater-resistance-deviation",null),
        0x47D011 => new("heater-activation-duration",null),
        0x47D10F => new("heater-current-feedback",null),
        0x47D224 => new("heater-feedback-sample-count",null),
        0x47D384 => new("heater-resistance-deviation",null),
        0x418114 => new("sensor-impedance",9),
        0x428114 => new("sensor-impedance",8),
        0x458114 => new("sensor-impedance",9),
        0x468114 => new("sensor-impedance",9),
        0x41D311 => new("heater-readiness-duration",null),
        0x41D496 => new("sensor-tip-temperature",null),
        0x45D311 => new("heater-readiness-duration",null),
        0x45D496 => new("sensor-tip-temperature",null),
        0x42D514 => new("heater-resistance-range",null),
        0x46D514 => new("heater-resistance-range",null),
        0x418516 => new("heater-temperature",null),
        0x418610 => new("pm-heater-duration",16),
        0x428610 => new("pm-heater-duration",16),
        0x438610 => new("pm-heater-duration",null),
        0x448610 => new("pm-heater-duration",16),
        0x41D424 => new("uego-heater-temperature-count",null),
        0x42D496 => new("uego-heater-temperature",16),
        0x44D313 => new("heater-resistance",16),
        0x41D924 => new("uego-heater-temperature-count",16),
        0x42D924 => new("uego-heater-temperature-count",16),
        0x43D924 => new("uego-heater-temperature-count",16),
        0x44D924 => new("uego-heater-temperature-count",16),
        0x41FA11 => new("pm-heater-regeneration-duration",16),
        0x42FA11 => new("pm-heater-regeneration-duration",16),
        0x43FA11 => new("pm-heater-regeneration-duration",16),
        0x44FA11 => new("pm-heater-regeneration-duration",16),
        0x43E011 => new("pm-heater-regeneration-duration",null),
        0x43E02F => new("pm-regeneration-percentage",16),
        0x71E024 => new("secondary-air-test-count",null),
        0x71E1FD => new("secondary-air-on-pressure-error",null),
        0x71E2FD => new("secondary-air-closed-valve-pressure-error",null),
        0x71E3FD => new("secondary-air-off-pressure-error",null),
        0x71E502 => new("secondary-air-pressure-variation",null),
        0x72E024 => new("secondary-air-test-count",null),
        0x72E1FD => new("secondary-air-on-pressure-error",null),
        0x72E2FD => new("secondary-air-closed-valve-pressure-error",null),
        0x72E3FD => new("secondary-air-off-pressure-error",null),
        0x72E502 => new("secondary-air-pressure-variation",null),
        0x72E4FD => new("secondary-air-interbank-pressure-difference",null),
        0x72E605 => new("secondary-air-interbank-variation-ratio",16),
        0x81909C => new("cylinder1-injection-retard",21),
        0x81919C => new("cylinder1-injection-advance",21),
        0x81929C => new("cylinder2-injection-retard",21),
        0x81939C => new("cylinder2-injection-advance",21),
        0x81949C => new("cylinder3-injection-retard",21),
        0x81959C => new("cylinder3-injection-advance",21),
        0x81969C => new("cylinder4-injection-retard",21),
        0x81979C => new("cylinder4-injection-advance",21),
        0x81989C => new("cylinder5-injection-retard",21),
        0x81999C => new("cylinder5-injection-advance",21),
        0x819A9C => new("cylinder6-injection-retard",21),
        0x819B9C => new("cylinder6-injection-advance",21),
        0x819C9C => new("cylinder7-injection-retard",21),
        0x819D9C => new("cylinder7-injection-advance",21),
        0x819E9C => new("cylinder8-injection-retard",21),
        0x819F9C => new("cylinder8-injection-advance",21),
        0x81A13C => new("cylinder1-injection-advance-time",14),
        0x81A18F => new("cylinder1-injection-advance-time",15),
        0x81D13C => new("cylinder1-injection-retard-time",14),
        0x81D18F => new("cylinder1-injection-retard-time",15),
        0x81C024 => new("cylinder1-injection-timing-count",20),
        0x81A23C => new("cylinder2-injection-advance-time",14),
        0x81A28F => new("cylinder2-injection-advance-time",15),
        0x81D23C => new("cylinder2-injection-retard-time",14),
        0x81D28F => new("cylinder2-injection-retard-time",15),
        0x81C124 => new("cylinder2-injection-timing-count",20),
        0x81A33C => new("cylinder3-injection-advance-time",14),
        0x81A38F => new("cylinder3-injection-advance-time",15),
        0x81D33C => new("cylinder3-injection-retard-time",14),
        0x81D38F => new("cylinder3-injection-retard-time",15),
        0x81C224 => new("cylinder3-injection-timing-count",20),
        0x81A43C => new("cylinder4-injection-advance-time",14),
        0x81A48F => new("cylinder4-injection-advance-time",15),
        0x81D43C => new("cylinder4-injection-retard-time",14),
        0x81D48F => new("cylinder4-injection-retard-time",15),
        0x81C324 => new("cylinder4-injection-timing-count",20),
        0x81A53C => new("cylinder5-injection-advance-time",14),
        0x81A58F => new("cylinder5-injection-advance-time",15),
        0x81D53C => new("cylinder5-injection-retard-time",14),
        0x81D58F => new("cylinder5-injection-retard-time",15),
        0x81C424 => new("cylinder5-injection-timing-count",20),
        0x81A63C => new("cylinder6-injection-advance-time",14),
        0x81A68F => new("cylinder6-injection-advance-time",15),
        0x81D63C => new("cylinder6-injection-retard-time",14),
        0x81D68F => new("cylinder6-injection-retard-time",15),
        0x81C524 => new("cylinder6-injection-timing-count",20),
        0x81A73C => new("cylinder7-injection-advance-time",14),
        0x81A78F => new("cylinder7-injection-advance-time",15),
        0x81D73C => new("cylinder7-injection-retard-time",14),
        0x81D78F => new("cylinder7-injection-retard-time",15),
        0x81C624 => new("cylinder7-injection-timing-count",20),
        0x81A83C => new("cylinder8-injection-advance-time",14),
        0x81A88F => new("cylinder8-injection-advance-time",15),
        0x81D83C => new("cylinder8-injection-retard-time",14),
        0x81D88F => new("cylinder8-injection-retard-time",15),
        0x81C724 => new("cylinder8-injection-timing-count",20),
        0x81B184 => new("fuel-imbalance-normal-ewma",16),
        0x81B284 => new("fuel-imbalance-optional-ewma",16),
        0x82B184 => new("fuel-imbalance-normal-ewma",16),
        0x82B284 => new("fuel-imbalance-optional-ewma",16),
        0x81E024 => new("fuel-ratio-max-deviation",15),
        0x81E083 => new("fuel-ratio-max-deviation",14),
        0x81E124 => new("fuel-ratio-min-deviation",15),
        0x81E183 => new("fuel-ratio-min-deviation",14),
        0x81F0FB => new("rail-pressure-positive-deviation",16),
        0x81F1FB => new("rail-pressure-negative-deviation",16),
        0x81F224 => new("fuel-regulator-1-pressure-low",16),
        0x81F324 => new("fuel-regulator-1-pressure-high",16),
        0x81F424 => new("fuel-regulator-2-pressure-low",16),
        0x81F524 => new("fuel-regulator-2-pressure-high",16),
        0x85B030 => new("turbo-vane-increasing-response",null),
        0x85B130 => new("turbo-vane-decreasing-response",null),
        0x85B205 => new("charge-cooler-efficiency",15),
        0x85B206 => new("charge-cooler-efficiency",14),
        0x85B324 => new("underboost-count",16),
        0x85B3FC => new("underboost-pressure",null),
        0x85B424 => new("overboost-count",16),
        0x85B4FC => new("overboost-pressure",null),
        0x85B5AF => new("turbo-vane-low-position",null),
        0x85B6AF => new("turbo-vane-high-position",null),
        0x85B717 => new("boost-increasing-response",null),
        0x85B817 => new("boost-decreasing-response",null),
        0x85B924 => new("excessive-boost-count",16),
        0x85BAFC => new("engine-underboost",null),
        0x85BBFC => new("engine-overboost",null),
        0x908039 => new("nox-trap-efficiency",16),
        0x989184 => new("def-quality",null),
        0x989203 => new("reductant-flow-low",null),
        0x989303 => new("reductant-flow-high",null),
        0x989417 => new("reductant-delivery-pressure",null),
        0x98942F => new("reductant-delivery-percentage",16),
        0x9894FC => new("reductant-delivery-signed-pressure",16),
        0x989584 => new("scr-catalyst-2",17),
        0x989624 => new("reductant-authority-count",18),
        0x989806 => new("reductant-compensation-1",21),
        0x989906 => new("reductant-compensation-2",21),
        0x989A84 => new("nox-catalyst-regeneration-efficiency",null),
        0xA5A524 => new("cylinder4-misfire-ewma-oem",null),
        0xA6A524 => new("cylinder5-misfire-ewma-oem",null),
        0xA7A524 => new("cylinder6-misfire-ewma-oem",null),
        0xA8A524 => new("cylinder7-misfire-ewma-oem",null),
        0xA9A524 => new("cylinder8-misfire-ewma-oem",null),
        0xB2E024 => new("dpf-post-injection-temperature-low-count",null),
        0xB2E124 => new("dpf-post-injection-temperature-high-count",null),
        0xB2E224 => new("dpf-hci-injection-temperature-low-count",null),
        0xB2E324 => new("dpf-hci-injection-temperature-high-count",null),
        0xB2E424 => new("dpf-after-injection-temperature-low-count",null),
        0xB2E524 => new("dpf-after-injection-temperature-high-count",null),
        0xB2F004 => new("dpf-efficiency-normalized",16),
        0xB2F017 => new("dpf-efficiency-pressure",null),
        0xB2F120 => new("dpf-regeneration-frequency-ratio",15),
        0xB2F136 => new("dpf-regeneration-frequency-mass",14),
        0xB2F296 => new("dpf-injector-regeneration-temperature-low",null),
        0xB2F396 => new("dpf-injector-regeneration-temperature-high",null),
        0xB2F496 => new("dpf-stage1-regeneration-temperature-low",null),
        0xB2F596 => new("dpf-stage1-regeneration-temperature-high",null),
        0xB2F606 => new("dpf-efficiency-monitor-ratio",16),
        0xB2F683 => new("dpf-efficiency-monitor-signed",null),
        0xB2F724 => new("dpf-nonfunctional-count",null),
        0xB2F817 => new("dpf-differential-pressure-high",16),
        0xB2F981 => new("dpf-bank1-substrate-missing",21),
        0xB2FA83 => new("dpf-bank1-substrate-degraded",21),
        0xB3F981 => new("dpf-bank2-substrate-missing",21),
        0xB3FA83 => new("dpf-bank2-substrate-degraded",21),
        _ => null
    };

    internal sealed record Availability(byte BaseId, IReadOnlyList<byte> MonitorIds,
        bool HasNextPage);
    internal sealed record Test(byte MonitorId, byte TestId, byte UnitScalingId,
        ushort Value, ushort Minimum, ushort Maximum)
    {
        public ScaledValue? Scaled => DecodeScale(UnitScalingId, Value, Minimum, Maximum);
    }

    internal sealed record ScaledValue(string Unit, double Value, double Minimum,
        double Maximum, string NumericRelation)
    {
        public string Definition { get; init; } = "ISO15031-5:2006-ANNEX-E-SUBSET";
    }

    internal static ScaledValue? DecodeScale(byte id, ushort value, ushort minimum, ushort maximum)
    {
        (string Unit, double Factor, bool Signed, double Offset)? definition = id switch
        {
            0x01 => ("1", 1d, false, 0d),
            0x02 => ("1", 0.1d, false, 0d),
            0x03 => ("1", 0.01d, false, 0d),
            0x04 => ("1", 0.001d, false, 0d),
            0x05 => ("1", 0.0000305d, false, 0d),
            0x06 => ("1", 0.000305d, false, 0d),
            0x07 => ("rpm", 0.25d, false, 0d),
            0x08 => ("km/h", 0.01d, false, 0d),
            0x09 => ("km/h", 1d, false, 0d),
            0x0A => ("mV", 0.122d, false, 0d),
            0x0B => ("V", 0.001d, false, 0d),
            0x0C => ("V", 0.01d, false, 0d),
            0x0D => ("mA", 0.00390625d, false, 0d),
            0x0E => ("A", 0.001d, false, 0d),
            0x0F => ("A", 0.01d, false, 0d),
            0x10 => ("ms", 1d, false, 0d),
            0x11 => ("ms", 100d, false, 0d),
            0x12 => ("s", 1d, false, 0d),
            0x13 => ("mOhm", 1d, false, 0d),
            0x14 => ("ohm", 1d, false, 0d),
            0x15 => ("kOhm", 1d, false, 0d),
            0x16 => ("degC", 0.1d, false, -40d),
            0x17 => ("kPa", 0.01d, false, 0d),
            0x18 => ("kPa", 0.0117d, false, 0d),
            0x19 => ("kPa", 0.079d, false, 0d),
            0x1A => ("kPa", 1d, false, 0d),
            0x1B => ("kPa", 10d, false, 0d),
            0x1C => ("deg", 0.01d, false, 0d),
            0x1D => ("deg", 0.5d, false, 0d),
            0x1E => ("ratio", 0.0000305d, false, 0d),
            0x1F => ("ratio", 0.05d, false, 0d),
            0x20 => ("ratio", 0.00390625d, false, 0d),
            0x21 => ("mHz", 1d, false, 0d),
            0x22 => ("Hz", 1d, false, 0d),
            0x23 => ("kHz", 1d, false, 0d),
            0x24 => ("count", 1d, false, 0d),
            0x25 => ("km", 1d, false, 0d),
            0x26 => ("mV/ms", 0.1d, false, 0d),
            0x27 => ("g/s", 0.01d, false, 0d),
            0x28 => ("g/s", 1d, false, 0d),
            0x29 => ("Pa/s", 0.25d, false, 0d),
            0x2A => ("kg/h", 0.001d, false, 0d),
            0x2B => ("count", 1d, false, 0d),
            0x2C => ("g/cyl", 0.01d, false, 0d),
            0x2D => ("mg/stroke", 0.01d, false, 0d),
            0x2E => ("bool", 1d, false, 0d),
            0x2F => ("%", 0.01d, false, 0d),
            0x30 => ("%", 0.001526d, false, 0d),
            0x31 => ("L", 0.001d, false, 0d),
            0x32 => ("in", 0.0000305d, false, 0d),
            0x33 => ("ratio", 0.00024414d, false, 0d),
            0x34 => ("min", 1d, false, 0d),
            0x35 => ("ms", 10d, false, 0d),
            0x36 => ("g", 0.01d, false, 0d),
            0x37 => ("g", 0.1d, false, 0d),
            0x38 => ("g", 1d, false, 0d),
            0x39 => ("%", 0.01d, false, -327.68d),
            0x81 => ("1", 1d, true, 0d),
            0x82 => ("1", 0.1d, true, 0d),
            0x83 => ("1", 0.01d, true, 0d),
            0x84 => ("1", 0.001d, true, 0d),
            0x85 => ("1", 0.0000305d, true, 0d),
            0x86 => ("1", 0.000305d, true, 0d),
            0x8A => ("mV", 0.122d, true, 0d),
            0x8B => ("V", 0.001d, true, 0d),
            0x8C => ("V", 0.01d, true, 0d),
            0x8D => ("mA", 0.00390625d, true, 0d),
            0x8E => ("A", 0.001d, true, 0d),
            0x90 => ("ms", 1d, true, 0d),
            0x96 => ("degC", 0.1d, true, 0d),
            0x9C => ("deg", 0.01d, true, 0d),
            0x9D => ("deg", 0.5d, true, 0d),
            0xA8 => ("g/s", 1d, true, 0d),
            0xA9 => ("Pa/s", 0.25d, true, 0d),
            0xAF => ("%", 0.01d, true, 0d),
            0xB0 => ("%", 0.003052d, true, 0d),
            0xB1 => ("mV/s", 2d, true, 0d),
            0xFD => ("kPa", 0.001d, true, 0d),
            0xFE => ("Pa", 0.25d, true, 0d),
            _ => null
        };
        return ProjectScale(id,value,minimum,maximum,definition);
    }

    internal const string Scale2011Definition = "SAE-J1979DA:2011-ANNEX-E-ADDITIONS";
    internal static ScaledValue? DecodeAdditional2011(byte id,ushort value,ushort minimum,ushort maximum)
    {
        (string Unit,double Factor,bool Signed,double Offset)? definition=id switch
        {
            0x3A => ("g", 0.001d, false, 0d),
            0x3B => ("g", 0.0001d, false, 0d),
            0x3C => ("us", 0.1d, false, 0d),
            0x3D => ("mA", 0.01d, false, 0d),
            0x3E => ("mm2", 0.00006103516d, false, 0d),
            0x3F => ("L", 0.01d, false, 0d),
            0x40 => ("ppm", 1d, false, 0d),
            0x41 => ("uA", 0.01d, false, 0d),
            0x87 => ("ppm", 1d, true, 0d),
            0x99 => ("kPa", 0.1d, true, 0d),
            0xAD => ("mg/stroke", 0.01d, true, 0d),
            0xAE => ("mg/stroke", 0.1d, true, 0d),
            0xFC => ("kPa", 0.01d, true, 0d),
            _ => null
        };
        var projection=ProjectScale(id,value,minimum,maximum,definition);
        return projection is null?null:projection with {Definition=Scale2011Definition};
    }

    private static ScaledValue? ProjectScale(byte id,ushort value,ushort minimum,ushort maximum,
        (string Unit,double Factor,bool Signed,double Offset)? definition)
    {
        if (definition is not { } scale) return null;
        if (id == 0x2E && (value > 1 || minimum > 1 || maximum > 1)) return null;
        double Decode(ushort raw) =>
            (scale.Signed && raw >= 32768 ? (int)raw - 65536 : raw) * scale.Factor + scale.Offset;
        var actual = Decode(value);
        var low = Decode(minimum);
        var high = Decode(maximum);
        return new(scale.Unit, actual, low, high, low > high ? "INVERTED_LIMITS" :
            actual < low ? "BELOW" : actual > high ? "ABOVE" : "WITHIN");
    }

    internal sealed record EngineeringRecord(string RequestHex,int RecordIndex,byte MonitorId,byte TestId,
        byte UnitScalingId,ushort ValueEncoded,ushort MinimumEncoded,ushort MaximumEncoded,ScaledValue? Scaled);

    internal static IReadOnlyList<EngineeringRecord> Project(string requestHex,string? responseHex,string status)
    {
        if(status!="PASSED"||requestHex.Length!=4||responseHex is null||responseHex.Length>8190)return [];
        try {
            byte[] req=Convert.FromHexString(requestHex);
            if(req[0]!=6||req[1]%32==0)return [];
            return DecodeTests(req,Convert.FromHexString(responseHex)).Select((test,index)=>
                new EngineeringRecord(requestHex.ToUpperInvariant(),index,test.MonitorId,test.TestId,
                    test.UnitScalingId,test.Value,test.Minimum,test.Maximum,test.Scaled)).ToArray();
        } catch(FormatException){return [];}
          catch(InvalidDataException){return [];}
    }

    internal static ScaledValue? DecodeGmReferenceScale(byte mid,byte tid,byte uasid,
        ushort value,ushort minimum,ushort maximum)
    {
        if(FindGmCandidate(mid,tid,uasid)==null)return null;
        (string Unit,double Factor,bool Signed,double Offset)? definition=uasid switch
        {
            0x8F => ("us",1d,true,0d),
            0xFB => ("kPa",10d,true,0d),
            _ => null
        };
        var projection=ProjectScale(uasid,value,minimum,maximum,definition);
        return projection is null?null:projection with {Definition=GmMode06Reference};
    }

    internal static object Evidence(EngineeringRecord record)=>new {
        request_hex=record.RequestHex,record_index=record.RecordIndex,monitor_id=record.MonitorId,
        monitor_key=MonitorKey(record.MonitorId),
        monitor_definition=MonitorKey(record.MonitorId)!=null?"ISO15031-5:2006-ANNEX-D":null,
        gm_reference_candidate=FindGmCandidate(record.MonitorId,record.TestId,record.UnitScalingId) is { } gm?
            new {key=gm.Key,reference=GmMode06Reference,footnote=gm.Footnote,applicability_verified=false}:null,
        test_key=TestKey(record.MonitorId,record.TestId,record.UnitScalingId),
        test_namespace=TestNamespace(record.TestId),
        test_id=record.TestId,unit_scaling_id=record.UnitScalingId,value_encoded=record.ValueEncoded,
        minimum_encoded=record.MinimumEncoded,maximum_encoded=record.MaximumEncoded,
        gm_reference_scaled=DecodeGmReferenceScale(record.MonitorId,record.TestId,record.UnitScalingId,
            record.ValueEncoded,record.MinimumEncoded,record.MaximumEncoded) is { } gmScale?new {
            definition=gmScale.Definition,unit=gmScale.Unit,value=gmScale.Value,minimum=gmScale.Minimum,
            maximum=gmScale.Maximum,numeric_relation=gmScale.NumericRelation,monitor_verdict=(string?)null,
            applicability_verified=false}:null,
        additional_scaled_2011=DecodeAdditional2011(record.UnitScalingId,record.ValueEncoded,
            record.MinimumEncoded,record.MaximumEncoded) is { } extra?new {
            definition=extra.Definition,unit=extra.Unit,value=extra.Value,minimum=extra.Minimum,
            maximum=extra.Maximum,numeric_relation=extra.NumericRelation,monitor_verdict=(string?)null}:null,
        scaled=record.Scaled is { } scaled?new {definition=scaled.Definition,unit=scaled.Unit,
            value=scaled.Value,minimum=scaled.Minimum,maximum=scaled.Maximum,
            numeric_relation=scaled.NumericRelation,monitor_verdict=(string?)null}:null
    };

    internal static Availability DecodeAvailability(ReadOnlySpan<byte> request,
        ReadOnlySpan<byte> response)
    {
        if (request.Length != 2 || request[0] != 0x06 ||
            request[1] > 0xE0 || request[1] % 0x20 != 0)
            throw new ArgumentException("Mode 06 availability requires MID 00,20,..,E0.", nameof(request));
        if (response.Length != 6 || response[0] != 0x46 ||
            response[1] != request[1])
            throw new InvalidDataException("Mode 06 availability response requires MID echo and four bytes.");
        var ids = new List<byte>(32);
        for (var bit = 0; bit < 32; bit++)
        {
            if ((response[2 + bit / 8] & (0x80 >> (bit % 8))) == 0)
                continue;
            var id = request[1] + bit + 1;
            if (id > 0xFF)
                throw new InvalidDataException("Mode 06 MID bitmap exceeds FF.");
            ids.Add((byte)id);
        }
        return new(request[1], Array.AsReadOnly(ids.ToArray()),
            request[1] < 0xE0 && ids.Contains((byte)(request[1] + 0x20)));
    }

    internal static IReadOnlyList<Test> DecodeTests(ReadOnlySpan<byte> request,
        ReadOnlySpan<byte> response)
    {
        if (request.Length != 2 || request[0] != 0x06)
            throw new ArgumentException("Mode 06 test request requires one MID.", nameof(request));
        if (request[1] % 0x20 == 0)
            throw new ArgumentException("Availability MID is not a monitor test.", nameof(request));
        if (response.Length < 10 || response[0] != 0x46 ||
            (response.Length - 1) % 9 != 0)
            throw new InvalidDataException("Mode 06 CAN tests require nine bytes per test record.");

        var results = new List<Test>((response.Length - 1) / 9);
        for (var offset = 1; offset < response.Length; offset += 9)
        {
            if (response[offset] != request[1])
                throw new InvalidDataException("Mode 06 test MID differs from requested MID.");
            static ushort Word(ReadOnlySpan<byte> buffer) =>
                (ushort)(buffer[0] << 8 | buffer[1]);
            results.Add(new Test(response[offset], response[offset + 1],
                response[offset + 2], Word(response.Slice(offset + 3, 2)),
                Word(response.Slice(offset + 5, 2)),
                Word(response.Slice(offset + 7, 2))));
        }
        return Array.AsReadOnly(results.ToArray());
    }
}
