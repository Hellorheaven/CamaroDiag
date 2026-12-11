package com.camarodiag.gen5.knowledge

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Bibliographic browsing and explicitly selected local comparison only. */
@Composable
internal fun KnowledgeAssetDialog(corpus:KnowledgeCorpus,initial:KnowledgeContext,signed:Boolean,french:Boolean,close:()->Unit){
    fun tr(fr:String,en:String)=if(french)fr else en
    val context=LocalContext.current.applicationContext
    val uid=FirebaseAuth.getInstance().currentUser?.uid
    val client=remember(uid,context){uid?.let{KnowledgeSyncClient(FirebaseKnowledgeReleaseAccess(it),RemoteKnowledgeStore(context,it))}}
    var make by remember{mutableStateOf(initial.make)};var model by remember{mutableStateOf(initial.model)}
    var year by remember{mutableStateOf(initial.year?.toString().orEmpty())};var fuel by remember{mutableStateOf("")}
    var kind by remember{mutableStateOf<String?>(null)}
    var selected by remember{mutableStateOf<AssetBinding?>(null)}
    var result by remember{mutableStateOf<AssetComparison?>(null)};var failed by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val binding=selected
        if(uri!=null&&signed&&binding!=null&&client!=null&&!busy){
            busy=true;result=null;failed=false
            scope.launch{
                try{result=withContext(Dispatchers.IO){
                    check(FirebaseAuth.getInstance().currentUser?.uid==uid)
                    val ioContext=currentCoroutineContext()
                    val guard:()->Unit={ioContext.ensureActive();check(FirebaseAuth.getInstance().currentUser?.uid==uid)}
                    val observed=context.contentResolver.openInputStream(uri)?.use{KnowledgeAssetDownload.readLocal(it,guard)}?:error("File unavailable")
                    try{client.compareAsset(binding.id,corpus.revision,observed,guard)}finally{observed.fill(0)}
                }}catch(e:CancellationException){throw e}catch(_:Exception){failed=true}finally{busy=false}
            }
        }else selected=null
    }
    val validYear=year.isBlank()||year.toIntOrNull()?.let{it in 1886..2100}==true
    val rows=remember(corpus,make,model,year,fuel,kind){if(validYear)corpus.assets.browse(make,model,year.toIntOrNull(),fuel,kind,30)else emptyList()}
    AlertDialog(onDismissRequest={if(!busy)close()},title={Text(tr("Bibliothèque ECU","ECU library"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(tr("Références documentaires uniquement : aucune compatibilité d’écriture garantie.","Documentary references only: no write compatibility guarantee."),fontSize=12.sp)
            OutlinedTextField(make,{make=it.take(80)},label={Text(tr("Marque","Make"))},singleLine=true,enabled=!busy)
            OutlinedTextField(model,{model=it.take(100)},label={Text(tr("Modèle","Model"))},singleLine=true,enabled=!busy)
            OutlinedTextField(year,{year=it.take(4)},label={Text(tr("Année (facultative)","Year (optional)"))},singleLine=true,enabled=!busy,isError=!validYear)
            OutlinedTextField(fuel,{fuel=it.take(60)},label={Text(tr("Carburant (code corpus, ex. gasoline)","Fuel (corpus code, e.g. gasoline)"))},singleLine=true,enabled=!busy)
            for((value,label) in listOf(null to tr("Tous","All"),"firmware" to "Firmware","calibration" to tr("Cartographie","Calibration"),"calibration_definition" to tr("Définitions de cartographie","Calibration definitions"),"diagnostic_definition" to tr("Définitions diagnostic","Diagnostic definitions"),"memory_layout" to tr("Organisation mémoire","Memory layout"))){
                FilterChip(selected=kind==value,onClick={kind=value},label={Text(label)},enabled=!busy)
            }
            if(!signed)Text(tr("Import privé : comparaison distante désactivée.","Private import: remote comparison disabled."),fontSize=12.sp)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(failed)Text(tr("Comparaison indisponible : vérifiez la connexion, la version du corpus et la taille du fichier.","Comparison unavailable: check connectivity, corpus version and file size."),color=MaterialTheme.colorScheme.error)
            result?.let{r->
                Text(tr("Comparaison locale","Local comparison"),fontWeight=FontWeight.Bold)
                Text(selected?.id.orEmpty(),fontSize=10.sp)
                Text(tr("Référence : ${r.referenceSize} octets ; capture : ${r.observedSize} octets. Octets différents sur la partie commune : ${r.changedBytes}, plages : ${r.changedRanges}.","Reference: ${r.referenceSize} bytes; capture: ${r.observedSize} bytes. Different bytes in common length: ${r.changedBytes}, ranges: ${r.changedRanges}."))
                Text(if(r.identical)tr("Identiques octet par octet.","Byte-for-byte identical.")else tr("Fichiers différents.","Different files."))
            }
            if(rows.isEmpty())Text(tr("Aucune référence dans ce périmètre.","No reference in this scope."))
            if(rows.size==30)Text(tr("30 premiers résultats : affinez les filtres.","First 30 results: refine filters."),fontSize=12.sp)
            for(row in rows){val r=row.reference;val v=row.variant
                HorizontalDivider();Text("${v.make} / ${v.model} / ${v.from}–${v.to} / ${v.fuels.joinToString().ifBlank{tr("inconnu","unknown")}}",fontWeight=FontWeight.SemiBold)
                Text("${r.manufacturer} ${r.family} · ${r.module} · ${r.kind} · ${r.format}")
                Text("HW: ${r.hardware?:"?"} · SW: ${r.software?:"?"} · OS: ${r.os?:"?"}",fontSize=12.sp)
                Text(r.calibrations.joinToString(" · "){"CAL ${it.first} / CVN ${it.second?:"?"}"},fontSize=11.sp)
                Text("${r.origin} · ${r.sourceIds.joinToString()}",fontSize=11.sp)
                if(row.bindings.isEmpty())Text(tr("Référence seule, aucun binaire disponible.","Reference only, no binary available."),fontSize=12.sp)
                for(b in row.bindings){val obj=corpus.assets.objectFor(b.id)
                    Text("${obj.size} B · ${obj.sha256.take(16)}…",fontSize=11.sp)
                    OutlinedButton(enabled=signed&&client!=null&&!busy&&obj.size<=KnowledgeAssetDownload.MOBILE_MAX,onClick={selected=b;result=null;failed=false;picker.launch(arrayOf("application/octet-stream","application/zip","*/*"))}){Text(tr("Comparer avec un fichier local","Compare with local file"))}
                    if(obj.size>KnowledgeAssetDownload.MOBILE_MAX)Text(tr("Fichier supérieur à 16 Mio : utiliser le client PC.","File exceeds 16 MiB: use the desktop client."),fontSize=12.sp)
                }
            }
        }
    },confirmButton={TextButton(enabled=!busy,onClick=close){Text(tr("Fermer","Close"))}})
}
