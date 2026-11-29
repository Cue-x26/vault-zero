package com.flame26.vaultzero.feature.fields

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * State manager for drag-and-drop reordering within a Jetpack Compose [LazyColumn].
 * Handles touch gestures, live item swapping with hysteresis, visual offset compensation,
 * smooth auto-scrolling, and settle spring animation on drop.
 */
class DragDropState(
    val lazyListState: LazyListState,
    private val scope: CoroutineScope,
    private val onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    private val onDragFinished: () -> Unit,
    private val onSwapOccurred: (() -> Unit)? = null
) {
    var draggingItemKey by mutableStateOf<Any?>(null)
        private set

    var draggingItemIndex by mutableStateOf<Int?>(null)
        private set

    var draggedDistance by mutableFloatStateOf(0f)
        private set

    var isSettling by mutableStateOf(false)
        private set

    val isDragging: Boolean
        get() = draggingItemKey != null && !isSettling

    val isDraggingOrSettling: Boolean
        get() = draggingItemKey != null

    private var autoScrollJob: Job? = null
    private var lastSwapTimestamp = 0L

    fun onDragStart(key: Any, initialIndex: Int) {
        if (isSettling) return
        draggingItemKey = key
        draggingItemIndex = initialIndex
        draggedDistance = 0f
        lastSwapTimestamp = 0L

        startAutoScrollLoop()
    }

    fun onDrag(dragAmount: Float) {
        if (!isDragging) return
        draggedDistance += dragAmount

        val targetKey = draggingItemKey ?: return

        val currentItemInfo = lazyListState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == targetKey } ?: return

        val currentIndex = currentItemInfo.index
        draggingItemIndex = currentIndex

        checkAndPerformSwap(currentItemInfo, currentIndex)
    }

    fun onDragEnd() {
        finishDrag()
    }

    fun onDragCancel() {
        finishDrag()
    }

    private fun finishDrag() {
        autoScrollJob?.cancel()
        autoScrollJob = null

        val currentDist = draggedDistance
        val hadDrag = isDragging

        if (!hadDrag && !isSettling) return

        // Persist single write-through once immediately on finger release
        if (hadDrag) {
            onDragFinished()
        }

        if (currentDist != 0f) {
            isSettling = true
            scope.launch {
                val anim = Animatable(currentDist)
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) {
                    draggedDistance = value
                }
                isSettling = false
                draggingItemKey = null
                draggingItemIndex = null
                draggedDistance = 0f
            }
        } else {
            isSettling = false
            draggingItemKey = null
            draggingItemIndex = null
            draggedDistance = 0f
        }
    }

    private fun checkAndPerformSwap(currentItemInfo: LazyListItemInfo, currentIndex: Int) {
        val now = System.currentTimeMillis()
        if (now - lastSwapTimestamp < 100L) return

        val currentItemTop = currentItemInfo.offset + draggedDistance
        val currentItemCenter = currentItemTop + currentItemInfo.size / 2f

        val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
        val hysteresis = 6f

        if (draggedDistance > 0) {
            val nextItem = visibleItems.firstOrNull { it.index == currentIndex + 1 }
            if (nextItem != null) {
                val nextCenter = nextItem.offset + nextItem.size / 2f
                if (currentItemCenter > nextCenter + hysteresis) {
                    val delta = nextItem.offset - currentItemInfo.offset
                    draggedDistance -= delta
                    val targetIndex = currentIndex + 1
                    draggingItemIndex = targetIndex
                    lastSwapTimestamp = now
                    onMoveItem(currentIndex, targetIndex)
                    onSwapOccurred?.invoke()
                }
            }
        } else if (draggedDistance < 0) {
            val prevItem = visibleItems.firstOrNull { it.index == currentIndex - 1 }
            if (prevItem != null) {
                val prevCenter = prevItem.offset + prevItem.size / 2f
                if (currentItemCenter < prevCenter - hysteresis) {
                    val delta = prevItem.offset - currentItemInfo.offset
                    draggedDistance -= delta
                    val targetIndex = currentIndex - 1
                    draggingItemIndex = targetIndex
                    lastSwapTimestamp = now
                    onMoveItem(currentIndex, targetIndex)
                    onSwapOccurred?.invoke()
                }
            }
        }
    }

    private fun startAutoScrollLoop() {
        autoScrollJob?.cancel()
        autoScrollJob = scope.launch {
            val threshold = 120f // px from viewport edge
            val maxScrollSpeed = 10f // px per frame

            while (isActive && isDragging) {
                val layoutInfo = lazyListState.layoutInfo
                val currentKey = draggingItemKey ?: break
                val currentItem = layoutInfo.visibleItemsInfo.firstOrNull { it.key == currentKey }

                if (currentItem != null) {
                    val currentTop = currentItem.offset + draggedDistance
                    val currentBottom = currentTop + currentItem.size
                    val viewportStart = layoutInfo.viewportStartOffset
                    val viewportEnd = layoutInfo.viewportEndOffset

                    var scrollAmount = 0f
                    if (currentTop < viewportStart + threshold && lazyListState.canScrollBackward) {
                        val factor = ((viewportStart + threshold - currentTop) / threshold).coerceIn(0f, 1f)
                        scrollAmount = -maxScrollSpeed * factor
                    } else if (currentBottom > viewportEnd - threshold && lazyListState.canScrollForward) {
                        val factor = ((currentBottom - (viewportEnd - threshold)) / threshold).coerceIn(0f, 1f)
                        scrollAmount = maxScrollSpeed * factor
                    }

                    if (scrollAmount != 0f) {
                        lazyListState.scrollBy(scrollAmount)
                        draggedDistance += scrollAmount

                        val updatedInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == currentKey }
                        if (updatedInfo != null) {
                            val currentIdx = updatedInfo.index
                            draggingItemIndex = currentIdx
                            checkAndPerformSwap(updatedInfo, currentIdx)
                        }
                    }
                }
                delay(16)
            }
        }
    }
}

/**
 * Creates and remembers a [DragDropState] linked to the provided [LazyListState].
 */
@Composable
fun rememberDragDropState(
    lazyListState: LazyListState = rememberLazyListState(),
    onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onDragFinished: () -> Unit,
    onSwapOccurred: (() -> Unit)? = null
): DragDropState {
    val scope = rememberCoroutineScope()
    val currentOnMoveItem by rememberUpdatedState(onMoveItem)
    val currentOnDragFinished by rememberUpdatedState(onDragFinished)
    val currentOnSwapOccurred by rememberUpdatedState(onSwapOccurred)

    return remember(lazyListState, scope) {
        DragDropState(
            lazyListState = lazyListState,
            scope = scope,
            onMoveItem = { from, to -> currentOnMoveItem(from, to) },
            onDragFinished = { currentOnDragFinished() },
            onSwapOccurred = { currentOnSwapOccurred?.invoke() }
        )
    }
}

/**
 * Attaches a vertical drag gesture recognizer to a drag handle composable.
 * Consumes pointer movements to ensure clean separation from parent scrolling.
 */
fun DragDropState.draggableHandle(
    key: Any,
    indexProvider: () -> Int,
    onDragStarted: (() -> Unit)? = null
): Modifier {
    return Modifier.pointerInput(key) {
        detectDragGestures(
            onDragStart = {
                onDragStarted?.invoke()
                onDragStart(key, indexProvider())
            },
            onDrag = { change, dragAmount ->
                change.consume()
                onDrag(dragAmount.y)
            },
            onDragEnd = {
                onDragEnd()
            },
            onDragCancel = {
                onDragCancel()
            }
        )
    }
}

/**
 * Attaches a long-press drag gesture recognizer to an entire card composable.
 * Enables holding a card to initiate reordering with tactile haptic feedback.
 */
fun DragDropState.draggableCard(
    key: Any,
    indexProvider: () -> Int,
    onDragStarted: (() -> Unit)? = null
): Modifier {
    return Modifier.pointerInput(key) {
        detectDragGesturesAfterLongPress(
            onDragStart = {
                onDragStarted?.invoke()
                onDragStart(key, indexProvider())
            },
            onDrag = { change, dragAmount ->
                change.consume()
                onDrag(dragAmount.y)
            },
            onDragEnd = {
                onDragEnd()
            },
            onDragCancel = {
                onDragCancel()
            }
        )
    }
}
