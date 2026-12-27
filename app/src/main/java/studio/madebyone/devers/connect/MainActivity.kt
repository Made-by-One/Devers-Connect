package studio.madebyone.devers.connect

import android.os.Bundle
import androidx.core.view.WindowCompat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.alpha
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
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
            var accent by remember { mutableStateOf(preferences.getString("accent", "default") ?: "default") }
            var glass by remember { mutableStateOf(preferences.getBoolean("glass", true)) }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            DeversTheme(dark, accent, glass) {
                DeversBackdrop {
                    ConnectScreen(appearance, { appearance = it; preferences.edit().putString("appearance", it).apply() },
                        accent, { accent = it; preferences.edit().putString("accent", it).apply() },
                        glass, { glass = it; preferences.edit().putBoolean("glass", it).apply() })
                }
            }
        }
    }
}

@Composable
fun ConnectScreen(
    appearance: String, onAppearance: (String) -> Unit,
    accent: String, onAccent: (String) -> Unit,
    glass: Boolean, onGlass: (Boolean) -> Unit
) {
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
                        MotionTextButton(onClick = {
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
    var tab by rememberSaveable { mutableStateOf("Home") }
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
    var selectedGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var runningOnly by rememberSaveable { mutableStateOf(false) }
    var gridMode by remember { mutableStateOf(prefs.getBoolean("library_grid", true)) }
    var sortMode by remember { mutableStateOf(prefs.getString("library_sort", "name") ?: "name") }
    val libraryScroll = rememberLazyGridState()
    var accentDialog by remember { mutableStateOf(false) }
    var accentInput by remember { mutableStateOf("") }
    var resetConfirmation by remember { mutableStateOf(false) }
    var revokeConfirmation by remember { mutableStateOf(false) }
    var stopTarget by remember { mutableStateOf<GameSummary?>(null) }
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
            confirmButton = { MotionTextButton(enabled = !downloadingUpdate, onClick = {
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
    fun scanPairingCode() {
        tab = "Devices"
        scanner.launch(ScanOptions().setOrientationLocked(true)
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(tr("ui_43")).setBeepEnabled(false))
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
            confirmButton = { MotionTextButton(enabled = online && !busy, onClick = {
                cancelTarget = null
                runRequest {
                    require(operation.id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
                    withContext(Dispatchers.IO) {
                        requireNotNull(client).request("/operations/" + operation.id + "/cancel", JSONObject(), token, UUID.randomUUID().toString())
                    }
                }
            }) { Text(tr("ui_63")) } },
            dismissButton = { MotionTextButton(onClick = { cancelTarget = null }) { Text(tr("ui_64")) } })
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
    val libraryVisible = tab == "Library" && selectedGame == null && token.isNotEmpty()
    val visibleGames = games.filter {
        it.title.contains(search, ignoreCase = true) && (!favoritesOnly || it.favorite) &&
            (!runningOnly || it.state == "running")
    }.let { list ->
        when (sortMode) {
            "time" -> list.sortedByDescending { it.playtime }
            "recent" -> list.sortedByDescending { it.lastPlayed }
            else -> list.sortedBy { it.title.lowercase(Locale.ROOT) }
        }
    }
    fun openGame(game: GameSummary) { selectedGameId = game.id; tab = "Library" }
    fun toggleFavorite(game: GameSummary) {
        runRequest {
            require(game.id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
            val connection = requireNotNull(client)
            val sessionToken = token
            val updated = withContext(Dispatchers.IO) {
                connection.request("/games/" + game.id + "/favorite", JSONObject().put("favorite", !game.favorite), sessionToken)
            }
            if (client === connection && token == sessionToken) {
                games = games.map { if (it.id == game.id) it.copy(favorite = updated.optBoolean("favorite", !game.favorite)) else it }
            }
        }
    }
    fun launchGame(game: GameSummary) {
        runRequest {
            require(game.id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
            val connection = requireNotNull(client)
            val sessionToken = token
            withContext(Dispatchers.IO) {
                connection.request("/games/" + game.id + "/launch", JSONObject(), sessionToken, UUID.randomUUID().toString())
            }
            launchTitle = game.title
            status = "ui_48"
        }
    }
    BackHandler(enabled = tab != "Home" || selectedGameId != null) {
        if (tab == "Library" && selectedGameId != null) selectedGameId = null else { selectedGameId = null; tab = "Home" }
    }
    LaunchedEffect(search, favoritesOnly, runningOnly, sortMode, gridMode) {
        libraryScroll.scrollToItem(0)
    }
    if (accentDialog) {
        val validAccent = accentInput.matches(Regex("#?[0-9a-fA-F]{6}"))
        AlertDialog(onDismissRequest = { accentDialog = false },
            title = { Text(tr("ui_90")) },
            text = { OutlinedTextField(accentInput, { accentInput = it.take(7) }, label = { Text(tr("ui_91")) },
                singleLine = true, isError = accentInput.isNotEmpty() && !validAccent, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { MotionTextButton(enabled = validAccent, onClick = {
                onAccent("#" + accentInput.removePrefix("#").uppercase(Locale.ROOT)); accentDialog = false
            }) { Text(tr("ui_92")) } },
            dismissButton = { MotionTextButton(onClick = { accentDialog = false }) { Text(tr("ui_64")) } })
    }
    if (resetConfirmation || revokeConfirmation) {
        val revoke = revokeConfirmation
        val label = tr(if (revoke) "ui_31" else "ui_89")
        AlertDialog(onDismissRequest = { resetConfirmation = false; revokeConfirmation = false },
            title = { Text(label) }, text = { Text(tr("ui_88")) },
            confirmButton = { MotionTextButton(enabled = !busy && (!revoke || online), onClick = {
                resetConfirmation = false; revokeConfirmation = false
                if (revoke) runRequest {
                    withContext(Dispatchers.IO) { requireNotNull(client).request("/devices/self/revoke", JSONObject(), token = token) }
                    clearLocalPairing()
                } else clearLocalPairing()
            }) { Text(label) } },
            dismissButton = { MotionTextButton(onClick = { resetConfirmation = false; revokeConfirmation = false }) { Text(tr("ui_64")) } })
    }
    stopTarget?.let { target ->
        AlertDialog(onDismissRequest = { stopTarget = null }, title = { Text(tr("ui_86")) },
            text = { Text(target.title) },
            confirmButton = { MotionTextButton(enabled = online && !busy, onClick = {
                stopTarget = null
                runRequest {
                    require(target.id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
                    withContext(Dispatchers.IO) { requireNotNull(client).request("/games/" + target.id + "/stop", JSONObject(), token, UUID.randomUUID().toString()) }
                }
            }) { Text(tr("ui_86")) } },
            dismissButton = { MotionTextButton(onClick = { stopTarget = null }) { Text(tr("ui_64")) } })
    }
    val screenKey = if (tab == "Library" && selectedGame != null) "Game:" + selectedGame.id else tab
    // Animate the current screen in place: never compose two sets of request controls.
    val entrance = remember { Animatable(1f) }
    LaunchedEffect(screenKey) {
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(190))
    }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, bottomBar = {
        NavigationBar(
            modifier = Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(36.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(36.dp)),
            windowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (glass) 0.94f else 1f),
            contentColor = MaterialTheme.colorScheme.onSurface, tonalElevation = 0.dp) {
            listOf("Home", "Library", "Devices", "Settings").forEach { name ->
                val active = tab == name || (name == "Home" && tab == "Operations")
                val iconScale by animateFloatAsState(if (active) 1.10f else 1f, tween(180), label = "navigation scale")
                NavigationBarItem(selected = active, onClick = {
                    if (name == "Library") selectedGameId = null
                    tab = name
                },
                    icon = { DeversGlyph(name, Modifier.size(24.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale }) },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    alwaysShowLabel = false,
                    label = { Text(tr(when(name) { "Home" -> "ui_0"; "Library" -> "ui_1"; "Devices" -> "ui_2"; else -> "ui_3" }), maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).graphicsLayer {
                alpha = 0.72f + 0.28f * entrance.value
                translationY = (1f - entrance.value) * 7.dp.toPx()
            }.then(if (libraryVisible) Modifier else Modifier.verticalScroll(rememberScrollState()))
            .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                        DeversGlyph("Brand", Modifier.size(26.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Devers Connect", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(tr("ui_4", installedVersion), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                MotionIconButton(onClick = { tab = "Operations" }) { DeversGlyph("Activity", Modifier.size(24.dp).semantics { contentDescription = tr("ui_59") }) }
            }
            if (selectedGame != null && tab == "Library") {
                val game = selectedGame
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(game.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    MotionTextButton(onClick = { selectedGameId = null }) { Text(tr("ui_64")) }
                }
                GameCover(game, coverDirectory, client, token, online, Modifier.fillMaxWidth().heightIn(max = 260.dp).aspectRatio(16f / 10f))
                if (!online) Text(tr("ui_62"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                if (game.description.isNotBlank()) Text(game.description, style = MaterialTheme.typography.bodyMedium)
                GlassCard(Modifier.fillMaxWidth()) {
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
                if (game.state == "running") {
                    MotionButton(enabled = online && !busy, onClick = { stopTarget = game },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(tr("ui_86")) }
                } else {
                    MotionButton(enabled = online && !busy && game.state !in setOf("extracting", "launching", "queued", "cancelling"),
                        onClick = { launchGame(game) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text(tr(if (game.state == "extracting") "ui_61" else "ui_29"))
                    }
                }
                MotionOutlinedButton(enabled = online && !busy, onClick = { toggleFavorite(game) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr(if (game.favorite) "ui_85" else "ui_84"))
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
            AnimatedVisibility(visible = token.isNotEmpty() && !online && tab != "Home",
                enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(180))) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(tr("ui_62"), Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
                }
            }
            if (tab == "Home") {
                val colors = MaterialTheme.colorScheme
                val heroShape = RoundedCornerShape(30.dp)
                Box(Modifier.fillMaxWidth().clip(heroShape).background(colors.surface)
                    .border(1.dp, colors.outlineVariant, heroShape)) {
                    SignalField(if (accent == "default") DeversPalette.darkAccent else colors.primary,
                        Modifier.matchParentSize())
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                            DeversGlyph("Devices", Modifier.size(26.dp))
                        }
                        Text(tr("ui_5"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (token.isEmpty()) tr("ui_34") else if (online) tr("ui_39") else tr("ui_62"),
                            color = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (errorDetail.isNotBlank()) Text(errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        MotionButton(
                            enabled = token.isNotEmpty() || (!busy && polling.isEmpty()),
                            onClick = { if (token.isEmpty()) scanPairingCode() else tab = "Library" },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) {
                            DeversGlyph(if (token.isEmpty()) "Scan" else "Library", Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(if (token.isEmpty()) tr("ui_15") else tr("ui_9"))
                        }
                    }
                }
                if (token.isEmpty()) {
                    Text(tr("ui_8"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            listOf("pair_desktop", "ui_20").forEachIndexed { index, key ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(16.dp))
                                        .background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                                        Text((index + 1).toString(), style = MaterialTheme.typography.labelLarge)
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Text(tr(key), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            HorizontalDivider(color = colors.outlineVariant)
                            MotionOutlinedButton(
                                enabled = !busy && polling.isEmpty(),
                                onClick = { manual = true; tab = "Devices" },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { Text(tr("ui_17")) }
                        }
                    }
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            DeversGlyph("Shield", Modifier.size(30.dp))
                            Spacer(Modifier.width(14.dp))
                            Column { Text(tr("ui_13"), fontWeight = FontWeight.Medium); Text(tr("ui_14"), style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                } else {
                    Text(tr("ui_10"), style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatTile(tr("ui_1"), games.size.toString(), "Library", Modifier.weight(1f))
                        StatTile(tr("ui_28"), games.count { it.favorite }.toString(), "Heart", Modifier.weight(1f))
                    }
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            DeversGlyph("Clock", Modifier.size(26.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(tr("ui_47", games.sumOf { it.playtime } / 60), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    val quickGroups = listOf(tr("ui_28") to games.filter { it.favorite }.take(12),
                        tr("ui_100") to games.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed }.take(12))
                    quickGroups.forEach { (label, entries) ->
                        if (entries.isNotEmpty()) {
                            Text(label, style = MaterialTheme.typography.titleLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(entries, key = { it.id }) { game ->
                                    GlassCard(onClick = { openGame(game) }, modifier = Modifier.width(128.dp)) {
                                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            GameCover(game, coverDirectory, client, token, online, Modifier.fillMaxWidth().aspectRatio(0.82f))
                                            Text(game.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    GlassCard(onClick = { tab = "Operations" }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            DeversGlyph("Activity", Modifier.size(28.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(tr("ui_59"), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Text(if (operationsAvailable) operations.size.toString() else "—")
                            Spacer(Modifier.width(8.dp))
                            Text("›")
                        }
                        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!online || !operationsAvailable) Text(tr("ui_62"), style = MaterialTheme.typography.bodySmall)
                            else if (operations.isEmpty()) Text(tr("ui_60"), style = MaterialTheme.typography.bodySmall)
                            else operations.take(2).forEach { op ->
                                Text(games.firstOrNull { it.id == op.gameId }?.title ?: tr("ui_59"), style = MaterialTheme.typography.bodySmall)
                                if (op.total > 0 && op.done >= 0) {
                                    val fraction = (op.done.toDouble() / op.total).coerceIn(0.0, 1.0).toFloat()
                                    MotionProgress(fraction, Modifier.fillMaxWidth())
                                    Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                } else LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            } else if (tab == "Operations") {
                Text(tr("ui_59"), style = MaterialTheme.typography.headlineSmall)
                if (!operationsAvailable) Text(tr("ui_62"))
                else if (operations.isEmpty()) Text(tr("ui_60"))
                else operations.forEach { operation ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(games.firstOrNull { it.id == operation.gameId }?.title ?: tr("ui_59"), style = MaterialTheme.typography.titleMedium)
                            Text(tr(when (operation.state) {
                                "extracting" -> "ui_61"; "running" -> "ui_76"; "queued" -> "ui_105"
                                "launching" -> "ui_106"; "cancelling" -> "ui_107"; "completed" -> "ui_66"
                                "cancelled" -> "ui_67"; "failed" -> "ui_68"; else -> "ui_75"
                            }))
                            if (operation.total > 0 && operation.done >= 0) {
                                val fraction = (operation.done.toDouble() / operation.total).coerceIn(0.0, 1.0).toFloat()
                                MotionProgress(fraction, Modifier.fillMaxWidth())
                                Text("${(fraction * 100).toInt()}%")
                            } else LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (operation.state == "extracting") MotionOutlinedButton(enabled = online && !busy, onClick = { cancelTarget = operation }) { Text(tr("ui_63")) }
                        }
                    }
                }
                MotionTextButton(onClick = { tab = "Home" }) { Text(tr("ui_0")) }
            } else if (tab == "Settings") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr("ui_87"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (token.isNotBlank()) origin else tr("ui_88"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MotionOutlinedButton(enabled = !busy && token.isNotBlank(), onClick = { resetConfirmation = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("ui_89"))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("ui_65"), Modifier.weight(1f))
                    MotionSwitch(checked = notifications, onCheckedChange = { enabled ->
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
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("ui_50"), Modifier.weight(1f))
                            MotionSwitch(checked = autoUpdates, onCheckedChange = {
                                autoUpdates = it
                                prefs.edit().putBoolean("auto_updates", it).apply()
                            })
                        }
                        MotionButton(enabled = !checking, onClick = { scope.launch { checkUpdates(true) } }) { Text(tr("ui_49")) }
                        if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (updateStatus.isNotEmpty()) Text(tr(updateStatus))
                        if (updateStatus == "ui_52" && errorDetail.isNotBlank()) Text(errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        if (updateStatus == "ui_81" && errorDetail.isNotBlank()) Text(errorDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tr("ui_55"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        listOf("system" to "ui_56", "light" to "ui_57", "dark" to "ui_58").forEach { (mode, key) ->
                            MotionTextButton(onClick = { onAppearance(mode) }, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(tr(key), Modifier.weight(1f))
                                    RadioButton(selected = appearance == mode, onClick = null)
                                }
                            }
                        }
                    }
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(tr("ui_90"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        AccentSwatches(accent, onAccent, tr("ui_90"), tr("ui_93"))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MotionOutlinedButton(onClick = { accentInput = if (accent == "default") "" else accent; accentDialog = true }, modifier = Modifier.weight(1f)) { Text(tr("ui_91")) }
                            MotionTextButton(onClick = { onAccent("default") }) { Text(tr("ui_93")) }
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("ui_94"), Modifier.weight(1f))
                            MotionSwitch(checked = glass, onCheckedChange = onGlass)
                        }
                    }
                }
                GlassCard(onClick = { languageDialog = true }, modifier = Modifier.fillMaxWidth()) {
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
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(tr("ui_11"), style = MaterialTheme.typography.titleLarge)
                        Text(tr("ui_12", installedVersion))
                        Text(tr("ui_13"))
                        Text(tr("ui_14"))
                    }
                }
            } else if (tab == "Devices" && token.isEmpty()) {
                Text(tr("ui_8"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeversGlyph("Devices", Modifier.size(72.dp))
                        Text(tr("ui_34"), style = MaterialTheme.typography.bodyLarge)
                        Text(tr("ui_14"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                MotionButton(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    enabled = !busy && polling.isEmpty(), onClick = ::scanPairingCode) { Text(tr("ui_15")) }
                MotionTextButton(onClick = { manual = !manual }) { Text(if (manual) tr("ui_16") else tr("ui_17")) }
                AnimatedVisibility(visible = manual, enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(120))) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(origin, { origin = it }, label = { Text(tr("ui_18")) }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = manual && !busy && polling.isEmpty())
                OutlinedTextField(fingerprint, { fingerprint = it }, label = { Text(tr("ui_19")) }, modifier = Modifier.fillMaxWidth(), enabled = manual && !busy && polling.isEmpty())
                Text(tr("ui_20"))
                OutlinedTextField(secret, { secret = it }, label = { Text(tr("ui_21")) }, modifier = Modifier.fillMaxWidth(), enabled = manual && !busy && polling.isEmpty(), visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                MotionButton(enabled = manual && !busy && polling.isEmpty(), modifier = Modifier.fillMaxWidth(), onClick = {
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
                }
                if (polling.isNotEmpty()) {
                    MotionButton(enabled = !busy, onClick = {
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
                    MotionTextButton(enabled = !busy, onClick = { polling = ""; client = null }) { Text(tr("ui_24")) }
                }
            } else if (tab == "Library" && token.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("ui_26"), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    MotionIconButton(enabled = online && !busy, onClick = { runRequest { refreshLibrary(); status = "ui_41" } }) {
                        DeversGlyph("Refresh", Modifier.size(24.dp).semantics { contentDescription = tr("ui_25") })
                    }
                }
                OutlinedTextField(search, { search = it }, label = { Text(tr("ui_27")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MotionChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text(tr("ui_28")) })
                    MotionChip(selected = runningOnly, onClick = { runningOnly = !runningOnly }, label = { Text(tr("ui_76")) })
                    MotionChip(selected = gridMode, onClick = { gridMode = !gridMode; prefs.edit().putBoolean("library_grid", gridMode).apply() },
                        label = { Text(tr(if (gridMode) "ui_95" else "ui_96")) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("ui_46", visibleGames.size), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        MotionTextButton(onClick = { expanded = true }) { Text(tr(when (sortMode) { "time" -> "ui_98"; "recent" -> "ui_99"; else -> "ui_97" }) + "  ▾") }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            listOf("name" to "ui_97", "time" to "ui_98", "recent" to "ui_99").forEach { (value, label) ->
                                DropdownMenuItem(text = { Text(tr(label)) }, onClick = {
                                    sortMode = value; prefs.edit().putString("library_sort", value).apply(); expanded = false
                                })
                            }
                        }
                    }
                }
                if (visibleGames.isEmpty()) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            DeversGlyph("Library", Modifier.size(40.dp))
                            Text(tr("ui_101"))
                            if (search.isNotBlank() || favoritesOnly || runningOnly) MotionTextButton(onClick = { search = ""; favoritesOnly = false; runningOnly = false }) { Text(tr("ui_102")) }
                        }
                    }
                } else {
                    LazyVerticalGrid(columns = if (gridMode) GridCells.Adaptive(144.dp) else GridCells.Fixed(1),
                        state = libraryScroll, modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(visibleGames, key = { it.id }) { game ->
                            GlassCard(onClick = { openGame(game) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (gridMode) GameCover(game, coverDirectory, client, token, online, Modifier.fillMaxWidth().aspectRatio(0.9f))
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!gridMode) GameCover(game, coverDirectory, client, token, online, Modifier.size(56.dp, 72.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(game.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            Text(tr("ui_47", game.playtime / 60), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (game.state == "running") Text(tr("ui_76"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                                        }
                                        val favoriteLabel = tr(if (game.favorite) "ui_85" else "ui_84")
                                        MotionIconButton(enabled = online && !busy, onClick = { toggleFavorite(game) }) {
                                            val tint = if (game.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            CompositionLocalProvider(LocalContentColor provides tint) {
                                                DeversGlyph(if (game.favorite) "HeartFilled" else "Heart", Modifier.size(24.dp).semantics { contentDescription = favoriteLabel })
                                            }
                                        }
                                    }
                                    val pending = game.state in setOf("extracting", "launching", "queued", "cancelling")
                                    MotionButton(enabled = online && !busy && !pending, onClick = {
                                        if (game.state == "running") stopTarget = game else launchGame(game)
                                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                        Text(tr(when (game.state) { "running" -> "ui_86"; "extracting" -> "ui_61"; "launching" -> "ui_106"; "queued" -> "ui_105"; "cancelling" -> "ui_107"; else -> "ui_29" }), maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (tab == "Devices") {
                Text(tr("ui_30"), style = MaterialTheme.typography.headlineSmall)
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeversGlyph("Devices", Modifier.size(52.dp))
                        Text(origin, style = MaterialTheme.typography.titleMedium)
                        Text(tr(if (online) "ui_39" else "ui_62"), color = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        Text(tr("ui_13"), style = MaterialTheme.typography.bodySmall)
                        MotionOutlinedButton(enabled = !busy && online, onClick = { revokeConfirmation = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("ui_31")) }
                        MotionTextButton(enabled = !busy, onClick = { resetConfirmation = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("ui_89")) }
                    }
                }
            } else {
                Text(tr("ui_32"))
                MotionButton(onClick = { tab = "Devices" }) { Text(tr("ui_33")) }
            }
            }
            AnimatedVisibility(visible = busy, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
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
            item.optLong("size_bytes"), item.optString("description"), ecosystem = EcosystemSummary.read(item)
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
private fun SignalField(tint: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.78f), tint.copy(alpha = 0f)),
            Offset(w * 0.91f, h), w * 0.55f), w * 0.55f, Offset(w * 0.91f, h))
        val step = 8.dp.toPx()
        val pixel = 3.dp.toPx()
        for (x in 1..16) for (y in 1..10) {
            if ((13*x + 7*y + x*y) % 31 > x + 2*y) {
                drawRect(Color.White.copy(alpha = (11-y)*0.042f),
                    Offset(w-x*step, h-y*step), Size(pixel, pixel))
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, glyph: String, modifier: Modifier) {
    GlassCard(modifier, shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(value, Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.SemiBold)
                DeversGlyph(glyph, Modifier.size(22.dp))
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            "Clock" -> {
                drawCircle(ink, 9*u, Offset(12*u,12*u), style = Stroke(1.7f*u))
                path(12f to 7f, 12f to 12f, 16f to 14f)
            }
            "Scan" -> {
                path(3f to 8f, 3f to 3f, 8f to 3f)
                path(16f to 3f, 21f to 3f, 21f to 8f)
                path(3f to 16f, 3f to 21f, 8f to 21f)
                path(16f to 21f, 21f to 21f, 21f to 16f)
                line(4f,12f,20f,12f)
            }
            "Home" -> path(3f to 11f,12f to 3f,21f to 11f,19f to 11f,19f to 21f,5f to 21f,5f to 11f,closed=true)
            "Library" -> { for(x in listOf(4f,10f,16f)) drawRoundRect(ink,Offset(x*u,4*u),Size(4*u,16*u),androidx.compose.ui.geometry.CornerRadius(u),style=Stroke(1.5f*u)) }
            "Devices" -> { drawRoundRect(ink,Offset(2*u,3*u),Size(20*u,14*u),androidx.compose.ui.geometry.CornerRadius(2*u),style=Stroke(1.7f*u)); line(12f,17f,12f,21f); line(7f,21f,17f,21f) }
            "Settings" -> { drawCircle(ink,7*u,Offset(12*u,12*u),style=Stroke(1.7f*u)); drawCircle(ink,2.5f*u,Offset(12*u,12*u),style=Stroke(1.7f*u)); for(i in 0..7){ val a=i*Math.PI/4; line((12+7*kotlin.math.cos(a)).toFloat(),(12+7*kotlin.math.sin(a)).toFloat(),(12+10*kotlin.math.cos(a)).toFloat(),(12+10*kotlin.math.sin(a)).toFloat()) } }
            "Shield" -> { path(12f to 2f,21f to 6f,19f to 16f,12f to 22f,5f to 16f,3f to 6f,closed=true); path(8f to 12f,11f to 15f,16f to 9f) }
            "Heart", "HeartFilled" -> { val p=Path().apply { moveTo(12*u,21*u); cubicTo(0f,13*u,1*u,3*u,7*u,4*u); cubicTo(10*u,4*u,12*u,7*u,12*u,7*u); cubicTo(12*u,7*u,14*u,4*u,17*u,4*u); cubicTo(23*u,3*u,24*u,13*u,12*u,21*u) }; if (name == "HeartFilled") drawPath(p, ink) else drawPath(p,ink,style=Stroke(1.7f*u)) }
            "Activity" -> path(2f to 12f,7f to 12f,10f to 5f,14f to 19f,17f to 12f,22f to 12f)
            "Refresh" -> { drawArc(ink, 40f, 290f, false, Offset(4*u,4*u), Size(16*u,16*u), style=Stroke(1.7f*u)); path(20f to 3f,20f to 10f,13f to 10f) }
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
        val coverAlpha by animateFloatAsState(if (image != null) 1f else 0f, tween(220), label = "cover")
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            DeversGlyph("Library", Modifier.size(30.dp))
        }
        if (image != null) Image(image.asImageBitmap(), contentDescription = null,
            modifier = Modifier.fillMaxSize().alpha(coverAlpha), contentScale = ContentScale.Crop)
    }
}
