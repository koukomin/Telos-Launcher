package de.mm20.launcher2.ui.calculator

/** Map physical keyboard characters to the same tokens used by the touch keypad. */
internal fun calculatorHardwareToken(codePoint: Int): String? {
    if (codePoint !in 0..0xffff) return null
    return when (val character = codePoint.toChar()) {
        '-', '−', '–' -> "−"
        '*', '×' -> "×"
        '/', '÷' -> "÷"
        '.', ',' -> "."
        in '0'..'9', in 'a'..'z', in 'A'..'Z', 'π', '√', '(', ')', '%', '!', '^', '+' -> character.toString()
        else -> null
    }
}
