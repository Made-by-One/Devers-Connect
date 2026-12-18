package studio.madebyone.devers.connect

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class EcosystemSummaryTest {
    @Test fun oldLibraryIsStillReadable() {
        assertEquals(EcosystemSummary(), EcosystemSummary.read(JSONObject("""{"id":"local"}""")))
    }

    @Test fun linkedProfile() {
        val game = JSONObject("""{"catalog_game_id":"mbo-demo","game_version":"0.1.0","mods":{"enabled_count":1,"profile":"Demo"}}""")
        assertEquals(EcosystemSummary("mbo-demo", "0.1.0", 1, "Demo"), EcosystemSummary.read(game))
    }

    @Test fun malformedMetadataIsOptional() {
        val game = JSONObject("""{"catalog_game_id":"bad/path","mods":{"enabled_count":-1,"profile":"Demo"}}""")
        assertEquals(EcosystemSummary(), EcosystemSummary.read(game))
    }
}
