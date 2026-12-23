package tv.cleantv.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import tv.cleantv.adb.session.TvProfile

object ProfileLoader {
    fun loadAll(context: Context): List<TvProfile> {
        val files = context.assets.list("profiles").orEmpty().filter { it.endsWith(".json") }.sorted()
        return files.mapNotNull { file ->
            runCatching {
                val text = context.assets.open("profiles/$file").bufferedReader().use { it.readText() }
                parseProfile(JSONObject(text))
            }.getOrNull()
        }
    }

    private fun parseProfile(o: JSONObject): TvProfile = TvProfile(
        id = o.getString("id"),
        name = o.getString("name"),
        description = o.optString("description", ""),
        matchBrands = o.optJSONArray("matchBrands").toStringList(),
        matchDevices = o.optJSONArray("matchDevices").toStringList(),
        matchModels = o.optJSONArray("matchModels").toStringList(),
        supportsRootPrivApp = o.optBoolean("supportsRootPrivApp", false),
        allowHomeSwitch = o.optBoolean("allowHomeSwitch", true),
        homeSwitchWarning = o.optString("homeSwitchWarning", ""),
        stockLaunchers = o.optJSONArray("stockLaunchers").toStringList(),
        disablePackages = o.optJSONArray("disablePackages").toStringList(),
        launcherConfigJson = o.optJSONObject("launcherConfig")?.toString(2) ?: "",
    )

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).map { getString(it) }
    }
}
