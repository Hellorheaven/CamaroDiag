package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class FlexFuelSensorCatalogTest {
    @Test fun lfxYearsAreBoundedAndPartIsExplicitlyCandidate() {
        for (year in 2012..2015) {
            val fitment = requireNotNull(FlexFuelSensorCatalog.find(year, "LFX"))
            assertEquals("13577429", fitment.candidateGmPart)
            assertEquals("Continental SE1004S", fitment.candidateSupplierPart)
            assertNotNull(fitment.partSource)
        }
        assertNull(FlexFuelSensorCatalog.find(2011, "LFX"))
        assertNull(FlexFuelSensorCatalog.find(2016, "LFX"))
    }
    @Test fun sameYearDifferentEnginesUseDifferentKits() {
        val lfx = requireNotNull(FlexFuelSensorCatalog.find(2012, "LFX"))
        val ss = requireNotNull(FlexFuelSensorCatalog.find(2012, "LS3"))
        val zl1 = requireNotNull(FlexFuelSensorCatalog.find(2012, "LSA"))
        assertNotEquals(lfx.kitUrl, ss.kitUrl)
        assertNotEquals(ss.kitUrl, zl1.kitUrl)
        assertNull(ss.candidateGmPart)
        assertNull(zl1.candidateGmPart)
    }
    @Test fun unsupportedProfilesNeverInheritAnotherEngineRecommendation() {
        assertNull(FlexFuelSensorCatalog.find(2011, "LLT"))
        assertNull(FlexFuelSensorCatalog.find(2018, "LGX"))
        assertNull(FlexFuelSensorCatalog.find(2018, "LTG"))
        assertNull(FlexFuelSensorCatalog.find(2016, "LT4"))
        assertNull(FlexFuelSensorCatalog.find(2013, "LS7"))
        assertNull(FlexFuelSensorCatalog.find(2025, "LT1"))
        assertNotNull(FlexFuelSensorCatalog.find(2014, "LS7"))
        assertNotNull(FlexFuelSensorCatalog.find(2024, "LT4"))
    }

    @Test fun normalizesRpoWithoutGuessingFromPartialCodes() {
        assertEquals(FlexFuelSensorCatalog.find(2012, "LFX"), FlexFuelSensorCatalog.find(2012, " lfx "))
        assertEquals(FlexFuelSensorCatalog.find(2015, "L99"), FlexFuelSensorCatalog.find(2015, "l99"))
        assertNull(FlexFuelSensorCatalog.find(2012, "LFX/LS3"))
        assertNull(FlexFuelSensorCatalog.find(2012, "3.6"))
        assertNull(FlexFuelSensorCatalog.find(2012, "unknown"))
        assertNull(FlexFuelSensorCatalog.find(2011, " lfx "))
    }
}
