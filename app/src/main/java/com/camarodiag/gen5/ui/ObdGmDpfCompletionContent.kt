package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.ObdGmDpfServicePreflight
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import java.time.Instant
import java.util.Locale

/** Explicit documentary inputs. No timestamps or identity fields are invented
 * by the worksheet, and there is no connection or command callback. */
internal fun gmDpfCompletionSample(fields:Map<String,String>,prefix:String):
    ObdGmDpfServicePreflight.CompletionSample? {
    fun field(key:String)=fields["${prefix}_$key"].orEmpty().trim()
    val timestamp=runCatching { Instant.parse(field("captured_at")).toEpochMilli() }.getOrNull()
        ?:return null
    val count=field("count").toLongOrNull()?:return null
    return ObdGmDpfServicePreflight.CompletionSample(
        vin=field("vin").uppercase(Locale.ROOT),
        ecuIdentity=field("ecu"),calibrationId=field("calibration"),
        capturedAtMs=timestamp,completedRegenerations=count)
}

@Composable
internal fun ObdGmDpfCompletionContent(
    fields:MutableMap<String,String>,
    flags:MutableMap<String,Boolean?>
) {
    Text(stringResource(R.string.obd_gm_dpf_completion_scope),color=TextMuted)
    if(flags["profile_applicability"]!=true){
        Text(stringResource(R.string.obd_gm_dpf_completion_applicability),color=CamaroAmber)
        return
    }
    val sampleLabels=mapOf(
        "vin" to R.string.obd_gm_dpf_sample_vin,
        "ecu" to R.string.obd_gm_dpf_sample_ecu,
        "calibration" to R.string.obd_gm_dpf_sample_calibration,
        "captured_at" to R.string.obd_gm_dpf_sample_time,
        "count" to R.string.obd_gm_dpf_sample_count
    )
    for((prefix,title) in listOf(
        "before" to R.string.obd_gm_dpf_before,
        "after" to R.string.obd_gm_dpf_after
    )){
        Text(stringResource(title))
        for((key,label) in sampleLabels){
            val fieldKey="${prefix}_$key"
            OutlinedTextField(fields[fieldKey].orEmpty(),{fields[fieldKey]=it.take(256)},
                label={Text(stringResource(label))},singleLine=true,
                modifier=Modifier.fillMaxWidth())
        }
    }
    val timeLabels=mapOf("regeneration_completed_at" to R.string.obd_gm_dpf_regeneration_completed_at,
        "p2002_check_started_at" to R.string.obd_gm_dpf_p2002_check_started_at,
        "ignition_off_at" to R.string.obd_gm_dpf_ignition_off_at,
        "ignition_on_at" to R.string.obd_gm_dpf_ignition_on_at)
    for((key,label) in timeLabels){
        OutlinedTextField(fields[key].orEmpty(),{fields[key]=it.take(256)},
            label={Text(stringResource(label))},singleLine=true,modifier=Modifier.fillMaxWidth())
    }
    fun timestamp(key:String)=runCatching { Instant.parse(fields[key].orEmpty().trim()).toEpochMilli() }.getOrNull()
    val checkLabels=mapOf(
        "procedure_completed" to R.string.obd_gm_dpf_procedure_completed,
        "p2002_verification" to R.string.obd_gm_dpf_p2002_verification,
        "post_service_fluid_levels" to R.string.obd_gm_dpf_post_fluids
    )
    for((key,label) in checkLabels){
        val state=flags[key]
        TextButton(onClick={flags[key]=when(state){null->true;true->false;false->null}},
            modifier=Modifier.fillMaxWidth()){
            Text(stringResource(label)+" — "+stringResource(when(state){
                true->R.string.obd_gm_dpf_yes
                false->R.string.obd_gm_dpf_no
                null->R.string.obd_gm_dpf_unknown
            }))
        }
    }
    val result=ObdGmDpfServicePreflight.assessCompletion(
        ObdGmDpfServicePreflight.CompletionEvidence(
            before=gmDpfCompletionSample(fields,"before"),
            after=gmDpfCompletionSample(fields,"after"),
            procedureCompleted=flags["procedure_completed"],
            p2002VerificationPassed=flags["p2002_verification"],
            postServiceFluidLevelsVerified=flags["post_service_fluid_levels"],
            regenerationCompletedAtMs=timestamp("regeneration_completed_at"),
            p2002CheckStartedAtMs=timestamp("p2002_check_started_at"),
            ignitionOffAtMs=timestamp("ignition_off_at"),ignitionOnAtMs=timestamp("ignition_on_at")
        )
    )
    Text(stringResource(when(result.counterState){
        "INCREASED_BY_ONE"->R.string.obd_gm_dpf_counter_one
        "UNCHANGED"->R.string.obd_gm_dpf_counter_unchanged
        "COUNTER_DECREASED"->R.string.obd_gm_dpf_counter_decreased
        "UNEXPECTED_INCREMENT"->R.string.obd_gm_dpf_counter_unexpected
        "SCOPE_MISMATCH"->R.string.obd_gm_dpf_counter_scope
        "ORDER_UNVERIFIED"->R.string.obd_gm_dpf_counter_order
        else->R.string.obd_gm_dpf_counter_unknown
    }),color=TextMuted)
    Text(stringResource(R.string.obd_gm_dpf_p2002_timing)+" — "+stringResource(when(result.checks["p2002_timing"]){
        ObdGmDpfServicePreflight.State.SATISFIED->R.string.obd_gm_dpf_satisfied
        ObdGmDpfServicePreflight.State.NOT_SATISFIED->R.string.obd_gm_dpf_unsatisfied
        else->R.string.obd_gm_dpf_unknown
    }),color=TextMuted)
    Text(stringResource(R.string.obd_gm_dpf_ignition_cycle)+" — "+stringResource(when(result.checks["ignition_off_cycle"]){
        ObdGmDpfServicePreflight.State.SATISFIED->R.string.obd_gm_dpf_satisfied
        ObdGmDpfServicePreflight.State.NOT_SATISFIED->R.string.obd_gm_dpf_unsatisfied
        else->R.string.obd_gm_dpf_unknown
    }),color=TextMuted)
    Text(stringResource(if(result.documentaryChecksSatisfied)R.string.obd_gm_dpf_completion_consistent
        else R.string.obd_gm_dpf_completion_incomplete),color=CamaroAmber)
}
