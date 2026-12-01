package com.controlparental.kioscosuave

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal object EducationalImages {
    private val validConcept = Regex("[a-z]{2,20}( [a-z]{2,20}){0,2}")

    suspend fun load(context: Context, word: String): Bitmap? {
        val concept = word.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (!validConcept.matches(concept)) return null
        val file = AtomicFile(File(context.filesDir, "educational_images/${concept.replace(' ', '_')}.img"))
        val cached = withContext(Dispatchers.IO) {
            runCatching { decode(file.readFully()) }.getOrNull()
        }
        if (cached != null) return cached
        if (!AiNarrator.isOnline(context)) return null
        val encoded = suspendCancellableCoroutine<String?> { continuation ->
            TriviumAiApi.educationalImage(context, concept) {
                if (continuation.isActive) continuation.resume(it)
            }
        } ?: return null
        return withContext(Dispatchers.IO) {
            if (encoded.length > 5_333_336) return@withContext null
            val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: return@withContext null
            val bitmap = decode(bytes) ?: return@withContext null
            runCatching {
                val output = file.startWrite()
                try {
                    output.write(bytes)
                    file.finishWrite(output)
                } catch (error: Exception) {
                    file.failWrite(output)
                    throw error
                }
            }
            bitmap
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        if (bytes.size !in 1..4_000_000) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return null
        val options = BitmapFactory.Options().apply {
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize.coerceAtLeast(1) > 512) {
                inSampleSize = inSampleSize.coerceAtLeast(1) * 2
            }
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
