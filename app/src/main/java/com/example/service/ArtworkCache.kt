package com.example.service

import android.graphics.Bitmap
import java.util.LinkedHashMap

object ArtworkCache {
    private const val MAX_ENTRIES = 20

    private val cache = object : LinkedHashMap<String, Bitmap>(MAX_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    @Synchronized
    fun put(key: String, bitmap: Bitmap) {
        val scaled = scaleDownIfNeeded(bitmap, 512)
        cache[key] = scaled
    }

    @Synchronized
    fun get(key: String?): Bitmap? {
        if (key.isNullOrBlank()) return null
        return cache[key]
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDim && height <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / width, maxDim.toFloat() / height)
        val newW = (width * ratio).toInt().coerceAtLeast(1)
        val newH = (height * ratio).toInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(bitmap, newW, newH, true) }.getOrDefault(bitmap)
    }
}
