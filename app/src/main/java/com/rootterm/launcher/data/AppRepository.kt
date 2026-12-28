package com.rootterm.launcher.data

import java.util.Base64
import com.rootterm.launcher.shell.runBounded
import com.rootterm.launcher.shell.ShellManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.rootterm.launcher.shell.DebianChrootManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap?,
    val isSystemApp: Boolean,
    val frozen: Boolean = false
)

@Immutable
data class LinuxAppInfo(
    val id: String,
    val name: String,
    val execCommand: String,
    val isTerminalApp: Boolean,
    val desktopFilePath: String,
    val icon: ImageBitmap?,
    val iconName: String? = null
)

class AppRepository(private val context: Context) {

    private val androidIconCache = ConcurrentHashMap<String, ImageBitmap>()
    private val linuxIconCache = ConcurrentHashMap<String, ImageBitmap>()

    fun invalidateIcons() {
        androidIconCache.clear()
        linuxIconCache.clear()
        LinuxWindowRegistry.clearIconCache()
    }

    suspend fun loadInstalledApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveList = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL or PackageManager.MATCH_DISABLED_COMPONENTS)
        val seenPackages = HashSet<String>(resolveList.size)
        val apps = ArrayList<AppInfo>(resolveList.size)

        for (resolveInfo in resolveList) {
            val pkg = resolveInfo.activityInfo.packageName
            if (pkg == context.packageName || !seenPackages.add(pkg)) continue

            val frozen = !resolveInfo.activityInfo.applicationInfo.enabled
            if (!frozen && !resolveInfo.activityInfo.enabled) {
                seenPackages.remove(pkg)
                continue
            }
            val label = (if (frozen) "❄ " else "") + resolveInfo.loadLabel(pm).toString().trim().ifEmpty { pkg }
            val iconBitmap = androidIconCache[pkg] ?: try {
                (runCatching { resolveInfo.loadIcon(pm) }.getOrNull() ?: pm.getApplicationIcon(pkg)).toBitmap(width = 112, height = 112).asImageBitmap().also {
                    androidIconCache[pkg] = it
                }
            } catch (_: Exception) {
                null
            }

            val isSystem = (resolveInfo.activityInfo.applicationInfo.flags and
                    ApplicationInfo.FLAG_SYSTEM) != 0

            apps.add(AppInfo(label, pkg, iconBitmap, isSystem, frozen))
        }
        apps.sortedBy { it.label.lowercase() }
    }

    suspend fun loadDebianApps(): List<LinuxAppInfo> = withContext(Dispatchers.IO) {
        val rootfs = DebianChrootManager.ROOTFS_DIR
        val d = '$'
        val scanScript = """
            for dir in "$rootfs/usr/share/applications" "$rootfs/usr/local/share/applications" "$rootfs/root/.local/share/applications"; do
                if [ -d "${d}dir" ]; then
                    for f in "${d}dir"/*.desktop; do
                        [ -f "${d}f" ] || continue
                        echo "===DESKTOP_FILE:${d}f==="
                        cat "${d}f"
                    done
                fi
            done
        """.trimIndent()

        val rawOutput = try {
            val p = ProcessBuilder("su", "-c", scanScript).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out
        } catch (_: Exception) {
            return@withContext emptyList()
        }

        if (rawOutput.isBlank()) return@withContext emptyList()

        val result = mutableListOf<LinuxAppInfo>()
        val blocks = rawOutput.split("===DESKTOP_FILE:").drop(1)

        for (block in blocks) {
            val nlIndex = block.indexOf("===\n")
            if (nlIndex == -1) continue
            val filePath = block.substring(0, nlIndex).trim()
            val content = block.substring(nlIndex + 4)

            val parsed = parseDesktopEntry(filePath, content)
            if (parsed != null) {
                result.add(parsed)
            }
        }

        val names = result.mapNotNull { it.iconName }.distinct().filterNot { it in linuxIconCache.keys }
        names.chunked(24).forEach { loadIcons(it) }
        result.map { app ->
            val name = app.iconName ?: return@map app
            LinuxWindowRegistry.getIconBitmap(name)?.let { LinuxWindowRegistry.cacheIconBitmap(app.desktopFilePath, it) }
            app.copy(icon = linuxIconCache[name])
        }.distinctBy { it.name.lowercase() + it.execCommand }.sortedBy { it.name.lowercase() }
    }

    private fun parseDesktopEntry(
        desktopPath: String,
        content: String
    ): LinuxAppInfo? {
        var inDesktopEntry = false
        var name: String? = null
        var exec: String? = null
        var iconName: String? = null
        var isTerminal = false
        var noDisplay = false
        var hidden = false
        var type = "Application"

        for (rawLine in content.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("[")) {
                inDesktopEntry = line == "[Desktop Entry]"
                continue
            }
            if (!inDesktopEntry) continue

            val eq = line.indexOf('=')
            if (eq == -1) continue
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trim()

            when (key) {
                "Type" -> type = value
                "Name" -> if (name == null) name = value
                "Exec" -> if (exec == null) exec = value
                "Icon" -> if (iconName == null) iconName = value
                "Terminal" -> isTerminal = value.equals("true", ignoreCase = true)
                "NoDisplay" -> noDisplay = value.equals("true", ignoreCase = true)
                "Hidden" -> hidden = value.equals("true", ignoreCase = true)
            }
        }

        if (type != "Application" || noDisplay || hidden) return null
        val appName = name?.takeIf { it.isNotBlank() } ?: return null
        val rawExec = exec?.takeIf { it.isNotBlank() } ?: return null

        val cleanExec = rawExec.replace(Regex("\\s+%[fFuUdDnNickvm]"), "").trim()

        return LinuxAppInfo(
            id = desktopPath,
            name = appName,
            execCommand = cleanExec,
            isTerminalApp = isTerminal,
            desktopFilePath = desktopPath,
            icon = null,
            iconName = iconName?.takeIf { it.isNotBlank() && it.length <= 512 }
        )
    }

    private val iconRenderer by lazy {
        context.assets.open("debian-icons.py").bufferedReader().use { it.readText() }
    }

    private fun loadIcons(names: List<String>) {
        val encoded = names.joinToString(" ") { Base64.getEncoder().encodeToString(it.toByteArray()) }
        // No desktop entry values are interpreted by the privileged shell.
        val script = """
${DebianChrootManager.ENTER} /usr/bin/env -i PATH=/usr/bin:/bin LANG=C.UTF-8 /usr/sbin/runuser -u nobody -- /usr/bin/python3 -I - <<'RT_ICONS'
$iconRenderer
icons('$encoded')
RT_ICONS
"""
        val output = runCatching {
            runBounded(ProcessBuilder(ShellManager.findSuPath() ?: "su", "-mm", "-c", script),
                timeoutMs = 12000, limit = 5 * 1024 * 1024).second
        }.getOrNull() ?: return
        output.lineSequence().forEach { line ->
            val index = line.substringBefore(' ').toIntOrNull() ?: return@forEach
            val name = names.getOrNull(index) ?: return@forEach
            val data = runCatching { Base64.getDecoder().decode(line.substringAfter(' ')) }.getOrNull() ?: return@forEach
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size) ?: return@forEach
            LinuxWindowRegistry.cacheIconBitmap(name, bitmap)
            linuxIconCache[name] = bitmap.asImageBitmap()
        }
    }

    fun launchApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:$packageName".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = "package:$packageName".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
