package com.rootterm.launcher.data

import androidx.core.graphics.scale
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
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
    val icon: ImageBitmap?
)

class AppRepository(private val context: Context) {

    private val androidIconCache = ConcurrentHashMap<String, ImageBitmap>()
    private val linuxIconCache = ConcurrentHashMap<String, ImageBitmap>()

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
                resolveInfo.loadIcon(pm).toBitmap(width = 112, height = 112).asImageBitmap().also {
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

            val parsed = parseDesktopEntry(filePath, content, rootfs)
            if (parsed != null) {
                result.add(parsed)
            }
        }

        result.distinctBy { it.name.lowercase() + it.execCommand }.sortedBy { it.name.lowercase() }
    }

    private fun parseDesktopEntry(
        desktopPath: String,
        content: String,
        rootfs: String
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
        val iconBitmap = resolveLinuxIcon(iconName, desktopPath, rootfs)

        return LinuxAppInfo(
            id = desktopPath,
            name = appName,
            execCommand = cleanExec,
            isTerminalApp = isTerminal,
            desktopFilePath = desktopPath,
            icon = iconBitmap
        )
    }

    private fun resolveLinuxIcon(iconName: String?, desktopPath: String, rootfs: String): ImageBitmap? {
        if (iconName.isNullOrBlank()) return null
        linuxIconCache[iconName]?.let {
            LinuxWindowRegistry.getIconBitmap(iconName)?.let { bmp ->
                LinuxWindowRegistry.cacheIconBitmap(desktopPath, bmp)
            }
            return it
        }

        val d = '$'
        val checkScript = if (iconName.startsWith("/")) {
            "cat '$rootfs$iconName' 2>/dev/null"
        } else {
            """
            for dir in "$rootfs/usr/share/icons/hicolor/128x128/apps" "$rootfs/usr/share/icons/hicolor/64x64/apps" "$rootfs/usr/share/icons/hicolor/48x48/apps" "$rootfs/usr/share/pixmaps"; do
                for f in "${d}dir/$iconName.png" "${d}dir/$iconName.webp" "${d}dir/$iconName.jpg" "${d}dir/$iconName"; do
                    if [ -f "${d}f" ]; then
                        cat "${d}f"
                        exit 0
                    fi
                done
            done
            """.trimIndent()
        }

        return try {
            val p = ProcessBuilder("su", "-c", checkScript).start()
            val rawBmp = BitmapFactory.decodeStream(p.inputStream)
            p.waitFor()
            rawBmp?.let {
                val scaled = if (it.width > 128 || it.height > 128) {
                    it.scale(112, 112, true)
                } else {
                    it
                }
                LinuxWindowRegistry.cacheIconBitmap(iconName, scaled)
                LinuxWindowRegistry.cacheIconBitmap(desktopPath, scaled)
                scaled.asImageBitmap().also { img -> linuxIconCache[iconName] = img }
            }
        } catch (_: Exception) {
            null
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
