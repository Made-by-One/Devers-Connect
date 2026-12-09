package studio.madebyone.devers.connect

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun stableReleaseIsNewerThanDevelopmentBuild() {
        assertTrue(UpdateChecker.isNewerVersion("1.0.0-dev", "v1.0.0"))
        assertTrue(UpdateChecker.isNewerVersion("1.0.0-rc", "v1.0.0"))
    }

    @Test
    fun sameStableVersionIsNotOfferedAgain() {
        assertFalse(UpdateChecker.isNewerVersion("1.0.0", "v1.0.0"))
    }

    @Test
    fun comparesNumericComponents() {
        assertTrue(UpdateChecker.isNewerVersion("1.9.9", "1.10.0"))
        assertFalse(UpdateChecker.isNewerVersion("1.10.0", "1.9.9"))
    }

    @Test
    fun acceptsStablePatchUpdate() {
        assertTrue(UpdateChecker.isNewerVersion("1.0.0", "v1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.1", "v1.0.0"))
    }

    @Test
    fun rejectsMalformedVersions() {
        assertFalse(UpdateChecker.isNewerVersion("unknown", "v1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.0", "latest"))
    }
}
