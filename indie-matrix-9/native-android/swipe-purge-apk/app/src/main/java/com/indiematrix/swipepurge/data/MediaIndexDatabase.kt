package com.indiematrix.swipepurge.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.indiematrix.swipepurge.model.Int8Embedding
import com.indiematrix.swipepurge.model.OcrShieldState
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Entity(
    tableName = "media_index",
    indices = [
        Index(name = "idx_media_size_head", value = ["sizeBytes", "headHashHex"]),
        Index(name = "idx_media_emb_ver", value = ["analyzed", "embeddingVer"]),
        Index(
            name = "idx_media_deep_queue",
            value = ["isSandbox", "mediaType", "deepIndexStatus", "deepIndexRetryAfterMs"]
        )
    ]
)
data class MediaIndexEntity(
    @PrimaryKey val id: String,
    val mediaStoreId: Long?,
    val mediaType: String,
    val isSandbox: Boolean,
    val dateModifiedSec: Long,
    val sizeBytes: Long,
    val durationMs: Long,
    val dHash: Long,
    val dHashHex: String,
    val sharpnessScore: Float,
    val qualityScore: Float,
    val isBlurry: Boolean,
    val analyzed: Boolean,
    val faceCount: Int = 0,
    val eyesOpenProb: Float = -1f,
    val smileProb: Float = -1f,
    val faceScore: Float = 0f,
    val faceAnalyzed: Boolean = false,
    val isProtectedDoc: Boolean = false,
    val protectedReason: String = "",
    val ocrAnalyzed: Boolean = false,
    val headHashHex: String = "",
    val fullHashHex: String = "",
    val compressedOutputUri: String = "",
    val compressedSizeBytes: Long = 0L,
    // Wave A + B (Room v4)
    val aestheticScore: Float = -1f,
    val ocrText: String = "",
    val isDisposableExpired: Boolean = false,
    val disposableReason: String = "",
    val videoHash0: Long = 0L,
    val videoHash1: Long = 0L,
    val videoHash2: Long = 0L,
    val validFrameMask: Int = 0,
    val videoFrameError: String = "",
    val isAccidentalClip: Boolean = false,
    val accidentalReason: String = "",
    val videoAnalyzed: Boolean = false,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val embeddingBlob: ByteArray? = null,
    val embeddingVer: Int = 0,
    // SP-04: Resumable deep index queue state & SP-03 diagnostics (Room v5)
    val deepIndexStatus: String = "PENDING",
    val deepIndexFailCount: Int = 0,
    val deepIndexRetryAfterMs: Long = 0L,
    val lastModelFailure: String = "",
    // SP-07: 3-state OCR shield & manual user lock (Room v6)
    val ocrShieldState: String = "UNKNOWN_UNCERTAIN",
    val userProtectionOverride: Int = 0,
    val status: String,
    val updatedAtMs: Long
)

@Entity(tableName = "deep_index_cursor")
data class DeepIndexCursorEntity(
    @PrimaryKey val mediaType: String, // "IMAGE" or "VIDEO"
    val permissionScope: String = "NONE", // "FULL", "PARTIAL", "NONE"
    val scanGeneration: Int = 1,
    val cursorDateAddedSec: Long = Long.MAX_VALUE,
    val cursorMediaId: Long = Long.MAX_VALUE,
    val passCompleted: Boolean = false,
    val highWaterDateAddedSec: Long = 0L,
    val highWaterMediaId: Long = 0L,
    val deltaInProgress: Boolean = false,
    val deltaCursorDateAddedSec: Long = Long.MAX_VALUE,
    val deltaCursorMediaId: Long = Long.MAX_VALUE,
    val deltaTargetHighWaterDateAddedSec: Long = 0L,
    val deltaTargetHighWaterMediaId: Long = 0L,
    val lastFullPassCompletedAtMs: Long = 0L,
    val scannedInCurrentPass: Int = 0,
    val lastScanAtMs: Long = 0L
)

@Entity(
    tableName = "purge_audit_log",
    indices = [
        Index(name = "idx_audit_created_at", value = ["createdAtMs"]),
        Index(name = "idx_audit_correlation", value = ["correlationId"])
    ]
)
data class PurgeAuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val correlationId: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val actionType: String, // SAFE_TRASH_30D, PERMANENT_DELETE, MOTION_PHOTO_STILL_EXPORT, SANDBOX_SIMULATION
    val status: String,     // REQUESTED, CONFIRMED_TRASHED, CONFIRMED_DELETED, EXPORTED_ORIGINAL_KEPT, CANCELLED, FAILED
    val requestedCount: Int,
    val confirmedCount: Int,
    val requestedBytes: Long,
    val confirmedTrashedBytes: Long,
    val sourceSummary: String, // Non-PII bucket counts only, e.g. "微信保存:3, 系统截屏:2"
    val note: String = ""
)

object PurgeAuditExporter {
    /**
     * Local non-PII JSON report export via system ShareSheet (zero file paths or personal data).
     * Clearly states that SAFE_TRASH_30D bytes are moved to system trash, not reclaimed until emptied.
     */
    fun formatLocalReportJson(logs: List<PurgeAuditLogEntity>): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"schema\": \"swipepurge.purge_audit.v1\",\n")
        sb.append("  \"disclaimer\": \"SAFE_TRASH_30D 的 confirmedTrashedBytes 表示已移入系统 30 天回收站的体积，清空系统回收站后才会实际释放磁盘空间。本记录仅含目录分类计数，不含文件名或路径。\",\n")
        sb.append("  \"entries\": [\n")
        logs.forEachIndexed { idx, e ->
            sb.append("    {\n")
            sb.append("      \"correlationId\": \"${esc(e.correlationId)}\",\n")
            sb.append("      \"createdAtMs\": ${e.createdAtMs},\n")
            sb.append("      \"actionType\": \"${esc(e.actionType)}\",\n")
            sb.append("      \"status\": \"${esc(e.status)}\",\n")
            sb.append("      \"requestedCount\": ${e.requestedCount},\n")
            sb.append("      \"confirmedCount\": ${e.confirmedCount},\n")
            sb.append("      \"requestedBytes\": ${e.requestedBytes},\n")
            sb.append("      \"confirmedTrashedBytes\": ${e.confirmedTrashedBytes},\n")
            sb.append("      \"sourceSummary\": \"${esc(e.sourceSummary)}\",\n")
            sb.append("      \"note\": \"${esc(e.note)}\"\n")
            sb.append("    }")
            if (idx < logs.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append("  ]\n")
        sb.append("}")
        return sb.toString()
    }

    private fun esc(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", " ")
        .replace("\r", " ")
}

/**
 * SP-06 Single source of truth for all Room migration SQL statements.
 * Tested directly in real SQLite (v1->v8, v4->v8, v6->v8, v7->v8) against exported 8.json schema & indices.
 */
object MediaIndexMigrations {
    val MIGRATION_1_2_SQL = listOf(
        "ALTER TABLE media_index ADD COLUMN faceCount INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN eyesOpenProb REAL NOT NULL DEFAULT -1.0",
        "ALTER TABLE media_index ADD COLUMN smileProb REAL NOT NULL DEFAULT -1.0",
        "ALTER TABLE media_index ADD COLUMN faceScore REAL NOT NULL DEFAULT 0.0",
        "ALTER TABLE media_index ADD COLUMN faceAnalyzed INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN isProtectedDoc INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN protectedReason TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN ocrAnalyzed INTEGER NOT NULL DEFAULT 0"
    )

    val MIGRATION_2_3_SQL = listOf(
        "ALTER TABLE media_index ADD COLUMN headHashHex TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN fullHashHex TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN compressedOutputUri TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN compressedSizeBytes INTEGER NOT NULL DEFAULT 0",
        "CREATE INDEX IF NOT EXISTS idx_media_size_head ON media_index(sizeBytes, headHashHex)"
    )

    val MIGRATION_3_4_SQL = listOf(
        "ALTER TABLE media_index ADD COLUMN aestheticScore REAL NOT NULL DEFAULT -1.0",
        "ALTER TABLE media_index ADD COLUMN ocrText TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN isDisposableExpired INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN disposableReason TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN videoHash0 INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN videoHash1 INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN videoHash2 INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN isAccidentalClip INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN accidentalReason TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN videoAnalyzed INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN embeddingBlob BLOB DEFAULT NULL",
        "ALTER TABLE media_index ADD COLUMN embeddingVer INTEGER NOT NULL DEFAULT 0",
        "CREATE INDEX IF NOT EXISTS idx_media_emb_ver ON media_index(analyzed, embeddingVer)"
    )

    val MIGRATION_4_5_SQL = listOf(
        "ALTER TABLE media_index ADD COLUMN validFrameMask INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN videoFrameError TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE media_index ADD COLUMN deepIndexStatus TEXT NOT NULL DEFAULT 'PENDING'",
        "ALTER TABLE media_index ADD COLUMN deepIndexFailCount INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN deepIndexRetryAfterMs INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE media_index ADD COLUMN lastModelFailure TEXT NOT NULL DEFAULT ''",
        "UPDATE media_index SET embeddingVer = 0, embeddingBlob = NULL, deepIndexStatus = 'PENDING' WHERE embeddingVer = 1",
        "UPDATE media_index SET videoAnalyzed = 0, validFrameMask = 0, deepIndexStatus = 'PENDING' WHERE mediaType = 'VIDEO' AND videoAnalyzed = 1 AND videoHash0 = 0 AND videoHash1 = 0 AND videoHash2 = 0",
        "UPDATE media_index SET validFrameMask = 7, deepIndexStatus = 'DONE' WHERE mediaType = 'VIDEO' AND videoAnalyzed = 1 AND (videoHash0 != 0 OR videoHash1 != 0 OR videoHash2 != 0)",
        "CREATE INDEX IF NOT EXISTS idx_media_deep_queue ON media_index(isSandbox, mediaType, deepIndexStatus, deepIndexRetryAfterMs)"
    )

    val MIGRATION_5_6_SQL = listOf(
        "ALTER TABLE media_index ADD COLUMN ocrShieldState TEXT NOT NULL DEFAULT 'UNKNOWN_UNCERTAIN'",
        "ALTER TABLE media_index ADD COLUMN userProtectionOverride INTEGER NOT NULL DEFAULT 0",
        "UPDATE media_index SET ocrShieldState = 'PROTECTED' WHERE isProtectedDoc = 1",
        "UPDATE media_index SET ocrShieldState = 'DISPOSABLE_EXPIRED' WHERE isProtectedDoc = 0 AND isDisposableExpired = 1",
        "CREATE TABLE IF NOT EXISTS deep_index_cursor (mediaType TEXT NOT NULL, cursorDateAddedSec INTEGER NOT NULL, cursorMediaId INTEGER NOT NULL, passCompleted INTEGER NOT NULL, scannedInCurrentPass INTEGER NOT NULL, lastScanAtMs INTEGER NOT NULL, PRIMARY KEY(mediaType))"
    )

    val MIGRATION_6_7_SQL = listOf(
        "ALTER TABLE deep_index_cursor ADD COLUMN permissionScope TEXT NOT NULL DEFAULT 'NONE'",
        "ALTER TABLE deep_index_cursor ADD COLUMN scanGeneration INTEGER NOT NULL DEFAULT 1",
        "ALTER TABLE deep_index_cursor ADD COLUMN highWaterDateAddedSec INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE deep_index_cursor ADD COLUMN highWaterMediaId INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE deep_index_cursor ADD COLUMN deltaInProgress INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE deep_index_cursor ADD COLUMN deltaCursorDateAddedSec INTEGER NOT NULL DEFAULT 9223372036854775807",
        "ALTER TABLE deep_index_cursor ADD COLUMN deltaCursorMediaId INTEGER NOT NULL DEFAULT 9223372036854775807",
        "ALTER TABLE deep_index_cursor ADD COLUMN deltaTargetHighWaterDateAddedSec INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE deep_index_cursor ADD COLUMN deltaTargetHighWaterMediaId INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE deep_index_cursor ADD COLUMN lastFullPassCompletedAtMs INTEGER NOT NULL DEFAULT 0",
        "UPDATE deep_index_cursor SET passCompleted = 0, cursorDateAddedSec = 9223372036854775807, cursorMediaId = 9223372036854775807 WHERE permissionScope = 'NONE'",
        "CREATE INDEX IF NOT EXISTS idx_media_size_head ON media_index(sizeBytes, headHashHex)",
        "CREATE INDEX IF NOT EXISTS idx_media_emb_ver ON media_index(analyzed, embeddingVer)",
        "CREATE INDEX IF NOT EXISTS idx_media_deep_queue ON media_index(isSandbox, mediaType, deepIndexStatus, deepIndexRetryAfterMs)"
    )

    val MIGRATION_7_8_SQL = listOf(
        "CREATE TABLE IF NOT EXISTS purge_audit_log (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, correlationId TEXT NOT NULL, createdAtMs INTEGER NOT NULL, updatedAtMs INTEGER NOT NULL, actionType TEXT NOT NULL, status TEXT NOT NULL, requestedCount INTEGER NOT NULL, confirmedCount INTEGER NOT NULL, requestedBytes INTEGER NOT NULL, confirmedTrashedBytes INTEGER NOT NULL, sourceSummary TEXT NOT NULL, note TEXT NOT NULL)",
        "CREATE INDEX IF NOT EXISTS idx_audit_created_at ON purge_audit_log(createdAtMs)",
        "CREATE INDEX IF NOT EXISTS idx_audit_correlation ON purge_audit_log(correlationId)"
    )

    /**
     * SP-04 P1 Pure-Kotlin stale pruning guard:
     * Only allow deleting missing Room rows when the caller holds full permission for that media type,
     * the scan was NOT truncated (`!hasMore`), and the query completed without error (`!queryFailed`).
     */
    fun shouldPruneCollection(
        isFullPermission: Boolean,
        hasMore: Boolean,
        queryFailed: Boolean
    ): Boolean = isFullPermission && !hasMore && !queryFailed
}

@Dao
interface MediaIndexDao {
    @Query("SELECT * FROM media_index WHERE isSandbox = :isSandbox")
    suspend fun getBySandbox(isSandbox: Boolean): List<MediaIndexEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<MediaIndexEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entries: List<MediaIndexEntity>)

    @Query("UPDATE media_index SET status = :status, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAtMs: Long)

    @Query("UPDATE media_index SET userProtectionOverride = :overrideVal, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateUserProtectionOverride(id: String, overrideVal: Int, updatedAtMs: Long)

    @Query("DELETE FROM media_index WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM media_index WHERE isSandbox = 1")
    suspend fun clearSandbox()

    @Query(
        "SELECT * FROM media_index WHERE isSandbox = 0 AND mediaType = 'IMAGE' AND " +
            "deepIndexStatus != 'SKIPPED' AND deepIndexStatus != 'FAILED' AND " +
            "deepIndexFailCount < :maxFails AND deepIndexRetryAfterMs <= :nowMs AND " +
            "embeddingVer != :targetEmbVer AND embeddingVer != -1 " +
            "ORDER BY deepIndexRetryAfterMs ASC, updatedAtMs ASC, id ASC LIMIT :limit"
    )
    suspend fun getPendingDeepImages(
        nowMs: Long,
        maxFails: Int,
        targetEmbVer: Int,
        limit: Int
    ): List<MediaIndexEntity>

    @Query(
        "SELECT * FROM media_index WHERE isSandbox = 0 AND mediaType = 'VIDEO' AND " +
            "deepIndexStatus != 'SKIPPED' AND deepIndexStatus != 'FAILED' AND " +
            "deepIndexFailCount < :maxFails AND deepIndexRetryAfterMs <= :nowMs AND " +
            "videoAnalyzed = 0 " +
            "ORDER BY deepIndexRetryAfterMs ASC, updatedAtMs ASC, id ASC LIMIT :limit"
    )
    suspend fun getPendingDeepVideos(
        nowMs: Long,
        maxFails: Int,
        limit: Int
    ): List<MediaIndexEntity>

    @Query(
        "SELECT COUNT(*) FROM media_index WHERE isSandbox = 0 AND " +
            "deepIndexStatus != 'SKIPPED' AND deepIndexStatus != 'FAILED' AND " +
            "deepIndexFailCount < :maxFails AND deepIndexRetryAfterMs <= :nowMs AND (" +
            "(mediaType = 'IMAGE' AND embeddingVer != :targetEmbVer AND embeddingVer != -1) OR " +
            "(mediaType = 'VIDEO' AND videoAnalyzed = 0)" +
            ")"
    )
    suspend fun countRemainingReadyWork(
        nowMs: Long,
        maxFails: Int,
        targetEmbVer: Int
    ): Int

    @Query("SELECT COUNT(*) FROM media_index WHERE isSandbox = 0 AND deepIndexStatus = :status")
    suspend fun countDeepByStatus(status: String): Int

    @Query(
        "SELECT COUNT(*) FROM media_index WHERE isSandbox = 0 AND deepIndexStatus = 'PENDING' AND " +
            "deepIndexFailCount > 0 AND deepIndexFailCount < :maxFails AND deepIndexRetryAfterMs > :nowMs"
    )
    suspend fun countPendingBackoff(nowMs: Long, maxFails: Int): Int

    @Query(
        "SELECT MIN(deepIndexRetryAfterMs) FROM media_index WHERE isSandbox = 0 AND deepIndexStatus = 'PENDING' AND " +
            "deepIndexFailCount > 0 AND deepIndexFailCount < :maxFails AND deepIndexRetryAfterMs > :nowMs"
    )
    suspend fun earliestBackoffRetryAfterMs(nowMs: Long, maxFails: Int): Long?

    @Query("SELECT * FROM deep_index_cursor WHERE mediaType = :mediaType LIMIT 1")
    suspend fun getCursor(mediaType: String): DeepIndexCursorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCursor(cursor: DeepIndexCursorEntity)

    @Query("DELETE FROM deep_index_cursor")
    suspend fun clearCursors()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(entry: PurgeAuditLogEntity): Long

    @Query(
        "UPDATE purge_audit_log SET status = :status, confirmedCount = :confirmedCount, " +
            "confirmedTrashedBytes = :confirmedTrashedBytes, updatedAtMs = :updatedAtMs, note = :note " +
            "WHERE correlationId = :correlationId"
    )
    suspend fun updateAuditLogByCorrelation(
        correlationId: String,
        status: String,
        confirmedCount: Int,
        confirmedTrashedBytes: Long,
        updatedAtMs: Long,
        note: String
    )

    @Query("SELECT * FROM purge_audit_log ORDER BY createdAtMs DESC, id DESC LIMIT :limit")
    suspend fun getRecentAuditLogs(limit: Int = 100): List<PurgeAuditLogEntity>

    @Query("DELETE FROM purge_audit_log")
    suspend fun clearAuditLogs()
}

data class DeepIndexStats(
    val readyCount: Int,
    val backoffCount: Int,
    val earliestRetryAfterMs: Long?,
    val doneCount: Int,
    val failedCount: Int,
    val skippedCount: Int
)

@Database(
    entities = [MediaIndexEntity::class, DeepIndexCursorEntity::class, PurgeAuditLogEntity::class],
    version = 8,
    exportSchema = true
)
abstract class MediaIndexDatabase : RoomDatabase() {
    abstract fun mediaIndexDao(): MediaIndexDao

    companion object {
        @Volatile
        private var INSTANCE: MediaIndexDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MediaIndexMigrations.MIGRATION_1_2_SQL.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MediaIndexMigrations.MIGRATION_2_3_SQL.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MediaIndexMigrations.MIGRATION_3_4_SQL.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MediaIndexMigrations.MIGRATION_4_5_SQL.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MediaIndexMigrations.MIGRATION_5_6_SQL.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MediaIndexMigrations.MIGRATION_6_7_SQL.forEach { db.execSQL(it) }
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MediaIndexMigrations.MIGRATION_7_8_SQL.forEach { db.execSQL(it) }
            }
        }

        /**
         * SP-06: NO unconditional fallbackToDestructiveMigration(). All schema changes must carry
         * explicit lossless migrations so user KEEP/FAVORITE/TRASHED/manual-lock decisions survive.
         */
        fun getInstance(context: Context): MediaIndexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MediaIndexDatabase::class.java,
                    "swipepurge_media_index.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class MediaIndexRepository(context: Context) {
    private val db: MediaIndexDatabase = MediaIndexDatabase.getInstance(context)
    private val dao: MediaIndexDao = db.mediaIndexDao()

    /**
     * SP-04 P1 Safe Cache Merge:
     * Stale pruning defaults to FALSE for both images and videos. Only callers proving full permission,
     * un-truncated scan, and zero query errors may opt into pruning that specific media type.
     */
    suspend fun mergeWithCache(
        rawItems: List<PhotoItem>,
        isSandbox: Boolean,
        allowPruneImages: Boolean = false,
        allowPruneVideos: Boolean = false
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        val cachedList = dao.getBySandbox(isSandbox)
        val cachedMap = cachedList.associateBy { it.id }

        if (!isSandbox && cachedList.isNotEmpty() && (allowPruneImages || allowPruneVideos)) {
            val activeIds = rawItems.map { it.id }.toHashSet()
            val staleIds = cachedList.mapNotNull { entry ->
                val canPruneType = (entry.mediaType == "IMAGE" && allowPruneImages) ||
                    (entry.mediaType == "VIDEO" && allowPruneVideos)
                if (canPruneType && !activeIds.contains(entry.id)) entry.id else null
            }
            staleIds.chunked(400).forEach { chunk ->
                dao.deleteByIds(chunk)
            }
        }

        rawItems.map { item ->
            val cached = cachedMap[item.id] ?: return@map item
            val restoredStatus = runCatching { PhotoStatus.valueOf(cached.status) }
                .getOrDefault(PhotoStatus.PENDING)
            val restoredOcrState = runCatching { OcrShieldState.valueOf(cached.ocrShieldState) }
                .getOrDefault(OcrShieldState.UNKNOWN_UNCERTAIN)
            val unchangedMeta = cached.dateModifiedSec == item.dateModifiedSec &&
                cached.sizeBytes == item.sizeBytes
            val unchangedAnalyzed = unchangedMeta && cached.analyzed

            when {
                unchangedAnalyzed -> {
                    item.copy(
                        dHash = cached.dHash,
                        dHashHex = cached.dHashHex,
                        sharpnessScore = cached.sharpnessScore,
                        qualityScore = cached.qualityScore,
                        isBlurry = cached.isBlurry,
                        analyzed = true,
                        faceCount = cached.faceCount,
                        eyesOpenProb = cached.eyesOpenProb,
                        smileProb = cached.smileProb,
                        faceScore = cached.faceScore,
                        faceAnalyzed = cached.faceAnalyzed,
                        isProtectedDoc = cached.isProtectedDoc,
                        protectedReason = cached.protectedReason,
                        ocrText = cached.ocrText,
                        isDisposableExpired = cached.isDisposableExpired,
                        disposableReason = cached.disposableReason,
                        ocrShieldState = restoredOcrState,
                        userProtectionOverride = cached.userProtectionOverride,
                        ocrAnalyzed = cached.ocrAnalyzed,
                        headHashHex = cached.headHashHex,
                        fullHashHex = cached.fullHashHex,
                        compressedOutputUri = cached.compressedOutputUri,
                        compressedSizeBytes = cached.compressedSizeBytes,
                        aestheticScore = cached.aestheticScore,
                        videoHash0 = cached.videoHash0,
                        videoHash1 = cached.videoHash1,
                        videoHash2 = cached.videoHash2,
                        validFrameMask = cached.validFrameMask,
                        videoFrameError = cached.videoFrameError,
                        isAccidentalClip = cached.isAccidentalClip,
                        accidentalReason = cached.accidentalReason,
                        videoAnalyzed = cached.videoAnalyzed,
                        embeddingInt8 = cached.embeddingBlob?.let { Int8Embedding(it) },
                        embeddingVer = cached.embeddingVer,
                        deepIndexStatus = cached.deepIndexStatus,
                        deepIndexFailCount = cached.deepIndexFailCount,
                        deepIndexRetryAfterMs = cached.deepIndexRetryAfterMs,
                        lastModelFailure = cached.lastModelFailure,
                        status = restoredStatus
                    )
                }
                unchangedMeta -> {
                    item.copy(
                        headHashHex = cached.headHashHex,
                        fullHashHex = cached.fullHashHex,
                        compressedOutputUri = cached.compressedOutputUri,
                        compressedSizeBytes = cached.compressedSizeBytes,
                        aestheticScore = cached.aestheticScore,
                        ocrText = cached.ocrText,
                        isDisposableExpired = cached.isDisposableExpired,
                        disposableReason = cached.disposableReason,
                        ocrShieldState = restoredOcrState,
                        userProtectionOverride = cached.userProtectionOverride,
                        videoHash0 = cached.videoHash0,
                        videoHash1 = cached.videoHash1,
                        videoHash2 = cached.videoHash2,
                        validFrameMask = cached.validFrameMask,
                        videoFrameError = cached.videoFrameError,
                        isAccidentalClip = cached.isAccidentalClip,
                        accidentalReason = cached.accidentalReason,
                        videoAnalyzed = cached.videoAnalyzed,
                        embeddingInt8 = cached.embeddingBlob?.let { Int8Embedding(it) },
                        embeddingVer = cached.embeddingVer,
                        deepIndexStatus = cached.deepIndexStatus,
                        deepIndexFailCount = cached.deepIndexFailCount,
                        deepIndexRetryAfterMs = cached.deepIndexRetryAfterMs,
                        lastModelFailure = cached.lastModelFailure,
                        status = restoredStatus
                    )
                }
                else -> {
                    // Metadata changed: invalidate derived features so they re-run, but preserve user decisions & manual lock!
                    item.copy(
                        status = restoredStatus,
                        userProtectionOverride = cached.userProtectionOverride
                    )
                }
            }
        }
    }

    suspend fun persistAnalysis(items: List<PhotoItem>) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        items.map { it.toEntity(now) }
            .chunked(400)
            .forEach { chunk ->
                dao.upsertAll(chunk)
            }
    }

    suspend fun persistDecision(item: PhotoItem, status: PhotoStatus) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.upsertAll(listOf(item.copy(status = status).toEntity(now)))
    }

    suspend fun persistBatchDecisions(items: List<PhotoItem>, status: PhotoStatus) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        items.map { it.copy(status = status).toEntity(now) }
            .chunked(400)
            .forEach { chunk ->
                dao.upsertAll(chunk)
            }
    }

    suspend fun updateUserProtection(item: PhotoItem, overrideValue: Int) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.upsertAll(listOf(item.copy(userProtectionOverride = overrideValue).toEntity(now)))
    }

    suspend fun removePurged(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.toList().chunked(400).forEach { chunk ->
            dao.deleteByIds(chunk)
        }
    }

    suspend fun resetSandbox() = withContext(Dispatchers.IO) {
        dao.clearSandbox()
    }

    suspend fun getCursor(mediaType: String): DeepIndexCursorEntity = withContext(Dispatchers.IO) {
        dao.getCursor(mediaType) ?: DeepIndexCursorEntity(mediaType = mediaType)
    }

    suspend fun upsertCursor(cursor: DeepIndexCursorEntity) = withContext(Dispatchers.IO) {
        dao.upsertCursor(cursor)
    }

    suspend fun resetCursors() = withContext(Dispatchers.IO) {
        dao.clearCursors()
    }

    suspend fun recordAuditRequested(entry: PurgeAuditLogEntity) = withContext(Dispatchers.IO) {
        dao.insertAuditLog(entry)
    }

    suspend fun finalizeAuditLog(
        correlationId: String,
        status: String,
        confirmedCount: Int,
        confirmedTrashedBytes: Long,
        note: String = ""
    ) = withContext(Dispatchers.IO) {
        dao.updateAuditLogByCorrelation(
            correlationId = correlationId,
            status = status,
            confirmedCount = confirmedCount,
            confirmedTrashedBytes = confirmedTrashedBytes,
            updatedAtMs = System.currentTimeMillis(),
            note = note
        )
    }

    suspend fun getRecentAuditLogs(limit: Int = 100): List<PurgeAuditLogEntity> = withContext(Dispatchers.IO) {
        dao.getRecentAuditLogs(limit)
    }

    suspend fun clearAuditLogs() = withContext(Dispatchers.IO) {
        dao.clearAuditLogs()
    }

    /**
     * SP-04 R-01/R-02 Atomic page commit: inserts new stubs (IGNORE keeps existing user decisions
     * and analysis untouched) and advances the keyset cursor inside a single Room transaction so a
     * crash can never advance the cursor past unpersisted items.
     */
    suspend fun commitScannedPage(
        items: List<PhotoItem>,
        nextCursor: DeepIndexCursorEntity
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            if (items.isNotEmpty()) {
                items.map { it.toEntity(now) }
                    .chunked(400)
                    .forEach { chunk -> dao.insertIgnoreAll(chunk) }
            }
            dao.upsertCursor(nextCursor)
        }
    }

    suspend fun getPendingDeepImages(
        nowMs: Long,
        maxFails: Int,
        targetEmbVer: Int,
        limit: Int
    ): List<MediaIndexEntity> = withContext(Dispatchers.IO) {
        dao.getPendingDeepImages(nowMs, maxFails, targetEmbVer, limit)
    }

    suspend fun getPendingDeepVideos(
        nowMs: Long,
        maxFails: Int,
        limit: Int
    ): List<MediaIndexEntity> = withContext(Dispatchers.IO) {
        dao.getPendingDeepVideos(nowMs, maxFails, limit)
    }

    suspend fun getDeepIndexStats(
        nowMs: Long,
        maxFails: Int,
        targetEmbVer: Int
    ): DeepIndexStats = withContext(Dispatchers.IO) {
        DeepIndexStats(
            readyCount = dao.countRemainingReadyWork(nowMs, maxFails, targetEmbVer),
            backoffCount = dao.countPendingBackoff(nowMs, maxFails),
            earliestRetryAfterMs = dao.earliestBackoffRetryAfterMs(nowMs, maxFails),
            doneCount = dao.countDeepByStatus("DONE"),
            failedCount = dao.countDeepByStatus("FAILED"),
            skippedCount = dao.countDeepByStatus("SKIPPED")
        )
    }

    suspend fun registerNewInventoryStubs(items: List<PhotoItem>) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val existingIds = dao.getBySandbox(isSandbox = false).map { it.id }.toHashSet()
        val now = System.currentTimeMillis()
        val newItems = items.filter { !existingIds.contains(it.id) }
        newItems.map { it.toEntity(now) }
            .chunked(400)
            .forEach { chunk -> dao.upsertAll(chunk) }
    }

    private fun PhotoItem.toEntity(nowMs: Long): MediaIndexEntity {
        return MediaIndexEntity(
            id = id,
            mediaStoreId = mediaStoreId,
            mediaType = mediaType.name,
            isSandbox = isSandbox,
            dateModifiedSec = dateModifiedSec,
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            dHash = dHash,
            dHashHex = dHashHex,
            sharpnessScore = sharpnessScore,
            qualityScore = qualityScore,
            isBlurry = isBlurry,
            analyzed = analyzed,
            faceCount = faceCount,
            eyesOpenProb = eyesOpenProb,
            smileProb = smileProb,
            faceScore = faceScore,
            faceAnalyzed = faceAnalyzed,
            isProtectedDoc = isProtectedDoc,
            protectedReason = protectedReason,
            ocrAnalyzed = ocrAnalyzed,
            headHashHex = headHashHex,
            fullHashHex = fullHashHex,
            compressedOutputUri = compressedOutputUri,
            compressedSizeBytes = compressedSizeBytes,
            aestheticScore = aestheticScore,
            ocrText = ocrText.take(4096),
            isDisposableExpired = isDisposableExpired,
            disposableReason = disposableReason,
            videoHash0 = videoHash0,
            videoHash1 = videoHash1,
            videoHash2 = videoHash2,
            validFrameMask = validFrameMask,
            videoFrameError = videoFrameError,
            isAccidentalClip = isAccidentalClip,
            accidentalReason = accidentalReason,
            videoAnalyzed = videoAnalyzed,
            embeddingBlob = embeddingInt8?.bytes,
            embeddingVer = embeddingVer,
            deepIndexStatus = deepIndexStatus,
            deepIndexFailCount = deepIndexFailCount,
            deepIndexRetryAfterMs = deepIndexRetryAfterMs,
            lastModelFailure = lastModelFailure.take(200),
            ocrShieldState = ocrShieldState.name,
            userProtectionOverride = userProtectionOverride,
            status = status.name,
            updatedAtMs = nowMs
        )
    }
}
