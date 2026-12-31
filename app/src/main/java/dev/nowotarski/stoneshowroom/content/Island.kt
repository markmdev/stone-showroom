package dev.nowotarski.stoneshowroom.content

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import dev.nowotarski.stoneshowroom.Appointment
import kotlinx.coroutines.launch

@Composable
fun Island(session: Appointment) {
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val scene = remember { Waterfall(session) }
    val panelWidth = 620.dp
    val boardSize = panelSize(panelWidth, 526.dp)
    val boardMeters = LocalPhysicalLengthConverter.current.dpToLength(panelWidth, LengthUnit.Meters)
    var leaving by remember { mutableStateOf(false) }
    val done: () -> Unit = {
        if (!leaving && !session.busy && !scene.moving) {
            scope.launch {
                leaving = true
                if (navigator.restoreWindowContainer("SlabDesk")) navigator.closeStage()
                else {
                    session.message = "Couldn’t restore the desk. Try again."
                    leaving = false
                }
            }
        }
    }
    BackHandler(onBack = done)
    DisposableEffect(scene) { onDispose { scene.close() } }
    SpatialView(
        modifier = Modifier.fillMaxSize().pointerInput(scene) {
            detectSpatialDragGesture(
                context = context,
                targetedToEntity = TargetEntity.any { scene.targets(it) },
                onDragStart = { location, _ -> scene.start(location) },
                onDragEnd = { scene.release(cancel = false) },
                onDragCancel = { scene.release(cancel = true) },
                onDrag = { scene.move(it.dragAmount) }
            )
        },
        attachments = {
            AttachmentPanel("slab", size = boardSize) {
                Board(session, scene, leaving, done)
            }
        }
    ) { content, attachments ->
        scene.attach(content, checkNotNull(attachments.entity("slab")), boardMeters)
    }
}

@Composable
private fun Board(session: Appointment, scene: Waterfall, leaving: Boolean, done: () -> Unit) {
    val job = session.trial ?: return
    val saved = session.saved?.job == job
    val enabled = scene.ready && !scene.moving && !session.busy && !leaving
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(paper).padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(job.slab, 28, bold = true, modifier = Modifier.weight(1f))
            Label(if (scene.expanded) "Reduce  ↙" else "Enlarge  ↗", 20, green, true,
                Modifier.clickable(enabled = enabled) { scene.expand() }.padding(8.dp))
        }
        Plan(job.photo, job.layout, Modifier.fillMaxWidth().height(288.dp).clickable(enabled = enabled) {
            scene.expand()
        }, scene.holding)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Label("Top   ${job.layout.topAt.label()} mm", 19, quiet, true)
            Label("End   ${job.layout.endAt.label()} mm", 19, amber, true)
        }
        Label(when {
            session.message.isNotEmpty() -> session.message
            scene.holding -> "Moving the end cut"
            else -> "Pinch the upright face and slide the grain."
        }, 19, quiet)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Action(if (saved) "Saved" else "Save", enabled && !saved && !scene.rejected, true,
                Modifier.weight(1f)) { session.save() }
            Action("Done", enabled, saved, Modifier.weight(1f), done)
        }
    }
}
