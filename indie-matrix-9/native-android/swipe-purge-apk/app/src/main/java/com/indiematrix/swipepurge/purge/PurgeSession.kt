package com.indiematrix.swipepurge.purge

/**
 * Pure Kotlin state machine for legacy Android 7–10 (API 24–29) media deletion.
 *
 * Drives item-by-item deletion across asynchronous `RecoverableSecurityException`
 * user-consent dialogs so that:
 * - Already-deleted items are tracked without emitting premature battle reports or clearing undo.
 * - Granted consent retries the awaiting item and continues through the remaining queue.
 * - Denied consent moves the awaiting item + all remaining queued items into `skipped` and finishes.
 * - `finalizePurgedItems` is invoked EXACTLY ONCE at `PurgeStep.Finish`.
 */
data class LegacyPurgeSession(
    val queue: List<String> = emptyList(),
    val deleted: Set<String> = emptySet(),
    val awaitingGrantId: String? = null,
    val skipped: Set<String> = emptySet()
) {
    val isActive: Boolean
        get() = queue.isNotEmpty() || awaitingGrantId != null

    fun nextStep(): PurgeStep {
        val waiting = awaitingGrantId
        if (waiting != null) {
            return PurgeStep.RequestGrant(waiting)
        }
        val head = queue.firstOrNull()
        return if (head != null) {
            PurgeStep.DeleteNext(head)
        } else {
            PurgeStep.Finish(deleted = deleted, skipped = skipped)
        }
    }

    fun onDeleted(id: String): LegacyPurgeSession {
        return copy(
            queue = queue.filterNot { it == id },
            deleted = deleted + id,
            awaitingGrantId = if (awaitingGrantId == id) null else awaitingGrantId
        )
    }

    fun onFailed(id: String): LegacyPurgeSession {
        return copy(
            queue = queue.filterNot { it == id },
            skipped = skipped + id,
            awaitingGrantId = if (awaitingGrantId == id) null else awaitingGrantId
        )
    }

    fun onNeedsGrant(id: String): LegacyPurgeSession {
        val remaining = queue.filterNot { it == id }
        // Keep the awaiting item at the front of the queue once consent is granted
        return copy(
            queue = remaining,
            awaitingGrantId = id
        )
    }

    fun onGrantResult(granted: Boolean): LegacyPurgeSession {
        val waiting = awaitingGrantId ?: return this
        return if (granted) {
            copy(
                queue = listOf(waiting) + queue,
                awaitingGrantId = null
            )
        } else {
            copy(
                queue = emptyList(),
                awaitingGrantId = null,
                skipped = skipped + waiting + queue
            )
        }
    }

    companion object {
        fun start(ids: List<String>): LegacyPurgeSession {
            return LegacyPurgeSession(queue = ids.distinct())
        }
    }
}

sealed interface PurgeStep {
    data class DeleteNext(val id: String) : PurgeStep
    data class RequestGrant(val id: String) : PurgeStep
    data class Finish(val deleted: Set<String>, val skipped: Set<String>) : PurgeStep
}
