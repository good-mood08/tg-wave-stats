package ru.tgwave.stats.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.tgwave.stats.data.StatsRepository
import ru.tgwave.stats.domain.CleanedTrackResult
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.domain.LiveNowPlaying
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.MediaSources
import ru.tgwave.stats.domain.TelegramMetadataCleaner
import ru.tgwave.stats.domain.TelegramPackages
import ru.tgwave.stats.domain.YouTubeFilterVerdict
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.min

data class ShazamCatchResult(
    val artist: String,
    val title: String,
    val caughtAtMs: Long
)

class TelegramMediaListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: StatsRepository
    private var mediaSessionManager: MediaSessionManager? = null
    private lateinit var listenerComponent: ComponentName

    private val registeredControllers = mutableMapOf<MediaSession.Token, MediaController>()
    private val controllerCallbacks = mutableMapOf<MediaSession.Token, MediaController.Callback>()
    private var activeSessionToken: MediaSession.Token? = null

    private var commitJob: Job? = null
    private var uiTickerJob: Job? = null
    private var lastDiagnosticSignature: String? = null

    private data class TrackedPlayback(
        val sessionKey: String,
        val packageName: String,
        var title: String,
        var primaryArtist: String,
        var artistsDisplay: String,
        val durationMs: Long,
        var startedAtEpochMs: Long,
        var accumulatedMs: Long,
        var lastPlayingStartedElapsedMs: Long?,
        var isPlaying: Boolean,
        var committedEventId: Long?,
        var coverBitmap: Bitmap?,
        var localCoverUri: String?,
        var remoteCoverUrl: String? = null,
        var remoteArtistImageUrl: String? = null,
        var genre: String? = null,
        var releaseYear: Int? = null,
        var bpm: Int? = null,
        var playbackStateAnchorPositionMs: Long,
        var playbackStateAnchorElapsedMs: Long,
        var playbackSpeed: Float,
        var lastKnownPositionMs: Long,
        val initialPositionMs: Long = 0L,
        var baseListenedMs: Long = 0L,
        var enrichStarted: Boolean = false,
        val requiresCatalogVerification: Boolean = false,
        var catalogVerified: Boolean = false
    )

    private var currentPlayback: TrackedPlayback? = null

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncControllers(controllers.orEmpty())
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        repository = StatsRepository.getInstance(applicationContext)
        listenerComponent = ComponentName(this, TelegramMediaListenerService::class.java)
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        BackgroundJobs.scheduleWatchdog(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isServiceConnected = true
        logDiagnostic("connected", "Сервис перехвата подключён к MediaSessionManager")
        try {
            mediaSessionManager?.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent)
            val current = mediaSessionManager?.getActiveSessions(listenerComponent).orEmpty()
            syncControllers(current)
        } catch (e: SecurityException) {
            logDiagnostic("sec_err", "Нет прав NotificationListener: ${e.message}")
        }
    }

    override fun onListenerDisconnected() {
        isServiceConnected = false
        super.onListenerDisconnected()
        finalizeCurrentPlayback()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Throwable) {
        }
        clearAllControllers()
    }

    override fun onDestroy() {
        isServiceConnected = false
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
        finalizeCurrentPlayback()
        clearAllControllers()
        serviceScope.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return

        // Temporary Shazam notification catch when user tapped "Открыть Shazam" (no background overhead otherwise)
        if (pkg == "com.shazam.android" && SystemClock.elapsedRealtime() <= shazamWatchUntilElapsedMs) {
            handleShazamNotification(notification)
            return
        }

        val allowFuzzy = repository.fuzzyMatchingEnabled.value
        val enabledGroups = repository.enabledSources.value
        if (!MediaSources.isPackageEnabled(pkg, enabledGroups, allowFuzzy)) return

        // Zero-drain: ignore ordinary chat/channel messages that carry no MediaSession token
        val token = getMediaToken(notification) ?: return
        if (!registeredControllers.containsKey(token)) {
            val controller = MediaController(this, token)
            registerController(controller)
            evaluateController(controller)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        val allowFuzzy = repository.fuzzyMatchingEnabled.value
        val enabledGroups = repository.enabledSources.value
        if (!MediaSources.isPackageEnabled(pkg, enabledGroups, allowFuzzy)) return
        if (getMediaToken(notification) == null) return
        refreshSessionsSafely()
    }

    private fun handleShazamNotification(notification: Notification) {
        val extras = notification.extras ?: return
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (rawTitle.isBlank()) return

        val combinedLower = "$rawTitle $rawText".lowercase(Locale.ROOT)
        val ignoreMarkers = listOf(
            "слушаю", "listening", "поиск", "searching", "tap to", "нажмите",
            "не удалось", "no result", "try again", "auto shazam", "автошазам"
        )
        if (ignoreMarkers.any { it in combinedLower }) return
        if (rawTitle.equals("shazam", ignoreCase = true)) return

        val splitMatch = Regex("\\s+[—–\\-]\\s+").find(rawTitle)
        val genericText = rawText.isBlank() ||
            rawText.lowercase(Locale.ROOT).let { "shazam" in it || "найден" in it || "found" in it }
        val (artist, title) = if (splitMatch != null && genericText) {
            val left = rawTitle.substring(0, splitMatch.range.first).trim()
            val right = rawTitle.substring(splitMatch.range.last + 1).trim()
            left to right
        } else if (rawText.isNotBlank() && !genericText) {
            // Standard Shazam result notification: title = Track, text = Artist
            rawText to rawTitle
        } else {
            return
        }

        if (artist.isBlank() || title.isBlank()) return
        _lastShazamCatch.value = ShazamCatchResult(
            artist = artist,
            title = title,
            caughtAtMs = System.currentTimeMillis()
        )
        logDiagnostic("shazam_catch_${artist}_$title", "Shazam поймал: $artist — $title")
    }

    private fun refreshSessionsSafely() {
        try {
            val sessions = mediaSessionManager?.getActiveSessions(listenerComponent).orEmpty()
            syncControllers(sessions)
        } catch (_: SecurityException) {
        }
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val allowFuzzy = repository.fuzzyMatchingEnabled.value
        val enabledGroups = repository.enabledSources.value
        val trackedControllers = controllers.filter {
            MediaSources.isPackageEnabled(it.packageName, enabledGroups, allowFuzzy)
        }
        if (trackedControllers.isNotEmpty()) {
            val pkgs = trackedControllers.joinToString { it.packageName }
            logDiagnostic("sessions_${pkgs}_${trackedControllers.size}", "Активные сессии (${trackedControllers.size}): $pkgs")
        }
        val activeTokens = trackedControllers.map { it.sessionToken }.toSet()

        // Unregister gone or disabled sessions
        val toRemove = registeredControllers.keys.filter { it !in activeTokens }
        for (token in toRemove) {
            unregisterController(token)
            if (activeSessionToken == token) {
                finalizeCurrentPlayback()
                activeSessionToken = null
            }
        }

        // Register new enabled sessions
        for (controller in trackedControllers) {
            if (!registeredControllers.containsKey(controller.sessionToken)) {
                registerController(controller)
            }
        }

        // Pick the playing controller, or fallback to first available
        val chosen = trackedControllers.firstOrNull { isPlayingState(it.playbackState?.state) }
            ?: trackedControllers.firstOrNull()
        if (chosen != null) {
            activeSessionToken = chosen.sessionToken
            evaluateController(chosen)
        } else if (currentPlayback != null) {
            finalizeCurrentPlayback()
        }
    }

    private fun registerController(controller: MediaController) {
        val token = controller.sessionToken
        val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                if (activeSessionToken == null || activeSessionToken == token) {
                    activeSessionToken = token
                    evaluateController(controller)
                }
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                if (isPlayingState(state?.state) || activeSessionToken == token) {
                    activeSessionToken = token
                    evaluateController(controller)
                }
            }

            override fun onSessionDestroyed() {
                unregisterController(token)
                if (activeSessionToken == token) {
                    finalizeCurrentPlayback()
                    activeSessionToken = null
                }
            }
        }
        registeredControllers[token] = controller
        controllerCallbacks[token] = callback
        controller.registerCallback(callback)
    }

    private fun unregisterController(token: MediaSession.Token) {
        val controller = registeredControllers.remove(token)
        val callback = controllerCallbacks.remove(token)
        if (controller != null && callback != null) {
            try {
                controller.unregisterCallback(callback)
            } catch (_: Throwable) {
            }
        }
    }

    private fun clearAllControllers() {
        val tokens = registeredControllers.keys.toList()
        for (token in tokens) {
            unregisterController(token)
        }
        commitJob?.cancel()
        commitJob = null
        uiTickerJob?.cancel()
        uiTickerJob = null
    }

    private fun onUiObservingChanged(observing: Boolean) {
        serviceScope.launch {
            val tracked = currentPlayback
            if (!observing) {
                uiTickerJob?.cancel()
                uiTickerJob = null
            } else if (tracked != null) {
                if (tracked.coverBitmap == null) {
                    val activeMeta = activeSessionToken?.let { registeredControllers[it]?.metadata }
                    val bmp = extractBitmap(activeMeta)
                    if (bmp != null) {
                        tracked.coverBitmap = bmp
                        if (tracked.localCoverUri == null) {
                            tracked.localCoverUri = saveCoverLocally(tracked.sessionKey, bmp)
                        }
                    }
                }
                triggerPreviewEnrichIfNeeded(tracked)
                publishLive(tracked)
                ensureUiTickerRunning(tracked)
            }
        }
    }

    private fun seekActiveController(positionMs: Long): Boolean {
        val token = activeSessionToken ?: return false
        val controller = registeredControllers[token] ?: return false
        return runCatching {
            controller.transportControls.seekTo(positionMs.coerceAtLeast(0L))
            currentPlayback?.let { tracked ->
                tracked.playbackStateAnchorPositionMs = positionMs.coerceAtLeast(0L)
                tracked.playbackStateAnchorElapsedMs = SystemClock.elapsedRealtime()
                tracked.lastKnownPositionMs = positionMs.coerceAtLeast(0L)
                publishLive(tracked)
            }
            true
        }.getOrDefault(false)
    }

    private fun togglePlayPauseActive(): Boolean {
        val token = activeSessionToken ?: return false
        val controller = registeredControllers[token] ?: return false
        return runCatching {
            val playing = isPlayingState(controller.playbackState?.state)
            if (playing) controller.transportControls.pause() else controller.transportControls.play()
            true
        }.getOrDefault(false)
    }

    private fun skipNextActive(): Boolean {
        val token = activeSessionToken ?: return false
        val controller = registeredControllers[token] ?: return false
        return runCatching {
            controller.transportControls.skipToNext()
            true
        }.getOrDefault(false)
    }

    private fun skipPrevActive(): Boolean {
        val token = activeSessionToken ?: return false
        val controller = registeredControllers[token] ?: return false
        return runCatching {
            controller.transportControls.skipToPrevious()
            true
        }.getOrDefault(false)
    }

    private fun evaluateController(controller: MediaController) {
        val metadata = controller.metadata
        val playbackState = controller.playbackState
        val state = playbackState?.state ?: PlaybackState.STATE_NONE
        val playingNow = isPlayingState(state)

        val allowFuzzy = repository.fuzzyMatchingEnabled.value
        val enabledGroups = repository.enabledSources.value
        val sourceGroup = MediaSources.classifyPackage(controller.packageName, allowFuzzy)
        if (sourceGroup == null || sourceGroup !in enabledGroups) {
            finalizeCurrentPlayback()
            return
        }

        val rawTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        var rawArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

        if (sourceGroup == MediaSourceGroup.TELEGRAM && isTelegramVoiceOrRoundVideo(controller.packageName, playbackState)) {
            logDiagnostic(
                "voice_${controller.packageName}_${rawTitle}_${rawArtist}",
                "Отсечено (голосовое/кружок, isMusic=false) [${controller.packageName}] raw='$rawArtist' — '$rawTitle'"
            )
            finalizeCurrentPlayback()
            return
        }

        var effectiveRawTitle = rawTitle
        var requiresCatalogVerification = false
        if (sourceGroup == MediaSourceGroup.YOUTUBE_MUSIC) {
            rawArtist = MediaSources.stripTopicSuffix(rawArtist)
        } else if (sourceGroup == MediaSourceGroup.YOUTUBE) {
            when (val verdict = MediaSources.evaluateYouTubeCandidate(rawTitle, rawArtist, durationMs)) {
                is YouTubeFilterVerdict.Reject -> {
                    logDiagnostic(
                        "yt_ign_${rawTitle}_${verdict.reason}",
                        "YouTube пропуск (${verdict.reason}): '$rawArtist' — '$rawTitle'"
                    )
                    finalizeCurrentPlayback()
                    return
                }
                is YouTubeFilterVerdict.AcceptDirect -> {
                    effectiveRawTitle = verdict.cleanTitle
                    rawArtist = verdict.cleanArtist
                }
                is YouTubeFilterVerdict.NeedsCatalogCheck -> {
                    effectiveRawTitle = verdict.cleanTitle
                    rawArtist = verdict.cleanArtist
                    requiresCatalogVerification = true
                }
            }
        }

        val cleaned = TelegramMetadataCleaner.clean(effectiveRawTitle, rawArtist, durationMs)
        if (cleaned !is CleanedTrackResult.Valid) {
            val reason = (cleaned as? CleanedTrackResult.Ignored)?.reason ?: "unknown"
            logDiagnostic(
                "ign_${controller.packageName}_${rawTitle}_${rawArtist}_$reason",
                "Пропуск [${controller.packageName}] raw='$rawArtist' — '$rawTitle' (${durationMs / 1000}с) -> $reason"
            )
            finalizeCurrentPlayback()
            return
        }

        val sessionKey = "${controller.packageName}::${cleaned.primaryArtist.lowercase()}::${cleaned.title.lowercase()}"
        val nowElapsed = SystemClock.elapsedRealtime()
        val rawPos = playbackState?.position ?: PlaybackState.PLAYBACK_POSITION_UNKNOWN
        val anchorElapsed = if ((playbackState?.lastPositionUpdateTime ?: 0L) > 0L) {
            playbackState!!.lastPositionUpdateTime
        } else {
            nowElapsed
        }
        val speed = playbackState?.playbackSpeed ?: if (playingNow) 1f else 0f
        val extrapolatedPosMs = if (rawPos >= 0L) {
            if (playingNow) {
                val effectiveSpeed = if (speed > 0f) speed else 1f
                val delta = (nowElapsed - anchorElapsed).coerceAtLeast(0L)
                rawPos + (delta * effectiveSpeed).toLong()
            } else {
                rawPos
            }
        } else {
            0L
        }
        val livePosMs = if (durationMs > 0L) {
            extrapolatedPosMs.coerceIn(0L, durationMs)
        } else {
            extrapolatedPosMs.coerceAtLeast(0L)
        }

        logDiagnostic(
            "eval_${sessionKey}_${state}_${rawPos / 1000}",
            "Сигнал [${controller.packageName}] state=$state pos=${livePosMs / 1000}с/${durationMs / 1000}с | raw='$rawArtist' — '$rawTitle' -> clean='${cleaned.artistsDisplay}' — '${cleaned.title}'"
        )

        val existing = currentPlayback
        val existingTotalListened = existing?.let { it.baseListenedMs + currentAccumulatedMs(it) } ?: 0L
        val replayMinMs = if (existing != null && existing.durationMs > 0L) {
            maxOf(45_000L, (existing.durationMs * 0.65).toLong())
        } else {
            45_000L
        }
        val isReplayFromStart = existing != null &&
            existing.sessionKey == sessionKey &&
            existing.committedEventId != null &&
            existingTotalListened >= replayMinMs &&
            existing.lastKnownPositionMs >= replayMinMs &&
            livePosMs in 0L..5_000L

        if (existing == null || existing.sessionKey != sessionKey || isReplayFromStart) {
            finalizeCurrentPlayback()

            val ov = repository.findTrackOverride(cleaned.primaryArtist, cleaned.title)
                ?: repository.findTrackOverride(cleaned.artistsDisplay, cleaned.title)
            val bitmap = if (isUiObserving) extractBitmap(metadata) else null
            val savedCoverUri: String? = null

            val tracked = TrackedPlayback(
                sessionKey = sessionKey,
                packageName = controller.packageName,
                title = ov?.targetTitle ?: cleaned.title,
                primaryArtist = ov?.targetPrimaryArtist ?: cleaned.primaryArtist,
                artistsDisplay = ov?.targetArtistsDisplay ?: cleaned.artistsDisplay,
                durationMs = durationMs,
                startedAtEpochMs = System.currentTimeMillis(),
                accumulatedMs = 0L,
                lastPlayingStartedElapsedMs = if (playingNow) nowElapsed else null,
                isPlaying = playingNow,
                committedEventId = null,
                coverBitmap = bitmap,
                localCoverUri = savedCoverUri,
                remoteCoverUrl = ov?.coverUrl,
                remoteArtistImageUrl = ov?.artistImageUrl,
                genre = ov?.genre?.takeIf { it.isNotBlank() } ?: GenreMapper.DEFAULT_TG_GENRE,
                releaseYear = ov?.releaseYear,
                bpm = ov?.bpm,
                enrichStarted = ov != null && !ov.coverUrl.isNullOrBlank(),
                requiresCatalogVerification = requiresCatalogVerification && ov == null,
                catalogVerified = ov != null,
                playbackStateAnchorPositionMs = rawPos.coerceAtLeast(0L),
                playbackStateAnchorElapsedMs = anchorElapsed,
                playbackSpeed = speed,
                lastKnownPositionMs = livePosMs,
                initialPositionMs = livePosMs,
                baseListenedMs = 0L
            )
            currentPlayback = tracked
            if (bitmap != null) {
                serviceScope.launch(Dispatchers.IO) {
                    val uri = saveCoverLocally(sessionKey, bitmap)
                    if (uri != null && currentPlayback === tracked) {
                        tracked.localCoverUri = uri
                    }
                }
            }
            if (isUiObserving || tracked.requiresCatalogVerification) {
                triggerPreviewEnrichIfNeeded(tracked)
            }
            updateTickerAndPublish()
            return
        }

        // Same track: update playing / paused accumulation
        if (existing.isPlaying && !playingNow) {
            val startedAt = existing.lastPlayingStartedElapsedMs
            if (startedAt != null) {
                existing.accumulatedMs += (nowElapsed - startedAt).coerceAtLeast(0L)
            }
            existing.lastPlayingStartedElapsedMs = null
            existing.isPlaying = false
            flushOrCommit(existing)
        } else if (!existing.isPlaying && playingNow) {
            existing.lastPlayingStartedElapsedMs = nowElapsed
            existing.isPlaying = true
        }

        if (rawPos >= 0L) {
            existing.playbackStateAnchorPositionMs = rawPos
            existing.playbackStateAnchorElapsedMs = anchorElapsed
        }
        existing.playbackSpeed = speed
        existing.lastKnownPositionMs = computeCurrentPositionMs(existing, playbackState)
        if (isUiObserving && existing.coverBitmap == null &&
            (!existing.requiresCatalogVerification || existing.catalogVerified)
        ) {
            val bmp = extractBitmap(metadata)
            if (bmp != null) {
                existing.coverBitmap = bmp
                serviceScope.launch(Dispatchers.IO) {
                    val uri = saveCoverLocally(sessionKey, bmp)
                    if (uri != null && currentPlayback === existing) {
                        existing.localCoverUri = uri
                    }
                }
            }
        }
        updateTickerAndPublish()
    }

    private fun triggerPreviewEnrichIfNeeded(tracked: TrackedPlayback) {
        if (tracked.enrichStarted) return
        tracked.enrichStarted = true
        serviceScope.launch {
            val preview = repository.previewEnrich(tracked.primaryArtist, tracked.title)
            if (currentPlayback === tracked) {
                if (!preview.coverUrl.isNullOrBlank()) {
                    tracked.remoteCoverUrl = preview.coverUrl
                }
                if (!preview.artistImageUrl.isNullOrBlank()) {
                    tracked.remoteArtistImageUrl = preview.artistImageUrl
                }
                tracked.genre = preview.genre
                if (preview.releaseYear != null) {
                    tracked.releaseYear = preview.releaseYear
                }
                if (preview.bpm != null) {
                    tracked.bpm = preview.bpm
                }
                if (tracked.requiresCatalogVerification) {
                    val confirmed = preview.isVerified &&
                        !preview.canonicalArtist.isNullOrBlank() &&
                        !preview.canonicalTitle.isNullOrBlank() &&
                        !preview.coverUrl.isNullOrBlank()
                    if (!confirmed) {
                        logDiagnostic(
                            "yt_unver_${tracked.sessionKey}",
                            "YouTube отсеян (не найден в музыкальных каталогах): '${tracked.artistsDisplay} — ${tracked.title}'"
                        )
                        currentPlayback = null
                        commitJob?.cancel()
                        commitJob = null
                        uiTickerJob?.cancel()
                        uiTickerJob = null
                        repository.updateLiveNowPlaying(null)
                        return@launch
                    }
                    tracked.catalogVerified = true
                } else if (preview.isVerified) {
                    tracked.catalogVerified = true
                }
                val resolvedArtist = preview.canonicalArtist
                val shouldApplyCanonical = !resolvedArtist.isNullOrBlank() &&
                    (tracked.primaryArtist == "Неизвестный артист" || preview.isVerified)
                if (shouldApplyCanonical && resolvedArtist != null) {
                    tracked.primaryArtist = TelegramMetadataCleaner.extractPrimaryArtist(resolvedArtist)
                    tracked.artistsDisplay = resolvedArtist
                    if (!preview.canonicalTitle.isNullOrBlank()) {
                        tracked.title = preview.canonicalTitle
                    }
                    logDiagnostic(
                        "autores_${tracked.sessionKey}_${tracked.artistsDisplay}",
                        "Распознан трек: ${tracked.artistsDisplay} — ${tracked.title}"
                    )
                }
                if (isUiObserving) {
                    publishLive(tracked)
                }
            }
        }
    }

    private fun updateTickerAndPublish() {
        val tracked = currentPlayback
        if (tracked == null) {
            commitJob?.cancel()
            commitJob = null
            uiTickerJob?.cancel()
            uiTickerJob = null
            repository.updateLiveNowPlaying(null)
            return
        }

        if (tracked.requiresCatalogVerification && !tracked.catalogVerified) {
            uiTickerJob?.cancel()
            uiTickerJob = null
            repository.updateLiveNowPlaying(null)
            return
        }

        if (isUiObserving) {
            publishLive(tracked)
        }
        if (tracked.isPlaying) {
            ensureCommitJobRunning(tracked)
            if (isUiObserving) {
                ensureUiTickerRunning(tracked)
            } else {
                uiTickerJob?.cancel()
                uiTickerJob = null
            }
        } else {
            commitJob?.cancel()
            commitJob = null
            uiTickerJob?.cancel()
            uiTickerJob = null
        }
    }

    private fun ensureCommitJobRunning(tracked: TrackedPlayback) {
        if (commitJob?.isActive == true) return
        commitJob = serviceScope.launch {
            while (isActive) {
                val active = currentPlayback ?: break
                if (!active.isPlaying) break
                if (active.committedEventId == null) {
                    val thresholdMs = if (active.durationMs in 1L..29_999L) {
                        (active.durationMs / 3L).coerceAtLeast(5_000L)
                    } else {
                        10_000L
                    }
                    val remaining = (thresholdMs - currentAccumulatedMs(active)).coerceAtLeast(250L)
                    delay(remaining)
                    val stillActive = currentPlayback ?: break
                    if (!stillActive.isPlaying) break
                    flushOrCommit(stillActive, notifyUi = isUiObserving)
                } else {
                    delay(60_000L)
                    val stillActive = currentPlayback ?: break
                    if (!stillActive.isPlaying) break
                    flushOrCommit(stillActive, notifyUi = isUiObserving)
                }
            }
        }
    }

    private fun ensureUiTickerRunning(tracked: TrackedPlayback) {
        if (!tracked.isPlaying || !isUiObserving) return
        if (uiTickerJob?.isActive == true) return
        uiTickerJob = serviceScope.launch {
            while (isActive && isUiObserving) {
                val active = currentPlayback ?: break
                if (!active.isPlaying) break
                publishLive(active)
                delay(500L)
            }
        }
    }

    private fun computeCurrentPositionMs(
        tracked: TrackedPlayback,
        playbackState: PlaybackState? = null
    ): Long {
        val state = playbackState ?: activeSessionToken?.let { registeredControllers[it]?.playbackState }
        val rawPos = if (state != null && state.position >= 0L) {
            if (state.state == PlaybackState.STATE_PLAYING) {
                val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1f
                val anchorElapsed = if (state.lastPositionUpdateTime > 0L) {
                    state.lastPositionUpdateTime
                } else {
                    tracked.playbackStateAnchorElapsedMs
                }
                val delta = (SystemClock.elapsedRealtime() - anchorElapsed).coerceAtLeast(0L)
                state.position + (delta * speed).toLong()
            } else {
                state.position
            }
        } else {
            if (tracked.isPlaying) {
                val speed = if (tracked.playbackSpeed > 0f) tracked.playbackSpeed else 1f
                val delta = (SystemClock.elapsedRealtime() - tracked.playbackStateAnchorElapsedMs).coerceAtLeast(0L)
                tracked.playbackStateAnchorPositionMs + (delta * speed).toLong()
            } else {
                tracked.playbackStateAnchorPositionMs
            }
        }
        val bounded = if (tracked.durationMs > 0L) {
            rawPos.coerceIn(0L, tracked.durationMs)
        } else {
            rawPos.coerceAtLeast(0L)
        }
        tracked.lastKnownPositionMs = bounded
        return bounded
    }

    private fun currentAccumulatedMs(tracked: TrackedPlayback): Long {
        val extra = if (tracked.isPlaying) {
            val started = tracked.lastPlayingStartedElapsedMs
            if (started != null) (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L) else 0L
        } else {
            0L
        }
        return tracked.accumulatedMs + extra
    }

    private fun flushOrCommit(tracked: TrackedPlayback, notifyUi: Boolean = isUiObserving) {
        if (tracked.requiresCatalogVerification && !tracked.catalogVerified) {
            return
        }
        val sessionListened = currentAccumulatedMs(tracked)
        val thresholdMs = if (tracked.durationMs in 1L..29_999L) {
            (tracked.durationMs / 3L).coerceAtLeast(5_000L)
        } else {
            10_000L
        }

        if (tracked.committedEventId == null && sessionListened >= thresholdMs) {
            if (tracked.localCoverUri == null) {
                val activeMeta = activeSessionToken?.let { registeredControllers[it]?.metadata }
                val bmp = tracked.coverBitmap ?: extractBitmap(activeMeta)
                if (bmp != null) {
                    tracked.coverBitmap = bmp
                    tracked.localCoverUri = saveCoverLocally(tracked.sessionKey, bmp)
                }
            }
            val finalDuration = if (tracked.durationMs > 0L) tracked.durationMs else sessionListened
            val inferredStartPosMs = (computeCurrentPositionMs(tracked) - sessionListened).coerceAtLeast(0L)
            val effectiveStartPosMs = maxOf(tracked.initialPositionMs, inferredStartPosMs)
            val (id, mergedBaseMs) = repository.recordOrContinuePlay(
                title = tracked.title,
                primaryArtist = tracked.primaryArtist,
                artistsDisplay = tracked.artistsDisplay,
                durationMs = finalDuration,
                listenedMs = sessionListened,
                playedAtEpochMs = tracked.startedAtEpochMs,
                sourcePackage = tracked.packageName,
                localCoverUri = tracked.localCoverUri,
                startPositionMs = effectiveStartPosMs,
                enrichedCoverUrl = tracked.remoteCoverUrl,
                enrichedArtistImageUrl = tracked.remoteArtistImageUrl,
                enrichedGenre = tracked.genre,
                enrichedReleaseYear = tracked.releaseYear,
                enrichedBpm = tracked.bpm,
                notifyUi = notifyUi
            )
            tracked.committedEventId = id
            tracked.baseListenedMs = mergedBaseMs
            val actionTag = if (mergedBaseMs > 0L) "ПРОДОЛЖЕНО В БД" else "ЗАПИСАНО В БД"
            logDiagnostic(
                "commit_${tracked.sessionKey}_${id}_${mergedBaseMs > 0L}",
                "$actionTag (#$id): '${tracked.artistsDisplay} — ${tracked.title}' (${(mergedBaseMs + sessionListened) / 1000}с)"
            )
        } else if (tracked.committedEventId != null && sessionListened > 0L) {
            val totalListened = tracked.baseListenedMs + sessionListened
            // Handle Telegram loop mode ("Зациклить трек") where PlaybackState.position may remain 0
            if (tracked.durationMs >= 20_000L && totalListened >= tracked.durationMs + 8_000L) {
                repository.updatePlayDuration(tracked.committedEventId!!, tracked.durationMs, notifyUi = notifyUi)
                tracked.startedAtEpochMs = System.currentTimeMillis()
                tracked.accumulatedMs = 0L
                tracked.baseListenedMs = 0L
                tracked.lastPlayingStartedElapsedMs = if (tracked.isPlaying) SystemClock.elapsedRealtime() else null
                tracked.committedEventId = null
                logDiagnostic(
                    "loop_${tracked.sessionKey}_${tracked.startedAtEpochMs}",
                    "Новый повтор зацикленного трека: '${tracked.artistsDisplay} — ${tracked.title}'"
                )
            } else {
                val capped = if (tracked.durationMs > 0L) {
                    totalListened.coerceAtMost(tracked.durationMs + 15_000L)
                } else {
                    totalListened
                }
                repository.updatePlayDuration(tracked.committedEventId!!, capped, notifyUi = notifyUi)
            }
        }
    }

    private fun finalizeCurrentPlayback() {
        val tracked = currentPlayback ?: return
        if (tracked.isPlaying) {
            val started = tracked.lastPlayingStartedElapsedMs
            if (started != null) {
                tracked.accumulatedMs += (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
            }
            tracked.lastPlayingStartedElapsedMs = null
            tracked.isPlaying = false
        }
        flushOrCommit(tracked, notifyUi = isUiObserving)
        currentPlayback = null
        commitJob?.cancel()
        commitJob = null
        uiTickerJob?.cancel()
        uiTickerJob = null
        repository.updateLiveNowPlaying(null)
    }

    private fun publishLive(tracked: TrackedPlayback) {
        if (tracked.requiresCatalogVerification && !tracked.catalogVerified) {
            repository.updateLiveNowPlaying(null)
            return
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val pos = computeCurrentPositionMs(tracked)
        val activePlaybackState = activeSessionToken?.let { registeredControllers[it]?.playbackState }
        val isBuffering = activePlaybackState?.state == PlaybackState.STATE_BUFFERING
        val effectiveSpeed = if (isBuffering) 0f else (tracked.playbackSpeed.takeIf { it > 0f } ?: 1f)
        repository.updateLiveNowPlaying(
            LiveNowPlaying(
                title = tracked.title,
                artist = tracked.artistsDisplay,
                packageName = tracked.packageName,
                durationMs = tracked.durationMs,
                accumulatedMs = tracked.baseListenedMs + currentAccumulatedMs(tracked),
                positionMs = pos,
                positionTimestampElapsedMs = nowElapsed,
                playbackSpeed = effectiveSpeed,
                isPlaying = tracked.isPlaying,
                coverBitmap = tracked.coverBitmap,
                coverUrl = tracked.remoteCoverUrl,
                artistImageUrl = tracked.remoteArtistImageUrl,
                genre = tracked.genre,
                releaseYear = tracked.releaseYear,
                bpm = tracked.bpm
            )
        )
    }

    private fun extractBitmap(metadata: MediaMetadata?): Bitmap? {
        if (metadata == null) return null
        return metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
    }

    private fun saveCoverLocally(sessionKey: String, bitmap: Bitmap): String? {
        return try {
            val dir = File(filesDir, "covers")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "cover_${sessionKey.hashCode()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            file.toURI().toString()
        } catch (_: Throwable) {
            null
        }
    }

    private fun isPlayingState(state: Int?): Boolean {
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    private fun isTelegramVoiceOrRoundVideo(
        packageName: String,
        playbackState: PlaybackState?
    ): Boolean {
        if (playbackState == null || playbackState.state == PlaybackState.STATE_NONE) return false
        if (packageName.equals("org.thunderdog.challegram", ignoreCase = true)) return false
        val hasMusicCustomActions = playbackState.customActions?.any {
            it.action == TELEGRAM_ACTION_SHUFFLE || it.action == TELEGRAM_ACTION_REPEAT
        } == true
        val hasSkipActions = (playbackState.actions and
            (PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)) != 0L
        return !hasMusicCustomActions && !hasSkipActions
    }

    private fun logDiagnostic(signature: String, message: String) {
        if (lastDiagnosticSignature == signature) return
        lastDiagnosticSignature = signature
        Log.d(TAG, message)
        if (::repository.isInitialized) {
            repository.appendDiagnosticLog(message)
        }
    }

    @Suppress("DEPRECATION")
    private fun getMediaToken(notification: Notification): MediaSession.Token? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notification.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            notification.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
        }
    }

    companion object {
        private const val TAG = "TGWaveMedia"
        private const val TELEGRAM_ACTION_SHUFFLE = "org.telegram.android.musicplayer.shuffle"
        private const val TELEGRAM_ACTION_REPEAT = "org.telegram.android.musicplayer.repeat"

        @Volatile
        var isServiceConnected: Boolean = false
            private set

        @Volatile
        var isUiObserving: Boolean = false
            private set

        @Volatile
        private var activeInstance: TelegramMediaListenerService? = null

        @Volatile
        private var shazamWatchUntilElapsedMs: Long = 0L

        private val _lastShazamCatch = MutableStateFlow<ShazamCatchResult?>(null)
        val lastShazamCatch: StateFlow<ShazamCatchResult?> = _lastShazamCatch.asStateFlow()

        fun startShazamWatch(durationMs: Long = 180_000L) {
            _lastShazamCatch.value = null
            shazamWatchUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
        }

        fun stopShazamWatch() {
            shazamWatchUntilElapsedMs = 0L
            _lastShazamCatch.value = null
        }

        fun reportExternalShazamShare(artist: String, title: String) {
            if (artist.isBlank() || title.isBlank()) return
            _lastShazamCatch.value = ShazamCatchResult(
                artist = artist.trim(),
                title = title.trim(),
                caughtAtMs = System.currentTimeMillis()
            )
        }

        fun applyOverrideToActivePlayback(
            oldArtist: String,
            oldTitle: String,
            newArtist: String,
            newTitle: String,
            genre: String,
            releaseYear: Int?,
            coverUrl: String?,
            artistImageUrl: String?,
            bpm: Int?
        ) {
            val inst = activeInstance ?: return
            val tracked = inst.currentPlayback ?: return
            fun norm(s: String) = s.trim().lowercase(Locale.ROOT).replace('ё', 'е')
            val matches = norm(tracked.title) == norm(oldTitle) &&
                (norm(tracked.primaryArtist) == norm(oldArtist) || norm(tracked.artistsDisplay) == norm(oldArtist))
            if (!matches) return
            tracked.primaryArtist = TelegramMetadataCleaner.extractPrimaryArtist(newArtist)
            tracked.artistsDisplay = newArtist
            tracked.title = newTitle
            tracked.genre = genre
            if (releaseYear != null) tracked.releaseYear = releaseYear
            if (!coverUrl.isNullOrBlank()) tracked.remoteCoverUrl = coverUrl
            if (!artistImageUrl.isNullOrBlank()) tracked.remoteArtistImageUrl = artistImageUrl
            if (bpm != null) tracked.bpm = bpm
            tracked.enrichStarted = true
            inst.publishLive(tracked)
        }

        fun setUiObserving(observing: Boolean) {
            isUiObserving = observing
            activeInstance?.onUiObservingChanged(observing)
        }

        fun notifySourcesChanged() {
            activeInstance?.refreshSessionsSafely()
        }

        fun seekCurrentPlayback(positionMs: Long): Boolean {
            return activeInstance?.seekActiveController(positionMs) ?: false
        }

        fun togglePlayPause(): Boolean {
            return activeInstance?.togglePlayPauseActive() ?: false
        }

        fun skipToNext(): Boolean {
            return activeInstance?.skipNextActive() ?: false
        }

        fun skipToPrevious(): Boolean {
            return activeInstance?.skipPrevActive() ?: false
        }

        fun ensureServiceBound(context: Context, forceToggle: Boolean = false) {
            if (!isNotificationAccessGranted(context)) return
            if (isServiceConnected && !forceToggle) return
            val cn = ComponentName(context, TelegramMediaListenerService::class.java)
            runCatching {
                val pm = context.packageManager
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            runCatching {
                requestRebind(cn)
            }
        }

        fun isNotificationAccessGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val myFlat = ComponentName(context, TelegramMediaListenerService::class.java).flattenToString()
            val myShort = ComponentName(context, TelegramMediaListenerService::class.java).flattenToShortString()
            return enabledListeners.split(':').any { entry ->
                entry.equals(myFlat, ignoreCase = true) ||
                    entry.equals(myShort, ignoreCase = true) ||
                    entry.contains(context.packageName, ignoreCase = true)
            }
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            return pm.isIgnoringBatteryOptimizations(context.packageName)
        }

        fun detectInstalledTelegramClients(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            val found = mutableListOf<Pair<String, String>>()
            for ((pkg, name) in TelegramPackages.knownPackages) {
                val installed = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                    true
                } catch (_: Throwable) {
                    false
                }
                if (installed) found.add(pkg to name)
            }
            return found
        }
    }
}
