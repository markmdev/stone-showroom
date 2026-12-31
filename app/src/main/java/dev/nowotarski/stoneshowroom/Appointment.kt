package dev.nowotarski.stoneshowroom

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nowotarski.stoneshowroom.layout.Layout
import dev.nowotarski.stoneshowroom.layout.Mm
import dev.nowotarski.stoneshowroom.layout.Sizes
import dev.nowotarski.stoneshowroom.layout.label
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

data class Photo(val key: String, val name: String, val bitmap: Bitmap, val width: Int, val height: Int)

data class Job(val id: String, val slab: String, val photo: Photo, val layout: Layout)
data class Choice(val job: Job, val date: ZonedDateTime)
data class Export(val name: String, val uri: Uri)

data class Measurements(
    val slab: String,
    val width: String, val height: String,
    val length: String, val depth: String,
    val drop: String, val gap: String
) {
    constructor(slab: String, sizes: Sizes) : this(
        slab, sizes.width.label(), sizes.height.label(), sizes.length.label(),
        sizes.depth.label(), sizes.drop.label(), sizes.gap.label()
    )

    fun parse(): Sizes? {
        fun mm(value: String) = Mm(value.trim().replace(',', '.'))
        return try {
            Sizes(mm(width), mm(height), mm(length), mm(depth), mm(drop), mm(gap))
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

class Appointment(private val files: SlabFiles) {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    var photo by mutableStateOf<Photo?>(null)
        private set
    var fields by mutableStateOf(Measurements("Sample", "3200", "1590", "2600", "650", "900", "10"))
        private set
    var trial by mutableStateOf<Job?>(null)
        private set
    var saved by mutableStateOf<Choice?>(null)
        private set
    var export by mutableStateOf<Export?>(null)
        private set
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set

    private fun <T> runFileTask(error: String, work: () -> T, done: (T) -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try {
                done(withContext(Dispatchers.IO) { work() })
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message = error
            } finally {
                busy = false
            }
        }
    }

    fun open() {
        runFileTask("Couldn’t open the last layout. Choose a slab photo.", {
            val choice = files.read()
            (choice?.job?.photo ?: files.sample()) to choice
        }) { (image, choice) ->
            photo = image
            saved = choice
            if (choice == null) edit(fields) else restore(choice)
        }
    }

    fun importPhoto(uri: Uri) {
        runFileTask("Choose a readable JPEG or PNG.", { files.importPhoto(uri) }) {
            photo = it
            edit(Measurements("", "", "", "", "", "", ""))
        }
    }

    fun restore(choice: Choice) {
        val job = choice.job
        photo = job.photo
        fields = Measurements(job.slab, job.layout.sizes)
        trial = job
        export = null
        message = ""
    }

    fun edit(input: Measurements) {
        fields = input
        export = null
        trial = null
        val image = photo ?: return
        val sizes = fields.parse()
        val initial = sizes?.start()
        message = when {
            sizes == null -> "Enter the usable slab and finished face sizes in mm."
            !sizes.matches(image.width, image.height) -> "Check the slab dimensions against the upright photo."
            initial == null -> "Both pieces won’t fit at this orientation and gap."
            fields.slab.isBlank() -> "Enter a slab ID."
            else -> {
                trial = Job(image.key.take(8).uppercase(), fields.slab.trim(), image, initial)
                ""
            }
        }
        saved?.job?.takeIf { it.photo.key == image.key && fields == Measurements(it.slab, it.layout.sizes) }
            ?.let { trial = it }
    }

    fun show(layout: Layout) {
        trial = checkNotNull(trial).copy(layout = layout)
        message = ""
        export = null
    }

    fun save() {
        val choice = Choice(checkNotNull(trial), ZonedDateTime.now())
        runFileTask("Couldn’t save. Try again.", { files.save(choice) }) {
            saved = choice
            message = "Layout saved"
        }
    }

    fun writePdf(uri: Uri, choice: Choice) {
        runFileTask("Couldn’t write the PDF. Choose another location.", { files.pdf(uri, choice) }) {
            export = Export(it, uri)
            message = "Saved $it"
        }
    }
}
