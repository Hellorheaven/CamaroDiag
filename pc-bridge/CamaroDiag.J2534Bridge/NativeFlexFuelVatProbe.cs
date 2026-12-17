using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Local physical candidate acquisition only. No raw console or programming path.</summary>
internal static class NativeFlexFuelVatProbe
{
    internal const string Command = "--probe-flexfuel-vat";
    internal const uint ReferenceOs = 12648907;
    internal sealed record Observation(string requestHex, string status, string? responseHex);
    internal sealed record Report(bool completed, string? stopReason, Observation[] observations)
    {
        public string schema => "camarodiag-flexfuel-vat-physical-read-v1";
        public bool readOnly => true;
        public bool parameterSemanticsVerified => false;
        public bool permitsWriting => false;
    }

    internal static bool Allows(byte[] request) => request.Length == 3 && request[0] == 0x22 &&
        ((request[1] == 0x20 && request[2] == 0xA3) || (request[1] == 0x4D && request[2] == 0x04));

    internal static Report Acquire(string expectedVin, Func<NativeGmlanIdentification.Identity> identity,
        Func<byte[],byte[]> exchange)
    {
        if (!Regex.IsMatch(expectedVin, "^[A-HJ-NPR-Z0-9]{17}$", RegexOptions.CultureInvariant))
            throw new ArgumentException("Expected VIN must be exact.");
        var rows = new List<Observation>();
        Report Stop(string reason) => new(false, reason, rows.ToArray());
        var before = NativeGmlanBenchProbe.RequireStableIdentity(identity(), identity());
        if (before.Vin != expectedVin) return Stop("VIN_MISMATCH");
        if (before.OperatingSystemId != ReferenceOs) return Stop("OTHER_OS");
        foreach (byte[] request in new byte[][] { [0x22,0x20,0xA3], [0x22,0x4D,0x04] })
        {
            byte[] response;
            try { response = exchange(request); }
            catch (TimeoutException) { return Stop("TIMEOUT"); }
            catch (IOException) { return Stop("TRANSPORT_ERROR"); }
            var status = response.Length == 3 && response[0] == 0x7F && response[1] == 0x22 && response[2] != 0
                ? (response[2] == 0x78 ? "PENDING" : "NEGATIVE")
                : response.Length is >=4 and <=67 && response[0] == 0x62 &&
                    response[1] == request[1] && response[2] == request[2] ? "POSITIVE" : "MALFORMED";
            rows.Add(new(Convert.ToHexString(request),status,
                status == "MALFORMED" ? null : Convert.ToHexString(response)));
            if (status is not ("POSITIVE" or "NEGATIVE")) return Stop(status);
        }
        var after = NativeGmlanBenchProbe.RequireStableIdentity(identity(),identity());
        if (before.Vin != after.Vin || before.OperatingSystemId != after.OperatingSystemId ||
            before.OsDid != after.OsDid) return Stop("IDENTITY_CHANGED");
        return new(true,null,rows.ToArray());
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
            using var device=new J2534Device(adapters[options.AdapterIndex]);
            device.Open(options.RequestCanId,options.ResponseCanId,options.Can29Bit,options.ProtocolNumber);
            var report=Acquire(vin,device.ReadFreshGmlanIdentityForFlexFuel,
                request=>device.ObserveFlexFuelVatCandidate(request));
            device.CloseChecked();
            Console.WriteLine(JsonSerializer.Serialize(report));
            return report.completed?0:2;
        }
        catch (Exception e) when (e is IOException or ArgumentException or UnauthorizedAccessException or
            InvalidOperationException or TimeoutException or System.Runtime.InteropServices.ExternalException or
            DllNotFoundException or BadImageFormatException or EntryPointNotFoundException)
        {
            Console.Error.WriteLine("FlexFuel VAT read failed: "+e.Message);
            return 2;
        }
    }
}
