using System.Security.Cryptography;
using System.Text;

namespace CamaroDiag.J2534Bridge;

// Read independently provisioned, owner-specific trust only. Never import
// credentials from a firmware package or accept a user-selected trust root.
internal sealed class WindowsFirmwareTrustStore
{
    private readonly string root;
    internal WindowsFirmwareTrustStore(string uid){
        if(string.IsNullOrWhiteSpace(uid))throw new IOException("Owner identity missing");
        var account=Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(uid))).ToLowerInvariant();
        root=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "CamaroDiag","firmware-trust",account);
    }
    private bool PrivateDirectory(){
        var dir=new DirectoryInfo(root);
        if(!dir.Exists)return false;
        for(DirectoryInfo? p=dir;p!=null;p=p.Parent)
            if((p.Attributes&FileAttributes.ReparsePoint)!=0)return false;
        return true;
    }
    private static bool IsBoard(string value)=>value.Length==32&&value.All(c=>c is >= '0' and <= '9' or >= 'a' and <= 'f')&&value.Any(c=>c!='0');
    internal string[] Boards(){
        if(!PrivateDirectory())return [];
        return Directory.EnumerateFiles(root,"*.key").Select(p=>Path.GetFileNameWithoutExtension(p))
            .Where(IsBoard).Take(128).Order(StringComparer.Ordinal).ToArray();
    }
    private byte[] Read(string name,int min,int max){
        if(!PrivateDirectory())throw new IOException("Independent firmware provisioning unavailable");
        string path=Path.Combine(root,name);
        if((File.GetAttributes(path)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
            throw new IOException("Invalid provisioning path");
        using var input=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read);
        if(input.Length<min||input.Length>max)throw new IOException("Invalid provisioning length");
        var bytes=new byte[(int)input.Length];input.ReadExactly(bytes);
        if(input.ReadByte()!=-1)throw new IOException("Provisioning changed");
        return bytes;
    }
    internal sealed class Trust(byte[] board,byte[] credential,RSA publisher,byte[] pin):IDisposable{
        internal byte[] Board{get;}=board;
        internal byte[] Credential{get;}=credential;
        internal RSA Publisher{get;}=publisher;
        internal byte[] Pin{get;}=pin;
        public void Dispose(){CryptographicOperations.ZeroMemory(Credential);Publisher.Dispose();}
    }
    internal Trust Load(string board){
        if(!IsBoard(board))throw new IOException("Invalid board identity");
        var pin=Read("publisher.sha256",32,32);
        var der=Read("publisher.der",1,2048);
        if(!pin.Any(b=>b!=0)||!CryptographicOperations.FixedTimeEquals(pin,SHA256.HashData(der)))
            throw new IOException("Independent publisher trust mismatch");
        var publisher=RSA.Create();
        byte[]? credential=null;
        try{
            publisher.ImportSubjectPublicKeyInfo(der,out int count);
            if(count!=der.Length||publisher.KeySize is <2048 or >4096)throw new IOException("Invalid publisher key");
            credential=Read(board+".key",32,32);
            if(!credential.Any(b=>b!=0))throw new IOException("Missing board credential");
            return new Trust(Convert.FromHexString(board),credential,publisher,pin);
        }catch{
            if(credential!=null)CryptographicOperations.ZeroMemory(credential);
            publisher.Dispose();throw;
        }
    }
}
