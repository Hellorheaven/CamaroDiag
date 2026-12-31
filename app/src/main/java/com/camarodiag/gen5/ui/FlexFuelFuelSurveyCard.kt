package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.domain.model.VehicleProfile
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import com.camarodiag.gen5.ui.theme.TextPrimary
import com.camarodiag.gen5.ui.theme.WarnRed
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Read-only SAE fuel observations for LFX 2013–2015; no 2012-specific identity or parts claims. */
@Composable
internal fun LfxFuelSurveyCard(
    state: CalibrationWorkspaceState,
    vehicle: VehicleProfile,
    isConnected: Boolean,
    canReadSurvey: Boolean,
    fuelSurveyAvailable: Boolean,
    canExportFuelHistory: Boolean,
    busy: Boolean,
    onRead: () -> Unit,
    onStop: () -> Unit,
    onExport: () -> Unit
) {
    val vin = vehicle.vin.trim().uppercase(Locale.ROOT)
    val profileMatches = Lfx2012FuelReadOnly.isFuelSurveyProfile(
        vehicle.modelYear, vehicle.engine.rpo, vin
    )
    val physicalRouteConnected = isConnected || state.isJ2534BridgeConnected
    val history = state.fuelHistorySummary?.takeIf {
        profileMatches && it.session.vin == vin
    }
    val sample = state.fuelReadOnlySnapshot?.takeIf {
        history != null && it.verifiedVin == history.session.vin &&
            it.verifiedResponder != null && it.verifiedResponder == history.session.responder &&
            it.observedAtUtcMillis == history.endedAtUtcMillis &&
            it.source == history.session.source
    }
    val current = sample?.takeIf {
        physicalRouteConnected && fuelSurveyAvailable && !state.isFuelSnapshotReading &&
            state.fuelSnapshotError.isBlank()
    }

    Card {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                stringResource(R.string.flexfuel_lfx_survey_title),
                color = CamaroAmber,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.flexfuel_lfx_survey_scope),
                color = TextMuted,
                fontSize = 11.sp
            )
            if (!fuelSurveyAvailable) {
                Text(
                    stringResource(R.string.flexfuel_lfx2012_channel_required),
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }
            OutlinedButton(
                onClick = onRead,
                enabled = canReadSurvey && !busy && !state.isFuelSnapshotReading
            ) {
                Text(stringResource(R.string.flexfuel_lfx2012_read_fuel))
            }

            val ethanolHistory = history?.readings?.firstOrNull {
                it.pid == Lfx2012FuelReadOnly.ETHANOL
            }
            ethanolHistory?.takeIf {
                it.reportedCount > 0 && it.minimum != null && it.maximum != null
            }?.let { range ->
                Text(
                    stringResource(
                        R.string.flexfuel_lfx2012_history_range,
                        range.reportedCount,
                        requireNotNull(range.minimum),
                        requireNotNull(range.maximum)
                    ),
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
            if (ethanolHistory != null && ethanolHistory.reportedCount > 0 &&
                (ethanolHistory.currentSnapshotPercent == null || current == null)
            ) {
                Text(
                    stringResource(R.string.flexfuel_lfx2012_ethanol_no_current_measurement),
                    color = WarnRed,
                    fontSize = 11.sp
                )
            }
            if (history != null && history.count > 0) {
                OutlinedButton(
                    onClick = onExport,
                    enabled = canExportFuelHistory && !busy && !state.isFuelSnapshotReading
                ) {
                    Text(stringResource(R.string.flexfuel_lfx2012_export_history, history.count))
                }
            }
            if (state.isFuelSnapshotReading) {
                CircularProgressIndicator()
                Text(stringResource(R.string.flexfuel_lfx2012_reading_fuel),
                    color = TextMuted, fontSize = 11.sp)
                OutlinedButton(onClick = onStop) {
                    Text(stringResource(R.string.can_sniffer_stop))
                }
            }
            if (sample != null) {
                if (state.fuelSnapshotError.isNotBlank()) {
                    Text(stringResource(R.string.flexfuel_lfx2012_retained_sample),
                        color = CamaroAmber, fontSize = 12.sp)
                } else if (current == null) {
                    Text(stringResource(R.string.flexfuel_paired_not_current),
                        color = CamaroAmber, fontSize = 12.sp)
                }
                val source = if (sample.source == Lfx2012FuelReadOnly.Source.J2534)
                    stringResource(R.string.flexfuel_lfx2012_source_j2534)
                else stringResource(R.string.flexfuel_lfx2012_source_elm)
                Text(
                    stringResource(
                        R.string.flexfuel_lfx2012_observed_source,
                        source,
                        DateFormat.getDateTimeInstance().format(Date(sample.observedAtUtcMillis))
                    ),
                    color = TextMuted,
                    fontSize = 11.sp
                )
                sample.readings.forEach { reading ->
                    val label = when (reading.pid) {
                        Lfx2012FuelReadOnly.ETHANOL -> R.string.flexfuel_lfx2012_pid_ethanol
                        Lfx2012FuelReadOnly.STFT_BANK_1 -> R.string.flexfuel_lfx2012_pid_stft_b1
                        Lfx2012FuelReadOnly.LTFT_BANK_1 -> R.string.flexfuel_lfx2012_pid_ltft_b1
                        Lfx2012FuelReadOnly.STFT_BANK_2 -> R.string.flexfuel_lfx2012_pid_stft_b2
                        else -> R.string.flexfuel_lfx2012_pid_ltft_b2
                    }
                    val result = when {
                        reading.availability == Lfx2012FuelReadOnly.Availability.REPORTED &&
                            reading.percent != null ->
                            stringResource(R.string.flexfuel_lfx2012_reported_percent, reading.percent)
                        reading.availability == Lfx2012FuelReadOnly.Availability.UNSUPPORTED ->
                            stringResource(R.string.flexfuel_lfx2012_pid_unsupported)
                        else -> stringResource(R.string.flexfuel_lfx2012_pid_no_response)
                    }
                    Text(stringResource(label) + ": " + result,
                        color = TextPrimary, fontSize = 12.sp)
                }
                sample.fuelType?.let { type ->
                    val result = when (type.availability) {
                        Lfx2012FuelReadOnly.Availability.UNSUPPORTED ->
                            stringResource(R.string.flexfuel_lfx2012_pid_unsupported)
                        Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE ->
                            stringResource(R.string.flexfuel_lfx2012_pid_no_response)
                        Lfx2012FuelReadOnly.Availability.REPORTED -> {
                            val code = requireNotNull(type.raw)
                            val label = stringResource(flexFuelTypeLabelRes(code))
                            "$label (0x${"%02X".format(Locale.ROOT, code)})"
                        }
                    }
                    Text(stringResource(R.string.flexfuel_fueltype_reported, result),
                        color = TextPrimary, fontSize = 12.sp)
                    Text(stringResource(R.string.flexfuel_fueltype_notice),
                        color = TextMuted, fontSize = 11.sp)
                }
                sample.verifiedResponder?.let {
                    Text(stringResource(R.string.flexfuel_lfx2012_can_rx, it),
                        color = TextMuted, fontSize = 11.sp)
                }
                Text(stringResource(R.string.flexfuel_lfx2012_observation_warning),
                    color = CamaroAmber, fontSize = 11.sp)
            }
            if (state.fuelSnapshotCancelled) {
                Text(stringResource(R.string.flexfuel_lfx2012_cancelled),
                    color = TextMuted, fontSize = 11.sp)
            } else if (state.fuelSnapshotError.isNotBlank()) {
                Text(
                    stringResource(R.string.flexfuel_lfx2012_fuel_failed) + " " +
                        state.fuelSnapshotError,
                    color = WarnRed,
                    fontSize = 11.sp
                )
            }
        }
    }
}
