package com.guitatuna.app.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HomeworkAssignment(
    val songId: String,
    val speed: Double,
    val simplify: Boolean,
    val teacherNote: String
)

object PosterAndHomeworkHelper {

    /**
     * 生成紧凑易传播的琴行老师微信群作业口令码: GT3:<base64>
     */
    fun generateHomeworkCode(
        songId: String,
        songTitle: String,
        speed: Double,
        simplify: Boolean,
        note: String
    ): String {
        val raw = "$songId|${(speed * 100).toInt()}|${if (simplify) 1 else 0}|${note.replace("|", " ")}"
        val encoded = Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "【GuitaTuna练琴作业】曲目：《$songTitle》 口令码👉 GT3:$encoded 👈 复制整段打开App即可领作业！"
    }

    fun parseHomeworkCode(text: String): HomeworkAssignment? {
        val m = Regex("GT3:([A-Za-z0-9+/=_-]+)").find(text.trim()) ?: return null
        return try {
            val decoded = String(Base64.decode(m.groupValues[1], Base64.DEFAULT), Charsets.UTF_8)
            val parts = decoded.split("|", limit = 4)
            if (parts.size < 4) return null
            HomeworkAssignment(
                songId = parts[0],
                speed = (parts[1].toIntOrNull() ?: 100).coerceIn(50, 125) / 100.0,
                simplify = parts[2] == "1",
                teacherNote = parts[3]
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 绘制 1080x1440 高清暗黑霓虹「今日练琴战报海报」并存入手机相册 + 唤起系统微信分享面板
     */
    fun generateAndSharePracticePoster(
        context: Context,
        songTitle: String,
        score: Int,
        accuracy: Int,
        combo: Int,
        diagnosisTip: String,
        completedDays: Int
    ) {
        try {
            val w = 1080
            val h = 1440
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            // 1. 渐变背景
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(0xFF0B1320.toInt(), 0xFF090D16.toInt(), 0xFF06231D.toInt()),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

            // 2. 主卡片边框
            val cardRect = RectF(64f, 88f, w - 64f, h - 88f)
            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF131C2B.toInt()
            }
            canvas.drawRoundRect(cardRect, 48f, 48f, cardPaint)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 4f
                color = 0xFF10B981.toInt()
            }
            canvas.drawRoundRect(cardRect, 48f, 48f, strokePaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF34D399.toInt()
                textSize = 40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("🎸 GuitaTuna · 今日练琴通关战报", 120f, 185f, titlePaint)

            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF94A3B8.toInt()
                textSize = 28f
            }
            canvas.drawText("打卡时间：$dateStr  |  累计闯关：$completedDays / 7 天", 120f, 240f, subPaint)

            // 3. 曲目与评级大徽章
            val songPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF8FAFC.toInt()
                textSize = 58f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val cleanTitle = if (songTitle.length > 14) songTitle.take(14) + "…" else songTitle
            canvas.drawText("《$cleanTitle》", 120f, 360f, songPaint)

            val rank = when {
                accuracy >= 92 -> "SSS"
                accuracy >= 80 -> "S"
                accuracy >= 65 -> "A"
                else -> "B"
            }
            val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFBBF24.toInt()
                textSize = 180f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
            }
            canvas.drawText(rank, 130f, 580f, rankPaint)

            val statPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFE2E8F0.toInt()
                textSize = 42f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("总得分：$score 分", 480f, 470f, statPaint)
            canvas.drawText("准确率：$accuracy%   最高连击：${combo}x", 480f, 545f, statPaint)

            // 4. AI 教练手型诊断框
            val boxRect = RectF(120f, 680f, w - 120f, 920f)
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0F17.toInt() }
            canvas.drawRoundRect(boxRect, 28f, 28f, boxPaint)

            val tipHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF38BDF8.toInt()
                textSize = 34f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("🤖 AI 实时听音教练诊断：", 156f, 750f, tipHeadPaint)

            val tipBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFCBD5E1.toInt()
                textSize = 31f
            }
            val tipClean = diagnosisTip.take(26)
            val tipClean2 = if (diagnosisTip.length > 26) diagnosisTip.substring(26).take(26) else ""
            canvas.drawText(tipClean, 156f, 815f, tipBodyPaint)
            if (tipClean2.isNotEmpty()) {
                canvas.drawText(tipClean2, 156f, 868f, tipBodyPaint)
            }

            // 5. 底部口号
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF10B981.toInt()
                textSize = 32f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("每天练琴 15 分钟 · 用真琴弹出热爱的旋律", 120f, 1180f, footerPaint)
            canvas.drawText("Powered by GuitaTuna Pro Audio DSP Engine", 120f, 1240f, subPaint)

            // 写入系统 MediaStore 相册
            val filename = "GuitaTuna_Report_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GuitaTuna")
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                Toast.makeText(context, "🏅 战报海报已保存至系统相册！", Toast.LENGTH_SHORT).show()
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "分享练琴战报到微信/朋友圈"))
            }
        } catch (e: Throwable) {
            Toast.makeText(context, "战报生成提示: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
