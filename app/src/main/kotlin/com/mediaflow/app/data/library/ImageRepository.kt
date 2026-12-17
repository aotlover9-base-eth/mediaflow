package com.mediaflow.app.data.library

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.common.DispatcherProvider
import com.mediaflow.app.core.logging.LocalLog
import com.mediaflow.app.data.db.daos.MediaItemDao
import com.mediaflow.app.data.db.entities.MediaItemEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ImageSortOption {
    NAME,
    DATE_ADDED,
    DATE_MODIFIED,
    SIZE,
}

enum class ImageGrouping {
    FOLDER,
    MONTH,
}

data class ImageLibraryItem(
    val id: String,
    val sourceUri: String,
    val displayName: String,
    val folderName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val dateAddedMs: Long,
    val dateModifiedMs: Long,
) {
    val isAnimatedFormat: Boolean
        get() = mimeType.equals("image/gif", ignoreCase = true) ||
            displayName.endsWith(".gif", ignoreCase = true)

    val badgeLabel: String?
        get() = when {
            mimeType.equals("image/gif", ignoreCase = true) -> "GIF"
            mimeType.equals("image/webp", ignoreCase = true) -> "WEBP"
            mimeType.equals("image/heic", ignoreCase = true) ||
                mimeType.equals("image/heif", ignoreCase = true) -> "HEIC"
            mimeType.contains("dng", ignoreCase = true) ||
                displayName.endsWith(".dng", ignoreCase = true) -> "RAW"
            else -> null
        }
}

data class ImageGroup(
    val title: String,
    val items: List<ImageLibraryItem>,
)

sealed interface LoadedImage {
    data class Static(
        val bitmap: Bitmap,
        val originalWidth: Int,
        val originalHeight: Int,
        val wasDownsampled: Boolean,
    ) : LoadedImage

    data class Animated(
        val drawable: Drawable,
        val width: Int,
        val height: Int,
    ) : LoadedImage
}

/**
 * Scans MediaStore images, groups/sorts them for S07, decodes static/animated images with EXIF
 * orientation for S08, and handles JPEG/PNG rotation re-encoding.
 */
@Singleton
class ImageRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaItemDao: MediaItemDao,
    private val thumbnailCache: ThumbnailCache,
    private val dispatchers: DispatcherProvider,
) {
    fun observeImages(): Flow<List<ImageLibraryItem>> = mediaItemDao.observeImages().map { entities ->
        entities.map { entity ->
            ImageLibraryItem(
                id = entity.id,
                sourceUri = entity.sourceUri,
                displayName = entity.displayName,
                folderName = entity.folderName,
                sizeBytes = entity.sizeBytes,
                mimeType = entity.mimeType,
                width = entity.width,
                height = entity.height,
                dateAddedMs = entity.dateAddedMs,
                dateModifiedMs = entity.dateModifiedMs,
            )
        }
    }

    suspend fun getImageById(id: String): MediaItemEntity? = withContext(dispatchers.io) {
        mediaItemDao.getById(id)
    }

    suspend fun scanDeviceImages(): AppResult<Int> = withContext(dispatchers.io) {
        try {
            val nowMs = System.currentTimeMillis()
            val existingById = mediaItemDao.getBySourceType(SOURCE_TYPE_MEDIASTORE_IMAGE).associateBy { it.id }
            mediaItemDao.deleteMissingForSource(SOURCE_TYPE_MEDIASTORE_IMAGE)

            val scanned = queryMediaStoreImages(nowMs)
            val seenIds = scanned.mapTo(HashSet()) { it.id }
            val toUpsert = scanned.filter { fresh ->
                val prev = existingById[fresh.id]
                prev == null ||
                    prev.isMissing ||
                    prev.dateModifiedMs != fresh.dateModifiedMs ||
                    prev.sizeBytes != fresh.sizeBytes
            }
            if (toUpsert.isNotEmpty()) {
                mediaItemDao.upsertAll(toUpsert)
            }

            val newlyMissing = existingById.values
                .filter { !it.isMissing && it.id !in seenIds }
                .map { it.id }
            if (newlyMissing.isNotEmpty()) {
                mediaItemDao.markMissing(newlyMissing)
            }
            AppResult.Success(scanned.size)
        } catch (se: SecurityException) {
            LocalLog.w("ImageRepository", "Missing storage permission during image scan", se)
            AppResult.Failure(AppError.PermissionMissing(se.message))
        } catch (t: Throwable) {
            LocalLog.e("ImageRepository", "Image MediaStore scan failed", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    suspend fun loadThumbnail(item: ImageLibraryItem): Bitmap? =
        thumbnailCache.loadThumbnail(item.id, item.sourceUri)

    /**
     * Decodes a static bitmap or AnimatedImageDrawable at screen-appropriate dimensions with EXIF applied.
     */
    suspend fun loadImageForViewer(
        uriString: String,
        mimeType: String,
        maxDimensionPx: Int = 4096,
    ): AppResult<LoadedImage> = withContext(dispatchers.io) {
        try {
            val uri = Uri.parse(uriString)
            val source = ImageDecoder.createSource(context.contentResolver, uri)

            // Probe animated GIF / animated WebP via ImageDecoder.decodeDrawable on API 31+.
            val isPotentiallyAnimated = mimeType.equals("image/gif", ignoreCase = true) ||
                mimeType.equals("image/webp", ignoreCase = true)

            if (isPotentiallyAnimated) {
                var headerW = 0
                var headerH = 0
                val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    headerW = info.size.width
                    headerH = info.size.height
                    val target = computeTargetDimensions(headerW, headerH, maxDimensionPx)
                    if (target != null) {
                        decoder.setTargetSize(target.first, target.second)
                    }
                }
                if (drawable is AnimatedImageDrawable) {
                    return@withContext AppResult.Success(
                        LoadedImage.Animated(
                            drawable = drawable,
                            width = headerW,
                            height = headerH,
                        ),
                    )
                }
            }

            var originalW = 0
            var originalH = 0
            var wasDownsampled = false
            val bitmap = try {
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    originalW = info.size.width
                    originalH = info.size.height
                    val target = computeTargetDimensions(originalW, originalH, maxDimensionPx)
                    if (target != null) {
                        // Exact proportional scaling preserves thin edges on panoramas/tall screenshots.
                        decoder.setTargetSize(target.first, target.second)
                        wasDownsampled = true
                    }
                }
            } catch (ide: ImageDecoder.DecodeException) {
                decodeBitmapFallback(uri, maxDimensionPx)?.also { result ->
                    originalW = result.originalWidth
                    originalH = result.originalHeight
                    wasDownsampled = result.wasDownsampled
                }?.bitmap ?: throw ide
            }
            AppResult.Success(
                LoadedImage.Static(
                    bitmap = bitmap,
                    originalWidth = originalW,
                    originalHeight = originalH,
                    wasDownsampled = wasDownsampled,
                ),
            )
        } catch (se: SecurityException) {
            LocalLog.w("ImageRepository", "Permission denied decoding image", se)
            AppResult.Failure(AppError.PermissionMissing(se.message))
        } catch (ide: ImageDecoder.DecodeException) {
            LocalLog.w("ImageRepository", "Failed to decode image", ide)
            AppResult.Failure(AppError.Corrupt(ide.message))
        } catch (t: Throwable) {
            LocalLog.e("ImageRepository", "Unexpected image decode error", t)
            AppResult.Failure(AppError.Unsupported(t.message))
        }
    }

    private fun computeTargetDimensions(
        width: Int,
        height: Int,
        maxDimensionPx: Int,
    ): Pair<Int, Int>? {
        if (width <= 0 || height <= 0) return null
        val edgeScale = if (maxDimensionPx > 0) {
            val longest = max(width, height)
            if (longest > maxDimensionPx) maxDimensionPx.toFloat() / longest.toFloat() else 1f
        } else {
            1f
        }
        val pixelCount = width.toLong() * height.toLong()
        val pixelScale = if (pixelCount > MAX_DECODE_PIXELS) {
            sqrt(MAX_DECODE_PIXELS.toDouble() / pixelCount.toDouble()).toFloat()
        } else {
            1f
        }
        val scale = min(edgeScale, pixelScale)
        if (scale >= 0.999f) return null
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    private fun decodeBitmapFallback(uri: Uri, maxDimensionPx: Int): LoadedImage.Static? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return null

        val sample = computeSampleSize(max(origW, origH), maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        return LoadedImage.Static(
            bitmap = decoded,
            originalWidth = origW,
            originalHeight = origH,
            wasDownsampled = sample > 1,
        )
    }

    /**
     * Re-encodes JPEG (quality 95) or PNG (lossless) with the requested clockwise rotation.
     */
    suspend fun saveRotation(
        mediaId: String,
        uriString: String,
        mimeType: String,
        rotationDegrees: Int,
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        if (normalized == 0) return@withContext AppResult.Success(Unit)
        if (!canSaveRotation(mimeType)) {
            return@withContext AppResult.Failure(AppError.Unsupported("Format does not support saving rotation"))
        }

        try {
            val uri = Uri.parse(uriString)
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated != decoded) decoded.recycle()

            val compressFormat = if (mimeType.equals("image/png", ignoreCase = true)) {
                Bitmap.CompressFormat.PNG
            } else {
                Bitmap.CompressFormat.JPEG
            }
            val quality = if (compressFormat == Bitmap.CompressFormat.JPEG) 95 else 100

            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                if (!rotated.compress(compressFormat, quality, out)) {
                    rotated.recycle()
                    return@withContext AppResult.Failure(AppError.Unknown("Failed to encode image"))
                }
            } ?: run {
                rotated.recycle()
                return@withContext AppResult.Failure(AppError.AccessDenied("Cannot write to image URI"))
            }

            // Clear EXIF orientation tag if JPEG so viewers do not double-rotate.
            if (compressFormat == Bitmap.CompressFormat.JPEG) {
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                        ExifInterface(pfd.fileDescriptor).apply {
                            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                            saveAttributes()
                        }
                    }
                }
            }

            // Update dimensions in MediaStore when writable and refresh Room entity.
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.WIDTH, rotated.width)
                    put(MediaStore.Images.Media.HEIGHT, rotated.height)
                    put(MediaStore.Images.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
                }
                context.contentResolver.update(uri, values, null, null)
            }

            mediaItemDao.getById(mediaId)?.let { existing ->
                mediaItemDao.upsertAll(
                    listOf(
                        existing.copy(
                            width = rotated.width,
                            height = rotated.height,
                            dateModifiedMs = System.currentTimeMillis(),
                        ),
                    ),
                )
            }
            rotated.recycle()
            AppResult.Success(Unit)
        } catch (se: SecurityException) {
            LocalLog.w("ImageRepository", "Write permission required to save image rotation", se)
            AppResult.Failure(AppError.AccessDenied(se.message))
        } catch (ioe: IOException) {
            LocalLog.e("ImageRepository", "I/O error saving rotation", ioe)
            AppResult.Failure(AppError.StorageUnavailable(ioe.message))
        } catch (t: Throwable) {
            LocalLog.e("ImageRepository", "Failed saving rotation", t)
            AppResult.Failure(AppError.Unknown(t.message))
        }
    }

    private suspend fun queryMediaStoreImages(nowMs: Long): List<MediaItemEntity> {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )

        val results = mutableListOf<MediaItemEntity>()
        val noMediaDirs = HashSet<String>()

        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val modCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val relPathCol = cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)

            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                val mediaStoreId = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    mediaStoreId,
                ).toString()

                val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                if (relPath.isNotEmpty() && isNoMediaFolder(relPath, noMediaDirs)) {
                    continue
                }

                val folder = (if (bucketCol >= 0) cursor.getString(bucketCol) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: relPath.trimEnd('/').substringAfterLast('/', "Storage")

                results.add(
                    MediaItemEntity(
                        id = MediaStoreScanner.sha256(uri),
                        sourceType = SOURCE_TYPE_MEDIASTORE_IMAGE,
                        sourceUri = uri,
                        displayName = cursor.getString(nameCol) ?: "Image $mediaStoreId",
                        folderName = folder,
                        durationMs = 0L,
                        sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                        mimeType = cursor.getString(mimeCol) ?: "image/*",
                        width = cursor.getInt(widthCol).coerceAtLeast(0),
                        height = cursor.getInt(heightCol).coerceAtLeast(0),
                        frameRate = 0f,
                        videoCodec = "",
                        audioCodec = "",
                        hdrType = "",
                        dateAddedMs = cursor.getLong(addedCol) * 1000L,
                        dateModifiedMs = cursor.getLong(modCol) * 1000L,
                        lastSeenMs = nowMs,
                        isMissing = false,
                    ),
                )
            }
        }
        return results
    }

    private fun isNoMediaFolder(relativePath: String, cache: MutableSet<String>): Boolean {
        if (relativePath in cache) return true
        val dir = File("/storage/emulated/0", relativePath)
        val hasNoMedia = runCatching { File(dir, ".nomedia").exists() }.getOrDefault(false)
        if (hasNoMedia) cache.add(relativePath)
        return hasNoMedia
    }

    companion object {
        const val SOURCE_TYPE_MEDIASTORE_IMAGE = "mediastore_image"
        private const val MAX_DECODE_PIXELS = 20_000_000L

        fun canSaveRotation(mimeType: String): Boolean {
            return mimeType.equals("image/jpeg", ignoreCase = true) ||
                mimeType.equals("image/jpg", ignoreCase = true) ||
                mimeType.equals("image/png", ignoreCase = true)
        }

        fun computeSampleSize(longestEdge: Int, maxDimensionPx: Int): Int {
            if (longestEdge <= maxDimensionPx || maxDimensionPx <= 0) return 1
            var sample = 1
            while (longestEdge / (sample * 2) >= maxDimensionPx) {
                sample *= 2
            }
            return sample.coerceAtLeast(1)
        }

        /**
         * Filters, sorts, and groups images by folder (default) or month label.
         */
        fun groupAndSort(
            items: List<ImageLibraryItem>,
            query: String,
            sort: ImageSortOption,
            grouping: ImageGrouping,
            nowMs: Long = System.currentTimeMillis(),
            todayLabel: String = "Today",
            yesterdayLabel: String = "Yesterday",
        ): List<ImageGroup> {
            val trimmed = query.trim()
            val filtered = items.filter { item ->
                trimmed.isEmpty() ||
                    item.displayName.contains(trimmed, ignoreCase = true) ||
                    item.folderName.contains(trimmed, ignoreCase = true)
            }

            val sorted = when (sort) {
                ImageSortOption.NAME -> filtered.sortedWith { a, b ->
                    VideoRepository.compareNatural(a.displayName, b.displayName)
                }
                ImageSortOption.DATE_ADDED -> filtered.sortedByDescending { it.dateAddedMs }
                ImageSortOption.DATE_MODIFIED -> filtered.sortedByDescending { it.dateModifiedMs }
                ImageSortOption.SIZE -> filtered.sortedByDescending { it.sizeBytes }
            }

            if (sorted.isEmpty()) return emptyList()

            return when (grouping) {
                ImageGrouping.FOLDER -> sorted
                    .groupBy { it.folderName.ifBlank { "Storage" } }
                    .entries
                    .sortedBy { it.key.lowercase(Locale.US) }
                    .map { (folder, list) -> ImageGroup(title = folder, items = list) }

                ImageGrouping.MONTH -> {
                    val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                    val calNow = Calendar.getInstance().apply { timeInMillis = nowMs }
                    val calItem = Calendar.getInstance()
                    sorted.groupBy { item ->
                        val ts = item.dateAddedMs.takeIf { it > 0L } ?: item.dateModifiedMs
                        calItem.timeInMillis = ts
                        when {
                            isSameDay(calNow, calItem) -> todayLabel
                            isYesterday(calNow, calItem) -> yesterdayLabel
                            else -> monthFormat.format(Date(ts))
                        }
                    }.map { (label, list) -> ImageGroup(title = label, items = list) }
                }
            }
        }

        private fun isSameDay(a: Calendar, b: Calendar): Boolean =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
                a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

        private fun isYesterday(now: Calendar, target: Calendar): Boolean {
            val prev = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
            return isSameDay(prev, target)
        }
    }
}
