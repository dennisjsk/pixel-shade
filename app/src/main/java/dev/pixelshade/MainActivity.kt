package dev.pixelshade

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.pixelshade.shizuku.Shell

class Requirement(
    val title: String,
    val description: String,
    val isGranted: (Context) -> Boolean,
    val fix: (Context) -> Unit,
)

val requirements = listOf(
    Requirement(
        title = "Accessibility service",
        description = "Lets PixelShade catch the swipe down from the status bar and draw the panel.",
        isGranted = { context ->
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            val component = ComponentName(context, ShadeService::class.java).flattenToString()
            enabled.split(':').any { it.equals(component, ignoreCase = true) }
        },
        fix = { it.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
    ),
    Requirement(
        title = "Modify system settings",
        description = "Needed for the brightness slider and the auto-rotate tile.",
        isGranted = { it.canWriteSettings() },
        fix = { it.startActivity(it.writeSettingsIntent()) },
    ),
    Requirement(
        title = "Do Not Disturb access",
        description = "Needed to switch Do Not Disturb from the panel.",
        isGranted = { it.hasDndAccess() },
        fix = { it.startActivity(dndAccessIntent()) },
    ),
    Requirement(
        title = "Notification access",
        description = "Needed for the media controls in the panel.",
        isGranted = { it.hasNotificationAccess() },
        fix = { it.startActivity(notificationAccessIntent()) },
    ),
    Requirement(
        title = "Nearby devices",
        description = "Shows the connected Bluetooth device on the Bluetooth tile.",
        isGranted = { it.hasBluetoothPermission() },
        fix = { (it as? Activity)?.requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 0) },
    ),
    Requirement(
        title = "Shizuku",
        description = "Needed for Wi-Fi, Bluetooth, mobile data, airplane mode, location and battery saver. " +
            "Shizuku must be running; restart it after every reboot.",
        isGranted = { Shell.hasPermission() },
        fix = { context ->
            if (Shell.isShizukuRunning()) {
                Shell.requestPermission()
            } else {
                Shell.shizukuAppIntent(context)?.let(context::startActivity)
            }
        },
    ),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shell.init(this)
        enableEdgeToEdge()
        setContent {
            PixelShadeTheme {
                App(startInEdit = intent.getBooleanExtra(EXTRA_EDIT_TILES, false))
            }
        }
    }

    companion object {
        const val EXTRA_EDIT_TILES = "edit_tiles"
    }
}

enum class Screen(val title: String) {
    HOME("PixelShade"),
    EDIT_TILES("Edit tiles"),
    ABOUT("About"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(startInEdit: Boolean) {
    var screen by rememberSaveable { mutableStateOf(if (startInEdit) Screen.EDIT_TILES else Screen.HOME) }
    BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(screen.title) },
                navigationIcon = {
                    if (screen != Screen.HOME) {
                        IconButton(onClick = { screen = Screen.HOME }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (screen == Screen.HOME) {
                        TextButton(onClick = { screen = Screen.EDIT_TILES }) { Text("Edit tiles") }
                        IconButton(onClick = { screen = Screen.ABOUT }) {
                            Icon(Icons.Outlined.Info, contentDescription = "About")
                        }
                    }
                },
            )
        },
    ) { padding ->
        when (screen) {
            Screen.HOME -> Onboarding(padding)
            Screen.EDIT_TILES -> EditTiles(padding)
            Screen.ABOUT -> About(padding)
        }
    }
}

@Composable
fun Onboarding(contentPadding: PaddingValues) {
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refreshKey++
        onPauseOrDispose {}
    }

    LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        item { SectionHeader("Permissions") }
        items(requirements) { requirement ->
            RequirementRow(requirement, refreshKey)
        }
        item { SectionHeader("Panel") }
        item {
            SwitchSettingRow(
                "PixelShade", "Use the Pixel-style panel. When off, the swipe down opens Samsung's panel.",
                { isEnabled }, { isEnabled = it },
            )
        }
        item {
            SwitchSettingRow(
                "Brightness slider", "Show the brightness slider in the expanded panel.",
                { showBrightness }, { showBrightness = it },
            )
        }
        item { QuickPullDownRow() }
        item {
            SwitchSettingRow(
                "Block shade on lock screen", "Close Samsung's panel as soon as it's pulled down while the phone is locked.",
                { blocksLockScreenShade }, { blocksLockScreenShade = it },
            )
        }
        item { SectionHeader("Appearance") }
        item { AccentRow() }
        item { SectionHeader("Backup") }
        item { BackupRows() }
    }
}

@Composable
fun BackupRows() {
    val context = LocalContext.current
    fun attempt(success: String, action: () -> Unit) {
        val message = runCatching(action).fold({ success }, { "Failed: ${it.message}" })
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) attempt("Settings backed up") { Backup.write(context, uri) }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        attempt("Settings restored") { Backup.read(context, uri) }
        (context as Activity).recreate()
    }
    ListItem(
        headlineContent = { Text("Back up settings") },
        supportingContent = { Text("Save the tile layout, app shortcuts and panel settings to a file.") },
        modifier = Modifier.clickable { backup.launch("pixelshade-backup.json") },
    )
    ListItem(
        headlineContent = { Text("Restore settings") },
        supportingContent = { Text("Replace the current settings with ones from a backup file.") },
        modifier = Modifier.clickable { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
    )
}

@Composable
fun SwitchSettingRow(title: String, summary: String, get: PanelSettings.() -> Boolean, set: PanelSettings.(Boolean) -> Unit) {
    val context = LocalContext.current
    val settings = remember { PanelSettings(context) }
    var isChecked by remember { mutableStateOf(settings.get()) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = {
            Switch(
                checked = isChecked,
                onCheckedChange = {
                    isChecked = it
                    settings.set(it)
                },
            )
        },
    )
}

@Composable
fun QuickPullDownRow() {
    val context = LocalContext.current
    val settings = remember { PanelSettings(context) }
    var selected by remember { mutableStateOf(settings.quickPullDown) }
    ListItem(
        headlineContent = { Text("Quick pull down") },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Swipe down from this side of the status bar to open the full panel at once.")
                ChoiceRow(QuickPullDown.entries, selected, { it.label }) {
                    selected = it
                    settings.quickPullDown = it
                }
            }
        },
    )
}

@Composable
fun AccentRow() {
    val context = LocalContext.current
    val settings = remember { PanelSettings(context) }
    var accent by remember { mutableStateOf(settings.accent) }
    var color by remember { mutableStateOf(settings.accentColor) }
    var contrast by remember { mutableStateOf(settings.contrast) }
    var style by remember { mutableStateOf(settings.style) }
    ListItem(
        headlineContent = { Text("Accent colour") },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Material You follows the system theme. Custom builds the panel's colours from one you pick.")
                ChoiceRow(Accent.entries, accent, { it.label }) {
                    if (it == Accent.CUSTOM && color == null) {
                        color = systemColorScheme(context, false).primary.toArgb().also { seed -> settings.accentColor = seed }
                    }
                    accent = it
                    settings.accent = it
                }
                val seed = color
                if (accent == Accent.CUSTOM && seed != null) {
                    HueSlider(seed) {
                        color = it
                        settings.accentColor = it
                    }
                    Text("Style")
                    ChoiceRow(AccentStyle.entries, style, { it.label }) {
                        style = it
                        settings.style = it
                    }
                    Text("Contrast")
                    ChoiceRow(Contrast.entries, contrast, { it.label }) {
                        contrast = it
                        settings.contrast = it
                    }
                }
            }
        },
    )
}

@Composable
fun HueSlider(color: Int, onChange: (Int) -> Unit) {
    val hsv = remember(color) { FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) } }
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(CircleShape)
                .background(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) })),
        )
        Slider(
            value = hsv[0],
            valueRange = 0f..360f,
            onValueChange = {
                onChange(android.graphics.Color.HSVToColor(floatArrayOf(it, hsv[1].coerceAtLeast(0.5f), hsv[2].coerceAtLeast(0.5f))))
            },
            colors = SliderDefaults.colors(
                thumbColor = Color(color),
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { index, option ->
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) { Text(label(option), maxLines = 1) }
        }
    }
}

@Composable
fun About(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        item {
            ListItem(
                headlineContent = { Text("PixelShade $version") },
                supportingContent = { Text("A Pixel-style notification shade for Samsung phones.") },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Check for updates") },
                supportingContent = { Text("Opens the latest release on GitHub. You have version $version.") },
                modifier = Modifier.clickable { open("$REPO_URL/releases/latest") },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Source code") },
                supportingContent = { Text(REPO_URL.removePrefix("https://")) },
                modifier = Modifier.clickable { open(REPO_URL) },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("License") },
                supportingContent = { Text("GNU General Public License v3.0") },
                modifier = Modifier.clickable { open("$REPO_URL/blob/main/LICENSE") },
            )
        }
    }
}

const val REPO_URL = "https://github.com/dennisjsk/pixel-shade"

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
fun RequirementRow(requirement: Requirement, refreshKey: Int) {
    val context = LocalContext.current
    val granted = remember(refreshKey) { requirement.isGranted(context) }
    ListItem(
        headlineContent = { Text(requirement.title) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(requirement.description)
                Text(
                    if (granted) "Granted" else "Not granted",
                    color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        trailingContent = {
            if (!granted) {
                Button(
                    onClick = { requirement.fix(context) },
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) { Text("Open") }
            }
        },
    )
}
