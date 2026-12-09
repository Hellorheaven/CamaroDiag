package com.camarodiag.gen5.ui

/**
 * Lexical validator for portable diagnostic evidence. This is not a second
 * object model: after validation the platform parser still owns typed values.
 * No untrusted recursion beyond 32 containers, no comments, non-JSON
 * whitespace, trailing separators, unquoted keys, or duplicate decoded keys.
 */
internal class StrictEvidenceJson(private val source: String,
                                  private val unsignedIntegersOnly: Boolean = false) {
    private var index = 0
    private fun invalid(): Nothing =
        throw IllegalArgumentException("Invalid portable JSON at character $index")
    private fun peek(): Char? = source.getOrNull(index)
    private fun space() {
        while (peek() == ' ' || peek() == '\t' || peek() == '\r' || peek() == '\n') index++
    }
    private fun take(char: Char): Boolean {
        if (peek() != char) return false
        index++
        return true
    }
    private fun expect(char: Char) { if (!take(char)) invalid() }

    fun validate() {
        space()
        if (peek() != '{') invalid()
        objectValue(1)
        space()
        if (index != source.length) invalid()
    }

    private fun value(depth: Int) {
        space()
        when (peek() ?: invalid()) {
            '{' -> objectValue(depth)
            '[' -> arrayValue(depth)
            '"' -> string(false)
            't' -> literal("true")
            'f' -> literal("false")
            'n' -> literal("null")
            '-', in '0'..'9' -> number()
            else -> invalid()
        }
    }
    private fun objectValue(depth: Int) {
        require(depth <= 32) { "Portable evidence exceeds JSON nesting bound" }
        expect('{')
        space()
        if (take('}')) return
        val keys = HashSet<String>()
        while (true) {
            space()
            val key = string(true)
            require(keys.add(key)) { "Ambiguous duplicate JSON property" }
            space()
            expect(':')
            value(depth + 1)
            space()
            if (take('}')) return
            expect(',')
        }
    }
    private fun arrayValue(depth: Int) {
        require(depth <= 32) { "Portable evidence exceeds JSON nesting bound" }
        expect('[')
        space()
        if (take(']')) return
        while (true) {
            value(depth + 1)
            space()
            if (take(']')) return
            expect(',')
        }
    }
    private fun literal(word: String) {
        if (!source.startsWith(word, index)) invalid()
        index += word.length
    }
    private fun digits() {
        val start = index
        while (peek()?.let { it in '0'..'9' } == true) index++
        if (index == start) invalid()
    }
    private fun number() {
        if (take('-') && unsignedIntegersOnly) invalid()
        if (!take('0')) {
            if (peek()?.let { it in '1'..'9' } != true) invalid()
            digits()
        }
        if (unsignedIntegersOnly && peek() in listOf('.', 'e', 'E')) invalid()
        if (take('.')) digits()
        if (take('e') || take('E')) {
            if (!take('+')) take('-')
            digits()
        }
    }
    private fun unicodeEscape(): Char {
        var value = 0
        repeat(4) {
            val digit = when (val ch = peek() ?: invalid()) {
                in '0'..'9' -> ch - '0'
                in 'a'..'f' -> ch - 'a' + 10
                in 'A'..'F' -> ch - 'A' + 10
                else -> invalid()
            }
            index++
            value = value * 16 + digit
        }
        return value.toChar()
    }
    private fun string(collect: Boolean): String {
        expect('"')
        val key = if (collect) StringBuilder() else null
        var high = false
        while (true) {
            val raw = peek() ?: invalid()
            index++
            if (raw == '"') {
                if (high) invalid()
                return key?.toString().orEmpty()
            }
            val decoded = if (raw == '\\') {
                val escaped = peek() ?: invalid()
                index++
                when (escaped) {
                    '"', '\\', '/' -> escaped
                    'b' -> '\b'
                    'f' -> '\u000C'
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    'u' -> unicodeEscape()
                    else -> invalid()
                }
            } else {
                if (raw < ' ') invalid()
                raw
            }
            // Strict UTF-8 input plus valid paired UTF-16 escape sequences.
            if (high) {
                if (decoded !in '\uDC00'..'\uDFFF') invalid()
                high = false
            } else {
                if (decoded in '\uDC00'..'\uDFFF') invalid()
                high = decoded in '\uD800'..'\uDBFF'
            }
            key?.append(decoded)
        }
    }
}
