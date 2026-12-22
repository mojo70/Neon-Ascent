package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseSubject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists the currently active follower [GlucoseSubject] across process restarts.
 */
interface GlucoseSubjectStore {
    val activeSubject: Flow<GlucoseSubject>

    suspend fun setActiveSubject(subject: GlucoseSubject)
}

/**
 * In-memory [GlucoseSubjectStore] defaulting to [GlucoseSubject.self] for unit tests.
 */
class InMemoryGlucoseSubjectStore(
    initialSubject: GlucoseSubject = GlucoseSubject.self()
) : GlucoseSubjectStore {
    private val _activeSubject = MutableStateFlow(initialSubject)
    override val activeSubject: Flow<GlucoseSubject> = _activeSubject.asStateFlow()

    override suspend fun setActiveSubject(subject: GlucoseSubject) {
        _activeSubject.value = subject
    }
}
