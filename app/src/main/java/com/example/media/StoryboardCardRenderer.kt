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
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object StoryboardCardRenderer {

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
