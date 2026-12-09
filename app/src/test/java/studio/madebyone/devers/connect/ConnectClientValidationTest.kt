package studio.madebyone.devers.connect

import org.junit.Assert.assertThrows
import org.junit.Test

class ConnectClientValidationTest {
    @Test
    fun rejectsCleartextHttpOrigins() {
        assertThrows(IllegalArgumentException::class.java) {
            ConnectClient("http://127.0.0.1:52100", "a".repeat(64))
        }
    }

    @Test
    fun rejectsOriginsWithPaths() {
        assertThrows(IllegalArgumentException::class.java) {
            ConnectClient("https://127.0.0.1:52100/untrusted", "a".repeat(64))
        }
    }

    @Test
    fun rejectsInvalidCertificateFingerprints() {
        assertThrows(IllegalArgumentException::class.java) {
            ConnectClient("https://127.0.0.1:52100", "not-a-sha256-pin")
        }
    }
}
