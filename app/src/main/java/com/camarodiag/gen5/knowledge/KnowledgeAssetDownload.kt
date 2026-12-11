package com.camarodiag.gen5.knowledge

import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Public ciphertext only, no bearer token or vehicle information on the wire. */
internal object KnowledgeAssetDownload {
    // Bound transient Android memory; desktop supports the full 64 MiB limit.
    const val MOBILE_MAX=16*1024*1024
    fun readLocal(input:InputStream,guard:()->Unit={}):ByteArray {
        val buffer=ByteArray(8192);val out=object:ByteArrayOutputStream(){fun erase(){buf.fill(0);reset()}}
        try{while(true){guard();val n=input.read(buffer);if(n<0)break;require(n>0&&out.size()+n<=MOBILE_MAX);out.write(buffer,0,n)};guard();require(out.size()>0);return out.toByteArray()}
        finally{buffer.fill(0);out.erase()}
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
