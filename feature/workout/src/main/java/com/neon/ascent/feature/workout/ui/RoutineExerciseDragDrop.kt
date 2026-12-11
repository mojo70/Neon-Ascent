package com.neon.ascent.feature.workout.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.neon.ascent.core.domain.workout.models.RoutineExercise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

internal fun <T> List<T>.moved(fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex == toIndex || fromIndex !in indices || toIndex !in indices) return this
    return toMutableList().apply {
        add(toIndex, removeAt(fromIndex))
    }
}

internal fun WorkoutUiState.withNewRoutineExerciseMoved(
    fromIndex: Int,
    toIndex: Int
): WorkoutUiState {
    if (fromIndex == toIndex) return this
    return if (isCreatingAugment) {
        if (fromIndex !in newAugmentExercises.indices || toIndex !in newAugmentExercises.indices) {
            return this
        }
        val movedKeys = if (newAugmentExerciseKeys.size == newAugmentExercises.size) {
            newAugmentExerciseKeys.moved(fromIndex, toIndex)
        } else {
            newAugmentExerciseKeys
        }
        copy(
            newAugmentExercises = newAugmentExercises.moved(fromIndex, toIndex),
            newAugmentExerciseKeys = movedKeys
        )
    } else {
        if (fromIndex !in newRoutineExercises.indices || toIndex !in newRoutineExercises.indices) {
            return this
        }
        val movedKeys = if (newRoutineExerciseKeys.size == newRoutineExercises.size) {
            newRoutineExerciseKeys.moved(fromIndex, toIndex)
        } else {
            newRoutineExerciseKeys
        }
        copy(
            newRoutineExercises = newRoutineExercises.moved(fromIndex, toIndex),
            newRoutineExerciseKeys = movedKeys
        )
    }
}

internal fun WorkoutUiState.withNewRoutineExerciseRemoved(
    routineExercise: RoutineExercise
): WorkoutUiState {
    return if (isCreatingAugment) {
        val index = newAugmentExercises.indexOfFirst { it === routineExercise }
            .takeIf { it != -1 }
            ?: newAugmentExercises.indexOf(routineExercise)
        if (index == -1) return this
        val updatedExercises = newAugmentExercises.toMutableList().apply { removeAt(index) }
        val updatedKeys = if (newAugmentExerciseKeys.size == newAugmentExercises.size) {
            newAugmentExerciseKeys.toMutableList().apply { removeAt(index) }
        } else {
            newAugmentExerciseKeys
        }
        copy(
            newAugmentExercises = updatedExercises,
            newAugmentExerciseKeys = updatedKeys
        )
    } else {
        val index = newRoutineExercises.indexOfFirst { it === routineExercise }
            .takeIf { it != -1 }
            ?: newRoutineExercises.indexOf(routineExercise)
        if (index == -1) return this
        val updatedExercises = newRoutineExercises.toMutableList().apply { removeAt(index) }
        val updatedKeys = if (newRoutineExerciseKeys.size == newRoutineExercises.size) {
            newRoutineExerciseKeys.toMutableList().apply { removeAt(index) }
        } else {
            newRoutineExerciseKeys
        }
        copy(
            newRoutineExercises = updatedExercises,
            newRoutineExerciseKeys = updatedKeys
        )
    }
}

internal fun WorkoutUiState.withWorkoutLogMoved(
    fromIndex: Int,
    toIndex: Int
): WorkoutUiState {
    if (fromIndex == toIndex || fromIndex !in logs.indices || toIndex !in logs.indices) {
        return this
    }
    val reorderedLogs = logs.moved(fromIndex, toIndex).mapIndexed { index, (log, sets) ->
        log.copy(order = index) to sets
    }
    val updatedRoutine = activeRoutine?.let { routine ->
        val exerciseOrder = reorderedLogs.map { it.first.exerciseId }
        val reorderedExercises = routine.exercises.sortedBy { re ->
            val idx = exerciseOrder.indexOf(re.exercise.id)
            if (idx != -1) idx else Int.MAX_VALUE
        }
        routine.copy(exercises = reorderedExercises)
    }
    return copy(
        logs = reorderedLogs,
        activeRoutine = updatedRoutine ?: activeRoutine
    )
}

internal data class ReorderableItemBounds(
    val index: Int,
    val offset: Int,
    val size: Int
)

internal fun findRoutineReorderSwapTarget(
    currentIndex: Int,
    draggedTop: Float,
    draggedSize: Int,
    visibleItems: List<ReorderableItemBounds>,
    itemCount: Int
): Int? {
    if (currentIndex !in 0 until itemCount || itemCount <= 1) return null
    val draggedBottom = draggedTop + draggedSize

    if (currentIndex < itemCount - 1) {
        val nextItem = visibleItems.firstOrNull { it.index == currentIndex + 1 }
        if (nextItem != null) {
            val nextMidpoint = nextItem.offset + nextItem.size / 2f
            if (draggedBottom > nextMidpoint) {
                return currentIndex + 1
            }
        }
    }

    if (currentIndex > 0) {
        val prevItem = visibleItems.firstOrNull { it.index == currentIndex - 1 }
        if (prevItem != null) {
            val prevMidpoint = prevItem.offset + prevItem.size / 2f
            if (draggedTop < prevMidpoint) {
                return currentIndex - 1
            }
        }
    }

    return null
}

@Composable
internal fun rememberRoutineExerciseDragDropState(
    lazyListState: LazyListState,
    itemCount: Int,
    onMove: (Int, Int) -> Unit,
    onDragFinished: () -> Unit = {}
): RoutineExerciseDragDropState {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val edgeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val maxAutoScrollPx = with(LocalDensity.current) { 14.dp.toPx() }
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnDragFinished by rememberUpdatedState(onDragFinished)
    val latestItemCount by rememberUpdatedState(itemCount)

    return remember(lazyListState, scope, haptic, edgeThresholdPx, maxAutoScrollPx) {
        RoutineExerciseDragDropState(
            lazyListState = lazyListState,
            scope = scope,
            haptic = haptic,
            edgeThresholdPx = edgeThresholdPx,
            maxAutoScrollPx = maxAutoScrollPx,
            itemCountProvider = { latestItemCount },
            onMove = { from, to -> latestOnMove(from, to) },
            onDragFinished = { latestOnDragFinished() }
        )
    }
}

@Stable
internal class RoutineExerciseDragDropState(
    private val lazyListState: LazyListState,
    private val scope: CoroutineScope,
    private val haptic: HapticFeedback,
    private val edgeThresholdPx: Float,
    private val maxAutoScrollPx: Float,
    private val itemCountProvider: () -> Int,
    private val onMove: (Int, Int) -> Unit,
    private val onDragFinished: () -> Unit = {}
) {
    var draggingItemKey by mutableStateOf<Any?>(null)
        private set

    var draggingItemIndex by mutableStateOf<Int?>(null)
        private set

    private var draggingItemInitialOffset by mutableIntStateOf(0)
    private var draggingItemDraggedDelta by mutableFloatStateOf(0f)

    private var listTopInRoot: Float = 0f
    private var listHeightPx: Float = 0f
    private var currentPointerRootY: Float? = null
    private var autoScrollJob: Job? = null

    val isDragging: Boolean
        get() = draggingItemKey != null

    fun onListPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val bounds = coordinates.boundsInRoot()
        listTopInRoot = bounds.top
        listHeightPx = bounds.height
    }

    fun isItemDragged(key: Any): Boolean = draggingItemKey == key

    fun itemDisplacement(key: Any): Float {
        if (draggingItemKey != key) return 0f
        val currentItem = findDraggedItemInfo() ?: return 0f
        val targetTop = draggingItemInitialOffset + draggingItemDraggedDelta
        return targetTop - currentItem.offset
    }

    fun onDragStart(key: Any, startRootY: Float) {
        if (itemCountProvider() <= 1) return
        val itemInfo = lazyListState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == key }
            ?: return
        if (itemInfo.index !in 0 until itemCountProvider()) return

        draggingItemKey = key
        draggingItemIndex = itemInfo.index
        draggingItemInitialOffset = itemInfo.offset
        draggingItemDraggedDelta = 0f
        currentPointerRootY = startRootY
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun onDrag(deltaY: Float, pointerRootY: Float) {
        if (draggingItemKey == null) return
        draggingItemDraggedDelta += deltaY
        currentPointerRootY = pointerRootY

        checkForSwap()
        updateAutoScroll()
    }

    fun onDragEnd() {
        val wasDragging = draggingItemKey != null
        autoScrollJob?.cancel()
        autoScrollJob = null
        draggingItemKey = null
        draggingItemIndex = null
        draggingItemInitialOffset = 0
        draggingItemDraggedDelta = 0f
        currentPointerRootY = null
        if (wasDragging) {
            onDragFinished()
        }
    }

    private fun findDraggedItemInfo(): LazyListItemInfo? {
        val key = draggingItemKey ?: return null
        return lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    }

    private fun checkForSwap() {
        val expectedIndex = draggingItemIndex ?: return
        val currentItem = findDraggedItemInfo() ?: return
        // Wait for LazyColumn layout pass to reflect the previous swap before swapping again
        if (currentItem.index != expectedIndex) return

        val itemCount = itemCountProvider()
        val targetTop = draggingItemInitialOffset + draggingItemDraggedDelta
        val visibleBounds = lazyListState.layoutInfo.visibleItemsInfo.map {
            ReorderableItemBounds(index = it.index, offset = it.offset, size = it.size)
        }

        val swapTarget = findRoutineReorderSwapTarget(
            currentIndex = expectedIndex,
            draggedTop = targetTop,
            draggedSize = currentItem.size,
            visibleItems = visibleBounds,
            itemCount = itemCount
        ) ?: return

        val firstVisibleIndex = lazyListState.firstVisibleItemIndex
        val firstVisibleOffset = lazyListState.firstVisibleItemScrollOffset

        onMove(expectedIndex, swapTarget)
        draggingItemIndex = swapTarget
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        // Prevent LazyColumn from scrolling to chase the moved firstVisibleItemKey
        if (expectedIndex == firstVisibleIndex || swapTarget == firstVisibleIndex) {
            lazyListState.requestScrollToItem(firstVisibleIndex, firstVisibleOffset)
        }
    }

    private fun calculateAutoScrollSpeed(): Float {
        val pointerRootY = currentPointerRootY ?: return 0f
        if (listHeightPx <= 0f || edgeThresholdPx <= 0f) return 0f
        val pointerInList = pointerRootY - listTopInRoot

        return when {
            pointerInList < edgeThresholdPx && lazyListState.canScrollBackward -> {
                val fraction = ((edgeThresholdPx - pointerInList) / edgeThresholdPx).coerceIn(0f, 1f)
                -maxAutoScrollPx * fraction
            }
            pointerInList > listHeightPx - edgeThresholdPx && lazyListState.canScrollForward -> {
                val fraction = ((pointerInList - (listHeightPx - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0f, 1f)
                maxAutoScrollPx * fraction
            }
            else -> 0f
        }
    }

    private fun updateAutoScroll() {
        val speed = calculateAutoScrollSpeed()
        if (speed == 0f) {
            autoScrollJob?.cancel()
            autoScrollJob = null
            return
        }
        if (autoScrollJob?.isActive == true) return

        autoScrollJob = scope.launch {
            while (isActive && draggingItemKey != null) {
                val step = calculateAutoScrollSpeed()
                if (step == 0f) break
                val consumed = lazyListState.scrollBy(step)
                if (consumed == 0f) break
                checkForSwap()
                delay(16.milliseconds)
            }
        }
    }
}

internal fun Modifier.routineExerciseDragHandle(
    key: Any,
    enabled: Boolean,
    dragDropState: RoutineExerciseDragDropState
): Modifier = composed {
    if (!enabled) return@composed this
    var handleCoordinates by remember(key) { mutableStateOf<LayoutCoordinates?>(null) }

    this
        .onGloballyPositioned { handleCoordinates = it }
        .pointerInput(key, dragDropState) {
            var lastRootY = 0f
            detectVerticalDragGestures(
                onDragStart = { startOffset ->
                    val coords = handleCoordinates
                    if (coords != null && coords.isAttached) {
                        lastRootY = coords.localToRoot(startOffset).y
                        dragDropState.onDragStart(key, lastRootY)
                    }
                },
                onVerticalDrag = { change, _ ->
                    val coords = handleCoordinates
                    if (coords != null && coords.isAttached) {
                        val currentRootY = coords.localToRoot(change.position).y
                        val deltaY = currentRootY - lastRootY
                        lastRootY = currentRootY
                        change.consume()
                        dragDropState.onDrag(deltaY, currentRootY)
                    }
                },
                onDragEnd = { dragDropState.onDragEnd() },
                onDragCancel = { dragDropState.onDragEnd() }
            )
        }
}

internal fun Modifier.routineExerciseLongPressDrag(
    key: Any,
    enabled: Boolean,
    dragDropState: RoutineExerciseDragDropState
): Modifier = composed {
    if (!enabled) return@composed this
    var itemCoordinates by remember(key) { mutableStateOf<LayoutCoordinates?>(null) }

    this
        .onGloballyPositioned { itemCoordinates = it }
        .pointerInput(key, dragDropState) {
            var lastRootY = 0f
            detectDragGesturesAfterLongPress(
                onDragStart = { startOffset ->
                    val coords = itemCoordinates
                    if (coords != null && coords.isAttached) {
                        lastRootY = coords.localToRoot(startOffset).y
                        dragDropState.onDragStart(key, lastRootY)
                    }
                },
                onDrag = { change, _ ->
                    val coords = itemCoordinates
                    if (coords != null && coords.isAttached) {
                        val currentRootY = coords.localToRoot(change.position).y
                        val deltaY = currentRootY - lastRootY
                        lastRootY = currentRootY
                        change.consume()
                        dragDropState.onDrag(deltaY, currentRootY)
                    }
                },
                onDragEnd = { dragDropState.onDragEnd() },
                onDragCancel = { dragDropState.onDragEnd() }
            )
        }
}
