package com.camarodiag.gen5.knowledge
import org.junit.Test

internal class KnowledgeAssetIntegrationTest {
 @Test fun crossRuntimeCryptoAndBrowse(){
 fun b(x:String)=x.chunked(2).map{it.toInt(16).toByte()}.toByteArray()
 val encrypted=b("014615fa133d904675022bd59313aee2c2f1fde8035b74fa76ba5c89f30e623de8917d7c07035c303903879b316f46519ab2fe06fd5571182557c24f04aa")
 val obj=AssetObject("object.595cc0b07a1bbaf106abc06f0c1ed41d350fd101371216e248ee544b4d9585cf","595cc0b07a1bbaf106abc06f0c1ed41d350fd101371216e248ee544b4d9585cf",33,1,2,"object-0e692f97adcb9a982f028f46ead38bea31ea0fbf4d0da2064a8fb1071fd4e1ad.enc","e5334375c5450261ef76e47fdc13563fb4ce0f58d1f8eb82706b438496458373",62,"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
 val master=ByteArray(32){7};val plain=KnowledgeAssetCrypto.open(obj,encrypted,master,obj.keyId)
 check(plain.contentEquals(b("73796e7468657469632073616d706c65206e6f742076656869636c652064617461")))
 check(KnowledgeAssetCrypto.compare(plain,plain).identical)
 val altered=plain.copyOf();altered[0]=0;altered[1]=0;altered[4]=0;val diff=KnowledgeAssetCrypto.compare(plain,altered);check(diff.changedBytes==3&&diff.changedRanges==2&&!diff.identical)
 check(!KnowledgeAssetCrypto.compare(plain,plain+byteArrayOf(0)).identical)
 val bad=encrypted.copyOf();bad[15]=(bad[15].toInt() xor 1).toByte();check(runCatching{KnowledgeAssetCrypto.open(obj,bad,master,obj.keyId)}.isFailure)
 check(runCatching{KnowledgeAssetCrypto.open(obj,encrypted,ByteArray(32),obj.keyId)}.isFailure)
 val v=AssetVariant("A","B",2012,2013,listOf("gasoline"),"E");val r=AssetReference("r","firmware","bin","M","F","ECM",null,null,null,emptyList(),listOf(v),listOf("s"),"open_licensed");val binding=AssetBinding("binding",obj.id,"firmware","bin","open_licensed",listOf("r"));val catalog=KnowledgeAssetCatalog(listOf(r),listOf(obj),listOf(binding));check(catalog.browse("a","B",2013,"gasoline",null).single().bindings.single()==binding)
 check(catalog.browse("A","B",2013,"diesel",null).isEmpty())
 check(catalog.browse("A","B",2014,"",null).isEmpty())
 check(catalog.objectFor("binding")==obj)

}
 @Test fun cancelledLocalReadAndComparisonProduceNoResult(){
   val input=java.io.ByteArrayInputStream(ByteArray(32768){1})
   var reads=0
   org.junit.Assert.assertThrows(java.util.concurrent.CancellationException::class.java){
     KnowledgeAssetDownload.readLocal(input){if(++reads==3)throw java.util.concurrent.CancellationException("Selection changed")}
   }
   var blocks=0
   org.junit.Assert.assertThrows(java.util.concurrent.CancellationException::class.java){
     KnowledgeAssetCrypto.compare(ByteArray(32768),ByteArray(32768)){if(++blocks==3)throw java.util.concurrent.CancellationException("Selection changed")}
   }
 }
 @Test fun parsePublisherFixtureAndRejectDetachedBinding(){
   val json="""{"schema":"camarodiag-knowledge-seed-v1","revision":10,"sources":[{"id":"fixture.source","url":"https://example.invalid/ref"}],"entries":[{"id":"fixture.a","make":"Fixture A","model":"Model X","year_from":2012,"year_to":2013,"engine":"gasoline only","topic":"dtc:P0299","text":"Synthetic","source_ids":["fixture.source"],"execution_authorized":false,"diagnostic_v2":{"schema":"camarodiag-diagnostic-record-v2","record_id":"fixture.a","topic":"dtc:P0299","applicability":{"variants":[{"make":"Fixture A","model":"Model X","model_descriptor":null,"model_year":{"from":2012,"to":2013},"generation":null,"market":null,"vehicle_category":null,"body_descriptor":null,"equipment":[],"option_codes":[],"build_until":null,"powertrain":{"engine_descriptor":"gasoline only","engine_codes":[],"engine_code_namespace":null,"propulsion":"combustion","fuels":["gasoline"],"fuel_system":null,"injection_type":null,"aspiration":null,"displacement_cm3":null,"cylinders":null,"flex_fuel":null,"ethanol_max_percent":null,"conversion_status":null,"transmission_descriptor":null,"transmission_type":null,"transmission_codes":[]},"restrictions":[],"scope_status":"documented_scope"}],"additional_makes":[],"requires_individual_verification":false},"diagnostic":{"module_descriptor":null,"protocol":null,"protocol_status":null,"ecu_identifiers":[],"primary_dtc":{"code":"P0299","namespace":"obd_dtc"},"related_dtcs":[],"condition":{"codes":[],"minimum_matching":0},"symptom_bytes":[],"bulletin":null,"safety_critical":null},"content":{"original_text":"Synthetic","summary":null,"limitations":null,"possible_causes":[],"diagnostic_steps":[],"measurements":null,"repair_confirmed":null},"evidence":{"record_verification":null,"vehicle_verified":null,"references":[{"source_id":"fixture.source","locator":null,"verification":null}],"execution_authorized":false}}}],"ecu_references":[{"id":"ecu-ref.31cd70c0d1ea4d70c55fc6d263342d343d6014e847825f0b40f367fa1b580df5","schema":"camarodiag-ecu-reference-v1","kind":"firmware","format":"bin","controller":{"manufacturer":"Fixture","family":"ECU-A","module":"ECM","hardwarePartNumber":"HW-100"},"software":{"softwareId":"SW-200","osId":"OS-300","calibrations":[{"calId":"CAL-1","cvn":"12345678"}]},"variantIds":["variant.cd05669f1af3c401c0bcdd0ee484eacc345e2a25b26adaf6e2c5edb9e324d7e8"],"sourceIds":["fixture.source"],"origin":"manufacturer","executionAuthorized":false}],"ecu_binary_objects":[{"id":"object.dc7299a5dd1289ef57bac22a5c720a2089af8cbcf437bb7a5b8f9751af02a19d","sha256":"dc7299a5dd1289ef57bac22a5c720a2089af8cbcf437bb7a5b8f9751af02a19d","sizeBytes":14,"storage":{"schema":"camarodiag-release-object-v1","releaseId":1,"assetId":2,"name":"object-0bb507542acf157535599845c82e161affe932211c41fc6a2d206d84fce72702.enc","encryptedSha256":"d7b7942d224235c60a083dd894b0c15a1fab5b7209beb19b2d540ca1e5a44de5","encryptedSize":43,"keyId":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}}],"ecu_asset_bindings":[{"id":"asset-ref.3f9708d2051b168cab52752a427211ccb81648d0e6b91c882395d37da1c7c35c","objectId":"object.dc7299a5dd1289ef57bac22a5c720a2089af8cbcf437bb7a5b8f9751af02a19d","kind":"firmware","format":"bin","origin":"open_licensed","regionClass":"generic_program","referenceIds":["ecu-ref.31cd70c0d1ea4d70c55fc6d263342d343d6014e847825f0b40f367fa1b580df5"],"executionAuthorized":false}]}"""
   val root=org.json.JSONObject(json)
   val catalogue=KnowledgeAssetParser.parse(root,setOf("fixture.source"))
   check(catalogue.references.size==1&&catalogue.objects.size==1&&catalogue.bindings.size==1)
   check(catalogue.browse("Fixture A","Model X",2013,"gasoline",null).size==1)
   check(KnowledgeParser.parse(json.toByteArray()).assets==catalogue)
   root.getJSONArray("ecu_asset_bindings").getJSONObject(0).put("objectId","object."+"b".repeat(64))
   check(runCatching{KnowledgeAssetParser.parse(root,setOf("fixture.source"))}.isFailure)
 }

 @Test fun localBinaryIntakePreservesShortReadsAndExactLimit(){
   val expected=ByteArray(17001){(it%251).toByte()}
   val stream=object:java.io.ByteArrayInputStream(expected){
     override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,minOf(len,137))
   }
   org.junit.Assert.assertArrayEquals(expected,KnowledgeAssetDownload.readLocal(stream))
   val max=KnowledgeAssetDownload.MOBILE_MAX
   fun generated(size:Int)=object:java.io.InputStream(){
     var remaining=size
     override fun read():Int=if(remaining==0)-1 else {remaining--;42}
     override fun read(b:ByteArray,off:Int,len:Int):Int{
       if(remaining==0)return -1
       val n=minOf(remaining,len)
       b.fill(42.toByte(),off,off+n)
       remaining-=n
       return n
     }
   }
   val exact=KnowledgeAssetDownload.readLocal(generated(max))
   org.junit.Assert.assertEquals(max,exact.size)
   org.junit.Assert.assertTrue(exact.all{it==42.toByte()})
   exact.fill(0)
   org.junit.Assert.assertThrows(IllegalArgumentException::class.java){
     KnowledgeAssetDownload.readLocal(generated(max+1))
   }
   org.junit.Assert.assertThrows(IllegalArgumentException::class.java){
     KnowledgeAssetDownload.readLocal(java.io.ByteArrayInputStream(byteArrayOf()))
   }
 }
}
