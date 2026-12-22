# Волна (Volna Stats)

[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Release](https://img.shields.io/badge/Release-v2.0.0-FFE01B?labelColor=101015)](https://github.com/good-mood08/volna-stats/releases/tag/v2.0.0)
[![Download APK](https://img.shields.io/badge/Скачать-APK%20v2.0.0-2ED573?labelColor=101015)](https://github.com/good-mood08/volna-stats/releases/download/v2.0.0/Volna_v2.0.0_release.apk)

**Волна** — приватное Android-приложение для статистики музыки из выбранных вами плееров (**Telegram**, **Яндекс Музыка**, **VK / VK Музыка**, **YouTube Music**, **YouTube** со строгим музыкальным фильтром и локальных аудиоплееров — Mi Music, Poweramp, Musicolet, AIMP, Spotify, VLC и др.). Приложение подтягивает HD-обложки, фото артистов, жанры, год релиза, BPM и синхронизированные тексты для караоке, рисует живую бит-визуализацию и позволяет открывать любой трек из статистики в один тап.

Все данные хранятся **только локально** на устройстве (`SQLite`) — никакой телеметрии и сторонних аккаунтов.

---

## Быстрый старт

1. Скачайте и установите **[Volna_v2.0.0_release.apk](https://github.com/good-mood08/volna-stats/releases/download/v2.0.0/Volna_v2.0.0_release.apk)**.
2. Выдайте **доступ к уведомлениям** (`NotificationListenerService`) — приложение само попросит его на старте или в **Настройках**.
3. Откройте **Настройки → Источники музыки** и отметьте плееры, откуда собирать статистику (по умолчанию ни один источник не включён).

---

## Основные возможности

### 1. Мульти-источники и умный перехват
- **Полный контроль источников**: Telegram и альтернативные клиенты (`Telegram X`, `Nekogram`, `AyuGram`, `Cherrygram`, `Plus`), Яндекс Музыка, VK / VK Музыка, YouTube Music, YouTube и локальные / прочие аудиоплееры (`Mi Music`, `Poweramp`, `Musicolet`, `AIMP`, `Spotify`, `Apple Music`, `Deezer`, `SoundCloud`, `VLC` и др.).
- **Строгий фильтр для обычного YouTube**: отсекает ролики вне `1–9 мин`, неизвестную длительность, подкасты, обзоры, стримы, влоги, шортсы и прочий немузыкальный контент. Кроме каналов `- Topic` и `VEVO`, каждый ролик дополнительно проверяется по музыкальным каталогам — неподтверждённые видео не попадают ни в историю, ни в блок «Сейчас играет».
- **Фильтрация голосовых и кружков Telegram**: проверяет музыкальные `CustomAction` плеера (`shuffle`/`repeat`), `ACTION_SKIP_*` и очищает теги.
- **Фильтр по источнику (`SourceFilterStrip`)**: при наличии данных из нескольких площадок на экранах статистики появляется быстрая полоса фильтрации.

### 2. Запуск треков из статистики (`▶`)
- Тап по кнопке `▶` в карточке трека, недавнем, топах или истории по дням открывает поиск трека в его исходном приложении:
  - **Telegram** — через настраиваемого бота (`@vkm_bot` по умолчанию, пресеты `@fmusbot`, `@Buddy_music_bot`, `@vkmusic_bot`, произвольный `@username` или режим «Буфер + ТГ»).
  - **Яндекс Музыка** — `https://music.yandex.ru/search?text=...`
  - **VK / VK Музыка** — `https://vk.com/audio?q=...` (плюс копирование запроса в буфер).
  - **YouTube Music** — `MEDIA_PLAY_FROM_SEARCH` с веб-fallback.
  - **YouTube** — `https://www.youtube.com/results?search_query=...`
  - **Локальные плееры** — `MEDIA_PLAY_FROM_SEARCH` для поддерживающих его плееров (Poweramp, Musicolet, AIMP, Spotify, VLC), либо прямой запуск самого плеера с запросом в буфере обмена (например, Mi Music).

### 3. Склейка прослушиваний и энергоэффективность
- **Продолжение после долгой паузы / смены платформы**: если вы поставили трек на паузу, переключились на другую платформу и вернулись к нему позже, `findContinuableEvent` склеивает продолжение с середины трека (`startPositionMs >= 6s`) в окне до **12 часов** по той же платформе — без ложного двойного зачёта.
- **Честный учёт повторов**: поддержка режима «Зациклить трек» в Telegram.
- **Минимум нагрузки на CPU/GPU**: все анимации ставятся на паузу по lifecycle (`ON_STOP`), используют синхронизированные таймеры по сетке (`15–30 FPS`) без лишних Vsync-пробуждений, в фоне (`0% CPU`) приложение не тратит батарею, запись обложек вынесена на `Dispatchers.IO`.
- **Работа без открытия приложения**: `ListenerWatchdogJobService` и `OemBackgroundHelper` помогают удерживать слушатель активным на MIUI / HyperOS и других оболочках.

### 4. Караоке, цитаты и распознавание
- **Синхронизированное караоке (`KaraokeLyricsOverlay`)**: послоговая и пословная подсветка текста на базе `LRCLIB` с несколькими стратегиями поиска и мягким фоном в стиле матового стекла (статичный блюр обложки + радиальные градиенты).
- **Карточки-цитаты (`LyricQuoteExporter`)**: выделите строчки прямо в караоке и поделитесь готовой PNG-открыткой.
- **Помощник распознавания (`RecognitionAssistantOverlay`)**: приём шаринга из Shazam (`ACTION_SEND`), ручное уточнение метаданных, пакетный ИИ-промпт для неопознанных треков и запоминание пользовательских замен (`track_overrides`).

### 5. Аналитика, 9-слайдовые Сторис и экспорт
- **Главная («Волна»)**: живой эфир, фильтр периодов (месяц, год, всё время, календарь месяцев), KPI-сводка, лидеры, быстрый переход к истории по дням и неделям, тепловая карта активности.
- **Топы**: рейтинги треков, исполнителей (включая полный список с поиском и сортировкой), жанров и хронология по годам выпуска.
- **Вкусы**: музыкальная персона, «Жанровая ДНК» с портретами артистов, 24-часовая волна «День/Ночь», биоритм по дням недели.
- **Итоги «Распаковка» (9 слайдов)**: живой градиентный фон, винил, интерактивный чарт, биоритм, **слайд «Любимый плеер»** с фирменным цветом и шкалой долей между площадками, карточка персоны «На своей волне» с плавным двойным бликом и коллекционная открытка в **3 темах** (`Тёмная`, `Жёлтая`, `Неон`).
- **Экспорт**: PNG-постер, **CSV** (UTF-8 BOM для Excel/Google Sheets) и **JSON**.
- **Нижняя панель v2.0**: обновлённые иконки в парах Outlined / Filled (аудио-волна, скруглённый пьедестал, сердце) с мягкой подсветкой активной вкладки.

### 6. Живой бит-синхронизатор и Кассетная дека
- **PLL-трекер темпа и фазы**: анализ спектра `Visualizer(0).getFft()` с оценкой темпа (`71–176 BPM`), фазовым выравниванием и компенсацией задержки Bluetooth/динамиков (`170 мс` / `35 мс`).
- **Переключаемый Hero-блок**: режим **«Обложка»** со студийной рамкой или **«Кассета»** с вращением катушек пропорционально остатку ленты и LED VU-метром.

---

## Структура проекта

```text
app/src/main/java/ru/tgwave/stats/
├── MainActivity.kt                  # Точка входа, навигация, общий liveBeat, системные экраны
├── domain/
│   ├── MediaSources.kt              # 6 групп источников, строгий фильтр YouTube, детектор плееров
│   ├── Models.kt                    # Модели событий, статистики, SourceStat и PeriodReport
│   ├── StatsCalculator.kt           # Расчёт топов, жанров, эпох, биоритма, персон и SourceStat
│   ├── GenreMapper.kt               # Нормализация и цветовая карта жанров
│   ├── TelegramMetadataCleaner.kt   # Очистка названий и артистов
│   └── TelegramPackages.kt          # Известные пакеты клиентов Telegram
├── data/
│   ├── StatsDatabaseHelper.kt       # SQLite (tg_wave_stats.db), склейка прослушиваний до 12ч
│   ├── StatsRepository.kt           # Потоки состояния, настройки источников и бота, кэш
│   ├── MetadataEnricher.kt          # Deezer / iTunes / MusicBrainz: обложки, год, жанр, BPM
│   ├── LyricsRepository.kt          # Поиск и кэширование синхронизированных текстов (LRCLIB)
│   ├── AiTrackResolver.kt           # Вспомогательное распознавание / пакетные промпты
│   └── DemoDataSeeder.kt            # Демо-данные для знакомства с экранами
├── service/
│   ├── TelegramMediaListenerService.kt # NotificationListenerService + MediaSessionManager
│   ├── TrackLaunchHelper.kt         # Открытие трека в исходном плеере / Telegram-боте
│   ├── BackgroundJobs.kt            # Планировщик фоновых задач
│   ├── ListenerWatchdogJobService.kt# Контроль активности слушателя
│   ├── OfflineSyncJobService.kt     # Отложенное обогащение метаданных при появлении сети
│   ├── OemBackgroundHelper.kt       # Переходы к автозапуску и батарее (MIUI/HyperOS и др.)
│   └── ServiceRebindReceiver.kt     # Переподключение слушателя
├── share/
│   ├── ReportImageExporter.kt       # PNG-постер итогов (3 темы оформления)
│   ├── LyricQuoteExporter.kt        # PNG-карточки цитат из караоке
│   └── StatsDataExporter.kt         # Экспорт CSV и JSON
└── ui/
    ├── MainViewModel.kt             # Управление состоянием UI и действиями
    ├── audio/LiveBeatAnalyzer.kt    # FFT + Spectral Flux PLL-анализатор бита
    ├── components/
    │   ├── AppIcons.kt              # Векторные иконки (Outlined / Filled)
    │   ├── WaveOrb.kt               # Нижняя панель и мини-плеер
    │   ├── LivingWaveHero.kt        # Главная карточка «Эфир Волны»
    │   ├── CassetteDeck.kt          # Анимированная кассетная дека
    │   ├── EditorialStatsCards.kt   # Винилы, карточки лидеров, таймеры анимаций
    │   ├── InfographicCharts.kt     # Тепловые карты, волна 24ч, графики эпох
    │   ├── KaraokeLyricsOverlay.kt  # Экран караоке с послоговой подсветкой
    │   ├── RecognitionAssistantOverlay.kt # Shazam и уточнение метаданных
    │   ├── ArtworkImage.kt          # Загрузка и кэш обложек
    │   └── ArtworkFullscreenViewer.kt # Полноэкранный просмотр обложек и фото артистов
    ├── screens/                     # WaveHome, Charts, Tastes, Artist/Genre/TrackDetail, Settings
    ├── theme/Theme.kt               # Тёмная тема и шрифт Onest
    └── wrapped/WrappedStoriesOverlay.kt # 9-слайдовые сторис-итоги «Распаковка»
```

---

## Разрешения Android

| Разрешение | Зачем нужно | Обязательно |
| --- | --- | --- |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Перехват метаданных и состояния выбранных плееров через `MediaSessionManager` | Да |
| `INTERNET` | Подгрузка HD-обложек, фото артистов, жанров, года релиза, BPM и текстов песен | Опционально |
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
При отсутствии `keystore.properties` релизная сборка подписывается локальным debug-ключом. Для подписи собственным релизным ключом создайте `keystore.properties` в корне проекта (файл добавлен в `.gitignore`):

```properties
storeFile=release.jks
storePassword=***
keyAlias=***
keyPassword=***
```
