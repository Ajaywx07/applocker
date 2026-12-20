package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.calculator.EvalResult
import com.example.core.calculator.ExpressionEvaluator
import com.example.core.calculator.PinRouter
import com.example.core.calculator.RouteDecision
import com.example.core.calculator.UnitCategory
import com.example.core.calculator.UnitConverter
import com.example.core.security.PinHasher
import com.example.core.security.SecurityPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RubiVaultCoreTest {

    @Test
    fun `expression evaluator handles basic and scientific expressions`() {
        val add = ExpressionEvaluator.evaluate("12+34×2") as EvalResult.Success
        assertEquals("80", add.formatted)

        val sinDeg = ExpressionEvaluator.evaluate("sin(30)", useDegrees = true) as EvalResult.Success
        assertEquals(0.5, sinDeg.value, 1e-6)

        val fact = ExpressionEvaluator.evaluate("5!") as EvalResult.Success
        assertEquals("120", fact.formatted)

        val root = ExpressionEvaluator.evaluate("√(81)+2^3") as EvalResult.Success
        assertEquals("17", root.formatted)

        val divZero = ExpressionEvaluator.evaluate("9÷0")
        assertTrue(divZero is EvalResult.Error)
    }

    @Test
    fun `unit converter computes length and temperature accurately`() {
        val lenOpts = UnitConverter.unitsByCategory.getValue(UnitCategory.LENGTH)
        val km = lenOpts.first { it.id == "km" }
        val m = lenOpts.first { it.id == "m" }
        assertEquals(2500.0, UnitConverter.convert(UnitCategory.LENGTH, 2.5, km, m), 1e-6)

        val tempOpts = UnitConverter.unitsByCategory.getValue(UnitCategory.TEMPERATURE)
        val c = tempOpts.first { it.id == "c" }
        val f = tempOpts.first { it.id == "f" }
        assertEquals(212.0, UnitConverter.convert(UnitCategory.TEMPERATURE, 100.0, c, f), 1e-6)
    }

    @Test
    fun `pin hasher salts hashes uniquely and verifies accurately`() {
        val h1 = PinHasher.hashPin("4321")
        val h2 = PinHasher.hashPin("4321")
        assertNotEquals(h1, h2)
        assertTrue(PinHasher.verifyPin("4321", h1))
        assertFalse(PinHasher.verifyPin("4322", h1))
    }

    @Test
    fun `pin router enforces fixed master pin and isolates primary and decoy routes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SecurityPreferences(context)
        assertFalse(prefs.state.value.hasPrimaryPin)

        prefs.setPrimaryPin("2580")
        prefs.setDecoyPin("1122")
        assertTrue(prefs.state.value.hasPrimaryPin)
        assertTrue(prefs.state.value.hasDecoyPin)

        // Primary and Decoy PINs cannot collide with fixed Master PIN (349573) or each other
        assertTrue(prefs.isPinColliding("349573", exclude = "PRIMARY"))
        assertTrue(prefs.isPinColliding("1122", exclude = "PRIMARY"))
        assertFalse(prefs.isPinColliding("7788", exclude = "PRIMARY"))

        val router = PinRouter(prefs)
        assertEquals(RouteDecision.OpenPrimaryVault, router.evaluateTrigger("2580"))
        assertEquals(RouteDecision.OpenDecoyVault, router.evaluateTrigger("1122"))
        assertEquals(RouteDecision.OpenMasterConsole, router.evaluateTrigger("349573"))

        // Expressions containing operators or decimals must always calculate normally
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("349573+0"))
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("2580+0"))
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("2580.0"))
        assertEquals(RouteDecision.Calculate, router.evaluateTrigger("9999"))
    }

    @Test
    fun `launcher alias catalog provides 5 neutral and 5 girlfriend icons`() {
        val all = com.example.core.security.LauncherAliasOption.entries
        assertEquals(10, all.size)
        assertEquals(5, all.count { it.group == com.example.core.security.AliasGroup.NEUTRAL })
        assertEquals(5, all.count { it.group == com.example.core.security.AliasGroup.PERSONAL })
        assertEquals(10, all.map { it.classNameSuffix }.toSet().size)

        val context = ApplicationProvider.getApplicationContext<Context>()
        all.forEach { alias ->
            assertTrue(alias.previewResId != 0)
            assertTrue(context.resources.getResourceName(alias.previewResId).isNotBlank())
        }
        com.example.core.security.AliasManager.switchLauncherAlias(
            context,
            com.example.core.security.LauncherAliasOption.GF_COUPLE
        )
    }
}
