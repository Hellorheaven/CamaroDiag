package com.camarodiag.gen5.data.obd

import java.util.Locale

/** Read-only historical projection. Scope is declared by the archive, never
 * authenticated by this reader. Reconstruct the two inventories from the raw
 * exchange log instead of trusting the exported derived DPF assessment. */
object ObdDpfArchiveReplay {
    private val sourcePattern = Regex("7E[8-F]|18DAF1[0-9A-F]{2}")
    private fun validSource(source:String):Boolean =
        sourcePattern.matches(source) && (source.length==3 || source.takeLast(2) !in setOf("F1","FE","FF"))
    private val evidencePids = setOf(0x51,0x0C,0x0D,0x78,0x79,0x7A,0x7B,0x7C,0x86,0x8B,0x98,0x99,0xC6)
    private data class Exchange(val command:String,val raw:String)
    private fun command(mode:Int,pid:Int) = "%02X%02X".format(Locale.ROOT,mode,pid)

    private fun groups(raw:String,cmd:String,physical:String?):Map<String,List<Int>>? {
        if(SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw))return null
        val clean=raw.lineSequence().filterNot {
            it.trim().removeSuffix(">").filterNot(Char::isWhitespace).equals(cmd,ignoreCase=true)
        }.joinToString("\n")
        if(ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)){
            val decoded=ObdNumberedIdentityFrames.parsePhysicalByResponder(clean, strictConsole = true)?:return null
            if(physical!=null&&decoded.keys!=setOf(physical))return null
            val rows=decoded.mapNotNull { (source,pdus) ->
                pdus?.singleOrNull()?.bytes?.let { source to it }
            }.toMap()
            return rows.takeIf { it.isNotEmpty()&&it.keys==decoded.keys }
        }
        val source=physical?:return null
        val bytes=ObdNumberedIdentityFrames.parseAll(clean)?.singleOrNull()?:return null
        return mapOf(source to bytes)
    }

    // Live functional scans permit one additional read after explicit NO DATA.
    // No retry may erase a negative, conflicting or malformed diagnostic reply.
    private fun explicitNoData(cmd:String,raw:String):Boolean =
        raw.lineSequence().map { it.trim().removeSuffix(">").trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty()&&it!=cmd&&it!="SEARCHING..." }.toList()==listOf("NO DATA")

    private fun selectedAttempts(rows:List<Exchange>,cmd:String,attempts:List<String>,
        selected:String,allowRetry:Boolean):Exchange {
        require(attempts.size in 1..2&&attempts.last()==selected)
        require(rows.map { it.raw }==attempts&&rows.all { it.command==cmd })
        if(attempts.size==2)require(allowRetry&&explicitNoData(cmd,attempts.first()))
        return rows.last()
    }

    private fun inventory(log:List<Exchange>,mode:Int,physical:String?):Map<String,Set<Int>> {
        val pages=log.filter { it.command.length==4&&it.command.startsWith("%02X".format(Locale.ROOT,mode))&&
            it.command.substring(2).toIntOrNull(16)?.rem(32)==0 }
        require(pages.size in 1..8)
        val supported=linkedMapOf<String,MutableSet<Int>>()
        var expected:Set<String>?=null
        for((index,page) in pages.withIndex()){
            val base=index*32
            require(page.command==command(mode,base))
            val rows=requireNotNull(groups(page.raw,page.command,physical))
            require(expected==null||rows.keys==expected)
            val next=linkedSetOf<String>()
            for((source,pdu) in rows){
                require(validSource(source)&&pdu.size==6&&pdu.take(2)==listOf(mode+0x40,base))
                val values=supported.getOrPut(source){linkedSetOf()}
                for(bit in 0 until 31)if(pdu[2+bit/8] and (0x80 shr (bit%8))!=0)values+=base+bit+1
                if(pdu.last() and 1!=0)next+=source
            }
            if(next.isEmpty()){
                require(index==pages.lastIndex)
                return supported.mapValues { it.value.toSet() }
            }
            require(base!=0xE0)
            expected=next
        }
        throw IllegalArgumentException("Unfinished archived inventory")
    }

    /** Compare archived raw exchange evidence with the stored acquisition
     * projections. Independent VIN is mandatory, including for pinned PDUs. */
    fun replay(expectedVin:String,physical:String?,protocol:Int?,rawLog:List<String>,
        identity:ObdMode09IdentityEvidence,pidSupport:Map<String,Set<Int>>,
        mode08:ObdMode08Inventory,reads:List<ObdMode01Read>):ObdMode08Definition.DpfComparisonSnapshot {
        require(expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        require(physical==null||validSource(physical))
        require(rawLog.size in 1..4096&&reads.size<=255)
        require(mode08.complete&&mode08.physicalResponder==physical)
        require(!identity.physicalAttributionIncomplete&&identity.unattributedValues.isEmpty())
        val exchanges=rawLog.mapNotNull { entry ->
            if(!entry.startsWith("> "))return@mapNotNull null
            val delimiter=entry.indexOf(" -> ",2)
            require(delimiter>2)
            val cmd=entry.substring(2,delimiter)
            require(cmd.matches(Regex("[A-Z0-9@]+")))
            // Archives must contain only read-only J1979 requests; AT
            // metadata is retained but never executed.
            if(!cmd.startsWith("AT")){
                require(cmd.matches(Regex("(?:01[0-9A-F]{2}|02[0-9A-F]{2}00|03|06[0-9A-F]{2}|07|08[0-9A-F]{2}|09[0-9A-F]{2}|0A)")))
                require(!cmd.startsWith("08")||cmd.substring(2).toInt(16)%32==0)
            }
            Exchange(cmd,entry.substring(delimiter+4))
        }
        val scope:String
        val log:List<Exchange>
        if(physical==null){
            require(protocol != null && protocol in 6..9)
            val indexes=exchanges.indices.filter { exchanges[it].command=="ATDPN" }
            val index=indexes.single()
            require(ObdLegacyOxygenTests.protocolNumber(exchanges[index].raw)==protocol)
            log=exchanges.drop(index+1) // exclude initial functional responder discovery
            scope="ELM:$protocol"
        }else{
            require(protocol==null)
            log=exchanges
            scope="PHYSICAL:$physical"
        }
        val pids=inventory(log,1,physical)
        val rawControlPages=log.filter { it.command.startsWith("08") }
        val selectedControlPages=mode08.pages.map { page ->
            selectedAttempts(rawControlPages.filter { it.command==page.command },
                page.command,page.rawAttempts,page.rawResponse,physical==null)
        }
        // Check the ordering as well as each page's attempts, so a forged
        // archive cannot reorder support continuation exchanges.
        require(rawControlPages==mode08.pages.flatMap { page ->
            page.rawAttempts.map { Exchange(page.command,it) }
        })
        require(mode08.pages.count { it.rawAttempts.size==2 }<=2)
        val tests=inventory(selectedControlPages,8,physical)
        require(pids==pidSupport&&tests==mode08.supportedTestsByResponder)
        val allSources=pids.keys+tests.keys
        if(physical==null){
            val width=if(protocol in setOf(6,8))3 else 8
            require(allSources.all { it.length==width })
        }
        val pages=selectedControlPages
        require(pages.size==mode08.pages.size)
        pages.zip(mode08.pages).forEach { (entry,page) ->
            val replayed=requireNotNull(groups(entry.raw,entry.command,physical))
            require(entry.command==page.command&&entry.raw==page.rawResponse&&
                page.command==command(8,page.base)&&replayed==page.recordsByResponder&&
                replayed.values.groupingBy { it }.eachCount()==page.positiveRecords.groupingBy { it }.eachCount())
        }
        require(mode08.supportedTests==tests.values.flatten().toSet())
        val physicalVin=requireNotNull(identity.physicalResponse)
        require(log.any { it.command=="0902"&&it.raw==physicalVin })
        val vinRows=requireNotNull(groups(physicalVin,"0902",physical))
        val expected=listOf(0x49,2,1)+expectedVin.map { it.code }
        require(vinRows.values.all { it==expected }&&vinRows.keys.all(::validSource))
        if(physical==null)require(vinRows.keys.all { it.length==(if(protocol in setOf(6,8))3 else 8) })
        require(identity.recordsByResponder==vinRows.mapValues { listOf(expectedVin) })
        require(identity.unresolvedResponders.isEmpty())
        // An earlier anonymous VIN may corroborate the value but cannot
        // supply an ECU address. A contradictory observed VIN fails closed.
        identity.headerlessResponse?.let { raw ->
            require(log.any { it.command=="0902"&&it.raw==raw })
            val clean=raw.lineSequence().filterNot { it.trim().equals("0902",true) }.joinToString("\n")
            val candidates=ObdNumberedIdentityFrames.parseAll(clean)
            if(!candidates.isNullOrEmpty()){
                require(candidates.all { it==expected||it==expected.take(2)+expected.drop(3) })
            }else require(identity.headerlessValues.isEmpty())
        }
        require(identity.headerlessValues.all { it==expectedVin })
        // Check every retained VIN request, not just the projection selected
        // by the archive. Failed acquisition attempts cannot corroborate VIN.
        val expectedBare=expected.take(2)+expected.drop(3)
        for(entry in log.filter { it.command=="0902" }) {
            if(SafeObdRequestPolicy.hasDiagnosticAdapterFailure(entry.raw))continue
            val clean=entry.raw.lineSequence().filterNot {
                it.trim().removeSuffix(">").filterNot(Char::isWhitespace).equals("0902",true)
            }.joinToString("\n")
            if(ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)){
                val observed=requireNotNull(groups(entry.raw,"0902",physical))
                require(observed.values.all { it==expected })
            }else{
                val observed=requireNotNull(ObdNumberedIdentityFrames.parseAll(clean))
                require(observed.all { it==expected||it==expectedBare })
            }
        }
        // A decoded observation cannot supply bytes absent from the log.
        require(reads.all { it.pid in 1..255 && it.pid%32!=0 })
        val relevant=reads.filter { it.pid in evidencePids }
        require(relevant.map { it.pid }.distinct().size==relevant.size)
        require(relevant.map { it.pid }.toSet()==pids.values.flatten().toSet().intersect(evidencePids))
        // Verify the raw log in both directions. An unadvertised DPF PID
        // or an omitted observation must not disappear behind a saved summary.
        val expectedCommands=relevant.map { command(1,it.pid) }.toSet()
        val actualCommands=log.filter { it.command.length==4&&it.command.startsWith("01")&&
            it.command.substring(2).toIntOrNull(16)?.let { pid -> pid in evidencePids } == true }.map { it.command }.toSet()
        require(actualCommands==expectedCommands)
        for(read in relevant){
            val matching=log.filter { it.command==command(1,read.pid) }
            selectedAttempts(matching,command(1,read.pid),read.rawAttempts,read.rawResponse,physical==null)
        }
        require(relevant.count { it.rawAttempts.size==2 }<=6)
        val assessments=ObdMode08Definition.projectDpfByResponder(mode08,relevant,pids,physical)
            .filter { (source,dpf) -> source in vinRows&&dpf.support=="ADVERTISED" }
        require(assessments.isNotEmpty())
        return ObdMode08Definition.DpfComparisonSnapshot(expectedVin,scope,assessments.toSortedMap())
    }
}
