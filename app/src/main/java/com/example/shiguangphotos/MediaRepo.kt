package com.example.shiguangphotos

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.exifinterface.media.ExifInterface

object MediaRepo {

    fun queryAll(context: Context, trashed: Boolean = false): List<MediaItem> {
        val collection = MediaStore.Files.getContentUri("external")
        // Some columns only exist on API 29+; including them on older
        // systems makes the whole query fail, so build the list per version.
        val projection = mutableListOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_TAKEN,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.WIDTH,
            MediaStore.Files.FileColumns.HEIGHT,
            MediaStore.Files.FileColumns.SIZE
        ).apply {
            if (Build.VERSION.SDK_INT >= 29) {
                add(MediaStore.Files.FileColumns.DURATION)
                add(MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.Files.FileColumns.RELATIVE_PATH)
            }
        }.toTypedArray()
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?,?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )
        val sort = "${MediaStore.Files.FileColumns.DATE_TAKEN} DESC, " +
            "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
        val cursor = if (trashed && Build.VERSION.SDK_INT >= 30) {
            val bundle = Bundle().apply {
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sort)
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            }
            runCatching { context.contentResolver.query(collection, projection, bundle, null) }
                .getOrNull()
        } else if (trashed) {
            null
        } else {
            runCatching {
                context.contentResolver.query(collection, projection, selection, args, sort)
            }.getOrNull()
        } ?: return emptyList()

        val out = mutableListOf<MediaItem>()
        cursor.use { c ->
            fun idx(name: String) = c.getColumnIndex(name)
            val iId = idx(MediaStore.Files.FileColumns._ID)
            val iName = idx(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val iTaken = idx(MediaStore.Files.FileColumns.DATE_TAKEN)
            val iAdded = idx(MediaStore.Files.FileColumns.DATE_ADDED)
            val iMime = idx(MediaStore.Files.FileColumns.MIME_TYPE)
            val iType = idx(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val iDur = idx(MediaStore.Files.FileColumns.DURATION)
            val iW = idx(MediaStore.Files.FileColumns.WIDTH)
            val iH = idx(MediaStore.Files.FileColumns.HEIGHT)
            val iSize = idx(MediaStore.Files.FileColumns.SIZE)
            val iBucket = idx(MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME)
            val iPath = idx(MediaStore.Files.FileColumns.RELATIVE_PATH)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val isVideo = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val taken = if (iTaken >= 0) c.getLong(iTaken) else 0L
                val added = if (iAdded >= 0) c.getLong(iAdded) * 1000 else 0L
                val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                out.add(
                    MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id).toString(),
                        name = if (iName >= 0) c.getString(iName) ?: "" else "",
                        dateTakenMs = if (taken > 0) taken else added,
                        mime = if (iMime >= 0) c.getString(iMime) ?: "" else "",
                        isVideo = isVideo,
                        durationMs = if (iDur >= 0) c.getLong(iDur) else 0L,
                        width = if (iW >= 0) c.getInt(iW) else 0,
                        height = if (iH >= 0) c.getInt(iH) else 0,
                        sizeBytes = if (iSize >= 0) c.getLong(iSize) else 0L,
                        bucket = if (iBucket >= 0) c.getString(iBucket) ?: "其他" else "其他",
                        relativePath = if (iPath >= 0) c.getString(iPath) ?: "" else "",
                        isTrashed = trashed
                    )
                )
            }
        }
        return out
    }

    private val thumbCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun thumbnail(context: Context, item: MediaItem, px: Int = 420): Bitmap? {
        val key = "${item.id}_$px"
        thumbCache.get(key)?.let { return it }
        val uri = Uri.parse(item.uri)
        val bmp = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(uri, Size(px, px), null)
            } else {
                decodeSampled(context, uri, px)
            }
        }.getOrNull() ?: runCatching { decodeSampled(context, uri, px) }.getOrNull()
        if (bmp != null) thumbCache.put(key, bmp)
        return bmp
    }

    fun decodeSampled(context: Context, uri: Uri, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx &&
            bounds.outHeight / (sample * 2) >= maxPx
        ) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }

    data class ExifInfo(
        val camera: String?, val aperture: String?, val iso: String?,
        val focal: String?, val exposure: String?
    )

    fun exif(context: Context, item: MediaItem): ExifInfo? {
        if (item.isVideo) return null
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(item.uri))?.use { input ->
                val exif = ExifInterface(input)
                val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                ExifInfo(
                    camera = listOfNotNull(make, model).joinToString(" ").ifBlank { null },
                    aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                    iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                        ?.let { "ISO $it" },
                    focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { "${it}mm" },
                    exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { "${it}s" }
                )
            }
        }.getOrNull()
    }
}
