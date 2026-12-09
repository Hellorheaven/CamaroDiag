package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.ObdGmDpfServicePreflight
import com.camarodiag.gen5.data.obd.ObdChevroletCaptivaDpfPreflight
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import java.util.Locale

/** Offline worksheet. No adapter, ECU connection or command callback. */
@Composable
internal fun ObdGmDpfPreflightDialog(onClose:()->Unit) {
    val profile=ObdGmDpfServicePreflight
    val ghLabels=mapOf(
        "profile_applicability" to R.string.obd_gm_dpf_applicability,
        "active_dtcs" to R.string.obd_gm_dpf_dtcs,
        "battery_voltage" to R.string.obd_gm_dpf_battery,
        "engine_speed" to R.string.obd_gm_dpf_rpm,
        "egt_sensor_1" to R.string.obd_gm_dpf_egt1,
        "egt_sensor_2" to R.string.obd_gm_dpf_egt2,
        "coolant_sensor_1" to R.string.obd_gm_dpf_ect1,
        "pedals_released" to R.string.obd_gm_dpf_pedals,
        "park_and_parking_brake" to R.string.obd_gm_dpf_park,
        "fuel_level" to R.string.obd_gm_dpf_fuel,
        "service_procedure_indicated" to R.string.obd_gm_dpf_indicated,
        "workshop_safety" to R.string.obd_gm_dpf_safety,
        "fluid_levels" to R.string.obd_gm_dpf_fluids
    )
    val flags=remember { mutableStateMapOf<String,Boolean?>() }
    val fields=remember { mutableStateMapOf<String,String>() }
    var showCompletion by remember { mutableStateOf(false) }
    var captiva by remember { mutableStateOf(false) }
    val captivaLabels=mapOf(
        "profile_applicability" to R.string.obd_gm_dpf_applicability,
        "diagnostic_system_checked" to R.string.obd_captiva_diagnostic_system_checked,
        "coolant_level_correct" to R.string.obd_captiva_coolant_level_correct,
        "dtc_check_clear" to R.string.obd_captiva_dtc_check_clear,
        "mechanical_condition_clear" to R.string.obd_captiva_mechanical_condition_clear,
        "dpf_no_soot_leak" to R.string.obd_captiva_dpf_no_soot_leak,
        "workshop_safety" to R.string.obd_captiva_workshop_safety,
        "soot_mass_grams" to R.string.obd_captiva_soot_mass_grams
    )
    val labels=if(captiva)captivaLabels else ghLabels
    fun number(key:String)=fields[key]?.trim()?.replace(',','.')?.toDoubleOrNull()
    val dtcs=fields["active_dtcs"]?.trim()?.takeIf { it.isNotEmpty() }?.let {
        if(it.equals("NONE",true)||it.equals("AUCUN",true))emptySet()
        else it.uppercase(Locale.ROOT).split(Regex("[,;\\s]+")).toSet()
    }
    val ghResult=profile.assess(ObdGmDpfServicePreflight.Evidence(
        applicabilityConfirmed=flags["profile_applicability"]==true,
        activeDtcs=dtcs,batteryVolts=number("battery_voltage"),rpm=number("engine_speed"),
        egt1C=number("egt_sensor_1"),egt2C=number("egt_sensor_2"),ect1C=number("coolant_sensor_1"),
        pedalsReleased=flags["pedals_released"],parkedWithBrake=flags["park_and_parking_brake"],
        fuelPercent=number("fuel_level"),serviceProcedureIndicated=flags["service_procedure_indicated"],
        workshopSafetyVerified=flags["workshop_safety"],fluidLevelsVerified=flags["fluid_levels"]
    ))
    val captivaResult=ObdChevroletCaptivaDpfPreflight.assess(ObdChevroletCaptivaDpfPreflight.Evidence(
        applicabilityConfirmed=flags["profile_applicability"]==true,
        diagnosticSystemChecked=flags["diagnostic_system_checked"],
        coolantLevelCorrect=flags["coolant_level_correct"],
        dtcCheckClear=flags["dtc_check_clear"],
        mechanicalConditionClear=flags["mechanical_condition_clear"],
        dpfNoSootLeak=flags["dpf_no_soot_leak"],
        workshopSafety=flags["workshop_safety"],
        sootMassGrams=number("soot_mass_grams")
    ))
    val resultChecks=if(captiva)captivaResult.checks else ghResult.checks
    val allSatisfied=ghResult.allChecksSatisfied
    val flagKeys=if(captiva)captivaLabels.keys-"soot_mass_grams" else setOf("profile_applicability","pedals_released","park_and_parking_brake",
        "service_procedure_indicated","workshop_safety","fluid_levels")
    AlertDialog(
        onDismissRequest=onClose,
        title={Text(stringResource(R.string.obd_gm_dpf_title))},
        text={
            Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(8.dp)){
                TextButton(onClick={captiva=!captiva;flags.clear();fields.clear();showCompletion=false},modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(if(captiva)R.string.obd_captiva_switch_to_gh else R.string.obd_captiva_switch_to_captiva))
                }
                Text(stringResource(if(captiva)R.string.obd_captiva_scope else R.string.obd_gm_dpf_scope),color=TextMuted)
                Text(if(captiva)ObdChevroletCaptivaDpfPreflight.PROFILE else profile.PROFILE,color=TextMuted)
                for((key,label) in labels){
                    if(key in flagKeys){
                        val state=flags[key]
                        TextButton(onClick={flags[key]=when(state){null->true;true->false;false->null}},
                            modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(label)+" — "+stringResource(when(state){
                                true->R.string.obd_gm_dpf_yes
                                false->R.string.obd_gm_dpf_no
                                null->R.string.obd_gm_dpf_unknown
                            }))
                        }
                    }else{
                        OutlinedTextField(fields[key].orEmpty(),{fields[key]=it.take(256)},
                            label={Text(stringResource(label))},singleLine=true,
                            modifier=Modifier.fillMaxWidth())
                    }
                    val checked=resultChecks[key]?:ObdGmDpfServicePreflight.State.UNVERIFIED
                    Text(stringResource(when(checked){
                        ObdGmDpfServicePreflight.State.SATISFIED->R.string.obd_gm_dpf_satisfied
                        ObdGmDpfServicePreflight.State.NOT_SATISFIED->R.string.obd_gm_dpf_unsatisfied
                        ObdGmDpfServicePreflight.State.UNVERIFIED->R.string.obd_gm_dpf_unknown
                    }),color=if(checked==ObdGmDpfServicePreflight.State.NOT_SATISFIED)CamaroAmber else TextMuted)
                }
                if(captiva){
                    Text(stringResource(if(captivaResult.diagnosticChecksSatisfied)R.string.obd_captiva_diagnostic_normal
                        else R.string.obd_captiva_diagnostic_incomplete),color=CamaroAmber)
                }else Text(stringResource(if(allSatisfied)R.string.obd_gm_dpf_documentary_ready
                    else R.string.obd_gm_dpf_documentary_incomplete),color=CamaroAmber)
                if(!captiva)TextButton(onClick={showCompletion=!showCompletion},modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(if(showCompletion)R.string.obd_gm_dpf_completion_close
                        else R.string.obd_gm_dpf_completion_open))
                }
                if(!captiva&&showCompletion)ObdGmDpfCompletionContent(fields,flags)
                Text(stringResource(R.string.obd_gm_dpf_no_execution),color=CamaroAmber)
            }
        },
        confirmButton={TextButton(onClick=onClose){Text(stringResource(R.string.obd_dtc_help_close))}},
        dismissButton={TextButton(onClick={flags.clear();fields.clear();showCompletion=false}){
            Text(stringResource(R.string.obd_gm_dpf_reset))
        }}
    )
}
