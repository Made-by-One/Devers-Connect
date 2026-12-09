package studio.madebyone.devers.connect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Locale

/** Keeps paired desktop lifecycle notifications working while the activity is backgrounded. */
class ConnectEventService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannels()
        startForeground(
            SERVICE_NOTIFICATION_ID,
            NotificationCompat.Builder(this, SERVICE_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(getString(R.string.ui_82))
                .setContentText(getString(R.string.ui_82))
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
        )
        if (pollingJob?.isActive != true) {
            pollingJob = serviceScope.launch { pollEvents() }
        }
        return START_STICKY
    }

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(SERVICE_CHANNEL, getString(R.string.ui_82), NotificationManager.IMPORTANCE_LOW)
        )
        manager.createNotificationChannel(
            NotificationChannel(EVENT_CHANNEL, getString(R.string.ui_65), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private suspend fun pollEvents() {
        val prefs = getSharedPreferences("connect_settings", MODE_PRIVATE)
        val session = SessionVault(applicationContext).load()
        if (session == null || !prefs.getBoolean("notifications", false)) {
            stopSelf()
            return
        }
        val origin = session.optString("origin")
        val fingerprint = session.optString("fingerprint")
        val token = session.optString("token")
        val client = runCatching { ConnectClient(origin, fingerprint) }.getOrNull()
        if (client == null || token.isBlank()) {
            stopSelf()
            return
        }
        val language = prefs.getString("language", "system") ?: "system"
        val deviceLanguage = resources.configuration.locales[0].language
        val chosenLanguage = if (language == "system") deviceLanguage else language
        val localized = createConfigurationContext(
            Configuration(resources.configuration).apply {
                setLocale(Locale.forLanguageTag(chosenLanguage))
            }
        )
        val seenKey = "event_seen_" + fingerprint
        var initialized = prefs.contains(seenKey)
        while (serviceScope.isActive) {
            try {
                val response = withContext(Dispatchers.IO) {
                    client.request("/events", token = token)
                }
                val events = response.optJSONArray("events") ?: JSONArray()
                val seen = prefs.getStringSet(seenKey, emptySet())?.toSet() ?: emptySet()
                val current = mutableSetOf<String>()
                for (index in 0 until events.length()) {
                    val event = events.optJSONObject(index) ?: continue
                    val id = event.optString("id")
                    if (id.isBlank()) continue
                    current.add(id)
                    if (initialized && id !in seen) {
                        val label = when (event.optString("state")) {
                            "started" -> R.string.ui_69
                            "closed" -> R.string.ui_70
                            "lost" -> R.string.ui_71
                            "completed" -> R.string.ui_66
                            "cancelled" -> R.string.ui_67
                            else -> R.string.ui_68
                        }
                        postEvent(localized.getString(label), event.optString("title"), id)
                    }
                }
                prefs.edit().putStringSet(seenKey, current).apply()
                initialized = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (revoked: ConnectApiException) {
                if (revoked.statusCode == 401) {
                    SessionVault(applicationContext).clear()
                    prefs.edit().remove("library_owner").remove("library_cache").apply()
                    stopSelf()
                    return
                }
            } catch (_: Exception) {
                // A temporary LAN interruption should not stop background monitoring.
            }
            delay(4000)
        }
    }

    private fun postEvent(title: String, message: String, id: String) {
        val intent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, EVENT_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(id.hashCode(), notification)
    }

    override fun onDestroy() {
        pollingJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val SERVICE_CHANNEL = "devers_connection"
        private const val EVENT_CHANNEL = "devers_events"
        private const val SERVICE_NOTIFICATION_ID = 8401
    }
}
