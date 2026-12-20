package com.example.core.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

sealed interface EvalResult {
    data class Success(val value: Double, val formatted: String) : EvalResult
    data class Error(val message: String) : EvalResult
}

/**
 * Pure Kotlin recursive-descent scientific expression evaluator.
 * Supports: +, -, multiply (× or *), divide (÷ or /), ^, %, !, parentheses, unary minus,
 * constants (π, e), and functions (sin, cos, tan, asin, acos, atan, ln, log, sqrt/√, abs).
 */
object ExpressionEvaluator {

    fun evaluate(rawInput: String, useDegrees: Boolean = true): EvalResult {
        val cleaned = rawInput
            .trim()
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("√", "sqrt")
            .replace("π", "pi")
            .replace(" ", "")

        if (cleaned.isEmpty()) return EvalResult.Error("Enter an expression")

        return try {
            val normalized = autoBalanceParentheses(cleaned)
            val parser = Parser(normalized, useDegrees)
            val value = parser.parseExpression()
            parser.expectEnd()
            if (value.isNaN() || value.isInfinite()) {
                EvalResult.Error("Undefined")
            } else {
                EvalResult.Success(value, formatResult(value))
            }
        } catch (e: IllegalArgumentException) {
            EvalResult.Error(e.message ?: "Syntax error")
        }
    }

    private fun autoBalanceParentheses(expr: String): String {
        val openCount = expr.count { it == '(' }
        val closeCount = expr.count { it == ')' }
        return if (openCount > closeCount) {
            expr + ")".repeat(openCount - closeCount)
        } else {
            expr
        }
    }

    fun formatResult(value: Double): String {
        if (value == 0.0 || abs(value) < 1e-12) return "0"
        if (abs(value) >= 1e12 || (abs(value) < 1e-6 && abs(value) > 0.0)) {
            return String.format(java.util.Locale.US, "%.6E", value)
                .replace(Regex("(\\.\\d*?[1-9])0+E"), "$1E")
                .replace(".000000E", "E")
        }
        val rounded = BigDecimal(value, MathContext(12, RoundingMode.HALF_UP))
            .stripTrailingZeros()
        return if (rounded.compareTo(BigDecimal.ZERO) == 0) {
            "0"
        } else {
            rounded.toPlainString()
        }
    }

    private class Parser(private val src: String, private val useDegrees: Boolean) {
        private var pos = 0

        fun expectEnd() {
            if (pos < src.length) {
                throw IllegalArgumentException("Unexpected '${src[pos]}'")
            }
        }

        // expression := term (('+' | '-') term)*
        fun parseExpression(): Double {
            var left = parseTerm()
            while (pos < src.length) {
                when (src[pos]) {
                    '+' -> {
                        pos++
                        left += parseTerm()
                    }
                    '-' -> {
                        pos++
                        left -= parseTerm()
                    }
                    else -> break
                }
            }
            return left
        }

        // term := power (('*' | '/') power)*
        private fun parseTerm(): Double {
            var left = parsePower()
            while (pos < src.length) {
                when {
                    src[pos] == '*' -> {
                        pos++
                        left *= parsePower()
                    }
                    src[pos] == '/' -> {
                        pos++
                        val right = parsePower()
                        if (right == 0.0) throw IllegalArgumentException("Cannot divide by 0")
                        left /= right
                    }
                    // Implicit multiplication: 2(3), 2pi, 2sin(30)
                    src[pos] == '(' || src[pos].isLetter() -> {
                        left *= parsePower()
                    }
                    else -> break
                }
            }
            return left
        }

        // power := unary ('^' power)?
        private fun parsePower(): Double {
            val base = parseUnary()
            if (pos < src.length && src[pos] == '^') {
                pos++
                val exponent = parsePower()
                return base.pow(exponent)
            }
            return base
        }

        // unary := ('+' | '-') unary | postfix
        private fun parseUnary(): Double {
            if (pos < src.length) {
                when (src[pos]) {
                    '+' -> {
                        pos++
                        return parseUnary()
                    }
                    '-' -> {
                        pos++
                        return -parseUnary()
                    }
                }
            }
            return parsePostfix()
        }

        // postfix := primary ('!' | '%')*
        private fun parsePostfix(): Double {
            var value = parsePrimary()
            while (pos < src.length) {
                when (src[pos]) {
                    '!' -> {
                        pos++
                        value = factorial(value)
                    }
                    '%' -> {
                        pos++
                        value /= 100.0
                    }
                    else -> break
                }
            }
            return value
        }

        // primary := number | '(' expression ')' | function '(' expression ')' | constant
        private fun parsePrimary(): Double {
            if (pos >= src.length) throw IllegalArgumentException("Incomplete expression")

            val ch = src[pos]
            if (ch == '(') {
                pos++
                val value = parseExpression()
                if (pos >= src.length || src[pos] != ')') {
                    throw IllegalArgumentException("Missing ')'")
                }
                pos++
                return value
            }

            if (ch.isDigit() || ch == '.') {
                return parseNumber()
            }

            if (ch.isLetter()) {
                val start = pos
                while (pos < src.length && src[pos].isLetter()) pos++
                val ident = src.substring(start, pos).lowercase()
                return when (ident) {
                    "pi" -> Math.PI
                    "e" -> Math.E
                    "sin" -> applyTrig(parseFuncArg()) { sin(it) }
                    "cos" -> applyTrig(parseFuncArg()) { cos(it) }
                    "tan" -> applyTrig(parseFuncArg()) { tan(it) }
                    "asin" -> applyInvTrig(parseFuncArg()) { asin(it) }
                    "acos" -> applyInvTrig(parseFuncArg()) { acos(it) }
                    "atan" -> applyInvTrig(parseFuncArg()) { atan(it) }
                    "ln" -> {
                        val v = parseFuncArg()
                        if (v <= 0.0) throw IllegalArgumentException("Domain error")
                        ln(v)
                    }
                    "log" -> {
                        val v = parseFuncArg()
                        if (v <= 0.0) throw IllegalArgumentException("Domain error")
                        log10(v)
                    }
                    "sqrt" -> {
                        val v = parseFuncArg()
                        if (v < 0.0) throw IllegalArgumentException("Domain error")
                        sqrt(v)
                    }
                    "abs" -> abs(parseFuncArg())
                    "exp" -> exp(parseFuncArg())
                    else -> throw IllegalArgumentException("Unknown '$ident'")
                }
            }

            throw IllegalArgumentException("Unexpected '$ch'")
        }

        private fun parseFuncArg(): Double {
            return if (pos < src.length && src[pos] == '(') {
                pos++
                val value = parseExpression()
                if (pos < src.length && src[pos] == ')') pos++
                value
            } else {
                parseUnary()
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            var dotSeen = false
            while (pos < src.length) {
                val c = src[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !dotSeen) {
                    dotSeen = true
                    pos++
                } else {
                    break
                }
            }
            val token = src.substring(start, pos)
            if (token == ".") throw IllegalArgumentException("Invalid number")
            return token.toDouble()
        }

        private fun applyTrig(arg: Double, fn: (Double) -> Double): Double {
            val radians = if (useDegrees) Math.toRadians(arg) else arg
            return fn(radians)
        }

        private fun applyInvTrig(arg: Double, fn: (Double) -> Double): Double {
            val radians = fn(arg)
            if (radians.isNaN()) throw IllegalArgumentException("Domain error")
            return if (useDegrees) Math.toDegrees(radians) else radians
        }

        private fun factorial(value: Double): Double {
            if (value < 0 || value != floor(value) || value > 170) {
                throw IllegalArgumentException("Invalid factorial")
            }
            var result = 1.0
            for (i in 2..value.toInt()) {
                result *= i
            }
            return result
        }
    }
}
