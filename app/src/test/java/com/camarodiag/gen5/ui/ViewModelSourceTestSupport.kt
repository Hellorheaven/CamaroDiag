package com.camarodiag.gen5.ui

import java.io.File

/** Source-level wiring tests follow the façade and its menu implementation. */
internal fun viewModelSources(): String {
    val directory = File("src/main/java/com/camarodiag/gen5/ui")
    return listOf("CanConsoleViewModel.kt", "CalibrationViewModel.kt", "VehicleViewModel.kt", "MileageViewModel.kt", "ObdScanViewModel.kt", "ConnectionViewModel.kt", "ModulesViewModel.kt", "LiveTelemetryViewModel.kt", "DtcViewModel.kt", "ControlViewModel.kt", "FunctionalTestsViewModel.kt", "OwnerSimulatorViewModel.kt", "MainViewModel.kt")
        .joinToString("\n") { File(directory, it).readText() }
}
