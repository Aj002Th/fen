package app.fen.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fen.ui.theme.Fen
import java.time.LocalDate
import java.time.YearMonth

/**
 * 统计范围选择：开始/结束两个字段 + 区间日历。
 *
 * 点哪个字段就改哪个日期，状态始终可见；选完开始会自动切到结束，
 * 但日历停在原地，方便就近选终点。月份导航见 [CalendarNavigator]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsRangePickerSheet(
    initialStart: LocalDate,
    initialEnd: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, LocalDate) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var start by remember { mutableStateOf(minOf(initialStart, initialEnd)) }
    var end by remember { mutableStateOf(maxOf(initialStart, initialEnd)) }
    var editingEnd by remember { mutableStateOf(true) }
    var cursorMonth by remember { mutableStateOf(YearMonth.from(maxOf(initialStart, initialEnd))) }
    var focusKey by remember { mutableStateOf(0) }
    val today = LocalDate.now()

    fun setRange(from: LocalDate, until: LocalDate) {
        val s = if (from <= until) from else until
        start = s
        end = if (from <= until) until else from
        editingEnd = false
        cursorMonth = YearMonth.from(s)
        focusKey += 1
    }

    fun applyDate(date: LocalDate) {
        if (editingEnd) {
            // 结束不能早于开始；更早的日期在日历上也不可选
            if (date < start) return
            end = date
        } else {
            // 开始晚于结束时，结束跟着后移，保持区间合法
            start = date
            if (end < start) end = start
            editingEnd = true
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Fen.colors.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Fen.colors.inkFaint) },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(
                text = "选择统计范围",
                style = MaterialTheme.typography.headlineSmall,
            )

            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(
                    label = "开始",
                    dateLabel = dateFieldLabel(start),
                    active = !editingEnd,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        editingEnd = false
                        cursorMonth = YearMonth.from(start)
                        focusKey += 1
                    },
                )
                DateField(
                    label = "结束",
                    dateLabel = dateFieldLabel(end),
                    active = editingEnd,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        editingEnd = true
                        cursorMonth = YearMonth.from(end)
                        focusKey += 1
                    },
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickRange("本月") {
                    setRange(today.withDayOfMonth(1), today)
                }
                QuickRange("上月") {
                    val last = YearMonth.from(today).minusMonths(1)
                    setRange(last.atDay(1), last.atEndOfMonth())
                }
                QuickRange("近 30 天") {
                    setRange(today.minusDays(29), today)
                }
                QuickRange("今年") {
                    setRange(LocalDate.of(today.year, 1, 1), today)
                }
                QuickRange("去年") {
                    val year = today.year - 1
                    setRange(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
                }
            }

            Spacer(Modifier.height(18.dp))

            CalendarNavigator(
                month = cursorMonth,
                onMonthChange = { cursorMonth = it },
                maxMonth = YearMonth.from(today),
                minMonth = if (editingEnd) YearMonth.from(start) else null,
                resetKey = focusKey,
            ) {
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEach { day ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    text = day,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Fen.colors.inkSoft,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    RangeCalendarGrid(
                        month = cursorMonth,
                        start = start,
                        end = end,
                        minSelectable = if (editingEnd) start else null,
                        onSelect = { applyDate(it) },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Fen.colors.surfaceMuted,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "取消",
                            style = MaterialTheme.typography.titleMedium,
                            color = Fen.colors.inkSoft,
                        )
                    }
                }
                Surface(
                    onClick = { onConfirm(start, end) },
                    modifier = Modifier.weight(1.4f).height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Fen.colors.ink,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "确定",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (Fen.colors.isDark) Color(0xFF15171B) else Color.White,
                        )
                    }
                }
            }
        }
    }
}

private fun dateFieldLabel(date: LocalDate): String =
    "${date.year}年${date.monthValue}月${date.dayOfMonth}日"

@Composable
private fun DateField(
    label: String,
    dateLabel: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val activeText = if (Fen.colors.isDark) Color(0xFF15171B) else Color.White
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) Fen.colors.ink else Fen.colors.surfaceMuted)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) activeText.copy(alpha = 0.65f) else Fen.colors.inkSoft,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = dateLabel,
            style = MaterialTheme.typography.titleMedium,
            color = if (active) activeText else Fen.colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 12.sp,
                maxFontSize = MaterialTheme.typography.titleMedium.fontSize,
            ),
        )
    }
}

@Composable
private fun QuickRange(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Fen.colors.surfaceMuted,
        modifier = Modifier.height(34.dp),
    ) {
        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = Fen.colors.inkSoft,
            )
        }
    }
}

@Composable
private fun RangeCalendarGrid(
    month: YearMonth,
    start: LocalDate,
    end: LocalDate,
    minSelectable: LocalDate?,
    onSelect: (LocalDate) -> Unit,
) {
    val firstDay = month.atDay(1)
    val leading = (firstDay.dayOfWeek.value + 6) % 7
    val days = month.lengthOfMonth()
    val rows = (leading + days + 6) / 7
    val today = LocalDate.now()
    val activeText = if (Fen.colors.isDark) Color(0xFF15171B) else Color.White

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(rows) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { col ->
                    val index = row * 7 + col
                    val dayNumber = index - leading + 1
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (dayNumber in 1..days) {
                            val date = month.atDay(dayNumber)
                            val disabled = date > today || (minSelectable != null && date < minSelectable)
                            val inRange = date >= start && date <= end
                            val isEdge = date == start || date == end
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            isEdge -> Fen.colors.ink
                                            inRange && !disabled -> Fen.colors.surfaceMuted
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable(enabled = !disabled) { onSelect(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$dayNumber",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isEdge || date == today) FontWeight.SemiBold else FontWeight.Normal,
                                    color = when {
                                        disabled -> Fen.colors.inkFaint
                                        isEdge -> activeText
                                        date == today -> Fen.colors.ink
                                        inRange -> Fen.colors.ink
                                        else -> Fen.colors.inkSoft
                                    },
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
