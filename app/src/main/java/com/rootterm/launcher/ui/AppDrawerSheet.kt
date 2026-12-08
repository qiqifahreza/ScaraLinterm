package com.rootterm.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootterm.launcher.data.ActiveLinuxWindow
import com.rootterm.launcher.data.AppInfo
import com.rootterm.launcher.data.LinuxAppInfo
import com.rootterm.launcher.shell.ShellMode

private val DrawerBg = Color(0xFF0B0E14)
private val AccentGreen = Color(0xFF00FF66)
private val AccentCyan = Color(0xFF00E5FF)
private val DebianPink = Color(0xFFD70A53)

@Composable
fun AppDrawerSheet(
    visible: Boolean,
    workspaces: List<WorkspaceInfo>,
    workspacePreviews: Map<Int, ImageBitmap>,
    activeWorkspaceIndex: Int,
    activeWindows: List<ActiveLinuxWindow>,
    windowPreviews: Map<Int, ImageBitmap>,
    linuxApps: List<LinuxAppInfo>,
    androidApps: List<AppInfo>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onScrollingChange: (Boolean) -> Unit,
    onSelectWorkspace: (Int) -> Unit,
    onAddWorkspace: () -> Unit,
    onOpenWindow: (ActiveLinuxWindow) -> Unit,
    onCloseWindow: (Int) -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    onLinuxAppClick: (LinuxAppInfo) -> Unit,
    onAndroidAppClick: (AppInfo) -> Unit,
    onAppInfo: (AppInfo) -> Unit,
    onForceStop: (AppInfo) -> Unit,
    onFreeze: (AppInfo) -> Unit,
    onUninstall: (AppInfo) -> Unit
) {
    var selectedAndroidApp by remember { mutableStateOf<AppInfo?>(null) }
    var selectedLinuxApp by remember { mutableStateOf<LinuxAppInfo?>(null) }

    val config = LocalConfiguration.current
    val screenAspect = (config.screenWidthDp.toFloat() / config.screenHeightDp.coerceAtLeast(1).toFloat())
        .coerceIn(0.42f, 1.8f)
    val cardWidth = 104.dp
    val cardHeight = (104f / screenAspect).dp.coerceIn(96.dp, 220.dp)

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
            initialOffsetY = { it }
        ),
        exit = slideOutVertically(
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            targetOffsetY = { it }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DrawerBg)
                .windowInsetsPadding(WindowInsets.systemBars)
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "OVERVIEW // WORKSPACES & APPS",
                    color = AccentCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = AccentCyan)
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            val gridState = rememberLazyGridState()
            LaunchedEffect(gridState.isScrollInProgress) {
                onScrollingChange(gridState.isScrollInProgress)
            }

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // SECTION 1: GNOME LIVE WORKSPACE & WINDOW PREVIEWS
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "workspaces_strip") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "WORKSPACES (${workspaces.size}) & ACTIVE WINDOWS (${activeWindows.size})",
                            accentColor = AccentCyan
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(workspaces, key = { _, ws -> "ws_${ws.id}" }) { idx, ws ->
                                val isActive = idx == activeWorkspaceIndex
                                val wsColor = when (ws.mode) {
                                    ShellMode.DEBIAN -> DebianPink
                                    ShellMode.ANDROID_ROOT -> AccentGreen
                                    ShellMode.SHIZUKU_ADB -> Color(0xFFFFD740)
                                    ShellMode.ANDROID_USER -> AccentCyan
                                }
                                val preview = workspacePreviews[ws.id]

                                Column(
                                    modifier = Modifier
                                        .width(cardWidth)
                                        .height(cardHeight)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF090D12))
                                        .border(
                                            if (isActive) 2.dp else 1.dp,
                                            if (isActive) wsColor else Color.White.copy(alpha = 0.16f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            onSelectWorkspace(idx)
                                            onClose()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(if (isActive) wsColor.copy(alpha = 0.22f) else Color(0xFF141A23))
                                            .padding(horizontal = 7.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = ws.label,
                                            color = if (isActive) wsColor else Color.White,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            text = when (ws.mode) {
                                                ShellMode.DEBIAN -> "DEB"
                                                ShellMode.ANDROID_ROOT -> "SU"
                                                ShellMode.SHIZUKU_ADB -> "ADB"
                                                ShellMode.ANDROID_USER -> "SH"
                                            },
                                            color = wsColor,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .padding(2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (preview != null) {
                                            Image(
                                                bitmap = preview,
                                                contentDescription = "${ws.label} live preview",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        } else {
                                            Text(
                                                text = ">_",
                                                color = wsColor.copy(alpha = 0.5f),
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp
                                            )
                                        }
                                    }
                                }
                            }

                            // Active Linux GUI Window Live Previews
                            items(activeWindows, key = { "win_${it.displayNum}" }) { win ->
                                val winThumb = windowPreviews[win.displayNum]
                                Column(
                                    modifier = Modifier
                                        .width(cardWidth)
                                        .height(cardHeight)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF0D0A10))
                                        .border(1.5.dp, DebianPink.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                                        .clickable { onOpenWindow(win) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(DebianPink.copy(alpha = 0.22f))
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = win.name,
                                            color = Color.White,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "×",
                                            color = Color(0xFFFF5252),
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            modifier = Modifier
                                                .padding(start = 4.dp)
                                                .clickable { onCloseWindow(win.displayNum) }
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .padding(2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (winThumb != null) {
                                            Image(
                                                bitmap = winThumb,
                                                contentDescription = "${win.name} preview",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        } else {
                                            Text(
                                                text = ":${win.displayNum}",
                                                color = DebianPink,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                }
                            }



                            item(key = "ws_add") {
                                Box(
                                    modifier = Modifier
                                        .width(58.dp)
                                        .height(cardHeight)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF141A23))
                                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                                        .clickable(onClick = onAddWorkspace),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "+",
                                        color = AccentCyan,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 22.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // SECTION 2: LINUX DEBIAN TRIXIE APPS
                if (linuxApps.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        SectionHeader(
                            title = "LINUX // DEBIAN TRIXIE (${linuxApps.size})",
                            accentColor = DebianPink
                        )
                    }

                    items(
                        items = linuxApps,
                        key = { "lnx_${it.id}" },
                        contentType = { "linux_app" }
                    ) { app ->
                        LinuxGridItem(
                            app = app,
                            onClick = { onLinuxAppClick(app) },
                            onLongClick = { selectedLinuxApp = app }
                        )
                    }
                }

                // SECTION 3: ANDROID APPS
                if (androidApps.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        SectionHeader(
                            title = "ANDROID APPS (${androidApps.size})",
                            accentColor = AccentGreen
                        )
                    }

                    items(
                        items = androidApps,
                        key = { "and_${it.packageName}" },
                        contentType = { "android_app" }
                    ) { app ->
                        AndroidGridItem(
                            app = app,
                            onClick = { onAndroidAppClick(app) },
                            onLongClick = { selectedAndroidApp = app }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF151C25))
                    .border(1.dp, AccentCyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = AccentCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    cursorBrush = SolidColor(AccentCyan),
                    textStyle = TextStyle(
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp
                    ),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search Linux & Android apps...",
                                    color = Color.Gray,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = Color.Gray,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onSearchChange("") }
                    )
                }
            }
        }
    }

    selectedAndroidApp?.let { app ->
        AlertDialog(
            onDismissRequest = { selectedAndroidApp = null },
            containerColor = Color(0xFF141A22),
            title = {
                Text(app.label, color = AccentGreen, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(app.packageName, color = Color.Gray, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    ContextActionRow("Open App", Color.White) {
                        selectedAndroidApp = null; onAndroidAppClick(app)
                    }
                    ContextActionRow("App Info", AccentCyan) {
                        selectedAndroidApp = null; onAppInfo(app)
                    }
                    ContextActionRow("Force Stop [ROOT]", Color(0xFFFFD740)) {
                        selectedAndroidApp = null; onForceStop(app)
                    }
                    ContextActionRow("Freeze / Hide [ROOT]", Color(0xFFFF8A65)) {
                        selectedAndroidApp = null; onFreeze(app)
                    }
                    if (!app.isSystemApp) {
                        ContextActionRow("Uninstall", Color(0xFFFF5252)) {
                            selectedAndroidApp = null; onUninstall(app)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedAndroidApp = null }) {
                    Text("Close", color = Color.Gray, fontFamily = FontFamily.Monospace)
                }
            }
        )
    }

    selectedLinuxApp?.let { app ->
        AlertDialog(
            onDismissRequest = { selectedLinuxApp = null },
            containerColor = Color(0xFF141A22),
            title = {
                Text(app.name, color = DebianPink, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Exec: ${app.execCommand}", color = Color.Gray, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Text(
                        "Mode: ${if (app.isTerminalApp) "Terminal (TUI)" else "Standalone Native Window"}",
                        color = AccentCyan,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                    ContextActionRow("Open Window", AccentGreen) {
                        selectedLinuxApp = null; onLinuxAppClick(app)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedLinuxApp = null }) {
                    Text("Close", color = Color.Gray, fontFamily = FontFamily.Monospace)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String, accentColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(14.dp)
                .background(accentColor, RoundedCornerShape(2.dp))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            color = accentColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LinuxGridItem(
    app: LinuxAppInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (app.icon != null) {
            Image(bitmap = app.icon, contentDescription = app.name, modifier = Modifier.size(48.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF23111A))
                    .border(1.dp, DebianPink.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (app.isTerminalApp) ">_" else app.name.take(2).uppercase(),
                    color = DebianPink,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = app.name,
            color = Color(0xFFE6EDF3),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AndroidGridItem(
    app: AppInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (app.icon != null) {
            Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(48.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1F2933)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = app.label.take(1).uppercase(),
                    color = AccentGreen,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = app.label,
            color = Color(0xFFE6EDF3),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ContextActionRow(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1C242E))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = "> $label",
            color = color,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
