package dev.nowotarski.stoneshowroom.platform

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import dev.nowotarski.stoneshowroom.Choice

class LaunchActivity : SpatialLaunchActivity() {
    private val appointment get() = (application as SpatialApplication).appointment
    private val open = registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) result.data?.data?.let(appointment::importPhoto)
    }
    private val create = registerForActivityResult(StartActivityForResult()) { result ->
        val choice = appointment.saved
        if (result.resultCode == RESULT_OK && choice != null) {
            result.data?.data?.let { appointment.writePdf(it, choice) }
        }
    }

    private fun offer(action: () -> Unit) {
        try {
            action()
        } catch (_: ActivityNotFoundException) {
            appointment.message = "No app on this device can open this file type."
        }
    }

    fun choosePhoto() = offer {
        open.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png"))
        })
    }

    fun chooseDestination(choice: Choice) = offer {
        create.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_TITLE, "Layout-${choice.job.id}-${choice.date.toLocalDate()}.pdf")
        })
    }

    fun viewPdf(uri: Uri) = offer {
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }
}
