package com.watchnav.com

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.watchnav.com.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Toast.makeText(this, "Notification permission granted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Without notifications, directions can't reach your watch", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize().testTag("main_scaffold"),
                    containerColor = Color(0xFF1C1B1F)
                ) { innerPadding ->
                    DashboardScreen(modifier = Modifier.padding(innerPadding).fillMaxSize())
                }
            }
        }
    }
}

@Composable
fun DashboardScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var isNotificationEnabled by remember { mutableStateOf(false) }
    var canPost by remember { mutableStateOf(true) }
    var isMapsInstalled by remember { mutableStateOf(false) }
    var isNothingXInstalled by remember { mutableStateOf(false) }
    val isServiceConnected by NavListenerService.isServiceConnected.collectAsState()
    val isBridgeEnabled by BridgeState.isEnabled.collectAsState()
    val activeDirection by NavNotificationHelper.currentDirection.collectAsState()

    val checkStatus = {
        BridgeState.isEnabledNow(context)   // loads the persisted value on first pass
        isNotificationEnabled = isNotificationServiceEnabled(context)
        canPost = NavNotificationHelper.canPost(context)
        isMapsInstalled = isPackageInstalled(context, "com.google.android.apps.maps") ||
                          isPackageInstalled(context, "com.waze")
        isNothingXInstalled = isPackageInstalled(context, "com.nothing.x") ||
                              isPackageInstalled(context, "com.nothing.smartwatch") ||
                              isPackageInstalled(context, "com.nothing.smartwatch.cmf") ||
                              isPackageInstalled(context, "com.nothing.smartcenter")
    }

    // Re-check every time the user returns, e.g. from Android's settings screens.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            checkStatus()
            delay(750) // the system normally binds the listener by itself; give it a moment
            if (isNotificationEnabled && !NavListenerService.isServiceConnected.value) {
                NavListenerService.requestReconnect(context)
            }
        }
    }

    // Access can also be granted or revoked while the dashboard stays on screen.
    LaunchedEffect(isServiceConnected) { checkStatus() }

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AppHeader()

        BridgeToggleCard(
            isEnabled = isBridgeEnabled,
            onToggle = { enabled ->
                BridgeState.setEnabled(context, enabled)
                Toast.makeText(
                    context,
                    if (enabled) "WatchNav on — directions will be sent to your watch"
                    else "WatchNav off — Maps will be ignored",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        GlobalStatusCard(
            isNotificationEnabled = isNotificationEnabled,
            isServiceConnected = isServiceConnected,
            canPost = canPost,
            isBridgeEnabled = isBridgeEnabled
        )

        CustomActionPanel(
            context = context,
            isNotificationEnabled = isNotificationEnabled,
            isServiceConnected = isServiceConnected,
            canPost = canPost,
            onRefresh = { checkStatus() }
        )

        SystemChecklistCard(
            isNotificationEnabled = isNotificationEnabled,
            canPost = canPost,
            isMapsInstalled = isMapsInstalled,
            isNothingXInstalled = isNothingXInstalled
        )

        ActiveNavigationCard(
            activeDirection = activeDirection,
            isBridgeEnabled = isBridgeEnabled,
            onTriggerTest = {
                val dummyDirection = NavDirection(
                    instruction = "Turn Right onto Grand Avenue",
                    distance = "250 m",
                    street = "Grand Ave",
                    action = "Right"
                )
                NavNotificationHelper.post(context, dummyDirection)
                Toast.makeText(context, "Simulated navigation notification sent!", Toast.LENGTH_SHORT).show()
                checkStatus()
            },
            onClearTest = {
                NavNotificationHelper.cancel(context)
                Toast.makeText(context, "Cleared navigation notifications", Toast.LENGTH_SHORT).show()
                checkStatus()
            }
        )

        SetupInstructionsCard()

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun AppHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.watchnav_logo),
                contentDescription = "WatchNav Logo",
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Fit
            )
            Text(
                text = "WatchNav",
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE6E1E5),
                letterSpacing = (-0.5).sp
            )
        }
    }
}

/**
 * Master on/off switch. Off means WatchNav stays quiet while Maps is running,
 * without having to revoke notification access or uninstall anything.
 */
@Composable
fun BridgeToggleCard(
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isEnabled) Color(0xFF211F24) else Color(0xFF1F1D22)
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().testTag("bridge_toggle_card"),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isEnabled) Color(0xFFD0BCFF).copy(alpha = 0.4f) else Color(0xFF49454F).copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (isEnabled) Color(0xFF4A4458) else Color(0xFF2B2930),
                        RoundedCornerShape(20.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = null,
                    tint = if (isEnabled) Color(0xFFD0BCFF) else Color(0xFF938F99),
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isEnabled) "WatchNav is ON" else "WatchNav is OFF",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = if (isEnabled) Color(0xFFE6E1E5) else Color(0xFFCAC4D0)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isEnabled) {
                        "Directions are forwarded to your watch whenever Maps navigates."
                    } else {
                        "Maps navigation is ignored. Nothing is sent to your watch."
                    },
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFFCAC4D0)
                )
            }

            Switch(
                checked = isEnabled,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("bridge_toggle_switch"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF381E72),
                    checkedTrackColor = Color(0xFFD0BCFF),
                    uncheckedThumbColor = Color(0xFF938F99),
                    uncheckedTrackColor = Color(0xFF2B2930)
                )
            )
        }
    }
}

@Composable
fun GlobalStatusCard(
    isNotificationEnabled: Boolean,
    isServiceConnected: Boolean,
    canPost: Boolean,
    isBridgeEnabled: Boolean
) {
    val isPermissionReady = isNotificationEnabled && isServiceConnected && canPost
    val isSystemReady = isPermissionReady && isBridgeEnabled

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF4A4458)),
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFD0BCFF).copy(alpha = 0.1f))
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "SERVICE STATUS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.5.sp,
                    color = Color(0xFFEADDFF)
                )
                Box(
                    modifier = Modifier
                        .background(
                            when {
                                isSystemReady -> Color(0xFFD0BCFF)
                                isPermissionReady -> Color(0xFFCAC4D0)   // paused by the user
                                else -> Color(0xFFF2B8B5)
                            },
                            shape = RoundedCornerShape(100.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            isSystemReady -> "ACTIVE"
                            isPermissionReady -> "PAUSED"
                            else -> "REQUIRED"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isSystemReady -> Color(0xFF381E72)
                            isPermissionReady -> Color(0xFF1C1B1F)
                            else -> Color(0xFF601410)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = when {
                        isSystemReady -> "Listening"
                        isPermissionReady -> "Paused"
                        else -> "Inactive"
                    },
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Light,
                    color = Color.White
                )
                if (isSystemReady) {
                    Row(
                        modifier = Modifier.padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(modifier = Modifier.size(4.dp).background(Color(0xFFD0BCFF), RoundedCornerShape(2.dp)))
                        Box(modifier = Modifier.size(4.dp).background(Color(0xFFD0BCFF).copy(alpha = 0.6f), RoundedCornerShape(2.dp)))
                        Box(modifier = Modifier.size(4.dp).background(Color(0xFFD0BCFF).copy(alpha = 0.3f), RoundedCornerShape(2.dp)))
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = when {
                    isSystemReady -> "Ready to bridge navigation notifications to your CMF Watch 3 Pro."
                    isPermissionReady -> "Turned off above. Maps can navigate without WatchNav interrupting your watch."
                    !canPost -> "WatchNav's notifications are blocked, so nothing can reach your watch."
                    else -> "Access setup requested. Read notifications permission missing or listener offline."
                },
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = Color(0xFFEADDFF).copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
fun SystemChecklistCard(
    isNotificationEnabled: Boolean,
    canPost: Boolean,
    isMapsInstalled: Boolean,
    isNothingXInstalled: Boolean
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF211F24)),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF49454F).copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "System Integrations",
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = Color(0xFFE6E1E5)
            )
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = Color(0xFF49454F))
            Spacer(modifier = Modifier.height(12.dp))

            ChecklistItem(
                label = "Notification Reader Access",
                isOk = isNotificationEnabled,
                description = "Required to intercept Google Maps/Waze turn lists"
            )
            ChecklistItem(
                label = "WatchNav notifications allowed",
                isOk = canPost,
                description = "Required to pass directions on to your watch"
            )
            ChecklistItem(
                label = "Google Maps or Waze detected",
                isOk = isMapsInstalled,
                description = "Required as primary navigation engine source"
            )
            ChecklistItem(
                label = "Nothing X watch app detected",
                isOk = isNothingXInstalled,
                description = "Required companion app to deliver alerts over Bluetooth"
            )
        }
    }
}

@Composable
fun ChecklistItem(label: String, isOk: Boolean, description: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .then(
                    if (isOk) Modifier.background(Color(0xFFBFCFAD), RoundedCornerShape(12.dp))
                    else Modifier
                        .background(Color.Transparent, RoundedCornerShape(12.dp))
                        .border(2.dp, Color(0xFFF2B8B5), RoundedCornerShape(12.dp))
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isOk) Icons.Default.Check else Icons.Default.Close,
                contentDescription = null,
                tint = if (isOk) Color(0xFF1A1C16) else Color(0xFFF2B8B5),
                modifier = Modifier.size(14.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (isOk) Color(0xFFE6E1E5) else Color(0xFFE6E1E5).copy(alpha = 0.5f)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = description, fontSize = 12.sp, color = Color(0xFFCAC4D0))
        }
    }
}

/** Shown while the notification listener is not delivering anything. */
@Composable
private fun ConnectionHelp(context: Context, isNotificationEnabled: Boolean) {
    val linkColors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD0BCFF))
    Column(modifier = Modifier.fillMaxWidth().testTag("connection_help")) {
        if (isNotificationEnabled) {
            Text(
                text = "Listener disconnected. Tap Reconnect. If it stays disconnected, turn WatchNav off and on again in Notification access.",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = Color(0xFFCAC4D0)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        NavListenerService.requestReconnect(context)
                        Toast.makeText(context, "Reconnect requested", Toast.LENGTH_SHORT).show()
                    },
                    colors = linkColors
                ) { Text("Reconnect") }
                TextButton(
                    onClick = { openSettings(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    colors = linkColors
                ) { Text("Notification access") }
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Text(
                text = "Switch greyed out? Android restricts apps installed from an APK. Open App info, tap the ⋮ menu, choose 'Allow restricted settings', then grant access again.",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = Color(0xFFCAC4D0)
            )
            TextButton(
                onClick = { openSettings(context, appInfoIntent(context)) },
                colors = linkColors
            ) { Text("Open App info") }
        }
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
        Toast.makeText(context, "Could not open Settings: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun CustomActionPanel(
    context: Context,
    isNotificationEnabled: Boolean,
    isServiceConnected: Boolean,
    canPost: Boolean,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isNotificationEnabled) {
            Button(
                onClick = { openSettings(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("grant_permission_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD0BCFF),
                    contentColor = Color(0xFF381E72)
                ),
                shape = RoundedCornerShape(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = Color(0xFF381E72)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "GRANT PERMISSIONS", fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
        }

        if (!isNotificationEnabled || !isServiceConnected) {
            ConnectionHelp(context = context, isNotificationEnabled = isNotificationEnabled)
        }

        if (!canPost) {
            Button(
                onClick = { openSettings(context, notificationSettingsIntent(context)) },
                modifier = Modifier.fillMaxWidth().height(56.dp).testTag("allow_notifications_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD0BCFF),
                    contentColor = Color(0xFF381E72)
                ),
                shape = RoundedCornerShape(28.dp)
            ) {
                Text(text = "ALLOW NOTIFICATIONS", fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
        }

        OutlinedButton(
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD0BCFF)),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF49454F)),
            shape = RoundedCornerShape(25.dp)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "RE-VERIFY PERMISSIONS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
        }
    }
}

@Composable
fun ActiveNavigationCard(
    activeDirection: NavDirection?,
    isBridgeEnabled: Boolean,
    onTriggerTest: () -> Unit,
    onClearTest: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF211F24)),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF49454F).copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(text = "Live Stream Monitor", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color(0xFFE6E1E5))
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = "Real-time bridge parser preview from navigation notifications", fontSize = 12.sp, color = Color(0xFFCAC4D0))
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = Color(0xFF49454F))
            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = Color(0xFF1C1B1F),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF49454F).copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (activeDirection != null) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = Color(0xFFBFCFAD),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (activeDirection.distance.isNotBlank())
                                "${activeDirection.distance} → ${activeDirection.instruction}"
                            else activeDirection.instruction,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (activeDirection.action.isNotBlank())
                                "${activeDirection.action}: ${activeDirection.street}"
                            else activeDirection.street,
                            fontSize = 14.sp,
                            color = Color(0xFFBFCFAD),
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Icon(imageVector = Icons.Default.Info, contentDescription = null, tint = Color(0xFF49454F), modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "No Routing Stream Received", fontWeight = FontWeight.Medium, fontSize = 14.sp, color = Color(0xFFCAC4D0))
                        Text(text = "Awaiting active routing on your mobile device", fontSize = 12.sp, color = Color(0xFF49454F))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onTriggerTest,
                    enabled = isBridgeEnabled,
                    modifier = Modifier.weight(1f).height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4A4458), contentColor = Color(0xFFEADDFF)),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Trigger Test", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onClearTest,
                    modifier = Modifier.weight(1f).height(44.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF2B8B5)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF49454F)),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear Test", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SetupInstructionsCard() {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF211F24)),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF49454F).copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(text = "Required Setup Action Items", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color(0xFFE6E1E5))
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = Color(0xFF49454F))
                Spacer(modifier = Modifier.height(12.dp))
                InstructionStep(order = "1", text = "Grant notification reader access permission by tapping 'GRANT PERMISSIONS' above.")
                InstructionStep(order = "2", text = "Open the Nothing X App on your phone. Go to Watch Settings -> Notification Options. Scroll to find and whitelist/enable 'WatchNav' in the companion forwarding list.")
                InstructionStep(order = "3", text = "In the same list, turn Google Maps and Waze OFF so your watch doesn't show every direction twice. Keep their notifications ON in your phone's settings: WatchNav reads them.")
                InstructionStep(order = "4", text = "Go to Phone Settings -> Apps -> Google Maps -> Battery. Choose 'Unrestricted' battery optimization so maps updates aren't frozen during background routing.")
                InstructionStep(order = "5", text = "Set WatchNav App's battery settings to 'Unrestricted' (optional, but highly recommended for uninterrupted trips).")
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF49454F).copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF49454F), RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(imageVector = Icons.Default.Info, contentDescription = null, tint = Color(0xFFD0BCFF), modifier = Modifier.size(20.dp))
                Text(
                    text = "Enable WatchNav in Nothing X app's notification settings to see directions on your wrist.",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFFCAC4D0),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun InstructionStep(modifier: Modifier = Modifier, order: String, text: String) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(Color(0xFF4A4458), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = order, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFFEADDFF))
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = text, fontSize = 14.sp, lineHeight = 20.sp, color = Color(0xFFCAC4D0), modifier = Modifier.weight(1f))
    }
}

private fun isNotificationServiceEnabled(context: Context): Boolean {
    val enabledListeners = NotificationManagerCompat.getEnabledListenerPackages(context)
    return enabledListeners.contains(context.packageName)
}

private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (_: Exception) {
        false
    }
}
