package com.camarodiag.gen5.ui

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

internal enum class OwnerSimTransportMode { LOOPBACK, WIFI, BLUETOOTH }
internal interface OwnerSimClient:Closeable {
    val input:InputStream
    val output:OutputStream
}
internal interface OwnerSimListener:Closeable {
    val port:Int
    /** null means timeout or rejected peer; close must unblock accept. */
    fun accept():OwnerSimClient?
}
internal interface OwnerSimTransport {
    val mode:OwnerSimTransportMode
    val address:String
    fun available():Boolean
    fun open(port:Int):OwnerSimListener
}
internal object OwnerSimIpv4 {
    fun privateAddress(address:InetAddress):Boolean {
        if(address !is Inet4Address)return false
        val b=address.address.map{it.toInt() and 255}
        return b[0]==10||(b[0]==172&&b[1] in 16..31)||(b[0]==192&&b[1]==168)
    }
    fun sameSubnet(a:InetAddress,b:InetAddress,prefix:Int):Boolean {
        if(a !is Inet4Address||b !is Inet4Address||prefix !in 1..32)return false
        for(i in 0 until prefix){
            val mask=128 shr (i%8)
            if((a.address[i/8].toInt() and mask)!=(b.address[i/8].toInt() and mask))return false
        }
        return true
    }
    fun admits(a:InetAddress,b:InetAddress,prefix:Int):Boolean =
        privateAddress(a)&&privateAddress(b)&&sameSubnet(a,b,prefix)
}
internal class OwnerSimTcpTransport(
    override val mode:OwnerSimTransportMode,
    private val bindAddress:Inet4Address,
    private val prefix:Int,
    private val current:()->Boolean
):OwnerSimTransport {
    init {
        require(mode==OwnerSimTransportMode.LOOPBACK&&bindAddress.hostAddress=="127.0.0.1"||
            mode==OwnerSimTransportMode.WIFI&&OwnerSimIpv4.privateAddress(bindAddress)&&prefix in 1..32)
    }
    override val address:String=checkNotNull(bindAddress.hostAddress)
    override fun available()=runCatching{current()}.getOrDefault(false)
    override fun open(port:Int):OwnerSimListener {
        check(available())
        val server=ServerSocket()
        try {
            server.bind(InetSocketAddress(bindAddress,port),1)
            server.soTimeout=500
            return object:OwnerSimListener{
                override val port=server.localPort
                override fun close()=server.close()
                override fun accept():OwnerSimClient? {
                    val socket=try{server.accept()}catch(_:SocketTimeoutException){return null}
                    try{
                        val peer=socket.inetAddress
                        val allowed=available()&&(if(mode==OwnerSimTransportMode.LOOPBACK)peer.isLoopbackAddress
                            else OwnerSimIpv4.admits(bindAddress,peer,prefix))
                        if(!allowed){socket.close();return null}
                        socket.soTimeout=500
                        return TcpClient(socket)
                    }catch(e:Exception){runCatching{socket.close()};throw e}
                }
            }
        }catch(e:Exception){runCatching{server.close()};throw e}
    }
    private class TcpClient(private val socket:Socket):OwnerSimClient{
        override val input get()=socket.getInputStream()
        override val output get()=socket.getOutputStream()
        override fun close()=socket.close()
    }
    companion object{
        fun loopback()=OwnerSimTcpTransport(OwnerSimTransportMode.LOOPBACK,
            InetAddress.getByName("127.0.0.1") as Inet4Address,8){true}
    }
}
