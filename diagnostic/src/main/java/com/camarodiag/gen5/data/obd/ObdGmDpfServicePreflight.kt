package com.camarodiag.gen5.data.obd

/** Documentary read-only checklist for GM 2010 G/H full-size van diesel,
 * Electrical Manual pp. A-43/A-44. Never equate the OEM output-control
 * routine with SAE Mode 08 TID 02 without a separately verified binding.
 * Inputs must come from the selected ECU or an explicit technician check;
 * generic PID values are not automatically substituted for OEM sensors.
 */
object ObdGmDpfServicePreflight {
    const val PROFILE = "GM-GH-2010-DIESEL-SERVICE-REGENERATION"
    const val SOURCE = "https://www.gmupfitter.com/wp-content/uploads/2021/05/2010_GH_Van_Elec_1_7_D1_100813.pdf#page=53"
    enum class State { SATISFIED, NOT_SATISFIED, UNVERIFIED }
    data class Evidence(
        val applicabilityConfirmed:Boolean = false,
        val activeDtcs:Set<String>? = null,
        val batteryVolts:Double? = null,
        val rpm:Double? = null,
        val egt1C:Double? = null,
        val egt2C:Double? = null,
        val ect1C:Double? = null,
        val pedalsReleased:Boolean? = null,
        val parkedWithBrake:Boolean? = null,
        val fuelPercent:Double? = null,
        val serviceProcedureIndicated:Boolean? = null,
        val workshopSafetyVerified:Boolean? = null,
        val fluidLevelsVerified:Boolean? = null
    )
    data class Assessment(val checks:Map<String,State>) {
        val allChecksSatisfied:Boolean get()=checks.size==13&&checks.values.all { it==State.SATISFIED }
        val mode08BindingVerified:Boolean get()=false
        val activationAuthorized:Boolean get()=false
    }
    fun assess(e:Evidence):Assessment {
        fun flag(value:Boolean?)=when(value){
            true->State.SATISFIED;false->State.NOT_SATISFIED;null->State.UNVERIFIED
        }
        fun number(value:Double?,valid:(Double)->Boolean)=
            if(value==null||!value.isFinite())State.UNVERIFIED else flag(valid(value))
        // Impossible temperatures are invalid evidence, not satisfied OEM conditions.
        fun exhaustTemperature(value:Double?) =
            if(value != null && value <= -273.15) State.UNVERIFIED else number(value){it<400.0}
        if(!e.applicabilityConfirmed)return Assessment(mapOf("profile_applicability" to State.UNVERIFIED))
        return Assessment(linkedMapOf(
            "profile_applicability" to State.SATISFIED,
            "active_dtcs" to flag(e.activeDtcs?.let { codes -> codes.isNotEmpty() && codes.all { it in setOf("P2463","P244B") } }),
            "battery_voltage" to number(e.batteryVolts){it>10.0},
            "engine_speed" to number(e.rpm){it in 600.0..1250.0},
            "egt_sensor_1" to exhaustTemperature(e.egt1C),
            "egt_sensor_2" to exhaustTemperature(e.egt2C),
            "coolant_sensor_1" to number(e.ect1C){it in 70.0..115.0},
            "pedals_released" to flag(e.pedalsReleased),
            "park_and_parking_brake" to flag(e.parkedWithBrake),
            "fuel_level" to number(e.fuelPercent){it>15.0&&it<=100.0},
            "service_procedure_indicated" to flag(e.serviceProcedureIndicated),
            "workshop_safety" to flag(e.workshopSafetyVerified),
            "fluid_levels" to flag(e.fluidLevelsVerified)
        ))
    }

    /** A-44: compare the OEM completed-regenerations counter, not a generic
     * DPF status flag. No counter width, rollover or PID is assumed.
     * Scope and chronology are caller-supplied documentary evidence. */
    data class CompletionSample(
        val vin:String,val ecuIdentity:String,val calibrationId:String,
        val capturedAtMs:Long,val completedRegenerations:Long?
    ) {
        internal fun valid()=vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
            ecuIdentity.isNotBlank() && calibrationId.isNotBlank() && capturedAtMs>=0 &&
            (completedRegenerations?.let { it>=0 } ?: false)
    }
    data class CompletionEvidence(
        val before:CompletionSample?,val after:CompletionSample?,
        val procedureCompleted:Boolean?=null,
        val p2002VerificationPassed:Boolean?=null,
        val postServiceFluidLevelsVerified:Boolean?=null,
        val regenerationCompletedAtMs:Long?=null,
        val p2002CheckStartedAtMs:Long?=null,
        val ignitionOffAtMs:Long?=null,
        val ignitionOnAtMs:Long?=null
    )
    data class CompletionAssessment(val counterState:String,val checks:Map<String,State>) {
        val documentaryChecksSatisfied:Boolean get() =
            counterState=="INCREASED_BY_ONE" && checks.size==5 && checks.values.all { it==State.SATISFIED }
        val physicalCompletionVerified:Boolean get()=false
        val mode08BindingVerified:Boolean get()=false
    }
    fun assessCompletion(e:CompletionEvidence):CompletionAssessment {
        fun flag(value:Boolean?)=when(value){
            true->State.SATISFIED;false->State.NOT_SATISFIED;null->State.UNVERIFIED
        }
        val a=e.before;val b=e.after
        val counter=when {
            a==null||b==null||!a.valid()||!b.valid()->"UNVERIFIED"
            a.vin!=b.vin||a.ecuIdentity!=b.ecuIdentity||a.calibrationId!=b.calibrationId->"SCOPE_MISMATCH"
            b.capturedAtMs<=a.capturedAtMs->"ORDER_UNVERIFIED"
            b.completedRegenerations!! < a.completedRegenerations!! ->"COUNTER_DECREASED"
            b.completedRegenerations==a.completedRegenerations->"UNCHANGED"
            b.completedRegenerations!! - a.completedRegenerations!! == 1L ->"INCREASED_BY_ONE"
            else->"UNEXPECTED_INCREMENT"
        }
        // GM A-44 step 23: begin P2002 verification within ten minutes of completion.
        val finished=e.regenerationCompletedAtMs; val started=e.p2002CheckStartedAtMs
        val timing=when {
            counter!="INCREASED_BY_ONE" || finished==null || started==null || finished<0 || started<0 -> State.UNVERIFIED
            finished<=a!!.capturedAtMs || started<finished || started>b!!.capturedAtMs -> State.NOT_SATISFIED
            started-finished>600_000L -> State.NOT_SATISFIED
            else -> State.SATISFIED
        }
        val off=e.ignitionOffAtMs; val on=e.ignitionOnAtMs
        val ignition=when {
            finished==null || started==null || off==null || on==null ||
                finished<0 || started<0 || off<0 || on<0 -> State.UNVERIFIED
            off<finished || on<off || on>started || on-off<90_000L -> State.NOT_SATISFIED
            else -> State.SATISFIED
        }
        return CompletionAssessment(counter,linkedMapOf(
            "ignition_off_cycle" to ignition,
            "p2002_timing" to timing,
            "procedure_completed" to flag(e.procedureCompleted),
            "p2002_verification" to flag(e.p2002VerificationPassed),
            "post_service_fluid_levels" to flag(e.postServiceFluidLevelsVerified)
        ))
    }
}
