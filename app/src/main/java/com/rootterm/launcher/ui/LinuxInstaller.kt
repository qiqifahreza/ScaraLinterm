package com.rootterm.launcher.ui

import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootterm.launcher.shell.InstallProfile
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val Mint = Color(0xff77efbe)
private val Night = Color(0xff0c1420)
private val Panel = Color(0xff162638)
private val Muted = Color(0xffaec2d6)

@Composable
fun LinuxInstaller(operation: OperationState, install: (InstallProfile, String) -> Unit, leave: () -> Unit) {
    val context = LocalContext.current
    var english by rememberSaveable { mutableStateOf(java.util.Locale.getDefault().language != "id") }
    fun tr(en: String, id: String) = if (english) en else id
    val steps = if (english) listOf("Welcome","Location","Keyboard","Storage","Users","Summary","Install","Finish")
        else listOf("Selamat datang","Lokasi","Keyboard","Penyimpanan","Pengguna","Ringkasan","Instalasi","Selesai")
    var page by rememberSaveable { mutableIntStateOf(0) }
    var account by rememberSaveable { mutableStateOf("user") }
    var hostname by rememberSaveable { mutableStateOf("rootterm") }
    var zone by rememberSaveable { mutableStateOf(InstallProfile().zone) }
    var keyboard by rememberSaveable { mutableStateOf("us") }
    var shared by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var wantsPassword by rememberSaveable { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf("") }
    val profile = InstallProfile(account, hostname, zone, keyboard, shared)
    val pass = if (wantsPassword) password else ""
    val error = when {
        wantsPassword && pass.isEmpty() -> tr("Enter a password or disable sudo", "Masukkan sandi atau nonaktifkan sudo")
        wantsPassword && pass != confirm -> tr("Passwords differ", "Sandi tidak sama")
        else -> profile.problem(pass)
    }
    val free = remember(page) { StatFs(context.filesDir.absolutePath).availableBytes }
    val spaceOk = free >= 1536L * 1024 * 1024
    val stage = when {
        operation.isRunning -> 6
        operation.isSuccess == true -> 7
        operation.isSuccess == false -> 6
        page == 6 -> 5
        else -> page
    }
    fun back() {
        if (stage == 0 || stage == 7 || operation.isSuccess == false) leave()
        else if (stage < 6) page--
    }
    BackHandler { back() }
    MaterialTheme(colorScheme = darkColorScheme(primary = Mint, onPrimary = Night, background = Night, surface = Panel)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Night).safeDrawingPadding().imePadding()) {
            val wide = maxWidth >= 640.dp && maxHeight >= 370.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) Column(Modifier.width(190.dp).fillMaxHeight().background(Panel)
                    .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(">_  SCARA", color = Mint, fontFamily = FontFamily.Monospace)
                    steps.forEachIndexed { index, step ->
                        Text((if (index < stage) "✓  " else "0${index + 1}  ") + step,
                            color = if (stage == index) Mint else Muted, fontSize = 14.sp)
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("SCARA  /  DEBIAN 13", color = Mint, letterSpacing = 2.sp, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("0${stage + 1}  /  08", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                    Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        steps.indices.forEach {
                            Box(Modifier.weight(1f).height(4.dp).background(if (it <= stage) Mint else Panel, RoundedCornerShape(3.dp)))
                        }
                    }
                    key(stage) {
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(steps[stage], fontWeight = FontWeight.Bold, fontSize = 29.sp, lineHeight = 34.sp)
                            when (stage) {
                                0 -> {
                                    Text(tr("Set up your Linux home screen offline.", "Siapkan beranda Linux secara offline."), color = Muted)
                                    InfoBox("Debian Trixie  •  ARM64", "Kitty  +  Zsh\nOpenbox  /  X11\nsystemd  /  D-Bus")
                                    Text(tr("Installer language", "Bahasa pemasang"))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(english, { english = true }, { Text("English") })
                                        FilterChip(!english, { english = false }, { Text("Indonesia") })
                                    }
                                    Text(tr("Root is required. Keep another launcher available. Android and Debian share the kernel.",
                                        "Akses root diperlukan. Simpan launcher cadangan. Android dan Debian berbagi kernel."), color = Muted)
                                }
                                1 -> {
                                    ZonePlot(zone)
                                    val region = zone.substringBefore('/')
                                    val zones = InstallProfile.zones
                                    Picker(tr("Region", "Wilayah"), region, zones.map { it.substringBefore('/') }.distinct()) { r ->
                                        zone = zones.first { it.substringBefore('/') == r }
                                    }
                                    val local = zones.filter { it.substringBefore('/') == region }
                                    Picker(tr("Time zone", "Zona waktu"), zone, local) { zone = it }
                                    Text(ZonedDateTime.now(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern("HH:mm  •  OOOO")), color = Mint)
                                    Text(tr("Applies to Debian only. Locale: C.UTF-8", "Khusus Debian. Lokal sistem C.UTF-8"), color = Muted)
                                }
                                2 -> {
                                    Text(tr("Choose the X11 keyboard layout. Your Android keyboard stays unchanged.",
                                        "Pilih tata letak keyboard X11. Keyboard Android tidak berubah."), color = Muted)
                                    val layouts = InstallProfile.layouts
                                    Picker("X11", layouts.getValue(keyboard), layouts.values.toList()) { choice ->
                                        keyboard = layouts.entries.first { it.value == choice }.key
                                    }
                                    Field(tr("Test Android input", "Coba input Android"), sample) { sample = it }
                                }
                                3 -> {
                                    InfoBox(tr("Internal storage", "Penyimpanan internal"), "/data/local/debian-trixie\n" +
                                        "%.1f GiB".format(free / 1073741824.0) + tr(" available • 1.5 GiB required", " tersedia • perlu 1,5 GiB"))
                                    Text(tr("No partition will be formatted. An existing Debian directory will never be overwritten.",
                                        "Tidak ada partisi yang diformat. Direktori Debian lama tidak akan ditimpa."), color = Muted)
                                    Option(tr("Mount Android storage at /sdcard", "Hubungkan penyimpanan Android ke /sdcard"), shared) { shared = it }
                                    Text(tr("When enabled, Debian programs can change shared Android files.", "Saat aktif, program Debian dapat mengubah file bersama Android."), color = Muted)
                                    if (!spaceOk) Text(tr("Free more space before installing.", "Kosongkan ruang sebelum memasang."), color = MaterialTheme.colorScheme.error)
                                }
                                4 -> {
                                    Field(tr("Username","Nama pengguna"), account) { account = it }
                                    Field("Hostname", hostname) { hostname = it }
                                    Option(tr("Set password and allow sudo", "Atur sandi dan aktifkan sudo"), wantsPassword) { wantsPassword = it }
                                    if (wantsPassword) {
                                        Field(tr("Password","Sandi"), password, true) { password = it }
                                        Field(tr("Confirm password","Ulangi sandi"), confirm, true) { confirm = it }
                                    } else Text(tr("Password login and sudo are disabled. You can configure them later in Vault.",
                                        "Login sandi dan sudo dinonaktifkan. Keduanya bisa diatur nanti lewat Vault."), color = Muted)
                                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                                }
                                5 -> {
                                    InfoBox("$account@$hostname", "$zone\nKeyboard  •  ${InstallProfile.layouts[keyboard]}\nsudo  •  ${if (wantsPassword) "on" else "off"}")
                                    InfoBox("Debian 13  /  ARM64", "/data/local/debian-trixie\nAndroid storage  •  ${if (shared) "on" else "off"}")
                                    Text(tr("Allow a few minutes. Keep the app open until installation finishes.",
                                        "Luangkan beberapa menit. Biarkan aplikasi terbuka sampai selesai."), color = Muted)
                                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                                }
                                6 -> {
                                    if (operation.isRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
                                    else Text(tr("Installation stopped. Retry from Vault.", "Instalasi berhenti. Coba lagi dari Vault."), color = MaterialTheme.colorScheme.error)
                                    operation.logs.takeLast(15).forEach { Text(it, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
                                }
                                7 -> {
                                    InfoBox("✓  Debian Trixie", "$account@$hostname\n$zone")
                                    Text(tr("Your desktop is ready. Open Vault in WS −1 to manage terminals and services.",
                                        "Sistem siap dipakai. Buka Vault di WS −1 untuk mengatur terminal dan layanan."))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (!operation.isRunning) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        if (stage < 6) TextButton(onClick = { back() }) { Text(if (stage == 0) tr("Later","Nanti") else tr("Back","Kembali")) }
                        else Spacer(Modifier.width(1.dp))
                        Button(enabled = when (stage) { 3 -> spaceOk; 4,5 -> error == null && spaceOk; else -> true },
                            onClick = {
                                when (stage) {
                                    5 -> { page = 6; install(profile, pass); password = ""; confirm = "" }
                                    6,7 -> leave()
                                    else -> page++
                                }
                            }) { Text(when (stage) { 5 -> tr("Install","Pasang"); 6 -> tr("Close","Tutup"); 7 -> tr("Open terminal","Buka terminal"); else -> tr("Next","Lanjut") }) }
                    }
                }
            }
        }
    }
}

@Composable private fun Field(label: String, value: String, secret: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
}

@Composable private fun InfoBox(title: String, detail: String) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = Mint, fontWeight = FontWeight.Bold)
        Text(detail, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 22.sp)
    }
}

@Composable private fun Option(title: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(enabled, change)
    }
}

@Composable private fun Picker(label: String, value: String, items: List<String>, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Text("$label   ·   " + value.replace('_',' '), Modifier.weight(1f))
            Text("▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 280.dp)) {
            items.forEach { item -> DropdownMenuItem(text = { Text(item.replace('_',' ')) }, onClick = { choose(item); open = false }) }
        }
    }
}

@Composable private fun ZonePlot(zone: String) {
    val assets = LocalContext.current.assets
    val points = remember { assets.open("zones.tsv").bufferedReader().useLines { lines ->
        lines.associate { val parts = it.split(" "); parts[0] to Offset(parts[1].toFloat(), parts[2].toFloat()) }
    } }
    Canvas(Modifier.fillMaxWidth().height(160.dp).background(Panel, RoundedCornerShape(16.dp)).padding(12.dp)) {
        fun project(p: Offset) = Offset((p.x + 180) * size.width / 360, (90 - p.y) * size.height / 180)
        for (x in -165..165 step 15) drawLine(Muted.copy(alpha = .15f), project(Offset(x.toFloat(), -90f)), project(Offset(x.toFloat(), 90f)))
        for (y in -60..60 step 30) drawLine(Muted.copy(alpha = .15f), project(Offset(-180f, y.toFloat())), project(Offset(180f, y.toFloat())))
        points.values.forEach { drawCircle(Muted.copy(alpha = .58f), 1.3.dp.toPx(), project(it)) }
        points[zone]?.let {
            val pin = project(it)
            drawLine(Mint.copy(alpha = .15f), Offset(pin.x, 0f), Offset(pin.x, size.height), size.width / 24)
            drawCircle(Mint.copy(alpha = .3f), 10.dp.toPx(), pin)
            drawCircle(Mint, 5.dp.toPx(), pin)
        }
    }
}
