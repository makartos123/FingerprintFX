# Fingerprint FX (Анимация отпечатка)

[English](#english) · [Русский](#русский)

---

<a id="english"></a>
## English

An Xposed (LSPosed) module that adds customizable animations around the under-display fingerprint sensor on AOSP and Pixel OS-based ROMs.

> Made with **Gemini**.

### Features

- **Wave circles** — smoothly expanding rings with background blur, soft glow, customizable colors (system accent, rainbow, or custom color), and controls for speed, stroke width, count, and radius.
- **Falling sparks** — dense dynamic sparks swirling around the sensor and gently falling under gravity, with customizable palettes and trail length.
- **Physics emojis** — emojis flying outward from the fingerprint area with smooth velocity drag, flight direction options, and any custom emoji set.
- **Mix & match** — enable any effect on its own or combine multiple effects; the settings screen shows options only for active effects.
- **Live preview** — test animations right inside the app without locking the screen, with instant updates as you adjust sliders.
- **Broad compatibility** — automatically detects the fingerprint sensor position on different devices (with manual offset and radius fine-tuning), lets you choose where animations appear (Lockscreen, Always-On Display, in-app biometric prompt), and can hide the stock ripple effect.
- **Localization** — follows the system language or lets you switch manually between English, Russian, Ukrainian, Simplified Chinese, German, and Spanish.

### Requirements

- Android 12 or newer (AOSP / Pixel OS ROMs with an under-display fingerprint sensor).
- Xposed / LSPosed framework installed.

### Installation

1. Download the APK from [**Releases**](https://github.com/makartos123/FingerprintFX/releases) and install it.
2. Open LSPosed Manager and enable **Fingerprint FX** for **System UI** (selected automatically in scope).
3. Restart System UI or reboot your device.
4. Open the app to enable and customize your preferred effects.

### Building from source

Requires JDK 17 (or 21) and Android SDK:

```bash
./gradlew assembleDebug
```

---

<a id="русский"></a>
## Русский

Модуль для Xposed (LSPosed), который добавляет настраиваемые анимации вокруг подэкранного сканера отпечатка пальца на прошивках AOSP и Pixel OS.

> Проект создан с помощью **Gemini**.

### Возможности

- **Волновые круги** — плавно расходящиеся кольца с системным размытием фона, мягким свечением, выбором цвета (акцент системы, радуга или свой цвет), настройкой скорости, толщины, количества и размера волн.
- **Падающие искры** — мелкие динамические искры, закручивающиеся вокруг сканера и плавно падающие вниз под действием гравитации, с выбором палитры и длины следа.
- **Эмодзи с физикой** — разлетающиеся вокруг отпечатка эмодзи с плавным затуханием скорости, выбором направления полёта и возможностью задать любой собственный набор символов.
- **Комбинирование эффектов** — любой эффект можно включить отдельно или совмещать с остальными, а в настройках отображаются только параметры активных эффектов.
- **Интерактивное превью** — проверка анимации прямо в приложении без необходимости блокировать экран, а все изменения применяются мгновенно.
- **Гибкая работа** — автоматическое определение положения сканера на разных устройствах с возможностью ручной подстройки сдвига и радиуса, выбор мест отображения (экран блокировки, Always-On Display, окно биометрии в приложениях) и скрытие стандартного эффекта при желании.
- **Локализация** — системный язык или ручной выбор: английский, русский, украинский, китайский, немецкий и испанский.

### Требования

- Android 12 и выше (прошивки на базе AOSP / Pixel OS с подэкранным сканером отпечатка).
- Установленный фреймворк Xposed / LSPosed.

### Установка

1. Скачайте APK из раздела [**Releases**](https://github.com/makartos123/FingerprintFX/releases) и установите его на устройство.
2. Откройте LSPosed Manager и активируйте модуль **Анимация отпечатка** для **Системного интерфейса** (область выбирается автоматически).
3. Перезапустите системный интерфейс или перезагрузите устройство.
4. Откройте приложение модуля, чтобы выбрать нужные эффекты и настроить их под себя.

### Сборка из исходников

Для сборки требуется JDK 17 (или 21) и Android SDK:

```bash
./gradlew assembleDebug
```
