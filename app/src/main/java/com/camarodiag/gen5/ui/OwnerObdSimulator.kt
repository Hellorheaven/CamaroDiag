package com.camarodiag.gen5.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.SocketTimeoutException
import java.time.Instant
import java.util.Locale
import java.util.UUID

/** Deterministic diagnostic-response faults, never physical bus actions. */
internal enum class OwnerSimFault(val response:String?){
    NONE(null), NO_DATA("NO DATA"), BUS_ERROR("BUS ERROR"),
    UNABLE_TO_CONNECT("UNABLE TO CONNECT"), STOPPED("STOPPED")
}

/** Transport fault applied at the next complete request, before dispatch. */
internal enum class OwnerSimLinkFault { NONE, SILENT, DISCONNECT }

/** All values and addresses below are fictional laboratory fixtures. */
internal data class OwnerSimParameters(val rpm:Int=800,val coolant:Int=90,val speed:Int=0,
    val engineDtc:Boolean=false,val transmission:Boolean=false,val fault:OwnerSimFault=OwnerSimFault.NONE,
    val delayMs:Int=0,val linkFault:OwnerSimLinkFault=OwnerSimLinkFault.NONE,
    val labAdmission:Boolean=true,val labWriteAdmission:Boolean=false){
    fun valid()=rpm in 0..8000&&coolant in -40..215&&speed in 0..255&&delayMs in 0..10000
    fun evidence()="RPM=$rpm;COOLANT_C=$coolant;SPEED_KMH=$speed;ENGINE_DTC=$engineDtc;TCM=$transmission;FAULT=${fault.name};DELAY_MS=$delayMs;LINK_FAULT=${linkFault.name};LAB_ADMISSION=$labAdmission;LAB_WRITE_ADMISSION=$labWriteAdmission"
}

/** Independent synthetic ELM bench. No physical adapter or ECU dependencies. */
internal class OwnerElmFixture(private val diesel:Boolean,private val bus:OwnerSimBus=OwnerSimBus.AUTO,
    private val interfaceProfile:OwnerSimInterface=OwnerSimInterface.ELM327,
    private val canRecord:((String,List<Int>)->Unit)?=null,
    private val legacyRecord:((List<Int>)->Unit)?=null) {
    init { require(bus.implemented&&interfaceProfile in setOf(OwnerSimInterface.ELM327,OwnerSimInterface.STN)) }
    private var echo=true
    private var spaces=true
    private var headers=false
    private var lines=false
    private var automatic=true
    private var protocol=bus.initialProtocol
    private val legacy get()=protocol in 1..5
    private val extended get()=protocol==7||protocol==9
    private var priority=0x18
    private var header=defaultHeader(protocol)
    private var filter=""
    private var previous=""
    // Fictional volatile RAM scratch byte reserved exclusively for write-path bench tests.
    // It is neither an OEM DID nor persistent ECU storage.
    private var labScratchByte=0
    private val singleFrameReads=setOf("0100","0120","0140","0101","0104","0105","010B",
        "010C","010D","010F","0110","0111","0113","011C","0142","0151","03","07","0A",
        "0600","0800","0900","0906")
    private fun reset(){
        echo=true;spaces=true;headers=false;lines=false;automatic=true
        selectProtocol(bus.initialProtocol,true);previous=""
    }
    private fun defaultHeader(number:Int)=when(number){1->"616AF1";2,3->"686AF1";4,5->"C233F1";7,9->"18DB33F1";else->"7DF"}
    private fun selectProtocol(number:Int,auto:Boolean){
        protocol=number;automatic=auto;priority=0x18
        header=defaultHeader(protocol)
        filter=""
    }
    private fun hex(n:Int,width:Int=2)="%0${width}X".format(Locale.ROOT,n)
    private fun format(pdu:List<Int>,responder:String=if(extended)"18DAF110" else "7E8"):String {
        fun render(data:List<Int>)=data.joinToString(if(spaces)" " else ""){hex(it)}
        if(legacy){
            if(pdu.size !in 1..7)return "NO DATA"
            val source=if(responder=="7E9")0x11 else 0x10
            val head=when(protocol){1->listOf(0x41,0x6B,source);2,3->listOf(0x48,0x6B,source)
                else->listOf(0x80 or pdu.size,0xF1,source)}
            val bytes=head+pdu
            // PassThru receives logical messages without physical checksum/CRC.
            legacyRecord?.invoke(bytes)
            if(!headers)return render(pdu)
            val check=if(protocol>=3)bytes.sum() and 255 else {
                var crc=255
                for(b in bytes){crc=crc xor b;repeat(8){crc=((crc shl 1) xor (if(crc and 128!=0)0x1D else 0)) and 255}}
                crc xor 255
            }
            return render(bytes+check)
        }
        canRecord?.invoke(responder,pdu.toList())
        if(pdu.size<=7)return if(headers)responder+(if(spaces)" " else "")+
            render(listOf(pdu.size)+pdu) else render(pdu)
        val rows=mutableListOf<String>()
        if(!headers)rows+=hex(pdu.size,3)
        var offset=0;var sequence=0
        while(offset<pdu.size){
            val bytes=pdu.drop(offset).take(if(sequence==0)6 else 7)
            rows+=if(headers)responder+(if(spaces)" " else "")+
                render((if(sequence==0)listOf(0x10 or (pdu.size shr 8),pdu.size and 255)
                    else listOf(0x20 or (sequence and 15)))+bytes)
            else hex(sequence and 15,1)+": "+render(bytes)
            offset+=bytes.size;sequence++
        }
        return rows.joinToString("\r")
    }
    private fun bitmap(mode:Int,base:Int,ids:List<Int>,responder:String=if(extended)"18DAF110" else "7E8"):String {
        val b=mutableListOf(mode+64,base,0,0,0,0)
        for(id in ids)if(id in base+1..base+32){
            val i=id-base-1;b[2+i/8]=b[2+i/8] or (128 shr (i%8))
        }
        return format(b,responder)
    }
    fun exchange(raw:String,parameters:OwnerSimParameters=OwnerSimParameters()):String {
        if(raw.length>512||raw.any{it!='\t'&&it.code !in 32..126})return "?\r>"
        val c=raw.filterNot{it==' '||it=='\t'}.uppercase(Locale.ROOT).ifEmpty{previous}
        if(c.isEmpty())return "\r>"
        val hadEcho=echo
        val reply=if(parameters.valid())process(c,parameters) else "?"
        if(c !in setOf("ATZ","ATWS","ATD","ATPC"))previous=c
        val sep=if(lines)"\r\n" else "\r"
        return (if(hadEcho)c+sep else "")+reply.replace("\r",sep)+sep+">"
    }
    // OBDLink FRPM E pp.33–34: only the legislated presets matching
    // our existing synthetic ELM buses. No raw CAN, power or vendor ID.
    private val stnPresets=listOf(11,12,22,24,25,33,34,35,36)
    private fun stnCommand(c:String):String{
        if(interfaceProfile!=OwnerSimInterface.STN)return "?"
        when(c){
            "STI"->return "STN SIMULATION ONLY"
            "STDI"->return "CamaroDiag virtual STN interface"
            "STMFR"->return "CamaroDiag"
            "STPR"->return if(automatic)"?" else stnPresets[protocol-1].toString()
            "STPBRR"->return if(automatic)"?" else when(protocol){
                1->"41600";2->"10400";3,4,5->"10400";6,7->"500000";else->"250000"
            }
        }
        if(c.matches(Regex("STP[0-9]{2}"))){
            val n=stnPresets.indexOf(c.substring(3).toInt())+1
            if(!bus.accepts(n))return "?"
            selectProtocol(n,false);return "OK"
        }
        return "?"
    }
    private fun process(c:String,p:OwnerSimParameters):String {
        if(c.startsWith("ST"))return stnCommand(c)
        when(c){
            "ATZ","ATWS","ATD"->{reset();return if(c=="ATD")"OK" else "ELM327 v1.5"}
            "ATI"->return "ELM327 v1.5"
            "AT@1"->return "CamaroDiag SIMULATOR"
            "AT@2"->return "SIMULATION ONLY"
            "ATRV"->return "13.8V"
            "ATIGN"->return "ON"
            "ATCS"->return if(legacy)"?" else "T:00 R:00"
            "ATDP"->return (if(automatic)"AUTO, " else "")+when(protocol){
                1->"SAE J1850 PWM";2->"SAE J1850 VPW";3->"ISO 9141-2"
                4->"ISO 14230-4 (KWP 5BAUD)";5->"ISO 14230-4 (KWP FAST)"
                else->"ISO 15765-4 (CAN "+(if(extended)29 else 11)+"/"+(if(protocol<=7)500 else 250)+")"}
            "ATDPN"->return (if(automatic)"A" else "")+protocol
            "ATSP0","ATTP0"->{selectProtocol(bus.initialProtocol,true);return "OK"}
            "ATPC"->{previous="";return "OK"}
            "ATAR"->{filter="";return "OK"}
            "ATCRA"->{if(legacy)return "?";filter="";return "OK"}
            "ATSI"->return if(protocol==3||protocol==4)"OK" else "?"
            "ATFI"->return if(protocol==5)"OK" else "?"
            "ATE0","ATE1"->{echo=c.endsWith("1");return "OK"}
            "ATS0","ATS1"->{spaces=c.endsWith("1");return "OK"}
            "ATH0","ATH1"->{headers=c.endsWith("1");return "OK"}
            "ATL0","ATL1"->{lines=c.endsWith("1");return "OK"}
            "ATAL","ATNL","ATCAF1","ATCFC1","ATAT0","ATAT1","ATAT2"->return "OK"
        }
        if(c.matches(Regex("AT(?:SP|TP)A?[1-9]"))){
            val number=c.last().digitToInt()
            if(!bus.accepts(number))return "?"
            selectProtocol(number,c.length==6);return "OK"
        }
        if(legacy&&c.matches(Regex("ATSH[0-9A-F]{6}"))){header=c.substring(4);return "OK"}
        if(!legacy&&!extended&&c.matches(Regex("ATSH[0-7][0-9A-F]{2}"))){header=c.substring(4);return "OK"}
        if(extended&&c.matches(Regex("ATCP[0-1][0-9A-F]"))){
            priority=c.substring(4).toInt(16);header=hex(priority)+header.takeLast(6);return "OK"
        }
        if(extended&&c.matches(Regex("ATSH[0-9A-F]{6}"))){
            header=hex(priority)+c.substring(4);return "OK"
        }
        if(extended&&c.matches(Regex("ATSH[0-1][0-9A-F]{7}"))){
            header=c.substring(4);priority=header.take(2).toInt(16);return "OK"
        }
        if((!legacy&&!extended&&c.matches(Regex("ATCRA[0-7X][0-9A-FX]{2}")))||
            (extended&&c.matches(Regex("ATCRA[01X][0-9A-FX]{7}")))){filter=c.substring(5);return "OK"}
        if(c.matches(Regex("ATST[0-9A-F]{2}")))return "OK"
        // The trailing single hexadecimal digit is an ELM response-count
        // hint, not an OBD byte. Emulate it only for known single-frame
        // reads; do not infer multi-frame truncation or any active routine.
        if(c.matches(Regex("[0-9A-F]+"))&&c.length%2==1){
            val read=c.dropLast(1)
            if(c.last()!='0'&&read in singleFrameReads&&(!legacy||read!="0906"))return diagnostic(read,p,c.last().digitToInt(16))
            return "?"
        }
        if(!c.matches(Regex("(?:[0-9A-F]{2})+")))return "?"
        // One deliberately fictional, volatile-only UDS DID for exercising
        // the write/readback/restore path against this simulator. Never map
        // this DID to a physical ECU or describe it as an OEM parameter.
        val physicalEcuHeader = protocol == 6 && header == "7E0"
        if(physicalEcuHeader) {
            p.fault.response?.let { return it }
            if(c == "22F200")return format(listOf(0x62,0xF2,0x00,labScratchByte))
            if(c.matches(Regex("2EF2000[01]"))) {
                if(!p.labWriteAdmission)return format(listOf(0x7F,0x2E,0x22))
                labScratchByte=c.takeLast(2).toInt(16)
                return format(listOf(0x6E,0xF2,0x00))
            }
        }
        return diagnostic(c,p,null)
    }
    private fun admitsResponse(responder:String)=filter.isEmpty()||
        (filter.length==responder.length&&filter.zip(responder).all{(wanted,actual)->wanted=='X'||wanted==actual})
    private fun diagnostic(c:String,p:OwnerSimParameters,maxReplies:Int?):String {
        p.fault.response?.let{return it}
        val replies=mutableListOf<String>()
        if(legacy){
            // Only the generic functional OBD request header is accepted.
            // KWP ignores the length nibble in the supplied ELM header.
            val addressed=when(protocol){
                1->header=="616AF1"
                2,3->header=="686AF1"
                else->header.matches(Regex("C[0-7]33F1"))
            }
            if(!addressed)return "NO DATA"
            val engine=legacyEngineRead(c,p)
            if(engine!="NO DATA")replies+=engine
            if(p.transmission){
                val tcm=when(c){
                    "0100"->bitmap(1,0,listOf(1,13),"7E9")
                    "0101"->format(listOf(0x41,1,0,0,0,0),"7E9")
                    "010D"->format(listOf(0x41,13,p.speed),"7E9")
                    "03"->format(listOf(0x43,0,0,0,0,0,0),"7E9")
                    "07"->format(listOf(0x47,0,0,0,0,0,0),"7E9")
                    else->"NO DATA"
                }
                if(tcm!="NO DATA")replies+=tcm
            }
            return (if(maxReplies==null)replies else replies.take(maxReplies)).joinToString("\r").ifEmpty{"NO DATA"}
        }
        val functional=if(extended)"18DB33F1" else "7DF"
        val engineRequest=if(extended)"18DA10F1" else "7E0"
        val engineReply=if(extended)"18DAF110" else "7E8"
        val transmissionRequest=if(extended)"18DA11F1" else "7E1"
        val transmissionReply=if(extended)"18DAF111" else "7E9"
        if(header in setOf(functional,engineRequest)&&admitsResponse(engineReply)){
            val reply=engineRead(c,p)
            if(reply!="NO DATA")replies+=reply
        }
        if(p.transmission&&header in setOf(functional,transmissionRequest)&&admitsResponse(transmissionReply)){
            val reply=transmissionRead(c,p)
            if(reply!="NO DATA")replies+=reply
        }
        return (if(maxReplies==null)replies else replies.take(maxReplies)).joinToString("\r").ifEmpty{"NO DATA"}
    }
    private fun legacyEngineRead(c:String,p:OwnerSimParameters):String{
        fun numbered(type:Int,data:List<Int>)=data.chunked(4).mapIndexed{index,chunk->
            format(listOf(0x49,type,index+1)+chunk)
        }.joinToString("\r")
        return when(c){
            "03"->format(listOf(0x43,if(p.engineDtc)3 else 0,0,0,0,0,0))
            "07"->format(listOf(0x47,0,0,0,0,0,0))
            "0A","0800"->"NO DATA"
            "0906"->numbered(6,listOf(0,0,0,0))
            "0600"->format(listOf(0x46,0,0x80,0,0,0,0))
            "0601"->format(listOf(0x46,1,1,0,1,0,2))
            "050001"->if(diesel)"NO DATA" else format(listOf(0x45,0,1,0x88,0,0,0))
            "050101"->if(diesel)"NO DATA" else format(listOf(0x45,1,1,0x5A))
            "050501"->if(diesel)"NO DATA" else format(listOf(0x45,5,1,40,50,100))
            "0900"->format(listOf(0x49,0,1,0xFE or (if(diesel)0 else 1),if(diesel)0xFE else 0xDE,0,0))
            "0907"->format(listOf(0x49,7,performanceWords().size/2))
            "0908"->if(diesel)"NO DATA" else numbered(8,performanceBytes())
            "090B"->if(diesel)numbered(11,performanceBytes()) else "NO DATA"
            "090C","090E"->format(listOf(0x49,c.takeLast(2).toInt(16),5))
            "090D","090F"->numbered(c.takeLast(2).toInt(16),listOf(0,0,0)+identifierBytes(c=="090F"))
            "0909"->format(listOf(0x49,9,5))
            "090A"->numbered(10,nameRecord(false).drop(3))
            "0901"->format(listOf(0x49,1,5))
            "0902"->numbered(2,listOf(0,0,0)+"1G1ZZZZZ0C0000001".map{it.code})
            "0903"->format(listOf(0x49,3,4))
            "0904"->numbered(4,"CDSIM00000000001".map{it.code})
            "0905"->format(listOf(0x49,5,1))
            // Legacy Mode 08 inventory has six request data bytes.
            "08000000000000"->format(listOf(0x48,0,0,if(diesel)0xE0 else 0,0,0,0))
            "020200","020000","020500","020C00","020D00"->freezeRead(c,p)
            // Legacy support deliberately limited to known read-only PIDs.
            in singleFrameReads->if(c.startsWith("01"))engineRead(c,p) else "NO DATA"
            else->"NO DATA"
        }
    }
    // Fixed unsigned counters, including a zero denominator. No real
    // compliance, monitor completion or vehicle history is represented.
    private fun performanceWords()=listOf(40000,120,12,6,1,0)+List(if(diesel)12 else 10){0}
    private fun performanceBytes()=performanceWords().flatMap{listOf(it shr 8,it and 255)}
    private fun performanceRecord()=listOf(0x49,if(diesel)11 else 8,performanceWords().size)+performanceBytes()
    // Synthetic 17-byte, left-NUL-padded identifiers, never hardware serials.
    private fun identifierBytes(regulation:Boolean)=(if(regulation)"SIM-REG-0001" else "SIM-ECU-0001").padStart(17,'\u0000').map{it.code}
    private fun nameRecord(tcm:Boolean):List<Int>{
        val acronym=if(tcm)"TCM1" else "ECM1"
        val description=if(tcm)"SIMULATED TCM" else "SIMULATED ECM"
        return listOf(0x49,10,1)+(acronym+"-"+description.padEnd(15,'\u0000')).map{it.code}
    }
    private fun transmissionRead(c:String,p:OwnerSimParameters):String{
        val responder=if(extended)"18DAF111" else "7E9"
        return when(c){
            "0100"->bitmap(1,0,listOf(1,13),responder)
            "0101"->format(listOf(0x41,1,0,0,0,0),responder)
            "010D"->format(listOf(0x41,13,p.speed),responder)
            "03"->format(listOf(0x43,0),responder)
            "07"->format(listOf(0x47,0),responder)
            "0A"->format(listOf(0x4A,0),responder)
            "0900"->bitmap(9,0,listOf(10),responder)
            "090A"->format(nameRecord(true),responder)
            else->"NO DATA"
        }
    }
    private fun freezeRead(c:String,p:OwnerSimParameters):String {
        // Fixed synthetic snapshot, not a reconstruction from current live data.
        if(c=="020200")return format(listOf(0x42,2,0,if(p.engineDtc)3 else 0,0))
        if(!p.engineDtc)return "NO DATA"
        return when(c){
            "020000"->format(listOf(0x42,0,0,0x48,0x18,0,0))
            "020500"->format(listOf(0x42,5,0,130))
            "020C00"->format(listOf(0x42,12,0,12,128))
            "020D00"->format(listOf(0x42,13,0,0))
            else->"NO DATA"
        }
    }
    private fun engineRead(c:String,p:OwnerSimParameters):String{
        // All active tests, resets, writes, security and unknown services fail closed.
        // The research inventory is synthetic, never proof of a real ECU contract.
        return when(c){
            "0800"->bitmap(8,0,if(diesel)listOf(1,2,3) else emptyList())
            "0100"->bitmap(1,0,listOf(1,4,5,11,12,13,15,16,17,28,32)+(if(diesel)emptyList() else listOf(19)))
            "0120"->bitmap(1,32,listOf(64))
            "0140"->bitmap(1,64,listOf(66,81))
            "0101"->format(listOf(0x41,1,if(p.engineDtc)0x81 else 0,if(diesel)8 else 0,0,0))
            "0104"->format(listOf(0x41,4,50))
            "0105"->format(listOf(0x41,5,p.coolant+40))
            "010B"->format(listOf(0x41,11,35))
            "010C"->format(listOf(0x41,12,(p.rpm*4) shr 8,(p.rpm*4) and 255))
            "010D"->format(listOf(0x41,13,p.speed))
            "010F"->format(listOf(0x41,15,65))
            "0110"->format(listOf(0x41,16,1,244))
            "0111"->format(listOf(0x41,17,25))
            "0113"->if(diesel)"NO DATA" else format(listOf(0x41,19,1))
            "011C"->format(listOf(0x41,28,6))
            "0142"->format(listOf(0x41,66,0x35,0xE8))
            "0151"->format(listOf(0x41,81,if(diesel)4 else 1))
            "03"->format(if(p.engineDtc)listOf(0x43,1,0x03,0x00) else listOf(0x43,0))
            "07"->format(listOf(0x47,0))
            "0A"->format(listOf(0x4A,0))
            "0600"->bitmap(6,0,if(diesel)emptyList() else listOf(1))
            "0601"->if(diesel)"NO DATA" else format(listOf(0x46,1,1,0x24,0,100,0,0,0,200))
            "020200","020000","020500","020C00","020D00"->freezeRead(c,p)
            "0900"->bitmap(9,0,listOf(2,4,6,10,13,15,16,17,18,if(diesel)11 else 8))
            "0902"->format(listOf(0x49,2,1)+"1G1ZZZZZ0C0000001".map{it.code})
            "0904"->format(listOf(0x49,4,1)+"CDSIM00000000001".map{it.code})
            "0906"->format(listOf(0x49,6,1,0,0,0,0))
            // Same fictional read-only fixture as the isolated native ECM lab.
            // Physical addressing within the simulated CAN session only; no mutations.
            "221234","221235","221236"->if(header==(if(extended)"18DA10F1" else "7E0"))
                format(listOf(0x62,0x12,c.takeLast(2).toInt(16),if(c=="221236"&&p.labAdmission)1 else 0)) else "NO DATA"
            "090A"->format(nameRecord(false))
            "090D","090F"->format(listOf(0x49,c.takeLast(2).toInt(16),1)+identifierBytes(c=="090F"))
            "0910"->format(listOf(0x49,0x10,1,2))
            "0911"->format(listOf(0x49,0x11,1)+"GTR_001.002".map{it.code})
            "0912"->format(listOf(0x49,0x12,1,0x09,0x56))
            "0908"->if(diesel)"NO DATA" else format(performanceRecord())
            "090B"->if(diesel)format(performanceRecord()) else "NO DATA"
            else->"NO DATA"
        }
    }
}

/** Counts directly observed ASCII request prefixes, never a normative
 * decode or proof of a successful routine. Empty repeat commands are
 * counted separately. No inferred RID equivalence, no replay. */
internal data class OwnerSimCommandSummary(val commands:Int=0,val repeats:Int=0,
    val inventory:Int=0,val tid01:Int=0,val tid02:Int=0,val tid03:Int=0,val other08:Int=0,
    val unhandledResponses:Int=0,val droppedRequests:Int=0,val injectedDisconnects:Int=0){
    fun observe(raw:String,interfaceProfile:OwnerSimInterface=OwnerSimInterface.ELM327):OwnerSimCommandSummary{
        val next=copy(commands=commands+1)
        val command=if(interfaceProfile==OwnerSimInterface.J2534){
            (Regex("WRITE [0-9A-F]{8} ([0-9A-F]{2,496})").matchEntire(raw)?:
                Regex("WRITE_LEGACY [0-9A-F]{6} ([0-9A-F]{2,14})").matchEntire(raw))?.groupValues?.get(1)?:return next
        }else if(interfaceProfile==OwnerSimInterface.VCI){
            OwnerVciSimulator.observedPdu(raw)?:return next
        }else if(interfaceProfile==OwnerSimInterface.SLCAN){
            OwnerSlcanSimulator.observedPdu(raw)?:return next
        }else raw.filterNot{it==' '||it=='\t'}.uppercase(Locale.ROOT)
        if(command.isEmpty())return next.copy(repeats=repeats+1)
        if(!command.matches(Regex("08[0-9A-F]{2,508}")))return next
        // Mode 08 selectors are just a prefix; trailing bytes or a count
        // suffix are intentionally not interpreted here.
        return when(command.substring(2,4)){
            "00"->next.copy(inventory=inventory+1)
            "01"->next.copy(tid01=tid01+1)
            "02"->next.copy(tid02=tid02+1)
            "03"->next.copy(tid03=tid03+1)
            else->next.copy(other08=other08+1)
        }
    }
    fun reply(text:String):OwnerSimCommandSummary{
        if(text=="\u0007")return copy(unhandledResponses=unhandledResponses+1)
        val last=text.split('\r','\n').map{it.trim()}.filter{it.isNotEmpty()&&it!=">"}.lastOrNull()
        return if((last in setOf("NO DATA","?","BUS ERROR","UNABLE TO CONNECT","STOPPED")||last?.startsWith("ERR_")==true))copy(unhandledResponses=unhandledResponses+1) else this
    }
    fun linkFault(fault:OwnerSimLinkFault)=when(fault){
        OwnerSimLinkFault.SILENT->copy(droppedRequests=droppedRequests+1)
        OwnerSimLinkFault.DISCONNECT->copy(injectedDisconnects=injectedDisconnects+1)
        OwnerSimLinkFault.NONE->this
    }
    fun evidence()="COMMANDS=$commands;REPEATS=$repeats;TID00_PREFIX=$inventory;TID01_PREFIX=$tid01;TID02_PREFIX=$tid02;TID03_PREFIX=$tid03;OTHER08_PREFIX=$other08;UNHANDLED_REPLY_INTENTS=$unhandledResponses;DROPPED_REQUESTS=$droppedRequests;INJECTED_DISCONNECTS=$injectedDisconnects"
}

/** Explicit local transport only. No service exported, no account information in capture.
 * The view model revokes on owner/session change; the worker also checks
 * the original entitlement on every I/O boundary, including idle clients.
 */
internal class OwnerObdSimulator(private val requestedPort:Int=35000) {
    enum class Status { STOPPED, STARTING, LISTENING, CONNECTED, ERROR, LIMIT }
    data class State(val status:Status=Status.STOPPED,val port:Int=35000,
        val diesel:Boolean=false,val rows:List<String> = emptyList(),
        val recordCount:Int=0,val captureChars:Int=0,val captureId:String?=null,
        val parameters:OwnerSimParameters=OwnerSimParameters(),
        val commandSummary:OwnerSimCommandSummary=OwnerSimCommandSummary(),
        val transportMode:OwnerSimTransportMode=OwnerSimTransportMode.LOOPBACK,
        val address:String="127.0.0.1",
        val interfaceProfile:OwnerSimInterface=OwnerSimInterface.ELM327,
        val bus:OwnerSimBus=OwnerSimBus.AUTO){
        val active get()=status in setOf(Status.STARTING,Status.LISTENING,Status.CONNECTED)
    }
    private val lock=Any()
    private var generation=0L
    private var server:OwnerSimListener?=null
    private var client:OwnerSimClient?=null
    private var activeTransport:OwnerSimTransport?=null
    private val journal=StringBuilder()
    private var captureStartNs=0L
    private val maxRecords=20_000
    private val maxCaptureChars=4*1024*1024
    private val mutable=MutableStateFlow(State(port=requestedPort))
    val state=mutable.asStateFlow()
    private fun closeLocked(){
        runCatching{client?.close()};client=null
        runCatching{server?.close()};server=null
    }
    fun stop(clear:Boolean=false)=synchronized(lock){
        generation++;prepared=false;closeLocked();activeTransport=null
        if(clear)journal.clear()
        mutable.value=if(clear)State(port=requestedPort) else mutable.value.copy(status=Status.STOPPED)
    }
    private var prepared=false
    fun prepare(diesel:Boolean,allowed:()->Boolean,transport:OwnerSimTransport=OwnerSimTcpTransport.loopback(),
        interfaceProfile:OwnerSimInterface=OwnerSimInterface.ELM327,bus:OwnerSimBus=OwnerSimBus.AUTO):Boolean=synchronized(lock){
        if(!allowed()||mutable.value.active||!interfaceProfile.permits(transport.mode,bus)||!transport.available())return@synchronized false
        generation++;prepared=true
        journal.clear();captureStartNs=System.nanoTime()
        activeTransport=transport
        mutable.value=State(Status.STARTING,if(transport.mode==OwnerSimTransportMode.BLUETOOTH)0 else requestedPort,diesel,
            captureId=UUID.randomUUID().toString(),transportMode=transport.mode,address=transport.address,
            interfaceProfile=interfaceProfile,bus=bus)
        true
    }
    fun isPrepared():Boolean=synchronized(lock){prepared}
    fun startPrepared(diesel:Boolean,allowed:()->Boolean):Boolean=synchronized(lock){
        if(!prepared||mutable.value.status!=Status.STARTING||
            mutable.value.diesel!=diesel||!allowed())return@synchronized false
        val transport=activeTransport?:return@synchronized false
        val configuration=mutable.value
        if(!configuration.interfaceProfile.permits(transport.mode,configuration.bus)||!transport.available())return@synchronized false
        prepared=false
        val token=generation
        Thread({serve(token,diesel,allowed,transport,configuration.bus,configuration.interfaceProfile)},"OwnerObdSimulator").apply{isDaemon=true;start()}
        true
    }
    fun serviceStartFailed()=synchronized(lock){
        if(mutable.value.status==Status.STARTING){
            generation++;prepared=false;closeLocked();activeTransport=null
            mutable.value=mutable.value.copy(status=Status.ERROR)
        }
    }
    // Host-only test convenience. Production goes through the foreground ticket.
    fun start(diesel:Boolean,allowed:()->Boolean):Boolean=
        prepare(diesel,allowed)&&startPrepared(diesel,allowed)
    private fun authorized(token:Long,allowed:()->Boolean):Boolean=synchronized(lock){
        if(generation!=token)return@synchronized false
        if(allowed())return@synchronized true
        stop(clear=true);false
    }
    /** The service watchdog is a fallback for blocking Bluetooth reads.
     * Recheck the selected transport at request/reply boundaries as well;
     * a watchdog interval must not admit a response on a lost transport. */
    private fun channelCurrent(token:Long,allowed:()->Boolean,transport:OwnerSimTransport):Boolean{
        if(!authorized(token,allowed))return false
        if(runCatching{transport.available()}.getOrDefault(false))return authorized(token,allowed)
        synchronized(lock){
            if(generation==token&&activeTransport===transport&&authorized(token,allowed))
                transportUnavailable(transport)
        }
        return false
    }
    private fun capture(token:Long,allowed:()->Boolean,direction:String,bytes:ByteArray):Boolean=synchronized(lock){
        if(!authorized(token,allowed))return@synchronized false
        val hex=bytes.joinToString(""){"%02X".format(Locale.ROOT,it.toInt() and 255)}
        val current=mutable.value
        val elapsed=(System.nanoTime()-captureStartNs).coerceAtLeast(0L)/1000L
        val row="${current.recordCount+1}\t${Instant.now()}\t$elapsed\t$direction\t$hex"
        // The UI retains a rolling preview only; the journal keeps every
        // recorded event until the explicit cap. A cap is not silent eviction.
        if(journal.length+row.length+1>maxCaptureChars||current.recordCount>=maxRecords){
            generation++;closeLocked();activeTransport=null;mutable.value=current.copy(status=Status.LIMIT)
            return@synchronized false
        }
        journal.append(row).append('\n')
        mutable.value=current.copy(rows=(current.rows+row).takeLast(40),
            recordCount=current.recordCount+1,captureChars=journal.length)
        true
    }
    fun updateParameters(p:OwnerSimParameters,allowed:()->Boolean):Boolean=synchronized(lock){
        val s=mutable.value
        if(!allowed()||!p.valid()||s.status !in setOf(Status.LISTENING,Status.CONNECTED))return@synchronized false
        if(p==s.parameters)return@synchronized true
        if(!capture(generation,allowed,"FIXTURE_CHANGE",p.evidence().toByteArray(Charsets.US_ASCII)))return@synchronized false
        mutable.value=mutable.value.copy(parameters=p)
        true
    }
    fun transportUnavailable(transport:OwnerSimTransport)=synchronized(lock){
        if(activeTransport!==transport||!mutable.value.active)return@synchronized
        generation++;prepared=false;closeLocked();activeTransport=null
        mutable.value=mutable.value.copy(status=Status.ERROR)
    }
    private fun serve(token:Long,diesel:Boolean,allowed:()->Boolean,transport:OwnerSimTransport,bus:OwnerSimBus,interfaceProfile:OwnerSimInterface){
        try {
            if(!authorized(token,allowed))return
            val listener=transport.open(requestedPort)
            synchronized(lock){
                if(!authorized(token,allowed)){listener.close();return}
                server=listener
                if(!capture(token,allowed,"FIXTURE_INITIAL",mutable.value.parameters.evidence().toByteArray(Charsets.US_ASCII)))return
                mutable.value=mutable.value.copy(status=Status.LISTENING,port=listener.port)
            }
            while(channelCurrent(token,allowed,transport)){
                val socket=listener.accept()?:continue
                if(!channelCurrent(token,allowed,transport)){runCatching{socket.close()};return}
                synchronized(lock){
                    if(!authorized(token,allowed)){socket.close();return}
                    client=socket;mutable.value=mutable.value.copy(status=Status.CONNECTED)
                }
                try{exchange(socket,token,diesel,allowed,transport,bus,interfaceProfile)}
                catch(_:java.io.IOException){/* A client disconnect does not kill the listener. */}
                finally{
                    synchronized(lock){
                        runCatching{socket.close()}
                        if(generation==token&&client===socket){
                            client=null;mutable.value=mutable.value.copy(status=Status.LISTENING)
                        }
                    }
                }
            }
        }catch(_:Exception){
            synchronized(lock){
                if(generation==token&&authorized(token,allowed)){closeLocked();activeTransport=null;mutable.value=mutable.value.copy(status=Status.ERROR)}
            }
        }finally{
            synchronized(lock){
                if(generation==token){closeLocked();activeTransport=null;if(mutable.value.active)mutable.value=mutable.value.copy(status=Status.STOPPED)}
            }
        }
    }
    // Wait outside the state lock; owner revocation or Stop cancels promptly.
    private fun waitForReply(token:Long,allowed:()->Boolean,transport:OwnerSimTransport,delayMs:Int):Boolean{
        val end=System.nanoTime()+delayMs*1_000_000L
        while(channelCurrent(token,allowed,transport)){
            val remaining=end-System.nanoTime()
            if(remaining<=0)return true
            try{Thread.sleep((remaining/1_000_000L).coerceIn(1L,50L))}
            catch(_:InterruptedException){Thread.currentThread().interrupt();return false}
        }
        return false
    }
    private data class ReplyPlan(val bytes:ByteArray?,val delayMs:Int,val disconnect:Boolean=false)
    private fun exchange(socket:OwnerSimClient,token:Long,diesel:Boolean,allowed:()->Boolean,transport:OwnerSimTransport,bus:OwnerSimBus,interfaceProfile:OwnerSimInterface){
        val input=socket.input.buffered()
        val output=socket.output
        val j2534=if(interfaceProfile==OwnerSimInterface.J2534)OwnerJ2534Simulator(diesel,bus) else null
        val slcan=if(interfaceProfile==OwnerSimInterface.SLCAN)OwnerSlcanSimulator(diesel,bus) else null
        val vci=if(interfaceProfile==OwnerSimInterface.VCI)OwnerVciSimulator(diesel,bus) else null
        val fixture=if(j2534==null&&slcan==null&&vci==null)OwnerElmFixture(diesel,bus,interfaceProfile) else null
        val buffer=java.io.ByteArrayOutputStream()
        if(!capture(token,allowed,"CLIENT_CONNECTED",byteArrayOf()))return
        try{
            while(authorized(token,allowed)){
                // Avoid expensive platform connectivity lookups for each
                // buffered byte. Check idle timeout and complete requests.
                val b=try{input.read()}catch(_:SocketTimeoutException){
                    if(!channelCurrent(token,allowed,transport))return
                    continue
                }
                if(b<0)break
                if(b==10&&buffer.size()==0){
                    if(!capture(token,allowed,"RX_LF",byteArrayOf(10)))return
                    continue
                }
                if(b!=13){
                    if(buffer.size()>=512){
                        // This event owns the entire 513-byte prefix. Do not
                        // report the first 512 bytes again as RX_INCOMPLETE.
                        val prefix=buffer.toByteArray()+b.toByte()
                        buffer.reset()
                        capture(token,allowed,"RX_OVERSIZE_PREFIX",prefix)
                        break
                    }
                    buffer.write(b);continue
                }
                if(!channelCurrent(token,allowed,transport))return
                val raw=buffer.toByteArray();buffer.reset()
                // Atomic request/fixture/response evidence: a UI change cannot
                // occur between the recorded request and its response intent.
                val reply=synchronized(lock){
                    if(!capture(token,allowed,"RX_COMMAND",raw+13.toByte()))return
                    val command=raw.toString(Charsets.ISO_8859_1)
                    mutable.value=mutable.value.copy(commandSummary=mutable.value.commandSummary.observe(command,interfaceProfile))
                    val p=mutable.value.parameters
                    when(p.linkFault){
                        OwnerSimLinkFault.SILENT->{
                            if(!capture(token,allowed,"RX_DROPPED",byteArrayOf()))return
                            mutable.value=mutable.value.copy(commandSummary=mutable.value.commandSummary.linkFault(p.linkFault))
                            ReplyPlan(null,0)
                        }
                        OwnerSimLinkFault.DISCONNECT->{
                            if(!capture(token,allowed,"CLIENT_DISCONNECT_INJECTED",byteArrayOf()))return
                            mutable.value=mutable.value.copy(commandSummary=mutable.value.commandSummary.linkFault(p.linkFault))
                            ReplyPlan(null,0,true)
                        }
                        OwnerSimLinkFault.NONE->{
                            val responseText=vci?.exchange(command,p)?:slcan?.exchange(command,p)?:j2534?.exchange(command,p)?:requireNotNull(fixture).exchange(command,p)
                            val response=responseText.toByteArray(Charsets.US_ASCII)
                            if(!capture(token,allowed,"TX_INTENT",response))return
                            mutable.value=mutable.value.copy(commandSummary=mutable.value.commandSummary.reply(responseText))
                            if(p.delayMs>0&&!capture(token,allowed,"TX_DELAY_MS",p.delayMs.toString().toByteArray(Charsets.US_ASCII)))return
                            ReplyPlan(response,p.delayMs)
                        }
                    }
                }
                if(reply.disconnect)break
                val bytes=reply.bytes?:continue
                // Never block the state lock during a delay or socket write.
                // Revocation closes the socket and invalidates the generation.
                if(!waitForReply(token,allowed,transport,reply.delayMs))return
                if(!channelCurrent(token,allowed,transport))return
                try{
                    output.write(bytes);output.flush()
                }catch(e:java.io.IOException){
                    capture(token,allowed,"TX_STREAM_ERROR",byteArrayOf())
                    throw e
                }
                // Stream completion is local evidence only, not a peer ACK.
                if(!capture(token,allowed,"TX_STREAM_WRITTEN",byteArrayOf()))return
            }
        }finally{
            if(buffer.size()>0)capture(token,allowed,"RX_INCOMPLETE",buffer.toByteArray())
            capture(token,allowed,"CLIENT_DISCONNECTED",byteArrayOf())
        }
    }
    fun exportText(expectedCaptureId:String?=null,allowed:()->Boolean):String?=synchronized(lock){
        val s=mutable.value
        if(!allowed()||journal.isEmpty()||s.captureId==null||
            (expectedCaptureId!=null&&expectedCaptureId!=s.captureId))return@synchronized null
        (if(s.transportMode==OwnerSimTransportMode.LOOPBACK)"SYNTHETIC_LOOPBACK_ONLY" else "SYNTHETIC_LOCAL_BENCH")+
            "\tSCHEMA=6\tINTERFACE="+s.interfaceProfile.name+"\tBUS="+s.bus.name+"\tTRANSPORT="+s.transportMode.name+"\tPROFILE="+(if(s.diesel)"RESEARCH_DIESEL" else "GASOLINE")+
            "\tCAPTURE_ID="+s.captureId+"\tSTATUS="+s.status.name+"\tRECORDED_EVENTS="+s.recordCount+
            "\tOBSERVED_SUMMARY="+s.commandSummary.evidence()+
            "\nSEQUENCE\tUTC\tELAPSED_US\tDIRECTION\tHEX\n"+journal.toString()
    }
}
