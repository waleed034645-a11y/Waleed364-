package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.VideoCategory
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object StoryboardCardRenderer {

    fun renderSceneCard(
        outputFile: File,
        sceneNumber: Int,
        title: String,
        narrationExcerpt: String,
        characterNotes: String,
        visualStyle: String,
        category: VideoCategory,
        aspectRatio: AspectRatioOption,
        isSampleWatermark: Boolean
    ) {
        val width = aspectRatio.videoWidth
        val height = aspectRatio.videoHeight
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.parseColor("#0B0E24"),
                    Color.parseColor("#1B1445"),
                    Color.parseColor("#0E204D")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Atmospheric glow orb using category accent
        val accentColor = (0xFF000000L or (category.accentHex and 0x00FFFFFFL)).toInt()
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            alpha = 46
        }
        canvas.drawCircle(width * 0.82f, height * 0.2f, width * 0.34f, glowPaint)
        glowPaint.color = Color.parseColor("#8B5CF6")
        glowPaint.alpha = 42
        canvas.drawCircle(width * 0.18f, height * 0.78f, width * 0.38f, glowPaint)

        val margin = width * 0.08f
        val cardRect = RectF(margin, height * 0.14f, width - margin, height * 0.86f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#131736")
            alpha = 225
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#6D4AFF")
            alpha = 170
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, borderPaint)

        val innerLeft = cardRect.left + 40f
        val innerWidth = (cardRect.width() - 80f).toInt().coerceAtLeast(200)
        var cursorY = cardRect.top + 46f

        // Scene badge pill
        val badgeText = if (isSampleWatermark) {
            "SCENE $sceneNumber • SAMPLE PREVIEW (FIREBASE AI REQUIRED)"
        } else {
            "SCENE $sceneNumber • ${category.displayName.uppercase()}"
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isSampleWatermark) Color.parseColor("#4C1D95") else Color.parseColor("#1E3A8A")
        }
        val badgeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0E7FF")
            textSize = (width * 0.025f).coerceIn(18f, 26f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val badgeWidth = (badgeTextPaint.measureText(badgeText) + 42f).coerceAtMost(cardRect.width() - 60f)
        val badgeRect = RectF(innerLeft, cursorY, innerLeft + badgeWidth, cursorY + 46f)
        canvas.drawRoundRect(badgeRect, 23f, 23f, badgePaint)
        canvas.drawText(
            badgeText.take(44),
            badgeRect.left + 20f,
            badgeRect.centerY() + (badgeTextPaint.textSize * 0.34f),
            badgeTextPaint
        )
        cursorY += 76f

        // Title
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (width * 0.048f).coerceIn(28f, 48f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleLayout = StaticLayout.Builder
            .obtain(title.ifBlank { "Scene $sceneNumber" }, 0, title.ifBlank { "Scene $sceneNumber" }.length, titlePaint, innerWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(3)
            .build()
        canvas.save()
        canvas.translate(innerLeft, cursorY)
        titleLayout.draw(canvas)
        canvas.restore()
        cursorY += titleLayout.height + 28f

        // Narration Excerpt
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5F5")
            textSize = (width * 0.031f).coerceIn(20f, 30f)
        }
        val excerpt = narrationExcerpt.ifBlank { "Custom scene storyboard frame." }.take(240)
        val bodyLayout = StaticLayout.Builder
            .obtain(excerpt, 0, excerpt.length, bodyPaint, innerWidth)
            .setLineSpacing(6f, 1.1f)
            .setMaxLines(6)
            .build()
        canvas.save()
        canvas.translate(innerLeft, cursorY)
        bodyLayout.draw(canvas)
        canvas.restore()

        // Footer consistency metadata
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#93C5FD")
            textSize = (width * 0.023f).coerceIn(16f, 24f)
        }
        val footerText = "Cast Lock: ${characterNotes.take(65)}\nStyle: ${visualStyle.take(65)}"
        val footerLayout = StaticLayout.Builder
            .obtain(footerText, 0, footerText.length, metaPaint, innerWidth)
            .setMaxLines(3)
            .build()
        canvas.save()
        canvas.translate(innerLeft, cardRect.bottom - footerLayout.height - 32f)
        footerLayout.draw(canvas)
        canvas.restore()

        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 92, out)
        }
        bitmap.recycle()
    }

    fun importImageFromUri(
        context: Context,
        sourceUri: Uri,
        outputFile: File,
        aspectRatio: AspectRatioOption
    ): Result<String> = runCatching {
        val raw = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: error("Unable to read selected image.")

        val targetW = aspectRatio.videoWidth
        val targetH = aspectRatio.videoHeight
        val cropped = centerCropToSize(raw, targetW, targetH)
        if (cropped != raw) raw.recycle()

        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).use { out ->
            cropped.compress(Bitmap.CompressFormat.PNG, 92, out)
        }
        cropped.recycle()
        outputFile.absolutePath
    }

    fun centerCropToSize(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        val scale = max(
            targetWidth.toFloat() / source.width.toFloat(),
            targetHeight.toFloat() / source.height.toFloat()
        )
        val scaledW = (source.width * scale).toInt().coerceAtLeast(targetWidth)
        val scaledH = (source.height * scale).toInt().coerceAtLeast(targetHeight)
        val scaled = Bitmap.createScaledBitmap(source, scaledW, scaledH, true)

        val x = ((scaledW - targetWidth) / 2).coerceAtLeast(0)
        val y = ((scaledH - targetHeight) / 2).coerceAtLeast(0)
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val srcRect = Rect(x, y, x + targetWidth, y + targetHeight)
        val dstRect = Rect(0, 0, targetWidth, targetHeight)
        canvas.drawBitmap(scaled, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
        if (scaled != source) scaled.recycle()
        return output
    }
}
