# ANTIGRAVITY.md

@[ANTIGRAVITY](./ANTIGRAVITY.md) — Главный контекстный документ проекта **m3photo** для Antigravity.

## О проекте

**m3photo** — нативное Android-приложение на Kotlin без Jetpack Compose (программный View UI без лишних библиотек) для максимально лёгкого веса (~528 KiB в release APK) и высокой производительности:

- `applicationId`: `com.m3photo.gallery`
- `namespace`: `com.m3p.gallery`
- `versionCode`: `2`, `versionName`: `2.0.0`
- `minSdk`: `26`, `targetSdk`: `35`, `compileSdk`: `35`
- Язык сборки: Kotlin `2.0.21`, AGP `8.7.3`, Gradle Wrapper `8.11.1`, JVM `17`
- Зависимости (`app/build.gradle.kts`): только `androidx.core:core:1.15.0`, `androidx.recyclerview:recyclerview:1.3.2`, `androidx.viewpager2:viewpager2:1.1.0`, `androidx.swiperefreshlayout:swiperefreshlayout:1.1.0` (+ test-зависимости JUnit / AndroidX Test / UIAutomator).

## Ключевые правила и ограничения репозитория

1. **Ноль комментариев в коде и конфигах**: в файлах `.kt`, `.kts`, `.xml`, `.pro`, `.properties` (и `.gitignore`) нельзя писать комментарии (`//`, `/* */`, `<!-- -->`, `#`). Документация ведётся только в `.md`.
2. **Русский язык по умолчанию** (`AppLocale.RU` в `AppConfig`), всего поддерживается 8 локалей: `ru`, `en`, `es`, `de`, `fr`, `pt`, `zh`, `ja` (`res/values*`).
3. **Две принципиально разные темы в одном приложении**:
   - `ThemeStyle.AMOLED` (`#000000` строгий ч/б интерфейс с чёткими контурами, кнопками в верхней шапке).
   - `ThemeStyle.EXPRESSIVE` (Material You 3 Expressive: скруглённые тональные контейнеры, 10 цветовых палитр `ExpressivePalette` + динамические цвета обоев `Monet` на Android 12+, плавающий нижний док с поиском и настройками, без кнопок мультивыбора/обновления в доке).
4. **Лёгкий вес и нативный View-стек**: не тянуть Compose, Glide/Coil, ExoPlayer или тяжёлые PDF SDK без крайней необходимости; минификация R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) должна оставаться включённой для `release`.

## Реализованный функционал

- **Сетка в стиле Pinterest**: `StaggeredGridLayoutManager` (2–4 колонки, выбор квадратной или оригинальной пропорции карточек, настраиваемые отступы, скругления, рамки, бейджи формата, ч/б фильтр медиа) + обновление свайпом вниз (`SwipeRefreshLayout`).
- **Сортировка и фильтры**:
  - Фильтры: `Все`, `Фото`, `Видео`, `Файлы`, `Избранное` + выбор папки (`Все папки`).
  - Сортировка вынесена кнопкой `⇅` рядом с пилюлями фильтров (`Новые`, `Старые`, `Размер`, `Имя`, `Тип`) и убрана из шторки настроек.
- **Просмотр фото, видео и файлов (`ViewerActivity`)**:
  - Фото с зумом жестами (`ZoomableImageView`), обои (`WallpaperManager`), инфо-инспектор EXIF (`ⓘ`), удаление, избранное, шаринг.
  - Видеоплеер (`MediaPlayer` + `TextureView`): звук mute/unmute, скорость (`0.5x`–`2.0x`), повтор (`loop`), перемотка, метаданные битрейта и FPS.
  - Файлы (`MediaKind`: `AUDIO`, `PDF`, `TEXT`, `ARCHIVE`, `OTHER`):
    - PDF через нативный `android.graphics.pdf.PdfRenderer` с переключением страниц и превью первой страницы в карточке;
    - текстовые/JSON/XML/код-файлы во встроенном ридере;
    - аудио через встроенный `MediaPlayer`;
    - кнопка «Открыть в...» для остальных форматов;
    - подключение произвольных папок через SAF (`+ Папка` / `ACTION_OPEN_DOCUMENT_TREE`) и опциональный доступ `Все файлы` (`MANAGE_EXTERNAL_STORAGE`).
- **Интеграция с браузером и системой**: `MainActivity` обрабатывает `ACTION_GET_CONTENT` (`EXTRA_ALLOW_MULTIPLE`) и `ACTION_PICK` для фото, видео, аудио, PDF, текста и `*/*`; `ViewerActivity` обрабатывает `ACTION_VIEW`.
- **Первый запуск (`OnboardingActivity`)**: быстрый выбор языка, темы (`AMOLED` / `Material 3`), палитры, колонок и шрифта (включая встроенные `Unbounded`, `Jura`, `Comfortaa` в `res/font/`).
- **Шторка настроек (`CustomizeSheet`)**: плавные анимации, кастомизация темы/палитры/шрифта/размера текста/сетки/языка, без кнопки «Готово» — закрытие реализовано свайпом вниз (`VelocityTracker`).
- **Сплит-иконка приложения**: адаптивный launcher-значок (`ic_launcher_bg.xml`, `ic_launcher_fg.xml`) — диагональное разделение AMOLED (ч/б) + Material You (пастельные скругления).

## Структура исходников

```
m3photo/
├── app/build.gradle.kts                 Конфигурация сборки, R8, ABI splits
├── build.gradle.kts                     Версии AGP и Kotlin
├── settings.gradle.kts                  Имя проекта rootProject.name = "m3photo"
├── gradle.properties                    Флаги Gradle и AndroidX
├── gradle/wrapper/                      Gradle Wrapper 8.11.1
├── app/src/main/
│   ├── AndroidManifest.xml              Разрешения и intent-filters (GET_CONTENT, PICK, VIEW)
│   ├── java/com/m3p/gallery/
│   │   ├── model/MediaItem.kt           Модель элемента, MediaKind, MediaFilter, SortOrder
│   │   ├── data/
│   │   │   ├── MediaRepository.kt       Запросы MediaStore, Audio, Files, SAF-деревья, EXIF, удаление
│   │   │   └── ThumbnailLoader.kt       LRU-кэш превью, кадры видео, PdfRenderer для PDF
│   │   ├── prefs/
│   │   │   ├── AppConfig.kt             Настройки приложения, 10 палитр, 8 шрифтов, 8 локалей
│   │   │   ├── FavoritesStore.kt        Хранение избранного в SharedPreferences
│   │   │   └── SafFolderStore.kt        Persisted SAF URI выбранных папок
│   │   └── ui/
│   │       ├── ThemeEngine.kt           Токены AMOLED / Material 3 Expressive, Monet, анимации
│   │       ├── OnboardingActivity.kt    Приветственный экран настройки при первом запуске
│   │       ├── MainActivity.kt          Галерея/пикер, фильтры, сортировка, Pull-to-Refresh, SAF
│   │       ├── GalleryAdapter.kt        Адаптер карточек сетки для медиа и файлов
│   │       ├── CustomizeSheet.kt        Шторка настроек со свайпом вниз
│   │       ├── ViewerActivity.kt        Просмотрщик фото, видео, аудио, PDF и текста
│   │       └── ZoomableImageView.kt     Pinch-to-zoom и двойной тап
│   └── res/
│       ├── drawable/                    Векторные иконки и адаптивная сплит-иконка лаунчера
│       ├── font/                        font_unbounded.ttf, font_jura.ttf, font_comfortaa.ttf
│       ├── mipmap-anydpi-v26/           ic_launcher.xml, ic_launcher_round.xml
│       └── values{,-ru,-es,-de,-fr,-pt,-zh,-ja}/  Локализация 8 языков, стили, ids
├── app/src/test/java/com/m3p/gallery/MediaAndConfigTest.kt
└── app/src/androidTest/java/com/m3p/gallery/M3pInstrumentedTest.kt
```

## Быстрая сборка и проверка

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
./gradlew connectedDebugAndroidTest
```

Release-APK собираются в `app/build/outputs/apk/release/` сразу под 5 вариантов: `m3photo-universal.apk`, `m3photo-arm64-v8a.apk`, `m3photo-armeabi-v7a.apk`, `m3photo-x86_64.apk`, `m3photo-x86.apk`.
