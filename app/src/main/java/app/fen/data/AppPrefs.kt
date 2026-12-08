package app.fen.data

import android.content.Context
import java.time.LocalDate

class AppPrefs(context: Context) {

    private val sp = context.getSharedPreferences("fen_prefs", Context.MODE_PRIVATE)

    var themeMode: Int
        get() = sp.getInt(KEY_THEME_MODE, 0)
        set(value) = sp.edit().putInt(KEY_THEME_MODE, value).apply()

    var suggestionPenalties: Map<String, Int>
        get() = run {
            val raw = sp.getString(KEY_PENALTIES, "") ?: ""
            raw.split(";")
                .filter { it.contains(":") }
                .mapNotNull { entry ->
                    val parts = entry.split(":")
                    val count = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                    if (parts[0].isBlank()) null else parts[0] to count
                }
                .toMap()
        }
        set(value) = sp.edit().putString(
            KEY_PENALTIES,
            value.entries.joinToString(";") { "${it.key}:${it.value}" },
        ).apply()

    var autoPopupEnabled: Boolean
        get() = sp.getBoolean(KEY_AUTO_POPUP, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_POPUP, value).apply()

    var searchHistory: List<String>
        get() = (sp.getString(KEY_SEARCH_HISTORY, "") ?: "")
            .split("\n")
            .filter { it.isNotBlank() }
            .take(5)
        set(value) = sp.edit()
            .putString(KEY_SEARCH_HISTORY, value.filter { it.isNotBlank() }.take(5).joinToString("\n"))
            .apply()

    var statsSectionOrder: List<String>
        get() = (sp.getString(KEY_STATS_SECTION_ORDER, "") ?: "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        set(value) = sp.edit()
            .putString(KEY_STATS_SECTION_ORDER, value.joinToString(","))
            .apply()

    var statsHiddenSections: Set<String>
        get() = (sp.getString(KEY_STATS_HIDDEN, "") ?: "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        set(value) = sp.edit()
            .putString(KEY_STATS_HIDDEN, value.joinToString(","))
            .apply()

    var statsRankingLimit: Int
        get() = sp.getInt(KEY_STATS_RANKING_LIMIT, 5)
        set(value) = sp.edit().putInt(KEY_STATS_RANKING_LIMIT, value).apply()

    var statsSummaryShowEmpty: Boolean
        get() = sp.getBoolean(KEY_STATS_SUMMARY_EMPTY, false)
        set(value) = sp.edit().putBoolean(KEY_STATS_SUMMARY_EMPTY, value).apply()

    var statsMode: String
        get() = sp.getString(KEY_STATS_MODE, StatsMode.MONTH.name) ?: StatsMode.MONTH.name
        set(value) = sp.edit().putString(KEY_STATS_MODE, value).apply()

    var statsAnchorEpochDay: Long
        get() = sp.getLong(KEY_STATS_ANCHOR, LocalDate.now().toEpochDay())
        set(value) = sp.edit().putLong(KEY_STATS_ANCHOR, value).apply()

    var statsRangeStartEpochDay: Long
        get() = sp.getLong(KEY_STATS_RANGE_START, LocalDate.now().minusDays(29).toEpochDay())
        set(value) = sp.edit().putLong(KEY_STATS_RANGE_START, value).apply()

    var statsRangeEndEpochDay: Long
        get() = sp.getLong(KEY_STATS_RANGE_END, LocalDate.now().toEpochDay())
        set(value) = sp.edit().putLong(KEY_STATS_RANGE_END, value).apply()

    var statsRangeSelectedAt: Long
        get() = sp.getLong(KEY_STATS_RANGE_SELECTED_AT, 0L)
        set(value) = sp.edit().putLong(KEY_STATS_RANGE_SELECTED_AT, value).apply()

    var statsCategoryType: String
        get() = sp.getString(KEY_STATS_CATEGORY_TYPE, TxType.EXPENSE.name) ?: TxType.EXPENSE.name
        set(value) = sp.edit().putString(KEY_STATS_CATEGORY_TYPE, value).apply()

    fun statsBoardConfig(): StatsBoardConfig = StatsBoardConfig(
        order = sanitizeStatsOrder(statsSectionOrder),
        hidden = statsHiddenSections.mapNotNull { StatsSection.fromKey(it) }.toSet(),
        rankingLimit = statsRankingLimit,
        summaryShowEmpty = statsSummaryShowEmpty,
    )

    fun saveStatsBoardConfig(config: StatsBoardConfig) {
        statsSectionOrder = config.order.map { it.key }
        statsHiddenSections = config.hidden.map { it.key }.toSet()
        statsRankingLimit = config.rankingLimit
        statsSummaryShowEmpty = config.summaryShowEmpty
    }

    var lastUpdateCheckAt: Long
        get() = sp.getLong(KEY_UPDATE_CHECK_AT, 0L)
        set(value) = sp.edit().putLong(KEY_UPDATE_CHECK_AT, value).apply()

    var cachedReleaseJson: String
        get() = sp.getString(KEY_UPDATE_RELEASE_JSON, "") ?: ""
        set(value) = sp.edit().putString(KEY_UPDATE_RELEASE_JSON, value).apply()

    var updateSourceOverride: String
        get() = sp.getString(KEY_UPDATE_SOURCE, "") ?: ""
        set(value) = sp.edit().putString(KEY_UPDATE_SOURCE, value).apply()

    private companion object {
        const val KEY_AUTO_POPUP = "auto_popup_enabled"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_PENALTIES = "suggestion_penalties"
        const val KEY_SEARCH_HISTORY = "search_history"
        const val KEY_STATS_SECTION_ORDER = "stats_section_order"
        const val KEY_STATS_HIDDEN = "stats_hidden_sections"
        const val KEY_STATS_RANKING_LIMIT = "stats_ranking_limit"
        const val KEY_STATS_SUMMARY_EMPTY = "stats_summary_show_empty"
        const val KEY_STATS_MODE = "stats_mode"
        const val KEY_STATS_ANCHOR = "stats_anchor_epoch_day"
        const val KEY_STATS_RANGE_START = "stats_range_start_epoch_day"
        const val KEY_STATS_RANGE_END = "stats_range_end_epoch_day"
        const val KEY_STATS_RANGE_SELECTED_AT = "stats_range_selected_at"
        const val KEY_STATS_CATEGORY_TYPE = "stats_category_type"
        const val KEY_UPDATE_CHECK_AT = "update_check_at"
        const val KEY_UPDATE_RELEASE_JSON = "update_release_json"
        const val KEY_UPDATE_SOURCE = "update_source"
    }
}
