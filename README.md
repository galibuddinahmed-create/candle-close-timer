# Candle Close Timer

Android app that counts down to the next candle close on MT5 timeframes (M5 to monthly), on your broker's clock.

- **Broker clock:** New York close: GMT+3 from the 2nd Sunday of March to the 1st Sunday of November, GMT+2 the rest of the year. You can change it to a fixed offset in Settings.
- **Weekends:** the last candle of the week closes at Friday 17:00 New York. Over the weekend the countdowns point at Monday's candles.
- **Each timeframe** can be switched on or off. Its bell cycles 🔕 nothing → 🔔 notification → ⏰ alarm, a chosen number of minutes before it closes (10 by default).
- **Alarms** ring at the phone's alarm volume, even on silent, until stopped (at most 5 minutes, or until the close). A master switch in Settings turns all alarms off.
- **Quiet hours** (22:00–07:00 by default, phone's clock): alerts arrive silently, nothing rings.
- **Home-screen widget** and an **always-on notification** with live countdowns, both optional.

## Install

Download the latest APK on your phone:

https://github.com/galibuddinahmed-create/candle-close-timer/releases/latest/download/Candle-Close-Timer.apk

Open the downloaded file to install it. If asked, allow installing apps from your browser or file manager.

## How it's built

GitHub Actions builds and signs the APK on every push to `main` and publishes it on the Releases page. The workflow needs four repository secrets:

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
