package com.camarodiag.gen5.ui

import java.util.ArrayDeque
import java.util.Locale

/**
 * CDPT/1 is a CamaroDiag laboratory RPC, NOT a standardized J2534 wire
 * protocol or Windows DLL. One virtual device/channel per socket.
 * ISO15765 PDUs and optional logical legacy records; no physical timing or vendor identities.
 */
internal class OwnerJ2534Simulator(private val diesel:Boolean,private val bus:OwnerSimBus){
    private var opened=false
    private var protocol=0
    private val filters=mutableSetOf<String>()
    private val queue=ArrayDeque<String>()
    private val capacity=32
    // Synthetic volatile RAM scratch DID used only by the internal laboratory ECU.
    private var firstWriteBenchValue = "0000"
    private val readOnly=setOf("0100","0120","0140","0101","0104","0105","010B",
        "010C","010D","010F","0110","0111","0113","011C","0142","0151",
        "020000","020200","020500","020C00","020D00","03","07","0A",
        "0600","0601","0800","0900","0902","0904","0906","0908","090A","090B",
        "090D","090F","0910","0911","0912")
    private val legacyReads=readOnly-setOf("0A","0800","0910","0911","0912")+setOf(
        "050001","050101","050501","0901","0903","0905","0907","0909","090C","090E","08000000000000")
    init{require(bus.implemented)}
    private val legacy get()=protocol in 1..5
    private val extended get()=protocol==7||protocol==9
    private val ecm get()=if(extended)"18DAF110" else "000007E8"
    private val tcm get()=if(extended)"18DAF111" else "000007E9"
    private fun resetChannel(){protocol=0;filters.clear();queue.clear();firstWriteBenchValue="0000"}
    private fun hex(bytes:List<Int>)=bytes.joinToString(""){"%02X".format(Locale.ROOT,it)}
    private fun result(raw:String,p:OwnerSimParameters):String{
        val tokens=raw.split(' ')
        if(tokens.any{it.isEmpty()})return "ERR_INVALID_COMMAND"
        val command=tokens.first()
        if(command=="HELLO"&&tokens.size==1)return "OK CDPT/1 SYNTHETIC ISO15765"
        if(command=="CAPS"&&tokens.size==1)return "OK ISO15765 LEGACY_LOGICAL NO_PHYSICAL_INIT"
        if(command=="OPEN"&&tokens.size==1){
            if(opened)return "ERR_DEVICE_IN_USE"
            opened=true;return "OK"
        }
        if(!opened)return "ERR_DEVICE_NOT_OPEN"
        if(command=="CLOSE"&&tokens.size==1){resetChannel();opened=false;return "OK"}
        if(command=="CONNECT"&&tokens.size==4){
            if(protocol!=0)return "ERR_CHANNEL_IN_USE"
            if(tokens[1]!="6")return "ERR_NOT_SUPPORTED"
            val selected=when(tokens[2]+" "+tokens[3]){
                "11 500000"->6;"29 500000"->7;"11 250000"->8;"29 250000"->9
                else->return "ERR_INVALID_CONFIGURATION"
            }
            if(!bus.accepts(selected))return "ERR_INVALID_CONFIGURATION"
            protocol=selected;return "OK"
        }
        if(command=="CONNECT_LEGACY"&&tokens.size==2){
            if(protocol!=0)return "ERR_CHANNEL_IN_USE"
            val selected=tokens[1].toIntOrNull()?:return "ERR_INVALID_CONFIGURATION"
            if(selected !in 1..5||tokens[1]!=selected.toString()||!bus.accepts(selected))return "ERR_INVALID_CONFIGURATION"
            protocol=selected;return "OK"
        }
        if(protocol==0)return "ERR_CHANNEL_NOT_OPEN"
        when(command){
            "DISCONNECT"->if(tokens.size==1){resetChannel();return "OK"}
            "CLEAR"->if(tokens.size==1){queue.clear();return "OK"}
            "CLEAR_FILTERS"->if(tokens.size==1){filters.clear();return "OK"}
            "FILTER"->if(tokens.size==2){
                if(tokens[1] !in (if(legacy)setOf("10","11") else setOf(ecm,tcm)))return "ERR_INVALID_FILTER"
                filters+=tokens[1];return "OK"
            }
            "UNFILTER"->if(tokens.size==2){
                return if(filters.remove(tokens[1]))"OK" else "ERR_INVALID_FILTER"
            }
            "READ"->if(tokens.size==1){
                return if(queue.isEmpty())"ERR_BUFFER_EMPTY" else "OK "+queue.removeFirst()
            }
            "WRITE"->if(tokens.size==3){
                if(legacy)return "ERR_NOT_SUPPORTED"
                return write(tokens[1],tokens[2],p)
            }
            "WRITE_LEGACY"->if(tokens.size==3){
                if(!legacy)return "ERR_NOT_SUPPORTED"
                return writeLegacy(tokens[1],tokens[2],p)
            }
        }
        return "ERR_INVALID_COMMAND"
    }
    private fun write(id:String,pdu:String,p:OwnerSimParameters):String{
        val functional=if(extended)"18DB33F1" else "000007DF"
        val engine=if(extended)"18DA10F1" else "000007E0"
        val transmission=if(extended)"18DA11F1" else "000007E1"
        val addressed=when(id){
            functional->setOf(ecm,tcm)
            engine->setOf(ecm)
            transmission->setOf(tcm)
            else->return "ERR_INVALID_ADDRESS"
        }
        val benchRead = pdu == "22F1A0"
        val benchWrite = Regex("2EF1A0[0-9A-F]{4}").matches(pdu)
        if (benchRead || benchWrite) {
            // DID F1A0 exists only in this synthetic ECU's volatile RAM.
            // It is not flash, calibration, an actuator, or an OEM Camaro DID.
            // Writes are physical-to-synthetic-ECM only, never functional/broadcast.
            if (id != engine) return "ERR_INVALID_ADDRESS"
            if (ecm !in filters) return "ERR_NO_FLOW_CONTROL"
            when (p.fault) {
                OwnerSimFault.NONE -> Unit
                OwnerSimFault.NO_DATA -> return "OK"
                else -> return "ERR_FAILED"
            }
            // Reserve the acknowledgement slot before changing volatile RAM.
            if (queue.size >= capacity) return "ERR_BUFFER_FULL"
            if (benchWrite) firstWriteBenchValue = pdu.substring(6)
            val response = if (benchRead) "62F1A0" + firstWriteBenchValue else "6EF1A0"
            queue.addLast(ecm + " " + response)
            return "OK"
        }
        if(pdu !in readOnly)return "ERR_NOT_SUPPORTED"
        if(addressed.none{it in filters})return "ERR_NO_FLOW_CONTROL"
        when(p.fault){
            OwnerSimFault.NONE,OwnerSimFault.NO_DATA->Unit
            else->return "ERR_FAILED"
        }
        if(p.fault==OwnerSimFault.NO_DATA)return "OK"
        val replies=mutableListOf<String>()
        val selected=OwnerSimBus.entries.single{it.elmProtocol==protocol}
        val fixture=OwnerElmFixture(diesel,selected,canRecord={source,bytes->
            val sourceId=source.padStart(8,'0')
            if(sourceId in filters&&sourceId in addressed)replies+=sourceId+" "+hex(bytes)
        })
        fixture.exchange("ATSH"+(if(extended)id else id.takeLast(3)),p)
        fixture.exchange(pdu,p)
        if(queue.size+replies.size>capacity)return "ERR_BUFFER_FULL"
        replies.forEach{queue.addLast(it)}
        return "OK"
    }
    private fun writeLegacy(header:String,pdu:String,p:OwnerSimParameters):String{
        val validHeader=when(protocol){
            1->header=="616AF1"
            2,3->header=="686AF1"
            else->pdu.length in 2..14&&header=="C"+(pdu.length/2).toString()+"33F1"
        }
        if(!validHeader)return "ERR_INVALID_ADDRESS"
        if(pdu !in legacyReads)return "ERR_NOT_SUPPORTED"
        if(filters.isEmpty())return "ERR_INVALID_FILTER"
        if(p.fault==OwnerSimFault.NO_DATA)return "OK"
        if(p.fault!=OwnerSimFault.NONE)return "ERR_FAILED"
        val replies=mutableListOf<String>()
        val selected=OwnerSimBus.entries.single{it.elmProtocol==protocol}
        val fixture=OwnerElmFixture(diesel,selected,legacyRecord={bytes->
            if(bytes.size in 4..10&&hex(listOf(bytes[2])) in filters)
                replies+="LEGACY "+hex(bytes.take(3))+" "+hex(bytes.drop(3))
        })
        fixture.exchange("ATSH"+header,p)
        fixture.exchange(pdu,p)
        if(queue.size+replies.size>capacity)return "ERR_BUFFER_FULL"
        replies.forEach{queue.addLast(it)}
        return "OK"
    }
    fun exchange(raw:String,p:OwnerSimParameters):String{
        if(raw.length !in 1..512||raw.any{it.code !in 32..126}||!p.valid())return "ERR_INVALID_COMMAND\r>"
        return result(raw,p)+"\r>"
    }
}


/**
 * Controlled first-write exercise against the in-process synthetic ECU only.
 * DID F1A0 is a two-byte volatile RAM scratchpad, not an OEM Camaro identifier.
 */
internal object FirstWriteBench {
    fun run(): List<FunctionalTestCheck> {
        val simulator = OwnerJ2534Simulator(false, OwnerSimBus.CAN11_500)
        val parameters = OwnerSimParameters()
        val checks = mutableListOf<FunctionalTestCheck>()
        var opened = false
        var scratchWriteAttempted = false
        var scratchRestored = false
        fun command(value: String): String = simulator.exchange(value, parameters).removeSuffix("\r>")
        fun verify(key: String, en: String, fr: String, expected: String, actual: String) {
            val passed = actual == expected
            checks += FunctionalTestCheck(
                "first-write-bench:$key", "first_write_bench", en, fr,
                if (passed) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
                "Expected '$expected'; received '$actual'.",
                "Attendu '$expected' ; reçu '$actual'."
            )
            check(passed) { "$key: expected '$expected', received '$actual'" }
        }
        fun step(key: String, en: String, fr: String, expected: String, request: String) =
            verify(key, en, fr, expected, command(request))
        try {
            step("hello", "Synthetic ECU bench handshake", "Liaison avec l'ECU fictif",
                "OK CDPT/1 SYNTHETIC ISO15765", "HELLO")
            step("open", "Open virtual device", "Ouverture du périphérique virtuel", "OK", "OPEN")
            opened = true
            step("connect", "Connect CAN 11-bit / 500 kbit/s", "Connexion CAN 11 bits / 500 kbit/s",
                "OK", "CONNECT 6 11 500000")
            step("filter", "Pin responses to synthetic ECM", "Filtrage sur l'ECM fictif",
                "OK", "FILTER 000007E8")
            step("initial-read-request", "Request original scratchpad value", "Demande de la valeur initiale RAM",
                "OK", "WRITE 000007E0 22F1A0")
            step("initial-readback", "Read original value", "Lecture de la valeur initiale",
                "OK 000007E8 62F1A00000", command("READ"))
            scratchWriteAttempted = true
            step("write", "Write 0x5AA5 to volatile RAM", "Écriture de 0x5AA5 en RAM volatile",
                "OK", "WRITE 000007E0 2EF1A05AA5")
            step("write-ack", "Receive positive write response", "Réponse positive d'écriture",
                "OK 000007E8 6EF1A0", command("READ"))
            step("verify-request", "Request independent readback", "Demande de relecture indépendante",
                "OK", "WRITE 000007E0 22F1A0")
            step("verify-readback", "Verify written value", "Vérification de la valeur écrite",
                "OK 000007E8 62F1A05AA5", command("READ"))
            step("restore", "Restore original volatile value", "Restauration de la valeur RAM initiale",
                "OK", "WRITE 000007E0 2EF1A00000")
            step("restore-ack", "Receive restore response", "Réponse de restauration",
                "OK 000007E8 6EF1A0", command("READ"))
            step("restore-read-request", "Request value after restore", "Demande après restauration",
                "OK", "WRITE 000007E0 22F1A0")
            step("restore-readback", "Verify original value restored", "Vérification de la valeur initiale restaurée",
                "OK 000007E8 62F1A00000", command("READ"))
            scratchRestored = true
            scratchWriteAttempted = false
            step("close", "Close virtual device", "Fermeture du périphérique virtuel", "OK", "CLOSE")
            opened = false
        } catch (failure: Exception) {
            checks += FunctionalTestCheck(
                "first-write-bench:failure", "first_write_bench",
                "First-write bench stopped", "Banc de premier essai interrompu",
                FunctionalTestOutcome.FAILED,
                failure.message ?: failure.javaClass.simpleName,
                failure.message ?: failure.javaClass.simpleName
            )
        } finally {
            if (opened && scratchWriteAttempted && !scratchRestored) {
                val recovered = runCatching {
                    command("CLEAR")
                    val restoreSent = command("WRITE 000007E0 2EF1A00000") == "OK"
                    val restoreAck = command("READ") == "OK 000007E8 6EF1A0"
                    val readSent = command("WRITE 000007E0 22F1A0") == "OK"
                    val readback = command("READ") == "OK 000007E8 62F1A00000"
                    restoreSent && restoreAck && readSent && readback
                }.getOrDefault(false)
                checks += FunctionalTestCheck(
                    "first-write-bench:recovery", "first_write_bench",
                    "Recovery restore after interruption", "Restauration de secours après interruption",
                    if (recovered) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
                    if (recovered) "Original volatile value restored and independently read back."
                    else "Recovery restore could not be independently verified.",
                    if (recovered) "Valeur RAM initiale restaurée et relue indépendamment."
                    else "La restauration de secours n'a pas pu être vérifiée par relecture indépendante."
                )
            }
            if (opened) runCatching { command("CLOSE") }
        }
        return checks
    }
}
