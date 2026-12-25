package com.indiematrix.swipepurge.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.indiematrix.swipepurge.model.PurgeBattleReport
import com.indiematrix.swipepurge.model.PurgeMode
import com.indiematrix.swipepurge.model.StorageFormatter
import java.io.File
import java.io.FileOutputStream

/**
 * 纯数字隐私战报分享卡渲染器（v3.4.0）：
 * - 1080×1350 暗色渐变卡片，只绘制汇总数字与承诺文案，绝不包含任何照片缩略图或文件名
 * - 写入 `cacheDir/share/` 并经 `FileProvider` + `ACTION_SEND` 走系统分享，保持零联网权限
 */
object ShareCardRenderer {

    fun renderBattleCard(
        report: PurgeBattleReport,
        width: Int = 1080,
        height: Int = 1350
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val wf = width.toFloat()
        val hf = height.toFloat()

        // Background darkroom neutral charcoal -> deep safelight gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, wf, hf,
                intArrayOf(
                    Color.rgb(26, 26, 26),
                    Color.rgb(18, 18, 18),
                    Color.rgb(20, 29, 24)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, wf, hf, bgPaint)

        // Subtle outer warm paper frame
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(95, 216, 207, 192)
        }
        canvas.drawRoundRect(RectF(42f, 42f, wf - 42f, hf - 42f), 48f, 48f, framePaint)

        // Brand badge
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 16, 185, 129)
        }
        val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.rgb(16, 185, 129)
        }
        val badgeRect = RectF(wf * 0.22f, 118f, wf * 0.78f, 184f)
        canvas.drawRoundRect(badgeRect, 33f, 33f, badgePaint)
        canvas.drawRoundRect(badgeRect, 33f, 33f, badgeStroke)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            color = Color.rgb(167, 243, 208)
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("滑滑清相册 · 离线清理战报", wf / 2f, 162f, textPaint)

        // Headline
        textPaint.apply {
            color = Color.WHITE
            textSize = 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val modeLabel = if (report.isSystemPhysicalPurge && report.purgeMode == PurgeMode.SAFE_TRASH_30D) {
            "本次移入 30 天回收站"
        } else {
            "本次成功释放空间"
        }
        canvas.drawText(modeLabel, wf / 2f, 310f, textPaint)

        // Big Hero card
        val heroRect = RectF(84f, 388f, wf - 84f, 756f)
        val heroFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(185, 22, 16, 44)
        }
        val heroBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(180, 16, 185, 129)
        }
        canvas.drawRoundRect(heroRect, 40f, 40f, heroFill)
        canvas.drawRoundRect(heroRect, 40f, 40f, heroBorder)

        val sizeText = "+${StorageFormatter.formatSize(report.freedBytes)}"
        textPaint.apply {
            color = Color.rgb(16, 212, 148)
            textSize = 132f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(sizeText, wf / 2f, 576f, textPaint)

        val mins4k = StorageFormatter.estimate4KVideoMinutes(report.freedBytes)
        textPaint.apply {
            color = Color.rgb(56, 214, 240)
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("折合约 $mins4k 分钟 4K 高清视频", wf / 2f, 678f, textPaint)

        // 3 stat boxes
        val stats = listOf(
            "本次清理" to "${report.purgedCount} 项",
            "累计审阅" to "${report.reviewedCount} 项",
            "累计腾出" to StorageFormatter.formatSize(report.cumulativeFreedBytes)
        )
        val gap = 22f
        val boxW = (wf - 168f - gap * 2f) / 3f
        val boxTop = 812f
        val boxBottom = 990f
        val statBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 32, 32, 32)
        }
        val statBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(120, 110, 104, 96)
        }
        stats.forEachIndexed { idx, (lbl, valText) ->
            val left = 84f + idx * (boxW + gap)
            val rect = RectF(left, boxTop, left + boxW, boxBottom)
            canvas.drawRoundRect(rect, 28f, 28f, statBg)
            canvas.drawRoundRect(rect, 28f, 28f, statBorder)

            textPaint.apply {
                color = Color.WHITE
                textSize = 40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(valText, rect.centerX(), boxTop + 86f, textPaint)

            textPaint.apply {
                color = Color.rgb(168, 178, 205)
                textSize = 28f
                typeface = Typeface.DEFAULT
            }
            canvas.drawText(lbl, rect.centerX(), boxTop + 140f, textPaint)
        }

        // Timestamp
        textPaint.apply {
            color = Color.rgb(148, 163, 184)
            textSize = 28f
            typeface = Typeface.DEFAULT
        }
        canvas.drawText(report.timestampLabel, wf / 2f, 1086f, textPaint)

        // Privacy pledge footer
        val footerLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 2f
            color = Color.argb(70, 148, 163, 184)
        }
        canvas.drawLine(140f, 1152f, wf - 140f, 1152f, footerLine)

        textPaint.apply {
            color = Color.rgb(226, 232, 240)
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("100% 本机离线 · 不上传任何照片 · 滑滑清相册", wf / 2f, 1218f, textPaint)

        textPaint.apply {
            color = Color.rgb(148, 163, 184)
            textSize = 25f
            typeface = Typeface.DEFAULT
        }
        canvas.drawText("本卡片仅含汇总数字，无任何照片内容或文件名", wf / 2f, 1268f, textPaint)

        return bmp
    }

    fun renderBattleCardFile(context: Context, report: PurgeBattleReport): File? {
        return runCatching {
            val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
            // Prune prior generated cards so repeated shares do not bloat cacheDir
            shareDir.listFiles { file ->
                file.isFile && file.name.startsWith("battle_") && file.name.endsWith(".png")
            }?.forEach { old -> runCatching { old.delete() } }

            val bitmap = renderBattleCard(report)
            val outFile = File(shareDir, "battle_${System.currentTimeMillis()}.png")
            try {
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            } finally {
                bitmap.recycle()
            }
            outFile
        }.getOrNull()
    }

    fun launchShareIntent(context: Context, outFile: File, report: PurgeBattleReport): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val shareText = "我刚用「滑滑清相册」清出了 ${StorageFormatter.formatSize(report.freedBytes)}（折合约 ${StorageFormatter.estimate4KVideoMinutes(report.freedBytes)} 分钟 4K 视频），100% 离线不上传任何照片！"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, shareText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("swipepurge_battle_card", uri)
            }
            val chooser = Intent.createChooser(intent, "分享清理战报（纯数字，不含照片）")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun shareBattleCard(context: Context, report: PurgeBattleReport): File? {
        val outFile = renderBattleCardFile(context, report) ?: return null
        return if (launchShareIntent(context, outFile, report)) outFile else null
    }
}
