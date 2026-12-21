package ru.tgwave.stats.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.tgwave.stats.data.BatchAiPromptHelper
import ru.tgwave.stats.data.BatchResolvedTrack
import ru.tgwave.stats.data.LyricsSearchHit
import ru.tgwave.stats.data.UnresolvedTrackItem
import ru.tgwave.stats.domain.GenreMapper
import ru.tgwave.stats.service.ShazamCatchResult
import ru.tgwave.stats.ui.theme.YandexColors
import java.net.URLEncoder

sealed interface RecognitionTarget {
    data object Hidden : RecognitionTarget
    data class SingleTrack(
        val primaryArtist: String,
        val displayArtist: String,
        val title: String,
        val genre: String,
        val releaseYear: Int?,
        val durationMs: Long = 0L,
        val reopenLyricsAfter: Boolean = false
    ) : RecognitionTarget
    data object UnresolvedPool : RecognitionTarget
}

@Composable
fun RecognitionAssistantOverlay(
    target: RecognitionTarget,
    unresolvedItems: List<UnresolvedTrackItem>,
    shazamCatch: ShazamCatchResult?,
    isBusy: Boolean,
    onStartShazamWatch: () -> Unit,
    onStopShazamWatch: () -> Unit,
    onSearchByLyrics: suspend (String) -> List<LyricsSearchHit>,
    onApplySingleEdit: (
        oldPrimary: String,
        oldTitle: String,
        newArtist: String,
        newTitle: String,
        newGenre: String,
        newYear: Int?,
        reopenLyrics: Boolean
    ) -> Unit,
    onSnapshotUnresolvedPool: (List<UnresolvedTrackItem>) -> Unit,
    onApplyBatchResponse: (String) -> Unit,
    onDismissUnresolvedTrack: (String, String) -> Unit,
    onClose: () -> Unit
) {
    if (target is RecognitionTarget.Hidden) return

    BackHandler {
        onStopShazamWatch()
        onClose()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
    ) {
        when (target) {
            is RecognitionTarget.SingleTrack -> SingleTrackAssistantContent(
                target = target,
                shazamCatch = shazamCatch,
                isBusy = isBusy,
                onStartShazamWatch = onStartShazamWatch,
                onStopShazamWatch = onStopShazamWatch,
                onSearchByLyrics = onSearchByLyrics,
                onApply = { newArtist, newTitle, newGenre, newYear ->
                    onStopShazamWatch()
                    onApplySingleEdit(
                        target.primaryArtist,
                        target.title,
                        newArtist,
                        newTitle,
                        newGenre,
                        newYear,
                        target.reopenLyricsAfter
                    )
                },
                onClose = {
                    onStopShazamWatch()
                    onClose()
                }
            )

            RecognitionTarget.UnresolvedPool -> BatchPoolAssistantContent(
                items = unresolvedItems,
                isBusy = isBusy,
                onSnapshotPool = onSnapshotUnresolvedPool,
                onApplyBatch = onApplyBatchResponse,
                onDismissTrack = onDismissUnresolvedTrack,
                onClose = {
                    onStopShazamWatch()
                    onClose()
                }
            )

            RecognitionTarget.Hidden -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SingleTrackAssistantContent(
    target: RecognitionTarget.SingleTrack,
    shazamCatch: ShazamCatchResult?,
    isBusy: Boolean,
    onStartShazamWatch: () -> Unit,
    onStopShazamWatch: () -> Unit,
    onSearchByLyrics: suspend (String) -> List<LyricsSearchHit>,
    onApply: (String, String, String, Int?) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) } // 0 = Умный поиск, 1 = Вручную

    var isWatchingShazam by remember { mutableStateOf(false) }

    var snippet by remember { mutableStateOf("") }
    var searchingLyrics by remember { mutableStateOf(false) }
    var lyricsStatus by remember { mutableStateOf<String?>(null) }
    var lyricsHits by remember { mutableStateOf<List<LyricsSearchHit>>(emptyList()) }
    var selectedHit by remember { mutableStateOf<LyricsSearchHit?>(null) }

    var aiPromptCopied by remember { mutableStateOf(false) }
    var aiShowManualPaste by remember { mutableStateOf(false) }
    var aiRawPaste by remember { mutableStateOf("") }
    var aiParsed by remember { mutableStateOf<BatchResolvedTrack?>(null) }
    var aiNote by remember { mutableStateOf<String?>(null) }

    var manualTitle by remember(target.title) { mutableStateOf(target.title) }
    var manualArtist by remember(target.displayArtist) { mutableStateOf(target.displayArtist) }
    var manualYear by remember(target.releaseYear) { mutableStateOf(target.releaseYear?.toString().orEmpty()) }
    var manualGenre by remember(target.genre) { mutableStateOf(target.genre.ifBlank { GenreMapper.DEFAULT_TG_GENRE }) }

    val fieldColors = assistantFieldColors()
    val durationSec = (target.durationMs / 1000L).toInt().takeIf { it > 0 }
    val googleQuery = remember(target.displayArtist, target.title) {
        URLEncoder.encode(
            "${target.displayArtist.takeUnless { it == "Неизвестный артист" }.orEmpty()} ${target.title} песня исполнитель год".trim(),
            "UTF-8"
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            AssistantTopHeader(
                title = "Помощник распознавания",
                subtitle = "${target.displayArtist} — ${target.title}",
                onClose = onClose
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(YandexColors.Surface)
                    .padding(4.dp)
            ) {
                ModePill("Умный поиск", selected = mode == 0, modifier = Modifier.weight(1f)) { mode = 0 }
                ModePill("Вручную", selected = mode == 1, modifier = Modifier.weight(1f)) { mode = 1 }
            }
        }

        item {
            AnimatedContent(targetState = mode, label = "singleAssistantMode") { curMode ->
                if (curMode == 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // 1. Shazam card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(YandexColors.Surface)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "По звуку через Shazam",
                                color = YandexColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Открой Shazam кнопкой ниже или нажми в Shazam «Поделиться → ТГ Волна». Уведомление тоже подтянется автоматически.",
                                color = YandexColors.TextSecondary,
                                fontSize = 12.sp
                            )

                            if (shazamCatch != null) {
                                BeforeAfterCard(
                                    beforeText = "${target.displayArtist} — ${target.title}",
                                    afterArtist = shazamCatch.artist,
                                    afterTitle = shazamCatch.title,
                                    afterMeta = "Из Shazam",
                                    accent = YandexColors.WaveEmerald,
                                    onApply = {
                                        onApply(shazamCatch.artist, shazamCatch.title, target.genre, null)
                                    },
                                    onEditManually = {
                                        manualArtist = shazamCatch.artist
                                        manualTitle = shazamCatch.title
                                        mode = 1
                                    }
                                )
                            } else if (isWatchingShazam) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(YandexColors.YellowSoft)
                                        .padding(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = YandexColors.Yellow
                                    )
                                    Text(
                                        text = "Ждём уведомление от Shazam (до 3 минут)…",
                                        color = YandexColors.Yellow,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        isWatchingShazam = false
                                        onStopShazamWatch()
                                    }) {
                                        Text("Стоп", color = YandexColors.TextSecondary, fontSize = 11.sp)
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    onStartShazamWatch()
                                    isWatchingShazam = true
                                    launchShazamOrSoundSearch(ctx)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF0088FF),
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text("Открыть Shazam", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }

                        // 2. Real full-text lyric search (Genius + Yandex)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(YandexColors.Surface)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "По словам из песни",
                                color = YandexColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Ищет прямо внутри текстов Genius и Яндекс Музыки — впиши пару запомнившихся слов.",
                                color = YandexColors.TextSecondary,
                                fontSize = 12.sp
                            )
                            OutlinedTextField(
                                value = snippet,
                                onValueChange = { snippet = it },
                                placeholder = { Text("Например: пожелай мне удачи в бою", fontSize = 12.sp) },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    if (snippet.trim().length < 3) {
                                        lyricsStatus = "Введи хотя бы 3 символа"
                                        return@Button
                                    }
                                    scope.launch {
                                        searchingLyrics = true
                                        lyricsStatus = null
                                        selectedHit = null
                                        lyricsHits = onSearchByLyrics(snippet)
                                        if (lyricsHits.isEmpty()) lyricsStatus = "По этим словам ничего не нашлось"
                                        searchingLyrics = false
                                    }
                                },
                                enabled = !searchingLyrics,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YandexColors.Yellow,
                                    contentColor = YandexColors.OnYellow
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (searchingLyrics) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = YandexColors.OnYellow
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text("Найти по тексту", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            if (!lyricsStatus.isNullOrBlank()) {
                                Text(lyricsStatus!!, color = YandexColors.Yellow, fontSize = 12.sp)
                            }
                            lyricsHits.forEach { hit ->
                                val isSel = selectedHit == hit
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isSel) YandexColors.YellowSoft else YandexColors.SurfaceElevated)
                                        .border(
                                            width = if (isSel) 1.dp else 0.dp,
                                            color = if (isSel) YandexColors.Yellow else Color.Transparent,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { selectedHit = hit }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ArtworkImage(
                                        imageUrl = hit.coverUrl,
                                        fallbackTitle = hit.artistName,
                                        cornerRadius = 8.dp,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = hit.trackName,
                                            color = YandexColors.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = hit.artistName,
                                            color = YandexColors.TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!hit.lyricPreview.isNullOrBlank()) {
                                            Text(
                                                text = "«${hit.lyricPreview}»",
                                                color = YandexColors.TextMuted,
                                                fontSize = 11.sp,
                                                fontStyle = FontStyle.Italic,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            selectedHit?.let { hit ->
                                BeforeAfterCard(
                                    beforeText = "${target.displayArtist} — ${target.title}",
                                    afterArtist = hit.artistName,
                                    afterTitle = hit.trackName,
                                    afterMeta = hit.albumName ?: "Найдено по тексту",
                                    accent = YandexColors.Yellow,
                                    onApply = { onApply(hit.artistName, hit.trackName, target.genre, null) },
                                    onEditManually = {
                                        manualArtist = hit.artistName
                                        manualTitle = hit.trackName
                                        mode = 1
                                    }
                                )
                            }
                        }

                        // 3. Keyless AI chat fallback card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(YandexColors.Surface)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Спросить у чата ИИ",
                                color = YandexColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Крайний случай для редких или запрещённых треков. Промпт автоматически включит строчку текста и длительность файла.",
                                color = YandexColors.TextSecondary,
                                fontSize = 12.sp
                            )
                            Button(
                                onClick = {
                                    val prompt = BatchAiPromptHelper.buildSingleTrackPrompt(
                                        artist = target.displayArtist,
                                        title = target.title,
                                        lyricsSnippet = snippet.ifBlank { null },
                                        durationSec = durationSec
                                    )
                                    copyToClipboard(ctx, "TG Волна — трек", prompt)
                                    aiPromptCopied = true
                                    aiNote = "Промпт скопирован! Отправь его в любой чат ниже."
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YandexColors.SurfaceElevated,
                                    contentColor = YandexColors.Yellow
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (aiPromptCopied) "1. Промпт скопирован ✓" else "1. Скопировать промпт",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }

                            AiChatChipsRow(googleQueryEncoded = googleQuery)

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val clip = readClipboard(ctx)
                                        if (clip.isBlank()) {
                                            aiNote = "Буфер пуст — вставь ответ вручную"
                                            aiShowManualPaste = true
                                        } else {
                                            aiRawPaste = clip
                                            val parsed = BatchAiPromptHelper.parseSingleResponse(clip)
                                            aiParsed = parsed
                                            aiNote = if (parsed != null) null else "Не удалось разобрать JSON — проверь ответ"
                                            if (parsed == null) aiShowManualPaste = true
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = YandexColors.Yellow,
                                        contentColor = YandexColors.OnYellow
                                    ),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("2. Вставить ответ из буфера", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = { aiShowManualPaste = !aiShowManualPaste }) {
                                    Text(if (aiShowManualPaste) "Скрыть" else "Полем", color = YandexColors.TextSecondary, fontSize = 11.sp)
                                }
                            }

                            if (aiShowManualPaste) {
                                OutlinedTextField(
                                    value = aiRawPaste,
                                    onValueChange = {
                                        aiRawPaste = it
                                        aiParsed = BatchAiPromptHelper.parseSingleResponse(it)
                                    },
                                    label = { Text("JSON-ответ ИИ") },
                                    maxLines = 4,
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            if (!aiNote.isNullOrBlank()) {
                                Text(aiNote!!, color = YandexColors.Yellow, fontSize = 12.sp)
                            }

                            aiParsed?.let { p ->
                                val meta = listOfNotNull(p.releaseYear?.toString(), p.genre).joinToString(" · ")
                                BeforeAfterCard(
                                    beforeText = "${target.displayArtist} — ${target.title}",
                                    afterArtist = p.artist,
                                    afterTitle = p.title,
                                    afterMeta = meta.ifBlank { "Ответ ИИ" },
                                    accent = YandexColors.WaveEmerald,
                                    onApply = {
                                        val genre = GenreMapper.pickBestGenre(listOf(p.genre), p.artist, p.title)
                                        onApply(p.artist, p.title, genre, p.releaseYear)
                                    },
                                    onEditManually = {
                                        manualArtist = p.artist
                                        manualTitle = p.title
                                        p.releaseYear?.let { manualYear = it.toString() }
                                        p.genre?.let { manualGenre = GenreMapper.pickBestGenre(listOf(it), p.artist, p.title) }
                                        mode = 1
                                    }
                                )
                            }
                        }
                    }
                } else {
                    // Manual tab
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(YandexColors.Surface)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = manualTitle,
                            onValueChange = { manualTitle = it },
                            label = { Text("Название трека") },
                            singleLine = true,
                            colors = fieldColors,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = manualArtist,
                            onValueChange = { manualArtist = it },
                            label = { Text("Исполнитель") },
                            singleLine = true,
                            colors = fieldColors,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = manualYear,
                            onValueChange = { if (it.length <= 4) manualYear = it.filter(Char::isDigit) },
                            label = { Text("Год оригинального выхода") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Жанр", color = YandexColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GenreMapper.allBaseGenres.forEach { g ->
                                val sel = manualGenre == g
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (sel) YandexColors.Yellow else YandexColors.SurfaceElevated)
                                        .clickable { manualGenre = g }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = g,
                                        color = if (sel) YandexColors.OnYellow else YandexColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val parsedYear = manualYear.toIntOrNull()?.takeIf { it in 1900..2035 }
                                onApply(manualArtist.trim(), manualTitle.trim(), manualGenre, parsedYear)
                            },
                            enabled = !isBusy && manualArtist.isNotBlank() && manualTitle.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.Yellow,
                                contentColor = YandexColors.OnYellow
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Сохранить и подтянуть обложку", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchPoolAssistantContent(
    items: List<UnresolvedTrackItem>,
    isBusy: Boolean,
    onSnapshotPool: (List<UnresolvedTrackItem>) -> Unit,
    onApplyBatch: (String) -> Unit,
    onDismissTrack: (String, String) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val hintsMap = remember { mutableStateMapOf<Int, String>() }
    var expandedHintIdx by remember { mutableStateOf<Int?>(null) }
    var copiedHint by remember { mutableStateOf(false) }
    var pastedJson by remember { mutableStateOf("") }
    var showTextBox by remember { mutableStateOf(false) }
    var parseError by remember { mutableStateOf<String?>(null) }

    // Keep snapshot aligned when user pasted response so preview shows exact Before -> After
    val activePool = remember(items, pastedJson) { items }
    val parsedPreview = remember(pastedJson) {
        if (pastedJson.isBlank()) emptyList() else BatchAiPromptHelper.parseResponse(pastedJson)
    }

    val fieldColors = assistantFieldColors()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AssistantTopHeader(
                title = "Неопознанные треки",
                subtitle = if (items.isEmpty()) "Все треки определены" else "${items.size} треков ждут разбора",
                onClose = onClose
            )
        }

        if (items.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(YandexColors.Surface)
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Всё чисто! Все треки уже распознаны.",
                        color = YandexColors.WaveEmerald,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            return@LazyColumn
        }

        // Step 2: Copy prompt + chat links (pinned above long list for effortless access!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Шаг 1 · Отправь список в чат ИИ",
                    color = YandexColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        onSnapshotPool(items)
                        val prompt = BatchAiPromptHelper.buildPrompt(items, hintsMap.toMap())
                        copyToClipboard(ctx, "TG Волна — промпт", prompt)
                        copiedHint = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YandexColors.Yellow,
                        contentColor = YandexColors.OnYellow
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(
                        text = if (copiedHint) "Скопировано! Выбери чат ниже (${items.size})" else "Скопировать промпт (${items.size} треков)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                val firstTrack = items.first()
                val firstQ = URLEncoder.encode(
                    "${firstTrack.primaryArtist.takeUnless { it == "Неизвестный артист" }.orEmpty()} ${firstTrack.title} песня исполнитель год".trim(),
                    "UTF-8"
                )
                AiChatChipsRow(googleQueryEncoded = firstQ)
            }
        }

        // Step 3: Paste & Before -> After preview
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Шаг 2 · Проверь и примени",
                    color = YandexColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val clip = readClipboard(ctx)
                            if (clip.isBlank()) {
                                parseError = "Буфер обмена пуст — вставь текст вручную"
                                showTextBox = true
                            } else {
                                pastedJson = clip
                                val parsed = BatchAiPromptHelper.parseResponse(clip)
                                parseError = if (parsed.isEmpty()) "Не удалось разобрать JSON — проверь ответ" else null
                                if (parsed.isEmpty()) showTextBox = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YandexColors.SurfaceElevated,
                            contentColor = YandexColors.Yellow
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Вставить JSON из буфера", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showTextBox = !showTextBox }) {
                        Text(if (showTextBox) "Скрыть" else "Полем", color = YandexColors.TextSecondary, fontSize = 11.sp)
                    }
                }
                if (showTextBox) {
                    OutlinedTextField(
                        value = pastedJson,
                        onValueChange = {
                            pastedJson = it
                            parseError = null
                        },
                        label = { Text("JSON-массив от ИИ") },
                        maxLines = 5,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (!parseError.isNullOrBlank()) {
                    Text(parseError!!, color = YandexColors.Danger, fontSize = 12.sp)
                }

                if (parsedPreview.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(YandexColors.SurfaceElevated)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Предпросмотр (${parsedPreview.size} совпадений):",
                            color = YandexColors.WaveEmerald,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        parsedPreview.take(15).forEach { p ->
                            val src = activePool.getOrNull(p.id - 1)
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                if (src != null) {
                                    Text(
                                        text = "Было: ${src.primaryArtist} — ${src.title}",
                                        color = YandexColors.TextMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "Станет: ${p.artist} — ${p.title}" +
                                        (p.releaseYear?.let { " · $it" }.orEmpty()) +
                                        (p.genre?.let { " · $it" }.orEmpty()),
                                    color = YandexColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = YandexColors.Divider)
                        }
                        if (parsedPreview.size > 15) {
                            Text(
                                text = "+ ещё ${parsedPreview.size - 15} треков",
                                color = YandexColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val raw = pastedJson
                            pastedJson = ""
                            copiedHint = false
                            onApplyBatch(raw)
                            onClose()
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YandexColors.Yellow,
                            contentColor = YandexColors.OnYellow
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(
                            text = "Применить к базе (${parsedPreview.size})",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // Scrollable list of unresolved tracks with per-track "+ слова" hint & dismiss
        item {
            Text(
                text = "Список треков (можно дописать слова-подсказки)",
                color = YandexColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        itemsIndexed(
            items = items,
            key = { idx, it -> "${it.primaryArtist}::${it.title}::$idx" }
        ) { idx, item ->
            val hintOpen = expandedHintIdx == idx
            val curHint = hintsMap[idx].orEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(YandexColors.Surface)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(YandexColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            color = YandexColors.Yellow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            color = YandexColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(item.primaryArtist)
                                if (item.releaseYear == null) append(" · без года")
                            },
                            color = YandexColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (curHint.isNotBlank() || hintOpen) YandexColors.YellowSoft else YandexColors.SurfaceElevated)
                            .clickable { expandedHintIdx = if (hintOpen) null else idx }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (curHint.isNotBlank()) "слова ✓" else "+ слова",
                            color = if (curHint.isNotBlank() || hintOpen) YandexColors.Yellow else YandexColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { onDismissTrack(item.primaryArtist, item.title) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("✓", color = YandexColors.WaveEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (hintOpen) {
                    OutlinedTextField(
                        value = curHint,
                        onValueChange = { hintsMap[idx] = it },
                        placeholder = { Text("Впиши пару слов из песни…", fontSize = 12.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantTopHeader(
    title: String,
    subtitle: String,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = YandexColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.4).sp
            )
            Text(
                text = subtitle,
                color = YandexColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(YandexColors.Surface)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Close,
                contentDescription = "Закрыть",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ModePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(if (selected) Color.White else Color.Transparent, tween(200), label = "pillBg")
    val fg by animateColorAsState(if (selected) Color.Black else YandexColors.TextSecondary, tween(200), label = "pillFg")
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BeforeAfterCard(
    beforeText: String,
    afterArtist: String,
    afterTitle: String,
    afterMeta: String,
    accent: Color,
    onApply: () -> Unit,
    onEditManually: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Было: $beforeText",
            color = YandexColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "$afterArtist — $afterTitle",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = afterMeta,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onApply,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f)
            ) {
                Text("Применить", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
            TextButton(onClick = onEditManually) {
                Text("Править", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiChatChipsRow(googleQueryEncoded: String) {
    val ctx = LocalContext.current
    val links = listOf(
        "ChatGPT" to "https://chatgpt.com/",
        "Gemini" to "https://gemini.google.com/",
        "DeepSeek" to "https://chat.deepseek.com/",
        "Алиса" to "https://alice.yandex.ru/",
        "Google" to "https://www.google.com/search?q=$googleQueryEncoded"
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        links.forEach { (label, url) ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(YandexColors.SurfaceElevated)
                    .clickable {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = label,
                    color = if (label == "Google") YandexColors.Yellow else YandexColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun assistantFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = YandexColors.TextPrimary,
    unfocusedTextColor = YandexColors.TextPrimary,
    focusedBorderColor = YandexColors.Yellow,
    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
    focusedLabelColor = YandexColors.Yellow,
    unfocusedLabelColor = YandexColors.TextSecondary,
    cursorColor = YandexColors.Yellow
)

private fun copyToClipboard(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun readClipboard(ctx: Context): String {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    return cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
}

private fun launchShazamOrSoundSearch(ctx: Context) {
    val pm = ctx.packageManager
    val shazamIntent = pm.getLaunchIntentForPackage("com.shazam.android")
    if (shazamIntent != null) {
        shazamIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(shazamIntent) }
        return
    }
    val googleSearch = Intent(Intent.ACTION_SEARCH).apply {
        setPackage("com.google.android.googlequicksearchbox")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { ctx.startActivity(googleSearch) }.isSuccess) return
    runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.shazam.com/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
