package app.fen.data.sync

import android.content.Context
import androidx.core.content.edit
import app.fen.data.AppPrefs
import app.fen.data.StatsBoardConfig

class SyncedPrefs(context: Context, private val prefs: AppPrefs) {

    private val sp = context.getSharedPreferences("fen_sync_settings", Context.MODE_PRIVATE)

    var deviceId: String = ""

    fun themeMode(): Int = prefs.themeMode

    fun setThemeMode(mode: Int) {
        if (prefs.themeMode == mode) return
        prefs.themeMode = mode
        touch(KEY_THEME)
    }

    fun penalties(): Map<String, Int> = prefs.suggestionPenalties

    fun penalizeSuggestion(categoryId: String) {
        val current = prefs.suggestionPenalties
        prefs.suggestionPenalties = current + (categoryId to ((current[categoryId] ?: 0) + 1))
        touch(PENALTY_PREFIX + categoryId)
    }

    fun statsBoardConfig(): StatsBoardConfig = prefs.statsBoardConfig()

    fun saveStatsBoardConfig(config: StatsBoardConfig) {
        val old = prefs.statsBoardConfig()
        prefs.saveStatsBoardConfig(config)
        if (old.order != config.order) touch(KEY_STATS_ORDER)
        if (old.hidden != config.hidden) touch(KEY_STATS_HIDDEN)
        if (old.rankingLimit != config.rankingLimit) touch(KEY_STATS_RANKING)
        if (old.summaryShowEmpty != config.summaryShowEmpty) touch(KEY_STATS_SUMMARY)
    }

    fun snapshot(): List<SyncedSetting> = buildList {
        add(setting(KEY_THEME, prefs.themeMode.toString()))
        add(setting(KEY_STATS_ORDER, prefs.statsSectionOrder.joinToString(",")))
        add(setting(KEY_STATS_HIDDEN, prefs.statsHiddenSections.joinToString(",")))
        add(setting(KEY_STATS_RANKING, prefs.statsRankingLimit.toString()))
        add(setting(KEY_STATS_SUMMARY, prefs.statsSummaryShowEmpty.toString()))
        prefs.suggestionPenalties.forEach { (id, count) ->
            add(setting(PENALTY_PREFIX + id, count.toString()))
        }
    }

    fun apply(settings: List<SyncedSetting>) {
        var theme: Int? = null
        var order: List<String>? = null
        var hiddenSections: Set<String>? = null
        var ranking: Int? = null
        var summary: Boolean? = null
        val penalties = prefs.suggestionPenalties.toMutableMap()

        settings.forEach { item ->
            when {
                item.key == KEY_THEME -> item.value.toIntOrNull()?.let { theme = it }
                item.key == KEY_STATS_ORDER -> order = split(item.value)
                item.key == KEY_STATS_HIDDEN -> hiddenSections = split(item.value).toSet()
                item.key == KEY_STATS_RANKING -> item.value.toIntOrNull()?.let { ranking = it }
                item.key == KEY_STATS_SUMMARY -> item.value.toBooleanStrictOrNull()?.let { summary = it }
                item.key.startsWith(PENALTY_PREFIX) -> {
                    val id = item.key.removePrefix(PENALTY_PREFIX)
                    val count = item.value.toIntOrNull()
                    if (id.isNotBlank() && count != null) penalties[id] = count
                }
            }
        }

        theme?.let { prefs.themeMode = it }
        order?.let { prefs.statsSectionOrder = it }
        hiddenSections?.let { prefs.statsHiddenSections = it }
        ranking?.let { prefs.statsRankingLimit = it }
        summary?.let { prefs.statsSummaryShowEmpty = it }
        prefs.suggestionPenalties = penalties

        settings.forEach { item ->
            sp.edit {
                putLong(timestampKey(item.key), item.updatedAt)
                putString(deviceKey(item.key), item.updatedBy)
            }
        }
    }

    private fun setting(key: String, value: String) = SyncedSetting(
        key = key,
        value = value,
        updatedAt = sp.getLong(timestampKey(key), 0L),
        updatedBy = sp.getString(deviceKey(key), "").orEmpty(),
    )

    private fun touch(key: String) {
        sp.edit {
            putLong(timestampKey(key), System.currentTimeMillis())
            putString(deviceKey(key), deviceId)
        }
    }

    private fun split(value: String): List<String> = value
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    private fun timestampKey(key: String) = "ts.$key"
    private fun deviceKey(key: String) = "by.$key"

    private companion object {
        const val KEY_THEME = "themeMode"
        const val KEY_STATS_ORDER = "statsSectionOrder"
        const val KEY_STATS_HIDDEN = "statsHiddenSections"
        const val KEY_STATS_RANKING = "statsRankingLimit"
        const val KEY_STATS_SUMMARY = "statsSummaryShowEmpty"
        const val PENALTY_PREFIX = "suggestionPenalty:"
    }
}
