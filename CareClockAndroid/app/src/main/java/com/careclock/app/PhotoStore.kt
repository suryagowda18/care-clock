package com.careclock.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.util.UUID

/** Copies chosen photos into the app and loads them at a sane size (no OOM). */
object PhotoStore {
    fun copyFromUri(context: Context, uri: Uri): String? {
        return try {
            val directory = File(context.filesDir, "photos").apply { mkdirs() }
            val extension = when (context.contentResolver.getType(uri)) {
                "image/png" -> ".png"
                "image/webp" -> ".webp"
                else -> ".jpg"
            }
            val destination = File(directory, "medicine_${UUID.randomUUID()}$extension")
            context.contentResolver.openInputStream(uri)?.use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            destination.absolutePath
        } catch (exception: Exception) {
            null
        }
    }

    fun load(path: String?, maxSize: Int = 900): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxSize || bounds.outHeight / sample > maxSize) {
                sample *= 2
            }
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (exception: Exception) {
            null
        }
    }

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            File(path).delete()
        } catch (_: Exception) {
        }
    }

    fun deleteAll(context: Context) {
        try {
            File(context.filesDir, "photos").listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }
}
