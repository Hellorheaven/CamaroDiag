using System.Security.Cryptography;

namespace CamaroDiagConnectors.Windows;

// This ledger protects repeated admission on the same trusted host. The
// directory must be private to the current application account, not shared
// or synchronized. Deleting the ledger is not an authorized recovery path.
internal sealed class Esp32FirstInstallNonceLedger(string directory)
{
    internal bool Consume(byte[] nonce){
        if(nonce.Length!=32||nonce.All(b=>b==0))return false;
        var bytes=nonce.ToArray();
        var name=Convert.ToHexString(bytes).ToLowerInvariant()+".used";
        try{
            var root=new DirectoryInfo(Path.GetFullPath(directory));
            if(!root.Exists||(root.Attributes&FileAttributes.ReparsePoint)!=0)return false;
            // Reject reparse points anywhere along the path, not just the leaf.
            for(DirectoryInfo? parent=root;parent!=null;parent=parent.Parent)
                if((parent.Attributes&FileAttributes.ReparsePoint)!=0)return false;
            string target=Path.Combine(root.FullName,name);
            using(var file=new FileStream(target,FileMode.CreateNew,FileAccess.ReadWrite,
                FileShare.None,4096,FileOptions.WriteThrough)){
                file.Write(bytes);file.Flush(true);
                if(file.Length!=32)return false;
                file.Position=0;
                var readback=new byte[32];file.ReadExactly(readback);
                if(!CryptographicOperations.FixedTimeEquals(bytes,readback))return false;
            }
            // A write-through file and exclusive create provide persistent
            // local replay evidence. Windows directory metadata power-loss
            // qualification and a trusted central nonce authority are separate.
            return true;
        }catch(IOException){return false;}
        catch(UnauthorizedAccessException){return false;}
        catch(System.Security.SecurityException){return false;}
        catch(ArgumentException){return false;}
    }
}
