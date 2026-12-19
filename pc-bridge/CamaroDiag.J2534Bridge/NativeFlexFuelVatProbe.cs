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
        IdentitySnapshot? before, IdentitySnapshot? after, NativeE39CalibrationRead.Observation[]? memoryObservations = null,
        bool bootPartTransportAvailable=false,NativeE39BootPartRead.Observation? bootPartBefore=null,
        NativeE39BootPartRead.Observation? bootPartAfter=null)
    {
        public string schema => "camarodiag-flexfuel-vat-physical-read-v1";
        public bool memoryTransportAvailable => memoryObservations is not null;
        public bool bootPartStable => completed && bootPartBefore?.status=="POSITIVE" && bootPartBefore==bootPartAfter;
        public bool? bootPartMatchesReference => bootPartStable ? bootPartBefore?.partNumber==NativeE39BootPartRead.ReferencePart : null;
        public bool bootPartChanged => bootPartBefore is not null && bootPartAfter is not null &&
            (bootPartBefore.status is "POSITIVE" or "NEGATIVE") &&
            (bootPartAfter.status is "POSITIVE" or "NEGATIVE") && bootPartBefore!=bootPartAfter;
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
        Func<byte[],byte[]> exchange, Func<byte[],byte[]>? memoryExchange = null,Func<byte[]>? bootPartExchange=null)
    {
        if (!Regex.IsMatch(expectedVin, "^[A-HJ-NPR-Z0-9]{17}$", RegexOptions.CultureInvariant))
            throw new ArgumentException("Expected VIN must be exact.");
        var rows = new List<Observation>();
        var memory = memoryExchange is null ? null : new List<NativeE39CalibrationRead.Observation>();
        IdentitySnapshot? before = null, after = null;
        NativeE39BootPartRead.Observation? bootBefore=null,bootAfter=null;
        Report Stop(string reason) => new(false, reason, rows.ToArray(),before,after,memory?.ToArray(),
            bootPartExchange is not null,bootBefore,bootAfter);
        NativeE39BootPartRead.Observation ReadBoot()
        {
            try { return NativeE39BootPartRead.Classify(bootPartExchange!()); }
            catch(TimeoutException){return new("TIMEOUT");}
            catch(IOException){return new("TRANSPORT_ERROR");}
            catch(UnauthorizedAccessException){return new("IDENTITY_OR_SCOPE_CHANGED");}
        }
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
        if(bootPartExchange is not null)
        {
            bootBefore=ReadBoot();
            if(bootBefore.status is not ("POSITIVE" or "NEGATIVE"))return Stop(bootBefore.status);
        }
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
        if(memoryExchange is not null && memory is not null)
            foreach(var field in NativeE39CalibrationRead.Fields)
            {
                NativeE39CalibrationRead.Observation row;
                try { row=NativeE39CalibrationRead.Classify(field,memoryExchange(NativeE39CalibrationRead.Request(field))); }
                catch(TimeoutException) { row=new(field,"TIMEOUT"); }
                catch(IOException) { row=new(field,"TRANSPORT_ERROR"); }
                catch(UnauthorizedAccessException) { row=new(field,"IDENTITY_OR_SCOPE_CHANGED"); }
                memory.Add(row);
                if(row.status is not ("POSITIVE" or "NEGATIVE")) return Stop(row.status);
            }
        if(bootPartExchange is not null)
        {
            bootAfter=ReadBoot();
            if(bootAfter.status is not ("POSITIVE" or "NEGATIVE"))return Stop(bootAfter.status);
            if(bootBefore!=bootAfter)return Stop("BOOT_PART_CHANGED");
        }
        try { after=ReadStable(); }
        catch(InvalidDataException e) { return Stop(e.Message=="VIN_MISMATCH"?"VIN_MISMATCH":"IDENTITY_INVALID"); }
        catch(TimeoutException) { return Stop("TIMEOUT"); }
        catch(IOException) { return Stop("IDENTITY_UNAVAILABLE"); }
        if (before != after) return Stop("IDENTITY_CHANGED");
        return new(true,null,rows.ToArray(),before,after,memory?.ToArray(),bootPartExchange is not null,bootBefore,bootAfter);
    }

    internal static void SelfTest()
    {
        SelfTestMemory();
        SelfTestBootPart();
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

    internal static void SelfTestMemory()
    {
        const string vin="1G1FA1RXXR0123456";
        for(int mode=0;mode<4;mode++)
        {
            int calls=0;
            var result=Acquire(vin,()=>new NativeGmlanIdentification.Identity(vin,
                mode==3?ReferenceOs+1:ReferenceOs,0xC1,true,"synthetic"),q=>[0x7F,0x22,0x31],q=>{
                var field=NativeE39CalibrationRead.Fields[calls++];
                if(!NativeE39CalibrationRead.Allows(q)||!q.SequenceEqual(NativeE39CalibrationRead.Request(field)))
                    throw new InvalidOperationException("Wrong E39 memory request.");
                if(mode==1)return [0x7F,0x23,0x78];
                var echo=q.Skip(1).Take(4).ToArray();
                if(mode==2)echo[3]^=1;
                return new byte[]{0x63}.Concat(echo).Concat(Enumerable.Repeat((byte)255,field.width)).ToArray();
            });
            if(!result.memoryTransportAvailable || result.completed!=(mode==0) ||
                calls!=(mode==0?7:mode==3?0:1) || result.permitsWriting || result.parameterSemanticsVerified ||
                (mode==0 && result.memoryObservations!.Last().unsignedRaw!=uint.MaxValue))
                throw new InvalidOperationException("E39 memory qualification fixture failed.");
        }
    }

    internal static void SelfTestBootPart()
    {
        const string vin="1G1FA1RXXR0123456";
        if(!NativeE39BootPartRead.Allows([0x1A,0xC0])||NativeE39BootPartRead.Allows([0x1A,0xC1])||
            NativeE39BootPartRead.Allows([0x1A,0xC0,0])||NativeE39BootPartRead.Classify([0x5A,0xC0,0,0,0,0]).status!="MALFORMED"||
            NativeE39BootPartRead.Classify([0x5A,0xC0,255,255,255,255]).status!="MALFORMED")
            throw new InvalidOperationException("E39 boot part envelope fixture failed.");
        using(var allowed=JsonDocument.Parse("""{"token":"x","op":"observeE39BootPartRead","timeoutMs":5000,"expectedVin":"1G1FA1RXXR0123456"}"""))
        using(var denied=JsonDocument.Parse("""{"token":"x","op":"observeE39BootPartRead","timeoutMs":5000,"expectedVin":"1G1FA1RXXR0123456","payloadHex":"34"}"""))
            if(!BridgeServer.HasCanonicalRequestShape(allowed.RootElement)||BridgeServer.HasCanonicalRequestShape(denied.RootElement))
                throw new InvalidOperationException("E39 boot part protocol scope fixture failed.");
        for(int mode=0;mode<7;++mode)
        {
            int calls=0,vatReads=0;
            var result=Acquire(vin,()=>new NativeGmlanIdentification.Identity(vin,
                mode==6?ReferenceOs+1:ReferenceOs,0xC1,true,"synthetic"),q=>{++vatReads;return [0x7F,0x22,0x31];},
                bootPartExchange:()=>{
                    ++calls;
                    if(mode==2)return [0x7F,0x1A,0x31];
                    if(mode==3)return [0x7F,0x1A,0x78];
                    if(mode==4)return [0x5A,0xC1,0,0xC0,0xC0,0xDE];
                    return [0x5A,0xC0,0,0xC0,0xC0,(byte)(mode==1||(mode==5&&calls==2)?0xDF:0xDE)];
                });
            string? expected=mode switch {0 or 1 or 2=>null,3=>"PENDING",4=>"MALFORMED",5=>"BOOT_PART_CHANGED",_=>"OTHER_OS"};
            if(result.stopReason!=expected||result.completed!=(expected is null)||!result.bootPartTransportAvailable||
                result.bootPartChanged!=(mode==5) ||
                result.bootPartStable!=(mode==0||mode==1)||
                result.bootPartMatchesReference!=(mode==0?(bool?)true:mode==1?(bool?)false:null)||
                calls!=(mode==6?0:mode is 3 or 4?1:2)||vatReads!=(mode is 3 or 4 or 6?0:2)||
                result.permitsWriting)
                throw new InvalidOperationException("E39 boot part qualification fixture failed.");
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
            },request=>device.ObserveE39CalibrationRead(request,expectedVin,5000,cancel),
                ()=>device.ObserveE39BootPartRead(expectedVin,5000,cancel));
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
            Console.Error.Write("Stationary vehicle, selected physical ECM channel, read-only boot part, VAT and E39 reference windows? Type yes: ");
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
