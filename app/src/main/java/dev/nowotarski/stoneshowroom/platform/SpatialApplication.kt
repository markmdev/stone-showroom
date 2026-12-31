package dev.nowotarski.stoneshowroom.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import dev.nowotarski.stoneshowroom.Appointment
import dev.nowotarski.stoneshowroom.SlabFiles
import dev.nowotarski.stoneshowroom.mainApp

class SpatialApplication : Application() {
    val appointment by lazy { Appointment(SlabFiles(this)) }

    override fun onCreate() {
        super.onCreate()
        launch { mainApp(appointment) }
        appointment.open()
    }
}
