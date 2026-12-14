package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.Lfx2012FuelEvidence
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelEvidencePanel(report: Lfx2012FuelEvidence.Report, current: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Text(stringResource(R.string.flexfuel_paired_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.flexfuel_paired_verified,report.identityVerifiedCount,report.surveyCount),
            fontSize=12.sp)
        Text(stringResource(R.string.flexfuel_paired_coverage,report.ethanolReportedCount,report.fuelTypeReportedCount),
            color=TextMuted,fontSize=11.sp)
        if (!current || !report.latestSurveyVerified)
            Text(stringResource(R.string.flexfuel_paired_not_current),color=CamaroAmber,fontSize=12.sp)
        report.ethanolEvidence?.let { evidence ->
            Text(stringResource(R.string.flexfuel_ethanol_evidence_title),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
            Text(stringResource(R.string.flexfuel_ethanol_evidence_counts,evidence.reported,evidence.zeroRaw,
                evidence.fullScaleRaw),fontSize=11.sp,color=TextMuted)
            Text(stringResource(R.string.flexfuel_ethanol_evidence_joint,evidence.withFuelType,
                evidence.withBothTrimPairs,evidence.withOperatingContext),fontSize=11.sp,color=TextMuted)
            val minimum=evidence.minimum
            val maximum=evidence.maximum
            if(minimum!=null&&maximum!=null)
                Text(stringResource(R.string.flexfuel_ethanol_evidence_range,minimum,maximum),fontSize=12.sp)
            val latest=evidence.latest
            if(current&&report.latestSurveyVerified&&latest!=null)
                Text(stringResource(R.string.flexfuel_ethanol_evidence_current,latest),fontSize=12.sp)
            else Text(stringResource(R.string.flexfuel_ethanol_evidence_missing),fontSize=11.sp,color=TextMuted)
            Text(stringResource(R.string.flexfuel_ethanol_evidence_limit),fontSize=11.sp,color=TextMuted)
        }
        report.fuelTypeEvidence?.let { evidence ->
            Text(stringResource(R.string.flexfuel_type_evidence_title),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
            Text(stringResource(R.string.flexfuel_type_evidence_counts,evidence.reported,evidence.recognized,
                evidence.unsupported,evidence.noResponse,evidence.notRequested),fontSize=11.sp,color=TextMuted)
            evidence.counts.forEach { row ->
                val code=row.raw.toString(16).uppercase(java.util.Locale.ROOT).padStart(2,'0')
                val name=if(row.recognized) row.mnemonic.orEmpty()
                    else stringResource(R.string.flexfuel_type_evidence_unknown)
                Text(stringResource(R.string.flexfuel_type_evidence_row,code,name,row.count),fontSize=11.sp)
            }
            val latest=evidence.latest
            if(current && report.latestSurveyVerified && latest?.raw!=null) {
                val code=requireNotNull(latest.raw).toString(16).uppercase(java.util.Locale.ROOT).padStart(2,'0')
                val name=latest.mnemonic?.takeUnless{it=="NONE"}
                    ?:stringResource(R.string.flexfuel_type_evidence_unknown)
                Text(stringResource(R.string.flexfuel_type_evidence_latest,code,name),fontSize=12.sp)
            } else Text(stringResource(R.string.flexfuel_type_evidence_no_current),fontSize=11.sp,color=TextMuted)
            Text(stringResource(R.string.flexfuel_type_evidence_activation_unknown),fontSize=12.sp,color=CamaroAmber)
        }
        for ((label,pair) in listOf(
            R.string.flexfuel_paired_stft to report.shortTerm,
            R.string.flexfuel_paired_ltft to report.longTerm)) {
            Text(stringResource(label),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
            val minimum=pair.minimumDifference
            val maximum=pair.maximumDifference
            val mean=pair.meanDifference
            if (pair.count>0 && minimum!=null && maximum!=null && mean!=null) {
                Text(stringResource(R.string.flexfuel_paired_summary,pair.count,minimum,maximum,mean),
                    color=TextMuted,fontSize=11.sp)
            } else Text(stringResource(R.string.flexfuel_paired_none),color=TextMuted,fontSize=11.sp)
            val latest=pair.current
            if (current && report.latestSurveyVerified && latest!=null)
                Text(stringResource(R.string.flexfuel_paired_current,latest.bank1,latest.bank2,latest.differencePercentagePoints),
                    fontSize=12.sp)
            else Text(stringResource(R.string.flexfuel_paired_no_current),color=TextMuted,fontSize=11.sp)
        }
        if(report.contextCoverage.isNotEmpty()){
            Text(stringResource(R.string.flexfuel_context_coverage_title),fontWeight=FontWeight.SemiBold,fontSize=12.sp)
            Text(stringResource(R.string.flexfuel_context_coverage_complete,
                report.contextualFuelSurveyCount,report.identityVerifiedCount),fontSize=11.sp)
            report.contextCoverage.forEach{item->
                Text(stringResource(R.string.flexfuel_context_coverage_row,fuelContextTitle(item.pid),
                    item.reported,item.unsupported,item.noResponse,item.notRequested),
                    color=TextMuted,fontSize=11.sp)
            }
            Text(stringResource(R.string.flexfuel_context_coverage_limit),color=TextMuted,fontSize=11.sp)
        }
        Text(stringResource(R.string.flexfuel_paired_limit),color=TextMuted,fontSize=11.sp)
    }
}
