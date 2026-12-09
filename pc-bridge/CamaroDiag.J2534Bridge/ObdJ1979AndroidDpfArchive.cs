using System.Globalization;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Conservative import of Android's explicitly pinned, assembled CAN
/// PDU archives. No inference of physical acquisition, TX or bitrate.</summary>
internal static class ObdJ1979AndroidDpfArchive
{
    internal sealed record Projection(int Tx,int Rx,ObdJ1979Mode08Definition.DpfAssessment Assessment,
        (string Request,string? Response)[] Transcript);
    private static void Require(bool condition,string message)
    {
        if(!condition)throw new InvalidDataException(message);
    }
    private static string Text(JsonElement v,string key)=>v.GetProperty(key).GetString()??
        throw new InvalidDataException("Missing archive field: "+key);
    private static byte[] Pdu(string raw)
    {
        // Only a single compact assembled PDU. Addressed ELM frames need a
        // different transport parser; never strip headers or merge records.
        Require(raw.Length is >=2 and <=8190&&raw.Length%2==0,"Invalid assembled PDU size.");
        var bytes=Convert.FromHexString(raw);
        Require(Convert.ToHexString(bytes)==raw,"Noncanonical assembled PDU.");
        return bytes;
    }
    private static byte[] ByteArray(JsonElement value,int max=4095)
    {
        Require(value.GetArrayLength()<=max,"Oversized archive array.");
        return value.EnumerateArray().Select(x=>x.GetByte()).ToArray();
    }
    private static JsonElement SingleSource(JsonElement value,string source)
    {
        var items=value.EnumerateObject().ToArray();
        Require(items.Length==1&&items[0].Name==source,"Unexpected archive responder.");
        return items[0].Value;
    }

    // A pinned physical scan has no retry budget. Historical archives
    // may omit this additive field; a present field must match the one
    // retained exchange, not replace or conceal a different reply.
    private static void VerifyAttempts(JsonElement row,string raw)
    {
        if(!row.TryGetProperty("rawAttempts",out var attempts))return;
        Require(attempts.ValueKind==JsonValueKind.Array&&attempts.GetArrayLength()==1&&
            attempts[0].ValueKind==JsonValueKind.String&&attempts[0].GetString()==raw,
            "Android physical retry evidence differs from raw log.");
    }

    internal static Projection Replay(JsonElement root,string vin)
    {
        Require(Text(root,"schema")=="camarodiag-obd-scan-v1"&&Text(root,"vin")==vin&&
            !root.GetProperty("simulated").GetBoolean()&&
            root.GetProperty("nativeUsbEvidence").ValueKind==JsonValueKind.Null&&
            root.GetProperty("negotiatedElmProtocol").ValueKind==JsonValueKind.Null&&
            root.GetProperty("pidInventoryComplete").GetBoolean()&&
            !root.GetProperty("pidAttributionIncomplete").GetBoolean()&&
            root.GetProperty("firstUnresolvedPid").ValueKind==JsonValueKind.Null,
            "Complete pinned Android CAN archive required.");
        if(root.GetProperty("adapterInfo").TryGetProperty("IDENTIFICATION",out var identification))
            Require(identification.GetString() is string label&&
                !label.Contains("SIMULATED",StringComparison.OrdinalIgnoreCase),"Simulation is not physical evidence.");
        string source=Text(root,"physicalCanResponder");
        Require(source.Length is 3 or 8&&int.TryParse(source,NumberStyles.AllowHexSpecifier,
            CultureInfo.InvariantCulture,out _),"Invalid Android responder.");
        int rx=int.Parse(source,NumberStyles.AllowHexSpecifier,CultureInfo.InvariantCulture);
        int tx=rx is >=0x7e8 and <=0x7ef?rx-8:0x18da00f1|((rx&255)<<8);
        Require(ObdJ1979FunctionalScan.PythonPhysicalPair((uint)tx,(uint)rx)&&
            source==rx.ToString(rx<=0x7ff?"X3":"X8"),"Unsupported Android responder.");
        var rawLog=root.GetProperty("rawLog");
        Require(rawLog.GetArrayLength() is >=1 and <=4096,"Invalid Android log size.");
        var log=new List<(string Request,string? Response)>();
        foreach(var item in rawLog.EnumerateArray()){
            var line=item.GetString()??throw new InvalidDataException("Invalid log entry.");
            if(!line.StartsWith("> ",StringComparison.Ordinal))continue;
            int separator=line.IndexOf(" -> ",2,StringComparison.Ordinal);
            Require(separator>2,"Invalid Android exchange.");
            string q=line[2..separator],p=line[(separator+4)..];
            Require(q.Length is >=2 and <=6&&q.Length%2==0,"Invalid Android request.");
            var request=Pdu(q);
            Require(StandardObdPhysicalPolicy.AllowsRead(request),"Non-read Android request.");
            log.Add((q,p));
        }
        byte[] Unique(string q)
        {
            var rows=log.Where(x=>x.Request==q).ToArray();
            Require(rows.Length==1,"Missing or repeated Android evidence: "+q);
            return Pdu(rows[0].Response!);
        }
        var expectedVin=new byte[]{0x49,2,1}.Concat(System.Text.Encoding.ASCII.GetBytes(vin)).ToArray();
        var identity=root.GetProperty("mode09IdentityEvidence").GetProperty("02");
        var vinValues=SingleSource(identity.GetProperty("recordsByResponder"),source);
        Require(vinValues.GetArrayLength()==1&&vinValues[0].GetString()==vin&&
            identity.GetProperty("unresolvedResponders").GetArrayLength()==0&&
            identity.GetProperty("headerlessValues").GetArrayLength()==0&&
            identity.GetProperty("headerlessResponse").ValueKind==JsonValueKind.Null&&
            !identity.GetProperty("physicalAttributionIncomplete").GetBoolean(),"Uncorrelated Android VIN.");
        string vinRaw=Text(identity,"physicalResponse");
        var vins=log.Where(x=>x.Request=="0902").ToArray();
        Require(vins.Length>0&&vins.Any(x=>x.Response==vinRaw)&&
            vins.All(x=>Pdu(x.Response!).SequenceEqual(expectedVin)),"Contradictory Android VIN evidence.");
        (SortedSet<int> Ids,(string Request,string? Response)[] Pages) Inventory(int mode)
        {
            var pages=log.Where(x=>x.Request.Length==4&&x.Request.StartsWith(mode.ToString("X2"))&&
                Convert.ToInt32(x.Request[2..],16)%32==0).ToArray();
            Require(pages.Length is >=1 and <=8,"Missing Android inventory.");
            var ids=new SortedSet<int>();
            for(int i=0;i<pages.Length;i++){
                int basis=i*32;
                var page=pages[i];
                var p=Pdu(page.Response!);
                Require(page.Request==$"{mode:X2}{basis:X2}"&&p.Length==6&&p[0]==mode+0x40&&p[1]==basis,
                    "Invalid Android inventory page.");
                for(int bit=0;bit<31;bit++)if((p[2+bit/8]&(0x80>>(bit%8)))!=0)ids.Add(basis+bit+1);
                bool more=(p[5]&1)!=0;
                Require(more==(i+1<pages.Length),"Incomplete or extra Android support page.");
            }
            return (ids,pages);
        }
        var pids=Inventory(1);
        var tests=Inventory(8);
        Require(pids.Ids.SequenceEqual(ByteArray(root.GetProperty("supportedPids"),255).Select(x=>(int)x))&&
            pids.Ids.SequenceEqual(ByteArray(SingleSource(root.GetProperty("supportedPidsByResponder"),source),255)
                .Select(x=>(int)x)),"Android PID inventory projection differs.");
        var mode08=root.GetProperty("mode08");
        Require(mode08.GetProperty("complete").GetBoolean()&&!mode08.GetProperty("actuationPerformed").GetBoolean()&&
            Text(mode08,"physicalResponder")==source&&
            tests.Ids.SequenceEqual(ByteArray(mode08.GetProperty("supportedTests"),255).Select(x=>(int)x))&&
            tests.Ids.SequenceEqual(ByteArray(SingleSource(mode08.GetProperty("supportedTestsByResponder"),source),255)
                .Select(x=>(int)x)),"Android control inventory projection differs.");
        var pages=mode08.GetProperty("pages");
        Require(pages.GetArrayLength()==tests.Pages.Length,"Missing Android control projection.");
        for(int i=0;i<tests.Pages.Length;i++){
            var row=pages[i];var page=tests.Pages[i];var p=Pdu(page.Response!);
            VerifyAttempts(row,page.Response!);
            var positives=row.GetProperty("positiveRecords");
            Require(row.GetProperty("base").GetInt32()==i*32&&Text(row,"command")==page.Request&&
                Text(row,"rawResponse")==page.Response&&
                ByteArray(SingleSource(row.GetProperty("recordsByResponder"),source)).SequenceEqual(p)&&
                positives.GetArrayLength()==1&&ByteArray(positives[0]).SequenceEqual(p),
                "Android control page differs from raw log.");
        }
        var evidence=new List<ObdJ1979Mode08Definition.DpfObservation>{new([8,0],Unique("0800"),true)};
        var reads=root.GetProperty("mode01Reads");
        Require(reads.GetArrayLength()<=255,"Too many Android PID reads.");
        var relevant=reads.EnumerateArray().Where(x=>{
            int pid=x.GetProperty("pid").GetInt32();
            Require(pid is >=1 and <=255&&pid%32!=0,"Invalid Android PID.");
            return ObdJ1979Mode08Definition.IsDpfEvidencePid((byte)pid);
        }).ToArray();
        var wanted=pids.Ids.Where(x=>ObdJ1979Mode08Definition.IsDpfEvidencePid((byte)x)).ToArray();
        Require(relevant.Select(x=>x.GetProperty("pid").GetInt32()).Order().SequenceEqual(wanted),
            "Missing, duplicate or unadvertised Android DPF read.");
        var rawDpfPids=log.Where(x=>x.Request.Length==4&&x.Request.StartsWith("01")&&
            ObdJ1979Mode08Definition.IsDpfEvidencePid(Convert.ToByte(x.Request[2..],16)))
            .Select(x=>Convert.ToInt32(x.Request[2..],16)).Order().ToArray();
        Require(rawDpfPids.SequenceEqual(wanted),"Raw Android DPF log contains missing or additional evidence.");
        foreach(var row in relevant){
            byte pid=row.GetProperty("pid").GetByte();string q=$"01{pid:X2}";
            byte[] p=Unique(q);
            VerifyAttempts(row,Convert.ToHexString(p));
            var observations=row.GetProperty("observations");
            Require(Text(row,"rawResponse")==Convert.ToHexString(p)&&p.Length>=3&&p[0]==0x41&&p[1]==pid&&
                observations.GetArrayLength()==1,"Uncorrelated Android DPF read.");
            var observation=observations[0];
            Require(Text(observation,"responder")==source&&observation.GetProperty("eligibleForDecode").GetBoolean()&&
                observation.GetProperty("wireRecordCount").GetInt32()==1&&
                ByteArray(observation.GetProperty("raw")).SequenceEqual(p[2..]),"Android DPF observation differs.");
            evidence.Add(new([1,pid],p,true));
        }
        var assessment=ObdJ1979Mode08Definition.AssessDpf(evidence);
        Require(assessment.Support=="ADVERTISED","Android FAP support not verified.");
        return new(tx,rx,assessment,log.ToArray());
    }
}
