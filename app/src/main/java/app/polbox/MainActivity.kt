@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.polbox

import android.Manifest
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private var selMode by mutableStateOf(false)
    private val picked = mutableStateListOf<String>()
    private var showSub by mutableStateOf(false)
    private var showManual by mutableStateOf(false)
    private var showDel by mutableStateOf(false)
    private var busy by mutableStateOf(false)

    private val vpnPerm = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startVpn() else busy = false
    }
    private val scan = registerForActivityResult(ScanContract()) { r -> r.contents?.let(::importText) }
    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { importText(contentResolver.openInputStream(it)?.bufferedReader()?.use { b -> b.readText() }.orEmpty()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(getSharedPreferences("polbox", MODE_PRIVATE))
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark)
                darkColorScheme(background = Color(0xFF0B1220), surface = Color(0xFF131E33), surfaceVariant = Color(0xFF1A2842),
                    primary = Color(0xFF6F9BFF), onPrimary = Color(0xFF0B1220), outline = Color(0xFF22304D))
            else lightColorScheme(background = Color(0xFFEEF2F7), surface = Color.White, primary = Color(0xFF2F6FED), outline = Color(0xFFD9E1EE))) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Screen() }
                }
            }
        }
    }

    private fun msg(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    /* ---------- اسکن QR: اول اجازه‌ی دوربین، بعد باز شدن دوربین؛ نتیجه خودکار اضافه می‌شود ---------- */
    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launchScan()
        else msg("برای اسکن QR باید اجازه‌ی دوربین بدی. از تنظیمات گوشی ← برنامه‌ها ← PolBox ← مجوزها، دوربین را روشن کن.")
    }

    private fun startScan() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchScan()
        else camPerm.launch(Manifest.permission.CAMERA)
    }

    private fun launchScan() = scan.launch(
        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setOrientationLocked(false)
            .setBeepEnabled(false).setPrompt("QR کانفیگ را جلوی دوربین بگیر"))

    /* ---------- ارسال خود برنامه (APK) به دیگران ---------- */
    private fun shareApp() {
        try {
            val dir = File(cacheDir, "share").apply { mkdirs() }
            val f = File(dir, "PolBox.apk")
            File(applicationInfo.sourceDir).copyTo(f, overwrite = true)
            val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
            startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("application/vnd.android.package-archive")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                "ارسال برنامه"))
        } catch (e: Exception) { msg("ارسال برنامه ناموفق بود") }
    }

    /* ---------- ورودی‌ها ---------- */
    private fun clip(): String? {
        val t = getSystemService(ClipboardManager::class.java).primaryClip
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (t.isNullOrBlank()) { msg("کلیپ‌بورد خالی است."); return null }
        return t
    }

    private fun importText(t: String) {
        val j = JsonImport.parse(t)
        if (j.isNotEmpty()) { store.addToAll(j); msg("${j.size} کانفیگ به All اضافه شد") } else addText(t)
    }

    private fun addText(t: String) {
        val text = t.trim()
        if (text.startsWith("http", true)) {
            val url = text.lines().first().trim()
            lifecycleScope.launch {
                msg("در حال دریافت اشتراک...")
                val r = withContext(Dispatchers.IO) { runCatching { Subscription.fetch(url) } }
                r.onSuccess {
                    val name = it.title ?: Subscription.nameFor(url)
                    store.putSub(url, name, it); msg("${it.servers.size} کانفیگ به مجموعه‌ی «$name» اضافه شد")
                }.onFailure { msg("دریافت اشتراک ناموفق بود. لینک و اینترنت را بررسی کن.") }
            }
            return
        }
        val l = Subscription.decode(text).lines().mapNotNull(ConfigParser::parse)
        if (l.isEmpty()) msg("کانفیگ معتبری پیدا نشد") else { store.addToAll(l); msg("${l.size} کانفیگ به All اضافه شد") }
    }

    private fun updateSub(g: Group) {
        val url = g.url ?: return
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Subscription.fetch(url) } }
            r.onSuccess { store.putSub(url, it.title ?: g.name, it); msg("«${g.name}» به‌روز شد") }
                .onFailure { msg("به‌روزرسانی «${g.name}» ناموفق بود") }
        }
    }

    private fun pingAll() {
        if (store.all().isEmpty()) msg("سروری برای پینگ نیست") else lifecycleScope.launch { store.pingAll() }
    }

    private fun updateAll() {
        val subs = store.groups.filter { it.url != null }
        if (subs.isEmpty()) { msg("اشتراکی برای به‌روزرسانی نیست"); return }
        lifecycleScope.launch {
            var ok = 0
            for (g in subs) {
                val r = withContext(Dispatchers.IO) { runCatching { Subscription.fetch(g.url!!) } }
                r.onSuccess { store.putSub(g.url!!, it.title ?: g.name, it); ok++ }
            }
            msg("$ok از ${subs.size} اشتراک به‌روز شد")
        }
    }

    /* ---------- اتصال ---------- */
    private fun startVpn() {
        val s = store.selected() ?: run { busy = false; return }
        lifecycleScope.launch {
            // آی‌پی سرور را قبل از روشن شدن VPN پیدا می‌کنیم تا به DNS وابسته نباشد
            val cfg = withContext(Dispatchers.IO) {
                runCatching {
                    val ip = runCatching { InetAddress.getByName(s.host).hostAddress }.getOrNull()
                    ConfigBuilder.build(s, ip)
                }
            }
            cfg.onSuccess { startService(Intent(this@MainActivity, PolVpnService::class.java).putExtra("config", it)) }
                .onFailure { msg(it.message ?: "این کانفیگ پشتیبانی نمی‌شود"); busy = false }
        }
    }

    private fun toggle(on: Boolean) {
        if (on) { startService(Intent(this, PolVpnService::class.java).setAction("stop")); return }
        if (store.selected() == null) { msg("اول یه کانفیگ اضافه کن"); return }
        busy = true
        val i = VpnService.prepare(this)
        if (i != null) vpnPerm.launch(i) else startVpn()
    }

    /* ---------- صفحه ---------- */
    @Composable
    private fun Screen() {
        val on by PolVpnService.running.collectAsState()
        val err by PolVpnService.error.collectAsState()
        var menu by remember { mutableStateOf(false) }
        var secs by remember { mutableIntStateOf(0) }
        LaunchedEffect(on, err) { busy = false }
        LaunchedEffect(err) { if (err.isNotEmpty()) msg(err) }
        LaunchedEffect(on) { secs = 0; while (on) { delay(1000); secs++ } }

        val menuItems: List<Pair<String, () -> Unit>> = listOf(
            "📋 وارد کردن URI از کلیپ‌بورد" to { clip()?.let(::addText) },
            "🧾 وارد کردن JSON از کلیپ‌بورد" to {
                clip()?.let { t -> val j = JsonImport.parse(t)
                    if (j.isEmpty()) msg("JSON معتبر v2ray پیدا نشد") else { store.addToAll(j); msg("${j.size} کانفیگ اضافه شد") } } },
            "📁 وارد کردن فایل v2box" to { pickFile.launch(arrayOf("*/*")) },
            "📷 اسکن QR" to { startScan() },
            "🔗 افزودن اشتراک" to { showSub = true },
            "✏️ افزودن کانفیگ دستی" to { showManual = true },
            "🔄 به‌روزرسانی همه‌ی اشتراک‌ها" to { updateAll() },
            "📤 ارسال برنامه به دیگران" to { shareApp() },
            "⚡ پینگ همه" to { pingAll() },
            "☑️ انتخاب برای حذف" to { if (store.groups.isEmpty()) msg("چیزی برای حذف نیست") else { selMode = true; picked.clear() } },
            "🗑 حذف کانفیگ‌های نامعتبر" to {
                val n = store.removeInvalid()
                msg(if (n > 0) "$n کانفیگ نامعتبر حذف شد" else "نامعتبری پیدا نشد. اول «پینگ همه» را بزن.") }
        )

        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("PolBox", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    Box {
                        FilledTonalIconButton({ menu = true }) { Text("+", fontSize = 24.sp) }
                        DropdownMenu(menu, { menu = false }) {
                            menuItems.forEach { (t, f) -> DropdownMenuItem({ Text(t) }, { menu = false; f() }) }
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 90.dp)) {
                    item {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Orb(on, busy) { toggle(on) }
                            Text(if (on) "متصل شدی" else if (busy) "در حال اتصال..." else "قطع",
                                style = MaterialTheme.typography.titleLarge)
                            Text(store.selected()?.name ?: "برای شروع یه کانفیگ اضافه کن",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            if (on) Text("${fa(secs / 60).padStart(2, '۰')}:${fa(secs % 60).padStart(2, '۰')}",
                                style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton({ pingAll() }, Modifier.weight(1f)) { Text("⚡ پینگ همه") }
                                OutlinedButton({ updateAll() }, Modifier.weight(1f)) { Text("🔄 به‌روزرسانی") }
                            }
                        }
                    }
                    if (store.groups.isEmpty()) item {
                        Text("هنوز کانفیگی نداری. با دکمه‌ی + یکی اضافه کن.", Modifier.padding(32.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(store.groups, key = { it.id }) { g ->
                        GroupCard(g, selMode, picked, store.selected()?.id, { store.save() },
                            { s -> if (!on) { store.selectedId = s.id; store.save() } }, { updateSub(g) })
                    }
                }
            }
            if (selMode) Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), tonalElevation = 6.dp) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${fa(picked.size)} مورد انتخاب شد", Modifier.weight(1f))
                    TextButton({ selMode = false; picked.clear() }) { Text("انصراف") }
                    Button({ showDel = true }, enabled = picked.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = BAD, contentColor = Color.White)) { Text("حذف") }
                }
            }
        }

        if (showDel) AlertDialog({ showDel = false },
            confirmButton = { TextButton({
                val n = picked.size; store.remove(picked.toSet()); picked.clear(); selMode = false; showDel = false
                msg("$n کانفیگ حذف شد") }) { Text("حذف") } },
            dismissButton = { TextButton({ showDel = false }) { Text("انصراف") } },
            title = { Text("حذف کانفیگ‌ها") }, text = { Text("${fa(picked.size)} مورد حذف شود؟") })
        if (showSub) SubDialog()
        if (showManual) ManualDialog()
    }

    @Composable
    private fun SubDialog() {
        var t by remember { mutableStateOf("") }
        AlertDialog({ showSub = false },
            confirmButton = { TextButton({ addText(t); showSub = false }) { Text("افزودن") } },
            dismissButton = { TextButton({ showSub = false }) { Text("بستن") } },
            title = { Text("افزودن اشتراک") },
            text = { OutlinedTextField(t, { t = it }, label = { Text("لینک اشتراک (https://...)") }) })
    }

    @Composable
    private fun ManualDialog() {
        var name by remember { mutableStateOf("") }; var host by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("") }; var secret by remember { mutableStateOf("") }
        var method by remember { mutableStateOf("chacha20-ietf-poly1305") }
        var proto by remember { mutableStateOf("vless") }; var net by remember { mutableStateOf("tcp") }
        var sec by remember { mutableStateOf("none") }
        @Composable fun chips(opts: List<String>, cur: String, set: (String) -> Unit) =
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                opts.forEach { FilterChip(it == cur, { set(it) }, { Text(it) }) } }
        AlertDialog({ showManual = false },
            confirmButton = { TextButton({
                val p = port.toIntOrNull() ?: 0
                if (host.isBlank() || p !in 1..65535 || secret.isBlank()) { msg("آدرس، پورت و UUID یا رمز را درست وارد کن"); return@TextButton }
                val params = mapOf("type" to net, "net" to net, "security" to if (sec == "none") "" else sec).filterValues { it.isNotEmpty() }
                val s = Server(proto, name.ifBlank { host }, host.trim(), p, secret.trim(), if (proto == "ss") method else "", params, "")
                store.addToAll(listOf(s.copy(raw = LinkBuilder.toLink(s)))); showManual = false; msg("کانفیگ به All اضافه شد")
            }) { Text("افزودن") } },
            dismissButton = { TextButton({ showManual = false }) { Text("بستن") } },
            title = { Text("افزودن کانفیگ دستی") },
            text = {
                Column(Modifier.horizontalScroll(rememberScrollState()).width(280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("نام") }, singleLine = true)
                    OutlinedTextField(host, { host = it }, label = { Text("آدرس سرور") }, singleLine = true)
                    OutlinedTextField(port, { port = it }, label = { Text("پورت") }, singleLine = true)
                    OutlinedTextField(secret, { secret = it }, label = { Text("UUID یا رمز") }, singleLine = true)
                    if (proto == "ss") OutlinedTextField(method, { method = it }, label = { Text("روش رمزگذاری") }, singleLine = true)
                    chips(listOf("vless", "vmess", "trojan", "ss"), proto) { proto = it }
                    chips(listOf("tcp", "ws", "grpc"), net) { net = it }
                    chips(listOf("none", "tls", "reality"), sec) { sec = it }
                }
            })
    }
}
