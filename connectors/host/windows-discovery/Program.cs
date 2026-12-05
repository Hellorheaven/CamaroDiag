using System.IO.Ports;
using System.Text.RegularExpressions;
using CamaroDiagConnectors.Windows;

if (args is ["--self-test"])
    return SelfTests.Run();

if (J1979UsbCli.IsExportCommand(args))
    return J1979UsbCli.Export(args);

if ((args.Contains(J1979MaintenanceUsbCli.Command,StringComparer.OrdinalIgnoreCase)||args.Contains(J1979MaintenanceUsbCli.ArchiveCommand,StringComparer.OrdinalIgnoreCase)))
    return J1979MaintenanceUsbCli.Run(args);
if (args.Contains(J1979MaintenanceJournal.Command,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979MaintenanceJournal.PrefixCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979MaintenanceJournal.VerifyCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979MaintenanceJournal.VerifyPrefixCommand,StringComparer.OrdinalIgnoreCase))

    return J1979MaintenanceJournal.Run(args);

if (args.Contains(J1979LiveNativeCli.CaptureCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.InspectCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.CsvCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.RawCsvCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.VerifyRawCsvCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.ScalarCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.ScalarCsvCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.VerifyScalarCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.VerifyScalarCsvCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.CompareScalarCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.VerifyComparisonCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.PortableCompleteCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.VerifyPortableCompleteCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.PortablePrefixCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.VerifyPortablePrefixCommand,StringComparer.OrdinalIgnoreCase) ||
    args.Contains(J1979LiveNativeCli.PrefixCommand,StringComparer.OrdinalIgnoreCase))
    return J1979LiveNativeCli.Run(args);
if (args.Length>0 && J1979FreezeNativeCli.IsCommand(args[0]))
    return J1979FreezeNativeCli.Run(args);

if (args.Length>0 && args[0]=="--j1979-usb")
    return J1979UsbCli.Run(args[1..]);

return PrototypeDiscoveryCli.Run(args);
