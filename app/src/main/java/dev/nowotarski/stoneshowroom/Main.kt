package dev.nowotarski.stoneshowroom

import androidx.activity.compose.LocalActivity
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import dev.nowotarski.stoneshowroom.content.Desk
import dev.nowotarski.stoneshowroom.content.Island
import dev.nowotarski.stoneshowroom.platform.LaunchActivity

const val STAGE = "Waterfall"

fun SpatialAppScope.mainApp(appointment: Appointment) {
    DefaultWindowContainer {
        PicoTheme {
            Desk(appointment, LocalActivity.current as LaunchActivity)
        }
    }
    Stage(STAGE) {
        PicoTheme { Island(appointment) }
    }
}
