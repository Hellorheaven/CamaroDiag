package com.camarodiag.gen5.data.obd

/**
 * Descriptive paired fuel-trim observations, not a diagnosis or tuning target.
 * Never pair samples from different timestamps, responders or sessions.
 * The survey is sequential, not a simultaneous measurement of both banks.
 */
object Lfx2012FuelEvidence {
    data class PairReading(val bank1: Double, val bank2: Double) {
        val differencePercentagePoints: Double get() = bank1 - bank2
    }

    data class PairSummary(
        val count: Int,
        val minimumDifference: Double?,
        val maximumDifference: Double?,
        val meanDifference: Double?,
        val current: PairReading?,
        val lastPairAtUtcMillis: Long?
    )

    data class ContextCoverage(val pid:Int,val reported:Int,val unsupported:Int,
        val noResponse:Int,val notRequested:Int) {
        val total:Int get()=reported+unsupported+noResponse+notRequested
    }

    data class FuelTypeCount(val raw:Int,val mnemonic:String?,val count:Int) {
        val recognized:Boolean get()=mnemonic!=null&&mnemonic!="NONE"
    }

    /** Coverage of the ECU's declared fuel type, not a sensor or calibration test. */
    data class FuelTypeEvidence(val counts:List<FuelTypeCount>,val unsupported:Int,
        val noResponse:Int,val notRequested:Int,val latest:Lfx2012FuelReadOnly.FuelTypeReading?) {
        val reported:Int get()=counts.sumOf{it.count}
        val recognized:Int get()=counts.filter{it.recognized}.sumOf{it.count}
        val total:Int get()=reported+unsupported+noResponse+notRequested
        val distinctRecognizedTypes:Int get()=counts.count{it.recognized}
    }

    /** Coverage of co-observed signals in the same VIN-qualified survey.
     * Raw endpoints are retained, but do not establish actual fuel composition. */
    data class EthanolEvidence(val reported:Int,val zeroRaw:Int,val fullScaleRaw:Int,
        val withFuelType:Int,val withBothTrimPairs:Int,val withOperatingContext:Int,
        val minimum:Double?,val maximum:Double?,val latest:Double?)

    data class Report(
        val surveyCount: Int,
        val identityVerifiedCount: Int,
        val ethanolReportedCount: Int,
        val fuelTypeReportedCount: Int,
        val shortTerm: PairSummary,
        val longTerm: PairSummary,
        val latestSurveyVerified: Boolean,
        val contextCoverage:List<ContextCoverage> = emptyList(),
        val contextualFuelSurveyCount:Int = 0,
        val fuelTypeEvidence:FuelTypeEvidence? = null,
        val ethanolEvidence:EthanolEvidence? = null
    ) {
        val activationVerified: Boolean get() = false
        val sensorVerified: Boolean get() = false
    }

    fun summarize(samples: List<Lfx2012FuelSessionHistory.Sample>): Report {
        require(samples.size in 1..Lfx2012FuelSessionHistory.MAX_SNAPSHOTS)
        val identity = samples.first().identity
        require(samples.all { it.identity == identity })
        require(samples.zipWithNext().all { (a,b) ->
            a.snapshot.observedAtUtcMillis < b.snapshot.observedAtUtcMillis
        })
        fun verified(sample: Lfx2012FuelSessionHistory.Sample): Boolean =
            identity.responder != null && sample.snapshot.verifiedResponder == identity.responder &&
                sample.snapshot.verifiedVin == identity.vin
        fun pair(sample: Lfx2012FuelSessionHistory.Sample, b1: Int, b2: Int): PairReading? {
            if (!verified(sample)) return null
            val a = sample.snapshot.reading(b1).percent ?: return null
            val b = sample.snapshot.reading(b2).percent ?: return null
            return PairReading(a,b)
        }
        fun pairs(b1:Int,b2:Int): PairSummary {
            val observations = samples.mapNotNull { s -> pair(s,b1,b2)?.let { s.snapshot.observedAtUtcMillis to it } }
            val differences = observations.map { it.second.differencePercentagePoints }
            return PairSummary(observations.size,differences.minOrNull(),differences.maxOrNull(),
                if (differences.isEmpty()) null else differences.average(),
                pair(samples.last(),b1,b2),observations.lastOrNull()?.first)
        }
        val qualified = samples.filter(::verified)
        val coverage=LfxFuelOperatingContext.PIDS.map{pid->
            val statuses=qualified.map{s->s.snapshot.operatingContext.firstOrNull{it.pid==pid}?.availability}
            ContextCoverage(pid,statuses.count{it==Lfx2012FuelReadOnly.Availability.REPORTED},
                statuses.count{it==Lfx2012FuelReadOnly.Availability.UNSUPPORTED},
                statuses.count{it==Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE},
                statuses.count{it==null})
        }
        // Count only co-observed replies in one verified sequential survey; do not
        // interpret fuel system numbers as banks or infer comparable load.
        val contextual=qualified.count{s->
            s.snapshot.readings.all{it.availability==Lfx2012FuelReadOnly.Availability.REPORTED} &&
                s.snapshot.operatingContext.size==LfxFuelOperatingContext.PIDS.size &&
                s.snapshot.operatingContext.all{it.availability==Lfx2012FuelReadOnly.Availability.REPORTED}
        }
        val fuelTypes=qualified.map{it.snapshot.fuelType}
        val typeCounts=fuelTypes.filterNotNull().filter{it.raw!=null}
            .groupBy{requireNotNull(it.raw)}.toSortedMap().map{(raw,rows)->
                FuelTypeCount(raw,rows.first().mnemonic,rows.size)
            }
        val typeEvidence=FuelTypeEvidence(typeCounts,
            fuelTypes.count{it?.availability==Lfx2012FuelReadOnly.Availability.UNSUPPORTED},
            fuelTypes.count{it?.availability==Lfx2012FuelReadOnly.Availability.NO_VALID_RESPONSE},
            fuelTypes.count{it==null},samples.last().takeIf(::verified)?.snapshot?.fuelType)
        val ethanol=qualified.filter { it.snapshot.ethanolPercent!=null }
        val percentages=ethanol.map { requireNotNull(it.snapshot.ethanolPercent) }
        val ethanolEvidence=EthanolEvidence(
            ethanol.size,
            ethanol.count{it.snapshot.reading(Lfx2012FuelReadOnly.ETHANOL).raw==0},
            ethanol.count{it.snapshot.reading(Lfx2012FuelReadOnly.ETHANOL).raw==255},
            ethanol.count{it.snapshot.fuelType?.raw!=null},
            ethanol.count{pair(it,Lfx2012FuelReadOnly.STFT_BANK_1,Lfx2012FuelReadOnly.STFT_BANK_2)!=null &&
                pair(it,Lfx2012FuelReadOnly.LTFT_BANK_1,Lfx2012FuelReadOnly.LTFT_BANK_2)!=null},
            ethanol.count{it.snapshot.operatingContext.size==LfxFuelOperatingContext.PIDS.size &&
                it.snapshot.operatingContext.all{r->r.availability==Lfx2012FuelReadOnly.Availability.REPORTED}},
            percentages.minOrNull(),percentages.maxOrNull(),
            samples.last().takeIf(::verified)?.snapshot?.ethanolPercent)
        return Report(samples.size,qualified.size,qualified.count { it.snapshot.ethanolPercent != null },
            qualified.count { it.snapshot.fuelType?.raw != null },
            pairs(Lfx2012FuelReadOnly.STFT_BANK_1,Lfx2012FuelReadOnly.STFT_BANK_2),
            pairs(Lfx2012FuelReadOnly.LTFT_BANK_1,Lfx2012FuelReadOnly.LTFT_BANK_2),
            verified(samples.last()),coverage,contextual,typeEvidence,ethanolEvidence)
    }
}
