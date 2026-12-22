package ru.tgwave.stats.service

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.domain.MediaSources
import java.net.URLEncoder

object TrackLaunchHelper {

    const val DEFAULT_TG_BOT = "vkm_bot"

    val BOT_PRESETS: List<Pair<String, String>> = listOf(
        "vkm_bot" to "@vkm_bot",
        "fmusbot" to "@fmusbot",
        "Buddy_music_bot" to "@Buddy_music_bot",
        "vkmusic_bot" to "@vkmusic_bot",
        "" to "Буфер + ТГ"
    )

    fun formatQuery(artist: String, title: String, dash: Boolean = true): String {
        val cleanArtist = artist.trim().takeUnless { it.equals("Неизвестный артист", ignoreCase = true) }.orEmpty()
        val cleanTitle = title.trim()
        return when {
            cleanArtist.isBlank() -> cleanTitle
            cleanTitle.isBlank() -> cleanArtist
            dash -> "$cleanArtist — $cleanTitle"
            else -> "$cleanArtist $cleanTitle"
        }
    }

    fun copyTrackQuery(context: Context, artist: String, title: String): String {
        val query = formatQuery(artist, title, dash = true)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Трек", query))
        return query
    }

    /**
     * Opens the track in its native source app (or targetGroupOverride) via simple standard Android intents.
     * Returns an optional short Russian feedback message for the Snackbar.
     */
    fun openTrack(
        context: Context,
        artist: String,
        title: String,
        preferredPackage: String?,
        telegramBotUsername: String,
        targetGroupOverride: MediaSourceGroup? = null
    ): String? {
        val queryPlain = formatQuery(artist, title, dash = false)
        val queryDash = formatQuery(artist, title, dash = true)
        if (queryPlain.isBlank()) return "Название трека пустое"

        val group = targetGroupOverride
            ?: MediaSources.classifyPackage(preferredPackage)
            ?: MediaSourceGroup.TELEGRAM

        val targetPkg = if (targetGroupOverride == null && !preferredPackage.isNullOrBlank() &&
            MediaSources.isPackageInstalled(context.packageManager, preferredPackage)
        ) {
            preferredPackage
        } else {
            MediaSources.findInstalledPackageFor(context, group)
        }

        return when (group) {
            MediaSourceGroup.TELEGRAM -> openInTelegram(context, queryDash, targetPkg, telegramBotUsername)
            MediaSourceGroup.YANDEX_MUSIC -> openInYandexMusic(context, queryPlain, targetPkg)
            MediaSourceGroup.VK_MUSIC -> openInVkMusic(context, queryPlain, targetPkg)
            MediaSourceGroup.YOUTUBE_MUSIC -> openInYouTubeMusic(context, queryPlain, artist, title, targetPkg)
            MediaSourceGroup.YOUTUBE -> openInYouTube(context, queryPlain, targetPkg)
            MediaSourceGroup.LOCAL_AND_OTHER -> openInLocalPlayer(context, queryPlain, artist, title, targetPkg)
        }
    }

    private fun openInTelegram(
        context: Context,
        queryDash: String,
        tgPkg: String?,
        rawBot: String
    ): String? {
        val bot = rawBot.trim().removePrefix("@").substringBefore('?').substringBefore('/').trim()
        if (bot.isBlank()) {
            copyTrackQuery(context, "", queryDash)
            val launch = tgPkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(launch) }.isSuccess) {
                    return "Скопировано: $queryDash — вставь в поиск Telegram"
                }
            }
            return "Скопировано: $queryDash"
        }

        val enc = URLEncoder.encode(queryDash, "UTF-8")
        val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$bot&text=$enc")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tgPkg != null) setPackage(tgPkg)
        }
        if (runCatching { context.startActivity(deepLink) }.isSuccess) {
            return "Открыт @$bot — нажми «Отправить»"
        }

        val webLink = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$bot?text=$enc")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(webLink) }.isSuccess) {
            return "Открыт @$bot"
        }

        copyTrackQuery(context, "", queryDash)
        return "Не удалось открыть Telegram — скопировано: $queryDash"
    }

    private fun openInYandexMusic(context: Context, query: String, yaPkg: String?): String? {
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "https://music.yandex.ru/search?text=$enc"
        if (yaPkg != null) {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(yaPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(appIntent) }.isSuccess) return null
        }
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(fallback) }.isSuccess) {
            null
        } else {
            copyTrackQuery(context, "", query)
            "Яндекс Музыка не найдена — запрос скопирован"
        }
    }

    private fun openInVkMusic(context: Context, query: String, vkPkg: String?): String? {
        copyTrackQuery(context, "", query)
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "https://vk.com/audio?q=$enc"
        if (vkPkg != null) {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(vkPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(appIntent) }.isSuccess) {
                return "Поиск в VK (запрос также в буфере)"
            }
        }
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(fallback) }.isSuccess) {
            "Поиск в VK"
        } else {
            "VK не найден — скопировано: $query"
        }
    }

    private fun openInYouTubeMusic(
        context: Context,
        query: String,
        artist: String,
        title: String,
        ytmPkg: String?
    ): String? {
        val playIntent = buildPlayFromSearchIntent(query, artist, title, ytmPkg)
        if (runCatching { context.startActivity(playIntent) }.isSuccess) return null

        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "https://music.youtube.com/search?q=$enc"
        if (ytmPkg != null) {
            val appSearch = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(ytmPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(appSearch) }.isSuccess) return null
        }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(web) }.isSuccess) null else {
            copyTrackQuery(context, artist, title)
            "YouTube Music не найден — запрос скопирован"
        }
    }

    private fun openInYouTube(context: Context, query: String, ytPkg: String?): String? {
        val enc = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$enc"
        if (ytPkg != null) {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(ytPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(appIntent) }.isSuccess) return null
        }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (runCatching { context.startActivity(web) }.isSuccess) null else {
            copyTrackQuery(context, "", query)
            "YouTube не найден — запрос скопирован"
        }
    }

    private fun openInLocalPlayer(
        context: Context,
        query: String,
        artist: String,
        title: String,
        pkg: String?
    ): String? {
        if (pkg != null) {
            val targeted = buildPlayFromSearchIntent(query, artist, title, pkg)
            if (runCatching { context.startActivity(targeted) }.isSuccess) return null
        }
        copyTrackQuery(context, artist, title)
        val launchPkg = pkg ?: MediaSources.findInstalledPackageFor(context, MediaSourceGroup.LOCAL_AND_OTHER)
        if (launchPkg != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(launchPkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null && runCatching { context.startActivity(launchIntent) }.isSuccess) {
                return "Открыт ${MediaSources.humanAppName(launchPkg)} — запрос скопирован в буфер"
            }
        }
        return "Запрос скопирован в буфер: $query"
    }

    private fun buildPlayFromSearchIntent(
        query: String,
        artist: String,
        title: String,
        targetPkg: String?
    ): Intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
        putExtra(SearchManager.QUERY, query)
        if (title.isNotBlank()) putExtra(MediaStore.EXTRA_MEDIA_TITLE, title.trim())
        if (artist.isNotBlank() && !artist.equals("Неизвестный артист", ignoreCase = true)) {
            putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artist.trim())
        }
        if (!targetPkg.isNullOrBlank()) setPackage(targetPkg)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
