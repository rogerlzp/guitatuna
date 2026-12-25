package com.indiematrix.swipepurge

import android.app.Application
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PurgeBattleReport
import com.indiematrix.swipepurge.model.SwipeHistoryRecord
import com.indiematrix.swipepurge.purge.LegacyPurgeSession

/**
 * Minimal session ViewModel holding gallery list, undo history, battle report,
 * and process-death-resilient pending purge IDs via `SavedStateHandle`.
 * Keeps Compose screens thin without introducing multi-module MVI or new dependencies.
 */
class SwipePurgeSessionViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    val photosState: MutableState<List<PhotoItem>> = mutableStateOf(emptyList())
    val historyStack = mutableStateListOf<List<SwipeHistoryRecord>>()
    val battleReportState: MutableState<PurgeBattleReport?> = mutableStateOf(null)

    var pendingDeletePhotoIds: ArrayList<String>
        get() = ArrayList(savedStateHandle.get<ArrayList<String>>(KEY_PENDING_DELETE_IDS) ?: arrayListOf())
        set(value) {
            savedStateHandle[KEY_PENDING_DELETE_IDS] = ArrayList(value)
        }

    var pendingPurgeBytes: Long
        get() = savedStateHandle.get<Long>(KEY_PENDING_PURGE_BYTES) ?: 0L
        set(value) {
            savedStateHandle[KEY_PENDING_PURGE_BYTES] = value
        }

    fun readLegacySession(): LegacyPurgeSession = LegacyPurgeSession(
        queue = savedStateHandle.get<ArrayList<String>>(KEY_LEGACY_QUEUE)?.toList().orEmpty(),
        deleted = savedStateHandle.get<ArrayList<String>>(KEY_LEGACY_DELETED)?.toSet().orEmpty(),
        awaitingGrantId = savedStateHandle.get<String?>(KEY_LEGACY_AWAITING),
        skipped = savedStateHandle.get<ArrayList<String>>(KEY_LEGACY_SKIPPED)?.toSet().orEmpty()
    )

    fun saveLegacySession(session: LegacyPurgeSession) {
        savedStateHandle[KEY_LEGACY_QUEUE] = ArrayList(session.queue)
        savedStateHandle[KEY_LEGACY_DELETED] = ArrayList(session.deleted)
        savedStateHandle[KEY_LEGACY_SKIPPED] = ArrayList(session.skipped)
        savedStateHandle[KEY_LEGACY_AWAITING] = session.awaitingGrantId
    }

    fun clearLegacySession() {
        savedStateHandle[KEY_LEGACY_QUEUE] = ArrayList<String>()
        savedStateHandle[KEY_LEGACY_DELETED] = ArrayList<String>()
        savedStateHandle[KEY_LEGACY_SKIPPED] = ArrayList<String>()
        savedStateHandle[KEY_LEGACY_AWAITING] = null
    }

    companion object {
        private const val KEY_PENDING_DELETE_IDS = "pending_delete_photo_ids"
        private const val KEY_PENDING_PURGE_BYTES = "pending_purge_bytes"
        private const val KEY_LEGACY_QUEUE = "legacy_queue_ids"
        private const val KEY_LEGACY_DELETED = "legacy_deleted_ids"
        private const val KEY_LEGACY_SKIPPED = "legacy_skipped_ids"
        private const val KEY_LEGACY_AWAITING = "legacy_awaiting_grant_id"
    }
}
