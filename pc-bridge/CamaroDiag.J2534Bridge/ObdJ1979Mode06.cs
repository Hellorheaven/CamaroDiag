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
