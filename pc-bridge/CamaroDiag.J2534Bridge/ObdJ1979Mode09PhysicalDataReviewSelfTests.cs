using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Independent synthetic bytes only, final J1979 gate deferred.</summary>
internal static class ObdJ1979Mode09PhysicalDataReviewSelfTests
{
    internal static int Run()
    {
        var checks=0;
        void Check(bool ok,string title)
        {
            checks++;
            if(!ok)throw new InvalidOperationException("J1979 Mode09 review: "+title);
        }
        void Reject(byte[] bytes,string title)
        {
            var failed=false;
            try{ObdJ1979Mode09PhysicalDataReview.Review(bytes);}
            catch(InvalidDataException){failed=true;}
            Check(failed,title);
        }
        byte[] Alter(byte[] source,string from,string to)
        {
            var text=Encoding.UTF8.GetString(source);
            Check(text.Contains(from,StringComparison.Ordinal),
                "tampering fixture exists: "+from);
            return Encoding.UTF8.GetBytes(text.Replace(from,to,StringComparison.Ordinal));
        }
        var request=ObdJ1979VehicleInfo.BuildSupportedPageRequest(0);
        var payload=new byte[]{0x49,0,4,0,0,0};
        var page=ObdJ1979VehicleInfo.DecodeSupportedPage(request,payload);
        var available=new ObdJ1979VehicleInfoDiscovery.Discovery(
            Array.AsReadOnly(new[]{page}), Array.AsReadOnly(new byte[]{6}),
            Array.AsReadOnly(new[]{new ObdJ1979VehicleInfoDiscovery.Exchange(
                0,"0900","490004000000")}));
        var data=ObdJ1979Mode09DataCli.Decode("0906","49060101234567");
        var scope=new IsoTpCanFdSession.Settings(0x7E0,0x7E8,8,false);
        var source=ObdJ1979Mode09PhysicalData.Encode(
            new ObdJ1979Mode09PhysicalData.Capture(available,data),
            scope,500000,"SIMULATED_J2534");
        using(var input=JsonDocument.Parse(source))
        {
            var availability=Encoding.UTF8.GetBytes(input.RootElement.GetProperty("availability").GetRawText());
            foreach(var bad in new[]{
                Alter(availability,"\"page_count\":1","\"page_count\":4294967297"),
                Alter(availability,"\"ecu_tx_can_id\":2016","\"ecu_tx_can_id\":4294969312"),
                Alter(availability,"\"supported_info_types\":[6]","\"supported_info_types\":[18446744073709551616]")
            })
            {
                bool refused=false;
                try{_=ObdJ1979Mode09EvidenceReview.Review(bad);}
                catch(InvalidDataException){refused=true;}
                Check(refused,"Out-of-range availability integer produces controlled rejection");
            }
        }
        var result=ObdJ1979Mode09PhysicalDataReview.Review(source);
        using(var json=JsonDocument.Parse(result))
        {
            var root=json.RootElement;
            Check(root.GetProperty("schema").GetString()==
                ObdJ1979Mode09PhysicalDataReview.Schema &&
                root.GetProperty("result").GetString()=="CONSISTENT_OFFLINE" &&
                root.GetProperty("info_type").GetInt32()==6 &&
                root.GetProperty("values")[0].GetString()=="01234567" &&
                root.GetProperty("source_sha256").GetString()==
                    Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(source)) &&
                !root.GetProperty("physical_vehicle_verified").GetBoolean() &&
                !root.GetProperty("authenticity_verified").GetBoolean(),
                "offline replay verifies complete physical CAN evidence without hardware claims.");
        }
        // Equivalent JSON escaping does not change the decoded adapter scope.
        // Only one occurrence is changed so the nested and outer tokens differ.
        var originalText=Encoding.UTF8.GetString(source);
        const string adapterToken="\"adapter\":\"SIMULATED_J2534\"";
        var tokenAt=originalText.IndexOf(adapterToken,StringComparison.Ordinal);
        Check(tokenAt>=0,"Adapter token available for escape-equivalence test");
        var escapedText=originalText[..tokenAt]+
            "\"adapter\":\"\\u0053IMULATED_J2534\""+originalText[(tokenAt+adapterToken.Length)..];
        var escapedBytes=Encoding.UTF8.GetBytes(escapedText);
        using(var escapedProof=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.Review(escapedBytes)))
            Check(escapedProof.RootElement.GetProperty("source_sha256").GetString()==
                Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(escapedBytes)),
                "Equivalent decoded adapter accepted, original byte digest retained");
        var spark=new byte[35];
        spark[0]=0x49;spark[1]=8;spark[2]=16;
        spark[4]=10;spark[6]=20;spark[8]=3;spark[10]=6;
        var announced=ObdJ1979VehicleInfo.DecodeSupportedPage(
            request,[0x49,0,0x01,0,0,0]);
        var sparkSupport=new ObdJ1979VehicleInfoDiscovery.Discovery(
            Array.AsReadOnly(new[]{announced}),Array.AsReadOnly(new byte[]{8}),
            Array.AsReadOnly(new[]{
                new ObdJ1979VehicleInfoDiscovery.Exchange(
                    0,"0900","490001000000")}));
        var sparkData=ObdJ1979Mode09DataCli.Decode("0908",Convert.ToHexString(spark));
        var sparkBytes=ObdJ1979Mode09PhysicalData.Encode(
            new ObdJ1979Mode09PhysicalData.Capture(sparkSupport,sparkData),
            scope,500000,"SIMULATED_J2534");
        using(var document=JsonDocument.Parse(
            ObdJ1979Mode09PhysicalDataReview.Review(sparkBytes)))
        {
            var verified=document.RootElement;
            Check(verified.GetProperty("info_type").GetInt32()==8 &&
                verified.GetProperty("availability_pages").GetInt32()==1 &&
                verified.GetProperty("values").GetArrayLength()==9 &&
                verified.GetProperty("values")[2].GetString()=="catalyst-bank-1=3/6" &&
                !verified.GetProperty("authenticity_verified").GetBoolean(),
                "independent Windows replay validates spark IPT counters and selected ECU scope.");
        }
        Reject(Alter(sparkBytes,"catalyst-bank-1=3/6",
            "catalyst-bank-1=3/5"),
            "modified IPT denominator cannot pass raw-byte replay.");
        Reject(Alter(sparkBytes,"\"supported_info_types\":[8]",
            "\"supported_info_types\":[2]"),
            "an IPT read without matching ECU support evidence must be rejected.");
        Reject(Alter(source,"\"request_hex\":\"0906\"",
            "\"request_hex\":\"0904\""),"request/response correlation is mandatory.");
        Reject(Alter(source,"\"response_hex\":\"49060101234567\"",
            "\"response_hex\":\"49060101234568\""),
            "physical decoded values cannot be detached from original raw bytes.");
        Reject(Alter(source,"\"values\":[\"01234567\"]",
            "\"values\":[\"DEADBEEF\"]"),"reported calibration number must match raw payload.");
        Reject(Alter(source,"\"ecu_rx_can_id\":2024",
            "\"ecu_rx_can_id\":2025"),"altered physical pair cannot pass replay.");
        Reject(Alter(source,"\"physical_vehicle_verified\":false",
            "\"physical_vehicle_verified\":true"),"hardware qualification cannot be forged.");
        Reject(Alter(source,"\"source\":\"J2534_PHYSICAL_CAN_LINK\"",
            "\"source\":\"UNKNOWN\""),"unknown evidence source is rejected.");
        Reject(Alter(source,"\"request_hex\":\"0906\"",
            "\"request_hex\":\"0906\",\"request_hex\":\"0906\""),
            "duplicated JSON keys are rejected recursively.");
        Reject(Alter(source,"\"supported_info_types\":[6]",
            "\"supported_info_types\":[1]"),
            "data InfoType must be advertised by this physical ECU.");
        Reject(Alter(source,"\"page_base\":0","\"page_base\":-0"),
            "negative zero is not an unsigned page selector.");
        Reject(Alter(source,"\"page_count\":1","\"page_count\":1.0"),
            "decimal nested page count rejected before normalization.");
        Reject(Alter(source,"\"requested_baud\":500000","\"requested_baud\":5e5"),
            "exponent-form bitrate is not canonical evidence.");
        var allPage=ObdJ1979VehicleInfo.DecodeSupportedPage(request,[0x49,0,0xC4,0,0,0]);
        var allInventory=new ObdJ1979VehicleInfoDiscovery.Discovery([allPage],[1,2,6],
            [new ObdJ1979VehicleInfoDiscovery.Exchange(0,"0900","4900C4000000")]);
        var vin=ObdJ1979Mode09DataCli.Decode("0902","4902013147314641315258585230313233343536");
        var campaign=ObdJ1979Mode09PhysicalData.EncodeCampaign(new(allInventory,[vin,data]),scope,500000,"SIMULATED");
        var extracted=ObdJ1979Mode09PhysicalDataReview.ExtractCampaignType(campaign,6);
        using(var verified=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.Review(extracted)))
            Check(verified.RootElement.GetProperty("info_type").GetInt32()==6,"extraction replays selected source");
        foreach(var tamper in new[]{Alter(campaign,"\"observed_count\":2","\"observed_count\":1"),
            Alter(campaign,"\"unimplemented_info_types\":[1]","\"unimplemented_info_types\":[]"),
            Alter(campaign,"\"page_base\":0","\"page_base\":-0"),
            Alter(campaign,"\"observed_count\":2","\"observed_count\":2.0"),
            Alter(campaign,"1G1FA1RXXR0123456","2G1FA1RXXR0123456")}){
            var rejected=false;
            try{_=ObdJ1979Mode09PhysicalDataReview.ExtractCampaignType(tamper,6);}
            catch(InvalidDataException){rejected=true;}
            Check(rejected,"full campaign must replay before extraction");
        }
        var folder=Directory.CreateTempSubdirectory("j1979-mode09-data-proof-");
        try
        {
            var input=Path.Combine(folder.FullName,"physical.json");
            var output=Path.Combine(folder.FullName,"review.json");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(input,source);
            Check(ObdJ1979Mode09PhysicalDataReview.Run(
                [ObdJ1979Mode09PhysicalDataReview.Command,input,output])==0 &&
                File.Exists(output),
                "independent review can be persisted without hardware access.");
            Check(ObdJ1979Mode09PhysicalDataReview.Run(
                [ObdJ1979Mode09PhysicalDataReview.Command,input,output])==2,
                "reviewer refuses to replace an existing proof.");
        }
        finally{folder.Delete(recursive:true);}
        return checks;
    }
}
