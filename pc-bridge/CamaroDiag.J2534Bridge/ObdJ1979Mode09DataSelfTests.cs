using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Offline fixtures only. No adapter enumeration, ECU I/O or validation gate.</summary>
internal static class ObdJ1979Mode09DataSelfTests
{
    internal static int Run()
    {
        var checks = 0;
        void Check(bool condition, string reason)
        {
            checks++;
            if (!condition) throw new InvalidOperationException("Mode 09 data: " + reason);
        }
        void Reject(Action action, string reason)
        {
            var rejected = false;
            try { action(); }
            catch (InvalidDataException) { rejected = true; }
            Check(rejected, reason);
        }
        static string Hex(params byte[] data) => Convert.ToHexString(data);
        static string Info(byte type, params byte[] bytes) =>
            Hex(new byte[] {0x49, type, 1}.Concat(bytes).ToArray());

        foreach(var (req,res,value) in new[]{
            ("0910","49100102","2"),("0911","4911014754525F3030312E303032","GTR_001.002"),
            ("0912","4912010956","2390"),("0914","4914010000","0 km"),
            ("0914","491401007B","123 km"),("0914","491401FFFE","65534 km"),
            ("0914","491401FFFF","MAX_OR_RESET")}){
            var record=ObdJ1979Mode09DataCli.Decode(req,res);
            Check(record.Values.Single()==value&&ObdJ1979Mode09DataCli.Encode(record).Length>0,"Additional offline record");
            Check(ObdJ1979ExtendedVehicleInfo.TrySelectedRaw(req,res,"RAW")?.Values.Single()==value,"Current native USB projection");
            Check(ObdJ1979ExtendedVehicleInfo.TryRaw(req,res,"RAW") is null,"Historical USB export unchanged");
            Check(ObdJ1979ExtendedVehicleInfo.TrySelectedRaw(req,res,"PASSED") is null,"Incorrect evidence status");
            Check(ObdJ1979ExtendedVehicleInfo.TrySelectedRaw(req,res[..^2],"RAW") is null,"Truncated USB record");
            Check(ObdJ1979ExtendedVehicleInfo.TrySelectedRaw(req,res+"00","RAW") is null,"Overlong USB record");
            Check(ObdJ1979ExtendedVehicleInfo.TrySelectedRaw("0913",res,"RAW") is null,"Unrelated USB record");
            Reject(()=>ObdJ1979Mode09DataCli.Decode(req,res[..^2]),"Truncated additional record");
            Reject(()=>ObdJ1979Mode09DataCli.Decode(req,res+"00"),"Overlong additional record");
            Reject(()=>ObdJ1979Mode09DataCli.Decode(req,res[..4]+"02"+res[6..]),"Incorrect additional count");
            Check(ObdJ1979Mode09PhysicalData.ImplementedRead(record.InfoType)&&
                !ObdJ1979Mode09PhysicalData.Implemented(record.InfoType),"Frozen v1 campaign membership");
        }
        const string type17="491701000030E0000030EB0000724A0000727E";
        var observed=ObdJ1979Mode09DataCli.Decode("0917",type17);
        Check(observed.Values.SequenceEqual(["layout_status=UNVERIFIED","raw_word_1=000030E0",
            "raw_word_2=000030EB","raw_word_3=0000724A","raw_word_4=0000727E"]),
            "Type 17 provisional raw groups");
        var projection=new[]{"layout_status=UNVERIFIED","recent_distance_km=1251.2",
            "lifetime_distance_km=1252.3","recent_fuel_l=292.58","lifetime_fuel_l=293.10"};
        Check(ObdJ1979Mode09DataCli.DecodeType17Candidate("0917",type17).SequenceEqual(projection),
            "Paired Ford observation");
        Check(ObdJ1979Mode09DataCli.DecodeType17Candidate("0917","491701FFFFFFFFFFFFFFFE0000000100000000")
            .SequenceEqual(["layout_status=UNVERIFIED","recent_distance_km=UNAVAILABLE",
                "lifetime_distance_km=429496729.4","recent_fuel_l=0.01","lifetime_fuel_l=0.00"]),
            "Unsigned precision and unavailable sentinel");
        using(var export=JsonDocument.Parse(ObdJ1979Mode09DataCli.Encode(observed))){
            Check(export.RootElement.GetProperty("schema").GetString()=="camarodiag-j1979-mode09-data-offline-v2",
                "Candidate projection has distinct report schema");
            Check(export.RootElement.GetProperty("candidate_projection").EnumerateArray().Select(x=>x.GetString())
                .SequenceEqual(projection),"Report uses rederived candidate projection");
            Check(export.RootElement.GetProperty("values").EnumerateArray().Select(x=>x.GetString())
                .SequenceEqual(observed.Values),"Raw archive words preserved");
        }
        foreach(var bad in new[]{type17[..^2],type17+"00",type17[..4]+"02"+type17[6..]})
            Reject(()=>ObdJ1979Mode09DataCli.DecodeType17Candidate("0917",bad),"Malformed candidate");
        Reject(()=>ObdJ1979Mode09DataCli.DecodeType17Candidate("0918",type17),"Mismatched candidate");
        Reject(()=>ObdJ1979Mode09DataCli.DecodeType17Candidate("0914","491401007B"),"Wrong candidate type");
        Check(ObdJ1979Mode09DataCli.Decode("0917",type17[..^8]+"FFFFFFFF").Values.Last()=="raw_word_4=FFFFFFFF",
            "Type 17 sentinel preserved without interpretation");
        foreach(var bad in new[]{type17[..^2],type17+"00",type17[..4]+"02"+type17[6..]})
            Reject(()=>ObdJ1979Mode09DataCli.Decode("0917",bad),"Invalid provisional envelope");
        Reject(()=>ObdJ1979Mode09DataCli.Decode("0918",type17),"Unrelated Type 17 response");
        Reject(()=>ObdJ1979Mode09DataCli.DecodeLive("0917",type17),"Provisional Type 17 not live-qualified");
        Check(!ObdJ1979Mode09PhysicalData.ImplementedRead(0x17),"Live whitelist unchanged");
        foreach(var (type,kind) in new (byte,string)[]{
            (0x13,"certification_test_group_or_engine_family"),
            (0x15,"motorcycle_type_approval_category"),
            (0x16,"ignition_counters_engine_run_idle_time"),
            (0x18,"positive_kinetic_energy_engine_output_energy"),
            (0x19,"propulsion_system_active_time")
        }){
            string request=$"09{type:X2}",prefix=$"49{type:X2}";
            foreach(string body in new[]{"00","01AABBCC","FF"+new string('A',8184)}){
                var raw=ObdJ1979Mode09DataCli.Decode(request,prefix+body);
                Check(raw.Values.SequenceEqual(["layout_status=UNKNOWN","semantic_type="+kind,"raw_body_hex="+body]),
                    "Unknown layout preserves complete body");
                using var evidence=JsonDocument.Parse(ObdJ1979Mode09DataCli.Encode(raw));
                Check(!evidence.RootElement.TryGetProperty("candidate_projection",out _),"No guessed conversion");
                Check(evidence.RootElement.GetProperty("response_hex").GetString()==prefix+body,"Raw body retained");
                Reject(()=>ObdJ1979Mode09DataCli.DecodeLive(request,prefix+body),"Raw-only inspection");
                Reject(()=>ObdJ1979Mode09DataCli.DecodeObfcmCandidate(request,prefix+body),"Not OBFCM projection");
            }
            foreach(string invalid in new[]{prefix,prefix+"A",prefix+new string('0',8188),"7F0931","491401007B"})
                Reject(()=>ObdJ1979Mode09DataCli.Decode(request,invalid),"Invalid observation envelope");
            Check(!ObdJ1979Mode09PhysicalData.ImplementedRead(type),"Live membership unchanged");
        }
        var hybridFixtures=new (string Request,string Raw,string[] Values)[]{
            ("091A","491A01000000010000000A0000007B000003E8FFFFFFFEFFFFFFFF",["layout_status=UNVERIFIED","cd_engine_off_recent_distance_km=0.1","cd_engine_off_lifetime_distance_km=1.0","cd_engine_running_recent_distance_km=12.3","cd_engine_running_lifetime_distance_km=100.0","ci_recent_distance_km=429496729.4","ci_lifetime_distance_km=UNAVAILABLE"]),
            ("091B","491B010000000100000064FFFFFFFEFFFFFFFF",["layout_status=UNVERIFIED","cd_recent_fuel_l=0.01","cd_lifetime_fuel_l=1.00","ci_recent_fuel_l=42949672.94","ci_lifetime_fuel_l=UNAVAILABLE"]),
            ("091C","491C01000000010000000A0000007B000003E8FFFFFFFEFFFFFFFF",["layout_status=UNVERIFIED","cd_engine_off_recent_grid_energy_kwh=0.1","cd_engine_off_lifetime_grid_energy_kwh=1.0","cd_engine_running_recent_grid_energy_kwh=12.3","cd_engine_running_lifetime_grid_energy_kwh=100.0","recent_grid_energy_into_battery_kwh=429496729.4","lifetime_grid_energy_into_battery_kwh=UNAVAILABLE"])
        };
        foreach(var fixture in hybridFixtures){
            var projected=ObdJ1979Mode09DataCli.DecodeObfcmCandidate(fixture.Request,fixture.Raw);
            Check(projected.SequenceEqual(fixture.Values),"Hybrid candidate order and decimal precision");
            var record=ObdJ1979Mode09DataCli.Decode(fixture.Request,fixture.Raw);
            using var evidence=JsonDocument.Parse(ObdJ1979Mode09DataCli.Encode(record));
            Check(evidence.RootElement.GetProperty("schema").GetString()=="camarodiag-j1979-mode09-data-offline-v2",
                "Hybrid projection schema");
            Check(evidence.RootElement.GetProperty("candidate_projection").EnumerateArray().Select(x=>x.GetString())
                .SequenceEqual(fixture.Values),"Hybrid projection serialized separately");
            Check(evidence.RootElement.GetProperty("values").EnumerateArray().Select(x=>x.GetString())
                .SequenceEqual(record.Values),"Hybrid raw archive unchanged");
            foreach(var bad in new[]{fixture.Raw[..^2],fixture.Raw+"00",fixture.Raw[..4]+"02"+fixture.Raw[6..]})
                Reject(()=>ObdJ1979Mode09DataCli.DecodeObfcmCandidate(fixture.Request,bad),"Malformed hybrid candidate");
            Reject(()=>ObdJ1979Mode09DataCli.DecodeType17Candidate(fixture.Request,fixture.Raw),"Type 17 API unchanged");
            Reject(()=>ObdJ1979Mode09DataCli.DecodeLive(fixture.Request,fixture.Raw),"Hybrid still offline");
        }
        Reject(()=>ObdJ1979Mode09DataCli.DecodeObfcmCandidate("0914","491401007B"),"Not an OBFCM record");
        foreach (var (type, words) in new (byte, int)[]{(0x1A,6),(0x1B,4),(0x1C,6)})
        {
            string req = $"09{type:X2}";
            string rx = $"49{type:X2}01" + string.Concat(Enumerable.Repeat("01020304",words-1)) + "FFFFFFFF";
            var candidate = ObdJ1979Mode09DataCli.Decode(req,rx);
            Check(candidate.Values.Count == words+1 &&
                candidate.Values.First()=="layout_status=UNVERIFIED" &&
                candidate.Values.Last()==$"raw_word_{words}=FFFFFFFF","Hybrid OBFCM raw groups");
            Check(ObdJ1979Mode09DataCli.Encode(candidate).Length>0,"Hybrid OBFCM offline export");
            foreach(var bad in new[]{rx[..^2],rx+"00",rx[..4]+"02"+rx[6..]})
                Reject(()=>ObdJ1979Mode09DataCli.Decode(req,bad),"Invalid hybrid OBFCM envelope");
            Reject(()=>ObdJ1979Mode09DataCli.Decode("0917",rx),"Unrelated hybrid OBFCM response");
            Reject(()=>ObdJ1979Mode09DataCli.DecodeLive(req,rx),"Hybrid OBFCM not live-qualified");
            Check(!ObdJ1979Mode09PhysicalData.ImplementedRead(type),"Live membership unchanged");
        }
        var vin = "1G1FA1RXXR0123456";
        var vinRx = Info(2, Encoding.ASCII.GetBytes(vin));
        var vinRecord = ObdJ1979Mode09DataCli.Decode("0902", vinRx);
        Check(vinRecord.InfoType == 2 && vinRecord.Values.SequenceEqual([vin]) &&
            vinRecord.ResponseHex == vinRx, "full VIN is decoded and correlated.");
        var calid = Encoding.ASCII.GetBytes("CALID-123".PadRight(16, '\0'));
        var calRx = Info(4, calid);
        Check(ObdJ1979Mode09DataCli.Decode("0904", calRx).Values.Single() ==
            "CALID-123", "calibration ID padding is trimmed safely.");
        var cvnRx = Info(6, 0x01, 0x23, 0x45, 0x67);
        Check(ObdJ1979Mode09DataCli.Decode("0906", cvnRx).Values.Single() ==
            "01234567", "CVN is preserved as four raw bytes, not a signature.");
        var ecuName = Encoding.ASCII.GetBytes("ECM1-" +
            "Powertrain".PadRight(15, '\0'));
        var nameRx = Info(0x0A, ecuName);
        Check(ObdJ1979Mode09DataCli.Decode("090a", nameRx).Values.Single() ==
            "ECM1-Powertrain", "ECU acronym and description remain distinct.");

        var ids=Enumerable.Range(1,255).Select(i=>"CAL"+i.ToString("D13",
            System.Globalization.CultureInfo.InvariantCulture)).ToArray();
        var fullCalid=Hex(new byte[]{0x49,4,255}
            .Concat(Encoding.ASCII.GetBytes(string.Concat(ids))).ToArray());
        var fullRecord=ObdJ1979Mode09DataCli.Decode("0904",fullCalid);
        Check(fullCalid.Length==8166&&fullRecord.Values.SequenceEqual(ids),
            "Full count byte and 4083-byte CALID response.");
        Check(ObdJ1979Mode09DataCli.Encode(fullRecord).Length<64*1024,
            "Full CALID evidence remains bounded.");
        Reject(()=>ObdJ1979Mode09DataCli.Decode("0904",fullCalid[..^2]),
            "Truncated full-count CALID rejected.");
        Reject(()=>ObdJ1979Mode09DataCli.Decode("0904",fullCalid+new string('0',26)),
            "Oversize PDU rejected.");
        var fullCvn=Hex(new byte[]{0x49,6,255}.Concat(new byte[255*4]).ToArray());
        Check(ObdJ1979Mode09DataCli.Decode("0906",fullCvn).Values
            .SequenceEqual(Enumerable.Repeat("00000000",255)),
            "255 complete zero-valued CVNs are not absent records.");
        Reject(()=>ObdJ1979Mode09DataCli.Decode("0906","490600"),"Empty CVN rejected.");

        var spark = new byte[35];
        spark[0] = 0x49; spark[1] = 0x08; spark[2] = 16;
        spark[4] = 10; spark[6] = 20; spark[8] = 3; spark[10] = 6;
        var extended = ObdJ1979Mode09DataCli.Decode("0908", Hex(spark));
        Check(extended.Values.Count == 9 &&
            extended.Values[0] == "general_denominator=10" &&
            extended.Values[1] == "ignition_cycles=20" &&
            extended.Values[2] == "catalyst-bank-1=3/6" &&
            extended.Values[3] == "catalyst-bank-2=0/0",
            "Spark IPT counters are preserved without inferring monitor completion.");
        var modernSpark=new byte[59];
        modernSpark[0]=0x49;modernSpark[1]=8;modernSpark[2]=28;
        byte[] additional=[0,21,0,22,0,23,0,24,0,25,0,26,255,255,0,0];
        additional.CopyTo(modernSpark,43);
        var modern=ObdJ1979Mode09DataCli.DecodeLive("0908",Hex(modernSpark));
        Check(modern.Values.Count==15&&modern.Values.Skip(11).SequenceEqual(
            ["afr-imbalance-bank-1=21/22","afr-imbalance-bank-2=23/24",
            "particulate-filter-bank-1=25/26","particulate-filter-bank-2=65535/0"]),
            "Modern spark IUPR extends the original nine monitor pairs");
        var modernTyped=ObdJ1979ExtendedVehicleInfo.TrySelectedRaw("0908",Hex(modernSpark),"RAW");
        Check(modernTyped?.CounterCount==28&&modernTyped.Monitors!.Count==13&&modernTyped.Monitors.Last().Ratio is null,
            "Modern selected USB projection and zero denominator");
        Reject(()=>ObdJ1979Mode09DataCli.DecodeLive("0908",Hex(modernSpark[..^1])),"Modern IPT truncated");
        Reject(()=>ObdJ1979Mode09DataCli.DecodeLive("0908",Hex(modernSpark)+"00"),"Modern IPT overlong");
        modernSpark[2]=27;
        Reject(()=>ObdJ1979Mode09DataCli.DecodeLive("0908",Hex(modernSpark)),"Modern IPT count mismatch");
        var diesel = new byte[39];
        diesel[0] = 0x49; diesel[1] = 0x0B; diesel[2] = 18;
        var dieselReport = ObdJ1979Mode09DataCli.Decode("090B", Hex(diesel));
        Check(dieselReport.Values.Count == 10 &&
            dieselReport.Values[^1] == "fuel-system=0/0",
            "Diesel IPT records preserve all eight monitor numerator/denominator pairs.");
        var identification = new byte[] {0x49, 0x0D, 1}
            .Concat(Enumerable.Repeat((byte)0, 2))
            .Concat(Encoding.ASCII.GetBytes("MODULE-BUILD-01"))
            .ToArray();
        // 2 leading padding bytes + 15 printable bytes = 17 data bytes.
        Check(identification.Length == 20 &&
            ObdJ1979Mode09DataCli.Decode("090D", Hex(identification))
                .Values.Single() == "MODULE-BUILD-01",
            "InfoType 0D preserves padded ECU tracking identity.");
        var vinExtended = new byte[] {0x49, 0x0F, 1}
            .Concat(Encoding.ASCII.GetBytes("ABCDEFGHIJKLMNOPQ")).ToArray();
        Check(ObdJ1979Mode09DataCli.Decode("090F", Hex(vinExtended))
                .Values.Single() == "ABCDEFGHIJKLMNOPQ",
            "InfoType 0F fixed-length tracking identification is not mistaken for VIN.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0908", Hex(spark[..^2])),
            "Truncated IPT pairs are invalid.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("090D", Hex(vinExtended)),
            "An InfoType 0F record cannot satisfy a 0D request.");
        var encoded = ObdJ1979Mode09DataCli.Encode(vinRecord);
        using (var json = JsonDocument.Parse(encoded))
        {
            var root = json.RootElement;
            Check(root.GetProperty("schema").GetString() ==
                ObdJ1979Mode09DataCli.Schema &&
                root.GetProperty("source").GetString() ==
                    "OFFLINE_RAW_APPLICATION_PAYLOADS" &&
                root.GetProperty("request_hex").GetString() == "0902" &&
                root.GetProperty("values")[0].GetString() == vin &&
                root.GetProperty("vin_observed").ValueKind == JsonValueKind.Null &&
                !root.GetProperty("physical_vehicle_verified").GetBoolean() &&
                !root.GetProperty("ecu_identity_verified").GetBoolean() &&
                !root.GetProperty("permits_programming").GetBoolean(),
                "portable report never fabricates ECU context or hardware provenance.");
        }
        Reject(() => ObdJ1979Mode09DataCli.Decode("0902", Info(4, calid)),
            "cross-InfoType replies cannot be accepted.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0902", vinRx[..^2]),
            "truncated VIN is rejected.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0902",
            Info(2, Encoding.ASCII.GetBytes("1G1FA1RXXR01234I6"))),
            "forbidden VIN characters are rejected.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0904",
            Info(4, Encoding.ASCII.GetBytes("ABC\0DEF".PadRight(16, '\0')))),
            "embedded CALID NUL cannot be decoded as a valid label.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0906", "49060201234567"),
            "CVN count must equal complete record width.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("090A",
            Info(0x0A, Encoding.ASCII.GetBytes("ECM1/" +
                "Powertrain".PadRight(15, '\0')))),
            "ECU acronym separator must be a hyphen.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0900", "490080000001"),
            "availability bitmaps cannot become Mode 09 data.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0902", "7F0912"),
            "negative responses never become vehicle identifiers.");
        Reject(() => ObdJ1979Mode09DataCli.Decode("0902", "4902GG"),
            "nonhexadecimal evidence is rejected.");
        Reject(() => ObdJ1979Mode09DataCli.Encode(
            vinRecord with {Values = Array.AsReadOnly(new[] {"FAKE"})}),
            "the serialized output is rederived from original raw bytes.");

        var folder = Directory.CreateTempSubdirectory("j1979-mode09-data-");
        try
        {
            var output = Path.Combine(folder.FullName, "data.json");
            Check(ObdJ1979Mode09DataCli.Run(
                [ObdJ1979Mode09DataCli.Command, "0902", vinRx, output]) == 0 &&
                File.ReadAllBytes(output).AsSpan(0, encoded.Length).SequenceEqual(encoded),
                "CLI writes the verified offline report to a new file.");
            Check(ObdJ1979Mode09DataCli.Run(
                [ObdJ1979Mode09DataCli.Command, "0902", vinRx, output]) == 2,
                "existing evidence files cannot be overwritten.");
            Check(ObdJ1979Mode09DataCli.Run(
                [ObdJ1979Mode09DataCli.Command, "0902", vinRx, output, "--tx-id"]) == 2,
                "mixed driver flags cannot launch a hardware path.");
        }
        finally
        {
            folder.Delete(recursive: true);
        }
        return checks;
    }
}
