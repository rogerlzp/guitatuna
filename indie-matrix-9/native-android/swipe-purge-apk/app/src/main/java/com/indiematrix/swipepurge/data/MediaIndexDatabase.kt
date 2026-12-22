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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    val updatedAtMs: Long
)

@Dao
interface MediaIndexDao {
    @Query("SELECT * FROM media_index WHERE isSandbox = :isSandbox")
    suspend fun getBySandbox(isSandbox: Boolean): List<MediaIndexEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<MediaIndexEntity>)

    @Query("UPDATE media_index SET status = :status, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAtMs: Long)

    @Query("UPDATE media_index SET status = :status, updatedAtMs = :updatedAtMs WHERE id IN (:ids)")
    suspend fun updateStatuses(ids: List<String>, status: String, updatedAtMs: Long)

    @Query("DELETE FROM media_index WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM media_index WHERE isSandbox = 1")
    suspend fun clearSandbox()

    @Query(
        "SELECT * FROM media_index WHERE isSandbox = 0 AND " +
            "(embeddingVer <= 0 OR (mediaType = 'VIDEO' AND videoAnalyzed = 0)) " +
            "ORDER BY updatedAtMs ASC LIMIT :limit"
    )
    suspend fun getPendingDeepIndex(limit: Int): List<MediaIndexEntity>
}

@Database(
    entities = [MediaIndexEntity::class],
    version = 4,
    exportSchema = false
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

        fun getInstance(context: Context): MediaIndexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MediaIndexDatabase::class.java,
                    "swipepurge_media_index.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class MediaIndexRepository(context: Context) {
    private val dao: MediaIndexDao = MediaIndexDatabase.getInstance(context).mediaIndexDao()

    suspend fun mergeWithCache(
        rawItems: List<PhotoItem>,
        isSandbox: Boolean
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        val cachedList = dao.getBySandbox(isSandbox)
        val cachedMap = cachedList.associateBy { it.id }
        val activeIds = rawItems.map { it.id }.toHashSet()

        if (!isSandbox && cachedList.isNotEmpty()) {
            val staleIds = cachedList.mapNotNull { entry ->
                if (!activeIds.contains(entry.id)) entry.id else null
            }
            staleIds.chunked(400).forEach { chunk ->
                dao.deleteByIds(chunk)
            }
        }

        rawItems.map { item ->
            val cached = cachedMap[item.id] ?: return@map item
            val restoredStatus = runCatching { PhotoStatus.valueOf(cached.status) }
                .getOrDefault(PhotoStatus.PENDING)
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
                        ocrAnalyzed = cached.ocrAnalyzed,
                        headHashHex = cached.headHashHex,
                        fullHashHex = cached.fullHashHex,
                        compressedOutputUri = cached.compressedOutputUri,
                        compressedSizeBytes = cached.compressedSizeBytes,
                        aestheticScore = cached.aestheticScore,
                        videoHash0 = cached.videoHash0,
                        videoHash1 = cached.videoHash1,
                        videoHash2 = cached.videoHash2,
                        isAccidentalClip = cached.isAccidentalClip,
                        accidentalReason = cached.accidentalReason,
                        videoAnalyzed = cached.videoAnalyzed,
                        embeddingInt8 = cached.embeddingBlob?.let { Int8Embedding(it) },
                        embeddingVer = cached.embeddingVer,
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
                        videoHash0 = cached.videoHash0,
                        videoHash1 = cached.videoHash1,
                        videoHash2 = cached.videoHash2,
                        isAccidentalClip = cached.isAccidentalClip,
                        accidentalReason = cached.accidentalReason,
                        videoAnalyzed = cached.videoAnalyzed,
                        embeddingInt8 = cached.embeddingBlob?.let { Int8Embedding(it) },
                        embeddingVer = cached.embeddingVer,
                        status = restoredStatus
                    )
                }
                else -> {
                    item.copy(status = restoredStatus)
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

    suspend fun removePurged(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ids.toList().chunked(400).forEach { chunk ->
            dao.deleteByIds(chunk)
        }
    }

    suspend fun resetSandbox() = withContext(Dispatchers.IO) {
        dao.clearSandbox()
    }

    suspend fun getPendingDeepIndex(limit: Int = 64): List<MediaIndexEntity> = withContext(Dispatchers.IO) {
        dao.getPendingDeepIndex(limit)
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
            isAccidentalClip = isAccidentalClip,
            accidentalReason = accidentalReason,
            videoAnalyzed = videoAnalyzed,
            embeddingBlob = embeddingInt8?.bytes,
            embeddingVer = embeddingVer,
            status = status.name,
            updatedAtMs = nowMs
        )
    }
}
