package app.fen.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import app.fen.data.CategoryStyle
import app.fen.data.Snapshot
import app.fen.data.Tx
import app.fen.data.TxType
import app.fen.data.groupByDay
import app.fen.data.inMonth
import app.fen.data.totals
import app.fen.ui.components.AmountText
import app.fen.ui.components.CircleAction
import app.fen.ui.components.EmptyState
import app.fen.ui.components.FenCard
import app.fen.ui.components.DayHeader
import app.fen.ui.components.FenConfirmDialog
import app.fen.ui.components.MonthBar
import app.fen.ui.components.PageHeader
import app.fen.ui.components.RowDivider
import app.fen.ui.components.SectionLabel
import app.fen.ui.components.TransactionRow
import app.fen.ui.icons.categoryIcon
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenRadius
import app.fen.ui.theme.FenSpacing
import app.fen.ui.theme.money
import app.fen.util.formatMoney
import app.fen.util.label
import app.fen.util.timeLabel
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun BillsScreen(
    snapshot: Snapshot,
    month: YearMonth,
    onShiftMonth: (Long) -> Unit,
    onToday: () -> Unit,
    onDelete: (Tx) -> Unit,
    onEdit: (Tx) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onAdd: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<Tx?>(null) }

    val categories = remember(snapshot.categories) { snapshot.categories.associateBy { it.id } }

    val monthTxs = remember(snapshot.transactions, month) { snapshot.transactions.inMonth(month) }
    val totals = remember(monthTxs) { monthTxs.totals() }
    val groups = remember(monthTxs) { monthTxs.groupByDay() }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            title = "明细",
            modifier = Modifier.padding(horizontal = FenSpacing.screenH),
            actions = {
                CircleAction(
                    icon = Icons.Outlined.Search,
                    contentDescription = "搜索",
                    onClick = onOpenSearch,
                    tint = Fen.colors.ink,
                )
                CircleAction(
                    icon = Icons.Outlined.Settings,
                    contentDescription = "设置",
                    onClick = onOpenSettings,
                    tint = Fen.colors.ink,
                )
            },
        )

        Spacer(Modifier.height(4.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = FenSpacing.screenH,
                end = FenSpacing.screenH,
                bottom = FenSpacing.screenBottomWithBar,
            ),
        ) {
            item {
                MonthBar(
                    label = month.label(),
                    onPrev = { onShiftMonth(-1) },
                    onNext = { onShiftMonth(1) },
                    trailing = {
                        if (month != YearMonth.now()) {
                            Box(
                                Modifier
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(FenRadius.chip))
                                    .background(Fen.colors.surface)
                                    .clickable(onClick = onToday)
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "今天",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Fen.colors.inkSoft,
                                )
                            }
                        }
                    },
                )
                Spacer(Modifier.height(14.dp))
                SummaryPager(totals.expense, totals.income)
                Spacer(Modifier.height(22.dp))
                SectionLabel(
                    text = "明细",
                    trailing = {
                        Text(
                            text = "${monthTxs.size} 笔",
                            style = MaterialTheme.typography.labelMedium,
                            color = Fen.colors.inkSoft,
                        )
                    },
                )
                Spacer(Modifier.height(8.dp))
            }

            if (groups.isEmpty()) {
                item {
                    EmptyState(
                        title = "这个月还没有记录",
                        subtitle = "记下第一笔，之后这里会按天汇总",
                        actionLabel = "记一笔",
                        onAction = onAdd,
                    )
                }
            }

            groups.forEach { group ->
                item(key = "day-${group.date}") {
                    DayHeader(group.date, group.totals.expense, group.totals.income)
                }
                item(key = "card-${group.date}") {
                    FenCard {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            group.items.forEachIndexed { index, tx ->
                                val category = tx.categoryId?.let { categories[it] }
                                TransactionRow(
                                    categoryName = category?.name ?: "未分类",
                                    subtitle = tx.note.ifBlank { tx.occurredAt.timeLabel() },
                                    icon = categoryIcon(category?.icon),
                                    tint = Color(category?.color ?: CategoryStyle.neutral),
                                    type = tx.type,
                                    amount = tx.amount,
                                    onClick = { onEdit(tx) },
                                    onLongClick = { pendingDelete = tx },
                                )
                                if (index != group.items.lastIndex) {
                                    RowDivider(startInset = 70.dp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    pendingDelete?.let { tx ->
        FenConfirmDialog(
            icon = Icons.Outlined.Delete,
            iconTint = Fen.colors.expense,
            title = "删除这笔记录？",
            message = "删除后无法恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                onDelete(tx)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun SummaryPager(expense: Long, income: Long) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            SummaryCard(page = page, expense = expense, income = income)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { index ->
                Box(
                    Modifier
                        .size(if (pagerState.currentPage == index) 7.dp else 5.dp)
                        .clip(CircleShape)
                        .background(
                            if (pagerState.currentPage == index) Fen.colors.ink else Fen.colors.inkFaint
                        )
                )
            }
        }
    }
}

@Composable
private fun SummaryCard(page: Int, expense: Long, income: Long) {
    val net = income - expense
    val (label, value) = when (page) {
        0 -> "本月支出" to expense
        1 -> "本月收入" to income
        else -> "本月结余" to net
    }
    FenCard(
        radius = FenRadius.card,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = Fen.colors.inkSoft,
        )
        Spacer(Modifier.height(2.dp))
        AmountText(
            amount = value,
            style = MaterialTheme.typography.displayLarge,
            color = Fen.colors.ink,
            prefix = "¥",
        )
        Spacer(Modifier.height(10.dp))
        when (page) {
            0 -> MetricRow(listOf("收入" to income, "结余" to net))
            1 -> MetricRow(listOf("支出" to expense, "结余" to net))
            else -> MetricRow(listOf("支出" to expense, "收入" to income))
        }
    }
}

@Composable
private fun MetricRow(items: List<Pair<String, Long>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        items.forEach { (label, value) ->
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = Fen.colors.inkSoft,
                )
                Text(
                    text = formatMoney(value),
                    style = MaterialTheme.typography.titleMedium.money(),
                    color = Fen.colors.ink,
                )
            }
        }
    }
}
