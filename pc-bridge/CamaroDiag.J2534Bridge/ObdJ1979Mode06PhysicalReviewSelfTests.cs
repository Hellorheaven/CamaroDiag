using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Offline-only adversarial replay; no driver or actual ECU involved.</summary>
internal static class ObdJ1979Mode06PhysicalReviewSelfTests
{
    internal static int Run()
    {
        var checks=0;
        void Check(bool ok,string reason)
        {
            checks++;if(!ok)throw new InvalidOperationException("Mode 06 replay: "+reason);
        }
        void Reject(byte[] bytes,string reason)
        {
            var thrown=false;
            try{ObdJ1979Mode06PhysicalReview.Review(bytes);}
            catch(InvalidDataException){thrown=true;}
            Check(thrown,reason);
        }
        var tx=new byte[]{0x06,0x21};
        var rx=new byte[]{0x46,0x21,0x80,0x24,0,100,0,0,0,200};
        var exchanges=new[]{
            new ObdJ1979Mode06Physical.Exchange(0,"0600","460080000001"),
            new ObdJ1979Mode06Physical.Exchange(0x20,"0620","462080000000")
        };
        var capture=new ObdJ1979Mode06Physical.Capture(
            Array.AsReadOnly(exchanges),
            Array.AsReadOnly(new byte[]{1,0x20,0x21}),0x21,
            Convert.ToHexString(tx),Convert.ToHexString(rx),
            ObdJ1979Mode06.DecodeTests(tx,rx));
        var scope=new IsoTpCanFdSession.Settings(0x7E0,0x7E8,8,false);
        var source=ObdJ1979Mode06Physical.Encode(capture,scope,500000,"SIMULATED");
        // Source format is identical for Windows J2534 and Linux SocketCAN;
        // only the explicitly named physical capture provider differs.
        var elmSource=ObdJ1979Mode06Physical.Encode(
            capture,scope,500000,"SYNTHETIC_ELM327","ELM327_PHYSICAL_CAN_LINK");
        using(var elmReview=JsonDocument.Parse(
            ObdJ1979Mode06PhysicalReview.Review(elmSource)))
            Check(elmReview.RootElement.GetProperty("selected_mid").GetInt32()==33 &&
                elmReview.RootElement.GetProperty("record_count").GetInt32()==1,
                "physical ELM327 Mode 06 selected ECU report independently replays.");
        var linuxSource=ObdJ1979Mode06Physical.Encode(
            capture,scope,500000,"SocketCAN:can0","SOCKETCAN_PHYSICAL_LINK");
        using(var linuxReview=JsonDocument.Parse(
            ObdJ1979Mode06PhysicalReview.Review(linuxSource)))
        {
            Check(linuxReview.RootElement.GetProperty("source_sha256").GetString() ==
                Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(linuxSource)) &&
                linuxReview.RootElement.GetProperty("record_count").GetInt32()==1,
                "independent Windows replay also accepts identical Linux SocketCAN scope.");
        }
        var badLinuxSource=Encoding.UTF8.GetString(linuxSource).Replace(
            "\"adapter\":\"SocketCAN:can0\"",
            "\"adapter\":\"unverified\"",
            StringComparison.Ordinal);
        Reject(Encoding.UTF8.GetBytes(badLinuxSource),
            "Linux acquisition source is bound to a named SocketCAN adapter.");
        var proof=ObdJ1979Mode06PhysicalReview.Review(source);
        using(var document=JsonDocument.Parse(proof))
        {
            var root=document.RootElement;
            Check(root.GetProperty("schema").GetString()==ObdJ1979Mode06PhysicalReview.Schema &&
                root.GetProperty("result").GetString()=="CONSISTENT_OFFLINE" &&
                root.GetProperty("availability_pages").GetInt32()==2 &&
                root.GetProperty("record_count").GetInt32()==1 &&
                root.GetProperty("source_sha256").GetString()==
                    Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(source)) &&
                !root.GetProperty("authenticity_verified").GetBoolean() &&
                root.GetProperty("monitor_verdict").ValueKind==JsonValueKind.Null,
                "complete independent bitmap/test replay binds the original SHA-256.");
        }
        byte[] Tamper(string from,string to)
        {
            var text=Encoding.UTF8.GetString(source);
            Check(text.Contains(from,StringComparison.Ordinal),"fixture exists for tampering: "+from);
            return Encoding.UTF8.GetBytes(text.Replace(from,to,StringComparison.Ordinal));
        }
        Reject(Tamper("\"response_hex\":\"462180240064000000C8\"",
            "\"response_hex\":\"462180240065000000C8\""),
            "changed test value cannot keep the reported engineering result.");
        Reject(Tamper("\"response_hex\":\"462080000000\"",
            "\"response_hex\":\"462000000000\""),
            "MID read without support from selected ECU rejected.");
        Reject(Tamper("\"ecu_rx_can_id\":2024",
            "\"ecu_rx_can_id\":2025"),"other ECU physical pair rejected.");
        Reject(Tamper("\"physical_vehicle_verified\":false",
            "\"physical_vehicle_verified\":true"),"fake real-vehicle qualification rejected.");
        Reject(Tamper("\"monitor_verdict\":null",
            "\"monitor_verdict\":\"PASSED\""),"no fake monitor verdict.");
        Reject(Tamper("\"schema\":\"camarodiag-j1979-mode06-read-can-v1\"",
            "\"schema\":\"wrong\""),"unrecognized evidence schema rejected.");
        Reject(Tamper("\"selected_mid\":33",
            "\"selected_mid\":34"),"wrong selected MID is not a valid report.");
        Reject(Tamper("\"base_mid\":0",
            "\"base_mid\":0,\"injected\":true"),"unknown nested fields cannot hide.");
        Reject(Tamper("\"source\":\"J2534_PHYSICAL_CAN_LINK\"",
            "\"source\":\"UNTRUSTED\""),"unverified source class rejected.");
        Reject(Tamper("\"protocol\":\"SAE-J1979\"",
            "\"protocol\":\"SAE-J1979\",\"protocol\":\"SAE-J1979\""),
            "JSON duplicate-key injection is refused.");
        var fullPayload=new byte[1+9*454];
        fullPayload[0]=0x46;
        for(int i=0;i<454;i++)
        {
            var offset=1+i*9;
            rx.AsSpan(1,9).CopyTo(fullPayload.AsSpan(offset,9));
            fullPayload[offset+1]=(byte)(i%256);
        }
        var large=capture with {
            ResponseHex=Convert.ToHexString(fullPayload),
            Tests=ObdJ1979Mode06.DecodeTests(tx,fullPayload)
        };
        var expanded=ObdJ1979Mode06Physical.Encode(large,scope,500000,"SIMULATED");
        using(var largeProof=JsonDocument.Parse(ObdJ1979Mode06PhysicalReview.Review(expanded)))
            Check(expanded.Length>64*1024 &&
                largeProof.RootElement.GetProperty("record_count").GetInt32()==454,
                "full ISO-TP payload replays across the larger JSON bound.");
        Reject(new byte[ObdJ1979Mode06Physical.MaximumReportBytes+1],"oversized physical source rejected.");
        var inventory=capture with {Mid=0,RequestHex="",ResponseHex="",Tests=Array.Empty<ObdJ1979Mode06.Test>()};
        var firstRx=rx.ToArray();firstRx[1]=1;
        var firstTx=new byte[]{6,1};
        var first=capture with {Mid=1,RequestHex="0601",ResponseHex=Convert.ToHexString(firstRx),
            Tests=ObdJ1979Mode06.DecodeTests(firstTx,firstRx)};
        var campaign=ObdJ1979Mode06Physical.EncodeCampaign(new(inventory,new[]{first,capture}),scope,500000,"SIMULATED");
        using(var reviewed=JsonDocument.Parse(ObdJ1979Mode06PhysicalReview.ReviewCampaign(campaign)))
            Check(reviewed.RootElement.GetProperty("monitor_count").GetInt32()==2,"complete campaign replays");
        var extracted=ObdJ1979Mode06PhysicalReview.ExtractCampaignMid(campaign,0x21);
        Check(extracted.SequenceEqual(source),"campaign extraction reproduces independent selected report");
        Check(ObdJ1979Mode06PhysicalReview.ReviewAny(campaign).SequenceEqual(
            ObdJ1979Mode06PhysicalReview.ReviewCampaign(campaign)),"generic offline workflow accepts campaign");
        foreach(var selectedMid in new byte[]{0,0x20,0x22}){
            var rejected=false;
            try{_=ObdJ1979Mode06PhysicalReview.ExtractCampaignMid(campaign,selectedMid);}
            catch(InvalidDataException){rejected=true;}
            Check(rejected,"page or missing MID rejected");
        }
        var tampered=Encoding.UTF8.GetBytes(Encoding.UTF8.GetString(campaign).Replace(
            "\"response_hex\":\"460180240064000000C8\"","\"response_hex\":\"462180240064000000C8\"",StringComparison.Ordinal));
        Check(!tampered.SequenceEqual(campaign),"other monitor tamper applied");
        var tamperRejected=false;
        try{_=ObdJ1979Mode06PhysicalReview.ExtractCampaignMid(tampered,0x21);}
        catch(InvalidDataException){tamperRejected=true;}
        Check(tamperRejected,"invalid unrelated monitor blocks extraction");
        var folder=Directory.CreateTempSubdirectory("j1979-mode06-review-");
        try
        {
            var input=Path.Combine(folder.FullName,"capture.json");
            var output=Path.Combine(folder.FullName,"proof.json");
            var wrongKind=Path.Combine(folder.FullName,"wrong.json");
            var campaignPath=Path.Combine(folder.FullName,"campaign.json");
            var extractedPath=Path.Combine(folder.FullName,"selected.json");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(campaignPath,campaign,ObdJ1979Mode06Physical.MaximumCampaignBytes);
            var largePath=Path.Combine(folder.FullName,"large.json");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(largePath,expanded,ObdJ1979Mode06Physical.MaximumReportBytes);
            Check(File.ReadAllBytes(largePath).SequenceEqual(expanded.Append((byte)'\n')),"expanded evidence is saved and reread within its bound");
            var defaultRejected=false;
            try{ObdJ1979VehicleInfoDiscoveryReport.WriteNew(Path.Combine(folder.FullName,"too-large.json"),expanded);}
            catch(ArgumentException){defaultRejected=true;}
            Check(defaultRejected,"default Mode 09 size limit remains unchanged");
            Check(ObdJ1979Mode06PhysicalReview.Run([ObdJ1979Mode06PhysicalReview.ExtractCommand,campaignPath,"21",extractedPath])==0&&File.ReadAllBytes(extractedPath).SequenceEqual(source.Append((byte)'\n')),"CLI extraction preserves selected evidence");
            Check(ObdJ1979Mode06PhysicalReview.Run([ObdJ1979Mode06PhysicalReview.ExtractCommand,campaignPath,"21",extractedPath])==2,"CLI never overwrites extraction");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(input,source);
            Check(ObdJ1979Mode06PhysicalReview.Run(
                [ObdJ1979Mode06PhysicalReview.InventoryCommand,input,wrongKind])==2 &&
                !File.Exists(wrongKind),"inventory CLI refuses selected-monitor evidence.");
            Check(ObdJ1979Mode06PhysicalReview.Run(
                [ObdJ1979Mode06PhysicalReview.Command,input,output])==0 &&
                File.Exists(output),"CLI independently reviews offline capture.");
            Check(ObdJ1979Mode06PhysicalReview.Run(
                [ObdJ1979Mode06PhysicalReview.Command,input,output])==2,
                "existing independent proof cannot be overwritten.");
        }
        finally{folder.Delete(recursive:true);}
        return checks;
    }
}
