package tv.cleantv.adb.session

import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileMatcherTest {
    private val profiles = listOf(
        TvProfile(
            id = "foxsky_hi3751v350",
            name = "Foxsky Hi3751V350",
            description = "Full root mode",
            matchDevices = listOf("hi352l"),
            supportsRootPrivApp = true,
        ),
        TvProfile(
            id = "tcl_android_tv",
            name = "TCL Android TV",
            description = "TCL safe profile",
            matchBrands = listOf("tcl"),
        ),
        TvProfile(
            id = "generic_android_tv",
            name = "Generic Android TV",
            description = "Safe fallback",
        ),
    )

    @Test
    fun matchesExactDeviceFirst() {
        val info = TvDeviceInfo(
            host = "10.0.0.2",
            brand = "HiDPT",
            model = "hi352l",
            device = "hi352l",
            androidVersion = "9",
            sdkInt = 28,
            abi = "armeabi-v7a",
            totalRamMb = 475,
            isUserDebug = true,
            currentHomeComponent = "com.vstv.pisces.wave.launcher/.MainActivity",
            installedPackages = emptySet(),
        )
        assertEquals("foxsky_hi3751v350", ProfileMatcher.match(info, profiles).id)
    }

    @Test
    fun matchesBrandSecond() {
        val info = TvDeviceInfo(
            host = "10.0.0.3",
            brand = "TCL",
            model = "Smart TV Pro",
            device = "beyondtv",
            androidVersion = "11",
            sdkInt = 30,
            abi = "armeabi-v7a",
            totalRamMb = 2048,
            isUserDebug = false,
            currentHomeComponent = "com.google.android.tvlauncher/.MainActivity",
            installedPackages = emptySet(),
        )
        assertEquals("tcl_android_tv", ProfileMatcher.match(info, profiles).id)
    }

    @Test
    fun fallsBackToGeneric() {
        val info = TvDeviceInfo(
            host = "10.0.0.4",
            brand = "UnknownBrand",
            model = "TV-X1",
            device = "x1",
            androidVersion = "12",
            sdkInt = 31,
            abi = "arm64-v8a",
            totalRamMb = 2048,
            isUserDebug = false,
            currentHomeComponent = "com.google.android.apps.tv.launcherx/.home.HomeActivity",
            installedPackages = emptySet(),
        )
        assertEquals("generic_android_tv", ProfileMatcher.match(info, profiles).id)
    }

    @Test
    fun parsesBriefHomeActivity() {
        val raw = """
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.gathin.tvhome/.MainActivity
        """.trimIndent()
        assertEquals("com.gathin.tvhome/.MainActivity", AdbTvSession.parseCurrentHome(raw))
    }
}
