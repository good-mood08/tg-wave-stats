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

data class AiProviderPreset(
    val id: String,
    val label: String,
    val defaultUrl: String,
    val defaultModel: String,
    val keyPageUrl: String?
)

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
        const val PRESET_CEREBRAS = "cerebras"
        const val PRESET_MISTRAL = "mistral"
        const val PRESET_DEEPSEEK = "deepseek"
        const val PRESET_YANDEX = "yandex"
        const val PRESET_CUSTOM = "custom"

        const val OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions"
        const val OPENROUTER_MODEL = "openrouter/free"

        const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
        const val GROQ_MODEL = "llama-3.3-70b-versatile"

        val allPresets: List<AiProviderPreset> = listOf(
            AiProviderPreset(
                id = PRESET_OPENROUTER,
                label = "OpenRouter (free)",
                defaultUrl = OPENROUTER_URL,
                defaultModel = OPENROUTER_MODEL,
                keyPageUrl = "https://openrouter.ai/settings/keys"
            ),
            AiProviderPreset(
                id = PRESET_GROQ,
                label = "Groq (Llama)",
                defaultUrl = GROQ_URL,
                defaultModel = GROQ_MODEL,
                keyPageUrl = "https://console.groq.com/keys"
            ),
            AiProviderPreset(
                id = PRESET_CEREBRAS,
                label = "Cerebras (free)",
                defaultUrl = "https://api.cerebras.ai/v1/chat/completions",
                defaultModel = "llama-3.3-70b",
                keyPageUrl = "https://cloud.cerebras.ai/"
            ),
            AiProviderPreset(
                id = PRESET_MISTRAL,
                label = "Mistral (free)",
                defaultUrl = "https://api.mistral.ai/v1/chat/completions",
                defaultModel = "mistral-small-latest",
                keyPageUrl = "https://console.mistral.ai/api-keys"
            ),
            AiProviderPreset(
                id = PRESET_DEEPSEEK,
                label = "DeepSeek",
                defaultUrl = "https://api.deepseek.com/v1/chat/completions",
                defaultModel = "deepseek-chat",
                keyPageUrl = "https://platform.deepseek.com/api_keys"
            ),
            AiProviderPreset(
                id = PRESET_YANDEX,
                label = "YandexGPT",
                defaultUrl = "https://llm.api.cloud.yandex.net/v1/chat/completions",
                defaultModel = "gpt://<folder_id>/yandexgpt-lite/latest",
                keyPageUrl = "https://yandex.cloud/ru/docs/foundation-models/quickstart"
            ),
            AiProviderPreset(
                id = PRESET_CUSTOM,
                label = "Свой URL",
                defaultUrl = "",
                defaultModel = "",
                keyPageUrl = null
            )
        )

        fun presetById(id: String): AiProviderPreset {
            return allPresets.firstOrNull { it.id == id } ?: allPresets.first()
        }
    }
}

data class AiResolvedTrack(
    val artist: String,
    val title: String,
    val releaseYear: Int?,
    val genre: String?,
    val confidence: Float
)

data class UnresolvedTrackItem(
    val primaryArtist: String,
    val title: String,
    val genre: String,
    val releaseYear: Int?,
    val hasCover: Boolean
)

data class BatchResolvedTrack(
    val id: Int,
    val artist: String,
    val title: String,
    val releaseYear: Int?,
    val genre: String?
)

object BatchAiPromptHelper {

    fun buildPrompt(
        items: List<UnresolvedTrackItem>,
        hintsByIndex: Map<Int, String> = emptyMap()
    ): String {
        val allowedGenres = GenreMapper.allBaseGenres.joinToString(", ")
        val listBlock = items.take(40).mapIndexed { idx, item ->
            val hint = hintsByIndex[idx]?.trim()?.takeIf { it.isNotBlank() }?.let { " | слова: $it" }.orEmpty()
            "${idx + 1} | ${item.primaryArtist} | ${item.title}$hint"
        }.joinToString("\n")
        return """
            Помоги распознать треки из Telegram (формат строки: id | текущий_артист | текущее_название | опционально слова).
            Ответь по КАЖДОМУ треку, где можно определить или разделить артиста и название:
            1) Если артист и название склеены в одном поле — раздели их.
            2) Верни официальное имя артиста и название трека (не кавер, не караоке, не ремастер).
            3) Укажи год САМОГО ПЕРВОГО оригинального релиза (если не уверен в годе — поставь null, но сам трек НЕ пропускай).
            4) Выбери ровно один жанр из списка: $allowedGenres.
            Пропускай трек только если вообще невозможно понять ни артиста, ни название.

            Верни ТОЛЬКО JSON-массив без лишнего текста, например:
            [{"id":1,"artist":"Кино","title":"Группа крови","year":1988,"genre":"Рок"}]

            Список треков:
            $listBlock
        """.trimIndent()
    }

    fun buildSingleTrackPrompt(
        artist: String,
        title: String,
        lyricsSnippet: String? = null,
        durationSec: Int? = null
    ): String {
        val allowedGenres = GenreMapper.allBaseGenres.joinToString(", ")
        val snippetBlock = lyricsSnippet?.trim()?.takeIf { it.isNotBlank() }?.let {
            "\nСтрочка из текста: $it"
        }.orEmpty()
        val durationBlock = durationSec?.takeIf { it > 0 }?.let {
            "\nДлительность файла: ${it / 60}:${(it % 60).toString().padStart(2, '0')}"
        }.orEmpty()
        return """
            Помоги точно распознать этот трек из Telegram:
            Текущий артист: $artist
            Текущее название: $title$durationBlock$snippetBlock

            Задачи:
            1) Если артист и название склеены в одном поле — раздели их.
            2) Верни официальное имя артиста и название оригинала (не кавер, не караоке, не ремастер).
            3) Укажи год САМОГО ПЕРВОГО оригинального релиза (или null, если не уверен).
            4) Выбери ровно один жанр из списка: $allowedGenres.

            Верни ТОЛЬКО один JSON-объект без лишнего текста, например:
            {"artist":"Кино","title":"Группа крови","year":1988,"genre":"Рок"}
        """.trimIndent()
    }

    fun parseResponse(raw: String): List<BatchResolvedTrack> {
        return try {
            var cleaned = raw.trim()
            cleaned = cleaned.replace(Regex("```(?:json|JSON)?"), "").replace("```", "").trim()
            val jsonSlice = run {
                val arrStart = cleaned.indexOf('[')
                val arrEnd = cleaned.lastIndexOf(']')
                if (arrStart >= 0 && arrEnd > arrStart) {
                    cleaned.substring(arrStart, arrEnd + 1)
                } else {
                    val objStart = cleaned.indexOf('{')
                    val objEnd = cleaned.lastIndexOf('}')
                    if (objStart >= 0 && objEnd > objStart) {
                        "[${cleaned.substring(objStart, objEnd + 1)}]"
                    } else {
                        return emptyList()
                    }
                }
            }
            val noTrailingCommas = jsonSlice.replace(Regex(",\\s*([}\\]])"), "$1")
            val arr = JSONArray(noTrailingCommas)
            val result = mutableListOf<BatchResolvedTrack>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optInt("id", -1).takeIf { it > 0 }
                    ?: Regex("\\d+").find(obj.optString("id", ""))?.value?.toIntOrNull()
                    ?: -1
                val artist = obj.optString("artist", "").trim()
                val title = obj.optString("title", "").trim()
                if (id <= 0 || artist.isBlank() || title.isBlank()) continue
                if (artist.equals("Неизвестный артист", ignoreCase = true)) continue
                val year = parseResilientYear(obj)
                val rawGenre = if (!obj.isNull("genre")) obj.optString("genre", "").trim() else ""
                result.add(
                    BatchResolvedTrack(
                        id = id,
                        artist = artist,
                        title = title,
                        releaseYear = year,
                        genre = rawGenre.takeIf { it.isNotBlank() }
                    )
                )
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun parseSingleResponse(raw: String): BatchResolvedTrack? {
        return try {
            var cleaned = raw.trim()
            cleaned = cleaned.replace(Regex("```(?:json|JSON)?"), "").replace("```", "").trim()
            val obj = run {
                val arrStart = cleaned.indexOf('[')
                val arrEnd = cleaned.lastIndexOf(']')
                val objStart = cleaned.indexOf('{')
                val objEnd = cleaned.lastIndexOf('}')
                when {
                    arrStart >= 0 && arrEnd > arrStart && (objStart < 0 || arrStart < objStart) -> {
                        val noComma = cleaned.substring(arrStart, arrEnd + 1).replace(Regex(",\\s*([}\\]])"), "$1")
                        JSONArray(noComma).optJSONObject(0)
                    }
                    objStart >= 0 && objEnd > objStart -> {
                        val noComma = cleaned.substring(objStart, objEnd + 1).replace(Regex(",\\s*([}\\]])"), "$1")
                        JSONObject(noComma)
                    }
                    else -> null
                }
            } ?: return null

            val artist = obj.optString("artist", "").trim()
            val title = obj.optString("title", "").trim()
            if (artist.isBlank() || title.isBlank()) return null
            if (artist.equals("Неизвестный артист", ignoreCase = true)) return null
            val year = parseResilientYear(obj)
            val rawGenre = if (!obj.isNull("genre")) obj.optString("genre", "").trim() else ""
            BatchResolvedTrack(
                id = 1,
                artist = artist,
                title = title,
                releaseYear = year,
                genre = rawGenre.takeIf { it.isNotBlank() }
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseResilientYear(obj: JSONObject): Int? {
        if (obj.isNull("year")) return null
        val direct = obj.optInt("year", 0)
        if (direct in 1950..2030) return direct
        return Regex("(19\\d{2}|20\\d{2})")
            .find(obj.optString("year", ""))
            ?.value?.toIntOrNull()
            ?.takeIf { it in 1950..2030 }
    }
}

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
        val presetMeta = AiSettings.presetById(newSettings.preset)
        val normalized = if (newSettings.preset != AiSettings.PRESET_CUSTOM) {
            newSettings.copy(
                baseUrl = newSettings.baseUrl.ifBlank { presetMeta.defaultUrl },
                model = newSettings.model.ifBlank { presetMeta.defaultModel }
            )
        } else {
            newSettings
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
        lyricsSnippet: String? = null,
        catalogHints: List<String> = emptyList()
    ): AiResolvedTrack? = withContext(Dispatchers.IO) {
        val cfg = _settings.value
        if (!cfg.enabled || cfg.baseUrl.isBlank() || cfg.model.isBlank() || cfg.apiKey.isBlank()) {
            return@withContext null
        }

        val allowedGenres = GenreMapper.allBaseGenres.joinToString(", ")
        val systemPrompt = """
            You identify songs from messy/transliterated Telegram audio metadata, weak catalog candidates, and optional lyrics snippets.
            Return ONLY a valid compact JSON object (no markdown fences, no commentary) with keys:
            {"artist":"official artist name","title":"official song title","year":1999,"genre":"one of allowed genres","confidence":0.0}
            Allowed genres: $allowedGenres.
            If unsure or if it could be a cover/wrong song, set confidence below 0.5 and year to null.
            Always return the original earliest release year, never a remaster or compilation year.
        """.trimIndent()

        val userPrompt = buildString {
            append("raw_artist: ").append(rawArtist.trim()).append('\n')
            append("raw_title: ").append(rawTitle.trim())
            if (catalogHints.isNotEmpty()) {
                append("\ncatalog_candidates:\n")
                catalogHints.take(5).forEach { append("- ").append(it).append('\n') }
            }
            if (!lyricsSnippet.isNullOrBlank()) {
                append("\nlyrics_snippet: ").append(lyricsSnippet.trim().take(360))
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
            conn.readTimeout = 12000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.setRequestProperty("Authorization", "Bearer ${cfg.apiKey.trim()}")
            conn.setRequestProperty("User-Agent", "TGWaveStats/1.1.2")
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
        val presetId = prefs.getString(KEY_PRESET, AiSettings.PRESET_OPENROUTER) ?: AiSettings.PRESET_OPENROUTER
        val meta = AiSettings.presetById(presetId)
        val defaultUrl = meta.defaultUrl.ifBlank { AiSettings.OPENROUTER_URL }
        val defaultModel = meta.defaultModel.ifBlank { AiSettings.OPENROUTER_MODEL }
        return AiSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            preset = presetId,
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
