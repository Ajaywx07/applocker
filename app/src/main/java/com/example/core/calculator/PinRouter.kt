package com.example.core.calculator

import com.example.core.security.SecurityPreferences
import java.security.MessageDigest

sealed interface RouteDecision {
    data object Calculate : RouteDecision
    data object OpenPrimaryVault : RouteDecision
    data object OpenDecoyVault : RouteDecision
    data object OpenMasterConsole : RouteDecision
}

/**
 * Secret trigger router executed when '=' is pressed in the calculator.
 *
 * Rules:
 * 1. If the expression contains ANY math operator, decimal, parenthesis, or function letter,
 *    it ALWAYS executes as a normal calculation.
 * 2. Only when the trimmed input is strictly digits (4..12 chars) is it evaluated:
 *    - Fixed hidden Master PIN -> opens Master Multi-Device Console (non-editable, invisible in Settings)
 *    - User Primary PIN -> opens Local Vault Dashboard
 *    - User Decoy PIN -> opens isolated Decoy Vault
 */
class PinRouter(private val securityPreferences: SecurityPreferences) {

    fun evaluateTrigger(expression: String): RouteDecision {
        val candidate = expression.trim()
        if (!isPlainDigitPinCandidate(candidate)) {
            return RouteDecision.Calculate
        }
        return when {
            isFixedMasterPin(candidate) -> RouteDecision.OpenMasterConsole
            securityPreferences.verifyPrimaryPin(candidate) -> RouteDecision.OpenPrimaryVault
            securityPreferences.verifyDecoyPin(candidate) -> RouteDecision.OpenDecoyVault
            else -> RouteDecision.Calculate
        }
    }

    companion object {
        private val PURE_DIGITS = Regex("^\\d{4,12}$")

        // Fixed, non-editable Master Console code compiled directly and hidden from Settings UI.
        private val MASTER_CHAR_CODES = intArrayOf(51, 52, 57, 53, 55, 51)

        fun isPlainDigitPinCandidate(expression: String): Boolean {
            return PURE_DIGITS.matches(expression.trim())
        }

        fun isFixedMasterPin(candidate: String): Boolean {
            val expected = ByteArray(MASTER_CHAR_CODES.size) { idx -> MASTER_CHAR_CODES[idx].toByte() }
            val actual = candidate.trim().toByteArray(Charsets.UTF_8)
            val match = MessageDigest.isEqual(actual, expected)
            expected.fill(0)
            actual.fill(0)
            return match
        }
    }
}
