package dev.nowotarski.stoneshowroom

import dev.nowotarski.stoneshowroom.layout.*
import org.json.JSONObject
import java.time.ZonedDateTime
import java.util.UUID

data class Source(val key: String, val name: String) {
    init {
        require(key == "sample" || key == UUID.fromString(key).toString())
    }
}

data class Job(
    val id: String, val slab: String, val source: Source, val layout: Layout, val unit: MeasureUnit
) {
    init {
        require(id.matches(Regex("[A-F0-9]{8,32}|SAMPLE")))
        require(slab.isNotBlank())
    }

    fun matches(image: Source, name: String, sizes: Sizes) =
        source == image && slab == name.trim() && layout.sizes == sizes
}

data class Choice(val job: Job, val date: ZonedDateTime) {
    fun encode(): ByteArray {
        val sizes = job.layout.sizes
        return JSONObject().apply {
            put("job", job.id)
            put("slab", job.slab)
            put("image", job.source.key)
            put("source", job.source.name)
            put("selected", date.toString())
            put("unit", job.unit.symbol)
            put("width", sizes.width.label())
            put("height", sizes.height.label())
            put("length", sizes.length.label())
            put("depth", sizes.depth.label())
            put("drop", sizes.drop.label())
            put("gap", sizes.gap.label())
            put("tx", job.layout.top.left.label())
            put("ty", job.layout.top.front.label())
            put("ex", job.layout.end.left.label())
            put("ey", job.layout.end.front.label())
        }.toString().toByteArray()
    }

    companion object {
        fun decode(bytes: ByteArray): Choice {
            val data = JSONObject(bytes.decodeToString())
            fun text(key: String) = data.getString(key)
            fun mm(key: String) = Mm(text(key)).stripTrailingZeros()
            val source = Source(text("image"), text("source"))
            val sizes = Sizes(mm("width"), mm("height"), mm("length"), mm("depth"), mm("drop"), mm("gap"))
            val layout = Layout(sizes, Origin(mm("tx"), mm("ty")), Origin(mm("ex"), mm("ey")))
            val unit = MeasureUnit.entries.single { it.symbol == text("unit") }
            return Choice(Job(text("job"), text("slab"), source, layout, unit), ZonedDateTime.parse(text("selected")))
        }
    }
}
