package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Explicitly initiated on-device Gemini Nano review. Data packet contains
 * counters and booleans only; no GDS2 bytes, CAL/CVN or ECU identity.
 * No cloud fallback, vehicle operation, model download or persistent history.
 */
@Composable
internal fun GdsHistoryAiReviewPanel(
    first: GdsCalibrationHistoryPreview.Preview,
    second: GdsCalibrationHistoryPreview.Preview,
    authorizedAccountUid: String?
) {
    if (authorizedAccountUid.isNullOrBlank()) return
    if (KnowledgeScanModel.prepareGdsHistoryComparison(first, second) == null) return
    // The same raw bytes can be explicitly interpreted under different
    // candidate layouts or byte orders. Keep local model state scoped to
    // the interpretation as well as the account and raw fingerprints.
    key(authorizedAccountUid, first.payloadSha256, second.payloadSha256,
        first.layout, first.byteOrder, second.layout, second.byteOrder) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val scope = rememberCoroutineScope()
        var availability by remember { mutableStateOf<AndroidKnowledgeModel.Availability?>(null) }
        var result by remember { mutableStateOf<AndroidKnowledgeModel.ScanReviewResult?>(null) }
        var checking by remember { mutableStateOf(false) }
        var activeJob by remember { mutableStateOf<Job?>(null) }
        val uid = authorizedAccountUid
        fun assertCurrent() {
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
                FirebaseAuth.getInstance().currentUser?.uid != uid
            ) throw CancellationException("GDS2 review session no longer current")
        }
        DisposableEffect(uid, first.payloadSha256, second.payloadSha256,
            first.layout, first.byteOrder, second.layout, second.byteOrder, lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) {
                    activeJob?.cancel()
                    result = null
                    availability = null
                    // Do not reopen the buttons until the cancelled coroutine
                    // has run its finally block and released the model slot.
                }
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                activeJob?.cancel()
                result = null
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.gds_ai_warning))
            OutlinedButton(onClick = {
                if (!checking) {
                    checking = true
                    result = null
                    activeJob = scope.launch {
                        try {
                            assertCurrent()
                            val status = AndroidKnowledgeModel.status(::assertCurrent)
                            assertCurrent()
                            availability = status
                        } catch (_: CancellationException) {
                            availability = null
                        } finally {
                            checking = false
                            activeJob = null
                        }
                    }
                }
            }, enabled = !checking, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gds_ai_check))
            }
            Text(stringResource(
                when (availability) {
                    AndroidKnowledgeModel.Availability.AVAILABLE -> R.string.gds_ai_available
                    null -> R.string.gds_ai_not_checked
                    else -> R.string.gds_ai_unavailable
                }
            ))
            if (availability == AndroidKnowledgeModel.Availability.AVAILABLE) {
                OutlinedButton(onClick = {
                    if (!checking) {
                        checking = true
                        result = null
                        activeJob = scope.launch {
                            try {
                                assertCurrent()
                                val review = AndroidKnowledgeModel.reviewGdsHistory(first, second, ::assertCurrent)
                                assertCurrent()
                                result = review
                            } catch (_: CancellationException) {
                                result = null
                            } finally {
                                checking = false
                                activeJob = null
                            }
                        }
                    }
                }, enabled = !checking, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.gds_ai_review))
                }
            }
            result?.let { review ->
                if (review.outcome == AndroidKnowledgeModel.Outcome.GENERATED) {
                    review.checks.forEach { check ->
                        val label = when (check) {
                            KnowledgeScanModel.Check.DOCUMENTATION -> R.string.gds_ai_documentation
                            KnowledgeScanModel.Check.MISSING_MEASUREMENTS -> R.string.gds_ai_missing
                            KnowledgeScanModel.Check.COMPARE_CONDITIONS -> R.string.gds_ai_conditions
                            else -> R.string.gds_ai_unavailable
                        }
                        Text(stringResource(label))
                    }
                } else {
                    Text(stringResource(R.string.gds_ai_unavailable))
                }
            }
        }
    }
}
