package com.marcvinc.snapshotshuffle.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import kotlin.math.max

object MediaStoreHelper {
    private val placeholderColors = intArrayOf(
        Color.rgb(79, 70, 229),
        Color.rgb(5, 150, 105),
        Color.rgb(217, 119, 6),
        Color.rgb(220, 38, 38),
        Color.rgb(124, 58, 237),
        Color.rgb(2, 132, 199),
        Color.rgb(219, 39, 119),
        Color.rgb(71, 85, 105),
        Color.rgb(13, 148, 136),
    )

    /**
     * Lekér a készülék galériájából véletlenszerű kép URI-kat a MediaStore segítségével.
     */
    fun fetchRandomGalleryImageUris(
        context: Context,
        count: Int = 9,
        excludeUris: Set<Uri> = emptySet(),
    ): List<Uri> {
        val imageUris = mutableListOf<Uri>()
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC"
        val queryUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

        try {
            context.contentResolver.query(
                queryUri,
                projection,
                null,
                null,
                sortOrder,
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val contentUri = ContentUris.withAppendedId(queryUri, id)
                    if (contentUri !in excludeUris) {
                        imageUris.add(contentUri)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return imageUris.shuffled().take(count)
    }

    /**
     * Kép átméretezése, EXIF tájolás javítása és JPEG tömörítése küldéshez.
     * Egy 5-10 MB-os fotóból tipikusan ~100-250 KB lesz.
     */
    fun readCompressedBytesFromUri(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1080,
        jpegQuality: Int = 75,
    ): ByteArray? {
        var sampledBitmap: Bitmap? = null
        var orientedBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        return try {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream, null, bounds)
            } ?: return null

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null
            }

            val sampleSize = calculateInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                maxDimension = maxDimension,
            )

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            sampledBitmap = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BitmapFactory.decodeStream(inputStream, null, decodeOptions)
            } ?: return null

            val rotationDegrees = readExifRotationDegrees(context, uri)
            orientedBitmap = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(
                    sampledBitmap,
                    0,
                    0,
                    sampledBitmap.width,
                    sampledBitmap.height,
                    matrix,
                    true,
                )
            } else {
                sampledBitmap
            }

            val longestEdge = max(orientedBitmap.width, orientedBitmap.height)
            scaledBitmap = if (longestEdge > maxDimension) {
                val scale = maxDimension.toFloat() / longestEdge.toFloat()
                val targetWidth = (orientedBitmap.width * scale).toInt().coerceAtLeast(1)
                val targetHeight = (orientedBitmap.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(orientedBitmap, targetWidth, targetHeight, true)
            } else {
                orientedBitmap
            }

            ByteArrayOutputStream().use { output ->
                if (!scaledBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, output)) {
                    null
                } else {
                    output.toByteArray()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            if (scaledBitmap != null && scaledBitmap !== orientedBitmap && scaledBitmap !== sampledBitmap) {
                scaledBitmap.recycle()
            }
            if (orientedBitmap != null && orientedBitmap !== sampledBitmap) {
                orientedBitmap.recycle()
            }
            sampledBitmap?.recycle()
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var inSampleSize = 1
        var halfWidth = width / 2
        var halfHeight = height / 2
        while (halfWidth / inSampleSize >= maxDimension || halfHeight / inSampleSize >= maxDimension) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun readExifRotationDegrees(context: Context, uri: Uri): Float {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                when (
                    ExifInterface(inputStream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
    }

    /**
     * Kép nyers bájtrendjének beolvasása URI alapján (küldéshez a szervernek).
     */
    fun readBytesFromUri(context: Context, uri: Uri): ByteArray? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                inputStream.readBytes()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun createPlaceholderImageBytes(imageNumber: Int, colorIndex: Int): ByteArray {
        val size = 600
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(placeholderColors[colorIndex % placeholderColors.size])

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 84f
            }
            val centerX = size / 2f
            val centerY = size / 2f
            val firstBaseline = centerY - (paint.ascent() + paint.descent()) / 2f
            canvas.drawText("KÉP", centerX, firstBaseline - 36f, paint)

            paint.textSize = 56f
            canvas.drawText("#$imageNumber", centerX, firstBaseline + 48f, paint)

            return ByteArrayOutputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 75, output)) {
                    "Nem sikerült a helyettesítő kép JPEG-ként történő kódolása"
                }
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
