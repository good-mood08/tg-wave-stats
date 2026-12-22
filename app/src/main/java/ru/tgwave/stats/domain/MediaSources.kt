package ru.tgwave.stats.domain

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

enum class MediaSourceGroup(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    TELEGRAM(
        id = "telegram",
        label = "Telegram",
        shortLabel = "Telegram",
        description = "Telegram, X, Nekogram, AyuGram, Cherrygram"
    ),
    YANDEX_MUSIC(
        id = "yandex_music",
        label = "Яндекс Музыка",
        shortLabel = "Яндекс",
        description = "Официальное приложение Яндекс Музыки"
    ),
    VK_MUSIC(
        id = "vk_music",
        label = "VK / VK Музыка",
        shortLabel = "VK",
        description = "ВКонтакте, VK Музыка и клиенты"
    ),
    YOUTUBE_MUSIC(
        id = "youtube_music",
        label = "YouTube Music",
        shortLabel = "YT Music",
        description = "YouTube Music и ReVanced YTM"
    ),
    YOUTUBE(
        id = "youtube",
        label = "YouTube (только музыка)",
        shortLabel = "YouTube",
        description = "Умный фильтр: 50с–12м, без обзоров и подкастов"
    ),
    LOCAL_AND_OTHER(
        id = "local_players",
        label = "Локальные и другие плееры",
        shortLabel = "Плееры",
        description = "Mi Music, Poweramp, Musicolet, AIMP, Spotify, VLC"
    );

    companion object {
        fun fromId(id: String?): MediaSourceGroup? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
    }
}

sealed interface YouTubeFilterVerdict {
    data class AcceptDirect(val cleanTitle: String, val cleanArtist: String) : YouTubeFilterVerdict
    data class NeedsCatalogCheck(val cleanTitle: String, val cleanArtist: String) : YouTubeFilterVerdict
    data class Reject(val reason: String) : YouTubeFilterVerdict
}

object MediaSources {

    private val yandexPackages = linkedMapOf(
        "ru.yandex.music" to "Яндекс Музыка"
    )

    private val vkPackages = linkedMapOf(
        "com.vkontakte.android" to "VK",
        "com.vk.music" to "VK Музыка",
        "com.uma.musicvk" to "VK Музыка",
        "com.vtosters.lite" to "VK",
        "com.perm.kate_new_6" to "Kate Mobile",
        "com.perm.kate.pro" to "Kate Mobile"
    )

    private val ytMusicPackages = linkedMapOf(
        "com.google.android.apps.youtube.music" to "YouTube Music",
        "app.revanced.android.apps.youtube.music" to "YT Music ReVanced",
        "app.rvx.android.apps.youtube.music" to "YT Music RVX",
        "com.vanced.android.apps.youtube.music" to "YT Music Vanced"
    )

    private val ytVideoPackages = linkedMapOf(
        "com.google.android.youtube" to "YouTube",
        "app.revanced.android.youtube" to "YouTube ReVanced",
        "app.rvx.android.youtube" to "YouTube RVX",
        "com.vanced.android.youtube" to "YouTube Vanced",
        "org.schabi.newpipe" to "NewPipe"
    )

    private val knownLocalAndOtherPackages = linkedMapOf(
        "com.spotify.music" to "Spotify",
        "com.apple.android.music" to "Apple Music",
        "deezer.android.app" to "Deezer",
        "com.soundcloud.android" to "SoundCloud",
        "com.miui.player" to "Mi Music",
        "com.maxmpz.audioplayer" to "Poweramp",
        "in.krosbits.musicolet" to "Musicolet",
        "com.aimp.player" to "AIMP",
        "com.sec.android.app.music" to "Samsung Music",
        "org.videolan.vlc" to "VLC",
        "com.neutroncode.mp" to "Neutron",
        "com.hiby.music" to "HiBy Music",
        "org.fossify.musicplayer" to "Fossify Music",
        "com.simplemobiletools.musicplayer" to "Music Player",
        "com.google.android.music" to "Play Music",
        "com.salt.music" to "Salt Player",
        "code.name.monkey.retromusic" to "Retro Music",
        "com.foobar2000.foobar2000" to "foobar2000",
        "com.kapp.youtube.final" to "YMusic"
    )

    private val excludedNonMusicPackages = setOf(
        "ru.tgwave.stats",
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.opera.browser",
        "com.yandex.browser",
        "com.brave.browser",
        "com.microsoft.emmx",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.instagram.android",
        "com.twitter.android",
        "com.netflix.mediaclient",
        "tv.twitch.android.app",
        "com.discord",
        "com.whatsapp",
        "com.viber.voip",
        "com.shazam.android",
        "com.google.android.apps.podcasts",
        "ru.kinopoisk",
        "ru.rutube.app",
        "com.android.server.telecom"
    )

    private val ytBlacklistRegex = Regex(
        "(?i)(подкаст|обзор|интервью|прохождение|реакци[яи]|разбор|стрим|урок|гайд|новости|трейлер|влог|выпуск|репортаж|серия|подборка\\s+приколов|приколы|выживание|челлендж|challenge|эксперимент|сравнение|распаковка|как\\s+сделать|почему\\s|сколько\\s+стоит|эпизод|сезон|летсплей|мемы|стендап|standup|шоу\\s|тикток|tiktok|podcast|interview|tutorial|review|gameplay|walkthrough|reaction|trailer|vlog|unboxing|stream|livestream|live\\s+stream|#shorts|\\bshorts\\b|how\\s+to|lesson|lecture|full\\s+album|full\\s+movie|audiobook|аудиокнига|asmr|асмр)"
    )

    private val ytMusicIndicatorRegex = Regex(
        "(?i)(official\\s+(music\\s+)?video|official\\s+audio|official\\s+lyric|lyric\\s+video|lyrics|visualizer|music\\s+video|audio\\s+only|acoustic|remix|cover|remaster|feat\\.|ft\\.|prod\\.|премьера\\s+клипа|премьера\\s+трека|клип|аудио|минус|караоке|кавер)"
    )

    private val ytNoiseBracketRegex = Regex(
        "(?i)\\s*[\\(\\[](?:[^\\)\\]]*(?:official|music\\s*video|lyric|audio|visualizer|hd|4k|8k|hd\\s*remaster|remastered|mv|m/v|премьера\\s+клипа|премьера\\s+трека|клип|видеоклип|1080p|60fps)[^\\)\\]]*)[\\)\\]]"
    )

    private val ytTopicSuffixRegex = Regex("(?i)\\s*[—–\\-]\\s*topic\\s*$")
    private val ytVevoSuffixRegex = Regex("(?i)vevo\\s*$")
    private val ytTitleSeparatorRegex = Regex("^(.{2,64}?)\\s+[—–\\-]\\s+(.{2,96})$")

    fun classifyPackage(
        packageName: String?,
        allowFuzzyTelegram: Boolean = true
    ): MediaSourceGroup? {
        if (packageName.isNullOrBlank()) return null
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        if (pkg in excludedNonMusicPackages) return null

        if (TelegramPackages.isTelegramPackage(pkg, allowFuzzyTelegram)) return MediaSourceGroup.TELEGRAM
        if (pkg in yandexPackages) return MediaSourceGroup.YANDEX_MUSIC
        if (pkg in vkPackages) return MediaSourceGroup.VK_MUSIC
        if (pkg in ytMusicPackages) return MediaSourceGroup.YOUTUBE_MUSIC
        if (pkg in ytVideoPackages) return MediaSourceGroup.YOUTUBE
        if (pkg in knownLocalAndOtherPackages) return MediaSourceGroup.LOCAL_AND_OTHER

        // Safe heuristic for additional local audio players (never grab browsers/video/chat apps)
        if (pkg.contains("browser") || pkg.contains("video") || pkg.contains("camera") ||
            pkg.contains("gallery") || pkg.contains("tiktok") || pkg.contains("netflix") ||
            pkg.contains("twitch") || pkg.contains("youtube") || pkg.contains("telegram") ||
            pkg.contains("podcast") || pkg.contains("radio")
        ) {
            return null
        }
        if (pkg.contains("music") || pkg.contains("audioplayer") || pkg.contains("mp3") ||
            pkg.contains("soundplayer") || pkg.contains("player")
        ) {
            return MediaSourceGroup.LOCAL_AND_OTHER
        }
        return null
    }

    fun isPackageEnabled(
        packageName: String?,
        enabledGroups: Set<MediaSourceGroup>,
        allowFuzzyTelegram: Boolean = true
    ): Boolean {
        if (enabledGroups.isEmpty()) return false
        val group = classifyPackage(packageName, allowFuzzyTelegram) ?: return false
        return group in enabledGroups
    }

    fun humanAppName(packageName: String?): String {
        if (packageName.isNullOrBlank()) return "Плеер"
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        return TelegramPackages.knownPackages[pkg]
            ?: yandexPackages[pkg]
            ?: vkPackages[pkg]
            ?: ytMusicPackages[pkg]
            ?: ytVideoPackages[pkg]
            ?: knownLocalAndOtherPackages[pkg]
            ?: when (classifyPackage(pkg)) {
                MediaSourceGroup.TELEGRAM -> "Telegram"
                MediaSourceGroup.YANDEX_MUSIC -> "Яндекс Музыка"
                MediaSourceGroup.VK_MUSIC -> "VK Музыка"
                MediaSourceGroup.YOUTUBE_MUSIC -> "YouTube Music"
                MediaSourceGroup.YOUTUBE -> "YouTube"
                MediaSourceGroup.LOCAL_AND_OTHER -> "Аудиоплеер"
                null -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            }
    }

    fun stripTopicSuffix(artist: String?): String {
        if (artist.isNullOrBlank()) return ""
        return ytTopicSuffixRegex.replace(artist.trim(), "").trim()
    }

    fun evaluateYouTubeCandidate(
        rawTitle: String?,
        rawArtist: String?,
        durationMs: Long
    ): YouTubeFilterVerdict {
        val tRaw = rawTitle?.trim().orEmpty()
        val aRaw = rawArtist?.trim().orEmpty()
        if (tRaw.isBlank()) return YouTubeFilterVerdict.Reject("пустое название")

        // Stage 1: strict duration gate (1m .. 9m), reject unknown duration
        if (durationMs <= 0L || durationMs !in 60_000L..540_000L) {
            return YouTubeFilterVerdict.Reject("длительность вне 1–9 мин")
        }

        // Blacklist non-music content (podcasts, reviews, tutorials, shorts, streams)
        val combined = "$tRaw $aRaw"
        if (ytBlacklistRegex.containsMatchIn(combined)) {
            return YouTubeFilterVerdict.Reject("похоже на немузыкальный ролик")
        }

        val isTopicChannel = ytTopicSuffixRegex.containsMatchIn(aRaw)
        val isVevoChannel = ytVevoSuffixRegex.containsMatchIn(aRaw)
        val hasMusicTag = ytMusicIndicatorRegex.containsMatchIn(tRaw)

        var cleanArtist = stripTopicSuffix(aRaw)
        if (isVevoChannel) {
            cleanArtist = ytVevoSuffixRegex.replace(cleanArtist, "").trim()
        }
        var cleanTitle = ytNoiseBracketRegex.replace(tRaw, " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .trim('-', '–', '—', ' ')

        // Split "Artist - Track" inside YouTube video title when present
        val sepMatch = ytTitleSeparatorRegex.find(cleanTitle)
        val hasSeparator = sepMatch != null
        if (sepMatch != null) {
            val left = sepMatch.groupValues[1].trim()
            val right = sepMatch.groupValues[2].trim()
            if (left.isNotBlank() && right.isNotBlank() && !isTopicChannel) {
                cleanArtist = left
                cleanTitle = right
            }
        }

        if (cleanTitle.isBlank()) return YouTubeFilterVerdict.Reject("пустое очищенное название")

        return if (isTopicChannel || isVevoChannel) {
            YouTubeFilterVerdict.AcceptDirect(cleanTitle = cleanTitle, cleanArtist = cleanArtist)
        } else {
            YouTubeFilterVerdict.NeedsCatalogCheck(cleanTitle = cleanTitle, cleanArtist = cleanArtist)
        }
    }

    fun knownPackagesFor(group: MediaSourceGroup): List<String> = when (group) {
        MediaSourceGroup.TELEGRAM -> TelegramPackages.knownPackages.keys.toList()
        MediaSourceGroup.YANDEX_MUSIC -> yandexPackages.keys.toList()
        MediaSourceGroup.VK_MUSIC -> vkPackages.keys.toList()
        MediaSourceGroup.YOUTUBE_MUSIC -> ytMusicPackages.keys.toList()
        MediaSourceGroup.YOUTUBE -> ytVideoPackages.keys.toList()
        MediaSourceGroup.LOCAL_AND_OTHER -> knownLocalAndOtherPackages.keys.toList()
    }

    fun findInstalledPackageFor(context: Context, group: MediaSourceGroup): String? {
        val pm = context.packageManager
        return knownPackagesFor(group).firstOrNull { isPackageInstalled(pm, it) }
    }

    fun detectInstalledGroups(context: Context): Set<MediaSourceGroup> {
        val result = linkedSetOf<MediaSourceGroup>()
        for (group in MediaSourceGroup.entries) {
            if (findInstalledPackageFor(context, group) != null) {
                result.add(group)
            }
        }
        return result
    }

    fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return try {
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
    }
}
