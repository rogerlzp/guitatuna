package com.indiematrix.swipepurge

import com.indiematrix.swipepurge.engine.SourceFolderClassifier
import com.indiematrix.swipepurge.model.PhotoItem
import com.indiematrix.swipepurge.model.PhotoStatus
import com.indiematrix.swipepurge.model.SwipeActionType
import com.indiematrix.swipepurge.ui.components.SwipePhysics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsabilityV36Test {

    private fun photo(
        id: String,
        relativePath: String,
        isScreenshot: Boolean = false,
        sizeBytes: Long = 1_000L,
        status: PhotoStatus = PhotoStatus.PENDING
    ) = PhotoItem(
        id = id,
        mediaStoreId = null,
        contentUri = null,
        displayName = "img_$id.jpg",
        yearMonth = "2024-01",
        monthLabel = "2024年01月",
        dateFormatted = "2024-01-01",
        dateTimestampMs = 1_700_000_000_000L,
        sizeBytes = sizeBytes,
        width = 100,
        height = 100,
        relativePath = relativePath,
        isScreenshot = isScreenshot,
        isSandbox = false,
        status = status
    )

    @Test
    fun sourceFolderClassifier_classifiesAllCommonAndroidFolders() {
        assertEquals("WECHAT" to "微信", SourceFolderClassifier.classifySourceFolder("Pictures/WeiXin/", false))
        assertEquals("WECHAT" to "微信", SourceFolderClassifier.classifySourceFolder("MICROMSG/Share/", false))
        assertEquals("SCREEN_REC" to "录屏", SourceFolderClassifier.classifySourceFolder("Movies/ScreenRecord/", false))
        assertEquals("SCREEN_REC" to "录屏", SourceFolderClassifier.classifySourceFolder("视频/录屏/clips/", false))
        assertEquals("SCREENSHOT" to "截屏", SourceFolderClassifier.classifySourceFolder("DCIM/", true))
        assertEquals("SCREENSHOT" to "截屏", SourceFolderClassifier.classifySourceFolder("Pictures/Screenshots/", false))
        assertEquals("SCREENSHOT" to "截屏", SourceFolderClassifier.classifySourceFolder("截图/cache/", false))
        assertEquals("DOWNLOAD" to "下载", SourceFolderClassifier.classifySourceFolder("Download/apk/", false))
        assertEquals("DOWNLOAD" to "下载", SourceFolderClassifier.classifySourceFolder("下载/混合/", false))
        assertEquals("CAMERA" to "相机", SourceFolderClassifier.classifySourceFolder("DCIM/Camera/", false))
        assertEquals("CAMERA" to "相机", SourceFolderClassifier.classifySourceFolder("DCIM/camera/roll/", false))
        assertEquals("OTHER" to "其他", SourceFolderClassifier.classifySourceFolder("Documents/camera_manual/", false))
        assertEquals("OTHER" to "其他", SourceFolderClassifier.classifySourceFolder("Documents/misc/", false))
    }

    @Test
    fun sourceFolderClassifier_groupsPendingOnlySortedByCountDesc() {
        val photos = listOf(
            photo("a", "DCIM/Camera/", status = PhotoStatus.PENDING),
            photo("b", "DCIM/Camera/", status = PhotoStatus.PENDING),
            photo("c", "DCIM/Camera/", status = PhotoStatus.KEPT),
            photo("d", "Download/", sizeBytes = 500L, status = PhotoStatus.PENDING),
            photo("e", "Pictures/WeiXin/", sizeBytes = 9_000L, status = PhotoStatus.PENDING),
            photo("f", "Pictures/WeiXin/", sizeBytes = 8_000L, status = PhotoStatus.PENDING),
        )
        val buckets = SourceFolderClassifier.groupBySourceFolder(photos)
        assertEquals(3, buckets.size)
        assertEquals("WECHAT", buckets[0].key)
        assertEquals(2, buckets[0].count)
        assertEquals(17_000L, buckets[0].totalBytes)
        assertEquals("CAMERA", buckets[1].key)
        assertEquals(2, buckets[1].count)
        assertEquals("DOWNLOAD", buckets[2].key)
        assertEquals(1, buckets[2].count)
    }

    @Test
    fun swipePhysics_commitsOnDisplacementThreshold() {
        val h = 100f
        val v = 105f
        val fling = 900f
        assertEquals(
            SwipeActionType.DELETE_LEFT,
            SwipePhysics.resolveSwipeOutcome(-150f, 10f, 0f, 0f, h, v, fling)
        )
        assertEquals(
            SwipeActionType.KEEP_RIGHT,
            SwipePhysics.resolveSwipeOutcome(150f, 10f, 0f, 0f, h, v, fling)
        )
        assertEquals(
            SwipeActionType.FAVORITE_UP,
            SwipePhysics.resolveSwipeOutcome(10f, -200f, 0f, 0f, h, v, fling)
        )
    }

    @Test
    fun swipePhysics_commitsOnHighVelocityShortFling() {
        val h = 100f
        val v = 105f
        val fling = 900f
        assertEquals(
            SwipeActionType.DELETE_LEFT,
            SwipePhysics.resolveSwipeOutcome(-55f, 0f, -1200f, 0f, h, v, fling)
        )
        assertEquals(
            SwipeActionType.KEEP_RIGHT,
            SwipePhysics.resolveSwipeOutcome(55f, 0f, 1200f, 0f, h, v, fling)
        )
        assertEquals(
            SwipeActionType.FAVORITE_UP,
            SwipePhysics.resolveSwipeOutcome(5f, -50f, 0f, -1200f, h, v, fling)
        )
    }

    @Test
    fun swipePhysics_rejectsMicroFlickAndDiagonalFling() {
        val h = 100f
        val v = 105f
        val fling = 900f
        assertNull(SwipePhysics.resolveSwipeOutcome(-30f, 0f, -1200f, 0f, h, v, fling))
        assertNull(SwipePhysics.resolveSwipeOutcome(-60f, 0f, -1000f, -1200f, h, v, fling))
    }

    @Test
    fun swipePhysics_snapsBackOnSlowShortDrag() {
        val h = 100f
        val v = 105f
        val fling = 900f
        assertNull(SwipePhysics.resolveSwipeOutcome(-40f, 0f, -100f, 0f, h, v, fling))
        assertNull(SwipePhysics.resolveSwipeOutcome(40f, 5f, 50f, 0f, h, v, fling))
        assertNull(
            SwipePhysics.resolveSwipeOutcome(
                80f,
                -60f,
                0f,
                -200f,
                h,
                v,
                fling
            )
        )
    }
}