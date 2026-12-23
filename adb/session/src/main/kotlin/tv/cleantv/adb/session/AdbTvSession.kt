package tv.cleantv.adb.session

import tv.cleantv.adb.wire.AdbConnection
import java.io.InputStream

/**
 * High-level, safe session wrapper around [AdbConnection].
 * Includes a 150-second Home-switch safety watchdog so a dropped Wi-Fi link
 * cannot leave a TV stranded without a working Home launcher.
 */
class AdbTvSession(
    val host: String,
    private val connection: AdbConnection,
) {
    fun shell(command: String): String = connection.shell(command).trim()

    fun fingerprint(): TvDeviceInfo {
        val brand = shell("getprop ro.product.brand")
        val model = shell("getprop ro.product.model")
        val device = shell("getprop ro.product.device")
        val release = shell("getprop ro.build.version.release")
        val sdk = shell("getprop ro.build.version.sdk").toIntOrNull() ?: 28
        val abi = shell("getprop ro.product.cpu.abi")
        val buildType = shell("getprop ro.build.type")
        val memLine = shell("grep MemTotal /proc/meminfo")
        val memKb = Regex("""(\d+)""").find(memLine)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val home = parseCurrentHome(
            shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME"),
        )
        val pkgs = shell("pm list packages")
            .lineSequence()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val tvInputDump = shell("dumpsys tv_input 2>/dev/null | grep -i 'inputId=' | head -n 20")
        val inputCount = tvInputDump.lineSequence().count { it.contains("inputId=", ignoreCase = true) }

        return TvDeviceInfo(
            host = host,
            brand = brand,
            model = model,
            device = device,
            androidVersion = release,
            sdkInt = sdk,
            abi = abi,
            totalRamMb = memKb / 1024,
            isUserDebug = buildType.equals("userdebug", ignoreCase = true) || buildType.equals("eng", ignoreCase = true),
            currentHomeComponent = home,
            installedPackages = pkgs,
            detectedInputCount = inputCount,
            hasStandardTvInput = inputCount > 0,
        )
    }

    fun captureRestorePoint(info: TvDeviceInfo, targetDisable: List<String>): RestorePoint {
        val now = System.currentTimeMillis()
        return RestorePoint(
            id = "rp-$now",
            timestampMs = now,
            tvDisplayName = info.displayName,
            tvHost = host,
            previousHomeComponent = info.currentHomeComponent,
            disabledPackages = targetDisable.filter { info.installedPackages.contains(it) },
            windowAnimScale = shell("settings get global window_animation_scale").ifBlank { "1.0" },
            transitionAnimScale = shell("settings get global transition_animation_scale").ifBlank { "1.0" },
            animatorDurationScale = shell("settings get global animator_duration_scale").ifBlank { "1.0" },
            privateDnsMode = shell("settings get global private_dns_mode").ifBlank { "opportunistic" },
            privateDnsSpecifier = shell("settings get global private_dns_specifier").let { if (it == "null") "" else it },
        )
    }

    /**
     * Arms a 150-second on-TV watchdog that restores [previousHome] and re-enables
     * [stockLaunchers] unless [cancelHomeWatchdog] is called after verifying the new Home.
     */
    fun armHomeWatchdog(previousHome: String, stockLaunchers: List<String>) {
        val enables = stockLaunchers.joinToString("; ") { "pm enable --user 0 $it >/dev/null 2>&1" }
        val restoreHome = if (previousHome.contains("/")) {
            "cmd package set-home-activity $previousHome >/dev/null 2>&1"
        } else {
            ""
        }
        val script = """
            rm -f $WATCHDOG_CANCEL_FLAG
            nohup sh -c '
              sleep 150
              if [ ! -f $WATCHDOG_CANCEL_FLAG ]; then
                $enables
                $restoreHome
                input keyevent 3
              fi
            ' >/dev/null 2>&1 &
            echo \$! > $WATCHDOG_PID_FILE
        """.trimIndent()
        shell(script)
    }

    fun cancelHomeWatchdog() {
        shell("touch $WATCHDOG_CANCEL_FLAG; if [ -f $WATCHDOG_PID_FILE ]; then kill \$(cat $WATCHDOG_PID_FILE) 2>/dev/null || true; rm -f $WATCHDOG_PID_FILE; fi")
    }

    fun installApk(
        stream: InputStream,
        totalBytes: Long,
        remoteTmpName: String = "cleantv_install.apk",
        onProgress: ((sent: Long, total: Long) -> Unit)? = null,
    ): String {
        val remotePath = "/data/local/tmp/$remoteTmpName"
        connection.pushFile(stream, totalBytes, remotePath, onProgress = onProgress)
        val out = shell("pm install -r -g $remotePath")
        shell("rm -f $remotePath")
        return out
    }

    fun disablePackage(pkg: String): String =
        shell("pm disable-user --user 0 $pkg 2>&1")

    fun enablePackage(pkg: String): String =
        shell("pm enable --user 0 $pkg 2>&1")

    fun grantLauncherPermissions(pkg: String = LAUNCHER_PKG) {
        shell("pm grant $pkg android.permission.ACCESS_FINE_LOCATION 2>/dev/null || true")
        shell("pm grant $pkg android.permission.READ_EXTERNAL_STORAGE 2>/dev/null || true")
        shell("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true")
    }

    fun applySpeedTunings() {
        shell("settings put global window_animation_scale 0.4")
        shell("settings put global transition_animation_scale 0.4")
        shell("settings put global animator_duration_scale 0.5")
        shell("settings put global wifi_networks_available_notification_on 0")
        shell("settings put global send_action_app_error 0")
    }

    fun enableAdGuardDns() {
        shell("settings put global private_dns_specifier dns.adguard-dns.com")
        shell("settings put global private_dns_mode hostname")
    }

    fun pushLauncherConfig(json: String) {
        if (json.isBlank()) return
        val dir = "/sdcard/Android/data/$LAUNCHER_PKG/files"
        shell("mkdir -p $dir")
        val bytes = json.toByteArray(Charsets.UTF_8)
        connection.pushFile(bytes.inputStream(), bytes.size.toLong(), "$dir/config.json")
        shell("printf '%s' 'cleantv-app-v1.2' > $dir/theme_revision")
    }

    fun switchDefaultHome(component: String = "$LAUNCHER_PKG/.MainActivity") {
        shell("cmd package set-home-activity $component")
        shell("cmd package compile -m speed -f $LAUNCHER_PKG 2>/dev/null || true")
        shell("input keyevent 3")
    }

    fun restore(point: RestorePoint) {
        cancelHomeWatchdog()
        point.disabledPackages.forEach { enablePackage(it) }
        if (point.previousHomeComponent.contains("/")) {
            shell("cmd package set-home-activity ${point.previousHomeComponent}")
        }
        shell("settings put global window_animation_scale ${point.windowAnimScale}")
        shell("settings put global transition_animation_scale ${point.transitionAnimScale}")
        shell("settings put global animator_duration_scale ${point.animatorDurationScale}")
        if (point.privateDnsMode.isNotBlank() && point.privateDnsMode != "null") {
            shell("settings put global private_dns_mode ${point.privateDnsMode}")
        }
        if (point.privateDnsSpecifier.isNotBlank()) {
            shell("settings put global private_dns_specifier ${point.privateDnsSpecifier}")
        }
        shell("input keyevent 3")
    }

    fun close() = connection.close()

    companion object {
        const val LAUNCHER_PKG = "com.gathin.tvhome"
        const val WATCHDOG_CANCEL_FLAG = "/data/local/tmp/.cleantv_watchdog_ok"
        const val WATCHDOG_PID_FILE = "/data/local/tmp/.cleantv_watchdog.pid"

        internal fun parseCurrentHome(raw: String): String {
            return raw.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.contains("/") && !it.startsWith("priority") && !it.startsWith("No ") }
                ?: ""
        }
    }
}
