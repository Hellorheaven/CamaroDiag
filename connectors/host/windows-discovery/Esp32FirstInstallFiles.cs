namespace CamaroDiagConnectors.Windows;
internal static class Esp32FirstInstallFiles
{
    private static readonly string[] Names=["bootloader.bin","partitions.bin","boot_app0.bin","firmware.bin"];
    private static readonly int[] Offsets=[0,0x8000,0xe000,0x10000];
    private static readonly int[] Limits=[0x8000,0x1000,0x2000,Esp32FirmwareIntegrity.MaxImageBytes];
    internal sealed record Bundle(int Capacity,IReadOnlyList<Esp32FirstInstallRom.IntegrityImage> Images);
    internal static Bundle Load(string directory){
        var images=new List<Esp32FirstInstallRom.IntegrityImage>(4);
        for(int i=0;i<Names.Length;i++){
            string name=Names[i];
            byte[] bytes=Esp32FirmwareIntegrity.ReadBounded(File.OpenRead(Path.Combine(directory,name)),Limits[i]);
            byte[] digest=Esp32FirmwareIntegrity.Checksum(
                System.Text.Encoding.ASCII.GetString(Esp32FirmwareIntegrity.ReadBounded(
                    File.OpenRead(Path.Combine(directory,name+".sha256")),4096)),name);
            images.Add(new(new Esp32FirstInstallPolicy.Segment(Offsets[i],bytes),digest));
        }
        var boot=images[0].Segment.Data;
        if(boot.Length<24)throw new IOException("Invalid bootloader header");
        int code=boot[3]>>4;
        if(code is <2 or >4)throw new IOException("Unsupported ESP32-S3 flash size");
        int capacity=1<<(20+code);
        Esp32FirstInstallPolicy.ImageLayout(capacity,images.Select(i=>i.Segment).ToArray());
        return new Bundle(capacity,images);
    }
}
