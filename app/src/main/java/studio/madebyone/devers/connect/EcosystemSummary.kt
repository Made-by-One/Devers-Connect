package studio.madebyone.devers.connect

import org.json.JSONObject

/** Optional attributes only. Local library identifiers remain the action targets. */
internal data class EcosystemSummary(
    val catalogId: String? = null,
    val version: String? = null,
    val enabled: Int? = null,
    val profile: String? = null
) {
    companion object {
        private val idPattern = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
        private val versionPattern = Regex("[0-9A-Za-z][0-9A-Za-z.+_-]{0,63}")

        fun read(game: JSONObject): EcosystemSummary {
            val id = (game.opt("catalog_game_id") as? String)
                ?.takeIf { it.length <= 64 && idPattern.matches(it) }
            val version = (game.opt("game_version") as? String)?.takeIf(versionPattern::matches)
            val mods = game.optJSONObject("mods")
            val count = (mods?.opt("enabled_count") as? Int)?.takeIf { it in 0..1_000_000 }
            val profile = (mods?.opt("profile") as? String)?.trim()
                ?.takeIf { count != null && it.isNotEmpty() && it.length <= 80 && it.none(Char::isISOControl) }
            return EcosystemSummary(id, version, count, profile)
        }
    }
}
