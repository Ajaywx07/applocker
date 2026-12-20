package com.example.ui.calculator

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.calculator.UnitCategory
import com.example.core.calculator.UnitConverter
import com.example.core.data.local.CalcHistoryEntity
import com.example.ui.theme.CalcKeyFunctionDark
import com.example.ui.theme.CalcKeyFunctionLight
import com.example.ui.theme.CalcKeyNumericDark
import com.example.ui.theme.CalcKeyNumericLight
import com.example.ui.theme.CalcKeyOperatorDark
import com.example.ui.theme.CalcKeyOperatorLight
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorScreen(
    viewModel: CalculatorViewModel,
    canUseBiometric: Boolean,
    onBiometricUnlockRequested: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val securityState by viewModel.securityState.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val isLight = securityState.themeMode == ThemeMode.LIGHT

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.weight(1f)
                    ) {
                        SegmentedButton(
                            selected = uiState.activeTab == CalculatorTab.CALCULATOR,
                            onClick = { viewModel.setTab(CalculatorTab.CALCULATOR) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.testTag("tab_calculator")
                        ) {
                            Text(
                                text = stringResource(R.string.calculator_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SegmentedButton(
                            selected = uiState.activeTab == CalculatorTab.CONVERTER,
                            onClick = { viewModel.setTab(CalculatorTab.CONVERTER) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.testTag("tab_converter")
                        ) {
                            Text(
                                text = stringResource(R.string.converter_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // One-time "Set PIN" option in the top corner ONLY when Primary PIN is not yet set.
                    // Permanently disappears as soon as Primary PIN is saved.
                    if (!securityState.hasPrimaryPin) {
                        FilledTonalButton(
                            onClick = { viewModel.openOneTimePinSetup() },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("set_pin_top_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.set_pin_cta),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier.testTag("history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = stringResource(R.string.cd_history),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("calculator_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            if (securityState.biometricEnabled && canUseBiometric) {
                                DropdownMenuItem(
                                    text = { Text("Biometric Unlock") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onBiometricUnlockRequested()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (uiState.showScientific) "Compact Keypad"
                                        else "Scientific Keypad"
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Science, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.toggleScientific()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (uiState.activeTab) {
                    CalculatorTab.CALCULATOR -> CalculatorBody(
                        uiState = uiState,
                        isLight = isLight,
                        viewModel = viewModel,
                        onOpenHistory = { showHistorySheet = true },
                        modifier = Modifier.weight(1f)
                    )
                    CalculatorTab.CONVERTER -> UnitConverterBody(
                        uiState = uiState,
                        viewModel = viewModel,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            HistorySheetContent(
                history = history,
                onSelect = { entry ->
                    viewModel.useHistoryEntry(entry)
                    showHistorySheet = false
                },
                onClear = { viewModel.clearHistory() }
            )
        }
    }

    if (uiState.showFirstPinDialog) {
        CreateFirstPinDialog(
            onDismiss = { viewModel.dismissFirstPinDialog() },
            onSave = { pin, confirm -> viewModel.createFirstPrimaryPin(pin, confirm) }
        )
    }
}

@Composable
private fun CalculatorBody(
    uiState: CalculatorUiState,
    isLight: Boolean,
    viewModel: CalculatorViewModel,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentGlow = MaterialTheme.colorScheme.primary.copy(alpha = if (isLight) 0.08f else 0.13f)
    val numericKeyColor = if (isLight) CalcKeyNumericLight else CalcKeyNumericDark
    val functionKeyColor = if (isLight) CalcKeyFunctionLight else CalcKeyFunctionDark
    val operatorKeyColor = if (isLight) CalcKeyOperatorLight else CalcKeyOperatorDark

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(accentGlow, Color.Transparent),
                                center = Offset(size.width * 0.88f, size.height * 0.82f),
                                radius = size.maxDimension * 0.72f
                            )
                        )
                    }
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.TopStart),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clickable { viewModel.toggleAngleMode() }
                            .testTag("angle_mode_toggle")
                    ) {
                        Text(
                            text = if (uiState.useDegrees) "DEG" else "RAD",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clickable { viewModel.toggleScientific() }
                            .testTag("sci_toggle_chip")
                    ) {
                        Text(
                            text = if (uiState.showScientific) "SCI" else "BASIC",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = uiState.expression.ifEmpty { "0" },
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = if (uiState.expression.length > 14) 30.sp else 44.sp,
                        lineHeight = if (uiState.expression.length > 14) 36.sp else 50.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("calculator_display")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = uiState.errorText ?: uiState.preview,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 20.sp,
                        color = if (uiState.errorText != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .height(26.dp)
                            .testTag("calculator_preview")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        AnimatedVisibility(visible = uiState.showScientific) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SciKey("sin", Modifier.weight(1f)) { viewModel.appendToken("sin(") }
                    SciKey("cos", Modifier.weight(1f)) { viewModel.appendToken("cos(") }
                    SciKey("tan", Modifier.weight(1f)) { viewModel.appendToken("tan(") }
                    SciKey("ln", Modifier.weight(1f)) { viewModel.appendToken("ln(") }
                    SciKey("log", Modifier.weight(1f)) { viewModel.appendToken("log(") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SciKey("√", Modifier.weight(1f)) { viewModel.appendToken("√(") }
                    SciKey("π", Modifier.weight(1f)) { viewModel.appendToken("π") }
                    SciKey("e", Modifier.weight(1f)) { viewModel.appendToken("e") }
                    SciKey("^", Modifier.weight(1f)) { viewModel.appendToken("^") }
                    SciKey("!", Modifier.weight(1f)) { viewModel.appendToken("!") }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                CalcKey("AC", functionKeyColor, MaterialTheme.colorScheme.secondary, "key_ac", Modifier.weight(1f)) { viewModel.clearAll() }
                CalcKey("(", functionKeyColor, MaterialTheme.colorScheme.onSurface, "key_lparen", Modifier.weight(1f)) { viewModel.appendToken("(") }
                CalcKey(")", functionKeyColor, MaterialTheme.colorScheme.onSurface, "key_rparen", Modifier.weight(1f)) { viewModel.appendToken(")") }
                CalcKey("÷", operatorKeyColor, MaterialTheme.colorScheme.primary, "key_div", Modifier.weight(1f)) { viewModel.appendToken("÷") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                CalcKey("7", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_7", Modifier.weight(1f)) { viewModel.appendToken("7") }
                CalcKey("8", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_8", Modifier.weight(1f)) { viewModel.appendToken("8") }
                CalcKey("9", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_9", Modifier.weight(1f)) { viewModel.appendToken("9") }
                CalcKey("×", operatorKeyColor, MaterialTheme.colorScheme.primary, "key_mul", Modifier.weight(1f)) { viewModel.appendToken("×") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                CalcKey("4", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_4", Modifier.weight(1f)) { viewModel.appendToken("4") }
                CalcKey("5", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_5", Modifier.weight(1f)) { viewModel.appendToken("5") }
                CalcKey("6", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_6", Modifier.weight(1f)) { viewModel.appendToken("6") }
                CalcKey("−", operatorKeyColor, MaterialTheme.colorScheme.primary, "key_sub", Modifier.weight(1f)) { viewModel.appendToken("−") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                CalcKey("1", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_1", Modifier.weight(1f)) { viewModel.appendToken("1") }
                CalcKey("2", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_2", Modifier.weight(1f)) { viewModel.appendToken("2") }
                CalcKey("3", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_3", Modifier.weight(1f)) { viewModel.appendToken("3") }
                CalcKey("+", operatorKeyColor, MaterialTheme.colorScheme.primary, "key_add", Modifier.weight(1f)) { viewModel.appendToken("+") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                CalcKey("%", functionKeyColor, MaterialTheme.colorScheme.onSurface, "key_pct", Modifier.weight(1f)) { viewModel.appendToken("%") }
                CalcKey("0", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_0", Modifier.weight(1f)) { viewModel.appendToken("0") }
                CalcKey(".", numericKeyColor, MaterialTheme.colorScheme.onBackground, "key_dot", Modifier.weight(1f)) { viewModel.appendToken(".") }
                BackspaceKey(
                    bgColor = functionKeyColor,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.backspace() }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenHistory,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("quick_history_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = stringResource(R.string.cd_history),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("History", maxLines = 1)
                }
                CalcKey(
                    label = "=",
                    bgColor = MaterialTheme.colorScheme.primary,
                    textColor = MaterialTheme.colorScheme.onPrimary,
                    tag = "key_equals",
                    modifier = Modifier.weight(1.4f),
                    heightDp = 54,
                    onClick = { viewModel.onEqualsPressed() }
                )
            }
        }
    }
}

@Composable
private fun SciKey(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val view = LocalView.current
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
            .testTag("sci_$label"),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CalcKey(
    label: String,
    bgColor: Color,
    textColor: Color,
    tag: String,
    modifier: Modifier = Modifier,
    heightDp: Int = 58,
    onClick: () -> Unit
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "key_scale"
    )
    Surface(
        modifier = modifier
            .height(heightDp.dp)
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onClick()
                }
            )
            .testTag(tag),
        color = bgColor,
        shape = RoundedCornerShape(18.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFamily,
                fontSize = if (label.length == 1) 24.sp else 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        }
    }
}

@Composable
private fun BackspaceKey(
    bgColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val view = LocalView.current
    Surface(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
            .testTag("key_backspace"),
        color = bgColor,
        shape = RoundedCornerShape(18.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = stringResource(R.string.cd_backspace),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun UnitConverterBody(
    uiState: CalculatorUiState,
    viewModel: CalculatorViewModel,
    modifier: Modifier = Modifier
) {
    val options = UnitConverter.unitsByCategory.getValue(uiState.unitCategory)
    val converted = viewModel.getConvertedOutput()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(UnitCategory.entries) { category ->
                FilterChip(
                    selected = uiState.unitCategory == category,
                    onClick = { viewModel.selectUnitCategory(category) },
                    label = { Text(category.label) },
                    modifier = Modifier.testTag("unit_cat_${category.name.lowercase()}")
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "From (${uiState.fromUnit.label})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = uiState.converterInput,
                    onValueChange = { viewModel.updateConverterInput(it) },
                    singleLine = true,
                    suffix = { Text(uiState.fromUnit.symbol, fontFamily = JetBrainsMonoFamily) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("converter_input")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(options) { opt ->
                        FilterChip(
                            selected = uiState.fromUnit.id == opt.id,
                            onClick = { viewModel.selectFromUnit(opt) },
                            label = { Text(opt.symbol) }
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .size(48.dp)
                    .clickable { viewModel.swapUnits() }
                    .testTag("swap_units_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.SwapVert,
                        contentDescription = "Swap units",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "To (${uiState.toUnit.label})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$converted ${uiState.toUnit.symbol}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("converter_output")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(options) { opt ->
                        FilterChip(
                            selected = uiState.toUnit.id == opt.id,
                            onClick = { viewModel.selectToUnit(opt) },
                            label = { Text(opt.symbol) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySheetContent(
    history: List<CalcHistoryEntity>,
    onSelect: (CalcHistoryEntity) -> Unit,
    onClear: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.history_title),
                style = MaterialTheme.typography.headlineSmall
            )
            if (history.isNotEmpty()) {
                TextButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("clear_history_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear")
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Calculate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No calculations yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(history, key = { it.id }) { entry ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(entry) }
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = entry.expression,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "= ${entry.result}",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun CreateFirstPinDialog(
    onDismiss: () -> Unit,
    onSave: (String, String) -> String?
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
        title = { Text(stringResource(R.string.first_pin_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Set your personal 4–12 digit PIN once. After saving, this setup button disappears permanently. Enter your PIN and press '=' anytime to open your vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(12); error = null },
                    label = { Text("New Primary PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("first_pin_input")
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it.filter(Char::isDigit).take(12); error = null },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("first_pin_confirm_input")
                )
                if (error != null) {
                    Text(
                        text = error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { error = onSave(pin, confirm) },
                modifier = Modifier.testTag("save_first_pin_button")
            ) {
                Text("Save & Open Vault")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
