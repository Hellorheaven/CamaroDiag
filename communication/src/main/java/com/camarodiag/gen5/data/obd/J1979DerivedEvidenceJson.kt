package com.camarodiag.gen5.data.obd

import org.json.JSONArray
import org.json.JSONObject

/**
 * Derived evidence only. Raw application bytes remain authoritative and
 * the state of a diagnostic exchange is not a monitor verdict.
 */
object J1979DerivedEvidenceJson {
    private fun n(value:Any?):Any=value?:JSONObject.NULL
    private fun measurement(m:com.camarodiag.connectors.J1979CampaignSemantics.Measurement)=
        JSONObject().put("mode",m.mode).put("pid",m.pid).put("name",m.name)
            .put("number",m.number).put("unit",m.unit)

    /** Historical response arithmetic, not an independent hardware or
     * current scaling qualification. Reuse the existing semantic decoder. */
    internal fun application(step:J1979NetworkStep):Any {
        val evidence=step.application?:return JSONObject.NULL
        if(evidence.requestHex!=step.requestHex||evidence.responseHex!=step.responseHex)return JSONObject.NULL
        // Legacy receipts classified terminal NRCs as NOT_TESTED. New
        // receipts use NEGATIVE; both must retain the correlated NRC.
        if(step.status in setOf("NEGATIVE","NOT_TESTED")&&evidence.status=="NEGATIVE")
            return JSONObject().put("shape","NEGATIVE").put("negative_response_code",n(evidence.negativeResponseCode()))
        if(step.status!=evidence.status)return JSONObject.NULL
        if(step.status=="RAW")return JSONObject().put("shape","RAW")
        if(step.status!="PASSED")return JSONObject.NULL
        return JSONObject().put("shape","PASSED")
            .put("measurement",n(evidence.measurement()?.let(::measurement)))
            .put("dtc_codes",n(evidence.dtcCodes()?.let { JSONArray(it) }))
            .put("negative_response_code",JSONObject.NULL)
            .put("monitor_records",n(evidence.monitorRecords()?.let { rows->JSONArray(rows.map {
                JSONObject().put("monitor_id",it.monitorId).put("test_id",it.testId)
                    .put("unit_scaling_id",it.unitScalingId).put("value_encoded",it.valueEncoded)
                    .put("minimum_encoded",it.minimumEncoded).put("maximum_encoded",it.maximumEncoded)
            }) }))
            .put("vehicle_info",n(evidence.vehicleInfo()?.let {
                JSONObject().put("info_type",it.infoType).put("values",JSONArray(it.values))
            }))
            .put("readiness",n(evidence.readiness()?.let {
                JSONObject().put("mil_on",it.milOn).put("confirmed_dtc_count",it.confirmedDtcCount)
                    .put("compression_ignition",it.compressionIgnition).put("byte_b",it.byteB)
                    .put("byte_c",it.byteC).put("byte_d",it.byteD)
                    .put("supported_monitors",JSONObject(it.supportedMonitors))
            }))
            .put("supported_page",n(evidence.supportedPage()?.let {
                JSONObject().put("mode",it.mode).put("base",it.base)
                    .put("supported_ids",JSONArray(it.supportedIds)).put("has_next_page",it.hasNextPage)
            }))
            .put("freeze_trigger",n(evidence.freezeTrigger()?.let {
                JSONObject().put("present",it.present).put("dtc",n(it.dtc))
            })).put("observed_vin",n(evidence.observedVin()))
    }

    internal fun physicalScan(report:J1979PhysicalScanResult,target:J1979LiveTarget,
        version:String,started:String,finished:String,transportError:String?=null):JSONObject {
        val summary=report.summary
        val mode09Availability=report.mode09Availability
        return JSONObject().put("schema","camarodiag-j1979-physical-scan-android-v1")
            .put("protocol","SAE-J1979").put("transport","ANDROID_ELM_ISOTP")
            .put("version",version).put("elm_protocol",target.protocol)
            .put("tx_can_id",target.idHex(report.tx)).put("rx_can_id",target.idHex(report.rx))
            .put("declared_vin",n(report.declaredVin)).put("observed_vin",n(report.observedVin))
            .put("vin_match",report.vinMatch).put("final_vin",n(report.finalVin))
            .put("final_vin_checked",report.finalVinChecked).put("vin_rechecked",report.identityVerified)
            .put("physical_vehicle_verified",false).put("permits_programming",false)
            .put("completed",report.completed).put("cancelled",report.cancelled)
            .put("stop_reason",n(report.stopReason)).put("transport_error",n(transportError))
            .put("started_at_utc",started).put("finished_at_utc",finished).put("duration_ms",report.durationMs)
            .put("not_executed",JSONArray(report.notExecuted))
            .put("inventory",JSONArray(summary.inventory.map {
                JSONObject().put("mode",it.mode).put("state",it.state)
                    .put("verified_pages",it.verifiedPages).put("advertised_ids",JSONArray(it.advertisedIds))
            }))
            .put("dtc_modes",JSONArray(summary.dtcModes.map {
                JSONObject().put("mode",it.mode).put("codes",n(it.codes?.let { rows->JSONArray(rows) }))
                    .put("status",n(it.status))
            }))
            .put("measurements",JSONArray(summary.measurements.map(::measurement)))
            .put("measurement_scope","HISTORICAL_ARITHMETIC_ONLY")
            .put("advertised_control_tests",JSONArray(report.advertisedControlTests))
            .put("operating_context",J1979OperatingContextJson.encode(report.operatingContext))
            .put("contextual_measurements",J1979ScalingJson.encode(report.contextualMeasurements))
            .put("status_records",states(report.statusRecords))
            .put("scaled_monitor_records",monitors(report.scaledMonitorRecords))
            .put("multi_signal_records",JSONArray(report.multiSignalRecords.map { record->
                JSONObject().put("request_hex",record.requestHex).put("signals",JSONArray(record.signals.map {
                    JSONObject().put("pid",it.pid).put("name",it.name).put("unit",it.unit)
                        .put("number",it.number).put("raw_encoded",it.rawEncoded)
                }))
            }))
            .put("mode09_availability",mode09Availability.let { availability ->
                JSONObject().put("status",availability.status).put("reason",n(availability.reason))
                    .put("supported_info_types",JSONArray(availability.supportedInfoTypes))
                    .put("pages",JSONArray(availability.pages.map { page ->
                        JSONObject().put("base_info_type",page.baseInfoType)
                            .put("supported_info_types",JSONArray(page.supportedInfoTypes))
                            .put("has_next_page",page.hasNextPage)
                            .put("request_hex",page.requestHex).put("response_hex",page.responseHex)
                    }))
                    .put("physical_vehicle_verified",false).put("ecu_identity_verified",false)
                    .put("permits_programming",false)
            })
            .put("mode09_data_records",JSONArray(report.mode09DataRecords.map { record ->
                JSONObject().put("info_type",record.infoType)
                    .put("request_hex",record.requestHex).put("response_hex",record.responseHex)
                    .put("values",JSONArray(record.values))
                    .put("advertised_by_ecu",mode09Availability.let {
                        it.status=="COMPLETE" && record.infoType in it.supportedInfoTypes
                    })
                    .put("physical_vehicle_verified",false).put("ecu_identity_verified",false)
            }))
            .put("extended_vehicle_info",JSONArray(report.extendedVehicleInfo.map {
                JSONObject().put("info_type",it.infoType).put("values",JSONArray(it.values))
                    .put("general_denominator",n(it.generalDenominator)).put("ignition_cycles",n(it.ignitionCycles))
                    .put("counter_count",n(it.counterCount)).put("regulatory_verdict",JSONObject.NULL)
                    .put("monitors",JSONArray(it.monitors.map { m->JSONObject().put("monitor",m.monitor)
                        .put("numerator",m.numerator).put("denominator",m.denominator).put("ratio",n(m.ratio)) }))
            }))
            .put("steps",JSONArray(report.steps.map {
                JSONObject().put("request_hex",it.requestHex).put("response_hex",n(it.responseHex))
                    .put("status",it.status).put("detail",n(it.detail)).put("duration_ms",it.durationMs)
                    .put("application_evidence",application(it))
            }))
    }

    fun monitors(records:List<ObdCanMonitorRecords.EngineeringRecord>)=JSONArray(records.map { record ->
        val result=record.result
        JSONObject().put("request_hex",record.requestHex).put("record_index",record.recordIndex)
            .put("monitor_id",result.mid).put("test_id",result.tid).put("unit_scaling_id",result.uasid)
            .put("gm_reference_candidate",ObdCanMonitorRecords.gmCandidate(result.mid,result.tid,result.uasid)?.let {
                JSONObject().put("key",it.key)
                    .put("reference",ObdCanMonitorRecords.GM_MODE06_REFERENCE)
                    .put("footnote",n(it.footnote)).put("applicability_verified",false)
            } ?: JSONObject.NULL)
            .put("test_key",n(ObdCanMonitorRecords.testKey(result.mid,result.tid,result.uasid)))
            .put("test_namespace",ObdCanMonitorRecords.testNamespace(result.tid))
            .put("monitor_key",n(ObdCanMonitorRecords.monitorKey(result.mid)))
            .put("monitor_definition",if(ObdCanMonitorRecords.monitorKey(result.mid)!=null)
                "ISO15031-5:2006-ANNEX-D" else JSONObject.NULL)
            .put("value_encoded",result.value).put("minimum_encoded",result.minimum)
            .put("maximum_encoded",result.maximum)
            .put("gm_reference_scaled",result.gmReferenceScaled()?.let { scaled ->
                JSONObject().put("definition",ObdCanMonitorRecords.GM_MODE06_REFERENCE)
                    .put("unit",scaled.unit).put("value",scaled.value)
                    .put("minimum",scaled.minimum).put("maximum",scaled.maximum)
                    .put("numeric_relation",scaled.numericRelation).put("monitor_verdict",JSONObject.NULL)
                    .put("applicability_verified",false)
            } ?: JSONObject.NULL)
            .put("additional_scaled_2011",result.additionalScaled2011()?.let { scaled ->
                JSONObject().put("definition",ObdCanMonitorRecords.SCALE_2011_DEFINITION)
                    .put("unit",scaled.unit).put("value",scaled.value)
                    .put("minimum",scaled.minimum).put("maximum",scaled.maximum)
                    .put("numeric_relation",scaled.numericRelation).put("monitor_verdict",JSONObject.NULL)
            } ?: JSONObject.NULL)
            .put("scaled",result.scaled()?.let { scaled ->
                JSONObject().put("definition","ISO15031-5:2006-ANNEX-E-SUBSET")
                    .put("unit",scaled.unit).put("value",scaled.value)
                    .put("minimum",scaled.minimum).put("maximum",scaled.maximum)
                    .put("numeric_relation",scaled.numericRelation).put("monitor_verdict",JSONObject.NULL)
            } ?: JSONObject.NULL)
    })

    fun states(records:List<ObdJ1979Status.Record>)=JSONArray(records.map { record ->
        JSONObject().put("request_hex",record.requestHex).put("states",JSONArray(record.states.map { state ->
            JSONObject().put("pid",state.pid).put("name",state.name)
                .put("raw_encoded",state.rawEncoded).put("state",state.code)
        }))
    })
}
