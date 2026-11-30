# Games Labs for Android

The [Games Labs](https://lunariumcoin.com/multi-games/) platform in one Android app: free games with XLN (LunariumCoin) prizes.

**[Download the latest APK](https://github.com/Lunariumcoin-Labs/games-labs-android/releases/latest)** · Android 8.0 or later · internet connection required

| Home | XLN Miner | XLN Merge |
|---|---|---|
| <img src="docs/home.png" width="220"> | <img src="docs/xln-miner.png" width="220"> | <img src="docs/xln-merge.png" width="220"> |

<img src="docs/xln-flight.png" width="690">

## Features

- **All the games in one place**: XLN Miner, XLN Merge and XLN Flight. New games that go live on the platform appear in the app without an update.
- **Made for touch**: each game gets its own orientation, full screen and controls. XLN Flight has a two-thumb layout, with rudder buttons that used to exist only on the keyboard.
- **On-screen gamepad**: created automatically for canvas games that only understand the keyboard.
- **In-game menu**: a small button that can be dragged anywhere pauses the match and opens the wallet or leaves the game.
- **Settings screen**: language, sound, vibration, size and visibility of the controls, left-handed mode, and options for XLN Miner and XLN Flight.
- **Vibration** when you are hit or die, which can be turned off in the settings.
- **Five languages**: Portuguese, English, Russian, Ukrainian and Chinese.

## Security

- Only Games Labs pages on `https://lunariumcoin.com` open inside the app; every other link goes to the browser.
- The bridge between the page and the app accepts messages from that origin only.
- No clear-text traffic and no access to device files. The only permissions are internet and vibration.

APK signing certificate (SHA-256):

```
fb43264c6e69ee4172bdc97e877fed4b6dcfdaca764fde028b8ca0890c4514d5
```

## Install

1. Download the APK from the [releases page](https://github.com/Lunariumcoin-Labs/games-labs-android/releases/latest).
2. Open it and allow installation from this source when Android asks.

## How games are adapted

The app reads the game list from the platform API. `app/src/main/assets/profiles.json` holds the adjustments of each game and `app/src/main/assets/inject.js` applies them. A new game needs nothing, but its page may declare:

```html
<meta name="gl-orientation" content="landscape">
<meta name="gl-controls" content="gamepad"> <!-- or "none" -->
```

To vibrate, it may call `window.__glApp?.hit?.()` or `window.__glApp?.death?.()`.

## Build

JDK 17 and Android SDK 35:

```
./gradlew assembleDebug
```

Release builds are signed when a `keystore.properties` file is present. The signing key is not part of this repository.

## License

[MIT](LICENSE)
