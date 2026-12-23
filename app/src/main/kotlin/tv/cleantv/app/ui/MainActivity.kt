package tv.cleantv.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import tv.cleantv.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import tv.cleantv.adb.session.RestorePoint
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CleanTvTheme {
                CleanTvAppScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanTvAppScreen(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsState()

    Scaffold(
        containerColor = CleanTvColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CleanTvColors.Background,
                    titleContentColor = CleanTvColors.TextPrimary,
                ),
                title = {
                    Column {
                        Text("CleanTV", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "Universal Android TV Setup",
                            fontSize = 12.sp,
                            color = CleanTvColors.TextSecondary,
                        )
                    }
                },
                actions = {
                    if (state.restorePoints.isNotEmpty()) {
                        IconButton(onClick = { vm.toggleRestoreSheet(true) }) {
                            Icon(Icons.Rounded.History, contentDescription = "Restore points", tint = CleanTvColors.Accent)
                        }
                    }
                    if (state.step == AppStep.CONNECT) {
                        IconButton(onClick = { vm.startDiscovery() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Rescan", tint = CleanTvColors.TextPrimary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
        ) {
            when (state.step) {
                AppStep.CONNECT -> ConnectScreen(state, vm)
                AppStep.ANALYSE -> AnalyseScreen(state, vm)
                AppStep.APPLYING, AppStep.DONE -> ProgressScreen(state, vm)
            }
        }
    }

    if (state.showRestoreSheet) {
        ModalBottomSheet(
            onDismissRequest = { vm.toggleRestoreSheet(false) },
            containerColor = CleanTvColors.Surface,
        ) {
            RestorePointsSheet(
                points = state.restorePoints,
                onRestore = { vm.restore(it) },
            )
        }
    }

    if (state.showBloatPicker) {
        ModalBottomSheet(
            onDismissRequest = { vm.toggleBloatPicker(false) },
            containerColor = CleanTvColors.Surface,
        ) {
            BloatPickerSheet(state, vm)
        }
    }

    if (state.showWirelessPairGuide) {
        ModalBottomSheet(
            onDismissRequest = { vm.toggleWirelessPairGuide(false) },
            containerColor = CleanTvColors.Surface,
        ) {
            WirelessPairGuideSheet(onClose = { vm.toggleWirelessPairGuide(false) })
        }
    }
}

@Composable
private fun ConnectScreen(state: MainUiState, vm: MainViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CleanTvColors.Surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("1. Connect to your TV", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Enable Developer options → Network / USB debugging on the TV, then connect over the same Wi-Fi.",
                    color = CleanTvColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = state.manualHost,
                    onValueChange = { vm.updateManualHost(it) },
                    label = { Text("TV IP address (e.g. 192.168.1.50)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { vm.connect(state.manualHost) },
                    enabled = !state.connecting && state.manualHost.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = CleanTvColors.Accent),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    if (state.connecting) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = CleanTvColors.Background)
                        Spacer(Modifier.width(10.dp))
                        Text(if (state.awaitingApproval) "Approve on TV screen..." else "Connecting...")
                    } else {
                        Text("Connect", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { vm.toggleWirelessPairGuide(true) },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text("Android 11–14 Wireless Debugging TV? See pairing guide", color = CleanTvColors.Accent, fontSize = 12.sp)
                }
            }
        }

        if (state.awaitingApproval) {
            Spacer(Modifier.height(12.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = CleanTvColors.AccentDark),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Look at your TV and tap Allow on the \"Allow USB debugging?\" prompt.",
                    color = CleanTvColors.Accent,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        state.error?.let { err ->
            Spacer(Modifier.height(12.dp))
            Text(err, color = CleanTvColors.Danger, fontSize = 13.sp)
        }

        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Discovered TVs", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (state.scanning) {
                Text("Scanning...", color = CleanTvColors.Accent, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.discoveredTvs, key = { it.host }) { tv ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CleanTvColors.Surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.connect("${tv.host}:${tv.port}") },
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Tv, contentDescription = null, tint = CleanTvColors.Accent)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tv.label, fontWeight = FontWeight.Medium)
                            Text("${tv.host}:${tv.port} · ${tv.source}", color = CleanTvColors.TextSecondary, fontSize = 12.sp)
                        }
                        Text("Tap", color = CleanTvColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        AuthorFooterCard()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AuthorFooterCard() {
    val context = LocalContext.current
    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = CleanTvColors.Surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Built by TANUJ DHAMA",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = CleanTvColors.TextPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandLinkPill(
                    iconRes = R.drawable.ic_github,
                    label = "TV Repo",
                    onClick = { openUrl("https://github.com/TANUJDHAMA/foxsky-appletv-tv") },
                )
                BrandLinkPill(
                    iconRes = R.drawable.ic_github,
                    label = "App Repo",
                    onClick = { openUrl("https://github.com/TANUJDHAMA/cleantv-app") },
                )
                BrandLinkPill(
                    iconRes = R.drawable.ic_telegram,
                    label = "@hr_dhama",
                    onClick = { openUrl("https://t.me/hr_dhama") },
                )
            }
        }
    }
}

@Composable
private fun BrandLinkPill(iconRes: Int, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .background(CleanTvColors.SurfaceElevated, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = CleanTvColors.Accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 11.sp, color = CleanTvColors.TextPrimary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AnalyseScreen(state: MainUiState, vm: MainViewModel) {
    val info = state.deviceInfo ?: return
    val profile = state.matchedProfile ?: return
    val opts = state.options

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CleanTvColors.Surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(info.displayName, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Android ${info.androidVersion} (API ${info.sdkInt}) · ${info.abi} · ${info.totalRamMb} MB RAM" +
                        if (info.hasStandardTvInput) " · ${info.detectedInputCount} TIF inputs" else " · OEM input panel",
                    color = CleanTvColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Profile: ${profile.name}" + if (info.isUserDebug) " · Root/userdebug" else " · Standard ADB",
                    color = CleanTvColors.Accent,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                )
                Text(profile.description, color = CleanTvColors.TextSecondary, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("2. Choose what to apply", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))

        OptionRow("Install CleanTvHome v1.1", "Bundled offline — no internet needed", opts.installLauncher) {
            vm.updateOptions { o -> o.copy(installLauncher = it) }
        }
        OptionRow("Push brand config.json", "Applies glow, dock style & settings fallbacks", opts.pushConfigOverlay) {
            vm.updateOptions { o -> o.copy(pushConfigOverlay = it) }
        }
        OptionRow("Disable bloatware", "${state.selectedBloatPackages.size} selected packages", opts.disableBloat) {
            vm.updateOptions { o -> o.copy(disableBloat = it) }
        }
        if (opts.disableBloat) {
            TextButton(
                onClick = { vm.toggleBloatPicker(true) },
                modifier = Modifier.padding(start = 4.dp),
            ) {
                Text("Customize individual bloat packages (${state.selectedBloatPackages.size})", color = CleanTvColors.Accent, fontSize = 12.sp)
            }
        }
        OptionRow("Speed & low-RAM tunings", "Snappier transitions (0.4x / 0.5x)", opts.speedTunings) {
            vm.updateOptions { o -> o.copy(speedTunings = it) }
        }
        OptionRow("AdGuard Private DNS", "Blocks ads & trackers system-wide", opts.adGuardDns) {
            vm.updateOptions { o -> o.copy(adGuardDns = it) }
        }
        OptionRow(
            "Switch default Home",
            if (profile.allowHomeSwitch) "Protected by 150 s auto-restore watchdog" else profile.homeSwitchWarning.ifBlank { "Not recommended on this TV" },
            opts.switchDefaultHome,
        ) {
            vm.updateOptions { o -> o.copy(switchDefaultHome = it) }
        }
        if (info.isUserDebug) {
            Spacer(Modifier.height(6.dp))
            Text("Root / userdebug options", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CleanTvColors.Accent)
            OptionRow("Enable hidden API policy", "Lets system tools & tweaks work cleanly on Android 9+", opts.rootEnableHiddenApi) {
                vm.updateOptions { o -> o.copy(rootEnableHiddenApi = it) }
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { vm.applySetup() },
            colors = ButtonDefaults.buttonColors(containerColor = CleanTvColors.Accent),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Apply Setup & Save Restore Point", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { vm.backToConnect() }, modifier = Modifier.fillMaxWidth()) {
            Text("Back", color = CleanTvColors.TextSecondary)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun OptionRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CleanTvColors.Surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                Text(subtitle, color = CleanTvColors.TextSecondary, fontSize = 12.sp)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun ProgressScreen(state: MainUiState, vm: MainViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.step == AppStep.DONE && state.error == null) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CleanTvColors.Success)
                Spacer(Modifier.width(8.dp))
                Text("Setup complete!", fontWeight = FontWeight.Bold, fontSize = 19.sp)
            } else {
                Text("Applying setup...", fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { state.progress },
            color = CleanTvColors.Accent,
            trackColor = CleanTvColors.SurfaceElevated,
            modifier = Modifier.fillMaxWidth().height(8.dp),
        )
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(CleanTvColors.Surface, RoundedCornerShape(14.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.logs.forEach { line ->
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = CleanTvColors.TextPrimary)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (state.step == AppStep.DONE) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { vm.toggleRestoreSheet(true) },
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("Restore")
                }
                Button(
                    onClick = { vm.backToConnect() },
                    colors = ButtonDefaults.buttonColors(containerColor = CleanTvColors.Accent),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun RestorePointsSheet(points: List<RestorePoint>, onRestore: (RestorePoint) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
        Text("Restore Points", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(4.dp))
        Text("Re-enable disabled packages and restore your previous Home screen.", color = CleanTvColors.TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        points.forEach { rp ->
            Card(
                colors = CardDefaults.cardColors(containerColor = CleanTvColors.SurfaceElevated),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rp.tvDisplayName, fontWeight = FontWeight.Medium)
                        Text(
                            "${DateFormat.getDateTimeInstance().format(Date(rp.timestampMs))} · ${rp.disabledPackages.size} pkgs",
                            color = CleanTvColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    TextButton(onClick = { onRestore(rp) }) {
                        Text("Restore", color = CleanTvColors.Accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun BloatPickerSheet(state: MainUiState, vm: MainViewModel) {
    val info = state.deviceInfo ?: return
    val profile = state.matchedProfile ?: return
    val present = profile.disablePackages.filter { info.installedPackages.contains(it) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text("Select Bloat Packages", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(4.dp))
        Text("Only checked packages will be disabled (never uninstalled — fully reversible).", color = CleanTvColors.TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        if (present.isEmpty()) {
            Text("No matching bloat packages found on this TV.", color = CleanTvColors.TextSecondary, fontSize = 13.sp)
        } else {
            present.forEach { pkg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.toggleBloatPackage(pkg) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = state.selectedBloatPackages.contains(pkg),
                        onCheckedChange = { vm.toggleBloatPackage(pkg) },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(pkg, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = CleanTvColors.TextPrimary)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { vm.toggleBloatPicker(false) },
            colors = ButtonDefaults.buttonColors(containerColor = CleanTvColors.Accent),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Done (${state.selectedBloatPackages.size} selected)", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun WirelessPairGuideSheet(onClose: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
        Text("Android 11–14 Wireless Debugging", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            "Some newer Google TVs only open a pairing port until paired once. Run these 3 commands once from any computer:",
            color = CleanTvColors.TextSecondary,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CleanTvColors.SurfaceElevated, RoundedCornerShape(12.dp))
                .padding(14.dp),
        ) {
            Text(
                "adb pair <TV_IP>:<PAIR_PORT> <6_DIGIT_CODE>\nadb connect <TV_IP>:<CONNECT_PORT>\nadb tcpip 5555",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = CleanTvColors.Accent,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "After that, come back here and connect to <TV_IP>:5555 (or any IP:PORT directly).",
            color = CleanTvColors.TextSecondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onClose,
            colors = ButtonDefaults.buttonColors(containerColor = CleanTvColors.Accent),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Got it", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
    }
}
