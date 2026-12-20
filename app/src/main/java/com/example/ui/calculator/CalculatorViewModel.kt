package com.example.ui.calculator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.calculator.EvalResult
import com.example.core.calculator.ExpressionEvaluator
import com.example.core.calculator.PinRouter
import com.example.core.calculator.RouteDecision
import com.example.core.calculator.UnitCategory
import com.example.core.calculator.UnitConverter
import com.example.core.calculator.UnitOption
import com.example.core.data.local.CalcHistoryEntity
import com.example.core.data.local.VaultRepository
import com.example.core.security.SecurityPreferences
import com.example.core.security.SecuritySettingsState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class CalculatorTab { CALCULATOR, CONVERTER }

enum class VaultLaunchTarget { PRIMARY, DECOY, MASTER_CONSOLE }

data class CalculatorUiState(
    val activeTab: CalculatorTab = CalculatorTab.CALCULATOR,
    val expression: String = "",
    val preview: String = "",
    val errorText: String? = null,
    val useDegrees: Boolean = true,
    val showScientific: Boolean = true,
    val justEvaluated: Boolean = false,
    val unitCategory: UnitCategory = UnitCategory.LENGTH,
    val fromUnit: UnitOption = UnitConverter.unitsByCategory.getValue(UnitCategory.LENGTH)[1],
    val toUnit: UnitOption = UnitConverter.unitsByCategory.getValue(UnitCategory.LENGTH)[4],
    val converterInput: String = "10",
    val showFirstPinDialog: Boolean = false,
    val pendingOpenAfterPin: Boolean = false
)

class CalculatorViewModel(
    private val pinRouter: PinRouter,
    private val vaultRepository: VaultRepository,
    private val securityPreferences: SecurityPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(CalculatorUiState())
    val uiState: StateFlow<CalculatorUiState> = _uiState.asStateFlow()

    val securityState: StateFlow<SecuritySettingsState> = securityPreferences.state

    val history: StateFlow<List<CalcHistoryEntity>> = vaultRepository.observeCalcHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _launchEvents = MutableSharedFlow<VaultLaunchTarget>()
    val launchEvents = _launchEvents.asSharedFlow()

    private val _toastEvents = MutableSharedFlow<String>()
    val toastEvents = _toastEvents.asSharedFlow()

    fun setTab(tab: CalculatorTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun toggleScientific() {
        _uiState.value = _uiState.value.copy(showScientific = !_uiState.value.showScientific)
    }

    fun toggleAngleMode() {
        val next = !_uiState.value.useDegrees
        val updated = _uiState.value.copy(useDegrees = next)
        _uiState.value = updated.copy(preview = computeLivePreview(updated.expression, next))
    }

    fun appendToken(token: String) {
        val current = _uiState.value
        val isOperator = token in listOf("+", "−", "-", "×", "÷", "^", "%")
        val base = when {
            current.justEvaluated && !isOperator && !token.endsWith("(") && token != "!" -> ""
            else -> current.expression
        }
        val nextExpr = base + token
        _uiState.value = current.copy(
            expression = nextExpr,
            preview = computeLivePreview(nextExpr, current.useDegrees),
            errorText = null,
            justEvaluated = false
        )
    }

    fun clearAll() {
        _uiState.value = _uiState.value.copy(
            expression = "",
            preview = "",
            errorText = null,
            justEvaluated = false
        )
    }

    fun backspace() {
        val current = _uiState.value
        if (current.expression.isEmpty()) return
        val funcSuffix = listOf("asin(", "acos(", "atan(", "sqrt(", "sin(", "cos(", "tan(", "log(", "ln(")
            .firstOrNull { current.expression.endsWith(it) }
        val nextExpr = if (funcSuffix != null) {
            current.expression.dropLast(funcSuffix.length)
        } else {
            current.expression.dropLast(1)
        }
        _uiState.value = current.copy(
            expression = nextExpr,
            preview = computeLivePreview(nextExpr, current.useDegrees),
            errorText = null,
            justEvaluated = false
        )
    }

    fun onEqualsPressed() {
        val current = _uiState.value
        val expr = current.expression.trim()
        if (expr.isEmpty()) return

        when (pinRouter.evaluateTrigger(expr)) {
            RouteDecision.OpenPrimaryVault -> {
                clearAll()
                viewModelScope.launch { _launchEvents.emit(VaultLaunchTarget.PRIMARY) }
                return
            }
            RouteDecision.OpenDecoyVault -> {
                clearAll()
                viewModelScope.launch { _launchEvents.emit(VaultLaunchTarget.DECOY) }
                return
            }
            RouteDecision.OpenMasterConsole -> {
                clearAll()
                viewModelScope.launch { _launchEvents.emit(VaultLaunchTarget.MASTER_CONSOLE) }
                return
            }
            RouteDecision.Calculate -> Unit
        }

        when (val res = ExpressionEvaluator.evaluate(expr, current.useDegrees)) {
            is EvalResult.Success -> {
                _uiState.value = current.copy(
                    expression = res.formatted,
                    preview = "",
                    errorText = null,
                    justEvaluated = true
                )
                viewModelScope.launch {
                    vaultRepository.recordCalculation(expr, res.formatted)
                }
            }
            is EvalResult.Error -> {
                _uiState.value = current.copy(errorText = res.message)
            }
        }
    }

    fun useHistoryEntry(entry: CalcHistoryEntity) {
        _uiState.value = _uiState.value.copy(
            expression = entry.result,
            preview = "",
            errorText = null,
            justEvaluated = true,
            activeTab = CalculatorTab.CALCULATOR
        )
    }

    fun clearHistory() {
        viewModelScope.launch {
            vaultRepository.clearCalcHistory()
            _toastEvents.emit("History cleared")
        }
    }

    fun openOneTimePinSetup() {
        if (securityPreferences.state.value.hasPrimaryPin) return
        _uiState.value = _uiState.value.copy(
            showFirstPinDialog = true,
            pendingOpenAfterPin = true
        )
    }

    fun dismissFirstPinDialog() {
        _uiState.value = _uiState.value.copy(
            showFirstPinDialog = false,
            pendingOpenAfterPin = false
        )
    }

    fun createFirstPrimaryPin(pin: String, confirmPin: String): String? {
        if (!PinRouter.isPlainDigitPinCandidate(pin)) {
            return "PIN must be 4 to 12 digits only"
        }
        if (PinRouter.isFixedMasterPin(pin)) {
            return "Please choose a different PIN"
        }
        if (pin != confirmPin) {
            return "PINs do not match"
        }
        securityPreferences.setPrimaryPin(pin)
        val shouldOpen = _uiState.value.pendingOpenAfterPin
        _uiState.value = _uiState.value.copy(
            showFirstPinDialog = false,
            pendingOpenAfterPin = false
        )
        if (shouldOpen) {
            viewModelScope.launch { _launchEvents.emit(VaultLaunchTarget.PRIMARY) }
        }
        return null
    }

    fun selectUnitCategory(category: UnitCategory) {
        val options = UnitConverter.unitsByCategory.getValue(category)
        _uiState.value = _uiState.value.copy(
            unitCategory = category,
            fromUnit = options.first(),
            toUnit = options.getOrElse(1) { options.first() }
        )
    }

    fun selectFromUnit(unit: UnitOption) {
        _uiState.value = _uiState.value.copy(fromUnit = unit)
    }

    fun selectToUnit(unit: UnitOption) {
        _uiState.value = _uiState.value.copy(toUnit = unit)
    }

    fun swapUnits() {
        val current = _uiState.value
        _uiState.value = current.copy(fromUnit = current.toUnit, toUnit = current.fromUnit)
    }

    fun updateConverterInput(raw: String) {
        val sanitized = raw.filter { it.isDigit() || it == '.' || it == '-' }.take(14)
        _uiState.value = _uiState.value.copy(converterInput = sanitized)
    }

    fun getConvertedOutput(): String {
        val current = _uiState.value
        val numeric = current.converterInput.toDoubleOrNull() ?: return "0"
        val converted = UnitConverter.convert(
            category = current.unitCategory,
            value = numeric,
            from = current.fromUnit,
            to = current.toUnit
        )
        return ExpressionEvaluator.formatResult(converted)
    }

    private fun computeLivePreview(expr: String, useDegrees: Boolean): String {
        if (expr.isBlank() || PinRouter.isPlainDigitPinCandidate(expr)) return ""
        return when (val result = ExpressionEvaluator.evaluate(expr, useDegrees)) {
            is EvalResult.Success -> if (result.formatted == expr) "" else result.formatted
            is EvalResult.Error -> ""
        }
    }
}
