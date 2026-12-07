package app.fen.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.fen.data.Category
import app.fen.data.CategoryStyle
import app.fen.data.Snapshot
import app.fen.data.Tx
import app.fen.data.TxType
import app.fen.data.query.Sort
import app.fen.data.query.TxFilter
import app.fen.data.query.query
import app.fen.ui.components.CircleAction
import app.fen.ui.components.DayHeader
import app.fen.ui.components.EmptyState
import app.fen.ui.components.FenCard
import app.fen.ui.components.FenChip
import app.fen.ui.components.FenConfirmDialog
import app.fen.ui.components.RowDivider
import app.fen.ui.components.SearchField
import app.fen.ui.components.SectionLabel
import app.fen.ui.components.TransactionRow
import app.fen.ui.icons.categoryIcon
import app.fen.ui.theme.Fen
import app.fen.ui.theme.FenRadius as Radius
import app.fen.ui.theme.FenSpacing
import app.fen.ui.theme.money
import app.fen.util.formatMoney
import app.fen.util.label
import app.fen.util.timeLabel
import app.fen.ui.icons.FenIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private enum class TypeFilter(val label: String) {
    ALL("全部"), EXPENSE("支出"), INCOME("收入")
}

private enum class TimeFilter(val label: String) {
    ALL("全部时间"), THIS_MONTH("本月"), LAST_30("近 30 天")
}

private enum class AmountFilter(val label: String) {
    ANY("不限"), LT100("100 以下"), M100_500("100–500"), GT500("500 以上")
}

private enum class SortFilter(val label: String) {
    TIME("时间"), AMOUNT("金额")
}

private enum class FilterKind { TIME, AMOUNT, SORT }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    snapshot: Snapshot,
    history: List<String>,
    onSaveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit,
    onEdit: (Tx) -> Unit,
    onDelete: (Tx) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var typeFilter by rememberSaveable { mutableStateOf(TypeFilter.ALL) }
    var timeFilter by rememberSaveable { mutableStateOf(TimeFilter.ALL) }
    var amountFilter by rememberSaveable { mutableStateOf(AmountFilter.ANY) }
    var sortFilter by rememberSaveable { mutableStateOf(SortFilter.TIME) }
    var openFilter by rememberSaveable { mutableStateOf<FilterKind?>(null) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingDelete = remember(snapshot.transactions, pendingDeleteId) {
        pendingDeleteId?.let { id -> snapshot.transactions.firstOrNull { it.id == id } }
    }

    val categories = remember(snapshot.categories) { snapshot.categories.associateBy { it.id } }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val latestQuery by rememberUpdatedState(query)

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    // 关键字清空时回到初始状态（类型/时间/金额/排序全部复位）
    LaunchedEffect(query) {
        if (query.isBlank()) {
            typeFilter = TypeFilter.ALL
            timeFilter = TimeFilter.ALL
            amountFilter = AmountFilter.ANY
            sortFilter = SortFilter.TIME
        }
    }

    // 离开搜索页时把最后一次输入记入历史
    DisposableEffect(Unit) {
        onDispose {
            if (latestQuery.isNotBlank()) onSaveHistory(latestQuery)
        }
    }

    val resultsState = remember { mutableStateOf<List<Tx>>(emptyList()) }
    val results = resultsState.value
    LaunchedEffect(
        snapshot.transactions,
        categories,
        query,
        typeFilter,
        timeFilter,
        amountFilter,
        sortFilter,
    ) {
        if (query.isNotBlank()) delay(120)
        val now = System.currentTimeMillis()
        val startOfMonth = YearMonth.now().atDay(1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val filter = TxFilter(
            fromMillis = when (timeFilter) {
                TimeFilter.ALL -> null
                TimeFilter.THIS_MONTH -> startOfMonth
                TimeFilter.LAST_30 -> now - 30L * 24 * 60 * 60 * 1000
            },
            type = when (typeFilter) {
                TypeFilter.ALL -> null
                TypeFilter.EXPENSE -> TxType.EXPENSE
                TypeFilter.INCOME -> TxType.INCOME
            },
            keyword = query,
            minMinor = when (amountFilter) {
                AmountFilter.ANY -> null
                AmountFilter.LT100 -> null
                AmountFilter.M100_500 -> 10_000
                AmountFilter.GT500 -> 50_001
            },
            maxMinor = when (amountFilter) {
                AmountFilter.ANY -> null
                AmountFilter.LT100 -> 9_999
                AmountFilter.M100_500 -> 50_000
                AmountFilter.GT500 -> null
            },
        )

        resultsState.value = withContext(Dispatchers.Default) {
            snapshot.transactions.query(
                filter = filter,
                categories = categories,
                sort = if (sortFilter == SortFilter.AMOUNT) Sort.AMOUNT_DESC else Sort.TIME_DESC,
            )
        }
    }

    val expense = results.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
    val income = results.filter { it.type == TxType.INCOME }.sumOf { it.amount }
    val showSuggestions = query.isBlank()

    fun applyKeyword(text: String) {
        query = text
        onSaveHistory(text)
        focusManager.clearFocus()
        keyboard?.hide()
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = FenSpacing.screenH, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleAction(
                icon = FenIcons.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                tint = Fen.colors.ink,
            )
            Spacer(Modifier.width(10.dp))
            SearchField(
                value = query,
                onValueChange = { query = it },
                focusRequester = focusRequester,
                imeAction = ImeAction.Search,
                onSearch = {
                    if (query.isNotBlank()) onSaveHistory(query.trim())
                    focusManager.clearFocus()
                    keyboard?.hide()
                },
                modifier = Modifier.weight(1f),
                placeholder = "输入关键词",
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FenSpacing.screenH),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TypeFilter.entries.forEach { filter ->
                FenChip(
                    label = filter.label,
                    selected = typeFilter == filter,
                    onClick = { typeFilter = filter },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FenSpacing.screenH)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                icon = FenIcons.CalendarToday,
                label = "时间",
                value = timeFilter.label,
                active = timeFilter != TimeFilter.ALL,
                expanded = openFilter == FilterKind.TIME,
                onClick = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    openFilter = if (openFilter == FilterKind.TIME) null else FilterKind.TIME
                },
            )
            FilterChip(
                icon = FenIcons.Payments,
                label = "金额",
                value = amountFilter.label,
                active = amountFilter != AmountFilter.ANY,
                expanded = openFilter == FilterKind.AMOUNT,
                onClick = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    openFilter = if (openFilter == FilterKind.AMOUNT) null else FilterKind.AMOUNT
                },
            )
            FilterChip(
                icon = FenIcons.Sort,
                label = "排序",
                value = sortFilter.label,
                active = sortFilter != SortFilter.TIME,
                expanded = openFilter == FilterKind.SORT,
                onClick = {
                    focusManager.clearFocus()
                    keyboard?.hide()
                    openFilter = if (openFilter == FilterKind.SORT) null else FilterKind.SORT
                },
            )
        }

        AnimatedVisibility(visible = openFilter != null) {
            val kind = openFilter
            if (kind != null) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = FenSpacing.screenH, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (kind) {
                        FilterKind.TIME -> TimeFilter.entries.forEach { option ->
                            FenChip(
                                label = option.label,
                                selected = timeFilter == option,
                                onClick = {
                                    timeFilter = option
                                    openFilter = null
                                },
                            )
                        }
                        FilterKind.AMOUNT -> AmountFilter.entries.forEach { option ->
                            FenChip(
                                label = option.label,
                                selected = amountFilter == option,
                                onClick = {
                                    amountFilter = option
                                    openFilter = null
                                },
                            )
                        }
                        FilterKind.SORT -> SortFilter.entries.forEach { option ->
                            FenChip(
                                label = option.label,
                                selected = sortFilter == option,
                                onClick = {
                                    sortFilter = option
                                    openFilter = null
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (!showSuggestions) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "共 ${results.size} 笔",
                    style = MaterialTheme.typography.labelMedium,
                    color = Fen.colors.inkSoft,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "支出 ${formatMoney(expense)}",
                    style = MaterialTheme.typography.labelMedium.money(),
                    color = Fen.colors.expense,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "收入 ${formatMoney(income)}",
                    style = MaterialTheme.typography.labelMedium.money(),
                    color = Fen.colors.income,
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        if (showSuggestions) {
            SuggestionSection(
                snapshot = snapshot,
                history = history,
                onPick = { applyKeyword(it) },
                onClearHistory = onClearHistory,
            )
        } else if (results.isEmpty()) {
            EmptyState(
                title = "没有找到相关记录",
                subtitle = "换个关键词或放宽筛选条件试试",
                actionLabel = "清除筛选",
                onAction = {
                    query = ""
                    typeFilter = TypeFilter.ALL
                    timeFilter = TimeFilter.ALL
                    amountFilter = AmountFilter.ANY
                    sortFilter = SortFilter.TIME
                    openFilter = null
                    focusManager.clearFocus()
                    keyboard?.hide()
                },
            )
        } else if (sortFilter == SortFilter.AMOUNT) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = FenSpacing.screenH,
                    end = FenSpacing.screenH,
                    bottom = FenSpacing.screenBottom,
                ),
            ) {
                item { SectionLabel("按金额排序", modifier = Modifier.padding(bottom = 6.dp)) }
                items(count = results.size, key = { results[it].id }) { index ->
                    val tx = results[index]
                    val category = tx.categoryId?.let { categories[it] }
                    TransactionRow(
                        categoryName = category?.name ?: "未分类",
                        subtitle = tx.occurredAt.toDate().label() + " " + tx.occurredAt.timeLabel(),
                        icon = categoryIcon(category?.icon),
                        tint = Color(category?.color ?: CategoryStyle.neutral),
                        type = tx.type,
                        amount = tx.amount,
                        onClick = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onEdit(tx)
                        },
                        onLongClick = { pendingDeleteId = tx.id },
                    )
                }
            }
        } else {
            val groups = results.groupBy { it.occurredAt.toDate() }
                .toSortedMap(compareByDescending { it })
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = FenSpacing.screenH,
                    end = FenSpacing.screenH,
                    bottom = FenSpacing.screenBottom,
                ),
            ) {
                groups.forEach { (date, items) ->
                    item(key = "day-$date") {
                        DayHeader(
                            date = date,
                            expense = items.filter { it.type == TxType.EXPENSE }.sumOf { it.amount },
                            income = items.filter { it.type == TxType.INCOME }.sumOf { it.amount },
                        )
                    }
                    item(key = "card-$date") {
                        FenCard {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                items.forEachIndexed { index, tx ->
                                    val category = tx.categoryId?.let { categories[it] }
                                    TransactionRow(
                                        categoryName = category?.name ?: "未分类",
                                        subtitle = tx.note.ifBlank { tx.occurredAt.timeLabel() },
                                        icon = categoryIcon(category?.icon),
                                        tint = Color(category?.color ?: CategoryStyle.neutral),
                                        type = tx.type,
                                        amount = tx.amount,
                                        onClick = { onEdit(tx) },
                                        onLongClick = { pendingDeleteId = tx.id },
                                    )
                                    if (index != items.lastIndex) RowDivider(startInset = 70.dp)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    pendingDelete?.let { tx ->
        FenConfirmDialog(
            icon = FenIcons.Delete,
            iconTint = Fen.colors.expense,
            title = "删除这笔记录？",
            message = "删除后无法恢复。",
            confirmText = "删除",
            destructive = true,
            onConfirm = {
                onDelete(tx)
                pendingDeleteId = null
            },
            onDismiss = { pendingDeleteId = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionSection(
    snapshot: Snapshot,
    history: List<String>,
    onPick: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    val top = remember(snapshot.transactions, snapshot.categories) {
        val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        snapshot.transactions
            .filter { it.categoryId != null && it.occurredAt >= cutoff }
            .groupBy { it.categoryId!! }
            .entries
            .sortedByDescending { it.value.size }
            .take(8)
            .mapNotNull { entry -> snapshot.categories.firstOrNull { it.id == entry.key } }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        if (history.isNotEmpty()) {
            SectionLabel(
                text = "搜索历史",
                modifier = Modifier.padding(bottom = 10.dp),
                trailing = {
                    Text(
                        text = "清空",
                        style = MaterialTheme.typography.labelMedium,
                        color = Fen.colors.inkSoft,
                        modifier = Modifier.clickable(onClick = onClearHistory),
                    )
                },
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                history.forEach { keyword ->
                    FenChip(
                        label = keyword,
                        selected = false,
                        onClick = { onPick(keyword) },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        SectionLabel("搜索建议", modifier = Modifier.padding(bottom = 10.dp))
        if (top.isEmpty()) {
            Text(
                "记几笔账之后，这里会出现常用分类",
                style = MaterialTheme.typography.bodyMedium,
                color = Fen.colors.inkSoft,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                top.forEach { category ->
                    Surface(
                        onClick = { onPick(category.name) },
                        shape = RoundedCornerShape(Radius.chip),
                        color = Fen.colors.surface,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = categoryIcon(category.icon),
                                contentDescription = null,
                                tint = Color(category.color),
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(category.name, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "支持搜索备注、分类名称和金额",
            style = MaterialTheme.typography.labelMedium,
            color = Fen.colors.inkFaint,
        )
    }
}




@Composable
private fun FilterChip(
    icon: ImageVector,
    label: String,
    value: String,
    active: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(Radius.chip),
        color = if (expanded || active) Fen.colors.surfaceMuted else Fen.colors.surface,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (active || expanded) Fen.colors.inkSoft else Fen.colors.inkFaint,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = Fen.colors.inkFaint,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active || expanded) Fen.colors.ink else Fen.colors.inkSoft,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    FenIcons.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Fen.colors.inkFaint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}


private fun Long.toDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

