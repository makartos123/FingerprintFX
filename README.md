[English](#fingerprint-fx) · [Русский](#анимация-отпечатка-fingerprint-fx)

# Fingerprint FX

An Xposed (LSPosed) module that adds customizable animations around the under-display fingerprint scanner on AOSP and Pixel OS ROMs.

> This project was created with **Gemini**.

## Screenshots

| Wave Circles & Blur | Water Drop & Refraction | Falling Sparks | Physics Emojis |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/waves.png" width="210" alt="Wave Circles with Blur" /> | <img src="screenshots/water_drop.png" width="210" alt="Water Drop with Optical Refraction" /> | <img src="screenshots/sparks.png" width="210" alt="Falling Sparks" /> | <img src="screenshots/emojis.png" width="210" alt="Physics Emojis" /> |

## Features

- **Wave Circles** — smoothly expanding rings with system background blur, soft glow, selectable color modes (system accent, rainbow, or custom color), and controls for speed, stroke thickness, count, and size.
- **Water Drop & Optical Refraction** — volumetric ripple waves with live background optical distortion, color dispersion, soft blur, 3D lighting highlights, and drifting glowing particles (requires Android 13+ for shader refraction, with a clean visual fallback on Android 12).
- **Falling Sparks** — fine dynamic sparks swirling around the scanner and smoothly falling under gravity, with customizable palettes and trail length.
- **Physics Emojis** — smoothly scattering emojis around the fingerprint area with drag, flight direction options, and any custom emoji set.
- **Mix & Match** — enable any effect on its own or combine multiple effects; the settings screen only shows options for active effects.
- **Live Preview** — test animations right inside the app without locking your screen; all changes apply immediately.
- **Smart Positioning** — automatically detects the scanner location on different devices with optional manual X/Y offset and radius scaling, per-context toggles (Lockscreen, Always-On Display, in-app biometric prompt), and an option to hide the stock ripple effect.
- **Multi-Language** — follows system language or lets you choose English, Russian, Ukrainian, Chinese, German, or Spanish.

## Requirements

- Android 12 or higher (AOSP / Pixel OS ROMs with an under-display fingerprint sensor).
- Xposed / LSPosed framework installed.

## Installation

1. Download the APK from [**Releases**](https://github.com/makartos123/FingerprintFX/releases) and install it.
2. Open LSPosed Manager and enable **Fingerprint FX** for **System UI** (the default scope is pre-selected).
3. Restart System UI or reboot your device.
4. Open the app to pick your effects and tune the settings.

## Building from Source

Requires JDK 17 (or 21) and Android SDK:

```bash
./gradlew assembleDebug
```

---

# Анимация отпечатка (Fingerprint FX)

Модуль для Xposed (LSPosed), который добавляет настраиваемые анимации вокруг подэкранного сканера отпечатка пальца на прошивках AOSP и Pixel OS.

> Проект создан с помощью **Gemini**.

## Скриншоты

| Волновые круги и размытие | Водяная волна и преломление | Падающие искры | Эмодзи с физикой |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/waves.png" width="210" alt="Волновые круги с размытием" /> | <img src="screenshots/water_drop.png" width="210" alt="Водяная волна с оптическим преломлением" /> | <img src="screenshots/sparks.png" width="210" alt="Падающие искры" /> | <img src="screenshots/emojis.png" width="210" alt="Эмодзи с физикой" /> |

## Возможности

- **Волновые круги** — плавно расходящиеся кольца с системным размытием фона, мягким свечением, выбором цвета (акцент системы, радуга или свой цвет), настройкой скорости, толщины, количества и размера волн.
- **Водяная волна и преломление** — объёмные круги на воде с оптическим искажением реального фона, дисперсией цветов, мягким размытием, бликами и светящимися частицами (оптическое преломление работает на Android 13 и выше, на Android 12 используется мягкий запасной вариант).
- **Падающие искры** — мелкие динамические искры, закручивающиеся вокруг сканера и плавно падающие вниз под действием гравитации, с выбором палитры и длины следа.
- **Эмодзи с физикой** — разлетающиеся вокруг отпечатка эмодзи с плавным затуханием скорости, выбором направления полёта и возможностью задать любой собственный набор символов.
- **Комбинирование эффектов** — любой эффект можно включить отдельно или совмещать с остальными, а в настройках отображаются только параметры активных эффектов.
- **Интерактивное превью** — проверка анимации прямо в приложении без необходимости блокировать экран, а все изменения применяются мгновенно.
- **Гибкая работа** — автоматическое определение положения сканера на разных устройствах с возможностью ручной подстройки сдвига и радиуса, выбор мест отображения (экран блокировки, Always-On Display, окно биометрии в приложениях) и скрытие стандартного эффекта при желании.
- **Локализация** — системный язык или ручной выбор: английский, русский, украинский, китайский, немецкий и испанский.

## Требования

- Android 12 и выше (прошивки на базе AOSP / Pixel OS с подэкранным сканером отпечатка).
- Установленный фреймворк Xposed / LSPosed.

## Установка

1. Скачайте APK из раздела [**Releases**](https://github.com/makartos123/FingerprintFX/releases) и установите его на устройство.
2. Откройте LSPosed Manager и активируйте модуль **Анимация отпечатка** для **Системного интерфейса** (область выбирается автоматически).
3. Перезапустите системный интерфейс или перезагрузите устройство.
4. Откройте приложение модуля, чтобы выбрать нужные эффекты и настроить их под себя.

## Сборка из исходников

Для сборки требуется JDK 17 (или 21) и Android SDK:

```bash
./gradlew assembleDebug
```
