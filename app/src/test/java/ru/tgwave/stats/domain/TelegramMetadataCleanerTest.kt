package ru.tgwave.stats.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramMetadataCleanerTest {

    @Test
    fun `strips channel handle extension and splits artist and title`() {
        val result = TelegramMetadataCleaner.clean(
            rawTitle = "Miyagi_-_Captain_(@muz_tg).mp3",
            rawArtist = "@muz_tg",
            durationMs = 215_000L
        )
        assertTrue(result is CleanedTrackResult.Valid)
        val valid = result as CleanedTrackResult.Valid
        assertEquals("Miyagi", valid.primaryArtist)
        assertEquals("Miyagi", valid.artistsDisplay)
        assertEquals("Captain", valid.title)
    }

    @Test
    fun `removes download site watermark and bitrate`() {
        val result = TelegramMetadataCleaner.clean(
            rawTitle = "01. Nightcall (muzmo.ru) [320 kbps].mp3",
            rawArtist = "Kavinsky",
            durationMs = 250_000L
        )
        assertTrue(result is CleanedTrackResult.Valid)
        val valid = result as CleanedTrackResult.Valid
        assertEquals("Kavinsky", valid.primaryArtist)
        assertEquals("Nightcall", valid.title)
    }

    @Test
    fun `replaces unknown artist by splitting title`() {
        val result = TelegramMetadataCleaner.clean(
            rawTitle = "Скриптонит — Космос (sefon.pro)",
            rawArtist = "<unknown>",
            durationMs = 225_000L
        )
        assertTrue(result is CleanedTrackResult.Valid)
        val valid = result as CleanedTrackResult.Valid
        assertEquals("Скриптонит", valid.primaryArtist)
        assertEquals("Космос", valid.title)
    }

    @Test
    fun `extracts primary artist while preserving featured display`() {
        val result = TelegramMetadataCleaner.clean(
            rawTitle = "Starboy",
            rawArtist = "The Weeknd feat. Daft Punk",
            durationMs = 230_000L
        )
        assertTrue(result is CleanedTrackResult.Valid)
        val valid = result as CleanedTrackResult.Valid
        assertEquals("The Weeknd", valid.primaryArtist)
        assertEquals("The Weeknd feat. Daft Punk", valid.artistsDisplay)
    }

    @Test
    fun `rejects telegram voice messages and video circles`() {
        val voice = TelegramMetadataCleaner.clean(
            rawTitle = "Голосовое сообщение",
            rawArtist = "Артём",
            durationMs = 45_000L
        )
        assertTrue(voice is CleanedTrackResult.Ignored)

        val circle = TelegramMetadataCleaner.clean(
            rawTitle = "Voice message",
            rawArtist = "Telegram",
            durationMs = 30_000L
        )
        assertTrue(circle is CleanedTrackResult.Ignored)

        val ruAudioAttach = TelegramMetadataCleaner.clean(
            rawTitle = "Иван Иванов",
            rawArtist = "Аудиозапись",
            durationMs = 65_000L
        )
        assertTrue(ruAudioAttach is CleanedTrackResult.Ignored)

        val ruRoundAttach = TelegramMetadataCleaner.clean(
            rawTitle = "Мария",
            rawArtist = "Видеосообщение",
            durationMs = 45_000L
        )
        assertTrue(ruRoundAttach is CleanedTrackResult.Ignored)

        val enAudioAttach = TelegramMetadataCleaner.clean(
            rawTitle = "Alex",
            rawArtist = "Audio",
            durationMs = 50_000L
        )
        assertTrue(enAudioAttach is CleanedTrackResult.Ignored)

        val rawVoiceFile = TelegramMetadataCleaner.clean(
            rawTitle = "audio_2026-12-13_22-15-00.ogg",
            rawArtist = "Unknown artist",
            durationMs = 35_000L
        )
        assertTrue(rawVoiceFile is CleanedTrackResult.Ignored)
    }

    @Test
    fun `cleans real hyphenless telegram filename with Unknown artist`() {
        val result = TelegramMetadataCleaner.clean(
            rawTitle = "Кошка_Сашка_Танец_длиною_в_жизнь.mp3",
            rawArtist = "Unknown artist",
            durationMs = 0L
        )
        assertTrue(result is CleanedTrackResult.Valid)
        val valid = result as CleanedTrackResult.Valid
        assertEquals("Кошка Сашка Танец длиною в жизнь", valid.title)
        assertEquals("Неизвестный артист", valid.primaryArtist)
    }

    @Test
    fun `rejects very short audio clips under 15 seconds`() {
        val shortClip = TelegramMetadataCleaner.clean(
            rawTitle = "Notification Sound",
            rawArtist = "Artist",
            durationMs = 8_000L
        )
        assertTrue(shortClip is CleanedTrackResult.Ignored)
    }
}
