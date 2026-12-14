[English](#fingerprint-fx) · [Русский](#анимация-отпечатка-fingerprint-fx)

# Fingerprint FX

An Xposed (LSPosed) module that adds customizable animations around the under-display fingerprint scanner on AOSP and Pixel OS ROMs.

> This project was created with **Gemini**.

## Screenshots

| Wave Circles & Blur | Water Drop & Refraction | Falling Sparks | Physics Emojis |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/waves.png" width="210" alt="Wave Circles with Blur" /> | <img src="screenshots/water_drop.png" width="210" alt="Water Drop with Optical Refraction" /> | <img src="screenshots/sparks.png" width="210" alt="Falling Sparks" /> | <img src="screenshots/emojis.png" width="210" alt="Physics Emojis" /> |

## Features

- **Wave Circles** — smoothly expanding rings with optional background blur, soft glow, selectable color modes (system accent, rainbow, duo gradient, or custom `#HEX` color), and controls for speed, stroke thickness, count, and size.
- **Water Drop & Liquid Lens** — volumetric ripple waves with live background optical distortion, color dispersion, soft blur, 3D lighting highlights, drifting particles, and an optional **Convex liquid lens** magnification mode (requires Android 13+ for optical refraction, with a clean visual fallback on Android 12).
- **Plasma Flux** — fluid undulating light ribbons wrapping around the scanner with controls for ribbon count, turbulence, width, size, and color gradients.
- **Starburst** — radiating light rays and core flash on hold and unlock, with customizable ray count, length, glow, and duration.
- **Luminous Sparks** — swirling orbital spark vortex with glowing curved comet trails, adjustable swirl and gravity physics, and cyan, gold, matched, or duo-gradient palettes.
- **Physics Emojis** — smoothly scattering emojis around the fingerprint area with drag, flight direction options, and any custom emoji set.
- **Presets, Error Feedback & Customization** — one-tap style presets, preview background switcher (*Grid*, *Wallpaper*, *Daylight*, *AOD Black*), double error pulse on unrecognized fingerprints, separate Always-On Display brightness & simplified AOD refraction toggles, global brightness/speed sliders, and conditional settings that only show options for active effects.
- **Live Preview & Smooth Performance** — test unlock and error animations right inside the app with instant updates and optimized high-refresh-rate rendering.
- **Smart Positioning** — automatically detects the scanner location on different devices with optional manual X/Y offset and radius scaling, per-context toggles (Lockscreen, Always-On Display, in-app biometric prompt), and an option to hide the stock ripple effect.
- **Multi-Language** — follows system language or lets you choose English, Russian, Ukrainian, Chinese, German, or Spanish.

## Requirements

- Android 12 or higher (AOSP / Pixel OS ROMs with an under-display fingerprint sensor).
- Xposed / LSPosed framework installed.

## Installation

1. Download the APK from [**Releases**](https://github.com/makartos123/FingerprintFX/releases) (see [**Changelog**](CHANGELOG.md) for what's new).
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

- **Волновые круги** — плавно расходящиеся кольца с настраиваемым размытием фона, мягким свечением, выбором цвета (акцент системы, радуга, двойной градиент или свой `#HEX`-цвет), настройкой скорости, толщины, количества и размера волн.
- **Водяная волна и жидкая линза** — объёмные круги на воде с оптическим искажением реального фона, дисперсией цветов, мягким размытием, бликами, частицами и режимом **Выпуклой линзы** с эффектом увеличения (оптическое преломление работает на Android 13 и выше, на Android 12 используется мягкий запасной вариант).
- **Поток плазмы** — плавные светящиеся ленты вокруг сканера с настройкой количества лент, турбулентности, ширины, радиуса и оттенков.
- **Вспышка лучей** — радиальные лучи и свечение ядра при удержании и разблокировке с настройками количества, длины, яркости и длительности.
- **Светящиеся искры** — закручивающийся вихрь искр с длинными светящимися шлейфами, физикой закручивания и гравитации, а также палитрами (голубой, золотой, в цвет волн и двойной градиент).
- **Эмодзи с физикой** — разлетающиеся вокруг отпечатка эмодзи с плавным затуханием скорости, выбором направления полёта и возможностью задать любой собственный набор символов.
- **Пресеты, реакция на ошибку и тонкая настройка** — быстрые пресеты в одно касание, переключатель фона превью (*Сетка*, *Обои*, *Светлый*, *Чёрный AOD*), пульсация при ошибке отпечатка, отдельная яркость и упрощённое преломление для AOD, общие ползунки яркости/скорости и отображение настроек только для включённых эффектов.
- **Интерактивное превью и высокая плавность** — тестирование разблокировки и ошибки прямо в приложении с мгновенным обновлением и оптимизированной отрисовкой без просадок FPS.
- **Гибкая работа** — автоматическое определение положения сканера на разных устройствах с возможностью ручной подстройки сдвига и радиуса, выбор мест отображения (экран блокировки, Always-On Display, окно биометрии в приложениях) и скрытие стандартного эффекта при желании.
- **Локализация** — системный язык или ручной выбор: английский, русский, украинский, китайский, немецкий и испанский.

## Требования

- Android 12 и выше (прошивки на базе AOSP / Pixel OS с подэкранным сканером отпечатка).
- Установленный фреймворк Xposed / LSPosed.

## Установка

1. Скачайте APK из раздела [**Releases**](https://github.com/makartos123/FingerprintFX/releases) и установите его на устройство (список изменений — в [**CHANGELOG.md**](CHANGELOG.md)).
2. Откройте LSPosed Manager и активируйте модуль **Анимация отпечатка** для **Системного интерфейса** (область выбирается автоматически).
3. Перезапустите системный интерфейс или перезагрузите устройство.
4. Откройте приложение модуля, чтобы выбрать нужные эффекты и настроить их под себя.

## Сборка из исходников

Для сборки требуется JDK 17 (или 21) и Android SDK:

```bash
./gradlew assembleDebug
```
