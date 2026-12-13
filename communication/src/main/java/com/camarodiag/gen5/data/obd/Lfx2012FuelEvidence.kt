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

    data class Report(
        val surveyCount: Int,
        val identityVerifiedCount: Int,
        val ethanolReportedCount: Int,
        val fuelTypeReportedCount: Int,
        val shortTerm: PairSummary,
        val longTerm: PairSummary,
        val latestSurveyVerified: Boolean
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
        return Report(samples.size,qualified.size,qualified.count { it.snapshot.ethanolPercent != null },
            qualified.count { it.snapshot.fuelType?.raw != null },
            pairs(Lfx2012FuelReadOnly.STFT_BANK_1,Lfx2012FuelReadOnly.STFT_BANK_2),
            pairs(Lfx2012FuelReadOnly.LTFT_BANK_1,Lfx2012FuelReadOnly.LTFT_BANK_2),
            verified(samples.last()))
    }
}
