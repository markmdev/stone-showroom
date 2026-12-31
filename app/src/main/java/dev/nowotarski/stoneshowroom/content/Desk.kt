package dev.nowotarski.stoneshowroom.content

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import dev.nowotarski.stoneshowroom.*
import dev.nowotarski.stoneshowroom.layout.*
import dev.nowotarski.stoneshowroom.platform.LaunchActivity
import kotlinx.coroutines.launch
import java.math.RoundingMode
import java.time.format.DateTimeFormatter

internal val paper = Color(0xfffafaf7)
internal val ink = Color(0xff172d2a)
internal val quiet = Color(0xff485c56)
internal val green = Color(0xff006455)
internal val amber = Color(0xffa83c10)
internal val blue = Color(0xff133e73)
internal val wash = Color(0xffe6ece8)
internal val shape = RoundedCornerShape(15.dp)

@Composable
internal fun Label(text: String, size: Int, color: Color = ink, bold: Boolean = false, modifier: Modifier = Modifier) {
    BasicText(
        text, modifier, style = TextStyle(
            color = color, fontSize = size.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
        ), maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

@Composable
internal fun Action(
    title: String, enabled: Boolean = true, primary: Boolean = false,
    modifier: Modifier = Modifier, onClick: () -> Unit
) {
    val strong = primary && enabled
    Box(
        modifier.height(58.dp).clip(shape).background(if (strong) green else wash)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 17.dp), contentAlignment = Alignment.Center
    ) {
        Label(title, 21, if (strong) Color.White else if (enabled) ink else quiet.copy(alpha = .64f), true)
    }
}

private fun area(w: Float, h: Float): RectF {
    val margin = w * .012f
    return RectF(margin, margin, w - margin, h - margin)
}

@Composable
internal fun Plan(photo: Photo, layout: Layout?, modifier: Modifier, active: Face? = null) {
    Canvas(modifier) {
        drawContext.canvas.nativeCanvas.drawPlan(
            photo, layout, area(size.width, size.height), size.width / 38f, active
        )
    }
}

@Composable
private fun Placement(session: Appointment, photo: Photo, enabled: Boolean, modifier: Modifier) {
    var active by remember { mutableStateOf<Face?>(null) }
    val gesture = Modifier.pointerInput(session, photo, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            val draft = session.draft ?: return@awaitEachGesture
            val base = draft.layout ?: return@awaitEachGesture
            val frame = PlanFrame(
                area(size.width.toFloat(), size.height.toFloat()),
                base.sizes.width.toFloat(), base.sizes.height.toFloat()
            )
            val face = Face.entries.firstOrNull {
                frame.box(base.cut(it)).contains(down.position.x, down.position.y)
            } ?: return@awaitEachGesture
            down.consume()
            val origin = base.cut(face).origin
            var current = base
            active = face
            var released = false
            try {
                released = drag(down.id) { change ->
                    val delta = change.position - down.position
                    fun mm(px: Float) = (px / frame.scale).toBigDecimal().setScale(3, RoundingMode.HALF_UP)
                    current = current.move(face, Origin(origin.x + mm(delta.x), origin.y + mm(delta.y)))
                    session.show(current)
                    change.consume()
                }
            } finally {
                if (!released && session.photo === photo) session.edit(draft)
                active = null
            }
        }
    }
    Plan(photo, session.draft?.layout, modifier.then(gesture), active)
}

@Composable
private fun Field(
    title: String, value: String, enabled: Boolean, modifier: Modifier = Modifier,
    color: Color = quiet, numeric: Boolean = true, onChange: (String) -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(title, 17, color, true)
        BasicTextField(
            value,
            { text -> if (text.length <= (if (numeric) 24 else 36) || text.length < value.length) onChange(text) },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(wash)
                .semantics { contentDescription = title }.padding(horizontal = 12.dp, vertical = 11.dp),
            singleLine = true, enabled = enabled,
            textStyle = TextStyle(color = ink, fontSize = 22.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(green),
            keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text)
        )
    }
}

@Composable
private fun RowScope.Measure(
    title: String, value: Reading, enabled: Boolean, unit: MeasureUnit, color: Color = quiet,
    change: (Reading) -> Unit
) {
    Field(title, value.text, enabled, Modifier.weight(1f), color) { text -> unit.read(text)?.let(change) }
}

@Composable
private fun Inputs(session: Appointment, draft: Draft, enabled: Boolean) {
    val input = draft.fields
    val unit = draft.unit
    fun update(value: Measurements) = session.edit(draft.edit(values = value))
    Column(Modifier.width(356.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Measurements", 21, ink, true, Modifier.weight(1f))
            Row(Modifier.clip(shape).background(wash)) {
                for (option in MeasureUnit.entries) {
                    val selected = option == unit
                    Box(
                        Modifier.size(66.dp, 47.dp).clip(shape).background(if (selected) green else wash)
                            .clickable(enabled, role = Role.RadioButton) { session.edit(draft.convert(option)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Label(option.symbol, 20, if (selected) Color.White else ink, true)
                    }
                }
            }
        }
        Field("Slab ID", draft.slab, enabled, numeric = false) { session.edit(draft.edit(name = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Measure("Slab width", input.width, enabled, unit) { update(input.copy(width = it)) }
            Measure("Slab height", input.height, enabled, unit) { update(input.copy(height = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Measure("Top length", input.length, enabled, unit) { update(input.copy(length = it)) }
            Measure("Face depth", input.depth, enabled, unit) { update(input.copy(depth = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Measure("End drop", input.drop, enabled, unit) { update(input.copy(drop = it)) }
            Measure("Cut gap", input.gap, enabled, unit) { update(input.copy(gap = it)) }
        }
    }
}

@Composable
private fun Origins(session: Appointment, draft: Draft, ready: Boolean) {
    val at = draft.positions
    fun move(value: Positions) = session.edit(draft.place(value))
    val enabled = ready && draft.canPlace
    val unit = draft.unit
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Measure("Top X", at.tx, enabled, unit, blue) { move(at.copy(tx = it)) }
        Measure("Top Y", at.ty, enabled, unit, blue) { move(at.copy(ty = it)) }
        Spacer(Modifier.width(3.dp))
        Measure("End X", at.ex, enabled, unit, amber) { move(at.copy(ex = it)) }
        Measure("End Y", at.ey, enabled, unit, amber) { move(at.copy(ey = it)) }
    }
}

internal class DeskSwitch(private val session: Appointment) {
    private var pending by mutableStateOf<(() -> Unit)?>(null)
    val confirming get() = pending != null

    fun request(action: () -> Unit) {
        if (session.busy || confirming) return
        if (session.hasDeskEdits) {
            session.message = ""
            pending = action
        } else action()
    }

    fun keepEditing() {
        pending = null
    }

    fun proceed() {
        val action = pending ?: return
        pending = null
        action()
    }

    fun save() {
        if (confirming && session.trial != null) session.save(::proceed)
    }
}

@Composable
internal fun ConfirmLayout(
    session: Appointment, ready: Boolean, canSave: Boolean, detail: String,
    save: () -> Unit, discard: () -> Unit, keep: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(paper).padding(36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Label(session.draft?.slab.orEmpty().ifBlank { "New job" }, 22, quiet, true)
        Label("Save this layout?", 35, bold = true)
        Label(
            when {
                session.busy -> "Saving…"
                session.message.isNotEmpty() -> session.message
                else -> detail
            }, 20, quiet
        )
        Spacer(Modifier.weight(1f))
        Action("Save", ready && canSave, true, Modifier.fillMaxWidth(), save)
        Action("Discard changes", ready, modifier = Modifier.fillMaxWidth(), onClick = discard)
        Action("Keep editing", ready, modifier = Modifier.fillMaxWidth(), onClick = keep)
    }
}

@Composable
private fun Jobs(session: Appointment, switch: DeskSwitch, close: () -> Unit) {
    BackHandler(onBack = close)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Saved jobs", 32, bold = true, modifier = Modifier.weight(1f))
        Action("Back to slab", onClick = close)
    }
    LazyColumn(Modifier.fillMaxWidth().height(515.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(session.choices, key = { it.job.id }) { choice ->
            val job = choice.job
            val thumbnail by produceState<Bitmap?>(null, job.source) { value = session.thumbnail(job.source) }
            Row(
                Modifier.fillMaxWidth().clip(shape).background(wash)
                    .clickable(role = Role.Button) {
                        close()
                        switch.request { session.reopen(job.id) }
                    }.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(176.dp, 92.dp)) {
                    thumbnail?.let { Image(it.asImageBitmap(), job.source.name, Modifier.fillMaxSize()) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label(job.slab, 25, bold = true)
                    Label("Job ${job.id}   /   ${job.source.name}", 18, quiet)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val sizes = job.layout.sizes
                    Label("${job.unit.format(sizes.length)} × ${job.unit.format(sizes.depth)} ${job.unit.symbol} top", 20, green, true)
                    Label(choice.date.format(DateTimeFormatter.ofPattern("dd MMM yyyy   HH:mm")), 18, quiet)
                }
            }
        }
    }
}

@Composable
private fun Mark() {
    Canvas(Modifier.size(40.dp)) {
        val w = size.width
        drawLine(green, Offset(.05f*w, .14f*w), Offset(.85f*w, .14f*w), .16f*w)
        drawLine(green, Offset(.85f*w, .06f*w), Offset(.85f*w, .91f*w), .16f*w)
        drawLine(amber, Offset(.25f*w, .42f*w), Offset(.57f*w, .42f*w), .11f*w)
        drawLine(amber, Offset(.57f*w, .36f*w), Offset(.57f*w, .73f*w), .11f*w)
    }
}

@Composable
fun Desk(session: Appointment, activity: LaunchActivity) {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf(false) }
    var chooser by remember { mutableStateOf(false) }
    val switch = remember(session) { DeskSwitch(session) }
    val ready = !session.busy && !opening
    val draft = session.draft
    val saved = session.saved
    val photo = session.photo
    Column(
        Modifier.requiredSize(1160.dp, 660.dp).background(paper).padding(horizontal = 31.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (switch.confirming) {
            BackHandler { if (ready) switch.keepEditing() }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(620.dp, 526.dp)) {
                    ConfirmLayout(
                        session, ready, canSave = session.trial != null,
                        detail = draft?.issue?.ifEmpty { "Discard to continue without saving these changes." }.orEmpty(),
                        save = switch::save, discard = switch::proceed, keep = switch::keepEditing
                    )
                }
            }
            return@Column
        }
        if (chooser) {
            Jobs(session, switch) { chooser = false }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Mark()
            Label("Stone Showroom", 32, bold = true)
            Label(saved?.let { "Job ${it.job.id}" } ?: "New job", 18, quiet, modifier = Modifier.weight(1f))
            Action("Saved jobs  ${session.choices.size}", ready && session.choices.isNotEmpty()) { chooser = true }
            Action("Choose slab photo", ready) { switch.request(activity::choosePhoto) }
        }
        if (photo != null && draft != null) {
            Row(Modifier.fillMaxWidth().height(448.dp), horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Label(photo.source.name, 18, quiet, true, Modifier.weight(1f))
                        draft.layout?.let {
                            val strip = it.sizes.height - maxOf(it.top.back, it.end.back)
                            if (strip.signum() > 0) {
                                Label("Below cuts   ${draft.unit.format(strip)} ${draft.unit.symbol}", 17, green)
                            }
                        }
                        Label("${photo.width} × ${photo.height} px", 18, quiet)
                        Label("Reset cuts", 18, if (draft.canPlace) green else quiet, true,
                            Modifier.clickable(enabled = ready && draft.canPlace) { session.edit(draft.reset()) }.padding(9.dp))
                    }
                    Placement(session, photo, ready, Modifier.fillMaxWidth().height(322.dp))
                    Origins(session, draft, ready)
                }
                Inputs(session, draft, ready)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val status = when {
                session.busy -> "Working…"
                session.message.isNotEmpty() -> session.message
                draft == null -> ""
                draft.slab.isBlank() -> "Use a face-up photo trimmed to the measured rectangle. Enter a slab ID."
                draft.issue.isNotEmpty() -> draft.issue
                session.unchanged -> "Saved layout"
                else -> "Drag either cut or enter its upper-left position in ${draft.unit.symbol}."
            }
            Label(status, 18, if (draft?.issue?.isNotEmpty() == true) amber else quiet, modifier = Modifier.weight(1f))
            if (session.unchanged && saved != null) {
                session.export?.let { Action("Open PDF", ready) { activity.viewPdf(it.uri) } }
                Action("Export PDF", ready, true) { activity.chooseDestination(saved) }
            } else if (draft?.job != null) {
                Action(if (saved == null) "Save new job" else "Save changes", ready) { session.save() }
            }
            Action("View at full size", ready && draft?.job != null, !session.unchanged) {
                if (opening || session.busy) return@Action
                opening = true
                session.message = ""
                scope.launch {
                    try {
                        if (navigator.openStage(STAGE, StageStyle.Mixed) is OpenStageResult.Allowed) {
                            if (!navigator.minimizeWindowContainer()) {
                                navigator.closeStage()
                                session.message = "Couldn’t hide the desk. Try again."
                            }
                        } else session.message = "The island couldn’t open. Try again."
                    } finally {
                        opening = false
                    }
                }
            }
        }
    }
}
