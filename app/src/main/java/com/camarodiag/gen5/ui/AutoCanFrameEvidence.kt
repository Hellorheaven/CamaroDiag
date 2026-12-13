package com.camarodiag.gen5.ui

/** Only a validated RX record with the requested identifier width confirms a passive CAN profile. */
internal fun isMatchingAutoCanFrame(direction: String, succeeded: Boolean, content: String, extended: Boolean): Boolean {
    if (direction != "RX" || !succeeded || !content.startsWith("CAN ID=")) return false
    val identifier = content.substringAfter("CAN ID=").substringBefore(' ')
    if (identifier.length != if (extended) 8 else 3) return false
    val numeric = identifier.toLongOrNull(16) ?: return false
    return numeric in 0L..(if (extended) 0x1FFFFFFFL else 0x7FFL)
}
