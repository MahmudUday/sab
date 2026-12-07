package com.example.data.repository

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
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

sealed class PhotoProcessingOutcome {
    data class Success(val result: ProcessedPhotoResult) : PhotoProcessingOutcome()
    data class Failure(val reason: String, val isRetryable: Boolean = true) : PhotoProcessingOutcome()
}

object PhotoImageProcessor {

    private const val MAX_DIMENSION_PX = 800
    private const val JPEG_QUALITY = 82
    private const val MAX_INPUT_BYTES = 50L * 1024L * 1024L // 50 MB safeguard

    fun processAndSaveFromUri(
        context: Context,
        employeeId: String,
        sourceUri: Uri,
        photoDir: File
    ): ProcessedPhotoResult? {
        return when (val outcome = processSafUriDetailed(context, employeeId, sourceUri, photoDir)) {
            is PhotoProcessingOutcome.Success -> outcome.result
            is PhotoProcessingOutcome.Failure -> null
        }
    }

    fun processSafUriDetailed(
        context: Context,
        employeeId: String,
        sourceUri: Uri,
        photoDir: File
    ): PhotoProcessingOutcome {
        val resolver = context.contentResolver

        val reportedSize = queryUriSizeBytes(resolver, sourceUri)
        if (reportedSize > MAX_INPUT_BYTES) {
            return PhotoProcessingOutcome.Failure(
                reason = "File exceeds 50 MB limit (${reportedSize / (1024 * 1024)} MB)",
                isRetryable = false
            )
        }

        // Strategy 1 (Android 9+ / API 28+): Single-pass hardware-safe ImageDecoder directly from SAF URI.
        // Handles JPG, PNG, WEBP, HEIC/HEIF and EXIF orientation natively in one pass.
        var lastErrorMessage: String? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val bitmap = decodeWithImageDecoder(ImageDecoder.createSource(resolver, sourceUri))
                if (bitmap != null) {
                    return compressAndStoreBitmap(employeeId, bitmap, photoDir)
                }
            } catch (se: SecurityException) {
                return PhotoProcessingOutcome.Failure(
                    reason = "SAF permission denied for file (${se.localizedMessage ?: "re-select file"})",
                    isRetryable = true
                )
            } catch (oom: OutOfMemoryError) {
                lastErrorMessage = "Image too large for memory (${oom.message ?: "OOM"})"
            } catch (t: Throwable) {
                lastErrorMessage = t.localizedMessage ?: t::class.java.simpleName
            }
        }

        // Strategy 2: Copy SAF stream ONCE into a bounded local cache file so seekable decoding
        // (ImageDecoder on File + BitmapFactory + ExifInterface) works even on single-use/virtual streams.
        val tempFile = File(context.cacheDir, "saf_decode_${System.nanoTime()}.tmp")
        return try {
            val copiedBytes = copyUriToTempFile(resolver, sourceUri, tempFile)
                ?: return PhotoProcessingOutcome.Failure(
                    reason = lastErrorMessage ?: "Unable to open SAF content stream (permission or provider error)",
                    isRetryable = true
                )

            if (copiedBytes <= 0L) {
                return PhotoProcessingOutcome.Failure(
                    reason = "Selected file is empty (0 bytes)",
                    isRetryable = false
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    val bitmap = decodeWithImageDecoder(ImageDecoder.createSource(tempFile))
                    if (bitmap != null) {
                        return compressAndStoreBitmap(employeeId, bitmap, photoDir)
                    }
                }.onFailure { err ->
                    lastErrorMessage = err.localizedMessage ?: err::class.java.simpleName
                }
            }

            val fallbackOutcome = decodeFileWithBitmapFactory(employeeId, tempFile, photoDir)
            if (fallbackOutcome is PhotoProcessingOutcome.Failure && lastErrorMessage != null) {
                PhotoProcessingOutcome.Failure(
                    reason = "${fallbackOutcome.reason} ($lastErrorMessage)",
                    isRetryable = fallbackOutcome.isRetryable
                )
            } else {
                fallbackOutcome
            }
        } catch (se: SecurityException) {
            PhotoProcessingOutcome.Failure(
                reason = "SAF read permission denied (${se.localizedMessage ?: "please re-select"})",
                isRetryable = true
            )
        } catch (oom: OutOfMemoryError) {
            PhotoProcessingOutcome.Failure(
                reason = "Out of memory decoding large image",
                isRetryable = true
            )
        } catch (t: Throwable) {
            PhotoProcessingOutcome.Failure(
                reason = t.localizedMessage ?: "Unreadable or corrupted image file",
                isRetryable = true
            )
        } finally {
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }

    private fun decodeWithImageDecoder(source: ImageDecoder.Source): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val srcW = info.size.width.coerceAtLeast(1)
            val srcH = info.size.height.coerceAtLeast(1)
            val maxSide = max(srcW, srcH)
            if (maxSide > MAX_DIMENSION_PX) {
                val scale = MAX_DIMENSION_PX.toFloat() / maxSide.toFloat()
                val targetW = (srcW * scale).roundToInt().coerceAtLeast(1)
                val targetH = (srcH * scale).roundToInt().coerceAtLeast(1)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    private fun decodeFileWithBitmapFactory(
        employeeId: String,
        file: File,
        photoDir: File
    ): PhotoProcessingOutcome {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return PhotoProcessingOutcome.Failure(
                reason = "Unsupported or corrupted image format",
                isRetryable = false
            )
        }

        val baseSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION_PX)
        val decodedBitmap = decodeBitmapWithOomFallback(file.absolutePath, baseSampleSize)
            ?: return PhotoProcessingOutcome.Failure(
                reason = "Failed to decode image pixels",
                isRetryable = true
            )

        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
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

        return compressAndStoreBitmap(employeeId, workingBitmap, photoDir)
    }

    private fun decodeBitmapWithOomFallback(path: String, initialSampleSize: Int): Bitmap? {
        val attempts = listOf(
            initialSampleSize to Bitmap.Config.ARGB_8888,
            (initialSampleSize * 2).coerceAtLeast(2) to Bitmap.Config.ARGB_8888,
            (initialSampleSize * 2).coerceAtLeast(2) to Bitmap.Config.RGB_565,
            (initialSampleSize * 4).coerceAtLeast(4) to Bitmap.Config.RGB_565
        )
        for ((sample, config) in attempts) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = config
                }
                val bmp = BitmapFactory.decodeFile(path, opts)
                if (bmp != null) return bmp
            } catch (_: OutOfMemoryError) {
                // Retry at lower resolution / memory footprint
            }
        }
        return null
    }

    private fun compressAndStoreBitmap(
        employeeId: String,
        bitmap: Bitmap,
        photoDir: File
    ): PhotoProcessingOutcome {
        val finalW = bitmap.width
        val finalH = bitmap.height
        val jpegBytes = ByteArrayOutputStream().use { out ->
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            bitmap.recycle()
            if (!ok) {
                return PhotoProcessingOutcome.Failure(
                    reason = "Failed to compress decoded image to JPEG",
                    isRetryable = true
                )
            }
            out.toByteArray()
        }

        val stored = writeProcessedBytes(
            employeeId = employeeId,
            jpegBytes = jpegBytes,
            width = finalW,
            height = finalH,
            photoDir = photoDir
        )
        return PhotoProcessingOutcome.Success(stored)
    }

    private fun copyUriToTempFile(
        resolver: ContentResolver,
        sourceUri: Uri,
        destFile: File
    ): Long? {
        val inputStream = runCatching { resolver.openInputStream(sourceUri) }.getOrNull()
            ?: runCatching { resolver.openAssetFileDescriptor(sourceUri, "r")?.createInputStream() }.getOrNull()
            ?: return null

        inputStream.use { input ->
            FileOutputStream(destFile).use { output ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_INPUT_BYTES) {
                        error("File exceeds 50 MB limit")
                    }
                    output.write(buffer, 0, read)
                }
                output.flush()
                return total
            }
        }
    }

    private fun queryUriSizeBytes(resolver: ContentResolver, uri: Uri): Long {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
                } else -1L
            } ?: -1L
        }.getOrDefault(-1L)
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
