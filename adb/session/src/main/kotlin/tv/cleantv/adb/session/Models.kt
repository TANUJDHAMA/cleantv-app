package tv.cleantv.adb.session

/**
 * Detected hardware & firmware fingerprint of a connected Android TV.
 */
data class TvDeviceInfo(
    val host: String,
    val brand: String,
    val model: String,
    val device: String,
    val androidVersion: String,
    val sdkInt: Int,
    val abi: String,
    val totalRamMb: Int,
    val isUserDebug: Boolean,
    val currentHomeComponent: String,
    val installedPackages: Set<String>,
    val detectedInputCount: Int = 0,
    val hasStandardTvInput: Boolean = false,
) {
    val displayName: String
        get() = listOf(brand, model)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")
            .ifEmpty { host }
}

/**
 * Profile describing safe bloatware, launcher behavior, and firmware quirks for a TV family.
 */
data class TvProfile(
    val id: String,
    val name: String,
    val description: String,
    val matchBrands: List<String> = emptyList(),
    val matchDevices: List<String> = emptyList(),
    val matchModels: List<String> = emptyList(),
    val supportsRootPrivApp: Boolean = false,
    val allowHomeSwitch: Boolean = true,
    val homeSwitchWarning: String = "",
    val stockLaunchers: List<String> = emptyList(),
    val disablePackages: List<String> = emptyList(),
    val launcherConfigJson: String = "",
)

/**
 * Snapshot saved on the phone before making any changes, enabling 1-tap rollback.
 */
data class RestorePoint(
    val id: String,
    val timestampMs: Long,
    val tvDisplayName: String,
    val tvHost: String,
    val previousHomeComponent: String,
    val disabledPackages: List<String>,
    val windowAnimScale: String,
    val transitionAnimScale: String,
    val animatorDurationScale: String,
    val privateDnsMode: String,
    val privateDnsSpecifier: String,
)
