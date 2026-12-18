package com.camarodiag.gen5.ui

import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import org.junit.Assert.*
import org.junit.Test

class FlexFuelTypeLabelTest {
    @Test fun allDecodedFuelTypesHaveDistinctLocalizedLabels() {
        val expected = listOf(
            R.string.flexfuel_fueltype_none,
            R.string.flexfuel_fueltype_gasoline,
            R.string.flexfuel_fueltype_methanol,
            R.string.flexfuel_fueltype_ethanol,
            R.string.flexfuel_fueltype_diesel,
            R.string.flexfuel_fueltype_lpg,
            R.string.flexfuel_fueltype_cng,
            R.string.flexfuel_fueltype_propane,
            R.string.flexfuel_fueltype_electric,
            R.string.flexfuel_fueltype_bi_gas,
            R.string.flexfuel_fueltype_bi_meth,
            R.string.flexfuel_fueltype_bi_eth,
            R.string.flexfuel_fueltype_bi_lpg,
            R.string.flexfuel_fueltype_bi_cng,
            R.string.flexfuel_fueltype_bi_propane,
            R.string.flexfuel_fueltype_bi_electric,
            R.string.flexfuel_fueltype_bi_mix,
            R.string.flexfuel_fueltype_hyb_gas,
            R.string.flexfuel_fueltype_hyb_eth,
            R.string.flexfuel_fueltype_hyb_diesel,
            R.string.flexfuel_fueltype_hyb_electric,
            R.string.flexfuel_fueltype_hyb_mix,
            R.string.flexfuel_fueltype_hyb_reg,
            R.string.flexfuel_fueltype_bi_diesel
        )
        assertEquals(24, expected.toSet().size)
        for (code in 0..255) {
            val row = Lfx2012FuelReadOnly.FuelTypeReading(Lfx2012FuelReadOnly.Availability.REPORTED, code)
            if (row.mnemonic != null) {
                assertEquals(expected[code], flexFuelTypeLabelRes(code))
            } else {
                assertEquals(R.string.flexfuel_fueltype_reserved, flexFuelTypeLabelRes(code))
            }
        }
        assertEquals(R.string.flexfuel_fueltype_reserved, flexFuelTypeLabelRes(-1))
        assertEquals(R.string.flexfuel_fueltype_reserved, flexFuelTypeLabelRes(256))
    }
}
