package dev.nowotarski.stoneshowroom

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import java.util.UUID
import kotlin.math.roundToInt

data class Photo(val source: Source, val bitmap: Bitmap, val width: Int, val height: Int) {
    fun checkLayout(job: Job) {
        require(source == job.source && job.layout.sizes.matches(width, height))
    }
}

class SlabFiles(private val context: Context) {
    private val resolver = context.contentResolver
    val jobs = JobStore(context.filesDir)
    private val fonts by lazy {
        SheetFonts(
            Typeface.createFromAsset(context.assets, "fonts/NotoSans-Regular.ttf"),
            Typeface.createFromAsset(context.assets, "fonts/NotoSans-Bold.ttf")
        )
    }

    private fun name(uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun load(source: Source, limit: Int = 4096): Photo {
        var width = 0
        var height = 0
        val file = ImageDecoder.createSource(jobs.image(source))
        val decoded = ImageDecoder.decodeBitmap(file) { decoder, info, _ ->
            require(info.mimeType == "image/jpeg" || info.mimeType == "image/png")
            require(!info.isAnimated)
            width = info.size.width
            height = info.size.height
            val scale = limit.toDouble() / maxOf(width, height)
            if (scale < 1) decoder.setTargetSize(
                (width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1)
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }
        val bitmap = if (decoded.config == Bitmap.Config.ARGB_8888) decoded
        else checkNotNull(decoded.copy(Bitmap.Config.ARGB_8888, false))
        return Photo(source, bitmap, width, height)
    }

    fun open(job: Job) = load(job.source).also { it.checkLayout(job) }

    fun thumbnail(source: Source) = load(source, 256).bitmap

    private fun copy(source: Source, input: InputStream): Photo {
        val file = jobs.image(source)
        input.use {
            file.parentFile!!.mkdirs()
            check(file.createNewFile())
            try {
                file.outputStream().use { out ->
                    it.copyTo(out)
                    out.fd.sync()
                }
                return load(source)
            } catch (e: Exception) {
                file.delete()
                file.parentFile?.delete()
                throw e
            }
        }
    }

    fun sample(): Photo {
        val source = Source("sample", "grey-field.png")
        return if (jobs.image(source).exists()) load(source) else copy(source, context.assets.open(source.name))
    }

    fun importPhoto(uri: Uri): Photo {
        val source = Source(UUID.randomUUID().toString(), name(uri) ?: "Slab photo")
        return copy(source, checkNotNull(resolver.openInputStream(uri)))
    }

    fun pdf(uri: Uri, choice: Choice, photo: Photo): String {
        photo.checkLayout(choice.job)
        checkNotNull(resolver.openOutputStream(uri, "wt")).use { writeSheet(choice, photo, fonts, it) }
        return name(uri) ?: "Layout PDF"
    }
}
