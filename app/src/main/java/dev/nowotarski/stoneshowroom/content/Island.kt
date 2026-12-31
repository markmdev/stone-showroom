package dev.nowotarski.stoneshowroom.content

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import dev.nowotarski.stoneshowroom.Appointment
import dev.nowotarski.stoneshowroom.Draft
import dev.nowotarski.stoneshowroom.layout.Face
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
    fun leave(discard: Draft? = null) {
        if (scene.leaving || !scene.ready) return
        scene.leaving = true
        scope.launch {
            if (navigator.restoreWindowContainer("SlabDesk")) {
                if (discard != null) session.edit(discard)
                navigator.closeStage()
            } else {
                session.message = "Couldn’t restore the desk. Try again."
                scene.leaving = false
            }
        }
    }
    fun done() {
        if (scene.leaving || session.busy || !scene.ready) return
        when {
            scene.comparing || scene.moving -> scene.interrupt()
            scene.confirming -> scene.confirm(false)
            session.unchanged -> leave()
            else -> scene.confirm(true)
        }
    }
    BackHandler { done() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(scene, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) scene.interrupt()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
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
                if (scene.confirming) {
                    Confirm(session, scene, { session.save { leave() } }, { leave(scene.discarded()) })
                } else {
                    Board(session, scene) { done() }
                }
            }
        }
    ) { content, attachments ->
        scene.attach(content, checkNotNull(attachments.entity("slab")), boardMeters)
    }
}

@Composable
private fun Confirm(session: Appointment, scene: Waterfall, save: () -> Unit, discard: () -> Unit) {
    val ready = !session.busy && !scene.leaving
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(paper).padding(36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Label(session.trial?.slab.orEmpty(), 22, quiet, true)
        Label("Save this layout?", 35, bold = true)
        Label(
            when {
                session.busy -> "Saving…"
                session.message.isNotEmpty() -> session.message
                session.saved == null -> "Discard to return to the layout you brought in."
                else -> "Discard to return to your saved cuts."
            }, 20, quiet
        )
        Spacer(Modifier.weight(1f))
        Action("Save", ready && !scene.rejected, true, Modifier.fillMaxWidth(), save)
        Action("Discard changes", ready, modifier = Modifier.fillMaxWidth(), onClick = discard)
        Action("Keep editing", ready, modifier = Modifier.fillMaxWidth()) { scene.confirm(false) }
    }
}

@Composable
private fun Compare(scene: Waterfall, enabled: Boolean, modifier: Modifier) {
    val active = scene.comparing
    val background = if (active) blue else wash
    val foreground = if (active) Color.White else if (enabled) ink else quiet.copy(alpha = .64f)
    Box(
        modifier.height(58.dp).clip(shape).background(background).semantics { role = Role.Button }
            .pointerInput(scene, enabled) {
                if (enabled) detectTapGestures(onPress = {
                    scene.compare(true)
                    try { tryAwaitRelease() } finally { scene.compare(false) }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Label(if (active) "Saved view" else "Compare", 21, foreground, true)
    }
}

@Composable
private fun Board(session: Appointment, scene: Waterfall, done: () -> Unit) {
    val job = session.draft?.view(scene.comparing) ?: return
    val photo = session.photo ?: return
    val enabled = scene.interactive && !scene.moving
    val saved = session.unchanged
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(paper).padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(job.slab, 28, bold = true, modifier = Modifier.weight(1f))
            Label(if (scene.expanded) "Reduce  ↙" else "Enlarge  ↗", 20, green, true,
                Modifier.clickable(enabled = enabled) { scene.expand() }.padding(8.dp))
        }
        Plan(photo, job.layout, Modifier.fillMaxWidth().height(288.dp).clickable(enabled = enabled) {
            scene.expand()
        }, if (scene.holding) Face.END else null)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Label("Top   ${job.unit.caption(job.layout.topAt)}", 18, blue, true, Modifier.weight(1f))
            Label("End   ${job.unit.caption(job.layout.endAt)}", 18, amber, true, Modifier.weight(1f))
        }
        Label(when {
            session.message.isNotEmpty() -> session.message
            scene.comparing -> "Saved cuts   /   Release to return to your trial."
            scene.holding -> "Moving the end cut"
            session.saved != null && !saved -> "Hold Compare to see the saved cut."
            else -> "↔  ↕   Pinch the upright face and slide the grain."
        }, 19, quiet)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action(if (saved) "Saved" else "Save", enabled && !saved && !scene.rejected, true,
                Modifier.weight(1f)) { session.save() }
            Compare(scene, session.saved != null && (enabled || scene.comparing), Modifier.weight(1f))
            Action("Done", enabled, saved, Modifier.weight(1f), done)
        }
    }
}
