package com.camarodiag.gen5.ui

import android.content.ContentResolver
import android.net.Uri
import com.camarodiag.connectors.J1979LiveNativeReplay
import com.camarodiag.connectors.J1979ScalarComparison
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Each original is read independently and rechecked immediately before
 * publication. URI identity is insufficient: the core also rejects identical bytes. */
internal object J1979ScalarComparisonFiles {
    const val MAX_REPORT_BYTES=32*1024*1024
    const val MAX_RECORDINGS=16
    fun validCount(n:Int)=n in 2..MAX_RECORDINGS
    data class Prepared(val bytes:ByteArray,val hashes:List<String>,val complete:Boolean,val candidateHash:String?=null)
    private fun read(resolver:ContentResolver,uri:Uri,current:()->Unit,max:Int=J1979LiveNativeReplay.MAX_CAPTURE):ByteArray {
        current()
        require(uri.scheme=="content")
        val input=resolver.openInputStream(uri)?:throw IOException("CL/1 source unavailable")
        return input.use { stream ->
            val output=ByteArrayOutputStream()
            val block=ByteArray(65536)
            while(true) {
                current()
                val n=stream.read(block)
                if(n<0)break
                require(n>0&&n<=block.size&&n<=max-output.size()) { "CL/1 input size limit" }
                output.write(block,0,n)
            }
            require(output.size()>0)
            current()
            output.toByteArray()
        }
    }
    fun prepare(resolver:ContentResolver,sources:List<Uri>,vin:String,tx:Int,rx:Int,extended:Boolean,
        current:()->Unit,candidate:Uri?=null):Prepared {
        require(validCount(sources.size)&&sources.distinct().size==sources.size)
        require(candidate==null||(candidate.scheme=="content"&&candidate !in sources))
        val originals=ArrayList<ByteArray>()
        var total=0
        for(uri in sources) {
            val bytes=read(resolver,uri,current,minOf(J1979LiveNativeReplay.MAX_CAPTURE,J1979ScalarComparison.MAX_TOTAL_BYTES-total))
            require(bytes.size<=J1979ScalarComparison.MAX_TOTAL_BYTES-total)
            total+=bytes.size;originals.add(bytes)
        }
        val result=J1979ScalarComparison.compare(originals,vin,tx,rx,extended,current)
        val expected=result.report()
        val prepared=if(candidate==null) Prepared(J1979CatalogueJson.encodeReport(expected),result.hashes,result.allNumericComplete)
        else {
            val bytes=read(resolver,candidate,current,MAX_REPORT_BYTES)
            val sha=J1979DocumentedCatalogue.sha(bytes)
            require(sha !in result.hashes)
            val proof=verify(expected,bytes,result.hashes)
            Prepared(proof,result.hashes,result.allNumericComplete,sha)
        }
        revalidate(resolver,sources,prepared.hashes,current,candidate,prepared.candidateHash)
        return prepared
    }
    /** Verify portable JSON against replayed originals, never against another supplied report. */
    internal fun verify(expected:Map<String,Any?>,candidate:ByteArray,hashes:List<String>):ByteArray {
        require(hashes.size in 2..16&&hashes.distinct().size==hashes.size&&hashes.all { it.matches(Regex("[0-9a-f]{64}")) })
        val recorded=expected["recordings"] as? List<*> ?: error("Comparison source inventory absent")
        require(recorded.map { (it as? Map<*,*>)?.get("capture_sha256") }==hashes)
        val actual=J1979CatalogueJson.parse(candidate,MAX_REPORT_BYTES)
        require(J1979ScalarVerification.matches(expected,actual)) { "Comparison differs from independent CL/1 replay" }
        return J1979CatalogueJson.encode(linkedMapOf<String,Any?>(
            "schema" to "camarodiag-j1979-cl1-scalar-comparison-verification-v1",
            "consistent" to true,
            "capture_sha256" to hashes.toList(),
            "comparison_sha256" to J1979DocumentedCatalogue.sha(candidate),
            "all_identities_rechecked" to (expected["all_identities_rechecked"]==true),
            "all_numeric_complete" to (expected["all_numeric_complete"]==true),
            "physical_vehicle_verified" to false,
            "authenticated" to false,
            "permits_programming" to false
        ))
    }
    fun revalidate(resolver:ContentResolver,sources:List<Uri>,hashes:List<String>,current:()->Unit,
        candidate:Uri?=null,candidateHash:String?=null) {
        require(sources.size==hashes.size&&sources.distinct().size==sources.size)
        require((candidate==null)==(candidateHash==null))
        require(candidate==null||candidate !in sources)
        for(i in sources.indices) {
            current()
            check(J1979NativePrefixFiles.digest(resolver,sources[i],current)==hashes[i]) { "CL/1 changed before publication" }
        }
        if(candidate!=null)check(J1979NativePrefixFiles.digest(resolver,candidate,current,MAX_REPORT_BYTES)==candidateHash) { "Comparison changed before publication" }
        current()
    }
}
