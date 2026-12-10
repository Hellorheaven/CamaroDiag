package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.ObdMode08Definition
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import java.util.Locale

/** No device access. User-supplied records and distance are not authenticated. */
internal object ObdScrHistoryReviewInput {
    fun review(before:String,after:String,distance:String):ObdMode08Definition.ScrHistoryReview? {
        fun normalize(text:String):String? {
            if(text.length>128 || text.any { it !in "0123456789ABCDEFabcdef " })return null
            return text.replace(" ","").uppercase(Locale.ROOT).takeIf { it.length==30 }
        }
        val first=normalize(before)?:return null
        val second=normalize(after)?:return null
        if(distance.isEmpty()||distance.length>10||distance.any { it !in '0'..'9' })return null
        val km=distance.toIntOrNull()?:return null
        return ObdMode08Definition.reviewScrHistoryHex(first,second,km)
    }
}

@Composable
internal fun ObdScrHistoryReviewDialog(onClose:()->Unit) {
    var before by remember { mutableStateOf("") }
    var after by remember { mutableStateOf("") }
    var distance by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ObdMode08Definition.ScrHistoryReview?>(null) }
    var invalid by remember { mutableStateOf(false) }
    fun reset(){ result=null;invalid=false }
    AlertDialog(
        onDismissRequest=onClose,
        title={Text(stringResource(R.string.obd_scr_history_title))},
        text={
            Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(stringResource(R.string.obd_scr_history_scope),color=TextMuted)
                OutlinedTextField(before,{before=it.take(129);reset()},
                    label={Text(stringResource(R.string.obd_scr_history_before))},
                    modifier=Modifier.fillMaxWidth())
                OutlinedTextField(after,{after=it.take(129);reset()},
                    label={Text(stringResource(R.string.obd_scr_history_after))},
                    modifier=Modifier.fillMaxWidth())
                OutlinedTextField(distance,{distance=it.take(11);reset()},
                    singleLine=true,label={Text(stringResource(R.string.obd_scr_history_distance))},
                    modifier=Modifier.fillMaxWidth())
                Button(onClick={
                    result=ObdScrHistoryReviewInput.review(before,after,distance)
                    invalid=result==null
                },enabled=before.isNotBlank()&&after.isNotBlank()&&distance.isNotBlank(),
                    modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.obd_scr_history_review))
                }
                if(invalid)Text(stringResource(R.string.obd_scr_history_invalid),color=CamaroAmber)
                result?.let { review ->
                    val label=when(review.outcome){
                        "CONSISTENT_WITHIN_BLOCK"->R.string.obd_scr_history_same
                        "CONSISTENT_SINGLE_ROTATION"->R.string.obd_scr_history_one
                        "CONSISTENT_RETAINED_HISTORY"->R.string.obd_scr_history_retained
                        "ROTATION_UNVERIFIED"->R.string.obd_scr_history_no_overlap
                        "DISTANCE_COUNTER_MISMATCH"->R.string.obd_scr_history_distance_mismatch
                        "ACTIVE_COUNTER_MISMATCH"->R.string.obd_scr_history_counter_mismatch
                        "CURRENT_HISTORY_BITS_LOST"->R.string.obd_scr_history_lost
                        "OLDER_HISTORY_CHANGED"->R.string.obd_scr_history_older_changed
                        "STATIONARY_HISTORY_CHANGE_UNVERIFIED"->R.string.obd_scr_history_stationary
                        "INVALID_HISTORY_RECORD"->R.string.obd_scr_history_invalid_record
                        else->R.string.obd_scr_history_unverified
                    }
                    Text(stringResource(label))
                    SelectionContainer { Text(review.outcome,color=TextMuted) }
                    val transition=when(review.inducementTransition){
                        "OBSERVED_ACTIVE_TO_INACTIVE"->R.string.obd_scr_transition_deactivated
                        "OBSERVED_INACTIVE_TO_ACTIVE"->R.string.obd_scr_transition_activated
                        "OBSERVED_STILL_ACTIVE"->R.string.obd_scr_transition_active
                        "OBSERVED_STILL_INACTIVE"->R.string.obd_scr_transition_inactive
                        else->R.string.obd_scr_transition_unknown
                    }
                    Text(stringResource(transition))
                    Text(stringResource(R.string.obd_scr_history_declared_distance,review.declaredDistanceKm))
                    Text(stringResource(R.string.obd_scr_history_scope),color=CamaroAmber)
                }
            }
        },
        confirmButton={TextButton(onClick=onClose){Text(stringResource(R.string.obd_dtc_help_close))}}
    )
}
