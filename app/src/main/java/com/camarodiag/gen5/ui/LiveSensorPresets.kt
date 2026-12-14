package com.camarodiag.gen5.ui

/** Local dashboard suggestions, not inferred ECU support or diagnoses.
 * All preset members are intersected with observed signal identifiers. */
internal object LiveSensorPresets {
    data class Group(val labelFr:String,val labelEn:String,val ids:Set<String>)

    val groups = listOf(
        Group("Carburant et admission","Fuel and intake",setOf(
            "RPM","LOAD","MAP","MAF","IAT","FUEL_PRESS","ETHANOL","STFT","LTFT","STFT_B2","LTFT_B2","EQ_RATIO")),
        Group("Sondes lambda","Oxygen sensors",setOf(
            "RPM","LOAD","STFT","LTFT","STFT_B2","LTFT_B2","EQ_RATIO",
            "O2_B1S1","O2_B1S2","O2_B1S3","O2_B1S4","WBO2_B1S1","WBO2_B1S2","WBO2_B2S1","WBO2_B2S2",
            "WBO2_I_B1S1","WBO2_I_B1S2","WBO2_I_B2S1","WBO2_I_B2S2")),
        Group("Températures et alimentation","Temperatures and supply",setOf(
            "RPM","ECT","IAT","AMBIENT","BAT")),
        Group("Conduite et charge","Driving and load",setOf(
            "RPM","SPD","LOAD","ABS_LOAD","TPS","REL_TPS","CMD_TPS","ABS_TPS_B","ABS_TPS_C","APP_D","APP_E","APP_F","TIMING"))
    )

    fun available(group:Group,observed:Set<String>):Set<String> = group.ids.intersect(observed)

    /** Choices not observed on reconnect survive normal edits; a preset or
     * explicit deselection can remove them. Never invent a new hidden ID. */
    fun retainSelection(pending:Set<String>,observed:Set<String>,previous:Set<String>):Set<String> =
        pending.intersect(observed + previous)
}
