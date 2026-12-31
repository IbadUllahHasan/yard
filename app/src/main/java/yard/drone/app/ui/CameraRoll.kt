package yard.drone.app.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.Surface
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Puts photos and videos in the phone's gallery, in an album called Yard. Not for the main thread. */
internal class CameraRoll(private val context: Context) {
    /** Room in the gallery that nobody sees until [keep]. */
    class Item(val uri: Uri, val file: ParcelFileDescriptor)

    /** Before Android 10 an app has to ask for this. */
    val mayWrite: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun open(film: Boolean, at: Date = Date()): Item {
        val name = fileName(film, at)
        val about = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (film) FILM_TYPE else PHOTO_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val album = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM)
                album.mkdirs()
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, File(album, name).path)
            }
        }
        val shelf = if (film) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = context.contentResolver.insert(shelf, about) ?: throw IOException("The gallery made no room")
        val file = try {
            context.contentResolver.openFileDescriptor(uri, "rw")
        } catch (e: IOException) {
            context.contentResolver.delete(uri, null, null)
            throw e
        }
        return Item(uri, file ?: throw IOException("The gallery gave no file"))
    }

    fun keep(item: Item) {
        item.file.close()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        context.contentResolver.update(item.uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

    fun drop(item: Item) {
        item.file.close()
        context.contentResolver.delete(item.uri, null, null)
    }

    /** [pixels] are four bytes each, from the top left. */
    fun savePhoto(pixels: ByteBuffer, width: Int, height: Int): Uri {
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        picture.setHasAlpha(false)
        pixels.rewind()
        picture.copyPixelsFromBuffer(pixels)
        val item = open(film = false)
        try {
            val whole = ParcelFileDescriptor.AutoCloseOutputStream(item.file.dup()).use { picture.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (!whole) throw IOException("The photo was not written")
        } catch (e: IOException) {
            drop(item)
            throw e
        } finally {
            picture.recycle()
        }
        keep(item)
        return item.uri
    }

    companion object {
        const val PHOTO_TYPE = "image/jpeg"
        const val FILM_TYPE = "video/mp4"
        private const val ALBUM = "Yard"

        fun fileName(film: Boolean, at: Date): String =
            "Yard_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(at) + if (film) ".mp4" else ".jpg"
    }
}

/** Makes a video out of what is drawn on [surface]. It has no sound, like the films of a real Mini 2. */
internal class Film(context: Context, into: FileDescriptor, val width: Int, val height: Int) {
    private val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
    val surface: Surface

    init {
        try {
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            recorder.setVideoSize(width, height)
            recorder.setVideoFrameRate(FRAMES)
            recorder.setVideoEncodingBitRate(width * height * FRAMES / 4)
            recorder.setOutputFile(into)
            recorder.prepare()
            surface = recorder.surface
            recorder.start()
        } catch (e: Exception) {
            recorder.release()
            throw e
        }
    }

    fun pause() = recorder.pause()

    fun resume() = recorder.resume()

    /** False when there was nothing to save. */
    fun finish(): Boolean = try {
        recorder.stop()
        true
    } catch (_: RuntimeException) {
        // This is how it says that not one picture came in.
        false
    } finally {
        recorder.release()
    }

    companion object {
        const val FRAMES = 30
    }
}

internal data class PictureSize(val width: Int, val height: Int)

/** Full HD in the shape of the screen. Video encoders want whole blocks of 16. */
internal fun filmSize(width: Int, height: Int): PictureSize {
    val scale = minOf(1f, 1920f / max(width, height), 1088f / min(width, height))
    fun blocks(side: Int) = ((side * scale / 16f).roundToInt() * 16).coerceAtLeast(16)
    return PictureSize(blocks(width), blocks(height))
}

/** About 4K, in the shape of the screen, and never more than ten million pixels. */
internal fun photoSize(width: Int, height: Int): PictureSize {
    val scale = min(3840f / max(width, height), sqrt(10_000_000f / (width.toFloat() * height)))
    return PictureSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}

/** The largest part from the middle of a picture that has the shape of [size]: left, top, width and height. */
internal fun middleOf(width: Int, height: Int, size: PictureSize): IntArray {
    val scale = min(width.toFloat() / size.width, height.toFloat() / size.height)
    val w = (size.width * scale).toInt().coerceIn(1, width)
    val h = (size.height * scale).toInt().coerceIn(1, height)
    return intArrayOf((width - w) / 2, (height - h) / 2, w, h)
}
