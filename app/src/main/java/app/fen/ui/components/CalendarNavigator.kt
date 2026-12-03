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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import app.fen.ui.theme.FenRadius
import app.fen.util.label
import java.time.YearMonth

private const val MIN_YEAR = 1900
private const val GRID_COLUMNS = 4

/**
 * 统一的日历导航：日 → 月网格 → 年列表，逐层进入。
 *
 * 全组件没有任何箭头，层级只靠点标题切换：
 * - 日：标题「2026年11月 ⌄」，点开 12 个月网格
 * - 月：标题「2026年 ⌄」，点开到年列表
 * - 年：可滑动的年列表，直接滑到任意年份，点选后回到月网格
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
    resetKey: Any? = null,
    content: @Composable () -> Unit,
) {
    var level by remember { mutableStateOf(CalendarLevel.Days) }
    var panelYear by remember { mutableStateOf(month.year) }

    LaunchedEffect(month, resetKey) { level = CalendarLevel.Days }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (level) {
            CalendarLevel.Days -> LevelChip(
                text = month.label(),
                switchDesc = "选择月份",
                onClick = {
                    panelYear = month.year
                    level = CalendarLevel.Months
                },
            )
            CalendarLevel.Months -> LevelChip(
                text = "${panelYear}年",
                switchDesc = "选择年份",
                onClick = { level = CalendarLevel.Years },
            )
            CalendarLevel.Years -> Text(
                text = "选择年份",
                style = MaterialTheme.typography.titleMedium,
                color = Fen.colors.inkSoft,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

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
                    selectedYear = panelYear,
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
private fun LevelChip(text: String, switchDesc: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(FenRadius.field))
            .background(Fen.colors.surfaceMuted)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            color = Fen.colors.ink,
        )
        Spacer(Modifier.width(3.dp))
        Icon(
            imageVector = Icons.Rounded.ExpandMore,
            contentDescription = switchDesc,
            tint = Fen.colors.inkSoft,
            modifier = Modifier.size(18.dp),
        )
    }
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
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLUMNS),
        modifier = Modifier.fillMaxWidth().height(140.dp),
        userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(12) { index ->
            val monthValue = index + 1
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

@Composable
private fun YearGrid(
    selectedYear: Int,
    minMonth: YearMonth?,
    maxMonth: YearMonth?,
    onPick: (Int) -> Unit,
) {
    val maxYear = maxMonth?.year ?: (YearMonth.now().year + 50)
    val minYear = minMonth?.year ?: MIN_YEAR
    val years = (minYear..maxYear).toList()
    val nowYear = YearMonth.now().year
    val state = rememberLazyGridState()
    val rows = (years.size + GRID_COLUMNS - 1) / GRID_COLUMNS
    val gridHeight = (minOf(rows, 6) * 48 - 4).dp

    LaunchedEffect(Unit) {
        val row = (selectedYear - minYear).coerceAtLeast(0) / GRID_COLUMNS
        state.scrollToItem(((row - 1).coerceAtLeast(0)) * GRID_COLUMNS)
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLUMNS),
        state = state,
        modifier = Modifier.fillMaxWidth().height(gridHeight),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(years) { year ->
            GridCell(
                label = "$year",
                selected = year == selectedYear,
                emphasized = year == nowYear,
                enabled = true,
                onClick = { onPick(year) },
            )
        }
    }
}

private fun inBounds(target: YearMonth, minMonth: YearMonth?, maxMonth: YearMonth?): Boolean =
    (minMonth == null || target >= minMonth) && (maxMonth == null || target <= maxMonth)

@Composable
private fun GridCell(
    label: String,
    selected: Boolean,
    emphasized: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(FenRadius.chip))
            .background(if (selected) Fen.colors.ink else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected || emphasized) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                selected -> Fen.colors.onInk
                !enabled -> Fen.colors.inkFaint
                emphasized -> Fen.colors.ink
                else -> Fen.colors.inkSoft
            },
        )
    }
}
