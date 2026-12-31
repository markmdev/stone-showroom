package dev.nowotarski.stoneshowroom.content

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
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
import dev.nowotarski.stoneshowroom.layout.Layout
import dev.nowotarski.stoneshowroom.platform.LaunchActivity
import kotlinx.coroutines.launch

internal val paper = Color(0xfffafaf7)
internal val ink = Color(0xff172d2a)
internal val quiet = Color(0xff485c56)
internal val green = Color(0xff006455)
internal val amber = Color(0xffa83c10)
internal val wash = Color(0xffe6ece8)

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
        modifier.height(58.dp).clip(RoundedCornerShape(18.dp))
            .background(if (strong) green else wash)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Label(title, 21, if (strong) Color.White else if (enabled) ink else quiet.copy(alpha = .58f), true)
    }
}

@Composable
internal fun Plan(photo: Photo, layout: Layout?, modifier: Modifier, active: Boolean = false) {
    Canvas(modifier) {
        val margin = size.width * .012f
        drawContext.canvas.nativeCanvas.drawPlan(
            photo, layout, android.graphics.RectF(margin, margin, size.width - margin, size.height - margin),
            size.width / 38f, active
        )
    }
}

@Composable
private fun Field(title: String, value: String, enabled: Boolean, numeric: Boolean = true, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Label(title, 17, quiet, true)
        BasicTextField(
            value,
            { text ->
                if (!numeric) onChange(text.take(28))
                else if (text.matches(Regex("[0-9]*([.,][0-9]*)?")) && text.length <= 12) onChange(text)
            },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(wash)
                .semantics { contentDescription = title }.padding(horizontal = 15.dp, vertical = 13.dp),
            singleLine = true, enabled = enabled,
            textStyle = TextStyle(color = ink, fontSize = 23.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(green),
            keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text)
        )
    }
}

@Composable
private fun PairFields(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.weight(1f)) { first() }
        Box(Modifier.weight(1f)) { second() }
    }
}

@Composable
private fun Inputs(session: Appointment, enabled: Boolean) {
    val input = session.fields
    Column(Modifier.width(356.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Field("Slab ID", input.slab, enabled, false) { session.edit(input.copy(slab = it)) }
        PairFields(
            { Field("Width (mm)", input.width, enabled) { session.edit(input.copy(width = it)) } },
            { Field("Height (mm)", input.height, enabled) { session.edit(input.copy(height = it)) } }
        )
        PairFields(
            { Field("Top length", input.length, enabled) { session.edit(input.copy(length = it)) } },
            { Field("Face depth", input.depth, enabled) { session.edit(input.copy(depth = it)) } }
        )
        PairFields(
            { Field("End drop", input.drop, enabled) { session.edit(input.copy(drop = it)) } },
            { Field("Cut gap", input.gap, enabled) { session.edit(input.copy(gap = it)) } }
        )
    }
}

@Composable
fun Desk(session: Appointment, activity: LaunchActivity) {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf(false) }
    val ready = !session.busy && !opening
    val job = session.trial
    val saved = session.saved
    val savedHere = saved != null && saved.job == job
    Column(
        Modifier.requiredSize(1160.dp, 660.dp).background(paper).padding(34.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Label("Stone Showroom", 34, bold = true)
            Spacer(Modifier.weight(1f))
            if (saved != null && !savedHere) {
                Action("Reopen ${saved.job.slab}", ready, modifier = Modifier.widthIn(max = 350.dp)) { session.restore(saved) }
            }
            Action("Choose slab photo", ready) { activity.choosePhoto() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(38.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val photo = session.photo
                if (photo != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(photo.name, 19, quiet, true, Modifier.weight(1f))
                        Label("${photo.width} × ${photo.height} px", 18, quiet)
                    }
                    Plan(photo, job?.layout, Modifier.fillMaxWidth().height(338.dp))
                }
                val layout = job?.layout
                if (layout != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Label("Top   ${layout.topAt.label()} mm", 19, Color(0xff133e73), true)
                        Label("End   ${layout.endAt.label()} mm", 19, amber, true)
                    }
                } else Label("Use a face-up photo trimmed to the usable rectangle.", 18, quiet)
            }
            Inputs(session, ready && session.photo != null)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val status = when {
                session.busy -> "Working…"
                session.message.isNotEmpty() -> session.message
                savedHere -> "Saved layout   /   Job ${job?.id}"
                else -> "Match the vein around the corner."
            }
            Label(status, 19, if (savedHere) green else quiet, modifier = Modifier.weight(1f))
            if (saved != null && savedHere) {
                session.export?.let { Action("Open PDF", ready) { activity.viewPdf(it.uri) } }
                Action("Export PDF", ready, true) { activity.chooseDestination(saved) }
            }
            Action("View at full size", ready && job != null, !savedHere) {
                scope.launch {
                    opening = true
                    session.message = ""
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
