package ru.tgwave.stats.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.border
import ru.tgwave.stats.data.AiSettings
import ru.tgwave.stats.data.AppUpdateState
import ru.tgwave.stats.data.BatchAiPromptHelper
import ru.tgwave.stats.data.UnresolvedTrackItem
import ru.tgwave.stats.domain.MediaSourceGroup
import ru.tgwave.stats.service.OemBackgroundHelper
import ru.tgwave.stats.service.TrackLaunchHelper
import java.net.URLEncoder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var confirmClearAll by remember { mutableStateOf(false) }
    var devExpanded by remember { mutableStateOf(false) }
    var poolExpanded by remember { mutableStateOf(state.unresolvedTracks.isNotEmpty()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(YandexColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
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

        // Permissions checklist + listener health
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Доступы",
                        style = MaterialTheme.typography.titleLarge,
                        color = YandexColors.TextPrimary
                    )
                    if (state.hasNotificationAccess) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (state.isListenerBound) YandexColors.WaveEmerald.copy(alpha = 0.16f)
                                    else YandexColors.YellowSoft
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (state.isListenerBound) "Слушает эфир" else "Переподключение",
                                color = if (state.isListenerBound) YandexColors.WaveEmerald else YandexColors.Yellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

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

                // Universal multi-OEM background helper (Xiaomi / Samsung / Huawei / Honor / OPPO / Realme / OnePlus / Vivo / Pixel / Stock)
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

        // Export statistics (CSV / JSON / PNG)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Выгрузка статистики",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                Text(
                    text = "Сохрани или отправь всю историю прослушиваний и сводку в удобном формате.",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp
                )

                Button(
                    onClick = onExportCsv,
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YandexColors.Yellow,
                        contentColor = YandexColors.OnYellow
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Выгрузить историю в CSV (Excel)", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onExportJson,
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YandexColors.SurfaceElevated,
                        contentColor = YandexColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Выгрузить отчёт в JSON", fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onSharePng,
                    enabled = !state.isBusy && state.report.totalPlays > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YandexColors.SurfaceElevated,
                        contentColor = YandexColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Поделиться PNG-постером", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Multi-source music picker (user explicitly chooses which apps to track)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Источники музыки",
                        style = MaterialTheme.typography.titleLarge,
                        color = YandexColors.TextPrimary
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (state.enabledSources.isNotEmpty()) YandexColors.YellowSoft
                                else Color.White.copy(alpha = 0.08f)
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${state.enabledSources.size} из ${MediaSourceGroup.entries.size}",
                            color = if (state.enabledSources.isNotEmpty()) YandexColors.Yellow else YandexColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = "Выбери, из каких приложений собирать статистику. Ничего не включается автоматически.",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp
                )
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
                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                    fontSize = 14.sp,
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
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (enabled) YandexColors.Yellow else Color.White.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (enabled) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = null,
                                    tint = YandexColors.OnYellow,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Telegram music search bot picker
        item {
            var botDraft by remember(state.telegramMusicBot) { mutableStateOf(state.telegramMusicBot) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Бот для запуска треков из Telegram",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                Text(
                    text = "Кнопка «Слушать» на треке из Telegram откроет чат с этим ботом и сразу подставит название трека.",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp
                )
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

        // Data management
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Данные и обложки",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )

                Button(
                    onClick = onRefreshEnrichments,
                    enabled = !state.isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YandexColors.SurfaceElevated,
                        contentColor = YandexColors.Yellow
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = YandexColors.Yellow
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Подтянуть HD-обложки и годы выпуска", fontWeight = FontWeight.Bold)
                }

                TextButton(
                    onClick = { confirmClearAll = true },
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Очистить всю историю", color = YandexColors.Danger)
                }
            }
        }

        // Karaoke experimental toggle
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Подсветка по слогам",
                                color = YandexColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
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
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = "По умолчанию включена спокойная построчная подсветка. Включи, если хочешь подсветку каждого слога.",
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

        // App updates from GitHub
        item {
            val upd = state.updateState
            val statusText = when (upd) {
                is AppUpdateState.Checking -> "Проверяем свежие релизы…"
                is AppUpdateState.Available -> "Доступна версия v${upd.info.versionName}"
                is AppUpdateState.Downloading -> "Загрузка обновления: ${upd.progressPercent}%"
                is AppUpdateState.ReadyToInstall -> "Обновление v${upd.info.versionName} готово к установке"
                is AppUpdateState.UpToDate -> "Установлена последняя версия"
                is AppUpdateState.Error -> upd.message
                AppUpdateState.Idle -> "Проверка обновлений с GitHub"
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
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Обновление приложения",
                        style = MaterialTheme.typography.titleLarge,
                        color = YandexColors.TextPrimary
                    )
                    Text(
                        text = "v${state.currentVersionName}",
                        color = YandexColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                if (upd is AppUpdateState.Available) {
                    Button(
                        onClick = onOpenUpdateDialog,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YandexColors.Yellow,
                            contentColor = YandexColors.OnYellow
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Обновить до v${upd.info.versionName}",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                } else {
                    Button(
                        onClick = onCheckForUpdates,
                        enabled = upd !is AppUpdateState.Checking && upd !is AppUpdateState.Downloading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YandexColors.SurfaceElevated,
                            contentColor = YandexColors.TextPrimary
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (upd is AppUpdateState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = YandexColors.Yellow
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("Проверить обновления", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Sleek 1-card launcher for the full-screen Recognition Assistant
        item {
            UnresolvedPoolLauncherCard(
                count = state.unresolvedTracks.size,
                onOpenAssistant = onOpenBatchRecognition
            )
        }

        // Feedback card (Telegram + Email + subtle GitHub link)
        item {
            val ctx = LocalContext.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Обратная связь",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                Text(
                    text = "Нашёл баг или есть идея для Волны? Напиши напрямую.",
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp
                )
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
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Telegram · @Good_Mood08", fontWeight = FontWeight.ExtraBold)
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
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Почта · freede@duck.com", fontWeight = FontWeight.Bold)
                }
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
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "GitHub · сообщить о баге",
                        color = YandexColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Collapsible Developer section (collapsed by default)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (devExpanded) "▴" else "▾",
                        color = YandexColors.TextMuted,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (devExpanded) {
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

        item { Spacer(modifier = Modifier.height(16.dp)) }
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

@Composable
private fun UnresolvedPoolLauncherCard(
    count: Int,
    onOpenAssistant: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(YandexColors.Surface)
            .clickable(onClick = onOpenAssistant)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Неопознанные треки",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )
                Text(
                    text = if (count > 0) {
                        "Разбери пачку через чат ИИ с предпросмотром «Было → Станет»"
                    } else {
                        "Все треки уже определены"
                    },
                    color = YandexColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (count > 0) YandexColors.YellowSoft else YandexColors.SurfaceElevated)
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (count > 0) "$count" else "✓",
                    color = if (count > 0) YandexColors.Yellow else YandexColors.WaveEmerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Button(
            onClick = onOpenAssistant,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (count > 0) YandexColors.Yellow else YandexColors.SurfaceElevated,
                contentColor = if (count > 0) YandexColors.OnYellow else YandexColors.TextPrimary
            ),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (count > 0) "Открыть помощник распознавания →" else "Посмотреть помощник",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}
