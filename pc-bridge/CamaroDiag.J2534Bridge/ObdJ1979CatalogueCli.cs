using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Pure file processing: dispatch before any driver or vehicle command.</summary>
internal static class ObdJ1979CatalogueCli
{
    internal const string Command="--j1979-project-catalogue";
    internal const string VerifyCommand="--j1979-verify-catalogue";
    internal const string CsvCommand="--j1979-export-catalogue-csv";
    internal const string VerifyCsvCommand="--j1979-verify-catalogue-csv";
    internal sealed record Options(string Catalogue,string Reference,string Pin,string Report,string Vin,string Output,string? Projection=null,bool Csv=false);
    internal static Options Parse(string[] args)
    {
        string command=args.FirstOrDefault()?.ToLowerInvariant()??"";
        bool verify=command is VerifyCommand or VerifyCsvCommand;
        bool csv=command is CsvCommand or VerifyCsvCommand;
        if(args.Length!=(verify?15:13)||(!verify&&!csv&&command!=Command))
            throw new ArgumentException("Expected catalogue projection or verification command with exact named options.");
        var fields=new Dictionary<string,string>(StringComparer.Ordinal);
        for(int i=1;i<args.Length;i+=2)
        {
            var key=args[i];var value=args[i+1];
            if((key is not ("--catalogue" or "--reference" or "--reference-sha256" or "--report" or "--vin" or "--output")&&
                !(verify&&key=="--projection"))||
                string.IsNullOrWhiteSpace(value)||value.StartsWith("--",StringComparison.Ordinal)||!fields.TryAdd(key,value))
                throw new ArgumentException("Unknown, missing or repeated catalogue option.");
        }
        var result=new Options(fields["--catalogue"],fields["--reference"],fields["--reference-sha256"],
            fields["--report"],fields["--vin"],fields["--output"],verify?fields["--projection"]:null,csv);
        ObdJ1979DocumentedCatalogue.Digest(result.Pin);
        var paths=new[]{result.Catalogue,result.Reference,result.Report,result.Output,result.Projection}
            .OfType<string>().Select(Path.GetFullPath).ToArray();
        if(paths.Distinct(StringComparer.OrdinalIgnoreCase).Count()!=paths.Length)
            throw new ArgumentException("Use distinct input and new output paths.");
        return result;
    }
    internal static int Run(string[] args)
    {
        try
        {
            var options=Parse(args);
            var result=options.Projection is null?
                ObdJ1979CatalogueProjection.PublishFiles(options.Catalogue,options.Reference,options.Pin,
                    options.Report,options.Vin,options.Output,csv:options.Csv):
                ObdJ1979CatalogueProjection.VerifyFiles(options.Catalogue,options.Reference,options.Pin,
                    options.Report,options.Vin,options.Projection,options.Output,csv:options.Csv);
            Console.WriteLine(JsonSerializer.Serialize(new {
                output=options.Output,schema=result["schema"],
                source_application_replay_verified=result.GetValueOrDefault("source_application_replay_verified",false),
                source_replay_verified=result["source_replay_verified"],
                native_capture_replayed=result.GetValueOrDefault("native_capture_replayed",false),
                normative_compliance_verified=false,physical_vehicle_verified=false
            }));
            return 0;
        }
        catch(Exception e) when(e is ArgumentException or IOException or InvalidDataException or UnauthorizedAccessException or JsonException or
            FormatException or KeyNotFoundException or InvalidOperationException or OverflowException)
        {
            Console.Error.WriteLine("J1979 catalogue: "+e.Message);return 6;
        }
    }
}
