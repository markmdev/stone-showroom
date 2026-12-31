package dev.nowotarski.stoneshowroom.content

import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.geometry.Offset3D
import dev.nowotarski.stoneshowroom.Appointment
import dev.nowotarski.stoneshowroom.Draft
import dev.nowotarski.stoneshowroom.layout.Layout
import java.io.Closeable
import java.math.RoundingMode
import java.nio.ByteBuffer
import kotlin.math.roundToInt

private fun ByteBuffer.floats(values: FloatArray): Boolean {
    values.forEachIndexed { index, value -> putFloat(index * Float.SIZE_BYTES, value) }
    return true
}

private fun stoneMesh(layout: Layout, depth: Float, height: Float, length: Float): MeshResource {
    val indices = layout.indices()
    val descriptor = RawMeshDescriptorBuilder().use {
        it.streamLayout(RawMeshStreamLayout(bufferSlot = 0, stride = 24))
            .streamLayout(RawMeshStreamLayout(bufferSlot = 1, stride = 8))
            .streamLayout(RawMeshStreamLayout(bufferSlot = 2, stride = 16))
            .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3))
            .streamAttribute(RawMeshStreamAttribute(
                MeshVertexAttribute.NORMAL, MeshVertexAttributeType.FLOAT3, recordByteOffset = 12
            ))
            .streamAttribute(RawMeshStreamAttribute(
                MeshVertexAttribute.UV0, MeshVertexAttributeType.FLOAT2, streamLayoutIndex = 1
            ))
            .streamAttribute(RawMeshStreamAttribute(
                MeshVertexAttribute.COLOR, MeshVertexAttributeType.FLOAT4, streamLayoutIndex = 2
            ))
            .vertexCount(8).indexCount(indices.size).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
            .isDynamic(true)
            .boundingBox(BoundingBox(Vector3(0f, height/2, -length/2), Vector3(depth/2, height/2, length/2)))
            .addSubMesh(0, indices.size, 0, "Faces")
            .build()
    }
    return descriptor.use {
        RawMesh.create(it).use { raw ->
            check(raw.isValid())
            val vertices = layout.vertices()
            val uv = layout.picoUv()
            check(raw.populateVertexBuffer(0) { it.floats(vertices) })
            check(raw.populateVertexBuffer(1) { it.floats(uv) })
            val white = FloatArray(8 * 4) { 1f }
            check(raw.populateVertexBuffer(2) { it.floats(white) })
            check(raw.populateIndicesBuffer { buffer ->
                indices.forEachIndexed { index, value -> buffer.putShort(index * Short.SIZE_BYTES, value) }
                true
            })
            MeshResource.createWithRawMesh(raw, "Waterfall")
        }
    }
}

private fun Entity.place(position: Vector3, angles: EulerAngles = EulerAngles(), scale: Float = 1f) {
    components.set(TransformComponent(position, angles, Vector3(scale, scale, scale)))
}

class Waterfall(private val session: Appointment) : Closeable {
    private val resources = mutableListOf<Resource>()
    private fun <T : Resource> T.own(): T = apply { resources.add(this) }
    private lateinit var space: SpatialViewContent
    private lateinit var island: Entity
    private lateinit var end: Entity
    private lateinit var panel: Entity
    private lateinit var mesh: MeshResource
    private lateinit var endTrim: PhysicallyBasedMaterial
    private var panelScale = 1f
    private var panelX = 0f
    private var initial: Layout? = null
    private var grab = Offset3D.Zero
    private var motion = Offset3D.Zero
    private var next: Layout? = null
    private val frames = Choreographer.getInstance()
    private var pending by mutableStateOf(false)
    private val entry = checkNotNull(session.draft)
    var comparing by mutableStateOf(false)
        private set
    var confirming by mutableStateOf(false)
        private set
    var leaving by mutableStateOf(false)
    var holding by mutableStateOf(false)
        private set
    var expanded by mutableStateOf(false)
        private set
    var rejected by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set
    val moving get() = holding || pending

    private fun material(color: Color4, roughness: Float = .68f) = PhysicallyBasedMaterial.create().own().apply {
        setBaseColor(color)
        setMetallic(0f)
        setRoughness(roughness)
        setCullingMode(MaterialCullingMode.BACK)
    }

    private fun part(position: Vector3, size: Vector3, surface: PhysicallyBasedMaterial) {
        island.addChild(Entity().apply {
            place(position)
            components.set(ModelComponent(MeshResource.createBox(size).own(), surface))
        })
    }

    private fun cabinets(depth: Float, h: Float, length: Float) {
        val thickness = minOf(.026f, h * .04f, length * .04f, depth * .05f)
        val oak = listOf(
            material(Color4(.51f, .336f, .19f, 1f)), material(Color4(.55f, .362f, .215f, 1f)),
            material(Color4(.49f, .306f, .171f, 1f))
        )
        val shade = material(Color4(.125f, .078f, .045f, 1f))
        val pull = material(Color4(.31f, .19f, .097f, 1f))
        val trim = material(Color4(.78f, .75f, .69f, 1f))
        endTrim = material(Color4(.78f, .75f, .69f, 1f))
        val toe = h * .11f
        val body = h - thickness - toe
        val run = length - 2*thickness
        part(Vector3(0f, toe/2, -length/2), Vector3(depth*.73f, toe, run), shade)
        part(Vector3(0f, toe + body/2, -length/2), Vector3(depth*.87f, body, run), shade)
        part(Vector3(0f, h - thickness*.55f, -length/2), Vector3(depth*.998f, thickness, length*.998f), trim)
        part(Vector3(0f, h/2, -thickness*.55f), Vector3(depth*.998f, h*.998f, thickness), endTrim)
        val count = (run/.65f).roundToInt().coerceIn(1, 16)
        val bay = run / count
        for (i in 0 until count) {
            val z = -thickness - (i+.5f)*bay
            for (row in 0..2) {
                val y = toe + (row+.5f)*body/3
                part(Vector3(depth*.451f, y, z), Vector3(depth*.032f, body*.321f, bay*.99f), oak[(i + row) % oak.size])
                part(Vector3(depth*.48f, y + body*.094f, z), Vector3(depth*.027f, body*.018f, bay*.29f), pull)
            }
        }
    }

    fun attach(content: SpatialViewContent, board: Entity, boardMeters: Float) {
        val job = checkNotNull(session.trial)
        val sizes = job.layout.sizes
        val depth = sizes.depth.toFloat()/1000
        val h = sizes.drop.toFloat()/1000
        val length = sizes.length.toFloat()/1000
        space = content
        island = Entity().apply { place(Vector3(.11f, 0f, -1.18f), EulerAngles(yaw = -25f)) }
        val texture = TextureResource.create(checkNotNull(session.photo).bitmap).own()
        val stone = material(Color4(1f, 1f, 1f, 1f), .46f)
        val sampler = MaterialTextureSampler().apply {
            sWrapMode = SamplerWrapMode.CLAMP_TO_EDGE
            tWrapMode = SamplerWrapMode.CLAMP_TO_EDGE
        }
        stone.setBaseColorTextureParameter(MaterialTextureParameter(texture, sampler, uvIndex = 0))
        mesh = stoneMesh(job.layout, depth, h, length).own()
        island.components.set(ModelComponent(mesh, stone))
        cabinets(depth, h, length)
        end = Entity().apply {
            setName("Waterfall end")
            place(Vector3(0f, h/2, -.002f))
            components.set(InteractableComponent())
            val shape = ShapeResource.createBox(Vector3(depth, h, .006f)).own()
            components.set(CollisionComponent(listOf(shape), PhysicsMaterialResource().own()))
        }
        island.addChild(end)
        panel = board
        panelScale = .68f / boardMeters
        panelX = -depth/2 - .435f
        positionBoard()
        island.addChild(panel)
        space.addEntity(island)
        ready = true
    }

    private fun positionBoard() {
        val scale = if (expanded) 1.33f else 1f
        panel.place(
            Vector3(panelX - .31f*(scale-1f), 1.03f, .12f),
            EulerAngles(pitch = -18f, yaw = 48f), panelScale * scale
        )
    }

    fun expand() {
        expanded = !expanded
        positionBoard()
    }

    val interactive get() = ready && !session.busy && !leaving && !confirming && !comparing

    fun targets(entity: Entity) = interactive && entity.id == end.id

    fun compare(hold: Boolean) {
        if (!ready || hold == comparing || moving) return
        if (hold && !interactive) return
        val job = session.draft?.view(hold) ?: return
        if (upload(job.layout)) comparing = hold
    }

    fun interrupt() {
        if (!ready) return
        release(cancel = true)
        compare(false)
    }

    fun confirm(value: Boolean) {
        confirming = value
    }

    fun discarded(): Draft = checkNotNull(session.draft).discard(entry)

    fun start(point: Offset3D) {
        if (!interactive || moving) return
        initial = session.trial?.layout
        grab = point
        motion = Offset3D.Zero
        holding = true
        endTrim.setBaseColor(Color4(.92f, .29f, .065f, 1f))
    }

    fun move(delta: Offset3D) {
        val base = initial ?: return
        motion += delta
        fun local(p: Offset3D) = space.convertPosition(Vector3(p.x, p.y, p.z), ViewCoordinateSpace.Local, island)
        val displacement = local(grab + motion) - local(grab)
        fun mm(meters: Float) = (1000.0 * meters).toBigDecimal().setScale(3, RoundingMode.HALF_UP)
        val current = next ?: checkNotNull(session.trial).layout
        schedule(current.pull(base.endAt, right = mm(displacement.x), up = mm(displacement.y)))
    }

    fun release(cancel: Boolean) {
        val base = initial ?: return
        if (cancel) {
            frames.removeFrameCallback(present)
            next = null
            pending = false
            if (upload(base)) session.show(base)
        }
        initial = null
        holding = false
        endTrim.setBaseColor(Color4(.78f, .75f, .69f, 1f))
    }

    private fun schedule(layout: Layout) {
        next = layout
        if (!pending) {
            pending = true
            frames.postFrameCallback(present)
        }
    }

    private val present = Choreographer.FrameCallback {
        pending = false
        val layout = checkNotNull(next)
        next = null
        if (upload(layout)) session.show(layout)
    }

    private fun upload(layout: Layout): Boolean {
        val uv = layout.picoUv()
        rejected = !mesh.updateRawMeshVertexBuffer(1) { it.floats(uv) }
        if (rejected) session.message = "Couldn’t update the stone. Drag again."
        else session.message = ""
        return !rejected
    }

    override fun close() {
        frames.removeFrameCallback(present)
        if (ready) {
            ready = false
            initial?.let { session.show(it) }
            initial = null
            space.removeEntity(island)
        }
        resources.asReversed().forEach { it.close() }
        resources.clear()
    }
}
