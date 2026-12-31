package com.watchnav.com

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val TEST_DIRECTION = NavDirection("Turn right onto Grand Avenue", "250 m", "Grand Avenue", "Right")

/** What the phone currently allows and has installed. */
data class SetupStatus(
    val hasAccess: Boolean,
    val canPost: Boolean,
    val hasNavApp: Boolean,
    val hasNothingX: Boolean
)

/** The single thing the dashboard asks the user to look at. */
enum class DashboardStatus { OFF, BLOCKED, LIVE, NEEDS_ACCESS, DISCONNECTED, NO_NAV_APP, READY }

internal fun dashboardStatus(
    isOn: Boolean,
    isConnected: Boolean,
    setup: SetupStatus,
    direction: NavDirection?
) = when {
    !isOn -> DashboardStatus.OFF
    !setup.canPost -> DashboardStatus.BLOCKED
    direction != null -> DashboardStatus.LIVE
    !setup.hasAccess -> DashboardStatus.NEEDS_ACCESS
    !isConnected -> DashboardStatus.DISCONNECTED
    !setup.hasNavApp -> DashboardStatus.NO_NAV_APP
    else -> DashboardStatus.READY
}

@Composable
fun DashboardScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var setup by remember {
        BridgeState.isEnabledNow(context) // loads the persisted value before it is observed
        mutableStateOf(readSetup(context))
    }
    val isOn by BridgeState.isEnabled.collectAsState()
    val isConnected by NavListenerService.isServiceConnected.collectAsState()
    val direction by NavNotificationHelper.currentDirection.collectAsState()

    val update by AppUpdater.state.collectAsState()
    val scope = rememberCoroutineScope()

    // Re-check every time the user returns, e.g. from Android's settings screens.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            setup = readSetup(context)
            AppUpdater.check(context)
            delay(750) // the system normally binds the listener by itself; give it a moment
            if (setup.hasAccess && !NavListenerService.isServiceConnected.value) {
                NavListenerService.requestReconnect(context)
            }
        }
    }

    // Access can also change while the dashboard stays on screen. Report a lost
    // connection only once it has lasted, so opening the app doesn't flash a warning.
    var isDisconnected by remember { mutableStateOf(false) }
    LaunchedEffect(isConnected, setup.hasAccess) {
        setup = readSetup(context)
        isDisconnected = false
        if (!isConnected) {
            delay(2000)
            isDisconnected = true
        }
    }

    DashboardContent(
        isOn = isOn,
        isConnected = !isDisconnected,
        setup = setup,
        direction = direction,
        onToggle = { BridgeState.setEnabled(context, it) },
        onOpenAccess = { openSettings(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
        onOpenAppInfo = { openSettings(context, appInfoIntent(context)) },
        onAllowNotifications = { openSettings(context, notificationSettingsIntent(context)) },
        onReconnect = {
            NavListenerService.requestReconnect(context)
            Toast.makeText(context, "Reconnecting", Toast.LENGTH_SHORT).show()
        },
        onSendTest = { NavNotificationHelper.post(context, TEST_DIRECTION) },
        onClearTest = { NavNotificationHelper.cancel(context) },
        update = update,
        onCheckUpdate = { AppUpdater.check(context, manual = true) },
        onUpdate = {
            scope.launch {
                AppUpdater.download(context)?.join()
                AppUpdater.install(context) // does nothing unless the download was verified
            }
        },
        modifier = modifier
    )
}

@Composable
internal fun DashboardContent(
    isOn: Boolean,
    isConnected: Boolean,
    setup: SetupStatus,
    direction: NavDirection?,
    modifier: Modifier = Modifier,
    onToggle: (Boolean) -> Unit = {},
    onOpenAccess: () -> Unit = {},
    onOpenAppInfo: () -> Unit = {},
    onAllowNotifications: () -> Unit = {},
    onReconnect: () -> Unit = {},
    onSendTest: () -> Unit = {},
    onClearTest: () -> Unit = {},
    update: UpdateState = UpdateState.Idle,
    onCheckUpdate: () -> Unit = {},
    onUpdate: () -> Unit = {}
) {
    val status = dashboardStatus(isOn, isConnected, setup, direction)
    val isTest = direction == TEST_DIRECTION

    Box(modifier.verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Header(isOn, onToggle)
            Spacer(Modifier.height(12.dp))
            WatchDial(
                direction = direction.takeIf { status == DashboardStatus.LIVE },
                isLit = status == DashboardStatus.LIVE || status == DashboardStatus.READY,
                idleIcon = when (status) {
                    DashboardStatus.OFF -> Icons.Filled.PowerSettingsNew
                    DashboardStatus.READY, DashboardStatus.LIVE -> Icons.Filled.Navigation
                    else -> Icons.Filled.PriorityHigh
                }
            )
            Spacer(Modifier.height(24.dp))
            StatusText(status, direction, isTest)

            when (status) {
                DashboardStatus.NEEDS_ACCESS -> {
                    PrimaryAction("Open notification access", onOpenAccess)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Hint("Switch greyed out? Open app info, tap ⋮, then Allow restricted settings.")
                        TextButton(onClick = onOpenAppInfo) { Text("Open app info") }
                    }
                }
                DashboardStatus.DISCONNECTED -> {
                    PrimaryAction("Reconnect", onReconnect)
                    Hint("Still disconnected? Turn notification access off and on again.")
                    TextButton(onClick = onOpenAccess) { Text("Open notification access") }
                }
                DashboardStatus.BLOCKED -> PrimaryAction("Allow notifications", onAllowNotifications)
                DashboardStatus.READY -> SecondaryAction("Send a test direction", onSendTest)
                DashboardStatus.LIVE -> if (isTest) SecondaryAction("Clear test direction", onClearTest)
                DashboardStatus.OFF, DashboardStatus.NO_NAV_APP -> Unit
            }

            Spacer(Modifier.height(32.dp))
            UpdateCard(update, onUpdate)
            SetupList(setup, onOpenAccess, onAllowNotifications)
            Spacer(Modifier.height(16.dp))
            VersionFooter(update, onCheckUpdate)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Header(isOn: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painterResource(R.drawable.watchnav_logo), contentDescription = null,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
        )
        Text(
            "WatchNav", style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() }
        )
        Switch(
            checked = isOn, onCheckedChange = onToggle,
            modifier = Modifier.testTag("bridge_switch").semantics { contentDescription = "Send directions to watch" }
        )
    }
}

@Composable
private fun StatusText(status: DashboardStatus, direction: NavDirection?, isTest: Boolean) {
    val (title, body) = when (status) {
        DashboardStatus.OFF -> "WatchNav is off" to "Switch it on to send directions to your watch."
        DashboardStatus.NEEDS_ACCESS -> "Allow notification access" to
            "WatchNav reads each turn from the Google Maps or Waze notification."
        DashboardStatus.DISCONNECTED -> "Not reading notifications" to "Android has disconnected WatchNav."
        DashboardStatus.BLOCKED -> "Notifications are blocked" to
            "Your watch receives directions as WatchNav notifications."
        DashboardStatus.NO_NAV_APP -> "No navigation app found" to "Install Google Maps or Waze to get directions."
        DashboardStatus.READY -> "Ready for your next trip" to "Start navigating in Google Maps or Waze."
        DashboardStatus.LIVE -> direction?.instruction.orEmpty() to
            if (isTest) "This is a test. Check that it shows on your watch." else "Sending directions to your watch."
    }
    Column(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Hint(body)
    }
}

@Composable
private fun Hint(text: String) = Text(
    text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun PrimaryAction(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.padding(top = 20.dp, bottom = 12.dp).fillMaxWidth().heightIn(min = 54.dp)
    ) { Text(label, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun SecondaryAction(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.padding(top = 20.dp).heightIn(min = 48.dp)
    ) { Text(label, style = MaterialTheme.typography.labelLarge) }
}

/** Shown only while there is an update to act on. */
@Composable
private fun UpdateCard(update: UpdateState, onUpdate: () -> Unit) {
    val (title, body) = when (update) {
        is UpdateState.Available -> "WatchNav ${update.release.version} is available" to
            if (update.downloadFailed) "The update couldn't be downloaded. Check your connection and try again."
            else "Android will ask you to confirm the update."
        is UpdateState.Downloading -> "Downloading WatchNav ${update.release.version}" to "${update.percent}%"
        is UpdateState.Ready -> "WatchNav ${update.release.version} is ready" to "Install it to finish updating."
        else -> return
    }
    Surface(
        color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                body, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp)
            )
            if (update is UpdateState.Downloading) {
                LinearProgressIndicator(
                    progress = { update.percent / 100f },
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp)
                )
            } else {
                Button(
                    onClick = onUpdate, shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)
                ) {
                    Text(
                        if (update is UpdateState.Ready) "Install" else "Update",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun VersionFooter(update: UpdateState, onCheckUpdate: () -> Unit) {
    val note = when (update) {
        UpdateState.Checking -> "Checking for updates"
        UpdateState.Current -> "You have the latest version"
        UpdateState.CheckFailed -> "Couldn't check for updates. Check your connection."
        else -> null
    }
    Text(
        listOfNotNull("Version ${BuildConfig.VERSION_NAME}", note).joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val canCheck = update == UpdateState.Idle || update == UpdateState.Current || update == UpdateState.CheckFailed
    if (AppUpdater.isSupported && canCheck) {
        TextButton(onClick = onCheckUpdate) { Text("Check for updates") }
    }
}

@Composable
private fun SetupList(setup: SetupStatus, onOpenAccess: () -> Unit, onAllowNotifications: () -> Unit) {
    var showWatchSteps by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Text(
            "Setup", style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(bottom = 10.dp).semantics { heading() }
        )
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp)) {
            Column {
                SetupRow("Notification access", setup.hasAccess, "Not allowed", onOpenAccess)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SetupRow("WatchNav notifications", setup.canPost, "Blocked", onAllowNotifications)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SetupRow("Google Maps or Waze", setup.hasNavApp, "Not installed")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SetupRow("Nothing X", setup.hasNothingX, "Not installed")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { showWatchSteps = !showWatchSteps }
                        .semantics { stateDescription = if (showWatchSteps) "Expanded" else "Collapsed" }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Watch, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "Watch and battery settings", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp)
                    )
                    Icon(
                        if (showWatchSteps) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(showWatchSteps) {
                    Column(
                        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "WatchNav can't check these for you.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Step(1, "In Nothing X, open Watch Settings, then Notification Options, and turn WatchNav on.")
                        Step(2, "In the same list, turn Google Maps and Waze off so directions don't arrive twice. Keep their notifications on in your phone's settings.")
                        Step(3, "In your phone's settings, set the battery use of Google Maps or Waze, and WatchNav, to Unrestricted.")
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupRow(label: String, isOk: Boolean, problem: String, onFix: (() -> Unit)? = null) {
    val tint = if (isOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    val fix = onFix.takeIf { !isOk }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (fix != null) Modifier.clickable(onClickLabel = "Fix", role = Role.Button, onClick = fix) else Modifier)
            .semantics(mergeDescendants = true) { if (isOk) stateDescription = "Done" }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (isOk) Icons.Filled.Check else Icons.Filled.ErrorOutline, null, tint = tint)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (!isOk) Text(problem, style = MaterialTheme.typography.bodyMedium, color = tint)
        }
        if (fix != null) Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row {
        Text("$number.", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(24.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

private fun readSetup(context: Context) = SetupStatus(
    hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context),
    canPost = NavNotificationHelper.canPost(context),
    hasNavApp = isAnyInstalled(context, "com.google.android.apps.maps", "com.waze"),
    hasNothingX = isAnyInstalled(
        context, "com.nothing.x", "com.nothing.smartwatch", "com.nothing.smartwatch.cmf", "com.nothing.smartcenter"
    )
)

private fun isAnyInstalled(context: Context, vararg packages: String) = packages.any {
    try {
        context.packageManager.getPackageInfo(it, 0)
        true
    } catch (_: Exception) {
        false
    }
}

private fun appInfoIntent(context: Context) = Intent(
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.fromParts("package", context.packageName, null)
)

private fun notificationSettingsIntent(context: Context) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else appInfoIntent(context)

private fun openSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "Couldn't open Settings: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
