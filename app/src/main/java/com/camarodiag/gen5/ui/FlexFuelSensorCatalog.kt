package com.camarodiag.gen5.ui

/** Public supplier fitment leads only; never used to authorize fuel or ECM writes. */
internal object FlexFuelSensorCatalog {
    data class Fitment(
        val kitName: String,
        val kitUrl: String,
        val candidateGmPart: String? = null,
        val candidateSupplierPart: String? = null,
        val partSource: String? = null
    )

    fun find(year: Int, engineRpo: String): Fitment? {
        val rpo = engineRpo.trim().uppercase(java.util.Locale.ROOT)
        return when {
        rpo == "LFX" && year in 2012..2015 -> Fitment(
            "DSX Tuning Camaro LFX",
            "https://dsxtuning.com/products/flex-fuel-kit-for-2012-2015-camaro-lfx",
            "13577429", "Continental SE1004S",
            "https://www.continental-aftermarket.com/media/3213/oe_ffs_conti_2023.pdf"
        )
        rpo in setOf("LS3", "L99") && year in 2010..2015 ||
            rpo == "LS7" && year in 2014..2015 -> Fitment(
            "DSX Tuning Camaro SS / 1LE / Z28",
            "https://dsxtuning.com/products/dsx-flex-fuel-kit-for-2010-camaro-ss-1le"
        )
        rpo == "LSA" && year in 2012..2015 -> Fitment(
            "DSX Tuning Camaro ZL1",
            "https://dsxtuning.com/products/dsx-flex-fuel-kit-for-12-15-camaro-zl1"
        )
        rpo == "LT1" && year in 2016..2024 -> Fitment(
            "DSX Tuning Camaro SS",
            "https://dsxtuning.com/products/dsx-flex-fuel-kit-for-16-camaro-ss"
        )
        rpo == "LT4" && year in 2017..2024 -> Fitment(
            "DSX Tuning Camaro ZL1",
            "https://dsxtuning.com/products/flex-fuel-kit-for-2017-zl1"
        )
        else -> null
        }
    }
}
