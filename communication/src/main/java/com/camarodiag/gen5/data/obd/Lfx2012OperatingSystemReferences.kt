package com.camarodiag.gen5.data.obd

/** Public editor release notes, not a GM hardware or vehicle applicability catalog.
 * This intentionally remains usable offline without private knowledge assets.
 * An OS may have conflicting published controller labels. Preserve both. */
object Lfx2012OperatingSystemReferences {
    data class Reference(val osId:Long,val family:String,val release:String,val url:String)
    data class Assessment(val osId:Long,val references:List<Reference>){
        val candidates get()=references.map{it.family}.distinct().sorted()
        val ambiguous get()=candidates.size>1
        val hardwareConfirmed get()=false
        val vehicleApplicabilityConfirmed get()=false
        val calibrationCompatible get()=false
    }
    private const val base="https://download.efilive.com/Software/whatsnew_8_4_"
    private fun rows(family:String,release:String,document:Int,vararg ids:Long)=
        ids.map{Reference(it,family,release,base+document+".htm")}
    private val references=
        rows("E39","8.4.75",80,12648907L)+
        rows("E39","8.4.77",80,12643377L,12653091L,12653093L,12655481L,12655477L,12655860L,12666130L,12694744L)+
        rows("E39","8.4.80",80,12654753L)+
        rows("E39","8.4.72",80,12694524L)+
        rows("E39A","8.4.81",91,12654753L)+
        rows("E39","8.4.84",91,12654753L,12663375L)+
        rows("E39","8.4.86",91,12655796L,12656454L,12663375L)+
        rows("E39A","8.4.87",91,12644447L,12661794L)+
        rows("E39","8.4.94",94,12648907L,12666071L)+
        rows("E39A","8.4.94",94,12655860L,12650249L,12657782L)
    private val byOs=references.groupBy{it.osId}
    fun lookup(osId:Long)=Assessment(osId,byOs[osId].orEmpty().toList())
}
