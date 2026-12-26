package ru.tgwave.stats.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.tgwave.stats.data.AiSettings
import ru.tgwave.stats.data.AppUpdateState
import ru.tgwave.stats.data.UnresolvedTrackItem
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.service.OemBackgroundHelper
import ru.tgwave.stats.service.TrackLaunchHelper
import ru.tgwave.stats.ui.MainUiState
import ru.tgwave.stats.ui.components.AppIcons
import ru.tgwave.stats.ui.theme.YandexColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestIgnoreBattery: () -> Unit,
    onOpenMiuiAutostart: () -> Unit = {},
    onOpenMiuiBattery: () -> Unit = {},
    onRequestAudioPermission: () -> Unit,
    onToggleMediaSource: (MediaSourceGroup) -> Unit = {},
    onSetTelegramMusicBot: (String) -> Unit = {},
    onSetExperimentalSyllableKaraoke: (Boolean) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
    onUpdateAiSettings: (AiSettings) -> Unit = {},
    onApplyBatchAiResponse: (String) -> Unit = {},
    onSnapshotUnresolvedPool: (List<UnresolvedTrackItem>) -> Unit = {},
    onDismissUnresolvedTrack: (String, String) -> Unit = { _, _ -> },
    onOpenBatchRecognition: () -> Unit = {},
    onRebindService: () -> Unit,
    onRefreshEnrichments: () -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit,
    onSharePng: () -> Unit,
    onLoadDemoData: () -> Unit,
    onRemoveDemoData: () -> Unit,
    onClearAllData: () -> Unit
) {
    val allCoreReady = state.hasNotificationAccess && state.isIgnoringBatteryOpt && state.isListenerBound
    var sourcesExpanded by remember { mutableStateOf(state.enabledSources.isEmpty()) }
    var botExpanded by remember { mutableStateOf(false) }
    var permissionsExpanded by remember { mutableStateOf(!allCoreReady) }
    var exportExpanded by remember { mutableStateOf(false) }
    var devExpanded by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var botDraft by remember(state.telegramMusicBot) { mutableStateOf(state.telegramMusicBot) }

    val dividerColor = Color.White.copy(alpha = 0.06f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(YandexColors.Surface)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Back,
                        contentDescription = "Назад",
                        tint = YandexColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Настройки",
                    style = MaterialTheme.typography.headlineMedium,
                    color = YandexColors.TextPrimary
                )
            }
        }

        // Card 1: Плеер и караоке
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Плеер и караоке",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                // Row 1: Источники музыки (accordion)
                val enabledSummary = if (state.enabledSources.isEmpty()) {
                    "Не выбрано"
                } else {
                    MediaSourceGroup.entries
                        .filter { it in state.enabledSources }
                        .joinToString(" · ") { it.label }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { sourcesExpanded = !sourcesExpanded }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Источники музыки",
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = enabledSummary,
                            color = if (state.enabledSources.isEmpty()) YandexColors.Yellow else YandexColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (state.enabledSources.isNotEmpty()) YandexColors.YellowSoft
                                    else Color.White.copy(alpha = 0.08f)
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${state.enabledSources.size}/${MediaSourceGroup.entries.size}",
                                color = if (state.enabledSources.isNotEmpty()) YandexColors.Yellow else YandexColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (sourcesExpanded) "▴" else "▾",
                            color = YandexColors.TextMuted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                AnimatedVisibility(visible = sourcesExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MediaSourceGroup.entries.forEach { group ->
                            val enabled = group in state.enabledSources
                            val installed = group in state.installedSources
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (enabled) YandexColors.YellowSoft else YandexColors.SurfaceElevated)
                                    .border(
                                        width = 0.9.dp,
                                        color = if (enabled) YandexColors.Yellow.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.06f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onToggleMediaSource(group) }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = group.label,
                                            color = if (enabled) YandexColors.Yellow else YandexColors.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (installed) {
                                            Text(
                                                text = "установлено",
                                                color = YandexColors.WaveEmerald,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    Text(
                                        text = group.description,
                                        color = YandexColors.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (enabled) YandexColors.Yellow else Color.White.copy(alpha = 0.10f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (enabled) {
                                        Icon(
                                            imageVector = AppIcons.Check,
                                            contentDescription = null,
                                            tint = YandexColors.OnYellow,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Row 2: Бот для запуска в Telegram (accordion)
                val showBotRow = MediaSourceGroup.TELEGRAM in state.enabledSources || state.enabledSources.isEmpty()
                if (showBotRow) {
                    HorizontalDivider(thickness = 0.6.dp, color = dividerColor, modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { botExpanded = !botExpanded }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Бот для запуска в Telegram",
                                color = YandexColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (state.telegramMusicBot.isBlank()) "не указан" else "@${state.telegramMusicBot}",
                                color = YandexColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (botExpanded) "▴" else "▾",
                            color = YandexColors.TextMuted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    AnimatedVisibility(visible = botExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TrackLaunchHelper.BOT_PRESETS.forEach { (username, label) ->
                                    val selected = state.telegramMusicBot.equals(username, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (selected) YandexColors.Yellow else YandexColors.SurfaceElevated)
                                            .clickable {
                                                botDraft = username
                                                onSetTelegramMusicBot(username)
                                            }
                                            .padding(horizontal = 11.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (selected) YandexColors.OnYellow else YandexColors.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = botDraft,
                                    onValueChange = { botDraft = it },
                                    singleLine = true,
                                    placeholder = { Text("Например: vkm_bot", color = YandexColors.TextMuted, fontSize = 13.sp) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = YandexColors.Yellow,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                                        focusedTextColor = YandexColors.TextPrimary,
                                        unfocusedTextColor = YandexColors.TextPrimary,
                                        cursorColor = YandexColors.Yellow
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { onSetTelegramMusicBot(botDraft) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = YandexColors.Yellow,
                                        contentColor = YandexColors.OnYellow
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
                                ) {
                                    Text("Ок", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }

                // Row 3: Подсветка по слогам (fixed badge on dedicated line!)
                HorizontalDivider(thickness = 0.6.dp, color = dividerColor, modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Подсветка по слогам",
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(YandexColors.YellowSoft)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Экспериментально",
                                color = YandexColors.Yellow,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = "По умолчанию — спокойная построчная подсветка",
                            color = YandexColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = state.experimentalSyllableKaraoke,
                        onCheckedChange = onSetExperimentalSyllableKaraoke,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = YandexColors.OnYellow,
                            checkedTrackColor = YandexColors.Yellow,
                            uncheckedThumbColor = YandexColors.TextSecondary,
                            uncheckedTrackColor = YandexColors.SurfaceElevated
                        )
                    )
                }
            }
        }

        // Card 2: Доступы и фон (smart auto-collapse when core ready)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { permissionsExpanded = !permissionsExpanded }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Доступы и фон",
                            style = MaterialTheme.typography.titleLarge,
                            color = YandexColors.TextPrimary
                        )
                        if (!permissionsExpanded) {
                            Text(
                                text = "Уведомления, фон, бит-синк",
                                color = YandexColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val (pillText, pillBg, pillColor) = when {
                            allCoreReady -> Triple(
                                "Готово ✓",
                                YandexColors.WaveEmerald.copy(alpha = 0.16f),
                                YandexColors.WaveEmerald
                            )
                            state.hasNotificationAccess && !state.isListenerBound -> Triple(
                                "Переподключить",
                                YandexColors.YellowSoft,
                                YandexColors.Yellow
                            )
                            else -> Triple(
                                "Настроить",
                                YandexColors.Danger.copy(alpha = 0.18f),
                                YandexColors.Danger
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(pillBg)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = pillText,
                                color = pillColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = if (permissionsExpanded) "▴" else "▾",
                            color = YandexColors.TextMuted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                AnimatedVisibility(visible = permissionsExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PermissionChecklistRow(
                            title = "1. Доступ к уведомлениям",
                            description = "Позволяет читать медиаплеер выбранных музыкальных приложений (без доступа к переписке).",
                            granted = state.hasNotificationAccess,
                            buttonText = if (state.hasNotificationAccess) "Открыть настройки" else "Выдать доступ",
                            onClick = onOpenNotificationSettings
                        )

                        PermissionChecklistRow(
                            title = "2. Работа в фоне без ограничений",
                            description = "Чтобы HyperOS/MIUI/OneUI не усыпляла счётчик музыки.",
                            granted = state.isIgnoringBatteryOpt,
                            buttonText = if (state.isIgnoringBatteryOpt) "Отключено" else "Разрешить фон",
                            onClick = onRequestIgnoreBattery
                        )

                        PermissionChecklistRow(
                            title = "3. Синхронизация с битом (аудиовыход)",
                            description = "Позволяет обложке и кассете реагировать в реальном времени прямо на басы играющего трека.",
                            granted = state.hasAudioPermission,
                            buttonText = if (state.hasAudioPermission) "Активно" else "Включить бит-синк",
                            onClick = onRequestAudioPermission
                        )

                        val vendorLabel = remember { OemBackgroundHelper.detectVendorLabel() }
                        val hasAutostart = remember { OemBackgroundHelper.hasDedicatedAutostartScreen() }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(YandexColors.SurfaceElevated)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Фоновый сбор без открытия ($vendorLabel)",
                                color = YandexColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Включи эти разрешения один раз, чтобы система не усыпляла трекер после смахивания из недавних.",
                                color = YandexColors.TextSecondary,
                                fontSize = 12.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onOpenMiuiAutostart,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF282830),
                                        contentColor = YandexColors.Yellow
                                    ),
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (hasAutostart) "Автозапуск" else "О приложении",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                }
                                Button(
                                    onClick = onOpenMiuiBattery,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF282830),
                                        contentColor = YandexColors.Yellow
                                    ),
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Батарея", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }

                        if (state.hasNotificationAccess && !state.isListenerBound) {
                            Button(
                                onClick = onRebindService,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YandexColors.Yellow,
                                    contentColor = YandexColors.OnYellow
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Переподключить перехватчик музыки", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Данные и экспорт
        item {
            val unresolvedCount = state.unresolvedTracks.size
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Данные и экспорт",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                // Row 1: Неопознанные треки
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenBatchRecognition)
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Неопознанные треки",
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (unresolvedCount > 0) "Разобрать через помощник ИИ" else "Все треки определены",
                            color = YandexColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (unresolvedCount > 0) YandexColors.YellowSoft
                                    else YandexColors.WaveEmerald.copy(alpha = 0.16f)
                                )
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (unresolvedCount > 0) "$unresolvedCount" else "✓",
                                color = if (unresolvedCount > 0) YandexColors.Yellow else YandexColors.WaveEmerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = "›",
                            color = YandexColors.TextMuted,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                HorizontalDivider(thickness = 0.6.dp, color = dividerColor, modifier = Modifier.padding(vertical = 4.dp))

                // Row 2: HD-обложки и годы выпуска
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !state.isBusy, onClick = onRefreshEnrichments)
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Подтянуть HD-обложки и годы",
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Докачать недостающие метаданные",
                            color = YandexColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = YandexColors.Yellow
                        )
                    } else {
                        Text(
                            text = "↻",
                            color = YandexColors.Yellow,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                HorizontalDivider(thickness = 0.6.dp, color = dividerColor, modifier = Modifier.padding(vertical = 4.dp))

                // Row 3: Выгрузить статистику (accordion)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { exportExpanded = !exportExpanded }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Выгрузить статистику",
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "CSV, JSON или PNG-постер",
                            color = YandexColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = if (exportExpanded) "▴" else "▾",
                        color = YandexColors.TextMuted,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                AnimatedVisibility(visible = exportExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onExportCsv,
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.Yellow,
                                contentColor = YandexColors.OnYellow
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("CSV", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }
                        Button(
                            onClick = onExportJson,
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.SurfaceElevated,
                                contentColor = YandexColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("JSON", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Button(
                            onClick = onSharePng,
                            enabled = !state.isBusy && state.report.totalPlays > 0,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.SurfaceElevated,
                                contentColor = YandexColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("PNG", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }

                HorizontalDivider(thickness = 0.6.dp, color = dividerColor, modifier = Modifier.padding(vertical = 4.dp))

                // Row 4: Очистить историю
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !state.isBusy) { confirmClearAll = true }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Очистить всю историю",
                        color = YandexColors.Danger,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Card 4: О приложении (Обновления + Обратная связь)
        item {
            val ctx = LocalContext.current
            val upd = state.updateState
            val statusText = when (upd) {
                is AppUpdateState.Checking -> "Проверяем свежие релизы…"
                is AppUpdateState.Available -> "Доступна v${upd.info.versionName}"
                is AppUpdateState.Downloading -> "Загрузка ${upd.progressPercent}%"
                is AppUpdateState.ReadyToInstall -> "Готово к установке: v${upd.info.versionName}"
                is AppUpdateState.UpToDate -> "Последняя версия"
                is AppUpdateState.Error -> upd.message
                AppUpdateState.Idle -> "Обновления с GitHub"
            }
            val statusColor = when (upd) {
                is AppUpdateState.Available,
                is AppUpdateState.Downloading,
                is AppUpdateState.ReadyToInstall -> YandexColors.Yellow
                is AppUpdateState.UpToDate -> YandexColors.WaveEmerald
                is AppUpdateState.Error -> YandexColors.Danger
                else -> YandexColors.TextSecondary
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "О приложении",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                // Row 1: Версия и обновления
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Волна v${state.currentVersionName}",
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    when (upd) {
                        is AppUpdateState.Available -> {
                            Button(
                                onClick = onOpenUpdateDialog,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YandexColors.Yellow,
                                    contentColor = YandexColors.OnYellow
                                ),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text("Обновить", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                        is AppUpdateState.Checking -> {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = YandexColors.Yellow
                                )
                            }
                        }
                        else -> {
                            Button(
                                onClick = onCheckForUpdates,
                                enabled = upd !is AppUpdateState.Downloading,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YandexColors.SurfaceElevated,
                                    contentColor = YandexColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text("Проверить", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.6.dp, color = dividerColor, modifier = Modifier.padding(vertical = 10.dp))

                // Row 2: Обратная связь
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Обратная связь",
                            color = YandexColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Баги и идеи — пиши напрямую",
                            color = YandexColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/Good_Mood08"))
                                    )
                                }.onFailure {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Telegram", "@Good_Mood08"))
                                    Toast.makeText(ctx, "Скопировано: @Good_Mood08", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.Yellow,
                                contentColor = YandexColors.OnYellow
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Telegram", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1)
                        }
                        Button(
                            onClick = {
                                val subject = "Волна v${state.currentVersionName} — обратная связь"
                                val body = "\n\n---\nВерсия: v${state.currentVersionName}\nAndroid: ${Build.VERSION.RELEASE}\nУстройство: ${Build.MANUFACTURER} ${Build.MODEL}"
                                val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:freede@duck.com")
                                    putExtra(Intent.EXTRA_SUBJECT, subject)
                                    putExtra(Intent.EXTRA_TEXT, body)
                                }
                                runCatching {
                                    ctx.startActivity(mailIntent)
                                }.onFailure {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Email", "freede@duck.com"))
                                    Toast.makeText(ctx, "Почта скопирована: freede@duck.com", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.SurfaceElevated,
                                contentColor = YandexColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Почта", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "@Good_Mood08 · freede@duck.com · ",
                            color = YandexColors.TextMuted,
                            fontSize = 11.sp
                        )
                        TextButton(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/good-mood08/volna-stats/issues/new")
                                        )
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                            modifier = Modifier.height(24.dp)
                        ) {
                            Text(
                                text = "GitHub",
                                color = YandexColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Subtle footer Developer accordion (collapsed by default)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(YandexColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { devExpanded = !devExpanded }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Для разработчика",
                        color = YandexColors.TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (devExpanded) "▴" else "▾",
                        color = YandexColors.TextMuted,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                AnimatedVisibility(visible = devExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.hasNotificationAccess) {
                            Button(
                                onClick = onRebindService,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YandexColors.SurfaceElevated,
                                    contentColor = YandexColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Перезапустить сервис перехвата", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Button(
                            onClick = onLoadDemoData,
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YandexColors.SurfaceElevated,
                                contentColor = YandexColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Загрузить демо-данные", fontWeight = FontWeight.SemiBold)
                        }

                        if (state.report.hasDemoData) {
                            Button(
                                onClick = onRemoveDemoData,
                                enabled = !state.isBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = YandexColors.SurfaceElevated,
                                    contentColor = YandexColors.Yellow
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Удалить демо-данные", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = YandexColors.SurfaceElevated,
            title = {
                Text("Очистить всю историю?", color = YandexColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Все сохранённые треки и кэш обложек будут удалены с телефона без возможности восстановления.",
                    color = YandexColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    onClearAllData()
                }) {
                    Text("Удалить", color = YandexColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Отмена", color = YandexColors.TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun PermissionChecklistRow(
    title: String,
    description: String,
    granted: Boolean,
    buttonText: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(YandexColors.SurfaceElevated)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = YandexColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (granted) YandexColors.WaveEmerald.copy(alpha = 0.2f)
                        else YandexColors.Danger.copy(alpha = 0.2f)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (granted) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = YandexColors.WaveEmerald,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = if (granted) "Готово" else "Не выдано",
                        color = if (granted) YandexColors.WaveEmerald else YandexColors.Danger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Text(
            text = description,
            color = YandexColors.TextSecondary,
            fontSize = 12.sp
        )

        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (granted) Color(0xFF282830) else YandexColors.Yellow,
                contentColor = if (granted) YandexColors.TextPrimary else YandexColors.OnYellow
            ),
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(buttonText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}
