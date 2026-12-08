package studio.madebyone.devers.connect

import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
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
            MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, onPrimary = Color.Black), shapes = Shapes(small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(24.dp), large = RoundedCornerShape(32.dp))) {
                ConnectScreen()
            }
        }
    }
}

@Composable
fun ConnectScreen() {
    val context = LocalContext.current
    fun tr(key: String): String {
        val id = context.resources.getIdentifier(key, "string", context.packageName)
        return context.getString(id)
    }
    var tab by remember { mutableStateOf("Home") }
    var manual by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var polling by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var client by remember { mutableStateOf<ConnectClient?>(null) }
    var status by remember { mutableStateOf(tr("ui_34")) }
    var games by remember { mutableStateOf(emptyList<GameSummary>()) }
    var search by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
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
                status = tr("ui_35")
            } catch (e: Exception) { status = tr("ui_36") }
        }
    }
    fun runRequest(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = tr("ui_37") }
            finally { busy = false }
        }
    }
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("Home" to "⌂", "Library" to "▦", "Devices" to "▣", "Settings" to "⚙").forEach { (name, glyph) ->
                NavigationBarItem(selected = tab == name, onClick = { tab = name },
                    icon = { Text(glyph, style = MaterialTheme.typography.titleLarge) },
                    label = { Text(tr(when(name) { "Home" -> "ui_0"; "Library" -> "ui_1"; "Devices" -> "ui_2"; else -> "ui_3" })) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("✦ Devers Connect", style = MaterialTheme.typography.headlineMedium)
            Text(tr("ui_4"), style = MaterialTheme.typography.labelMedium)
            Text(status)
            if (tab == "Home") {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(tr("ui_5"), style = MaterialTheme.typography.headlineSmall)
                        Text(if (token.isEmpty()) tr("ui_6") else tr("ui_7"))
                        Button(onClick = { tab = if (token.isEmpty()) "Devices" else "Library" }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (token.isEmpty()) tr("ui_8") else tr("ui_9"))
                        }
                    }
                }
                Text(tr("ui_10"), style = MaterialTheme.typography.titleLarge)
                Text("${games.size} loaded games · ${games.count { it.favorite }} favorites")
            } else if (tab == "Settings") {
                Text(tr("ui_11"), style = MaterialTheme.typography.headlineSmall)
                Text(tr("ui_12"))
                Text(tr("ui_13"))
                Text(tr("ui_14"))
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
                        status = tr("ui_38")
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
                            if (token.isNotEmpty()) { polling = ""; status = tr("ui_39"); tab = "Library" }
                            else status = tr("ui_40")
                        }
                    }) { Text(tr("ui_23")) }
                    TextButton(enabled = !busy, onClick = { polling = ""; client = null }) { Text(tr("ui_24")) }
                }
            } else if (tab == "Library" && token.isNotEmpty()) {
                Button(enabled = !busy, onClick = {
                    runRequest {
                        val result = withContext(Dispatchers.IO) { requireNotNull(client).request("/games", token = token) }
                        val array = result.getJSONArray("games")
                        games = (0 until array.length()).map {
                            val item = array.getJSONObject(it)
                            GameSummary(item.getString("id"), item.getString("title"), item.optBoolean("favorite"), item.optLong("playtime_seconds"), item.optString("state", "idle"))
                        }
                        status = tr("ui_41")
                    }
                }) { Text(tr("ui_25")) }
                Text(tr("ui_26"), style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(search, { search = it }, label = { Text(tr("ui_27")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text(tr("ui_28")) })
                Text("${games.size} games", style = MaterialTheme.typography.labelMedium)
                games.filter { it.title.contains(search, ignoreCase = true) && (!favoritesOnly || it.favorite) }.forEach { game ->
                    val id = game.id
                    val title = game.title
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text((if (game.favorite) "★ " else "") + title, style = MaterialTheme.typography.titleMedium)
                                Text("${game.playtime / 60} min played · ${game.state}", style = MaterialTheme.typography.bodySmall)
                            }
                            Button(enabled = !busy, onClick = {
                                runRequest {
                                    require(id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
                                    withContext(Dispatchers.IO) {
                                        requireNotNull(client).request("/games/" + id + "/launch", JSONObject(), token, UUID.randomUUID().toString())
                                    }
                                    status = "Launch requested: " + title
                                }
                            }) { Text(tr("ui_29")) }
                        }
                    }
                }
            } else if (tab == "Devices") {
                Text(tr("ui_30"), style = MaterialTheme.typography.headlineSmall)
                Text(origin)
                TextButton(enabled = !busy, onClick = { token = ""; client = null; games = emptyList(); status = tr("ui_42") }) { Text(tr("ui_31")) }
            } else {
                Text(tr("ui_32"))
                Button(onClick = { tab = "Devices" }) { Text(tr("ui_33")) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

private data class GameSummary(val id: String, val title: String, val favorite: Boolean, val playtime: Long, val state: String)
