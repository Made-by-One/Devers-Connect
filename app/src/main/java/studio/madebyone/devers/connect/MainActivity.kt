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
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, onPrimary = Color.Black)) {
                ConnectScreen()
            }
        }
    }
}

@Composable
fun ConnectScreen() {
    var tab by remember { mutableStateOf("Home") }
    var manual by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var polling by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var client by remember { mutableStateOf<ConnectClient?>(null) }
    var status by remember { mutableStateOf("Connect to your desktop on the same network.") }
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
                status = "QR scanned. Tap Pair device and approve on the desktop."
            } catch (e: Exception) { status = "Invalid Devers pairing QR." }
        }
    }
    fun runRequest(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { status = "Request failed. Check connection and certificate." }
            finally { busy = false }
        }
    }
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("Home" to "⌂", "Library" to "▦", "Devices" to "▣", "Settings" to "⚙").forEach { (name, glyph) ->
                NavigationBarItem(selected = tab == name, onClick = { tab = name },
                    icon = { Text(glyph, style = MaterialTheme.typography.titleLarge) },
                    label = { Text(name) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("✦ Devers Connect", style = MaterialTheme.typography.headlineMedium)
            Text("Development preview", style = MaterialTheme.typography.labelMedium)
            Text(status)
            if (tab == "Home") {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Your gaming space", style = MaterialTheme.typography.headlineSmall)
                        Text(if (token.isEmpty()) "Connect your PC to access your games." else "Your desktop is paired.")
                        Button(onClick = { tab = if (token.isEmpty()) "Devices" else "Library" }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (token.isEmpty()) "Connect a computer" else "Open library")
                        }
                    }
                }
                Text("Library overview", style = MaterialTheme.typography.titleLarge)
                Text("${games.size} loaded games · ${games.count { it.favorite }} favorites")
            } else if (tab == "Settings") {
                Text("About", style = MaterialTheme.typography.headlineSmall)
                Text("Devers Connect · Development preview")
                Text("Local HTTPS connection · Certificate pinning")
                Text("Pair only with computers you trust.")
            } else if (tab == "Devices" && token.isEmpty()) {
                Button(enabled = !busy && polling.isEmpty(), onClick = {
                    scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Scan Devers Connect QR").setBeepEnabled(false))
                }) { Text("Scan QR code") }
                TextButton(onClick = { manual = !manual }) { Text(if (manual) "Hide manual setup" else "Manual setup") }
                if (manual) {
                OutlinedTextField(origin, { origin = it }, label = { Text("HTTPS address") }, singleLine = true, enabled = !busy && polling.isEmpty())
                OutlinedTextField(fingerprint, { fingerprint = it }, label = { Text("SHA-256 certificate fingerprint") }, enabled = !busy && polling.isEmpty())
                Text("Compare the fingerprint with the desktop before pairing.")
                OutlinedTextField(secret, { secret = it }, label = { Text("Pairing secret") }, enabled = !busy && polling.isEmpty(), visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                Button(enabled = !busy && polling.isEmpty(), onClick = {
                    runRequest {
                        val c = ConnectClient(origin, fingerprint)
                        val result = withContext(Dispatchers.IO) {
                            c.request("/pair", JSONObject().put("secret", secret).put("device_name", android.os.Build.MODEL))
                        }
                        client = c
                        polling = result.getString("polling_secret")
                        secret = ""
                        status = "Approve this phone on the desktop."
                    }
                }) { Text("Pair device") }
                }
                if (polling.isNotEmpty()) {
                    Button(enabled = !busy, onClick = {
                        runRequest {
                            val c = requireNotNull(client)
                            val result = withContext(Dispatchers.IO) {
                                c.request("/pair/status", JSONObject().put("polling_secret", polling))
                            }
                            token = result.optString("token")
                            if (token.isNotEmpty()) { polling = ""; status = "Connected"; tab = "Library" }
                            else status = "Waiting for desktop approval."
                        }
                    }) { Text("Check approval") }
                    TextButton(enabled = !busy, onClick = { polling = ""; client = null }) { Text("Cancel pairing") }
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
                        status = "Library refreshed"
                    }
                }) { Text("Refresh library") }
                Text("Your library", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(search, { search = it }, label = { Text("Search games") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text("Favorites") })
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
                            }) { Text("Play") }
                        }
                    }
                }
            } else if (tab == "Devices") {
                Text("Paired computer", style = MaterialTheme.typography.headlineSmall)
                Text(origin)
                TextButton(enabled = !busy, onClick = { token = ""; client = null; games = emptyList(); status = "Disconnected locally" }) { Text("Disconnect") }
            } else {
                Text("Connect a computer to view your library.")
                Button(onClick = { tab = "Devices" }) { Text("Connect") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

private data class GameSummary(val id: String, val title: String, val favorite: Boolean, val playtime: Long, val state: String)
