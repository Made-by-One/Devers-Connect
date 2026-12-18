package studio.madebyone.devers.connect

import android.os.Bundle
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val preferences = remember { getSharedPreferences("connect_settings", 0) }
            var appearance by remember { mutableStateOf(preferences.getString("appearance", "dark") ?: "dark") }
            val dark = appearance == "dark" || (appearance == "system" && androidx.compose.foundation.isSystemInDarkTheme())
            val colors = with(DeversPalette) {
                if (dark) darkColorScheme(
                    primary = darkText, onPrimary = darkBackground,
                    background = darkBackground, surface = darkSurface, surfaceVariant = darkRaised,
                    onSurface = darkText, outline = darkMuted, secondaryContainer = Color(0xFF34343A),
                    onSecondaryContainer = darkText
                ) else lightColorScheme(
                    primary = lightText, onPrimary = lightSurface,
                    background = lightBackground, surface = lightSurface, surfaceVariant = lightRaised,
                    onSurface = lightText, outline = lightMuted, secondaryContainer = lightLine,
                    onSecondaryContainer = lightText
                )
            }
            MaterialTheme(colorScheme = colors, shapes = Shapes(
                small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(24.dp),
                large = RoundedCornerShape(32.dp)
            )) {
                ConnectScreen(appearance) { appearance = it; preferences.edit().putString("appearance", it).apply() }
            }
        }
    }
}

@Composable
fun ConnectScreen(appearance: String, onAppearance: (String) -> Unit) {
    val context = LocalContext.current
    val installedVersion = remember(context) { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()?.takeIf { it.isNotBlank() } ?: "—" }
    val systemConfiguration = LocalConfiguration.current
    val languages = listOf("en" to "English", "ru" to "Русский", "uk" to "Українська", "de" to "Deutsch", "fr" to "Français", "es" to "Español", "pt" to "Português", "zh" to "中文")
    val prefs = remember(context) { context.getSharedPreferences("connect_settings", 0) }
    var language by remember { mutableStateOf(prefs.getString("language", "system") ?: "system") }
    var languageDialog by remember { mutableStateOf(false) }
    val supported = languages.map { it.first }
    val effective = if (language == "system") systemConfiguration.locales[0].language.takeIf { it in supported } ?: "en" else language.takeIf { it in supported } ?: "en"
    val localized = remember(context, effective, systemConfiguration) {
        context.createConfigurationContext(Configuration(systemConfiguration).apply { setLocale(Locale.forLanguageTag(effective)) })
    }
    fun tr(key: String, vararg args: Any): String {
        val id = localized.resources.getIdentifier(key, "string", context.packageName)
        return localized.getString(id, *args)
    }
    if (languageDialog) {
        AlertDialog(onDismissRequest = { languageDialog = false },
            title = { Text(tr("ui_44")) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    (listOf("system" to tr("ui_45")) + languages).forEach { (code, label) ->
                        TextButton(onClick = {
                            language = code
                            prefs.edit().putString("language", code).apply()
                            languageDialog = false
                        }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.weight(1f))
                                RadioButton(selected = language == code, onClick = null)
                            }
                        }
                    }
                }
            },
            confirmButton = {})
    }
    val vault = remember(context) { SessionVault(context.applicationContext) }
    val restored = remember { vault.load()?.let { data -> runCatching { ConnectClient(data.getString("origin"), data.getString("fingerprint")); data }.getOrNull() } }
    var tab by remember { mutableStateOf("Home") }
    var manual by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(restored?.optString("origin") ?: "") }
    var fingerprint by remember { mutableStateOf(restored?.optString("fingerprint") ?: "") }
    var secret by remember { mutableStateOf("") }
    var polling by remember { mutableStateOf("") }
    var token by remember { mutableStateOf(restored?.optString("token") ?: "") }
    var client by remember { mutableStateOf<ConnectClient?>(if (restored != null) ConnectClient(origin, fingerprint) else null) }
    var status by remember { mutableStateOf("ui_34") }
    var errorDetail by remember { mutableStateOf("") }
    var launchTitle by remember { mutableStateOf("") }
    var games by remember {
        mutableStateOf(if (restored != null && token.isNotEmpty() &&
            prefs.getString("library_owner", "") == fingerprint)
            runCatching { decodeGames(org.json.JSONArray(prefs.getString("library_cache", "[]"))) }.getOrDefault(emptyList())
        else emptyList())
    }
    var selectedGameId by remember { mutableStateOf<String?>(null) }
    var openGameTabs by remember { mutableStateOf(listOf<String>()) }
    var search by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var notifications by remember { mutableStateOf(prefs.getBoolean("notifications", false)) }
    val notificationPermission = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        notifications = granted
        prefs.edit().putBoolean("notifications", granted).apply()
    }
    fun notifyEvent(id: String, title: String, message: String) {
        if (!notifications) return
        if (android.os.Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel("devers_events", "Devers Connect", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val intent = android.app.PendingIntent.getActivity(context, 0, android.content.Intent(context, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(id.hashCode(), android.app.Notification.Builder(context, "devers_events")
            .setSmallIcon(android.R.drawable.stat_notify_more).setContentTitle(title).setContentText(message)
            .setContentIntent(intent).setAutoCancel(true).build())
    }
    var autoUpdates by remember { mutableStateOf(prefs.getBoolean("auto_updates", true)) }
    var update by remember { mutableStateOf<AvailableUpdate?>(null) }
    var updateStatus by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    suspend fun checkUpdates(manual: Boolean) {
        if (checking) return
        checking = true
        if (manual) { updateStatus = ""; errorDetail = "" }
        try {
            val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
            update = withContext(Dispatchers.IO) { UpdateChecker.check(current) }
            updateStatus = if (update != null) "ui_53" else if (manual) "ui_51" else ""
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (manual) { updateStatus = "ui_52"; errorDetail = e.message?.take(220) ?: e.javaClass.simpleName } }
        finally { checking = false }
    }
    LaunchedEffect(autoUpdates) {
        if (autoUpdates) {
            while (isActive) {
                checkUpdates(false)
                delay(24L * 60L * 60L * 1000L)
            }
        }
    }
    LaunchedEffect(update, notifications) {
        update?.let {
            if (notifications && prefs.getString("notified_update", "") != it.version) {
                notifyEvent("update-" + it.version, tr("ui_53"), it.version)
                prefs.edit().putString("notified_update", it.version).apply()
            }
        }
    }
    update?.let { available ->
        AlertDialog(onDismissRequest = { update = null },
            title = { Text(tr("ui_53")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(available.version)
                    if (downloadingUpdate) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (updateStatus.isNotBlank()) Text(tr(updateStatus), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (updateStatus == "ui_81" && errorDetail.isNotBlank()) Text(errorDetail, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { TextButton(enabled = !downloadingUpdate, onClick = {
                if (!downloadingUpdate) scope.launch {
                    downloadingUpdate = true
                    updateStatus = ""
                    try {
                        val apk = withContext(Dispatchers.IO) {
                            ApkUpdateInstaller.download(context, available)
                        }
                        val installed = ApkUpdateInstaller.install(context, apk)
                        updateStatus = if (installed) "" else "ui_80"
                        if (installed) update = null
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        updateStatus = "ui_81"
                        errorDetail = e.message?.take(220) ?: e.javaClass.simpleName
                    } finally { downloadingUpdate = false }
                }
            }) { Text(if (downloadingUpdate) tr("ui_79") else tr("ui_54")) } })
    }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { raw ->
            try {
                require(raw.length <= 2048)
                val qr = JSONObject(raw)
                require(qr.getInt("version") == 1)
                val address = qr.getString("origin")
                val pin = qr.getString("fingerprint")
                val code = qr.getString("secret")
                ConnectClient(address, pin)
                require(code.length in 16..128)
                origin = address
                fingerprint = pin
                secret = code
                manual = true
                status = "ui_35"
            } catch (e: Exception) { status = "ui_36" }
        }
    }
    fun runRequest(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        errorDetail = ""
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                status = "ui_37"
                val chain = generateSequence(e as Throwable?) { it.cause }
                    .take(4)
                    .map { cause -> cause.message?.takeIf { it.isNotBlank() } ?: cause.javaClass.simpleName }
                    .distinct()
                    .joinToString(" → ")
                errorDetail = chain.take(240)
            }
            finally { busy = false }
        }
    }
    var operations by remember { mutableStateOf(emptyList<OperationSummary>()) }
    var cancelTarget by remember { mutableStateOf<OperationSummary?>(null) }
    var operationsAvailable by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(false) }
    fun clearLocalPairing() {
        val oldFingerprint = fingerprint
        vault.clear()
        prefs.edit().remove("library_owner").remove("library_cache").apply()
        context.stopService(android.content.Intent(context, ConnectEventService::class.java))
        if (oldFingerprint.isNotBlank()) {
            val oldCache = java.io.File(context.cacheDir, "covers-" + java.security.MessageDigest.getInstance("SHA-256").digest(oldFingerprint.toByteArray()).joinToString("") { "%02x".format(it) })
            oldCache.deleteRecursively()
        }
        token = ""
        client = null
        origin = ""
        fingerprint = ""
        secret = ""
        polling = ""
        manual = true
        games = emptyList()
        selectedGameId = null
        openGameTabs = emptyList()
        operations = emptyList()
        operationsAvailable = false
        online = false
        errorDetail = ""
        status = "ui_42"
        tab = "Devices"
    }
    suspend fun refreshLibrary() {
        val connection = requireNotNull(client)
        val sessionToken = token
                        val result = withContext(Dispatchers.IO) { connection.request("/games", token = sessionToken) }
                        val array = result.getJSONArray("games")
        val loaded = decodeGames(array)

        if (client === connection && token == sessionToken) {
            games = loaded
            prefs.edit().putString("library_owner", fingerprint).putString("library_cache", array.toString()).apply()
            online = true
        }
    }
    LaunchedEffect(client, token) {
        operations = emptyList()
        operationsAvailable = false
        online = false
        if (token.isNotEmpty() && client != null) {
            while (isActive) {
                if (!busy) {
                    try { refreshLibrary() }
                    catch (e: CancellationException) { throw e }
                    catch (e: ConnectApiException) {
                        online = false
                        if (e.statusCode == 401) {
                            vault.clear()
                            prefs.edit().remove("library_owner").remove("library_cache").apply()
                            token = ""
                            client = null
                            games = emptyList()
                            selectedGameId = null
                            openGameTabs = emptyList()
                            operations = emptyList()
                            status = "ui_42"
                            errorDetail = "Desktop access was revoked. Pair this phone again to reconnect."
                            tab = "Devices"
                        }
                    }
                    catch (e: Exception) { online = false }
                }
                delay(3000)
            }
        }
    }
    LaunchedEffect(client, token, online) {
        operationsAvailable = false
        val connection = client
        val sessionToken = token
        if (connection != null && sessionToken.isNotEmpty() && online) {
            while (isActive) {
                try {
                    val result = withContext(Dispatchers.IO) { connection.request("/operations", token = sessionToken) }
                    val array = result.getJSONArray("operations")
                    val refreshed = (0 until array.length()).map {
                        val item = array.getJSONObject(it)
                        OperationSummary(item.getString("id"), item.getString("game_id"), item.optString("state"), item.optLong("bytes_done", -1), item.optLong("bytes_total", -1))
                    }
                    operations = refreshed
                    cancelTarget?.let { pending ->
                        if (refreshed.none { it.id == pending.id }) cancelTarget = null
                    }
                    operationsAvailable = true
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { operationsAvailable = false }
                delay(2500)
            }
        }
    }
    cancelTarget?.let { operation ->
        AlertDialog(onDismissRequest = { cancelTarget = null },
            title = { Text(tr("ui_63")) },
            text = { Text(games.firstOrNull { it.id == operation.gameId }?.title ?: tr("ui_59")) },
            confirmButton = { TextButton(enabled = online && !busy, onClick = {
                cancelTarget = null
                runRequest {
                    require(operation.id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
                    withContext(Dispatchers.IO) {
                        requireNotNull(client).request("/operations/" + operation.id + "/cancel", JSONObject(), token, UUID.randomUUID().toString())
                    }
                }
            }) { Text(tr("ui_63")) } },
            dismissButton = { TextButton(onClick = { cancelTarget = null }) { Text(tr("ui_64")) } })
    }
    LaunchedEffect(token, notifications) {
        val service = android.content.Intent(context, ConnectEventService::class.java)
        if (token.isNotBlank() && notifications) {
            androidx.core.content.ContextCompat.startForegroundService(context, service)
        } else {
            context.stopService(service)
        }
    }
    val coverDirectory = remember(context, fingerprint) { java.io.File(context.cacheDir, "covers-" + java.security.MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray()).joinToString("") { "%02x".format(it) }) }
    val selectedGame = games.firstOrNull { it.id == selectedGameId }
    Scaffold(bottomBar = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            listOf("Home" to "⌂", "Library" to "▦", "Devices" to "▣", "Settings" to "⚙").forEach { (name, glyph) ->
                NavigationBarItem(selected = tab == name, onClick = { tab = name },
                    icon = { DeversGlyph(name, Modifier.size(24.dp)) },
                    label = { Text(tr(when(name) { "Home" -> "ui_0"; "Library" -> "ui_1"; "Devices" -> "ui_2"; else -> "ui_3" })) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    DeversGlyph("Brand", Modifier.size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Devers Connect", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(tr("ui_4", installedVersion), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DeversGlyph("Devices", Modifier.size(22.dp))
            }
            if (selectedGame != null && tab == "Library") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    openGameTabs.mapNotNull { id -> games.firstOrNull { it.id == id } }.forEach { gameTab ->
                        FilterChip(selected = selectedGameId == gameTab.id, onClick = { selectedGameId = gameTab.id }, label = { Text(gameTab.title, maxLines = 1) })
                        TextButton(onClick = {
                            openGameTabs = openGameTabs.filterNot { it == gameTab.id }
                            if (selectedGameId == gameTab.id) selectedGameId = openGameTabs.lastOrNull()
                        }) { Text("×") }
                    }
                }
                val game = selectedGame
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(game.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { selectedGameId = null }) { Text(tr("ui_64")) }
                }
                GameCover(game, coverDirectory, client, token, online, Modifier.fillMaxWidth().height(220.dp))
                if (game.description.isNotBlank()) Text(game.description, style = MaterialTheme.typography.bodyMedium)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val metadata = game.ecosystem
                        metadata.catalogId?.let { Text("Devers ID · $it") }
                        metadata.version?.let { Text(tr("ui_4", it)) }
                        metadata.enabled?.let { count ->
                            Text(tr("mods_enabled", count))
                            metadata.profile?.let { Text(tr("mods_profile", it)) }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(tr("ui_78")); Text(tr("ui_47", game.playtime / 60)) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(tr("ui_72")); Text(game.launchCount.toString()) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(tr("ui_73")); Text(game.gameType) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(tr("ui_74")); Text(if (game.sizeBytes > 0) String.format(java.util.Locale.ROOT, "%.1f MB", game.sizeBytes / 1048576.0) else "—") }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(tr("ui_75")); Text(tr(when (game.state) { "running" -> "ui_76"; "extracting" -> "ui_61"; else -> "ui_77" })) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(enabled = online && !busy, onClick = { runRequest {
                        val updated = withContext(Dispatchers.IO) { requireNotNull(client).request("/games/" + game.id + "/favorite", JSONObject().put("favorite", !game.favorite), token) }
                        games = games.map { if (it.id == game.id) it.copy(favorite = updated.optBoolean("favorite", !game.favorite)) else it }
                    } }, modifier = Modifier.weight(1f)) { Text(tr(if (game.favorite) "ui_85" else "ui_84")) }
                    if (game.state == "running") {
                        Button(enabled = online && !busy, onClick = { runRequest { withContext(Dispatchers.IO) { requireNotNull(client).request("/games/" + game.id + "/stop", JSONObject(), token, UUID.randomUUID().toString()) } } }, modifier = Modifier.weight(1f)) { Text(tr("ui_86")) }
                    } else {
                        Button(enabled = online && !busy && game.state != "extracting", onClick = { runRequest {
                            withContext(Dispatchers.IO) { requireNotNull(client).request("/games/" + game.id + "/launch", JSONObject(), token, UUID.randomUUID().toString()) }
                            launchTitle = game.title; status = "ui_48"
                        } }, modifier = Modifier.weight(1f)) { Text(tr("ui_29")) }
                    }
                }
            } else {
            AnimatedVisibility(visible = tab != "Home" || busy) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (status == "ui_48") tr(status, launchTitle) else tr(status), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (errorDetail.isNotBlank()) {
                        Text(errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (tab == "Home") {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surface))).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(32.dp))) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeversGlyph("Devices", Modifier.size(52.dp))
                        Text(tr("ui_5"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (token.isEmpty()) tr("ui_6") else if (online) tr("ui_39") else tr("ui_37"))
                        if (errorDetail.isNotBlank()) Text(errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        Button(onClick = { tab = if (token.isEmpty()) "Devices" else "Library" }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (token.isEmpty()) tr("ui_8") else tr("ui_9"))
                        }
                    }
                }
                Text(tr("ui_10"), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile(tr("ui_1"), if (token.isEmpty()) "—" else games.size.toString(), "Library", Modifier.weight(1f))
                    StatTile(tr("ui_28"), if (token.isEmpty()) "—" else games.count { it.favorite }.toString(), "Heart", Modifier.weight(1f))
                }
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        DeversGlyph("Library", Modifier.size(30.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(if (token.isEmpty()) "—" else tr("ui_47", games.sumOf { it.playtime } / 60), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        DeversGlyph("Shield", Modifier.size(30.dp))
                        Spacer(Modifier.width(14.dp))
                        Column { Text(tr("ui_13"), fontWeight = FontWeight.Medium); Text(tr("ui_14"), style = MaterialTheme.typography.bodySmall) }
                    }
                }
                Card(onClick = { tab = "Operations" }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        DeversGlyph("Library", Modifier.size(28.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(tr("ui_59"), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Text(if (operationsAvailable) operations.size.toString() else "—")
                        Spacer(Modifier.width(8.dp))
                        Text("›")
                    }
                }
            } else if (tab == "Operations") {
                Text(tr("ui_59"), style = MaterialTheme.typography.headlineSmall)
                if (!operationsAvailable) Text(tr("ui_62"))
                else if (operations.isEmpty()) Text(tr("ui_60"))
                else operations.forEach { operation ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(games.firstOrNull { it.id == operation.gameId }?.title ?: tr("ui_59"), style = MaterialTheme.typography.titleMedium)
                            Text(if (operation.state == "extracting") tr("ui_61") else operation.state)
                            if (operation.total > 0 && operation.done >= 0) {
                                val fraction = (operation.done.toDouble() / operation.total).coerceIn(0.0, 1.0).toFloat()
                                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                                Text("${(fraction * 100).toInt()}%")
                            } else LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (operation.state == "extracting") OutlinedButton(enabled = online && !busy, onClick = { cancelTarget = operation }) { Text(tr("ui_63")) }
                        }
                    }
                }
                TextButton(onClick = { tab = "Home" }) { Text(tr("ui_0")) }
            } else if (tab == "Settings") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr("ui_87"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (token.isNotBlank()) origin else tr("ui_88"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(enabled = !busy, onClick = { clearLocalPairing() }, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("ui_89"))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("ui_65"), Modifier.weight(1f))
                    Switch(checked = notifications, onCheckedChange = { enabled ->
                        if (enabled && android.os.Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else {
                            notifications = enabled
                            prefs.edit().putBoolean("notifications", enabled).apply()
                            if (!enabled) context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
                        }
                    })
                }
                Text(tr("ui_83"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(tr("ui_3"), style = MaterialTheme.typography.headlineSmall)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("ui_50"), Modifier.weight(1f))
                            Switch(checked = autoUpdates, onCheckedChange = {
                                autoUpdates = it
                                prefs.edit().putBoolean("auto_updates", it).apply()
                            })
                        }
                        Button(enabled = !checking, onClick = { scope.launch { checkUpdates(true) } }) { Text(tr("ui_49")) }
                        if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (updateStatus.isNotEmpty()) Text(tr(updateStatus))
                        if (updateStatus == "ui_52" && errorDetail.isNotBlank()) Text(errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        if (updateStatus == "ui_81" && errorDetail.isNotBlank()) Text(errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tr("ui_55"), fontWeight = FontWeight.SemiBold)
                        listOf("system" to "ui_56", "light" to "ui_57", "dark" to "ui_58").forEach { (mode, key) ->
                            TextButton(onClick = { onAppearance(mode) }, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(tr(key), Modifier.weight(1f))
                                    RadioButton(selected = appearance == mode, onClick = null)
                                }
                            }
                        }
                    }
                }
                Card(onClick = { languageDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        DeversGlyph("Settings", Modifier.size(26.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("ui_44"), fontWeight = FontWeight.SemiBold)
                            Text(if (language == "system") tr("ui_45") + " · " + languages.first { it.first == effective }.second else languages.first { it.first == effective }.second, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("›", style = MaterialTheme.typography.headlineSmall)
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(tr("ui_11"), style = MaterialTheme.typography.titleLarge)
                        Text(tr("ui_12", installedVersion))
                        Text(tr("ui_13"))
                        Text(tr("ui_14"))
                    }
                }
            } else if (tab == "Devices" && token.isEmpty()) {
                Button(enabled = !busy && polling.isEmpty(), onClick = {
                    scanner.launch(ScanOptions().setOrientationLocked(true).setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(tr("ui_43")).setBeepEnabled(false))
                }) { Text(tr("ui_15")) }
                TextButton(onClick = { manual = !manual }) { Text(if (manual) tr("ui_16") else tr("ui_17")) }
                if (manual) {
                OutlinedTextField(origin, { origin = it }, label = { Text(tr("ui_18")) }, singleLine = true, enabled = !busy && polling.isEmpty())
                OutlinedTextField(fingerprint, { fingerprint = it }, label = { Text(tr("ui_19")) }, enabled = !busy && polling.isEmpty())
                Text(tr("ui_20"))
                OutlinedTextField(secret, { secret = it }, label = { Text(tr("ui_21")) }, enabled = !busy && polling.isEmpty(), visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                Button(enabled = !busy && polling.isEmpty(), onClick = {
                    runRequest {
                        val c = ConnectClient(origin, fingerprint)
                        val result = withContext(Dispatchers.IO) {
                            c.request("/pair", JSONObject().put("secret", secret).put("device_name", android.os.Build.MODEL))
                        }
                        client = c
                        polling = result.getString("polling_secret")
                        secret = ""
                        status = "ui_38"
                    }
                }) { Text(tr("ui_22")) }
                }
                if (polling.isNotEmpty()) {
                    Button(enabled = !busy, onClick = {
                        runRequest {
                            val c = requireNotNull(client)
                            val result = withContext(Dispatchers.IO) {
                                c.request("/pair/status", JSONObject().put("polling_secret", polling))
                            }
                            token = result.optString("token")
                            if (token.isNotEmpty()) { vault.save(origin, fingerprint, token); polling = ""; status = "ui_39"; tab = "Library" }
                            else status = "ui_40"
                        }
                    }) { Text(tr("ui_23")) }
                    TextButton(enabled = !busy, onClick = { polling = ""; client = null }) { Text(tr("ui_24")) }
                }
            } else if (tab == "Library" && token.isNotEmpty()) {
                Button(enabled = !busy, onClick = {
                    runRequest {
                        refreshLibrary()
                        status = "ui_41"
                    }
                }) { Text(tr("ui_25")) }
                Text(tr("ui_26"), style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(search, { search = it }, label = { Text(tr("ui_27")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text(tr("ui_28")) })
                Text(tr("ui_46", games.size), style = MaterialTheme.typography.labelMedium)
                games.filter { it.title.contains(search, ignoreCase = true) && (!favoritesOnly || it.favorite) }.forEach { game ->
                    val id = game.id
                    val title = game.title
                    Card(onClick = { if (id !in openGameTabs) openGameTabs = openGameTabs + id; selectedGameId = id }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            GameCover(game, coverDirectory, client, token, online, Modifier.size(64.dp, 88.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium)
                                Text(tr("ui_47", game.playtime / 60), style = MaterialTheme.typography.bodySmall)
                                TextButton(enabled = !busy && online, contentPadding = PaddingValues(0.dp), onClick = {
                                    runRequest {
                                        val updated = withContext(Dispatchers.IO) {
                                            requireNotNull(client).request("/games/" + id + "/favorite", JSONObject().put("favorite", !game.favorite), token)
                                        }
                                        games = games.map { if (it.id == id) it.copy(favorite = updated.optBoolean("favorite", !game.favorite)) else it }
                                    }
                                }) { Text(tr(if (game.favorite) "ui_85" else "ui_84")) }
                            }
                            if (game.state == "running") {
                                Button(enabled = !busy && online, onClick = {
                                    runRequest {
                                        withContext(Dispatchers.IO) {
                                            requireNotNull(client).request("/games/" + id + "/stop", JSONObject(), token, UUID.randomUUID().toString())
                                        }
                                    }
                                }) { Text(tr("ui_86")) }
                            } else Button(enabled = !busy && online && game.state != "extracting", onClick = {
                                runRequest {
                                    require(id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
                                    withContext(Dispatchers.IO) {
                                        requireNotNull(client).request("/games/" + id + "/launch", JSONObject(), token, UUID.randomUUID().toString())
                                    }
                                    launchTitle = title
                                    status = "ui_48"
                                }
                            }) {
                                Text(tr(when (game.state) {
                                    "running" -> "ui_76"
                                    "extracting" -> "ui_61"
                                    else -> "ui_29"
                                }))
                            }
                        }
                    }
                }
            } else if (tab == "Devices") {
                Text(tr("ui_30"), style = MaterialTheme.typography.headlineSmall)
                Text(origin)
                TextButton(enabled = !busy, onClick = {
                    runRequest {
                        withContext(Dispatchers.IO) { requireNotNull(client).request("/devices/self/revoke", JSONObject(), token = token) }
                        clearLocalPairing()
                    }
                }) { Text(tr("ui_31")) }
                OutlinedButton(enabled = !busy, onClick = { clearLocalPairing() }, modifier = Modifier.fillMaxWidth()) { Text(tr("ui_89")) }
            } else {
                Text(tr("ui_32"))
                Button(onClick = { tab = "Devices" }) { Text(tr("ui_33")) }
            }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

private fun decodeGames(array: org.json.JSONArray): List<GameSummary> =
    (0 until array.length()).map {
        val item = array.getJSONObject(it)
        GameSummary(
            item.getString("id"), item.getString("title"), item.optBoolean("favorite"),
            item.optLong("playtime_seconds"), item.optString("state", "idle"),
            item.optBoolean("cover_available"), item.optLong("cover_version"),
            item.optInt("launch_count"), item.optLong("last_played"), item.optString("type", "game"),
            item.optLong("size_bytes"), item.optString("description"),
            ecosystem = EcosystemSummary.read(item)
        )
    }

private data class OperationSummary(val id: String, val gameId: String, val state: String, val done: Long, val total: Long)

private data class GameSummary(
    val id: String,
    val title: String,
    val favorite: Boolean,
    val playtime: Long,
    val state: String,
    val coverAvailable: Boolean,
    val coverVersion: Long = 0,
    val launchCount: Int = 0,
    val lastPlayed: Long = 0,
    val gameType: String = "game",
    val sizeBytes: Long = 0,
    val description: String = "",
    val ecosystem: EcosystemSummary = EcosystemSummary()
)

@Composable
private fun StatTile(label: String, value: String, glyph: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DeversGlyph(glyph, Modifier.size(24.dp))
            Text(value, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun DeversGlyph(name: String, modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun line(x: Float,y: Float,a: Float,b: Float) = drawLine(ink, Offset(x*u,y*u), Offset(a*u,b*u), 1.7f*u, StrokeCap.Round)
        fun path(vararg points: Pair<Float,Float>, closed: Boolean = false) {
            val p = Path()
            points.forEachIndexed { i, q -> if(i==0) p.moveTo(q.first*u,q.second*u) else p.lineTo(q.first*u,q.second*u) }
            if(closed) p.close()
            drawPath(p, ink, style=Stroke(1.7f*u, cap=StrokeCap.Round))
        }
        when(name) {
            "Home" -> path(3f to 11f,12f to 3f,21f to 11f,19f to 11f,19f to 21f,5f to 21f,5f to 11f,closed=true)
            "Library" -> { for(x in listOf(4f,10f,16f)) drawRoundRect(ink,Offset(x*u,4*u),Size(4*u,16*u),androidx.compose.ui.geometry.CornerRadius(u),style=Stroke(1.5f*u)) }
            "Devices" -> { drawRoundRect(ink,Offset(2*u,3*u),Size(20*u,14*u),androidx.compose.ui.geometry.CornerRadius(2*u),style=Stroke(1.7f*u)); line(12f,17f,12f,21f); line(7f,21f,17f,21f) }
            "Settings" -> { drawCircle(ink,7*u,Offset(12*u,12*u),style=Stroke(1.7f*u)); drawCircle(ink,2.5f*u,Offset(12*u,12*u),style=Stroke(1.7f*u)); for(i in 0..7){ val a=i*Math.PI/4; line((12+7*kotlin.math.cos(a)).toFloat(),(12+7*kotlin.math.sin(a)).toFloat(),(12+10*kotlin.math.cos(a)).toFloat(),(12+10*kotlin.math.sin(a)).toFloat()) } }
            "Shield" -> { path(12f to 2f,21f to 6f,19f to 16f,12f to 22f,5f to 16f,3f to 6f,closed=true); path(8f to 12f,11f to 15f,16f to 9f) }
            "Heart" -> { val p=Path().apply { moveTo(12*u,21*u); cubicTo(0f,13*u,1*u,3*u,7*u,4*u); cubicTo(10*u,4*u,12*u,7*u,12*u,7*u); cubicTo(12*u,7*u,14*u,4*u,17*u,4*u); cubicTo(23*u,3*u,24*u,13*u,12*u,21*u) }; drawPath(p,ink,style=Stroke(1.7f*u)) }
            else -> { val p=Path().apply { moveTo(12*u,1*u); quadraticBezierTo(14*u,10*u,23*u,12*u); quadraticBezierTo(14*u,14*u,12*u,23*u); quadraticBezierTo(10*u,14*u,1*u,12*u); quadraticBezierTo(10*u,10*u,12*u,1*u); close() }; drawPath(p,ink) }
        }
    }
}

@Composable
private fun GameCover(game: GameSummary, directory: java.io.File, client: ConnectClient?, token: String, online: Boolean, modifier: Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, game.id, directory, online, token, game.coverAvailable, game.coverVersion) {
        value = withContext(Dispatchers.IO) {
            if (!game.id.matches(Regex("[A-Za-z0-9_-]{1,128}"))) return@withContext null
            val file = java.io.File(directory, game.id + ".jpg")
            fun decode(): android.graphics.Bitmap? = if (file.isFile && file.length() <= 262144) android.graphics.BitmapFactory.decodeFile(file.path) else null
            val cached = decode()
            if (online && game.coverAvailable && client != null && token.isNotEmpty() && (cached == null || System.currentTimeMillis() - file.lastModified() > 86400000L || (game.coverVersion > 0 && file.lastModified() < game.coverVersion * 1000L))) {
                try {
                    val response = client.request("/games/" + game.id + "/cover", token = token)
                    val encoded = response.getString("data")
                    require(encoded.length <= 350000 && response.getString("mime") == "image/jpeg")
                    val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                    require(bytes.size <= 262144)
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    require(bounds.outWidth in 1..480 && bounds.outHeight in 1..480)
                    val image = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (image != null) {
                        directory.mkdirs()
                        val atomic = android.util.AtomicFile(file)
                        val stream = atomic.startWrite()
                        try { stream.write(bytes); atomic.finishWrite(stream) }
                        catch (e: Exception) { atomic.failWrite(stream); throw e }
                    }
                    image
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { cached }
            } else cached
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else DeversGlyph("Library", Modifier.size(30.dp))
    }
}
