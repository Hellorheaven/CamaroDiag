package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdCanMonitorRecords
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdJ1979ExtendedVehicleInfo
import com.camarodiag.gen5.data.obd.J1979OperatingContextJson
import org.json.JSONArray
import org.json.JSONObject

/** Snapshot of the actual report, independent of UI sensor selection and garage profile. */
internal object ObdScanJsonExport {
    fun encode(report: ObdScanReport, exportedAtMillis: Long): String {
        fun dtc(d: ObdDtc) = JSONObject().put("code", d.code).put("status", d.status)
        fun dtcs(values: List<ObdDtc>) = JSONArray(values.map { dtc(it) })
        fun intSets(values: Map<String, Set<Int>>) = JSONObject().apply {
            values.toSortedMap().forEach { (key, set) -> put(key, JSONArray(set.sorted())) }
        }
        fun records(values: List<List<Int>>) = JSONArray(values.map { JSONArray(it) })
        fun support(value: ObdCanMonitorRecords.Support) =
            JSONObject().put("mids",JSONArray(value.mids.sorted())).put("more",value.more)
        fun scaled(value: ObdCanMonitorRecords.Scaled?) = value?.let {
            JSONObject().put("unit",it.unit).put("value",it.value).put("minimum",it.minimum)
                .put("maximum",it.maximum).put("numericRelation",it.numericRelation)
        } ?: JSONObject.NULL
        fun monitorRecord(value: ObdCanMonitorRecords.Result) = JSONObject()
            .put("mid",value.mid).put("tid",value.tid).put("uasid",value.uasid)
            .put("valueEncoded",value.value).put("minimumEncoded",value.minimum).put("maximumEncoded",value.maximum)
            .put("monitorKey",ObdCanMonitorRecords.monitorKey(value.mid) ?: JSONObject.NULL)
            .put("testKey",ObdCanMonitorRecords.testKey(value.mid,value.tid,value.uasid) ?: JSONObject.NULL)
            .put("testNamespace",ObdCanMonitorRecords.testNamespace(value.tid))
            .put("scaled",scaled(value.scaled()))
            .put("additionalScaled2011",scaled(value.additionalScaled2011()))
            .put("monitorVerdictVerified",false)
            .put("gmCandidate",ObdCanMonitorRecords.gmCandidate(value.mid,value.tid,value.uasid)?.let {
                JSONObject().put("key",it.key).put("footnote",it.footnote ?: JSONObject.NULL)
                    .put("reference",ObdCanMonitorRecords.GM_MODE06_REFERENCE)
                    .put("applicabilityVerified",false).put("referenceScaled",scaled(value.gmReferenceScaled()))
            } ?: JSONObject.NULL)
        return JSONObject().apply {
            put("schema", "camarodiag-obd-scan-v1")
            put("exportedAtMillis", exportedAtMillis)
            put("vin", report.vin ?: JSONObject.NULL)
            put("simulated", report.adapterInfo["IDENTIFICATION"].orEmpty().contains("SIMULATED", ignoreCase = true))
            put("adapterInfo", JSONObject(report.adapterInfo))
            put("calibrationIds", JSONArray(report.calibrationIds))
            put("calibrationVerificationNumbers", JSONArray(report.calibrationVerificationNumbers))
            put("ecuNames", JSONArray(report.ecuNames))
            put("mode09IdentityEvidence", JSONObject().apply {
                report.mode09IdentityEvidence.toSortedMap().forEach { (type, evidence) ->
                    put("%02X".format(java.util.Locale.ROOT, type), JSONObject().apply {
                        put("recordsByResponder", JSONObject().apply {
                            evidence.recordsByResponder.toSortedMap().forEach { (address, records) ->
                                put(address, JSONArray(records))
                            }
                        })
                        put("nonstandardEcuNamesByResponder", JSONObject().apply {
                            evidence.nonstandardEcuNamesByResponder.toSortedMap().forEach { (address, records) ->
                                put(address, JSONArray(records))
                            }
                        })
                        put("nonstandardHeaderlessEcuNames", JSONArray(evidence.nonstandardHeaderlessEcuNames))
                        put("unresolvedResponders", JSONArray(evidence.unresolvedResponders.sorted()))
                        put("headerlessValues", JSONArray(evidence.headerlessValues))
                        put("unattributedValues", JSONArray(evidence.unattributedValues))
                        put("headerlessResponse", evidence.headerlessResponse ?: JSONObject.NULL)
                        put("physicalAttributionIncomplete", evidence.physicalAttributionIncomplete)
                        put("physicalResponse", evidence.physicalResponse ?: JSONObject.NULL)
                        put("rawAttempts", JSONArray(evidence.rawAttempts))
                        put("oemIdentityVerified", false)
                    })
                }
            })
            put("combustionParameterApplicabilityVerified", false)
            put("respondingEcuAddresses", JSONArray(report.respondingEcuAddresses))
            put("physicalCanResponder", report.physicalCanResponder ?: JSONObject.NULL)
            put("negotiatedElmProtocol", report.negotiatedElmProtocol ?: JSONObject.NULL)
            put("anonymousLegacyVinCandidate", report.anonymousLegacyVinCandidate ?: JSONObject.NULL)
            put("legacyResponderAttribution", if (report.negotiatedElmProtocol?.let { it in 1..5 } == true)
                "ANONYMOUS" else JSONObject.NULL)
            put("supportedPids", JSONArray(report.supportedPids.sorted()))
            put("supportedPidsByResponder", JSONObject().apply {
                report.supportedPidsByResponder.toSortedMap().forEach { (address, pids) ->
                    put(address, JSONArray(pids.sorted()))
                }
            })
            put("firstUnresolvedPid", report.firstUnresolvedPid ?: JSONObject.NULL)
            put("pidInventoryComplete", report.pidInventoryComplete ?: JSONObject.NULL)
            put("verifiedDtcModes", JSONArray((setOf(3, 7, 10) - report.unverifiedDtcModes).sorted()))
            put("pidAttributionIncomplete", report.pidAttributionIncomplete)
            put("liveData", JSONArray(report.liveData.map { value ->
                JSONObject().put("pid", value.pid).put("name", value.name)
                    .put("value", value.value).put("unit", value.unit)
                    .put("raw", JSONArray(value.raw)).put("responder", value.responder ?: JSONObject.NULL)
                    .put("temperatureAtEncodingLimit", value.temperatureAtEncodingLimit)
                    .put("fuelTrimAtEncodingLimit", value.fuelTrimAtEncodingLimit)
            }))
            put("mode01Reads", JSONArray(report.mode01Reads.map { read ->
                JSONObject().put("pid", read.pid).put("rawResponse", read.rawResponse)
                    .put("rawAttempts", JSONArray(read.rawAttempts))
                    .put("observations", JSONArray(read.observations.map { observation ->
                        JSONObject().put("responder", observation.responder ?: JSONObject.NULL)
                            .put("raw", JSONArray(observation.bytes))
                            .put("eligibleForDecode", observation.eligibleForDecode)
                            .put("decodedValueCount", observation.decodedValueCount)
                            .put("wireRecordCount", observation.wireRecordCount)
                    }))
            }))
            put("operatingContextsByResponder", JSONObject().apply {
                report.operatingContextsByResponder.toSortedMap().forEach { (responder, projection) ->
                    put(responder, J1979OperatingContextJson.encode(projection))
                }
            })
            put("freezeFrameFuelTrims", JSONArray(report.freezeFrameFuelTrims.map(
                J1979OperatingContextJson::encodeTrim
            )))
            put("confirmedDtcs", dtcs(report.confirmedDtcs))
            put("pendingDtcs", dtcs(report.pendingDtcs))
            put("permanentDtcs", dtcs(report.permanentDtcs))
            put("unavailableDtcModes", JSONArray(report.unverifiedDtcModes.sorted()))
            put("dtcModeReads", JSONArray(report.dtcModeReads.map { read ->
                JSONObject().put("mode", read.mode).put("rawResponse", read.rawResponse)
                    .put("complete", read.complete)
                    .put("anonymousRecords",read.anonymousRecords?.let { dtcs(it) } ?: JSONObject.NULL)
                    .put("unresolvedResponders", JSONArray(read.unresolvedResponders.sorted()))
                    .put("recordsByResponder", JSONObject().apply {
                        read.recordsByResponder.toSortedMap().forEach { (source, codes) ->
                            put(source, dtcs(codes))
                        }
                    })
            }))
            put("readiness", report.readiness ?: JSONObject.NULL)
            put("freezeFrameDtc", report.freezeFrameDtc?.let { dtc(it) } ?: JSONObject.NULL)
            put("freezeFrame", JSONObject().apply {
                report.freezeFrame.toSortedMap().forEach { (pid, bytes) -> put(pid.toString(), JSONArray(bytes)) }
            })
            put("freezeFrameSupportedPids", JSONArray(report.freezeFrameSupportedPids.sorted()))
            put("freezeFrameSupportComplete", report.freezeFrameSupportComplete ?: JSONObject.NULL)
            put("freezeFrameResponder", report.freezeFrameResponder ?: JSONObject.NULL)
            put("freezeFrameTriggerEvidence", report.freezeFrameTriggerEvidence?.let { trigger ->
                JSONObject().put("status",trigger.status.name)
                    .put("rawResponse",trigger.rawResponse)
                    .put("selectedResponder",trigger.selectedResponder ?: JSONObject.NULL)
                    .put("observations",JSONArray(trigger.observations.map { row ->
                        JSONObject().put("responder",row.responder ?: JSONObject.NULL)
                            .put("bytes",JSONArray(row.bytes))
                    }))
            } ?: JSONObject.NULL)
            put("freezeFrameSupportReads",JSONArray(report.freezeFrameSupportReads.map { read ->
                JSONObject().put("pid",read.pid).put("rawResponse",read.rawResponse)
                    .put("verifiedBytes",read.verifiedBytes?.let { JSONArray(it) } ?: JSONObject.NULL)
            }))
            put("freezeFrameReads", JSONArray(report.freezeFrameReads.map { read ->
                JSONObject().put("pid", read.pid).put("rawResponse", read.rawResponse)
                    .put("verifiedBytes", read.verifiedBytes?.let { JSONArray(it) } ?: JSONObject.NULL)
            }))
            put("vehicleInfoSupportedTypes", JSONArray(report.vehicleInfoSupportedTypes.sorted()))
            put("vehicleInfoSupportedTypesByResponder",intSets(report.vehicleInfoSupportedTypesByResponder))
            put("vehicleInfoSupportComplete", report.vehicleInfoSupportComplete ?: JSONObject.NULL)
            put("vehicleInfoReads", JSONArray(report.vehicleInfoReads.map { read ->
                JSONObject().put("infoType", read.infoType).put("rawResponse", read.rawResponse)
                    .put("rawAttempts", JSONArray(read.rawAttempts))
                    .put("positiveRecords", JSONArray(read.positiveRecords.map { JSONArray(it) }))
                    .put("expectedResponders",JSONArray(read.expectedResponders.sorted()))
                    .put("unresolvedResponders",JSONArray(read.unresolvedResponders.sorted()))
                    .put("unexpectedResponders",JSONArray(read.unexpectedResponders.sorted()))
                    .put("responseComplete",read.responseComplete ?: JSONObject.NULL)
                    .put("extendedRecords",JSONArray(read.extendedRecords.map(J1979ExtendedVehicleInfoJson::encode)))
                    .put("recordsByResponder", JSONObject().apply {
                        read.recordsByResponder.toSortedMap().forEach { (address, pdus) ->
                            put(address, records(pdus))
                        }
                    })
                    .put("extendedRecordsByResponder", JSONObject().apply {
                        read.recordsByResponder.toSortedMap().forEach { (address, pdus) ->
                            val admitted = if (address in read.unresolvedResponders) null
                                else ObdJ1979ExtendedVehicleInfo.canFromSource(read.infoType, pdus)
                            put(address, JSONArray(listOfNotNull(admitted).map(J1979ExtendedVehicleInfoJson::encode)))
                        }
                    })
            }))
            put("mode05", report.mode05?.let { mode ->
                JSONObject().put("protocolNumber", mode.protocolNumber)
                    .put("complete", mode.complete)
                    .put("hasTestResults", mode.hasTestResults)
                    .put("sensorMasks", JSONArray(mode.sensorMasks.sorted()))
                    .put("presenceByPid", intSets(mode.presenceByPid.mapKeys { (pid, _) ->
                        "%02X".format(java.util.Locale.ROOT,pid)
                    }))
                    .put("responderAttribution", "ANONYMOUS")
                    .put("sensorInventories", JSONArray(mode.sensorInventories.map { sensor ->
                        JSONObject().put("sensorMask", sensor.sensorMask)
                            .put("advertisedTids", JSONArray(sensor.advertisedTids.sorted()))
                            .put("supportComplete", sensor.supportComplete)
                            .put("queriedTids", JSONArray(sensor.queriedTids.sorted()))
                            .put("unqueriedTids", JSONArray(sensor.unqueriedTids.sorted()))
                            .put("unresolvedTids", JSONArray(sensor.unresolvedTids.sorted()))
                            .put("incompleteResponseTids", JSONArray(sensor.incompleteResponseTids.sorted()))
                            .put("complete", sensor.complete)
                            .put("results", JSONArray(sensor.results.map { result ->
                                JSONObject().put("tid", result.tid).put("sensorMask", result.sensorMask)
                                    .put("encodedData", JSONArray(result.encodedData))
                                    .put("scaled", result.decoded?.scaled?.let { scaled ->
                                        JSONObject().put("definition",scaled.definition)
                                            .put("name",scaled.name).put("unit",scaled.unit)
                                            .put("value",scaled.value)
                                            .put("minimum",scaled.minimum ?: JSONObject.NULL)
                                            .put("maximum",scaled.maximum ?: JSONObject.NULL)
                                            .put("numericRelation",scaled.numericRelation)
                                    } ?: JSONObject.NULL)
                                    .put("monitorVerdictVerified",false)
                            }))
                    }))
                    .put("reads", JSONArray(mode.reads.map { read ->
                        JSONObject().put("command", read.command)
                            .put("rawResponse", read.rawResponse)
                            .put("positiveRecords", JSONArray(read.positiveRecords.map { JSONArray(it) }))
                    }))
            } ?: JSONObject.NULL)
            put("mode08", report.mode08?.let { mode ->
                JSONObject().put("supportedTests", JSONArray(mode.supportedTests.sorted()))
                    .put("complete", mode.complete)
                    .put("physicalResponder", mode.physicalResponder ?: JSONObject.NULL)
                    .put("supportedTestsByResponder", intSets(mode.supportedTestsByResponder))
                    .put("actuationPerformed", false)
                    .put("tidEvents", JSONArray(com.camarodiag.gen5.data.obd.ObdMode08Definition.inventoryEvents(mode).map { event ->
                        JSONObject().put("tid",event.tid).put("status",event.status.name)
                            .put("reason",event.reason).put("nrc",event.nrc ?: JSONObject.NULL)
                            .put("responder",event.responder ?: JSONObject.NULL)
                            .put("rawResponse",event.rawResponse).put("executionAuthorized",false)
                    }))
                    .put("dpfAssessmentByResponder", JSONObject().apply {
                        report.dpfAssessmentByResponder.forEach { (source,dpf) ->
                            put(source, JSONObject().put("support",dpf.support)
                                .put("fuelTypeEncoded",dpf.fuelType ?: JSONObject.NULL)
                                .put("regeneration",dpf.regeneration)
                                .put("regenerationType",dpf.regenerationType)
                                .put("speedKmh",dpf.speedKmh ?: JSONObject.NULL)
                                .put("rpm",dpf.rpm ?: JSONObject.NULL)
                                .put("measurements",JSONArray(dpf.measurements.map { signal ->
                                    JSONObject().put("pid",signal.pid).put("name",signal.name)
                                        .put("unit",signal.unit).put("number",signal.number)
                                        .put("rawEncoded",signal.rawEncoded)
                                }))
                                .put("regenerationCompletionVerified",false)
                                .put("activationAuthorized",false)
                                .put("physicalVehicleVerified",false)
                                .put("reason",dpf.reason))
                        }
                    })
                    .apply {
                        val assessments=report.inducementAssessmentByResponder
                        if(assessments.isNotEmpty())put("inducementAssessmentByResponder",JSONObject().apply {
                            assessments.forEach { (source,assessment) ->
                                put(source,JSONObject().put("support",assessment.support)
                                    .put("activationAuthorized",false)
                                    .put("reinitializationVerified",false)
                                    .put("scrHistoryPduHex",assessment.scrHistoryPduHex ?: JSONObject.NULL)
                                    .put("scrHistoryChronologyVerified",false)
                                    .put("reason",assessment.reason)
                                    .put("states",JSONArray(assessment.states.map { state ->
                                        JSONObject().put("pid",state.pid).put("name",state.name)
                                            .put("rawEncoded",state.rawEncoded).put("state",state.code)
                                    }))
                                    .put("measurements",JSONArray(assessment.measurements.map { signal ->
                                        JSONObject().put("pid",signal.pid).put("name",signal.name)
                                            .put("unit",signal.unit).put("number",signal.number)
                                            .put("rawEncoded",signal.rawEncoded)
                                    })))
                            }
                        })
                    }
                    .put("pages", JSONArray(mode.pages.map { page ->
                        JSONObject().put("base", page.base).put("command", page.command)
                            .put("rawResponse", page.rawResponse)
                            .put("rawAttempts", JSONArray(page.rawAttempts))
                            .put("positiveRecords", JSONArray(page.positiveRecords.map { JSONArray(it) }))
                            .put("recordsByResponder", JSONObject().apply {
                                page.recordsByResponder.toSortedMap().forEach { (address, pdu) ->
                                    put(address, JSONArray(pdu))
                                }
                            })
                    }))
            } ?: JSONObject.NULL)
            put("monitorTestRaw", report.monitorTestRaw ?: JSONObject.NULL)
            put("legacyMode06", report.legacyMode06?.let { mode ->
                fun row(read: com.camarodiag.gen5.data.obd.ObdLegacyMode06Read) =
                    JSONObject().put("tid",read.tid).put("queried",read.queried)
                        .put("rawResponse",read.rawResponse ?: JSONObject.NULL).put("complete",read.complete)
                        .put("positiveRecords",JSONArray(read.positiveRecords.map { JSONArray(it) }))
                JSONObject().put("responderAttribution","ANONYMOUS")
                    .put("supportedTids",JSONArray(mode.supportedTids.sorted()))
                    .put("supportComplete",mode.supportComplete).put("complete",mode.complete)
                    .put("campaignDeadlineExpired",mode.campaignDeadlineExpired)
                    .put("unqueriedTids",JSONArray(mode.unqueriedTids.sorted()))
                    .put("pages",JSONArray(mode.pages.map { row(it) }))
                    .put("reads",JSONArray(mode.reads.map { read ->
                        row(read).put("records",JSONArray(read.decoded.map { record ->
                            JSONObject().put("componentId",record.componentId)
                                .put("componentAndLimitEncoded",record.componentAndLimitEncoded)
                                .put("valueEncoded",record.valueEncoded).put("limitEncoded",record.limitEncoded)
                                .put("limitType",record.limitType).put("encodedRelation",record.encodedRelation)
                                .put("scaled",JSONObject.NULL).put("monitorVerdictVerified",false)
                        }))
                    }))
            } ?: JSONObject.NULL)
            put("canMode06", report.canMode06?.let { mode ->
                JSONObject().put("supportedMids",JSONArray(mode.supportedMids.sorted()))
                    .put("supportedMidsByResponder",intSets(mode.supportedMidsByResponder))
                    .put("supportComplete",mode.supportComplete).put("complete",mode.complete)
                    .put("campaignDeadlineExpired",mode.campaignDeadlineExpired)
                    .put("unqueriedMids",JSONArray(mode.unqueriedMids.sorted()))
                    .put("pages",JSONArray(mode.pages.map { page ->
                        JSONObject().put("baseMid",page.baseMid)
                            .put("rawResponse",page.rawResponse ?: JSONObject.NULL)
                            .put("rawAttempts",JSONArray(page.rawAttempts))
                            .put("complete",page.complete)
                            .put("supportByResponder",JSONObject().apply {
                                page.supportByResponder.toSortedMap().forEach { (source,bitmap) ->
                                    put(source,support(bitmap))
                                }
                            }).put("anonymousSupport",page.anonymousSupport?.let(::support) ?: JSONObject.NULL)
                    }))
                    .put("reads",JSONArray(mode.reads.map { read ->
                        JSONObject().put("mid",read.mid).put("queried",read.queried)
                            .put("rawResponse",read.rawResponse ?: JSONObject.NULL).put("complete",read.complete)
                            .put("rawAttempts",JSONArray(read.rawAttempts))
                            .put("expectedResponders",JSONArray(read.expectedResponders.sorted()))
                            .put("unresolvedResponders",JSONArray(read.unresolvedResponders.sorted()))
                            .put("unexpectedResponders",JSONArray(read.unexpectedResponders.sorted()))
                            .put("recordsByResponder",JSONObject().apply {
                                read.recordsByResponder.toSortedMap().forEach { (source,results) ->
                                    put(source,JSONArray(results.map(::monitorRecord)))
                                }
                            }).put("anonymousRecords",JSONArray(read.anonymousRecords.map(::monitorRecord)))
                    }))
            } ?: JSONObject.NULL)
            put("rawLog", JSONArray(report.rawLog))
            put("nativeUsbEvidence", report.nativeUsbEvidence?.let { JSONObject(it) } ?: JSONObject.NULL)
        }.toString(2)
    }
}
