package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class LiveSensorPresetsTest {
    @Test fun presetsOfferOnlyObservedMeasurements() {
        val observed=setOf("RPM","ECT","STFT","UNKNOWN")
        assertEquals(setOf("RPM","STFT"),LiveSensorPresets.available(LiveSensorPresets.groups.first(),observed))
        assertTrue(LiveSensorPresets.groups.all{LiveSensorPresets.available(it,emptySet()).isEmpty()})
    }
    @Test fun editingDuringPartialRediscoveryKeepsExistingChoicesButNotInventedIds() {
        val previous=setOf("RPM","ETHANOL")
        val observed=setOf("RPM","ECT")
        assertEquals(setOf("RPM","ECT","ETHANOL"),LiveSensorPresets.retainSelection(
            setOf("RPM","ECT","ETHANOL","UNKNOWN"),observed,previous))
        assertEquals(setOf("ECT"),LiveSensorPresets.retainSelection(setOf("ECT"),observed,previous))
    }
}
