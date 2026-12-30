package com.example.linelauncher

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = AppRepository(app)
    private val store = SettingsStore(app)

    val apps = mutableStateListOf<AppEntry>()
    val icons = mutableStateMapOf<String, ImageBitmap>()
    private val iconVersions = HashMap<String, Long>()

    /** Held in memory so sliders respond instantly; every change is also persisted. */
    var settings by mutableStateOf(LauncherSettings())
        private set

    private var loading: Job? = null
    private val unwatch: () -> Unit

    init {
        viewModelScope.launch { settings = store.settings.first() }
        unwatch = repository.watch(::refresh)
        refresh()
    }

    fun update(new: LauncherSettings) {
        settings = new
        viewModelScope.launch { store.save(new) }
    }

    fun refresh() {
        loading?.cancel()
        loading = viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { repository.load() }
            apps.clear()
            apps.addAll(found.map { it.first })
            val keys = found.map { it.first.key }.toSet()
            icons.keys.retainAll(keys)
            iconVersions.keys.retainAll(keys)
            for ((entry, info) in found) {
                if (iconVersions[entry.key] == entry.updated && entry.key in icons) continue
                val bitmap = withContext(Dispatchers.Default) { repository.icon(info) } ?: continue
                icons[entry.key] = bitmap
                iconVersions[entry.key] = entry.updated
            }
        }
    }

    fun launch(app: AppEntry) = repository.launch(app)

    override fun onCleared() = unwatch()
}
