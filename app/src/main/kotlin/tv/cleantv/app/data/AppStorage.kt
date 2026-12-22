package tv.cleantv.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import tv.cleantv.adb.session.RestorePoint
import tv.cleantv.adb.wire.AdbKeyPair
import java.io.File

/**
 * Local app-private storage for the phone's RSA ADB identity key and saved TV restore points.
 * Nothing leaves the phone.
 */
class AppStorage(private val context: Context) {
    private val keyDir: File get() = File(context.filesDir, "adb_key").apply { mkdirs() }
    private val privFile: File get() = File(keyDir, "adb.pk8")
    private val pubFile: File get() = File(keyDir, "adb.x509")
    private val restoreFile: File get() = File(context.filesDir, "restore_points.json")

    fun loadOrCreateKeyPair(): AdbKeyPair {
        if (privFile.exists() && pubFile.exists()) {
            runCatching {
                return AdbKeyPair.fromEncoded(privFile.readBytes(), pubFile.readBytes())
            }
        }
        val kp = AdbKeyPair.generate("cleantv-phone@android")
        privFile.writeBytes(kp.exportPrivateBytes())
        pubFile.writeBytes(kp.exportPublicBytes())
        return kp
    }

    fun loadRestorePoints(): List<RestorePoint> {
        if (!restoreFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(restoreFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val pkgsArr = o.optJSONArray("disabledPackages") ?: JSONArray()
                val pkgs = (0 until pkgsArr.length()).map { pkgsArr.getString(it) }
                RestorePoint(
                    id = o.getString("id"),
                    timestampMs = o.getLong("timestampMs"),
                    tvDisplayName = o.getString("tvDisplayName"),
                    tvHost = o.getString("tvHost"),
                    previousHomeComponent = o.optString("previousHomeComponent", ""),
                    disabledPackages = pkgs,
                    windowAnimScale = o.optString("windowAnimScale", "1.0"),
                    transitionAnimScale = o.optString("transitionAnimScale", "1.0"),
                    animatorDurationScale = o.optString("animatorDurationScale", "1.0"),
                    privateDnsMode = o.optString("privateDnsMode", "opportunistic"),
                    privateDnsSpecifier = o.optString("privateDnsSpecifier", ""),
                )
            }.sortedByDescending { it.timestampMs }
        }.getOrDefault(emptyList())
    }

    fun saveRestorePoint(point: RestorePoint) {
        val all = (listOf(point) + loadRestorePoints().filterNot { it.id == point.id }).take(20)
        val arr = JSONArray()
        all.forEach { rp ->
            val o = JSONObject()
                .put("id", rp.id)
                .put("timestampMs", rp.timestampMs)
                .put("tvDisplayName", rp.tvDisplayName)
                .put("tvHost", rp.tvHost)
                .put("previousHomeComponent", rp.previousHomeComponent)
                .put("disabledPackages", JSONArray(rp.disabledPackages))
                .put("windowAnimScale", rp.windowAnimScale)
                .put("transitionAnimScale", rp.transitionAnimScale)
                .put("animatorDurationScale", rp.animatorDurationScale)
                .put("privateDnsMode", rp.privateDnsMode)
                .put("privateDnsSpecifier", rp.privateDnsSpecifier)
            arr.put(o)
        }
        restoreFile.writeText(arr.toString(2))
    }
}
