package com.indiematrix.swipepurge.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.indiematrix.swipepurge.engine.ScreenshotShieldClassifier
import com.indiematrix.swipepurge.model.Int8Embedding
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Entity(tableName = "media_index")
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
    val faceSharpness: Float = -1f,
    val facePosePenalty: Float = 0f,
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
    val isAccidentalClip: Boolean = false,
    val accidentalReason: String = "",
    val videoAnalyzed: Boolean = false,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val embeddingBlob: ByteArray? = null,
    val embeddingVer: Int = 0,
    val status: String,
    val systemTrashedAtMs: Long = 0L,
    val updatedAtMs: Long
)

/**
 * Partial update payload for user decisions and system trash state.
 * Never touches CV/AI analysis columns.
 */
data class MediaStatusPatch(
    val id: String,
    val status: String,
    val systemTrashedAtMs: Long,
    val updatedAtMs: Long
)

/**
 * Partial update payload for CV/AI analysis results.
 * Explicitly excludes `status` and `systemTrashedAtMs` so background workers and
 * incremental analysis can never overwrite user swipe decisions.
 */
data class MediaAnalysisPatch(
    val id: String,
    val dateModifiedSec: Long,
    val sizeBytes: Long,
    val durationMs: Long,
    val dHash: Long,
    val dHashHex: String,
    val sharpnessScore: Float,
    val qualityScore: Float,
    val isBlurry: Boolean,
    val analyzed: Boolean,
    val faceCount: Int,
    val eyesOpenProb: Float,
    val smileProb: Float,
    val faceScore: Float,
    val faceSharpness: Float,
    val facePosePenalty: Float,
    val faceAnalyzed: Boolean,
    val isProtectedDoc: Boolean,
    val protectedReason: String,
    val ocrAnalyzed: Boolean,
    val headHashHex: String,
    val fullHashHex: String,
    val compressedOutputUri: String,
    val compressedSizeBytes: Long,
    val aestheticScore: Float,
    val ocrText: String,
    val isDisposableExpired: Boolean,
    val disposableReason: String,
    val videoHash0: Long,
    val videoHash1: Long,
    val videoHash2: Long,
    val isAccidentalClip: Boolean,
    val accidentalReason: String,
    val videoAnalyzed: Boolean,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val embeddingBlob: ByteArray?,
    val embeddingVer: Int,
    val updatedAtMs: Long
)

@Dao
interface MediaIndexDao {
    @Query("SELECT * FROM media_index WHERE isSandbox = :isSandbox")
    suspend fun getBySandbox(isSandbox: Boolean): List<MediaIndexEntity>

    @Query("SELECT * FROM media_index WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<MediaIndexEntity>

    @Query("SELECT COUNT(*) FROM media_index WHERE isSandbox = 0")
    suspend fun countRealEntries(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entries: List<MediaIndexEntity>)

    @Query("SELECT id FROM media_index WHERE id IN (:ids)")
    suspend fun getExistingIds(ids: List<String>): List<String>

    @Query("UPDATE media_index SET updatedAtMs = :now WHERE id IN (:ids)")
    suspend fun touchUpdatedAt(ids: List<String>, now: Long)

    @Update(entity = MediaIndexEntity::class)
    suspend fun updateStatusPatches(patches: List<MediaStatusPatch>)

    @Update(entity = MediaIndexEntity::class)
    suspend fun updateAnalysisPatches(patches: List<MediaAnalysisPatch>)

    @Query("UPDATE media_index SET status = :status, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAtMs: Long)

    @Query("UPDATE media_index SET status = :status, updatedAtMs = :updatedAtMs WHERE id IN (:ids)")
    suspend fun updateStatuses(ids: List<String>, status: String, updatedAtMs: Long)

    @Query("DELETE FROM media_index WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM media_index WHERE systemTrashedAtMs > 0 AND systemTrashedAtMs < :cutoffMs")
    suspend fun deleteExpiredSystemTrashed(cutoffMs: Long)

    @Query("DELETE FROM media_index WHERE isSandbox = 1")
    suspend fun clearSandbox()

    @Query(
        "SELECT * FROM media_index WHERE isSandbox = 0 AND systemTrashedAtMs = 0 AND (" +
            "(mediaType = 'IMAGE' AND ((embeddingVer >= 0 AND embeddingVer < :currentEmbVer) " +
            "OR (embeddingVer = -1 AND updatedAtMs < :retryFallbackBeforeMs) " +
            "OR (analyzed = 1 AND dHash = 0) OR analyzed = 0)) " +
            "OR (mediaType = 'VIDEO' AND videoAnalyzed = 0)" +
            ") ORDER BY updatedAtMs ASC LIMIT :limit"
    )
    suspend fun getPendingDeepIndex(
        currentEmbVer: Int,
        retryFallbackBeforeMs: Long,
        limit: Int
    ): List<MediaIndexEntity>

    @Query(
        "SELECT COUNT(*) FROM media_index m WHERE m.isSandbox = 0 AND m.status = 'PENDING' " +
            "AND m.systemTrashedAtMs = 0 AND m.fullHashHex != '' AND EXISTS (" +
            "SELECT 1 FROM media_index m2 WHERE m2.isSandbox = 0 AND m2.systemTrashedAtMs = 0 " +
            "AND m2.fullHashHex = m.fullHashHex AND m2.sizeBytes = m.sizeBytes AND m2.id < m.id)"
    )
    suspend fun countPendingDuplicateCopies(): Int

    @Query(
        "SELECT COALESCE(SUM(m.sizeBytes), 0) FROM media_index m WHERE m.isSandbox = 0 AND m.status = 'PENDING' " +
            "AND m.systemTrashedAtMs = 0 AND m.fullHashHex != '' AND EXISTS (" +
            "SELECT 1 FROM media_index m2 WHERE m2.isSandbox = 0 AND m2.systemTrashedAtMs = 0 " +
            "AND m2.fullHashHex = m.fullHashHex AND m2.sizeBytes = m.sizeBytes AND m2.id < m.id)"
    )
    suspend fun sumPendingDuplicateBytes(): Long

    @Query(
        "SELECT COUNT(*) FROM media_index WHERE isSandbox = 0 AND systemTrashedAtMs BETWEEN :fromMs AND :toMs"
    )
    suspend fun countSystemTrashExpiring(fromMs: Long, toMs: Long): Int
}

@Database(
    entities = [MediaIndexEntity::class],
    version = 5,
    exportSchema = true
)
abstract class MediaIndexDatabase : RoomDatabase() {
    abstract fun mediaIndexDao(): MediaIndexDao

    companion object {
        @Volatile
        private var INSTANCE: MediaIndexDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_index ADD COLUMN faceCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN eyesOpenProb REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN smileProb REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN faceScore REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN faceAnalyzed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN isProtectedDoc INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN protectedReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_index ADD COLUMN ocrAnalyzed INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_index ADD COLUMN headHashHex TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_index ADD COLUMN fullHashHex TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_index ADD COLUMN compressedOutputUri TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_index ADD COLUMN compressedSizeBytes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_media_size_head ON media_index(sizeBytes, headHashHex)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_index ADD COLUMN aestheticScore REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN ocrText TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_index ADD COLUMN isDisposableExpired INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN disposableReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_index ADD COLUMN videoHash0 INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN videoHash1 INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN videoHash2 INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN isAccidentalClip INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN accidentalReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_index ADD COLUMN videoAnalyzed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN embeddingBlob BLOB DEFAULT NULL")
                db.execSQL("ALTER TABLE media_index ADD COLUMN embeddingVer INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_media_emb_ver ON media_index(analyzed, embeddingVer)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_index ADD COLUMN faceSharpness REAL NOT NULL DEFAULT -1.0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN facePosePenalty REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE media_index ADD COLUMN systemTrashedAtMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): MediaIndexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MediaIndexDatabase::class.java,
                    "swipepurge_media_index.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class MediaIndexRepository(context: Context) {
    private val db = MediaIndexDatabase.getInstance(context)
    private val dao: MediaIndexDao = db.mediaIndexDao()

    companion object {
        private const val SYSTEM_TRASH_RETENTION_MS = 35L * 86_400_000L
        private const val SQL_CHUNK_SIZE = 400
    }

    /**
     * Strictly non-destructive merge:
     * - Queries ONLY the requested item IDs in chunks (never loads the entire table).
     * - NEVER deletes rows missing from `rawItems`, so background partial scans
     *   (OnThisDay, DeepIndex, Android 14 PARTIAL access) never wipe decisions or embeddings.
     * - Seeds newly discovered real items via INSERT OR IGNORE so DeepIndex sees them immediately.
     * - Auto-restores items that reappeared from Android's 30-day system trash with cached features intact.
     */
    suspend fun mergeWithCache(
        rawItems: List<PhotoItem>,
        isSandbox: Boolean
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        if (rawItems.isEmpty()) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val cachedList = rawItems
            .map { it.id }
            .chunked(SQL_CHUNK_SIZE)
            .flatMap { chunk -> dao.getByIds(chunk) }
        val cachedMap = cachedList.associateBy { it.id }

        val newlyDiscovered = ArrayList<MediaIndexEntity>()
        val restoredFromSystemTrash = ArrayList<MediaStatusPatch>()

        val merged = rawItems.map { item ->
            val outcome = MergePolicy.mergeCached(
                item = item,
                cached = cachedMap[item.id],
                isSandbox = isSandbox,
                nowMs = now,
                toEntity = { src, ts -> src.toEntity(ts) }
            )
            outcome.newEntity?.let { newlyDiscovered.add(it) }
            outcome.restorePatch?.let { restoredFromSystemTrash.add(it) }
            outcome.item
        }

        if (newlyDiscovered.isNotEmpty() || restoredFromSystemTrash.isNotEmpty()) {
            db.withTransaction {
                if (newlyDiscovered.isNotEmpty()) {
                    newlyDiscovered.chunked(SQL_CHUNK_SIZE).forEach { chunk ->
                        dao.insertIgnoreAll(chunk)
                    }
                }
                if (restoredFromSystemTrash.isNotEmpty()) {
                    restoredFromSystemTrash.chunked(SQL_CHUNK_SIZE).forEach { chunk ->
                        dao.updateStatusPatches(chunk)
                    }
                }
            }
        }
        merged
    }

    suspend fun countRealEntries(): Int = withContext(Dispatchers.IO) {
        dao.countRealEntries()
    }

    suspend fun countPendingDuplicateCopies(): Int = withContext(Dispatchers.IO) {
        dao.countPendingDuplicateCopies()
    }

    suspend fun sumPendingDuplicateBytes(): Long = withContext(Dispatchers.IO) {
        dao.sumPendingDuplicateBytes()
    }

    suspend fun countSystemTrashExpiring(fromMs: Long, toMs: Long): Int = withContext(Dispatchers.IO) {
        dao.countSystemTrashExpiring(fromMs, toMs)
    }

    /**
     * Persists ONLY analysis columns (never overwrites `status` or `systemTrashedAtMs`).
     */
    suspend fun persistAnalysis(items: List<PhotoItem>) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val entities = items.map { it.toEntity(now) }
        val patches = entities.map { it.toAnalysisPatch(now) }
        val allIds = entities.map { it.id }
        db.withTransaction {
            val existing = allIds
                .chunked(SQL_CHUNK_SIZE)
                .flatMap { chunk -> dao.getExistingIds(chunk) }
                .toSet()
            entities.filter { it.id !in existing }
                .chunked(SQL_CHUNK_SIZE)
                .forEach { chunk -> dao.insertIgnoreAll(chunk) }
            patches.chunked(SQL_CHUNK_SIZE).forEach { chunk -> dao.updateAnalysisPatches(chunk) }
        }
    }

    /**
     * Persists ONLY analysis columns from background worker entities (never touches `status`).
     */
    suspend fun persistAnalysisEntities(entities: List<MediaIndexEntity>) = withContext(Dispatchers.IO) {
        if (entities.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val patches = entities.map { it.toAnalysisPatch(now) }
        db.withTransaction {
            patches.chunked(SQL_CHUNK_SIZE).forEach { chunk -> dao.updateAnalysisPatches(chunk) }
        }
    }

    /**
     * Persists ONLY user status decision (never overwrites CV/AI analysis columns).
     */
    suspend fun persistDecision(item: PhotoItem, status: PhotoStatus) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val entity = item.copy(status = status, systemTrashedAtMs = 0L).toEntity(now)
        val patch = MediaStatusPatch(
            id = item.id,
            status = status.name,
            systemTrashedAtMs = 0L,
            updatedAtMs = now
        )
        db.withTransaction {
            if (dao.getExistingIds(listOf(item.id)).isEmpty()) {
                dao.insertIgnoreAll(listOf(entity))
            }
            dao.updateStatusPatches(listOf(patch))
        }
    }

    suspend fun persistBatchDecisions(items: List<PhotoItem>, status: PhotoStatus) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val entities = items.map { it.copy(status = status, systemTrashedAtMs = 0L).toEntity(now) }
        val patches = items.map {
            MediaStatusPatch(
                id = it.id,
                status = status.name,
                systemTrashedAtMs = 0L,
                updatedAtMs = now
            )
        }
        val allIds = entities.map { it.id }
        db.withTransaction {
            val existing = allIds
                .chunked(SQL_CHUNK_SIZE)
                .flatMap { chunk -> dao.getExistingIds(chunk) }
                .toSet()
            entities.filter { it.id !in existing }
                .chunked(SQL_CHUNK_SIZE)
                .forEach { chunk -> dao.insertIgnoreAll(chunk) }
            patches.chunked(SQL_CHUNK_SIZE).forEach { chunk -> dao.updateStatusPatches(chunk) }
        }
    }

    /**
     * Marks items moved to Android 11+ 30-day system trash while retaining Room feature caches
     * so restoring from the system gallery avoids recomputing hashes, OCR, and embeddings.
     */
    suspend fun markMovedToSystemTrash(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val patches = ids.map { id ->
            MediaStatusPatch(
                id = id,
                status = PhotoStatus.TRASHED.name,
                systemTrashedAtMs = now,
                updatedAtMs = now
            )
        }
        db.withTransaction {
            patches.chunked(SQL_CHUNK_SIZE).forEach { chunk ->
                dao.updateStatusPatches(chunk)
            }
            dao.deleteExpiredSystemTrashed(now - SYSTEM_TRASH_RETENTION_MS)
        }
    }

    suspend fun removePurged(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        db.withTransaction {
            ids.toList().chunked(SQL_CHUNK_SIZE).forEach { chunk ->
                dao.deleteByIds(chunk)
            }
        }
    }

    suspend fun resetSandbox() = withContext(Dispatchers.IO) {
        dao.clearSandbox()
    }

    suspend fun getPendingDeepIndex(
        currentEmbVer: Int,
        retryFallbackBeforeMs: Long = System.currentTimeMillis() - 7L * 86_400_000L,
        limit: Int = 28
    ): List<MediaIndexEntity> = withContext(Dispatchers.IO) {
        dao.getPendingDeepIndex(currentEmbVer, retryFallbackBeforeMs, limit)
    }

    suspend fun touchUpdatedAt(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        db.withTransaction {
            ids.toList().chunked(SQL_CHUNK_SIZE).forEach { chunk ->
                dao.touchUpdatedAt(chunk, now)
            }
        }
    }

    private fun PhotoItem.toEntity(nowMs: Long): MediaIndexEntity {
        val safeOcr = ScreenshotShieldClassifier.sanitizeOcrForPersistence(ocrText, isProtectedDoc)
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
            faceSharpness = faceSharpness,
            facePosePenalty = facePosePenalty,
            faceAnalyzed = faceAnalyzed,
            isProtectedDoc = isProtectedDoc,
            protectedReason = protectedReason,
            ocrAnalyzed = ocrAnalyzed,
            headHashHex = headHashHex,
            fullHashHex = fullHashHex,
            compressedOutputUri = compressedOutputUri,
            compressedSizeBytes = compressedSizeBytes,
            aestheticScore = aestheticScore,
            ocrText = safeOcr,
            isDisposableExpired = isDisposableExpired,
            disposableReason = disposableReason,
            videoHash0 = videoHash0,
            videoHash1 = videoHash1,
            videoHash2 = videoHash2,
            isAccidentalClip = isAccidentalClip,
            accidentalReason = accidentalReason,
            videoAnalyzed = videoAnalyzed,
            embeddingBlob = embeddingInt8?.bytes,
            embeddingVer = embeddingVer,
            status = status.name,
            systemTrashedAtMs = systemTrashedAtMs,
            updatedAtMs = nowMs
        )
    }

    private fun MediaIndexEntity.toAnalysisPatch(nowMs: Long): MediaAnalysisPatch {
        val safeOcr = ScreenshotShieldClassifier.sanitizeOcrForPersistence(ocrText, isProtectedDoc)
        return MediaAnalysisPatch(
            id = id,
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
            faceSharpness = faceSharpness,
            facePosePenalty = facePosePenalty,
            faceAnalyzed = faceAnalyzed,
            isProtectedDoc = isProtectedDoc,
            protectedReason = protectedReason,
            ocrAnalyzed = ocrAnalyzed,
            headHashHex = headHashHex,
            fullHashHex = fullHashHex,
            compressedOutputUri = compressedOutputUri,
            compressedSizeBytes = compressedSizeBytes,
            aestheticScore = aestheticScore,
            ocrText = safeOcr,
            isDisposableExpired = isDisposableExpired,
            disposableReason = disposableReason,
            videoHash0 = videoHash0,
            videoHash1 = videoHash1,
            videoHash2 = videoHash2,
            isAccidentalClip = isAccidentalClip,
            accidentalReason = accidentalReason,
            videoAnalyzed = videoAnalyzed,
            embeddingBlob = embeddingBlob,
            embeddingVer = embeddingVer,
            updatedAtMs = nowMs
        )
    }
}
