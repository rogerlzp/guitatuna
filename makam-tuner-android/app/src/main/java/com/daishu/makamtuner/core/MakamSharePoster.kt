package com.daishu.makamtuner.core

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
import android.widget.Toast
import com.daishu.makamtuner.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates a 9:16 vertical 1080x1440 Makam Arena Scorecard PNG for TikTok/Reels/WhatsApp sharing.
 */
object MakamSharePoster {

    fun shareScorecard(
        context: Context,
        songTitle: String,
        diagnosis: AiCoachDiagnosis,
        rankTitle: String,
        leagueLabel: String,
        streakDays: Int
    ) {
        val shareText = context.getString(
            R.string.play_share_challenge_text,
            songTitle,
            diagnosis.score,
            diagnosis.komaAccuracyPct,
            leagueLabel,
            rankTitle
        )
        try {
            val w = 1080
            val h = 1440
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(0xFF0A1220.toInt(), 0xFF0B1018.toInt(), 0xFF06261E.toInt()),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

            val cardRect = RectF(64f, 84f, w - 64f, h - 84f)
            canvas.drawRoundRect(
                cardRect, 48f, 48f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF131B29.toInt() }
            )
            canvas.drawRoundRect(
                cardRect, 48f, 48f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                    color = 0xFF10B981.toInt()
                }
            )

            val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF34D399.toInt()
                textSize = 42f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("MAKAM TUNER · ARENA SCORECARD", 116f, 180f, brandPaint)

            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF94A3B8.toInt()
                textSize = 28f
            }
            canvas.drawText("$leagueLabel  ·  Streak ${streakDays}d  ·  $dateStr", 116f, 232f, subPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF8FAFC.toInt()
                textSize = 48f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val clippedTitle = if (songTitle.length > 30) songTitle.take(29) + "…" else songTitle
            canvas.drawText(clippedTitle, 116f, 340f, titlePaint)

            val starsStr = "★".repeat(diagnosis.stars) + "☆".repeat(3 - diagnosis.stars)
            val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFBBF24.toInt()
                textSize = 68f
            }
            canvas.drawText(starsStr, 116f, 445f, starPaint)

            val scoreBox = RectF(116f, 500f, w - 116f, 820f)
            canvas.drawRoundRect(
                scoreBox, 32f, 32f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B1018.toInt() }
            )
            val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF34D399.toInt()
                textSize = 152f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("${diagnosis.score}", 165f, 695f, bigScorePaint)

            val statPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFE2E8F0.toInt()
                textSize = 36f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("Koma Precision: ${diagnosis.komaAccuracyPct}%", 470f, 595f, statPaint)
            canvas.drawText("Hit Accuracy: ${diagnosis.hitAccuracyPct}%", 470f, 658f, statPaint)
            canvas.drawText("Max Combo: ${diagnosis.maxCombo}x", 470f, 721f, statPaint)
            canvas.drawText("XP Earned: +${diagnosis.xpEarned}", 470f, 784f, statPaint)

            val rankBox = RectF(116f, 875f, w - 116f, 1080f)
            canvas.drawRoundRect(
                rankBox, 28f, 28f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1A2538.toInt() }
            )
            val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFBBF24.toInt()
                textSize = 44f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("Rank: $rankTitle", 160f, 965f, rankPaint)
            canvas.drawText("League: $leagueLabel", 160f, 1030f, subPaint.apply { color = 0xFF38BDF8.toInt(); textSize = 34f })

            val ctaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFCBD5E1.toInt()
                textSize = 30f
            }
            canvas.drawText("53-TET Holdrian Comma · 24-TET · Zero Ads", 116f, 1225f, ctaPaint)
            canvas.drawText("Can you beat my Makam score?", 116f, 1280f, brandPaint.apply { textSize = 36f })

            val filename = "makam_arena_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MakamTuner")
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, shareText)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.play_share_chooser)))
                return
            }
        } catch (_: Throwable) {
        }

        // Fallback text share if MediaStore insert unavailable
        runCatching {
            val textIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(Intent.createChooser(textIntent, context.getString(R.string.play_share_chooser)))
        }.onFailure {
            Toast.makeText(context, shareText, Toast.LENGTH_LONG).show()
        }
    }
}
