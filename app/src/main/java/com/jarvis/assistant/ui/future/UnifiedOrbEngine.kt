package com.jarvis.assistant.ui.future

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAU = (PI * 2.0).toFloat()

data class OrbMemoryNode(val title: String, val detail: String)

private data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun len() = sqrt(x * x + y * y + z * z)
    fun unit(): Vec3 {
        val l = len()
        return if (l > 1e-6f) Vec3(x / l, y / l, z / l) else Vec3(0f, 1f, 0f)
    }
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
}

private data class ProjectedNode(val node: OrbMemoryNode, val x: Float, val y: Float)

private fun rnd(i: Int): Float {
    val v = sin(i * 127.1 + 3.0) * 43758.5453
    return (v - floor(v)).toFloat()
}

private fun smoothstep(a: Float, b: Float, x: Float): Float {
    val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return k * k * (3f - 2f * k)
}

private fun spherePoint(i: Int, n: Int): Vec3 {
    val y = 1f - 2f * (i + 0.5f) / max(1, n)
    val s = sqrt(max(0f, 1f - y * y))
    val a = i * 2.39996f
    return Vec3(cos(a) * s, y, sin(a) * s)
}

private fun tiltVec(v: Vec3, a: Float, b: Float): Vec3 {
    val ca = cos(a); val sa = sin(a)
    val cb = cos(b); val sb = sin(b)
    val y1 = v.y * ca - v.z * sa
    val z1 = v.y * sa + v.z * ca
    return Vec3(v.x * cb - y1 * sb, v.x * sb + y1 * cb, z1)
}

private fun buildIcoPlates(): List<Triple<Vec3, Vec3, Vec3>> {
    val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
    val ico = listOf(
        Vec3(-1f, phi, 0f), Vec3(1f, phi, 0f), Vec3(-1f, -phi, 0f), Vec3(1f, -phi, 0f),
        Vec3(0f, -1f, phi), Vec3(0f, 1f, phi), Vec3(0f, -1f, -phi), Vec3(0f, 1f, -phi),
        Vec3(phi, 0f, -1f), Vec3(phi, 0f, 1f), Vec3(-phi, 0f, -1f), Vec3(-phi, 0f, 1f),
    ).map { it.unit() }
    val idx = listOf(
        Triple(0, 11, 5), Triple(0, 5, 1), Triple(0, 1, 7), Triple(0, 7, 10), Triple(0, 10, 11),
        Triple(1, 5, 9), Triple(5, 11, 4), Triple(11, 10, 2), Triple(10, 7, 6), Triple(7, 1, 8),
        Triple(3, 9, 4), Triple(3, 4, 2), Triple(3, 2, 6), Triple(3, 6, 8), Triple(3, 8, 9),
        Triple(4, 9, 5), Triple(2, 4, 11), Triple(6, 2, 10), Triple(8, 6, 7), Triple(9, 8, 1),
    )
    return idx.flatMap { (i0, i1, i2) ->
        val a = ico[i0]; val b = ico[i1]; val c = ico[i2]
        val x = (a + b).unit(); val y = (b + c).unit(); val z = (c + a).unit()
        listOf(Triple(a, x, z), Triple(x, b, y), Triple(z, y, c), Triple(x, y, z))
    }
}

private fun buildGeoLattice(): Pair<List<Vec3>, List<Pair<Int, Int>>> {
    val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
    val nodes = mutableListOf(
        Vec3(-1f, phi, 0f), Vec3(1f, phi, 0f), Vec3(-1f, -phi, 0f), Vec3(1f, -phi, 0f),
        Vec3(0f, -1f, phi), Vec3(0f, 1f, phi), Vec3(0f, -1f, -phi), Vec3(0f, 1f, -phi),
        Vec3(phi, 0f, -1f), Vec3(phi, 0f, 1f), Vec3(-phi, 0f, -1f), Vec3(-phi, 0f, 1f),
    ).map { it.unit() }.toMutableList()
    for (i in 0 until 12) {
        for (j in i + 1 until 12) {
            if (abs((nodes[i] - nodes[j]).len() - 1.0515f) < 0.06f) {
                nodes += (nodes[i] + nodes[j]).unit()
            }
        }
    }
    val edges = mutableListOf<Pair<Int, Int>>()
    for (i in nodes.indices) {
        for (j in i + 1 until nodes.size) {
            if ((nodes[i] - nodes[j]).len() < 0.65f) edges += i to j
        }
    }
    return nodes to edges
}

private fun buildWireBrain(): Pair<List<Vec3>, List<Pair<Int, Int>>> {
    val count = 170
    val pts = (0 until count).map { i ->
        val d = spherePoint(i, count)
        val fold = 1f + 0.13f * sin(d.x * 13f + sin(d.y * 8f) * 2.2f) * sin(d.z * 11f + sin(d.x * 6f) * 1.8f)
        val signX = if (d.x >= 0f) 1f else -1f
        Vec3(d.x * 0.68f * fold + signX * 0.04f, max(d.y, -0.45f) * 0.62f * fold + 0.06f, d.z * 0.86f * fold)
    }
    val edges = mutableListOf<Pair<Int, Int>>()
    for (i in pts.indices) {
        val pi = pts[i]
        var b0 = -1; var d0 = Float.MAX_VALUE
        var b1 = -1; var d1 = Float.MAX_VALUE
        var b2 = -1; var d2 = Float.MAX_VALUE
        for (j in pts.indices) {
            if (j == i) continue
            val pj = pts[j]
            val dx = pi.x - pj.x; val dy = pi.y - pj.y; val dz = pi.z - pj.z
            val dSq = dx * dx + dy * dy + dz * dz
            when {
                dSq < d0 -> { b2 = b1; d2 = d1; b1 = b0; d1 = d0; b0 = j; d0 = dSq }
                dSq < d1 -> { b2 = b1; d2 = d1; b1 = j; d1 = dSq }
                dSq < d2 -> { b2 = j; d2 = dSq }
            }
        }
        if (b0 > i) edges += i to b0
        if (b1 > i) edges += i to b1
        if (b2 > i) edges += i to b2
    }
    return pts to edges
}

private object OrbGeometryCache {
    @Volatile var plates: List<Triple<Vec3, Vec3, Vec3>>? = null
    @Volatile var geo: Pair<List<Vec3>, List<Pair<Int, Int>>>? = null
    @Volatile var brain: Pair<List<Vec3>, List<Pair<Int, Int>>>? = null

    fun ensurePlates(): List<Triple<Vec3, Vec3, Vec3>> = plates ?: buildIcoPlates().also { plates = it }
    fun ensureGeo(): Pair<List<Vec3>, List<Pair<Int, Int>>> = geo ?: buildGeoLattice().also { geo = it }
    fun ensureBrain(): Pair<List<Vec3>, List<Pair<Int, Int>>> = brain ?: buildWireBrain().also { brain = it }
}

private fun latticePoint(persona: AiPersona, l: Int, u: Float, t: Float, v: Float): Vec3 = when (persona) {
    AiPersona.JARVIS -> {
        val a = u * TAU
        val b = l * 2.4f + t * if (l % 2 == 0) 0.22f else -0.22f
        val q = l * 0.7f + t * 0.16f
        val r = when {
            l < 20 -> 0.95f + v * 0.16f * sin(a * 6f + t * 5f + l)
            l < 26 -> 0.36f + v * 0.16f
            else -> 1.28f
        }
        val x = cos(a) * r
        val y = sin(a) * r * cos(q)
        val z = sin(a) * r * sin(q)
        Vec3(x * cos(b) + z * sin(b), y, z * cos(b) - x * sin(b))
    }
    AiPersona.FRIDAY -> {
        val k = l / 30f
        val a = u * TAU + t * (0.15f + k * 0.22f)
        val r = (0.25f + k) * (1f + (0.18f + v * 0.25f) * sin(u * TAU * 6f + l * 0.35f + t * 2f))
        Vec3(cos(a) * r, sin(a) * r, (k - 0.5f) * 0.9f + 0.12f * sin(u * TAU * 3f - t * 2f + l * 0.2f))
    }
    AiPersona.ULTRON -> {
        val y = 1f - 2f * (l + 0.5f) / 30f
        val s = sqrt(max(0f, 1f - y * y))
        val a = l * 2.39996f + t * 0.28f
        val e = if (floor(u * 9f).toInt() % 2 == 0) -0.13f else 0.13f
        val r = 0.22f + u * (1f + (if (l % 3 == 0) 0.35f else 0f) + v * 0.42f)
        val w = e * sin(u * 3.14f)
        Vec3(cos(a) * s * r + w * sin(a), y * r + w * if (l % 2 == 0) -1f else 1f, sin(a) * s * r - w * cos(a))
    }
    AiPersona.VISION -> {
        val h = u * 2f - 1f
        val a = l / 30f * TAU + h * (if (l % 2 == 0) -2.6f else 2.6f) + t * 0.5f
        val r = 0.12f + h * h * (0.95f + v * 0.3f)
        Vec3(cos(a) * r, h * 1.25f, sin(a) * r)
    }
    AiPersona.EDITH -> {
        val n = (l / 10).coerceAtMost(2)
        val e = l % 10
        val s = listOf(0.42f, 0.78f, 1.12f)[n] * (1f + v * 0.15f)
        val p = floatArrayOf(u * 2f - 1f, if ((e and 1) != 0) 1f else -1f, if ((e and 2) != 0) 1f else -1f)
        val ax = (e shr 2) % 3
        val q = floatArrayOf(p[(3 - ax) % 3], p[(4 - ax) % 3], p[(5 - ax) % 3])
        val a = t * 0.4f * (if (n % 2 == 0) 1f else -1f) + n * 0.6f
        val x = q[0] * s * 0.8f; val y = q[1] * s * 0.8f; val z = q[2] * s * 0.8f
        val rx = x * cos(a) + z * sin(a)
        val rz = z * cos(a) - x * sin(a)
        Vec3(rx, y * cos(a * 0.7f) - rz * sin(a * 0.7f), y * sin(a * 0.7f) + rz * cos(a * 0.7f))
    }
    AiPersona.KAREN -> {
        val x: Float; val y: Float; val r: Float
        if (l < 12) {
            val a = l / 12f * TAU
            r = u * 1.3f; x = cos(a) * r; y = sin(a) * r
        } else {
            val n = u * 12f; val i = floor(n); val f = n - i
            r = (l - 11) / 19f * 1.3f
            val a = i / 12f * TAU; val b = (i + 1f) / 12f * TAU
            val sag = 1f - 0.12f * sin(f * PI.toFloat())
            x = (cos(a) + (cos(b) - cos(a)) * f) * r * sag
            y = (sin(a) + (sin(b) - sin(a)) * f) * r * sag
        }
        Vec3(x, y, 0.55f - r * r * 0.6f + (0.06f + v * 0.22f) * sin(r * 9f - t * 4f))
    }
    AiPersona.VERONICA -> {
        val y = 1f - 2f * (l + 0.5f) / 30f
        val q = sqrt(max(0f, 1f - y * y))
        val a = l * 2.39996f + t * 0.2f
        val n = Vec3(cos(a) * q, y, sin(a) * q)
        val e = Vec3(-sin(a), 0f, cos(a))
        val h = Vec3(-y * cos(a), q, -y * sin(a))
        val k = u * 6f; val i = floor(k); val f = k - i
        val c0 = cos(i * TAU / 6f); val s0 = sin(i * TAU / 6f)
        val cx = c0 + (cos((i + 1f) * TAU / 6f) - c0) * f
        val sy = s0 + (sin((i + 1f) * TAU / 6f) - s0) * f
        val r = 1f + (0.12f + v * 0.34f) * max(0f, sin(t * 2f + y * 4f))
        n * r + (e * cx + h * sy) * 0.2f
    }
    AiPersona.DUME -> {
        val n = (l / 10).coerceAtMost(2)
        val z = (l % 10) / 9f * 0.24f - 0.12f
        val cfg = when (n) {
            0 -> floatArrayOf(-0.42f, 0.2f, 0.68f, 16f, 1f)
            1 -> floatArrayOf(0.6f, -0.28f, 0.48f, 11f, -1f)
            else -> floatArrayOf(0.3f, 0.86f, 0.3f, 7f, 1f)
        }
        val a = u * TAU
        val tooth = sin(a * cfg[3]).times(3f).coerceIn(-1f, 1f) * 0.07f
        val spin = cfg[4] * t * (1f + v * 2f) * 6f / cfg[3]
        val r = if ((l % 10) == 0 || (l % 10) == 5) cfg[2] + tooth else cfg[2] * (0.22f + (l % 10) * 0.06f)
        Vec3(cfg[0] + cos(a + spin) * r, cfg[1] + sin(a + spin) * r, z)
    }
    AiPersona.DUNE -> {
        val k = l / 30f
        val a = u * TAU + t * 0.14f
        val wave = sin(u * TAU * 3f + k * 7f - t * 1.4f) * (0.14f + v * 0.22f)
        val r = 0.48f + k * 0.72f + wave
        Vec3(cos(a) * r, (k - 0.5f) * 1.0f + wave * 0.65f, sin(a) * r * 0.85f)
    }
    AiPersona.VENOM -> {
        val a = u * TAU * 2f + l * 0.42f + t * 0.55f
        val tendril = sin(u * TAU * 5f - t * 3.8f + l * 0.7f) * (0.22f + v * 0.35f)
        val y = (l / 30f - 0.5f) * 2.1f
        val r = (0.42f + 0.62f * sin((l / 30f) * 3.14f)) + tendril
        Vec3(cos(a) * r, y + tendril * 0.28f, sin(a) * r)
    }
    AiPersona.SPIDER -> {
        val spoke = l % 12
        val ring = l / 12
        val a = if (ring == 0) spoke / 12f * TAU + t * 0.2f else u * TAU + t * 0.16f
        val r = if (ring == 0) 0.12f + u * 1.15f else (0.34f + ring * 0.32f) * (1f + 0.08f * sin(a * 12f))
        val z = 0.18f * sin(r * 3f - t * 1.8f) + (ring - 1) * 0.12f
        Vec3(cos(a) * r, sin(a) * r, z)
    }
    AiPersona.MAYA -> {
        val petals = 6f
        val a = u * TAU + t * 0.24f + l * 0.21f
        val r = (0.45f + 0.48f * abs(cos(a * petals * 0.5f + t * 0.5f))) * (0.85f + v * 0.22f)
        val z = ((l / 30f) - 0.5f) * 0.85f + 0.16f * sin(a * 3f + t)
        Vec3(cos(a) * r, sin(a) * r, z)
    }
}

private fun hopfAngles(persona: AiPersona, i: Int, u: Float): Pair<Float, Float> = when (persona) {
    AiPersona.JARVIS -> listOf(0.6f, 1.57f, 2.5f)[i % 3] to (i / 3) / 16f * TAU
    AiPersona.FRIDAY -> (1.57f + 0.9f * sin(u * TAU * 5f)) to (u * TAU)
    AiPersona.ULTRON -> (if (i % 2 == 1) 0.5f + u else 2.6f - u * 1.4f) to (u * TAU * 11f)
    AiPersona.VISION -> (0.25f + u * 2.6f) to (u * TAU * 3f)
    AiPersona.EDITH -> (0.5f + (i % 6) * 0.42f) to ((i / 6) / 8f * TAU)
    AiPersona.KAREN -> (1.57f + 0.55f * sin(u * TAU * 2f)) to (u * TAU * 2f + (i % 2) * 0.4f)
    AiPersona.VERONICA -> (if (i % 2 == 1) 0.9f else 2.2f) to (u * TAU)
    AiPersona.DUME -> ((i / 16) * 0.8f + 0.7f) to ((i % 16) / 16f * TAU + (i % 2) * 0.09f)
    AiPersona.DUNE -> (0.4f + 0.65f * sin(u * TAU * 2f + i * 0.2f)) to (u * TAU * 1.5f)
    AiPersona.VENOM -> (1.57f + 1.15f * sin(u * TAU * 4f + i)) to (u * TAU * 9f)
    AiPersona.SPIDER -> (0.35f + (i % 8) * 0.3f) to ((i / 8) / 6f * TAU + u * 0.6f)
    AiPersona.MAYA -> (1.57f + 0.7f * cos(u * TAU * 3f)) to (u * TAU * 2.5f + i * 0.14f)
}

/**
 * Full native Compose Canvas port of ALL 5 Orb & Neural Brain engines from jarvis.html:
 * - BRAIN DIVE (Metallic Orb ↔ 3D Neural Brain + Memory nodes)
 * - LATTICE (Persona-specific 3D curve lattice + geodesic shell + orbiting trails + HUD ring)
 * - ARMOR (Exploding icosahedral armor plates + woven fiber core + metallic toruses)
 * - 4D HOPF (Stereographic 4D Hopf fibration + touch-tracking eye iris + shockwave)
 * - LIQUID (Fresnel harmonic plasma sphere + neural dots/nerves + dual orbital rings)
 */
@Composable
fun UnifiedOrbView(
    persona: AiPersona,
    engine: OrbEngine,
    state: OrbState,
    autoDive: Boolean,
    zoomRequest: Float,
    memories: List<OrbMemoryNode>,
    onTapNextPersona: () -> Unit,
    onMemoryNodeClick: (OrbMemoryNode) -> Unit,
    customOrb: CustomOrbDesign? = null,
    modifier: Modifier = Modifier,
) {
    val speedScale = (customOrb?.speedMultiplier ?: 1f).coerceIn(0.4f, 2.4f)
    val palette = GlassTheme.colors
    var plates by remember { mutableStateOf(OrbGeometryCache.plates ?: emptyList()) }
    var geoPair by remember {
        mutableStateOf(OrbGeometryCache.geo ?: (emptyList<Vec3>() to emptyList<Pair<Int, Int>>()))
    }
    var brainPair by remember {
        mutableStateOf(OrbGeometryCache.brain ?: (emptyList<Vec3>() to emptyList<Pair<Int, Int>>()))
    }
    val (geoNodes, geoEdges) = geoPair
    val (brainPts, brainEdges) = brainPair

    LaunchedEffect(Unit) {
        if (plates.isEmpty() || geoNodes.isEmpty() || brainPts.isEmpty()) {
            val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                Triple(
                    OrbGeometryCache.ensurePlates(),
                    OrbGeometryCache.ensureGeo(),
                    OrbGeometryCache.ensureBrain(),
                )
            }
            plates = loaded.first
            geoPair = loaded.second
            brainPair = loaded.third
        }
    }
    val labelPaint = remember(palette.orbLabelArgb, palette.isDark) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.orbLabelArgb
            textAlign = Paint.Align.CENTER
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            setShadowLayer(
                if (palette.isDark) 6f else 4f,
                0f,
                1f,
                if (palette.isDark) android.graphics.Color.BLACK else android.graphics.Color.WHITE,
            )
        }
    }

    var timeSec by remember { mutableFloatStateOf(0f) }
    var spinTime by remember { mutableFloatStateOf(0f) }
    var yaw by remember { mutableFloatStateOf(0.8f) }
    var pitch by remember { mutableFloatStateOf(0.18f) }
    var velX by remember { mutableFloatStateOf(0f) }
    var velY by remember { mutableFloatStateOf(0f) }
    var zDive by remember { mutableFloatStateOf(0f) }
    var zGoal by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var zoomGoal by remember { mutableFloatStateOf(1f) }
    var burst by remember { mutableFloatStateOf(0f) }
    var shock by remember { mutableFloatStateOf(1.1f) }
    var al4D by remember { mutableFloatStateOf(0f) }
    var eyeX by remember { mutableFloatStateOf(0f) }
    var eyeY by remember { mutableFloatStateOf(0f) }
    var wobble by remember { mutableFloatStateOf(0f) }
    var lastNodes by remember { mutableStateOf<List<ProjectedNode>>(emptyList()) }

    LaunchedEffect(persona) {
        burst = 1f
        shock = 0f
        wobble = 1f
    }

    LaunchedEffect(zoomRequest) {
        if (engine == OrbEngine.DIVE) zGoal = zoomRequest
        else zoomGoal = zoomRequest.coerceIn(0.68f, 2.8f)
    }

    LaunchedEffect(Unit) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = ns
                timeSec += dt
                val stateSpeed = when (state) {
                    OrbState.IDLE -> 1f
                    OrbState.LISTENING -> 0.55f
                    OrbState.UNDERSTANDING -> 1.1f
                    OrbState.THINKING -> 2.8f
                    OrbState.SPEAKING -> 1.45f
                }
                spinTime += dt * stateSpeed * speedScale
                val vBoost = if (state == OrbState.SPEAKING) 0.8f * abs(sin(timeSec * 9f) * sin(timeSec * 3.7f))
                else if (state == OrbState.LISTENING) 0.35f + 0.2f * abs(sin(timeSec * 4.5f))
                else 0.16f * abs(sin(timeSec * 2.1f))
                al4D += dt * (0.22f + vBoost)
                burst *= 0.93f
                shock = min(1.15f, shock + dt * 1.4f)
                wobble *= 0.95f
                if (autoDive && engine == OrbEngine.DIVE) {
                    zGoal += dt * 0.24f
                }
                zDive += (zGoal - zDive) * 0.12f
                zoom += (zoomGoal - zoom) * 0.12f
                velX *= 0.93f
                velY *= 0.93f
                yaw += velX + dt * when (state) {
                    OrbState.IDLE -> 0.20f
                    OrbState.LISTENING -> 0.10f
                    OrbState.UNDERSTANDING -> 0.26f
                    OrbState.THINKING -> 0.72f
                    OrbState.SPEAKING -> 0.28f
                }
                pitch = (pitch + velY).coerceIn(-1.25f, 1.25f)
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(engine, memories) {
                detectTapGestures { offset ->
                    val hit = lastNodes.lastOrNull { hypot(it.x - offset.x, it.y - offset.y) < 62f }
                    if (hit != null) {
                        onMemoryNodeClick(hit.node)
                    } else {
                        onTapNextPersona()
                    }
                }
            }
            .pointerInput(engine) {
                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                    eyeX = centroid.x - size.width * 0.5f
                    eyeY = centroid.y - size.height * 0.5f
                    velX = pan.x * 0.006f
                    velY = pan.y * 0.006f
                    yaw += velX
                    pitch = (pitch + velY).coerceIn(-1.25f, 1.25f)
                    wobble = min(1f, wobble + hypot(pan.x, pan.y) * 0.008f)
                    if (abs(gestureZoom - 1f) > 0.004f) {
                        if (engine == OrbEngine.DIVE) {
                            zGoal += kotlin.math.ln(gestureZoom.coerceIn(0.6f, 1.6f)) * 0.8f
                        } else {
                            zoomGoal = (zoomGoal * gestureZoom).coerceIn(0.68f, 2.8f)
                        }
                    }
                }
            },
    ) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val baseR = min(size.width, size.height) * 0.28f * (customOrb?.ringScale ?: 1f).coerceIn(0.7f, 1.35f)
        val v = when (state) {
            OrbState.SPEAKING -> abs(sin(timeSec * 8f) * sin(timeSec * 3.4f)).coerceIn(0.12f, 0.9f)
            OrbState.LISTENING -> (0.35f + 0.3f * abs(sin(timeSec * 4.5f))).coerceIn(0.1f, 0.85f)
            OrbState.THINKING -> (0.28f + 0.2f * abs(sin(timeSec * 6f))).coerceIn(0.1f, 0.72f)
            OrbState.UNDERSTANDING -> (0.22f + 0.18f * abs(sin(timeSec * 3.6f)))
            OrbState.IDLE -> 0.14f * abs(sin(timeSec * 1.9f) * sin(timeSec * 0.8f))
        }

        // Restrained optical glass aura behind orb
        val auraAlpha = if (palette.isDark) 0.08f else 0.06f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.orbPrimary.copy(alpha = auraAlpha), palette.orbSecondary.copy(alpha = auraAlpha * 0.35f), Color.Transparent),
                center = Offset(cx, cy),
                radius = min(size.width, size.height) * 0.54f,
            ),
            radius = min(size.width, size.height) * 0.54f,
            center = Offset(cx, cy),
        )

        val collectedNodes = mutableListOf<ProjectedNode>()

        // Subtle state motion rings (Listening / Processing / Reasoning / Speaking)
        drawStateMotion(timeSec, cx, cy, baseR, palette.orbPrimary, state, v)

        when (engine) {
            OrbEngine.DIVE -> drawDiveEngine(
                t = timeSec,
                spinT = spinTime,
                cx = cx,
                cy = cy,
                baseR = baseR,
                yaw = yaw,
                pitch = pitch,
                zDive = zDive,
                v = v,
                persona = persona,
                palette = palette,
                brainPts = brainPts,
                brainEdges = brainEdges,
                memories = memories,
                labelPaint = labelPaint,
                outNodes = collectedNodes,
            )
            OrbEngine.LATTICE -> drawLatticeEngine(
                t = timeSec,
                cx = cx,
                cy = cy,
                R = baseR * zoom,
                yaw = yaw,
                pitch = pitch,
                v = v,
                persona = persona,
                palette = palette,
                geoNodes = geoNodes,
                geoEdges = geoEdges,
            )
            OrbEngine.SOLID -> drawSolidArmorEngine(
                t = timeSec,
                cx = cx,
                cy = cy,
                R = baseR * zoom,
                yaw = yaw,
                pitch = pitch,
                v = v,
                burst = burst,
                open = ((zoom - 1.08f) / 0.9f).coerceIn(0f, 1f),
                persona = persona,
                palette = palette,
                plates = plates,
                memories = memories,
                labelPaint = labelPaint,
                outNodes = collectedNodes,
            )
            OrbEngine.HOPF -> drawHopf4DEngine(
                t = timeSec,
                cx = cx,
                cy = cy,
                R = baseR * 1.18f * zoom,
                al4D = al4D,
                yaw = yaw,
                pitch = pitch,
                v = v,
                shock = shock,
                eyeX = eyeX,
                eyeY = eyeY,
                persona = persona,
                palette = palette,
            )
            OrbEngine.LIQUID -> drawLiquidEngine(
                t = timeSec,
                cx = cx,
                cy = cy,
                R = baseR * 1.08f * zoom,
                yaw = yaw,
                pitch = pitch,
                v = v,
                wobble = wobble,
                open = ((zoom - 1.12f) / 0.85f).coerceIn(0f, 1f),
                persona = persona,
                palette = palette,
                brainPts = brainPts,
                brainEdges = brainEdges,
                memories = memories,
                labelPaint = labelPaint,
                outNodes = collectedNodes,
            )
        }
        lastNodes = collectedNodes
    }
}

private fun DrawScope.drawStateMotion(
    t: Float,
    cx: Float,
    cy: Float,
    R: Float,
    primary: Color,
    state: OrbState,
    v: Float,
) {
    when (state) {
        OrbState.LISTENING -> {
            for (i in 0 until 4) {
                val q = 1f - ((t * 0.8f + i / 4f) % 1f)
                drawCircle(
                    color = primary.copy(alpha = (1f - q) * 0.7f),
                    radius = R * (0.35f + q * 1.32f),
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f),
                )
            }
        }
        OrbState.UNDERSTANDING -> {
            val y = cy + sin(t * 2.6f) * R * 1.15f
            val dir = if (cos(t * 2.6f) > 0f) 1f else -1f
            for (i in 0 until 5) {
                drawRect(
                    color = primary.copy(alpha = (0.45f - i * 0.08f).coerceAtLeast(0.05f)),
                    topLeft = Offset(cx - R * 1.32f, y - i * 8f * dir),
                    size = Size(R * 2.64f, 3f),
                )
            }
        }
        OrbState.THINKING -> {
            for (i in 0 until 42) {
                val q = (t * (0.65f + rnd(i)) + rnd(i + 9)) % 1f
                val a = rnd(i + 3) * TAU + q * 5f
                val r = R * 1.5f * (1f - q)
                drawCircle(
                    color = primary.copy(alpha = q * 0.85f),
                    radius = 2.8f,
                    center = Offset(cx + cos(a) * r, cy + sin(a) * r),
                )
            }
        }
        OrbState.SPEAKING -> {
            val bars = 64
            for (i in 0 until bars) {
                val a = i * TAU / bars
                val l = R * (0.06f + (0.14f + v * 0.36f) * abs(sin(i * 0.7f + t * 8f) * sin(i * 0.23f - t * 5f)))
                drawLine(
                    color = primary.copy(alpha = 0.85f),
                    start = Offset(cx + cos(a) * R * 1.38f, cy + sin(a) * R * 1.38f),
                    end = Offset(cx + cos(a) * (R * 1.38f + l), cy + sin(a) * (R * 1.38f + l)),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round,
                )
            }
        }
        OrbState.IDLE -> Unit
    }
}

private fun DrawScope.drawDiveEngine(
    t: Float,
    spinT: Float,
    cx: Float,
    cy: Float,
    baseR: Float,
    yaw: Float,
    pitch: Float,
    zDive: Float,
    v: Float,
    persona: AiPersona,
    palette: GlassPalette,
    brainPts: List<Vec3>,
    brainEdges: List<Pair<Int, Int>>,
    memories: List<OrbMemoryNode>,
    labelPaint: Paint,
    outNodes: MutableList<ProjectedNode>,
) {
    val n = floor(zDive).toInt()
    val f = zDive - n
    val kind = ((n % 2) + 2) % 2
    val Z = 6.5f
    val cw = cos(yaw); val sw = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)
    val pMain = palette.orbPrimary
    val pSec = palette.orbSecondary
    val pHi = palette.orbHighlight
    val pMute = palette.orbRingMuted

    fun drawLayer(isBrain: Boolean, scale: Float, alpha: Float) {
        if (alpha < 0.03f) return
        val R = baseR * scale * (1f + v * 0.06f)
        fun proj(p: Vec3): Triple<Float, Float, Float> {
            val rx = p.x * cw + p.z * sw
            val rz = p.z * cw - p.x * sw
            val ry = p.y * cp - rz * sp
            val d = p.y * sp + rz * cp
            val k = 4f / max(0.8f, 4f - d)
            return Triple(cx + rx * R * k, cy - ry * R * k, d)
        }

        if (!isBrain) {
            // Precision machined monochrome gyroscope rings
            val ringCount = 3
            for (i in 0 until ringCount) {
                val r = 1.18f - i * 0.14f
                val spin = spinT * (0.28f + i * 0.18f)
                val path = Path()
                for (k in 0..56) {
                    val q = k / 56f * TAU
                    val pt = tiltVec(Vec3(cos(q) * r, sin(q) * r, 0f), i * 1.05f, i * 0.7f + spin)
                    val (px, py, _) = proj(pt)
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, pMute.copy(alpha = alpha * 0.55f), style = Stroke(width = (6.5f - i * 1.2f)))
                drawPath(path, pMain.copy(alpha = alpha * 0.78f), style = Stroke(width = (2.8f - i * 0.5f)))
                drawPath(path, pHi.copy(alpha = alpha * 0.45f), style = Stroke(width = 1.0f))
            }
            // Minimal latitude glass wireframe
            for (i in 0 until 8) {
                val yNorm = (i - 3.5f) / 4.2f
                val rr = sqrt(max(0f, 1f - yNorm * yNorm)) * 0.76f
                val path = Path()
                for (k in 0..36) {
                    val q = k / 36f * TAU + spinT * 0.14f
                    val (px, py, _) = proj(Vec3(cos(q) * rr, yNorm * 0.72f, sin(q) * rr))
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, pSec.copy(alpha = alpha * 0.36f), style = Stroke(width = 1.1f))
            }
            // Restrained faceted glass shards
            val shardCount = if (persona == AiPersona.ULTRON) 12 else 8
            for (i in 0 until shardCount) {
                val a = i.toFloat() / shardCount * TAU + spinT * (if (i % 2 == 0) 0.4f else -0.28f)
                val p = proj(Vec3(cos(a) * 1.32f, sin(a * 2f) * 0.24f, sin(a) * 1.32f))
                val sz = (4f + (p.third + 1f) * 2.8f) * (1f + persona.spike * 0.6f)
                val diamond = Path().apply {
                    moveTo(p.first, p.second - sz)
                    lineTo(p.first + sz * 0.65f, p.second)
                    lineTo(p.first, p.second + sz)
                    lineTo(p.first - sz * 0.65f, p.second)
                    close()
                }
                drawPath(diamond, pSec.copy(alpha = alpha * 0.28f))
                drawPath(diamond, pMain.copy(alpha = alpha * 0.78f), style = Stroke(1.0f))
            }
        } else {
            // 3D Monochrome Neural Brain + pulsing synapses + frosted hex memory nodes
            for ((i, j) in brainEdges) {
                val a = proj(brainPts[i] * 1.36f)
                val b = proj(brainPts[j] * 1.36f)
                val pulse = 0.16f + 0.45f * max(0f, sin(t * 2.1f + i * 0.35f)).pow(4f)
                drawLine(
                    color = pMain.copy(alpha = alpha * pulse),
                    start = Offset(a.first, a.second),
                    end = Offset(b.first, b.second),
                    strokeWidth = if (pulse > 0.46f) 1.8f else 0.9f,
                )
            }
            for (i in brainPts.indices step 2) {
                val p = proj(brainPts[i] * 1.36f)
                val lit = sin(t * 2.6f + i * 0.9f) > 0.88f
                drawCircle(
                    color = (if (lit) pHi else pSec).copy(alpha = alpha * (if (lit) 0.95f else 0.55f)),
                    radius = if (lit) 3.4f else 1.8f,
                    center = Offset(p.first, p.second),
                )
            }
            if (scale in 0.55f..2.2f && memories.isNotEmpty()) {
                drawMemoryHexNodes(cx, cy, t, alpha, palette, memories, labelPaint, outNodes) { p ->
                    proj(p * 1.35f)
                }
            }
        }

        // Subtle optical core sphere
        val pr = R * (if (isBrain) 0.12f else 0.19f + v * 0.08f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(pHi.copy(alpha = alpha * 0.65f), pSec.copy(alpha = alpha * 0.25f), Color.Transparent),
                center = Offset(cx, cy),
                radius = pr,
            ),
            radius = pr,
            center = Offset(cx, cy),
        )
    }

    drawLayer(isBrain = kind == 1, scale = Z.pow(f), alpha = 1f - smoothstep(0.45f, 0.94f, f))
    drawLayer(isBrain = kind == 0, scale = Z.pow(f - 1f), alpha = smoothstep(0.15f, 0.7f, f))

    val flashGlow = sin(PI.toFloat() * f).pow(4f) * (if (palette.isDark) 0.16f else 0.08f)
    if (flashGlow > 0.01f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(pHi.copy(alpha = flashGlow), Color.Transparent),
                center = Offset(cx, cy),
                radius = max(size.width, size.height) * 0.45f,
            ),
            radius = max(size.width, size.height) * 0.45f,
            center = Offset(cx, cy),
        )
    }
}

private fun DrawScope.drawLatticeEngine(
    t: Float,
    cx: Float,
    cy: Float,
    R: Float,
    yaw: Float,
    pitch: Float,
    v: Float,
    persona: AiPersona,
    palette: GlassPalette,
    geoNodes: List<Vec3>,
    geoEdges: List<Pair<Int, Int>>,
) {
    val pMain = palette.orbPrimary
    val pSec = palette.orbSecondary
    val pHi = palette.orbHighlight
    val ay = sin(t * 0.28f) * 0.45f + yaw * 0.6f
    val ax = 0.32f + pitch * 0.6f
    val cay = cos(ay); val say = sin(ay)
    val cax = cos(ax); val sax = sin(ax)

    for (l in 0 until 28) {
        val path = Path()
        var depth = 0f
        for (i in 0..48) {
            val u = i / 48f
            val pt = latticePoint(persona, l, u, t, v)
            val rx = pt.x * cay + pt.z * say
            val rz = pt.z * cay - pt.x * say
            val ry = pt.y * cax - rz * sax
            val d = pt.y * sax + rz * cax
            val p = 4f / max(0.8f, 4f - d)
            val px = cx + rx * R * p
            val py = cy + ry * R * p
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            depth += d
        }
        val near = (0.5f + depth / 48f * 0.42f).coerceIn(0.18f, 0.85f)
        drawPath(
            path = path,
            color = if (l % 9 == 0) pHi.copy(alpha = near * 0.78f) else pMain.copy(alpha = near * 0.65f),
            style = Stroke(width = 0.85f + near * 1.1f),
        )
    }

    fun view(p: Vec3, s: Float, spin: Float): Triple<Float, Float, Float> {
        val cs = cos(spin); val ss = sin(spin)
        val rx = p.x * cs + p.z * ss
        val rz = p.z * cs - p.x * ss
        val ry = p.y * cax - rz * sax
        val d = (p.y * sax + rz * cax) * s
        val pf = 4f / max(0.8f, 4f - d)
        return Triple(cx + rx * s * R * pf, cy + ry * s * R * pf, d / s)
    }

    val proj = geoNodes.map { view(it, 1.42f + v * 0.06f, -t * 0.14f + yaw * 0.4f) }
    for ((i, j) in geoEdges) {
        val a = proj[i]; val b = proj[j]
        drawLine(
            color = pSec.copy(alpha = (0.12f + max(0f, a.third + b.third) * 0.18f).coerceIn(0.06f, 0.45f)),
            start = Offset(a.first, a.second),
            end = Offset(b.first, b.second),
            strokeWidth = 0.9f,
        )
    }
    proj.forEachIndexed { i, p ->
        val lit = sin(t * 2.5f + i * 1.7f) > 0.92f
        drawCircle(
            color = if (lit) pHi else pMain.copy(alpha = (0.3f + max(0f, p.third) * 0.48f).coerceIn(0.16f, 0.8f)),
            radius = if (lit) 3.2f else 1.8f,
            center = Offset(p.first, p.second),
        )
    }

    // 3 quiet orbiting silver beads
    for (n in 0 until 3) {
        for (q in 6 downTo 0) {
            val a = t * (0.75f + n * 0.2f) + n * 2.1f - q * 0.065f
            val tl = n * 1.1f + 0.4f
            val p = view(Vec3(cos(a), sin(a) * sin(tl), sin(a) * cos(tl)), 1.28f, yaw * 0.5f)
            if (q > 0) {
                drawCircle(
                    color = pSec.copy(alpha = (1f - q / 7f) * 0.38f),
                    radius = 3.0f * (1f - q / 7f),
                    center = Offset(p.first, p.second),
                )
            } else {
                drawCircle(color = pMain, radius = 5.5f, center = Offset(p.first, p.second))
                drawCircle(color = pHi, radius = 2.8f, center = Offset(p.first, p.second))
            }
        }
    }

    // Precision watch-bezel 60-tick ring
    for (i in 0 until 60) {
        val deg = (i / 60f * 360f) + t * 4f
        val major = i % 5 == 0
        drawArc(
            color = pMain.copy(alpha = if (major) 0.55f else 0.20f),
            startAngle = deg,
            sweepAngle = 0.9f,
            useCenter = false,
            topLeft = Offset(cx - R * 1.60f, cy - R * 1.60f),
            size = Size(R * 3.20f, R * 3.20f),
            style = Stroke(width = if (major) 7.5f else 3f),
        )
    }
    for (i in 0 until 3) {
        drawArc(
            color = pMain.copy(alpha = 0.72f),
            startAngle = (-t * 22f + i * 120f),
            sweepAngle = 36f + v * 20f,
            useCenter = false,
            topLeft = Offset(cx - R * 1.52f, cy - R * 1.52f),
            size = Size(R * 3.04f, R * 3.04f),
            style = Stroke(width = 2.0f, cap = StrokeCap.Round),
        )
    }

    drawCircle(color = pSec.copy(alpha = 0.55f), radius = R * (0.09f + v * 0.04f), center = Offset(cx, cy))
    drawCircle(color = pHi, radius = R * (0.045f + v * 0.025f), center = Offset(cx, cy))
}

private fun DrawScope.drawSolidArmorEngine(
    t: Float,
    cx: Float,
    cy: Float,
    R: Float,
    yaw: Float,
    pitch: Float,
    v: Float,
    burst: Float,
    open: Float,
    persona: AiPersona,
    palette: GlassPalette,
    plates: List<Triple<Vec3, Vec3, Vec3>>,
    memories: List<OrbMemoryNode>,
    labelPaint: Paint,
    outNodes: MutableList<ProjectedNode>,
) {
    val pMain = palette.orbPrimary
    val pSec = palette.orbSecondary
    val pHi = palette.orbHighlight
    val cw = cos(yaw); val sw = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)
    fun view(p: Vec3): Vec3 {
        val rx = p.x * cw + p.z * sw
        val rz = p.z * cw - p.x * sw
        return Vec3(rx, p.y * cp - rz * sp, p.y * sp + rz * cp)
    }
    fun proj(p: Vec3): Offset {
        val k = 4f / max(0.8f, 4f - p.z)
        return Offset(cx + p.x * R * k, cy + p.y * R * k)
    }

    val transformed = plates.mapIndexed { i, (a, b, c) ->
        val m = Vec3((a.x + b.x + c.x) / 3f, (a.y + b.y + c.y) / 3f, (a.z + b.z + c.z) / 3f)
        val nrm = m.unit()
        val o = 0.07f * v + burst * 0.35f + open * 0.85f + if (i % 4 == 3) persona.spike * 0.55f else 0f
        Triple(view(m + (a - m) * 0.82f + nrm * o), view(m + (b - m) * 0.82f + nrm * o), view(m + (c - m) * 0.82f + nrm * o))
    }

    fun renderFaces(faces: List<Triple<Vec3, Vec3, Vec3>>, alpha: Float) {
        if (alpha < 0.04f) return
        faces.sortedBy { (it.first.z + it.second.z + it.third.z) / 3f }.forEach { (a, b, c) ->
            var n = (b - a).cross(c - a).unit()
            if (n.z < 0f) n = n * -1f
            val l = max(0f, -0.5f * n.x - 0.62f * n.y + 0.6f * n.z)
            val spc = l.pow(14f)
            val lum = if (palette.isDark) {
                (palette.orbPlateBase + l * 0.28f + spc * 0.42f).coerceIn(0.06f, 0.90f)
            } else {
                (palette.orbPlateBase + l * 0.22f + spc * 0.12f).coerceIn(0.56f, 0.97f)
            }
            val shade = Color(lum, lum, (lum + 0.015f).coerceAtMost(1f), alpha = alpha * 0.88f)
            val p0 = proj(a); val p1 = proj(b); val p2 = proj(c)
            val path = Path().apply {
                moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close()
            }
            drawPath(path, shade)
            drawPath(path, pMain.copy(alpha = alpha * 0.48f), style = Stroke(0.9f))
        }
    }

    renderFaces(transformed.filter { (it.first.z + it.second.z + it.third.z) < 0f }, 1f - open * 0.72f)

    // Internal woven optical filaments
    for (i in 0 until 22) {
        val th = 0.5f + (i % 3) * 0.9f
        val ph = i / 22f * TAU + t * 0.18f
        val a = cos(th / 2f); val b = sin(th / 2f)
        val path = Path()
        for (j in 0..38) {
            val q = j / 38f * TAU
            val w = b * sin(q)
            val s = 0.74f / (1.35f - w) * (1f + v * 0.08f * sin(q * persona.twist + t * 5f))
            val pt = proj(view(Vec3(a * cos(q + ph) * s, a * sin(q + ph) * s, b * cos(q) * s)))
            if (j == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        drawPath(path, pSec.copy(alpha = 0.34f), style = Stroke(1.0f))
    }

    // Core optical sphere
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(pHi.copy(alpha = 0.85f), pSec.copy(alpha = 0.25f), Color.Transparent),
            center = Offset(cx, cy),
            radius = R * (0.26f + v * 0.1f),
        ),
        radius = R * (0.26f + v * 0.1f),
        center = Offset(cx, cy),
    )

    renderFaces(transformed.filter { (it.first.z + it.second.z + it.third.z) >= 0f }, 1f - open * 0.88f)

    // Counter-rotating anodized rings
    for (ring in 0..1) {
        val rad = if (ring == 0) 1.24f else 1.44f
        val tx = if (ring == 0) 0.5f + t * 0.24f else 1.9f - t * 0.18f
        val sp = if (ring == 0) t * 0.34f else -t * 0.25f
        val path = Path()
        for (i in 0..48) {
            val a = i / 48f * TAU + sp
            val x = cos(a) * rad; val z = sin(a) * rad
            val pt = proj(view(Vec3(x, -z * sin(tx), z * cos(tx))))
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        drawPath(path, pMain.copy(alpha = 0.42f * (1f - open * 0.6f)), style = Stroke(width = if (ring == 0) 3.8f else 2.2f))
    }

    if (open > 0.25f && memories.isNotEmpty()) {
        drawMemoryHexNodes(cx, cy, t, open, palette, memories, labelPaint, outNodes) { p ->
            val vw = view(p * 1.05f)
            val o = proj(vw)
            Triple(o.x, o.y, vw.z)
        }
    }
}

private fun DrawScope.drawHopf4DEngine(
    t: Float,
    cx: Float,
    cy: Float,
    R: Float,
    al4D: Float,
    yaw: Float,
    pitch: Float,
    v: Float,
    shock: Float,
    eyeX: Float,
    eyeY: Float,
    persona: AiPersona,
    palette: GlassPalette,
) {
    val pMain = palette.orbPrimary
    val pSec = palette.orbSecondary
    val pHi = palette.orbHighlight
    val N = 44
    val S = 48
    val ca = cos(al4D); val sa = sin(al4D)
    val cb = cos(al4D * 0.31f); val sb = sin(al4D * 0.31f)
    val cyw = cos(yaw); val syw = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)

    for (i in 0 until N) {
        val (th, ph) = hopfAngles(persona, i, i / N.toFloat())
        val a = cos(th / 2f); val b = sin(th / 2f)
        val c = if (i % 3 == 0) pMain else pSec
        val path = Path()
        var avgD = 0f
        var pulseOffset = Offset.Zero
        val pulseIdx = floor(((t * (0.12f + (i % 5) * 0.025f) + i * 0.137f) % 1f) * S).toInt()
        for (j in 0..S) {
            val q = j / S.toFloat() * TAU
            val x1 = a * cos(q + ph); val x2 = a * sin(q + ph)
            val x3 = b * cos(q); val x4 = b * sin(q)
            val X1 = x1 * ca - x4 * sa; val W4 = x1 * sa + x4 * ca
            val X2 = x2 * cb - x3 * sb; val X3 = x2 * sb + x3 * cb
            val s = (1f + v * 0.12f * sin(q * 6f + t * 6f + i)) / max(0.35f, 1.35f - W4)
            val x = X1 * s; val y = X2 * s; val z = X3 * s
            val rx = x * cyw + z * syw; val rz = z * cyw - x * syw
            val ry = y * cp - rz * sp; val d = y * sp + rz * cp
            val kf = 4f / max(0.8f, 4f - d)
            val px = cx + rx * R * kf; val py = cy + ry * R * kf
            if (j == 0) path.moveTo(px, py) else path.lineTo(px, py)
            avgD += d
            if (j == pulseIdx) pulseOffset = Offset(px, py)
        }
        val near = (0.4f + (avgD / (S + 1)) * 0.45f).coerceIn(0.14f, 0.72f)
        drawPath(path, c.copy(alpha = near * 0.52f), style = Stroke(width = 0.7f + near * 1.1f))
        drawCircle(color = pHi.copy(alpha = near * 0.85f), radius = 2.0f, center = pulseOffset)
    }

    // Touch-tracking monochrome optical iris
    val d = max(1f, hypot(eyeX, eyeY))
    val m = min(d, R * 0.08f) / d
    val ex = cx + eyeX * m
    val ey = cy + eyeY * m
    val r = R * (0.16f + v * 0.04f)
    drawCircle(color = palette.orbEyeCore, radius = r, center = Offset(cx, cy))
    drawCircle(color = pMain.copy(alpha = 0.85f), radius = r, center = Offset(cx, cy), style = Stroke(1.8f))
    for (i in 0 until 36) {
        val q = i / 36f * TAU + t * 0.25f
        val l = r * (0.48f + 0.32f * abs(sin(i * 2.7f + t * 2.6f)) * (0.4f + v))
        drawLine(
            color = pMain.copy(alpha = 0.58f),
            start = Offset(ex + cos(q) * r * 0.34f, ey + sin(q) * r * 0.34f),
            end = Offset(ex + cos(q) * l, ey + sin(q) * l),
            strokeWidth = 1.2f,
        )
    }
    val pupilW = r * if (persona == AiPersona.ULTRON) 0.14f else (0.30f + v * 0.10f)
    drawOval(
        color = pHi,
        topLeft = Offset(ex - pupilW * 0.5f, ey - r * 0.22f),
        size = Size(pupilW, r * 0.44f),
    )

    if (shock < 1f) {
        drawCircle(
            color = pMain.copy(alpha = (1f - shock) * 0.55f),
            radius = r + shock * R * 1.85f,
            center = Offset(cx, cy),
            style = Stroke(1.5f),
        )
    }
}

private fun DrawScope.drawLiquidEngine(
    t: Float,
    cx: Float,
    cy: Float,
    R: Float,
    yaw: Float,
    pitch: Float,
    v: Float,
    wobble: Float,
    open: Float,
    persona: AiPersona,
    palette: GlassPalette,
    brainPts: List<Vec3>,
    brainEdges: List<Pair<Int, Int>>,
    memories: List<OrbMemoryNode>,
    labelPaint: Paint,
    outNodes: MutableList<ProjectedNode>,
) {
    val pMain = palette.orbPrimary
    val pSec = palette.orbSecondary
    val pHi = palette.orbHighlight

    // Frosted monochrome liquid glass harmonic contours
    val layers = 5
    for (layer in layers downTo 1) {
        val ratio = 0.72f + layer * 0.08f
        val path = Path()
        for (i in 0..72) {
            val a = i / 72f * TAU
            val wave = sin(a * 4f + t * 1.8f + layer) * 0.045f +
                sin(a * 7f - t * 2.5f) * (0.024f + v * 0.05f + wobble * 0.07f) +
                persona.spike * 0.12f * abs(sin(a * 5f + t))
            val r = R * ratio * (1f + wave) * (1f - open * 0.22f)
            val px = cx + cos(a) * r
            val py = cy + sin(a) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        val fillColor = if (layer == 1) pSec.copy(alpha = if (palette.isDark) 0.14f else 0.10f)
        else pMain.copy(alpha = (0.04f + (layers - layer) * 0.02f) * (1f - open * 0.5f))
        drawPath(path, fillColor)
        drawPath(
            path,
            brush = Brush.linearGradient(
                listOf(pHi.copy(alpha = 0.55f), pMain.copy(alpha = 0.55f), pSec.copy(alpha = 0.28f)),
            ),
            style = Stroke(width = if (layer == layers) 2.2f else 1.0f),
        )
    }

    // Internal neural network revealed subtly on zoom
    val cw = cos(yaw); val sw = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)
    fun proj(p: Vec3): Triple<Float, Float, Float> {
        val rx = p.x * cw + p.z * sw
        val rz = p.z * cw - p.x * sw
        val ry = p.y * cp - rz * sp
        val d = p.y * sp + rz * cp
        val k = 4f / max(0.8f, 4f - d)
        return Triple(cx + rx * R * 1.15f * k, cy - ry * R * 1.15f * k, d)
    }
    val nerveAlpha = 0.24f + open * 0.6f
    for ((i, j) in brainEdges) {
        val a = proj(brainPts[i] * 0.85f)
        val b = proj(brainPts[j] * 0.85f)
        drawLine(
            color = pSec.copy(alpha = nerveAlpha * 0.42f),
            start = Offset(a.first, a.second),
            end = Offset(b.first, b.second),
            strokeWidth = 0.9f,
        )
    }
    for (i in brainPts.indices step 3) {
        val p = proj(brainPts[i] * 0.85f)
        val pulse = sin(t * 2.8f + i * 0.7f) > 0.78f
        drawCircle(
            color = if (pulse) pHi else pSec.copy(alpha = nerveAlpha),
            radius = if (pulse) 3.2f else 1.8f,
            center = Offset(p.first, p.second),
        )
    }

    // Fine frosted glass orbital rings
    for (ring in 0..1) {
        val tiltX = if (ring == 0) 0.52f else -1.05f
        val path = Path()
        for (i in 0..54) {
            val a = i / 54f * TAU + t * (if (ring == 0) 0.28f else -0.2f)
            val pt = proj(tiltVec(Vec3(cos(a) * (0.98f + ring * 0.14f), 0f, sin(a) * (0.98f + ring * 0.14f)), tiltX, yaw * 0.3f))
            if (i == 0) path.moveTo(pt.first, pt.second) else path.lineTo(pt.first, pt.second)
        }
        drawPath(path, pMain.copy(alpha = 0.32f * (1f - open * 0.7f)), style = Stroke(width = if (ring == 0) 2.6f else 1.5f))
    }

    if (open > 0.25f && memories.isNotEmpty()) {
        drawMemoryHexNodes(cx, cy, t, open, palette, memories, labelPaint, outNodes) { p ->
            proj(p * 0.9f)
        }
    }
}

private fun DrawScope.drawMemoryHexNodes(
    cx: Float,
    cy: Float,
    t: Float,
    alpha: Float,
    palette: GlassPalette,
    memories: List<OrbMemoryNode>,
    labelPaint: Paint,
    outNodes: MutableList<ProjectedNode>,
    project: (Vec3) -> Triple<Float, Float, Float>,
) {
    val pMain = palette.orbPrimary
    val pHi = palette.orbHighlight
    val list = memories.take(6)
    list.mapIndexed { i, m ->
        val p = spherePoint(i, list.size) * 0.74f
        Triple(m, project(p), i)
    }.sortedBy { it.second.third }.forEach { (node, pt, _) ->
        val (x, y, d) = pt
        val isFront = d > -0.2f
        drawLine(pMain.copy(alpha = alpha * 0.36f), Offset(cx, cy), Offset(x, y), strokeWidth = 1.0f)
        val hex = Path()
        for (k in 0 until 6) {
            val a = k * PI.toFloat() / 3f + t * 0.6f
            val hx = x + cos(a) * 16f
            val hy = y + sin(a) * 16f
            if (k == 0) hex.moveTo(hx, hy) else hex.lineTo(hx, hy)
        }
        hex.close()
        drawPath(hex, palette.orbHexFill)
        drawPath(hex, (if (isFront) pHi else pMain).copy(alpha = alpha * 0.85f), style = Stroke(1.4f))
        if (isFront) {
            outNodes += ProjectedNode(node, x, y)
            labelPaint.alpha = (alpha * 235).toInt().coerceIn(0, 255)
            drawContext.canvas.nativeCanvas.drawText(node.title.take(12), x, y + 38f, labelPaint)
        }
    }
}
