package com.camarodiag.gen5.ui

/** Exact lazy-list section order, including the two conditional panels. */
internal object CalibrationWorkspaceNavigation {
    fun keys(showDoIp: Boolean, hasLfxPanel: Boolean): List<String> = buildList {
        add("workspace")
        if (showDoIp) add("doip")
        add("vehicle")
        if (hasLfxPanel) add("lfx")
        addAll(listOf("coverage", "identity", "signals", "obdb", "trace", "files", "maps", "memory", "expert"))
    }
}
