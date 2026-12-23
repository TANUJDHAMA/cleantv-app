package tv.cleantv.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tv.cleantv.adb.session.AdbTvSession
import tv.cleantv.adb.session.ProfileMatcher
import tv.cleantv.adb.session.RestorePoint
import tv.cleantv.adb.session.TvDeviceInfo
import tv.cleantv.adb.session.TvProfile
import tv.cleantv.adb.wire.AdbConnection
import tv.cleantv.app.data.AppStorage
import tv.cleantv.app.data.ProfileLoader
import tv.cleantv.app.discovery.DiscoveredTv
import tv.cleantv.app.discovery.TvDiscovery

enum class AppStep {
    CONNECT,
    ANALYSE,
    APPLYING,
    DONE,
}

data class SetupOptions(
    val installLauncher: Boolean = true,
    val disableBloat: Boolean = true,
    val speedTunings: Boolean = true,
    val adGuardDns: Boolean = true,
    val switchDefaultHome: Boolean = true,
    val pushConfigOverlay: Boolean = true,
    val rootEnableHiddenApi: Boolean = false,
)

data class MainUiState(
    val step: AppStep = AppStep.CONNECT,
    val scanning: Boolean = false,
    val discoveredTvs: List<DiscoveredTv> = emptyList(),
    val manualHost: String = "",
    val connecting: Boolean = false,
    val awaitingApproval: Boolean = false,
    val error: String? = null,
    val deviceInfo: TvDeviceInfo? = null,
    val matchedProfile: TvProfile? = null,
    val allProfiles: List<TvProfile> = emptyList(),
    val options: SetupOptions = SetupOptions(),
    val selectedBloatPackages: Set<String> = emptySet(),
    val showBloatPicker: Boolean = false,
    val showWirelessPairGuide: Boolean = false,
    val progress: Float = 0f,
    val logs: List<String> = emptyList(),
    val restorePoints: List<RestorePoint> = emptyList(),
    val showRestoreSheet: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = AppStorage(application)
    private val profiles = ProfileLoader.loadAll(application)
    private var stopMdns: (() -> Unit)? = null
    private var activeSession: AdbTvSession? = null

    private val _state = MutableStateFlow(
        MainUiState(
            allProfiles = profiles,
            restorePoints = storage.loadRestorePoints(),
        ),
    )
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    init {
        startDiscovery()
    }

    fun startDiscovery() {
        stopMdns?.invoke()
        stopMdns = TvDiscovery.startMdns(getApplication()) { tv ->
            _state.update { cur ->
                val next = (cur.discoveredTvs.filterNot { it.host == tv.host } + tv).sortedBy { it.host }
                cur.copy(discoveredTvs = next)
            }
        }
        viewModelScope.launch {
            _state.update { it.copy(scanning = true, error = null) }
            val lan = TvDiscovery.scanLan()
            _state.update { cur ->
                val merged = (cur.discoveredTvs + lan).distinctBy { it.host }.sortedBy { it.host }
                cur.copy(scanning = false, discoveredTvs = merged)
            }
        }
    }

    fun updateManualHost(value: String) {
        _state.update { it.copy(manualHost = value.trim(), error = null) }
    }

    fun updateOptions(transform: (SetupOptions) -> SetupOptions) {
        _state.update { it.copy(options = transform(it.options)) }
    }

    fun selectProfile(profile: TvProfile) {
        _state.update { it.copy(matchedProfile = profile) }
    }

    fun toggleRestoreSheet(show: Boolean) {
        _state.update { it.copy(showRestoreSheet = show, restorePoints = storage.loadRestorePoints()) }
    }

    fun toggleBloatPicker(show: Boolean) {
        _state.update { it.copy(showBloatPicker = show) }
    }

    fun toggleWirelessPairGuide(show: Boolean) {
        _state.update { it.copy(showWirelessPairGuide = show) }
    }

    fun toggleBloatPackage(pkg: String) {
        _state.update { cur ->
            val next = if (cur.selectedBloatPackages.contains(pkg)) {
                cur.selectedBloatPackages - pkg
            } else {
                cur.selectedBloatPackages + pkg
            }
            cur.copy(selectedBloatPackages = next)
        }
    }

    fun connect(rawHost: String) {
        val cleaned = rawHost.trim()
        if (cleaned.isEmpty()) {
            _state.update { it.copy(error = "Enter a TV IP address or tap a discovered TV.") }
            return
        }
        val host = cleaned.substringBefore(":")
        val port = cleaned.substringAfter(":", "5555").toIntOrNull() ?: 5555

        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(connecting = true, awaitingApproval = false, error = null) }
            try {
                activeSession?.close()
                val kp = storage.loadOrCreateKeyPair()
                val conn = AdbConnection(
                    host = host,
                    port = port,
                    keyPair = kp,
                    onAwaitingApproval = {
                        _state.update { it.copy(awaitingApproval = true) }
                    },
                )
                conn.connect()
                val session = AdbTvSession(host, conn)
                activeSession = session
                val info = session.fingerprint()
                val matched = ProfileMatcher.match(info, profiles)
                val presentBloat = matched.disablePackages.filter { info.installedPackages.contains(it) }.toSet()
                _state.update {
                    it.copy(
                        connecting = false,
                        awaitingApproval = false,
                        step = AppStep.ANALYSE,
                        deviceInfo = info,
                        matchedProfile = matched,
                        selectedBloatPackages = presentBloat,
                        options = it.options.copy(
                            switchDefaultHome = matched.allowHomeSwitch,
                            rootEnableHiddenApi = info.isUserDebug,
                        ),
                    )
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        connecting = false,
                        awaitingApproval = false,
                        error = t.message ?: "Could not connect to $host:$port",
                    )
                }
            }
        }
    }

    fun applySetup() {
        val session = activeSession ?: return
        val info = _state.value.deviceInfo ?: return
        val profile = _state.value.matchedProfile ?: return
        val opts = _state.value.options

        viewModelScope.launch(Dispatchers.IO) {
            val logList = mutableListOf<String>()
            fun log(msg: String, prog: Float? = null) {
                logList.add(msg)
                _state.update {
                    it.copy(
                        logs = logList.toList(),
                        progress = prog ?: it.progress,
                    )
                }
            }

            _state.update { it.copy(step = AppStep.APPLYING, logs = emptyList(), progress = 0.05f, error = null) }
            try {
                val targetDisable = if (opts.disableBloat) _state.value.selectedBloatPackages.toList() else emptyList()
                log("Saving restore point for ${info.displayName}...", 0.1f)
                val rp = session.captureRestorePoint(info, targetDisable)
                storage.saveRestorePoint(rp)
                _state.update { it.copy(restorePoints = storage.loadRestorePoints()) }

                if (opts.switchDefaultHome && profile.allowHomeSwitch) {
                    log("Arming 150 s Home-switch safety watchdog...", 0.18f)
                    session.armHomeWatchdog(info.currentHomeComponent, profile.stockLaunchers)
                }

                if (opts.installLauncher) {
                    log("Pushing CleanTvHome v1.1 APK...", 0.25f)
                    val ctx = getApplication<Application>()
                    val afd = ctx.assets.openFd("launcher/CleanTvHome-v1.1.apk")
                    val total = afd.length
                    ctx.assets.open("launcher/CleanTvHome-v1.1.apk").use { stream ->
                        val installOut = session.installApk(stream, total) { sent, tot ->
                            if (tot > 0) {
                                val pct = 0.25f + (sent.toFloat() / tot.toFloat()) * 0.30f
                                _state.update { cur -> cur.copy(progress = pct) }
                            }
                        }
                        log("Launcher install: ${installOut.lineSequence().lastOrNull().orEmpty()}", 0.58f)
                    }
                    afd.close()
                    session.grantLauncherPermissions()
                    log("Granted ACCESS_FINE_LOCATION & WRITE_SECURE_SETTINGS", 0.64f)
                    if (opts.pushConfigOverlay && profile.launcherConfigJson.isNotBlank()) {
                        log("Pushing brand config.json overlay (ambient glow, fallbacks)...", 0.66f)
                        session.pushLauncherConfig(profile.launcherConfigJson)
                    }
                }

                if (opts.disableBloat) {
                    val present = targetDisable.filter { info.installedPackages.contains(it) }
                    log("Disabling ${present.size} bloat/telemetry packages...", 0.68f)
                    present.forEachIndexed { idx, pkg ->
                        session.disablePackage(pkg)
                        val p = 0.68f + ((idx + 1).toFloat() / present.size.coerceAtLeast(1)) * 0.15f
                        _state.update { cur -> cur.copy(progress = p) }
                    }
                }

                if (opts.speedTunings) {
                    log("Applying low-RAM animation & speed tunings...", 0.86f)
                    session.applySpeedTunings()
                }

                if (opts.adGuardDns) {
                    log("Enabling AdGuard Private DNS...", 0.90f)
                    session.enableAdGuardDns()
                }

                if (opts.rootEnableHiddenApi && info.isUserDebug) {
                    log("Applying root-mode hidden API policy...", 0.92f)
                    session.shell("settings put global hidden_api_policy_p_apps 1")
                    session.shell("settings put global hidden_api_policy_pre_p_apps 1")
                }

                if (opts.switchDefaultHome && profile.allowHomeSwitch) {
                    log("Switching default Home to CleanTvHome...", 0.94f)
                    session.switchDefaultHome()
                    log("Disarming safety watchdog (switch verified)...", 0.98f)
                    session.cancelHomeWatchdog()
                }

                log("All done! Your TV is clean and ready.", 1.0f)
                _state.update { it.copy(step = AppStep.DONE, progress = 1.0f) }
            } catch (t: Throwable) {
                log("Error: ${t.message ?: "Unknown failure"}", null)
                _state.update { it.copy(error = t.message ?: "Setup failed", step = AppStep.DONE) }
            }
        }
    }

    fun restore(point: RestorePoint) {
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(showRestoreSheet = false, step = AppStep.APPLYING, logs = listOf("Connecting to ${point.tvHost}..."), progress = 0.2f) }
            try {
                val session = activeSession?.takeIf { it.host == point.tvHost } ?: run {
                    val kp = storage.loadOrCreateKeyPair()
                    val conn = AdbConnection(point.tvHost, 5555, kp)
                    conn.connect()
                    AdbTvSession(point.tvHost, conn).also { activeSession = it }
                }
                session.restore(point)
                _state.update {
                    it.copy(
                        step = AppStep.DONE,
                        progress = 1f,
                        logs = it.logs + "Restored ${point.disabledPackages.size} packages & original Home/DNS/animations.",
                    )
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        step = AppStep.DONE,
                        error = t.message ?: "Restore failed",
                        logs = it.logs + "Error: ${t.message}",
                    )
                }
            }
        }
    }

    fun backToConnect() {
        _state.update { it.copy(step = AppStep.CONNECT, error = null) }
    }

    override fun onCleared() {
        stopMdns?.invoke()
        activeSession?.close()
        super.onCleared()
    }
}
