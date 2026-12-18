package com.massbim.massvoid.domain.swiper

import com.massbim.massvoid.domain.WhitelistMatcher

/**
 * Mesin transisi state murni untuk Swipe Declutter ("Swiper")
 * yang mendukung Undo bertumpuk, filter sumber, dan sinkronisasi Whitelist.
 */
object SwipeDeclutterEngine {

    fun createSession(
        volumeLabel: String,
        items: List<SwipeDeckItem>,
    ): SwipeDeclutterSessionState {
        return SwipeDeclutterSessionState(
            volumeLabel = volumeLabel,
            allItems = items,
        )
    }

    fun applyDecision(
        state: SwipeDeclutterSessionState,
        decision: SwipeDecision,
    ): SwipeDeclutterSessionState {
        val activeItem = state.currentItem ?: return state
        val nextHistory = state.historyStack + SwipeDecisionRecord(item = activeItem, decision = decision)
        val nextTrashed = when (decision) {
            SwipeDecision.TRASH -> state.trashedQueueIds + activeItem.id
            else -> state.trashedQueueIds - activeItem.id
        }
        val nextKept = when (decision) {
            SwipeDecision.KEEP -> state.keptIds + activeItem.id
            else -> state.keptIds - activeItem.id
        }
        val nextSkipped = when (decision) {
            SwipeDecision.SKIP -> state.skippedIds + activeItem.id
            else -> state.skippedIds - activeItem.id
        }

        return state.copy(
            currentIndex = state.currentIndex + 1,
            historyStack = nextHistory,
            trashedQueueIds = nextTrashed,
            keptIds = nextKept,
            skippedIds = nextSkipped,
        )
    }

    fun undoLastDecision(state: SwipeDeclutterSessionState): SwipeDeclutterSessionState {
        val lastRecord = state.historyStack.lastOrNull() ?: return state
        val remainingHistory = state.historyStack.dropLast(1)
        val itemId = lastRecord.item.id

        return state.copy(
            currentIndex = (state.currentIndex - 1).coerceAtLeast(0),
            historyStack = remainingHistory,
            trashedQueueIds = state.trashedQueueIds - itemId,
            keptIds = state.keptIds - itemId,
            skippedIds = state.skippedIds - itemId,
        )
    }

    fun resetSessionDecisions(state: SwipeDeclutterSessionState): SwipeDeclutterSessionState {
        return state.copy(
            currentIndex = 0,
            historyStack = emptyList(),
            trashedQueueIds = emptySet(),
            keptIds = emptySet(),
            skippedIds = emptySet(),
        )
    }

    fun updateFilter(
        state: SwipeDeclutterSessionState,
        filter: SwipeSourceFilter,
    ): SwipeDeclutterSessionState {
        return state.copy(activeFilter = filter)
    }

    fun updateSortOrder(
        state: SwipeDeclutterSessionState,
        sortOrder: SwipeDeckSortOrder,
    ): SwipeDeclutterSessionState {
        return state.copy(sortOrder = sortOrder)
    }

    fun excludeProtectedFolder(
        state: SwipeDeclutterSessionState,
        protectedCanonicalPath: String,
    ): SwipeDeclutterSessionState {
        val normalizedSet = setOf(WhitelistMatcher.normalizePath(protectedCanonicalPath))
        val remaining = state.allItems.filterNot { item ->
            WhitelistMatcher.isWhitelisted(item.canonicalPath, normalizedSet)
        }
        val remainingIds = remaining.map { it.id }.toSet()
        return state.copy(
            allItems = remaining,
            historyStack = state.historyStack.filter { it.item.id in remainingIds },
            trashedQueueIds = state.trashedQueueIds.intersect(remainingIds),
            keptIds = state.keptIds.intersect(remainingIds),
            skippedIds = state.skippedIds.intersect(remainingIds),
        )
    }

    fun pruneMissingOrProcessedItems(
        state: SwipeDeclutterSessionState,
        existingIdsPredicate: (SwipeDeckItem) -> Boolean,
    ): SwipeDeclutterSessionState {
        val remaining = state.allItems.filter(existingIdsPredicate)
        val remainingIds = remaining.map { it.id }.toSet()
        return state.copy(
            allItems = remaining,
            historyStack = state.historyStack.filter { it.item.id in remainingIds },
            trashedQueueIds = state.trashedQueueIds.intersect(remainingIds),
            keptIds = state.keptIds.intersect(remainingIds),
            skippedIds = state.skippedIds.intersect(remainingIds),
        )
    }
}
