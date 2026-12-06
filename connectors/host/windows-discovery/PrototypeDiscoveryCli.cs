using System.IO.Ports;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiagConnectors.Windows;

/// <summary>
/// Native Windows counterpart of the Python-only prototype discovery CLI.
/// Enumeration is local and never opens a serial port. --binary is opt-in
/// and cannot be used with a single-command probe.
/// </summary>
internal static class PrototypeDiscoveryCli
{
    internal sealed record Options(bool Help, bool List, string? Port, string? Action, bool Binary);
    private static readonly Regex PortPattern = new(@"\ACOM[1-9][0-9]{0,3}\z",
        RegexOptions.IgnoreCase | RegexOptions.CultureInvariant | RegexOptions.Compiled);
    private static readonly string[] Actions = ["ping", "caps", "status", "verify"];

    internal static Options Parse(string[] args)
    {
        ArgumentNullException.ThrowIfNull(args);
        if (args is ["--help"] or ["-h"]) return new(true, false, null, null, false);
        bool list = false, binary = false;
        string? port = null, action = null;
        for (int i = 0; i < args.Length; ++i)
        {
            string arg = args[i];
            if (arg == "--list-ports")
            {
                if (list) throw new ArgumentException("Duplicate --list-ports");
                list = true;
            }
            else if (arg == "--binary")
            {
                if (binary) throw new ArgumentException("Duplicate --binary");
                binary = true;
            }
            else if (arg == "--port")
            {
                if (port is not null || ++i >= args.Length || !PortPattern.IsMatch(args[i]))
                    throw new ArgumentException("Explicit COM port required");
                port = args[i];
            }
            else if (Actions.Contains(arg, StringComparer.Ordinal))
            {
                if (action is not null) throw new ArgumentException("Only one discovery action allowed");
                action = arg;
            }
            else throw new ArgumentException("Unknown prototype discovery argument: " + arg);
        }

        if (list)
        {
            if (port is not null || action is not null || binary)
                throw new ArgumentException("--list-ports must not open or probe any port");
            return new(false, true, null, null, false);
        }

        // Preserve the old native --port COM5 invocation (binary verification).
        // New explicit commands match the former Python CLI.
        if (port is not null && action is null && !binary && args.Length == 2)
            return new(false, false, port, "verify", true);
        if (port is null || action is null || (binary && action != "verify"))
            throw new ArgumentException("Explicit --port COMx and ping/caps/status/verify required");
        return new(false, false, port, action, binary);
    }

    internal static string PortJson(string port)
    {
        if (!PortPattern.IsMatch(port)) throw new ArgumentException("Unexpected COM port name", nameof(port));
        // Windows SerialPort exposes no trusted PnP product description, VID
        // or PID here. Never invent a hardware identity from a bare port name.
        return JsonSerializer.Serialize(new
        {
            port,
            description = port,
            vid = (string?)null,
            pid = (string?)null,
            authenticated = false,
            ecu_access = false
        });
    }

    private static void Help()
    {
        Console.WriteLine("CamaroDiag Communicator - prototype discovery (no ECU access)");
        Console.WriteLine("  --list-ports");
        Console.WriteLine("  --port COM5 ping|caps|status|verify");
        Console.WriteLine("  --port COM5 verify --binary");
        Console.WriteLine("  --port COM5    (historical binary verification)");
        Console.WriteLine("Discovery does not authenticate hardware or enable CAN, memory or programming.");
    }

    internal static int Run(string[] args)
    {
        try
        {
            var options = Parse(args);
            if (options.Help) { Help(); return 0; }
            if (options.List)
            {
                foreach (var port in SerialPort.GetPortNames().Where(port => PortPattern.IsMatch(port))
                    .Distinct(StringComparer.OrdinalIgnoreCase)
                    .OrderBy(x => x, StringComparer.OrdinalIgnoreCase))
                    Console.WriteLine(PortJson(port));
                return 0;
            }

            if (!OperatingSystem.IsWindows())
                throw new PlatformNotSupportedException("Native COM discovery requires Windows");
            using var serial = new SerialPort(options.Port!, 115200, Parity.None, 8, StopBits.One)
            {
                Handshake = Handshake.None,
                DtrEnable = true,
                RtsEnable = false,
                ReadTimeout = 2000,
                WriteTimeout = 2000
            };
            serial.Open();
            if (options.Binary)
            {
                foreach (var line in new BinaryDiscovery(serial.BaseStream).Verify())
                    Console.WriteLine(line);
                Console.WriteLine("Binary prototype verified (not cryptographically authenticated)");
            }
            else
            {
                var session = new AsciiDiscovery(serial.BaseStream);
                if (options.Action == "verify")
                {
                    _ = session.Verify();
                    Console.WriteLine("Verified prototype mode: all capabilities disabled");
                }
                else Console.WriteLine(session.Execute(options.Action!.ToUpperInvariant()));
            }
            return 0;
        }
        catch (Exception e) when (e is ArgumentException or IOException or TimeoutException
            or UnauthorizedAccessException or InvalidOperationException or PlatformNotSupportedException)
        {
            Console.Error.WriteLine("CONNECTOR DISCOVERY ERROR: " + e.Message);
            return 2;
        }
    }
}
