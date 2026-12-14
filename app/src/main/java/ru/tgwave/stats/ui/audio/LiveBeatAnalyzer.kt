package ru.tgwave.stats.ui.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class BeatFrame(
    val kick: Float,
    val snare: Float,
    val bass: Float,
    val mid: Float,
    val level: Float,
    val bands: FloatArray,
    val peaks: FloatArray,
    val isLiveAudioFft: Boolean,
    val effectiveBpm: Int
)

private class LiveAudioTelemetry {
    private val lock = Any()
    private var pendingKickImpulse: Float = 0f
    private var pendingSnareImpulse: Float = 0f
    private var targetBass: Float = 0f
    private var targetMid: Float = 0f
    private var targetLevel: Float = 0f
    private val targetBands = FloatArray(12)
    private var visualizerLive: Boolean = false
    private var offloadDead: Boolean = false

    fun publishFrame(
        kickImpulse: Float,
        snareImpulse: Float,
        bass: Float,
        mid: Float,
        level: Float,
        bands: FloatArray,
        live: Boolean,
        dead: Boolean
    ) {
        synchronized(lock) {
            if (kickImpulse > pendingKickImpulse) pendingKickImpulse = kickImpulse
            if (snareImpulse > pendingSnareImpulse) pendingSnareImpulse = snareImpulse
            targetBass = bass
            targetMid = mid
            targetLevel = level
            System.arraycopy(bands, 0, targetBands, 0, 12)
            visualizerLive = live
            offloadDead = dead
        }
    }

    fun markUnavailable() {
        synchronized(lock) {
            visualizerLive = false
            offloadDead = true
        }
    }

    fun reset() {
        synchronized(lock) {
            pendingKickImpulse = 0f
            pendingSnareImpulse = 0f
            targetBass = 0f
            targetMid = 0f
            targetLevel = 0f
            targetBands.fill(0f)
            visualizerLive = false
            offloadDead = false
        }
    }

    fun consumeInto(outBands: FloatArray): TelemetrySnapshot {
        synchronized(lock) {
            val k = pendingKickImpulse
            val s = pendingSnareImpulse
            pendingKickImpulse = 0f
            pendingSnareImpulse = 0f
            System.arraycopy(targetBands, 0, outBands, 0, 12)
            return TelemetrySnapshot(
                kickImpulse = k,
                snareImpulse = s,
                bass = targetBass,
                mid = targetMid,
                level = targetLevel,
                useLiveFft = visualizerLive && !offloadDead
            )
        }
    }
}

private class TelemetrySnapshot(
    val kickImpulse: Float,
    val snareImpulse: Float,
    val bass: Float,
    val mid: Float,
    val level: Float,
    val useLiveFft: Boolean
)

fun hasRecordAudioPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun rememberAudioSyncPermissionState(
    onGrantedChanged: (Boolean) -> Unit = {}
): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(hasRecordAudioPermission(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = hasRecordAudioPermission(context)
                if (now != granted) {
                    granted = now
                    onGrantedChanged(now)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { ok ->
        granted = ok || hasRecordAudioPermission(context)
        onGrantedChanged(granted)
    }

    val requestPermission = remember(launcher) {
        { launcher.launch(Manifest.permission.RECORD_AUDIO) }
    }
    return granted to requestPermission
}

@Composable
fun rememberLiveBeatFrame(
    isPlaying: Boolean,
    positionMs: Long,
    trackBpm: Int?,
    hasAudioPermission: Boolean
): BeatFrame {
    val targetBpm = (trackBpm ?: 120).coerceIn(55, 210)
    val telemetry = remember { LiveAudioTelemetry() }

    var frame by remember {
        mutableStateOf(
            BeatFrame(
                kick = 0f,
                snare = 0f,
                bass = 0f,
                mid = 0f,
                level = 0f,
                bands = FloatArray(12),
                peaks = FloatArray(12),
                isLiveAudioFft = false,
                effectiveBpm = targetBpm
            )
        )
    }

    // Synchronize smooth local clock to incoming 500ms MediaSession position updates (for BPM fallback)
    var anchorPositionMs by remember { mutableLongStateOf(positionMs) }
    var anchorElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(positionMs, isPlaying) {
        anchorPositionMs = positionMs
        anchorElapsedMs = SystemClock.elapsedRealtime()
    }

    // Mode A: High-rate 60Hz Visualizer(0).getFft() polling with true Spectral Flux beat onset detection
    LaunchedEffect(isPlaying, hasAudioPermission) {
        telemetry.reset()
        if (!isPlaying || !hasAudioPermission) return@LaunchedEffect

        withContext(Dispatchers.Default) {
            var visualizer: Visualizer? = null
            try {
                val v = Visualizer(0)
                visualizer = v
                v.enabled = false

                val sizeRange = Visualizer.getCaptureSizeRange()
                val minSz = sizeRange.getOrElse(0) { 128 }
                val maxSz = sizeRange.getOrElse(1) { 1024 }
                val desiredSize = 1024.coerceIn(minSz, maxSz)
                v.captureSize = desiredSize

                // Preserve natural dynamics so kicks punch cleanly above background instruments
                runCatching { v.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED }
                v.enabled = true

                val sampleRateHz = (v.samplingRate / 1000f).coerceIn(22050f, 96000f)
                val binHz = sampleRateHz / desiredSize.toFloat()
                val half = desiredSize / 2
                val fftBytes = ByteArray(desiredSize)
                val mags = FloatArray(half)
                val currLog = FloatArray(half)
                val prevLog = FloatArray(half)
                var hasPrev = false

                val kickEndBin = maxOf(3, (175f / binHz).toInt()).coerceAtMost(half - 1)
                val snareStartBin = (220f / binHz).toInt().coerceIn(2, (half - 2).coerceAtLeast(2))
                val snareEndBin = (4200f / binHz).toInt().coerceIn(snareStartBin, half - 1)

                val kickRing = FloatArray(36)
                var kickRingIdx = 0
                var kickRingCount = 0
                val snareRing = FloatArray(36)
                var snareRingIdx = 0
                var snareRingCount = 0

                var lastKickMs = 0L
                var lastSnareMs = 0L

                val baseEdges = intArrayOf(1, 2, 3, 4, 6, 9, 14, 22, 35, 57, 93, 151, 241)
                val binScale = desiredSize / 1024f
                val bandStarts = IntArray(12) { b ->
                    (baseEdges[b] * binScale).toInt().coerceIn(1, half - 1)
                }
                val bandEnds = IntArray(12) { b ->
                    maxOf(bandStarts[b], (baseEdges[b + 1] * binScale).toInt().coerceAtMost(half - 1))
                }
                val bandCeil = FloatArray(12) { 1.1f }
                val bandTargets = FloatArray(12)

                val startedAsPlayedMs = SystemClock.elapsedRealtime()
                var fallbackNormalized = false
                var normalizedStartMs = 0L
                var lastNonSilentMs = 0L
                var consecutiveFailures = 0

                while (isActive) {
                    val status = runCatching { v.getFft(fftBytes) }.getOrDefault(-1)
                    val nowMs = SystemClock.elapsedRealtime()

                    if (status != Visualizer.SUCCESS) {
                        consecutiveFailures++
                        if (consecutiveFailures > 20) {
                            telemetry.markUnavailable()
                            break
                        }
                        delay(16L)
                        continue
                    }
                    consecutiveFailures = 0

                    var maxMag = 0f
                    for (k in 1 until half) {
                        val re = fftBytes[2 * k].toFloat()
                        val im = fftBytes[2 * k + 1].toFloat()
                        val m = hypot(re, im)
                        mags[k] = m
                        currLog[k] = ln(1f + m * 1.4f)
                        if (m > maxMag) maxMag = m
                    }

                    if (maxMag >= 1.5f) {
                        lastNonSilentMs = nowMs
                    } else if (!fallbackNormalized && lastNonSilentMs == 0L && (nowMs - startedAsPlayedMs) > 1200L) {
                        // Switch once to normalized capture if device volume is low
                        fallbackNormalized = true
                        normalizedStartMs = nowMs
                        runCatching {
                            v.enabled = false
                            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
                            v.enabled = true
                        }
                    }

                    val offloadDead = lastNonSilentMs == 0L &&
                        fallbackNormalized &&
                        (nowMs - normalizedStartMs) > 1800L

                    var bassRawSum = 0f
                    var kickFluxSum = 0f
                    for (k in 1..kickEndBin) {
                        bassRawSum += mags[k]
                        if (hasPrev) {
                            val diff = currLog[k] - prevLog[k]
                            if (diff > 0f) kickFluxSum += diff
                        }
                    }
                    val kickCount = kickEndBin.coerceAtLeast(1)
                    val bassRaw = bassRawSum / kickCount
                    val kickFlux = kickFluxSum / kickCount

                    var midRawSum = 0f
                    var snareFluxSum = 0f
                    for (k in snareStartBin..snareEndBin) {
                        midRawSum += mags[k]
                        if (hasPrev) {
                            val diff = currLog[k] - prevLog[k]
                            if (diff > 0f) snareFluxSum += diff
                        }
                    }
                    val snareCount = (snareEndBin - snareStartBin + 1).coerceAtLeast(1)
                    val midRaw = midRawSum / snareCount
                    val snareFlux = snareFluxSum / snareCount

                    var kickImpulse = 0f
                    var snareImpulse = 0f

                    if (hasPrev) {
                        kickRing[kickRingIdx] = kickFlux
                        kickRingIdx = (kickRingIdx + 1) % kickRing.size
                        if (kickRingCount < kickRing.size) kickRingCount++

                        snareRing[snareRingIdx] = snareFlux
                        snareRingIdx = (snareRingIdx + 1) % snareRing.size
                        if (snareRingCount < snareRing.size) snareRingCount++

                        if (kickRingCount >= 6) {
                            val (kMean, kStd) = meanAndStd(kickRing, kickRingCount)
                            val kThresh = maxOf(0.14f, kMean + 1.35f * kStd)
                            if (kickFlux > kThresh && bassRaw > 0.8f && (nowMs - lastKickMs) >= 135L) {
                                kickImpulse = ((kickFlux - kThresh) / (kStd * 2.0f + 0.25f)).coerceIn(0.45f, 1f)
                                lastKickMs = nowMs
                            }
                        }

                        if (snareRingCount >= 6) {
                            val (sMean, sStd) = meanAndStd(snareRing, snareRingCount)
                            val sThresh = maxOf(0.12f, sMean + 1.45f * sStd)
                            if (snareFlux > sThresh && midRaw > 0.5f && (nowMs - lastSnareMs) >= 120L) {
                                snareImpulse = ((snareFlux - sThresh) / (sStd * 2.0f + 0.22f)).coerceIn(0.40f, 1f)
                                lastSnareMs = nowMs
                            }
                        }
                    }

                    System.arraycopy(currLog, 0, prevLog, 0, half)
                    hasPrev = true

                    if (maxMag < 0.8f) {
                        bandTargets.fill(0f)
                        telemetry.publishFrame(
                            kickImpulse = 0f,
                            snareImpulse = 0f,
                            bass = 0f,
                            mid = 0f,
                            level = 0f,
                            bands = bandTargets,
                            live = true,
                            dead = offloadDead
                        )
                    } else {
                        var sumBands = 0f
                        for (b in 0 until 12) {
                            val start = bandStarts[b]
                            val end = bandEnds[b]
                            var sumSq = 0f
                            val cnt = (end - start + 1).coerceAtLeast(1)
                            for (k in start..end) {
                                val m = mags[k]
                                sumSq += m * m
                            }
                            val rms = sqrt(sumSq / cnt.toFloat())
                            val tilted = ln(1f + rms * (1.25f + b * 0.30f))
                            bandCeil[b] = maxOf(tilted, bandCeil[b] * 0.996f, 0.9f)
                            val norm = ((tilted - bandCeil[b] * 0.12f) /
                                (bandCeil[b] * 0.88f).coerceAtLeast(0.4f))
                                .coerceIn(0f, 1f)
                                .pow(1.25f)
                            bandTargets[b] = norm
                            sumBands += norm
                        }

                        val bassNorm = ((bandTargets[0] + bandTargets[1] + bandTargets[2]) / 3f).coerceIn(0f, 1f)
                        val midNorm = ((bandTargets[5] + bandTargets[6] + bandTargets[7]) / 3f).coerceIn(0f, 1f)
                        val levelNorm = (sumBands / 12f).coerceIn(0f, 1f)

                        telemetry.publishFrame(
                            kickImpulse = kickImpulse,
                            snareImpulse = snareImpulse,
                            bass = bassNorm,
                            mid = midNorm,
                            level = levelNorm,
                            bands = bandTargets,
                            live = true,
                            dead = offloadDead
                        )
                    }

                    delay(16L)
                }
            } catch (_: Throwable) {
                telemetry.markUnavailable()
            } finally {
                runCatching { visualizer?.enabled = false }
                runCatching { visualizer?.release() }
            }
        }
    }

    // Mode B: Smooth 60/120fps render loop consuming DSP telemetry or phase-locked BPM fallback
    LaunchedEffect(isPlaying, targetBpm, hasAudioPermission) {
        if (!isPlaying) {
            var currentKick = frame.kick
            var currentSnare = frame.snare
            var currentBass = frame.bass
            var currentMid = frame.mid
            var currentLevel = frame.level
            val currentBands = frame.bands.copyOf()
            val currentPeaks = frame.peaks.copyOf()
            repeat(20) {
                withFrameNanos {
                    currentKick *= 0.78f
                    currentSnare *= 0.78f
                    currentBass *= 0.78f
                    currentMid *= 0.78f
                    currentLevel *= 0.78f
                    for (i in 0 until 12) {
                        currentBands[i] *= 0.76f
                        currentPeaks[i] *= 0.84f
                    }
                    frame = BeatFrame(
                        kick = if (currentKick < 0.01f) 0f else currentKick,
                        snare = if (currentSnare < 0.01f) 0f else currentSnare,
                        bass = if (currentBass < 0.01f) 0f else currentBass,
                        mid = if (currentMid < 0.01f) 0f else currentMid,
                        level = if (currentLevel < 0.01f) 0f else currentLevel,
                        bands = currentBands.copyOf(),
                        peaks = currentPeaks.copyOf(),
                        isLiveAudioFft = false,
                        effectiveBpm = targetBpm
                    )
                }
            }
            return@LaunchedEffect
        }

        var smoothKick = frame.kick
        var smoothSnare = frame.snare
        var smoothBass = frame.bass
        var smoothMid = frame.mid
        var smoothLevel = frame.level
        val smoothBands = frame.bands.copyOf()
        val smoothPeaks = frame.peaks.copyOf()
        val peakHoldUntilMs = LongArray(12)
        val rawBandsBuffer = FloatArray(12)

        var lastFrameNs = withFrameNanos { it }
        while (true) {
            withFrameNanos { nowNs ->
                val dt = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastFrameNs = nowNs
                val nowMs = SystemClock.elapsedRealtime()

                val snap = telemetry.consumeInto(rawBandsBuffer)
                if (hasAudioPermission && snap.useLiveFft) {
                    smoothKick = max(snap.kickImpulse, smoothKick * exp(-dt * 10.5f))
                    smoothSnare = max(snap.snareImpulse, smoothSnare * exp(-dt * 12.0f))

                    smoothBass = if (snap.bass > smoothBass) {
                        smoothBass + (snap.bass - smoothBass) * 0.72f
                    } else {
                        maxOf(snap.bass, smoothBass - dt * 3.8f, 0f)
                    }
                    smoothMid = if (snap.mid > smoothMid) {
                        smoothMid + (snap.mid - smoothMid) * 0.72f
                    } else {
                        maxOf(snap.mid, smoothMid - dt * 3.8f, 0f)
                    }
                    smoothLevel = if (snap.level > smoothLevel) {
                        smoothLevel + (snap.level - smoothLevel) * 0.68f
                    } else {
                        maxOf(snap.level, smoothLevel - dt * 3.4f, 0f)
                    }

                    for (b in 0 until 12) {
                        val target = rawBandsBuffer[b]
                        val cur = smoothBands[b]
                        val next = if (target > cur) {
                            cur + (target - cur) * 0.72f
                        } else {
                            maxOf(target, cur - dt * 3.8f, 0f)
                        }
                        smoothBands[b] = next

                        if (next >= smoothPeaks[b]) {
                            smoothPeaks[b] = next
                            peakHoldUntilMs[b] = nowMs + 120L
                        } else if (nowMs > peakHoldUntilMs[b]) {
                            smoothPeaks[b] = maxOf(next, smoothPeaks[b] - dt * 1.15f)
                        }
                    }

                    frame = BeatFrame(
                        kick = smoothKick.coerceIn(0f, 1f),
                        snare = smoothSnare.coerceIn(0f, 1f),
                        bass = smoothBass.coerceIn(0f, 1f),
                        mid = smoothMid.coerceIn(0f, 1f),
                        level = smoothLevel.coerceIn(0f, 1f),
                        bands = smoothBands.copyOf(),
                        peaks = smoothPeaks.copyOf(),
                        isLiveAudioFft = true,
                        effectiveBpm = targetBpm
                    )
                } else {
                    val smoothPosMs = anchorPositionMs + (nowMs - anchorElapsedMs).coerceAtLeast(0L)
                    val beats = (smoothPosMs / 1000.0) * (targetBpm / 60.0)
                    val cycle = (beats % 1.0).toFloat()
                    val kick = (1f - cycle).coerceIn(0f, 1f).let { it * it * it }
                    val snareCycle = ((beats + 0.5) % 1.0).toFloat()
                    val snare = (1f - snareCycle).coerceIn(0f, 1f).let { it * it * it * it }
                    val groove = ((sin(beats * 2.0 * PI) + 1.0) * 0.5).toFloat()

                    val synthBands = FloatArray(12) { idx ->
                        val harmonic = ((sin(beats * 2.0 * PI + idx * 0.75) + 1.0) * 0.5).toFloat()
                        val raw = when {
                            idx <= 3 -> kick * 0.85f + groove * 0.15f
                            idx <= 7 -> snare * 0.55f + harmonic * 0.35f + kick * 0.10f
                            else -> snare * 0.40f + harmonic * 0.45f + kick * 0.15f
                        }
                        raw.coerceIn(0.06f, 1f)
                    }
                    val synthPeaks = FloatArray(12) { idx ->
                        val next = synthBands[idx]
                        if (next >= smoothPeaks[idx]) {
                            smoothPeaks[idx] = next
                            peakHoldUntilMs[idx] = nowMs + 120L
                        } else if (nowMs > peakHoldUntilMs[idx]) {
                            smoothPeaks[idx] = maxOf(next, smoothPeaks[idx] - dt * 1.15f)
                        }
                        smoothPeaks[idx]
                    }
                    val synthBass = (kick * 0.75f + groove * 0.25f).coerceIn(0f, 1f)
                    val synthMid = (snare * 0.60f + groove * 0.40f).coerceIn(0f, 1f)

                    frame = BeatFrame(
                        kick = kick,
                        snare = snare,
                        bass = synthBass,
                        mid = synthMid,
                        level = ((synthBass + synthMid) * 0.5f).coerceIn(0f, 1f),
                        bands = synthBands,
                        peaks = synthPeaks,
                        isLiveAudioFft = false,
                        effectiveBpm = targetBpm
                    )
                }
            }
        }
    }

    return frame
}

private fun meanAndStd(values: FloatArray, count: Int): Pair<Float, Float> {
    var sum = 0f
    for (i in 0 until count) sum += values[i]
    val mean = sum / count.toFloat()
    var sq = 0f
    for (i in 0 until count) {
        val d = values[i] - mean
        sq += d * d
    }
    return mean to sqrt(sq / count.toFloat())
}
