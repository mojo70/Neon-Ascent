package com.neon.ascent.follower

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Outcome of [BatteryOptimizationHelper.recheckAndPromptIfNeeded]. */
enum class BatteryOptimizationRecheckResult {
    /** App is already exempt from Doze / battery optimization. */
    ALREADY_EXEMPT,

    /** App was still restricted and a system exemption prompt was launched. */
    PROMPT_LAUNCHED,

    /** App is still restricted, but the user was already prompted within the cooldown window. */
    COOLDOWN_ACTIVE,

    /** App is restricted, but no system settings activity could handle the prompt intent. */
    PROMPT_UNAVAILABLE,
}

internal interface BatteryOptimizationBackend {
    fun isIgnoringBatteryOptimizations(): Boolean
    fun getLastPromptedAtMillis(): Long
    fun setLastPromptedAtMillis(timestampMillis: Long)
    fun launchOptimizationPrompt(launchContext: Context?): Boolean
    fun createRequestIgnoreIntent(): Intent
    fun createBatterySettingsFallbackIntent(): Intent
}

/**
 * Checks, re-checks, and requests Android Doze / battery optimization exemption so
 * [FollowerService] and [ExactAlarmScheduler] can survive Doze and app standby reliably.
 */
@Singleton
class BatteryOptimizationHelper internal constructor(
    private val backend: BatteryOptimizationBackend,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        backend = AndroidBatteryOptimizationBackend(context),
        nowMillis = System::currentTimeMillis,
    )

    /**
     * Returns `true` if Neon Ascent is already exempt from Android battery optimizations.
     */
    fun isIgnoringBatteryOptimizations(): Boolean = backend.isIgnoringBatteryOptimizations()

    /**
     * Builds the system intent prompting the user to exempt Neon Ascent from battery optimizations.
     */
    fun createRequestIgnoreIntent(): Intent = backend.createRequestIgnoreIntent()

    /**
     * Builds the fallback system battery optimization settings intent if direct prompt is unavailable.
     */
    fun createBatterySettingsFallbackIntent(): Intent = backend.createBatterySettingsFallbackIntent()

    /**
     * Launches the battery optimization exemption dialog if the app is not already exempt.
     *
     * @param launchContext Activity or application [Context] used to start the system intent.
     * @return `true` if a system settings/dialog activity was launched, `false` if already exempt
     *   or if no handler activity could be started.
     */
    fun requestIgnoreBatteryOptimizations(launchContext: Context? = null): Boolean {
        if (isIgnoringBatteryOptimizations()) return false
        val launched = backend.launchOptimizationPrompt(launchContext)
        if (launched) {
            backend.setLastPromptedAtMillis(nowMillis())
        }
        return launched
    }

    /**
     * Re-checks whether Android (or an OEM battery manager) still restricts Neon Ascent from
     * ignoring battery optimizations and prompts the user again when [minRepromptIntervalMillis]
     * has elapsed since the previous prompt.
     *
     * Intended to be called from a foreground Activity (e.g. `MainActivity.onResume`) while the
     * follower service is enabled.
     */
    fun recheckAndPromptIfNeeded(
        launchContext: Context? = null,
        minRepromptIntervalMillis: Long = DEFAULT_REPROMPT_INTERVAL_MILLIS,
    ): BatteryOptimizationRecheckResult {
        if (isIgnoringBatteryOptimizations()) {
            return BatteryOptimizationRecheckResult.ALREADY_EXEMPT
        }

        val now = nowMillis()
        val lastPrompted = backend.getLastPromptedAtMillis()
        if (lastPrompted > 0L && now - lastPrompted < minRepromptIntervalMillis) {
            runCatching {
                Log.d(
                    TAG,
                    "Battery optimization still active; deferring re-prompt until cooldown expires",
                )
            }
            return BatteryOptimizationRecheckResult.COOLDOWN_ACTIVE
        }

        val launched = backend.launchOptimizationPrompt(launchContext)
        return if (launched) {
            backend.setLastPromptedAtMillis(now)
            BatteryOptimizationRecheckResult.PROMPT_LAUNCHED
        } else {
            BatteryOptimizationRecheckResult.PROMPT_UNAVAILABLE
        }
    }

    private class AndroidBatteryOptimizationBackend(
        private val appContext: Context,
    ) : BatteryOptimizationBackend {
        private val prefs by lazy {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }

        override fun isIgnoringBatteryOptimizations(): Boolean {
            val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return false
            return powerManager.isIgnoringBatteryOptimizations(appContext.packageName)
        }

        override fun getLastPromptedAtMillis(): Long =
            prefs.getLong(KEY_LAST_PROMPTED_AT_MS, 0L)

        override fun setLastPromptedAtMillis(timestampMillis: Long) {
            prefs.edit {
                putLong(KEY_LAST_PROMPTED_AT_MS, timestampMillis)
            }
        }

        @SuppressLint("BatteryLife")
        override fun createRequestIgnoreIntent(): Intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.fromParts("package", appContext.packageName, null),
        )

        override fun createBatterySettingsFallbackIntent(): Intent =
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

        override fun launchOptimizationPrompt(launchContext: Context?): Boolean {
            val targetContext = launchContext ?: appContext
            val primaryIntent = createRequestIgnoreIntent().apply {
                if (targetContext !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            return try {
                targetContext.startActivity(primaryIntent)
                true
            } catch (_: ActivityNotFoundException) {
                val fallbackIntent = createBatterySettingsFallbackIntent().apply {
                    if (targetContext !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                try {
                    targetContext.startActivity(fallbackIntent)
                    true
                } catch (_: ActivityNotFoundException) {
                    false
                }
            }
        }
    }

    companion object {
        private const val TAG = "BatteryOptHelper"
        private const val PREFS_NAME = "follower_battery_opt_prefs"
        private const val KEY_LAST_PROMPTED_AT_MS = "last_prompted_at_ms"

        /** Re-prompt at most once every 24 hours if the app remains battery-optimized. */
        const val DEFAULT_REPROMPT_INTERVAL_MILLIS = 24L * 60L * 60L * 1000L
    }
}
