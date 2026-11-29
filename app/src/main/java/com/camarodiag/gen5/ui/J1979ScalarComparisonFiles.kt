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
    data class Prepared(val bytes:ByteArray,val hashes:List<String>,val complete:Boolean)
    private fun read(resolver:ContentResolver,uri:Uri,current:()->Unit):ByteArray {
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
                require(n>0&&n<=J1979LiveNativeReplay.MAX_CAPTURE-output.size()) { "CL/1 input size limit" }
                output.write(block,0,n)
            }
            require(output.size()>0)
            current()
            output.toByteArray()
        }
    }
    fun prepare(resolver:ContentResolver,sources:List<Uri>,vin:String,tx:Int,rx:Int,extended:Boolean,
        current:()->Unit):Prepared {
        require(sources.size in 2..4&&sources.distinct().size==sources.size)
        val originals=ArrayList<ByteArray>()
        var total=0
        for(uri in sources) {
            val bytes=read(resolver,uri,current)
            require(bytes.size<=J1979ScalarComparison.MAX_TOTAL_BYTES-total)
            total+=bytes.size;originals.add(bytes)
        }
        val result=J1979ScalarComparison.compare(originals,vin,tx,rx,extended,current)
        val prepared=Prepared(J1979CatalogueJson.encodeReport(result.report()),result.hashes,
            result.allNumericComplete)
        revalidate(resolver,sources,prepared.hashes,current)
        return prepared
    }
    fun revalidate(resolver:ContentResolver,sources:List<Uri>,hashes:List<String>,current:()->Unit) {
        require(sources.size==hashes.size&&sources.distinct().size==sources.size)
        for(i in sources.indices) {
            current()
            check(J1979NativePrefixFiles.digest(resolver,sources[i],current)==hashes[i]) { "CL/1 changed before publication" }
        }
        current()
    }
}
