package com.camarodiag.gen5.knowledge

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import java.util.Locale

/** Static, non-personal application documentation. Resource IDs stay compiled
 * for offline support. No access to commands, permissions, sessions or captures. */
internal object KnowledgeApplicationHelp {
    internal data class Resource(val key:String,val body:Int)
    val resources=listOf(
        Resource("adapter_vxdiag_profiles_hint",R.string.adapter_vxdiag_profiles_hint),
        Resource("cal_engine_profiles_hint",R.string.cal_engine_profiles_hint),
        Resource("cal_expert_identity_notice",R.string.cal_expert_identity_notice),
        Resource("cal_file_inspection_hint",R.string.cal_file_inspection_hint),
        Resource("cal_j2534_security_notice",R.string.cal_j2534_security_notice),
        Resource("cal_live_memory_notice",R.string.cal_live_memory_notice),
        Resource("cal_live_memory_partial_notice",R.string.cal_live_memory_partial_notice),
        Resource("cal_native_catalog_explanation",R.string.cal_native_catalog_explanation),
        Resource("cal_obd_mode09_explanation",R.string.cal_obd_mode09_explanation),
        Resource("cal_obdb_catalog_explanation",R.string.cal_obdb_catalog_explanation),
        Resource("cal_phz_notice",R.string.cal_phz_notice),
        Resource("cal_recovery_folder_hint",R.string.cal_recovery_folder_hint),
        Resource("cal_table_editing_notice",R.string.cal_table_editing_notice),
        Resource("cal_table_import_hint",R.string.cal_table_import_hint),
        Resource("cal_trace_description",R.string.cal_trace_description),
        Resource("cal_uds_transport_hint",R.string.cal_uds_transport_hint),
        Resource("cal_workspace_navigation_hint",R.string.cal_workspace_navigation_hint),
        Resource("can_console_input_hint",R.string.can_console_input_hint),
        Resource("can_export_recent_notice",R.string.can_export_recent_notice),
        Resource("can_monitor_format_notice",R.string.can_monitor_format_notice),
        Resource("can_sniffer_description",R.string.can_sniffer_description),
        Resource("can_sniffer_stn_filter_notice",R.string.can_sniffer_stn_filter_notice),
        Resource("can_trace_data_hint",R.string.can_trace_data_hint),
        Resource("can_trace_id_hint",R.string.can_trace_id_hint),
        Resource("can_trace_id_width_hint",R.string.can_trace_id_width_hint),
        Resource("control_hvac_status",R.string.control_hvac_status),
        Resource("control_bcm_probe_notice",R.string.control_bcm_probe_notice),
        Resource("control_door_locks_explanation",R.string.control_door_locks_explanation),
        Resource("control_evap_notice",R.string.control_evap_notice),
        Resource("control_gm_body_notice",R.string.control_gm_body_notice),
        Resource("control_horn_explanation",R.string.control_horn_explanation),
        Resource("control_lights_explanation",R.string.control_lights_explanation),
        Resource("control_mirrors_explanation",R.string.control_mirrors_explanation),
        Resource("control_no_actuation_notice",R.string.control_no_actuation_notice),
        Resource("control_remote_start_explanation",R.string.control_remote_start_explanation),
        Resource("control_sunroof_explanation",R.string.control_sunroof_explanation),
        Resource("control_trunk_explanation",R.string.control_trunk_explanation),
        Resource("control_windows_explanation",R.string.control_windows_explanation),
        Resource("dtc_clear_description",R.string.dtc_clear_description),
        Resource("flexfuel_archive_comparison_notice",R.string.flexfuel_archive_comparison_notice),
        Resource("flexfuel_archive_integrity_notice",R.string.flexfuel_archive_integrity_notice),
        Resource("flexfuel_archive_notice",R.string.flexfuel_archive_notice),
        Resource("flexfuel_archive_phz_notice",R.string.flexfuel_archive_phz_notice),
        Resource("flexfuel_archive_working_notice",R.string.flexfuel_archive_working_notice),
        Resource("flexfuel_context_endpoint_notice",R.string.flexfuel_context_endpoint_notice),
        Resource("flexfuel_context_notice",R.string.flexfuel_context_notice),
        Resource("flexfuel_endpoint_notice",R.string.flexfuel_endpoint_notice),
        Resource("flexfuel_fueltype_notice",R.string.flexfuel_fueltype_notice),
        Resource("flexfuel_identity_audit_notice",R.string.flexfuel_identity_audit_notice),
        Resource("flexfuel_identity_delta_notice",R.string.flexfuel_identity_delta_notice),
        Resource("flexfuel_knowledge_local_notice",R.string.flexfuel_knowledge_local_notice),
        Resource("flexfuel_knowledge_notice",R.string.flexfuel_knowledge_notice),
        Resource("flexfuel_lfx2012_readonly_testing_notice",R.string.flexfuel_lfx2012_readonly_testing_notice),
        Resource("flexfuel_os_audit_notice",R.string.flexfuel_os_audit_notice),
        Resource("flexfuel_recovery_notice",R.string.flexfuel_recovery_notice),
        Resource("functional_account_checks_hint",R.string.functional_account_checks_hint),
        Resource("functional_quick_individual_hint",R.string.functional_quick_individual_hint),
        Resource("guide_about_body",R.string.guide_about_body),
        Resource("guide_adapter_advanced_body",R.string.guide_adapter_advanced_body),
        Resource("guide_adapter_basic_body",R.string.guide_adapter_basic_body),
        Resource("guide_adapter_doip_body",R.string.guide_adapter_doip_body),
        Resource("guide_adapter_j2534_body",R.string.guide_adapter_j2534_body),
        Resource("guide_adapter_native_body",R.string.guide_adapter_native_body),
        Resource("guide_adapter_stn_body",R.string.guide_adapter_stn_body),
        Resource("guide_can_body",R.string.guide_can_body),
        Resource("guide_clone_description",R.string.guide_clone_description),
        Resource("guide_codes_body",R.string.guide_codes_body),
        Resource("guide_connect_step_body",R.string.guide_connect_step_body),
        Resource("guide_live_body",R.string.guide_live_body),
        Resource("guide_maps_body",R.string.guide_maps_body),
        Resource("guide_mileage_body",R.string.guide_mileage_body),
        Resource("guide_modules_body",R.string.guide_modules_body),
        Resource("guide_mxplus_description",R.string.guide_mxplus_description),
        Resource("guide_safety_body",R.string.guide_safety_body),
        Resource("guide_scan_step_body",R.string.guide_scan_step_body),
        Resource("guide_tests_body",R.string.guide_tests_body),
        Resource("guide_updates_body",R.string.guide_updates_body),
        Resource("guide_vehicle_step_body",R.string.guide_vehicle_step_body),
        Resource("guide_vlinker_description",R.string.guide_vlinker_description),
        Resource("live_recording_notice",R.string.live_recording_notice),
        Resource("live_pid_abs_load",R.string.live_pid_abs_load),
        Resource("live_pid_abs_tps_b",R.string.live_pid_abs_tps_b),
        Resource("live_pid_abs_tps_c",R.string.live_pid_abs_tps_c),
        Resource("live_pid_ambient",R.string.live_pid_ambient),
        Resource("live_pid_app_d",R.string.live_pid_app_d),
        Resource("live_pid_app_e",R.string.live_pid_app_e),
        Resource("live_pid_app_f",R.string.live_pid_app_f),
        Resource("live_pid_bat",R.string.live_pid_bat),
        Resource("live_pid_cmd_tps",R.string.live_pid_cmd_tps),
        Resource("live_pid_ect",R.string.live_pid_ect),
        Resource("live_pid_eq_ratio",R.string.live_pid_eq_ratio),
        Resource("live_pid_ethanol",R.string.live_pid_ethanol),
        Resource("live_pid_fuel_press",R.string.live_pid_fuel_press),
        Resource("live_pid_fuel_system_status",R.string.live_pid_fuel_system_status),
        Resource("live_pid_hybrid_bat_life",R.string.live_pid_hybrid_bat_life),
        Resource("live_pid_iat",R.string.live_pid_iat),
        Resource("live_pid_load",R.string.live_pid_load),
        Resource("live_pid_ltft",R.string.live_pid_ltft),
        Resource("live_pid_ltft_b2",R.string.live_pid_ltft_b2),
        Resource("live_pid_maf",R.string.live_pid_maf),
        Resource("live_pid_map",R.string.live_pid_map),
        Resource("live_pid_o2_b1s1",R.string.live_pid_o2_b1s1),
        Resource("live_pid_o2_b1s2",R.string.live_pid_o2_b1s2),
        Resource("live_pid_o2_b1s3",R.string.live_pid_o2_b1s3),
        Resource("live_pid_o2_b1s4",R.string.live_pid_o2_b1s4),
        Resource("live_pid_odometer",R.string.live_pid_odometer),
        Resource("live_pid_rel_tps",R.string.live_pid_rel_tps),
        Resource("live_pid_rpm",R.string.live_pid_rpm),
        Resource("live_pid_speed",R.string.live_pid_speed),
        Resource("live_pid_stft",R.string.live_pid_stft),
        Resource("live_pid_stft_b2",R.string.live_pid_stft_b2),
        Resource("live_pid_throttle",R.string.live_pid_throttle),
        Resource("live_pid_timing",R.string.live_pid_timing),
        Resource("live_pid_wbo2_b1s1",R.string.live_pid_wbo2_b1s1),
        Resource("live_pid_wbo2_b1s2",R.string.live_pid_wbo2_b1s2),
        Resource("live_pid_wbo2_b2s1",R.string.live_pid_wbo2_b2s1),
        Resource("live_pid_wbo2_b2s2",R.string.live_pid_wbo2_b2s2),
        Resource("live_pid_wbo2_i_b1s1",R.string.live_pid_wbo2_i_b1s1),
        Resource("live_pid_wbo2_i_b1s2",R.string.live_pid_wbo2_i_b1s2),
        Resource("live_pid_wbo2_i_b2s1",R.string.live_pid_wbo2_i_b2s1),
        Resource("live_pid_wbo2_i_b2s2",R.string.live_pid_wbo2_i_b2s2),
        Resource("obd_pid_clear_distance",R.string.obd_pid_clear_distance),
        Resource("obd_pid_mil_distance",R.string.obd_pid_mil_distance),
        Resource("obd_pid_odometer",R.string.obd_pid_odometer),
        Resource("obd_pid_runtime",R.string.obd_pid_runtime),
        Resource("obd_pid_standard",R.string.obd_pid_standard),
        Resource("obd_pid_warmups",R.string.obd_pid_warmups),
        Resource("mileage_history_hint",R.string.mileage_history_hint),
        Resource("mileage_include_fault_history_hint",R.string.mileage_include_fault_history_hint),
        Resource("mileage_route_inventory_hint",R.string.mileage_route_inventory_hint),
        Resource("mileage_route_probe_hint",R.string.mileage_route_probe_hint),
        Resource("obd_can_id_limit_explanation",R.string.obd_can_id_limit_explanation),
        Resource("obd_combustion_applicability_notice",R.string.obd_combustion_applicability_notice),
        Resource("obd_connect_adapter_notice",R.string.obd_connect_adapter_notice),
        Resource("obd_mode05_raw_notice",R.string.obd_mode05_raw_notice),
        Resource("obd_mode09_addressed_notice",R.string.obd_mode09_addressed_notice),
        Resource("obd_mode09_headerless_notice",R.string.obd_mode09_headerless_notice),
        Resource("obd_offline_simulation_notice",R.string.obd_offline_simulation_notice),
        Resource("obd_raw_pid_notice",R.string.obd_raw_pid_notice),
        Resource("obd_scan_description",R.string.obd_scan_description)
    )
    fun recordId(key:String)="legacy-help.application."+key.replace('_','-')
    fun sensitive(key:String)=key.startsWith("control_")||key.startsWith("cal_")||
        key.startsWith("flexfuel_")||key.startsWith("functional_")||
        key in setOf("dtc_clear_description","guide_safety_body","guide_tests_body","guide_maps_body")
    fun entry(key:String,fr:String,en:String):KnowledgeEntry {
        val scope=mapOf("unverified_scope" to "true")
        val source=KnowledgeSource("bundled-application-help","CamaroDiag","Embedded application help",
            "https://github.com/Hellorheaven/CamaroDiag/blob/main/app/src/main/res/values/strings.xml")
        return KnowledgeEntry(recordId(key),"help:"+key.replace('_','-'),scope,
            listOf("guide",key.replace('_',' ')),KnowledgeText(fr,en),
            if(key.startsWith("live_pid_")||key.startsWith("obd_pid_"))
                KnowledgeText("Libellé de mesure uniquement ; aucune formule, plage normale ni prise en charge ECU déduite.",
                    "Measurement label only; no formula, normal range or ECU support inferred.")
            else KnowledgeText("Aide à l’utilisation, pas une preuve de compatibilité ni une autorisation d’opération.",
                "Application guidance, not proof of compatibility or authorization to perform an operation."),
            listOf(KnowledgeReference(source,key)),safetyCritical=sensitive(key),recordVerification="bundled_catalog")
    }
    fun augment(base:KnowledgeCorpus?,context:Context,ownerAllowed:Boolean):KnowledgeCorpus {
        val original=base?:KnowledgeCorpus(0,emptyList())
        fun localized(locale:Locale)=context.createConfigurationContext(Configuration(context.resources.configuration).apply{
            setLocale(locale)
        })
        val french=localized(Locale.FRENCH)
        val english=localized(Locale.ENGLISH)
        return merge(original,ownerAllowed){resource->
            entry(resource.key,french.getString(resource.body),english.getString(resource.body))
        }
    }

    private fun ownerOnly(key:String)=key.startsWith("functional_")||key=="guide_tests_body"
    /** A remote row can replace a local resource only with traceable review
     * metadata and matching topic. Preserve local safety classification. */
    internal fun merge(original:KnowledgeCorpus,ownerAllowed:Boolean,
        fallback:(Resource)->KnowledgeEntry):KnowledgeCorpus {
        val byId=resources.associateBy{recordId(it.key)}
        val existing=original.entries.associateBy{it.id}
        val retained=original.entries.filter{it.id !in byId}
        val rows=resources.filter{ownerAllowed||!ownerOnly(it.key)}.map{resource->
            val row=existing[recordId(resource.key)]
            if(row!=null&&row.topic=="help:"+resource.key.replace('_','-')&&
                row.recordVerification=="document_reviewed"&&row.references.isNotEmpty()&&
                row.references.all{it.source.verification=="document_reviewed"&&it.locatorRecorded}){
                row.copy(safetyCritical=row.safetyCritical||sensitive(resource.key))
            }else fallback(resource)
        }
        val visible=retained+rows
        val excludedIds=original.entries.filter{it.id in byId&&visible.none{v->v.id==it.id}}
            .flatMap{it.references}.map{it.source.id}.toSet()
        val visibleSourceIds=visible.flatMap{it.references}.map{it.source.id}.toSet()
        return original.copy(entries=visible,sourceIndex=
            original.sourceIndex.filterKeys{it !in excludedIds||it in visibleSourceIds}+
                rows.flatMap{it.references}.associateBy{it.source.id})
    }
}

@Composable
internal fun KnowledgeGuideAssistant(corpus:KnowledgeCorpus?,context:KnowledgeContext,french:Boolean,
    ownerAllowed:Boolean,signed:Boolean=false,accountUid:String?=null,resourceId:Int?=null){
    val app=LocalContext.current.applicationContext
    val resource=resourceId?.let{id->KnowledgeApplicationHelp.resources.singleOrNull{it.body==id}}
    if(resourceId!=null&&resource==null)return
    if(!ownerAllowed&&resource?.key?.let{it.startsWith("functional_")||it=="guide_tests_body"}==true)return
    var open by remember(corpus,context,accountUid,signed,ownerAllowed,resourceId){mutableStateOf(false)}
    if(resource==null){
        Text(if(french)"Assistant IA — aide à l’utilisation" else "AI assistant — application help")
        Text(if(french)"Posez une question sur les écrans, adaptateurs ou fonctions. Aide locale, aucune commande véhicule."
            else "Ask about screens, adapters or functions. Local help, no vehicle command.",fontSize=12.sp)
        OutlinedButton(onClick={open=true}){Text(if(french)"Ouvrir l’assistant" else "Open assistant")}
    }else{
        TextButton(onClick={open=true}){Text(if(french)"Aide IA" else "AI help")}
    }
    if(open){
        // Build the projection only when opened, not once per live signal.
        val local=remember(corpus,app,ownerAllowed){KnowledgeApplicationHelp.augment(corpus,app,ownerAllowed)}
        KnowledgeChatPanel(local,context,french,signed=signed&&corpus!=null,accountUid=accountUid,
            initialQuestion=resource?.let{"guide ref "+it.key}
                ?:if(french)"guide adaptateur" else "guide adapter",autoSearchInitial=true){open=false}
    }
}
