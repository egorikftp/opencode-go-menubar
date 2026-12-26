package com.egoriku.opencodegostatus.ui

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import com.egoriku.opencodego.domain.DevicePollPolicy
import com.egoriku.opencodego.domain.UsageLevel
import com.egoriku.opencodego.domain.VersionComparator
import com.egoriku.opencodego.domain.UsageWindow as DomainUsageWindow
import com.egoriku.opencodegostatus.data.AppLanguage
import com.egoriku.opencodegostatus.data.AppStrings
import com.egoriku.opencodegostatus.data.AuthRepository
import com.egoriku.opencodegostatus.data.DeviceAuthorization
import com.egoriku.opencodegostatus.data.Localization
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.StatusRepository
import com.egoriku.opencodegostatus.data.WidgetFormat
import com.egoriku.opencodegostatus.data.UpdateChecker
import com.egoriku.opencodegostatus.data.LatestRelease
import com.egoriku.opencodegostatus.data.WidgetScheduler
import com.egoriku.opencodegostatus.data.WidgetState
import com.egoriku.opencodegostatus.widget.OpenCodeGoWidget
import com.egoriku.opencodegostatus.widget.OpenCodeGoWidgetReceiver
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContext = applicationContext

        setContent {
            val store = remember { SettingsStore(appContext) }
            var language by remember { mutableStateOf(store.language) }
            var apiKey by remember { mutableStateOf(store.apiKey) }
            var intervalMinutes by remember { mutableStateOf(store.refreshIntervalMinutes) }
            var thresholdAlerts by remember { mutableStateOf(store.thresholdAlerts) }
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                thresholdAlerts = granted
                store.thresholdAlerts = granted
            }
            fun setAlerts(enabled: Boolean) {
                if (enabled && Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        appContext,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    thresholdAlerts = enabled
                    store.thresholdAlerts = enabled
                }
            }
            var widgetFormat by remember { mutableStateOf(store.widgetFormat) }
            var widgetState by remember { mutableStateOf(store.loadWidgetState()) }
            var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
            var refreshing by remember { mutableStateOf(false) }
            var saved by remember { mutableStateOf(false) }
            var oauthSignedIn by remember { mutableStateOf(store.hasOAuth) }
            var oauthEmail by remember { mutableStateOf(store.oauthEmail) }
            var deviceLogin by remember { mutableStateOf<DeviceAuthorization?>(null) }
            var signInPending by remember { mutableStateOf(false) }
            var signInError by remember { mutableStateOf<String?>(null) }
            var signInJob by remember { mutableStateOf<Job?>(null) }
            var signInGeneration by remember { mutableStateOf(0) }
            var updateStatus by remember { mutableStateOf<String?>(null) }
            var latestRelease by remember { mutableStateOf<LatestRelease?>(null) }
            val currentVersion = remember {
                runCatching {
                    appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
                }.getOrNull() ?: "0.1.0"
            }
            val scope = rememberCoroutineScope()

            val strings = remember(language) {
                AppStrings(Localization.localizedContext(appContext, language))
            }

            fun refresh() {
                if (refreshing) return
                refreshing = true
                scope.launch {
                    try {
                        StatusRepository(appContext).refresh()
                    } finally {
                        withContext(NonCancellable) {
                            try {
                                OpenCodeGoWidget().updateAll(appContext)
                            } catch (_: Exception) {
                                // The launcher may have no widgets left.
                            }
                        }
                        widgetState = store.loadWidgetState()
                        oauthSignedIn = store.hasOAuth
                        oauthEmail = store.oauthEmail
                        refreshing = false
                    }
                }
            }

            fun openUrl(url: String) {
                try {
                    appContext.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (_: Exception) {
                    // No browser installed; the URL is still shown on screen.
                }
            }

            fun launchSignInFlow(initialDevice: DeviceAuthorization?, openBrowser: Boolean) {
                val generation = ++signInGeneration
                signInJob?.cancel()
                signInError = null
                signInPending = true
                deviceLogin = initialDevice
                signInJob = scope.launch {
                    val auth = AuthRepository(appContext)
                    val device = initialDevice ?: try {
                        auth.requestDeviceCode()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (generation == signInGeneration) {
                            signInError = e.message ?: e.javaClass.simpleName
                            signInPending = false
                            signInJob = null
                        }
                        return@launch
                    }
                    if (generation != signInGeneration) return@launch
                    if (initialDevice == null) {
                        store.savePendingDevice(device)
                        deviceLogin = device
                    }
                    if (openBrowser) openUrl(device.verificationUrl)
                    val policy = DevicePollPolicy(device.expiresAtMillis, device.intervalSeconds)
                    var terminalError: String? = null
                    while (isActive) {
                        val now = System.currentTimeMillis()
                        if (policy.isExpired(now)) {
                            terminalError = "expired_token"
                            break
                        }
                        delay(policy.nextDelayMillis(now))
                        if (policy.isExpired(System.currentTimeMillis())) {
                            terminalError = "expired_token"
                            break
                        }
                        val token = try {
                            auth.pollToken(device.deviceCode)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: IOException) {
                            // Transient network/5xx failure: keep polling until expiry.
                            continue
                        } catch (e: Exception) {
                            terminalError = e.message ?: e.javaClass.simpleName
                            break
                        }
                        when (token.error) {
                            null -> {
                                val access = token.accessToken
                                if (access != null && auth.completeSignIn(token)) {
                                    if (generation == signInGeneration) {
                                        store.clearPendingDevice()
                                        oauthSignedIn = true
                                        oauthEmail = store.oauthEmail
                                        deviceLogin = null
                                        signInError = null
                                        saved = false
                                        signInPending = false
                                        signInJob = null
                                        scope.launch {
                                            val email = auth.fetchAndStoreEmail(access)
                                            if (email != null && generation == signInGeneration) {
                                                oauthEmail = email
                                            }
                                        }
                                        refresh()
                                    }
                                    return@launch
                                }
                                terminalError = "invalid_response"
                                break
                            }
                            "authorization_pending" -> Unit
                            "slow_down" -> policy.slowDown()
                            "invalid_response" -> Unit
                            else -> {
                                terminalError = token.errorDescription ?: token.error
                                break
                            }
                        }
                    }
                    if (generation == signInGeneration) {
                        signInError = terminalError
                        signInPending = false
                        deviceLogin = null
                        signInJob = null
                        if (terminalError != null) store.clearPendingDevice()
                    }
                }
            }

            fun startSignIn() {
                if (signInPending) return
                launchSignInFlow(initialDevice = null, openBrowser = true)
            }

            fun cancelSignIn() {
                signInGeneration++
                signInJob?.cancel()
                signInJob = null
                signInPending = false
                deviceLogin = null
                signInError = null
                store.clearPendingDevice()
            }

            LaunchedEffect(Unit) {
                val pending = store.loadPendingDevice()
                if (pending != null) {
                    if (store.hasOAuth) {
                        store.clearPendingDevice()
                    } else {
                        launchSignInFlow(initialDevice = pending, openBrowser = false)
                    }
                }
                if (store.hasCredentials) refresh()
                while (isActive) {
                    delay(60_000)
                    nowMillis = System.currentTimeMillis()
                }
            }

            LaunchedEffect(saved) {
                if (saved) {
                    delay(2000)
                    saved = false
                }
            }

            OpenCodeGoTheme {
                SettingsScreen(
                    strings = strings,
                    language = language,
                    apiKey = apiKey,
                    oauthSignedIn = oauthSignedIn,
                    oauthEmail = oauthEmail,
                    deviceLogin = deviceLogin,
                    signInPending = signInPending,
                    signInError = signInError,
                    intervalMinutes = intervalMinutes,
                    thresholdAlerts = thresholdAlerts,
                    widgetFormat = widgetFormat,
                    state = widgetState,
                    nowMillis = nowMillis,
                    refreshing = refreshing,
                    saved = saved,
                    version = currentVersion,
                    updateStatus = updateStatus,
                    latestRelease = latestRelease,
                    onCheckUpdates = {
                        scope.launch {
                            val release = UpdateChecker.latest()
                            latestRelease = release?.takeIf {
                                VersionComparator().isNewer(it.tag, currentVersion)
                            }
                            updateStatus = when {
                                release == null -> strings.updateError
                                latestRelease != null -> strings.updateAvailable(release.tag)
                                else -> strings.updateUpToDate
                            }
                        }
                    },
                    onOpenRelease = { latestRelease?.let { openUrl(it.url) } },
                    onAddWidget = {
                        val manager = AppWidgetManager.getInstance(appContext)
                        val requested = Build.VERSION.SDK_INT >= 26 &&
                            manager.isRequestPinAppWidgetSupported &&
                            manager.requestPinAppWidget(
                                ComponentName(appContext, OpenCodeGoWidgetReceiver::class.java),
                                null,
                                null,
                            )
                        if (!requested) {
                            Toast.makeText(appContext, strings.widgetPinUnavailable, Toast.LENGTH_LONG).show()
                        }
                    },
                    onApiKeyChange = {
                        apiKey = it
                        saved = false
                    },
                    onLanguageChange = {
                        language = it
                        saved = false
                    },
                    onIntervalChange = {
                        intervalMinutes = it
                        saved = false
                    },
                    onThresholdAlertsChange = { setAlerts(it) },
                    onWidgetFormatChange = {
                        widgetFormat = it
                        saved = false
                    },
                    onSave = {
                        store.apiKey = apiKey.trim()
                        store.language = language
                        store.refreshIntervalMinutes = intervalMinutes
                        store.widgetFormat = widgetFormat
                        WidgetScheduler.schedule(appContext, intervalMinutes)
                        saved = true
                        refresh()
                        scope.launch { OpenCodeGoWidget().updateAll(appContext) }
                    },
                    onRefresh = { refresh() },
                    onSignIn = { startSignIn() },
                    onOpenPage = { deviceLogin?.let { openUrl(it.verificationUrl) } },
                    onCancelSignIn = { cancelSignIn() },
                    onSignOut = {
                        cancelSignIn()
                        scope.launch {
                            val auth = AuthRepository(appContext)
                            auth.revoke()
                            store.clearOAuth()
                            oauthSignedIn = false
                            oauthEmail = null
                            refresh()
                        }
                    },
                )
            }
        }
    }
}

// All Material 3 roles are defined explicitly so no baseline purple leaks into
// chips, cards or surface containers.
private val LightColors = lightColorScheme(
    primary = Color(0xFF2F6B4F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7EBDD),
    onPrimaryContainer = Color(0xFF0F2A1D),
    inversePrimary = Color(0xFF9BD4B2),
    secondary = Color(0xFF4F6354),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7EBDD),
    onSecondaryContainer = Color(0xFF0F2A1D),
    tertiary = Color(0xFF5D6359),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2E8DC),
    onTertiaryContainer = Color(0xFF1A1F18),
    background = Color(0xFFF7F8F4),
    onBackground = Color(0xFF1B1D19),
    surface = Color(0xFFF7F8F4),
    onSurface = Color(0xFF1B1D19),
    surfaceVariant = Color(0xFFE7EBE2),
    onSurfaceVariant = Color(0xFF5D6359),
    surfaceTint = Color(0xFF2F6B4F),
    inverseSurface = Color(0xFF2F342B),
    inverseOnSurface = Color(0xFFF1F3EC),
    error = Color(0xFFB04848),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF4DEDE),
    onErrorContainer = Color(0xFF3A2525),
    outline = Color(0xFF7F8678),
    outlineVariant = Color(0xFFC7CEC1),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF7F8F4),
    surfaceDim = Color(0xFFDDE1D6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F3EC),
    surfaceContainer = Color(0xFFEDF0E8),
    surfaceContainerHigh = Color(0xFFE7EBE2),
    surfaceContainerHighest = Color(0xFFE1E5DC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF74C69A),
    onPrimary = Color(0xFF0F1A13),
    primaryContainer = Color(0xFF25402F),
    onPrimaryContainer = Color(0xFFD7EBDD),
    inversePrimary = Color(0xFF2F6B4F),
    secondary = Color(0xFFA6C6AE),
    onSecondary = Color(0xFF0F2A1D),
    secondaryContainer = Color(0xFF2F4636),
    onSecondaryContainer = Color(0xFFD7EBDD),
    tertiary = Color(0xFFB9C4AF),
    onTertiary = Color(0xFF2A3327),
    tertiaryContainer = Color(0xFF3E4A3A),
    onTertiaryContainer = Color(0xFFD7EBDD),
    background = Color(0xFF111310),
    onBackground = Color(0xFFF1F3EC),
    surface = Color(0xFF171915),
    onSurface = Color(0xFFF1F3EC),
    surfaceVariant = Color(0xFF252921),
    onSurfaceVariant = Color(0xFFA6AD9E),
    surfaceTint = Color(0xFF74C69A),
    inverseSurface = Color(0xFFE7EBE2),
    inverseOnSurface = Color(0xFF2F342B),
    error = Color(0xFFE07878),
    onError = Color(0xFF3A1515),
    errorContainer = Color(0xFF5C2B2B),
    onErrorContainer = Color(0xFFF4DEDE),
    outline = Color(0xFF7B8374),
    outlineVariant = Color(0xFF434A3F),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2F342B),
    surfaceDim = Color(0xFF111310),
    surfaceContainerLowest = Color(0xFF0C0E0B),
    surfaceContainerLow = Color(0xFF171915),
    surfaceContainer = Color(0xFF1C1F1A),
    surfaceContainerHigh = Color(0xFF252921),
    surfaceContainerHighest = Color(0xFF2F342B),
)

@Composable
private fun OpenCodeGoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION") // OutlinedTextField + PasswordVisualTransformation is still the stable API in Material3 1.5.
@Composable
private fun SettingsScreen(
    strings: AppStrings,
    language: AppLanguage,
    apiKey: String,
    oauthSignedIn: Boolean,
    oauthEmail: String?,
    deviceLogin: DeviceAuthorization?,
    signInPending: Boolean,
    signInError: String?,
    intervalMinutes: Int,
    thresholdAlerts: Boolean,
    widgetFormat: WidgetFormat,
    state: WidgetState,
    nowMillis: Long,
    refreshing: Boolean,
    saved: Boolean,
    version: String,
    updateStatus: String?,
    latestRelease: LatestRelease?,
    onCheckUpdates: () -> Unit,
    onOpenRelease: () -> Unit,
    onAddWidget: () -> Unit,
    onApiKeyChange: (String) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onIntervalChange: (Int) -> Unit,
    onThresholdAlertsChange: (Boolean) -> Unit,
    onWidgetFormatChange: (WidgetFormat) -> Unit,
    onSave: () -> Unit,
    onRefresh: () -> Unit,
    onSignIn: () -> Unit,
    onOpenPage: () -> Unit,
    onCancelSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    Scaffold(
        topBar = { TopAppBar(title = { Text(strings.settings) }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            StatusCard(
                strings = strings,
                language = language,
                state = state,
                nowMillis = nowMillis,
                refreshing = refreshing,
                onRefresh = onRefresh,
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = strings.settingsAccount,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    when {
                        oauthSignedIn -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = strings.settingsSignedIn,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (!oauthEmail.isNullOrBlank()) {
                                    Text(
                                        text = oauthEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            OutlinedButton(onClick = onSignOut) {
                                Text(strings.settingsSignOut)
                            }
                        }
                        deviceLogin != null -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = strings.settingsDeviceCode,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = deviceLogin.userCode,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = deviceLogin.verificationUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = onOpenPage) {
                                        Text(strings.settingsOpenPage)
                                    }
                                    TextButton(onClick = onCancelSignIn) {
                                        Text(strings.settingsCancel)
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Text(
                                        text = strings.settingsSigningIn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        signInPending -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = strings.settingsSigningIn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> {
                            Button(onClick = onSignIn) {
                                Text(strings.settingsSignIn)
                            }
                        }
                    }
                    signInError?.let { detail ->
                        Text(
                            text = strings.signInError(detail),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = onApiKeyChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(strings.settingsApiKey) },
                        placeholder = { Text(strings.settingsApiKeyPlaceholder) },
                        supportingText = { Text(strings.settingsApiKeyHint) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )

                    ChoiceRow(
                        title = strings.settingsLanguage,
                        options = AppLanguage.entries,
                        selected = language,
                        label = { strings.languageLabel(it) },
                        onSelect = onLanguageChange,
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = strings.alertsTitle,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = thresholdAlerts,
                            onCheckedChange = onThresholdAlertsChange,
                        )
                    }
                    Text(
                        text = strings.alertsHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    ChoiceRow(
                        title = strings.settingsRefresh,
                        options = SettingsStore.REFRESH_INTERVAL_OPTIONS,
                        selected = intervalMinutes,
                        label = { strings.intervalLabel(it) },
                        onSelect = onIntervalChange,
                    )

                    ChoiceRow(
                        title = strings.settingsWidgetFormat,
                        options = WidgetFormat.entries,
                        selected = widgetFormat,
                        label = { strings.widgetFormatLabel(it) },
                        onSelect = onWidgetFormatChange,
                    )
                }
            }

            Button(
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
                enabled = !refreshing,
            ) {
                Text(if (saved) strings.saved else strings.save)
            }

            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://opencode.ai/console")),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(strings.console)
            }

            OutlinedButton(onClick = onAddWidget, modifier = Modifier.fillMaxWidth()) {
                Text(strings.addWidget)
            }

            Text(
                text = strings.appVersion(version),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onCheckUpdates, modifier = Modifier.fillMaxWidth()) {
                Text(strings.actionCheckUpdates)
            }
            if (updateStatus != null) {
                Text(
                    text = updateStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (latestRelease != null) {
                TextButton(onClick = onOpenRelease) {
                    Text(strings.updateAvailable(latestRelease.tag))
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StatusCard(
    strings: AppStrings,
    language: AppLanguage,
    state: WidgetState,
    nowMillis: Long,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = strings.statusTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    TextButton(onClick = onRefresh) {
                        Text(strings.refreshNow)
                    }
                }
            }

            val snapshot = state.snapshot
            if (snapshot == null) {
                val errorKind = state.errorKind
                if (errorKind != null) {
                    Text(
                        text = strings.error(errorKind, state.errorDetail),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        text = strings.statusNoData,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                snapshot.windows.forEach { window ->
                    MeterRow(
                        window = window,
                        strings = strings,
                        language = language,
                        nowMillis = nowMillis,
                    )
                }

                if (state.errorKind != null) {
                    Text(
                        text = strings.error(state.errorKind, state.errorDetail),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                val endsAt = snapshot.endsAtEpochMillis
                if (snapshot.cancelAtPeriodEnd) {
                    Text(
                        text = strings.statusCancelled,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (endsAt != null) {
                    Text(
                        text = strings.until(Localization.formatDate(endsAt, language)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = if (snapshot.extraUsage) strings.statusExtraOn else strings.statusExtraOff,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                state.updatedAtMillis?.let { updatedAt ->
                    Text(
                        text = strings.updated(Localization.formatDateTime(updatedAt, language)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeterRow(
    window: DomainUsageWindow,
    strings: AppStrings,
    language: AppLanguage,
    nowMillis: Long,
) {
    val accent = usageColor(window.level)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = strings.windowTitle(window.id),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${window.usedFormatted} / ${window.limitFormatted}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${window.percent}%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
        LinearProgressIndicator(
            progress = { window.progress.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = accent,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = strings.resets(
                    Localization.formatSkeleton(window.resetsAtEpochMillis, "MMMdjmm", language),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = Localization.formatRemaining(nowMillis, window.resetsAtEpochMillis, language),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
        }
    }
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option)) },
                )
            }
        }
    }
}

@Composable
private fun usageColor(level: UsageLevel): Color {
    val dark = isSystemInDarkTheme()
    return when (level) {
        UsageLevel.NORMAL -> if (dark) Color(0xFF74C69A) else Color(0xFF2F6B4F)
        UsageLevel.WARNING -> if (dark) Color(0xFFD4A857) else Color(0xFF9A6B24)
        UsageLevel.CRITICAL -> if (dark) Color(0xFFE07878) else Color(0xFFB04848)
    }
}
