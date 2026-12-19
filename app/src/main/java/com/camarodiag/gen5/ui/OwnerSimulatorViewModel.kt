package com.camarodiag.gen5.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class OwnerSimulatorViewModel(private val host: MainViewModel) : ViewModel() {
    private val ownerObdSimulator = OwnerObdSimulator()
    val ownerObdSimulatorState = ownerObdSimulator.state
    fun startOwnerObdSimulator(diesel:Boolean,mode:OwnerSimTransportMode=OwnerSimTransportMode.LOOPBACK,
        interfaceProfile:OwnerSimInterface=OwnerSimInterface.ELM327,bus:OwnerSimBus=OwnerSimBus.AUTO):Boolean{
        if(!interfaceProfile.permits(mode,bus))return false
        val uid=host.authenticatedAccountUid ?: return false
        val generation=host.accountSessionGeneration
        if(!host.confirmFunctionalTestOwner(uid))return false
        val app=host.getApplication<Application>()
        val transport=when(mode){
            OwnerSimTransportMode.LOOPBACK->OwnerSimTcpTransport.loopback()
            OwnerSimTransportMode.WIFI->OwnerObdAndroidTransport.wifi(app)
            OwnerSimTransportMode.BLUETOOTH->OwnerObdAndroidTransport.bluetooth(app)
        }?:return false
        return OwnerObdServiceGate.request(app,ownerObdSimulator,diesel,transport,interfaceProfile,bus){
            host.isCurrentAccountGeneration(generation)&&host.confirmFunctionalTestOwner(uid)
        }
    }
    fun updateOwnerSimulatorParameters(parameters:OwnerSimParameters):Boolean{
        val uid=host.authenticatedAccountUid ?: return false
        val generation=host.accountSessionGeneration
        return ownerObdSimulator.updateParameters(parameters){
            host.isCurrentAccountGeneration(generation)&&host.confirmFunctionalTestOwner(uid)
        }
    }
    fun stopOwnerObdSimulator(){OwnerObdServiceGate.cancel(ownerObdSimulator,clear=false)}
    fun ownerObdSimulatorCapture():String? =
        ownerObdSimulator.exportText{host.currentAccess().permitsOwnerTests()&&
            ownerObdSimulator.state.value.captureChars<=64*1024}
    data class OwnerSimulatorExportTicket(val uid:String,val accountGeneration:Long,val captureId:String)
    fun prepareOwnerSimulatorExport():OwnerSimulatorExportTicket?{
        val uid=host.authenticatedAccountUid ?: return null
        val s=ownerObdSimulator.state.value
        val id=s.captureId ?: return null
        if(!host.confirmFunctionalTestOwner(uid)||s.active||s.recordCount==0)return null
        return OwnerSimulatorExportTicket(uid,host.accountSessionGeneration,id)
    }
    suspend fun saveOwnerSimulatorExport(ticket:OwnerSimulatorExportTicket,uri:Uri):Boolean =
        withContext(Dispatchers.IO){
            fun allowed():Boolean =
                host.canResumeExport(ticket.accountGeneration,ticket.uid)&&host.confirmFunctionalTestOwner(ticket.uid)&&
                    !ownerObdSimulator.state.value.active&&ownerObdSimulator.state.value.captureId==ticket.captureId
            if(uri.scheme!="content"||!allowed())return@withContext false
            val data=ownerObdSimulator.exportText(ticket.captureId,::allowed)?.toByteArray(Charsets.UTF_8)
                ?:return@withContext false
            try{
                if(!allowed())return@withContext false
                val resolver=host.getApplication<Application>().contentResolver
                val output=resolver.openOutputStream(uri,"wt") ?: return@withContext false
                output.use{
                    var offset=0
                    while(offset<data.size){
                        currentCoroutineContext().ensureActive()
                        if(!allowed())return@withContext false
                        val n=minOf(64*1024,data.size-offset)
                        it.write(data,offset,n);offset+=n
                    }
                    it.flush()
                }
                allowed()
            }catch(e:CancellationException){throw e}
            catch(_:Exception){false}
        }

    fun clear() { OwnerObdServiceGate.cancel(ownerObdSimulator, clear = true) }
}
