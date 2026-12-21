package ru.tgwave.stats.domain

import java.util.Locale

sealed interface CleanedTrackResult {
    data class Valid(
        val title: String,
        val primaryArtist: String,
        val artistsDisplay: String
    ) : CleanedTrackResult

    data class Ignored(val reason: String) : CleanedTrackResult
}

object TelegramMetadataCleaner {

    private val audioExtensionsRegex = Regex(
        "\\.(mp3|flac|m4a|ogg|opus|wav|aac|wma|alac)$",
        RegexOption.IGNORE_CASE
    )
    private val atHandleRegex = Regex("@[A-Za-z0-9_]{2,}")
    private val tmeLinkRegex = Regex("https?://t\\.me/\\S+|t\\.me/\\S+", RegexOption.IGNORE_CASE)
    private val urlDomainRegex = Regex(
        "[\\[(]?\\s*(?:https?://)?[a-z0-9-]+\\.(?:ru|net|com|org|pro|su|fm|me|cc|xyz|info)\\s*[\\])]?",
        RegexOption.IGNORE_CASE
    )
    private val bitrateBracketRegex = Regex(
        "[\\[(]\\s*(?:\\d{2,4}\\s*kbps|flac|mp3|hq|hd|4k|orig|original|tg|vk|muz|music|download|скачать|explicit|clean|official(?:\\s+music)?\\s*(?:audio|video|lyric(?:s)?\\s*video|visualizer)?|lyric(?:s)?\\s*video|music\\s*video|audio|visualizer)\\s*[\\])]",
        RegexOption.IGNORE_CASE
    )
    private val standaloneBitrateRegex = Regex("\\b(?:128|192|256|320)\\s*kbps\\b", RegexOption.IGNORE_CASE)
    private val leadingTrackNumberRegex = Regex("^\\d{1,3}\\s*[.\\-_)]\\s+")
    private val multiSpaceRegex = Regex("\\s{2,}")
    private val separatorRegex = Regex("\\s+[—–\\-]\\s+")
    private val featSplitRegex = Regex(
        "\\s+(?:feat\\.?|ft\\.?|featuring|при\\s+уч\\.?|vs\\.?|x|х|×|&|/|\\+)\\s+|\\s*[,;]\\s*",
        RegexOption.IGNORE_CASE
    )
    private val featParenRegex = Regex(
        "\\s*[\\[(]\\s*(?:feat\\.?|ft\\.?|featuring|при\\s+уч\\.?|prod\\.?)[^\\])]*[\\])]",
        RegexOption.IGNORE_CASE
    )

    private val voiceKeywords = listOf(
        "голосовое сообщение",
        "видеосообщение",
        "аудиосообщение",
        "аудиозапись",
        "кружочек",
        "кружок",
        "voice message",
        "video message",
        "audio message",
        "round video",
        "voice note",
        "video note"
    )

    private val voiceExactArtists = setOf(
        "аудиозапись",
        "голосовое сообщение",
        "видеосообщение",
        "аудиосообщение",
        "voice message",
        "video message",
        "audio message",
        "round video",
        "voice note",
        "video note",
        "audio"
    )

    private val rawVoiceFilenameRegex = Regex(
        "^(?:audio|voice|video|doc)_\\d{4}[-_]\\d{2}[-_]\\d{2}.*",
        RegexOption.IGNORE_CASE
    )

    private val junkArtists = setOf(
        "<unknown>",
        "unknown",
        "unknown artist",
        "неизвестный исполнитель",
        "неизвестен",
        "неизвестно",
        "telegram",
        "telegram audio",
        "audio",
        "music",
        "музыка",
        "без исполнителя",
        "saved messages",
        "избранное"
    )

    fun clean(rawTitle: String?, rawArtist: String?, durationMs: Long): CleanedTrackResult {
        if (durationMs in 1L..14_999L) {
            return CleanedTrackResult.Ignored("Короткое аудио (< 15 сек)")
        }

        val titleRawTrimmed = rawTitle?.trim().orEmpty()
        val artistRawTrimmed = rawArtist?.trim().orEmpty()

        if (titleRawTrimmed.isEmpty() && artistRawTrimmed.isEmpty()) {
            return CleanedTrackResult.Ignored("Пустые метаданные")
        }

        val combinedLower = "$titleRawTrimmed $artistRawTrimmed".lowercase(Locale.ROOT)
        if (voiceKeywords.any { it in combinedLower } ||
            artistRawTrimmed.lowercase(Locale.ROOT) in voiceExactArtists
        ) {
            return CleanedTrackResult.Ignored("Голосовое или видеосообщение")
        }

        if (rawVoiceFilenameRegex.matches(titleRawTrimmed)) {
            return CleanedTrackResult.Ignored("Системный файл голосового/видеосообщения")
        }

        if (titleRawTrimmed.endsWith(".oga", ignoreCase = true) &&
            (artistRawTrimmed.isBlank() || artistRawTrimmed.lowercase(Locale.ROOT) in junkArtists)
        ) {
            return CleanedTrackResult.Ignored("Голосовая запись (.oga)")
        }

        var cleanedTitle = sanitizeText(titleRawTrimmed)
        var cleanedArtist = stripBandPrefix(sanitizeText(artistRawTrimmed))

        val artistLooksJunk = isJunkArtist(artistRawTrimmed, cleanedArtist)
        if (artistLooksJunk) {
            cleanedArtist = ""
        }

        // If artist is empty or junk, try splitting "Artist - Title" from the title string
        if (cleanedArtist.isEmpty() && cleanedTitle.isNotEmpty()) {
            val split = splitArtistAndTitle(cleanedTitle)
            if (split != null) {
                cleanedArtist = stripBandPrefix(split.first)
                cleanedTitle = split.second
            }
        } else if (cleanedArtist.isNotEmpty() && cleanedTitle.isNotEmpty()) {
            // Sometimes Telegram puts "Artist - Title" or "Artist Title" in title EVEN when artist is set
            val split = splitArtistAndTitle(cleanedTitle)
            val foldedArtist = foldForCompare(cleanedArtist)
            val foldedPrimary = foldForCompare(extractPrimaryArtist(cleanedArtist))
            if (split != null && (foldForCompare(split.first) == foldedArtist || foldForCompare(split.first) == foldedPrimary)) {
                cleanedTitle = split.second
            } else {
                cleanedTitle = stripLeadingArtistFromTitle(cleanedTitle, cleanedArtist)
            }
        }

        // Re-check if title itself became empty or is a voice message
        if (cleanedTitle.isBlank()) {
            return CleanedTrackResult.Ignored("Не удалось выделить название трека")
        }

        val finalArtistsDisplay = if (cleanedArtist.isBlank() || isJunkArtist(cleanedArtist, cleanedArtist)) {
            "Неизвестный артист"
        } else {
            cleanedArtist
        }

        val primaryArtist = extractPrimaryArtist(finalArtistsDisplay)

        return CleanedTrackResult.Valid(
            title = cleanedTitle,
            primaryArtist = primaryArtist,
            artistsDisplay = finalArtistsDisplay
        )
    }

    private fun foldForCompare(input: String): String =
        input.trim().lowercase(Locale.ROOT).replace('ё', 'е')

    fun stripLeadingArtistFromTitle(title: String, artist: String): String {
        val t = title.trim()
        val a = artist.trim()
        if (t.isBlank() || a.isBlank() || a == "Неизвестный артист") return t
        val foldedTitle = foldForCompare(t)
        val candidates = listOf(a, extractPrimaryArtist(a))
            .map { it.trim() }
            .distinct()
            .filter { it.length >= 2 }
        val boundaryChars = setOf('-', '–', '—', ':', '|', '/', '_', '.', ',')
        for (prefix in candidates) {
            val foldedPrefix = foldForCompare(prefix)
            if (foldedTitle.startsWith(foldedPrefix) && t.length > prefix.length) {
                val nextChar = t[prefix.length]
                if (nextChar.isWhitespace() || nextChar in boundaryChars) {
                    val remainder = t.substring(prefix.length)
                        .trimStart(' ', '-', '–', '—', ':', '|', '/', '_', '.', ',')
                        .trim()
                    if (remainder.length >= 2 && remainder.any { it.isLetterOrDigit() }) {
                        return remainder
                    }
                }
            }
        }
        return t
    }

    fun normalizeHomoglyphs(input: String): String {
        if (input.isBlank()) return input
        val latToCyr = mapOf(
            'a' to 'а', 'A' to 'А', 'c' to 'с', 'C' to 'С', 'e' to 'е', 'E' to 'Е',
            'o' to 'о', 'O' to 'О', 'p' to 'р', 'P' to 'Р', 'x' to 'х', 'X' to 'Х',
            'y' to 'у', 'Y' to 'У', 'k' to 'к', 'K' to 'К', 'M' to 'М', 'T' to 'Т',
            'B' to 'В', 'H' to 'Н'
        )
        val cyrToLat = mapOf(
            'а' to 'a', 'А' to 'A', 'с' to 'c', 'С' to 'C', 'е' to 'e', 'Е' to 'E',
            'о' to 'o', 'О' to 'O', 'р' to 'p', 'Р' to 'P', 'х' to 'x', 'Х' to 'X',
            'у' to 'y', 'У' to 'Y', 'к' to 'k', 'К' to 'K', 'М' to 'M', 'Т' to 'T',
            'В' to 'B', 'Н' to 'H'
        )
        return Regex("[\\p{L}]+").replace(input) { m ->
            val word = m.value
            var cyr = 0
            var lat = 0
            for (ch in word) {
                if (ch in 'А'..'я' || ch == 'ё' || ch == 'Ё') cyr++
                else if (ch in 'a'..'z' || ch in 'A'..'Z') lat++
            }
            when {
                cyr > 0 && lat > 0 && cyr >= lat -> buildString(word.length) {
                    for (ch in word) append(latToCyr[ch] ?: ch)
                }
                cyr > 0 && lat > 0 -> buildString(word.length) {
                    for (ch in word) append(cyrToLat[ch] ?: ch)
                }
                else -> word
            }
        }
    }

    private val bracketModifierRegex = Regex(
        "\\s*[\\[(][^\\])]*\\b(?:slowed|reverb|sped\\s*up|speed\\s*up|nightcore|daycore|tiktok|tik\\s*tok|bass\\s*boost(?:ed)?|8d|remix|bootleg|mashup|edit|extended|radio\\s+edit|clean\\s+version|explicit|official|audio|video|lyrics?|visualizer|hd|hq|prod\\.?)[^\\])]*[\\])]",
        RegexOption.IGNORE_CASE
    )
    private val bareModifierTailRegex = Regex(
        "(?i)(?:[\\s\\-–—+&(]+)(?:slowed|reverb|s\\+r|sped\\s*up|speed\\s*up|nightcore|daycore|tiktok(?:\\s+version|\\s+remix)?|tik\\s*tok|bass\\s*boost(?:ed)?|8d(?:\\s+audio)?|phonk\\s+remix|remix|bootleg|mashup|edit|extended|radio\\s+edit|clean\\s+version|explicit)\\b.*"
    )

    fun stripBareModifiers(title: String): String {
        val t = title.trim()
        if (t.isBlank()) return t
        var s = bracketModifierRegex.replace(t, " ")
        s = bareModifierTailRegex.replace(s, "")
        s = multiSpaceRegex.replace(s, " ").trim().trim(' ', '-', '–', '—', '|', '_', '.', ',', '+')
        return if (s.length >= 2 && s.any { it.isLetterOrDigit() }) s else t
    }

    private fun sanitizeText(input: String): String {
        if (input.isBlank()) return ""
        var s = input.trim()
        s = audioExtensionsRegex.replace(s, "")
        s = tmeLinkRegex.replace(s, "")
        s = atHandleRegex.replace(s, "")
        // Replace underscores with spaces (handling "_-_" as separator first)
        s = s.replace("_-_", " - ")
        if (s.contains('_')) {
            s = s.replace('_', ' ')
        }
        s = normalizeHomoglyphs(s)
        s = bitrateBracketRegex.replace(s, "")
        s = urlDomainRegex.replace(s, "")
        s = standaloneBitrateRegex.replace(s, "")
        s = leadingTrackNumberRegex.replace(s, "")
        // Clean dangling empty brackets or trailing dashes left after removing @channel
        s = s.replace("()", "").replace("[]", "")
        s = multiSpaceRegex.replace(s, " ").trim()
        s = s.trim(' ', '-', '–', '—', '|', '_', '.', ':')
        return s
    }

    private fun isJunkArtist(rawArtist: String, cleanedArtist: String): Boolean {
        if (cleanedArtist.isBlank()) return true
        val lowerRaw = rawArtist.trim().lowercase(Locale.ROOT)
        val lowerClean = cleanedArtist.trim().lowercase(Locale.ROOT)
        if (lowerClean in junkArtists || lowerRaw in junkArtists) return true
        if (lowerRaw.startsWith("@") && lowerClean.isBlank()) return true
        if (lowerRaw.contains("t.me/") && lowerClean.isBlank()) return true
        // Channel promo words like "Музыка TG", "Telegram Channel"
        if (lowerClean == "tg" || lowerClean == "тг") return true
        return false
    }

    private fun splitArtistAndTitle(text: String): Pair<String, String>? {
        val match = separatorRegex.find(text)
        if (match != null) {
            val left = text.substring(0, match.range.first).trim()
            val right = text.substring(match.range.last + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) {
                return left to right
            }
        }
        // Fallback for compact hyphen without spaces only if single hyphen & reasonable lengths
        val dashIdx = text.indexOf('-')
        if (dashIdx > 1 && dashIdx < text.length - 2 && text.count { it == '-' } == 1) {
            val left = text.substring(0, dashIdx).trim()
            val right = text.substring(dashIdx + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) {
                return left to right
            }
        }
        return null
    }

    private val bandPrefixRegex = Regex(
        "^(?:(?:песня|текст|трек)\\s+)?(?:групп[аы]|гр\\.?|проект|ансамбль|виа|band)\\s+",
        RegexOption.IGNORE_CASE
    )
    private val quoteTrimChars = charArrayOf(' ', '"', '\'', '«', '»', '„', '“', '”', '‚', '‘', '’')

    fun stripBandPrefix(artist: String): String {
        val trimmed = artist.trim(*quoteTrimChars)
        if (trimmed.isBlank()) return ""
        val withoutPrefix = bandPrefixRegex.replace(trimmed, "").trim(*quoteTrimChars)
        return if (withoutPrefix.length >= 2 && withoutPrefix.any { it.isLetterOrDigit() }) {
            withoutPrefix
        } else {
            trimmed
        }
    }

    fun extractPrimaryArtist(artistsDisplay: String): String {
        if (artistsDisplay.isBlank() || artistsDisplay == "Неизвестный артист") {
            return "Неизвестный артист"
        }
        val withoutParenFeat = featParenRegex.replace(artistsDisplay, "").trim()
        val parts = featSplitRegex.split(withoutParenFeat)
        val first = parts.firstOrNull { it.isNotBlank() }?.trim()
        val candidate = if (first.isNullOrBlank()) artistsDisplay else first
        return stripBandPrefix(candidate).ifBlank { candidate }
    }
}
