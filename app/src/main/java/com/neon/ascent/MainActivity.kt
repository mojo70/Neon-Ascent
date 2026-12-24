package com.neon.ascent

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import com.neon.ascent.feature.dashboard.DashboardViewModel
import com.neon.ascent.data.repository.HealthRepository
import com.neon.ascent.feature.health.data.workers.HealthSyncWorker
import com.neon.ascent.feature.notifications.data.NeuralBriefManager
import com.neon.ascent.feature.notifications.data.SmartPingScheduler
import com.neon.ascent.feature.notifications.ui.NotificationPermissionViewModel
import com.neon.ascent.ui.theme.NeonAscentTheme
import com.neon.ascent.ui.theme.ThemeViewModel
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.domain.usecase.ImportLegacyGoalsUseCase
import com.neon.ascent.domain.usecase.ImportLegacyQuestsUseCase
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var healthRepository: HealthRepository

    @Inject
    lateinit var smartPingScheduler: SmartPingScheduler

    @Inject
    lateinit var importLegacyGoalsUseCase: ImportLegacyGoalsUseCase

    @Inject
    lateinit var importLegacyQuestsUseCase: ImportLegacyQuestsUseCase

    @Inject
    lateinit var followerController: com.neon.ascent.follower.FollowerController

    private val notificationViewModel: NotificationPermissionViewModel by viewModels()

    // ActivityResultLauncher for POST_NOTIFICATIONS permission
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        notificationViewModel.onPermissionResult(isGranted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyUrgentAlarmWindowFlags(intent)
        
        // Schedule periodic health sync
        HealthSyncWorker.schedulePeriodicSync(this)

        // Initialize smart notification scheduling with safety
        val exceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
            android.util.Log.e("MainActivity", "Uncaught exception in lifecycleScope", throwable)
        }
        
        lifecycleScope.launch(exceptionHandler) {
            try {
                smartPingScheduler.scheduleSmartPings()
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Failed to schedule smart pings", e)
            }
            try {
                importLegacyGoalsUseCase()
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to run legacy goal import", e)
            }
            try {
                importLegacyQuestsUseCase()
            } catch (e: Exception) {
                Log.e("MainActivity", "Failed to run legacy quest import", e)
            }
        }

        // Check and request notification permission
        checkAndRequestNotificationPermission()

        setContent {
            val themeViewModel: ThemeViewModel = hiltViewModel()
            val visualMode by themeViewModel.visualMode.collectAsState()
            val neonIntensity by themeViewModel.neonIntensity.collectAsState()

            NeonAscentTheme(visualMode = visualMode, intensity = neonIntensity) {
                val context = LocalContext.current
                val view = LocalView.current

                LaunchedEffect(visualMode) {
                    val window = (context as? android.app.Activity)?.window ?: return@LaunchedEffect
                    val insetsController = WindowCompat.getInsetsController(window, view)
                    insetsController.isAppearanceLightStatusBars = visualMode == VisualMode.STEVE
                    insetsController.isAppearanceLightNavigationBars = visualMode == VisualMode.STEVE
                }

                val notificationTitle = intent.getStringExtra(NeuralBriefManager.EXTRA_NOTIFICATION_TITLE)
                val notificationMessage = intent.getStringExtra(NeuralBriefManager.EXTRA_NOTIFICATION_MESSAGE)
                val notificationTaskId = intent.getStringExtra(com.neon.ascent.feature.notifications.data.NeuralPingManager.EXTRA_TASK_ID)
                
                LaunchedEffect(notificationTitle, notificationMessage, notificationTaskId) {
                    notificationViewModel.setPendingNotification(notificationTitle, notificationMessage, notificationTaskId)
                }

                AppNavigation(notificationViewModel = notificationViewModel)
            }
        }
    }

    private fun checkAndRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return // No permission needed
        }

        val hasPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            notificationViewModel.onPermissionResult(true)
            return
        }

        // Show rationale screen first if needed
        if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            notificationViewModel.showRationale()
        } else {
            // Direct request
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            try {
                followerController.recheckBatteryOptimizationIfEnabled(this@MainActivity)
            } catch (e: Exception) {
                Log.w("MainActivity", "Failed to re-check battery optimization status", e)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyUrgentAlarmWindowFlags(intent)

        val notificationTitle = intent.getStringExtra(NeuralBriefManager.EXTRA_NOTIFICATION_TITLE)
        val notificationMessage = intent.getStringExtra(NeuralBriefManager.EXTRA_NOTIFICATION_MESSAGE)
        val notificationTaskId = intent.getStringExtra(com.neon.ascent.feature.notifications.data.NeuralPingManager.EXTRA_TASK_ID)
        notificationViewModel.setPendingNotification(notificationTitle, notificationMessage, notificationTaskId)
    }

    private fun applyUrgentAlarmWindowFlags(launchIntent: android.content.Intent?) {
        val isUrgentAlarm = launchIntent?.getBooleanExtra(
            com.neon.ascent.follower.FollowerService.EXTRA_FROM_URGENT_ALARM,
            false,
        ) == true
        setShowWhenLocked(isUrgentAlarm)
        setTurnScreenOn(isUrgentAlarm)
    }
}
