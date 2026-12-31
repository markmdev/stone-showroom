package dev.nowotarski.stoneshowroom

import android.content.Context
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import dev.nowotarski.stoneshowroom.layout.Layout
import dev.nowotarski.stoneshowroom.layout.Mm
import dev.nowotarski.stoneshowroom.layout.Origin
import dev.nowotarski.stoneshowroom.layout.Sizes
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.math.roundToInt

class SlabFiles(private val context: Context) {
    private val resolver = context.contentResolver
    private val record = AtomicFile(File(context.filesDir, "choice.json"))

    private fun image(key: String) = File(context.filesDir, "$key/photo")

    private fun name(uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun load(key: String, name: String): Photo {
        var width = 0
        var height = 0
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(image(key))) { decoder, info, _ ->
            require(info.mimeType == "image/jpeg" || info.mimeType == "image/png")
            width = info.size.width
            height = info.size.height
            val scale = 4096.0 / maxOf(width, height)
            if (scale < 1) decoder.setTargetSize((width * scale).roundToInt(), (height * scale).roundToInt())
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }
        return Photo(key, name, bitmap, width, height)
    }

    private fun copy(key: String, name: String, input: InputStream): Photo {
        val file = image(key)
        try {
            input.use {
                check(file.parentFile!!.mkdirs())
                file.outputStream().use { out ->
                    it.copyTo(out)
                    out.fd.sync()
                }
            }
            return load(key, name)
        } catch (e: Exception) {
            file.delete()
            file.parentFile?.delete()
            throw e
        }
    }

    fun sample(): Photo {
        val key = "sample"
        val name = "grey-field.png"
        return if (image(key).exists()) load(key, name) else copy(key, name, context.assets.open(name))
    }

    fun importPhoto(uri: Uri): Photo = copy(
        UUID.randomUUID().toString(), name(uri) ?: "Slab photo", checkNotNull(resolver.openInputStream(uri))
    )

    fun save(choice: Choice) {
        val (job, date) = choice
        val (id, slab, photo, layout) = job
        val sizes = layout.sizes
        val data = JSONObject().apply {
            put("job", id)
            put("slab", slab)
            put("image", photo.key)
            put("source", photo.name)
            put("selected", date.toString())
            put("unit", "mm")
            put("width", sizes.width.toPlainString())
            put("height", sizes.height.toPlainString())
            put("length", sizes.length.toPlainString())
            put("depth", sizes.depth.toPlainString())
            put("drop", sizes.drop.toPlainString())
            put("gap", sizes.gap.toPlainString())
            put("tx", layout.topAt.x.toPlainString())
            put("ty", layout.topAt.y.toPlainString())
            put("ex", layout.endAt.x.toPlainString())
            put("ey", layout.endAt.y.toPlainString())
        }.toString().toByteArray()
        val stream = record.startWrite()
        try {
            stream.write(data)
            stream.fd.sync()
            record.finishWrite(stream)
        } catch (e: Exception) {
            record.failWrite(stream)
            throw e
        }
        check(record.readFully().contentEquals(data))
    }

    fun read(): Choice? {
        val bytes = try {
            record.readFully()
        } catch (_: FileNotFoundException) {
            return null
        }
        val data = JSONObject(bytes.decodeToString())
        fun text(key: String) = data.getString(key)
        fun mm(key: String) = Mm(text(key))
        require(text("unit") == "mm")
        val photo = load(text("image"), text("source"))
        val sizes = Sizes(mm("width"), mm("height"), mm("length"), mm("depth"), mm("drop"), mm("gap"))
        require(sizes.matches(photo.width, photo.height))
        val layout = Layout(sizes, Origin(mm("tx"), mm("ty")), Origin(mm("ex"), mm("ey")))
        return Choice(Job(text("job"), text("slab"), photo, layout), ZonedDateTime.parse(text("selected")))
    }

    fun pdf(uri: Uri, choice: Choice): String {
        checkNotNull(resolver.openOutputStream(uri, "wt")).use { writeSheet(choice, it) }
        return name(uri) ?: "Layout PDF"
    }
}
