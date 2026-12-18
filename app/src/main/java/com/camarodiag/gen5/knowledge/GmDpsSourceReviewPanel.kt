package com.camarodiag.gen5.knowledge

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.CalibrationFileInspector
import com.camarodiag.gen5.data.obd.DpsConfigurationDocumentReview
import com.camarodiag.gen5.data.obd.DpsFlexFuelCandidateReview
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** User-selected local GM DPS sample review. No provider URI, file name,
 * raw bytes, full XML text or utility instructions are retained. The bounded
 * numeric literals and source fingerprint are local UI evidence only; only
 * detached counts are sent to the documentary explanation. */
@Composable
internal fun GmDpsSourceReviewPanel(
    enabled:Boolean, accountScope:String?,
    onExplain:(KnowledgeAssetChatEvidence)->Unit,
    onBusyChange:(Boolean)->Unit={}
) {
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var busy by remember { mutableStateOf(false) }
    var pickerPending by remember { mutableStateOf(false) }
    var pickerAccount by remember { mutableStateOf<String?>(null) }
    var selectedEvidence by remember { mutableStateOf<KnowledgeAssetChatEvidence.GmDpsSource?>(null) }
    var localDocument by remember { mutableStateOf<DpsConfigurationDocumentReview.Report?>(null) }
    var failed by remember { mutableStateOf(false) }
    var inspectionJob by remember { mutableStateOf<Job?>(null) }
    // The local review belongs to this visible, authorized panel. A pending
    // document read must not publish metadata after navigation or a license
    // change, even when the file provider is slow to return bytes.
    DisposableEffect(lifecycle, accountScope) {
        fun clearLocalReview(clearPicker: Boolean) {
            inspectionJob?.cancel()
            inspectionJob = null
            if (clearPicker) {
                pickerPending = false
                pickerAccount = null
            }
            selectedEvidence = null
            localDocument = null
            failed = false
            busy = false
            onBusyChange(false)
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) clearLocalReview(clearPicker = false)
            if (event == Lifecycle.Event.ON_DESTROY) clearLocalReview(clearPicker = true)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            clearLocalReview(clearPicker = true)
        }
    }
    LaunchedEffect(enabled, accountScope) {
        if (!enabled) {
            inspectionJob?.cancel()
            inspectionJob = null
            selectedEvidence = null
            localDocument = null
            failed = false
            busy = false
        }
    }
    LaunchedEffect(busy){onBusyChange(busy)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri ->
        // Opening Android's system picker may stop the host Activity; that
        // does not invalidate a still-pending selection for this same account.
        val admitted = pickerPending && pickerAccount == accountScope &&
            FirebaseAuth.getInstance().currentUser?.uid == accountScope
        pickerPending = false
        pickerAccount = null
        if(uri!=null && admitted && !busy && enabled){
            busy=true;failed=false;selectedEvidence=null;localDocument=null
            inspectionJob = scope.launch {
                try{
                    val inspected=withContext(Dispatchers.IO){
                        val operationContext=currentCoroutineContext()
                        val guard:()->Unit={
                            operationContext.ensureActive()
                            if (FirebaseAuth.getInstance().currentUser?.uid != accountScope)
                                throw CancellationException("DPS review account changed")
                        }
                        guard()
                        val name = context.contentResolver.query(
                            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                        )?.use { cursor ->
                            if(cursor.moveToFirst())cursor.getString(0) else null
                        } ?: error("No file name")
                        val bytes=context.contentResolver.openInputStream(uri)?.use { stream ->
                            // A ByteArrayOutputStream retains an additional OEM
                            // data copy even after the inspected array is wiped.
                            // Use one bounded scratch buffer and wipe that too.
                            val limit=512*1024
                            val scratch=ByteArray(limit+1)
                            try {
                                var size=0
                                var emptyReads=0
                                while (true) {
                                    guard()
                                    val n=stream.read(scratch,size,scratch.size-size)
                                    if (n<0) break
                                    if (n==0) {
                                        // Broken document providers can return zero
                                        // indefinitely. Bound repeated empty reads.
                                        // The guard remains cancellation-aware.
                                        require(++emptyReads<=16) { "GM DPS provider made no read progress" }
                                        continue
                                    }
                                    emptyReads=0
                                    size+=n
                                    require(size<=limit) { "GM DPS source exceeds bounded local review" }
                                }
                                scratch.copyOf(size)
                            } finally {
                                scratch.fill(0)
                            }
                        }?:error("No file content")
                        try {
                            guard()
                            val report=CalibrationFileInspector.inspect(name,bytes,guard)
                            KnowledgeAssetChatEvidence.gmDpsSource(report) to report.gmDpsDocumentEvidence
                        } finally {
                            bytes.fill(0)
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (FirebaseAuth.getInstance().currentUser?.uid != accountScope)
                        throw CancellationException("DPS review account changed")
                    if (enabled) {
                        selectedEvidence=inspected.first
                        localDocument=inspected.second
                    }
                }catch(cancelled:CancellationException){throw cancelled}
                catch(_:Exception){if(enabled)failed=true}
                finally{
                    // A cancelled, older picker read must never clear the busy
                    // state or handle of a newer inspection after re-enabling.
                    if (inspectionJob === currentCoroutineContext()[Job]) {
                        busy=false
                        inspectionJob=null
                    }
                }
            }
        }
    }
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(stringResource(R.string.gm_dps_review_title),
            fontWeight=FontWeight.Bold)
        Text(stringResource(R.string.gm_dps_review_notice),fontSize=12.sp)
        OutlinedButton(onClick={
            selectedEvidence=null;localDocument=null;failed=false
            pickerPending=true
            pickerAccount=accountScope
            try {
                picker.launch(arrayOf("application/zip","application/xml",
                    "text/xml","application/octet-stream","*/*"))
            } catch (_:Exception) {
                pickerPending=false
                pickerAccount=null
                failed=true
            }
        },enabled=enabled&&!busy&&!pickerPending,modifier=Modifier.fillMaxWidth()){
            Text(stringResource(R.string.gm_dps_review_pick))
        }
        if(busy) CircularProgressIndicator()
        if(failed) Text(stringResource(R.string.gm_dps_review_failed),fontSize=12.sp)
        localDocument?.let { document ->
            // Deliberately local UI only. The detached chat evidence contains counts, never these literals or fingerprint.
            Text(stringResource(R.string.gm_dps_document_notice),fontSize=12.sp)
            Text(stringResource(R.string.gm_dps_document_counts,document.elements,document.numericFields.size),fontSize=12.sp)
            Text("SHA-256: ${document.sourceSha256}",fontSize=10.sp)
            var page by remember(document){mutableStateOf(0)}
            document.numericFields.drop(page*25).take(25).forEach { field ->
                Text("${field.element}: ${field.literal} · #${field.elementOrdinal} / #${field.parentOrdinal ?: 0} · L${field.line}",fontSize=11.sp)
            }
            if(document.numericFields.size>25){
                OutlinedButton(onClick={page--},enabled=page>0){Text(stringResource(R.string.gm_trace_previous))}
                OutlinedButton(onClick={page++},enabled=(page+1)*25<document.numericFields.size){Text(stringResource(R.string.gm_trace_next))}
            }
            if(document.numericFieldsTruncated)Text(stringResource(R.string.gm_dps_document_truncated),fontSize=12.sp)
            val comparison=remember(document){DpsFlexFuelCandidateReview.inspect(document)}
            comparison?.let { review ->
                Text(stringResource(R.string.gm_dps_candidate_title),fontWeight=FontWeight.Bold)
                Text(stringResource(R.string.gm_dps_candidate_notice),fontSize=12.sp)
                Text(stringResource(R.string.gm_dps_candidate_count,review.matches.size),fontSize=12.sp)
                var matchPage by remember(review){mutableStateOf(0)}
                review.matches.drop(matchPage*10).take(10).forEach { match ->
                    val did=match.candidateDid.toString(16).uppercase(java.util.Locale.ROOT).padStart(4,'0')
                    val notation=when(match.notation){
                        DpsFlexFuelCandidateReview.Notation.EXPLICIT_HEX -> R.string.gm_dps_candidate_explicit_hex
                        DpsFlexFuelCandidateReview.Notation.BARE_HEX -> R.string.gm_dps_candidate_bare_hex
                        DpsFlexFuelCandidateReview.Notation.POSSIBLE_DECIMAL -> R.string.gm_dps_candidate_possible_decimal
                        DpsFlexFuelCandidateReview.Notation.POSSIBLE_HEX -> R.string.gm_dps_candidate_possible_hex
                    }
                    Text("0x$did · "+match.declaration.literal+" · "+stringResource(notation)+
                        " · #"+match.declaration.elementOrdinal+" / #"+(match.declaration.parentOrdinal ?: 0)+
                        " · L"+match.declaration.line,fontSize=11.sp)
                    Text(stringResource(R.string.gm_dps_candidate_lengths,
                        match.sameParentLengths.joinToString { it.literal }.ifEmpty { "—" }),fontSize=11.sp)
                    Text(stringResource(R.string.gm_dps_candidate_sections,
                        match.declaration.sections.joinToString(" / ") { "${it.kind.name} #${it.ordinal}" }.ifEmpty { "—" }),fontSize=11.sp)
                    Text(stringResource(R.string.gm_dps_candidate_section_addresses,
                        match.sameSectionAddresses.joinToString { "${it.literal} #${it.elementOrdinal}" }.ifEmpty { "—" }),fontSize=11.sp)
                    if(match.lengthLiteralsTruncated || match.addressLiteralsTruncated)
                        Text(stringResource(R.string.gm_dps_candidate_truncated),fontSize=11.sp)
                }
                if(review.matches.size>10){
                    OutlinedButton(onClick={matchPage--},enabled=matchPage>0){Text(stringResource(R.string.gm_trace_previous))}
                    OutlinedButton(onClick={matchPage++},enabled=(matchPage+1)*10<review.matches.size){Text(stringResource(R.string.gm_trace_next))}
                }
                if(review.truncated)Text(stringResource(R.string.gm_dps_candidate_truncated),fontSize=12.sp)
            }
        }
        selectedEvidence?.let{ result ->
            Text(stringResource(R.string.gm_dps_review_kind, result.kind.name),
                fontSize=12.sp)
            if(result.schemaVersion!=null)
                Text(stringResource(R.string.gm_dps_review_xsd, result.schemaVersion),
                    fontSize=12.sp)
            OutlinedButton(onClick={onExplain(result)},enabled=enabled&&!busy,
                modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.gm_dps_review_explain))
            }
        }
    }
}
