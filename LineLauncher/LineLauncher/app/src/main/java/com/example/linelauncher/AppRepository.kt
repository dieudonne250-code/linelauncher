package com.example.linelauncher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.text.Collator

data class AppEntry(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val updated: Long,
) {
    val key: String get() = "${component.flattenToString()}#${user.hashCode()}"
}

/** Installed launchable apps (including work profile) and their line-art icons. */
class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)

    fun load(): List<Pair<AppEntry, LauncherActivityInfo>> {
        val collator = Collator.getInstance()
        return userManager.userProfiles
            .flatMap { user -> launcherApps.getActivityList(null, user) }
            .filter { it.componentName.packageName != context.packageName }
            .map { info ->
                @Suppress("DEPRECATION")
                val updated = runCatching {
                    context.packageManager.getPackageInfo(info.componentName.packageName, 0).lastUpdateTime
                }.getOrDefault(0L)
                AppEntry(info.label.toString(), info.componentName, info.user, updated) to info
            }
            .sortedWith { a, b -> collator.compare(a.first.label, b.first.label) }
    }

    fun icon(info: LauncherActivityInfo): ImageBitmap? = runCatching {
        IconRenderer.render(info.getIcon(0)).asImageBitmap()
    }.getOrNull()

    fun launch(app: AppEntry) {
        runCatching { launcherApps.startMainActivity(app.component, app.user, null, null) }
    }

    /** Calls [onChange] whenever apps are installed, updated or removed. Returns an unsubscribe. */
    fun watch(onChange: () -> Unit): () -> Unit {
        val callback = object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String, user: UserHandle) = onChange()
            override fun onPackageRemoved(packageName: String, user: UserHandle) = onChange()
            override fun onPackageChanged(packageName: String, user: UserHandle) = onChange()
            override fun onPackagesAvailable(names: Array<String>, user: UserHandle, replacing: Boolean) = onChange()
            override fun onPackagesUnavailable(names: Array<String>, user: UserHandle, replacing: Boolean) = onChange()
        }
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        return { launcherApps.unregisterCallback(callback) }
    }

}
