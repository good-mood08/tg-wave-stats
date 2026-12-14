# ТГ Волна (TG Wave Stats)

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Release](https://img.shields.io/badge/Release-v1.0.0-FFE01B?labelColor=101015)](https://github.com/good-mood08/tg-wave-stats/releases/tag/v1.0.0)

**ТГ Волна** — Android-приложение, которое в фоне отслеживает музыку, которую вы слушаете в **Telegram** (и альтернативных клиентах), автоматически подтягивает HD-обложки, фото артистов, жанры, год релиза и BPM, строит живые бит-анимации и собирает красивую статистику и итоги в стиле Яндекс Музыки.

---

## Основные возможности

### 1. Умный перехват музыки из Telegram
- Работает через `NotificationListenerService` + `MediaSessionManager` (`org.telegram.messenger`, Telegram X, Nekogram, AyuGram, Plus, Cherrygram и др.).
- **Фильтрация голосовых и кружков**: отсекает voice/video notes (проверяет музыкальные `CustomAction` плеера Telegram, `ACTION_SKIP_*`, длительность и очистку тегов).
- **Защита от двойного зачёта**:
  - Порог зачёта **10 секунд** (для треков до 30 сек — треть длительности).
  - Склейка прерванных фрагментов (`findContinuableEvent` / `recordOrContinuePlay`): пауза, буферизация или возврат в середину трека продолжают текущую запись вместо создания дубля.
  - Обработка режима «Зациклить трек» для честного учёта повторов.

### 2. Живой бит-синхронизатор и Кассетная дека
- **PLL-трекер темпа и фазы**: 50 Гц опрос `Visualizer(0).getFft()` с дедупликацией буфера, автокорреляционной оценкой темпа (`71–176 BPM`), фазовым выравниванием по последним 7 долям и компенсацией задержки Bluetooth/динамиков (`170 мс` / `35 мс`).
- **Переключаемый Hero-блок**: режим **«Обложка»** с мягкой пульсацией ауры и 12-полосным спектром пиков, либо режим **«Кассета»** — анимированная аудиокассета с вращением катушек пропорционально остатку ленты и 16-полосным 6-сегментным LED VU-метром.
- При отсутствии разрешения `RECORD_AUDIO` или аудио-offload плавно работает фазовый fallback по BPM трека.

### 3. Обогащение метаданных и приватность
- Автоматический поиск и локальное кэширование метаданных через **Deezer**, **iTunes** и **MusicBrainz**: HD-обложки, портреты исполнителей, жанры, год выхода трека и **BPM**, включая нормализацию «Unknown artist» и сложных кириллических названий.
- **Все данные хранятся локально** на устройстве в SQLite (`tg_wave_stats.db`); никакая телеметрия никуда не отправляется.

### 4. Аналитика, экраны и экспорт
- **Главная («Волна»)**: живой эфир, фильтр по периодам (день, неделя, месяц, год, всё время, календарь месяцев), KPI-сводка, календарная тепловая карта (клик по любому дню открывает треки за день), динамика по дням и часам, недавние прослушивания.
- **Топы**: рейтинги треков, исполнителей, жанров и эпох по годам выпуска.
- **Вкусы**: музыкальная персона, «Жанровая ДНК» с мини-портретами артистов, почасовой биоритм, распределение по дням недели и годовая волна.
- **Глубокие карточки и полноэкранные фото**: отдельные интерактивные экраны для каждого **трека**, **артиста** и **жанра**, а также полноэкранный лайтбокс по клику на любую обложку или портрет артиста (авто-апгрейд до `1000–1200 px`, зум, кнопка «Поделиться»).
- **Итоги «Распаковка» (Stories) и экспорт**: 8-слайдовый сторис-отчёт с живым градиентным фоном, винилом, интерактивным чартом, 24-часовым ритмом и открыткой в **3 темах оформления** (`Тёмная`, `Жёлтая`, `Неон`), плюс экспорт **PNG**, **CSV** и **JSON**.

---

## Структура проекта

```text
app/src/main/java/ru/tgwave/stats/
├── MainActivity.kt              # Точка входа, навигация, общий liveBeat, системные экраны
├── domain/                      # Модели, GenreMapper, TelegramMetadataCleaner, StatsCalculator
├── data/                        # SQLite (StatsDatabaseHelper), StatsRepository, MetadataEnricher
├── service/                     # TelegramMediaListenerService, ServiceRebindReceiver
├── share/                       # Экспорт PNG-постера (ReportImageExporter), CSV и JSON
└── ui/
    ├── audio/                   # LiveBeatAnalyzer (60Hz FFT + Spectral Flux DSP)
    ├── components/              # LivingWaveHero, CassetteDeck, InfographicCharts, WaveOrb, ArtworkImage
    ├── screens/                 # WaveHome, Charts, Tastes, Artist/Genre/TrackDetail, Settings
    ├── theme/                   # Тёмная тема в стиле Яндекс Музыки и шрифт Onest
    └── wrapped/                 # WrappedStoriesOverlay (Итоги)
```

---

## Разрешения Android

| Разрешение | Зачем нужно | Обязательно |
| --- | --- | --- |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Перехват метаданных и состояния плеера Telegram через `MediaSessionManager` | Да |
| `INTERNET` | Подгрузка HD-обложек, фото артистов, жанров, года релиза и BPM | Опционально |
| `RECORD_AUDIO` / `MODIFY_AUDIO_SETTINGS` | Захват спектра выходного аудиомикса через `Visualizer(0)` для точной бит-синхронизации | Опционально |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Стабильная работа слушателя в фоне (актуально для MIUI / HyperOS) | Опционально |

---

## Сборка из исходников

Требования: **JDK 17+** (или bundled JBR из Android Studio) и Android SDK (`compileSdk = 37`, `minSdk = 26`).

```bash
# Debug APK
./gradlew assembleDebug

# Release APK (с R8, minifyEnabled = true и shrinkResources = true)
./gradlew assembleRelease
```

### Подпись Release-сборки
По умолчанию при отсутствии файла `keystore.properties` релизная сборка подписывается локальным debug-ключом. Для подписи релизным ключом создайте `keystore.properties` в корне проекта (файл добавлен в `.gitignore`):

```properties
storeFile=release.jks
storePassword=***
keyAlias=***
keyPassword=***
```
