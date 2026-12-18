using System.Security.Cryptography;

namespace CamaroDiag.J2534Bridge;

internal static class KnowledgeNativeSelfTests
{
    internal static void Run()
    {
        void Check(bool valid) { if (!valid) throw new InvalidOperationException("Native Knowledge self-test failed."); }
        const string wrap = "ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";
        const string envelope = "QEFCQ0RFRkdISUpLwlW/glRzwwxaO1ojiUdffQOfj5DhVbHJdueOG3z30R2UUK388oDUi61Tbp3Z2TqR";
        string id = new('a', 32);
        byte[] key = KnowledgeBuildKey.Open(id, id, wrap, envelope);
        try { Check(key.SequenceEqual(Enumerable.Range(0, 32).Select(x => (byte)x))); }
        finally { CryptographicOperations.ZeroMemory(key); }
        bool refused = false;
        try { _ = KnowledgeBuildKey.Open(new string('b', 32), id, wrap, envelope); }
        catch (InvalidDataException) { refused = true; }
        Check(refused);
        refused = false;
        try { _ = KnowledgeBuildKey.Open(id, id, wrap, envelope[..^1] + "A"); }
        catch (CryptographicException) { refused = true; }
        Check(refused);
        var comparison = KnowledgeNativeComparison.Compare([0,1,2,3,4,5], [0,9,8,3,7,5,6]);
        Check(comparison.Changed == 3 && comparison.ChangedRanges == 2 &&
            comparison.Compared == 6 && comparison.ReferenceOnly == 0 &&
            comparison.CandidateOnly == 1 && !comparison.Equal);
        Check(KnowledgeNativeComparison.Compare([1,2], [1,2]).Equal);
        Check(!KnowledgeNativeComparison.Compare([1,2], [1]).Equal);
        Check(KnowledgeNativeComparison.Run(["--knowledge-compare","--write","test"]) == 2);
        // Exactly the same synthetic package is tested by the native Linux codec.
        byte[] fixtureKey = Enumerable.Range(0, 32).Select(x => (byte)x).ToArray();
        byte[] fixtureArtifact = Convert.FromBase64String("b7f55uW1jxmNQ9KapnnfABYJeQNjHwDHUXWkeKLDQpJO/gn4KKLe49AgI2LrS1PsL+MnvPUSZjjVdniJ7MxMpOcotH9b62rIW0gYl2eM3jIoitMIkxUmfIxFSjYH9KT3Z2Y=");
        var fixtureHead = new KnowledgeNativeRelease.Head(1,1,id,"",
            "67cd021021e0bf520b8674ae5ff77d560f4c9ccea4c0067957f860ab2ff300c8",
            98,82,80,Enumerable.Range(0,12).Select(x=>(byte)x).ToArray(),
            System.Text.Encoding.UTF8.GetBytes("[\"synthetic-fixture\"]"));
        byte[] decoded = KnowledgeNativeRelease.Open(fixtureHead,fixtureArtifact,fixtureKey);
        try { Check(System.Text.Encoding.UTF8.GetString(decoded) == "{\"schema\":\"camarodiag-knowledge-seed-v1\",\"revision\":1,\"entries\":[],\"sources\":[]}"); }
        finally { CryptographicOperations.ZeroMemory(decoded); }
        refused=false;
        try { _ = KnowledgeNativeRelease.Open(fixtureHead with { PlainSize=79 },fixtureArtifact,fixtureKey); }
        catch (Exception ex) when (ex is InvalidDataException or ZstdSharp.ZstdException) { refused=true; }
        Check(refused);
        fixtureArtifact[0]^=1;
        refused=false;
        try { _ = KnowledgeNativeRelease.Open(fixtureHead,fixtureArtifact,fixtureKey); }
        catch (InvalidDataException) { refused=true; }
        Check(refused);
        CryptographicOperations.ZeroMemory(fixtureKey);
        byte[] manifest = System.Text.Encoding.UTF8.GetBytes(@"{
  ""schema"": ""camarodiag-knowledge-encrypted-manifest-v1"",
  ""sequence"": 9,
  ""release_tag"": ""v0.9.0"",
  ""published_at"": ""2026-12-11T15:57:14.095Z"",
  ""signing_key_id"": ""seed-01"",
  ""content_key_id"": ""586ba1f72e1a1f1e89196181bbc3eda3"",
  ""corpus_schema"": ""camarodiag-knowledge-seed-v1"",
  ""corpus_revision"": 9,
  ""compression"": ""zstd"",
  ""cipher"": ""aes-256-gcm"",
  ""nonce"": ""WXWVT39oeqHyGV93"",
  ""plaintext_size_bytes"": 373241,
  ""compressed_size_bytes"": 32475,
  ""artifact"": {
    ""name"": ""knowledge.enc"",
    ""size_bytes"": 32491,
    ""sha256"": ""0a95a03a2d7bcc138dc6a6affc90121fbb7673f1b1a75ea7814b6d1fc3dbba11""
  }
}
".Replace("\r\n", "\n"));
        const string signature = "/0HZMnow1uJDCXNxNjhNDaKYgoqNJSXnYnJtUrN7rPTb5yrwIwl3yZuSf5WHsaPvsu85DxYRpaqEbSM8LuXvDg==";
        var publicHead = KnowledgeNativeRelease.VerifyManifest(manifest,signature);
        Check(publicHead.Sequence==9 && publicHead.Revision==9 && publicHead.ArtifactSize==32491);
        manifest[1]=(byte)' ';
        refused=false;
        try { _ = KnowledgeNativeRelease.VerifyManifest(manifest,signature); }
        catch (InvalidDataException) { refused=true; }
        Check(refused);

        KnowledgeNativeCache.CheckProgress(publicHead, publicHead);
        refused=false;
        try { KnowledgeNativeCache.CheckProgress(publicHead with { Sequence=8 },publicHead); }
        catch (InvalidDataException) { refused=true; }
        Check(refused);
        refused=false;
        try { KnowledgeNativeCache.CheckProgress(publicHead with { ManifestHash=new string('b',64) },publicHead); }
        catch (InvalidDataException) { refused=true; }
        Check(refused);
        byte[] documentary = System.Text.Encoding.UTF8.GetBytes("""
            {"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"manual","url":"https://example.org/manual","locator":"Section 1"}],
            "entries":[{"id":"legacy","topic":"Ignition","text":"Documented reference","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false},
            {"id":"modern","topic":"Fuel","scope":{"make":"Chevrolet","model":"Camaro"},"summary":{"fr":"Référence","en":"Reference"},"limitations":{"fr":"Vérifier le moteur","en":"Check engine"},"keywords":["P0300"],"references":[{"source_id":"manual","locator":"Section 2"}],"execution_authorized":false,"vehicle_verified":false,"evidence_status":"documented_reference"},
            {"id":"other","topic":"Other","text":"No match","dtcs":["P0301"],"source_ids":["manual"],"execution_authorized":false}]}
            """);
        var found = KnowledgeNativeSearch.Query(documentary,publicHead,"p0300",false);
        Check(found.Hits.Count==2 && found.Hits[1].Summary=="Reference" && found.Hits.All(h=>h.SourceIds.SequenceEqual(new[]{"manual"})));
        Check(found.Hits[0].Sources[0].Url=="https://example.org/manual" && found.Hits[1].Sources[0].Locator=="Section 2" && found.Hits[1].Scope.Contains("Camaro") && found.Hits[1].Limitations=="Check engine");
        Check(KnowledgeNativeSearch.Query(documentary,publicHead,"P0302").Hits.Count==0);
        Check(KnowledgeNativeSearch.Json(found).Contains("\"applicabilityVerified\":false"));
        refused=false;
        try { _=KnowledgeNativeSearch.Query(documentary,publicHead,"P030"); }
        catch (ArgumentException) { refused=true; }
        Check(refused);
        string directory=Path.Combine(Path.GetTempPath(),"cd-knowledge-test-"+Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(directory);
        try
        {
            Check(KnowledgeNativeCache.Read(directory)==null);
            string cache=Path.Combine(directory,"knowledge-cache-v1.json");
            var encrypted=new byte[1024*1024];
            File.WriteAllText(cache,System.Text.Json.JsonSerializer.Serialize(new{
                schema="camarodiag-desktop-cache-v1",manifest=Convert.ToBase64String(new byte[]{1}),
                signature=Convert.ToBase64String(new byte[]{2}),artifact=Convert.ToBase64String(encrypted)}));
            Check(KnowledgeNativeCache.Read(directory)?.Artifact.Length==encrypted.Length);
            var original=File.ReadAllBytes(cache);
            refused=false;
            try { _=KnowledgeNativeCache.Install(new(new byte[]{1},new byte[]{2},new byte[]{3}),directory); }
            catch (InvalidDataException) { refused=true; }
            Check(refused&&File.ReadAllBytes(cache).SequenceEqual(original));
        }
        finally { Directory.Delete(directory,true); }

        byte[] scoped=System.Text.Encoding.UTF8.GetBytes("""{"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"manual","url":"https://example.org/manual"}],"entries":[{"id":"unknown","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"all"},{"id":"different","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2013,"engine":"LFX"},{"id":"other-model","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Malibu","year":2012,"engine":"LFX"},{"id":"direct","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX"},{"id":"restricted","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","equipment":"option"},{"id":"multi","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300","P0301"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","minimum_matching_dtcs":2},{"id":"year-conflict","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","year_from":2013,"year_to":2014},{"id":"related","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0301"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","related_dtc":["P0300"]},{"id":"alternative","topic":"Fuel","text":"Synthetic documentation","dtcs":["P0300"],"source_ids":["manual"],"execution_authorized":false,"make":"Chevrolet","model":"Other","year":2012,"engine":"LFX","applications":[{}],"diagnostic_v2":{"schema":"camarodiag-diagnostic-record-v2","record_id":"alternative","applicability":{"variants":[{"make":"Chevrolet","model":"Other","model_year":{"from":2012,"to":2012},"powertrain":{"engine_codes":["LFX"]},"scope_status":"documented_scope"},{"make":"Chevrolet","model":"Camaro","model_year":{"from":2012,"to":2012},"powertrain":{"engine_codes":["LFX"]},"scope_status":"documented_scope"}],"requires_individual_verification":false},"diagnostic":{"condition":{"minimum_matching":1,"codes":["P0300"]}}}}]}""");
        var vehicle=new KnowledgeNativeScope.Vehicle("Chevrolet","Camaro",2012,"LFX");
        var ranked=KnowledgeNativeSearch.Query(scoped,publicHead,"P0300",true,vehicle);
        Check(ranked.Hits.Select(x=>x.Id).SequenceEqual(new[]{"direct","unknown","restricted","multi","related","alternative"}));
        Check(ranked.Hits[0].ScopeStatus=="documented_scope" && ranked.Hits.Skip(1).All(x=>x.ScopeStatus=="scope_unconfirmed"));
        Check(KnowledgeNativeSearch.Query(scoped,publicHead,"P0300").Hits.Count==9);
        Check(KnowledgeNativeSearch.Query(scoped,publicHead,"P0300",true,vehicle with { Engine="" }).Hits.All(x=>x.ScopeStatus=="scope_unconfirmed"));
        refused=false;
        try { _=KnowledgeNativeSearch.Query(scoped,publicHead,"P0300",true,vehicle with { Model="1G1FA1E33C9100000" }); }
        catch (ArgumentException) { refused=true; }
        Check(refused);

        byte[] fuelDocs=System.Text.Encoding.UTF8.GetBytes("""{"schema":"camarodiag-knowledge-seed-v1","revision":9,"sources":[{"id":"manual","url":"https://example.org/manual"}],"entries":[{"id":"fuel","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"ethanol","topic":"pid:01:52","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"trims","topic":"pid:01:06","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"not-fuel","topic":"pid:01:0d","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"other-engine","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LS3","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false},{"id":"other-engine-list","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false,"engine_rpo_any":["LS3"]},{"id":"conditional","topic":"flexfuel","make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","text":"Synthetic fuel documentation","source_ids":["manual"],"execution_authorized":false,"dtcs":["P0171"]}]}""");
        var fuel=KnowledgeNativeSearch.Query(fuelDocs,publicHead,"flexfuel",true,vehicle);
        Check(fuel.Hits.Select(x=>x.Id).SequenceEqual(new[]{"fuel","ethanol","trims"}));
        Check(fuel.Hits.All(x=>x.ScopeStatus=="documented_scope"));
        Check(KnowledgeNativeSearch.Json(fuel).Contains("\"queryKind\":\"fuel_documentation\""));
        Check(KnowledgeNativeSearch.Query(fuelDocs,publicHead,"pid:01:52",true,vehicle).Hits.Single().Id=="ethanol");
        Check(KnowledgeNativeSearch.Query(fuelDocs,publicHead,"P0171",true,vehicle).Hits.Single().Id=="conditional");

    }
}
