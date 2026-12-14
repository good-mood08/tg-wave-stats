package ru.tgwave.stats.ui.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Build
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
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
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
    private var lockedPeriodMs: Float = 500f
    private var measuredPhase: Float = 0f
    private var measuredAtMs: Long = 0L
    private var confidence: Float = 0f
    private var hasValidBeatLock: Boolean = false

    private var bass: Float = 0f
    private var mid: Float = 0f
    private var level: Float = 0f
    private val bands = FloatArray(12)
    private var visualizerLive: Boolean = false
    private var offloadDead: Boolean = false

    fun publishSpectrum(
        bass: Float,
        mid: Float,
        level: Float,
        newBands: FloatArray,
        live: Boolean,
        dead: Boolean
    ) {
        synchronized(lock) {
            this.bass = bass
            this.mid = mid
            this.level = level
            System.arraycopy(newBands, 0, bands, 0, 12)
            visualizerLive = live
            offloadDead = dead
        }
    }

    fun publishBeatLock(
        periodMs: Float,
        phase: Float,
        atMs: Long,
        confidence: Float
    ) {
        synchronized(lock) {
            this.lockedPeriodMs = periodMs
            this.measuredPhase = phase
            this.measuredAtMs = atMs
            this.confidence = confidence
            this.hasValidBeatLock = true
        }
    }

    fun markUnavailable() {
        synchronized(lock) {
            visualizerLive = false
            offloadDead = true
            hasValidBeatLock = false
        }
    }

    fun reset(defaultPeriodMs: Float) {
        synchronized(lock) {
            lockedPeriodMs = defaultPeriodMs
            measuredPhase = 0f
            measuredAtMs = 0L
            confidence = 0f
            hasValidBeatLock = false
            bass = 0f
            mid = 0f
            level = 0f
            bands.fill(0f)
            visualizerLive = false
            offloadDead = false
        }
    }

    fun readInto(outBands: FloatArray): TelemetrySnapshot {
        synchronized(lock) {
            System.arraycopy(bands, 0, outBands, 0, 12)
            return TelemetrySnapshot(
                lockedPeriodMs = lockedPeriodMs,
                measuredPhase = measuredPhase,
                measuredAtMs = measuredAtMs,
                confidence = confidence,
                hasValidBeatLock = hasValidBeatLock,
                bass = bass,
                mid = mid,
                level = level,
                useLiveFft = visualizerLive && !offloadDead
            )
        }
    }
}

private class TelemetrySnapshot(
    val lockedPeriodMs: Float,
    val measuredPhase: Float,
    val measuredAtMs: Long,
    val confidence: Float,
    val hasValidBeatLock: Boolean,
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

private fun detectOutputLatencyMs(context: Context): Float {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 35f
    val devices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return 35f
    val isBluetooth = devices.any { dev ->
        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= 31 && (
                dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                ))
    }
    return if (isBluetooth) 170f else 35f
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
    hasAudioPermission: Boolean,
    trackKey: String? = null
): BeatFrame {
    val context = LocalContext.current
    val targetBpm = (trackBpm ?: 120).coerceIn(55, 210)
    val initialPeriodMs = (60_000f / targetBpm.toFloat()).coerceIn(340f, 840f)
    val telemetry = remember { LiveAudioTelemetry() }
    val outputLatencyMs = remember(context, isPlaying, hasAudioPermission, trackKey) {
        detectOutputLatencyMs(context)
    }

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
    LaunchedEffect(positionMs, isPlaying, trackKey) {
        anchorPositionMs = positionMs
        anchorElapsedMs = SystemClock.elapsedRealtime()
    }

    // Mode A: 50Hz (20ms hop) Visualizer(0).getFft() + Autocorrelation Tempo + Comb Phase-Lock (PLL)
    LaunchedEffect(isPlaying, hasAudioPermission, trackKey, trackBpm) {
        telemetry.reset(initialPeriodMs)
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

                // Preserve true audio dynamics for clear onset beats
                runCatching { v.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED }
                v.enabled = true

                val sampleRateHz = (v.samplingRate / 1000f).coerceIn(22050f, 96000f)
                val binHz = sampleRateHz / desiredSize.toFloat()
                val half = desiredSize / 2

                val fftBytes = ByteArray(desiredSize)
                val prevFftBytes = ByteArray(desiredSize)
                var hasPrevBytes = false

                val mags = FloatArray(half)
                val sqrtMag = FloatArray(half)
                val prevSqrt = FloatArray(half)
                var hasPrevSqrt = false

                val bassStartBin = maxOf(1, (45f / binHz).toInt()).coerceAtMost(half - 1)
                val bassEndBin = maxOf(bassStartBin + 2, (160f / binHz).toInt()).coerceAtMost(half - 1)
                val percStartBin = (bassEndBin + 1).coerceAtMost(half - 1)
                val percEndBin = maxOf(percStartBin, (3200f / binHz).toInt()).coerceAtMost(half - 1)

                val baseEdges = intArrayOf(1, 2, 3, 4, 6, 9, 14, 22, 35, 57, 93, 151, 241)
                val binScale = desiredSize / 1024f
                val bandStarts = IntArray(12) { b ->
                    (baseEdges[b] * binScale).toInt().coerceIn(1, half - 1)
                }
                val bandEnds = IntArray(12) { b ->
                    maxOf(bandStarts[b], (baseEdges[b + 1] * binScale).toInt().coerceAtMost(half - 1))
                }
                val tiltWeights = floatArrayOf(
                    0.75f, 0.92f, 1.00f, 1.08f, 1.18f, 1.28f,
                    1.40f, 1.52f, 1.68f, 1.88f, 2.12f, 2.40f
                )
                val weightedRms = FloatArray(12)
                val bandTargets = FloatArray(12)
                var globalRef = 4.0f

                // 20ms hop -> 200 samples = 4.0 seconds of onset strength history
                val hopMs = 20f
                val ossCap = 200
                val ossRing = FloatArray(ossCap)
                var ossHead = 0
                var ossCount = 0
                val ossLinear = FloatArray(ossCap)
                val ossDemeaned = FloatArray(ossCap)

                val minLag = 17 // 340ms -> ~176 BPM
                val maxLag = 42 // 840ms -> ~71 BPM
                val lagScores = FloatArray(maxLag - minLag + 1)

                var bpmPrior: Float? = trackBpm?.toFloat()
                if (bpmPrior != null) {
                    while (bpmPrior < 72f) bpmPrior *= 2f
                    while (bpmPrior > 172f) bpmPrior *= 0.5f
                }

                var lockedPeriodMs = initialPeriodMs
                var hasPeriodLock = false
                var tickCount = 0

                val startedAsPlayedMs = SystemClock.elapsedRealtime()
                var fallbackNormalized = false
                var normalizedStartMs = 0L
                var lastNonSilentMs = 0L
                var consecutiveFailures = 0

                while (isActive) {
                    val loopStartMs = SystemClock.elapsedRealtime()
                    val status = runCatching { v.getFft(fftBytes) }.getOrDefault(-1)

                    if (status != Visualizer.SUCCESS) {
                        consecutiveFailures++
                        if (consecutiveFailures > 20) {
                            telemetry.markUnavailable()
                            break
                        }
                        delay(20L)
                        continue
                    }
                    consecutiveFailures = 0

                    val isDuplicateFrame = hasPrevBytes && fftBytes.contentEquals(prevFftBytes)
                    if (!isDuplicateFrame) {
                        System.arraycopy(fftBytes, 0, prevFftBytes, 0, desiredSize)
                        hasPrevBytes = true

                        var maxMag = 0f
                        for (k in 1 until half) {
                            val re = fftBytes[2 * k].toFloat()
                            val im = fftBytes[2 * k + 1].toFloat()
                            val m = hypot(re, im)
                            mags[k] = m
                            sqrtMag[k] = sqrt(m)
                            if (m > maxMag) maxMag = m
                        }

                        if (maxMag >= 1.5f) {
                            lastNonSilentMs = loopStartMs
                        } else if (!fallbackNormalized && lastNonSilentMs == 0L && (loopStartMs - startedAsPlayedMs) > 1500L) {
                            fallbackNormalized = true
                            normalizedStartMs = loopStartMs
                            runCatching {
                                v.enabled = false
                                v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
                                v.enabled = true
                            }
                        }

                        val offloadDead = lastNonSilentMs == 0L &&
                            fallbackNormalized &&
                            (loopStartMs - normalizedStartMs) > 1800L

                        // Sub-band Spectral Flux using square-root magnitude compression
                        val ossSample = if (hasPrevSqrt && maxMag >= 1.0f) {
                            var bassFluxSum = 0f
                            val bassCnt = (bassEndBin - bassStartBin + 1).coerceAtLeast(1)
                            for (k in bassStartBin..bassEndBin) {
                                val d = sqrtMag[k] - prevSqrt[k]
                                if (d > 0f) bassFluxSum += d
                            }
                            var percFluxSum = 0f
                            val percCnt = (percEndBin - percStartBin + 1).coerceAtLeast(1)
                            for (k in percStartBin..percEndBin) {
                                val d = sqrtMag[k] - prevSqrt[k]
                                if (d > 0f) percFluxSum += d
                            }
                            (bassFluxSum / bassCnt.toFloat()) + (percFluxSum / percCnt.toFloat()) * 0.35f
                        } else {
                            0f
                        }
                        System.arraycopy(sqrtMag, 0, prevSqrt, 0, half)
                        hasPrevSqrt = true

                        ossRing[ossHead] = ossSample
                        ossHead = (ossHead + 1) % ossCap
                        if (ossCount < ossCap) ossCount++

                        // Honest Global-Reference 12-Band Spectrum
                        if (maxMag < 0.8f) {
                            bandTargets.fill(0f)
                            telemetry.publishSpectrum(
                                bass = 0f,
                                mid = 0f,
                                level = 0f,
                                newBands = bandTargets,
                                live = true,
                                dead = offloadDead
                            )
                        } else {
                            var frameMaxWeighted = 0f
                            for (b in 0 until 12) {
                                val start = bandStarts[b]
                                val end = bandEnds[b]
                                val cnt = (end - start + 1).coerceAtLeast(1)
                                var sumSq = 0f
                                for (k in start..end) {
                                    val m = mags[k]
                                    sumSq += m * m
                                }
                                val rms = sqrt(sumSq / cnt.toFloat())
                                val w = rms * tiltWeights[b]
                                weightedRms[b] = w
                                if (w > frameMaxWeighted) frameMaxWeighted = w
                            }

                            globalRef = maxOf(frameMaxWeighted * 0.85f, globalRef * 0.996f, 4.0f)

                            var sumBands = 0f
                            for (b in 0 until 12) {
                                val ratio = (weightedRms[b] / globalRef).coerceIn(0f, 1f)
                                val norm = sqrt(ratio).pow(1.25f)
                                bandTargets[b] = norm
                                sumBands += norm
                            }

                            val bassNorm = ((bandTargets[0] + bandTargets[1] + bandTargets[2]) / 3f).coerceIn(0f, 1f)
                            val midNorm = ((bandTargets[5] + bandTargets[6] + bandTargets[7]) / 3f).coerceIn(0f, 1f)
                            val levelNorm = (sumBands / 12f).coerceIn(0f, 1f)

                            telemetry.publishSpectrum(
                                bass = bassNorm,
                                mid = midNorm,
                                level = levelNorm,
                                newBands = bandTargets,
                                live = true,
                                dead = offloadDead
                            )
                        }
                    } else {
                        // Exact 20ms clock preservation when HAL repeats identical FFT buffer
                        ossRing[ossHead] = 0f
                        ossHead = (ossHead + 1) % ossCap
                        if (ossCount < ossCap) ossCount++
                    }

                    tickCount++
                    if (tickCount % 12 == 0 && ossCount >= 75) {
                        val oldestStart = (ossHead - ossCount + ossCap) % ossCap
                        var meanOss = 0f
                        for (i in 0 until ossCount) {
                            val vOss = ossRing[(oldestStart + i) % ossCap]
                            ossLinear[i] = vOss
                            meanOss += vOss
                        }
                        meanOss /= ossCount.toFloat()

                        if (meanOss > 0.008f) {
                            val sub = meanOss * 0.6f
                            for (i in 0 until ossCount) {
                                ossDemeaned[i] = (ossLinear[i] - sub).coerceAtLeast(0f)
                            }

                            // 1) Autocorrelation Tempo Estimation (71..176 BPM)
                            var bestLag = minLag
                            var bestLagScore = -1f
                            for (lag in minLag..maxLag) {
                                val limit = ossCount - lag
                                if (limit <= 4) continue
                                var sum = 0f
                                for (i in 0 until limit) {
                                    sum += ossDemeaned[i] * ossDemeaned[i + lag]
                                }
                                var score = sum / limit.toFloat()

                                val doubleLag = lag * 2
                                if (doubleLag < ossCount - 4) {
                                    val hLimit = ossCount - doubleLag
                                    var hSum = 0f
                                    for (i in 0 until hLimit) {
                                        hSum += ossDemeaned[i] * ossDemeaned[i + doubleLag]
                                    }
                                    score += 0.45f * (hSum / hLimit.toFloat())
                                }

                                val bpmAtLag = 60_000f / (lag * hopMs)
                                val logRatio = ln(bpmAtLag / 118f)
                                score *= exp(-logRatio * logRatio / (2f * 0.45f * 0.45f))

                                if (bpmPrior != null && abs(bpmAtLag - bpmPrior) <= bpmPrior * 0.06f) {
                                    score *= 1.75f
                                }

                                lagScores[lag - minLag] = score
                                if (score > bestLagScore) {
                                    bestLagScore = score
                                    bestLag = lag
                                }
                            }

                            var refinedLag = bestLag.toFloat()
                            if (bestLag in (minLag + 1) until maxLag) {
                                val y0 = lagScores[bestLag - 1 - minLag]
                                val y1 = lagScores[bestLag - minLag]
                                val y2 = lagScores[bestLag + 1 - minLag]
                                val denom = y0 - 2f * y1 + y2
                                if (abs(denom) > 1e-6f) {
                                    val delta = ((y0 - y2) / (2f * denom)).coerceIn(-0.45f, 0.45f)
                                    refinedLag += delta
                                }
                            }

                            val measuredPeriodMs = (refinedLag * hopMs).coerceIn(340f, 840f)
                            lockedPeriodMs = if (!hasPeriodLock) {
                                hasPeriodLock = true
                                measuredPeriodMs
                            } else {
                                lockedPeriodMs * 0.85f + measuredPeriodMs * 0.15f
                            }

                            // 2) Phase Comb Search across 32 phase candidates & up to 7 past beats
                            val phaseSteps = 32
                            var bestPhiMs = 0f
                            var bestCombScore = 0f
                            var totalCombScore = 0f

                            for (s in 0 until phaseSteps) {
                                val phiMs = (s.toFloat() / phaseSteps.toFloat()) * lockedPeriodMs
                                var combScore = 0f
                                var recencyWeight = 1f
                                for (k in 0 until 7) {
                                    val ageHops = (phiMs + k * lockedPeriodMs) / hopMs
                                    val ci = (ossCount - 1) - ageHops.roundToInt()
                                    if (ci in 1 until (ossCount - 1)) {
                                        val tri = 0.25f * ossDemeaned[ci - 1] +
                                            0.50f * ossDemeaned[ci] +
                                            0.25f * ossDemeaned[ci + 1]
                                        combScore += tri * recencyWeight
                                    }
                                    recencyWeight *= 0.88f
                                }
                                totalCombScore += combScore
                                if (combScore > bestCombScore) {
                                    bestCombScore = combScore
                                    bestPhiMs = phiMs
                                }
                            }

                            val avgCombScore = totalCombScore / phaseSteps.toFloat()
                            val conf = (((bestCombScore / (avgCombScore + 1e-4f)) - 1.05f) / 0.85f)
                                .coerceIn(0f, 1f)
                            val measuredPhase = ((bestPhiMs / lockedPeriodMs) % 1f + 1f) % 1f

                            telemetry.publishBeatLock(
                                periodMs = lockedPeriodMs,
                                phase = measuredPhase,
                                atMs = loopStartMs,
                                confidence = conf
                            )
                        }
                    }

                    val elapsed = SystemClock.elapsedRealtime() - loopStartMs
                    val sleepMs = (20L - elapsed).coerceIn(4L, 20L)
                    delay(sleepMs)
                }
            } catch (_: Throwable) {
                telemetry.markUnavailable()
            } finally {
                runCatching { visualizer?.enabled = false }
                runCatching { visualizer?.release() }
            }
        }
    }

    // Mode B: Smooth 60/120fps Phase-Locked Loop render loop
    LaunchedEffect(isPlaying, targetBpm, hasAudioPermission, trackKey) {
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

        var smoothBass = frame.bass
        var smoothMid = frame.mid
        var smoothLevel = frame.level
        val smoothBands = frame.bands.copyOf()
        val smoothPeaks = frame.peaks.copyOf()
        val peakHoldUntilMs = LongArray(12)
        val rawBandsBuffer = FloatArray(12)

        var clockPhase = 0f
        var lastFrameNs = withFrameNanos { it }

        while (true) {
            withFrameNanos { nowNs ->
                val dt = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastFrameNs = nowNs
                val nowMs = SystemClock.elapsedRealtime()

                val snap = telemetry.readInto(rawBandsBuffer)
                if (hasAudioPermission && snap.useLiveFft) {
                    smoothBass = if (snap.bass > smoothBass) {
                        smoothBass + (snap.bass - smoothBass) * 0.48f
                    } else {
                        maxOf(snap.bass, smoothBass - dt * 3.0f, 0f)
                    }
                    smoothMid = if (snap.mid > smoothMid) {
                        smoothMid + (snap.mid - smoothMid) * 0.48f
                    } else {
                        maxOf(snap.mid, smoothMid - dt * 3.0f, 0f)
                    }
                    smoothLevel = if (snap.level > smoothLevel) {
                        smoothLevel + (snap.level - smoothLevel) * 0.48f
                    } else {
                        maxOf(snap.level, smoothLevel - dt * 3.0f, 0f)
                    }

                    for (b in 0 until 12) {
                        val target = rawBandsBuffer[b]
                        val cur = smoothBands[b]
                        val next = if (target > cur) {
                            cur + (target - cur) * 0.48f
                        } else {
                            maxOf(target, cur - dt * 3.0f, 0f)
                        }
                        smoothBands[b] = next

                        if (next >= smoothPeaks[b]) {
                            smoothPeaks[b] = next
                            peakHoldUntilMs[b] = nowMs + 140L
                        } else if (nowMs > peakHoldUntilMs[b]) {
                            smoothPeaks[b] = maxOf(next, smoothPeaks[b] - dt * 0.95f)
                        }
                    }

                    val periodMs = snap.lockedPeriodMs.coerceIn(340f, 840f)
                    val freeStep = (dt * 1000f) / periodMs

                    if (snap.hasValidBeatLock && snap.measuredAtMs > 0L) {
                        val elapsedMeasureMs = (nowMs - snap.measuredAtMs).coerceIn(0L, 4000L).toFloat()
                        val targetPhase = ((snap.measuredPhase + elapsedMeasureMs / periodMs) % 1f + 1f) % 1f
                        val err = ((targetPhase - clockPhase) % 1f + 1.5f) % 1f - 0.5f
                        val pull = err * dt * 2.2f * (0.25f + 0.75f * snap.confidence)
                        clockPhase = ((clockPhase + freeStep + pull) % 1f + 1f) % 1f
                    } else {
                        clockPhase = (clockPhase + freeStep) % 1f
                    }

                    val visualPhase = ((clockPhase - outputLatencyMs / periodMs) % 1f + 1f) % 1f
                    val snarePhase = (visualPhase + 0.5f) % 1f

                    val kickOut: Float
                    val snareOut: Float
                    if (smoothLevel < 0.03f) {
                        kickOut = 0f
                        snareOut = 0f
                    } else {
                        val drive = (0.22f + 0.78f * snap.confidence) *
                            (0.25f + 0.75f * maxOf(smoothBass, smoothLevel))
                        kickOut = (beatEnvelope(visualPhase) * drive).coerceIn(0f, 1f)

                        val snareDrive = (0.25f + 0.75f * snap.confidence) * smoothMid
                        snareOut = (beatEnvelope(snarePhase) * snareDrive).coerceIn(0f, 1f)
                    }

                    val lockedBpm = (60_000f / periodMs).roundToInt().coerceIn(55, 210)
                    frame = BeatFrame(
                        kick = kickOut,
                        snare = snareOut,
                        bass = smoothBass.coerceIn(0f, 1f),
                        mid = smoothMid.coerceIn(0f, 1f),
                        level = smoothLevel.coerceIn(0f, 1f),
                        bands = smoothBands.copyOf(),
                        peaks = smoothPeaks.copyOf(),
                        isLiveAudioFft = true,
                        effectiveBpm = lockedBpm
                    )
                } else {
                    val smoothPosMs = anchorPositionMs + (nowMs - anchorElapsedMs).coerceAtLeast(0L)
                    val beats = (smoothPosMs / 1000.0) * (targetBpm / 60.0)
                    val cycle = (beats % 1.0).toFloat()
                    val kick = beatEnvelope(cycle)
                    val snareCycle = ((beats + 0.5) % 1.0).toFloat()
                    val snare = beatEnvelope(snareCycle) * 0.82f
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
                            peakHoldUntilMs[idx] = nowMs + 140L
                        } else if (nowMs > peakHoldUntilMs[idx]) {
                            smoothPeaks[idx] = maxOf(next, smoothPeaks[idx] - dt * 0.95f)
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

private fun beatEnvelope(phase: Float): Float {
    return if (phase < 0.045f) {
        (phase / 0.045f).coerceIn(0f, 1f)
    } else {
        exp(-(phase - 0.045f) * 5.8f).coerceIn(0f, 1f)
    }
}
