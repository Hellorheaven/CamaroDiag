package com.camarodiag.gen5.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.camarodiag.gen5.R
import kotlinx.coroutines.*
import java.util.UUID

/** Main-thread-only, in-memory one-shot admission. An Intent alone is never authorization. */
internal object OwnerObdServiceGate {
    class Ticket(val simulator:OwnerObdSimulator,val diesel:Boolean,val transport:OwnerSimTransport,val allowed:()->Boolean){
        val id=UUID.randomUUID().toString()
    }
    private var pending:Ticket?=null
    private var running:Ticket?=null
    fun request(context:Context,simulator:OwnerObdSimulator,diesel:Boolean,transport:OwnerSimTransport,
        interfaceProfile:OwnerSimInterface,bus:OwnerSimBus,allowed:()->Boolean):Boolean{
        if(pending!=null||running!=null||!allowed())return false
        if(!simulator.prepare(diesel,allowed,transport,interfaceProfile,bus))return false
        val ticket=Ticket(simulator,diesel,transport,allowed)
        pending=ticket
        try{
            ContextCompat.startForegroundService(context,Intent(context,OwnerObdSimulatorService::class.java)
                .setAction(OwnerObdSimulatorService.ACTION_START).putExtra("ticket",ticket.id))
            return true
        }catch(_:RuntimeException){
            pending=null
            simulator.serviceStartFailed()
            return false
        }
    }
    fun claim(id:String?):Ticket?{
        val t=pending?:return null
        if(t.id!=id||running!=null)return null
        pending=null
        // Even a cancelled ticket must complete the Android foreground
        // handshake before stopping; the socket admission is a separate gate.
        running=t
        return t
    }
    fun cancel(simulator:OwnerObdSimulator,clear:Boolean){
        // Keep a pending start reserved until Android delivers it. Closing
        // its socket admission is synchronous; no new start can overtake it.
        simulator.stop(clear=clear)
    }
    fun release(t:Ticket){if(running===t)running=null}
}

/** Temporary, non-sticky, private service; no boot receiver or persisted entitlement. */
class OwnerObdSimulatorService:Service(){
    companion object{
        internal const val ACTION_START="com.camarodiag.gen5.simulator.START"
        private const val ACTION_STOP="com.camarodiag.gen5.simulator.STOP"
        private const val CHANNEL="owner_obd_simulator"
        private const val ID=35000
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var ticket:OwnerObdServiceGate.Ticket?=null
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        val id=intent?.getStringExtra("ticket")
        if(intent?.action==ACTION_STOP){
            ticket?.takeIf{it.id==id}?.let{it.simulator.stop(clear=!it.allowed());stopSelf()}
            if(ticket==null)stopSelf(startId)
            return START_NOT_STICKY
        }
        if(ticket!=null)return START_NOT_STICKY
        val t=if(intent?.action==ACTION_START)OwnerObdServiceGate.claim(id) else null
        if(t==null){
            if(intent?.action==ACTION_START){
                // A stale or missing process-local ticket can never open a
                // socket, but a startForegroundService request still needs
                // its foreground handshake before stopSelf.
                runCatching{promote(null,false)}
            }
            stopSelf(startId);return START_NOT_STICKY
        }
        ticket=t
        try{
            val admitted=t.allowed()&&t.simulator.isPrepared()
            promote(t,admitted)
            if(!admitted){
                t.simulator.stop(clear=!t.allowed());stopSelf(startId);return START_NOT_STICKY
            }
            if(!t.simulator.startPrepared(t.diesel,t.allowed)){
                t.simulator.stop(clear=!t.allowed());stopSelf(startId);return START_NOT_STICKY
            }
        }catch(_:RuntimeException){
            t.simulator.serviceStartFailed()
            stopSelf(startId);return START_NOT_STICKY
        }
        scope.launch{t.simulator.state.collect{if(!it.active)stopSelf()}}
        // Bluetooth has blocking reads; the watchdog also checks idle
        // sessions, closing sockets when the selected transport disappears.
        scope.launch(Dispatchers.IO){
            while(isActive&&t.simulator.state.value.active){
                if(!t.allowed()){t.simulator.stop(clear=true);break}
                if(!t.transport.available()){t.simulator.transportUnavailable(t.transport);break}
                delay(500)
            }
        }
        return START_NOT_STICKY
    }
    private fun promote(t:OwnerObdServiceGate.Ticket?,admitted:Boolean){
        val manager=checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL,getString(R.string.tab_obd_simulator),
            NotificationManager.IMPORTANCE_LOW))
        val builder=NotificationCompat.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(getString(if(admitted)R.string.owner_simulator_notification_title else R.string.tab_obd_simulator))
            .setContentText(getString(if(admitted)R.string.owner_simulator_notification_body else R.string.owner_simulator_stopped))
            .setOngoing(true).setOnlyAlertOnce(true).setPriority(NotificationCompat.PRIORITY_LOW)
        if(admitted&&t!=null){
            val stop=PendingIntent.getService(this,0,Intent(this,OwnerObdSimulatorService::class.java)
                .setAction(ACTION_STOP).setData(("camarodiag-simulator://stop/"+t.id).toUri())
                .putExtra("ticket",t.id),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(0,getString(R.string.owner_simulator_stop),stop)
        }
        val type=if(Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this,ID,builder.build(),type)
    }
    override fun onDestroy(){
        scope.cancel()
        ticket?.let{
            if(!it.allowed())it.simulator.stop(clear=true)
            else if(it.simulator.state.value.active)it.simulator.stop()
            OwnerObdServiceGate.release(it)
        }
        ticket=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
