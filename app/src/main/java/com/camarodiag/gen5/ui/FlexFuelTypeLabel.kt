package com.camarodiag.gen5.ui

import androidx.annotation.StringRes
import com.camarodiag.gen5.R

/** Display mapping for the existing SAE Mode 01 PID 51 decoder.
 * Keep the raw code in observations and exports; a label is not evidence
 * of FlexFuel activation, hardware or calibration compatibility.
 */
@StringRes
internal fun flexFuelTypeLabelRes(code: Int): Int = when (code) {
    0x00 -> R.string.flexfuel_fueltype_none
    0x01 -> R.string.flexfuel_fueltype_gasoline
    0x02 -> R.string.flexfuel_fueltype_methanol
    0x03 -> R.string.flexfuel_fueltype_ethanol
    0x04 -> R.string.flexfuel_fueltype_diesel
    0x05 -> R.string.flexfuel_fueltype_lpg
    0x06 -> R.string.flexfuel_fueltype_cng
    0x07 -> R.string.flexfuel_fueltype_propane
    0x08 -> R.string.flexfuel_fueltype_electric
    0x09 -> R.string.flexfuel_fueltype_bi_gas
    0x0A -> R.string.flexfuel_fueltype_bi_meth
    0x0B -> R.string.flexfuel_fueltype_bi_eth
    0x0C -> R.string.flexfuel_fueltype_bi_lpg
    0x0D -> R.string.flexfuel_fueltype_bi_cng
    0x0E -> R.string.flexfuel_fueltype_bi_propane
    0x0F -> R.string.flexfuel_fueltype_bi_electric
    0x10 -> R.string.flexfuel_fueltype_bi_mix
    0x11 -> R.string.flexfuel_fueltype_hyb_gas
    0x12 -> R.string.flexfuel_fueltype_hyb_eth
    0x13 -> R.string.flexfuel_fueltype_hyb_diesel
    0x14 -> R.string.flexfuel_fueltype_hyb_electric
    0x15 -> R.string.flexfuel_fueltype_hyb_mix
    0x16 -> R.string.flexfuel_fueltype_hyb_reg
    0x17 -> R.string.flexfuel_fueltype_bi_diesel
    else -> R.string.flexfuel_fueltype_reserved
}
