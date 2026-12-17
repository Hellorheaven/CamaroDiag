package com.camarodiag.gen5.knowledge

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.VatStringTableReview
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** User-selected local ZIP or VATBIN only; no cloud, corpus publication or ECU access. */
@Composable
internal fun VatSourceReviewPanel(
    enabled: Boolean, accountScope: String?, onExplain: (KnowledgeAssetChatEvidence) -> Unit,
    onBusyChange: (Boolean) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var report by remember { mutableStateOf<VatStringTableReview.Report?>(null) }
    var pending by remember { mutableStateOf(false) }
    var pickerAccount by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val busy = activeJob != null
    var failed by remember { mutableStateOf(false) }
    // Evidence from a user-selected GM Global VAT file is local to this
    // account and foreground screen, not an evergreen ECU observation.
    DisposableEffect(lifecycle, accountScope) {
        fun clearReview(clearPicker: Boolean) {
            activeJob?.cancel()
            activeJob = null
            if (clearPicker) {
                pending = false
                pickerAccount = null
            }
            report = null
            failed = false
            onBusyChange(false)
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) clearReview(clearPicker = false)
            if (event == Lifecycle.Event.ON_DESTROY) clearReview(clearPicker = true)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            clearReview(clearPicker = true)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // Always consume the pending picker result, including after access
        // changes, rather than holding the parent dialog's busy flag forever.
        val admitted = pending && enabled && pickerAccount == accountScope &&
            FirebaseAuth.getInstance().currentUser?.uid == accountScope
        if (pending) {
            pending = false
            pickerAccount = null
            if (uri == null || !admitted) onBusyChange(false)
            else {
                val job = scope.launch(start = CoroutineStart.LAZY) {
                    suspend fun guardSession() {
                        currentCoroutineContext().ensureActive()
                        if (FirebaseAuth.getInstance().currentUser?.uid != accountScope)
                            throw CancellationException("VAT review account changed")
                    }
                    try {
                        guardSession()
                        val inspected = withContext(Dispatchers.IO) {
                            val io = currentCoroutineContext()
                            val guard: () -> Unit = {
                                io.ensureActive()
                                if (FirebaseAuth.getInstance().currentUser?.uid != accountScope)
                                    throw CancellationException("VAT review account changed")
                            }
                            context.contentResolver.openInputStream(uri)?.use {
                                VatStringTableReview.inspectInput(it, guard)
                            } ?: error("VAT source unavailable")
                        }
                        guardSession()
                        report = inspected
                    } catch (e: CancellationException) {
                        report = null
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        if (activeJob === currentCoroutineContext()[Job]) {
                            activeJob = null
                            onBusyChange(false)
                        }
                    }
                }
                activeJob = job
                job.start()
            }
        }
    }
    OutlinedButton(enabled = enabled && !busy && !pending, onClick = {
        report = null
        failed = false
        pending = true
        pickerAccount = accountScope
        onBusyChange(true)
        try {
            picker.launch(arrayOf("application/zip", "application/octet-stream"))
        } catch (_: Exception) {
            pending = false
            pickerAccount = null
            failed = true
            onBusyChange(false)
        }
    }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (busy || pending) R.string.vat_review_busy else R.string.vat_review_open))
    }
    if (busy) OutlinedButton(onClick = { activeJob?.cancel() }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.vat_review_cancel))
    }
    if (failed) Text(stringResource(R.string.vat_review_failed), fontSize = 12.sp)
    report?.let { r ->
        r.declaredEdition?.let { edition ->
            Text(stringResource(R.string.vat_review_declared_edition, edition), fontSize = 12.sp)
        }
        Text(stringResource(R.string.vat_review_summary, r.groups, r.records, r.tableBytes), fontSize = 12.sp)
        fun labelFor(topic: VatStringTableReview.Topic): Int = when (topic) {
                VatStringTableReview.Topic.SENSOR -> R.string.vat_topic_sensor
                VatStringTableReview.Topic.LEARN -> R.string.vat_topic_learn
                VatStringTableReview.Topic.RESET -> R.string.vat_topic_reset
                VatStringTableReview.Topic.ETHANOL -> R.string.vat_topic_ethanol
                VatStringTableReview.Topic.ODOMETER -> R.string.vat_topic_odometer
                VatStringTableReview.Topic.HISTORY -> R.string.vat_topic_history
                VatStringTableReview.Topic.LFX_2012_RULE -> R.string.vat_topic_lfx
        }
        VatStringTableReview.Topic.entries.forEach { topic ->
            val count = r.topics.getValue(topic)
            Text(stringResource(R.string.vat_review_row, stringResource(labelFor(topic)), count.groups, count.frenchGroups), fontSize = 12.sp)
        }
        r.dtc?.let { d ->
            Text(stringResource(R.string.vat_dtc_summary, d.lists, d.references, d.uniqueRecords, d.frenchDescriptions), fontSize = 12.sp)
            Text(stringResource(R.string.vat_dtc_mismatch, d.fiveCharMismatches, d.fiveCharCodes,
                d.sevenCharMismatches, d.sevenCharCodes, d.otherCodeShapes), fontSize = 12.sp)
        }
        r.graph?.let { g ->
            Text(stringResource(R.string.vat_graph_summary, g.objects, g.objectFields, g.arrays, g.arrayValues), fontSize = 12.sp)
            Text(stringResource(R.string.vat_graph_anomalies, g.zeroStringFields, g.stringTaggedArrayReferences,
                g.zeroStringArrayValues, g.typedArrayMismatches), fontSize = 12.sp)
            g.topics.forEach { (topic, count) ->
                Text(stringResource(R.string.vat_graph_topic, stringResource(labelFor(topic)),
                    count.engineRows, count.otherRows), fontSize = 12.sp)
            }
            g.definitionAudit?.let { a ->
                Text(stringResource(R.string.vat_definition_summary), fontSize = 12.sp)
                a.topics.forEach { (topic, c) ->
                    val label = when (topic) {
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_SENSOR -> R.string.vat_topic_sensor
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_LEARN -> R.string.vat_topic_learn
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_RESET -> R.string.vat_topic_reset
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_ALCOHOL -> R.string.vat_topic_ethanol
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_FREEZE_ODOMETER -> R.string.vat_definition_ecm_exact
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_HISTORY -> R.string.vat_topic_history
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.BCM_ODOMETER -> R.string.vat_definition_bcm
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.IPC_ODOMETER -> R.string.vat_definition_ipc
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.DefinitionTopic.ECM_GENERIC_ODOMETER -> R.string.vat_definition_ecm_generic
                    }
                    Text(stringResource(R.string.vat_definition_row, stringResource(label),
                        c.labelRows,c.distinctKeys,c.matchingDefinitions),fontSize=12.sp)
                }
                a.odometerAliases?.let { aliases ->
                    Text(stringResource(R.string.vat_odometer_alias_summary,
                        aliases.uniqueDefinitionPositions,aliases.sharedBcmIpc,
                        aliases.sharedBcmEcm,aliases.sharedIpcEcm,aliases.sharedAllThree),
                        fontSize = 12.sp)
                }
            }
            g.parentAudit?.let { a ->
                Text(stringResource(R.string.vat_parent_summary, a.distinctParents), fontSize = 12.sp)
                a.topics.forEach { (topic, c) ->
                    Text(stringResource(R.string.vat_parent_row, stringResource(labelFor(topic)),
                        c.dataLists, c.freezeFrameLists, c.controlParameters, c.otherParents), fontSize = 12.sp)
                }
                // The exact ECM Odometer label on both reviewed GM Global
                // editions belongs to freeze-frame/failure-record menus only.
                // Never promote historical context into a live total reading.
                a.topics[VatStringTableReview.Topic.ODOMETER]?.let { odometer ->
                    if (odometer.dataLists > 0 &&
                        odometer.freezeFrameLists == odometer.dataLists &&
                        odometer.controlParameters == 0) {
                        Text(stringResource(R.string.vat_ecm_odometer_freeze_only), fontSize = 12.sp)
                    }
                }
                a.topics[VatStringTableReview.Topic.RESET]?.let { reset ->
                    if (reset.controlParameters > 0) {
                        Text(stringResource(R.string.vat_flexfuel_reset_control_warning), fontSize = 12.sp)
                    }
                }
            }
            g.hvacAudit?.let { audit ->
                Text(stringResource(R.string.vat_hvac_summary), fontSize = 12.sp)
                audit.topics.forEach { (topic, c) ->
                    val label = when (topic) {
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.BLOWER_SWITCH -> R.string.vat_hvac_blower
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.AC_SWITCH -> R.string.vat_hvac_ac
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.AIR_INLET -> R.string.vat_hvac_inlet
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.AIR_MODE -> R.string.vat_hvac_mode
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.TEMPERATURE_DOOR -> R.string.vat_hvac_temperature
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.REAR_DEFOG -> R.string.vat_hvac_rear_defog
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.INDICATOR -> R.string.vat_hvac_indicator
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.LEARN_OR_CONFIGURATION -> R.string.vat_hvac_learn
                        com.camarodiag.gen5.data.obd.VatObjectGraphReview.HvacTopic.OBSERVATION -> R.string.vat_hvac_observation
                    }
                    Text(stringResource(R.string.vat_hvac_row, stringResource(label), c.moduleRows,
                        c.distinctKeys,c.matchingDefinitions,c.dataParents,c.controlParents,c.otherParents,
                        c.controlParentsWithDefinition),fontSize=12.sp)
                }
                Text(stringResource(R.string.vat_hvac_warning), fontSize=12.sp)
            }
            g.localNumericEvidence?.let { evidence ->
                var expanded by remember(evidence) { mutableStateOf(false) }
                OutlinedButton(onClick = { expanded = !expanded }, modifier=Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.vat_numeric_toggle, evidence.rows.size))
                }
                Text(stringResource(R.string.vat_numeric_status, evidence.unresolvedDefinitions),fontSize=12.sp)
                if (evidence.truncated) Text(stringResource(R.string.vat_numeric_truncated),fontSize=12.sp)
                if (expanded) {
                    // Local only: never copy these field tuples to the AI or corpus.
                    r.sourceVatSha256?.let { hash ->
                        r.sourceVatBytes?.let { bytes ->
                            Text(stringResource(R.string.vat_numeric_source, hash, bytes), fontSize=11.sp)
                        }
                    }
                    evidence.rows.take(100).forEach { row ->
                        Text(stringResource(R.string.vat_numeric_row, row.topic,
                            row.numericFields.joinToString(" | "),
                            row.conversionArrayCounts.joinToString(" / ") { it?.toString() ?: "?" },
                            stringResource(if (row.linkedControlParent) R.string.vat_numeric_control else R.string.vat_numeric_other)),
                            fontSize=11.sp)
                        Text(stringResource(R.string.vat_numeric_key, row.definitionKey ?: "—"), fontSize=11.sp)
                        Text(stringResource(R.string.vat_numeric_context,
                            row.moduleLabel ?: "—", row.moduleStringPosition?.toString() ?: "—",
                            row.exactLabel ?: "—"), fontSize=11.sp)
                        Text(stringResource(R.string.vat_numeric_positions,
                            row.definitionPosition, row.keyStringPosition, row.labelStringPosition,
                            row.numericArrayPosition, row.numericObjectPosition,
                            row.conversionArrayPositions.joinToString(" / ")), fontSize=11.sp)
                        row.navigationReferences.take(8).forEach { ref ->
                            Text(stringResource(R.string.vat_numeric_navigation_reference,
                                ref.rootPosition, ref.statePosition, ref.targetPosition), fontSize=11.sp)
                        }
                        if (row.navigationReferences.size > 8)
                            Text(stringResource(R.string.vat_numeric_navigation_limit,
                                row.navigationReferences.size), fontSize=11.sp)
                        row.moduleNavigationReferences.take(8).forEach { ref ->
                            Text(stringResource(R.string.vat_numeric_module_reference,
                                ref.rootPosition, ref.statePosition, ref.targetPosition), fontSize=11.sp)
                        }
                        if (row.moduleNavigationReferences.size > 8)
                            Text(stringResource(R.string.vat_numeric_navigation_limit,
                                row.moduleNavigationReferences.size), fontSize=11.sp)
                        if (row.sharedFamilySourceIndices.isNotEmpty() || row.sharedSelectionSourceIndices.isNotEmpty())
                            Text(stringResource(R.string.vat_numeric_shared_states,
                                row.sharedFamilySourceIndices.joinToString(" / ").ifEmpty { "—" },
                                row.sharedSelectionSourceIndices.joinToString(" / ").ifEmpty { "—" }),fontSize=11.sp)
                        row.menuNavigationPaths.take(8).forEach { path ->
                            Text(stringResource(R.string.vat_numeric_menu_path,
                                path.reference.rootPosition, path.reference.statePosition,
                                path.reference.targetPosition, path.arrayPosition, path.labelRowPosition), fontSize=11.sp)
                        }
                        if (row.menuNavigationPaths.size > 8)
                            Text(stringResource(R.string.vat_numeric_menu_path_limit,
                                row.menuNavigationPaths.size), fontSize=11.sp)
                        row.conversionObjects.forEachIndexed { index, candidate ->
                            candidate?.let {
                                Text(stringResource(R.string.vat_numeric_conversion_detail, index + 1,
                                    it.position, it.scalarFields.joinToString(" | ") { field ->
                                        "${field.index}:${field.tag}=${field.value}"
                                    }),fontSize=11.sp)
                            }
                        }
                        row.controlParents.take(8).forEach { parent ->
                            Text(stringResource(R.string.vat_numeric_parent_detail, parent.position,
                                parent.scalarFields.joinToString(" | ") { field ->
                                    "${field.index}:${field.tag}=${field.value}"
                                }.ifEmpty { "—" }),fontSize=11.sp)
                        }
                        if (row.controlParents.size > 8)
                            Text(stringResource(R.string.vat_numeric_parent_display_limit, row.controlParents.size),fontSize=11.sp)
                        if (row.linkedControlParent) {
                            Text(stringResource(R.string.vat_numeric_parent_positions,
                                row.controlParentPositions.joinToString(" / ").ifEmpty { "—" }), fontSize=11.sp)
                        }
                    }
                    if (evidence.rows.size > 100) Text(stringResource(R.string.vat_numeric_display_limit),fontSize=12.sp)
                    Text(stringResource(R.string.vat_numeric_warning),fontSize=12.sp)
                }
            }
            Text(stringResource(R.string.vat_graph_selection, g.lfxT43Links, g.lfxFpcmLinks, g.zetaE39Conditions), fontSize = 12.sp)
            g.localSelectionEvidence?.let { local ->
                local.rows.take(8).forEachIndexed { index, source ->
                    Text(stringResource(R.string.vat_source_index,index),fontSize=11.sp)
                    Text(stringResource(R.string.vat_selection_source,source.kind.name,
                        source.objectPosition,source.conditionStringPosition,source.arrayPositions.joinToString(" / ")),fontSize=11.sp)
                    source.navigationReferences.take(8).forEach { ref ->
                        Text(stringResource(R.string.vat_numeric_navigation_reference,
                            ref.rootPosition,ref.statePosition,ref.targetPosition),fontSize=11.sp)
                    }
                }
                if (local.truncated || local.rows.size > 8 || local.rows.any { it.navigationReferences.size > 8 })
                    Text(stringResource(R.string.vat_selection_source_limit),fontSize=11.sp)
            }
            g.localFamilyEvidence?.let { local ->
                local.rows.take(8).forEachIndexed { index, source ->
                    Text(stringResource(R.string.vat_family_source,index,source.family.name,
                        source.reference.rootPosition,source.reference.statePosition,source.reference.targetPosition,
                        source.moduleNodePosition,source.choiceArrayPosition,source.choicePosition),fontSize=11.sp)
                }
                if (local.truncated || local.rows.size > 8)
                    Text(stringResource(R.string.vat_family_source_limit),fontSize=11.sp)
            }
        } ?: Text(stringResource(R.string.vat_graph_missing), fontSize = 12.sp)
        r.directory?.let { d ->
            Text(stringResource(R.string.vat_directory_summary,d.rows,d.namedRows,d.propertyPairs,d.childGroups),fontSize=12.sp)
            d.camaro2012.forEach { o ->
                Text(stringResource(R.string.vat_directory_choices,
                    stringResource(if(o.market==com.camarodiag.gen5.data.obd.VatVehicleDirectoryReview.Market.GLOBAL)
                        R.string.vat_directory_global else R.string.vat_directory_china),
                    o.questionGroups,o.engineChoices,o.engines.sortedBy{it.ordinal}.joinToString(", "),
                    o.transmissionChoices),fontSize=12.sp)
            }
            d.localPositions?.let { local ->
                local.indexReferences?.let { refs ->
                    Text(stringResource(R.string.vat_directory_index_summary,refs.size),fontSize=11.sp)
                    refs.take(16).forEach { ref ->
                        Text(stringResource(R.string.vat_directory_index_entry,
                            ref.indexPosition,ref.rowPosition),fontSize=11.sp)
                    }
                    if (refs.size > 16 || local.indexReferencesTruncated)
                        Text(stringResource(R.string.vat_directory_local_limit),fontSize=11.sp)
                }
                local.vehicles.take(8).forEach { vehicle ->
                    Text(stringResource(R.string.vat_directory_local_vehicle,
                        vehicle.rowPosition, vehicle.rootGroupPosition),fontSize=11.sp)
                    vehicle.questions.take(8).forEach { question ->
                        Text(stringResource(R.string.vat_directory_local_question,
                            question.groupPosition,
                            question.carrierRowPositions.take(8).joinToString(" / ").ifEmpty { "—" },
                            question.choices.take(8).joinToString(" / ") { "${it.label}: ${it.rowPosition}" }.ifEmpty { "—" }),
                            fontSize=11.sp)
                    }
                }
                if (local.truncated || local.vehicles.size > 8 || local.vehicles.any { vehicle ->
                    vehicle.questions.size > 8 || vehicle.questions.any {
                        it.carrierRowPositions.size > 8 || it.choices.size > 8
                    }
                }) Text(stringResource(R.string.vat_directory_local_limit),fontSize=11.sp)
            }
            if(d.camaro2012.isEmpty())Text(stringResource(R.string.vat_directory_no_camaro),fontSize=12.sp)
        }
        r.navigation?.let { n ->
            Text(stringResource(R.string.vat_navigation_summary,n.roots,n.states,n.directoryReferences,n.objectReferences),fontSize=12.sp)
            Text(stringResource(R.string.vat_navigation_coverage,n.distinctGraphReferences,n.repeatedGraphReferences,n.indexedStates,n.unindexedStates),fontSize=12.sp)
            Text(stringResource(R.string.vat_navigation_families,n.ecuIdReferences,n.e39References,n.e39aReferences,n.bothFamilyReferences),fontSize=12.sp)
        }
        r.functions?.let { f ->
            Text(stringResource(R.string.vat_function_summary, f.entries, f.distinctNameGroups,
                f.libraryReferences, f.distinctLibraryGroups), fontSize = 12.sp)
        }
        Text(stringResource(R.string.vat_review_warning), fontSize = 12.sp)
        OutlinedButton(enabled = enabled && !busy, onClick = {
            val evidence = runCatching { KnowledgeAssetChatEvidence.vatSource(r) }.getOrNull()
            if (evidence == null) {
                failed = true
                report = null
            } else onExplain(evidence)
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.vat_review_explain)) }
    }
}
