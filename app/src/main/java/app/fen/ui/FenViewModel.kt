package app.fen.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fen.FenApp
import app.fen.autobook.classify.MerchantKey
import app.fen.autobook.trigger.AutoPopupSettings
import app.fen.data.FenBackupCodec
import app.fen.data.ImportBatch
import app.fen.data.Snapshot
import app.fen.data.StatsBoardConfig
import app.fen.data.StatsMode
import app.fen.data.StatsSection
import app.fen.data.Tx
import app.fen.data.TxType
import app.fen.data.sync.CloudSyncState
import app.fen.data.sync.SyncOverride
import app.fen.data.sync.WebDavConfig
import app.fen.data.exchange.CsvShare
import app.fen.data.exchange.ExportFilter
import app.fen.data.exchange.FenCsv
import app.fen.data.exchange.FenTemplate
import app.fen.data.exchange.filterForExport
import app.fen.data.exchange.FileDecode
import app.fen.data.exchange.ImportOutcome
import app.fen.data.exchange.ImportParseException
import app.fen.data.exchange.ImportPlanner
import app.fen.data.exchange.ImportSession
import app.fen.data.exchange.ImportSource
import app.fen.data.exchange.MappingTarget
import app.fen.data.exchange.TransferPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.UUID

/** 开启前检查目录的界面状态。 */
sealed interface CloudProbe {
    data object Idle : CloudProbe
    data object Checking : CloudProbe
    data class Ready(
        val hasRemote: Boolean,
        /** 刚刚由用户点「创建目录」建出来，界面给一个明确的成功反馈。 */
        val justCreated: Boolean = false,
    ) : CloudProbe
    /** 目录不存在。可以现场建出来，也可以去网盘里建好再检查。 */
    data object Missing : CloudProbe
    data object Creating : CloudProbe
    data class Failed(val message: String) : CloudProbe
}

class FenViewModel(app: Application) : AndroidViewModel(app) {

    private companion object {
        const val STATS_RANGE_FRESH_MS = 3 * 60 * 1000L
    }

    private val fenApp = app as FenApp
    private val repository = fenApp.repository
    private val prefs = fenApp.prefs
    private val syncedPrefs = fenApp.syncedPrefs
    private val syncEngine = fenApp.syncEngine
    private val autoMap = fenApp.autoMap
    val snapshot: StateFlow<Snapshot> = repository.snapshot
    val ready: StateFlow<Boolean> = repository.ready

    private val _month = MutableStateFlow(YearMonth.now())
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    private val _themeMode = MutableStateFlow(syncedPrefs.themeMode())
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    private val _autoPopupEnabled = MutableStateFlow(prefs.autoPopupEnabled)
    val autoPopupEnabled: StateFlow<Boolean> = _autoPopupEnabled.asStateFlow()

    fun setAutoPopupEnabled(enabled: Boolean) {
        AutoPopupSettings.setEnabled(fenApp, enabled)
        _autoPopupEnabled.value = enabled
    }

    private val _penalties = MutableStateFlow(syncedPrefs.penalties())
    val suggestionPenalties: StateFlow<Map<String, Int>> = _penalties.asStateFlow()

    private val _searchHistory = MutableStateFlow(prefs.searchHistory)
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _statsMode = MutableStateFlow(loadStatsMode())
    val statsMode: StateFlow<StatsMode> = _statsMode.asStateFlow()

    private val _statsAnchor = MutableStateFlow(loadStatsAnchor())
    val statsAnchor: StateFlow<LocalDate> = _statsAnchor.asStateFlow()

    private val _statsCustomRange = MutableStateFlow(loadStatsRange())
    val statsCustomRange: StateFlow<Pair<LocalDate, LocalDate>> = _statsCustomRange.asStateFlow()

    private val _statsCategoryType = MutableStateFlow(loadStatsCategoryType())
    val statsCategoryType: StateFlow<TxType> = _statsCategoryType.asStateFlow()

    private val _statsBoardConfig = MutableStateFlow(syncedPrefs.statsBoardConfig())
    val statsBoardConfig: StateFlow<StatsBoardConfig> = _statsBoardConfig.asStateFlow()

    fun shiftMonth(months: Long) {
        _month.value = _month.value.plusMonths(months)
    }

    fun jumpTo(target: YearMonth) {
        _month.value = target
    }

    fun setThemeMode(mode: Int) {
        syncedPrefs.setThemeMode(mode)
        _themeMode.value = mode
        syncEngine.onLocalChange()
    }

    /** 长按常用分类：降低它在推荐里的权重 */
    fun penalizeSuggestion(categoryId: String) {
        syncedPrefs.penalizeSuggestion(categoryId)
        _penalties.value = syncedPrefs.penalties()
        syncEngine.onLocalChange()
    }

    fun addSearchHistory(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        prefs.searchHistory = (listOf(q) + prefs.searchHistory.filter { it != q }).take(5)
        _searchHistory.value = prefs.searchHistory
    }

    fun clearSearchHistory() {
        prefs.searchHistory = emptyList()
        _searchHistory.value = emptyList()
    }

    /* ------------------------------ 统计看板 ------------------------------ */

    fun setStatsMode(mode: StatsMode) {
        _statsMode.value = mode
        prefs.statsMode = mode.name
        if (mode == StatsMode.RANGE) {
            val (start, end) = _statsCustomRange.value
            prefs.statsRangeStartEpochDay = start.toEpochDay()
            prefs.statsRangeEndEpochDay = end.toEpochDay()
        }
    }

    fun shiftStatsPeriod(delta: Long) {
        val mode = _statsMode.value
        if (mode == StatsMode.ALL || mode == StatsMode.RANGE) return
        val current = _statsAnchor.value
        val shifted = when (mode) {
            StatsMode.WEEK -> current.plusWeeks(delta)
            StatsMode.MONTH -> current.plusMonths(delta)
            StatsMode.YEAR -> current.plusYears(delta)
            StatsMode.ALL, StatsMode.RANGE -> return
        }
        val today = LocalDate.now()
        val shiftedStart = startOfStatsPeriod(mode, shifted)
        val todayStart = startOfStatsPeriod(mode, today)
        if (shiftedStart.isAfter(todayStart)) return
        _statsAnchor.value = shifted
        prefs.statsAnchorEpochDay = shifted.toEpochDay()
    }

    fun setStatsCustomRange(start: LocalDate, end: LocalDate) {
        val from = if (start <= end) start else end
        val until = if (start <= end) end else start
        _statsCustomRange.value = from to until
        _statsMode.value = StatsMode.RANGE
        prefs.statsRangeStartEpochDay = from.toEpochDay()
        prefs.statsRangeEndEpochDay = until.toEpochDay()
        prefs.statsMode = StatsMode.RANGE.name
        prefs.statsRangeSelectedAt = System.currentTimeMillis()
    }

    /** 3 分钟内刚选过范围就沿用，不重复弹框。 */
    fun shouldPromptForStatsRange(): Boolean {
        val last = prefs.statsRangeSelectedAt
        return last <= 0L || System.currentTimeMillis() - last > STATS_RANGE_FRESH_MS
    }

    /** 进入“范围”且沿用旧区间时刷新时间，让连续使用不会反复弹框。 */
    fun touchStatsRange() {
        prefs.statsRangeSelectedAt = System.currentTimeMillis()
    }

    fun setStatsCategoryType(type: TxType) {
        _statsCategoryType.value = type
        prefs.statsCategoryType = type.name
    }

    fun setStatsSectionVisible(section: StatsSection, visible: Boolean) {
        val config = _statsBoardConfig.value
        updateStatsBoard(
            config.copy(
                hidden = if (visible) config.hidden - section else config.hidden + section,
            )
        )
    }

    fun moveStatsSection(section: StatsSection, direction: Int) {
        val config = _statsBoardConfig.value
        val index = config.order.indexOf(section)
        if (index < 0) return
        val target = index + direction
        if (target !in config.order.indices) return
        val order = config.order.toMutableList()
        val temp = order[index]
        order[index] = order[target]
        order[target] = temp
        updateStatsBoard(config.copy(order = order))
    }

    fun setStatsRankingLimit(limit: Int) {
        updateStatsBoard(_statsBoardConfig.value.copy(rankingLimit = limit))
    }

    fun setStatsSummaryShowEmpty(show: Boolean) {
        updateStatsBoard(_statsBoardConfig.value.copy(summaryShowEmpty = show))
    }

    fun resetStatsBoard() {
        updateStatsBoard(StatsBoardConfig())
    }

    private fun updateStatsBoard(config: StatsBoardConfig) {
        _statsBoardConfig.value = config
        syncedPrefs.saveStatsBoardConfig(config)
        syncEngine.onLocalChange()
    }

    private fun loadStatsMode(): StatsMode =
        runCatching { StatsMode.valueOf(prefs.statsMode) }.getOrDefault(StatsMode.MONTH)

    private fun loadStatsAnchor(): LocalDate {
        val saved = LocalDate.ofEpochDay(prefs.statsAnchorEpochDay)
        val today = LocalDate.now()
        return if (saved.isAfter(today)) today else saved
    }

    private fun loadStatsRange(): Pair<LocalDate, LocalDate> {
        val start = LocalDate.ofEpochDay(prefs.statsRangeStartEpochDay)
        val end = LocalDate.ofEpochDay(prefs.statsRangeEndEpochDay)
        return if (start <= end) start to end else end to start
    }

    private fun loadStatsCategoryType(): TxType =
        if (prefs.statsCategoryType == TxType.INCOME.name) TxType.INCOME else TxType.EXPENSE

    private fun startOfStatsPeriod(mode: StatsMode, date: LocalDate): LocalDate = when (mode) {
        StatsMode.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        StatsMode.MONTH -> date.withDayOfMonth(1)
        StatsMode.YEAR -> LocalDate.of(date.year, 1, 1)
        StatsMode.ALL, StatsMode.RANGE -> date
    }

    private fun write(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching(block).onFailure { error ->
                _message.value = error.message ?: "保存失败"
            }
        }
    }

    fun addTransaction(
        type: TxType,
        amountMinor: Long,
        categoryId: String?,
        note: String,
        dateTime: LocalDateTime,
    ) {
        val occurredAt = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        write {
            repository.addTransaction(
                type = type,
                amountMinor = amountMinor,
                categoryId = categoryId,
                note = note,
                occurredAt = occurredAt,
            )
        }
    }

    fun addTransactionAt(
        type: TxType,
        amountMinor: Long,
        categoryId: String?,
        note: String,
        occurredAtMillis: Long,
    ) {
        write {
            repository.addTransaction(
                type = type,
                amountMinor = amountMinor,
                categoryId = categoryId,
                note = note,
                occurredAt = occurredAtMillis,
            )
        }
    }

    fun rememberMerchant(merchant: String, type: TxType, categoryId: String) {
        if (merchant.isBlank() || categoryId.isBlank()) return
        val key = MerchantKey.of(merchant, type)
        if (key.isBlank()) return
        write { autoMap.upsert(key, categoryId) }
    }

    fun updateTransaction(tx: Tx) = write { repository.updateTransaction(tx) }

    fun delete(tx: Tx) = write { repository.deleteTransaction(tx.id) }

    fun addCategory(name: String, type: TxType, icon: String, color: Long) =
        write { repository.addCategory(name, type, icon, color) }

    fun updateCategory(category: app.fen.data.Category) =
        write { repository.updateCategory(category) }

    fun reorderCategories(type: TxType, orderedIds: List<String>) =
        write { repository.reorderCategories(type, orderedIds) }

    fun deleteCategory(category: app.fen.data.Category) =
        write { repository.deleteCategory(category.id) }

    fun mergeCategory(from: app.fen.data.Category, into: app.fen.data.Category) =
        write { repository.mergeCategory(from.id, into.id) }

    fun deleteCategoryWithTransactions(category: app.fen.data.Category) =
        write { repository.deleteCategoryWithTransactions(category.id) }

    fun seedDemoData(count: Int = 400) {
        write { repository.seedDemoData(count) }
    }

    fun clearTransactions() {
        write { repository.clearTransactions() }
    }

    /* ------------------------------ 云端同步 ------------------------------ */

    val cloudSync: StateFlow<CloudSyncState> = syncEngine.state

    private val _cloudProbe = MutableStateFlow<CloudProbe>(CloudProbe.Idle)
    val cloudProbe: StateFlow<CloudProbe> = _cloudProbe.asStateFlow()

    private val _cloudEnableError = MutableStateFlow<String?>(null)
    val cloudEnableError: StateFlow<String?> = _cloudEnableError.asStateFlow()

    /** 先检查目录，再决定要不要让用户确认新密码。 */
    fun checkCloud(config: WebDavConfig, webDavPassword: String) {
        _cloudEnableError.value = null
        _cloudProbe.value = CloudProbe.Checking
        viewModelScope.launch(Dispatchers.IO) {
            _cloudProbe.value = probeState(config, webDavPassword)
        }
    }

    /** 用户确认创建目录：逐级建好后再自动检查一次。 */
    fun createCloudDirectory(config: WebDavConfig, webDavPassword: String) {
        _cloudEnableError.value = null
        _cloudProbe.value = CloudProbe.Creating
        viewModelScope.launch(Dispatchers.IO) {
            val result = syncEngine.createDirectory(config, webDavPassword)
            _cloudProbe.value = result.fold(
                onSuccess = { probeState(config, webDavPassword, justCreated = true) },
                onFailure = { CloudProbe.Failed(it.message ?: "创建目录失败") },
            )
        }
    }

    private suspend fun probeState(
        config: WebDavConfig,
        webDavPassword: String,
        justCreated: Boolean = false,
    ): CloudProbe =
        syncEngine.probe(config, webDavPassword).fold(
            onSuccess = {
                if (it.directoryMissing) {
                    CloudProbe.Missing
                } else {
                    CloudProbe.Ready(hasRemote = it.hasRemote, justCreated = justCreated)
                }
            },
            onFailure = { CloudProbe.Failed(it.message ?: "检查失败") },
        )

    fun resetCloudProbe() {
        _cloudProbe.value = CloudProbe.Idle
    }

    fun clearCloudError() {
        _cloudEnableError.value = null
    }

    fun enableCloudSync(config: WebDavConfig, webDavPassword: String, syncPassword: String) {
        _cloudEnableError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val result = syncEngine.enable(config, webDavPassword, syncPassword.toCharArray())
            result.exceptionOrNull()?.let { error ->
                _cloudEnableError.value = error.message ?: "开启失败"
            }
            reloadSyncedSettings()
        }
    }

    fun disableCloudSync() {
        syncEngine.disable()
        _cloudProbe.value = CloudProbe.Idle
        _cloudEnableError.value = null
        reloadSyncedSettings()
    }

    fun syncCloudNow() {
        viewModelScope.launch(Dispatchers.IO) {
            syncEngine.syncNow()
            reloadSyncedSettings()
        }
    }

    fun forceUploadLocal() {
        viewModelScope.launch(Dispatchers.IO) {
            syncEngine.grant(SyncOverride.UPLOAD_LOCAL)
            reloadSyncedSettings()
        }
    }

    fun useRemoteCopy() {
        viewModelScope.launch(Dispatchers.IO) {
            syncEngine.grant(SyncOverride.USE_REMOTE)
            reloadSyncedSettings()
        }
    }

    /** 同步把设置写回本机后，把界面上的状态重新读一遍。 */
    fun reloadSyncedSettings() {
        _themeMode.value = syncedPrefs.themeMode()
        _penalties.value = syncedPrefs.penalties()
        _statsBoardConfig.value = syncedPrefs.statsBoardConfig()
    }

    /* ------------------------------- 导入 / 导出 ------------------------------- */

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _batches = MutableStateFlow<List<ImportBatch>>(emptyList())
    val importBatches: StateFlow<List<ImportBatch>> = _batches.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    @Volatile
    private var pendingHash: String? = null

    init {
        refreshBatches()
    }

    fun refreshBatches() {
        viewModelScope.launch(Dispatchers.IO) {
            _batches.value = repository.importBatches()
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    /** 只记下文件，不解析；等用户选好来源再点「解析」。 */
    fun pickImportFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val name = displayName(uri) ?: "导入文件"
            val state = _importState.value
            _importState.value = state.copy(
                stage = ImportStage.IDLE,
                pickedUri = uri,
                fileName = name,
                session = null,
                error = null,
                mapping = false,
                outcome = null,
                restored = null,
                undone = false,
            )
        }
    }

    /** 从「数据 → 恢复完整备份」直接进入备份恢复模式。 */
    fun startBackupRestore() {
        _importState.value = ImportUiState(source = ImportSource.FEN_JSON)
    }

    fun setImportSource(source: ImportSource) {
        _importState.value = _importState.value.copy(source = source)
    }

    fun startParse() {
        val state = _importState.value
        val uri = state.pickedUri ?: return
        _importState.value = state.copy(stage = ImportStage.PARSING, error = null, mapping = false)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bytes = getApplication<Application>().contentResolver
                    .openInputStream(uri)?.use { it.readBytes() }
                    ?: error("无法读取文件")
                val hash = sha256(bytes)
                val parsed = FileDecode.parse(state.fileName, bytes, state.source)
                    ?: error("无法识别这个文件，请确认是 xlsx / xls / csv，或 Fen 的 JSON 备份。")
                val session = FileDecode.sessionFrom(state.fileName, parsed, snapshot.value.categories)
                pendingHash = hash
                _importState.value = state.copy(
                    stage = ImportStage.READY,
                    session = session,
                    hashSeen = repository.hasImportHash(hash),
                    error = null,
                    mapping = false,
                )
            } catch (e: ImportParseException) {
                _importState.value = state.copy(stage = ImportStage.IDLE, error = e.message)
            } catch (e: Exception) {
                _importState.value = state.copy(
                    stage = ImportStage.IDLE,
                    error = e.message ?: "解析失败",
                )
            }
        }
    }

    /** 从预览/映射/结果回到第一步，保留已选文件和来源。 */
    fun backToSetup() {
        val state = _importState.value
        _importState.value = state.copy(
            stage = ImportStage.IDLE,
            session = null,
            error = null,
            mapping = false,
            outcome = null,
            restored = null,
            undone = false,
        )
    }

    /** 把导入模板写成文件并拉起系统分享。返回是否成功拉起。 */
    fun shareTemplate(context: android.content.Context): Boolean {
        val ok = CsvShare.share(context, FenTemplate.fileName(), FenTemplate.content())
        _message.value = if (ok) null else "没有可以分享的应用"
        return ok
    }

    /**
     * 按条件筛明细，写成 CSV 并拉起系统分享。
     * 没有符合条件的记录时不分享，返回 false。
     */
    fun shareCsv(context: android.content.Context, filter: ExportFilter): Boolean {
        val snap = snapshot.value
        val matched = snap.transactions.filterForExport(filter)
        if (matched.isEmpty()) {
            _message.value = "没有符合条件的记录"
            return false
        }
        val text = FenCsv.encode(snap.categories, matched)
        val name = "fen-${LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))}.csv"
        val ok = CsvShare.share(context, name, text)
        _message.value = if (ok) null else "没有可以分享的应用"
        return ok
    }

    fun cancelImport() {
        _importState.value = ImportUiState()
        pendingHash = null
    }

    fun setSkipDuplicates(skip: Boolean) {
        _importState.value = _importState.value.copy(skipDuplicates = skip)
    }

    fun setTransferPolicy(policy: TransferPolicy) {
        _importState.value = _importState.value.copy(transferPolicy = policy)
    }

    /** 概览 ↔ 分类映射 两步之间切换（返回键也走这里） */
    fun setMappingView(show: Boolean) {
        _importState.value = _importState.value.copy(mapping = show)
    }

    fun updateMapping(source: String, type: TxType, target: MappingTarget) {
        val state = _importState.value
        val session = state.session ?: return
        val mappings = session.mappings.map { mapping ->
            if (mapping.source == source && mapping.type == type) mapping.copy(target = target) else mapping
        }
        _importState.value = state.copy(session = session.copy(mappings = mappings))
    }

    /** 把还能建同名分类的「未分类」一次性改成新建。导入前仍可以逐条再改。 */
    fun createUncategorizedCategories() {
        val state = _importState.value
        val session = state.session ?: return
        val mappings = ImportPlanner.promoteUncategorizedToNew(
            session.mappings,
            snapshot.value.categories,
        )
        _importState.value = state.copy(session = session.copy(mappings = mappings))
    }

    fun confirmImport() {
        val state = _importState.value
        val session = state.session ?: return
        if (session.isBackup) return
        _importState.value = state.copy(stage = ImportStage.IMPORTING, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val batchId = UUID.randomUUID().toString()
                val plan = ImportPlanner.build(
                    session = session,
                    existingCategories = snapshot.value.categories,
                    skipDuplicates = state.skipDuplicates,
                    transferPolicy = state.transferPolicy,
                    batchId = batchId,
                    startSortOrder = repository.nextCategoryOrder(),
                    uncategorizedId = { repository.ensureUncategorized(it) },
                )
                if (plan.transactions.isEmpty()) {
                    _importState.value = state.copy(
                        stage = ImportStage.DONE,
                        outcome = ImportOutcome(
                            batchId = null,
                            imported = 0,
                            newCategories = 0,
                            skipped = session.skipped.size,
                            skippedDuplicates = plan.skippedDuplicates,
                        ),
                    )
                    return@launch
                }
                repository.applyImport(
                    plan,
                    ImportBatch(
                        id = batchId,
                        source = session.source,
                        label = session.fileName,
                        createdAt = System.currentTimeMillis(),
                        rows = plan.transactions.size,
                        fileHash = pendingHash,
                    ),
                )
                _batches.value = repository.importBatches()
                _importState.value = state.copy(
                    stage = ImportStage.DONE,
                    outcome = ImportOutcome(
                        batchId = batchId,
                        imported = plan.transactions.size,
                        newCategories = plan.newCategories.size,
                        skipped = session.skipped.size + plan.skippedTransfers + plan.skippedDuplicates,
                        skippedDuplicates = plan.skippedDuplicates,
                    ),
                )
            } catch (e: Exception) {
                _importState.value = state.copy(
                    stage = ImportStage.ERROR,
                    error = e.message ?: "写入数据库失败",
                )
            }
        }
    }

    fun restoreBackup() {
        val state = _importState.value
        val backup = state.session?.backup ?: return
        _importState.value = state.copy(stage = ImportStage.IMPORTING, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.restoreBackup(backup)
                syncEngine.requireShrinkCheck()
                _batches.value = repository.importBatches()
                _importState.value = ImportUiState(
                    stage = ImportStage.DONE,
                    fileName = state.fileName,
                    restored = backup.transactions.size,
                )
            } catch (e: Exception) {
                _importState.value = state.copy(
                    stage = ImportStage.ERROR,
                    error = e.message ?: "恢复失败",
                )
            }
        }
    }

    fun undoImport() {
        val batchId = _importState.value.outcome?.batchId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteImportBatch(batchId)
            _batches.value = repository.importBatches()
            _importState.value = ImportUiState(stage = ImportStage.DONE, undone = true)
            _message.value = "已撤销这次导入"
        }
    }

    fun deleteImportBatch(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteImportBatch(id)
            _batches.value = repository.importBatches()
            _message.value = "已删除这次导入"
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val snap = snapshot.value
                val text = FenBackupCodec.encode(snap.categories, snap.transactions, System.currentTimeMillis())
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use {
                    it.write(text.toByteArray(Charsets.UTF_8))
                } ?: error("无法写入文件")
            }.onSuccess {
                _message.value = "备份已导出"
            }.onFailure {
                _message.value = "导出失败：${it.message}"
            }
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

enum class ImportStage { IDLE, PARSING, READY, IMPORTING, DONE, ERROR }

data class ImportUiState(
    val stage: ImportStage = ImportStage.IDLE,
    val pickedUri: Uri? = null,
    val source: ImportSource = ImportSource.AUTO,
    val fileName: String = "",
    val session: ImportSession? = null,
    val skipDuplicates: Boolean = false,
    val transferPolicy: TransferPolicy = TransferPolicy.SIGN,
    val hashSeen: Boolean = false,
    val error: String? = null,
    val outcome: ImportOutcome? = null,
    val restored: Int? = null,
    val undone: Boolean = false,
    /** true = 正在看分类映射列表；false = 概览 */
    val mapping: Boolean = false,
)
