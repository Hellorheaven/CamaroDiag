package com.camarodiag.gen5.data.obd

/** Documentary observations for the Chevrolet Captiva 2009 diesel procedure.
 * The OEM soot-mass field is not presumed to be a generic PID.
 * No connection, routine selection, actuation or permission is provided. */
object ObdChevroletCaptivaDpfPreflight {
    const val PROFILE = "CHEVROLET-CAPTIVA-2009-DIESEL-SERVICE-REGENERATION"
    const val SOURCE = "https://gm.saturn.team/Chevrolet/Captiva/2009/99/10/7709/161997"
    data class Evidence(
        val applicabilityConfirmed:Boolean = false,
        val diagnosticSystemChecked:Boolean? = null,
        val coolantLevelCorrect:Boolean? = null,
        val dtcCheckClear:Boolean? = null,
        val mechanicalConditionClear:Boolean? = null,
        val dpfNoSootLeak:Boolean? = null,
        val workshopSafety:Boolean? = null,
        val sootMassGrams:Double? = null
    )
    data class Assessment(val checks:Map<String,ObdGmDpfServicePreflight.State>) {
        // A normal diagnostic reference is not an ECU admission criterion.
        val allChecksSatisfied get() = false
        val diagnosticChecksSatisfied get() = checks.size==8 &&
            checks.values.all { it==ObdGmDpfServicePreflight.State.SATISFIED }
        val mode08BindingVerified get() = false
        val activationAuthorized get() = false
    }
    fun assess(e:Evidence):Assessment {
        fun flag(value:Boolean?)=when(value){
            true->ObdGmDpfServicePreflight.State.SATISFIED
            false->ObdGmDpfServicePreflight.State.NOT_SATISFIED
            null->ObdGmDpfServicePreflight.State.UNVERIFIED
        }
        if(!e.applicabilityConfirmed)return Assessment(mapOf("profile_applicability" to flag(null)))
        val mass=e.sootMassGrams
        return Assessment(linkedMapOf(
            "profile_applicability" to flag(true),
            "diagnostic_system_checked" to flag(e.diagnosticSystemChecked),
            "coolant_level_correct" to flag(e.coolantLevelCorrect),
            "dtc_check_clear" to flag(e.dtcCheckClear),
            "mechanical_condition_clear" to flag(e.mechanicalConditionClear),
            "dpf_no_soot_leak" to flag(e.dpfNoSootLeak),
            "workshop_safety" to flag(e.workshopSafety),
            "soot_mass_grams" to flag(if(mass==null||!mass.isFinite()||mass<0) null else mass<5.0)
        ))
    }
}
