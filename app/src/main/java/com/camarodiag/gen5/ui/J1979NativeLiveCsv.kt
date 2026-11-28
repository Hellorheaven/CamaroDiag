package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979LiveNativeReplay
import com.camarodiag.connectors.J1979RawCsv

/** Shared portable raw CSV contract, including CRLF and original sample bytes. */
internal object J1979NativeLiveCsv {
    fun encode(replay:J1979LiveNativeReplay.Result):ByteArray=J1979RawCsv.encode(replay)
}
