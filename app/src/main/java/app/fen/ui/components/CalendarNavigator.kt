package app.fen.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fen.ui.theme.Fen
import app.fen.util.label
import java.time.YearMonth

/**
 * 统一的日历导航：日 → 月网格 → 年网格，逐层进入/返回。
 *
 * 同一时刻只有一组箭头，箭头含义随层级变化：
 * - 日：上/下个月；点标题进入月份网格
 * - 月：上/下一年；点标题进入年份网格
 * - 年：上一个/下一个十年
 *
 * [month] 一变化（选月、快捷项等）就回到日视图。
 */
@Composable
fun CalendarNavigator(
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    maxMonth: YearMonth? = null,
    minMonth: YearMonth? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var level by remember { mutableStateOf(CalendarLevel.Days) }
    var panelYear by remember { mutableStateOf(month.year) }
    var decade by remember { mutableStateOf(month.year / 10 * 10) }

    LaunchedEffect(month) { level = CalendarLevel.Days }

    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when (level) {
                CalendarLevel.Days -> {
                    val canPrev = minMonth == null || month > minMonth
                    val canNext = maxMonth == null || month < maxMonth
                    ArrowButton(
                        forward = false,
                        desc = "上个月",
                        enabled = canPrev,
                        onClick = { onMonthChange(month.minusMonths(1)) },
                    )
                    LevelTitle(
                        text = month.label(),
                        switchDesc = "选择月份",
                        onClick = {
                            panelYear = month.year
                            level = CalendarLevel.Months
                        },
                    )
                    ArrowButton(
                        forward = true,
                        desc = "下个月",
                        enabled = canNext,
                        onClick = { onMonthChange(month.plusMonths(1)) },
                    )
                }
                CalendarLevel.Months -> {
                    val canPrev = minMonth == null || panelYear > minMonth.year
                    val canNext = maxMonth == null || panelYear < maxMonth.year
                    ArrowButton(
                        forward = false,
                        desc = "上一年",
                        enabled = canPrev,
                        onClick = { panelYear -= 1 },
                    )
                    LevelTitle(
                        text = "${panelYear}年",
                        switchDesc = "选择年份",
                        onClick = {
                            decade = panelYear / 10 * 10
                            level = CalendarLevel.Years
                        },
                    )
                    ArrowButton(
                        forward = true,
                        desc = "下一年",
                        enabled = canNext,
                        onClick = { panelYear += 1 },
                    )
                }
                CalendarLevel.Years -> {
                    val canPrev = minMonth == null || decade > minMonth.year
                    val canNext = maxMonth == null || decade + 10 <= maxMonth.year
                    ArrowButton(
                        forward = false,
                        desc = "上一个十年",
                        enabled = canPrev,
                        onClick = { decade -= 10 },
                    )
                    LevelTitle(text = "$decade–${decade + 9}", switchDesc = null, onClick = null)
                    ArrowButton(
                        forward = true,
                        desc = "下一个十年",
                        enabled = canNext,
                        onClick = { decade += 10 },
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            trailing?.invoke()
        }

        Spacer(Modifier.height(8.dp))

        AnimatedContent(
            targetState = level,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
            label = "calendar-level",
        ) { current ->
            when (current) {
                CalendarLevel.Days -> content()
                CalendarLevel.Months -> MonthGrid(
                    year = panelYear,
                    selected = month,
                    minMonth = minMonth,
                    maxMonth = maxMonth,
                    onPick = { picked ->
                        panelYear = picked.year
                        onMonthChange(picked)
                        level = CalendarLevel.Days
                    },
                )
                CalendarLevel.Years -> YearGrid(
                    decade = decade,
                    selected = panelYear,
                    minMonth = minMonth,
                    maxMonth = maxMonth,
                    onPick = { year ->
                        panelYear = year
                        level = CalendarLevel.Months
                    },
                )
            }
        }
    }
}

private enum class CalendarLevel { Days, Months, Years }

@Composable
private fun LevelTitle(text: String, switchDesc: String?, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            color = Fen.colors.ink,
        )
        if (switchDesc != null) {
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = switchDesc,
                tint = Fen.colors.inkSoft,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ArrowButton(forward: Boolean, desc: String, enabled: Boolean, onClick: () -> Unit) {
    CircleAction(
        icon = if (forward) {
            Icons.AutoMirrored.Rounded.KeyboardArrowRight
        } else {
            Icons.AutoMirrored.Rounded.KeyboardArrowLeft
        },
        contentDescription = desc,
        onClick = { if (enabled) onClick() },
        tint = if (enabled) Fen.colors.inkSoft else Fen.colors.inkFaint,
    )
}

@Composable
private fun MonthGrid(
    year: Int,
    selected: YearMonth,
    minMonth: YearMonth?,
    maxMonth: YearMonth?,
    onPick: (YearMonth) -> Unit,
) {
    val now = YearMonth.now()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(4) { col ->
                    val monthValue = row * 4 + col + 1
                    val target = YearMonth.of(year, monthValue)
                    GridCell(
                        label = "${monthValue}月",
                        selected = target == selected,
                        emphasized = target == now,
                        enabled = inBounds(target, minMonth, maxMonth),
                        onClick = { onPick(target) },
                    )
                }
            }
        }
    }
}

@Composable
private fun YearGrid(
    decade: Int,
    selected: Int,
    minMonth: YearMonth?,
    maxMonth: YearMonth?,
    onPick: (Int) -> Unit,
) {
    val nowYear = YearMonth.now().year
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(4) { col ->
                    val index = row * 4 + col
                    if (index < 10) {
                        val year = decade + index
                        GridCell(
                            label = "$year",
                            selected = year == selected,
                            emphasized = year == nowYear,
                            enabled = (minMonth == null || year >= minMonth.year) &&
                                (maxMonth == null || year <= maxMonth.year),
                            onClick = { onPick(year) },
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun inBounds(target: YearMonth, minMonth: YearMonth?, maxMonth: YearMonth?): Boolean =
    (minMonth == null || target >= minMonth) && (maxMonth == null || target <= maxMonth)

@Composable
private fun RowScope.GridCell(
    label: String,
    selected: Boolean,
    emphasized: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(Modifier.weight(1f).height(46.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .width(66.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) Fen.colors.ink else Color.Transparent)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected || emphasized) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    selected -> if (Fen.colors.isDark) Color(0xFF15171B) else Color.White
                    !enabled -> Fen.colors.inkFaint
                    emphasized -> Fen.colors.ink
                    else -> Fen.colors.inkSoft
                },
            )
        }
    }
}
