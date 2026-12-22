package com.neon.ascent.feature.notifications.data.workers

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.gson.Gson
import com.neon.ascent.core.domain.ai.AiCore
import com.neon.ascent.core.domain.ai.AiResult
import com.neon.ascent.core.data.datastore.BriefPreferencesDataStore
import com.neon.ascent.feature.notifications.data.SmartPingScheduler
import com.neon.ascent.core.data.notifications.BriefFactsBuilder
import com.neon.ascent.core.domain.notifications.BriefService
import com.neon.ascent.core.domain.notifications.brief.AmTemplateWriter
import com.neon.ascent.core.domain.notifications.brief.BriefCopyValidator
import com.neon.ascent.core.domain.notifications.brief.BriefStanceResolver
import com.neon.ascent.core.domain.notifications.brief.PmTemplateWriter
import com.neon.ascent.core.domain.notifications.models.BriefFacts
import com.neon.ascent.core.domain.notifications.models.BriefSlot
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Worker responsible for generating and displaying the daily "Neural Brief".
 * Aggregates biometric insights and provides actionable guidance.
 */
@HiltWorker
class NeuralBriefWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val briefService: BriefService,
    private val factsBuilder: BriefFactsBuilder,
    private val briefPrefs: BriefPreferencesDataStore,
    private val aiCore: AiCore,
    private val smartPingScheduler: SmartPingScheduler
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "// NEURAL_BRIEF_WORKER_START")
        return try {
            // 1. Determine Slot & Build Facts
            val currentHour = LocalTime.now().hour
            val slot = if (currentHour < 15) BriefSlot.AM else BriefSlot.PM
            var facts = factsBuilder.build(slot)

            // Rapid sync polling loop for AM brief when sleep telemetry is initially missing
            if (slot == BriefSlot.AM && facts.vitals.sleepMinutes == null) {
                Log.i(TAG, "// NO_SLEEP_DATA_ON_FIRST_PASS: Polling telemetry buffer for sleep records...")
                repeat(3) { attempt ->
                    kotlinx.coroutines.delay(2000L)
                    facts = factsBuilder.build(slot)
                    if (facts.vitals.sleepMinutes != null) {
                        Log.i(TAG, "// SLEEP_TELEMETRY_ACQUIRED on retry pass ${attempt + 1}: ${facts.vitals.sleepMinutes} min")
                        return@repeat
                    }
                }
            }

            val today = LocalDate.now().toString()
            val factsHash = facts.factsHash

            // 2. DataStore Guard
            val lastDate = briefPrefs.lastBriefDate.first()
            val lastHash = briefPrefs.lastBriefFactsHash.first()

            if (lastDate == today && lastHash == factsHash) {
                Log.i(TAG, "// SKIP: Pulse already delivered for today with same facts.")
                scheduleNextIfPossible()
                return Result.success()
            }

            // 3. Resolve Stance and Write Slot Copy
            val stance = BriefStanceResolver.resolve(facts)
            var copy = if (slot == BriefSlot.AM) {
                AmTemplateWriter.write(facts, stance)
            } else {
                PmTemplateWriter.write(facts, stance)
            }

            // 4. AI Polish (P1)
            if (aiCore.isReady()) {
                val polished = runAiPolish(facts, copy.shadeBody)
                if (polished != null) {
                    copy = copy.copy(shadeBody = polished)
                }
            }

            // Quiet hours & missing sleep data delivery guard
            val nowLocal = LocalTime.now()
            val quietEndStr = briefPrefs.quietHoursEnd.first()
            val quietEnd = try { LocalTime.parse(quietEndStr) } catch (_: Exception) { LocalTime.of(7, 0) }
            val isTest = inputData.getBoolean("is_test", false)

            if (!isTest) {
                val isQuietTime = nowLocal.isBefore(quietEnd) || nowLocal.isBefore(LocalTime.of(5, 0))
                if (slot == BriefSlot.AM && isQuietTime) {
                    Log.i(TAG, "// SUPPRESS_AM_BRIEF: Running during quiet hours/night ($nowLocal < $quietEnd). Card only.")
                    copy = copy.copy(shadeAllowed = false)
                }

                if (slot == BriefSlot.AM && facts.vitals.sleepMinutes == null) {
                    if (nowLocal.isBefore(LocalTime.of(10, 0))) {
                        Log.i(TAG, "// RETRY_SLEEP_TELEMETRY: Sleep data missing at $nowLocal (< 10:00 AM). Enqueuing 15m retry window.")
                        copy = copy.copy(shadeAllowed = false)

                        // Re-enqueue a 15-minute retry window to pull sleep data once synced
                        val retryRequest = OneTimeWorkRequestBuilder<NeuralBriefWorker>()
                            .setInitialDelay(15, TimeUnit.MINUTES)
                            .addTag("brief_sleep_retry")
                            .build()
                        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                            UNIQUE_WORK_NAME,
                            ExistingWorkPolicy.REPLACE,
                            retryRequest
                        )
                    } else {
                        Log.i(TAG, "// SLEEP_TELEMETRY_TIMEOUT: Past 10:00 AM, proceeding with missing telemetry brief.")
                    }
                }
            }

            Log.d(TAG, "// SLOT: ${slot.name} | STANCE: ${stance.name} | Headline: ${copy.shadeHeadline}")

            // 5. Foreground & Delivery Check
            val isForeground = try {
                withContext(Dispatchers.Main) {
                    ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                }
            } catch (e: Throwable) {
                false
            }

            val notificationId = if (slot == BriefSlot.AM) BriefService.BRIEF_NOTIFICATION_ID_AM else BriefService.BRIEF_NOTIFICATION_ID_PM

            val lastPostedDate = briefPrefs.lastBriefNotificationPostedDate.first()
            val alreadyPostedToday = lastPostedDate == today

            if (!copy.shadeAllowed) {
                Log.i(TAG, "// SHADE_NOT_ALLOWED: Update card only, suppressing notification.")
            } else if (alreadyPostedToday) {
                Log.i(TAG, "// NOTIFICATION_ALREADY_POSTED_TODAY: Suppressing duplicate notification (dismissed or retried).")
            } else if (isForeground) {
                Log.i(TAG, "// APP_IN_FOREGROUND: Skipping notification, updating card holder.")
            } else {
                if (hasNotificationPermission()) {
                    val briefActions = copy.actions.map { action ->
                        BriefService.BriefAction(action.label, action.actionName, action.type)
                    }
                    briefService.showNeuralBrief(
                        title = copy.shadeHeadline,
                        content = copy.shadeBody,
                        actions = briefActions,
                        notificationId = notificationId
                    )
                    briefPrefs.updateLastBriefNotificationPostedDate(today)
                }
            }

            // 6. Update Prefs
            briefPrefs.updateLastBrief(
                date = today,
                slot = slot.name,
                factsHash = factsHash,
                title = copy.shadeHeadline,
                body = copy.shadeBody,
                cardBody = copy.cardBody,
                leadSessionId = facts.lastSession?.id,
                status = copy.status.name
            )

            // 7. Schedule Next Day (P1)
            scheduleNextIfPossible()

            Log.i(TAG, "// NEURAL_BRIEF_DELIVERED")
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "// CRITICAL_FAILURE: Neural Brief cycle failed", e)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private suspend fun runAiPolish(facts: BriefFacts, templateDraft: String): String? {
        val factsJson = Gson().toJson(facts)
        val prompt = """
            [SYSTEM: Neural Brief Polisher]
            Rewrite the following health/training brief to be more immersive and concise.
            
            [FACTS]
            $factsJson
            
            [DRAFT]
            $templateDraft
            
            [CONSTRAINTS]
            - Keep every number from the draft.
            - Maximum 80 words.
            - No questions.
            - Do NOT include UUIDs, session IDs, markdown **, or terms like 'sprawl', 'reboot', 'dangerously'.
            - Do NOT change the stance or core recommendation.
            - Output only the polished text.
        """.trimIndent()

        return when (val result = aiCore.generate(prompt, forceLocal = true)) {
            is AiResult.Success -> {
                val polished = result.text
                if (validatePolish(polished, templateDraft, facts)) {
                    polished
                } else {
                    Log.w(TAG, "// AI_POLISH_VALIDATION_FAILED: Failed safety or validator checks.")
                    null
                }
            }
            is AiResult.Failure -> null
        }
    }

    private fun validatePolish(polished: String, draft: String, facts: BriefFacts): Boolean {
        if (!BriefCopyValidator.isValid(polished, facts)) return false

        val glucoseShadeClause = facts.glucoseClause?.shadeClauseText
        if (glucoseShadeClause != null && !polished.contains(glucoseShadeClause)) {
            return false
        }

        val draftNumbers = extractNumbers(draft)
        val polishedNumbers = extractNumbers(polished)
        
        return draftNumbers.all { it in polishedNumbers }
    }

    private fun extractNumbers(text: String): Set<String> {
        return Regex("[0-9]+(?:\\.[0-9]+)?").findAll(text).map { it.value }.toSet()
    }

    private suspend fun scheduleNextIfPossible() {
        // For OneTimeWorkRequest chain
        smartPingScheduler.scheduleNextAdaptiveBrief()
    }

    private fun hasNotificationPermission(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true
    }

    companion object {
        private const val TAG = "NeuralBriefWorker"
        const val UNIQUE_WORK_NAME = "neural_brief_daily"

        /**
         * Schedules the periodic daily brief.
         * Default window is early morning, but respects user settings if available.
         */
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                .setRequiresBatteryNotLow(true)
                .setRequiresDeviceIdle(false) // Start with false for reliability, can be tuned
                .build()

            val workRequest = PeriodicWorkRequestBuilder<NeuralBriefWorker>(
                24, TimeUnit.HOURS, // Daily
                1, TimeUnit.HOURS   // 1-hour flex window
            )
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .addTag(TAG)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                workRequest
            )
        }
    }
}
