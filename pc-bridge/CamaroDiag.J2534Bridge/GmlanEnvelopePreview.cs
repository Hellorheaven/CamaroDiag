using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

// Offline review of a caller-supplied assembled application PDU only.
// No address inference, matching, adapter access or command generation.
internal static class GmlanEnvelopePreview
{
    internal const string Command = "--inspect-gmlan-envelope";
    internal sealed record Preview(string schema, string direction, string kind, string raw_hex,
        string? candidate_history_body_hex, bool paired = false, bool layout_verified = false,
        bool vehicle_verified = false, bool permits_transmission = false,
        bool payload_redacted = false, int? observed_payload_bytes = null);
    private static bool IsBootTransfer(byte[] p) =>
        p.Length is >=7 and <=4095 && p[0]==0x36 &&
        (ulong)System.Buffers.Binary.BinaryPrimitives.ReadUInt32BigEndian(p.AsSpan(2,4))+(ulong)p.Length-7<=uint.MaxValue;
    internal static Preview? Decode(string direction, string input)
    {
        if (direction is not ("tx" or "rx") || input.Length > 16384) return null;
        var compact = new StringBuilder(Math.Min(input.Length, 8190));
        foreach (char c in input)
        {
            if (c is ' ' or '\t' or '\r' or '\n') continue;
            if (compact.Length == 8190 || !Uri.IsHexDigit(c)) return null;
            compact.Append(char.ToUpperInvariant(c));
        }
        if (compact.Length < 2 || compact.Length % 2 != 0) return null;
        string raw = compact.ToString();
        var p = Convert.FromHexString(raw);
        string? kind = direction == "tx" ? p[0] switch
        {
            0x1A when p.Length == 2 => "READ_1A_REQUEST",
            0x22 when p.Length == 3 => "PARAMETER_22_REQUEST",
            0x3B when p.Length is >=3 and <=66 => "PARAMETER_3B_REQUEST",
            0x2E when p.Length is >=4 and <=67 => "PARAMETER_2E_REQUEST",
            0x20 when p.Length == 1 => "NORMAL_20_REQUEST",
            0x34 when p.Length == 5 => "BOOT_34_REFERENCE_REQUEST",
            0x36 when IsBootTransfer(p) => "BOOT_36_REFERENCE_TRANSFER",
            0x12 when p.Length == 2 && p[1] == 1 => "FAILURE_INDEX_REQUEST",
            0x12 when p.Length == 6 && p[1] == 2 => "FAILURE_RECORD_REQUEST",
            0xA9 when p.Length >= 2 => "DTC_REQUEST",
            0xAE when p.Length >= 2 => "CONTROL_AE_REQUEST",
            0x2C when p.Length >= 2 => "DYNAMIC_2C_REQUEST",
            _ => null
        } : p[0] switch
        {
            0x5A when p.Length == 94 && p[1] == 0x29 => "HISTORY_BUFFER_CANDIDATE",
            0x5A when p.Length >= 2 => "READ_5A_REPLY",
            0x62 when p.Length is >=4 and <=67 => "PARAMETER_62_REPLY",
            0x7B when p.Length == 2 => "PARAMETER_7B_ACK",
            0x6E when p.Length == 3 => "PARAMETER_6E_ACK",
            0x60 when p.Length == 1 => "NORMAL_60_ACK",
            0x74 when p.Length == 1 => "BOOT_74_REFERENCE_REPLY",
            0x76 when p.Length == 1 => "BOOT_76_REFERENCE_REPLY",
            0x52 when p.Length is >= 3 and <= 131 && p[1] == 1 && p[2] <= 1 &&
                (p.Length - 3) % 4 == 0 => "FAILURE_INDEX_REPLY_CANDIDATE",
            0x52 when p.Length >= 6 && p[1] == 2 => "FAILURE_RECORD_REPLY_CANDIDATE",
            0xE9 => "DTC_REPLY_CANDIDATE",
            0xEE => "CONTROL_EE_REPLY_CANDIDATE",
            0x6C when p.Length >= 2 => "DYNAMIC_6C_REPLY_CANDIDATE",
            0x7F when p.Length == 3 && (p[1] is 0x1A or 0xA9 or 0xAE or 0x2C or 0x12 or 0x22 or 0x3B or 0x2E or 0x20 or 0x34 or 0x36) && p[2] != 0 => "NEGATIVE_REPLY",
            _ => null
        };
        return new Preview("camarodiag-gmlan-envelope-preview-v1", direction, kind ?? "UNCLASSIFIED", raw,
            kind == "HISTORY_BUFFER_CANDIDATE" ? raw[4..] : null);
    }

    internal sealed record BootObservation(string stage,int? data_bytes,string? numeric_destination,
        int[] overlapping_editor_numbers,int[] fully_covered_editor_numbers,
        bool persistence_verified=false,bool physical_destination_verified=false,bool permits_writing=false);
    internal sealed record BootPart(uint part_number,bool matches_reference,
        bool boot_state_verified=false,bool permits_writing=false);
    internal sealed record ShapeComparison(string schema,string status,string request_kind,string response_kind,
        bool paired=false,bool vehicle_verified=false,bool permits_transmission=false,
        BootObservation? boot_observation=null,BootPart? boot_part=null);
    private static BootObservation ObserveBoot(byte[] q)
    {
        if(q[0]==0x34)return new("DOWNLOAD_REQUEST",null,null,[],[]);
        ulong start=System.Buffers.Binary.BinaryPrimitives.ReadUInt32BigEndian(q.AsSpan(2,4));
        int count=q.Length-6;
        ulong end=start+(ulong)count;
        string region=start==0x40006000?"BOOT_BUFFER_BASE":
            (start>=0x28000&&end<=0x38000)||(start>=0x38000&&end<=0x80000)?
                "CALIBRATION_FILE_POSITION":"OTHER";
        var overlap=NativeE39CalibrationRead.Fields.Where(f=>start<(ulong)f.address+f.width&&end>f.address).ToArray();
        return new("TRANSFER",count,region,overlap.Select(f=>f.editorNumber).ToArray(),
            overlap.Where(f=>start<=f.address&&end>=(ulong)f.address+f.width).Select(f=>f.editorNumber).ToArray());
    }
    // Explicit, offline comparison of two application PDUs. No captured
    // endpoints/timestamps are provided here, so causality is never established.
    internal static ShapeComparison? Compare(string tx,string rx)
    {
        var request=Decode("tx",tx);var response=Decode("rx",rx);
        if(request==null||response==null)return null;
        var q=Convert.FromHexString(request.raw_hex);
        var r=Convert.FromHexString(response.raw_hex);
        bool boot=request.kind is "BOOT_34_REFERENCE_REQUEST" or "BOOT_36_REFERENCE_TRANSFER";
        bool c0=request.raw_hex=="1AC0";
        BootPart? part=null;
        if(c0&&NativeE39BootPartRead.Classify(r).partNumber is uint n)
            part=new(n,n==NativeE39BootPartRead.ReferencePart);
        bool supported=c0||boot||request.kind is "PARAMETER_22_REQUEST" or "PARAMETER_3B_REQUEST" or
            "PARAMETER_2E_REQUEST" or "NORMAL_20_REQUEST" ||
            (q[0]==0xAE&&((q.Length==2&&q[1]==0)||(q.Length is >=3 and <=7&&q[1]!=0)));
        // The live qualified reply matcher must never be extended for boot programming.
        bool matches=c0?(part!=null||(r.Length==3&&r[0]==0x7f&&r[1]==0x1A&&r[2]!=0)):
            boot?(r.Length==1&&r[0]==q[0]+0x40)||
            (r.Length==3&&r[0]==0x7f&&r[1]==q[0]&&r[2]!=0):
            J2534Device.QualifiedReplyMatches(q,r);
        string status=!supported?"UNSUPPORTED":!matches?"MISMATCH":
            r[0]==0x7F?(r[2]==0x78?"PENDING":"NEGATIVE"):"POSITIVE_SHAPE";
        return new("camarodiag-gmlan-shape-comparison-v1",status,request.kind,response.kind,
            boot_observation:boot&&status=="POSITIVE_SHAPE"?ObserveBoot(q):null,boot_part:part);
    }

    internal static Preview ExportPreview(Preview result) =>
        result.raw_hex.StartsWith("36",StringComparison.Ordinal)
            ? result with {raw_hex="",payload_redacted=true,observed_payload_bytes=result.raw_hex.Length/2}
            : result;
    internal static int Run(string[] args)
    {
        var result = args.Length == 3 && args[0] == Command ? Decode(args[1], args[2]) : null;
        if (result is null)
        {
            Console.Error.WriteLine("Usage: --inspect-gmlan-envelope tx|rx DATA_HEX (assembled application payload only)");
            return 2;
        }
        Console.WriteLine(JsonSerializer.Serialize(ExportPreview(result)));
        return 0;
    }

    internal static void SelfTest()
    {
        if(Compare("3BA101","7BA1")?.status!="POSITIVE_SHAPE"||
            Compare("3BA101","7BA101")?.status!="MISMATCH"||
            Compare("3BA101","7F3B78")?.status!="PENDING"||
            Compare("220123","62012301")?.status!="POSITIVE_SHAPE"||
            Compare("2E123401","6E1234")?.status!="POSITIVE_SHAPE"||
            Compare("AE6301","EE63")?.status!="POSITIVE_SHAPE"||
            Compare("AE63","EE63")?.status!="UNSUPPORTED"||
            Compare("20","60")?.status!="POSITIVE_SHAPE"||
            Compare("20","60")?.paired!=false||Compare("20","60")?.permits_transmission!=false)
            throw new InvalidOperationException("GMLAN PDU shape comparison fixture failed");
        var c0=Compare("1AC0","5AC000C0C0DE");
        if(c0?.status!="POSITIVE_SHAPE"||c0.boot_part?.part_number!=12632286||
            c0.boot_part.matches_reference!=true||c0.boot_part.boot_state_verified||
            Compare("1AC0","5AC000C0C0")?.status!="MISMATCH"||
            Compare("1AC0","5AC000C0C0DF")?.boot_part?.matches_reference!=false)
            throw new InvalidOperationException("GM boot part fixture failed");
        var boot=Compare("360000048328AABB","76");
        var receivedTransfer=ExportPreview(Decode("rx","36FFAA")!);
        if(!receivedTransfer.payload_redacted||receivedTransfer.raw_hex.Length!=0)
            throw new InvalidOperationException("GM received transfer masking fixture failed");
        var masked=ExportPreview(Decode("tx","360000048328AABB")!);
        if(!masked.payload_redacted||masked.raw_hex.Length!=0||masked.observed_payload_bytes!=8)
            throw new InvalidOperationException("GM boot transfer masking fixture failed");
        if(Compare("3400000000","74")?.status!="POSITIVE_SHAPE"||
            boot is null||boot.status!="POSITIVE_SHAPE"||boot.boot_observation is null||boot.boot_observation.data_bytes!=2||
            !boot.boot_observation.overlapping_editor_numbers.SequenceEqual(new[]{201,20220})||
            boot.boot_observation.permits_writing||boot.boot_observation.persistence_verified||
            Compare("360000048328AA","7601")?.status!="MISMATCH"||
            Compare("360000048328AA","7F3678")?.status!="PENDING"||
            Compare("3600FFFFFFFFAABB","76")?.status!="UNSUPPORTED"||
            Decode("rx","74")?.kind!="BOOT_74_REFERENCE_REPLY")
            throw new InvalidOperationException("GM boot trace shape fixture failed");
        var body = new string('F', 184);
        var h = Decode("rx", "5a29" + body);
        if (h is null || h.kind != "HISTORY_BUFFER_CANDIDATE" || h.candidate_history_body_hex != body ||
            h.paired || h.layout_verified || h.vehicle_verified || h.permits_transmission ||
            Decode("rx", "5A29" + body + "00")?.candidate_history_body_hex is not null ||
            Decode("tx", "ae 01")?.kind != "CONTROL_AE_REQUEST" ||
            Decode("rx", "EE01")?.kind != "CONTROL_EE_REPLY_CANDIDATE" ||
            Decode("rx", "7FA978")?.kind != "NEGATIVE_REPLY" ||
            Decode("tx", "2C03")?.kind != "DYNAMIC_2C_REQUEST" ||
            Decode("tx", "2C01F20003")?.kind != "DYNAMIC_2C_REQUEST" ||
            Decode("rx", "6C03")?.kind != "DYNAMIC_6C_REPLY_CANDIDATE" ||
            Decode("rx", "6C01F200")?.kind != "DYNAMIC_6C_REPLY_CANDIDATE" ||
            Decode("tx", "1201")?.kind != "FAILURE_INDEX_REQUEST" ||
            Decode("tx", "120200030000")?.kind != "FAILURE_RECORD_REQUEST" ||
            Decode("rx", "520100")?.kind != "FAILURE_INDEX_REPLY_CANDIDATE" ||
            Decode("rx", "52020004000001")?.kind != "FAILURE_RECORD_REPLY_CANDIDATE" ||
            Decode("rx", "7F1231")?.kind != "NEGATIVE_REPLY" ||
            Decode("rx", "7F1200")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "520102")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "52010001")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "5202000300")?.kind != "UNCLASSIFIED" ||
            Decode("tx", "120100")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "1201")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "7F2C78")?.kind != "NEGATIVE_REPLY" ||
            Decode("rx", "7F2C00")?.kind != "UNCLASSIFIED" ||
            Decode("tx", "2C")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "6C")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "2C03")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "AE01")?.kind != "UNCLASSIFIED" ||
            Decode("tx", "1A")?.kind != "UNCLASSIFIED" ||
            Decode("unknown", "A901") is not null || Decode("tx", "X1") is not null ||
            Decode("rx", new string('0', 8192)) is not null)
            throw new InvalidOperationException("GMLAN envelope offline fixture failed");
    }
}
