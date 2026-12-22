package tv.cleantv.adb.session

/**
 * Matches a detected [TvDeviceInfo] to the most specific [TvProfile].
 * Priority: exact device -> exact model -> brand -> generic fallback.
 */
object ProfileMatcher {
    fun match(info: TvDeviceInfo, profiles: List<TvProfile>): TvProfile {
        val device = info.device.lowercase()
        val model = info.model.lowercase()
        val brand = info.brand.lowercase()

        profiles.firstOrNull { p -> p.matchDevices.any { it.lowercase() == device } }?.let { return it }
        profiles.firstOrNull { p -> p.matchModels.any { model.contains(it.lowercase()) } }?.let { return it }
        profiles.firstOrNull { p -> p.matchBrands.any { brand.contains(it.lowercase()) } }?.let { return it }
        return profiles.firstOrNull { it.id == "generic_android_tv" }
            ?: TvProfile(
                id = "generic_android_tv",
                name = "Generic Android TV",
                description = "Safe universal setup for any Android TV over ADB.",
                allowHomeSwitch = true,
            )
    }
}
