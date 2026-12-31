package dev.nowotarski.stoneshowroom

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.nowotarski.stoneshowroom.layout.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job as CoroutineJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

data class Export(val name: String, val uri: Uri)

class Appointment(
    private val files: SlabFiles,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate)
) {
    private var opening: CoroutineJob? = null
    private var deskEntry: Draft? = null
    var photo by mutableStateOf<Photo?>(null)
        private set
    var draft by mutableStateOf<Draft?>(null)
        private set
    var choices by mutableStateOf<List<Choice>>(emptyList())
        private set
    val trial get() = draft?.job
    val saved get() = draft?.saved
    val unchanged get() = draft?.unchanged == true
    val hasDeskEdits: Boolean
        get() {
            val current = draft ?: return false
            return if (current.job == null) current !== deskEntry else current.job != deskEntry?.job
        }
    var export by mutableStateOf<Export?>(null)
        private set
    private var pendingExport: Pair<Choice, Photo>? = null
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set

    private fun <T> runFileTask(error: String, work: () -> T, done: (T) -> Unit): CoroutineJob? {
        if (busy) return null
        busy = true
        message = ""
        return scope.launch {
            val result = try {
                withContext(io) { work() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message = error
                return@launch
            } finally {
                busy = false
            }
            done(result)
        }
    }

    private fun afterOpening(action: () -> Unit) {
        scope.launch {
            opening?.join()
            action()
        }
    }

    fun open() {
        var unreadable = false
        opening = runFileTask("Couldn’t open the desk. Choose a slab photo.", {
            val list = files.jobs.list { unreadable = true }
            val latest = list.firstOrNull()
            val image = latest?.let {
                try { files.open(it.job) } catch (_: Exception) { unreadable = true; null }
            }
            Triple(list, image ?: files.sample(), if (image == null) null else latest)
        }) { (list, image, choice) ->
            choices = list
            photo = image
            val sample = Sizes(Mm("3200"), Mm("1590"), Mm("2600"), Mm("650"), Mm("900"), Mm("10"))
            val fresh = Draft(image.source, image.width, image.height, choice)
            startDraft(if (choice == null) fresh.edit("Sample", Measurements.from(sample, fresh.unit)) else fresh)
            if (unreadable) message = "A saved layout couldn’t be read. Check your jobs."
        }
    }

    fun reopen(jobId: String) {
        val choice = choices.first { it.job.id == jobId }
        runFileTask("Couldn’t open that layout. Your current slab is unchanged.", { files.open(choice.job) }) {
            photo = it
            startDraft(Draft(it.source, it.width, it.height, choice))
        }
    }

    suspend fun thumbnail(source: Source): Bitmap? = withContext(io) {
        try { files.thumbnail(source) } catch (_: Exception) { null }
    }

    fun importPhoto(uri: Uri) = afterOpening {
        runFileTask("Choose a readable JPEG or PNG.", { files.importPhoto(uri) }) {
            photo = it
            startDraft(Draft(it.source, it.width, it.height, unit = draft?.unit ?: MeasureUnit.MM))
        }
    }

    private fun startDraft(value: Draft) {
        deskEntry = value
        edit(value)
    }

    fun edit(value: Draft) {
        draft = value
        export = null
        message = ""
    }

    fun show(layout: Layout) = edit(checkNotNull(draft).place(layout))

    fun save(after: () -> Unit = {}) {
        val choice = Choice(checkNotNull(trial), ZonedDateTime.now())
        runFileTask("Couldn’t save. Your previous choice is safe.", {
            files.jobs.save(choice)
        }) {
            choices = listOf(choice) + choices.filterNot { it.job.id == choice.job.id }
            startDraft(checkNotNull(draft).restore(choice))
            message = "Layout saved"
            after()
        }
    }

    fun beginExport(choice: Choice) {
        pendingExport = choice to checkNotNull(photo)
        export = null
        message = ""
    }

    fun finishExport(uri: Uri?) {
        val request = pendingExport
        pendingExport = null
        if (uri == null) return
        afterOpening {
            if (request == null) {
                message = "Export interrupted. Choose the saved layout again."
                return@afterOpening
            }
            val (choice, image) = request
            runFileTask("Couldn’t write the PDF. Choose another location.", { files.pdf(uri, choice, image) }) {
                if (trial == choice.job) export = Export(it, uri)
                message = "Saved $it"
            }
        }
    }
}
