package app.fen.ui.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.fen.data.Snapshot
import app.fen.data.TxType
import app.fen.ui.components.AmountKeypad
import app.fen.ui.components.CircleAction
import app.fen.ui.components.DateTimePickerContent
import app.fen.ui.components.FenCard
import app.fen.ui.components.FenChip
import app.fen.ui.components.Segmented
import app.fen.ui.icons.FenIcons
import app.fen.ui.icons.categoryIcon
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenMotion
import app.fen.ui.theme.FenRadius
import app.fen.ui.theme.FenSpacing
import app.fen.ui.theme.money
import app.fen.ui.theme.readableOn
import app.fen.util.parseAmountToMinor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 支付完成后的悬浮记账表单。字段只保留 Fen 的核心模型：
 * 支出/收入、金额、分类、备注、时间。所有内容都由用户手动填写。
 */
@Composable
fun QuickBookkeepingOverlay(
    snapshot: Snapshot,
    sourceLabel: String,
    closeRequest: Int = 0,
    onDismiss: () -> Unit,
    onSave: (TxType, Long, String, String, Long) -> Unit,
) {
    var type by remember { mutableStateOf(TxType.EXPENSE) }
    var amountText by remember { mutableStateOf("") }
    var amountTouched by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var dateTime by remember { mutableStateOf(LocalDateTime.now()) }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var editingTime by remember { mutableStateOf(false) }
    var noteFocused by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var appeared by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        appeared = true
    }

    val categories = remember(snapshot.categories, type) {
        snapshot.categories.filter { it.type == type }.sortedBy { it.sortOrder }
    }
    val selectedCategoryId = categories.firstOrNull { it.id == categoryId }?.id
        ?: categories.firstOrNull()?.id
    val accent = if (type == TxType.EXPENSE) Fen.colors.expense else Fen.colors.income
    val amountMinor = parseAmountToMinor(amountText)
    val canSave = amountMinor > 0 && selectedCategoryId != null && !saving
    val focusManager = LocalFocusManager.current
    val view = LocalView.current

    fun clearNoteFocus() {
        if (noteFocused) noteFocused = false
        focusManager.clearFocus()
    }

    fun buzz() {
        view.performHapticFeedback(
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.view.HapticFeedbackConstants.CONFIRM
            } else {
                android.view.HapticFeedbackConstants.KEYBOARD_TAP
            }
        )
    }

    fun key(input: String) {
        if (!amountTouched) {
            amountText = ""
            amountTouched = true
        }
        when (input) {
            "." -> if (!amountText.contains(".")) {
                amountText = if (amountText.isEmpty()) "0." else "$amountText."
            }
            else -> {
                val dot = amountText.indexOf('.')
                if (dot >= 0 && amountText.length - dot > 2) return
                if (amountText.length >= 9) return
                amountText = if (amountText == "0") input else amountText + input
            }
        }
    }

    fun dismissAnimated() {
        if (closing) return
        closing = true
        scope.launch {
            delay(FenMotion.navSlideMillis.toLong())
            onDismiss()
        }
    }

    fun save() {
        if (amountMinor <= 0 || saving || closing) return
        val category = selectedCategoryId ?: return
        saving = true
        closing = true
        buzz()
        val savedType = type
        val savedAmount = amountMinor
        val savedNote = note
        val savedAt = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        scope.launch {
            delay(FenMotion.navSlideMillis.toLong())
            onSave(savedType, savedAmount, category, savedNote, savedAt)
        }
    }

    LaunchedEffect(closeRequest) {
        if (closeRequest > 0) {
            if (editingTime) {
                editingTime = false
            } else {
                dismissAnimated()
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxPanelHeight = maxHeight * 0.92f
        val scrimAlpha by animateFloatAsState(
            targetValue = if (appeared && !closing) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (closing) FenMotion.navSlideMillis else FenMotion.navFadeInMillis,
                easing = FastOutSlowInEasing,
            ),
            label = "overlayScrim",
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Fen.colors.scrim.copy(alpha = Fen.colors.scrim.alpha * scrimAlpha))
                .clickable(
                    enabled = !closing,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::dismissAnimated,
                ),
        )
        AnimatedVisibility(
            visible = appeared && !closing,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(FenMotion.navSlideMillis, easing = FastOutSlowInEasing),
            ) + fadeIn(
                animationSpec = tween(FenMotion.navFadeInMillis, easing = FastOutSlowInEasing),
            ),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(FenMotion.navSlideMillis, easing = FastOutLinearInEasing),
            ) + fadeOut(
                animationSpec = tween(FenMotion.navSlideMillis, easing = FastOutLinearInEasing),
            ),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxPanelHeight)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
            shape = RoundedCornerShape(
                topStart = FenRadius.sheet,
                topEnd = FenRadius.sheet,
            ),
            color = Fen.colors.bg,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 8.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(Fen.colors.surfaceMuted)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FenSpacing.screenH, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "记一笔",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Fen.colors.ink,
                        )
                        Text(
                            text = if (sourceLabel.isBlank()) "支付完成" else sourceLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Fen.colors.inkSoft,
                        )
                    }
                    CircleAction(
                        icon = FenIcons.Close,
                        contentDescription = "关闭",
                        onClick = ::dismissAnimated,
                        container = Fen.colors.surfaceMuted,
                        tint = Fen.colors.ink,
                    )
                }

                if (editingTime) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = FenSpacing.screenH),
                    ) {
                        DateTimePickerContent(
                            initial = dateTime,
                            onDismiss = { editingTime = false },
                            onConfirm = { picked ->
                                dateTime = picked
                                editingTime = false
                            },
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                } else {
                    Segmented(
                        options = listOf("支出", "收入"),
                        selected = if (type == TxType.EXPENSE) 0 else 1,
                        onSelect = { index ->
                            clearNoteFocus()
                            val next = if (index == 0) TxType.EXPENSE else TxType.INCOME
                            if (next != type) {
                                type = next
                                categoryId = null
                            }
                        },
                        accent = accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FenSpacing.screenH),
                    )

                    Spacer(Modifier.height(8.dp))

                    FenCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { clearNoteFocus() }
                            .padding(horizontal = FenSpacing.screenH),
                        radius = FenRadius.tile,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = "¥",
                                style = MaterialTheme.typography.headlineSmall,
                                color = accent.copy(alpha = 0.6f),
                                modifier = Modifier.padding(end = 6.dp, bottom = 8.dp),
                            )
                            Text(
                                text = amountText.ifEmpty { "0.00" },
                                style = MaterialTheme.typography.displayMedium.money(),
                                color = if (amountText.isEmpty()) {
                                    accent.copy(alpha = 0.3f)
                                } else {
                                    accent
                                },
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().height(32.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OverlayDateChip(
                                dateTime = dateTime,
                                onClick = {
                                    clearNoteFocus()
                                    editingTime = true
                                },
                            )
                            Spacer(Modifier.width(10.dp))
                            BasicTextField(
                                value = note,
                                onValueChange = { note = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = Fen.colors.ink
                                ),
                                cursorBrush = SolidColor(accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = { clearNoteFocus() }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { noteFocused = it.isFocused },
                                decorationBox = { inner ->
                                    if (note.isEmpty()) {
                                        Text(
                                            "备注（可选）",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = Fen.colors.inkFaint,
                                        )
                                    }
                                    inner()
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = FenSpacing.screenH),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (categories.isEmpty()) {
                            Text(
                                text = "还没有分类，先在 Fen 里添加一个",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Fen.colors.inkSoft,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        categories.forEach { category ->
                            val selected = category.id == selectedCategoryId
                            val color = Color(category.color)
                            FenChip(
                                label = category.name,
                                selected = selected,
                                onClick = {
                                    clearNoteFocus()
                                    categoryId = category.id
                                },
                                accent = color,
                                container = Fen.colors.surfaceMuted,
                                leadingIcon = categoryIcon(category.icon),
                                leadingTint = if (selected) readableOn(color) else color,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    if (!noteFocused) {
                        AmountKeypad(
                            onDigit = ::key,
                            onDot = { key(".") },
                            onBackspace = {
                                amountTouched = true
                                amountText = amountText.dropLast(1)
                            },
                            onRecord = {},
                            onDone = ::save,
                            canSave = canSave,
                            accent = accent,
                            showRecord = false,
                            doneLabel = "保存",
                            modifier = Modifier.padding(horizontal = FenSpacing.screenH),
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}
}

@Composable
private fun OverlayDateChip(dateTime: LocalDateTime, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(FenRadius.chipInner),
        color = Fen.colors.surfaceMuted,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                FenIcons.Schedule,
                contentDescription = null,
                tint = Fen.colors.inkSoft,
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = formatOverlayDateTime(dateTime),
                style = MaterialTheme.typography.labelMedium,
                color = Fen.colors.ink,
                fontWeight = FontWeight.Normal,
            )
        }
    }
}

private fun formatOverlayDateTime(dateTime: LocalDateTime): String {
    val time = dateTime.format(DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA))
    return if (dateTime.toLocalDate() == LocalDate.now()) {
        "今天 $time"
    } else {
        "${dateTime.monthValue}月${dateTime.dayOfMonth}日 $time"
    }
}
