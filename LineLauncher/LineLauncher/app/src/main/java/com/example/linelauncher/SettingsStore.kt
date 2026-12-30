package com.example.linelauncher

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Font families that ship with Android, so nothing needs bundling or downloading. */
enum class LauncherFont(val title: String, private val deviceName: String?) {
    SYSTEM("System", null),
    LIGHT("Light", "sans-serif-light"),
    CONDENSED("Condensed", "sans-serif-condensed"),
    MEDIUM("Medium", "sans-serif-medium"),
    SERIF("Serif", "serif"),
    MONO("Mono", "monospace"),
    CASUAL("Casual", "casual"),
    CURSIVE("Cursive", "cursive");

    val family: FontFamily by lazy {
        if (deviceName == null) FontFamily.Default
        else FontFamily(Typeface.create(deviceName, Typeface.NORMAL))
    }
}

data class LauncherSettings(
    val columns: Int = 6,
    val iconScale: Float = 1f,
    val font: LauncherFont = LauncherFont.SYSTEM,
    val iconColor: Int = WHITE,
    val showStatusBar: Boolean = false,
) {
    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        val COLUMN_RANGE = 3..8
        val SCALE_RANGE = 0.6f..1.4f
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("launcher_settings")

class SettingsStore(private val context: Context) {
    private val columns = intPreferencesKey("columns")
    private val scale = floatPreferencesKey("icon_scale")
    private val font = stringPreferencesKey("font")
    private val color = intPreferencesKey("icon_color")
    private val statusBar = booleanPreferencesKey("status_bar")

    val settings: Flow<LauncherSettings> = context.dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { p ->
            val d = LauncherSettings()
            LauncherSettings(
                columns = (p[columns] ?: d.columns).coerceIn(LauncherSettings.COLUMN_RANGE),
                iconScale = (p[scale] ?: d.iconScale).coerceIn(LauncherSettings.SCALE_RANGE),
                font = LauncherFont.entries.firstOrNull { it.name == p[font] } ?: d.font,
                iconColor = p[color] ?: d.iconColor,
                showStatusBar = p[statusBar] ?: d.showStatusBar,
            )
        }

    suspend fun save(s: LauncherSettings) {
        context.dataStore.edit {
            it[columns] = s.columns
            it[scale] = s.iconScale
            it[font] = s.font.name
            it[color] = s.iconColor
            it[statusBar] = s.showStatusBar
        }
    }
}
