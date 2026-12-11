package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.rules.AccomplishmentEngine
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/**
 * Pure parser for Heavy / Strong-style workout CSV exports.
 *
 * Expected canonical columns:
 * `title, start_time, end_time, exercise_title, set_index, set_type, weight_lbs, reps, notes`
 *
 * Also tolerates common aliases (`weight_kg`, `exercise_notes`, `workout_notes`, `description`,
 * `set_order`, `date`) and RFC-4180 quoting/newlines.
 */
object HeavyCsvParser {

    private const val KG_TO_LBS = 2.2046226f

    private val dateTimeFormatters: List<DateTimeFormatter> = listOf(
        // Heavy / Hevy standard: "22 Oct 2026, 09:15" or "22 Oct 2026, 9:15"
        DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d MMM yyyy, H:mm")
            .toFormatter(Locale.ENGLISH),
        DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d MMM yyyy, H:mm:ss")
            .toFormatter(Locale.ENGLISH),
        DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d MMM yyyy H:mm")
            .toFormatter(Locale.ENGLISH),
        DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("MMM d, yyyy, H:mm")
            .toFormatter(Locale.ENGLISH),
        // Strong / ISO-like local timestamps
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ENGLISH),
        DateTimeFormatter.ISO_LOCAL_DATE_TIME,
        // US slash timestamps
        DateTimeFormatter.ofPattern("M/d/yyyy H:mm:ss", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("M/d/yyyy H:mm", Locale.ENGLISH),
        DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("M/d/yyyy h:mm a")
            .toFormatter(Locale.ENGLISH)
    )

    private data class ParsedRow(
        val lineNumber: Int,
        val title: String,
        val startTime: Instant,
        val endTime: Instant?,
        val exerciseTitle: String,
        val setIndex: Int?,
        val rawSetType: String,
        val setType: SetType,
        val weightLbs: Float,
        val reps: Int,
        val notes: String?
    )

    private data class SessionGroupKey(
        val startEpochSeconds: Long,
        val normalizedTitle: String
    )

    fun parse(
        csvContent: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HeavyParseResult {
        val cleaned = csvContent.removePrefix("\uFEFF")
        if (cleaned.isBlank()) {
            return emptyParseResult()
        }

        val records = parseCsvRecords(cleaned)
        if (records.isEmpty()) {
            return emptyParseResult()
        }

        val headerRow = records.first().fields
        val headerIndex = buildHeaderIndex(headerRow)

        val titleIdx = findColumn(headerIndex, "title", "workout_title", "workout_name")
        val startTimeIdx = findColumn(headerIndex, "start_time", "date", "started_at")
        val endTimeIdx = findColumn(headerIndex, "end_time", "ended_at")
        val exerciseTitleIdx = findColumn(headerIndex, "exercise_title", "exercise_name", "exercise")
        val setIndexIdx = findColumn(headerIndex, "set_index", "set_order", "set_number")
        val setTypeIdx = findColumn(headerIndex, "set_type", "type")
        val weightLbsIdx = findColumn(headerIndex, "weight_lbs", "weight")
        val weightKgIdx = findColumn(headerIndex, "weight_kg")
        val repsIdx = findColumn(headerIndex, "reps", "rep_count")
        val notesIdx = findColumn(headerIndex, "notes", "exercise_notes", "workout_notes", "description")

        if (startTimeIdx == null || exerciseTitleIdx == null || repsIdx == null) {
            return HeavyParseResult(
                sessions = emptyList(),
                summary = HeavyParseSummary(
                    earliestStartTime = null,
                    latestStartTime = null,
                    sessionCount = 0,
                    exerciseCount = 0,
                    uniqueExerciseTitles = emptyList(),
                    uniqueExerciseCount = 0,
                    totalSetCount = 0,
                    workingVolumeLoad = 0f,
                    skippedRowCount = (records.size - 1).coerceAtLeast(0),
                    skippedRows = listOf(
                        SkippedCsvRow(
                            lineNumber = records.first().lineNumber,
                            reason = "Missing required columns (start_time, exercise_title, reps)"
                        )
                    )
                )
            )
        }

        val parsedRows = mutableListOf<ParsedRow>()
        val skippedRows = mutableListOf<SkippedCsvRow>()

        for (i in 1 until records.size) {
            val record = records[i]
            val fields = record.fields
            if (fields.all { it.isBlank() }) continue

            val rawStart = fieldAt(fields, startTimeIdx)
            val startTime = parseTimestamp(rawStart, zoneId)
            if (startTime == null) {
                skippedRows.add(SkippedCsvRow(record.lineNumber, "Unparseable start_time"))
                continue
            }

            val rawEnd = fieldAt(fields, endTimeIdx)
            val endTime = if (rawEnd.isBlank()) null else parseTimestamp(rawEnd, zoneId)

            val exerciseTitle = fieldAt(fields, exerciseTitleIdx).trim()
            if (exerciseTitle.isBlank()) {
                skippedRows.add(SkippedCsvRow(record.lineNumber, "Missing exercise_title"))
                continue
            }

            val rawReps = fieldAt(fields, repsIdx).trim()
            val reps = parsePositiveInt(rawReps)
            if (reps == null) {
                skippedRows.add(SkippedCsvRow(record.lineNumber, "Invalid reps value"))
                continue
            }

            val weightLbs = parseWeightLbs(
                rawWeightLbs = fieldAt(fields, weightLbsIdx),
                rawWeightKg = fieldAt(fields, weightKgIdx)
            )
            if (weightLbs == null) {
                skippedRows.add(SkippedCsvRow(record.lineNumber, "Invalid weight value"))
                continue
            }

            val rawTitle = fieldAt(fields, titleIdx).trim().ifBlank { "Imported Workout" }
            val rawSetIndex = fieldAt(fields, setIndexIdx).trim()
            val setIndex = if (rawSetIndex.isBlank()) null else rawSetIndex.toIntOrNull()
            val rawSetType = fieldAt(fields, setTypeIdx).trim()
            val setType = mapSetType(rawSetType)
            val notes = fieldAt(fields, notesIdx).trim().ifBlank { null }

            parsedRows.add(
                ParsedRow(
                    lineNumber = record.lineNumber,
                    title = rawTitle,
                    startTime = startTime,
                    endTime = endTime,
                    exerciseTitle = exerciseTitle,
                    setIndex = setIndex,
                    rawSetType = rawSetType,
                    setType = setType,
                    weightLbs = weightLbs,
                    reps = reps,
                    notes = notes
                )
            )
        }

        if (parsedRows.isEmpty()) {
            return HeavyParseResult(
                sessions = emptyList(),
                summary = HeavyParseSummary(
                    earliestStartTime = null,
                    latestStartTime = null,
                    sessionCount = 0,
                    exerciseCount = 0,
                    uniqueExerciseTitles = emptyList(),
                    uniqueExerciseCount = 0,
                    totalSetCount = 0,
                    workingVolumeLoad = 0f,
                    skippedRowCount = skippedRows.size,
                    skippedRows = skippedRows
                )
            )
        }

        // Group into candidate sessions by start_time + normalized title
        val groupedBySession = LinkedHashMap<SessionGroupKey, MutableList<ParsedRow>>()
        for (row in parsedRows) {
            val key = SessionGroupKey(
                startEpochSeconds = row.startTime.epochSecond,
                normalizedTitle = normalizeKey(row.title)
            )
            groupedBySession.getOrPut(key) { mutableListOf() }.add(row)
        }

        val sessions = groupedBySession.entries
            .sortedWith(compareBy<Map.Entry<SessionGroupKey, MutableList<ParsedRow>>> { it.key.startEpochSeconds }
                .thenBy { it.key.normalizedTitle })
            .map { (_, sessionRows) ->
                buildSessionCandidate(sessionRows)
            }

        val uniqueTitles = sessions
            .flatMap { it.exercises }
            .map { it.rawTitle }
            .distinctBy { normalizeKey(it) }

        val summary = HeavyParseSummary(
            earliestStartTime = sessions.minOfOrNull { it.startTime },
            latestStartTime = sessions.maxOfOrNull { it.startTime },
            sessionCount = sessions.size,
            exerciseCount = sessions.sumOf { it.exerciseCount },
            uniqueExerciseTitles = uniqueTitles,
            uniqueExerciseCount = uniqueTitles.size,
            totalSetCount = sessions.sumOf { it.setCount },
            workingVolumeLoad = sessions.sumOf { it.workingVolumeLoad.toDouble() }.toFloat(),
            skippedRowCount = skippedRows.size,
            skippedRows = skippedRows
        )

        return HeavyParseResult(
            sessions = sessions,
            summary = summary
        )
    }

    private fun buildSessionCandidate(sessionRows: List<ParsedRow>): HeavySessionCandidate {
        val first = sessionRows.first()
        val startTime = first.startTime
        val endTime = sessionRows.mapNotNull { it.endTime }.maxOrNull()
        val durationSeconds = if (endTime != null && endTime.isAfter(startTime)) {
            Duration.between(startTime, endTime).seconds
        } else {
            0L
        }

        val sessionKey = generateSessionIdempotencyKey(startTime, first.title)

        // Preserve exercise appearance order within the session
        val exerciseGroups = LinkedHashMap<String, MutableList<ParsedRow>>()
        for (row in sessionRows) {
            val normExercise = normalizeKey(row.exerciseTitle)
            exerciseGroups.getOrPut(normExercise) { mutableListOf() }.add(row)
        }

        val exercises = exerciseGroups.entries.mapIndexed { orderIndex, (normExercise, exRows) ->
            val rawExTitle = exRows.first().exerciseTitle
            val logKey = generateLogIdempotencyKey(sessionKey, orderIndex, rawExTitle)

            val orderedSetRows = exRows
                .withIndex()
                .sortedWith(compareBy<IndexedValue<ParsedRow>> { it.value.setIndex ?: it.index }.thenBy { it.index })

            val sets = orderedSetRows.mapIndexed { idx, (_, row) ->
                val resolvedSetIndex = row.setIndex ?: idx
                val setKey = generateSetIdempotencyKey(
                    logKey = logKey,
                    setIndex = resolvedSetIndex,
                    weightLbs = row.weightLbs,
                    reps = row.reps,
                    setType = row.setType
                )
                val isWorking = row.setType != SetType.WARMUP && row.setType != SetType.STRETCH
                val volumeLoad = row.weightLbs * row.reps
                val e1rm = if (isWorking) {
                    AccomplishmentEngine.calculateEstimatedOneRepMax(row.weightLbs, row.reps)
                } else {
                    0f
                }
                HeavySetCandidate(
                    setIdempotencyKey = setKey,
                    setIndex = resolvedSetIndex,
                    setType = row.setType,
                    rawSetType = row.rawSetType,
                    weightLbs = row.weightLbs,
                    reps = row.reps,
                    notes = row.notes,
                    volumeLoad = volumeLoad,
                    estimatedOneRepMax = e1rm
                )
            }

            val combinedExerciseNotes = exRows
                .mapNotNull { it.notes }
                .distinct()
                .joinToString(" | ")
                .ifBlank { null }

            HeavyExerciseCandidate(
                logIdempotencyKey = logKey,
                order = orderIndex,
                rawTitle = rawExTitle,
                normalizedTitle = normExercise,
                notes = combinedExerciseNotes,
                sets = sets
            )
        }

        val sessionNotes = sessionRows
            .mapNotNull { it.notes }
            .distinct()
            .take(3)
            .joinToString(" | ")
            .ifBlank { null }

        return HeavySessionCandidate(
            sessionIdempotencyKey = sessionKey,
            title = first.title,
            startTime = startTime,
            endTime = endTime,
            durationSeconds = durationSeconds,
            notes = sessionNotes,
            exercises = exercises
        )
    }

    fun generateSessionIdempotencyKey(startTime: Instant, title: String): String {
        val canonical = "v1|session|${startTime.epochSecond}|${normalizeKey(title)}"
        return "heavy_sess_${sha256Hex(canonical).take(16)}"
    }

    fun generateLogIdempotencyKey(sessionKey: String, order: Int, exerciseTitle: String): String {
        val canonical = "v1|log|$sessionKey|$order|${normalizeKey(exerciseTitle)}"
        return "heavy_log_${sha256Hex(canonical).take(16)}"
    }

    fun generateSetIdempotencyKey(
        logKey: String,
        setIndex: Int,
        weightLbs: Float,
        reps: Int,
        setType: SetType
    ): String {
        val canonicalWeight = String.format(Locale.US, "%.2f", weightLbs)
        val canonical = "v1|set|$logKey|$setIndex|$canonicalWeight|$reps|${setType.name}"
        return "heavy_set_${sha256Hex(canonical).take(16)}"
    }

    fun normalizeKey(raw: String): String {
        return raw.trim()
            .lowercase(Locale.ENGLISH)
            .replace(Regex("\\s+"), " ")
    }

    internal fun mapSetType(raw: String): SetType {
        return when (raw.trim().lowercase(Locale.ENGLISH)) {
            "warmup", "warm_up", "warm-up", "w" -> SetType.WARMUP
            "dropset", "drop_set", "drop-set", "drop", "d" -> SetType.DROP
            "failure", "fail", "f" -> SetType.FAILURE
            else -> SetType.NORMAL
        }
    }

    internal fun parseTimestamp(raw: String, zoneId: ZoneId): Instant? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        // Try ISO Instant / OffsetDateTime / ZonedDateTime first
        runCatching { return Instant.parse(trimmed) }
        runCatching { return OffsetDateTime.parse(trimmed).toInstant() }
        runCatching { return ZonedDateTime.parse(trimmed).toInstant() }

        for (formatter in dateTimeFormatters) {
            runCatching {
                val localDateTime = LocalDateTime.parse(trimmed, formatter)
                return localDateTime.atZone(zoneId).toInstant()
            }
        }
        return null
    }

    private fun parsePositiveInt(raw: String): Int? {
        if (raw.isBlank()) return null
        val asInt = raw.toIntOrNull() ?: raw.toFloatOrNull()?.let { f ->
            if (f > 0f && f % 1f == 0f) f.toInt() else null
        }
        return asInt?.takeIf { it > 0 }
    }

    private fun parseWeightLbs(rawWeightLbs: String, rawWeightKg: String): Float? {
        val lbsTrimmed = rawWeightLbs.trim()
        if (lbsTrimmed.isNotBlank()) {
            val parsed = lbsTrimmed.toFloatOrNull() ?: return null
            if (parsed.isNaN() || parsed.isInfinite() || parsed < 0f) return null
            return parsed
        }
        val kgTrimmed = rawWeightKg.trim()
        if (kgTrimmed.isNotBlank()) {
            val parsedKg = kgTrimmed.toFloatOrNull() ?: return null
            if (parsedKg.isNaN() || parsedKg.isInfinite() || parsedKg < 0f) return null
            return parsedKg * KG_TO_LBS
        }
        // Blank weight column is valid for bodyweight exercises (0 lbs added load)
        return 0f
    }

    private fun buildHeaderIndex(headerFields: List<String>): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        headerFields.forEachIndexed { index, raw ->
            val key = raw.trim()
                .lowercase(Locale.ENGLISH)
                .replace('-', '_')
                .replace(Regex("\\s+"), "_")
            if (key.isNotBlank() && key !in map) {
                map[key] = index
            }
        }
        return map
    }

    private fun findColumn(headerIndex: Map<String, Int>, vararg aliases: String): Int? {
        for (alias in aliases) {
            val idx = headerIndex[alias]
            if (idx != null) return idx
        }
        return null
    }

    private fun fieldAt(fields: List<String>, index: Int?): String {
        if (index == null || index < 0 || index >= fields.size) return ""
        return fields[index]
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun emptyParseResult(): HeavyParseResult = HeavyParseResult(
        sessions = emptyList(),
        summary = HeavyParseSummary(
            earliestStartTime = null,
            latestStartTime = null,
            sessionCount = 0,
            exerciseCount = 0,
            uniqueExerciseTitles = emptyList(),
            uniqueExerciseCount = 0,
            totalSetCount = 0,
            workingVolumeLoad = 0f,
            skippedRowCount = 0,
            skippedRows = emptyList()
        )
    )

    private data class CsvRecord(
        val lineNumber: Int,
        val fields: List<String>
    )

    /**
     * RFC-4180 compliant CSV tokenizer supporting quoted commas, escaped quotes (`""`),
     * CRLF/LF line endings, and multiline quoted values while tracking 1-based starting line numbers.
     */
    private fun parseCsvRecords(input: String): List<CsvRecord> {
        val records = mutableListOf<CsvRecord>()
        var currentFields = mutableListOf<String>()
        val fieldBuilder = StringBuilder()

        var inQuotes = false
        var currentLine = 1
        var recordStartLine = 1
        var i = 0
        val length = input.length

        while (i < length) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < length && input[i + 1] == '"') {
                        fieldBuilder.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    if (ch == '\r') {
                        if (i + 1 < length && input[i + 1] == '\n') {
                            fieldBuilder.append('\n')
                            currentLine++
                            i += 2
                            continue
                        } else {
                            fieldBuilder.append('\n')
                            currentLine++
                        }
                    } else {
                        if (ch == '\n') currentLine++
                        fieldBuilder.append(ch)
                    }
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (fieldBuilder.isEmpty()) {
                            inQuotes = true
                        } else {
                            fieldBuilder.append(ch)
                        }
                    }
                    ',' -> {
                        currentFields.add(fieldBuilder.toString())
                        fieldBuilder.setLength(0)
                    }
                    '\r', '\n' -> {
                        if (ch == '\r' && i + 1 < length && input[i + 1] == '\n') {
                            i++
                        }
                        currentFields.add(fieldBuilder.toString())
                        fieldBuilder.setLength(0)
                        if (currentFields.any { it.isNotBlank() }) {
                            records.add(CsvRecord(recordStartLine, currentFields))
                        }
                        currentFields = mutableListOf()
                        currentLine++
                        recordStartLine = currentLine
                    }
                    else -> fieldBuilder.append(ch)
                }
            }
            i++
        }

        if (fieldBuilder.isNotEmpty() || currentFields.isNotEmpty()) {
            currentFields.add(fieldBuilder.toString())
            if (currentFields.any { it.isNotBlank() }) {
                records.add(CsvRecord(recordStartLine, currentFields))
            }
        }

        return records
    }
}
