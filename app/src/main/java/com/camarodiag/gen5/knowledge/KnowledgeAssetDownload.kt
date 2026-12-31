package com.camarodiag.gen5.knowledge

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Public ciphertext only, no bearer token or vehicle information on the wire. */
internal object KnowledgeAssetDownload {
    // Bound transient Android memory; desktop supports the full 64 MiB limit.
    const val MOBILE_MAX=16*1024*1024
    // Keep ownership of every allocated plaintext buffer so growth never leaves
    // obsolete copies behind. The returned array is owned by the caller.
    fun readLocal(input:InputStream,guard:()->Unit={}):ByteArray = readBounded(input,MOBILE_MAX,guard)

    /** Internal local input only; the owning caller selects the format limit. */
    fun readBounded(input:InputStream,limit:Int,guard:()->Unit={}):ByteArray {
        require(limit in 1..(KnowledgeParser.MAX_BYTES+512))
        val chunks=mutableListOf<ByteArray>()
        var total=0
        try {
            while(total<limit) {
                guard()
                val chunk=ByteArray(minOf(8192,limit-total))
                chunks.add(chunk)
                var used=0
                while(used<chunk.size) {
                    guard()
                    val n=input.read(chunk,used,chunk.size-used)
                    if(n<0)break
                    require(n in 1..(chunk.size-used))
                    used+=n
                    total+=n
                }
                if(used<chunk.size)break
            }
            guard()
            if(total==limit)require(input.read()==-1)
            guard()
            require(total>0)
            val result=ByteArray(total)
            try {
                var offset=0
                for(chunk in chunks) {
                    guard()
                    val size=minOf(chunk.size,total-offset)
                    chunk.copyInto(result,offset,0,size)
                    offset+=size
                }
                guard()
                return result
            } catch(e:Exception) {
                result.fill(0)
                throw e
            }
        } finally {
            chunks.forEach{it.fill(0)}
        }
    }
    fun download(obj:AssetObject,guard:()->Unit={}):ByteArray {
        guard();require(obj.size in 1..MOBILE_MAX&&obj.encryptedSize==obj.size+29&&obj.assetId>0)
        val url=URL("https://api.github.com/repos/Hellorheaven/CamaroDiag-Knowledge/releases/assets/${obj.assetId}")
        fun connect(u:URL):HttpURLConnection=(u.openConnection() as HttpURLConnection).apply{
            instanceFollowRedirects=false;connectTimeout=10000;readTimeout=20000;useCaches=false
            setRequestProperty("Accept","application/octet-stream")
        }
        var connection=connect(url)
        try{
            if(connection.responseCode in setOf(301,302,303,307,308)){
                guard()
                val redirect=URL(connection.getHeaderField("Location")?:error("Missing redirect"))
                require(redirect.protocol=="https"&&redirect.userInfo==null&&redirect.port==-1&&redirect.host in setOf("release-assets.githubusercontent.com","objects.githubusercontent.com"))
                connection.disconnect();connection=connect(redirect)
            }
            require(connection.responseCode==200&&(connection.contentLengthLong==-1L||connection.contentLengthLong==obj.encryptedSize.toLong()))
            val bytes=ByteArray(obj.encryptedSize)
            try{connection.inputStream.use{input->var total=0;while(total<bytes.size){guard();val n=input.read(bytes,total,minOf(8192,bytes.size-total));require(n>0);total+=n};require(input.read()==-1)};guard();require(KnowledgeAssetCrypto.hash(bytes)==obj.encryptedHash);return bytes}
            catch(e:Exception){bytes.fill(0);throw e}
        }finally{connection.disconnect()}
    }
}
