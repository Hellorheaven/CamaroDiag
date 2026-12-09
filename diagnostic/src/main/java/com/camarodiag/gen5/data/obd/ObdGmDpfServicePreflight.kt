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
        if(!e.applicabilityConfirmed)return Assessment(mapOf("profile_applicability" to State.UNVERIFIED))
        return Assessment(linkedMapOf(
            "profile_applicability" to State.SATISFIED,
            "active_dtcs" to flag(e.activeDtcs?.let { codes -> codes.isNotEmpty() && codes.all { it in setOf("P2463","P244B") } }),
            "battery_voltage" to number(e.batteryVolts){it>10.0},
            "engine_speed" to number(e.rpm){it in 600.0..1250.0},
            "egt_sensor_1" to number(e.egt1C){it<400.0},
            "egt_sensor_2" to number(e.egt2C){it<400.0},
            "coolant_sensor_1" to number(e.ect1C){it in 70.0..115.0},
            "pedals_released" to flag(e.pedalsReleased),
            "park_and_parking_brake" to flag(e.parkedWithBrake),
            "fuel_level" to number(e.fuelPercent){it>15.0&&it<=100.0},
            "service_procedure_indicated" to flag(e.serviceProcedureIndicated),
            "workshop_safety" to flag(e.workshopSafetyVerified),
            "fluid_levels" to flag(e.fluidLevelsVerified)
        ))
    }
}
