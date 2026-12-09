package studio.madebyone.devers.connect

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.*
import org.json.JSONObject

class ConnectApiException(val statusCode: Int, val apiCode: String) :
    IllegalStateException("HTTP $statusCode: $apiCode")

class ConnectClient(origin: String, fingerprint: String) {
    private val base = URI(origin.trim())
    private val pin = fingerprint.replace(":", "").lowercase()
    init {
        require(base.scheme == "https" && base.host != null && base.userInfo == null &&
            base.rawQuery == null && base.rawFragment == null && base.path in listOf("", "/"))
        require(pin.matches(Regex("[0-9a-f]{64}")))
    }
    private val tls = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf<TrustManager>(object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
                throw java.security.cert.CertificateException("Client certificates unsupported")
            }
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val cert = chain.firstOrNull() ?: throw java.security.cert.CertificateException("Missing certificate")
                cert.checkValidity()
                val actual = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                    .joinToString("") { "%02x".format(it.toInt() and 255) }
                if (!MessageDigest.isEqual(actual.toByteArray(), pin.toByteArray()))
                    throw java.security.cert.CertificateException("Certificate fingerprint mismatch")
            }
        }), SecureRandom())
    }
    fun request(path: String, body: JSONObject? = null, token: String? = null,
                idempotencyKey: String? = null): JSONObject {
        require(path.startsWith("/") && !path.contains(".."))
        val connection = base.resolve("/api/v1" + path).toURL().openConnection() as HttpsURLConnection
        connection.sslSocketFactory = tls.socketFactory
        // Identity is the explicitly verified certificate pin, not DNS.
        connection.hostnameVerifier = HostnameVerifier { _, session ->
            val cert = session.peerCertificates.firstOrNull() as? X509Certificate
            cert != null && MessageDigest.isEqual(
                MessageDigest.getInstance("SHA-256").digest(cert.encoded),
                pin.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        }
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.setRequestProperty("Accept", "application/json")
        token?.let { connection.setRequestProperty("Authorization", "Bearer " + it) }
        idempotencyKey?.let { connection.setRequestProperty("Idempotency-Key", it) }
        try {
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val errorBytes = (connection.errorStream ?: connection.inputStream).use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(1024)
                    var remaining = 8192
                    while (remaining > 0) {
                        val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        remaining -= count
                    }
                    output.toByteArray()
                }
                val detail = runCatching {
                    JSONObject(String(errorBytes, Charsets.UTF_8))
                        .optJSONObject("error")?.optString("code")
                }.getOrNull()
                throw ConnectApiException(status, detail?.takeIf { it.isNotBlank() } ?: "http_error")
            }
            val bytes = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(out.size() + count <= 2 * 1024 * 1024) { "Response too large" }
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            }
            return JSONObject(String(bytes, Charsets.UTF_8))
        } finally { connection.disconnect() }
    }
}
