package com.sza.filler.wear.ui.common

import android.provider.Settings
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.sza.filler.wear.domain.model.WearAnimationPalette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// Ported verbatim from FastMediaSorter
// (wear/src/main/java/com/sza/fastmediasorter/wear/ui/common/WaveParticleBackground.kt, S2000, S3557, WAVE-PARTICLES
// reduced watch profile). Deliberate differences: package name only; all WAVE-PARTICLES section 3 constants are
// preserved unchanged.

// WAVE-PARTICLES section 3.1.
private const val TIME_INCREMENT = 0.002f
private const val RAMP_FRAMES = 36
private const val REFERENCE_FRAME_NANOS = 16_666_667f

// WAVE-PARTICLES section 3.2, reduced profile.
private const val SPEED_MULT_MIN = 0.5f
private const val SPEED_MULT_MAX = 1.5f
private const val WAVE_COUNT_MIN = 3
private const val WAVE_COUNT_MAX = 6
private const val PARTICLE_COUNT_MIN = 6
private const val PARTICLE_COUNT_MAX = 20
private const val WAVE_STEP_PX = 20f
private const val WAVE_STEP_JITTER_MIN = 0.8f
private const val WAVE_STEP_JITTER_SPAN = 0.4f
private const val WAVE_AMPLITUDE_MIN = 0.28f
private const val WAVE_AMPLITUDE_MAX = 0.48f
private const val WAVE_STROKE_PX = 5f

// WAVE-PARTICLES section 3.2, per particle.
private const val PARTICLE_RADIUS_MIN = 1f
private const val PARTICLE_RADIUS_MAX = 6f
private const val PARTICLE_BASE_SPEED = 0.12f
private const val PARTICLE_DIRECTIONAL_BIAS = 0.42f
private const val PARTICLE_RANDOM_SPREAD = 0.28f
private const val COUNTER_DRIFT_CHANCE = 0.18f
private const val COUNTER_DRIFT_SIGN = -0.35f

// WAVE-PARTICLES section 3.3, DYNAMIC and banded palettes.
private const val HUE_SPREAD_DEG = 108f
private const val WAVE_HUE_STEP_MIN = 8f
private const val WAVE_HUE_STEP_SPAN = 12f
private const val PALETTE_WAVE_STEP_MIN = 2f
private const val PALETTE_WAVE_STEP_RANGE = 4f
private const val PALETTE_PARTICLE_SPREAD_DEG = 30f
private const val GREEN_HUE_BASE_MIN = 95f
private const val GREEN_HUE_BASE_RANGE = 35f
private const val GREEN_PARTICLE_HUE_BASE = 115f
private const val PINK_HUE_BASE_MIN = 305f
private const val PINK_HUE_BASE_RANGE = 30f
private const val PINK_PARTICLE_HUE_BASE = 320f
private const val BLUE_HUE_BASE_MIN = 200f
private const val BLUE_HUE_BASE_RANGE = 30f
private const val BLUE_PARTICLE_HUE_BASE = 215f

// WAVE-PARTICLES section 3.5 (rule 15), tuning bounds.
private const val INTENSITY_SCALE_MIN = 0f
private const val INTENSITY_SCALE_MAX = 1f
private const val SPEED_SCALE_MIN = 0.25f
private const val SPEED_SCALE_MAX = 2f
private const val DENSITY_SCALE_MIN = 0f
private const val DENSITY_SCALE_MAX = 1f
private const val TUNING_DEFAULT = 1f

// WAVE-PARTICLES section 3.4, dark surface and opacity ramp.
private const val WASH_ALPHA = 38f / 255f
private const val WAVE_SATURATION = 0.80f
private const val WAVE_LIGHTNESS = 0.65f
private const val PARTICLE_SATURATION = 0.90f
private const val PARTICLE_LIGHTNESS = 0.70f
private const val WAVE_ALPHA_BASE = 0.28f
private const val WAVE_ALPHA_GAIN = 0.16f
private const val PARTICLE_ALPHA_BASE = 0.38f
private const val PARTICLE_ALPHA_GAIN = 0.32f
private const val OPACITY_SCALE = 0.70f
private const val RAMP_GAIN_FLOOR = 0.35f
private const val RAMP_GAIN_SPAN = 0.65f
private const val RAMP_CURVE = 2f

// WAVE-PARTICLES section 3.4, lane geometry.
private const val CENTER_DRIFT_RATE = 0.45f
private const val CENTER_DRIFT_FRACTION = 0.02f
private const val WAVE_LANE_SPACING_FRACTION = 0.038f
private const val TRAVEL_MARGIN_STEPS = 6f
private const val WAVE_FREQUENCY = 0.0105f
private const val WAVE_PHASE_STEP = 0.8f
private const val WAVE_ENVELOPE_BASE = 0.40f
private const val WAVE_ENVELOPE_SWING = 0.60f
private const val WAVE_ENVELOPE_RATE = 0.4f
private const val WAVE_ENVELOPE_LANE_STEP = 0.2f

// Watch power budget: half-resolution buffer paced at 30 Hz with real-elapsed-time integration.
private const val RENDER_SCALE = 0.5f
private const val MIN_FRAME_INTERVAL_NANOS = 33_000_000L

private const val FULL_CIRCLE_DEG = 360f
private const val HUE_SECTOR_DEG = 60f
private const val HUE_SECTOR_CYAN = 3
private const val HUE_SECTOR_BLUE = 4
private const val CHANNEL_MAX = 255
private const val OPAQUE_ALPHA = 0xFF shl 24
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val HALF = 0.5f

/**
 * Branded drifting wave-and-particle backdrop (S2000, WAVE-PARTICLES reduced profile).
 * Pauses automatically when [running] is false, system animator duration scale is 0, or
 * [WearPowerPolicy.mayAnimate] forbids [intent].
 */
@Composable
fun WaveParticleBackground(
    modifier: Modifier = Modifier,
    running: Boolean,
    intent: AnimationIntent = AnimationIntent.DECORATIVE,
    palette: WearAnimationPalette = WearAnimationPalette.DYNAMIC,
    tuning: WaveParticleTuning = WaveParticleTuning.DEFAULT,
    paletteSeed: Long? = null,
) {
    val resolver = LocalContext.current.contentResolver
    val systemMotionOff = remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val animating = running && !systemMotionOff && WearPowerPolicy.mayAnimate(intent)
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(1)
        val heightPx = with(density) { maxHeight.toPx() }.toInt().coerceAtLeast(1)
        val bufferWidth = (widthPx * RENDER_SCALE).toInt().coerceAtLeast(1)
        val bufferHeight = (heightPx * RENDER_SCALE).toInt().coerceAtLeast(1)

        val session = remember(palette, paletteSeed) { WaveParticleSession(RENDER_SCALE, palette, paletteSeed) }
        val backdrop = remember { BackdropBuffer() }
        val bufferScope = remember { CanvasDrawScope() }
        val screenSize = remember(widthPx, heightPx) { IntSize(widthPx, heightPx) }
        val wavePath = remember { Path() }
        val intensity = tuning.intensity.boundedOrDefault(INTENSITY_SCALE_MIN, INTENSITY_SCALE_MAX)
        SideEffect {
            session.speedScale = tuning.speed.boundedOrDefault(SPEED_SCALE_MIN, SPEED_SCALE_MAX)
            session.densityScale = tuning.density.boundedOrDefault(DENSITY_SCALE_MIN, DENSITY_SCALE_MAX)
        }

        LaunchedEffect(session, animating) {
            if (!animating) return@LaunchedEffect
            var lastFrameNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    val elapsed = if (lastFrameNanos == 0L) 0L else frameNanos - lastFrameNanos
                    if (elapsed >= MIN_FRAME_INTERVAL_NANOS || lastFrameNanos == 0L) {
                        lastFrameNanos = frameNanos
                        session.advance(elapsed / REFERENCE_FRAME_NANOS)
                    }
                }
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val clock = session.time.floatValue
                    val buffer = backdrop.ensure(bufferWidth, bufferHeight, session)
                    val frames = session.takePendingFrames()
                    if (session.resetPending || frames > 0f) {
                        bufferScope.draw(this, layoutDirection, backdrop.canvas, backdrop.size) {
                            renderSession(session, wavePath, FrameStep(frames, clock), animating)
                        }
                    }
                    drawImage(image = buffer, dstSize = screenSize, alpha = intensity)
                },
        )
    }
}

@Immutable
data class WaveParticleTuning(
    val intensity: Float = TUNING_DEFAULT,
    val speed: Float = TUNING_DEFAULT,
    val density: Float = TUNING_DEFAULT,
) {
    companion object {
        val DEFAULT = WaveParticleTuning()
    }
}

private fun Float.boundedOrDefault(min: Float, max: Float): Float =
    if (isFinite()) coerceIn(min, max) else TUNING_DEFAULT

internal class PaletteHues(
    val lineBase: Float,
    val lineStep: Float,
    val particleBase: Float,
    val particleSpread: Float,
)

internal fun rollPaletteHues(palette: WearAnimationPalette, random: Random): PaletteHues = when (palette) {
    WearAnimationPalette.DYNAMIC -> PaletteHues(
        lineBase = (random.nextFloat() * FULL_CIRCLE_DEG - HUE_SPREAD_DEG * HALF + FULL_CIRCLE_DEG) % FULL_CIRCLE_DEG,
        lineStep = WAVE_HUE_STEP_MIN + random.nextFloat() * WAVE_HUE_STEP_SPAN,
        particleBase = random.nextFloat() * FULL_CIRCLE_DEG,
        particleSpread = HUE_SPREAD_DEG,
    )
    WearAnimationPalette.GREEN ->
        rollBandedHues(random, GREEN_HUE_BASE_MIN, GREEN_HUE_BASE_RANGE, GREEN_PARTICLE_HUE_BASE)
    WearAnimationPalette.PINK ->
        rollBandedHues(random, PINK_HUE_BASE_MIN, PINK_HUE_BASE_RANGE, PINK_PARTICLE_HUE_BASE)
    WearAnimationPalette.BLUE ->
        rollBandedHues(random, BLUE_HUE_BASE_MIN, BLUE_HUE_BASE_RANGE, BLUE_PARTICLE_HUE_BASE)
}

private fun rollBandedHues(random: Random, baseMin: Float, baseRange: Float, particleCentre: Float) = PaletteHues(
    lineBase = baseMin + random.nextFloat() * baseRange,
    lineStep = PALETTE_WAVE_STEP_MIN + random.nextFloat() * PALETTE_WAVE_STEP_RANGE,
    particleBase = particleCentre + (random.nextFloat() - HALF) * PALETTE_PARTICLE_SPREAD_DEG,
    particleSpread = PALETTE_PARTICLE_SPREAD_DEG,
)

internal fun waveLineArgb(hue: Float): Int = hslToArgb(hue, WAVE_SATURATION, WAVE_LIGHTNESS)

internal fun particleArgb(hue: Float): Int = hslToArgb(hue, PARTICLE_SATURATION, PARTICLE_LIGHTNESS)

private fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Int {
    val h = ((hue % FULL_CIRCLE_DEG) + FULL_CIRCLE_DEG) % FULL_CIRCLE_DEG
    val chroma = (1f - abs(2f * lightness - 1f)) * saturation
    val sector = h / HUE_SECTOR_DEG
    val second = chroma * (1f - abs(sector % 2f - 1f))
    val (r, g, b) = when (sector.toInt()) {
        0 -> Triple(chroma, second, 0f)
        1 -> Triple(second, chroma, 0f)
        2 -> Triple(0f, chroma, second)
        HUE_SECTOR_CYAN -> Triple(0f, second, chroma)
        HUE_SECTOR_BLUE -> Triple(second, 0f, chroma)
        else -> Triple(chroma, 0f, second)
    }
    val m = lightness - chroma * HALF
    fun channel(value: Float): Int = ((value + m) * CHANNEL_MAX).roundToInt().coerceIn(0, CHANNEL_MAX)
    return OPAQUE_ALPHA or (channel(r) shl RED_SHIFT) or (channel(g) shl GREEN_SHIFT) or channel(b)
}

private class FrameStep(val frames: Float, val clock: Float)

private class BackdropBuffer {
    private var image: ImageBitmap? = null
    lateinit var canvas: Canvas
        private set
    var size: Size = Size.Zero
        private set
    private var sizedSession: WaveParticleSession? = null

    fun ensure(width: Int, height: Int, session: WaveParticleSession): ImageBitmap {
        val current = image
        if (current != null && current.width == width && current.height == height) {
            if (sizedSession !== session) {
                sizedSession = session
                session.resize(width.toFloat(), height.toFloat())
            }
            return current
        }
        val next = ImageBitmap(width, height)
        val nextCanvas = Canvas(next)
        if (current != null) {
            nextCanvas.drawImageRect(
                image = current,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(current.width, current.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(width, height),
                paint = Paint(),
            )
        }
        image = next
        canvas = nextCanvas
        size = Size(width.toFloat(), height.toFloat())
        sizedSession = session
        session.resize(width.toFloat(), height.toFloat())
        return next
    }
}

private class Particle(
    var x: Float,
    var y: Float,
    val radius: Float,
    var vx: Float,
    var vy: Float,
    val hue: Float,
)

private class WaveParticleSession(
    private val scale: Float,
    private val palette: WearAnimationPalette,
    private val paletteSeed: Long?,
) {
    val time = mutableFloatStateOf(0f)

    var width = 0f
        private set
    var height = 0f
        private set
    var waveCount = WAVE_COUNT_MIN
    var stepPx = WAVE_STEP_PX
    var strokePx = WAVE_STROKE_PX
    var baseHue = 0f
    var hueStep = WAVE_HUE_STEP_MIN
    var amplitudeFraction = WAVE_AMPLITUDE_MIN
    var dirX = 1f
    var dirY = 0f
    var normalX = 0f
    var normalY = 1f
    var particles: List<Particle> = emptyList()

    var speedScale = TUNING_DEFAULT
    var densityScale = TUNING_DEFAULT

    val activeParticleCount: Int
        get() = (particles.size * densityScale).roundToInt().coerceIn(0, particles.size)

    private var rampFrames = 0f
    private var pendingFrames = 0f
    private var rolled = false
    var resetPending = true

    val gain: Float
        get() {
            val progress = rampFrames / RAMP_FRAMES
            return RAMP_GAIN_FLOOR + RAMP_GAIN_SPAN * progress * (RAMP_CURVE - progress)
        }

    fun resize(newWidth: Float, newHeight: Float) {
        width = newWidth
        height = newHeight
        if (!rolled) {
            reroll()
            return
        }
        for (particle in particles) {
            particle.x = Random.nextFloat() * width
            particle.y = Random.nextFloat() * height
        }
    }

    private fun reroll() {
        rolled = true
        waveCount = Random.nextInt(WAVE_COUNT_MIN, WAVE_COUNT_MAX + 1)
        stepPx = WAVE_STEP_PX * scale * (WAVE_STEP_JITTER_MIN + Random.nextFloat() * WAVE_STEP_JITTER_SPAN)
        strokePx = WAVE_STROKE_PX * scale
        val hues = rollPaletteHues(palette, paletteSeed?.let { Random(it) } ?: Random.Default)
        baseHue = hues.lineBase
        hueStep = hues.lineStep
        amplitudeFraction = WAVE_AMPLITUDE_MIN + Random.nextFloat() * (WAVE_AMPLITUDE_MAX - WAVE_AMPLITUDE_MIN)

        val angleRad = Math.toRadians((Random.nextFloat() * FULL_CIRCLE_DEG).toDouble())
        dirX = cos(angleRad).toFloat()
        dirY = sin(angleRad).toFloat()
        normalX = -dirY
        normalY = dirX

        particles = rollParticles(hues)
        rampFrames = 0f
        pendingFrames = 0f
        resetPending = true
    }

    fun advance(frames: Float) {
        time.floatValue += TIME_INCREMENT * speedScale * frames
        rampFrames = (rampFrames + frames).coerceAtMost(RAMP_FRAMES.toFloat())
        pendingFrames += frames
        for (index in 0 until activeParticleCount) {
            val particle = particles[index]
            particle.x += particle.vx * frames
            particle.y += particle.vy * frames
            particle.vx = WaveParticleEdge.inward(particle.x, particle.vx, width)
            particle.x = WaveParticleEdge.reflect(particle.x, width)
            particle.vy = WaveParticleEdge.inward(particle.y, particle.vy, height)
            particle.y = WaveParticleEdge.reflect(particle.y, height)
        }
    }

    fun takePendingFrames(): Float {
        val taken = pendingFrames
        pendingFrames = 0f
        return taken
    }

    private fun rollParticles(hues: PaletteHues): List<Particle> {
        val speedMult = SPEED_MULT_MIN + Random.nextFloat() * (SPEED_MULT_MAX - SPEED_MULT_MIN)
        val count = Random.nextInt(PARTICLE_COUNT_MIN, PARTICLE_COUNT_MAX + 1)
        return List(count) {
            val speed = (PARTICLE_BASE_SPEED + Random.nextFloat() * PARTICLE_DIRECTIONAL_BIAS) * speedMult * scale
            val driftSign = if (Random.nextFloat() < COUNTER_DRIFT_CHANCE) COUNTER_DRIFT_SIGN else 1f
            val spread = PARTICLE_RANDOM_SPREAD * speedMult * scale
            val radiusSpan = PARTICLE_RADIUS_MAX - PARTICLE_RADIUS_MIN
            Particle(
                x = Random.nextFloat() * width,
                y = Random.nextFloat() * height,
                radius = (PARTICLE_RADIUS_MIN + Random.nextFloat() * radiusSpan) * scale,
                vx = dirX * speed * driftSign + (Random.nextFloat() - HALF) * spread,
                vy = dirY * speed * driftSign + (Random.nextFloat() - HALF) * spread,
                hue = (hues.particleBase + (Random.nextFloat() - HALF) * hues.particleSpread + FULL_CIRCLE_DEG) %
                    FULL_CIRCLE_DEG,
            )
        }
    }
}

private class WaveGeometry(
    val centerX: Float,
    val centerY: Float,
    val travelSpan: Float,
    val laneSpacing: Float,
)

private fun DrawScope.renderSession(
    session: WaveParticleSession,
    wavePath: Path,
    step: FrameStep,
    animating: Boolean,
) {
    if (!session.resetPending) {
        drawFrame(session, wavePath, step)
        return
    }
    session.resetPending = false
    drawRect(color = Color.Black)
    if (animating) {
        drawFrame(session, wavePath, FrameStep(1f, step.clock))
        return
    }
    repeat(RAMP_FRAMES) {
        session.advance(1f)
        drawFrame(session, wavePath, FrameStep(1f, session.time.floatValue))
    }
    session.takePendingFrames()
}

private fun DrawScope.drawFrame(session: WaveParticleSession, wavePath: Path, step: FrameStep) {
    val washAlpha = 1f - (1f - WASH_ALPHA).pow(step.frames)
    drawRect(color = Color.Black.copy(alpha = washAlpha))

    val time = step.clock
    val gain = session.gain
    val shorterEdge = minOf(size.width, size.height)
    val drift = sin((time * CENTER_DRIFT_RATE).toDouble()).toFloat() * shorterEdge * CENTER_DRIFT_FRACTION
    val geometry = WaveGeometry(
        centerX = size.width * HALF + session.dirX * drift,
        centerY = size.height * HALF + session.dirY * drift,
        travelSpan = hypot(size.width, size.height) + session.stepPx * TRAVEL_MARGIN_STEPS,
        laneSpacing = shorterEdge * WAVE_LANE_SPACING_FRACTION,
    )

    for (lane in 0 until session.waveCount) {
        drawWave(session, geometry, lane, time, wavePath)
    }
    val particleAlpha = (PARTICLE_ALPHA_BASE + PARTICLE_ALPHA_GAIN * gain) * OPACITY_SCALE
    for (index in 0 until session.activeParticleCount) {
        val particle = session.particles[index]
        drawCircle(
            color = Color.hsl(particle.hue, PARTICLE_SATURATION, PARTICLE_LIGHTNESS, particleAlpha),
            radius = particle.radius,
            center = Offset(particle.x, particle.y),
        )
    }
}

private fun DrawScope.drawWave(
    session: WaveParticleSession,
    geometry: WaveGeometry,
    lane: Int,
    time: Float,
    wavePath: Path,
) {
    val gain = session.gain
    val phaseShift = lane * WAVE_PHASE_STEP
    val bandOffset = (lane - (session.waveCount - 1) * HALF) * geometry.laneSpacing
    val envelopePhase = (time * WAVE_ENVELOPE_RATE + lane * WAVE_ENVELOPE_LANE_STEP).toDouble()
    val envelope = WAVE_ENVELOPE_BASE + WAVE_ENVELOPE_SWING * abs(sin(envelopePhase)).toFloat()
    val amplitude = size.height * session.amplitudeFraction * gain * envelope

    wavePath.reset()
    var distance = -geometry.travelSpan * HALF
    var first = true
    while (distance <= geometry.travelSpan * HALF) {
        val displacement = sin((distance * WAVE_FREQUENCY + time + phaseShift).toDouble()).toFloat() * amplitude
        val pointX = geometry.centerX + session.dirX * distance + session.normalX * (bandOffset + displacement)
        val pointY = geometry.centerY + session.dirY * distance + session.normalY * (bandOffset + displacement)
        if (first) {
            wavePath.moveTo(pointX, pointY)
            first = false
        } else {
            wavePath.lineTo(pointX, pointY)
        }
        distance += session.stepPx
    }

    val hue = (session.baseHue + lane * session.hueStep) % FULL_CIRCLE_DEG
    val alpha = (WAVE_ALPHA_BASE + WAVE_ALPHA_GAIN * gain) * OPACITY_SCALE
    drawPath(
        path = wavePath,
        color = Color.hsl(hue, WAVE_SATURATION, WAVE_LIGHTNESS, alpha),
        style = Stroke(width = session.strokePx),
    )
}
