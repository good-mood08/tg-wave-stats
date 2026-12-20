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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import ru.tgwave.stats.data.AiSettings
import ru.tgwave.stats.service.OemBackgroundHelper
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
    onUpdateAiSettings: (AiSettings) -> Unit = {},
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
    var aiExpanded by remember { mutableStateOf(false) }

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
                    description = "Позволяет читать медиаплеер Telegram в шторке (без доступа к переписке).",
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

        // Detected Telegram clients
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(YandexColors.Surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Telegram",
                    style = MaterialTheme.typography.titleLarge,
                    color = YandexColors.TextPrimary
                )

                if (state.installedTelegramClients.isEmpty()) {
                    Text(
                        text = "Установленные клиенты Telegram определяются автоматически, как только начинает играть музыка.",
                        color = YandexColors.TextSecondary,
                        fontSize = 13.sp
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.installedTelegramClients.forEach { (_, name) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(YandexColors.YellowSoft)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "✓ $name",
                                    color = YandexColors.Yellow,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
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

        // Optional open-source AI fallback (disabled by default)
        item {
            AiFallbackSettingsCard(
                settings = state.aiSettings,
                expanded = aiExpanded,
                onToggleExpanded = { aiExpanded = !aiExpanded },
                onSave = onUpdateAiSettings
            )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiFallbackSettingsCard(
    settings: AiSettings,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSave: (AiSettings) -> Unit
) {
    var enabled by remember(settings.enabled) { mutableStateOf(settings.enabled) }
    var preset by remember(settings.preset) { mutableStateOf(settings.preset) }
    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var model by remember(settings.model) { mutableStateOf(settings.model) }
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = YandexColors.TextPrimary,
        unfocusedTextColor = YandexColors.TextPrimary,
        focusedBorderColor = YandexColors.Yellow,
        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
        focusedLabelColor = YandexColors.Yellow,
        unfocusedLabelColor = YandexColors.TextSecondary,
        cursorColor = YandexColors.Yellow
    )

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
                .clickable(onClick = onToggleExpanded)
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ИИ-помощник (крайний случай)",
                    color = YandexColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (settings.enabled && settings.apiKey.isNotBlank()) "Включён · ${settings.model}" else "Выключен (только если каталоги не нашли)",
                    color = if (settings.enabled && settings.apiKey.isNotBlank()) YandexColors.WaveEmerald else YandexColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Text(
                text = if (expanded) "▴" else "▾",
                color = YandexColors.TextMuted,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (expanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Использовать открытую модель",
                    color = YandexColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = YandexColors.Yellow
                    )
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    AiSettings.PRESET_OPENROUTER to "OpenRouter (free)",
                    AiSettings.PRESET_GROQ to "Groq (Llama)",
                    AiSettings.PRESET_CUSTOM to "Свой URL"
                ).forEach { (id, label) ->
                    val sel = preset == id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) YandexColors.Yellow else YandexColors.SurfaceElevated)
                            .clickable {
                                preset = id
                                when (id) {
                                    AiSettings.PRESET_OPENROUTER -> {
                                        baseUrl = AiSettings.OPENROUTER_URL
                                        model = AiSettings.OPENROUTER_MODEL
                                    }
                                    AiSettings.PRESET_GROQ -> {
                                        baseUrl = AiSettings.GROQ_URL
                                        model = AiSettings.GROQ_MODEL
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (sel) YandexColors.OnYellow else YandexColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API-ключ") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("Модель (например openrouter/free)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            if (preset == AiSettings.PRESET_CUSTOM) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("OpenAI-совместимый URL") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "Вызывается только когда Яндекс Музыка, MusicBrainz, Deezer и iTunes не нашли трек — или вручную в «Уточнить трек». Текст песни подтягивается автоматически из LRCLIB.",
                color = YandexColors.TextMuted,
                fontSize = 11.sp
            )

            if (preset == AiSettings.PRESET_OPENROUTER || preset == AiSettings.PRESET_GROQ) {
                val ctx = LocalContext.current
                val keyUrl = if (preset == AiSettings.PRESET_GROQ) {
                    "https://console.groq.com/keys"
                } else {
                    "https://openrouter.ai/settings/keys"
                }
                TextButton(
                    onClick = {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(keyUrl)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (preset == AiSettings.PRESET_GROQ) {
                            "Получить бесплатный ключ Groq →"
                        } else {
                            "Получить бесплатный ключ OpenRouter →"
                        },
                        color = YandexColors.Yellow,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            Button(
                onClick = {
                    onSave(
                        AiSettings(
                            enabled = enabled,
                            preset = preset,
                            baseUrl = baseUrl.trim(),
                            model = model.trim(),
                            apiKey = apiKey.trim()
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = YandexColors.Yellow,
                    contentColor = YandexColors.OnYellow
                ),
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Сохранить настройки ИИ", fontWeight = FontWeight.Bold)
            }
        }
    }
}
