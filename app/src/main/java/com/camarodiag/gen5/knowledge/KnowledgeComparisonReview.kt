package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory
import kotlinx.coroutines.launch

/** Explicit local review. Changing the retained scan disposes this component. */
@Composable
internal fun KnowledgeComparisonReview(comparison:KnowledgeScanComparison.Result,accountUid:String,french:Boolean){
    val eligible=remember(comparison){runCatching{KnowledgeScanModel.prepareComparison(comparison)!=null}.getOrDefault(false)}
    if(!eligible)return
    key(comparison,accountUid){
        LocalComparisonReview(accountUid,french,
            "Analyser la comparaison avec Gemini Nano","Review comparison with Gemini Nano"){
            AndroidKnowledgeModel.reviewComparison(comparison,it)
        }
    }
}

@Composable
internal fun KnowledgeFuelComparisonReview(pair:Lfx2012FuelSessionHistory.EndpointComparison,accountUid:String,french:Boolean){
    val eligible=remember(pair){runCatching{KnowledgeScanModel.prepareFuelComparison(pair)!=null}.getOrDefault(false)}
    if(!eligible)return
    key(pair,accountUid){
        LocalComparisonReview(accountUid,french,
            "Analyser les mesures carburant avec Gemini Nano","Review fuel measurements with Gemini Nano"){
            AndroidKnowledgeModel.reviewFuelComparison(pair,it)
        }
    }
}

@Composable
private fun LocalComparisonReview(accountUid:String,french:Boolean,labelFr:String,labelEn:String,
    review:suspend (()->Unit)->AndroidKnowledgeModel.ScanReviewResult){
    fun tr(fr:String,en:String)=if(french)fr else en
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val auth=remember{FirebaseAuth.getInstance()}
    val scope=rememberCoroutineScope()
    var job by remember{mutableStateOf<Job?>(null)}
    var response by remember{mutableStateOf<AndroidKnowledgeModel.ScanReviewResult?>(null)}
    var generation by remember{mutableStateOf(0)}
    fun invalidate(){generation++;job?.cancel();job=null;response=null}
    DisposableEffect(lifecycle,accountUid){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP)invalidate()}
        val listener=FirebaseAuth.AuthStateListener{if(it.currentUser?.uid!=accountUid)invalidate()}
        lifecycle.addObserver(observer);auth.addAuthStateListener(listener)
        onDispose{lifecycle.removeObserver(observer);auth.removeAuthStateListener(listener);invalidate()}
    }
    OutlinedButton(enabled=job==null,onClick={
        response=null
        val token=++generation
        val pending=scope.launch(start=CoroutineStart.LAZY){
            fun guard(){
                if(token!=generation||auth.currentUser?.uid!=accountUid||
                    !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))throw CancellationException("Comparison context changed")
            }
            try{
                guard()
                val result=review(::guard)
                guard();response=result
            }finally{if(token==generation)job=null}
        }
        job=pending
        pending.start()
    }){Text(tr(labelFr,labelEn))}
    if(job!=null){
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick={invalidate()}){Text(tr("Annuler","Cancel"))}
    }
    response?.let{result->
        if(result.outcome==AndroidKnowledgeModel.Outcome.GENERATED){
            Text(tr("Priorités suggérées localement :","Locally suggested review priorities:"),fontSize=12.sp)
            result.checks.forEachIndexed{index,check->Text((index+1).toString()+". "+scanReviewCheckLabel(check,french),fontSize=12.sp)}
        }else Text(tr("IA locale indisponible ; comparaison d’origine conservée.","Local AI unavailable; original comparison retained."),fontSize=12.sp)
    }
}
