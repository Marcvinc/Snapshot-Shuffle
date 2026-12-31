package com.marcvinc.snapshotshuffle.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayOutputStream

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
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                    "Nem sikerült a helyettesítő kép JPEG-ként történő kódolása"
                }
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
