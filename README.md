# m3photo

Нативная Android-галерея и просмотрщик файлов на Kotlin без лишних зависимостей (~528 KiB в release APK) с поддержкой двух независимых визуальных режимов: строгого чёрно-белого **AMOLED** и выразительного **Material You 3 Expressive**.

Для AI-ассистента и восстановления контекста проекта используйте [ANTIGRAVITY.md](./ANTIGRAVITY.md) (подключается автоматически через [AGENTS.md](./AGENTS.md)).

## Основные возможности

- **Две темы в одном приложении**: `#000000` AMOLED с чёткими контурами и Material 3 Expressive с 10 палитрами + динамическими цветами обоев (`Monet`) и плавающей док-панелью.
- **Сетка в стиле Pinterest**: `StaggeredGridLayoutManager` (2–4 колонки, квадрат или оригинальные пропорции, настройка скруглений, отступов, рамок, меток, Ч/Б фильтра медиа), обновление свайпом вниз (`SwipeRefreshLayout`).
- **Фото, видео и файлы**: встроенный просмотрщик изображений с зумом, видеоплеер (скорость, звук, loop, битрейт/FPS), аудиоплеер, PDF-ридер с превью первой страницы, чтение текста/JSON/XML/кода, подключение папок через SAF (`+ Папка`) и опциональный доступ ко всем файлам.
- **Системный File Picker**: приложение выбирается при загрузке фото, видео и файлов из браузера (`ACTION_GET_CONTENT`, `ACTION_PICK`, мультивыбор) и для прямого открытия файлов (`ACTION_VIEW`).
- **Типографика и языки**: 8 языков (по умолчанию русский), 8 шрифтов (включая `Unbounded`, `Jura`, `Comfortaa`) и масштабирование размера текста.

## Стек и требования для сборки

- **JDK**: OpenJDK 17
- **Gradle Wrapper**: 8.11.1 (включён в репозиторий)
- **Android Gradle Plugin**: 8.7.3, **Kotlin**: 2.0.21
- **Android SDK**: `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, `build-tools;35.0.0`, `platform-tools`

## Подготовка окружения с нуля

### Arch Linux

```bash
sudo pacman -Syu --needed jdk17-openjdk android-tools unzip curl
```

Установка Android SDK (если не установлен Android Studio):

```bash
mkdir -p "$HOME/Android/Sdk/cmdline-tools"
curl -Lo /tmp/cmdline-tools.zip https://dl.android.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip -q /tmp/cmdline-tools.zip -d /tmp/ct
mv /tmp/ct/cmdline-tools "$HOME/Android/Sdk/cmdline-tools/latest"
rm -rf /tmp/cmdline-tools.zip /tmp/ct

export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

yes | sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```

### Debian / Ubuntu

```bash
sudo apt update
sudo apt install -y openjdk-17-jdk adb unzip curl
```

Далее установите `cmdline-tools` и пакеты `sdkmanager` так же, как указано выше.

### Настройка пути к SDK перед сборкой

Укажите переменную `ANDROID_HOME` (или создайте локальный `local.properties` — он в `.gitignore`):

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
```

Либо:

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
```

## Команды сборки и тестирования

Сделайте `gradlew` исполняемым при первом клонировании, если права не сохранились:

```bash
chmod +x gradlew
```

### Собрать release APK под все архитектуры

```bash
./gradlew assembleRelease
```

Готовые подписанные (debug-ключом из шаблона Android) и сжатые через R8 APK появятся в каталоге `app/build/outputs/apk/release/`:

- `m3photo-universal.apk`
- `m3photo-arm64-v8a.apk`
- `m3photo-armeabi-v7a.apk`
- `m3photo-x86_64.apk`
- `m3photo-x86.apk`

> Для публикации в магазины приложений настройте собственный `signingConfig` в `app/build.gradle.kts` и свой keystore вместо `signingConfigs.getByName("debug")`.

### Собрать debug APK

```bash
./gradlew assembleDebug
```

### Запустить тесты

Юнит-тесты на JVM:

```bash
./gradlew testDebugUnitTest
```

Инструментальные UI-тесты на подключённом смартфоне или эмуляторе:

```bash
./gradlew connectedDebugAndroidTest
```

### Установить APK на телефон по ADB

```bash
adb install -r app/build/outputs/apk/release/m3photo-arm64-v8a.apk
```

Для универсальной установки на любое устройство используйте `m3photo-universal.apk`.
