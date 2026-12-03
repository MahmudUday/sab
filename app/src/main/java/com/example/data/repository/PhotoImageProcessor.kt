package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

data class ProcessedPhotoResult(
    val file: File,
    val sha256Hex: String,
    val width: Int,
    val height: Int,
    val byteSize: Long
)

object PhotoImageProcessor {

    private const val MAX_DIMENSION_PX = 800
    private const val JPEG_QUALITY = 82

    fun processAndSaveFromUri(
        context: Context,
        employeeId: String,
        sourceUri: Uri,
        photoDir: File
    ): ProcessedPhotoResult? {
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }

        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION_PX)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decodedBitmap: Bitmap = resolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = runCatching {
            resolver.openInputStream(sourceUri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        var workingBitmap = applyExifOrientation(decodedBitmap, orientation)
        if (workingBitmap !== decodedBitmap) {
            decodedBitmap.recycle()
        }

        val maxSide = max(workingBitmap.width, workingBitmap.height)
        if (maxSide > MAX_DIMENSION_PX) {
            val scale = MAX_DIMENSION_PX.toFloat() / maxSide.toFloat()
            val targetW = (workingBitmap.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (workingBitmap.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(workingBitmap, targetW, targetH, true)
            if (scaled !== workingBitmap) {
                workingBitmap.recycle()
                workingBitmap = scaled
            }
        }

        val finalW = workingBitmap.width
        val finalH = workingBitmap.height
        val jpegBytes = ByteArrayOutputStream().use { out ->
            val ok = workingBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            workingBitmap.recycle()
            if (!ok) return null
            out.toByteArray()
        }

        return writeProcessedBytes(
            employeeId = employeeId,
            jpegBytes = jpegBytes,
            width = finalW,
            height = finalH,
            photoDir = photoDir
        )
    }

    fun savePrecompressedBytes(
        employeeId: String,
        rawBytes: ByteArray,
        photoDir: File
    ): ProcessedPhotoResult? {
        if (rawBytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }

        // If already within target dimensions and reasonable size, store directly without lossy re-encode
        val maxSide = max(bounds.outWidth, bounds.outHeight)
        if (maxSide <= MAX_DIMENSION_PX && rawBytes.size <= 350 * 1024) {
            return writeProcessedBytes(
                employeeId = employeeId,
                jpegBytes = rawBytes,
                width = bounds.outWidth,
                height = bounds.outHeight,
                photoDir = photoDir
            )
        }

        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION_PX)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        var bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
        val currentMax = max(bitmap.width, bitmap.height)
        if (currentMax > MAX_DIMENSION_PX) {
            val scale = MAX_DIMENSION_PX.toFloat() / currentMax.toFloat()
            val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (scaled !== bitmap) {
                bitmap.recycle()
                bitmap = scaled
            }
        }
        val finalW = bitmap.width
        val finalH = bitmap.height
        val compressed = ByteArrayOutputStream().use { out ->
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            bitmap.recycle()
            if (!ok) return null
            out.toByteArray()
        }
        return writeProcessedBytes(employeeId, compressed, finalW, finalH, photoDir)
    }

    private fun writeProcessedBytes(
        employeeId: String,
        jpegBytes: ByteArray,
        width: Int,
        height: Int,
        photoDir: File
    ): ProcessedPhotoResult {
        if (!photoDir.exists()) photoDir.mkdirs()
        val hashHex = sha256Hex(jpegBytes)
        val safeId = employeeId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val destFile = File(photoDir, "emp_${safeId}_${hashHex.take(12)}.jpg")
        if (!destFile.exists() || destFile.length() != jpegBytes.size.toLong()) {
            val tmpFile = File(photoDir, ".tmp_${safeId}_${System.nanoTime()}.jpg")
            FileOutputStream(tmpFile).use { out ->
                out.write(jpegBytes)
                out.flush()
            }
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
        }
        return ProcessedPhotoResult(
            file = destFile,
            sha256Hex = hashHex,
            width = width,
            height = height,
            byteSize = destFile.length()
        )
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    md.update(buffer, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqMax: Int): Int {
        var inSampleSize = 1
        while ((width / inSampleSize) > reqMax * 2 || (height / inSampleSize) > reqMax * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}
