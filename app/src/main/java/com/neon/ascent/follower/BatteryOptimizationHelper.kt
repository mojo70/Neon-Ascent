package com.neon.ascent.follower

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Checks and requests Android Doze / battery optimization exemption so the Dexcom
 * follower service and exact alarms can run reliably in the background.
 */
@Singleton
class BatteryOptimizationHelper @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    /**
     * Returns `true` if Neon Ascent is already exempt from Android battery optimizations.
     */
    fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Builds the system intent prompting the user to exempt Neon Ascent from battery optimizations.
     */
    @SuppressLint("BatteryLife")
    fun createRequestIgnoreIntent(): Intent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.fromParts("package", context.packageName, null),
    )

    /**
     * Builds the fallback system battery optimization settings intent if direct prompt is unavailable.
     */
    fun createBatterySettingsFallbackIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /**
     * Launches the battery optimization exemption dialog if the app is not already exempt.
     *
     * @param launchContext Activity or application [Context] used to start the system intent.
     * @return `true` if a system settings/dialog activity was launched, `false` if already exempt
     *   or if no handler activity could be started.
     */
    fun requestIgnoreBatteryOptimizations(launchContext: Context = context): Boolean {
        if (isIgnoringBatteryOptimizations()) return false

        val primaryIntent = createRequestIgnoreIntent().apply {
            if (launchContext !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        return try {
            launchContext.startActivity(primaryIntent)
            true
        } catch (_: ActivityNotFoundException) {
            val fallbackIntent = createBatterySettingsFallbackIntent().apply {
                if (launchContext !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            try {
                launchContext.startActivity(fallbackIntent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }
}
