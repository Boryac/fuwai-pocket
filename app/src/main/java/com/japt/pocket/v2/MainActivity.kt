package com.japt.pocket.v2

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.japt.pocket.v2.core.config.SchoolConfig
import com.japt.pocket.v2.core.designsystem.JaptPocketTheme
import com.japt.pocket.v2.core.designsystem.DarkMode
import com.japt.pocket.v2.core.navigation.NotificationRoute
import com.japt.pocket.v2.data.campuscode.CampusCodeRepository
import com.japt.pocket.v2.data.notification.BackgroundPollPort
import com.japt.pocket.v2.data.notification.CampusNotificationDispatcher
import com.japt.pocket.v2.data.prefs.NotificationPolicyMirror
import com.japt.pocket.v2.data.prefs.NotificationPrefs
import com.japt.pocket.v2.data.prefs.NotificationPrefsStore
import com.japt.pocket.v2.data.prefs.UiPrefs
import com.japt.pocket.v2.data.prefs.UiPrefsStore
import com.japt.pocket.v2.feature.navigation.AppNavHost
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var uiPrefsStore: UiPrefsStore

    @Inject
    lateinit var notificationPrefsStore: NotificationPrefsStore

    @Inject
    lateinit var backgroundPollPort: Lazy<BackgroundPollPort>

    @Inject
    lateinit var campusCodeRepository: Lazy<CampusCodeRepository>

    private val pendingNotificationRoute = MutableStateFlow<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 拒绝后不打断使用；系统设置里重新授权即可恢复课前提醒。 */ }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureDeepLinkRoute(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureDeepLinkRoute(intent)
        ensureNotificationChannelsAsync()
        prewarmCampusCodeSessionAsync()

        val initialUiPrefs = uiPrefsStore.readStartupPrefsSync()
        setContent {
            // 使用启动轻量镜像作为首帧初始值，零白屏秒出首屏；同时持续订阅 DataStore 实时更新。
            val prefs by uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = initialUiPrefs)
            val notifPrefs by notificationPrefsStore.flow.collectAsStateWithLifecycle(initialValue = NotificationPrefs())
            val targetRoute by pendingNotificationRoute.collectAsStateWithLifecycle()
            LaunchedEffect(
                prefs.syncRefreshStrategy,
                prefs.backgroundSyncEnabled,
                prefs.parcelModuleEnabled,
                prefs.campusCardModuleEnabled,
                notifPrefs,
            ) {
                delay(600L)
                withContext(Dispatchers.IO) {
                    NotificationPolicyMirror.sync(this@MainActivity, notifPrefs)
                    val anyPollEnabled =
                        (SchoolConfig.wanxiaoElecConfigured && prefs.campusCardModuleEnabled && notifPrefs.campusAlertEnabled) ||
                            (SchoolConfig.PORTAL_BASE.isNotBlank() && notifPrefs.approvalEnabled) ||
                            (prefs.parcelModuleEnabled && notifPrefs.parcelEnabled)
                    backgroundPollPort.get().syncSchedule(
                        strategy = prefs.syncRefreshStrategy,
                        backgroundSyncEnabled = prefs.backgroundSyncEnabled,
                        anyPollEnabled = anyPollEnabled,
                        intervalMinutes = notifPrefs.backgroundPollIntervalMinutes,
                        wifiOnly = notifPrefs.backgroundPollWifiOnly,
                    )
                }
            }
            val systemDark = isSystemInDarkTheme()
            val dark = when (prefs.darkMode) {
                DarkMode.SYSTEM -> systemDark
                DarkMode.LIGHT -> false
                DarkMode.DARK -> true
            }
            LaunchedEffect(prefs.screenPrivacyEnabled) {
                if (prefs.screenPrivacyEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (dark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                )
                onDispose { }
            }
            JaptPocketTheme(
                darkMode = prefs.darkMode,
                preset = prefs.themePreset,
                variant = prefs.schemeVariant,
                accentEnabled = prefs.accentEnabled,
                visualStyle = prefs.visualStyle,
                glassMaterialMode = prefs.glassMaterialMode,
                reduceTransparency = prefs.reduceTransparency,
            ) {
                AppNavHost(
                    startTab = prefs.startTab,
                    navBarStyle = prefs.navBarStyle,
                    pendingNotificationRoute = targetRoute,
                    onConsumeNotificationRoute = { pendingNotificationRoute.value = null },
                    onDisclaimerAccepted = { requestNotificationPermissionOnceAsync() },
                )
            }
        }
    }

    private fun captureDeepLinkRoute(intent: Intent?) {
        val route = intent?.getStringExtra(NotificationRoute.EXTRA_TARGET_ROUTE)?.trim()
        if (!route.isNullOrEmpty()) {
            pendingNotificationRoute.value = route
            intent.removeExtra(NotificationRoute.EXTRA_TARGET_ROUTE)
        }
    }

    private fun requestNotificationPermissionOnceAsync() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        lifecycleScope.launch {
            val shouldAsk = withContext(Dispatchers.IO) {
                val prefs = getSharedPreferences(NOTIFICATION_STATE_PREFS, MODE_PRIVATE)
                val askedBefore = prefs.getBoolean(KEY_NOTIFICATION_PROMPTED, false) ||
                    getSharedPreferences(LEGACY_WIDGET_PREFS, MODE_PRIVATE)
                        .getBoolean(KEY_NOTIFICATION_PROMPTED, false)
                if (askedBefore) {
                    if (!prefs.getBoolean(KEY_NOTIFICATION_PROMPTED, false)) {
                        prefs.edit().putBoolean(KEY_NOTIFICATION_PROMPTED, true).apply()
                    }
                    false
                } else {
                    prefs.edit().putBoolean(KEY_NOTIFICATION_PROMPTED, true).apply()
                    true
                }
            }
            if (shouldAsk) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun ensureNotificationChannelsAsync() {
        lifecycleScope.launch(Dispatchers.IO) {
            delay(450L)
            val prefs = getSharedPreferences(NOTIFICATION_STATE_PREFS, MODE_PRIVATE)
            if (prefs.getInt(KEY_CHANNELS_VERSION, 0) != BuildConfig.VERSION_CODE) {
                runCatching { CampusNotificationDispatcher.ensureAllChannels(this@MainActivity) }
                prefs.edit().putInt(KEY_CHANNELS_VERSION, BuildConfig.VERSION_CODE).apply()
            }
        }
    }

    private fun prewarmCampusCodeSessionAsync() {
        if (com.japt.pocket.v2.core.config.SchoolConfig.WANXIAO_SCHOOL_CODE.isBlank()) return
        lifecycleScope.launch(Dispatchers.IO) {
            delay(CAMPUS_CODE_PREWARM_DELAY_MS)
            campusCodeRepository.get().prewarmSessionIfConnected()
        }
    }

    private companion object {
        const val KEY_NOTIFICATION_PROMPTED = "notification_permission_requested_v1"
        const val KEY_CHANNELS_VERSION = "notification_channels_version_code"
        const val NOTIFICATION_STATE_PREFS = "japt_notification_state"
        const val LEGACY_WIDGET_PREFS = "japt_widget_snapshots"
        const val NOTIFICATION_PROMPT_DELAY_MS = 700L
        const val CAMPUS_CODE_PREWARM_DELAY_MS = 2_500L
    }
}
