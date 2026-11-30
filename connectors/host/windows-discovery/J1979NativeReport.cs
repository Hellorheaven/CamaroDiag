using System.Globalization;
using System.Text.Json;
using CamaroDiag.J2534Bridge;

namespace CamaroDiagConnectors.Windows;

internal static class J1979NativeReport
{
    internal static string VinMatch(J1979UsbCapture.Result result,string? expectedVin,bool cancelled=false)=>
        expectedVin is null?"NOT_REQUESTED":cancelled||!result.DeviceCredentialAuthenticated||
        !result.CaptureIntegrityVerified||result.ObservedVin is null?"UNVERIFIED":
        string.Equals(result.ObservedVin,expectedVin,StringComparison.Ordinal)?"MATCH":"MISMATCH";

    internal static string OfflineVinMatch(J1979UsbCapture.Result result,string? expectedVin)=>
        expectedVin is null?"NOT_REQUESTED":!result.CaptureIntegrityVerified||result.ObservedVin is null?"UNVERIFIED":
        string.Equals(result.ObservedVin,expectedVin,StringComparison.Ordinal)?"MATCH":"MISMATCH";

    internal static void Write(Stream output,J1979UsbCapture.Result result,string hostVersion,
        string vehicle,string ecu,string connector,uint tx,uint rx,bool extended,int budget,
        long durationMs,string rawCaptureName,bool cancelled=false,string? expectedVin=null)=>
        WriteReport(output,result,hostVersion,vehicle,ecu,connector,new(tx,rx,extended,budget),
            durationMs,rawCaptureName,cancelled,expectedVin,null);

    internal static void WriteOffline(Stream output,J1979UsbCapture.Result result,
        string vehicle,string ecu,string connector,string rawCaptureName,string digest,string? expectedVin)
    {
        if(result.DeviceCredentialAuthenticated||digest.Length!=64||digest.Any(c=>!(c is >= '0' and <= '9' or >= 'a' and <= 'f')))
            throw new ArgumentException("Offline result and lowercase SHA-256 required");
        WriteReport(output,result,"native-csharp",vehicle,ecu,connector,result.CaptureProfile,
            null,rawCaptureName,false,expectedVin,digest);
    }

    private static void WriteReport(Stream output,J1979UsbCapture.Result result,string hostVersion,
        string vehicle,string ecu,string connector,J1979UsbCapture.Profile? profile,
        long? durationMs,string rawCaptureName,bool cancelled,string? expectedVin,string? digest)
    {
        bool offline=digest is not null;
        var body=new{
            schema=offline?"camarodiag-functional-j1979-embedded-evidence-v1":"camarodiag-functional-j1979-native-usb-v1",protocol="SAE-J1979",
            source=offline?"OFFLINE_CAPTURE":"LIVE_USB_CU1",host_version=hostVersion,captured_at_utc=DateTimeOffset.UtcNow,
            duration_ms=durationMs,declared_vehicle=vehicle,declared_ecu=ecu,declared_connector=connector,
            request_can_id=profile?.Tx.ToString("X",CultureInfo.InvariantCulture),response_can_id=profile?.Rx.ToString("X",CultureInfo.InvariantCulture),
            extended=profile?.Extended,budget_ms=profile?.BudgetMs,device_credential_authenticated=!offline&&result.DeviceCredentialAuthenticated,
            frame_integrity_verified=result.FrameIntegrityVerified,capture_integrity_verified=result.CaptureIntegrityVerified&&!cancelled,
            evidence_authenticated=false,physical_vehicle_verified=false,hardware_provenance_verified=false,observed_vin=result.ObservedVin,cancelled,
            declared_vin=expectedVin,vin_match=offline?OfflineVinMatch(result,expectedVin):VinMatch(result,expectedVin,cancelled),
            steps=result.Steps.Select(s=>new{sequence=s.Sequence,request_hex=s.RequestHex,response_hex=s.ResponseHex,
                status=s.Status,duration_ms=s.DurationMs,dtc_codes=s.DtcCodes,
                negative_response_code=s.NegativeResponseCode,
                supported_page=s.InventoryPage is { } page?new{mode=page.Mode,@base=page.Base,
                    supported_ids=page.SupportedIds,has_next_page=page.HasNextPage}:null,
                freeze_trigger=s.FreezeFrameTrigger is { } trigger?new{present=trigger.Present,dtc=trigger.Dtc}:null,
                readiness=s.MonitorReadiness is { } ready?new{mil_on=ready.MilOn,confirmed_dtc_count=ready.ConfirmedDtcCount,
                    compression_ignition=ready.CompressionIgnition,byte_b=ready.ByteB,byte_c=ready.ByteC,byte_d=ready.ByteD,
                    supported_monitors=ready.SupportedMonitors}:null,
                vehicle_info=s.Identification is { } info?new{info_type=info.InfoType,values=info.Values}:null,
                monitor_records=s.MonitorRecords?.Select(m=>new{monitor_id=m.MonitorId,test_id=m.TestId,
                    unit_scaling_id=m.UnitScalingId,value_encoded=m.ValueEncoded,minimum_encoded=m.MinimumEncoded,maximum_encoded=m.MaximumEncoded}),
                measurement=s.PidMeasurement is { } value?new {
                    mode=value.Mode,pid=value.Pid,name=value.Name,number=value.Number,unit=value.Unit
                }:null}),
            scaled_monitor_records=result.Steps.SelectMany(s=>ObdJ1979Mode06.Project(s.RequestHex,s.ResponseHex,s.Status))
                .Select(ObdJ1979Mode06.Evidence),
            operating_context=ObdJ1979OperatingContext.Evidence(ObdJ1979OperatingContext.Project(
                 result.Steps.Select(s=>new ObdJ1979OperatingContext.Observation(s.RequestHex,s.ResponseHex,s.Status)))),
             contextual_measurements=ObdJ1979ScalingContext.Evidence(ObdJ1979ScalingContext.Project(
                result.Steps.Select(s=>new ObdJ1979ScalingContext.Observation(s.RequestHex,s.ResponseHex,s.Status)))),
            status_records=result.Steps.Select(s=>ObdJ1979Status.TryRecord(s.RequestHex,s.ResponseHex,s.Status))
                .OfType<ObdJ1979Status.Record>().Select(r=>new {request_hex=r.RequestHex,
                    states=r.States.Select(v=>new {pid=v.Pid,name=v.Name,raw_encoded=v.RawEncoded,state=v.State})}),
            multi_signal_records=result.Steps.Select(s=>ObdJ1979MultiSignal.TryRecord(s.RequestHex,s.ResponseHex,s.Status))
                .OfType<ObdJ1979MultiSignal.Record>().Select(ObdJ1979MultiSignal.Evidence),
            extended_vehicle_info=result.Steps.Select(s=>ObdJ1979ExtendedVehicleInfo.TryRaw(s.RequestHex,s.ResponseHex,s.Status))
                .OfType<ObdJ1979ExtendedVehicleInfo.Record>().Select(ObdJ1979ExtendedVehicleInfo.Evidence),
            service_observations=new[]{1,2,3,6,7,8,9,10}.Select(mode=>{
                string hex=mode.ToString("X2",CultureInfo.InvariantCulture);
                var rows=result.Steps.Where(s=>s.RequestHex.StartsWith(hex,StringComparison.Ordinal)).ToArray();
                return new {mode=hex,attempted=rows.Length,passed=rows.Count(s=>s.Status=="PASSED"),
                    raw=rows.Count(s=>s.Status=="RAW"),negative=rows.Count(s=>s.Status=="NEGATIVE"),
                    timeout=rows.Count(s=>s.Status=="TIMEOUT"),failed=rows.Count(s=>s.Status=="FAILED")};
            }),
            summary=result.Summary is { } summary?new{
                end=summary.End,steps=summary.Steps,
                counts=new[]{"PASSED","RAW","NEGATIVE","TIMEOUT","FAILED"}.ToDictionary(
                    state=>state,state=>result.Steps.Count(step=>step.Status==state),StringComparer.Ordinal),
                transport_observed=(summary.Flags&1)!=0,pid_inventory_complete=(summary.Flags&2)!=0,
                freeze_trigger_observed=(summary.Flags&4)!=0,freeze_frame_present=(summary.Flags&8)!=0,
                freeze_inventory_complete=(summary.Flags&16)!=0,monitor_inventory_complete=(summary.Flags&32)!=0,
                control_inventory_complete=(summary.Flags&64)!=0,identity_inventory_complete=(summary.Flags&128)!=0
            }:null,
            records=result.Records,raw_capture_name=rawCaptureName,error=result.Error
        };
        var options=new JsonSerializerOptions{WriteIndented=true};
        if(!offline){JsonSerializer.Serialize(output,body,options);return;}
        using var writer=new Utf8JsonWriter(output,new JsonWriterOptions{Indented=true});
        writer.WriteStartObject();
        foreach(var property in JsonSerializer.SerializeToElement(body).EnumerateObject())property.WriteTo(writer);
        writer.WriteString("capture_sha256",digest);
        writer.WriteString("inspected_at_utc",DateTimeOffset.UtcNow);
        writer.WriteBoolean("permits_programming",false);
        writer.WriteEndObject();writer.Flush();
    }
}
