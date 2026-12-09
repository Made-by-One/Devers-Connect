package studio.madebyone.devers.connect

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.security.MessageDigest

internal object ApkUpdateInstaller {
    fun download(context: Context, update: AvailableUpdate): File {
        require(update.apkUrl.startsWith("https://github.com/"))
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVersion = update.version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(directory, "Devers-Connect-$safeVersion.apk")
        val partial = File(directory, target.name + ".part")
        val connection = URL(update.apkUrl).openConnection() as HttpsURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/octet-stream")
        try {
            check(connection.responseCode == 200) { "APK download returned HTTP ${connection.responseCode}" }
            check(connection.url.protocol == "https") { "Insecure update redirect rejected" }
            val expected = update.sha256?.lowercase()
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            connection.inputStream.use { input ->
                partial.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 200L * 1024 * 1024) { "APK exceeds 200 MB limit" }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            check(total > 0) { "Downloaded APK is empty" }
            if (expected != null) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                check(MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())) {
                    "APK SHA-256 verification failed"
                }
            }
            if (target.exists()) target.delete()
            check(partial.renameTo(target)) { "Could not finalize APK download" }
            return target
        } catch (error: Exception) {
            partial.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    /** Returns false after opening Android's per-app unknown-source permission screen. */
    fun install(context: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.packageName)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settings)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}
