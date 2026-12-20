package ru.tgwave.stats.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tgwave.stats.domain.GenreMapper
import java.net.HttpURLConnection
import java.net.URL

data class AiSettings(
    val enabled: Boolean = false,
    val preset: String = PRESET_OPENROUTER,
    val baseUrl: String = OPENROUTER_URL,
    val model: String = OPENROUTER_MODEL,
    val apiKey: String = ""
) {
    companion object {
        const val PRESET_OPENROUTER = "openrouter"
        const val PRESET_GROQ = "groq"
        const val PRESET_CUSTOM = "custom"

        const val OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions"
        const val OPENROUTER_MODEL = "openrouter/free"

        const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
        const val GROQ_MODEL = "llama-3.3-70b-versatile"
    }
}

data class AiResolvedTrack(
    val artist: String,
    val title: String,
    val releaseYear: Int?,
    val genre: String?,
    val confidence: Float
)

class AiTrackResolver(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("tg_wave_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AiSettings> = _settings.asStateFlow()

    fun isEnabled(): Boolean {
        val s = _settings.value
        return s.enabled && s.baseUrl.isNotBlank() && s.model.isNotBlank() && s.apiKey.isNotBlank()
    }

    fun updateSettings(newSettings: AiSettings) {
        val normalized = when (newSettings.preset) {
            AiSettings.PRESET_OPENROUTER -> newSettings.copy(
                baseUrl = newSettings.baseUrl.ifBlank { AiSettings.OPENROUTER_URL },
                model = newSettings.model.ifBlank { AiSettings.OPENROUTER_MODEL }
            )
            AiSettings.PRESET_GROQ -> newSettings.copy(
                baseUrl = newSettings.baseUrl.ifBlank { AiSettings.GROQ_URL },
                model = newSettings.model.ifBlank { AiSettings.GROQ_MODEL }
            )
            else -> newSettings
        }
        prefs.edit()
            .putBoolean(KEY_ENABLED, normalized.enabled)
            .putString(KEY_PRESET, normalized.preset)
            .putString(KEY_BASE_URL, normalized.baseUrl.trim())
            .putString(KEY_MODEL, normalized.model.trim())
            .putString(KEY_API_KEY, normalized.apiKey.trim())
            .apply()
        _settings.value = normalized
    }

    suspend fun resolveTrack(
        rawArtist: String,
        rawTitle: String,
        lyricsSnippet: String? = null
    ): AiResolvedTrack? = withContext(Dispatchers.IO) {
        val cfg = _settings.value
        if (!cfg.enabled || cfg.baseUrl.isBlank() || cfg.model.isBlank() || cfg.apiKey.isBlank()) {
            return@withContext null
        }

        val allowedGenres = GenreMapper.allBaseGenres.joinToString(", ")
        val systemPrompt = """
            You identify songs from messy/transliterated Telegram audio filenames or short lyrics snippets.
            Return ONLY a valid compact JSON object (no markdown fences, no commentary) with keys:
            {"artist":"official artist name","title":"official song title","year":1999,"genre":"one of allowed genres","confidence":0.0}
            Allowed genres: $allowedGenres.
            If unsure or if it could be a cover/wrong song, set confidence below 0.5 and year to null.
            Always use the original earliest release year, never a remaster or compilation year.
        """.trimIndent()

        val userPrompt = buildString {
            append("raw_artist: ").append(rawArtist.trim()).append('\n')
            append("raw_title: ").append(rawTitle.trim())
            if (!lyricsSnippet.isNullOrBlank()) {
                append("\nlyrics_snippet: ").append(lyricsSnippet.trim().take(320))
            }
        }

        val bodyJson = JSONObject().apply {
            put("model", cfg.model.trim())
            put("temperature", 0.1)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userPrompt))
                }
            )
        }

        val conn = (URL(cfg.baseUrl.trim()).openConnection() as? HttpURLConnection) ?: return@withContext null
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 7000
            conn.readTimeout = 10000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.setRequestProperty("Authorization", "Bearer ${cfg.apiKey.trim()}")
            conn.setRequestProperty("User-Agent", "TGWaveStats/1.1")
            conn.outputStream.use { out ->
                out.write(bodyJson.toString().toByteArray(Charsets.UTF_8))
            }
            if (conn.responseCode !in 200..299) return@withContext null
            val rawResponse = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (rawResponse.isBlank()) return@withContext null

            val root = JSONObject(rawResponse)
            val content = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content", "")
                ?.trim()
                .orEmpty()
            if (content.isBlank()) return@withContext null

            val jsonBlock = extractJsonObject(content) ?: return@withContext null
            val parsed = JSONObject(jsonBlock)
            val artist = parsed.optString("artist", "").trim()
            val title = parsed.optString("title", "").trim()
            val confidence = parsed.optDouble("confidence", 0.0).toFloat().coerceIn(0f, 1f)
            if (artist.isBlank() || title.isBlank() || confidence < 0.65f) return@withContext null

            val yearVal = if (!parsed.isNull("year")) {
                parsed.optInt("year", 0).takeIf { it in 1950..2035 }
            } else {
                null
            }
            val rawGenre = parsed.optString("genre", "").trim()
            val normalizedGenre = rawGenre.takeIf { it in GenreMapper.allBaseGenres }
                ?: GenreMapper.normalizeApiGenre(rawGenre)

            AiResolvedTrack(
                artist = artist,
                title = title,
                releaseYear = yearVal,
                genre = normalizedGenre,
                confidence = confidence
            )
        } catch (_: Throwable) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun extractJsonObject(text: String): String? {
        val stripped = text
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        return if (start >= 0 && end > start) stripped.substring(start, end + 1) else null
    }

    private fun loadSettings(): AiSettings {
        val preset = prefs.getString(KEY_PRESET, AiSettings.PRESET_OPENROUTER) ?: AiSettings.PRESET_OPENROUTER
        val defaultUrl = if (preset == AiSettings.PRESET_GROQ) AiSettings.GROQ_URL else AiSettings.OPENROUTER_URL
        val defaultModel = if (preset == AiSettings.PRESET_GROQ) AiSettings.GROQ_MODEL else AiSettings.OPENROUTER_MODEL
        return AiSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            preset = preset,
            baseUrl = prefs.getString(KEY_BASE_URL, defaultUrl) ?: defaultUrl,
            model = prefs.getString(KEY_MODEL, defaultModel) ?: defaultModel,
            apiKey = prefs.getString(KEY_API_KEY, "") ?: ""
        )
    }

    companion object {
        private const val KEY_ENABLED = "ai_fallback_enabled"
        private const val KEY_PRESET = "ai_preset"
        private const val KEY_BASE_URL = "ai_base_url"
        private const val KEY_MODEL = "ai_model"
        private const val KEY_API_KEY = "ai_api_key"
    }
}
