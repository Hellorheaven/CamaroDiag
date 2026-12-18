using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Local physical candidate acquisition only. No raw console or programming path.</summary>
internal static class NativeFlexFuelVatProbe
{
    internal const string Command = "--probe-flexfuel-vat";
    internal const uint ReferenceOs = 12648907;
    internal sealed record Observation(string requestHex, string status, string? responseHex, int transportResult=0)
    {
        public string referenceTableEvidence => requestHex switch {
            "2220A3" => "STATIC_12648907_ONE_BYTE",
            "224D04" => "NOT_LISTED_IN_STATIC_12648907_TABLE",
            _ => "UNKNOWN"
        };
    }
    internal sealed record IdentitySnapshot(string vin, uint osid, byte did);
    internal sealed record Report(bool completed, string? stopReason, Observation[] observations,
        IdentitySnapshot? before, IdentitySnapshot? after)
    {
        public string schema => "camarodiag-flexfuel-vat-physical-read-v1";
        public bool readOnly => true;
        public bool parameterSemanticsVerified => false;
        public bool permitsWriting => false;
        public int txCanId => 0x7E0;
        public int rxCanId => 0x7E8;
        public int protocolNumber => 33;
    }

    internal static bool Allows(byte[] request) => request.Length == 3 && request[0] == 0x22 &&
        ((request[1] == 0x20 && request[2] == 0xA3) || (request[1] == 0x4D && request[2] == 0x04));

    internal static Report Acquire(string expectedVin, Func<NativeGmlanIdentification.Identity> identity,
        Func<byte[],byte[]> exchange)
    {
        if (!Regex.IsMatch(expectedVin, "^[A-HJ-NPR-Z0-9]{17}$", RegexOptions.CultureInvariant))
            throw new ArgumentException("Expected VIN must be exact.");
        var rows = new List<Observation>();
        IdentitySnapshot? before = null, after = null;
        Report Stop(string reason) => new(false, reason, rows.ToArray(),before,after);
        IdentitySnapshot Snapshot(NativeGmlanIdentification.Identity i) =>
            new(i.Vin,i.OperatingSystemId,i.OsDid);
        IdentitySnapshot ReadStable()
        {
            var a=identity();
            if (!a.PhysicalRead || a.Vin!=expectedVin) throw new InvalidDataException("VIN_MISMATCH");
            var b=identity();
            if (!b.PhysicalRead || b.Vin!=expectedVin) throw new InvalidDataException("VIN_MISMATCH");
            return Snapshot(NativeGmlanBenchProbe.RequireStableIdentity(a,b));
        }
        try { before=ReadStable(); }
        catch(InvalidDataException e) { return Stop(e.Message=="VIN_MISMATCH"?"VIN_MISMATCH":"IDENTITY_INVALID"); }
        catch(TimeoutException) { return Stop("TIMEOUT"); }
        catch(IOException) { return Stop("IDENTITY_UNAVAILABLE"); }
        if (before.osid != ReferenceOs) return Stop("OTHER_OS");
        foreach (byte[] request in new byte[][] { [0x22,0x20,0xA3], [0x22,0x4D,0x04] })
        {
            byte[] response;
            try { response = exchange(request); }
            catch (TimeoutException) {
                rows.Add(new(Convert.ToHexString(request),"TIMEOUT",null,1)); return Stop("TIMEOUT");
            }
            catch (IOException) {
                rows.Add(new(Convert.ToHexString(request),"TRANSPORT_ERROR",null,-1)); return Stop("TRANSPORT_ERROR");
            }
            var status = response.Length == 3 && response[0] == 0x7F && response[1] == 0x22 && response[2] != 0
                ? (response[2] == 0x78 ? "PENDING" : "NEGATIVE")
                : response.Length is >=4 and <=67 && (request[1]!=0x20 || response.Length==4) &&
                    response[0] == 0x62 &&
                    response[1] == request[1] && response[2] == request[2] ? "POSITIVE" : "MALFORMED";
            rows.Add(new(Convert.ToHexString(request),status,
                status == "MALFORMED" ? null : Convert.ToHexString(response)));
            if (status is not ("POSITIVE" or "NEGATIVE")) return Stop(status);
        }
        try { after=ReadStable(); }
        catch(InvalidDataException e) { return Stop(e.Message=="VIN_MISMATCH"?"VIN_MISMATCH":"IDENTITY_INVALID"); }
        catch(TimeoutException) { return Stop("TIMEOUT"); }
        catch(IOException) { return Stop("IDENTITY_UNAVAILABLE"); }
        if (before != after) return Stop("IDENTITY_CHANGED");
        return new(true,null,rows.ToArray(),before,after);
    }

    internal static void SelfTest()
    {
        const string vin = "1G1FA1RXXR0123456";
        if (!Allows([0x22,0x20,0xA3]) || !Allows([0x22,0x4D,0x04]) ||
            Allows([0x2E,0x20,0xA3,1]) || Allows([0x22,0x20,0xA4]))
            throw new InvalidOperationException("FlexFuel candidate request scope fixture failed.");
        for (int mode=0;mode<6;mode++)
        {
            int identities=0, reads=0;
            var result=Acquire(vin,() => {
                ++identities;
                return new NativeGmlanIdentification.Identity(
                    mode==4 && identities>2 ? "1G1FA1RXXR0123457" : vin,
                    mode==1 ? ReferenceOs+1 : ReferenceOs,0xC1,true,"synthetic");
            }, request => {
                if (!Allows(request)) throw new InvalidOperationException("Out-of-scope request");
                ++reads;
                return reads==2 ? [0x7F,0x22,0x31] :
                    mode==2 ? [0x7F,0x22,0x78] :
                    mode==5 ? [0x62,0x20,0xA3,90,0] :
                    mode==3 ? [0x62,0x20,0xA4,90] : [0x62,0x20,0xA3,90];
            });
            string? expected=mode switch {0=>null,1=>"OTHER_OS",2=>"PENDING",3 or 5=>"MALFORMED",_=>"VIN_MISMATCH"};
            if (result.completed!=(mode==0) || result.stopReason!=expected ||
                reads!=(mode==1?0:mode is 2 or 3 or 5?1:2) || result.permitsWriting || result.parameterSemanticsVerified)
                throw new InvalidOperationException("FlexFuel candidate read fixture failed.");
        }
    }

    internal static Report ReadPhysical(J2534Adapter adapter,string expectedVin,CancellationToken cancel=default)
    {
        cancel.ThrowIfCancellationRequested();
        if(!Regex.IsMatch(expectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z",RegexOptions.CultureInvariant))
            throw new ArgumentException("Expected VIN must be exact.");
        using var device=new J2534Device(adapter);
        device.Open(0x7E0,0x7E8,false,33);
        Report report;
        try
        {
            report=Acquire(expectedVin,()=>{
                cancel.ThrowIfCancellationRequested();
                return device.ReadFreshGmlanIdentityForFlexFuel(cancel);
            },request=>{
                cancel.ThrowIfCancellationRequested();
                return device.ObserveFlexFuelVatCandidate(request);
            });
        }
        finally { device.CloseChecked(); }
        cancel.ThrowIfCancellationRequested();
        return report;
    }

    internal static int Run(string[] args)
    {
        try
        {
            // Reuse existing adapter parser without widening the supported CAN scope.
            if (args.Length != 11 || !args[0].Equals(Command,StringComparison.OrdinalIgnoreCase))
                throw new ArgumentException("Usage: --probe-flexfuel-vat --adapter-index N --request-can-id 7E0 --response-can-id 7E8 --protocol 33 --vin VIN");
            var list = new List<string> { NativeGmlanBenchProbe.Command };
            string? vin = null;
            for (int i=1;i<args.Length;i+=2)
            {
                if (args[i]=="--vin")
                {
                    if (vin is not null) throw new ArgumentException("Repeated VIN.");
                    vin=args[i+1];
                }
                else { list.Add(args[i]);list.Add(args[i+1]); }
            }
            if (vin is null || !Regex.IsMatch(vin,"^[A-HJ-NPR-Z0-9]{17}$",RegexOptions.CultureInvariant))
                throw new ArgumentException("Expected VIN must be exact.");
            var options=NativeGmlanBenchProbe.Parse(list.ToArray());
            if (options.RequestCanId!=0x7E0 || options.ResponseCanId!=0x7E8 || options.ProtocolNumber!=33)
                throw new ArgumentException("The selected physical ECM pair and profile must be 7E0/7E8/33.");
            if (Console.IsInputRedirected) throw new UnauthorizedAccessException("Interactive local operator approval required.");
            var adapters=J2534Registry.Discover();
            if (options.AdapterIndex>=adapters.Count) throw new ArgumentException("Selected adapter not installed.");
            Console.Error.Write("Stationary vehicle, selected physical ECM channel and read-only candidates? Type yes: ");
            if (Console.ReadLine()!="yes") return 2;
            var report=ReadPhysical(adapters[options.AdapterIndex],vin);
            Console.WriteLine(JsonSerializer.Serialize(report,new JsonSerializerOptions {
                PropertyNamingPolicy=JsonNamingPolicy.SnakeCaseLower
            }));
            return report.completed?0:2;
        }
        catch (Exception e) when (e is IOException or InvalidDataException or ArgumentException or UnauthorizedAccessException or
            InvalidOperationException or TimeoutException or System.Runtime.InteropServices.ExternalException or
            DllNotFoundException or BadImageFormatException or EntryPointNotFoundException)
        {
            Console.Error.WriteLine("FlexFuel VAT read failed: "+e.Message);
            return 2;
        }
    }
}
