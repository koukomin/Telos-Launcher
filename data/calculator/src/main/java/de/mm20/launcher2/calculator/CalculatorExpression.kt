package de.mm20.launcher2.calculator

import com.ezylang.evalex.Expression
import java.util.Locale
import kotlin.text.RegexOption

/**
 * Search-calculator evaluation via EvalEx (Apache-2.0).
 * Rewrites common mXparser-style input (`sqrt`, `sin(pi/2)`, `5!`, `log(10,100)`)
 * into EvalEx syntax.
 */
internal object CalculatorExpression {

    private val functionNames = listOf(
        "log10", "asin", "acos", "atan", "sinh", "cosh", "tanh",
        "sqrt", "fact", "ceil", "floor", "abs", "max", "min",
        "sin", "cos", "tan", "log", "ln", "lg",
    ).sortedByDescending { it.length }

    private val functionRegex = Regex(
        "\\b(?:${functionNames.joinToString("|")})\\b",
        RegexOption.IGNORE_CASE,
    )
    private val factorialRegex = Regex("""(\d+(?:\.\d+)?)!""")
    private val piRegex = Regex("""\bpi\b""", RegexOption.IGNORE_CASE)
    private val eulerRegex = Regex("""(?<![0-9.])\be\b(?![0-9.])""", RegexOption.IGNORE_CASE)

    fun evaluate(query: String): Double? {
        val rewritten = rewrite(query)
        return runCatching {
            val result = Expression(rewritten).evaluate()
            if (!result.isNumberValue) return@runCatching null
            result.numberValue.toDouble().takeUnless { it.isNaN() || it.isInfinite() }
        }.getOrNull()
    }

    internal fun rewrite(query: String): String {
        var s = query.trim()
        s = rewriteTwoArgLog(s)
        s = factorialRegex.replace(s) { "FACT(${it.groupValues[1]})" }
        s = piRegex.replace(s, "PI")
        s = eulerRegex.replace(s, "E")
        s = functionRegex.replace(s) { match ->
            when (match.value.lowercase(Locale.ROOT)) {
                "ln" -> "LOG"
                "lg" -> "LOG10"
                "log" -> "LOG"
                "ceil" -> "CEILING"
                "sin" -> "SINR"
                "cos" -> "COSR"
                "tan" -> "TANR"
                "asin" -> "ASINR"
                "acos" -> "ACOSR"
                "atan" -> "ATANR"
                else -> match.value.uppercase(Locale.ROOT)
            }
        }
        return s
    }

    /** mXparser `log(base, value)` → `LOG(value)/LOG(base)`. One-arg `log(x)` stays natural log. */
    private fun rewriteTwoArgLog(input: String): String {
        val lower = input.lowercase(Locale.ROOT)
        val out = StringBuilder()
        var i = 0
        while (i < input.length) {
            val atLog = lower.startsWith("log", i) &&
                (i == 0 || !lower[i - 1].isLetterOrDigit())
            if (!atLog) {
                out.append(input[i])
                i++
                continue
            }
            var j = i + 3
            while (j < input.length && input[j].isWhitespace()) j++
            if (j >= input.length || input[j] != '(') {
                out.append(input[i])
                i++
                continue
            }
            val close = matchingParen(input, j) ?: return input
            val inside = input.substring(j + 1, close)
            val args = splitTopLevel(inside)
            if (args.size == 2) {
                out.append("(LOG(").append(args[1].trim()).append(")/LOG(")
                    .append(args[0].trim()).append("))")
            } else {
                out.append("LOG(").append(inside).append(')')
            }
            i = close + 1
        }
        return out.toString()
    }

    private fun matchingParen(s: String, open: Int): Int? {
        var depth = 0
        for (i in open until s.length) {
            when (s[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }

    private fun splitTopLevel(s: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        for (ch in s) {
            when {
                ch == '(' -> {
                    depth++
                    current.append(ch)
                }
                ch == ')' -> {
                    depth--
                    current.append(ch)
                }
                ch == ',' && depth == 0 -> {
                    parts.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) parts.add(current.toString())
        return parts
    }
}
