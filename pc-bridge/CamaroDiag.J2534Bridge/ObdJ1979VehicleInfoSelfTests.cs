using System.Text;

namespace CamaroDiag.J2534Bridge;

/// <summary>Mode 09 CALID/CVN/InfoType vectors on CAN ISO-TP application payloads.</summary>
internal static class ObdJ1979VehicleInfoSelfTests
{
    internal static int Run()
    {
        var checkedCount = 0;
        void Check(bool success, string name)
        {
            checkedCount++;
            if (!success)
                throw new InvalidOperationException("J1979 Mode 09: " + name);
        }
        void Reject<T>(Action action, string name) where T : Exception
        {
            var thrown = false;
            try { action(); }
            catch (T) { thrown = true; }
            Check(thrown, name);
        }
        foreach(var (type,body,value) in new (byte,byte[],string)[]{
            (0x10,[2],"2"),(0x11,Encoding.ASCII.GetBytes("GTR_001.002"),"GTR_001.002"),
            (0x12,[9,0x56],"2390"),(0x12,[255,255],"65535")}){
            byte[] pdu=[0x49,type,1,..body];
            Check(ObdJ1979ExtendedVehicleInfo.Can(type,pdu).Values.Single()==value,"Additional CAN record");
            Reject<InvalidDataException>(()=>ObdJ1979ExtendedVehicleInfo.Can(type,pdu[..^1]),"Truncated additional record");
            Reject<InvalidDataException>(()=>ObdJ1979ExtendedVehicleInfo.Can(type,[..pdu,0]),"Extra bytes");
            Reject<InvalidDataException>(()=>ObdJ1979ExtendedVehicleInfo.Can(type,[0x49,type,2,..body]),"Incorrect count");
        }
        foreach(byte type in new byte[]{0x0d,0x0f}){
            string request=$"09{type:X2}",prefix=$"49{type:X2}01";
            foreach(string blank in new[]{string.Concat(Enumerable.Repeat("20",17)),
                new string('0',32)+"20"}){
                string raw=prefix+blank;
                Check(ObdJ1979ExtendedVehicleInfo.TryRaw(request,raw,"RAW") is not null,
                    "historical space-only identifier remains replayable");
                Check(ObdJ1979ExtendedVehicleInfo.TrySelectedRaw(request,raw,"RAW") is null,
                    "blank current identification must not be published");
                Reject<InvalidDataException>(()=>ObdJ1979Mode09DataCli.DecodeLive(request,raw),
                    "blank live identifier");
            }
            Check(ObdJ1979ExtendedVehicleInfo.TrySelectedRaw(request,prefix+new string('0',32)+"41","RAW")
                ?.Values.Single()=="A","nonempty padded identifier remains valid");
        }
        var folder = Directory.CreateTempSubdirectory("j1979-mode09-offline-");
        try
        {
            var output = Path.Combine(folder.FullName, "page.json");
            Check(ObdJ1979Mode09AvailabilityCli.Run(
                [ObdJ1979Mode09AvailabilityCli.Command, "0920", "492080000001", output]) == 0,
                "Mode 09 page 20 is exportable without a CAN adapter.");
            using (var document = System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(output)))
            {
                var json = document.RootElement;
                Check(json.GetProperty("base_info_type").GetInt32() == 0x20 &&
                    json.GetProperty("info_types").EnumerateArray().Select(x => x.GetInt32())
                        .SequenceEqual(new[] {0x21, 0x40}) &&
                    !json.GetProperty("ecu_identity_verified").GetBoolean() &&
                    !json.GetProperty("physical_vehicle_verified").GetBoolean() &&
                    json.GetProperty("ecu_rx_can_id").ValueKind ==
                        System.Text.Json.JsonValueKind.Null,
                    "Offline report never invents source identity or vehicle validation.");
            }
            Check(ObdJ1979Mode09AvailabilityCli.Run(
                [ObdJ1979Mode09AvailabilityCli.Command, "0920", "492080000001", output]) == 2,
                "Existing Mode 09 offline evidence may not be overwritten.");
            foreach (var (request, reply) in new[] {
                ("0920", "490080000001"), ("09E0", "49E000000001"),
                ("0921", "492180000001"), ("092", "492080000001"),
                ("0920", "49208000000G")
            })
            {
                var destination = Path.Combine(folder.FullName, Guid.NewGuid().ToString("N") + ".json");
                Check(ObdJ1979Mode09AvailabilityCli.Run(
                    [ObdJ1979Mode09AvailabilityCli.Command, request, reply, destination]) == 2 &&
                    !File.Exists(destination),
                    "Malformed, unrelated or overflowing Mode 09 page fails before evidence creation.");
            }
            var mixed = Path.Combine(folder.FullName, "mixed.json");
            Check(ObdJ1979Mode09AvailabilityCli.Run(
                [ObdJ1979Mode09AvailabilityCli.Command, "0900", "490080000000",
                    mixed, "--isotp-exchange"]) == 2 && !File.Exists(mixed),
                "Mixed offline/active commands cannot open the J2534 driver.");
        }
        finally
        {
            folder.Delete(recursive: true);
        }
        var available = ObdJ1979VehicleInfo.DecodeSupported(
            [0x49, 0x00, 0x54, 0, 0, 0x01]);
        Check(available.InfoTypes.SequenceEqual(new byte[] { 0x02, 0x04, 0x06, 0x20 }) &&
            available.HasNextPage,
            "Mode 09 bitmap enumerates InfoTypes without invented availability.");
        Reject<NotSupportedException>(() =>
            ((IList<byte>)available.InfoTypes)[0] = 0x0F,
            "Mode 09 InfoType availability is immutable after decoding.");
        Check(ObdJ1979VehicleInfo.BuildSupportedPageRequest(0x20)
                .SequenceEqual(new byte[] {0x09, 0x20}),
            "Next Mode 09 InfoType page uses a distinct exact request.");
        var extension = ObdJ1979VehicleInfo.DecodeSupportedPage(
            [0x09, 0x20], [0x49, 0x20, 0x80, 0, 0, 1]);
        Check(extension.BaseInfoType == 0x20 &&
            extension.InfoTypes.SequenceEqual(new byte[] {0x21, 0x40}) &&
            extension.HasNextPage,
            "Mode 09 extended page maps bits relative to the echoed base.");
        var terminal = ObdJ1979VehicleInfo.DecodeSupportedPage(
            [0x09, 0xE0], [0x49, 0xE0, 0x80, 0, 0, 0]);
        Check(terminal.InfoTypes.SequenceEqual(new byte[] {0xE1}) && !terminal.HasNextPage,
            "Final Mode 09 InfoType page never wraps to 00.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfo.DecodeSupportedPage(
                [0x09, 0x20], [0x49, 0x00, 0x80, 0, 0, 0]),
            "Mode 09 response from an unrelated page is rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfo.DecodeSupportedPage(
                [0x09, 0xE0], [0x49, 0xE0, 0, 0, 0, 1]),
            "Mode 09 bitmap cannot advertise InfoType 100.");
        Reject<ArgumentException>(() =>
            ObdJ1979VehicleInfo.BuildSupportedPageRequest(0x21),
            "Unaligned Mode 09 page requests are rejected.");
        var noNext = ObdJ1979VehicleInfo.DecodeSupported(
            [0x49, 0x00, 0x40, 0, 0, 0]);
        Check(noNext.InfoTypes.SequenceEqual(new byte[] { 2 }) &&
            !noNext.HasNextPage,
            "Mode 09 bitmap has no extension unless InfoType 20 is announced.");

        const string first = "ECU-CAL-ALPHA001";
        const string second = "ECU-CAL-BETA0002";
        var ids = new byte[] { 0x49, 0x04, 0x02 }
            .Concat(Encoding.ASCII.GetBytes(first))
            .Concat(Encoding.ASCII.GetBytes(second)).ToArray();
        Check(first.Length == 16 && second.Length == 16,
            "Test CALID strings fit one 16-byte CAN record.");
        var decodedIds = ObdJ1979VehicleInfo.DecodeCalibrationIds(ids);
        Check(decodedIds.Identifiers.SequenceEqual(new[] { first, second }),
            "Two CALID records must preserve order and exact ASCII values.");
        Reject<NotSupportedException>(() =>
            ((IList<string>)decodedIds.Identifiers).Clear(),
            "Mode 09 CALID snapshot cannot be cleared.");
        var padded = new byte[] { 0x49, 0x04, 0x01 }
            .Concat(Encoding.ASCII.GetBytes("CAL-A"))
            .Concat(new byte[11]).ToArray();
        Check(ObdJ1979VehicleInfo.DecodeCalibrationIds(padded)
            .Identifiers.Single() == "CAL-A",
            "Only trailing NUL padding may be removed.");

        var cvns = ObdJ1979VehicleInfo.DecodeCvns(
            [0x49, 0x06, 0x02, 0x01, 0x02, 0x03, 0x04, 0xAB, 0xCD, 0xEF, 0x10]);
        Check(cvns.HexValues.SequenceEqual(new[] { "01020304", "ABCDEF10" }),
            "CVN remains four raw bytes per record; no OEM proof inferred.");
        Reject<NotSupportedException>(() =>
            ((IList<string>)cvns.HexValues)[0] = "00000000",
            "Mode 09 CVN snapshot cannot be overwritten.");
        Check(ObdJ1979VehicleInfo.DecodeCalibrationIds(
                [0x49, 0x04, 0x00]).Identifiers.Count == 0,
            "Positive empty CALID list is not invented.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfo.DecodeCvns([0x49, 0x06, 0x02, 1, 2, 3, 4]),
            "Declared CVN count must match exactly.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfo.DecodeCalibrationIds(
                [0x49, 0x04, 0x01, 0x41, 0x42]),
            "Truncated CALID is rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfo.DecodeCvns([0x49, 0x04, 0x00]),
            "Wrong InfoType does not become successful CVN read.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfo.DecodeSupported([0x49, 0x00, 0, 0, 0]),
            "Truncated InfoType bitmap rejected.");
        var invalid = padded.ToArray(); invalid[3] = 0;
        invalid[4] = (byte)'A';
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfo.DecodeCalibrationIds(invalid),
            "CALID NUL padding must not hide nonzero subsequent bytes.");
        var name = new byte[23];
        name[0] = 0x49;
        name[1] = 0x0A;
        name[2] = 1;
        "ECM"u8.CopyTo(name.AsSpan(3));
        "-EngineControl"u8.CopyTo(name.AsSpan(7));
        var interpreted = ObdJ1979Interpretation.Interpret([0x09, 0x0A], name);
        Check(interpreted.Positive && interpreted.Description == "SAE J1979 ECU=ECM-EngineControl",
            "ECU name with an independently padded acronym reaches CLI interpretation.");
        name[6] = (byte)'1';
        Check(ObdJ1979VehicleInfo.DecodeEcuName(name) == "ECM1-EngineControl",
            "Fourth acronym character is retained.");
        foreach (var (index, value) in new (int, byte)[] {
            (2, 0), (2, 2), (7, (byte)'/'), (4, 0), (11, 0), (10, 0x80)
        })
        {
            var malformed = name.ToArray();
            malformed[index] = value;
            Reject<InvalidDataException>(() => ObdJ1979VehicleInfo.DecodeEcuName(malformed),
                "Invalid ECU name count, delimiter, padding or character.");
        }
        Reject<InvalidDataException>(() => ObdJ1979VehicleInfo.DecodeEcuName(name[..^1]),
            "Incomplete 20-byte ECU name record.");
        return checkedCount;
    }
}
