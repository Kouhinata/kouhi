package io.github.kouhinata.kouhi.core.database.schema

/**
 * Splits a migration SQL script into single statements.
 *
 * Comments become whitespace, quoted strings and identifiers stay intact, and trigger bodies keep
 * their internal semicolons until the matching END.
 */
internal object SqlScriptSplitter {
    fun split(script: String): List<String> {
        val statements = mutableListOf<String>()
        val current = StringBuilder()
        val word = StringBuilder()
        val leadingWords = mutableListOf<String>()

        var checkedTrigger = false
        var isTrigger = false
        var triggerBodyStarted = false
        var triggerEnded = false
        var caseDepth = 0

        fun resetStatementState() {
            current.clear()
            word.clear()
            leadingWords.clear()
            checkedTrigger = false
            isTrigger = false
            triggerBodyStarted = false
            triggerEnded = false
            caseDepth = 0
        }

        fun emitStatement() {
            val text = current.toString().trim()
            if (text.isNotEmpty()) {
                statements.add(text)
            }
            resetStatementState()
        }

        fun flushWord() {
            if (word.isEmpty()) return
            val token = word.toString()
            word.clear()
            val upper = token.uppercase()
            if (!checkedTrigger) {
                leadingWords.add(upper)
                when (leadingWords.size) {
                    1 -> if (upper != "CREATE") checkedTrigger = true
                    2 -> {
                        if (upper == "TRIGGER") {
                            isTrigger = true
                            checkedTrigger = true
                        } else if (upper != "TEMP" && upper != "TEMPORARY") {
                            checkedTrigger = true
                        }
                    }
                    3 -> {
                        if (upper == "TRIGGER" &&
                            (leadingWords[1] == "TEMP" || leadingWords[1] == "TEMPORARY")
                        ) {
                            isTrigger = true
                        }
                        checkedTrigger = true
                    }
                }
            }
            if (isTrigger) {
                when (upper) {
                    "BEGIN" -> triggerBodyStarted = true
                    "CASE" -> if (triggerBodyStarted) caseDepth += 1
                    "END" -> {
                        if (triggerBodyStarted) {
                            if (caseDepth > 0) {
                                caseDepth -= 1
                            } else {
                                triggerEnded = true
                            }
                        }
                    }
                }
            }
        }

        var index = 0
        val length = script.length
        while (index < length) {
            val char = script[index]
            if (isWordChar(char)) {
                word.append(char)
                current.append(char)
                index += 1
                continue
            }
            flushWord()
            when {
                char == '-' && index + 1 < length && script[index + 1] == '-' -> {
                    current.append(' ')
                    index += 2
                    while (index < length && script[index] != '\n') {
                        index += 1
                    }
                }
                char == '/' && index + 1 < length && script[index + 1] == '*' -> {
                    current.append(' ')
                    index += 2
                    var closed = false
                    while (index + 1 < length) {
                        if (script[index] == '*' && script[index + 1] == '/') {
                            index += 2
                            closed = true
                            break
                        }
                        index += 1
                    }
                    if (!closed) {
                        throw IllegalArgumentException("Unterminated block comment")
                    }
                }
                char == '\'' -> {
                    index = copyQuoted(script, index, '\'', current, "string literal")
                }
                char == '"' -> {
                    index = copyQuoted(script, index, '"', current, "quoted identifier")
                }
                char == '`' -> {
                    index = copyQuoted(script, index, '`', current, "quoted identifier")
                }
                char == '[' -> {
                    current.append(char)
                    index += 1
                    var closed = false
                    while (index < length) {
                        val next = script[index]
                        current.append(next)
                        index += 1
                        if (next == ']') {
                            closed = true
                            break
                        }
                    }
                    if (!closed) {
                        throw IllegalArgumentException("Unterminated bracketed identifier")
                    }
                }
                char == ';' -> {
                    if (!isTrigger || (triggerBodyStarted && triggerEnded)) {
                        emitStatement()
                    } else {
                        current.append(char)
                    }
                    index += 1
                }
                else -> {
                    current.append(char)
                    index += 1
                }
            }
        }
        flushWord()
        emitStatement()
        return statements
    }

    private fun copyQuoted(
        script: String,
        start: Int,
        quote: Char,
        output: StringBuilder,
        label: String,
    ): Int {
        output.append(quote)
        var index = start + 1
        val length = script.length
        while (index < length) {
            val char = script[index]
            output.append(char)
            if (char == quote) {
                if (index + 1 < length && script[index + 1] == quote) {
                    output.append(quote)
                    index += 2
                    continue
                }
                return index + 1
            }
            index += 1
        }
        throw IllegalArgumentException("Unterminated $label")
    }

    private fun isWordChar(char: Char): Boolean = char.isLetterOrDigit() || char == '_'
}
